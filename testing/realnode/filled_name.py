"""ver base tp : after Start over the earlier name is filled in. Untouched, the app reopened in between, changed and typed in capitals, Erase everything, and two people in turn."""
from naming import *
settle(a); reopen(a); ok, id0, _ = fill(A, "c0"); assert ok, "first setup"; names("c0 after the first setup", A)
cycle.to_data(a); a.still("c1-data-page"); a.say("the Data page says: " + " | ".join(f"{e.text}" for e in a.d.tree() if e.test_tag.startswith(("txt_data_start", "txt_data_erase", "txt_data_over")) and e.text)[:900])
over("c1"); ok, id1, _ = fill(None, "c1"); a.say(f"RESULT 1 untouched: same ID={ok and id1 == id0}")
over("c2"); a.say(f"c2 before closing: {field()}"); close_all(a); reopen(a); ok, id2, _ = fill(None, "c2"); a.say(f"RESULT 2 app reopened in between: same ID={ok and id2 == id0}")
over("c3"); ok, id3, _ = fill([A + "x", "Someone Else", "", A.upper().replace(" ", "  ")], "c3"); a.say(f"RESULT 3 other capitals, double space: same ID={ok and id3 == id0}")
over("c4", "erase"); time.sleep(3); names("c4 after Erase everything", A); shown = [e.test_tag for e in a.d.tree() if A.lower() in (e.text or "").lower() and "username" not in e.test_tag]; a.say(f"RESULT 4 field and line {field()}; old name on the screen: {shown or 'no'}"); a.still("c4-erased")
ok, id5, _ = fill(A, "c5a"); a.say(f"after Erase the same name gives another ID={ok and id5 != id0}")
over("c5a"); ok, idb, _ = fill(B, "c5b"); a.say(f"the second after the first name: another ID={ok and idb != id5}")
over("c5b"); a.say(f"RESULT 5 filled in for the third setup: {field()}"); ok, idx, words = fill(A, "c5c"); a.say(f"RESULT 5 the first name typed again: went on={ok}, owner={idx}, is it the first name's old ID={idx == id5}, the second's={idx == idb}")
if words:
    a.say("the way out: back to the name, the second typed"); b_ = [e.test_tag for e in a.d.tree() if e.test_tag.startswith("btn_setup") or "__change" in e.test_tag or "__back" in e.test_tag or "step_setup" in e.test_tag or "row_setup_apply__act" in e.test_tag]; a.say(f"what can be pressed: {b_}")
    c = a.has(r".*change.*name.*|.*name.*change.*") or a.has(r"step_setup_\w+__back.*")
    for _ in range(5):
        if a.has(F) and el(F).width > 0: break
        c = a.has(r".*(review|setup).*(change|edit).*name.*") or a.has(r"step_setup_\w+__back.*");
        if not c: break
        a.say(f"pressing {c[0].test_tag}"); a.tap(c[0].test_tag); time.sleep(1.5)
    a.still("c5d-back"); a.say(f"the name can be changed={bool(a.has(F))}: {field()}")
    if a.has(F): a.d.input(F, B, verify=False); time.sleep(1); a.say(f"typed the second: {field()}"); [a.d.input(f"input_setup_you_{t}", v) for t, v in (("password", PASSWORD), ("confirm", PASSWORD)) if a.has(f"input_setup_you_{t}")]; ok, idy, w2 = apply("c5d"); a.say(f"RESULT 5 way out: went on={ok}, the second's ID={idy == idb}")
close_all(a)
