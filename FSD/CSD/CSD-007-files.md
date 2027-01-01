# CSD-007 — Files (the drive plane)

**CSD**: CSD-007 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, B3 ("Files holds files")
**Pairs with**: CSD-107 (Where is this file — the custody card every row's receipt opens) · CSD-008 (notes to self, the chat of one in Just me › Chats) · CSD-100 (the household whose files Family › Files lists) · `FSD/MEDIA_EDGE.md` (the renderer stack)
**Flow**: `testing/flows/drafts/csd-007-files.yaml` (staged; floor `unreleased`)

```yaml csd:stage
stage: building
day_one: true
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

`nav_map` derives `destination_files`: Files is a destination of its own and
opens on this card (CSD-149 §2.7, §2.11), on the `self` cohort (`firstPage`,
`Screen.Files()`). The deleted grid opened it from the Files tab of Just me,
Family and the community circles, one cohort each, until CIRISClient#547. In
its place a row of choices above the list (`opt_files_cohort.<cohort>`,
`FilesCohortSwitch.kt`) opens the `family` and `community` cohorts, each drawn
only once its read says this person has that circle here (a household; a room
that is not a two-person chat). That row is the interim: CSD-149 §2.7 places
one list of files across every circle under Files (CSD-149 gap
`files-one-list`).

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
| no household at all | `NoRoom` | `files_no_household` | "You're not in a household yet." |
| households, none picked | `NoRoom` | `files_no_household` | "No household is picked." |
| a household with no files | `Empty` | `files_empty` | "This household has no files yet…" |
| a household read that failed | (the households' failure) | `files_households_error` / `files_households_not_on_this_node` | the node's refusal, or that this node has no household routes |

A sentence here names no page the app doesn't have: a household is formed on no
page a person can reach today (CSD-103 gap `households-on-this-page`), so none
says where. The page has one title, the shell's (CSD-149 §2.1, 1).

**Communities lists the groups by their names.** Which groups there are comes from
`GET /v1/communities` (People's groups, CSD-005: every room that is no two-person
chat and not the notes), and each is asked for its own files (`GET
/v1/chat/{room}/files`): since 0.6 `GET /v1/drive` holds the person's own rooms and
no group's, so the page that read it said "No files" whatever the groups held. A
group that did not answer is named in one line (`txt_files_groups_unread`) and never
counted as one without files; where none answered, the read failed. Four are asked at
a time, from the top of the page down, and what has come is listed as far as no group
above it is still out, so no row moves; below stands that more is coming
(`txt_files_groups_more`). None is asked again before the last has answered: a press on
Refresh, or a file added meanwhile, is read right after.

- A group is called by its name (`groupName`). Without one it is "A group whose name
  isn't known here", and only behind that stands a piece of its key.
- Two of one name are told apart by the day each was founded, and by that piece where
  the day is the same too or was not sent (`groupLabel`).
- **"Add it to which group?" is always asked, for one group too**, with the file's
  name and, for each group, how many people are in it. What is added there reaches
  them at once and can't be taken back for certain. Groups without a file are offered
  as well.

**A row says when and who**: the time as a chat writes it (today the hour, else the
date with it), and "You", a name this device knows, or "Someone you haven't named
yet" (`fileAuthor`). In a private room the author is a room key, so "You" is the key
the room's own answer calls the reader's. The key itself is in the details.

With no room nothing is asked of the node (`FilesViewModel.refresh(null)`);
"no files" is only ever said about a room that was read.

```yaml csd:shows
registry_sha256: 2143184473b97c5f807422276788a54a78a41798e68b720decd4dea968e125da
fields:
  - ceg: "file:{version}"
    use: display-only
    type: string
    example: "file:v1"
    renders: "What it is: File, and on a 0.6 node 'file:v1' under For support with 'Fixed by the rule for this kind of record (CC 3.1.3.4), so it was not sent.': the routes that list files serve only file:v1 rows, and the row carries no dimension member (§3.3). On a 0.5 listing nothing fixes it, and it is named as not provided"
    tag: receipt_dimension
  - ceg: x_private:attesting_key_id
    use: display-only
    type: string
    example: "b3-scratch-node-o5u6o24243"
    renders: "Who sent it: You, a name this device knows, or Someone you haven't named yet; the key is under For support"
    tag: receipt_attester
  - ceg: x_private:cohort_scope
    use: display-only
    type: "enum[self,family,community]"
    example: "self"
    renders: "Shared with: the circle, only where the status has no group to name; it promises no reader. Else it stands under For support"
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
Since 0.7.8 a row can be here before its text: a file's name or a note's words
that did not come with it (`unopened_reason: not_fetched`; until then
`malformed_body`). The node asks for the text again until it has it, so the row
says "On another device" (`not_fetched`), never "Can't be opened here".

**A note is not a file.** `/v1/drive?cohort=self` lists notes too. The client
applies the node's own predicate from `read_notes`: an unnamed `text/plain`
row in the self room is a note, and Files leaves it out
(`DriveEntry.isNote`). A named `.txt` stays a file.

**A file of one's own stands in two places** (the owner, 2026-12-25): here under "Just
me", and in Notes to self in its order among the notes (CSD-008 §1), whichever of the
two it was put in from. It is one row of the person's own room and not a copy, so
Remove in one place removes it in both. The question says so
(`txt_files_remove_both`), here as there. A note is in Notes to self alone.

**A file over 1 MB in "Just me"** goes by the room's own route,
`POST /v1/chat/{room}/files`: `POST /v1/files` reads no body over 2 MB on server
0.7.9 and answers 413 with no reason id. The room is `self_rooms` of
`GET /v1/drive?cohort=self`; where there is none yet, an empty file founds it and is
refused (400 `files.empty`), which leaves nothing in the room (CSD-008 §3).

```yaml csd:states
populated: {tag: files_list}
empty:     {tag: files_empty, renders: "Nothing here yet. What you add stays on your own devices. To share a file, attach it in a chat. (family: This household has no files yet; community: No files in your groups yet.)"}
loading:   {tag: files_loading, renders: "the frame with a progress affordance and NO sentence"}
error:     {tag: files_error, renders: "a refusal: 'Files could not be listed' with the node's reason by its id. A read that failed (no answer, a 5xx, or a 404 with no reason id): 'This node didn't answer for these files' with Retry (`btn_files_list_retry`). Never the empty sentence, and no version of any server"}
```

### What an opened file shows (CC 5.3.2.11 and 5.3.2.12)

The two rules are `full-sha` and `render-tier`. At the pinned commit
(`packaging/model/PIN.tsv`) they are CC 5.3.2.11 and CC 5.3.2.12; they were 5.3.2.5
and 5.3.2.6 when this card was first written, and the passages of this card and of
`FSD/MEDIA_EDGE.md` that still say so mean the same two rules.

**First the digest (CC 5.3.2.11).** `GET /v1/files/{id}` carries
`content_digest` (lowercase hex SHA-256 of the PLAINTEXT) and
`content_digest_alg: "sha-256"` (CIRISServer `src/drive.rs:2088-2089`;
`plaintext_digest` at `:173`). `DigestCheck.of` hashes the decoded bytes
(`platform/util/Sha256.kt`, the same implementation the node code uses) and:

| the node sent | the sheet |
|---|---|
| a matching digest | opens; `file_digest_verified` says "Verified: SHA-256 2cf24dba5fb0…" |
| a digest the bytes do not hash to | **`file_unreadable`**: "Unreadable — the bytes this node sent don't match the digest it sent with them. They aren't shown or saved." No preview, no Save a copy. |
| no digest (a 0.5.215/216 node) | opens; `file_digest_not_sent` says "Not verified: this device sent no digest with the bytes. That needs ciris-server 0.5.217 or newer." |
| a digest in another algorithm | opens; `file_digest_not_sent` says which algorithm, and that this app can't check it |

The digest is over the plaintext this node opened. It is the node's word, not
a signature: a digest SIGNED into the row itself waits on CIRISEdge#638
(`src/drive.rs:170-172`), and the LISTING (`GET /v1/drive`) carries none. The
receipt's `receipt_dimension` is the kind of record, not a hash (§3.3).

**Then the tier (CC 5.3.2.12).** The sheet never decides from the declared
`media_type`. `RenderTier.inspect` works from the bytes:

1. Sniff the first 2 KB with a masked-prefix table and the `ftyp` brand.
2. For a PNG or a JPEG, find where the picture ends and say what follows it: nothing, a camera's own trailer, or anything else ("Data after a picture's end marker", below).
3. Refuse a **polyglot**: a ZIP end-of-central-directory record in the last 64 KB of a file that is not an archive. One that lies after a picture's end marker is not this: it is data after the picture (step 2).
4. Require the sniffed essence to **equal** the declared one. A mismatch is a refusal, not a correction.
5. Apply the policy table.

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
| Tier A image / audio / video | **no preview yet**: a client renders only bytes a memory-safe encoder we control produced (MEDIA_EDGE §7), and on 0.6 nothing makes them (`renditions: false`, CIRISServer#614; open question 13). The sheet says that previews are not built yet and that it is no fault on the device | yes |
| a PNG or JPEG with a camera's own trailer after its end marker | the same as the picture alone | yes, as received |
| a PNG or JPEG with any other data after its end marker | the same as the picture alone | **the picture only**: the bytes through the end marker, and `txt_files_picture_only` says so |
| PDF, Tier B raw (HEIC, AVIF, WebM, MOV, Ogg, FLAC, WAV), over-cap, unknown binary | no preview | yes |
| HTML, SVG, archives, executables, scripts | refused | no if it runs code (sniffed, or by the saved name's extension); `file_save_blocked` says that, and only then |
| mismatch, or a polyglot (a ZIP directory that is not after a picture's end marker) | refused, in the error tone: "It isn't shown or saved." | **no** |

Tags: `file_preview_text`, `file_not_rendered`, `file_save_blocked`,
`txt_files_picture_only`, `file_unreadable`, `file_digest_verified`,
`file_digest_not_sent`, `file_policy_builtin`.

**Data after a picture's end marker (CIRISClient#474).** A camera JPEG is not only a
picture. A Samsung camera writes its own data after the end marker, and a phone
that takes HDR or motion photos appends a second picture or a clip. Through client
0.6.11 any byte after the last `FFD9` made the file a polyglot, so a person could
neither see nor save a photo from their own camera, and the sheet said the file
"can run code", which was not what the check had found. The rule now is the
owner's ruling of 2026-12-14 (recorded on CIRISClient#474), and it ships in client
0.6.12:

- **A picture is drawn from its own bytes, which stop at its end marker.** What
  follows the marker is no part of what is drawn, so it never changes the tier. A
  picture with data after it shows exactly what the same picture alone shows. Today
  that is the wait for a rendition, on every platform (the row above, and open
  question 13); the data after the marker is not what it waits on.
- **A camera's own trailer goes with the file.** Save a copy saves it as received.
  Two trailers are recognised, each by its layout and never by a magic string:
  - *Samsung SEF.* The file ends with a length and `SEFT`; that many bytes earlier
    is a directory that opens `SEFH` and lists each block by how far before the
    directory it starts and by its size. Each block must open with the same four
    bytes as its directory entry and then a short name, and the blocks must fill
    the space up to the directory with no gap and no overlap.
  - *MPF* (CIPA DC-007). The first picture's `APP2` `MPF` index lists the pictures
    that follow by offset and size (a gain map, a depth map, a large preview). Each
    must be a whole JPEG that ends exactly where the index says, with no gap.

  A file may carry both, the MPF pictures and then the SEF blocks. Every byte after
  the first picture must be accounted for by one of the two.
- **Anything else after the end marker is not saved.** The picture still shows.
  Save a copy writes the picture alone, the bytes through its end marker, and the
  sheet says so in one sentence: "This file came with extra data after the picture.
  A saved copy is the picture without that data." That covers an archive, a page or
  a script, loose bytes, a second JPEG no index lists, a Samsung trailer that is
  not whole, a clip appended the way Google's motion photos do it (described in
  XMP, which this client does not read), and any data after a PNG's `IEND` (no
  camera writes one). A ZIP directory anywhere after the picture is never a
  camera's trailer, whatever else the trailer looks like.
- **What stays refused.** A file whose leading bytes are not the type it claims is
  a mismatch, as before. A ZIP directory that is not after a picture's end marker
  (in a file that is no picture, in a picture whose end cannot be found, or inside
  the picture's own bytes) is a polyglot, as before: there is nothing to cut away.

**How the end is found.** By walking the format from its first byte: a JPEG's
segments by their lengths and its scans to the next real marker, a PNG's chunks to
`IEND`. Not by the last `FFD9`: a camera JPEG has one inside its EXIF thumbnail,
and a trailer can hold any bytes. No pixel is decoded. Where the walk fails (a
damaged file, or one built to fail it) the end is the last end marker in the file
and what follows is never taken for a camera's; with no end marker at all nothing
is known to follow and the file is saved as it arrived. So nothing the older rule
flagged is saved as received now, except a camera trailer that was verified.

**What recognising a trailer does not prove.** Both layouts are public, so anyone
can write them, and a block's contents are not read. The check rules out the cheap
disguise (a file that also opens as an archive, loose bytes after the marker), not
a careful one. The name a copy is saved under is still held to the
dangerous-extension block, and the platform is told the sniffed type. That is the
risk the ruling carries, stated so it is not mistaken for a guarantee. The layouts were
read from ExifTool's `ProcessSamsung` and from CIPA DC-007, and the tests build
them; no file from a real Samsung camera has been run through this check.

**What CC says.** CC 5.3.2.12's rule is that the tier is the receiver's, decided
from verified, sniffed bytes, and a mismatch is a refusal; this card keeps both.
"Reject bytes after `IEND` / `FFD9`" is a condition of the JPEG, PNG and GIF row in
its **recommended** set, which CC marks "not normative" and of which it says a
wider set "is its own risk to own, and this Part does not endorse it". Under this
card the bytes after the marker are still never drawn and, unless a camera's,
never saved; what is no longer refused is the picture before them. Whether the
recommended row should say that is CIRISConstitution's (open question 12).

**What the node's own check does** (CIRISServer `v0.6.13`, read from source, not
observed). `POST /v1/chat/{room}/files` (`src/communities.rs`, `upload_file`) checks
the writer's session and room, that the file is not empty, and that it is at most
`room_file_max_bytes` (100 MB). It stores `name` and `format` as sent. It does not
sniff, does not compare the declared type with the bytes, does not look for data
after an end marker or for a ZIP directory, and does not clean the filename:
`media_gate::check_format` and `sanitize_filename`, the 0.5.217 write gate, have no
caller on 0.6. Its published policy says `reject_trailing_after_iend: true` for PNG
and nothing of the kind for JPEG, and nothing enforces either. So the node takes
every file this card refuses, and what the opener sees is decided here alone. That
is why every refusal on this sheet has to say what was found. The differences are
listed for CIRISServer in open question 14.

**Which pictures preview today: none on a released node, on any platform (CIRISClient#475).** The
ruling says a picture is always shown. From CIRISServer 0.7.10 on the sheet shows the node's own copy (`media_file_picture`, the `display` size), or says that none can be made. The
client has no path that decodes a received image: not the platform's decoder, not
a library, on Android, iOS, desktop or web. That is the rule, not an omission. A
Tier A picture is drawn only from bytes the person's own node re-encoded with a
memory-safe decoder (CC 5.3.2.12: "every client renders only bytes the node's safe
encoder produced"; "Decoders for every Tier-A format MUST be memory-safe"). On 0.6
no released node makes such a copy (§3.1), so there is nothing to draw and nothing to wait
for. CIRISServer 0.7.10 will (CIRISServer#1004: `GET /v1/chat/{room}/files/{id}/rendition`, `renditions: true` in its media
policy). The chat draws it (CSD-091 section 2.6), and so does this sheet, by the same means (`ChatPictures`): it asks by the room the
file is in. Not yet seen on a real node for a file of the person's own room. Text is the one thing previewed (`text/plain`, on every platform). Through
0.6.11 the sheet said "Previews of image/png come from a safe copy that this device
makes first. This device can't do that yet.", which the owner read as a fault in
the phone. It now says "image/png files can't be previewed yet. A preview is drawn
from a safe copy of the file, and making that copy isn't built yet. This is not a
fault on your device. Save a copy to open it." The words follow the build: when a
node serves a rendition, the sentence goes and the picture is drawn. What would
make one visible sooner is open question 13.

**The receipt's acts.** Every file row's receipt offers Open and *Where is this
file* (CSD-107), its details (§2.1), then the author's act: **Withdraw**
(`dialog_file_withdraw`), or **Remove** on a file of the person's own (below). The node allows it to the author only and refuses anyone
else by id, so it is not offered on a file that the page can tell is somebody else's
(`addedByMe`: in a group whose answer names the reader's own key); the outcome is a named line (`dialog_file_act_result`), never a silent
success. Rename, move and replace are not offered: the node refuses all three for now
(§3.2), and the receipt says so in one line (`txt_files_revision_unavailable.<id>`).
The client has no call to any of the three. In a room (the files panel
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

**A file of one's own is removed, and that is not deleting.** Nobody else has it, so
"withdrawn" and "the others here" would be untrue. "Delete" would be too: the act is
the same signed withdrawal, and by persist's rule the author's copy stays on every
device that holds a key of the author's device list, shown to nobody and served to
nobody (persist 63.4 `ask/own_copy.rs` `decide`; the server's `withdraw_effect.file`
is `bytes_removed_except_signer`). A computer of theirs that holds no such key drops
it. So the sheet says before the press: it goes from the list on all their devices
and can't be put back, and the devices keep its contents and show them to no one.
There is no act that deletes the contents here: persist has the answer for it
(`own_copy_answer`), and the server serves no route to it yet (`rooms.rs`, "No route
yet"). **pending (CIRISServer).** In a group nothing changed: Withdraw, and what the
others may have already stays with them. The sheet says whose devices keep a copy: all
of the author's, and not only the one it was shared from, which it said until 0.8.

**The details say where a file is shared**: "Only on your devices", "Shared with
{group}", or "Shared" where the group has no name here, and then the circle under the
words "Shared with". Nothing says "Who can see it": who reads is more than a circle.

**One room's files.** The same card, in room mode, is the files panel of a chat
room: it lists exactly that room (`cohort=community&room_id`) and adds into it.

**A held file (since server 0.7.7).** The row stays and says why it is held, in CSD-065 §2.4's words
(`files_withheld_{id}`), with no name, type, size or preview, and nothing about where its bytes are. It
is opened by the viewer's own choice where `moderation.may_reveal` is not false, and not at all
otherwise. A file held since the list was read says the same in place of opening: its read answers 200
with `data_base64: null`. On edition 2 the receipt draws no flag, clear, appeal or ruling.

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
drawn there. The listing, opening a file, its details, adding one and withdrawing one
are modelled. Rename, move and replace are **0.6: pending (CIRISServer, persist)**: the
three routes are mounted and answer 501 `files.revision_awaits_persist` to every call
(§3.2), so they are not acts on this screen. The receipt draws one line,
"Renaming, moving or replacing a file isn't available yet." (the bundle's sentence
for that id), and sends nothing. When persist has a revision form for a file row, they
come back as writes; a rename is then a supersede whose widening is `by_scope_change`,
and a move signs at a room the person picks, which can be Just me, so the gate cannot
hold either until `confirm:` grows a `when` (`CSD5.md` §4).

**The receipt's details are read, not remembered.** Opening a receipt asks
`GET /v1/files/{id}/meta` for that one row: its size, type, fingerprint (`sha256`),
when it was added and whether it is still live. While the read is out the details are
loading; a read that failed (no answer, a 5xx, a status with no reason id) says so with
a retry; a refusal is drawn by its id (404 `files.not_found`: the file is in none of the
person's rooms any more). It is one row, so there is no empty state. The row's name and
its acts do not wait for it. The
moderation acts are CSD-065's, the custody sheet CSD-107's, and the picker mode
(choosing a file for a chat message) and the room panel (CSD-091, CSD-110) are not
modelled. The screen asks its reads when it opens, so `idle` lasts only until then;
CSD/5 has no read a screen starts by itself, and the model starts them from Refresh.
The households read is the Family hub's (CSD-100); the model asks it in every
circle and draws it only in Family.

**Where the bytes are is read too, as its own read.** The same opening asks
`GET /v1/files/{id}/custody` (the route CSD-107's card reads) for the receipt's
"Where it is kept" row. The row has one state at a time: loading; "Couldn't find out
where this file is." with a retry for a read that failed; the same sentence with the
node's reason for a refusal by id; and, for an answer, the count the node sent and
nothing it did not (§3.3). It is a second read and not a member of the first, so a
refusal of one does not blank the other, and each retry asks its own read only. An
answer is drawn only for the ask the open receipt made last: one that comes back
after the receipt closed, or after the same file's receipt was opened again, is dropped.

**Both of the receipt's reads are that opening's (L11).** `meta` and `holders` are
declared `of: [receipt_open]`, so the gate fails if either answer is held once the
receipt is no longer open. In this model the receipt is not drawn while the list is not
(`receipt_open` lives while `has_rows`), so every effect that reads the list again
(Refresh, the list's retry, the re-read after an add or a withdraw) lets go of both, as
closing the receipt does, and the receipt closes with them (`FilesViewModel.refresh`).
Before this the answers were kept through a list re-read with
no receipt to draw them, which the model paid for in states and said nothing with:
2,659,293 states with the holders read added that way, 978,653 with both reads let go
(743,613 before the holders read existed). The full list of devices stays CSD-107's
card, one press away (Where is this file).

**The picker is modelled by a stand-in act.** When a chat's Attach opens this panel to
choose a file (`onPick`), the screen draws `files_pick_hint` and a tap on a row returns
it. The opener is another screen's act (CSD-091, CSD-110), so the model has a local
`picker` and an act `picker_open` that sets it. `picker_open` is NOT a control on this
screen: its derived tag `btn_files_picker_open` must never be driven by a flow, and it
exists only so the gate reaches the hint. A row tap in picker mode is not modelled.

**Two limits of the stand-in and the edition conjuncts.** In picker mode the receipt's
Open still opens the file, which the model allows, and `btn_files_picker_open` exists in no
Kotlin: a flow or atlas that enumerates acts must skip it. `written_nobody`
is modelled only where the edition read says 0.5, while the code draws it from the
answer's `crossed` without reading the edition; where that read failed on a 0.5 node
the code draws it and the model does not.

**A held row has no Open.** `drive.withheld` says that a row of the listing is held, not
which, so the model's `open` is on every row. In the code a held row has no Open: a tap
or Reveal opens the reveal confirm where the node allows it, and otherwise neither is
there (CSD-065 §2.4). A 0.5 row is the exception, its receipt's Open is refused by id.

**A digest mismatch is a failed read.** `failed` is "no answer, or one that could
not be read" (`CSD5.md` §1). Bytes that do not hash to the digest sent with them are
an answer that could not be read, so the sheet draws `error`, in the words
"Unreadable", and nothing from the bytes.

**The upload is a write in flight** (registry draft 4, `write_outcomes`). A file
goes up as one streamed request, so the write `add` declares `in_flight: true`: it is
`pending` from the press, and then `done` (the node answered, a refusal included) or
`failed` (no answer). The line "Uploading…" is drawn from its progress, only while
it is pending (L3). Stop (`add_cancel`) is its Stop: present only while it is
pending, one step, no confirm (L13). **What a Stop leaves.** A Stop before the last
byte leaves nothing: the node seals nothing it did not receive whole. A Stop after it
cannot recall the file; if the node kept it, it is a row of the list, which is read
again, and it is withdrawn from its receipt like any other. On 0.6 the whole file goes
in one request, so a Stop can come after the last byte (read from source, not observed).
The screen then says so, until it is closed, Add is pressed again or the page is left:
"Stopped, but the whole of {name} had already been sent. It may have been kept; it is in the list if so.
The list is read again." (`mobile.files_add_stopped_remains`, `FilesScreen.kt` `AddStatus`; the
part `add_stopped`). A Stop before the last byte leaves no line. Which of the two it was
is this device's own count: the bytes sent have reached the file's length, or the upload
gives no length (`FilesViewModel.cancelAdd`). The model holds that count as `whole_sent`,
and the act that sets it, `last_byte`, stands for the upload's progress: it is NOT a
control, and its derived tag `btn_files_last_byte` must never be driven by a flow.

**A write with no answer is not known.** An add or a withdraw that gets no answer, or a
5xx, is `failed`: the sheet says "No answer from the node, so it isn't known whether
{name} was added" (or "withdrawn"), and the list is read again. It is never drawn as
"it did not happen". On 0.6 the node admits the file's row before it keeps the bytes, so
a 500 `files.bytes_not_kept` or a 503 `files.blob_plane_failed` can come with the row
already in the room: that too is `failed`, and the read shows what stands.

**Every visit starts anew (CIRISClient#701).** Leaving the page closes the file, the
receipt and the withdraw's sheet, and puts away the lines that were on the screen; coming
back asks for the list again. An upload goes on without the page: its line and its Stop
are there on the next visit, and so is what became of it when it ended in between, which
nobody had read yet. A withdraw or a flag that was still out is seen in the list and not
said again. "Working…" has a Close, and the act is still out: pressed again, it is said
again and not sent again. In a chat's files panel all this holds while the chat is open.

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
exactly that reason. The sheet says, before the press, what the node does with the
bytes as `withdraw_effect.file` says (`ContentsAfterWithdraw`): on `bytes_removed_except_signer`
every device but the one that shared the file is asked to remove them, and that one keeps its
copy and shows it to no one; on `bytes_cut_at_author`, or an answer without the member, this
device's own copy is deleted unless another file here has the same contents. It says too that
a copy of the file outside this app stays where it is. It says nothing about destruction that
the node did not say.

From server 0.7.9 on the lists of files carry `withdraw_effect` themselves (`GET /v1/drive`, `GET /v1/chat/{room}/files`),
and the sheet says it at once. Before, the file routes do not; the transcript of the file's own room does
(`GET /v1/chat/{room}/messages`), and it answers for a room of one and for a household as
well. So the sheet asks for it as it opens. Until the answer is there the press is off and
says why; after ten seconds without one, on a refusal and on a word this app doesn't know,
the sheet says that it isn't known what happens to the contents, and the person decides. The
line after the act says the same as the sheet did.

```yaml csd:inputs
context: [circle]
# Everyone has no Files tab, so the card ends there on purpose (CSD/5 L14).
terminal: "circle = federation"
terminal_why: "CSD-007 section 2.1, What the model covers: Everyone has no Files tab, so nothing is drawn there and there is nothing to press"
local:
  add_result:      {type: enum, values: [none, refused, failed]}
  # This device's own count says the whole file has left it (or the upload gives no length, FilesViewModel.cancelAdd). A Stop
  # after that cannot recall the file, and the line `add_stopped` says so. Answered or failed, the count means nothing.
  whole_sent:      {type: bool, lives_while: "add in [idle, pending]"}
  receipt_open:    {type: bool, lives_while: has_rows}
  # How the screen was opened: to choose a file for a chat message (`onPick`). The opener sets it, not a control
  # on this screen; the model starts it from `picker_open` only so the gate reaches the hint (see the card text).
  picker:          {type: bool}
  # The group chooser an add opens on Communities (FilesScreen `choosingRoomFor`).
  choosing:        {type: bool, lives_while: can_add_room}
reads:
  # GET /v1/federation/conformance: `"edition": 2` is a 0.6 node, no member is 0.5.x (NodeEdition.kt).
  edition:
    of: []
    carries:
      two: {type: bool, facet: data}
  # GET /v1/families, the Family hub's model (CSD-100 §3). `picked`: a household is chosen.
  households:
    of: []
    carries:
      refused: {type: bool}
      picked:  {type: bool, facet: data}
    where:
      - "not households.refused or not households.picked"
  # GET /v1/drive, served by every node. The read is `failed` when nothing readable
  # arrived: no answer, a 5xx, or a status with no reason id. A 404 with no body is one
  # of those; it is a read that failed, and no state of this screen.
  # Answers: {self_rooms, files, total}, files being file:v1 rows in rooms (observed on a
  # 0.6 node, 2026-12-02); there is no drive object.
  drive:
    via: {verb: GET, path: /v1/drive}
    of: []
    carries:
      refused: {type: bool}
      rows:    {type: bool, facet: data}
      withheld: {type: bool, facet: data}
      # A row says `bytes_in_row: false` while the policy names `files_cross_devices_max_bytes`
      # (§3.2). Either member absent, or the limit null, and this is false.
      limited:  {type: bool, facet: data}
      # Communities asks each group for its files; one or more of them haven't answered: not yet (`groups_more`), or not at all (`groups_unread`).
      unread:   {type: bool, facet: data}
    where:
      - "not drive.unread or drive.rows"
      - "not drive.refused or not drive.rows"
      - "not drive.withheld or drive.rows"
      - "not drive.limited or drive.rows"
  # GET /v1/files/{id}. 0.5: 409 drive.awaiting_key is `waiting`; 409 drive.not_fetched,
  # 403 drive.not_granted, 413 drive.too_large_for_whole_read are refusals by id.
  # 0.6: {name, format, size, sha256, data_base64} (observed on a 0.6 node, 2026-12-02). 0.6 `waiting`: 409
  # files.key_not_held (the key has not arrived) and, from server 0.6.4, 409 files.chunks_pending or
  # blob_no_candidate_holder (a large file's parts are still arriving on this node); each is the named wait
  # with Check again, worded for a key or for parts by its id.
  file:
    via: {verb: GET, path: "/v1/files/{attestation_id}"}
    of: []
    carries:
      outcome: {type: enum, values: [opened, waiting, refused]}
      digest:  {type: enum, values: [verified, not_sent]}
      # The node's media policy could not be read, so the compiled-in table decides (file_policy_builtin).
      builtin: {type: bool}
      # The bytes are a PNG or a JPEG with data after the picture's end marker that is not a camera's own
      # trailer (§2, "Data after a picture's end marker"). Read from the bytes, never from the row.
      extra:   {type: bool}
    where:
      - "file.outcome = opened or file.digest = not_sent"
      - "file.outcome = opened or not file.builtin"
      - "file.outcome = opened or not file.extra"
  # GET /v1/files/{attestation_id}/meta: one file's row without its bytes, found in any room
  # the person is in: {attestation_id, community_id, author, name, format, size, sha256,
  # digest, status, unopened_reason, asserted_at} (§3.2). Asked when a receipt opens, so the
  # receipt says what the node holds NOW (a file withdrawn since the list was read says so).
  # One row, so it has no empty state.
  # Both of the receipt's reads are taken over the open receipt (L11): an answer is that
  # opening's. The receipt is not drawn while the list is not (`receipt_open` lives while
  # has_rows), so every effect that reads the list again lets go of both.
  meta:
    via: {verb: GET, path: "/v1/files/{attestation_id}/meta"}
    of: [receipt_open]
    carries:
      refused: {type: bool}
  # GET /v1/files/{attestation_id}/custody: who holds this one file's bytes, asked with `meta` when a
  # receipt opens, for its "Where the bytes are" row (§3.3). 0.6: {attestation_id, sha256, size,
  # devices[], copies_here, receipts_consulted} (CSD-107 §3.1); 0.5: CSD-107 §3. A reason id makes
  # the answer a refusal (0.6: 409 files.custody_of_a_stream, 501 files.custody_awaits_persist, 404
  # files.not_found); no answer, a 5xx or a status with no reason id is the read failing.
  holders:
    via: {verb: GET, path: "/v1/files/{attestation_id}/custody"}
    of: [receipt_open]
    carries:
      refused: {type: bool}
writes:
  # One streamed request, in the room of the tab it is pressed on. Just me: POST /v1/files with
  # no room (0.6 founds the self room on the first write). A household's or a community's room:
  # POST /v1/files with that room; 0.6: POST /v1/chat/{room}/files. The row is placed at the
  # surface's own scope, so it does not widen (L6). Stop leaves nothing before the last byte
  # and cannot recall the file after it, so the declared leaves is `remain` (L13).
  add:
    sends: []
    row: {family: "file:{version}", verb: attest, scope: circle}
    entered_at: circle
    confirm: false
    in_flight: true
    stop: {by: add_cancel, leaves: remain}
    # The listing is read again after the write (FilesViewModel: refresh after writeFileStreamed),
    # and the new file is a row of it.
    observed_by: drive.rows
defs:
  on_screen: "circle != federation"
  has_room:  "circle in [self, community, affiliations] or ((households = ok and not households.refused) and households.picked)"
  listed:    "drive = ok and not drive.refused"
  has_rows:  "on_screen and has_room and listed and drive.rows"
  can_add_household: "circle = family and (households = ok and not households.refused) and households.picked"
  can_add_room:      "circle in [community, affiliations] and listed"
  opened:    "file = ok and file.outcome = opened"
  # The add was stopped after its last byte. `idle` is also an add never started, where `whole_sent` is false.
  stopped_late: "add = idle and whole_sent"
```

`picked` stands for "a household was chosen in the hub, or there is one to fall back
to"; with none, the tab says so and asks the node nothing (`FilesViewModel.refresh(null)`).
A community tab adds where the person is in a group, with files in it or without:
the choice of that circle is drawn only then.

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/files/FilesScreen.kt
instances:
  - id: household
    primitive: StateBlock
    of: households
    present: "circle = family"
    was: {root: files_household, empty: files_no_household, error: files_households_error, refused: files_households_not_on_this_node}
    states:
      idle:      "households = idle"
      loading:   "households = pending"
      error:     "households = failed"
      refused:   "households = ok and households.refused"
      empty:     "(households = ok and not households.refused) and not households.picked"
      populated: "(households = ok and not households.refused) and households.picked"
  - id: list
    primitive: StateBlock
    of: drive
    present: "on_screen and has_room"
    was: {root: files_list, loading: files_loading, error: files_error, refused: files_error, empty: files_empty, populated: files_list}
    states:
      idle:             "drive = idle"
      loading:          "drive = pending"
      error:            "drive = failed"
      refused:          "drive = ok and drive.refused"
      empty:            "listed and not drive.rows"
      populated:        "listed and drive.rows"
  # The three rows below are the PICKER and the community groups; see "what the model covers".
  - {id: pick_hint, primitive: FieldRow, present: "on_screen and picker", was: files_pick_hint}
  - {id: room_header, primitive: FieldRow, per: room, present: "has_rows and circle in [community, affiliations]", was: "files_room_$roomId"}
  - {id: groups_more, primitive: FieldRow, of: drive, present: "has_rows and circle in [community, affiliations] and drive.unread"}
  - {id: groups_unread, primitive: FieldRow, of: drive, present: "has_rows and circle in [community, affiliations] and drive.unread"}
  - {id: file_row, primitive: ItemRow, per: file, present: has_rows, was: "files_row_$attestationId"}
  # In a room's panel, in the place of a file from somebody this device refuses (CSD-152), with Show and Hide.
  - {id: blocked, primitive: FieldRow, of: drive, per: file, present: has_rows, was: "txt_files_blocked.$attestationId"}
  # The row is held behind a moderator's notice, and says why (CSD-065 §2.4): 0.5.243, and on 0.6 since 0.7.7.
  - {id: withheld, primitive: FieldRow, of: drive, per: file, present: "has_rows and drive.withheld", was: "files_withheld_$attestationId"}
  - {id: bytes, primitive: FieldRow, of: drive, per: file, present: has_rows, was: "txt_files_bytes.$attestationId"}
  # "This file may not open on other devices yet.", only where the node said both things.
  - {id: other_devices, primitive: FieldRow, of: drive, per: file, present: "has_rows and drive.limited", was: "txt_files_other_devices.$attestationId"}
  - {id: receipt, primitive: ReceiptSheet, per: file, present: "has_rows and receipt_open"}
  # The receipt's details, from the meta read: size, type, fingerprint, when it was added and
  # whether it is still live. A failed read has its retry; a refusal is drawn by its id.
  - id: details
    primitive: StateBlock
    of: meta
    present: "has_rows and receipt_open"
    states:
      loading:   "meta = pending"
      error:     "meta = failed"
      refused:   "meta = ok and meta.refused"
      populated: "meta = ok and not meta.refused"
  # Whom it is shared with: "Only on your devices", "Shared with {group}", "Shared", or that it is withdrawn.
  - {id: details_status, primitive: FieldRow, of: meta, present: "has_rows and receipt_open and meta = ok and not meta.refused"}
  # The receipt's "Where the bytes are" row, from the custody read: the count the node sent
  # (0.6 `copies_here`; "No device has said it holds this file yet." only for a `devices` list
  # sent empty), never a count made here. A failed read has its retry; a refusal is drawn by its id.
  - id: holders
    primitive: StateBlock
    of: holders
    present: "has_rows and receipt_open"
    states:
      loading:   "holders = pending"
      error:     "holders = failed"
      refused:   "holders = ok and holders.refused"
      populated: "holders = ok and not holders.refused"
  # Rename, move and replace are not acts here: the node refuses all three (501
  # files.revision_awaits_persist, §3.2). The receipt says so in one line and calls nothing.
  - {id: revision_unavailable, primitive: FieldRow, per: file, present: "has_rows and receipt_open", was: "txt_files_revision_unavailable.$attestationId"}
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
    was: {root: sheet_file, loading: file_opening, error: [file_not_opened, file_unreadable], refused: [state_files_file__refused, file_too_large], waiting: file_awaiting_key, populated: [file_preview_text, file_not_rendered, media_file_picture]}
    was_why: "the sheet draws a failed open and bytes that do not hash to the digest (file_unreadable) as two tags; both are a read that could not be used, so the model has one error state. A file over the whole-read cap has a tag of its own beside the other refusals, for its size"
  - {id: digest, primitive: FieldRow, of: file, present: opened, was: [file_digest_verified, file_digest_not_sent], was_why: "the sheet drew one tag for a matching digest and another for none sent; the model has one line whose words follow file.digest"}
  - {id: policy, primitive: FieldRow, of: file, present: "opened and file.builtin", was: file_policy_builtin}
  # "A saved copy is the picture without that data.": drawn with Save a copy, only where the bytes carry
  # data after the picture's end marker that is no camera's own (CIRISClient#474).
  - {id: picture_only, primitive: FieldRow, of: file, present: "opened and file.extra"}
  - {id: add_status, primitive: CardShell, present: "on_screen and (add_result != none or add != idle or stopped_late)", was: files_add_status}
  # The progress of the write in flight: drawn only while it is pending (L3).
  - {id: uploading, primitive: FieldRow, of: add, present: "on_screen and add = pending"}
  # "Sent of total": this device's own count of the bytes it has sent, drawn as sent (L3).
  - {id: sent, primitive: Metric, of: add, count: sent, present: "on_screen and add = pending", shown: "on_screen and add = pending"}
  - id: written
    primitive: FieldRow
    present: "on_screen and add = done and add_result = none"
    was: [txt_files_add_other_devices]
    was_why: "the add's answer can carry `bytes_in_row: false`; the card then adds the line 'This file may not open on other devices yet.' under 'Added' (§3.2). The model keeps one written line and does not say which answer carries it"
  # 0.5 only: the answer may say the file reached nobody (`crossed` false, the local tier).
  # Which answer says so is not modelled; that a 0.6 node never draws it is.
  - {id: written_nobody, primitive: FieldRow, present: "on_screen and add = done and add_result = none and edition = ok and not edition.two"}
  - {id: add_refusal, primitive: FieldRow, present: "on_screen and add_result != none"}
  # A Stop that came too late: the whole file had been sent, and the node may have kept it (AddState.StoppedRemains).
  - {id: add_stopped, primitive: FieldRow, present: "on_screen and stopped_late"}
```

```yaml csd:acts
acts:
  - {id: refresh, present: on_screen, effect: [{ask: households}, {ask: drive}, {drop: [meta, holders]}, {ask: edition}]}
  # The retry a failed listing is drawn with, inside its error state.
  - {id: list_retry, present: "on_screen and has_room and drive = failed", effect: [{ask: drive}, {drop: [meta, holders]}]}
  - id: add
    present: "circle = self"
    effect:
      - set: {add_result: none, whole_sent: false}
      - issue: add
        on_ok: [{ask: drive}, {drop: [meta, holders]}]   # the screen re-reads the list after an add (FilesViewModel.addStream: refresh)
        on_refused: [{set: {add_result: refused}}]
        on_fail: [{set: {add_result: failed}}, {ask: drive}, {drop: [meta, holders]}]
  - id: add_household
    present: can_add_household
    was: btn_files_add
    effect:
      - set: {add_result: none, whole_sent: false}
      - issue: add
        on_ok: [{ask: drive}, {drop: [meta, holders]}]   # the screen re-reads the list after an add (FilesViewModel.addStream: refresh)
        on_refused: [{set: {add_result: refused}}]
        on_fail: [{set: {add_result: failed}}, {ask: drive}, {drop: [meta, holders]}]
  # Stands for the chat's Attach opening this panel in picker mode (CSD-091). No such control is drawn here.
  - {id: picker_open, present: "on_screen and not picker", effect: [{set: {picker: true}}]}
  # The chooser always opens first (FilesScreen `choosingRoomFor`), for one group too.
  - {id: add_room_choose, present: can_add_room, effect: [{set: {choosing: true}}], was: btn_files_add}
  - id: pick_room
    per: room
    present: "can_add_room and choosing"
    was: "btn_files_room_$roomId"
    effect:
      - set: {choosing: false}
      - set: {add_result: none, whole_sent: false}
      - issue: add
        on_ok: [{ask: drive}, {drop: [meta, holders]}]   # the screen re-reads the list after an add (FilesViewModel.addStream: refresh)
        on_refused: [{set: {add_result: refused}}]
        on_fail: [{set: {add_result: failed}}, {ask: drive}, {drop: [meta, holders]}]
  # The upload's own progress reaching the file's length. Not a control, and nothing draws it.
  - {id: last_byte, present: "on_screen and add = pending and not whole_sent", effect: [{set: {whole_sent: true}}]}
  # The Stop of the write in flight: present only while it is pending, one step (L13). The list is read again
  # (FilesViewModel.cancelAdd: refresh).
  - {id: add_cancel, present: "on_screen and add = pending", effect: [{drop: [add]}, {ask: drive}, {drop: [meta, holders]}]}
  - {id: add_status_close, present: "on_screen and (add_result != none or add in [done, failed] or stopped_late)", effect: [{drop: [add]}, {set: {add_result: none, whole_sent: false}}]}
  - {id: blocked_show, per: file, present: has_rows, effect: [], was: "btn_files_blocked_show.$attestationId"}
  - {id: open, per: file, present: has_rows, effect: [{ask: file}], was: "files_row_$attestationId"}
  - {id: check_again, present: "file = ok and file.outcome = waiting", effect: [{ask: file}], was: btn_file_check_again}
  - {id: close, present: "file != idle", effect: [{drop: [file]}], was: btn_file_close}
  - {id: receipt, per: file, present: has_rows, effect: [{set: {receipt_open: true}}, {ask: meta}, {ask: holders}]}
  - {id: receipt_close, present: "has_rows and receipt_open", effect: [{set: {receipt_open: false}}, {drop: [meta, holders]}]}
  # The retry a failed details read is drawn with.
  - {id: details_retry, present: "has_rows and receipt_open and meta = failed", effect: [{ask: meta}]}
  # The retry a failed "Where the bytes are" read is drawn with.
  - {id: holders_retry, present: "has_rows and receipt_open and holders = failed", effect: [{ask: holders}]}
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
  # DELETE /v1/files/{id}?cohort&room_id, author only. Confirmed: it removes the bytes as
  # withdraw_effect.file says (0.6: bytes_removed_except_signer). Confirmed on
  # every node until a confirm can depend on withdraw_effect.file (after the cut): the boolean
  # stands and never under-states. The pinned cell reads false. 0.6: pending (CIRISServer).
  withdraw:      {sends: [], row: {family: "file:{version}", verb: withdraw, scope: self}, confirm: true}
acts:
  - {id: withdraw, per: file, present: "has_rows and receipt_open", effect: [{open: withdraw_sheet}]}
  - {id: act_result_close, present: "withdraw_result != none", effect: [{set: {withdraw_result: none}}], was: btn_file_act_result_close}
view:
  - {id: withdraw_result, primitive: FieldRow, present: "withdraw_result != none", was: dialog_file_act_result}
  # What the sheet says before the press: what withdraw_effect.file says of the contents, and what is left alone.
  - {id: withdraw_contents, primitive: FieldRow, present: withdraw_sheet}
  # Of one's own ("Just me"): it stands in Notes to self too, and goes from both.
  - {id: remove_both, primitive: FieldRow, present: withdraw_sheet}
  - {id: withdraw_own_copy, primitive: FieldRow, present: withdraw_sheet}
  - id: withdraw_sheet
    primitive: ConfirmSheet
    while: "has_rows and receipt_open"
    was: dialog_file_withdraw
    confirm:
      - set: {receipt_open: false}
      - drop: [meta, holders]
      - issue: withdraw
        on_ok: [{set: {withdraw_result: answered}}, {ask: drive}, {drop: [meta, holders]}]
        on_refused: [{set: {withdraw_result: refused}}]
        on_fail: [{set: {withdraw_result: failed}}, {ask: drive}, {drop: [meta, holders]}]
```

**Old tags.** They are under `was:`, and the table says which derived tag stands for each.
The receipt's (`btn_receipt_<id>`, `sheet_receipt`, `btn_receipt_close`) are drawn by the
shared `ItemRow.kt` and `ReceiptSheet.kt`, which `kotlin:` does not name, so they are
listed here only.
Nothing is renamed with this card. The root of each state block is drawn under its derived
name beside these, with the state's name as its text.

| today | derived |
|---|---|
| `files_loading` / `files_error` / `files_empty` / `files_list` | `state_files_list`, value `loading` / `error` (or `refused`) / `empty` / `populated`. A 404 with no reason id is `error`: a read that failed, with `btn_files_list_retry` |
| `files_no_household`, `files_households_*`, `files_household` | `state_files_household`, value `empty` / `error` / `refused` / `populated` |
| `files_row_<id>` | `row_files_file_row.<id>`, with `txt_files_bytes.<id>` for its third line |
| `btn_files_add`, `btn_files_refresh` | the same names; in a household or a room the add is `btn_files_add_household` / `btn_files_add_room`, one step |
| `files_add_status` | `card_files_add_status`; the add pressed last has the plain tags, and one pressed before it and still drawn has its own number behind them (`files_add_status.<n>`, `btn_files_add_cancel.<n>`). With `txt_files_uploading` and its count `stat_files_sent`, `txt_files_written`, `txt_files_written_nobody`, `txt_files_add_refusal` (all drawn), and `txt_files_add_stopped` for a Stop that came too late |
| `sheet_file`, `file_opening` / `file_not_opened` / `file_unreadable` / `state_files_file__refused` / `file_too_large` / `file_awaiting_key` | `state_files_file`, value `loading` / `error` / `error` / `refused` / `refused` / `waiting` |
| `file_digest_verified` / `file_digest_not_sent`, `btn_file_check_again`, `btn_file_close` | `txt_files_digest`, `btn_files_check_again`, `btn_files_close` |
| `btn_receipt_<id>`, `sheet_receipt`, `btn_receipt_close` | `btn_files_receipt.<id>`, `receipt_files_receipt.<id>`, `btn_files_receipt_close` |
| `btn_file_act_withdraw_<id>` | `btn_files_withdraw.<id>`, which opens the confirm (`dialog_file_withdraw`, under `was:` in the draft above). What it says of the contents is `txt_files_withdraw_contents`, and that a copy outside this app stays is `txt_files_withdraw_own_copy` |

## 3. Contracts (who)

**The contract a node serves today is §3.1 and §3.2.** 0.5 is retired (2026-12-05):
every node is edition 2, and the table directly below describes routes as 0.5 served
them. It stays until the card's next pass removes it; where it and §3.1 or §3.2
disagree, they win.

Sources of the table below: CIRISServer `v0.5.217` and `v0.5.218`, `src/drive.rs` and
`src/media_gate.rs`. Every drive route is the node's and every call goes to the
node URL (`ClientDrive`, read at call time; never `$baseUrl`): an agent older
than 2.12.1 does not forward them, and the node URL works on every agent
version. Rows marked "not called" are live on the node and not wired here.

| value | endpoint | owner | state |
|---|---|---|---|
| the listing: self; ONE family room (the community page asks each group for its own since client 0.8, §2) | `GET /v1/drive?cohort&room_id&limit&after` | CIRISServer `src/drive.rs:3006` (handler `:1656`) on v0.5.217, `:3912` (handler `:2155`) on v0.5.218 — the same contract: no `cohort` = the whole drive (every room persist admits the caller to, CIRISServer#628); `family`/`community` REQUIRE `room_id` (`room_for`, 400 `drive.family_id_required` / `drive.community_id_required`, `:379`/`:388` and `:433`/`:440`); `limit` is one budget across all rooms, self first, continued by `resume` → `after`; owner session only | called — `viewmodels/FilesViewModel.kt:134` (self: `cohort=self`), `:135` (family: `cohort=family&room_id=<household>`), `:164` (community: no cohort, every page — `cohort=community` without a room is the 400 above). A `room_id` without `family`/`community` would be dropped by the node silently, so `CIRISApiClient.readDrive` refuses it before sending |
| one file's bytes, with the plaintext digest | `GET /v1/files/{id}?cohort&room_id` | CIRISServer `src/drive.rs:3011` (handler `:2052`; `content_digest` `:2088-2089`; `Repr-Digest` on a raw read `:2136`) on v0.5.217, `:3916` (handler `:2814`) on v0.5.218. `FileQuery` (`room_from_query`): `cohort` defaults to `self` (`Cohort::parse`, `None \| Some("self")`), `room_id` is the family id or community room and is required for those; a row asked in the wrong room is 404 `drive.not_in_room`. 409 `drive.not_fetched`, 403 `drive.not_granted` are answers, not failures | called — `viewmodels/FilesViewModel.kt:205` with the ROW's own `cohort` and `room_id` as the listing named them (`CIRISApiClient.fileQuery`: `cohort` always, `room_id` unless `self`). `?room_id=` alone is asked in the self room and answered `404 drive.not_in_room`; `DriveWireTest` pins the query per cohort on both versions. The digest is checked before render |
| add a file | `POST /v1/files` | CIRISServer `src/drive.rs:3005` (handler `:1551`); refuses over `WHOLE_READ_CAP` as `drive.too_large` (`:728`); since 0.5.217 the write gate requires an RFC 6838 type whose leading bytes agree (`drive.bad_media_type` 400, `drive.format_mismatch` 415) and a filename cleaned per RFC 6266 §4.3 (`drive.bad_filename`), CIRISServer#642 | called — `viewmodels/FilesViewModel.kt:204`; the size gate runs here first, with the node's cap, and the type declared is the SNIFFED one (`FilesViewModel.typeToDeclare`): a picker that reports no type never makes the node refuse a real PNG as `octet-stream` |
| the node's render policy | `GET /v1/media/policy` | CIRISServer `src/drive.rs:3009` (handler `:2978`, body `src/media_gate.rs:294`; `inline_max_bytes` `:323`, `whole_read_max_bytes` `:324`, `renditions: false` `:325`); public, CIRISServer#643 | called — `viewmodels/FilesViewModel.kt:156`, once per model; narrows `MediaPolicy.RECOMMENDED` |
| the households, for which room the `family` cohort lists, and whether the cohort switch offers Family | `GET /v1/families` | CIRISServer `src/family_api.rs` (CSD-100 §3) | called — `viewmodels/HouseholdsViewModel.kt`, the shared household model; Family is a choice of `opt_files_cohort` only once it answered with a household (CIRISClient#547) |
| the person's community rooms, for whether the cohort switch offers Communities | `GET /v1/communities` | CIRISServer (CSD-103 §3) | called — `viewmodels/CommunitiesViewModel.kt` (`listCommunities`), the shared rooms models of both tiers, asked when Files opens if not yet asked; Communities is a choice only once a tier answered with a room that is not a two-person chat (CIRISClient#547, CSD-149 gap `files-one-list`) |
| the contacts the household model names people from | `GET /v1/contacts` | the api base (CSD-005, CSD-100 §3) | called — `api/HouseholdsApi.kt:85`, by the shared household model; Files reads nothing from it |
| this owner's key, so the roster can say "you" | `GET /v1/setup/owned-nodes` | CIRISServer (CSD-100 §3) | called — `api/HouseholdsApi.kt:86`, by the shared household model |
| which of the person's devices the file is on | `GET /v1/files/{id}/custody?cohort&room_id` | CIRISServer v0.5.218 `src/drive.rs:3921` (handler `:2548`, the same `FileQuery`); 0.5.217 answers a bare 404 | called twice: when a receipt opens, for its "Where the bytes are" row (`FilesViewModel.openDetails`, §3.3), and from the receipt's **Where is this file** act (`btn_receipt_act_where_<id>`), with the same `fileQuery`; the card is CSD-107's |
| everything about a file except its bytes, **including `content_digest`** | `GET /v1/files/{id}/meta` | CIRISServer `src/drive.rs:3017` (handler `:1872`; digest `:1917-1921`, `:1951-1952`; costs a whole read, so it is computed here and on open, never per listed row) | live, **not called** — the card opens the bytes to learn what a meta read would say |
| replace a file's bytes | `PUT /v1/files/{id}` | CIRISServer `src/drive.rs:3013` (handler `:2186`) — publishes the new row THEN withdraws the old | live, **not called** |
| fetch content from a named peer by SHA-256 | `POST /v1/federation/content/{content_id}` | CIRISServer `src/federation_surface.rs:699`, owner-gated | live — called from the network hub's Content tile (`NetworkContentViewModel`, CSD-051 §3), not from Files. CIRISServer#651's "fetch" half; the directory half is the filed gap. **0.6: not mounted** (CIRISServer 0.7.5: `src/compose.rs:1587-1592`, "not mounted in 0.6"; `federation_surface.rs` drops `fetch_content` from the advertised capabilities), and CIRISAgent 3.0.13 serves no `/v1/federation`, so a with-AI node 404s too. 0.6: pending (CIRISServer). The Content tile still offers the fetch on edition 2 |
| a digest signed into the row; the listing's descriptor (digest, size, renditions, placeholder) | `GET /v1/drive` rows | CIRISEdge `blocked_by: CIRISEdge#638` (`src/drive.rs:170-172`) | not drawn; the opened file is verified without it |
| renditions (display / thumb / poster) | the ingest pipeline; `derived_from` index (V149) | CIRISServer `blocked_by: CIRISServer#614`; the node says so itself (`renditions: false`) | Tier A media waits on it, and the sheet says so |
| a file above the whole-read cap (0.5.218) | `GET /v1/files/{id}` → 413 `drive.too_large_for_whole_read` (above `WHOLE_READ_CAP`, 64 MiB) | CIRISServer (`src/drive.rs::too_large_for_whole_read`) | **0.5.218, rendered** as a named state, not an error: `OpenState.TooLarge` → `file_too_large`, "This file is too large to open on this device yet." The bytes are there and open for this viewer; the client reads files whole and has no streaming read (`?raw=1`, which the server serves with `Range`) — not built here. Pinned: `FilesViewModelTest.aFileAboveTheWholeReadCapIsNamedTooLargeNotAFailure` |
| a file whose key has not arrived (0.5.220) | `GET /v1/drive` row `bytes: "awaiting_key"`; `GET /v1/files/{id}` → 409 `drive.awaiting_key` | CIRISServer `src/drive.rs` (`BYTE_STATES`, `blob_state`: persist `ChunkKeyNotYetGranted`, edge `UnopenedReason::AwaitingKey`; `refuse_state`) | **rendered** as a named wait, not an error: the row's line "Waiting for this file's key"; the sheet `file_awaiting_key`, "Waiting for this file's key" + "Its bytes are on this device, but the key that opens them hasn't arrived yet. It comes on its own; nothing is wrong.", with `btn_file_check_again` re-opening the file. Pinned: `FilesViewModelTest.aFileWhoseKeyHasNotArrivedIsAWaitingStateAndCheckAgainOpensIt`, `DriveWireTest.aKeyNotYetHereComesBackAsTheAwaitingKeyIdNotABare409` |
| rename a file you wrote | `POST /v1/files/{id}/rename {filename}` | CIRISServer `src/drive.rs` `rename_file` | 0.5 only, and 0.5 is retired. Every node now answers 501 (§3.2); the client has no call and no control for it |
| move (or copy) a file you wrote ("going out asks": this call IS the ask) | `POST /v1/files/{id}/move {cohort, room_id?, keep_source}` | CIRISServer `move_file` | 0.5 only, and 0.5 is retired. Every node now answers 501 (§3.2); the client has no call and no control for it |
| withdraw a file you wrote | `DELETE /v1/files/{id}?cohort&room_id` | CIRISServer `withdraw_file` | **live**, called. Author only; persist then refuses every read of the bytes (CC 2.3) and holders drop it on their next pass. The confirm (`dialog_file_withdraw`) says that the others in the room no longer see it, what happens to the file's contents, and that a copy outside this app stays (§2.1) |
| what a withdraw does with the file's contents | `GET /v1/chat/{room}/messages`, the answer's `withdraw_effect.file` | CIRISServer v0.7.8 `src/communities.rs`: `withdraw_effect` (`:1604`). The file routes don't carry it | called — `api/DriveApi.kt` `readWithdrawEffect`, when the confirm opens, never by a listing. The sentence said for each answer: §2.1 |
| a moderator's takedown of a FILE by legal basis | none yet | CIRISPersist · CIRISServer | **blocked_by CIRISPersist#1160** (persist's signer check cannot authorize a fed-ID moderator); drawn as the unavailable `btn_file_act_takedown_{id}` with that reason |
| report a file to the room's moderators | none yet | CIRISServer | **blocked_by CIRISServer#665**; drawn as the unavailable `btn_file_act_report_{id}` before edition 2, and not at all on edition 2, which answers it with 501 (`moderation.report_not_served`) and has no feature word for it (CSD-128 is the protected reporter channel) |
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
keeps every row of §3. Observed on a real 0.6 node, 2026-12-02. As of 2026-12-02
the client does the first seven rows: `ClientDrive` (`api/DriveApi.kt`) reads the
node's edition at each call and, on edition 2, calls the 0.6 routes and maps their
answers onto the models the screen already reads (`models/drive/DriveV62.kt`), so
the view models do not branch. Each row says how. Anything else the client does not
do is a code gap in §6.

| value | 0.6 |
|---|---|
| the listing, `GET /v1/drive` | there is no drive object. The answer is `{self_rooms, files, total}`, and a file is a `file:v1` row in a room. The client reads it so (`readDriveV62`). A room's files are read with `GET /v1/chat/{room}/files` (`listRoomFilesV62`), and only its live rows are listed. 0.6 pages nothing, so asking for a next page answers an empty one without a request |
| one file, `GET /v1/files/{id}` | `name`, `format`, `size`, `sha256` and `data_base64`. The digest to check is `sha256`. The client reads it so (`readFileV62`, `V62FileBytes.toOpened`) |
| add to Just me, `POST /v1/files` with no `community_id` | founds the self room on the first write. The client sends it so: a Just me add names no room (`writeRoomFileV62` with no room), body `{name, format, data_base64}` |
| add to a room | `POST /v1/chat/{room}/files`, same body. The client sends it so (`writeRoomFileV62`) |
| which files open on other devices (the server's freeze commit; additive, absent on an older node) | `bytes_in_row: true\|false` on the answer of `POST /v1/chat/{room}/files`, on every row of `GET /v1/chat/{room}/files` and `GET /v1/drive`, on `GET /v1/files/{id}/meta` and on a message's `file`: true means the bytes travel with the row and open on every device that has the row. `files_cross_devices_max_bytes` on `GET /v1/media/policy`: a number while only such files are known to cross, null once larger files do. The client draws "This file may not open on other devices yet." on a file exactly when its `bytes_in_row` is false and the policy's member is a number (`mayNotOpenOnOtherDevices`); either member absent, or a null limit, draws nothing. The number is never compared and never shown. Drawn under the file's row in Files and in a room's files panel (`txt_files_other_devices.<id>`) and under the add's result (`txt_files_add_other_devices`). Read from the server's statement of the contract, not from a wheel and not observed. Not drawn on a chat message's file card yet (parsed on `ChatInlineFile`; CSD-091's screen) |
| a file over 1 MB | 413 `files_chunked_not_served`. The node's limit is on stored bytes (1 MiB), so a file of up to 1 MB is sent; the sentence is "Files over 1 MB can't be sent yet." (was "Files larger than 1 MB can't be sent yet."). Interim: CIRISServer#896 removes it. The bundle has the string under that id. The Files screen picks every file as a stream, so on edition 2 the client reads the file whole and sends one write; a file over the cap is refused on the device with the same id before anything is sent (`ClientDrive.writeFileStreamed`) |
| where a write lands | there is no local tier, so a write is never "only on this device". The client maps a 201 to a write that crossed (`V62FileWritten.toWritten`), so the add line says "Added" and claims no reach |
| notes, `GET /v1/notes` | `{self_rooms, notes}`, each note in the message shape (CSD-008). The client reads it so: an answer that has `self_rooms` is decoded as `V62Notes` (`readNotes`) |
| a body and a file in one message | server bug CIRISServer#922: the body is lost. Open, owner CIRISServer |
| custody, `GET /v1/files/{id}/custody` | served, in its own 0.6 shape (CSD-107 §3.1). Asked when a receipt opens too, for "Where the bytes are" (§3.3) |
| withdraw, `DELETE /v1/files/{id}` | served: no request body and no query is read; the row is found in any room the person is in and its author's withdraw is written. Answers `{withdrawn, status_attestation_id}`. Refusals: the owner gate's 401 and 403; 403 `community.delegate_may_not_author`; 403 `community.author_signer_unavailable`; 404 `files.not_found` (an id no room holds, or a row that is not a file); 403 `files.not_yours`; 404 `chat.message_not_found`; 403 `chat.not_the_author`; 502 `chat.write_failed`; 503 `chat.store_unavailable`. A 502 or 503, or no answer, is "not known" and the list is read again. The `chat.*` sentences in en.json are about messages and chats; a file has its own words (`FILE_REFUSAL_WORDS`). The client sends it as on 0.5 (`fileAct`, with a `cohort` query the node ignores), so the call works; it is confirmed (owner's ruling, §2.1) |
| the file's row without its bytes, `GET /v1/files/{id}/meta` | served: `{attestation_id, community_id, author, name, format, size, sha256, digest, status, unopened_reason, asserted_at}`, the same member set as a row of the listing. Called when a receipt opens (§3.2) |
| rename, move, replace: `POST /v1/files/{id}/rename`, `POST /v1/files/{id}/move`, `PUT /v1/files/{id}` | answer 501 `files.revision_awaits_persist` ("Renaming, moving or replacing a file isn't available yet."). The sentence is in en.json. The receipt says so in one line and calls nothing (§3.2) |
| the bytes, refusals of `GET /v1/files/{id}` | 404 `files.not_found`; 409 `files.bytes_not_held` (the row did not open); 410 `files.withdrawn`; 404 `files.bytes_not_held` (this node holds no blob at the row's digest); 409 `files.key_not_held` (a private room's key for the file has not arrived: a named wait with Check again, like 0.5's `drive.awaiting_key`); 500 `files.digest_mismatch`; 503 `files.blob_plane_failed`; 409 with the wait token as the id (from 0.6.4, `files.chunks_pending` and `blob_no_candidate_holder` while a large file's parts arrive: the named wait, worded for parts); 404 `files.not_found` also for a row that is not a file |
| a write's refusals, `POST /v1/files` | 400 `files.empty`; 413 `files_chunked_not_served`; 400 for a body that is not `{community_id?, name, format?, data_base64}` or whose base64 is bad; 500 `files.bytes_not_kept` and 503 `files.blob_plane_failed`, both AFTER the row is admitted, so the file may stand in the room; the writer's 403s (`community.delegate_may_not_author`, `community.author_signer_unavailable`); the room refusals of chat (a non-member of `community_id`). A 5xx or no answer is "not known" and the list is read again |
| the listing's refusal | 403 `drive.delegated_session` ("A delegated sign-in can't open the drive or notes.") |
| media policy, the moderation acts on a file | `GET /v1/media/policy` is served on `v0.6.13` (`src/drive.rs` `router`, merged in `src/compose.rs`; in the wheel's `routes.tsv`; read from source, not observed), with `room_file_max_bytes` and `renditions: false`. This row used to say the route answers a bare 404 on 0.6; on a node where it does, the client shows the built-in table (`file_policy_builtin`). The moderation routes are CSD-065's and CSD-091's |
| a rendition (the safe copy a picture is drawn from) | **0.6: pending (CIRISServer).** No route serves one on `v0.6.13`: `src/media_render.rs` (decode, re-encode, thumbnail, in memory-safe Rust) is compiled in and has no caller (`src/lib.rs`: "not wired to a route yet"), and the policy says `renditions: false`. The 0.5.255 line served `GET /v1/files/{id}/rendition?size=display\|thumb\|info`, made by the READER's own node on the first GET with no pending state; this client never called it. So no picture is drawn on any platform (open question 13) |

### 3.2 File management, route by route (CIRISServer e06b8e71)

Read from the server source at e06b8e71 (`src/communities.rs`, `src/rooms.rs`) and the
wheel's `routes.tsv`; not observed on a node. A refusal is `{error: <English>,
reason_id: <id>}`. **Who may call.** A read: the owner's session, or a delegate granted
`chat_read` (403 `community.delegation_denied`). A write: the owner's own session, never
a delegate (403 `community.delegate_may_not_author`), with the person's signer openable
on this node (403 `community.author_signer_unavailable`). Before either, the owner gate:
401 `auth.owner_gate.missing_bearer`, 401 `auth.owner_gate.invalid_session`, 403
`auth.owner_gate.not_owner`, 403 `auth.owner_gate.node_unowned`, 503
`auth.owner_gate.no_self_identity`, 503 `auth.owner_gate.store_unavailable`.

| route | body | answers | refusals beyond the gate | client |
|---|---|---|---|---|
| `GET /v1/files/{attestation_id}/meta` | none | 200 `{attestation_id, community_id, author, name, format, size, sha256, digest, status, unopened_reason, asserted_at}`. The id may be the row or the first row of its chain; found in any room the person is in | 404 `files.not_found` (no room of theirs holds it, or the row is not a file); 503 `chat.store_unavailable`; 503 `chat.room_keys_unavailable` | called when a receipt opens, `FilesViewModel.openDetails` (`readFileMeta`); the receipt draws status, size, type, `sha256` and the date, and says "not sent" for a member the node left out |
| `DELETE /v1/files/{attestation_id}` | none; no query is read | 200 `{withdrawn: <row>, status_attestation_id}`. The author's withdraw; the bytes are then removed as `withdraw_effect.file` says | 404 `files.not_found`; 403 `files.not_yours`; 404 `chat.message_not_found`; 403 `chat.not_the_author`; 404 `community.not_found`; 502 `chat.write_failed`; 503 `chat.store_unavailable`. A 502, a 503 or no answer is not known, and the list is read again | called (`withdrawFile`), behind the confirm |
| `PUT /v1/files/{attestation_id}` (replace) | any | **501 `files.revision_awaits_persist`**, always, before the gate and the body are read | none other | **0.6: pending (CIRISServer, persist).** Not called, and not to be |
| `POST /v1/files/{attestation_id}/rename` | any | **501 `files.revision_awaits_persist`**, always | none other | **0.6: pending (CIRISServer, persist).** Not called, and not to be |
| `POST /v1/files/{attestation_id}/move` | any | **501 `files.revision_awaits_persist`**, always | none other | **0.6: pending (CIRISServer, persist).** Not called, and not to be |
| `GET /v1/chat/{community_id}/files/{attestation_id}` | none | 200 `{attestation_id, community_id, name, format, size, sha256, data_base64}`: the bytes of a file row of that room | 404 `community.not_found` (not a member of that room); 404 `files.not_found`; 409 `files.bytes_not_held`; 410 `files.withdrawn`; and the byte refusals of the row above in §3.1 | not called, and not needed: `GET /v1/files/{id}` finds the row's room and answers through this same handler (`read_file_by_row` calls `download_file`), so the body and the refusals are the same |

The server's own comment gives the reason for the three 501s: a `file:v1` row names its
file once, and persist 62's room content has no rename or replace form for a file row.
Whether and when it gets one is the server's and persist's to say (open question 11).

The rows after the withdraw in §3.1 were read from the server source at eb88049b and not observed on a node. English for every id above is in en.json.

### 3.3 The receipt, fact by fact (CIRISServer v0.7.1)

Read from the server's source at tag `v0.7.1` (`src/communities.rs`). A file row is
what `file_json` writes, on all three reads that serve one (`GET /v1/drive`,
`GET /v1/chat/{room}/files`, `GET /v1/files/{id}/meta`): `attestation_id`,
`community_id`, `author`, `name`, `format`, `size`, `sha256`, `digest`, `status`,
`unopened_reason`, `asserted_at`, and `bytes_in_row` where the row is held. The
receipt's template is CSD-006's: a fact is sent, fixed by the rule, or said to be not
provided, and never blank: in words above, as it came under "For support" (CSD-006 §2).

| receipt row | where it comes from | 0.7.1 | the receipt draws |
|---|---|---|---|
| Who it is about (`receipt_subject`) | `subject_key_ids` on the file row | not sent. `message_json` sends it for a message; `file_json` has no such member | nothing; named as not provided. Waits on CIRISServer#1026 (gap `receipt-subject-not-served`) |
| Who sent it (`receipt_attester`) | `author` on the file row | sent. In a private room it is the author's room key, not the person: `author_person` and `author_name` are on messages only | "You", the name this device knows, or "Someone you haven't named yet"; the key under "For support". A row with no `author` says that it is missing and has to be there |
| Shared with (`receipt_scope`) | `cohort_scope` on the file row | not sent | the cohort of the read the row was listed from (`self` from `GET /v1/drive`, the room's from `GET /v1/chat/{room}/files`), drawn as if sent (gap `receipt-scope-from-route`, CIRISServer#1026) |
| What it is (`receipt_dimension`) | the row's dimension | not sent as a member, and fixed by the route: all three reads serve only rows whose dimension is the server's `FILE_DIMENSION`, `file:v1` (`files`, `read_drive`, `find_file`) | "File"; under "For support" `file:v1`, with "Fixed by the rule for this kind of record (CC 3.1.3.4), so it was not sent." (`Fact.ByRule`, CSD-006 §3). On a 0.5 listing nothing fixes it: named as not provided |
| The rule it follows | the consent scope the row was placed under | not sent on any row, a message's included | nothing; named as not provided. Waits on CIRISServer#1026 (gap `receipt-rule-not-served`) |
| Where it is kept (`state_files_holders`) | `GET /v1/files/{id}/custody`: `devices[]` and `copies_here` (CSD-107 §3.1) | served. `devices` is empty for every file until something files a `custody:ack:v1` on a write (CIRISPersist#1286) | read when the receipt opens. "No device has said it holds this file yet." only for a `devices` list the node sent empty; otherwise "Devices that said they hold it: N" (N is `copies_here` as sent); and with no count, "This was not provided.". A `devices` left out, or sent as something that is not a list of report rows, says nothing about reports and is never read as an empty list. Never "no copies": a device that has not reported is unknown. On 0.5, the custody card's own summary |
| Size, Fingerprint (the details) | `size`, `sha256` on the row | null for a file in a private room: CIRISServer#1014 | the size among the details, the fingerprint (`sha256`) under "For support"; one that was not sent is named there |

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
  visible: [sheet_receipt, txt_receipt_title, receipt_attester, receipt_dimension, txt_receipt_support, btn_receipt_close]
  text: {txt_receipt_support: "file:v1", txt_receipt_not_provided: "subject_key_ids, consent:scope"}
```

On a 0.6 node. The receipt then reads the file's details: `state_files_details__loading`, then
`state_files_details__populated` (or `__error` with `btn_files_details_retry`, or
`__refused`), and who holds its bytes: `state_files_holders__loading`, then
`state_files_holders__populated` (or `__error` with `btn_files_holders_retry`, or
`__refused`). It carries `txt_files_revision_unavailable.<id>`. There is no
`btn_file_act_rename_<id>` and no `btn_file_act_move_<id>`. These steps are not in
the flow file yet, and have not run on a node.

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

**The receipt's details and the removed acts (2026-12-05): built, unit-tested, not
run.** `FilesViewModelTest` pins the details read (loading, shown, refused by id with
no retry, failed with a retry that asks again, and that an answer for a receipt that
has closed or moved on is not drawn); `DriveV62Test` pins the `/meta` row's members;
`DriveWireTest` pins that the call goes to the node. Rename and Move are gone from the
receipt, the view model and the API. None of it has been compiled by its author or run
on a node, on any platform.

**The receipt's facts and its holders row (2026-12-17): built, unit-tested, not
run on a node.** What 0.7.1 serves is read from its source at the tag (§3.3), not
observed. `FileReceiptTest` reads a
`GET /v1/drive` row as 0.7.1 writes it and pins each fact (the dimension fixed by the
rule, a row with no author, the two facts no node sends); it fails on the code before
the change ("expected ByRule(file:v1, CC 3.1.3.4) but was NotSent").
`FilesViewModelTest` pins the holders read (asked with the row's own cohort and room
when a receipt opens, loading, shown, refused by id with no retry, failed with a retry,
an answer for a closed receipt or for an earlier opening of the same file not drawn, a
details retry asking the details only), and `FileCustodyTest` the line it draws,
including that a `devices` member the node did not send is never read as "no reports".
The draft flow asserts the receipt's rows on a node that has a file; no step can add
one (the flow language's `attach:` feeds the chat paperclip only), so it stays a draft.

**Data after a picture's end marker (2026-12-14, CIRISClient#474): built,
unit-tested, not run on a device.** `ReceivedImageFixtures` builds real bytes in the
test: a whole baseline JPEG and a whole PNG (both decode in an ordinary viewer), a
Samsung SEF trailer, an MPF second picture, an archive, a page, loose bytes.
`CameraPhotoTest` calls only `decide` and `saveAllowed`, so it runs against the
older rule too, where its two Samsung cases fail ("expected
AwaitingNodeRendition(image/jpeg) but was Polyglot(image/jpeg)"). `ReceivedImageSaveTest`
pins each case's decision and what Save a copy writes, the trailers that are not
whole, and what stays refused. Not verified: a file from a real Samsung camera
(the layout is from ExifTool's reader), and the sheet itself on any device.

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
serve it yet (413 `files_chunked_not_served`, §3.1). On edition 2 the client does
not send one: `writeFileStreamed` refuses a file over the cap on the device with
that id. On a 0.5.x node it still sends in chunks.

Every place the code does not do what this card says. Each entry is checked
against the tree by `packaging/check_csd_code_gaps.py`, and is deleted in the
commit that closes it.

```yaml csd:code_gaps
- id: receipt-subject-not-served
  card: 'the receipt says who a file is about, from the row''s subject_key_ids (CSD-006; section 3.3)'
  code: 'no node sends subject_key_ids on a file row (v0.7.1 file_json has no such member), so fileReceipt names it as not provided and guesses nobody. 0.6: pending (CIRISServer)'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/files/FilesScreen.kt
  open_while: 'subject = Fact\.NotSent,'
  blocked_on: 'CIRISServer#1026'
- id: receipt-rule-not-served
  card: 'the receipt says the rule a file follows, from the consent scope its row was placed under (CSD-006; section 3.3)'
  code: 'no node sends a consent scope on a file row, so fileReceipt names it as not provided. 0.6: pending (CIRISServer)'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/files/FilesScreen.kt
  open_while: 'rule = Fact\.NotSent,'
  blocked_on: 'CIRISServer#1026'
- id: receipt-scope-from-route
  card: 'who can see a file is the row''s own cohort_scope, off the wire (section 3.3)'
  code: 'a 0.6 file row carries no cohort_scope, so fileReceipt draws the cohort of the read the row was listed from, as if the node had sent it'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/files/FilesScreen.kt
  open_while: 'scope = Fact\.Wire\(entry\.cohort\)'
  blocked_on: 'CIRISServer#1026'
```

**Open questions.**

10. **Two refusal ids with no English. Closed**: `files.key_not_held` and
    `files.digest_mismatch` have their sentences in en.json. The first is a wait, the
    second a refusal.

11. **Rename, move and replace a file.** Eric's ruling (2026-12-05): file management is
    critical. On the candidate (e06b8e71) the three routes answer 501
    `files.revision_awaits_persist`, so nothing on the client can make them work.
    Asked: which persist release gives a file row a revision form, and what the three
    routes then take and answer. **Answered by CIRISServer, 2026-12-06:** no persist
    release is planned for it. The three controls stay out of the receipt, which says
    in one line that they are not available, and a rename is not to be emulated as an
    upload and a withdraw (a new row is a different file to everyone who holds the old
    one). Still open: when. Who decides: CIRISServer and CIRISPersist.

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
3. **Tags the scan cannot see. Closed**: `check_csd5.py` reads the `FilesTags`
   constants too, and they are named under `was:` (§2.1).
4. **What a body and a file together become on 0.6.** CIRISServer#922: a message
   with a body and a file loses the body. Owner: CIRISServer. It is the chat's
   (CSD-091) to draw, and named here because the file plane is where it lands.
5. **What a withdraw does to the bytes.** On 0.5 the local copy is evicted unless
   another live row binds the same bytes. On 0.6 the node says
   `withdraw_effect.file: bytes_removed_except_signer`: every holder but the signer
   removes them, and the signer's own copy is kept and served to nobody. The withdraw
   stays confirmed (owner's ruling); only the words follow the node (§2.1).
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
   screen draws one line for each: its progress, its Stop, and its outcome, which stays
   until it is closed or Add is pressed again (`FilesViewModel.adds`). What
   the model still cannot see: it keeps one outcome for the write `add`, so once a
   second start is pressed the first one's progress, Stop and outcome are not
   followed (`CSD5.md` §6). Owner: CIRISClient.
12. **Data after a picture's end marker: what the ruling leaves open**
    (CIRISClient#474). The rule in §2 is the owner's ruling of 2026-12-14, so the
    rule itself is closed. Three things are not. (a) *"Shown".* The ruling says a
    picture is always shown, from a decode of the image itself. CC 5.3.2.12 says
    whose decode: "every client renders only bytes the node's safe encoder
    produced", and "Decoders for every Tier-A format MUST be memory-safe". 0.6
    serves no such copy, so the client draws no picture, with or without data
    after the marker. The card does not pick between the
    ruling and CC: it implements what both allow (the data after the marker never
    blocks, and decides only the save) and leaves the decode to open question 13.
    (b) *CC's recommended row.* For JPEG, PNG and GIF it says "reject bytes after
    `IEND` / `FFD9`". This card reads that as "those bytes are never drawn and
    never handed on", and no longer refuses the picture before them. The row can
    also be read as "refuse the file", which is what 0.6.11 did and what made a
    camera's own photo unviewable. The row is recommended, not normative, so the
    card does not wait on the answer; the two should still say the same thing.
    (c) *Canonicalising at the sender.* CC 3.3.13 has the sender canonicalise
    before hashing, which would remove a trailer before the file is sent. No client
    does that (`FSD/MEDIA_EDGE.md` §8), and on 0.6 no node does
    (`media_render::canonicalize` has no caller at `v0.6.13`), so received photos
    carry what the camera wrote, its EXIF and location included. Also stated, not
    asked: the recognised layouts are Samsung SEF and MPF, so a clip appended the
    way Google's motion photos do it is left out of the saved copy, with the
    sentence saying so. Who decides: CIRISConstitution (a, with Eric, and b);
    CIRISServer and CIRISClient (c).
13. **What makes a received picture visible** (CIRISClient#475). No image is drawn
    in 0.6.11 on any platform. The owner's ruling (2026-12-14) is that a picture is
    always shown; CC 5.3.2.12 allows one way to do it, the node's rendition, and
    0.6 serves none. So it could not be shown by the
    client alone without a ruling on how. The options:
    - **A. The node serves the rendition it can already make.** `media_render::render`
      gets a route on the reader's own node (0.5.255 had `GET /v1/files/{id}/rendition`);
      the client fetches it, checks its digest and draws it. Within CC 5.3.2.12 and
      this card. Risk: it waits on a CIRISServer release, and on a phone the decode
      runs in the node on that phone, in its memory and time.
    - **B. The app decodes the verified original itself**, with the platform's
      decoder, inside byte and pixel caps, off the main thread. Ships in the client
      alone. Risk: it is what CC 5.3.2.12 forbids (a stranger's bytes in an
      in-process C decoder, `FSD/MEDIA_EDGE.md` §1), so it needs CC changed.
    - **C. B, only for files the person's own key wrote** (their own photos on
      their own devices). Risk: still the platform's decoder, "own" is the node's
      word about the author, and CC has no such exception.
    - **D. A memory-safe decoder inside the app** (the Rust core through UniFFI,
      `MEDIA_EDGE.md` §4). Within CC. Risk: the largest build, a new native library
      on five platforms.

    For CIRISServer: its session said renditions come from the room's author node
    and asked for the room and file id to tell pending from failed. At `v0.6.13` and
    on `next/0.6.14` there is no rendition route, `media_render` has no caller, and
    the policy says `renditions: false`, so there is no pending or failed answer for
    the client to draw; the 0.5.255 route was the READER's node, made on the first
    GET, with no pending state. Which node makes a rendition on 0.6, the route, and
    what it answers while the copy is not ready are CIRISServer's to state. The
    client will then draw pending apart from failed by the answer's id, and will ask
    with the room and the file id it already holds for every opened file. Who
    decides: Eric and CIRISConstitution (A to D); CIRISServer (the route).
14. **Where the node's check and this card differ** (for CIRISServer; read from
    `v0.6.13` source, not observed). (a) An upload takes any bytes under any declared
    type: no sniff, no declared-equals-sniffed, no filename cleanup. The client
    refuses to show or save a mismatch the node accepted. That is the design (the
    receiver decides), but the sender is told nothing at upload. (b) The node's
    policy says `reject_trailing_after_iend: true` for PNG, nothing for JPEG, and
    enforces neither. This card no longer refuses either and saves the picture
    alone. A node that refused data after `FFD9` at upload would refuse every
    Samsung camera photo. (c) The node does not canonicalise an image at write on
    0.6, so EXIF, GPS and camera trailers travel as the camera wrote them. (d) The
    client declares the sniffed type at upload, and the node does not check it.
    Owner: CIRISServer.
