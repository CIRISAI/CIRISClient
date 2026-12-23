"""leg ver base tp (same|other) (online|offline) [back]: A with contact B, a chat, a group. Start over, then setup with the same or another name. Who is A then, to itself and to B?
With "back": how the two find each other again, by the app's own screens (way_back_steps.py)."""
from legs import *; import cycle
leg, ver, base, tp, which, net = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4]), sys.argv[5], sys.argv[6]; NAME = "First Example"; NAME2 = NAME if which == "same" else "Second Example"
s = Dev(leg, "s", base, ver=ver); s.node_up(); s.claim_cli(); a = Dev(leg, "a", base + 4, tp, ver=ver, dial=[f"127.0.0.1:{base}"]); b = Dev(leg, "b", base + 8, tp + 1, ver=ver, dial=[f"127.0.0.1:{base}"])
W_ = r"(row_setup|txt_setup|step_setup|btn_setup|card_setup|sheet_setup|state_setup|txt_error).*"
def setup_by_hand(name, tag):
    """The setup's own screens. Every text it shows is kept; a failed item is reported at the first try, then Try again once."""
    seen = {}; fails = []
    def note(w):
        for e in a.d.tree():
            if re.match(W_, e.test_tag) and e.text and (e.test_tag, e.text) not in seen: seen[(e.test_tag, e.text)] = w
    until("wizard", lambda: a.has("step_setup_you__next.you") or a.has("btn_setup_you_local"), 60); time.sleep(1.5)
    if a.has("btn_setup_you_local"): a.tap("btn_setup_you_local"); time.sleep(1)
    a.tap("opt_setup_you_age.adult")
    for t, v in (("name", name), ("username", a.user), ("password", PASSWORD), ("confirm", PASSWORD)): a.d.input(f"input_setup_you_{t}", v)
    note("you"); a.still(f"{tag}-1-you"); off = (a.dir / "app.log").stat().st_size
    for st in ("you", "secure", "private", "review"): note(st); a.still(f"{tag}-2-{st}"); a.tap(f"step_setup_{st}__next.{st}", 60); time.sleep(1.2)
    t = time.monotonic(); ok = False
    while time.monotonic() - t < 120:
        note("apply"); f = [e.test_tag for e in a.has(r"row_setup_apply__act\..*")]
        if a.has("destination_chats"): ok = True; break
        if f and f not in fails: fails.append(f); a.still(f"{tag}-3-failed{len(fails)}"); a.say(f"{tag}: AT TRY {len(fails)} FAILED ITEM {f}: {[(e.test_tag, e.text) for e in a.d.tree() if e.text and re.match(r'(row|txt)_setup_apply.*', e.test_tag)]}"[:1500])
        if f and len(fails) == 1 and len(seen) and not getattr(setup_by_hand, tag, 0): setattr(setup_by_hand, tag, 1); a.tap(f[0]); time.sleep(6); f2 = [e.test_tag for e in a.has(r"row_setup_apply__act\..*")]; a.say(f"{tag}: after Try again still failed: {f2}")
        elif not f and a.has("step_setup_review__next.review"):
            try: a.d.click("step_setup_review__next.review")
            except DriverError: pass
        time.sleep(1)
    a.still(f"{tag}-4-end"); lg = (a.dir / "app.log").open("rb"); lg.seek(off); L = [re.sub(r"\x1b\[[0-9;]*m", "", x) for x in lg.read().decode(errors="replace").splitlines()]; L = [x[:420] for x in L if re.search(r"\[ORDER\]|alias_held|SetupApply|claim-remote|already holds|no_admitted|identity::|not_admitted|refus", x)]; a.keep(f"{tag}-log", L); a.keep(f"{tag}-words", [[w, k[0], k[1]] for k, w in seen.items()])
    a.say(f"{tag}: setup as '{name}' reached the app={ok} in {time.monotonic()-t:.0f}s; failed items at first try={fails[:1]}; alias_held in the log={any('alias_held' in x for x in L)}"); [print("   log", x[:330], flush=True) for x in L if re.search("alias_held|minted key_id|laim", x)][:0]; return ok, fails
def ident(d): d.token = None; d.login(); o = (d.api("GET", "/v1/setup/owned-nodes")[1] or {}); return {"owner": o.get("owner"), "me": (d.api("GET", "/v1/auth/me")[1] or {}).get("user_id"), "code": (code_of(d) or {}).get("key_id")}
def files(tag): r = sorted(str(p.relative_to(a.home)) + ("/" if p.is_dir() else f" {p.stat().st_size}B") for p in a.home.rglob("*") if re.search(r"(?i)identit|key|seed|signer|pem|blob", str(p.relative_to(a.home)))); a.keep(f"files-{tag}", r); return r
def view(d, tag):
    q = {"contacts": [(x.get("key_id"), x.get("display_name") or x.get("name"), x.get("state")) for x in (d.api("GET", "/v1/contacts")[1] or {}).get("contacts", [])], "rooms": [(x.get("name"), x.get("community_id"), x.get("member_count")) for x in (d.api("GET", "/v1/communities")[1] or {}).get("communities", [])], "requests": (d.api("GET", "/v1/contacts/requests")[1] or {}).get("total"), "invites": len((d.api("GET", "/v1/self/invites")[1] or {}).get("invites", []))}
    for n, r in (("chat", room), ("group", grp)): st, m = d.api("GET", f"/v1/chat/{r}/messages"); q[n + " messages"] = [st, [x.get("body") for x in (m or {}).get("messages", []) if x.get("body")]]; st, m = d.api("GET", f"/v1/communities/{r}/members"); q[n + " members"] = [st, [x.get("key_id") or x for x in (m or {}).get("members", [])][:6] if isinstance(m, dict) else str(m)[:200]]
    d.keep(tag, q); d.say(f"{tag}: {json.dumps(q)[:1500]}"); return q
def shows(d, tag):
    for p in ("chats", "people"): d.tap(f"destination_{p}"); time.sleep(5); d.still(f"{tag}-{p}"); d.say(f"{tag} {p}: " + " | ".join(f"{e.test_tag[:44]}={e.text}" for e in d.d.tree() if e.text and re.match(r"(btn_community_chats_open|row_|contacts_|txt_|card_)", e.test_tag))[:900])
settle(a); w = reopen(a); a.d.answers_router_question = True; assert w == "Setup" and setup_by_hand(NAME, "first")[0], "first setup"
settle(b); reopen(b); assert b.setup("new_id") == 0; b.login(); a.login(); time.sleep(3)
b.tap("destination_people"); st, r = a.api("POST", "/v1/contacts", {"key_id": code_of(b)["code"]}); pb = r.get("key_id"); st, r = a.api("POST", "/v1/chat", {"key_id": pb}, timeout=90); accept_all(b); until("two", lambda: all(any(m == 2 for m, _ in members(d)) for d in (a, b)), 120); room = next(c for m, c in members(a) if m == 2)
for i in range(6):
    d = (a, b)[i % 2]; until("sent", lambda: d.api("POST", f"/v1/chat/{room}/messages", {"body": f"before {i} from {d.name}"})[0] in (200, 201), 60, 2)
grp = a.api("POST", "/v1/communities", {"name": "Garden group"})[1]["community_id"]; until("inv", lambda: a.api("POST", f"/v1/communities/{grp}/members", {"key_id": pb}, timeout=60)[0] in (200, 201, 202), 90, 3)
until("B in", lambda: [b.api("POST", f"/v1/self/invites/{i['proposal_id']}/accept", {}) for i in (b.api("GET", "/v1/self/invites")[1] or {}).get("invites", []) if i.get("group_id") == grp], 90, 1); until("group of two", lambda: all(next((m for m, k in members(d) if k == grp), 0) == 2 for d in (a, b)), 90); until("sent", lambda: a.api("POST", f"/v1/chat/{grp}/messages", {"body": "group before from a"})[0] in (200, 201), 60, 2); time.sleep(8)
old = ident(a); a.say(f"BEFORE {json.dumps(old)}"); view(a, "v0"); view(b, "v0"); shows(b, "s0"); f0 = files("0-before")
if net == "offline": close_all(b); s.node_down(); a.say("the other nodes are closed: nobody reachable")
cycle.act(a, "start", 1); f1 = files("1-after-start-over"); a.say(f"key files before {len(f0)}, after Start over {len(f1)}; gone {[x for x in f0 if x not in f1][:12]}")
a.d.answers_router_question = True; ok, fails = setup_by_hand(NAME2, "again"); new = ident(a); f2 = files("2-after-setup"); a.still("again-shell")
a.say(f"AFTER {json.dumps(new)}")
a.say(f"RESULT 1 ({which} name, {net}): setup done={ok}; first try clean={not fails}; signed in={bool(a.token)}; personal ID the same={bool(old['owner']) and old['owner'] == new['owner']} (contact code's the same={old['code'] == new['code']})")
a.say(f"key files now: {f2}"[:1800])
if net == "offline": s.node_up(); settle(b); reopen(b); b.login(); time.sleep(5)
if "back" in sys.argv:
    exec(compile((HERE / "way_back_steps.py").read_text(), "way_back_steps.py", "exec")); raise SystemExit
time.sleep(20); view(a, "v1"); view(b, "v1"); shows(b, "s1"); shows(a, "s1")
def tell(x, y, r, body, secs=90):
    st = x.api("POST", f"/v1/chat/{r}/messages", {"body": body}); g = until("arrives", lambda: body in json.dumps(y.api("GET", f"/v1/chat/{r}/messages")[1]), secs, 1, soft=True) if st[0] in (200, 201) else None; x.say(f"'{body}': sent {st[0]} {'' if st[0] in (200, 201) else json.dumps(st[1])[:260]}; arrives at {y.name}={bool(g)}"); return bool(g)
tell(b, a, room, "after from b"); tell(b, a, grp, "group after from b"); tell(a, b, room, "after from a", 45); tell(a, b, grp, "group after from a", 45); time.sleep(5); view(a, "v2"); view(b, "v2"); shows(b, "s2"); shows(a, "s2")
close_all(a); reopen(a); r3 = ident(a); a.say(f"after a restart: ID as after setup={r3['owner'] == new['owner']}"); time.sleep(10); view(a, "v3"); close_all(a); close_all(b)
