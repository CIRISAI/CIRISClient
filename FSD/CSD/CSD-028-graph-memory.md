# CSD-028 — Graph (the same memory, drawn)

**CSD**: CSD-028 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, "This node"
**Flow**: unwritten — the tags below are the contract the flow will drive

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can see the shape of what their node remembers — which memories are
connected to which, and where the dense parts are — and the picture never shows
"nothing here" for a read that failed.**

This is CSD-027's data in the other form. The list answers "what is in here";
the graph answers "what is it like in here", and the second question is the one
a person asks when they are trying to decide whether their AI assistant knows too
much about them. Serves **Contextual Integrity**: a cluster is a flow, and
seeing a cluster is how a person notices a flow they did not intend.

## 2. Surface (what)

```yaml csd:surface
surface: graph-memory
screen: GraphMemory
```

Under the destinations shell, which every person's app draws (CSD-149),
`nav_map` derives `destination_more -> nav_more_device ->
nav_epistemic_graph_memory` (More › This device › Graph, `ShellDestination.kt`,
`MORE_DEVICE`, beside Memory). It is drawn with or without an AI assistant: the
one route it calls is answered by the node itself (§2.1), and `MORE_DEVICE` has no
agent-only card. Memory's switch (`btn_memory_switch_graph`, CSD-027) opens it,
and so does the legacy top bar's memory item (`CIRISApp.kt`, `CIRISTopBar`'s
`onMemoryClick = { currentScreen = Screen.GraphMemory }`). Back, the shell's
arrow, goes to Memory (`CIRISApp.kt`, `shellBack`: `Screen.GraphMemory ->
Screen.Memory`).

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:graph_total_nodes
    use: display-only
    type: int
    example: 812
    renders: "812 memories in the picture (graph_nodes): those last changed in the range, as the node listed them, at most 1,000 kept (§2.1)"
    tag: stat_graph_memory_memory_count
  - ceg: x_private:graph_total_edges
    use: display-only
    type: int
    example: 1930
    renders: "1,930 links between them (graph_edges)"
    tag: stat_graph_memory_link_count
  - ceg: x_private:graph_nodes_by_scope
    use: display-only
    type: "list[string]"
    example: ["local=610", "identity=8", "environment=176", "community=18"]
    renders: "the per-scope breakdown, which is the sentence a person actually needs: 18 of these are filed under community"
    tag: "proposed:graph_stat_by_scope"
  - ceg: x_private:graph_layout
    use: read
    type: "enum[force,timeline,hierarchy,circular,cylinder]"
    example: "cylinder"
    renders: "3D Cylinder — the layout picker (graph_select_layout); the default"
    tag: btn_graph_memory_open_layouts
  - ceg: x_private:graph_time_range_hours
    use: read
    type: int
    example: 168
    renders: "1 week (graph_time_range), the default — the `hours` parameter on the timeline read"
    tag: opt_graph_memory_range.week
  - ceg: x_private:graph_include_metrics
    use: read
    type: bool
    example: false
    renders: "Include telemetry nodes (graph_include_metrics / graph_show_telemetry) — off by default, because TSDB summaries swamp the picture"
    tag: "opt_graph_memory_telemetry.*"
  - ceg: x_private:graph_selected_node_id
    use: display-only
    type: string
    example: "obs_4a19c2ef01"
    renders: "the selected memory's id and its details panel (graph_node_id)"
    tag: txt_graph_memory_opened_id
  - ceg: x_private:graph_simulating
    use: display-only
    type: bool
    example: true
    renders: "Simulating... (graph_simulating) — the force simulation is still moving; the picture is not final"
    tag: "proposed:graph_simulating"
  - ceg: x_private:graph_updated_at
    use: display-only
    type: timestamp
    example: "2026-09-25T09:31:29.000Z"
    renders: "Updated: 2026-09-25 09:31:29 (graph_updated) — when the selected memory last changed, the node's updated_at"
    tag: txt_graph_memory_opened_changed
```

```yaml csd:states
populated: {tag: graph_canvas}
empty:     {tag: graph_memory_empty, renders: "graph_no_data + graph_no_data_desc + graph_try_filter — 'No graph data' and a nudge to widen the filter"}
loading:   {tag: graph_loading, renders: "a centred CircularProgressIndicator with no sentence (`graph_loading`)"}
error:     {tag: graph_memory_error, renders: "an errorContainer banner at the top (`graph_memory_error`), alone: the empty card is drawn only after a read that succeeded (`graphBody`). Its words are one English sentence from the view model, whatever the node answered (gap graph-answers-one-error)"}
```

**The failure this card was written for is closed**: a failed read is no longer
drawn under "No graph data — try widening your filter" (`graphBody`,
GraphMemoryScreen.kt: the empty card needs a read that succeeded and found
nothing). What is left is that the last picture stays drawn under a failed
re-read (`graph-stale-picture`), and that every answer that is not a list is the
same English sentence (`graph-answers-one-error`).

### 2.1 The screen as a function of its inputs (CSD/5)

The screen is a function of one read, the timeline with its links, and of what
the person picks: the range, whether telemetry is in, the layout, and one memory.
Line numbers below are CIRISServer v0.7.5. The node serves the read itself, behind
its operator gate (`src/memory_api.rs:587-600`, `router`: the GETs are a
`route_layer` of `src/auth/operator_gate.rs:35`, `require_operator`): a caller on
the node's own host passes, any other caller needs the owner's session
(`src/federation_peers.rs:172`, `require_owner_session`). The node routes the GET of
the timeline to `get_timeline` itself (`memory_api.rs:596`), so it never reaches the
brain fallback, and on these paths only the write methods are forwarded to a folded
AI assistant (`memory_api.rs:601-603`, `proxy.rs:58-68`: POST, PUT, PATCH, DELETE).
The one GET the memory router does forward, `/v1/memory/visualize/graph`
(`memory_api.rs:461-471`), this screen does not call. So the answer is the node's,
with an AI assistant folded or not.

```yaml csd:inputs
local:
  # The filter panel is open (GraphMemoryScreen.kt `showFilters`, a remember: closed each time the screen opens).
  filters_open: {type: bool}
  # How far back the picture reaches. `week`, the last 168 hours, is picked at first (GraphFilter.hours), and what it
  # costs is said where it is drawn: a memory last changed before then is not in the picture until a longer range
  # exists, and the panel offers none. `other` stands for 6 hours, 24 hours or 2 days. Held by the view model, which
  # the app keeps, so a range picked stays picked the next time the screen opens.
  range:        {type: enum, values: [week, other]}
  # Telemetry nodes (tsdb_data) are in the picture. Off at first (GraphFilter.includeTelemetry), so the picture is of
  # what was remembered and not of the AI assistant's own metrics; held like the range.
  telemetry:    {type: bool}
  # The layout drawn (GraphDisplayState.layout). The 3D cylinder is picked at first; `force` is the force-directed
  # layout, the one that settles; `flat` stands for timeline, hierarchy and circular. The layout changes nothing
  # asked of the node.
  layout:       {type: enum, values: [cylinder, force, flat]}
  # The layout picker is open (GraphMemoryScreen.kt `showLayoutPicker`, a remember).
  layout_open:  {type: bool}
  # The force-directed layout is settling (GraphDisplayState.isSimulationRunning). It runs only in that layout
  # (GraphMemoryViewModel.startSimulation returns otherwise, and changeLayout stops it). It also starts by itself
  # after an answer and when the force layout is picked (changeLayout), and stops by itself once still: time, which
  # the model does not hold (CSD5.md section 6, 1).
  settling:     {type: bool, lives_while: "layout = force"}
  # One memory of the picture is selected and its details are open (GraphDisplayState.selectedNodeId). It is a
  # memory of the answer drawn, so it goes with that answer.
  selected:     {type: bool, lives_while: drawn}
reads:
  # GET /v1/memory/timeline?hours=&include_edges=true&include_metrics= (CIRISApiClient.getGraphData; src/memory_api.rs:344,
  # get_timeline). No scope is sent, so the node reads all four scopes (memory_api.rs:353-359), at most 1,000 memories
  # a scope last changed within the range (500 before 0.7.7), without tsdb_data unless include_metrics, newest first
  # (:383), and, with include_edges, every link whose two ends are both listed (:385-400). A memory whose links
  # cannot be read adds none, and nothing says so (`if let Ok(raw)`, :389). The client keeps the newest 1,000 and
  # the links between those (CIRISApiClient.kt, getGraphData: `take(limit)`, limit = 1000).
  #   listed: 200 {data: {memories: [node], edges: [edge], start_time, end_time, total, buckets: null}} (:401-409).
  #   declined: 403 {error: "federation peer sideband writes require the owner (SYSTEM_ADMIN) role"} from the gate
  #     (federation_peers.rs:195-197): signed in, not as the owner. A sentence and no id (section 6 asks CIRISServer
  #     for one, with CSD-027), drawn as auth.not_the_owner.
  #   not_kept: 501 {reason_id: memory.no_graph_backend}: this device's store has no memory graph (`graph`, :256-260).
  #   unreadable: 503 {reason_id: memory.graph_unreadable}: a scope's memories could not be read (`unreadable`,
  #     :262-264, from :372).
  # A 401 is the session layer's (SessionRetry on agentHttpClient). The gate's 503 ("store: ...", :199, a sentence and
  # no id) and a reply that cannot be read are `failed`. A 400 memory.unknown_scope (:357) answers a scope this
  # screen never sends.
  graph:
    via: {verb: GET, path: /v1/memory/timeline}
    of: [range, telemetry]
    carries:
      answer: {type: enum, values: [listed, declined, not_kept, unreadable]}
      # At least one memory is listed.
      rows: {type: bool, facet: data}
      # The node listed more memories than the client keeps (1,000), so the picture is not all of the range.
      over: {type: bool, facet: data}
      # A listed memory is marked as made by the AI assistant (CC 3.4.14 R1, R2). No member of the node's answer
      # carries it today (WireNode, memory_api.rs:149-160: id, type, scope, attributes, version, updated_by,
      # updated_at; section 6 asks, with CSD-027).
      generated: {type: bool, facet: data}
    where:
      - "graph.answer = listed or not graph.rows"
      - "graph.rows or not graph.over"
      - "graph.rows or not graph.generated"
defs:
  listed: "graph = ok and graph.answer = listed"
  drawn:  "graph = ok and graph.answer = listed and graph.rows"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/graph/GraphMemoryScreen.kt
instances:
  # What the read looks like (graphBody: loading, failed, empty, populated).
  - id: memories
    primitive: StateBlock
    of: graph
    states:
      idle:             "graph = idle"
      loading:          "graph = pending"
      error:            "graph = failed"
      # Signed in, not as the owner (auth.not_the_owner).
      refused:          "graph = ok and graph.answer = declined"
      # This device keeps no memory graph (memory.no_graph_backend).
      not_on_this_node: "graph = ok and graph.answer = not_kept"
      # The graph could not be read (memory.graph_unreadable).
      unknown:          "graph = ok and graph.answer = unreadable"
      # The node answered and nothing in the range was changed: said as that, with the nudge to widen the range.
      empty:            "listed and not graph.rows"
      populated:        drawn
    was: {loading: graph_loading, error: graph_memory_error, empty: graph_memory_empty}
  # The picture: the memories as points and their links, in the layout picked. Selecting a point is the `select` act.
  - {id: shape, primitive: GraphView, of: graph, present: drawn, was: graph_canvas}
  # The counts, bottom left: the memories in the picture and the links between them. An em dash until the node
  # answered with a list (L4); 0 is drawn only for a list that is empty.
  - {id: memory_count, primitive: Metric, of: graph, shown: listed}
  - {id: link_count, primitive: Metric, of: graph, shown: listed}
  # How many of them are filed under each scope (GraphStats.nodesByScope, already counted): the line a person needs
  # to see that some of these are filed under community.
  - {id: by_scope, primitive: Metric, of: graph, per: scope, present: drawn, shown: listed}
  # The picture is not the whole range: the node listed more memories than are drawn.
  - {id: cut, primitive: FieldRow, of: graph, present: "drawn and graph.over"}
  # The filter panel (GraphFiltersPanel). A pick takes effect at once: the picture is asked again over it (L11).
  - {id: range, primitive: Choice, var: range, present: filters_open, on_change: [{ask: graph}], was: {other: [opt_graph_memory_range.6h, opt_graph_memory_range.24h, opt_graph_memory_range.48h]}}
  - {id: telemetry, primitive: Choice, var: telemetry, present: filters_open, on_change: [{ask: graph}]}
  # The layout picker (an AlertDialog of radio rows): a pick closes it.
  - {id: layout, primitive: Choice, var: layout, present: layout_open, on_change: [{set: {layout_open: false}}], was: "opt_graph_memory_layout.$layout"}
  # The selected memory (NodeDetailsPanel): its type, its scope, its id, its words and when it last changed.
  - {id: opened_type, primitive: Chip, of: graph, present: "selected and drawn"}
  - {id: opened_scope, primitive: Chip, of: graph, present: "selected and drawn"}
  - {id: opened_id, primitive: FieldRow, of: graph, present: "selected and drawn"}
  - {id: opened_words, primitive: FieldRow, of: graph, present: "selected and drawn"}
  - {id: opened_changed, primitive: FieldRow, of: graph, present: "selected and drawn"}
  # The AI mark (CC 3.4.14 R1, R2): the memory's words are the AI assistant's. No chip, and never "Not AI", where the
  # memory carries no marking.
  - {id: opened_origin, primitive: Chip, of: graph, present: "selected and drawn and graph.generated"}
```

```yaml csd:acts
acts:
  # Not a press: the screen asks each time it opens (CIRISApp.kt, Screen.GraphMemory -> LaunchedEffect(Unit) ->
  # loadGraphData).
  - {id: entry, present: "graph = idle", effect: [{ask: graph}]}
  - {id: refresh, enabled: "graph != pending", reason: mobile.common_loading, effect: [{ask: graph}]}
  - {id: toggle_filters, effect: [{toggle: filters_open}]}
  - {id: close_filters, present: filters_open, effect: [{set: {filters_open: false}}]}
  - {id: open_layouts, effect: [{set: {layout_open: true}}]}
  - {id: cancel_layouts, present: layout_open, effect: [{set: {layout_open: false}}]}
  # Play and pause of the force-directed layout's settling.
  - {id: settle, present: "layout = force", effect: [{toggle: settling}]}
  # A memory of the picture is selected by a tap on its point, and let go by the panel's close (a tap off every
  # point lets it go too: CylinderCanvas and GraphCanvas call onNodeSelected(hitNode?.id), the canvas's gesture).
  - {id: select, per: memory, present: drawn, effect: [{set: {selected: true}}], was: "btn_graph_memory_select.${node.id}"}
  - {id: close_details, present: selected, effect: [{set: {selected: false}}]}
  # The list view of the same memories (CSD-027).
  - {id: switch_list, effect: [{leave: true}]}
```

**Reading the blocks.** The screen asks the node for the picture each time it
opens, and again on Refresh, which is off while the read is out and says why
("Loading...", `mobile.common_loading`). Picking a range, or turning telemetry in
or out, asks again at once, and the picture of the old question goes with it,
the selected memory too. The layout and the settling are this device's drawing
and ask nothing. Until the node answers with a list the counts are an em dash;
an answer that is a refusal, a device with no memory graph, or a graph that could
not be read is each its own state, and a failed read draws no picture and no
"nothing here". The filter panel and the layout picker start closed each time;
the range, telemetry and layout are the view model's and stay as picked while the
app runs, which the model, opening once, starts at their first values.

What is not modelled: the zoom indicator (`{scale}%`, bottom right), the pan, the
pinch and the drag of a point, which are the canvas's own gestures over this
device's layout (CSD5.md §6, 5); the "Simulating..." line and the play or pause
icon, which follow `settling`; and the settling's own start and stop (§6, 1).

**Where the code differs.** Each entry below is a reading of the client's source
today, not observed on a node.

```yaml csd:code_gaps
- id: graph-answers-one-error
  card: 'each answer that is not a list is its own state, in the person''s language: signed in but not as the owner (refused, auth.not_the_owner), no memory graph on this device (not_on_this_node, memory.no_graph_backend), the graph could not be read (unknown, memory.graph_unreadable); only a reply that cannot be read is error'
  code: 'getGraphData throws on any non-2xx (API error: HTTP <status>) and loadGraphData catches it into one English sentence (Failed to load graph: then the exception''s message), drawn in graph_memory_error; the reason id the node sends is not read'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/GraphMemoryViewModel.kt
  open_while: 'error = "Failed to load graph: \$\{e\.message\}"'
- id: graph-stale-picture
  card: 'the picture, its counts and a selected memory are drawn only from an answer to the range and telemetry now picked (L3, L11): not before the first answer, not while a new one is out, not after a read that failed'
  code: 'loadGraphData keeps the last nodes, edges and stats while a new read is out and after it fails, and the screen draws the canvas whatever the state (no graphBody guard), so a re-read draws the spinner over the old picture and a failed one leaves the old picture, its counts and its selected memory under the error banner, as if current; selectNode is the only thing that sets selectedNodeId, so a memory selected before a re-read stays open after a re-read that succeeds whenever its id is listed again; the view model is the app''s, so the next opening draws the last picture until its read starts'
  issue: 'CIRISClient#708'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/graph/GraphMemoryScreen.kt
  open_while: '// Main graph canvas - switch based on layout type\n\s*if \(state\.layout == GraphLayout\.CYLINDER\) \{'
- id: graph-idle-says-empty
  card: 'before the screen has asked (idle) nothing says the range is empty: the empty card is drawn only for a list that came back with nothing in it'
  code: 'graphBody calls the body EMPTY on no nodes, no error and no read out, and GraphDisplayState starts with isLoading false, so the frame composed before the entry LaunchedEffect starts the first read draws graph_memory_empty (No graph data, try widening your filter)'
  issue: 'CIRISClient#708'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/graph/GraphMemoryScreen.kt
  open_while: 'state\.error != null -> GraphBody\.FAILED\n\s*state\.nodes\.isEmpty\(\) -> GraphBody\.EMPTY'
- id: graph-counts-zero
  card: 'the counts draw an em dash until the node answered with a list (L4)'
  code: 'the stats overlay is drawn always, from GraphStats() whose counts start at 0, so before the first answer and after a first read that failed it says Nodes: 0 and Edges: 0'
  issue: 'CIRISClient#708'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/graph/GraphMemoryScreen.kt
  open_while: 'localizedString\("graph_nodes"\)\.replace\("\{count\}", stats\.totalNodes\.toString\(\)\)'
- id: graph-by-scope-not-drawn
  card: 'the counts include how many memories of the picture are filed under each scope (by_scope)'
  code: 'loadGraphData counts nodesByScope into GraphStats and the screen never draws it'
  issue: 'CIRISClient#708'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/graph/GraphMemoryScreen.kt
  open_until: 'stat_graph_memory_by_scope'
- id: graph-cut-unsaid
  card: 'where the node listed more memories than the picture keeps, the screen says the picture is not the whole range (cut)'
  code: 'getGraphData keeps the first 1,000 memories (take(limit)) and drops the links to the rest, and nothing on the screen says so; the count drawn is the count kept. The node''s own cut is in its answer since CIRISServer 0.7.7 (truncated: true) and is not read either'
  issue: 'CIRISClient#627'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'val nodes = timelineData\.memories\.take\(limit\)'
- id: graph-ai-mark-not-drawn
  card: 'a selected memory whose words are the AI assistant''s carries the AI mark (CC 3.4.14 R1, R2) in its details (opened_origin)'
  code: 'NodeDetailsPanel draws no origin chip, and the client reads no generated marking from the node, which sends none yet (section 6)'
  issue: 'CIRISClient#741'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/graph/GraphMemoryScreen.kt
  open_until: 'chip_graph_memory_opened_origin'
- id: graph-scope-pick-narrows-nothing
  card: 'the picture is all four scopes at once, told apart by colour and by the per-scope counts; the screen offers no scope pick'
  code: 'the filter panel draws a chip per GraphScope (LOCAL first, picked); a pick sets GraphFilter.scope and asks again, but loadGraphData sends scope = null, so the picture is the same four scopes whatever is picked'
  issue: 'CIRISClient#708'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/graph/GraphMemoryScreen.kt
  open_while: 'GraphScope\.entries\.forEach \{ scope ->'
- id: graph-refresh-off-no-reason
  card: 'Refresh is off while the read is out, and says why (mobile.common_loading, L5)'
  code: 'the IconButton is disabled on isLoading and draws no reason'
  issue: 'CIRISClient#700'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/graph/GraphMemoryScreen.kt
  open_while: 'IconButton\(onClick = onRefresh, enabled = !state\.isLoading, modifier'
- id: graph-own-bar-in-shell
  card: 'inside the shell the shell''s header names the screen and holds the one back arrow (CSD-149 section 2.1, 1); the screen''s own bar holds only the graph''s controls and the switch to the list'
  code: 'GraphMemoryScreen draws its own bar with a back arrow (common_back) and the title Memory Graph (graph_title), not through ScreenTopBar, so inside the shell there are two back arrows to Memory and two titles'
  issue: 'CIRISClient#708'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/graph/GraphMemoryScreen.kt
  open_while: 'IconButton\(onClick = onNavigateBack\) \{\s*\n\s*Icon\(\s*\n\s*imageVector = CIRISIcons\.arrowBack'
- id: graph-list-button-says-graph
  card: 'the switch to the list (switch_list) is labelled as the list'
  code: 'the list icon''s contentDescription is graph_title (Memory Graph), so a screen reader reads the button that leaves the graph as the graph'
  issue: 'CIRISClient#708'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/graph/GraphMemoryScreen.kt
  open_while: 'imageVector = CIRISIcons\.log,\s*\n\s*contentDescription = localizedString\("graph_title"\)'
- id: graph-settle-drawn-off-force
  card: 'play and pause (settle) are drawn only in the force-directed layout, the one that settles'
  code: 'the play/pause IconButton is drawn in every layout; outside force-directed a press of play does nothing (startSimulation returns when the layout is not FORCE), and the cylinder, the layout picked at first, is one of those'
  issue: 'CIRISClient#708'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/graph/GraphMemoryScreen.kt
  open_while: '// Play/pause simulation\n\s*IconButton\('
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| nodes + edges | `GET /v1/memory/timeline?hours={h}&include_edges=true&include_metrics={b}` | **the node** | live on CIRISServer (`src/memory_api.rs:344`); the node answers the GET itself, so CIRISAgent's route of the same path (`routes/memory.py:497`) is not reached from here |
| a node's edges | `GET /v1/memory/{node_id}/edges` | **both** | live; **not called by this screen** — edges come from the timeline read |
| a purpose-built graph read | `GET /v1/memory/visualize/graph` | CIRISAgent | live (`memory.py:659`); a node forwards it to a folded AI assistant and otherwise refuses it 501 `memory.visualize_not_on_node` (`memory_api.rs:461-471`); **not called**, and drawn only by the AI assistant, so not calling it is right |
| per-scope counts | derived client-side | — | `GraphStats.nodesByScope`, computed from the node list, not drawn (`graph-by-scope-not-drawn`) |

## 4. Flow (how)

Open More › This device › Graph.

```yaml
expect:
  state: populated
  visible: [canvas_graph_memory_shape, stat_graph_memory_memory_count, stat_graph_memory_link_count]
```

Open the filters, narrow the window to six hours with nothing in it.

```yaml
expect:
  state: empty
  visible: [state_graph_memory_memories]
  absent: [canvas_graph_memory_shape]
```

Point the app at a node that 500s on the timeline read.

```yaml
expect:
  state: error
  visible: [state_graph_memory_memories]
  absent: [canvas_graph_memory_shape]
```

The `empty`-never-under-`error` assertion is the one this CSD exists to add.
Read in source, not observed: the state is right today (`graphBody` draws the
empty card only after a read that succeeded), and both `absent:
[canvas_graph_memory_shape]` lines fail, because the canvas is drawn in every
state, with the last picture held after a re-read that failed
(`graph-stale-picture`).

Select a memory.

```yaml
expect:
  visible: [txt_graph_memory_opened_id]
```

The tags above are the derived ones, and the Kotlin draws them, except that the
picture is `graph_canvas` and three of its states are `graph_loading`,
`graph_memory_empty` and `graph_memory_error` (the `was:` entries). The points
are drawn on a canvas, so in test mode the app lays a control over each
(`btn_graph_memory_select.<memory>`, `MemoryPoints`): it draws nothing, and
pressing it does what a tap on the point does.

## 5. QA plan

**Platforms.** All five. The canvas is a `Canvas` with gesture handling and a
force simulation; the five-platform value here is the gestures, not the
picture.

**Not tested here.** The rendering itself — node positions, edge routing,
the cylinder projection. A flow can assert that the canvas composed and that
the stats are right; it cannot assert that the graph is legible. Also not
tested: the force simulation's settling, which is time-dependent and would
make the gate flaky for no assertion gained.

**Observed or read.** Every `where:` and every answer in §2.1 is read from
source (CIRISServer v0.7.5, the client at this commit); none is observed on a
node yet.

## 6. Card vs API vs CC — the delta

1. **Tags — closed.** The controls, the two counts, the state of the picture,
   each memory and the lines of its details carry their tags (§2.1), so a flow
   can press what a person presses. The counts per scope, the line about the cut
   and the AI mark are not drawn yet, so they have none.
2. **Empty and error render together — closed** (`graphBody`), for a first
   read. A re-read that fails still leaves the last picture under the banner
   (`graph-stale-picture`).
3. **Build flag — closed.** Graph and Memory are both offered without an AI
   assistant, under More › This device, and both read `/v1/memory/*` from the
   node.
4. **CC: the same envelope gap as CSD-027.** The graph colours nodes by
   `GraphScope` (`ColorTheme.kt:183–186`) and knows nothing of `cohort_scope`.
   The per-scope breakdown (`graph_stat_by_scope`) is the one place in the app
   where a person could learn "18 of your memories are visible to a
   community", and it is computed from the graph axis, not the visibility axis.
   Same ask as CSD-027 §6.4 — the CC 2.1 envelope on the memory reads — and
   this screen is where it would pay off most, because a count is easier to
   act on than a list. Asks of CIRISServer with CSD-027: a reason id on the
   gate's 403 (it sends a sentence only), and a generated marking on a memory
   (CC 3.4.14), which no member of the timeline answer carries.
5. **A memory whose links cannot be read is silent (CIRISServer).**
   `get_timeline` skips a memory whose edges fail to read
   (`memory_api.rs:389`, `if let Ok(raw)`), so the link count can fall short
   with nothing said. The node also cuts the list itself: at most 1,000
   memories a scope, and since CIRISServer 0.7.7 the answer says so
   (`truncated: true`), with the telemetry nodes left out before the cut.
   The client does not read that member yet, and `cut` covers only its own
   1,000 (gap `graph-cut-unsaid`). Read from source; not observed.
6. **Recommended placement: unchanged.** Graph and Memory sit next to each
   other under This device, and they do.

## 7. Review — runtime group

Card checked against CIRISAgent `main` and CIRISServer `main`. Tests: `client/shared/src/desktopTest/.../viewmodels/RuntimeGroupReviewTest.kt`.

**Checked:** `GET /v1/memory/timeline` on both hosts; the node's shape is reduced
(`buckets` null, `consent_stream` / `expires_at` null) and the graph reads only
nodes and edges, so nothing it draws depends on the dropped fields.

**Still open:** `GET /v1/memory/{id}/edges` (served by both) is wired
(`getNodeEdges`) and uncalled. An id with `/` is read by the node at v0.7.5
(`memory_api.rs:476-482`, `get_node_rest` joins the rest of the path back
into the id), so the earlier note that such ids fail on a node, and its
`blocked_by: CIRISServer#661`, no longer hold (#661 is closed, and is about
the reads' storage partition, not ids). Read from source; not observed.

**Stage:** building → building.
