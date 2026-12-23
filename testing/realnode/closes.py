"""leg name port tp ver n: the app opened and closed n times, reopened at once each time; then its node killed by pid: is it revived, once."""
from rig import *
leg, name, port, tp, ver, n = sys.argv[1:7]; a = Dev(leg, name, int(port), int(tp), ver=ver, dial=sys.argv[7:]); settle(a)
w = reopen(a); (a.setup() if w == "Setup" else None); left = err = 0
for i in range(int(n)):
    if i % 3 == 2: a.d.tree()
    a.app_down(); time.sleep(2.5); q = procs(a); left += bool(q); a.say(f"close {i+1}: nodes left {q or 'none'}")
    if q: a.node_down()
    t = time.monotonic(); a.app_up(); r = until("first", lambda: (a.d.screen() not in ("Startup", "", "unknown") and a.d.screen()) or (a.has("btn_startup_retry") and "START ERROR"), 90, .5, soft=True); err += r == "START ERROR"; a.say(f"reopened at once: {r} after {time.monotonic()-t:.0f}s"); time.sleep((i % 4) * 2)
    if r == "START ERROR": a.still(f"reopen-error-{i}")
a.say(f"TOTAL {n} closes on {ver}: nodes left {left}; start errors on an immediate reopen {err}")
time.sleep(5); n0 = len((a.dir / "shim.log").read_text().splitlines()); q = a.listen_pid(); os.kill(q, signal.SIGKILL); t = time.monotonic(); a.say(f"node {q} killed"); b = until("revived", lambda: http("GET", a.url + "/health", timeout=2)[0] == 200, 120, 1, soft=True); time.sleep(40)
a.say(f"revived={bool(b)} in {time.monotonic()-t-40:.0f}s; node starts={len((a.dir/'shim.log').read_text().splitlines())-n0}; processes={len(procs(a))}; screen={a.d.screen()}"); health(a, "after revive"); close_all(a)
