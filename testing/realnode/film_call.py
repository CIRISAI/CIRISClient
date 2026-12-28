"""film_call.py <leg> <va> <vb> <base port> <test port> <camera.y4m> <seconds> [lines or -] [budget or -] [path or -]: a video call of two apps on this Mac, the same film as both cameras,
large pictures by the Mac's own encoder (CSD-134 2.9: only a test may turn it on). [lines]: the runner says what everybody can show, on a node that does not say it; [budget]: it stands in
for a node that sends no `video_limits` at all; [path]: another word for the way than the node's. Each `-` leaves the node's own. The film's pictures carry their number as six squares, so
each app writes when it took, decoded and drew which one, and the delay is read from that; what reaches the glass is for the eye. Read out as well: the climb, pictures a second, the sound,
CPU and memory of apps, nodes and Apple's codec service."""
from calls import *
from bisect import bisect_right
leg, va, vb, base, tp, film, secs = sys.argv[1], sys.argv[2], sys.argv[3], int(sys.argv[4]), int(sys.argv[5]), Path(sys.argv[6]).resolve(), int(sys.argv[7])
more = {"CIRIS_TEST_APPLE_H264": "1", **{k: v for k, v in zip(("CIRIS_TEST_VIDEO_SHOWS", "CIRIS_TEST_VIDEO_BUDGET", "CIRIS_TEST_VIDEO_PATH"), sys.argv[8:]) if v != "-"}}
up = Dev.app_up
def app_up(self, *a, extra=None, **k): return up(self, *a, extra={**(extra or {}), **more, "CIRIS_TEST_PICTURE_TIMES": str(self.dir / "pictures.txt")}, **k)
Dev.app_up = app_up

def used():
    """CPU seconds and MB by process: the apps, their nodes, and what macOS runs for them."""
    out = {}; mine = {d._pid("app"): f"{d.name} app" for d in (a, b)} | {d.listen_pid(): f"{d.name} node" for d in (s, a, b)}
    for l in subprocess.run(["ps", "-Axo", "pid=,time=,rss=,command="], capture_output=True, text=True).stdout.splitlines():
        pid, t, rss, cmd = l.split(None, 3); sec = 0.0
        for part in t.split(":"): sec = sec * 60 + float(part)
        who = mine.get(int(pid)) or ("codec service" if re.search(r"VT(En|De)coderXPCService", cmd) else "window server" if "/WindowServer" in cmd else None)
        if who: c, m = out.get(who, (0, 0)); out[who] = (c + sec, m + int(rss) // 1024)
    return out
def heard(d): return sum(int(re.search(r"frames=(\d+)", e.text or "frames=0").group(1)) for e in d.has(r"row_call_tile\..*"))
def mid(v, q): v = sorted(v); return v[min(len(v) - 1, int(len(v) * q))] if v else float("nan")
def log(d): return [re.sub(r"\x1b\[[0-9;]*m", "", l) for l in (d.dir / "app.log").read_text(errors="replace").splitlines()]
def times(d): return [(w, int(n), int(t) / 1e6, z) for w, n, t, z in (l.split() for l in (d.dir / "pictures.txt").read_text().splitlines() if l.count(" ") == 3)]

s, a, b = pair(leg, va, vb, base, tp); media()
for d, name in ((a, "Maya Chen"), (b, "Noor Haddad")): d.api("PUT", "/v1/self/name", {"display_name": name})
for d in (a, b): give(d); d.say("film " + str(d.d._call("POST", "/inject-media", {"kind": "camera", "path": str(film)}).get("text"))[-60:])
if not any(m and m >= 2 for m, _ in members(a)): add_by_code(a, code_of(b)["code"]); accept_all(b); until("a chat of two", lambda: any(m and m >= 2 for m, _ in members(a)), 120, 2)
for d in (a, b): open_pair(d)
ring(a, b, "film"); f = b.has("btn_call_answer_.*")
if not f: print(b.text()); raise SystemExit("no ring")
b.tap(f[0].test_tag); settled([a, b], "film-on"); time.sleep(12)
u0, h0, t0, n0 = used(), {d.name: heard(d) for d in (a, b)}, time.monotonic(), time.clock_gettime_ns(time.CLOCK_UPTIME_RAW) / 1e6; top = {}; first = {}
while time.monotonic() - t0 < secs:
    for who, (_, mb) in used().items(): top[who] = max(top.get(who, 0), mb); first.setdefault(who, mb)
    time.sleep(5)
u1, t, h1 = used(), time.monotonic() - t0, {d.name: heard(d) for d in (a, b)}; n1 = time.clock_gettime_ns(time.CLOCK_UPTIME_RAW) / 1e6
for d in (a, b): d.still("film-end"); d.keep("film-end-tags", call_state(d)); d.say(f"RESULT still in the call {in_call(d)}; the line under the name: {[e.text for e in d.has('txt_call_clock')]}")
for who in sorted(u1): print(f"RESULT {who}: CPU {(u1[who][0] - u0.get(who, (0, 0))[0]) / t * 100:.0f} % of a core; {first.get(who, 0)} MB at first, at most {top.get(who, 0)}")
for d in (a, b): d.say(f"RESULT sound of the other: {(h1[d.name] - h0[d.name]) / t:.1f} pieces a second of 50, over {t:.0f} s")
for x, y in ((a, b), (b, a)):
    px, py = times(x), times(y); taken = [(at, n, z) for w, n, at, z in px if w == "taken"]; inside = lambda at: n0 <= at <= n1
    if not taken or not any(inside(at) for at, *_ in taken): x.say("the picture times share no clock with the runner; the whole call counts"); inside = lambda at: True
    by = {}; [by.setdefault(n, []).append(at) for at, n, _ in taken]; r = {}
    for what in ("decoded", "drawn"):
        late, lost = [], 0
        for w, n, at, z in py:
            if w != what or not inside(at): continue
            i = bisect_right(by.get(n, []), at) - 1; d_ = at - by[n][i] if i >= 0 else None
            if d_ is not None and d_ < 1200: late.append(d_)
            else: lost += 1
        r[what] = late, lost
    span = (n1 - n0) / 1000; m = sum(inside(at) for at, *_ in taken); sizes = {}; [sizes.__setitem__(z, sizes.get(z, 0) + 1) for w, n, at, z in py if w == "decoded" and inside(at)]
    x.say(f"RESULT {x.name} to {y.name}: taken {m}; " + "; ".join(f"{w} {len(l) + q} ({(len(l) + q) / span:.1f} a second), {mid(l, .5):.0f} / {mid(l, .95):.0f} / {max(l, default=0):.0f} ms after it was taken (middle / 95 % / longest)" for w, (l, q) in r.items()) + f"; decoded at {sizes}")
    start = next((at for at, n, z in taken), 0); last = None
    for w, n, at, z in py:
        if w == "decoded" and z != last: print(f"  {y.name} sees {z} from {(at - start) / 1000:.1f} s after {x.name}'s first picture on", flush=True); last = z
for d in (a, b):
    for l in log(d):
        if re.search(r"\[video\]|\[camera\]|limits large_frames", l): print(f"  {d.name}: {l[:230]}")
    f = [l for l in log(d) if "call client facts" in l]; print("\n".join(f"  {d.name} node: {l[l.find('call client'):][:260]}" for l in f[-2:]))
    k = [int(m) for l in log(d) for m in re.findall(r"keyframes_wanted=(\d+)", l)]; print(f"  {d.name}: keyframes wanted, as its node counts them: {k[-1] if k else '-'}; panics {sum('panicked at' in l for l in log(d))}")
for d in (a, b): d.tap("btn_call_more"); time.sleep(1.5); d.still("film-more"); print(f"RESULT {d.name}'s More says: {[(e.text, 'tag ' + e.test_tag) for e in d.has('txt_call_sent_size')]} {[l for l in d.text().splitlines() if 'sent_size' in l]}"); d.has("btn_call_panel_close") and d.tap("btn_call_panel_close")
if "threads" in os.environ.get("FILM", ""):           # which threads of each app work, over ten seconds
    def cpu(d): return {m[1]: float(m[2]) for m in re.finditer(r'^"([^"]+)".*? cpu=([\d.]+)ms', subprocess.run(["jcmd", str(d._pid("app")), "Thread.print"], capture_output=True, text=True).stdout, re.M)}
    c0 = {d.name: cpu(d) for d in (a, b)}; time.sleep(10); c1 = {d.name: cpu(d) for d in (a, b)}
    for d in (a, b): print(f"RESULT {d.name}'s threads, % of a core: " + ", ".join(f"{n} {v / 100:.0f}" for n, v in sorted(((n, v - c0[d.name].get(n, 0)) for n, v in c1[d.name].items()), key=lambda x: -x[1])[:9]))
if "keep" not in os.environ.get("FILM", ""):
    if in_call(a): a.tap("btn_call_leave")
    time.sleep(3)
    for d in (a, b): d.app_down(); d.node_down()
    s.node_down()
