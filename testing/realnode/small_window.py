"""smallwin.py ver base tp height : the Start over and Erase confirms in a small window: is every line and both buttons reachable by scrolling. Presses only Cancel."""
from rig import *; import cycle
ver, base, tp, H = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), int(sys.argv[4]); os.environ.update(WIN_W="1000", WIN_H="800", WIN_MAIN="ai.ciris.desktop.MainKt"); (R / "classes").mkdir(exist_ok=True); subprocess.run(["javac", "-d", str(R / "classes"), str(HERE / "java/Win.java")], check=True); a = Dev(f"wn{H}", "a", base, tp, ver=ver); settle(a); reopen(a); assert a.setup("new_id") == 0; close_all(a); os.environ["WIN_H"] = str(H); reopen(a); time.sleep(3); a.say(f"window now {H} high")
for kind, tag, pat in (("start over", "btn_reset_account", r"btn_reset_(confirm|cancel)"), ("erase", "btn_wipe_signing_key", r"btn_(wipe_key|erase|wipe)_(confirm|cancel)")):
    cycle.to_data(a); a.d.scroll_to(tag) if not a.has(tag) else None; a.tap(tag); time.sleep(1.5); k = kind.replace(" ", "")
    a.still(f"{k}-0-opens"); print("\n".join(l[:300] for l in a.text().splitlines() if re.match(r"(sheet|reset_|wipe_|btn_reset|btn_wipe|btn_erase|txt_reset|txt_wipe)", l))); bs = [e.test_tag for e in a.has(pat)]; a.say(f"{kind}: buttons in the tree {bs}")
    for t in sorted(bs, key=lambda x: "cancel" in x):
        for i in range(14):
            e = next((x for x in a.has(re.escape(t))), None); hit = e and e.width > 0 and e.y - 110 > 0 and e.y - 110 + e.height <= H - 28
            if hit: break
            try: a.d.scroll_to(t, "down", 200)
            except DriverError as x: a.say(f"scroll: {str(x)[:140]}"); break
            time.sleep(.4)
        a.still(f"{k}-{t[-7:]}"); a.say(f"{kind}: {t} reachable={bool(hit)} at {(e.x, e.y, e.width, e.height) if e else None} in a window {H} high")
    c = next(t for t in bs if "cancel" in t); a.tap(c); time.sleep(1); a.say(f"{kind}: Cancel closes it={not a.has(pat)}")
close_all(a)
