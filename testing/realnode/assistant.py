"""One desktop start of the AI assistant as a person gets it: setup on the mock model, an answer, a note, quit, and the same home again. Called by assistant.sh.
In a sandbox that allows connections within this computer only. It never answers a question of macOS: it says which call asked, and ends."""
from rig import *
LEG = os.environ["LEG"]; VA = os.environ["VA"]; KEPT = os.environ.get("KEPT") == "1"; OWNER = os.environ.get("OWNER_AT_THE_MAC") == "yes"; a = Dev(LEG, "a", 4242, 9250, ver="new"); a.user = "agentowner"; TRIG = a.dir / "close-window"; HOME = a.home; WORK = a.dir / "cwd"; WORK.mkdir(exist_ok=True)
def mine(): return [l for l in subprocess.run(["ps", "-axo", "pid=,command="], capture_output=True, text=True).stdout.splitlines() if (f"{R}/{VA}/" in l or f"/run/{LEG}/" in l) and "assistant.py" not in l and "sandbox-exec" not in l and "zsh -c" not in l]
def env():
    e = {k: v for k, v in os.environ.items() if not k.startswith(("CIRIS_", "HARNESS_", "GITHUB_", "PYTHON"))}
    e.update(CIRIS_HOME=str(HOME), CIRIS_AGENT_ID=a.c["label"], CIRIS_MOCK_LLM="true", CIRIS_TRACE_RUN_KIND="qa", CIRIS_TEST_MODE="true", CIRIS_TEST_PORT="9250", JAVA_TOOL_OPTIONS=f"-Djava.net.preferIPv4Stack=true -javaagent:{R}/quit.jar={TRIG}", PATH=f"{R}/{VA}/bin:{e['PATH']}"); return e
def start(tag):
    T_START[0] = time.time()
    for p in (8080, 4242, 4243, 9250): until(f"port {p} free", lambda: port_free(p), 60)
    log = open(a.dir / f"{tag}.log", "wb"); t = time.monotonic(); p = subprocess.Popen(["sandbox-exec", "-f", str(HERE / "java/local.sb"), "ciris-agent"], stdout=log, stderr=subprocess.STDOUT, env=env(), cwd=WORK, start_new_session=True); w = lambda: f"{time.monotonic()-t:.1f}s"
    n = until("node", lambda: http("GET", "http://127.0.0.1:4243/health", timeout=2)[0] == 200 or p.poll() is not None, 1200 if OWNER else 180, .3, soft=True); a.say(f"{tag}: node answers {w()} (launcher alive={p.poll() is None})")
    if not n or p.poll() is not None: raise SystemExit("NODE NOT UP: ending the run")
    until("window", lambda: (a.d.health() or True), 150, .3); a.say(f"{tag}: app window {w()}"); a.d.answers_router_question = False
    s = until("first screen", lambda: a.d.screen() if a.d.screen() not in ("Startup", "", "unknown") else None, 180, .3, soft=True); a.say(f"{tag}: first screen {s} {w()}"); a.still(f"{tag}-first"); return p, t
def quit_(p, tag):
    t = time.monotonic(); TRIG.write_text("x"); e = until("exit", lambda: p.poll() is not None, 150, .3, soft=True); a.say(f"{tag}: window closed; launcher ended={bool(e)} rc={p.poll()} after {time.monotonic()-t:.1f}s"); time.sleep(3); m = mine(); a.say(f"{tag}: still running: {[x[:160] for x in m] or 'nothing'}; ports still held {[q for q in (8080,4242,4243,9250) if not port_free(q)]}"); return m
def chat(tag, text, want, secs=120):
    a.tap("destination_chats"); f = until("assistant row", lambda: a.has(r"btn_community_chats_open_agent.*"), 40, soft=True)
    if not f: a.still(f"{tag}-no-assistant"); a.say(f"{tag}: NO ASSISTANT ROW " + " | ".join(e.test_tag for e in a.d.tree())[:900]); return False
    a.tap(f[0].test_tag); until("input", lambda: a.has("input_message"), 40); time.sleep(3); a.still(f"{tag}-0-open"); a.d.input("input_message", text); a.tap("btn_send"); t = time.monotonic()
    g = until("answer", lambda: [e for e in a.d.tree() if want in (e.text or "") and "$speak" not in (e.text or "") and e.test_tag != "input_message"], secs, .5, soft=True); time.sleep(1.5); a.still(f"{tag}-1-answer"); a.say(f"{tag}: '{text}' answered={bool(g)} after {time.monotonic()-t:.1f}s {[(e.test_tag[:40], (e.text or '')[:160]) for e in (g or [])][:3]}"); return bool(g)
def versions(tag):
    h = http("GET", "http://127.0.0.1:4243/health")[1]; g = http("GET", "http://127.0.0.1:8080/v1/system/health")[1]; d = g.get("data", g); a.say(f"{tag}: node {h.get('version')} mesh={h.get('mesh')}; agent {d.get('version')} status={d.get('status')} state={d.get('cognitive_state')}; app {a.d.health()}")
def owner(): a.token = None; a.login(); o = (a.api("GET", "/v1/setup/owned-nodes")[1] or {}).get("owner"); return o
def notes(): return json.dumps(a.api("GET", "/v1/notes")[1])
import threading
SA0 = subprocess.run(["pgrep","-x","SecurityAgent"],capture_output=True,text=True).stdout.split()
CALLS = ("SecItemCopyMatching", "SecKeyCopyAttributes", "SecKeyCreateDecryptedData", "SecKeyCreateDecryptedDataWithParameters", "SecKeyCreateEncryptedData", "SecKeyCreateEncryptedDataWithParameters", "SecKeyCreateRandomKey", "SecItemAdd", "SecItemUpdate")
def blocked():
    """The call from the server's library into macOS that waits for an answer now, with the library's own frames."""
    for l in mine():
        if "main.py" not in l: continue
        o = subprocess.run(["sample", l.split()[0], "1", "-mayDie"], capture_output=True, text=True).stdout.splitlines()
        for k, x in enumerate(o):
            c = next((c for c in CALLS if c + "  (in Security)" in x), None)
            n = re.search(r"(\d+) " + (c or "-"), x)
            if c and n and int(n.group(1)) > 400 and "_native" in o[k - 1] and any("ClientSession" in y or "mach_msg" in y for y in o[k:k + 14]): return c, [re.sub(r"^[ +!:|]*", "", y)[:140] for y in o[max(0, k - 10):k + 9]], o
    return None
def end(why):
    a.say(why); [os.kill(int(l.split()[0]), signal.SIGKILL) for l in mine()]; time.sleep(1); print("closed; left", len(mine()), flush=True); os._exit(9)
T_START = [0.0]
def says():
    """What the program says about waiting for macOS, in the terminal and in the home's logs (this start's lines only)."""
    o = {}
    for w, fs in (("terminal", [a.dir / f"{f}.log" for f in ("start1", "start2")]), ("logs", sorted(HOME.glob("logs/*.log")))):
        for f in fs:
            if f.exists() and not f.is_symlink() and f.stat().st_mtime > T_START[0]:
                for x in f.read_text(errors="replace").splitlines():
                    if re.search("MACOS IS WAITING FOR AN ANSWER|asking the keychain for a key", x): o.setdefault(f"{w} {f.name}", []).append(re.sub(r"\x1b\[[0-9;]*m", "", x)[:420])
    return {k: v[-2:] for k, v in o.items()}
asked = []
def guard():
    n = 0; T = time.monotonic(); last = None
    while True:
        time.sleep(.3); n += 1; sa = subprocess.run(["pgrep", "-x", "SecurityAgent"], capture_output=True, text=True).stdout.split(); new = [x for x in sa if x not in SA0]
        if new or n % 12 == 0:
            b = blocked()
            if OWNER and b:
                if (b[0], b[1][8] if len(b[1]) > 8 else "") not in asked: asked.append((b[0], b[1][8] if len(b[1]) > 8 else "")); a.keep(f"prompt-stack-{len(asked)}", b[2]); a.say(f"QUESTION {len(asked)} FOR THE OWNER, by {b[0]}; the program says {says() or 'nothing yet'}; waiting, nothing is pressed")
                continue
            if b and (new or last == b[0]): time.sleep(12); a.say(f"the program says while it waits: {says() or 'NOTHING'}"); a.keep("prompt-stack", b[2]); end(f"PROMPT: macOS is asked by {b[0]}; new SecurityAgent={bool(new)}; frames: " + " <- ".join(reversed(b[1])))
            if new and not b and not OWNER: time.sleep(3); b = blocked(); a.keep("prompt-stack", b[2] if b else []); end(f"PROMPT: a new SecurityAgent and {'call ' + b[0] if b else 'NO blocked call of mine found: perhaps not from this run'}")
            last = b[0] if b else None
threading.Thread(target=guard, daemon=True).start()
p = None
try:
    ids = lambda: sorted(str(x.relative_to(HOME)) for x in HOME.rglob("*wrapper_id*")); a.say(f"id files before: {ids()}")
    if KEPT:
        m, note, own = json.loads((a.dir / "made.json").read_text())
    else:
        m = f"The assistant speaks {uuid.uuid4().hex[:5]}"; note = f"A note to myself {uuid.uuid4().hex[:5]}"
        p, t = start("start1"); versions("start1"); rec = a.ev / "setup.json"
        e = {**os.environ, "HARNESS_MODEL": "mock:llm", "PYTHONPATH": str(W)}; r = subprocess.run([str(HARN), "run", "new_id_with_agent", "--mode", "agent", "--test-url", "http://127.0.0.1:9250", "--node-url", "http://127.0.0.1:4243", "--agent-url", "http://127.0.0.1:8080", "--username", a.user, "--password", PASSWORD, "--text", "model=mock:llm", "--text", "api_key=mock", "--text", "base_url=http://127.0.0.1:9/v1", "--record", str(rec), "--timeout", "120", "--no-display-name"], cwd=W, capture_output=True, text=True, timeout=600, env=e); (a.ev / "setup.txt").write_text(r.stdout + r.stderr); a.say(f"setup rc={r.returncode}: {(r.stdout + r.stderr).strip()[-900:]}"); a.still("setup-1-after-harness")
        q = until("the router question or the shell", lambda: a.has("btn_direct_connect_not_now") or a.has("destination_chats"), 90, .4, soft=True)
        if a.has("btn_direct_connect_not_now"): a.still("setup-2-router-question"); a.d.click("btn_direct_connect_not_now"); a.say("router question: Not now")
        ok = until("shell", lambda: a.has("destination_chats"), 90, .4, soft=True); time.sleep(3); a.still("setup-3-end"); a.say(f"setup ends in the app={bool(ok)} [{a.d.screen()}] {time.monotonic()-t:.0f}s after the start")
        if not ok: print(a.text()[:3000]); raise SystemExit("setup did not end in the app")
        own = owner(); pm = a.api("GET", "/v1/self/network/port-mapping")[1] or {}; a.say(f"owner {own}; router: enabled={pm.get('enabled')} asked={pm.get('asked')}"); versions("after setup")
        c1 = chat("chat1", f"$speak {m}", m); a.tap("destination_chats"); time.sleep(3); a.still("chats1"); a.tap(a.has(r"btn_community_chats_open_note.*")[0].test_tag); until("note", lambda: a.has("input_note"), 30); a.d.input("input_note", note); a.tap("btn_note_save"); time.sleep(4); a.still("note1"); a.say(f"note on screen={any(note in (x.text or '') for x in a.d.tree())}, at the node={note in notes()}")
        (a.dir / "made.json").write_text(json.dumps([m, note, own])); left = quit_(p, "quit1")
        if left: raise SystemExit("something kept running")
        a.say(f"id files after the first round: {ids()}")
    p, t = start("start2"); versions("start2")
    if a.d.screen() == "Login": a.say(f"signed in -> {signin(a)} {time.monotonic()-t:.1f}s after the start")
    until("shell", lambda: a.has("destination_chats"), 60); o2 = owner(); a.say(f"same CIRIS ID={bool(own) and o2 == own}; router asked again={bool(a.has('btn_direct_connect_not_now'))}")
    a.tap("destination_chats"); time.sleep(4); a.still("chats2"); f = a.has(r"btn_community_chats_open_agent.*"); a.say(f"assistant's row there={bool(f)}")
    if f: a.tap(f[0].test_tag); u = until("old answer", lambda: [x for x in a.d.tree() if m in (x.text or "")], 40, soft=True); a.still("assistant2-old"); a.say(f"the old answer is there={bool(u)}")
    m2 = m + " again"; chat("chat2", f"$speak {m2}", m2); a.tap("destination_chats"); time.sleep(2); a.tap(a.has(r"btn_community_chats_open_note.*")[0].test_tag); time.sleep(4); a.still("note2"); a.say(f"the note is there (the node's answer; the picture shows the screen)={note in notes()}")
    a.say(f"id files at the end: {ids()}; questions for the owner {len(asked)}")
    a.tap("destination_more"); time.sleep(2); a.tap("nav_more_device"); time.sleep(3); a.say("the app says: " + " | ".join(f"{x.test_tag}={x.text}" for x in a.d.tree() if x.text and re.search(r"version|v?\d+\.\d+\.\d+", x.test_tag + x.text))[:500]); a.still("device2"); quit_(p, "quit2")
finally:
    for f in ("start1", "start2"):
        g = a.dir / f"{f}.log"
        if g.exists():
            x = re.sub(r"\x1b\[[0-9;]*m", "", g.read_text(errors="replace")).splitlines(); a.keep(f"storage-{f}", [y[:420] for y in x if "ciris_keyring" in y]); al = [m.group(1) for y in x if "KEYCHAIN FALLBACK" in y and (m := re.search(r"alias=(\S+)", y))]; a.say(f"{f}: KEYCHAIN FALLBACK for {sorted(set(al))}; ciris-persist-secrets among them={'ciris-persist-secrets' in al}"); (a.ev / f"{f}.log").write_bytes(g.read_bytes())
    for l in mine():
        try: os.kill(int(l.split()[0]), signal.SIGTERM)
        except OSError: pass
    time.sleep(8)
    for l in mine():
        try: os.kill(int(l.split()[0]), signal.SIGKILL)
        except OSError: pass
    print("closed; left", len(mine()))
