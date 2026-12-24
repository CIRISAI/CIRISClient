"""leg va vb base tp part: decline | cancel | retry. Fresh pair per part (leg name + part)."""
from pair_up import *
leg, va, vb, base, tp, part = sys.argv[1], sys.argv[2], sys.argv[3], int(sys.argv[4]), int(sys.argv[5]), sys.argv[6]; Dev.jar = sys.argv[7] if len(sys.argv) > 7 else None; s, a, b = pair(leg, va, vb, base, tp)
time.sleep(4); code = code_of(b)["code"]; REQ = r"(txt|btn)_(contacts_request|chat_request|contacts_pending|community_chats_unfinished|community_chats_request).*|btn_contacts_request.*"
def show(d, tag):
    d.still(tag); t = "\n".join(l[:330] for l in d.text().splitlines() if not l.startswith(("destination_", "btn_stop", "opt_", "shell_", "input_"))); print(f"--- {d.name} {tag} ({d.d.screen()})\n{t}", flush=True)
def out(d): r = d.api("GET", "/v1/contacts/connect-requests"); d.say("connect-requests: " + json.dumps(r[1])[:900]); return r
if part == "decline":
    st, r = b.api("POST", "/v1/contacts", {"key_id": code_of(a)["code"]}); b.say(f"B already has A as a contact, no chat asked for: {st}"); time.sleep(4)
    add_by_code(a, code, "dec-add"); b.tap("destination_people"); until("an accept", lambda: b.has(ACCEPT), 90); show(b, "dec-1-offered")
    for i in range(3):
        f = b.has(r"btn_(contacts_chat_decline_urn.*|contact_request_ignore_[0-9a-f]+|contacts_unproven_decline_open.*)")
        if not f: break
        pick = next((x for x in f if "decline" in x.test_tag), f[0]); b.say("B presses " + pick.test_tag[:50]); b.tap(pick.test_tag); time.sleep(1.5); show(b, f"dec-2-{i}-confirm"); c = b.has(r"btn_.*(decline|ignore).*_confirm")
        if c: b.tap(c[0].test_tag)
        time.sleep(4)
    show(b, "dec-3-after"); a.tap("destination_people"); watch([a], 75, "dec-4-a-told", every=2); show(a, "dec-4-people"); out(a); reads(a, "dec-4-reads"); reads(b, "dec-4-reads"); a.tap("destination_chats"); time.sleep(4); show(a, "dec-5-chats")
    f = a.has(r"btn_community_chats_unfinished_remove.*")
    if f: a.tap(f[0].test_tag); time.sleep(1.5); show(a, "dec-6-remove-confirm"); c = a.has(r"btn_.*(remove|leave_unfinished).*_confirm"); (a.tap(c[0].test_tag) if c else None); time.sleep(6); show(a, "dec-7-removed"); a.say("Remove leaves the chat listed: " + str(bool(a.has(r"row_community_chats_room\..*")))); a.keep("dec-7-reads", {p: a.api("GET", p) for p in READS})
    else: a.say("no Remove offered on Chats after a decline")
if part in ("cancel", "retry"):
    close_all(b); s.node_down(); time.sleep(3); add_by_code(a, code, f"{part}-add"); watch([a], 25, f"{part}-1", every=1); show(a, f"{part}-1-people"); r = out(a); a.keep(f"{part}-1-requests", r); a.tap("destination_chats"); time.sleep(4); show(a, f"{part}-1-chats")
    q = a.has(r"btn_community_chats_open_pair\..*")
    if q: a.tap(q[0].test_tag); time.sleep(5); show(a, f"{part}-1-chat")
    a.tap("destination_people"); time.sleep(3)
    if part == "cancel":
        f = a.has(r"btn_contacts_request_cancel\..*"); a.say("Cancel offered on People: " + str(bool(f)))
        if f:
            a.tap(f[0].test_tag); time.sleep(1.5); show(a, "cancel-2-confirm"); c = a.has(r"btn_.*cancel.*_confirm"); (a.tap(c[0].test_tag) if c else None); time.sleep(5); show(a, "cancel-3-after"); a.keep("cancel-3-requests", out(a)); a.tap("destination_chats"); time.sleep(4); show(a, "cancel-3-chats")
            f = a.has(r"btn_community_chats_unfinished_remove.*"); a.say("Remove offered on Chats: " + str(bool(f)))
            if f: a.tap(f[0].test_tag); time.sleep(1.5); show(a, "cancel-4-remove-confirm"); c = a.has(r"btn_.*(remove|leave_unfinished).*_confirm"); (a.tap(c[0].test_tag) if c else None); time.sleep(6); show(a, "cancel-5-removed")
            s.node_up(); reopen(b); b.login(); b.tap("destination_people"); time.sleep(60); show(b, "cancel-6-b"); b.say("a cancelled request reached B: " + str(bool(b.has(ACCEPT)))); reads(b, "cancel-6-reads")
    else:
        f = a.has(r"btn_contacts_request_retry\..*"); a.say("Try again offered on People: " + str(bool(f)))
        if f: a.tap(f[0].test_tag); watch([a], 12, "retry-2", every=.7); show(a, "retry-2"); a.keep("retry-2-requests", out(a))
        s.node_up(); reopen(b); b.login(); b.tap("destination_people"); f = a.has(r"btn_contacts_request_retry\..*")
        t = watch([a, b], 400, "retry-3", stop=lambda: b.has(ACCEPT), every=2); b.say(f"arrived {t}s after the mesh came back, no press"); a.keep("retry-3-requests", out(a)); show(a, "retry-3")
