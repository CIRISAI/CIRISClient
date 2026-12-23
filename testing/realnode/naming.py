"""Shared by the scripts about the name in setup: filled_name.py, name_taken.py, erase_ids.py. Arguments of each: ver base tp."""
from rig import *; import cycle
ver, base, tp = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]); A, B = "First Example", "Second Example"; F = "input_setup_you_name"; LINE = "txt_setup_you_name_before"
a = Dev(Path(sys.argv[0]).stem.replace("_", ""), "a", base, tp, ver=ver)
def el(t): r = a.has(re.escape(t)); return r[0] if r else None
def field(): e = el(F); l = el(LINE); return (e.text if e else None), (l.text if l else None)
def names(tag, *w):
    o = subprocess.run(["java", str(HERE / "java/Names.java"), str(a.home), *w], capture_output=True, text=True).stdout.strip(); hits = []
    for r_ in (a.home, a.dir / "jhome"):
        for p in r_.rglob("*"):
            if not p.is_file(): continue
            b_ = p.read_bytes().lower(); n = [x for x in w if x.lower().encode() in b_ or x.lower().replace(" ", "-") in p.name.lower() or x.lower().replace(" ", "-").encode() in b_]
            if n: hits.append(f"{p.relative_to(a.dir)}~{n}")
    a.say(f"{tag}: {o[:900]} | files with the name: {hits[:14] or 'none'}"); return hits
def fill(name, tag):
    """The wizard, name=None leaves the field as it is. Returns done, first refused item's words."""
    until("wizard", lambda: a.has("step_setup_you__next.you") or a.has("btn_setup_you_local"), 60); time.sleep(2)
    if a.has("btn_setup_you_local"): a.tap("btn_setup_you_local"); time.sleep(1)
    a.say(f"{tag}: the field as it opens: {field()}"); a.still(f"{tag}-1-opens")
    for x in (name if isinstance(name, list) else [name] if name is not None else []):
        a.d.input(F, x, verify=False); time.sleep(.8); a.say(f"{tag}: typed {x!r}: {field()}"); a.still(f"{tag}-1-typed-{len(x)}")
    a.tap("opt_setup_you_age.adult")
    for t, v in (("username", a.user), ("password", PASSWORD), ("confirm", PASSWORD)): a.d.input(f"input_setup_you_{t}", v)
    a.say(f"{tag}: before going on: {field()}"); return apply(tag)
def apply(tag):
    mark = (a.dir / "app.log").stat().st_size
    for st in ("you", "secure", "private", "review"):
        if a.has(f"step_setup_{st}__next.{st}"): a.tap(f"step_setup_{st}__next.{st}", 60); time.sleep(1.2)
        elif st != "review": until(st, lambda: a.has(r"step_setup_\w+__next\..*"), 10, soft=True)
    t = time.monotonic(); ok = False; words = None
    while time.monotonic() - t < 60:
        if a.has("destination_chats"): ok = True; break
        if a.has(r"row_setup_apply__act\..*"): time.sleep(1.5); a.still(f"{tag}-3-refused"); words = [(e.test_tag, e.text) for e in a.d.tree() if e.text and not e.test_tag.startswith(("btn_nav", "row_setup_review"))]; break
        time.sleep(.5)
    f = (a.dir / "app.log").open("rb"); f.seek(mark); L = [re.sub(r"\x1b\[[0-9;]*m", "", x)[:420] for x in f.read().decode(errors="replace").splitlines()]; K = [x for x in L if re.search(r"\[ORDER\]|alias_held|claimRemote\]|claim-remote", x)]; a.keep(f"{tag}-log", K)
    a.still(f"{tag}-4-end"); a.token = None; a.login() if ok else None; own = (http("GET", a.url + "/v1/setup/owned-nodes", a.token)[1] or {}).get("owner"); a.say(f"{tag}: reached the app={ok} in {time.monotonic()-t:.0f}s; alias_held={any('alias_held' in x for x in K)}; claims sent={sum('claimRemote] POST' in x for x in K)}; owner={own}")
    if words: a.say(f"{tag}: REFUSED, the person reads: " + " | ".join(f"{k}={v}" for k, v in words)[:2600]); print("\n".join("   log " + x[:330] for x in K if "alias_held" in x or "claim" in x.lower()))
    return ok, own, words
def over(tag, kind="start"):
    until("shell", lambda: a.has("destination_chats"), 40); cycle.act(a, kind, tag); until("wizard", lambda: a.has("step_setup_you__next.you") or a.has("btn_setup_you_local"), 60)
