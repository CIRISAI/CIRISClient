"""block_and_flag.py <leg> <ver> <base port>: nodes alone, over their own routes. What server 0.7.9 says and does that the app's block, a moderator's
flag and invitations rest on (CSD-106, CSD-152, CSD-153): who invites, proven later; a no and a new invitation; a flag seen by the others; a block made
inside a shared group and one made before it; blocking each other; whether the emergency stop is armed. It prints what it saw; a person reads it."""
from legs import *
leg, ver, base = sys.argv[1], sys.argv[2], int(sys.argv[3]); hub = [f"127.0.0.1:{base}"]
s = Dev(leg, "s", base, ver=ver); a, b, c, d = (Dev(leg, x, base + 4 * (i + 1), ver=ver, dial=hub) for i, x in enumerate("abcd")); everybody = (a, b, c, d); OK = (200, 201, 202)
def short(x): return (x or "")[-8:]
def get(x, path): return (x.api("GET", path)[1] or {})
def names(x, key): return next((p.name for p in everybody if p.c.get("person") == key), short(key))
def add(x, y): return until(f"{x.name} adds {y.name}", lambda: (lambda r: r[1]["key_id"] if r[0] in OK and r[1].get("key_id") else None)(x.api("POST", "/v1/contacts", {"key_id": code_of(y)["code"]}, timeout=60)), 60, 2)
def invites(x, room): return [i for i in get(x, "/v1/self/invites").get("invites", []) if i.get("group_id") == room]
def answer(x, room, verb="accept"): return until(f"{x.name} can {verb}", lambda: [r for i in invites(x, room) for r in [x.api("POST", f"/v1/self/invites/{i['proposal_id']}/{verb}", {}, timeout=60)] if r[0] in OK], 120, 1)
def group(x, name): return x.api("POST", "/v1/communities", {"name": name})[1]["community_id"]
def invite(x, room, y): return until(f"{x.name} invites {y.name}", lambda: (lambda r: r if r[0] in OK else None)(x.api("POST", f"/v1/communities/{room}/invites", {"key_id": y.c["person"]}, timeout=60)), 120, 3)
def seated(room, *who):
    """Everybody in it, the members' voices given where the rule asks for them."""
    def all_in():
        for x in who:
            for p in (get(x, f"/v1/chat/{room}/pending").get("pending") or []):
                if p.get("may_voice"): x.api("POST", f"/v1/chat/{room}/pending/{p.get('row')}/voice", {})
        return all((n, room) in members(x) for x in who) if (n := len(who)) else False
    until(f"{len(who)} in the group", all_in, 180, 2)
def say(x, room, words): return until("sent", lambda: (lambda r: r[1].get("attestation_id") if r[0] in OK else None)(x.api("POST", f"/v1/chat/{room}/messages", {"body": words}, timeout=60)), 90, 1)
def message(x, room, words=None, ident=None): return next((m for m in get(x, f"/v1/chat/{room}/messages").get("messages", []) if (words and m.get("body") == words) or (ident and m.get("attestation_id") == ident)), None)
def reads_it(x, room, words): return until(f"{x.name} reads it", lambda: message(x, room, words), 120, 1)
def people(x, room): r = get(x, f"/v1/communities/{room}"); return [names(x, m.get("person")) if m.get("person") else "?" for m in r.get("members", [])]
def refused(x): return [y.name for y in everybody if y is not x and (get(x, f"/v1/federation/peers/{y.c['person']}").get("peer") or {}).get("refused")]
def block(x, y): st, r = x.api("PUT", f"/v1/federation/peers/{y.c['person']}/trust", {"trust": "blocked", "refuse": True}, timeout=60); x.keep(f"block-{y.name}", r); k = (r or {}).get("block") or {}; return st, {n: k.get(n) for n in ("refused", "left_rooms", "rooms_not_left", "still_together", "held_invitations")}, r if st != 200 else ""
def pair(x, y):
    add(x, y); add(y, x); r = until("chat", lambda: (lambda q: q[1] if q[0] in OK and q[1].get("community_id") else None)(x.api("POST", "/v1/chat", {"key_id": y.c["person"]}, timeout=90)), 120, 3); room = r["community_id"]; answer(y, room); seated(room, x, y); return room
try:
    for x in (s, *everybody): x.user = f"bf{x.name}"; x.node_up(); x.claim_cli()
    time.sleep(6); f = get(a, "/v1/federation/conformance").get("features", []); a.say(f"features: peer:block={'peer:block' in f} room:moderation={'room:moderation' in f}")
    a.say(f"RESULT armed: { {k: get(a, '/v1/accord/halt-status').get(k, 'NOT SENT') for k in ('halted', 'armed', 'holders')} }")
    ab = pair(a, b); a.say("A and B have a chat"); [add(x, y) for x, y in ((a, c), (c, a), (a, d), (d, a), (b, d), (d, b))]
    # ── an invitation to a group: whose it is, and when that is proven ──
    g = group(a, "Garden"); t = time.monotonic(); invite(a, g, b); seen = []
    def proof():
        for i in invites(b, g):
            q = (i.get("inviter_proven", "NOT SENT"), names(b, i.get("inviter_person")) if i.get("inviter_person") else i.get("inviter_person", "NOT SENT"), names(b, i.get("claims_to_be")))
            if not seen or seen[-1][1:] != q: seen.append((round(time.monotonic() - t, 1), *q))
            return q[0] is True
    until("the proof", proof, 90, .2, soft=True); b.say(f"RESULT invitation (seconds, inviter_proven, inviter_person, claims_to_be): {seen}")
    b.keep("raw-self-invites", b.api("GET", "/v1/self/invites")[1]); a.keep("raw-conformance", get(a, "/v1/federation/conformance")); a.keep("raw-halt-status", get(a, "/v1/accord/halt-status"))
    st = [(names(a, i["invitee_key_id"]), i["state"]) for i in get(a, f"/v1/communities/{g}/invites").get("invites", [])]; a.say(f"RESULT sent, before an answer: {st}")
    answer(b, g); seated(g, a, b); invite(a, g, c); answer(c, g); seated(g, a, b, c)
    a.say(f"RESULT sent, both in: {[(names(a, i['invitee_key_id']), i['state']) for i in get(a, f'/v1/communities/{g}/invites').get('invites', [])]}; members as A knows them: {people(a, g)}, as B: {people(b, g)}")
    a.keep("raw-group", get(a, f"/v1/communities/{g}")); a.keep("raw-communities", get(a, "/v1/communities"))
    # ── a no, and a new invitation ──
    h = group(a, "Hiking"); invite(a, h, c); answer(c, h, "decline"); tn = time.monotonic(); no = until("the no reaches A", lambda: [i["state"] for i in get(a, f"/v1/communities/{h}/invites").get("invites", []) if i["state"] == "declined"], 120, 1, soft=True)
    a.keep("raw-sent-declined", get(a, f"/v1/communities/{h}/invites")); a.keep("raw-sent-joined", get(a, f"/v1/communities/{g}/invites")); a.say(f"RESULT after a no A sees: {no}, {time.monotonic() - tn:.0f}s after it"); invite(a, h, c); again = until("C sees it again", lambda: invites(c, h), 120, 1, soft=True); c.say(f"RESULT a new invitation after a no is shown again: {bool(again)}")
    # ── a moderator's flag ──
    w = "words to hold back " + uuid.uuid4().hex[:6]; m = say(b, g, w); at_a = reads_it(a, g, w)["attestation_id"]; at_c = reads_it(c, g, w)["attestation_id"]
    st, r = a.api("POST", f"/v1/chat/{g}/items/{at_a}/flag", {"class": "infohazard"}); a.say(f"A flags B's message: {st} {json.dumps(r)[:160]}")
    def held(x, ident): q = message(x, g, ident=ident) or {}; k = q.get("moderation") or {}; return {"body": q.get("body"), "why": q.get("unopened_reason"), "held_reason": k.get("held_reason"), "may_reveal": k.get("may_reveal"), "revealed": k.get("revealed"), "flags": len(k.get("flags") or [])}
    for x, i in ((a, at_a), (b, m), (c, at_c)): until(f"held at {x.name}", lambda: held(x, i)["body"] is None and held(x, i)["why"], 90, 1, soft=True); x.say(f"RESULT the flagged message at {x.name}: {held(x, i)}")
    c.keep("raw-messages-held", get(c, f"/v1/chat/{g}/messages")); st = c.api("POST", f"/v1/chat/{g}/items/{at_c}/reveal", {})[0]; c.keep("raw-messages-revealed", get(c, f"/v1/chat/{g}/messages")); c.say(f"RESULT C reveals: {st} -> {held(c, at_c)}; at B still {held(b, m)['body']}"); st = c.api("POST", f"/v1/chat/{g}/items/{at_c}/hide", {})[0]; c.say(f"RESULT C hides again: {st} -> {held(c, at_c)}")
    c.say(f"RESULT C, no moderator, reports: {[c.api('POST', f'/v1/chat/{g}/items/{at_c}/flag', {'class': 'reported'})[0:2]]}"[:400]); c.say(f"C clears A's flag: {c.api('POST', f'/v1/chat/{g}/items/{at_c}/clear', {})[0:2]}"[:300])
    mine = get(a, f"/v1/communities/{g}").get("my_key_id"); fl = a.keep("raw-flags", get(a, f"/v1/chat/{g}/flags")).get("items", []); a.say(f"RESULT the list at A: {[(short(i['item_attestation_id']), [(k['class'], 'mine' if k['flagged_by'] == mine else short(k['flagged_by']), k['by_moderator'], k['cleared']) for k in i['flags']]) for i in fl]}")
    st = a.api("POST", f"/v1/chat/{g}/items/{at_a}/clear", {})[0]; back = until("shown again at C", lambda: held(c, at_c)["body"], 90, 1, soft=True); a.say(f"RESULT A clears: {st}; C reads it again: {bool(back)}")
    # ── a block made inside a shared group ──
    a.keep("raw-self-blocked-none", dict(zip(("status", "body"), a.api("GET", "/v1/self/blocked")))); a.keep("raw-peer-before", get(a, f"/v1/federation/peers/{b.c['person']}")); a.say(f"RESULT A blocks B: {json.dumps(block(a, b))}; refused at A: {refused(a)}; in the LIST of peers: {[names(a, p['key_id']) for p in get(a, '/v1/federation/peers').get('peers', []) if p.get('refused')]}; the chat was {short(ab)}, the group {short(g)}"); a.say(f"A's rooms after it: {[(k, short(v)) for k, v in members(a)]}")
    time.sleep(8); w = "after the block " + uuid.uuid4().hex[:6]; st, r = b.api("POST", f"/v1/chat/{g}/messages", {"body": w}); q = until("it arrives at A", lambda: message(a, g, w), 60, 1, soft=True); a.say(f"RESULT B writes in the group ({st}); A gets it: {bool(q)}; its author is named: {names(a, (q or {}).get('author_person')) if q else None}")
    a.say(f"RESULT everybody blocked, as A lists it: {[(names(a, p['key_id']), p.get('display_name'), p.get('since')) for p in (a.keep('raw-self-blocked-one', dict(zip(('status', 'body'), a.api('GET', '/v1/self/blocked')))).get('body') or {}).get('blocked', [])]}")
    a.keep("raw-peer-blocked", get(a, f"/v1/federation/peers/{b.c['person']}")); a.keep("raw-peers-list", get(a, "/v1/federation/peers")); a.keep("raw-messages-blocked", get(a, f"/v1/chat/{g}/messages")); a.keep("raw-people", {x.name: x.c["person"] for x in everybody})
    st, r = b.api("POST", "/v1/chat", {"key_id": a.c["person"]}, timeout=90); time.sleep(20); a.say(f"RESULT B asks for a chat again: {st} {json.dumps(r)[:200]}; A is shown: {len(get(a, '/v1/self/invites').get('invites', []))} invitations, {len(get(a, '/v1/contacts/requests').get('requests', []))} requests")
    b.say(f"RESULT B blocks A too: {json.dumps(block(b, a))[:500]}; refused at B: {refused(b)}")
    for x, y in ((a, b), (b, a)): st, r = x.api("PUT", f"/v1/federation/peers/{y.c['person']}/trust", {"trust": "unknown"}); x.say(f"RESULT {x.name} unblocks: {st} {json.dumps((r or {}).get('block'))}; trust reads {((r or {}).get('data') or {}).get('trust')}; refused: {refused(x)}")
    a.keep("raw-self-blocked-after", dict(zip(("status", "body"), a.api("GET", "/v1/self/blocked"))))
    # ── a block made before both are in one group ──
    a.say(f"RESULT A blocks D before any group: {json.dumps(block(a, d))}"); e = group(b, "Evening"); add(b, a); invite(b, e, a); answer(a, e); seated(e, a, b); invite(b, e, d); answer(d, e)
    seated(e, a, b, d)
    t = time.monotonic(); learned = until("A learns who D is", lambda: "d" in people(a, e), 240, 3, soft=True); a.say(f"RESULT blocked before the group: A knows which member D is: {bool(learned)} after {time.monotonic() - t:.0f}s of at most 240")
    w = "from D " + uuid.uuid4().hex[:6]; st, r = d.api("POST", f"/v1/chat/{e}/messages", {"body": w}); q = until("D's words at A", lambda: message(a, e, w), 90, 1, soft=True)
    a.say(f"RESULT blocked before the group: members as A knows them {people(a, e)}; D writes ({st}), A gets it: {bool(q)}, author named: {names(a, (q or {}).get('author_person')) if q else None}; asked again: {json.dumps(block(a, d)[1])}")
    st, r = a.api("PUT", f"/v1/federation/peers/{d.c['person']}/trust", {"trust": "unknown"}); t = time.monotonic(); learned = learned or until("A learns who D is", lambda: "d" in people(a, e), 120, 2, soft=True); a.say(f"RESULT unblocked: A knows which member D is: {bool(learned)} after {time.monotonic() - t:.0f}s; blocked again: {json.dumps(block(a, d)[1])}")
    a.say(f"RESULT armed, later: { {k: get(a, '/v1/accord/halt-status').get(k, 'NOT SENT') for k in ('halted', 'armed', 'holders')} }")
finally:
    for x in (*everybody, s): x.node_down()
