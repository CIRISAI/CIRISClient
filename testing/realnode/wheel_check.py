"""wheel sha256 reference_wheel version [persist edge verify] : a server wheel for macOS arm64, before or after it is published. Compared from outside with a reference wheel,
installed into a fresh venv, imported on three Pythons, run once on a throwaway node-only home, stopped. The sign-in client id: only yes or no, never printed."""
import sys, subprocess, hashlib, re, os, shutil, zipfile, time, json, uuid, signal, urllib.request, socket
from pathlib import Path
HERE = Path(__file__).resolve().parent; R = Path(os.environ["REALNODE_ROOT"]).resolve(); R.mkdir(parents=True, exist_ok=True); W, SHA, REF = sys.argv[1:4]; VERSION = sys.argv[4]; EXP = sys.argv[5:8]; D = R / "relcheck"; bad = []
def sh(*c, **k): r = subprocess.run([str(x) for x in c], capture_output=True, text=True, errors="replace", **k); return (r.stdout + r.stderr).strip()
def ok(n, v, d=""): print(f"{'PASS' if v else 'FAIL'}  {n}{': ' + str(d) if d != '' else ''}", flush=True); (None if v else bad.append(n))
def names(w): return sh(HERE / "keychain_names.sh", w)
assert not D.exists(), f"{D} is there from before"; h = hashlib.sha256(open(W, "rb").read()).hexdigest(); ok("checksum", h == SHA, h)
if h != SHA: sys.exit(1)
D.mkdir(); (D / "home").mkdir(); p = None
try:
    def outside(w, n):
        z = zipfile.ZipFile(w); x = D / n; z.extractall(x); o = {}
        for f in sorted(x.rglob("*")):
            if f.is_file() and f.open("rb").read(4) in (b"\xcf\xfa\xed\xfe", b"\xca\xfe\xba\xbe"):
                l = sh("otool", "-l", f); o[str(f.relative_to(x))] = {"arch": sh("lipo", "-archs", f), "minos": re.findall(r"minos ([\d.]+)|version (\d+\.\d+)\n\s+sdk", l)[:1], "libs": sorted(re.sub(r" \(.*", "", y.strip()) for y in sh("otool", "-L", f).splitlines()[1:]), "signed": "valid on disk" in sh("codesign", "-v", "-v", f), "rpath": re.findall(r"path (\S+) \(offset", l), "size": f.stat().st_size // 10**6}
        files = {i.filename: i.file_size for i in z.infolist()}; gid = any(re.search(rb"\d{6,}-[a-z0-9]{16,}\.apps\.googleusercontent\.com", z.read(i)) for i in z.namelist() if i.endswith((".so", ".py", ".json", ".dylib"))); shutil.rmtree(x); return o, files, gid
    o, fl, gid = outside(W, "x"); r, rfl, rgid = outside(REF, "y"); tag = re.search(r"macosx_(\d+)_(\d+)_(\w+)\.whl", W); ok("wheel tag", tag and tag.group(3) == "arm64", tag and tag.group(0)); T = f"{tag.group(1)}.{tag.group(2)}"
    ok("the same binaries inside", list(o) == list(r), list(o))
    for f, v in o.items():
        q = r.get(f, {}); mn = next((a or b for a, b in v["minos"]), "?"); ok(f"{f} architecture", v["arch"] == "arm64", v["arch"]); ok(f"{f} minimum macOS agrees with the tag", mn.split(".")[:2] == T.split("."), f"binary {mn}, tag {T}; reference binary {next((a or b for a, b in q.get('minos', [])), '?')}")
        ok(f"{f} linked libraries as the reference", v["libs"] == q.get("libs"), f"{len(v['libs'])}" + ("" if v["libs"] == q.get("libs") else f"; only here {sorted(set(v['libs']) - set(q.get('libs', [])))}; missing here {sorted(set(q.get('libs', [])) - set(v['libs']))}")); ok(f"{f} no library from a build machine", not [l for l in v["libs"] + v["rpath"] if not l.startswith(("/usr/lib", "/System", "@rpath/ciris_server._native", "@rpath/_native", "@loader_path", "ciris", "_native"))], [l for l in v["libs"] + v["rpath"] if not l.startswith(("/usr/lib", "/System"))]); ok(f"{f} signature valid", v["signed"]); print(f"      size {v['size']} MB, reference {q.get('size')} MB")
    print("      files only here:", sorted(set(fl) - set(rfl))[:8], "only in the reference:", sorted(set(rfl) - set(fl))[:8]); print(f"INFO  Google client id built in: {'yes' if gid else 'no'} (reference: {'yes' if rgid else 'no'})")
    sh("python3.12", "-m", "venv", D / "v"); i = sh(D / "v/bin/pip", "install", "--no-cache-dir", W); ok("installs", "Successfully installed" in i, re.sub(r".*(Successfully installed.*)", r"\1", i, flags=re.S)[:300]); ok("pip check", "No broken" in sh(D / "v/bin/pip", "check"))
    sp = next((D / "v/lib").glob("python*/site-packages"))
    for py in ("python3.10", "python3.12", "python3.14"): x = sh(D / "v/bin/python" if py == "python3.12" else py, "-c", "import ciris_server as c; print(c.crate_version())", env={**os.environ, "PYTHONPATH": str(sp)}); ok(f"import on {py}", x == VERSION, x[-300:])
    B = D / "v/bin/ciris-server"; v = sh(B, "--version"); print("      --version:", v.replace("\n", " | ")[:600]); ok("version " + VERSION, VERSION in v)
    for n, e in zip(("persist", "edge", "verify"), EXP): m = re.search(n + r"\D{0,24}?v?(\d+\.\d+\.\d+)[^\s,;|]*", v, re.I); ok(f"{n} {e}", bool(m) and m.group(1) == e, m and m.group(0))
    print("      names", names("before")); K = f"realnode-rel-{uuid.uuid4().hex[:6]}"; env = {k: x for k, x in os.environ.items() if not k.startswith("CIRIS_")}; lg = open(D / "node.log", "wb"); t = time.monotonic()
    p = subprocess.Popen([str(B), "--home", str(D / "home"), "--key-id", K, "--listen", "127.0.0.1:4660", "--bootstrap", "none"], stdout=lg, stderr=subprocess.STDOUT, env=env, start_new_session=True); g = None
    while time.monotonic() - t < 60 and p.poll() is None and not g:
        try: g = json.loads(urllib.request.urlopen("http://127.0.0.1:4661/health", timeout=2).read())
        except Exception: time.sleep(.3)
    ok("a fresh node-only home answers /health", bool(g), f"{time.monotonic()-t:.1f}s"); g = g or {}; ok("health says " + VERSION, g.get("version") == VERSION, {k: g.get(k) for k in ("version", "mesh", "status")}); time.sleep(4); ok("still up after 4 s", p.poll() is None)
    L = re.sub(r"\x1b\[[0-9;]*m", "", (D / "node.log").read_text(errors="replace")); ok("no panic, no missing library in the log", not re.search(r"panicked|Library not loaded|image not found|Symbol not found", L), (re.findall(r".*(?:panicked|not loaded|not found).*", L)[:2] or ""))
    t = time.monotonic(); p.send_signal(signal.SIGTERM)
    try: rc = p.wait(40)
    except subprocess.TimeoutExpired: rc = None
    L2 = (D / "node.log").read_text(errors="replace"); done = "node stopped" in L2 and "serve marker cleared" in L2   # SIGTERM is re-raised after the teardown, so -15 is the clean end
    ok("stops cleanly, every teardown step done", rc in (0, -15) and done, f"exit {rc} after {time.monotonic()-t:.1f}s"); time.sleep(1); left = [x for x in sh("ps", "-axo", "pid=,command=").splitlines() if str(D) in x and "relcheck.py" not in x and "zsh" not in x]; ok("nothing keeps running", not left, left[:2] or "");
    def closed(q):
        with socket.socket() as s: return s.connect_ex(("127.0.0.1", q)) != 0
    ok("both ports closed", closed(4660) and closed(4661)); a = names("after"); new = a.split("new:")[1].split("gone:")[0].split(); gone = a.split("gone:")[1].split(); ok("keychain: only this node's own names are new, none gone", all(n.startswith(K) for n in new) and not gone, f"new {new}, gone {gone}")
    E = R / f"evidence/relcheck-{h[:8]}"; E.mkdir(parents=True, exist_ok=True); shutil.copy(D / "node.log", E)
finally:
    if p and p.poll() is None: p.kill(); p.wait()
    shutil.rmtree(D)
print(f"RESULT {'ALL PASS' if not bad else 'FAILED: ' + ', '.join(bad)}")
