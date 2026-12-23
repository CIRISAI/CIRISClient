"""leg ver base tp: two real refusals of a claim. p: the PIN file holds a wrong PIN. o: the device got an owner while the wizard was open."""
from rig import *
leg, ver, base, tp = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4])
def said(d, tag):
    time.sleep(3); d.still(tag); print("\n".join(l[:330] for l in d.text().splitlines())); d.keep(tag + "-tail", [l[-600:] for l in (d.dir / "app.log").read_text(errors="replace").splitlines() if re.search(r"laim", l)][-25:])
for name in sys.argv[5:] or ["p", "o"]:
    d = Dev(leg, name, base, tp, ver=ver); settle(d); w = reopen(d); d.say(f"case {name}: app on {w}")
    if name == "p":
        f = d.home / "claim_pin"; real = f.read_text(); d.keep("pin-file", {"length": len(real.strip()), "digits": real.strip().isdigit()})
        f.write_text("".join("0" if c != "0" else "1" for c in real.strip()) + ("\n" if real.endswith("\n") else ""))
        d.setup(timeout=60); said(d, "wrong-pin"); f.write_text(real) if f.exists() else None
        for t in d.has(r"row_setup_apply__act\..*"): d.say("offers " + t.test_tag + " " + str(t.text))
        if d.has("row_setup_apply__act.claim"): d.tap("row_setup_apply__act.claim"); time.sleep(15); said(d, "wrong-pin-then-right"); d.say(f"right PIN and Try again -> {d.d.screen()}")
    else:
        d.claim_cli(); d.setup(timeout=60); said(d, "already-owned"); d.say(f"claimed elsewhere -> {d.d.screen()}")
    close_all(d)
