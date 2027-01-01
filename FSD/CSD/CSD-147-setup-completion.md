# CSD-147 — First run: Review and apply

**CSD**: CSD-147 · **Standard**: CSD/5 (`CSD5.md`) · **Origin**: split out of CSD-082 and CSD-083, which each carried the whole chain; rebuilt for CIRISClient#384 (2026-12-10) as the wizard's last step
**Cited by**: CSD-083 (the first-run wizard, `mode: node` and `mode: agent`), which hands its answers to this page; CSD-088 for the order of the choices

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**Nothing the person said reaches the node until they press Apply, and then each thing says
what became of it.** The wizard (CSD-083) holds every answer in one change set. This page shows
them, one line each with Change, and lists what Apply will do. Apply is the one press that writes:
the CIRIS ID is made (or loaded, or this device joins one), the node is claimed, the owner signs in,
and only then are the held answers sent (the age, being visible, the privacy options, scoring and
traces), then the assistant's setup and the approval of its template's base link. Every item gets
its own line with the node's outcome; an item that did not land is tried again on its own; the app
opens on the node's answer, never on a timer (CIRISClient#269), and nothing says done that the node
did not confirm (CIRISClient#365).

It serves **CC 4.5.13** (a held answer is applied only after the node is claimed, and lapses if the
claim never comes) and **CC 3.2** (the owner signs their own binding).

## 2. Surface (what)

```yaml csd:surface
surface: null
screen: Setup
flow_only: true
entry: "Next on the wizard's last step (CSD-083): Private on a node client, Your agent on a build that can run one"
exit: "Open once every item has settled (or by itself when every item is done); 'Sign in as the owner' when the node already had one; Back or Change returns to the wizard"
```

What the person can do here:

* **Before Apply.** Read each answer and press Change to go back to its step, or Back. The place and whether it is
  shared with local communities are two lines (`place`, `share_place`), and with an assistant wanted each of its free
  tools that was drawn is one more, yes or no (`weather`, `navigation`, `web_search`). A place nobody gave and a question nobody
  answered read "Not answered", and none is worked out from another (CSD-083 §2.7). If they
  ticked "Use a hardware key or load an existing identity from storage" on Secure, the hardware
  controls are here and only here: the key backend, a hardware second factor, an existing key to
  link, and a folder to load an identity from, which they can look in first (a read). Under "When
  you press Apply" each item Apply will run is listed, waiting.
* **Apply.** One press. While it runs the bar keeps no Back, and one sentence asks them to keep the
  app open.
* **While and after it runs.** Each line says waiting, working, done, not done or failed with the
  node's reason. A failed line that can be tried again has Try again, for that item alone; what
  landed is not redone. A CIRIS ID that was refused and a join that ended keep Back: a name, or the
  other device's code, can only be changed on step 1, and every other answer stays. If the CIRIS ID or
  the claim did not land, they can finish without the
  claim. If the node turns out to have an owner already, they are offered sign-in as that owner.
  Open appears once every item has settled; when every item is done the app opens by itself.
  Before it opens, with an owner session in hand, this device's node may say to put one more
  question, whether its router may let other devices connect directly: that page is CSD-150's
  (§2.1 there). It is not an item of Apply, and it never holds the app from opening.

**Which writes hold which confirmation.**

| item | confirmed by | placed |
|---|---|---|
| the CIRIS ID (`POST /v1/self/identity`) | this page lists it before Apply, says under its line what it makes, who gets it and that how to take it back isn't settled (`txt_setup_review_mint_impact`), and the press starts it (CC 4.5.13) | `key:record` attest, `self` |
| this device joins (`POST /v1/setup/add-device`) | none (no row) | none |
| the claim | none (the cell does not widen at `self`) | `ownership` authorize, `self` |
| the age answer | none | `age_self_declared` attest, `self` |
| visible to the network (announce) | the answer HELD from Private, on and recommended, with its cost on screen (CC 4.5.13) | `ownership` authorize, `federation`, beside the `self` binding (§3) |
| be scored | none (`consent:state` attest at `self` does not widen) | `consent:state` attest, `self` |
| share traces (capture) | none | `config:{scope}` attest, `self` |
| the base link's approval | installing the template's app is the answer, held and signed after the claim (Eric 2026-12-05; §2.2) | `deferral:response:{outcome}` attest at `federation` from `self` |

```yaml csd:shows
registry_sha256: 2143184473b97c5f807422276788a54a78a41798e68b720decd4dea968e125da
fields:
  - ceg: x_private:setup_claim_result
    use: display-only
    type: "enum[waiting,done,refused,failed]"
    example: done
    renders: "the claim's line (or, on the add-a-device path, the join's): waiting, working, done, the node's refusal by reason id, or not known"
    tag: row_setup_apply
  - ceg: "ownership:{relation}:{target_kind}:{version}"
    bind: {relation: responsible_party, target_kind: node, version: v1}
    use: display-only
    type: string
    example: "SYSTEM_ADMIN"
    renders: "the claim lands as the node's own signature on the owner binding; the client hands over the PIN and the node signs (CC 3.4.5)"
    tag: row_setup_apply
  - ceg: x_private:setup_owner_probe
    use: read
    type: "enum[fresh,owned,too_old]"
    example: owned
    renders: "the node's own word on who owns it, asked after an identity or a claim that could not go ahead; an owner found is 'sign in as the owner'"
    tag: btn_setup_review_owner_sign_in
```

```yaml csd:states
populated: {tag: row_setup_review_answer, renders: "one line per answer with Change, then what Apply will do"}
empty:     {tag: "proposed:txt_setup_review_nothing_to_send", renders: "an item the answers do not need is not listed at all (untagged: there is nothing to draw)"}
loading:   {tag: txt_setup_review_apply_note, renders: "Apply is running: each line says where it stands, and one sentence asks the person to keep the app open"}
error:     {tag: btn_setup_review_finish_unclaimed, renders: "the CIRIS ID or the claim did not land: its line says why, Try again where another try can change the answer, and 'Finish without the claim'"}
```

### 2.1 The page as a function of its inputs (CSD/5)

The flow id is `setup`, shared with CSD-083 (`CSD5_GUIDE.md`, shared surfaces): each card declares
only what it draws, so this card's instances are the Review page's (`review`, `review_*`, `apply`) and the
wizard's are the four steps'. The page is explored for every valuation of what the wizard hands
over (`takes`), and once per citing context.

**The run.** Apply starts the items in a fixed order, one at a time (`SetupApplyRunner.run`): the
CIRIS ID, the claim (or the join), the owner session, the link when there is a sign-in to link
(§2.1.1), then the age, being visible, the privacy
options, scoring and traces, then the assistant's setup and the base link. Each `run_*` act is the
app doing that item by itself; it is present when the items before it have settled and the item
it needs has landed (the CIRIS ID before the claim, the claim before the session, the session
before the answers). An item the answers do not need is not in the list (`has_*`). When the owner
session did not land, the answers after it are not sent and say so (`not_sent`). Phases are named
in `defs`: `running` while any item is in flight or can start, `finished` once every listed item
has settled, `stopped` otherwise.

```yaml csd:inputs
context: [mode]
takes: [path, age, visibility, traces, scored, hardware, want, signin, password]
cited_by: {CSD-083: [{mode: node}, {mode: agent}]}
local:
  # What the wizard hands over (CSD-083). Each lives only where the code still reads it.
  path:       {type: enum, values: [new, existing]}
  # `minor` on the new-ID path never arrives from the wizard (CSD-083 refuses it on step 1, section 2.5); the page is still explored
  # for it, and for it Apply does not start (`refused`, `review_refused`).
  # Asked on the new-ID path only: the wizard hands none on the add-a-device path (CSD-083 `age`), and nothing here reads one there.
  age:        {type: enum, values: [unanswered, adult, minor], lives_while: "path = new"}
  visibility: {type: enum, values: [visible, only_added], lives_while: "age in [unanswered, adult]"}
  traces:     {type: enum, values: [unanswered, "yes", "no"], lives_while: "not (path = new and age = minor)"}
  scored:     {type: enum, values: [unanswered, "yes", "no"], lives_while: "traces = yes and not (path = new and age = minor)"}
  # The hardware box from Secure: its controls are drawn here before Apply and nowhere after.
  hardware:   {type: enum, values: ["no", "yes"], lives_while: "not started"}
  # "Want an AI assistant?" from Your agent: the assistant's setup is sent either way (No runs the agent without AI), and its
  # line says which.
  want:       {type: enum, values: [unanswered, "yes", "no"], lives_while: "mode = agent"}
  # The sign-in chosen on step 1, and the local form's password. This page reads them for one thing: whether there is a sign-in
  # to link (`to_link`). So each is kept only while the link's line is in the list (`has_link`), and every hand-off with nothing to
  # link is one page. The wizard keeps both on the add-a-device path (CSD-083), where a password typed before "Already use CIRIS
  # on another device?" is the one case a local account has something to link.
  signin:     {type: enum, values: [none, provider, local], lives_while: has_link}
  password:   {type: text, lives_while: "path = existing and signin = local"}
  started:    {type: bool}
  backend:    {type: enum, values: [default, pkcs11, platform_sealed, software], lives_while: "not started and hardware = yes"}
  second_factor: {type: enum, values: ["no", "yes"], lives_while: "not started and hardware = yes"}
  import_dir: {type: text, lives_while: "not started and hardware = yes"}
  # One outcome per item. `waiting` is not started (or blocked behind an item that did not land); `refused` is the node's answer by
  # reason id; `failed` is no answer, or not sent. `claim_result` is the spine: the claim, or on the add-a-device path the join.
  # For the claim, `refused` is a 4xx, or a 5xx that gave its reason; a 5xx with no reason is `failed`: it may have landed (CIRISClient#642).
  identity_result:   {type: enum, values: [waiting, done, refused, failed], keyed_on: reason_id}
  claim_result:      {type: enum, values: [waiting, done, refused, failed], keyed_on: reason_id}
  session_result:    {type: enum, values: [waiting, done, refused, failed], keyed_on: reason_id}
  # The sign-in chosen at setup, made to reach the owner (CIRISClient#436, CIRISServer#992), right after the session. It lives only
  # when there is one to link (`to_link`, CIRISClient#444): with nothing to link the item is not in the list and nothing is sent.
  # `none`: the node does not offer it (`signin-state` `owner_signin` absent or false; a 404 behind a yes), and the line goes, as
  # the base link's does.
  link_result:       {type: enum, values: [waiting, done, refused, failed, none], keyed_on: reason_id, lives_while: to_link}
  # The owner session did not land: the answers after it were not sent (`NOT_SENT`), and say so.
  not_sent:          {type: bool}
  age_result:        {type: enum, values: [waiting, done, refused, failed], keyed_on: reason_id}
  visibility_result: {type: enum, values: [waiting, done, refused, failed], keyed_on: reason_id}
  privacy_result:    {type: enum, values: [waiting, done, refused, failed], keyed_on: reason_id}
  scoring_result:    {type: enum, values: [waiting, done, refused, failed], keyed_on: reason_id}
  # `skipped`: a node client has no agent traces to capture, and the line says so.
  traces_result:     {type: enum, values: [waiting, done, refused, failed, skipped], keyed_on: reason_id}
  agent_result:      {type: enum, values: [waiting, done, refused, failed], keyed_on: error}
  # `none`: there was no pre-approved base link to approve, and the line goes.
  anchor_result:     {type: enum, values: [waiting, done, refused, failed, none], keyed_on: reason_id, reasons: [identity_amendment_unauthorized, amendment_digest_mismatch, profile_digest_mismatch, profile_contested]}
  # "Finish without the claim", chosen after the CIRIS ID or the claim did not land: only the assistant's setup is still sent.
  unclaimed_finish:  {type: bool}
reads:
  # The node's own word on who owns it (SetupApplyRunner.probe: GET /v1/setup/owned-nodes, then GET /v1/setup/status).
  # `too_old` is a bare 404 on owned-nodes: a node older than the route.
  owner_probe:
    via: {verb: GET, path: /v1/setup/owned-nodes}
    of: []
    carries:
      kind: {type: enum, values: [fresh, owned, too_old]}
  # POST /v1/self/identity/inspect: what is in the folder, without importing it. A read.
  keyset:
    via: {verb: POST, path: /v1/self/identity/inspect}
    of: [import_dir]
  # GET /v1/setup/add-device: where the join stands, polled while it waits (AddDeviceFlow.awaitSettled).
  join_seen:
    via: {verb: GET, path: /v1/setup/add-device}
    of: []
  # What is asked, once, after a write that got no answer (section 2.2): the `ask` in the act's `on_fail`. What it finds is part of
  # the act's own answer, so no guard names it (section 2.2, "coarser").
  # A sign-in leaves nothing to read: it is asked once more, and its second answer counts.
  session_seen:
    via: {verb: POST, path: /v1/auth/login}
    of: []
  # The client does not make this one, nor `options_seen` (gaps below).
  link_seen:
    via: none
    gap: link-no-reread
    of: []
  # GET /v1/self/age: the band on record for the person whose session Apply holds.
  age_seen:
    via: {verb: GET, path: /v1/self/age}
    of: []
  # GET /v1/config?prefix=net.announce_ownership: kept by the node only once the owner's statement stands at `federation`.
  announce_seen:
    via: {verb: GET, path: /v1/config}
    of: []
  options_seen:
    via: {verb: GET, path: /v1/setup/options}
    of: []
  # GET /v1/self/consent/capacity-analysis, read once after a grant that got no answer; the grant is never re-sent.
  grant_seen:
    via: {verb: GET, path: /v1/self/consent/capacity-analysis}
    of: []
  capture_seen:
    via: {verb: GET, path: /v1/config/traces.capture}
    of: []
  # GET /v1/setup/status on the agent: whether a completion that got no answer was applied (never re-sent, CIRISAgent#1193).
  setup_seen:
    via: {verb: GET, path: /v1/setup/status}
    of: []
  # The agent's refusal of its setup, read by member (SetupCompletePhase): the wait ran out, or another.
  completion:
    via: local
    of: []
    carries:
      kind: {type: enum, values: [waiting_stopped, other]}
  # GET /v1/wa/deferrals: read once after an approval that got no answer.
  deferrals_seen:
    via: {verb: GET, path: /v1/wa/deferrals}
    of: []
writes:
  # Make the CIRIS ID (or read an existing key off a token, or load one from a folder: POST /v1/self/associate). Entered and placed
  # at `self`. This page lists the item before Apply and the press starts it; the step that shows what is created is the confirm.
  identity: {via: {verb: POST, path: /v1/self/identity}, sends: [], row: {family: "key:record", verb: attest, scope: self}, entered_at: self, in_flight: true, observed_by: owner_probe,
             confirm: step, confirmed_at: {instance: run_identity, cost: apply, ruling: "CC 4.5.13: the step that shows what is created is the confirm; Review lists the item and Apply starts it"}}
  # Add-a-device path: the request to the other device (sent here if step 1 did not send it), its answer, the seat. CSD-093's write.
  join:     {via: {verb: POST, path: /v1/setup/add-device}, sends: [], row: null, confirm: false, in_flight: true, observed_by: join_seen}
  # POST /v1/setup/claim-remote, cohort `self`, with the account or the provider pair the wizard holds.
  claim:    {via: {verb: POST, path: /v1/setup/claim-remote}, sends: [], row: {family: "ownership:{relation}:{target_kind}:{version}", verb: authorize, scope: self}, entered_at: self, confirm: false, in_flight: true, observed_by: owner_probe}
  # The owner session: the claim's own, else POST /v1/auth/login with the password, else the held provider token exchanged.
  # A held browser sign-in (CSD-083 `hold_flow`, CIRISServer#980) is presented here as POST /v1/auth/native/{provider}
  # {"hold": …} whether or not the claim brought a session (one use; the node first makes anything of it here). Refused by
  # its reason id (`auth.oauth.hold_expired`, `hold_unknown`, `hold_wrong_provider`); with the claim's own session in hand a
  # refusal leaves that session standing and the item done.
  session:  {via: {verb: POST, path: /v1/auth/login}, sends: [], row: null, confirm: false, in_flight: true, observed_by: session_seen}
  # The link (CIRISClient#436): POST /v1/auth/oauth/link with the owner session, {provider, hold} at the join (a hold lives 30
  # minutes, one use) or {provider, id_token}; on the add-a-device path with a local account, POST /v1/auth/owner/password. Gated
  # on `signin-state` `owner_signin.link` / `.owner_password`. It puts no row of the CC families: the node writes the provider
  # pair (or the password) onto the owner's account. Its answer has two kinds: linked, or not served (the line goes).
  link:     {via: {verb: POST, path: /v1/auth/oauth/link}, sends: [], row: null, confirm: false, in_flight: true, observed_by: link_seen,
             answers: [linked, not_served]}
  # POST /v1/self/age, at `self`, for an adult on the new-ID path. Every released 0.6 node takes it (`src/self_age.rs`, since 0.6.0).
  record_age: {via: {verb: POST, path: /v1/self/age}, sends: [], row: {family: "age_self_declared:band:{band}:{version}", verb: attest, scope: self}, entered_at: self, confirm: false, in_flight: true, observed_by: age_seen}
  # POST /v1/federation/announce: the owner signs a NEW owner binding (`delegates_to`) at `federation` and the `self` one stays
  # (src/claim_remote.rs:1821 -> src/auth/ownership.rs:1584-1598, :1706-1725): an authorize, deliberately not a supersede.
  # Widens (`by_scope`, `if_widens`), so the cell confirms it: the answer held from Private. Supersede or authorize: open, §3.
  announce: {via: {verb: POST, path: /v1/federation/announce}, sends: [visibility], row: {family: "ownership:{relation}:{target_kind}:{version}", verb: authorize, scope: federation}, entered_at: self, in_flight: true, observed_by: announce_seen,
             confirm: held, confirmed_at: {instance: private_visibility, card: CSD-083, local: visibility, cost: private_visibility, after: {local: claim_result, value: done},
                                           ruling: "CC 4.5.13: the held-answer rule", preselected: {ruling: "Eric 2026-12-05, CC 4.5.13: visible starts on, its cost on screen", off_text: private_visibility}}}
  # POST /v1/setup/options with the owner session. It sets the node's options and puts no row of the CC families.
  options:  {via: {verb: POST, path: /v1/setup/options}, sends: [], row: null, confirm: false, in_flight: true, observed_by: options_seen}
  # POST /v1/self/consent/capacity-analysis {}: the one 0.6 grant, only when "Have them scored too?" was answered yes.
  grant:    {via: {verb: POST, path: /v1/self/consent/capacity-analysis}, sends: [scored], row: {family: "consent:state:{stance}", verb: attest, scope: self}, entered_at: self, confirm: false, in_flight: true, observed_by: grant_seen}
  # PUT /v1/config/traces.capture on the node, before the assistant's setup (CIRISClient#366). Agent builds.
  capture:  {via: {verb: PUT, path: /v1/config/traces.capture}, sends: [traces], row: {family: "config:{scope}", verb: attest, scope: self}, confirm: false, in_flight: true, observed_by: capture_seen}
  # POST /v1/setup/complete on the agent. It puts no row on the node.
  complete: {via: {verb: POST, path: /v1/setup/complete}, sends: [], row: null, confirm: false, in_flight: true, observed_by: setup_seen}
  # POST /v1/wa/deferrals/{id}/resolve on the agent (§2.2). Its answer has two kinds: approved, or nothing to approve (no pre-approved
  # base-link deferral, or more than one), when no line is drawn.
  anchor:   {via: {verb: POST, path: '/v1/wa/deferrals/{id}/resolve'}, sends: [], row: {family: "deferral:response:{outcome}", verb: attest, scope: federation}, entered_at: self, in_flight: true, observed_by: deferrals_seen,
             answers: [anchored, nothing],
             confirm: step, confirmed_at: {instance: run_anchor, cost: apply, ruling: "CC 4.5.13: the held-answer rule; installing the template's app is the answer, signed after the claim (L6 has no held answer without a Choice; gap L6-held-without-choice)"}}
defs:
  # Under 18 on the new-ID path: first run is refused (CC 3.2; CSD-083 section 2.5). Apply does not start, so nothing below runs for it.
  refused:        "path = new and age = minor"
  has_identity:   "path = new and age != minor"
  has_session:    "not refused and not unclaimed_finish"
  # Something to link (`signInToLink`, CIRISClient#444): a provider sign-in, on either path, or on the add-a-device path the local
  # form's password. A new CIRIS ID with a local account has none: its claim already carries the password.
  to_link:        "signin = provider or (path = existing and signin = local and password != blank)"
  has_link:       "has_session and to_link and link_result != none"
  has_age:        "path = new and age = adult and not unclaimed_finish"
  has_visibility: "age in [unanswered, adult] and visibility = visible and not unclaimed_finish"
  has_privacy:    "not refused and not unclaimed_finish"
  # Only with an AI assistant: a device without one has a single key, a key never scores itself, and it refuses every grant.
  has_scoring:    "mode = agent and not refused and traces = yes and scored = yes and not unclaimed_finish"
  has_traces:     "not refused and traces = yes and not unclaimed_finish"
  has_anchor:     "mode = agent and not refused and not unclaimed_finish and anchor_result != none"
  owned:          "owner_probe = ok and owner_probe.kind = owned"
  claimed:        "claim_result = done"
  st_link:   "not has_link or link_result != waiting or not_sent"
  st_age:    "not has_age or age_result != waiting or not_sent"
  st_vis:    "not has_visibility or visibility_result != waiting or not_sent"
  st_priv:   "not has_privacy or privacy_result != waiting or not_sent"
  st_score:  "not has_scoring or scoring_result != waiting or not_sent"
  st_traces: "not has_traces or traces_result != waiting or not_sent"
  answers_settled: "st_link and st_age and st_vis and st_priv and st_score and st_traces"
  owner_in:  "started and claimed and session_result = done and not owned"
  answering: "owner_in and st_link"
  r_identity: "started and has_identity and identity_result = waiting and identity != pending and not owned"
  r_claim:    "started and has_identity and claim_result = waiting and identity_result = done and claim != pending and not owned"
  r_join:     "started and path = existing and claim_result = waiting and join != pending"
  r_session:  "started and has_session and claimed and session_result = waiting and session != pending and not owned"
  r_not_sent: "started and has_session and claimed and session_result in [refused, failed] and not not_sent"
  r_link:     "owner_in and has_link and link_result = waiting and link != pending"
  r_age:      "answering and has_age and age_result = waiting and record_age != pending"
  r_vis:      "answering and has_visibility and visibility_result = waiting and announce != pending and st_age"
  r_priv:     "answering and has_privacy and privacy_result = waiting and options != pending and st_age and st_vis"
  r_score:    "answering and has_scoring and scoring_result = waiting and grant != pending and st_age and st_vis and st_priv"
  r_traces:   "answering and has_traces and traces_result = waiting and capture != pending and st_age and st_vis and st_priv and st_score"
  r_agent:    "started and mode = agent and agent_result = waiting and complete != pending and not owned and ((claim_result = done and (not has_session or session_result != waiting) and answers_settled) or unclaimed_finish)"
  r_anchor:   "started and has_anchor and anchor_result = waiting and agent_result = done and session_result = done and anchor != pending"
  # Apply is running: an item is in flight (or a read it waits on), or one can start.
  running: "identity = pending or join = pending or claim = pending or session = pending or link = pending or link_seen = pending or record_age = pending or announce = pending or options = pending or grant = pending or capture = pending or complete = pending or anchor = pending or owner_probe = pending or join_seen = pending or setup_seen = pending or completion = pending or deferrals_seen = pending or r_identity or r_claim or r_join or r_session or r_not_sent or r_link or r_age or r_vis or r_priv or r_score or r_traces or r_agent or r_anchor or (started and has_anchor and anchor_result = waiting and (agent_result in [refused, failed] or (has_session and session_result in [refused, failed])))"
  # The template the base link is approved for is known: from the approval on (the app may look for the deferral first, section 2.3).
  anchor_known: "started and has_anchor and (anchor = pending or anchor_result in [done, refused, failed])"
  # Every listed item has settled. "Finish without the claim" leaves the CIRIS ID and the claim as they stand.
  settled_all: "(not has_identity or identity_result != waiting or unclaimed_finish) and (claim_result != waiting or unclaimed_finish) and (not has_session or session_result != waiting) and (not_sent or answers_settled) and (mode = node or agent_result != waiting) and (not has_anchor or anchor_result != waiting)"
  finished: "started and not running and not owned and settled_all"
  stopped:  "started and not running and not owned and not settled_all"
  all_done: "(not has_identity or identity_result = done) and claim_result = done and (not has_session or session_result = done) and not not_sent and (not has_link or link_result = done) and (not has_age or age_result = done) and (not has_visibility or visibility_result = done) and (not has_privacy or privacy_result = done) and (not has_scoring or scoring_result = done) and (not has_traces or traces_result = done) and (mode = node or agent_result = done) and (not has_anchor or anchor_result = done)"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/setup/ReviewStep.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/setup/HardwareControls.kt
flow: setup
instances:
  # The bar: Back and Apply before the press; no Back while it runs; Back to the name after a refused CIRIS ID, and to the code after a join that ended; Open once every item has settled.
  - {id: review, primitive: StepFlow, per: step, slots: [next, back], was: step_setup_review}
  # One line per answer, with Change (`row_setup_review_answer.<answer>`, `row_setup_review_answer__act.<answer>`).
  - {id: review_answer, primitive: ItemRow, per: answer, slots: [act], present: "not started", was: row_setup_review_answer}
  # One line per item Apply runs: waiting before the press, then the node's outcome (`__flag`), and Try again (`__act`).
  - {id: apply, primitive: ItemRow, per: item, slots: [flag, act], was: row_setup_apply}
  # The hardware controls: here and only here, before Apply, when the box on Secure was ticked.
  - {id: review_backend, primitive: Choice, var: backend, present: "not started and hardware = yes", was: opt_setup_review_backend}
  - {id: review_second_factor, primitive: Choice, var: second_factor, present: "not started and hardware = yes", was: opt_setup_review_second_factor}
  - {id: review_link_key, primitive: Field, untracked: true, present: "not started and hardware = yes"}
  - {id: review_import_dir, primitive: Field, var: import_dir, present: "not started and hardware = yes", on_change: [{drop: [keyset]}]}
  - {id: review_keyset, primitive: FieldRow, present: "not started and hardware = yes and keyset in [ok, failed]"}
  # The node already has an owner: sign in as that owner (the sign-in card's door, CSD-081), with no second claim.
  - {id: review_owned, primitive: CardShell, present: "started and owned"}
  - {id: review_apply_note, primitive: FieldRow, present: "started and running"}
  # Under the CIRIS ID's line, before the press that signs it: what it is, who gets its record, and that taking it back isn't settled.
  - {id: review_mint_impact, primitive: FieldRow, present: "not started and has_identity"}
  # Under the base link's line (CC 2.7.11): the template's name, version and short digest, and the full digest a tap away.
  # They are the deferral's own, which `run_anchor` reads before it approves, and they stay when the approval has ended.
  - {id: review_anchor_template, primitive: FieldRow, present: anchor_known}
  - {id: review_anchor_digest, primitive: FieldRow, present: anchor_known}
```

```yaml csd:acts
acts:
  # ── before Apply
  - {id: review_apply, present: "not started and not refused", effect: [{set: {started: true}}, {drop: [keyset]}]}
  # Under 18 on the new-ID path: Apply does not start. The press returns to step 1, where the refusal is drawn (CSD-083 `you_refused`);
  # nothing is made, claimed, signed or sent.
  - {id: review_refused, present: "not started and refused", effect: [{leave: true}]}
  # After a refused CIRIS ID it leads to the name (CSD-083, "The name after a Start over"), and after a join that ended to the other
  # device's code (CSD-093): each is entered only there. The wizard keeps every other answer.
  - {id: review_back, present: "not started or (stopped and has_identity and identity_result = refused) or (stopped and path = existing and claim_result in [refused, failed])", effect: [{leave: true}]}
  - {id: review_change, per: answer, present: "not started", effect: [{leave: true}]}
  - id: review_inspect
    present: "not started and hardware = yes and import_dir != blank"
    enabled: "keyset != pending"
    reason: mobile.setup_hw_inspecting
    effect: [{ask: keyset}]

  # ── the run: the app does each item by itself, in order. Not controls.
  - id: run_identity
    present: r_identity
    effect:
      - issue: identity
        on_ok:      [{set: {identity_result: done}}]
        on_refused: [{set: {identity_result: refused}}, {ask: owner_probe}]
        on_fail:    [{set: {identity_result: failed}}, {ask: owner_probe}]
  # A refused claim asks who owns the device too: one that has an owner is `owned`, and the refusal stands otherwise (§2.2).
  - id: run_claim
    present: r_claim
    effect:
      - issue: claim
        on_ok:      [{set: {claim_result: done}}, {drop: [owner_probe]}]
        on_refused: [{set: {claim_result: refused}}, {ask: owner_probe}]
        on_fail:    [{set: {claim_result: failed}}, {ask: owner_probe}]
  - id: run_join
    present: r_join
    effect:
      - issue: join
        on_ok:      [{set: {claim_result: done}}]
        on_refused: [{set: {claim_result: refused}}]
        on_fail:    [{set: {claim_result: failed}}, {ask: join_seen}]
  - id: run_session
    present: r_session
    effect:
      - issue: session
        on_ok:      [{set: {session_result: done}}]
        on_refused: [{set: {session_result: refused}}]
        on_fail:    [{set: {session_result: failed}}, {ask: session_seen}]
  - {id: skip_answers, present: r_not_sent, effect: [{set: {not_sent: true}}]}
  # The link, only when there is a sign-in to link (`has_link`). The app does it by itself like every `run_*`: no control is drawn.
  - id: run_link
    present: r_link
    effect:
      - issue: link
        on_ok:      {linked: [{set: {link_result: done}}], not_served: [{set: {link_result: none}}]}
        on_refused: [{set: {link_result: refused}}]
        on_fail:    [{set: {link_result: failed}}, {ask: link_seen}]
  - id: run_age
    present: r_age
    effect:
      - issue: record_age
        on_ok:      [{set: {age_result: done}}]
        on_refused: [{set: {age_result: refused}}]
        on_fail:    [{set: {age_result: failed}}, {ask: age_seen}]
  - id: run_visibility
    present: r_vis
    effect:
      - issue: announce
        on_ok:      [{set: {visibility_result: done}}]
        on_refused: [{set: {visibility_result: refused}}]
        on_fail:    [{set: {visibility_result: failed}}, {ask: announce_seen}]
  - id: run_privacy
    present: r_priv
    effect:
      - issue: options
        on_ok:      [{set: {privacy_result: done}}]
        on_refused: [{set: {privacy_result: refused}}]
        on_fail:    [{set: {privacy_result: failed}}, {ask: options_seen}]
  - id: run_scoring
    present: r_score
    effect:
      - issue: grant
        on_ok:      [{set: {scoring_result: done}}]
        on_refused: [{set: {scoring_result: refused}}]
        on_fail:    [{set: {scoring_result: failed}}, {ask: grant_seen}]
  - id: run_traces
    present: "mode = agent and r_traces"
    effect:
      - issue: capture
        on_ok:      [{set: {traces_result: done}}]
        on_refused: [{set: {traces_result: refused}}]
        on_fail:    [{set: {traces_result: failed}}, {ask: capture_seen}]
  - {id: skip_traces, present: "mode = node and r_traces", effect: [{set: {traces_result: skipped}}]}
  - id: run_agent
    present: r_agent
    effect:
      - issue: complete
        on_ok:      [{set: {agent_result: done}}]
        on_refused: [{set: {agent_result: refused}}, {ask: completion}]
        on_fail:    [{set: {agent_result: failed}}, {ask: setup_seen}]
  - id: run_anchor
    present: r_anchor
    effect:
      - issue: anchor
        on_ok:      {anchored: [{set: {anchor_result: done}}], nothing: [{set: {anchor_result: none}}]}
        on_refused: [{set: {anchor_result: refused}}]
        on_fail:    [{set: {anchor_result: failed}}, {ask: deferrals_seen}]

  # The base link is approved only after the assistant's setup landed, with the owner session. When either ended without landing,
  # the item leaves the list, as it does when there is nothing to approve: waiting for it would leave Apply with nothing to press.
  - {id: drop_anchor, present: "started and has_anchor and anchor_result = waiting and (agent_result in [refused, failed] or (has_session and session_result in [refused, failed]))", effect: [{set: {anchor_result: none}}]}

  # ── Try again, on one item (`row_setup_apply__act.<item>`), only where another try can change the answer, never while it runs
  - {id: retry_identity, present: "started and not running and not owned and has_identity and identity_result in [refused, failed]", effect: [{set: {identity_result: waiting}}, {drop: [owner_probe]}]}
  - {id: retry_claim, present: "started and not running and not owned and has_identity and (claim_result = refused or (claim_result = failed and owner_probe = ok and owner_probe.kind in [fresh, too_old]))", effect: [{set: {claim_result: waiting}}, {drop: [owner_probe]}]}
  - {id: retry_join, present: "started and not running and path = existing and claim_result in [refused, failed]", effect: [{set: {claim_result: waiting}}, {drop: [join_seen]}]}
  - {id: retry_session, present: "started and not running and not owned and has_session and session_result in [refused, failed]", effect: [{set: {session_result: waiting}}, {set: {not_sent: false}}, {drop: [session_seen]}]}
  # The link: no answer may be tried again; a refusal is final for the credential presented (the hold is one use).
  - {id: retry_link, present: "started and not running and has_link and link_result = failed", effect: [{set: {link_result: waiting}}, {drop: [link_seen]}]}
  - {id: retry_age, present: "started and not running and has_age and age_result in [refused, failed]", effect: [{set: {age_result: waiting}}, {drop: [age_seen]}]}
  - {id: retry_visibility, present: "started and not running and has_visibility and visibility_result in [refused, failed]", effect: [{set: {visibility_result: waiting}}, {drop: [announce_seen]}]}
  - {id: retry_privacy, present: "started and not running and has_privacy and privacy_result in [refused, failed]", effect: [{set: {privacy_result: waiting}}, {drop: [options_seen]}]}
  # Scoring and traces: a refusal may be tried again; no answer is read once and never re-sent.
  - {id: retry_scoring, present: "started and not running and has_scoring and scoring_result = refused", effect: [{set: {scoring_result: waiting}}]}
  - {id: retry_traces, present: "started and not running and has_traces and traces_result = refused", effect: [{set: {traces_result: waiting}}]}
  # The assistant's setup: only after its wait ran out (`Check again`), never after no answer (CIRISAgent#1193).
  - {id: retry_agent, present: "started and not running and mode = agent and agent_result = refused and completion = ok and completion.kind = waiting_stopped", effect: [{set: {agent_result: waiting}}, {drop: [completion]}]}

  # The full digest, shown and hidden again, and copied. Nothing is sent.
  - {id: review_anchor_digest_show, present: anchor_known, effect: []}
  - {id: review_anchor_digest_copy, present: anchor_known, effect: []}

  # ── the ends
  - {id: review_finish_unclaimed, present: "stopped and not claimed", effect: [{set: {unclaimed_finish: true}}, {drop: [owner_probe]}]}
  - {id: review_owner_sign_in, present: "started and owned", effect: [{leave: true}]}
  - {id: review_open, present: finished, effect: [{leave: true}]}
  # Every item done: the app opens by itself, on the node's answer (never on a timer). Not a control.
  - {id: auto_open, present: "finished and all_done", effect: [{leave: true}]}
```

```yaml csd:code_gaps
- id: link-no-reread
  card: 'a link that got no answer is read back before the line says it did not land'
  code: 'OwnerLinkAnswer.Unanswered sets the item to failed, with Try again, and reads nothing: the node (0.7.8) has no route that lists an owner''s linked sign-ins (CIRISServer#1064). A client and server gap, host-local, not owed by the model (CIRISConstitution, 2026-12-13)'
  issue: 'CIRISClient#739'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SetupApply.kt
  open_while: 'OwnerLinkAnswer\.Unanswered -> set\(ApplyItem\.SIGN_IN_LINK, ItemOutcome\.Failed'
  blocked_on: 'CIRISServer#1064'
- id: options-no-reread
  card: 'privacy options that got no answer are read back (GET /v1/setup/options) before the line says they did not land'
  code: 'SetupOptionsWrite.NoAnswer sets the item to failed (Try again) and reads nothing: the node (0.7.8, src/setup_options.rs) answers that read with what can be chosen and its defaults, before a choice and after one, and never with what it keeps. Sending the same options again is harmless: they take the place of the ones before'
  issue: 'CIRISClient#739'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SetupApply.kt
  open_while: 'SetupOptionsWrite\.NoAnswer -> set\(ApplyItem\.PRIVACY, ItemOutcome\.Failed'
  blocked_on: 'CIRISServer: GET /v1/setup/options has to say which choices are kept'
```


What the page draws on a way in that the model doesn't follow (CSD-083 §2.6, the owner sets up the assistant alone):

```yaml csd5-draft
acts:
  # Before Apply, under the answers: the CIRIS ID, the sign-in and the privacy choices stay as they are.
  - {id: review_unchanged, effect: [], was: txt_setup_review_unchanged}
```

### 2.1.1 The sign-in reaches the owner, and the device stays signed in (CIRISClient#436)

**Why.** A desktop joined by code held a Google sign-in the node never tied to the owner. Its owner
session lapsed after 24 hours with the app closed, and the next Google sign-in reached an Observer
(CIRISServer#992). Two acts close that, both owned by CIRISServer#992 and both loopback only:

* **Only when there is something to link (`to_link`, CIRISClient#444).** The item is in the list, and
  its line is drawn, for a provider sign-in (on either path) and, on the add-a-device path, for a
  local account whose password was typed before "Already use CIRIS on another device?". A new CIRIS
  ID with a local account has nothing to link: its claim already carries the password, so there is no
  line, no `run_link` and nothing sent (`signInToLink`, `applyItems`). A device that joins without
  either has none too. The sign-in and the password are the wizard's answers, handed over with the
  rest (CSD-083 `hands_off`, `signin` and `password`).
* **The link (`link`, `run_link`).** Right after the owner session (the add-device session, or the
  claim's), the sign-in chosen at setup is presented: the held web sign-in while it lives (at the
  join; a hold is one use and lasts 30 minutes), else the provider's ID token (also when the node
  says the hold lapsed or was used), or, on the add-a-device path with a local account,
  `POST /v1/auth/owner/password`. A first-run sign-in the node held before it had an owner is
  written onto the owner by the node itself when the claim or join lands; presenting it again is
  harmless. An account may carry several sign-ins (Eric, 2026-12-13), but server 0.6.11 does not
  yet, so there `auth.oauth.link_taken` also answers a second provider; its line says only that the
  sign-in is already linked to an account, never whose. Each refusal id has its own line
  (`mobile.signin_link_*`); a refusal does not stop setup, and the session stands.
* **The gate.** `GET /v1/auth/signin-state` `owner_signin.{remember, link, owner_password}`, each
  true for a loopback caller on a node that has it. An older node has no `owner_signin` key; the
  item is then not run and its line goes (`link_result = none`), so setup ends exactly as before. A
  404 behind a yes is read the same way, as a defence only. Never a version string.
* **Stay signed in** is not this page's: once the app holds the session Apply handed it, it asks for
  a remember token like after every session (CSD-081 §4.2).

**Host-local, outside the model (CIRISConstitution, 2026-12-13).** The link, the held sign-in and
the remember token are state on this host that no peer sees and no row carries (`link` writes
`row: null`). CIRISConstitution's model has no state for them and owes none. Its one touch point is
the existing `node.claim` unclaimed → claimed: a held sign-in is host state while `unclaimed`, written
onto the owner at the owner binding that makes the node `claimed`. So the `link`, `link_result` and
`link_seen` cases are this card's own (the page's states, explored here); the four no test covers
(`link_seen`, a read the client does not make) sit in `uncovered_cases_baseline.json` as this client's
debt, not as anything owed by the model.

Where the model is coarser than the code: a provider sign-in is one value here, so the item is
listed for every one; the code lists it only when that sign-in still holds a hold or an ID token
(`signInToLink`), and takes the line away when the hold was already used and there is no token
(`runLink`). The model reaches the same page through `not_served` (`link_result = none`, no line).

### 2.2 What each line says, and where the model is coarser

Every line is drawn by `ApplyLine` (`row_setup_apply.<item>`, its status `__flag.<item>` valued
`waiting`, `pending`, `done`, `failed` or `skipped`, and Try again `__act.<item>`). A refusal is drawn
by the node's reason id from `en.json`, never from the wire's text, and an id the bundle has no
sentence for is drawn as "the node said no" (`ApplyWords.kt`). Only a node's confirmation is drawn
as done (#365).

**A write that got no answer is re-read, never taken as refused.** A CIRIS ID or a claim that got
no answer, or none within the 90 s an item may take, asks the node who owns it (`owner_probe`). An
owner found ends Apply on "sign in as the owner" (CSD-081's door), with no second claim. No owner
means the item did not land, with Try again. The read unanswered too stays "not known": the claim then
has no Try again, because it may have landed; the CIRIS ID keeps it, because a second try makes no
second one (the device names the key it already holds). A device too old to say who owns it says so,
with Try again for after its update. The assistant's setup that got
no answer is read back once (`setup_seen`) and never sent again (CIRISAgent#1193).

The held answers are read back once each, with the write not sent again by itself. An error with no
reason is read back as silence is, since it doesn't say whether the write landed either.

| the item | what the device is asked | it is there | it isn't |
|---|---|---|---|
| the age | `GET /v1/self/age` (`age_seen`) | the band that was sent: done | none on record: "No answer came back, and this device shows that it didn't happen.", with Try again |
| being visible | `GET /v1/config?prefix=net.announce_ownership` (`announce_seen`) | done | the same, with Try again |
| scoring | `GET /v1/self/consent/capacity-analysis` (`grant_seen`) | done | the same, and it is never sent again |
| traces | `GET /v1/config/traces.capture` (`capture_seen`) | done | the same, and it is never sent again |

A read that gets no answer either, or that finds something else (another age band), leaves the line at
"No answer came back, so this may not have happened."

An owner sign-in that got no answer leaves nothing to read. It is asked once more, 2 s later, before
the answers behind it are marked not sent, and what comes then counts (`session_seen`); on the
add-a-device path it is the joined session that is collected once more. A refusal is final at once: a
wrong password says so, in the sign-in page's own sentence.

**A refused claim is said, never drawn as no answer (CIRISClient#642).** A 4xx is a refusal,
and so is a 5xx that gives its reason. Apply asks who owns this device before it says anything:

* an owner found ends on "sign in as the owner", as after no answer: this claim may have landed all the
  same, or somebody claimed the device before;
* no owner, and the read unanswered or not served (`too_old`): the line says the reason. A final one
  (below) has no Try again; every other has;
* a 4xx with no reason says it was refused.

A 5xx with no reason is not a refusal: the claim may have landed, so it is read back as no answer is. No
owner found says that this device still has no owner, so the claim didn't happen (`claim.did_not_land`),
with Try again; the owner read unanswered too is "not known", with none.

The claim's words are about this device. The shared `claim.*` sentences are written for claiming another
one (CSD-085: "so the other device wasn't claimed"), so the line has its own for the reasons a person's
own claim meets (`OwnClaimRefusal`, `mobile.setup_claim_*`); any other id is drawn by the bundle's
sentence for it, and one with none as refused. The ids the app makes itself (`claim.did_not_land`, the
three owned outcomes and the rest) each have a sentence, which `ApplyOwnReasonsTest` holds. A
`Retry-After` on a refusal is not acted on: the person presses Try again.

**The wait.** The assistant's setup can be refused with "not yet" (the owner's standing is not
verifiable yet). The app asks again by itself, 2 s apart and doubling to 30 s, for at most five
minutes, with the line working. The model has no timer: it has the refusal when the window ran out
(`completion.kind = waiting_stopped`), and Try again (`retry_agent`), the one re-send there is.

**A claim the device holds is a wait too.** The claim can be answered with a wait token
(`auth.claim.waits_on_*`, `auth.claim.held`; `claim-remote` hands it back as `claim.target_refused` with
the token in `target_reason_id`): the device has the claim and can't confirm the owner yet. The line
stays working while Apply asks who owns the device, 2 s apart and doubling to 30 s, for at most a
minute. The claim is not sent again meanwhile, because each one signs one more owner binding that never
goes away. Once the device reads an owner the same claim is sent once more: for the person it belongs to
it writes nothing and finishes the first run (CIRISServer#1043), and for anybody else it is refused as
already claimed, which leads to the owner's sign-in. After a minute without an owner the line says "This
device has your claim and hasn't been able to confirm it yet. Wait a minute, then try again.", with Try
again. The model has no timer here either: it has that end, a refusal with Try again.

If the claim that finishes a held one gets no answer, asking who owns the device would say nothing new: it
read this owner before that claim was sent. Its first run is asked for instead (`GET /v1/setup/status`). Over:
there is an owner to sign in as, and Apply ends there. Still open: the line says that the claim waits. No
answer: it isn't known. The last two have Try again, because the same claim writes nothing more.

**Being visible can wait too.** The owner's statement can be held for a key the device doesn't have yet
(409 `auth.claim.waits_on_*`, `auth.claim.held`). The line then says that it waits, in the claim's sentence and
with Try again. It isn't sent again by itself: each one signs a statement more.

**Where the model is coarser than the code.**

* The claim's refusals `auth.claim.pin_invalid`, `already_claimed` and `wrong_node` have no Try
  again in the code (`CLAIM_FINAL_REFUSALS`); the model offers it on every refusal, which is wider.
* The owner session that failed because there was no password or token to sign in with
  (`NO_OWNER_SESSION`) has no Try again in the code; the model offers it on every failure.
* A held browser sign-in the node refused (`auth.oauth.hold_expired`, `hold_unknown`,
  `hold_wrong_provider`) has no Try again in the code: a hold is good for one use, so the same one can't
  be presented again, and the line says to sign in again. The model offers it on every refusal, which is
  wider.
* A joined session's pickup that the device refused (`add_device.session_*`) has no Try again in the
  code: a pickup is good for one use. The model offers it on every refusal, which is wider.
* A taken name (`self_identity.alias_held` over a key that isn't the one chosen) ends the CIRIS ID at
  once in the code, with that sentence: who owns the device isn't asked. The model asks after every
  refusal.
* A join waits for as long as this device answers that the request is out: the request has a time limit
  of its own. A device that says nothing about it for 90 s ends the item as no answer. The model has no
  timer: it has that end (`claim_result = failed`), and Try again, which sends no second request while
  the first may be out.
* A write and the read after it are one act here. `done` is also what a write that got no answer comes to
  when the device has it, and `failed` is what is left when the device doesn't have it or can't say; the
  `ask` in the act's `on_fail` is that read (`session_seen`, `age_seen`, `announce_seen`, `grant_seen`,
  `capture_seen`). Its answers as states of their own take the model past what the checker holds.
* The template's line and its digest are there from the moment the deferral to approve was found; while
  the app still looks for it, and after a failure that found none, there is no such line. The model
  draws it for every approval in flight or ended. The full digest and its copy button come with a tap on
  `review_anchor_digest_show`; the model draws them wherever the line is.
* `PRIVACY` is listed on every run; the code lists it only when there is
  something to send or keep (the node's options, the answer about sharing a rough location, a typed place on a device
  with no assistant, a device name).
* The hardware controls' values are not followed after Apply; the CIRIS ID item uses them.
* The add-a-device path's request and its match code are CSD-093's, drawn in step 1's section, where
  the request is normally sent; here the join is one write with one outcome (it sends the request only
  if none is live, then waits for the seat), and its owner session is the `session` item. While it
  waits, the code draws CSD-093's digits, words and state line under the item.
* **The joined session is kept only if it opens the owner's surface (CIRISClient#408).** The order is
  the node's (`src/add_device.rs`): the join seats this device, makes the node the person's
  (`node_owner: bound`), and only then reports `session: waiting`; the app that asked collects it once
  with the start's `session_pickup` (`POST /v1/setup/add-device/session`, within 15 minutes). Before
  the `session` item is done, Apply asks the route that answered 401 on Eric's laptop,
  `GET /v1/self/contact-code?nodes=none` ("Your devices are the owner's own surface"): it asks again
  while the node refuses (2 s doubling, at most a minute), and a session it still refuses is not handed
  to the app, and this device stops sending it. The item is then `failed` with "This device joined your
  CIRIS ID. Sign in here with your key." (`mobile.add_device_sign_in_with_key`), and Login shows that sentence instead of "sign in with
  the same credentials" (`banner_setup_complete_relogin`, `joinedWithoutSessionNotice`). No answer keeps
  the session (the launch check reads it). Tests: `SetupWizardTest.aJoinedSessionTheOwnersSurfaceRefuses…`,
  `aJoinedSessionTheNodeAcceptsAfterAMomentIsKept`, `onlyAJoinWithoutASessionPutsASentenceOnLogin`.
* **A joined session is not kept for a CIRIS ID recorded as under 18** (CC 3.2, CIRISClient#684;
  CSD-083 §2.5). Once the session opens the owner's surface, Apply reads the person's own age on record
  with it (`GET /v1/self/age`). The seat brings the person's keys and not that row: it comes over the
  mesh a moment later (0.7 to 2.5 s in five joins of two 0.7.8 servers), and until then the device
  answers that none is on record. So it is asked again each second while there is none, for at most
  20 s, with the line at work. Under 18 it lets the session go, and the `session` item is refused, with
  no Try again: "This CIRIS ID is recorded as under 18, and the person responsible for a device has to be
  an adult. You aren't signed in here. On your other device, open My devices and remove this one."
  (`mobile.add_device_adult_required`). The answers behind it are not sent, the assistant's setup is not
  sent either, and Login shows the same sentence. No age on record in that time, and no answer, keep the
  session; a row that comes later still changes nothing here. The
  model has this as any refused session, after which the assistant's setup still goes out. Test:
  `SetupReadBackTest.a_device_that_joined_a_ciris_id_under_18_keeps_no_session_and_sends_nothing_for_it`.
* **Under 18, Apply does not start** (CC 3.2; Eric 2026-12-11, CIRISClient#357; CSD-083 §2.5). The
  wizard refuses on step 1 and never hands such answers over; this page is still explored for them,
  and for them the press returns to step 1 (`review_refused`). In the code that is
  `SetupViewModel.apply` (the step with something outstanding is opened) and, as its own check,
  `SetupApplyRunner.start`, which starts nothing and lists no item. The earlier path (the claim
  skipped, the assistant's setup still sent and answering that it needs a steward) is gone, and so
  is the "Prefer not to say" answer that also took it.

**A bare 404 is not an outcome in the model** (`CSD5.md` §5.1: a route the node should serve and does
not is a defect, never a state). The code draws one as the refusal it is, with Try again.

### 2.3 The base link, once, after the claim

A 3.0 agent opens a base-link identity deferral at first boot. When its `context.proposed_base_link`
has `pre_approved: true` (the template is the root-signed manifest's, CC 2.7.11), the owner's claim
carries the approval: after the assistant's setup answered 200, Apply reads `GET /v1/wa/deferrals`
and, if exactly one pending base-link deferral is pre-approved, posts
`POST /v1/wa/deferrals/{id}/resolve` with `resolution: approve` and the deferral's own
`manifest_digest` as `base_link_digest` (CIRISAgent `routes/wa.py`; a mismatch is
`wa.base_link_digest_mismatch`). It runs once, only with the owner session Apply obtained. The line
says done only after a re-read shows the profile anchored (polled for at most 5 seconds), refused with
the agent's reason id, or not known (one re-read of the list, and the write is never re-sent). With
`pre_approved` false or absent, or more than one, nothing is approved and the line goes; the deferral
stays the normal Wise Authority card.

**Automatically, no user intervention (Eric, 2026-12-11; CIRISClient#410).** The agent opens the
deferral at boot, which can be after the claim; the claim then saw none and nothing ever approved it,
so it surfaced as a deferral on Eric's phone and laptop. Now:

* **At the claim**, when no base-link deferral is listed yet and the profile is not anchored, the item
  keeps looking every 3 s for at most 60 s (`ClaimAnchor.CLAIM_LOOK_MS`, inside the item's own 90 s
  budget) and approves it when it appears, by the same strict rules (task id
  `BASE_LINK_<digest16>_`, profile UNANCHORED, the `identity_change` digest equal to the proposal's,
  `pre_approved` the JSON boolean true). It stops at once when the profile is anchored or any
  base-link deferral (a custom template's included) is listed. **A run-without-AI setup looks once**
  (CIRISClient#434): that setup retires the agent that would open the deferral, so the 60 s look only
  held Apply on a port nothing answers; the next owner session still looks once (below).
* **The run-without-AI hand-off is recorded when the assistant's setup lands**, not when Apply
  finishes (CIRISClient#434): the app re-reads which backend serves right after `complete = done`, so
  an operator's pinned address that the hand-off retired is followed to the node by the waits while
  the later items run. The pin still wins while it answers (CIRISClient#52).
* **On every owner session** after that (launch, a renewal, a sign-in: each sets the session, and
  `BaseLinkFold` looks once), a matching pending pre-approved base link is approved with no screen,
  no tap and no line, at most once per node and digest in a run of the app (the guard the claim uses).
  This covers nodes already past the wizard.
* **The person's deferrals list never shows it** (`ClaimAnchor.shown`, Wise Authority, CSD-041). A
  custom template (`pre_approved: false`) is a normal Wise Authority review, unchanged.
* Nothing in the client decides or reports whether a template is verified: `pre_approved` is the
  agent's word (`template_verified` in CIRISAgent's `identity_profile.py`). An install whose agent
  files `pre_approved: false` for a shipped template goes to review; that is an agent fix.

Tests: `ClaimAnchorTest.atTheClaimTheFoldKeepsLookingForADeferralTheAgentOpensLater`,
`RunWithoutAiHandOffTest` (the hand-off's order, the one look, and following the node),
`theLookIsBoundedAndStopsAtOnceWhenThereIsNothingToWaitFor`,
`theNextOwnerSessionApprovesItSilentlyOncePerNodeAndDigest`,
`thePersonsDeferralsListNeverShowsAShippedTemplatesBaseLink`; the `new_id_with_agent` destination reads
the profile anchored.

**What the model says (CIRISConstitution at 92ebbf45; CC's reading of CC 2.7.11 and CC 3.1.5 on
2026-12-05).** The owner's act is `deferral:response:{outcome}`, verb attest, outcome `approved`,
`amendment_digest` the template's manifest digest. It widens by scope and its confirm is `if_widens`,
so the model asks for a confirmation showing the template's name, version and digest. CC 4.5.13's
held-answer rule reconciles that with Eric's ruling: choosing and installing the template's app
answers the approval before the claim; the answer is held, signed after the claim, and lapses if no
claim comes. Two conditions: the line shows the template's name, version and digest before or as the
row is signed (under the item's line, from just before the approval is sent, with the short digest in
it and the full one, exactly as sent, a tap away and copyable), and the held answer covers that digest only. The
checker binds a held answer to a Choice of the card, and installing the app is no Choice here, so the
block says `confirm: step` with the signing act `run_anchor` and the item's line as its cost.

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| make the CIRIS ID | `POST /v1/self/identity` | CIRISServer (`src/identity.rs`) | live |
| load one from a folder, after looking | `POST /v1/self/identity/inspect`, then `POST /v1/self/associate` | CIRISServer `src/identity.rs` | live |
| this device joins a CIRIS ID | `POST /v1/setup/add-device`, `GET /v1/setup/add-device` | CIRISServer `src/add_device.rs` | CSD-093's; cited |
| the claim PIN | the node's 0600 `claim_pin` file, never a route or a log (CIRISClient#184) | CIRISServer | read from the file only (`ClaimPinFile`) |
| claim the node | `POST /v1/setup/claim-remote` → `POST /v1/setup/root` | CIRISServer `src/claim_remote.rs`, `src/auth/bootstrap.rs` | live; a claim it can't confirm yet is answered with a wait token (§2.2) |
| who owns it already | `GET /v1/setup/owned-nodes`, then `GET /v1/setup/status` | CIRISServer `src/auth/bootstrap.rs` | live |
| the owner session | the claim's own; else `POST /v1/auth/login`; else the held provider token exchanged; a held browser sign-in is presented as `POST /v1/auth/native/{provider}` `{"hold": …}`; on the add-a-device path the seat's own, `POST /v1/setup/add-device/session`, kept only once `GET /v1/self/contact-code?nodes=none` opens to it (CIRISClient#408) | CIRISServer | live; the hold from 0.6.8 (CIRISServer#980) |
| the sign-in reaches the owner | `POST /v1/auth/oauth/link` `{provider, hold \| id_token}`; `POST /v1/auth/owner/password` `{password, username?}`; gated on `GET /v1/auth/signin-state` `owner_signin` | CIRISServer (`src/auth/oauth.rs`, `src/auth/remember.rs`) | live since 0.6.11 (CIRISServer#992); loopback only |
| the age answer | `POST /v1/self/age` | CIRISServer | live since 0.6.0 (`src/self_age.rs`; 0.7.7 `:177`), with the owner's session. `GET /v1/self/age` reads the band back (since 0.6.10 `adult` for an adult, before that `unknown`); Apply asks it after a write whose answer says nothing, and for the person a joined device belongs to (§2.2) |
| visible to the network | `POST /v1/federation/announce` | CIRISServer `src/claim_remote.rs` | live; a refusal is 409 `{error, reason_id}`: `federation.announce_refused`, the token of an owner's statement that waits (`auth.claim.waits_on_*`, `auth.claim.held`), or `setup_anonymous_requires_unannounced`; the line says the id, and for the ones that wait that it waits (§2.2)'s own sentence where the bundle has one, else "This was refused." A device that has just joined answers 500 until its ownership is proven (0.7.8: up to 14 s): asked again every 2 s, for half a minute, before it is read back. The read is the node's own setting, `GET /v1/config?prefix=net.announce_ownership`: the node writes it only once the owner's statement stands at `federation` (0.7.8 `src/claim_remote.rs:1894-1911`). `announced` on `GET /v1/setup/owned-nodes` can't tell: on a device that joined it is true from the join itself |
| the privacy options | `POST /v1/setup/options` | CIRISServer `src/setup_options.rs` | live (CSD-088 §3.1 is the contract) |
| the router question, before the app opens | `GET /v1/self/network/port-mapping`, `PUT /v1/self/network/port-mapping` `{enabled}` | CIRISServer `src/self_network.rs` | CSD-150's; cited |
| be scored | `POST` / `GET /v1/self/consent/capacity-analysis` | CIRISServer `src/capacity_consent.rs` | live on 0.6; withdrawing is CSD-039's |
| share traces | `PUT /v1/config/traces.capture`, read back with `GET` | CIRISServer | live; the full contract is CSD-039's |
| the assistant's setup, with the picked place (`location_city`, `location_region`, `location_country`, `location_latitude`, `location_longitude`, `timezone`) and in `enabled_adapters` the free tools that were drawn and are on (CSD-083 §2.7) | `POST /v1/setup/complete`, `GET /v1/setup/status` | CIRISAgent | live, not idempotent (CIRISAgent#1193); 0.6 answers 409 `owner_not_verifiable` until the owner binding is verifiable (unverified, CIRISAgent, provisional) |
| the base link | `GET /v1/wa/deferrals`, `POST /v1/wa/deferrals/{id}/resolve` | CIRISAgent `routes/wa.py` | live |

**Visible to the network is an authorize, and whether it should be a supersede is open.** The
announce signs a NEW owner binding (`delegates_to`) at `federation` and leaves the `self` one
standing (`promote_owner_binding_to_federation`, CIRISServer v0.7.5 `src/auth/ownership.rs:1584-1598`,
`:1706-1725`, called from `src/claim_remote.rs:1821`); the source says it is deliberately not
persist's `supersedes` widening, because a peer that never held the `self` row would then find the
node owned by no one. So the card writes an authorize at `federation`, entered at `self`. The
route's doc comment (`src/claim_remote.rs:1740-1741`, "from `cohort_scope: self` to `federation`")
reads as a supersede, and this card said supersede until it was read against the code. The pinned
cell confirms both verbs when they widen (authorize `widens: by_scope`, supersede
`by_scope_change`, each `confirm: if_widens`), so the confirm in front of it, the answer held from
Private, does not move. Whether widening an owner binding should supersede the `self` one rather
than stand beside it is CIRISConstitution's owner's to say (CSD-132 §6, 3 records the same
question for the per-node announce); until CC rules, this card follows the source.

## 4. QA

Read from source, not observed on a node: every `where:` and branch above. The card-driven runner
(`python3 -m testing.gate.first_run`) plans and drives this page from the model; the destinations
`new_id`, `new_id_with_agent` and `not_claimed` end here (the under-18 refusal ends on step 1, CSD-083). The view model is covered
by `SetupWizardTest`, the claim's request, its outcomes and its words on a real socket by
`ClaimRefusalWireTest`, the screens by `SetupScreensTest`, every line's outcome on the drawn page by
`SetupCompletionCasesTest`, and what is read back, the wait of a held claim, the facts before the press and
the template's line by `SetupReadBackTest`, whose reads `SetupEndWireTest` holds on a real socket (each
names the cases it covers with `csd-case:`).
