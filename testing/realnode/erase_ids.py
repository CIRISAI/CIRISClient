"""ver base tp : which keychain id files a node-only home has after setup, after Start over (same name, same CIRIS ID?) and after Erase everything."""
from naming import *
ids = lambda: sorted(str(x.relative_to(a.home)) for x in a.home.rglob("*wrapper_id*"))
settle(a); reopen(a); ok, id0, _ = fill(A, "r0"); a.say(f"IDS after setup {ids()}"); over("r1"); a.say(f"IDS after Start over {ids()}"); ok, id1, _ = fill(None, "r1"); a.say(f"RESULT Start over: same ID={ok and id1 == id0}; ids {ids()}")
over("r2", "erase"); a.say(f"IDS after Erase everything {ids()} (new ones may be made at once by the restarted node)"); names("r2", A); ok, id2, _ = fill(A, "r2"); a.say(f"RESULT Erase: setup again={ok}, another ID={id2 != id0}; ids {ids()}"); close_all(a)
