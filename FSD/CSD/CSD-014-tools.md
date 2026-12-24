# CSD-014 — Tools (what the AI assistant can reach for, under More › This AI assistant)

**CSD**: CSD-014 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, wave 1
**Flow**: unwritten — the tags below are the contract the flow will drive

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**Before the AI assistant does anything on the person's behalf, the person can
read the whole list of things it is able to do, who supplies each one, and what
it costs.** A capability inventory is the precondition for informed delegation.
In CC 4.4.3.19 (`cohort`, the Self at login) the person's identity delegates to
the assistant's key, a `delegates_to` with the act-on-behalf scopes: what the
assistant does under it is its own row under its own key, and the person can
withdraw the delegation. CC 4.5.5 (`takedown-moderation`) states the walk for
duty actions: the principal is found by walking the `delegates_to` graph upward
from `attesting_key_id`, and is never a payload field. Either way the chain ends
at the person, and a person cannot weigh a delegation whose reach they have not
seen.

The falsifiable claim, and it is half-true today: **this screen shows what the
assistant can do.** It does. It does not show what the assistant must not do.
CC 3.1.5.4 (`apophatic`) makes the apophatic bound a first-class family,
`prohibited:{category}`: a closed set of categories, each scored −1
(NEVER_ALLOWED) or −0.5 (REQUIRES_SEPARATE_MODULE) and nothing else
(CIRISAgent's own set differs; §6, question 2). An inventory that lists only
capabilities is the reassuring half of the picture shown alone.

## 2. Surface (what)

```yaml csd:surface
surface: tools
screen: Tools
```

`nav_map` derives `destination_more -> nav_more_agent -> nav_epistemic_tools`
(More › This AI assistant › Tools) under the destinations shell, the app's only
shell. It is drawn only where an AI assistant is attached: `NavSurface.Tools` is
in the `MORE_AGENT` entry (`ShellDestination.kt`), every card of which is
agent-only (`ShellEntry.cards(hasAgent)`, `isAgentOnly`). That is correct: a
node with no AI assistant has nothing to hold a tool. The old top bar's Tools
item (`menu_tools`, `CIRISApp.kt:7189-7191`) is drawn only outside the shell
(`val showTopBar = !insideShell && …`, `:3181`), so never. The screen atlas
(`docs/atlas.json`, captured 2026-09-23 from 1.5.223) records an older chain,
through `nav_instrument_this_node`: it is a capture of that build, not of this
one.

**`EpistemicNav.kt:72-74` says otherwise and is stale.** Its comment reads *"the
agent-only Tools child is dropped from the surfaced tree (the Tools object
remains defined for route compatibility)"*. Both shells list it and `nav_map`
reaches it.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:tool_name
    use: display-only
    type: string
    example: "read_file"
    renders: "the row's title; the row is keyed by it (tool_read_file today, row_tools_tool.read_file derived)"
    tag: "tool_${tool.name}"
  - ceg: x_private:tool_provider
    use: display-only
    type: string
    example: "SecretsToolService"
    renders: "WHO SUPPLIES IT, under the title: the provider's Python class name as the AI assistant sends it (routes/system/tools.py:78), or two such names joined by a comma where two providers offer a tool of the same name (:99). Also the second filter"
    tag: "txt_tools_tool_provider.*"
  - ceg: x_private:tool_category
    use: display-only
    type: string
    example: "secrets"
    renders: "the category chip on the row, the token as sent ('general' where the tool states none). Also the first filter"
    tag: "chip_tools_tool_category.*"
  - ceg: x_private:tool_description
    use: display-only
    type: string
    example: "Read a file from the agent's working directory."
    renders: "under the title, two lines while the card is closed and all of it while it is open; nothing for an empty description"
    tag: "txt_tools_tool_description.*"
  - ceg: x_private:tool_when_to_use
    use: display-only
    type: string
    example: "When the user asks about the contents of a file they named."
    renders: "in the open card, the guidance the AI assistant itself is given, shown to the person unchanged; absent where the tool states none"
    tag: "txt_tools_tool_when_to_use.*"
  - ceg: x_private:tool_cost
    use: display-only
    type: float
    example: 1.0
    renders: "in the open card, 'Cost:' and the number, for a cost above 0 only. The AI assistant sends 0.0 for a tool that states no cost, so a 0 cannot be drawn as free and is not drawn. The wire names no unit; the Kotlin writes the English word 'credits' after the number (gap cost-unit-in-code)"
    tag: "stat_tools_tool_cost.*"
  - ceg: x_private:tool_parameters
    use: display-only
    type: "list[string]"
    example: ["path", "encoding"]
    renders: "in the open card, the tool's parameters by name, the required ones marked. Drawn today as the schema's top-level members with their raw JSON (gap parameters-drawn-raw)"
    tag: "txt_tools_tool_parameters.*"
  - ceg: x_private:total_tools
    use: display-only
    type: int
    example: 12
    renders: "the Total tile above the list (mobile.tools_total): the tools the AI assistant listed, after it merged tools of the same name"
    tag: stat_tools_total
  - ceg: x_private:provider_count
    use: display-only
    type: int
    example: 4
    renders: "the Providers tile above the list (mobile.tools_providers). It counts a provider whose tools could not be listed (routes/system/tools.py:76-84)"
    tag: stat_tools_providers
  - ceg: prohibited:{category}
    bind: {category: unconfirmed}
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "WHAT IT WILL NEVER DO — not on this screen. CC 3.1.5.4's categories have no route and no card anywhere in the client."
    tag: "proposed:tools_prohibited"
    blocked_by: CIRISAgent#1208
```

**A cost of 0 is not drawn, because the wire cannot say "free".**
`ToolInfo.cost` defaults to 0.0 (CIRISAgent v3.0.13
`ciris_engine/schemas/adapters/tools.py:190`), and so does the route's own
response model (`routes/system/schemas.py:506`) and the handler's copy
(`routes/system/tools.py:36`), so a tool that costs nothing and a tool that
stated no cost arrive as the same 0.0. The Kotlin draws the cost row only above
0 (`ToolCard`, `ToolsScreen.kt:470`), which is the honest reading of that wire; the card
keeps it. What is still invented on the client is the unit: the number is drawn
as `"${tool.cost} credits"`, an English word the wire does not send (§6,
question 1).

```yaml csd:states
populated: {tag: state_tools_list, renders: "under the Total and Providers tiles, the search box, the two filters and the count, then one card per tool the filters leave. The block's own tag says it by its value, `populated`; tools_list is the scroll list of the whole page, drawn in every state"}
empty:     {tag: tools_empty, renders: "No tools available (mobile.tools_no_tools), drawn only after an answer that listed no tool, whatever the filters say. The Kotlin draws No tools match your filters in it while a search or a filter is set (gap no-match-drawn-as-empty), and draws it beside the spinner while an empty list is read again (gap empty-beside-the-spinner)"}
loading:   {tag: tools_loading, renders: "a spinner in place of the list. The Kotlin draws it at the top of the page and leaves the last answer under it (gap stale-answer-kept)"}
error:     {tag: tools_error, renders: "Couldn't read this and its second line (mobile.state_read_failed, mobile.state_read_failed_body): no answer, or a status with no reason id. The Kotlin draws the view model's English sentence with the exception's text, such as Failed to load tools: API error: HTTP 503 Service Unavailable (gap failure-drawn-raw)"}
not_on_this_node: {tag: "proposed:state_tools_list__not_on_this_node", renders: "This isn't available here. It belongs to an AI assistant, and this device runs without one. (mobile.state_not_on_this_node): a 404 from a host with no such route. Drawn today as the error card (gap not-here-drawn-as-failure)"}
refused:   {tag: "proposed:state_tools_list__refused", renders: "the AI assistant declined with an id: the owner's stop (a 423 whose detail.kind says so), drawn with notice.stop.text, or too many requests (a 429 whose error is rate_limit_exceeded), for which the bundle has no string yet. Drawn today as the error card (gaps owners-stop-drawn-as-failure, throttle-drawn-as-failure)"}
```

`empty` and `error` are exclusive in the Kotlin too: the empty card is guarded
on `state.error == null` (`ToolsScreen.kt:278`), so a failed read never presents
as an empty list. What is still drawn as something else is in §2.2.

### 2.1 The screen as a function of its inputs (CSD/5)

The three blocks below describe the page: its one read, the block that says the
read's state, the two tiles, the search and the two filters, the count, the
list with each tool's card, and what the person can do there.
`packaging/check_csd5.py` walks every state they allow and checks the registry's
laws in each (`FSD/CSD5.md`). A fourth fence after them holds the screen's own
back arrow, which the app never draws.

Everything here is read from source: this repo's Kotlin, CIRISAgent v3.0.13
(`v3.0.13-stable`, `bd6021b`), CIRISServer v0.7.5 (`d8beb4f`) and
CIRISConstitution at the pin (`6fb9dae`). Nothing in this section was observed
on a node. CIRISAgent paths are under `ciris_engine/logic/adapters/api/` unless
they begin `ciris_engine/` or `ciris_adapters/`.

**How an answer is classified.** The client sends the read to the node
(`NodeRoutes.baseFor`, `platform/NodeRoutes.kt:64`). CIRISServer does not serve `/v1/system/tools` itself: a
node folded with an AI assistant passes every request it does not serve to it
(`src/compose.rs:1612-1627`), and a node with none answers with the framework's
bare 404. So each answer is the AI assistant's, unless no AI assistant is there.

| the answer | in the model | the block draws |
|---|---|---|
| 200 `{data: [tool], metadata: {providers, provider_count, total_tools, …}}` (`routes/system/tools.py:104-116`); with no service registry, the same shape with no tool (`:131-133`) | `listed` | `populated`, or `empty` for a list with no tool |
| 423 `{detail: {kind, message, since}}`: the owner's stop stands, and every `/v1` route off the allowlist answers a signed-in caller this way (`middleware/held_allowlist.py:52-81`); `kind` is the id | `refused` | `refused` |
| 429 `{detail, error: "rate_limit_exceeded", retry_after, message}`: the route is rate limited, sixty a minute by default (`middleware/rate_limiter.py:300-322`, `config.py:63-64`); `error` is the id | `throttled` | `refused` |
| 404 from a host with no such route: the node's own when no AI assistant is folded in, or its loop guard's (`src/proxy.rs:127-129`) | `not_here` | `not_on_this_node` |
| a status with a sentence and no id (the AI assistant's 500 `detail=str(e)`, `routes/system/tools.py:143-145`; its 503 `Identity verification unavailable`, `dependencies/auth.py:365`; the node's 502 when it cannot reach the AI assistant, `src/proxy.rs:281-284`), no answer at all, or a 200 that cannot be read | the read is `failed` | `error` |
| 401 | not in the model: the session layer answers it (`SessionRetry`, the shell's sign-in) | the shell's sign-in |

No 403 is possible: the route asks for OBSERVER, the lowest role
(`routes/system/tools.py:20`, `dependencies/auth.py:819`).

```yaml csd:inputs
local:
  # The search text (ToolsScreenState.searchQuery). Held by the app's view model, so it outlives a visit.
  query:    {type: text}
  # The category filter: every category, or one of the listed tools' categories (ToolsScreenState.selectedCategory).
  category: {type: enum, values: [all, one]}
  # The provider filter: every provider, or one the answer named (ToolsScreenState.selectedProvider).
  provider: {type: enum, values: [all, one]}
  # A tool's card is open (ToolsScreen's expandedToolId, one card at a time; kept across a re-read).
  expanded: {type: bool}
reads:
  # GET /v1/system/tools (CIRISAgent v3.0.13, routes/system/tools.py:119; OBSERVER, the lowest role).
  #   listed: 200 {data: [ToolInfoResponse], metadata: {providers, provider_count, total_tools}} (tools.py:104-116),
  #     metadata on every 200, the no-registry answer included (tools.py:131-133).
  #   refused: 423 {detail: {kind, message, since}}, the owner's stop (middleware/held_allowlist.py:52-81); `kind` is the id.
  #   throttled: 429 {error: rate_limit_exceeded, retry_after} (middleware/rate_limiter.py:300-322); `error` is the id.
  #   not_here: a bare 404. This host has no such route: no AI assistant is folded in (CIRISServer v0.7.5, src/compose.rs:1612-1627).
  # A status with a sentence and no id (500, 503, the node's 502) is `failed`. A 401 is the session layer's.
  tools:
    via: {verb: GET, path: /v1/system/tools}
    of: []
    carries:
      answer: {type: enum, values: [listed, refused, throttled, not_here], keyed_on: kind, served_by: agent}
      # At least one tool is listed.
      rows: {type: bool, facet: data}
      # A listed tool's cost is above 0. The agent sends 0.0 where a tool states none (ciris_engine/schemas/adapters/tools.py:190).
      priced: {type: bool, facet: data}
      # A listed tool has when_to_use (optional, ciris_engine/schemas/adapters/tools.py:191).
      guided: {type: bool, facet: data}
      # A listed tool's parameters name at least one property (ToolParameterSchema, ciris_engine/schemas/adapters/tools.py:28-35).
      parameterised: {type: bool, facet: data}
    where:
      # tools, and what they carry, come with a 200 only (tools.py:119-145).
      - "tools.answer = listed or not tools.rows"
      - "tools.rows or not tools.priced"
      - "tools.rows or not tools.guided"
      - "tools.rows or not tools.parameterised"
defs:
  listed:    "tools = ok and tools.answer = listed"
  has_rows:  "tools = ok and tools.answer = listed and tools.rows"
  open_card: "tools = ok and tools.answer = listed and tools.rows and expanded"
  filtering: "query != blank or category != all or provider != all"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ToolsScreen.kt
instances:
  # The page itself: the scroll list that holds everything below (ToolsScreen.kt:112-118).
  - {id: page, primitive: CardShell, was: tools_list}
  # The two tiles: what the AI assistant counted (metadata.total_tools, metadata.provider_count).
  - {id: total, primitive: Metric, of: tools, present: listed, shown: listed}
  - {id: providers, primitive: Metric, of: tools, present: listed, shown: listed}
  - id: list
    primitive: StateBlock
    of: tools
    states:
      idle:             "tools = idle"
      loading:          "tools = pending"
      error:            "tools = failed"
      refused:          "tools = ok and tools.answer in [refused, throttled]"
      not_on_this_node: "tools = ok and tools.answer = not_here"
      empty:            "tools = ok and tools.answer = listed and not tools.rows"
      populated:        has_rows
    was:
      loading: tools_loading
      error: tools_error
      empty: tools_empty
  # Search and the two filters, over the tools listed. The filters' choices are the listed tools' categories and the
  # providers the answer named (ToolsViewModel.getCategories, getProviders).
  - {id: query, primitive: Field, var: query, present: has_rows}
  - {id: category, primitive: Choice, var: category, of: tools, present: has_rows, was: [opt_tools_category, "opt_tools_category.$category"]}
  - {id: provider, primitive: Choice, var: provider, of: tools, present: has_rows, was: [opt_tools_provider, "opt_tools_provider.$provider"]}
  # How many listed tools the search and filters leave: this device's count of the rows it draws.
  - {id: count, primitive: Metric, of: tools, present: has_rows, shown: has_rows}
  # One card per tool. The whole card is the press that opens it (`expand`).
  - {id: tool, primitive: ItemRow, of: tools, per: tool, present: has_rows, was: "tool_${tool.name}"}
  - {id: tool_provider, primitive: FieldRow, of: tools, per: tool, present: has_rows, was: "txt_tools_tool_provider.${tool.name}"}
  - {id: tool_category, primitive: Chip, of: tools, per: tool, present: has_rows, was: "chip_tools_tool_category.${tool.name}"}
  - {id: tool_description, primitive: FieldRow, of: tools, per: tool, present: has_rows, was: "txt_tools_tool_description.${tool.name}"}
  # Inside the open card: the cost, drawn only above 0; the guidance; the parameters.
  - {id: tool_cost, primitive: Metric, of: tools, per: tool, present: "open_card and tools.priced", shown: "open_card and tools.priced", sent: tools.priced, was: "stat_tools_tool_cost.${tool.name}"}
  - {id: tool_when_to_use, primitive: FieldRow, of: tools, per: tool, present: "open_card and tools.guided", was: "txt_tools_tool_when_to_use.${tool.name}"}
  - {id: tool_parameters, primitive: FieldRow, of: tools, per: tool, present: "open_card and tools.parameterised", was: "txt_tools_tool_parameters.${tool.name}"}
  # The AI assistant listed tools and the search and filters leave none of them (mobile.tools_no_match).
  - {id: no_match, primitive: FieldRow, of: tools, present: "has_rows and filtering"}
```

```yaml csd:acts
acts:
  # Not a press: the screen asks its read when it opens (CIRISApp.kt, Screen.Tools -> startPolling -> refresh).
  - {id: entry, present: "tools = idle", effect: [{ask: tools}]}
  - {id: refresh, enabled: "tools != pending", reason: mobile.common_loading, effect: [{ask: tools}]}
  - {id: expand, per: tool, present: has_rows, effect: [{toggle: expanded}], was: "btn_tools_expand.${tool.name}"}
```

**Reading the blocks.** Refresh is always drawn and is off while the read is
out, as the Kotlin has it (`enabled = !state.isLoading && !state.isRefreshing`,
`ToolsScreen.kt:94`); the card names the reason it shows then, "Loading..."
(`mobile.common_loading`), which the Kotlin does not draw (gap
`refresh-off-without-reason`). A read that is asked again lets go of the last
answer first, so while it is out the page holds the spinner and nothing drawn
from the old answer: no tiles, no rows, no search and no filters (the Kotlin
keeps them all, gap `stale-answer-kept`). The tiles are drawn once the list is
answered, and the search, the filters and the count once it lists a tool. The
cost is drawn only above 0, and only inside the open card; the guidance and the
parameters only where the tool sent them. The no-match line is drawn over a
listed list while a search or a filter is set; on the screen it is drawn only
when they leave no row, which the model cannot see (below).

**Where the laws this card leans on come from** (`CSD5_GUIDE.md`, "The laws, by
where each comes from"). The list's state follows its read and nothing else
(L3): `error` only for a read that failed, `loading` only while one is out,
`empty` only for an answer, and nothing from an old answer while a new read is
out. That half of L3 has no CIRISConstitution source: a read's transport outcome
is the client's. The two tiles and a tool's cost draw a number only where the AI
assistant sent one (L4), carried in part from CIRISConstitution
`manifests/choice_item.cddl` (`fact.provenance`) and `manifests/view.cddl`
(`atom.provenance.kind`), where a `not_sent` fact is not a value. Refresh, while
it is off, says why (L5), carried in part from `option.available` and
`option.unavailable` in `manifests/choice_item.cddl`; that it is drawn off with
its reason rather than taken away is the card's choice, data and not a theorem.

**What the model leaves out** (`CSD5.md` §6, and these):

* *Order and time.* The screen reads once when it opens (`startPolling`, guarded
  by `dataLoadStarted` and reset by `stopPolling` on leaving), and again on
  Refresh. Nothing polls.
* *More than one tool.* Per-tool instances are checked for one tool, and
  `priced`, `guided` and `parameterised` each say "a listed tool has it".
  Whether the search and filters leave any row is not modelled: `no_match` is
  present in the model whenever one is set over a listed list.
* *The filters across visits.* The search text and the two filters are held by
  the app's view model (`val toolsViewModel`, `CIRISApp.kt:1781`), so a later visit
  opens with the last ones set. The model starts each visit with none.
* *One open card.* `expanded` is one bool. The Kotlin keeps the open card's name
  in a `remember`, so the same card is open again after a re-read.
* *What a row says.* A description, the guidance and the parameters are text;
  the model has that they are drawn, not what they say. A blank description
  draws nothing.
* *The filters' choices.* `one` stands for whichever category or provider was
  picked. The categories come from the listed tools and the providers from
  `metadata.providers`, an unordered set on the wire (`routes/system/tools.py:112`).
* *`entry`.* It is the screen asking when it opens, not a press. The tag derived
  for it, `btn_tools_entry`, exists in no Kotlin and is never drawn.
* *The back arrow.* The screen has none of its own: the shell's back (CSD-149)
  leaves it. The Kotlin's arrow is in the fence below.

The old tags, and what CSD/5 derives for them (`check_csd5.py --tags CSD-014`
prints the same):

| derived (this model) | the Kotlin today |
|---|---|
| `card_tools_page` | `tools_list`: the page's scroll list, drawn in every state, holding the spinner, the error card, the tiles, the search and filters, the count, the list and the empty card (`ToolsScreen.kt:112-118`); `/scroll` reaches the page through it |
| `state_tools_list` (value: the state) | the same name, on the page's scroll list; it says `error` for a refusal and for a host with no such route too (gaps `owners-stop-drawn-as-failure`, `throttle-drawn-as-failure`, `not-here-drawn-as-failure`) |
| `state_tools_list__loading` | `tools_loading`: a spinner at the top of the page, above whatever was drawn before (`:123-134`) |
| `state_tools_list__error` | `tools_error`, the error card, its text the view model's sentence (`:138-153`) |
| `state_tools_list__empty` | `tools_empty` (`:303-331`), with the no-match words while a search or a filter is set (`:305`) |
| `state_tools_list__idle`, `state_tools_list__populated`, `state_tools_list__refused`, `state_tools_list__not_on_this_node` | none |
| `stat_tools_total`, `stat_tools_providers` | the same names, on the two columns of `ToolsStatsCard` (`:346-376`) |
| `input_tools_query`, `opt_tools_category.all`, `opt_tools_category.one`, `opt_tools_provider.all`, `opt_tools_provider.one`, `stat_tools_count` | the same names, on the search box, the two filter chips' menus (`:165-279`) and the count (`:281-289`); a menu's other rows are `opt_tools_category.<category>` and `opt_tools_provider.<provider>`, and the chip that opens it is `opt_tools_category` or `opt_tools_provider` |
| `row_tools_tool.<tool>` | `tool_${tool.name}`: the whole card, which is also the press that opens it (`:384`) |
| `txt_tools_tool_provider.<tool>`, `chip_tools_tool_category.<tool>`, `txt_tools_tool_description.<tool>`, `stat_tools_tool_cost.<tool>`, `txt_tools_tool_when_to_use.<tool>`, `txt_tools_tool_parameters.<tool>`, `btn_tools_expand.<tool>` | the same names; `btn_tools_expand.<tool>` is on the whole card |
| `txt_tools_no_match` | the same name, on the card that is `tools_empty` when no tool is listed |
| `btn_tools_entry` | none (not a press) |
| `btn_tools_refresh` | the same name (`:95`) |
| `btn_tools_back` (the fence below) | the same name, never drawn (`:78`) |

**The back arrow is a draft.** The fence below is not checked by the gate, which
reads only the `id:` it names.

*Why it is a draft.* The screen passes its arrow to `ScreenTopBar` as
`navigationIcon` (`ToolsScreen.kt:70-90`). Inside the shell, and the Tools
screen is drawn nowhere else (`val showSidebar`, `CIRISApp.kt:2590-2594`, and
`LocalInsideShell provides true` in both shells, `:6504`, `:6557`),
`ScreenTopBar` drops `navigationIcon`, the top-level back the shell owns, and
draws only a step back inside the screen (`flowNavigationIcon`, which Tools does
not pass) and the actions (`ui/shell/ScreenTopBar.kt:67-69`, `:84-106`). So
`btn_tools_back` is never drawn, and an
Action that is never present fails L9 in the gated blocks.

*Whose the mismatch is.* The client's: the arrow is dead code. The shell's own
back leaves the screen (CSD-149).

*What moves it.* Nothing moves it into the gated blocks. Deleting the arrow
closes gap `back-never-drawn`, and the fence goes in the same commit.

```yaml csd5-draft
acts:
  # Never drawn: ScreenTopBar drops navigationIcon inside the shell (ui/shell/ScreenTopBar.kt:84-106).
  - {id: back, effect: [{leave: true}]}
```

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than what §2 and
§2.1 say, with a pattern that holds while it is so. `check_csd_code_gaps.py`
fails when an entry's pattern stops holding, so closing a gap means deleting its
entry in the same commit.

```yaml csd:code_gaps
- id: list-state-not-said
  card: 'the list says its state on one tag (state_tools_list, its value the state: idle, loading, error, refused, not_on_this_node, empty or populated), and the search box, the two filters, the count and the rows are the populated body'
  code: 'the search box, the two filters and the count are drawn in every state, the count as "0 tools" before any answer, while the first read is out and after it failed'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ToolsScreen.kt
  open_while: '(?m)^ {12}item \{\n {16}Text\(\n\s+text = localizedString\("mobile\.tools_count"'
- id: stale-answer-kept
  card: 'a read that is asked again lets go of the last answer first: while it is out the page holds the spinner and nothing drawn from the old answer, and after it failed the failure is drawn alone (L3)'
  code: 'refresh() sets isRefreshing and clears error, and keeps tools and metadata: the old rows, the two tiles and the filters stay drawn under the spinner, and under the error card after a failed re-read; the view model is the app''s, so a later visit opens on the last visit''s rows while its first read is out'
  issue: 'CIRISClient#705'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ToolsViewModel.kt
  open_while: 'copy\(isRefreshing = true, error = null\)'
- id: failure-drawn-raw
  card: 'a failed read draws Couldn''t read this and its second line (mobile.state_read_failed, mobile.state_read_failed_body), in the person''s language'
  code: 'the error card draws the sentence the view model builds in English around the exception''s message, such as Failed to load tools: API error: HTTP 503 Service Unavailable'
  issue: 'CIRISClient#705'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ToolsViewModel.kt
  open_while: 'error = "Failed to load tools: '
- id: not-here-drawn-as-failure
  card: 'a bare 404, a host with no such route, draws not_on_this_node (mobile.state_not_on_this_node)'
  code: 'getTools throws on every status but 200 and the view model draws every throw as the error card, so a node with no AI assistant folded in reads as a failed read'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/**/Tools*.kt
  open_until: 'ReadFailure|not_on_this_node'
- id: owners-stop-drawn-as-failure
  card: 'a 423 whose detail.kind is stopped_by_owner draws the list''s refused state with notice.stop.text'
  code: 'getTools throws RuntimeException("API error: HTTP 423 Locked") and the view model draws it as the error card: the owner''s stop reads as a failed read. The client''s AgentHeldException (api/RuntimeWire.kt), which carries detail.kind, is thrown by sendMessage alone'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/**/Tools*.kt
  open_until: 'AgentHeld|stopped_by_owner|notice\.stop'
- id: throttle-drawn-as-failure
  card: 'a 429 whose error is rate_limit_exceeded draws the list''s refused state: the AI assistant is answering too many requests just now, try again shortly'
  code: 'getTools throws RuntimeException on the 429 and the view model draws it as the error card. The client''s AgentRateLimitedException (api/AgentShed.kt) is thrown by sendMessage alone, and the bundle has no string for a read that is throttled (mobile.interact_shed_retrying is chat''s, and promises a resend this screen does not make)'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/**/Tools*.kt
  open_until: 'rate_limit_exceeded|TooManyRequests|AgentRateLimited'
- id: empty-beside-the-spinner
  card: 'the empty state is drawn only after an answer that listed no tool (L3)'
  code: 'the empty card is guarded on !isLoading and not on !isRefreshing, so while an empty list is read again it is drawn under the spinner; before the first read starts (the view model''s first state has isLoading false) it is drawn for a frame'
  issue: 'CIRISClient#705'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ToolsScreen.kt
  open_while: 'filteredTools\.isEmpty\(\) && !state\.isLoading && state\.error == null'
- id: no-match-drawn-as-empty
  card: 'when the AI assistant listed tools and the search and filters leave none, a line of its own says so (txt_tools_no_match, mobile.tools_no_match); the empty state says No tools available whatever the filters are'
  code: 'the empty card picks its words by whether a search or filter is set, and not by what was listed, so an answer that listed no tool reads No tools match your filters while a search or filter from an earlier visit is still set'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ToolsScreen.kt
  open_while: 'if \(state\.searchQuery\.isNotBlank\(\) \|\| state\.selectedCategory != null \|\| state\.selectedProvider != null\) \{'
- id: refresh-off-without-reason
  card: 'while the read is out Refresh is drawn off with the reason it shows, Loading... (mobile.common_loading, L5)'
  code: 'the refresh IconButton is disabled while isLoading or isRefreshing and draws no reason'
  issue: 'CIRISClient#700'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ToolsScreen.kt
  open_until: '(?s:btn_tools_refresh.{0,600}mobile\.common_loading)|btn_tools_refresh__reason'
- id: parameters-drawn-raw
  card: 'the open card lists the tool''s parameters by name, the required ones marked (ToolParameterSchema.properties and .required)'
  code: 'getTools keeps the schema''s top-level members with each value''s JSON text, so the card draws type: "object", properties: {...} and required: [...] as raw JSON, also for a tool that takes no parameters'
  issue: 'CIRISClient#705'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'params\.entries\.associate \{ \(k, v\) -> k to v\.toString\(\) \}'
- id: null-parameters-fail-the-list
  card: 'a tool whose parameters are null (ToolInfoResponse.parameters is optional; the agent''s legacy path sends null) is listed with no parameters'
  code: 'getTools reads parameters with .jsonObject, which throws on a JSON null, so one such tool fails the whole read and the page draws the error card'
  issue: 'CIRISClient#705'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'tool\["parameters"\]\?\.jsonObject\?\.let'
- id: missing-numbers-drawn-as-zero
  card: 'a number the AI assistant did not send is drawn as an em dash, never as zero (L4)'
  code: 'getTools turns a missing provider_count into 0, a missing total_tools into the count of parsed rows and a missing cost into 0.0; v3.0.13 sends all three on every 200, so this is reached only from an agent that does not'
  issue: 'CIRISClient#705'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'providerCount = it\["provider_count"\]\?\.jsonPrimitive\?\.int \?: 0'
- id: cost-unit-in-code
  card: 'the cost is drawn as the number the AI assistant sent; the wire names no unit (§6, question 1)'
  code: 'the open card draws the number followed by the English word credits, typed into the screen'
  issue: 'CIRISClient#705'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ToolsScreen.kt
  open_while: '"\$\{tool\.cost\} credits"'
- id: back-never-drawn
  card: 'the screen has no back arrow of its own; the shell''s back leaves it (CSD-149)'
  code: 'ToolsScreen passes an arrow tagged btn_tools_back to ScreenTopBar as navigationIcon, which ScreenTopBar never draws inside the shell: dead code, kept in a csd5-draft fence (§2.1)'
  issue: 'CIRISClient#734'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ToolsScreen.kt
  open_while: 'btn_tools_back'
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| the tool list | `GET /v1/system/tools` | CIRISAgent v3.0.13 (`routes/system/tools.py:119`, mounted by `routes/system/__init__.py:39`, `:72`); the node passes it to the AI assistant it is folded with (CIRISServer v0.7.5, `src/compose.rs:1612-1627`) | live: `getTools` (`CIRISApiClient.kt`, a direct `client.get`, parsed as raw JSON), called at `ToolsViewModel.kt:105`. **Field defect:** the AI assistant sends `parameters` as `{type, properties, required}` (`ciris_engine/schemas/adapters/tools.py:28-35`) and the client keeps the top-level members (gap `parameters-drawn-raw`), so the card shows `type: "object"` and a raw `properties` blob instead of parameter names; the §2 example `["path","encoding"]` is what it should show. **Masking the client cannot see:** no registry gives an empty 200 (`tools.py:131-133`); a provider that throws is logged and skipped while still counted in `provider_count` (`:76-84`); duplicate tool names merge their providers into one string and keep the first provider's description, parameters and cost (`:89-101`); `provider_count` is the number of provider class names, so two providers of one class count once (`:78-79`, `:113`); `cost` defaults to 0.0 on the agent (`routes/system/schemas.py:506`, `ciris_engine/schemas/adapters/tools.py:190`), so a client-only fix cannot tell free from unstated; the ask goes with CIRISAgent#1208, the agent's inventory reads (`docs/ROADMAP.md:187`) |
| the prohibited categories | **no route** — `prohibited:{category}`, CC 3.1.5.4 | CIRISAgent | **missing**; blocks `building` for `proposed:tools_prohibited` (CIRISAgent#1208) |
| tool credits | `GET /v1/api/tools/balance`, `POST /v1/api/tools/purchase`, and three more | CIRISAgent v3.0.13 (`routes/tools.py:43`, prefix `/api/tools` under `/v1`; they pass to the CIRIS billing backend) | **not called**: `client/generated-api/src/commonMain/kotlin/ai/ciris/api/apis/ToolsApi.kt` declares the five `/v1/api/tools/*` routes, and nothing under `client/shared` constructs a `ToolsApi`. Not this screen's reads; a tool's credit balance may be where the cost's unit is answered (§6, question 1) |

**Host check.** `/v1/system/tools` is the AI assistant's. CIRISServer v0.7.5
serves `/v1/system/health`, `/v1/system/data/*`, `/v1/system/local-shutdown`
and `/v1/system/verify-status` itself, passes every other route to the AI
assistant it is folded with, and answers a bare 404 where none is folded in. So
the surface being agent-only keeps a run-without-AI install off this screen, and
the 404 is the `not_on_this_node` state for a node whose AI assistant went away.

The old version of this row called the `/v1/api/tools/*` routes "wrong-host and
dead" and said no server carries the literal. That was wrong: CIRISAgent v3.0.13
mounts them (`routes/tools.py:43`, under the `/v1` prefix at `app.py:392`). They
are dead in the client only.

## 4. Flow (how)

More › This AI assistant › Tools (`destination_more`, `nav_more_agent`,
`nav_epistemic_tools`), on a node with an AI assistant that has at least one
tool provider.

```yaml
expect:
  visible: [btn_tools_refresh]
  count: {of: "tool_*", min: 1}
```

Type a string no tool matches into the search box.

```yaml
expect:
  visible: [txt_tools_no_match]
```

Open a tool's card: click its `tool_<name>` row.

```yaml
expect:
  visible: ["txt_tools_tool_parameters.*", "txt_tools_tool_when_to_use.*"]
```

## 5. QA plan

**Platforms.** All five. Search, two dropdown filters and an expandable card;
no platform branch.

**Observed and read.** Nothing on this card was observed on a node. Every claim
about an answer is read from source: CIRISAgent v3.0.13 (`v3.0.13-stable`,
`bd6021b`), CIRISServer v0.7.5 (`d8beb4f`), and this repo's Kotlin at the time
of writing. A `where:` clause stays read from source until a flow has seen it.

**Not tested here.** Whether a listed tool actually runs; this screen is an
inventory and never invokes one. What unit `cost` counts (§6, question 1).

**Upstream asks.**
CIRISAgent — carry `cost` as `null` where a tool states none, so the client can
tell "not stated" from free; name the provider by something a person can read
rather than its Python class name (`routes/system/tools.py:78`); say which
provider's tools could not be listed rather than counting it and skipping its
tools (`:76-84`); count providers, not their class names (`provider_count` is
the size of a set of class names, `:78-79`, `:113`, so two providers of one
class count once); keep a second provider's own description, parameters and
cost when two providers list one tool name, rather than only joining the
provider names (`:89-101`); send `metadata.providers` in a stated order
(`:112`); give the 401 a reason id; name the unit `cost` counts (§6, question
1); and expose the CC 3.1.5.4 prohibited categories on a read route so the
inventory can show both halves (CIRISAgent#1208).
CIRISConstitution, with CIRISAgent — settle the prohibited set: CC 3.1.5.4's
closed set at −1 or −0.5, or the agent's, which adds a category and a third
severity (§6, question 2).
CIRISClient — the gaps in §2.2, and delete the generated `ToolsApi.kt`'s five
`/v1/api/tools/*` routes or give them a screen; a generated client for routes
no screen calls is a second source for a question `/v1/system/tools` already
answers.

## 6. Open questions

1. **What unit is `cost` in?** `ToolInfo.cost` is "Cost to execute the tool"
   and the wire names no unit. The one provider that sets it in v3.0.13 sets
   1.0 with the comment "1 web_search credit per query"
   (`ciris_adapters/ciris_hosted_tools/services.py:98`): a tool's own credits,
   which the agent tracks apart from its LLM credits (`routes/tools.py:1-11`).
   Who decides: CIRISAgent, for what the number counts; then the client lead,
   for whether this screen names the unit (it could read it from the tool's
   credit balance). Until then the card draws the number with no unit.
2. **Where do the prohibited categories come from?** No route carries them
   (CIRISAgent#1208), and the card that is to draw them is reserved, not
   written (CSD-118, "Never allowed, and the operator's declaration",
   CIRISClient#179). Who decides: CIRISAgent, with CIRISConstitution for
   CC 3.1.5.4's reading.

   The pinned model and CIRISAgent v3.0.13 also disagree about the set
   itself, read from source on both sides. CC 3.1.5.4 closes it, each
   category scored exactly −1 or −0.5 and any other score refused at
   admission (R4) (`constitution/part_3_the_namespace.md:637` at the pin; the
   `prohibited:{category}` family of the vendored
   `client/ceg/namespace_registry.json`). The agent's
   `ciris_engine/logic/buses/prohibitions.py` holds every category CC lists
   and one more, `LETHAL_ACTION`, which CC 3.1.5.4 does not list (`:1005`,
   `:1125`; its guidance cites CC 7.4 `threshold-force`, `:1338`), and it
   puts the community categories (`COMMUNITY_CRISIS_ESCALATION`,
   `COMMUNITY_PATTERN_DETECTION`, `COMMUNITY_PROTECTIVE_ROUTING`) at a third
   severity, `TIER_RESTRICTED`, "only for Tier 4-5 agents with stewardship"
   (`:35`, `:1298-1299`). This card cites CC as pinned (§1). Who decides: the
   CIRISConstitution owner, with CIRISAgent; the card follows CC when it moves.
3. **Is a cost of 0 ever drawn as free?** Not while the wire sends 0.0 for a
   tool that states none. Who decides: the client lead, once CIRISAgent answers
   the `null` ask in §5.
