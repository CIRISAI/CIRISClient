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
(`screen_transport`, `TransportScreen.kt`).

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
empty:     {tag: state_transport_facts__empty, renders: "Nobody reachable yet — `transport.no_peers`, beside the address and 0 (0 canonical): zero peers, counted, on a fresh node. Distinct from a failed read: a node that just started has an address and no peers, which is normal."}
loading:   {tag: transport_loading, renders: "TransportScreen.kt — a spinner and 'Loading…' in the card whenever the read is out: the first one, a refresh and the next visit alike. Nothing of an earlier answer stands beside it."}
error:     {tag: transport_error, renders: "TransportScreen.kt — `ReadFailureBlock(tagPrefix = \"transport\")`: the bundle's 'couldn't read this', whatever was read before. A 404 is this too: every node serves the route."}
```

**The error sentence was both collapsed and speculative.** One branch covered a
404, a 500, a timeout and a node that genuinely has no identity, and it
guessed at the cause with a question mark. CSD/3 §2.2 requires `error` to be
distinguishable from `empty`; the CC 3.4.3 reading is sharper still — a
substrate-self-report that could not be read is not a degraded substrate, it is
an unread one, and the difference is the whole value of a self-report. A failed
read now draws the shared read-failure block, and before the first read lands
the card guesses at nothing.

### 2.1 The screen as a function of its inputs (CSD/5)

Two reads and one write, on the node this device runs (`LOCAL_NODE_URL`, never
the AI assistant). The screen asks both reads when it opens and on Refresh:
`GET /v1/federation/identity` for the "Current transports" card, and
`GET /v1/config?prefix=net.radio.` for the values the radio form was saved
with. Apply writes the form back as up to seven `PUT /v1/config/{key}`. What
each can answer is CIRISServer v0.7.5's, read from source and cited in the
comments; none of it was observed on a node for this card.

**The screen reads `mode`.** The only thing it changes is one line under the
radio form (`transport.radio_this_device`, drawn when `isNodeMode` is false,
`CIRISApp.kt` passes `!isAgentMode()`). Every call goes to the node either way.

```yaml csd:inputs
# `mode` is the app's probed mode (CIRISApp.kt, Screen.Transport, `isNodeMode = !isAgentMode()`): with an AI
# assistant one line more is drawn under the radio form. Nothing else on the screen depends on it.
context: [mode]
local:
  # The radio form. Each value is what the read-back of GET /v1/config filled in (TransportViewModel.loadRadioConfig),
  # edited by the person; a text is blank or filled in the model (CSD5 section 6, item 4). The form is the read-back's
  # answer: it lasts while that answer is held, and a new read fills it again (a refresh or a new visit over an edit
  # puts the saved values back). A key nobody saved is drawn as that: its field is blank, and the switch is off, which
  # is what the node runs. The node has its own values for the others (CIRISServer src/config_reconcile.rs:262-269) and
  # serves them nowhere, so the form shows none of them.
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
  #     (FederationIdentity.peerCountsMeasured).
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
  # radioConfigValues): net.radio.serial_port (string), then each of .frequency_hz, .bandwidth_hz, .spreading_factor,
  # .coding_rate, .tx_power_dbm that is filled (i64), and .enabled (bool) LAST, so that a refusal part-way never leaves
  # the radio switched on with values the owner did not choose. The first answer that is not 2xx stops the loop.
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
  # The page (TransportScreen.kt).
  - {id: page, primitive: CardShell, was: screen_transport}
  # "Current transports".
  - {id: current, primitive: CardShell}
  # What the identity read came to. `empty` is the card's own state (section 2, csd:states): a measured zero, an
  # address and nobody reachable yet. A 404 is `error`: every node serves the route (compose.rs:1533).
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
    was_why: "ReadFailureBlock has a second tag, for a route the device does not serve. Every node serves this one, so a 404 is a read that failed (PageRead.servedEverywhere) and the second tag is never drawn"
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
  # "Radio (LoRa / RNode)".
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
    was: {error: [transport_saved_error, transport_saved_not_on_this_node]}
    was_why: "the same: every node serves GET /v1/config, so the second tag ReadFailureBlock makes is never drawn"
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
  # What an empty number means (transport.radio_empty_kept): it isn't saved, and the node keeps the value it already uses.
  - id: empty_kept
    primitive: FieldRow
    present: "form and (frequency = blank or bandwidth = blank or spreading_factor = blank or coding_rate = blank or tx_power = blank)"
  # "Radio support is desktop-only …" (transport.radio_desktop_only), always drawn.
  - {id: desktop_only, primitive: FieldRow}
  # The line drawn with an AI assistant (transport.radio_this_device): the radio settings are this device's, not the
  # AI assistant's. Before the mode is probed isAgentMode() answers true (CIRISApp.kt), so the line is drawn then too;
  # the context has no unprobed mode, so that is not modelled.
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
  # Refresh: both reads again. Never disabled.
  - {id: refresh, effect: [{set: {apply_note: none}}, {ask: identity}, {ask: radio}]}
  # Apply, while the form holds the read-back's answer: it puts the values in front of
  # the person, and the PUTs are sent only from the sheet's confirm (gap `apply-no-sheet`). Disabled while the last
  # Apply is out, and says so.
  - id: apply
    present: form
    enabled: "apply != pending"
    reason: mobile.settings_saving
    slots: [reason]
    was: {root: btn_radio_apply, reason: btn_radio_apply__reason}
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
said what is saved, so Apply can never write values nobody read. A key nobody
saved is an empty field, and a line under the fields says what an empty number
means: it isn't saved, and the device keeps the value it already uses. A refused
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
  (`TransportViewModel.kt`), that a blank number is not written (the screen says
  so, `empty_kept`, and after a save that left one out it reads the saved values
  back, so the field shows the one the node kept), and that the node clamps
  out-of-range numbers to its defaults (`config_reconcile.rs`, `radio_u32` /
  `radio_u8`) are not modelled.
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
| `card_transport_page` | `screen_transport`, the shell's screen tag |
| `card_transport_current`, `card_transport_radio` | the same names |
| `state_transport_facts` (value: the state), `__loading`, `__error`, `__empty` | the same root and `__empty`; `transport_loading`, and `transport_error` (`ReadFailureBlock`) |
| `txt_transport_address`, `stat_transport_peers`, `txt_transport_capabilities` | `row_transport_address`, `row_transport_peers`, `row_transport_capabilities` |
| `state_transport_saved` (value: the state), `__loading`, `__error`, `__refused` | the same names; `transport_saved_error` (`ReadFailureBlock`) for `__error` |
| `opt_transport_enabled` | `row_radio_enabled` and `toggle_radio_enabled` |
| `input_transport_serial_port`, `_frequency`, `_bandwidth`, `_spreading_factor`, `_coding_rate`, `_tx_power` | `input_radio_serial_port`, `input_radio_frequency`, `input_radio_bandwidth`, `input_radio_spreading_factor`, `input_radio_coding_rate`, `input_radio_tx_power` |
| `txt_transport_empty_kept`, `txt_transport_desktop_only`, `txt_transport_agent_hint` | the same names |
| `txt_transport_apply_saved`, `txt_transport_apply_refused`, `txt_transport_apply_unknown` | the same names for the saved and the unknown line; `transport_save_error` for the refusal |
| `btn_transport_refresh` | the same name |
| `btn_transport_apply` | `btn_radio_apply`, and `btn_radio_apply__reason` while it is off |
| `sheet_transport_apply_sheet` and its confirm and cancel | none: Apply writes at once (gap `apply-no-sheet`) |
| `btn_transport_entry` | none: not a press |

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than §2 and §2.1
say, with a pattern that holds while it is so. Closing a gap deletes its entry
in the same commit.

```yaml csd:code_gaps
- id: apply-no-sheet
  card: 'Apply puts the values it writes in front of the person (the ConfirmSheet apply_sheet) and the PUTs are sent only from its confirm: a saved key is replaced by a supersede, and the gate reads a supersede by its cell''s boolean (CSD5.md section 4). CC''s cell confirms a supersede only when it widens the row''s scope, and a config row stays at self, so when the gate reads by_scope_change this sheet leaves the card and the gap closes with it'
  code: 'Apply calls applyRadioConfig at once and the PUTs go out with no sheet'
  issue: 'CIRISClient#728'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TransportScreen.kt
  open_until: 'sheet_transport_apply'
  decides: 'CIRISConstitution (the gate reading by_scope_change, after the cut)'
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
  absent: [state_transport_facts__empty]
```

## 5. QA plan

**Platforms.** All five for the read half. The radio form persists on every
platform and *activates* only on desktop (a sandboxed mobile node cannot open
a serial port), which the screen already explains with a hint; the flow drives
the form on all five and asserts the hint on the four where it applies.

**Tested below the screen.** `TransportWireTest` (both reads and the Apply over a
real socket), `TransportScreenDrawnTest` (what is drawn in each state) and
`TransportStateTest` (the states' words, the order of the writes).

**Not tested here.** That the radio comes up. No RNode hardware in CI, and the
gate must not pretend a persisted config is a working radio — the screen's own
hint makes the same distinction and is the right model.

## 6. Card vs API vs CC — the delta

1. **Placement and build flag are right.** Node-owned data, node-owned write,
   shown on both builds. No change.
2. **The best tag coverage in this area** — fifteen real tags including the
   only `screen_*` tag on any of the twelve cards, and one per radio field.
   Loading, error and the empty state have tags (`transport_loading`,
   `transport_error`, `state_transport_facts__empty`), and each block's own tag
   says its state.
3. **The seven-write apply is not atomic, and this one has a physical
   consequence.** `applyRadioConfig` (`TransportViewModel.kt`) issues
   seven independent `PUT /v1/config/{key}` calls in sequence. The client writes
   `net.radio.enabled` LAST, so a failure part-way never switches the radio on;
   but on a node whose radio is on already, a failure on the third leaves the
   new frequency saved beside the old bandwidth and power, a transmitter running
   on a mix the owner did not choose. **Ask
   (CIRISServer): a batch config write, or a `net.radio.*` document write, so
   the radio's parameters land together or not at all.**
4. **No band or power guidance.** `input_radio_frequency` and
   `input_radio_tx_power` are free integers filtered to digits
   (`TransportViewModel.kt`). The lawful band and ceiling are
   jurisdictional. The app already knows the owner's ground (CSD-022's
   location section), so this is joinable.
5. **CC gap — ask (CIRISServer/CIRISEdge).** Return the `key_boundary:transport`
   self-report on `GET /v1/federation/identity`, so this screen can show that
   the transport identity is a distinct key the federation key authorized
   rather than the federation key itself (CC 4.4.3.4.3 AV-17). It is one row,
   and it is the difference between "trust us" and a visible boundary.
6. **Ask (CIRISServer): the values the radio runs on.** A key nobody saved is
   drawn as unset, because no route says which value the node uses instead
   (`src/config_reconcile.rs:262-269`: 915 MHz, SF 7, CR 5, 17 dBm). Served, the
   form could show them, and an owner could see what the radio transmits on
   before changing it.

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
  so the loop does not abort after the first key that succeeds. It stops at the
  first key the node refuses, says why, and reads the saved values back.
- *Read back.* `loadRadioConfig` fills the form from the node, and there is no
  form before it answered, so Apply never overwrites the saved values with
  values nobody read.

**Still open**
- The "Current transports" card shows federation capabilities, not transports:
  `GET /v1/federation/identity` does not name them. `blocked_by: CIRISServer#670`.

**Stage:** building → building.
