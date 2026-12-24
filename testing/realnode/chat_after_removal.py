"""ver base tp jar : the chat after a removal. Round 1: A removes B through the app with the chat closed. Round 2: A has the chat OPEN while the contact ends (A's node is told over its route, as by A's other device)."""
from calls import *
ver, base, tp = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]); Dev.jar = sys.argv[4]; s, a, b = pair("rem3", ver, ver, base, tp); media(); add_by_code(a, code_of(b)["code"]); accept_all(b); until("two", lambda: any(m == 2 for m, _ in members(a)), 90); talk(a, b, "r0"); room = members(a)[0][1]
size = lambda d: (d.dir / "app.log").stat().st_size
def since(d, n): f = (d.dir / "app.log").open("rb"); f.seek(n); return re.sub(r"\x1b\[[0-9;]*m", "", f.read().decode(errors="replace")).splitlines()
def asks(d, n): return [l[:210] for l in since(d, n) if re.search(r'POST http\S+/v1/chat$|POST http\S+/v1/chat |method=POST path="/v1/chat"|method=POST path="/v1/contacts"|connect request \w+ to|contact rows \w+ to|\[createContact|connect_request', l)]
def chats(d, tag): d.tap("destination_chats"); time.sleep(4); d.still(tag); r = [(e.test_tag[:36], e.text) for e in d.has(r"btn_community_chats_open_(pair|room)\..*|txt_community_chats_not_a_contact.*")]; d.say(f"{tag}: Chats {r}; rooms {[(m, k[-6:]) for m, k in members(d)]}; contacts {d.api('GET', '/v1/contacts')[1].get('total')}"); return r
def both(tag):
    try: r = talk(a, b, tag)
    except SystemExit as e: a.still(tag + "-stuck"); a.say(f"{tag}: CHAT DOES NOT OPEN: {e}"); return False
    return all(r.values())
def key(): return a.api("GET", "/v1/contacts")[1]["contacts"][0]["key_id"]
def add_again(tag):
    add_by_code(a, code_of(b)["code"], tag); time.sleep(15); a.say(f"added again: contacts {a.api('GET', '/v1/contacts')[1].get('total')}"); x, y = chats(a, tag + "-a"), chats(b, tag + "-b"); a.say(f"RESULT {tag}: one chat at A={len(members(a)) == 1}, at B={len(members(b)) == 1}, the same as before={members(a)[0][1] == room}"); both(tag + "-talk")
# round 1
n = {d.name: size(d) for d in (a, b)}; k = key(); a.tap("destination_people"); time.sleep(3); a.tap(f"btn_receipt_{k}"); time.sleep(1.5); a.tap(f"btn_receipt_act_remove_{k}"); time.sleep(1.5); a.still("r1-removing"); a.has("btn_contacts_remove_confirm") and a.tap("btn_contacts_remove_confirm"); time.sleep(8); chats(a, "r1-chats-a"); a.say(f"RESULT round 1, chat closed: opens and both write={both('r1-talk')}"); a.still("r1-chat-a"); print(a.text()[:1400])
for d in (a, b): give(d); (open_pair(d) if not d.has("btn_chat_call") else None)
if a.has("btn_chat_call"):
    ring(a, b, "r1-call"); f = b.has("btn_call_answer_.*"); f and b.tap(f[0].test_tag); settled([a, b], "r1-call-on")
    for d in (a, b): in_call(d) and (d.tap("btn_call_leave"), time.sleep(3))
time.sleep(60); a.say(f"after 60 s more, asks from A: {asks(a, n['a']) or 'none'}; from B: {asks(b, n['b']) or 'none'}; requests at B {b.api('GET', '/v1/contacts/requests')[1].get('total')}"); add_again("r1-again")
# round 2
open_pair(a); open_pair(b); n = {d.name: size(d) for d in (a, b)}; k = key(); st, r = a.api("DELETE", f"/v1/contacts/{k}"); a.say(f"the contact ends while A has the chat open: {st} {json.dumps(r)[:200]}"); time.sleep(20); a.still("r2-open-a"); print("\n".join(l[:260] for l in a.text().splitlines() if re.search("chat_|roster|input", l) and "chat_msg" not in l))
w = "written after the end"; ok = bool(a.has("input_chat_body")); g = None
if ok: a.d.input("input_chat_body", w); a.tap("btn_chat_send"); g = until("at B", lambda: any(w in (e.text or "") for e in b.d.tree()), 40, .5, soft=True)
a.say(f"RESULT round 2, chat open: input still there={ok}, what A writes reaches B={bool(g)}"); w2 = "and back"; b.d.input("input_chat_body", w2); b.tap("btn_chat_send"); g = until("at A", lambda: any(w2 in (e.text or "") for e in a.d.tree()), 40, .5, soft=True); a.say(f"and B's reaches A={bool(g)}"); time.sleep(60); a.say(f"asks from A: {asks(a, n['a']) or 'none'}; from B: {asks(b, n['b']) or 'none'}"); add_again("r2-again")
a.say(f"crashes: {['UNCAUGHT' in (d.dir / 'app.log').read_text(errors='replace') for d in (a, b)]}")
