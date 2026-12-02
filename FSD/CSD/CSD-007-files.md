# CSD-007 — Files (the drive plane)

**CSD**: CSD-007 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, B3 ("Files holds files")
**Pairs with**: CSD-107 (Where is this file — the custody card every row's receipt opens) · CSD-008 (notes to self, the chat of one in Just me › Chats) · CSD-100 (the household whose files Family › Files lists) · `FSD/MEDIA_EDGE.md` (the renderer stack)
**Flow**: `testing/flows/drafts/csd-007-files.yaml` (staged; floor `unreleased`)

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can see the files in a circle, open one, save a copy, and add one —
and every row says where its bytes are, and every opened file is what the node
said it sent.** Files holds files and nothing else: audit entries and the
memory graph are records *about* a person, not files they keep. The drive
plane (ciris-server 0.5.215+, `src/drive.rs`) serves the files.

A file whose bytes are on another device, or that this device holds no grant
for, is still listed. The row says so ("On another device", "This device
can't open it"). It is not hidden, and it is not shown as openable. Serves
**Contextual Integrity**: a file's audience is its room, and the receipt names
it.

An opened file's bytes are hashed and compared to the digest the node states
with them (CIRISServer 0.5.217, CC 5.3.2.5) before any renderer sees them. A
mismatch is **unreadable** — said as such, in the error tone, neither shown
nor saved — never an empty preview and never a failed open. Where the node
sends no digest, the sheet says nothing was verified rather than implying it
was.

Notes to self live in **Just me › Chats** (CSD-008), not in Files. The
server's model is that a note is a message in the self room, and the design's
is that a chat is a group of two; a note to self is the group of one.

## 2. Surface (what)

```yaml csd:surface
surface: files
screen: Files
```

`nav_map` derives:

- `circle_agent -> tab_files` (Just me: the self room)
- `circle_family -> tab_files` (Family: the room of the household picked in the Family hub)
- `circle_local_community -> tab_files` and `circle_global_communities -> tab_files` (every community room the person is in, grouped by room)

The same card lists a different cohort per circle (`FilesCohort`: `self`,
`family`, `community`); one view model per cohort, so one circle's files
never show in the next. **Everyone › Files** is the generic empty tab: the
drive has no room for it.

**Family › Files** lists ONE household's room: the one picked in the Family
hub's switcher (CSD-100, `HouseholdsViewModel.selectedId` — the same view
model, so the household you chose there is the one whose files you see here).
The tab shows which (`files_household`) and keeps three zeroes apart:

| the person has… | state | tag | says |
|---|---|---|---|
| no household at all | `NoRoom` | `files_no_household` | "You're not in a household yet. Form one in Family › Rules…" |
| households, none picked | `NoRoom` | `files_no_household` | "No household is picked. Choose one in Family › Rules…" |
| a household with no files | `Empty` | `files_empty` | "This household has no files yet…" |
| a household read that failed | (the households' failure) | `files_households_error` / `files_households_not_on_this_node` | the node's refusal, or that this node has no household routes |

With no room nothing is asked of the node (`FilesViewModel.refresh(null)`);
"no files" is only ever said about a room that was read.

```yaml csd:shows
registry_sha256: 5f8ff71fd1415c88179b73a8b7d9a047613b22cb81f609909ca9ab9ccc2a8d69
fields:
  - ceg: "file:{version}"
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "What it is: a file (rc22 retired holds_bytes:sha256:{prefix}; the row is file:{version}, CC 3.1.3.4) — This node did not send this (the LISTING carries no content hash; the opened file's digest is checked on the sheet, not here)"
    tag: receipt_dimension
    blocked_by: CIRISEdge#638
  - ceg: x_private:attesting_key_id
    use: display-only
    type: string
    example: "b3-scratch-node-o5u6o24243"
    renders: "Who sent it — b3-scrat…4243"
    tag: receipt_attester
  - ceg: x_private:cohort_scope
    use: display-only
    type: "enum[self,family,community]"
    example: "self"
    renders: "Who can see it — Just me"
    tag: receipt_scope
  - ceg: x_private:byte_state
    use: display-only
    type: "enum[here,not_fetched,not_granted,awaiting_key,unreadable,unopened]"
    example: "here"
    renders: "the row's third line: On this device / On another device / This device can't open it / Waiting for this file's key / Opened, but not readable text / Can't be opened here"
    tag: "files_row_*"
```

`bytes` is read through `ByteState.of`, and **an unknown token is never
`here`**. From 0.5.217 the token list is one word per fact across every drive
surface (`drive::BYTE_STATES`, `src/drive.rs:193-201`, CIRISServer#644):
`here`, `not_fetched`, `not_granted`, `withdrawn`, `evicted`, `seal_mismatch`.
The client names the first three, `unreadable` (the one note-only fact: the
bytes opened and are not UTF-8 text, `:2945`) as "Opened, but not readable
text", and renders the rest as "Can't be opened here" with the node's own
`detail`. From 0.5.220 (persist v53) there is also `awaiting_key`: the bytes are on this
device and its per-epoch key for them has not arrived yet. The row says
"Waiting for this file's key" (`ByteState.AWAITING_KEY`), and an open answered
`409 drive.awaiting_key` is `OpenState.AwaitingKey` — `file_awaiting_key`, a
named wait with `btn_file_check_again`, never `file_not_opened`. The key
follows on its own; asking again is the whole remedy. A 0.5.215/216 node's
`/v1/notes` says `open` for `here`; `Note.byteState` maps it.

**A note is not a file.** `/v1/drive?cohort=self` lists notes too. The client
applies the node's own predicate from `read_notes`: an unnamed `text/plain`
row in the self room is a note, and Files leaves it out
(`DriveEntry.isNote`). A named `.txt` stays a file.

```yaml csd:states
populated: {tag: files_list}
empty:     {tag: files_empty, renders: "Nothing here yet — files you add to Just me stay on your own devices (family: This household has no files yet; community: nothing has been shared in these rooms yet)"}
loading:   {tag: files_loading, renders: "the frame with a progress affordance and NO sentence"}
error:     {tag: files_error, renders: "the node's refusal, in words; and files_node_too_old when the route 404s with no reason id: This node doesn't hold files yet — it is running {version}; files need ciris-server 0.5.215 or newer"}
```

### What an opened file shows (CC 5.3.2.5 and 5.3.2.6)

**First the digest (CC 5.3.2.5).** `GET /v1/files/{id}` carries
`content_digest` (lowercase hex SHA-256 of the PLAINTEXT) and
`content_digest_alg: "sha-256"` (CIRISServer `src/drive.rs:2088-2089`;
`plaintext_digest` at `:173`). `DigestCheck.of` hashes the decoded bytes
(`platform/util/Sha256.kt`, the same implementation the node code uses) and:

| the node sent | the sheet |
|---|---|
| a matching digest | opens; `file_digest_verified` says "Verified: SHA-256 2cf24dba5fb0…" |
| a digest the bytes do not hash to | **`file_unreadable`**: "Unreadable — the bytes this node sent don't match the digest it sent with them. They aren't shown or saved." No preview, no Save a copy. |
| no digest (a 0.5.215/216 node) | opens; `file_digest_not_sent` says "Not verified: this node sent no digest with the bytes. That needs ciris-server 0.5.217 or newer." |
| a digest in another algorithm | opens; `file_digest_not_sent` says which algorithm, and that this app can't check it |

The digest is over the plaintext this node opened. It is the node's word, not
a signature: a digest SIGNED into the row itself waits on CIRISEdge#638
(`src/drive.rs:170-172`), and the LISTING (`GET /v1/drive`) carries none, so
the receipt's `receipt_dimension` still says the node did not send it.

**Then the tier (CC 5.3.2.6).** The sheet never decides from the declared
`media_type`. `RenderTier.decide` works from the bytes:

1. Sniff the first 2 KB with a masked-prefix table and the `ftyp` brand.
2. Refuse a **polyglot**: a ZIP end-of-central-directory record in the last 64 KB, or bytes after PNG `IEND` or JPEG `FFD9`.
3. Require the sniffed essence to **equal** the declared one. A mismatch is a refusal, not a correction.
4. Apply the policy table.

**The policy table is the node's.** `GET /v1/media/policy` (0.5.217,
CIRISServer#643; handler `src/drive.rs:2978`, body `src/media_gate.rs:294`)
publishes `tier_a` with per-essence caps, `inline_max_bytes`,
`whole_read_max_bytes` and `renditions`. The client reads it once per Files
model and uses `MediaPolicy.RECOMMENDED.narrowedBy(node)`: the formats BOTH
tables allow, at the smaller cap. A node may narrow the recommended set (CC
5.3.2.6, `FSD/MEDIA_EDGE.md` §3) and nothing it publishes can widen this
client. Where the node has no such route (404, no id) or the read fails, the
compiled-in table stands and the sheet says so (`file_policy_builtin`). The
upload gate is the node's alone (Eric, 2026-11-09: the node supports large
files and the refusals come from it). Files › Add streams the file as
`multipart/form-data`: every field, then `size` (the exact length), then the
`file` part, read from disk as it goes (`StreamedFilePickerDialog`,
`PickedFileStream`, `writeFileStreamed`). The node seals it in chunks up to
2,560 MiB and refuses above that, or a body of another length, by name
(`drive.too_large`, `drive.declared_length_mismatch`, `drive.field_after_file`);
the screen shows the node's words. The client checks no size, shows progress
against the file's own length (`mobile.files_uploading_progress`), and can stop
an upload (`btn_files_add_cancel`). No overall time limit; a connection that
moves nothing for two minutes fails. `StreamedUploadWireTest` pins the field
order and the length on a real socket. Web has no picker yet.

**What is declared downstream is the sniffed type, never the label.** The
sheet's header and the platform's "Save a copy" get `RenderTier.typeToDeclare`
(the sniffed essence); the row's `media_type` is only ever compared against it.

| sniffed | shows | save a copy |
|---|---|---|
| `text/plain`, valid UTF-8, ≤ the cap | the text, with every bidi control shown as a mark (`⟨RLO⟩`) | yes |
| `text/plain`, not UTF-8 | "not shown", no guessed rendering | yes |
| Tier A image / audio / video | **waiting for the node's rendition**: a client renders only bytes a memory-safe encoder we control produced (MEDIA_EDGE §7); the node says `renditions: false` (CIRISServer#614) | yes |
| PDF, Tier B raw (HEIC, AVIF, WebM, MOV, Ogg, FLAC, WAV), over-cap, unknown binary | no preview | yes |
| HTML, SVG, archives, executables, scripts | refused | no if it runs code (sniffed, or by the saved name's extension) |
| mismatch or polyglot | refused, in the error tone | **no** |

Tags: `file_preview_text`, `file_not_rendered`, `file_save_blocked`,
`file_unreadable`, `file_digest_verified`, `file_digest_not_sent`,
`file_policy_builtin`.

**The receipt's acts.** Every file row's receipt offers Open and *Where is this
file* (CSD-107), then the author's acts: **Rename** (`dialog_file_rename`),
**Move** (`dialog_file_move`: Just me, or another room this circle lists) and
**Withdraw** (`dialog_file_withdraw`). The node allows them to the author only
and refuses anyone else by id; the outcome is a named line
(`dialog_file_act_result`), never a silent success. In a room (the files panel
of CSD-091 and CSD-110) the receipt adds the moderation acts on the file's
AUTHOR (CSD-065: *Moderate the author*; unavailable with
"only a moderator of this room" for anyone else), a moderator's flag and clear
on the FILE (server 0.5.246, CSD-065 §2.4: `btn_file_act_flag_reported_{id}`,
`btn_file_act_flag_infohazard_{id}` behind a confirm,
`POST /v1/chat/{room}/items/{attestation_id}/flag`; `btn_file_act_clear_flag_{id}`
in one step, `POST /v1/chat/{room}/items/{item_attestation_id}/clear`; drawn for a
moderator only) and two acts drawn
unavailable with their blockers: *Take down (legal basis)* (CIRISPersist#1160)
and *Report to the room's moderators* (CIRISServer#665). An unavailable act is a
dim chip that says why when tapped (`receipt_act_unavailable`); it never acts.

**One room's files.** The same card, in room mode, is the files panel of a chat
room: it lists exactly that room (`cohort=community&room_id`) and adds into it.

**In a room (server 0.5.243).** A row a moderator of the room flagged carries
`moderation`. While `withheld` it shows "Withheld by a moderator" (`files_withheld_{id}`);
tapping it, or Reveal under its menu (`btn_file_act_reveal_{id}`), opens the
reveal confirm, and the bytes otherwise answer 403 `drive.withheld_by_moderation`.
Moving a live-flagged file answers 409 `drive.flagged_by_moderation`, by id. The
listing's `viewer_duties` settles the moderator's acts on the panel.

### 2.1 The screen as a function of its inputs (CSD/5)

The three blocks below are the Files tab in its three circles: what it holds, what
it draws from that, and what the person can do (`FSD/CSD5.md`, how-to in
`FSD/CSD5_GUIDE.md`). `packaging/check_csd5.py` walks every state they allow and
checks the thirteen laws in each; `formal/csd5/CSD007.tla` is the same model for TLC.
Where the blocks and `FilesScreen.kt` disagree, the blocks say what the screen must
do and §6 lists the difference as a code gap.

**One surface, two cards.** `files` is shared with CSD-107 (Where is this file),
whose sheet is drawn by `FileCustodySheet.kt`. This card takes the reading that they
are one screen whose parts are drawn by different files: this card models
`FilesScreen.kt`, and CSD-107 adopts for its own file. That reading is CIRISClient's
to confirm (§6, open questions).

**What the model covers, and what it leaves out.** The circle is the context:
`self` is Just me, `family` one household's room, `community` and `affiliations`
every community room the person is in. Everyone has no Files tab, so nothing is
drawn there. The listing, opening a file, adding one and withdrawing one are
modelled. Rename and move are not: rename is a supersede whose widening is
`by_scope_change`, and move signs at a room the person picks, which can be Just me;
the gate cannot hold either until `confirm:` grows a `when` (`CSD5.md` §4). The
moderation acts are CSD-065's, the custody sheet CSD-107's, and the picker mode
(choosing a file for a chat message) and the room panel (CSD-091, CSD-110) are not
modelled. The screen asks its reads when it opens, so `idle` lasts only until then;
CSD/5 has no read a screen starts by itself, and the model starts them from Refresh.
The households read is the Family hub's (CSD-100); the model asks it in every
circle and draws it only in Family.

**A digest mismatch is a failed read.** `failed` is "no answer, or one that could
not be read" (`CSD5.md` §1). Bytes that do not hash to the digest sent with them are
an answer that could not be read, so the sheet draws `error`, in the words
"Unreadable", and nothing from the bytes.

**The upload is a write in flight** (registry draft 4, `write_outcomes`). A file
goes up as one streamed request, so the write `add` declares `in_flight: true`: it is
`pending` from the press, and then `done` (the node answered, a refusal included) or
`failed` (no answer). The line "Uploading…" is drawn from its progress, only while
it is pending (L3). Stop (`add_cancel`) is its Stop: present only while it is
pending, one step, no confirm (L13). **What a Stop leaves: nothing.** The node seals
nothing it did not receive whole (`FilesViewModel.cancelAdd`; read from the client's
source, not observed on a node), so no row is admitted and there is no withdraw to
follow.

**The number in the progress line is this device's own count** (L3; CIRISConstitution,
2026-12-02). A number drawn while a write is pending is either what the node
answered, or a count of what this device itself has sent, drawn as that: "sent",
never received, stored or delivered. Nothing about what the node holds is drawn
until the node answers. "Sent of total" (`mobile.files_uploading_progress`) is the
second kind, so it stands, and the model draws it as a Metric that counts what was
sent (`count: sent`), shown only while the write is pending. The registry text
pinned today still has the older sentence ("a number in it is drawn only from what
the node answered"); CIRISConstitution is rewording it, and the pin carries the new
words at the next re-pin. What the upload's answer says is open question 2 in §6.

**Every write here is checked against CC's table at the pinned commit**
(`packaging/model/PIN.tsv`). A file is a `file:{version}` attest, whose cell is
`confirm: if_widens` with `widens: by_scope`. Under `by_scope` a row placed at
`self`, or at the scope of the surface it is entered on, does not widen (the table's
`widens_when`, CC 4.5.13; L6). Every add on this tab places the row in the room whose
tab the person is on: Just me on Just me, the household's room on Family, a
community's room on its own group of the Communities tab. So the write's scope and
the surface it is entered on are the same circle (`scope: circle`,
`entered_at: circle`), it does not widen, and it is one step. The code adds with one
press and is right. The gate compares circles. That the row lands in the same room,
and not another room of the same circle, is this card's claim (`CSD5.md` §6).

Withdrawing is confirmed in the model, and stays a draft. On 0.6 at persist 62.0.2 a
withdraw or recant of a file row cuts the blob's bytes on the author's node (persist
`cut_if_withdrawn`), and on 0.5 the local copy is evicted unless another live row
binds the same bytes; at persist 62.0.3 the signer's copy is kept. Which of the two
a node does is what `withdraw_effect.file` says (CSD-091 §2.3.1). A confirm that
depends on a served value comes after the cut (CIRISConstitution, 2026-12-02). Until
then one boolean stands and it never under-states, so the file withdraw is confirmed
in the model on every node. That is known over-confirmation on a 62.0.3 node,
accepted for this cut. The pinned `file:{version}` withdraw cell reads `false`, so
the gate cannot hold a confirmed withdraw, and it sits in the draft block below for
exactly that reason. The sheet must say two things before the press: this node's
copy of the bytes is destroyed, and the file on the person's own disk, outside
CIRIS, is untouched. Today it says only that the others here will no longer see it
(§6: `withdraw-wording`).

```yaml csd:inputs
context: [circle]
local:
  add_result:      {type: enum, values: [none, refused, failed]}
  receipt_open:    {type: bool, lives_while: has_rows}
reads:
  # GET /v1/federation/conformance: `"edition": 2` is a 0.6 node, no member is 0.5.x (NodeEdition.kt).
  edition:
    of: []
    carries:
      two: {type: bool}
  # GET /v1/families, the Family hub's model (CSD-100 §3). `picked`: a household is chosen.
  households:
    of: []
    carries:
      refused: {type: bool}
      picked:  {type: bool}
    where:
      - "not households.refused or not households.picked"
  # GET /v1/drive. 0.5: src/drive.rs (§3). A bare 404 is a node without the route.
  # 0.6: {self_rooms, files, total}, files being file:v1 rows in rooms (observed on a
  # 0.6 node, 2026-12-02); there is no drive object.
  drive:
    of: []
    carries:
      mounted: {type: bool}
      refused: {type: bool}
      rows:    {type: bool}
    where:
      - "drive.mounted or (not drive.refused and not drive.rows)"
      - "not drive.refused or not drive.rows"
  # GET /v1/files/{id}. 0.5: 409 drive.awaiting_key is `waiting`; 409 drive.not_fetched,
  # 403 drive.not_granted, 413 drive.too_large_for_whole_read are refusals by id.
  # 0.6: {name, format, size, sha256, data_base64} (observed on a 0.6 node, 2026-12-02).
  file:
    of: []
    carries:
      outcome: {type: enum, values: [opened, waiting, refused]}
      digest:  {type: enum, values: [verified, not_sent]}
    where:
      - "file.outcome = opened or file.digest = not_sent"
writes:
  # One streamed request, in the room of the tab it is pressed on. Just me: POST /v1/files with
  # no room (0.6 founds the self room on the first write). A household's or a community's room:
  # POST /v1/files with that room; 0.6: POST /v1/chat/{room}/files. The row is placed at the
  # surface's own scope, so it does not widen (L6). Stop leaves nothing: the node seals nothing
  # it did not receive whole (FilesViewModel.cancelAdd).
  add:
    sends: []
    row: {family: "file:{version}", verb: attest, scope: circle}
    entered_at: circle
    confirm: false
    in_flight: true
    stop: {by: add_cancel, leaves: nothing}
    # The listing is read again after the write (FilesViewModel: refresh after writeFileStreamed),
    # and the new file is a row of it.
    observed_by: drive.rows
defs:
  on_screen: "circle != federation"
  has_room:  "circle in [self, community, affiliations] or (households = ok and not households.refused and households.picked)"
  listed:    "drive = ok and drive.mounted and not drive.refused"
  has_rows:  "on_screen and has_room and listed and drive.rows"
  can_add_household: "circle = family and households = ok and not households.refused and households.picked"
  can_add_room:      "circle in [community, affiliations] and has_rows"
  opened:    "file = ok and file.outcome = opened"
```

`picked` stands for "a household was chosen in the hub, or there is one to fall back
to"; with none, the tab says so and asks the node nothing (`FilesViewModel.refresh(null)`).
A community tab adds only where it lists a room to add to.

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/files/FilesScreen.kt
instances:
  - id: household
    primitive: StateBlock
    of: households
    present: "circle = family"
    states:
      idle:      "households = idle"
      loading:   "households = pending"
      error:     "households = failed"
      refused:   "households = ok and households.refused"
      empty:     "households = ok and not households.refused and not households.picked"
      populated: "households = ok and not households.refused and households.picked"
  - id: list
    primitive: StateBlock
    of: drive
    present: "on_screen and has_room"
    states:
      idle:             "drive = idle"
      loading:          "drive = pending"
      error:            "drive = failed"
      refused:          "drive = ok and drive.mounted and drive.refused"
      not_on_this_node: "drive = ok and not drive.mounted"
      empty:            "listed and not drive.rows"
      populated:        "listed and drive.rows"
  - {id: file_row, primitive: ItemRow, per: file, present: has_rows}
  - {id: bytes, primitive: FieldRow, of: drive, per: file, present: has_rows}
  - {id: receipt, primitive: ReceiptSheet, per: file, present: "has_rows and receipt_open"}
  - id: file
    primitive: StateBlock
    of: file
    present: "file != idle"
    states:
      loading:   "file = pending"
      error:     "file = failed"
      refused:   "file = ok and file.outcome = refused"
      waiting:   "file = ok and file.outcome = waiting"
      populated: opened
    was: {loading: file_opening, error: file_not_opened, refused: file_too_large}
  - {id: digest, primitive: FieldRow, of: file, present: opened}
  - {id: add_status, primitive: CardShell, present: "on_screen and (add_result != none or add != idle)"}
  # The progress of the write in flight: drawn only while it is pending (L3).
  - {id: uploading, primitive: FieldRow, of: add, present: "on_screen and add = pending"}
  # "Sent of total": this device's own count of the bytes it has sent, drawn as sent (L3).
  - {id: sent, primitive: Metric, of: add, count: sent, present: "on_screen and add = pending", shown: "on_screen and add = pending"}
  - {id: written, primitive: FieldRow, present: "on_screen and add = done and add_result = none"}
  # 0.5 only: the answer may say the file reached nobody (`crossed` false, the local tier).
  # Which answer says so is not modelled; that a 0.6 node never draws it is.
  - {id: written_nobody, primitive: FieldRow, present: "on_screen and add = done and add_result = none and edition = ok and not edition.two"}
  - {id: add_refusal, primitive: FieldRow, present: "on_screen and add_result != none"}
```

```yaml csd:acts
acts:
  - {id: refresh, present: on_screen, effect: [{ask: households}, {ask: drive}, {ask: edition}]}
  - id: add
    present: "circle = self"
    effect:
      - set: {add_result: none}
      - issue: add
        on_ok: []
        on_refused: [{set: {add_result: refused}}]
        on_fail: [{set: {add_result: failed}}]
  - id: add_household
    present: can_add_household
    effect:
      - set: {add_result: none}
      - issue: add
        on_ok: []
        on_refused: [{set: {add_result: refused}}]
        on_fail: [{set: {add_result: failed}}]
  - id: add_room
    present: can_add_room
    effect:
      - set: {add_result: none}
      - issue: add
        on_ok: []
        on_refused: [{set: {add_result: refused}}]
        on_fail: [{set: {add_result: failed}}]
  # The Stop of the write in flight: present only while it is pending, one step (L13).
  - {id: add_cancel, present: "on_screen and add = pending", effect: [{drop: [add]}]}
  - {id: add_status_close, present: "on_screen and (add_result != none or add in [done, failed])", effect: [{drop: [add]}, {set: {add_result: none}}]}
  - {id: open, per: file, present: has_rows, effect: [{ask: file}]}
  - {id: check_again, present: "file = ok and file.outcome = waiting", effect: [{ask: file}]}
  - {id: close, present: "file != idle", effect: [{drop: [file]}]}
  - {id: receipt, per: file, present: has_rows, effect: [{set: {receipt_open: true}}]}
  - {id: receipt_close, present: "has_rows and receipt_open", effect: [{set: {receipt_open: false}}]}
```

**Draft, not gated: the withdraw.** This fence is not a `csd:` block, so
`check_csd5.py` does not read it. The room adds that sat here are gated above. The
withdraw stays for one reason: a confirm that depends on a served value
(`withdraw_effect.file`) comes after the cut, and until then the boolean stands and
never under-states, so the withdraw is confirmed in the model (CIRISConstitution,
2026-12-02). That is known over-confirmation on a 62.0.3 node, accepted for this cut.
The pinned cell reads `false`, so the gate cannot hold it. Its result line and its
close go with it.

```yaml csd5-draft
local:
  withdraw_result: {type: enum, values: [none, answered, refused, failed]}
writes:
  # DELETE /v1/files/{id}?cohort&room_id, author only. Confirmed: it destroys this node's
  # copy of the bytes where the node cuts them (persist cut_if_withdrawn at 62.0.2). Confirmed on
  # every node until a confirm can depend on withdraw_effect.file (after the cut): the boolean
  # stands and never under-states. The pinned cell reads false. 0.6: pending (CIRISServer).
  withdraw:      {sends: [], row: {family: "file:{version}", verb: withdraw, scope: self}, confirm: true}
acts:
  - {id: withdraw, per: file, present: "has_rows and receipt_open", effect: [{open: withdraw_sheet}]}
  - {id: act_result_close, present: "withdraw_result != none", effect: [{set: {withdraw_result: none}}], was: btn_file_act_result_close}
view:
  - {id: withdraw_result, primitive: FieldRow, present: "withdraw_result != none", was: dialog_file_act_result}
  - id: withdraw_sheet
    primitive: ConfirmSheet
    while: "has_rows and receipt_open"
    was: dialog_file_withdraw
    confirm:
      - set: {receipt_open: false}
      - issue: withdraw
        on_ok: [{set: {withdraw_result: answered}}, {ask: drive}]
        on_refused: [{set: {withdraw_result: refused}}]
        on_fail: [{set: {withdraw_result: failed}}]
```

**Old tags.** Two tags on this screen are already the derived ones
(`btn_files_add_cancel`, `btn_files_add_status_close`), and the literals the scan can
read are under `was:`. The rest are built from `FilesTags` constants, which the tag
scan cannot read (it reads only a literal at the call), so they are listed here.
Nothing is renamed with this card.

| today | derived |
|---|---|
| `files_loading` / `files_error` / `files_node_too_old` / `files_empty` / `files_list` | `state_files_list`, value `loading` / `error` (or `refused`) / `not_on_this_node` / `empty` / `populated` |
| `files_no_household`, `files_households_*`, `files_household` | `state_files_household`, value `empty` / `error` / `refused` / `populated` |
| `files_row_<id>` | `row_files_file_row.<id>`, with `txt_files_bytes.<id>` for its third line |
| `btn_files_add`, `btn_files_refresh` | the same names; in a household or a room the add is `btn_files_add_household` / `btn_files_add_room`, one step |
| `files_add_status` | `card_files_add_status`, with `txt_files_uploading` (today the card's own text while the bytes go), `txt_files_written`, `txt_files_written_nobody`, `txt_files_add_refusal` |
| `sheet_file`, `file_opening` / `file_not_opened` / `file_unreadable` / `file_too_large` / `file_awaiting_key` | `state_files_file`, value `loading` / `error` / `error` / `refused` / `waiting` |
| `file_digest_verified` / `file_digest_not_sent`, `btn_file_check_again`, `btn_file_close` | `txt_files_digest`, `btn_files_check_again`, `btn_files_close` |
| `btn_receipt_<id>`, `btn_receipt_act_withdraw…` | `btn_files_receipt.<id>`, `btn_files_withdraw.<id>`, which opens the confirm (`dialog_file_withdraw`, under `was:`) |

## 3. Contracts (who)

Sources: CIRISServer `v0.5.217` and `v0.5.218`, `src/drive.rs` and
`src/media_gate.rs`. Every drive route is the node's and every call goes to the
node URL (`ClientDrive`, read at call time; never `$baseUrl`): an agent older
than 2.12.1 does not forward them, and the node URL works on every agent
version. Rows marked "not called" are live on the node and not wired here.

| value | endpoint | owner | state |
|---|---|---|---|
| the listing: self; ONE family room; or the whole drive, which the community tab reads | `GET /v1/drive?cohort&room_id&limit&after` | CIRISServer `src/drive.rs:3006` (handler `:1656`) on v0.5.217, `:3912` (handler `:2155`) on v0.5.218 — the same contract: no `cohort` = the whole drive (every room persist admits the caller to, CIRISServer#628); `family`/`community` REQUIRE `room_id` (`room_for`, 400 `drive.family_id_required` / `drive.community_id_required`, `:379`/`:388` and `:433`/`:440`); `limit` is one budget across all rooms, self first, continued by `resume` → `after`; owner session only | called — `viewmodels/FilesViewModel.kt:134` (self: `cohort=self`), `:135` (family: `cohort=family&room_id=<household>`), `:164` (community: no cohort, every page — `cohort=community` without a room is the 400 above). A `room_id` without `family`/`community` would be dropped by the node silently, so `CIRISApiClient.readDrive` refuses it before sending |
| one file's bytes, with the plaintext digest | `GET /v1/files/{id}?cohort&room_id` | CIRISServer `src/drive.rs:3011` (handler `:2052`; `content_digest` `:2088-2089`; `Repr-Digest` on a raw read `:2136`) on v0.5.217, `:3916` (handler `:2814`) on v0.5.218. `FileQuery` (`room_from_query`): `cohort` defaults to `self` (`Cohort::parse`, `None \| Some("self")`), `room_id` is the family id or community room and is required for those; a row asked in the wrong room is 404 `drive.not_in_room`. 409 `drive.not_fetched`, 403 `drive.not_granted` are answers, not failures | called — `viewmodels/FilesViewModel.kt:205` with the ROW's own `cohort` and `room_id` as the listing named them (`CIRISApiClient.fileQuery`: `cohort` always, `room_id` unless `self`). `?room_id=` alone is asked in the self room and answered `404 drive.not_in_room`; `DriveWireTest` pins the query per cohort on both versions. The digest is checked before render |
| add a file | `POST /v1/files` | CIRISServer `src/drive.rs:3005` (handler `:1551`); refuses over `WHOLE_READ_CAP` as `drive.too_large` (`:728`); since 0.5.217 the write gate requires an RFC 6838 type whose leading bytes agree (`drive.bad_media_type` 400, `drive.format_mismatch` 415) and a filename cleaned per RFC 6266 §4.3 (`drive.bad_filename`), CIRISServer#642 | called — `viewmodels/FilesViewModel.kt:204`; the size gate runs here first, with the node's cap, and the type declared is the SNIFFED one (`FilesViewModel.typeToDeclare`): a picker that reports no type never makes the node refuse a real PNG as `octet-stream` |
| the node's render policy | `GET /v1/media/policy` | CIRISServer `src/drive.rs:3009` (handler `:2978`, body `src/media_gate.rs:294`; `inline_max_bytes` `:323`, `whole_read_max_bytes` `:324`, `renditions: false` `:325`); public, CIRISServer#643 | called — `viewmodels/FilesViewModel.kt:156`, once per model; narrows `MediaPolicy.RECOMMENDED` |
| the households, for which room Family › Files lists | `GET /v1/families` | CIRISServer `src/family_api.rs` (CSD-100 §3) | called — `viewmodels/HouseholdsViewModel.kt:136`, the shared household model |
| the contacts the household model names people from | `GET /v1/contacts` | the api base (CSD-005, CSD-100 §3) | called — `api/HouseholdsApi.kt:85`, by the shared household model; Files reads nothing from it |
| this owner's key, so the roster can say "you" | `GET /v1/setup/owned-nodes` | CIRISServer (CSD-100 §3) | called — `api/HouseholdsApi.kt:86`, by the shared household model |
| which of the person's devices the file is on | `GET /v1/files/{id}/custody?cohort&room_id` | CIRISServer v0.5.218 `src/drive.rs:3921` (handler `:2548`, the same `FileQuery`); 0.5.217 answers a bare 404 | called — `ui/screens/files/FilesScreen.kt:332`, from the row receipt's **Where is this file** act (`btn_receipt_act_where_<id>`), with the same `fileQuery`; the card is CSD-107's |
| everything about a file except its bytes, **including `content_digest`** | `GET /v1/files/{id}/meta` | CIRISServer `src/drive.rs:3017` (handler `:1872`; digest `:1917-1921`, `:1951-1952`; costs a whole read, so it is computed here and on open, never per listed row) | live, **not called** — the card opens the bytes to learn what a meta read would say |
| replace a file's bytes | `PUT /v1/files/{id}` | CIRISServer `src/drive.rs:3013` (handler `:2186`) — publishes the new row THEN withdraws the old | live, **not called** |
| fetch content from a named peer by SHA-256 | `POST /v1/federation/content/{content_id}` | CIRISServer `src/federation_surface.rs:699`, owner-gated | live — called from the network hub's Content tile (`NetworkContentViewModel`, CSD-051 §3), not from Files. CIRISServer#651's "fetch" half; the directory half is the filed gap |
| a digest signed into the row; the listing's descriptor (digest, size, renditions, placeholder) | `GET /v1/drive` rows | CIRISEdge `blocked_by: CIRISEdge#638` (`src/drive.rs:170-172`) | blocks `receipt_dimension` on the receipt; the opened file is verified without it |
| renditions (display / thumb / poster) | the ingest pipeline; `derived_from` index (V149) | CIRISServer `blocked_by: CIRISServer#614`; the node says so itself (`renditions: false`) | Tier A media waits on it, and the sheet says so |
| a file above the whole-read cap (0.5.218) | `GET /v1/files/{id}` → 413 `drive.too_large_for_whole_read` (above `WHOLE_READ_CAP`, 64 MiB) | CIRISServer (`src/drive.rs::too_large_for_whole_read`) | **0.5.218, rendered** as a named state, not an error: `OpenState.TooLarge` → `file_too_large`, "This file is too large to open on this device yet." The bytes are there and open for this viewer; the client reads files whole and has no streaming read (`?raw=1`, which the server serves with `Range`) — not built here. Pinned: `FilesViewModelTest.aFileAboveTheWholeReadCapIsNamedTooLargeNotAFailure` |
| a file whose key has not arrived (0.5.220) | `GET /v1/drive` row `bytes: "awaiting_key"`; `GET /v1/files/{id}` → 409 `drive.awaiting_key` | CIRISServer `src/drive.rs` (`BYTE_STATES`, `blob_state`: persist `ChunkKeyNotYetGranted`, edge `UnopenedReason::AwaitingKey`; `refuse_state`) | **rendered** as a named wait, not an error: the row's line "Waiting for this file's key"; the sheet `file_awaiting_key`, "Waiting for this file's key" + "Its bytes are on this device, but the key that opens them hasn't arrived yet. It comes on its own; nothing is wrong.", with `btn_file_check_again` re-opening the file. Pinned: `FilesViewModelTest.aFileWhoseKeyHasNotArrivedIsAWaitingStateAndCheckAgainOpensIt`, `DriveWireTest.aKeyNotYetHereComesBackAsTheAwaitingKeyIdNotABare409` |
| rename a file you wrote | `POST /v1/files/{id}/rename {filename}` | CIRISServer `src/drive.rs` `rename_file` | **live** (0.5.242): a new row over the same bytes, the old withdrawn. Author only. The receipt's `btn_file_act_rename_{id}` → `dialog_file_rename` |
| move (or copy) a file you wrote ("going out asks": this call IS the ask) | `POST /v1/files/{id}/move {cohort, room_id?, keep_source}` | CIRISServer `move_file` | **live** (0.5.242): resealed at the target room's tier, the source withdrawn unless kept. Author only, and a member of the target. `dialog_file_move` offers Just me and this circle's other rooms |
| withdraw a file you wrote | `DELETE /v1/files/{id}?cohort&room_id` | CIRISServer `withdraw_file` | **live**, called. Author only; persist then refuses every read of the bytes (CC 2.3) and holders drop it on their next pass. The confirm (`dialog_file_withdraw`) says the others in the room no longer see it |
| a moderator's takedown of a FILE by legal basis | none yet | CIRISPersist · CIRISServer | **blocked_by CIRISPersist#1160** (persist's signer check cannot authorize a fed-ID moderator); drawn as the unavailable `btn_file_act_takedown_{id}` with that reason |
| report a file to the room's moderators | none yet | CIRISServer | **blocked_by CIRISServer#665**; drawn as the unavailable `btn_file_act_report_{id}` (CSD-128 is the protected reporter channel) |
| a moderator flags a room file | `POST /v1/chat/{room}/items/{attestation_id}/flag {class?: reported\|infohazard}` | CIRISServer `src/contacts_chat.rs` (`adopt/edge-v45` `05cbe665`, for 0.5.246) | called — `api/DriveApi.kt` `moderateItem`. Behind `sheet_moderation_flag`; drawn for a holder of `moderate` only (CSD-065 §2.4). Not on a tag yet; not observed on a node |
| a moderator clears a file's live flag | `POST /v1/chat/{room}/items/{item_attestation_id}/clear` | CIRISServer, as above | called — `api/DriveApi.kt` `moderateItem`. One step, by the version that carries the flag |
| appeal a file's flag | `POST /v1/chat/{room}/items/{item_attestation_id}/reconsider {grounds}` | CIRISServer `src/contacts_chat.rs` (`adopt/edge-v45` `e9866938`, for 0.5.246) | called — `api/DriveApi.kt` `appealItem`. Behind `sheet_moderation_appeal`; offered on any flagged file, and the node names who has standing (CSD-065 §2.4). Not on a tag yet; not observed on a node |
| a reviewer rules on a file's filed appeal | `POST /v1/chat/{room}/items/{item_attestation_id}/rule {outcome}` | CIRISServer, as above | called — `api/DriveApi.kt` `appealItem`. Behind `sheet_moderation_rule`; drawn for a holder of `review` only |
| see one flagged room file | `POST /v1/chat/{room}/items/{item_attestation_id}/reveal` | CIRISServer (0.5.243) | called — `api/DriveApi.kt` `revealItem`; the viewer's own consent |

Refusals arrive as `{error: <id>, detail: <english>}`; `NodeRefusal.fromBody`
reads the id from `error` when it is dotted. The `drive.*` ids are localized.

### 3.1 On 0.6 (edition 2)

Gate every line below on `"edition": 2` from `GET /v1/federation/conformance`,
never on the server's version string; a 0.5.x node has no `edition` member and
keeps every row of §3. Observed on a real 0.6 node, 2026-12-02. In this tree the
client does not do any of it yet: each difference is a code gap in §6.

| value | 0.6 |
|---|---|
| the listing, `GET /v1/drive` | there is no drive object. The answer is `{self_rooms, files, total}`, and a file is a `file:v1` row in a room |
| one file, `GET /v1/files/{id}` | `name`, `format`, `size`, `sha256` and `data_base64`. The digest to check is `sha256` |
| add to Just me, `POST /v1/files` with no `community_id` | founds the self room on the first write |
| add to a room | `POST /v1/chat/{room}/files` |
| a file over 1 MiB | 413 `files_chunked_not_served`, in English "Files larger than 1 MB can't be sent yet." Interim: CIRISServer#896 removes it |
| where a write lands | there is no local tier, so a write is never "only on this device" |
| notes, `GET /v1/notes` | `{self_rooms, notes}`, each note in the message shape (CSD-008) |
| a body and a file in one message | server bug CIRISServer#922: the body is lost. Open, owner CIRISServer |
| custody, media policy, rename, move, withdraw, the moderation acts | 0.6: pending (CIRISServer) |

## 4. Flow (how)

Sign in on a ≥0.5.217 node as its owner; open **Just me › Files**.

```yaml
expect:
  state: populated
  count: {of: "files_row_*", min: 1}
  visible: [files_list, btn_files_add, btn_files_refresh]
```

Open a file by clicking `files_row_<id>`.

```yaml
expect:
  visible: [sheet_file, file_digest_verified, btn_file_save_copy, btn_file_close]
```

A text file shows `file_preview_text`. On a 0.5.215/216 node the sheet shows
`file_digest_not_sent` instead of `file_digest_verified`, and `file_policy_builtin`.
Open its receipt with `btn_receipt_<id>`:

```yaml
expect:
  visible: [sheet_receipt, receipt_attester, receipt_scope, receipt_dimension, btn_receipt_close]
  text: {receipt_dimension: "did not send"}
```

**Family › Files**, in a household: `files_household` names it, and the list
is that room's (`GET /v1/drive?cohort=family&room_id=<household>`).

```yaml
expect:
  visible: [files_household]
  any_of: [files_list, files_empty]
```

With no household picked: `files_no_household`, and no `files_empty`.

## 5. QA plan

**Verified live** (desktop, ciris-server 0.5.215): empty state, listing,
opening a text file with preview, the receipt, writing a note from the UI and
reading it back from `/v1/notes`. Tests pin that notes are not listed as files
and that a note's `open` token reads as `here`.

**Verified by test, not live**: the digest
check (`DigestCheckTest`: the FIPS vectors, the wire shape, a mismatch is
`Unreadable`, no digest is `NotSent`), the policy read (`FilesViewModelTest`,
`RenderTierTest`: one read per model, narrows and never widens, the node's cap
gates the upload, a 404 leaves the built-in table with its reason), the family
room (`FilesViewModelTest`: no room asks nothing; the room is on the line; an
add goes there), and that every drive call reaches the node's socket while an
agent at the api base sees none of it (`DriveWireTest`, two real sockets).

**CSD/5 (§2.1): what is read from source and what was observed.** The `where:`
clauses are read from the 0.5 server source §3 cites. The 0.6 shapes in §3.1 were
observed on a real 0.6 node on 2026-12-02; nothing else in §2.1 was. `check_csd5.py`
walks the states of §2.1 and the thirteen laws hold in each (the count is in the
header of `formal/csd5/CSD007.tla` and in `formal/csd5/README.md`). TLC has not run on
the regenerated module yet: that is CI's `csd5 (TLC)`. The model is the card's ruling: §6 lists the places the
code does not draw it yet.

**Not tested here.** The native file picker (a platform dialog, not drivable
over `/act`). Upload was exercised through the view model and `POST /v1/files`
directly. Also untested: community rooms, since no community room existed on
the scratch node, and the not-fetched / not-granted states, which need a
second device (view-model tests cover them). A 0.5.217 node has not been run
against this build; the digest and policy behaviour is asserted against the
handler source cited in §3.

## 6. Delta — card vs code, and open questions

The card cites the model; it does not restate it. `packaging/check_csd_model.py`
holds these lines to the pinned `transitions.json` and `STATE_TABLE.tsv`.

```yaml csd:model
- act: 'file:{version} attest'
  roles: 'self'
  policy: 'selfAct'
  confirm: 'true'
- act: 'file:{version} withdraw'
  confirm: 'false'
- var: blob.delivery
  states: 'inline chunked'
  code: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/DriveApi.kt
  code.inline: 'suspend fun writeFile\('
  code.chunked: 'suspend fun writeFileStreamed\('
```

`chunked` is the model's state for a file above the inline cap. 0.6 does not
serve it yet (413 `files_chunked_not_served`, §3.1); the client can still send one.

Every place the code does not do what this card says. Each entry is checked
against the tree by `packaging/check_csd_code_gaps.py`, and is deleted in the
commit that closes it.

```yaml csd:code_gaps
- id: drive-listing-v2
  card: 'on edition 2 GET /v1/drive answers {self_rooms, files, total}; there is no drive object'
  code: 'DriveListing reads rooms and entries, which a 0.6 answer does not carry, so every 0.6 listing decodes as no files and is drawn as empty'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/drive/Drive.kt
  open_until: 'self_rooms'
- id: file-open-v2
  card: 'on edition 2 GET /v1/files/{id} answers name, format, size, sha256 and data_base64'
  code: 'OpenedFile requires bytes_base64 and reads content_digest, so a 0.6 file does not decode and the sheet says it could not be opened'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/drive/Drive.kt
  open_until: 'data_base64'
- id: room-write-route
  card: 'on edition 2 a file is added to a room with POST /v1/chat/{room}/files; POST /v1/files with no community_id is Just me and founds the self room'
  code: 'every add is POST /v1/files with cohort and room_id'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_until: 'v1/chat/[^"]*/files'
- id: chunked-not-served
  card: 'on edition 2 a file over 1 MiB is refused 413 files_chunked_not_served, drawn as "Files larger than 1 MB can''t be sent yet." (interim; CIRISServer#896 removes it)'
  code: 'the bundle has no files_chunked_not_served, so the refusal is drawn as the node''s own English'
  where: client/shared/src/desktopMain/resources/localization/en.json
  open_until: 'files_chunked_not_served'
- id: no-local-tier
  card: 'on edition 2 there is no local tier, so a write is never said to be only on this device'
  code: 'the add line says "only on this device" whenever crossed is false, on any edition, and FileWritten requires crossed'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/files/FilesScreen.kt
  open_while: '!add\.result\.crossed -> localizedString\("mobile\.files_written_nobody"'
- id: notes-listing-v2
  card: 'on edition 2 GET /v1/notes answers {self_rooms, notes}, each note in the message shape'
  code: 'NoteListing reads one room and notes with body and state'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/drive/Drive.kt
  open_while: 'class NoteListing\(\s*val room: String'
  owner: 'CSD-008 draws the notes; listed here because Files leaves them out'
- id: second-add-loses-first
  card: 'a second Add while one is going up is its own write: each start has its own progress, Stop and outcome drawn (CIRISConstitution, 2026-12-02)'
  code: 'FilesViewModel holds one AddState and one addJob; a second addStream overwrites both, so the first upload runs on with no line, no Stop and no outcome drawn'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/FilesViewModel.kt
  open_while: 'private var addJob: kotlinx\.coroutines\.Job\? = null'
- id: withdraw-wording
  card: 'the withdraw confirm says that this node''s copy of the bytes is destroyed and that the file on the person''s own disk, outside CIRIS, is untouched'
  code: 'files_withdraw_explain says only "The others here will no longer see it."'
  where: client/shared/src/desktopMain/resources/localization/en.json
  open_while: '"files_withdraw_explain": "Withdraw \{name\}\? The others here will no longer see it\."'
```

**Open questions.**

1. **Two cards on one surface.** This card models `FilesScreen.kt` and leaves
   `FileCustodySheet.kt` to CSD-107. Who decides: CIRISClient (Eric), before CSD-107
   adopts.
2. **What an upload's answer says.** Draft 4 gives a write three outcomes and no
   content. An upload's answer says more, and the screen draws it: on 0.5, `crossed`
   false is a file that reached nobody, and `excluded` names the people it did not
   reach. A write's answer carrying members that `done` branches on comes after the
   cut (CIRISConstitution, 2026-12-02). Until then the model draws one answered line
   and bounds where "reached nobody" may be drawn (never on a 0.6 node). Open; owner:
   CIRISConstitution.
3. **Tags the scan cannot see.** `check_csd5.py` reads a tag only where it is a
   literal at the call, so the `FilesTags` constants cannot be named under `was:`.
   Who decides: CIRISClient (the checker), or the rename that inlines them.
4. **What a body and a file together become on 0.6.** CIRISServer#922: a message
   with a body and a file loses the body. Owner: CIRISServer. It is the chat's
   (CSD-091) to draw, and named here because the file plane is where it lands.
5. **Does a withdraw destroy the author's copy? Closed:** yes, on both lines
   (CIRISServer: on 0.6 persist `cut_if_withdrawn`; on 0.5 the local copy is evicted
   unless another live row binds the same bytes), so the withdraw is confirmed (CC
   4.5.13, confirmed by CC). The sheet's wording is `withdraw-wording` in §6.
6. **The withdraw's confirm.** The room adds are closed and gated. A confirm that
   depends on a served value comes after the cut (CIRISConstitution, 2026-12-02);
   until then the file withdraw is confirmed in the model on every node, which
   over-confirms on 62.0.3 and is accepted for this cut. It stays in the draft block
   because the pinned cell reads `false`. Open; owner: CIRISConstitution.
7. **Rename and move.** A rename is a supersede (`by_scope_change`). A decidable arm
   for it comes after the cut (CIRISConstitution, 2026-12-02); until then the gate
   reads the boolean, so a rename would be confirmed in the model. Move signs at a
   room the person picks, which can be Just me, and still waits on
   `confirm: {value, when}` (`CSD5.md` §4). Neither is modelled yet. Owner: CIRISClient.
8. **Whose number the progress is. Closed** (CIRISConstitution, 2026-12-02): L3
   admits this device's own count of what it has sent, drawn as sent. "Sent of total"
   stands (§2.1).
9. **A second Add while one is going up.** Decided once means no second
   confirmation; the same write may be started again while one is pending, and each
   start is its own press with its own outcome (CIRISConstitution, 2026-12-02). The
   code does not do that: it keeps one status and one job, so the first upload runs
   on with no line, no Stop and no outcome drawn (§6: `second-add-loses-first`). What
   the model still cannot see: it keeps one outcome for the write `add`, so once a
   second start is pressed the first one's progress, Stop and outcome are not
   followed (`CSD5.md` §6). Owner: CIRISClient.
