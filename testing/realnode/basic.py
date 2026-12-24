"""leg ver base tp : a first run on each side, Ignore and its undo in the app, one Accept, messages, a call each way."""
from calls import *
leg, ver, base, tp = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4]); s, a, b = pair(leg, ver, ver, base, tp); media(); add_by_code(a, code_of(b)["code"]); b.tap("destination_people")
for i in range(3):
    f = until("ignore", lambda: b.has(r"btn_contact_request_ignore_[0-9a-f]+"), 60)[0]; b.tap(f.test_tag); g = until("notice", lambda: b.has("contact_requests_notice|contact_requests_refusal"), 15, .3, soft=True); b.say(f"Ignore {i+1}: {[(e.test_tag, e.text) for e in g or []]}"); b.still(f"bas-ignore{i}")
    until("the request to leave the list", lambda: not b.has(r"btn_contact_request_ignore_[0-9a-f]+"), 15, .3); time.sleep(1)   # the list of ignored ones stays open after the first time: a press too early closes it
    (b.tap("contact_requests_ignored_toggle") if not b.has(r"btn_contact_request_unignore_.*") else None); time.sleep(1.5); b.tap(b.has(r"btn_contact_request_unignore_.*")[0].test_tag); time.sleep(3)
b.say(f"accept took {accept_all(b, 'bas')} presses"); until("two", lambda: any(m == 2 for m, _ in members(a)), 90); talk(a, b)
for i, (x, y) in enumerate(((a, b), (b, a)), 1):
    for d in (a, b): give(d); (open_pair(d) if not d.has("btn_chat_call") else None)
    ring(x, y, f"bas-call{i}"); f = y.has("btn_call_answer_.*"); f and y.tap(f[0].test_tag); settled([a, b], f"bas-call{i}-on"); [d.say("tiles " + str({k[-8:]: v for k, v in call_state(d).items() if "row_call_tile" in k})) for d in (a, b)]
    for d in (a, b): in_call(d) and (d.tap("btn_call_leave"), time.sleep(3))
