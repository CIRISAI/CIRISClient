# CSD-002 — Around you (where you are, what is around you now, and what is here)

**CSD**: CSD-002 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: CIRISClient#45, CIRISClient#757
**Flow**: `testing/flows/around_you.yaml`: the page on a device with no AI assistant (§4)
**Reads with**: CSD-083 §2.7 (first run asks the same question first), CSD-022 (Settings' row that opens this page), CSD-027 (Memory, the other door onto the same list), CSD-149 (More's first row is this page)

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can see and change where this device thinks they are, see what is
around them now, and keep a list of what the people here have, want and can
lend.** Serves **Respect for Autonomy**, because a place that was given can be
seen, changed and taken back in one spot, and **Beneficence**, because an open
call nobody can read is a need nobody meets.

The page answers three questions, in this order: **Where you are**, **Now** and
**Here**. It is the ONE place where the location is managed. First run asks for
it first (CSD-083 §2.7); Settings has one row that shows it and opens this page
(CSD-022). The owner's words (CIRISClient#757): "make it easier to find and
better named etc... since we will be adding maps overlays etc... to it, current
weather and such is always useful to be able to get to and it is one unified
place to manage your location settings, update them when you change locations".

*Here* is a shopping list: five categories (*Want · Need · Have · Can borrow ·
Can barter*), a chip per category with its count, and a card per item with its
condition and, when there is more than one, its quantity.

## 2. Surface (what)

```yaml csd:surface
surface: environment-graph
screen: EnvironmentInfo
```

**Where it is.** The first row of More, as an entry of its own
(`nav_more_around`, CSD-149 §2.7 and §2.11): it holds one card, so a press opens
this page. It is on every build. Without an AI assistant the page still has the
place and the list, and *Now* says what is missing. (Until CIRISClient#757 it was
"Environment Graph", the second row of More › Decisions.)

**What it is called.** "Around you" (`mobile.around_title`), in More, on the page
and on the Local community hub's card (CSD-050). Nothing a person reads here says
environment, graph, enrichment or source, and no number of sources is drawn. The
tags and the Kotlin names keep the old word: they are the system's.

**No map, and no position from the phone.** The place is the one the person
typed or picked. The app asks the operating system for no location permission. A
map would go between *Where you are* and *Now*; nothing is built for it.

**Local community in intent.** An open call is made to the people near enough to
answer it: not to Everyone, where a broadcast need is a different mechanism with
different consent, and not to Just me, where there is nobody to answer. Today the
screen reads one graph scope, `environment`, of one host, and nothing in what it
reads or writes names a circle. So the card's `context` holds no `circle`, and
the circle is a statement of what the list is for, not of where its rows are
placed.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:user_location
    use: read
    type: string
    example: "Lagos, Nigeria"
    renders: "Where you are: the place this device holds, in words, with Change. With an AI assistant a city is looked up and the assistant keeps it; without one the person's own words stay on this device"
    tag: "txt_environment_graph_place"
  - ceg: x_private:local_community_intent
    use: read
    type: "enum[unanswered,yes,no]"
    example: "no"
    renders: "Share your rough location with local communities? Yes or no, first run's question and its answer. Kept on this device; nothing is shared yet (CIRISServer#852)"
    tag: "opt_environment_graph_communities.*"
  - ceg: "need:{domain}:{kind}"
    bind: {domain: household, kind: ladder}
    use: emit
    type: string
    example: "need:household:ladder"
    renders: "Need — Ladder ×1. A broadcast claim that this entity has a stated need."
    tag: "row_environment_graph_item.*"
  - ceg: x_private:env_category
    use: emit
    type: "enum[want,need,have,can_borrow,can_barter]"
    example: "can_borrow"
    renders: "All and the five category chips, each category with its count — Can borrow (3)"
    tag: "opt_environment_graph_filter.*"
  - ceg: x_private:env_category_count
    use: display-only
    type: int
    example: 3
    renders: "the number in the chip, an em dash until the list is read"
    tag: "stat_environment_graph_count.*"
  - ceg: x_private:env_item_condition
    use: emit
    type: string
    example: "good"
    renders: "good condition"
    tag: "txt_environment_graph_item_condition.*"
  - ceg: x_private:context_enrichment
    use: display-only
    type: "list[string]"
    example: ["weather", "Home Assistant"]
    renders: "Now: one box for each thing the AI assistant has something to show of (the weather, the home's devices), opened and closed by its header"
    tag: "row_environment_graph_source.*"
```

**`need:{domain}:{kind}` is non-reserved** (`node`/CIRISNodeCore, CC 3.1.9.3,
`polarity: positive-only`) so `emit` loads — and positive-only is the right
polarity for an open call: you can state a need, and there is no negative need.
No route this screen calls signs a `need:*` row (both writes sign none, §2.1),
so `emit` says what a *Need* item stands for, and nothing on the wire does it
yet (§5). The family's canonical kinds are asks of consensus mechanics (a
witness, a mentor, a co-signer, evidence); `{kind}` is open vocabulary, so
`ladder` is admitted, and whether a household's need belongs here is part of
§6, question 5.

**`ownership:{relation}:{target_kind}:{version}` is not bound here.** It is
reserved (CC 3.1.1's row, owner-only under CC 3.4.5), and it is not what *Have*
says. The family is the owner-binding of a node or an agent key made
observable: its canonical leaf, `ownership:responsible_party:node:v1`, names the
one live owner of that key. A person's word that the circle has a drill is no
owner-binding, the AI assistant stores it as a graph node in the `environment`
scope (§3), and the screen reads no `ownership:*` row. Until 2026-12-21 this
card bound *Have* to `ownership:holds:tool:v1`, display-only, which claimed for
the family a meaning CC does not give it.

**`mesh_config:{key}` is not bound here.** It is a claim about a node's declared
configuration; this screen is about a community's things.

```yaml csd:states
populated: {tag: state_environment_graph_list, renders: "the chips with their counts, then one card per item. The block's own tag, on the page's scroll list, says it by its value, `populated`"}
empty:     {tag: state_environment_graph_list__empty, renders: "'This device lists no items.' (mobile.env_none_listed): words that name no control, because a bare node draws no +. Where the answer held as much as one can, 'This list may not be complete. This device may hold more items.' (mobile.env_cut) stands in their place"}
loading:   {tag: state_environment_graph_list__loading, renders: "a spinner in place of the rows, and every number an em dash"}
error:     {tag: environment_items_error, renders: "'Couldn't read this' and its second line (mobile.state_read_failed, mobile.state_read_failed_body), from ReadFailureBlock: no answer, a 5xx, or a reply that cannot be read, never the exception's text"}
refused:   {tag: state_environment_graph_list__refused, renders: "the owner's stop (a 423 whose detail.kind says so, notice.stop.text), or, from the node, a session that is not the owner's (a 403, auth.not_the_owner)"}
```

Error and empty are drawn differently: since the list's failure is kept, a read
that fails draws `environment_items_error` and never the empty card. With an AI assistant, *Now* and the
place each have a state block of their own (§2.1). Beside the
tags §2.1 derives, the screen has older ones: `btn_environment_refresh`, `btn_add_item`,
`btn_delete_item_<id>`, `environment_items_error`,
`environment_items_not_on_this_node`, `enrichment_<key>` and `group_<group>`,
each claimed in §2.1; `item_<id or name>` on a source's rows, which the gate
cannot read (§2.1, what the model leaves out); and four that are never drawn
(§5).

### 2.1 The screen as a function of its inputs (CSD/5)

```yaml csd:inputs
context: [mode]
local:
  # The person is changing a place that is held. With none held the search is drawn without it.
  changing:      {type: bool}
  # What is typed under "Where are you?". With an AI assistant it is a search and counts for nothing until a city is
  # picked; blank stands for fewer than two characters, which are never asked. Without one it is the place itself, kept
  # when Save is pressed.
  query:         {type: text}
  # The last pick of a place.
  #   moved: it was saved in this visit, so the weather in Now may be the last place's for some minutes (CIRISAgent#1525)
  #   not_saved: the AI assistant said it did not save it (a sentence, no id); unknown: no answer came.
  place_result:  {type: enum, values: [none, moved, not_saved, unknown]}
  # First run's question about local communities (LocalCommunityIntentStore), kept on this device only and sent nowhere.
  communities:   {type: enum, values: [unanswered, "yes", "no"]}
  # The add form is open, over the page (EnvironmentInfoScreenState.showAddDialog).
  adding:        {type: bool}
  # What the person typed and picked in it. The dialog keeps them only while it is open (AddItemDialog, `remember`).
  # Nothing is picked or filled in at first: the category is a claim about the item (a need is not a have), and it is
  # the person's to make, as the condition is, which is sent only when they give one.
  name:          {type: text, lives_while: adding}
  category:      {type: enum, values: [none, want, need, have, can_borrow, can_barter], lives_while: adding}
  condition:     {type: enum, values: [none, new, good, fair, poor, broken], lives_while: adding}
  # The last add's outcome, drawn in the form until the next Add or until the form closes.
  #   declined: the AI assistant answered no, with a sentence and no id (403 "Insufficient permissions. Requires ADMIN
  #     role or higher."), with the framework's list of field errors (422), with the owner's stop (423, `detail.kind`),
  #     or with the status word `denied` inside a 200 (memory_service.py, memorize): nothing was stored. So does a node
  #     whose AI assistant has gone since the page asked (501 memory.write_not_on_node).
  #   unknown: no answer, any other 5xx, or a reply that cannot be read. It is not known whether the item was stored.
  add_result:    {type: enum, values: [none, declined, unknown], lives_while: adding}
  # The category the chips show (EnvironmentInfoScreenState.selectedCategory; null is All). A view over one answer: it
  # asks nothing and sends nothing.
  filter:        {type: enum, values: [all, want, need, have, can_borrow, can_barter]}
  # One box of Now is open (SmartEnrichmentCard, `expanded`, open at first). It goes with the rows.
  source_open:   {type: bool, init: true, lives_while: enriched}
  # The last remove's outcome, drawn until the next refresh or the next remove.
  #   declined: the AI assistant answered no. Its refusals carry a sentence and no id (403 "Insufficient permissions.
  #     Requires ADMIN role or higher."), or the status word `denied` inside a 200 (memory_service.py, forget); the
  #     owner's stop (423) carries `detail.kind`. A node that has lost its AI assistant since says 501
  #     memory.write_not_on_node: nothing was removed.
  #   unknown: no answer, any other 5xx, or a reply that cannot be read. It is not known whether the item was removed.
  remove_result: {type: enum, values: [none, declined, unknown]}
reads:
  # GET /v1/setup/location on the AI assistant (CIRISAgent origin/main f8699a227, routes/setup/location.py,
  # get_current_location; ADMIN once set up). `configured`: it holds a place. A refusal is a sentence with no id: failed.
  place:
    via: {verb: GET, path: /v1/setup/location}
    of: []
    carries:
      configured: {type: bool, facet: data}
  # The place of a device with no AI assistant: the person's own words (PlaceHereStore). `named`: it is not blank.
  place_kept:
    via: local
    of: []
    carries:
      named: {type: bool, facet: data}
  # GET /v1/setup/location-search?q=&limit=10 on the AI assistant (search_locations), asked over what is typed after a
  # pause of 300 ms (PlaceFinder). `any`: it found a city.
  places:
    via: {verb: GET, path: /v1/setup/location-search}
    of: [query]
    carries:
      any: {type: bool, facet: data}
  # GET /v1/system/adapters on the AI assistant (routes/system/adapters.py, list_adapters; any signed-in session):
  # which of its tools are loaded. `weather`: the weather is, and it runs. The answer for Now names only what has
  # something to show, so this is what tells a weather that is off from one with nothing to say.
  tools:
    via: {verb: GET, path: /v1/system/adapters}
    of: []
    carries:
      weather: {type: bool, facet: data}
      # The directions are loaded, and run (`adapter_type: navigation`).
      directions: {type: bool, facet: data}
  # POST /v1/memory/query {scope: environment, limit: 500} (CIRISApiClient.queryEnvironmentItems), sent to the node
  # (NodeRoutes). With no AI assistant folded the node answers it itself (CIRISServer v0.7.5, src/memory_api.rs,
  # write_without_brain -> query_memory) behind its operator gate (src/auth/operator_gate.rs, require_operator: the
  # node's own host passes, any other caller needs the owner's session). With one folded, the node forwards it
  # (src/proxy.rs, reverse_proxy_writes) and the AI assistant answers (CIRISAgent v3.0.13, routes/memory.py:369, any
  # signed-in session; an OBSERVER is shown only the nodes it created or took part in).
  #   listed: 200 {data: [node]}. A node of the scope is an item when its attributes carry one of the five categories
  #     (section 2.2); the AI assistant's own identity mappings (`user_identity:*`, type identity) are not items.
  #   refused: 423 {detail: {kind: stopped_by_owner, message, since}}, the owner's stop (CIRISAgent
  #     middleware/held_allowlist.py); `kind` is the id.
  #   declined: 403 {error: "federation peer sideband writes require the owner (SYSTEM_ADMIN) role"} from the node's
  #     gate (src/federation_peers.rs, require_owner_session): signed in, not as the owner. A sentence and no id
  #     (section 3 asks CIRISServer for one). Only the node answers so: the AI assistant serves this route to any
  #     session.
  # A 401 is the session layer's (SessionRetry), not this read's. A 5xx (501 memory.no_graph_backend, 503
  # memory.graph_unreadable, the gate's 503, the AI assistant's 500, the node's 502 when the AI assistant does not
  # answer) or a reply that cannot be read is `failed`. So is a 400 (memory.query_malformed, memory.unknown_scope):
  # it answers a body this screen never sends, and nothing the person does changes it.
  items:
    via: {verb: POST, path: /v1/memory/query}
    of: []
    carries:
      answer: {type: enum, values: [listed, refused, declined], keyed_on: kind}
      # At least one item is listed.
      rows: {type: bool, facet: data}
      # The answer holds 500 nodes, the most the node sends (src/memory_api.rs, query_memory: `clamp(1, 500)`; the AI
      # assistant allows 1,000). Neither host says that an answer was cut, so there may be items that did not fit, and
      # with 500 other nodes of the scope before them it can be all of them.
      cut: {type: bool, facet: data}
      # This item has notes.
      noted: {type: bool, facet: data}
      # There is more than one of this item.
      several: {type: bool, facet: data}
      # This item is marked as made by the AI assistant (CC 3.4.14 R1, R2). No member of either host's answer
      # carries it today: a node stored through the route and one the AI assistant's own MEMORIZE wrote both say
      # `updated_by: system` (CIRISAgent persistence/models/graph.py:330; section 3 asks).
      generated: {type: bool, facet: data}
    where:
      # Only a 200 lists nodes (src/memory_api.rs, query_memory; routes/memory.py:369-438).
      - "items.answer = listed or not items.rows"
      - "items.answer = listed or not items.cut"
      # Notes, a number and a marking are an item's: with no item, none.
      - "items.rows or (not items.noted and not items.several and not items.generated)"
  # GET /v1/system/adapters/context-enrichment (CIRISApiClient.getContextEnrichment), asked only with an AI assistant
  # attached (EnvironmentInfoViewModel.readEnrichment): the route is the AI assistant's (CIRISAgent origin/main f8699a227,
  # routes/system/adapters.py, get_context_enrichment_cache; ADMIN), and the node forwards it. Opening the page asks
  # without `refresh`: the AI assistant answers from what it holds (each entry 5 minutes, for these tools) and asks no
  # outside service. The person's Refresh sends `refresh=true`, which runs the tools whose entry has expired.
  #   listed: 200 {data: {entries: {<source>: <what it reported>}, stats: {...}}}. The stats are the cache's own counts
  #     and are not drawn. An entry carries no time, so none is drawn (CIRISAgent#1525).
  #   refused: 423, the owner's stop, as for `items`.
  # A 500 (`detail: str(e)`) or a reply that cannot be read is `failed`.
  enrichment:
    via: {verb: GET, path: /v1/system/adapters/context-enrichment}
    of: []
    carries:
      answer: {type: enum, values: [listed, refused], keyed_on: kind}
      # At least one of them has something to show: not a tool's own description, and not the place itself, which stands
      # above (sourcesToShow).
      entries: {type: bool, facet: data}
    where:
      # Only a 200 carries entries.
      - "enrichment.answer = listed or not enrichment.entries"
writes:
  # POST /v1/setup/location (update_user_location; ADMIN once set up): the city that was picked, into the AI assistant's
  # settings. Signs no row and another pick undoes it, so one step. A 200 with `success: false` and a 422 are its no.
  set_place:
    via: {verb: POST, path: /v1/setup/location}
    sends: []
    row: null
    confirm: false
    observed_by: place
  # POST /v1/memory/store {node: {id, type: concept, scope: environment, attributes: {name, category, and the quantity,
  # the condition and the notes the person gave}}} (CIRISApiClient.createEnvironmentItem): the AI assistant's
  # (CIRISAgent v3.0.13, routes/memory.py:328, ADMIN), forwarded by the node. Signs no row, and a remove takes the node
  # away again (it does not recall what was done with it meanwhile), so one step.
  add:
    via: {verb: POST, path: /v1/memory/store}
    sends: [name, category, condition]
    row: null
    confirm: false
    observed_by: items
  # DELETE /v1/memory/{node_id}?scope=environment (CIRISApiClient.deleteEnvironmentItem): the AI assistant's
  # (CIRISAgent v3.0.13, routes/memory.py:441, ADMIN), forwarded by the node; with no AI assistant the node refuses it
  # 501 memory.write_not_on_node (src/memory_api.rs, write_without_brain), and the screen does not offer it. Signs no
  # row. The AI assistant deletes the node and every edge on it (services/graph/memory_service.py, forget:
  # delete_graph_node, hard); no route restores it, so it is confirmed (L6).
  remove:
    via: {verb: DELETE, path: "/v1/memory/{node_id}"}
    sends: []
    row: null
    way_back: none
    confirm: true
    observed_by: items
defs:
  listed:     "items = ok and items.answer = listed"
  has_rows:   "items = ok and items.answer = listed and items.rows"
  can_remove: "mode = agent and items = ok and items.answer = listed and items.rows"
  place_held: "(mode = agent and place = ok and place.configured) or (mode = node and place_kept = ok and place_kept.named)"
  place_none: "(mode = agent and place = ok and not place.configured) or (mode = node and place_kept = ok and not place_kept.named)"
  asking:     "(mode = agent and place = ok and (changing or not place.configured)) or (mode = node and place_kept = ok and (changing or not place_kept.named))"
  directions_on: "mode = agent and tools = ok and tools.directions"
  weather_off: "mode = agent and tools = ok and not tools.weather"
  enriched:   "enrichment = ok and enrichment.answer = listed and enrichment.entries"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/EnvironmentInfoScreen.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AroundYouPage.kt
instances:
  # The page: the scroll list that holds everything below (the LazyColumn `environment_info_list`, a scroll name and
  # not a tag).
  - {id: page, primitive: CardShell}
  # ── Where you are ──
  - {id: where, primitive: CardShell}
  # With an AI assistant: how the read of the place stands.
  - id: place_state
    primitive: StateBlock
    of: place
    present: "mode = agent"
    states:
      idle:      "place = idle"
      loading:   "place = pending"
      error:     "place = failed"
      empty:     "place = ok and not place.configured"
      populated: "place = ok and place.configured"
  # Without one: this device could not read its own store, which is not "no place".
  - {id: place_here_unread, primitive: FieldRow, present: "mode = node and place_kept = failed"}
  # The place, in words.
  - {id: place, primitive: FieldRow, present: place_held}
  # The question first run asks, in the same component (WhereAreYou): with an AI assistant a search over its own list of
  # cities; without one, the person's own words.
  - {id: search, primitive: Field, var: query, present: asking, on_change: [{drop: [places]}]}
  - id: places_state
    primitive: StateBlock
    of: places
    present: "mode = agent and asking and query != blank and places in [pending, failed, ok]"
    states:
      loading:   "places = pending"
      error:     "places = failed"
      empty:     "places = ok and not places.any"
      populated: "places = ok and places.any"
  - {id: place_moved, primitive: FieldRow, present: "mode = agent and place_result = moved"}
  - {id: place_not_saved, primitive: FieldRow, present: "mode = agent and place_result = not_saved"}
  - {id: place_unknown, primitive: FieldRow, present: "mode = agent and place_result = unknown"}
  # Kept on this device; with an AI assistant, what its tools send of it.
  - {id: place_note, primitive: FieldRow}
  - {id: communities, primitive: Choice, var: communities, was: opt_environment_graph_communities}
  # ── Now ──
  - {id: now, primitive: CardShell}
  # Without an AI assistant nothing on this device looks up the present (CIRISServer#1162).
  - {id: now_needs_assistant, primitive: FieldRow, present: "mode = node"}
  # The weather is off: one line, and the way to turn it on.
  - {id: weather_off, primitive: FieldRow, of: tools, present: weather_off}
  # Directions are on: their name, over the two links the volunteers who run their services ask for (section 2).
  - {id: directions, primitive: FieldRow, of: tools, present: directions_on}
  # Which of the AI assistant's tools are on could not be read, so a weather that is missing has no reason to give.
  - {id: tools_unread, primitive: FieldRow, present: "mode = agent and tools = failed"}
  # ── Here ──
  - {id: here, primitive: CardShell}
  # All and the five categories, one chip each (CategoryFilterChips). All is picked at first; it hides nothing, so
  # starting there costs the person nothing.
  - {id: filter, primitive: Choice, var: filter, present: "not adding", was: [opt_environment_graph_filter, "opt_environment_graph_filter.$category"]}
  # The number in each category's chip, counted on this device over the items listed: an em dash until the list is
  # read (L4).
  - {id: count, primitive: Metric, of: items, per: category, shown: listed, was: "stat_environment_graph_count.$category"}
  # The number beside the list's heading ("All Items (N)", "Need (N)").
  - {id: listed, primitive: Metric, of: items, shown: listed}
  # The device may hold items that are not among these: said above the rows, and in the empty card in place of its words.
  - {id: cut, primitive: FieldRow, of: items, present: "listed and items.cut"}
  - id: list
    primitive: StateBlock
    of: items
    states:
      idle:      "items = idle"
      loading:   "items = pending"
      error:     "items = failed"
      # The owner's stop (notice.stop.text) or, from the node, signed in but not as its owner (auth.not_the_owner).
      refused:   "items = ok and items.answer != listed"
      empty:     "items = ok and items.answer = listed and not items.rows"
      populated: has_rows
    was: {error: [environment_items_error, environment_items_not_on_this_node]}
    was_why: "ReadFailureBlock draws one of two tags for a list read that came back without items; at v0.7.5 both hosts serve the route, so the 404 its second tag stands for is a read that failed"
  # One item: its name is the row's label.
  - {id: item, primitive: ItemRow, of: items, per: item, present: has_rows, was: "row_environment_graph_item.${item.id}"}
  - {id: item_category, primitive: Chip, of: items, per: item, present: has_rows, was: "chip_environment_graph_item_category.${item.id}"}
  # Only above one ("x3"): one of a thing needs no number (EnvironmentInfoScreen.kt, ItemCard).
  - {id: item_quantity, primitive: FieldRow, of: items, per: item, present: "has_rows and items.several", was: "txt_environment_graph_item_quantity.${item.id}"}
  - {id: item_condition, primitive: FieldRow, of: items, per: item, present: has_rows, was: "txt_environment_graph_item_condition.${item.id}"}
  - {id: item_notes, primitive: FieldRow, of: items, per: item, present: "has_rows and items.noted", was: "txt_environment_graph_item_notes.${item.id}"}
  # The AI mark (CC 3.4.14 R1, R2): the item's words are the AI assistant's. No chip, and never "Not AI", where the
  # item carries no marking.
  - {id: item_origin, primitive: Chip, of: items, per: item, present: "has_rows and items.generated"}
  # Sharing with the community is not built: one line says so (mobile.env_community_note), and no control stands for it.
  - {id: sharing_note, primitive: FieldRow}
  # What the last remove came to.
  - {id: remove_declined, primitive: FieldRow, present: "remove_result = declined"}
  - {id: remove_unknown, primitive: FieldRow, present: "remove_result = unknown"}
  # The item's name, its category and its condition, and that it can't be undone.
  - id: remove_item
    primitive: ConfirmSheet
    while: can_remove
    shows: []
    was: {confirm: btn_environment_graph_remove_item_confirm, cancel: btn_environment_graph_remove_item_cancel, fact_1: environment_graph_remove_item_fact_1, fact_2: environment_graph_remove_item_fact_2, fact_3: environment_graph_remove_item_fact_3, note: environment_graph_remove_item_note}
    confirm:
      - issue: remove
        on_ok:      [{ask: items}]
        on_refused: [{set: {remove_result: declined}}, {ask: items}]
        on_fail:    [{set: {remove_result: unknown}}, {ask: items}]
  # What the AI assistant holds about the present: drawn only with one attached, under Now.
  - id: enrichment
    primitive: StateBlock
    of: enrichment
    present: "mode = agent"
    states:
      idle:      "enrichment = idle"
      loading:   "enrichment = pending"
      error:     "enrichment = failed"
      refused:   "enrichment = ok and enrichment.answer = refused"
      empty:     "enrichment = ok and enrichment.answer = listed and not enrichment.entries"
      populated: enriched
    was: {error: [environment_enrichment_error, environment_enrichment_not_on_this_node]}
    was_why: "ReadFailureBlock's two tags for a read without an answer; every AI assistant serves the route, so the 404 its second tag stands for is drawn as a read that failed"
  - {id: source, primitive: ItemRow, of: enrichment, per: source, present: enriched, was: "row_environment_graph_source.$key"}
  # What the source reported, drawn while the source is open.
  - {id: source_report, primitive: FieldRow, of: enrichment, per: source, present: "enriched and source_open", was: "txt_environment_graph_source_report.$key"}
  # The add form, over the page. The quantity and the notes are sent as they are typed, and not at all when they are
  # blank (CIRISClient#691).
  - {id: add_form, primitive: CardShell, present: adding}
  - {id: name, primitive: Field, var: name, present: adding}
  - {id: category, primitive: Choice, var: category, present: adding, was: [opt_environment_graph_category, "opt_environment_graph_category.$cat"]}
  - {id: quantity, primitive: Field, untracked: true, present: adding}
  - {id: condition, primitive: Choice, var: condition, present: adding, was: [opt_environment_graph_condition, "opt_environment_graph_condition.$cond"]}
  - {id: notes, primitive: Field, untracked: true, present: adding}
  # What the last add came to.
  - {id: add_declined, primitive: FieldRow, present: "adding and add_result = declined"}
  - {id: add_unknown, primitive: FieldRow, present: "adding and add_result = unknown"}
```

```yaml csd:acts
acts:
  # Not presses: where the person is, asked when the page opens; and the search, asked over what is typed.
  - {id: read_place, present: "mode = agent and place = idle", effect: [{ask: place}]}
  - {id: read_kept, present: "mode = node and place_kept = idle", effect: [{ask: place_kept}]}
  - {id: search_now, present: "mode = agent and asking and query != blank and places = idle", effect: [{ask: places}]}
  - {id: place_retry, present: "mode = agent and place = failed", effect: [{ask: place}]}
  - {id: place_here_retry, present: "mode = node and place_kept = failed", effect: [{ask: place_kept}]}
  # Change opens the search over the place that is held, and Cancel leaves it as it is.
  - {id: change_place, present: "place_held and not changing", effect: [{set: {changing: true, query: blank, place_result: none}}, {drop: [places]}]}
  - {id: keep_as_is, present: "place_held and changing", effect: [{set: {changing: false, query: blank}}, {drop: [places]}]}
  # A city that was found: it is sent, the search closes, and where you are is read again whatever came back.
  - id: pick_place
    per: place
    present: "mode = agent and asking and query != blank and places = ok and places.any"
    effect:
      - {set: {changing: false, query: blank, place_result: none}}
      - {drop: [places]}
      - issue: set_place
        on_ok:      [{set: {place_result: moved}}, {ask: place}, {drop: [enrichment, tools]}]
        on_refused: [{set: {place_result: not_saved}}, {ask: place}]
        on_fail:    [{set: {place_result: unknown}}, {ask: place}]
  # Without an AI assistant: what is typed is kept on this device.
  - id: save_place
    present: "mode = node and asking"
    slots: [reason]
    enabled: "query != blank"
    reason: mobile.around_place_reason
    effect: [{set: {changing: false, query: blank}}, {ask: place_kept}]
  # And taken away again. One step: typing it again puts it back.
  - {id: remove_place, present: "mode = node and place_held and not changing", effect: [{ask: place_kept}]}
  # Not a press: which tools are on, asked with Now.
  - {id: read_tools, present: "mode = agent and tools = idle", effect: [{ask: tools}]}
  # To the page where the AI assistant's tools are turned on (CSD-020).
  - {id: open_tools, present: weather_off, effect: [{leave: true}]}
  # In the browser: https://www.openstreetmap.org/fixthemap and https://transitous.org/sources.
  - {id: fix_map, present: directions_on, effect: [{leave: true}]}
  - {id: transit_from, present: directions_on, effect: [{leave: true}]}
  # Not a press: the screen asks the list when it opens (CIRISApp.kt, Screen.EnvironmentInfo -> startPolling -> readItems).
  - {id: entry, present: "items = idle", effect: [{ask: items}]}
  # Not a press: with an AI assistant attached, the enrichment is asked with the list (readEnrichment).
  - {id: entry_enrichment, present: "mode = agent and enrichment = idle", effect: [{ask: enrichment}]}
  - id: refresh
    present: "not adding"
    slots: [reason]
    enabled: "items != pending and enrichment != pending"
    reason: mobile.common_loading
    effect: [{set: {remove_result: none}}, {ask: items}, {drop: [enrichment, tools]}]
    was: {root: btn_environment_refresh, reason: btn_environment_refresh__reason}
  - {id: add_open, present: "mode = agent and not adding", effect: [{set: {adding: true}}], was: btn_add_item}
  - {id: add_close, present: adding, effect: [{set: {adding: false}}]}
  - id: add_submit
    present: adding
    slots: [reason]
    enabled: "name != blank and category != none"
    reason: mobile.env_add_reason
    effect:
      - {set: {add_result: none}}
      - issue: add
        on_ok:      [{set: {adding: false}}, {ask: items}]
        on_refused: [{set: {add_result: declined}}]
        on_fail:    [{set: {add_result: unknown}}, {ask: items}]
  - {id: remove, per: item, present: "can_remove and not adding", effect: [{set: {remove_result: none}}, {open: remove_item}], was: "btn_delete_item_${item.id}"}
  # A source's header opens and closes it.
  - {id: source_toggle, per: source, present: enriched, effect: [{toggle: source_open}], was: "enrichment_$key"}
  # A group of a source's rows (a domain of Home Assistant entities) opens and closes. The model does not follow
  # which rows are open (one element of a collection), so the press changes nothing here.
  - {id: group_toggle, per: group, present: "enriched and source_open", effect: [], was: "group_$group"}
```

```yaml csd:parts
crossings: [mode, adding, items, remove_result, enrichment, tools]
parts:
  where:
    inputs: [mode, changing, query, place_result, communities, place, place_kept, places, set_place, enrichment, tools]
    instances: [where, place_state, place, search, places_state, place_moved, place_not_saved, place_unknown, place_note,
      communities, read_place, read_kept, search_now, place_retry, place_here_retry, place_here_unread, change_place, keep_as_is, pick_place, save_place,
      remove_place]
  now:
    inputs: [mode, source_open, enrichment, tools]
    instances: [now, now_needs_assistant, weather_off, directions, fix_map, transit_from, tools_unread, enrichment, source, source_report, read_tools,
      open_tools, entry_enrichment, source_toggle, group_toggle]
  here:
    inputs: [mode, adding, filter, remove_result, sheet, items, remove]
    instances: [page, here, filter, count, listed, cut, list, item, item_category, item_quantity, item_condition,
      item_notes, item_origin, sharing_note, remove_declined, remove_unknown, remove_item, entry, remove]
  form:
    inputs: [mode, adding, name, category, condition, add_result, add, items]
    instances: [add_open, add_form, name, category, quantity, condition, notes, add_declined, add_unknown, add_close, add_submit]
  again:
    inputs: [adding, items, enrichment, tools, remove_result]
    instances: [refresh]
```

**Reading the blocks.** The three sections share the mode, and the one Refresh
in the top bar asks the list and *Now* again. The list, its add form and that
Refresh are explored apart, so the card has five parts. Each read has a block or a line that says which state it is in. Adding and
removing are the AI assistant's, so they are offered only with one attached; a
bare node refuses both (`501 memory.write_not_on_node`), and the screen does not
offer what it would refuse. While the add form is open nothing under it can be
pressed: it is a dialog over the page. Refresh is off while a read is out, and
says why (`mobile.common_loading`).

*Where you are.* The place stands in words, with Change beside it. Change opens
the question first run asks, drawn by the same component (`WhereAreYou`), and
Cancel closes it. With no place the question is there at once. With an AI
assistant the person types and picks a city from its list; what is typed and not
picked counts for nothing. After a pick the place is read again whatever came
back, so the page shows what the AI assistant holds and not what was pressed. A
pick that was saved also says that the weather may be the last place's for a few
minutes: the AI assistant keeps the old reading until it expires
(CIRISAgent#1525). Without an AI assistant there is no list of cities; the
person's own words are kept on this device with Save and taken away with Remove.
No log carries the place. Under it is first run's question about local
communities, with the answer given there; nothing is shared yet, and it says so.

*Now.* Opening the page shows what the AI assistant already holds. It asks no
outside service: that waits for Refresh. One box per thing that has something to
show. A tool that only describes itself is not one, and neither is the place
itself, which stands above. The weather that is off is one line and a way to turn
it on. Directions that are on are named, with two plain links that the volunteers
who run their services ask for wherever directions are shown (stated by the
Agent session 2026-12-29): to report a mistake on the map
(`https://www.openstreetmap.org/fixthemap`) and to who gives the bus and train
times (`https://transitous.org/sources`). The other tools say nothing when they are off: a person who has no Home
Assistant did not turn one off. An answer carries no time, so the page draws none.

*The list.* `refused` stands for two answers, each drawn with its own sentence:
the owner's stop, a 423 whose `detail.kind` says so (`notice.stop.text`), and the
node's own gate turning away a session that is not the owner's, a 403 with a
sentence and no id (`auth.not_the_owner`). The chips count the items listed on
this device, and every number on the page waits for the list's answer: until
then it is an em dash, never 0 (L4). A node of the environment scope that
carries none of the five categories is not an item. The AI assistant keeps its
identity mappings there (`user_identity:<kind>:<value>`, written when an account
is linked; CIRISAgent `logic/utils/identity_resolution.py`), and a list of the
circle's things is not the place to draw an e-mail address or an account id.
They count against the 500 nodes an answer holds, so where as many came the page
says that the list may not be complete, and never that the device lists none.

*Removing.* A row's remove opens a sheet that names the item and says it cannot
be brought back. The AI assistant deletes the node and its edges, and nothing
restores it, so the DELETE goes only from the sheet's confirm (L6). Whatever the
answer, the list is read again: after a remove that was done, so the row goes
because the node no longer lists it; after a refusal, because the list that
offered the row may be old; after no answer, because it is not known whether
the item is gone. A 200 whose `data.status` is `denied` is a refusal: the AI
assistant's `forget` failed and says so in the body (`memory_service.py`,
`forget`).

*A box of Now.* Its header opens and closes it; a group inside it (a domain of
Home Assistant entities) does the same, and the model does not follow which group
is open. The cache's counts, which the page used to draw, are gone: they are
about the AI assistant's memory and not about what is around a person.

*Adding.* Nothing is picked or filled in at first, and until the name is typed
and a category is picked Add is off and says so (`mobile.env_add_reason`). Add
sends the name, the category, and of the quantity, the condition and the notes
what the person gave: what they left out is not sent, and is then drawn as not
given. It signs no row and a remove takes the node away again, so it takes one
step; a remove does not recall what was done with the item meanwhile.
The AI assistant's refusals carry a sentence and no id, so the outcome is
`declined`, drawn in the form as one line in the person's language and not as
the AI assistant's sentence. No answer is `unknown`: it is not known whether the
item was stored, and the list is read again. After an add that was done the form
closes and the list is read again, so the new row is the one the node lists and
not one built on this device.

**What the model leaves out.** Which rows a category hides: the model follows
one element of a collection, so the line a category with no item draws ("Nothing
in this category yet.", `mobile.env_category_empty`) is prose here, and so is
which group of a source is open. The probe of the install's kind: `clientMode`
starts unknown, and until the probe answers the screen draws the bare node's
page and then redraws (CIRISApp.kt, `Screen.EnvironmentInfo`); the model takes
`mode` as settled before the screen opens. A row of a source opens and closes
too, to draw its id (`SmartItemRow`); its tag, `item_${item.id ?: item.name}`,
is one the gate cannot read (baselined as unreadable), so no act claims it, and
the model does not follow which row is open. Leaving the screen is the shell's:
its back (`btn_nav_back`, CSD-149 section 2.1) returns to More.
`ScreenTopBar` drops the screen's own arrow inside the shell, and this screen is
only ever drawn inside it, so `btn_environment_back` is never drawn and the
model has no act for it.

**Observed and read from source.** Observed on this machine on 2026-12-21,
through a v0.7.5 node with a v3.0.13 AI assistant folded in and no session: the
four routes this screen calls each answered 401 with the AI assistant's
`{"detail": "Missing authorization header"}`, so the node forwarded every one of
them to the AI assistant. A bare v0.7.5 node was probed the same day and none of
the four was asked of it. Nothing was observed with a session: every `where:`,
every refusal and every answer above is read from source (CIRISServer v0.7.5,
CIRISAgent v3.0.13), and no flow has seen one.

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than what §2 and
§2.1 say, with a pattern that holds while it is so. `check_csd_code_gaps.py`
fails when an entry's pattern stops holding, so closing a gap means deleting its
entry in the same commit.

```yaml csd:code_gaps
- id: place-stays-with-the-assistant
  card: 'a place that is held can be taken away again, with an AI assistant as without one'
  code: 'Remove is drawn only without an AI assistant: with one the place can be changed and not removed, because no route clears it'
  issue: 'CIRISAgent#1525'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/AroundYouViewModel.kt
  open_until: 'forgetUserLocation'
  blocked_on: 'CIRISAgent#1525: DELETE /v1/setup/location'
  decides: 'CIRISAgent'
- id: now-needs-an-assistant
  card: 'Now shows the weather on every device'
  code: 'without an AI assistant Now is one line that says it needs one: the node runs no tool that looks up the present'
  issue: 'CIRISServer#1162'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/EnvironmentInfoScreen.kt
  open_while: 'txt_environment_graph_now_needs_assistant'
  blocked_on: 'CIRISServer#1162: the free tools in the node itself'
  decides: 'CIRISServer'
- id: no-city-list-without-an-assistant
  card: 'a person picks their city from a list on every device'
  code: 'without an AI assistant there is no list of cities: the person''s own words are kept, with no position'
  issue: 'CIRISDepot#6'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/WhereAreYou.kt
  open_while: 'if \(finder == null\) return'
  blocked_on: 'CIRISDepot#6: the city list as a file a device can fetch'
  decides: 'CIRISServer, with CIRISDepot'
- id: communities-no-unanswer
  card: 'the answer is a Choice over its three values (opt_environment_graph_communities): unanswered, yes and no, so an answer can be taken back'
  code: 'the page offers yes and no only; once answered, the question cannot be put back to unanswered'
  issue: 'CIRISClient#703'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/EnvironmentInfoScreen.kt
  open_until: 'opt_environment_graph_communities\.unanswered'
  decides: 'Eric: whether an answer can be taken back here, or the question offers yes and no only once answered'
- id: item-origin-not-drawn
  card: 'an item marked as made by the AI assistant draws the AI mark on its row (chip_environment_graph_item_origin; CC 3.4.14 R1, R2), and an unmarked one draws none and never "Not AI"'
  code: 'no row draws a mark: neither host''s answer carries one (both write updated_by: system for a node stored through the route and for one the AI assistant''s MEMORIZE wrote), and the client reads no member for it'
  issue: 'CIRISClient#741'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/EnvironmentInfoScreen.kt
  open_until: 'chip_environment_graph_item_origin'
  blocked_on: 'section 6, question 3: which member of the answer carries an item''s machine origin'
  decides: 'CIRISAgent, with CIRISServer for the node''s own answer'
  asked: 2026-12-21
```

## 3. Contracts (who)

Read against CIRISServer v0.7.5 and CIRISAgent v3.0.13 (`v3.0.13-stable`) on
2026-12-21. Every route goes to the node (`NodeRoutes`: one base for every
route). The node answers the list itself when no AI assistant is folded into it;
when one is, it forwards the memory writes (`src/proxy.rs`,
`reverse_proxy_writes`) and every route it does not serve itself (the brain
fallback, `src/compose.rs:1612-1627`).

| value | endpoint | owner | state |
|---|---|---|---|
| the items | `POST /v1/memory/query` `{scope: "environment", limit: 500}` | CIRISServer `src/memory_api.rs` (`write_without_brain`, `query_memory`) with no AI assistant folded · CIRISAgent `routes/memory.py:369` with one | **live on both.** The node serves it behind its operator gate: its own host, or the owner's session (`src/auth/operator_gate.rs`, `require_operator`). Folded, the AI assistant answers any session, and shows an OBSERVER only the nodes it created or took part in. A node on PostgreSQL reads its graph too (`Graph::of`; the file's header: "0.5 answered 503 on postgres") |
| **add an item** | `POST /v1/memory/store` | CIRISAgent `routes/memory.py:328` (ADMIN) | **the AI assistant's.** A bare node answers `501 memory.write_not_on_node`, and the screen does not offer it there. A store that failed is a 200 whose `data.status` is `denied` (`services/graph/memory_service.py:91`) |
| **remove an item** | `DELETE /v1/memory/{node_id}?scope=environment` | CIRISAgent `routes/memory.py:441` (ADMIN) | **the AI assistant's,** as for add. It deletes the node and its edges, and nothing restores it; a delete that failed is a 200 with `status: denied` (`memory_service.py:235`) |
| what is around you now | `GET /v1/system/adapters/context-enrichment`, with `?refresh=true` for the person's Refresh | CIRISAgent `routes/system/adapters.py` (`get_context_enrichment_cache`; ADMIN on origin/main, any session in v3.0.13) | **the AI assistant's,** asked only with one attached (`EnvironmentInfoViewModel.readEnrichment`); a bare node has no such route (CIRISServer#1162). Its answer has no time beside a reading, and a refresh leaves a reading that has not expired (CIRISAgent#1525) |
| which tools are on | `GET /v1/system/adapters` | CIRISAgent `routes/system/adapters.py` (`list_adapters`, any session) | **the AI assistant's,** asked with the row above. The page reads two things from it, by `adapter_type`: whether the weather runs, and whether directions (`navigation`) do |
| where you are | `GET /v1/setup/location` · `POST /v1/setup/location` | CIRISAgent `routes/setup/location.py` (ADMIN once set up) | **the AI assistant's.** No route takes the place away (CIRISAgent#1525). Without one the place is the person's own words in `SecureStorage`, and no route is called |
| search a city | `GET /v1/setup/location-search?q=&limit=10` | CIRISAgent `routes/setup/location.py` (`search_locations`, no session; 2 to 100 characters) | **the AI assistant's,** after a pause of 300 ms in typing |
| share with local communities | none | CIRISServer#852 | the answer is kept on this device; nothing is sent until the server can take it |

Since assistant 3.1.3 a store that did not do it says so by an id and no longer by a 200 (`routes/memory.py`,
`_done_or_refused`): 404 `memory.not_found`, 500 `memory.not_forgotten`, 500 `memory.not_stored`. All three are a no, with a
sentence of the app's; any other 5xx is not known.

**Refusals carry sentences.** The AI assistant's are FastAPI's `{"detail":
"<sentence>"}` with no id, but for the owner's stop: a 423 with `detail.kind`
(`middleware/held_allowlist.py`). The node's operator gate answers `{"error":
"<sentence>"}` with no reason id (`src/federation_peers.rs`,
`require_owner_session`), and its 403 names "federation peer sideband writes"
for what is a read of memory, while other owner gates of the same node send
`auth.owner_gate.not_owner` (`src/contacts_chat.rs`). So the card draws each
refusal from what it can tell apart, the status and the one id, in the person's
language, and never the sentence as received.

**The node's published route table is short of what it serves.**
`python/ciris_server/routes.tsv` at v0.7.5 lists four memory routes, all `GET`.
`POST /v1/memory/query`, `POST /v1/memory/store` and `DELETE
/v1/memory/{node_id}` all land on `/v1/memory/{node_id}`, whose `POST`, `PUT`,
`PATCH` and `DELETE` are mounted in a loop over the paths (`src/memory_api.rs`,
`router`: `for p in paths { r = r.route(p, h.clone()) }`, and
`reverse_proxy_writes(&paths, up)` with an AI assistant). The generator reads
only a `.route(` whose first argument is a literal or a named constant
(`tools/gen_routes.py`, `routes_of`), so the table says the node does not serve
the list it does serve.

**Asks** (each with its evidence in the report of this uplift):
* **CIRISServer.** Give the operator gate's refusals reason ids, the ones its
  other owner gates already send (`auth.owner_gate.missing_bearer`,
  `.not_owner`, `.invalid_session`), and words about the route refused. Read the
  loop-mounted routes into `routes.tsv`.
* **CIRISAgent.** Answer a store or a delete that failed with a status that is
  not 2xx and an id, not a 200 with `status: denied`. Give its refusals ids
  beside their sentences. Carry an item's machine origin (§6, question 3): a node
  stored through the route and one the AI assistant's MEMORIZE wrote both say
  `updated_by: system` (`persistence/models/graph.py:330`). Say whether the
  identity mappings belong in the environment scope (§6, question 1).

The two asks this section made before are answered. The node's memory is
read-only on purpose and its writes are the AI assistant's (`src/memory_api.rs`,
its header: "Memory READS live on the server; WRITES stay with the agent's
conscience-gated memory bus", CIRISServer#916 and #917).
The enrichment is not asked without an AI assistant, and with one, a read that
fails says so on the page.

## 4. Flow (how)

`testing/flows/around_you.yaml` opens the page from More on a device with no AI
assistant, saves a place, sees it in words, takes it away again, and finds *Now*'s
line and the list. The states an AI assistant answers are the cases' (§5):
the flows' device has none. CIRISAgent's
`tools/qa_runner/flows/environment_card.yaml` is stale: it starts on the Local
community hub, which no destination holds (CSD-149 §2.8).

Open More (`destination_more`) and its first row (`nav_more_around`), on a bare
node.

```yaml
expect:
  visible: [btn_environment_refresh, input_environment_graph_search, txt_environment_graph_now_needs_assistant]
  absent: [btn_add_item, state_environment_graph_enrichment]
```

With an AI assistant attached and at least one item:

```yaml
expect:
  visible: [btn_environment_refresh, btn_add_item]
  count: {of: "btn_delete_item_*", min: 1}
```

With an AI assistant that has something to show:

```yaml
expect:
  count: {of: "enrichment_*", min: 1}
```

Press one item's delete (`btn_delete_item_<id>`):

```yaml
expect:
  visible: [sheet_environment_graph_remove_item]
```

What a write came to is a line of its own: `txt_environment_graph_remove_declined`
or `txt_environment_graph_remove_unknown` on the page,
`txt_environment_graph_add_declined` or `txt_environment_graph_add_unknown` in the
form.

## 5. QA plan

**Platforms.** All five. **Corners** (`testing/cases.py`) matter more: on
`LOCAL_NODE` and `REMOTE_NODE` the list is the node's own and nothing else is
offered; on `REMOTE_AGENT` the list, the writes and the enrichment are the AI
assistant's. On `REMOTE_UNDETERMINED` an AI assistant is folded in and not
answering: the mode stays unset, so the page is the bare node's (§2.1, what the
model leaves out), and the list, which the node forwards to the AI assistant,
fails with the node's 502 (`src/proxy.rs`). `REMOTE_NODE` is the
corner where the node's gate can refuse a session that is not the owner's: on
`LOCAL_NODE` the app is on the node's own host, which the gate lets through.

**Acceptance — functional**
1. The five categories are on screen with the list; their counts are em dashes
   until the list is read, and never 0 for a list not read.
2. Adding and removing are offered only where an AI assistant is attached.
3. "This device lists no item", "could not read" and "refused" are three
   renderings, each with its own tag.
4. With an AI assistant, *Now* says its state: a read that failed is never
   drawn as nothing to show. Opening the page sends no `refresh`.
5. Removing goes only from the sheet, which says the item cannot be brought
   back; after any answer the list is read again.
6. The place can be seen and changed on every build, and nothing on the page
   says that a place is shared.

**Observed and read from source.** Observed on 2026-12-21: through a v0.7.5 node
with a v3.0.13 AI assistant folded in, the four routes answered 401 from the AI
assistant without a session (the node forwarded each); a bare v0.7.5 node was
not asked these routes. Everything else here, every `where:` and every refusal,
is read from source. No flow has seen any of it.

**The cases.** The model's cases come from §2.1 (`--cases`, regenerated
centrally): the 423 and the 403 for the list, the 200 with `status: denied` for a
write, and no answer. `EnvironmentPageTest` answers each over a socket and reads
what the page holds; `EnvironmentInfoDrawnTest` draws the states and presses the
controls. The routes of the place and of the tools are read from source
(CIRISAgent origin/main f8699a227), and no run of this change has seen them on a node.

**Not tested here.**
* **That an item is a `need:*` on the wire.** The screen writes a graph node in
  the `environment` scope; whether that projects to the open-call family is the
  substrate's business and is asserted nowhere.
* **A tag that is never drawn.** `btn_environment_back` is dropped inside the
  shell (`ScreenTopBar`). A flow that waits for it waits forever.

## 6. Open questions

1. **Which nodes of the environment scope are items?** The list asks for the
   whole scope, and the AI assistant keeps its identity mappings there
   (`user_identity:<kind>:<value>`, CIRISAgent
   `logic/utils/identity_resolution.py`, written when an account is linked). The
   card draws a node as an item only when it carries one of the five categories.
   Should the screen ask for its own nodes only (`type: concept`), and should the
   mappings live in the environment scope at all? *Decides:* the owner, with
   CIRISAgent for where the mappings live. Asked 2026-12-21.
2. **Should opening the screen run every enrichment tool again?** This card's
   design answers no (CIRISClient#757): opening shows what the AI assistant
   holds, and Refresh asks again. *Decides:* the owner, who has not ruled on it
   yet, with CIRISAgent for what a refresh runs. Asked 2026-12-21.
3. **Which member carries an item's machine origin?** CC 3.4.14 (R1, R2) makes
   machine origin a thing a contribution carries, for text too (CC 3.3.12), and a
   row draws an item's own words. Neither host's answer carries it for a graph
   node. *Decides:* CIRISAgent, with CIRISServer for the node's own answer. Asked
   2026-12-21.
4. **Should Add and Remove be offered to a session the AI assistant will
   refuse?** They need ADMIN. The screen offers them to any session with an AI
   assistant attached, and a session below ADMIN meets a refusal. *Decides:* the
   owner. Asked 2026-12-21.
5. **Is the list the local community's, and is a household's need a `need:*`?**
   §2 puts the list in the local community in intent. The rows are one graph
   scope of one host and are placed in no circle, and CC 3.1.9.3 gives `need:*`
   a federation-scope open call whose canonical kinds are asks of consensus
   mechanics. *Decides:* the owner, with CIRISConstitution for the family's
   scope and vocabulary. Asked 2026-12-21.

## 7. Review — runtime group

Card checked against CIRISAgent v3.0.13 and CIRISServer v0.7.5. Tests: `client/shared/src/desktopTest/.../viewmodels/RuntimeGroupReviewTest.kt`.

**Duplicate pair (EnvironmentInfo ↔ Memory CSD-027): two doors onto one read,
kept** — see CSD-027 §7. This card is the scoped, circle-facing door and the only
one that writes.

**Closed**
- *Writes offered where they cannot succeed.* `btn_add_item` and each item's
  delete (`btn_delete_item_<id>`, drivable) are shown only with an AI assistant
  attached (`EnvironmentInfoScreenState.agentAttached`, from the probed
  `ClientMode`); a bare node answers both `501 memory.write_not_on_node`.
- *Enrichment asked of a bare node.* Not asked without an AI assistant.
- *Every tool run again on each opening* (`?refresh=true`). Opening asks without it.
- *A failed list drawn as empty.* A list read that fails draws
  `environment_items_error` / `_not_on_this_node`, never an empty list, and so
  does a 200 with no data.
- *The Postgres 503.* Gone: a v62 node reads its Postgres graph.

- *A denied write looked done.* CIRISAgent answers `POST /v1/memory/store` and
  `DELETE /v1/memory/{id}` with HTTP 200 and `{data: {status: "denied"}}` when
  the write fails (`memory_service.py:91`, `:235`); the client reads
  `data.status` and reads the list again after a write. A status code for it is
  the AI assistant's to give (§3).
- *A switch that shared with nobody* is gone, and so are the AI assistant's
  identity mappings as things the circle has (§6, question 1).

**Stage:** building → building.
