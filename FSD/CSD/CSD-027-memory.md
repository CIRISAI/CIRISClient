# CSD-027 — Memory (what the node holds, as a list)

**CSD**: CSD-027 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, "This node"
**Flow**: unwritten — the tags below are the contract the flow will drive

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can search everything their node remembers, open one memory, and
see which scope it was filed under — because the scope is who else can see it.**

The memory graph lives under This node, not Files, because Files holds files
(the Locked Spec). This card carries a question Files does not: a memory node has a `scope`
(`local` / `identity` / `environment` / `community`), and under CC 2.3.3 the
visibility axis — `cohort_scope` + `family_id` / `community_id` — is what
decides who can see the bytes. A list that renders scope as a colour swatch has
rendered the most consequential field as decoration.

## 2. Surface (what)

```yaml csd:surface
surface: memory
screen: Memory
```

Under the destinations shell, which every person's app draws (CSD-149),
`nav_map` derives `destination_more -> nav_more_device -> nav_epistemic_memory`
(More › This device › Memory, `ShellDestination.kt`, `MORE_DEVICE`). It is drawn
with or without an AI assistant: every route this screen calls is served by the
node, and `MORE_DEVICE` has no agent-only card. See §6.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:memory_node_id
    use: display-only
    type: string
    example: "obs_4a19c2ef01"
    renders: "obs_4a19c2ef — the node id (memory_label_id)"
    tag: "memory_row_*"
  - ceg: x_private:memory_node_type
    use: read
    type: "enum[OBSERVATION,CONCEPT,IDENTITY,CONFIG,TSDB_SUMMARY,AUDIT_ENTRY]"
    example: "OBSERVATION"
    renders: "Observation — the node type, and the filter chip vocabulary (memory_node_type)"
    tag: chip_memory_node_type_all
  - ceg: x_private:memory_scope
    use: read
    type: "enum[local,identity,environment,community]"
    example: "community"
    renders: "Shared with a community — memory_scope_community. Today this is a coloured chip (ColorTheme.kt:183–186) and nothing else."
    tag: "chip_memory_recent_scope.*"
  - ceg: x_private:memory_cohort_scope
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "Who can see this — the CC 2.1 envelope's `cohort_scope`, plus `community_id` / `family_id` where set. NOT SENT: `/v1/memory/query` returns the graph node, not the envelope the bytes were filed under, so this screen cannot tell a self-scoped memory from a federated one. CC 2.3.3 makes these different axes and the screen has only the graph one."
    tag: "proposed:memory_receipt_scope"
    blocked_by: CIRISServer#661
  - ceg: "custody:{kind}"
    bind: {kind: ack}
    use: display-only
    type: float
    example: 1.0
    renders: "This node holds the bytes — the holding claim custody:ack:v1 at the content's scope (CC 3.1.3.3; rc22 retired holds_bytes:sha256:{prefix}, the old CC 3.1.9.1 directory row). Load-bearing by its ABSENCE: CC 5.2 forbids emitting this for `cohort_scope: self | family` unconditionally, so a memory with no holds_bytes row is not missing, it is invisible on purpose."
    tag: "proposed:memory_holds_bytes"
  - ceg: x_private:memory_created_at
    use: display-only
    type: timestamp
    example: "2026-09-24T11:02:19.000Z"
    renders: "Remembered 2 days ago (memory_label_created / memory_label_updated)"
    tag: txt_memory_opened_created
  - ceg: x_private:memory_total_nodes
    use: display-only
    type: int
    example: 8412
    renders: "8,412 memories (memory_total_nodes) — from GET /v1/memory/stats"
    tag: stat_memory_total
  - ceg: x_private:memory_attributes
    use: display-only
    type: "list[string]"
    example: ["channel=discord:general", "confidence=0.82"]
    renders: "the attributes block on the details sheet (memory_attributes)"
    tag: txt_memory_opened_attributes
```

```yaml csd:states
populated: {tag: memory_list}
empty:     {tag: memory_empty, renders: "memory_no_memories + memory_no_memories_desc + memory_try_graph — 'Nothing here yet' and a nudge toward the graph view"}
loading:   {tag: memory_loading, renders: "the frame with a progress affordance and no sentence (MemoryViewModel sets isLoading before both reads)"}
error:     {tag: memory_error, renders: "the error card (`memory_error`, drawing `MemoryScreenState.error`), alone: `memoryShowsEmpty` draws memory_no_memories only after a read that succeeded. Its words are one English sentence from the view model, whatever the node answered (gap answers-one-error)"}
```

**The §2.2 failure this card was written for is closed**: a refused read is
no longer drawn as an empty memory (`memoryShowsEmpty`, MemoryScreen.kt). What
is left is that every answer that is not a list is the same English sentence
(`answers-one-error`).

### 2.1 The screen as a function of its inputs (CSD/5)

The screen is a function of four reads, the person's search text and three
filters, and the filter panel. Every route goes to the node (`NodeRoutes`), and
line numbers below are CIRISServer v0.7.5 and CIRISAgent v3.0.13. The node
serves the three GETs itself, behind its operator gate (`src/memory_api.rs`,
`router`; `src/auth/operator_gate.rs`, `require_operator`): a caller on the
node's own host passes, any other caller needs the owner's session.

```yaml csd:inputs
local:
  # What the person typed in the search box (MemoryScreen.kt `searchQuery`, a remember: blank each time the screen
  # opens).
  query:        {type: text}
  # The filter panel is open (MemoryScreen.kt `showFilters`, a remember: closed each time the screen opens).
  filters_open: {type: bool}
  # The scope and the type the lists are narrowed to. `all` is every one, picked at first: it hides nothing, so it
  # costs the person nothing. `one` stands for any one option: the four scopes (local, identity, environment,
  # community), or the five types the panel offers (concept, observation, identity, config, tsdb_data).
  scope:        {type: enum, values: [all, one]}
  type_filter:  {type: enum, values: [all, one]}
  # How far back the recent list reaches. `day`, the last 24 hours, is picked at first, and what it costs is said
  # where it is drawn: a memory last changed before then is not in the list until a longer range is picked (the
  # totals still count it). `other` stands for 6 hours, 2 days or a week. The search is not narrowed by it.
  range:        {type: enum, values: [day, other]}
reads:
  # GET /v1/memory/stats (CIRISApiClient.getMemoryStats; src/memory_api.rs, get_stats).
  #   counted: 200 {data: {total_nodes, nodes_by_type, nodes_by_scope, recent_nodes_24h, oldest_node_date,
  #     newest_node_date}}, counted over the four scopes.
  #   not_counted: any other answer the node gives, each drawn on the recent list's block, which the same gate and
  #     the same store answer: the gate's 403 for a session that is not the owner's, 501 memory.no_graph_backend,
  #     503 memory.graph_unreadable. The totals draw an em dash for each, never 0.
  # A 401 is the session layer's (SessionRetry), not this read's. The gate's 503 ("store: ...", a sentence and no
  # id) or a reply that cannot be read is `failed`.
  stats:
    via: {verb: GET, path: /v1/memory/stats}
    of: []
    carries:
      answer: {type: enum, values: [counted, not_counted]}
      # The answer counts at least one type. The node leaves a scope's types out when it cannot count them
      # (`if let Ok(t) = g.count_nodes_by_type(scope)`), so a total may come with no types.
      types: {type: bool, facet: data}
    where:
      - "stats.answer = counted or not stats.types"
  # GET /v1/memory/timeline?hours=24&scope=&type= (CIRISApiClient.getMemoryTimeline; src/memory_api.rs,
  # get_timeline): the memories of the scope, or of all four, last changed within the range, at most 1,000 a scope
  # (500 before CIRISServer 0.7.7), newest first; `truncated: true` in the answer when some were left out.
  #   listed: 200 {data: {memories: [node], edges, start_time, end_time, total, buckets}}.
  #   declined: 403 {error: "federation peer sideband writes require the owner (SYSTEM_ADMIN) role"} from the gate
  #     (src/federation_peers.rs, require_owner_session): signed in, not as the owner. A sentence and no id
  #     (section 3 asks CIRISServer for one), drawn as auth.not_the_owner.
  #   not_kept: 501 {reason_id: memory.no_graph_backend}: this device's store has no memory graph (`graph`).
  #   unreadable: 503 {reason_id: memory.graph_unreadable}: the graph could not be read (`unreadable`).
  # A 401 is the session layer's. The gate's 503, a 400 memory.unknown_scope (an answer to a scope this screen
  # never sends; nothing the person does changes it) and a reply that cannot be read are `failed`.
  timeline:
    via: {verb: GET, path: /v1/memory/timeline}
    of: [scope, type_filter, range]
    carries:
      answer: {type: enum, values: [listed, declined, not_kept, unreadable]}
      # At least one memory is listed.
      rows: {type: bool, facet: data}
      # A listed memory is marked as made by the AI assistant (CC 3.4.14 R1, R2). No member of the node's answer
      # carries it today (WireNode: id, type, scope, attributes, version, updated_by, updated_at; section 6 asks).
      generated: {type: bool, facet: data}
    where:
      - "timeline.answer = listed or not timeline.rows"
      - "timeline.rows or not timeline.generated"
  # POST /v1/memory/query {query, scope, type, limit: 50} (CIRISApiClient.queryMemory), asked by Search. With no
  # AI assistant folded the node answers it itself, behind the same gate (src/memory_api.rs, write_without_brain ->
  # query_memory: a case-insensitive part of `attributes.content`, over the newest 500 memories of each scope).
  # With one folded the node forwards it (src/proxy.rs, reverse_proxy_writes) and the AI assistant answers
  # (routes/memory.py:369, any signed-in session; an OBSERVER is shown only the memories it created or took part in).
  # routes.tsv lists only the GET of /v1/memory/{node_id}: the node's POST to that path, with `query` as the id, is
  # this read (memory_api.rs, router: the write methods of the four paths go to write_without_brain).
  #   listed: 200 {data: [node]}.
  #   refused: 423 {detail: {kind: stopped_by_owner, message, since}}, the owner's stop (CIRISAgent
  #     middleware/held_allowlist.py); `kind` is the id. Only where an AI assistant is folded.
  #   declined: the gate's 403, as for `timeline`. Only where none is.
  #   not_kept and unreadable: 501 memory.no_graph_backend and 503 memory.graph_unreadable, as for `timeline`.
  # A 401 is the session layer's. The AI assistant's 500 and 503 (`detail`, a sentence and no id), the node's 502
  # when the AI assistant does not answer, a 400 (memory.query_malformed, memory.unknown_scope: a body this screen
  # never sends) and a reply that cannot be read are `failed`.
  results:
    via: {verb: POST, path: /v1/memory/query}
    of: [query, scope, type_filter]
    carries:
      answer: {type: enum, values: [listed, refused, declined, not_kept, unreadable], keyed_on: kind}
      # At least one memory matches.
      rows: {type: bool, facet: data}
      # A matching memory is marked as made by the AI assistant, as for `timeline`.
      generated: {type: bool, facet: data}
    where:
      - "results.answer = listed or not results.rows"
      - "results.rows or not results.generated"
  # GET /v1/memory/{node_id} (CIRISApiClient.getMemoryNode; src/memory_api.rs, get_node, and get_node_rest for an
  # id with a slash in it), asked when a memory is opened: the memory in the first scope that holds it.
  #   found: 200 {data: node}.
  #   missing: 404 {reason_id: memory.node_not_found}: no memory with this id is on this device. A memory the AI
  #     assistant's search listed may not be one the node's own graph holds.
  #   declined, not_kept and unreadable: as for `timeline`.
  # A 401 is the session layer's. The gate's 503 and a reply that cannot be read are `failed`.
  detail:
    via: {verb: GET, path: "/v1/memory/{node_id}"}
    of: []
    carries:
      answer: {type: enum, values: [found, missing, declined, not_kept, unreadable]}
      # The memory is marked as made by the AI assistant, as for `timeline`.
      generated: {type: bool, facet: data}
    where:
      - "detail.answer = found or not detail.generated"
defs:
  counted:       "stats = ok and stats.answer = counted"
  browsing:      "detail = idle and results = idle"
  searching:     "detail = idle and results != idle"
  recent_listed: "timeline = ok and timeline.answer = listed"
  recent_rows:   "browsing and timeline = ok and timeline.answer = listed and timeline.rows"
  found_listed:  "results = ok and results.answer = listed"
  found_rows:    "searching and results = ok and results.answer = listed and results.rows"
  opened_found:  "detail = ok and detail.answer = found"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/MemoryScreen.kt
instances:
  # The totals (MemoryStatsCard): every memory the node holds, and the count of each type. An em dash until the
  # node answered with them (L4).
  - {id: total, primitive: Metric, of: stats, shown: counted}
  - {id: by_type, primitive: Metric, of: stats, per: type, present: "counted and stats.types", shown: counted, was: "stat_memory_by_type.$type"}
  # The search box. Editing it lets go of the last search's answer (L11): it answered another question.
  - {id: search, primitive: Field, var: query, on_change: [{drop: [results]}]}
  # The filter panel (MemoryFiltersSection). A filter takes effect at once: the recent list is asked again over it,
  # and a search's answer taken over the old scope or type is let go (L11).
  - {id: scope, primitive: Choice, var: scope, present: filters_open, on_change: [{ask: timeline}, {drop: [results]}], was: "chip_memory_scope_${scope.value}"}
  - {id: node_type, primitive: Choice, var: type_filter, present: filters_open, on_change: [{ask: timeline}, {drop: [results]}], was: [chip_memory_node_type_all, "chip_memory_node_type_$type"]}
  - {id: time_range, primitive: Choice, var: range, present: filters_open, on_change: [{ask: timeline}], was: "chip_memory_time_range_${hours}h"}
  # The recent list, drawn while no search was asked and no memory is open.
  - id: recent
    primitive: StateBlock
    of: timeline
    present: browsing
    states:
      idle:             "timeline = idle"
      loading:          "timeline = pending"
      error:            "timeline = failed"
      # Signed in, not as the owner (auth.not_the_owner).
      refused:          "timeline = ok and timeline.answer = declined"
      # This device keeps no memory graph (memory.no_graph_backend).
      not_on_this_node: "timeline = ok and timeline.answer = not_kept"
      # The graph could not be read (memory.graph_unreadable).
      unknown:          "timeline = ok and timeline.answer = unreadable"
      empty:            "recent_listed and not timeline.rows"
      populated:        "recent_listed and timeline.rows"
    was: {loading: memory_loading, error: memory_error, empty: memory_empty, populated: memory_list}
  # One memory of the recent list (MemoryNodeCard): its type, its scope, the start of its words and when it last
  # changed.
  - {id: recent_memory, primitive: ItemRow, of: timeline, per: memory, present: recent_rows, was: "memory_row_${node.id}"}
  - {id: recent_type, primitive: Chip, of: timeline, per: memory, present: recent_rows, was: "chip_memory_recent_type.${node.id}"}
  - {id: recent_scope, primitive: Chip, of: timeline, per: memory, present: recent_rows, was: "chip_memory_recent_scope.${node.id}"}
  - {id: recent_words, primitive: FieldRow, of: timeline, per: memory, present: recent_rows, was: "txt_memory_recent_words.${node.id}"}
  - {id: recent_changed, primitive: FieldRow, of: timeline, per: memory, present: recent_rows, was: "txt_memory_recent_changed.${node.id}"}
  # The AI mark (CC 3.4.14 R1, R2): the memory's words are the AI assistant's. No chip, and never "Not AI", where the
  # memory carries no marking.
  - {id: recent_origin, primitive: Chip, of: timeline, per: memory, present: "recent_rows and timeline.generated"}
  # The search's answer, drawn in place of the recent list once Search was pressed and until the search is
  # cleared, edited or narrowed.
  - id: found
    primitive: StateBlock
    of: results
    present: searching
    states:
      loading:          "results = pending"
      error:            "results = failed"
      # The owner's stop (notice.stop.text) or, from the node, signed in but not as its owner (auth.not_the_owner).
      refused:          "results = ok and (results.answer = refused or results.answer = declined)"
      not_on_this_node: "results = ok and results.answer = not_kept"
      unknown:          "results = ok and results.answer = unreadable"
      # Nothing matches: said as that, and never drawn as the recent list.
      empty:            "found_listed and not results.rows"
      populated:        "found_listed and results.rows"
    was: {error: memory_error, populated: memory_list}
  - {id: found_memory, primitive: ItemRow, of: results, per: memory, present: found_rows, was: "memory_row_${node.id}"}
  - {id: found_type, primitive: Chip, of: results, per: memory, present: found_rows, was: "chip_memory_found_type.${node.id}"}
  - {id: found_scope, primitive: Chip, of: results, per: memory, present: found_rows, was: "chip_memory_found_scope.${node.id}"}
  - {id: found_words, primitive: FieldRow, of: results, per: memory, present: found_rows, was: "txt_memory_found_words.${node.id}"}
  - {id: found_changed, primitive: FieldRow, of: results, per: memory, present: found_rows, was: "txt_memory_found_changed.${node.id}"}
  - {id: found_origin, primitive: Chip, of: results, per: memory, present: "found_rows and results.generated"}
  # One memory, opened (NodeDetailsCard), in place of the lists.
  - id: opened
    primitive: StateBlock
    of: detail
    present: "detail != idle"
    states:
      loading:          "detail = pending"
      error:            "detail = failed"
      refused:          "detail = ok and detail.answer = declined"
      # No memory with this id is on this device (memory.node_not_found), or the device keeps no memory graph
      # (memory.no_graph_backend).
      not_on_this_node: "detail = ok and (detail.answer = missing or detail.answer = not_kept)"
      unknown:          "detail = ok and detail.answer = unreadable"
      populated:        opened_found
    was: {error: memory_error}
  # Its id, type and scope, when it was made and when it last changed, and its attributes. A value the node did not
  # send is drawn as not sent: the node sends no time a memory was made (section 6).
  - {id: opened_id, primitive: FieldRow, of: detail, present: opened_found}
  - {id: opened_type, primitive: FieldRow, of: detail, present: opened_found}
  - {id: opened_scope, primitive: FieldRow, of: detail, present: opened_found}
  - {id: opened_created, primitive: FieldRow, of: detail, present: opened_found}
  - {id: opened_changed, primitive: FieldRow, of: detail, present: opened_found}
  - {id: opened_attributes, primitive: FieldRow, of: detail, present: opened_found}
  - {id: opened_origin, primitive: Chip, of: detail, present: "opened_found and detail.generated"}
```

```yaml csd:acts
acts:
  # Not a press: the screen asks the totals and the recent list each time it opens (CIRISApp.kt, Screen.Memory ->
  # startPolling -> loadInitialData; stopPolling on leaving lets the next opening ask again).
  - {id: entry, present: "stats = idle", effect: [{ask: stats}, {ask: timeline}]}
  - {id: refresh, enabled: "stats != pending and timeline != pending", reason: mobile.common_loading, effect: [{ask: stats}, {ask: timeline}]}
  - {id: toggle_filters, effect: [{toggle: filters_open}]}
  # Search asks the node for the memories whose words hold what was typed, in the scope and type picked.
  - {id: search, present: "query != blank", effect: [{ask: results}]}
  - {id: clear_search, present: "query != blank", effect: [{drop: [results]}, {set: {query: blank}}]}
  # A memory of either list opens on a press of its card.
  - {id: open, per: memory, present: "recent_rows or found_rows", effect: [{ask: detail}], was: "item_memory_node_${node.id}"}
  - {id: close_details, present: "detail != idle", effect: [{drop: [detail]}]}
  # The graph view of the same memories (CSD-028).
  - {id: switch_graph, effect: [{leave: true}]}
```

**Reading the blocks.** The screen asks the totals and the recent list each
time it opens, and again on Refresh, which is off while either read is out and
says why ("Loading...", `mobile.common_loading`). The search, the open memory
and the filter panel start empty, closed and shut each time.

*The back arrow is a draft.* The fence below is not checked by the gate, which
reads only the `id:` it names. The screen draws no back arrow inside the shell.
`MemoryScreen` passes one, `btn_memory_back`, as `ScreenTopBar`'s
`navigationIcon`, and `ScreenTopBar` drops `navigationIcon` inside the shell
(`LocalInsideShell`). The shell wraps every signed-in screen, Memory included
(CIRISApp.kt, `showSidebar`), and its own arrow leaves. So the Kotlin's button
is never drawn. The fence names it so that its tag is accounted for. Deleting
the button closes gap `back-never-drawn`; then delete the fence too.

```yaml csd5-draft
acts:
  - {id: back, effect: [{leave: true}]}
```

**Where the code differs.** Each entry below is a reading of the client's
source today, not observed on a node.

```yaml csd:code_gaps
- id: ai-mark-not-drawn
  card: 'a memory whose words are the AI assistant''s carries the AI mark (CC 3.4.14 R1, R2) in the recent list, the search''s answer and the opened memory (recent_origin, found_origin, opened_origin)'
  code: 'the Kotlin draws no origin chip at all (no chip_memory_*_origin tag), and the client reads no generated marking from the node, which sends none yet (§6)'
  issue: 'CIRISClient#741'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/MemoryScreen.kt
  open_until: 'chip_memory_(recent|found|opened)_origin'
- id: back-never-drawn
  card: 'the screen draws no back of its own: inside the shell the shell''s arrow leaves'
  code: 'MemoryScreen passes btn_memory_back as ScreenTopBar''s navigationIcon, which ScreenTopBar drops inside the shell (ui/shell/ScreenTopBar.kt, LocalInsideShell), and the shell wraps the screen, so the tag is in the Kotlin and never drawn'
  issue: 'CIRISClient#734'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/MemoryScreen.kt
  open_while: 'testableClickable\("btn_memory_back"\)'
- id: answers-one-error
  card: 'each answer that is not a list is its own state, in the person''s language: signed in but not as the owner (refused, auth.not_the_owner), the owner''s stop (refused, notice.stop.text), no memory graph on this device (not_on_this_node), the graph could not be read (unknown); only a reply that cannot be read is error'
  code: 'every failure of the four reads is caught as an exception and becomes one English sentence written in MemoryViewModel (Failed to load timeline:, Search failed:, Failed to load node:, then the exception''s message), drawn in memory_error; the reason id the node sends is not read'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/MemoryViewModel.kt
  open_while: 'error = "Failed to load timeline: \$\{e\.message\}"'
- id: stats-failure-hidden
  card: 'the totals draw an em dash until the node answered with them, and for any answer that is not a count (L4)'
  code: 'fetchStats swallows a failure (Don''t fail the whole load for stats failure) and the screen draws MemoryStatsCard only when stats is held, so a failed count draws nothing, and a failed Refresh keeps the last count drawn as if it were current'
  issue: 'CIRISClient#708'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/MemoryScreen.kt
  open_while: 'if \(memoryState\.stats != null\) \{'
- id: search-empty-shows-recent
  card: 'a search''s answer is drawn in place of the recent list: loading while it is out, and a search that matches nothing says so (found, empty), never the recent list'
  code: 'the screen draws search results only when there are some (searchResults.isNotEmpty()); a search that matched nothing, or is still out (isSearching is set, and only the tag state_memory_found reads it), draws the recent list under it, so it reads as the search''s answer'
  issue: 'CIRISClient#708'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/MemoryScreen.kt
  open_while: '\} else if \(memoryState\.searchResults\.isNotEmpty\(\)\) \{'
- id: search-kept-across-visits
  card: 'the search, the open memory and the filter panel start empty, closed and shut each time the screen opens'
  code: 'the words searched, what they found, the open memory and the filter live in the app''s view model, and stopPolling() resets nothing but its start flag: a second visit opens on the last visit''s search, memory and filter'
  issue: 'CIRISClient#701'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/MemoryViewModel.kt
  open_while: 'logInfo\(method, "Stopping memory polling"\)\s*dataLoadStarted = false[^\n]*\s*\}'
- id: edit-keeps-results
  card: 'editing the search text lets go of the last search''s answer (L11): it answered another question'
  code: 'the field''s onValueChange only sets searchQuery; the results of the earlier text stay drawn under the new text until Search or clear is pressed'
  issue: 'CIRISClient#708'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/MemoryScreen.kt
  open_while: 'onValueChange = \{ searchQuery = it \}'
- id: open-draws-no-state
  card: 'opening a memory draws its block in place of the lists: loading while it is out, then the memory, or that no memory with this id is on this device (memory.node_not_found), or why it was not read'
  code: 'selectNode sets isLoading, which the screen draws only when both lists are empty, so a press draws nothing until the answer; a failure, a 404 included, is the English sentence above the list it was opened from'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/MemoryViewModel.kt
  open_while: 'error = "Failed to load node: \$\{e\.message\}"'
- id: created-is-updated
  card: 'when a memory was made is drawn only from what the node sent, and as not sent where it sent none'
  code: 'getMemoryTimeline, queryMemory and getMemoryNode fill createdAt from the node''s updated_at, so the time a memory last changed is drawn as the time it was made'
  issue: 'CIRISClient#708'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'createdAt = node\.updatedAt\?\.toString\(\)'
- id: refresh-off-no-reason
  card: 'Refresh is off while the totals or the recent list is out, and says why (mobile.common_loading, L5)'
  code: 'the IconButton is disabled on isLoading, which opening a memory also sets, and draws no reason; testableClickable is not passed enabled, so a driven press refreshes while it is off'
  issue: 'CIRISClient#700'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/MemoryScreen.kt
  open_while: 'enabled = !memoryState\.isLoading,\s*\n\s*modifier = Modifier\.testableClickable\("btn_memory_refresh"\) \{ onRefresh\(\) \}'
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| search | `POST /v1/memory/query` | **both** | live on CIRISServer (`/v1/memory/query`) and CIRISAgent (`memory.py`) |
| the recent list | `GET /v1/memory/timeline` | **both** | live |
| totals | `GET /v1/memory/stats` | **both** | live |
| one memory | `GET /v1/memory/{node_id}` | **both** | live |
| its envelope (`cohort_scope`) | — **unconfirmed** | CIRISServer | blocks `building` for `memory_receipt_scope` |
| its holding claim (`custody:ack:v1`) | — **unconfirmed** | CIRISServer | blocks `building` for `memory_holds_bytes` |

**All four live routes are served by the node.**

## 4. Flow (how)

Open More › This device › Memory.

```yaml
expect:
  state: populated
  count: {of: "memory_row_*", min: 1}
  visible: [input_memory_search, btn_memory_refresh, stat_memory_total]
```

Search for a string nothing matches.

```yaml
expect:
  state: empty
  visible: [memory_empty]
```

Clear it (`btn_memory_clear_search`) → the list again.

Open one memory.

```yaml
expect:
  visible: [txt_memory_opened_attributes, txt_memory_opened_scope, btn_memory_close_details]
```

Switch to the graph (`btn_memory_switch_graph`) → CSD-028.

Point the app at a node that refuses the query.

```yaml
expect:
  state: error
  visible: [memory_error]
  absent: [memory_empty]
```

Read in source, not observed: the last block passes today (`memoryShowsEmpty`),
with an English sentence in the card (`answers-one-error`). The search block
fails wherever the recent list holds a memory (`search-empty-shows-recent`).

## 5. QA plan

**Platforms.** All five.

**Not tested here.** A memory at `cohort_scope: family`. CC 5.2 makes those
structurally invisible outside the cohort, so the gate would have to stand up a
second member to see one — worth doing when `memory_receipt_scope` is served,
because the assertion that matters is that a family memory shows NO
holding claim (`custody:ack:v1`) and the screen does not read that as a defect.

## 6. Card vs API vs CC — the delta

1. **Wrong build flag — closed.** `Memory` was in `agentOnly` though every
   route it calls is served by `CIRISServer`; it is now offered without an AI
   assistant, in the grid and under More › This device (§2).
2. **The error state is drawn — closed**, as one English sentence whatever the
   node answered (`answers-one-error`).
3. **Tags.** The controls are tagged, and so now are the totals, the list, its
   states, each row and its parts, and the opened memory (`memory_list`,
   `memory_loading`, `memory_empty`, `memory_error`, `memory_row_*`,
   `item_memory_node_*`, the filter chips; §2.1). `btn_memory_back` is never
   drawn (`back-never-drawn`).
4. **CC conflict — the substantive one.** The screen's `scope` and the CC
   envelope's `cohort_scope` are different axes (CC 2.3.3 names three:
   visibility, revocability, delivery) and the screen shows only the first,
   as a colour. **Ask (CIRISServer): return the CC 2.1 envelope fields —
   `cohort_scope`, `community_id` / `family_id`, `subject_key_ids` — on
   `/v1/memory/query` and `/v1/memory/{node_id}`,** so a person can see who
   else can read a memory before they decide it is harmless.
5. **Recommended placement: unchanged, and the Locked Spec's reasoning holds.**
   Memory is not a file. It is the node's, not the AI assistant's, and the
   app now places it so (item 1).

## 7. Review — runtime group

Card checked against CIRISAgent `main` and CIRISServer `main`. Tests: `client/shared/src/desktopTest/.../viewmodels/RuntimeGroupReviewTest.kt`.

**Duplicate pair (Memory ↔ EnvironmentInfo CSD-002): two doors onto one READ,
kept.** Both call `POST /v1/memory/query`. Memory is the operator's graph browser
(any scope, any type, the node or the agent); EnvironmentInfo is Local community ›
Decisions asking the same route for one scope (`environment`) and drawing it as
the circle's have/want/need list, with add and delete. Same read, two audiences,
two acts; neither can stand in for the other. The mutating routes (store, delete)
are EnvironmentInfo's alone.

**Checked, no change needed:** stats match field for field on both hosts; the
query parameters are right; the 168 h cap matches the longest range.

**Closed:** the back arrow goes to This node (a bare node has no Interact).

**Still open**
- `createdAt` is filled from `updated_at` although `attributes.created_at` is
  parsed; `consent_stream` / `expires_at` (TEMPORARY vs PARTNERED) are dropped.
  Client-side.
- Node ids with `/` (`node/identity`) cannot be opened on a node: the node's
  `{node_id}` is one segment. Node search is exact-match on `content`. Both
  `blocked_by: CIRISServer#661` (memory reads).
- 403 vs 404 on a node read both render as "HTTP …".

**Stage:** building → building.
