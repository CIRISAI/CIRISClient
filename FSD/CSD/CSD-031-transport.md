# CSD-031 — Transport (how this node is reachable, and over what radio)

**CSD**: CSD-031 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, "This node"
**Flow**: unwritten — the tags below are the contract the flow will drive

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can see how their node is reachable — its Reticulum address, who it
can reach, what it can carry — and, on a desktop, set up the LoRa radio that
makes it reachable when nothing else is.**

Transport is the card that matters when the rest of the app cannot load. CC
3.1.4 files `transport:{kind}`, `peer_reachability:{network}`,
`key_boundary:{scope}` and `delivery:{class}` to CIRISEdge as
substrate-self-reports (CC 3.4.3): "emittable only by the running Edge
instance, which is what makes them honest." This screen is the owner's read of
those, plus the one write CIRISEdge cannot make for itself — the radio
parameters, which are physical.

## 2. Surface (what)

```yaml csd:surface
surface: transport
screen: Transport
```

`nav_map` derives `destination_more -> nav_more_device ->
nav_epistemic_transport`. Not agent-only (`ShellEntry.MORE_DEVICE`), correctly: `GET
/v1/federation/identity` and `PUT /v1/config/{key}` are both the node's. This
is the only card in this area carrying a real screen-level tag
(`screen_transport`, `TransportScreen.kt:55`).

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "transport:{kind}"
    bind: {kind: reticulum}
    use: display-only
    type: string
    example: "a1b2c3d4e5f60718"
    renders: "Reticulum address — a1b2c3d4…0718, monospaced. CC 3.1.4 / CC 3.4.3: Edge's own self-report; nobody else may emit it."
    tag: row_transport_address
  - ceg: "peer_reachability:{network}"
    bind: {network: reticulum}
    use: display-only
    type: int
    example: 14
    renders: "Peers — 14 (3 canonical). The parenthetical is the load-bearing half: canonical peers are the ones that anchor."
    tag: row_transport_peers
  - ceg: "delivery:{class}"
    bind: {class: advertised}
    use: display-only
    type: "list[string]"
    example: ["blob", "stream", "announce"]
    renders: "Capabilities — blob, stream, announce. What this node advertises it can carry."
    tag: row_transport_capabilities
  - ceg: "config:{scope}"
    bind: {scope: transport}
    use: read
    type: bool
    example: false
    renders: "Radio — off. Writes `net.radio.enabled`. CC 3.4.5.1 note 1 names `transport` as a leaf that 'MUST be emitted at self' because it carries bootstrap peers and peer sideband; this form is editing exactly that leaf."
    tag: toggle_radio_enabled
  - ceg: x_private:radio_serial_port
    use: read
    type: string
    example: "/dev/ttyUSB0"
    renders: "Serial port — /dev/ttyUSB0. Writes `net.radio.serial_port`."
    tag: input_radio_serial_port
  - ceg: x_private:radio_frequency_hz
    use: read
    type: int
    example: 915000000
    renders: "Frequency — 915000000 Hz. Writes `net.radio.frequency_hz`. NOTE: the screen offers no band guidance, and the legal band differs by country."
    tag: input_radio_frequency
  - ceg: x_private:radio_bandwidth_hz
    use: read
    type: int
    example: 125000
    renders: "Bandwidth — 125000 Hz"
    tag: input_radio_bandwidth
  - ceg: x_private:radio_spreading_factor
    use: read
    type: int
    example: 8
    renders: "Spreading factor — 8"
    tag: input_radio_spreading_factor
  - ceg: x_private:radio_tx_power_dbm
    use: read
    type: int
    example: 17
    renders: "Transmit power — 17 dBm. Same note as frequency: the legal ceiling is jurisdictional and the field is a free integer."
    tag: input_radio_tx_power
  - ceg: "key_boundary:{scope}"
    bind: {scope: transport}
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "The transport identity is a SEPARATE keypair the federation key authorizes by signing the binding — CC 4.4.3.4.3 AV-17: 'the federation signing seed MUST NOT enter the transport layer.' NOT SENT: `GET /v1/federation/identity` returns the signer key id and the destination, not the boundary attestation."
    tag: "proposed:transport_key_boundary"
    blocked_by: CIRISServer#670
```

**`key_boundary:{scope}` is `unconfirmed` and it is the security-relevant
one.** CC 4.4.3.4.3's AV-17 paragraph is explicit that the Reticulum
destination is a separate dual-key transport identity which the user's signing
key *roots*, not shares. A person looking at `row_transport_address` beside a
signer key id has no way to see that those are two keys and that one did not
leak into the other. The family exists precisely to make that visible.

```yaml csd:states
populated: {tag: card_transport_current}
empty:     {tag: "proposed:transport_no_peers", renders: "Nobody reachable yet — zero peers on a fresh node. Distinct from a failed read: a node that just started has an address and no peers, which is normal."}
loading:   {tag: transport_loading, renders: "TransportScreen.kt:90-98 — a spinner and 'Loading…', drawn only while `isLoading && identity == null`: a refresh, or the next visit, keeps the last answer drawn instead (§2.2, gap `loading-not-drawn`)"}
error:     {tag: transport_error, renders: "TransportScreen.kt:103-110 — `ReadFailureBlock(tagPrefix = \"transport\")`: 'Couldn't read this' with the failure's detail, drawn only while no answer was ever read (§2.2, gap `failure-keeps-answer`)"}
```

**The error sentence was both collapsed and speculative.** One branch covered a
404, a 500, a timeout and a node that genuinely has no identity, and it
guessed at the cause with a question mark. CSD/3 §2.2 requires `error` to be
distinguishable from `empty`; the CC 3.4.3 reading is sharper still — a
substrate-self-report that could not be read is not a degraded substrate, it is
an unread one, and the difference is the whole value of a self-report. A failed
read now draws the shared read-failure block; the guessing sentence is still
drawn before the first read lands (gap `idle-drawn-as-unavailable`).

### 2.1 The screen as a function of its inputs (CSD/5)

Two reads and one write, on the node this device runs (`LOCAL_NODE_URL`, never
the AI assistant). The screen asks both reads when it opens and on Refresh:
`GET /v1/federation/identity` for the "Current transports" card, and
`GET /v1/config?prefix=net.radio.` for the values the radio form was saved
with. Apply writes the form back as up to seven `PUT /v1/config/{key}`. What
each can answer is CIRISServer v0.7.5's, read from source and cited in the
comments; none of it was observed on a node for this card.

**The screen reads `mode`.** The only thing it changes is one line under the
radio form (`transport.agent_mode_hint`, drawn when `isNodeMode` is false,
`CIRISApp.kt` passes `!isAgentMode()`). Every call goes to the node either way.

```yaml csd:inputs
# `mode` is the app's probed mode (CIRISApp.kt, Screen.Transport, `isNodeMode = !isAgentMode()`): with an AI
# assistant one line more is drawn under the radio form. Nothing else on the screen depends on it.
context: [mode]
local:
  # The radio form. Each value is what the read-back of GET /v1/config filled in (TransportViewModel.loadRadioConfig),
  # edited by the person; a text is blank or filled in the model (CSD5 section 6, item 4). The form is the read-back's
  # answer: it lasts while that answer is held, and a new read fills it again (a refresh or a new visit over an edit
  # puts the saved values back, as the code does).
  enabled:          {type: bool, lives_while: "radio = ok"}
  serial_port:      {type: text, lives_while: "radio = ok"}
  frequency:        {type: text, lives_while: "radio = ok"}
  bandwidth:        {type: text, lives_while: "radio = ok"}
  spreading_factor: {type: text, lives_while: "radio = ok"}
  coding_rate:      {type: text, lives_while: "radio = ok"}
  tx_power:         {type: text, lives_while: "radio = ok"}
  # What the last Apply came to, drawn until the next press or a refresh: saved (every key written); refused (the
  # node said no to one key, by its reason_id, or `error: delegation_denied` for the grant's bound; the keys before
  # it were written); unknown (no answer, or a 5xx).
  apply_note:       {type: enum, values: [none, saved, refused, unknown], keyed_on: reason_id}
reads:
  # GET /v1/federation/identity on the node (CIRISServer v0.7.5, src/federation_surface.rs:104-113 mounts it with no
  # session gate; compose.rs:1533). The handler always answers 200 {data: {signer_key_id, crate_version,
  # server_version, capabilities, keys_in_use}} (:117-158); there is no refusal. Only the node's operator gets the
  # peer counts (:150-157): a loopback caller or an owner session (src/auth/operator_gate.rs:23-32). This device asks
  # its own node on loopback, so it is the operator unless LOCAL_NODE_URL names another host and the session is not
  # its owner's.
  #   counts = measured: peer_count_total, peer_count_canonical and peer_counts_standing "measured" (:163-175).
  #   counts = not_measured: the standing says the zero is not a reading: "mesh_not_running" (0, 0; :164-166) or
  #     "store_unavailable" (canonical 0 unread; :176-179). The client reads both as not a reading
  #     (FederationIdentity.peerCountReading).
  #   counts = withheld: the caller is not the operator; no count member is sent.
  #   peers: the measured total is above zero.
  # `capabilities` is never empty on v0.7.5: it lists the capability routes this build mounts (:38-54), and
  # /v1/federation/metrics is one of them, so the row is drawn with every answer. signer_key_id is null only when the
  # node's key cannot be read and no mesh runs (:130-139); the address row then says the node did not send it.
  # Nothing in the handler refuses or panics; were it to panic, the backstop answers 501 {error, reason_id:
  # server.not_in_0_6} (src/panic_refusal.rs:20-42). That, any other non-2xx, no answer, and a body that does not
  # decode are `failed`: the client throws on each (CIRISApiClient.getFederationIdentity) and draws the failure block.
  identity:
    via: {verb: GET, path: /v1/federation/identity}
    of: []
    carries:
      counts: {type: enum, values: [measured, not_measured, withheld]}
      peers:  {type: bool, facet: data}
    where:
      # A peer is counted only by a measured answer (:163-180).
      - "identity.counts = measured or not identity.peers"
  # GET /v1/config?prefix=net.radio. on the node (src/config_api.rs:254-272), owner-gated: the node must be owned
  # (:161-186) and the session the owner's (SYSTEM_ADMIN with FullAccess, :111-140).
  #   listed: 200, a bare map of key -> ConfigEntry, only the keys that were saved (src/graph_config.rs:1075-1081);
  #     an empty map when nothing was. ConfigWire.parseConfigListBody reads it.
  #   refused: 401 {error, reason_id: config.missing_bearer | config.invalid_session}; 403 {error, reason_id:
  #     config.node_unowned | config.not_owner} (config_api.rs:80-94).
  # A 503 (config.store_unavailable) or 500 (config.read_failed) is a store that could not be read: `failed`, with
  # no answer and a dropped connection.
  radio:
    via: {verb: GET, path: /v1/config}
    of: []
    carries:
      answer: {type: enum, values: [listed, refused], keyed_on: reason_id}
writes:
  # Apply: PUT /v1/config/{key} {value, reason} on the node, once per key, in order (TransportViewModel.applyRadioConfig,
  # radioConfigValues): net.radio.enabled (bool), .serial_port (string), then each of .frequency_hz, .bandwidth_hz,
  # .spreading_factor, .coding_rate, .tx_power_dbm that is filled (i64). The first answer that is not 2xx stops the loop.
  # Each PUT is owner-gated as the read is, plus the owner's delegation limits (config_api.rs:310-360), and signs one
  # config row for the key, config:{key}:v1, with the node's own key at ClaimScope::SelfCollective, the registry's
  # `self` (graph_config.rs:1092-1158, the scope at :1143). The row is a fresh claim (a `scores` row) only when the key
  # has none in force; once the key is saved, every later PUT REPLACES the node's row in force (`replaces: prior`,
  # :1145; a `supersedes`, graph_config.rs:31-37). The form is the read-back of the saved keys, so every Apply after
  # the first is a supersede of each saved key: that is the row written here. CC's cell for config:{scope} supersede
  # (packaging/model/transitions.json) confirms it only when it widens, `by_scope_change`, and a config row stays at
  # `self`, so the true reading is one press. The gate reads a supersede by the cell's boolean until a card can say
  # the scope of the row it replaces (CSD5.md section 4, known over-confirmation for this cut, as CSD-023's edit and
  # CSD-091's Replace), so the model puts a sheet in front (gap `apply-no-sheet`). The first save of a key, an attest
  # at `self`, would be one press even now; the model over-confirms it too, and never under-confirms. CSD-039 section
  # 6 puts the family-parameter question (the leaf is the key, not a scope) to CIRISConstitution.
  #   refused: 401 config.missing_bearer | config.invalid_session; 403 config.node_unowned | config.not_owner
  #     (config_api.rs:80-94); 403 {error: delegation_denied} when the owner's grant bounds the session out of config
  #     writes (:155-157, src/auth/gate.rs:251-264); 409 config.owner_row_in_force | config.key_undecided (:50-61,
  #     graph_config.rs:1117-1123). 400 config.bad_request (:326-335) is not reachable from this form: every key is a
  #     leaf and the body is well formed. 501 config.set_awaits_persist (:62-69) is a dormant arm: nothing in v0.7.5's
  #     src/ raises it.
  #   unknown: 500 config.write_failed (:70-75; config.prior_unreadable lands here), 503 config.store_unavailable, no
  #     answer.
  apply:
    via: {verb: PUT, path: "/v1/config/{key}"}
    sends: [enabled, serial_port, frequency, bandwidth, spreading_factor, coding_rate, tx_power]
    row: {family: "config:{scope}", verb: supersede, scope: self}
    entered_at: self
    confirm: true
    in_flight: true
    observed_by: radio
defs:
  answered: "identity = ok"
  form:     "radio = ok and radio.answer = listed"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TransportScreen.kt
instances:
  # The page (TransportScreen.kt:50-55).
  - {id: page, primitive: CardShell, was: screen_transport}
  # "Current transports" (TransportScreen.kt:85-139).
  - {id: current, primitive: CardShell}
  # What the identity read came to. `empty` is the card's own state (section 2, csd:states): a measured zero, an
  # address and nobody reachable yet.
  - id: facts
    primitive: StateBlock
    of: identity
    states:
      idle:      "identity = idle"
      loading:   "identity = pending"
      error:     "identity = failed"
      empty:     "answered and identity.counts = measured and not identity.peers"
      populated: "answered and not (identity.counts = measured and not identity.peers)"
    was:
      loading: transport_loading
      error: [transport_error, transport_not_on_this_node]
    was_why: "ReadFailureBlock draws transport_not_on_this_node for a 404, which the node never sends at this route (served unconditionally, compose.rs:1533); a 404 here is a read that failed (gap not-reported-on-404)"
  # The Reticulum address: signer_key_id, monospaced. Null is drawn as not sent (FieldRow).
  - {id: address, primitive: FieldRow, of: identity, present: answered, was: row_transport_address}
  # Peers, total and canonical, for the operator only; a count the node says is not a reading is drawn as a dash.
  - id: peers
    primitive: Metric
    of: identity
    present: "answered and identity.counts != withheld"
    shown: "answered and identity.counts = measured"
    was: row_transport_peers
  # The capabilities this node advertises.
  - {id: capabilities, primitive: FieldRow, of: identity, present: answered, was: row_transport_capabilities}
  # "Radio (LoRa / RNode)" (TransportScreen.kt:142-255).
  - {id: radio, primitive: CardShell}
  # What the read-back of the saved radio values came to. The form below is its answer.
  - id: saved
    primitive: StateBlock
    of: radio
    states:
      idle:      "radio = idle"
      loading:   "radio = pending"
      error:     "radio = failed"
      refused:   "radio = ok and radio.answer = refused"
      populated: form
  - id: enabled
    primitive: Choice
    var: enabled
    present: form
    was: [row_radio_enabled, toggle_radio_enabled]
  - {id: serial_port,      primitive: Field, var: serial_port,      present: form, was: input_radio_serial_port}
  - {id: frequency,        primitive: Field, var: frequency,        present: form, was: input_radio_frequency}
  - {id: bandwidth,        primitive: Field, var: bandwidth,        present: form, was: input_radio_bandwidth}
  - {id: spreading_factor, primitive: Field, var: spreading_factor, present: form, was: input_radio_spreading_factor}
  - {id: coding_rate,      primitive: Field, var: coding_rate,      present: form, was: input_radio_coding_rate}
  - {id: tx_power,         primitive: Field, var: tx_power,         present: form, was: input_radio_tx_power}
  # "Radio support is desktop-only …" (transport.radio_desktop_only), always drawn.
  - {id: desktop_only, primitive: FieldRow}
  # The line drawn with an AI assistant (transport.agent_mode_hint): the radio settings are this device's, not the
  # AI assistant's (its words, gap `hint-words`). Before the mode is probed isAgentMode() answers true (CIRISApp.kt),
  # so the line is drawn then too; the context has no unprobed mode, so that is not modelled.
  - {id: agent_hint, primitive: FieldRow, present: "mode = agent"}
  # The Apply, confirmed: the values it writes, and that they replace what is saved (gap `apply-no-sheet`: the
  # Kotlin's Apply writes at once). One sheet for the whole loop of PUTs.
  - id: apply_sheet
    primitive: ConfirmSheet
    while: form
    shows: [enabled, serial_port, frequency, bandwidth, spreading_factor, coding_rate, tx_power]
    confirm:
      - issue: apply
        on_ok:      [{set: {apply_note: saved}}]
        on_refused: [{set: {apply_note: refused}}, {ask: radio}]
        on_fail:    [{set: {apply_note: unknown}}, {ask: radio}]
  # What the last Apply came to.
  - {id: apply_saved,   primitive: FieldRow, present: "apply_note = saved"}
  - {id: apply_refused, primitive: FieldRow, present: "apply_note = refused", was: transport_save_error}
  - {id: apply_unknown, primitive: FieldRow, present: "apply_note = unknown"}
```

```yaml csd:acts
acts:
  # Not a press: both reads are asked when the screen opens (CIRISApp.kt, Screen.Transport -> startPolling).
  - {id: entry, present: "identity = idle", effect: [{ask: identity}, {ask: radio}]}
  # Refresh (TransportScreen.kt:76-81): both reads again. Never disabled.
  - {id: refresh, effect: [{set: {apply_note: none}}, {ask: identity}, {ask: radio}]}
  # Apply (TransportScreen.kt:240-254), while the form holds the read-back's answer: it puts the values in front of
  # the person, and the PUTs are sent only from the sheet's confirm (gap `apply-no-sheet`). Disabled while the last
  # Apply is out, and says so.
  - id: apply
    present: form
    enabled: "apply != pending"
    reason: mobile.settings_saving
    was: btn_radio_apply
    effect: [{set: {apply_note: none}}, {open: apply_sheet}]
```

**Reading the blocks.** The two cards are two reads. "Current transports" is
loading while the identity read is out, the read-failure block when it failed,
and otherwise the address and the capabilities, with the peer counts beside
them for the node's operator. A count the node says is not a reading
(`peer_counts_standing` other than `measured`) is a dash, never `0`; a caller
who is not the operator gets no count and no peers row. A measured zero is the
card's `empty`: an address, and nobody reachable yet. The radio form is the
answer to the read-back: it is drawn, and Apply with it, only once the node
said what is saved, so Apply can never write values nobody read. A refused
read-back draws the node's reason, a failed one the read-failure block. Apply
puts the values in front of the person and writes them only from that sheet's
confirm, and is disabled while it is out. Each saved key is replaced by a
supersede of the node's own row at `self`, which CC's cell confirms only when
it widens; the gate cannot read that yet and reads a supersede by the cell's
boolean, so the sheet is the model's known over-confirmation for this cut, and
it leaves the card when the gate reads `by_scope_change`. Saved
says so; a refusal draws the node's reason and reads the saved values back,
because the keys before the refused one were written; no answer says that it is
not known what was saved, and reads them back too. Refresh asks both reads
again and clears the line about the last Apply.

**What the model leaves out** (`CSD5.md` §6, and these):

* *The values.* What the read-back fills in, and what is typed, are text; the
  model keeps blank or filled. That a numeric field holds digits only
  (`TransportViewModel.kt:133-137`), that a blank number is not written, and
  that the node clamps out-of-range numbers to its defaults
  (`config_reconcile.rs`, `radio_u32` / `radio_u8`) are not modelled.
* *Seven requests as one write.* Apply is one write with one outcome, behind
  one sheet; which key the loop stopped at, and that a key never saved is a
  first claim (an attest) where a saved one is a supersede, are not modelled.
  The read-back after a refusal or no answer is what shows what was written.
* *The key boundary.* `key_boundary:{scope}` (§2) has no read: the node does
  not send it (`blocked_by: CIRISServer#670`), so nothing of it is in the
  blocks.
* *Placement.* The shell reaches the screen from More › this device
  (CSD-149 §2.7). That door is not an act of this card. CSD-051's row (More ›
  this device › Global Commons) opens the Network hub, not this screen, and no
  tile on that hub opens Transport (CSD-051 §2.1).

The old tags, and what CSD/5 derives for them (`check_csd5.py --tags CSD-031`
prints the same):

| derived (this model) | the Kotlin today |
|---|---|
| `card_transport_page` | `screen_transport` (`:55`), the shell's screen tag |
| `card_transport_current`, `card_transport_radio` | the same names (`:87`, `:144`) |
| `state_transport_facts` (value: the state), `__loading`, `__error` | none says the state (gap `facts-state-untagged`); `transport_loading` (`:92`), `transport_error` and `transport_not_on_this_node` (`ReadFailureBlock`, `:105-110`) |
| `txt_transport_address`, `stat_transport_peers`, `txt_transport_capabilities` | `row_transport_address`, `row_transport_peers`, `row_transport_capabilities` (`:120-136`) |
| `state_transport_saved` and its states | none: the read-back draws nothing (gap `form-before-read-back`) |
| `opt_transport_enabled` | `row_radio_enabled` and `toggle_radio_enabled` (`:147`, `:158`) |
| `input_transport_serial_port`, `_frequency`, `_bandwidth`, `_spreading_factor`, `_coding_rate`, `_tx_power` | `input_radio_serial_port`, `input_radio_frequency`, `input_radio_bandwidth`, `input_radio_spreading_factor`, `input_radio_coding_rate`, `input_radio_tx_power` (`:162-208`) |
| `txt_transport_desktop_only`, `txt_transport_agent_hint` | none: two untagged lines (`:211-226`; gap `lines-untagged`) |
| `txt_transport_apply_saved`, `txt_transport_apply_refused`, `txt_transport_apply_unknown` | the untagged saved line (`:236`); `transport_save_error` (`:233`), drawn for a refusal and for no answer alike (gap `apply-outcomes`) |
| `btn_transport_refresh` | the same name (`:78`) |
| `btn_transport_apply` | `btn_radio_apply` (`:243`) |
| `sheet_transport_apply_sheet` and its confirm and cancel | none: Apply writes at once (gap `apply-no-sheet`) |
| `btn_transport_entry` | none: not a press |

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than §2 and §2.1
say, with a pattern that holds while it is so. Closing a gap deletes its entry
in the same commit.

```yaml csd:code_gaps
- id: facts-state-untagged
  card: 'the identity block is in exactly one state and says which (state_transport_facts, whose value is the state): idle, loading, error, empty or populated; a measured zero is empty, drawn as "Nobody reachable yet" beside the address (section 2, csd:states)'
  code: 'no tag carries the block''s state, and a measured zero is drawn as "0 (0 canonical)" in the populated card; there is no empty state'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TransportScreen.kt
  open_until: 'state_transport_facts'
- id: idle-drawn-as-unavailable
  card: 'before the first read answers the block is idle, then loading; it guesses at no cause'
  code: 'with no identity, no failure and isLoading not yet set (the first frame, before startPolling''s coroutine runs) the card draws transport.unavailable, "Transport facts unavailable (device degraded?)", a guess at a cause, and the code fallback says "node"'
  issue: 'CIRISClient#712'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TransportScreen.kt
  open_while: 'transport\.unavailable'
- id: loading-not-drawn
  card: 'while the identity read is out the block is loading, and nothing of an earlier answer is drawn (CSD/5 L3)'
  code: 'the spinner is drawn only while isLoading is set and no identity was ever read, so a refresh keeps the last address and counts drawn as the answer until the new one lands'
  issue: 'CIRISClient#712'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TransportScreen.kt
  open_while: 'state\.isLoading && identity == null'
- id: failure-keeps-answer
  card: 'a read that failed is the error block, whatever was read before (CSD/5 L3)'
  code: 'withLoadFailure sets loadFailure and keeps identity, and the screen draws identity first: a refresh that fails leaves the last answer on screen and draws no failure at all'
  issue: 'CIRISClient#712'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/TransportViewModel.kt
  open_while: 'copy\(isLoading = false, loadFailure = ReadFailure\.of\(e\)\)'
- id: answer-outlives-visit
  card: 'each time the screen opens it has asked nothing yet: no identity and no form is drawn until this visit''s reads answer'
  code: 'the view model is the app''s (CIRISApp.kt, `viewModel { TransportViewModel(apiClient) }`) and leaving only resets the start flag, so the next visit draws the last visit''s identity, failure and form, edits included, until this visit''s reads land'
  issue: 'CIRISClient#701'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 'viewModel \{\s*ai\.ciris\.mobile\.shared\.viewmodels\.TransportViewModel\(apiClient\)'
- id: not-reported-on-404
  card: 'GET /v1/federation/identity is the node''s and always served (CIRISServer src/federation_surface.rs:104-113), so a 404 is a read that failed, drawn as the error block'
  code: 'ReadFailure.of reads the 404 in "Federation identity fetch failed: 404 Not Found" as not on this node and draws mobile.transport_not_on_this_node, "This device doesn''t report its transports"'
  issue: 'CIRISClient#712'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TransportScreen.kt
  open_while: 'mobile\.transport_not_on_this_node'
- id: counts-withheld-drawn-as-failed
  card: 'an answer with no peer counts (a caller that is not the node''s operator, federation_surface.rs:150-157) draws the address and the capabilities and no peers row; an answer whose signer_key_id is null draws the address as not sent'
  code: 'FederationIdentity requires peer_count_total, peer_count_canonical and a non-null signer_key_id, so either answer fails to decode and the whole card is drawn as a read that failed'
  issue: 'CIRISClient#712'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/federation/FederationIdentity.kt
  open_while: 'val peerCountTotal: Int,'
- id: peers-not-a-reading-drawn
  card: 'a peer count the node says is not a reading (peer_counts_standing mesh_not_running or store_unavailable) is drawn as a dash, never as 0 (CSD/5 L4; FederationIdentity.peerCountReading)'
  code: 'the peers row draws peerCountTotal and peerCountCanonical as numbers whatever the standing says, so a node whose mesh is not running reads "0 (0 canonical)"'
  issue: 'CIRISClient#712'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TransportScreen.kt
  open_while: '\$\{identity\.peerCountTotal\} \(\$\{identity\.peerCountCanonical\} canonical\)'
- id: form-before-read-back
  card: 'the radio form (switch, six fields, Apply) is the answer to the read-back of GET /v1/config: it is drawn only once the node listed what is saved (state_transport_saved populated); before that the block is loading, a refusal draws the node''s reason (config.node_unowned, config.not_owner, config.missing_bearer, config.invalid_session), a failure the read-failure block, so Apply never writes values nobody read'
  code: 'the form and Apply are drawn from the start with built-in values; a read-back that fails or is refused is only logged and leaves them, and Apply then writes them over what the node had saved. radioConfigRead is set and never read by the screen'
  issue: 'CIRISClient#712'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TransportScreen.kt
  open_until: 'state_transport_saved'
- id: form-defaults-not-the-nodes
  card: 'a key nothing has saved is not drawn as a value the node does not run: the node runs its baked defaults for an unset key (915 MHz, SF 7, CR 5, 17 dBm; CIRISServer src/config_reconcile.rs:262-269), which no route serves. Open, CIRISServer and this client to decide: the node serves its resolved radio values, or the form draws an unset key as unset'
  code: 'TransportScreenState starts the form at 868 MHz, so on a node with nothing saved the form shows a frequency the node is not using, and Apply writes it'
  issue: 'CIRISClient#712'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/TransportViewModel.kt
  open_while: 'val frequencyHz: String = "868000000"'
- id: enabled-written-first
  card: 'until the node takes the radio''s parameters together (section 6, item 3), net.radio.enabled is written LAST, so a refusal part-way never leaves the radio switched on with parameters the owner did not choose'
  code: 'radioConfigValues puts net.radio.enabled first, and the loop stops at the first refusal'
  issue: 'CIRISClient#712'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/TransportViewModel.kt
  open_while: '(?s)out \+= TransportViewModel\.KEY_ENABLED to .*TransportViewModel\.KEY_FREQUENCY_HZ to s\.frequencyHz'
- id: apply-outcomes
  card: 'what Apply came to is one of three lines: saved; refused, with the node''s reason by its id (reason_id, or error: delegation_denied), and the saved values read back; no answer, "it isn''t known what was saved", and the saved values read back (CSD/5 L3)'
  code: 'a refusal and no answer are both drawn as transport_save_error, "Failed to save radio configuration: API error: HTTP N", English built in code with the exception''s text; nothing is read back, so after a refusal part-way the form shows the person''s values as if none were written. The saved line has no tag, and Refresh clears the error line and leaves the saved one'
  issue: 'CIRISClient#712'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/TransportViewModel.kt
  open_while: 'error = "Failed to save radio configuration: \$\{e\.message\}"'
- id: apply-no-sheet
  card: 'Apply puts the values it writes in front of the person (the ConfirmSheet apply_sheet) and the PUTs are sent only from its confirm: a saved key is replaced by a supersede, and the gate reads a supersede by its cell''s boolean (CSD5.md section 4). CC''s cell confirms a supersede only when it widens the row''s scope, and a config row stays at self, so when the gate reads by_scope_change this sheet leaves the card and the gap closes with it'
  code: 'Apply calls applyRadioConfig at once and the PUTs go out with no sheet'
  issue: 'CIRISClient#728'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TransportScreen.kt
  open_until: 'sheet_transport_apply'
  decides: 'CIRISConstitution (the gate reading by_scope_change, after the cut)'
- id: hint-words
  card: 'the line drawn with an AI assistant says the radio settings are this device''s, in the words a person reads ("this device", "AI assistant")'
  code: 'transport.agent_mode_hint reads "This node is in agent mode; transport config applies to the underlying node." in the bundle, and the code''s fallback says the same'
  issue: 'CIRISClient#712'
  where: client/androidApp/src/main/assets/localization/en.json
  open_while: 'This node is in agent mode'
- id: apply-reason
  card: 'Apply, disabled while the last Apply is out, says why (mobile.settings_saving)'
  code: 'Apply is disabled with a spinner in it and no words'
  issue: 'CIRISClient#712'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TransportScreen.kt
  open_until: 'mobile\.settings_saving'
- id: lines-untagged
  card: 'the desktop-only line is txt_transport_desktop_only and the line drawn with an AI assistant is txt_transport_agent_hint'
  code: 'both are bare Text with no tag, so a flow cannot assert either (section 5 asks it to assert the hint)'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TransportScreen.kt
  open_until: '(?s)\A(?=.*txt_transport_desktop_only)(?=.*txt_transport_agent_hint)'
- id: words-built-in-code
  card: 'every word the screen draws is in the person''s language, from the bundle'
  code: 'the saved line ("Radio configuration saved") and the word "canonical" in the peers row are English built in code (section 6, item 6)'
  issue: 'CIRISClient#712'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/TransportViewModel.kt
  open_while: 'successMessage = "Radio configuration saved"'
- id: radio-apply-runs-while-greyed
  card: 'Apply sends the radio settings once; while they are being saved it does nothing'
  code: 'only the button gets `enabled`, so its test modifier''s own press stays on: the keyboard, a mouse on the control''s rim and the test server''s /click run it while it is greyed (a touch does not). btn_radio_apply then writes the same settings again, and TransportViewModel.applyRadioConfig has no guard'
  issue: 'CIRISClient#629'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TransportScreen.kt
  open_while: 'testableClickable\("btn_radio_apply"\) \{'
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| address, peers, capabilities | `GET /v1/federation/identity` | CIRISServer | live (`/v1/federation/identity`); read from `LOCAL_NODE_URL`, not `baseUrl` (`CIRISApiClient.kt:1719-1730`) |
| radio config write | `PUT /v1/config/{key}` ×7 | **both** | live; owner-gated |
| radio config read-back | `GET /v1/config` | **both** | live |
| the agent's own federation address (Edge `signer_key_id`, `available=false` when Edge is off) | `GET /v1/system/federation` | CIRISAgent (`routes/system/health.py:912`, OBSERVER) | live, **not called** — the brain's answer to the question the first row asks the node; on an agent build the two can differ and the card shows only the node's |
| the edge event stream | `GET /v1/federation/events/{channel}` (SSE) | CIRISServer `src/federation_surface.rs:703` | live — called, **but from the network hub's tiles, not this card** (`FederationEventStream.kt:91`; cited in CSD-051). The route-coverage report places it here |
| the key-boundary attestation | `GET /v1/federation/identity` — **unconfirmed** | CIRISServer | blocks `building` for `transport_key_boundary` |

This card's contract is the node's.

## 4. Flow (how)

Open More › this device › Transport.

```yaml
expect:
  state: populated
  visible: [screen_transport, card_transport_current, row_transport_address, row_transport_peers]
```

Enable the radio and fill the form.

```yaml
expect:
  visible: [card_transport_radio, toggle_radio_enabled, input_radio_serial_port, input_radio_frequency, btn_radio_apply]
```

Apply.

```yaml
expect:
  state: populated
  number: {input_radio_frequency: {min: 137000000, max: 1020000000}}
```

Refresh against a node that is down.

```yaml
expect:
  state: error
  visible: [transport_error]
  absent: [transport_no_peers]
```

The last block fails today.

## 5. QA plan

**Platforms.** All five for the read half. The radio form persists on every
platform and *activates* only on desktop (a sandboxed mobile node cannot open
a serial port), which the screen already explains with a hint; the flow drives
the form on all five and asserts the hint on the four where it applies.

**Not tested here.** That the radio comes up. No RNode hardware in CI, and the
gate must not pretend a persisted config is a working radio — the screen's own
hint makes the same distinction and is the right model.

## 6. Card vs API vs CC — the delta

1. **Placement and build flag are right.** Node-owned data, node-owned write,
   shown on both builds. No change.
2. **The best tag coverage in this area** — fifteen real tags including the
   only `screen_*` tag on any of the twelve cards, and one per radio field.
   Loading and error now have tags (`transport_loading`, `transport_error`);
   what is still missing is a tag that says the state, and the empty state
   (§2.2, gap `facts-state-untagged`).
3. **The seven-write apply is not atomic, and this one has a physical
   consequence.** `applyRadioConfig` (`TransportViewModel.kt:148`–`170`) issues
   seven independent `PUT /v1/config/{key}` calls in sequence. A failure on
   the third leaves `net.radio.enabled = true` persisted with a stale
   frequency and power. On a desktop node that activates the radio, that is a
   transmitter running on parameters the owner did not choose. **Ask
   (CIRISServer): a batch config write, or a `net.radio.*` document write, so
   the radio's parameters land together or not at all.** Without one, the
   client should write `enabled` LAST.
4. **No band or power guidance.** `input_radio_frequency` and
   `input_radio_tx_power` are free integers filtered to digits
   (`TransportViewModel.kt:133`, `:137`). The lawful band and ceiling are
   jurisdictional. The app already knows the owner's ground (CSD-022's
   location section), so this is joinable.
5. **CC gap — ask (CIRISServer/CIRISEdge).** Return the `key_boundary:transport`
   self-report on `GET /v1/federation/identity`, so this screen can show that
   the transport identity is a distinct key the federation key authorized
   rather than the federation key itself (CC 4.4.3.4.3 AV-17). It is one row,
   and it is the difference between "trust us" and a visible boundary.
6. **Two hardcoded English strings.** `"Radio configuration saved"` and
   `"Failed to save radio configuration: …"` (`TransportViewModel.kt:161`,
   `:166`) — every other string on this screen goes through
   `localizedString(...)` with an English `.ifEmpty { }` fallback.

## 7. Review — runtime group

Card checked against CIRISAgent `main` and CIRISServer `main`. Tests: `client/shared/src/desktopTest/.../viewmodels/RuntimeGroupReviewTest.kt`.

**Duplicate pair (Transport ↔ Config CSD-023): two doors onto one store, kept**
— see CSD-023 §7 for the reasoning. Transport is the typed door onto seven node
keys; Config is the untyped door onto the whole store.

**Closed**
- *Host.* The radio keys are written to the node
  (`TransportViewModel(nodeUrl = { LOCAL_NODE_URL })`), never `$baseUrl`, which
  on a with-agent install is the AGENT, where nothing reads them.
- *Types.* A boolean, a string and five integers (`radioConfigValues`), never
  strings: the node does not coerce, so a string key falls back to its default.
  A blank number is not written.
- *Every key is written.* CSD-023's parser reads the node's bare PUT response,
  so the loop does not abort after the first key that succeeds. It still stops
  at the first key the node refuses (§2.2, gaps `enabled-written-first`,
  `apply-outcomes`).
- *Read back.* `loadRadioConfig` fills the form from the node (the node's
  default is 915 MHz), so Apply never overwrites the saved values with
  hard-coded defaults.

**Still open**
- The "Current transports" card shows federation capabilities, not transports:
  `GET /v1/federation/identity` does not name them. `blocked_by: CIRISServer#670`.
- `peer_counts_standing` is dropped by the client model.

**Stage:** building → building.
