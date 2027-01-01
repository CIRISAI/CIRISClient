# CSD-025 — System (is this node well, and how do I know)

**CSD**: CSD-025 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, "This node"
**Flow**: unwritten — the tags below are the contract the flow will drive

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can ask their node how it is and get an answer that separates "I am
unwell" from "I could not read myself" from "you are not allowed to ask" from
"no answer came", and none of them is ever drawn as another, or as a healthy
zero.**

This is the surface that turns "nothing is arriving" into a signal a human
sees (CIRISServer `FSD/RCA_INGEST_REJECTION_2026-08-05.md`: a trace plane can
be dead for days while every layer is individually right).
`NodeOperatorState.kt`'s header states the rule this screen keeps — no field is
nullable-because-convenient, and a standing token this client does not
recognise parses to `null` rather than to a healthy default. The node keeps the
same rule in its v62 rebuild of the read: every value says where it came from,
and a reading that failed says so by name (`{"unreadable": "<why>"}`), never a
comforting 0 (CIRISServer `src/operator_surface.rs`, 0.6 rev 20).

CC 3.4.3 (`system`, the substrate-self-report reservations, at the pinned
CIRISConstitution `6fb9dae`) is the constitutional basis: `system:*` and the
substrate families of CC 3.1.3 and CC 3.1.4 are a node's reports about itself,
signed by the node the row is about, which holds `infra:attest` from its owner;
a row on these prefixes from any other signer concludes nothing. So what this
screen draws from the node's reading is the node speaking about itself, and it
is drawn as that: in the node's own tokens or the person's words for them, never
as a verdict of the client's.

## 2. Surface (what)

```yaml csd:surface
surface: system
screen: System
```

Under the destinations shell every app draws (CSD-149, CIRISClient#547),
System is under More, this device (CSD-149 §2.7): `nav_map.hops_for` derives
`destination_more -> nav_more_device -> nav_epistemic_system`. Not agent-only
(`ShellEntry.MORE_DEVICE` lists every card on every build), and correctly so: `GET /v1/node/state` and `GET /v1/system/health`
are the node's, and the node's reading is the reason this screen exists.

```yaml csd:shows
registry_sha256: 2143184473b97c5f807422276788a54a78a41798e68b720decd4dea968e125da
fields:
  - ceg: "system:*"
    use: display-only
    type: "enum[green,yellow,red,unknown]"
    example: "yellow"
    renders: "a 0.5 node's headline band plus its raw wire token (OperatorBand). CC 3.4.3: only the node the row is about, holding infra:attest from its owner, signs this family, so the band IS the node speaking about itself."
    tag: node_state_headline
  - ceg: x_private:node_state_planes
    use: display-only
    type: "list[string]"
    example: ["node", "owner", "mesh", "rooms", "disk", "lifecycle"]
    renders: "an edition-2 node's reading: one card per block it sent, each a title over lines of fact and value, or the sentence that it could not be read and the reason the node gave ({unreadable: why}), never a 0 nobody counted (CIRISServer src/operator_surface.rs; section 2.1, reading the blocks)"
    tag: "card_system_plane.*"
  - ceg: x_private:standing_token_unknown
    use: display-only
    type: "list[string]"
    example: ["quiescent_pending"]
    renders: "the signals a 0.5 node could not compute, each named, rendered instead of a green default (NodeOperatorState.kt header rule)"
    tag: node_state_unknown_list
  - ceg: "trace_summary:{kind}"
    bind: {kind: plane}
    use: display-only
    type: string
    example: "dark"
    renders: "Traces: holds some, none recent — a 0.5 node's trace plane standing, kept as three separable zeroes (`unreadable` / `never_admitted` / `dark`) rather than one empty state. CC 3.4.5 makes trace summaries pro-self."
    tag: node_state_trace_plane
  - ceg: "detection:hash_chain_integrity"
    use: display-only
    type: float
    example: 1.0
    renders: "a 0.5 node's ingest plane integrity reading, inside node_state_ingest"
    tag: node_state_ingest
  - ceg: "corpus_health:n_eff_measurable"
    use: display-only
    type: float
    example: 0.42
    renders: "Distinct signers — how many independent voices the corpus actually has (operator_ui.distinct_signers), among a 0.5 node's signals"
    tag: node_state_signals
  - ceg: x_private:absent_sources
    use: display-only
    type: "list[string]"
    example: ["edge", "verify"]
    renders: "Two of the four sources contributed nothing — with each one's stated reason, never a blank. `OperatorSource.present = false` means 'contributed NOTHING', not 'read clean'."
    tag: node_state_absent_sources
  - ceg: x_private:environmental_cost
    use: display-only
    type: float
    example: 0.0184
    renders: "Cost Last Hour $ 0.02 · CO2 Last Hour 0.004 kg · Energy Last Hour 0.0120 kWh (the labels mobile.telemetry_cost_hour, mobile.telemetry_co2_hour, mobile.telemetry_energy_hour; the units mobile.unit_dollars, mobile.unit_kg, mobile.unit_kwh) — AGENT-ONLY (§3)"
    tag: system_environmental
  - ceg: x_private:channels
    use: display-only
    type: "list[string]"
    example: ["discord:general"]
    renders: "Where it is listening — `GET /v1/agent/channels`. AGENT-ONLY (§3)."
    tag: "row_system_channel.${channel.channelId}"
```

```yaml csd:states
populated: {tag: state_system_node_state, renders: "the node's reading; the tag's value is 'populated'. From an edition-2 node, one card per block the node sent (card_system_plane.*). From a 0.5 node, 0.5's composed surface: the headline band and its wire token (node_state_headline), then the trace plane, the ingest plane and whatever else the answer carried"}
empty:     {renders: "the node's reading has no empty state: every answer carries its blocks, and a block the node could not read says so by name. Without an AI assistant the agent half is not drawn and the screen says why (system_agent_half_absent); that says what this install is, it is not an empty answer"}
loading:   {tag: node_state_loading, renders: "'Still asking' (operator_ui.reading_title, operator_ui.reading_body) while the read the opening or a press of Refresh asked is out. A timed read keeps the last answer drawn (section 2.2, poll-keeps-answer)"}
error:     {tag: state_system_node_state__error, renders: "a read that failed, with the words that fit: no answer or a timeout ('Not reached', operator_ui.unreachable_title), an answer that is not the reading, a 5xx or a bare 404 (mobile.state_read_failed, and the sentence for a cause the node named by id), or a body that does not decode or is no reading ('Answer not understood', operator_ui.malformed_title). No status and no English of the node's"}
refused:   {tag: node_state_refused, renders: "the node's no, a 401 or a 403 from its operator gate: 'Read refused' (operator_ui.refused_title), and the sentence that fits what this device sent (section 2.1, reading the blocks)"}
idle:      {tag: "proposed:state_system_node_state__idle", renders: "before the screen's first ask. The reads are asked as the screen opens, so nothing rests here"}
```

**One state per question, and the node's own words.** `NodeStateReadout` is a
sealed hierarchy (`Loading`, `Planes`, `Present`, `Refused`, `Failed`,
`Unreachable`, `Malformed`), so "the node is unwell" (0.5's band), "the node
could not read itself" (0.5's `unknown` signals, v62's named `unreadable`),
"you may not ask" (refused) and "it did not answer" (error) are never drawn
alike. Section 2.1 models it as one block with one state per outcome: the last
three are all a read that failed, one state whose words say which. What v62
changed is the answer itself: an edition-2 node sends six blocks (`Planes`) and
none of 0.5's readings (`Present`), and each is drawn as what it is.

**The AI assistant's services are not on this page.** Services (CSD-016) draws
them: how many are well, and each with its own word. The way there, on a device
with an AI assistant, is More, This AI assistant, Services
(`destination_more -> nav_more_agent -> nav_epistemic_services`). The overview
this screen reads carries their counts, and nothing here is made from them.

Every tag this card named before CSD/5 is drawn by `SystemScreen.kt` today, but
`system_channels`, which every channel row shared (each row now has its own,
`row_system_channel`), and the three cards a failed read of the node's state
used to have (`node_state_unreachable`, `node_state_malformed`,
`node_state_not_offered`), now one, `state_system_node_state__error`. The
section 2.1 view accounts for every tag that file and `SystemPlaneCards.kt`,
the six blocks' cards, draw (`check_csd5.py --tags CSD-025` prints old →
derived).

### 2.1 The screen as a function of its inputs (CSD/5)

Four reads, a block each. The screen asks the node's state
(`GET /v1/node/state`) and its health (`GET /v1/system/health`) when it opens.
On an install with an AI assistant it also asks the AI assistant's overview
(`GET /v1/telemetry/overview`) and its channels (`GET /v1/agent/channels`), which
the node passes on to it. Every 5 s while the screen is drawn the health and
the AI assistant's two reads are asked again, and the node's state every third
time (about 15 s); Refresh asks them all. Every route goes to the node
(`NodeRoutes.baseFor`, CIRISServer#1041). What each answer can be is read from
CIRISServer v0.7.5 (the node's state from v0.7.8) and CIRISAgent v3.0.13 and
cited in `csd:inputs`. The state's six blocks were recorded from two test nodes
(§5); nothing else in this section was observed on a node.

**The screen reads `mode`.** `SystemViewModel.loadSystemData` stops after the
health when no AI assistant is attached (`agentAttached`, which the screen's arm
in `CIRISApp.kt` sets from the probed `ClientMode`), and the screen then draws
`system_agent_half_absent` where the agent half would be. Until the mode is known
it draws neither. A mode that changes while the screen is open resets the agent
half and asks again (`LaunchedEffect(clientMode)`); the model takes the mode as
settled when the screen opens (CSD5 §1).

**Which answer a node sends is its edition's.** An edition-2 node (since 0.6
rev 20, CIRISServer#912) answers the state read with six blocks, `node`,
`owner`, `mesh`, `rooms`, `disk` and `lifecycle`, each with its facts or
`{"unreadable": "<why>"}`. A 0.5 node answers with
0.5's composed operator surface: a band and its headline, the trace and ingest
planes, the two edge halves and persist's signals. The client tells them apart
by what the answer holds: one of the six blocks and no band is an edition-2
answer (`models/NodePlanes.kt`), a band is 0.5's. The node's edition
(`NodeEdition`, from `GET /v1/federation/conformance`) stands over it, never the
version string: from a node known to be of edition 2 nothing is drawn as 0.5's.
An answer with neither a block nor a band is no reading, and draws `error`
("Answer not understood"). The 0.5 answer is inferred from the client's own
model of it (`models/NodeOperatorState.kt`); no 0.5 checkout was read for this
card.

```yaml csd:inputs
context: [mode]
reads:
  # GET /v1/node/state, the node's own (CIRISServer v0.7.8 src/operator_surface.rs:45-62, merged at src/compose.rs:1669-1673
  # on every node). Behind auth::operator_gate::require_operator (src/auth/operator_gate.rs:35-47): the node's own host
  # (loopback) always passes, so a desktop or phone reading its own node is never refused; anyone else needs the owner's
  # session (federation_peers::require_owner_session, src/federation_peers.rs:179-208).
  #   planes: 200, edition 2, not wrapped in {data} (operator_surface.rs:65-125): node {key_id, version, identity
  #     {started_at, ...}}, owner {owned, owner}, mesh {started, links, attributed_peers, peers, counters, ...}, rooms
  #     {count}, disk {level, free_bytes, left_bytes, cap_bytes, footprint {database, wal, logs, other}, footprint_bytes,
  #     ...} (src/disk_watch.rs:381-399), lifecycle {phase, loops_in_pass, load_pressure, cpu_level, ...}. A block the
  #     node could not read is {"unreadable": "<why>"} (:55-57, :76-78, :97, :101); a node with no mesh sends
  #     {"started": false}, and one that read no owner {"count": 0, "why": "no owner: ..."} for the rooms (:98).
  #   composed: 200, a 0.5 node's composed operator surface (CIRISServer#356, #369, #370): band, headline, unknown,
  #     sources, node_explains, carriage, receive, trace_plane, ingest, as_of. Inferred from models/NodeOperatorState.kt.
  #   declined: 401 {"error": "missing bearer session token" | "invalid or expired session"}, or 403 {"error":
  #     "federation peer sideband writes require the owner (SYSTEM_ADMIN) role"} for a session that is not the owner's
  #     (federation_peers.rs:121-123, :188-205). Prose and no id, so it is not named `refused` and nothing is keyed on it.
  # Any other answer is `failed`: the 503 {"error": "store: ..."} when the node cannot read its sessions (:206), no answer,
  # a timeout, a body that does not decode. So is a bare 404: every node this client serves mounts the route, so a 404
  # is not an answer from the node's own router.
  node_state:
    via: {verb: GET, path: /v1/node/state}
    of: []
    carries:
      answer: {type: enum, values: [planes, composed, declined]}
      # Edition 2: the block says it could not be read (the model checks one block, CSD5 section 6, item 3).
      unreadable: {type: bool, facet: data}
      # 0.5: which of the composed readings the answer carries.
      trace: {type: bool, facet: data}
      ingest: {type: bool, facet: data}
      uncomputed: {type: bool, facet: data}
      carriage: {type: bool, facet: data}
      receive: {type: bool, facet: data}
      signals: {type: bool, facet: data}
      absent: {type: bool, facet: data}
    where:
      - "node_state.answer = planes or not node_state.unreadable"
      - "node_state.answer = composed or not (node_state.trace or node_state.ingest or node_state.uncomputed or node_state.carriage or node_state.receive or node_state.signals or node_state.absent)"
  # GET /v1/system/health, the node's own and public: no gate (CIRISServer v0.7.5 src/health.rs:601-617, merged at
  # src/compose.rs:1137). 200 {data: {status: ok | degraded (src/degradation.rs:247-253), warnings, degraded_mode, role,
  # version, services, conformance, node}} (src/health.rs:102-141). With an AI assistant folded and answering, the node
  # copies four of its members in, cognitive_state among them (folded_health, :217-262, the allow-list at :258), and
  # adds agent: {folded, reachable}. It never refuses. No answer, a status but 200 and a body with no `data` are
  # `failed` (CIRISApiClient.getSystemHealth).
  health:
    via: {verb: GET, path: /v1/system/health}
    of: []
    carries:
      # The answer carries the AI assistant's cognitive state (folded, and the AI assistant answered the node).
      cognitive: {type: bool, facet: data}
  # GET /v1/telemetry/overview, the AI assistant's (CIRISAgent v3.0.13 routes/telemetry.py:682-701; AuthObserverDep, the
  # lowest role, so any signed-in session), which the node passes on: a node with an AI assistant sends every route it
  # does not serve to it (CIRISServer v0.7.5 src/compose.rs:1612-1626). Asked only with an AI assistant attached.
  #   read: 200 {data: SystemOverview} (routes/telemetry_models.py:38-79): uptime_seconds, cognitive_state, the last
  #     hour's tokens, cost, carbon and energy, tokens_24h, memory_mb, cpu_percent, disk_used_mb, the service counts. Every
  #     figure starts at 0 and stays 0 where the agent could not measure it, and cognitive_state starts UNKNOWN
  #     (telemetry.py:223, _create_empty_system_overview; :288-302, _update_resource_usage).
  #   refused: 423 {detail: {kind: stopped_by_owner, message, since}}, the owner's stop, to a caller with a valid session
  #     (middleware/held_allowlist.py:52-81; the route is not on the allowlist, :27-37). `kind` is the id.
  #   declined: 401 {detail: "Missing authorization header" | "Invalid authorization format" | "Invalid session token"}
  #     (dependencies/auth.py:169-185, :338), when the client's session gate lets it stand (SessionGate.kt). A sentence
  #     and no id. The 403 of the role check cannot be reached: every role is at least OBSERVER.
  #   limited: 429 {detail, error: rate_limit_exceeded, retry_after, message} (middleware/rate_limiter.py:300-316).
  #   not_here: a bare 404: a brain that does not serve the route sends it back to the node, which answers 404 "no such
  #     route on this node or its brain" (CIRISServer src/proxy.rs:126-129). No id.
  # Any other answer is `failed`: the agent's 500 (str(e), telemetry.py:700-701) and 503 when its telemetry or time
  # service is missing (:255-260) or it cannot judge the session (dependencies/auth.py:362-366), the node's 502 when its
  # AI assistant does not answer (src/proxy.rs:281-284), a timeout, a body that does not decode.
  telemetry:
    via: {verb: GET, path: /v1/telemetry/overview}
    of: []
    carries:
      answer: {type: enum, values: [read, refused, declined, limited, not_here], keyed_on: kind, served_by: agent}
      # The overview names a cognitive state (one the client knows: knownCognitiveState drops UNKNOWN).
      cognitive: {type: bool, facet: data}
    where:
      - "telemetry.answer = read or not telemetry.cognitive"
  # GET /v1/agent/channels, the AI assistant's (CIRISAgent v3.0.13 routes/agent.py:2280-2309; AuthObserverDep), passed on
  # by the node as the overview is. Asked only with an AI assistant attached.
  #   listed: 200 {data: {channels: [{channel_id, channel_type, display_name, is_active, created_at, last_activity,
  #     message_count}], total_count}}. Never empty: the agent adds its own API channel and the caller's API channel to
  #     whatever its adapters list, each is_active: true (_add_default_api_channels, agent.py:2244-2276).
  #   refused, declined, limited, not_here: as for the overview (the route is off the allowlist and needs a session).
  # Any other answer is `failed`: its 500 (str(e), agent.py:2307-2309), the node's 502, a timeout, a body that does not
  # decode.
  channels:
    via: {verb: GET, path: /v1/agent/channels}
    of: []
    carries:
      answer: {type: enum, values: [listed, refused, declined, limited, not_here], keyed_on: kind, served_by: agent}
defs:
  state_drawn: "node_state = ok and node_state.answer in [planes, composed]"
  planes: "node_state = ok and node_state.answer = planes"
  composed: "node_state = ok and node_state.answer = composed"
  agent_read: "mode = agent and telemetry = ok and telemetry.answer = read"
  channels_listed: "mode = agent and telemetry = ok and telemetry.answer = read and channels = ok and channels.answer = listed"
  data_out: "health = pending or telemetry = pending or channels = pending"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SystemScreen.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SystemPlaneCards.kt
instances:
  # The node's reading, first on the page (SystemScreen.kt, NodeStateSection). `refused` is the node's no, a 401 or a
  # 403 with no id: the sentence follows from what this device sent (section 2.1, reading the blocks).
  - id: node_state
    primitive: StateBlock
    of: node_state
    states:
      idle: "node_state = idle"
      loading: "node_state = pending"
      error: "node_state = failed"
      refused: "node_state = ok and node_state.answer = declined"
      populated: state_drawn
    was:
      loading: node_state_loading
      refused: node_state_refused
  # Edition 2 (NodePlaneCards): one card per block the node sent, with its facts, or the line that says it could not be
  # read and the reason the node gave.
  - {id: plane, primitive: CardShell, of: node_state, per: block, present: planes, was: "card_system_plane.$block"}
  - {id: plane_facts, primitive: FieldRow, of: node_state, per: block, present: "planes and not node_state.unreadable", was: "txt_system_plane_facts.$block"}
  - {id: plane_unreadable, primitive: FieldRow, of: node_state, per: block, present: "planes and node_state.unreadable", was: "txt_system_plane_unreadable.$block"}
  # 0.5: the headline band, then each reading the answer carried, or the line that says it carried none
  # (NodeStatePresent, TracePlaneCard, IngestCard, EdgeHalfCard, NodeSignalsCard, AbsentSourcesCard).
  - {id: headline, primitive: CardShell, of: node_state, present: composed, was: node_state_headline}
  - {id: band, primitive: Chip, of: node_state, present: composed, was: node_state_band}
  - {id: trace, primitive: CardShell, of: node_state, present: "composed and node_state.trace", was: node_state_trace_plane}
  - {id: trace_standing, primitive: Chip, of: node_state, present: "composed and node_state.trace", was: node_state_trace_standing}
  - {id: trace_absent, primitive: FieldRow, of: node_state, present: "composed and not node_state.trace", was: node_state_trace_absent}
  - {id: ingest, primitive: CardShell, of: node_state, present: "composed and node_state.ingest", was: node_state_ingest}
  - {id: ingest_standing, primitive: Chip, of: node_state, present: "composed and node_state.ingest", was: node_state_ingest_standing}
  - {id: ingest_absent, primitive: FieldRow, of: node_state, present: "composed and not node_state.ingest", was: node_state_ingest_absent}
  - {id: uncomputed, primitive: CardShell, of: node_state, present: "composed and node_state.uncomputed", was: node_state_unknown_list}
  - {id: carriage, primitive: CardShell, of: node_state, present: "composed and node_state.carriage", was: node_state_carriage}
  - {id: carriage_standing, primitive: Chip, of: node_state, present: "composed and node_state.carriage", was: node_state_carriage_standing}
  - {id: receive, primitive: CardShell, of: node_state, present: "composed and node_state.receive", was: node_state_receive}
  - {id: receive_standing, primitive: Chip, of: node_state, present: "composed and node_state.receive", was: node_state_receive_standing}
  - {id: signals, primitive: CardShell, of: node_state, present: "composed and node_state.signals", was: node_state_signals}
  - {id: signal, primitive: Chip, of: node_state, per: signal, present: "composed and node_state.signals", was: "node_signal_${e.signal}"}
  - {id: absent_sources, primitive: CardShell, of: node_state, present: "composed and node_state.absent", was: node_state_absent_sources}
  # The node's health (SystemOverviewCard): the node's own verdict, and how long the AI assistant has run.
  - id: health
    primitive: StateBlock
    of: health
    states:
      idle: "health = idle"
      loading: "health = pending"
      error: "health = failed"
      populated: "health = ok"
  - {id: verdict, primitive: Chip, of: health, present: "health = ok"}
  - {id: uptime, primitive: Metric, of: telemetry, shown: agent_read}
  # Without an AI assistant the agent half is not drawn, and the screen says why.
  - {id: agent_absent, primitive: FieldRow, present: "mode = node", was: system_agent_half_absent}
  # The AI assistant's half is drawn from its overview. `refused` is the AI assistant's no: the owner's stop (keyed on
  # detail.kind), a 401, or the rate limiter's 429; each draws its own sentence (section 2.1, reading the blocks).
  - id: agent
    primitive: StateBlock
    of: telemetry
    present: "mode = agent"
    states:
      idle: "telemetry = idle"
      loading: "telemetry = pending"
      error: "telemetry = failed"
      refused: "telemetry = ok and telemetry.answer in [refused, declined, limited]"
      not_on_this_node: "telemetry = ok and telemetry.answer = not_here"
      populated: agent_read
    was:
      error: system_agent_error
      not_on_this_node: system_agent_not_on_this_node
  # Resources (ResourceUsageCard).
  - {id: resources, primitive: CardShell, of: telemetry, present: agent_read}
  - {id: cpu, primitive: Metric, of: telemetry, present: agent_read, shown: agent_read}
  - {id: memory, primitive: Metric, of: telemetry, present: agent_read, shown: agent_read}
  - {id: disk, primitive: Metric, of: telemetry, present: agent_read, shown: agent_read}
  # The last hour's cost (EnvironmentalImpactCard, ImpactCard, TokenMetric).
  - {id: environmental, primitive: CardShell, of: telemetry, present: agent_read, was: system_environmental}
  - {id: carbon, primitive: Metric, of: telemetry, present: agent_read, shown: agent_read}
  - {id: energy, primitive: Metric, of: telemetry, present: agent_read, shown: agent_read}
  - {id: cost, primitive: Metric, of: telemetry, present: agent_read, shown: agent_read}
  - {id: tokens_24h, primitive: Metric, of: telemetry, present: agent_read, shown: agent_read}
  - {id: tokens_hour, primitive: Metric, of: telemetry, present: agent_read, shown: agent_read}
  # The processor, read-only (ProcessorReadCard): its cognitive state from the node's health, which folds the AI
  # assistant's, or else from the overview; with neither the card draws an em dash.
  - {id: processor, primitive: CardShell, of: telemetry, present: agent_read, was: system_processor}
  - {id: cognitive_state, primitive: Chip, of: telemetry, present: "agent_read and (telemetry.cognitive or (health = ok and health.cognitive))"}
  # The channels, under the overview (the code draws them only beside an overview it read).
  - id: channels
    primitive: StateBlock
    of: channels
    present: agent_read
    states:
      loading: "channels = pending"
      error: "channels = failed"
      refused: "channels = ok and channels.answer in [refused, declined, limited]"
      not_on_this_node: "channels = ok and channels.answer = not_here"
      populated: "channels = ok and channels.answer = listed"
    was:
      error: system_channels_error
      not_on_this_node: system_channels_not_on_this_node
  - {id: channel, primitive: ItemRow, of: channels, per: channel, present: channels_listed, was: "row_system_channel.${channel.channelId}"}
```

```yaml csd:acts
acts:
  # Not a press: the screen asks as it opens (CIRISApp.kt, Screen.System: DisposableEffect -> startPolling, whose first
  # cycle asks the health and the node's state, and with an AI assistant its two reads).
  - {id: entry, present: "mode = node and health = idle", effect: [{ask: node_state}, {ask: health}]}
  - {id: entry_agent, present: "mode = agent and health = idle", effect: [{ask: node_state}, {ask: health}, {ask: telemetry}, {ask: channels}]}
  # Not a press: while the screen is drawn, 5 s after the last answers (REFRESH_INTERVAL_MS) the health and the AI
  # assistant's reads are asked again, and the node's state every third time (NODE_STATE_EVERY_N_POLLS). None is asked
  # while its last one is out, and slow answers lengthen the wait (`PollPace`, CIRISClient#647).
  - {id: poll_state, present: "node_state in [ok, failed]", effect: [{ask: node_state}]}
  - {id: poll, present: "mode = node and health in [ok, failed]", effect: [{ask: health}]}
  - {id: poll_agent, present: "mode = agent and health in [ok, failed] and telemetry in [ok, failed] and channels in [ok, failed]", effect: [{ask: health}, {ask: telemetry}, {ask: channels}]}
  # The top bar's refresh: every read again. Disabled while the health or the AI assistant's reads are out, and it says
  # why. Two acts stand for one button because the gate has no ask guarded by the mode (as CSD-039 has it).
  - {id: refresh, present: "mode = agent", slots: [reason], enabled: "not data_out", reason: mobile.state_loading, effect: [{ask: node_state}, {ask: health}, {ask: telemetry}, {ask: channels}]}
  - {id: refresh_node, present: "mode = node", slots: [reason], enabled: "health != pending", reason: mobile.state_loading, effect: [{ask: node_state}, {ask: health}], was: btn_system_refresh}
  # The processor card's way to Runtime (CSD-024), the one runtime control. This screen has none.
  - {id: open_runtime, present: agent_read, effect: [{leave: true}]}
```

**Reading the blocks.** Nothing on this screen writes. It asks four reads and
draws what came back; pausing, stepping and resuming are Runtime's (CSD-024),
which `btn_system_open_runtime` opens.

*The node's reading.* An edition-2 answer is one card per block, in the order
the node sends them, each a title over lines of fact and value. A block that was
not sent has no card, and a fact it did not carry has no line.

| block | what its card says | what it leaves out |
|---|---|---|
| `node` | the version, and since when it runs | its key and its ids |
| `owner` | whether the device has an owner | who, which is a key |
| `mesh` | whether the network runs, and while it does how many connections are open and how many of them go to a device it could identify | the peers' keys, its own address, edge's counters |
| `rooms` | how many rooms the owner is in | |
| `disk` | how short of space it is, by the node's own `level`; the free space; the limit set for CIRIS and how much CIRIS may still use, where a limit is set; what CIRIS keeps here, whole and in its four parts | how much may still be used where no limit is set, which is the free space again; the reserve; the path, always "home" |
| `lifecycle` | whether the device is active or its app is in the background (its regular jobs wait then), how many of those jobs run now, and its own words for its load and its processor's | which of the engine's hooks are bound |

A word of the node's that this app does not know is drawn as it was sent. Times
are in the person's own zone. Sizes are in megabytes and gigabytes by
thousands, as the node counts them (a limit is set in whole GB of
1,000,000,000), and what is under one megabyte says so. A count the node did
not make is not a 0: a network that does not run has no connections, a node that
has not gone through its files yet sends 0 for all of them and has no line for
them, and a device without an owner has no rooms to count, so the card says that
it has no owner (`config.node_unowned`). The node sends the same "no owner" for
the rooms where it could not read its owner; the card then says only that this
part couldn't be read (an ask of CIRISServer, §6). Where the node could not read
a block, the card says so in the person's language (`operator_ui.part_unread`),
and under it, as the node's own words, the reason it gave, in its English.

A 0.5 answer is the headline band, then each reading the answer carried, and for
the trace and ingest planes a line saying the answer carried none. Which
readings an answer carries changes only what is drawn, so the model treats them
as facets (CSD5 §7.4). The node's operator read hits its store, and the server
asks a dashboard not to poll it at a seconds cadence (`src/operator_surface.rs`
module doc): every third cycle, about 15 s, is within that.

*`refused` is one state for several answers, each with its own sentence.* The
node's 401 and 403 carry prose and no id, so the sentence follows from what this
device sent: `auth.not_signed_in` when it sent no session, `auth.session_expired`
when the node refused the session it sent, `auth.not_the_owner` for the 403 (a
session that is not the owner's). On the node's own host none of them can
happen: loopback always passes the gate. The AI assistant's owner's stop is
keyed on the 423's `detail.kind` (`notice.stop.text`). Its 401 has no id, and
follows the same rule as the node's. By then the client's session gate
(`SessionGate.kt`) has put the session to the node, traded a kept remember token
for a new session where the node refused it, and sent the read once more; a
401 for a session the node still holds live, which the gate lets stand, has no
sentence in the bundle. Its 429 carries `error: rate_limit_exceeded` and a
`Retry-After` and draws `mobile.state_too_many_requests`; the client's own
pacing holds the next timed read until the pause is over, for up to a minute
(`AgentRateGovernor.kt`, `UNCLASSIFIED_MAX_WAIT_MS`). A 5xx, the node's 502
and a timeout are `error`, never a refusal.

*The verdict is the health read's and nobody else's.* `ok` is a well node's word
(`src/degradation.rs`) and is drawn as "Healthy", `degraded` as "Degraded"; a
word this app does not know is drawn as it was sent. A health read that is out
or failed draws its own state and no verdict: none is made from the AI
assistant's service counts.

*The agent half hangs on the overview.* While the overview is out, has failed
or was refused, nothing of the agent half is drawn but its block: not the
figures, not the processor and not the channels, which the code draws only
beside an overview it read. The channel list is never empty when it is read,
because the agent always lists its own API channels, so the block has no empty
state. A bare 404 on them, from an AI assistant that has just answered, says
that it does not list its channels (`mobile.system_channels_not_listed`), not
that there is none. A figure the AI assistant sent is drawn as it sent it, and
one it did not send is an em dash; the agent sends 0 for what it could not
measure, so a 0 here cannot be told from a figure not measured (an ask of
CIRISAgent, §6).

*Timed reads keep their answer.* Each timed read is modelled as an `ask`, and
the model's `ask` drops the answer first, so as modelled each block is loading
on every cycle. The code keeps the last answer drawn while a timed read is out,
which is right for a timed read and which the model cannot say yet (gap
`poll-keeps-answer`). A press of Refresh is the person asking, and so is
opening the screen: every block is loading until its own answer lands, and what
was asked before is cancelled.

**The back arrow is a draft.** The fence below is not checked by the gate,
which reads only the `id:` it names.

```yaml csd5-draft
acts:
  # SystemScreen.kt, SystemScreen: the arrow is ScreenTopBar's navigationIcon, on a window that is not compact. Inside
  # the shell ScreenTopBar draws no navigationIcon (ui/shell/ScreenTopBar.kt:84-106), and this screen is drawn only
  # inside the shell (CIRISApp.kt:6503-6507, :6556-6560; only Startup, Login, MeshUpgraded, Setup and ServerConnection
  # are drawn without it, `showSidebar`, :2590-2594), so the arrow is never drawn. The shell's own back leaves.
  - {id: back, effect: [{leave: true}]}
```

*Why it is a draft.* `btn_system_back` is in the Kotlin, so the model must
account for it, and it is drawn in no state a person can reach: as a gated act
it would be an act that is never present. *Whose the mismatch is.* The
client's: the arrow is code that cannot run, and its comment (compact windows
only) describes a window rule that no longer decides it (`LocalIsCompactWindow`
has no provider and reads false). *What moves it.* Nothing moves it into the
gated blocks. Deleting the arrow from `SystemScreen.kt` deletes this fence
with it.

**The install card is not modelled.** On an install with an AI assistant the
screen's arm in `CIRISApp.kt` draws `InstallCard` (`ui/screens/InstallCard.kt`)
into this screen's list: the AI assistant's version, this app's, the node's and
Python's, and on a desktop the upgrade it runs. It reads them from the `install`
member of `GET /v1/system/health` (`CIRISApiClient.installInfo`,
`InstallInfo.fromHealth`), which a v0.7.5 node never sends: its health is its
own, and of the AI assistant's it copies only `cognitive_state`, `services`,
`cognitive` and `agent_id` (`src/health.rs`, `folded_health`, the allow-list at
:258). So the card draws nothing on any node this client meets today, and
`kotlin:` does not name its file: a gated model of it would be instances no
state reaches. Its tags (`card_install`, `txt_install_*`, `btn_install_upgrade*`)
belong to no card. What moves it: the node passing `install` on, or the AI
assistant serving it on a route the node forwards (an ask of CIRISServer, §6).
Then its read and its upgrade (a local process, `runUpgrade`, which signs no
row) are modelled here with their outcomes, and the file is named.

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than what §2 and
§2.1 say, with a pattern that holds while it is so. `check_csd_code_gaps.py`
fails when an entry's pattern stops holding, so closing a gap means deleting its
entry in the same commit.

```yaml csd:code_gaps
- id: poll-keeps-answer
  card: 'the timed reads are `ask`s, and the model''s `ask` drops the old answer first (CSD/5 L3): as modelled each block is loading on every timed read'
  code: 'startPolling asks the health and the AI assistant''s reads every REFRESH_INTERVAL_MS (5 s) and the node''s state every NODE_STATE_EVERY_N_POLLS-th time, and keeps the last answer drawn while a read is out; the answer replaces it, and Refresh stays enabled while a timed read is out. The code is right for a timed read; the model, as this card writes the read with `ask`, cannot say so; registry draft 8 has `reask` for a read that keeps what it holds, and this card is not rewritten to it yet (CSD5 section 6, as CSD-005, CSD-016 and CSD-084 have it)'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SystemViewModel.kt
  open_while: 'pace\.pause\(REFRESH_INTERVAL_MS\)'
  blocked_on: 'the rewrite of this card to `reask`, which registry draft 8 has for a read that keeps its answer (CSD5 section 4)'
```

**Strings these need that the English bundle does not hold.** A sentence for a
401 on a session the node still holds live (the AI assistant did not accept this
device's session). Strings that exist and fit:
`auth.not_signed_in`, `auth.session_expired` and `auth.not_the_owner` for the
node's no and the AI assistant's 401, `notice.stop.text` for the owner's stop,
`mobile.state_too_many_requests` for the rate limiter's no,
`mobile.system_channels_not_listed` for channels the AI assistant does not list,
`mobile.unit_*` and `mobile.setup_privacy_unit_*` for the figures,
`mobile.telemetry_not_on_this_node` for an overview the AI assistant does not
serve, `mobile.state_read_failed` and `mobile.state_read_failed_body` for a
failed read of the agent half, `mobile.state_loading` for Refresh's reason,
`operator_ui.*` for the node's reading, the words of its six blocks among them,
and `mobile.system_agent_half_absent` for an install without an AI assistant.

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| the node's reading | `GET /v1/node/state` | CIRISServer | live, operator-gated (loopback or the owner's session). Edition 2 answers six blocks (`src/operator_surface.rs`, 0.6 rev 20, CIRISServer#912); 0.5 answered the composed surface (#356 / #369 / #370). The client draws each as what it is (§2.1) |
| the node's health, and the AI assistant's cognitive state | `GET /v1/system/health` | CIRISServer | live, public: the node's own verdict (`ok` / `degraded`), with four members of a folded AI assistant's health copied in (`src/health.rs`, `folded_health`) |
| uptime, resources, the last hour's tokens, cost, carbon and energy | `GET /v1/telemetry/overview` | CIRISAgent | live (`routes/telemetry.py:682`), passed on by the node; asked only with an AI assistant, once a cycle |
| channels | `GET /v1/agent/channels` | CIRISAgent | live (`routes/agent.py:2280`), passed on by the node; asked only with an AI assistant |

Not called here: the AI assistant's processor list, its resources read and its
clock, which carry what this screen draws from the overview and the health (§6
names them); and the runtime's pause and resume, which are Runtime's (CSD-024),
opened by `btn_system_open_runtime`.

## 4. Flow (how)

Open More → This device → System on an install without an AI assistant, on a
0.5 node.

```yaml
expect:
  state: populated
  visible: [node_state_headline, node_state_ingest, node_state_trace_plane, node_state_signals, system_agent_half_absent]
  absent: [state_system_channels, system_environmental, btn_pause_runtime]
```

Open it on an edition-2 node (0.6 and later). None of 0.5's cards is there.

```yaml
expect:
  state: populated
  visible: [card_system_plane.node, card_system_plane.owner, card_system_plane.mesh, card_system_plane.rooms, card_system_plane.disk, card_system_plane.lifecycle]
  absent: [node_state_headline, node_state_trace_absent, node_state_ingest_absent]
```

Point the app at something that answers the state read with a bare 404, or at a
node that is down. Each is a read that failed (§2.1), and its words say which.

```yaml
expect:
  state: error
  visible: [state_system_node_state__error]
  absent: [node_state_headline]
```

Reach a node over the network with a session that is not its owner's, and open
it. On the node's own host this cannot happen: loopback passes the gate.

```yaml
expect:
  state: refused
  visible: [node_state_refused]
```

## 5. QA plan

**Platforms.** All five. The state matrix is driven against stub nodes (404,
401, 403, timeout, malformed body, a 0.5 answer, an edition-2 answer) on desktop;
the other four platforms drive the good case only.

**Observed and read.** The edition-2 answer to the state read was recorded from
two test nodes, v0.7.8 with an owner and v0.7.7 without one, and has the shape
read in §2.1; nothing else on this card was observed on a node for CSD/5.
Every answer in §2.1 is read from source: CIRISServer v0.7.8
(`src/operator_surface.rs`, `src/disk_watch.rs`, `src/node_lifecycle.rs`,
`src/capacity_monitor.rs`) and v0.7.5 (`src/auth/operator_gate.rs`,
`src/federation_peers.rs`, `src/health.rs`, `src/proxy.rs`, `src/compose.rs`)
and CIRISAgent v3.0.13 (`routes/telemetry.py`, `routes/agent.py`,
`middleware/held_allowlist.py`, `middleware/rate_limiter.py`,
`dependencies/auth.py`). The 0.5 answer is inferred from the client's model of
it. A `where:` clause is read from source until a flow has seen it.

**Not tested here.** A node whose standing token this build does not recognise
— `node_state_unknown_list` needs a stub emitting a future token, which the
gate does not yet stand up. This is the single most valuable untested
assertion on this screen, because it is the one that pins "never green by
default."

## 6. Card vs API vs CC — the delta

1. **Two halves share one surface — gated.** The node's half is the node's
   (`GET /v1/node/state` and `GET /v1/system/health`). The processor,
   resources, cost and channels half is the AI assistant's and is asked only
   with an AI assistant attached (§2.1). The surface itself stays every
   build's, because the node's reading is the reason it exists.
2. **The agent half has an error state of its own** (`ReadFailureBlock`, §7),
   not defaults that read as health.
3. **v62 rebuilt the node's reading.**
   CIRISServer 0.6 rev 20 (CIRISServer#912) answers `GET /v1/node/state` with
   six blocks over what 0.6 runs, and none of 0.5's readings: persist 62 and
   edge 47 have no trace-plane drill, key standing, quarantine, consent SLA or
   carriage counters to compose. The client draws the six blocks, and keeps
   0.5's cards for a 0.5 answer only (§2.1).
4. **CC, read at the pin.** `system:*` is the node's report about itself
   (CC 3.4.3), and this screen draws it as that, with the emitter's own tokens.
   `trace_summary:{kind}` is pro-self (CC 3.4.5). `corpus_health:*` is a
   substrate family under CC 3.4.3, and `detection:hash_chain_integrity` is
   detector-only (CC 3.4.8: its signer holds `infra:detect`). All are drawn
   read-only here (`use: display-only` throughout, no `emit`).
5. **The routes this screen does not call.** The AI assistant serves
   `GET /v1/system/processors` (every processor state and which is active,
   OBSERVER), `GET /v1/system/resources` and `GET /v1/system/time`; this screen
   draws what it needs of them from the overview and the health. Pause and
   resume (`POST /v1/system/runtime/{action}`) are Runtime's (CSD-024).
6. **Recommended placement: unchanged.** This card is where a person goes when
   something feels wrong, and More → This device is where they will look.

**Asks of other repos.**
- *CIRISServer.* The state read's operator gate answers its 401 and 403 in
  prose (`{"error": ...}`, `src/federation_peers.rs:179-208`, shared by
  `src/auth/operator_gate.rs`), where the same gate elsewhere sends the ids
  `auth.owner_gate.missing_bearer`, `auth.owner_gate.invalid_session` and
  `auth.owner_gate.not_owner` (`src/contacts_chat.rs`); its 403 names
  "federation peer sideband writes" for a read of the node's state. And the
  node's health copies only four members of the AI assistant's
  (`src/health.rs:258`), so the AI assistant's `install` block, which the
  install card reads, never reaches the client. The state read's `rooms` say
  `{"count": 0, "why": "no owner: ..."}` also where the owner could not be read
  (`src/operator_surface.rs:98`), which a client can only tell by the owner's own
  block. And `load_pressure` and `cpu_level` say `normal` on a host where neither
  is measured (`src/capacity_monitor.rs`, a platform without `/proc`: a Mac, an
  iPhone, Windows), so the card's "Normal" there is the node's word and no
  measurement.
- *CIRISAgent.* The overview sends 0 for a figure it could not measure
  (`_create_empty_system_overview`, `_update_resource_usage`), so 0 and "not
  measured" cannot be told apart; and its 401s are prose with no id.

**Open questions.**
- Whether the AI assistant's report of its own services, which Services
  (CSD-016) draws, is `health:liveness:{version}`, which CC 3.1.9.4 defines as a
  third-person verdict signed by a key other than the service's, or a
  self-report of another family. CIRISConstitution decides.

## 7. Review — runtime group

Card checked against CIRISAgent v3.0.13 and CIRISServer v0.7.5 (the node's state: v0.7.8), in source (§2.1). Tests: `client/shared/src/desktopTest/.../viewmodels/RuntimeGroupReviewTest.kt` and `.../ui/screens/SystemPageTest.kt`.

**One runtime control (System ↔ Runtime CSD-024).** This card has no
pause/resume; Runtime is the one runtime control. The processor card is
read-only (`system_processor`, the cognitive state or "—") with
`btn_system_open_runtime`.

**Closed (§6.1 and §6.2)**
- *The agent half on a bare node.* `SystemViewModel.setAgentAttached` (from the
  probed `ClientMode`): without an agent, `/v1/telemetry/overview`,
  `/v1/agent/channels` and the runtime routes are not asked at all, and the
  screen says why (`system_agent_half_absent`). The §4 `absent:` line holds.
- *No defaults that read as health.* No state is "—", not `"WORK"`; the
  telemetry mapper's hard-coded `memory_percent = 0` is not drawn; a failed
  agent read is `ReadFailureBlock` (`system_agent_error` /
  `system_agent_not_on_this_node`), not zeros.
- *No processor status from health.* Health never carries a `"paused"` status or
  a queue depth, so this card derives neither; Runtime owns processor state and
  queue depth.
- *Channels:* a read that failed (the role check's 403 cannot be reached, §2.1)
  is `system_channels_error` (`getChannelsOrThrow`), not an empty list; `row_system_channel` / `system_environmental` are real tags.
- *Every route goes to the node.* The app sends each route to the node's read
  API, the AI assistant's included (`NodeRoutes.baseFor`, CIRISServer#1041), and
  a v0.7.5 node answers the state read itself, so the old question of which host
  `getNodeOperatorState` asks is closed.
- *A read of the node's state that failed* is one card, and says whether the node
  did not answer, answered with something else, or was not understood (§2).
- *The node's six blocks* (edition 2) are drawn, one card each, and none of them
  as an empty 0.5 reading with a band nobody sent (§2.1; `NodePlanesTest.kt`).
- *The AI assistant's services* are Services' (CSD-016). The grid this page had
  for them was never filled, and is gone (§2).
- *No verdict and no figure nobody sent.* The verdict comes from the health read
  alone, the overview is read once a cycle, and what it does not carry is "—"
  (§2.1).

**Still open**
- The back arrow is never drawn: inside the shell the top bar drops it (§2.1,
  the draft fence).

**Stage:** building → building.
