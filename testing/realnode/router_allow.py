"""label : a fresh setup up to the router question, left unanswered. The OWNER presses Allow, never this script (the driver refuses that tag, and ROUTER_ENV is not set).
Records until the choice is stored, lets the setup go on, restarts the app, reads the choice again; then switches OFF and reads off before the node ends."""
from rig import *
a = Dev("router", "c", 4640, 9250, ver=sys.argv[1]); f = a.shim; a.d.answers_router_question = False
def shim(): b = f(); x = b / "ciris-server"; x.write_text(x.read_text().replace("--listen 127.0.0.1:4640", "--listen 0.0.0.0:4640")); return b
a.shim = shim
def routers(n): o = subprocess.run(["python3", str(HERE / "routerlist.py"), str(R / f"router-private/{n}.json"), "4640", "4641"], capture_output=True, text=True).stdout; a.say(f"router's own list, {n}: {o.splitlines()[-1:]}")
def word(n=None):
    if not a.token: a.login()
    r = a.api("GET", "/v1/self/network/port-mapping")[1] or {}; r = {k: r.get(k) for k in ("enabled", "setting", "asked", "ask", "running")}
    if n: a.say(f"{n}: {json.dumps(r)}")
    return r
def line(): return {e.test_tag: e.text for e in a.d.tree() if "direct_connect" in e.test_tag}
on = False
try:
    routers("c-before"); settle(a); a.app_up(); until("wizard", lambda: a.has("step_setup_you__next.you") or a.has("btn_setup_you_local"), 60); time.sleep(2)
    if a.has("btn_setup_you_local"): a.tap("btn_setup_you_local"); time.sleep(1)
    a.tap("opt_setup_you_age.adult")
    for t, v in (("name", "Third Made Up"), ("username", a.user), ("password", PASSWORD), ("confirm", PASSWORD)): a.d.input(f"input_setup_you_{t}", v)
    for t in ("step_setup_you__next.you", "step_setup_secure__next.secure", "step_setup_private__next.private", "step_setup_review__next.review"): a.tap(t, 60); time.sleep(1.5)
    until("the question", lambda: a.has("btn_direct_connect_allow"), 90, .3); a.still("question"); time.sleep(5); a.say(f"QUESTION STANDS, 5 s later still there: {bool(a.has('btn_direct_connect_allow'))}; node pid {a.listen_pid()}")
    (R / "router-question").write_text("c"); t = time.monotonic(); last = None
    while time.monotonic() - t < 2400 and not (R / "router-done").exists():
        x = json.dumps([bool(a.has("btn_direct_connect_allow")), bool(a.has("destination_chats")), a.d.screen(), word()])
        if x != last: a.say(f"rec +{time.monotonic()-t:.1f}s [question, shell, screen, node] {x[:560]}"); last = x
        if word()["enabled"]: on = True; break
        time.sleep(.5)
    if on:
        sh = until("the shell", lambda: a.has("destination_chats") and not a.has("btn_direct_connect_allow"), 40, .3, soft=True); a.say(f"setup went on to the shell after Allow: {bool(sh)}"); time.sleep(5); word("after-allow"); a.still("after-allow"); routers("c-on")
        a.app_down(); until("node gone", lambda: not a.listen_pid(), 20, soft=True); a.say(f"app closed; node still there: {a.listen_pid()}"); routers("c-closed")
        reopen(a); a.token = None; w = word("after-restart"); again = until("asked again", lambda: a.has("btn_direct_connect_allow"), 25, 1, soft=True); a.say(f"choice survived={w['enabled']}, asked again={bool(again)}")
        a.tap("destination_more"); a.tap("nav_more_device"); time.sleep(3); a.say(f"This device: {line()}"); a.still("device-page-on")
        a.tap("btn_direct_connect_turn_off"); time.sleep(4); word("after-turn-off")
finally:
    try:
        if a.listen_pid():
            a.token = None; r = word("last")
            if r["enabled"]: a.say(f"still on; off by the API: {a.api('PUT', '/v1/self/network/port-mapping', {'enabled': False})[0]}"); time.sleep(3); word("last-2")
    finally: close_all(a); routers("c-end"); (R / "router-question").unlink(missing_ok=True)
