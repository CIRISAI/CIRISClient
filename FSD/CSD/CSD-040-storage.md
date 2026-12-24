# CSD-040 — Storage (More › this device › Storage)

**CSD**: CSD-040 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, wave 1
**Flow**: `testing/flows/drafts/csd-040-storage.yaml` (floor `unreleased`)

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can see how much this node is actually holding — how many graph rows,
of what kinds, in which scopes, and where on disk — without opening a database.**

Serves **CC 3.1.3 `corpus_health:*`** and the substrate-self-report class at
**CC 3.4.3**: persist reports on its own corpus, and no one else may report on it
for it. That is the constitutional reason the numbers on this card are read-only
and the card has no write of any kind.

The card is **in the wrong instrument** and §6 says so with the CC reason.

## 2. Surface (what)

```yaml csd:surface
surface: storage
screen: Storage
```

`nav_map` derives `destination_more -> nav_more_device ->
nav_epistemic_storage` (CSD-149 §2.7).

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "system:*"
    use: display-only
    type: int
    example: 18422
    renders: "Total nodes — 18422"
    tag: row_storage_total_nodes
  - ceg: "system:*"
    use: display-only
    type: int
    example: 96
    renders: "New (24h) — 96. The node counts rows CHANGED in the last 24 hours (memory_api.rs:319-324, updated_after), not rows created; the label says new (§2.2, recent-called-new)"
    tag: row_storage_recent_nodes
  - ceg: "system:*"
    use: display-only
    type: timestamp
    example: "2025-11-04T08:12:00Z"
    renders: "Oldest (approx.) — 2025-11-04T08:12:00Z. HEURISTIC, and the card says so: the server takes it from the newest page of up to 1000 rows per scope (the server comment's word; the drawn sentence says the first 1,000, see section 5), not a full scan (memory_api.rs:325-331), and from each row's last update. The total and the per-scope counts are exact (a scope that cannot be counted refuses the whole read, :305-308); the per-type and 24-hour counts leave out, silently, a scope whose own count failed (:314-324); these two dates are not exact — row_storage_dates_heuristic says it under them. Drawn only when the node sent it."
    tag: row_storage_oldest
  - ceg: "system:*"
    use: display-only
    type: timestamp
    example: "2026-09-25T06:40:11Z"
    renders: "Newest (approx.) — 2026-09-25T06:40:11Z (same heuristic caveat, same line)"
    tag: row_storage_newest
  - ceg: x_private:disk_read_failure
    use: display-only
    type: string
    example: "The disk facts come from the AI assistant, and this device runs without one."
    renders: "in the On disk card's PLACE when /v1/system/agent-mode did not answer — storage_disk_not_on_this_node for a host without the route, storage_disk_error otherwise. A missing card and a card that was never asked for used to look identical."
    tag: storage_disk_not_on_this_node
  - ceg: "corpus_health:n_eff_measurable"
    use: display-only
    type: int
    example: 4102
    renders: "one row per node type, e.g. `concept — 4102`; the card draws the histogram and never names it as corpus health"
    tag: "row_storage_type_{type}"
  - ceg: x_private:nodes_by_graph_scope
    use: display-only
    type: int
    example: 912
    renders: "one row per GRAPH scope, e.g. `local — 912`. NOT `cohort_scope`: these are the memory graph's own scopes, and the two vocabularies do not overlap."
    tag: "row_storage_scope_{scope}"
  - ceg: x_private:data_dir
    use: display-only
    type: string
    example: "/home/emoore/ciris"
    renders: "Data directory — /home/emoore/ciris (mono)"
    tag: row_storage_data_dir
  - ceg: x_private:available_disk_bytes
    use: display-only
    type: int
    example: 214748364800
    renders: "Available — 200.0 GB"
    tag: row_storage_available
```

**`system:*` is the wildcard family and it is being used as one.** The registry
gives persist a single `system:*` prefix (CC 3.1.3, reserved,
`substrate-self-report` under CC 3.4.3) and the graph-store counters are exactly
that: the substrate saying how much of itself there is. `use` is `display-only`
throughout — CC 3.4.3 reserves emission to the substrate, and an `emit` here
would be a load error in the checker, correctly.

The `row_storage_scope_*` histogram is deliberately **not** bound to a CC family.
CC 3.1.9 states that the seven-token ladders "MUST NOT be reconciled into a single
vocabulary"; the memory graph's scopes are a third vocabulary again, and binding
them to `cohort_scope` would assert a mapping CC forbids.

```yaml csd:states
populated: {tag: card_storage_graph, renders: "the graph-store card with its counters, the histograms, and the On disk card (or its failure line)"}
empty:     {tag: storage_empty, renders: "This device is not holding anything yet. — an all-zero graph (storageGraphState, StorageEmptyTest). Until 2026-09-28 a fresh node rendered `Total nodes — 0`, a number where there is nothing"}
loading:   {tag: storage_loading, renders: "a CircularProgressIndicator with no cards and no sentence"}
error:     {tag: storage_error, renders: "the errorContainer card, the read's message as the tag's text — visible, distinct from empty"}
```

All four are real. Empty is a pure classifier (`storageGraphState`, pinned by
`StorageEmptyTest`), so a fresh node never renders `Total nodes — 0`; populated
is the graph card rather than the screen frame, so a flow can tell a card from
a page.

**The eight `row_storage_*` tags, `card_storage_by_type` and
`card_storage_by_scope` exist** as the `tag` parameter of `StatRow`
(`StorageScreen.kt:114-148`), not as `testable("…")` literals, so a grep
for literals does not find them; the flow is written against them
(`testing/flows/drafts/csd-040-storage.yaml`). The error card is tagged
(`storage_error`); an all-zero graph renders `storage_empty`; a failed
`getAgentMode` is classified (`ReadFailure`) and said in the disk card's place
(`storage_disk_not_on_this_node` / `storage_disk_error`), never swallowed; the
two dates are labelled *(approx.)* with the reason under them.
The agent-mode parse defaults `mode` to PROXY and `data_dir` to ""
(`CIRISApiClient.kt`), so a disk card that reads an empty directory is a parse
default, not a reading — outside this card's reach.

### 2.1 The screen as a function of its inputs (CSD/5)

Two reads, two blocks, no write. The screen asks `GET /v1/memory/stats` and then
`GET /v1/system/agent-mode` once, when it opens (`StorageScreen.kt`, one
`LaunchedEffect(Unit)`; its state is `remember`ed in the composable, so each
visit starts with nothing read). It has no control of its own: no refresh, no
row to open. The way out is the shell's (CSD-149 §2.7).

The first read is the node's own route, served before anything is passed to an
AI assistant; the second is the AI assistant's, and a device without one answers
it with a bare 404. What each can answer is the node's at CIRISServer v0.7.5 and
the AI assistant's at CIRISAgent v3.0.13; the comments in `csd:inputs` cite both.
Every node-side claim here is **read from source**; none was observed on a node
for this section.

**The screen does not ask whether an AI assistant is attached** (the probed
`ClientMode`; the read named `mode` below is the disk read, named for its
route). It asks both reads whatever the install is, and the shell offers it on
every install (`EpistemicNav.kt`, `NavSurface.Storage`, "Live (no gate)"). So
the install with no AI assistant is in the model as the disk read's `not_here`
answer, not as a context.

```yaml csd:inputs
reads:
  # GET /v1/memory/stats (CIRISServer v0.7.5, src/memory_api.rs:293-342, mounted at :595 on the read API,
  # src/compose.rs:1603). The node's own route: it matches before the brain fallback (compose.rs:1612-1626), so with
  # or without an AI assistant this read is answered by the node. Operator-gated (memory_api.rs:593, :599;
  # src/auth/operator_gate.rs:35-47): a caller on the node's own host passes with no session (:40-41), anyone else
  # needs an owner session (src/federation_peers.rs:172-201).
  #   counted: 200 {data: {total_nodes, nodes_by_type, nodes_by_scope, recent_nodes_24h, oldest_node_date,
  #     newest_node_date}} (memory_api.rs:334-341). A scope with no rows adds nothing (:309-311); a scope with rows
  #     adds itself to nodes_by_scope (:312), so the total is above zero exactly when nodes_by_scope is not empty.
  #     Its types are added only if that count does not fail (:314-318), its 24-hour count likewise (:319-324), and
  #     its dates only if the newest page of up to 1000 rows can be read (:325-331), all silently: a store with rows
  #     can answer no types and no dates.
  #   refused: 501 {error, reason_id: memory.no_graph_backend} when this device's store has no graph to read
  #     (memory_api.rs:256-260), and 503 {error, reason_id: memory.graph_unreadable, detail} when counting a scope
  #     fails (:262-264, :307). Keyed on reason_id (src/auth/refusal.rs:56-71).
  #   declined: the operator gate's 401 {error: "missing bearer session token" | "invalid or expired session"} and
  #     403 {error: "... require the owner (SYSTEM_ADMIN) role"} for a signed-in person who is not the owner
  #     (federation_peers.rs:180-198, err at :114-116). Prose and no id, so it is not named `refused` and nothing is
  #     keyed on it. The client's session gate first trades a refused session for a new one and asks once more
  #     (CIRISApiClient.kt installSessionRetry; the generated MemoryApi takes the same plugins).
  # Any other status is `failed`: the gate's 503 {error: "store: ..."} when it cannot read the session store
  # (federation_peers.rs:199), a timeout, a body that does not decode.
  stats:
    via: {verb: GET, path: /v1/memory/stats}
    of: []
    carries:
      answer: {type: enum, values: [counted, refused, declined], keyed_on: reason_id}
      # The store holds at least one row (total_nodes above zero, nodes_by_scope not empty).
      holds: {type: bool, facet: data}
      # nodes_by_type is not empty.
      typed: {type: bool, facet: data}
      # oldest_node_date and newest_node_date were sent (both or neither: memory_api.rs:326-331).
      dated: {type: bool, facet: data}
    where:
      - "stats.answer = counted or not (stats.holds or stats.typed or stats.dated)"
      # Types and dates come only from a scope that holds rows (memory_api.rs:309-331).
      - "stats.holds or not (stats.typed or stats.dated)"
  # GET /v1/system/agent-mode (CIRISAgent v3.0.13, routes/system/agent_mode.py:78-84, under the /system prefix,
  # routes/system/__init__.py:39, :78; require_observer, so any signed-in session). The node does not serve it
  # (absent from CIRISServer v0.7.5's python/ciris_server/routes.tsv) and passes it to its AI assistant
  # (src/compose.rs:1612-1626).
  #   measured: 200 {data: {mode, available_disk_bytes, server_minimum_disk_bytes, server_eligible, data_dir}}
  #     (agent_mode.py:62-75). available_disk_bytes is 0 when the disk could not be measured (:55-58) and data_dir is
  #     "." when it could not be resolved (:33-40); the screen draws 0 bytes as "—" (formatBytes).
  #   refused: 423 {detail: {kind: stopped_by_owner, message, since}}, the owner's stop, to a caller with a valid
  #     session (middleware/held_allowlist.py:52-81; the route is not on the allowlist, :27-36). `kind` is the id.
  #   declined: 401 {detail: "Missing authorization header" | "Invalid authorization format" | "Invalid session
  #     token"} (dependencies/auth.py:174, :181, :338). A sentence and no id.
  #   limited: 429 {detail, error: rate_limit_exceeded, retry_after}, the agent's rate limiter
  #     (middleware/rate_limiter.py:310-316).
  #   not_here: a bare 404. A node with no AI assistant mounts no fallback, so the path is no route there
  #     (compose.rs:1626). No id.
  # Any other status is `failed`: the agent's 503 "Identity verification unavailable" (dependencies/auth.py:365), the
  # node's 502 when its AI assistant does not answer (src/proxy.rs:281-284), a timeout (10 s, CIRISApiClient.kt
  # getAgentMode), a body that does not decode.
  mode:
    via: {verb: GET, path: /v1/system/agent-mode}
    of: []
    carries:
      answer: {type: enum, values: [measured, refused, declined, limited, not_here], keyed_on: kind, served_by: agent}
defs:
  counted: "stats = ok and stats.answer = counted"
  held: "stats = ok and stats.answer = counted and stats.holds"
  measured: "mode = ok and mode.answer = measured"
# Read-only: once both reads have answered (or failed) the screen asks nothing more and offers nothing of its own.
terminal: "stats != idle and mode != idle"
terminal_why: "CSD-040 section 2.1: the screen asks both reads once when it opens and has no control; the way out is the shell's (CSD-149 section 2.7)"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/StorageScreen.kt
instances:
  # The page: the scroll column that holds everything below (StorageScreen.kt:78-86).
  - {id: page, primitive: CardShell, was: screen_storage}
  # The graph store's block. `refused` is the node's no: no graph on this device's store, a graph it could not read
  # (both keyed on reason_id), or the operator gate's 401/403 (prose, no id).
  - id: store
    primitive: StateBlock
    of: stats
    states:
      idle:      "stats = idle"
      loading:   "stats = pending"
      error:     "stats = failed"
      refused:   "stats = ok and stats.answer in [refused, declined]"
      empty:     "counted and not stats.holds"
      populated: held
    was:
      loading: storage_loading
      error: storage_error
      empty: storage_empty
      populated: card_storage_graph
  # The graph-store card and its counters (StorageScreen.kt:114-125).
  - {id: graph, primitive: CardShell, of: stats, present: held}
  - {id: total_nodes, primitive: Metric, of: stats, present: held, shown: held, was: row_storage_total_nodes}
  - {id: recent_nodes, primitive: Metric, of: stats, present: held, shown: held, was: row_storage_recent_nodes}
  # The two dates, each drawn only when the node sent it, labelled approximate, and the line that says why.
  - {id: oldest, primitive: FieldRow, of: stats, present: "held and stats.dated", was: row_storage_oldest}
  - {id: newest, primitive: FieldRow, of: stats, present: "held and stats.dated", was: row_storage_newest}
  - {id: dates_heuristic, primitive: FieldRow, of: stats, present: held, was: row_storage_dates_heuristic}
  # One count per node type, and one per graph scope (StorageScreen.kt:128-142).
  - {id: by_type, primitive: CardShell, of: stats, present: "held and stats.typed"}
  - {id: node_type, primitive: Metric, of: stats, per: node_type, present: "held and stats.typed", shown: "held and stats.typed", was: "row_storage_type_$k"}
  - {id: by_scope, primitive: CardShell, of: stats, present: held}
  - {id: graph_scope, primitive: Metric, of: stats, per: graph_scope, present: held, shown: held, was: "row_storage_scope_$k"}
  # The disk facts' block. `refused` is the AI assistant's no: the owner's stop (keyed on detail.kind), a 401, or the
  # rate limiter's 429. A bare 404 is a device with no AI assistant.
  - id: disk_read
    primitive: StateBlock
    of: mode
    states:
      idle:             "mode = idle"
      loading:          "mode = pending"
      error:            "mode = failed"
      refused:          "mode = ok and mode.answer in [refused, declined, limited]"
      not_on_this_node: "mode = ok and mode.answer = not_here"
      populated:        measured
    was:
      error: storage_disk_error
      not_on_this_node: storage_disk_not_on_this_node
      populated: card_storage_disk
  - {id: disk, primitive: CardShell, of: mode, present: measured}
  - {id: data_dir, primitive: FieldRow, of: mode, present: measured, was: row_storage_data_dir}
  - {id: available, primitive: Metric, of: mode, present: measured, shown: measured, was: row_storage_available}
```

```yaml csd:acts
acts:
  # Not a press: the screen asks as it opens (StorageScreen.kt:54-70, LaunchedEffect(Unit)). The code asks the disk
  # read after the graph read has ended; the model asks both at once (CSD5 section 6, item 1: order is not modelled).
  - {id: entry, present: "stats = idle", effect: [{ask: stats}, {ask: mode}]}
```

**Reading the blocks.** Nothing on this screen writes, so no row, no confirm
and no transition cell applies; the card's §1 says why (CC 3.4.3: the substrate
reports on its own corpus, and nobody reports on it for it). The graph store is
one block: an answer with no rows is `empty` ("This device is not holding
anything yet."), never `Total nodes — 0`; an answer with rows draws the
counters, the two dates only when the node sent them, the line that says they
are estimates, one count per type when the node could count types, and one
count per graph scope. The disk facts are a second block, the AI assistant's:
on a device without one the bare 404 is said in its place
(`storage_disk_not_on_this_node`), and anything else that is not an answer is
said as a failed read, never as a card that is simply not there.

The node's refusal of the graph read has two ids, `memory.no_graph_backend`
(501, this device's store has no graph) and `memory.graph_unreadable` (503, a
scope could not be counted), and the operator gate adds a 401 or 403 with prose
and no id, for a caller who is neither on the node's own host nor its owner. The
AI assistant's refusal of the disk read is its owner's stop (423, keyed on
`detail.kind`), a 401, or its rate limiter's 429. The model draws each as the
block's `refused` state; the code draws every one of them as a failed read
(§2.2, `refusals-drawn-as-failed`).

What the model does not say (`CSD5.md` §6): that the two reads are asked one
after the other (the code waits for the graph read before it asks the disk
read, so the disk read is never out while the graph read is), the numbers
themselves, and whether they are right: this client cannot audit persist (§5).

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than what §2 and
§2.1 say, with a pattern that holds while it is so. `check_csd_code_gaps.py`
fails when an entry's pattern stops holding, so closing a gap means deleting its
entry in the same commit.

```yaml csd:code_gaps
- id: refusals-drawn-as-failed
  card: 'the node''s no to the graph read is the block''s refused state, with its own sentence per id (memory.no_graph_backend and memory.graph_unreadable, both in the bundle) and, for the operator gate''s prose answers, auth.not_the_owner for the 403 and auth.session_expired for a 401; the AI assistant''s no to the disk read is the disk block''s refused state: the owner''s stop (423, detail.kind stopped_by_owner) with notice.stop.text, a 401 with auth.session_expired, the rate limiter''s 429 (no sentence in the bundle yet)'
  code: 'getMemoryStats and getAgentMode throw on every status but 2xx with the status alone in the message and never read the body, so each refusal is drawn as a read that failed: the graph read''s error card (storage_error), and for the disk read "Couldn''t read this" (storage_disk_error); only a 404 is told apart (ReadFailure.of matches "404" in the message)'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: '(?s)\A(?=.*memoryApi\.getStatsV1MemoryStatsGet\(authHeader\(\)\)\s*logDebug\(method, "Response: status=\$\{response\.status\}"\)\s*if \(!response\.success\) \{\s*logError\(method, "API returned non-success status: \$\{response\.status\}"\)\s*throw RuntimeException\("API error: HTTP \$\{response\.status\}"\))(?=.*throw RuntimeException\("Agent-mode fetch failed: \$\{response\.status\}"\))'
- id: error-is-exception-text
  card: 'a graph read that failed draws mobile.state_read_failed, in the person''s language, as the disk block does, with a body that is true on this screen (read-failed-says-refresh)'
  code: 'the error card''s only text is the exception''s message ("API error: HTTP 503", a transport error, or "failed to load graph stats"), English and from no bundle'
  issue: 'CIRISClient#713'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/StorageScreen.kt
  open_while: 'error = e\.message \?: "failed to load graph stats"'
- id: spinner-outlives-graph-read
  card: 'the graph block is loading only while its read is out; once the read has failed the block is error alone (CSD/5 L2, L3)'
  code: 'the spinner (storage_loading) is drawn while `loading && stats == null`, and `loading` stays true until the disk read, asked after the graph read, has ended too: a graph read that fails draws the spinner above the error card until the AI assistant answers or the disk read times out (10 s)'
  issue: 'CIRISClient#713'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/StorageScreen.kt
  open_while: 'if \(loading && stats == null\)'
- id: disk-loading-not-drawn
  card: 'while the disk read is out the disk block is loading, and says so in its place'
  code: 'nothing is drawn in the disk facts'' place until the disk read has ended: the card needs an answer (`mode?.let`), the failure line needs `!loading`, and the page''s spinner is drawn only while the graph read is out'
  issue: 'CIRISClient#713'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/StorageScreen.kt
  open_while: 'if \(mode == null && !loading\)'
- id: block-states-untagged
  card: 'each block says its state on one tag whose value is the state: state_storage_store (idle, loading, error, refused, empty, populated) and state_storage_disk_read (idle, loading, error, refused, not_on_this_node, populated)'
  code: 'each state the code draws has a tag of its own (storage_loading, storage_error, storage_empty, card_storage_graph; storage_disk_error, storage_disk_not_on_this_node, card_storage_disk), and the states it does not draw (idle, refused, the disk block''s loading) have none, so a flow cannot ask either block which state it is in'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/StorageScreen.kt
  open_until: '"state_storage_store"'
- id: read-failed-says-refresh
  card: 'a failed read says only what can be done on this screen; the screen has no refresh (section 2.1, terminal), so the way to read again is to leave Storage and open it again. Open: whether the screen gains a refresh, as CSD-016 and CSD-027 have, or the sentence changes (CIRISClient decides, in this card)'
  code: 'the disk block''s failed read (storage_disk_error) draws ReadFailureBlock''s shared body, mobile.state_read_failed_body ("Nothing here is a reading until this works. Try refreshing."), on a screen with nothing to refresh'
  issue: 'CIRISClient#713'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ReadFailure.kt
  open_while: 'failedBody = localizedString\("mobile\.state_read_failed_body"\)'
- id: recent-called-new
  card: 'the second counter is what the node counts: rows changed in the last 24 hours (memory_api.rs:319-324, updated_after the cutoff), labelled so'
  code: 'the row is labelled "New (24h)", which says the rows were created in that window; a row that was only updated is counted too'
  issue: 'CIRISClient#713'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/StorageScreen.kt
  open_while: 'StatRow\("New \(24h\)"'
- id: words-built-in-code
  card: 'every word the screen draws is in the person''s language, from the bundle, and says "this device" for the device: the counts are of the memory graph''s rows, not of devices'
  code: 'the page''s label ("CIRISPersist · graph store"), the card titles ("Graph store", "Nodes by type", "Nodes by scope", "On disk") and the row labels ("Total nodes", "New (24h)", "Data directory", "Available") are English literals in StorageScreen.kt, in every language; "nodes" there are graph rows, and a person reads the system''s word for a device'
  issue: 'CIRISClient#713'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/StorageScreen.kt
  open_while: 'StatRow\("Total nodes"|title = "Nodes by type"|title = "Nodes by scope"|title = "On disk"|title = "Graph store"|"CIRISPersist · graph store"'
```

**Strings these need that the English bundle does not hold.** The 429's
sentence, the card titles and row labels above, a label for the 24-hour counter
that says "changed", and a failed-read body that does not say "Try refreshing"
on a screen with no refresh. Strings that exist and fit:
`mobile.state_read_failed` for `error`, `mobile.state_loading` for `loading`,
`mobile.storage_empty` for `empty`, `memory.no_graph_backend` and
`memory.graph_unreadable` for the graph read's two refusals (the server's
`error` text, word for word), `auth.not_the_owner` for the operator gate's 403,
`auth.session_expired` for a 401, `mobile.storage_disk_not_on_this_node` for the
disk block's `not_on_this_node`, `notice.stop.text` for the owner's stop.

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| graph-store counters | `GET /v1/memory/stats` | **CIRISServer** | live — at v0.7.5 the node's own route (`src/memory_api.rs:293-342`, mounted at `:595`), which matches before the brain fallback (`compose.rs:1612-1626`), so the AI assistant's `routes/memory.py` version is not what the app reads. **Operator-gated**, no longer unauthenticated: the node's own host, or an owner session (`memory_api.rs:593-599`, `auth/operator_gate.rs:35-47`). SQLite and PostgreSQL stores both answer (the 0.5 Postgres 503 stub is gone, `memory_api.rs:30-36`); a store with no graph answers 501 `memory.no_graph_backend` (`:256-260`), a scope that cannot be counted 503 `memory.graph_unreadable` (`:262-264`). Read from source (§2.1) |
| data dir + free disk | `GET /v1/system/agent-mode` | **CIRISAgent** (v3.0.13 `routes/system/agent_mode.py:78-84`) | **the AI assistant's** — CIRISServer v0.7.5 does not serve it (`routes.tsv`) and passes it to its AI assistant when one is loaded; a device without one answers a bare 404, drawn as `storage_disk_not_on_this_node` |
| the heuristic flag on the two dates | — | CIRISServer | **missing** — the route does not mark `oldest_node_date` / `newest_node_date` as approximate. The client labels them *(approx.)* itself and says why under them (`row_storage_dates_heuristic`), from the server source rather than the wire; the ask for a wire flag stands, because a label the client writes can drift from what the server does |

## 4. Flow (how)

Sign in on a node; open More › this device › Storage.

```yaml
expect:
  state: populated
  visible: [screen_storage, card_storage_graph, row_storage_total_nodes]
  number: {row_storage_total_nodes: {min: 1}}
  count: {of: "row_storage_type_*", min: 1}
```

On a node whose store has no graph (501 `memory.no_graph_backend`), or whose graph could not be counted (503 `memory.graph_unreadable`). Today the code draws either as the error card (§2.2, `refusals-drawn-as-failed`); the model's `refused` state has no tag until the block's state tag lands (`block-states-untagged`):

```yaml
expect:
  state: error
  visible: [storage_error]
  absent: [card_storage_graph]
```

On a fresh node, where the graph holds nothing:

```yaml
expect:
  state: empty
  visible: [storage_empty]
  absent: [card_storage_graph, row_storage_total_nodes]
```

On a device with no AI assistant (the node answers the disk read with a bare 404), the "On disk" card has no host, and its place says so:

```yaml
expect:
  visible: [storage_disk_not_on_this_node]
  absent: [card_storage_disk]
```

## 5. QA plan

Flow written (`testing/flows/drafts/csd-040-storage.yaml`, floor `unreleased`); it promotes to `testable` when the floor is a release and the flow runs on the matrix. **The floor stays `unreleased`** because the flow names `storage_disk_not_on_this_node`, which exists from client 0.5.225 but is built by interpolation (`ReadFailureBlock` builds `${tagPrefix}_not_on_this_node`), and the flow tag check (`testing/test_flows.py::_client_tag_strings`: whole literals and `$`-headed prefixes only) cannot see it; a promoted flow naming it fails that check. The fix is in that check, not the flow.

**Platforms.** All five. A store with no graph, or one that cannot be counted, is
a server-side fixture, not a client platform, and belongs in CIRISServer's
matrix (or the case proxy); this flow only needs the 501 or 503 to be reachable.

**Observed or read.** Every `where:` and every answer in §2.1 is **read from
source** (CIRISServer v0.7.5, CIRISAgent v3.0.13); none was observed on a node
for the CSD/5 section. The order of the newest-page query in persist
(`ciris-persist` v63.2.1, which `Cargo.lock` pins) was not read: no checkout of
that revision was at hand, so which of the two dates is exact, if either, is the
server comment's word (`memory_api.rs:325`, "the newest page"), not this card's.
The drawn sentence (`mobile.storage_dates_heuristic`) says "the first 1,000 rows
per scope"; which of the two is true waits on that read.

**Not tested here.** Whether the counters are *right* — this client cannot audit
persist; the heuristic dates, for the same reason.

## 6. Delta — card vs API vs CC

* **Wrong instrument, and CC says which one.** "Everything I shared" is the
  subject-side consent instrument (CC 3.3.1): what *I* put out, and my authority
  over it. This card reports the substrate's own corpus — `system:*` and
  `corpus_health:*`, both **persist-owned substrate-self-report** families under
  CC 3.4.3, which is the opposite relation: the substrate speaking about itself,
  not me speaking about mine. It also shares two of its four cards with CSD-036
  (`data_dir`, `availableDiskBytes`, from the same call). **Recommended
  placement: My things › This node**, beside Network and Graph (done:
  CSD-149 §2.7 places it under More › this device). That leaves
  Everything I shared holding exactly one card, Data — which is correct, because
  Data is the only card in the app that is actually about what this person
  shared.
* **Same wrong-host as CSD-036 — said on the card.** On a node-only build the
  "On disk" card has no host. The failure is classified and rendered in the
  card's place (`storage_disk_not_on_this_node` / `storage_disk_error`), so a
  missing card and a card that was never asked for do not look identical.
* **A heuristic presented as a fact — labelled.** `oldest_node_date`
  and `newest_node_date` are computed from a 1000-row page per scope. The client
  labels them *(approx.)* and says why (`row_storage_dates_heuristic`), from the
  server source. **Ask (CIRISServer) stands:** mark them `approximate: true` on
  the response, so the label follows the wire and not a reading of the code.
  AGENTS.md's own rule — heuristic surfaces say they are heuristic — applies to
  a screen as much as to a gate. The same sentence says "the counts are exact",
  which holds for the total and the per-scope counts and not always for the
  others: a scope whose per-type or 24-hour count fails is left out of those
  without a word (`memory_api.rs:314-324`). **Ask (CIRISServer):** refuse, or
  mark the answer partial, rather than drop a scope silently.
* **Tags.** All four state tags are real, and the flow is staged
  (`testing/flows/drafts/csd-040-storage.yaml`, `client: unreleased`). The stage
  stays `building` until a release carries the tags and the floor can flip.
  The CSD/5 section derives new tags (`check_csd5.py --tags CSD-040`: the
  counters become `stat_storage_*`, the dates and the data directory
  `txt_storage_*`, each block one `state_storage_*` tag); the Kotlin keeps the
  old ones under `was:` until the rename, which lands with the flow.
* **Copy.** The card's labels ("Graph store", "Total nodes", "On disk"…) are
  English literals in `StorageScreen.kt`, not bundle keys; the empty, failure
  and heuristic lines are keyed. Declared in §2.2 (`words-built-in-code`,
  `recent-called-new`), with the other places the code is behind §2.1.
