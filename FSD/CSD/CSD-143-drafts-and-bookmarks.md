# CSD-143 — Notes, drafts and bookmarks (private until the owner shares one wider)

**CSD**: CSD-143 · **Standard**: CSD/3 (`CSD.md`); a CSD5 draft in §2.1, walked by `check_csd5_drafts.py` · **Origin**: the owner's request (2026-11-10) to fill the card set with the NodeCore and Registry screens
**Reads with**: CSD-008 (Notes to self: the notes that exist today, a different object, §1), CSD-135 (Feeds: the Local feed lists these), CSD-136 / CSD-137 (what a draft may become), CSD-142 (Observations), CSD-149 (the shell, which places this page)
**Sources read**: first written against CIRISNodeCore `feat-scale-model-v0.7-fountain` @ `93b94e0` (`src/ingest.rs:520-610`, `:678-735`, `:2780-2862`) and CIRISServer `origin/main` @ `7af5d4eb` (2026-11-09). Re-read on 2026-12-22 against CIRISServer v0.7.5 (`d8beb4f`), CIRISAgent 3.0.13, CIRISConstitution at this repo's pin (`6fb9daef`), CIRISNodeCore `main` @ `6d6a4ac` (2026-12-08; `src/ingest.rs`, `src/compose.rs` and `src/python.rs` are byte-identical there and at `93b94e0`, so the lines cited below read the same at both) and this repo's `client/`. CIRISServer v0.7.5 does not depend on NodeCore, so no server lockfile names a NodeCore revision
**Flow**: unwritten. No route serves local items or promotion, and no screen exists

```yaml csd:stage
stage: sketched
owner: CIRISClient
```

## 1. Mission (why)

**A person keeps drafts, bookmarks and private observations that only they can
see, and can share one with a wider circle as a deliberate act, seeing exactly
where it goes before it leaves.**

Falsifiable:

* **Private by construction.** NodeCore writes every local item at
  `cohort_scope: self` regardless of input (`build_local_payload`,
  `src/ingest.rs:716`: `"cohort_scope": "self", // local_data is always
  owner-private`); CC 3.3.13 says the same of `local_data` ("User-private;
  always `cohort_scope: self`"). The card offers no scope picker when saving.
* **Sharing is one act, confirmed.** Promotion is "an explicit user action via
  `promote_payload`" (`ingest.rs:554-557`) that writes a new Contribution at the
  wider scope citing the same `content_sha256`, without re-uploading the body
  (`ingest.rs:2780-2800`). CC 4.4.3.14 writes it as a `supersedes` that widens
  `cohort_scope`, and CC's table confirms a widening supersede
  (`transitions.json`: `supersede`, `widens.when: by_scope_change`,
  `confirm.when: if_widens`, CC 4.4.3.14). The card sends it only from a
  ConfirmSheet that names the circle (law L6). A `promote_hint` saved on the
  item only shows a "Ready to share" mark; it shares nothing
  (`ingest.rs:554-559`).
* **The private item stays.** CC 4.4.3.14: "The widening is a placement in the
  wider audience and never a competing successor: the narrower row stays live
  in its own audience." So after a share the private row is still in this list,
  marked "Shared with Neighbours", and the card never says the shared item
  replaced it. (This card first said the shared item replaces the private one in
  the list; the model wins in the card.) NodeCore lists it the same way:
  `compose_local_feed` keeps every `self` row (`src/compose.rs:1144-1171`).
* **Sharing never narrows or stays put.** `promote_payload` accepts any of
  seven scopes, `self` included, and does not check that the target is wider
  than the source (`ingest.rs:2809-2813`, `is_promotable_scope` only,
  `:2843-2848`). The card offers only circles wider than the item's own, and
  says why the others are absent.

**Notes are CSD-008's, and they are a different object.** The notes a person
writes today are CIRISServer self-room rows: `POST /v1/notes` writes a
`chat:*` row in the self room and `GET /v1/notes` reads them (CIRISServer v0.7.5
`src/communities.rs:1484`, `:1519`, mounted at `:1811-1812`; CSD-008 §1).
NodeCore's `local_data` with `local_kind: notes` is a separate Contribution kind
that nothing writes yet. Two objects called "note" is a finding (§6). Until it
is settled this card leaves notes to CSD-008 and covers the three kinds CSD-008
does not: `draft`, `bookmark` and `observation` (`LocalKind`,
`ingest.rs:572-582`).

## 2. Surface (what)

No `csd:surface` block yet (CSD-108's precedent). The first author proposed Just
me › Files, beside CSD-007, as one list filtered by kind. That is the grid of
circles, which the app now draws only in test mode (CIRISClient#547); the
destinations shell has one Files (CSD-149 §2.2), and CSD-135 proposes its feeds
page there. This card proposes the same: the list under Files, beside the
person's own files. The page reads no circle from the shell, so it is the same
page wherever it is placed. Placement is open (§6, question 1).

```yaml
# csd:surface once the screen is declared in CIRISApp.kt
surface: drafts
screen: Drafts
```

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:local_kind
    use: display-only
    type: "enum[notes,draft,bookmark,observation]"
    example: "draft"
    renders: "a kind chip on each row: Draft · Bookmark · Observation. A `notes` item, if one arrives, is listed with 'Note (not the Notes in Chats)' until §6 is settled"
    tag: "proposed:chip_drafts_kind.<contribution_id>"
  - ceg: x_private:local_title
    use: display-only
    type: string
    example: "Einstein research notes"
    renders: "the row's title (`title`, optional); none: the first line of the body, marked as such"
    tag: "proposed:txt_drafts_title.<contribution_id>"
  - ceg: x_private:local_tags
    use: display-only
    type: "list[string]"
    example: ["physics", "to-share"]
    renders: "the owner's tags on the row. NodeCore says they are 'not surfaced in any federation directory until promoted' (ingest.rs:550-551); the share form says so when the item has tags, since they go with it"
    tag: "proposed:txt_drafts_tags.<contribution_id>"
  - ceg: x_private:local_created_at
    use: display-only
    type: timestamp
    example: "2026-11-02T20:14:00Z"
    renders: "'Written 2 Nov'"
    tag: "proposed:txt_drafts_written.<contribution_id>"
  - ceg: x_private:promote_hint
    use: display-only
    type: string
    example: "community · encyclopedia_article"
    renders: "'Ready to share', from `promote_hint{target_scope, target_sub_kind}`. A mark only; nothing has been shared, and the share form does not preselect the hint's circle"
    tag: "proposed:chip_drafts_ready.<contribution_id>"
  - ceg: x_private:shared_scope
    use: display-only
    type: "enum[family,community,affiliations,federation]"
    example: "community"
    renders: "'Shared with Neighbours' on a private row a wider row supersedes. The private row stays in the list (CC 4.4.3.14); no read carries this mark today (section 3)"
    tag: "proposed:txt_drafts_shared_with.<contribution_id>"
  - ceg: x_private:promote_target_scope
    use: emit
    type: "enum[family,community,affiliations,federation]"
    example: "community"
    renders: "the share form's circle picker: the registry's circles (`context.circle`) wider than `self`, none picked when it opens, with a line saying why Just me is not offered. CC 2.1's `cohort_scope` also has `species` and `biosphere`, which no circle of the registry names, so neither is offered; nor is NodeCore's `planet`, which CC 3.1.9.7 says is not `biosphere` (§6, question 4)"
    tag: "proposed:opt_drafts_target.<circle>"
  - ceg: x_private:promote_target_sub_kind
    use: emit
    type: "enum[local_data,encyclopedia_article,news_article,chat_message,blog_post]"
    example: "encyclopedia_article"
    renders: "'Share as': not drawn yet. Offered only for kinds whose required fields the item carries (below), and no kind's do today; the item is shared as it is. NodeCore also accepts `accord_data` (`is_promotable_sub_kind`, ingest.rs:2852-2862), which a group cosigns under its protocol (CC 3.3.13), so it is not listed"
    tag: "proposed:opt_drafts_share_as.<sub_kind>"
  - ceg: x_private:promotion
    use: emit
    type: unconfirmed
    example: "promote 01HX… to community"
    renders: "the ConfirmSheet: 'Share \"Einstein research notes\" with Neighbours. Everyone in Neighbours will be able to read it. It stays in your list, marked as shared.' and Share / Cancel"
    tag: "proposed:sheet_drafts_share__confirm"
```

**Morphing does not yet produce the target kind.** `promote_payload` copies the
prior payload, sets `sub_kind`, `cohort_scope` and `supersedes_payload`, and
strips `promote_hint` (`ingest.rs:2807-2836`). The `source` object stays the
local item's. So a draft "promoted" to `news_article` has no `headline`,
`publisher` or `published_at`, and one promoted to `encyclopedia_article` has no
`project` or `revision_id`, all of which those kinds require. The same holds for
`blog_post`, whose builder refuses an empty `platform`, `blog_id`,
`author_handle` or `post_title` (`build_blog_payload`, `ingest.rs:1756-1779`),
none of which a local item's source carries. The card therefore offers no
"Share as" until NodeCore rebuilds the source for the target kind, or the card
collects the missing fields and NodeCore accepts them (§6, question 3). That is
the first ask below. Every field here is `x_private:` (CSD-135 §2's finding).

```yaml csd:states
populated: {tag: "proposed:state_drafts_items__populated", renders: "the owner's local items, in the order the node sent them, with kind, Ready and Shared marks"}
empty:     {tag: "proposed:state_drafts_items__empty", renders: "'No drafts, bookmarks or observations yet. They stay on your own devices until you share one.' Only on an answered empty list"}
loading:   {tag: "proposed:state_drafts_items__loading", renders: "the frame with a progress affordance and no sentence"}
error:     {tag: "proposed:state_drafts_items__error", renders: "'Could not read your drafts'. Drawn only when no answer arrived or it could not be read, never as the empty sentence. A refused share is drawn on the share form by the reason id this device sent, and the item stays private. No server sends one yet; NodeCore's own `UnknownPromotionScope` (ingest.rs:2809-2813) is not one this form can provoke, since every circle it offers is one NodeCore accepts"}
refused:   {tag: "proposed:state_drafts_items__refused", renders: "the sentence for the reason id this device sent, never the empty sentence"}
not_on_this_node: {tag: "proposed:state_drafts_items__not_on_this_node", renders: "'This device doesn't keep drafts yet.' A 404 with no reason id, which is every node today (section 3); never the empty sentence"}
```

### 2.1 The page as a function of its inputs (a CSD5 draft)

This section writes the page as the three CSD/5 blocks of `FSD/CSD5.md`: what
the page reads, what it draws in each state, and what a person can do there.
Nothing in `client/` draws this card (the code gap `drafts-screen-not-built`
below; no Kotlin file names a local item, a draft, a bookmark or a promotion),
so it cannot be gated. The blocks are under draft fences and
`packaging/check_csd5_drafts.py` walks them, held to the laws a gated card is
held to. A draft has no TLA+ module and no cases. The blocks move into gated
fences when a screen is built and its Kotlin file is named in the view. CSD-008,
the Notes to self that are built, is a different screen and object (§1); this
draft declares none of its instances.

**What was read, and what was not.** Everything here was read from source, at
the versions in the header. Nothing was observed on a running node, and no node
of any version serves a local item to observe.

* **One read, the list.** `items` is the owner's own local items: NodeCore's
  `compose_local_feed` (`compose.rs:1144`, Python `local_feed`,
  `python.rs:340`), which keeps the owner's `external_content` rows at `self`.
  Its answers, as CSD-135 reads a feed: `listed`, maybe none; `refused`, by its
  reason id; `not_served`, a 404 with no reason id. No server serves it
  (section 3), so every node answers `not_served` today and the block draws
  `not_on_this_node`. The value is backed by the code gap and leaves the model
  when a server serves the route.
* **What a row draws, and what the read must carry for it.** `kind` (the
  item's `local_kind`), `title` (its title, or the first line of its body
  marked as such), `written`, `tags` where it has any, `ready` where it carries
  a `promote_hint`, and `shared_with` where a wider row supersedes it (§1). The
  card rules each of these. NodeCore's composed entry carries only
  `contribution_id`, `author_id`, `sub_kind`, `cohort_scope`, `entity_key_id`,
  `content_sha256` and `display_label` (`ExternalContentEntry`,
  `compose.rs:1113-1124`; `external_content_entry_from`, `:1255-1290`), so it
  carries no `local_kind`, tags, `created_at`, `promote_hint`, body line or
  shared mark. The draft reads them from `items` as the card rules; what a
  served list will carry is NodeCore's to settle (section 6, asks).
* **Share.** `share_open` on a row opens the share form for that item:
  `target`, a Choice of the circles wider than `self` with none picked
  (`picked` turns true on the person's pick, so nothing is preselected,
  including the hint's circle), `target_why` saying why Just me is not
  offered, and `tags_go` where the item has tags. `share_review` opens the
  ConfirmSheet `share` once a circle is picked; its confirm issues the write.
  `share_cancel` closes the form.
* **The write's row.** `share` is a `supersede` of the local item at the
  picked circle (CC 4.4.3.14), `entered_at: self` (a list of the person's own
  items, which reads no circle). The `target` local's values are all circles of
  the registry, as a picked scope must be. CC's cell for a supersede widens by
  scope change and confirms if it widens, and every circle offered is wider
  than the item's `self`, so the share is confirmed at every placement: one
  write, `confirm: true`. There is no `_own` placement to split off as CSD-122
  does, because the form never offers the item's own scope. The gate does not
  yet read a supersede's placement: it reads the cell's boolean until a card can
  say the scope of the row it replaces (`FSD/CSD5.md` §4, "Not yet held by the
  gate"), so `scope: target` and `entered_at: self` are the card's claim, and
  here the boolean and the placement agree. **The family is
  provisional.** `encyclopedia:*` is CC 8.1.5's worked example of exactly this
  act (a `local_data` note at `self`, written `encyclopedia:draft:notes`, widened
  by `supersedes` to `encyclopedia:article:notes`). No CC rule names the family
  of a `local_data` row that keeps its kind, or of a bookmark or an observation
  (§6, question 2). Every content family CC 3.3.11 catalogues (`news:*`,
  `encyclopedia:*`, `chat:*`, `blog:*`) has the same `supersede` cell, so the
  confirm does not hang on which one CC names.
* **What the share's answer says.** `said` is `shared` when the node took it
  (the form closes and the list is read again, to draw the Shared mark),
  `refused` with the reason id it sent (drawn on the form, which stays open,
  and the item stays private: §2's error state), `failed` on no answer (the form
  closes and the list is read again, since the share may or may not have been
  written).
* **No retry, no refresh.** The card rules neither. A list that could not be
  read, was refused, is not served or is empty leaves nothing to press, and the
  way back is the shell's (CSD-149). `terminal:` says so.
* **The `where:` lines are the read's own consistency** (a value of an item is
  at rest where there is no item to have it), and none is a claim about a
  server: no server serves the read.

```yaml csd:code_gaps
- id: drafts-screen-not-built
  card: 'a list of the owner''s own drafts, bookmarks and observations, each with its kind, title, when it was written, its tags, a Ready to share mark and a Shared with mark (the draft''s read `items`), and Share, which widens one item to a circle the person picks, from a ConfirmSheet (the draft''s write `share`)'
  code: 'no screen draws this card, no client call lists local items and none shares one: CIRISApp.kt declares no screen for it, the route map has no such route, and no server serves one (CIRISServer v0.7.5 does not link NodeCore, Cargo.toml:123; NodeCore exports local_feed to Python, src/python.rs:340, and neither build_local_payload nor promote_payload). So the read `items` is `via: none` and carries `kind = not_served`, and the write `share` has no `via:`'
  issue: 'CIRISClient#737'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_drafts_items'
  blocked_on: 'CIRISServer: NodeCore folds in at Server 1.0 (Cargo.toml, the ciris-node-core line), then routes to list local items and to share one; CIRISNodeCore: a list that carries what a row draws (section 3); then a screen here'
```

```yaml csd5-draft:inputs
local:
  # The share form is open on one item.
  sharing: {type: bool, lives_while: has_rows}
  # The circle the item is shared with: the registry's circles (`context.circle`) wider than `self`. CC 2.1's
  # `cohort_scope` also has `species` and `biosphere`; no circle of the registry names them, so they are not offered
  # (section 6, question 4).
  target:  {type: enum, values: [family, community, affiliations, federation], lives_while: sharing}
  # The person has picked a circle. The form opens with none picked: nothing is preselected, the hint's circle
  # included.
  picked:  {type: bool, lives_while: sharing}
  # What the last share came to; a refusal by the reason id the node sent.
  said:    {type: enum, values: [none, shared, refused, failed], keyed_on: reason_id}
reads:
  # The owner's own local items: NodeCore's `compose_local_feed` (src/compose.rs:1144; Python `local_feed`,
  # src/python.rs:340), the owner's `external_content` rows at `self`. No server serves it and no client call makes
  # it (section 3). Answers: `listed`, maybe none; `refused`, by its reason id (the `{error, reason_id, detail}`
  # envelope CIRISServer's routes use, v0.7.5 src/accord_invoke.rs:91-95); `not_served`, a 404 with no reason id,
  # which every node answers today.
  items:
    via: none
    gap: drafts-screen-not-built
    of: []
    carries:
      kind:   {type: enum, values: [listed, refused, not_served], keyed_on: reason_id}
      # At least one item is in the list.
      any:    {type: bool, facet: data}
      # This item has tags (ingest.rs:550-553).
      tagged: {type: bool, facet: data}
      # This item carries a `promote_hint` (ingest.rs:554-559).
      ready:  {type: bool, facet: data}
      # A wider row supersedes this item (CC 4.4.3.14). No NodeCore function says so today (section 3).
      shared: {type: bool, facet: data}
    where:
      - "items.kind = listed or not items.any"
      # An item's tags and marks are an item's: with no item, none is set.
      - "items.any or (not items.tagged and not items.ready and not items.shared)"
writes:
  # A `supersede` of the local item at the picked circle (CC 4.4.3.14). The family is PROVISIONAL: `encyclopedia:*`
  # is CC 8.1.5's worked example of this act, and no CC rule names the family of a `local_data` row that keeps its
  # kind (section 6, question 2). Every content family of CC 3.3.11 has the same `supersede` cell (widens
  # by_scope_change, confirm if_widens, CC 4.4.3.14), and every circle `target` offers is wider than the item's
  # `self`, so `confirm: true` holds whichever family CC names.
  share: {sends: [target], row: {family: "encyclopedia:*", verb: supersede, scope: target}, entered_at: self, confirm: true, observed_by: items}
defs:
  listed:   "items = ok and items.kind = listed"
  has_rows: "listed and items.any"
# The card rules no retry and no refresh: a list with no row leaves nothing to press, and the way on is the shell's.
terminal: "items in [ok, failed] and not has_rows"
terminal_why: "CSD-143 section 2.1, No retry, no refresh: the card rules neither, so a list that could not be read, was refused, is not served or is empty leaves nothing to press; the way back is the shell's (CSD-149)"
```

```yaml csd5-draft:view
flow: drafts
kotlin: []
instances:
  - {id: page, primitive: CardShell}
  - id: items
    primitive: StateBlock
    of: items
    states:
      idle:             "items = idle"
      loading:          "items = pending"
      error:            "items = failed"
      refused:          "items = ok and items.kind = refused"
      not_on_this_node: "items = ok and items.kind = not_served"
      empty:            "listed and not items.any"
      populated:        has_rows
  - {id: item, primitive: ItemRow, of: items, per: item, present: has_rows}
  # Draft · Bookmark · Observation; a `notes` item as "Note (not the Notes in Chats)".
  - {id: kind, primitive: Chip, of: items, per: item, present: has_rows}
  # The title, or the first line of the body marked as such.
  - {id: title, primitive: FieldRow, of: items, per: item, present: has_rows}
  # "Written 2 Nov".
  - {id: written, primitive: FieldRow, of: items, per: item, present: has_rows}
  - {id: tags, primitive: FieldRow, of: items, per: item, present: "has_rows and items.tagged"}
  # "Ready to share": a mark only.
  - {id: ready, primitive: Chip, of: items, per: item, present: "has_rows and items.ready"}
  # "Shared with Neighbours": the private row stays in the list (CC 4.4.3.14).
  - {id: shared_with, primitive: FieldRow, of: items, per: item, present: "has_rows and items.shared"}
  # The share form, on the item it was opened on.
  - {id: target, primitive: Choice, var: target, present: sharing, on_change: [{set: {picked: true}}]}
  # "Only circles wider than Just me: it is already private to you."
  - {id: target_why, primitive: FieldRow, present: sharing}
  # "Its tags go with it."
  - {id: tags_go, primitive: FieldRow, of: items, present: "sharing and items.tagged"}
  # The refusal, by its reason id, on the form; the item stays private.
  - {id: refusal, primitive: FieldRow, present: "sharing and said = refused"}
  - id: share
    primitive: ConfirmSheet
    while: "sharing and picked"
    shows: [target]
    confirm:
      - issue: share
        on_ok:      [{set: {said: shared, sharing: false}}, {ask: items}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed, sharing: false}}, {ask: items}]
  # What the last share came to.
  - {id: share_taken, primitive: FieldRow, present: "said = shared"}
  - {id: write_unknown, primitive: FieldRow, present: "said = failed"}
```

```yaml csd5-draft:acts
acts:
  # The page asks on its own when it is opened. The model writes that as a press; it is not a control.
  - {id: load, present: "items = idle", effect: [{ask: items}]}
  # Share, on a row: opens the share form for that item, with no circle picked.
  - {id: share_open, per: item, present: "has_rows and not sharing", effect: [{set: {sharing: true, picked: false, said: none}}]}
  - {id: share_cancel, present: sharing, effect: [{set: {sharing: false, said: none}}]}
  - {id: share_review, present: "sharing and picked", effect: [{open: share}]}
```

### 2.2 What the walked blocks leave out

* **"Share as".** The morph a promotion may carry (CC 4.4.3.14: "optionally
  morph `sub_kind`") is not drawn: no target kind's required fields are carried
  by a local item (section 2), and the card collects none. The draft shares the
  item as it is. Whether an item may be shared as it is at all is CC's open
  question (§6, question 3).
* **Saving, editing and deleting an item.** The card rules none of them; it
  covers the list and Share. NodeCore's `ingest_local_data`
  (`ingest.rs:3353`) writes an item, and nothing serves it.
* **Sharing an item again.** A shared private row stays live (§1), and the
  draft offers Share on it as on any row. The card does not say whether the
  form should then offer only circles wider than the widest it was shared
  with; the model holds one item and does not tell them apart.
* **Where a shared item is seen.** The wider row is listed by CSD-135's
  Community or Global feed, not here.
* **More than one item, the order of the list, wording and layout.** The model
  checks one item (`per:` instances are checked for one). The rows are drawn in
  the order the node sent them; the card names no order of its own.

## 3. Contracts (who)

**There is no route.** CIRISServer v0.7.5 does not link NodeCore (`Cargo.toml:123`:
"ciris-node-core — folds in at Server 1.0"), and none of the routes in its
`python/ciris_server/routes.tsv` lists, saves or shares a local item. A path the
node does not serve goes on to the node's AI assistant where one is loaded
(`src/compose.rs:1612-1626`, "THE BRAIN FALLBACK"); the assistant hands a path
it does not serve back to the node (CIRISAgent 3.0.13
`ciris_engine/logic/adapters/api/routes/node_proxy.py:223`, `forward_to_node`),
and the node, finding its own forwarding header on it, answers 404 "no such
route on this node or its brain" (`src/proxy.rs:127-128`). A node with no AI
assistant mounts no fallback (`src/compose.rs:1626`) and answers a 404 with no
body. Neither carries a reason id, so the draft reads both as `not_served`
(CSD-135 §3 reads the same path the same way). CIRISAgent 3.0.13 has no route
for a local item.

| value | endpoint | owner | state |
|---|---|---|---|
| the owner's local items | no route; NodeCore library function `compose_local_feed` (`src/compose.rs:1144`, Python `local_feed`, `python.rs:340`) lists the owner's `self` items | CIRISNodeCore; CIRISServer folds NodeCore at Server 1.0 | **missing.** Its entry (`ExternalContentEntry`, `compose.rs:1113-1124`) carries no `local_kind`, tags, `created_at`, `promote_hint` or shared mark, which a row draws |
| save an item | no route; `build_local_payload` (`src/ingest.rs:678`), `ingest_local_data` (`:3353`) | same | **missing.** Not exported to Python; the card draws no save (section 2.2) |
| share wider | no route; `promote_payload` (`src/ingest.rs:2801`) builds the payload; the caller wraps and signs the envelope with `supersedes` set (`ingest.rs:2785-2797`) | CIRISNodeCore | **missing.** Not exported to Python |
| notes to self | `GET /v1/notes`, `POST /v1/notes` | CIRISServer v0.7.5 (`src/communities.rs:1484`, `:1519`, `:1811-1812`), CSD-008's | **live**, and a different object (§1) |

## 4. Flow (how)

Every tag is `proposed:`. Open Drafts and share a draft with Neighbours:

```yaml
expect:
  state: populated
  visible: ["proposed:opt_drafts_target.community", "proposed:sheet_drafts_share__confirm"]
  absent:  ["proposed:opt_drafts_target.self", "proposed:opt_drafts_share_as.news_article"]
```

On a node without the route, which is every node today:

```yaml
expect:
  visible: ["proposed:state_drafts_items__not_on_this_node"]
  absent:  ["proposed:state_drafts_items__empty"]
```

## 5. QA plan

Not drivable until a screen exists. Everything in §2.1 is read from source; no
claim was observed on a node. When routes exist: assert a saved item is `self`
whatever the client sends; assert the share form never offers `self` and opens
with no circle picked; assert a shared item appears in the target circle's feed
(CSD-135) and the private row stays in this list, marked "Shared"; assert a
refused share draws its reason on the form and the item stays private; assert a
failed list read draws the error, never the empty sentence.

## 6. Status and asks

Sketched. The page is written as a CSD5 draft (§2.1); no screen draws it.

Open questions, each with who decides:

1. **Where the page lives under the destinations shell.** Proposed: under
   Files, beside the person's own files, as CSD-135 proposes for the feeds
   (section 2). Decides: the client lead (CSD-149 §2.7).
2. **The family of a local item's row.** CC 8.1.5's worked example writes a
   local note as `encyclopedia:draft:notes` and its promotion as
   `encyclopedia:article:notes`; NodeCore writes an `external_content`
   Contribution with no dimension family; no CC rule names the family of a
   bookmark, an observation, or a `local_data` item that keeps its kind. The
   draft's `share` names `encyclopedia:*`, provisionally (§2.1). Decides:
   CIRISConstitution.
3. **Whether an item may be shared as it is.** CC 3.3.13 says `local_data` is
   "always `cohort_scope: self`"; CC 4.4.3.13 says a `local_data` Contribution
   "starts at" `self` and promotion widens it, and CC 4.4.3.14 makes the morph
   of `sub_kind` optional. Under the first reading a shared item must become
   another kind, and no kind can be built from a local item today (section 2).
   The card does not pick; it shares as it is and records the disagreement.
   Decides: CIRISConstitution; then the owner, whether the card should collect
   the fields a target kind requires.
4. **`species` and `biosphere`.** CC 2.1's `cohort_scope` has both, so CC
   lets an item be widened to either; the registry's circles
   (`context.circle`) name neither, so the draft cannot offer them. NodeCore
   lets an item be promoted to `species` and `planet`
   (`ingest.rs:2843-2848`), and CC 3.1.9.7 says `planet` is not `biosphere`
   (CSD-135 §6, questions 5 and 6). The draft offers the registry's circles
   wider than `self`. Decides: CIRISConstitution (the registry, and whether
   `planet` is an alias); then CIRISNodeCore, for its scope check.
5. **Is a note a CIRISServer self-room row (CSD-008, live) or a NodeCore
   `local_data` item?** If both survive the fold, the person has two places
   called notes. Decides: the owner, with CIRISServer and CIRISNodeCore.

Asks, one repo each:

* **CIRISNodeCore**: make `promote_payload` produce a valid payload for the
  target `sub_kind` (or refuse a morph whose required fields are missing);
  refuse a target scope that is not wider than the source; fix its doc, which
  says "The payload itself does not carry `cohort_scope`" (`ingest.rs:2787-2788`)
  while the code sets it (`:2824`); carry on each local entry what a row draws
  (`local_kind`, title, tags, `created_at`, `promote_hint`) and a mark that a
  wider row supersedes it, keeping the row listed as CC 4.4.3.14 says; accept
  `biosphere`; set the widening envelope's `refs.target`, `differs_in` and
  `widened_at` (CC 4.4.3.14, CC 2.6.7), not only `supersedes_payload`; say
  whether `local_data` `notes` replaces or sits beside the server's notes.
* **CIRISServer**: at Server 1.0, routes to list local items, save one, and
  share one, refusals in the `{error, reason_id, detail}` envelope its other
  routes use (for example `UnknownPromotionScope`); and the answer to the notes
  question above, since the live notes are the server's.
* **CIRISConstitution**: name the family of a local item's row (question 2);
  reconcile CC 3.3.13's "always `cohort_scope: self`" with CC 4.4.3.13 and
  4.4.3.14's promotion of a `local_data` row that keeps its kind (question 3).
