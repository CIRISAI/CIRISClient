# CSD-066 — Child Safety (the protective posture, and the opt-in that must never be silent)

**CSD**: CSD-066 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.4) · **Origin**: the Locked Spec, wave 1
**Flow**: `testing/flows/drafts/csd-066-child-safety.yaml` (the form and the two modes, floor
`>=0.5.224`) and `csd-066-child-safety-states.yaml` (the posture subject, the four watchlist
states, the confirms and the typed refusal — `client: unreleased`)

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person sees the protective posture their identity is under, and a
`moderate`-holder can turn a content watchlist on for ONE group they moderate —
with the three limits of that mechanism stated where they cannot be scrolled
past.** Serves **Non-maleficence** and **Transparency**.

The honest framing is the feature, not the packaging. CC 4.5.7 makes three
things normative and the card carries all three in a banner it renders first:
a watchlist is **opt-in, per-group, NEVER global**; detection runs only at the
publish/share seam and **cannot reach CC 5.2 self/family private content**; the
hashes are **operator-provisioned** and the NCMEC report is the operator's duty,
not the fabric's. A surface that implied otherwise would be claiming
bulk-scanning the framework refuses.

CC 4.5.7 also makes a fourth thing normative — **audit, never silent** — and
that one is not on this card at all (§2.2).

## 2. Surface (what)

```yaml csd:surface
surface: child-safety
screen: ChildSafety
```

`nav_map` derives `destination_me -> nav_me_safety`, the entry's one card
(CSD-149 §2.7: Me › age and safety; its watchlist opt-in belongs on a group's
page, §2.8). The deleted grid placed it for `ALL` five circles, until
CIRISClient#547; that placement was half right and half wrong; §2.3.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "age_assurance:{level}:{band}:{version}"
    bind: {level: provider, band: adult, version: v1}
    use: display-only
    type: "enum[adult,minor]"
    example: "adult"
    renders: "Adult posture — content gates are off for this identity"
    tag: txt_posture_band
  - ceg: "age_self_declared:band:{band}:{version}"
    bind: {band: adult, version: v1}
    use: display-only
    type: bool
    example: true
    renders: "Self-declared and unfalsifiable. A misdeclaration routes to adjudication, never to slashing."
    tag: txt_posture_self_unfalsifiable
  - ceg: "watchlist:{id}"
    bind: {id: iwf-2026q3}
    use: emit
    type: string
    example: "iwf-2026q3"
    renders: "Watchlist id — iwf-2026q3"
    tag: input_watchlist_id
  - ceg: "cw_class:{class}"
    bind: {class: csam}
    use: emit
    type: "enum[csam,other_content]"
    example: "csam"
    renders: "the class radio — CSAM / Other content. CSAM additionally requires the takedown duty."
    tag: class_csam
  - ceg: x_private:watchlist_mode
    use: emit
    type: "enum[alert_only,enforce]"
    example: "alert_only"
    renders: "the mode radio — Alert only / Enforce"
    tag: mode_alert
  - ceg: x_private:watchlist_group_key_id
    use: emit
    type: string
    example: "wa-grp-4f19c2"
    renders: "The group this applies to. One group. There is no all-groups."
    tag: input_watchlist_group
  - ceg: x_private:watchlist_enables
    use: display-only
    type: "list[string]"
    example: ["iwf-2026q3 (CSAM, ALERT_ONLY)"]
    renders: "Currently on for this group — one line per enable (row_watchlist_enable_{i}), and under them the line that the node serves no attester or timestamp (txt_watchlist_audit_missing)"
    tag: list_watchlist_enables
  - ceg: "hard_case:{kind}"
    bind: {kind: watchlist_enabled}
    use: display-only
    type: string
    example: "wa-mod-9b02 turned iwf-2026q3 on, 2026-09-04T11:02:19Z"
    renders: "Who turned this on, and when — the CC 4.5.7 enablement record"
    tag: "proposed:row_watchlist_enablement_audit"
  - ceg: "hard_case:{kind}"
    bind: {kind: watchlist_match}
    use: display-only
    type: int
    example: 3
    renders: "3 matches since this was enabled"
    tag: "proposed:txt_watchlist_match_count"
```

`watchlist:{id}`, `cw_class:{class}` and `hard_case:{kind}` are **non-reserved**
(`node`/CIRISNodeCore, CC 3.1.9.4 and 3.1.9.2), so `emit` loads. The two
`age_*` families **are** reserved — `witness-reserved, subject-not-self` at
CC 3.4.11 — which makes `display-only` checkable rather than promised: this card
shows a band and cannot mint one, and an `emit` on either would fail the load.
That is the right shape: the person whose age it is cannot be the witness.

**`x_private:watchlist_mode` is private-use on purpose.** Alert-only versus
enforce decides whether a match fires a `takedown_notice`, and no registry family
carries it — it rides the watchlist config. Naming it `x_private:` says so
rather than borrowing a prefix that means something else.

```yaml csd:states
populated: {tag: list_watchlist_enables, renders: "the enables for this group, each with its class and mode; who turned it on is NOT served (§3), and the card says so under the list"}
empty:     {tag: txt_watchlist_none, renders: "Nothing is watched in this group. Default is off, and it stays off until a moderator turns it on. — only when the node answered with an empty list"}
loading:   {tag: spinner_watchlist, renders: "the frame with a progress affordance; the honesty banner stays up, and the previous group's list is dropped"}
error:     {tag: watchlist_error, renders: "ReadFailureBlock (tagPrefix watchlist; watchlist_not_on_this_node for an absent route) and, for a read that got no answer, txt_watchlist_error_note: This is not a report that nothing is watched — the read did not answer."}
```

**All four exist, plus a fifth.** An empty list, a failed read and a group that
was never asked about must never all render as *nothing at all* below a banner
that says detection is off by default. The read is a typed `WatchlistRead`
(NotAsked / Loading / Loaded / Failed) and each renders its own tag; the
never-asked state is `txt_watchlist_not_asked`. A new read
clears the last group's list first, and so does typing a different group key,
so a stale "nothing watched" cannot sit under a key it was not read for.
`SafetyCardTest` pins the typed read.

**Whose posture.** The posture is the PERSON's: the subject is the
bound owner's fed-ID from `GET /v1/setup/owned-nodes` `owner`, and only an
unclaimed node falls back to its own signer key — said on the card
(`txt_posture_subject`, "your federation ID" vs "this node's own key"). A failed
posture read is `posture_error` / `posture_not_on_this_node`, never
"unknown". The status and age-assurance reads are served by the node to any
caller; the card asks about its resolved subject only and offers no key field.

**A write confirms with three facts.** Enable opens a `ConfirmSheet`
(`sheet_watchlist_enable`): the group, what changes, and who signs (the
moderate-holder, which this app cannot yet be — see §3). Disable opens one too
today, in the destructive tone, and says the node records it as a withdrawal —
never silent; whether it should open one is open (§2.4, the draft). A write the node refuses is typed:
`watchlist_write_unsigned` for the 401 (the node wants the holder's request
signature; not a wrong password), `watchlist_write_not_holder` for a 403,
`watchlist_write_refused` for any other refusal with its `reason_id`.

### 2.1 The one state that is drawn honestly

The posture block does separate its zero: `ChildSafetyScreen.kt:129` shows a
progress indicator while `statusLoading`, and `AgeBand` null renders
`mobile.child_safety_posture_unknown` (on a 0.6 node,
`mobile.child_safety_posture_none_recorded`, §2.5) rather than defaulting to adult. That is
the ConstitutionalScreen killswitch rule (CSD-003 §2) applied here, and it is why
the age half of this card needs tags rather than a rewrite.

### 2.2 The CC clause this card does not implement

> **Audit — never silent (normative).** Enabling a watchlist emits
> `hard_case:watchlist_enabled:{group}` — who turned it on + which list; **every
> match** emits `hard_case:watchlist_match:{group}`. Enablement and matches are
> on the record, always. — CC 4.5.7

Neither is rendered. The enables list prints `id (class, mode)` and nothing
about who enabled it, when, or whether anything has matched. A watchlist that
is on and has never been attributed to a person is the posture the separation-
of-powers table exists to prevent: the authority's opt-in is the only thing
standing between the operator's hash database and a group's content, and the
card does not say whose opt-in it was.

The **CSAM-disable non-silent floor** is the sharper half. CC 4.5.7 bars silent
removal of a CSAM list — disabling must be an audited `withdraws` that emits the
disable variant. `btn_watchlist_disable` sends `enabled=false` for whichever
class the radio is on, behind the same confirm for every class: there is no
different treatment for CSAM, and no record shown afterwards. The
node may well emit the attestation; the *person* gets no more friction and no
more evidence for turning off CSAM detection than for turning off anything else,
and "a predator-operator cannot turn it off without leaving a trace" is a claim
about a trace nobody is shown.

### 2.3 The placement is right for half the card and wrong for the other half

The card is two cards. `ALL` five circles is correct for the **protective
posture** — age assurance is a property of *this identity*, it is what gates
content anywhere, and Just me is exactly where a person should find it.

`ALL` is wrong for the **watchlist**. CC 4.5.7 scopes a watchlist to a group its
`moderate`-holder opts in for, and states in the same clause that detection
"cannot reach CC 5.2 self/family private content". So in Just me and in Family
the control is offered where, by construction, it can never apply — and it is
offered under a banner whose second line says so. A person can type their own
key into `input_watchlist_group` and press Enable; the node will refuse, and the
refusal will be the first thing that tells them.

**Recommended:** split the surface. Posture stays at `Tab.SAFETY, ALL`; the
watchlist moves to `Tab.SAFETY, NEIGHBOURS_OUT` — the same set Moderation
carried in the deleted grid, for the same reason (CSD-149 §2.8 since decided:
the posture under Me, the watchlist's opt-in on the group's page): a duty is held over a
community, and there is no community in the first two circles.

### 2.4 The screen as a function of its inputs (CSD/5)

The blocks below are the screen as built, on a 0.5 node and on a 0.6 node, as a
function of what the node answered and what the person typed or opened.
`packaging/check_csd5.py` walks every state they allow and checks the thirteen
laws in each (`FSD/CSD5.md`). Nothing here is observed on a node: every `where:`
is read from the server source (§3). A 0.6 node differs from a 0.5 node only in
what it answers, with no other change to the screen (§2.5): the watchlist read and
write are not served, so they reach the model as `not_mounted` (an id-less 404) and as
a refused write. The status read is not served either, and the client then asks
`GET /v1/self/age`; the model has `not_mounted` there only when both failed. The age
statement is served.

**Tags.** `kotlin:` names `ChildSafetyScreen.kt`, which draws every tag this card
names. The tags the Kotlin has today are its own and are listed under `was:`. Those
of `ReadFailureBlock` and of the `ConfirmSheet`s are built from a `tagPrefix`, which
the scan expands (`FSD/CSD5.md` §6, item 6), so they stand there too; this table has
them side by side.

| derived (this model) | the Kotlin today |
|---|---|
| `state_child_safety_status__<state>` | `spinner_posture`, `posture_error`, `posture_not_on_this_node`, `txt_posture_band` |
| `state_child_safety_watchlist_read__<state>` | `txt_watchlist_not_asked`, `spinner_watchlist`, `watchlist_error`, `watchlist_not_on_this_node`, `txt_watchlist_none`, `list_watchlist_enables` |
| `sheet_child_safety_restate_sheet` and its slots | `sheet_age_state`, `age_state_fact_1..3`, `btn_age_state_confirm`, `btn_age_state_cancel` |
| `sheet_child_safety_enable_sheet` and its slots | `sheet_watchlist_enable`, `watchlist_enable_fact_1..3`, `btn_watchlist_enable_confirm`, `btn_watchlist_enable_cancel` |
| the disable sheet (draft, below) | `sheet_watchlist_disable` and the same slots |
| `posture_subject_error`, `posture_subject_not_on_this_node` (the inline failure under an unresolved subject) | built from `tagPrefix = "posture_subject"`; the model draws both as `subject = failed` |

```yaml csd:inputs
context: []
local:
  group:    {type: text}
  wid:      {type: text}
  cls:      {type: enum, values: [other_content, csam]}
  mode:     {type: enum, values: [alert_only, enforce]}
  # which band the restate sheet is open for; none = the sheet is closed
  band_ask: {type: enum, values: [none, adult, minor]}
  # How the last watchlist write ended. The node's reason (401, 403, other) is not
  # modelled: a refusal is an answer, and a write with no answer is its own outcome.
  wout:     {type: enum, values: [none, ok, refused, unanswered]}
  # How the last band statement ended.
  aout:     {type: enum, values: [none, ok, refused, unanswered]}
  # the short line under the form: a press the code answers itself
  error_line: {type: bool}
  # the success line after a watchlist write
  msg_line: {type: bool}
reads:
  # Whose posture this is: GET /v1/setup/owned-nodes (`owner`, null when unclaimed;
  # src/auth/bootstrap.rs `OwnedNodesResponse`), then GET /v1/federation/self-key-record
  # for the node's own key (src/federation_admin.rs `self_key_record`: 200 with the
  # `key_id`; since 0.6.0 also 404 `federation.self_key_record_not_held` and 503
  # `federation.self_key_record_unreadable`). A failure of it, with no owner to
  # fall back on, is a failed read of whose posture this is, never "no identity".
  # A failure of the first is `failed`. Both are served on 0.5 and 0.6.
  subject:
    via: {verb: GET, path: /v1/setup/owned-nodes}
    of: []
    carries:
      who:    {type: enum, values: [owner, node]}
      # the node's own key answered; it is also the signer of a watchlist write
      signer: {type: bool}
    where:
      # who = node is the fallback and needs the node key.
      - "subject.who != node or subject.signer"
  # GET /v1/safety/status/{key_id}: always 200 on 0.5 (src/safety/age.rs `safety_status`,
  # which sends `age_assurance` null when no band is on record and a `honesty` block
  # whose `self_level_unfalsifiable` is always true). Not mounted on 0.6: an id-less
  # 404, and the client then asks GET /v1/self/age and draws the owner's own band
  # (§2.5): `answered` too. When both fail it is the first failure: a bare 404 is
  # `not_mounted`, any other is `failed`.
  status:
    via: {verb: GET, path: "/v1/safety/status/{key_id}"}
    of: []
    carries:
      kind:          {type: enum, values: [answered, not_mounted]}
      band:          {type: enum, values: [none, adult, minor]}
      unfalsifiable: {type: bool}
    where:
      - "status.kind = answered or (status.band = none and not status.unfalsifiable)"
      # the node sends `self_level_unfalsifiable: true` as a literal (age.rs `safety_status`)
      - "status.kind = not_mounted or status.unfalsifiable"
  # GET /v1/safety/watchlist/{group_key_id}: always 200 on 0.5 (src/safety/watchlist.rs
  # `list_enables`: `enables` may be empty). Not mounted on 0.6.
  watchlist:
    via: {verb: GET, path: "/v1/safety/watchlist/{group_key_id}"}
    of: [group]
    carries:
      kind: {type: enum, values: [answered, not_mounted]}
      any:  {type: bool}
    where:
      - "watchlist.kind = answered or not watchlist.any"
# Both writes are instantaneous in the model: the screen draws a spinner and disables
# the buttons while one is in flight, which the model does not follow (gap
# busy-disables-without-reason says what the code does).
writes:
  # POST /v1/safety/watchlist, enabled=true. 0.5: the row is `watchlist:{id}` (a scores
  # attestation, promoted to federation tier, src/safety/watchlist.rs `enable_watchlist`).
  # The node wants the moderate-holder's own request signature, which this client does
  # not produce (§3). 0.6: not mounted.
  watchlist_enable:
    via: {verb: POST, path: /v1/safety/watchlist}
    sends: [group, wid, cls, mode]
    row: {family: "watchlist:{id}", verb: attest, scope: federation}
    confirm: true
  # POST /v1/self/age {band}: the owner session; the node signs the subject's own row. Since
  # 0.6.0 it places it at `self` (src/self_age.rs), where CC's cell asks for no confirm
  # (CSD-147 `record_age`). The `row:` below is the 0.5 one, at federation tier
  # (src/claim_remote.rs `set_age_self`), and with it the sheet the screen opens on every
  # node, until it is settled whether a statement that is never undone has a way back
  # (gap age-asks-first-for-a-row-kept-at-self).
  restate:
    via: {verb: POST, path: /v1/self/age}
    sends: [band_ask]
    row: {family: "age_self_declared:band:{band}:{version}", verb: attest, scope: federation}
    confirm: true
defs:
  owner_known: "subject = ok and subject.who = owner"
  band_known:  "status = ok and status.kind = answered and status.band != none"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ChildSafetyScreen.kt
instances:
  - {id: honesty, primitive: CardShell, was: banner_child_safety_honesty}
  - id: subject
    primitive: StateBlock
    of: subject
    states:
      idle:    "subject = idle"
      loading: "subject = pending"
      error:   "subject = failed"
      populated: "subject = ok"
    was: {loading: state_posture_subject_loading, error: [txt_posture_subject_unresolved, posture_subject_error, posture_subject_not_on_this_node], populated: txt_posture_subject}
    was_why: "a failed read of whose posture this is is one state; the code draws a line and then the inline failure under it, with one tag for a 404 and one for any other failure, and the model does not tell those two apart"
  - id: status
    primitive: StateBlock
    of: status
    present: "subject = ok"
    states:
      loading:          "status = pending"
      error:            "status = failed"
      not_on_this_node: "status = ok and status.kind = not_mounted"
      empty:            "status = ok and status.kind = answered and status.band = none"
      populated:        band_known
    was: {loading: spinner_posture, error: posture_error, not_on_this_node: posture_not_on_this_node, empty: txt_posture_band, populated: txt_posture_band}
  - {id: unfalsifiable, primitive: FieldRow, of: status, present: "subject = ok and status = ok and status.kind = answered", was: txt_posture_self_unfalsifiable}
  # The restate lines: the buttons are the owner's; anyone else is told why not.
  - {id: needs_owner, primitive: FieldRow, of: subject, present: "subject = ok and subject.who != owner", was: txt_age_state_needs_owner}
  - {id: restated, primitive: FieldRow, present: "aout = ok", was: txt_age_state_recorded}
  - {id: restate_refused, primitive: FieldRow, present: "aout = refused", was: txt_age_state_failed}
  - {id: restate_unanswered, primitive: FieldRow, present: "aout = unanswered", was: txt_age_state_unanswered}
  - id: restate_sheet
    primitive: ConfirmSheet
    while: "band_ask != none"
    shows: [band_ask]
    confirm:
      - set: {aout: none}
      - set: {error_line: false}
      - set: {msg_line: false}
      - issue: restate
        on_ok:      [{set: {band_ask: none}}, {set: {aout: ok}}, {ask: status}]
        on_refused: [{set: {band_ask: none}}, {set: {aout: refused}}]
        on_fail:    [{set: {band_ask: none}}, {set: {aout: unanswered}}, {ask: status}]
    was: {root: sheet_age_state, fact_1: age_state_fact_1, fact_2: age_state_fact_2, fact_3: age_state_fact_3, note: age_state_note, confirm: btn_age_state_confirm, cancel: btn_age_state_cancel}
  - {id: group_field, primitive: Field, var: group, on_change: [{drop: [watchlist]}], was: input_watchlist_group}
  - {id: id_field, primitive: Field, var: wid, was: input_watchlist_id}
  - {id: class_choice, primitive: Choice, var: cls, was: [class_other, class_csam]}
  - {id: mode_choice, primitive: Choice, var: mode, was: [mode_alert, mode_enforce]}
  - id: watchlist_read
    primitive: StateBlock
    of: watchlist
    states:
      idle:             "watchlist = idle"
      loading:          "watchlist = pending"
      error:            "watchlist = failed"
      not_on_this_node: "watchlist = ok and watchlist.kind = not_mounted"
      empty:            "watchlist = ok and watchlist.kind = answered and not watchlist.any"
      populated:        "watchlist = ok and watchlist.kind = answered and watchlist.any"
    was: {idle: txt_watchlist_not_asked, loading: spinner_watchlist, error: watchlist_error, not_on_this_node: watchlist_not_on_this_node, empty: txt_watchlist_none, populated: list_watchlist_enables}
  # Only under a read that got no answer: a device without the route has said what it has (`not_on_this_node`).
  - {id: read_failed_note, primitive: FieldRow, present: "watchlist = failed", was: txt_watchlist_error_note}
  - {id: enable_row, primitive: ItemRow, of: watchlist, per: enable, present: "watchlist = ok and watchlist.kind = answered and watchlist.any", was: "row_watchlist_enable_$i"}
  - {id: audit_missing, primitive: FieldRow, of: watchlist, present: "watchlist = ok and watchlist.kind = answered and watchlist.any", was: txt_watchlist_audit_missing}
  - {id: write_refused, primitive: FieldRow, present: "wout = refused", was: [watchlist_write_unsigned, watchlist_write_not_holder, watchlist_write_refused], was_why: "a refused watchlist write is one state; the code draws a block per refusal (401, 403, any other) and the model keeps only that the node answered no, since the node's reason is not modelled"}
  - {id: write_unanswered, primitive: FieldRow, present: "wout = unanswered", was: watchlist_write_error}
  - {id: error_note, primitive: FieldRow, present: error_line, was: txt_child_safety_error}
  - {id: message_note, primitive: FieldRow, present: msg_line, was: txt_child_safety_message}
  - id: enable_sheet
    primitive: ConfirmSheet
    while: "group != blank and wid != blank"
    shows: [group, wid, cls, mode]
    confirm:
      - set: {wout: none}
      - set: {error_line: false}
      - set: {msg_line: false}
      - issue: watchlist_enable
        on_ok:      [{set: {wout: ok}}, {set: {msg_line: true}}, {ask: watchlist}]
        on_refused: [{set: {wout: refused}}]
        on_fail:    [{set: {wout: unanswered}}, {ask: watchlist}]
    was: {root: sheet_watchlist_enable, fact_1: watchlist_enable_fact_1, fact_2: watchlist_enable_fact_2, fact_3: watchlist_enable_fact_3, note: watchlist_enable_note, confirm: btn_watchlist_enable_confirm, cancel: btn_watchlist_enable_cancel}
```

```yaml csd:acts
acts:
  # The screen asks for whose posture it is and for the posture when it is composed
  # (LaunchedEffect). The code asks for the posture after the subject answers; the
  # model asks both at once, which draws the same: the posture and the unfalsifiable
  # note are drawn only once the subject has answered.
  - {id: compose, present: "subject = idle", effect: [{ask: subject}, {ask: status}]}
  - {id: state_adult, present: owner_known, effect: [{set: {band_ask: adult}}, {open: restate_sheet}], was: btn_age_state_adult}
  - {id: state_minor, present: owner_known, effect: [{set: {band_ask: minor}}, {open: restate_sheet}], was: btn_age_state_minor}
  # With a group key the read is asked; with none the code asks nothing and draws
  # the error line.
  - {id: watchlist_refresh, present: "group != blank", effect: [{set: {error_line: false}}, {ask: watchlist}], was: btn_watchlist_refresh}
  - {id: watchlist_refresh_blank, present: "group = blank", effect: [{set: {error_line: true}}], was: btn_watchlist_refresh}
  # The code issues only with a group, an id and the node's own key; otherwise it draws
  # the error line. It opens the sheet first and refuses after the confirm (gap
  # enable-from-blank-form); the model states the correct press.
  - {id: enable, present: "group != blank and wid != blank and subject = ok and subject.signer", effect: [{open: enable_sheet}], was: btn_watchlist_enable}
  - {id: enable_refused, present: "group = blank or wid = blank or not (subject = ok and subject.signer)", effect: [{set: {error_line: true}}], was: btn_watchlist_enable}
```

**What the model says.** Enable is `confirm: true`: CC's `transitions.json` cell
for `watchlist:{id}` attest is `confirm.when: if_widens` and `widens.when:
by_scope`, and the row lands at federation tier, so it widens and is sent only
from the sheet's confirm. The age statement is `age_self_declared:band:{band}:{version}`
attest, the same cell shape. The model reads it at federation tier, where a 0.5 node
puts it, so it is confirmed too. Since 0.6.0 the row stays at `self`, and by the cell
alone it would be one press. The cell also says that a withdraw undoes it, which no
longer holds for a minor band: since 0.6.10 the lowest of a person's own statements is
what is read, whatever they state or withdraw later. Which of the two decides is open
(gap `age-asks-first-for-a-row-kept-at-self`). Both sheets state what they send under
`shows:`.

**The read of a group is about that group.** Typing a different group key drops
the list and the empty line (the Field's `on_change`), so what is drawn is
never an answer about another key (L11).

**A write the node did not answer is not a refusal** (L3, `failed_as_refused`).
An age statement the node refused (a 4xx answer) reads "not recorded". One it
answered with a server error (5xx), or did not answer at all, reads "it is not
known whether it was recorded" (`txt_age_state_unanswered`), and the posture is
read again, so what is drawn afterwards is what the node holds. A watchlist
write answered 5xx or not answered is drawn the same way (`watchlist_write_error`,
"no answer") and the list is read again; a 401 and a 403 are refusals and the
list is left as it was. The model draws `restate_unanswered` and
`write_unanswered` apart from the refusals.

**An answer is dropped when its key was edited in flight.** A watchlist read, or
the answer to a watchlist write, that returns after the group key was edited is
not drawn: it is about another group (L11). The model's writes are
instantaneous and cannot show this; the unit tests in `SafetyCardTest` pin it.

**What the model leaves out.** Its two writes are instantaneous, so the pending
state is not modelled: the progress line while a band statement is in flight
(`spinner_age_state`) is drawn by the code and claimed by no instance, and the
buttons' disabled state while a write is in flight is the gap
`busy-disables-without-reason`.

**Whose posture is not yet known.** Until the node has answered, the posture
block draws a progress line (`state_posture_subject_loading`), never a statement about
identity. The node always answers with a key, so a failed read of the node's own
key with no owner to fall back on is a failed read of whose posture this is
(`txt_posture_subject_unresolved`, "the node did not answer"), and is drawn as
that. After a stated band, a minor sees that protective defaults are active and
an adult sees only that the age range is set.

**The disable write is a draft.** Turning a watchlist off puts down a
`watchlist:{id}` withdraw. CC's cell for a withdraw is `confirm: false`, so the
gate refuses a confirm in front of it (L6), and the code puts one there, in the
destructive tone, for every class including CSAM. Whether disabling a CSAM list
takes one step or a confirm is a ruling nobody has made for this row; the
rulings in force name messages and files, not watchlists. The block stays out of
the gate until it is made (**open: Eric, with CIRISConstitution; §6**).

```yaml csd5-draft
# When the fence is lifted: add `disabling: {type: bool}` to the locals.
inputs:
  local:
    disabling: {type: bool}
writes:
  # CC's cell: withdraw is confirm false, so a sheet here fails the gate. The code
  # asks for the confirm; CC 4.5.7 requires only that the withdraw is audited.
  watchlist_disable:
    sends: [group, wid, cls, mode]
    row: {family: "watchlist:{id}", verb: withdraw, scope: federation}
    confirm: true
acts:
  - {id: disable, present: "group != blank and wid != blank and subject = ok and subject.signer", effect: [{open: disable_sheet}], was: btn_watchlist_disable}
view:
  - id: disable_sheet
    primitive: ConfirmSheet
    while: "group != blank and wid != blank"
    shows: [group, wid, cls, mode]
    confirm:
      - set: {wout: none}
      - set: {error_line: false}
      - set: {msg_line: false}
      - issue: watchlist_disable
        on_ok:      [{set: {wout: ok}}, {set: {msg_line: true}}, {ask: watchlist}]
        on_refused: [{set: {wout: refused}}]
        on_fail:    [{set: {wout: unanswered}}, {ask: watchlist}]
```

**Open questions** (decides: CIRISConstitution and Eric). (a) CC 4.5.7 requires a
CSAM watchlist disable to be an audited `withdraws`; the `transitions.json` cell
for a `watchlist:{id}` withdraw says `confirm: false`. Is turning a watchlist
off one step for every class, or does the CSAM class (or every class) take a
confirm, as the code does now? (b) If one step, are the cell's roles (`author`,
`subject`) right, given the source admits a disable on `moderate` (CSAM also
`takedown`) over the group, not on authorship? (c) CC 4.5.7 says the disable
"emits the disable variant": the source writes the withdraw and no `hard_case`
event, so is the withdraw alone the audit?

### 2.5 On a 0.6 node (edition 2)

A 0.6 node says `"edition": 2` on `GET /v1/federation/conformance`. This card's
screen does not read it and does not need to for the reads: the node answers
what it serves and 404s the rest.

* **Not served on 0.6** (no route registers any of them; CIRISServer
  `FSD/SERVER_0_6_REV1_PARKED.md`: `safety` parked):
  `GET /v1/safety/status/{key_id}`, `GET /v1/safety/age-assurance/{key_id}`,
  `POST /v1/safety/age-assurance`, `GET /v1/safety/watchlist/{group_key_id}`,
  `POST /v1/safety/watchlist`. All five are `0.6: pending (CIRISServer)`
  (CIRISServer#123, #665) and this card states no 0.6 shape for any of them.
* **Served on 0.6, same shape:** `GET /v1/setup/owned-nodes` (loopback only;
  `owner`, null when unclaimed; `src/auth/bootstrap.rs:1846`). **Served in a new
  shape:** `GET /v1/federation/self-key-record` answers
  `{key_id, format: "edition2:key:record", statement_hex}`, or 404
  `federation.self_key_record_not_held` or 503
  `federation.self_key_record_unreadable` (`src/federation_admin.rs:151`); the
  client reads its `key_id`, as before.
* **Served since 0.6.0: the owner's own age statement** (`src/self_age.rs`,
  read at 0.6.0 and at 0.7.8; measured on an iPhone node reporting 0.6.5,
  2026-12-09: both answer 401 `auth.owner_gate.missing_bearer` without a
  bearer, and the screen's write was accepted). `POST /v1/self/age`, owner
  session, `{"band"}` with band one of `minor`, `under_13`, `13_15`, `16_17`,
  `adult`; the row is signed by the owner's own key and stays at `self`. And
  `GET /v1/self/age`, owner session, answering
  `{band, of, source: "self_declared"}` for the caller's own band only. The
  read is the node's READING of the statements, not an echo. Since 0.6.10 it is
  the lowest band among the person's own statements: `adult` for a person who
  only ever stated adult, and a minor band stays once stated, whatever is stated
  or withdrawn later. Before 0.6.10 the newest statement counted, and a stated
  `adult` read `unknown`. On both the coarse `minor` reads `under_13`, and with
  no statement the read is `unknown`.
* **What the person sees on a 0.6 node.** The honesty banner, whose posture it
  is, and then the posture block. The status read asks the 0.5 aggregate
  first; when that fails it asks `GET /v1/self/age` and draws that band as
  `txt_posture_band`: any of the node's minor bands as minor, `adult` as adult,
  anything else as no band on record, always at the self-declared level. Only
  when both reads fail is the block `not_on_this_node`, and the failure shown
  is the first one. So an owner who stated "18 or older" reads adult since
  0.6.10. Before it the node answered no band for them, and the screen does not
  turn that into "adult". It does not say "treated protectively (as a minor)"
  either (CIRISClient#379): no band from this read is worded
  `mobile.child_safety_posture_none_recorded` on every 0.6 node, because the node
  gates nothing on it (next point). Its first sentence (no age range on record
  here) holds on all of them; its second (stating 18 or older records nothing, so
  it reads the same as not answering) holds before 0.6.10 only. No band from the 0.5
  aggregate read keeps `mobile.child_safety_posture_unknown`, the protective
  default that node applies (`postureLineKey`; `SelfAgeStatusTest`,
  `SafetyCardTest.anOwnerWhoStatedAdultOnAnEdition2NodeIsNotToldTheyAreTreatedAsAMinor`).
  The tag is `txt_posture_band` with the value `unknown` on both. The two age
  buttons write `POST /v1/self/age`
  and the posture is read again after a recorded write: "18 or older" stated
  after a minor band is recorded and still reads minor. There is no verified
  rung on 0.6 and no read of another person's band. The watchlist read is
  `not_on_this_node` and a write cannot be sent.
* **What the band gates on 0.6** is not this screen's to claim: the server has
  no age gate of its own there (chat join, calls and files do not read the
  band), and the adult-content gate the posture line names is not in 0.6
  (CIRISServer#123). The line's wording is older than that and is not edited
  here; who decides: the server owner, with the gate.
* **The setup wizard's age step** (CSD-083, sent at Apply: CSD-147) writes the same
  `POST /v1/self/age`, and only for "18 or older": since 2026-12-11 a person who
  answers "Under 18" at first run is refused before anything is signed, and
  there is no third answer (CIRISClient#357; CSD-083 §2.5). The same band read
  (`GET /v1/self/age`) is what claim by code refuses on (CSD-085).
* **Open at CIRISConstitution: an owner whose band later changes.** "Under 18"
  on this card is stated by a person who already owns this node. CC 3.2 says a
  binding whose owner a row on record places in a minor band counts for
  nothing; what then becomes of the existing binding is not ruled, and this card
  draws nothing for it. Who decides: the CIRISConstitution owner. A person with
  no row (an identity made before the question was asked, or another client) is
  prompted to declare where an adult is asked for (CIRISClient#418), never
  refused.
* **The watchlist enable has two doors shut on 0.6** (the route is not served,
  and §3's signature requirement), and the audit rows (§2.2) wait on the same
  parked module.

```yaml csd:code_gaps
- id: enable-from-blank-form
  card: 'Enable and Disable open the confirm only when the group key and the watchlist id are filled; a press with either blank names the missing field and opens nothing'
  code: 'both buttons open the confirm whatever the form holds, and setWatchlistEnabled refuses a blank group or id after the confirm with an English error line'
  issue: 'CIRISClient#722'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ChildSafetyScreen.kt
  open_until: 'mobile\.child_safety_group_required'
- id: lines-not-localized
  card: 'every line under the form (the error line and the message line) is a key in the bundle, in every locale'
  code: 'SafetyViewModel writes English literals for "Enter a group key_id first.", "Group and watchlist id are required." and "Watchlist enabled for this group." (and "disabled")'
  issue: 'CIRISClient#722'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SafetyViewModel.kt
  open_while: '"(Enter a group key_id first|Group and watchlist id are required|Watchlist (en|dis)abled for this group)\.'
- id: busy-disables-without-reason
  card: 'while a write is in flight, Enable, Disable and the two age buttons stay drawn, disabled, with a line saying a change is being sent (key mobile.child_safety_busy)'
  code: 'they are enabled = !working or canWrite, and a spinner stands in for the reason (L5)'
  issue: 'CIRISClient#722'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ChildSafetyScreen.kt
  open_while: 'val canWrite = !state\.watchlistMutating'
- id: adult-statement-said-to-record-nothing
  card: 'since server 0.6.10 stating "18 or older" is recorded and reads `adult`, so a person with no age range on record is told that nothing is on record, and no more'
  code: 'the line goes on: "Stating 18 or older records nothing here, so it reads the same as not answering." (mobile.child_safety_posture_none_recorded), which was true before 0.6.10'
  issue: 'CIRISClient#722'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SafetyViewModel.kt
  open_while: 'if \(ownStatementOnly\) "mobile\.child_safety_posture_none_recorded"'
- id: minor-statement-not-said-to-stand
  card: 'the sheet for "under 18" says that it stands: since server 0.6.10 the lowest of the person''s own statements is what the device reads, whatever they state or withdraw later (section 2.5)'
  code: 'the sheet says that the record becomes under 18 and nothing about a way back. A later "18 or older" is answered with 200 and drawn as "Your age range is set.", while the posture goes on reading under 18'
  issue: 'CIRISClient#722'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ChildSafetyScreen.kt
  open_until: 'child_safety_restate_minor_stands'
- id: age-asks-first-for-a-row-kept-at-self
  card: 'a statement of age is one press on a node that keeps its row at self, as every current one does: CC''s cell confirms it only when it widens (CSD/5 L6; CSD-147 record_age). The model keeps the 0.5 placement and its sheet until the question is answered'
  code: 'both buttons open the three-fact sheet (sheet_age_state) on every node, and only its confirm sends POST /v1/self/age'
  issue: 'CIRISClient#728'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ChildSafetyScreen.kt
  open_while: 'tagPrefix = "age_state"'
  blocked_on: 'CIRISConstitution: the cell of age_self_declared says that a withdraw undoes it, and since rc24 a minor band is never undone by the person''s own word; with no way back the sheet would be owed on every node'
  decides: 'CIRISConstitution (the cell), the owner (the screen)'
```

## 3. Contracts (who)

0.5 rows read against CIRISServer 0.5.255 (`src/safety/age.rs`,
`src/safety/watchlist.rs`, `src/claim_remote.rs`); the 0.6 column against the
0.6 candidate at `eb88049b`, where no route registers any `/v1/safety/*` path
(the `safety` module is parked: `FSD/SERVER_0_6_REV1_PARKED.md`; none is
registered in 0.7.8 either); the `/v1/self/age` rows against `src/self_age.rs` at
0.6.0 and 0.7.8 (§2.5). The client picks nothing by edition here: a 0.6 node answers an
id-less 404 to the aggregate read and the screen then asks `GET /v1/self/age`.
`pending` rows carry the open question "does it return for 0.6? (decides: Eric /
CIRISServer)".

| value | endpoint | 0.5 | 0.6 |
|---|---|---|---|
| protective posture | `GET /v1/safety/status/{key_id}` | **live**: 200 `{key_id, age_assurance: {band, level} \| null, honesty: {self_level_unfalsifiable, misdeclaration_routes_to_adjudication}}` (`age.rs` `safety_status`, router `:552`). The wire level is `"self_declared"` and the client decodes it (`AgeAssuranceWireTest`). Null `age_assurance` is "no band on record" | `0.6: pending (CIRISServer)`. The screen shows `not_on_this_node` |
| the owner's own stated band | `GET /v1/self/age` (`CIRISApiClient.getAgeSelf`; asked only after the aggregate read fails) | not served | **served since 0.6.0**, owner session: 200 `{band, of, source: "self_declared"}`, the node's reading and not an echo: the lowest own band since 0.6.10 (§2.5). 403 `self.age_read_not_owner`, 503 `self.age_unreadable` |
| whose posture | `GET /v1/setup/owned-nodes` (`owner`, null when unclaimed; loopback only), then `GET /v1/federation/self-key-record` | live | **served** (`src/auth/bootstrap.rs:1846`, `src/federation_admin.rs:151`; the record in a new shape, §2.5). The subject is the owner's fed-ID; the node's signer key is the fallback only for an unclaimed node and is the `signer_key_id` of a watchlist write (`SafetyCardTest.thePostureIsTheOwnersNotTheNodes`) |
| a key's recorded age band | `GET /v1/safety/age-assurance/{key_id}` | live, **wired and unreached**: 200 `{key_id, assurance \| null}` (`age.rs` `get_age`); `CIRISApiClient.getAgeAssurance` has no caller | `0.6: pending (CIRISServer)` |
| a group's enables | `GET /v1/safety/watchlist/{group_key_id}` | **live**: 200 `{group_key_id, enables[], honesty{per_group_never_global, cannot_reach_self_family_private_content, hashes_operator_provisioned, ncmec_report_is_operator_duty}}` (`watchlist.rs` `list_enables`) | `0.6: pending (CIRISServer)` |
| enable / disable | `POST /v1/safety/watchlist` | live and **unreachable from this client**: the route requires a hybrid request signature from the person holding `moderate` (CSAM also `takedown`), and the client sends a Bearer. Refusals carry `{error}` and **no `reason_id`**: 401 `missing {header}` or `signature: …`, 403 `signer is neither the acting key nor an admitted occurrence of it` or `not authorized to manage a watchlist for this group …`, 503 `no federation directory`, 400 `bad request: …`, 500. Rendered as `watchlist_write_unsigned` (401), `watchlist_write_not_holder` (403) and `watchlist_write_refused` (the rest), behind a three-fact ConfirmSheet. Writes `watchlist:{id}` (attest, promoted to federation tier) or its withdraw. blocked_by: a signing path in the client (the same gap as CSD-037's add/revoke device) | `0.6: pending (CIRISServer)` |
| state my own age band | `POST /v1/self/age {band}` (`"minor"` or `"adult"`) | live, owner session + the `SetAge` verb: 200 `{subject_key_id, band, attestation_id}`; 401 `missing bearer session token` or `invalid or expired session`; 403 `claim-remote requires the owner (SYSTEM_ADMIN) role`, or 403 `{error: "delegation_denied", denied_by, verb, goal, detail}` from the `SetAge` gate; 400 `bad request: …` or `band must be "minor" or "adult"`; 409 `node has no federation ID yet …`; 503 `store: …`; 500. None carries a `reason_id` (`delegation_denied` is a token in `error`, with no English in en.json) (`claim_remote.rs` `set_age_self`, route `:2044`). The node signs the owner's own `age_self_declared:band:{band}:{version}` row at federation tier. Called by the wizard at claim and by this card (`btn_age_state_adult` / `btn_age_state_minor` → a three-fact confirm → `restateAgeBand`; the posture is re-read after). Offered only when the subject is the owner. **Two doors on one write, by design:** the wizard states the band at claim (CSD-082/083) and this card restates it afterwards, recorded in the route checker's duplicate-mutation baseline as a decision | **served since 0.6.0**, owner session: `{band}`, one of `minor`, `under_13`, `13_15`, `16_17`, `adult` (the client sends `minor` or `adult` from here) → 200 `{stated, row, scope: "self"}`; the row stays at `self`. Refusals carry a `reason_id`: 401 and 403 `auth.owner_gate.*`, 400 `self.age_malformed_body` or `self.age_band_unknown`, 409 `self.age_put_refused`, 503 `self.age_sign_failed` |
| the self-signed age route | `POST /v1/safety/age-assurance` | live; same signature requirement as the watchlist write, so `setAgeAssurance` could not work if it were wired (`age.rs` `set_age`) | `0.6: pending (CIRISServer)` |
| who enabled it, and when | **missing** — `WatchlistListResponse` carries `enables[]` + `honesty{}` and no attester or timestamp | CIRISServer | blocks `row_watchlist_enablement_audit` |
| match count for a group | **missing** — no `hard_case:watchlist_match` read | CIRISServer | blocks `txt_watchlist_match_count` |

**Three rows to settle with CIRISConstitution** (the route, the cell, the source):

| write | route | CC cell (`transitions.json`) | what the 0.5 source writes |
|---|---|---|---|
| enable | `POST /v1/safety/watchlist` | `watchlist:{id}` attest, `confirm: if_widens`, `widens: by_scope`, roles `moderate`, `takedown` | a `scores` attestation on `watchlist:{id}`, written local then promoted to federation tier (`enable_watchlist`) |
| disable | the same route, `enabled=false` | `watchlist:{id}` withdraw, `confirm: false`, roles `author`, `subject` | a `withdraws` attestation on `watchlist:{id}` (`disable_watchlist`); the code confirms it anyway (§2.4, the draft) |
| state age band | `POST /v1/self/age` | `age_self_declared:band:{band}:{version}` attest, `confirm: if_widens`, `widens: by_scope`, role `self` | a `scores` attestation on `age_self_declared:band:{band}:v1`, signed by the subject's own key and landing at federation tier (`emit_age_assurance_signed` via `emit_signed_attestation`); since 0.6.0 the row stays at `self` |
| read the posture | `GET /v1/safety/status/{key_id}` | `age_self_declared` and `age_assurance` rows are Facts | a read of the subject's `scores` rows on `age_*` dimensions (`read_age_level`: the highest level it holds) |

The two missing rows are one ask: **CC 4.5.7's "never silent" audit has no read
route — and the reason is narrower than "nothing serves them".** The two
constants `HARD_CASE_WATCHLIST_ENABLED` and `HARD_CASE_WATCHLIST_MATCH`
(`CIRISServer src/safety/watchlist.rs`, near the top) are declared and have
**zero other references anywhere in `src/`**: `enable_watchlist` writes only a
`watchlist_config` attestation and never calls persist's `record_hard_case`. They
are not emitted, so there is nothing to serve. The READ door already exists
(`list_hard_case_events`, used in `src/admin_ops.rs`), so the ask is one emit
call on the `admin_ops.rs` `record_hard_case` pattern, not a new route.
Separately, `on_publish` returns `SeamOutcome::DeferredNoMatcher` — no matcher
is installed on any build, so there are no matches to count in any case. On 0.6
the whole module is parked (`admin_ops` is parked too), so neither row can be
served there. The consequence is the one CSD-004 §3 describes for the capacity
read before CIRISServer#580: a client that can only render the config renders a
mechanism with no history.

## 4. Flow (how)

Real tags only; the controls are inputs and buttons, so the flow below drives
the card and asserts almost nothing about the node's answers.

Land on `ChildSafety` (Just me › Safety, derived).

```yaml
expect:
  visible: [input_watchlist_group, input_watchlist_id,
            class_other, class_csam, mode_alert, mode_enforce,
            btn_watchlist_enable, btn_watchlist_disable, btn_watchlist_refresh]
```

The honesty banner, whose posture, and the band (staged as
`testing/flows/drafts/csd-066-child-safety-states.yaml`, `client: unreleased`):

```yaml
expect:
  visible: [banner_child_safety_honesty, txt_posture_subject, txt_posture_band, txt_watchlist_not_asked]
```

Type a group key; press `btn_watchlist_refresh`. The not-asked line goes, and
exactly one of `list_watchlist_enables`, `txt_watchlist_none`, `watchlist_error`
or `watchlist_not_on_this_node` takes its place — never nothing (the flow
grammar has no any-of over tags, so the flow asserts the absence and the unit
test asserts which):

```yaml
expect:
  absent: [txt_watchlist_not_asked, spinner_watchlist]
```

Press `btn_watchlist_enable`: the confirm, three facts; cancel it.

```yaml
expect:
  visible: [sheet_watchlist_enable, watchlist_enable_fact_1, watchlist_enable_fact_2, watchlist_enable_fact_3]
```

Confirming sends the POST, and against the current node the answer is
`watchlist_write_unsigned` — asserted in `SafetyCardTest`, not driven (a flow
that confirms would try to turn on a watchlist).

## 5. QA plan

**Platforms.** All five.

**Acceptance — functional**
1. The three honesty lines are on screen before any control is reachable.
2. "Nothing is watched" and "we could not ask" are visibly different.
3. Turning a CSAM list off shows the person the record it left.
4. A non-holder's 403 is rendered as a refusal, not as an empty list.
5. On a 0.6 node the posture is the owner's own band as the node reads it, and says the node does not serve it only when that read fails too; an age statement is drawn as recorded only after the node's 200.
6. Typing a different group key removes the list and the "nothing is watched" line; they come back only from a read of that key.
7. A write that got no answer is not drawn as a refusal, and the posture or the list is read again afterwards.

**The CSD/5 model (§2.4).** `check_csd5.py` walks the model and finds no law
broken (the state count is in the gate's last line). It does not tie the Kotlin
beyond the tags (`FSD/CSD5.md` §6). **Read from source, not observed on a node:**
every `where:` and every 0.6 row in §3. **Observed on a node:** nothing in this
card. The disable write is outside the gate (§2.4, draft).

**Not tested here.**
* **The matcher.** Detection runs at the node's publish/share seam; nothing on
  this screen observes it, and a client fixture asserting a match would be
  asserting against the wrong machine.
* **That private content is not scanned.** This is a CC 5.2 property of the
  substrate. The card states it; the card cannot prove it, and no test here
  should be read as proof.
* Acceptance 3, entirely — there is no route to read the record (§3).
* The four watchlist states and the typed refusals are unit-tested
  (`SafetyCardTest`, a fake `SafetyApi`); the staged flow drives the frame, the
  not-asked state and the confirm, and cancels.
