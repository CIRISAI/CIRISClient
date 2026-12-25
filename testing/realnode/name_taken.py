"""ver base tp : a name used on this device before the last one is refused: the sentence, Back, the other answers kept, then the last name and a new one go through; and Finish without claiming, after which Open starts setup again at its first step."""
from naming import *
FIELDS = ("input_setup_you_name", "input_setup_you_username", "input_setup_you_password", "input_setup_you_confirm", "opt_setup_you_age")
def answers(): return {e.test_tag.replace("input_setup_you_", "").replace("opt_setup_you_", ""): (len(e.text or "") if "password" in e.test_tag or "confirm" in e.test_tag else e.text) for e in a.d.tree() if e.test_tag in FIELDS}
def refused(tag):
    """the first name typed again: the refusal's own words by picture and by the shipped text, no claim, then Back."""
    ok, own, w = fill(A, tag); assert w, "not refused"; a.say(f"{tag}: buttons {[e.test_tag for e in a.d.tree() if e.test_tag.startswith(('btn_', 'step_setup')) or '__act' in e.test_tag]}")
def back(tag):
    k = [e for e in a.d.tree() if re.match(r"step_setup_\w+__back.*", e.test_tag)]; a.say(f"{tag}: Back offered={[e.test_tag for e in k]}"); assert k, "no Back"
    a.tap(k[0].test_tag); time.sleep(1.5); a.still(f"{tag}-back"); a.say(f"{tag}: after Back [{a.d.screen()}] field and line {field()}; answers kept (lengths for the secrets) {answers()}; expected password length {len(PASSWORD)}")
def go(name, tag):
    a.d.input(F, name, verify=False); time.sleep(1); a.say(f"{tag}: typed {name!r}: {field()}"); ok, own, w = apply(tag); return ok, own
settle(a); reopen(a); ok, idA, _ = fill(A, "b0"); over("b1"); ok, idB, _ = fill(B, "b1"); over("b2")
refused("b2"); back("b2"); ok, x = go(B, "b2B"); a.say(f"RESULT a: the second went through={ok}, her ID={x == idB}")
over("b3"); a.say(f"filled in now: {field()}"); refused("b3"); back("b3"); ok, x = go("Third Example", "b3C"); a.say(f"RESULT b: a third name went through={ok}, a new ID={bool(x) and x not in (idA, idB)}")
over("b4"); a.say(f"filled in now: {field()}"); refused("b4"); a.d.scroll_to("btn_setup_review_finish_unclaimed"); a.tap("btn_setup_review_finish_unclaimed"); time.sleep(8); a.still("b4-unclaimed"); a.tap("step_setup_review__next.review"); first = until("the first step", lambda: a.has("step_setup_you__next.you") or a.has("btn_setup_you_local"), 120, soft=True); a.still("b4-open"); a.say(f"RESULT d: Open after Finish without claiming leads to the first step={bool(first)} [{a.d.screen()}]"); close_all(a); reopen(a); time.sleep(3); a.still("b4-next-start"); a.say(f"RESULT c: after Finish without claiming, at the next start: {field()}"); ok, x, _ = fill(None, "b5"); a.say(f"and it goes through={ok}"); close_all(a)
