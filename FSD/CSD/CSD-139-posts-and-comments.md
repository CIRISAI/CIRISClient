# CSD-139 — Posts and comments (a blog post, the comments on it, and the replies to those)

**CSD**: CSD-139 · **Standard**: CSD/3 (`CSD.md`); a CSD5 draft in §2.1, walked by `check_csd5_drafts.py` · **Origin**: the owner's request (2026-11-10) to fill the card set with the NodeCore and Registry screens
**Reads with**: CSD-135 (Feeds, where a post row or a comment's row opens this card), CSD-136 (Library: body, quality and recants are drawn the same way), CSD-091 and CSD-110 (chats: a different object, §1), CSD-065 (Moderation)
**Sources read**: first written against CIRISNodeCore `feat-scale-model-v0.7-fountain` @ `93b94e0` and CIRISServer `origin/main` @ `7af5d4eb` (2026-11-09). Re-read on 2026-12-21 against CIRISServer v0.7.5 (`d8beb4f`), CIRISAgent 3.0.13, CIRISConstitution at this repo's pin (`6fb9daef`), CIRISNodeCore `main` @ `6d6a4ac` (2026-12-08; `src/ingest.rs`, `src/compose.rs`, `src/python.rs` and `SCHEMA.md` are byte-identical there and at `93b94e0`, so the lines cited below read the same at both) and this repo's `client/`. CIRISServer v0.7.5 does not depend on NodeCore, so no server lockfile names a NodeCore revision
**Flow**: unwritten. No route and no screen

```yaml csd:stage
stage: sketched
owner: CIRISClient
```

## 1. Mission (why)

**A person can read a post, see who wrote it and where it was first published,
read the comments on it as a thread, and tell a comment from a reply.**

Falsifiable:

* A comment is drawn under the post it `comments_on`, and a reply under the
  comment it `replies_to` (`src/ingest.rs:814-816`, `:227-228`). A comment
  whose post this node does not hold is still drawn, under "On a post not on
  this device", never dropped. A reply whose comment this node does not hold is
  still drawn, with "Replying to a comment not on this device".
* A post shows where it came from. NodeCore's posts and comments are
  **imported**: a blog post is "imported from Medium / Substack / personal blogs /
  Tumblr / LiveJournal" (`ingest.rs:809-810`) with a required `platform`,
  `blog_id`, `author_handle` and `post_title` (`ingest.rs:1768-1778`), and a
  comment is "a Contribution (chat_message OR blog_post depending on platform
  conventions)" citing the post (a test's comment, `ingest.rs:4126-4128`; CC
  3.3.13: "typically `chat_message`"), a `chat_message` being "imported from
  Discord / Slack / Twitter / iMessage / SMS / XMPP / IRC" (`ingest.rs:738-740`). The card says
  "First published on substack by @handle", and it does not present an
  imported post as written here.
* An author handle is the platform's string. Only `author_key_id` (optional,
  `BlogPostSource`, `ingest.rs:842`) ties it to a CIRIS key, and the card marks a
  post as from a known key only when that field is present.
* A post or a comment marked as made or changed by AI says so. CC 3.4.14 R1
  makes `content_class:generated` and `generated_modified` mandatory on any
  Contribution carrying content, text included, and R2 makes an AI assistant's
  content attested under a key whose `identity_type` contains `agent`; its
  conformance paragraph says "the client renders agent-versus-human origin from
  the signed envelope" (`part_3_the_namespace.md:3334-3344` at the pin). The
  page draws the marking where the post or comment carries one, and never "Not
  AI" where it carries none. That is CC's rule winning in the card, as on
  CSD-135 and CSD-136, not a law of the gate: L10 is about Media, and this page
  draws none (section 2.1). NodeCore's blog and chat payloads carry no marking
  member (`build_blog_payload`, `ingest.rs:1756-1830`; `build_chat_payload`,
  `:1684-1752`), so which member of an answer will carry it is not known
  (section 6).

**These are not the client's chats.** CSD-091 and CSD-110 are CIRISServer room
messages, drawn as `chat:*` rows (CSD-091 §2). NodeCore's
`chat_message` is a record of a message from another platform. They share a
family prefix (`chat:*`, registered at CC 3.1.9) and a word, and nothing else. A
person cannot write a native comment here today: no kind is defined for a
comment authored on CIRIS, and whether that is a `chat_message` with a new
platform tag or a room message is undecided (§6, question 1).

## 2. Surface (what)

No `csd:surface` block yet (CSD-108's precedent). A detail screen opened from a
feed row: a post's row, or the row of a `chat_message` that comments on a post
(CSD-135 §2.1, `entries.opens`), which opens the page of the post it names.

```yaml
# csd:surface once the screen is declared in CIRISApp.kt
surface: null
flow_only: true
screen: Post
entry: "a post row in CSD-135's feeds, or the row of a comment on a post"
```

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:post_title
    use: display-only
    type: string
    example: "On coherence"
    renders: "the heading (`post_title`, required), from the post record. Not from the feed row: NodeCore's feed row carries no label for a blog post (`display_label` reads `headline`, `title` or `version_tag`, never `post_title`; compose.rs:1269-1280, CSD-135 §2)"
    tag: "proposed:txt_posts_title"
  - ceg: x_private:post_origin
    use: display-only
    type: string
    example: "substack · @ericmoore · https://ericmoore.substack.com/p/on-coherence"
    renders: "'First published on substack by @ericmoore, 15 May 2026', from `platform`, `author_handle`, `published_at`; the canonical `post_url` is its own line, shown as text and opened only by an explicit tap that says it leaves the app"
    tag: "proposed:txt_posts_origin"
  - ceg: x_private:post_url
    use: display-only
    type: string
    example: "https://ericmoore.substack.com/p/on-coherence"
    renders: "the canonical URL as text; a tap that says it leaves the app opens it. Nothing where it is blank (`build_blog_payload` does not require it, ingest.rs:1756-1779)"
    tag: "proposed:txt_posts_url"
  - ceg: x_private:post_author_key_id
    use: display-only
    type: string
    example: "author-key-eric"
    renders: "a mark that the post is from a known key, only where `author_key_id` is present (ingest.rs:842, :1796-1798). No mark, and no 'unknown author', where it is absent"
    tag: "proposed:chip_posts_known_key"
  - ceg: x_private:post_body
    use: display-only
    type: string
    example: "Coherence is not consensus…"
    renders: "the body, fetched by `content_sha256` and hashed before it is shown, as CSD-136 draws a body"
    tag: "proposed:doc_posts_body.<contribution_id>"
  - ceg: x_private:post_tags
    use: display-only
    type: "list[string]"
    example: ["philosophy", "ciris"]
    renders: "the source platform's tags as chips, labelled as the platform's"
    tag: "proposed:chip_posts_tag.<tag>"
  - ceg: "content_class:{class}"
    bind: {class: generated}
    use: display-only
    type: "enum[generated,generated_modified]"
    example: "generated"
    renders: "a chip under the heading of a post marked as made or changed by AI: 'Made with AI' for `content_class:generated`, 'Changed with AI' for `content_class:generated_modified`, and the first also for a post attested under an AI assistant's key, one whose `identity_type` contains `agent` (CC 3.4.14 R1 and R2). A post with no marking draws no chip and never says 'Not AI'. The words are CSD-135's proposal and no key holds them yet"
    tag: "proposed:chip_posts_ai_origin"
  - ceg: "chat:*"
    use: display-only
    type: unconfirmed
    example: "@reader1 on substack-comments, 16 May: 'Agreed, though…'"
    renders: "one Transcript row per comment, oldest first: handle, platform, time (`sender_handle`, `platform`, `sent_at`) and the body. A reply is indented under its parent"
    tag: "proposed:msg_posts_comment.<contribution_id>"
  - ceg: "content_class:{class}"
    bind: {class: generated}
    use: display-only
    type: "enum[generated,generated_modified]"
    example: "generated"
    renders: "the same chip on a comment marked as made or changed by AI, by the same rule as the post's"
    tag: "proposed:chip_posts_comment_ai_origin.<contribution_id>"
  - ceg: "topical_relation:{kind}"
    bind: {kind: comments_on}
    use: display-only
    type: unconfirmed
    example: "comments_on → blog:substack:@ericmoore:on-coherence"
    renders: "places a comment under its post. Not drawn as text"
    tag: "proposed:msg_posts_comment.<contribution_id>"
  - ceg: "topical_relation:{kind}"
    bind: {kind: replies_to}
    use: display-only
    type: unconfirmed
    example: "replies_to → chat:substack-comments:on-coherence:c-118"
    renders: "places a reply under its comment, with 'Replying to @handle'. A parent this node does not hold: 'Replying to a comment not on this device' (`txt_posts_reply_absent.<contribution_id>`), and the reply is still drawn"
    tag: "proposed:txt_posts_reply_to.<contribution_id>"
  - ceg: "blog:*"
    use: display-only
    type: unconfirmed
    example: "accuracy 0.7 (4 ratings)"
    renders: "per-axis quality as CSD-136 draws it: 'average of N ratings', a dash for an axis no one rated, and the footnote 'May include ratings later recanted or withdrawn.' `compose_article_quality` walks `blog:*` for `blog_post` (compose.rs:1384), but no `blog:*` axis is named anywhere in NodeCore, and CC 3.3.11 describes the family ('author-credibility / topic-domain') without naming one, so the card names none in advance and shows whatever axes arrive"
    tag: "proposed:stat_posts_quality.<axis>"
```

`blog:*`, `chat:*`, `content_class:{class}` and `topical_relation:{kind}` are
registered (the vendored registry at the pin, `client/ceg/namespace_registry.json`:
all four owned by CIRISNodeCore, catalogued at CC 3.1.9 and CC 3.1.9.2, with
their meaning at CC 3.3.11 and CC 3.3.12); `comments_on` and `replies_to` are canonical kinds of the last
(CC 3.3.11's table). The `topical_relation` shape finding is CSD-136's. Payload
fields are `x_private:` for the reason CSD-135 §2 states.

**Registry finding: how a reply names its parent.** At the pin CC rules a reply
as "a `chat:message` row whose `refs.answers` names the message it replies to",
says "how a client threads replies is the client's choice", and says that "in
the earlier form (CC 8.11) the same references ride as payload members" (CC
3.3.11, "Replies and reactions", `part_3_the_namespace.md:2542`). NodeCore
writes the reply and the comment link as payload members,
`topical_relations[] {target_key_id, relation}` (`ingest.rs:1734-1739`), which is
the earlier form. CC's own composition note in the same section says the
opposite of NodeCore's code: "NodeCore's `chat_message` rows, each reply naming
its message in `refs.answers`" (`part_3_the_namespace.md:2540`), where NodeCore
main writes no `refs` member. The card does not pick one. It threads by either;
which member a served thread carries is NodeCore's and the server's to say
(section 6, question 3). **CIRISNodeCore** should say whether its rows will
carry `refs.answers`, and **CIRISConstitution** is told that its note describes
rows NodeCore does not yet write.

```yaml csd:states
populated: {tag: "proposed:state_posts_post", renders: "title, origin, body, tags, then the comment thread"}
empty:     {tag: "proposed:state_posts_comments__empty", renders: "'No comments on this device.' Only when the comments read answered with none; the post itself is never 'empty'"}
loading:   {tag: "proposed:state_posts_post__loading", renders: "the StateBlock's spinner while the post and its comments load. No heading yet: the feed row carries no title for a blog post (CSD-135 §2), so the heading waits for the post record"}
error:     {tag: "proposed:state_posts_post__error", renders: "'Could not read this post', in the node's words where it sent any; a failed comments read is `state_posts_comments__error` ('Could not read the comments') under a drawn post; a body that could not be fetched, or whose bytes do not match its digest, is `state_posts_body__error` (CSD-007: a digest mismatch is a failed read)"}
not_on_this_node: {tag: "proposed:state_posts_post__not_on_this_node", renders: "'This device doesn't offer posts yet.' A 404 with no reason id, which is every node today (section 3); never the error sentence. Also where the node answers that it holds no such post: then 'On a post not on this device' heads the comments, which are still drawn"}
```

### 2.1 The page as a function of its inputs (a CSD5 draft)

This section writes the page as the three CSD/5 blocks of `FSD/CSD5.md`: what
the page reads, what it draws in each state, and what a person can do there.
Nothing in `client/` draws this card (the code gap `post-screen-not-built`
below), so it cannot be gated. The blocks are under draft fences and
`packaging/check_csd5_drafts.py` walks them, held to the laws a gated card is
held to. A draft has no TLA+ module and no cases. The blocks move into gated
fences when a screen is built and its Kotlin file is named in the view.

**What was read, and what was not.** Everything here was read from source, at
the versions in the header. Nothing was observed on a running node, and no node
of any version serves a post, its thread, its body or its quality to observe.

* **Four reads, each its own block**, four of the rows of section 3: the post
  record, its body, its comment thread and its quality (a single comment is not
  read on its own; the thread carries it). The card's states rule
  that a failed comments read is drawn under a drawn post, so the thread is its
  own block; the body and the quality are drawn as CSD-136 draws them, each its
  own block for the same reason. The page asks for the record, the thread and
  the quality when it is opened (`load`), all three by the post's key.
* **The body after the record.** The body is fetched by the digest the record
  names (`content_sha256`, `ingest.rs:1808`). A post's feed row also carries it
  (`compose.rs:1121`), but a comment's row carries the comment's, so the page
  asks for the body on its own once the record has answered (`fetch_body`). The
  model writes that as a press; it is not a control.
* **Three answers each, as CSD-135 reads them, and a fourth for the post.** An
  answer (`shown`, `fetched`, `listed`, `composed`); `refused`, a refusal by its
  reason id; `not_served`, a 404 with no reason id. The record has a fourth,
  `not_held`: the node serves the route and holds no post by that key, which
  is how a page opened from a comment on a post this node does not hold is
  answered. The block draws it as `not_on_this_node` (the registry's "the node
  answered that it does not hold this"), as it draws `not_served`, and the
  FieldRow `post_absent` heads the comments with "On a post not on this device";
  the thread is still asked and drawn (section 1). Which reason id says
  `not_held` is the server's to say (section 6, question 4). No node serves any
  of the four reads (section 3), so every node answers `not_served` today and
  each block draws `not_on_this_node`. Each value is backed by its code gap and
  leaves the model when a server serves the route. The body's refusal is keyed
  on `error`, the member the 0.5.x fetch answered with, as on CSD-136; the
  others on `reason_id`, the envelope CIRISServer's routes use (v0.7.5
  `src/accord_invoke.rs:91-95`).
* **A digest mismatch is a failed read** (CSD-007): the body's `error` covers
  both, with its own words for each (wording is not modelled).
* **The body is drawn as text** (a `Document`), as CSD-136 draws a body; HTML
  with its tags removed, so the page draws no image and L10 does not arise. The
  AI marking (section 1) is drawn by `ai_origin` on the post and
  `comment_ai_origin` on a comment, a Chip with the words of section 2's
  `csd:shows` ("Made with AI" or "Changed with AI", proposed), present only
  where the item carries a marking: a `content_class` token, or an attester
  whose `identity_type` contains `agent`, which sends no token at all. The walk does not check it by any law.
* **The origin.** `origin` draws "First published on {platform} by
  {author_handle}, {published_at}" under every record; `url` draws the
  canonical URL as text where it is not blank, and `open_url` opens it, leaving
  the app; `known_key` is drawn only where the record carries `author_key_id`
  (section 1).
* **The thread.** One Transcript per comment (`comment`). A reply draws
  "Replying to @handle" (`reply_to`); a reply whose comment this node does not
  hold draws "Replying to a comment not on this device" (`reply_absent`) and is
  drawn all the same, never dropped (section 1). `empty` is the thread read's
  answer with no comment, never the post's.
* **Quality** is drawn as CSD-136 draws it: one Metric per axis, a number only
  where the axis was rated and a dash where it was not (L4); `empty` is the
  node's answer with no axis at all; the footnote `quality_note` under every
  reading, since `compose_article_quality` does not filter withdrawn or
  recanted ratings (`compose.rs:1355-1356`) and its `weighted_mean` is an
  unweighted mean (`compose.rs:1314`).
* **No control of its own beyond those.** The card rules no retry and no
  refresh, and no write (section 2.2), so the page asks its reads once when it
  is opened and a page whose reads have answered has nothing to press but the
  link; the way back is the shell's (CSD-149). `terminal:` says so.
* **The `where:` lines are the reads' own consistency** (a value of an answer
  is at rest where there is no answer to have it, and a reply's parent is
  missing only where there is a reply), and none is a claim about a server: no
  server serves any of the four reads.

```yaml csd:code_gaps
- id: post-screen-not-built
  card: 'a page that draws one blog post: its title, where it was first published, its URL, whether it is from a known key, its tags and its AI marking, from the post record; or, where the node holds no such post, "On a post not on this device" above its comments (the draft''s read `post`)'
  code: 'no screen draws this card and no client call reads a post: CIRISApp.kt declares no screen for it, the route map has no post route, and no server serves one (CIRISServer v0.7.5 does not link NodeCore, Cargo.toml:123; NodeCore has only build_blog_payload and ingest_blog_post, src/ingest.rs:1756 and :3401, and exports neither to Python). So the read `post` is `via: none` and carries `kind = not_served`'
  issue: 'CIRISClient#737'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_posts_post'
  blocked_on: 'CIRISServer: NodeCore folds in at Server 1.0 (Cargo.toml, the ciris-node-core line), then a route for a post; then a screen here'
- id: post-body-not-fetched
  card: 'the post body, fetched by its digest and hashed before it is drawn (the draft''s read `body`)'
  code: 'no screen fetches a post body. The client''s one content fetch, fetchFederationContent (POST /v1/federation/content/{content_id}, CSD-047), is called by no screen of this card, and no node on 0.6 or later serves it: CIRISServer v0.7.5 routes.tsv lacks it and capabilities() drops fetch_content (src/federation_surface.rs:36-52). So the read `body` is `via: none` and carries `kind = not_served`'
  issue: 'CIRISClient#737'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_posts_body'
  blocked_on: 'CIRISServer: serve a content fetch on edition 2 (CSD-047, gap content-route-not-served); then a screen here'
- id: post-thread-not-composed
  card: 'the comments on a post and the replies to them, each with its handle, platform, time, body, AI marking and, for a reply, the comment it answers or that it answers one this node does not hold (the draft''s read `thread`)'
  code: 'no client call reads it, no route serves it and no NodeCore function composes it: nothing in NodeCore main 6d6a4ac src/compose.rs collects the Contributions whose topical_relations name a post (comments_on) or a comment (replies_to); CC 3.3.11 calls thread traversal "consumer-side composition over the existing edge set". So the read `thread` is `via: none` and carries `kind = not_served`'
  issue: 'CIRISClient#737'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_posts_comments'
  blocked_on: 'CIRISNodeCore: a compose that returns a post''s comments and the replies to them; then CIRISServer: a route for it'
- id: post-quality-not-read
  card: 'the post''s quality, one average per axis with its count of ratings (the draft''s read `quality`)'
  code: 'no client call reads it and no route serves it: NodeCore composes it (compose_article_quality with sub_kind blog_post, src/compose.rs:1358 and :1384; Python article_quality, src/python.rs:323), and CIRISServer v0.7.5 does not link NodeCore. So the read `quality` is `via: none` and carries `kind = not_served`'
  issue: 'CIRISClient#737'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_posts_quality'
  blocked_on: 'CIRISServer: a route for NodeCore''s quality reading once NodeCore folds in (Server 1.0)'
```

```yaml csd5-draft:inputs
reads:
  # The post record: NodeCore's `external_content` payload for a `blog_post` (`build_blog_payload`,
  # src/ingest.rs:1756; `BlogPostSource`, :818-869: platform, blog_id, author_handle, author_key_id, published_at,
  # post_title, post_url, tags, cohort_scope; the source block, :1787-1801). Its AI marking (CC 3.4.14) is not a
  # member of that payload; which member of an answer will carry it is not known (section 6). No server serves it
  # and no client call makes it (section 3). Answers: `shown`, the record; `not_held`, the node holds no post by
  # that key, by its reason id (section 6, question 4); `refused`, by its reason id; `not_served`, a 404 with no
  # reason id, which every node answers today.
  post:
    via: none
    gap: post-screen-not-built
    of: []
    carries:
      kind:      {type: enum, values: [shown, not_held, refused, not_served], keyed_on: reason_id}
      # `author_key_id` is present (optional, ingest.rs:842, :1796-1798).
      keyed:     {type: bool, facet: data}
      # The source platform's tags are not empty (ingest.rs:852, :1799-1801).
      tags:      {type: bool, facet: data}
      # `post_url` is not blank (a String the builder does not check, ingest.rs:849, :1756-1779).
      url:       {type: bool, facet: data}
      # The post is marked as made or changed by AI: `content_class:generated` or `generated_modified`, or an
      # attester whose `identity_type` contains `agent` (CC 3.4.14 R1, R2).
      generated: {type: bool, facet: data}
    where:
      # Only a record has a key, tags, a URL or a marking.
      - "post.kind = shown or (not post.keyed and not post.tags and not post.url and not post.generated)"
  # The body's bytes, by the digest the record names (`content_sha256`, ingest.rs:1808), hashed before they are
  # drawn. On 0.5.x the client's call was POST /v1/federation/content/{content_id} (fetchFederationContent,
  # CSD-047), answering its refusals in the `error` member (CIRISServer v0.5.255 src/federation_surface.rs:581-690,
  # as CSD-136 reads it). No node on 0.6 or later serves it (section 3).
  # Answers: `fetched`; `refused`, by its `error` id; `not_served`, a 404 with no reason id.
  # Bytes that do not hash to the digest are a failed read (CSD-007).
  body:
    via: none
    gap: post-body-not-fetched
    of: []
    carries:
      kind: {type: enum, values: [fetched, refused, not_served], keyed_on: error}
  # The comment thread: the Contributions whose `topical_relations` name the post (`comments_on`), and those that
  # name one of them (`replies_to`) (ingest.rs:206-211, :1734-1739; CC 3.3.11). No compose collects them
  # (section 3). Which comments a reader is shown is the node's: CC 3.2's outside voice shows a reader a non-member's
  # answer to an item of a public room only where its author is in the reader's trust set; the page draws what the
  # node lists. Answers: `listed`, maybe none; `refused`, by its reason id; `not_served`.
  thread:
    via: none
    gap: post-thread-not-composed
    of: []
    carries:
      kind:      {type: enum, values: [listed, refused, not_served], keyed_on: reason_id}
      # At least one comment is on the post.
      any:       {type: bool, facet: data}
      # This comment is a reply: it `replies_to` another comment.
      reply:     {type: bool, facet: data}
      # This reply's comment is not held on this node.
      orphan:    {type: bool, facet: data}
      # This comment is marked as made or changed by AI (CC 3.4.14 R1, R2).
      generated: {type: bool, facet: data}
    where:
      - "thread.kind = listed or not thread.any"
      # A comment's link and marking are a comment's: with no comment, none is set.
      - "thread.any or (not thread.reply and not thread.generated)"
      # Only a reply has a parent to be missing.
      - "thread.reply or not thread.orphan"
  # The post's quality, NodeCore's `compose_article_quality` with `sub_kind: blog_post`, which walks `blog:*`
  # (src/compose.rs:1358, :1384): `quality{axis: {weighted_mean, attester_count, buckets}}`, an axis present only
  # where it was rated (:1313-1335). Answers: `composed`, maybe with no axis; `refused`, by its reason id;
  # `not_served`.
  quality:
    via: none
    gap: post-quality-not-read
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
defs:
  has_post:     "post = ok and post.kind = shown"
  not_held:     "post = ok and post.kind = not_held"
  has_body:     "body = ok and body.kind = fetched"
  listed:       "thread = ok and thread.kind = listed"
  has_comments: "listed and thread.any"
  has_quality:  "quality = ok and quality.kind = composed and quality.any"
# The card rules no retry and no refresh: once the page has asked, the way on is the shell's.
terminal: "post != idle"
terminal_why: "CSD-139 section 2.1, No control of its own beyond those: the page asks its reads once when it is opened and the card rules no retry, no refresh and no write; the way back is the shell's (CSD-149)"
```

```yaml csd5-draft:view
flow: posts
kotlin: []
instances:
  - {id: page, primitive: CardShell}
  - id: post
    primitive: StateBlock
    of: post
    states:
      idle:             "post = idle"
      loading:          "post = pending"
      error:            "post = failed"
      refused:          "post = ok and post.kind = refused"
      # A bare 404 ("This device doesn't offer posts yet"), or the node holds no such post.
      not_on_this_node: "post = ok and post.kind in [not_served, not_held]"
      populated:        has_post
  # The heading: `post_title`, from the record (the feed row carries no title for a blog post).
  - {id: title, primitive: FieldRow, of: post, present: has_post}
  # "First published on substack by @ericmoore, 15 May 2026".
  - {id: origin, primitive: FieldRow, of: post, present: has_post}
  # The canonical URL, as text.
  - {id: url, primitive: FieldRow, of: post, present: "has_post and post.url"}
  # From a known key: only where `author_key_id` is present.
  - {id: known_key, primitive: Chip, of: post, present: "has_post and post.keyed"}
  # The AI marking the post carries (CC 3.4.14), in the words csd:shows proposes. None, and never "Not AI", where
  # it carries none.
  - {id: ai_origin, primitive: Chip, of: post, present: "has_post and post.generated"}
  # The platform's tags, labelled as the platform's.
  - {id: tag, primitive: Chip, of: post, per: tag, present: "has_post and post.tags"}
  # "On a post not on this device", heading the comments the node still holds for it.
  - {id: post_absent, primitive: FieldRow, of: post, present: not_held}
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
  # The body as text, keyed by the post it is the body of (a Document is keyed).
  - {id: body, primitive: Document, of: body, per: post, present: has_body}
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
  # "May include ratings later recanted or withdrawn.", while NodeCore does not filter them.
  - {id: quality_note, primitive: FieldRow, of: quality, present: has_quality}
  - id: comments
    primitive: StateBlock
    of: thread
    states:
      idle:             "thread = idle"
      loading:          "thread = pending"
      error:            "thread = failed"
      refused:          "thread = ok and thread.kind = refused"
      not_on_this_node: "thread = ok and thread.kind = not_served"
      empty:            "listed and not thread.any"
      populated:        has_comments
  # One per comment, oldest first: handle, platform, time and the body. A reply is indented under its parent.
  - {id: comment, primitive: Transcript, of: thread, per: comment, present: has_comments}
  # "Replying to @handle".
  - {id: reply_to, primitive: FieldRow, of: thread, per: comment, present: "has_comments and thread.reply and not thread.orphan"}
  # "Replying to a comment not on this device": the reply is still drawn.
  - {id: reply_absent, primitive: FieldRow, of: thread, per: comment, present: "has_comments and thread.reply and thread.orphan"}
  # The AI marking a comment carries, by the post's rule.
  - {id: comment_ai_origin, primitive: Chip, of: thread, per: comment, present: "has_comments and thread.generated"}
```

```yaml csd5-draft:acts
acts:
  # The page asks on its own when it is opened, by the post's key. The model writes that as a press; it is not a
  # control.
  - {id: load, present: "post = idle", effect: [{ask: post}, {ask: thread}, {ask: quality}]}
  # Once the record has named the body's digest, the page asks for the body on its own. Not a control either.
  - {id: fetch_body, present: "has_post and body = idle", effect: [{ask: body}]}
  # The canonical URL, opened by a tap that says it leaves the app.
  - {id: open_url, present: "has_post and post.url", effect: [{leave: true}]}
```

### 2.2 What the walked blocks leave out

* **Writing a post, a comment or a reply.** The card rules no write: whether a
  person writes here at all is open (§6, question 1), so the draft has no
  `writes:` and no ConfirmSheet. The page only reads, and CC 3.2 says "reading a
  public room's content or roster seats nobody" (`cohort_subkind: public`,
  `part_3_the_namespace.md:1347`, the outside voice at `:1351`), so the adults-only rule (only
  a declared adult starts or joins a room or a community) is not this page's as
  drafted: reading a post joins nothing. A written comment would be speech in
  the circle the post is in, and a reply by a non-member to an item of a public
  room is CC 3.2's "outside voice", a row at federation scope; whether the
  adults-only rule, or the app's private-rooms-only rule, covers such a row is
  not ruled (§6, question 1).
* **Which comment the page was opened on.** Opened from a comment's row, the
  page is the page of the post the comment names (section 2). The card does not
  say whether that comment is marked or scrolled to; the draft draws the thread
  as it draws it from a post's row.
* **A comment's own bytes.** Each comment's body is its own content by digest
  (`content_sha256`, `ingest.rs:1730`). The card does not say whether the
  thread read carries the bodies or the page fetches each; the draft takes the
  thread read as carrying what a comment draws (§6, question 3).
* **More than one comment, reply depth, order and layout.** The model checks
  one comment (`per:` instances are checked for one). "Oldest first" and the
  indent of a reply under its parent are layout; a reply to a reply is drawn by
  the same rule, and how deep the indent goes is not ruled.
* **Quality of a comment, and reactions.** `compose_article_quality` also walks
  `chat:*` for a `chat_message` (`compose.rs:1385`), and CC 3.3.11 names a
  `chat:reaction` row; the card rules neither for a comment, and the draft draws
  neither.
* **A body that is not text or HTML.** A post's body may be
  `application/x-mdx` (`ingest.rs:826-828`); the card draws a body "as CSD-136
  draws a body", which names no such type. Not modelled.
* **A content warning on a post or a comment** (`cw_class`, CC 3.3.12): as on
  CSD-135 (its §6, question 10), whether the words are drawn under a cover is
  not ruled, and the draft does not model it.
* **Wording.** The model does not tell the four reads' words apart, nor the two
  sentences the post's `not_on_this_node` draws.

## 3. Contracts (who)

**There is no route.** CIRISServer v0.7.5 does not link NodeCore (`Cargo.toml:123`:
"ciris-node-core — folds in at Server 1.0"), and none of the 242 routes in its
`python/ciris_server/routes.tsv` serves a post, a comment, a thread, a body or a
quality reading; nothing in its `src/` names a blog post. A path the node does
not serve goes on to the node's AI assistant where one is loaded
(`src/compose.rs:1612-1626`, "THE BRAIN FALLBACK"); the assistant hands it
back, and the node answers 404 "no such route on this node or its brain"
(`src/proxy.rs:127-128`). A node with no AI assistant mounts no fallback and
answers a 404 with no body. Neither carries a reason id, so the draft reads both
as `not_served` (CSD-135 §3 reads the same path the same way). CIRISAgent 3.0.13
has no post, comment or blog route. A route the server serves answers a refusal
as `{error, reason_id, detail}` (`src/accord_invoke.rs:91-95`), which is what the
draft's `keyed_on: reason_id` reads.

| value | endpoint | owner | state |
|---|---|---|---|
| the post record | no route; NodeCore library function `build_blog_payload` (`src/ingest.rs:1756`), `ingest_blog_post` (`:3401`) | CIRISNodeCore; CIRISServer folds NodeCore at Server 1.0 | **missing.** Not exported to Python |
| a comment or reply | no route; `build_chat_payload` (`ingest.rs:1684`), `ingest_chat_message` (`:3377`) | same | **missing.** Not exported to Python |
| the thread (comments on a post, replies to a comment) | no route and **no function**: nothing composes the Contributions whose relations point at a given key (CC 3.3.11: "thread traversal is consumer-side composition over the existing edge set") | CIRISNodeCore | **missing** |
| the body | `POST /v1/federation/content/{content_id}`, the route CSD-047 calls (CIRISServer v0.5.255 `src/federation_surface.rs:581-690`) | CIRISServer | **0.5.x only.** No node on 0.6 or later serves it: v0.7.5's `routes.tsv` lacks it and `capabilities()` drops `fetch_content` (`src/federation_surface.rs:36-52`); CSD-047's gap `content-route-not-served` |
| quality | no route; `compose_article_quality` with `sub_kind: blog_post` (`compose.rs:1358`, `:1384`), Python `article_quality` (`python.rs:323`) | CIRISNodeCore | **missing** |

## 4. Flow (how)

Every tag is `proposed:`. Open a post with two comments and one reply:

```yaml
expect:
  state: populated
  visible: ["proposed:txt_posts_title", "proposed:txt_posts_origin"]
  count: {of: "proposed:msg_posts_comment.*", eq: 3}
```

On a node without the route, which is every node today:

```yaml
expect:
  visible: ["proposed:state_posts_post__not_on_this_node", "proposed:state_posts_comments__not_on_this_node"]
  absent:  ["proposed:state_posts_comments__empty", "proposed:txt_posts_title"]
```

## 5. QA plan

Not drivable until a screen exists. Everything in §2.1 is read from source; no
claim was observed on a node. When a route exists, also: a comment whose post is
absent is drawn under "On a post not on this device"; a reply whose comment is
absent is drawn with "Replying to a comment not on this device"; a post with no
`author_key_id` shows no known-key mark; a body whose bytes do not hash to its
digest draws the body's error state and no text; a post marked
`content_class:generated` draws its AI chip and an unmarked one draws none; a
failed comments read draws its error under a drawn post, never "No comments on
this device".

## 6. Status and asks

Sketched. The page is written as a CSD5 draft (§2.1); no screen draws it.

Open questions, each with who decides:

1. **Whether a person writes posts and comments here at all**, or only reads
   imported ones. If they write, the client needs a kind for a native comment:
   CC 3.3.13 lets a `chat_message` come from a "custom" platform, and CC 3.3.11
   rules a reply as a `chat:message` row naming its parent in `refs.answers`, so
   a room message (CSD-110) may already be it. A written comment is speech in
   the circle the post is in (or, on an item of a public room, CC 3.2's outside
   voice at federation scope), so the adults-only rule and the
   private-rooms-only rule bear on it. Decides: the owner, for whether a person
   writes here and whether those rules cover a comment; CIRISConstitution and
   CIRISNodeCore, for the kind.
2. **Which member of an answer carries the AI marking** (CC 3.4.14) of a post
   or a comment: NodeCore's blog and chat payloads carry none. Also an imported
   post an AI assistant carried in but did not write (CSD-136 §6, question 7).
   Decides: CIRISConstitution for the marking, CIRISNodeCore for the member, the
   client lead for the words.
3. **The thread's answer**: whether it threads by `refs.answers` (CC 3.3.11) or
   by the payload's `topical_relations[]` (NodeCore's earlier form), and
   whether it carries each comment's body or the page fetches each by digest.
   CC 3.3.11's composition note already says NodeCore's rows name their
   parent in `refs.answers`, and NodeCore main does not (section 2). Decides:
   CIRISNodeCore, when it writes the compose; CIRISConstitution, for its note.
4. **How the node says it holds no such post** (the draft's `not_held`), as
   against a route it does not serve. Decides: CIRISServer, when it serves the
   route.

Asks, one repo each:

* **CIRISNodeCore**: a compose that returns a post with its comment thread
  (Contributions whose `topical_relations` name it, and replies to those); name
  the `blog:*` quality axes; filter withdrawn and recanted rows in
  `compose_article_quality`, as CSD-136 asks; give the post and each comment
  its CC 3.4.14 marking; say whether its rows will carry `refs.answers`; decide
  whether a comment written on CIRIS is a `chat_message` with its own
  `platform` value or something else.
* **CIRISConstitution**: CC 3.3.11's composition note
  (`part_3_the_namespace.md:2540`) describes NodeCore's `chat_message` rows as
  naming their parent in `refs.answers`; NodeCore main writes the earlier form,
  `topical_relations[]` payload members. Either the note or NodeCore moves.
* **CIRISServer**: the post, its thread and its quality as routes at Server
  1.0, refusals in the `{error, reason_id, detail}` envelope its other routes
  use, a reason id for "no such post on this node" distinct from a route it
  does not serve, and a content fetch on edition 2 (CSD-047).
