"""leg ver base tp: owner A (with a chat to C, a node without an app) adds a second desktop D by the app's own screens."""
from legs import *
from pair_up import pair
import base64
leg, ver, base, tp = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4]); dl = [f"127.0.0.1:{base}"]
s = Dev(leg, "s", base, ver=ver); s.node_up(); s.claim_cli(); a = Dev(leg, "a", base + 4, tp, ver=ver, dial=dl); settle(a); w = reopen(a); assert a.setup() == 0; a.login()
c = Dev(leg, "c", base + 12, ver=ver, dial=dl); c.node_up(); c.claim_cli(); time.sleep(5); st, r = c.api("POST", "/v1/contacts", {"key_id": code_of(a)["code"]}); c.api("POST", "/v1/chat", {"key_id": r.get("key_id")}, timeout=90); accept_all(a); room = until("chat", lambda: next((x for m, x in members(a) if m == 2), None), 90)
for i in range(3): c.api("POST", f"/v1/chat/{room}/messages", {"body": f"before the device {i}"})
d = Dev(leg, "d", base + 8, tp + 1, ver=ver, dial=dl); settle(d); reopen(d)
def tapc(x, pat, wait=60): f = until(f"{x.name} {pat}", lambda: x.has(pat), wait, .4); x.tap(f[0].test_tag); return f[0].test_tag
a.tap("destination_me"); a.tap("nav_me_devices"); time.sleep(4); a.still("dev-0-owner"); a.tap("btn_approve_device_open"); code = until("the device code", lambda: next((e.text for e in a.d.tree() if (e.text or "").startswith("CIRIS-V")), None), 60, .5); a.still("dev-1-code")
d.tap("btn_setup_you_add_device"); time.sleep(2); d.d.input("input_add_device_name", "Second desktop"); d.d.input("input_add_device_contact", code, verify=False); t0 = time.monotonic(); d.tap("btn_add_device_send")
q = until("a request on the owner's screen", lambda: a.has(r"btn_approve_device_(?!open|deny|close|copy|send|show)[^_].*"), 120, .4, soft=True); a.say(f"request on the owner's screen after {time.monotonic()-t0:.1f}s: {bool(q)}"); time.sleep(2); a.still("dev-2-owner"); d.still("dev-2-new"); m = {x.name: [e.text for e in x.d.tree() if re.search("match|approve_device_code", e.test_tag) and e.text] for x in (a, d)}; a.say(f"number and words {m} ")
if not q: print(a.text()[:2500]); print(d.text()[:2500]); raise SystemExit(1)
a.tap(q[0].test_tag); time.sleep(1.5); a.still("dev-3-confirm"); tapc(a, r"btn_confirm_device_request_confirm", 15)
for tag in ("step_setup_you__next.you", "step_setup_secure__next.secure", "step_setup_private__next.private", "step_setup_review__next.review"): until(tag, lambda: d.has(re.escape(tag)), 90, .4); time.sleep(1.5); d.tap(tag)
e = until("the shell on the new device", lambda: d.has("destination_chats|btn_direct_connect_not_now") or d.d.screen() == "Login", 120, .5, soft=True); d.still("dev-4-landed"); d.say(f"new device ends on {d.d.screen()} after {time.monotonic()-t0:.0f}s; router question {bool(d.has('btn_direct_connect_not_now'))}")
if d.has("btn_direct_connect_not_now"): d.d.click("btn_direct_connect_not_now"); time.sleep(2)
a.still("dev-4-owner"); print("\n".join(l[:240] for l in a.text().splitlines() if "device" in l)); print(d.text()[:1500])
if d.d.screen() == "Login": d.say("new device asks to sign in"); print(d.text()); raise SystemExit(0)
d.tap("destination_chats"); g = until("the chat on the new device", lambda: d.has(r"btn_community_chats_open_(pair|room)\..*"), 180, 1, soft=True); d.say(f"the old chat on the new device: {bool(g)} after {time.monotonic()-t0:.0f}s"); d.still("dev-5-chats")
c.api("POST", f"/v1/chat/{room}/messages", {"body": "after the device joined"})
if g:
    d.tap(g[0].test_tag); u = until("new message", lambda: any("after the device joined" in (e.text or "") for e in d.d.tree()), 120, 1, soft=True); time.sleep(3); d.still("dev-6-chat"); t = d.text(); d.say(f"new message on the new device: {bool(u)}; older ones shown {sum(f'before the device {i}' in t for i in range(3))}/3")
    if d.has("input_chat_body"): d.d.input("input_chat_body", "from the second desktop"); d.tap("btn_chat_send"); v = until("at C", lambda: "from the second desktop" in json.dumps(c.api("GET", f"/v1/chat/{room}/messages")[1]), 60, 1, soft=True); c.say(f"C reads what the new device wrote: {bool(v)}"); y = until("at A", lambda: "from the second desktop" in json.dumps(a.api("GET", f"/v1/chat/{room}/messages")[1]), 60, 1, soft=True); a.say(f"the first device reads it too: {bool(y)}")
a.tap("destination_people"); a.tap("destination_me"); a.tap("nav_me_devices"); time.sleep(5); a.still("dev-7-list"); print("\n".join(l[:200] for l in a.text().splitlines() if "device" in l or "row" in l)); a.keep("dev-7-owned", a.api("GET", "/v1/setup/owned-nodes")); health(a, "end"); health(d, "end")
