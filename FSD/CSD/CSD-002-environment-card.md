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
with quantity and condition, and a context-enrichment section under it for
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
    tag: "proposed:row_environment_graph_item"
  - ceg: x_private:env_category
    use: emit
    type: "enum[want,need,have,can_borrow,can_barter]"
    example: "can_borrow"
    renders: "All and the five category chips, each category with its count — Can borrow (3)"
    tag: "proposed:opt_environment_graph_filter"
  - ceg: x_private:env_category_count
    use: display-only
    type: int
    example: 3
    renders: "the number in the chip, an em dash until the list is read"
    tag: "proposed:stat_environment_graph_count"
  - ceg: x_private:env_item_condition
    use: emit
    type: string
    example: "good"
    renders: "good condition"
    tag: "proposed:txt_environment_graph_item_condition"
  - ceg: x_private:context_enrichment
    use: display-only
    type: "list[string]"
    example: ["weather", "calendar"]
    renders: "what the AI assistant's adapters report about the surroundings, one source each, opened and closed by its header"
    tag: "proposed:row_environment_graph_source"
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
the family a meaning CC does not give it. The add form still files an item as
*Have* unless the person changes it (`AddItemDialog` starts its category at
`"have"`; gap `add-preselects`).

**`mesh_config:{key}` is not bound here.** It is a claim about a node's declared
configuration; this screen is about a community's things.

```yaml csd:states
populated: {tag: "proposed:state_environment_graph_list__populated", renders: "the chips with their counts, then one card per item. Nothing marks this state today (gap list-state-not-said)"}
empty:     {tag: "proposed:state_environment_graph_list__empty", renders: "this device lists no item. Drawn today as an untagged card, 'No items yet. Tap + to add your first item.', which names a control a bare node does not draw (gap empty-says-tap-plus)"}
loading:   {tag: "proposed:state_environment_graph_list__loading", renders: "a spinner in place of the rows, and every number an em dash. Drawn today untagged, only while no rows are held, under chips that read (0)"}
error:     {tag: environment_items_error, renders: "'Couldn't read this' and its second line (mobile.state_read_failed, mobile.state_read_failed_body), from ReadFailureBlock: no answer, a 5xx, or a reply that cannot be read. Under them the exception's English, 'API error: HTTP 503 ...'"}
refused:   {tag: "proposed:state_environment_graph_list__refused", renders: "the owner's stop (a 423 whose detail.kind says so, notice.stop.text), or, from the node, a session that is not the owner's (a 403, auth.not_the_owner). Drawn today as the error block (gap refusal-drawn-as-failure)"}
```

Error and empty are drawn differently: since the list's failure is kept, a read
that fails draws `environment_items_error` and never the empty card. What is
still drawn as something else is declared in §2.2. The tags the screen has today
are `btn_environment_refresh`, `btn_add_item`, `btn_delete_item_<id>`,
`environment_items_error`, `environment_items_not_on_this_node`,
`enrichment_<key>` and `group_<group>`, each claimed in §2.1; `item_<id or
name>` on a source's rows, which the gate cannot read (§2.1, what the model
leaves out); and four that are never drawn (§5).

### 2.1 The screen as a function of its inputs (CSD/5)

```yaml csd:inputs
context: [mode]
local:
  # The add form is open, over the page (EnvironmentInfoScreenState.showAddDialog). What is in it is the csd5-draft fence
  # below.
  adding:        {type: bool}
  # The category the chips show (EnvironmentInfoScreenState.selectedCategory; null is All). A view over one answer: it
  # asks nothing and sends nothing.
  filter:        {type: enum, values: [all, want, need, have, can_borrow, can_barter]}
  # One source of the enrichment is open (SmartEnrichmentCard, `expanded`, open at first). It goes with the rows.
  source_open:   {type: bool, init: true, lives_while: enriched}
  # The last remove's outcome, drawn until the next refresh or the next remove.
  #   declined: the AI assistant answered no. Its refusals carry a sentence and no id (403 "Insufficient permissions.
  #     Requires ADMIN role or higher."), or the status word `denied` inside a 200 (memory_service.py, forget); the
  #     owner's stop (423) carries `detail.kind`.
  #   unknown: no answer, a 5xx, or a reply that cannot be read. It is not known whether the item was removed.
  remove_result: {type: enum, values: [none, declined, unknown]}
reads:
  # POST /v1/memory/query {scope: environment, limit: 100} (CIRISApiClient.queryEnvironmentItems), sent to the node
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
      # This item has notes.
      noted: {type: bool, facet: data}
      # This item is marked as made by the AI assistant (CC 3.4.14 R1, R2). No member of either host's answer
      # carries it today: a node stored through the route and one the AI assistant's own MEMORIZE wrote both say
      # `updated_by: system` (CIRISAgent persistence/models/graph.py:330; section 3 asks).
      generated: {type: bool, facet: data}
    where:
      # Only a 200 lists nodes (src/memory_api.rs, query_memory; routes/memory.py:369-438).
      - "items.answer = listed or not items.rows"
      # Notes and a marking are an item's: with no item, none.
      - "items.rows or (not items.noted and not items.generated)"
  # GET /v1/system/adapters/context-enrichment?refresh=true (CIRISApiClient.getContextEnrichment), asked only with an
  # AI assistant attached (EnvironmentInfoViewModel.loadAll): the route is the AI assistant's (CIRISAgent v3.0.13,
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
  - {id: filter, primitive: Choice, var: filter, present: "not adding"}
  # The number in each category's chip, counted on this device over the items listed: an em dash until the list is
  # read (L4).
  - {id: count, primitive: Metric, of: items, per: category, shown: listed}
  # The number beside the list's heading ("All Items (N)", "Need (N)").
  - {id: listed, primitive: Metric, of: items, shown: listed}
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
  - {id: item, primitive: ItemRow, of: items, per: item, present: has_rows}
  - {id: item_category, primitive: Chip, of: items, per: item, present: has_rows}
  - {id: item_quantity, primitive: FieldRow, of: items, per: item, present: has_rows}
  - {id: item_condition, primitive: FieldRow, of: items, per: item, present: has_rows}
  - {id: item_notes, primitive: FieldRow, of: items, per: item, present: "has_rows and items.noted"}
  # The AI mark (CC 3.4.14 R1, R2): the item's words are the AI assistant's. No chip, and never "Not AI", where the
  # item carries no marking.
  - {id: item_origin, primitive: Chip, of: items, per: item, present: "has_rows and items.generated"}
  # Sharing with the community is not built: one line says so (mobile.env_community_note), and no control stands for it.
  - {id: sharing_note, primitive: FieldRow}
  # What the last remove came to.
  - {id: remove_declined, primitive: FieldRow, present: "remove_result = declined"}
  - {id: remove_unknown, primitive: FieldRow, present: "remove_result = unknown"}
  # The item's name, and that it cannot be brought back.
  - id: remove_item
    primitive: ConfirmSheet
    while: can_remove
    shows: []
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
  - {id: source, primitive: ItemRow, of: enrichment, per: source, present: enriched}
  # What the source reported, drawn while the source is open.
  - {id: source_report, primitive: FieldRow, of: enrichment, per: source, present: "enriched and source_open"}
  # The cache's own counts (CacheStatsCard), drawn once the enrichment is read.
  - {id: cache_entries, primitive: Metric, of: enrichment, present: stats_in, shown: stats_in}
  - {id: cache_hits, primitive: Metric, of: enrichment, present: stats_in, shown: stats_in}
  - {id: cache_misses, primitive: Metric, of: enrichment, present: stats_in, shown: stats_in}
  - {id: cache_hit_rate, primitive: Metric, of: enrichment, present: stats_in, shown: stats_in}
  # The add form, over the page.
  - {id: add_form, primitive: CardShell, present: adding}
```

```yaml csd:acts
acts:
  # Not a press: the screen asks the list when it opens (CIRISApp.kt, Screen.EnvironmentInfo -> startPolling -> loadAll).
  - {id: entry, present: "items = idle", effect: [{ask: items}]}
  # Not a press: with an AI assistant attached, the enrichment is asked with the list, in the same load (loadAll).
  - {id: entry_enrichment, present: "mode = agent and enrichment = idle and items != idle", effect: [{ask: enrichment}]}
  - id: refresh
    present: "not adding"
    enabled: "items != pending and enrichment != pending"
    reason: mobile.common_loading
    effect: [{set: {remove_result: none}}, {ask: items}, {drop: [enrichment]}]
    was: btn_environment_refresh
  - {id: add_open, present: "mode = agent and not adding", effect: [{set: {adding: true}}], was: btn_add_item}
  - {id: add_close, present: adding, effect: [{set: {adding: false}}]}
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

**The add form is a draft.** The fence below is not checked by the gate, which
reads only the `id:`s it names. It holds the inside of the form: the name, the
category, the quantity, the condition and the notes, the one write, the two
outcome lines and the Add button.

*Why it is a draft.* Add is disabled until the name is typed and a category is
picked, and a disabled Action names the sentence that says why (L5). No string
of the English bundle says it. The key the fence names, `mobile.env_add_reason`,
does not exist yet; its English would be "Name the item and pick its category
first." The gate refuses a `reason:` the bundle does not hold, and this card
does not write `reason: null`.

*Whose the mismatch is.* The client's: the bundle lacks the string, and the
Kotlin draws none (gap `add-off-without-reason`).

*What moves it into the gated blocks.* Add the string to the bundle through the
translate lane. Then move the fence's `local:` and `writes:` into `csd:inputs`,
its `view:` into `csd:view` and its `acts:` into `csd:acts`, and run the gate.

```yaml csd5-draft
local:
  # What the person typed and picked. The dialog keeps them only while it is open (AddItemDialog, `remember`).
  name:       {type: text, lives_while: adding}
  # Nothing is picked at first. The category is a claim about the item (a need is not a have), and it is the
  # person's to make; the Kotlin starts at "have" (gap add-preselects).
  category:   {type: enum, values: [none, want, need, have, can_borrow, can_barter], lives_while: adding}
  # The item's condition, sent only when the person gives one; the Kotlin starts at "good".
  condition:  {type: enum, values: [none, new, good, fair, poor, broken], lives_while: adding}
  # The last add's outcome, drawn in the form until the next Add or until the form closes.
  #   declined: the AI assistant answered no, with a sentence and no id (403 "Insufficient permissions. Requires ADMIN
  #     role or higher."), with the framework's list of field errors (422), with the owner's stop (423, `detail.kind`),
  #     or with the status word `denied` inside a 200 (memory_service.py, memorize): nothing was stored.
  #   unknown: no answer, a 5xx, or a reply that cannot be read. It is not known whether the item was stored.
  add_result: {type: enum, values: [none, declined, unknown], lives_while: adding}
writes:
  # POST /v1/memory/store {node: {id, type: concept, scope: environment, attributes: {name, category, quantity,
  # condition, notes}}} (CIRISApiClient.createEnvironmentItem): the AI assistant's (CIRISAgent v3.0.13,
  # routes/memory.py:328, ADMIN), forwarded by the node. Signs no row, and a remove takes the node away again (it does
  # not recall what was done with it meanwhile), so one step.
  add: {via: {verb: POST, path: /v1/memory/store}, sends: [name, category, condition], row: null, confirm: false, observed_by: items}
view:
  - {id: name, primitive: Field, var: name, present: adding}
  - {id: category, primitive: Choice, var: category, present: adding}
  - {id: quantity, primitive: Field, untracked: true, present: adding}
  - {id: condition, primitive: Choice, var: condition, present: adding}
  - {id: notes, primitive: Field, untracked: true, present: adding}
  - {id: add_declined, primitive: FieldRow, present: "adding and add_result = declined"}
  - {id: add_unknown, primitive: FieldRow, present: "adding and add_result = unknown"}
acts:
  - id: add_submit
    present: adding
    enabled: "name != blank and category != none"
    reason: mobile.env_add_reason
    effect:
      - {set: {add_result: none}}
      - issue: add
        on_ok:      [{set: {adding: false}}, {ask: items}]
        on_refused: [{set: {add_result: declined}}]
        on_fail:    [{set: {add_result: unknown}}, {ask: items}]
```

*What the draft says.* Add sends the name, the category, the quantity, the
condition when one was picked, and the notes when there are any. It signs no row
and a remove takes the node away again, so it takes one step; a remove does not
recall what was done with the item meanwhile. The AI assistant's refusals
carry a sentence and no id, so the outcome is `declined`, drawn in the form as
one line in the person's language and not as the AI assistant's sentence. No
answer is `unknown`: it is not known whether the item was stored, and the list is
read again. After an add that was done the form closes and the list is read
again, so the new row is the one the node lists and not one built on this
device. The quantity sent is the one drawn: the Kotlin sends 1 for a blank one
(gap `blank-quantity-sent-as-one`).

**What the model leaves out.** Which rows a category hides: the model follows
one element of a collection, so the line a category with no item draws ("Nothing
in this category yet", a key the bundle does not hold) is prose here, and so is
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
- id: list-state-not-said
  card: 'the list is in exactly one state and says which (state_environment_graph_list, whose value is the state): idle before the first ask, loading in place of the rows while a read is out, then error, refused, empty or populated'
  code: 'no tag carries the list''s state: the spinner and the empty card have none, and a failure draws environment_items_error or environment_items_not_on_this_node; the spinner is drawn only while no rows are held, so on a refresh the old rows stay drawn until the new answer'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/EnvironmentInfoScreen.kt
  open_until: '"state_environment_graph_list"'
- id: refusal-drawn-as-failure
  card: 'a 423 whose detail.kind is the owner''s stop, and the node''s 403 for a session that is not the owner''s, are the list''s refused state, each drawn with its sentence (notice.stop.text, auth.not_the_owner)'
  code: 'queryEnvironmentItems throws on every status but 200 with the status alone in the message, and the view model keeps it as ReadFailure.of(e): a read that failed (environment_items_error), with "API error: HTTP 423 Locked" (English written in code) under it'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/EnvironmentInfoViewModel.kt
  open_while: 'itemsFailure = ReadFailure\.of\(e\)'
- id: empty-envelope-drawn-as-empty
  card: 'empty is a 200 whose data lists no item; a 200 with no data cannot be read and is error'
  code: 'queryEnvironmentItems turns a 200 with no data into an empty list, which the screen draws as "No items yet"'
  issue: 'CIRISClient#708'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'json\["data"\]\?\.jsonArray \?: JsonArray\(emptyList\(\)\)'
- id: counts-drawn-unread
  card: 'each category''s number and the heading''s number are drawn only when the list was read (stat_environment_graph_count, stat_environment_graph_listed; CSD/5 L4); otherwise an em dash'
  code: 'every chip draws categoryCounts[category] ?: 0 and the heading draws state.items.size in every state: "(0)" and "All Items (0)" before the first answer, while it is out, after a read that failed and after a refusal'
  issue: 'CIRISClient#708'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/EnvironmentInfoScreen.kt
  open_while: 'categoryCounts\[category\] \?: 0'
- id: refresh-off-without-reason
  card: 'Refresh, off while a read is out, draws the sentence that says so (mobile.common_loading; CSD/5 L5)'
  code: 'the button is disabled while isLoading or isRefreshing and draws no sentence'
  issue: 'CIRISClient#700'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/EnvironmentInfoScreen.kt
  open_while: 'enabled = !state\.isLoading && !state\.isRefreshing'
- id: loads-once-per-process
  card: 'the list is asked each time the screen opens (the entry act, items = idle)'
  code: 'the view model lives as long as the app and startPolling loads only the first time, so every later opening draws the answer of the first, however old, until the person presses Refresh'
  issue: 'CIRISClient#701'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/EnvironmentInfoViewModel.kt
  open_while: 'Data load already started, skipping'
- id: unsent-attributes-made-up
  card: 'a node of the scope that carries none of the five categories is not an item; an item''s quantity, condition and notes are drawn as the node sent them, and one it did not send is drawn as not sent'
  code: 'EnvironmentGraphNodeData fills a missing category with "have", a missing condition with "good", a missing quantity with 1 and a missing name with the node''s id, so every node of the scope is drawn as a thing the circle has, the AI assistant''s identity mappings (user_identity:<kind>:<value>, an e-mail address or an account id as the name) among them, each with a delete'
  issue: 'CIRISClient#691'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClientProtocol.kt
  open_while: 'attributes\["category"\]\?\.toString\(\) \?: "have"'
- id: empty-says-tap-plus
  card: 'empty says that this device lists no item, in words that name no control the page does not draw; a category with no item says that of the category'
  code: 'mobile.env_no_items ("No items yet. Tap + to add your first item.") is drawn for an empty list, where a bare node draws no +, and for a category with no item while others have some'
  issue: 'CIRISClient#708'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/EnvironmentInfoScreen.kt
  open_while: 'localizedString\("mobile\.env_no_items"\)'
- id: share-switch-made-up
  card: 'sharing with the community is not built: one line says so (txt_environment_graph_sharing_note) and no control stands for it'
  code: 'each item draws a disabled switch that is always off (communityShared is false in code, and no member of the answer carries it), with no sentence'
  issue: 'CIRISClient#708'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/EnvironmentInfoScreen.kt
  open_while: 'checked = item\.communityShared'
- id: writes-splice-the-list
  card: 'after an add or a remove the list is read again, so a row is drawn or taken away because the node lists it or no longer does; a 200 whose data.status is denied is a refusal'
  code: 'createEnvironmentItem and deleteEnvironmentItem read the status code alone, and the view model splices the list on this device: a store the AI assistant denied adds a row it does not hold, a denied delete takes away a row it still holds, and neither reads the list again'
  issue: 'CIRISClient#708'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/EnvironmentInfoViewModel.kt
  open_while: 'items = it\.items \+ newItem|it\.items\.filter \{ item -> item\.id != nodeId \}'
- id: remove-outcomes-collapsed
  card: 'a remove the AI assistant declined and one that got no answer are two lines (txt_environment_graph_remove_declined, txt_environment_graph_remove_unknown), each in the person''s language; the earlier line goes when the next remove starts'
  code: 'deleteEnvironmentItem returns false for every status but 200 and for no answer alike; the view model then draws one English sentence written in code ("Failed to delete item", or the same with the exception''s message), in a card with no tag, and keeps it until the next refresh'
  issue: 'CIRISClient#708'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/EnvironmentInfoViewModel.kt
  open_while: 'error = "Failed to delete item"'
- id: remove-sheet-untagged
  card: 'the remove''s sheet is sheet_environment_graph_remove_item, with __confirm and __cancel; it names the item and says it cannot be brought back'
  code: 'an AlertDialog with no tag, whose text asks whether to delete the item and says nothing of there being no way back'
  issue: 'CIRISClient#708'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/EnvironmentInfoScreen.kt
  open_until: 'sheet_environment_graph_remove_item'
- id: rows-untagged
  card: 'an item is row_environment_graph_item.<item>, with chip_environment_graph_item_category, txt_environment_graph_item_quantity, txt_environment_graph_item_condition and txt_environment_graph_item_notes, and its remove is btn_environment_graph_remove.<item>'
  code: 'ItemCard registers no tag but the delete''s btn_delete_item_<id>, so a flow cannot find an item of the circle (the item_<id> this card''s earlier sketch of a flow counted are the enrichment''s rows)'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/EnvironmentInfoScreen.kt
  open_until: '(?s)\A(?=.*row_environment_graph_item)(?=.*chip_environment_graph_item_category)(?=.*txt_environment_graph_item_quantity)(?=.*txt_environment_graph_item_condition)(?=.*txt_environment_graph_item_notes)(?=.*btn_environment_graph_remove)'
- id: filter-untagged
  card: 'the chips are opt_environment_graph_filter.<option> and their numbers stat_environment_graph_count.<category>; the heading''s number is stat_environment_graph_listed'
  code: 'CategoryFilterChips and the heading register no tag, so a flow cannot pick a category or read a count'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/EnvironmentInfoScreen.kt
  open_until: '(?s)\A(?=.*opt_environment_graph_filter)(?=.*stat_environment_graph_count)(?=.*stat_environment_graph_listed)'
- id: enrichment-failure-silent
  card: 'with an AI assistant attached, the enrichment says its state (state_environment_graph_enrichment): loading, error, refused, empty or populated; a read that failed is never drawn as a source list with nothing in it'
  code: 'loadAll catches a failed or refused enrichment read and keeps an empty map and no stats (the catch only logs), so a failure, the owner''s stop and an answer with no source all draw nothing, and no tag says which'
  issue: 'CIRISClient#708'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/EnvironmentInfoViewModel.kt
  open_while: '(?s)Failed to load context enrichment.{0,120}?Pair\(emptyMap<String, Any>\(\), null\)'
- id: refresh-keeps-old-sources
  card: 'a refresh asks the enrichment again (the refresh act drops its answer), and the block says loading while the read is out (state_environment_graph_enrichment); the last answer''s sources and cache counts are not drawn as this one''s'
  code: 'refresh keeps contextEnrichment and cacheStats until loadAll answers, so the last answer''s sources and counts stay drawn, untagged, while the new read is out'
  issue: 'CIRISClient#708'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/EnvironmentInfoScreen.kt
  open_until: '"state_environment_graph_enrichment"'
- id: enrichment-untagged
  card: 'a source is row_environment_graph_source.<source> with txt_environment_graph_source_report, its header btn_environment_graph_source_toggle.<source>, a group''s header btn_environment_graph_group_toggle.<group>, and the cache''s counts stat_environment_graph_cache_entries, _cache_hits, _cache_misses and _cache_hit_rate'
  code: 'a source''s header is enrichment_<key> and a group''s is group_<group>; the cards, the reports and the cache''s counts carry no tag'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/EnvironmentInfoScreen.kt
  open_until: '(?s)\A(?=.*row_environment_graph_source)(?=.*stat_environment_graph_cache_entries)'
- id: enrichment-words-built-in-code
  card: 'a source''s title and summary, and its header''s open and close labels, are in the person''s language; what a source reported is drawn as its words, never as raw JSON'
  code: 'getEnrichmentTitle and parseEnrichmentData build English in code ("Home Assistant", "Music Players", "(3 items)", "[v] Success", "4 fields", "JSON data"), the open and close labels are "Collapse" and "Expand", a report the parser cannot read is drawn as raw JSON, and a row''s id is drawn raw when it is opened'
  issue: 'CIRISClient#708'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/EnvironmentInfoScreen.kt
  open_while: '"JSON data"|"\[v\] Success"|-> "Home Assistant"'
- id: add-form-untagged
  card: 'the form is card_environment_graph_add_form, its close btn_environment_graph_add_close, and the + that opens it btn_environment_graph_add_open; its fields, choices, outcome lines and Add carry the tags the draft fence derives'
  code: 'the + is btn_add_item and AddItemDialog registers no tag at all'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/EnvironmentInfoScreen.kt
  open_until: '(?s)\A(?=.*card_environment_graph_add_form)(?=.*btn_environment_graph_add_close)'
- id: add-off-without-reason
  card: 'Add, disabled until the name is typed and a category picked, draws the sentence that says so (mobile.env_add_reason, a key the bundle does not hold yet; CSD/5 L5)'
  code: 'the button is disabled while the name is blank, with no sentence, and a category is always picked (gap add-preselects)'
  issue: 'CIRISClient#708'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/EnvironmentInfoScreen.kt
  open_until: 'env_add_reason'
- id: add-preselects
  card: 'nothing is picked at first in the form: the category and the condition are the person''s to give'
  code: 'AddItemDialog starts at the category "have" and the condition "good", so an item added without a look at either is filed as a thing the circle has, in good condition'
  issue: 'CIRISClient#708'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/EnvironmentInfoScreen.kt
  open_while: 'mutableStateOf\("have"\)|mutableStateOf\("good"\)'
- id: add-outcomes-collapsed
  card: 'a store the AI assistant declined and one that got no answer are two lines in the form, each in the person''s language; after no answer the list is read again'
  code: 'createItem draws "Failed to create item: <message>" (English written in code, with the exception''s text) on the page behind the form, which stays open over it, for a refusal and for no answer alike, and reads nothing again'
  issue: 'CIRISClient#708'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/EnvironmentInfoViewModel.kt
  open_while: 'error = "Failed to create item: \$\{e\.message\}"'
- id: blank-quantity-sent-as-one
  card: 'the quantity sent is the quantity drawn'
  code: 'a blank or unreadable quantity is sent as 1'
  issue: 'CIRISClient#708'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/EnvironmentInfoScreen.kt
  open_while: 'quantity\.toIntOrNull\(\) \?: 1'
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
| the items | `POST /v1/memory/query` `{scope: "environment", limit: 100}` | CIRISServer `src/memory_api.rs` (`write_without_brain`, `query_memory`) with no AI assistant folded · CIRISAgent `routes/memory.py:369` with one | **live on both.** The node serves it behind its operator gate: its own host, or the owner's session (`src/auth/operator_gate.rs`, `require_operator`). Folded, the AI assistant answers any session, and shows an OBSERVER only the nodes it created or took part in. A node on PostgreSQL reads its graph too (`Graph::of`; the file's header: "0.5 answered 503 on postgres") |
| **add an item** | `POST /v1/memory/store` | CIRISAgent `routes/memory.py:328` (ADMIN) | **the AI assistant's.** A bare node answers `501 memory.write_not_on_node`, and the screen does not offer it there. A store that failed is a 200 whose `data.status` is `denied` (`services/graph/memory_service.py:91`) |
| **remove an item** | `DELETE /v1/memory/{node_id}?scope=environment` | CIRISAgent `routes/memory.py:441` (ADMIN) | **the AI assistant's,** as for add. It deletes the node and its edges, and nothing restores it; a delete that failed is a 200 with `status: denied` (`memory_service.py:235`) |
| context enrichment | `GET /v1/system/adapters/context-enrichment?refresh=true` | CIRISAgent `routes/system/adapters.py:758` (any session) | **the AI assistant's,** asked only with one attached (`EnvironmentInfoViewModel.loadAll`); a bare node has no such route. `refresh=true` runs every enrichment tool again before it answers (§6, question 2) |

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
fails is now a gap of the client's (`enrichment-failure-silent`), not an ask.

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

What a flow drives today, by the tags the build draws (the derived tags of §2.1
are not built; §2.2 lists them):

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

*Cannot yet assert:* which state the list or the enrichment is in, the chips,
their counts, which category is picked, an item's fields, the remove's sheet,
the add form, or what a write came to. None of them is tagged (§2.2).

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
centrally) and run through the case proxy: the 423 and the 403 for the list, the
200 with `status: denied` for a remove, and no answer. None runs today: no flow
drives this card.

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
  `environment_items_error` / `_not_on_this_node`, never an empty list. A 200
  with no data still is (gap `empty-envelope-drawn-as-empty`).
- *The Postgres 503.* Gone: a v62 node reads its Postgres graph.

**Still open** (each a gap of §2.2)
- **A denied write looks done.** CIRISAgent answers `POST /v1/memory/store` and
  `DELETE /v1/memory/{id}` with HTTP 200 and `{data: {status: "denied"}}` when
  the write fails (`memory_service.py:91`, `:235`); the client adds or takes
  away the row on this device (`writes-splice-the-list`). Needs the client to
  read `data.status` and the AI assistant to use a status code (§3).
- `communityShared` is hard-coded `false` with no wire member behind it
  (`share-switch-made-up`); `?refresh=true` runs every enrichment tool on each
  load (§6, question 2).
- The AI assistant's identity mappings are drawn as things the circle has
  (`unsent-attributes-made-up`, §6 question 1).

**Stage:** building → building.
