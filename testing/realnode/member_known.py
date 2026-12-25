"""member_known.py <leg> <ver> <base port> <none|before|first> [seconds to wait] [seconds between the two] [names]: how long after somebody joined a group does another member's device know which
person they are (`members[].person`), with no block and with a block made before both came in (CSD-152). A is asked; B founds the group and invites A, then D
(`none`, and `before`: A blocked D before that), or D first and then A, who blocked D (`first`).
With `names` everybody states a name first; without it nobody has one.
Every node announces itself at the start, and the round waits until A holds D's record before it goes on. It prints times and counts only."""
from legs import *
leg, ver, base, mode = sys.argv[1], sys.argv[2], int(sys.argv[3]), sys.argv[4]; wait = int(sys.argv[5]) if len(sys.argv) > 5 else 300; gap = int(sys.argv[6]) if len(sys.argv) > 6 else 0; named = "names" in sys.argv[7:]; mode_said = f"{mode}{', with names' if named else ', without names'}"; assert mode in ("none", "before", "first"); hub = [f"127.0.0.1:{base}"]
s = Dev(leg, "s", base, ver=ver); a, b, d = (Dev(leg, x, base + 4 * (i + 1), ver=ver, dial=hub) for i, x in enumerate("abd")); everybody = (a, b, d); OK = (200, 201, 202); t0 = time.monotonic()
def at(): return f"{time.monotonic() - t0:.0f}s"
def took(r): return r[1] if r[0] in OK else None
def add(x, y): until(f"{x.name} adds {y.name}", lambda: (took(x.api("POST", "/v1/contacts", {"key_id": code_of(y)["code"]}, timeout=60)) or {}).get("key_id"), 60, 2)
def bring(y):
    until(f"B invites {y.name}", lambda: took(b.api("POST", f"/v1/communities/{g}/invites", {"key_id": y.c["person"]}, timeout=60)), 120, 3)
    until(f"{y.name} accepts", lambda: [1 for i in (y.api("GET", "/v1/self/invites")[1] or {}).get("invites", []) if i.get("group_id") == g and y.api("POST", f"/v1/self/invites/{i['proposal_id']}/accept", {}, timeout=60)[0] in OK], 120, 1)
def voices():
    for x in everybody:
        for p in (x.api("GET", f"/v1/chat/{g}/pending")[1] or {}).get("pending") or []:
            if p.get("may_voice"): x.api("POST", f"/v1/chat/{g}/pending/{p.get('row')}/voice", {})
def rows(x): voices(); return (x.api("GET", f"/v1/communities/{g}")[1] or {}).get("members", [])
def knows(x, who): return who.c["person"] in {m.get("person") for m in rows(x)}
def lines(x, words): return [l.split()[0][-13:-5] for l in re.sub(r"\x1b\[[0-9;]*m", "", (x.dir / "node.log").read_text(errors="replace")).splitlines() if words in l]
try:
    for x in (s, *everybody): x.user = f"mk{x.name}"; x.node_up(); x.claim_cli(); st = x.api("PUT", "/v1/self/name", {"display_name": f"Person {x.name.upper()}"})[0] if named else "none stated"; x.say(f"claimed and announced at {at()}; name: {st}")
    for x, y in ((a, b), (b, a), (a, d), (d, a), (b, d), (d, b)): add(x, y)
    until("A holds D's record", lambda: a.api("GET", f"/v1/federation/peers/{d.c['person']}")[0] == 200, 120, 2); time.sleep(30); a.say(f"everybody is everybody's contact, and 30 s went by, at {at()}")
    if mode != "none": st, r = a.api("PUT", f"/v1/federation/peers/{d.c['person']}/trust", {"trust": "blocked", "refuse": True}, timeout=60); a.say(f"A blocks D: {st}, refused {((r or {}).get('block') or {}).get('refused')}, at {at()}")
    g = b.api("POST", "/v1/communities", {"name": "Evening"})[1]["community_id"]; first, second = (d, a) if mode == "first" else (a, d)
    bring(first); until("the first one sees two", lambda: len(rows(first)) == 2, 180, 1); tb = time.monotonic(); kb = until("the first one knows B", lambda: knows(first, b), wait, 1, soft=True); first.say(f"RESULT {mode_said}: {first.name} knows b: {bool(kb)}, {time.monotonic() - tb:.0f}s after both were in")
    if gap: time.sleep(gap)
    bring(second); until("A sees three", lambda: len(rows(a)) == 3, 180, 1); td = time.monotonic(); a.say(f"{second.name} came second, {gap}s later; A sees all three at {at()}")
    seen = {}
    def all_known():
        for x, who in ((a, d), (b, d), (b, a), (d, a), (d, b)):
            if (k := f"{x.name} knows {who.name}") not in seen and knows(x, who): seen[k] = round(time.monotonic() - td)
        return len(seen) == 5
    until("everybody knows everybody", all_known, wait, 1, soft=True); a.say(f"RESULT {mode_said}: {second.name} came second, {gap}s later; seconds after A saw three, of at most {wait}: {seen}")
    for x in everybody: x.say(f"RESULT {mode_said}: log of {x.name}: node of a room key read {lines(x, 'names: the node of room key')}, owner does not read yet {lines(x, 'does not read yet')} (UTC)")
finally:
    for x in (*everybody, s): x.node_down()
