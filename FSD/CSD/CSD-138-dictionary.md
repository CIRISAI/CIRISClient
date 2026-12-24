# CSD-138 — Dictionary (no content kind of its own; what must be decided first)

**CSD**: CSD-138 · **Standard**: CSD/3 (`CSD.md`); a CSD5 draft in §2.1, walked by `check_csd5_drafts.py` · **Origin**: the owner's request (2026-11-10), "inclusive of dictionary, articles, news, etc"
**Reads with**: CSD-136 (Library: the page an entry opens in, since CC makes an entry an encyclopedia article), CSD-135 (Feeds), CSD-005 (where the client's private-rooms-only ruling is recorded)
**Sources read**: first written against CIRISNodeCore `feat-scale-model-v0.7-fountain` @ `93b94e0`, CIRISConstitution `rc19` working tree and CIRISServer `origin/main` @ `7af5d4eb`. Re-read on 2026-12-22 against CIRISNodeCore `origin/main` @ `6d6a4ac` (that day's head; `SCHEMA.md`, `src/ingest.rs`), CIRISConstitution at this repo's pin (`6fb9daef`, registry `1.0-rc24`; `constitution/part_3_the_namespace.md`, `manifests/namespace_registry.json`, byte-identical to `client/ceg/namespace_registry.json`), CIRISServer v0.7.5 (`python/ciris_server/routes.tsv`) and CIRISAgent 3.0.13. For §2.1, on 2026-12-24, the same list and `Cargo.toml` of CIRISServer v0.7.8 (`04c66e84`). Every NodeCore line below is at `6d6a4ac`; every CC line is at the pin
**Flow**: none. Nothing to drive

```yaml csd:stage
stage: envisioned
owner: CIRISClient
```

## 1. Mission (why)

**A person can look a word up and see what it means, in which language, with
examples and sources, and how the people they trust rate the entry.** That
is the aim. This card is `envisioned` because the screen beneath it is not
decided, and it says so rather than sketching fields no repo has defined. What it
does rule of the lookup is written as a draft (§2.1).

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

And nothing reads an entry: no route on CIRISServer v0.7.5 or v0.7.8 (`routes.tsv` has no
article, content or lookup route), none on CIRISAgent 3.0.13 (where the node
forwards a path it does not serve, and which answers it 404), and no
client call (CSD-136 §3).

## 2. Surface (what)

No screen, and no tag in the app. An entry, once a node holds one, is CSD-136's article page
(its CSD5 draft, §2.1), which needs no card of its own. The screen this card
would add is the lookup: a word and a language in, the entries for it out. That
read has no route, no compose and no question shape anyone has ruled (which
rooms it searches, how it keys a headword, what it answers for "no entry"), so
every tag below is `proposed:`.

**Why a draft, and how far it goes.** The card rules little of the lookup: what
goes in, what is said for each way it can end, what stands beside every entry
and where an entry leads. That much is written in §2.1 as a CSD5 draft, so that
it is walked and does not wait for a screen. What only §6's open questions can
settle is not in it, and §2.1 lists it.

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
    renders: "in the lookup's answer, one row per entry, never without its language and its source; a press opens CSD-136's page on it. Nothing of what the entry says yet: a headword, senses with examples and a source per sense come once CIRISNodeCore defines a structured body for an entry (§6, question 2). The kind is settled (an encyclopedia_article); the body inside it is not"
    tag: "proposed:row_dictionary_entry.<entry>"
  - ceg: x_private:dictionary_question
    use: emit
    type: string
    example: "run, in English"
    renders: "two fields: the word, and the language it is looked up in (`input_dictionary_language`)"
    tag: "proposed:input_dictionary_word"
```

```yaml csd:states
populated: {tag: "proposed:state_dictionary_entries", renders: "one row per entry, each with its language and its source. What a row says of the entry itself is not designed: no entry body shape exists"}
empty:     {tag: "proposed:state_dictionary_entries__empty", renders: "'No entry for this word on this device.' Only when a search answered with nothing"}
loading:   {tag: "proposed:state_dictionary_entries__loading", renders: "the search field with a progress affordance and no sentence"}
error:     {tag: "proposed:state_dictionary_entries__error", renders: "'Could not search this device's dictionary', with the device's words; never the empty sentence"}
refused:   {tag: "proposed:state_dictionary_entries__refused", renders: "the same sentence, with the device's words: it answered, and said no by a reason id (§6, question 6)"}
not_on_this_node: {tag: "proposed:state_dictionary_entries__not_on_this_node", renders: "'This isn't available on this device yet.', the app's sentence for a read this device doesn't have (`mobile.chat_moderation_not_on_this_node`). Every device answers so today (§3); never the empty sentence"}
```

### 2.1 The lookup as a function of its inputs (a CSD5 draft)

This section writes the lookup as the three CSD/5 blocks of `FSD/CSD5.md`: what
it reads, what it draws in each state, and what a person can do there. Nothing
in `client/` draws it and no client call makes its read (the code gap below), so
it cannot be gated. The blocks are under draft fences and
`packaging/check_csd5_drafts.py` walks them, held to the laws a gated card is
held to. A draft has no TLA+ module and no cases. The blocks move into gated
fences when a screen is built and its Kotlin file is named in the view.

**Where each part comes from.** The word and the language are §2's. What is said
for each way a lookup can end is §2's `csd:states`, and the answers are the ones
§6's question 6 asks the route for. An entry's language and source are §1's, and
the page it opens is CSD-136's. Nothing was observed on a node: no node of any
version serves a lookup.

**Reading the blocks.**

* **A word and a language go in.** Look up is disabled, with "Required", until
  both are given: an entry is for one headword in one language (§1), so a word
  alone is not the question. Changing either drops the answer, so an entry is
  never drawn under a word or a language it was not asked for (L11).
* **While the device searches**, both fields stay, a progress affordance is
  drawn and no sentence is.
* **Entries** (`found`). One row each, and with every row its language and its
  source: the three are drawn under one guard and from one answer, so there is
  no state with an entry and without either. Pressing a row opens CSD-136's page
  on that entry and leaves this one.
* **"No entry for this word on this device"** is drawn for one answer only,
  `no_entry`: the device searched and holds none (L3).
* **"Could not search this device's dictionary"** has two states, because a
  lookup can end there in two ways. `refused`: the device answered and said no,
  by its reason id, and its words stand with the sentence. `error`: the read
  failed. Neither is ever drawn as "No entry", and Look up is there to ask again.
* **A device with no dictionary to search** (`not_served`, a 404 with no reason
  id) is its own state and says so. It is what every device answers today.

**Not in the model, and why.** Each of these waits for someone's answer, and the
draft takes no side:

* *One entry per headword, or one per sense* (§6, question 1). `entry` is one row
  of the answer, whichever it turns out to be, and how many rows a word gets is
  not said.
* *The body of an entry* (question 2): its senses, examples, part of speech and
  pronunciation. Nobody has written its shape, so a row draws nothing from it.
* *An entry's key* (question 3). `entry` stands in the rows' tags for the key
  CIRISNodeCore settles on.
* *Entries that belong together* (questions 1 and 4), in two languages or in two
  senses. NodeCore can't write the relation between languages (§1), so no row
  points to another.
* *How good an entry is* (question 5). CSD-136's page draws an article's quality;
  whether an entry is rated on axes of its own is open.
* *Which rooms are searched* (questions 6 and 7). The read takes the word and the
  language and names no room.
* *Which languages there are to choose from, and which one stands there first.*
  The card names no list, so the draft draws a field and starts it blank. The
  client lead decides when the screen is built.
* *What sends the question.* The card rules the question and not the press. The
  draft asks at a press of Look up, as CSD-144's lookups do; asking while the
  person types is the other reading, and the client lead's.

Beside these the walk leaves out what it leaves out of every card: more than one
entry at once, words and layout (`CSD5.md` §6).

```yaml csd:code_gaps
- id: dictionary-lookup-not-served
  card: 'a lookup of a word in one language: the entries this device holds for it, each with its language and its source, or that it holds none, that it has no dictionary to search, its refusal in its own words, or that it could not be searched (the draft''s read `entries`)'
  code: 'no screen draws this card, no client call makes the lookup and no server serves one: python/ciris_server/routes.tsv of CIRISServer v0.7.5 and v0.7.8 has no article, content or lookup route, neither version links NodeCore (Cargo.toml:123), CIRISAgent 3.0.13 has no such route, and no NodeCore compose answers the question (section 3). So the read `entries` is `via: none` and carries `answer = not_served`'
  issue: 'CIRISClient#737'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_dictionary_entries'
  blocked_on: 'CIRISServer: a lookup route (Server 1.0), with a compose from CIRISNodeCore (section 6, question 6); then a screen here'
```

```yaml csd5-draft:inputs
local:
  # The word to look up, as the person types it.
  word:     {type: text}
  # The language it is looked up in. The card names no list of languages, so it is a field.
  language: {type: text}
reads:
  # The lookup: a word and a language in, the entries for it out. No server serves it, no NodeCore compose answers it
  # and no client call makes it (section 3). Its answers are the ones section 6, question 6 asks for:
  #   found:      the entries, one or more.
  #   no_entry:   the device searched and holds none for this word in this language.
  #   refused:    {error, reason_id, detail}: the device said no.
  #   not_served: this device has no dictionary to search. Today a 404 with no reason id, from every node.
  # A lookup that gets no answer is a failed read.
  entries:
    via: none
    gap: dictionary-lookup-not-served
    of: [word, language]
    carries:
      answer: {type: enum, values: [found, no_entry, refused, not_served], keyed_on: reason_id}
defs:
  has_entries: "entries = ok and entries.answer = found"
```

```yaml csd5-draft:view
flow: dictionary
kotlin: []
instances:
  - {id: page, primitive: CardShell}
  # Each field's edit drops the answer (L11).
  - {id: word, primitive: Field, var: word, on_change: [{drop: [entries]}]}
  - {id: language, primitive: Field, var: language, on_change: [{drop: [entries]}]}
  - id: entries
    primitive: StateBlock
    of: entries
    states:
      idle:             "entries = idle"
      loading:          "entries = pending"
      error:            "entries = failed"
      refused:          "entries = ok and entries.answer = refused"
      not_on_this_node: "entries = ok and entries.answer = not_served"
      empty:            "entries = ok and entries.answer = no_entry"
      populated:        has_entries
  # One row per entry, and with each its language and its source (section 1: never without them).
  - {id: entry, primitive: ItemRow, of: entries, per: entry, present: has_entries}
  - {id: entry_language, primitive: FieldRow, of: entries, per: entry, present: has_entries}
  # The project the entry comes from, as CSD-136's page says it of an article.
  - {id: entry_source, primitive: FieldRow, of: entries, per: entry, present: has_entries}
```

```yaml csd5-draft:acts
acts:
  # Drawn while no lookup is out; disabled until there is a word and a language.
  - {id: look_up, present: "entries != pending", enabled: "word != blank and language != blank", reason: mobile.common_required, effect: [{ask: entries}]}
  # A press on an entry's row opens CSD-136's page on it.
  - {id: open_entry, per: entry, present: has_entries, effect: [{leave: true}]}
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| what an entry is | an `encyclopedia_article` item for one headword in one language, in a public room; revisions by `supersedes`; `topical_relation:translation_of` and `disambiguates` (`part_3_the_namespace.md:1349`) | CIRISConstitution | **ruled at the pin** |
| an entry's record | `build_encyclopedia_payload` (`src/ingest.rs:284`); no lexical body, no ruled language in the key, no `translation_of` (§1) | CIRISNodeCore | **partial** |
| look a word up | none: no route in CIRISServer v0.7.5, v0.7.8 or CIRISAgent 3.0.13, no NodeCore compose, no client call | CIRISServer with CIRISNodeCore (§6) | **does not exist**. Gap `dictionary-lookup-not-served` |
| an entry's page | CSD-136's reads (record, body, revisions, quality); none served | CIRISNodeCore, CIRISServer (CSD-136 §3) | **missing** |

## 4. Flow (how)

None.

## 5. QA plan

Nothing to drive until §6's questions 1 to 3 and 6 are answered. Until then the
draft of §2.1 is walked by `check_csd5_drafts.py`.

## 6. Status and asks

Envisioned, with a CSD5 draft of the lookup (§2.1). CC at the pin answers what this card first asked: a dictionary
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
