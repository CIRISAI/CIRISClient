# CSD-051 — Everyone's Rules card opens the radio settings

**CSD**: CSD-051 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, Rules tab
**Flow**: unwritten
**Reads with**: CSD-050 §2.0 — this surface is the negative test for `scopes:`.

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**The first card in Everyone's Rules tab should say what the federation's
standing rules are and who is bound by them. It opens the Reticulum transport
hub instead.** Serves **Transparency**, by failing it: a card whose name
promises the constitutional bounds of the widest circle and whose body is
network mode, interfaces and a signer key teaches a person that "Rules" means
"settings", and the Locked Spec put App and model settings under My things
precisely so that it would not.

This CSD exists to be fixed, not to be built. It records the current binding so
the move is a documented change rather than a silent one.

**Where it stands now.** The Everyone › Rules tab this was written against went
with the grid (CIRISClient#547). The destinations shell lists the surface as a
row of More › This device (CSD-149 §2.7), still labelled "Global Commons"
(`commons.layer.global_commons.title`), and the row opens the Network hub
(`NetworkScreen`, titled "Network"): the signer key, the tiles that open the
federation screens, and with an AI assistant a link to Settings for its network
mode. The hub is not the radio settings; those are Transport (CSD-031), a row of
their own beside it, which no tile here opens. So the defect has moved and not
gone: a row named for the widest circle opens this device's network hub. §2.1
models that hub, because it is what a person reaches.

## 2. Surface (what)

```yaml csd:surface
surface: layer-global-commons
screen: LayerGlobalCommons
```

`nav_map` derives `destination_more -> nav_more_device ->
nav_epistemic_layer_global_commons` — CSD-149 §2.7 places it under More › this
device, because what it opens is the node's transport hub (`ShellEntry.MORE_DEVICE`,
`ShellDestination.kt`; not agent-only, rightly: the hub's one read on every
build is the node's). It is also the hub `NetworkOpsScreen`'s "open hub" button
opens (CSD-036), and the back target of the federation screens its tiles open.
(The deleted grid placed it where its four siblings were, in Everyone › Rules,
until CIRISClient#547.) The router renders `NetworkScreen` for
`Screen.LayerGlobalCommons`, not `LayerHubScreen` as for the four sibling
circles (`CIRISApp.kt:5060-5085`). **The nav map and the router can disagree
because they are derived from different files**, which is the drift
`nav_map.py` closes for hops and does not close for what a screen actually
composes.

The label compounds it. The copy this card carries,
`commons.layer.global_commons.title`, is "Global Commons"; the circle it sat in
was "Everyone", and the row it is now sits under "This device". So the row names
the widest circle and then shows this device's network hub, titled "Network".

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:attesting_key_id
    use: display-only
    type: string
    example: "wa-self-88b1"
    renders: "This node's federation signing key, in mono, with a copy control"
    tag: text_network_identity_key
  - ceg: x_private:cohort_scope
    use: display-only
    type: "enum[self,family,community,affiliations,species,biosphere,federation]"
    example: "federation"
    renders: "what this circle IS — and nothing on the screen says it"
    tag: "proposed:layer_hub_scope"
```

`text_network_identity_key`, `card_network_identity`, `btn_network_identity_copy`,
`network_identity_error` / `network_identity_not_on_this_node`,
`card_network_mode_link` and `btn_network_mode_open_settings` (AI assistant
attached only), the nine `tile_federation_*` and `screen_network_hub` are real
tags on `NetworkScreen.kt`, and `federation_id_card` (AI assistant attached
only) on `FederationIdCard.kt`, which the hub draws. None of them is a rule of
the widest circle; the last `shows:` row is the one the card was placed here to show, and
it is `proposed:` because nothing renders it.

**There is no mode selector here.** `PUT /v1/system/agent-mode` is an
agent-only route and this surface shows on every build, so on a bare node a
selector here could only fail. Settings owns that act (CSD-022 §2.0.1,
agent-plane only). With an AI assistant attached the hub draws one line and a link
(`card_network_mode_link`, "Your AI assistant's network mode (Client, Proxy or
Server) is set in Settings …", `btn_network_mode_open_settings` → Settings); on a bare node it draws nothing
about modes. `banner_restart_pending`, `dialog_mode_confirm` and the
insufficient-disk banner are Settings' own.

**The Federation ID card is drawn only with an agent.** It reads the agent's
persist aggregate (`GET /v1/system/peers/federation-identity`); on a bare node
that read fails, and the card would say "Identity initializing…" forever — a
failure drawn as a state that will resolve. The node's own signer key is the
Identity card above it, which the node serves. With an AI assistant the code
still draws "Identity initializing…" for a refusal or a failure of that read
(§2.2, gap `federation-id-drawn-initializing`).

```yaml csd:states
populated: {tag: screen_network_hub, renders: "the transport hub with its tiles"}
empty:     {tag: "proposed:layer_global_commons_empty", renders: "unreachable — the transport hub is never empty, it is configuration"}
loading:   {tag: "proposed:network_hub_loading", renders: "the hub frame with a progress affordance"}
error:     {tag: network_identity_error, renders: "the signer-key read failed — said below the Identity card (below the Federation ID card too, with an AI assistant) by ReadFailureBlock, never as the '—' alone. The Kotlin draws network_identity_not_on_this_node for a 404, which no v0.7.5 node sends at this route (§2.2, gap not-reported-on-404)"}
```

The `empty` row is the tell. A Rules card can be empty — "No rules set for this
circle" was written for it (`nav.empty.rules`, no longer in the English bundle).
A settings form cannot. A
surface whose empty state is unreachable is not the surface the tab asked for.

### 2.1 The screen as a function of its inputs (CSD/5)

What is modelled is the screen this surface opens today, `NetworkScreen.kt`,
because that is what a person who presses the row sees; §1 and §5 say why it
should be something else, and that move is still open. Only the hub is this
card's: each tile opens another card's screen (CSD-032, CSD-033, CSD-046,
CSD-047, CSD-048, CSD-049; Paths, Announces and Diagnostics have none), and the
radio settings are `TransportScreen.kt`, CSD-031's, which no tile here opens.
The Federation ID card inside the hub is `FederationIdCard.kt`, a component
`NetworkOpsScreen` (CSD-036) draws too; it is one CardShell here, as there, and
what is inside it is not followed.

Two reads, no write. Each time the hub is composed it asks
`GET /v1/federation/identity` of the node this device runs (`LOCAL_NODE_URL`,
never the AI assistant; `NetworkViewModel.loadFederationIdentity`), and when
that ends, however it ended, `GET /v1/system/peers/federation-identity` (the
Federation ID card's aggregate). What each can answer is CIRISServer v0.7.5's
and CIRISAgent v3.0.13's, **read from source** and cited in the comments; none
of it was observed on a node for this card.

**The screen reads `mode`.** With an AI assistant attached
(`hasAgent = clientMode?.isAgent == true`, `CIRISApp.kt`, `Screen.LayerGlobalCommons`)
it draws the Federation ID card and a line with a link to Settings, where the
assistant's network mode is set; with none it draws neither. A mode not yet
probed is `null`, so `hasAgent` is false: the context's `node`. On a device
probed as having no AI assistant the view model still calls
`getFederationIdentityAggregate`, which throws `RouteNotOnThisHost` before any
request (`nodeSkip`, `CIRISApiClient.kt`) and is swallowed; nothing goes to the
node, so the model asks the aggregate only with an AI assistant. Before the
probe has answered, `nodeSkip` lets the call through (an unprobed mode is
treated as an AI assistant's), so the ask is sent and its answer kept unseen
(gap `aggregate-asked-before-probe`).

```yaml csd:inputs
# `mode` is the app's probed mode: with an AI assistant the hub draws the Federation ID card and the link to
# Settings (CIRISApp.kt, Screen.LayerGlobalCommons, `hasAgent = clientMode?.isAgent == true`).
context: [mode]
reads:
  # GET /v1/federation/identity on the node (CIRISServer v0.7.5, src/federation_surface.rs:112 mounts it with no
  # session gate, merged at src/compose.rs:1533; getFederationIdentity at LOCAL_NODE_URL). The handler always answers
  # 200 {data: {signer_key_id, crate_version, server_version, capabilities, keys_in_use}} (:117-158); nothing in it
  # refuses.
  #   named:    signer_key_id is a string and the peer counts ride along. The counts are sent to the node's operator
  #             only (:150-157), a loopback caller or an owner session (src/auth/operator_gate.rs:23-32); this device
  #             asks its own node on loopback, so it is the operator.
  #   withheld: signer_key_id is a string and no count member is sent: the caller is not the operator
  #             (LOCAL_NODE_URL names another host and the session is not its owner's). The hub draws no count, so
  #             this answer draws the same as `named`; the client's decode refuses it (gap key-answers-drawn-as-failed).
  #   unnamed:  signer_key_id is null: the node's key cannot be read and no mesh runs (:130-139). The client's decode
  #             refuses it too (same gap).
  # `failed`: no answer, a body that does not decode, and any non-2xx; the client throws on each and ReadFailure.of
  # sorts it. The route is served on every v0.7.5 node, so a 404 is a read that failed (gap not-reported-on-404).
  identity:
    via: {verb: GET, path: /v1/federation/identity}
    of: []
    carries:
      kind: {type: enum, values: [named, withheld, unnamed]}
  # GET /v1/system/peers/federation-identity (CIRISAgent v3.0.13, routes/system/peers.py:194-239; require_observer,
  # so any signed-in session). The app asks its own host, which passes every route it does not serve to its AI
  # assistant (CIRISServer v0.7.5, src/compose.rs:1612-1626). Asked only with an AI assistant (see above).
  #   held:         200 {data: {aggregate, node_code_key_id, node_code_pubkey_ed25519_base64}} (:233-239).
  #   initializing: 503 {error: FEDERATION_IDENTITY_UNAVAILABLE, detail} when persist's aggregate cannot be had
  #                 (:211-227). The client reads it as null (getFederationIdentityAggregate), and so reads every 503.
  #   refused:      the owner's stop, 423 {detail: {kind: stopped_by_owner, message, since}}, to a caller with a
  #                 valid session (middleware/held_allowlist.py:52-81). `kind` is the id.
  #   declined:     401 {detail: "Missing authorization header" | "Invalid authorization format" | "Invalid session
  #                 token"} (dependencies/auth.py:173, :180, :338): a sentence and no id.
  #   limited:      the rate limiter's 429 {detail, error: rate_limit_exceeded, retry_after}
  #                 (middleware/rate_limiter.py:300-316).
  #   The client throws on all three and loadFederationIdentity swallows it (gap federation-id-drawn-initializing);
  #   the card draws no Federation ID card for any of them.
  # `failed`: no answer; the node's 502 when its AI assistant does not answer (src/proxy.rs:283); a 404 (the assistant
  # does not serve the path, or a node with no assistant has no fallback, src/compose.rs:1619-1627); the assistant's
  # own 503 when it could not judge the session, {detail: "Identity verification unavailable" | ...}, not a refusal
  # (dependencies/auth.py:363, :381, :440), which the client reads as the aggregate's 503 (gap
  # federation-id-drawn-initializing); a body that does not decode.
  aggregate:
    via: {verb: GET, path: /v1/system/peers/federation-identity}
    of: []
    carries:
      kind: {type: enum, values: [held, initializing, refused, declined, limited], keyed_on: kind, served_by: agent}
defs:
  # The node named its key (with or without the counts this hub does not draw).
  keyed: "identity = ok and identity.kind in [named, withheld]"
  aggregate_said: "aggregate = ok and aggregate.kind in [held, initializing]"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/NetworkScreen.kt
instances:
  # The hub (NetworkScreen.kt:94-125): the title "Network", then the cards below, then the stats strip and the tiles.
  - {id: page, primitive: CardShell, was: screen_network_hub}
  # "Federation identity" (IdentityCard, :170-199).
  - {id: identity_card, primitive: CardShell, was: card_network_identity}
  # The signer key, monospaced, in <…> (AddressRow, :201-238). Its value is the key the node named or the not-read
  # glyph, never a default, so the row is not bound to the read (as CSD-036's signer_key); the block below is.
  - {id: key, primitive: FieldRow, was: text_network_identity_key}
  # What the identity read came to. `unknown` is the node saying it has no key it can read.
  - id: identity
    primitive: StateBlock
    of: identity
    states:
      idle:      "identity = idle"
      loading:   "identity = pending"
      error:     "identity = failed"
      unknown:   "identity = ok and identity.kind = unnamed"
      populated: keyed
    was:
      error: [network_identity_error, network_identity_not_on_this_node]
    was_why: "ReadFailureBlock draws network_identity_not_on_this_node for a 404, which the node never sends at this route (served unconditionally, compose.rs:1533); a 404 here is a read that failed (gap not-reported-on-404)"
  # The Federation ID card (FederationIdCard.kt), with an AI assistant only, and only beside its answer: the keys for
  # `held`, "Identity initializing…" for the 503.
  - {id: federation_id, primitive: CardShell, of: aggregate, present: "mode = agent and aggregate_said"}
  # "Your AI assistant's network mode is set in Settings" and its link (ModeSettingsLink, :259-289).
  - {id: mode_link, primitive: CardShell, present: "mode = agent", was: card_network_mode_link}
```

```yaml csd:acts
acts:
  # Not a press: the hub asks when it is composed (NetworkScreen.kt:74-79, LaunchedEffect(Unit)).
  - {id: entry, present: "identity = idle", effect: [{ask: identity}]}
  # Not a press: loadFederationIdentity asks the aggregate once the identity read has ended, either way.
  - {id: read_aggregate, present: "mode = agent and identity in [ok, failed] and aggregate = idle", effect: [{ask: aggregate}]}
  # Copy the key (:224-236). Beside a key only (gap copy-without-key).
  - {id: copy, present: keyed, effect: [], was: btn_network_identity_copy}
  # "Open Settings": the assistant's network mode is set there (CSD-022 §2.0.1), not here.
  - {id: open_mode_settings, present: "mode = agent", effect: [{leave: true}], was: btn_network_mode_open_settings}
  # A tile opens another card's screen (CIRISApp.kt, onTileClick): one per NetworkTile.
  - {id: open_tile, per: tile, effect: [{leave: true}], was: "tile_federation_$spec"}
```

**Reading the blocks.** The hub asks the node for its key as it opens. While
the read is out the identity block is loading; when it fails, the block says
so under the card; when the node says it has no key it can read, the block
says that. The key row itself shows the key the node named, or the not-read
dash, and is never filled from anywhere else. Copy is there only beside a key.
With an AI assistant the hub then asks the assistant for its identity
aggregate and draws the Federation ID card from the answer: the keys, or
"Identity initializing…" when the assistant says it does not have them yet. A
refusal or a failure draws no card. The line about the network mode and its
link to Settings are drawn only with an AI assistant, and the link leaves for
Settings. Each tile leaves for its own card's screen. Nothing on the hub
writes.

**What the model leaves out** (`CSD5.md` §6, and these):

* *The stats strip.* Four cells labelled Peers, Transports, Queue and Errors
  (`StatsStrip`, `:295-318`) always draw the dash: no read stands behind them
  (gap `stats-strip-unread`). Their tags are passed as values in a list, which
  the tag scan does not read, so they are neither instances nor `was:` rows.
* *The page title.* The hub is titled "Network" (`network.title`) under a row
  labelled "Global Commons"; that mismatch is this card's subject (§1, §5), not
  a gap between the card and the code.
* *What is inside the Federation ID card* (its key rows, copy button and
  capability chips, in `FederationIdCard.kt`), as in CSD-036.
* *The same view model as CSD-036.* `NetworkViewModel` is the app's, shared
  with `NetworkOpsScreen`, so a key read there is what this hub draws until its
  own read lands (gap `answer-outlives-visit`).

The old tags, and what CSD/5 derives for them (`check_csd5.py --tags CSD-051`
prints the same):

| derived (this model) | the Kotlin today |
|---|---|
| `card_layer_global_commons_page` | `screen_network_hub` (`:98`) |
| `card_layer_global_commons_identity_card` | `card_network_identity` (`:183`) |
| `txt_layer_global_commons_key` | `text_network_identity_key` (`:221`) |
| `state_layer_global_commons_identity` (value: the state), `__error` | none says the state (gap `identity-state-untagged`); `network_identity_error` and `network_identity_not_on_this_node` (`ReadFailureBlock`, `:114`) |
| `card_layer_global_commons_federation_id` | none here: `federation_id_card` is drawn by `FederationIdCard.kt`, which this card does not scan |
| `card_layer_global_commons_mode_link` | `card_network_mode_link` (`:264`) |
| `btn_layer_global_commons_copy` | `btn_network_identity_copy` (`:226`) |
| `btn_layer_global_commons_open_mode_settings` | `btn_network_mode_open_settings` (`:285`) |
| `btn_layer_global_commons_open_tile.<tile>` | `tile_federation_<tile>` (`:423`), the tile's enum name in lower case |
| `btn_layer_global_commons_entry`, `btn_layer_global_commons_read_aggregate` | none: not presses |

Nothing is renamed with this card. The tile cards' flows enter through
`tile_federation_*` (today `testing/flows/csd-047-network-content.yaml` clicks
`tile_federation_content`, and CSD-046's draft asserts `tile_federation_map`
absent), so a rename lists those flows. No flow asserts the stats tags.

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than §2 and §2.1
say, with a pattern that holds while it is so. Closing a gap deletes its entry
in the same commit.

```yaml csd:code_gaps
- id: identity-state-untagged
  card: 'the identity block is in exactly one state and says which (state_layer_global_commons_identity, whose value is the state): idle, loading, error, unknown or populated'
  code: 'only a failed read is tagged (network_identity_error / network_identity_not_on_this_node, from ReadFailureBlock); before the read, while it is out and beside a key nothing says the state'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/NetworkScreen.kt
  open_until: 'state_layer_global_commons_identity'
- id: loading-not-drawn
  card: 'while the identity read is out the block is loading (CSD/5 L3)'
  code: 'nothing is drawn for a read in flight: the key row shows the not-read dash, the same as before the read and as beside a failure, and no spinner or line says a read is out'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/NetworkScreen.kt
  open_while: 'val rendered: String = address\?\.takeIf \{ it\.isNotBlank\(\) \} \?: "—"'
- id: key-answers-drawn-as-failed
  card: 'an answer whose signer_key_id is null (the node cannot read its key and no mesh runs, CIRISServer src/federation_surface.rs:130-139) is the block''s unknown state, and an answer with no peer counts (a caller that is not the node''s operator, :150-157) draws the key like any other, since the hub draws no count'
  code: 'FederationIdentity requires a non-null signer_key_id and both peer counts, so either answer fails to decode and the hub draws "Couldn''t read this" under the dash (the same defect CSD-031 records for Transport)'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/federation/FederationIdentity.kt
  open_while: '(?s)val signerKeyId: String,.*val peerCountTotal: Int,'
- id: not-reported-on-404
  card: 'GET /v1/federation/identity is the node''s and always served (CIRISServer src/federation_surface.rs:112, compose.rs:1533), so a 404 is a read that failed, drawn as the error block'
  code: 'ReadFailure.of reads the 404 in "Federation identity fetch failed: 404 Not Found" as not on this node, and the hub draws mobile.state_not_on_this_node under the dash, "This isn''t available here. It belongs to an AI assistant, and this device runs without one.", which is false of a route the node serves itself'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/NetworkScreen.kt
  open_while: 'ReadFailureBlock\(it, tagPrefix = "network_identity", inline = true\)'
- id: copy-without-key
  card: 'Copy is drawn only beside a key the node named'
  code: 'the copy button is drawn in every state and copies what the row shows, so before an answer, while one is out and after a failure it puts the not-read dash on the clipboard'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/NetworkScreen.kt
  open_while: 'AddressRow\(address = rendered, clipboard = clipboardManager\)'
- id: federation-id-drawn-initializing
  card: 'with an AI assistant the Federation ID card is drawn only beside the aggregate read''s answer: the keys, or "Identity initializing…" for the assistant''s 503; a refusal (the owner''s stop, a 401, a 429) or a failure draws no card'
  code: 'the card is drawn whenever an AI assistant is attached, and a null aggregate is "Identity initializing…": before the ask, while it is out, on a 503 (any 503, so also the assistant''s "could not judge this session", CIRISAgent dependencies/auth.py:363, :381, :440, which is a failure and not the identity initializing), and on every refusal and failure, which loadFederationIdentity swallows (runCatching) and which also leave the previous aggregate standing'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/NetworkScreen.kt
  open_while: '^\s*if \(hasAgent\) FederationIdCard\(federationId = federationId\)$'
- id: answer-outlives-visit
  card: 'each time the hub opens it has asked nothing yet: no key and no aggregate is drawn as this visit''s until this visit''s reads answer'
  code: 'the view model is the app''s (CIRISApp.kt, `viewModel { NetworkViewModel(apiClient) }`) and shared with NetworkOpsScreen (CSD-036), so the hub opening again, or after Network ops read the key, draws the last key, the last failure block and the last aggregate as the answer until this visit''s reads land'
  issue: 'CIRISClient#701'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 'val networkViewModel: NetworkViewModel = viewModel \{\s*NetworkViewModel\(apiClient\)'
- id: aggregate-asked-before-probe
  card: 'the aggregate is asked only with an AI assistant; a mode not yet probed is drawn as none (hasAgent is false), so nothing is asked of the AI assistant until the probe says there is one'
  code: 'loadFederationIdentity asks the aggregate on every visit whatever the mode, and nodeSkip lets it through while the mode is unprobed (clientMode null is treated as an AI assistant''s, CIRISApiClient.kt); on a bare node the ask 404s and is swallowed, and an answer is kept unseen and drawn if the probe then says an AI assistant is attached. Closed either by the view model asking only with an AI assistant or by nodeSkip refusing an unprobed mode; this pattern follows the first'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/NetworkViewModel.kt
  open_while: '^\s*runCatching \{ apiClient\.getFederationIdentityAggregate\(\) \}$'
- id: stats-strip-unread
  card: 'the hub draws no figure that no read stands behind (CSD/5 L4): a cell is a number this device read, or it is not drawn. Open, the client lead to decide: read the strip (the peer counts are in the identity answer, the rest in GET /v1/federation/metrics, which the Interfaces and Queue tiles already read) or take it out'
  code: 'StatsStrip draws four cells, Peers, Transports, Queue and Errors, each a fixed not-read dash with no read behind it, on every visit'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/NetworkScreen.kt
  open_while: '"text_stat_peers" to localizedString\("network\.stats_strip\.peers"\)'
  decides: 'CIRISClient (the client lead)'
```

**Strings these need that the English bundle does not hold.** A sentence for
the `unknown` state: this device has not got a key it can read yet. Strings that
exist and fit: `mobile.state_read_failed` and `mobile.state_read_failed_body`
for `error`, `network.federation_id.initializing` for the aggregate's 503,
`network.mode_card.set_in_settings` and `network.mode_card.open_settings` for
the link.

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| this node's signer key | `GET /v1/federation/identity` (CIRISServer v0.7.5 `src/federation_surface.rs:112`, handler `:117`; 0.5.217 `:696`) | CIRISServer | live — `getFederationIdentity` (node URL) from `NetworkViewModel.loadFederationIdentity`; the same read CSD-031 and CSD-036 make, and the same view model as CSD-036. Modelled in §2.1 |
| the persist identity aggregate (the Federation ID card) | `GET /v1/system/peers/federation-identity` (CIRISAgent v3.0.13 `routes/system/peers.py:194`) | CIRISAgent | live on the agent only (modelled in §2.1) — `getFederationIdentityAggregate` raises `RouteNotOnThisHost` on a bare node, so the card is drawn only with an agent attached (§2) |
| the agent mode, read | `GET /v1/system/agent-mode` (CIRISAgent `routes/system/agent_mode.py:78`) | CIRISAgent | **not called by this card** — the Network card reads it (`NetworkViewModel.loadAgentMode`, CSD-036) and Settings reads it for its selector (CSD-022) |
| the agent mode, switched | `PUT /v1/system/agent-mode` (`agent_mode.py`) | CIRISAgent | **not on this card**: Settings (CSD-022 §2.0.1) is the one door; the hub links to Settings with an agent attached |
| the Identity, Peers, Trust graph, Content, Interfaces and Queue tiles | `GET /v1/federation/identity`, `/node-code`, `/peers`, `/content/{id}`, `/metrics`; `POST /v1/system/peers/add-from-code` | CIRISServer / CIRISAgent | live — **other CSDs' cards**: CSD-032, CSD-033, CSD-046 (the Map tile folded into it), CSD-047, CSD-048, CSD-049. `NetworkPeerDetail` behind a peer row is CSD-104. Paths, Announces and Diagnostics have no CSD yet |
| the edge's counters (Interfaces, Queue tiles) | `GET /v1/federation/metrics` | CIRISServer v0.7.5 `src/federation_surface.rs:106`, operator-gated (`:107-110`; 0.5.217 `:697`) | **live** — `CIRISApiClient.getFederationMetrics` (`CIRISApiClient.kt:3450`, node URL), read by `NetworkInterfacesViewModel.kt:84` and `NetworkQueueViewModel.kt:58`. The route-coverage report placed this on Telemetry (CSD-030); nothing on Telemetry reads it |
| the live event bus (Paths, Announces, Diagnostics tiles) | `GET /v1/federation/events/{channel}` (SSE) | CIRISServer 0.5.217 `src/federation_surface.rs:703` | live on 0.5.x — `FederationEventStream.kt:93`, opened by `NetworkPathsViewModel`, `NetworkAnnouncesViewModel`, `NetworkDiagnosticsViewModel` and `FederationStreamViewModel`. **0.6: not mounted** (CIRISServer v0.7.5 `src/compose.rs:1573-1578`; not in its `routes.tsv`), and CIRISAgent 3.0.13 serves no `/v1/federation`, so the stream 404s on edition 2 with or without an AI assistant; the client opens it ungated. 0.6: pending (CIRISServer). These three tiles have no card to record it |
| fetch content from a peer (Content tile) | `POST /v1/federation/content/{content_id}` | CIRISServer `src/federation_surface.rs:699`, owner-gated | live on 0.5.x — `CIRISApiClient.fetchFederationContent` (`CIRISApiClient.kt:3524`) from `NetworkContentViewModel.kt:143`. The "fetch" half of CIRISServer#651; the directory half is the filed gap. Also noted against the Files card (`PENDING-CSD-007.md`). **0.6: not mounted** (CIRISServer 0.7.5: `src/compose.rs:1573-1578`, "not mounted in 0.6"; `federation_surface.rs` drops `fetch_content` from the advertised capabilities), and CIRISAgent 3.0.13 serves no `/v1/federation`, so a with-AI node 404s too. 0.6: pending (CIRISServer). The Content tile still offers the fetch on edition 2 |
| **how big the widest circle is** — counts, never contents, with an `as_of` | `GET /v1/mesh/status` | CIRISServer v0.7.5 `src/federation_admin.rs:1026` (handler `:945`, CIRISServer#498; 0.5.217 `:919`) — **public**, served from cache | **live and never called.** It is the one read that is about the federation as a whole rather than about this node, and it deliberately enumerates nobody ("a public surface that enumerates peers is a reconnaissance surface", `:939-940`). When this card becomes `LayerHubScreen(GLOBAL_COMMONS)` (§5), this is the read its header can make without a scope filter that does not exist yet |
| the rules binding this circle | none | CIRISConstitution + CIRISServer | **missing**, and unspecifiable: there is no `trust_policy` family (CSD-050 §2) and no scope-scoped rules route |

First verified against CIRISServer 0.5.217 (its line numbers are kept beside
each row); re-read at CIRISServer v0.7.5 and CIRISAgent v3.0.13, where the
event bus and the content fetch are not mounted. The four network rows are the
hub's tiles, not the rules this card's name promises — they are recorded so the
§5 move takes them with it rather than losing them.

## 4. Flow (how)

None. A flow written now would pin the wrong screen to the right tab and make
the defect harder to move. The hub's tags (the `tile_federation_*` the tile
cards' flows enter by, `screen_network_hub`) are driven by those cards' flows,
and the cases the gate generates from §2.1 are the hub's as it is today.

## 4.1 Status

* The hub's error block is the signer-key read's own failure block; the
  Federation ID card is not drawn on a bare node (§2).
* **CSD/5** (§2.1): the hub `NetworkScreen.kt` as it is, two reads, no write,
  with the gaps in §2.2. Read from source; nothing in §2.1 was observed on a node.
* **Open**: the recommendation in §5. Half of it has happened: CSD-149 §2.7
  placed the hub under More › this device. The other half has not: the row is
  still the circle's surface, `layer-global-commons`, labelled "Global
  Commons", and the widest circle has no `LayerHubScreen` of its own. Whether
  the row is renamed for what it opens (and the hub becomes a surface of its
  own, which renames the derived tags in §2.1) or routed to
  `LayerHubScreen(GLOBAL_COMMONS)` is a navigation change across this card,
  CSD-050, CSD-149 and the nav map, for the client lead to decide.
  `GET /v1/mesh/status` is unread.
* **Stage**: `building` (`proposed:layer_hub_scope`; no flow).

## 5. QA plan

**Platforms.** All five.

**Tested here: the hub, and only the hub.** No other card models
`NetworkScreen.kt`, so its two reads, its copy and its links are this card's
(§2.1). What its tiles open is not: each tile's screen is its own card's
(CSD-032, CSD-033, CSD-046, CSD-047, CSD-048, CSD-049), and the radio settings
are Transport's (CSD-031). Read from source, not observed on a node: every
`where:` comment in §2.1 and the answers the gaps in §2.2 name.

**The recommendation, so it is on the record.** `layer-global-commons` should
route to `LayerHubScreen(scope = GLOBAL_COMMONS)` like its four siblings, and
the transport hub should move under **My things › This node** (CSD-149 §2.7
has since placed it under More › this device), beside
`NetworkOps` — which is already there and is already described as "THIS node's
local edge facts … the operator-infra slice" (`EpistemicNav.kt`, `NetworkOps`
doc). Two network surfaces exist; exactly one of them is in a circle, and it is
the one that should not be. From CC: `cohort_scope` is a privacy/routing axis
over *contributions* (CC 2.3.3), not a place to configure a radio; and a
Reticulum announce is itself gated on it (*"A destination whose `cohort_scope`
is below federation … MUST NOT emit a Reticulum announce"*,
`part_5_transport_substrate.md:748`), so the transport is downstream of the
circle, not a member of it.
