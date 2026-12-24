"""Two people, each an app on its own node, joined through a local relay node."""
from rig import *
def add_by_code(a, code, say="add"):
    a.tap("destination_people"); time.sleep(1.5)
    if not a.has("input_contacts_add_key"): a.tap("btn_contacts_add_open"); time.sleep(1)
    a.d.input("input_contacts_add_key", code, verify=False); time.sleep(.5); a.still(f"{say}-0-typed"); a.tap("btn_contacts_add_submit")
    # Add asks first (CSD-005 `ask_add`); an app from before that sends at once.
    if until("the add's question", lambda: a.has("btn_contacts_add_confirm"), 4, .2, soft=True): a.still(f"{say}-0-asked"); a.tap("btn_contacts_add_confirm")
    return time.monotonic()
def code_of(b):
    """B's own contact code, from the route the app's card reads."""
    st, r = b.api("GET", "/v1/self/contact-code")
    if st != 200: st, r = b.api("POST", "/v1/self/contact-code", {})
    return b.keep("contact-code", r)
def watch(devs, secs, tag, stop=None, every=1.0, shots=True, pats=r"(txt|btn|row|state|card|contacts|invitation|sheet)_?.*(contact|chat|invit|request|unproven|unfinished|call).*"):
    """What each screen says, written each time it changes."""
    rx = re.compile(pats); last = {}; out = []; t0 = time.monotonic()
    while time.monotonic() - t0 < secs:
        for d in devs:
            try: tr = d.d.tree(); sc = d.d.screen()
            except DriverError: continue
            now = [sc] + sorted(f"{e.test_tag}={e.text}" if e.text else e.test_tag for e in tr if rx.fullmatch(e.test_tag))
            if now != last.get(d.name):
                gone = [x for x in last.get(d.name, []) if x not in now]; new = [x for x in now if x not in last.get(d.name, [])]
                last[d.name] = now; t = round(time.monotonic() - t0, 1); out.append([t, d.name, {"new": new, "gone": gone}])
                print(f"  +{t}s {d.name}: NEW {' | '.join(x[:210] for x in new)}   GONE {' | '.join(x[:60] for x in gone)}", flush=True)
                if shots: d.still(f"{tag}-{int(t):03d}")
        if stop and stop(): break
        time.sleep(every)
    (devs[0].ev / f"{tag}-watch.json").write_text(json.dumps(out, indent=1, ensure_ascii=False)); return round(time.monotonic() - t0, 1)
READS = ("/v1/contacts", "/v1/contacts/requests", "/v1/contacts/connect-requests", "/v1/self/invites", "/v1/communities")
def reads(d, tag): return d.keep(tag, {p: d.api("GET", p) for p in READS})
ACCEPT = r"btn_(contacts_chat_accept_urn.*|contact_request_accept_[0-9a-f]+|invitation_accept_.*|contacts_unproven_accept_open.*)"
CONFIRM = r"btn_(contacts_chat_accept|invitation_answer_accept|contacts_unproven_accept|contact_request_accept)_confirm"
def members(d): return [(c.get("member_count"), c.get("community_id")) for c in (d.api("GET", "/v1/communities")[1] or {}).get("communities", [])]
def accept_all(b, tag="accept", rounds=3):
    """Every Accept B is offered on People, each behind its confirm. Returns how many presses it took."""
    n = 0
    for i in range(rounds):
        b.tap("destination_people"); f = until("an accept", lambda: b.has(ACCEPT), 25, soft=True)
        if not f: break
        b.still(f"{tag}-{i}-offered"); b.tap(f[0].test_tag); time.sleep(1.2); c = b.has(CONFIRM)
        b.still(f"{tag}-{i}-confirm")
        if c: b.tap(c[0].test_tag)
        n += 1; b.say(f"{tag}: accepted {f[0].test_tag[:48]} confirm={'yes' if c else 'no'}"); time.sleep(4)
        if any(m and m >= 2 for m, _ in members(b)): break
    b.still(f"{tag}-end"); return n
def open_pair(d):
    d.tap("destination_chats"); f = until("a chat row", lambda: d.has(r"btn_community_chats_open_pair\..*"), 40); d.tap(f[0].test_tag); until("chat", lambda: d.has("input_chat_body"), 40); return f[0].test_tag
def talk(a, b, tag="talk"):
    """One message each way, read from the other screen."""
    ok = {}
    for x in (a, b): open_pair(x)
    for x, y in ((a, b), (b, a)):
        msg = f"hello from {x.name} {uuid.uuid4().hex[:5]}"; x.d.input("input_chat_body", msg); x.tap("btn_chat_send"); t = time.monotonic()
        got = until("msg", lambda: any(msg in (e.text or "") for e in y.d.tree()), 60, .5, soft=True); ok[f"{x.name}->{y.name}"] = round(time.monotonic() - t, 1) if got else None
    a.still(f"{tag}-end"); b.still(f"{tag}-end"); a.say(f"{tag}: {ok}"); return ok
