"""ver base tp jar : the app's node frozen from its first moment for 3 minutes, then let go; then a node killed during its start."""
from rig import *
ver, base, tp, jar = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), sys.argv[4]; a = Dev("still", "a", base, tp, ver=ver); a.jar = jar; settle(a); w = reopen(a); assert w != "Setup" or a.setup() == 0; close_all(a); import threading
def starts(): return len((a.dir / "shim.log").read_text().splitlines())
def text(): return {e.test_tag: e.text for e in a.d.tree() if re.search("startup|status|wait|error|retry", e.test_tag)}
def go(): threading.Thread(target=lambda: a.app_up(), daemon=True).start(); q = until("node process", lambda: procs(a), 60, .01); return [int(x) for x in q]
n0 = starts(); q = go(); [os.kill(x, signal.SIGSTOP) for x in q]; t = time.monotonic(); a.say(f"node {q} frozen at its start"); last = None; shot = 0
while time.monotonic() - t < 180:
    try: s_ = [a.d.screen(), text()]
    except DriverError: s_ = None
    k = re.sub(r"\d+", "#", json.dumps(s_));
    if k != last or time.monotonic() - t > shot: a.say(f"+{time.monotonic()-t:.0f}s {json.dumps(s_)[:330]} starts={starts()-n0} processes={len(procs(a))}"); (a.still(f"still-{int(time.monotonic()-t):03d}") if s_ else None); last = k; shot = time.monotonic() - t + 40
    time.sleep(1)
[os.kill(x, signal.SIGCONT) for x in q]; t = time.monotonic(); g = until("goes on", lambda: a.d.screen() in ("Login", "CommunityChats") and a.d.screen(), 60, .5, soft=True); a.still("still-let-go"); a.say(f"RESULT let go: {g or 'NOT going on by itself'} after {time.monotonic()-t:.1f}s; node starts {starts()-n0} (one expected); processes {procs(a)}"); health(a, "after"); close_all(a)
for ms in (0, 300, 700):
    n0 = starts(); q = go(); time.sleep(ms / 1000); [os.kill(x, 9) for x in q]; t = time.monotonic(); g = until("goes on", lambda: a.d.screen() in ("Login", "CommunityChats") and a.d.screen(), 240, .3, soft=True); a.still(f"killed-{ms}"); a.say(f"RESULT killed {ms} ms into its start: {g or 'NOT going on'} after {time.monotonic()-t:.1f}s with no press; node starts {starts()-n0} (two expected); {text()}"); health(a, "after"); close_all(a)
