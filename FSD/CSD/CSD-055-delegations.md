# CSD-055 — Delegations (offer, approve, refuse, revoke)

**CSD**: CSD-055 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, Rules tab
**Flow**: unwritten
**Folded in**: CSD-001 (`Delegation`, the read-only preamble) — see §6

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can hand someone a code that lets them act on their behalf within
stated bounds, approve a code someone hands them after narrowing it, see every
grant that is live, and end any of them.** Serves **Core Identity**: a
delegation the owner cannot see is an authority they did not knowingly give. CC
2.4.1 gives the shape — *"`delegates_to` — A authorizes B to sign on A's behalf
within a bounded scope"* — and CC 4.5 gives the two rules this screen has to
honour: *"Every sub-delegation attenuates, never expands: `child.scope ⊆
parent.scope`"*, and *"a `withdraws` against any `delegates_to` in the chain
invalidates everything downstream of it"*.

**This is the best-built card in the area.** Three flows in one screen (offer,
approve, manage), a test tag on every control, a revoke control that works, and the
approve-side constraints are explicitly **TIGHTEN-ONLY** (`DelegationsScreen.kt`,
the `approve*` state block) — which is CC 4.5's attenuation implemented in the
UI, by that name. What it is missing is the part CC
cares about next: the chain.

**It is also the only delegation card.** CSD-001's read-only view of the same
list is folded in (§6): that authority delegated TO the owner cannot be read is
said by `card_delegation_inbound` on this screen's Manage pane. Every caller
(the Family layer hub card, Moderation's delegate-duty link) opens this screen.

## 2. Surface (what)

```yaml csd:surface
surface: delegations
screen: Delegations
```

`nav_map` derives `destination_me -> nav_me_delegations`, the entry's one card
(CSD-149 §2.7: Me › who may act for you). The deleted grid placed it under all
five circles (`Placement(NavSurface.Delegations, Tab.RULES, ALL)`, until
CIRISClient#547).

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:delegate_key_id
    use: display-only
    type: string
    example: "wa-agent-7c31"
    renders: "one row per live grant: the delegate's client id, its scope, and the signed record it is"
    tag: delegations_list
  - ceg: x_private:delegation_attestation_id
    use: display-only
    type: string
    example: "att-7f3a…"
    renders: "'Signed record …' under each row — the `delegates_to` attestation a revoke withdraws (GrantSummary.attestation_id; the DTO used to drop it)"
    tag: "text_delegation_record_${clientId}"
  - ceg: x_private:delegated_scope
    use: display-only
    type: "list[string]"
    example: ["read", "write"]
    renders: "What they may do — the allow-list, or read-only (no actions) when it is empty, or every owner verb when unrestricted"
    tag: delegation_permits_title
  - ceg: x_private:delegation_purpose
    use: display-only
    type: string
    example: "run the evening backup"
    renders: "What it is for — the owner's own sentence, free text"
    tag: "proposed:text_delegation_goal"
  - ceg: x_private:delegation_depth
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "Who granted this before you — the chain above this grant, capped at 5 (CC 4.1.1). Not carried today."
    tag: "proposed:text_delegation_chain"
    blocked_by: CIRISServer#663
  - ceg: x_private:user_code
    use: display-only
    type: string
    example: "WDJB-MJHT"
    renders: "the one-time offer code, large and copyable, with everything else the delegate needs"
    tag: offer_block
  - ceg: x_private:inbound_delegations
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "'Delegated to you' — and under it that the app cannot read it yet, which is not a report that there is none. UNAVAILABLE, not empty (from CSD-001)"
    tag: txt_delegation_inbound_unavailable
    blocked_by: CIRISServer#663
```

**`delegates_to` is not a registry family and may not be written as one.** It is
one of CC 2.4.1's structural primitives — an envelope relation — and
`client/ceg/README.md` lists it among the things that are *"not registry
families"*. So every field here is `x_private:`, by the same convention CSD-004
set for envelope members. There is also no family for a device-authorization
grant: CC has `identity_occurrence` (CC 3.3.6) for one identity speaking across
devices and owner-binding `delegates_to` (CC 2.4.1.2) for a human stewarding a
machine, and no OAuth-device-code analogue. That is worth stating rather than
inventing a prefix for.

**`delegation_depth` is the constitutional gap.** CC 4.1.1 caps traversal at five
hops and CC 4.5 makes a revocation at any link sever the whole subtree. The
screen shows a flat list of grants with no parent and no depth, so an owner
approving a code cannot see whether they are approving a direct grant or a
sub-delegation of one they already made, and cannot see what their revoke would
take down with it. The node returns what it returns (§3); this row is
`unconfirmed` and blocks `building`.

**The tags.** Every state has a tag (below); the Manage pane carries
`card_delegation_outbound`, `card_delegation_inbound`,
`btn_delegation_refresh`, `btn_delegation_deny` (Approve pane) and the revoke
ConfirmSheet `sheet_revoke_delegation` / `btn_revoke_delegation_confirm`.
The real, value-bearing tags include
`row_delegation_${clientId}`, `btn_revoke_${clientId}`, `offer_block`,
`delegation_permits_title`, `delegations_relationship_explainer`,
`delegation_created_card`, `input_delegation_code`, `input_delegation_key_id`,
`${prefix}_constraints_section` and `${prefix}_never_delegated_note`. That is why
two `shows:` rows above are real and why this is the card closest to
`testable` in the area.

```yaml csd:states
populated: {tag: delegations_list, renders: "one row_delegation_* per live grant, each with its signed record and a revoke control"}
empty:     {tag: text_delegations_empty, renders: "mobile.delegations_empty — only when the list was READ and is empty, and not while loading"}
loading:   {tag: delegations_loading, renders: "the inline progress affordance beside the section title, NOT the empty sentence"}
error:     {tag: delegations_list_error, renders: "'Couldn't read your delegations from this device, so this list is not complete: …' (mobile.delegations_list_error) — in place of the empty sentence, or above stale rows"}
```

**Error never looks like empty.** A failed `GET /v1/auth/device/grants` is the
list's own failure, `DelegationsViewModel.listError`, kept apart from `error`
(the last act's) and from `notice`, so the Manage pane never says "No active
delegations" about a read that never happened
(`DelegationsViewModelTest.aListThatFailedToLoadIsNotAnEmptyList`).

### 2.1 The screen as a function of its inputs (CSD/5)

What the screen draws is decided by two reads (the node's edition, and the
owner's live grants), the screen's own values (which pane is open; the offer
form, its mode and its constraints; the code and its constraints on the
Approve pane; whether the offer's answer is on screen; what the last act came
to) and four writes. The edition is the door. Only an edition-one node (0.5.x)
is asked anything; on edition two and on an edition this app cannot read the
screen draws the explainer and one sentence, sends nothing, and the person
leaves by the shell (§3.1).

Everything below is **read from source**, nothing was observed on a node in
this review: the client's Kotlin at this checkout, CIRISServer v0.7.5 and
CIRISAgent v3.0.13 (where every `/v1/auth/device/*` route is the one 501, §3.1),
and, for the edition-one node the screen does talk to, CIRISServer v0.5.255,
the newest 0.5 tag (`src/auth/device_grant.rs`; its lines are 0.5.218's plus one
after line 41, so §3's 0.5.218 cites still find the same code).

```yaml csd:inputs
# The two ends the card means (CSD/5 L14): a node of edition two, which takes no delegation yet, and an edition this app
# cannot read from a node that answered. Each draws one sentence and nothing to press; the person leaves by the shell.
terminal: "edition = ok and edition.kind != one"
terminal_why: "CSD-055 section 3.1: edition two and an unreadable edition send nothing to /v1/auth/device/* and draw the explainer and one line, txt_delegations_unavailable"
local:
  # `var pane by remember { mutableStateOf("offer") }` (DelegationsScreen.kt:128): Offer a code, Approve a code, Manage.
  pane:         {type: enum, values: [offer, incoming, manage]}
  # The offer form (DelegationsScreen.kt:105-116). `mode`: mint a new identity for the delegate, or name one it has.
  label:        {type: text}
  mode:         {type: enum, values: [create, existing]}
  # The key of an existing identity. Kept when the mode goes back to `create` (the code does not clear it, and the
  # card does not either); only `create_existing` sends it (gap `key-sent-in-create-mode`).
  key:          {type: text}
  # The offer's constraints (ConstraintsEditor, testTagPrefix "offer"). `offer_allow` is the switch and the verb chips
  # together: `all` is the switch off (every owner verb, `actions_allow` absent), `none` is on with nothing picked
  # (read-only, `actions_allow: []`), `some` is on with picks (DelegationBodies.kt:47-51). `offer_deny`: a verb is denied.
  offer_goal:   {type: text}
  offer_allow:  {type: enum, values: [all, none, some]}
  offer_deny:   {type: bool}
  # The offer's answer is on screen (DelegationsViewModel.lastCreated): host, PIN, claim URL, client id and what the
  # grant permits. The model keeps only that it was answered (CSD5 section 6, item 2); Done puts it away.
  created:      {type: bool}
  # The Approve pane (DelegationsScreen.kt:104, :122-126): the code an AI assistant showed, and the constraints that
  # narrow what it asked for (the node folds them TIGHTEN-ONLY, device_grant.rs v0.5.255 :941-944).
  code:         {type: text}
  approve_goal: {type: text}
  approve_allow: {type: enum, values: [all, none, some]}
  approve_deny: {type: bool}
  # What the last act came to (DelegationsViewModel.notice and .error; act() clears both and sets one). `declined` is
  # the node's no: a non-2xx it answered with a body. On 0.5.x that body is `{error: "<sentence>"}` with no id
  # (device_grant.rs v0.5.255 :243-245), so the client reads it by status (401, 403, and 404 on a code) and otherwise
  # draws the sentence; it is not named `refused` because nothing is keyed on an id (as CSD-016's `declined`).
  # `failed` is no answer: nothing came back, or a 5xx (the node's 500 after a signing error, its 503 `store: ...`).
  result:       {type: enum, values: [none, created, approved, denied, declined, failed]}
reads:
  # GET /v1/federation/conformance, asked by the app's own probe and read here through DelegationsViewModel.offer()
  # (CIRISApp.kt:1477-1479, `edition = { capsNow.value.edition }`); this screen sends no request of its own.
  #   one:   the answer has no `edition` member (a 0.5.x node, NodeEdition.EDITION_1; v0.5.255 src/conformance.rs has none).
  #   two:   `"edition": 2` (a 0.6 node, EDITION_2; CIRISServer v0.7.5 writes it, src/conformance.rs:503, :674).
  #   other: an `edition` member that is not the number 2 (NodeEdition.UNKNOWN, from a node that answered).
  # A non-2xx, or a body that cannot be read, is a failed read (NodeCapabilities.UNREACHABLE, also UNKNOWN).
  edition:
    via: {verb: GET, path: /v1/federation/conformance}
    of: []
    carries:
      kind: {type: enum, values: [one, two, other]}
  # GET /v1/auth/device/grants at LOCAL_NODE_URL with the owner's session (CIRISApiClient.listDelegations), asked only
  # of an edition-one node, when the screen is composed (`LaunchedEffect(offerState)`, DelegationsScreen.kt:133-135) and
  # by Refresh. v0.5.255 src/auth/device_grant.rs:
  #   listed:     200 {grants: [{client_id, scope, attestation_id}]} (list_grants :1212-1236): the owner's live
  #               `delegates_to(owner -> actor)` edges, owner-bindings (`infra:*`) left out, each checked live under
  #               withdraws (live_delegations :1181-1207). The list IS the graph, not the in-memory grants.
  #   signed_out: 401 {error: "missing bearer session token" | "invalid or expired session"} (require_owner :857-887).
  #               The client draws "Sign in as the owner first." (DelegationsViewModel.failure, :68).
  #   not_owner:  403 {error: "device-grant approval requires the owner (SYSTEM_ADMIN) role"}: a session that is not the
  #               owner's, or a delegated one (`actor` set). Drawn as mobile.delegations_owner_only.
  #   no_signer:  409, the owner's fed-ID is not on this node (resolve_owner_signer :200-232). Drawn with its sentence.
  # A 503 (`store: ...`, `resolve owner signer: ...`), a timeout or a body that does not decode is `failed`.
  # Never asked here: v0.7.5's 501 `auth.delegation_unavailable` (src/compose.rs:1345-1358) and CIRISAgent v3.0.13's
  # relay of it (routes/auth_proxy.py:162-230); only an edition-two node sends it, and the door asks none (section 3.1).
  grants:
    via: {verb: GET, path: /v1/auth/device/grants}
    of: []
    carries:
      answer: {type: enum, values: [listed, signed_out, not_owner, no_signer]}
      # The list has at least one grant.
      rows:   {type: bool, facet: data}
      # A grant carries its `attestation_id` (every 0.5.218+ GrantSummary does; DelegationDto keeps it nullable).
      record: {type: bool, facet: data}
    where:
      # Grants come with a 200 only (list_grants :1233).
      - "grants.answer = listed or not grants.rows"
      - "grants.rows or not grants.record"
writes:
  # POST /v1/auth/device/delegate, mode `create` (CIRISApiClient.createDelegation, DelegationBodies.delegate). The node
  # mints a software identity for the delegate (delegate :538-586, and registers its key record, register_minted_agent_key
  # :428-504), makes the grant, and approves it inline: the owner signs `delegates_to(owner -> client, [scope])` with
  # the owner's key, expiring with the grant's 600 s TTL (:663-722). That edge is the row named here. Answers 200
  # {claim_url, pin, client_id, scope, expires_in} (:730-740); 400 on a blank label (:544), 401/403 (require_owner),
  # 409 no owner signer; 500 on a mint or signing error.
  # A SECOND ROW, not named in `row:`. Before the grant, mode create admits the minted AI assistant's own self-signed
  # key record (identity_type AGENT, register_attested_federation_key, :428-504): a `key:record` attest, whose CC cell
  # is confirm `always` and undo `gap`. A write names one row (CSD5 section 5; CSD-094 open question 4 does the same).
  # The row here is the one the person signs, the owner's `delegates_to`; the key record is signed by the minted key,
  # not by the person. Whether a node-minted delegate key confirms the press that mints it is CIRISConstitution's to
  # rule (section 2.1, "Open: the minted key's row"). The key is admitted (:581) before the owner's signer is resolved
  # (:667), so a 409 (no owner signer) or a 500 on the signing leaves a minted, registered identity and no grant.
  # The row: placed at `self` and entered on this screen, which is the person's own (CSD-149 section 2.7, Me): CC's cell
  # for `self:delegates_to` authorize is if_widens / by_scope, so it does not widen and takes one step (CC 4.5.13,
  # `confirm_is_lookup`). PROVISIONAL: `self:delegates_to` is a family CC has not settled (the registry marks it a closed
  # legacy label, CC 3.1.3), and where a 62.10 device grant is placed is not ruled (CIRISServer#995, "A placement
  # (BindingScope), not yet ruled").
  create:
    via: {verb: POST, path: /v1/auth/device/delegate}
    sends: [label, mode, offer_goal, offer_allow, offer_deny]
    row: {family: "self:delegates_to", verb: authorize, scope: self}
    entered_at: self
    confirm: false
  # The same route in mode `existing`: the node checks the key is a registered identity (400 `invalid_client` when it is
  # not, :587-613) and signs the same edge to it. The label goes along (the node reads it only in mode create).
  # PROVISIONAL, as `create`.
  create_existing:
    via: {verb: POST, path: /v1/auth/device/delegate}
    sends: [label, mode, key, offer_goal, offer_allow, offer_deny]
    row: {family: "self:delegates_to", verb: authorize, scope: self}
    entered_at: self
    confirm: false
  # POST /v1/auth/device/approve {user_code, constraints?} (approve :911-1023): folds the approver's constraints onto the
  # grant's (tighten-only), signs `delegates_to(owner -> actor)` with the owner's key and marks the grant approved;
  # 200 {status: approved, user_code, client_id, approved_by, delegation_attestation_id}. 404 `unknown user_code`
  # (:926, :934, :997), 410 `expired_token` (:937), 409 `already approved` (:940), 401/403, 500 on a signing error.
  # PROVISIONAL, as `create`.
  approve:
    via: {verb: POST, path: /v1/auth/device/approve}
    sends: [code, approve_goal, approve_allow, approve_deny]
    row: {family: "self:delegates_to", verb: authorize, scope: self}
    entered_at: self
    confirm: false
  # POST /v1/auth/device/deny {user_code} (deny :1025-1050): flips the in-memory grant to Denied and signs nothing;
  # 200 {status: denied, user_code}, 404 `unknown user_code`, 401/403. It puts no row down. It is the owner's no to a
  # request, and it is not past undoing: the assistant can ask again with a new code, and on 0.5.x the same code can
  # still be approved (approve refuses only an Approved grant, :940; section 3).
  deny:
    via: {verb: POST, path: /v1/auth/device/deny}
    sends: [code]
    row: null
    confirm: false
defs:
  edition_one:   "edition = ok and edition.kind = one"
  offer_pane:    "edition_one and pane = offer"
  incoming_pane: "edition_one and pane = incoming"
  manage_pane:   "edition_one and pane = manage"
  listed:        "grants = ok and grants.answer = listed"
  has_rows:      "listed and grants.rows"
  shown_offer:   "offer_pane and created"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/DelegationsScreen.kt
instances:
  # Delegate versus steward: drawn above everything, on every node (DelegationsScreen.kt:216-246).
  - {id: explainer, primitive: CardShell, was: delegations_relationship_explainer}
  # The door: which edition the node is (DelegationsScreen.kt:248-264). Edition two says mobile.delegations_not_yet;
  # anything else that is not edition one says mobile.delegations_edition_unread, under one tag whose value is
  # `not_yet` or `unread`. The code draws the probe's wait as unread (gap `edition-wait-drawn-as-unread`).
  - id: door
    primitive: StateBlock
    of: edition
    present: "not edition_one"
    states:
      idle:             "edition = idle"
      loading:          "edition = pending"
      error:            "edition = failed"
      not_on_this_node: "edition = ok and edition.kind = two"
      unknown:          "edition = ok and edition.kind = other"
    was: {idle: txt_delegations_unavailable, loading: txt_delegations_unavailable, error: txt_delegations_unavailable, not_on_this_node: txt_delegations_unavailable, unknown: txt_delegations_unavailable}
  # What the last act came to, above the panes and drawn on all three (DelegationsScreen.kt:266-296). The code draws a
  # refusal and no answer in one line under one tag (gap `write-no-answer-as-refusal`).
  - {id: notice, primitive: FieldRow, present: "edition_one and result in [created, approved, denied]", was: delegations_notice}
  - {id: refusal, primitive: FieldRow, present: "edition_one and result = declined", was: delegations_error}
  - {id: not_known, primitive: FieldRow, present: "edition_one and result = failed"}
  - {id: pane, primitive: Choice, var: pane, present: edition_one, was: [btn_delegation_pane_offer, btn_delegation_pane_incoming, btn_delegation_pane_manage]}
  # ── Offer a code ──
  - {id: label, primitive: Field, var: label, present: offer_pane, was: input_delegation_label}
  - {id: mode, primitive: Choice, var: mode, present: offer_pane, was: [btn_delegation_mode_create, btn_delegation_mode_existing]}
  - {id: key, primitive: Field, var: key, present: "offer_pane and mode = existing", was: input_delegation_key_id}
  # The constraints editor. Its header folds the body away, and starts folded each time the pane is drawn; folded, it
  # says only "Constrained" or "Unconstrained" over values the offer still sends. This card draws the body whatever the
  # fold says, because what is sent is on screen when it is sent (L12; gap `constraints-folded-away`).
  - {id: offer_constraints, primitive: CardShell, present: offer_pane, was: offer_constraints_section}
  - {id: offer_goal, primitive: Field, var: offer_goal, present: offer_pane, was: input_offer_goal}
  - {id: offer_restrict, primitive: Choice, var: offer_allow, present: offer_pane, was: switch_offer_restrict}
  # One chip per verb of CapabilityCatalog.selectable. The template is the shared editor's, filled by "offer" and
  # "approve"; it is claimed once, here, and once on the deny chips.
  - {id: offer_allow, primitive: Choice, var: offer_allow, present: "offer_pane and offer_allow != all", was: ["chip_offer_allow_$v", "chip_${testTagPrefix}_allow_${v.verb}"]}
  - {id: offer_deny, primitive: Choice, var: offer_deny, present: offer_pane, was: ["chip_offer_deny_$v", "chip_${testTagPrefix}_deny_${v.verb}"]}
  - {id: offer_never, primitive: FieldRow, present: offer_pane, was: offer_never_delegated_note}
  # The offer's answer, to hand over (DelegationsScreen.kt:611-731). Each value has a Copy beside it, and "Copied"
  # under it for 1.5 s after a press; the model has no time (CSD5 section 6, item 1).
  - {id: created_card, primitive: CardShell, present: shown_offer, was: delegation_created_card}
  - id: offer_block
    primitive: CardShell
    present: shown_offer
    was: [offer_block, offer_copy_all_copied]
    was_why: "the 1.5 s 'Offer copied' beside Copy all confirms the copy of this block; the model has no time (CSD5 section 6, item 1)"
  - id: host
    primitive: FieldRow
    present: shown_offer
    was: [delegation_created_host, delegation_created_host_copied]
    was_why: "the 1.5 s 'Copied' under the host confirms the press of its Copy; the model has no time (CSD5 section 6, item 1)"
  - id: pin
    primitive: FieldRow
    present: shown_offer
    was: [delegation_created_pin, delegation_created_pin_copied]
    was_why: "the 1.5 s 'Copied' under the PIN confirms the press of its Copy; the model has no time (CSD5 section 6, item 1)"
  - id: url
    primitive: FieldRow
    present: shown_offer
    was: [delegation_created_url, delegation_created_url_copied]
    was_why: "the 1.5 s 'Copied' under the claim URL confirms the press of its Copy; the model has no time (CSD5 section 6, item 1)"
  - id: client
    primitive: FieldRow
    present: shown_offer
    was: [delegation_created_client_id, delegation_created_client_id_copied]
    was_why: "the 1.5 s 'Copied' under the client id confirms the press of its Copy; the model has no time (CSD5 section 6, item 1)"
  # What the grant permits: the constraints the offer on screen was made with (the node's answer to an owner session
  # carries no `delegation` object and no X-CIRIS-Delegation header, so the fallback is always the one drawn). The code
  # takes them at the press, so a later Generate that is refused or unanswered relabels the earlier offer (gap
  # `permits-taken-at-press`).
  - {id: permits, primitive: FieldRow, present: shown_offer, was: delegation_permits_title}
  # ── Approve a code ──
  - {id: code, primitive: Field, var: code, present: incoming_pane, was: input_delegation_code}
  - {id: approve_constraints, primitive: CardShell, present: incoming_pane, was: approve_constraints_section}
  - {id: approve_goal, primitive: Field, var: approve_goal, present: incoming_pane, was: input_approve_goal}
  - {id: approve_restrict, primitive: Choice, var: approve_allow, present: incoming_pane, was: switch_approve_restrict}
  - {id: approve_allow, primitive: Choice, var: approve_allow, present: "incoming_pane and approve_allow != all", was: "chip_approve_allow_$v"}
  - {id: approve_deny, primitive: Choice, var: approve_deny, present: incoming_pane, was: "chip_approve_deny_$v"}
  - {id: approve_never, primitive: FieldRow, present: incoming_pane, was: approve_never_delegated_note}
  # ── Manage ──
  - {id: outbound, primitive: CardShell, present: manage_pane, was: card_delegation_outbound}
  # The list. The spinner stands beside the title in place of Refresh; under it, one of the empty sentence, the list,
  # or the failure. The code keeps the last rows drawn under a re-read and under a failed one, and draws the list's
  # root, empty, while the first read is out (gap `reread-keeps-rows`); a refusal is drawn as the failure is, under
  # its tag (gap `list-refusal-as-failure`).
  - id: list
    primitive: StateBlock
    of: grants
    present: manage_pane
    states:
      idle:      "grants = idle"
      loading:   "grants = pending"
      error:     "grants = failed"
      refused:   "grants = ok and grants.answer != listed"
      empty:     "listed and not grants.rows"
      populated: has_rows
    was: {idle: delegations_loading, loading: delegations_loading, error: delegations_list_error, refused: delegations_list_error, empty: text_delegations_empty, populated: delegations_list}
  # One row per live grant: the client id and its scope, and the signed record under it. The node lists one per
  # `delegates_to` edge; the code keys the tags by client id, which two grants can share (gap `rows-keyed-by-client`).
  - {id: grant, primitive: ItemRow, of: grants, per: grant, present: "manage_pane and has_rows", was: "row_delegation_${d.clientId}"}
  - {id: record, primitive: FieldRow, of: grants, per: grant, present: "manage_pane and has_rows and grants.record", was: "text_delegation_record_${d.clientId}"}
  # Authority delegated TO the owner: no route lists it (CIRISServer#663), so the screen says it cannot read it, which
  # is not a report that there is none (CSD-001, folded in; section 6).
  - {id: inbound, primitive: CardShell, present: manage_pane, was: card_delegation_inbound}
  - {id: inbound_line, primitive: FieldRow, present: manage_pane, was: txt_delegation_inbound_unavailable}
```

```yaml csd:acts
acts:
  # Asked without a press. The edition is the app's own probe, repeated until the node answers; the grants are asked
  # when the screen is composed on an edition-one node (DelegationsViewModel.refresh returns at once on any other).
  - {id: probe, present: "edition != ok", effect: [{ask: edition}]}
  - {id: load, present: "edition_one and grants = idle", effect: [{ask: grants}]}
  # The Contacts picker (CSD-005), which returns here with the key, a label made from it, and mode existing. The
  # screen's own values do not survive the trip (they are `remember`ed in it), so the return is a new visit.
  - {id: choose, present: "offer_pane and mode = existing", effect: [{leave: true}], was: btn_delegation_choose_identity}
  # Generate offer code, one button whose act is the mode's (two writes because they send different things).
  # Disabled with no words today (gap `disabled-reasons-unsaid`), and pressable while disabled (gap `disabled-pressable`).
  - id: create
    present: "offer_pane and mode = create"
    enabled: "label != blank"
    reason: mobile.delegations_label_required
    effect:
      - issue: create
        on_ok: [{set: {result: created, created: true}}, {ask: grants}]
        on_refused: [{set: {result: declined}}]
        on_fail: [{set: {result: failed}}, {ask: grants}]
    was: btn_delegation_create
  # The closest true reason in the bundle; one of its own is wanted ("Type the key of the identity to delegate to, or
  # choose it from Contacts."). The view model also refuses a blank label here and sends nothing (gap
  # `existing-mode-needs-label`).
  - id: create_existing
    present: "offer_pane and mode = existing"
    enabled: "key != blank"
    reason: mobile.community_add_key_needed
    effect:
      - issue: create_existing
        on_ok: [{set: {result: created, created: true}}, {ask: grants}]
        on_refused: [{set: {result: declined}}]
        on_fail: [{set: {result: failed}}, {ask: grants}]
    was: btn_delegation_create
  # The editors' fold. The card draws each body whatever the fold says (gap `constraints-folded-away`).
  - {id: offer_fold, present: offer_pane, effect: [], was: btn_offer_constraints_toggle}
  - {id: approve_fold, present: incoming_pane, effect: [], was: btn_approve_constraints_toggle}
  # Copy puts a value, or the whole offer as one block, on the clipboard. Nothing is sent.
  - {id: copy_all, present: shown_offer, effect: [], was: btn_offer_copy_all}
  - {id: copy_host, present: shown_offer, effect: [], was: btn_copy_delegation_host}
  - {id: copy_pin, present: shown_offer, effect: [], was: btn_copy_delegation_pin}
  - {id: copy_url, present: shown_offer, effect: [], was: btn_copy_delegation_url}
  - {id: copy_client, present: shown_offer, effect: [], was: btn_copy_delegation_client_id}
  # Done puts the answer away and empties the form (onClearCreated, DelegationsScreen.kt:344-353; the mode stays).
  - id: done
    present: shown_offer
    effect: [{set: {created: false, label: blank, key: blank, offer_goal: blank, offer_allow: all, offer_deny: false}}]
    was: btn_delegation_created_done
  # Approve, and Refuse beside it. An answered act takes the code (and Approve its constraints); a declined or
  # unanswered one keeps them, to be corrected or tried again. The code empties both at the press, before any answer
  # (gap `code-cleared-before-answer`).
  - id: approve
    present: incoming_pane
    enabled: "code != blank"
    reason: mobile.delegations_code_required
    effect:
      - issue: approve
        on_ok: [{set: {result: approved, code: blank, approve_goal: blank, approve_allow: all, approve_deny: false}}, {ask: grants}]
        on_refused: [{set: {result: declined}}]
        on_fail: [{set: {result: failed}}, {ask: grants}]
    was: btn_delegation_approve
  - id: refuse
    present: incoming_pane
    enabled: "code != blank"
    reason: mobile.delegations_code_required
    effect:
      - issue: deny
        on_ok: [{set: {result: denied, code: blank}}]
        on_refused: [{set: {result: declined}}]
        on_fail: [{set: {result: failed}}, {ask: grants}]
    was: btn_delegation_deny
  # Refresh, beside the list's title; the spinner stands in its place while a read is out, and before the first.
  - {id: refresh, present: "manage_pane and grants in [ok, failed]", effect: [{ask: grants}], was: btn_delegation_refresh}
```

**Reading the blocks.** The edition decides everything. Until the app's probe
has answered, and on any node that is not edition one, the screen is the
explainer and one sentence; it sends nothing, and on edition two and on an
edition it cannot read that is where it ends. On an edition-one node it asks
for the owner's live grants as it opens, and draws three panes behind one pick.
Offer a code takes a label, a mode and the constraints, and Generate signs a
grant in one step: the owner's `delegates_to` to the delegate, placed at
`self`, which CC's table does not confirm there (provisional, see the write).
The answer is the code to hand over, kept on screen until Done. Approve a code
takes the code an AI assistant showed and constraints that can only narrow
what it asked for; Approve signs the same row in one step, and Refuse signs
nothing. Manage is the list, one row per live grant, and the inbound half the
app cannot read. Every write that is not answered re-reads the list, since it
may have landed, and says it is not known; a refusal is drawn as the node's
no. The constraints are drawn whenever they would be sent, and the code is kept
until an answer takes it: in both the code differs (§2.2). Writes are
instantaneous in this model: the view model's `busy`, which disables the
controls while an act is out, is not drawn.

**Open: the minted key's row.** In mode create, Generate puts down two rows,
not one: the node first mints an identity for the delegate and admits that
key's own self-signed `key:record` (v0.5.255 `register_minted_agent_key`), and
only then signs the owner's `delegates_to`. A write names one row, so the card
names the one the person signs (`self:delegates_to`, not confirmed at `self`).
CC's cell for `key:record` attest is confirm `always` with undo `gap`. If that
cell governs a key the node mints on the person's press, Generate in mode create
goes behind a ConfirmSheet whose facts say an identity is minted for the
delegate, and no sheet may say it cannot be undone (the cell is `gap`); mode
existing mints nothing and stays one step. **Decides: CIRISConstitution** (as
CSD-094's open question 4, a second row signed beside the confirmed one). Until
it rules, the card keeps one step and the `confirm:` stays provisional. Moot on
an edition-two node, where the route answers 501 (§3.1).

**Revoke is a draft.** The fence below is not checked by the gate, which reads
only the `id:`s it names.

```yaml csd5-draft
writes:
  # POST /v1/auth/device/revoke {client_id} (v0.5.255 revoke :1248-1316): signs a `withdraws` against each live
  # `delegates_to(owner -> client)` with the owner's key, never expiring, and drops any bearer of the client;
  # 200 {revoked, client_id}. A way out: one step, no sheet (CC `exit_is_one_step`).
  revoke: {via: {verb: POST, path: /v1/auth/device/revoke}, sends: [], row: {family: "self:delegates_to", verb: withdraw, scope: self}, entered_at: self, confirm: false}
acts:
  # Per row. The Kotlin opens a ConfirmSheet first (sheet_revoke_delegation, btn_revoke_delegation_confirm and
  # _cancel, revoke_delegation_fact_1..3, revoke_delegation_note); the card has none (gap `revoke-behind-confirm`).
  - {id: revoke, per: grant, present: "manage_pane and has_rows", was: "btn_revoke_${d.clientId}", effect: [{issue: revoke, on_ok: [{set: {result: revoked}}, {ask: grants}], on_refused: [{set: {result: declined}}], on_fail: [{set: {result: failed}}, {ask: grants}]}]}
```

*Why it is a draft.* CC's table, pinned at `packaging/model/transitions.json`,
has no `withdraw` transition for `self:delegates_to`: the family's one row is
`authorize`, and its `undo` cell names `withdraw` as CC 2.4.1.1's structural
verb (`stated: true`), which the table marks as not one of its transitions. The
gate reads `confirm:` from a transition, so it cannot hold this write.
*Whose the mismatch is.* CC's table, for a family it has not settled. *What
moves it.* A `withdraw` cell for the family a grant is written in (today's
`self:delegates_to`, or the family the 62.10 device grant lands in,
CIRISServer#995); then the write and the act move into the gated blocks, the
result takes `revoked`, and the sheet in front of the revoke goes.

**The acting AI assistant and the top bar's arrow are drafts too.**

```yaml csd5-draft
acts:
  # ScreenTopBar's navigationIcon (DelegationsScreen.kt:185-192). The screen is drawn only inside the shell
  # (CIRISApp.kt:2601-2605, showSidebar), where ScreenTopBar drops navigationIcon (ui/shell/ScreenTopBar.kt:84-106):
  # the arrow is never drawn, and the shell's own back leaves.
  - {id: back, effect: [{leave: true}]}
  # The acting AI assistant's key and its Copy (DelegationsScreen.kt:1039-1049), drawn only from the node's grant
  # characteristics. `delegate` answers no `delegation` object (v0.5.255 :730-740) and the X-CIRIS-Delegation header
  # is stamped only on a `dgrant:` caller (v0.5.255 src/compose.rs:2153-2158), which require_owner refuses: never drawn.
  - {id: copy_actor, effect: []}
instances:
  - {id: actor, primitive: FieldRow}
```

*Why they are drafts.* Each is drawn in no state a person can reach, so as a
gated instance each would never be present (L9). *Whose.* The client's: code
that cannot run. *What moves them.* Deleting the arrow, and the actor line
with its Copy (`delegation_permits_actor`, `delegation_permits_actor_copied`,
`btn_copy_delegation_actor`), deletes the fence; a node that answers an
offer with the grant's characteristics would move the actor line into the
gated blocks.

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than what §2 and
§2.1 say, with a pattern that holds while it is so. `check_csd_code_gaps.py`
fails when an entry's pattern stops holding, so closing a gap means deleting its
entry in the same commit.

```yaml csd:code_gaps
- id: write-pending-persist-62-10
  card: 'on an edition-two node a person offers, approves, refuses and revokes a grant written as Persist 62.10 shapes it (CIRISServer#995, CIRISClient#441): `delegation_purpose` in place of `goal`; the constraints off the signed row (the node may still hold the bearer to them); the grant seated only once the client key voices it; revocable by the client as well as the owner. No request shape is ruled yet, so the card writes none (section 3.1)'
  code: 'on edition two nothing is sent to /v1/auth/device/* (every one answers 501 auth.delegation_unavailable at CIRISServer v0.7.5) and the screen draws mobile.delegations_not_yet; the 0.5 bodies carry `goal` inside `constraints` (DelegationBodies.kt)'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/DelegationsViewModel.kt
  open_while: 'NodeEdition\.EDITION_2 -> Offer\.NOT_YET'
  blocked_on: 'CIRISServer#995 (Persist 62.10 device grant: its placement, a route for the client key''s voice, a client revoke, a list of grants by owner)'
- id: edition-wait-drawn-as-unread
  card: 'while the app''s probe of the edition waits for its first answer the door is loading; "could not be read" is only a probe that got no answer, or an edition this app does not know (section 2.1, the StateBlock door)'
  code: 'the app''s capabilities start as NodeCapabilities.UNREACHABLE, whose edition is UNKNOWN, and offer() maps UNKNOWN to UNREAD, so before the first answer the screen says mobile.delegations_edition_unread ("could not be read")'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/DelegationsViewModel.kt
  open_while: 'NodeEdition\.UNKNOWN -> Offer\.UNREAD'
- id: reread-keeps-rows
  card: 'while the list is asked again it is loading, and nothing of an earlier answer is drawn as the answer; a read that failed is the failure alone (CSD/5 L3)'
  code: 'refresh keeps the last rows: they stay drawn beside the spinner while a read is out, and under "Couldn''t read your delegations ..." when it fails; while the first read is out the list''s root (delegations_list) is drawn empty beside the spinner'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/DelegationsScreen.kt
  open_while: 'Stale rows under a failed refresh: keep them, and say so'
- id: state-outlives-visit
  card: 'each time the screen opens it has asked nothing and drawn nothing of an earlier visit: no list, no message, no offer''s answer'
  code: 'the view model is the app''s (CIRISApp.kt, `viewModel { DelegationsViewModel(...) }`), so the last visit''s rows or list failure, its notice or error, and the offer''s answer (host, PIN, claim URL) are drawn again on opening, the list until the first read of this visit lands, the rest until the next act or Done'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 'val delegationsViewModel: ai\.ciris\.mobile\.shared\.viewmodels\.DelegationsViewModel = viewModel \{'
- id: list-refusal-as-failure
  card: 'the node''s no to the list (401, 403, 409) is the list''s refused state, said in the node''s terms; a read with no answer is its error state, and the two are told apart (state_delegations_list)'
  code: 'every exception of the list read, a refusal or no answer, becomes one listError string drawn as "Couldn''t read your delegations from this device, so this list is not complete: ..." under delegations_list_error'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/DelegationsViewModel.kt
  open_while: '_listError\.value = failure\(e, "read your delegations"\)'
- id: write-no-answer-as-refusal
  card: 'a write with no answer (nothing back, a 5xx) is drawn as not known, never as the node''s no, and the list is read again, since the grant may have been signed (CSD/5 section 5.1, three outcomes)'
  code: 'act() turns every exception into one error line, delegations_error, "Couldn''t <act>: <message>" for anything but 401, 403 and a code''s 404; nothing is read again after a write that failed, so a grant signed before a later error (v0.5.255 delegate emits the edge, then can still answer 500) is not shown'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/DelegationsViewModel.kt
  open_while: 'else -> "Couldn.t \$action: \$\{e\.message\}"'
- id: code-cleared-before-answer
  card: 'Approve and Refuse take the code (and Approve its constraints) only when the node answered yes; a declined or unanswered act keeps them on screen'
  code: 'onApprove and onDeny empty the code (and the approve constraints) at the press, before any answer, so a mistyped, expired or unanswered code is gone and must be typed again'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/DelegationsScreen.kt
  open_while: 'viewModel\.deny\(userCode\)\s*\n\s*userCode = ""'
- id: key-sent-in-create-mode
  card: 'an offer in mode create sends the label, the mode and the constraints, and no key: the key field is not drawn in that mode (CSD/5 L12)'
  code: 'DelegationBodies.delegate puts `existing_key_id` whenever the key field holds text, so a key typed in mode existing rides along after the mode goes back to create, unseen (the node ignores it there)'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/DelegationBodies.kt
  open_while: 'existingKeyId\?\.trim\(\)\?\.takeIf \{ it\.isNotEmpty\(\) \}\?\.let \{ put\("existing_key_id", it\) \}'
- id: constraints-folded-away
  card: 'the constraints an offer or an approval sends are on screen when it is sent: the goal, the allow switch and its chips, the deny chips (CSD/5 L12)'
  code: 'ConstraintsEditor folds its body away (`expanded`, false each time the pane is drawn), and folded it says only "Constrained — tap to review or edit." while Generate and Approve still send what is set'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/DelegationsScreen.kt
  open_while: 'var expanded by remember \{ mutableStateOf\(false\) \}'
- id: rows-keyed-by-client
  card: 'one row per live grant, keyed by its signed record (`attestation_id`), so two grants never share a tag (CSD/5 L1); a Revoke on a row says that it withdraws every live grant to that client, which is what the route does (v0.5.255 revoke filters by actor, device_grant.rs :1270-1275)'
  code: 'the list draws one row per live `delegates_to` edge (live_delegations pushes each edge, :1188-1204) but keys row_delegation_ and text_delegation_record_ by the client id, so two grants to one client (two offers to the same existing key while both are live) draw two rows under one tag; the revoke sheet names the client and not that its other rows go too'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/DelegationsScreen.kt
  open_while: 'testable\("row_delegation_\$\{d\.clientId\}"\)'
- id: permits-taken-at-press
  card: '"What this delegation permits" under an offer, and the block Copy all hands over, are the constraints that offer was made with, taken when the node answered it (section 2.1, the permits line)'
  code: 'onCreate sets lastConstraints from the form at the press, before any answer and before the view model''s own checks; when that Generate is refused, unanswered or stopped for a blank label, the offer still on screen from an earlier Generate is drawn, and copied, with constraints it was never made with'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/DelegationsScreen.kt
  open_while: 'lastConstraints = constraints\.takeIf \{ !it\.isUnconstrained\(\) \}\s*\n\s*viewModel\.createDelegation\('
- id: existing-mode-needs-label
  card: 'in mode existing an offer needs the key and nothing else: the label is an echo there, which the node reads only in mode create (section 2.1, create_existing)'
  code: 'the screen enables Generate on the key alone, and createDelegation still refuses a blank label first, sends nothing and draws "Give it a label" (a key pasted by hand comes with no label; one picked from Contacts gets one made from it)'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/DelegationsViewModel.kt
  open_while: 'if \(name\.isEmpty\(\)\) \{\s*\n\s*_error\.value = ai\.ciris\.mobile\.shared\.localization\.LocalizationHelper\.getString\("mobile\.delegations_label_required"\)'
- id: disabled-pressable
  card: 'a disabled control cannot be pressed (Generate with no label or key, Approve and Refuse with no code, every control while an act is out)'
  code: 'each of them passes `enabled` to its Button, Switch or FilterChip and not to testableClickable, which then adds a clickable that is always enabled (TestAutomation.kt:340-353): the press runs the act anyway, and the view model''s own checks are what stop an empty one'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/DelegationsScreen.kt
  open_while: 'testableClickable\("btn_delegation_create"\) \{ onCreate\(\) \}'
- id: disabled-reasons-unsaid
  card: 'a disabled Generate says why (mobile.delegations_label_required in mode create; in mode existing a sentence the bundle does not hold yet, mobile.community_add_key_needed standing in), and a disabled Approve or Refuse says mobile.delegations_code_required'
  code: 'the buttons are greyed with no words; the sentences are drawn only by the view model after a press'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/DelegationsScreen.kt
  open_until: 'mobile\.delegations_code_required'
- id: revoke-behind-confirm
  card: 'Revoke is a way out and takes one step, with no sheet in front (CC exit_is_one_step; section 2.1, the draft)'
  code: 'Revoke opens a ConfirmSheet (who, what changes, who signs) and only its confirm sends the revoke'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/DelegationsScreen.kt
  open_while: 'tagPrefix = "revoke_delegation"'
- id: words-built-in-code
  card: 'every word the screen draws is in the person''s language, from the bundle, and names no wire id'
  code: 'English literals in code: the pane titles ("Offer a code", "Approve a code", "Manage"), "Generate an offer code", "New fed-ID", "Existing fed-ID", "Choose from Contacts", "Change identity (...)", "Or paste a key_id manually", "Existing fed-ID key_id", the Copy buttons'' "Copy <label>", "Generate offer code", "Host", "PIN", "Claim URL", "Client", "Hand this URL + PIN over; it expires in N minutes.", "Done", "Copied", the arrow''s "Back", and the view model''s "Sign in as the owner first.", "Enter the existing fed-ID key_id, or switch to creating a new one.", "Enter the code you want to refuse (e.g. ABCD-1234).", "Couldn''t <act>: ...", "Refused — the code ... can no longer be used to act for you." (untrue on 0.5.x, where a refused code can still be approved, section 3) and "Revoked <id>."; each row draws its raw scope id (owner:act-on-behalf)'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/DelegationsScreen.kt
  open_while: 'PaneTab\("Offer a code"'
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| live grants | `GET /v1/auth/device/grants` | CIRISServer | 0.5.x: live; 0.6: pending (CIRISServer), v0.7.5 answers 501 `auth.delegation_unavailable` (§3.1) (`src/auth/device_grant.rs:1356`, handler `:1211`) — `{grants: [{client_id, scope, attestation_id}]}`; `DelegationDto` keeps and shows `attestation_id`. There is no `expires_at` on the wire (the DTO's field is always null) although every edge carries `delegation_valid_until` = issue + `GRANT_TTL_SECS` (600 s, `:61`); the list cannot say when a grant lapses |
| pick an existing fed-ID to delegate to | `GET /v1/contacts`, `GET /v1/federation/peers` | CIRISAgent front door / CIRISServer | live — reached through the Contacts picker (`btn_delegation_choose_identity` → `Screen.Contacts`, CSD-005), which owns both reads and returns the chosen key id here; this card does not call them itself |
| offer a code | `POST /v1/auth/device/delegate` | CIRISServer | 0.5.x: live; 0.6: pending (CIRISServer), v0.7.5 answers 501 `auth.delegation_unavailable` (§3.1) (`:1351`) |
| the device code itself | `POST /v1/auth/device/code` | CIRISServer | 0.5.x: live; 0.6: pending (CIRISServer), v0.7.5 answers 501 `auth.delegation_unavailable` (§3.1) (`:1350`) |
| approve a code, with tighten-only constraints | `POST /v1/auth/device/approve` | CIRISServer | 0.5.x: live; 0.6: pending (CIRISServer), v0.7.5 answers 501 `auth.delegation_unavailable` (§3.1) (`:1353`) |
| revoke | `POST /v1/auth/device/revoke` | CIRISServer | 0.5.x: live; 0.6: pending (CIRISServer), v0.7.5 answers 501 `auth.delegation_unavailable` (§3.1) (`:1357`, handler `:1247`) — signs a `withdraws` against each live `delegates_to(owner → client)` edge with the OWNER's key, permanent (`None` expiry); answers `{revoked, client_id}`. The Kotlin puts a ConfirmSheet in front (who, what changes, who signs); a revoke is a way out and the card has none (§2.1, the draft; gap `revoke-behind-confirm`) |
| the agent redeems the offered PIN | `POST /v1/auth/device/claim` | CIRISServer (`:1352`, handler `:750`) — **PUBLIC**, the PIN is the secret; consumes the grant | 0.5.x: live; v0.7.5: 501 `auth.delegation_unavailable` (§3.1); **correctly not called by this client**: the AI assistant calls it. The card's part is to show it — `delegate`'s response carries `claim_url: "/v1/auth/device/claim"` (`:732`) and the card renders it with the PIN (`CreateDelegationResponse.claimUrl`, `models/federation/Delegation.kt:42`; drawn at `DelegationsScreen.kt:617`) |
| **refuse a pending code** | `POST /v1/auth/device/deny` | CIRISServer (`:1354`, handler `:1024`) — owner-gated (`require_owner`, `:1029`); body `{user_code}`, answers `{status: "denied", user_code}` or 404 | 0.6: pending (CIRISServer), v0.7.5 answers 501 `auth.delegation_unavailable` (§3.1). 0.5.x: **called** — `denyDeviceCode` (`CIRISApiClient.kt`), `btn_delegation_deny` beside Approve: the owner's "no" to a code they do not want. Server gap, not ours: deny checks neither expiry nor status, so denying an ALREADY-APPROVED code flips the in-memory grant to Denied while its signed `delegates_to` edge stays live in `/grants`, and `approve` refuses only an Approved grant, so a denied code can still be approved |
| the device's poll leg | `POST /v1/auth/device/token` | CIRISServer (`:1355`, handler `:1059`) | 0.5.x: live; v0.7.5: 501 `auth.delegation_unavailable` (§3.1); RFC 8628 polling by the requesting device, not an owner act — no card |
| the chain above a grant | — | CIRISServer | **missing**. The ask: does `GET /v1/auth/device/grants` carry the parent `delegates_to` and the depth? CC 4.1.1 caps it at 5 and CC 4.5 makes revocation cascade, so an owner who cannot see the chain cannot see what a revoke does. Blocks `building` for `text_delegation_chain`. |
| (read, not shown) the pair-room invitations | `GET /v1/self/invites` | CIRISServer | **0.5.218, called by the shared `ContactsViewModel`** whose contact list the picker reaches; the picker renders no invitation (CSD-005 does). Cited here because this screen's view model makes the call |

All five routes are node-only, live on every 0.5.x node, and answered by the
one 501 on a 0.6 node (§3.1). The three rows under them are the rest of
`device_grant.rs:1349-1357` (identical on `integ/0.5.218`): `claim` and `token`
are the other party's legs, and `deny` is the owner's "no".
**`/v1/self/delegations` does not exist**: zero hits in CIRISServer `src/*.rs`
and zero in CIRISAgent; the node's `/v1/self/*` routes are
`nodes/{key_id}/release` and `occurrence/label` (`src/self_devices.rs:469, 473`).

### 3.1 The 0.6 node

**On a 0.6 node a delegation cannot be written until Persist 62.10**
(CIRISClient#441, CIRISServer#995). This card is where that is said (CSD-149
§2.7). Persist 62 retired the write path the 0.5 device grant signs its
`delegates_to` through, and the server answers every `/v1/auth/device/*` route
with one named refusal until it adopts 62.10's producer. **0.6: pending
(CIRISServer)** for every route in the table above (`code`, `delegate`,
`approve`, `deny`, `revoke`, `grants`, `claim`, `token`).

**What each route answers at the pins** (read from source, not observed):

| route | CIRISServer v0.7.5 | CIRISAgent v3.0.13 in front of it | 0.5.x (v0.5.255) |
|---|---|---|---|
| all eight `/v1/auth/device/*` | **501** `{error, reason_id: auth.delegation_unavailable, detail}` to anyone, session or not (`src/compose.rs:1337-1358`, `src/not_in_0_6.rs:12-30`) | relays `/v1/auth/*` to the node, body and status unchanged (`routes/auth_proxy.py:162-230`): the node's 501; 503 `identity service starting` while the node boots, 502 when it is unreachable. `/v1/auth` is on the owner's-stop allowlist, so no 423 (`middleware/held_allowlist.py:28`) | live (`src/auth/device_grant.rs:1351-1358`), as §2.1 cites: `delegate`, `approve`, `deny`, `grants` and `revoke` owner-gated (`require_owner`); `code`, `claim` and `token` are the other party's legs and take no owner session |
| `/v1/auth/attestation`, `/v1/auth/consent` | **501** `auth.attestation_unavailable` (`src/compose.rs:1359-1366`) | relayed the same way | live; no caller in this client |

The client calls `LOCAL_NODE_URL`, the node itself (`CIRISApiClient.kt`,
`listDelegations` and the four writes), so the AI assistant's relay is on the
path only where that URL is set to it. It never gets that far on a 0.6 node:
the client picks by `edition` on `GET /v1/federation/conformance` (v0.7.5 writes
`"edition": 2`, `src/conformance.rs:503`, `:674`; a 0.5.x node has no member),
never by version string (`DelegationsViewModel.offer()`, `:47-51`; the edition
is passed in at `CIRISApp.kt:1477-1479`).

* **Edition 2 and an unreadable edition send nothing** to `/v1/auth/device/*`:
  list, offer, approve, refuse and revoke all return before any request
  (`DelegationsViewModel.kt`, `offered()`, `:53`). The screen draws the
  explainer and then one line, `txt_delegations_unavailable`, and nothing else:
  `mobile.delegations_not_yet` ("isn't available on this device yet") on
  edition 2, `mobile.delegations_edition_unread` ("could not be read") when the
  edition is unknown (`DelegationsScreen.kt:248-264`). An unread edition is not
  treated as 0.5.x and is not treated as 0.6: it offers nothing. That the probe's
  first wait is drawn as "could not be read" is gap `edition-wait-drawn-as-unread`.
* Were a 501 to reach the screen, it is an answered refusal drawn by its own
  English (`mobile.delegation_unavailable`, `mobile.attestation_unavailable`),
  not as "Couldn't ...": `DelegationsViewModel.failure`, `:59-72`. The door
  means it does not; the model (§2.1) does not carry it.
* **What 62.10 changes, as CIRISServer#995 relays CC's rulings:** a grant seats
  only once the client key has voiced it (CC 2.6.1.9); the client may revoke it
  as well as the owner; `goal` becomes `delegation_purpose`; `sub_delegation`,
  depth and `constraints` have no CC member and leave the signed row (the
  server may keep enforcing constraints on the bearer). Still open on the
  server, per its 2026-12-13 comment: the grant's placement (`BindingScope`),
  a route for the client key's voice, a client revoke route, and a list of
  grants by owner (the 62.10 read is by client). **Decides: CIRISServer**, and
  for a constraint that must bind beyond the node, CIRISConstitution. Until
  then this is gap `write-pending-persist-62-10` (§2.2).
* **No 0.6 request shape is written here** for any of these routes, and none is
  to be invented: the server sends exact shapes when it adopts 62.10 (#441).
  The chain row of §2 (`delegation_depth`) is affected too: under the 62.10
  rulings depth has no member, so what an owner can be shown of a chain is a
  question for CIRISConstitution, not a field to wait for.
* #441's other caller, `SetupViewModel.requestMinorSteward` (the interim use of
  `/v1/auth/device/delegate` for a minor's steward), is not this screen's and is
  not checked here.

On a 0.5.x node the screen is unchanged.

## 4. Flow (how)

Not written, and it is the one in this area that could be. The offer→approve→
revoke round trip runs entirely on real tags:

```yaml
# candidate — needs `delegations_list` and `text_delegations_empty` tagged first
expect:
  state: populated
  count: {of: "row_delegation_*", min: 1}
  visible: [delegation_permits_title]
```

## 5. QA plan

**Platforms.** All five. The offer code is copied to the clipboard, so the copy
control (`btn_offer_copy_all`, `${testTag}_copied`) is per-platform.

**Not tested here.**
* The chain. There is no data (§3).
* That a revoke cascades. CC 4.5 says it must; the client cannot see the subtree,
  so it cannot assert it. This belongs to a node test, not a client flow, and
  saying so is better than writing a client assertion that cannot fail.

**Two correctness rules.**
* Back answers through `placedBackTarget(Screen.Delegations, …)` like every
  placed surface, so a node build never backs into a screen that is not in its
  tree. Inside the shell the screen's own arrow is not drawn (§2.1, the second
  draft) and the shell's back leaves; `onBack` is reached only outside it.
* **Request bodies are encoded, not concatenated.** `DelegationBodies` encodes
  the `delegate`/`approve`/`deny`/`revoke` bodies, so a `"` in a label, key id
  or goal can neither cause a 400 nor carry a field the owner never chose
  (`…","sub_delegation":true,…`). Owner-only, so a correctness rule and not an
  exploit (`DelegationsViewModelTest.whatTheOwnerTypedCannotAddTermsToTheGrant`).

## 6. CSD-001, folded in

CSD-001 described `Screen.Delegation`, a read-only view of the same
`DelegationsViewModel.delegations` this card manages, whose one action
navigated here; the route map (`packaging/check_csd_routes.py`) scores the pair
100% (every route CSD-001 cited, this card cites). It is one card.

The inbound half renders here: `card_delegation_inbound` and
`txt_delegation_inbound_unavailable` on the Manage pane, localized, with
`card_delegation_outbound` wrapping the grant list. `Screen.Delegation`,
`NavSurface.Delegation` and `federation/DelegationScreen.kt` do not exist, and
neither do the tags `screen_delegation`, `card_delegation_overview`,
`btn_delegation_manage_grants` and `btn_delegation_back` (this screen's back is
`btn_delegations_back`). The Family layer hub card and Moderation's "delegate
the moderate duty" link open `Screen.Delegations`.

**Upstream edit needed:** CIRISAgent's `tools/qa_runner/flows/delegation_card.yaml`
(`client: "unreleased"`, so it refuses rather than fails today) drives
`screen: Delegation`, `screen_delegation`, `card_delegation_overview` and
`btn_delegation_manage_grants`. It should open `Screen.Delegations`, press
`btn_delegation_pane_manage`, and assert `card_delegation_outbound`,
`card_delegation_inbound`, `txt_delegation_inbound_unavailable` and
`btn_delegation_refresh`. The canonical CSD-001 is CIRISAgent's; this repo
carries no copy.
