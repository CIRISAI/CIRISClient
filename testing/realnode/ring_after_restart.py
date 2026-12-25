"""ring_after_restart.py <leg> <ver> <base port> [seconds the device is off] [settle=<seconds after the second device has the chat>] [nocall]: a person with two devices; the first is stopped, somebody calls, and it is
started again after some seconds. It must ring while the call still rings. Nodes alone: what rings is read from `GET /v1/calls/ringing`. It is played three
times: both on, the first off and back, the second off and back."""
from legs import *
leg, ver, base = sys.argv[1], sys.argv[2], int(sys.argv[3]); off = int(sys.argv[4]) if len(sys.argv) > 4 else 6; settle = next((int(x[7:]) for x in sys.argv if x.startswith("settle=")), 15); hub = [f"127.0.0.1:{base}"]; OK = (200, 201, 202)
s = Dev(leg, "s", base, ver=ver); c, b1, b2 = (Dev(leg, x, base + 4 * (i + 1), ver=ver, dial=hub) for i, x in enumerate(("c", "b1", "b2"))); everybody = (c, b1, b2)
def rings(x): return (x.api("GET", "/v1/calls/ringing", timeout=5)[1] or {}).get("ringing") or []
def two(x): return next((r for n, r in members(x) if n == 2), None)
try:
    for x in (s, c, b1): x.user = f"rr{x.name}"; x.node_up(); x.claim_cli()
    until("C adds B", lambda: c.api("POST", "/v1/contacts", {"key_id": code_of(b1)["code"]}, timeout=60)[0] in OK, 60, 2); until("B adds C", lambda: b1.api("POST", "/v1/contacts", {"key_id": code_of(c)["code"]}, timeout=60)[0] in OK, 60, 2)
    until("C asks for a chat", lambda: c.api("POST", "/v1/chat", {"key_id": b1.c["person"]}, timeout=90)[0] in OK, 120, 3)
    until("B accepts", lambda: [1 for i in (b1.api("GET", "/v1/self/invites")[1] or {}).get("invites", []) if b1.api("POST", f"/v1/self/invites/{i['proposal_id']}/accept", {}, timeout=60)[0] in OK] or two(b1), 120, 1); room = until("the chat on both", lambda: two(c) and two(b1), 180, 2)
    # ── the second device ──
    b2.node_up(); st, r = b1.api("POST", "/v1/self/add-device", {}); code = b1.keep("raw-add-device", r).get("code"); pickup = until("the new device can ask", lambda: (b2.api("POST", "/v1/setup/add-device", {"code": code, "label": "Second", "device_class": "laptop"}, timeout=60)[1] or {}).get("session_pickup"), 60, 1); b2.say("asks to be added")
    link = until("the request on the first device", lambda: next((str(d["link"]) for d in (b1.api("GET", "/v1/self/add-device")[1] or {}).get("requests") or []), None), 120, 1); b1.say(f"confirms: {b1.api('POST', f'/v1/self/add-device/{link}/confirm', {}, timeout=90)[0]}")
    until("its session waits", lambda: (b2.api("GET", "/v1/setup/add-device")[1] or {}).get("session") == "waiting", 180, 1); st, g = b2.api("POST", "/v1/setup/add-device/session", {"pickup": pickup}); b2.token = (g or {}).get("access_token"); b2.say(f"signed in: {st}")
    until("the chat on the second device", lambda: two(b2) == room, 300, 2); b2.say(f"has the chat; {settle} s until the first call"); time.sleep(settle)
    def play(what, gone):
        until("nothing rings", lambda: not rings(b1) and not rings(b2), 120, 1)
        if gone: gone.node_down(); time.sleep(2)
        st, r = c.api("POST", f"/v1/chat/{room}/call", {"video": False, "alert": "ring"}, timeout=60); t = time.monotonic(); c.say(f"{what}: C calls: {st}"); seen = {}
        if gone: time.sleep(off); gone.node_up(); back = round(time.monotonic() - t, 1); (gone.api("GET", "/v1/calls/ringing")[0] == 401) and gone.login_cli()
        while time.monotonic() - t < 75 and len(seen) < 2:
            for x in (b1, b2):
                if x.name not in seen and rings(x): seen[x.name] = round(time.monotonic() - t, 1)
            time.sleep(.5)
        c.keep(f"call-{what.replace(' ', '-')}", c.api("GET", f"/v1/chat/{room}/call")); c.say(f"RESULT {what}: rings after (seconds from the call): {seen}" + (f"; {gone.name} was back after {back}" if gone else ""))
        c.api("DELETE", f"/v1/chat/{room}/call"); time.sleep(5)
    if "nocall" in sys.argv: raise SystemExit(0)
    play("both on", None); play("first off and back", b1); play("second off and back", b2)
finally:
    for x in (*everybody, s): x.node_down()
