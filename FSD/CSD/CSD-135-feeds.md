# CSD-135 — Feeds (what this node holds, by circle: mine, my communities', everyone's)

**CSD**: CSD-135 · **Standard**: CSD/3 (`CSD.md`); a CSD5 draft in §2.1, walked by `check_csd5_drafts.py` · **Origin**: the owner's request (2026-11-10) to fill the card set with the NodeCore and Registry screens
**Reads with**: CSD-136 (Library), CSD-137 (News), CSD-139 (Posts), CSD-140 (Media gallery), CSD-141 (Events), CSD-143 (Drafts and sharing wider), CSD-134 (Calls: a `live_stream` is a call, drawn inside its room), CSD-007 (Files, the drive plane), CSD-065 (Moderation, where a report goes), CSD-122 (the reader's acceptance edges, where CC puts a `trust_depth`), CSD-149 (the shell, which places this page)
**Sources read**: first written against CIRISNodeCore `feat-scale-model-v0.7-fountain` @ `93b94e0` and CIRISServer `origin/main` @ `7af5d4eb` (2026-11-09). Re-read on 2026-12-21 against CIRISServer v0.7.5 (`d8beb4f`), CIRISAgent 3.0.13 (`bd6021b`), CIRISConstitution at this repo's pin (`6fb9daef`; the vendored registry says `1.0-rc24`) and this repo's `client/`. The CIRISNodeCore lines cited below (`src/compose.rs`, `src/trust_depth.rs`, `src/ingest.rs`, `src/python.rs`) were re-read for CIRISClient#604 at `93b94e0` and at main `6d6a4ac`, which are identical.
**Flow**: unwritten. No route serves a feed and no screen exists, so every tag is `proposed:`

```yaml csd:stage
stage: sketched
owner: CIRISClient
```

## 1. Mission (why)

**A person can see the content items this node holds, sorted into three feeds by
how widely each was shared, and can tell an empty feed from a feed the node could
not read.** The three feeds are CC 4.4.3.13's (Policy H, Tiered-Scope
Composition): `local_feed` (`cohort_scope: self` only), `community_feed`
(`family`, `community`, `affiliations`) and `global_feed` (`species`,
`biosphere`, `federation`). NodeCore composes them (`src/compose.rs:1144`,
`:1181`, `:1195`), and writes its Global set as (`species`, `planet`,
`federation`). `planet` is not a `cohort_scope` at the pin: CC 2.1 closes the
member at seven values, with `biosphere`, and CC 3.1.9.7 says "`planet` is not
`biosphere`" (`planet` is a value of `goal:{scale}`, a different axis). An item
at `biosphere` would fall out of every NodeCore feed (§6, question 6).

Falsifiable:

* An item appears in exactly one feed, the one its `cohort_scope` names. An
  item here is a row: a promoted item is two rows, because the narrower row
  stays live in its own audience (CC 4.4.3.14), so it is listed once in each
  feed its two rows name, and never twice in one. The
  Local feed holds only the owner's own items (`compose.rs:1144`, the
  `author_id != owner_key_id` filter; CC 4.4.3.13: `self` only, self-attested).
* A feed the node could not compose is drawn as the node's answer, with its
  reason, never as "Nothing in this feed yet". A feed the node does not serve
  is drawn as that, and never as empty either.
* The card ranks nothing. CC 4.4.3.13: "The order a node computes from them is
  that node's own consumer policy, and no rule of this document fixes it", and a
  feed is weighted by the reader's own `regard` rows. NodeCore at `93b94e0`
  composes in the order the rows arrive and scores nothing
  (`compose.rs:1207-1253`). The card draws the rows in the order the node sent
  them and says so.

**What this card does not do: set a trust depth.** The brief asked for a
reader-set depth of 0 to 3. NodeCore's depth is an **admission** setting, not a
feed filter: `src/trust_depth.rs:8-14` calls it "operator-side local config",
applied "when admitting inbound content", with defaults client 0, proxy 0,
server 1. The feed functions take no depth argument. CC's depths are other
things. The depth a reader sets for a feed rides the reader's own `curation`
edges (`trust_depth`, `0..5`, absent read as `0`; CC 4.4.3.34, "A filter is the
reader's own edges"). `admission` edges decide whose profile, code or action
admissions stand at a host (CC 2.7.11), not what content a node takes in. CC's
one number per node is the cap on a trust walk, 5 hops by default (CC 4.1.1).
Whether NodeCore's number is that cap or an intake policy of its own is
CIRISNodeCore's to say (§6, question 3). On a node a person owns, the operator
and the reader are the same person, so the depth can be shown, but it changes
what the node takes in, not what this card hides. This card shows the depth the
node sends, read-only, and states no number of its own. Nothing serves it today.

## 2. Surface (what)

No `csd:surface` block yet: the screen does not exist, and the checker refuses a
screen `sealed class Screen` does not declare (CSD-108's precedent). The design is
one page with three tabs, one per feed.

**Placement.** The first author proposed the Files tab of each circle (Local
under Just me › Files, Community under Family and Neighbours › Files, Global
under Everyone › Files), because every item is a content-addressed body
(`content_sha256`) and "Files holds files" (the Locked Spec, B3). That is the
grid of circles, which the app now draws only in test mode (CIRISClient#547).
The destinations shell has one Files, "files across every circle", opening on
one list (CSD-149 §2.2), and CSD-149 §2.7 asks this card to re-place itself.
This card proposes the page under Files, beside the person's own files, for the
same reason. The page picks its feed with its own tabs and reads no circle from
the shell, so it is the same page wherever it is placed. Placement is an open
question (§6, question 1).

```yaml
# csd:surface once the screen is declared in CIRISApp.kt
surface: feed
screen: Feed
```

```yaml csd:shows
registry_sha256: 2143184473b97c5f807422276788a54a78a41798e68b720decd4dea968e125da
fields:
  - ceg: x_private:feed_tier
    use: read
    type: "enum[local,community,global]"
    example: "community"
    renders: "three tabs: Mine · My communities · Everyone, the three feeds of CC 4.4.3.13. The page opens on Mine. Picking a tab asks the node for that feed and writes nothing; an answer that arrives for a tab no longer picked is not drawn (L11). The tab names the feed that was asked for, never one the client inferred from the items"
    tag: "proposed:opt_feed_tier.<tier>"
  - ceg: x_private:external_content_entry
    use: display-only
    type: string
    example: "Climate summit opens in Nairobi"
    renders: "one row per item: its label, its kind, its scope, its author and, where the item carries one, its AI marking. The label is NodeCore's `display_label`: the source's headline, else its title, else its version tag (compose.rs:1269-1280). Blog posts (`post_title`), encyclopedia articles (no title field) and media carry none of those, so they arrive with no label. The row then draws the FieldRow's not-sent line in the label's place, beside its kind chip: never a blank line, never 'Untitled' (a blog post has a title; the node did not send it), and never the item's key id, which stays in the details of the card the row opens (CIRISClient#406)"
    tag: "proposed:row_feed_entry.<contribution_id>"
  - ceg: x_private:external_content_sub_kind
    use: display-only
    type: "enum[accord_data,audio,blog_post,chat_message,encyclopedia_article,event_listing,film,image,live_stream,local_data,model_3d,news_article,video]"
    example: "news_article"
    renders: "a kind chip on the row (Accord · Audio · Post · Message · Article · Event · Film · Image · Live · 3D · News · Video), and for `local_data` its `local_kind` (Note · Draft · Bookmark · Observation; CSD-143). These are the twelve of CC 3.3.13 and CC 3.3.8's `event_listing`, of a set CC 3.3 calls open, so a kind this app does not know is shown as the node sent it. A row opens the card written for its kind (section 2.1); the other rows open nothing"
    tag: "proposed:chip_feed_entry_kind.<contribution_id>"
  - ceg: x_private:cohort_scope
    use: display-only
    type: "enum[self,family,community,affiliations,species,biosphere,federation]"
    example: "community"
    renders: "the scope pill on the row, naming the item's scope by its own name, one of the seven values of `cohort_scope` (self, family, community, affiliations, species, biosphere, federation; registry draft 8). An item at NodeCore's `planet`, which is none of the seven, has no pill: the row says its scope in words, as the node sent it (section 2.1; section 6, questions 5 and 6)"
    tag: "proposed:scope_feed_entry_scope.<contribution_id>"
  - ceg: x_private:author_id
    use: display-only
    type: string
    example: "key:7f21c0…"
    renders: "'You' where the author's key is the person's own (`mobile.chat_you`, as CSD-091 heads a message; every row of Mine is, CC 4.4.3.13), and never on an item an AI assistant attested, which shares the person as its owner and is not the person's (CSD-091 §1, CIRISClient#37); else the name the node serves for the author's key (a contact's), else 'someone you haven't named yet' (`mobile.person_unnamed`). No row draws the key: it stays in the details of the card the row opens (CIRISClient#406). Never a name the client made up"
    tag: "proposed:txt_feed_author.<contribution_id>"
  - ceg: "content_class:{class}"
    bind: {class: generated}
    use: display-only
    type: "enum[generated,generated_modified]"
    example: "generated"
    renders: "a chip on the row of an item marked as made or changed by AI: 'Made with AI' for `content_class:generated`, 'Changed with AI' for `content_class:generated_modified`, and the first also for an item attested under an AI assistant's key, one whose `identity_type` contains `agent` (CC 3.4.14 R1 and R2; CC 3.3.12: these two classes are mandatory where they apply, for text too). A row with no marking draws no chip and never says 'Not AI'. The words are proposed and no key holds them yet"
    tag: "proposed:chip_feed_entry_origin.<contribution_id>"
  - ceg: x_private:trust_depth
    use: display-only
    type: unconfirmed
    example: 1
    renders: "'This device takes in content from the people you trust, and from people up to {depth} steps beyond them.', and at 0 'This device takes in content only from the people you trust.' The depth is the one the node sent, read-only. No card sets it yet, so the page draws no way to where it is set. NodeCore calls it operator config at the intake (trust_depth.rs:8-14); what that number is in CC's terms is open (section 6, question 3)"
    tag: "proposed:lens_feed_trust__depth"
  - ceg: x_private:feed_computed_at
    use: display-only
    type: timestamp
    example: "2026-11-10T09:12:00Z"
    renders: "'As of 09:12', from the output's `computed_at` (compose.rs:1133), above the rows and above the empty sentence. A feed sent with no instant draws the FieldRow's not-sent line in its place, never a blank"
    tag: "proposed:txt_feed_as_of"
```

**Every field here but the AI marking is `x_private:`, and that is a finding,
not a choice.** They are payload fields of the `external_content` Contribution
(CIRISNodeCore's `SCHEMA.md` §4.29, `:1050`, the first author's reading) and of
NodeCore's composed output, not dimension families, and the registry has no way
to name a payload field. The AI marking is a dimension family,
`content_class:{class}` (registered, CC 3.3.12), bound as CSD-140 binds it.
Which repo should answer: the **CIRISConstitution** registry, by deciding
whether Contribution payload fields get registered names or the card standard
gets a second binding form.

```yaml csd:states
populated: {tag: "proposed:state_feed_entries__populated", renders: "the rows of the picked feed, in the order the node sent them, with the as-of line and the order line above them"}
empty:     {tag: "proposed:state_feed_entries__empty", renders: "'Nothing in this feed yet.' Drawn only when the node answered with an empty `items` list"}
loading:   {tag: "proposed:state_feed_entries__loading", renders: "the StateBlock spinner and no sentence"}
error:     {tag: "proposed:state_feed_entries__error", renders: "'Couldn't read this feed.' Drawn only when no answer arrived or it could not be read, never as the empty sentence. Refresh asks again"}
refused:   {tag: "proposed:state_feed_entries__refused", renders: "the node's sentence for its reason id, never the empty sentence"}
unknown:   {tag: "proposed:state_feed_entries__unknown", renders: "the node answered that it could not compose this feed: its sentence for the reason id, never the empty sentence and never 'Couldn't read this feed'"}
not_on_this_node: {tag: "proposed:state_feed_entries__not_on_this_node", renders: "'This device doesn't offer feeds yet.' Any 404 on a feed path, whatever its body, which is every node today (sections 2.1 and 3); never the empty sentence"}
```

### 2.1 The page as a function of its inputs (a CSD5 draft)

This section writes the page as the three CSD/5 blocks of `FSD/CSD5.md`: what
the page reads, what it draws in each state, and what a person can do there.
Nothing in `client/` draws this card (the code gap `feed-screen-not-built`
below), and `check_csd5.py` ties a card to its code through the tags its Kotlin
draws, so the card cannot be gated. The blocks are under draft fences and
`packaging/check_csd5_drafts.py` walks them: every state they allow, held to the
laws a gated card is held to. A draft has no TLA+ module and no cases. The
blocks move into gated fences when a screen is built and its Kotlin file is
named in the view.

**What was read, and what was not.** Everything here was read from source, at
the versions in the header. Nothing was observed on a running node, and no node
of any version serves a feed to observe.

* **One feed at a time.** The page draws the feed picked in `tier`, one of CC
  4.4.3.13's three. The read `entries` is taken over `tier`: picking another
  tab asks again, and the answer for the tab left is dropped, never drawn
  (L11). The page opens on Mine. That default costs nothing: a tab writes
  nothing and only reads. The tabs are drawn from the page's own first ask on,
  so the model has no state in which a tab is picked before the page has asked
  for the depth.
* **No circle from the shell.** The page reads no `circle`. Which feed it draws
  is its own tabs', so it is the same page wherever the shell places it
  (section 2).
* **Four answers, and one of them is a list.** `listed`: the node answered with
  the feed's `items`, maybe none. `refused`: it declined, by its reason id.
  `unreadable`: it answered that it could not compose the feed, by its reason
  id, and the block draws `unknown` ("the node answered that it could not read
  its own state"). `not_served`: the node names no feed word in `features` of
  GET /v1/federation/conformance (CIRISServer#1067). Until a release names
  one, it is any 404 on a feed path, whatever its body. `empty` holds only
  under `listed`, which is section 1's second claim in the model. Which reason
  ids mean "could not compose" is the server's to say when it serves the route
  (§6, asks); until then `unreadable` is this draft's name for that answer.
* **A bare 404 is not an empty feed.** No server serves a feed (section 3), so
  every node answers `not_served` today, and the block draws
  `not_on_this_node`. The value is backed by the code gap
  `feed-screen-not-built`, and the depth's by `admission-depth-not-read`; each
  leaves the model when a server serves its route and every node this card
  meets has it.
* **`entries.named`.** The registry's ScopePill draws the scope a row is placed
  at, as a read serves it: one of the seven values of `cohort_scope` (CC 2.1) by
  its own name, and never a grouping of the client's own, so the three scopes of
  the Commons are three pills (`packaging/csd5/ui_primitives.json`, registry
  draft 8; CIRISConstitution#292). An item at `species` or `biosphere` therefore
  wears its own pill. Only NodeCore's `planet`, which is none of the seven,
  draws its scope in words (`entry_reach`), not as a pill (§6, question 6).
  Folding the Commons' scopes into `federation`, as the client's `cohortScopeOf`
  folds them into one circle of its own
  (`client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ceg/Formatters.kt:209-215`),
  is the grouping the registry forbids (`pill_folds_commons`); where the app
  draws a pill from that fold today is declared on CSD-005 and CSD-110.
* **`entries.opens`.** A row opens the card written for its kind:
  `encyclopedia_article` CSD-136, `news_article` CSD-137, `blog_post` CSD-139,
  `image`, `audio`, `video`, `film` and `model_3d` CSD-140, `event_listing`
  CSD-141, `local_data` CSD-143, and a `chat_message` that comments on a post,
  CSD-139 (whose §1 says a comment is an imported `chat_message`). None of those
  screens is built either. No card is written for `accord_data`, for another
  `chat_message` or for a kind this app does not know, and a `live_stream` is a
  call's stream, which CSD-134 draws inside its room (CC 5.3.3.2: group voice
  and video compose from `community` and `live_stream`):
  those rows open nothing here (§6, question 9). Opening a row leaves this page.
* **What a row draws.** `label`: the item's `display_label`, or the FieldRow's
  not-sent line where the node sent none (not "Untitled": a blog post has a
  title, and the node did not send it). `entry_kind`: the kind's word, or the
  token as the node sent it. `entry_scope` or `entry_reach`. `author`: "You"
  where the author's key is the person's own, else the name the node serves for
  the author's key, else "someone you haven't named yet"
  (`mobile.person_unnamed`). An item an AI assistant attested shares the person
  as its owner and is not the person's, so it is never "You" (CSD-091 §1,
  CIRISClient#37). No row draws a key: it stays in the details of the card the
  row opens (CIRISClient#406).
  `entry_origin`: the AI marking, below. The row draws none of the item's media:
  an image, a recording or a film is drawn by CSD-140, with its description and
  its AI disclosure (L10).
* **`entries.generated`: the AI marking.** CC 3.4.14 makes machine origin
  mandatory to carry, for text as for media (R1: `content_class:generated` or
  `generated_modified`, which CC 3.3.12 says are not multimedia-scoped; R2: what
  an AI assistant made is attested under a key whose `identity_type` contains
  `agent`), and its conformance paragraph says the client renders that origin
  from the signed envelope. A row's label is the item's own words, so the row
  draws the marking where the item carries one (`entry_origin`, a Chip of the
  token the node sent), and draws nothing, never "Not AI", where it carries
  none. No member of a composed entry carries it today (`93b94e0` and main
  `6d6a4ac`, CIRISNodeCore#47), and no route serves a feed.
* **The order.** The rows are drawn in the order the node sent them, and
  `order` says so above them (section 1). The client re-ranks nothing.
* **"As of" is a FieldRow.** The registry gives a StateBlock a `freshness`
  slot, and the gate derives a StateBlock's states and no other slot of it
  (`packaging/check_csd5.py`, `tags`), so the instant the node composed the feed
  is drawn by its own FieldRow, `as_of`, present under every list, an empty one
  included.
* **The depth.** Its own read and its own block, so a page whose depth could
  not be read still draws its feed, and a feed that could not be read still
  draws the depth. It is drawn read-only: no card sets it, and the page offers
  no way there (§6, question 3).
* **Reading again.** `load` is the page asking when it is opened, for its feed
  and for the depth. `refresh` asks both again, and is absent while the feed is
  being read.
* **The `where:` lines are the reads' own consistency,** and none is a claim
  about a server: a value of an item is at rest where there is no item to have
  it. No server serves either read (section 3), so there is no source for more.

```yaml csd:code_gaps
- id: feed-screen-not-built
  card: 'a page of the three feeds this node holds (Mine, My communities, Everyone): it reads the picked feed, the draft''s read `entries`, and draws each item with its label, its kind, its scope, its author and its AI marking'
  code: 'no screen draws this card and no client call reads a feed: CIRISApp.kt declares no screen for it, the route map has no feed route, and no server serves one (CIRISServer v0.7.5 does not link NodeCore). So the draft''s read `entries` is `via: none` and carries `kind = not_served`, which is what every node answers today'
  issue: 'CIRISClient#737'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_feed_entries'
  blocked_on: 'CIRISServer: NodeCore folds in at Server 1.0 (Cargo.toml, the ciris-node-core line); then a screen here'
- id: admission-depth-not-read
  card: 'the depth at which this node takes in content, drawn read-only: the draft''s read `depth`, its block and the lens `trust`'
  code: 'no client call reads it and no route serves it: CIRISServer v0.7.5 names no trust depth in src/, and NodeCore at 93b94e0 answers only whether a source would be admitted at a depth (trust_depth.rs). So the draft''s read `depth` is `via: none` and carries `kind = not_served`'
  issue: 'CIRISClient#737'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_feed_depth'
  blocked_on: 'CIRISNodeCore (what the number in trust_depth.rs is), then CIRISServer (a read of it; NodeCore holds no node config); section 6, question 3'
```

```yaml csd5-draft:inputs
local:
  # The feed picked: Mine (`local`), My communities (`community`), Everyone (`global`), the three of CC 4.4.3.13.
  # The page opens on Mine. A tab writes nothing; picking one only asks the node for that feed.
  tier: {type: enum, values: [local, community, global]}
reads:
  # The picked feed, NodeCore's compose for that tier (`compose_local_feed`, `compose_community_feed`,
  # `compose_global_feed`; src/compose.rs at 93b94e0). No server serves it and no client call makes it (section 3).
  # Its answers: `listed`, the feed (an `items` list, maybe empty); `refused`, a refusal by its reason id;
  # `unreadable`, the node's answer that it could not compose the feed, by its reason id (section 1);
  # `not_served`, a node without the route, which is every node today: any 404, whatever its body, until a node
  # names a feed word in `features` (CIRISServer#1067).
  entries:
    via: none
    gap: feed-screen-not-built
    of: [tier]
    carries:
      kind:  {type: enum, values: [listed, refused, unreadable, not_served], keyed_on: reason_id}
      # At least one item is in the feed.
      any:   {type: bool, facet: data}
      # This item's scope is one of the seven values of `cohort_scope` (registry draft 8): not NodeCore's `planet`.
      named: {type: bool, facet: data}
      # This item's kind has a card this app opens it with (section 2.1).
      opens: {type: bool, facet: data}
      # This item is marked as made or changed by AI (CC 3.4.14 R1, R2): `content_class:generated` or
      # `generated_modified`, or an attester whose `identity_type` contains `agent`. No answer member carries it
      # yet (section 2.1; CIRISNodeCore#47).
      generated: {type: bool, facet: data}
    where:
      # Only a feed holds items.
      - "entries.kind = listed or not entries.any"
      # An item's scope, kind and marking are an item's: with no item, none is set.
      - "entries.any or (not entries.named and not entries.opens and not entries.generated)"
  # The depth at which this node takes in content (section 1). No route serves it and no client call makes it.
  # Its answers: `shown`, the node's depth; `refused`, a refusal by its reason id; `not_served`, a 404 with no
  # reason id, which is every node today.
  depth:
    via: none
    gap: admission-depth-not-read
    of: []
    carries:
      kind: {type: enum, values: [shown, refused, not_served], keyed_on: reason_id}
defs:
  listed:      "entries = ok and entries.kind = listed"
  has_rows:    "listed and entries.any"
  depth_shown: "depth = ok and depth.kind = shown"
```

```yaml csd5-draft:view
flow: feed
kotlin: []
instances:
  - {id: page, primitive: CardShell}
  # The three tabs, drawn from the page's own first ask on. Picking one asks for its feed; the answer for the tab
  # left is dropped (L11).
  - {id: tier, primitive: Choice, var: tier, present: "entries != idle", on_change: [{ask: entries}]}
  - id: entries
    primitive: StateBlock
    of: entries
    states:
      idle:             "entries = idle"
      loading:          "entries = pending"
      error:            "entries = failed"
      refused:          "entries = ok and entries.kind = refused"
      unknown:          "entries = ok and entries.kind = unreadable"
      not_on_this_node: "entries = ok and entries.kind = not_served"
      empty:            "listed and not entries.any"
      populated:        has_rows
  # "As of": the instant the node composed the feed (`computed_at`), above the rows and above the empty sentence.
  - {id: as_of, primitive: FieldRow, of: entries, present: listed}
  # The order the rows are in: the node's own (CC 4.4.3.13). The app re-ranks nothing.
  - {id: order, primitive: FieldRow, of: entries, present: has_rows}
  - {id: entry, primitive: ItemRow, of: entries, per: entry, present: has_rows}
  # The item's label, or the FieldRow's not-sent line where the node sent none.
  - {id: label, primitive: FieldRow, of: entries, per: entry, present: has_rows}
  # The item's kind: its word, or the token as the node sent it.
  - {id: entry_kind, primitive: Chip, of: entries, per: entry, present: has_rows}
  # The item's scope, named by its own name, one of the seven.
  - {id: entry_scope, primitive: ScopePill, of: entries, per: entry, present: "has_rows and entries.named"}
  # A scope that is none of the seven (`planet`), in words, as the node sent it.
  - {id: entry_reach, primitive: FieldRow, of: entries, per: entry, present: "has_rows and not entries.named"}
  # "You" where the author's key is the person's own (never an AI assistant's), else the author's name as the
  # node serves it, else "someone you haven't named yet". Never the key.
  - {id: author, primitive: FieldRow, of: entries, per: entry, present: has_rows}
  # The AI marking the item carries, as the token the node sent (CC 3.4.14). No chip, and never "Not AI", where it
  # carries none.
  - {id: entry_origin, primitive: Chip, of: entries, per: entry, present: "has_rows and entries.generated"}
  - id: depth
    primitive: StateBlock
    of: depth
    states:
      idle:             "depth = idle"
      loading:          "depth = pending"
      error:            "depth = failed"
      refused:          "depth = ok and depth.kind = refused"
      not_on_this_node: "depth = ok and depth.kind = not_served"
      populated:        depth_shown
  # The depth, read-only (section 1).
  - {id: trust, primitive: PolicyLens, of: depth, slots: [depth], present: depth_shown}
```

```yaml csd5-draft:acts
acts:
  # The page asks on its own when it is opened, for its feed and for the depth. The model writes that as a press;
  # it is not a control.
  - {id: load, present: "entries = idle", effect: [{ask: entries}, {ask: depth}]}
  # Asks both again. Absent while the feed is being read.
  - {id: refresh, present: "entries != idle and entries != pending", effect: [{ask: entries}, {ask: depth}]}
  # A row opens the card written for its kind (section 2.1), and the page is left.
  - {id: open, per: entry, present: "has_rows and entries.opens", effect: [{leave: true}]}
```

### 2.2 What the walked blocks leave out

* **Report, block and mute from a row.** Section 3 names no route for them, and
  NodeCore at `93b94e0` had no such function (the first author's reading).
  CIRISNodeCore's own `FSD/MEDIA_SHARING.md` §11.3 (not a file of this repo)
  lists them per feed. CC 4.5.5 makes a mute "a filter in the muter's own
  reader that changes no row, no roster and no standing", and a report is
  CSD-065's flow. The draft has no write for any of them, because what each one
  writes, and on which card it is drawn, is not settled (§6, question 4).
* **A filter the reader sets.** CC gives the reader a filter of its own edges
  and weights of its own `regard` rows (CC 4.4.3.34, CC 4.4.3.13). No route
  serves either, and the page draws neither (§6, question 2).
* **A content warning on a row.** A content warning is applied to an item by
  a community (`cw_class:{class}`, CC 3.3.12: "community-applied", with
  `nsfw_text` among its canonical classes), and a row's label is the item's own
  words. Whether the row draws its label under a cover is not settled, and the
  draft does not model it (§6, question 10). CSD-140 covers media; nothing
  covers a text label yet.
* **More than one item at once, paging through a long feed, wording and
  layout.** The model checks one item (`per:` instances are checked for one).
* **Where an author's name comes from.** A row draws "You" where the author's
  key is the person's own, the name the node serves for a contact's key
  (CSD-005), or the stated fallback; a key stays in the details of the card the
  row opens (CIRISClient#406). The draft does not model whose key it is or the
  read of a contact's name: `author` draws one of the three, and the model does
  not tell them apart.

## 3. Contracts (who)

**There is no route.** CIRISServer v0.7.5 does not link NodeCore (`Cargo.toml:123`:
"ciris-node-core — folds in at Server 1.0 / agent 2.9.10 (a substrate gen behind:
persist 4.10)"). None of the 242 routes in its `python/ciris_server/routes.tsv`
serves a feed, a depth, a report, a mute or a block, and nothing in its `src/`
names a trust depth. A request for a path the node does not serve goes on to the
node's AI assistant where one is loaded (CIRISServer `src/compose.rs:1612-1626`,
"THE BRAIN FALLBACK"). The assistant hands a path outside its own prefixes back
to the node (CIRISAgent `ciris_engine/logic/adapters/api/routes/node_proxy.py`,
`forward_to_node`, mounted last), and the node, finding its own forwarding
header on it, answers 404 with the text "no such route on this node or its
brain" (`src/proxy.rs:127-128`). A node with no AI assistant mounts no fallback
(`src/compose.rs:1626`) and answers a 404 with no body. Neither carries a reason
id, and the draft reads any 404 on a feed path as `not_served`, whatever its body.
A route the server serves answers a refusal as `{error, reason_id, detail}` (for
example `src/accord_invoke.rs:91-95`); that envelope is what the draft's `keyed_on:
reason_id` reads. CIRISAgent 3.0.13 has a transparency feed
(`ciris_engine/logic/adapters/api/routes/transparency.py:153`), which is public,
anonymised statistics of the agent's actions, not content items, and is not this
card's feed.

| value | endpoint | owner | state |
|---|---|---|---|
| Local feed | no route; NodeCore library function `compose_local_feed` (`src/compose.rs:1144`), also exported to Python as `local_feed` (`src/python.rs:340`) | CIRISNodeCore; CIRISServer folds NodeCore at Server 1.0 | **missing** |
| Community feed | no route; `compose_community_feed` (`compose.rs:1181`), Python `community_feed` (`python.rs:359`) | same | **missing.** Its doc names a `cohort` filter (`compose.rs:1176-1178`), but `compose_feed_for_tier` reads only `sub_kind` (`compose.rs:1207-1253`), so the feed mixes every family, community and affiliation the node holds |
| Global feed | no route; `compose_global_feed` (`compose.rs:1195`), Python `global_feed` (`python.rs:370`) | same | **missing.** Its scope set is (`species`, `planet`, `federation`); CC 4.4.3.13's is (`species`, `biosphere`, `federation`) |
| admission depth | no route; `effective_trust_set` / `admits_at_depth` (`src/trust_depth.rs`), Python `python.rs:558`, `:611`. These answer "would this source be admitted at depth N", not "what is this node's depth" | CIRISNodeCore (oracle); the setting itself is node config, which NodeCore does not hold (question 3) | **missing**: nothing reads the depth back |
| report, block, mute from a row | spec only: CIRISNodeCore's `FSD/MEDIA_SHARING.md` §11.3 (`:1265-1280`) lists `report`, `block_actor`, `mute_actor` per feed, `report_to_cohort_moderators` on Community, `submit_for_wa_review` on Global. No such function exists in `src/` | CIRISNodeCore spec; CSD-065 holds the report flow that exists | **missing** |

## 4. Flow (how)

Every tag is `proposed:`, so this is the shape a flow will take, not one that runs.
Open the feed on a node that serves it, choose My communities:

```yaml
expect:
  state: populated
  visible: ["proposed:opt_feed_tier.community", "proposed:txt_feed_as_of"]
  each: {of: "proposed:scope_feed_entry_scope.*", one_of: [family, community, affiliations]}
```

On a node without the route, which is every node today:

```yaml
expect:
  visible: ["proposed:state_feed_entries__not_on_this_node"]
  absent:  ["proposed:state_feed_entries__empty"]
```

## 5. QA plan

Not drivable until a screen exists. From the day one does, the second flow above
runs on every node, since none serves the route; `ciris_harness.case_proxy` can
answer the feed route as each of the draft's answers before a server serves it,
once the card is gated and has cases. When a route exists: one node seeded with
one item at each of `self`, `community` and `federation`; assert each lands in
exactly one feed; assert a 500 with no body draws the block as `error`, a
refusal with a reason id draws it as `refused` with the node's sentence, an
answer that the node could not compose the feed draws it as `unknown`, and none
of the three draws the empty sentence; assert a blog post row draws the
not-sent line beside its kind chip, and not a blank label or its key id; assert
an item marked `content_class:generated` draws its AI chip and an unmarked one
draws none; assert an item the person's AI assistant attested draws the AI chip
and an author line that is not "You", while the person's own item says "You".

## 6. Status and asks

Sketched. The page is written as a CSD5 draft (§2.1); no screen draws it.

Open questions, each with who decides:

1. **Where the page lives under the destinations shell.** Proposed: under Files,
   beside the person's own files (section 2). CSD-149 §2.7 asks this card to
   re-place itself. Decides: the client lead (CSD-149 §2.7).
2. **Whether the reader should be offered a view-only depth filter** on top of
   the node's admission depth, which would need a new function. CC now gives
   the reader a filter of its own `curation` edges, each with its own depth,
   and feed weights of its own `regard` rows (CC 4.4.3.34, CC 4.4.3.13), so a
   filter would be rows the reader signs, not a view setting. Decides:
   CIRISConstitution for the rows, CIRISNodeCore for the compose that reads
   them, CIRISClient for whether this page draws them.
3. **What NodeCore's one number per node is** ("operator-side local config",
   `trust_depth.rs:8-14`): the cap on a trust walk of CC 4.1.1, or an intake
   policy of its own. CC's `admission` edges are not a second reading of it:
   they decide whose profile, code or action admissions stand at a host (CC
   2.7.11). No card sets the number. Decides: CIRISNodeCore; then CIRISServer,
   at whose intake it is set, serves a read of it (0.7.8 has no such setting).
4. **Report, block and mute on a row**: what each one writes (CC 4.5.5 says a
   mute changes no row), and whether this page draws them or opens CSD-065.
   Decides: CIRISConstitution for what a mute is, CIRISNodeCore for the
   functions, CSD-065's owner and the client lead for where they are drawn.
5. **The scope of an item at `species` or `biosphere`. Closed** (registry draft
   8, CIRISConstitution#292): a ScopePill names a scope by its own name, one of
   the seven values of `cohort_scope`, and the three scopes of the Commons are
   three pills. The draft draws a pill for each of the seven (§2.1).
6. **`planet` and `biosphere`.** NodeCore's Global feed (`compose.rs:1202`) and
   `is_promotable_scope` (`ingest.rs:2843-2848`) say `planet`; CC 2.1 closes
   `cohort_scope` at seven values with `biosphere`, and CC 3.1.9.7 says `planet`
   is not `biosphere` (on the `goal:{scale}` axis). CC is not of one mind about
   an alias: CC 2.5 says "See CC 4.1 for the `planet` colloquial alias note"
   (`part_2_the_grammar.md:532`), and CC 4.1 has no such note at the pin. The
   client accepts `planet` beside `biosphere`, citing that alias, and folds both
   into one circle (`ceg/Formatters.kt:204-205`, `:209-215`). Decides:
   CIRISConstitution, whether `planet` is an alias at all
   (CIRISConstitution#294); then CIRISNodeCore, for its feed and its scope check
   (CIRISNodeCore#45).
7. **How a card binds a Contribution payload field. Closed for the grammar**
   (registry draft 8, CIRISConstitution#293): a `csd:shows` row may carry
   `member:` beside `ceg:`, a member CIRISConstitution types for a row of that
   family, and `x_private:` stays for a value no registered row carries or a
   member whose shape CIRISConstitution does not publish. Every field on this
   card but the AI marking is still `x_private:`; which of them the pinned
   members type (`packaging/model/row_members.json`) is read when the screen is
   built.
8. **Which reason ids say the node could not compose a feed**, as against a
   refusal. The draft calls that answer `unreadable`. Decides: CIRISServer,
   when it serves the feeds.
9. **What a row opens for a kind no card here is written for**: `accord_data`,
   a `chat_message` that comments on no post, a kind this app does not know,
   and a `live_stream`, which CSD-134 draws as a call inside its room. The draft
   opens nothing for them. Decides: the client lead.
10. **A content warning on a row's label** (`cw_class`, CC 3.3.12): whether the
    row draws the label under a cover, as CSD-140 covers media. Decides: the
    client lead; CIRISConstitution, if what a reader owes a community's warning
    is to be a rule.

Asks, one repo each:

* **CIRISServer**: serve the three feeds once NodeCore folds in (Server 1.0),
  and name them by a word in `features` (CIRISServer#1067), so "this node does
  not serve feeds" is told apart from a failed read (today it is a 404, which
  the draft reads as `not_served`). The server already has that answer's shape:
  the routes 0.6 does not carry are mounted on `src/not_in_0_6.rs`, which
  answers a named 501 with a `reason_id` and a sentence (Households' routes are
  one such set, `src/compose.rs:1368-1378`), and this card would draw such an
  answer as `not_on_this_node` by its reason id. Also: refusals in the `{error,
  reason_id, detail}` envelope its other routes use, and a reason id that says
  the node could not compose the feed, distinct from an empty `items` list.
* **CIRISNodeCore**: implement the `cohort` filter `compose_community_feed`
  documents, or remove it from the doc; give `display_label` a value for blog
  posts (`post_title`), encyclopedia articles and media, or return the
  `entity_key_id` as the documented fallback the comment at `compose.rs:1273-1274`
  promises (this card draws the not-sent line for a missing label and keeps the id
  off the row either way; both CIRISNodeCore#46); accept `biosphere`, the CC 2.1
  and CC 2.5 spelling, in `is_promotable_scope` (`src/ingest.rs:2843`) and the
  Global feed's scope set, since an item at `biosphere` is refused today and would
  fall out of every feed (CIRISNodeCore#45); and give each item of a composed feed
  its CC 3.4.14 marking (its `content_class:generated` or `generated_modified`,
  and whether its attester's `identity_type` contains `agent`), so a row can draw
  it without a second read (CIRISNodeCore#47): no composed item carries its
  marking today.
* **CIRISNodeCore**: say what the number in `trust_depth.rs` is, the cap on a
  trust walk of CC 4.1.1 or an intake policy of its own (question 3).
  **CIRISServer**: then a read of it, so a card can show it; NodeCore holds no
  node config.
* **CIRISConstitution**: write the `planet` note CC 2.5 points to in CC 4.1, or
  take the pointer out (question 6). Its two other asks are answered in registry
  draft 8: how a card binds a member of a row (question 7) and how a ScopePill
  names a scope at `species` or `biosphere` (question 5).
