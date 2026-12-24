"""leg ver[,ver of the new device] base tp [dead] [hold [sheet]]: a person's second desktop taps their contact in its first moments, before its chats have come. Nobody may be asked twice, and the old chat must open by itself. dead: an older invitation of theirs that nobody can use any more is among the rows. hold: the first device stops answering as soon as the contact is there, and comes back a minute after the tap. sheet: it stays away until a tap opens the start sheet; the chat must then open in the sheet's place."""
from legs import *
leg, (ver, verd), base, tp = sys.argv[1], (sys.argv[2].split(",") * 2)[:2], int(sys.argv[3]), int(sys.argv[4]); dl = [f"127.0.0.1:{base}"]; DEAD, HOLD = "dead" in sys.argv, "hold" in sys.argv
s = Dev(leg, "s", base, ver=ver); s.node_up(); s.claim_cli(); a = Dev(leg, "a", base + 4, tp, ver=ver, dial=dl); settle(a); reopen(a); assert a.setup() == 0; a.login()
c = Dev(leg, "c", base + 12, ver=ver, dial=dl); c.node_up(); c.claim_cli(); time.sleep(5); st, r = c.api("POST", "/v1/contacts", {"key_id": code_of(a)["code"]})
if DEAD:
    # Both found a chat with the other in the same moment: one room becomes the chat, the other's invitation is left over.
    import threading
    st, q = a.api("POST", "/v1/contacts", {"key_id": code_of(c)["code"]}); res = {}
    ts = [threading.Thread(target=lambda x=x, k=k: res.update({x.name: x.api("POST", "/v1/chat", {"key_id": k}, timeout=90)})) for x, k in ((a, q.get("key_id")), (c, r.get("key_id")))]
    [x.start() for x in ts]; [x.join() for x in ts]; a.say(f"both asked at once: {({k: (v[0], str(v[1].get('community_id'))[-6:]) for k, v in res.items()})}"); time.sleep(8)
else: c.api("POST", "/v1/chat", {"key_id": r.get("key_id")}, timeout=90)
accept_all(a); room = until("chat", lambda: next((x for m, x in members(a) if m == 2), None), 90)
for i in range(3): c.api("POST", f"/v1/chat/{room}/messages", {"body": f"before the device {i}"})
before = {x.name: reads(x, "early-before") for x in (a, c)}
d = Dev(leg, "d", base + 8, tp + 1, ver=verd, dial=dl); settle(d); reopen(d)
def tapc(x, pat, wait=60): f = until(f"{x.name} {pat}", lambda: x.has(pat), wait, .4); x.tap(f[0].test_tag); return f[0].test_tag
a.tap("destination_me"); a.tap("nav_me_devices"); time.sleep(4); a.tap("btn_approve_device_open"); code = until("the device code", lambda: next((e.text for e in a.d.tree() if (e.text or "").startswith("CIRIS-V")), None), 60, .5)
d.tap("btn_setup_you_add_device"); time.sleep(2); d.d.input("input_add_device_name", "Second desktop"); d.d.input("input_add_device_contact", code, verify=False); d.tap("btn_add_device_send")
ASK = r"btn_approve_device_(?!open|deny|close|copy|send|show)[^_].*"
if not until("the request on the first device", lambda: a.has(ASK), 40, .4, soft=True):
    # Seen once in four rounds on the tagged 0.7.8: the code's dial opened a link, the request was handed over and never left. A person waits for the app's word and sends again.
    d.say("the request has not reached the first device after 40s"); again = until("the new device's word on it", lambda: d.has(r"btn_add_device_send|btn_add_device_new_request"), 150, .5, soft=True)
    d.still("early-request-lost"); d.say(f"the new device says: {[(e.test_tag, e.text) for e in d.has('(text|txt)_add_(this_)?device_(status|failure|refusal).*')]}"); d.tap(again[0].test_tag)
tapc(a, ASK, 120); time.sleep(1.5); tapc(a, r"btn_confirm_device_request_confirm", 15)
def freeze(on):
    """The first device, app and node: the app would start a node that stands still again."""
    for q in ((a._pid("app"), a.listen_pid()) if on else (a.listen_pid(), a._pid("app"))): q and os.kill(q, signal.SIGSTOP if on else signal.SIGCONT)
if HOLD:
    # Between "this device is the person's" and the rows of their chats there is about half a second.
    until("the new device to be the person's", lambda: "this node is now the person's" in (d.dir / "app.log").read_text(errors="replace"), 90, .01); freeze(True); d.say("the first device is frozen")
for tag in ("step_setup_you__next.you", "step_setup_secure__next.secure", "step_setup_private__next.private", "step_setup_review__next.review"): until(tag, lambda: d.has(re.escape(tag)), 90, .2); time.sleep(1.5); d.tap(tag)
SHELL = "destination_chats|btn_direct_connect_not_now"
if not until("the shell on the new device", lambda: d.has(SHELL), 15, .2, soft=True) and d.has(r"row_setup_apply__act\..*"):
    failed = [e.test_tag for e in d.has(r"row_setup_apply__act\..*")]; d.still("early-setup-item"); d.say(f"a setup item failed: {failed}; pressing Try again, then Open")
    d.tap(failed[0]); time.sleep(6); d.say(f"after Try again still failed: {[e.test_tag for e in d.has('row_setup_apply__act.*')] or 'no'}")
    if not d.has(SHELL): d.tap("step_setup_review__next.review")
if not until("the shell on the new device", lambda: d.has(SHELL), 100, .2, soft=True): d.still("early-no-shell"); print(d.d.screen(), d.text()[:3000]); raise SystemExit(1)
t0 = time.monotonic()
def past_router():
    """Not now, and only that; the question may still be opening, or open late over the shell."""
    try:
        if d.has("btn_direct_connect_not_now"): d.d.click("btn_direct_connect_not_now"); time.sleep(.4); return False
        d.d.click("destination_people"); return True
    except DriverError: return False
until("People on the new device", past_router, 60, .2)
if HOLD and not until("the contact", lambda: d.has(r"btn_contacts_chat_(?!accept|decline).*"), 12, .3, soft=True):
    d.still("early-people-held"); d.say(f"People while the first device is away: {[(e.test_tag, e.text) for e in d.has('(txt|state)_contacts.*')]}"); d.tap("destination_chats"); time.sleep(3); d.still("early-chats-held"); d.say(f"Chats: {[(e.test_tag, e.text) for e in d.has('(txt|state)_community_chats.*')]}"); d.tap("destination_people")
def contact_there(): return d.has(r"btn_contacts_chat_(?!accept|decline).*")
def contact():
    f = d.has(r"btn_contacts_chat_(?!accept|decline).*")
    if not f and HOLD: freeze(False); time.sleep(.3); freeze(True)
    return f
f = until("the contact", contact, 180, .2, soft=True); d.still("early-people")
d.say(f"the contact is on People after {time.monotonic()-t0:.1f}s: {[e.test_tag[:48] for e in f or []]}; catching up said: {[e.text for e in d.has('txt_contacts_catching_up')]}")
if not f: (HOLD and freeze(False)); print(d.text()[:3000]); raise SystemExit(1)
d.tap(f[0].test_tag); d.say(f"tapped after {time.monotonic()-t0:.1f}s")
PATS = r"(chat_|btn_chat|txt_chat|state_chat|sheet_|input_chat|btn_.*confirm).*"
if HOLD: watch([d], 60, "early-held", every=.5, pats=PATS); d.still("early-held-end")
if "sheet" in sys.argv:
    SHEET = "sheet_community_chats_start"; end = time.monotonic() + 200
    # The chat may have come before the sheet had a reason to open: then its page stands where the contact was.
    while not d.has(SHEET) and (there := contact_there()) and time.monotonic() < end: d.tap(there[0].test_tag); until("the sheet", lambda: d.has(SHEET), 12, .5, soft=True)
    d.say(f"the start sheet: {[e.text for e in d.has('(sheet|txt)_community_chats_start.*')]}"); d.still("early-sheet")
    if not d.has(SHEET) and not d.has("chat_msg_.*"): freeze(False); raise SystemExit("neither the sheet nor the chat")
if HOLD: freeze(False); d.say("the first device answers again")
LINE = r"txt_contacts_look\..*"
back = time.monotonic(); watch([d], 300, "early", stop=lambda: d.has("chat_msg_.*") or not (d.has(LINE) or d.has("sheet_community_chats_start")), every=.5, pats=PATS[:-3] + "|txt_contacts_look.*).*"); d.say(f"the line on the row: {[e.text for e in d.has(LINE)] or 'gone'} {time.monotonic()-back:.0f}s after the first device was back")
if not d.has("chat_msg_.*"):
    # The chat may open a moment after its line is gone: then there is no contact to tap any more.
    time.sleep(8); d.still("early-line-gone"); again = until("the chat, or the contact again", lambda: d.has("chat_msg_.*") or contact(), 30)
    if again[0].test_tag.startswith("btn_"): d.tap(again[0].test_tag); d.say("nothing opened by itself; tapped a second time")
old = until("the old messages", lambda: sum(f"before the device {i}" in d.text() for i in range(3)) == 3, 60, 1, soft=True); d.say(f"the old chat is open with its messages: {bool(old)} after {time.monotonic()-t0:.0f}s"); d.still("early-end")
time.sleep(5); after = {x.name: reads(x, "early-after") for x in (a, c)}
for x in (a, c): x.say(f"chats {members(x)}; invitations {len((after[x.name]['/v1/self/invites'][1] or {}).get('invites', []))}")
if d.has("input_chat_body"):
    d.d.input("input_chat_body", "from the second desktop"); d.tap("btn_chat_send"); time.sleep(2); sent = re.findall(r"\[sendChatMessage\] POST \S+/v1/chat/(\S+)/messages", (d.dir / "app.log").read_text(errors="replace")); d.say(f"sent into {[x[-6:] for x in sent]}; the chat at A {[x[-6:] for _, x in members(a)]}, at C {[x[-6:] for _, x in members(c)]}")
    for x in (c, a): v = until("read", lambda: "from the second desktop" in json.dumps(x.api("GET", f"/v1/chat/{room}/messages")[1]), 60, 1, soft=True); x.say(f"reads what the new device wrote: {bool(v)}")
print("\n".join(l[:230] for l in (d.dir / "app.log").read_text(errors="replace").splitlines() if re.search(r"\[ContactRequest\]|POST .*/v1/chat\b|a look found", l))[-4000:]); health(d, "end")
