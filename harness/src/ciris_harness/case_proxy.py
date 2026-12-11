"""A case proxy: a real node, with ONE route answered the way one card case says.

    python3 -m ciris_harness.case_proxy --upstream http://127.0.0.1:4243 --listen 4481

WHY A PROXY AND NOT A FAKE NODE. A card case is `CSD-008 notes=failed`: one read,
one outcome. Everything else the screen needs (a session, the shell, the other
reads) must be a real node's, or the test proves the harness and not the app.
So the app is pointed at this proxy, the proxy passes every request through to
the node untouched, and for the ONE armed route it answers itself.

What an armed answer is (`Answer`):

    drop      no answer: the connection is closed with nothing written. This is
              the standard's `failed` ("nothing readable arrived").
    status    a status and a body, written by the proxy. A bare 404 (`not_served`),
              a refusal (a non-2xx with `{<keyed_on>: <id>, ...}`), an empty shape.
    pass      the node's own answer (the case is only being WATCHED: `seen`).

WEBSOCKETS ARE TUNNELLED, never answered: an `Upgrade: websocket` request is
replayed to the node on a raw socket and the two sockets are piped both ways
until either closes. A case cannot arm a WebSocket route (arming one is
refused with a 400), because "no answer" on a socket that upgrades is not the
read outcome the card models.

THE CONTROL ENDPOINT is a second listener, on 127.0.0.1 only, on its own port
(`--control`, default listen+1), so nothing the app is told can reach it:

    GET  /health            {"ok": true, "upstream": ..., "armed": <case id or null>}
    POST /arm               {"id", "verb", "path", "answer": {...}, "times": n|null}
    POST /queue             {"id", "steps": [{"verb", "path", "answer", "times": n (default 1), "after": k}, ...]}
    POST /disarm            -> what was armed (or queued) and what it answered
    GET  /seen              every request since the last arm (or since start)

A QUEUE is an ordered schedule of armed answers, for a path that carries more than one: "the third write gets no
answer, then the read after it says owned" is

    [{"verb": "POST", "path": "/v1/setup/claim-remote", "after": 2, "answer": {"kind": "drop"}},
     {"verb": "GET",  "path": "/v1/setup/owned-nodes", "answer": {"kind": "status", "status": 200, "body": {...}}}]

Only the HEAD of the queue is armed. `after: k` lets the first k requests that match it through to the node; the
next `times` matching requests get its answer, and then the next entry becomes the head. A request that does not
match the head passes through, so an entry never fires before the one in front of it. A single `/arm` and a queue
are one or the other: arming replaces a queue, queueing replaces an arm, and `/disarm` clears both. `/seen` and
`/health` carry `queue: {"at": i, "of": n}` while a queue is set.

Stdlib only. The proxy holds no credentials and logs no header values: `seen`
records the verb, the path WITHOUT its query, and what was done with it.
"""

from __future__ import annotations

import argparse
import http.client
import json
import re
import select
import socket
import struct
import threading
import time
from dataclasses import dataclass, field
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlsplit

#: Hop-by-hop headers (RFC 9110 §7.6.1): never forwarded, either way.
HOP = frozenset({"connection", "keep-alive", "proxy-authenticate", "proxy-authorization", "te", "trailer",
                 "transfer-encoding", "upgrade", "proxy-connection"})
ANSWER_KINDS = ("drop", "status", "pass")
VERBS = ("GET", "POST", "PUT", "PATCH", "DELETE")


class ArmError(ValueError):
    """An arm request the proxy refuses, with the member that is wrong."""


def path_regex(template: str) -> re.Pattern:
    """`/v1/contacts/{key_id}` -> a pattern over a request path with no query. `{name}` is one segment."""
    if not template.startswith("/"):
        raise ArmError(f"path `{template}` does not start with /")
    parts = []
    for seg in template.strip("/").split("/"):
        parts.append(r"[^/]+" if re.fullmatch(r"\{[a-z_][a-z0-9_]*\}", seg) else re.escape(seg))
    return re.compile("/" + "/".join(parts) + "/?")


@dataclass
class Answer:
    kind: str
    status: int = 0
    body: object = None
    headers: dict = field(default_factory=dict)
    delay: float = 0.0

    @classmethod
    def of(cls, d: dict) -> "Answer":
        if not isinstance(d, dict) or d.get("kind") not in ANSWER_KINDS:
            raise ArmError(f"answer.kind must be one of {ANSWER_KINDS}")
        a = cls(kind=d["kind"], status=int(d.get("status") or 0), body=d.get("body"),
                headers=dict(d.get("headers") or {}), delay=float(d.get("delay") or 0.0))
        if a.kind == "status" and not 100 <= a.status <= 599:
            raise ArmError("answer.kind `status` needs a status between 100 and 599")
        if a.kind != "status" and (a.status or a.body is not None):
            raise ArmError(f"answer.kind `{a.kind}` carries no status and no body")
        return a


@dataclass
class Armed:
    id: str
    verb: str
    path: str
    answer: Answer
    times: int | None = None      # None: every matching request while armed
    hits: int = 0
    rx: re.Pattern = field(default=None, repr=False)  # type: ignore[assignment]
    after: int = 0                # matching requests let through before this one answers (a queue entry)
    passed: int = 0

    @classmethod
    def of(cls, d: dict) -> "Armed":
        for k in ("id", "verb", "path", "answer"):
            if k not in d:
                raise ArmError(f"arm: `{k}` is missing")
        verb = str(d["verb"]).upper()
        if verb not in VERBS:
            raise ArmError(f"arm: verb `{verb}` is not one of {VERBS}")
        times = d.get("times")
        if times is not None and (not isinstance(times, int) or times < 1):
            raise ArmError("arm: `times` is a positive integer or null")
        after = d.get("after", 0)
        if not isinstance(after, int) or after < 0:
            raise ArmError("arm: `after` is a non-negative integer")
        return cls(id=str(d["id"]), verb=verb, path=str(d["path"]), answer=Answer.of(d["answer"]),
                   times=times, rx=path_regex(str(d["path"])), after=after)

    def matches(self, verb: str, path: str) -> bool:
        return verb == self.verb and self.rx.fullmatch(path) is not None and (self.times is None or self.hits < self.times)


class CaseState:
    """What is armed and what was asked. One lock; every method is a few statements."""

    def __init__(self, upstream: str):
        u = urlsplit(upstream)
        if u.scheme != "http" or not u.hostname or not u.port:
            raise ValueError(f"upstream must be http://host:port, got {upstream!r}")
        self.upstream = upstream.rstrip("/")
        self.host, self.port = u.hostname, u.port
        self.lock = threading.Lock()
        self.armed: Armed | None = None
        self.queue: list[Armed] = []
        self.queue_id: str | None = None
        self.at = 0
        self.seen: list[dict] = []
        self.last: dict | None = None

    def arm(self, d: dict) -> dict:
        a = Armed.of(d)
        with self.lock:
            self.armed, self.seen = a, []
            self.queue, self.queue_id, self.at = [], None, 0
        return {"armed": a.id, "verb": a.verb, "path": a.path, "answer": a.answer.kind}

    def enqueue(self, d: dict) -> dict:
        """An ordered schedule of armed answers (see the module docstring)."""
        if not isinstance(d, dict) or "id" not in d or not isinstance(d.get("steps"), list) or not d["steps"]:
            raise ArmError("queue: `id` and a non-empty `steps` list are needed")
        steps = []
        for i, st in enumerate(d["steps"]):
            if not isinstance(st, dict):
                raise ArmError(f"queue: step {i} is not a mapping")
            st = {"id": f"{d['id']}#{i}", "times": 1, **st}
            try:
                steps.append(Armed.of(st))
            except ArmError as e:
                raise ArmError(f"queue step {i}: {e}") from None
        with self.lock:
            self.armed, self.seen = None, []
            self.queue, self.queue_id, self.at = steps, str(d["id"]), 0
        return {"queued": str(d["id"]), "steps": len(steps)}

    def disarm(self) -> dict:
        with self.lock:
            a, self.armed = self.armed, None
            q, self.queue = self.queue, []
            qid, self.queue_id = self.queue_id, None
            at, self.at = self.at, 0
            self.last = None if a is None else {"id": a.id, "hits": a.hits}
            out = {"disarmed": a.id if a else qid, "hits": a.hits if a else sum(x.hits for x in q),
                   "seen": list(self.seen)}
            if q:
                out["queue"] = {"at": at, "of": len(q), "hits": [x.hits for x in q]}
            return out

    def take(self, verb: str, path: str) -> Answer | None:
        """The answer the proxy gives itself, or None to pass through. Counts the hit."""
        with self.lock:
            if self.queue:
                if self.at >= len(self.queue):
                    return None
                head = self.queue[self.at]
                if not head.matches(verb, path):
                    return None
                if head.passed < head.after:
                    head.passed += 1
                    return None
                head.hits += 1
                if head.times is not None and head.hits >= head.times:
                    self.at += 1
                return head.answer
            a = self.armed
            if a is None or not a.matches(verb, path):
                return None
            a.hits += 1
            return a.answer

    def note(self, verb: str, path: str, did: str, status: int | None) -> None:
        with self.lock:
            self.seen.append({"verb": verb, "path": path, "did": did, "status": status, "t": round(time.time(), 3)})

    def snapshot(self) -> dict:
        with self.lock:
            a = self.armed
            out = {"armed": a.id if a else self.queue_id, "hits": a.hits if a else sum(x.hits for x in self.queue),
                   "seen": list(self.seen)}
            if self.queue:
                out["queue"] = {"at": self.at, "of": len(self.queue)}
            return out


def _pipe(a: socket.socket, b: socket.socket, idle: float = 3600.0) -> None:
    socks = [a, b]
    try:
        while True:
            ready, _, bad = select.select(socks, [], socks, idle)
            if bad or not ready:
                return
            for s in ready:
                data = s.recv(65536)
                if not data:
                    return
                (b if s is a else a).sendall(data)
    except OSError:
        return
    finally:
        for s in socks:
            try:
                s.close()
            except OSError:
                pass


def handler_for(state: CaseState):
    class Handler(BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"
        server_version = "case-proxy"
        sys_version = ""

        def log_message(self, fmt: str, *args) -> None:  # quiet: `seen` is the record
            pass

        # ── the three things a request can become ────────────────────────────
        def _drop(self) -> None:
            """No answer. SO_LINGER 0 makes the close a reset, so a client cannot read an
            orderly empty response as one: it gets what a dead node gives."""
            self.close_connection = True
            try:
                self.connection.setsockopt(socket.SOL_SOCKET, socket.SO_LINGER, struct.pack("ii", 1, 0))
                self.connection.close()
            except OSError:
                pass

        def _own(self, ans: Answer) -> None:
            body = ans.body
            if body is None:
                payload, ctype = b"", None
            elif isinstance(body, (dict, list)):
                payload, ctype = json.dumps(body).encode(), "application/json"
            else:
                payload, ctype = str(body).encode(), "text/plain; charset=utf-8"
            self.send_response(ans.status)
            if ctype:
                self.send_header("Content-Type", ctype)
            for k, v in ans.headers.items():
                self.send_header(str(k), str(v))
            self.send_header("Content-Length", str(len(payload)))
            self.end_headers()
            if self.command != "HEAD":
                self.wfile.write(payload)

        def _tunnel(self, path: str) -> None:
            up = socket.create_connection((state.host, state.port), timeout=10)
            up.settimeout(None)
            head = f"{self.command} {self.path} {self.request_version}\r\n"
            for k, v in self.headers.items():
                head += f"{k}: {state.host}:{state.port}\r\n" if k.lower() == "host" else f"{k}: {v}\r\n"
            up.sendall((head + "\r\n").encode("latin-1"))
            state.note(self.command, path, "tunnel", None)
            self.close_connection = True
            self.connection.settimeout(None)
            _pipe(self.connection, up)

        def _forward(self, path: str) -> None:
            length = int(self.headers.get("Content-Length") or 0)
            body = self.rfile.read(length) if length else None
            conn = http.client.HTTPConnection(state.host, state.port, timeout=120)
            try:
                headers = {k: v for k, v in self.headers.items() if k.lower() not in HOP and k.lower() != "host"}
                headers["Host"] = f"{state.host}:{state.port}"
                conn.request(self.command, self.path, body=body, headers=headers)
                r = conn.getresponse()
            except OSError as e:
                state.note(self.command, path, f"upstream-unreachable:{type(e).__name__}", None)
                conn.close()
                self._drop()    # the node gave no answer; the proxy invents none
                return
            try:
                state.note(self.command, path, "pass", r.status)
                self.send_response(r.status, r.reason)
                known = r.getheader("Content-Length")
                for k, v in r.getheaders():
                    if k.lower() not in HOP and k.lower() not in ("content-length", "server", "date"):
                        self.send_header(k, v)
                bodiless = self.command == "HEAD" or r.status in (204, 304) or 100 <= r.status < 200
                if known is not None:
                    self.send_header("Content-Length", known)
                elif not bodiless:
                    self.send_header("Transfer-Encoding", "chunked")
                self.end_headers()
                if bodiless:
                    return
                while True:   # streamed as it arrives: an event stream is not buffered to its end
                    chunk = r.read1(65536)
                    if not chunk:
                        break
                    self.wfile.write(chunk if known is not None else b"%x\r\n%s\r\n" % (len(chunk), chunk))
                    self.wfile.flush()
                if known is None:
                    self.wfile.write(b"0\r\n\r\n")
            except OSError:
                self.close_connection = True
            finally:
                conn.close()

        def _any(self) -> None:
            path = urlsplit(self.path).path
            if (self.headers.get("Upgrade") or "").lower() == "websocket":
                self._tunnel(path)
                return
            ans = state.take(self.command, path)
            if ans is None or ans.kind == "pass":
                self._forward(path)
                return
            length = int(self.headers.get("Content-Length") or 0)
            if length:
                self.rfile.read(length)      # the write's body is read, then not answered
            if ans.delay:
                time.sleep(ans.delay)
            if ans.kind == "drop":
                state.note(self.command, path, "drop", None)
                self._drop()
            else:
                state.note(self.command, path, "own", ans.status)
                self._own(ans)

        do_GET = do_POST = do_PUT = do_PATCH = do_DELETE = do_HEAD = do_OPTIONS = _any

    return Handler


def control_for(state: CaseState):
    class Control(BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"

        def log_message(self, fmt: str, *args) -> None:
            pass

        def _send(self, status: int, doc: dict) -> None:
            payload = json.dumps(doc).encode()
            self.send_response(status)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(payload)))
            self.end_headers()
            self.wfile.write(payload)

        def do_GET(self) -> None:
            if self.path == "/health":
                self._send(200, {"ok": True, "upstream": state.upstream, **{k: v for k, v in state.snapshot().items() if k != "seen"}})
            elif self.path == "/seen":
                self._send(200, state.snapshot())
            else:
                self._send(404, {"error": "case_proxy.no_such_control_route"})

        def do_POST(self) -> None:
            length = int(self.headers.get("Content-Length") or 0)
            raw = self.rfile.read(length) if length else b"{}"
            if self.path == "/disarm":
                self._send(200, state.disarm())
                return
            if self.path not in ("/arm", "/queue"):
                self._send(404, {"error": "case_proxy.no_such_control_route"})
                return
            try:
                doc = json.loads(raw)
                self._send(200, state.arm(doc) if self.path == "/arm" else state.enqueue(doc))
            except (ArmError, json.JSONDecodeError, TypeError, ValueError) as e:
                self._send(400, {"error": "case_proxy.bad_arm", "detail": str(e)})

    return Control


class CaseProxy:
    """The two listeners, started in threads. `listen=0` / `control=0` take ephemeral ports (tests)."""

    def __init__(self, upstream: str, listen: int = 0, control: int = 0, bind: str = "127.0.0.1"):
        self.state = CaseState(upstream)
        ThreadingHTTPServer.daemon_threads = True
        self.proxy = ThreadingHTTPServer((bind, listen), handler_for(self.state))
        # 127.0.0.1 ONLY, whatever `bind` is: the control endpoint decides what the app is told
        self.control = ThreadingHTTPServer(("127.0.0.1", control), control_for(self.state))
        self._threads: list[threading.Thread] = []

    @property
    def url(self) -> str:
        return f"http://127.0.0.1:{self.proxy.server_address[1]}"

    @property
    def control_url(self) -> str:
        return f"http://127.0.0.1:{self.control.server_address[1]}"

    def start(self) -> "CaseProxy":
        for srv in (self.proxy, self.control):
            t = threading.Thread(target=srv.serve_forever, kwargs={"poll_interval": 0.05}, daemon=True)
            t.start()
            self._threads.append(t)
        return self

    def stop(self) -> None:
        for srv in (self.proxy, self.control):
            srv.shutdown()
            srv.server_close()


class Control:
    """The client of the control endpoint: what the case runner holds."""

    def __init__(self, url: str):
        self.url = url.rstrip("/")

    def _call(self, method: str, route: str, body: dict | None = None) -> dict:
        u = urlsplit(self.url)
        conn = http.client.HTTPConnection(u.hostname, u.port, timeout=10)
        try:
            data = json.dumps(body).encode() if body is not None else None
            conn.request(method, route, body=data, headers={"Content-Type": "application/json"} if data else {})
            r = conn.getresponse()
            doc = json.loads(r.read() or b"{}")
            if r.status != 200:
                raise ArmError(f"{method} {route} -> {r.status}: {doc.get('detail') or doc.get('error')}")
            return doc
        finally:
            conn.close()

    def health(self) -> dict:
        return self._call("GET", "/health")

    def arm(self, case_id: str, verb: str, path: str, answer: dict, times: int | None = None) -> dict:
        return self._call("POST", "/arm", {"id": case_id, "verb": verb, "path": path, "answer": answer, "times": times})

    def queue(self, queue_id: str, steps: list[dict]) -> dict:
        """Arm an ordered schedule: each step {verb, path, answer, times=1, after=0}; see the module docstring."""
        return self._call("POST", "/queue", {"id": queue_id, "steps": steps})

    def disarm(self) -> dict:
        return self._call("POST", "/disarm", {})

    def seen(self) -> dict:
        return self._call("GET", "/seen")


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--upstream", required=True, help="the real node's read API, http://host:port")
    ap.add_argument("--listen", type=int, required=True, help="the port the app is pointed at")
    ap.add_argument("--control", type=int, help="the control port (default: listen+1); always 127.0.0.1")
    ap.add_argument("--bind", default="127.0.0.1", help="the proxy's bind address (the control endpoint ignores this)")
    args = ap.parse_args(argv)
    p = CaseProxy(args.upstream, args.listen, args.control or args.listen + 1, bind=args.bind).start()
    print(f"case proxy: {p.url} -> {args.upstream}; control {p.control_url}", flush=True)
    try:
        while True:
            time.sleep(3600)
    except KeyboardInterrupt:
        p.stop()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
