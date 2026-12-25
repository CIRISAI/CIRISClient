"""call_again.py <leg> <ver> <base port> [seconds between two rounds] [the pressing times, by commas]: the caller A has two devices. A calls B, B answers, both
hang up, and A calls again so many seconds after the ANSWER (3.80, 3.85, 3.90, 5.80 ... by default: just before 4, 6 and 8 s, where a new call once fell into
the old one). Judged each time: a NEW call rings at B, B answers it, both are in the same call, and nobody is left alone in the old one. Nodes alone, 95 s after
the second device was added. B's device drops a ring from a voice that rang too often (six calls a minute); such a round doesn't count and is played again."""
from legs import *
leg, ver, base = sys.argv[1], sys.argv[2], int(sys.argv[3]); rest = int(sys.argv[4]) if len(sys.argv) > 4 else 20; times = [float(x) for x in sys.argv[5].split(",")] if len(sys.argv) > 5 else [3.80, 3.85, 3.90, 5.80, 5.85, 5.90, 7.80, 7.85, 7.90, 3.85]; hub = [f"127.0.0.1:{base}"]; OK = (200, 201, 202)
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
    dropped = lambda: sum('rung too often' in l for l in (b.dir / "node.log").read_text(errors="replace").splitlines()); alone = 0; todo = list(times); again = 0
    while todo and again < 6:
        at = todo[0]; until("nothing of the last round is left", lambda: not joined(a)[0] and not joined(b)[0] and not ring(b), 90, .5, soft=True); before = dropped()
        one = go(a, alert="ring")[1]; r1 = until("B rings", lambda: ring(b), 30, .05, soft=True); go(b); t0 = time.monotonic()          # B's answer
        in1 = until("both in the first", both_in, 1.2, .05, soft=True); time.sleep(max(0, at - 1.5 - (time.monotonic() - t0))); off(a); off(b); hung = time.monotonic() - t0
        time.sleep(max(0, at - (time.monotonic() - t0))); pressed = time.monotonic() - t0; st, new, why = go(a, alert="ring"); done = time.monotonic() - t0; utc = time.strftime("%H:%M:%S", time.gmtime()); t = time.monotonic()
        r2 = until("B rings again", lambda: (lambda i: i if i and i != one else None)(ring(b)), 30, .1, soft=True); w2 = round(time.monotonic() - t, 1); before_answer = joined(a); limit = dropped() - before
        b_st = go(b)[0]; in2 = until("both in the second", both_in, 20, .2, soft=True); time.sleep(3); ja, jb = joined(a), joined(b)
        same = bool(ja[0]) and ja[0] == jb[0] and ja[1] == jb[1] == 2; ok = bool(r2) and r2 == new and new != one and same and ja[0] == new; lonely = ja[0] == one or (new == one) or before_answer[0] == one
        word = "DOESN'T COUNT, the limit dropped a ring" if limit else "ok " if ok else "BAD"
        a.say(f"RESULT {word}: answered, hung up {hung:.2f}, pressed again {pressed:.2f} (back from the server {done:.2f}) s after the answer, at {utc} UTC: first {cut(one)} (rang {bool(r1)}, both in it {bool(in1)}); second {cut(new)} ({st}{' ' + why if why else ''}): B rings {cut(r2)}{f' after {w2} s' if r2 else ', NEVER in 30 s'}; A was then in {cut(before_answer[0])}; after B's answer ({b_st}) A in {cut(ja[0])} with {ja[1]}, B in {cut(jb[0])} with {jb[1]}{'; ALONE IN THE OLD ONE' if lonely else ''}")
        if limit: again += 1
        else: todo.pop(0); good += ok; alone += lonely
        off(a); off(b); time.sleep(rest)
    a.say(f"RESULT {good} of {len(times) - len(todo)} good, {alone} times in the old call; {again} played again because of the limit, {len(todo)} not played")
finally:
    for x in (*everybody, s): x.node_down()
