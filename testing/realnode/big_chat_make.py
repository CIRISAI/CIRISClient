"""make N ver | measure N ver rounds side : a chat of N messages between two nodes with a relay; both homes closed cleanly and kept as they are; each measurement starts from a fresh copy."""
from legs import *
import shutil
what, N, ver = sys.argv[1], int(sys.argv[2]), sys.argv[3]; KEEP = R / f"big/n{N}"; base = 4720 if N < 1000 else 4760
def devs(leg): s = Dev(leg, "s", base, ver=ver); return s, *(Dev(leg, x, base + 4 * (i + 1), ver=ver, dial=[f"127.0.0.1:{base}"]) for i, x in enumerate("ab"))
if what == "make":
    os.environ["RUNROOT"] = "big"; s, a, b = devs(f"n{N}")
    for d in (s, a, b): d.user = f"big{d.name}"; d.node_up(); d.claim_cli(password=True)
    time.sleep(6); k = a.api("POST", "/v1/contacts", {"key_id": code_of(b)["code"]})[1]["key_id"]; r = until("chat", lambda: (lambda q: q[1] if q[0] == 200 else None)(a.api("POST", "/v1/chat", {"key_id": k}, timeout=60)), 90, 3); room = r["community_id"]
    until("in", lambda: [b.api("POST", f"/v1/self/invites/{i['proposal_id']}/accept", {}) for i in (b.api("GET", "/v1/self/invites")[1] or {}).get("invites", []) if i.get("group_id") == room], 90, 1); until("two", lambda: all(any(m == 2 for m, _ in members(d)) for d in (a, b)), 90); t = time.monotonic(); bad = 0
    for i in range(N):
        d = (a, b)[i % 2]
        for _ in range(60):
            st, q = d.api("POST", f"/v1/chat/{room}/messages", {"body": f"message {i:04d} from {d.name}: " + "some ordinary words " * (1 + i % 6)})
            if st in (200, 201): break
            bad += 1; time.sleep(1)
        else: raise SystemExit(f"stuck at {i}: {st} {str(q)[:200]}")
        if i % 100 == 99: print(i + 1, f"{time.monotonic()-t:.0f}s", flush=True)
    def total(d): return len((d.api("GET", f"/v1/chat/{room}/messages?limit=5000")[1] or {}).get("messages", []))
    a.say(f"{N} written in {time.monotonic()-t:.0f}s, {bad} retries; first page a={total(a)} b={total(b)}"); time.sleep(30); (KEEP / "room").write_text(room)
    for d in (a, b, s): d.node_down()
    shutil.make_archive(str(R / f"big/n{N}"), "gztar", KEEP); print("RESULT kept", sum(p.stat().st_size for p in (KEEP / "a/home").rglob("*") if p.is_file()) // 1024, "KB a home")
else:
    rounds, side = int(sys.argv[4]), sys.argv[5]; os.environ["RUNROOT"] = "bigrun"; run = R / f"bigrun/n{N}"; room = (KEEP / "room").read_text(); shutil.rmtree(run, ignore_errors=True); shutil.copytree(KEEP, run, symlinks=True)
    for f in run.glob("*/dev.json"): f.write_text(json.dumps({**json.loads(f.read_text()), "ver": ver}))
    s, a, b = devs(f"n{N}"); out = []
    for d in (s, a, b): d.node_up(); d.login_cli()
    time.sleep(40); x, y = (b, a) if side == "b" else (a, b)   # x is restarted
    def send(p, q):
        w = uuid.uuid4().hex; t = time.monotonic(); st = until("sent", lambda: p.api("POST", f"/v1/chat/{room}/messages", {"body": w})[0] in (200, 201), 90, .3, soft=True); ts = time.monotonic() - t; g = until("read", lambda: w in json.dumps(q.api("GET", f"/v1/chat/{room}/messages")[1]), 180, .2, soft=True); return round(ts, 1), round(time.monotonic() - t, 1) if g else None
    for i in range(rounds):
        x.node_down(); x.node_up(); x.login_cli(); o = send(y, x); p = send(x, y); r2 = send(y, x); out.append({"to the restarted": o, "from it": p, "second to it": r2}); x.say(f"{ver} n{N} restart {i+1} of {x.name}: (accepted, readable) {out[-1]}"); time.sleep(20)
    print(f"RESULT {ver} n{N} restarting {side}:", json.dumps(out)); [ (R / f"evidence/big-{ver}-n{N}-{side}-{d.name}.log").write_bytes((d.dir / "node.log").read_bytes()[-3000000:]) for d in (a, b)]
    for d in (a, b, s): d.node_down()
