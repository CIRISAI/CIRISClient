"""listen upstream_port log : a proxy between app and node. Holds list reads for the seconds in <log>.delay and logs every overlap of one path;
with <log>.rewrite it makes a real invitation look unproven, or a held item look like a class this app does not know."""
import sys, time, json, threading, http.client, socket, select, re
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
L, U, LOG = int(sys.argv[1]), int(sys.argv[2]), sys.argv[3]; lock = threading.Lock(); open_ = {}; T0 = time.time()
LISTS = re.compile(r"^/v1/(communities|contacts|self/invites|contacts/requests|contacts/connect-requests|self/notes|files|chat/[^/]+/(?:messages|files)|self/community-invites|calls?|federation/peers|setup/owned-nodes)")
def delay():
    try: return float(open(LOG + ".delay").read())
    except Exception: return 0
def log(**k):
    with lock: open(LOG, "a").write(json.dumps({"t": round(time.time() - T0, 2), **k}) + "\n")
class H(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    def log_message(self, *a): pass
    def go(self):
        if self.headers.get("Upgrade"): return self.splice()
        p = self.path.split("?")[0]; key = self.command + " " + p
        with lock: open_[key] = open_.get(key, 0) + 1; n = open_[key]
        t = time.time(); body = self.rfile.read(int(self.headers.get("Content-Length") or 0)) or None; d = delay() if self.command == "GET" and LISTS.match(p) else 0; st = 0; gone = False
        try:
            end = time.time() + d
            while time.time() < end:
                if select.select([self.connection], [], [], min(.2, max(0, end - time.time())))[0] and self.connection.recv(1, socket.MSG_PEEK) == b"":
                    gone = True; self.close_connection = True; return
            c = http.client.HTTPConnection("127.0.0.1", U, timeout=120); c.request(self.command, self.path, body, {k: v for k, v in self.headers.items() if k.lower() not in ("host", "connection", "accept-encoding")})
            r = c.getresponse(); data = r.read(); st = r.status
            try: rw = json.load(open(LOG + ".rewrite"))
            except Exception: rw = None
            if rw and self.command == "GET" and st == 200 and p in ("/v1/self/invites", "/v1/contacts/connect-requests"):
                j = json.loads(data)
                for x in j.get("invites", []):
                    if x.get("is_pair_room"): x.update({"inviter_proven": rw["proven"], "chat_with": None, "claims_to_be": rw["claims"]})
                for x in j.get("requests", []):
                    if x.get("direction") == "in": x.update({"inviter_proven": rw["proven"], "key_id": rw["claims"]})
                data = json.dumps(j).encode()
            if rw and rw.get("flagclass") and self.command == "GET" and st == 200 and re.search(r"/(messages|files|moderation)", p): data = data.replace(b'"infohazard"', json.dumps(rw["flagclass"]).encode())
            self.send_response(st)
            for k, v in r.getheaders():
                if k.lower() not in ("transfer-encoding", "content-length", "connection"): self.send_header(k, v)
            self.send_header("Content-Length", str(len(data))); self.end_headers(); self.wfile.write(data); c.close()
        except Exception as e: self.close_connection = True; log(key=key, error=repr(e)[:120])
        finally:
            with lock: open_[key] -= 1
            log(key=key, open=n, took=round(time.time() - t, 2), status=st, list=bool(d), cancelled=gone)
    do_GET = do_POST = do_PUT = do_DELETE = do_PATCH = go
    def splice(self):
        up = socket.create_connection(("127.0.0.1", U)); up.sendall((f"{self.command} {self.path} HTTP/1.1\r\n" + "".join(f"{k}: {v}\r\n" for k, v in self.headers.items()) + "\r\n").encode()); log(key="WS " + self.path.split("?")[0], open=1)
        s = self.connection
        try:
            while True:
                for x in select.select([s, up], [], [], 60)[0]:
                    b = x.recv(65536)
                    if not b: return
                    (up if x is s else s).sendall(b)
        except OSError: pass
        finally: up.close(); self.close_connection = True
class S(ThreadingHTTPServer):
    daemon_threads = True
    def handle_error(self, *a): pass
S(("127.0.0.1", L), H).serve_forever()
