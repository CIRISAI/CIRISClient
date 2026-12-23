"""leg ver base tp [vb]: the first message after a restart of B, five times, both directions timed; both logs kept when one takes over 12 s."""
from pair_up import *
leg, ver, base, tp = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4]); vb = sys.argv[5] if len(sys.argv) > 5 else ver; s, a, b = pair(leg, ver, vb, base, tp); add_by_code(a, code_of(b)["code"]); accept_all(b); until("two", lambda: any(m == 2 for m, _ in members(a)), 90); talk(a, b, "fm-0"); room = next(c for m, c in members(a) if m == 2); out = []
def find(o, k):
    if isinstance(o, dict):
        if k in o: return o[k]
        for v in o.values():
            r = find(v, k)
            if r is not None: return r
def metrics(): return {d.name: d.api("GET", "/v1/federation/metrics")[1] for d in (a, b)}
def one(x, y, i):
    w = f"first {i} {x.name} {uuid.uuid4().hex[:4]}"; L = {d.name: (d.dir / "app.log").stat().st_size for d in (a, b)}; x.d.input("input_chat_body", w); before = metrics(); sent = time.strftime("%H:%M:%S") + f".{int(time.time()*1000)%1000:03d}"; x.tap("btn_chat_send"); t = time.monotonic(); n = until("node", lambda: w in json.dumps(y.api("GET", f"/v1/chat/{room}/messages")[1]), 90, .25, soft=True); tn = time.monotonic() - t; g = until("screen", lambda: any(w in (e.text or "") for e in y.d.tree()), 90, .25, soft=True); ts = time.monotonic() - t; read = time.strftime("%H:%M:%S"); after = metrics(); r = (round(tn, 1) if n else None, round(ts, 1) if g else None); moved = {d: (find(before[d], "mesh_want_timeout_retry"), find(after[d], "mesh_want_timeout_retry")) for d in "ab"}
    x.keep(f"first-{i}-{x.name}{y.name}-metrics", {"sent": sent, "read": read, "seconds": r, "before": before, "after": after}); x.say(f"mesh_want_timeout_retry before/after: {moved}")
    for d in (a, b): f = (d.dir / "app.log").open("rb"); f.seek(max(0, L[d.name] - 60000)); (d.ev / f"first-{i}-{x.name}{y.name}-node-{d.name}.log").write_bytes(b"\n".join(l for l in f.read().splitlines() if l.startswith(b"[CIRIS]"))); x.say(f"restart {i}, first {x.name}->{y.name}: at the other node {r[0]} s, on screen {r[1]} s")
    return r
for i in range(1, 6):
    close_all(b); reopen(b); b.login(); open_pair(b); (open_pair(a) if not a.has("input_chat_body") else None)
    out.append((one(a, b, i), one(b, a, i)) if i % 2 else tuple(reversed((one(b, a, i), one(a, b, i)))))
a.say(f"RESULT first messages after a restart of B (at node, on screen) a->b then b->a: {out}")
