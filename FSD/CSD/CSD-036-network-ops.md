# CSD-036 — Network (More › this device › Network)

**CSD**: CSD-036 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, wave 1
**Flow**: `testing/flows/drafts/csd-036-network-ops.yaml`
**Reads with**: CSD-045 (This node › Own standing — tier S), CSD-051 (the hub this card opens), CSD-032 (the Identity tile, which shows the same signer key to the Everyone circle)

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can read this node's own edge facts — the key it signs with, the mode
it is running in, and whether it has the disk to be a server — and can tell a
reading from a default. And the owner can say which other parties' judgements
this node's reader honours.**

Serves **CC 3.1.9 `config:{scope}`**: a node's operating configuration is "published
as an auditable record rather than **inferred from behaviour**". This card is the
place that rule is either honoured or quietly broken: the mode row prints the
mode only when a read answered, and the reason when one did not — never a
ViewModel default (§6).

## 2. Surface (what)

```yaml csd:surface
surface: network-ops
screen: NetworkOps
```

`nav_map` derives `destination_more -> nav_more_device ->
nav_epistemic_network_ops`. This is the operator-infra slice; the social
federation view is `layer-global-commons` (CSD-051, also More › this device),
reached from here by `btn_netops_open_hub`.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:signer_key_id
    use: display-only
    type: string
    example: "ciris-node-4a19c2"
    renders: "Signer key — ciris-node-4a19c2 (mono), or an em dash with the read-failure block beneath it when the node did not answer"
    tag: row_netops_signer_key
  - ceg: "config:{scope}"
    bind: {scope: agent_mode}
    use: display-only
    type: "enum[client,proxy,server]"
    example: "PROXY"
    renders: "Current — PROXY. The row is ABSENT until a read answers; a node without an agent shows 'This node runs without an agent, and the mode is the agent's to report' instead"
    tag: row_netops_mode
  - ceg: x_private:server_eligible
    use: display-only
    type: bool
    example: true
    renders: "SERVER-eligible — yes (only beside a read mode)"
    tag: row_netops_server_eligible
  - ceg: x_private:available_disk_bytes
    use: display-only
    type: int
    example: 214748364800
    renders: "Available — 200.0 GB"
    tag: row_netops_disk_available
  - ceg: x_private:server_minimum_disk_bytes
    use: display-only
    type: int
    example: 107374182400
    renders: "SERVER minimum — 100.0 GB"
    tag: row_netops_disk_minimum
  - ceg: x_private:data_dir
    use: display-only
    type: string
    example: "/home/emoore/ciris"
    renders: "Data directory / /home/emoore/ciris (mono, on its own line)"
    tag: row_netops_data_dir
  - ceg: x_private:reader_standing
    use: display-only
    type: "enum[decided,no_judgements_held,unreadable]"
    example: "decided"
    renders: "a chip: this node's own reader policy over another party's judgements (tier R), for a subject key the owner types"
    tag: chip_reader_standing
  - ceg: x_private:owner_delegation_id
    use: display-only
    type: string
    example: "att-owner-serve-1"
    renders: "Owner delegation id — Named by this device (mono); the id a reader decision is taken under, read from GET /v1/admin/self on 0.5.218, typed on an older node and on a 0.6 node, which does not mount the route (input_reader_delegation_id + text_reader_delegation_fallback)"
    tag: row_reader_owner_delegation
```

`config:agent_mode` is bound rather than left private because the value **is** a
constitutional object: CC 3.1.9 reserves `config:{scope}` to the node
(`owning_component: node`, reserved under CC 3.4.5) precisely so a node's mode is
a record the node signed, not a guess a reader made. The row's `use` is
`display-only`; the client never emits it. **It is the brain's report,
not the node's** (§3, §6).

**Tier S is not on this card.** This node's own standings (shed load,
stop accepting, legal compulsion) have their own surface, This node › Own
standing (CSD-045). What stays here is tier R (`ReaderPolicySection`,
`section_reader_ops`, `card_reader_policy`): `input_reader_subject` (drivable),
`btn_reader_fold`, the fold's chip and its judgement rows
(`row_reader_judgement_{id16}`, the first 16 characters of the judgement id),
and the honour / decline acts (`btn_reader_honour_{id16}`,
`btn_reader_decline_{id16}`) whose dialog carries the delegation picker above
and `input_reader_reason`.

```yaml csd:states
populated: {tag: screen_network_ops}
empty:     {tag: chip_reader_standing, renders: "not a whole-card state: the identity card always draws. The reader card's 'No judgements held here' chip is a read that returned nothing, and is drawn as such"}
loading:   {tag: progress_netops_mode, renders: "the mode card carries a progress affordance and NO mode row until the read answers"}
error:     {tag: netops_error, renders: "'Could not read' in the mode card when the agent-mode read failed; netops_identity_error under the signer key row, and banner_reader_unreachable / banner_reader_refused / banner_reader_unreadable under the reader card. Distinct from the loading affordance and from a read mode"}
not_on_this_node: {tag: netops_not_on_this_node, renders: "'This node runs without an agent, and the mode is the agent's to report' in the mode card when there is no agent to ask; netops_identity_not_on_this_node under the signer key row on a node too old to serve the route. On a 0.6 node the reader card's three routes are not mounted (§2.2): the card draws this state there, and today draws a refusal (gap `reader-not-on-this-node-drawn-as-refusal`)"}
```

### 2.1 The screen as a function of its inputs (CSD/5)

The blocks below are the screen this card requires on a 0.5 node and on a 0.6
node. Where today's code differs, a `csd:code_gaps` entry names the difference
and the model follows the card, not the code. Four questions are asked when the
screen opens: `GET /v1/federation/identity` (the node), `GET
/v1/system/agent-mode` (the agent, at `$baseUrl`), `GET
/v1/system/peers/federation-identity` (the agent, asked after the identity read
ends) and `GET /v1/admin/self` (the node; read once, only for the owner's
delegation). A fifth, `POST /v1/admin/reader/fold` (the node), is asked when
the owner presses Read. None of them changes shape
with the edition, so the screen does not read `edition`: a route this node does
not serve answers an id-less 404, and the model reads that as the read outcome
`not_mounted`. Where a 0.6 route comes back with another shape (§2.2), the
client picks by `edition` on `GET /v1/federation/conformance` (edition 2 = 0.6,
no member = 0.5.x), never by version string, and §3 gets a second row.

`packaging/check_csd5.py` walks every state the three blocks allow and checks
the thirteen laws in each. **Read from source, not observed on a node:** every
`where:` clause, the 0.6 answers of §2.2, and the 404 each `not_mounted` stands
for.

* **The screen asks on its own.** `NetworkOpsScreen` starts the identity and
  agent-mode reads in a `LaunchedEffect`, `ReaderPolicyCard` starts the
  delegation read in another, and `loadFederationIdentity` asks the aggregate
  after the identity read ends (the model's `read_aggregate`). There
  is no button for it. The model writes that as the press `read`, which stands
  for the composition; its derived tag is drawn by nothing, and it is present
  only before the first ask, so it is one press and not a refresh.
* **The signer key row is always drawn.** Its value is the key the node named,
  or the not-read glyph (`NOT_READ`, an em dash), never a default. So the row is
  not bound to the read in the model; the failure block beneath it is
  (`ReadFailureBlock`, `tagPrefix = "netops_identity"`), and it is drawn only
  when the read failed or the route is absent.
* **The mode row is bound.** `modeRead` is null until a read answers and null
  again when one fails, so the row, the SERVER-eligible row and the disk card
  are present only beside an answer (`NetworkOpsModeReadTest`). `getAgentMode`
  throws on every non-2xx. `ReadFailure.of` separates a 404 (`not_mounted`: this
  node runs without an agent, or an older node lacks the route) from everything
  else, so a 401 or a 5xx, which are answers, are drawn under `error` and the
  model keeps them in `failed`. The model has no separate `refused` state for
  these two reads; it is not claimed that the code needs one.
* **The Federation ID card is one CardShell here, and the card requires it
  only beside an answer.** Today `NetworkOpsScreen` draws `FederationIdCard`
  unconditionally, and with no aggregate it says "Identity initializing…": on a
  node-only host (`RouteNotOnThisHost` before any request), before the ask,
  while pending, on a 503 and on a failure, which also keeps the previous
  aggregate (gap `federation-id-drawn-initializing`). CSD-032's screens do it
  right (`NetworkIdentityScreen`: `ReadFailureBlock(NotOnThisNode(),
  tagPrefix = "federation_id_card")`). What is inside the card (the key rows, a
  copy button, the chips) is not followed.
* **Tier R is a read and one write.** The fold read is the owner's press
  (`btn_reader_fold`) over the subject key they typed. Honour and Decline open
  one dialog (`AlertDialog`: the judgement id, the delegation, the reason),
  whose `Record` sends the decision. The model has no ConfirmSheet in front of
  it, because the code has none, and the decision is one step: it is a record
  local to this node (`row: null`, below), and the opposite decision answers it,
  which in the fold "beats the subscription in both directions". **CSD-045 confirms
  its own six acts and this card does not confirm these two. Both are the
  cards' own decisions on a row that is not a CEG family, so no CC cell decides
  either; the difference is an open question for CIRISConstitution and Eric
  (§6).**
* **`row: null`.** Honour and decline each put one `HardCaseEvent` (op
  `reader_honour` / `reader_decline`, with the judgement id, its signer, its
  dimension and the decision) into persist's local hard-case events through
  `record_hard_case` (CIRISServer 0.5 `src/admin_ops.rs`, `reader_decision_route`
  and `tombstone`): unsigned, no `cohort_scope`, not a CEG row. The same is
  said of tier S in CSD-045.
* **Left out of the model:** the reader card's comparison is drawn only when
  the fold carries at least one of `reader_fold` / `node_fold` (the server always
  sends both); the model draws it on every read. The screen does not read
  `edition`, so the model mixes 0.6-only answers (`identity.kind = unnamed`)
  with 0.5-only ones (`fold.kind = read`, `delegations = ok`): an
  over-approximation, since no one node gives both. When the delegation is the
  reason Record is disabled, `no_delegation` / `delegation_fallback` draw it,
  and nothing says a typed id is missing when the reason is filled and the id
  blank; the act's `reason:` is the reason field's label. A pending read
  relabels the Read button "Reading…". The dialog is modal, so the model
  hides Read, the hub button and the subject field while it is open. The dialog stays open with "Recording…" while the
  node answers (the model closes it at the press); the judgement the dialog is
  about (a `per:` value the model cannot carry into the dialog); the server's own
  sentence under the standing and each judgement (`message`); the fold's
  `diverges` sentence and `advisory`; and the rows inside a judgement (id,
  signer, dimension, asserted), drawn one by one and modelled as the row.
  `screen_network_ops`, the page's own tag, is the `page` CardShell.

```yaml csd:inputs
local:
  # The subject key the owner types for the reader fold.
  subject:          {type: text}
  deciding:         {type: enum, values: [none, honour, decline]}
  reason:           {type: text, lives_while: "deciding != none"}
  typed_delegation: {type: text, lives_while: "deciding != none"}
  picked:           {type: enum, values: [first, other], lives_while: "deciding != none"}
  decision_result:  {type: enum, values: [none, recorded, refused, failed]}
reads:
  # GET {node}/v1/federation/identity (src/federation_surface.rs:112 on 0.6, :932 on 0.5.2xx; getFederationIdentity).
  #   named:       a 2xx with a string signer_key_id.
  #   unnamed:     a 2xx whose signer_key_id is null. Only a 0.6 node says it: its identity() answers Null when
  #                the key is unreadable and no mesh runtime is up. The client's decode refuses it (gap).
  #   not_mounted: an id-less 404 (a node older than 0.5.115). A 0.5.x or 0.6 node serves the route.
  # failed: every other non-2xx and every transport failure (ReadFailure.Failed).
  identity:
    via: {verb: GET, path: /v1/federation/identity}
    of: []
    carries:
      kind: {type: enum, values: [named, unnamed, not_mounted]}
  # GET {agent}/v1/system/agent-mode (CIRISAgent routes/system/agent_mode.py:78; getAgentMode at $baseUrl).
  #   read:        a 2xx. The agent's AgentModeStatus has all five members required.
  #   not_mounted: an id-less 404: $baseUrl is a node, which has no such route (a node without an agent).
  agent_mode:
    via: {verb: GET, path: /v1/system/agent-mode}
    of: []
    carries:
      kind: {type: enum, values: [read, not_mounted]}
      # the answer carried available_disk_bytes and server_minimum_disk_bytes
      disk: {type: bool}
    where:
      # CIRISAgent agent_mode.py `AgentModeStatus`: every member is required, so a read carries both numbers.
      - "agent_mode.kind = read or not agent_mode.disk"
      - "agent_mode.kind != read or agent_mode.disk"
  # GET {agent}/v1/system/peers/federation-identity (CIRISAgent peers.py:195). A 503 (persist not initialised)
  # is null; every failure is swallowed, so there is nothing to carry.
  aggregate:
    via: {verb: GET, path: /v1/system/peers/federation-identity}
    of: []
  # GET {node}/v1/admin/self, read once for `owner_delegations` (CIRISServer#676). A refused or unreachable
  # read is OwnerAuthority.NotSupplied, so the model keeps the authority an answer carries and treats every
  # other outcome as one that supplies none (`typed`).
  delegations:
    via: {verb: GET, path: /v1/admin/self}
    of: []
    carries:
      authority: {type: enum, values: [one, several, none_held, unreadable, not_supplied]}
  # POST {node}/v1/admin/reader/fold {subject_key_id} (0.5: src/admin_ops.rs:4148, reader_fold_route).
  #   read:        a 2xx.
  #   unreadable:  a 503 whose body still carries `standing` (reader_state_unreadable).
  #   refused:     any other non-2xx with a reason id (subject_absent 400, the gate's 401/403, 5xx).
  #   not_mounted: an id-less 404: every 0.6 node (§2.2).
  # failed: nothing readable arrived (ReaderFoldOutcome.Unreachable).
  fold:
    via: {verb: POST, path: /v1/admin/reader/fold}
    of: [subject]
    carries:
      kind:     {type: enum, values: [read, unreadable, refused, not_mounted]}
      # `unrecognised` is a token this client does not know.
      standing: {type: enum, values: [decided, none_held, unrecognised]}
      # the response lists at least one judgement
      any:      {type: bool}
    where:
      # Only a read has a standing and judgements; the other kinds carry neither.
      - "fold.kind = read or (not fold.any and fold.standing = none_held)"
      # run_reader_fold: standing is `no_judgements_held` exactly when nothing is held (admin_ops.rs:4040-4081).
      - "not fold.any or fold.standing in [decided, unrecognised]"
      - "fold.any or fold.standing != decided"
writes:
  # POST {node}/v1/admin/reader/{honour,decline} body ReaderCommit {judgement_id, delegation_id, reason}.
  # The row is persist's local hard-case event (op reader_honour / reader_decline): not a CEG family, so row: null.
  # One step: the decision is local to this node's reader and the opposite decision answers it (§2.1).
  decide: {sends: [deciding, reason, typed_delegation, picked], row: null, confirm: false}
defs:
  named:    "identity = ok and identity.kind = named"
  mode_read: "agent_mode = ok and agent_mode.kind = read"
  folded:   "fold = ok and fold.kind = read"
  typed:    "delegations != ok or delegations.authority in [unreadable, not_supplied]"
  delegated: "delegations = ok and delegations.authority in [one, several]"
  ready:    "reason != blank and (delegated or (typed and typed_delegation != blank))"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/NetworkOpsScreen.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SelfReaderOpsSection.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/FederationIdCard.kt
instances:
  - {id: page, primitive: CardShell, was: screen_network_ops}
  - id: identity
    primitive: StateBlock
    of: identity
    states:
      idle:             "identity = idle"
      loading:          "identity = pending"
      error:            "identity = failed"
      not_on_this_node: "identity = ok and identity.kind = not_mounted"
      unknown:          "identity = ok and identity.kind = unnamed"
      populated:        named
    was: {error: netops_identity_error, not_on_this_node: netops_identity_not_on_this_node}
  - {id: identity_card, primitive: CardShell, was: card_netops_identity}
  - {id: mode_card, primitive: CardShell, was: card_netops_mode}
  - {id: disk_card, primitive: CardShell, present: mode_read, was: card_netops_disk}
  - {id: signer_key, primitive: FieldRow, was: row_netops_signer_key}
  - {id: federation_id, primitive: CardShell, of: aggregate, present: "aggregate = ok", was: federation_id_card}
  - id: mode
    primitive: StateBlock
    of: agent_mode
    states:
      idle:             "agent_mode = idle"
      loading:          "agent_mode = pending"
      error:            "agent_mode = failed"
      not_on_this_node: "agent_mode = ok and agent_mode.kind = not_mounted"
      populated:        mode_read
    was: {loading: progress_netops_mode, error: netops_error, not_on_this_node: netops_not_on_this_node, populated: row_netops_mode}
  - {id: mode_value, primitive: FieldRow, of: agent_mode, present: mode_read, was: row_netops_mode}
  - {id: server_eligible, primitive: FieldRow, of: agent_mode, present: mode_read, was: row_netops_server_eligible}
  - {id: disk_available, primitive: Metric, of: agent_mode, shown: mode_read, sent: agent_mode.disk, was: row_netops_disk_available}
  - {id: disk_minimum, primitive: Metric, of: agent_mode, shown: mode_read, sent: agent_mode.disk, was: row_netops_disk_minimum}
  - {id: data_dir, primitive: FieldRow, of: agent_mode, present: mode_read, was: row_netops_data_dir}
  - {id: reader, primitive: CardShell, was: card_reader_policy}
  - {id: subject, primitive: Field, var: subject, present: "deciding = none", on_change: [{drop: [fold]}], was: input_reader_subject}
  - id: fold
    primitive: StateBlock
    of: fold
    states:
      idle:             "fold = idle"
      loading:          "fold = pending"
      error:            "fold = failed"
      refused:          "fold = ok and fold.kind = refused"
      not_on_this_node: "fold = ok and fold.kind = not_mounted"
      unknown:          "fold = ok and fold.kind = unreadable"
      empty:            "folded and fold.standing = none_held"
      populated:        "folded and fold.standing != none_held"
    was: {error: banner_reader_unreachable, refused: banner_reader_refused, unknown: banner_reader_unreadable}
  - {id: fold_read_reason, primitive: FieldRow, present: "subject = blank"}
  - {id: standing, primitive: Chip, of: fold, present: folded, was: chip_reader_standing}
  - {id: held, primitive: FieldRow, of: fold, present: folded, was: row_reader_held}
  - {id: subscription, primitive: FieldRow, of: fold, present: folded, was: row_reader_subscription}
  - {id: judgement, primitive: ItemRow, of: fold, per: judgement, present: "folded and fold.any", was: "row_reader_judgement_$id"}
  - {id: judgement_decision, primitive: Chip, of: fold, per: judgement, present: "folded and fold.any", was: "chip_reader_decision_$id"}
  - {id: comparison, primitive: CardShell, of: fold, present: folded, was: card_reader_fold_comparison}
  - {id: decision_result, primitive: FieldRow, present: "decision_result != none", was: [banner_reader_decision_recorded, banner_reader_decision_refused, banner_reader_decision_unreachable], was_why: "each outcome of the decision is a banner of its own"}
  - {id: delegation_named, primitive: FieldRow, of: delegations, present: "deciding != none and delegations = ok and delegations.authority = one", was: row_reader_owner_delegation}
  - {id: delegation_pick, primitive: Choice, var: picked, present: "deciding != none and delegations = ok and delegations.authority = several", was: "opt_reader_owner_delegation_$i"}
  - {id: no_delegation, primitive: FieldRow, of: delegations, present: "deciding != none and delegations = ok and delegations.authority = none_held", was: text_reader_no_owner_delegation}
  - {id: delegation_fallback, primitive: FieldRow, present: "deciding != none and typed", was: text_reader_delegation_fallback}
  - {id: delegation_id, primitive: Field, var: typed_delegation, present: "deciding != none and typed", was: input_reader_delegation_id}
  - {id: reason, primitive: Field, var: reason, present: "deciding != none", was: input_reader_reason}
```

```yaml csd:acts
acts:
  # Not a button: the screen asks when it is composed (§2.1).
  - {id: read, present: "identity = idle and agent_mode = idle and delegations = idle",
     effect: [{ask: identity}, {ask: agent_mode}, {ask: delegations}]}
  # NetworkViewModel.loadFederationIdentity asks the aggregate after the identity read ends (not a button).
  - {id: read_aggregate, present: "identity in [ok, failed] and aggregate = idle", effect: [{ask: aggregate}]}
  - {id: open_hub, present: "deciding = none", effect: [{leave: true}], was: btn_netops_open_hub}
  - id: fold_read
    present: "deciding = none"
    enabled: "subject != blank and fold != pending"
    # Drawn under the button only while the subject is blank; a pending read relabels it "Reading…".
    reason: network_ops.reader.read_needs_subject
    effect: [{ask: fold}]
    was: btn_reader_fold
  - {id: honour, per: judgement, present: "folded and fold.any and deciding = none",
     effect: [{set: {deciding: honour}}], was: "btn_reader_honour_$id"}
  - {id: decline, per: judgement, present: "folded and fold.any and deciding = none",
     effect: [{set: {deciding: decline}}], was: "btn_reader_decline_$id"}
  - id: decide_record
    present: "deciding != none"
    enabled: ready
    reason: network_ops.self.dialog.reason_label
    shows: [deciding, typed_delegation, picked]
    effect:
      - issue: decide
        on_ok:      [{set: {deciding: none, decision_result: recorded}}, {ask: fold}]
        on_refused: [{set: {deciding: none, decision_result: refused}}]
        on_fail:    [{set: {deciding: none, decision_result: failed}}, {ask: fold}]
    was: btn_reader_confirm
  - {id: decide_cancel, present: "deciding != none", effect: [{set: {deciding: none}}], was: btn_reader_cancel}
```

**Old tags.** Each is under `was:` above.
Nothing is renamed with this card; the flow and CIRISAgent's five-platform gate
drive the old names.

| today | derived |
|---|---|
| `row_netops_signer_key` | `txt_network_ops_signer_key` |
| `netops_identity_error` / `netops_identity_not_on_this_node` (from `ReadFailureBlock`) | `state_network_ops_identity`, value `error` / `not_on_this_node` |
| `row_netops_mode` | `txt_network_ops_mode_value` |
| `netops_error` / `netops_not_on_this_node` | `state_network_ops_mode`, value `error` / `not_on_this_node` |
| `row_netops_server_eligible` | `txt_network_ops_server_eligible` |
| `row_netops_disk_available`, `row_netops_disk_minimum` | `stat_network_ops_disk_available`, `stat_network_ops_disk_minimum` |
| `row_netops_data_dir` | `txt_network_ops_data_dir` |
| `card_reader_policy` | `card_network_ops_reader` |
| `banner_reader_unreachable` / `_refused` / `_unreadable` | `state_network_ops_fold`, value `error` / `refused` / `unknown` |
| `banner_reader_refused` on a 0.6 node (today; gap `reader-not-on-this-node-drawn-as-refusal`) | the same state, value `not_on_this_node` |
| `row_reader_held`, `row_reader_subscription` | `txt_network_ops_held`, `txt_network_ops_subscription` |
| `row_reader_judgement_{id16}`, `chip_reader_decision_{id16}` | `row_network_ops_judgement.<id>`, `chip_network_ops_judgement_decision.<id>` |
| `btn_reader_honour_{id16}`, `btn_reader_decline_{id16}` | `btn_network_ops_honour.<id>`, `btn_network_ops_decline.<id>` |
| `card_reader_fold_comparison` | `card_network_ops_comparison` |
| `banner_reader_decision_recorded` / `_refused` / `_unreachable` | `txt_network_ops_decision_result` (value `recorded` / `refused` / `failed`) |
| `row_reader_owner_delegation`, `opt_reader_owner_delegation_{i}`, `text_reader_no_owner_delegation`, `text_reader_delegation_fallback`, `input_reader_delegation_id` | `txt_network_ops_delegation_named`, `opt_network_ops_delegation_pick`, `txt_network_ops_no_delegation`, `txt_network_ops_delegation_fallback`, `input_network_ops_delegation_id` |
| `card_netops_identity`, `card_netops_mode`, `card_netops_disk`, `federation_id_card` | `card_network_ops_identity_card`, `card_network_ops_mode_card`, `card_network_ops_disk_card`, `card_network_ops_federation_id` |
| `section_reader_ops` | a wrapper tag, not an instance |

### 2.2 On a 0.6 node (edition 2)

Measured against the 0.6 server source at `eb88049b` and the agent's 0.6 branch
(read from source, not run on a node):

* **Served, same shape.** `GET /v1/federation/identity`
  (`src/federation_surface.rs:112`, `get_identity` :117): `{data: {signer_key_id,
  crate_version, server_version, capabilities}}`, and for the node's own host
  or its owner session also `peer_count_total`, `peer_count_canonical` and
  `peer_counts_standing`. Two things differ from 0.5 and neither changes the
  row: on 0.6 every answer adds `server_version` (a stranger still gets no
  counts, as on 0.5); and `signer_key_id` can be **null** on 0.6 (the key is unreadable and
  no mesh runtime is up), where the 0.5 node always sends a string. A null is
  an answer, and the client's decode refuses it today (gap
  `null-signer-key-drawn-as-failed-read`). The key id on a 0.6 node has the form
  `urn:…ckt:sha-256:<b64url43>`; the row prints it whole.
* **Not a node route.** `GET /v1/system/agent-mode` and `GET
  /v1/system/peers/federation-identity` are the agent's, at
  `routes/system/agent_mode.py:78` and `peers.py:194-195`, with the shapes of §3.
  **Verified against agent source on disk** (CIRISAgent `feat/server-0-6`
  `c5a63d15` and `feat/m4-next-composite` `a35abd0e`, identical for these two
  routes), both unreleased; not confirmed by the agent owner, not run. On a node
  without an agent they answer an id-less 404. **Routing (agent owner and server owner, 2026-12-04):** the node
  does not forward the agent's `/v1/system/*`; the client calls both of these on
  `baseUrl`, the agent's own port (`getAgentMode`, `CIRISApiClient.kt:1238`;
  `getFederationIdentityAggregate`, `:3463`), so the node's not forwarding does
  not affect them. A 404 on `baseUrl` of a node-only install is a node answering
  where no agent is.
* **Not mounted: all three tier R routes, and the delegation read.** `POST
  /v1/admin/reader/{fold, honour, decline}` and `GET /v1/admin/self`. The server
  has no `admin_ops` module (`FSD/SERVER_0_6_REV1_PARKED.md`: "purge / graded
  admin-op ladder, not day one"); the comment in `src/compose.rs` that still
  names tiers S and R is text, not a mount. The server owner's word is that the
  family is "not day one" and whether it returns for 0.6.0 is not stated. An
  unmounted route answers the framework's 404 with no body and no reason id.
  `GET /v1/operations` (`src/operations_catalogue.rs`) still lists the
  moderation ladder (`/v1/admin/preview` … `accept-writes`), which is not
  mounted either, and does not list `/v1/admin/reader/*` or `/v1/admin/self`;
  it is no evidence for any of them.
* **What the screen shows there.** The signer key, the agent mode, the disk
  facts and the Federation ID are as on 0.5. The reader card draws its subject
  field and Read button, and a read answers `not_on_this_node`, not a refusal
  and not "no judgements held" (§1: a node's mode and policy are never inferred).
  No judgement row, so no Honour or Decline, can appear. Today the card draws the
  404 as a refusal (gap `reader-not-on-this-node-drawn-as-refusal`).
  `0.6: pending (CIRISServer)` for each of the four rows of §3.
* **Open (CIRISServer, Eric):** does tier R return for 0.6.0, and in what shape?
  The card gets a 0.6 contract beside the 0.5 one when it does, chosen by
  `edition`.

```yaml csd:code_gaps
- id: reader-not-on-this-node-drawn-as-refusal
  card: 'an id-less 404 is the route not mounted (every 0.6 node): the reader card draws not_on_this_node (ReadFailureBlock), never a refusal and never an empty fold'
  code: 'readerFold folds every non-2xx without a standing into ReaderFoldOutcome.Refused, so a 404 draws banner_reader_refused ("This device refused this read") with the status'
  issue: 'CIRISClient#716'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_until: 'ReaderFoldOutcome\.NotMounted'
  blocked_on: 'a 0.6 node mounts no /v1/admin/*'
- id: subject-edit-keeps-fold
  card: 'an answer is about its question (L11): editing the subject drops the fold read for the old subject, and with it the standing, the judgements and their Honour and Decline'
  code: 'the subject field only stores the text; the fold read for the previous subject stays drawn under the new one'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SelfReaderOpsSection.kt
  open_while: 'onValueChange = \{ subject = it \}'
- id: fold-reread-keeps-old-answer
  card: 'a re-read drops the old answer first (CSD/5 L3): no fold is drawn while the next one is pending'
  code: 'reloadFold sets loading and keeps the previous outcome on screen until the new one arrives, so a fold taken before a decision is drawn after it'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SelfReaderOpsSection.kt
  open_while: 'loading = true\n\s*outcome = apiClient\.readerFold'
- id: decision-failed-no-reread
  card: 'when no answer came for a decision, the fold is read again (on_fail asks fold), so the screen shows whether it was recorded, not only that it is not known'
  code: 'the decision handler re-reads the fold only after a Recorded answer; after an unreachable one it draws "It is not known whether the decision was recorded" and leaves the old fold until the owner presses Read'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SelfReaderOpsSection.kt
  open_while: 'if \(result is ReaderDecisionOutcome\.Recorded\) reloadFold'
- id: mode-progress-drawn-at-idle
  card: 'before the mode is asked for, the card is in its own idle state; the progress affordance is drawn only while a read is pending (CSD/5 L3)'
  code: 'progress_netops_mode is drawn whenever there is no answer and no failure, with the value "waiting" before the ask and "loading" during it'
  issue: 'CIRISClient#716'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/NetworkOpsScreen.kt
  open_while: 'else -> LinearProgressIndicator\('
- id: mode-reread-keeps-answer
  card: 'asking for the mode again drops the old answer first: no mode, SERVER-eligibility or disk number is drawn while the read is pending (CSD/5 L3, L11)'
  code: 'NetworkViewModel is shared by the hub and Settings; loadAgentMode keeps the previous status, mode and failure until the new answer arrives, so a second visit draws the first reading under a read in flight'
  issue: 'CIRISClient#716'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/NetworkViewModel.kt
  open_until: '^\s*beginModeRead\(\)'
- id: identity-reread-keeps-answer
  card: 'asking for the identity again drops the old answer first: no signer key and no failure block stand while the read is pending (CSD/5 L3)'
  code: 'loadFederationIdentity keeps the previous address and failure until the new answer arrives'
  issue: 'CIRISClient#716'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/NetworkViewModel.kt
  open_until: '^\s*beginIdentityRead\(\)'
- id: unrecognised-mode-drawn-as-proxy
  card: 'an answer whose mode is absent or not one of client, proxy, server is not a reading of the mode: the mode row is absent and the read is a failure (CC 3.1.9: never inferred)'
  code: 'parseAgentModeStatus maps a missing or unknown mode to PROXY (AgentMode.fromWire), so the row prints PROXY as though the agent had said it'
  issue: 'CIRISClient#716'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'mode = AgentMode\.fromWire\(modeStr\)'
- id: absent-disk-numbers-drawn-as-zero
  card: 'a disk number is drawn only when the answer carried it (CSD/5 L4)'
  code: 'parseAgentModeStatus reads a missing available_disk_bytes as 0 and draws "0 B"'
  issue: 'CIRISClient#716'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'data\["available_disk_bytes"\]\?\.jsonPrimitive\?\.longOrNull \?: 0L'
- id: null-signer-key-drawn-as-failed-read
  card: 'a 0.6 node that answers with signer_key_id null has answered that it cannot name its own key'
  code: 'FederationIdentity.signerKeyId is a non-null String and so are the two peer counts, so a null key, and a stranger''s answer that omits the counts, fail to decode and draw netops_identity_error ("Couldn''t read this")'
  issue: 'CIRISClient#716'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/federation/FederationIdentity.kt
  open_while: 'val signerKeyId: String,'
- id: identity-unknown-not-drawn
  card: 'a null signer key draws the identity state unknown: the row keeps the not-read glyph and a block says the node answered but could not name its key (tag netops_identity_unknown)'
  code: 'no block of that name exists; once the decode accepts null the row would draw only the glyph, with nothing saying why'
  issue: 'CIRISClient#716'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/NetworkOpsScreen.kt
  open_until: 'netops_identity_unknown'
- id: federation-id-drawn-initializing
  card: 'the Federation ID card is drawn only beside an answer; on a host with no agent the page draws not_on_this_node (as CSD-032), never "initializing"'
  code: 'NetworkOpsScreen draws FederationIdCard unconditionally, so a node-only host, a pending read and a failed read all draw "Identity initializing…", and a failed re-read keeps the old aggregate'
  issue: 'CIRISClient#716'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/NetworkOpsScreen.kt
  open_while: '^\s*FederationIdCard\(federationId = federationId\)$'
- id: identity-not-on-this-node-says-no-agent
  card: 'the identity route''s not_on_this_node says the node is too old to name its own key (needs ciris-server 0.5.115 or newer), never that it runs without an agent'
  code: 'ReadFailureBlock for netops_identity passes no notOnThisNode text, so mobile.state_not_on_this_node is drawn: "It belongs to an agent, and this node runs without one."'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/NetworkOpsScreen.kt
  open_while: 'tagPrefix = "netops_identity", refusedTag = null, inline = true\)'
- id: labels-hard-coded-english
  card: 'every label on the card is a bundle key, as in the 29 locales'
  code: 'NetworkOpsScreen draws "Federation identity", "Signer key", "Agent mode", "Current", "SERVER-eligible", "yes", "no", "Disk budget", "Available", "SERVER minimum", "Data directory" and "CIRISEdge · this node" as English literals'
  issue: 'CIRISClient#716'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/NetworkOpsScreen.kt
  open_while: '"(Federation identity|Signer key|Agent mode|Current|SERVER-eligible|Disk budget|Available|SERVER minimum|Data directory|CIRISEdge · this node)"'
- id: record-runs-while-greyed
  card: 'Record sends one row: while it is on its way the button does nothing'
  code: 'only the button gets `enabled`, so its test modifier''s own press stays on: the keyboard, a mouse on the control''s rim and the test server''s /click run it while it is greyed (a touch does not). btn_reader_confirm then records the same judgement a second time'
  issue: 'CIRISClient#629'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SelfReaderOpsSection.kt
  open_while: 'testableClickable\("btn_reader_confirm"\) \{'
```

## 3. Contracts (who)

0.5 rows are CIRISServer 0.5.217/0.5.218 source; 0.6 is read from the server
source at `eb88049b` and the agent's 0.6 branch, not run on a node. The client
picks a shape by `edition` on `GET /v1/federation/conformance` (edition 2 = 0.6,
no member = 0.5.x), never by version string; where a row says "same shape" there
is nothing to pick.

| value | endpoint | owner | state |
|---|---|---|---|
| signer key | `GET /v1/federation/identity` → `{data: {signer_key_id, crate_version, capabilities, [operator only: peer_count_total, peer_count_canonical, peer_counts_standing]}}`; no refusal ids (a stranger gets the same 200 without the counts) | CIRISServer | live on 0.5 (`src/federation_surface.rs`) and on 0.6 (`:112`, `get_identity` :117) — `getFederationIdentity` (node URL) from `NetworkViewModel.loadFederationIdentity`, which records `identityFailure`. **0.6 differs in one member:** `signer_key_id` may be null (key unreadable, no mesh runtime), and the body adds `server_version`. A null is drawn as a failed read today (gap `null-signer-key-drawn-as-failed-read`) |
| agent mode, SERVER-eligibility, disk budget, data dir | `GET /v1/system/agent-mode` → `{data: {mode: client\|proxy\|server, available_disk_bytes, server_minimum_disk_bytes, server_eligible, data_dir}}` | **CIRISAgent**, not the node | **wrong-host for a node** — no such route in CIRISServer `src/*.rs` on 0.5 or 0.6; live on CIRISAgent `routes/system/agent_mode.py:78`, and in its unreleased 0.6 source with the same shape (§2.2, including the open question on reaching it). `getAgentMode` (`$baseUrl`) from `NetworkViewModel.loadAgentMode`, which records `modeRead` / `modeFailure`; on a bare node it is an id-less 404 and the card says the mode is the agent's to report |
| the persist identity aggregate (the Federation ID card) | `GET /v1/system/peers/federation-identity` (503 while persist's identity is not initialised) | CIRISAgent `routes/system/peers.py:195` | live on the agent only, on 0.5 and in agent source for 0.6 (unreleased; §2.2) — `getFederationIdentityAggregate` raises `RouteNotOnThisHost` in `ClientMode.NODE`. The card requires the Federation ID card absent, or `not_on_this_node`, rather than "initializing"; today it draws "Identity initializing…" (gap `federation-id-drawn-initializing`) |
| this node's reader fold (tier R) | `POST /v1/admin/reader/fold` `{subject_key_id}` → `{standing, message, subscription, counts, judgements[], reader_fold, node_fold, diverges, advisory}`; 503 with `standing: unreadable` and `refusal: reader_state_unreadable`; 400 `subject_absent`, `bad_request`; the gate's 401/403 | CIRISServer `src/admin_ops.rs:4312` | live on 0.5 — `readerFold` from `SelfReaderOpsSection.kt` `reloadFold()` · **0.6: pending (CIRISServer)** (not mounted; §2.2). Writes nothing |
| honour / decline another party's judgement | `POST /v1/admin/reader/honour` · `POST /v1/admin/reader/decline` | `src/admin_ops.rs:4316` · `:4320` | live on 0.5 — `readerHonour` / `readerDecline`. Body `ReaderCommit {judgement_id, delegation_id, reason}`, resolved by `resolve_owner_authority`: the owner's own `infra:serve` delegation. Answers 200 `{op, outcome: honoured\|declined, refused, event_id, standing}` for both; refuses `attribution_absent` (400, `admin.refusal.reason_absent`), `judgement_unresolved` (404), `not_a_judgement` (400), `judgement_subjectless` (400), `store_unavailable` (503), and the delegation gate's. Writes one local `HardCaseEvent` (§2.1) · **0.6: pending (CIRISServer)** (not mounted; §2.2) |
| the delegation a reader act is taken under | `GET /v1/admin/self` → `owner_delegations` (CIRISServer#676, `src/admin_ops.rs:3348-3360`) | CIRISServer | live from 0.5.218 — read once by `ReaderPolicyCard`; typed fallback on an older node (CSD-045 §2 has the four-way rule) · **0.6: pending (CIRISServer)** (not mounted; §2.2): the read answers an id-less 404 and the dialog's field is typed |
| this node's own standings (tier S) | `GET /v1/admin/self` and the six `/v1/admin/self/*` acts | CIRISServer | live on 0.5 — **CSD-045's card** (`Screen.NodeSelfStanding`), not this one |
| a `config:agent_mode` record signed by the node | — | CIRISServer | **missing** — CIRISServer#668, see §6 |

Admin lines are CIRISServer 0.5.217; on 0.5.218 the same routes sit at
`:4384-4416`, unchanged in set. Every refusal id a tier R route can answer on
0.5 has English in `en.json` (`admin.refusal.*`, and `admin.reader.standing.*`
for the unreadable body): `session_absent` 401, `session_invalid` 401,
`not_owner` 403, `node_unowned` 403, `store_unavailable` 503, `bad_request`
400, `subject_absent` 400, `reason_absent` 400 (the code is
`attribution_absent`), `judgement_unresolved` 404, `not_a_judgement` 400,
`judgement_subjectless` 400, and the delegation gate's `authority_not_a_delegation`,
`authority_unresolved`, `authority_not_to_actor`, `authority_not_the_owner`,
`authority_scope_absent`, `authority_scope_unreachable`. On 0.6 none is
answered: the routes are not mounted.

## 4. Flow (how)

Sign in on a node with a brain; open More › this device › Network.

```yaml
expect:
  state: populated
  visible: [screen_network_ops, row_netops_signer_key, row_netops_mode, section_reader_ops]
  one_of: {row_netops_mode: [CLIENT, PROXY, SERVER]}
```

On a node-only build (no AI assistant behind the node):

```yaml
expect:
  state: error
  visible: [netops_not_on_this_node]
  absent: [row_netops_mode]
```

On a 0.6 node the three tier R routes and `GET /v1/admin/self` are not mounted
(§2.2), so pressing Read on a subject must draw the reader card's
`not_on_this_node` and no standing chip, judgement row, Honour or Decline. No
flow asserts that yet: today the card draws a refusal (gap
`reader-not-on-this-node-drawn-as-refusal`), and a flow written against the
card would fail there until the gap closes.

## 5. QA plan

Flow written (`testing/flows/drafts/csd-036-network-ops.yaml`, floor `unreleased`); it promotes to `testable` when the floor is a release and the flow runs on the matrix. **The floor stays `unreleased`** because the flow names `netops_not_on_this_node`, which exists from client 0.5.225 but is built by interpolation (`ReadFailureBlock` builds `${tagPrefix}_not_on_this_node`), and the flow tag check (`testing/test_flows.py::_client_tag_strings`: whole literals and `$`-headed prefixes only) cannot see it; a promoted flow naming it fails that check. The fix is in that check, not the flow.

**Platforms.** All five. The node-only variant needs the run-without-AI build,
which is exactly where a defaulted mode would show.

**The CSD/5 model (§2.1).** `check_csd5.py` walks the screen's states and finds
no law broken. **Read from source, not observed on a node:** every `where:`
clause, the 0.6 answers and the 404 of §2.2, and what honour and decline write.
Observed: nothing on a node for this edition. `NetworkOpsModeReadTest` pins the
mode row's reading-or-reason rule in the view model.

**Not tested here.** The reader acts' outcomes (they need a judgement another
party issued about a subject this node holds); `btn_netops_open_hub`'s
destination (`layer-global-commons`, CSD-051).

## 6. Delta — card vs API vs CC

* **Wrong host; it fails closed.** The card is labelled "CIRISEdge · this node"
  and three of its four cards come from the **brain**. With the brain absent, a
  mode row printing the client's Kotlin default (`PROXY`) would present it as a
  fact about the node. `NetworkViewModel` keeps the selector's `mode` (the hub
  and Settings need a value to highlight) apart from `modeRead` (null until
  read, null again when a read fails) and records `modeFailure`; the card
  renders `modeRead` or the reason (`NetworkOpsModeReadTest`).
* **CC → card.** CC 3.1.9 wants the mode to be an auditable `config:{scope}`
  record. The node has no route that serves one. **Ask (CIRISServer):** serve
  the node's own `config:agent_mode` record (attester + `asserted_at`) so this
  row stops depending on the brain at all — the mode of the *node* is not the
  brain's to report. **CIRISServer#668** is that ask.
* **Tier S is CSD-045's.** A warrant-canary declaration is not a row under the
  disk budget (CSD-045).
* **Placement.** Correct. These are the node's own facts; More › this device (CSD-149 §2.7) is
  where the substrate is placed.
* **Tier R is not on a 0.6 node (§2.2).** `POST /v1/admin/reader/{fold, honour,
  decline}` and the delegation read `GET /v1/admin/self` are not mounted. **Ask
  (CIRISServer, Eric):** does tier R return for 0.6.0, and in what shape? Until
  then the card says `0.6: pending (CIRISServer)` and draws `not_on_this_node`.
* **Honour and decline are one step; CSD-045's acts are confirmed. Open
  (CIRISConstitution, then Eric).** Neither writes a CEG family: each is a local,
  unsigned `HardCaseEvent` (§2.1). `transitions.json` has no cell for it:
  `hard_case:{kind}` attest names only the role `infra:attest`, not an owner's
  decision under an `infra:serve` delegation. Two general rules bear on it:
  `_meta.widens_when` (a row at `self` or at its surface's scope does not
  widen) and L6 ("every other write takes one step"), which read literally give
  `confirm: false` to every `row: null` write; the gate does not hold a `row:
  null` write to a cell, so both cards pass. Question for CIRISConstitution:
  (a) is `hard_case:admin_action:{op}` a CEG family CC should name, with which
  roles? (b) if it stays outside the table, does L6's "every other write takes
  one step" apply, so that neither card puts a sheet in front of it? (c) tier
  S's declaration is read by peers (a canary) and tier R's decision only by
  this node's own reader: is that the scope difference that makes S confirmed
  and R one step? This card takes one step on (c)'s reading and on the
  reversal by the opposite decision; the CSD-045 owner is told of the question.
* **A signer key of null (0.6).** The node answered that it cannot name its own
  key; the card calls that `unknown`, and the client draws a failed read (gap
  `null-signer-key-drawn-as-failed-read`). Open (CIRISServer): is null a state
  0.6.0 keeps, or a degraded answer to be retired?
* **Two reads fold a refusal into `failed`.** `getAgentMode` and
  `getFederationIdentity` throw on every non-2xx, so a 401 or a 5xx draws
  `netops_error`, the same as a transport failure. The model keeps them in
  `failed` and says so (§2.1). Open (Eric): whether the Network card should say
  "refused" for these as the reader card does.
