"""The way back after Start over, run by same_name.py with "back": B leaves the old chat, A adds B, B accepts, both write, B opens the chat by its own button."""
# ruff: noqa: F821  (the names are same_name.py's)
def said(d, tag, extra=""):
    """What this person can read now, and what can be pressed, with whether it is on screen without scrolling."""
    d.still(tag); d.say(f"{tag} [{d.d.screen()}]: " + " | ".join(f"{e.test_tag[:46]}={(e.text or '')[:170]}{'' if e.width > 0 else ' (off screen)'}" for e in d.d.tree() if (e.text or "btn_" in e.test_tag) and re.match(r"(btn_|txt_|contacts_|row_|state_|sheet_|notice|card_|chat_)" + extra, e.test_tag) and not e.test_tag.startswith(("btn_nav", "btn_emergency")))[:2300])
def tell(x, y, r, body, secs=60):
    st = x.api("POST", f"/v1/chat/{r}/messages", {"body": body}); g = until("arrives", lambda: body in json.dumps(y.api("GET", f"/v1/chat/{r}/messages")[1]), secs, 1, soft=True) if st[0] in (200, 201) else None; x.say(f"'{body}': sent {st[0]}; arrives at {y.name}={bool(g)}")
time.sleep(10); M = "btn_community_chats_open_pair." + room
b.tap("destination_chats"); time.sleep(3); said(b, "w1-b-chats"); b.tap(M if b.has(re.escape(M)) else b.has(r"btn_community_chats_open_pair\..*")[0].test_tag); until("chat", lambda: b.has("input_chat_body"), 40); b.d.input("input_chat_body", "are you there?"); b.tap("btn_chat_send"); time.sleep(15); said(b, "w2-b-old-chat-after-writing")
b.tap("btn_chat_more"); b.tap("btn_chat_leave"); time.sleep(2); said(b, "w3-b-pressed-leave"); time.sleep(8); said(b, "w3-b-after-leave"); b.say(f"B's rooms after leaving {members(b)}")
b.tap("destination_people"); time.sleep(4); said(b, "w4-b-people")
a.tap("destination_people"); time.sleep(4); said(a, "w5-a-people"); add_by_code(a, code_of(b)["code"], "w5"); time.sleep(6); said(a, "w5-a-after-add"); a.say(f"A's rooms {members(a)}")
got = until("something to accept", lambda: b.has(ACCEPT), 60, soft=True); b.say(f"B is asked={bool(got)}"); b.tap("destination_chats"); time.sleep(4); said(b, "w6-b-chats"); b.tap("destination_people"); time.sleep(4); said(b, "w6-b-people")
n = accept_all(b, "w6-acc") if got else 0; two = until("two", lambda: [k for m, k in members(a) if m == 2 and k != grp] and [k for m, k in members(b) if m == 2 and k != grp], 60, soft=True); b.say(f"accept presses {n}; both in one new chat={bool(two)}; A {members(a)} B {members(b)}")
for d in (a, b): d.tap("destination_chats"); time.sleep(4); said(d, "w7-chats")
if not any(m == 2 and k != grp for m, k in members(a)):
    r = b.has(r"btn_community_chats_open_pair\..*") or []; a.say("no chat yet: A opens it from the contact"); a.tap("destination_people"); time.sleep(3); said(a, "w8-a-contact"); c = a.has(r"btn_(contacts_chat|contact_chat|receipt_act_(chat|message)).*"); a.say(f"buttons {[e.test_tag for e in c]}"); c and a.tap(c[0].test_tag); time.sleep(8); said(a, "w8-a-after-open"); accept_all(b, "w8-acc"); time.sleep(10)
now = [k for m, k in members(a) if k != grp and m == 2]; a.say(f"RESULT way back: new chat={bool(now)}; the old room reused={room in now}; A {members(a)}; B {members(b)}")
if now:
    try: a.say(f"talk through the screens: {talk(a, b, 'w9-talk')}")
    except SystemExit as e: a.say(f"CHAT DOES NOT OPEN: {e}")
b.tap("destination_people"); time.sleep(3); c = b.has(r"btn_contacts_chat_urn.*|btn_contacts_message.*|btn_contacts_open_chat.*|btn_contact_chat.*"); said(b, "w10-b-people")
if not c and b.has(r"btn_receipt_urn.*"): b.tap(b.has(r"btn_receipt_urn.*")[0].test_tag); time.sleep(2); said(b, "w10-b-contact"); c = b.has(r"btn_receipt_act_(chat|message|open).*")
b.say(f"B's own chat button: {[e.test_tag[:50] for e in c]}"); c and b.tap(c[0].test_tag); time.sleep(12); said(b, "w10-b-from-own-button"); a.say(f"RESULT B's button: A {members(a)}; B {members(b)}; still one chat={len([1 for m, k in members(b) if k != grp]) == 1}")
tell(b, a, grp, "group from b", 30); time.sleep(3); close_all(a); reopen(a); time.sleep(5); a.tap("destination_chats"); time.sleep(4); said(a, "w11-a-restarted"); close_all(a); close_all(b)
