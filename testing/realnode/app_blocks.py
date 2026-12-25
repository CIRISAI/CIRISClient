"""app_blocks.py <leg> <ver> <base port> <round file>: three people in a group on nodes of their own, for the app's own code to block one of them in
(CSD-152): `BlockOnRealNodesTest` reads the round file, draws the chat page and presses it. The nodes stand until the test has written <round file>.done,
or for 40 minutes. The round file holds sessions of these throwaway nodes: keep it in the scratch folder."""
from legs import *
leg, ver, base, out = sys.argv[1], sys.argv[2], int(sys.argv[3]), Path(sys.argv[4]).resolve(); hub = [f"127.0.0.1:{base}"]; done = Path(f"{out}.done"); OK = (200, 201, 202)
s = Dev(leg, "s", base, ver=ver); a, b, c = (Dev(leg, x, base + 4 * (i + 1), ver=ver, dial=hub) for i, x in enumerate("abc")); everybody = (a, b, c)
def took(r): return r[1] if r[0] in OK else None
def add(x, y): until(f"{x.name} adds {y.name}", lambda: (took(x.api("POST", "/v1/contacts", {"key_id": code_of(y)["code"]}, timeout=60)) or {}).get("key_id"), 60, 2)
def bring(y, room):
    until(f"A invites {y.name}", lambda: took(a.api("POST", f"/v1/communities/{room}/invites", {"key_id": y.c["person"]}, timeout=60)), 120, 3)
    until(f"{y.name} accepts", lambda: [1 for i in (y.api("GET", "/v1/self/invites")[1] or {}).get("invites", []) if i.get("group_id") == room and y.api("POST", f"/v1/self/invites/{i['proposal_id']}/accept", {}, timeout=60)[0] in OK], 120, 1)
def known():
    for x in everybody:
        for p in (x.api("GET", f"/v1/chat/{g}/pending")[1] or {}).get("pending") or []:
            if p.get("may_voice"): x.api("POST", f"/v1/chat/{g}/pending/{p.get('row')}/voice", {})
    r = a.api("GET", f"/v1/communities/{g}")[1] or {}; return {m.get("person") for m in r.get("members", [])} >= {x.c["person"] for x in everybody}
try:
    for f in (out, done): f.unlink(missing_ok=True)
    for x in (s, *everybody): x.user = f"ab{x.name}"; x.node_up(); x.claim_cli()
    for x in everybody:
        for y in everybody:
            if x is not y: add(x, y)
    g = a.api("POST", "/v1/communities", {"name": "Garden"})[1]["community_id"]; bring(b, g); bring(c, g); until("A knows who everybody is", known, 240, 2)
    out.write_text(json.dumps({"room": g, "person": b.c["person"], "a": {"url": a.url, "token": a.token}, "b": {"url": b.url, "token": b.token}})); out.chmod(0o600); a.say("the round stands")
    until("the app's part", done.exists, 2400, 2); a.say(f"RESULT the app's part: {done.read_text()}")
finally:
    for x in (*everybody, s): x.node_down()
    out.unlink(missing_ok=True)
