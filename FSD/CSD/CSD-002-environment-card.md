# CSD-002 — Environment graph (what this circle has, wants and can lend)

**CSD**: CSD-002 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: CIRISClient#45
**Flow**: unwritten in this tree; CIRISAgent's `tools/qa_runner/flows/environment_card.yaml` starts on a page no destination holds (§4)
**Reads with**: CSD-027 (Memory, the other door onto the same graph), CSD-149 (the destinations shell: More, Decisions holds this card)

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can see what this circle has, wants, needs, and will lend or barter —
add an item, and take one back off the list.** Serves **Beneficence**: the
environment graph is the circle's open-call surface, and an open call nobody can
read is a need nobody meets.

The card is the shopping-list shape: five categories (*Want · Need · Have · Can
borrow · Can barter*), a chip per category carrying its count, a card per item
with its condition and, when there is more than one, its quantity, and a
context-enrichment section under it for
whatever the node's adapters know about the surroundings.

## 2. Surface (what)

```yaml csd:surface
surface: environment-graph
screen: EnvironmentInfo
```

**Where it is.** Under the destinations shell, which every person's app draws
(CSD-149, CIRISClient#547), the card is a row of More › Decisions, with Health &
Reputation, the Commons and Wise Authority (`ShellDestination.kt`,
`ShellEntry.MORE_DECISIONS`); the row's tag is the shell's. It is not an
agent-only card, so the row is drawn on a bare node too. (The grid of circles and
tabs placed it in Local community › Decisions until CIRISClient#547 deleted it.)

**Local community in intent.** An open call is made to the people near enough to
answer it: not to Everyone, where a broadcast need is a different mechanism with
different consent, and not to Just me, where there is nobody to answer. Today the
screen reads one graph scope, `environment`, of one host, and nothing in what it
reads or writes names a circle. So the card's `context` holds no `circle`, and
the circle is a statement of what the list is for, not of where its rows are
placed.

**The hub's words mislead.** The row under More › Decisions draws only the
title, `commons.federation.environment_graph.title` ("Environment Graph";
`ShellParts.kt`, `SurfaceList`). The Local community hub's card for this screen
(`LayerHubScreen.kt`, `LocalCommunityEnvironmentCard`, CSD-050's) adds
`commons.federation.environment_graph.description` ("Lens-derived environment
graph — manifold conformity scores per cohort…"), which describes something
other than this list. The hub is drawn only under the test-mode grid (§4), and
the string is CSD-050's to fix.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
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
    example: ["weather", "calendar"]
    renders: "what the AI assistant's adapters report about the surroundings, one source each, opened and closed by its header"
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
that fails draws `environment_items_error` and never the empty card. Beside the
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
  # One source of the enrichment is open (SmartEnrichmentCard, `expanded`, open at first). It goes with the rows.
  source_open:   {type: bool, init: true, lives_while: enriched}
  # The last remove's outcome, drawn until the next refresh or the next remove.
  #   declined: the AI assistant answered no. Its refusals carry a sentence and no id (403 "Insufficient permissions.
  #     Requires ADMIN role or higher."), or the status word `denied` inside a 200 (memory_service.py, forget); the
  #     owner's stop (423) carries `detail.kind`. A node that has lost its AI assistant since says 501
  #     memory.write_not_on_node: nothing was removed.
  #   unknown: no answer, any other 5xx, or a reply that cannot be read. It is not known whether the item was removed.
  remove_result: {type: enum, values: [none, declined, unknown]}
reads:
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
  # GET /v1/system/adapters/context-enrichment?refresh=true (CIRISApiClient.getContextEnrichment), asked only with an
  # AI assistant attached (EnvironmentInfoViewModel.readEnrichment): the route is the AI assistant's (CIRISAgent v3.0.13,
  # routes/system/adapters.py:758, any signed-in session), and the node forwards it.
  #   listed: 200 {data: {entries: {<source>: <what it reported>}, stats: {entry_count, hits, misses, hit_rate_pct,
  #     startup_populated}}}; v3.0.13 always sends the five stats (routes/system/adapters.py:789-800).
  #   refused: 423, the owner's stop, as for `items`.
  # A 500 (`detail: str(e)`) or a reply that cannot be read is `failed`.
  enrichment:
    via: {verb: GET, path: /v1/system/adapters/context-enrichment}
    of: []
    carries:
      answer: {type: enum, values: [listed, refused], keyed_on: kind}
      # At least one source reported something.
      entries: {type: bool, facet: data}
    where:
      # Only a 200 carries entries (routes/system/adapters.py:789-800).
      - "enrichment.answer = listed or not enrichment.entries"
writes:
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
  stats_in:   "enrichment = ok and enrichment.answer = listed"
  enriched:   "enrichment = ok and enrichment.answer = listed and enrichment.entries"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/EnvironmentInfoScreen.kt
instances:
  # The page: the scroll list that holds everything below (the LazyColumn `environment_info_list`, a scroll name and
  # not a tag).
  - {id: page, primitive: CardShell}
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
  # What the AI assistant's adapters report about the surroundings: drawn only with an AI assistant attached.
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
  # The cache's own counts (CacheStatsCard), drawn once the enrichment is read.
  - {id: cache_entries, primitive: Metric, of: enrichment, present: stats_in, shown: stats_in}
  - {id: cache_hits, primitive: Metric, of: enrichment, present: stats_in, shown: stats_in}
  - {id: cache_misses, primitive: Metric, of: enrichment, present: stats_in, shown: stats_in}
  - {id: cache_hit_rate, primitive: Metric, of: enrichment, present: stats_in, shown: stats_in}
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
  # Not a press: the screen asks the list when it opens (CIRISApp.kt, Screen.EnvironmentInfo -> startPolling -> readItems).
  - {id: entry, present: "items = idle", effect: [{ask: items}]}
  # Not a press: with an AI assistant attached, the enrichment is asked with the list (readEnrichment).
  - {id: entry_enrichment, present: "mode = agent and enrichment = idle and items != idle", effect: [{ask: enrichment}]}
  - id: refresh
    present: "not adding"
    slots: [reason]
    enabled: "items != pending and enrichment != pending"
    reason: mobile.common_loading
    effect: [{set: {remove_result: none}}, {ask: items}, {drop: [enrichment]}]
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
  - {id: source_toggle, per: source, present: "enriched and not adding", effect: [{toggle: source_open}], was: "enrichment_$key"}
  # A group of a source's rows (a domain of Home Assistant entities) opens and closes. The model does not follow
  # which rows are open (one element of a collection), so the press changes nothing here.
  - {id: group_toggle, per: group, present: "enriched and source_open and not adding", effect: [], was: "group_$group"}
```

**Reading the blocks.** The page asks one question of the node on both kinds of
install, the list (`items`), and a second only where an AI assistant is attached
(`mode = agent`): what its adapters report about the surroundings
(`enrichment`). Each read has a block that says which state it is in. Adding and
removing are the AI assistant's, so they are offered only with one attached; a
bare node refuses both (`501 memory.write_not_on_node`), and the screen does not
offer what it would refuse. While the add form is open nothing under it can be
pressed: it is a dialog over the page. Refresh is off while a read is out, and
says why (`mobile.common_loading`).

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

*The enrichment.* One block, drawn only with an AI assistant attached, then one
row per source with what it reported. A source's header opens and closes it; a
group inside a source (a domain of Home Assistant entities) does the same, and
the model does not follow which group is open. The cache's four counts are
drawn once the read is answered: v3.0.13 always sends them.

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
its back (`btn_nav_back`, CSD-149 section 2.1) returns to More, Decisions.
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
| context enrichment | `GET /v1/system/adapters/context-enrichment?refresh=true` | CIRISAgent `routes/system/adapters.py:758` (any session) | **the AI assistant's,** asked only with one attached (`EnvironmentInfoViewModel.readEnrichment`); a bare node has no such route. `refresh=true` runs every enrichment tool again before it answers (§6, question 2) |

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

**Unwritten in this tree.** The flow this card named is CIRISAgent's
`tools/qa_runner/flows/environment_card.yaml`, and it is stale. It starts on the
Local community hub (`requires: {screen: LayerLocalCommunity}`), waits for
`card_local_community_environment` and `btn_open_environment`, and presses the
second. Both tags are still drawn (`LayerHubScreen.kt`,
`LocalCommunityEnvironmentCard`), but no destination of CSD-149's shell holds
the hub (`ShellDestination.kt`, `Screen.LayerLocalCommunity` under "No
destination"; CSD-149 §2.8, no row), and the grid that placed it under Local
community › Rules was deleted (CIRISClient#547). Its return leg was left unwritten, and the shell owns back
(`btn_nav_back`). The sketch this section held before counted `item_*`, which
are the enrichment's rows and not the circle's items, and
`enrichment_header_*`, which nothing draws (§5).

What a flow drives today, by the tags the build draws:

Open More (`destination_more`), its Decisions (`nav_more_decisions`) and the
Environment Graph row (`nav_epistemic_environment_graph`), on a bare node.

```yaml
expect:
  visible: [btn_environment_refresh]
  absent: [btn_add_item]
```

With an AI assistant attached and at least one item:

```yaml
expect:
  visible: [btn_environment_refresh, btn_add_item]
  count: {of: "btn_delete_item_*", min: 1}
```

With an AI assistant whose adapters report the surroundings:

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
4. With an AI assistant, the enrichment says its state: a read that failed is
   never drawn as a source list with nothing in it.
5. Removing goes only from the sheet, which says the item cannot be brought
   back; after any answer the list is read again.

**Observed and read from source.** Observed on 2026-12-21: through a v0.7.5 node
with a v3.0.13 AI assistant folded in, the four routes answered 401 from the AI
assistant without a session (the node forwarded each); a bare v0.7.5 node was
not asked these routes. Everything else here, every `where:` and every refusal,
is read from source. No flow has seen any of it.

**The cases.** The model's cases come from §2.1 (`--cases`, regenerated
centrally): the 423 and the 403 for the list, the 200 with `status: denied` for a
write, and no answer. `EnvironmentPageTest` answers each over a socket and reads
what the page holds; `EnvironmentInfoDrawnTest` draws the states and presses the
controls. No flow drives this card.

**Not tested here.**
* **That an item is a `need:*` on the wire.** The screen writes a graph node in
  the `environment` scope; whether that projects to the open-call family is the
  substrate's business and is asserted nowhere.
* **Tags that are never drawn.** `btn_environment_back` is dropped inside the
  shell (`ScreenTopBar`), and `enrichment_header_<key>`, `domain_<domain>` and
  `entity_<id>` belong to `EntityEnrichmentCard`, which nothing calls. A flow
  that waits for one of them waits forever.

## 6. Open questions

1. **Which nodes of the environment scope are items?** The list asks for the
   whole scope, and the AI assistant keeps its identity mappings there
   (`user_identity:<kind>:<value>`, CIRISAgent
   `logic/utils/identity_resolution.py`, written when an account is linked). The
   card draws a node as an item only when it carries one of the five categories.
   Should the screen ask for its own nodes only (`type: concept`), and should the
   mappings live in the environment scope at all? *Decides:* the owner, with
   CIRISAgent for where the mappings live. Asked 2026-12-21.
2. **Should opening the screen run every enrichment tool again?** The read asks
   `refresh=true`, which re-executes every tool marked for enrichment before the
   AI assistant answers. *Decides:* the owner, with CIRISAgent for what a refresh
   runs. Asked 2026-12-21.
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

**Still open**
- `?refresh=true` runs every enrichment tool on each load (§6, question 2).

**Stage:** building → building.
