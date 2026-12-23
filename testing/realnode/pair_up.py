"""leg verA verB portbase tpbase: a relay node (S) and two set-up apps (a, b)"""
from legs import *
def pair(leg, va="new", vb="new", base=4620, tp=9210, vs=None, setup=True):
    s = Dev(leg, "s", base, ver=vs or va)
    if not s.listen_pid(): s.node_up(); (s.login_cli() if s.c.get("person") else s.claim_cli())
    a = Dev(leg, "a", base + 4, tp, ver=va, dial=[f"127.0.0.1:{base}"]); b = Dev(leg, "b", base + 8, tp + 1, ver=vb, dial=[f"127.0.0.1:{base}"])
    if setup:
        for d in (a, b):
            if d._pid("app"): d.login(); continue
            settle(d); w = reopen(d)
            if w == "Setup":
                rc = d.setup("new_id"); assert rc == 0
            d.login()
    return s, a, b
if __name__ == "__main__":
    s, a, b = pair(sys.argv[1], sys.argv[2], sys.argv[3], int(sys.argv[4]), int(sys.argv[5]))
    for d in (s, a, b): health(d, "up")
    time.sleep(5); c = code_of(b); print({k: (v if k != "code" else v[:40]) for k, v in c.items()}); print(reads(a, "reads0")); a.tap("destination_people"); time.sleep(2); print(a.text())
