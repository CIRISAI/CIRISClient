# CSD-006 — The receipt (the template every CEG item asserts)

**CSD**: CSD-006 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec §2
**Flow**: `testing/flows/csd-006-receipt.yaml` (floor `>=0.5.225`) — driven on the first surface that binds the template (Contacts, CSD-005)

```yaml csd:stage
stage: testable
owner: CIRISClient
```

## 1. Mission (why)

**Every item that came off the wire as a signed claim carries one sign, and the
sign opens the same sheet, "Details": what the thing is, what can be done with it, and
what proves it.** If a row has no sign it is not a CEG item; it is app chrome, and a
person can tell by looking which things on screen are claims and which are furniture.
Serves **Transparency**: the five facts are the CC 2.1 envelope, in a person's words
above and as they came below, and a card's field and its entry here read one table
(`ceg/Dimensions.kt`) so they cannot drift apart.

## 2. Surface (what)

```yaml csd:surface
surface: contacts
screen: Contacts
```

The receipt is a sheet, not a surface: it opens over whichever surface holds
the item. It is bound here to the first surface that carries it (CSD-005) so
the checker has a hop to derive; a card CSD binding the receipt names its own
surface and reuses these fields verbatim.

```yaml csd:shows
registry_sha256: 2143184473b97c5f807422276788a54a78a41798e68b720decd4dea968e125da
fields:
  - ceg: x_private:subject_key_ids
    use: display-only
    type: "list[string]"
    example: ["wa-peer-4a19c2"]
    renders: "Who it is about: the names this device knows for the people this record names, where that is not the heading already; the keys are under For support"
    tag: receipt_subject
  - ceg: x_private:attesting_key_id
    use: display-only
    type: string
    example: "wa-self-88b1"
    renders: "Who sent it: the name of whoever signed this record, You, or Someone you haven't named yet; the key is under For support"
    tag: receipt_attester
  - ceg: x_private:cohort_scope
    use: display-only
    type: "enum[self,family,community,affiliations,species,biosphere,federation]"
    example: "family"
    renders: "Who can see it: a ScopePill that names the circle the node sent (self, family, community, affiliations or federation). A row at species or biosphere is said in words, by its own name and under no other scope's pill; since registry draft 8 a pill may name each of the seven (CIRISConstitution#292), and this sheet does not draw one for these two yet. Any other word is drawn as it was sent"
    tag: receipt_scope
  - ceg: x_private:dimension
    use: display-only
    type: string
    example: "consent:replication:v1"
    renders: "What it is: the family's plain label with its gloss; the bound wire dimension is under For support"
    tag: receipt_dimension
  - ceg: "consent:{kind}"
    bind: {kind: scope}
    use: display-only
    type: string
    example: "consent:scope:share"
    renders: "consent:scope and its value as it came, under For support: the leaves have no words of their own yet"
    tag: txt_receipt_support
```

**The sheet from the top** (the client lead, 2026-12-25; until 0.8 it drew five rows
every time, with the raw field names, and for a contact four of them said "This was
not provided." in red above what one could do).

1. **Its heading is what it is about**: the person's name, the file's, the group's,
   under the small word "Details", as a message's sheet is called (CSD-091 §2.5).
2. **What the person can do**, and right under it what an act does or why one is off.
3. **The facts that came, in words**: a key is the name this device knows for it, "You",
   or "Someone you haven't named yet"; the circle is its pill; the kind of record is its
   family's label. A family without words of its own, and the rule a record follows, have
   none to say and stand only below.
4. **"For support"**: every value as it came, whole and under its own name, and Copy.

**A fact is one of four things, and none is kept quiet.** It was SENT (`Fact.Wire`);
the constitution FIXES it for this kind of record so it is true without being sent
(`Fact.ByRule`, with the section named beside the value under "For support"); it was not
sent (`Fact.NotSent`): it has no line of its own and is named once, "Not provided: ...",
under "For support"; or it was not sent and HAS to be there (`Fact.Missing`): that is
said where it stands, in the error tone, "This is missing here, and it has to be there."
That is the signer of a signed record and nothing else today: a consent that names
nobody, a file or a note without an author. Where the app has a line of its own about a
record (`Fact.InOurWords`), it is said in the fact's place, and the fact is still named
as not provided: our words are never drawn as a value that was sent. Never a guess.
No law of the registry asks for an absent fact to have a row
(`packaging/csd5/ui_primitives.json`, `ReceiptSheet`: its slots and no rule of presence).

The five envelope members are `x_private:` because they are CC 2.1 envelope
members, not registry families — the same convention CSD-004 established for
`attesting_key_id`. `consent:scope` is the one that IS a family leaf
(`consent:{kind}` bound to `scope`, CC 3.3.1).

```yaml csd:states
populated: {tag: sheet_receipt}
empty:     {renders: "there is no empty receipt — a row without a claim has no sign, so the sheet never opens on nothing"}
loading:   {renders: "the sheet does not load; it renders the facts the row already holds"}
error:     {tag: receipt_attester, renders: "a signer that has to be there and isn't is said in the error tone; every other fact that did not come is named under For support, and the sheet itself does not fail"}
```

### 2.1 The sheet as a function of its inputs (CSD/5)

**What is modelled.** `ui/primitives/ReceiptSheet.kt`, the sheet, as it is drawn
on its first binding: a contact's receipt on People (`contacts`). The surface id is
shared with CSD-005, CSD-092 and CSD-109, and each card declares only what its own
file draws (`CSD5_GUIDE.md`, Step 1). CSD-005 declares the sheet itself on People:
`receipt` (the sheet, one per contact), the sign that opens it, its Close
(`receipt_close`) and the Remove it offers (`remove`, the write). This card declares
what the sheet draws inside: its heading, the facts in words, the agent a grant is for, and
what stands under "For support". The sheet asks nothing of its own. It is handed the facts the row
already holds (`ui/screens/PeopleSupport.kt` `contactReceipt`), so its one input is the
row of People's list it opens over, and the model takes that answer as the sheet
opens. Before that answer, and if it failed, the sheet draws nothing; in the code it is
never open then, because the sign is on a row that was answered.

**What a node really does, read from CIRISServer v0.7.5** (nothing here was observed on a
running node):

* **No list route sends the envelope.** `GET /v1/contacts` answers, per contact,
  `display_name`, `alias`, `given_name`, `mutual`, `key_id`, `fed_id`, `node`,
  `identity`, `kind`, `dial_hints`, `recorded_at` and `contact`, with
  `chat_community_id` and `chat_started` where known (`list_contacts`,
  `src/contacts_chat.rs:762-849`), and no `grant`. `grant_receipt` is still defined
  (`src/peer.rs:1308`) and nothing calls it. So on a 0.6 node every contact's receipt is
  the one with nothing signed, which is what a 0.6 contact is: an entry kept on this
  node (CSD-005 §3.1).
* **A 0.5 node from 0.5.217 sends it** as the row's `grant`, and the sheet then reads
  all five facts off it, with the agent it is for (`for_key_id`). That is the
  `row.grant` member below, as this card recorded it at 0.5.217; it was not re-read
  here.

**Which facts are which on this binding.** "Who it is about" is the row's own `key_id`
when there is no grant: the node sent it, and the heading says whom it is. Who sent it, who can
see it and the rule are not provided. "What it is" depends on the node's edition
(`GET /v1/federation/conformance`, `edition`): on edition 1 a grant-less row names the
consent rule `ByRule` (`consent:replication:v1`, CC 3.3.7); on any other edition it is
not provided, and a sentence of the app's own stands in its place, "A contact kept on this device only. Nothing was
signed." (`mobile.receipt_contact_local`), except on a node with `contacts:remove-ends-contact` (§6, open
question 3). Until 0.8 the sheet also had a row for holders and one for notes others
left; no route sends notes, and only a file has holders, whose row is the file's own
(CSD-007). The edition and the kind of each fact
change what a row says. Whether the kind of record is said at all is `row.what`. One row is wrong today, in the code: "What it is" on a node whose edition
was not read (gap `local-sentence-on-unread-edition`). Whether the sentence's words are true of
a contact a v0.7.5 node added is §6, open question 3.

**What the model leaves out.** The sheet's acts. Open chat, Rename and Remove are
drawn by this file, and each is People's: CSD-005 opens the chat, holds the rename and
sends the remove. The line an act that cannot be taken yet draws
(`receipt_act_unavailable`) is never drawn on People, since no contact act is
unavailable; a binding that has one declares it. The sheet's own tags are fixed in the
primitive and shared by every binding (§6, open question 1).

```yaml csd:inputs
reads:
  # The row the sheet is opened over: one contact of People's list, GET /v1/contacts at the node URL (CSD-005's
  # `contacts`). The sheet asks nothing; contactReceipt builds its facts from the row People already holds.
  #   grant: the row carries `grant`, the envelope `peer.rs::grant_receipt` builds (0.5.217 and later, as recorded).
  #          CIRISServer v0.7.5 `list_contacts` (src/contacts_chat.rs:762-849) sends no such member: every contact's
  #          receipt on a 0.6 node is the grant-less one.
  row:
    via: {verb: GET, path: /v1/contacts}
    of: []
    carries:
      grant: {type: bool, facet: data}
      # The kind of record is sent, fixed by the rule, or said in the app's own words. Not so on a 0.6 node that ends a
      # removed contact everywhere (section 6, open question 3).
      what:  {type: bool, facet: data}
    where:
      - "not row.grant or row.what"
# Once it holds the row the sheet asks nothing and offers nothing of its own: it is closed by People's
# `receipt_close`, and its acts are People's (CSD-005).
terminal: "row != idle"
terminal_why: "CSD-006 section 2.1: once it holds the row the sheet asks nothing and offers nothing of its own; it is closed by CSD-005's receipt_close"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/primitives/ReceiptSheet.kt
instances:
  # What it is about: the contact's name.
  - {id: receipt_title, primitive: FieldRow, of: row, per: contact, present: "row = ok", was: txt_receipt_title}
  # The facts that came, in words, in the order they are drawn. Who it is about has no row where the heading says it. Who
  # sent it is also drawn where a signed record names nobody, in the error tone.
  - {id: receipt_subject, primitive: FieldRow, of: row, per: contact, present: "row = ok and row.grant", was: receipt_subject}
  - {id: receipt_attester, primitive: FieldRow, of: row, per: contact, present: "row = ok and row.grant", was: receipt_attester}
  - {id: receipt_scope, primitive: FieldRow, of: row, per: contact, present: "row = ok and row.grant", was: receipt_scope}
  - {id: receipt_dimension, primitive: FieldRow, of: row, per: contact, present: "row = ok and row.what", was: receipt_dimension}
  # Which of my agents a grant is for. Drawn only with a grant that says one.
  - {id: receipt_for_agent, primitive: FieldRow, of: row, per: contact, present: "row = ok and row.grant", was: receipt_for_agent}
  # Every value as it came, under its own name; and the names of those that did not come.
  - {id: receipt_support, primitive: FieldRow, of: row, per: contact, present: "row = ok", was: txt_receipt_support}
  - {id: receipt_not_provided, primitive: FieldRow, of: row, per: contact, present: "row = ok", was: txt_receipt_not_provided}
```

```yaml csd:acts
acts:
  # The sheet opens over a row of People's answer (CSD-005 `receipt`). Not a control of this card, and no tag is
  # drawn for it; the model writes it as a press, offered once, as CSD-005's `load`.
  - {id: receipt_facts, present: "row = idle", effect: [{ask: row}]}
  # Copies what stands under "For support" to the clipboard, and changes nothing.
  - {id: receipt_copy, present: "row = ok", effect: [], was: btn_receipt_copy}
```

```yaml csd:code_gaps
- id: local-sentence-on-unread-edition
  card: 'an edition that was never read is not taken for a 0.6 node: the sentence is said only when the node answered edition 2'
  code: 'contactReceipt draws the sentence on any edition other than 1, `NodeEdition.UNKNOWN` included (the conformance read not made yet, or not answered), so on a 0.5 node, where a contact is a signed consent grant, a grant-less row can say "Nothing was signed."'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/PeopleSupport.kt
  open_while: 'else if \(localDimension\.isNotBlank\(\)\)'
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| the envelope on every list route | per surface | CIRISServer | **0.5 only**: live since 0.5.217, as recorded below. CIRISServer v0.7.5 attaches it to no route: `grant_receipt` (`src/peer.rs:1308`) has no caller |
| the row a contact's receipt opens over | `GET /v1/contacts` at the node URL | CIRISServer | live; v0.7.5 `list_contacts` (`src/contacts_chat.rs:762-849`) answers no `grant`, so every contact's receipt is the grant-less one (§2.1) |
| the node's edition, which decides "What it is" on a grant-less row | `GET /v1/federation/conformance` (`edition`; a 0.5 node has no such member) | CIRISServer | live; read by the app, never the version string. An unread edition is drawn as a 0.6 node today (gap `local-sentence-on-unread-edition`) |
| whether the add signed rows addressed to the contact | none: `GET /v1/contacts` does not say. At v0.7.5 the add (`POST /v1/contacts`, `add_contact_for_owner`) answers it once, as `device_rows_addressed` (`src/contacts_chat.rs:1300`), which the client does not read | CIRISServer | not on the list row; §6, open question 3 |

**On 0.5 the substrate served the envelope.** It was built once as `grant_receipt` (`CIRISServer src/peer.rs:1524-1560` at 0.5.217 —
`subject_key_ids`, `attesting_key_id`, `cohort_scope`, `dimension`,
`consent_prefixes`, plus `valid_until` / `row_expires_at`) and attached per row
on five reads: `GET /v1/contacts` (`src/contacts_chat.rs:1704-1712`),
`GET /v1/drive` and `GET /v1/files/{id}/meta` (`src/drive.rs:1521` `envelope_of`,
called `:1844`, `:1965`), `GET /v1/families/{id}` (`src/family_api.rs:561-568`),
`GET /v1/chat/{cid}/messages` (`src/contacts_chat.rs:2588-2596`) and the
`/v1/memory/query` CEG projection (`src/memory_api.rs:663-671`).

**`GET /v1/notes` is the one read that does NOT carry it** — `read_notes` in
`src/drive.rs` never calls `envelope_of`. A note is a CEG item by the rule in §1,
so a Notes card binding this template has `Fact.NotSent` for each. That
is a row to ask for, not a reason to hide the sign. **On 0.6 each note
row carries two of the facts:** v0.7.5 `message_json` (`src/communities.rs:919`)
sends `cohort_scope` (`community`, the self room being a room) and `dimension`
(`chat:message:v1`). `noteReceipt` (`NotesScreen.kt`) draws both as sent, and
`Fact.NotSent` where a row has none; it never draws a scope of its own (it drew
`self` until CIRISClient#605).

**The first binding reads all five off the wire.** `models/federation/Contact.kt`
decodes the row's `grant` (`ContactGrant`: every member of `peer.rs::grant_receipt`)
and `ui/screens/PeopleSupport.kt::contactReceipt` renders each fact from it —
`wireFacts == 5` (`PeopleSupportTest`). `grant_receipt` is attached under the
key `grant`, `null` when the node holds no readable receipt.

**Which facts a binding may fix `ByRule`.** Only a
fact the constitution or the route fixes for EVERY row of that kind. A binding
that wants a `ByRule` fact names the section that fixes it.

**A contact on 0.6, and what its row does not say.** A contact is an entry kept
on this node, not a consent grant (CSD-005 §3.1), and `GET /v1/contacts`
sends no `grant`. The add can sign rows all the same (CSD-005 §2.1): with the person's
key open on this node, or through the person's other node on a device that holds no key
of theirs, it signs the person's owner binding of this node and their device occurrence,
both addressed to the contact (v0.7.5 `add_contact_for_owner`,
`src/contacts_chat.rs:1167-1186`; `address_to_contact`, `src/rooms.rs:4464-4543`), and
the list row says nothing of it. "What it is" (`receipt_dimension`), the attester, the
scope and the rule are each named as not provided, and in the place of "What it is" stands "A
contact kept on this device only. Nothing was signed." (en `mobile.receipt_contact_local`),
except on a node with `contacts:remove-ends-contact` (0.7.7 on; §6, open question 3).
The sheet names no consent and guesses no audience. That sentence is this
client's, not the node's, so it is not drawn as a value the node sent, and it is said
only when the node answered edition 2. The code breaks the second rule today: it draws
the sentence on any edition but 1, an edition it never read included (gap
`local-sentence-on-unread-edition`). Whether its words are true of a contact added at
v0.7.5 is §6, open question 3.

**Where this template does NOT apply, and says so.** The Moderation card
(CSD-065) files a `ModerationEvent` and gets back `{attestation_id, duty}`
(`src/safety/moderation.rs:413`); the enforcement ladder's results are
per-target outcomes with the node's own sentences, not signed rows. Neither
carries the envelope, so neither has a sign: by §1's rule they are
furniture until the node sends the five facts, and CSD-065 §3 names the
envelope on the moderation response as the row to ask for rather than drawing
a receipt of `ByRule` guesses.

## 4. Flow (how)

Bound per surface; CSD-005 §4 is the first instance.

## 5. QA plan

**`testable`**: the flow (`testing/flows/csd-006-receipt.yaml`, floor `>=0.5.225`, `fixture: two_node`) passes on all five legs of five-platform run 36775704425 (node v0.5.217) — Linux, macOS and Windows desktop, the Android emulator and the iOS simulator. The two-node fixture (`testing/gate/two_node.py`) seeds a contact, and the flow opens `btn_receipt_${PEER_KEY_ID}` and asserts all five facts, the wire dimension, the rule off the wire (`chat:` among the grant's prefixes) and the close. The grant-less step skips by design when the node sends the grant. csd_005's `cleanup:` closes the add card, dismissing its line first (a card kept up by its line does not close on the header toggle). Until CIRISClient#427 the flow depended on that: People's list was a LazyColumn under the card that `/scroll` could not reach, and on a phone an open card left it no height, so the Android leg of run 49008636240 found the row "composed but off screen after scrolling". Over a list with rows the card and the requests are now the list's first items, and the list is drivable (`rememberTestableLazyListState`), so the row is reached by scrolling with the card open too.

A card CSD that binds this template asserts `txt_receipt_title`, `txt_receipt_support` and
the facts its rows are sent after clicking its `btn_receipt_<id>`; a card whose rows are furniture
asserts `absent: [btn_receipt_*]` instead.

**Tested by drawing.** `ReceiptSheetDrawnTest` reads the sheet in English: each circle by
its own name, the facts in words above and the values as they came below, what did not
come named once, and a signer that has to be there and is missing.

**The CSD/5 model** (§2.1) is the sheet before and after it holds its row, with and without a grant. `formal/csd5/CSD006.tla` is the same model for TLC.
The derived tags (`python3 packaging/check_csd5.py --tags CSD-006`) are this binding's
and are not yet drawn: the primitive draws one fixed tag per row on every binding.

**Observed and read.** The five-platform run above observed the sheet on node v0.5.217,
with a grant. Everything about a 0.6 node in §2.1 and §3 was read from source,
CIRISServer v0.7.5 (`src/contacts_chat.rs`, `src/peer.rs`, `src/rooms.rs`), and from the client's
`PeopleSupport.kt`, `Receipt.kt` and `ReceiptSheet.kt`; the grant-less sheet on a 0.6
node has not been observed by this card's flow, which skips that step when the node
sends a grant.

## 6. Open questions

Each stays open until the one named answers it.

1. **Whose are the sheet's tags?** The primitive draws `sheet_receipt`,
   `btn_receipt_close`, `receipt_subject` and the rest under one fixed name on every
   binding (People, Files, Notes), and `sheet_receipt` starts with a ConfirmSheet's
   prefix. The registry's ReceiptSheet has the facts as slots of the sheet
   (`fact_1` to `fact_5`, `holders`, `notes`, `acts`, `open`), so each binding's sheet
   would carry its own. This card declares the facts as rows of People's sheet because
   CSD-005's `receipt` declares no slots and CSD-005 names no `ReceiptSheet.kt`; the
   sheet itself and its Close are left to CSD-005, which declares them. Once the
   primitive takes its tags from the binding (its root already takes `tag`), the facts
   are the binding's slots and these rows go. Until then three tags of the file are
   claimed by no card: `sheet_receipt`, `btn_receipt_close` and `receipt_act_unavailable`
   (`python3 packaging/check_csd5.py --unclaimed CSD-006`). This card is the first to
   name `ReceiptSheet.kt`, so the gate's record of unclaimed tags (`unclaimed_tags` in
   `packaging/csd5/baseline.json`) holds none of the three, and the whole gate fails on
   them until it does or CSD-005 claims the sheet and its Close with `was:` rows. Who
   decides: CIRISClient (Eric), with CSD-005's open question 3 (four cards on one surface).
2. **What a 0.6 receipt says for a signed item.** At v0.7.5 nothing builds the envelope the
   0.5 routes attached: `grant_receipt` has no caller and `envelope_of` is gone from
   `src/drive.rs` (§3). What the rows send instead, the same at 0.7.8: a message or a note
   row sends `attesting_key_id`, `subject_key_ids` (always empty), `cohort_scope` (always
   `community`) and `dimension` (`message_json`, `src/communities.rs:919-991`); a file row
   sends `author` alone (`file_json`, `:1278-1294`); no row says which rule it follows. Who
   decides: CIRISServer, which members a file row carries and where the rule is read from
   (CIRISServer#1026).
3. **What a 0.6 contact's receipt says it is.** The sentence the code draws under
   "This was not provided.", "A
   contact kept on this device only. Nothing was signed.", was written for an add that
   signs no row. An add by a person's code signs their owner binding of this node and
   their device occurrence, addressed to the contact, whenever the person's key is open
   on this node or their other node addresses them (§3), and the list row does not say
   whether it did. By this card's rule (the sheet draws what the node sent, what a rule
   fixes, or "This was not provided.") "What it is" on a 0.6 contact is not sent. The
   same rule (§1) says a row that carries no signed claim has no sign, and a 0.6
   contact row is drawn with one because the sheet holds the contact's acts (CSD-005).
   From 0.7.7 on (`contacts:remove-ends-contact`) the sentence also contradicts the sheet
   it stands on. A contact there is a signed row addressed to them, copied to all of this
   person's devices (v0.7.8 `src/contacts_chat.rs`, above `adopt_contacts_of_owner`), and
   the sheet says under Remove that they are taken off the contacts on all of those devices
   and that theirs are told. So until this is answered the app says nothing of its own
   there: "What it is" reads "This was not provided." alone. Older nodes keep the sentence.
   Whether the receipt says "not provided" there, or a sentence that claims only what
   this node keeps, and whether a 0.6 contact has a receipt at all: CIRISClient (Eric)
   decides. Whether the list row carries what was signed for the contact
   (`device_rows_addressed`, or the rows themselves): CIRISServer decides
   (CIRISServer#1061).
