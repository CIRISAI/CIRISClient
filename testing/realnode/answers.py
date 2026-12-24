"""leg ver base tp [filled]: what the server really answers on every route the cards read. For whoever writes a card, or an overlay for its cases.

Asked as the owner, over the routes the cards name (`via:`) and those the client's own code calls. A route with an object in it is asked with a real one
where the home has one; a stream, which never ends, is not asked. `ver` and `filled` as in card_cases.py. Evidence: answers.json {route: [status, body]};
long lists keep three rows."""
from rig import *
from testing.gate import case_flows as cf
sys.path.insert(0, str(W / "packaging"))
leg, ver, base, tp = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4]); os.chdir(W)

def routes():
    out = set()
    for f in sorted((W / "FSD/CSD").glob("CSD-*.md")): out |= set(re.findall(r'verb:\s*GET,\s*path:\s*"?(/v1/[^"\s,}]*(?:\{\w+\}[^"\s,}]*)*)', f.read_text()))
    api = "\n".join(p.read_text(errors="replace") for p in (W / "client/shared/src/commonMain/kotlin").rglob("*.kt"))
    return sorted(r for r in out | {r.split("?")[0].rstrip("/") for r in re.findall(r'"(?:\$\w+|\$\{[^}]*\})?(/v1/[\w/.\-]+)(?:\?[^"]*)?"', api)} if not re.search(r"/(events|[\w\-]*stream)$", r))
def short(x, n=3):
    if isinstance(x, list): return [short(i) for i in x[:n]] + ([f"… {len(x) - n} more"] if len(x) > n else [])
    if isinstance(x, dict): return {k: short(v) for k, v in list(x.items())[:60]}
    return x[:300] + "…" if isinstance(x, str) and len(x) > 300 else x

if ver.startswith("agent"):
    closed_room(); a = WithAssistant(leg, "a", tp, ver); settle(a); a.node_up()
    if reopen(a) == "Setup" and a.setup() != 0: raise SystemExit("the first run did not finish")
    a.login(); a.app_down()
else:
    import filled_home as fh
    if "filled" in sys.argv[5:]:
        if not fh.made(leg).exists(): fh.make(leg, ver, base, tp)
        a = fh.put_back(leg, ver, base, tp)
    else:
        a = Dev(leg, "a", base, tp, ver=ver); settle(a)
        if reopen(a) == "Setup" and a.setup("new_id") != 0: raise SystemExit("the first run did not finish")
        a.login(); close_all(a)
    settle(a); a.node_up(); a.login()
try:
    real, got = {}, {}
    def learn(route, x):
        """Ids seen in the answers, by the name a route's `{…}` may have."""
        if isinstance(x, dict):
            for k, v in x.items():
                if isinstance(v, str) and v and (k.endswith("_id") or k in ("id", "name", "key", "key_id")): real.setdefault(k, v); real.setdefault((route, k), v)
                learn(route, v)
        elif isinstance(x, list): [learn(route, i) for i in x[:3]]
    def ask(path):
        """The assistant allows so many requests a minute: a 429 is waited out."""
        for _ in range(20):
            st, body = a.api("GET", path, timeout=30)
            if st != 429: break
            time.sleep(5)
        return st, body
    plain = [r for r in routes() if "{" not in r]
    for r in plain:
        st, body = ask(r); got[r] = [st, short(body)]; learn(r, body)
    for r in routes():
        if "{" not in r: continue
        head = r.split("/{")[0]; p = re.sub(r"\{(\w+)\}", lambda m: str(real.get((head, m.group(1))) or real.get((head, "id")) or real.get(m.group(1)) or real.get(m.group(1).split("_")[0] + "_id") or "none"), r)
        st, body = ask(p); got[r] = [st, short(body), p]
    a.keep("answers", got); a.say(f"{len(got)} routes asked: {dict(sorted(__import__('collections').Counter(v[0] for v in got.values()).items()))}")
finally:
    a.node_down()
