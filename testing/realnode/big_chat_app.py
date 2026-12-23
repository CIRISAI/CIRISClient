"""N ver tp : the app on the kept home with N messages: how long until its chat is drawn, how it scrolls, a message sent and received in it."""
from legs import *
import shutil, statistics
N, ver, tp = int(sys.argv[1]), sys.argv[2], int(sys.argv[3]); KEEP = R / f"big/n{N}"; base = 4720 if N < 1000 else 4760; leg = f"n{N}"; run = R / f"run/{leg}"; shutil.rmtree(run, ignore_errors=True); shutil.copytree(KEEP, run, symlinks=True); room = (KEEP / "room").read_text()
for f in run.glob("*/dev.json"): f.write_text(json.dumps({**json.loads(f.read_text()), "ver": ver}))
s = Dev(leg, "s", base, ver=ver); a = Dev(leg, "a", base + 4, tp, ver=ver, dial=[f"127.0.0.1:{base}"]); b = Dev(leg, "b", base + 8, ver=ver, dial=[f"127.0.0.1:{base}"]); a.user = "biga"
for d in (s, b): d.node_up(); d.login_cli()
def rss(): q = a._pid("app"); return int(subprocess.run(["ps", "-o", "rss=", "-p", str(q)], capture_output=True, text=True).stdout or 0) // 1024
def cpu(): q = a._pid("app"); return subprocess.run(["ps", "-o", "%cpu=,time=", "-p", str(q)], capture_output=True, text=True).stdout.strip()
reopen(a); a.login(); a.not_now(5) if a.has("btn_direct_connect_not_now") else None; time.sleep(20); a.tap("destination_chats"); f = until("row", lambda: a.has(r"btn_community_chats_open_pair\..*"), 60); m0 = rss(); msgs = lambda: a.has(r"chat_msg_[0-9a-f]{64}")
for i in range(3):
    t = time.monotonic(); a.d.click(f[0].test_tag); fst = until("any message", lambda: msgs(), 120, .05, soft=True); t1 = time.monotonic() - t; last = until("the newest", lambda: any(f"message {N-1:04d}" in (e.text or "") for e in msgs()) or None, 90, .1, soft=True); t2 = time.monotonic() - t; el = a.d.tree(); a.say(f"open {i+1}: first message drawn {t1:.1f}s, newest on screen {f'{t2:.1f}s' if last else 'NOT within 90 s'}; {len(msgs())} messages in the tree, {len(el)} elements; app {m0}->{rss()} MB, cpu {cpu()}"); a.still(f"big-open{i+1}")
    if i < 2: a.tap("destination_chats"); time.sleep(3)
L = []; k = until("list", lambda: msgs(), 20)
def top(): x = msgs(); return tuple((e.test_tag, e.y) for e in x[:3] + x[-3:])
low = None
for i in range(60):
    p = top(); t = time.monotonic()
    try: a.d.scroll_to("no_such_tag", "up", 700)
    except DriverError: pass
    q = until("moved", lambda: top() != p, 4, .02, soft=True); L.append(time.monotonic() - t if q else None)
    nums = [int(z.group(1)) for e in msgs() if (z := re.search(r"message (\d{4})", e.text or ""))]; low = min(nums + ([low] if low is not None else [])) if nums or low is not None else None
g = [x for x in L if x is not None]; a.say(f"60 scrolls up: moved {len(g)}, median {statistics.median(g)*1000:.0f} ms, slowest {max(g)*1000:.0f} ms; oldest message reached {low}; app {rss()} MB" if g else "scrolling moved nothing"); a.still("big-scrolled")
w = "a new one at the end"; t = time.monotonic(); a.d.input("input_chat_body", w); tt = time.monotonic() - t; a.tap("btn_chat_send"); q = until("sent shows", lambda: any(w in (e.text or "") for e in msgs()), 60, .1, soft=True); a.say(f"typing took {tt:.1f}s; own message drawn after {time.monotonic()-t:.1f}s ({bool(q)})"); w2 = "from the other side"; t = time.monotonic(); b.api("POST", f"/v1/chat/{room}/messages", {"body": w2}); q = until("received", lambda: any(w2 in (e.text or "") for e in msgs()), 60, .2, soft=True); a.say(f"a message from the other side drawn after {time.monotonic()-t:.1f}s ({bool(q)})"); a.still("big-end"); st, r = a.api("GET", f"/v1/chat/{room}/messages"); a.say(f"the node's page: {len((r or {}).get('messages', []))} messages; keys {list((r or {}).keys())}")
t = time.monotonic(); time.sleep(30); a.say(f"idle in the open chat for 30 s: cpu {cpu()}")
