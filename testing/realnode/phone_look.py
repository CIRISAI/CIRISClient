"""phone_look.py <leg> <ver> <base port> <test port> [width] [height]: the desktop app in a window as large as a phone, one picture after every press, for a person to
look at. A (the app) founds a group with B and C, blocks B from a message's menu, finds B under Blocked people and unblocks them there, flags a message and takes
it back; then a second device of A's is added in the app, and Chats says when calls ring. B and C are nodes alone. Everybody and everything has a made-up name.
A tag that isn't there is said and the round goes on. Never pressed: what the system draws itself."""
import os, sys
os.environ.update(WIN_W=(sys.argv[5:] or ["412"])[0], WIN_H=(sys.argv[6:] or ["900"])[0], WIN_MAIN="ai.ciris.desktop.MainKt")
from legs import *
leg, ver, base, tp = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4]); hub = [f"127.0.0.1:{base}"]; OK = (200, 201, 202); missing = []; n = 0
(R / "classes").mkdir(exist_ok=True); subprocess.run(["javac", "-d", str(R / "classes"), str(HERE / "java/Win.java")], check=True)
s = Dev(leg, "s", base, ver=ver); a, d = Dev(leg, "a", base + 4, tp, ver=ver, dial=hub), Dev(leg, "d", base + 8, tp + 1, ver=ver, dial=hub); b, c = (Dev(leg, x, base + 12 + 4 * i, ver=ver, dial=hub) for i, x in enumerate("bc"))
NAMES = {"b": "Sam Rivera", "c": "Noor Haddad"}
def look(x, name):
    global n; n += 1; time.sleep(1.2); x.still(f"look-{n:02d}-{name}"); return n
def press(x, tag, name, wait=20):
    """Presses [tag] (a pattern) and keeps a picture. True where it was there."""
    f = until(tag, lambda: x.has(tag), wait, .4, soft=True)
    if not f:
        try: x.d.scroll_to(tag); f = x.has(tag)
        except DriverError: f = None
    if not f: missing.append((name, tag)); x.say(f"NOT THERE: {tag} for {name}; on the page: {[e.test_tag for e in x.d.tree()][:60]}"); look(x, f"{name}-missing"); return False
    x.tap(f[0].test_tag); look(x, name); return True
def word(x, tag): e = next(iter(x.has(tag)), None); return e.text if e else None
def add(x, y): until(f"{x.name} adds {y.name}", lambda: x.api("POST", "/v1/contacts", {"key_id": code_of(y)["code"]}, timeout=60)[0] in OK, 60, 2)
def person(x): return x.c.get("person") or x.api("GET", "/v1/self/name")[1].get("of")
def join(y, room): until(f"{y.name} joins", lambda: [1 for i in (y.api("GET", "/v1/self/invites")[1] or {}).get("invites", []) if i.get("group_id") == room and y.api("POST", f"/v1/self/invites/{i['proposal_id']}/accept", {}, timeout=60)[0] in OK], 120, 1)
def seats(room, many):
    def ok():
        for x in (a, b, c):
            for p in (x.api("GET", f"/v1/chat/{room}/pending")[1] or {}).get("pending") or []:
                if p.get("may_voice"): x.api("POST", f"/v1/chat/{room}/pending/{p.get('row')}/voice", {})
        return (many, room) in members(a)
    until(f"{many} in it", ok, 180, 1)
def write(x, room, words): until("sent", lambda: x.api("POST", f"/v1/chat/{room}/messages", {"body": words}, timeout=60)[0] in OK, 90, 1)
try:
    s.node_up(); s.claim_cli()
    for x in (b, c): x.node_up(); x.claim_cli(); x.api("PUT", "/v1/self/name", {"display_name": NAMES[x.name]})
    # ── the first start ──
    settle(a); reopen(a); look(a, "first-start"); assert a.setup("new_id") == 0; a.login(); look(a, "chats-empty"); a.c["person"] = person(a); a.save()
    for x in (b, c): add(a, x); add(x, a)
    room = a.api("POST", "/v1/communities", {"name": "Garden"})[1]["community_id"]
    for i, x in enumerate((b, c)): until("invited", lambda: a.api("POST", f"/v1/communities/{room}/invites", {"key_id": x.c["person"]}, timeout=60)[0] in OK, 120, 3); join(x, room); seats(room, i + 2)
    write(b, room, "The tomatoes are ripe. Who comes on Saturday?"); write(c, room, "I do, with two baskets."); write(b, room, "And bring the long ladder."); write(b, room, "And gloves, if you have some.")
    # ── the group, its messages and their menus ──
    press(a, "destination_chats", "chats"); press(a, rf"btn_community_chats_open_room\..*", "group"); time.sleep(4); look(a, "group-with-messages")
    mine = lambda words: next((e.test_tag.removeprefix("chat_msg_") for e in a.d.tree() if e.test_tag.startswith("chat_msg_") and (e.text or "") == words), None)
    ladder = until("B's message", lambda: mine("And bring the long ladder."), 60, 1, soft=True); basket = mine("I do, with two baskets.")
    # ── block ──
    if ladder and press(a, re.escape(f"card_menu_{ladder}"), "message-menu") and press(a, re.escape(f"mi_chat_block_{ladder}"), "block-panel"):
        press(a, "btn_block_person_block", "blocked"); a.say(f"RESULT the panel says: {word(a, 'txt_block_person_outcome')}"); press(a, "btn_block_person_close", "group-hidden"); a.say(f"RESULT hidden lines in the group: {len(a.has('txt_chat_blocked[.].*'))}"); press(a, r"btn_chat_blocked_show\..*", "group-one-shown")
    # ── Blocked people ──
    press(a, "destination_me|btn_nav_back|btn_chat_back", "back"); press(a, "destination_me", "me"); press(a, "nav_me_privacy", "privacy"); a.say(f"RESULT Blocked people: {word(a, 'state_block_person_list')}; rows {[e.text for e in a.has('row_blocked_person[.].*')]}"); look(a, "blocked-people")
    if press(a, r"btn_blocked_person_unblock\..*", "unblock-panel"): press(a, "btn_block_person_unblock", "unblocked"); press(a, "btn_block_person_close", "blocked-people-empty"); a.say(f"RESULT after it: {word(a, 'state_block_person_list')}")
    # ── a flag ──
    press(a, "destination_chats", "chats-again"); press(a, r"btn_community_chats_open_room\..*", "group-again"); time.sleep(3)
    if basket and press(a, re.escape(f"card_menu_{basket}"), "message-menu-2") and press(a, re.escape(f"mi_chat_flag_infohazard_{basket}"), "flag-question"):
        press(a, "btn_moderation_flag_confirm", "flagged"); time.sleep(3); look(a, "flagged-held"); press(a, "btn_chat_more", "chat-menu"); press(a, "btn_chat_flagged", "flagged-list"); press(a, r"btn_flagged_items_clear\..*", "flag-taken-back"); press(a, "btn_flagged_items_close", "group-after-flag")
    # ── a second device of A's ──
    settle(d); reopen(d); code = a.api("POST", "/v1/self/add-device", {})[1]["code"]
    if press(d, "btn_setup_you_add_device", "device-add"):
        d.d.input("input_add_device_name", "Kitchen phone"); d.d.input("input_add_device_contact", code, verify=False); press(d, "btn_add_device_send", "device-asked")
        link = until("the request", lambda: next((str(x["link"]) for x in (a.api("GET", "/v1/self/add-device")[1] or {}).get("requests") or []), None), 120, 1); look(d, "device-number"); a.api("POST", f"/v1/self/add-device/{link}/confirm", {}, timeout=90)
        for tag in ("step_setup_you__next.you", "step_setup_secure__next.secure", "step_setup_private__next.private", "step_setup_review__next.review"): press(d, re.escape(tag), tag.rsplit(".", 1)[1], 90)
        until("the shell", lambda: d.has("destination_chats|btn_direct_connect_not_now"), 120, .5, soft=True)
        if d.has("btn_direct_connect_not_now"): d.d.click("btn_direct_connect_not_now")
        time.sleep(1); look(d, "device-chats"); d.say(f"RESULT the new device on Chats says: {word(d, 'txt_chats_calls_soon')}"); time.sleep(125); look(d, "device-chats-later"); d.say(f"RESULT two minutes later: {word(d, 'txt_chats_calls_soon')}")
    a.say(f"RESULT {n} pictures in {a.ev}; not there: {missing or 'nothing'}")
finally:
    for x in (a, d): x.app_down()
    for x in (a, d, b, c, s): x.node_down()
