"""reset/erase then setup again, on one device. argv: leg name port tp kind(start|erase) n"""
from rig import *
def to_data(a):
    """Me > Data, from wherever the signed-in app stands."""
    a.tap("destination_me"); time.sleep(1.5); a.tap("nav_me_data"); until("data page", lambda: a.has("data_loaded"), 40)
def act(a, kind, i, confirm_open=False):
    tag = {"start": "btn_reset_account", "erase": "btn_wipe_signing_key"}[kind]
    a.login()
    before = {k: a.api("GET", p) for k, p in dict(status="/v1/setup/status", owned="/v1/setup/owned-nodes", conf="/v1/federation/conformance", me="/v1/auth/me").items()}
    a.keep(f"{kind}{i}-0-before", before)
    if not confirm_open: to_data(a); a.tap(tag); time.sleep(1.5)
    a.still(f"{kind}{i}-1-confirm")
    old = a.listen_pid(); t0 = time.monotonic()
    ok = next(t for t in ("btn_reset_confirm", "btn_wipe_key_confirm", "btn_erase_confirm") if a.has(t)) if any(a.has(t) for t in ("btn_reset_confirm","btn_wipe_key_confirm","btn_erase_confirm")) else None
    if not ok: print(a.text()); raise SystemExit("no confirm")
    a.tap(ok); seen = []; last = None; shots = 0
    while time.monotonic() - t0 < 150:
        try: tr = a.d.tree(); sc = a.d.screen()
        except DriverError: time.sleep(.5); continue
        now = (sc, tuple(sorted(e.test_tag + "=" + (e.text or "") for e in tr if re.match(r"(sheet|txt_reset|txt_data_act|btn_reset|btn_data_act|step_setup_you\b|screen|txt_error|error)", e.test_tag))))
        if now != last:
            last = now; seen.append([round(time.monotonic()-t0, 1), sc, list(now[1]), a.listen_pid()]); shots += 1
            if shots < 12: a.still(f"{kind}{i}-2-after{shots:02d}")
        if a.has("btn_data_act_leftover_continue"):
            a.still(f"{kind}{i}-2-leftover"); a.say(f"{kind}{i}: the app names what stayed; pressing Continue"); a.tap("btn_data_act_leftover_continue"); time.sleep(1)
        if a.has("btn_startup_retry"): a.say(f"{kind}{i}: START ERROR shown at {time.monotonic()-t0:.0f}s; pressing Try again"); a.still(f"{kind}{i}-2-start-error"); a.tap("btn_startup_retry"); time.sleep(2)
        if a.has("sheet_reset_check(_not_done)?") : break
        if a.has("step_setup_you.*") and time.monotonic() - t0 > 40: break
        time.sleep(.4)
    a.keep(f"{kind}{i}-3-seen", seen)
    v = {e.test_tag: e.text for e in a.d.tree() if e.test_tag.startswith(("txt_reset", "sheet_reset"))}
    a.say(f"{kind}{i}: node pid {old}->{a.listen_pid()} after {time.monotonic()-t0:.0f}s; sheet={v}")
    a.keep(f"{kind}{i}-4-status-after", {"status": http("GET", a.url + "/v1/setup/status"), "old_session_me": a.api("GET", "/v1/auth/me")})
    if a.has("btn_reset_check_ok"): a.tap("btn_reset_check_ok"); time.sleep(1)
def again(a, kind, i):
    rc = a.setup(); time.sleep(3); a.still(f"{kind}{i}-5-setup-again"); a.login()
    a.keep(f"{kind}{i}-6-owner-after", {"status": a.api("GET", "/v1/setup/status"), "owned": a.api("GET", "/v1/setup/owned-nodes"), "me": a.api("GET", "/v1/auth/me"), "contacts": a.api("GET", "/v1/contacts")})
    a.say(f"{kind}{i}: SETUP AGAIN {'ok' if rc == 0 and a.token else 'FAILED'} rc={rc} screen={a.d.screen()} signed_in={bool(a.token)}"); return rc
if __name__ == "__main__":
    leg, name, port, tp, kind, n = sys.argv[1:7]
    a = Dev(leg, name, int(port), int(tp))
    for i in range(int(sys.argv[7]) if len(sys.argv) > 7 else 1, int(n) + 1):
        act(a, kind, i, confirm_open="open" in sys.argv);
        if again(a, kind, i): print(a.text()[:2500]); break
