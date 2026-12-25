# CSD-053 — Manage Consent (a grant, and the way back)

**CSD**: CSD-053 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.2) · **Origin**: the Locked Spec, Rules tab
**Flow**: `testing/flows/drafts/csd-053-manage-consent.yaml` (`client: unreleased`) drives the
empty state and the two pointer doors; the revoke and the set-up are written in §4 and driven by
`WithdrawConsentTest`, `ManageConsentPairTest` and `ManageConsentScreenDrawnTest`; a real set-up needs
two devices of the 0.5 line that reach each other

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

**The first card on the page is not this card's**: who is blocked on this device, with the way to unblock them, is CSD-152
section 2.2. It stands here because CSD-149 §2.7 puts privacy here, and is not drawn where the device has no such list.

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
    renders: "A → B  Granted  ·  B → A  Granted, one row per direction (`row_consent_a_to_b`, `row_consent_b_to_a`; the tag's text is the direction's state). A grant narrower than asked says so on a second line, with the kinds that landed in words (mobile.manage_consent_narrower). A direction leaves Granted only when the node says it withdrew that grant."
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

### 2.1 The two controls' states

**Set up** puts a grant at the federation in both directions, so a press opens a question
(`sheet_manage_consent_setup_sheet`) that says who, what each device shares and who signs, and only
its confirm sends (CC 4.5.13). It stands on the page only while the device says that it links two
devices this way, which is edition 1 (`GET /v1/federation/conformance` without an `edition`). In every
other case a line stands in its place (`state_manage_consent_door`), and nothing can be sent:

| the device's edition | renders (tag) |
|---|---|
| not answered yet | the loading line — `state_manage_consent_door__loading` |
| 2 | the bundle's sentence for the refusal the route would give, `federation.peering_not_in_0_6`: "Linking two devices this way isn't available on this device. Add the person by their contact code instead." — `state_manage_consent_door__not_on_this_node` |
| unread, or one this app doesn't know | `mobile.delegations_edition_unread` — `state_manage_consent_door__error`. Refresh asks again |

What a set-up came to is one line, under the page's own words:

| outcome | when | renders (tag) |
|---|---|---|
| **answered** | both devices answered, each with a grant or a refusal | both grants present, or which direction has one — `bar_consent_message`. A refusal takes no earlier grant away, nor its name |
| **nothing sent** | the key of one of the two devices could not be read, so neither grant was asked for | "The key of one of the two devices couldn't be read, so nothing was sent and nothing changed." — `bar_consent_error`; the rows say what they said before |
| **not known** | a direction's `POST` got no answer | the device may have written the grant, and the line says that — `bar_consent_error`; its row stays as it was |

On a server of the 0.5 line the owned-nodes answer carries no address for the other device (§3), so
today every set-up ends as **nothing sent**.

**Revoke** is a way out: one press sends it and nothing is asked first (CC 4.5.13; `transitions.json`,
`consent:{kind}` withdraw, confirm false). The way back is Set up, on the same card.
`btn_consent_revoke_peering` is enabled by `ConsentObjectsState.canRevoke`:
node A is known, a grant is **named** (`aToBGrantId`), and nothing is running. Each way it is not enabled says why
(`revokeNote`, pure and tested without Compose):

| state | how the screen knows | renders (tag) |
|---|---|---|
| **no named grant** | `aToBGrantId` null and no outcome to show | "Revoke names one grant, and this device doesn't list its peering grants yet, so it works on a grant set up here in this session." — `text_consent_revoke_needs_grant`. The node serves no read of its peering grants, so a grant made elsewhere cannot be named here. |
| **live** | a grant this screen saw granted | the button, enabled |
| **revoking** | `isRevoking` | the progress affordance inside the button |
| **a change is out** | `isRunning` or `isRevoking`, with a grant named | "A change is still being made." — `btn_manage_consent_revoke__reason`, after a moment. Set up is off for the same time and says the same (`btn_manage_consent_setup__reason`): one change at a time, because the answer to a revoke takes the grant's name away |

And what the last revoke DID — every line here is something the **node** said:

| outcome | node's answer | renders (tag) |
|---|---|---|
| **withdrawn** | 2xx with `withdraws` set and `remaining_grants` empty, `attestation_id` matching | A → B leaves Granted; "Withdrawn. The node recorded your withdrawal ({id})" — `text_consent_withdrawn` |
| **still active** | 409 `consent.grant_not_owner_authored` with `grants: [...]`. (The client also reads a 2xx that carries `remaining_grants`; a 0.6 node never sends one, §2.3) | A → B **stays Granted, because it is**; the ids under "Still active" — `consent_remaining_grants` |
| **refused** | any other non-2xx that carries a `reason_id`, and a 4xx without one other than a 404. On 0.6 that includes a 404 `consent.grant_not_live`: it carries a reason id, so it is a refusal | the refusal in the bundle's words by its id; where the bundle has no words for it, "This device refused, so nothing was withdrawn. The permission is still active." Never the node's own words — `consent_revoke_refusal` |
| **not known** | no answer, a 5xx or a 404 with no `reason_id`, or a 5xx whose id the bundle doesn't know | the withdrawal may or may not have happened: `consent_revoke_refusal` says so and the pair is read again. Never "this node can't withdraw consent": every node serves the route |

The row moves on the strength of the node's **answer to the POST** — not of
the click, and not of a re-read: the node serves no read of its peering grants
(§3), so there is nothing to re-read the row from. What the screen does re-read
afterwards (`loadNodes`) is the node pair, which is readable. The outcome is
drawn from that answer alone, so it stands when the pair's read then fails. The outcome
lines are cleared when a new set-up starts and again when its A→B grant is
accepted — a fresh grant under "Withdrawn" would be reporting its
predecessor's fate as its own.

**Every opening is a visit of its own.** The page starts with nothing read and asks for the pair and
the edition anew, an answer to the visit before is dropped, and the lines about the last change go: a
change still out says what it came to in the visit that is open when it answers. The named grant and
the two rows stay, because the device serves no read they could be learned from again.

The whole session (grant id, rows,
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
populated: {tag: row_consent_a_to_b, renders: "both direction rows, the ratified label (txt_consent_ratified), Set up or the line in its place, and the revoke control in whichever of its §2.1 states applies"}
empty:     {tag: text_consent_need_two_nodes, renders: "mobile.manage_consent_need_two_nodes — the device answered and named fewer than two owned nodes, so there is no pair to peer. In the ordinary tone: it was drawn in the danger colour until 2026-09-28"}
loading:   {tag: "state_manage_consent_nodes__loading", renders: "the pair is being read, at every opening and after every change; nothing of the last answer is drawn. A change that is out is a progress affordance inside its own button (consent_peering_running, consent_revoking)"}
error:     {tag: "state_manage_consent_nodes__error", renders: "the pair couldn't be read: the device's reason where the bundle has words for it, else mobile.state_read_failed; never 'add two devices'. A refused revoke is consent_revoke_refusal and a set-up without an answer bar_consent_error (§2.1)"}
```

### 2.2 The screen as a function of its inputs (CSD/5)

The three blocks below are the screen as built today, written the way
`FSD/CSD5.md` asks, so `packaging/check_csd5.py` can walk every state they
allow and check the thirteen laws in each. The model is `formal/csd5/CSD053.tla`.

**The screen reads the node's edition for one thing: whether Set up is offered.** From 0.6 on
(`edition` 2 on `GET /v1/federation/conformance`) `POST /v1/federation/peering` answers 501
`federation.peering_not_in_0_6`, so nothing is set up there and the page doesn't offer it. The edition
is asked of node A, the device the app runs beside, with the pair, and not taken from the shell, whose
answer is about the device the app is switched to. Every other route the page calls answers the same
members on both editions, apart from what §2.3 lists, so no other guard names it.

```yaml csd:inputs
context: [window]
local:
  # The person's own bookkeeping of this session: node A has granted B a grant
  # this screen saw named (ConsentObjectsState.aToBGrantId). The node serves no
  # read of its peering grants (§3), so the id is the only handle revoke has.
  grant_named:   {type: bool}
  # What the last set-up said: answered = both directions answered and the bar
  # reports ratified or partial; refused = a direction was refused;
  # failed = no answer, or nothing was sent (section 2.1: two sentences in one bar).
  setup_result:  {type: enum, values: [none, answered, refused, failed]}
  # What the last revoke said. refused is the 409 consent.grant_not_owner_authored
  # (still active: the client returns it as a response carrying the grants, so only
  # `still_active` is drawn); failed is every other thing that is not a 2xx: a typed
  # refusal with another reason id, or no answer, drawn as `revoke_refusal`
  # (VM revokeAToB sets revokeRefused or revokeNotKnown). The model cannot branch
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
  # GET /v1/federation/conformance on node A (src/conformance.rs), asked with the pair:
  #   one: the answer has no `edition` member (0.5.x); two: `"edition": 2` (from 0.6 on).
  # An answer the app can't read an edition from is `failed` here (NodeEdition.UNKNOWN), as no answer is.
  edition:
    via: {verb: GET, path: /v1/federation/conformance}
    of: []
    carries:
      kind: {type: enum, values: [one, two]}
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
  edition_one:   "edition = ok and edition.kind = one"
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
  # In the place of Set up while the device isn't known to link two devices this way (section 2.1).
  - id: door
    primitive: StateBlock
    of: edition
    present: "populated and not edition_one"
    states:
      loading:          "edition = pending"
      error:            "edition = failed"
      not_on_this_node: "edition = ok and edition.kind = two"
  - {id: running, primitive: FieldRow, of: setup, present: "populated and edition_one and setup = pending", was: consent_peering_running}
  - {id: setup_message, primitive: FieldRow, present: "setup_result in [answered, refused]", was: bar_consent_message}
  - {id: setup_error, primitive: FieldRow, present: "setup_result = failed", was: bar_consent_error}
  - {id: revoking, primitive: FieldRow, of: revoke, present: "populated and revoke = pending", was: consent_revoking}
  - {id: revoke_needs_grant, primitive: FieldRow, present: "populated and not grant_named and revoke_result != withdrawn"}
  # Drawn from revoke_result alone: a person must see what the node said about their
  # withdrawal even if the re-read after it fails (section 1).
  - {id: still_active, primitive: FieldRow, present: "revoke_result = refused", was: consent_remaining_grants}
  - {id: revoke_refusal, primitive: FieldRow, present: "revoke_result = failed", was: consent_revoke_refusal}
  - {id: withdrawn, primitive: FieldRow, present: "revoke_result = withdrawn", was: text_consent_withdrawn}
  - id: setup_sheet
    primitive: ConfirmSheet
    while: "populated and edition_one"
    shows: []
    was: {fact_1: manage_consent_setup_sheet_fact_1, fact_2: manage_consent_setup_sheet_fact_2, fact_3: manage_consent_setup_sheet_fact_3, note: manage_consent_setup_sheet_note, confirm: btn_manage_consent_setup_sheet_confirm, cancel: btn_manage_consent_setup_sheet_cancel}
    confirm:
      # runBilateralPeering starts from withoutRevokeOutcome(): the last revoke's lines go.
      - set: {revoke_result: none}
      - issue: setup
        on_ok:      [{set: {setup_result: answered, grant_named: true}}]
        # A set-up that was refused in one direction may still have named node A's grant
        # (ConsentObjectsViewModel.runBilateralPeering sets aToBGrantId as soon as A answers).
        # The model cannot say which direction was refused (CSD5.md §6 item 2), so it allows both.
        on_refused: [{set: {setup_result: refused, grant_named: true}}]
        # No answer, or nothing sent: nothing is claimed either way, and the page is read again.
        on_fail:    [{set: {setup_result: failed}}, {ask: nodes}, {ask: edition}]
```

```yaml csd:acts
acts:
  - {id: back, present: "window = wide", effect: [{leave: true}], was: btn_manage_consent_back}
  - {id: refresh, enabled: "nodes != pending", reason: mobile.state_loading, slots: [reason], effect: [{ask: nodes}, {ask: edition}]}
  - id: setup
    present: "populated and edition_one"
    enabled: "not busy"
    reason: mobile.manage_consent_busy
    slots: [reason]
    effect: [{open: setup_sheet}]
    was: {root: btn_consent_setup_peering}
  - id: revoke
    present: populated
    # Off for one of two causes. A change that is out is this act's reason; "no grant is named" is the row
    # revoke_needs_grant.
    enabled: "grant_named and not busy"
    reason: mobile.manage_consent_busy
    slots: [reason]
    effect:
      # revokeAToB starts from withoutRevokeOutcome(): the set-up's lines and the last revoke's go.
      - set: {setup_result: none, revoke_result: none}
      - issue: revoke
        on_ok:      [{set: {revoke_result: withdrawn, grant_named: false}}, {ask: nodes}, {ask: edition}]
        on_refused: [{set: {revoke_result: refused}}, {ask: nodes}, {ask: edition}]
        on_fail:    [{set: {revoke_result: failed}}, {ask: nodes}, {ask: edition}]
    was: {root: btn_consent_revoke_peering}
  - {id: message_dismiss, present: "setup_result != none", effect: [{set: {setup_result: none}}]}
  - {id: open_user_consent, effect: [{leave: true}], was: btn_open_user_consent}
  - {id: open_data_sharing, effect: [{leave: true}], was: btn_open_data_sharing}
```

### 2.3 On a 0.6 node (edition 2)

Read from the 0.6 candidate's source (CIRISServer `eb88049b`, `src/contacts_chat.rs`,
`src/federation_admin.rs`, `src/auth/bootstrap.rs`) and the server owner's answer.
**Read from source, not run on a node.** A 0.6 node says `"edition": 2` on
`GET /v1/federation/conformance`; a 0.5.x node has no such member. The screen
reads it for the set-up alone (§2.2). What differs:

* **The set-up is gone.** `POST /v1/federation/peering` answers 501
  `federation.peering_not_in_0_6` to everything (v0.7.8 `src/federation_admin.rs`): "0.6: peering took a
  0.5 SignedKeyRecord that no 0.6 route serves; two people's nodes are linked by a contact code". So the page
  draws that sentence in the place of Set up (§2.1). Its second half, "Add the person by their contact code
  instead", is about another person's device; for the person's own second device this app has no such act on
  edition 2 (§5).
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
  every node serves it, so there is nothing to ask first. With no set-up there is no grant this page could
  name, so Revoke is drawn there, off, with its reason.

**The agent's consent shape is not read here.** On the agent's 0.6 branch (the agent
owner's word, unreleased) `federation_consents` is `{capture, stance, analyze, aligned}`,
`replication` and `canonical` are gone, and the delivery-receipt read
(`GET /v1/system/runtime/delivery-receipt`) is removed. This card reads none of that.
It does not call the agent's lens-identifier response or the receipt, and
`consent:replication` here is the node-to-node peering grant. So no string
of this screen loses its reader because of the new agent shape: `mobile.manage_consent_replication_title`,
`mobile.manage_consent_replication_desc` and `mobile.manage_consent_need_two_nodes` are
read by the peering section, which stays.

**The traces opt-in moves to the node, and its door stays CSD-039.** On 0.6 the owner
grants and revokes consent to analysis of the agent's traces on the node, with
`GET`/`POST`/`DELETE /v1/self/consent/capacity-analysis` (§3), and the agent's own
toggle only switches local capture. That is the same act this card already sends to
CSD-039 (`btn_open_data_sharing`), so the route is listed in §3 as CSD-039's and is not
modelled here. CSD-039 needs to change; this card does not edit it.

### 2.4 Old tags, and what the model leaves out

**Old tags.** Every tag on this screen is a literal at its call, and the table in
`python3 packaging/check_csd5.py --tags CSD-053` is the rename list. One tag the scan cannot see: the note
the revoke control earns (`text_consent_revoke_needs_grant` → `txt_manage_consent_revoke_needs_grant`; it is
built as the second half of a pair in `revokeNote`, which `kotlin_literals` does not read). The draft flow and
CIRISAgent's gate drive the old names, so nothing is renamed with this card. The sheet Revoke once had
(`sheet_consent_revoke` and its slots) is gone; no flow named it.

**What the model says and leaves out here.** The model keeps one local,
`revoke_result`, and the node's answer picks its value; it cannot see the content of an
answer (`CSD5.md` §6 item 2), so the card's reading is fixed: `refused` is the 409
`consent.grant_not_owner_authored`, which the client returns as a response carrying the
grants and which draws only `still_active`; `failed` is every other non-2xx and no answer
at all, and draws only `revoke_refusal` (its sentence by cause, §2.1). A 404 with no reason id is `failed`, as no answer is. A set-up and a revoke each start by clearing the
other's outcome (`withoutRevokeOutcome()`), and the model does the same at the press.
`grant_named` is set after a refused set-up as well: the code names node A's grant as soon
as A answers and the model cannot say which direction was refused, so it over-approximates
(a set-up whose A to B direction failed keeps the grant it held before, if any). A set-up that got no answer is a failure and the page is read again. One that ended before its first grant was sent, because a key record could not be read, wrote
nothing, and says so; in the model it is the same `failed`, with its own sentence in the same bar.
The model has no `entered_at` on `setup`: this screen was placed under every circle
by the deleted grid (`Placement(NavSurface.ManageConsent, Tab.RULES, ALL)`), federation
among them, and is now placed once, under Me (CSD-149 §2.7). Under L6 a grant at the federation entered on the
federation circle does not widen, so the same press would be unconfirmed there and confirmed
everywhere else, which a boolean `confirm:` cannot say (`CSD5.md` §4). The gate reads a write
with no `entered_at` by its scope alone, so `confirm: true`; that over-confirms under
Everyone. Listed as an open question for CIRISConstitution and Eric (§5). The direction rows' words (granted, in progress, failed, idle, and the kinds of a narrower grant) are text and are
not modelled. A node pair whose node B has no reachable address (§3) still draws as
`populated`.

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| the owned node pair | `GET /v1/setup/owned-nodes` (`getOwnedNodes()`, local node only) | CIRISServer | live; owned REMOTE nodes carry no reachable endpoint yet, so B's `baseUrl` is empty until mesh addressing lands. **0.6: served, same shape** `{owner, nodes: [{key_id, is_self, announced, label, roster_member, agents}]}` (`src/auth/bootstrap.rs` `owned_nodes_of`); the screen reads `key_id`, `is_self` and `label`: the other device is called by the name its owner gave it, and by its key, cut short, only where there is none |
| which edition the device is | `GET /v1/federation/conformance` → `edition` | CIRISServer | live, unauthenticated; no member on 0.5.x, `2` from 0.6 on (v0.7.8 `src/conformance.rs`). It decides whether Set up is offered (§2.1) |
| each node's key record | `GET /v1/federation/self-key-record` | CIRISServer | live (`src/federation_admin.rs`), node-only. **0.6: served, same route** (unauthenticated by design) |
| grant a direction | `POST /v1/federation/peering` → `grant_attestation_id` | CIRISServer | live (`src/federation_admin.rs`), node-only. The response carries no `granted` member; `PeeringResponse.isGranted` reads the id (#112). **From 0.6 on: always 501 `federation.peering_not_in_0_6`** (v0.7.8 `src/federation_admin.rs`; the 0.6 candidate `eb88049b` still served it), and the page offers no set-up there (§2.1). On 0.5.x the request and response are (`peer_key_id`, `peer_key_record`, `attestation_prefixes`; answers `peer_key_id`, `grant_attestation_id`, `grant_content_hash`, `freshly_emitted`, `attestation_prefixes`, `reconciler_note`, `negotiated_ceg_wire_version`, `conformance`). The response also carries `peer_transit_route`, and the request accepts optional `peer_transport_destination`, `ceg_wire_version` and `wire_vocabulary_sha256`. **The node narrows the prefixes it was sent** and echoes what landed in `attestation_prefixes`: it leaves out `trace:` unless the owner has chosen to share traces (`drop_unchosen_traces`, `src/peer.rs`; that choice is CSD-039's), and the page draws a grant that is narrower than asked as narrower, with the kinds that landed (§2.1). Refusals there carry an `error` string and **no `reason_id`**: 401 (no or an invalid session), 403 (no owner-binding, or not owner, or the node's conformance level does not claim the peering roles), 409 (incompatible peer wire), 400 (malformed, a peer key registration the admission gate rejected, or `peer_key_id` differs from the record's), 403 with a `delegation_denied` envelope `{error, denied_by, verb, goal, detail}` for a delegate without the peer verb, 403 with a `conformance_level` envelope `{error, required, declared, missing, detail}`, 500 (the grant could not be emitted), 503 (store unreadable) |
| **withdraw a grant** | `POST /v1/federation/peering/revoke {attestation_id}` → `{attestation_id, withdraws, peer_key_ids, cohort_scope, remaining_grants}` | CIRISServer | **live** since ciris-server 0.5.218 (CIRISServer#657). Signed as the person. 409 `consent.grant_not_owner_authored {grants}` is the same fact with nothing withdrawn and is read as `remaining_grants`, not as an error. **0.6: served** (`src/contacts_chat.rs` `revoke_grant`; read from source, not run). Same request. 200 answers `{attestation_id, peer_key_ids, withdraws, cohort_scope}` with **no `remaining_grants`**. Refusals, each with a `reason_id`: 401 `auth.owner_gate.missing_bearer` / `invalid_session`, 403 `auth.owner_gate.not_owner`, 503 `auth.owner_gate.store_unavailable`, 503 `auth.owner_gate.no_self_identity`, 403 `auth.owner_gate.node_unowned`, 403 `consent.delegation_denied` (a delegate without the peer verb), 400 `consent.malformed_body`, 503 `consent.store_unavailable`, 404 `consent.grant_not_live` (not a live grant of this node, a withdrawn one included), 409 `consent.grant_not_owner_authored {grants}` (the node wrote it before the person signed), 403 `consent.delegate_may_not_withdraw`, 403 `consent.author_signer_unavailable` (the node cannot wield the owner's key), 500 `consent.withdraw_failed`. The client picks nothing by edition here: one reading serves both. |
| who is blocked, and what the panel over it reads | `GET /v1/self/blocked`, `GET /v1/federation/peers/{key_id}`, `GET /v1/communities` | CIRISServer | not this card's: CSD-152 section 3 says what each is for |
| un-contact a person | `DELETE /v1/contacts/{key_id}` | CIRISServer | live since 0.5.218 (#657; the client side is #112); the People side is CSD-005. **0.6: served, and it withdraws no grant**: it removes the node's dial-hint records for the key (a person's identity removes each of their nodes) and answers `{key_id, removed: [node ids]}`, with no `remaining_grants` (`src/contacts_chat.rs` `remove_contact`, 0.6 rev 18). Since 0.7.7 it also signs the withdrawals of the bindings and occurrences addressed to that contact, and answers `rows_withdrawn` and who signed. It is CSD-005's row, and CSD-005 owns reading it (the client's `RemoveContactResponse` expects `withdrawn` and `remaining_grants`) |
| the grant's envelope (attester, `for_key_id`, scope, dimension) | not requested by the client; `grant_receipt` exists node-side (`src/peer.rs:1525`) | CIRISServer + CIRISClient | **unconfirmed** — blocks `building` for `text_consent_attester` and `text_consent_for_key`. CIRISServer#616. |
| a read of node A's peering grants | none | CIRISServer | **missing.** Revoke names a grant by id and the node lists none, so the control works only on a grant set up here in this session. |
| the traces opt-in | — (was `GET`/`PUT /v1/my-data/accord-settings`, CIRISAgent) | CIRISAgent, via **CSD-039** | **not this card's.** The Data card reads it back, so it owns the write; `btn_open_data_sharing` opens it. One door, not three: on a node-only build a switch here would be drawn over a 404. |
| the traces opt-in, on 0.6 | `GET` / `POST` / `DELETE /v1/self/consent/capacity-analysis` (owner session, at the node URL) → `{scope: "analyze:capacity", for_key, stance, row}`; `stance` is `granted`, `revoked`, `expired` or `unspecified`, `row` is the id of the row the write put (null on a read) | CIRISServer (`src/capacity_consent.rs`), via **CSD-039** | **not this card's, and CSD-039 must now carry it.** POST writes the owner's `consent:state:granted:v1` row for the key that signs the node's traces, DELETE the `consent:state:revoked:v1` row, both signed by the owner's own key. Refusals: 401/403 `auth.owner_gate.*`, 403 `community.author_signer_unavailable` (the node holds no owner key it can wield), 403 `consent.consent_signer_not_owner`, 409 `consent.consent_row_invalid` / `consent.consent_put_refused`, 409 `consent.single_key_node` (the agent and node are one key; nothing is shared; the bundle has no English for this id yet), 503 for the other `consent.<kind>` ids. While the stance is `granted` every captured trace is also shared. The client has `grantCapacityAnalysis`, `withdrawCapacityAnalysis` and `readCapacityAnalysis` (the setup wizard calls the first, CSD-082); no control on this card calls any of them, and the one `authorFederationConsent` caller outside setup is the Data card's Enable, which skips it on edition 2. Read from source, not run. The agent's own toggle only switches local capture; `PUT /v1/my-data/accord-settings` is not this route |
| the agent's `federation_consents` and the delivery receipt | the agent's lens-identifier response; `GET /v1/system/runtime/delivery-receipt` | CIRISAgent | **not read by this card.** On the agent's 0.6 branch (unreleased) the first is `{capture, stance, analyze, aligned}` (`stance` a word or null; telling the two shapes apart is by whether `stance` is present, never a version) and the second is removed. CSD-039 reads them, not this card (agent owner's word; the agent's source was not read for this card) |

## 4. Flow (how)

The controls (`btn_consent_setup_peering`, `btn_consent_revoke_peering`,
`btn_open_user_consent`, `btn_manage_consent_back`, `btn_manage_consent_refresh`) and
the outcome lines (§2.1) are real and drivable. Set-up needs a device of the 0.5 line.

**Set up asks first.** Tap `btn_consent_setup_peering`; nothing has been sent yet:

```yaml
expect:
  visible: [sheet_manage_consent_setup_sheet, manage_consent_setup_sheet_fact_1, manage_consent_setup_sheet_fact_2, manage_consent_setup_sheet_fact_3]
```

Tap `btn_manage_consent_setup_sheet_confirm`. Today a 0.5.x device sends no address for the other one
(§3), so the page says that nothing was sent:

```yaml
expect:
  visible: [bar_consent_error]
  absent: [bar_consent_message, sheet_manage_consent_setup_sheet]
  text: {row_consent_a_to_b: "not set"}
```

**On a device of edition 2** with two owned devices there is no such button:

```yaml
expect:
  visible: [state_manage_consent_door__not_on_this_node, row_consent_a_to_b]
  absent: [btn_consent_setup_peering]
```

**Revoke, on a node with the route, with a grant set up in this session.** One tap on
`btn_consent_revoke_peering` sends the withdrawal. One of two lines, and only the node decides which:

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
driven through `ConsentWithdrawApi` by a fake in `WithdrawConsentTest`. The read of the pair, the
visits, the edition and a set-up that sent nothing are `ManageConsentPairTest`'s; the page is drawn and
pressed in `ManageConsentScreenDrawnTest`.

**Observed and read.** Nothing on this card was observed on a 0.6 node. Every 0.6
statement (§2.3, §3) was read from CIRISServer `eb88049b`, the peering route's also from v0.7.8, and the agent's 0.6 consent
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
* **How a person's own second device is linked on edition 2.** 0.6 dropped node-to-node peering as an owner
  act (§2.3), and the sentence it answers with sends the person to a contact code, which is for another
  person. Whether this section stays on the page there, and what it says, is open. Decides: Eric.
* **A read of node A's peering grants, and a reachable address for owned remote nodes** are
  still missing (§3). Decides: CIRISServer.
