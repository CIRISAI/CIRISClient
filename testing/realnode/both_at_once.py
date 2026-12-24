"""leg va vb base tp [over]: two people who have each other as contacts press "Start chat" in the same moment. One chat must come of it; a call that rings, is answered or declined under the other room's id is the same call. over: then the first starts over, adds the other again, and they talk."""
from calls import *
import threading, cycle
leg, va, vb, base, tp = sys.argv[1], sys.argv[2], sys.argv[3], int(sys.argv[4]), int(sys.argv[5]); s, a, b = pair(leg, va, vb, base, tp); media()
for d in (a, b): give(d)
time.sleep(4); ca, cb = code_of(a)["code"], code_of(b)["code"]
def both(f, *xs):
    ts = [threading.Thread(target=f, args=(x,)) for x in xs]; [t.start() for t in ts]; [t.join() for t in ts]
print("contacts", a.api("POST", "/v1/contacts", {"key_id": cb})[0], b.api("POST", "/v1/contacts", {"key_id": ca})[0])
CONTACT, SHEET, YES = r"btn_contacts_chat_(?!accept|decline).*", "sheet_community_chats_start", "btn_community_chats_start_confirm"
for d in (a, b):
    d.tap("destination_people"); f = until("the contact", lambda: d.has(CONTACT), 60); d.tap(f[0].test_tag); until("the sheet", lambda: d.has(SHEET) or d.has("input_chat_body"), 30, .3); d.still("once-0-sheet")
    d.say(f"before: rooms {members(d)}, sheet={bool(d.has(SHEET))}")
if not (a.has(YES) and b.has(YES)): raise SystemExit("a sheet closed before both could press")
seen = {}; stop = threading.Event()
def rooms(d):
    while not stop.is_set():
        for m, r in members(d): seen.setdefault(r, set()).add(f"{d.name}{m}")
        time.sleep(.15)
ts = [threading.Thread(target=rooms, args=(d,)) for d in (a, b)]; [t.start() for t in ts]
both(lambda d: d.d.click(YES), a, b); t0 = time.monotonic()
one = until("one chat on both", lambda: (lambda x, y: x and x == y and len(x) == 1 and x[0][0] == 2 and x)(members(a), members(b)), 120, .5, soft=True); w = time.monotonic() - t0
time.sleep(6); stop.set(); [t.join() for t in ts]; [d.still("once-1-after") for d in (a, b)]; [reads(d, "once-1") for d in (a, b)]
a.say(f"one chat on both after {w:.1f}s: {bool(one)}; A {[(m, r[-6:]) for m, r in members(a)]}, B {[(m, r[-6:]) for m, r in members(b)]}; every room seen { {r[-6:]: sorted(v) for r, v in seen.items()} }")
for d in (a, b): d.say(f"on screen: {d.d.screen()} {[e.text or e.test_tag for e in d.has('(txt_chat|state_chat|txt_contacts_look|txt_contacts_request).*')][:5]}; invitations left {len((d.api('GET', '/v1/self/invites')[1] or {}).get('invites', []))}")
if not one: raise SystemExit("NOT ONE CHAT")
chat = one[0][1]; old = next((r for r in seen if r != chat), None); talk(a, b, "once-2")
if not old: a.say("only one room was ever seen: no old id to ring under")
else:
    # Only the one whose room lost knows its id.
    x, y = (a, b) if any(n.startswith("a") for n in seen[old]) else (b, a)
    def state(d, r): st, x = d.api("GET", f"/v1/chat/{r}/call"); return st, json.dumps(x)[:160]
    st, r = x.api("POST", f"/v1/chat/{old}/call", {"video": False, "alert": "ring"}); x.say(f"rings under the old id: {st} {json.dumps(r)[:200]}")
    t = time.monotonic(); f = until("ring", lambda: y.has("btn_call_answer_.*"), 45, .3, soft=True); y.say(f"rings: {bool(f)} after {time.monotonic()-t:.1f}s"); y.still("once-3-rung")
    if f:
        y.tap(f[0].test_tag); time.sleep(8); y.still("once-3-answered"); x.say(f"answered in the app: in call={in_call(y)}; ringing left={bool(y.has('row_call_incoming_.*'))}; the caller, old {state(x, old)} chat {state(x, chat)}"); y.say(f"the other, chat {state(y, chat)}")
        if in_call(y): y.tap("btn_call_leave")
    x.api("DELETE", f"/v1/chat/{old}/call"); time.sleep(6); x.say(f"left: the caller {state(x, chat)}; the other {state(y, chat)}")
    ring(y, x, "once-4"); st, r = x.api("POST", f"/v1/chat/{old}/call/decline", {}); time.sleep(5); x.say(f"declined under the old id: {st}; still rings={bool(x.has('row_call_incoming_.*'))}"); y.still("once-4-declined"); print("the caller", call_state(y))
    if in_call(y): y.tap("btn_call_leave"); time.sleep(3)
if "over" in sys.argv:
    b.tap("destination_people"); cycle.act(a, "start", 1); until("the wizard", lambda: a.has("step_setup_you.you"), 90, soft=True); time.sleep(3); rc = a.setup(user="again"); a.user = "again"; a.login(); a.say(f"started over, setup rc={rc}"); time.sleep(4)
    add_by_code(a, cb, "over-1"); n = accept_all(b, "over-2"); time.sleep(6)
    f = until("the new chat", lambda: any(m == 2 for m, _ in members(a)), 90, 1, soft=True); a.say(f"after starting over: accepts {n}; A {[(m, r[-6:]) for m, r in members(a)]}, B {[(m, r[-6:]) for m, r in members(b)]}"); [d.still("over-3") for d in (a, b)]; [reads(d, "over-3") for d in (a, b)]
    if f:
        new = next(r for m, r in members(a) if m == 2); m = "hello from the one who started over"; a.api("POST", f"/v1/chat/{new}/messages", {"body": m}); g = until("read", lambda: m in json.dumps(b.api("GET", f"/v1/chat/{new}/messages")[1]), 60, 1, soft=True); b.say(f"reads it: {bool(g)}")
        b.api("POST", f"/v1/chat/{new}/messages", {"body": "hello back"}); g = until("read", lambda: "hello back" in json.dumps(a.api("GET", f"/v1/chat/{new}/messages")[1]), 60, 1, soft=True); a.say(f"reads the answer: {bool(g)}")
for d in (a, b): health(d, "end")
