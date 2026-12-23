"""leg ver base tp: a second node started by hand in the home of a running one; the app with it; the router fields after a fresh setup."""
from rig import *
leg, ver, base, tp = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4]); a = Dev(leg, "a", base, tp, ver=ver); settle(a); w = reopen(a); a.setup() if w == "Setup" else None; time.sleep(4); a.login(); a.still("router-1-after-setup")
print("\n".join(l[:300] for l in a.text().splitlines() if "direct_connect" in l or "sheet" in l)); st, r = a.api("GET", "/v1/self/network/port-mapping"); a.keep("router-1", r); a.say(f"port-mapping before: {st} {json.dumps(r)[:700]}")
if a.has("btn_direct_connect_not_now"): a.tap("btn_direct_connect_not_now"); time.sleep(3)
st, r = a.api("GET", "/v1/self/network/port-mapping"); a.keep("router-2", r); a.say(f"after Not now: {st} {json.dumps(r)[:700]}"); a.still("router-2-not-now")
pid = a.listen_pid(); p = subprocess.run([str(a.venvbin), "--home", str(a.home), "--key-id", a.c["label"], "--listen", f"127.0.0.1:{base+20}", "--bootstrap", "none"], capture_output=True, text=True, timeout=90, env=a.env()); a.say(f"second node by hand in the same home: exit {p.returncode}; first still serves={a.listen_pid() == pid}; said: {(p.stdout + p.stderr).strip()[-400:]}")
health(a, "first node after it"); close_all(a); s = reopen(a); a.login(); a.say(f"question again after a restart: {bool(a.has('btn_direct_connect_.*'))} on {s}"); a.still("router-3-reopened")
# the app opened while another process holds the home on another port
close_all(a); q = subprocess.Popen([str(a.venvbin), "--home", str(a.home), "--key-id", a.c["label"], "--listen", f"127.0.0.1:{base+20}", "--bootstrap", "none"], stdout=(a.dir / "other.log").open("wb"), stderr=subprocess.STDOUT, env=a.env()); time.sleep(12)
n0 = len((a.dir / "shim.log").read_text().splitlines()); a.app_up(); time.sleep(75); a.still("lock-app-beside-another"); a.say(f"app with its home held by another node: screen={a.d.screen()} node starts={len((a.dir/'shim.log').read_text().splitlines())-n0} processes={len(procs(a))} other alive={q.poll() is None}"); print(a.text()[:900]); q.terminate(); q.wait()
