"""One coordinator, thin workers, and the rendezvous between them: a dial's plan executed on N running apps.

    # all apps on this machine (each automation server reachable directly):
    python3 -m ciris_harness.first_run dial run testing/gate/dials/five_devices.yaml --devices devices.json

    # apps on other machines: the coordinator serves (or uses) a relay, each machine runs a worker
    python3 -m ciris_harness.first_run relay --listen 0.0.0.0:7480 --token-env DIAL_TOKEN
    python3 -m ciris_harness.first_run worker --device b --test-url http://127.0.0.1:9091 \\
        --rendezvous http://<relay>:7480 --run <run id> --token-env DIAL_TOKEN
    python3 -m ciris_harness.first_run dial run five_devices.yaml --devices devices.json \\
        --rendezvous http://<relay>:7480 --run <run id> --token-env DIAL_TOKEN

WHAT IS WHERE. The COORDINATOR holds the plan and walks it in order. Each step names its device; the device's
EXECUTOR performs it. A local executor drives the automation server over HTTP itself. A remote executor writes the
step to the rendezvous under `<run>/<device>/step/<n>` and waits for `<run>/<device>/result/<n>`, which the
WORKER on that device's machine writes after performing the step with the same `card_drive.DeviceDriver`. A value
one device reads (the add-device code, a file's key) comes back in the result and travels to the next step that
needs it inside that step. The same coordinator runs both ways; `devices.json` says which device is local
(`test_url`) and which is remote (`remote: true`).

LOSS AND DELAY. The rendezvous is a mailbox of small JSON documents, last write wins. The coordinator writes a step
with an attempt number and writes it again (attempt + 1) when no result came in `resend` seconds; a worker that sees
a step it already performed writes its kept result again instead of performing it twice. So a lost write costs one
resend interval, never a second press. A worker says hello first (`<run>/<device>/hello`) so the coordinator knows
the device is there before the first step, and the coordinator ends a run with a `stop` step.

THE RENDEZVOUS, CHOSEN. The constraint: a GitHub-hosted runner accepts no inbound connection from another runner, so
nothing one runner serves (an HTTP relay, a node) can be reached by the others. What every runner CAN reach is the
GitHub API. Measured against the add-device window (10 minutes, CIRISServer src/add_device.rs:70-72; 30 at most),
with ~25 coordinator-worker round trips per added device:
  * CHOSEN for the five-platform workflow: a mailbox on one GitHub issue per run (`GitHubIssueRendezvous`): a
    write is one comment, a read is one list of comments; about 1-3 s a hop, with `issues: write` on the
    workflow's own GITHUB_TOKEN and no new secret. The issue is created at the start, named for the run, and
    closed with its comments deleted at the end. Cost: the 1,000 requests an hour GITHUB_TOKEN gets in a repo; a run
    is ~700 (polls back off to 15 s while idle). Failure modes: the API rate limit, an API outage, and a visible
    (closed) issue per run.
  * an HTTP relay (`RelayServer`): sub-second, but it needs inbound reach, so only for apps on one machine or one
    LAN (how the dial is developed here) or on a private overlay (not taken: an account and a secret).
  * GitHub artifacts polled over REST (the precedent: CIRISAgent `.github/workflows/cross-nat-pair.yml:118-130`):
    10-30 s a hop, and an artifact is uploaded by a workflow STEP (`actions/upload-artifact`), not by a running
    Python process (the runtime token is handed to actions, not to `run:` shells). Right for one exchange per job,
    wrong for ~100 interactive steps. Rejected.
  * the Actions cache: the same runtime-token limit, immutable keys, opaque misses. Rejected.
  * a branch or hidden ref as mailbox: `contents: write` for a test job, and whether the API takes a ref to a
    bare blob was not verified. Rejected.
The NODES do not use this mailbox: they reach each other through the canonical (card_reach.py).
`DirRendezvous` (files in one directory) is for several apps on one machine run as separate processes, and
`MemoryRendezvous` / `FlakyRendezvous` are for tests (injected delay and loss).
"""

from __future__ import annotations

import json
import os
import random
import threading
import time
import urllib.error
import urllib.request
from dataclasses import asdict, dataclass, field
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlsplit

from ciris_harness import card_drive as dr
from ciris_harness import card_plan as cp


# ─── rendezvous ──────────────────────────────────────────────────────────────

class Rendezvous:
    """A mailbox of small JSON documents by key. `get` waits up to `timeout` for a key to exist."""

    def put(self, key: str, doc: dict) -> None:
        raise NotImplementedError

    def get(self, key: str, timeout: float = 0.0) -> dict | None:
        raise NotImplementedError


class MemoryRendezvous(Rendezvous):
    def __init__(self):
        self.box: dict[str, dict] = {}
        self.cv = threading.Condition()

    def put(self, key, doc):
        with self.cv:
            self.box[key] = json.loads(json.dumps(doc))
            self.cv.notify_all()

    def get(self, key, timeout=0.0):
        end = time.monotonic() + timeout
        with self.cv:
            while key not in self.box:
                left = end - time.monotonic()
                if left <= 0:
                    return None
                self.cv.wait(left)
            return json.loads(json.dumps(self.box[key]))


class FlakyRendezvous(Rendezvous):
    """A rendezvous that loses a write with probability `loss` and delays every write by `delay` (seeded)."""

    def __init__(self, inner: Rendezvous, loss: float = 0.0, delay: float = 0.0, seed: int = 0):
        self.inner, self.loss, self.delay = inner, loss, delay
        self.rng = random.Random(seed)
        self.lock = threading.Lock()
        self.lost = 0

    def put(self, key, doc):
        with self.lock:
            drop = self.rng.random() < self.loss
        if drop:
            self.lost += 1
            return
        if self.delay:
            threading.Timer(self.delay, self.inner.put, (key, doc)).start()
        else:
            self.inner.put(key, doc)

    def get(self, key, timeout=0.0):
        return self.inner.get(key, timeout)


class DirRendezvous(Rendezvous):
    """Files in one directory: several processes on one machine."""

    def __init__(self, root: Path):
        self.root = Path(root)
        self.root.mkdir(parents=True, exist_ok=True)

    def _p(self, key: str) -> Path:
        return self.root / (key.replace("/", "__") + ".json")

    def put(self, key, doc):
        p = self._p(key)
        tmp = p.with_suffix(".tmp")
        tmp.write_text(json.dumps(doc), encoding="utf-8")
        os.replace(tmp, p)

    def get(self, key, timeout=0.0):
        end = time.monotonic() + timeout
        while True:
            p = self._p(key)
            if p.exists():
                try:
                    return json.loads(p.read_text(encoding="utf-8"))
                except json.JSONDecodeError:
                    pass
            if time.monotonic() >= end:
                return None
            time.sleep(0.1)


class RelayServer:
    """The mailbox over HTTP: PUT /m/<key> (a JSON body), GET /m/<key>?wait=<s> (404 when it never came).
    A shared token (`X-Dial-Token`) keeps strangers on the network from writing steps."""

    def __init__(self, host: str = "127.0.0.1", port: int = 0, token: str | None = None):
        box = MemoryRendezvous()
        self.box = box

        class H(BaseHTTPRequestHandler):
            protocol_version = "HTTP/1.1"

            def log_message(self, *a):
                pass

            def _send(self, code, doc):
                body = json.dumps(doc).encode()
                self.send_response(code)
                self.send_header("Content-Type", "application/json")
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                self.wfile.write(body)

            def _ok(self):
                if token and self.headers.get("X-Dial-Token") != token:
                    self._send(403, {"error": "dial.token"})
                    return False
                return True

            def do_PUT(self):
                if not self._ok():
                    return
                u = urlsplit(self.path)
                n = int(self.headers.get("Content-Length") or 0)
                try:
                    doc = json.loads(self.rfile.read(n) or b"{}")
                except json.JSONDecodeError:
                    self._send(400, {"error": "dial.body"})
                    return
                box.put(u.path[len("/m/"):], doc)
                self._send(200, {"ok": True})

            def do_GET(self):
                if not self._ok():
                    return
                u = urlsplit(self.path)
                wait = min(float((parse_qs(u.query).get("wait") or ["0"])[0]), 30.0)
                doc = box.get(u.path[len("/m/"):], wait)
                self._send(200, doc) if doc is not None else self._send(404, {"error": "dial.none"})

        ThreadingHTTPServer.daemon_threads = True
        self.srv = ThreadingHTTPServer((host, port), H)

    @property
    def url(self) -> str:
        h, p = self.srv.server_address[:2]
        return f"http://{'127.0.0.1' if h == '0.0.0.0' else h}:{p}"

    def start(self) -> "RelayServer":
        threading.Thread(target=self.srv.serve_forever, kwargs={"poll_interval": 0.05}, daemon=True).start()
        return self

    def stop(self) -> None:
        self.srv.shutdown()
        self.srv.server_close()


class GitHubIssueRendezvous(Rendezvous):
    """The mailbox as comments on one issue: `put` is a comment `dial:<key>` with the JSON in a code fence, `get` is
    the newest comment with that key. `api` is https://api.github.com (a fake in the tests). Stdlib only."""

    def __init__(self, repo: str, issue: int, token: str, api: str = "https://api.github.com", timeout: float = 15.0):
        self.repo, self.issue, self.token, self.api, self.timeout = repo, issue, token, api.rstrip("/"), timeout
        self.poll = 1.0

    def _req(self, method: str, path: str, body: dict | None = None):
        req = urllib.request.Request(f"{self.api}{path}", method=method,
                                     data=json.dumps(body).encode() if body is not None else None,
                                     headers={"Authorization": f"Bearer {self.token}", "Accept": "application/vnd.github+json",
                                              "Content-Type": "application/json", "User-Agent": "ciris-qa-dial"})
        with urllib.request.urlopen(req, timeout=self.timeout) as r:
            raw = r.read()
            return json.loads(raw) if raw.strip() else None

    @classmethod
    def open(cls, repo: str, token: str, title: str, api: str = "https://api.github.com") -> "GitHubIssueRendezvous":
        probe = cls(repo, 0, token, api)
        doc = probe._req("POST", f"/repos/{repo}/issues", {"title": title, "body": "QA dial mailbox; closed and emptied "
                                                                                    "at the end of the run."})
        return cls(repo, int(doc["number"]), token, api)

    def put(self, key, doc):
        try:
            self._req("POST", f"/repos/{self.repo}/issues/{self.issue}/comments",
                      {"body": f"dial:{key}\n```json\n{json.dumps(doc)}\n```"})
        except (urllib.error.URLError, TimeoutError, OSError):
            pass             # a lost write: the coordinator resends, the worker re-reports

    def _find(self, key):
        head = f"dial:{key}\n"
        page, found = 1, None
        while True:
            rows = self._req("GET", f"/repos/{self.repo}/issues/{self.issue}/comments?per_page=100&page={page}") or []
            for c in rows:
                body = c.get("body") or ""
                if body.startswith(head):
                    found = json.loads(body[len(head):].strip().removeprefix("```json").removesuffix("```"))
            if len(rows) < 100:
                return found
            page += 1

    def get(self, key, timeout=0.0):
        end, wait = time.monotonic() + timeout, self.poll
        while True:
            try:
                doc = self._find(key)
            except (urllib.error.URLError, TimeoutError, OSError, json.JSONDecodeError):
                doc = None
            if doc is not None or time.monotonic() >= end:
                return doc
            time.sleep(min(wait, max(0.0, end - time.monotonic())))
            wait = min(wait * 1.5, 15.0)     # back off while idle: the token's hourly budget is shared by the run

    def close(self) -> None:
        """Empty and close the run's issue (the manners: nothing of the run's mailbox stays readable)."""
        page = 1
        while True:
            rows = self._req("GET", f"/repos/{self.repo}/issues/{self.issue}/comments?per_page=100&page={page}") or []
            for c in rows:
                self._req("DELETE", f"/repos/{self.repo}/issues/comments/{c['id']}")
            if len(rows) < 100:
                break
        self._req("PATCH", f"/repos/{self.repo}/issues/{self.issue}", {"state": "closed"})


class HttpRendezvous(Rendezvous):
    def __init__(self, url: str, token: str | None = None, timeout: float = 10.0):
        self.url, self.token, self.timeout = url.rstrip("/"), token, timeout

    def _req(self, method, key, body=None, wait=0.0):
        q = f"?wait={wait:.1f}" if wait else ""
        req = urllib.request.Request(f"{self.url}/m/{key}{q}", method=method,
                                     data=json.dumps(body).encode() if body is not None else None,
                                     headers={"Content-Type": "application/json",
                                              **({"X-Dial-Token": self.token} if self.token else {})})
        with urllib.request.urlopen(req, timeout=self.timeout + wait) as r:
            return json.loads(r.read() or b"null")

    def put(self, key, doc):
        try:
            self._req("PUT", key, doc)
        except (urllib.error.URLError, TimeoutError, OSError):
            pass             # a lost write: the coordinator resends, the worker re-reports

    def get(self, key, timeout=0.0):
        end = time.monotonic() + timeout
        while True:
            left = max(0.0, end - time.monotonic())
            try:
                return self._req("GET", key, wait=min(left, 25.0))
            except urllib.error.HTTPError as e:
                if e.code != 404:
                    raise
            except (urllib.error.URLError, TimeoutError, OSError):
                time.sleep(0.5)
            if time.monotonic() >= end:
                return None


# ─── executors ───────────────────────────────────────────────────────────────

def step_doc(step: cp.Step) -> dict:
    return asdict(step)


def step_of(doc: dict) -> cp.Step:
    return cp.Step(**doc)


class LocalExecutor:
    """A device whose automation server this process reaches itself."""

    def __init__(self, driver: dr.DeviceDriver):
        self.driver = driver

    def hello(self, timeout: float) -> dict:
        return {"device": self.driver.name, "where": "local"}

    def execute(self, step: cp.Step, values: dict, op: str = "do") -> dict:
        try:
            if op == "text":
                return {"ok": True, "text": dr.read_text(self.driver.drv, step, self.driver.timeout)}
            got = self.driver.do(step, values)
            return {"ok": True, "read": got}
        except dr.DriveFailure as e:
            return {"ok": False, "failure": str(e)}

    def stop(self) -> None:
        pass


class RemoteExecutor:
    """A device on another machine: the step goes through the rendezvous to that machine's worker."""

    def __init__(self, rv: Rendezvous, run: str, device: str, timeout: float = 300.0, resend: float = 10.0):
        self.rv, self.run, self.device, self.timeout, self.resend = rv, run, device, timeout, resend
        self.n = 0
        self.resends = 0

    def _k(self, *parts) -> str:
        return "/".join([self.run, self.device, *map(str, parts)])

    def hello(self, timeout: float) -> dict:
        doc = self.rv.get(self._k("hello"), timeout)
        if doc is None:
            raise dr.DriveFailure(f"device {self.device}: no worker said hello within {timeout:.0f}s "
                                  f"(rendezvous key {self._k('hello')})")
        return doc

    def execute(self, step: cp.Step, values: dict, op: str = "do") -> dict:
        self.n += 1
        n = self.n
        end = time.monotonic() + self.timeout + (step.wait_seconds or 0)
        attempt = 0
        while True:
            self.rv.put(self._k("step", n), {"op": op, "attempt": attempt, "step": step_doc(step), "values": values})
            res = self.rv.get(self._k("result", n), min(self.resend, max(0.1, end - time.monotonic())))
            if res is not None:
                return res
            if time.monotonic() >= end:
                return {"ok": False, "failure": f"device {self.device}: no result for step {step.n} within "
                                                f"{self.timeout + (step.wait_seconds or 0):.0f}s ({attempt + 1} sends)"}
            attempt += 1
            self.resends += 1

    def stop(self) -> None:
        self.n += 1
        for _ in range(3):
            self.rv.put(self._k("step", self.n), {"op": "stop", "attempt": 0})


class Worker:
    """Runs on the device's machine: performs the steps the coordinator writes for it, in order."""

    def __init__(self, rv: Rendezvous, run: str, device: str, driver: dr.DeviceDriver, poll: float = 1.0):
        self.rv, self.run, self.device, self.driver, self.poll = rv, run, device, driver, poll
        self.done: dict[int, tuple[int, dict]] = {}

    def _k(self, *parts) -> str:
        return "/".join([self.run, self.device, *map(str, parts)])

    def serve(self, idle_timeout: float = 3600.0, platform: str = "") -> None:
        self.rv.put(self._k("hello"), {"device": self.device, "platform": platform, "t": time.time()})
        n = 1
        last_seen = time.monotonic()
        while time.monotonic() - last_seen < idle_timeout:
            doc = self.rv.get(self._k("step", n), self.poll)
            if doc is None and n == 1:
                # nothing asked yet: say hello again, in case the first one was lost
                self.rv.put(self._k("hello"), {"device": self.device, "platform": platform, "t": time.time()})
                continue
            if doc is None:
                # a step already performed may have been sent again (its result was lost): report it again
                prev = self.rv.get(self._k("step", n - 1), 0) if n > 1 else None
                if prev is not None and n - 1 in self.done and prev.get("attempt", 0) > self.done[n - 1][0]:
                    self.done[n - 1] = (prev["attempt"], self.done[n - 1][1])
                    self.rv.put(self._k("result", n - 1), self.done[n - 1][1])
                continue
            last_seen = time.monotonic()
            if doc.get("op") == "stop":
                return
            step = step_of(doc["step"])
            ex = LocalExecutor(self.driver)
            res = ex.execute(step, doc.get("values") or {}, doc.get("op", "do"))
            self.done[n] = (doc.get("attempt", 0), res)
            self.rv.put(self._k("result", n), res)
            n += 1


# ─── the coordinator ─────────────────────────────────────────────────────────

@dataclass
class RunReport:
    ok: bool = True
    failure: str | None = None
    steps: list[dict] = field(default_factory=list)
    values: dict = field(default_factory=dict)
    observations: dict = field(default_factory=dict)   # recorded, never judged: paths, how long a file took
    seconds: float = 0.0

    def as_dict(self) -> dict:
        return asdict(self)


class Coordinator:
    def __init__(self, executors: dict, log=print, hello_timeout: float = 600.0):
        self.ex, self.log, self.hello_timeout = executors, log, hello_timeout

    def run(self, steps: list[cp.Step], after_step=None) -> RunReport:
        """Drive the dial's steps in order; `after_step(step)`, when given, is called once each step has run."""
        rep = RunReport()
        t0 = time.monotonic()
        devices = sorted({s.device for s in steps if s.device} | {s.other.get("device") for s in steps
                                                                   if s.kind == "agree"} - {None})
        missing = [d for d in devices if d not in self.ex]
        if missing:
            rep.ok, rep.failure = False, f"the plan names device(s) {missing} that no executor drives"
            return rep
        for d in devices:
            try:
                self.ex[d].hello(self.hello_timeout)
            except dr.DriveFailure as e:
                rep.ok, rep.failure = False, str(e)
                return rep
        try:
            for st in steps:
                if st.kind == "agree":
                    a = self.ex[st.device].execute(st, rep.values, op="text")
                    other = cp.Step(st.n, st.other["card"], "read", st.label, inst=st.other["inst"],
                                    tags=st.other["tags"], device=st.other["device"])
                    b = self.ex[st.other["device"]].execute(other, rep.values, op="text")
                    if not (a.get("ok") and b.get("ok")):
                        rep.ok, rep.failure = False, a.get("failure") or b.get("failure")
                        return rep
                    if (a["text"] or "").strip() != (b["text"] or "").strip() or not (a["text"] or "").strip():
                        rep.ok = False
                        rep.failure = (f"step {st.n}: the card says {st.inst} on {st.device} and {st.other['inst']} on "
                                       f"{st.other['device']} draw the same match; the apps drew {a['text']!r} and "
                                       f"{b['text']!r}")
                        return rep
                    rep.steps.append({"n": st.n, "device": st.device, "agree": a["text"]})
                    if after_step is not None:
                        after_step(st)
                    continue
                t1 = time.monotonic()
                res = self.ex[st.device].execute(st, rep.values)
                if not res.get("ok"):
                    rep.ok, rep.failure = False, res.get("failure")
                    return rep
                rep.values.update(res.get("read") or {})
                row = {"n": st.n, "device": st.device, "label": st.label, "seconds": round(time.monotonic() - t1, 2)}
                if st.kind == "wait":
                    # the file assertion: how long this device took to list the file (an observation)
                    rep.observations[f"took.{st.device}.{st.inst}"] = row["seconds"]
                if st.kind == "observe":
                    rep.observations.update(res.get("read") or {})
                rep.steps.append(row)
                if after_step is not None:
                    after_step(st)
            return rep
        finally:
            rep.seconds = round(time.monotonic() - t0, 2)
            for e in self.ex.values():
                e.stop()
