# CSD-032 — This node's federation identity (the Identity tile)

**CSD**: CSD-032 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the route map
**Covers**: `Screen.NetworkIdentity` (`ui/screens/federation/NetworkIdentityScreen.kt` + `viewmodels/NetworkIdentityViewModel.kt`)
**Reads with**: CSD-051 (the Network hub that opens it), CSD-036 (This node › Network, which shows the same signer key as an operator fact)
**Flow**: `testing/flows/drafts/csd-032-network-identity.yaml` (floor `unreleased`)

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can read the key this node signs the federation with, how many
peers it holds and how many of them are canonical, and get this node's own
code to hand to someone else — and can tell a measured zero from a zero the
node could not measure.**

Serves **Transparency** (CC 3.1.9: a node's operating facts are published as a
record, not inferred) and **CC 5.4.6**: the node code is a *node*'s reachability,
and a node code is not a person's contact code (`contacts.unresolvable`, CSD-104). The card says which it is showing.

## 2. Surface (what)

```yaml csd:surface
surface: null
screen: NetworkIdentity
flow_only: true
entry: More, this device (CSD-149 §2.7) → the Network hub, the row labelled Global Commons (CSD-051) → the Identity tile (`NetworkTile.IDENTITY`, CIRISApp.kt `Screen.LayerGlobalCommons` arm). The old grid of circles and tabs is deleted (`ShellDestination.kt`, CIRISClient#547 phase 2), so the screen is drawn only inside the shell
```

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:signer_key_id
    use: display-only
    type: string
    example: "ciris-node-4a19c2"
    renders: "the header's key, in mono, shortened (first 8 … last 6) with a '?' that opens the full key and a copy control (btn_copy_signer_key). When this node names an owner (GET /v1/setup/owned-nodes → owner) the header's first key is the owner's fed-ID, labelled 'Your fed-ID', and this node's key is the second line, labelled 'This device'; with no owner named it is this node's key, labelled 'Signer key'"
    tag: text_signer_key_id
  - ceg: x_private:peer_count_total
    use: display-only
    type: int
    example: 7
    renders: "Peers total: 7 — or '—' when the node did not send the counts (a caller that is not its operator) or says it did not measure them (peer_counts_standing mesh_not_running): a zero the node says it did not measure is not drawn as 0. Under store_unavailable the total is still a reading, and is drawn"
    tag: text_peer_count_total
  - ceg: x_private:peer_count_canonical
    use: display-only
    type: int
    example: 2
    renders: "Canonical: 2 — drawn only when peer_counts_standing is measured; '—' otherwise"
    tag: text_peer_count_canonical
  - ceg: x_private:federation_capability
    use: display-only
    type: "list[string]"
    example: ["sas", "fetch_content"]
    renders: "one chip per capability the node declares: the capabilities whose route this build mounts (CIRISServer v0.7.5 src/federation_surface.rs:38-54)"
    tag: chip_capability_sas
  - ceg: x_private:node_code
    use: display-only
    type: string
    example: "CIRIS-V4-…"
    renders: "THIS node's code, from the node itself, with a copy control — the key it signs with above, not the AI assistant's. On v62 the code is CIRIS-V4-… (version 0x04): the composite key's thumbprint, the transport identity and up to 8 ordered hints (CC rc22 `3004759`; a `ble` hint names no device); no code of the earlier form (V1) converts to it (CC 2.6.8, CC 7f0cc76). A v0.7.5 node sends the V4 code as `contact_code` while its mesh runs and the V1 claim handle as `code` (section 2.2, gap code-and-its-uses)"
    tag: text_my_node_code
```

**Two hosts, one card, said on the card.** The signer key, counts, capabilities
and node code come from the NODE (`LOCAL_NODE_URL`). The Federation ID
aggregate card comes from the AI ASSISTANT (`/v1/system/peers/federation-identity`); on
a bare node that route does not exist and the card says so
(`federation_id_card_not_on_this_node`) instead of sitting in "initializing"
forever.

```yaml csd:states
populated: {tag: card_identity_header, renders: "the header with this node's key (and the owner's fed-ID when the node names one), the counts, the capabilities, then this node's code and the Federation ID block"}
empty:     {tag: text_peer_count_total, renders: "not a whole-card state: a node always has a signer key; 'Peers total: 0' with peer_counts_standing = measured is a real zero"}
loading:   {tag: state_network_identity_identity__loading, renders: "'Loading…' above the header of dashes while the identity read is out. The code's card and the Federation ID each say so for their own read"}
error:     {tag: federation_identity_error, renders: "'Couldn't read this' in place of the header, stats and capabilities. NOT the dismissable banner over a header of dashes. A 404 is this too: every node serves the route"}
unknown:   {tag: state_network_identity_identity__unknown, renders: "'This device can't read its own key yet.' above the header: the node answered and could not read its own key (signer_key_id null: no mesh runs)"}
```

### 2.1 The screen as a function of its inputs (CSD/5)

What is modelled is `NetworkIdentityScreen.kt`, the screen the hub's Identity
tile opens. The hub and its tile are CSD-051's. The Federation ID card inside
this screen is `FederationIdCard.kt`, a component the hub (CSD-051) and Network
ops (CSD-036) draw too; here it is the populated and unknown bodies of one
block, and what is inside it is not followed, as on those cards.

Four reads, no write. When the screen is composed the view model asks, one
after the other, whatever the one before came to (`NetworkIdentityViewModel.refresh`):

1. `GET /v1/federation/identity` of the node this device runs (`LOCAL_NODE_URL`);
2. `GET /v1/federation/node-code` of the same node;
3. `GET /v1/system/peers/federation-identity`, the AI assistant's identity aggregate;
4. `GET /v1/setup/owned-nodes` of the node, for the owner it names.

Refresh asks all four again. What each can answer is CIRISServer v0.7.5's and
CIRISAgent v3.0.13's, **read from source** and cited in the comments; none of
it was observed on a node for this card.

**The screen does not read `mode`.** On a device whose probed mode is a node
the client answers the aggregate read itself, before any request
(`getFederationIdentityAggregate`, `nodeSkip` → `RouteNotOnThisHost`); on a
device with an AI assistant the node passes the request to it. A device with no
AI assistant is in the model as the aggregate's `not_here` answer, not as a
context, as CSD-016 has it. (A `where:` cannot tie an answer to a context
value, so a model that read `mode` could not keep `not_here` to the node.)

```yaml csd:inputs
local:
  # The header's "?" opens the full key (IdentityHeaderCard, `remember`): it lives while
  # the header holds a key.
  expanded: {type: bool, lives_while: has_key}
reads:
  # GET /v1/federation/identity on the node (CIRISServer v0.7.5, src/federation_surface.rs:103-115 mounts it with no
  # session gate, merged at src/compose.rs:1533; getFederationIdentity at LOCAL_NODE_URL with the session's bearer,
  # CIRISApiClient.kt:1719-1737). The handler always answers 200 {data: {signer_key_id, crate_version, server_version,
  # capabilities, keys_in_use}} (:117-158); nothing in it refuses.
  #   key:    signer_key_id is a string: this node's key, or the running mesh's when the node key cannot be read
  #           (:131-141). It is null only when neither can be had, which is when no mesh runs (:134-138).
  #   counts: the peer counts and their standing are sent to the node's operator only (:150-157): a loopback caller
  #           or an owner session (src/auth/operator_gate.rs:23-32). This device asks its own node on loopback, so it
  #           is the operator unless LOCAL_NODE_URL names another host and the session is not its owner's
  #           (`withheld`: no count member). The standing is the node's word (:56-61, :163-181):
  #             measured           both counts were read;
  #             store_unavailable  the canonical records could not be read: the total is a reading, the canonical
  #                                count is not (:60, :176-179);
  #             mesh_not_running   no mesh runs: neither count is a reading (:164-166).
  #   caps:   the answer lists at least one capability (:38-54: those whose route this build mounts).
  # `failed`: no answer, a body that does not decode, and any non-2xx; the client throws on each and ReadFailure.of
  # sorts it. The route is served on every v0.7.5 node, so a 404 is a read that failed (PageRead.servedEverywhere).
  identity:
    via: {verb: GET, path: /v1/federation/identity}
    of: []
    carries:
      key:    {type: bool, facet: data}
      counts: {type: enum, values: [measured, store_unavailable, mesh_not_running, withheld]}
      caps:   {type: bool, facet: data}
    where:
      # No key means no mesh (:134-138), so the operator's standing is mesh_not_running (:164-166).
      - "identity.key or identity.counts in [mesh_not_running, withheld]"
  # GET /v1/federation/node-code on the node (CIRISServer v0.7.5, src/federation_nodecode.rs:117-123, merged at
  # src/compose.rs:1480-1482; getNodeCode(LOCAL_NODE_URL), CIRISApiClient.kt:4266-4282). Unauthenticated, and built once
  # at boot (compose.rs:844-846: a node that cannot build it does not start), so the answer is always 200 {code,
  # qr_payload, key_id, alias_hint} with, per request, contact_code and contact_qr_payload (the CIRIS-V4 code while the
  # mesh runs) or contact_code null and contact_code_unavailable naming why (:87-112). Which of the two the screen
  # draws changes no control, so it is not carried (gap code-and-its-uses says what it changes).
  # `failed`: no answer, a 5xx, a body that does not decode.
  code:
    via: {verb: GET, path: /v1/federation/node-code}
    of: []
  # GET /v1/system/peers/federation-identity (CIRISAgent v3.0.13, routes/system/peers.py:194-239; require_observer,
  # so any signed-in session). The app asks its own host, which passes every route it does not serve to its AI
  # assistant (CIRISServer v0.7.5, src/compose.rs:1612-1626).
  #   held:         200 {data: {aggregate, node_code_key_id, node_code_pubkey_ed25519_base64}} (:233-239).
  #   initializing: 503 {error: FEDERATION_IDENTITY_UNAVAILABLE, detail} when persist's aggregate cannot be had, for
  #                 any reason (:211-227). The client reads it as null (getFederationIdentityAggregate).
  #   refused:      the owner's stop, 423 {detail: {kind: stopped_by_owner, message, since}}, to a caller with a
  #                 valid session (middleware/held_allowlist.py:66-82). `kind` is the id.
  #   declined:     401 {detail: "Missing authorization header" | "Invalid session token"} (dependencies/auth.py:174,
  #                 :338): a sentence and no id.
  #   limited:      the rate limiter's 429 {detail, error: rate_limit_exceeded, retry_after}
  #                 (middleware/rate_limiter.py:300-316).
  #   not_here:     a bare 404: a node with no AI assistant mounts no fallback, so the path is no route there
  #                 (compose.rs:1619-1626). On a device whose probed mode is a node the client does not send the
  #                 request and answers so itself (`nodeSkip`, CIRISApiClient.kt:300-306, :3694-3697).
  # `failed`: no answer, the node's 502 when its AI assistant does not answer (src/proxy.rs), a body that does not
  # decode.
  aggregate:
    via: {verb: GET, path: /v1/system/peers/federation-identity}
    of: []
    carries:
      kind: {type: enum, values: [held, initializing, refused, declined, limited, not_here], keyed_on: kind, served_by: agent}
  # GET /v1/setup/owned-nodes on the node (CIRISServer v0.7.5, src/auth/bootstrap.rs:1865-1867, behind
  # require_loopback, src/auth/loopback.rs:44-57; getOwnedNodes(LOCAL_NODE_URL), CIRISApiClient.kt:4290-4306).
  #   claimed:   200 {owner: "<the owner's fed-ID key id>", nodes} (:1753-1771, owner from is_steward_bound, :1700).
  #   unclaimed: 200 {owner: null, nodes: []}.
  #   refused:   403 {error, reason_id: auth.loopback_only} to a caller off the node's host (loopback.rs:51-55,
  #              refusal.rs:43). `reason_id` is the id.
  # `failed`: no answer, a 5xx, a body that does not decode.
  owner:
    via: {verb: GET, path: /v1/setup/owned-nodes}
    of: []
    carries:
      kind: {type: enum, values: [claimed, unclaimed, refused], keyed_on: reason_id}
defs:
  busy:    "identity = pending or code = pending or aggregate = pending or owner = pending"
  claimed: "owner = ok and owner.kind = claimed"
  # The header holds a key: this node's, or the owner's fed-ID the node names.
  has_key: "identity = ok and (identity.key or claimed)"
  # The header, the counts and the capabilities stand in every state but a failed identity read.
  framed:  "identity != failed"
```

```yaml csd:view
flow: network_identity
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkIdentityScreen.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/FederationIdCard.kt
instances:
  # The page: the scroll column that holds everything below.
  - {id: page, primitive: CardShell, was: screen_federation_identity}
  # What the identity read came to. `unknown` is the node saying it has no key it can read.
  - id: identity
    primitive: StateBlock
    of: identity
    states:
      idle:      "identity = idle"
      loading:   "identity = pending"
      error:     "identity = failed"
      unknown:   "identity = ok and not identity.key"
      populated: "identity = ok and identity.key"
    was:
      error: [federation_identity_error, federation_identity_not_on_this_node]
    was_why: "ReadFailureBlock has a second tag, for a route the device does not serve. Every node serves this one (compose.rs:1533), so a 404 is a read that failed (PageRead.servedEverywhere) and the second tag is never drawn"
  # The header (IdentityHeaderCard).
  - {id: header, primitive: CardShell, present: framed, was: card_identity_header}
  # The first key, shortened. Its value is the owner's fed-ID when the node names one, else this node's key, else the
  # not-read dash: never a default, so the row is not bound to a read (as CSD-051's key); the block above is.
  - {id: key_short, primitive: FieldRow, present: framed, was: text_signer_key_id_short}
  # The same key in full, while the "?" holds it open.
  - {id: key_full, primitive: FieldRow, of: identity, present: "has_key and expanded", was: text_signer_key_id}
  # This node's own key as the second line, when the first is the owner's fed-ID.
  - {id: node_key, primitive: FieldRow, of: identity, present: "identity = ok and identity.key and claimed", was: text_node_key_id}
  # The counts row (StatsRow): the Edge crate version, then the two counts. A count shows a number only when
  # the node sent one it measured (L4); otherwise the chip draws the not-read dash, never a zero.
  - {id: stats, primitive: CardShell, present: framed, was: row_identity_stats}
  - {id: crate, primitive: FieldRow, present: framed, was: text_crate_version}
  - {id: peers_total, primitive: Metric, of: identity, present: framed, shown: "identity = ok and identity.counts in [measured, store_unavailable]", was: text_peer_count_total}
  - {id: peers_canonical, primitive: Metric, of: identity, present: framed, shown: "identity = ok and identity.counts = measured", was: text_peer_count_canonical}
  # The capabilities (CapabilitiesCard): one chip per capability the node listed.
  - {id: capabilities, primitive: CardShell, present: framed, was: card_identity_capabilities}
  - {id: capability, primitive: Chip, of: identity, per: capability, present: "identity = ok and identity.caps", was: "chip_capability_$cap"}
  # This device's code (NodeCodeCard): the card, the code's own block, the code and its QR.
  - {id: code_card, primitive: CardShell, was: card_node_code}
  - id: code_read
    primitive: StateBlock
    of: code
    states:
      idle:      "code = idle"
      loading:   "code = pending"
      error:     "code = failed"
      populated: "code = ok"
    was: {error: [network_identity_code_error, network_identity_code_not_on_this_node]}
    was_why: "the same: every node serves GET /v1/federation/node-code, so the second tag ReadFailureBlock makes is never drawn"
  # The code: the node's, or the not-read dash, never a default (as key_short).
  - {id: code, primitive: FieldRow, was: text_my_node_code}
  # A real symbol of the QR payload the node sent with the code that is drawn (NodeCodeShareResponse.shareQrPayload). The
  # primitive says in its place, in words, when a payload is too long for a symbol; how long it is, is not modelled.
  - {id: code_qr, primitive: QrCode, of: code, present: "code = ok", was: qr_network_identity_code_qr_too_long}
  # The AI assistant's identity aggregate (FederationIdBlock, ui/components/FederationIdCard.kt). `unknown` is its 503:
  # it could not have its aggregate; the card says "Identity initializing…" then, and in no other state.
  - id: federation_id
    primitive: StateBlock
    of: aggregate
    states:
      idle:             "aggregate = idle"
      loading:          "aggregate = pending"
      error:            "aggregate = failed"
      refused:          "aggregate = ok and aggregate.kind in [refused, declined, limited]"
      unknown:          "aggregate = ok and aggregate.kind = initializing"
      not_on_this_node: "aggregate = ok and aggregate.kind = not_here"
      populated:        "aggregate = ok and aggregate.kind = held"
    was:
      not_on_this_node: federation_id_card_not_on_this_node
      error: federation_id_card_error
```

```yaml csd:acts
acts:
  # Not presses: the screen asks when it is composed (LaunchedEffect(Unit) → load → refresh), and each read is
  # asked when the one before it has ended, either way (NetworkIdentityViewModel.refresh).
  - {id: entry, present: "identity = idle", effect: [{ask: identity}]}
  - {id: read_code, present: "identity in [ok, failed] and code = idle", effect: [{ask: code}]}
  - {id: read_aggregate, present: "code in [ok, failed] and aggregate = idle", effect: [{ask: aggregate}]}
  - {id: read_owner, present: "aggregate in [ok, failed] and owner = idle", effect: [{ask: owner}]}
  # The top bar's refresh: asks the four again, in the same order. Disabled while any is out, and it says
  # why.
  - {id: refresh, enabled: "not busy", reason: mobile.state_loading, effect: [{ask: identity}, {drop: [code, aggregate, owner]}], slots: [reason], was: {root: btn_federation_identity_refresh, reason: btn_federation_identity_refresh__reason}}
  # The "?" beside a key opens or closes it in full.
  - {id: expand, present: has_key, effect: [{toggle: expanded}], was: btn_node_key_expand}
  # Copy the header's first key; copy the code. Beside a value only.
  - {id: copy_key, present: has_key, effect: [], was: btn_copy_signer_key}
  - {id: copy_code, present: "code = ok", effect: [], was: btn_copy_my_node_code}
```

**Reading the blocks.** Nothing on this screen writes: it asks the node for
its identity, then for its code, then the AI assistant for its identity
aggregate, then the node for the owner it names, each when the one before has
ended. The identity block is loading while its read is out; when the read
fails, the block says so in place of the header, the counts and the
capabilities; when the node says it cannot read its own key, the block says
that. The header's first key is the owner's fed-ID when the node names an
owner, and this node's key then follows as a second line; with no owner named
the first key is this node's. The "?" and Copy are there only beside a key. A
count shows its number only when the node measured it, and the not-read dash
otherwise: the total under `measured` and `store_unavailable`, the canonical
count under `measured` only (L4, carried in part from CIRISConstitution
`manifests/choice_item.cddl` `fact.provenance`, where a `not_sent` fact is not
a value). The code's block, the code's QR and Copy follow the code read. The
Federation ID block follows the aggregate read: the AI assistant's keys, its
"Identity initializing…" for the 503, its refusal, a read that failed, or "not
on this device" on a device with no AI assistant. Refresh asks the four again
and is disabled, with the reason, while any is out. The way back is the
shell's (CSD-149), not this card's.

`refused` on the Federation ID block is one state for three answers, as
CSD-016 has them: the owner's stop is keyed on the 423's `detail.kind`; a 401
and the rate limiter's 429 carry no id this card keys on. The owner read's
refusal (`auth.loopback_only`, keyed on `reason_id`) changes nothing drawn but
the header's label: with no owner read, the first key is this node's.

**What the model leaves out** (`CSD5.md` §6, and these):

* *The "Copied" line* beside each copy control, drawn for 1.5 s after a press:
  time is not modelled, and it is untagged.
* *The labels.* "Your fed-ID", "This device", "Signer key", "Edge {version}",
  "Peers total", "Canonical", "This device's code" and its hint are words, not
  states; the hint's claim is gap `code-and-its-uses`.
* *Which code is drawn.* The node sends the V4 code while its mesh is up and
  the V1 claim handle always; the screen draws one of them, and no control
  depends on which. It matters to the person all the same: with the mesh up
  the drawn code is V4, which neither use the hint names (adding this device to
  your own devices, claiming it) takes, since both are the claim and the claim
  reads V1 only (gap `code-and-its-uses`).
* *What is inside the Federation ID card* (`FederationIdCard.kt`: its key rows,
  copy button and capability chips), as on CSD-036 and CSD-051.

**Drafts.** The fence below is not checked by the gate, which reads only the
`id:`s it names.

```yaml csd5-draft
instances:
  # IdentityHeaderCard: a 64 dp icon in a frame, "QR code" and "Awaiting Edge 1.0" beside it. No code is
  # encoded. Kotlin: img_identity_qr_placeholder.
  - {id: key_qr, primitive: QrCode, of: identity, present: has_key}
acts:
  # The arrow is ScreenTopBar's navigationIcon, on a window that is not compact. Inside the shell ScreenTopBar
  # draws no navigationIcon (ui/shell/ScreenTopBar.kt:84-106), and this screen is drawn only inside the shell
  # (ShellDestination.kt:57 places Screen.NetworkIdentity under More, this device), so the arrow is never drawn. The
  # shell's own back leaves (CIRISApp.kt, shellBack: NetworkIdentity → LayerGlobalCommons). Kotlin: btn_network_identity_back.
  - {id: back, effect: [{leave: true}]}
```

*Why each is a draft, whose the mismatch is, and what moves it.*
`key_qr`: the header draws a QR placeholder that encodes nothing, under words
("Awaiting Edge 1.0") that promise a route no node names. The card has not said
what a QR of the header's key would be for, beside the code below it, which is
the thing a person hands to someone. Open, the client lead to decide: a QR of
the key, or no placeholder. Deciding it moves the instance into the gated block
(as a QrCode) or deletes it with the placeholder. `back`: the client's; the
arrow is code that cannot run, and deleting it from the Kotlin deletes this
entry. `img_identity_qr_placeholder`
carries no surface word of this card, so the gate does
not excuse it by this id: it is recorded in the baseline's
`unclaimed_tags` until the move above.

**Tags.** This card renames nothing in the Kotlin; `was:` records what the
screen has today (`check_csd5.py --tags CSD-032` prints the same).

| today (`NetworkIdentityScreen.kt`) | derived |
|---|---|
| `screen_federation_identity` | `card_network_identity_page` |
| `federation_identity_error`, `federation_identity_not_on_this_node` | `state_network_identity_identity__error` |
| `card_identity_header` | `card_network_identity_header` |
| `text_signer_key_id_short`, `text_signer_key_id`, `text_node_key_id` | `txt_network_identity_key_short`, `txt_network_identity_key_full`, `txt_network_identity_node_key` |
| `row_identity_stats`, `text_crate_version` | `card_network_identity_stats`, `txt_network_identity_crate` |
| `text_peer_count_total`, `text_peer_count_canonical` | `stat_network_identity_peers_total`, `stat_network_identity_peers_canonical` |
| `card_identity_capabilities`, `chip_capability_$cap` | `card_network_identity_capabilities`, `chip_network_identity_capability.<capability>` |
| `card_node_code`, `text_my_node_code` | `card_network_identity_code_card`, `txt_network_identity_code` |
| `network_identity_code_error` | `state_network_identity_code_read__error` |
| `federation_id_card_not_on_this_node`, `federation_id_card_error` | `state_network_identity_federation_id__not_on_this_node`, `__error` |
| `btn_federation_identity_refresh`, `btn_node_key_expand`, `btn_copy_signer_key`, `btn_copy_my_node_code` | `btn_network_identity_refresh`, `btn_network_identity_expand`, `btn_network_identity_copy_key`, `btn_network_identity_copy_code` |

In the Kotlin under their derived tags: the three blocks' roots (`state_network_identity_identity`,
`state_network_identity_code_read`, `state_network_identity_federation_id`, whose value is the state), their
`__loading`, the identity's `__unknown`, the Federation ID's `__refused` and the code's QR
(`qr_network_identity_code_qr`). `entry`, `read_code`,
`read_aggregate` and `read_owner` are not presses and draw nothing. A rename
touches the draft flow, which names `screen_federation_identity`,
`card_identity_header`, `text_signer_key_id`, `row_identity_stats`,
`text_peer_count_total`, `text_peer_count_canonical`, `card_node_code`,
`text_my_node_code`, `federation_id_card_not_on_this_node`,
`federation_identity_error`, `btn_federation_identity_refresh` and
`btn_network_identity_back`.

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than §2 and §2.1
say, with a pattern that holds while it is so. `check_csd_code_gaps.py` fails
when an entry's pattern stops holding, so closing a gap means deleting its
entry in the same commit.

```yaml csd:code_gaps
- id: node-code-v4
  card: 'the node code is CIRIS-V4- over the composite key''s thumbprint; no V1 code converts'
  code: 'NodeCodeCodec encodes CIRIS-V1-'
  issue: 'CIRISClient#716'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/platform/util/NodeCodeCodec.kt
  open_while: 'PREFIX = "CIRIS-V1-"'
  blocked_on: '0.6: pending (CIRISServer)'
- id: code-and-its-uses
  card: 'the code drawn beside the words is one those words are true of. A v0.7.5 node sends two (CIRISServer src/federation_nodecode.rs:87-112): the CIRIS-V4 code (contact_code, while its mesh is up), which POST /v1/contacts takes (:87-88) and the claim refuses (claim_remote.rs:587-595: nodecode::decode reads CIRIS-V1 only, nodecode.rs:46, :398-417; claim.node_code_invalid), and the CIRIS-V1 claim handle (code), which the claim takes and People refuses (contacts_chat.rs:1341-1348, contacts.code_without_pqc_commitment). Open, the client lead to decide: draw the V1 handle under the words it has, or both, each with its use'
  code: 'one code is drawn and copied, shareCode (contact_code when the node sent one, else code), under one hint, "Use this code to add this device to your own devices, or to claim it. It is not a contact code". Both uses it names are the claim: a node code is taken only by ClaimNodeScreen and ManageNodesScreen, through NodeSwitcherViewModel.connectByNodeCode, whose NodeCodeCodec.decode reads CIRIS-V1 only ("That is not a valid node code: unsupported NodeCode version"), then POST /v1/setup/claim-remote, which reads CIRIS-V1 only. So with the mesh up, the usual case, the code drawn and copied is V4 and every use the words name refuses it; its one taker, adding it on People, is the use the words disclaim. Only with no mesh is the drawn code (V1) one the words are true of'
  issue: 'CIRISClient#716'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/federation/NodeCode.kt
  open_while: 'val shareCode: String get\(\) = contactCode\?\.takeIf \{ it\.isNotBlank\(\) \} \?: code'
  decides: 'CIRISClient (the client lead)'
```

**Strings these need that the English bundle does not hold.** Words for each
code's use, once the client lead decides `code-and-its-uses`. The rest is
there: `network.identity_card.key_unread` for the identity block's `unknown`
(CSD-036 draws it too), `mobile.state_read_failed`
and `mobile.state_read_failed_body` for `error`, `mobile.state_loading` for
`loading` and Refresh's reason, `mobile.state_not_on_this_node` for the
Federation ID block on a device with no AI assistant,
`network.federation_id.initializing` for its `unknown`, and the shared reader's
sentences (`api/AnsweredError.kt`, `refusedBecause`) for its `refused`.

## 3. Contracts (who)

Read from source for this pass: CIRISServer v0.7.5 and CIRISAgent v3.0.13
(§2.1). The rows below were first verified against CIRISServer 0.5.217 and
CIRISAgent `main`; the v0.7.5 lines are in §2.1's comments.

| value | endpoint | owner | state |
|---|---|---|---|
| signer key, counts, capabilities | `GET /v1/federation/identity` → `{data: {signer_key_id, crate_version, server_version, capabilities, keys_in_use}}`, plus `peer_count_total`, `peer_count_canonical` and `peer_counts_standing` for the node's operator only (v0.7.5 `src/federation_surface.rs:112`, handler `:117-158`; 0.5.217 `:696`) | CIRISServer | live — `getFederationIdentity` (`CIRISApiClient.kt:1719`, node URL). `peer_counts_standing` (`measured` / `store_unavailable` / `mesh_not_running` on v0.7.5, CIRISServer#372) is read as `FederationIdentity.peerCountsStanding`, `peersTotalReading()` and `peersCanonicalReading()`. An answer without the counts, or with a null key, is an answer (`ownKey`) |
| this node's code | `GET /v1/federation/node-code` → `{code, qr_payload, key_id, alias_hint, contact_code, contact_qr_payload, contact_code_unavailable?}` (v0.7.5 `src/federation_nodecode.rs:79-123`) | CIRISServer | live — `getNodeCode(LOCAL_NODE_URL)` (`CIRISApiClient.kt:4266`). **On v62** the node code is `CIRIS-V4-` over the composite key's thumbprint (CC 2.6.8), and a key's displayed identity is that thumbprint, not the earlier `key_id` format. v0.7.5 serves it as `contact_code` while the mesh runs and keeps `code` as the V1 claim handle (CIRISServer#920); the screen draws one of the two (§2.2, `code-and-its-uses`). **Not** the AI assistant's `GET /v1/system/peers/my-node-code` (CIRISAgent `routes/system/peers.py:132`), which carries the AI assistant's key on a with-AI install and 404s on a bare node |
| the Federation ID aggregate | `GET /v1/system/peers/federation-identity` → `{data: {aggregate, node_code_key_id, node_code_pubkey_ed25519_base64}}` (CIRISAgent v3.0.13 `routes/system/peers.py:194-239`, OBSERVER) | CIRISAgent | live on the AI assistant only. **On v62** a key's displayed identity is the composite thumbprint, not an Ed25519 public key, so `node_code_pubkey_ed25519_base64` is the earlier form (CC 2.6.8 "The earlier form") — `getFederationIdentityAggregate` raises `RouteNotOnThisHost` in `ClientMode.NODE` and the card says so |
| the bound owner's fed-ID | `GET /v1/setup/owned-nodes` → `owner` (v0.7.5 `src/auth/bootstrap.rs:1753-1771`, loopback-only, `:1865-1867`) | CIRISServer | live — best-effort, null when unclaimed; a 403 `auth.loopback_only` off the node's host |
| this node's conformance declaration | `GET /v1/federation/conformance` (`src/federation_admin.rs`, `conformance`; `DeclaredConformance {profiles, build_profiles, ceg_wire_version, wire_vocabulary_sha256, …}`, `src/conformance.rs:454`) | CIRISServer | **live and uncalled from any screen** — `getNodeCapabilities` (`CIRISApiClient.kt:9608`) parses it through `CapabilityWire` and is reached only from the capability gate. It belongs on this card as a "what this node claims" row; not built, see §6 |

## 4. Flow (how)

Open the hub, tap the Identity tile.

```yaml
expect:
  state: populated
  visible: [screen_federation_identity, card_identity_header, text_signer_key_id_short, row_identity_stats, card_node_code, text_my_node_code]
```

On a bare node (no AI assistant):

```yaml
expect:
  visible: [federation_id_card_not_on_this_node]
  absent: [federation_identity_error]
```

With the node down:

```yaml
expect:
  state: error
  visible: [federation_identity_error]
  absent: [card_identity_header]
```

`text_signer_key_id` is the full key, drawn only after `btn_node_key_expand`;
the header always draws `text_signer_key_id_short`. With an owner named, both
are the owner's fed-ID and this node's key is `text_node_key_id`.

## 5. QA plan

Flow written (`testing/flows/drafts/csd-032-network-identity.yaml`, floor `unreleased`); it promotes to `testable` when the floor is a release and the flow runs on the matrix. **The floor stays `unreleased`** because the flow names `federation_id_card_not_on_this_node`, which exists from client 0.5.225 but is built by interpolation (`ReadFailureBlock` builds `${tagPrefix}_not_on_this_node`), and the flow tag check (`testing/test_flows.py::_client_tag_strings`: whole literals and `$`-headed prefixes only) cannot see it; a promoted flow naming it fails that check. The fix is in that check, not the flow.

**What the draft flow drives that this card says it cannot.** Its first step
expects `text_signer_key_id`, which is drawn only while the "?" holds the key
open (§2.1 `key_full`). Its last step presses `btn_network_identity_back`,
which is never drawn inside the shell (§2.1, the draft fence); the shell's back
is the way out.

**Observed and read from source.** Every `where:` and answer in §2.1 is read
from source (CIRISServer v0.7.5, CIRISAgent v3.0.13); none was observed on a
node for this card.

**Platforms.** All five; the bare-node variant on desktop and Android.

**Tested below the flow.** `NetworkIdentityPageTest` draws the page against a
stub device: each of the four reads out, answered, refused and failed, Refresh
and the second visit, and the code's QR.

**Not tested here.** The header's QR placeholder (`img_identity_qr_placeholder`),
a draft (§2.1). The conformance row (§6).

## 6. Delta — card vs API vs CC

* **Host — fixed.** The node code is the node's own `/v1/federation/node-code`.
  The AI assistant's would hand out the *AI assistant's* key under the heading
  "my node code" on a with-AI install, and fail on a bare node.
* **Peer-count standing — fixed.** `peer_counts_standing` is in the
  model, so an unreadable peer store does not draw "Peers: 0". v0.7.5's
  `store_unavailable` leaves the total a reading, and it is drawn as one.
* **Error is not empty — fixed.** A failed identity read
  draws the read-failure block, not a header of dashes under a dismissable
  banner that, once dismissed, would look like a node with no peers. A failed
  code read says so in the code's own card, and a read that is out or failed
  keeps nothing of an earlier answer.
* **Which code, for what — open.** The node serves a V4 code and a V1 claim
  handle; the screen draws the V4 one whenever the mesh is up, under words that
  name only the claim's uses, and the claim refuses V4 (§2.2,
  `code-and-its-uses`, the client lead to decide).
* **Open (client):** `getNodeCapabilities` is an orphan. **Ask (CIRISClient):**
  a "Declares" row on this card: the CC 2.2 profiles this node claims, its build
  ceiling and the wire version, from `GET /v1/federation/conformance`. Public,
  unauthenticated, and the one governance fact about this node a peer reads
  before peering.
* **Placement.** This card is reached from More › This device through the hub;
  CSD-051 records that the row is still labelled Global Commons and opens this
  device's Network hub. This card moves with the hub.
