"""first_after_start.py <leg> <ver> <base port> [seconds after B's start, by commas] [times each] [off=<seconds B is off, 8>] [hard: B is killed, not stopped] [rest=<seconds between two rounds, 12>]: nodes alone.
Both have added the other by the code, so A keeps a line of its own to B's address ("code-hint" in its log). That line is the point: `0 20 off=0 rest=4` is a home network where
the reader restarts and is written to at once. With `oneway` only A has added B: B then doesn't dial A's address itself when it starts. A and B have a chat; B's node is stopped and started, and A
writes so many seconds after B answers again (1, 3, 6 and 10, each three times). Said: the seconds from the sending until the message is at B. The counter-direction
once at the end of each round (B writes), so that a link that is there only one way is seen too."""
from legs import *
leg, ver, base = sys.argv[1], sys.argv[2], int(sys.argv[3]); at = [float(x) for x in (sys.argv[4] if len(sys.argv) > 4 else "1,3,6,10").split(",")]; times = int(sys.argv[5]) if len(sys.argv) > 5 else 3; hard = "hard" in sys.argv; off = next((float(x[4:]) for x in sys.argv if x.startswith("off=")), 8); rest = next((float(x[5:]) for x in sys.argv if x.startswith("rest=")), 12); OK = (200, 201, 202); hub = [f"127.0.0.1:{base}"]; took = {t: [] for t in at}; back = []
s = Dev(leg, "s", base, ver=ver); a, b = (Dev(leg, x, base + 4 * (i + 1), ver=ver, dial=hub) for i, x in enumerate("ab"))


def sends(x, y, words, limit=90):
    """Seconds until [words], written at x, can be read at y; None where it never came. And how long the sending itself took."""
    t = time.monotonic(); st, r = x.api("POST", f"/v1/chat/{room}/messages", {"body": words}, timeout=60); sent = time.monotonic() - t
    if st not in OK: x.say(f"refused: {st} {json.dumps(r)[:160]}"); return None, sent
    got = until("it arrives", lambda: any(m.get("body") == words for m in (y.api("GET", f"/v1/chat/{room}/messages", timeout=10)[1] or {}).get("messages", [])), limit, .1, soft=True)
    return (round(time.monotonic() - t, 1) if got else None), sent


try:
    for x in (s, a, b): x.node_up(); x.claim_cli()
    for x, y in ((a, b),) if "oneway" in sys.argv else ((a, b), (b, a)): until("added", lambda: x.api("POST", "/v1/contacts", {"key_id": code_of(y)["code"]}, timeout=60)[0] in OK, 60, 2)
    until("A asks for a chat", lambda: a.api("POST", "/v1/chat", {"key_id": b.c["person"]}, timeout=90)[0] in OK, 120, 3)
    room = until("the chat", lambda: ([b.api("POST", f"/v1/self/invites/{i['proposal_id']}/accept", {}, timeout=60) for i in (b.api("GET", "/v1/self/invites")[1] or {}).get("invites", [])], next((c for m, c in members(a) if m == 2 and (m, c) in members(b)), None))[1], 180, 2)
    until("a first message goes", lambda: sends(a, b, f"hello {uuid.uuid4().hex[:4]}", 30)[0], 120, 2); time.sleep(20)
    for n in range(times):
        for wait in at:
            b.node_down(signal.SIGKILL if hard else signal.SIGTERM); time.sleep(off); b.node_up(); t = time.monotonic(); time.sleep(max(0, wait - (time.monotonic() - t))); real = time.monotonic() - t
            w, sent = sends(a, b, f"after {wait:g} s, round {n + 1}"); took[wait].append(w); r, _ = sends(b, a, f"back {wait:g} s, round {n + 1}"); back.append(r)
            a.say(f"RESULT written {real:.1f} s after B's start: at B after {w} s (the sending itself {sent:.1f} s); B's answer at A after {r} s"); time.sleep(rest)
    for wait, all_ in took.items(): a.say(f"RESULT {wait:g} s after the start: {all_}")
    a.say(f"RESULT B's answers: {back}")
finally:
    for x in (a, b, s): x.node_down()
