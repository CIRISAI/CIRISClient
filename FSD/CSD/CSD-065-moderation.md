# CSD-065 — Moderation (the duty, the existence invariant, and the brake)

**CSD**: CSD-065 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.0) · **Origin**: the Locked Spec, wave 1 (S2/G1)
**Flow**: unwritten — every tag in §2.3 is real, so it can be written
**Extended by**: CSD-108 (Steward purge). Tier 3 (Descend) is the key purge
that exists today: a previewed selection hash, the quorum the node's catalogue states, and `evict_actor`
for each target (moving onto `purge_rows` by actor, CIRISPersist#1046).
CSD-108 generalises it to four selection kinds under the `takedown` duty
conferred by the trust-root community's (`ciris-canonical`'s) authority set. It
is a separate card, not a fifth rung, because a community's `slash` and the
root community's `takedown` are two authorities (CSD-108 §1.1). It is not the
accord's act (CC 4.2.1), so on v62 its card belongs with the root community,
not under Accord (CC 3.4.7.3 signer table).

> **On v62 (CIRISPersist v62, CC rc22): this card's tier-2+ commits are refused
> as built.** CC 3.4.7.3's reserved-family signer table says a `quarantine:*`
> or `slashing:*` row is signed by **the holder of `slash`**, conferred by the
> community's authority set, and persist v62 refuses a node key's marker
> (`SIGNER_KIND_REFUSED`; persist `src/federation/quarantine.rs`, I2851).
> Server 0.5.252's `build_marker` (`src/admin_ops.rs:1554-1571`) signs the
> quarantine marker with the node's own key (`assemble_attestation_self`).
> **Known defect:** every tier-2 quarantine/un-quarantine this card commits,
> and every rung that writes a row CC 3.4.7.3 reserves to the slash holder, is refused on v62 until the
> route takes the moderator's own composite statement. That route has no shape
> yet: **0.6: pending (CIRISServer)**. Which other rungs (annotate, throttle,
> descend, de-admit, refuse/accept writes) and `POST /v1/safety/moderation`
> also exclude a node signer is **OPEN (O11): CIRISConstitution for the
> families, CIRISServer for the route.** A minor is a ward, never a duty
> holder (CC `bf02d42`, `minor_cannot_hold_duty`): see §2.2.
>
> Missing from the built card for v62: "signed by you, not by this node" on
> every ladder confirm; the moderator-signing step (token or key) in the ladder
> flow; and the minor exclusion on moderator reads.

```yaml csd:stage
stage: building
owner: CIRISClient
```

**Code gaps.** Where this card and the client code disagree today, each proven against the tree by `packaging/check_csd_code_gaps.py`. Closing one means deleting its entry in the same commit.

```yaml csd:code_gaps
- id: node-signed-quarantine
  card: 'quarantine and its release are signed by the community''s slash holder with their own statement; v62 refuses a node-signed marker'
  code: 'the client posts /v1/admin/quarantine, which server 0.5.252 signs with the node key; the 0.5 route stays for 0.5 nodes'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/AdminLadder.kt
  open_until: 'dutyHolderSigned'
  blocked_on: '0.6: pending (CIRISServer), O11'
- id: admin-self-refusal-drawn-as-error
  card: 'a node that does not serve GET /v1/admin/self draws the not-returned line (txt_ladder_delegations_not_returned)'
  code: 'any refusal of that read becomes Unreadable and is drawn as the error line (txt_ladder_delegations_error) with the status'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/AdminLadderViewModel.kt
  open_while: 'is SelfStandingOutcome\.Refused -> NodeDelegations\.Unreadable\('
- id: ladder-sheet-before-every-rung
  card: 'a rung that widens (quarantine, descend, de-admit, refuse writes) is confirmed on a sheet; annotate, throttle, their releases, re-admit and accept-writes are one step, as CC''s table says for the rows they land'
  code: 'every rung, whatever it lands, goes through the one confirm sheet'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ModerationScreen.kt
  open_while: 'onClick = \{ viewModel\.openConfirm\(\) \}'
- id: preview-summary-drawn-twice
  card: 'the preview summary (block_ladder_preview, txt_ladder_preview_counts, txt_ladder_selection_hash) is drawn once'
  code: 'the card draws it and the confirm sheet draws it again under the same tags while the sheet is open'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ModerationScreen.kt
  open_while: 'LadderPreviewSummary\(preview\)\n\n            // A few of the rows'
- id: ladder-lines-carry-the-errors-text
  card: 'a read that failed is said in the page''s own words; what the system said of it (a timeout, a status) is for the log'
  code: 'three lines of the ladder carry the text of the error: the ladder that could not be read, the owner''s delegation ids, and the preview. Only an edition one device serves the ladder'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ModerationScreen.kt
  open_while: '"moderation\.ladder\.(catalogue|delegations|preview)_unreadable",\s*"detail"'
- id: hide-again-not-offered
  card: 'a person who chose to see a held message or file can have it held again, for themselves (section 2.4)'
  code: 'nothing calls POST /v1/chat/{room}/items/{item_attestation_id}/hide (served since 0.7.7), so from this app a Reveal is for good'
  issue: 'CIRISClient#718'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_until: '/hide"'
- id: room-flags-not-read
  card: 'a moderator''s own list of what is flagged in the room is read from the device (section 2.4)'
  code: 'nothing calls GET /v1/chat/{room}/flags or GET /v1/chat/{room}/items/{item_attestation_id}/moderation (served since 0.7.7), and no page lists what is flagged'
  issue: 'CIRISClient#512'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_until: '/v1/chat/[^"\n]*/flags"'
  blocked_on: 'CIRISClient#512: a moderator''s acts stay off until they are proven on a real node'
```

**Model.** What this card draws and offers, cited from CIRISConstitution's formal model (pinned in `packaging/model/`) and held to it by `packaging/check_csd_model.py`: a modelled state the card leaves out, or a signer, policy or confirm that differs, fails CI.

```yaml csd:model
- act: 'quarantine:{state} attest'
  roles: 'slash'
  policy: 'cosigned'
  confirm: 'true'
- act: 'slashing:{outcome} attest'
  roles: 'slash'
  policy: 'cosigned'
  confirm: 'true'
```

## 1. Mission (why)

**A member of a community can ask whether that community has a moderator at all,
file a moderation event under a duty they actually hold, and — holding the slash
duty — take a graded enforcement act whose blast radius they saw and whose
stated limits they read before they signed.** On v62 the act is **signed by
them, the duty holder, with their own key**: a node never signs a ladder act
for them, and a marker a node signs is refused (CC 3.4.7.3; persist I2851). Three claims, and the third is a
brake on other people's participation.

Serves **Justice** and **Non-maleficence**, and rests on two CC clauses that
pull in opposite directions:

* **CC 4.5.4** — no unmoderated multi-party space, ever. The named-moderator
  existence invariant returns one of three verdicts (`operate` / `auto_promote`
  / `quiesce`) and **fails secure**: better no group than an unmoderated one.
* **CC 4.5.5** — moderation is a delegable *duty*, never a role. An action is
  admitted iff the signer holds the duty as-self or on a live `delegates_to`
  chain; absence of a principal field is **not** an admit condition.

**This screen carries a brake, so it must prove it draws one** (the plan's
G1). The four things a person needs to see before signing — the verdict, the
blast radius, the "what this does NOT reach" sentence, and the refusal when the
node says no — each carry a test tag (§2.3). A safety surface that silently
fails to render is worse than one that is absent (CSD-003 §1); a *brake* that
silently fails to render its limits is worse still, because the operator signs
anyway. The ladder itself is not this app's opinion: it is read from the node
(`GET /v1/operations`, §3).

## 2. Surface (what)

```yaml csd:surface
surface: moderation
screen: Moderation
```

`nav_map` derives `destination_people -> row_contacts_group.<group>`: Moderation
is on the group's one page (CSD-103), opened from a group's row on People
(CSD-149 §2.7, §2.8), and from a message in a chat. A duty is exercised over a
*community*, and the group's page names the community
`is_named_moderator(·, C, moderate)` resolves against. Its Everyone form, which
§2.7 places under More › rules, is not reached (CSD-149 gap
`shell-moderation-everyone`). The deleted grid placed it in Local community ›
Safety for `NEIGHBOURS_OUT`, until CIRISClient#547.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "duty:{kind}"
    bind: {kind: moderate}
    use: emit
    type: "enum[moderate,takedown,review]"
    example: "moderate"
    renders: "the duty radio — Moderate / Takedown / Review; the one you are acting under"
    tag: duty_moderate
  - ceg: "moderation:{allegation_type}"
    bind: {allegation_type: harassment}
    use: emit
    type: string
    example: "harassment"
    renders: "Allegation type — harassment (free vocabulary; the node signs, this app holds no keys)"
    tag: input_allegation_type
  - ceg: x_private:named_moderator_verdict
    use: display-only
    type: "enum[operate,auto_promote,quiesce]"
    example: "quiesce"
    renders: "This community has no moderator and must not operate at moderated capability. A verdict outside the closed set renders as 'not cleared to operate', never as itself"
    tag: txt_named_moderator_verdict
    assert:
      one_of: {txt_named_moderator_verdict: [operate, auto_promote, quiesce]}
  - ceg: x_private:named_moderator_fails_secure
    use: display-only
    type: bool
    example: true
    renders: "Better no group than an unmoderated one — this verdict fails secure. (CC 4.5.4 rule 3)"
    tag: txt_named_moderator_fails_secure
  - ceg: "moderation_track_record:{community_key_id}"
    bind: {community_key_id: wa-comm-4f19c2}
    use: display-only
    type: float
    range: unconfirmed
    example: 0.82
    renders: "Candidate: wa-mem-9b02. The node names who, and not yet the track record that chose them — the row carries the candidate only until the verdict body carries the record"
    tag: row_named_moderator_candidate
    blocked_by: CIRISServer#665
  - ceg: x_private:moderation_attestation_id
    use: display-only
    type: string
    example: "att-6f21c40a"
    renders: "Filed — att-6f21c40a"
    tag: txt_moderation_filed_id
  - ceg: "quarantine:{state}"
    bind: {state: active}
    use: emit
    type: string
    example: "active"
    renders: "Tier 2 — Quarantine, signed by a holder of slash that the community's authority set conferred (a founder, a key its consensus_protocol names, or a delegate on a live chain from one); it deletes nothing. On v62 a node key's marker is refused (SIGNER_KIND_REFUSED)."
    tag: chip_ladder_quarantine
  - ceg: "slashing:{outcome}"
    bind: {outcome: proven_rogue}
    use: emit
    type: string
    example: "proven_rogue"
    renders: "Tier 3 — Descend. There is no un-descend."
    tag: chip_ladder_descend
  - ceg: "revocation:{entity_type}:{reason}"
    bind: {entity_type: agent, reason: deadmit}
    use: emit
    type: string
    example: "deadmit"
    renders: "Tier 4 — De-admit, bounded by a revocation history date"
    tag: chip_ladder_deadmit
  - ceg: x_private:selection_hash
    use: display-only
    type: string
    example: "9f2c40ab77e1…"
    renders: "Selection hash 9f2c40ab77e1 — the commit submits THIS hash over THIS selection"
    tag: txt_ladder_selection_hash
  - ceg: x_private:preview_row_count
    use: display-only
    type: int
    example: 9811
    renders: "9,811 rows across 3 keys"
    tag: txt_ladder_preview_counts
  - ceg: x_private:enforcement_limits
    use: display-only
    type: string
    example: "Quarantine marks; it deletes nothing and does not evict held bytes."
    renders: "What this reaches / What it does NOT reach — the node's own sentences, before the signature. ALWAYS on the sheet: a rung the node states no separate limit for says so, rather than the block vanishing"
    tag: txt_ladder_not_reached
  - ceg: x_private:operation_scope
    use: display-only
    type: string
    example: "slash"
    renders: "Tier 2 · requires the slash delegation scope — the SERVED scope from GET /v1/operations, never the compiled one; a rung the node names no scope for says that"
    tag: txt_ladder_scope
  - ceg: x_private:reaches_substrate
    use: display-only
    type: bool
    example: true
    renders: "This changes what the substrate accepts: the door is shut, not just noted. / This changes only what this node records. Drawn only when the node stated it; the compiled fallback has no such column"
    tag: txt_ladder_reaches_substrate
  - ceg: x_private:owner_delegation_id
    use: emit
    type: string
    example: "att-owner-serve-1"
    renders: "One chip per delegation of the owner's that the node returns AND that carries this rung's scope (`GET /v1/admin/self` → `owner_delegations`, 0.5.218). Exactly one usable row is prefilled; a typed id is never overwritten; a row the node would refuse (`authority_scope_absent`) is not offered, and the sentence says which scopes the returned rows do carry"
    tag: chip_ladder_delegation_0
```

**`duty:{kind}`, `moderation:{allegation_type}`, `quarantine:{state}`,
`slashing:{outcome}` and `revocation:{…}` are all NON-reserved in the registry**,
so `use: emit` loads rather than failing — and that is the constitutionally
correct reading: CC 4.5.5 gates these on the *chain*, not on the prefix. The
node walks `delegates_to` upward from `attesting_key_id` and refuses if neither
(a) as-self nor (b) delegated holds. This client cannot pre-empt that check and
does not try to; it renders the refusal.

**The existence verdict is `x_private:` and that is not a shortcut.** CC 4.5.4's
`is_named_moderator(K, C, duty)` is a *resolution over existing rows* —
`delegates_to` + `community_id` + the CC 3.2 authority set — not a family. The
registry has no prefix for it because there is nothing new on the wire, which is
the clause's own "no new structural primitive" claim working. The UI still has
to name the value it draws.

**`moderation_track_record` carries `range: unconfirmed`** for CSD-004's reason:
the registry gives it `polarity: signed` and no bounds. The card does not render
it at all (§2.3), so nothing depends on the range.

```yaml csd:states
populated: {tag: txt_named_moderator_verdict, renders: "the community's verdict, the fail-secure line under it, and the report form below"}
empty:     {tag: txt_named_moderator_none, renders: "No community asked about yet. Type a community key and press Check."}
loading:   {tag: spinner_named_moderator, renders: "the Check button carries the progress affordance and the verdict area stays BLANK — never the empty sentence"}
error:     {tag: txt_named_moderator_error, renders: "Could not ask this device about that community. This is NOT a report that it has a moderator. A node without the route draws `txt_named_moderator_not_on_this_node` instead: a fact about the node, in the neutral tone"}
```

**`error` and `empty` are different pixels.** A failed `loadNamedModerator()`
never draws like a community never asked about: the read has its own field
(`SafetyState.namedModeratorFailure`, a `ReadFailure`), the verdict area draws
one of four things by tag, and a new
community key drops the last community's verdict the moment it is typed. The
mission's distinction — "this community has no moderator" versus "we could not
ask" — is expressible, and on a fail-secure invariant those two are opposites.
What the system said of the failure is for the log: the line carries no status
and no error text (three lines of the ladder still do, gap
`ladder-lines-carry-the-errors-text`).
`ModerationCatalogueTest` pins it; the shared `state.error` line is tagged
`txt_moderation_error` and carries the report form's failures and the Check press on a blank key ("Enter the community's key first.").

### 2.0 The screen as a function of its inputs (CSD/5)

This is the screen as built, checked by `packaging/check_csd5.py`. The edition comes from
`GET /v1/federation/conformance` (`edition` 2 is 0.6; no member is 0.5.x), never from a version
string. The app hands it to the screen, and the ladder part reads it: the ladder is offered on
edition one only (`LadderEditionGate`). On edition 2, and while the edition is unread, the section
draws one line (`txt_ladder_not_on_this_node`), no rung, and nothing of the ladder is asked or sent.
The report part does not read the edition. What each part draws on a 0.6 node, where most of the
routes behind it are not served, is in §3.1.

**What each read and write is.**

* `verdict`: the existence read for the community typed (`group_key`). An answer is shown only
  for the key typed now, and editing the key drops it. A node without the route answers
  `not_mounted`, drawn as `txt_named_moderator_not_on_this_node`.
* `catalogue`: the ladder as the node states it (`GET /v1/operations`). A node without the route,
  or a catalogue with no graded rows, keeps the compiled ladder and draws
  `txt_ladder_catalogue_fallback`. `known` is false when a served op has no compiled entry, and the
  sheet then says the limits are unavailable.
* `delegations`: the owner's own delegation ids (`GET /v1/admin/self`), read after the catalogue and
  kept apart from it. The two lines can be on screen together.
* `dry_run`: the ladder preview (`POST /v1/admin/preview`), covering the whole selection. The five
  selection fields share one text variable, so an edit to any of them drops the preview. The
  delegation id, the reason, the community id, the quorum ids and the revoked-after date go with the
  commit and are not in the hash.
* `file_report` and `flag_subject` land a `moderation:{allegation_type}` row and a
  `content_class:{class}` row. They are entered at the community and placed at its scope, so each is
  one step. A 4xx is the device's no and nothing was filed: its sentence for the reason id it names, else
  "Moderation actions aren't available on this device yet." for a 404 and "This device didn't accept that
  step. Nothing was changed." for any other. Only a 5xx or no answer leaves it open whether the row landed.
* Four gated writes for the rungs, one per kind: `quarantine` (quarantine and its release),
  `descend`, `deadmit` and `refuse_writes`. Each is entered at the community and placed at the
  federation, so each is confirmed. `judge` (annotate, throttle, throttle release and re-admit:
  each lands only a `hard_case:admin_action:{op}` row on a 0.5 node) and `accept_writes` (it
  withdraws the de-admission) are in the draft fence below.

**One review button and one sheet, as built.** The screen has one review button
(`btn_ladder_review`, present while a preview is held, enabled when the delegation id, the reason
and, for some rungs, the community id are filled) and one confirm sheet for every rung. The model
has one review act and one sheet per kind of rung, because the gate wants a sheet to send one
write. The sheet's old tags are on the first of the four (`quarantine_sheet`); the button's old tag
is on each of the four review acts.

**What the model leaves out, and why.**

* The flag class and the flag action are two radio groups (`flag_class_$cls`, `flag_action_$act`)
  that no guard reads and the code treats uniformly; they are left out, and the gate cannot leave
  a Choice untracked. The duty radio group is in (`duty_$duty`).
* The rung chips of `judge` and `accept_writes` (draft fence) are not among the gated chips.
* The report's allegation, targets and note, the flag's subject, the community id, the quorum ids,
  the revoked-after date, the reason and the descend acknowledgement are untracked. The review
  button's `enabled` names the delegation id only; the code also waits for the reason, and for the
  community id on a rung that needs one. The sheet's confirm button also waits for the
  acknowledgement word on descend.
* The Check press with a blank key writes "Enter the community's key first." into the report form's
  error line. The report and flag presses stop before any request when a field is blank and name that
  field in the error line, which goes when the field is typed into. They ask the node's key record
  again where the page's own read of it failed, and when it can't be read then either the line says
  so (`mobile.safety_own_key_unread`) and nothing is sent. Every one of these lines is a key of the
  bundle; only a refusal the bundle has no sentence for is drawn in the node's own words. The model
  walks only the press that sends.
* A preview that matches no rows (`txt_ladder_preview_empty`) excludes the summary in the code. A
  preview carries no value in the model, so both are drawn together here.
* The ladder loads when the screen opens, with no press. The gate has no "asked on open", so one act
  (`load_ladder`) stands for it; it is a model device and not a button.
* The back button shows on a wide window only, and the Delegation button only when the host gives
  it a handler. The model draws both always.
* The pending items of §2.2 and §2.5 (the proposal route, the chat-item acts, the members' lift and
  the minor gate) are not on the screen as built.

```yaml csd:inputs
context: []
local:
  group_key:     {type: text}
  selection:     {type: text}
  delegation_id: {type: text}
  duty:          {type: enum, values: [moderate, takedown, review]}
  filed:         {type: bool}
  flagged:       {type: bool}
  failed:        {type: bool}
  # The four kinds of rung the gate holds. Judge and accept-writes are in the draft fence below.
  rung:          {type: enum, values: [quarantine, descend, deadmit, refuse_writes]}
  # Which mesh the node is on. The app probes it on `GET /v1/federation/conformance` when the node URL
  # is set (`"edition": 2` is 0.6, no member is 0.5.x; never the version string) and hands it to the
  # screen as `nodeEdition`; the screen never asks it. CC's registry has no `edition` context key, so
  # it is a local the probe act below sets. `other` is edition 2 and an unread edition, which the code
  # treats alike (`LadderEditionGate`): the ladder is offered on edition one only.
  edition:       {type: enum, values: [one, other]}
  delegation_pick: {type: enum, values: [none, picked], lives_while: "delegations = ok and delegations.kind = returned"}
  preview_result: {type: enum, values: [none, refused, unreadable], lives_while: "dry_run = none"}
  commit_result:  {type: enum, values: [none, committed, refused, failed], lives_while: "dry_run = taken"}
reads:
  verdict:
    via: {verb: GET, path: "/v1/safety/named-moderator/{community_key_id}"}
    of: [group_key]
    carries:
      kind:      {type: enum, values: [verdict, not_mounted]}
      candidate: {type: bool}
    where:
      - "verdict.kind = verdict or not verdict.candidate"
  # GET /v1/operations. `known` is false when a served op has no compiled entry (its limit text is missing).
  catalogue:
    via: {verb: GET, path: /v1/operations}
    of: []
    carries:
      known: {type: bool}
  # POST /v1/admin/preview asked again over the selection after a commit that got no answer (read only,
  # src/admin_ops.rs:1317): what the selection holds now. A read here, and the preview `dry_run` stays a preview.
  # Its answer goes with that selection, and with the next preview or commit. A second look that the node refused is
  # `failed` too: the line says that what the selection holds couldn't be read, and the refusal stands under the preview.
  held_rows:
    via: {verb: POST, path: /v1/admin/preview}
    of: [selection]
  # GET /v1/admin/self, read after the catalogue and stored apart from it.
  delegations:
    via: {verb: GET, path: /v1/admin/self}
    of: []
    carries:
      kind: {type: enum, values: [returned, not_returned, none_usable]}
previews:
  dry_run:
    via: {verb: POST, path: /v1/admin/preview}
    covers: [selection]
writes:
  file_report:
    via: {verb: POST, path: /v1/safety/moderation}
    sends: [group_key, duty]
    row: {family: "moderation:{allegation_type}", verb: attest, scope: community}
    entered_at: community
    confirm: false
  flag_subject:
    via: {verb: POST, path: /v1/safety/flag}
    sends: [group_key]
    row: {family: "content_class:{class}", verb: attest, scope: community}
    entered_at: community
    confirm: false
  quarantine:
    via: {verb: POST, path: /v1/admin/quarantine}
    sends: [selection]
    adds: [delegation_id]
    previewed_by: dry_run
    row: {family: "quarantine:{state}", verb: attest, scope: federation}
    entered_at: community
    confirm: true
  descend:
    via: {verb: POST, path: /v1/admin/descend}
    sends: [selection]
    adds: [delegation_id]
    previewed_by: dry_run
    row: {family: "slashing:{outcome}", verb: attest, scope: federation}
    entered_at: community
    confirm: true
  deadmit:
    via: {verb: POST, path: /v1/admin/deadmit}
    sends: [selection]
    adds: [delegation_id]
    previewed_by: dry_run
    row: {family: "revocation:{entity_type}:{reason}", verb: attest, scope: federation}
    entered_at: community
    confirm: true
  refuse_writes:
    via: {verb: POST, path: /v1/admin/refuse-writes}
    sends: [selection]
    adds: [delegation_id]
    previewed_by: dry_run
    row: {family: "revocation:{entity_type}:{reason}", verb: attest, scope: federation}
    entered_at: community
    confirm: true
defs:
  held: "dry_run = taken"
  served: "edition = one"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ModerationScreen.kt
instances:
  - {id: screen, primitive: CardShell, was: screen_moderation}
  - id: moderator
    primitive: StateBlock
    of: verdict
    states:
      idle: "verdict = idle"
      loading: "verdict = pending"
      error: "verdict = failed"
      not_on_this_node: "verdict = ok and verdict.kind = not_mounted"
      populated: "verdict = ok and verdict.kind = verdict"
    was: {idle: txt_named_moderator_none, loading: spinner_named_moderator, error: txt_named_moderator_error, not_on_this_node: txt_named_moderator_not_on_this_node, populated: txt_named_moderator_verdict}
  - {id: verdict_word, primitive: FieldRow, of: verdict, present: "verdict = ok and verdict.kind = verdict", was: txt_named_moderator_verdict}
  - {id: fails_secure, primitive: FieldRow, of: verdict, present: "verdict = ok and verdict.kind = verdict", was: txt_named_moderator_fails_secure}
  - {id: candidate, primitive: FieldRow, of: verdict, present: "verdict = ok and verdict.candidate", was: row_named_moderator_candidate}
  - {id: community, primitive: Field, var: group_key, on_change: [{drop: [verdict]}], was: input_moderation_community}
  - {id: allegation, primitive: Field, untracked: true, was: input_allegation_type}
  - {id: targets, primitive: Field, untracked: true, was: input_moderation_targets}
  - {id: note, primitive: Field, untracked: true, was: input_moderation_note}
  - {id: duty, primitive: Choice, var: duty, was: "duty_$duty"}
  - {id: filed_id, primitive: FieldRow, present: filed, was: txt_moderation_filed_id}
  - {id: message, primitive: FieldRow, present: filed, was: txt_moderation_message}
  - {id: error, primitive: FieldRow, present: failed, was: txt_moderation_error}
  - {id: flag, primitive: CardShell, was: card_moderation_flag}
  - {id: flag_subject, primitive: Field, untracked: true, was: input_flag_subject}
  - {id: flag_id, primitive: FieldRow, present: flagged, was: txt_flag_id}
  - {id: takedown_unavailable, primitive: FieldRow, was: txt_file_takedown_unavailable}
  - {id: ladder, primitive: CardShell, present: served, was: card_enforcement_ladder}
  # A node that does not serve the ladder (edition 2, or an edition not read yet): the section, one line, no rung.
  - {id: ladder_not_here, primitive: FieldRow, present: "not served", was: txt_ladder_not_on_this_node}
  - id: catalogue_line
    primitive: StateBlock
    present: served
    of: catalogue
    states:
      idle: "catalogue = idle"
      loading: "catalogue = pending"
      error: "catalogue = failed"
      populated: "catalogue = ok"
    was: {error: txt_ladder_catalogue_fallback}
  - id: held_rows_line
    primitive: StateBlock
    present: served
    of: held_rows
    states:
      # Nothing is drawn while nothing was asked; else one sentence: asking again, read (the preview above shows it), or
      # not read either (moderation.ladder.second_look_asking, _read, _unread).
      idle: "held_rows = idle"
      loading: "held_rows = pending"
      error: "held_rows = failed"
      populated: "held_rows = ok"
  - id: delegations_line
    primitive: StateBlock
    present: served
    of: delegations
    states:
      idle: "delegations = idle"
      loading: "delegations = pending"
      error: "delegations = failed"
      not_on_this_node: "delegations = ok and delegations.kind = not_returned"
      empty: "delegations = ok and delegations.kind = none_usable"
      populated: "delegations = ok and delegations.kind = returned"
    was: {error: txt_ladder_delegations_error, not_on_this_node: txt_ladder_delegations_not_returned, empty: txt_ladder_delegations_none_usable}
  - {id: delegation_chip, primitive: Choice, var: delegation_pick, present: "served and delegations = ok and delegations.kind = returned", was: "chip_ladder_delegation_$i"}
  - {id: rung, primitive: Choice, present: served, var: rung, on_change: [{set: {commit_result: none}}], was: "chip_ladder_${candidate.tagStem}"}
  - {id: scope_line, primitive: FieldRow, present: served, was: txt_ladder_scope}
  - {id: reaches_substrate, primitive: FieldRow, present: served, was: txt_ladder_reaches_substrate}
  - {id: irreversible_note, primitive: FieldRow, present: "served and rung = descend"}
  - {id: attesting_key, primitive: Field, present: served, var: selection, on_change: [{drop: [dry_run, held_rows]}, {set: {preview_result: none}}], was: input_ladder_attesting_key}
  - {id: attesting_keys, primitive: Field, present: served, var: selection, on_change: [{drop: [dry_run, held_rows]}, {set: {preview_result: none}}], was: input_ladder_attesting_keys}
  - {id: attestation_type, primitive: Field, present: served, var: selection, on_change: [{drop: [dry_run, held_rows]}, {set: {preview_result: none}}], was: input_ladder_attestation_type}
  - {id: dimension_prefix, primitive: Field, present: served, var: selection, on_change: [{drop: [dry_run, held_rows]}, {set: {preview_result: none}}], was: input_ladder_dimension_prefix}
  - {id: selection_after, primitive: Field, present: served, var: selection, on_change: [{drop: [dry_run, held_rows]}, {set: {preview_result: none}}], was: input_ladder_selection_after}
  - {id: delegation_id, primitive: Field, present: served, var: delegation_id, was: input_ladder_delegation_id}
  - {id: reason, primitive: Field, present: served, untracked: true, was: input_ladder_reason}
  - {id: ladder_community, primitive: Field, present: served, untracked: true, was: input_ladder_community_id}
  - {id: quorum_ids, primitive: Field, present: served, untracked: true, was: input_ladder_quorum_ids}
  - {id: revoked_after, primitive: Field, present: served, untracked: true, was: input_ladder_revoked_after}
  - {id: descend_ack, primitive: Field, present: served, untracked: true, was: input_ladder_descend_ack}
  - {id: preview_none, primitive: FieldRow, present: "served and dry_run = none and preview_result = none", was: txt_ladder_preview_none}
  - {id: preview_unreadable, primitive: FieldRow, present: "served and preview_result = unreadable", was: txt_ladder_preview_unreadable}
  - {id: preview_refusal, primitive: FieldRow, present: "served and preview_result = refused"}
  - {id: preview_block, primitive: CardShell, present: "served and held", was: block_ladder_preview}
  - {id: preview_counts, primitive: FieldRow, of: dry_run, present: "served and held", was: txt_ladder_preview_counts}
  - {id: preview_hash, primitive: FieldRow, of: dry_run, present: "served and held", was: txt_ladder_selection_hash}
  - {id: preview_empty, primitive: FieldRow, of: dry_run, present: "served and held", was: txt_ladder_preview_empty}
  - {id: no_preview_no_commit, primitive: FieldRow, present: "served and dry_run = none"}
  - {id: commit_refusal, primitive: FieldRow, present: "served and commit_result = refused", was: block_ladder_refusal}
  - {id: commit_error, primitive: FieldRow, present: "served and commit_result = failed"}
  - {id: result_line, primitive: FieldRow, present: "served and commit_result = committed", was: block_ladder_result}
  - {id: reaches, primitive: FieldRow, present: "served and sheet != none", was: txt_ladder_reaches}
  - {id: not_reached, primitive: FieldRow, present: "served and sheet != none", was: txt_ladder_not_reached}
  - {id: undone, primitive: FieldRow, present: "served and sheet != none", was: txt_ladder_undone}
  - {id: irreversible, primitive: FieldRow, present: "served and sheet = descend_sheet", was: txt_ladder_irreversible}
  - {id: limits_unavailable, primitive: FieldRow, present: "served and sheet != none and catalogue = ok and not catalogue.known", was: txt_ladder_limits_unavailable}
  - {id: scope_keys_count, primitive: FieldRow, present: served, was: txt_ladder_keys_count}
  - id: quarantine_sheet
    primitive: ConfirmSheet
    was: {root: sheet_ladder_confirm, confirm: btn_ladder_commit, cancel: btn_ladder_cancel}
    while: "served and held and rung = quarantine"
    confirm:
      - drop: [held_rows]
      - issue: quarantine
        on_ok: [{set: {commit_result: committed}}]
        on_refused: [{set: {commit_result: refused}}, {open: quarantine_sheet}]
        on_fail: [{set: {commit_result: failed}}, {open: quarantine_sheet}, {ask: held_rows}]
  - id: descend_sheet
    primitive: ConfirmSheet
    while: "served and held and rung = descend"
    confirm:
      - drop: [held_rows]
      - issue: descend
        on_ok: [{set: {commit_result: committed}}]
        on_refused: [{set: {commit_result: refused}}, {open: descend_sheet}]
        on_fail: [{set: {commit_result: failed}}, {open: descend_sheet}, {ask: held_rows}]
  - id: deadmit_sheet
    primitive: ConfirmSheet
    while: "served and held and rung = deadmit"
    confirm:
      - drop: [held_rows]
      - issue: deadmit
        on_ok: [{set: {commit_result: committed}}]
        on_refused: [{set: {commit_result: refused}}, {open: deadmit_sheet}]
        on_fail: [{set: {commit_result: failed}}, {open: deadmit_sheet}, {ask: held_rows}]
  - id: refuse_writes_sheet
    primitive: ConfirmSheet
    while: "served and held and rung = refuse_writes"
    confirm:
      - drop: [held_rows]
      - issue: refuse_writes
        on_ok: [{set: {commit_result: committed}}]
        on_refused: [{set: {commit_result: refused}}, {open: refuse_writes_sheet}]
        on_fail: [{set: {commit_result: failed}}, {open: refuse_writes_sheet}, {ask: held_rows}]

```

```yaml csd:acts
acts:
  - {id: check, effect: [{ask: verdict}], was: btn_load_named_moderator}
  - id: file
    effect:
      - issue: file_report
        on_ok: [{set: {filed: true, failed: false}}]
        on_refused: [{set: {filed: false, failed: true}}]
        on_fail: [{set: {filed: false, failed: true}}, {ask: verdict}]
    was: btn_file_moderation
  - id: flag_send
    effect:
      - issue: flag_subject
        on_ok: [{set: {flagged: true, failed: false}}]
        on_refused: [{set: {flagged: false, failed: true}}]
        on_fail: [{set: {flagged: false, failed: true}}, {ask: verdict}]
    was: btn_flag_subject
  - {id: open_delegation, effect: [{leave: true}], was: btn_open_delegation}
  - {id: load_ladder, present: "served and catalogue = idle and delegations = idle", effect: [{ask: catalogue}, {ask: delegations}]}
  # The app hands the screen the edition it probed, before the ladder is read. A node it reads as
  # edition one is the starting state; this is the other, and nothing of the ladder is asked after it.
  - id: edition_probed_other
    present: "edition = one and catalogue = idle and delegations = idle and dry_run = none"
    effect: [{set: {edition: other}}]
  - id: preview
    present: served
    effect:
      - set: {preview_result: none}
      - drop: [held_rows]
      - call: dry_run
        on_ok: [{set: {preview_result: none}}]
        on_refused: [{set: {preview_result: refused}}]
        on_fail: [{set: {preview_result: unreadable}}]
    was: btn_ladder_preview
  - id: review_quarantine
    present: "served and held and rung = quarantine"
    enabled: "delegation_id != blank"
    reason: moderation.ladder.commit_blocked
    effect: [{open: quarantine_sheet}]
    was: btn_ladder_review
  - id: review_descend
    present: "served and held and rung = descend"
    enabled: "delegation_id != blank"
    reason: moderation.ladder.commit_blocked
    effect: [{open: descend_sheet}]
    was: btn_ladder_review
  - id: review_deadmit
    present: "served and held and rung = deadmit"
    enabled: "delegation_id != blank"
    reason: moderation.ladder.commit_blocked
    effect: [{open: deadmit_sheet}]
    was: btn_ladder_review
  - id: review_refuse_writes
    present: "served and held and rung = refuse_writes"
    enabled: "delegation_id != blank"
    reason: moderation.ladder.commit_blocked
    effect: [{open: refuse_writes_sheet}]
    was: btn_ladder_review

```

**Independent parts.** The verdict, the report and flag forms, and the ladder share no state:
the ladder on one side and, on the other, the verdict and the two forms, which share the community
text `group_key` (the verdict's field edits it and both forms send it) and so are one part. The
gate explores each part on its own and holds every law in each; the budget applies to the largest.

```yaml csd:parts
crossings: []
parts:
  report:
    inputs: [group_key, verdict, duty, filed, flagged, failed, file_report, flag_subject]
    instances: [
      moderator, verdict_word, fails_secure, candidate, community, check, screen, open_delegation,
      takedown_unavailable, duty, filed_id, message, error, flag, flag_subject, flag_id, allegation, targets, note, file, flag_send]
  ladder:
    inputs: [edition, selection, delegation_id, rung, delegation_pick, preview_result, commit_result, catalogue, delegations, held_rows, dry_run,
      quarantine, descend, deadmit, refuse_writes, sheet]
    instances: [
      ladder, ladder_not_here, held_rows_line, catalogue_line, delegations_line, delegation_chip, rung, scope_line, reaches_substrate,
      irreversible_note, attesting_key, attesting_keys, attestation_type, dimension_prefix, selection_after,
      delegation_id, reason, ladder_community, quorum_ids, revoked_after, descend_ack, preview_none,
      preview_unreadable, preview_refusal, preview_block, preview_counts, preview_hash, preview_empty,
      no_preview_no_commit, commit_refusal, commit_error, result_line, reaches, not_reached, undone,
      irreversible, limits_unavailable, scope_keys_count, quarantine_sheet, descend_sheet, deadmit_sheet,
      refuse_writes_sheet, load_ladder, edition_probed_other, preview, review_quarantine, review_descend, review_deadmit,
      review_refuse_writes]
```

**Draft, not gated: the two rungs whose sheet CC's table does not ask for.** This fence is not
a `csd:` block, so `check_csd5.py` does not read it. The pinned cells say the rows `judge`
(annotate, throttle, throttle release, re-admit) and `accept_writes` land need no confirm, and
the screen puts its one sheet in front of both, so the gate would refuse the model as built
(L6). The screen's behaviour is not changed to pass: the gap `ladder-sheet-before-every-rung`
holds the difference, and the question for CIRISConstitution is what the `hard_case:{kind}` row's
scope is (the source does not state it), because that decides whether `judge` confirms. It moves
into the gated blocks when the code takes the CC-cell confirms, or when CC's cell for the rows
says confirm.

```yaml csd5-draft
local:
  # rung gains two values: judge, accept_writes
writes:
  # annotate, throttle, throttle release, re-admit: each lands a hard_case:admin_action:{op} row on 0.5
  # (src/admin_ops.rs:1372-1450, 2274-2297). Scope not stated in the source; self is the node's own ledger.
  judge:         {sends: [selection], adds: [delegation_id], previewed_by: dry_run, row: {family: "hard_case:{kind}", verb: attest, scope: self}, entered_at: community, confirm: false}
  # withdraws the de-admission rows (src/admin_ops.rs:2554-2575, 2941).
  accept_writes: {sends: [selection], adds: [delegation_id], previewed_by: dry_run, row: {family: "revocation:{entity_type}:{reason}", verb: withdraw, scope: federation}, entered_at: community, confirm: false}
acts:
  - {id: review_judge, present: "held and rung = judge", enabled: "delegation_id != blank", reason: moderation.ladder.commit_blocked, effect: [{open: judge_sheet}]}
  - {id: review_accept_writes, present: "held and rung = accept_writes", enabled: "delegation_id != blank", reason: moderation.ladder.commit_blocked, effect: [{open: accept_writes_sheet}]}
view:
  - id: judge_sheet
    primitive: ConfirmSheet
    while: "held and rung = judge"
    confirm:
      - drop: [held_rows]
      - issue: judge
        on_ok: [{set: {commit_result: committed}}]
        on_refused: [{set: {commit_result: refused}}, {open: judge_sheet}]
        on_fail: [{set: {commit_result: failed}}, {open: judge_sheet}, {ask: held_rows}]
  - id: accept_writes_sheet
    primitive: ConfirmSheet
    while: "held and rung = accept_writes"
    confirm:
      - drop: [held_rows]
      - issue: accept_writes
        on_ok: [{set: {commit_result: committed}}]
        on_refused: [{set: {commit_result: refused}}, {open: accept_writes_sheet}]
        on_fail: [{set: {commit_result: failed}}, {open: accept_writes_sheet}, {ask: held_rows}]
```

### 2.1 What is on this screen that CC does not put here

The screen carries a **fourth** duty vocabulary its own radio cannot express.
CC 4.5.5's scope table has four rows — `moderate`, `takedown`, `review`,
**`slash`** — and the enforcement ladder's tiers 2–4 every one require
`LADDER_SCOPE_SLASH` (`models/AdminLadder.kt:500,516,529`). The radio at the top
of the screen offers three. Filing a report and pulling a brake are two
different authorities sharing one card, and only one of them is named.

That is not an argument for adding a fourth radio button — a ModerationEvent is
a `moderate` act and three is right for it. It is an argument for the ladder
card saying which duty it is exercising, which it does not.

### 2.2 What is NOT on this screen that CC puts on the person

**Anyone may propose a moderation action** (CC 4.5.13, the open-labeling path):
a report → `scores` Contribution against a target, opening the 48-hour window.
That control exists — `ModerationProposalSheet.kt`, three actions
(`btn_moderation_action_report` / `_takedown` / `_question`) — and it is mounted
on **`InteractScreen.kt:765`**, the chat surface in Just me › Chats. So the
circles that carry the Moderation card carry only the duty-holder's half, and
the half CC opens to every member is reachable only from a conversation.

A person in Local community › Safety who does not hold `moderate` has, on this
screen, nothing they are permitted to do.

What the sheet does while the route does not exist
(`blocked_by: CIRISServer#665`):

* It posts to the **node** (`{nodeUrl}/v1/safety/reports`), where the FSD
  puts `src/safety/report.rs`, not to `$baseUrl` (the agent on a with-AI
  install, which does not proxy it).
* The content id it is handed is sent as `target_id`, not as `target_key_id`
  — a message id is not a key. The author's
  key rides as `target_key_id` only when the caller knows it (today, never).
* A 404 is `txt_moderation_proposal_not_on_this_node`: "this node can't take
  a community proposal yet (needs CIRISServer#665)", the submit button
  disabled, nothing filed. Not a failed submit (`txt_moderation_proposal_error`).
* **The minor gate.** Before any request the sheet reads this person's age
  assurance (`GET /v1/safety/age-assurance/{self}`); a RECORDED `minor` band is
  refused on the device (`txt_moderation_proposal_refused_minor`) with the
  steward path named (CC 3.4.13). No record is not a refusal: CC 4.5.13 says
  *anyone* may propose, the node adjudicates, and locking every unrecorded
  person out of reporting harm would serve nobody the gate protects.
  `ModerationCatalogueTest` shows the refused case makes no request at all.
* **A separate rule: a minor cannot hold a duty** (CC `bf02d42`). A
  `delegates_to` onto a minor-band user confers no duty and names no moderator
  (`minor_cannot_hold_duty`), and `is_named_moderator` excludes a minor-band
  key. So a minor is never a moderator or a named-moderator candidate, and
  cannot hold `moderate`, `slash`, `takedown` or `review`. The ladder's duty
  radio and any appoint path must refuse a minor appointee by name, and a
  candidate the node excludes for minority is drawn as excluded, never as "no
  candidate". This is not the proposal gate above: anyone may propose (CC
  4.5.13), and the two rules must not be merged.
* Its copy is in the bundle (`moderation.proposal.*`) and its spinner uses a
  token.

### 2.3 The tags G1 needs, and why each one

On a 0.6 node most routes behind these tags are not served (§3.1: **0.6: pending (CIRISServer)**), and §3.1 says what each part draws there today.

G1 is "moderation exposure contract: test tags before any brake UI ships". This
is that list. Every row is a value the screen renders, and **every tag is
real**. The `why` column is why a flow cannot go without it.

| tag | what it carries | why the flow cannot go without it |
|---|---|---|
| `screen_moderation` | the screen root (the scroll column) | "the Moderation card composed", so a blank screen and a working one differ by more than what a flow fails to find (CSD-003 §2) |
| `txt_named_moderator_verdict` | `operate` \| `auto_promote` \| `quiesce`, as its text | the CC 4.5.4 verdict; `one_of` is enforceable, and a fourth value renders as "not cleared to operate", never as itself |
| `txt_named_moderator_fails_secure` | the fail-secure sentence | CC 4.5.4 rule 3 is the reason `quiesce` is not a failure report |
| `txt_named_moderator_none` | the never-asked state | distinguishes "no community named" from "no moderator" |
| `txt_named_moderator_error` / `_not_on_this_node` | the read failure / the absent route | distinct from the never-asked state, in two tones |
| `spinner_named_moderator` | the in-flight read, on the button | the verdict area is blank while loading, never the empty sentence |
| `txt_moderation_filed_id` | the returned attestation id | the only evidence the report landed |
| `row_named_moderator_candidate` | the auto-promote candidate | who, without why: the track record is not in the body yet (§3) |
| `txt_ladder_preview_counts` | rows (as text) + targets | `number:` can read a blast radius out of it |
| `txt_ladder_not_reached` | the "does NOT reach" block, always present | **the single most important tag on this screen.** Beside it: `txt_ladder_reaches`, `txt_ladder_undone`, `txt_ladder_reaches_substrate`, and `txt_ladder_scope` on the card |
| `txt_ladder_irreversible` | tier 3's banner | "there is no un-descend" is asserted, not just coloured |
| `txt_ladder_limits_unavailable` | the missing-bundle fallback | a limit the app cannot state is its own fact; it is tagged as such wherever a limit block falls back |
| `txt_ladder_not_on_this_node` | the ladder on a node that does not serve it (edition 2, or an edition not read yet) | a rung offered there is a button that can only fail; the line is the whole section |
| `txt_ladder_catalogue_fallback` | the compiled ladder standing in | a compiled ladder shown as the node's is the drift `/v1/operations` exists to end |
| `chip_ladder_delegation_{i}` / `txt_ladder_delegations_*` | the owner's usable delegation ids, or why there are none | the id every act is taken under, from the node, not from a paste |
| `card_moderation_flag` / `btn_flag_subject` / `txt_flag_id` | the Flag card, its send, and the returned attestation id | the only evidence a flag was recorded; the card says a flag hides nothing yet |
| `txt_file_takedown_unavailable` | "taking a file down by legal basis isn't available yet" | a blocked act (CIRISPersist#1160) is said, not left out |

**What is not offered at 0.5.245.** No room window, 2/3 threshold, expected-active base or 48-hour fallback is enforced until persist v62 (CIRISPersist#1173; whether #1173 landed in v62.0 is OPEN: persist, not yet re-verified), so no surface may promise one: the bundle's "The 48-hour community window is open" stays unshown. `POST /v1/safety/reports` and `POST /v1/safety/moderation` are not offered for a room, and `POST /v1/safety/flag` only to a founder or a delegated holder once persist 61.0.2 narrows the duty reads (#1195).

### 2.4 Flags, and moderation from an item's menu

Everything this section describes is the 0.5.x contract, but for what a held item says and Reveal, which a 0.6 node serves since 0.7.7. It serves flag and clear on an item since then too, and this client draws neither there (CIRISClient#512). The rule and reconsider routes, `POST /v1/safety/flag` and `POST /v1/safety/moderation` are **0.6: pending (CIRISServer)** (§3.1).

**The Flag card** (`POST /v1/safety/flag`, CC 4.5.13): a moderator records that
a subject key's content was `reported` or is an `infohazard` in this community,
or clears an earlier flag. The node admits it only from a holder of the
`moderate` duty and refuses anyone else 403, rendered by id. **A flag is
recorded and hides nothing yet**: no listing, file read or transcript honours it
before ciris-server 0.5.243, and the card says so.

**From an item's menu.** A chat message's ⋮ (CSD-091) and a room file's receipt
(CSD-007) offer *Moderate the author*, which opens this screen with the report
form prefilled (`SafetyViewModel.prefillFromItem`): the community is the room
and the target is the item's AUTHOR key, because a moderation event is about a
key. An allegation or a note typed about another author, or in another room,
doesn't come along. For a viewer who does not hold `moderate` in the room it is drawn
unavailable, "only a moderator of this room".

**Flag and clear an item (server 0.5.246).** The same menu and receipt let a
holder of the room's `moderate` duty flag THE ITEM, a message or a room file,
and clear a live flag:

- *Flag as reported…* and *Flag as potentially harmful…*
  (`mi_chat_flag_reported_{id}`, `mi_chat_flag_infohazard_{id}`;
  `btn_file_act_flag_reported_{id}`, `btn_file_act_flag_infohazard_{id}`). Each
  opens a confirm (`sheet_moderation_flag`) with three facts: the class, that
  every reader (the moderator and the author included) sees a notice in its
  place until they choose to see it and nothing is deleted, and that the moderator's own key signs it. Confirm sends
  `POST /v1/chat/{room}/items/{attestation_id}/flag {"class": "reported" | "infohazard"}`.
  It is confirmed because it widens: it changes what every member reads.
- *Clear the flag* (`mi_chat_clear_flag_{id}`, `btn_file_act_clear_flag_{id}`),
  drawn while the item's `moderation.flag` is set, sends
  `POST /v1/chat/{room}/items/{item_attestation_id}/clear` in one step. A clear
  narrows, so no confirm stands in front of it. The flag's history stays. The id
  is `moderation.item_attestation_id`, the version that carries the flag, since a
  flag on an earlier version of an edited message holds every later one; the
  current id there answers 409 `moderation.nothing_to_clear`.

They are drawn only for a moderator and never on the viewer's own message: the
node refuses anyone else (`moderation.not_a_moderator`), and a list of acts a
member may not take helps nobody. A class is offered only where flagging it
changes what readers see: the live class is not offered again, since flagging
it twice signs nothing, and *reported* is not offered under a live
*potentially harmful*, because the more severe class leads and the row would
change nothing. To move down, a moderator clears and then flags. After either act the screen reads the
transcript or the listing again and draws the node's `moderation` view; it
keeps nothing from the response. A refusal is drawn by its id:
`moderation.not_a_moderator`, `moderation.nothing_to_clear`,
`moderation.unknown_class`, `moderation.flag_failed`,
`moderation.delegate_may_not_moderate` (a delegate session may do neither).
**Observed over HTTP, not through this screen** (2026-11-12, two nodes built
at CIRISServer `release/0.5.246` `2bfb48a7`, each person on their own node, a
pair room): a flag hid the message on the moderator's node at once and on the
author's 12 s later; reveal returned the body on each node; raising the class
reset each reader's reveal; clear lifted it on both. `nothing_to_clear` and
`unknown_class` came back by id with this client's sentences. The menu items
and the confirm were not driven on a node; view-model tests cover them against
a fake. In a pair room both people hold every duty, so `not_a_moderator` could
not be provoked there; it was, on a three-node room of an earlier build.
Until 0.5.246 this menu's flag item went to `POST /v1/safety/flag` on the
author's key, signed by the node, which a room's readers ignore. Moderating another member's room file (withdrawing or
hiding it) **does not work yet**: no route lets a moderator withdraw a file they
did not author, and no read consults moderation events (§3).


**What a held item says (since server 0.7.7).** A held message or file keeps its row and loses its content
for everyone, the author and the moderator included. Its `unopened_reason` is `withheld_by_moderation`, or
`moderation_undecided` while the node still checks a flag. The row says why (`models/chat/HeldItem.kt`
`heldWords`, one reading for the transcript, a file's line and the files panel):

| `held_reason` | what it says |
|---|---|
| `flag` | a moderator of this room flagged this as {class}; you can choose to see it |
| `gated` | the members lifted a moderator's hold, and it stays behind this notice; you can choose to see it |
| `removed` | it was reported and nobody kept it within 48 hours, so it isn't shown |
| `undecided` | it is held while this device checks a moderator's flag; it shows if the flag doesn't stand |

* **A way to open it is offered only where `may_reveal` is not false**, on the message, on a file's line in
  the chat, on the file's row and in its receipt (`canReveal`). No sentence says "you can choose to see
  it" where that is not so. `moderation_undecided` is never opened.
* **`{class}` is an id and is never drawn.** `infohazard` and `reported` have words; an item of any other
  class says the sentence it said before 0.7.7. The reveal confirm names every class the choice covers
  (`classes`), and leaves that line out when one of them has no word.
* **Absent members read as before:** a node that sends no `held_reason` and no `may_reveal` draws the
  0.5.243 sentence, the note and Reveal.
* A refused choice is drawn by its id; `moderation.cannot_be_shown` (409) is what a node answers where
  nothing can open the item.
* Nothing here flags, reports, clears, appeals or rules: on an edition 2 node those acts are not drawn,
  on a message or on a file (CIRISClient#512).

**Reveal (server 0.5.243).** Flags come only from holders of the room's
`moderate` duty. A withheld message shows why and offers Reveal
(`btn_moderation_reveal_{id}`); a confirm in three facts (what it is flagged as, or, where the client
has no word for one of its classes, why it is held; never an id and never half the list) says it opens the item for this viewer,
on their own devices, and nobody else, signed as their own consent to this one
item, `POST /v1/chat/{room}/items/{item_attestation_id}/reveal`. The note beneath
(`chat_moderation_note_{id}`) gives the flag, or that it was cleared, and any
appeal's standing. Delegates are refused.

**Hide again (server 0.7.7).** The choice can be taken back: `POST /v1/chat/{room}/items/{item_attestation_id}/hide`
withdraws this viewer's own consent, and the item is held on their devices again (CC 4.5.13). It opens nothing to
anybody, so it is one step. The app doesn't offer it yet (gap `hide-again-not-offered`).

**What is flagged in the room (server 0.7.7).** `GET /v1/chat/{room}/flags` lists every flagged item with who flagged
it, as what and when, and whether it was cleared; `GET /v1/chat/{room}/items/{item_attestation_id}/moderation` reads one
item. They are for a moderator's own list, which comes with the acts themselves (CIRISClient#512; gap `room-flags-not-read`).

**Appeal and ruling (server 0.5.246, CC 4.5.5).** A flag can be appealed, and a
reviewer of the room rules on the appeal:

- **Appeal.** The AUTHOR of a flagged message, on their own message, and a
  holder of `review` on anyone's, sees three items, one per grounds: *there is
  new evidence*, *the process wasn't followed*, *the people who decided were
  compromised* (`mi_chat_appeal_{grounds}_{id}`). Each opens a confirm
  (`sheet_moderation_appeal`): the grounds; that a reviewer of this room is
  asked to rule and the flag stays until they do; and that the person's own key
  signs it. Confirm sends
  `POST /v1/chat/{room}/items/{item_attestation_id}/reconsider {"grounds": "new_evidence" | "procedural_error" | "quorum_compromise"}`.
  It is hidden while an appeal is already `filed` and offered again after a
  ruling that left the flag (`upheld`, `partial`); the node admits a new filing
  then. It is the one moderation act drawn on the viewer's own message.
- **Ruling.** While `moderation.reconsideration` is `filed`, a holder of
  `review` sees three items, one per outcome
  (`mi_chat_rule_{outcome}_{id}`): *the flag stays* (`upheld`), *the appeal is
  right in part, and the flag stays* (`partial`), *lift the flag* (`reversed`).
  Each opens a confirm (`sheet_moderation_rule`) and sends
  `POST /v1/chat/{room}/items/{item_attestation_id}/rule {"outcome": "upheld" | "partial" | "reversed"}`.
  Only `reversed` changes what anyone reads: it lifts the flag for every
  member. `partial` is recorded and applies nothing narrower, so the screen
  says the flag stays and never "in part".
- **The same person may hold both duties.** In a founder-moderated room the
  founder holds `moderate` and `review`, so whoever flagged may also rule. The
  Constitution promises recused reviewers and has not defined them for a room.
  When the reviewer also moderates, the confirm's note
  (`moderation_rule_note`) says this may be a ruling on their own flag and that
  the room has no separate-reviewer rule yet. It does not stop them.
- **On a room file** the same acts sit on the receipt
  (`btn_file_act_appeal_{grounds}_{id}`, `btn_file_act_rule_{outcome}_{id}`).
  The files screen does not know whose file it is, so an appeal is offered on
  any flagged file and the node says who has standing
  (`moderation.no_standing`), as it does for rename and withdraw.

Refusals are drawn by id: `moderation.nothing_to_appeal`,
`moderation.no_standing`, `moderation.unknown_grounds`,
`moderation.not_a_reviewer`, `moderation.unknown_outcome`,
`moderation.nothing_to_rule`, `moderation.appeal_failed`. **Observed over HTTP,
not through this screen** (same run): the author's appeal reached the
reviewer's node in 3 to 9 s, including one filed in the seconds after the
moderator raised the class; `upheld` and `partial` reached the author in 21 s
and left the item flagged and withheld; `reversed` lifted the flag and
returned the body on the author's node in 21 s; an appeal after it answered
`nothing_to_appeal`; a new flag after the reversal took effect at once.
`nothing_to_rule`, `unknown_grounds` and `unknown_outcome` came back by id.
`no_standing` and `not_a_reviewer` were provoked on a three-node room of the
`2ae2d8a8` build. Two defects this run's predecessors found are fixed in
`2bfb48a7`: on `d892af04` no appeal crossed between nodes and a flag never
reached a third member (the contact grant did not carry those rows), and on
`2ae2d8a8` an appeal against a superseded flag row was lost. Takedown is not in 0.5.246 (CIRISPersist#1260) and stays drawn
unavailable.

### 2.5 The members' lift (CC 4.5.13, v1.0-rc22) — not built

A duty holder's single-signature act takes effect at once, and the room's members
may lift it. Nothing here offers it yet: CC marks the claim staged
(`CLM-members-lift-moderator-act`, CIRISServer#873), and no node serves it. It is a
different act from *Rule: lift the flag…* (§2.4), which is the ruling on an appeal.

The count is the policy row `moderation_overturn`: its fraction, base, floor and window
are read from the node and never typed here. When a surface is built:

- **Who counts:** the members seated at the head the act names, less the act's author,
  each by their own signed `objection:raised` row naming the act. Nobody who joined
  later counts.
- **Where it can't happen, it is not offered.** The floor is two voices and the author is
  not one, so where the author is one of two members no lift is possible. In a room of
  two the control is absent, with no disabled stand-in.
- **What it undoes:** a warning, a block for the room, a withhold, and a takedown still
  inside its withhold window. A restored item returns behind the interstitial, never to
  plain view.
- **What it never reaches:** a removal on an immediate-removal basis, and a ruling on a
  privately filed report. No objection names the report or its reporter. A removal from
  the roster, except of an agent's key, is not a moderator's act and has its own door.
- **Afterwards:** the same moderator may not take the same act on the same item again
  without new facts stated in it. Another holder may.

## 3. Contracts (who)

Verified against ciris-server 0.5.217, route literals in `src/`. The table is the 0.5.x contract; §3.1 says what a 0.6 node (edition 2) serves of it.

| value | endpoint | owner | state |
|---|---|---|---|
| file a ModerationEvent | `POST /v1/safety/moderation` | CIRISServer `src/safety/moderation.rs:492` | **live** |
| named-moderator verdict | `GET /v1/safety/named-moderator/{community_key_id}` | CIRISServer `src/safety/named.rs:434` | **live** |
| ladder preview | `POST /v1/admin/preview` | CIRISServer `src/admin_ops.rs:4263` | **live** — `CIRISApiClient.adminPreview` (`CIRISApiClient.kt:1152`) |
| tier 0 — annotate | `POST /v1/admin/annotate` | CIRISServer `src/admin_ops.rs:4264` | **live** — every rung below is posted by `adminLadderCommit` (`CIRISApiClient.kt:1202`, `POST {nodeUrl}{op.route}`) with the route taken from `AdminLadderOp` (`models/AdminLadder.kt:476`) |
| tier 1 — throttle | `POST /v1/admin/throttle` | `src/admin_ops.rs:4265` | **live** — `AdminLadder.kt:483` |
| tier 1 — release | `POST /v1/admin/un-throttle` | `src/admin_ops.rs:4266` | **live** — `AdminLadder.kt:490` |
| tier 2 — quarantine | `POST /v1/admin/quarantine` | `src/admin_ops.rs:4268` | **live** — `AdminLadder.kt:498`. **Refused on v62:** the node signs the marker (0.5.252 `build_marker`, `:1554-1571`); a moderator-signed route is 0.6: pending (CIRISServer, O11) |
| tier 2 — release | `POST /v1/admin/un-quarantine` | `src/admin_ops.rs:4272` | **live** — `AdminLadder.kt:506`. **Refused on v62**, as quarantine |
| tier 3 — descend | `POST /v1/admin/descend` | `src/admin_ops.rs:4275` | **live** — `AdminLadder.kt:515`; quorum as served by `GET /v1/operations`, no inverse. On v62 the count is the community's own rule, never a literal 2: **OPEN — CIRISServer**. Its payload leg calls `Engine::evict_actor` per target today. **Moving onto `purge_rows` by actor** (CIRISPersist#1046, answer 5; v54.1.0), with `evict_actor` still the bytes-plane primitive underneath. The route, its community `slash` authority and this rung are unchanged. The generic, trust-root form of the same door is CSD-108 |
| tier 4 — de-admit | `POST /v1/admin/deadmit` | `src/admin_ops.rs:4276` | **live** — `AdminLadder.kt:525` |
| tier 4 — re-admit | `POST /v1/admin/re-admit` | `src/admin_ops.rs:4277` | **live** — `AdminLadder.kt:533` |
| tier 4 — refuse writes | `POST /v1/admin/refuse-writes` | `src/admin_ops.rs:4280` | **live** — `AdminLadder.kt:541` |
| tier 4 — accept writes | `POST /v1/admin/accept-writes` | `src/admin_ops.rs:4284` | **live** — `AdminLadder.kt:550` |
| **the ladder itself, as data** — op, route, tier, scope, quorum, inverse, `reaches_substrate` | `GET /v1/operations` | CIRISServer `src/operations_catalogue.rs:50` (ROUTE), rows `:82-182`; ungated | **live and READ** (CIRISClient#109). `AdminLadderViewModel.load()` → `CIRISApiClient.getOperations` → `LadderRung.fromCatalogue` (`models/NodeCatalogue.kt`): the chips, tier, scope, quorum floor, reversal pair and `reaches_substrate` are the served row's, joined to this app's labels and message ids by op token (`AdminLadderOp.wireOp`; `throttle_release`, `de_admission` are not derivable from the enum name). A served op with no compiled entry is still a rung, under its token; the commit posts to the SERVED route. A node without the route keeps the compiled ladder and says so (`txt_ladder_catalogue_fallback`, in the error tone); a failed read likewise, with its detail. `NodeCatalogueTest` + `ModerationCatalogueTest` are the acceptance tests the issue asked for |
| the scopes a delegation may carry | `GET /v1/vocabulary` → `delegation_scope.moderation` | CIRISServer `src/vocabulary_surface.rs:50`; ungated | **live and read by CSD-090** (`getVocabulary`, CIRISClient#108). On THIS card the duty radio (`ModerationDuty`, `models/safety/SafetyModels.kt:135`) is the request enum of `moderation.rs::Duty` and is correct to be fixed; the ladder's per-rung scope now comes from the `/v1/operations` row above, so `LADDER_SCOPE_*` survive only in the compiled fallback |
| **the owner's usable delegation ids** | `GET /v1/admin/self` → `owner_delegations[]` | CIRISServer `src/admin_ops.rs:3348` (read), `owner_serve_delegations` `:3470-3526`, on `integ/0.5.218` (CIRISServer#676) | **live in 0.5.218, read.** `OwnerDelegationDto` (`models/selfreader/SelfAndReaderOps.kt`); the picker is `chip_ladder_delegation_{i}`. **On 0.5.218 every returned row carries `infra:serve`** (`REQUIRED_SCOPE_SELF_DIRECTED`, `:286`): that is the tier S/R scope, and tiers 0–4 require the NAMED row to carry `review`/`moderate`/`slash` itself (`resolve_authority` `:1039`, `authority_scope_absent`). So on this ladder the node's list will, today, carry nothing usable, and the card says exactly that (`txt_ladder_delegations_none_usable`: "returned N delegation(s) carrying infra:serve; none carries slash") rather than offering an id the node would refuse. A node before 0.5.218 returns no field (`txt_ladder_delegations_not_returned`). Upstream ask, not yet filed: return the owner's `review`/`moderate`/`slash` rows too, or let an owner session resolve the delegation (CIRISServer#676 option 2) |
| the caller's key | `GET /v1/federation/self-key-record` | CIRISServer | live — `SafetyViewModel.probeIdentityAndStatus`; the `signer_key_id` on the report |
| the caller's protective posture | `GET /v1/safety/status/{key_id}` | CIRISServer `src/safety/age.rs` | live — read on open; rendered by CSD-066 |
| the owner's own stated band, when the aggregate read fails | `GET /v1/self/age` | CIRISServer `src/self_age.rs` | live since 0.6.0 — read on open through the shared safety view model; rendered by CSD-066 |
| whose posture | `GET /v1/setup/owned-nodes` (`owner`) | CIRISServer | live — the same probe: the posture's subject is the owner's fed-ID, not the node key (CSD-066 §3). The node key stays this card's `signer_key_id` today. **On v62 the node key must not be the signer of a `quarantine:*`, `slashing:*` or `moderation:*` row**, and an act is valid only when the signer holds the duty at the row's instant (CC 3.4.7.3 "The rule"); a delegation id the node holds for its owner does not make the node the signer |
| the proposer's age band (§2.2's minor gate) | `GET /v1/safety/age-assurance/{key_id}` | CIRISServer `src/safety/age.rs` | live — read by `ModerationViewModel` before a proposal; that view model is mounted on Interact, so the route checker files it under CSD-091's screen, not this one |

The line numbers above are 0.5.217's; on `integ/0.5.218` the admin rungs are at
4360-4380 with the same set, and `/v1/operations` and `/v1/vocabulary` are
byte-identical.
| the candidate's track record | **missing** — the verdict body carries `candidate_key_id`, not `moderation_track_record` | CIRISServer | blocks `row_named_moderator_candidate` |
| **anyone-may-propose** (CC 4.5.13) | `POST /v1/safety/reports` — **missing** | CIRISServer | `blocked_by: CIRISServer#665`. The client calls it (`CIRISApiClient.proposeModeration`, on the NODE url); `src/safety/report.rs` is specified in CIRISServer `FSD/MODERATION_CHILD_SAFETY.md` §4.4 and does not exist on `origin/main` or `integ/0.5.218` (`src/safety/` is six files, no `report.rs`; no route literal). The sheet says so in words (§2.2) |
| flag or clear a subject | `POST /v1/safety/flag {signer_key_id, community_key_id, subject_key_id, content_class: infohazard\|reported, action: flag\|clear}` | CIRISServer `src/safety/infohazard.rs` `flag` | **live, recorded only** (CC 4.5.13): duty-gated, a non-moderator is refused 403. The row is written, but no reader honours it yet: `GET /v1/drive`, `GET /v1/files/{id}` and the chat transcript still list, serve and show flagged content (the read side is planned for 0.5.243: a `moderation` object on flagged entries, the bytes or body behind a reveal). The card says it does not hide anything. `card_moderation_flag`; reached also from a chat message's or room file's menu, prefilled with the room and the author (`SafetyViewModel.prefillFromItem`) |
| flag or clear one room item | `POST /v1/chat/{room}/items/{attestation_id}/flag {class?: reported\|infohazard}` · `POST /v1/chat/{room}/items/{item_attestation_id}/clear` | CIRISServer `src/contacts_chat.rs` (`adopt/edge-v45` `05cbe665`, for 0.5.246) | **live on that commit, not yet on a tag**. Signed by the person's own key after `is_named_moderator(room, moderate)`; a non-holder is 403 `moderation.not_a_moderator`. Answers `{attestation_id, decision_attestation_id?, moderation}`. The read side withholds the item from every reader until each reveals it |
| appeal a flag, and rule on the appeal | `POST /v1/chat/{room}/items/{item_attestation_id}/reconsider {grounds}` · `POST /v1/chat/{room}/items/{item_attestation_id}/rule {outcome}` | CIRISServer `src/contacts_chat.rs` (`adopt/edge-v45` `e9866938`, for 0.5.246) | **live on that commit, not yet on a tag**. A filing is the flagged item's author's or a `review` holder's; a ruling is a `review` holder's only and answers the latest filing. Answers `{attestation_id, appeal_attestation_id, moderation}`. `reversed` lifts the flag for every member; `partial` changes nothing a reader sees |
| moderate another member's room file (withdraw / hide) | the moderation event above, on the file's author | CIRISServer | **does not work yet**: no route lets a moderator withdraw or hide a file they did not author (withdraw is author-only), and moderation events are not consulted by any read. Planned for 0.5.243 with the flag read side |
| take down a file by legal basis (withheld or destroyed on every node, counter-notice, then delete) | none yet | CIRISPersist · CIRISServer | **blocked_by CIRISPersist#1160**; `txt_file_takedown_unavailable` says so on the card |

**The last row is the gap that matters.** The only moderation path CC opens to a
member who holds no duty has no route behind it. The control is built, the
endpoint constant is written on both sides, and the request 404s — and the
sheet says that is what happened (§2.2).

**The filed report is not a CEG item on this screen.** `POST /v1/safety/moderation`
answers `{attestation_id, duty}` (`src/safety/moderation.rs:413`), no envelope,
so `txt_moderation_filed_id` is a line, not a hamburger (CSD-006 §1: a row
without the five facts is furniture). The ask is the envelope on the
response; without it the card does not pretend.

### 3.1 On a 0.6 node (edition 2)

Verified against the 0.6 candidate source (`CIRISServer` `eb88049b`) and the server owner's
answers of 2026-12-04. The client picks by `edition` on `GET /v1/federation/conformance`; the
ladder part reads it (§2.0); the report part does not yet. The last column is what the screen draws
today on such a node.

| route | 0.6 | what the screen draws today |
|---|---|---|
| `GET /v1/safety/named-moderator/{community_key_id}` | **0.6: pending (CIRISServer)**. Not mounted; the `/v1/safety/*` family is being scoped and its shape is not settled. | the 404 reads as not on this node: `txt_named_moderator_not_on_this_node` |
| `POST /v1/safety/moderation`, `POST /v1/safety/flag`, `POST /v1/safety/reports`, `GET /v1/safety/status/{key_id}`, `GET /v1/safety/age-assurance/{key_id}` | **0.6: pending (CIRISServer)**, same family. Whether each returns for 0.6.0: not stated (decides: Eric / CIRISServer); not mounted in 0.7.8 either. | the report and flag forms send, with the key id of the row below as `signer_key_id`. The node answers a bare 404, and both say what it is: "Moderation actions aren't available on this device yet." (`moderation.ladder.not_on_this_node`) |
| `GET /v1/federation/self-key-record` | **served since 0.6.0**: 200 `{key_id, format: "edition2:key:record", statement_hex}`, the node's own key; 404 `federation.self_key_record_not_held`, 503 `federation.self_key_record_unreadable` (`src/federation_admin.rs:151`) | not drawn; `key_id` goes with the report and the flag. When the read failed it is asked again at the press; when that fails too, both forms say that this device couldn't read its own key (`mobile.safety_own_key_unread`, `txt_moderation_error`) and send nothing |
| `POST /v1/admin/{preview, annotate, throttle, un-throttle, quarantine, un-quarantine, descend, deadmit, re-admit, refuse-writes, accept-writes}` | **0.6: pending (CIRISServer)**. Not mounted, "not day one". Return not stated (decides: Eric / CIRISServer). | not asked: the ladder is not offered on edition 2. The section draws `txt_ladder_not_on_this_node` ("Moderation actions aren't available on this device yet."), no rung, no preview and no commit (CIRISServer#914) |
| `GET /v1/admin/self` | **0.6: pending (CIRISServer)**, same | not asked on edition 2. On an edition one node that refuses it: the error line `txt_ladder_delegations_error` with the status, not the not-returned line (gap `admin-self-refusal-drawn-as-error`) |
| `POST /v1/chat/{room}/items/{id}/{flag, clear, reveal}` | **served since 0.7.7** (`src/room_moderation.rs:473-475` there). A flag holds an item only where its signer holds `moderate` in the room | not reached from this screen. A chat and Files draw what a held item says, and Reveal (§2.4); neither draws flag or clear (CIRISClient#512) |
| `POST /v1/chat/{room}/items/{item_attestation_id}/hide` | **served since 0.7.7** (`src/room_moderation.rs:481`): the viewer's own consents on the item are withdrawn, and it is held again | not called (gap `hide-again-not-offered`) |
| `GET /v1/chat/{room}/flags`, `GET /v1/chat/{room}/items/{item_attestation_id}/moderation` | **served since 0.7.7** (`src/room_moderation.rs:477`, `:482`), to a member and to a delegate who may read the chat | not called (gap `room-flags-not-read`, CIRISClient#512) |
| `POST /v1/chat/{room}/items/{id}/{rule, reconsider}` | **0.6: pending (CIRISServer)**. Not mounted, "not day one". | not reached from this screen |
| `GET /v1/operations` | **served, same shape**: `{selection_cardinality, commit_fields, operations[{op, route, tier, scope, quorum, reverses, reaches_substrate}]}` (`src/operations_catalogue.rs`). **It still lists the `/v1/admin/*` routes above, which are not served**, so it says what the node would offer, not what it serves. | not read from this screen on edition 2: a catalogue that lists routes the node does not serve is not taken as an offer. When a node serves the ladder again, it names the member that says so (CIRISServer#914) and the gate reads that member |
| `GET /v1/vocabulary` | **served, same shape**: `delegation_scope.{all, infra, agency, moderation}` (`src/vocabulary_surface.rs`) | the duty scopes a delegation may carry |
| `GET /v1/communities/{community_id}` | **served**: a room carries `duty_holders`, a map from a duty to the key ids that hold it | not drawn on this screen |
| `GET /v1/chat/{community_id}/messages` | **served**: each message carries `author_duties`, the duties its author holds in the room | not drawn on this screen |

No 0.6 route is the moderation path for these acts. `POST /v1/accord/rows` takes an accord
statement and nothing else, so a moderation row does not go through it. The v62 refusal of a
node-signed `quarantine:*` marker still stands; the route that takes the duty holder's own
statement is **0.6: pending (CIRISServer)**, whatever the catalogue lists. No refusal reason id is
listed for a 0.6 route because none of the served routes above answers a refusal this screen
draws.


## 4. Flow (how)

Real tags only. Every step below is drivable against today's build; the steps
this screen most needs are the ones that cannot be written, and they are named
under each block rather than invented.

Land on `Moderation` (the runner walks the derived hop).

```yaml
expect:
  state: empty
  visible: [screen_moderation, input_moderation_community, btn_load_named_moderator,
            txt_named_moderator_none,
            duty_moderate, duty_takedown, duty_review,
            input_allegation_type, btn_file_moderation, card_enforcement_ladder]
  absent:  [txt_ladder_catalogue_fallback]
```

The last line holds on a node that serves `/v1/operations` (every 0.5.217+
node); on an older node it is `visible` instead, and the flow says which node
it was written for.

On a 0.6 node (edition 2) `card_enforcement_ladder` is `absent` and
`txt_ladder_not_on_this_node` is `visible`: the ladder is not offered there (§3.1).

Type a community key; press `btn_load_named_moderator`.

```yaml
expect:
  state: populated
  visible: [txt_named_moderator_verdict, txt_named_moderator_fails_secure]
  absent:  [txt_named_moderator_none, txt_named_moderator_error]
  one_of:  {txt_named_moderator_verdict: [operate, auto_promote, quiesce]}
```

Against a node where the read fails (the fixture's node stopped), the same
press ends in `txt_named_moderator_error`, never in `txt_named_moderator_none`.

Select tier 2 (`chip_ladder_quarantine`), fill `input_ladder_attesting_key`,
`input_ladder_community_id`, `input_ladder_delegation_id`, `input_ladder_reason`,
then `btn_ladder_preview`.

```yaml
expect:
  visible: [block_ladder_preview, txt_ladder_selection_hash]
  absent:  [txt_ladder_preview_none]
```

Press `btn_ladder_review`.

```yaml
expect:
  visible: [sheet_ladder_confirm, txt_ladder_reaches, txt_ladder_not_reached, txt_ladder_undone,
            txt_ladder_reaches_substrate, btn_ladder_commit, btn_ladder_cancel]
```

The limits and the not-reached sentence are on the sheet, by tag — the
assertion the sheet exists to make. Select tier 3 (`chip_ladder_descend`) and
review again: `txt_ladder_irreversible` is visible and `btn_ladder_commit` is
disabled until `input_ladder_descend_ack` holds the ack word.

Preview with a selection that matches nothing.

```yaml
expect:
  visible: [txt_ladder_preview_empty]
  absent:  [txt_ladder_preview_none, txt_ladder_preview_unreadable]
```

**Those three tags are the model for the rest of the screen.** `previewError` /
`previewRefusal` / no-preview / zero-rows are four distinct facts, and each has
its own tag: `txt_ladder_preview_unreadable`, `txt_moderation_preview_refusal`,
`txt_ladder_preview_none` and `txt_ladder_preview_empty`
(`ModerationScreen.kt:768-789`); the named-moderator half draws its four by tag
as well (§2).

## 5. QA plan

**Platforms.** All five. The hop is derived and identical on each.

**Acceptance — functional**
1. A person can tell `quiesce` from "we could not ask".
2. A person reads what an op does NOT reach before the signature, not after.
3. The committed hash is the previewed hash, and editing a hash-covered field
   drops the preview.
4. A refusal from the node is shown as a refusal, with the node's own token.

**Unit-tested (desktopTest, against a socket):** `NodeCatalogueTest` (the
served scope wins, a served op is never dropped, the fallback is a ladder) and
`ModerationCatalogueTest` (catalogue absent / unreadable, the owner's
delegation ids prefilled only when one carries the rung's scope and dropped on
a rung change, a typed id never overwritten, a node before 0.5.218, the
named-moderator failure as its own fact, the proposal sheet's 404 and minor
gate). Each was shown red before being believed.

**Not tested here.**
* The chain walk. Whether the signer holds the duty is decided by the node
  (CC 4.5.5 admit-(a)/(b)); no client assertion can stand in for it, and a
  fixture that admitted a non-holder would be testing the wrong machine.
* The 48-hour window (CC 4.5.13) — it is server-side governance and this
  screen renders none of it.
* The proposal path end to end: it has no route on either host (§2.2,
  CIRISServer#665). Its sheet is mounted on Interact, not here.
* `row_named_moderator_candidate` carrying a track record: the verdict body
  has none (CIRISServer#665, ask 2).
