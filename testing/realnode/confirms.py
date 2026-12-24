"""ver base tp jar lang : the three confirms that crashed: Remove a contact, Accept and Decline an unproven invitation, see a held item of an unknown class. Then what each did on the node."""
import os, sys; os.environ["APPLANG"] = sys.argv[5]
from legs import *
ver, base, tp, lang = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), sys.argv[5]; leg = "cf3" + lang; hub = [f"127.0.0.1:{base}"]
s = Dev(leg, "s", base, ver=ver); s.node_up(); s.claim_cli(); a = Dev(leg, "a", base + 4, tp, ver=ver, dial=hub); a.jar = sys.argv[4]; settle(a); (a.say('language: ' + subprocess.run(['java', str(HERE / "java/SetLang.java"), str(a.home), lang], capture_output=True, text=True).stdout.strip()) if lang != 'en' else None); reopen(a); assert a.setup() == 0; a.login(); close_all(a); a.node_up(); a.login()
b, c, d = (Dev(leg, x, base + 8 + 4 * i, ver=ver, dial=hub) for i, x in enumerate("bcd"))
for x in (b, c, d): x.node_up(); x.claim_cli()
time.sleep(5); PB = a.api("POST", "/v1/contacts", {"key_id": code_of(b)["code"]})[1]["key_id"]; a.api("POST", "/v1/chat", {"key_id": PB}, timeout=90)
until("B in", lambda: [b.api("POST", f"/v1/self/invites/{i['proposal_id']}/accept", {}) for i in (b.api("GET", "/v1/self/invites")[1] or {}).get("invites", [])], 90, 1); real = until("two", lambda: next((k for m, k in members(a) if m == 2), None), 90); st, _ = b.api("PUT", "/v1/self/name", {"display_name": "Second Example"}); n_ = until("name", lambda: "Second Example" in json.dumps(a.api("GET", "/v1/contacts")[1]), 60, 1, soft=True); a.say(f"B's name {st}, known to A={bool(n_)}")
b.api("POST", f"/v1/chat/{real}/messages", {"body": "the real one wrote this"}); b.api("POST", f"/v1/chat/{real}/messages", {"body": "words that will be held"}); mid = until("msg", lambda: next((x["attestation_id"] for x in a.api("GET", f"/v1/chat/{real}/messages")[1]["messages"] if x.get("body") == "words that will be held"), None), 40); a.api("POST", f"/v1/chat/{real}/items/{mid}/flag", {"class": "infohazard"})
for x in (c, d): k = x.api("POST", "/v1/contacts", {"key_id": code_of(a)["code"]})[1]["key_id"]; x.api("POST", "/v1/chat", {"key_id": k}, timeout=90)
inv = until("two invitations", lambda: (lambda v: v if len(v) >= 2 else None)((a.api("GET", "/v1/self/invites")[1] or {}).get("invites", [])), 90, 1)
P = base + 35; LOG = str(a.ev / "inject.jsonl"); px = subprocess.Popen([sys.executable, str(HERE / "proxy.py"), str(P), str(a.port + 1), LOG]); time.sleep(1); Path(LOG + ".rewrite").write_text(json.dumps({"proven": None, "claims": PB, "flagclass": "a_class_from_later"}))
def words(tag, rx): a.still(tag); w = [e.text for e in a.d.tree() if re.search(rx, e.test_tag) and e.text]; print(f"--- {tag}: " + " | ".join(w), flush=True); return w
def crashed(): return "UNCAUGHT" in (a.dir / "app.log").read_text(errors="replace")
try:
    reopen(a, node_url=f"http://127.0.0.1:{P}"); a.login(); a.tap("destination_people"); time.sleep(7); words("1-people", r"unproven|contacts_row|chat_invite|contact_request_row|row_contact_request")
    # held item of an unknown class
    a.tap("destination_chats"); time.sleep(3); f = a.has(re.escape(f"btn_community_chats_open_pair.{real}")); a.tap(f[0].test_tag); r_ = until("reveal", lambda: a.has(r"btn_moderation_reveal_[0-9a-f]+"), 30)[0].test_tag; words("2-held", "unopened|moderation"); a.tap(r_); time.sleep(1.5); w = words("2-held-confirm", "sheet_moderation|moderation_reveal_fact|btn_moderation_reveal_(confirm|cancel)"); ok = bool(a.has("btn_moderation_reveal_confirm")); a.say(f"HELD, unknown class: confirm={ok} facts={len(a.has('moderation_reveal_fact_.*'))} crash={crashed()}")
    if ok: a.tap("btn_moderation_reveal_confirm"); q = until("words", lambda: any("words that will be held" in (e.text or "") for e in a.d.tree()), 20, .5, soft=True); a.say(f"after it the message shows={bool(q)}"); words("2-held-seen", "chat_moderation_note")
    # unproven: Decline C's, Accept D's
    for act in ("decline", "accept"):
        a.tap("destination_people"); f = until("row", lambda: a.has(rf"btn_contacts_unproven_{act}_open\..*"), 30, 1); pid = f[0].test_tag.split(".", 1)[1]; words(f"3-{act}-row", "row_contacts_unproven"); a.tap(f[0].test_tag); time.sleep(1.5); words(f"3-{act}-confirm", f"sheet_contacts_unproven|contacts_unproven_{act}_fact"); ok = bool(a.has(f"btn_contacts_unproven_{act}_confirm")); a.say(f"UNPROVEN {act}: confirm={ok} facts={len(a.has(f'contacts_unproven_{act}_fact.*'))} crash={crashed()}")
        if ok: a.tap(f"btn_contacts_unproven_{act}_confirm"); time.sleep(8); words(f"3-{act}-after", "notice|refusal|unproven"); a.say(f"{act}: invitations left at the node {len(a.api('GET', '/v1/self/invites')[1]['invites'])}, rooms {[(m, k[-6:]) for m, k in members(a)]}")
    a.tap("destination_chats"); time.sleep(5); words("4-chats", "btn_community_chats_open_(pair|room)|room_people|two_people"); f = a.has(re.escape(f"btn_community_chats_open_pair.{real}")); a.say(f"B's real chat still listed as B's={[e.text for e in f]}")
    if f: a.tap(f[0].test_tag); time.sleep(4); a.say(f"and its words are there={'the real one wrote this' in a.text()}"); a.still("4-real-chat")
    # Remove B
    a.tap("destination_people"); time.sleep(3); a.tap(f"btn_receipt_{PB}"); time.sleep(1.5); a.tap(f"btn_receipt_act_remove_{PB}"); time.sleep(1.5); words("5-remove-confirm", "sheet_contacts_remove|contacts_remove_fact"); ok = bool(a.has("btn_contacts_remove_confirm")); a.say(f"REMOVE: confirm={ok} facts={len(a.has('contacts_remove_fact.*'))} crash={crashed()}")
    if ok: a.tap("btn_contacts_remove_confirm"); time.sleep(6); words("5-removed", "remove_result|contacts_remove_|result|contacts_row"); a.say(f"contacts at A's node now {a.api('GET', '/v1/contacts')[1].get('total')}")
    a.d.click("destination_me"); time.sleep(3); a.say(f"the app still moves: {a.d.screen()}; crash in the log={crashed()}")
finally: px.terminate(); px.wait()
