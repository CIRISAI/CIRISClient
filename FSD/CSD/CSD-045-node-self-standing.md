# CSD-045 — This node's own standing (shed load · stop accepting · legal compulsion)

**CSD**: CSD-045 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the route-coverage pass
**Flow**: `testing/flows/drafts/csd-045-node-self-standing.yaml`
**Reads with**: CSD-036 (This node › Network, which hosts tier R)

```yaml csd:stage
stage: building
owner: CIRISClient
```

**Why `building`.** The card is a surface with a hop to derive:
`NavSurface.NodeSelf` under This node, `Screen.NodeSelfStanding`,
`NodeSelfStandingScreen.kt`. Every route is confirmed against CIRISServer
0.5 source. **A 0.6 node serves none of them** (§2.2): `admin_ops` is parked for
0.6 ("not day one"), so on a 0.6 node this screen is `not_on_this_node`. The owner's `delegation_id` is served from 0.5.218
(`GET /v1/admin/self` → `owner_delegations`, CIRISServer#676), and the client
reads it; on an older node the field is typed, and the screen says why. Not
`testable`: the floor is `unreleased` for the 0.5.218 half, and the flow has
not run on the matrix.

## 1. Mission (why)

**The owner of a node can say, on the record, what this node has done to itself:
it is shedding load, it has stopped accepting new work, or it is under legal
compulsion. They can lift each of these, and read all three standings side by
side, never folded into one.**

The node has all of this: CIRISServer#345, "Tier S", `src/admin_ops.rs`. It is
the one rung of the admin ladder that works while the node is **partitioned**,
because every act on it touches only this node's own database.

The compulsion declaration is the product's warrant-canary act, in its honest
form. It is not a standing "we have not been served" statement that goes silent
when a warrant arrives. It is an **affirmative, attributed declaration** that
force has been applied from outside the mesh. A reason is required, and naming
the compelling authority (`compelled_by`) is deliberately optional: an operator
under a gag order may be unable to name it, and the most constrained operator
must still be able to leave a trace. The act changes nothing the node does. It
is kept apart from "stopped accepting" so that no one downstream can mistake a
compulsion for a choice.

Serves **CC 3.1.9.4** (`hard_case:{kind}`, the attributed audit plane) and the
CC 3.2 owner-authority rule: only the node's responsible party may act here, in
person. A delegated bearer token cannot run any rung of this ladder.

## 2. Surface (what)

```yaml csd:surface
surface: node-self
screen: NodeSelfStanding
```

`nav_map` derives `btn_my_things -> nav_instrument_this_node ->
nav_epistemic_node_self`. Shown on every build: the routes are the node's and
need no agent. **It calls the node's address**, not `$baseUrl` — every method
defaults `nodeUrl = LOCAL_NODE_URL` (`CIRISApiClient.kt`, `getSelfStanding` and
the six `self*` acts). An agent older than 2.12.1 does not forward
`/v1/admin/*` to the node; the node address works on every agent version.

```yaml csd:shows
registry_sha256: 5f8ff71fd1415c88179b73a8b7d9a047613b22cb81f609909ca9ab9ccc2a8d69
fields:
  - ceg: x_private:self_standing_load_shed
    use: display-only
    type: "enum[in_force,lifted,never_declared,unreadable]"
    example: "never_declared"
    renders: "Shed load — Never declared / In force / Declared, then lifted / Standing unknown — could not read; four chips, four colours, four meaning lines"
    tag: chip_self_standing_load_shed
  - ceg: x_private:self_standing_accepting
    use: display-only
    type: "enum[in_force,lifted,never_declared,unreadable]"
    example: "in_force"
    renders: "Stop accepting — In force · Since 2026-09-25T14:02:00+00:00 · Reason recorded: planned migration"
    tag: chip_self_standing_accepting
  - ceg: x_private:self_standing_legal_compulsion
    use: display-only
    type: "enum[in_force,lifted,never_declared,unreadable]"
    example: "never_declared"
    renders: "Legal compulsion — Never declared. When in force: since, reason, and the confirm named 'authority not named' if none was given"
    tag: chip_self_standing_legal_compulsion
  - ceg: x_private:self_count_declarations
    use: display-only
    type: int
    example: 2
    renders: "Declared 2× · lifted 1× — history, not state: 'declared and lifted' is a different fact from 'never declared'"
    tag: text_self_counts_load_shed
  - ceg: x_private:owner_delegation_id
    use: display-only
    type: string
    example: "att-owner-serve-1"
    renders: "Owner delegation id — Named by this node: att-owner-serve-1 (mono). Read, never typed, on a 0.5.218 node"
    tag: row_self_owner_delegation
  - ceg: x_private:node_key_id
    use: display-only
    type: string
    example: "ciris-node-4a19c2"
    renders: "This node — ciris-node-4a19c2 (mono)"
    tag: row_self_node_key
```

**The three zeroes are three different facts, and the node says so**
(`admin.self.distinct_zeroes`, rendered at `text_self_distinct_zeroes`): never
declared, declared and lifted, and could not be read. They render differently
(`SelfStandingChip`: colour, label AND meaning line). `unreadable` is the error
treatment, never "not declared".

**The display strings come from the node.** Every standing carries
`message: {id, text}` (`admin.self.*`) and the response carries `partition` and
`distinct_zeroes` notes; the card resolves the `id` through the bundle and falls
back to `text` (`serverMessage`). It never writes its own sentence for a standing.

**Where the delegation comes from (CIRISServer#676).** Every act must name the
owner's own `infra:serve` delegation. A 0.5.218 node returns
`owner_delegations` beside the standings; the client's `OwnerAuthority` keeps four
facts apart and renders each differently:

| the node said | renders | tag |
|---|---|---|
| one delegation | the id, read-only | `row_self_owner_delegation` |
| several | a radio list, first selected | `opt_self_owner_delegation_{i}` |
| an empty list | "holds no delegation … cannot record this act"; the act cannot be sent, because the server re-derives the same set | `text_self_no_owner_delegation` |
| null with `owner_delegations_error` | a typed field, "could not read your delegations just now" | `input_self_delegation_id` + `text_self_delegation_fallback` |
| nothing (a node before 0.5.218) | a typed field, "this node can't name your delegation (older than 0.5.218)" | `input_self_delegation_id` + `text_self_delegation_fallback` |

**The act confirms.** A standing is an attributed, permanent record: a lift
supersedes it and never erases it. So every act goes `btn_self_declare_{axis}` /
`btn_self_lift_{axis}` → the dialog (`input_self_reason`, and
`input_self_compelled_by` on the compulsion declaration only) → `btn_self_review`
→ a `ConfirmSheet` (`sheet_self_act`) with exactly three facts: what is recorded
(`self_act_fact_1`: axis, declared/lifted, the reason, and for compulsion the
authority or "authority not named"), what it changes (`self_act_fact_2`: nothing
the node does; it stays in the history after it is lifted), who signs
(`self_act_fact_3`: you, as this node's owner, under the delegation). Confirm is
`btn_self_act_confirm`.

```yaml csd:states
populated: {tag: card_self_directed, renders: "all three axes, side by side (card_self_axis_{axis}), each with its own standing, since, reason and counts"}
empty:     {tag: chip_self_standing_load_shed, renders: "not a whole-card state: an axis that has never been declared is a chip saying 'Never declared', and the card always shows all three"}
loading:   {tag: progress_self_standing, renders: "the card frame with a progress affordance and no chip"}
error:     {tag: banner_self_unreachable, renders: "'This node could not be reached — the three standings are unknown, which is not nothing in force.' A refused read is banner_self_refused; a 503 with unreadable_axes is banner_self_unreadable_axes and every other axis still renders, with the unreadable one saying 'could not read', never 'never declared'"}
not_on_this_node: {tag: banner_self_refused, renders: "a 0.6 node mounts no /v1/admin/*: an id-less 404 is the route not mounted, and no standing is drawn (CSD/5 state `not_on_this_node`). Today the code draws it as a refusal (gap `not-on-this-node-drawn-as-refusal`)"}
```

### 2.1 The screen as a function of its inputs (CSD/5)

The blocks below are the screen as built today, on a 0.5.218 node and on a 0.6
node. One read decides what is drawn: `GET /v1/admin/self` at the node address.
Which edition the node is does not enter the model, because the node's own answer
says it: a 0.5.x node answers with the standings, and a 0.6 node does not mount
the route and answers an id-less 404 (§2.2). The client does not read `edition`
on this screen. When CIRISServer serves a 0.6 form of the route, the client picks
by `edition` on `GET /v1/federation/conformance` (edition 2 = 0.6, no member =
0.5.x), never by version string, and this card gets a second contract beside the
first.

`packaging/check_csd5.py` walks every state the three blocks allow and checks
the thirteen laws in each. **Read from source, not observed on a node:** every
`where:` clause, and the 0.6 404 (a 2xx whose JSON does not decode ends in `Unreachable`; that is not in the model) (no 0.6 node was asked for this route; the
server source has no handler for it).

* **One write, one sheet.** The six acts are one write in the model: `act`. Which
  axis and which of the six routes is the press that opened the dialog
  (`declare` is drawn on the load-shed and accepting cards; the compulsion card's
  own declare is `declare_compelled`; `lift` is on all three), and the sheet's
  `fact_1` names it. The model keeps what the dialog holds: the kind of act, the
  reason, the authority the person names (`compelled_by`, compulsion declaration
  only), and the delegation (typed, or picked from a list).
* **The write is `row: null`, confirmed.** The act writes `hard_case:admin_action:{op}`
  into persist's local `hard_case_events` (§3): unsigned, no `cohort_scope`, not a
  CEG row, and the registry's `hard_case:{kind}` has one vocabulary segment and cannot
  name it. So there is no CC cell to copy, and `confirm: true` is this card's own
  decision, on the ground the card already gave: the record is permanent, a lift
  supersedes and never erases, so there is no way back. It is not a read of CC's
  table. If CC names the family, the write takes that row and the cell decides.
* **A refused act leaves the standings as they were** and says so in
  `txt_node_self_act_result`. A recorded act asks for the standings again, and so does an act the node never answered, because the card does not know whether it was recorded (gap `act-unanswered-not-reread`).
* **The model over-approximates the compulsion card.** `per:` cannot tell the
  three axes apart, so `declare` stands for all three cards. In the code the
  compulsion card always opens `declare_compelled` (the dialog with
  `compelled_by`); the model's `declare` on that card is a state the code cannot
  reach. The old tag `btn_self_declare_legal_compulsion` is therefore
  `btn_node_self_declare_compelled`, not `btn_node_self_declare.legal_compulsion`.
* **Review's reason covers the usual cause only.** `reason_label` ("Reason
  (required)") names a blank reason. When the delegation is the cause, the line
  that says so is drawn by `no_delegation` or `delegation_fallback`, not by this key.
* **Left out of the model:** the sheet stays open with the label "Recording…"
  while the node answers (the model closes it at the press), the server's own
  sentence under each axis (`message`, no tag), and the per-row presence of
  `since`, `reason`, `delegation_id` and `event_id`, which the code draws one by
  one and the model draws as one `record` flag. `NodeSelfStandingScreen.kt` is a
  title over `SelfStandingSection` and holds the shell's `screen_node_self`, which
  is not a card instance, so the view does not name it.

```yaml csd:inputs
local:
  dialog:           {type: enum, values: [none, declare, declare_compelled, lift]}
  reviewing:        {type: bool, lives_while: "dialog != none"}
  reason:           {type: text, lives_while: "dialog != none"}
  compelled_by:     {type: text, lives_while: "dialog = declare_compelled"}
  typed_delegation: {type: text, lives_while: "dialog != none"}
  picked:           {type: enum, values: [first, other], lives_while: "dialog != none"}
  act_result:       {type: enum, values: [none, recorded, refused, failed]}
reads:
  # GET {node}/v1/admin/self (0.5.218, src/admin_ops.rs; getSelfStanding).
  #   read:        a 2xx, or a 503 whose body still carries `standings` (an axis unreadable).
  #   refused:     any other non-2xx without `standings` (with or without a body): 401/403 (session_absent, node_unowned, not_owner) or 5xx.
  #   not_mounted: an id-less 404: the route is not on this node. A 0.6 node mounts no /v1/admin/*
  #                (FSD/SERVER_0_6_REV1_PARKED.md: admin_ops "not day one"; src/ has no admin_ops).
  # failed: nothing readable arrived (SelfStandingOutcome.Unreachable).
  standings:
    of: []
    carries:
      kind:      {type: enum, values: [read, refused, not_mounted]}
      # `unreadable_axes` present, or a 503: banner_self_unreadable_axes.
      partial:   {type: bool}
      # OwnerAuthority from owner_delegations / owner_delegations_error (0.5.218, CIRISServer#676):
      # one id, several, an empty list, an error with null, or nothing (older node, or no read).
      authority: {type: enum, values: [one, several, none_held, unreadable, not_supplied]}
      # The standing of the axis a card is drawn for. `unrecognised` is a token this client does not know.
      standing:  {type: enum, values: [never_declared, in_force, lifted, unreadable, unrecognised]}
      # the axis carries since / reason / delegation_id / event_id (null for both non-facts)
      record:    {type: bool}
      # the response carries `distinct_zeroes` and `partition` notes
      notes:     {type: bool}
    where:
      # Only a read has standings, a partial reading, notes or a delegation answer.
      - "standings.kind = read or (not standings.partial and not standings.notes and not standings.record and standings.standing = never_declared and standings.authority = not_supplied)"
      # A record belongs to a standing that was declared (SelfAxisStandingDto: since is null for both non-facts).
      - "not standings.record or standings.standing in [in_force, lifted]"
      # An axis the node could not read is named by `unreadable_axes`, which is the partial reading.
      - "standings.standing != unreadable or standings.partial or standings.kind != read"
writes:
  # POST {node}/v1/admin/self/{shed,resume-load,stop-accepting,resume-accepting,compelled,compulsion-lifted}
  # body SelfCommit {delegation_id, reason, compelled_by?}; compelled_by is read by `compelled` alone.
  # The row is persist's local hard_case:admin_action:{op}: not a CEG family (see the card), so row: null.
  act: {sends: [dialog, reason, compelled_by, typed_delegation, picked], row: null, confirm: true}
defs:
  answered: "standings = ok and standings.kind = read"
  typed:    "standings.authority in [unreadable, not_supplied]"
  ready:    "reason != blank and (standings.authority in [one, several] or (typed and typed_delegation != blank))"
  composing: "dialog != none and not reviewing"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SelfReaderOpsSection.kt
instances:
  - {id: directed, primitive: CardShell}
  - id: standings
    primitive: StateBlock
    of: standings
    states:
      idle:             "standings = idle"
      loading:          "standings = pending"
      error:            "standings = failed"
      refused:          "standings = ok and standings.kind = refused"
      not_on_this_node: "standings = ok and standings.kind = not_mounted"
      populated:        answered
    was: {loading: progress_self_standing}
  - {id: node_key, primitive: FieldRow, of: standings, present: answered}
  - {id: unreadable_axes, primitive: FieldRow, of: standings, present: "answered and standings.partial"}
  - {id: distinct_zeroes, primitive: FieldRow, of: standings, present: "answered and standings.notes", was: text_self_distinct_zeroes}
  - {id: partition, primitive: FieldRow, of: standings, present: "answered and standings.notes", was: text_self_partition}
  - {id: axis, primitive: CardShell, of: standings, per: axis, present: answered, was: "card_self_axis_$tag"}
  - {id: standing, primitive: Chip, of: standings, per: axis, present: answered}
  - {id: meaning, primitive: FieldRow, of: standings, per: axis, present: answered, was: "text_self_meaning_$tag"}
  - {id: since, primitive: FieldRow, of: standings, per: axis, present: "answered and standings.record"}
  - {id: recorded_reason, primitive: FieldRow, of: standings, per: axis, present: "answered and standings.record"}
  - {id: under_delegation, primitive: FieldRow, of: standings, per: axis, present: "answered and standings.record"}
  - {id: event, primitive: FieldRow, of: standings, per: axis, present: "answered and standings.record"}
  - {id: counts, primitive: FieldRow, of: standings, per: axis, present: answered, was: "text_self_counts_$tag"}
  - {id: act_result, primitive: FieldRow, present: "act_result != none"}
  - {id: delegation_named, primitive: FieldRow, of: standings, present: "composing and answered and standings.authority = one"}
  - {id: delegation_pick, primitive: Choice, var: picked, present: "composing and answered and standings.authority = several", was: "opt_${tagPrefix}_owner_delegation_$i"}
  - {id: no_delegation, primitive: FieldRow, of: standings, present: "composing and answered and standings.authority = none_held", was: text_self_no_owner_delegation}
  - {id: delegation_fallback, primitive: FieldRow, of: standings, present: "composing and answered and typed", was: text_self_delegation_fallback}
  - {id: delegation_id, primitive: Field, var: typed_delegation, present: "composing and answered and typed", was: input_self_delegation_id}
  - {id: reason, primitive: Field, var: reason, present: composing, was: input_self_reason}
  - {id: compelled_by, primitive: Field, var: compelled_by, present: "composing and dialog = declare_compelled", was: input_self_compelled_by}
  - id: act
    primitive: ConfirmSheet
    while: reviewing
    shows: [dialog, reason, compelled_by, typed_delegation, picked]
    confirm:
      - issue: act
        on_ok:      [{set: {dialog: none, reviewing: false, act_result: recorded}}, {ask: standings}]
        on_refused: [{set: {dialog: none, reviewing: false, act_result: refused}}]
        on_fail:    [{set: {dialog: none, reviewing: false, act_result: failed}}, {ask: standings}]
    cancel: [{set: {dialog: none}}]
    was: {root: sheet_self_act, fact_1: self_act_fact_1, fact_2: self_act_fact_2, fact_3: self_act_fact_3, note: self_act_note, confirm: btn_self_act_confirm, cancel: btn_self_act_cancel}
```

```yaml csd:acts
acts:
  - {id: refresh, present: "dialog = none", enabled: "standings != pending", reason: mobile.state_loading, effect: [{ask: standings}], was: btn_self_refresh}
  - {id: declare, per: axis, present: "answered and dialog = none", effect: [{set: {dialog: declare}}], was: "btn_self_declare_$tag"}
  - {id: declare_compelled, present: "answered and dialog = none", effect: [{set: {dialog: declare_compelled}}]}
  - id: lift
    per: axis
    present: "answered and dialog = none"
    enabled: "standings.standing != never_declared"
    reason: network_ops.self.lift_disabled_hint
    effect: [{set: {dialog: lift}}]
    was: "btn_self_lift_$tag"
  - id: review
    present: composing
    enabled: ready
    reason: network_ops.self.dialog.reason_label
    effect: [{set: {reviewing: true}}, {open: act}]
    was: btn_self_review
  - {id: dialog_cancel, present: composing, effect: [{set: {dialog: none}}], was: btn_self_cancel}
```

**Old tags.** The tags the scan can read are under `was:` above. The rest are
passed to a helper as an argument or built in a `testTag =` named argument, which
the scan does not read, so they cannot be listed there. Nothing is renamed with
this card; the flow and CIRISAgent's five-platform gate drive the old names.

| today | derived |
|---|---|
| `card_self_directed` | `card_node_self_directed` |
| `banner_self_unreachable` | `state_node_self_standings`, value `error`, slot `__error` |
| `banner_self_refused` | the same, value `refused` |
| `banner_self_not_on_this_node` (new, from `ReadFailureBlock` with `tagPrefix = "banner_self"`; today a 404 draws `banner_self_refused`) | the same, value `not_on_this_node` (gap `not-on-this-node-drawn-as-refusal`) |
| `banner_self_unreadable_axes` | `txt_node_self_unreadable_axes` |
| `row_self_node_key` | `txt_node_self_node_key` |
| `chip_self_standing_{axis}` | `chip_node_self_standing.<axis>` |
| `row_self_since_{axis}`, `row_self_reason_{axis}`, `row_self_delegation_{axis}`, `row_self_event_{axis}` | `txt_node_self_since.<axis>`, `txt_node_self_recorded_reason.<axis>`, `txt_node_self_under_delegation.<axis>`, `txt_node_self_event.<axis>` |
| `banner_self_act_recorded` / `_refused` / `_unreachable` | `txt_node_self_act_result` (value `recorded` / `refused` / `failed`) |
| `row_self_owner_delegation` | `txt_node_self_delegation_named` |
| `btn_self_declare_legal_compulsion` | `btn_node_self_declare_compelled` |
| `section_self_standing`, `screen_node_self` | shell and wrapper tags, not instances |

### 2.2 On a 0.6 node (edition 2)

Measured against the 0.6 server source at `eb88049b` (not run on a node): the
node serves **none** of this card's routes.

* `GET /v1/admin/self` and the six `POST /v1/admin/self/{shed, resume-load,
  stop-accepting, resume-accepting, compelled, compulsion-lifted}`: not mounted.
  The server has no `admin_ops` module; `FSD/SERVER_0_6_REV1_PARKED.md` lists it
  as parked ("purge / graded admin-op ladder, not day one"). The comment in
  `src/compose.rs` that still names tier S is text, not a mount. An unmounted
  route answers the framework's 404 with no body and no reason id.
* The same is true of tier R, `POST /v1/admin/reader/{fold, honour, decline}`
  (CSD-036's), and of the moderation ladder that `GET /v1/operations` still
  lists (`/v1/admin/preview`, `annotate`, `throttle`, … CSD-065's): the
  catalogue names routes that are not mounted.
* **What the screen shows there:** `not_on_this_node`, the node's own answer,
  not "nothing in force". A 0.6 node has no way to record a shed, a stop or a
  compulsion through this app today, and the screen must not look as though the
  node had none declared. `0.6: pending (CIRISServer)` for every row of §3.
* **What 0.6 does serve about the node's own standing**, none of which is this
  screen's: `GET /v1/node/state` (host or owner; node, owner, mesh, rooms, disk
  and `lifecycle`, whose `load_pressure` is the load the node measured, not a
  declaration by its owner), `GET /v1/federation/conformance` (the peer-facing
  declaration, and `edition`), `GET /v1/federation/allegiance`, `GET /v1/mesh/node`,
  `GET /v1/mesh/status`, and `GET /v1/node/diagnostics/{memory,reads}`. None
  reads or writes a shed, a stop-accepting or a compulsion standing, so no row is
  added for any of them. **Open (CIRISServer):** whether 0.6.0 brings tier S back,
  and in what shape; the card will then carry a 0.6 contract beside this one,
  chosen by `edition`.

```yaml csd:code_gaps
- id: not-on-this-node-drawn-as-refusal
  card: 'an id-less 404 is the route not mounted (every 0.6 node): the state is not_on_this_node, and no standing is drawn'
  code: 'getSelfStanding folds every non-2xx without standings into SelfStandingOutcome.Refused, so a 404 draws banner_self_refused ("The node refused this read") with the status'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_until: 'SelfStandingOutcome\.NotMounted'
  blocked_on: 'a 0.6 node mounts no /v1/admin/*'
- id: idle-drawn-as-loading
  card: 'before the standings are asked for, the card is in its own idle state; loading is only while a read is in flight (CSD/5 L3)'
  code: 'loading starts true, so the card draws its progress bar from the first frame'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SelfReaderOpsSection.kt
  open_while: 'var loading by remember \{ mutableStateOf\(true\) \}'
- id: refresh-keeps-old-answer
  card: 'a re-read drops the old answer first and draws loading until the node answers (CSD/5 L3); Re-read is disabled with a reason while it runs'
  code: 'reloadStandings keeps the previous outcome on screen under the new read, and the progress bar is drawn only on the first read, so a disabled Re-read draws no reason'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SelfReaderOpsSection.kt
  open_while: 'if \(loading && outcome == null\)'
- id: act-unanswered-not-reread
  card: 'an act the node never answered asks for the standings again, because it is not known whether it was recorded'
  code: 'the act result is set to Unreachable ("not known whether it was recorded; re-read once the node answers") and the standings are re-read only after Recorded'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SelfReaderOpsSection.kt
  open_while: 'if \(result is SelfActOutcome\.Recorded\) reloadStandings\(\)'
- id: refresh-undrawn-reason
  card: 'a disabled Re-read draws the reason mobile.state_loading'
  code: 'btn_self_refresh is disabled while loading and nothing on screen says why'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SelfReaderOpsSection.kt
  open_until: 'mobile\.state_loading'
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| the three standings | `GET /v1/admin/self` (`src/admin_ops.rs:4288` on 0.5.217; `:4384` on 0.5.218) — **503** when any axis is unreadable, with that axis still in the body | CIRISServer | live — `getSelfStanding` from `SelfReaderOpsSection.kt` `reloadStandings()` · **0.6: pending (CIRISServer)** (not mounted; §2.2) |
| the owner's delegations | `GET /v1/admin/self` → `owner_delegations[] {delegation_id, issuer_key_id, subject_key_id, scope, owner_binding, cohort_scope, asserted_at}` and `owner_delegations_error` (`owner_serve_delegations`, `src/admin_ops.rs:3470-3526` on 0.5.218) | CIRISServer | live from 0.5.218 — `OwnerDelegationDto`, `SelfStandingResponse.ownerAuthority()`; **absent on ≤0.5.217**, rendered as the typed fallback, never as "none held" · **0.6: pending (CIRISServer)** (not mounted; §2.2) |
| shed / resume | `POST /v1/admin/self/shed` · `/resume-load` (`:4289`, `:4291`) | CIRISServer | live — `selfShedLoad` / `selfResumeLoad` · **0.6: pending (CIRISServer)** (not mounted; §2.2) |
| stop / resume accepting | `POST /v1/admin/self/stop-accepting` · `/resume-accepting` (`:4295`, `:4299`) | CIRISServer | live — `selfStopAccepting` / `selfResumeAccepting` · **0.6: pending (CIRISServer)** (not mounted; §2.2) |
| declare / lift compulsion | `POST /v1/admin/self/compelled` · `/compulsion-lifted` (`:4303`, `:4307`) | CIRISServer | live — `selfDeclareCompelled` / `selfCompulsionLifted` · **0.6: pending (CIRISServer)** (not mounted; §2.2) |
| request body, every act | `SelfCommit {delegation_id, reason, compelled_by?}` (`src/admin_ops.rs:3372-3384`): both required, `reason` refused by name when empty (`admin.refusal.reason_absent`); `compelled_by` read only by the compulsion declaration | CIRISServer | live — `SelfCommitRequest` · **0.6: pending (CIRISServer)** (not mounted; §2.2) |
| reach from a with-AI install | `/v1/admin/*` through the agent | CIRISAgent | live from agent 2.12.1; older agents 404. The card calls the node URL directly, which works on every agent version, so it does not depend on it · **0.6: pending (CIRISServer)** (not mounted; §2.2) |
| a declaration that anyone else can see | the act writes a `hard_case:admin_action:{op}` row into persist's local `hard_case_events`: unsigned, no `cohort_scope`, not an attestation, so nothing replicates it | CIRISServer / CIRISPersist | **missing**: CIRISServer#675 |

**On 0.6** none of the rows above is served (§2.2), and no 0.6 route serves this
screen: the 0.6 reads of the node's own standing (`GET /v1/node/state`,
`/v1/federation/conformance`, `/v1/federation/allegiance`, `/v1/mesh/node`) carry
no shed, stop-accepting or compulsion standing, so no row is added. The screen
shows `not_on_this_node`.

**Registry gap.** The row kind is `admin_action:{op}` (persist `hard_case.rs`),
so the full dimension is `hard_case:admin_action:self_compelled`. The registry's
`hard_case:{kind}` has one vocabulary segment and cannot name it (the same
variadic-segment problem as `accord:*`, CIRISConstitution#108), so the standings
are bound as `x_private:` members here.

## 4. Flow (how)

Sign in as the node's owner; open My things › This node › Own standing.

```yaml
expect:
  state: populated
  visible: [screen_node_self, card_self_directed, row_self_node_key]
  count: {of: "card_self_axis_*", eq: 3}
  one_of: {chip_self_standing_load_shed: ["Never declared", "In force", "Declared, then lifted", "Standing unknown — could not read"]}
```

Declare compulsion without naming the authority: tap
`btn_self_declare_legal_compulsion`, type a reason into `input_self_reason`,
leave `input_self_compelled_by` blank, tap `btn_self_review`.

```yaml
expect:
  visible: [sheet_self_act, self_act_fact_1, self_act_fact_2, self_act_fact_3, btn_self_act_confirm]
  matches: {self_act_fact_1: ".*authority not named.*"}
```

Confirm. The axis reads **In force**; lift it with
`btn_self_lift_legal_compulsion`. The axis now reads **Declared, then lifted**,
and its counts read declared 1 · lifted 1. It does not revert to "Never declared":
"a compulsion that ENDED is not a compulsion that never happened"
(`admin.self.lift.compelled`).

A reason left empty keeps `btn_self_review` disabled, and the node's
`admin.refusal.reason_absent` is rendered (`banner_self_act_refused`) if it
arrives anyway.

## 5. QA plan

Flow written (`testing/flows/drafts/csd-045-node-self-standing.yaml`, floor `unreleased`); it promotes to `testable` when the floor is a release and the flow runs on the matrix. **The floor stays `unreleased`** because the flow names the ConfirmSheet's `sheet_self_act`, `self_act_fact_1..3`, `btn_self_act_confirm` / `_cancel` and OwnerDelegationPicker's `input_self_delegation_id`, `opt_self_owner_delegation_0`, `text_self_no_owner_delegation`, which exist from client 0.5.225 but are every one built from `tagPrefix` by interpolation, and the flow tag check (`testing/test_flows.py::_client_tag_strings`: whole literals and `$`-headed prefixes only) cannot see them; a promoted flow naming them fails that check. The fix is in that check, not the flow.

**Platforms.** All five, against a claimed node with an owner session. The
with-AI legs exercise the node URL, not the agent port. The delegation-supplied
path needs a 0.5.218 node; the typed fallback needs a 0.5.217 one, and the
matrix should carry both until 0.5.218 is the floor.

**Negative paths.** A 0.6 node (`not_on_this_node`: the 404 is the route not mounted, `banner_self_refused` today; gap `not-on-this-node-drawn-as-refusal`). An unowned node (`node_unowned`), a session that isn't the
owner's (`not_owner`, `authority_not_the_owner`), a missing reason, a node older
than CIRISServer#345 (404 with no id → `not_on_this_node`; today `banner_self_refused` with the status, gap `not-on-this-node-drawn-as-refusal`),
and a node that reads no owner delegation (`text_self_no_owner_delegation`, the
act unsendable).

**The CSD/5 model (§2.1).** `check_csd5.py` reaches 8,937 states and finds no law
broken. Read from source, not observed on a node: every `where:` clause and the
0.6 404. What it does not tie: the wording, the sheet staying open while the node
answers, and three differences the card records as code gaps.

**Not tested here.** Behaviour under a real partition. Whether a peer can see the
declaration: it cannot today, and that is the upstream gap in §3, not a client test.

## 6. Delta — card vs API vs CC

- **Card vs API.** The API is complete for the owner's own view: six acts, one
  read, localized strings, a 503 that refuses to let an unreadable axis look
  like a zero, and (0.5.218) the delegation the act is taken under. The client
  calls all of it: the card is a surface of its own, the delegation id is read
  rather than typed where the node serves it, and every act confirms.
- **API vs CC.** CC 3.2 makes this the owner's alone, and the node enforces that
  (`resolve_owner_authority` plus `is_steward_bound`). CC 3.1.9.4's attributed
  audit is honoured locally. What CC's purpose for the act implies, and the route
  doc promises, is that a *peer* can read it. That fails: the row is a local,
  unsigned table entry (CIRISServer#675).
- **0.6.** The API is not there: CIRISServer 0.6 parks `admin_ops`, so no node
  of edition 2 can record these standings. Card and code disagree on how that is
  drawn (a refusal, not `not_on_this_node`), and the code gap says so.
- **Reach.** Through the agent from agent 2.12.1; node-only before that. The card uses the node address, which works on
  every agent version.
- **Registry.** `hard_case:{kind}` cannot name the two-segment `admin_action:{op}`
  kind (see §3).
