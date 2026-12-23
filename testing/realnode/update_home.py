"""leg base tp newver : a home used on 0.7.6 with the 0.7.0 app, then opened by the new app on the candidate."""
from legs import *
from pair_up import pair
import base64, shutil
leg, base, tp = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]); OLDJAR = os.environ["APPJAR_OLD"]
s = Dev(leg, "s", base, ver="076"); s.node_up(); s.claim_cli()
a = Dev(leg, "a", base + 4, tp, ver="076", dial=[f"127.0.0.1:{base}"]); b = Dev(leg, "b", base + 8, tp + 1, ver="076", dial=[f"127.0.0.1:{base}"]); a.jar = OLDJAR
for d in (a, b):
    settle(d); w = reopen(d)
    if w == "Setup": rc = d.setup("new_id", *(["--lenient"] if d is a else [])); d.say(f"setup rc={rc}"); assert d.login(), "not set up"
time.sleep(4); b.tap("destination_people"); st, r = a.api("POST", "/v1/contacts", {"key_id": code_of(b)["code"]}); a.say(f"adds B: {st}"); pb = r.get("key_id"); st, r = a.api("POST", "/v1/chat", {"key_id": pb}, timeout=90); a.say(f"opens the chat: {st}"); accept_all(b); until("two", lambda: any(m == 2 for m, _ in members(a)) and any(m == 2 for m, _ in members(b)), 120)
room = next(c for m, c in members(a) if m == 2)
for i in range(24):
    d = (a, b)[i % 2]
    for _ in range(20):
        st, r = d.api("POST", f"/v1/chat/{room}/messages", {"body": f"old message {i:02d} from {d.name}"})
        if st in (200, 201): break
        time.sleep(2)
    assert st in (200, 201), (st, r)
st, f = a.api("POST", f"/v1/chat/{room}/files", {"name": "from-0.7.6.txt", "data_base64": base64.b64encode(b"kept across the update\n" * 40).decode()}); a.say(f"file {st}"); fid = f.get("attestation_id")
st, g = a.api("POST", "/v1/communities", {"name": "Old garden group"}); a.say(f"group {st}")
c = Dev(leg, "c", base + 12, ver="076", dial=[f"127.0.0.1:{base}"]); c.node_up(); c.claim_cli(); time.sleep(6); st, r = c.api("POST", "/v1/contacts", {"key_id": code_of(a)["code"]}); st2, r2 = c.api("POST", "/v1/chat", {"key_id": r.get("key_id")}, timeout=90); c.say(f"C asks A: {st} {st2}"); until("a waiting request", lambda: (a.api("GET", "/v1/contacts/requests")[1] or {}).get("total"), 90, soft=True); time.sleep(5)
def snap(tag):
    m = [x for x in (a.api("GET", f"/v1/chat/{room}/messages")[1] or {}).get("messages", [])]; fl = a.api("GET", f"/v1/chat/{room}/files/{fid}")[1] or {}
    q = {"contacts": sorted(x.get("key_id", "") for x in (a.api("GET", "/v1/contacts")[1] or {}).get("contacts", [])), "rooms": sorted((x.get("community_id"), x.get("name"), x.get("member_count")) for x in (a.api("GET", "/v1/communities")[1] or {}).get("communities", [])), "old messages": sorted(x["body"] for x in m if (x.get("body") or "").startswith("old message")), "file bytes": len(base64.b64decode(fl.get("data_base64") or "")), "requests": (a.api("GET", "/v1/contacts/requests")[1] or {}).get("total"), "invites": len((a.api("GET", "/v1/self/invites")[1] or {}).get("invites", [])), "me": (a.api("GET", "/v1/auth/me")[1] or {}).get("user_id"), "owner": (a.api("GET", "/v1/setup/owned-nodes")[1] or {}).get("owner"), "age": (a.api("GET", "/v1/self/age")[1] or {}).get("band") or a.api("GET", "/v1/self/age")[1]}
    a.keep(tag, q); a.say(f"{tag}: contacts {len(q['contacts'])} rooms {[(n, k) for _, n, k in q['rooms']]} old messages {len(q['old messages'])} file {q['file bytes']}B requests {q['requests']} invites {q['invites']} owner {'set' if q['owner'] else q['owner']}"); return q
def same(q, tag): d = {k: (before[k] if k != "old messages" else len(before[k]), q[k] if k != "old messages" else len(q[k])) for k in before if json.dumps(before[k]) != json.dumps(q[k])}; a.say(f"{tag}: {'EVERYTHING THERE' if not d else 'DIFFERENT ' + json.dumps(d)[:900]}"); return not d
a.tap("destination_chats"); time.sleep(5); a.still("up-0-before-chats"); a.tap("destination_people"); time.sleep(5); a.still("up-0-before-people"); before = snap("up-0-before"); close_all(a); a.say(f"0.7.6 home closed: {sum(p.stat().st_size for p in a.home.rglob('*') if p.is_file())//1024} KB")
a.setver(sys.argv[4]); a.jar = None
def first(tag):
    """Open the app; when does the node answer, when is the sign-in there, when are the chats there."""
    settle(a); t = time.monotonic(); L = (a.dir / "app.log").stat().st_size; a.app_up(); h = until("node", lambda: http("GET", a.url + "/health", timeout=2)[0] == 200, 300, .2, soft=True); th = time.monotonic() - t; seen = []
    w = until("screen", lambda: a.d.screen() not in ("Startup", "", "unknown") and a.d.screen(), 300, .3, soft=True); tl = time.monotonic() - t; a.still(tag + "-1-first-screen"); a.say(f"{tag}: node answers {th:.1f}s{'' if h else ' (NEVER)'}; {w} after {tl:.1f}s")
    if w == "Login": t2 = time.monotonic(); signin(a); u = until("chats", lambda: a.has(r"btn_community_chats_open_pair\..*"), 90, .3, soft=True); a.say(f"{tag}: chats there {time.monotonic()-t2:.1f}s after signing in ({bool(u)})")
    lg = (a.dir / "app.log").open("rb"); lg.seek(L); x = re.sub(r"\x1b\[[0-9;]*m", "", lg.read().decode(errors="replace")); a.keep(tag + "-migration", [l[:330] for l in x.splitlines() if re.search(r"(?i)migrat|schema|store (is|was)|reinde|upgrad", l)][:60]); a.login(); return th
th = first("up-1"); time.sleep(5); ok = same(snap("up-1-after"), "up-1"); st, r_ = a.api("GET", "/v1/self/network/port-mapping"); a.say(f"router after the update: question shown={bool(a.has('btn_direct_connect_not_now'))}, enabled={(r_ or {}).get('enabled')}, ask={(r_ or {}).get('ask')}"); assert not (r_ or {}).get("enabled"); a.tap("destination_chats"); time.sleep(4); a.still("up-1-chats"); a.tap("destination_people"); time.sleep(5); a.still("up-1-people"); b.login(); talk(a, b, "up-1-talk"); health(a, "up-1"); close_all(a)
