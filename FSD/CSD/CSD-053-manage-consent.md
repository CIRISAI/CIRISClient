# CSD-053 — Manage Consent (a grant, and the way back)

**CSD**: CSD-053 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.2) · **Origin**: the Locked Spec, Rules tab
**Flow**: `testing/flows/drafts/csd-053-manage-consent.yaml` (`client: unreleased`) drives the
empty state and the two pointer doors; the revoke path is written in §4 and its red half is
driven by `WithdrawConsentTest`; the set-up path needs two reachable nodes

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can see which of their own nodes has agreed to replicate what to
which other node, in both directions, and take that agreement back.** Serves
**Autonomy**, and it is the one card in this area where CC states the stake in
one line: *"Autonomy is only real if it remains revocable — **consent that
cannot be withdrawn is not consent**"* (CC 1.5).

**Revoke is live.** The control drives `POST /v1/federation/peering/revoke`
on node A (CIRISServer#657; every node serves it, §2.3). The screen does not ask
whether node A has the route: it does. The primitive
underneath is the one CC always said was there — a `withdraws` against one's
own row (CC 2.4.1.1), and *"on revoke, the granting node MUST cease replicating
the named prefixes to P"* (CC 3.3.7). The node signs the `withdraws` **as the
person** (consent is by humans, CIRISPersist#857); the app does no crypto.

What the screen renders after a revoke is what the node SAID, never what was
asked for. That is CC 1.5's flip side, and it is the reason the still-active
outcome (§2) exists at all.

**A withdrawal is always signed by the person, never the node.** On 0.5.x that
holds for `POST /v1/federation/peering/revoke` and `DELETE /v1/contacts/{key_id}`
alike. On 0.6 the DELETE withdraws no grant; since 0.7.7 it signs, as the person,
the withdrawals of the rows that introduced them to that contact (§3), before that it
only removes the node's contact records.
There is one limit, and the screen must carry it: grants the node
wrote before the person re-signed them cannot be withdrawn and stay live. On 0.5.x the
route lists them as `remaining_grants`; on 0.6 the only signal is the 409
`consent.grant_not_owner_authored {grants}`. Each must render as **still
active**. A withdraw that leaves any of them standing is not reported as
complete.

## 2. Surface (what)

```yaml csd:surface
surface: manage-consent
screen: ManageConsent
```

`nav_map` derives `destination_me -> nav_me_privacy ->
nav_epistemic_manage_consent` (CSD-149 §2.7: Me › privacy and consent). The
deleted grid placed it under all five circles (`Placement(NavSurface.ManageConsent,
Tab.RULES, ALL)`, until CIRISClient#547).

**It is in one place now, not five.** The screen's subject is a pair of the
owner's own nodes, `state.nodeA` and `state.nodeB`, fed by
`apiClient.getOwnedNodes()` (`ConsentObjectsViewModel.loadNodes`). Standing in
Family or in Everyone changed nothing about it. This card's recommendation was
**My things › Devices & keys**, beside `IdentityManagement` (§5); CSD-149 §2.7
placed it under Me › privacy and consent.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "consent:{kind}"
    bind: {kind: replication}
    use: display-only
    type: "enum[granted,in_progress,failed,idle]"
    example: "granted"
    renders: "A → B  Granted  ·  B → A  Granted, one row per direction (`row_consent_a_to_b`, `row_consent_b_to_a`; the tag's text is the direction's state). A direction leaves Granted only when the node says it withdrew that grant."
    tag: row_consent_a_to_b
  - ceg: x_private:is_ratified
    use: display-only
    type: bool
    example: true
    renders: "Ratified — both directions granted; otherwise Not ratified. Bilateral is the unit, one grant is not. A label, not a chip: it is not a control, and check_ui_drivable holds a `chip_` prefix to be one."
    tag: txt_consent_ratified
  - ceg: x_private:remaining_grants
    use: display-only
    type: "list[string]"
    example: ["att-7f3a…"]
    renders: "Still active — the grant ids the node reported it did NOT withdraw (node-authored, so not the person's to withdraw), each with why, in the ordinary tone; never struck through and never under a Withdrawn line"
    tag: consent_remaining_grants
  - ceg: x_private:withdrawn_by
    use: display-only
    type: string
    example: "att-9c21…"
    renders: "Withdrawn. The node recorded your withdrawal ({id}) — the `withdraws` row the node signed as the person; shown only when nothing remains"
    tag: text_consent_withdrawn
  - ceg: x_private:for_key_id
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "Who it is for — the machine this human's grant names. Not carried to the client today."
    tag: "proposed:text_consent_for_key"
    blocked_by: CIRISServer#657
  - ceg: x_private:attesting_key_id
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "Who granted it — since node 0.5.211 that is the OWNER's fed-ID, not the node. Not carried to the client today."
    tag: "proposed:text_consent_attester"
    blocked_by: CIRISServer#657
```

**The traces switch is not on this card.** `PUT /v1/my-data/accord-settings`
is one act with one door: the Data card (CSD-039) is where the setting is READ
BACK (`switch_consent`, `data_row_events_sent`), so it owns the write; this
card and the Add Federation ID catch-up (CSD-086) point at it
(`btn_open_data_sharing` here). Nor is the write `consent:community_trust:v1`,
a leaf CC 3.3.1 does not have (below).

**`use: display-only` on `consent:{kind}` is load-bearing, not bookkeeping.**
The family is **reserved** (CC 3.1.5, `accord-agent`/CIRISAgent), so
`check_csd_v3.py` refuses `use: emit` here — and that refusal states the true
architecture: `btn_consent_setup_peering` asks the node to author a grant
(`POST /v1/federation/peering`), `btn_consent_revoke_peering` asks it to
withdraw one, and the app holds no keys and mints nothing.

### 2.1 The revoke control's states

`btn_consent_revoke_peering` is enabled by `ConsentObjectsState.canRevoke`:
node A is known, a grant is **named** (`aToBGrantId`), and nothing is running. Each way it is not enabled says why
(`revokeNote`, pure and tested without Compose):

| state | how the screen knows | renders (tag) |
|---|---|---|
| **no named grant** | `aToBGrantId` null and no outcome to show | "Revoke names one grant, and this device doesn't list its peering grants yet, so it works on a grant set up here in this session." — `text_consent_revoke_needs_grant`. The node serves no read of its peering grants, so a grant made elsewhere cannot be named here. |
| **live** | a grant this screen saw granted | the button, enabled |
| **revoking** | `isRevoking` | the progress affordance inside the button |

And what the last revoke DID — every line here is something the **node** said:

| outcome | node's answer | renders (tag) |
|---|---|---|
| **withdrawn** | 2xx with `withdraws` set and `remaining_grants` empty, `attestation_id` matching | A → B leaves Granted; "Withdrawn. The node recorded your withdrawal ({id})" — `text_consent_withdrawn` |
| **still active** | 409 `consent.grant_not_owner_authored` with `grants: [...]`. (The client also reads a 2xx that carries `remaining_grants`; a 0.6 node never sends one, §2.3) | A → B **stays Granted, because it is**; the ids under "Still active" — `consent_remaining_grants` |
| **refused** | any other non-2xx that carries a `reason_id`. On 0.6 that includes a 404 `consent.grant_not_live`: it carries a reason id, so it is a refusal | the refusal, localized by id — `consent_revoke_refusal` |
| **not known** | no answer, or a status with no `reason_id` (a 404 with no body included) | the withdrawal may or may not have happened: `consent_revoke_refusal` says so and the pair is read again. Never "this node can't withdraw consent": every node serves the route |

The row moves on the strength of the node's **answer to the POST** — not of
the click, and not of a re-read: the node serves no read of its peering grants
(§3), so there is nothing to re-read the row from. What the screen does re-read
afterwards (`loadNodes`) is the node pair, which is readable. The outcome
lines are cleared when a new set-up starts and again when its A→B grant is
accepted — a fresh grant under "Withdrawn" would be reporting its
predecessor's fate as its own — and the whole session (grant id, rows,
outcome, node A's token) is forgotten on **every** way out of a
session, because the ViewModel is app-scoped and outlives the owner. The
reset is `resetSession()`, called from
CIRISApp's one token effect, keyed and conditioned on
`consentSessionAuthenticated(currentAccessToken, isHAAddonMode)` — so the
three logout menus, a session expiring under Interact and Billing's
sign-in-again all reset it, and a Home Assistant add-on session (where the
token stays null by design) does NOT; the next session reloads the pair
once. `WithdrawConsentTest.logoutForgetsTheSessionsGrantOutcomeAndToken`,
`…homeAssistantAddOnModeIsASessionNotALogout` and the four in-flight cases pin
it. The person's own consent record (CSD-054) is reset from the same effect.

**`for_key_id` and the attester are the two facts this screen most needs and does
not have.** Since 0.5.211 the node signs a replication grant as *the owner's
fed-ID, not the node* — *"consent is by humans", CIRISPersist#857*
(`CIRISServer src/peer.rs:955`, and `:1519`: *"`attesting_key_id` is whoever
actually signed — since 0.5.211 that is the OWNER's fed-ID, not this node
(consent is by humans), which is exactly why the client must be sent it rather
than assume CC 3.3.7's `G` is the node"*). The node already builds a
`grant_receipt` with exactly these members (`src/peer.rs:1525`). The client
never asks for it, so a screen about a human's consent shows two machine names
and no human. That is CIRISServer#616's client half, and it is the same ask
CSD-005 §3 files for `GET /v1/contacts`.

**Two notes on what this card is NOT.**

* CC calls a node-to-node replication grant "consent" and immediately fences it:
  it names *"a fabric **node's** standing grant to replicate a class of its own
  attestations to a **named peer node**, **as distinct from a subject's consent
  over a target Contribution**"* (CC 3.3.7). This screen renders it under the
  bare title "Manage Consent" and points at the *other* consent — the subject's
  — through `btn_open_user_consent` as a secondary card. A person reading the
  tab sees one word covering two things CC's own drafters kept apart.
* **`consent:community_trust:v1` does not exist.** CC 3.3.1's catalogue is
  `state / stream / deletion_sla / deletion_complete / decay / partnership_grant
  / partnership_accept / scope / replication`, and `community_trust` is not
  among them; the registry has one `consent:{kind}` row and no gloss for that
  kind. Per `client/ceg/README.md`, a family with no registry row cannot be
  named and therefore cannot be rendered (CC 3.1.7 R2). The Data card
  (CSD-039) binds the traces write to `consent:state` — a leaf that exists.

```yaml csd:states
populated: {tag: row_consent_a_to_b, renders: "both direction rows, the ratified label (txt_consent_ratified), and the revoke control in whichever of its §2.1 states applies"}
empty:     {tag: text_consent_need_two_nodes, renders: "mobile.manage_consent_need_two_nodes — fewer than two owned nodes, so there is no pair to peer. In the ordinary tone: it was drawn in the danger colour until 2026-09-28"}
loading:   {tag: consent_peering_running, renders: "the progress affordance inside btn_consent_setup_peering (state.isRunning); the revoke's is consent_revoking, inside btn_consent_revoke_peering"}
error:     {tag: consent_revoke_refusal, renders: "the node's typed refusal of the last revoke, localized by reason_id, in the error colour; the set-up path's errorContainer MessageBar is bar_consent_error, and the ratified / partial line after a set-up is bar_consent_message (localized: mobile.manage_consent_msg_ratified / _partial — they were English literals in the view model)"}
```

### 2.2 The screen as a function of its inputs (CSD/5)

The three blocks below are the screen as built today, written the way
`FSD/CSD5.md` asks, so `packaging/check_csd5.py` can walk every state they
allow and check the thirteen laws in each. The model is `formal/csd5/CSD053.tla`.
Where the card and the Kotlin differ, the blocks say what the card means and
`csd:code_gaps` (§2.4) says what the code does instead.

**The screen does not read the node's edition, and need not.** Every route it
calls answers the same members on a 0.5.x node and on a 0.6 node
(`edition` 2 on `GET /v1/federation/conformance`), apart from three things the
Kotlin already tolerates and §2.3 lists, and apart from the set-up itself: from 0.6 on
`POST /v1/federation/peering` answers 501 `federation.peering_not_in_0_6`, so nothing is set up
there and the page should not offer it (gap `set-up-the-server-no-longer-does`). So no guard here names `edition`, and
the model is one model for both.

```yaml csd:inputs
context: [window]
local:
  # The person's own bookkeeping of this session: node A has granted B a grant
  # this screen saw named (ConsentObjectsState.aToBGrantId). The node serves no
  # read of its peering grants (§3), so the id is the only handle revoke has.
  grant_named:   {type: bool}
  # What the last set-up said: answered = both directions answered and the bar
  # reports ratified or partial; refused = a direction was refused;
  # failed = no answer.
  setup_result:  {type: enum, values: [none, answered, refused, failed]}
  # What the last revoke said. refused is the 409 consent.grant_not_owner_authored
  # (still active: the client returns it as a response carrying the grants, so only
  # `still_active` is drawn); failed is every other thing that is not a 2xx: a typed
  # refusal with another reason id, or no answer, drawn as `revoke_refusal`
  # (VM revokeAToB sets revokeRefusalId or revokeRefusalDetail). The model cannot branch
  # on the content of an answer (CSD5.md section 6 item 2), so these two are one branch
  # each by the card's reading, and the card says so in section 2.4.
  revoke_result: {type: enum, values: [none, withdrawn, refused, failed]}
reads:
  # GET /v1/setup/owned-nodes (src/auth/bootstrap.rs owned_nodes), same members on 0.5 and 0.6.
  # pair: the node names an owned node other than this one (ConsentObjectsViewModel.loadNodes).
  nodes:
    via: {verb: GET, path: /v1/setup/owned-nodes}
    of: []
    carries:
      pair: {type: bool, facet: data}
writes:
  # POST /v1/federation/peering on node A, then on node B (src/federation_admin.rs peering).
  # The grant is the node's consent:replication row to a named peer node, placed at the
  # federation. The attest cell widens by scope and is confirmed (CC 4.5.13).
  setup:
    via: {verb: POST, path: /v1/federation/peering}
    sends: []
    row: {family: "consent:replication:{version}", verb: attest, scope: federation}
    confirm: true
    in_flight: true
  # POST /v1/federation/peering/revoke on node A (src/contacts_chat.rs revoke_grant),
  # signed by the person. The withdraw cell is a way out: one step, no confirm.
  revoke:
    via: {verb: POST, path: /v1/federation/peering/revoke}
    sends: []
    row: {family: "consent:replication:{version}", verb: withdraw, scope: federation}
    confirm: false
    in_flight: true
defs:
  populated:     "nodes = ok and nodes.pair"
  busy:          "setup = pending or revoke = pending"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ManageConsentScreen.kt
instances:
  - id: nodes
    primitive: StateBlock
    of: nodes
    was: {empty: text_consent_need_two_nodes}
    states:
      idle:    "nodes = idle"
      loading: "nodes = pending"
      error:   "nodes = failed"
      empty:   "nodes = ok and not nodes.pair"
      populated: populated
  - {id: a_to_b, primitive: FieldRow, of: nodes, present: populated, was: row_consent_a_to_b}
  - {id: b_to_a, primitive: FieldRow, of: nodes, present: populated, was: row_consent_b_to_a}
  - {id: ratified, primitive: FieldRow, of: nodes, present: populated, was: txt_consent_ratified}
  - {id: running, primitive: FieldRow, of: setup, present: "populated and setup = pending", was: consent_peering_running}
  - {id: setup_message, primitive: FieldRow, present: "setup_result in [answered, refused]", was: bar_consent_message}
  - {id: setup_error, primitive: FieldRow, present: "setup_result = failed", was: bar_consent_error}
  - {id: revoking, primitive: FieldRow, of: revoke, present: "populated and revoke = pending", was: consent_revoking}
  - {id: revoke_needs_grant, primitive: FieldRow, present: "populated and not grant_named and revoke_result != withdrawn"}
  # Drawn from revoke_result alone: a person must see what the node said about their
  # withdrawal even if the re-read after it fails (section 1). The code draws them inside the
  # pair branch (gap revoke-outcome-inside-the-pair).
  - {id: still_active, primitive: FieldRow, present: "revoke_result = refused", was: consent_remaining_grants}
  - {id: revoke_refusal, primitive: FieldRow, present: "revoke_result = failed", was: consent_revoke_refusal}
  - {id: withdrawn, primitive: FieldRow, present: "revoke_result = withdrawn", was: text_consent_withdrawn}
  - id: setup_sheet
    primitive: ConfirmSheet
    while: populated
    shows: []
    confirm:
      # runBilateralPeering starts from withoutRevokeOutcome(): the last revoke's lines go.
      - set: {revoke_result: none}
      - issue: setup
        on_ok:      [{set: {setup_result: answered, grant_named: true}}]
        # A set-up that was refused in one direction may still have named node A's grant
        # (ConsentObjectsViewModel.runBilateralPeering sets aToBGrantId as soon as A answers).
        # The model cannot say which direction was refused (CSD5.md §6 item 2), so it allows both.
        on_refused: [{set: {setup_result: refused, grant_named: true}}]
        # No answer: nothing is claimed either way, and the node pair is read again.
        on_fail:    [{set: {setup_result: failed}}, {ask: nodes}]
```

```yaml csd:acts
acts:
  - {id: back, present: "window = wide", effect: [{leave: true}], was: btn_manage_consent_back}
  - {id: refresh, enabled: "nodes != pending", reason: mobile.state_loading, effect: [{ask: nodes}]}
  - id: setup
    present: populated
    # canRun = nodeA and nodeB and not isRunning (VM): a running revoke does not disable it.
    enabled: "setup != pending"
    reason: mobile.state_loading
    effect: [{open: setup_sheet}]
    was: btn_consent_setup_peering
  - id: revoke
    present: populated
    enabled: "grant_named and not busy"
    reason: mobile.manage_consent_revoke_needs_grant
    effect:
      # revokeAToB starts from withoutRevokeOutcome().copy(error = null): the set-up bars go.
      - set: {setup_result: none}
      - issue: revoke
        on_ok:      [{set: {revoke_result: withdrawn, grant_named: false}}, {ask: nodes}]
        on_refused: [{set: {revoke_result: refused}}, {ask: nodes}]
        on_fail:    [{set: {revoke_result: failed}}, {ask: nodes}]
    was: btn_consent_revoke_peering
  - {id: message_dismiss, present: "setup_result != none", effect: [{set: {setup_result: none}}]}
  - {id: open_user_consent, effect: [{leave: true}], was: btn_open_user_consent}
  - {id: open_data_sharing, effect: [{leave: true}], was: btn_open_data_sharing}
```

### 2.3 On a 0.6 node (edition 2)

Read from the 0.6 candidate's source (CIRISServer `eb88049b`, `src/contacts_chat.rs`,
`src/federation_admin.rs`, `src/auth/bootstrap.rs`) and the server owner's answer.
**Read from source, not run on a node.** A 0.6 node says `"edition": 2` on
`GET /v1/federation/conformance`; a 0.5.x node has no such member. This screen
never reads it (§2.2), because nothing it calls changes in a way that changes
what it draws. What does differ:

* **The revoke answer carries no `remaining_grants`.** A 2xx is
  `{attestation_id, peer_key_ids, withdraws, cohort_scope}`. "Still active" comes only
  from the 409 `consent.grant_not_owner_authored {grants}`. The client reads both
  (`RevokeGrantResponse.remainingGrants`, `grantsStillActive`), so this is not a gap.
* **A 404 can carry a reason.** `consent.grant_not_live` ("not a live replication grant
  for this node") is a 404 with a `reason_id`, so `isRouteMissing()` (a bare 404) is
  false for it and the screen shows it as a refusal, which is right.
* **More refusals, all with reason ids** (§3). They all land in `refused`, and every id the
  screen can show already has English in the bundle's `consent` section, except where §3 says not.
* **The client sends no GET to the revoke path.** The node registers it for POST only, and
  every node serves it, so there is nothing to ask first.

**The agent's consent shape is not read here.** On the agent's 0.6 branch (the agent
owner's word, unreleased) `federation_consents` is `{capture, stance, analyze, aligned}`,
`replication` and `canonical` are gone, and the delivery-receipt read
(`GET /v1/system/runtime/delivery-receipt`) is removed. This card reads none of that.
It does not call the agent's lens-identifier response or the receipt, and
`consent:replication` here is the node-to-node peering grant, which the node serves as
before. So the replication row does not go away on the new agent shape, and no string
of this screen loses its reader because of it: `mobile.manage_consent_replication_title`,
`mobile.manage_consent_replication_desc` and `mobile.manage_consent_need_two_nodes` are
read by the peering section, which stays. **Open (Eric, CIRISServer):** whether 0.6.0
keeps node-to-node replication peering as an owner act at all. The server serves it today.

**The traces opt-in moves to the node, and its door stays CSD-039.** On 0.6 the owner
grants and revokes consent to analysis of the agent's traces on the node, with
`GET`/`POST`/`DELETE /v1/self/consent/capacity-analysis` (§3), and the agent's own
toggle only switches local capture. That is the same act this card already sends to
CSD-039 (`btn_open_data_sharing`), so the route is listed in §3 as CSD-039's and is not
modelled here. CSD-039 needs to change; this card does not edit it.

### 2.4 Where the card and the code differ

```yaml csd:code_gaps
- id: revoke-confirmed
  card: 'withdrawing the grant is a way out: one step with no confirm, the way back offered after it (CC 4.5.13; transitions.json consent:{kind} withdraw, confirm false). The node signs it as the person and it destroys no copy the person holds'
  code: 'Revoke opens the consent_revoke ConfirmSheet first (three facts, two buttons), and revokeAToB is sent only from its confirm'
  issue: 'CIRISClient#727'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ManageConsentScreen.kt
  open_while: 'tagPrefix = "consent_revoke"'
- id: setup-unconfirmed
  card: 'setting up peering puts a consent:replication grant at the federation, which widens, so it is sent only from a ConfirmSheet (the attest cell is confirm true at a scope other than the surface''s)'
  code: 'Set up peering sends both grants straight from the button'
  issue: 'CIRISClient#727'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ManageConsentScreen.kt
  open_while: 'val onSetup = \{ if \(state\.canRun\) viewModel\.runBilateralPeering\(\) \}'
- id: nodes-idle-loading-drawn-as-empty
  card: 'before the owned nodes are asked for the block is idle, and while the read is in flight it is loading; the "add two nodes" sentence is only for an answered list that holds no second node (CSD/5 L3)'
  code: 'the screen draws mobile.manage_consent_need_two_nodes whenever nodeA or nodeB is null, which is true before the first read answers and during it'
  issue: 'CIRISClient#727'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ManageConsentScreen.kt
  open_while: 'if \(state\.nodeA == null \|\| state\.nodeB == null\)'
- id: nodes-failure-drawn-as-empty
  card: 'a failed read of the owned nodes is the error state, and it is not a report that the person owns fewer than two'
  code: 'loadNodes turns a failed owned-nodes read into owned = null, builds node A anyway and builds node B from the nullable owned, so the screen says to add two nodes'
  issue: 'CIRISClient#727'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ConsentObjectsViewModel.kt
  open_while: 'val b = owned\?\.nodes'
- id: reread-keeps-the-last-answer
  card: 'a re-read of the owned nodes (after a revoke) drops the old answer and draws loading until the node answers (L3)'
  code: 'loadNodes keeps nodeA and nodeB while it re-reads, and replaces them when the answer lands'
  issue: 'CIRISClient#727'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ConsentObjectsViewModel.kt
  open_until: 'NodesRead\.Pending'
- id: no-refresh
  card: 'a failed or stale read of the owned nodes can be asked again from the screen (btn_manage_consent_refresh)'
  code: 'nothing on the screen asks again: the nodes are read when the screen first loads and when a session starts, so after a failed read the person leaves and returns'
  issue: 'CIRISClient#727'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ManageConsentScreen.kt
  open_until: 'btn_manage_consent_refresh'
- id: revoke-outcome-inside-the-pair
  card: 'what the node said about a withdrawal (withdrawn, still active, refused) is drawn from the answer alone, so it survives a failed re-read of the pair'
  code: 'RevokeStatus is drawn inside the branch that needs both nodes, so it goes with them'
  issue: 'CIRISClient#727'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ManageConsentScreen.kt
  open_while: '\n {24}RevokeStatus\(state\)'
- id: setup-disabled-reason
  card: 'a disabled Set up peering says why (a set-up is running); the bundle has no such sentence, mobile.manage_consent_in_progress is an ellipsis, so the act names mobile.state_loading for now'
  code: 'while a set-up runs the button is disabled and shows only a spinner'
  issue: 'CIRISClient#727'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ManageConsentScreen.kt
  open_while: 'enabled = state\.canRun,'
- id: revoke-disabled-reason-by-cause
  card: 'a disabled Revoke says why, by cause: no grant is named, or a set-up or revoke is running'
  code: 'a missing grant draws a note under the buttons; while running the button shows only a spinner and says nothing'
  issue: 'CIRISClient#727'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ManageConsentScreen.kt
  open_while: 'enabled = state\.canRevoke,'
- id: english-literals
  card: 'every sentence the screen draws is in the bundle: the set-up failure line and a failed revoke''s reason'
  code: 'the set-up failure is the English literal "Peering failed: ..." drawn in bar_consent_error, and a revoke the node refused with no reason id (a 4xx other than a 404) draws the node''s raw detail'
  issue: 'CIRISClient#727'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ConsentObjectsViewModel.kt
  open_while: 'error = "Peering failed: '
- id: node-b-named-by-key
  card: 'node B is named by its label when the node sends one (the owned-nodes answer carries `label`), not by its full key id'
  code: 'node B is NodeProfile(name = on.keyId), the whole key id'
  issue: 'CIRISClient#727'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ConsentObjectsViewModel.kt
  open_while: 'name = on\.keyId'
- id: answered-prefixes-not-drawn
  card: 'a grant narrower than asked is shown as narrower: the node echoes the prefixes that landed (attestation_prefixes) and the screen draws them'
  code: 'the screen sends trace:, capacity: and self:delegates_to: A to B and health: B to A, reads only grant_attestation_id, and draws every grant the same'
  issue: 'CIRISClient#727'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ConsentObjectsViewModel.kt
  open_while: 'aGrant\?\.grantRowId'
- id: set-up-that-sent-nothing
  card: 'a set-up that ended before its first grant was sent says that nothing was sent; that the node may have written the grant is said only of a direction whose POST went out (section 2.1)'
  code: 'when a key record can''t be read, before either POST, the screen draws the sentence of a POST with no answer, mobile.manage_consent_msg_no_answer: The node may have written the grant'
  issue: 'CIRISClient#727'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ConsentObjectsViewModel.kt
  open_while: 'failed before grants: [\s\S]{0,420}?message = "mobile\.manage_consent_msg_no_answer"'
- id: set-up-the-server-no-longer-does
  card: 'on a server that does not link two devices this way, Set up is not offered, and the page says what to do instead (section 2.1)'
  code: 'Set up is offered on every server. From 0.6 on POST /v1/federation/peering always answers 501 federation.peering_not_in_0_6, whose sentence the bundle has; the press does not get that far, because the other device is built without an address (baseUrl = "") and the first read of its key record fails'
  issue: 'CIRISClient#727'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ConsentObjectsViewModel.kt
  open_while: 'baseUrl = "", pinnedKeyId = on\.keyId'
```

**Old tags.** Every tag on this screen is a literal at its call, and the table in
`python3 packaging/check_csd5.py --tags CSD-053` is the rename list (sixteen old tags,
one unchanged). Tags the scan cannot see are listed here: the note the revoke
control earns (`text_consent_revoke_needs_grant` → `txt_manage_consent_revoke_needs_grant`; it is
built as the second half of a pair in `revokeNote`, which `kotlin_literals` does not read),
and the revoke sheet's tags from `tagPrefix = "consent_revoke"` (`sheet_consent_revoke`,
`btn_consent_revoke_confirm`, `btn_consent_revoke_cancel`, `consent_revoke_fact_1..3`,
`consent_revoke_note`), which have no derived tag because the withdraw is one step. The
set-up gains a sheet, `sheet_manage_consent_setup_sheet` and its slots. No flow under `testing/flows` and nothing in CIRISAgent's tools or client names the sheet tags (only this card's §4 does); the draft flow and CIRISAgent's gate drive the other old names, so nothing is renamed with this card.

**What the model says and leaves out here.** The model keeps one local,
`revoke_result`, and the node's answer picks its value; it cannot see the content of an
answer (`CSD5.md` §6 item 2), so the card's reading is fixed: `refused` is the 409
`consent.grant_not_owner_authored`, which the client returns as a response carrying the
grants and which draws only `still_active`; `failed` is every other non-2xx and no answer
at all, and draws only `revoke_refusal` (the reason id localized, or the raw text where
the node sent none, gap `english-literals`). A 404 with no reason id is `failed`, as no answer is. A set-up and a revoke each start by clearing the
other's outcome (`withoutRevokeOutcome()`), and the model does the same at the press.
`grant_named` is set after a refused set-up as well: the code names node A's grant as soon
as A answers and the model cannot say which direction was refused, so it over-approximates
(a set-up whose A to B direction failed leaves it null in the code). A set-up that got no answer is a failure and the node pair is read again; the card states
that as the behaviour. One that ended before its first grant was sent, because a key record could not be read, wrote
nothing, and says so.
The model has no `entered_at` on `setup`: this screen was placed under every circle
by the deleted grid (`Placement(NavSurface.ManageConsent, Tab.RULES, ALL)`), federation
among them, and is now placed once, under Me (CSD-149 §2.7). Under L6 a grant at the federation entered on the
federation circle does not widen, so the same press would be unconfirmed there and confirmed
everywhere else, which a boolean `confirm:` cannot say (`CSD5.md` §4). The gate reads a write
with no `entered_at` by its scope alone, so `confirm: true`; that over-confirms under
Everyone. Listed as an open question for CIRISConstitution and Eric (§5). The direction rows' words (granted, in progress, failed, idle) are text and are
not modelled. A node pair whose node B has no reachable address (§3) still draws as
`populated`.

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| the owned node pair | `GET /v1/setup/owned-nodes` (`getOwnedNodes()`, local node only) | CIRISServer | live; owned REMOTE nodes carry no reachable endpoint yet, so B's `baseUrl` is empty until mesh addressing lands. **0.6: served, same shape** `{owner, nodes: [{key_id, is_self, announced, label, roster_member, agents}]}` (`src/auth/bootstrap.rs` `owned_nodes_of`); the screen reads `key_id` and `is_self` only |
| each node's key record | `GET /v1/federation/self-key-record` | CIRISServer | live (`src/federation_admin.rs`), node-only. **0.6: served, same route** (unauthenticated by design) |
| grant a direction | `POST /v1/federation/peering` → `grant_attestation_id` | CIRISServer | live (`src/federation_admin.rs`), node-only. The response carries no `granted` member; `PeeringResponse.isGranted` reads the id (#112). **0.6: served, same request and response** (`peer_key_id`, `peer_key_record`, `attestation_prefixes`; answers `peer_key_id`, `grant_attestation_id`, `grant_content_hash`, `freshly_emitted`, `attestation_prefixes`, `reconciler_note`, `negotiated_ceg_wire_version`, `conformance`). The response also carries `peer_transit_route`, and the request accepts optional `peer_transport_destination`, `ceg_wire_version` and `wire_vocabulary_sha256`. **The node narrows the prefixes it was sent** and echoes what landed in `attestation_prefixes`: it leaves out `trace:` unless the owner has chosen to share traces (`drop_unchosen_traces`, `src/peer.rs`; that choice is CSD-039's), and the client never draws the answered prefixes (gap `answered-prefixes-not-drawn`). Refusals there carry an `error` string and **no `reason_id`**: 401 (no or an invalid session), 403 (no owner-binding, or not owner, or the node's conformance level does not claim the peering roles), 409 (incompatible peer wire), 400 (malformed, a peer key registration the admission gate rejected, or `peer_key_id` differs from the record's), 403 with a `delegation_denied` envelope `{error, denied_by, verb, goal, detail}` for a delegate without the peer verb, 403 with a `conformance_level` envelope `{error, required, declared, missing, detail}`, 500 (the grant could not be emitted), 503 (store unreadable) |
| **withdraw a grant** | `POST /v1/federation/peering/revoke {attestation_id}` → `{attestation_id, withdraws, peer_key_ids, cohort_scope, remaining_grants}` | CIRISServer | **live** since ciris-server 0.5.218 (CIRISServer#657). Signed as the person. 409 `consent.grant_not_owner_authored {grants}` is the same fact with nothing withdrawn and is read as `remaining_grants`, not as an error. **0.6: served** (`src/contacts_chat.rs` `revoke_grant`; read from source, not run). Same request. 200 answers `{attestation_id, peer_key_ids, withdraws, cohort_scope}` with **no `remaining_grants`**. Refusals, each with a `reason_id`: 401 `auth.owner_gate.missing_bearer` / `invalid_session`, 403 `auth.owner_gate.not_owner`, 503 `auth.owner_gate.store_unavailable`, 503 `auth.owner_gate.no_self_identity`, 403 `auth.owner_gate.node_unowned`, 403 `consent.delegation_denied` (a delegate without the peer verb), 400 `consent.malformed_body`, 503 `consent.store_unavailable`, 404 `consent.grant_not_live` (not a live grant of this node, a withdrawn one included), 409 `consent.grant_not_owner_authored {grants}` (the node wrote it before the person signed), 403 `consent.delegate_may_not_withdraw`, 403 `consent.author_signer_unavailable` (the node cannot wield the owner's key), 500 `consent.withdraw_failed`. The client picks nothing by edition here: one reading serves both. |
| un-contact a person | `DELETE /v1/contacts/{key_id}` | CIRISServer | live since 0.5.218 (#657; the client side is #112); the People side is CSD-005. **0.6: served, and it withdraws no grant**: it removes the node's dial-hint records for the key (a person's identity removes each of their nodes) and answers `{key_id, removed: [node ids]}`, with no `remaining_grants` (`src/contacts_chat.rs` `remove_contact`, 0.6 rev 18). Since 0.7.7 it also signs the withdrawals of the bindings and occurrences addressed to that contact, and answers `rows_withdrawn` and who signed. It is CSD-005's row, and CSD-005 owns reading it (the client's `RemoveContactResponse` expects `withdrawn` and `remaining_grants`) |
| the grant's envelope (attester, `for_key_id`, scope, dimension) | not requested by the client; `grant_receipt` exists node-side (`src/peer.rs:1525`) | CIRISServer + CIRISClient | **unconfirmed** — blocks `building` for `text_consent_attester` and `text_consent_for_key`. CIRISServer#616. |
| a read of node A's peering grants | none | CIRISServer | **missing.** Revoke names a grant by id and the node lists none, so the control works only on a grant set up here in this session. |
| the traces opt-in | — (was `GET`/`PUT /v1/my-data/accord-settings`, CIRISAgent) | CIRISAgent, via **CSD-039** | **not this card's.** The Data card reads it back, so it owns the write; `btn_open_data_sharing` opens it. One door, not three: on a node-only build a switch here would be drawn over a 404. |
| the traces opt-in, on 0.6 | `GET` / `POST` / `DELETE /v1/self/consent/capacity-analysis` (owner session, at the node URL) → `{scope: "analyze:capacity", for_key, stance, row}`; `stance` is `granted`, `revoked`, `expired` or `unspecified`, `row` is the id of the row the write put (null on a read) | CIRISServer (`src/capacity_consent.rs`), via **CSD-039** | **not this card's, and CSD-039 must now carry it.** POST writes the owner's `consent:state:granted:v1` row for the key that signs the node's traces, DELETE the `consent:state:revoked:v1` row, both signed by the owner's own key. Refusals: 401/403 `auth.owner_gate.*`, 403 `community.author_signer_unavailable` (the node holds no owner key it can wield), 403 `consent.consent_signer_not_owner`, 409 `consent.consent_row_invalid` / `consent.consent_put_refused`, 409 `consent.single_key_node` (the agent and node are one key; nothing is shared; the bundle has no English for this id yet), 503 for the other `consent.<kind>` ids. While the stance is `granted` every captured trace is also shared. The client has `grantCapacityAnalysis`, `withdrawCapacityAnalysis` and `readCapacityAnalysis` (the setup wizard calls the first, CSD-082); no control on this card calls any of them, and the one `authorFederationConsent` caller outside setup is the Data card's Enable, which skips it on edition 2. Read from source, not run. The agent's own toggle only switches local capture; `PUT /v1/my-data/accord-settings` is not this route |
| the agent's `federation_consents` and the delivery receipt | the agent's lens-identifier response; `GET /v1/system/runtime/delivery-receipt` | CIRISAgent | **not read by this card.** On the agent's 0.6 branch (unreleased) the first is `{capture, stance, analyze, aligned}` (`stance` a word or null; telling the two shapes apart is by whether `stance` is present, never a version) and the second is removed. CSD-039 reads them, not this card (agent owner's word; the agent's source was not read for this card) |

## 4. Flow (how)

The controls (`btn_consent_setup_peering`, `btn_consent_revoke_peering`,
`btn_open_user_consent`, `btn_manage_consent_back`) and
the outcome lines (§2.1) are real and drivable. The set-up path needs two
reachable nodes and is not written here.

**Revoke, on a node with the route, with a grant set up in this session.** The card's
rule (§2.2) is one step: the press sends the withdraw. **Today the app puts a sheet in front
of it** (code gap `revoke-confirmed`), so a flow drives it so until the gap closes: tap
`btn_consent_revoke_peering`.

```yaml
expect:
  visible: [sheet_consent_revoke, consent_revoke_fact_1, consent_revoke_fact_2, consent_revoke_fact_3]
  text: {consent_revoke_fact_3: "You. The node signs the withdrawal with your key, never its own."}
```

Tap `btn_consent_revoke_confirm` (with the gap closed, the first tap is the send). One of two
lines, and only the node decides which:

```yaml
# the node withdrew and signed
expect:
  state: populated
  visible: [text_consent_withdrawn]
  absent: [consent_remaining_grants]
  text: {txt_consent_ratified: "Not ratified", row_consent_a_to_b: "not set"}
```

```yaml
# the grant is node-authored: nothing withdrawn, and the row does not move
expect:
  state: populated
  visible: [consent_remaining_grants]
  absent: [text_consent_withdrawn]
  text: {txt_consent_ratified: "Ratified — both grants present", row_consent_a_to_b: "granted"}
```

**The empty state, and the two doors** — the one path every fixture can drive,
because a single owned node is the normal case (staged as
`testing/flows/drafts/csd-053-manage-consent.yaml`):

```yaml
expect:
  state: empty
  visible: [text_consent_need_two_nodes, btn_open_user_consent, btn_open_data_sharing]
  absent: [btn_consent_setup_peering, btn_consent_revoke_peering, toggle_send_traces]
```

`toggle_send_traces` is asserted absent on purpose: if it appears, a second
door on `PUT /v1/my-data/accord-settings` is open (§3).

## 5. QA plan

**Platforms.** All five. The empty state and the two pointer doors run on every
fixture (the staged flow). The peering flow needs two reachable nodes, so it runs
where a second profile can be saved — desktop by default. The revoke path's red
half — the bare 404, the 409 with `grants`, a refusal with a `reason_id` — is
driven through `ConsentWithdrawApi` by a fake in `WithdrawConsentTest`, and the
node-too-old sentence is asserted there without Compose.

**Observed and read.** Nothing on this card was observed on a 0.6 node. Every 0.6
statement (§2.3, §3) was read from CIRISServer `eb88049b`, and the agent's 0.6 consent
shape is the agent owner's word, with the agent's source unread. The `where:` clauses of
§2.2 read the client's own code (`ConsentObjectsViewModel`, `ClientConsentWithdraw`,
`CIRISApiClient.revokePeeringGrant`).

**Not tested here.**
* That a grant made on this screen is the grant the node signed. The client never
  reads the envelope back (§3).
* A grant made anywhere but this session. There is no read of the node's
  peering grants (§3), so there is nothing to name.

**The recommendation, so it is on the record.** Move to **My things › Devices &
keys** (CSD-149 §2.7 placed it under Me › privacy and consent instead). The card's subject is a pair of the owner's own machines; CC 2.3.3 makes
`cohort_scope` a property of contributions, not of the device pair that
replicates them, so there is no circle this belongs to and five is the wrong
answer to that. Keep `btn_open_user_consent` pointing at CSD-054, which IS a
per-person card — and rename this one so the two words stop competing: this is
*Replication between my nodes*, and CC 3.3.7 already writes the distinction.

**Open questions.**
* **Set-up is not independent of the traces consent.** The A to B request sends
  `FederationConsentScopes.TO_CANONICAL` (`trace:`, `capacity:`, `self:delegates_to:`), and the
  node drops `trace:` unless the owner has chosen to share traces, which on 0.6 is a node act
  CSD-039 owns (§2.3). Should set-up send `trace:` at all now? Decides: Eric.
* **`entered_at` for the set-up grant.** The screen is under every circle; if it stays under
  Everyone (federation), L6 answers no confirm there and confirm everywhere else, and a boolean
  `confirm:` cannot say that. Decides: CIRISConstitution (the registry's reading of a row at the
  surface's own scope) and Eric (whether the screen moves, as recommended above).
* **Does 0.6.0 keep node-to-node replication peering as an owner act?** The server serves it at
  `eb88049b`; the server owner's answer does not mention it. Decides: Eric, CIRISServer.
* **A read of node A's peering grants, and a reachable address for owned remote nodes** are
  still missing (§3). Decides: CIRISServer.
