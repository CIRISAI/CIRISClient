"""leg ver base tp: a home with things in it, for card_cases.py. Each thing of testing/gate/case_overlays/given.yaml is made on real nodes, over their own
routes: A is set up in the app; S (the relay's owner), B to E, H, I and J are people on nodes nobody looks at, and M is a second node of A's own. The home is kept as RUNROOT/<leg>/home.tgz and put
back before each run, because a case that the node says yes to uses a thing up. ids.json in it: what the rows of each thing carry in their tags.
A device with the AI assistant is kept as it was set up; what its pages list is made at every start (`assistants_things`), as a restart forgets some of it."""
from legs import *
import base64, secrets, tarfile
HOLDS = ("contact", "chat", "message", "group", "note", "file", "request_sent", "request_waiting", "request_in", "request_ignored", "invite", "chat_invite", "unfinished_chat", "contact_new",
         "device", "second_node", "setting", "peer")

def kept(leg): return R / os.environ.get("RUNROOT", "run") / leg / "home.tgz"
def device(leg, ver, base, tp): return Dev(leg, "a", base + 4, tp, ver=ver, dial=[f"127.0.0.1:{base}"])

def take(d, what, m, path, body=None, ok=(200, 201, 202)):
    st, r = d.api(m, path, body, timeout=90)
    if st not in ok: raise SystemExit(f"{what}: {m} {path} answered {st} {json.dumps(r)[:300]}")
    return r
def accept(d, wait=90):
    """Every invitation of this person, accepted over the route."""
    def go():
        n = [d.api("POST", f"/v1/self/invites/{i['proposal_id']}/accept", {})[0] for i in (d.api("GET", "/v1/self/invites")[1] or {}).get("invites", [])]
        return n and all(s in (200, 201, 202) for s in n)
    return until(f"{d.name} accepts", go, wait, 1.5)

def make(leg, ver, base, tp):
    s, a = Dev(leg, "s", base, ver=ver), device(leg, ver, base, tp)
    b, c, e, g = (Dev(leg, n, base + 4 * (i + 2), ver=ver, dial=[f"127.0.0.1:{base}"]) for i, n in enumerate("bcde"))
    h, i, j, m = (Dev(leg, n, base + 4 * k, ver=ver, dial=[f"127.0.0.1:{base}"]) for k, n in zip((6, 7, 8, 9), "hijm"))
    code = {}
    for d in (h, j):   # a person who is never there, and one who is only a contact: their codes are all that is needed
        settle(d); d.node_up(); d.claim_cli(); code[d] = code_of(d)["code"]; d.node_down()
    for d in (s, b, c, e, g, i):
        settle(d); d.node_up(); d.claim_cli()
    settle(a)
    if reopen(a) == "Setup" and a.setup("new_id") != 0: raise SystemExit("the first run did not finish")
    a.login(); f = lambda name, text: {"name": name, "format": "text/plain", "data_base64": base64.b64encode(text.encode()).decode()}
    ben = take(a, "contact", "POST", "/v1/contacts", {"key_id": code_of(b)["code"]})["key_id"]
    room = take(a, "chat", "POST", "/v1/chat", {"key_id": ben})["community_id"]; accept(b)
    until("the chat has two", lambda: any(m == 2 and k == room for m, k in members(a)) and any(m == 2 and k == room for m, k in members(b)), 90)
    take(a, "message", "POST", f"/v1/chat/{room}/messages", {"body": "Are you coming on Friday?"}); take(b, "message", "POST", f"/v1/chat/{room}/messages", {"body": "Yes, at seven."})
    group = take(a, "group", "POST", "/v1/communities", {"name": "Reading group"})["community_id"]; take(a, "group invite", "POST", f"/v1/communities/{group}/members", {"key_id": ben}); accept(b)
    until("the group has two", lambda: any(m == 2 and k == group for m, k in members(a)), 90)
    take(a, "note", "POST", "/v1/notes", {"body": "Buy bread."}); take(a, "file in the group", "POST", "/v1/files", {"community_id": group, **f("chapter-one.txt", "It was a dark night.")}); take(a, "file in the notes", "POST", "/v1/files", f("list.txt", "bread, tea"))
    # a stranger who asks, and invites; and somebody who has not answered yet
    ava = code_of(a)["code"]; me = take(c, "stranger's contact", "POST", "/v1/contacts", {"key_id": ava})["key_id"]; take(c, "stranger's request", "POST", "/v1/chat", {"key_id": me, "connect_request": True})
    theirs = take(c, "stranger's group", "POST", "/v1/communities", {"name": "Choir"})["community_id"]; take(c, "stranger's invitation", "POST", f"/v1/communities/{theirs}/members", {"key_id": me})
    take(i, "second stranger's contact", "POST", "/v1/contacts", {"key_id": ava}); ian = i.c["person"]
    sam = take(a, "contact who has not answered", "POST", "/v1/contacts", {"key_id": code_of(s)["code"]})["key_id"]; take(a, "request sent", "POST", "/v1/chat", {"key_id": sam, "connect_request": True})
    erin = take(a, "contact who invites", "POST", "/v1/contacts", {"key_id": code_of(e)["code"]})["key_id"]; take(e, "their contact", "POST", "/v1/contacts", {"key_id": ava}); take(e, "their invitation to a chat", "POST", "/v1/chat", {"key_id": me, "connect_request": True})
    eve = take(a, "contact who goes away", "POST", "/v1/contacts", {"key_id": code_of(g)["code"]})["key_id"]
    # a contact and nothing more; a chat nobody came to, its request cancelled
    rows = lambda path, key: (a.api("GET", path)[1] or {}).get(key) or []
    jan = take(a, "contact and nothing more", "POST", "/v1/contacts", {"key_id": code[j]})["key_id"]; hal = take(a, "contact who is never there", "POST", "/v1/contacts", {"key_id": code[h]})["key_id"]
    alone = take(a, "chat nobody comes to", "POST", "/v1/chat", {"key_id": hal, "connect_request": True}).get("community_id")
    alone = alone or until("the chat nobody comes to", lambda: next((r["community_id"] for r in rows("/v1/contacts/connect-requests", "requests") if r.get("key_id") == hal and r.get("community_id")), None), 90)   # a busy node answers before it has made it
    for r in [r["request_id"] for r in rows("/v1/contacts/connect-requests", "requests") if r.get("key_id") == hal]: take(a, "its request cancelled", "DELETE", f"/v1/contacts/connect-requests/{r}")
    a.say(f"unfinished chat: {[c.get('unfinished_chat') for c in rows('/v1/communities', 'communities') if c.get('community_id') == alone]}")
    # a second node of this person's own, not made known; and a setting nothing reads
    settle(m); m.node_up(); pin = until("the second node's PIN", lambda: (http("GET", m.url + "/v1/setup/status")[1].get("data") or {}).get("claim_pin_file"), 90)
    take(a, "second node", "POST", "/v1/setup/claim-remote", {"node_code": http("GET", m.url + "/v1/federation/node-code")[1]["code"], "claim_pin": Path(pin).read_text().strip(), "cohort_scope": "self", "target_url": m.url})
    take(a, "setting", "PUT", "/v1/config/aaa.case_secret", {"value": "one", "reason": "a test home's own setting"})
    seen = until("the messages, the request and the invitations are here", lambda: len((a.api("GET", f"/v1/chat/{room}/messages")[1] or {}).get("messages", [])) >= 2 and len((a.api("GET", "/v1/self/invites")[1] or {}).get("invites", [])) >= 3, 120, 2, soft=True)
    unwanted = until("the second stranger's request", lambda: [r["grant_attestation_id"] for r in rows("/v1/contacts/requests", "requests") if r.get("requester_key_id") == ian], 240, 2)[0]
    take(a, "request ignored", "POST", f"/v1/contacts/requests/{unwanted}/ignore", {})
    a.say(f"everything arrived: {bool(seen)}"); [d.node_down() for d in (g, b, c, e, i, m, s)]
    take(a, "request that cannot leave", "POST", "/v1/chat", {"key_id": eve, "connect_request": True}); a.keep("filled", {p: a.api("GET", p) for p in (*READS, "/v1/contacts/requests", "/v1/notes", "/v1/drive", "/v1/self/nodes", f"/v1/chat/{room}/messages")})
    for place in ("people", "chats", "files", "me"): a.tap(f"destination_{place}"); time.sleep(3); a.still(f"filled-{place}")
    first = lambda path, key, by, whose, what: [str(r[what]) for r in rows(path, key) if r.get(by) == whose and r.get(what)]
    waits = lambda who: first("/v1/contacts/connect-requests", "requests", "key_id", who, "request_id")
    ids = {"contact": [ben], "chat": [room], "group": [group], "message": [m["attestation_id"] for m in rows(f"/v1/chat/{room}/messages", "messages") if m.get("mine")], "note": [n["attestation_id"] for n in rows("/v1/notes", "notes")],
           "file": [x["attestation_id"] for x in [*rows("/v1/drive", "files"), *rows(f"/v1/chat/{group}/files", "files")]], "request_sent": [sam, *waits(sam)], "request_waiting": [eve, *waits(eve)],
           "request_in": [r["grant_attestation_id"] for r in rows("/v1/contacts/requests", "requests")], "invite": [i["proposal_id"] for i in rows("/v1/self/invites", "invites") if not i.get("is_pair_room")],
           "chat_invite": [erin, *first("/v1/self/invites", "invites", "chat_with", erin, "proposal_id")], "request_ignored": [unwanted, ian], "contact_new": [jan], "unfinished_chat": [alone, hal],
           "second_node": [n["key_id"] for n in rows("/v1/setup/owned-nodes", "nodes") if not n.get("is_self")], "setting": ["aaa.case_secret"]}
    # the three ways the app writes an id into a tag: as it is, in small letters and underscores (InviteTags.slug), after its last colon (CommunityTags.slug)
    # (of two that are as long, the id as it is comes first: it is the one a row is walked to by)
    ids = {k: sorted(dict.fromkeys(x for i in v for x in (i, re.sub("[^a-z0-9]+", "_", i.lower()).strip("_"), i.rsplit(":", 1)[-1])), key=len, reverse=True) for k, v in ids.items() if v}
    (a.dir / "ids.json").write_text(json.dumps(a.keep("ids", ids), indent=1)); a.say(f"ids of {', '.join(ids)}"); keep(a); return a

def keep(a):
    close_all(a)
    with tarfile.open(kept(a.leg), "w:gz") as z: z.add(a.dir, arcname=a.dir.name)
    a.say(f"kept as {kept(a.leg)}")
def put_back(a):
    """The home as it was kept, at the place it was made at. Nothing of this device may be running; make the device anew afterwards."""
    if a.listen_pid() or a._pid("app"): raise SystemExit("the kept home is in use")
    shutil.rmtree(a.dir)
    with tarfile.open(kept(a.leg)) as z: z.extractall(a.dir.parent, filter="tar")
def ids_of(a): return json.loads((a.dir / "ids.json").read_text()) if (a.dir / "ids.json").exists() else {}

ASKS = ("Should I post the draft to the group before Ada reviews it?", "Should I move the reading to Thursday?", "May I tell Ben the new address?", "Should I accept the invitation to the choir?",
        "Should I order the blue paper or the white?", "May I share the summary with the group?", "Should I answer the letter from the library?", "May I put the meeting off by a week?")
WORK = ("Order new toner for the office printer", "Book the small room for Friday", "Write the invitation to the summer party", "Sort the photos of the trip", "Collect the books for the reading group")
def assistants_things(a):
    """The things of given.yaml that are made on a running assistant. The stand-in model reads $defer and $tool as its decision."""
    post = lambda what, path, body: take(a, what, "POST", path, body)
    post("adapter_added", "/v1/system/adapters/a2a", {"config": None, "force": False, "auto_start": False, "persist": False})
    post("connector", "/v1/connectors/sql", {"connector_type": "sql", "config": {"connector_name": "Test database", "database_type": "sqlite", "host": "localhost", "port": 1, "database": "none.db", "username": "nobody", "password": "none"}})
    for name, does, line in (("shopping-list", "Keeps a shopping list", "Write each item on a line of its own."), ("packing-list", "Keeps a packing list", "Write what goes into the bag.")):
        post("imported_skill", "/v1/system/adapters/import-skill", {"skill_md_content": f"---\nname: {name}\ndescription: {does}\nversion: 1.0.0\n---\n{line}", "auto_load": False})
    for name, on in (("Test collector", True), ("Second collector", False)):   # the discard port of this computer
        post("export_destination", "/v1/telemetry/export/destinations", {"name": name, "endpoint": "http://127.0.0.1:9/v1/metrics", "format": "otlp", "signals": ["metrics"], "interval_seconds": 3600, "enabled": on})
    for name in ("Order toner", "Water the plants"):
        post("scheduled_task", "/v1/scheduler/tasks", {"name": name, "goal_description": f"{name}, for the office", "trigger_prompt": name, "defer_until": "2031-01-01T09:00:00+00:00"})
    post("env_item", "/v1/memory/store", {"node": {"id": "item_case", "type": "concept", "scope": "environment", "attributes": {"name": "Ladder", "category": "have", "quantity": 1, "condition": "good"}}})
    def count(path, key):
        b = a.api("GET", path)[1]; b = b.get("data", b) if isinstance(b, dict) else b
        return len(b if isinstance(b, list) else (b or {}).get(key) or [])
    def one_by_one(what, messages, path, key):
        """Sent alone, each: what comes while the assistant is still at the one before is taken into that one. (It answers 60 requests a minute.)"""
        n = count(path, key)
        for m in messages:
            post(what, "/v1/agent/message", {"message": m}); time.sleep(1.5)
            more = until(f"the assistant's {what}", lambda: (lambda c: c > n and c)(count(path, key)), 60, 2, soft=True)
            if not more: raise SystemExit(f"{what}: the assistant made none of {m!r}; it has {n}")
            n = more
        a.say(f"{what}: {n}")
    one_by_one("deferral", [f"$defer {q}" for q in ASKS], "/v1/wa/deferrals", "deferrals")
    one_by_one("proposal", [f"$tool create_ticket {json.dumps({'goal_description': w})}" for w in WORK], "/v1/tickets?status_filter=blocked", "tickets")
    # another account of this assistant, which asks to partner
    word = secrets.token_urlsafe(18); post("the other account", "/v1/users", {"username": "second.account", "password": word, "api_role": "OBSERVER"})
    st, r = http("POST", a.url + "/v1/auth/login", body={"username": "second.account", "password": word}); own = r.get("access_token") or (r.get("data") or {}).get("access_token")
    if not own: raise SystemExit(f"the other account: signing in answered {st}")
    st, r = http("POST", a.url + "/v1/consent/grant", own, {"user_id": "second.account", "stream": "partnered", "categories": ["interaction", "preference", "improvement"], "reason": "I would like us to learn from each other."})
    if st != 200 or not count("/v1/partnership/pending", "requests"): raise SystemExit(f"partnership_request: {st} {json.dumps(r)[:300]}")
    # more than one page (100) of the assistant's own record: each of the two writes an entry of its own. (Its count is of what a read of this size finds.)
    def entries(): b = a.api("GET", "/v1/audit/entries?limit=1000")[1]; return (b.get("data") or b).get("total") or 0
    n = entries()
    while n < 105:
        for do in ("pause", "resume"): post("long_record", f"/v1/system/runtime/{do}", {"reason": "a longer record"}); time.sleep(1.1)
        if (m := entries()) <= n: raise SystemExit(f"long_record: the record stays at {n} entries")
        n = m; time.sleep(1.1)
    a.say(f"long_record: {n} entries")

if __name__ == "__main__":
    leg, ver, base, tp = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4]); make(leg, ver, base, tp)
