"""leg va vb base tp: A's app behind a delaying proxy: is one list ever asked twice at once; how soon does Chats show a new chat."""
from pair_up import *
import collections
leg, va, vb, base, tp = sys.argv[1], sys.argv[2], sys.argv[3], int(sys.argv[4]), int(sys.argv[5]); s, a, b = pair(leg, va, vb, base, tp)
if not any(m == 2 for m, _ in members(a)):   # a chat with a file in it, so that its messages AND its files are read
    import base64
    add_by_code(a, code_of(b)["code"]); accept_all(b); room_ = until("two", lambda: next((k for m, k in members(a) if m == 2), None), 90); st, r = b.api("POST", f"/v1/chat/{room_}/files", {"name": "slow.txt", "data_base64": base64.b64encode(b"slow node").decode()}); a.say(f"a chat with a file: {st}")
P = base + 15; LOG = str(a.ev / "slow-proxy.jsonl"); Path(LOG).unlink(missing_ok=True); Path(LOG + ".delay").write_text("0")
close_all(a); a.node_up(); px = subprocess.Popen([sys.executable, str(HERE / "proxy.py"), str(P), str(a.port + 1), LOG]); time.sleep(1)
def overlaps(since=0):
    rows = [json.loads(l) for l in open(LOG)]; rows = [r for r in rows if r["t"] >= since]; o = collections.Counter(r["key"] for r in rows if r.get("open", 0) > 1 and not r.get("cancelled") and r["key"].startswith("GET")); n = collections.Counter(r["key"] for r in rows)
    return {k: f"{v} of {n[k]}" for k, v in o.items()}, {k: v for k, v in n.most_common(14)}
try:
    reopen(a, node_url=f"http://127.0.0.1:{P}"); a.login(); t0 = time.time()
    for d in (0, 4, 12):
        Path(LOG + ".delay").write_text(str(d)); mark = json.loads(open(LOG).readlines()[-1])["t"]; a.say(f"list answers held {d} s")
        for tag in ("destination_chats", "destination_people", "destination_files", "destination_chats", "destination_people", "destination_chats"): a.tap(tag); time.sleep(max(3, d * .4))
        for r_ in ("btn_community_chats_refresh",) * 4: a.tap(r_); time.sleep(.6)
        time.sleep(35); a.still(f"slow-{d}s"); o, n = overlaps(mark); a.say(f"held {d}s: OVERLAPS {o or 'none'}"); print(json.dumps(n, indent=0)); (a.ev / f"a-slow-{d}s.json").write_text(json.dumps({"overlaps": o, "counts": n}, indent=1))
        if a.has(r"btn_community_chats_open_pair\..*"):
            mark = json.loads(open(LOG).readlines()[-1])["t"]; open_pair(a); time.sleep(5)
            for i in range(3): a.d.input("input_chat_body", f"slow {d} {i} {uuid.uuid4().hex[:4]}"); a.tap("btn_chat_send"); time.sleep(6)
            time.sleep(30); o, n = overlaps(mark); a.say(f"held {d}s, chat open and three sends: OVERLAPS {o or 'none'}; files reads {[v for k, v in n.items() if k.endswith('/files')]}"); (a.ev / f"a-slow-chat-{d}s.json").write_text(json.dumps({"overlaps": o, "counts": n}, indent=1)); a.tap("destination_chats"); time.sleep(2)
        # a new chat made elsewhere (over the node's own route), with Chats open and nobody pressing
        nm = f"room {d}s {uuid.uuid4().hex[:4]}"; st, r = a.api("POST", "/v1/communities", {"name": nm}); t = time.monotonic()
        got = until("room row", lambda: any(nm in (e.text or "") for e in a.d.tree()), 60, .3, soft=True); a.say(f"held {d}s: new chat made ({st}) shows on Chats after {round(time.monotonic()-t,1) if got else 'NOT in 60'} s"); a.still(f"slow-{d}s-new")
finally: px.terminate(); px.wait()
a.app_down(); a.node_down()
