"""leg va vb base tp relayver : a fresh pair on two versions through a relay node. A adds B, accept, talk, a call each way. Then a second fresh pair where B adds A."""
from calls import *
leg, va, vb, base, tp, vs = sys.argv[1:7]; base, tp = int(base), int(tp); media()
def nomap(d):
    """The fail-safe: this Mac's real router is never asked. Read only."""
    st, r = d.api("GET", "/v1/self/network/port-mapping"); d.keep("port-mapping", r); d.say(f"port-mapping: {st} {json.dumps(r)[:260]}")
    if st == 200: assert not (r.get("enabled") or (r.get("data") or {}).get("enabled")), "PORT MAPPING IS ON"
for rnd, starter in ((1, "a"), (2, "b")):
    L = f"{leg}{rnd}"; s, a, b = pair(L, va, vb, base, tp, vs=vs)
    for d in (a, b): health(d, "up"); nomap(d); (d.tap("btn_direct_connect_not_now", 3) if d.has("btn_direct_connect_not_now") else None)
    x, y = (a, b) if starter == "a" else (b, a); y.tap("destination_people"); time.sleep(4); code = code_of(y);
    if not code.get("code"): y.say("NO CONTACT CODE " + json.dumps(code)[:300]); raise SystemExit(1)
    t0 = time.monotonic(); add_by_code(x, code["code"], f"mix{rnd}"); got = until("request", lambda: y.has(ACCEPT), 120, soft=True); y.say(f"{x.c['ver']} adds {y.c['ver']}: request on screen after {time.monotonic()-t0:.0f}s" if got else f"{x.c['ver']} adds {y.c['ver']}: NO REQUEST in 120 s"); x.still(f"mix{rnd}-x"); y.still(f"mix{rnd}-y"); reads(x, f"mix{rnd}-reads"); reads(y, f"mix{rnd}-reads")
    if not got: x.say("links " + json.dumps(x.api("GET", "/v1/federation/metrics")[1])[:900]); raise SystemExit(1)
    n = accept_all(y, f"mix{rnd}-acc"); two = until("two", lambda: all(any(m == 2 for m, _ in members(d)) for d in (a, b)), 120, soft=True); x.say(f"accept presses {n}; both in the chat={bool(two)}")
    talk(a, b, f"mix{rnd}-talk")
    for d in (a, b): give(d)
    for i, (p, q) in enumerate(((x, y), (y, x)), 1):
        for d in (a, b): open_pair(d) if not d.has("btn_chat_call") else None
        w = ring(p, q, f"mix{rnd}-call{i}"); f = q.has("btn_call_answer_.*"); p.say(f"call {p.c['ver']} -> {q.c['ver']}: rings {w}")
        if f:
            q.tap(f[0].test_tag); settled([a, b], f"mix{rnd}-call{i}-on")
            for d in (a, b): d.say("tiles " + str({k[-10:]: v for k, v in call_state(d).items() if "row_call_tile" in k}))
        for d in (a, b):
            if in_call(d): d.tap("btn_call_leave"); time.sleep(3)
        time.sleep(4)
    for d in (a, b): nomap(d); close_all(d)
    s.node_down()
