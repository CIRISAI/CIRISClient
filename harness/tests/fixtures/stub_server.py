"""A stand-in for `ciris-server`, for the native provider's and the roll's tests. NOT a node: it answers the handful
of routes the provider reads (/health, node-code, setup status, auth/me, logout), takes the CLI verbs the provider
calls (`identity create`, `claim`, `--version`), and writes what it was started with into its home so a test can
see the flags, the bootstrap and the identity TTL it got. Environment knobs: STUB_VERSION (what --version says),
STUB_LOG_LINE (a line printed at boot: a deny pattern for the roll), STUB_EXIT (exit at once with this code),
STUB_NO_READY (never print `listening`)."""

import json
import os
import secrets
import signal
import sys
import time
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
            if self.path == "/v1/auth/me":
                if tok and self.headers.get("Authorization") == f"Bearer {tok}":
                    return self.send(200, {"username": f"root:person-{port}"})
                return self.send(401, {"detail": "no"})
            return self.send(404, {"detail": self.path})

        def do_POST(self):
            if self.path == "/v1/auth/logout":
                return self.send(200, {"ok": True})
            return self.send(404, {"detail": self.path})

    srv = ThreadingHTTPServer(("127.0.0.1", port + 1), H)
    signal.signal(signal.SIGTERM, lambda *a: (_ for _ in ()).throw(SystemExit(0)))
    if os.environ.get("STUB_LOG_LINE"):
        print(os.environ["STUB_LOG_LINE"], flush=True)
    if not os.environ.get("STUB_NO_READY"):
        print(f"compose phase serve: listening on {listen}", flush=True)
    try:
        srv.serve_forever(poll_interval=0.1)
    except SystemExit:
        pass
    return 0


if __name__ == "__main__":
    sys.exit(main())
