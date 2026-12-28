"""The rig: desktop apps (test mode) on real `ciris-server` nodes, joined only to each other over loopback. See README.md.

Everything it writes is under REALNODE_ROOT: homes, installed servers (`venv<label>`), logs, evidence. Never a real home."""
import json, os, re, secrets, shutil, signal, subprocess, sys, time, uuid, urllib.request, urllib.error
from pathlib import Path
HERE = Path(__file__).resolve().parent
W = HERE.parents[1]                                             # the repository: its driver and its cards
if not os.environ.get("REALNODE_ROOT"): raise SystemExit("REALNODE_ROOT is not set: name an empty scratch folder")
R = Path(os.environ["REALNODE_ROOT"]).resolve(); R.mkdir(parents=True, exist_ok=True)
if R == Path.home() or (R / ".git").exists() or R == Path.home() / "ciris": raise SystemExit(f"{R} is not a scratch folder")
for _d in ("evidence", "media", "router-private"): (R / _d).mkdir(exist_ok=True)
sys.path.insert(0, str(W))
from testing.driver import TestAutomationServer, DriverError  # noqa
HARN = os.environ.get("REALNODE_HARNESS") or shutil.which("ciris-harness") or str(Path(sys.executable).parent / "ciris-harness")
JAR = os.environ.get("APPJAR", "")                              # the desktop app's uber jar
OLD = set(os.environ.get("REALNODE_OLD", "076").split(","))    # labels of servers before 0.7.7: setup asks no router question there
def _password():
    """One made-up password per scratch folder, so that a later script can sign in to a home an earlier one made."""
    f = R / "password"
    if not f.exists(): f.touch(mode=0o600); f.write_text("Local-" + secrets.token_hex(6) + "!1")
    return f.read_text()
PASSWORD = _password()

def http(method, url, token=None, body=None, timeout=60, headers=None):
    data = json.dumps(body).encode() if body is not None else None
    h = {"Content-Type": "application/json"} if data is not None else {}
    if token: h["Authorization"] = "Bearer " + token
    h.update(headers or {})
    try:
        with urllib.request.urlopen(urllib.request.Request(url, method=method, data=data, headers=h), timeout=timeout) as r:
            st, raw = r.status, r.read()
    except urllib.error.HTTPError as e: st, raw = e.code, e.read()
    except Exception as e: return 0, {"error": repr(e)[:300]}
    try: return st, json.loads(raw.decode() or "{}")
    except Exception: return st, {"raw": raw[:500].decode(errors="replace")}

def until(what, fn, timeout, every=1.0, soft=False):
    end = time.monotonic() + timeout; last = None
    while time.monotonic() < end:
        try: last = fn()
        except DriverError as e: last = None; err = e
        if last: return last
        time.sleep(every)
    if soft: return None
    raise SystemExit(f"TIMED OUT {timeout}s waiting for {what}; last={str(last)[:300]}")

def alive(pid):
    try: os.kill(pid, 0); return True
    except OSError: return False

class Dev:
    """One device: a home, a node on (port, port+1), an app on test port."""
    jar = None
    def __init__(self, leg, name, port, test_port=None, ver="new", dial=(), label=None, api_via=None):
        self.leg, self.name, self.port, self.tp = leg, name, port, test_port
        self.dir = R / os.environ.get("RUNROOT", "run") / leg / name; self.dir.mkdir(parents=True, exist_ok=True)
        self.home = self.dir / "home"; self.home.mkdir(exist_ok=True)
        cfg = self.dir / "dev.json"
        self.c = json.loads(cfg.read_text()) if cfg.exists() else {"label": label or f"realnode-{leg}-{name}-{uuid.uuid4().hex[:6]}", "ver": ver}
        self.cfg = cfg; self.dial = list(dial); self.api_via = api_via; self.save()
        self.ev = R / "evidence" / leg; self.ev.mkdir(parents=True, exist_ok=True)
        self.token = None; self.user = f"{name}{leg}".replace("-", "")[:20]
        self.d = TestAutomationServer(f"http://127.0.0.1:{test_port}", timeout=20) if test_port else None
    def save(self): self.cfg.write_text(json.dumps(self.c))
    @property
    def url(self): return f"http://127.0.0.1:{self.port+1}"
    @property
    def venvbin(self): return R / f"venv{self.c['ver']}" / "bin/ciris-server"
    def setver(self, v): self.c["ver"] = v; self.save(); self.shim()
    def shim(self):
        b = self.dir / "bin"; b.mkdir(exist_ok=True); s = b / "ciris-server"
        s.write_text(f"""#!/bin/sh
# never dials a public host: --bootstrap is always explicit
case "$1" in --version|config|identity|identity-paths|claim|login|accord) exec {self.venvbin} "$@";; esac
case " $* " in *" --key-id "*) K="";; *) K="--key-id {self.c['label']}";; esac
echo "$(date -u +%FT%TZ) shim $* $K" >> {self.dir}/shim.log
exec {self.venvbin} "$@" $K --listen 127.0.0.1:{self.port} --bootstrap {','.join(self.dial) or 'none'}
"""); s.chmod(0o755); return b
    def env(self, **kw):
        e = {k: v for k, v in os.environ.items() if not k.startswith(("CIRIS_", "HARNESS_", "GITHUB_"))}
        e.update(CIRIS_HOME=str(self.home), CIRIS_DEVICE_CLASS="laptop", PATH=f"{self.shim()}:{e['PATH']}", **kw); return e
    def _pid(self, what, v=None):
        p = self.dir / f"{what}.pid"
        if v is not None: p.write_text(str(v))
        try: q = int(p.read_text())
        except Exception: return None
        return q if alive(q) else None
    # node alone
    def node_up(self, wait=120, **kw):
        log = open(self.dir / "node.log", "ab")
        p = subprocess.Popen([str(self.shim() / "ciris-server"), "--home", str(self.home)], stdout=log, stderr=subprocess.STDOUT, env=self.env(**kw), cwd=self.home, start_new_session=True)
        self._pid("node", p.pid); self.p = p
        t = time.monotonic(); until(f"{self.name} node health", lambda: http("GET", self.url + "/health", timeout=3)[0] == 200, wait)
        self.say(f"node {self.c['ver']} up in {time.monotonic()-t:.0f}s"); return self
    def listen_pid(self):
        o = subprocess.run(["lsof", "-nP", f"-iTCP:{self.port+1}", "-sTCP:LISTEN", "-t"], capture_output=True, text=True).stdout.split()
        return int(o[0]) if o else None
    def node_down(self, sig=signal.SIGTERM):
        """Only the process listening on this device's own port, and only if its command names this device's home."""
        q = self.listen_pid()
        if not q: return
        cmd = subprocess.run(["ps", "-o", "command=", "-p", str(q)], capture_output=True, text=True).stdout
        assert str(self.home) in cmd, cmd
        os.kill(q, sig)
        try: os.waitpid(q, 0)
        except OSError: pass
        until(f"{self.name} node gone", lambda: not self.listen_pid(), 40, soft=True); self.say("node down")
    # app
    def app_up(self, own_node=True, wait=150, node_url=None, extra=None):
        if not (self.jar or JAR): raise SystemExit("APPJAR is not set: the desktop app's jar")
        log = open(self.dir / "app.log", "ab"); log.write(f"\n=== app start {time.strftime('%T')}\n".encode()); log.flush()
        jh = self.dir / "jhome"; jh.mkdir(exist_ok=True)
        e = self.env(CIRIS_TEST_MODE="true", CIRIS_TEST_PORT=str(self.tp), CIRIS_NODE_URL=node_url or self.url, **(extra or {}))
        p = subprocess.Popen(["java", f"-Duser.home={jh}", f"-Duser.language={os.environ.get('APPLANG', 'en')}", *(["-cp", f"{R}/classes:{self.jar or JAR}", "Win"] if os.environ.get("WIN_H") else ["-jar", str(self.jar or JAR)])], stdout=log, stderr=subprocess.STDOUT, env=e, cwd=self.dir, start_new_session=True)
        self._pid("app", p.pid)
        self.d.wait_for_server(wait); self.d.wait_for_ui(wait); self.say("app up"); return self
    def app_down(self, hard=False):
        q = self._pid("app")
        if q:
            os.kill(q, signal.SIGKILL if hard else signal.SIGTERM)
            try: os.waitpid(q, 0)
            except OSError: pass
            until("app gone", lambda: not alive(q), 25, soft=True)
            if alive(q): os.kill(q, signal.SIGKILL)
        self.say("app down" + (" (killed)" if hard else ""))
    def setup(self, dest="new_id", *a, user=None, timeout=240):
        """First-run setup through the harness's card runner."""
        user = user or self.user; rec = self.ev / f"{self.name}-setup-{int(time.time())}.json"
        r = subprocess.run([str(HARN), "run", dest, "--mode", "node", "--test-url", f"http://127.0.0.1:{self.tp}", "--node-url", self.url, "--username", user, "--password", PASSWORD, "--record", str(rec), "--timeout", "60" if self.c["ver"] in OLD else "25", *a], cwd=W, capture_output=True, text=True, timeout=timeout*2, env={**os.environ, "PYTHONPATH": str(W)})
        (self.ev / (rec.stem + ".txt")).write_text(r.stdout + r.stderr)
        self.say(f"setup {dest} rc={r.returncode} {(r.stdout + r.stderr).strip().splitlines()[-1:] if r.returncode else ''}")
        if self.c["ver"] in OLD: return r.returncode
        if r.returncode and self.has(r"row_setup_apply__act\..*") and self.has("step_setup_review__next.review"):
            f = [e.test_tag for e in self.has(r"row_setup_apply__act\..*")]; self.still("setup-item-failed"); self.say(f"SETUP ITEM FAILED {f}; pressing Try again, then Open")
            self.tap(f[0]); time.sleep(6); self.say(f"after Try again still failed: {[e.test_tag for e in self.has('row_setup_apply__act.*')] or 'no'}"); self.tap("step_setup_review__next.review"); time.sleep(5)
            self.not_now(); return 0 if until("shell", lambda: self.has("destination_chats"), 40, soft=True) else 1
        only_covered = r.returncode and "after the last step the screen had it not drawn" in r.stdout + r.stderr and self.has("btn_direct_connect_not_now")
        if r.returncode and not only_covered: self.still("setup-failed"); return r.returncode
        self.not_now(); sh = until("shell", lambda: self.has("destination_chats"), 30, soft=True)
        if only_covered: self.say(f"the harness's end check failed only because the router question covered the shell; shell after Not now={bool(sh)}")
        return 0 if sh else 1
    def not_now(self, wait=20):
        """The router question: only ever Not now. Then the node's own word that nothing is mapped."""
        q = until("router question", lambda: self.has("btn_direct_connect_not_now"), wait, .5, soft=True)
        if q: self.still("router-question"); self.d.click("btn_direct_connect_not_now"); time.sleep(2)
        self.login(); st, r = self.api("GET", "/v1/self/network/port-mapping"); d = (r or {}).get("data") or r or {}; self.keep("port-mapping", r)
        self.say(f"router question {'answered Not now' if q else 'not shown'}; node: {st} enabled={d.get('enabled')} ask={d.get('ask')} offered={d.get('offered')} state={d.get('state') or d.get('status')}")
        if d.get("enabled"): raise SystemExit("PORT MAPPING IS ON - stopping")
    def login(self, user=None):
        st, b = http("POST", self.url + "/v1/auth/login", None, {"username": user or self.user, "password": PASSWORD})
        self.token = (b or {}).get("access_token") or ((b or {}).get("data") or {}).get("access_token")
        if not self.token: self.say(f"login {st} {str(b)[:300]}")
        return self.token
    def cli(self, *a):
        r = subprocess.run([str(self.venvbin), *a], capture_output=True, text=True, timeout=180, env=self.env()); return r
    def claim_cli(self, announce=True, password=False):
        """A node nobody looks at: claimed over the console, as the harness does it."""
        code = http("GET", self.url + "/v1/federation/node-code")[1]["code"]
        k = ["--home", str(self.home), "--key-id", self.c["label"]]
        pin = until("claim pin", lambda: (http("GET", self.url + "/v1/setup/status")[1].get("data") or {}).get("claim_pin_file"), 90)
        r = self.cli("identity", "create", "--backend", "software", *k); assert r.returncode == 0, r.stderr[-500:]
        r = self.cli("claim", *k, "--node-code", code, "--claim-pin-file", pin, "--target-url", self.url, *(["--owner-username", self.user, "--owner-password", PASSWORD] if password else []))
        g = json.loads(r.stdout[r.stdout.find("{"):]); self.token = g["access_token"]; self.c["person"] = g.get("identity_key_id"); self.save(); st, r = self.api("POST", "/v1/federation/announce", {}) if announce else ("no", None); self.say(f"claimed by {self.c['person']}; announced={st}")
    def login_cli(self):
        r = self.cli("login", "--home", str(self.home), "--key-id", self.c["label"], "--target-url", self.url)
        self.token = json.loads(r.stdout[r.stdout.find("{"):])["access_token"]; return self.token
    def api(self, m, path, body=None, **kw): return http(m, self.url + path, self.token, body, **kw)
    # evidence
    def say(self, s):
        line = f"{time.strftime('%T')} [{self.leg}/{self.name}] {s}"; print(line, flush=True)
        with open(self.ev / "timeline.txt", "a") as f: f.write(line + "\n")
    def keep(self, name, obj):
        (self.ev / f"{self.name}-{name}.json").write_text(json.dumps(obj, indent=1, ensure_ascii=False)); return obj
    def still(self, name):
        p = self.ev / f"{self.name}-{name}.png"; ok = self.d.screenshot(str(p)); (self.ev / f"{self.name}-{name}.tree.txt").write_text(self.text()); return ok
    def text(self): return "\n".join(f"{e.test_tag}\t{e.text or ''}\t@{e.x},{e.y} {e.width}x{e.height}" for e in self.d.tree())
    def has(self, pat):
        rx = re.compile(pat); return [e for e in self.d.tree() if rx.fullmatch(e.test_tag)]
    def tap(self, tag, wait=30):
        until(f"{self.name} {tag}", lambda: self.has(re.escape(tag)), wait, 0.4)
        for _ in range(12):
            try: return self.d.click(tag)
            except DriverError as e:
                if "off" not in str(e).lower() and "visible" not in str(e).lower() and "bounds" not in str(e).lower(): raise
                self.d.scroll_to(tag); time.sleep(.3)
        return self.d.click(tag)
class WithAssistant(Dev):
    """A device whose node is the AI assistant's: `ciris-agent` on its mock model, with its own server folded in (4242, 4243; its own API on 8080).
    That server starts as shipped and would dial the real network, so this runs only in a closed room (`closed_room()`), on Linux.
    `ver` names an installed one: venv<ver>/bin/python has the package `ciris-agent`."""
    def __init__(self, leg, name, test_port, ver):
        super().__init__(leg, name, 4242, test_port, ver=ver)
    def env(self, **kw):
        e = {k: v for k, v in os.environ.items() if not k.startswith(("CIRIS_", "HARNESS_", "GITHUB_", "PYTHON")) and "proxy" not in k.lower()}
        e.update(CIRIS_HOME=str(self.home), CIRIS_DEVICE_CLASS="laptop", CIRIS_MOCK_LLM="true", CIRIS_TRACE_RUN_KIND="qa", PYTHONUNBUFFERED="1", **kw); return e
    def node_up(self, wait=300, **kw):
        no_way_out(); log = open(self.dir / "agent.log", "ab"); t = time.monotonic()
        p = subprocess.Popen([str(R / f"venv{self.c['ver']}/bin/python"), "-m", "ciris_engine.cli", "--adapter", "api", "--port", "8080", "--mock-llm"], stdout=log, stderr=subprocess.STDOUT, env=self.env(**kw), cwd=self.home, start_new_session=True)
        self._pid("node", p.pid); self.p = p
        def ready():
            if p.poll() is not None: raise SystemExit(f"the assistant ended ({p.returncode}): see {self.dir / 'agent.log'}")
            h = http("GET", "http://127.0.0.1:8080/v1/system/health", timeout=3)[1]; h = h.get("data", h) if isinstance(h, dict) else {}
            return h.get("initialization_complete") and http("GET", self.url + "/health", timeout=3)[0] == 200
        until("the assistant and its node", ready, wait); self.say(f"assistant {self.c['ver']} up in {time.monotonic()-t:.0f}s"); return self
    def node_down(self, sig=signal.SIGTERM):
        q = self._pid("node")
        if not q: return
        os.killpg(q, sig)
        try: os.waitpid(q, 0)
        except OSError: pass
        until("the assistant gone", lambda: not alive(q) and not self.listen_pid(), 60, soft=True); self.say("assistant down")
    def setup(self, dest="new_id_with_agent", *a, user=None, timeout=300):
        rec = self.ev / f"{self.name}-setup-{int(time.time())}.json"
        r = subprocess.run([str(HARN), "run", dest, "--mode", "agent", "--test-url", f"http://127.0.0.1:{self.tp}", "--node-url", self.url, "--agent-url", "http://127.0.0.1:8080", "--username", user or self.user, "--password", PASSWORD,
                            "--text", "model=mock:llm", "--text", "api_key=mock", "--text", "base_url=http://127.0.0.1:9/v1", "--record", str(rec), "--timeout", "120", "--no-display-name", *a], cwd=W, capture_output=True, text=True, timeout=timeout * 2, env={**os.environ, "HARNESS_MODEL": "mock:llm", "PYTHONPATH": str(W)})
        (self.ev / (rec.stem + ".txt")).write_text(r.stdout + r.stderr); self.say(f"setup {dest} rc={r.returncode} {(r.stdout + r.stderr).strip().splitlines()[-1:] if r.returncode else ''}")
        self.not_now(); return 0 if until("shell", lambda: self.has("destination_chats"), 90, soft=True) else (r.returncode or 1)
import socket
def closed_room():
    """From here on this process and all it starts reach this computer and nothing else: a network of its own with only the loopback (Linux; needs root,
    or a kernel that lets a user make one). Call it first, before anything is started."""
    import fcntl, struct
    if not hasattr(os, "unshare"): raise SystemExit("a closed room needs Linux and Python 3.12 or later")
    os.unshare(os.CLONE_NEWNET if os.geteuid() == 0 else os.CLONE_NEWUSER | os.CLONE_NEWNET)
    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s: fcntl.ioctl(s, 0x8914, struct.pack("16sH14s", b"lo", 0x1 | 0x40, b""))   # the loopback up: SIOCSIFFLAGS
    no_way_out()
def no_way_out():
    """Ends the round if this process could reach anything beyond this computer. The addresses are reserved for documentation: nobody is behind them."""
    for host in ("192.0.2.1", "198.51.100.1"):
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
            try: s.connect((host, 9))                        # no packet is sent: the kernel only looks for a way there
            except OSError: continue
        raise SystemExit("this computer's network is within reach: the assistant would dial the real one. Not started")
def port_free(p):
    """As the app's PortRelease asks: a bind with no SO_REUSEADDR, so TIME_WAIT counts as held. IPv4 where the machine has no IPv6 (a container)."""
    try: s, any_address = socket.socket(socket.AF_INET6), "::"
    except OSError: s, any_address = socket.socket(socket.AF_INET), ""
    with s:
        if any_address: s.setsockopt(socket.IPPROTO_IPV6, socket.IPV6_V6ONLY, 0)
        try: s.bind((any_address, p)); return True
        except OSError: return False
def settle(d): until("ports free", lambda: port_free(d.port) and port_free(d.port + 1), 90, soft=True)
def procs(d):
    o = subprocess.run(["ps", "-axo", "pid=,command="], capture_output=True, text=True).stdout
    return [l.split()[0] for l in o.splitlines() if f"--home {d.home} " in l + " " and "shim" not in l and "/bin/sh" not in l]
def health(d, tag):
    h = http("GET", d.url + "/health")[1]
    d.say(f"{tag}: mesh={h.get('mesh')} version={h.get('version')} node processes={procs(d)} shim starts={len((d.dir/'shim.log').read_text().splitlines())}"); return h
def close_all(d):
    d.app_down(); time.sleep(1); q = d.listen_pid()
    d.say(f"after app close the node is {'STILL RUNNING pid %s' % q if q else 'gone'}")
    if q: d.node_down()
    settle(d)
def signin(a, user=None):
    """From the sign-in screen to the shell; says what it landed on."""
    if a.has("btn_local_login"): a.tap("btn_local_login")
    until("form", lambda: a.has("input_username"), 20); a.d.input("input_username", user or a.user); a.d.input("input_password", PASSWORD); a.tap("btn_login_submit")
    until("signed in", lambda: a.d.screen() != "Login", 60, soft=True); time.sleep(3); s = a.d.screen(); a.say(f"signed in -> {s}"); return s
def sign_in_again(a):
    """From a page before sign-in (the sign-in screen, its form, Server connection) back to the shell, for real; None, or why not."""
    try:
        if a.has("btn_server_back") and not a.has("destination_me"): a.tap("btn_server_back")
        until("the sign-in screen", lambda: a.has("destination_me|btn_local_login|input_username"), 60, .5)
        if not a.has("destination_me"): signin(a)
        return None if until("the shell", lambda: a.has("destination_me"), 20, .5, soft=True) else f"signing in again ended on {a.d.screen()!r}"
    except (SystemExit, DriverError) as e: return f"signing in again: {str(e)[:200]}"
def reopen(a, **kw):
    a.app_up(**kw); until("first screen", lambda: a.d.screen() not in ("Startup", "", "unknown"), 120); time.sleep(2)
    s = a.d.screen(); a.say(f"app opened on {s}"); return signin(a) if s == "Login" else s
