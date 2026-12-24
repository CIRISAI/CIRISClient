"""leg ver base tp: B's app and node frozen for 150 s in an open chat (a sleeping laptop), A writes three messages and calls; B wakes."""
from calls import *
leg, ver, base, tp = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4]); s, a, b = pair(leg, ver, ver, base, tp); media(); add_by_code(a, code_of(b)["code"]); accept_all(b); until("two", lambda: any(m == 2 for m, _ in members(a)), 90); talk(a, b); room = next(c for m, c in members(a) if m == 2)
for d in (a, b): give(d)
q = [b._pid("app"), b.listen_pid()]; [os.kill(x, signal.SIGSTOP) for x in q]; b.say(f"asleep: {q}"); t0 = time.monotonic(); time.sleep(20)
for i in range(3): a.d.input("input_chat_body", f"while asleep {i}"); a.tap("btn_chat_send"); time.sleep(3)
a.still("sl-1-a-while"); print("\n".join(l[:200] for l in a.text().splitlines() if "asleep" in l or "unsent" in l or "send" in l)); time.sleep(150 - (time.monotonic() - t0)); [os.kill(x, signal.SIGCONT) for x in q]; t = time.monotonic(); b.say("awake")
g = until("all three", lambda: all(any(f"while asleep {i}" in (e.text or "") for e in b.d.tree()) for i in range(3)), 180, .5, soft=True); b.say(f"the three messages on B's screen, no press: {bool(g)} after {time.monotonic()-t:.1f}s"); b.still("sl-2-b"); health(b, "after waking")
m = "awake again"; b.d.input("input_chat_body", m); b.tap("btn_chat_send"); t = time.monotonic(); g = until("reply", lambda: any(m in (e.text or "") for e in a.d.tree()), 90, .5, soft=True); a.say(f"B's reply reaches A: {bool(g)} after {time.monotonic()-t:.1f}s"); w = ring(a, b, "sl-call"); f = b.has("btn_call_answer_.*")
if f: b.tap(f[0].test_tag); settled([a, b], "sl-call-on")
