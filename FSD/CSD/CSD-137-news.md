# CSD-137 — News (headline, publisher, byline, how long it holds, and the publisher's standing)

**CSD**: CSD-137 · **Standard**: CSD/3 (`CSD.md`); a CSD5 draft in §2.1, walked by `check_csd5_drafts.py` · **Origin**: the owner's request (2026-11-10) to fill the card set with the NodeCore and Registry screens
**Reads with**: CSD-136 (Library: body, claims, recants, citations, links and quality are drawn the same way and are not repeated here), CSD-135 (Feeds, where a news row opens this card), CSD-047 (fetch content by digest, the route that reached an article's bytes on 0.5.x and that no 0.6 or later node serves)
**Sources read**: first written against CIRISNodeCore `feat-scale-model-v0.7-fountain` @ `93b94e0` and CIRISServer `origin/main` @ `7af5d4eb` (2026-11-09). Re-read on 2026-12-21 against CIRISServer v0.7.5 (`d8beb4f`), CIRISServer v0.5.255 (`src/federation_surface.rs`, for the 0.5.x content fetch), CIRISConstitution at this repo's pin (`6fb9daef`) and this repo's `client/`. NodeCore's lines cited below were re-read at `93b94e0` (`src/compose.rs`, `src/ingest.rs`, `src/python.rs`, `SCHEMA.md`, `FSD/CEWP.md`); `build_news_payload`, `compose_article_quality` and its `news:` handling read the same on NodeCore `main` @ `6d6a4ac` (2026-12-08). CIRISServer v0.7.5 does not depend on NodeCore, so no server lockfile names a NodeCore revision
**Flow**: unwritten. No route serves a news record, its quality or a publisher's standing, and no screen exists

```yaml csd:stage
stage: sketched
owner: CIRISClient
```

## 1. Mission (why)

**A person reading a news article sees who published it and who wrote it, when,
until when the publisher says it holds, whether it has been corrected, and how the
people this node trusts rate both the article and its publisher.**

Falsifiable:

* An article past its `valid_until` is still shown, under a banner "Past the
  date its publisher gave (12 Nov 2026)". It is never silently hidden; the
  field is a "staleness contract" consumers "downweight or filter"
  (NodeCore `src/ingest.rs:167-171`), CC 2.1 says only that "consumer policy
  treats the attestation as stale after that point"
  (`part_2_the_grammar.md:33` at the pin), and dropping it unseen would be the
  client deciding.
* A corrected article links to its correction. A correction is two rows:
  `recants` on the false claim and `topical_relation:corrects` on the new article
  pointing at the old (CC 3.3.13's `news_article` row,
  `part_3_the_namespace.md:2573`; NodeCore `SCHEMA.md:1145`). The card
  draws the new article with "Corrects …" and the old with "Corrected by …".
* The publisher's standing is shown as what it is: a separate rating of the
  publisher (`news:source_quality:{publisher}`, `SCHEMA.md:1263`), never folded
  into the article's own numbers. NodeCore has not built publisher-weighted
  article quality ("not yet done", `FSD/CEWP.md:683`), so the card does not weight
  anything by publisher either. NodeCore does fold one thing in: its article
  quality reads `news:source_quality:{publisher}` rows that target the article
  as an axis of the article's own reading, `source_quality`, one mean across
  every publisher named (`compose.rs:1349-1351`; its test puts `nyt` and
  `reuters` ratings in one `source_quality` axis, `compose.rs:1527-1555`). The
  card does not draw that axis among the article's numbers (section 2.2).
* A publisher is a key, not an entity this node describes. There is no publisher
  record: only `publisher` (a tag such as `reuters`), `publisher_key_id`, and the
  source-quality ratings (`ingest.rs:134-140`). The card shows the tag and the
  key, and claims nothing about the organisation.
* The page says no more about who wrote and who published the article than the
  record does. NodeCore signs an imported article as the device that imported
  it: "'X wrote this' is an observation claim by the host, not a signature on
  behalf of X" (`ingest.rs:3201-3208`). So the publisher and the byline are
  what the record says, and nothing on the page calls either "verified". CC
  3.3.13 calls a `news_article` "publisher-attested"; which of the two holds
  is open (section 6, question 2).
* An article marked as made or changed by AI says so, as CSD-136 draws it. CC
  3.4.14 R1 makes `content_class:generated` and `generated_modified` mandatory
  on any Contribution carrying content, text included, and R2 makes an AI
  assistant's content attested under a key whose `identity_type` contains
  `agent`; its conformance paragraph says "the client renders agent-versus-human
  origin from the signed envelope" (`part_3_the_namespace.md:3334-3344` at the
  pin). The page draws the marking where the article carries one, and never
  "Not AI" where it carries none. That is CC's rule winning in the card, not a
  law of the gate: L10 is about Media, and this page draws none. NodeCore's
  news payload carries no marking member (`build_news_payload`,
  `ingest.rs:337-402`).

## 2. Surface (what)

No `csd:surface` block yet: the screen does not exist (CSD-108's precedent). A
detail screen opened from a feed row (CSD-135) or from a corrects or references
link in another article. The body, claims, recants, citations, links and
per-article quality are CSD-136's blocks with `news:*` in place of
`encyclopedia:*`; this card adds the fields below. News has no revision chain
of its own in NodeCore (a correction is a new article, section 1), so CSD-136's
revisions are not drawn here.

```yaml
# csd:surface once the screen is declared in CIRISApp.kt
surface: null
flow_only: true
screen: NewsArticle
entry: "a news row in CSD-135's feeds, or a corrects / references link"
```

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:news_headline
    use: display-only
    type: string
    example: "Climate summit opens in Nairobi"
    renders: "the heading (`headline`, required, ingest.rs:155), from the feed row the page was opened from (CSD-135's label is the headline for news, compose.rs:1273)"
    tag: "proposed:txt_news_headline"
  - ceg: x_private:news_publisher
    use: display-only
    type: string
    example: "reuters · publisher:reuters"
    renders: "'Published by reuters' with the publisher key id under it in monospace. The tag is the record's string, shown as sent; the record is the importing device's claim, not the publisher's signature (section 1)"
    tag: "proposed:txt_news_publisher"
  - ceg: x_private:news_byline
    use: display-only
    type: string
    example: "Jane Okafor"
    renders: "'By Jane Okafor'. No byline: 'No byline' (wire stories are often unbylined, ingest.rs:143-145; the payload carries `byline` only where the source had one, :366-368), never an empty line"
    tag: "proposed:txt_news_byline"
  - ceg: x_private:news_byline_key_id
    use: display-only
    type: string
    example: "journalist:jane-okafor"
    renders: "the journalist's key id under the byline, in monospace, only when `byline_key_id` is present (ingest.rs:146-149). It is the key the record names, not a signature by it (section 1), so it is drawn as a key and never as 'verified'. The card as first written drew 'a verified-key mark' here (section 6, question 2)"
    tag: "proposed:txt_news_byline_key"
  - ceg: x_private:news_section
    use: display-only
    type: string
    example: "world"
    renders: "a chip with the publisher's section, when sent (ingest.rs:150-153)"
    tag: "proposed:chip_news_section"
  - ceg: x_private:news_published_at
    use: display-only
    type: timestamp
    example: "2026-11-09T06:30:00Z"
    renders: "'9 Nov 2026, 06:30' in the reader's time zone"
    tag: "proposed:txt_news_published"
  - ceg: x_private:news_valid_until
    use: display-only
    type: timestamp
    example: "2026-11-12T00:00:00Z"
    renders: "'Holds until 12 Nov 2026'. Past it, the banner 'Past the date its publisher gave (12 Nov 2026)' above the headline (`txt_news_past`), and the article is still drawn. Absent: nothing drawn. NodeCore carries it in the payload (ingest.rs:398-400); CC 2.1 makes `valid_until` an envelope member (section 2, registry findings)"
    tag: "proposed:txt_news_valid_until"
  - ceg: "topical_relation:{kind}"
    bind: {kind: corrects}
    use: display-only
    type: unconfirmed
    example: "corrects → news:article:reuters:2026-11-08:summit-dates"
    renders: "on a correction: 'Corrects: <headline of the old article>', from the record's `topical_relations[]` (ingest.rs:162-163, :385-390), opening that article where this device holds it, else greyed with 'not on this device' as CSD-136 draws a link (`row_news_corrects.<target_key_id>`). On the corrected article: 'Corrected by: <headline>', one row per correcting article (`row_news_corrected_by.<contribution_id>`). The reverse link needs a read that finds who points at an article; nothing serves that. The card as first written had one tag for both directions; the draft draws each as its own row"
    tag: "proposed:row_news_corrects.<target_key_id>"
  - ceg: "news:*"
    use: display-only
    type: unconfirmed
    example: "source_quality 0.74 · average of 31 ratings"
    renders: "'Publisher standing: average of 31 ratings', drawn apart from the article's own quality, with a line 'This rates reuters, not this article.' (`txt_news_standing_note`). No ratings: the block's empty sentence (section 2's states), which is the same answer as the dash the card first wrote here"
    tag: "proposed:stat_news_publisher_standing"
  - ceg: "news:*"
    use: display-only
    type: unconfirmed
    example: "accuracy 0.9 · average of 3 ratings · freshness 0.6 · average of 2 ratings"
    renders: "one Metric per axis, as CSD-136 draws them (compose.rs:1349-1354): accuracy, freshness, eyewitness_distance, each 'average of N ratings', a dash where no one rated it. Not drawn (section 2.2): a topic bucket's or a spectrum axis's number, which NodeCore sends with no count (compose.rs:1318-1322); `bias` as one number, which NodeCore averages across spectrum axes (compose.rs:1405-1415, :1420-1424; its test puts political and economic ratings in one `bias` reading, :1533-1534, :1557-1560), so 'never a single good/bad colour' leaves nothing honest to draw until each axis has its count; and `source_quality`, the publisher's (section 1)"
    tag: "proposed:stat_news_quality.<axis>"
  - ceg: "content_class:{class}"
    bind: {class: generated}
    use: display-only
    type: "enum[generated,generated_modified]"
    example: "generated"
    renders: "a chip under the headline of an article marked as made or changed by AI: 'Made with AI' for `content_class:generated`, 'Changed with AI' for `content_class:generated_modified`, and the first also for an article attested under an AI assistant's key, one whose `identity_type` contains `agent` (CC 3.4.14 R1 and R2). An article with no marking draws no chip and never says 'Not AI'. The words are CSD-135's proposal and no key holds them yet"
    tag: "proposed:chip_news_origin"
```

**Registry findings.** `news:*` and `topical_relation:{kind}` are registered
(the vendored registry at the pin, `client/ceg/namespace_registry.json`, owned
by CIRISNodeCore; CC 3.1.9, CC 3.3.11), and `corrects` is a canonical kind of
`topical_relation` (CC 3.3.11's table, `part_3_the_namespace.md:2538`). The
payload fields are `x_private:` because the registry has no name for a
Contribution payload field (CSD-135 §2 states that finding once). CSD-136's
findings apply here unchanged: NodeCore's `topical_relation:{relation}:{target}`
shape is not the registry's, its relations live only in the payload
(`topical_relations[]`, `ingest.rs:385-390`; the rows are "Phase 2B",
`:160-161`), and its quality dimensions (`news:accuracy:{topic}`,
`news:bias:{spectrum_axis}`, `news:freshness`, `SCHEMA.md:1145`) carry no
version segment, which CC 3.1.7 R3 requires of every scored dimension. One
finding is this card's: CC 2.1 makes `valid_until` a member of the envelope
(`part_2_the_grammar.md:33`), and NodeCore writes a news article's into the
payload (`ingest.rs:398-400`). Which member a node's answer carries it in is
not settled (section 6, question 5).

```yaml csd:states
populated: {tag: "proposed:state_news_article", renders: "headline, publisher, byline, dates, then CSD-136's body, claims, citations, links and quality blocks, then the corrections, then the publisher's standing, each its own block"}
empty:     {tag: "proposed:state_news_standing__empty", renders: "'No one you trust has rated this publisher yet.' The publisher-standing read answering with no ratings; the article itself is never 'empty'"}
loading:   {tag: "proposed:state_news_article__loading", renders: "the headline from the feed row while the record and the other reads are in flight; no quality numbers and no empty sentence"}
error:     {tag: "proposed:state_news_article__error", renders: "'This device could not read this article', with its words; each read draws its own block, so the publisher-standing read failing on its own is `state_news_standing__error` ('Could not read the publisher's standing') and leaves the article drawn, and a body whose bytes do not match its digest is `state_news_body__error` (CSD-007's rule), never another block's empty"}
not_on_this_node: {tag: "proposed:state_news_article__not_on_this_node", renders: "'This device can't show news articles yet.' A 404 with no reason id, which is every node today (section 3), drawn on each block whose read answered so; never the empty sentence"}
```

### 2.1 The page as a function of its inputs (a CSD5 draft)

This section writes the page as the three CSD/5 blocks of `FSD/CSD5.md`: what
the page reads, what it draws in each state, and what a person can do there.
Nothing in `client/` draws this card (the code gap `news-article-not-built`
below), so it cannot be gated. The blocks are under draft fences and
`packaging/check_csd5_drafts.py` walks them, held to the laws a gated card is
held to. A draft has no TLA+ module and no cases. The blocks move into gated
fences when a screen is built and its Kotlin file is named in the view.

**What was read, and what was not.** Everything here was read from source, at
the versions in the header. Nothing was observed on a running node, and no node
of any version serves a news record, its quality, its claims, its corrections or
a publisher's standing to observe.

* **Six reads, each its own block.** The card's states rule that a failure of
  one part is never drawn as another's empty, so the record, the body, the
  quality, the claims, the articles that correct this one and the publisher's
  standing are six reads with six StateBlocks. The headline, publisher, byline,
  section, dates, citations, links and the article this one corrects are members
  of the record (`build_news_payload`, `ingest.rs:337-402`), so they are drawn
  under it. CSD-136's revisions are not: news has no revision chain (section 2).
  The page asks five of them when it is opened (`load` and `load_ratings`,
  below): the body's digest comes with the row the page was opened from
  (CSD-135), and so do the article's key, which the quality, the claims and the
  corrections are asked by, and the headline, which is drawn before any read
  answers. The publisher's standing is not: a feed row carries no publisher
  (NodeCore's feed entry is `contribution_id`, `author_id`, `sub_kind`,
  `cohort_scope`, `entity_key_id`, `content_sha256` and `display_label`,
  `compose.rs:1282-1290`), so the page asks it once the record has named the
  publisher's key (`publisher_key_id`, `ingest.rs:136-140`), by `load_standing`.
  Where the record is not read, the standing is not asked and its block stays
  idle (`state_news_standing__idle`); it is never drawn as the standing's empty.
* **Three answers each, as CSD-136 reads them.** An answer (`shown`, `fetched`,
  `composed`, `listed`); `refused`, a refusal by its reason id; `not_served`, a
  404 with no reason id. No node serves any of the six (section 3), so every
  node answers `not_served` today and each block draws `not_on_this_node`. Each
  value is backed by its code gap and leaves the model when a server serves the
  route. The body's refusal is keyed on `error`, the member the 0.5.x fetch
  answers with (CIRISServer v0.5.255 `src/federation_surface.rs:581-690`); the
  others on `reason_id`, the envelope CIRISServer's routes use (v0.7.5
  `src/accord_invoke.rs:91-95`). A digest mismatch is a failed read (CSD-007).
* **The record's lines.** `publisher` and `published` are required members
  (`ingest.rs:134-142`), so they are drawn under every record. `byline` is drawn
  under every record too: the byline, or "No byline" where the record has none.
  `byline_key` (the key the record names, never "verified", section 1),
  `section` (a Chip of the publisher's token) and `valid_until` ("Holds until
  …") are drawn only where the record sends them. `past`, the banner, is drawn
  where the date has passed, and the article is drawn under it, never hidden
  (section 1). Whether the date has passed is this device's clock against the
  date the record sends; the model carries it as a fact of the answer, and
  only where the record sends a date (`where:`).
* **The AI marking** is CSD-136's `origin`: a Chip with the words of `csd:shows` (a `content_class` token or an AI assistant's key),
  present only where the article carries one (CC 3.4.14; section 1).
* **Corrections, both ways.** `corrects`: an article that corrects another
  names it in its record (`topical_relations[]`, relation `corrects`), and the
  row opens the old article where this device holds it (`open_corrects`,
  which leaves this page), else is drawn greyed with "not on this device"
  (`corrects_absent`), as CSD-136 draws a link. `corrected_by`: the articles
  that correct this one, a read of its own, since only they name this one;
  each row opens its article (`open_corrected_by`). An article no one has
  corrected draws no row, and the card gives no sentence for it, so the
  block's answer is `populated` with no rows; it is never drawn as the
  article's empty. CC 3.2 shows a reader an outside `corrects` row on a
  public room's item only where its author is in the reader's trust set
  (`part_3_the_namespace.md:1351`); which correcting articles a node lists is
  the server's to say (section 6, question 3).
* **Quality and the publisher's standing are two blocks.** `quality` is
  CSD-136's: one Metric per axis, a number only where the axis was rated and a
  dash where it was not (L4), `empty` where no axis was rated, and the footnote
  `quality_note` while NodeCore counts recanted and withdrawn ratings
  (`compose.rs:1355-1356`). `standing` is the publisher's, its own read with
  its own block (section 1): one Metric, `publisher_standing`, "average of N
  ratings", and `standing_note`, "This rates reuters, not this article.", whose
  publisher is the record's. Its
  `empty` is the card's empty state, "No one you trust has rated this
  publisher yet." NodeCore composes neither from a publisher's own rows
  (section 3).
* **Claims and recants, citations and links** are CSD-136's, drawn the same way
  (`claim`, `recant`, `cite`, `link`, `link_absent`, `open_link`).
* **No control of its own beyond those.** The card rules no retry, no refresh
  and no write, so the page asks its reads once when it is opened, and a page
  whose reads have answered has nothing to press but its links; the way back is
  the shell's (CSD-149). Such a page is a dead end the card means. The draft
  declares no `terminal:` for it: a card checked in parts has its dead ends
  counted by no one (CSD5.md §5.1, L14), and a guard that names no read, the only
  kind both parts could share, would excuse every end if the split were ever
  dropped. When the page is built and checked whole, `terminal:` names the
  answered reads, as CSD-136's does.
* **Two parts.** The record's optional lines multiply its answers, so the
  whole page has more states than the gate checks (CSD5.md §7.4). It is
  checked as two parts (`csd5-draft:parts`, CSD5.md §7.2) that share no input
  and no guard: `record`, the article record, its body and the publisher's
  standing (which is asked by the record's publisher key, and whose note names
  the record's publisher), and `ratings`, the quality, the claims and the
  corrections, each asked by the article's key from the feed row. Nothing
  drawn in one part reads the other's reads. Opening the page asks the five
  at once; the model writes that ask as one press per part, `load` and
  `load_ratings`, so that neither part names the other's reads. What the split
  checks and what it does not is CSD5.md §7.2's.
* **Slot tags are keyed Documents,** for CSD-136's reason (its section 2.1): a
  Document's slot takes its instance's key, so a claim, a recant and a citation
  are each their own keyed Document. The body is keyed by the article it is the
  body of.
* **The `where:` lines are the reads' own consistency** (a value of an item is
  at rest where there is no item to have it), and none is a claim about a
  server: no server serves any of the six reads.

```yaml csd:code_gaps
- id: news-article-not-built
  card: 'a page that draws one news article: its headline, publisher, byline, section, dates, AI marking, citations, links and the article it corrects, from the article record (the draft''s read `article`)'
  code: 'no screen draws this card and no client call reads a news record: CIRISApp.kt declares no screen for it, the route map has no article route, and no server serves one (CIRISServer v0.7.5 does not link NodeCore, Cargo.toml:123; build_news_payload, src/ingest.rs:337 at 93b94e0, is not exported to Python). So the read `article` is `via: none` and carries `kind = not_served`'
  issue: 'CIRISClient#737'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_news_article'
  blocked_on: 'CIRISServer: NodeCore folds in at Server 1.0 (Cargo.toml, the ciris-node-core line), then a route for the article record; then a screen here'
- id: news-body-not-fetched
  card: 'the news article body, fetched by its digest and hashed before it is drawn (the draft''s read `body`)'
  code: 'no screen fetches an article body. The client''s one content fetch, fetchFederationContent (POST /v1/federation/content/{content_id}, CSD-047), is called by no screen of this card, and no node on 0.6 or later serves it: CIRISServer v0.7.5 routes.tsv lacks it and capabilities() drops fetch_content (src/federation_surface.rs:36-52). So the read `body` is `via: none` and carries `kind = not_served`'
  issue: 'CIRISClient#737'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_news_body'
  blocked_on: 'CIRISServer: serve a content fetch on edition 2 (CSD-047, gap content-route-not-served); then a screen here'
- id: news-quality-not-read
  card: 'the news article''s quality, one average per axis with its count of ratings (the draft''s read `quality`)'
  code: 'no client call reads it and no route serves it: NodeCore composes it (compose_article_quality with sub_kind news_article, src/compose.rs:1358 and :1383 at 93b94e0; Python article_quality, src/python.rs:323), and CIRISServer v0.7.5 does not link NodeCore. So the read `quality` is `via: none` and carries `kind = not_served`'
  issue: 'CIRISClient#737'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_news_quality'
  blocked_on: 'CIRISServer: a route for NodeCore''s article quality once NodeCore folds in (Server 1.0)'
- id: news-claims-not-composed
  card: 'the claims made about a news article, each paired with its recant where one stands (the draft''s read `claims`)'
  code: 'no client call reads it, no route serves it and no NodeCore compose pairs a claim with its recant (SCHEMA.md:1256 names the per-claim recants; compose.rs at 93b94e0 has no such compose). So the read `claims` is `via: none` and carries `kind = not_served`'
  issue: 'CIRISClient#737'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_news_claims'
  blocked_on: 'CIRISNodeCore: a compose that returns an article''s claims with their recants; then CIRISServer: a route for it'
- id: news-corrections-not-composed
  card: 'the articles that correct this one, each a row opening it (the draft''s read `corrected_by`)'
  code: 'no client call reads it, no route serves it and no NodeCore compose finds the articles whose corrects relation names a given article: the relation lives only in each correcting article''s payload (topical_relations[], src/ingest.rs:385-390 at 93b94e0), and compose.rs has no reverse lookup. So the read `corrected_by` is `via: none` and carries `kind = not_served`'
  issue: 'CIRISClient#737'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_news_corrected_by'
  blocked_on: 'CIRISNodeCore: a read of the articles that correct a given article; then CIRISServer: a route for it'
- id: publisher-standing-not-composed
  card: 'the publisher''s standing, one average of the ratings of the publisher with its count, apart from the article''s quality (the draft''s read `standing`)'
  code: 'no client call reads it, no route serves it and no NodeCore function composes it: compose_article_quality reads only rows that target the article (src/compose.rs:1338-1343 at 93b94e0), and publisher-weighted news quality is "not yet done" (FSD/CEWP.md:683). So the read `standing` is `via: none` and carries `kind = not_served`'
  issue: 'CIRISClient#737'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_news_standing'
  blocked_on: 'CIRISNodeCore: a compose of a publisher''s standing from rows about publisher_key_id; then CIRISServer: a route for it'
```

```yaml csd5-draft:inputs
reads:
  # The article record: NodeCore's `external_content` payload for a `news_article` (`build_news_payload`,
  # src/ingest.rs:337-402 at 93b94e0): `source{publisher, publisher_key_id, published_at, headline, byline?,
  # byline_key_id?, section?}`, `topical_relations[]`, `citations[]`, `valid_until?`. Its AI marking (CC 3.4.14)
  # is not a member of that payload; which member of an answer will carry it is not known (section 6). No server
  # serves it and no client call makes it (section 3). Answers: `shown`, the record; `refused`, by its reason id;
  # `not_served`, a 404 with no reason id, which every node answers today.
  article:
    via: none
    gap: news-article-not-built
    of: []
    carries:
      kind:          {type: enum, values: [shown, refused, not_served], keyed_on: reason_id}
      # The article is marked as made or changed by AI: `content_class:generated` or `generated_modified`,
      # or an attester whose `identity_type` contains `agent` (CC 3.4.14 R1, R2).
      generated:     {type: bool, facet: data}
      # The record names a key for the journalist (`byline_key_id`, ingest.rs:146-149).
      byline_key:    {type: bool, facet: data}
      # The record names the publisher's section (`section`, ingest.rs:150-153).
      section:       {type: bool, facet: data}
      # The record gives a date until which the article holds (`valid_until`, ingest.rs:167-171).
      holds:         {type: bool, facet: data}
      # That date is before this device's clock.
      past:          {type: bool, facet: data}
      # It lists at least one citation.
      cites:         {type: bool, facet: data}
      # It lists at least one linked article (`references`, `see_also`).
      links:         {type: bool, facet: data}
      # This linked article is held on this device. Which answer member says so is not settled (CSD-136 §6).
      held:          {type: bool, facet: data}
      # It corrects an earlier article (a `topical_relations[]` entry with relation `corrects`).
      corrects:      {type: bool, facet: data}
      # The article it corrects is held on this device.
      corrects_held: {type: bool, facet: data}
    where:
      # Only a record has a marking, a key, a section, a date, citations, links or a correction.
      - "article.kind = shown or (not article.generated and not article.byline_key and not article.section and not article.holds and not article.cites and not article.links and not article.corrects)"
      # Only a date that is sent can have passed.
      - "article.holds or not article.past"
      # A link is held only where there is a link; so is the corrected article.
      - "article.links or not article.held"
      - "article.corrects or not article.corrects_held"
  # The body's bytes, by the digest the feed row carried, hashed before they are drawn. On 0.5.x the client's
  # call was POST /v1/federation/content/{content_id} (fetchFederationContent, CSD-047), answering 404
  # `CONTENT_MISS`, 503 `FETCH_FAILED` and 400 `INVALID_CONTENT_ID` in the `error` member (CIRISServer v0.5.255
  # src/federation_surface.rs:581-690). No node on 0.6 or later serves it (section 3).
  # Answers: `fetched`; `refused`, by its `error` id; `not_served`, a 404 with no reason id.
  body:
    via: none
    gap: news-body-not-fetched
    of: []
    carries:
      kind:       {type: enum, values: [fetched, refused, not_served], keyed_on: error}
      # The body is `application/json`: drawn as "Structured data, N bytes", not as text.
      structured: {type: bool, facet: data}
    where:
      - "body.kind = fetched or not body.structured"
  # The article's quality, NodeCore's `compose_article_quality` with sub_kind `news_article` (src/compose.rs:1358,
  # :1383 at 93b94e0): `quality{axis: {weighted_mean, attester_count, buckets}}`, an axis present only where it
  # was rated. `bias` and `source_quality` are not drawn among the axes (section 2.2), so "an axis" here is one of
  # the others. Answers: `composed`, maybe with no axis; `refused`, by its reason id; `not_served`.
  quality:
    via: none
    gap: news-quality-not-read
    of: []
    carries:
      kind:  {type: enum, values: [composed, refused, not_served], keyed_on: reason_id}
      # At least one axis was rated.
      any:   {type: bool, facet: data}
      # This axis was rated: its mean and its count were sent.
      rated: {type: bool, facet: data}
    where:
      - "quality.kind = composed or not quality.any"
      - "quality.any or not quality.rated"
  # The claims about the article, each a `scores` row on `news:*` paired with the `recants` that retracts it,
  # where one stands (SCHEMA.md:1145, :1256). No compose pairs them.
  # Answers: `listed`, maybe none; `refused`; `not_served`.
  claims:
    via: none
    gap: news-claims-not-composed
    of: []
    carries:
      kind:     {type: enum, values: [listed, refused, not_served], keyed_on: reason_id}
      # At least one claim was made.
      any:      {type: bool, facet: data}
      # This claim was recanted.
      recanted: {type: bool, facet: data}
    where:
      - "claims.kind = listed or not claims.any"
      - "claims.any or not claims.recanted"
  # The articles whose `corrects` relation names this one. No compose finds them (section 3).
  # Answers: `listed`, maybe none; `refused`; `not_served`.
  corrected_by:
    via: none
    gap: news-corrections-not-composed
    of: []
    carries:
      kind: {type: enum, values: [listed, refused, not_served], keyed_on: reason_id}
      # At least one article corrects this one.
      any:  {type: bool, facet: data}
    where:
      - "corrected_by.kind = listed or not corrected_by.any"
  # The publisher's standing: the ratings on `news:source_quality:{publisher}` about the publisher's key
  # (SCHEMA.md:1263). That key is the record's `publisher_key_id` (ingest.rs:136-140); a feed row carries no
  # publisher (compose.rs:1282-1290), so it is asked only once the record is shown (`load_standing`). No function
  # composes it (section 3). Answers: `composed`, with or without ratings; `refused`; `not_served`.
  standing:
    via: none
    gap: publisher-standing-not-composed
    of: []
    carries:
      kind:  {type: enum, values: [composed, refused, not_served], keyed_on: reason_id}
      # Someone rated the publisher: the mean and its count were sent.
      rated: {type: bool, facet: data}
    where:
      - "standing.kind = composed or not standing.rated"
defs:
  has_article:   "article = ok and article.kind = shown"
  has_body:      "body = ok and body.kind = fetched"
  has_quality:   "quality = ok and quality.kind = composed and quality.any"
  has_claims:    "claims = ok and claims.kind = listed and claims.any"
  has_fixes:     "corrected_by = ok and corrected_by.kind = listed"
  has_standing:  "standing = ok and standing.kind = composed and standing.rated"
# No `terminal:`: a page whose reads have answered is a dead end the card means (section 2.1, No control of its own
# beyond those), and a card checked in parts has no dead ends counted, so a guard here would check nothing and, naming
# no read (the only guard both parts could share), would excuse every end if the split were dropped.
```

```yaml csd5-draft:view
flow: news
kotlin: []
instances:
  - {id: page, primitive: CardShell}
  # The headline, from the row the page was opened from (CSD-135's label is the headline for news). Not a read.
  - {id: headline, primitive: FieldRow}
  - id: article
    primitive: StateBlock
    of: article
    states:
      idle:             "article = idle"
      loading:          "article = pending"
      error:            "article = failed"
      refused:          "article = ok and article.kind = refused"
      not_on_this_node: "article = ok and article.kind = not_served"
      populated:        has_article
  # "Past the date its publisher gave (12 Nov 2026)", above the headline. The article is drawn under it.
  - {id: past, primitive: FieldRow, of: article, present: "has_article and article.past"}
  # "Published by reuters", the publisher key id under it.
  - {id: publisher, primitive: FieldRow, of: article, present: has_article}
  # "By Jane Okafor", or "No byline".
  - {id: byline, primitive: FieldRow, of: article, present: has_article}
  # The journalist's key id as the record names it. Never "verified" (section 1).
  - {id: byline_key, primitive: FieldRow, of: article, present: "has_article and article.byline_key"}
  # The publisher's section, the token the record sent.
  - {id: section, primitive: Chip, of: article, present: "has_article and article.section"}
  # "9 Nov 2026, 06:30".
  - {id: published, primitive: FieldRow, of: article, present: has_article}
  # "Holds until 12 Nov 2026".
  - {id: valid_until, primitive: FieldRow, of: article, present: "has_article and article.holds"}
  # The AI marking the article carries, in the words of csd:shows (CC 3.4.14 R1, R2). None, and never "Not AI", where
  # it carries none.
  - {id: origin, primitive: Chip, of: article, present: "has_article and article.generated"}
  # "Corrects: <headline of the old article>". Opens it where this device holds it.
  - {id: corrects, primitive: ItemRow, of: article, per: target, present: "has_article and article.corrects"}
  # The corrected article this device does not hold: greyed, "not on this device", never hidden.
  - {id: corrects_absent, primitive: FieldRow, of: article, per: target, present: "has_article and article.corrects and not article.corrects_held"}
  - {id: cite, primitive: Document, of: article, per: cite, present: "has_article and article.cites"}
  - {id: link, primitive: ItemRow, of: article, per: link, present: "has_article and article.links"}
  # A linked article this device does not hold: greyed, "not on this device", never hidden.
  - {id: link_absent, primitive: FieldRow, of: article, per: link, present: "has_article and article.links and not article.held"}
  - id: body
    primitive: StateBlock
    of: body
    states:
      idle:             "body = idle"
      loading:          "body = pending"
      error:            "body = failed"
      refused:          "body = ok and body.kind = refused"
      not_on_this_node: "body = ok and body.kind = not_served"
      populated:        has_body
  # The body as text: markdown and plain text as text, HTML with its tags removed. Keyed by its article.
  - {id: body, primitive: Document, of: body, per: article, present: "has_body and not body.structured"}
  # "Structured data, N bytes" for an `application/json` body.
  - {id: structured, primitive: FieldRow, of: body, present: "has_body and body.structured"}
  - id: quality
    primitive: StateBlock
    of: quality
    states:
      idle:             "quality = idle"
      loading:          "quality = pending"
      error:            "quality = failed"
      refused:          "quality = ok and quality.kind = refused"
      not_on_this_node: "quality = ok and quality.kind = not_served"
      empty:            "quality = ok and quality.kind = composed and not quality.any"
      populated:        has_quality
  # One per axis: "average of N ratings", or a dash where no one rated it (L4).
  - {id: quality, primitive: Metric, of: quality, per: axis, present: has_quality, shown: "has_quality and quality.rated", sent: quality.rated}
  # "May include ratings later recanted or withdrawn.", while NodeCore does not filter them (CSD-136 section 1).
  - {id: quality_note, primitive: FieldRow, of: quality, present: has_quality}
  - id: claims
    primitive: StateBlock
    of: claims
    states:
      idle:             "claims = idle"
      loading:          "claims = pending"
      error:            "claims = failed"
      refused:          "claims = ok and claims.kind = refused"
      not_on_this_node: "claims = ok and claims.kind = not_served"
      empty:            "claims = ok and claims.kind = listed and not claims.any"
      populated:        has_claims
  # Who made the claim, on which axis, with what score; struck through when recanted.
  - {id: claim, primitive: Document, of: claims, per: claim, present: has_claims}
  # Beside a struck claim: the recant's reason and its date. Never removed.
  - {id: recant, primitive: Document, of: claims, per: claim, present: "has_claims and claims.recanted"}
  - id: corrected_by
    primitive: StateBlock
    of: corrected_by
    states:
      idle:             "corrected_by = idle"
      loading:          "corrected_by = pending"
      error:            "corrected_by = failed"
      refused:          "corrected_by = ok and corrected_by.kind = refused"
      not_on_this_node: "corrected_by = ok and corrected_by.kind = not_served"
      # The articles that correct this one; none draws no row and no sentence (section 2.1).
      populated:        has_fixes
  # "Corrected by: <headline>", one per correcting article.
  - {id: corrected_by, primitive: ItemRow, of: corrected_by, per: correction, present: "has_fixes and corrected_by.any"}
  - id: standing
    primitive: StateBlock
    of: standing
    states:
      idle:             "standing = idle"
      loading:          "standing = pending"
      error:            "standing = failed"
      refused:          "standing = ok and standing.kind = refused"
      not_on_this_node: "standing = ok and standing.kind = not_served"
      # "No one you trust has rated this publisher yet."
      empty:            "standing = ok and standing.kind = composed and not standing.rated"
      populated:        has_standing
  # "Publisher standing: average of N ratings".
  - {id: publisher_standing, primitive: Metric, of: standing, present: has_standing, shown: has_standing, sent: standing.rated}
  # "This rates reuters, not this article."
  - {id: standing_note, primitive: FieldRow, of: standing, present: has_standing}
```

```yaml csd5-draft:acts
acts:
  # The page asks on its own when it is opened, for the five reads the feed row's keys name. The model writes that as
  # two presses, one per part (section 2.1, the parts); neither is a control.
  - {id: load, present: "article = idle", effect: [{ask: article}, {ask: body}]}
  - {id: load_ratings, present: "quality = idle", effect: [{ask: quality}, {ask: claims}, {ask: corrected_by}]}
  # Once the record has named the publisher's key, the page asks for its standing, on its own; not a control.
  - {id: load_standing, present: "has_article and standing = idle", effect: [{ask: standing}]}
  # The article this one corrects, where this device holds it: opens this card for it, and this page is left.
  - {id: open_corrects, per: target, present: "has_article and article.corrects and article.corrects_held", effect: [{leave: true}]}
  # A linked article this device holds opens this card for it, and this page is left.
  - {id: open_link, per: link, present: "has_article and article.links and article.held", effect: [{leave: true}]}
  # An article that corrects this one opens this card for it, and this page is left.
  - {id: open_corrected_by, per: correction, present: "has_fixes and corrected_by.any", effect: [{leave: true}]}
```

```yaml csd5-draft:parts
crossings: []
parts:
  record:
    inputs: [article, body, standing]
    instances: [page, headline, article, past, publisher, byline, byline_key, section, published, valid_until, origin,
      corrects, corrects_absent, cite, link, link_absent, body, structured, standing, publisher_standing, standing_note,
      load, load_standing, open_corrects, open_link]
  ratings:
    inputs: [quality, claims, corrected_by]
    instances: [quality, quality_note, claims, claim, recant, corrected_by, load_ratings, open_corrected_by]
```

### 2.2 What the walked blocks leave out

* **Three of NodeCore's article axes.** `source_quality` is the publisher's,
  and section 1 keeps the publisher's standing out of the article's numbers;
  NodeCore's article reading carries it as an axis, one mean across every
  publisher named in rows about this article (`compose.rs:1527-1555`). `bias`
  is one mean across spectrum axes (`compose.rs:1405-1424`, `:1557-1560`),
  and the card rules "never a single good/bad colour"; a spectrum axis's own
  number comes with no count (`compose.rs:1318-1322`), which L4 and CSD-136
  section 1 refuse to draw. So the draft draws neither, and `quality.any`
  counts only the other axes. Whether the article's `source_quality` axis is
  drawn under the publisher's standing instead is open (section 6,
  question 4).
* **A topic bucket's number**, for CSD-136's reason (its section 2.2).
* **Rate this article and rate this publisher.** The card offers neither; CSD-136
  section 2.2 says why a rating cannot be modelled yet.
* **The old article's headline on a `corrects` row and the correcting
  article's on a `corrected_by` row.** Each is another article's record; the
  draft does not model reading it, and does not say what a row draws before
  it is read.
* **Save on a JSON body**, for CSD-136's reason (its section 6, question 4).
* **More than one citation, link, claim or correction at once, wording and
  layout.** The model checks one of each (`per:` instances are checked for
  one), and does not tell the six reads' words apart.

## 3. Contracts (who)

**There is no route for any read of this card.** CIRISServer v0.7.5 does not
link NodeCore (`Cargo.toml:123`: "ciris-node-core — folds in at Server 1.0"),
and none of the routes in its `python/ciris_server/routes.tsv` serves a news
article, its body, its quality, its claims, its corrections or a publisher's
standing. A path the node does not serve goes on to the node's AI assistant
where one is loaded (`src/compose.rs:1612-1626`, "THE BRAIN FALLBACK"); the
assistant hands it back, and the node answers 404 "no such route on this node
or its brain" (`src/proxy.rs:127-128`). A node with no AI assistant mounts no
fallback and answers a 404 with no body. Neither carries a reason id, so the
draft reads both as `not_served` (CSD-135 §3 reads the same path the same way).

| value | endpoint | owner | state |
|---|---|---|---|
| the article record | no route; NodeCore library function `build_news_payload` (`src/ingest.rs:337`) writes it and `ingest_news_article` (`:3300`) stores it, signed by the importing device (`:3201-3208`); Python exports `contribution` (`python.rs:249`) as a generic read by id | CIRISNodeCore; CIRISServer folds NodeCore at Server 1.0 | **missing.** The news builder is not exported to Python |
| the body bytes | `POST /v1/federation/content/{content_id}` `{peer_key_id, timeout_ms}`, owner session; 404 `CONTENT_MISS`, 503 `FETCH_FAILED`, 400 `INVALID_CONTENT_ID` (CIRISServer v0.5.255 `src/federation_surface.rs:581-690`), the route CSD-047 calls | CIRISServer | **0.5.x only.** No node on 0.6 or later serves it: v0.7.5's `routes.tsv` lacks it and `capabilities()` drops `fetch_content` (`src/federation_surface.rs:36-52`); CSD-047's gap `content-route-not-served` |
| per-article quality | no route; `compose_article_quality` with `sub_kind: news_article` (`src/compose.rs:1358`, the `news:` prefix at `:1383`), Python `article_quality` (`python.rs:323`) | CIRISNodeCore | **missing.** Output as CSD-136 §3; for news its axes include `source_quality` and `bias`, each one mean across its buckets (section 2.2) |
| claims and recants | no route; structural `recants` (`SCHEMA.md:1256`) | CIRISNodeCore | **missing**: no compose pairs a claim with its recant |
| publisher standing | no route and **no function**: `compose_article_quality` reads rows that target an article (`compose.rs:1338-1343`); nothing composes `news:source_quality:{publisher}` rows about a publisher's key | CIRISNodeCore (`FSD/CEWP.md:683`, "not yet done") | **missing** |
| "corrects" (forward link) | a member of the record: `topical_relations[]` with relation `corrects` (`ingest.rs:385-390`) | CIRISNodeCore | **missing** with the record |
| "corrected by" (reverse link) | no route and no function: the relation is only in each correcting article's payload, and no compose finds the articles whose `corrects` points here | CIRISNodeCore | **missing** |

## 4. Flow (how)

Every tag is `proposed:`, so this is the shape a flow will take, not one that
runs. Open an unbylined wire story past its validity:

```yaml
expect:
  state: populated
  visible: ["proposed:txt_news_headline", "proposed:txt_news_publisher", "proposed:txt_news_valid_until", "proposed:txt_news_past"]
  matches: {"proposed:txt_news_byline": "^No byline$"}
```

On a node without the routes, which is every node today:

```yaml
expect:
  visible: ["proposed:state_news_article__not_on_this_node", "proposed:state_news_standing__not_on_this_node"]
  absent:  ["proposed:state_news_standing__empty", "proposed:state_news_quality__empty"]
```

## 5. QA plan

Not drivable until a screen exists. From the day one does, the second flow above
runs on every node, since none serves the routes. When a route exists: one
article with `valid_until` in the past, one with a correction; assert the banner
and that the article is drawn under it, assert both directions of the
correction link, assert the publisher standing never appears inside the
article's quality block and no `source_quality` or `bias` number appears there,
assert a byline key draws as a key and nothing says "verified", and assert a
failed standing read draws its own error with the article still drawn.
Everything in this card is read from source; nothing was observed on a node.

## 6. Status and asks

Sketched. The page is written as a CSD5 draft (§2.1); no screen draws it.

Open questions, each with who decides:

1. CSD-136's open questions 1, 3, 4, 5 and 6 (the recanted-ratings footnote,
   a bucket's number, Save on a JSON body, which peer holds the bytes and
   which member says a link is held, and "No one you trust") hold here with
   `news:*` in place of `encyclopedia:*`, decided by the same owners.
2. **Who attests a news article: the publisher or the device that imported
   it.** CC 3.3.13 calls a `news_article` "publisher-attested"; NodeCore signs
   it as the importing device, and "'X wrote this' is an observation claim by
   the host" (`ingest.rs:3201-3208`). Until that is settled the page draws the
   publisher and the byline as the record's words and draws no "verified" mark,
   which the card first asked for on a byline key. Decides: CIRISConstitution
   (what attests a publisher's article) and CIRISNodeCore (whether a publisher
   or journalist key co-signs), then the client lead for any mark.
3. **Which correcting articles a node lists.** CC 3.2 shows an outside
   `corrects` row only where its author is in the reader's trust set
   (`part_3_the_namespace.md:1351`); nothing yet composes the list.
   Decides: CIRISNodeCore with the compose, CIRISServer with the route.
4. **The article's `source_quality` and `bias` axes.** NodeCore averages
   `source_quality` across publishers and `bias` across spectrum axes into one
   number each, and sends a bucket's number with no count. Whether the
   article's `source_quality` axis is drawn under the publisher's standing,
   and how `bias` is drawn per spectrum axis. Decides: CIRISNodeCore (a count
   per bucket, or a publisher's standing composed on its own), then the client
   lead.
5. **Where `valid_until` rides.** CC 2.1 makes it an envelope member, NodeCore
   a payload member (`ingest.rs:398-400`). Decides: CIRISConstitution and
   CIRISNodeCore.
6. **An article an AI assistant imported but did not write**: CSD-136's
   question 7, the same here.

Asks, one repo each:

* **CIRISNodeCore**: a compose for a publisher's standing (rows on
  `news:source_quality:{publisher}` about `publisher_key_id`), separate from
  article quality; a read of the articles that `corrects` a given article; a
  count per bucket of `bias` and `accuracy`; the CC 3.4.14 marking on the news
  record, which `build_news_payload` does not carry; CSD-136's asks for the
  claims compose and the recanted-ratings filter.
* **CIRISServer**: the news record, article quality, the correcting articles
  and publisher standing as routes at Server 1.0, each with refusals in the
  `{error, reason_id, detail}` envelope and a typed answer for "this node does
  not serve news" distinct from a failed read; and a content fetch on edition 2
  (CSD-047).
* **CIRISConstitution**: say who attests a `news_article` (section 6, question
  2) and where its `valid_until` rides (question 5).
