"""leg va vb base tp [caller=a|b]: a video call between two apps with supplied media, on a pair already in a chat."""
from pair_up import *
import math, struct
def media():
    for n, (cb, cr), hz in (("a", (90, 200), 440), ("b", (200, 90), 660)):
        y = R / f"media/{n}.y4m"
        if not y.exists():
            w, h = 320, 240
            with y.open("wb") as f:
                f.write(b"YUV4MPEG2 W320 H240 F15:1 Ip A1:1 C420\n")
                for i in range(45):
                    x = (i * 7) % (w - 40); row = bytearray([110]) * w; row[x:x + 40] = b"\xe6" * 40
                    f.write(b"FRAME\n" + bytes(row) * h + bytes([cb]) * (w * h // 4) + bytes([cr]) * (w * h // 4))
        p = R / f"media/{n}.pcm"
        if not p.exists(): p.write_bytes(b"".join(struct.pack("<h", int(4000 * math.sin(2 * math.pi * hz * i / 48000))) for i in range(48000 * 2)))
def give(d):
    for kind, ext in (("camera", "y4m"), ("microphone", "pcm")): d.say("media " + str(d.d._call("POST", "/inject-media", {"kind": kind, "path": str(R / f"media/{d.name}.{ext}")}).get("text"))[-80:])
CALL = r"(row_call|btn_call|card_call|txt_call|state_call|opt_call|text_call|sheet_call|btn_chat_call).*"
def call_state(d): return {e.test_tag: e.text for e in d.d.tree() if re.fullmatch(CALL, e.test_tag)}
def in_call(d): return bool(d.has("btn_call_leave"))
def ring(x, y, tag):
    """x calls y from their chat. Returns seconds until y rings (None = never)."""
    if not x.has("btn_chat_call"): open_pair(x)
    x.tap("btn_chat_call"); time.sleep(1); f = [t for t in ("btn_call_video", "btn_call_voice") if x.has(t)]; x.still(f"{tag}-0-start")
    if f: x.tap(f[0])
    t = time.monotonic(); r = until("ring", lambda: y.has(r"(row_call_incoming_.*|btn_call_answer_.*)"), 45, .3, soft=True); w = round(time.monotonic() - t, 1) if r else None
    x.still(f"{tag}-1-caller"); y.still(f"{tag}-1-rung"); y.say(f"{tag}: rings after {w}s"); return w
def settled(devs, tag, secs=40):
    t = time.monotonic(); ok = until("both in", lambda: all(in_call(d) for d in devs), secs, .5, soft=True); time.sleep(8)
    for d in devs: d.still(f"{tag}"); d.keep(f"{tag}-tags", call_state(d))
    devs[0].say(f"{tag}: both on the call={bool(ok)} in {time.monotonic()-t-8:.1f}s; ringing left: {[d.name for d in devs if d.has('row_call_incoming_.*')]}"); return ok
if __name__ == "__main__":
    leg, va, vb, base, tp = sys.argv[1], sys.argv[2], sys.argv[3], int(sys.argv[4]), int(sys.argv[5]); s, a, b = pair(leg, va, vb, base, tp); media()
    for d in (a, b): give(d)
    if (sys.argv[6:] or ["a"])[0] == "b": a, b = b, a
    # 1 answered
    ring(a, b, "call1"); f = b.has("btn_call_answer_.*")
    if not f: print(b.text()); raise SystemExit("no ring")
    b.tap(f[0].test_tag); settled([a, b], "call1-2-on"); print(json.dumps(call_state(a), indent=0)[:3000]); print("B", json.dumps(call_state(b), indent=0)[:3000])
    # 2 B's app is killed mid-call, reopened: is there a way back?
    b.app_down(hard=True); time.sleep(3); q = b.listen_pid(); b.say(f"app killed mid-call; its node {'runs' if q else 'gone'}"); watch([a], 12, "call2-0-a-sees", shots=True, pats=CALL)
    if not q: settle(b)
    reopen(b); b.login(); give(b); t = watch([a, b], 40, "call2-1-back", stop=lambda: b.has(r"btn_call_(rejoin|live_join|notice_join).*"), pats=CALL); f = b.has(r"btn_call_(rejoin|live_join|notice_join).*")
    if not f: open_pair(b); time.sleep(3); f = b.has(r"btn_call_(rejoin|live_join|notice_join).*")
    b.say(f"way back offered: {[e.test_tag[:40] for e in f]}"); b.still("call2-2-way-back")
    if f: b.tap(f[0].test_tag); time.sleep(1); c = b.has("btn_call_(video|voice)"); (b.tap(c[0].test_tag) if c and not in_call(b) else None); settled([a, b], "call2-3-rejoined")
    # 3 leave ends it on both
    for d in (a, b):
        if in_call(d): d.tap("btn_call_leave"); time.sleep(2)
    time.sleep(5); print("after leave", call_state(a), call_state(b)); a.still("call3-left"); b.still("call3-left")
    # 4 declined, 5 cancelled
    for d in (a, b): open_pair(d)
    ring(a, b, "call4"); f = b.has("btn_call_decline_.*")
    if f: b.tap(f[0].test_tag); time.sleep(5); b.still("call4-2-declined"); a.still("call4-2-declined"); b.say(f"declined: B still rings={bool(b.has('row_call_incoming_.*'))}; A says {call_state(a)}")
    if in_call(a): a.tap("btn_call_leave"); time.sleep(3)
    for d in (a, b): open_pair(d)
    ring(a, b, "call5"); a.tap("btn_call_leave"); t = time.monotonic(); g = until("ring stops", lambda: not b.has("row_call_incoming_.*"), 60, .3, soft=True); b.say(f"caller hangs up: B's ring stops after {time.monotonic()-t:.1f}s ({bool(g)})"); b.still("call5-2-cancelled")
