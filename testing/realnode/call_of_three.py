"""leg ver base tp: A founds a group, B is in, C accepts and waits for B's approval. What A, B and C read; B lets C in by the app; then a call of three, C leaves the ROOM.
All three were set up in the app; their nodes run by themselves and at most two apps are open."""
from calls import *
from ciris_harness.server.mesh import WebSocket
import threading
leg, ver, base, tp = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4]); media(); hub = [f"127.0.0.1:{base}"]
s = Dev(leg, "s", base, ver=ver); s.node_up(); s.claim_cli(); a, b, c = (Dev(leg, x, base + 4 * (i + 1), tp + i, ver=ver, dial=hub) for i, x in enumerate("abc"))
for d in (a, b, c):
    settle(d); d.node_up(); reopen(d); assert d.setup() == 0; d.app_down(); time.sleep(1); d.login(); d.say(f"set up; its node goes on by itself: {bool(d.listen_pid())}")
def look(d, tag):
    d.still(tag); print(f"--- {d.name} {tag} ({d.d.screen()})\n" + "\n".join(l[:330] for l in d.text().splitlines() if not l.startswith(("destination_", "btn_stop", "opt_", "shell_", "scope_", "input_", "scan_", "btn_contact_code", "card_contacts_add", "txt_contacts_add"))), flush=True)
def tour(d, tag):
    d.tap("destination_chats"); time.sleep(4); look(d, tag + "-chats"); d.tap("destination_people"); time.sleep(4); look(d, tag + "-people")
ppl = {x.name: a.api("POST", "/v1/contacts", {"key_id": code_of(x)["code"]})[1].get("key_id") for x in (b, c)}; room = a.api("POST", "/v1/communities", {"name": "Three on a call"})[1]["community_id"]
def invite(x): st = until("invite", lambda: (lambda r: r if r[0] in (200, 201, 202) else None)(a.api("POST", f"/v1/communities/{room}/members", {"key_id": ppl[x.name]}, timeout=60)), 90, 3); a.say(f"invites {x.name}: {st[0]}")
def count(d): return next((m for m, k in members(d) if k == room), None)
invite(b); until("B accepts", lambda: [b.api("POST", f"/v1/self/invites/{i['proposal_id']}/accept", {}) for i in (b.api("GET", "/v1/self/invites")[1] or {}).get("invites", []) if i.get("group_id") == room], 90, 1); until("two", lambda: count(a) == 2 and count(b) == 2, 90)
# C accepts in the app, with B's app open beside it on Chats
reopen(b); reopen(c); invite(c); tour(c, "w0-c-invited"); f = until("C's accept", lambda: c.has(r"btn_invitation_accept_.*") or (c.tap("destination_chats"), time.sleep(3), c.has(r"btn_invitation_accept_.*"))[-1], 60, 2, soft=True)
if f: c.tap(f[0].test_tag); time.sleep(1.5); look(c, "w1-c-confirm"); k = c.has(r"btn_invitation_answer_accept_confirm"); (c.tap(k[0].test_tag) if k else None); time.sleep(1); c.still("w1-c-just-accepted"); print("notice:", [e.text for e in c.has("invitation_notice.*")])
else: c.say("NO Accept for the group in C's app; accepting over the route"); [c.api("POST", f"/v1/self/invites/{i['proposal_id']}/accept", {}) for i in c.api("GET", "/v1/self/invites")[1]["invites"] if i.get("group_id") == room]
time.sleep(12); b.say("B's node: " + json.dumps(b.api("GET", f"/v1/chat/{room}/pending")[1])[:260]); tour(c, "w2-c-waiting"); tour(b, "w2-b-waiting"); c.say(f"C's node lists the room: {count(c)}; invites {len(c.api('GET', '/v1/self/invites')[1].get('invites', []))}")
g = [e.test_tag for e in b.has(r"(row_contacts_group|btn_contacts_open_group)\..*")]; g and b.tap(g[0]); time.sleep(5); look(b, "w3-b-group");
c.app_down(); reopen(a); tour(a, "w4-a-waiting"); g = [e.test_tag for e in a.has(r"(row_contacts_group|btn_contacts_open_group)\..*")]; g and a.tap(g[0]); time.sleep(5); look(a, "w4-a-group"); a.app_down(); reopen(c); c.tap("destination_chats")
v = [e for e in b.has(r"btn_.*") if re.search(r"(?i)approve|voice|seat|pending", e.test_tag)]; b.say(f"B is offered on the group's page: {[(e.test_tag[:60], e.text) for e in v]}")
t = None
if v:
    b.tap(v[0].test_tag); time.sleep(1.5); look(b, "w5-b-confirm"); k = b.has(r"btn_.*_confirm|sheet_.*__confirm"); t = time.monotonic(); (b.tap(k[0].test_tag) if k else None)
else: t = time.monotonic(); [b.api("POST", f"/v1/chat/{room}/pending/{p['row']}/voice") for p in b.api("GET", f"/v1/chat/{room}/pending")[1]["pending"]]; b.say("no approval found in the app; approved over the route")
n = until("C's node", lambda: count(c) == 3, 90, .3, soft=True); tn = time.monotonic() - t; q = until("C's screen", lambda: any("Three on a call" in (e.text or "") for e in c.d.tree()), 90, .3, soft=True); c.say(f"after B's approval: C's node lists the room {f'after {tn:.1f}s' if n else 'NEVER'}, C's Chats after {time.monotonic()-t:.1f}s ({bool(q)})"); look(c, "w6-c-in"); until("three everywhere", lambda: count(a) == count(b) == count(c) == 3, 60, 1); b.still("w6-b-group")
c.app_down(); reopen(a)
def openroom(d): d.tap("destination_chats"); t_ = f"btn_community_chats_open_room.{room}"; until(t_, lambda: d.has(re.escape(t_)), 60); d.tap(t_); until("chat", lambda: d.has("btn_chat_call"), 60)
for d in (a, b): give(d); openroom(d)
a.tap("btn_chat_call"); time.sleep(1); f = [x for x in ("btn_call_video", "btn_call_voice") if a.has(x)]; (a.tap(f[0]) if f else None); w = until("B is told", lambda: b.has("btn_call_answer_.*|btn_call_live_join|btn_call_notice_join.*"), 45, .4, soft=True); b.say(f"B is told of the call: {[e.test_tag[:30] for e in w or []]}"); b.tap(w[0].test_tag); settled([a, b], "c3-two-on")
st, j = c.api("POST", f"/v1/chat/{room}/call", {"video": False}); c.say(f"C joins: {st} {json.dumps(j)[:160]}"); ws = WebSocket(c.url, j["frames_socket"], c.token); got = [0]; stop = [False]
def pump():
    while not stop[0]:
        try: r = ws.recv(1.0)
        except Exception as e: got.append(repr(e)[:100]); return
        got[0] += bool(r and r[0] == 2)
threading.Thread(target=pump, daemon=True).start(); time.sleep(12); c.say(f"C has received {got[0]} media frames")
tiles = lambda d: {k[-8:]: int(re.search(r"frames=(\d+)", v or "frames=0").group(1)) for k, v in call_state(d).items() if "row_call_tile" in k}
def rate(tag, secs=5):
    x = {d.name: tiles(d) for d in (a, b)}; t = time.monotonic(); time.sleep(secs); y = {d.name: tiles(d) for d in (a, b)}; q = {n: {k: round((v - x[n].get(k, 0)) / (time.monotonic() - t), 1) for k, v in y[n].items()} for n in y}; a.say(f"{tag}: frames a second heard {q}"); return q
r0 = rate("three on the call"); a.still("c3-three"); st, r = c.api("POST", f"/v1/communities/{room}/leave", {}); c.say(f"C leaves the ROOM: {st} {json.dumps(r)[:160]}"); q = [rate(f"+{(i+1)*6}s after C left", 5) for i in range(8)]
stop[0] = True; a.still("c3-after-a"); b.still("c3-after-b"); a.say(f"RESULT sound goes on both ways={all(any(v > 20 for v in m[n].values()) for m in q for n in ('a', 'b'))} (before: {r0}); still in the call {in_call(a)} {in_call(b)}; C received {got[:3]}")
