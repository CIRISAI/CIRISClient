"""mixed_ring.py <leg> <caller's ver> <callee's ver> <base port> [relay's ver] [late]: C calls B, who has two devices, across two versions. Nodes alone; what rings is
read from `GET /v1/calls/ringing` twice a second, and every change is written down. 90 s go by after the second device was added. Three calls: both on; the first
off and back; the first off and back, and then a no on the second while the first rings: the first has to go quiet and stay quiet until C's call has ended.
With `late` two other calls: the no comes 5 s after the first began to ring; and the no comes while the first is still off, which then comes back."""
from legs import *
leg, vc, vb, base = sys.argv[1], sys.argv[2], sys.argv[3], int(sys.argv[4]); vs = sys.argv[5] if len(sys.argv) > 5 else vc; late = "late" in sys.argv[6:]; hub = [f"127.0.0.1:{base}"]; OK = (200, 201, 202)
s = Dev(leg, "s", base, ver=vs); c = Dev(leg, "c", base + 4, ver=vc, dial=hub); b1, b2 = (Dev(leg, x, base + 4 * (i + 2), ver=vb, dial=hub) for i, x in enumerate(("b1", "b2"))); everybody = (c, b1, b2)
def rings(x): return bool((x.api("GET", "/v1/calls/ringing", timeout=5)[1] or {}).get("ringing"))
def two(x): return next((r for n, r in members(x) if n == 2), None)
def utc(): return time.strftime("%H:%M:%S", time.gmtime())
try:
    for x in (s, c, b1): x.user = f"mr{x.name}"; x.node_up(); x.claim_cli()
    until("C adds B", lambda: c.api("POST", "/v1/contacts", {"key_id": code_of(b1)["code"]}, timeout=60)[0] in OK, 60, 2); until("B adds C", lambda: b1.api("POST", "/v1/contacts", {"key_id": code_of(c)["code"]}, timeout=60)[0] in OK, 60, 2)
    until("C asks for a chat", lambda: c.api("POST", "/v1/chat", {"key_id": b1.c["person"]}, timeout=90)[0] in OK, 120, 3)
    until("B accepts", lambda: [1 for i in (b1.api("GET", "/v1/self/invites")[1] or {}).get("invites", []) if b1.api("POST", f"/v1/self/invites/{i['proposal_id']}/accept", {}, timeout=60)[0] in OK] or two(b1), 120, 1); room = until("the chat on both", lambda: two(c) and two(b1), 180, 2)
    b2.node_up(); code = b1.api("POST", "/v1/self/add-device", {})[1]["code"]; pickup = until("the new device can ask", lambda: (b2.api("POST", "/v1/setup/add-device", {"code": code, "label": "Second", "device_class": "laptop"}, timeout=60)[1] or {}).get("session_pickup"), 60, 1)
    link = until("the request on the first device", lambda: next((str(d["link"]) for d in (b1.api("GET", "/v1/self/add-device")[1] or {}).get("requests") or []), None), 120, 1); b1.api("POST", f"/v1/self/add-device/{link}/confirm", {}, timeout=90)
    until("its session waits", lambda: (b2.api("GET", "/v1/setup/add-device")[1] or {}).get("session") == "waiting", 180, 1); b2.token = b2.api("POST", "/v1/setup/add-device/session", {"pickup": pickup})[1].get("access_token")
    until("the chat on the second device", lambda: two(b2) == room, 300, 2); b2.say("has the chat; 90 s until the first call"); time.sleep(90)
    def play(what, off=0, no=None):
        """[no]: seconds after both ring at which the second says no; negative: so many seconds after the call, with the first still off."""
        until("nothing rings", lambda: not rings(b1) and not rings(b2), 120, 1); time.sleep(5)
        if off: b1.node_down(); time.sleep(2)
        st = c.api("POST", f"/v1/chat/{room}/call", {"video": False, "alert": "ring"}, timeout=60)[0]; t = time.monotonic(); c.say(f"{what}: {vc} calls {vb}: {st}, at {utc()} UTC"); last, log, back, said, both = {"b1": False, "b2": False}, [], None, None, None; now = lambda: round(time.monotonic() - t, 1)
        while now() < 95:
            for x in (b1, b2):
                if off and x is b1 and back is None:
                    if now() >= off: b1.node_up(); back = now(); (b1.api("GET", "/v1/calls/ringing")[0] == 401) and b1.login_cli()
                    continue
                try: r = rings(x)
                except Exception: continue
                if r != last[x.name]: last[x.name] = r; log.append((now(), x.name, "rings" if r else "quiet"))
            if last["b1"] and last["b2"] and both is None: both = now()
            if no is not None and said is None and ((no >= 0 and both is not None and now() >= both + no) or (no < 0 and now() >= -no and last["b2"])):
                r = b2.api("POST", f"/v1/chat/{room}/call/decline", {}); said = now(); log.append((said, "b2", f"SAYS NO ({r[0]})")); b2.say(f"says no at {utc()} UTC: {json.dumps(r[1])[:200]}")
            if no is None and last["b1"] and last["b2"] and now() > 20: break
            time.sleep(.5)
        after = [e for e in log if said and e[0] > said]; again = [e for e in after if e[2] == "rings"]
        c.say(f"RESULT {what} (caller {vc}, callee {vb}; seconds from the call): {log}" + (f"; b1 was back after {back}" if off else "") + (f"; AFTER THE NO: {'IT RANG AGAIN ' + str(again) if again else 'nothing rang again'}, watched until {now()}" if no is not None else ""))
        c.keep(f"call-{what.replace(' ', '-')}", c.api("GET", f"/v1/chat/{room}/call")); c.api("DELETE", f"/v1/chat/{room}/call"); time.sleep(5)
    if late: play("first off and back, a no on the second 5 s after both ring", off=7, no=5); play("a no on the second while the first is off, then the first comes back", off=12, no=-5)
    else: play("both on"); play("first off and back", off=7); play("first off and back, then a no on the second", off=7, no=0)
finally:
    for x in (*everybody, s): x.node_down()
