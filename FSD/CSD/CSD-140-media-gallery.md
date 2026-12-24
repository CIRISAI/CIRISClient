# CSD-140 — Media gallery (images, audio, video, film and 3D shared at a circle, each with its description and AI disclosure)

**CSD**: CSD-140 · **Standard**: CSD/3 (`CSD.md`); a CSD5 draft in §2.1, walked by `check_csd5_drafts.py` · **Origin**: the owner's request (2026-11-10) to fill the card set with the NodeCore and Registry screens
**Reads with**: CSD-007 (Files: the drive plane and the node's render policy, which this card obeys), CSD-135 (Feeds, whose media rows name this card), CSD-047 (fetch by digest), CSD-134 (Calls: live streams, not gallery items), CSD-066 (Child safety), CSD-065 (Moderation), `FSD/MEDIA_EDGE.md` (the renderer stack)
**Sources read**: first written against CIRISNodeCore `feat-scale-model-v0.7-fountain` @ `93b94e0` (`src/ingest.rs`, `FSD/MEDIA_SHARING.md`) and CIRISServer `origin/main` @ `7af5d4eb` (2026-11-09). Re-read on 2026-12-21 against CIRISServer v0.7.5 (`d8beb4f`), CIRISAgent 3.0.13, CIRISConstitution at this repo's pin (`6fb9daef`), CIRISNodeCore `main` @ `6d6a4ac` (2026-12-08; `src/ingest.rs`, `src/compose.rs` and `src/python.rs` are byte-identical there to `93b94e0`, so every NodeCore line cited below reads the same at both) and this repo's `client/`. CIRISServer v0.7.5 does not depend on NodeCore, so no server lockfile names a NodeCore revision
**Flow**: unwritten. No route serves media items and no screen exists

```yaml csd:stage
stage: sketched
owner: CIRISClient
```

## 1. Mission (why)

**A person can browse the media shared at a circle and, for every item, read
what it shows and whether its uploader says it was made by AI, before any pixel
or sound is played.**

Falsifiable:

* **Nothing is drawn bare (law L10).** A media tile is drawn only with a
  description and an AI-disclosure value. The description is `alt_text` for an
  image, `transcript` for audio, `captions` for video and film. NodeCore
  requires it only at `community` and wider (`src/ingest.rs:1337-1343`, and the
  same rule at `:1406-1411`, `:1479-1484`; film at any scope, `:1554-1556`), so an
  item shared at `self` or `family` may have none. Such an item is drawn as a
  closed tile, "Not shown: no description", with its kind, size and date, and
  the owner is offered "Add a description". A 3D model has **no description
  field at all** (`Model3dSource`, `ingest.rs:1254-1290`), so no 3D model can be
  drawn until NodeCore adds one. CC 3.3.13 says otherwise on three counts: it
  calls `alt_text`, the video and film `captions` and a 3D model's `description`
  mandatory at every scope, and an audio `transcript` optional (section 6,
  question 5). The closed tile holds under either reading.
* **The AI disclosure is the uploader's word, and says so.** Every media source
  carries `is_ai_generated: bool` and, when true, `generated_by`; NodeCore
  refuses an AI item at `community` or wider without it (`ingest.rs:1307-1308`,
  EU AI Act Art. 50 per the field's doc). The card renders `true` as "Made with
  AI (model-name), says the uploader" (with no name where `generated_by` is
  absent, which NodeCore allows below `community`) and `false` as "Not marked
  as AI-made by the uploader", never "Not AI". **An item an AI assistant
  attested is "Made with AI" whatever its field says**: CC 3.4.14 R1 resolves
  an absent or unknown value on an agent-attested Contribution to "disclosed as
  generated", and R2 makes the attester's `identity_type` the marking; R2's
  conformance pin says every Contribution an AI assistant attests is
  machine-origin by construction and that the client renders that origin from
  the signed envelope, which is what covers a field that says `false`. (NodeCore's
  field defaults to `false` when absent, `#[serde(default)]`, `ingest.rs:1108-1109`,
  so the field alone cannot tell absent from `false`; section 6, question 5.)
* **The node decides what is rendered, not this card.** CSD-007's policy rows
  hold: a Tier A image, audio or video is rendered only from a rendition the
  node produced, and the node says `renditions: false` today (CSD-007's policy table,
  CIRISServer#614; v0.7.5 `src/media_gate.rs:359-360`, "0.6 rev1: image
  renditions are deleted (not day one)"). A 0.5.255 node said `true` and
  served `GET /v1/files/{id}/rendition` (CSD-007 §3), which this client never
  called. So until a node this client reads makes one, every tile is closed, with its
  description shown as text. That is the designed state, not a failure.
* **Nothing is stripped here.** The card draws; it removes nothing from an
  item, and while every tile is closed it draws none of an item's bytes. A
  photo's own metadata is the owner's ruling of 2026-12-14: not stripped by
  default; the person is told, shown it and offered its removal before a send
  (CIRISClient#486, future). That belongs to the send, which no route here
  takes (section 3); CC 3.3.13 reads differently (section 6, question 4).
* A content warning or rating blurs the tile until the reader opens it, and the
  reason is named (`cw_class`, `content_rating`).

**How this relates to CSD-007 and CSD-134.** CSD-007 lists files in a drive and
owns the render policy, the digest check and Save a copy; a gallery item's bytes
are fetched and checked the same way, so this card reuses those rules and does
not restate them. What CSD-007 does not have is the item's description, rating,
class and AI disclosure, which live in NodeCore's media payload. CSD-134 is a
live call. A saved call is a kept stream (CSD-134 §1) and is not a gallery item
unless a repo decides a kept stream is a `video` Contribution, which none has.

## 2. Surface (what)

No `csd:surface` block yet (CSD-108's precedent). One grid per circle, under that
circle's Files tab beside CSD-007, filtered by kind. That grid of circles is the
one the app now draws only in test mode (CIRISClient#547); the destinations
shell has one Files across every circle (CSD-149 §2.2) and places no gallery.
Where the grid goes is open (section 6, question 1); what the card rules is that
it lists one circle's media.

```yaml
# csd:surface once the screen is declared in CIRISApp.kt
surface: gallery
screen: Gallery
```

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:media_sub_kind
    use: display-only
    type: "enum[image,audio,video,film,model_3d]"
    example: "image"
    renders: "the tile's kind glyph, and a filter chip per kind (`opt_gallery_filter.<kind>`, with every kind as the default)"
    tag: "proposed:media_gallery_item.<contribution_id>"
  - ceg: x_private:media_description
    use: display-only
    type: string
    example: "Two children planting a mango seedling in red soil"
    renders: "the description, always drawn as text on the tile. Missing: the closed tile 'Not shown: no description' (`txt_gallery_closed.<contribution_id>`)"
    tag: "proposed:media_gallery_item__alt.<contribution_id>"
  - ceg: x_private:media_ai_generated
    use: display-only
    type: bool
    example: true
    renders: "'Made with AI (sdxl-1.0), says the uploader' when true, from `generated_by` (no name where it is absent); 'Not marked as AI-made by the uploader' when false; 'Made with AI' whatever the field says on an item an AI assistant attested (CC 3.4.14 R1, R2). NodeCore names this `authenticity:ai_generated` (ingest.rs:1348); no `authenticity:*` family is in the registry at the pin. CC 3.3.13 gives the disclosure the IPTC Digital Source Type value space, mapped to `content_class:generated` and `generated_modified`; NodeCore carries a bool (section 6, question 5)"
    tag: "proposed:media_gallery_item__ai_disclosure.<contribution_id>"
  - ceg: "content_class:{class}"
    bind: {class: photograph}
    use: display-only
    type: string
    example: "photograph"
    renders: "a small class label (one of 35, ingest.rs:1019-1083). Required at community and wider (ingest.rs:1304-1305); absent below, and then not drawn"
    tag: "proposed:media_gallery_item__class.<contribution_id>"
  - ceg: "content_rating:{scheme}:{rating}"
    bind: {scheme: pegi, rating: "12"}
    use: display-only
    type: string
    example: "PEGI 12"
    renders: "each declared rating, scheme then rating, verbatim"
    tag: "proposed:txt_gallery_rating.<contribution_id>"
  - ceg: "cw_class:{class}"
    bind: {class: medical}
    use: display-only
    type: string
    example: "medical"
    renders: "a blurred tile with 'Content warning: medical. Tap to show.' The reveal is per item and is not remembered across sessions"
    tag: "proposed:media_gallery_item__blur.<contribution_id>"
  - ceg: x_private:media_dimensions
    use: display-only
    type: string
    example: "4032 × 3024 · 2.1 MB · 3 Nov 2026"
    renders: "pixel size (`width_px`, `height_px`), byte size, and `captured_at` when present; duration for audio and video. Drawn on the closed tile too (its size and date)"
    tag: "proposed:txt_gallery_gloss.<contribution_id>"
  - ceg: x_private:media_creator
    use: display-only
    type: string
    example: "key:a91e… (not the uploader)"
    renders: "'Made by <contact or short key>' only when `creator_key_id` is present and differs from the uploader"
    tag: "proposed:txt_gallery_creator.<contribution_id>"
  - ceg: "image:*"
    use: display-only
    type: unconfirmed
    example: "no axes named yet"
    renders: "per-medium quality, when any arrives (`image:*`, `audio:*`, `video:*`, `film:*`, `model_3d:*`). No axis is named in NodeCore and `compose_article_quality` returns nothing for media sub_kinds (compose.rs:1380-1388), so nothing is drawn today"
    tag: "proposed:stat_gallery_quality.<axis>"
```

**Registry findings.** `content_class:{class}`, `content_rating:{scheme}:{rating}`,
`cw_class:{class}` and the five medium families are registered (rc6, owned by
CIRISNodeCore). `authenticity:*`, which NodeCore's SCHEMA lists for AI disclosure
(`SCHEMA.md` §4.29, "Multimedia dimension families"), is not;
**CIRISConstitution** should register it, as NodeCore proposes. The payload
fields are `x_private:` for the reason CSD-135 §2 states.

```yaml csd:states
populated: {tag: "proposed:state_gallery_items", renders: "the grid; every tile closed until the node offers renditions, each with its description and disclosure as text"}
empty:     {tag: "proposed:state_gallery_items__empty", renders: "'No media shared at this circle yet.' Only on an answered empty list"}
loading:   {tag: "proposed:state_gallery_items__loading", renders: "tile frames with no description text and no empty sentence"}
error:     {tag: "proposed:state_gallery_items__error", renders: "'Could not read this circle's media.' Only when no answer arrived or it could not be read. A tile whose bytes fail the digest is CSD-007's `file_unreadable` on that tile alone; the grid stays"}
refused:   {tag: "proposed:state_gallery_items__refused", renders: "the node's sentence for its reason id, never the empty sentence"}
not_on_this_node: {tag: "proposed:state_gallery_items__not_on_this_node", renders: "'This device doesn't offer a media gallery yet.' A 404 with no reason id, which is every node today (section 3); never the empty sentence"}
```

### 2.1 The grid as a function of its inputs (a CSD5 draft)

This section writes the grid as the three CSD/5 blocks of `FSD/CSD5.md`: what
it reads, what it draws in each state, and what a person can do there. Nothing
in `client/` draws this card (the code gap `gallery-items-not-served` below):
no Kotlin draws a gallery, no client call lists media, and `ui/primitives` has
no Media primitive. So the card cannot be gated. The blocks are under draft
fences and `packaging/check_csd5_drafts.py` walks them, held to the laws a gated
card is held to. A draft has no TLA+ module and no cases. The blocks move into
gated fences when a screen is built and its Kotlin file is named in the view.

**What was read, and what was not.** Everything here was read from source, at
the versions in the header. Nothing was observed on a running node, and no node
of any version serves a list of media items to observe.

* **One read, as CSD-135 reads it.** `items` is the list of media items shared
  at the circle the grid is opened in (`context: [circle]`), with each item's
  payload fields and the `cw_class` rows standing on it. Its answers: `listed`,
  maybe none; `refused`, a refusal by its reason id; `not_served`, a 404 with no
  reason id. No node serves it (section 3), so every node answers `not_served`
  today and the block draws `not_on_this_node`. That value is backed by the code
  gap and leaves the model when a server serves the route.
* **The filter.** `filter` is every kind (the default) or one of CC 3.3.13's
  five media sub_kinds. Picking one asks again, and an answer for the kind left
  is dropped, never drawn (L11), the form CSD-135's tabs take. Whether the node
  or the app does the filtering is not said (§6, question 3); either way the
  grid draws only what the last answer for the picked kind holds.
* **L10 is the tile.** `item` is a Media and is drawn only where the item
  carries its description (`items.described`): `alt_text` for an image,
  `transcript` for audio, `captions` for video and film. A 3D model carries none
  (section 1), so it is never this tile. Its `alt:` and `ai_disclosure:` say
  what the two slots draw. An item with no description is the closed tile
  (`closed`, "Not shown: no description"), which draws no media at all.
* **The AI disclosure is on every Media, always.** It is the uploader's word
  from `is_ai_generated` and `generated_by`, and "Made with AI" whatever the
  field says where an AI assistant attested the item (section 1). It is never
  "Not AI". Because it has no state in which it is absent, the model carries no
  value for it.
* **Every tile is closed.** The node makes no renditions (section 1), so `item`
  draws its description and its disclosure as text and none of the item's
  bytes. The open tile is left out of the walk (§2.2).
* **The cover.** An item with a `cw_class` row or a declared `content_rating` is
  drawn under the Media's `blur` slot, which names the reason, until the person
  shows it (`show`). `shown` is held for the item and lives only while the item
  is covered: a new answer lets it go, so a reveal is never remembered past the
  answer it was made on, nor across sessions.
* **What a described tile draws beside the Media.** `rating`, each declared
  rating verbatim, where the item declares one (`items.rated`); `creator`,
  "Made by" a person other than the uploader, where `creator_key_id` is present
  and differs (`items.other_creator`). `gloss`, the size and the date, is drawn
  on both tiles. The content class is the Media's `class` slot, drawn where the
  item carries one (required at `community` and wider, ingest.rs:1304-1305);
  the model does not tell a slot's presence apart.
* **No control of its own beyond those.** The card rules no refresh, no upload,
  no report from a tile and no way to open an item; `load` is the grid asking
  when it is opened, and picking a kind asks again. "Add a description" is left
  out (§2.2).
* **The `where:` lines are the read's own consistency** (a value of an item is
  at rest where there is no item to have it), and none is a claim about a
  server: no server serves the read.

```yaml csd:code_gaps
- id: gallery-items-not-served
  card: 'a grid of the media shared at one circle, filtered by kind: each item drawn with its description and its AI disclosure, or closed with "Not shown: no description", with its class, ratings, content warnings, creator, size and date (the draft''s read `items` and everything drawn from it)'
  code: 'no screen draws this card and no client call lists media items: CIRISApp.kt declares no screen for it, ui/primitives has no Media primitive, the route map has no media-list route, and no server serves one (CIRISServer v0.7.5 does not link NodeCore, Cargo.toml:123; NodeCore has the builders and ingest functions only, src/ingest.rs:1323-1660 and :3452-3548, and no compose in src/compose.rs lists media items with their payload). So the read `items` is `via: none` and carries `kind = not_served`'
  issue: 'CIRISClient#737'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_gallery_items'
  blocked_on: 'CIRISNodeCore: a compose that lists the media items at a circle with their payload fields and the cw_class rows standing on them; then CIRISServer: a route for it (NodeCore folds in at Server 1.0, Cargo.toml, the ciris-node-core line); then a screen here'
```

```yaml csd5-draft:inputs
# One grid per circle (section 2): the grid is opened in a circle and lists that circle's media.
context: [circle]
local:
  # The kind filter: every kind (the default) or one of the five media sub_kinds of CC 3.3.13. Picking one only reads.
  filter: {type: enum, values: [all, image, audio, video, film, model_3d]}
  # The person has shown this item past its cover. Per item; never remembered past the answer it was made on.
  shown:  {type: bool, lives_while: covered}
reads:
  # The media items at the circle, with their payload fields (NodeCore's `ImageSource`, `AudioSource`, `VideoSource`,
  # `FilmSource`, `Model3dSource`, src/ingest.rs:1084-1290) and the `cw_class` rows on them. No server serves it and
  # no client call makes it (section 3). Answers: `listed`, maybe none; `refused`, by its reason id; `not_served`, a 404
  # with no reason id, which every node answers today (the brain fallback, as CSD-135 section 3 reads it).
  items:
    via: none
    gap: gallery-items-not-served
    of: [filter]
    carries:
      kind:          {type: enum, values: [listed, refused, not_served], keyed_on: reason_id}
      # At least one item is in the list.
      any:           {type: bool, facet: data}
      # The item carries its description: `alt_text`, `transcript` or `captions`, not blank. Never a `model_3d`.
      described:     {type: bool, facet: data}
      # A `cw_class:{class}` row stands on the item (community-applied, CC 3.3.12).
      warned:        {type: bool, facet: data}
      # The item declares at least one `content_rating` (ingest.rs:1094).
      rated:         {type: bool, facet: data}
      # `creator_key_id` is present and is not the uploader (ingest.rs:1103-1106).
      other_creator: {type: bool, facet: data}
    where:
      - "items.kind = listed or not items.any"
      - "items.any or (not items.described and not items.warned and not items.rated and not items.other_creator)"
defs:
  listed:    "items = ok and items.kind = listed"
  has_items: "listed and items.any"
  described: "has_items and items.described"
  covered:   "described and (items.warned or items.rated)"
```

```yaml csd5-draft:view
flow: gallery
kotlin: []
instances:
  - {id: page, primitive: CardShell}
  # A chip per kind, drawn from the grid's own first ask on. Picking one asks again; the answer for the kind left is
  # dropped (L11).
  - {id: filter, primitive: Choice, var: filter, present: "items != idle", on_change: [{ask: items}]}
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
      populated:        has_items
  # The tile (L10): closed, with its description and its AI disclosure as text; under its cover while `covered and not
  # shown`; its content class where it carries one.
  - id: item
    primitive: Media
    of: items
    per: item
    slots: [alt, ai_disclosure, blur, class]
    present: described
    alt: "the item's description as the node sent it: alt_text (image), transcript (audio), captions (video, film); a model_3d carries none and is never this tile"
    ai_disclosure: "the uploader's word: 'Made with AI (model), says the uploader' or 'Not marked as AI-made by the uploader', never 'Not AI'; 'Made with AI' whatever the field says where an AI assistant attested the item (CC 3.4.14 R1, R2)"
  # "Not shown: no description", with the item's kind. Draws none of the item.
  - {id: closed, primitive: FieldRow, of: items, per: item, present: "has_items and not items.described"}
  # Size and date (pixel size and duration where the kind has them), on both tiles.
  - {id: gloss, primitive: FieldRow, of: items, per: item, present: has_items}
  # Each declared rating, scheme then rating, verbatim.
  - {id: rating, primitive: FieldRow, of: items, per: item, present: "described and items.rated"}
  # "Made by <contact or short key>", only where the creator is not the uploader.
  - {id: creator, primitive: FieldRow, of: items, per: item, present: "described and items.other_creator"}
```

```yaml csd5-draft:acts
acts:
  # The grid asks on its own when it is opened. The model writes that as a press; it is not a control.
  - {id: load, present: "items = idle", effect: [{ask: items}]}
  # "Tap to show": lifts the cover from this item, for this answer only.
  - {id: show, per: item, present: "covered and not shown", effect: [{set: {shown: true}}]}
```

### 2.2 What the walked blocks leave out

* **The open tile.** A Tier A item is drawn from a rendition the node made, and
  no 0.6 or 0.7 node makes or serves one (section 1, section 3; the 0.5.255
  route was never called by this client, and no node of any version lists
  media items for a tile to open), so the walk has no
  state in which a tile draws an item's bytes. For the same reason the draft
  does not read the render policy (`GET /v1/media/policy`, served, and read by
  CSD-007): while every tile is closed it changes nothing this grid draws. When
  a rendition route exists, the policy and the rendition are this grid's reads,
  and the digest check is CSD-007's `file_unreadable` on that tile alone.
* **"Add a description".** Section 1 offers it to the owner of an item with
  none. No route writes a description to an item already shared, CC names no
  row for it (a `supersedes` of the item, or another row), and the card does not
  say where it is entered. The draft has no write for it (§6, question 2). A 3D
  model has no field to add one to.
* **A photo's metadata.** No route here takes a send, so the warning the
  owner's ruling asks for (CIRISClient#486) is not this grid's. The grid shows
  `captured_at` where the item carries it and nothing else of a photo's
  metadata.
* **Report, block, mute from a tile.** Section 3 names no route; CSD-065 holds
  the report flow that exists.
* **A media row in CSD-135's feeds.** CSD-135 §2.1 opens this card from a row
  of a media kind. This card has a grid, not an item page; whether such a row
  opens the grid of its item's circle or a page this card does not define is
  open (§6, question 1).
* **More than one item at once, which slots a tile draws, wording and layout.**
  The model checks one item (`per:` instances are checked for one), and does
  not tell the Media's slots apart.

## 3. Contracts (who)

**There is no route for the list.** CIRISServer v0.7.5 does not link NodeCore
(`Cargo.toml:123`: "ciris-node-core — folds in at Server 1.0"), and none of the
242 routes in its `python/ciris_server/routes.tsv` lists media items or takes a
media payload. A path the node does not serve goes on to the node's AI
assistant where one is loaded (`src/compose.rs:1612-1626`, "THE BRAIN
FALLBACK"); the assistant hands it back, and the node answers 404 "no such
route on this node or its brain" (`src/proxy.rs:127-128`). A node with no AI
assistant answers a 404 with no body. Neither carries a reason id, so the draft
reads both as `not_served`, as CSD-135 §3 does. CIRISAgent 3.0.13 has no media
route. A route the server serves answers a refusal as `{error, reason_id,
detail}`, which is what the draft's `keyed_on: reason_id` reads.

| value | endpoint | owner | state |
|---|---|---|---|
| the list of media items with their payloads | no route; NodeCore library functions `ingest_image` / `ingest_audio` / `ingest_video` / `ingest_film` / `ingest_model_3d` (`src/ingest.rs:3452`, `:3475`, `:3498`, `:3524`, `:3548`) write them; the builders are exported to Python (`build_image_payload`, `python.rs:684`, and its siblings); no compose lists them except as rows in CSD-135's feeds; nothing composes the `cw_class` rows on an item | CIRISNodeCore; CIRISServer folds NodeCore at Server 1.0 | **missing** |
| the node's render policy | `GET /v1/media/policy` | CIRISServer v0.7.5 (`src/drive.rs:71-80`, the table `src/media_gate.rs:301-362`), called by CSD-007 | **live**; `renditions: false` (`media_gate.rs:360`) |
| the bytes, by digest | `POST /v1/federation/content/{content_id}` | CIRISServer 0.5.x (`src/federation_surface.rs:545` on `origin/main` @ `7af5d4eb`), called by CSD-047 | **0.5.x only**: v0.7.5's `routes.tsv` does not serve it (`docs/handoff/server-routes-v0.7.5-2026-12-21.txt`, `CIRISApiClient.fetchFederationContent`) |
| a rendition the client may draw | none: v0.7.5 compiles a renderer (`src/media_render.rs`, `lib.rs:259-260`, "not wired to a route yet") and mounts no route for it, and the policy says `renditions: false`. 0.5.255 served `GET /v1/files/{id}/rendition` with `renditions: true` (CSD-007 §3); this client never called it | CIRISServer#614 | **missing** on 0.6 and later; until it lands no tile opens |
| upload with description and disclosure | `POST /v1/files` uploads bytes (CSD-007; v0.7.5 `src/communities.rs:1813`) but carries no `alt_text`, rating, class or `is_ai_generated` | CIRISServer | **missing**: no route takes the media payload |
| report, block, mute, dispute, escalate | spec only (`FSD/MEDIA_SHARING.md:1265-1280`) | CIRISNodeCore | **missing**; CSD-065 holds the report flow that exists |

## 4. Flow (how)

Every tag is `proposed:`. Open the gallery at a community with one described
image and one family-scope image with no description:

```yaml
expect:
  state: populated
  each: {of: "proposed:media_gallery_item__ai_disclosure.*", matches: "^(Made with AI.*says the uploader|Not marked as AI-made by the uploader)$"}
  count: {of: "proposed:media_gallery_item__alt.*", min: 1}
```

On a node without the route, which is every node today:

```yaml
expect:
  visible: ["proposed:state_gallery_items__not_on_this_node"]
  absent:  ["proposed:state_gallery_items__empty"]
```

## 5. QA plan

Not drivable until a screen exists. Everything in §2.1 is read from source; no
claim was observed on a node. When a route exists, assert L10 directly: for every
`media_gallery_item.<id>` there is an `__alt.<id>` and an `__ai_disclosure.<id>`,
or the tile is the closed "Not shown" tile. Assert no 3D model is ever drawn
open, that an item an AI assistant attested reads "Made with AI" whatever its
field says, that a covered tile stays covered until shown and is covered again
after the grid asks again, and that a bare 404 never draws the empty sentence.

## 6. Status and asks

Sketched. The grid is written as a CSD5 draft (§2.1); no screen draws it.

Open questions, each with who decides:

1. **Where the grid goes, and what a media row in CSD-135 opens.** The card
   says each circle's Files tab; that grid of circles is test-mode only
   (CIRISClient#547), and CSD-149's Files is one list across circles. A feed
   row of a media kind names this card, which has no item page. Decides: the
   client lead (CSD-149's placement).
2. **"Add a description".** What it writes for an item already shared (a
   `supersedes` of the item, or another row), at which scope, and on which
   card; whether a 3D model gets a field at all. Decides: CIRISNodeCore for the
   row, CIRISConstitution for the 3D field (CC 3.3.13 already names one), then
   the client lead.
3. **Who filters by kind**: a list read that takes a kind, or one list the app
   filters. Decides: CIRISNodeCore and CIRISServer, when the route is written.
4. **A photo's metadata: CC and the owner's ruling read differently.** CC
   3.3.13 says the "sender canonicalises before hashing — which is also what
   strips EXIF / XMP / ID3 / ICC", and v0.7.5's renderer describes the same
   (`src/media_render.rs:11-17`, canonicalize at the sender's node, citing an
   owner ruling of 2026-11-18). That renderer has no caller in v0.7.5, so no
   node strips anything today. The owner ruled later, on 2026-12-14, that
   nothing is stripped by default: the person is told, shown it and offered
   removal before a send (CIRISClient#486). This card strips nothing and takes
   no send, so it records the disagreement and picks neither. Decides: the
   owner (the policy), CIRISConstitution (CC 3.3.13's text), then CIRISServer
   (whether its canonicalize step is ever wired).
5. **CC 3.3.13 and NodeCore disagree on the description and the disclosure.**
   CC: `alt_text`, video and film `captions` and a 3D `description` are
   mandatory, with no scope; an audio `transcript` is optional; `captions` is
   the sha256 of a separate `text/vtt` blob; the disclosure's value space is
   IPTC Digital Source Type, and on an agent-attested item an absent value
   resolves to generated (CC 3.4.14 R1). NodeCore: all three required only at
   `community` and wider (film at every scope), a transcript required there
   too, no 3D description, captions as inline text, and a bool with
   `generated_by` that defaults to `false` when absent (`ingest.rs:1108-1109`),
   so absent and `false` are one value. The draft draws a closed tile wherever
   an item has no description, and reads AI origin from the attester as well
   as the field, which holds under both.
   Decides: CIRISConstitution and CIRISNodeCore, between them.

Asks, one repo each:

* **CIRISNodeCore**: a description field for `model_3d`; require a description at
  every scope, or say which scopes may omit it and why; enforce the "at least one
  rating at federation scope" its image doc states (`ingest.rs:1091-1092`), which
  no builder checks; a compose that lists the media items at a circle with their
  payload fields and the `cw_class` rows on them; name the per-medium quality
  axes; questions 2, 3 and 5.
* **CIRISServer**: a route for that list at Server 1.0, refusals in the
  `{error, reason_id, detail}` envelope its other routes use.
* **CIRISServer**: an upload route that carries the media payload (description,
  rating, class, AI disclosure) and refuses a federation-scope item without
  them, as NodeCore's builders do; renditions (CIRISServer#614).
* **CIRISConstitution**: register `authenticity:*`; questions 4 and 5.
