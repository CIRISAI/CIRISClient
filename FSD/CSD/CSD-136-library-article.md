# CSD-136 — Library: an encyclopedia article (body, revisions, corrections, citations, quality)

**CSD**: CSD-136 · **Standard**: CSD/3 (`CSD.md`); a CSD5 draft in §2.1, walked by `check_csd5_drafts.py` · **Origin**: the owner's request (2026-11-10) to fill the card set with the NodeCore and Registry screens
**Reads with**: CSD-135 (Feeds, where an article row opens this card), CSD-137 (News, the same item shape with a publisher), CSD-138 (Dictionary, which has no kind of its own), CSD-047 (fetch content by digest, the route that reached an article's bytes on 0.5.x and that no 0.6 or later node serves)
**Sources read**: first written against CIRISNodeCore `feat-scale-model-v0.7-fountain` @ `93b94e0` and CIRISServer `origin/main` @ `7af5d4eb` (2026-11-09). Re-read on 2026-12-21 against CIRISServer v0.7.5 (`d8beb4f`), CIRISServer v0.5.255 (`src/federation_surface.rs`, for the 0.5.x content fetch), CIRISAgent 3.0.13, CIRISConstitution at this repo's pin (`6fb9daef`) and this repo's `client/`. NodeCore's lines cited below were re-read at `93b94e0` (`src/compose.rs`, `src/ingest.rs`, `src/python.rs`, `SCHEMA.md`); `compose_article_quality` and `QualityReading` read the same on NodeCore `main` @ `6d6a4ac` (2026-12-08). CIRISServer v0.7.5 does not depend on NodeCore, so no server lockfile names a NodeCore revision
**Flow**: unwritten. No route serves article metadata or quality, and no screen exists

```yaml csd:stage
stage: sketched
owner: CIRISClient
```

## 1. Mission (why)

**A person reading an encyclopedia article can see its text, which revision it
is, what has been corrected and why, what it cites, and how the people this node
trusts rated it, with each rating's count beside it.**

Falsifiable:

* A recanted claim is struck through with its reason beside it, never removed
  (the Document primitive's rule, `packaging/csd5/ui_primitives.json`). In
  NodeCore a claim is a `scores` attestation about the article, not a sentence in
  the body: "structural `recants` on the specific scores attestation that carried
  the false claim (NOT the whole article — recants is per-claim)" (`SCHEMA.md:1256`).
  So the card strikes a rating or a stated claim row, and it never marks up the
  body text, because nothing in the payload points into it.
* A quality number is never shown without its attester count, and an axis with
  no attesters shows a dash, not 0 (law L4).
* The quality number is described as what it is: an **unweighted** mean
  (`compose.rs:1314`, "Unweighted mean of scores across all active
  attestations"), although the field is named `weighted_mean`. The card labels it
  "average of N ratings".
* Until NodeCore filters them, the card says that the average may include
  ratings that were later recanted or withdrawn: `compose_article_quality`'s own
  doc says "Withdrawn / recanted attestations are not filtered here"
  (`compose.rs:1355-1356`), and "active" there means only "not expired"
  (`compose.rs:43-44`). Showing a struck claim beside an average that still
  counts it, without saying so, would be the dishonest number L4 forbids.
* An article marked as made or changed by AI says so. CC 3.4.14 R1 makes
  `content_class:generated` and `generated_modified` mandatory on any
  Contribution carrying content, text included, and R2 makes an AI assistant's
  content attested under a key whose `identity_type` contains `agent`; its
  conformance paragraph says "the client renders agent-versus-human origin
  from the signed envelope" (`part_3_the_namespace.md:3334-3344` at the pin).
  The page draws the marking where the article carries one, and never "Not
  AI" where it carries none. That is CC's rule winning in the card, not a law
  of the gate: L10 is about Media, and this page draws none (section 2.1).
  NodeCore's encyclopedia payload carries no marking member
  (`build_encyclopedia_payload`, `ingest.rs:304-330`), so the marking is the
  `content_class` row or the attester's `identity_type`, and which member of
  an answer will carry it is not known (section 6).

## 2. Surface (what)

No `csd:surface` block yet: the screen does not exist (CSD-108's precedent). It is
a detail screen opened from a feed row (CSD-135) or a link from another article,
not a sidebar row.

```yaml
# csd:surface once the screen is declared in CIRISApp.kt
surface: null
flow_only: true
screen: LibraryArticle
entry: "an article row in CSD-135's feeds, or a references / see_also link in another article"
```

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:article_entity_key_id
    use: display-only
    type: string
    example: "wikipedia:article:einstein"
    renders: "the heading. `EncyclopediaArticleSource` has no title field (ingest.rs:78-116), so the heading is the slug after `:article:` with underscores and hyphens shown as spaces, and the full key id under it in monospace"
    tag: "proposed:txt_library_title"
  - ceg: x_private:article_project
    use: display-only
    type: string
    example: "wikipedia"
    renders: "'From Wikipedia, revision 1189912345, edited 3 Nov 2026', from `project`, `revision_id`, `edited_at` (ingest.rs:98-102)"
    tag: "proposed:txt_library_provenance"
  - ceg: x_private:article_body
    use: display-only
    type: string
    example: "Albert Einstein was a theoretical physicist…"
    renders: "the body, fetched by `content_sha256` and hashed before it is shown. text/markdown and text/plain render as text; text/html renders as text with tags removed until the client has a sanitiser it trusts (MEDIA_EDGE.md); application/json says 'Structured data, N bytes' and offers Save"
    tag: "proposed:doc_library_body.<contribution_id>"
  - ceg: x_private:article_revision
    use: display-only
    type: unconfirmed
    example: "revision 1189912345 · supersedes 1189800001"
    renders: "one row per revision in the `supersedes` chain, newest first, the current one marked. Opening an older one shows it with a banner 'An older revision'"
    tag: "proposed:doc_library_revision.<contribution_id>"
  - ceg: "encyclopedia:*"
    use: display-only
    type: unconfirmed
    example: "encyclopedia:accuracy:physics 0.2 by key:fc01…"
    renders: "a stated claim about the article: who said it, on which axis, with what score. A claim that has been recanted is drawn struck through, with the recanting row's reason beside it and its date"
    tag: "proposed:doc_library_claim.<attestation_id>"
  - ceg: x_private:recants
    use: display-only
    type: unconfirmed
    example: "Recanted 4 Nov 2026 by key:fc01…: 'misread the source'"
    renders: "the reason beside a struck claim. `recants` is a structural row type (registry `_meta.row_types.structural`), not a dimension family, which is why this is x_private"
    tag: "proposed:doc_library_recant.<attestation_id>"
  - ceg: x_private:cites_source
    use: display-only
    type: "enum[primary_source,external_url,doi,isbn,arxiv,caselaw]"
    example: "doi"
    renders: "one row per citation: its kind and its reference string, 'DOI 10.1002/andp.19053221004'. Six kinds, not five: `caselaw` is the sixth (ingest.rs:247-260). An unknown kind is shown verbatim. A URL is shown, never fetched by this card"
    tag: "proposed:doc_library_cite.<n>"
  - ceg: "topical_relation:{kind}"
    bind: {kind: see_also}
    use: display-only
    type: string
    example: "see_also → wikipedia:article:special_relativity"
    renders: "'See also' and 'References' lists of linked articles; a target this node does not hold is shown greyed with 'not on this device' rather than hidden"
    tag: "proposed:row_library_link.<target_key_id>"
  - ceg: "encyclopedia:*"
    use: display-only
    type: unconfirmed
    example: "accuracy 0.82 · average of 14 ratings"
    renders: "one Metric per axis (accuracy, completeness, NPOV_compliance, citation_quality), as 'average of N ratings'. An axis no one rated shows a dash. A topic bucket's number is not drawn: NodeCore sends a bucket's mean with no count (`buckets: HashMap<String, f64>`, compose.rs:1318-1322), and a number with no count is what section 1 refuses ('A quality number is never shown without its attester count') (section 2.2). A footnote, until NodeCore filters them: 'May include ratings later recanted or withdrawn.'"
    tag: "proposed:stat_library_quality.<axis>"
  - ceg: "content_class:{class}"
    bind: {class: generated}
    use: display-only
    type: "enum[generated,generated_modified]"
    example: "generated"
    renders: "a chip under the heading of an article marked as made or changed by AI: 'Made with AI' for `content_class:generated`, 'Changed with AI' for `content_class:generated_modified`, and the first also for an article attested under an AI assistant's key, one whose `identity_type` contains `agent` (CC 3.4.14 R1 and R2). An article with no marking draws no chip and never says 'Not AI'. The words are CSD-135's proposal and no key holds them yet"
    tag: "proposed:chip_library_origin"
  - ceg: "encyclopedia:*"
    use: emit
    type: unconfirmed
    example: 0.8
    renders: "Rate this article: an axis, a score from 0 to 1, and an optional topic. Not in the draft (section 2.2): the scope a rating is placed at is not ruled, and CC's cell for `encyclopedia:*` attest confirms it only where it widens (`transitions.json`: confirm `if_widens`, widens `by_scope`), so whether a ConfirmSheet stands in front of it depends on that scope (L6). The score range is not stated in NodeCore and is assumed 0 to 1 until it is"
    tag: "proposed:btn_library_rate"
```

**Registry findings.** `encyclopedia:*` and `topical_relation:{kind}` are
registered (the vendored registry at the pin, `client/ceg/namespace_registry.json`,
owned by CIRISNodeCore; CC 3.1.9, CC 3.3.11). Three things NodeCore names are not:

* `cites_source:{kind}`, the dimension NodeCore names for citations
  (`ingest.rs:113`). At the pin CC answers this one: `cites_source` is a
  canonical **kind** of `topical_relation:{kind}` (CC 3.3.11's table), not a
  family of its own, so a citation row is `topical_relation:cites_source`
  plus its version segment, and a citation's own kind (`doi`, `isbn`, ...)
  has no segment there. A row named `cites_source:{kind}` would be refused
  `namespace_family_unregistered` (CC 3.1.7 R1, `part_3_the_namespace.md:677`).
  The model wins in this card: it reads citations from
  the article record (section 2.1) and names no `cites_source:` family.
  **CIRISNodeCore** should emit the registered shape, or ask CIRISConstitution
  for a segment that carries the citation's kind.
* The relation's shape. NodeCore documents
  `topical_relation:{relation}:{target_key_id}` (`ingest.rs:107-108`); the
  registry declares `topical_relation:{kind}` (two segments), and CC 3.1.7 R3
  requires one trailing version segment on every scored dimension
  (`part_3_the_namespace.md:712`). A third segment holding a key id is not in
  the family. In this code the relations live only in the payload's
  `topical_relations[]` (`ingest.rs:318`); the separate `scores` row per
  relation is described as "Phase 2B" and is not emitted. **CIRISNodeCore**
  and **CIRISConstitution** must agree the shape before Phase 2B emits it.
* The NodeCore quality dimensions (`encyclopedia:accuracy:{topic}` and the rest,
  `SCHEMA.md:1144`) carry no version segment, which CC 3.1.7 R3 requires of
  every scored dimension: a row so named is refused `missing_version_segment`.

```yaml csd:states
populated: {tag: "proposed:state_library_article", renders: "the heading, provenance, body, then claims, citations, links and quality, each its own block"}
empty:     {tag: "proposed:state_library_quality__empty", renders: "'No one you trust has rated this article yet.' This is the quality read answering with no axes; the article itself is never 'empty'"}
loading:   {tag: "proposed:state_library_article__loading", renders: "the heading from the feed row while the body and quality reads are in flight; no quality numbers and no empty sentence"}
error:     {tag: "proposed:state_library_article__error", renders: "each read draws its own block, so a failure of one is never drawn as another's empty: the article record could not be read (`state_library_article__error`); the body could not be fetched, or its bytes do not match its digest (`state_library_body__error`, nothing shown; CSD-007's rule, 'a digest mismatch is a failed read', so the two are one state with their own words). A fetch the node answered with a reason (0.5.x `CONTENT_MISS`, 'No device you can reach holds these bytes') is `state_library_body__refused`, in the node's words. None is drawn as empty"}
not_on_this_node: {tag: "proposed:state_library_article__not_on_this_node", renders: "'This device can't show encyclopedia articles yet.' A 404 with no reason id, which is every node today (section 3), drawn on each block whose read answered so; never the empty sentence"}
```

### 2.1 The page as a function of its inputs (a CSD5 draft)

This section writes the page as the three CSD/5 blocks of `FSD/CSD5.md`: what
the page reads, what it draws in each state, and what a person can do there.
Nothing in `client/` draws this card (the code gap `library-article-not-built`
below), so it cannot be gated. The blocks are under draft fences and
`packaging/check_csd5_drafts.py` walks them, held to the laws a gated card is
held to. A draft has no TLA+ module and no cases. The blocks move into gated
fences when a screen is built and its Kotlin file is named in the view.

**What was read, and what was not.** Everything here was read from source, at
the versions in the header. Nothing was observed on a running node, and no node
of any version serves an article record, its quality, its revisions or its
claims to observe.

* **Five reads, each its own block.** The card's states rule that a failure of
  one part is never drawn as another's empty, so the article record, the body,
  the revisions, the quality and the claims are five reads with five
  StateBlocks. Citations and linked articles are members of the record
  (`citations[]`, `topical_relations[]`, `ingest.rs:111-115`), so they are drawn
  under it. The page asks all five when it is opened (`load`); the body's digest
  comes with the row the page was opened from (CSD-135).
* **Three answers each, as CSD-135 reads them.** An answer (`shown`, `fetched`,
  `composed`, `listed`); `refused`, a refusal by its reason id; `not_served`, a
  404 with no reason id. No node serves any of the five (section 3), so every
  node answers `not_served` today and each block draws `not_on_this_node`. Each
  value is backed by its code gap and leaves the model when a server serves the
  route. The body's refusal is keyed on `error`, the member the 0.5.x fetch
  answers with (`{error: "CONTENT_MISS", ...}`, CIRISServer v0.5.255
  `src/federation_surface.rs:581-690`); the others on `reason_id`, the envelope
  CIRISServer's routes use (v0.7.5 `src/accord_invoke.rs:91-95`).
* **A digest mismatch is a failed read** (CSD-007): bytes that do not hash to
  the digest are bytes that could not be read, so the body's `error` covers
  both, with its own words for each (wording is not modelled).
* **The body is drawn as text** (a `Document`), and JSON as "Structured data,
  N bytes" (`structured`). HTML is drawn with its tags removed, so an article
  draws no image, and L10, which is about Media, does not arise on this page.
  CC 3.4.14 does: `origin`, the article's AI marking (section 1), a Chip with the words of
  section 2's `csd:shows` ("Made with AI" or "Changed with AI", proposed), present
  only where the article carries a marking: a `content_class` token, or an attester
  whose `identity_type` contains `agent`, which sends no token at all. The card
  first written did not draw it; the draft does because CC's conformance
  paragraph makes the client render that origin, as CSD-135 does on its rows.
  The walk does not check it by any law.
* **Older revisions.** `viewing` is the revision the body is drawn from. A
  revision row opens an older revision (`open_older`): the body is asked again
  for it and the banner `older` is drawn. The current revision's row, which the
  card marks, opens it again (`open_current`). The body is taken over
  `viewing`, so a body fetched for one revision is never drawn under the other
  (L11). The card says nothing of the record, the quality or the claims of an
  older revision; they are the article's, and are not asked again.
* **Quality.** One Metric per axis, a number only where the axis was rated and
  a dash where it was not (L4, section 1); `empty` is the node's answer with no
  axis at all. The footnote `quality_note` is drawn under every reading while
  NodeCore counts recanted and withdrawn ratings (section 1).
* **Claims and recants.** A claim is a rating row about the article, not a
  sentence of the body (section 1). A recanted claim is drawn struck through,
  with the recant's reason beside it (`recant`), never removed (the registry's
  Document note).
* **Links.** A linked article this node holds opens this card for that article
  (`open_link`, which leaves this page); one it does not hold is drawn greyed,
  with "not on this device" (`link_absent`), and opens nothing. Which answer
  member says a target is held is not settled (section 6).
* **No control of its own beyond those.** The card rules no retry and no
  refresh, so the page asks its reads once when it is opened, and a page whose
  reads have answered has nothing to press but its rows and links; the way back
  is the shell's (CSD-149). `terminal:` says so.
* **The slot tags the card first proposed are not derivable.** A Document's
  `claim`, `recant`, `revision` and `cite` slots take the key of the instance
  they belong to (`check_csd5.py` derives a slot's tag with its instance's
  key), and the body's key is its revision, so `doc_library_body__claim.<id>`
  would be one tag for every claim of a revision. A slot also has no guard of
  its own, so a recant could not be drawn only where a claim was recanted. The
  draft draws each as its own keyed
  Document (`doc_library_claim.<id>`, `doc_library_recant.<id>`,
  `doc_library_revision.<id>`, `doc_library_cite.<n>`), and section 2's
  proposed tags are these. The body is keyed too, by the revision it is the
  body of (`doc_library_body.<id>`), since a Document is keyed.
* **The `where:` lines are the reads' own consistency** (a value of an item is
  at rest where there is no item to have it), and none is a claim about a
  server: no server serves any of the five reads.

```yaml csd:code_gaps
- id: library-article-not-built
  card: 'a page that draws one encyclopedia article: its heading, its provenance, its AI marking, its citations and its linked articles, from the article record (the draft''s read `article`)'
  code: 'no screen draws this card and no client call reads an article record: CIRISApp.kt declares no screen for it, the route map has no article route, and no server serves one (CIRISServer v0.7.5 does not link NodeCore, Cargo.toml:123; build_encyclopedia_payload is not exported to Python). So the read `article` is `via: none` and carries `kind = not_served`'
  issue: 'CIRISClient#737'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_library_article'
  blocked_on: 'CIRISServer: NodeCore folds in at Server 1.0 (Cargo.toml, the ciris-node-core line), then a route for the article record; then a screen here'
- id: article-body-not-fetched
  card: 'the article body, fetched by its digest and hashed before it is drawn (the draft''s read `body`)'
  code: 'no screen fetches an article body. The client''s one content fetch, fetchFederationContent (POST /v1/federation/content/{content_id}, CSD-047), is called by no screen of this card, and no node on 0.6 or later serves it: CIRISServer v0.7.5 routes.tsv lacks it and capabilities() drops fetch_content (src/federation_surface.rs:36-52). So the read `body` is `via: none` and carries `kind = not_served`'
  issue: 'CIRISClient#737'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_library_body'
  blocked_on: 'CIRISServer: serve a content fetch on edition 2 (CSD-047, gap content-route-not-served); then a screen here'
- id: article-quality-not-read
  card: 'the article''s quality, one average per axis with its count of ratings (the draft''s read `quality`)'
  code: 'no client call reads it and no route serves it: NodeCore composes it (compose_article_quality, src/compose.rs:1358 at 93b94e0; Python article_quality, src/python.rs:323), and CIRISServer v0.7.5 does not link NodeCore. So the read `quality` is `via: none` and carries `kind = not_served`'
  issue: 'CIRISClient#737'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_library_quality'
  blocked_on: 'CIRISServer: a route for NodeCore''s article quality once NodeCore folds in (Server 1.0)'
- id: article-revisions-not-composed
  card: 'the revisions of an article, its supersedes chain newest first (the draft''s read `revisions`)'
  code: 'no client call reads it, no route serves it and no NodeCore compose walks the chain (SCHEMA.md:1254 names the structural supersedes; compose.rs at 93b94e0 has no such compose). So the read `revisions` is `via: none` and carries `kind = not_served`'
  issue: 'CIRISClient#737'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_library_revisions'
  blocked_on: 'CIRISNodeCore: a compose that returns an article''s revision chain; then CIRISServer: a route for it'
- id: article-claims-not-composed
  card: 'the claims made about an article, each paired with its recant where one stands (the draft''s read `claims`)'
  code: 'no client call reads it, no route serves it and no NodeCore compose pairs a claim with its recant (SCHEMA.md:1256 names the per-claim recants; compose.rs at 93b94e0 has no such compose). So the read `claims` is `via: none` and carries `kind = not_served`'
  issue: 'CIRISClient#737'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_library_claims'
  blocked_on: 'CIRISNodeCore: a compose that returns an article''s claims with their recants; then CIRISServer: a route for it'
```

```yaml csd5-draft:inputs
local:
  # The revision the body is drawn from: the current one, or an older one opened from its row.
  viewing: {type: enum, values: [current, older]}
reads:
  # The article record: NodeCore's `external_content` payload for an `encyclopedia_article`
  # (`build_encyclopedia_payload`, src/ingest.rs:284 at 93b94e0): project, revision_id, edited_at (:98-102),
  # its `topical_relations[]` and `citations[]` (:111-115). Its AI marking (CC 3.4.14) is not a member of that
  # payload (:304-330); it is a `content_class` row or the attester's `identity_type`, and which member of an answer
  # will carry it is not known (section 6). No server serves it
  # and no client call makes it (section 3). Answers: `shown`, the record; `refused`, by its reason id;
  # `not_served`, a 404 with no reason id, which every node answers today.
  article:
    via: none
    gap: library-article-not-built
    of: []
    carries:
      kind:      {type: enum, values: [shown, refused, not_served], keyed_on: reason_id}
      # The article is marked as made or changed by AI: `content_class:generated` or `generated_modified`,
      # or an attester whose `identity_type` contains `agent` (CC 3.4.14 R1, R2).
      generated: {type: bool, facet: data}
      # It lists at least one citation.
      cites:     {type: bool, facet: data}
      # It lists at least one linked article (`see_also`, `references`).
      links:     {type: bool, facet: data}
      # This linked article is held on this node. Which answer member says so is not settled (section 6).
      held:      {type: bool, facet: data}
    where:
      # Only a record has a marking, citations or links.
      - "article.kind = shown or (not article.generated and not article.cites and not article.links)"
      # A link is held only where there is a link.
      - "article.links or not article.held"
  # The body's bytes, by the digest of the revision in `viewing`, hashed before they are drawn. On 0.5.x the
  # client's call was POST /v1/federation/content/{content_id} (fetchFederationContent, CSD-047), answering
  # 404 `CONTENT_MISS`, 503 `FETCH_FAILED` and 400 `INVALID_CONTENT_ID` in the `error` member (CIRISServer
  # v0.5.255 src/federation_surface.rs:581-690). No node on 0.6 or later serves it (section 3).
  # Answers: `fetched`; `refused`, by its `error` id; `not_served`, a 404 with no reason id.
  # Bytes that do not hash to the digest are a failed read (CSD-007).
  body:
    via: none
    gap: article-body-not-fetched
    of: [viewing]
    carries:
      kind:       {type: enum, values: [fetched, refused, not_served], keyed_on: error}
      # The body is `application/json`: drawn as "Structured data, N bytes", not as text.
      structured: {type: bool, facet: data}
    where:
      - "body.kind = fetched or not body.structured"
  # The article's quality, NodeCore's `compose_article_quality` (src/compose.rs:1358 at 93b94e0):
  # `quality{axis: {weighted_mean, attester_count, buckets}}`, an axis present only where it was rated
  # (:1313-1335). Answers: `composed`, maybe with no axis; `refused`, by its reason id; `not_served`.
  quality:
    via: none
    gap: article-quality-not-read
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
  # The revisions, the article's `supersedes` chain newest first (SCHEMA.md:1254). No compose walks it.
  # Answers: `listed`, the chain, which always holds the current revision; `refused`; `not_served`.
  revisions:
    via: none
    gap: article-revisions-not-composed
    of: []
    carries:
      kind:  {type: enum, values: [listed, refused, not_served], keyed_on: reason_id}
      # The chain holds a revision older than the current one.
      older: {type: bool, facet: data}
    where:
      - "revisions.kind = listed or not revisions.older"
  # The claims about the article, each a `scores` row on `encyclopedia:*` paired with the `recants` that
  # retracts it, where one stands (SCHEMA.md:1256). No compose pairs them.
  # Answers: `listed`, maybe none; `refused`; `not_served`.
  claims:
    via: none
    gap: article-claims-not-composed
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
defs:
  has_article:   "article = ok and article.kind = shown"
  has_body:      "body = ok and body.kind = fetched"
  has_quality:   "quality = ok and quality.kind = composed and quality.any"
  has_revisions: "revisions = ok and revisions.kind = listed"
  has_claims:    "claims = ok and claims.kind = listed and claims.any"
terminal: "article != idle"
terminal_why: "CSD-136 section 2.1, No control of its own beyond those: the page asks its reads once when it is opened and the card rules no retry or refresh; the way back is the shell's (CSD-149)"
```

```yaml csd5-draft:view
flow: library
kotlin: []
instances:
  - {id: page, primitive: CardShell}
  # The heading: the slug of the article's key id, with the key id under it, from the row the page was opened
  # from (CSD-135). `EncyclopediaArticleSource` has no title (ingest.rs:78-116). Not a read.
  - {id: title, primitive: FieldRow}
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
  # "From Wikipedia, revision 1189912345, edited 3 Nov 2026".
  - {id: provenance, primitive: FieldRow, of: article, present: has_article}
  # The AI marking the article carries, in the words of csd:shows (CC 3.4.14 R1, R2). None, and never "Not AI", where
  # it carries none.
  - {id: origin, primitive: Chip, of: article, present: "has_article and article.generated"}
  - {id: cite, primitive: Document, of: article, per: cite, present: "has_article and article.cites"}
  - {id: link, primitive: ItemRow, of: article, per: link, present: "has_article and article.links"}
  # A linked article this node does not hold: greyed, "not on this device", never hidden.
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
  # The body as text: markdown and plain text as text, HTML with its tags removed.
  # Keyed by the revision it is the body of (a Document is keyed).
  - {id: body, primitive: Document, of: body, per: revision, present: "has_body and not body.structured"}
  # "Structured data, N bytes" for an `application/json` body.
  - {id: structured, primitive: FieldRow, of: body, present: "has_body and body.structured"}
  # "An older revision", above the body while an older revision is open.
  - {id: older, primitive: FieldRow, present: "viewing = older"}
  - id: revisions
    primitive: StateBlock
    of: revisions
    states:
      idle:             "revisions = idle"
      loading:          "revisions = pending"
      error:            "revisions = failed"
      refused:          "revisions = ok and revisions.kind = refused"
      not_on_this_node: "revisions = ok and revisions.kind = not_served"
      populated:        has_revisions
  # One row per revision, newest first, the current one marked.
  - {id: revision, primitive: Document, of: revisions, per: revision, present: has_revisions}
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
  # "May include ratings later recanted or withdrawn.", while NodeCore does not filter them (section 1).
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
```

```yaml csd5-draft:acts
acts:
  # The page asks on its own when it is opened, for all five. The model writes that as a press; it is not a control.
  - {id: load, present: "article = idle", effect: [{ask: article}, {ask: body}, {ask: quality}, {ask: revisions}, {ask: claims}]}
  # An older revision's row opens it: the body is asked again for that revision.
  - {id: open_older, per: revision, present: "has_revisions and revisions.older and viewing = current", effect: [{set: {viewing: older}}, {ask: body}]}
  # The current revision's row, which the card marks, opens it again.
  - {id: open_current, present: "has_revisions and viewing = older", effect: [{set: {viewing: current}}, {ask: body}]}
  # A linked article this node holds opens this card for it, and this page is left.
  - {id: open_link, per: link, present: "has_article and article.links and article.held", effect: [{leave: true}]}
```

### 2.2 What the walked blocks leave out

* **Rate this article** (section 2's `btn_library_rate`). A rating is a
  `scores` row on `encyclopedia:*`, and CC's cell for its attest confirms it
  only where it widens (`transitions.json`: confirm `if_widens`, widens
  `by_scope`). The card rules no scope for it, so whether a ConfirmSheet stands
  in front of it cannot be decided, and the card as first written ("Sent only
  from a ConfirmSheet that names the axis and score") holds only for a rating
  placed wider than where it is entered: one signed only at `self` widens
  nothing and has no ConfirmSheet in front of it.
  Its dimension as NodeCore names it would also be refused for want of a
  version segment (section 2), and its score range is unstated. The draft has
  no write for it (section 6, question 2).
* **Dispute a quality reading** (section 3's `dispute_quality`): spec only.
* **Save on a JSON body.** The card offers Save, and does not say where it
  saves or whether it writes a row. Not modelled (section 6, question 4).
* **A topic bucket's number.** NodeCore sends a bucket's mean with no count
  (`compose.rs:1318-1322`), so drawing it would break section 1's rule that
  a quality number is never shown without its attester count. The draft
  draws no bucket (section 6, question 3).
* **More than one revision, claim, citation or link at once, wording and
  layout.** The model checks one of each (`per:` instances are checked for one),
  and does not tell the five reads' words apart.
* **The record, quality and claims of an older revision.** The card does not
  say whether they follow `viewing`; the draft keeps them the article's.

## 3. Contracts (who)

**There is no route for the article record or its quality.** CIRISServer
v0.7.5 does not link NodeCore (`Cargo.toml:123`: "ciris-node-core — folds in at
Server 1.0"), and none of the routes in its `python/ciris_server/routes.tsv`
serves an article, its body, its revisions, its claims or its quality. A path
the node does not serve goes on to the node's AI assistant where one is loaded
(`src/compose.rs:1612-1626`, "THE BRAIN FALLBACK"); the assistant hands it back,
and the node answers 404 "no such route on this node or its brain"
(`src/proxy.rs:127-128`). A node with no AI assistant mounts no fallback and
answers a 404 with no body. Neither carries a reason id, so the draft reads
both as `not_served` (CSD-135 §3 reads the same path the same way).

| value | endpoint | owner | state |
|---|---|---|---|
| the article record (source fields, relations, citations) | no route; NodeCore library function `build_encyclopedia_payload` (`src/ingest.rs:284`) writes it and `ingest_encyclopedia_article` (`:3276`) stores it; Python exports `contribution` (`python.rs:249`) as a generic read by id | CIRISNodeCore; CIRISServer folds NodeCore at Server 1.0 | **missing.** The encyclopedia builder is not exported to Python |
| the body bytes | `POST /v1/federation/content/{content_id}` `{peer_key_id, timeout_ms}`, owner session; 404 `CONTENT_MISS`, 503 `FETCH_FAILED`, 400 `INVALID_CONTENT_ID` (CIRISServer v0.5.255 `src/federation_surface.rs:581-690`), the route CSD-047 calls | CIRISServer | **0.5.x only.** No node on 0.6 or later serves it: v0.7.5's `routes.tsv` lacks it and `capabilities()` drops `fetch_content` (`src/federation_surface.rs:36-52`); CSD-047's gap `content-route-not-served`. Where it was served it fetched from one named peer, so a screen also needs to know which peer holds the bytes, which nothing on this card says (section 6, question 5) |
| revisions | no route; structural `supersedes` (`SCHEMA.md:1254`) | CIRISNodeCore | **missing**: no compose walks the chain |
| claims and recants | no route; structural `recants` (`SCHEMA.md:1256`) | CIRISNodeCore | **missing**: no compose pairs a claim with its recant |
| quality | no route; `compose_article_quality` (`src/compose.rs:1358`), Python `article_quality` (`python.rs:323`) | CIRISNodeCore | **missing.** Output `{article_key_id, sub_kind, quality{axis: {weighted_mean, attester_count, buckets}}, computed_at}` (`compose.rs:1313-1335`) |
| rate an article | no route; a `scores` row on `encyclopedia:*` | CIRISNodeCore / CIRISServer | **missing** |
| dispute a quality reading | spec only: `dispute_quality` (`FSD/MEDIA_SHARING.md:1275`) | CIRISNodeCore | **missing** |

## 4. Flow (how)

Every tag is `proposed:`, so this is the shape a flow will take, not one that
runs. Open an article from the Global feed:

```yaml
expect:
  state: populated
  visible: ["proposed:txt_library_title", "proposed:txt_library_provenance", "proposed:doc_library_body.*"]
  each: {of: "proposed:stat_library_quality.*", matches: "^(—|[01](\\.[0-9]+)? · average of [0-9]+ ratings?)$"}
```

On a node without the routes, which is every node today:

```yaml
expect:
  visible: ["proposed:state_library_article__not_on_this_node", "proposed:state_library_quality__not_on_this_node"]
  absent:  ["proposed:state_library_quality__empty", "proposed:state_library_claims__empty"]
```

## 5. QA plan

Not drivable until a screen exists. From the day one does, the second flow above
runs on every node, since none serves the routes. When a route exists: one
article with two ratings on `accuracy`, one of them recanted. Assert the claim
row is struck with the reason beside it, and assert what the average shows: if
NodeCore still counts the recanted rating, the footnote must be present. Assert
an axis no one rated draws a dash and never 0; a body whose bytes do not hash to
its digest draws the body's error state and no text; an older revision draws
the banner and its own body, and opening the current row again drops it; an
article marked `content_class:generated` draws its AI chip and an unmarked one
draws none. Everything in this card is read from source; nothing was observed
on a node.

## 6. Status and asks

Sketched. The page is written as a CSD5 draft (§2.1); no screen draws it.

Open questions, each with who decides:

1. **Hide quality until NodeCore filters recanted rows, or footnote it.** The
   card footnotes it, because hiding a number the node sends is its own kind of
   claim. Decides: the client lead.
2. **Where a rating is placed** (its `cohort_scope`), and so whether Rate is
   confirmed (CC's `encyclopedia:*` attest cell: confirm `if_widens`, widens
   `by_scope`); its versioned dimension; its score range. Decides: the client
   lead for the placement, CIRISNodeCore for the dimension and the range.
3. **A topic bucket's number**, which NodeCore sends with no count. Decides:
   CIRISNodeCore (send a count per bucket), then the client lead (draw it).
4. **Save on a JSON body**: where it saves, and whether it writes a row (a
   file on this device, or a `file:{version}` row through CSD-007). Decides:
   the client lead.
5. **Which peer holds an article's bytes, and which answer member says a
   linked article is held on this node.** Neither the 0.5.x fetch (one named
   peer) nor NodeCore's record answers either. Decides: CIRISServer, with the
   content route it serves on edition 2.
6. **"No one you trust has rated this article yet."** `compose_article_quality`
   averages every active rating the node holds for the article
   (`compose.rs:1358`), with no filter by trust; the sentence is true only in
   so far as the node admits ratings by trust (CSD-135's depth). Decides: the
   client lead, for the words.
7. **An article an AI assistant imported but did not write.** CC 3.4.14's
   conformance paragraph reads every Contribution an AI assistant attests as
   machine-origin by construction, and R4 says what was not generated is not
   marked. An encyclopedia article an AI assistant carried in from a human
   project would draw "Made with AI" under the first. Whether such an article
   is marked, and which member of an answer carries the marking, is not
   settled. Decides: CIRISConstitution for the marking, CIRISNodeCore for the
   member, the client lead for the words.

Asks, one repo each:

* **CIRISNodeCore**: filter withdrawn and recanted `scores` rows in
  `compose_article_quality`; rename `weighted_mean` or weight it; state the score
  range; send a count with each bucket; add a title to
  `EncyclopediaArticleSource` or say the slug is the title; a compose that
  returns an article with its revision chain and its claims paired with their
  recants; emit citations and relations in the registered shape
  (`topical_relation:{kind}` with `cites_source` as a kind, plus the version
  segment) and version the quality dimensions (CC 3.1.7 R3); give the
  article record its CC 3.4.14 marking (its `content_class:generated` or
  `generated_modified`, and whether its attester's `identity_type` contains
  `agent`), which `build_encyclopedia_payload` does not carry; export
  `build_encyclopedia_payload` to Python if the AI assistant is meant to write
  articles.
* **CIRISServer**: routes for the article record, its quality, its revisions and
  its claims once NodeCore folds in (Server 1.0), each with refusals in the
  `{error, reason_id, detail}` envelope and a typed answer for "this node does
  not serve articles" distinct from a failed read; and a content fetch on
  edition 2 (CSD-047).
* **CIRISConstitution**: say whether a citation's own kind (`doi`, `isbn`, ...)
  gets a segment of `topical_relation:cites_source`, and settle the shape of
  `topical_relation` (two segments plus version, or three with a target).
