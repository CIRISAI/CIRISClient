# CSD-008 — Notes to self (the chat of one, in Just me › Chats)

**CSD**: CSD-008 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, B3 ("Files holds files") and B4 (Just me)
**Pairs with**: CSD-007 (Files: the drive plane these notes are rows of) · CSD-107 (Where is this file — each note's receipt opens it) · CSD-010 (Interact: the other card in Just me › Chats, when an agent is attached)
**Flow**: `testing/flows/csd-008-notes-to-self.yaml`

```yaml csd:stage
stage: testable
day_one: true
owner: CIRISClient
```

## 1. Mission (why)

**A person can write themselves a note and read it back on any of their
devices, with no agent involved.** The server's model is that a note is a
message in the self room (`POST /v1/notes` writes an UNNAMED `text/plain` row
there); the design's is that a chat is a group of two, so a note to self is
the group of one and belongs in Chats, not Files. Serves **Contextual
Integrity**: a note's audience is the person's own devices and nothing else,
and the drive lists it under `self` for that reason.

**Photos and files belong here too** (the owner, 2026-12-25: the chat with oneself
takes what every other chat takes). The field has the chat's paperclip, with Photo
and File. A note stays text and a file stays a file (CSD-007): what is put in here
is one row of the person's own room, and it stands in two places, in the notes in
its order and under Files, "Just me". Removed in one, it is gone from both, and the
question says so before the press.

## 2. Surface (what)

```yaml csd:surface
surface: notes
screen: Notes
```

`nav_map` derives `destination_chats -> btn_community_chats_open_note.<room>`:
notes to self is a row of the Chats list (CSD-110 §2.0; CSD-149 §2.7, §2.11),
on every build, with an AI assistant attached or not.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:byte_state
    use: display-only
    type: "enum[here,not_fetched,not_granted,unreadable,unopened]"
    example: "here"
    renders: "the note's body when this device can open it; else where the bytes are, in words"
    tag: "notes_row_*"
```

A note this device cannot open is still a note that exists: the row says
"On another device" rather than vanishing. `Note.byteState` reads the node's
`state` through `ByteState.of`, which also reads the notes route's `open` as
`here`; an unknown token is never `here`. A 0.6 node sends `unopened_reason`
instead: `not_fetched` (0.7.8, the words are asked for again) reads as it does
here, every other reason as "Can't be opened here".

```yaml csd:states
populated: {tag: notes_list}
empty:     {tag: notes_empty, renders: "No notes yet. Notes stay in Just me, on your own devices. Only for a list the node answered empty"}
loading:   {tag: notes_loading, renders: "the frame with a progress affordance and NO sentence, for the first read and for every read after it"}
error:     {tag: notes_error, renders: "a refusal: 'Notes could not be read' with the node's reason by its id. A read that failed (no answer, a 5xx, or a 404 with no reason id): 'This node didn't answer for your notes' with Retry (`btn_notes_list_retry`). Never the empty sentence, and no version of any server"}
```

### 2.1 The screen as a function of its inputs (CSD/5)

The three blocks below are the whole screen: the list, the field and Save
(`FSD/CSD5.md`, how-to in `FSD/CSD5_GUIDE.md`). `packaging/check_csd5.py` walks
every state they allow and checks the thirteen laws in each. Where the blocks and
`NotesScreen.kt` disagree, the blocks say what the screen must do and §6 lists the
difference as a code gap.

**What the model holds.**

* **The list is in exactly one state.** While a read is out it is loading, for
  the first read and for a re-read: the previous answer is dropped first, so a
  list that was empty is not drawn as "No notes yet" while the node is being asked.
* **A 404 with no reason id is a read that failed.** Every node serves
  `GET /v1/notes`. Nothing readable arrived, so the list is in its error state,
  with the retry. It is not a kind of node and the screen names no version.
* **A save has three outcomes, and the draft survives two of them.** Saved: the
  draft is blanked and the list is read again. Refused: the draft stays as typed
  and the node's reason is drawn beside the field, by its id (`error` in the
  answer, `{error: <id>, detail}`). No answer: the draft stays, the line says it
  isn't known whether the note was saved, and the list is read again, because
  the save may have landed. No answer is never drawn under the refusal's tag.
* **The save's line can be closed, and does not outlive the screen.**
* **A note is a row in the person's own room.** `POST /v1/notes` writes a
  `text/plain` row in the self room, at the scope of the surface it is entered
  on, so it does not widen and takes one step (L6; `transitions.json`, the
  `chat:*` attest cell).
* **A note can be edited by the person who wrote it.** The note's receipt offers
  Edit. It puts the note's words in a field of its own, apart from the new-note
  field, with Save changes and Cancel. Save changes sends
  `PUT /v1/notes/{attestation_id}`, a `chat:*` supersede over the same note. The
  row is placed at `self`, on the Just me surface, so it does not widen; the
  confirm is the pinned cell's (the `csd:model` block in §6 cites it, and the
  write below carries what the gate holds). Three outcomes: saved (the edit closes
  and the list is read again), refused (the edit stays open as typed, with the
  reason by its id), no answer (the edit stays open, the line says it isn't known
  whether the change was saved, and the list is read again).
* **A note can be deleted by the person who wrote it, in one step.** The receipt's
  Delete sends `DELETE /v1/notes/{attestation_id}`, a `chat:*` withdraw, which the
  pinned cell does not confirm. Three lines, three tags: deleted (it says what the
  device did, in the words of §3), refused by its id, and not known with a re-read.
* **Edit and Delete are the author's, and say why when they are off.** A row's
  `viewer_ops` lists `supersede` and `withdraw` only for a live row the person
  wrote, in a session that is their own. Where it does not, the act is drawn
  disabled with its reason. The model carries one `ops` member for the list and
  does not say which row has it.

* **The page is one list of notes, photos and files, oldest first**, and opens at its
  end. It stays there when a photo further up gets its height only later; whoever
  reads further up stays where they are. It is read as two answers, `GET /v1/notes` and `GET /v1/drive?cohort=self`
  (without the notes that route also holds, `DriveEntry.isNote`); a file stands after
  the last note that is no younger than it. "No notes yet" is said only where both
  came and both are empty. Where the notes came and the files didn't, the notes are
  drawn and a line says that the photos and files couldn't be read; where there are
  no notes either, the read failed.
* **One field for both pages.** The field, its paperclip, the photos chosen over it
  with what they say of themselves, and the choice how to send them are the chat's
  own (`ChatField`, `photoPick`, `ChatPhotosStrip`; CSD-091 section 2.6), drawn with
  this page's tags. A photo is offered where the node makes copies; elsewhere the
  paperclip opens the files at once. What goes becomes a file of the person's own
  room, in its own time, and the words in the field stay for their own note. After
  each one the list is read again quietly: ten photos are not ten empty pages.
* **A photo stands as a picture, two to four put in together as one block, and opens
  whole** as in the chat, with the same copies (`thumb`, `chat`, `display`) from the
  notes' own room. A photo no copy comes of, and every other file, is a row with its
  name and Open.
* **File, Open and "More about this file" open the Files of "Just me"** (CSD-007) over
  the page: one is added there, opened, saved, or looked at in full.
* **Remove is CSD-007's own question and act**, with its three outcomes, from a photo's
  or a file's menu. Nothing here has a second way to remove one.

**What the model leaves out.** The photos chosen and not sent yet are CSD-091's, with
their tags; the panel is CSD-007's. Which of the byte states a row's second line says
(`here`, `not_fetched`, `not_granted`, `unreadable`, `unopened`): one line per
row, its words from the node. The custody card a receipt opens (CSD-107). Edit
puts the note's words into the edit field; an effect in the model can only blank
a text, so the model starts the edit with a blank field, which only makes Save
changes enabled later than the screen does. The model starts the read
from Refresh; the screen also asks it when it opens.

```yaml csd:inputs
context: []
local:
  draft:        {type: text}
  # What the last save left beside the field. `refused` is the node's answer with its id
  # (`reason_id` in `{error, reason_id}`, §3); `failed` is no answer, never drawn as a refusal.
  # Reasons: the ids e06b8e71 sends, then the ids the next wheel sends in their place
  # (server answer of 2026-12-06, §3): `notes.empty_body`, `notes.author_signer_unavailable`.
  save_result:  {type: enum, values: [none, refused, failed], keyed_on: reason_id,
                 reasons: [community.malformed, community.delegate_may_not_author, community.author_signer_unavailable, drive.delegated_session, chat.room_keys_unavailable,
                           notes.empty_body, notes.author_signer_unavailable]}
  receipt_open: {type: bool, lives_while: has_rows}
  # The edit of one note: open, its words, and what the last Save changes left.
  # Kept across a re-read of the list (words typed are not lost to one); drawn only while
  # the list has rows.
  editing:       {type: bool}
  edit_text:     {type: text}
  # Reasons: e06b8e71's ids, then the next wheel's (`notes.not_found`, `notes.author_signer_unavailable`,
  # `notes.empty_body`; `notes.not_yours` is on both).
  edit_result:   {type: enum, values: [none, refused, failed], keyed_on: reason_id,
                  reasons: [notes.not_yours, files.not_found, chat.not_the_author, chat.message_not_found, community.author_signer_unavailable,
                            notes.not_found, notes.author_signer_unavailable, notes.empty_body]}
  # What the last Delete left: three outcomes, three lines.
  # Reasons: e06b8e71's ids, then the next wheel's (`notes.not_found`, `notes.not_yours`,
  # `notes.author_signer_unavailable`).
  delete_result: {type: enum, values: [none, answered, refused, failed], keyed_on: reason_id,
                  reasons: [files.not_yours, files.not_found, chat.not_the_author, chat.message_not_found, community.author_signer_unavailable,
                            notes.not_found, notes.not_yours, notes.author_signer_unavailable]}
reads:
  # GET /v1/notes at the node URL, served by every node. The read is `failed` when nothing
  # readable arrived: no answer, a 5xx, or a status with no reason id (a bare 404 included).
  # A non-2xx with an id is a refusal, which is an answer. Answers: {self_rooms, notes: [...], total},
  # each note in the message shape. `ops`: a row's `viewer_ops` lists supersede and withdraw
  # (a live row the person wrote, in their own session).
  notes:
    via: {verb: GET, path: /v1/notes}
    of: []
    carries:
      refused: {type: bool}
      # Notes, photos or files: something to list. `files`: a photo or a file is among them. `files_unread`: the
      # second answer didn't come (`GET /v1/drive?cohort=self`), and there are notes to draw all the same.
      rows:    {type: bool, facet: data}
      files:   {type: bool, facet: data}
      files_unread: {type: bool, facet: data}
      ops:     {type: bool, facet: data}
    where:
      - "not notes.refused or not notes.rows"
      - "notes.rows or not notes.ops"
      - "notes.rows or (not notes.files and not notes.files_unread)"
      - "not notes.files or not notes.files_unread"
writes:
  # POST /v1/notes {body}: a text/plain row in the person's own room, placed where it is
  # entered. Shows afterwards as a row of the list the press reads again.
  save: {via: {verb: POST, path: /v1/notes}, sends: [draft], row: {family: "chat:*", verb: attest, scope: self}, entered_at: self, confirm: false, observed_by: notes.rows}
  # PUT /v1/notes/{attestation_id} {body}: a supersede over the person's own note, in the
  # same room at the same scope, entered on Just me. Shows afterwards as the note's new words
  # in the list the press reads again.
  # Confirmed: the pinned `chat:*` supersede cell reads true (its `by_scope_change` arm is not
  # one the gate can decide yet, CSD-091 §2.3), so a sheet stands in front of it.
  edit: {via: {verb: PUT, path: "/v1/notes/{attestation_id}"}, sends: [edit_text], row: {family: "chat:*", verb: supersede, scope: self}, entered_at: self, confirm: true, observed_by: notes.rows}
  # DELETE /v1/notes/{attestation_id}: the author's withdraw. One step (the pinned cell).
  # Shows afterwards as the note gone from the list the press reads again.
  delete: {via: {verb: DELETE, path: "/v1/notes/{attestation_id}"}, sends: [], row: {family: "chat:*", verb: withdraw, scope: self}, confirm: false, observed_by: notes.rows}
defs:
  listed:   "notes = ok and not notes.refused"
  has_rows: "listed and notes.rows"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/files/NotesScreen.kt
instances:
  - id: list
    primitive: StateBlock
    of: notes
    states:
      idle:      "notes = idle"
      loading:   "notes = pending"
      error:     "notes = failed"
      refused:   "notes = ok and notes.refused"
      empty:     "listed and not notes.rows"
      populated: has_rows
    was: {loading: notes_loading, error: notes_error, refused: notes_error, empty: notes_empty, populated: notes_list}
  - {id: note, primitive: ItemRow, per: note, present: has_rows, was: "notes_row_$attestationId"}
  - {id: bytes, primitive: FieldRow, of: notes, per: note, present: has_rows, was: "txt_notes_bytes.$attestationId"}
  - {id: receipt, primitive: ReceiptSheet, per: note, present: "has_rows and receipt_open"}
  # A photo or some put in together, or a file: one row each, in its place among the notes (CSD-091 section 2.6 draws the pictures).
  - {id: file_row, primitive: CardShell, of: notes, per: file, present: "has_rows and notes.files", was: "card_notes_file.$id"}
  - {id: file_bytes, primitive: FieldRow, of: notes, per: file, present: "has_rows and notes.files", was: "txt_notes_file_bytes.$id"}
  - {id: files_unread, primitive: FieldRow, of: notes, present: "has_rows and notes.files_unread"}
  # The Files of "Just me" over the page. The model doesn't hold it as open: what is in it is CSD-007's.
  - {id: files, primitive: CardShell}
  - {id: draft, primitive: Field, var: draft, was: input_note}
  # Why Save is off, in the empty field itself: "Write a note to yourself…".
  - {id: save_reason, primitive: FieldRow, present: "draft = blank"}
  # Two outcomes, two lines, two tags.
  - {id: save_refusal, primitive: FieldRow, present: "save_result = refused", was: notes_write_error}
  - {id: save_not_known, primitive: FieldRow, present: "save_result = failed"}
  # The edit of one note: its own field, apart from the new-note field.
  - {id: edit, primitive: Field, var: edit_text, present: "has_rows and editing"}
  - {id: edit_save_reason, primitive: FieldRow, present: "has_rows and editing and edit_text = blank"}
  # The sheet in front of Save changes: what is replaced, where it is ("On your own devices."), who signs. Not who can read
  # it: a sign-in this person lent with `chat_read` reads their notes too (server 0.7.9, `communities.rs` `read_notes`).
  - id: edit_sheet
    primitive: ConfirmSheet
    while: "has_rows and editing"
    shows: [edit_text]
    was: {root: sheet_notes_edit_sheet, fact_1: notes_edit_sheet_fact_1, fact_2: notes_edit_sheet_fact_2, fact_3: notes_edit_sheet_fact_3, note: notes_edit_sheet_note, confirm: btn_notes_edit_sheet_confirm, cancel: btn_notes_edit_sheet_cancel}
    confirm:
      - issue: edit
        on_ok:      [{set: {editing: false, edit_text: blank, edit_result: none}}, {ask: notes}]
        on_refused: [{set: {edit_result: refused}}]
        on_fail:    [{set: {edit_result: failed}}, {ask: notes}]
  - {id: edit_refusal, primitive: FieldRow, present: "edit_result = refused"}
  - {id: edit_not_known, primitive: FieldRow, present: "edit_result = failed"}
  # Why Edit and Delete are off on a note the person did not write, or one no longer live.
  - {id: ops_reason, primitive: FieldRow, per: note, present: "has_rows and receipt_open and not notes.ops", was: "txt_notes_ops_reason.$attestationId"}
  # Three outcomes of a delete, three lines.
  - {id: delete_done, primitive: FieldRow, present: "delete_result = answered"}
  - {id: delete_refusal, primitive: FieldRow, present: "delete_result = refused"}
  - {id: delete_not_known, primitive: FieldRow, present: "delete_result = failed"}
```

```yaml csd:acts
acts:
  - {id: refresh, effect: [{ask: notes}]}
  # The retry a failed read is drawn with, inside its error state.
  - {id: list_retry, present: "notes = failed", effect: [{ask: notes}]}
  - id: save
    enabled: "draft != blank"
    reason: mobile.notes_save_reason
    shows: [draft]
    was: btn_note_save
    effect:
      - issue: save
        on_ok:      [{set: {draft: blank, save_result: none}}, {ask: notes}]
        on_refused: [{set: {save_result: refused}}]
        on_fail:    [{set: {save_result: failed}}, {ask: notes}]
  # The paperclip and its two. File, and a file's Open and "More about this file", open CSD-007 over the page.
  - {id: attach, effect: []}
  - {id: photo, effect: []}
  - {id: file, effect: []}
  - {id: files_close, effect: [{ask: notes}]}
  - {id: file_menu, per: file, present: "has_rows and notes.files", effect: [], was: "btn_notes_file_menu.$id"}
  - {id: file_open, per: file, present: "has_rows and notes.files", effect: [], was: ["btn_notes_file_open.$id", "btn_notes_file_show.$id"]}
  - {id: file_more, per: file, present: "has_rows and notes.files", effect: [], was: "btn_notes_file_more.$id"}
  - {id: file_remove, per: file, present: "has_rows and notes.files", effect: [], was: "btn_notes_file_remove.$id"}
  - {id: save_dismiss, present: "save_result != none", effect: [{set: {save_result: none}}]}
  - {id: receipt, per: note, present: has_rows, effect: [{set: {receipt_open: true}}], was: "btn_receipt_${receipt.id}"}
  - {id: receipt_close, present: "has_rows and receipt_open", effect: [{set: {receipt_open: false}}]}
  # "Where is this file": closes the receipt and opens the custody card, which is CSD-107's.
  - {id: where, per: note, present: "has_rows and receipt_open", effect: [{set: {receipt_open: false}}], was: "btn_receipt_act_where_$attestationId"}
  # Edit: the author's, from the receipt. It opens the edit field and closes the receipt.
  - {id: edit_open, per: note, present: "has_rows and receipt_open", enabled: "notes.ops", reason: mobile.notes_op_not_permitted,
     was: "btn_notes_edit_open.$attestationId",
     effect: [{set: {receipt_open: false, editing: true, edit_result: none}}]}
  - id: edit_save
    present: "has_rows and editing"
    enabled: "edit_text != blank"
    reason: mobile.notes_save_reason
    effect: [{open: edit_sheet}]
  - {id: edit_cancel, present: "has_rows and editing", effect: [{set: {editing: false, edit_text: blank, edit_result: none}}]}
  - {id: edit_dismiss, present: "edit_result != none", effect: [{set: {edit_result: none}}]}
  # Delete: the author's withdraw, one step, from the receipt.
  - id: delete
    per: note
    present: "has_rows and receipt_open"
    enabled: "notes.ops"
    reason: mobile.notes_op_not_permitted
    was: "btn_notes_delete.$attestationId"
    effect:
      - set: {receipt_open: false}
      - issue: delete
        on_ok:      [{set: {delete_result: answered}}, {ask: notes}]
        on_refused: [{set: {delete_result: refused}}]
        on_fail:    [{set: {delete_result: failed}}, {ask: notes}]
  - {id: delete_dismiss, present: "delete_result != none", effect: [{set: {delete_result: none}}]}
```

**Old tags.** `notes_list`, `notes_empty`, `notes_loading`, `notes_error`,
`notes_row_<id>`, `input_note`, `btn_note_save` and `notes_write_error` are under
`was:`. `btn_notes_refresh`, `btn_notes_list_retry`, `btn_notes_save_dismiss` and
`txt_notes_save_not_known` and `txt_notes_save_reason` are already the derived names. Nothing is renamed with
this card: the flow drives the old names.

## 3. Contracts (who)

Read from CIRISServer at e06b8e71 (`src/communities.rs`, `src/rooms.rs`,
`src/auth/refusal.rs`, and the wheel's `routes.tsv`), not observed on a node unless a
row says so. Every node is edition 2. Every call goes to the node URL (`ClientDrive`),
never `$baseUrl`. A refusal is `{error: <English>, reason_id: <id>}`, with `detail` on
some; the id is the localization key. A status with no `reason_id` is a failed read or
a write that is not known, never a refusal.

A note is a text row in one of the person's self rooms (a room they hold a seat in
whose roster is one seat). There is no notes object.

**Who may call.** Reads: the owner's session, or a delegate granted `chat_read`
(403 `community.delegation_denied` otherwise); then 403 `drive.delegated_session`
for any delegated session, so in effect the owner's own session only. Writes: the
owner's own session, never a delegate (403 `community.delegate_may_not_author`), and
the node must be able to sign as the person (403 `community.author_signer_unavailable`).
Before either, the owner gate: 401 `auth.owner_gate.missing_bearer`, 401
`auth.owner_gate.invalid_session`, 403 `auth.owner_gate.not_owner`, 403
`auth.owner_gate.node_unowned`, 503 `auth.owner_gate.no_self_identity`, 503
`auth.owner_gate.store_unavailable`.

| route | body | answers | refusals beyond the gate | client |
|---|---|---|---|---|
| `GET /v1/notes` | none | 200 `{self_rooms: [room], notes: [row], total}`. A row is the room message shape: `attestation_id`, `body` (null unless live), `status`, `asserted_at`, `mine`, `edits` (the row it replaces, or null), `viewer_ops` (`[supersede, withdraw, recant]` for a live row the person wrote in their own session, else empty), `unopened_reason`, `community_id`, `cohort_scope` (`community`) and `dimension` (`chat:message:v1`), the last two drawn on the receipt as sent (CSD-006). Only live text rows are listed | 403 `drive.delegated_session`; 503 `chat.store_unavailable`; 503 `chat.room_keys_unavailable` | called, `NotesViewModel.refresh` (`readNotes`, decoded as `V62Notes`) |
| `POST /v1/notes` | `{body}` (`text` is accepted for it) | 201 `{attestation_id, community_id}`. The first write founds the self room | 400 `community.malformed` (a body that is not `{body}`); 403 `drive.delegated_session`; 404 `community.not_found`; 409 `chat.epoch_closed`; 409 `write_author_has_no_wrap_target`; 503 `chat.room_keys_unavailable`; 502 `chat.write_failed`; 503 `chat.store_unavailable`. A 502 or 503 may come after the row was written: not known, and the list is read again | called, `NotesViewModel.write` (`writeNote`) |
| `PUT /v1/notes/{attestation_id}` | `{body}` | 200 `{attestation_id (the new row), community_id}`. The id may be the note's newest row or its first. The row is found in ANY room the person is in, so the route edits any text row they wrote | 400 `community.malformed`; 404 `files.not_found` (no room of theirs holds the id); 403 `notes.not_yours`; 404 `chat.message_not_found`; 403 `chat.not_the_author`; 404 `community.not_found`; 409 `chat.epoch_closed`; 409 `write_author_has_no_wrap_target`; 503 `chat.room_keys_unavailable`; 502 `chat.write_failed`; 503 `chat.store_unavailable` | called, `NotesViewModel.saveEdit` (`editNote`), after the confirm sheet |
| `DELETE /v1/notes/{attestation_id}` | none | 200 `{withdrawn: <row>, status_attestation_id}`. The same handler as `DELETE /v1/files/{id}` | 404 `files.not_found`; 403 `files.not_yours`; 404 `chat.message_not_found`; 403 `chat.not_the_author`; 404 `community.not_found`; 502 `chat.write_failed`; 503 `chat.store_unavailable` | called, `NotesViewModel.deleteNote` (`deleteNote`), one step |
| `GET /v1/drive?cohort=self` | none | the person's own rooms' files: `{self_rooms, files, total, withdraw_effect}` | CSD-007 | called, `NotesViewModel.refresh` (`readDrive`), after the notes |
| `POST /v1/files`, `POST /v1/chat/{room}/files` | `{name, format, data_base64}` | 201; a file of the person's own room. Over 1 MB the room's own route is used: `/v1/files` reads no body over 2 MB on 0.7.9 (413 without a reason id), the room's reads 140 MB. Where there is no room yet, an empty file sent to `/v1/files` founds it and is refused (400 `files.empty`), so nothing is left behind; played on 0.7.9 and on `4c31c1a2`, 2026-12-25 | CSD-007 | called, `ClientDrive.writeFile` |
| `GET /v1/chat/{room}/files/{id}` | none | the file as it was put in, for Save a copy in the large view | CSD-091 §2.6 | called, `ChatPictures.save` |
| `GET /v1/chat/{room}/files/{id}/rendition` | none | a photo's copies, as in any room; played on `4c31c1a2`, 2026-12-25: `info`, `thumb`, `chat` and `display` of one of 1.7 MB, each in under 0.1 s, and 410 `files.withdrawn` once it was removed | CSD-091 §2.6 | called, `ChatPictures` |
| `GET /v1/files/{attestation_id}/custody` | none | which of the person's devices report the bytes (CSD-107 §3.1) | CSD-107 | called from the note's receipt, **Where is this file**; the card is CSD-107's |

**The Files of "Just me" over the page** are CSD-007's page as it is, with its own
calls and refusals (CSD-007 §3); nothing of them is called by this page itself:

| route | in the panel |
|---|---|
| `GET /v1/chat/{room}/files`, `GET /v1/files/{id}`, `GET /v1/files/{id}/meta`, `GET /v1/media/policy` | the list, a file opened, its details, what the node takes |
| `POST /v1/chat/{room}/items/{id}/flag`, `POST /v1/chat/{room}/items/{id}/clear`, `POST /v1/chat/{room}/items/{id}/hide`, `POST /v1/chat/{room}/items/{id}/reveal`, `POST /v1/chat/{room}/items/{id}/reconsider`, `POST /v1/chat/{room}/items/{id}/rule` | a room's moderation; never offered in a room of one |
| `GET /v1/contacts`, `GET /v1/families`, `GET /v1/setup/owned-nodes` | names of other rooms' files; not asked for "Just me" |

**The next wheel (CIRISServer's answer of 2026-12-06; not in e06b8e71, not observed).**
Notes get ids of their own, and the table above changes in four places:

* `PUT` and `DELETE /v1/notes/{id}` refuse with `notes.not_found` (404),
  `notes.not_yours` (403) and `notes.author_signer_unavailable` (403) where e06b8e71
  sends `files.not_found`, `files.not_yours` and `community.author_signer_unavailable`.
* `POST` and `PUT /v1/notes` refuse an empty or whitespace `body` with 400
  `notes.empty_body`. The screen never sends one (Save and Save changes are off while
  the field is blank), so this is only seen if the screen is wrong.
* `PUT` and `DELETE` act only on a row in the person's own notes room. An id in any
  other room answers 404 `notes.not_found`.
* `GET /v1/notes` carries `withdraw_effect` (`{message: "words_removed_except_signer", …}`).
  The client does not read it yet; the delete's line stays as below until it does.

The `reasons:` lists in §2.1 hold both wheels' ids, so a refusal from either is drawn
by its id. Every one has English: `notes.empty_body` is new with this card, the rest
were already in the bundle.

**What a delete does to the words.** The node's own statement of it is
`withdraw_effect.message: words_removed_except_signer` on a room's message list
(`GET /v1/chat/{room}/messages`): the words are removed at every holder but the
device that signed the note, which keeps its copy and serves it to nobody. The notes
route does not carry `withdraw_effect`, so the delete's line says only that the note
was deleted and is no longer shown on any of the person's devices; it claims nothing
about the kept copy that the notes route did not say (open question 2).

Every id above has English in the bundle. On e06b8e71 four of them are worded for
another thing and are drawn as the node sends them; the next wheel gives notes their
own (above): `files.not_found` ("That file isn't in any of your rooms."),
`files.not_yours` ("Only the person who shared a file can withdraw it."),
`community.delegate_may_not_author` ("A delegate cannot change a roster. Only the
owner can.") and `chat.not_the_author`.

## 4. Flow (how)

Sign in on a node as its owner; open **Just me › Chats › Notes**.
Type into `input_note`, click `btn_note_save`.

```yaml
expect:
  state: populated
  count: {of: "notes_row_*", min: 1}
  visible: [notes_list, input_note, btn_note_save]
```

The new note is **not** listed under Files (CSD-007: `DriveEntry.isNote`).

Press `btn_notes_attach`, then `btn_notes_photo`, choose a photo, send it: it stands
under the note as a picture and under Files, "Just me". Remove it in either place:
it is gone from both.

On a note the person wrote: open its receipt (`btn_receipt_<id>`), press Edit
(`btn_notes_edit_open.<id>`), change the words in `input_notes_edit`, press
`btn_notes_edit_save`, confirm `sheet_notes_edit_sheet__confirm`.

```yaml
expect:
  absent: [input_notes_edit, txt_notes_edit_refusal, txt_notes_edit_not_known]
  count: {of: "notes_row_*", min: 1}
```

Open the receipt again and press Delete (`btn_notes_delete.<id>`): one step.

```yaml
expect:
  visible: [txt_notes_delete_done, btn_notes_delete_dismiss]
  absent: [txt_notes_delete_refusal, txt_notes_delete_not_known]
```

Both steps are built. Neither has run on a node, and the flow file does not hold
them yet (§5).

## 5. QA plan

**`testable`**: the flow (`testing/flows/csd-008-notes-to-self.yaml`, floor `>=0.5.225`) passes on all five legs of five-platform run 36775704425 (node v0.5.217) — Linux, macOS and Windows desktop, the Android emulator and the iOS simulator. The runner verifies each hop against `/state`: a node client signs in under Local community, and a tab clicked before its circle hop completes opens the wrong circle's tab (Rooms instead of Chats).

**Verified live** (desktop, ciris-server 0.5.215): writing a note from the UI
and reading it back from `/v1/notes`; a readable note rendering its body (the
`open` / `here` token, pinned by a test).
`NotesViewModelTest` covers the blank note and the trimmed write with a
re-read. **Not tested:** a note on a second device (`not_fetched`).

**Edit and delete (2026-12-05): built, unit-tested, not run.** `NotesViewModelTest`
pins the three outcomes of each (saved or deleted with a re-read, refused by id with
nothing read again, no answer with a re-read), that a refused or unanswered edit
keeps the words as typed, that neither act starts on a note whose `viewer_ops` does
not list it, and the wire (`PUT` and `DELETE /v1/notes/{id}`, `viewer_ops` decoded).
Nothing of this has been compiled by its author or run on a node, on any platform;
the flow steps in §4 are not in `testing/flows/csd-008-notes-to-self.yaml`.

**CSD/5 (§2.1): what was observed and what was read from source.** On a 0.6
node on 2026-12-05, a harness that forces one node answer per case
(`ciris_harness.case_proxy`, CIRISHarness) drove the built app: no answer drew
`notes_error` and neither `notes_empty` nor the list; a 403 with an id drew
`notes_error` with the node's words; `{notes: []}` drew `notes_empty`; a real
save was read again and blanked the draft. The same run found the app clearing
the draft at the press, drawing a refused save with no readable reason, not
reading the list again after a save with no answer, and drawing `notes_empty`
while a read was out. Those four are fixed in the code and pinned in
`NotesViewModelTest`; none has been re-run on a node since the fix. The reason
ids listed on `save_result` are read from the bundle's `notes.*` entries, not
from a node.

## 6. Delta: card vs code, and open questions

The card cites the model; it does not restate it. `packaging/check_csd_model.py`
holds these lines to the pinned `transitions.json`.

```yaml csd:model
# A note typed on Just me, at `self`, does not widen (the table's `widens_when`).
- act: 'chat:* attest'
  roles: 'registered'
  policy: 'selfAct'
  confirm: 'true'
- act: 'chat:* supersede'
  roles: 'author'
  policy: 'selfAct'
  confirm: 'true'
- act: 'chat:* withdraw'
  roles: 'author subject'
  policy: 'selfAct'
  confirm: 'false'
```

Every place the code does not do what this card says. Each entry is checked
against the tree by `packaging/check_csd_code_gaps.py`, and is deleted in the
commit that closes it.

```yaml csd:code_gaps
[]
```

**Open questions.**

1. **Is an edit of one's own note, at the same scope, a confirmed step?** The pinned
   `chat:*` supersede cell reads `confirm: true` with `widens: by_scope_change`, and
   the gate reads the boolean, so this card puts a sheet in front of Save changes. A
   note stays in a room of one at `self`, which cannot widen. CSD-091 has the same
   question for a chat message's Replace and leaves it as a gap (`replace-unconfirmed`).
   Who decides: CIRISConstitution, for the arm; until then the card follows the cell.
2. **Is deleting a note "the person's only copy"?** The pinned `chat:*` withdraw cell
   is one step, on the reading that the author's device keeps the words (CSD-091
   §2.3). In a room of one the kept copy is served to nobody, so the person cannot
   read the note again anywhere. The card follows the cell. Who decides:
   CIRISConstitution.
3. **Answered by CIRISServer, 2026-12-06, for the next wheel** (§3): notes get
   `notes.not_found`, `notes.not_yours`, `notes.author_signer_unavailable` and
   `notes.empty_body`; `PUT` and `DELETE` are held to the person's own notes room;
   `GET /v1/notes` carries `withdraw_effect`. Still open, for CIRISServer: a
   delegate's write still answers `community.delegate_may_not_author`, whose English
   is about a roster. And for this repo: read `withdraw_effect` from the notes route
   once a wheel that sends it is pinned, so the delete's line can say what happened
   to the words.
