"""slow_call.py <leg> <va> <vb> <base port> <test port> <camera.y4m> <line ...>: two apps on this Mac in a video call over a line that gets slow and is free again (CSD-134 2.9).
A <line> is `<Mbit/s each way>:<seconds slow>:<seconds free after it>[:<seconds free before it, 25>]`; each is a new call. `0:0:60` is a call on a free line, `5:40:5:0` one that begins on a slow one. Everything second by second goes into
evidence/<leg>/line-<line>.tsv: what the node asks for (`target`), what the encoder is asked for, what went to the node, the picture's size, the other's sound (pieces of 50) and how late it is
against the earliest of its call. H.264 by Apple's encoder: only a test may turn it on. The relay (slow_line.py) keeps at most 33 KB each way itself, 27 ms at 10 Mbit/s and 54 at 5: that much of
the lateness is the relay's. The sender's own system keeps up to 128 KB more in its socket, 105 ms and 210; that is so on any slow line. The relay slows TCP only, and two nodes may find a way of their own past it (UDP): that is
turned off here (CIRIS_DIRECT_LINK_FACILITATOR=off), and a round whose relays carry nothing during a call ends with no result."""
from calls import *
import atexit
leg, va, vb, base, tp, film, specs = sys.argv[1], sys.argv[2], sys.argv[3], int(sys.argv[4]), int(sys.argv[5]), Path(sys.argv[6]).resolve(), sys.argv[7:]
up = Dev.app_up
Dev.app_up = lambda self, *a, extra=None, **k: up(self, *a, extra={**(extra or {}), "CIRIS_TEST_APPLE_H264": "1", "CIRIS_DIRECT_LINK_FACILITATOR": "off"}, **k)
def cameras():
    for d in (a, b): give(d); d.say("film " + str(d.d._call("POST", "/inject-media", {"kind": "camera", "path": str(film)}).get("text"))[-60:])
def mid(v): v = sorted(v); return v[len(v) // 2] if v else None

s, a, b = pair(leg, va, vb, base, tp); media()
if not any(m and m >= 2 for m, _ in members(a)): add_by_code(a, code_of(b)["code"]); accept_all(b); until("a chat of two", lambda: any(m and m >= 2 for m, _ in members(a)), 120, 2)
# Each node goes on under another port, and a relay takes the port the other one knows.
rate = a.dir.parent / "rate"; rate.write_text("0"); relays = []; atexit.register(lambda: [p.kill() for p in relays])
for d in (a, b):
    d.app_down(); d.node_down(); settle(d); old = d.port; d.port += 40
    relays.append(subprocess.Popen([sys.executable, str(Path(__file__).resolve().parent / "slow_line.py"), str(old), str(d.port), str(rate)], stdout=open(d.dir / "line.log", "w"), start_new_session=True))
for d in (a, b): reopen(d, node_url=d.url); d.login()
cameras(); time.sleep(8)

def carried():
    """Mbit/s through the relays in the last seconds, the busiest second of either way."""
    return max((float(x) for d in (a, b) for l in (d.dir / "line.log").read_text().splitlines()[-5:] for x in re.findall(r"([\d.]+) (?:there|back)", l)), default=0.0)
def call(spec):
    mbit, slow, after, FREE = (float(x) for x in (spec + ":25").split(":")[:4]); FREE or rate.write_text(f"{mbit:g}"); files = {d.name: open(d.dir / "app.log", errors="replace") for d in (a, b)}; [f.seek(0, 2) for f in files.values()]
    for d in (a, b): d.has("btn_chat_call") or open_pair(d)
    if ring(a, b, f"line-{spec}") is None: raise SystemExit("no ring")
    b.tap(b.has("btn_call_answer_.*")[0].test_tag); until("both in", lambda: in_call(a) and in_call(b), 40, .2); t = time.monotonic(); rows = {"a": [], "b": []}; said = "0" if FREE else f"{mbit:g}"; looked = 0; proved = False
    print(f"== {spec}", flush=True)
    while (now := time.monotonic() - t) < FREE + slow + after:
        want = f"{mbit:g}" if FREE <= now < FREE + slow else "0"
        if want != said: rate.write_text(want); said = want; print(f"  {now - FREE:6.1f} s: the line is {want + ' Mbit/s' if want != '0' else 'free'}", flush=True)
        for n, f in files.items():
            for l in f.read().splitlines():
                l = re.sub(r"\x1b\[[0-9;]*m", "", l)
                if "[line] " in l: rows[n].append((round(now - FREE, 1), dict(x.split("=", 1) for x in l.split("[line] ")[1].split())))
                elif re.search(r"\[video\] camera step|\[shows\]", l): print(f"  {now - FREE:6.1f} s {n}: {l[l.find('] [') + 2:][:170]}", flush=True)
        if not proved and now > 8:
            proved = True; m = carried(); print(f"  {now - FREE:6.1f} s: the relays carry {m:.1f} Mbit/s", flush=True)
            if m < .2: raise SystemExit("NO RESULT: the call does not go through the slow line")
        # What a person sees while nothing arrives: two looks, a while apart.
        for i, at in enumerate((4, 14)):
            if slow > at and i == looked and now >= FREE + at:
                looked += 1
                for d in (a, b): d.still(f"line-{spec}-slow{at}"); print(f"  {now - FREE:6.1f} s {d.name}'s page: {[(e.test_tag, e.text) for e in d.d.tree() if e.test_tag.startswith(('txt_call', 'img_call', 'row_call_tile'))]}"[:900], flush=True)
        time.sleep(.2)
    rate.write_text("0"); links = subprocess.run(["lsof", "-nP", "-iTCP", "-sTCP:ESTABLISHED"], capture_output=True, text=True).stdout.splitlines()
    print("  through the relay: " + "; ".join(sorted({l.split()[-2] for l in links if any(f"->127.0.0.1:{d.port - 40}" in l for d in (a, b))})))
    for d in (a, b): d.still(f"line-{spec}-end")
    with open(a.ev / f"line-{spec.replace(':', '-')}.tsv", "w") as out:
        out.write("device\tsecond\ttarget\tasked\tsent\tsize\tsound\tlate_ms\tseen\n")
        for n in rows:
            for x, r in rows[n]: out.write("\t".join([n, str(x), *(r[k] for k in ("target", "asked", "sent", "size", "sound", "late")), r.get("seen", "-")]) + "\n")
    for x, y in (("a", "b"), ("b", "a")):
        send, hear = rows[x], rows[y]; num = lambda r, k: int(r[k]) if r[k].isdigit() else None; h = lambda size: min(int(v) for v in size.split("x")) if "x" in size else 0
        during = [(q, r) for q, r in send if 0 < q <= slow]; told = [(q, num(r, "target")) for q, r in during if num(r, "target")]; free = [(q, r) for q, r in send if q > slow]
        heard = [(q, num(r, "sound"), num(r, "late")) for q, r in hear if 0 < q <= slow]; thin = [q for q, n, _ in heard if n < 47]; calm = [l for q, n, l in heard if q > (thin[-1] if thin else 0) + 2 and q > 10]
        early = [n for q, n, _ in heard if q <= 10]; print(f"RESULT {spec} {x} to {y}, slow, seconds 0 to 10: sounds each second {early}, late {[l for q, _, l in heard if q <= 10]}, sent {[round(num(r, 'sent') / 1e6, 1) for q, r in during if q <= 10]}, sizes {[h(r['size']) for q, r in during if q <= 10]}, targets {[r['target'] if r['target'] == '-' else round(num(r, 'target') / 1e6, 1) for q, r in during if q <= 10]}")
        blind = [round(q) for q, r in hear if q > 0 and r.get("seen") == "0"]; print(f"RESULT {spec} {x} to {y}: seconds without one picture of the other: {len(blind)} {blind}")
        if FREE: print(f"RESULT {spec} {x} to {y}, before: size {h(send[max(0, len([1 for q, _ in send if q <= 0]) - 1)][1]['size'])}, sound {mid([num(r, 'sound') for q, r in hear if -10 < q <= 0])}, late {mid([num(r, 'late') for q, r in hear if -10 < q <= 0])} ms")
        if slow:
            print(f"RESULT {spec} {x} to {y}, slow: first target after {told[0][0] if told else 'never'} s ({told[0][1] / 1e6 if told else '-'} Mbit/s); targets lowest {min((v for _, v in told), default=0) / 1e6:.1f}, middle {(mid([v for _, v in told]) or 0) / 1e6:.1f}, "
                  f"highest {max((v for _, v in told), default=0) / 1e6:.1f}; sent, middle of the last half {(mid([num(r, 'sent') for q, r in during if q > slow / 2]) or 0) / 1e6:.1f}; sizes {[(q, h(r['size'])) for i, (q, r) in enumerate(during) if i == 0 or h(r['size']) != h(during[i - 1][1]['size'])]}")
            print(f"RESULT {spec} {x} to {y}, slow: sound under 47 in the seconds {thin}, {sum(50 - n for _, n, _ in heard if n < 50)} pieces missing in all (late ones come in a heap after); latest {max((l for *_, l in heard), default=0)} ms; after that calm at {mid(calm)} ms (middle), {max(calm, default=0)} at most")
            back = next((q for q, r in free if num(r, "target") is None), None); top = {k: next((round(q - slow, 1) for q, r in free if h(r["size"]) >= k), None) for k in (720, 1080, 1440, 2160)}
            print(f"RESULT {spec} {x} to {y}, free again: target lifted after {round(back - slow, 1) if back else 'not at all'} s; sizes reached after {top} s")
        else: print(f"RESULT {spec} {x} to {y}: seconds at each size {({k: sum(h(r['size']) == k for _, r in send) for k in sorted({h(r['size']) for _, r in send})})}; targets {told or [(q, num(r, 'target')) for q, r in send if num(r, 'target')][:5]}; sound, least in a second {min((num(r, 'sound') for q, r in hear if q > -20), default=0)}; late at most {max((num(r, 'late') for _, r in hear), default=0)} ms")
    for d in (a, b):
        if in_call(d): d.tap("btn_call_leave"); time.sleep(2)
    time.sleep(6)
for spec in specs: call(spec)
for d in (a, b): d.app_down(); d.node_down()
s.node_down()
