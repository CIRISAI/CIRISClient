"""slow2.py ver base tp : the message field on a slow node (12 s list answers). What the screen shows twice a second around opening a chat and sending."""
from pair_up import *
ver, base, tp = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]); s, a, b = pair("fs2", ver, ver, base, tp); add_by_code(a, code_of(b)["code"]); accept_all(b); until("two", lambda: any(m == 2 for m, _ in members(a)), 90); talk(a, b)
P = base + 15; LOG = str(a.ev / "slow-proxy.jsonl"); Path(LOG).unlink(missing_ok=True); Path(LOG + ".delay").write_text("0"); close_all(a); a.node_up(); px = subprocess.Popen([sys.executable, str(HERE / "proxy.py"), str(P), str(a.port + 1), LOG]); time.sleep(1); T = time.monotonic(); last = [None]; n = [0]
def look(sec, stop=None):
    e_ = time.monotonic() + sec
    while time.monotonic() < e_:
        t = a.d.tree(); f = [e for e in t if e.test_tag == "input_chat_body"]; st = json.dumps([a.d.screen(), "field" if f else "NO FIELD", (f[0].text if f else None), [f"{e.test_tag[:34]}={(e.text or '')[:90]}" for e in t if re.match(r"(txt_chat|chat_pair|state_chat|chat_empty|chat_error|btn_chat_send|txt_error)", e.test_tag)], sum(e.test_tag.startswith("chat_msg_") for e in t)])
        if st != last[0]: last[0] = st; n[0] += 1; a.say(f"+{time.monotonic()-T:.1f}s {st[:620]}"); a.still(f"look-{n[0]:02d}")
        if stop and stop(f): return True
        time.sleep(.4)
try:
    reopen(a, node_url=f"http://127.0.0.1:{P}"); a.login(); Path(LOG + ".delay").write_text("12"); time.sleep(2); T = time.monotonic(); a.tap(a.has(r"btn_community_chats_open_pair\..*")[0].test_tag); a.say("chat pressed"); look(40, lambda f: bool(f)); bodies = []
    for i in range(4):
        m = f"slow message {i} {uuid.uuid4().hex[:4]}"
        for k in range(40):
            try: a.d.input("input_chat_body", m); break
            except DriverError as e:
                if k == 0: a.say(f"message {i}: FIELD TAKES NO TEXT at +{time.monotonic()-T:.1f}s: {str(e)[:200]}"); a.still(f"no-text-{i}"); t0 = time.monotonic()
                look(.5)
        else: a.say(f"message {i}: never typed"); break
        if k: a.say(f"message {i}: the field takes text again after {time.monotonic()-t0:.1f}s")
        a.tap("btn_chat_send"); a.say(f"message {i} sent at +{time.monotonic()-T:.1f}s"); bodies.append(m); look(6)
    look(40); time.sleep(5); room = next(k for m, k in members(a) if m == 2); got = json.dumps(b.api("GET", f"/v1/chat/{room}/messages")[1]); a.say(f"RESULT typed and sent {len(bodies)}; at B {sum(x in got for x in bodies)}; on A's screen {sum(any(x in (e.text or '') for e in a.d.tree()) for x in bodies)}")
finally: px.terminate(); px.wait()
close_all(a); close_all(b)
