"""sign_in_ways.py <leg> <ver> <base port> <round file>: one device with an owner who has two made-up provider sign-ins and no password, for the app's
own card of the ways to sign in (CSD-154): `WaysToSignInOnARealNodeTest` reads the round file, draws the card and presses it. The two sign-ins are
written into this throwaway home while its node is stopped, because a real one needs a real account; nobody can sign in with them. The node stands
until the test has written <round file>.done, or for 40 minutes. The round file holds sessions of this node: keep it in the scratch folder."""
import sqlite3
from legs import *
leg, ver, base, out = sys.argv[1], sys.argv[2], int(sys.argv[3]), Path(sys.argv[4]).resolve(); done = Path(f"{out}.done"); a = Dev(leg, "a", base, ver=ver)
def links(day, *who): return [{"provider": p, "external_id": f"made-up-{p}", "email": mail, "linked_at": day, "signin": True} for p, mail in who]
def two_ways(home):
    """Into the owner's row of whichever database of this home has it."""
    ways = links("2026-12-25T10:00:00Z", ("google", "someone@example.com"), ("apple", None)); hit = 0
    for db in sorted(p for p in home.rglob("*") if p.is_file() and p.open("rb").read(15) == b"SQLite format 3"):
        c = sqlite3.connect(db)
        try:
            if not c.execute("SELECT 1 FROM sqlite_master WHERE name='cirislens_wa_cert'").fetchone(): continue
            hit += c.execute("UPDATE cirislens_wa_cert SET oauth_provider='google', oauth_external_id='made-up-google', oauth_links=? WHERE role='root'", (json.dumps(ways),)).rowcount; c.commit()
        finally: c.close()
    return hit
try:
    for f in (out, done): f.unlink(missing_ok=True)
    a.node_up(); a.claim_cli(announce=False); a.node_down(); n = two_ways(a.home); a.say(f"two made-up sign-ins in {n} row(s)"); assert n == 1, "the owner's row"
    a.node_up(); other = a.login_cli(); a.login_cli(); words = (a.api("GET", "/v1/federation/conformance")[1] or {}); words = words.get("data", words).get("features") or []
    st, l = a.api("GET", "/v1/auth/oauth/links"); a.keep("links", l); a.say(f"links {st}; features {[w for w in words if w.startswith('auth:')]}")
    out.touch(mode=0o600); out.write_text(json.dumps({"url": a.url, "token": a.token, "other": other, "list": "auth:own-sign-ins" in words})); a.say("the round stands")
    until("the app's part", done.exists, 2400, 2); a.say(f"RESULT the app's part: {done.read_text()}")
finally:
    a.node_down(); out.unlink(missing_ok=True)
