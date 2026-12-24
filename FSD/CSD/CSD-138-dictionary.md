# CSD-138 — Dictionary (no content kind of its own; what must be decided first)

**CSD**: CSD-138 · **Standard**: CSD/3 (`CSD.md`) · **Origin**: the owner's request (2026-11-10), "inclusive of dictionary, articles, news, etc"
**Reads with**: CSD-136 (Library: the page an entry opens in, since CC makes an entry an encyclopedia article), CSD-135 (Feeds), CSD-005 (where the client's private-rooms-only ruling is recorded)
**Sources read**: first written against CIRISNodeCore `feat-scale-model-v0.7-fountain` @ `93b94e0`, CIRISConstitution `rc19` working tree and CIRISServer `origin/main` @ `7af5d4eb`. Re-read on 2026-12-22 against CIRISNodeCore `origin/main` @ `6d6a4ac` (that day's head; `SCHEMA.md`, `src/ingest.rs`), CIRISConstitution at this repo's pin (`6fb9daef`, registry `1.0-rc24`; `constitution/part_3_the_namespace.md`, `manifests/namespace_registry.json`, byte-identical to `client/ceg/namespace_registry.json`), CIRISServer v0.7.5 (`python/ciris_server/routes.tsv`) and CIRISAgent 3.0.13. Every NodeCore line below is at `6d6a4ac`; every CC line is at the pin
**Flow**: none. Nothing to drive

```yaml csd:stage
stage: envisioned
owner: CIRISClient
```

## 1. Mission (why)

**A person can look a word up and see what it means, in which language, with
examples and sources, and how the people they trust rate the entry.** That
is the aim. This card is `envisioned` because the screen beneath it is not
decided, and it says so rather than sketching fields no repo has defined.

Falsifiable, for the day it is sketched: a definition is never shown without its
language and its source, and a word this device holds no entry for says "No entry
for this word on this device", distinct from "Could not search".

**What CC rules (at the pin).** A dictionary has no content kind of its own:
CC makes its entry an existing kind. "A room for a dictionary, an encyclopedia or news is a
public room whose items are of that kind, and nothing else. A dictionary is the
worked instance. Its entry is an `encyclopedia_article` item for one headword in
one language, and a revision of the entry `supersedes` it. Entries relate by
`topical_relation:translation_of` across languages and by
`topical_relation:disambiguates` between senses" (`cohort_subkind: public`,
"What a public room holds", `part_3_the_namespace.md:1349`). Both relations are
canonical kinds of `topical_relation:{kind}` (`part_3_the_namespace.md:2538`).
CC 3.3.13's sub_kinds have no lexical one (`part_3_the_namespace.md:2566`), and
the registry has `encyclopedia:*` (owned by CIRISNodeCore, semantics CC 3.3.11)
and no lexical family. So two of the three decisions this card used to ask for
(its first, its own `sub_kind` or not; and its third, whether `encyclopedia:*`
serves) follow from CC, and the entry, once held, is the article CSD-136 draws.

**What exists today.** NodeCore builds an `encyclopedia_article` record
(`build_encyclopedia_payload`, `src/ingest.rs:284`), whose `project` may be
`wiktionary` (`src/ingest.rs:96-98`). `external_content`'s twelve `sub_kind`s
(`SCHEMA.md:1131`) have no lexical one, which agrees with CC. What NodeCore does
not have:

- **No lexical body.** An entry is a whole body with a key, a revision and a
  language (`EncyclopediaArticleSource`, `src/ingest.rs:78-116`). It has no
  headword field, no part of speech, no sense list, no pronunciation and no
  per-sense source; a structured body would be `application/json`
  (`src/ingest.rs:93-95`) with a schema nobody has written.
- **No language in the key.** The key is `{project_prefix}:article:{slug}`;
  the slug "should be project-stable across language editions", and an
  importer "MAY map to the language-specific slug or the QID"
  (`src/ingest.rs:79-85`). CC's entry is one headword in one language, so the
  same headword in two languages is two entries. Whether they get two keys is
  left to each importer, not ruled.
- **No `translation_of`.** NodeCore's `TopicalRelationKind`
  (`src/ingest.rs:190-215`) is a closed enum with `disambiguates` and no
  `translation_of`, so an importer cannot write the relation CC names between
  languages.

And nothing reads an entry: no route on CIRISServer v0.7.5 (`routes.tsv` has no
article, content or lookup route), none on CIRISAgent 3.0.13 (where the node
forwards a path it does not serve, and which answers it 404), and no
client call (CSD-136 §3).

## 2. Surface (what)

None, and no tags. An entry, once a node holds one, is CSD-136's article page
(its CSD5 draft, §2.1), which needs no card of its own. The screen this card
would add is the lookup: a word and a language in, the entries for it out. That
read has no route, no compose and no question shape anyone has ruled (which
rooms it searches, how it keys a headword, what it answers for "no entry"), so
there is nothing to bind.

**Why no CSD/5 blocks.** A draft models only what the card already rules, and
what is ruled here is the entry's kind, which CSD-136 already models. The lookup
would have to be invented: its input, its read and its answers. The card stays
CSD/3 until §6's questions 1 to 3 and 6 are answered.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "encyclopedia:*"
    use: display-only
    type: unconfirmed
    example: "an entry: an encyclopedia_article for one headword in one language (CC, part_3_the_namespace.md:1349), read as CSD-136 reads any article"
    renders: "CSD-136's page on the entry: its language, its project and revision, its body, its citations and its quality"
    tag: "proposed:doc_library_body.<contribution_id>"
  - ceg: x_private:dictionary_entry
    use: display-only
    type: unconfirmed
    example: "unconfirmed: no body shape exists"
    renders: "nothing yet. A headword, its language, senses with examples, and sources, once CIRISNodeCore defines a structured body for an entry (§6, question 2). The kind is settled (an encyclopedia_article); the body inside it is not"
    tag: "proposed:row_dictionary_sense.<n>"
```

```yaml csd:states
populated: {renders: "not designed: no lookup read and no entry body shape exist"}
empty:     {renders: "'No entry for this word on this device.' Only when a search answered with nothing"}
loading:   {renders: "the search field with a progress affordance and no sentence"}
error:     {renders: "'Could not search this device's dictionary', with the device's words; never the empty sentence"}
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| what an entry is | an `encyclopedia_article` item for one headword in one language, in a public room; revisions by `supersedes`; `topical_relation:translation_of` and `disambiguates` (`part_3_the_namespace.md:1349`) | CIRISConstitution | **ruled at the pin** |
| an entry's record | `build_encyclopedia_payload` (`src/ingest.rs:284`); no lexical body, no ruled language in the key, no `translation_of` (§1) | CIRISNodeCore | **partial** |
| look a word up | none: no route in CIRISServer v0.7.5 or CIRISAgent 3.0.13, no NodeCore compose, no client call | CIRISServer with CIRISNodeCore (§6) | **does not exist** |
| an entry's page | CSD-136's reads (record, body, revisions, quality); none served | CIRISNodeCore, CIRISServer (CSD-136 §3) | **missing** |

## 4. Flow (how)

None.

## 5. QA plan

None until §6's questions 1 to 3 and 6 are answered.

## 6. Status and asks

Envisioned. CC at the pin answers what this card first asked: a dictionary
entry is an `encyclopedia_article`, not a `sub_kind` of its own, and its quality
rows are `encyclopedia:*`, not a lexical family (§1). Before this card can be
sketched, these are still open, each with who decides:

1. **One entry per headword, or one per sense?** CC says an entry is "for one
   headword in one language" and that entries relate by `disambiguates`
   "between senses" (`part_3_the_namespace.md:1349`). Read one way, the senses
   live inside one entry's body; read the other, each sense is its own entry
   and `disambiguates` joins them. Decides: CIRISConstitution (the ruling's
   words), then CIRISNodeCore (the key).
2. **The body of an entry**: a media type and a schema for headword, part of
   speech, senses, examples, pronunciation and a source per sense, or a decision
   that the body is free text. Decides: CIRISNodeCore, which owns the content
   families and the ingest shapes.
3. **An entry's key.** `{project_prefix}:article:{slug}` has no language
   segment, and its slug may be shared across languages or not, at the
   importer's choice (`src/ingest.rs:79-85`); CC's entries are one per
   language. Decides: CIRISNodeCore.
4. **`translation_of` in NodeCore.** CC names it a canonical kind
   (`part_3_the_namespace.md:2538`; new kinds need no amendment), and
   `TopicalRelationKind` (`src/ingest.rs:190-215`) cannot write it. This is
   NodeCore lagging CC, recorded here and not decided by this card. Decides:
   CIRISNodeCore (add the kind); the CIRISConstitution owner is told.
5. **A lexical quality axis.** The family is `encyclopedia:*`. Whether an entry
   is rated on axes of its own (accuracy of a sense, attestation of usage) is
   open; if it is, each axis is a dimension under that family and carries its
   version segment (CC 3.1.7 R3, `part_3_the_namespace.md:712`). Decides:
   CIRISNodeCore for the dimension; CIRISConstitution only if a family of its
   own is ever wanted.
6. **The lookup read.** A headword and a language in; out, the entries the
   rooms this person reads hold for it, with a typed answer for "no entry",
   one for "this device does not serve a dictionary", and refusals in the
   `{error, reason_id, detail}` envelope, distinct from a failed read. Decides:
   CIRISServer (the route, Server 1.0), with CIRISNodeCore (the compose).
7. **The room.** CC places a dictionary in a public room. This client offers
   private rooms only, until blocking and the moderation operations are proven
   on a real node (the owner's ruling, 2026-12-17, recorded in CSD-005 §2).
   CC lets a non-member read a public room's content by asking a member's node
   (`part_3_the_namespace.md:1345`). Whether reading a dictionary's room that
   way falls under that ruling before then is open. Decides: the owner.

Asks, one repo each:

* **CIRISConstitution**: say whether a sense is inside an entry or an entry of
  its own (question 1).
* **CIRISNodeCore**: a body schema for an entry (question 2), a key rule for
  the same headword in two languages (question 3), `translation_of` in `TopicalRelationKind`
  (question 4), and the dimension for any lexical rating (question 5).
* **CIRISServer**: a lookup route once NodeCore folds in (Server 1.0), and
  CSD-136's article routes, since an entry's page is that page (question 6).
