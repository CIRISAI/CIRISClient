"""call_again.py <leg> <ver> <base port> [seconds between two rounds]: the caller A has two devices. A calls B, B answers, both hang up after a second, and A calls again 2.0 to 2.9 s later,
ten times. Judged each time: a NEW call rings at B, B answers it, both are in the same call, and nobody is left alone in the old one. Nodes alone, 90 s after the
second device was added. B's device drops a ring from a voice that rang too often ("rung too often by one voice"), so there is a rest between two rounds; how often
that happened is counted and said."""
from legs import *
leg, ver, base = sys.argv[1], sys.argv[2], int(sys.argv[3]); rest = int(sys.argv[4]) if len(sys.argv) > 4 else 20; hub = [f"127.0.0.1:{base}"]; OK = (200, 201, 202)
s = Dev(leg, "s", base, ver=ver); a, a2, b = (Dev(leg, x, base + 4 * (i + 1), ver=ver, dial=hub) for i, x in enumerate(("a", "a2", "b"))); everybody = (a, a2, b)
def two(x): return next((r for n, r in members(x) if n == 2), None)
def ring(x): return next((r.get("call_id") for r in (x.api("GET", "/v1/calls/ringing", timeout=5)[1] or {}).get("ringing") or []), None)
def joined(x): j = (x.api("GET", f"/v1/chat/{room}/call", timeout=5)[1] or {}).get("joined") or {}; return j.get("call_id"), len(j.get("attendees") or [])
def go(x, **k): st, r = x.api("POST", f"/v1/chat/{room}/call", {"video": False, **k}, timeout=60); return st, (r or {}).get("call_id") or joined(x)[0], (r or {}).get("reason_id")
def off(x): return x.api("DELETE", f"/v1/chat/{room}/call", timeout=30)[0]
def cut(i): return (i or "none")[:8]
def both_in(): ja, jb = joined(a), joined(b); return ja if ja[0] and ja[0] == jb[0] and ja[1] >= 2 and jb[1] >= 2 else None
try:
    for x in (s, a, b): x.user = f"ca{x.name}"; x.node_up(); x.claim_cli()
    until("A adds B", lambda: a.api("POST", "/v1/contacts", {"key_id": code_of(b)["code"]}, timeout=60)[0] in OK, 60, 2); until("B adds A", lambda: b.api("POST", "/v1/contacts", {"key_id": code_of(a)["code"]}, timeout=60)[0] in OK, 60, 2)
    until("A asks for a chat", lambda: a.api("POST", "/v1/chat", {"key_id": b.c["person"]}, timeout=90)[0] in OK, 120, 3)
    until("B accepts", lambda: [1 for i in (b.api("GET", "/v1/self/invites")[1] or {}).get("invites", []) if b.api("POST", f"/v1/self/invites/{i['proposal_id']}/accept", {}, timeout=60)[0] in OK] or two(b), 120, 1); room = until("the chat on both", lambda: two(a) and two(b), 180, 2)
    a2.node_up(); code = a.api("POST", "/v1/self/add-device", {})[1]["code"]; pickup = until("the new device can ask", lambda: (a2.api("POST", "/v1/setup/add-device", {"code": code, "label": "Second", "device_class": "laptop"}, timeout=60)[1] or {}).get("session_pickup"), 60, 1)
    link = until("the request on the first device", lambda: next((str(d["link"]) for d in (a.api("GET", "/v1/self/add-device")[1] or {}).get("requests") or []), None), 120, 1); a.api("POST", f"/v1/self/add-device/{link}/confirm", {}, timeout=90)
    until("its session waits", lambda: (a2.api("GET", "/v1/setup/add-device")[1] or {}).get("session") == "waiting", 180, 1); a2.token = a2.api("POST", "/v1/setup/add-device/session", {"pickup": pickup})[1].get("access_token")
    until("the chat on the second device", lambda: two(a2) == room, 300, 2); a2.say("has the chat; 95 s until the first call"); time.sleep(95); good = 0
    for n in range(10):
        pause = round(2 + n / 10, 1); until("nothing of the last round is left", lambda: not joined(a)[0] and not joined(b)[0] and not ring(b), 90, .5, soft=True)
        st, one, why = go(a, alert="ring"); t = time.monotonic(); r1 = until("B rings", lambda: ring(b), 30, .1, soft=True); w1 = round(time.monotonic() - t, 1); go(b); in1 = until("both in the first", both_in, 30, .2, soft=True)
        time.sleep(1); off(a); off(b); t0 = time.monotonic(); time.sleep(max(0, pause - (time.monotonic() - t0)))
        st, new, why = go(a, alert="ring"); t = time.monotonic(); utc = time.strftime("%H:%M:%S", time.gmtime()); r2 = until("B rings again", lambda: (lambda i: i if i and i != one else None)(ring(b)), 30, .1, soft=True); w2 = round(time.monotonic() - t, 1); old = ring(b) if not r2 else None
        b_st = go(b)[0]; in2 = until("both in the second", both_in, 30, .2, soft=True); time.sleep(3); ja, jb = joined(a), joined(b); ok = bool(r2) and r2 == new and new != one and bool(in2) and ja[0] == jb[0] == new and ja[1] == jb[1] == 2; good += ok
        a.say(f"RESULT {'ok ' if ok else 'BAD'} pause {pause}: first {cut(one)} (rang {w1 if r1 else 'NEVER'} s, both in it {bool(in1)}); second {cut(new)} at {utc} UTC ({st}{' ' + why if why else ''}): B rings {cut(r2)} after {w2 if r2 else 'NEVER in 30'} s{', still the old one ' + cut(old) if old else ''}; answered {b_st}; 3 s later A in {cut(ja[0])} with {ja[1]}, B in {cut(jb[0])} with {jb[1]}")
        off(a); off(b); time.sleep(rest)
    log = re.sub(r"\x1b\[[0-9;]*m", "", (b.dir / "node.log").read_text(errors="replace")).splitlines(); a.say(f"RESULT {good} of 10; B's device dropped a ring as too often at {[l.split()[0][11:19] for l in log if 'rung too often' in l]} UTC")
finally:
    for x in (*everybody, s): x.node_down()
