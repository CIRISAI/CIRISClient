"""A stand-in for `ciris-server`, for the native provider's and the roll's tests. NOT a node: it answers the handful
of routes the provider reads (/health, node-code, setup status, auth/me, logout), takes the CLI verbs the provider
calls (`identity create`, `claim`, `--version`), and writes what it was started with into its home so a test can
see the flags, the bootstrap and the identity TTL it got. Environment knobs: STUB_VERSION (what --version says),
STUB_LOG_LINE (a line printed at boot: a deny pattern for the roll), STUB_EXIT (exit at once with this code),
STUB_NO_READY (never print `listening`).

For peer_churn (the seat_peer_memory case) it is also a seat and a peer: a stub started with `--bootstrap X` opens a
"session" on X (POST /stub/session on X's read API, naming its key), and the seat then answers 200 on
`GET /v1/federation/peers/<key>`, counts the session in `metrics_totals.mesh_node_repl_started`, and grows its
`mallinfo2.uordblks` per session, kept until it exits. STUB_MEM: `grow` (STUB_MEM_PER_SESSION bytes a session,
default 2 MB), `flat` (a few bytes), anything else `mallinfo2: null` with a note, as a non-glibc build answers.
STUB_NO_ARRIVE: a peer opens no session (the seat never knows it)."""

import json
import os
import secrets
import signal
import sys
import threading
import time
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path


def arg(name, default=None):
    a = sys.argv
    return a[a.index(name) + 1] if name in a else default


def main():
    argv = sys.argv[1:]
    if argv[:1] == ["--version"]:
        print(f"ciris-server {os.environ.get('STUB_VERSION', '0.6.7')}")
        print("persist 0 (stub)")
        return 0
    home = Path(arg("--home", "."))
    if argv[:2] == ["identity", "create"]:
        d = home / "identity" / "user"
        d.mkdir(parents=True, exist_ok=True)
        (d / "active_user_alias").write_text("owner", encoding="utf-8")
        (home / "identity" / "ttl").write_text(os.environ.get("CIRIS_NODE_IDENTITY_TTL_S", ""), encoding="utf-8")
        return 0
    if argv[:1] == ["claim"]:
        tok = "eyJstub" + secrets.token_hex(12)
        (home / "token").write_text(tok, encoding="utf-8")
        print("claimed\n" + json.dumps({"access_token": tok, "ttl": os.environ.get("CIRIS_NODE_IDENTITY_TTL_S")}))
        return 0
    if os.environ.get("STUB_EXIT"):
        print("stub: exiting as told", flush=True)
        return int(os.environ["STUB_EXIT"])
    listen = arg("--listen", "127.0.0.1:4243")
    port = int(listen.rsplit(":", 1)[1])
    home.mkdir(parents=True, exist_ok=True)
    boots = home / "boots.jsonl"
    with boots.open("a", encoding="utf-8") as fh:
        fh.write(json.dumps({"argv": argv, "pid": os.getpid(), "ttl": os.environ.get("CIRIS_NODE_IDENTITY_TTL_S"),
                             "forwarders": os.environ.get("CIRIS_MAIL_FORWARDERS"),
                             "version": os.environ.get("STUB_VERSION", "0.6.7")}) + "\n")
    (home / "data.db").write_text("rows", encoding="utf-8")
    pin = home / "claim.pin"
    pin.write_text("123456", encoding="utf-8")

    sessions = {"n": 0, "keys": set()}
    mem = os.environ.get("STUB_MEM", "")
    per = int(os.environ.get("STUB_MEM_PER_SESSION", "2000000")) if mem == "grow" else 64
    bootstrap = [b for b in (arg("--bootstrap", "none") or "none").split(",") if b and b != "none"]

    def memory():
        if mem not in ("grow", "flat"):
            return {"mallinfo2": None, "note": "mallinfo2 is glibc-only; this build is not gnu", "proc": {}}
        return {"mallinfo2": {"uordblks": 10_000_000 + sessions["n"] * per, "hblkhd": 0},
                "proc": {"RssAnon": f"{20_000 + sessions['n'] * per // 1024} kB"}}

    class H(BaseHTTPRequestHandler):
        def log_message(self, *a):
            pass

        def send(self, code, doc):
            body = json.dumps(doc).encode("utf-8")
            self.send_response(code)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def do_GET(self):
            tok = (home / "token").read_text(encoding="utf-8") if (home / "token").exists() else None
            if self.path == "/health":
                return self.send(200, {"ok": True})
            if self.path == "/v1/federation/node-code":
                return self.send(200, {"key_id": f"node-{port}", "code": f"code-{port}"})
            if self.path == "/v1/setup/status":
                return self.send(200, {"data": {"claim_pin_file": str(pin)}})
            if self.path == "/v1/node/diagnostics/memory":
                return self.send(200, memory())
            if self.path == "/v1/federation/metrics":
                started = sessions["n"] + (1 if bootstrap and not os.environ.get("STUB_NO_ARRIVE") else 0)
                return self.send(200, {"data": {"metrics_totals": {
                    "mesh_node_repl_started": started, "mesh_node_repl_ended": 0,
                    "mesh_row_received": 1 if bootstrap else 0}}})
            if self.path.startswith("/v1/federation/peers/"):
                key = self.path.rsplit("/", 1)[1]
                return self.send(200 if key in sessions["keys"] else 404, {"peer": key})
            if self.path == "/v1/auth/me":
                if tok and self.headers.get("Authorization") == f"Bearer {tok}":
                    return self.send(200, {"username": f"root:person-{port}"})
                return self.send(401, {"detail": "no"})
            return self.send(404, {"detail": self.path})

        def do_POST(self):
            if self.path == "/v1/auth/logout":
                return self.send(200, {"ok": True})
            if self.path == "/v1/federation/announce":
                return self.send(200, {"ok": True})
            if self.path == "/stub/session":
                n = int(self.headers.get("Content-Length") or 0)
                key = json.loads(self.rfile.read(n) or b"{}").get("key")
                sessions["n"] += 1
                sessions["keys"].add(key)
                return self.send(200, {"ok": True})
            return self.send(404, {"detail": self.path})

    srv = ThreadingHTTPServer(("127.0.0.1", port + 1), H)
    signal.signal(signal.SIGTERM, lambda *a: (_ for _ in ()).throw(SystemExit(0)))
    if os.environ.get("STUB_LOG_LINE"):
        print(os.environ["STUB_LOG_LINE"], flush=True)
    if not os.environ.get("STUB_NO_READY"):
        print(f"compose phase serve: listening on {listen}", flush=True)
    def open_sessions():
        for b in bootstrap:
            host, p = b.rsplit(":", 1)
            req = urllib.request.Request(f"http://{host}:{int(p) + 1}/stub/session", method="POST",
                                         data=json.dumps({"key": f"node-{port}"}).encode("utf-8"),
                                         headers={"Content-Type": "application/json"})
            try:
                urllib.request.urlopen(req, timeout=5).read()
            except OSError:
                pass
    if bootstrap and not os.environ.get("STUB_NO_ARRIVE"):
        threading.Timer(0.2, open_sessions).start()
    try:
        srv.serve_forever(poll_interval=0.1)
    except SystemExit:
        pass
    return 0


if __name__ == "__main__":
    sys.exit(main())
