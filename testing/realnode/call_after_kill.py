"""leg ver base tp: B killed in a call, back after 90 s, and presses the ordinary Call button. One call or two; sound both ways; does A ring."""
from calls import *
leg, ver, base, tp = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4]); s, a, b = pair(leg, ver, ver, base, tp); media()
if not any(m == 2 for m, _ in members(a)): add_by_code(a, code_of(b)["code"]); accept_all(b); until("two", lambda: any(m == 2 for m, _ in members(a)), 90)
room = next(c for m, c in members(a) if m == 2); ids = lambda d: [(c["call_id"][:10], c.get("withdrawn")) for c in (d.api("GET", f"/v1/chat/{room}/call")[1] or {}).get("calls", [])]; joined = lambda d: ((d.api("GET", f"/v1/chat/{room}/call")[1] or {}).get("joined") or {}).get("call_id", "")[:10]
tiles = lambda d: {k[-8:]: v for k, v in call_state(d).items() if "row_call_tile" in k}
for d in (a, b): give(d); open_pair(d)
ring(a, b, "k90"); b.tap(b.has("btn_call_answer_.*")[0].test_tag); settled([a, b], "k90-on"); first = joined(a); a.say(f"call {first}; A tiles {tiles(a)}; B tiles {tiles(b)}"); b.app_down(hard=True); t0 = time.monotonic(); time.sleep(90)
reopen(b); b.login(); give(b); open_pair(b); time.sleep(4); b.still("k90-1-back"); b.say(f"back after {time.monotonic()-t0:.0f}s; offered {[e.test_tag for e in b.has(CALL)]}; A in call={in_call(a)}")
b.tap("btn_chat_call"); time.sleep(1); f = [t for t in ("btn_call_video", "btn_call_voice") if b.has(t)]; (b.tap(f[0]) if f else None); rang = False
for i in range(24): rang = rang or bool(a.has("row_call_incoming_.*|btn_call_notice_join.*|sheet_call_second")); time.sleep(.5)
for d in (a, b): d.still("k90-2-pressed")
t1 = {d.name: tiles(d) for d in (a, b)}; time.sleep(6); t2 = {d.name: tiles(d) for d in (a, b)}; a.keep("k90-2-node", a.api("GET", f"/v1/chat/{room}/call")); b.keep("k90-2-node", b.api("GET", f"/v1/chat/{room}/call"))
b.say(f"RESULT A was rung or told of a second call={rang}; call ids: A {joined(a)} B {joined(b)} (first {first}); rows A {ids(a)} B {ids(b)}; tiles then {t1} and 6 s later {t2}")
