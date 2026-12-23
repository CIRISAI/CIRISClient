# CSD-131 — Requests from your nodes (sign or decide)

**CSD**: CSD-131 · **Standard**: CSD/3 (`CSD.md`); a CSD5 draft in §2.1, walked by `check_csd5_drafts.py` · **Origin**: CIRISServer#837 (owner requests); CC 3.2 (the announced owner-binding)
**Extends**: CSD-035 (Nodes — the requests sit above the node list). **No new screen** (§2).
**Reads with**: CSD-085 (a remotely claimed node, whose owner never held the pen on it), CSD-037 (the owner's devices, which sign), CSD-110 (Waiting for you in Chats, where a node's request also waits, CSD-149 §2.5)
**Sources read**: on 2026-12-21, CIRISServer v0.7.5 (`d8beb4f`; `src/owner_requests.rs`, `src/claim_remote.rs`, `src/compose.rs`), CIRISPersist v63.2.1 (the tag v0.7.5's `Cargo.lock` names; `src/federation/self_at_login.rs`, `src/federation/types.rs`, read through `gh api`), CIRISConstitution at this repo's pin (`6fb9daef`; the vendored registry says `1.0-rc24`) and this repo's `client/`
**Flow**: none yet — no screen draws this card and no client call reads a request (§2.1)

```yaml csd:stage
stage: sketched
owner: CIRISClient
```

## 1. Mission (why)

**When one of your nodes needs you to sign something, you see it, you see
exactly what it is, and you sign it or decline it from one of your own
devices. Nothing a node needs from its owner is skipped.**

A node claimed remotely, or set up with a staged owner, never had its owner's
pen on it. Three acts need that pen: accepting the roots the node accepted,
announcing the owner-binding at `federation` scope (a second binding beside the
`self` one, CC 3.2), and the `consent:community_trust` grant that lets the
node's traces be captured. Each used to be skipped with only a log line, so a
managed agent was never rooted, never resolvable to its owner, and never
shipped a trace. The node now lists what it needs; the owner's device signs it;
the node applies it. Serves **Integrity** (only the owner, or a live key of
the owner's roster, can sign) and **Transparency** (every request is shown with
what it does before anything is signed).

## 2. Surface (what)

```yaml csd:surface
surface: nodes
screen: ManageNodes
```

**No new screen: a "Requests from your nodes" section on Nodes (CSD-035),**
above the node list, drawn only when at least one owned node lists a request.
The heading a person reads says "Requests from your devices", CSD-149 §2.5's
words ("a request from one of your devices"); the card keeps its title.
One row per request: the node's name and key id, what it asks in plain words,
and Sign and Decline.

| kind | what the row says | what signing does |
|---|---|---|
| `root_acceptance` | "{node} accepts the trust root {root}. Accept it as yours too?" | the owner accepts the same roots, so the canonical treats the node as rooted |
| `announce` | "Make it known that you own {node}." | a federation-scope owner-binding beside the `self` one (CC 3.2) |
| `community_trust` | "Let {node}'s traces be captured for the commons." | the `consent:community_trust` capture grant |

**Sign is behind a ConfirmSheet with three facts:** which node, what is
signed, and that it is signed with this device's key as the node's owner. A
declined request stays listed, marked "Declined on {date}", because the node
recomputes its requests from its own rows and will ask again; declining is
saying no for now, never a hidden skip.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:owner_request
    use: display-only
    type: unconfirmed
    example: "echo-speculative · Make it known that you own echo-speculative."
    renders: "one row per request the node lists: the node's name and short key id, the kind in plain words (root acceptance / announce / capture grant), and what signing does"
    tag: "proposed:row_owner_request_*"
  - ceg: x_private:owner_request_sign
    use: emit
    type: unconfirmed
    example: "announce"
    renders: "Sign, behind the three-fact confirm (sheet_owner_request_sign): this device signs, the node applies. The notice says what landed, by kind"
    tag: "proposed:btn_owner_request_sign_*"
  - ceg: x_private:owner_request_decline
    use: emit
    type: unconfirmed
    example: "community_trust"
    renders: "Decline: nothing is signed; the row stays, marked declined, because the node will list it again"
    tag: "proposed:btn_owner_request_decline_*"
```

```yaml csd:states
populated: {tag: "proposed:owner_requests_list", renders: "the 'Requests from your devices' heading and one row per request, above the node list"}
empty:     {tag: "proposed:owner_requests_empty", renders: "nothing visible: no requests is the normal case; a zero-height marker carries the tag"}
loading:   {tag: "proposed:owner_requests_loading", renders: "nothing visible while the nodes are asked; the node list's own loading speaks"}
error:     {tag: "proposed:owner_requests_error", renders: "per node: 'Couldn't ask {node} what it needs.' with the refusal by id; a node without the route draws nothing"}
```

### 2.1 The section as a function of its inputs (a CSD5 draft)

This section writes the "Requests from your nodes" section as the three CSD/5
blocks of `FSD/CSD5.md`: what it reads, what it draws in each state, and what a
person can do there. Nothing in `client/` draws this card (the code gap
`owner-requests-not-built` below): no client call names
`/v1/self/owner-requests`, and `ManageNodesScreen.kt` draws the node list and
nothing above it (CSD-035). `check_csd5.py` ties a card to its code through the
tags its Kotlin draws, so the card cannot be gated. The blocks are under draft
fences and `packaging/check_csd5_drafts.py` walks them: every state they allow,
held to the laws a gated card is held to. A draft has no TLA+ module and no
cases. The blocks move into gated fences when the section is built and its
Kotlin file is named in the view. The surface is CSD-035's, `nodes`; every id
below is this card's own, so no instance is declared by both cards.

**What was read, and what was not.** Everything here was read from source, at
the versions in the header. Nothing was observed on a running node.

**The routes, as v0.7.5 answers them.** All three are owner-session routes on
the claim router (`src/claim_remote.rs:1983-1996`), mounted behind
`require_loopback` (`src/compose.rs:1249-1272`).

| What the section does | Route | On CIRISServer v0.7.5 |
|---|---|---|
| ask one node what it needs (`requests`) | `GET {node}/v1/self/owner-requests` | 200 `{node_key_id, requests: [{id, kind, node_key_id, owner_key_id, agent_key_id?, root_key_id?, why}]}` (`claim_remote.rs:1601-1616`; `OwnerRequest`, `owner_requests.rs:56-72`). Computed from the node's own rows on every read (`pending`, `:173-247`): `announce` while the owner-binding is not announced (`:200-210`), one `root_acceptance` per root the node accepts and the owner does not (`:211-229`), `community_trust` while no capture grant is held (`:230-245`). An unowned node lists nothing (`:176-181`). 503 `owner_requests.directory` when a read inside fails (`claim_remote.rs:1617-1621`). |
| sign one request on this device | `POST {this device}/v1/self/owner-requests/sign` `{node_key_id, requests}` | 200 with the signed bundle (`SignedOwnerRequests`, `owner_requests.rs:77-96`): the announcement as a staged federation-scope owner-binding (`:313-326`), the capture grant as a signed row (`:337-357`), and a `refused` list of `{request_id, outcome, detail}` for what this device would not sign: `wrong_node`, `not_this_owner` (`:293-311`), `sign_failed` (every `root_acceptance`, `:331-336`), `unknown_kind` (`:358-362`). Nothing is stored here ("without sending anything", `claim_remote.rs:1633-1634`). Refused whole: 400 `owner_requests.bad_request` (`:1653-1662`), 503 `owner_requests.no_identity` (`:1671-1678`), 500 `owner_requests.signer_unavailable` (`:1679-1685`), 503 `owner_requests.directory` (`:1695-1700`). |
| apply it on the node | `POST {node}/v1/self/owner-requests/apply` (the body is what sign returned) | 200 `{node_key_id, owner_key_id, outcomes: [{request_id, outcome, detail}]}`, each `applied` (with the row's id) or `refused` with a sentence (`owner_requests.rs:428-507`). Refused whole: 400 `owner_requests.wrong_node`, 409 `owner_requests.unowned`, 403 `owner_requests.not_the_owner`, 503 `owner_requests.directory` (`:136-158`, `:402-425`), 400 `owner_requests.bad_request` (`claim_remote.rs:1715-1724`). |
| every route, before the handler | | 403 `auth.loopback_only` from any address but the node's own (`src/auth/loopback.rs:44-57`). 401, 403 or 503 `{error}` with **no reason id** from the owner gate: no bearer or an invalid session (401), a session that is not the owner's (403), or the session store unreadable (503 `"store: ..."`) (`claim_remote.rs:427-429`, `:435-464`). The sign route also answers a delegated session 403 `{error: "delegation_denied", ...}`, again with no reason id (`require_verb`, `:1642-1652`; `src/auth/gate.rs:251-261`). |
| decline | none | No route. Declining is this device's own mark; nothing is sent (§2). |

* **One node at a time.** The section reads each owned node's requests, and
  the model checks one node and one request (`per:` instances are checked for
  one). Which nodes the section asks is not modelled: on v0.7.5 only this
  device's own node answers, and every other node refuses `auth.loopback_only`,
  which the block draws as that node's refusal by id, as §2's error state
  says. Who decides how a remote node is reached: CIRISPersist#1140 (§2.3,
  question 1).
* **Four answers.** `listed`: the node's list, maybe empty. `refused`: a
  refusal with its reason id. `declined`: a sentence with no reason id, the
  owner gate's 401, 403 and 503 (CSD-016's word for it). `not_served`: a 404 with
  no reason id, a node without the route, which §2 says draws nothing. Both
  `refused` and `declined` draw §2's error line with the node's sentence.
* **Sign is one press and two calls.** The client asks this device to sign
  (`/sign`, here) and gives what it returns to the node (`/apply`, there). The
  model holds them as one write, because a write is sent at a press and no
  write is issued from another's answer (`FSD/CSD5.md` §4, L12). Its row is
  the row `/apply` puts on the node, which is what the person confirms. Its
  outcomes: applied, in two kinds (`answers:`): `applied` (apply's outcome for
  the request is `applied`) and `not_applied` (both hops answered 200, but the
  request is in sign's `refused` list or apply's outcome for it is `refused`:
  an outcome word and a sentence, never a reason id, so it is not drawn as a
  refusal); refused (a whole refusal on either hop, by its reason id; the
  owner gate's sentence-only 401, 403 and 503 land here too, drawn by the
  sentence, 2.3 question 4); unknown (no answer from either hop). Writes
  carry no `via:`: no client call makes them.
* **The rows the two signable kinds put down,** read from source.
  `announce`: a `delegates_to` of the ownership family, dimension
  `ownership:responsible_party:node:v1` (CIRISPersist v63.2.1
  `src/federation/types.rs:481-485`), owner to node, `infra:*` scopes only, at
  `federation` (`stage_owner_binding`, `claim_remote.rs:1437-1456`, called at
  `owner_requests.rs:313-318`). `community_trust`: a `scores` row on
  `consent:community_trust`, about the node, its subjects the node, the owner
  and the AI assistant's key, at `federation`
  (`federation_delivery.rs:313-341`). A `delegates_to` is an `authorize` and a
  `scores` an `attest`. Both are entered on Nodes, which lists every node and
  reads no circle, so `entered_at: self`; both are placed at `federation`, so
  both widen and CC's cells confirm them (`csd:model` below). That is §2's
  ConfirmSheet, with its three facts as the sheet's three fact slots.
* **A `root_acceptance` has no Sign here.** v0.7.5 refuses to sign one from a
  request, every time (`owner_requests.rs:327-336`: "the owner accepts it on a
  node that holds their key"). A Sign that can only be refused is not drawn;
  the row draws the node's sentence and Decline. §2 gives it a Sign; §2.2
  holds that write as a draft, and §2.3 says what differs.
* **Decline.** Nothing is sent. The row stays, marked declined, because the
  node lists it again on every read (§2). The mark is this device's
  (`declined_here`), and it outlives a re-read. Sign stays on a declined row:
  §2 calls declining "saying no for now".
* **What the last Sign came to** is drawn under the section by kind:
  announced, capture granted, not applied (the outcome word and the node's
  sentence), the refusal, or that no answer came. The row
  leaves on the re-read when the node no longer lists it.

```yaml csd:model
# Announcing: the owner-binding at federation. `confirm` is the cell's boolean; its `when` is `if_widens`, and the
# row is placed at federation from a surface entered at self. The cell's count names a cosigned act only for a group
# at affiliations; a person's node is neither.
- act: 'ownership:{relation}:{target_kind}:{version} authorize'
  roles: 'owner'
  policy: 'cosigned'
  confirm: 'true'
# The capture grant. Its `when` is `if_widens`; it is placed at federation.
- act: 'consent:community_trust attest'
  roles: 'owner'
  policy: 'selfAct'
  confirm: 'true'
# The owner's root acceptance, written at `self` where the owner's pen is (src/mesh_genesis.rs:107-131). Its `when`
# is `if_widens`, so at self it is one step. Not a write of the walked blocks (2.2).
- act: 'trust:{job}:{version} authorize'
  roles: 'self'
  policy: 'selfAct'
  confirm: 'true'
```

```yaml csd:code_gaps
- id: owner-requests-not-built
  card: 'a "Requests from your nodes" section above the node list on Nodes: it reads what an owned node needs its owner to sign (GET /v1/self/owner-requests), draws one row per request, signs one on this device (POST /v1/self/owner-requests/sign) and gives it to the node (POST /v1/self/owner-requests/apply) from a three-fact ConfirmSheet, and keeps a declined row marked'
  code: 'no client call names /v1/self/owner-requests and no composable draws the section: ManageNodesScreen.kt draws the node list only (CSD-035). So the draft''s read `requests` is `via: none` and carries `kind = not_served` for a node without the route, and its two writes name no call'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'v1/self/owner-requests'
  blocked_on: 'for a node other than this device''s own: CIRISServer serves the three routes on loopback only (src/compose.rs:1249-1272), and mesh delivery to the owner''s devices is CIRISPersist#1140'
```

```yaml csd5-draft:inputs
# The section ends where it has nothing to press: the read failed, was refused or was not served, the node lists
# nothing, or the one request is a root acceptance (no Sign, 2.1) already declined. It is a section of Nodes, which
# asks nothing by itself and has no Refresh (CSD-035 section 2.1); the way on is Nodes' own controls.
terminal: "requests = failed or (requests = ok and not has_rows) or (has_rows and requests.asks = root_acceptance and declined_here)"
terminal_why: "CSD-131 section 2: the requests are a section of Nodes (CSD-035), drawn only when a node lists one; Nodes asks nothing by itself and has no Refresh (CSD-035 section 2.1), so with nothing to sign or decline the section offers nothing"
local:
  # This device's mark on a request the person declined (section 2). Nothing is sent. It outlives a re-read, because
  # the node lists the request again on every read.
  declined_here: {type: bool}
  # What the last Sign came to. `announced` and `capture_granted`: the node's outcome for the request was `applied`.
  # `not_applied`: both hops answered 200 and the request was in sign's `refused` list (wrong_node, not_this_owner,
  # sign_failed, unknown_kind; src/owner_requests.rs:292-362) or apply's outcome for it was `refused`
  # (:428-491): an outcome word and a sentence, no reason id. `refused`: a whole refusal on either hop, by its
  # reason id. `failed`: no answer.
  said: {type: enum, values: [none, announced, capture_granted, not_applied, refused, failed], keyed_on: reason_id}
reads:
  # GET {node}/v1/self/owner-requests (CIRISServer v0.7.5 src/claim_remote.rs:1601-1623, routed at :1985-1988).
  # Read from source. No client call makes it.
  #   listed: 200 {node_key_id, requests: [...]}, maybe empty; an unowned node lists nothing
  #     (src/owner_requests.rs:173-247, :176-181).
  #   refused: 503 owner_requests.directory (claim_remote.rs:1617-1621); 403 auth.loopback_only from any address but
  #     the node's own (src/auth/loopback.rs:44-57; mounted at src/compose.rs:1249-1272), which every node but this
  #     device's own answers.
  #   declined: 401, 403 or 503 {error} with no reason id from the owner gate (claim_remote.rs:427-429, :435-464).
  #   not_served: a 404 with no reason id, a node without the route. §2 draws nothing for it.
  requests:
    via: none
    gap: owner-requests-not-built
    of: []
    carries:
      kind: {type: enum, values: [listed, refused, declined, not_served], keyed_on: reason_id}
      # At least one request is listed.
      any:  {type: bool, facet: data}
      # This request's kind: the three v0.7.5 lists (src/owner_requests.rs:46-52).
      asks: {type: enum, values: [announce, root_acceptance, community_trust]}
    where:
      # Only a list holds requests.
      - "requests.kind = listed or not requests.any"
      # A request's kind is a request's: with none, it is at rest.
      - "requests.any or requests.asks = announce"
writes:
  # One press, two calls: POST {this device}/v1/self/owner-requests/sign {node_key_id, requests: [this one]}, then
  # POST {node}/v1/self/owner-requests/apply with what sign returned (2.1). The row is what apply puts on the node:
  # a delegates_to of the ownership family (ownership:responsible_party:node:v1), owner to node, at federation
  # (src/owner_requests.rs:313-318, src/claim_remote.rs:1437-1456, applied at owner_requests.rs:428-455).
  # The two kinds of a 200 (`answers:`): `applied`, or `not_applied` (the per-request outcome word, 2.1).
  sign_announce: {sends: [], row: {family: "ownership:{relation}:{target_kind}:{version}", verb: authorize, scope: federation}, entered_at: self, confirm: true, observed_by: requests, answers: [applied, not_applied]}
  # The same two calls. The row: a scores row on consent:community_trust about the node, at federation
  # (src/owner_requests.rs:337-357, src/federation_delivery.rs:313-341, applied at owner_requests.rs:456-491).
  sign_capture:  {sends: [], row: {family: "consent:community_trust", verb: attest, scope: federation}, entered_at: self, confirm: true, observed_by: requests, answers: [applied, not_applied]}
defs:
  listed:   "requests = ok and requests.kind = listed"
  has_rows: "listed and requests.any"
```

```yaml csd5-draft:view
kotlin: []
instances:
  # The section's state. §2 draws nothing while the nodes are asked, nothing when no request is listed, and nothing
  # for a node without the route; each carries its tag on a zero-height marker. `refused` draws "Couldn't ask {node}
  # what it needs." with the node's sentence: by its reason id, or the sentence alone where the node sent none.
  - id: owner_requests
    primitive: StateBlock
    of: requests
    states:
      idle:             "requests = idle"
      loading:          "requests = pending"
      error:            "requests = failed"
      refused:          "requests = ok and requests.kind in [refused, declined]"
      not_on_this_node: "requests = ok and requests.kind = not_served"
      empty:            "listed and not requests.any"
      populated:        has_rows
  - {id: owner_request, primitive: ItemRow, of: requests, per: request, present: has_rows}
  # The node's name and its short key id.
  - {id: owner_request_node, primitive: FieldRow, of: requests, per: request, present: has_rows}
  # What it asks, in plain words by kind (§2's table), and the node's own sentence (`why`).
  - {id: owner_request_what, primitive: FieldRow, of: requests, per: request, present: has_rows}
  # "Declined on {date}": this device's mark.
  - {id: owner_request_declined, primitive: FieldRow, per: request, present: "has_rows and declined_here"}
  # What the last Sign came to.
  - {id: owner_request_announced, primitive: FieldRow, present: "said = announced"}
  - {id: owner_request_capture_granted, primitive: FieldRow, present: "said = capture_granted"}
  - {id: owner_request_not_applied, primitive: FieldRow, present: "said = not_applied"}
  - {id: owner_request_refusal, primitive: FieldRow, present: "said = refused"}
  - {id: owner_request_unknown, primitive: FieldRow, present: "said = failed"}
  # §2's confirm, one per signable kind. Its three facts are the sheet's slots: which node, what is signed, and that
  # this device's key signs it as the node's owner.
  - id: owner_request_sign_announce
    primitive: ConfirmSheet
    while: "has_rows and requests.asks = announce"
    shows: []
    confirm:
      - issue: sign_announce
        on_ok:
          applied:     [{set: {said: announced}}, {ask: requests}]
          not_applied: [{set: {said: not_applied}}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed}}, {ask: requests}]
  - id: owner_request_sign_capture
    primitive: ConfirmSheet
    while: "has_rows and requests.asks = community_trust"
    shows: []
    confirm:
      - issue: sign_capture
        on_ok:
          applied:     [{set: {said: capture_granted}}, {ask: requests}]
          not_applied: [{set: {said: not_applied}}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed}}, {ask: requests}]
```

```yaml csd5-draft:acts
acts:
  # The section's first ask, written as a press as CSD-035's `entry` is; it is not a control. When the built section
  # asks (Nodes itself asks nothing, CSD-035 section 2.1) is not ruled.
  - {id: owner_requests_load, present: "requests = idle", effect: [{ask: requests}]}
  # Sign, on a row of a kind this device can sign (2.1). It opens that kind's confirm.
  - {id: owner_request_sign_announce_open, per: request, present: "has_rows and requests.asks = announce", effect: [{set: {said: none}}, {open: owner_request_sign_announce}]}
  - {id: owner_request_sign_capture_open, per: request, present: "has_rows and requests.asks = community_trust", effect: [{set: {said: none}}, {open: owner_request_sign_capture}]}
  # Decline: nothing is sent and the row stays, marked.
  - {id: owner_request_decline, per: request, present: "has_rows and not declined_here", effect: [{set: {declined_here: true, said: none}}]}
```

### 2.2 What the walked blocks leave out

The fence below is a plain draft: no check reads it.

```yaml csd5-draft
# Sign on a root acceptance (section 2's table gives every kind a Sign). Left out because CIRISServer v0.7.5 refuses
# to sign one from a request, every time (src/owner_requests.rs:327-336), so the write has no row a route puts down.
# What moves it in: CIRISServer signing a `root_acceptance` on /sign (the edition-2 `trust:accepts` edge), and apply
# then admitting it (owner_requests.rs:470-476 already shapes one). The row below is the one the owner's acceptance
# is where the pen is: `trust:accepts:v1`, written at `self` (src/mesh_genesis.rs:107-131, `BindingScope::SelfScope`).
# At `self`, entered at `self`, CC's cell does not confirm it (`if_widens`), so it is one step and section 2's
# ConfirmSheet would not stand in front of it. Which scope a request-signed acceptance is placed at is CIRISServer's
# to say when it signs one (2.3, question 2). `said` would gain `root_accepted` with it.
writes:
  sign_root: {sends: [], row: {family: "trust:{job}:{version}", verb: authorize, scope: self}, entered_at: self, confirm: false, observed_by: requests, answers: [applied, not_applied]}
acts:
  - id: owner_request_sign_root
    per: request
    present: "has_rows and requests.asks = root_acceptance"
    effect:
      - issue: sign_root
        on_ok:
          applied:     [{set: {said: root_accepted}}, {ask: requests}]
          not_applied: [{set: {said: not_applied}}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed}}, {ask: requests}]
```

Also left out, each with why:

* **Which nodes are asked, and more than one at once.** The model checks one
  node. §2 asks every owned node; CSD-035's list names owned nodes by key id
  from this device's own node (`GET /v1/setup/owned-nodes`), with no address,
  and v0.7.5 answers the three routes on loopback only (2.1). How the owner's
  device reaches a remote node's requests is open (2.3, question 1).
* **Where the decline mark is kept, and its date.** §2 draws "Declined on
  {date}". No route records a decline; the mark is this device's, and the
  model holds it for as long as the section is in view. Whether it survives a
  restart, and on which store, is not ruled (2.3, question 3).
* **Waiting for you.** CSD-149 §2.5 lists a request from one of your devices
  in Chats' Waiting for you as well; CSD-110 draws that section, and answering
  there is the same act on this card.
* **A kind this app does not know.** v0.7.5 lists three kinds; §6 names a
  fourth as the server's next. The model has the three; how a fourth is drawn
  is not ruled.
* **The refusal words.** A refusal with a reason id is drawn by its id: the
  English bundle has all eight `owner_requests.*` keys (two of them,
  `no_identity` and `unowned`, are the server's own sentences as it sends
  them, lowercase). A per-request outcome (`wrong_node`,
  `not_this_owner`, `sign_failed`, `unknown_kind`, `refused`) is a word and a
  sentence, not a reason id, and the owner gate's 401 and 403 carry a
  sentence only. How those are drawn is the node's sentence for now (2.3,
  question 4).

### 2.3 Where this section and section 2 differ, and the open questions

1. **Reaching a node that is not this device.** §2 and §4 have this device
   read another node's requests and give it what was signed. On v0.7.5 every
   other node refuses both with 403 `auth.loopback_only` (2.1), so today the
   section can only ever list this device's own node's requests, and §4's flow
   (two nodes, D and N) cannot run from the app. Who decides: CIRISServer (an
   owner route off loopback) and CIRISPersist#1140 (mesh delivery to the
   owner's devices), as §3 says.
2. **A root acceptance has no Sign in the draft** (2.1, 2.2). §2's table is
   left as written. Who decides: CIRISServer, which today asks the owner to
   accept the root "on a node that holds their key" and offers no route here
   that does it.
3. **Where a decline is kept.** Who decides: this card's owner, CIRISClient
   (the client lead), when the section is built.
4. **Refusals that carry no reason id** (the owner gate, and each
   per-request outcome). Who decides: CIRISServer, whether to give them ids;
   until then the section draws the node's sentence.

## 3. Contracts (who)

Three hops: the node lists, the owner's device signs, the node applies.
Today the CIRIS manager carries the bundle between them; delivery over the mesh
to the owner's devices comes with CIRISPersist#1140 (persist v61).

| value | endpoint | owner | state |
|---|---|---|---|
| what a node needs | `GET {node}/v1/self/owner-requests` | CIRISServer (`src/owner_requests.rs`, CIRISServer#837) | **unconfirmed, unreleased.** Kinds `announce`, `root_acceptance`, `community_trust`; computed from the node's own rows on every read, so there is no stored queue |
| sign them | `POST {this device}/v1/self/owner-requests/sign` | CIRISServer#837 | **unconfirmed, unreleased.** Signs only for the node named, only for that node's owner, only these kinds; refuses per item |
| apply them | `POST {node}/v1/self/owner-requests/apply` | CIRISServer#837 | **unconfirmed, unreleased.** The signer must be `owner_of(node)` or a live roster key of it; each row is checked by kind, type, dimension and subject and admitted through persist's own doors |
| refusals | the eight ids #837 adds | CIRISServer#837 | **unconfirmed** — listed as server localization debt; rendered by id |
| reaching a remote node | the owned node's address | CIRISServer · CIRISPersist | **blocked_by: CIRISPersist#1140** for mesh delivery; until then a node the owner's device cannot reach directly is signed for through the manager |

**What CIRISServer v0.7.5 serves (read from source, 2026-12-21).** The rows
above are kept as first written; this paragraph corrects their state. All
three routes are served (`python/ciris_server/routes.tsv`; routed at
`src/claim_remote.rs:1983-1996`), and `src/owner_requests.rs` is in v0.5.255
too, so they are not unreleased. The bodies are transcribed in §2.1. Two facts
change what the section can do today. **All three answer only on the node's
own loopback address**: the router is mounted behind `require_loopback`
(`src/compose.rs:1249-1272`), which answers any other caller 403
`auth.loopback_only` (`src/auth/loopback.rs:44-57`). So this device can ask
its own node, and no other node, which is the reach row's blocker as the
server has it. **A `root_acceptance` cannot be signed from a request**: the
sign route refuses it every time with the outcome `sign_failed`
(`src/owner_requests.rs:327-336`). Seven of the eight refusal ids are sent
(`owner_requests.bad_request`, `.directory`, `.no_identity`,
`.signer_unavailable`, `.wrong_node`, `.unowned`, `.not_the_owner`); the
English bundle holds all eight under `owner_requests`, and `proof_refused` is
sent by no v0.7.5 line.

## 4. Flow (how)

Two nodes: the owner's device D and a remotely claimed node N.

1. N lists `announce`, `root_acceptance` and `community_trust` (`GET N/v1/self/owner-requests`).
2. On D, Nodes shows three rows under "Requests from your devices".
3. Sign `announce` → `sheet_owner_request_sign` → confirm. D signs; N applies; the row leaves on the re-read.
4. Decline `community_trust`. The row stays, marked declined; N still lists it.
5. After all are signed, N lists nothing and the section is not drawn.

## 5. QA plan

`commonTest`: one row per listed request, labelled by kind; Sign sends the
node's own requests to this device's sign and the result to the node's apply,
never anything built by the client; a decline signs nothing and keeps the row;
a bare 404 draws nothing; a refusal renders by id. `desktopTest` wire test over
two sockets (node, device).

## 6. Delta — card vs API vs CC

* **Request and bundle bodies** are transcribed from CIRISServer v0.7.5 in
  §2.1, which serves all three routes on loopback only. The `csd:shows` fields
  stay `unconfirmed`: they are `x_private:` and no flow has observed them.
* **Mesh delivery** (CIRISPersist#1140): without it the owner's device reaches
  the node directly or through the manager.
* **A fourth kind**, re-signing the node's own provisional replication grant,
  is next on the server's list.
