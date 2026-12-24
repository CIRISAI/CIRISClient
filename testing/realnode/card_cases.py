"""leg ver base tp [filled] [record] [CSD-NNN[:case] ...]: every case the cards themselves say enough about, on a real node and the real app.
`ver` that starts with "agent" is an installed AI assistant instead: the same app on a device that has one, in a closed room (base is then not used).

`filled`: on a home with people, chats, notes and files in it (filled_home.py; made once per leg), and only the cases that need one of those.
That home and the assistant's are put back as they were before every run.
A case is run in the first of three rounds that can run it: a new home, a filled one, a device with the assistant. At the end the run is held
against what is known (testing/gate/case_results.json, and `cases:` in the cards' gaps): exit 1 when something is new. `record` writes it down.
One route at a time is answered by the case proxy the way the case says (no answer, a refusal, an answer held back);
everything else is the node's own. The expectation comes from the card and nowhere else (testing/gate/case_flows.py).
The pages before sign-in come last: each of their cases signs in for real and out again through the app. After them the page a
start passes through: each of its cases closes the app and starts it. No case leaves the app without an answer to GET /v1/identity
and to its health at once: it would take the node for gone and start one of its own.
Default: every CSD/5 card; `CSD-081:result=failed` is that one case. The homes stay, so a second run of the same leg skips the setup.
Evidence: cases.jsonl (frozen before the run), obs.jsonl (what was drawn), verdicts.jsonl, and the table printed last."""
from rig import *
from collections import Counter
from ciris_harness.case_proxy import CaseProxy, Control
from testing.gate import case_flows as cf, nav_map
import filled_home as fh

# never pressed here: it opens a sign-in page at an outside provider
SKIP = {"CSD-056 renew_result=unknown", "CSD-056 renew=done"}
leg, ver, base, tp = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4])
os.chdir(W)                                                     # the generator reads the cards from the repository's root
words = {"filled", "record"} & set(sys.argv[5:]); filled = "filled" in words; named = [x for x in sys.argv[5:] if x not in words]; only = {x.replace(":", " ", 1) for x in named if ":" in x}
ids = list(dict.fromkeys(x.split(":")[0] for x in named)) or list(json.loads((W / "packaging/csd5/cases.json").read_text())["counts"])
mode = "agent" if ver.startswith("agent") else "node"; kind = "filled" if filled else mode
if mode == "agent":
    closed_room(); a = WithAssistant(leg, "a", tp, ver); settle(a)
    if not fh.kept(leg).exists():
        a.node_up()
        if reopen(a) == "Setup" and a.setup() != 0: a.still("setup-failed"); a.app_down(); a.node_down(); raise SystemExit("the first run did not finish; nothing was judged")
        fh.keep(a)
    fh.put_back(a); a = WithAssistant(leg, "a", tp, ver); settle(a); a.node_up(); a.login(); fh.assistants_things(a)
elif filled:
    if not fh.kept(leg).exists(): fh.make(leg, ver, base, tp)
    fh.put_back(fh.device(leg, ver, base, tp)); a = fh.device(leg, ver, base, tp); settle(a); a.node_up(); a.login()
else:
    a = Dev(leg, "a", base, tp, ver=ver); settle(a)
    if reopen(a) == "Setup" and a.setup("new_id") != 0: raise SystemExit("the first run did not finish; nothing was judged")
    a.login(); close_all(a); a.node_up()
listen, control = base + 60, base + 61
never, beside, standing = [], {}, {}; px = cf.hold_passes(CaseProxy(a.url, listen, control), never, beside, standing).start(); px.proxy.handle_error = lambda *_: None   # an app that is closed breaks off what it asked
def start(): a.app_up(node_url=f"http://127.0.0.1:{listen}")
run_words = {"user": lambda: a.user, "password": lambda: PASSWORD, "session": a.login, "here": lambda: f"http://localhost:{listen}"}   # `here`: the same address, spelled the other way
try:
    reopen(a, node_url=f"http://127.0.0.1:{listen}"); a.login()
    frozen, own = cf.round_cases(kind, ids, lambda build: nav_map.hops_for(has_agent=build == "agent"))
    never += {tuple(n) for c in frozen for n in c["never"] or []}; beside.update({c["case_id"]: c["armed"]["beside"] for c in frozen if c["derivable"] and c["armed"].get("beside")})
    slow = {c["case_id"] for c in frozen if c["case_id"] in own - only and (c["check"]["probes"][-1]["act"].get("takes") or {}).get("most", 0) > 300}
    if slow: a.say(f"left out, for the minutes they take (named as CSD-NNN:case they run): {', '.join(sorted(slow))}")
    cases, digest = [c for c in frozen if c["case_id"] in own - SKIP - slow and (c["case_id"] in only or c["unit_id"] not in {x.split()[0] for x in only})], cf.write_frozen(frozen, a.ev / "cases.jsonl")
    kept = {c["case_id"] for c in cases}; kept |= {c["same_run_as"] for c in cases if c["same_run_as"]}
    a.say(f"{len(frozen)} cases on {len(ids)} cards, {len(cases)} derivable, {sum(not c['same_run_as'] for c in cases)} runs")
    t0 = time.monotonic()
    cf.drive([c for c in frozen if c["case_id"] in kept], digest, cf.Live(a.d, Control(f"http://127.0.0.1:{control}"), ids=fh.ids_of(a), sign_in=lambda: sign_in_again(a), close=a.app_down, start=start, words=run_words, standing=standing), a.ev / "obs.jsonl",
             {"platform": "desktop", "artifact": Path(JAR).name, "node_version": (http("GET", a.url + "/health")[1] or {}).get("version", ""), "stale_cards": []}, log=lambda s: print(s, flush=True))
    a.say(f"driven in {time.monotonic() - t0:.0f} s")
    _, seen = cf.read_observations(a.ev / "obs.jsonl", digest)
    res = [r for r in cf.score(frozen, seen) if r.case_id in kept]
    with open(a.ev / "verdicts.jsonl", "w") as f:
        for r in res: f.write(json.dumps({"case": r.case_id, "verdict": r.verdict, "lines": r.lines}) + "\n")
    for r in res:
        if r.verdict != "pass": print("\n".join(l[:700] for l in r.lines))
    for c in ids:
        n = Counter(r.verdict for r in res if r.case_id.startswith(c + " "))
        if n: print(c, dict(n))
    a.say(f"total {dict(Counter(r.verdict for r in res))}")
    known, record = cf.gap_cases(), cf.read_record(); problems, notes = cf.judge(kind, res, known, record)
    for l in problems + notes: print(l[:500])
    a.say(f"against what is known: {len(problems)} new, {len(notes)} right for the first time, {sum(r.verdict == 'FAIL' and r.case_id in known for r in res)} known to be wrong")
    if "record" in words: cf.RECORD.write_text(json.dumps(cf.recorded(kind, res, known, record), indent=1, ensure_ascii=False) + "\n"); a.say(f"recorded in {cf.RECORD}")
finally:
    px.stop()
    a.app_down(); a.node_down()
sys.exit(bool(problems) and "record" not in words)
