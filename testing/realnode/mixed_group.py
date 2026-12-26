"""mixed_group.py <leg> <founder's ver> <second's ver> <third's ver> <base port>: a group of three without names, across two versions. Who knows whom and when; a
message of each read by the others; a flag of the founder seen by all and taken back; the founder blocks the third, writes and reads go on in the group. Nodes alone."""
from legs import *
leg, vers, base = sys.argv[1], sys.argv[2:5], int(sys.argv[5]); hub = [f"127.0.0.1:{base}"]; OK = (200, 201, 202)
s = Dev(leg, "s", base, ver=next((v for v in vers if v != "078"), vers[0])); a, b, c = (Dev(leg, x, base + 4 * (i + 1), ver=vers[i], dial=hub) for i, x in enumerate("abc")); everybody = (a, b, c); V = {x.name: x.c["ver"] for x in everybody}
def took(r): return r[1] if r[0] in OK else None
def add(x, y): until(f"{x.name} adds {y.name}", lambda: (took(x.api("POST", "/v1/contacts", {"key_id": code_of(y)["code"]}, timeout=60)) or {}).get("key_id"), 60, 2)
def bring(y):
    until(f"A invites {y.name}", lambda: took(a.api("POST", f"/v1/communities/{g}/invites", {"key_id": y.c["person"]}, timeout=60)), 120, 3)
    until(f"{y.name} accepts", lambda: [1 for i in (y.api("GET", "/v1/self/invites")[1] or {}).get("invites", []) if i.get("group_id") == g and y.api("POST", f"/v1/self/invites/{i['proposal_id']}/accept", {}, timeout=60)[0] in OK], 120, 1)
def rows(x):
    """The members as x has them. Every member whose voice the rule asks for gives it first: a third person needs the second's as well."""
    for v in everybody:
        for p in (v.api("GET", f"/v1/chat/{g}/pending")[1] or {}).get("pending") or []:
            if p.get("may_voice"): v.api("POST", f"/v1/chat/{g}/pending/{p.get('row')}/voice", {})
    return (x.api("GET", f"/v1/communities/{g}")[1] or {}).get("members", [])
def msgs(x): return (x.api("GET", f"/v1/chat/{g}/messages")[1] or {}).get("messages", [])
def one(x, words=None, ident=None): return next((m for m in msgs(x) if (words and m.get("body") == words) or (ident and m.get("attestation_id") == ident)), None)
def who(key): return next((p.name for p in everybody if p.c.get("person") == key), None)
def say(x, w): return until(f"{x.name} writes", lambda: (lambda r: r[1].get("attestation_id") if r[0] in OK else None)(x.api("POST", f"/v1/chat/{g}/messages", {"body": w}, timeout=60)), 90, 1)
try:
    for x in (s, *everybody): x.user = f"mg{x.name}"; x.node_up(); x.claim_cli()
    a.say(f"RESULT versions {V}; features: { {x.name: [f for f in ('peer:block', 'room:moderation') if f in ((x.api('GET', '/v1/federation/conformance')[1] or {}).get('features') or [])] for x in everybody} }")
    for x in everybody:
        for y in everybody:
            if x is not y: add(x, y)
    time.sleep(30); g = a.api("POST", "/v1/communities", {"name": "Mixed"})[1]["community_id"]; bring(b); until("A sees two", lambda: len(rows(a)) == 2, 180, 1); bring(c); until("A sees three", lambda: len(rows(a)) == 3, 180, 1); t = time.monotonic(); seen = {}
    pairs = [(x, y) for x in everybody for y in everybody if x is not y]
    def all_known():
        got = {x.name: {m.get("person") for m in rows(x)} for x in everybody}
        for x, y in pairs:
            if y.c["person"] in got[x.name]: seen.setdefault(f"{x.name} knows {y.name}", round(time.monotonic() - t))
        return len(seen) == 6
    until("everybody knows everybody", all_known, 150, 1, soft=True); a.say(f"RESULT who knows whom, seconds after all three were in, of at most 150: {seen}")
    for x in everybody:
        w = f"from {x.name} {uuid.uuid4().hex[:5]}"; say(x, w); t = time.monotonic(); r = {}
        for y in everybody:
            if y is not x: m = until(f"{y.name} reads it", lambda: one(y, w), 90, .5, soft=True); r[y.name] = f"after {time.monotonic() - t:.0f}s, author {who(m.get('author_person')) or 'not named'}" if m else "NOT READ in 90 s"
        x.say(f"RESULT {x.name} ({V[x.name]}) writes: {r}")
    # ── a flag of the founder ──
    w = f"to hold {uuid.uuid4().hex[:5]}"; say(b, w); at = {x.name: until("read", lambda: one(x, w), 90, 1)["attestation_id"] for x in everybody}
    st, r = a.api("POST", f"/v1/chat/{g}/items/{at['a']}/flag", {"class": "infohazard"}); a.say(f"RESULT the founder ({V['a']}) flags: {st} {(r or {}).get('reason_id') or ''}")
    def held(x): m = one(x, ident=at[x.name]) or {}; return m.get("body") is None and m.get("unopened_reason")
    t = time.monotonic(); h = {x.name: (until("held", lambda: held(x), 60, 1, soft=True) or "NOT HELD in 60 s", f"{time.monotonic() - t:.0f}s") for x in everybody}; a.say(f"RESULT held back at: {h}")
    st, r = a.api("POST", f"/v1/chat/{g}/items/{at['a']}/clear", {}); t = time.monotonic(); h = {x.name: (bool(until("back", lambda: one(x, w), 60, 1, soft=True)), f"{time.monotonic() - t:.0f}s") for x in everybody}; a.say(f"RESULT taken back: {st}; read again at: {h}")
    # ── the founder blocks the third ──
    st, r = a.api("PUT", f"/v1/federation/peers/{c.c['person']}/trust", {"trust": "blocked", "refuse": True}, timeout=60); k = (r or {}).get("block") or {}; a.say(f"RESULT {V['a']} blocks {V['c']}: {st} {(r or {}).get('reason_id') or ''} refused={k.get('refused')} left={len(k.get('left_rooms') or [])} still_together={len(k.get('still_together') or [])}")
    if st != 200: st, r = a.api("PUT", f"/v1/federation/peers/{c.c['person']}/trust", {"trust": "blocked"}, timeout=60); a.say(f"RESULT without `refuse`: {st} {json.dumps((r or {}).get('block'))[:200]}")
    a.say(f"RESULT the list of the blocked: {a.api('GET', '/v1/self/blocked')[0]}; asked of the one: refused={((a.api('GET', '/v1/federation/peers/' + c.c['person'])[1] or {}).get('peer') or {}).get('refused')}")
    time.sleep(8); w = f"after the block {uuid.uuid4().hex[:5]}"; say(c, w); m = until("at A", lambda: one(a, w), 60, 1, soft=True); a.say(f"RESULT {V['c']} writes in the group after it: at A {bool(m)}, author {who((m or {}).get('author_person')) or 'not named'}; at B {bool(until('at B', lambda: one(b, w), 60, 1, soft=True))}")
    st, r = c.api("POST", "/v1/chat", {"key_id": a.c["person"]}, timeout=90); time.sleep(25); a.say(f"RESULT the blocked one asks for a chat: {st}; A is shown {len((a.api('GET', '/v1/self/invites')[1] or {}).get('invites', []))} invitations and {len((a.api('GET', '/v1/contacts/requests')[1] or {}).get('requests', []))} requests")
    st, r = a.api("PUT", f"/v1/federation/peers/{c.c['person']}/trust", {"trust": "unknown"}); a.say(f"RESULT unblocked: {st} refused={((r or {}).get('block') or {}).get('refused')}")
finally:
    for x in (*everybody, s): x.node_down()
