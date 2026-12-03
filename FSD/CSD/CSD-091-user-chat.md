# CSD-091 — User chat (one room, two people, every message an attestation)

**CSD**: CSD-091 · **Standard**: CSD/3 (`CSD.md`), CSD/5 draft (`CSD5.md`, §2.3, not adopted; §2.3 says what is left) · **Origin**: the Locked Spec, leftovers
**Flow**: `testing/flows/drafts/csd-091-user-chat.yaml` (floor `>=0.5.225`)
**Reads with**: CSD-134 (calls, which this card's header will start), CSD-005 (People, where a pair room starts), CSD-103 (the Chats tab that lists rooms), CSD-006 (the receipt every row carries), CSD-107 (Where is this file, on a row that is a file)

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**Two people talk, and the transcript says what each message IS — who signed it,
who wrote it, who can see it, and whether it still stands.** Serves
**Contextual Integrity**: the room is a two-member community, its messages are
`cohort_scope: community`, and the same `consent:replication:v1` grant that makes
someone a contact (CSD-005) is the edge the message travels on. Take the grant
away and the room still renders and nothing can leave it — which is why
`POST /v1/contacts` and `POST /v1/chat` are one story and the node refuses a chat
with a non-contact by name (`chat.not_a_contact`).

**A chat row is an ordinary CEG object and is drawn as one.** Every message goes
through the same `AttestationCard` + hamburger as every other attestation on this
client, with `AttKind.Message` (`ChatScreen.kt:422`). That is not a style
decision: a message has an `attestation_id`, an attester, an author, a cohort
scope and a folded status, and a bespoke bubble that hid those would be a second,
weaker object model for rows that are already attestations.

**Two axes, both stated, because collapsing them is the lie this surface is
most likely to tell.** The node signed the row; the human wrote it. Reading the
sender off `attesting_key_id` would label every message — yours and theirs —
with the box that carried it (`ChatScreen.kt:400-409`). And an agent is not its
owner: an own-agent row shares an owner with the reader and can carry
`mine = true` for that reason, so labelling it "You" would attribute a machine's
words to a person (`ChatScreen.kt:440-457`, CIRISClient#37).

## 2. Surface (what)

```yaml csd:surface
surface: null                     # NOT a NavSurface
flow_only: true                   # no sidebar row reaches it
screen: UserChat                  # `data class UserChat(...) : Screen()` — CIRISApp.kt:5773
scopes: [agent, family, local_community, global_communities, global_commons]
entry: "two doors. (1) Contacts' `onOpenChat` — People is on every circle, so a PAIR room is started from whichever circle the contact was read in. (2) A circle's Chats tab — `CommunityChatsScreen`, one card per tier in Communities and affiliations, CSD-110 — lists every room the node says you are in, pair rooms included; a pair row opens through its contact, a room of more than two opens BY ID"
exit: "back to WHERE THE ROOM WAS OPENED FROM — `Screen.UserChat.from`, Contacts or the Chats tab (CIRISApp.kt — the back map, the arm's `onBack`, and the shell's legacy map all read it); `screenToSurface` keeps THAT surface lit while the room is open — a chat is a leaf of the surface it was opened from, not a destination beside it. Until this review all three sites hard-coded `Screen.Contacts`, so a room opened from Chats went back to People"
```

**Placement, resolved.** The Locked Spec gives every circle a **Chats** tab,
and Communities and affiliations has one list per tier
(CSD-110): `NavSurface.CommunityChats` / `AffiliationsChats` on
`Tab.CHATS` (`CirclesNav.kt`). A pair room is `tier: community` on the wire, so
it is listed with Communities on the substrate's backing and not by a client guess;
Contacts keeps the "start one" move, because starting a pair room is
`POST /v1/chat` with a contact's key and that key lives on the People row. Just
me's Chats holds the agent conversation (`Interact`, `agentOnly`) and, on the
files branch, Notes; Family and Everyone have no room listing yet, which is a
fact about the wire (no family-tier room read; a pair room is never
`federation`), not a gap in this card.

**A room of more than two opens by its id, and never through `POST /v1/chat`.**
`start_chat` is "the two-member community for (owner, contact)" and refuses
anything else; `GET /v1/chat/{id}/messages` and `POST /v1/chat/{id}/messages`
serve an N-member room by id (CIRISServer#594: `list_room_messages`, and
`send_message`'s roster branch — on `main` 0.5.217 at `src/contacts_chat.rs:3592`
and `:2910`, on `integ/0.5.218` at `:4051` and `:3363`).
`enterRoom(communityId, name, memberCount)` enters by id, and the Chats row
opens it (`UserChatViewModelTest.aRoomOfMoreThanTwoIsEnteredByItsIdAndNeverThroughPostChat`).
The header's member count comes from the room row (`GET /v1/communities`),
because the transcript carries no roster and the only read that returns one is
the pair-only open. Creating a room, adding to it and leaving it are CSD-102's
routes, not this card's.

```yaml csd:shows
registry_sha256: 5f8ff71fd1415c88179b73a8b7d9a047613b22cb81f609909ca9ab9ccc2a8d69
fields:
  - ceg: "chat:*"
    use: display-only
    type: string
    example: "did the node come back up?"
    renders: "one message row, oldest first, inside an AttestationCard badged MESSAGE. The tag carries the TEXT as well as the id (ChatScreen.kt:418), so /tree answers 'did the reply arrive, and is it the right one' rather than only 'a row exists' (CIRISClient#27)"
    tag: "chat_msg_*"
  - ceg: "chat:*"
    use: emit
    type: string
    example: "on its way"
    renders: "the composer, disabled while a send is in flight. Its ceiling is measured in UTF-8 BYTES, not UTF-16 code units, because that is what the server counts — the two disagree on every non-ASCII character, so `length` would let ~6,000 emoji past the button and block a 16,000-character ASCII message the server would have taken"
    tag: input_chat_body
  - ceg: "consent:{kind}"
    bind: {kind: replication}
    use: display-only
    type: string
    example: "consent:replication:v1"
    renders: "not drawn on this screen — it is the PRECONDITION. Its absence is what the node says when a room cannot open: 'That person is not a contact yet… a chat whose messages cannot replicate to the other member is not a chat.' The grant itself is rendered in People's receipt (CSD-005); here it is visible only as its own refusal"
    tag: chat_refusal
  - ceg: x_private:cohort_scope
    use: display-only
    type: string
    example: "community"
    renders: "'{count} members · community scope' in the header, and 'type scores · scope community · status live' in the per-row details. Community is persist's tier for exactly this: an audience that is neither self (invisible) nor federation (public)"
    tag: "chat_msg_*"
  - ceg: x_private:attesting_key_id
    use: display-only
    type: string
    example: "node-4a19c2…"
    renders: "'Who sent it' on the card — the NODE that signed the row. Distinct from the author line above the body, and deliberately so"
    tag: "chat_msg_*"
  - ceg: x_private:author_key_id
    use: display-only
    type: string
    example: "eric-moore-v2…"
    renders: "'You' / 'Your agent' / 'An agent' / 'Identifying sender' / the truncated key — five presentations from one branch (`presentationOf`), enumerable and unit-testable without composing anything. 'Identifying sender' is neutral and is NOT a fallback to a person's name"
    tag: "chat_msg_*"
  - ceg: "trust:{job}:{version}"
    bind: {job: confers, version: v1}
    use: display-only
    type: "list[string]"
    example: ["moderate"]
    renders: "the '(moderator)' badge beside the author, its own tagged element. RESERVED — the client reads the duties the node resolved from the live `delegates_to` chain (`author_duties`), which is the same edge CSD-090 confers. Moderation is a duty, not a role: a plain member holding a scoped delegation moderates, and a roster founder with no live chain does not"
    tag: "chat_msg_duty_badge_*"
  - ceg: x_private:message_status
    use: display-only
    type: "enum[live,superseded,withdrawn,recanted]"
    example: "live"
    renders: "the card's standing. The vocabulary is persist's own, so this is a rename and not a reinterpretation; an unrecognised token maps to Active rather than being dropped, because a message whose status this client does not know is still a message that was said"
    tag: "chat_msg_*"
  - ceg: x_private:room_handshake_state
    use: display-only
    type: "enum[ready,awaiting_peer,join_requested,no_author_signer]"
    example: "awaiting_peer"
    renders: "'Waiting for them to join this chat. They will see your invitation when their device next syncs…' — a SYSTEM ENTRY placed in the transcript, in order, never a toast: it is part of the conversation's story and a toast would lose when it happened. The room is end-to-end encrypted and cannot carry a message until both halves of the MLS handshake have replicated"
    tag: "chat_note_*"
  - ceg: x_private:op_disabled_reason
    use: display-only
    type: string
    example: "mobile.chat_op_no_route"
    renders: "Replace / Withdraw / Recant are enabled exactly where the row's `viewer_ops` lists them (the node's judgement: author-only, live-only; the node signs as the author with the person key it holds). Otherwise they are SHOWN AND DISABLED with the node's reason, never hidden: no `viewer_ops` → 'This node can't do this yet' (`mobile.chat_op_no_route`); listed without the op → 'Only the person who wrote this message can do this, and only while it's live' (`mobile.chat_op_not_permitted`)"
    tag: "chat_msg_*"
  - ceg: x_private:draft_bytes
    use: display-only
    type: int
    example: 9012
    renders: "'9012 / 16384 bytes', appearing only past half the ceiling and turning error-coloured past it. Say the ceiling BEFORE the node refuses at it — the refusal is correct but arrives after the writing"
    tag: chat_length_counter
  - ceg: x_private:unopened_reason
    use: display-only
    type: "enum[not_fetched,not_granted,evicted,seal_mismatch,malformed_row,not_text,substrate]"
    example: "not_fetched"
    renders: "a row whose body did not open is NOT a row that says nothing. The token — `contacts_chat.rs::UNOPENED_REASONS`, edge's `UnopenedReason::kind()` verbatim (0.5.218, CIRISServer#602) — picks a sentence from the bundle (`mobile.chat_unopened_<token>`: 'This message hasn't reached this device yet.', 'This message was sealed before this device could read here…', …); a token this client does not know lands on `mobile.chat_unopened_other` WITH its detail. On 0.5.217 the field was edge's Display text ('not_fetched: <sentence>'), and the client reads that shape too (the token before the colon, the sentence after). The client branches on the token and never shows it"
    tag: "chat_msg_unopened_*"
  - ceg: x_private:pair_room_state
    use: display-only
    type: "enum[open,invited,accepted,awaiting_invitation]"
    example: "invited"
    renders: "ciris-server 0.5.218 (CIRISServer#706): a pair room opens BY INVITATION, and POST /v1/chat answers where the join stands. Anything but `open` replaces the transcript with a StateBlock that names who the room waits on — 'Waiting for {who} to accept' (`invited`, this side opened it), 'Joining the conversation with {who}' (`accepted`, or `awaiting_invitation` right after this person accepted), 'Waiting for {who} to start this conversation' (`awaiting_invitation`, the other side founds it) — with no composer and no transcript read, and the header says 'Not started yet' instead of '1 members'. Both people on the active roster is OPEN whatever `state` says (the 0.5.218 joiner's POST /v1/chat answers `awaiting_invitation` even once seated). No `state` (a 0.5.217 node) is OPEN, exactly as before. The phase is `ChatCommunity.pairPhase`, pure and pinned in `UserChatViewModelTest`"
    tag: chat_pair_waiting
  - ceg: x_private:unopened_detail
    use: display-only
    type: string
    example: "content is in the room's blob store and was not fetched by this read"
    renders: "the substrate's own sentence, under the token's sentence, for a person or a log — never for branching"
    tag: "chat_msg_unopened_*"
```

**The object this whole surface moves has a family.** A chat
message is an `attestation_type: scores` row whose dimension is
`chat:message:v1` (CIRISServer `src/contacts_chat.rs:12`). CC v1.0-rc6
registers `chat:*` (CC 3.1.9, semantics at CC 3.3.11; open, not reserved, owned
by `node`), and `chat:message:v1` resolves to it (`Dim.chat`); the body and
draft rows above name it. The rest of the `x_private:` rows are
the envelope, the room's handshake and the client's own state — none of them a
registry family.

```yaml csd:states
populated: {tag: chat_transcript, renders: "the LazyColumn, oldest first, scrolled to the newest row — that is what a reader entering a conversation wants under their thumb"}
empty:     {tag: chat_empty, renders: "for a pair: 'No messages yet. What you send here is a signed attestation in this two-person community…'; for a room of more than two: '…to everyone on this room's roster — its members can read it, and nobody else.' Rendered ONLY when no refusal is up, so an unstarted conversation and a refused read are two observations"}
loading:   {tag: chat_loading, renders: "a bare progress affordance; `transcriptLoaded` tells 'empty' from 'not asked yet'"}
error:     {tag: chat_refusal, renders: "the node's typed `reason_id`, localized, in an error container above the transcript, with the node's English detail beneath it, and NO `chat_empty` under it. `chat.not_a_contact`, `chat.not_a_member`, `chat.message_too_large` and `chat.empty_message` each name a different next move and would otherwise all be red text"}
waiting:   {tag: chat_pair_waiting, renders: "a pair room between its two steps (0.5.218): who it waits on and what happens next, as a StateBlock (the HOLD glyph; SYNC while joining), never `chat_empty` and never `chat_refusal`. No composer, no retry button — every waiting phase clears when the OTHER side's row arrives — and the screen asks the node again every 15 s (`recheck`, POST /v1/chat, idempotent); the top bar's refresh asks now"}
```

**`error` swallows a state that is not an error.** Sending into a room whose
handshake has not completed returns `503` with `reason_id = chat.state.awaiting_peer`
(CIRISServer `src/contacts_chat.rs:2986-2996`) — and the server's own
`converges_on_its_own()` says that state resolves with nobody doing anything.
The client paints it in the same errorContainer as `chat.not_a_contact`, which
needs the person to act. Worse, the same sentence is *also* sitting in the
transcript as a neutral system note, because `RoomHandshake::note` has three
consumers by design. A person who tries to send early sees one fact twice: once
as a failure, once as a note.

**History and revisions.** A message's ⋮ offers History: its lifecycle — the
original, then each replacement, withdrawal or recantation, with who signed it
and when (`GET …/history`; on a node without the route, the row's own record,
marked incomplete, never a one-row history). Replace puts the text back in the
composer (`chat_editing_banner`) and Send writes a supersede; Withdraw and
Recant confirm with three facts and an optional reason code that everyone in
the room can see (`dialog_chat_withdraw`, `dialog_chat_recant`). All three are
enabled only where the row's `viewer_ops` lists them.

**The room's files.** `btn_chat_files` opens `chat_room_files_panel`: the Files
card (CSD-007) for exactly this room, with add, open, *Where is this file*
(CSD-107), and the author's rename, move and withdraw.

**Moderation under the menu.** On someone else's message, the ⋮ adds *Moderate
the author…* (`mi_chat_moderate_<id>`), which opens the Moderation form
(CSD-065) prefilled with this room and the author's key: a moderation event
acts on a key. It is
unavailable, with "only a moderator of this room", unless the viewer holds
`moderate` here: the node's `viewer_duties` on the transcript when it sends it
(0.5.243), otherwise the `author_duties` on the viewer's own messages. For a
moderator the ⋮ also flags THE MESSAGE (server 0.5.246, CSD-065 §2.4): *Flag as
reported…* and *Flag as potentially harmful…* (`mi_chat_flag_reported_<id>`,
`mi_chat_flag_infohazard_<id>`), each behind a confirm, send
`POST /v1/chat/{room}/items/{attestation_id}/flag`; *Clear the flag*
(`mi_chat_clear_flag_<id>`), drawn while a flag is live, sends
`POST /v1/chat/{room}/items/{item_attestation_id}/clear` in one step. A member is
not shown them. The transcript is read again afterwards. *Report to the room's moderators*
(`mi_chat_report_<id>`) is drawn unavailable: no route (CIRISServer#665).

**Attachments (server 0.5.243).** Attach (`btn_chat_attach`) is offered only when
the transcript says `accepts_attachments: true`, since an older node drops the
file. It opens this room's Files panel to pick, or add, a file; the composer shows
it (`chat_attached`), and a message may then have a blank caption. The send names
`attachment_attestation_id`; a file not in this room answers 409
`chat.attachment_not_in_room`, by id, and stays attached. A message that carries a
file offers Open attached file (`btn_chat_attachment_{id}`) through the room's
drive. Replacing a message keeps its file, so Attach is hidden while editing.

### 2.3 The screen as a function of its inputs (CSD/5, DRAFT)

**These three blocks are a draft, fenced `yaml csd5-draft:*` so the CSD/5 gate
does not adopt them yet.** Each write's `confirm:` is CC's reading of L6
(CC 4.5.13). The model and the registry are now pinned at the commit that reads
them so (`packaging/model/PIN.tsv`, `packaging/csd5/PIN.tsv`, registry draft 4),
and the message send passes the gate as written. The card is still not adopted,
for three reasons that are not the pin's (§5 has the gate's own lines):

1. **Replace.** Its cell widens `by_scope_change`. A decidable arm for that comes
   after the cut (CIRISConstitution, 2026-12-02). Until then the boolean stands and
   never under-states, so Replace is confirmed in the model. That over-confirms a
   replacement at the same scope, which the composer always sends, and is accepted
   for this cut. The blocks send it in one step, as the screen does, so the gate
   refuses it and it stays under the fence for exactly that reason. No code gap is
   declared: the screen's one step is the reading the arm will give. Owner:
   CIRISConstitution.
2. **Withdraw and Recant are drawn behind sheets here, and take one step.** The
   blocks follow the Kotlin's two dialogs, which the gate refuses (L6). The
   one-step screen needs a place for the optional reason code that is not inside a
   sheet, and that is not designed. Owner: CIRISClient (`revise-confirmed`).
3. **Three Actions draw no reason when disabled** (Send, Save, Refresh). Each
   needs an `en.json` key first; the count of silent Actions may only fall
   (`CSD5.md` §4, L5). Owner: CIRISClient.

| write | confirm | why | the pinned table | the screen |
|---|---|---|---|---|
| a message (`chat:*` attest, `scope: community`, `entered_at: community`) | **false** | a message typed in a room's composer, at that room's scope, does not widen. It widens when the row is placed at another scope than the surface it was entered on: sharing from Just me into a room, forwarding to another room | `confirm: if_widens`, `widens: by_scope`, and `by_scope` is read from where the row is entered (the table's `widens_when`): false here. The card and the pin agree | one step. Not a code gap |
| Withdraw, Recant (`chat:*` withdraw / recant) | **false** | a way out takes one step unless the same press destroys the person's only copy (CC 4.5.13). It does not: the author's node KEEPS the body, on 0.5 and 0.6 (CIRISServer, 2026-12-02). The `withdraws` / `recants` composer row targets the original; only file rows are byte-cut | `confirm: false` | each opens `dialog_chat_withdraw` / `dialog_chat_recant` first. **A code gap** (`revise-confirmed`): the dialogs go |
| Replace (`chat:*` supersede) | **true in the model**, until the arm exists | the body is kept (a `supersedes` composer row targets the original), and the same room at the same scope does not widen, so the reading is one step. `by_scope_change` as a decidable arm comes after the cut (CIRISConstitution, 2026-12-02); until then the boolean stands | `confirm: true`, `widens: by_scope_change`, read by the boolean | one step. Known over-confirmation in the model, not a code gap |

### 2.3.1 The first open is the confirmed step (CC 4.5.13)

**Settled by CIRISConstitution (CC 4.5.13, 2026-12-02).** The FIRST open of a
pair room founds the room and invites the contact, and that is when the person's
identity rows first go to that peer. It is a `membership:{stage}` attest, whose
cell is `confirm: true` (`when: always`). So it is sent from a ConfirmSheet that
shows four facts:

1. **what moves:** the room and the invitation, with the person's identity as the
   peer will see it;
2. **where it goes:** that one contact;
3. **that it widens;**
4. **the way back:** leaving the room, or withdrawing the invitation.

Every message after that, in the room that exists, takes one step (§2.3).

**The preview is a dry run**, served by CIRISServer 0.6 at 54d1156e and run
there on 2026-12-02: `would_found` on two fresh nodes, `would_invite` and
`would_accept` with an invitation in flight, and no row written by any of them
(`already_member` was not run).
`POST /v1/chat {key_id, dry_run: true}` writes no rows and answers
`{dry_run: true, state, would_found, would_invite, would_accept, already_member,
community_id}`, where `state` is one of the four below and `community_id` is
null when there is no room yet. The open is that write's preview (L7: the write
is sent only while the dry run is held, for the same `key_id`), and the dry run's
`state` decides whether the sheet is drawn:

| dry run `state` | what the open would do | confirmed |
|---|---|---|
| `would_found` | found the room AND invite the contact (`membership:{stage}` attest) | **yes**, the four-fact sheet above |
| `would_invite` | the room is held but the contact is not seated: invite them again, into the same room | **yes**, the same sheet |
| `would_accept` | they invited you; this accepts their room. The invitee's `membership:acceptance`, the same `membership:{stage}` attest cell (`confirm: true`, `when: always`; STATE_TABLE `member.stage` `accepted_awaiting_group`, signer the invitee) | **yes**. People already puts its accept sheet in front of it (`ContactsScreen.kt`, `confirmAccept`) |
| `already_member` | sends nothing | no, one step |

As the press's model would carry it, when People (CSD-005) adopts CSD/5 (not a
gated block here: the press is People's):

```yaml
previews:
  open_dry_run: {covers: [contact]}       # POST /v1/chat {key_id, dry_run: true}; served at CIRISServer 54d1156e
writes:
  open: {sends: [contact], previewed_by: open_dry_run,
         row: {family: "membership:{stage}", verb: attest, scope: community}, confirm: true}
  # sent from the four-fact sheet when the dry run says would_found or would_invite,
  # from the accept sheet when it says would_accept; already_member sends nothing.
```

Not gated, and not waiting on the pin: the dry run's `state` decides whether a
sheet is drawn, and a CSD/5 preview is held or not held and carries no value, so
the press cannot be written in People's gated blocks. An answer carrying members
that the screen branches on comes after the cut (CIRISConstitution, 2026-12-02;
open, owner CIRISConstitution). The client does not ask the dry run yet either.

Today the first two cases open on one tap with no sheet (`openOrAccept` sends
them straight to `onOpenChat` when no invitation waits, and so does the Open chat
button after adding a contact): the code gap `pair-open-unconfirmed`. The client
does not ask the dry run yet.

**Declining is an attest on `membership:{stage}`, at stage decline** (CC ruling,
2026-12-02): the server's `membership:decline` row, `refs.answers` naming the
proposal, signed by the invitee. It is not a withdraw, and it takes one step. The
pinned cell answers by stage: `confirm: true`, and `false` at stages `decline`
and `resignation`. The press is People's, and it is gated there (CSD-005 §2.1,
write `decline`, `stage: decline`).

**What a withdraw does, honestly (CIRISServer, 2026-12-02).** A withdraw or a
recant changes how the message is shown, and destroys the text nowhere. The
author's node keeps the body, and every other member's node keeps the original
row. So the screen never says or implies that a message is deleted for the
others, and never that the retraction cannot be undone: today
`mobile.chat_revise_fact_permanent` ("This can't be undone. The original stays
in the room's record.") does the second, which is the gap
`revise-copy-says-permanent`. Only a file row is byte-cut.

**What changes at persist 62.0.3, and CC's ruling (CIRISConstitution,
2026-12-02).** The paragraph above holds on 0.5 and on the current 0.6 pin
(persist 62.0.2). In persist 62.0.3, which the server re-pins to, a withdrawn
message's words are dropped by every holder but the signer; the signer's own
copy is kept and served to nobody; the signed row and the withdrawal row stay.

CC ruled that the message withdraw is still **one step**. The test is whether
the person signing has a way back, and their own kept copy is enough for that
(CC 4.5.13 at the pinned commit: a withdrawal is one step where the signer's
node keeps the signer's own copy, since attesting again is its way back). On a node at 62.0.3 the screen states, with the act and not as a
question: other people's copies of the words are removed, and a copy someone
already took elsewhere is not recalled. The way back (send again) is offered
after it. The sentence must match the pin the node runs, so on 62.0.2 and 0.5
it says the body is kept. The node says which (CIRISServer c04e9b6f, pushed, not
run here): `GET /v1/chat/{id}/messages` carries a top-level
`withdraw_effect: {message, file}`.

| `withdraw_effect` | `message` | `file` |
|---|---|---|
| persist 62.0.2 (today) | `body_kept` | `bytes_cut_at_author` |
| persist 62.0.3 (the re-pin) | `words_removed_except_signer` | `bytes_removed_except_signer` |
| absent (a 0.5 node) | read as `body_kept` | read as `bytes_cut_at_author` |

Any other value is unknown, and the screen falls back to the cautious sheet (a
confirm). The file half is CSD-007's: a file withdraw keeps its confirm while
the value is `bytes_cut_at_author` and is one step at
`bytes_removed_except_signer`.

**A call's opening row.** On 0.6 the transcript carries a row with
`dimension: chat:call:v1` and no words. The screen shows it as a line,
"{who} started a call" (`mobile.call_notice`). The screen model has no
transcript entry kind for it yet, so this is **uncited**; CC adds the kind with
its join work and the card cites it then. The line's tag is
`note_chat_call.<attestation id>` (`CallNoteRow`, `ChatScreen.kt`); the draft
view in §2.3 names it `call_note`.

Declining a pair-room invitation is also a way out, one step; that press is on
People (CSD-005), and its confirm is the code gap `pair-decline-confirmed`
below. The model was explored on a copy with the fences renamed: see §5 for its
count and every failure it names.

The surface id is the flow's, `chat`, so the derived tags are the ones the
Kotlin already draws wherever they can be (`btn_chat_send`, `input_chat_body`,
`btn_chat_refresh`, …). The one Send button is two acts here, `send` and
`save_replace`, because it writes two different rows. The room is one read,
`room`: for a pair it is `POST /v1/chat` and then, once the pair is open,
`GET /v1/chat/{id}/messages`; for a room of more than two it is the `GET` alone
and its phase is always `open`. Opening a pair the first time also founds the
room and proposes the other person (a `membership:{stage}` row). That press is
on People (CSD-005), not here, so it is not a write of this model; what it must
be is in §2.3.1. The moderation
items under a message's ⋮ (CSD-065) and the files panel's own acts (CSD-007) are
not followed.

```yaml csd5-draft:inputs
context: [window]
local:
  draft:         {type: text}
  editing:       {type: bool}
  attached:      {type: bool}
  files_open:    {type: bool}
  reason:        {type: enum, values: [none, given], lives_while: "sheet in [withdraw, recant]"}
  write_refused: {type: bool}
reads:
  room:
    of: []
    carries:
      # A typed refusal (chat.not_a_contact, chat.not_a_member, …), on the open or the read.
      refused:        {type: bool}
      # pairPhase (models/chat/UserChat.kt) from POST /v1/chat's `state`; always open for a room of more than two.
      phase:          {type: enum, values: [open, invited, joining, awaiting]}
      # 0.6 (CIRISServer d05e8183): `invitation_refused: {reason_id, error}` on the opener's answer,
      # null when the invitation left. Measured on a 0.6 node. The client reads it
      # (ChatCommunity.invitationRefused) and holds its reason id for the room (UserChatViewModel.inviteNotSent).
      invite_refused: {type: bool}
      # the transcript names at least one message
      any:            {type: bool}
      # a row's `viewer_ops` lists replace, withdraw and recant (author-only, live-only)
      ops:            {type: bool}
      # the transcript says `accepts_attachments: true` (0.5.243)
      attach:         {type: bool}
    where:
      - "not room.refused or (room.phase = open and not room.invite_refused and not room.any and not room.ops and not room.attach)"
      # No transcript is read until the pair is open (UserChatViewModel.openPair).
      - "room.phase = open or (not room.any and not room.ops and not room.attach)"
      # Only the opener's answer, which is `invited`, carries a refused invitation.
      - "not room.invite_refused or room.phase = invited"
      - "room.any or not room.ops"
writes:
  # A message typed in this room's composer, at this room's scope, does not widen, so it takes one
  # step (L6; the pinned table's `widens_when`): placed at the scope of the surface it is entered on.
  send:         {sends: [draft, attached], row: {family: "chat:*", verb: attest, scope: community}, entered_at: community, confirm: false}
  # by_scope_change: the composer cannot change the room's scope, so a replacement never widens. The
  # arm that says so comes after the cut; until then the boolean stands: confirmed in the model.
  save_replace: {sends: [draft], row: {family: "chat:*", verb: supersede, scope: community}, entered_at: community, confirm: true}
  # One step: the author's node keeps the body (CIRISServer, 2026-12-02); a composer row targets the original.
  withdraw:     {sends: [reason], row: {family: "chat:*", verb: withdraw, scope: community}, confirm: false}
  recant:       {sends: [reason], row: {family: "chat:*", verb: recant, scope: community}, confirm: false}
defs:
  answered:  "room = ok and not room.refused"
  open_room: "answered and room.phase = open"
  populated: "open_room and room.any"
  joining:   "answered and room.phase != open"
```

```yaml csd5-draft:view
flow: chat
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ChatScreen.kt
instances:
  - id: room
    primitive: StateBlock
    of: room
    states:
      idle:      "room = idle"
      loading:   "room = pending"
      error:     "room = failed"
      refused:   "room = ok and (room.refused or room.invite_refused)"
      waiting:   "answered and not room.invite_refused and room.phase != open"
      empty:     "open_room and not room.any"
      populated: populated
    was: {loading: chat_loading, error: chat_refusal, refused: chat_refusal, waiting: chat_pair_waiting, empty: chat_empty, populated: chat_transcript}
  - {id: row, primitive: Transcript, of: room, per: message, present: populated, was: "chat_msg_${message.attestationId}"}
  - {id: system, primitive: Transcript, prefix: note, of: room, per: message, present: populated, was: "chat_note_${message.attestationId}"}
  - {id: file_added, primitive: Transcript, prefix: note, of: room, per: file, present: populated, was: "note_chat_file_added.${row.entry.attestationId}"}
  # A `chat:call:v1` row: no words, drawn as the line "{who} started a call" (mobile.call_notice).
  - {id: call_note, primitive: Transcript, prefix: note, of: room, per: message, present: populated, was: "note_chat_call.${message.attestationId}"}
  # 0.6: the opener's invitation did not leave. The node's reason, by id, above the room's block.
  - {id: invite_not_sent, primitive: StateBlock, of: room, present: "room = ok and room.invite_refused", was: state_chat_invite_not_sent}
  - {id: duty_badge, primitive: Chip, of: room, per: message, present: populated, was: "chat_msg_duty_badge_${message.attestationId}"}
  - {id: unopened, primitive: FieldRow, of: room, per: message, present: populated, was: "chat_msg_unopened_${message.attestationId}"}
  - {id: moderation_note, primitive: FieldRow, of: room, per: message, present: populated, was: "chat_moderation_note_${message.attestationId}"}
  - {id: write_refusal, primitive: FieldRow, present: write_refused, was: chat_refusal}
  - {id: editing_banner, primitive: FieldRow, present: "editing and not joining", was: chat_editing_banner}
  - {id: attached, primitive: FieldRow, present: "attached and not joining", was: chat_attached}
  - {id: length_counter, primitive: FieldRow, present: "draft != blank and not joining", was: chat_length_counter}
  - {id: body, primitive: Field, var: draft, present: "not joining"}
  - {id: room_files, primitive: CardShell, present: "files_open and room = ok", was: chat_room_files_panel}
  - id: reason
    primitive: Choice
    var: reason
    present: "sheet in [withdraw, recant]"
    was: "chat_${op}_reason_$code"
  - id: withdraw
    primitive: ConfirmSheet
    while: "populated and room.ops"
    shows: [reason]
    confirm:
      - issue: withdraw
        on_ok: [{set: {write_refused: false}}, {ask: room}]
        on_refused: [{set: {write_refused: true}}]
        on_fail: [{set: {write_refused: true}}]
    was: {root: "dialog_chat_$op", fact_1: "chat_${op}_fact_1", fact_2: "chat_${op}_fact_2", fact_3: "chat_${op}_fact_3", confirm: "btn_chat_${op}_confirm", cancel: "btn_chat_${op}_cancel"}
  - id: recant
    primitive: ConfirmSheet
    while: "populated and room.ops"
    shows: [reason]
    confirm:
      - issue: recant
        on_ok: [{set: {write_refused: false}}, {ask: room}]
        on_refused: [{set: {write_refused: true}}]
        on_fail: [{set: {write_refused: true}}]
    was: {root: "dialog_chat_$op", fact_1: "chat_${op}_fact_1", fact_2: "chat_${op}_fact_2", fact_3: "chat_${op}_fact_3", confirm: "btn_chat_${op}_confirm", cancel: "btn_chat_${op}_cancel"}
```

```yaml csd5-draft:acts
acts:
  - {id: back, present: "window = wide", effect: [{leave: true}]}
  # 0.6: a public room has no call; CSD-134 `public-room-call-shown` holds that gap.
  - {id: call, present: "room = ok", effect: [{leave: true}]}
  - {id: files, present: "room = ok", effect: [{set: {files_open: true}}]}
  - {id: files_close, present: files_open, effect: [{set: {files_open: false}}]}
  # Draws no reason while a read is in flight: a debt to clear before adoption (no key exists).
  - {id: refresh, enabled: "room != pending", reason: null, effect: [{ask: room}]}
  - id: send
    present: "not joining and not editing"
    # Draws no reason when disabled: a debt to clear before adoption (no key exists).
    enabled: "(draft != blank or attached) and open_room"
    reason: null
    shows: [attached]
    effect:
      - issue: send
        on_ok: [{set: {draft: blank, attached: false, write_refused: false}}, {ask: room}]
        on_refused: [{set: {write_refused: true}}]
        on_fail: [{set: {write_refused: true}}]
  - id: save_replace
    present: "not joining and editing"
    enabled: "draft != blank and open_room"
    reason: null
    effect:
      - issue: save_replace
        on_ok: [{set: {draft: blank, editing: false, write_refused: false}}, {ask: room}]
        on_refused: [{set: {write_refused: true}}]
        on_fail: [{set: {write_refused: true}}]
  - {id: edit_cancel, present: "editing and not joining", effect: [{set: {editing: false, draft: blank}}]}
  - {id: attach, present: "open_room and room.attach and not editing", effect: [{set: {files_open: true}}]}
  - {id: pick_file, present: "files_open and room = ok", effect: [{set: {attached: true, files_open: false}}]}
  - {id: attachment_remove, present: "attached and not joining", effect: [{set: {attached: false}}]}
  - {id: file_added_open, per: file, present: populated, effect: [{set: {files_open: true}}], was: "btn_chat_file_added_open.${row.entry.attestationId}"}
  - {id: attachment_open, per: message, present: populated, effect: [{set: {files_open: true}}], was: "btn_chat_attachment_${message.attestationId}"}
  - {id: replace, per: message, present: populated, enabled: "room.ops", reason: mobile.chat_op_not_permitted, effect: [{set: {editing: true}}]}
  - {id: withdraw_open, per: message, present: populated, enabled: "room.ops", reason: mobile.chat_op_not_permitted, effect: [{set: {reason: none}}, {open: withdraw}]}
  - {id: recant_open, per: message, present: populated, enabled: "room.ops", reason: mobile.chat_op_not_permitted, effect: [{set: {reason: none}}, {open: recant}]}
```

Replace puts the message's text into the composer; an effect in the model can
only blank a text, so the model starts the edit with whatever the draft held.
The real screen fills it, which only makes `save_replace` enabled sooner.

### 2.4 On a 0.6 node (edition 2)

A 0.6 node says `"edition": 2` on `GET /v1/federation/conformance`
(`NodeEdition`). Measured on a real 0.6 node, server `d05e8183` + `de978631`
(2026-12-02). The client reads the refused invitation as of 2026-12-02 (the
first bullet says how). Everything else the client does not do is a code gap
below.

* **`POST /v1/chat` answers more.** `invitation_refused: {reason_id, error}`,
  null when the invitation left, and `already_member`. There is one room per
  pair for the opener. The opener's screen must show a refused invitation as
  `refused` with the node's reason, not as "Waiting for them to accept" for
  ever. The client reads `invitation_refused` (`ChatCommunity.invitationRefused`,
  `UserChat.kt`): the view model holds its `reason_id` for the room
  (`UserChatViewModel.inviteNotSent`; an answer with no `reason_id` is read as
  `membership.invitee_has_no_binding_key`), and the screen draws the bundle's
  sentence for that id in a notice above the room (`state_chat_invite_not_sent`). A
  send does not clear the notice. While it stands the screen asks `POST /v1/chat`
  again every 15 seconds, because the open is what sends the invitation, and the
  notice goes when an answer comes back without the member. Two things are not
  done: the "Waiting for them" block is still drawn under the notice (the gap
  `invite-refused-still-waiting`), and `already_member` is not read (the gap
  `already-member-unread`).
* **An invitation names its person.** A pair invite carries
  `is_pair_room: true` and `chat_with: <the opener's PERSON key>`; its
  `proposer_key_id` is the opener's ROOM key. So an invitation is matched to a
  contact by `chat_with`. Today People matches by `group_id` equal to the
  contact's derived `chat_community_id` (CSD-005's view model).
* **Accepting is the same press.** When the joiner sends `POST /v1/chat` with
  `key_id` equal to `chat_with`, the node accepts and answers
  `{state: "accepted", community_id, freshly_created: false, reply_id,
  awaiting}`. The client already reads `accepted` as joining.
* **An invitation needs an introduction for now (CIRISServer#921).** Until
  persist 62.0.3 ships `person_rows`, the opener's `POST /v1/chat` must carry
  `{key_id, introduction}`, where the introduction is the invitee's own
  `GET /v1/self/device-rows`. Without it the node answers
  `membership.invitee_has_no_binding_key`, en "That person has no device that
  can receive an invitation yet." (the string is in `en.json`). The screen must
  show that refusal, and now does: it rides `invitation_refused` on a 2xx and
  is drawn in the notice above. The client still sends no introduction (the gap
  `invite-needs-introduction`), so a node that needs one answers with that
  refusal and the notice is what the opener sees.
* **Both people open first (settled on the server, CIRISServer 0.6 d6314573;
  pushed, not run here).** If neither node holds the other's invitation when
  each person presses, both found a room. On every mail read, a node holding a
  pair invitation beside its own unseated pair room accepts the invitation if
  and only if that room's id is the lower one; the other side keeps its room and
  is seated by that acceptance. Both end in one room and nothing is declined.
  `GET /v1/self/invites` marks the invitation that lost `superseded: true`; the
  screen offers nothing to accept on it. The client's two-app run has not driven
  this case.
* **After acceptance a pair room has ONE id on both sides**: the founder's.
* **Relay-only chat is open (CIRISServer#926).** A pair of nodes that reach
  each other only through a relay cannot chat yet.
* **A body with a file loses the body (CIRISServer#922).** A message with both
  a caption and an attachment lands without the caption on 0.6.
* The transcript, send, history and revision routes were not re-read against
  0.6 for this card. Where a row of §3 has no measured 0.6 shape it is
  **0.6: pending (CIRISServer)**.

**Open questions, with who decides.**

Answered by CIRISConstitution (CC 4.5.13) and pinned (`packaging/model/PIN.tsv`),
and applied in §2.3: a message at its room's scope, entered in that room, does
not widen; withdraw and recant take one step where the signer's node keeps the
signer's own copy; a replacement at the same scope takes one step; declining a
pair-room invitation is a way out. What stays open:

1. **CIRISConstitution, after the cut:** `by_scope_change` as a decidable arm.
   Until then Replace is confirmed in the model (§2.3).
2. **CIRISClient:** the one-step withdraw and recant (where the reason code is
   picked), and the three `en.json` reasons, before this card is adopted (§2.3).
3. **CIRISClient:** drive the both-open case through two apps on a node at
   d6314573 or later; until then it is the server's account, not a run.
4. **CIRISConstitution, after the cut:** an answer carrying members the screen
   branches on. The first open's dry run carries a `state` that decides the
   sheet (§2.3.1).

**Model.** What this card draws and offers, cited from CIRISConstitution's
formal model (pinned in `packaging/model/`) and held to it by
`packaging/check_csd_model.py`.

```yaml csd:model
- var: row.standing
  states: 'admitted withdrawn recanted superseded tombstoned'
  code: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/chat/UserChat.kt
  code.admitted: 'STATUS_LIVE = "live"'
  code.withdrawn: 'STATUS_WITHDRAWN = "withdrawn"'
  code.recanted: 'STATUS_RECANTED = "recanted"'
  code.superseded: 'STATUS_SUPERSEDED = "superseded"'
- var: member.stage
  states: 'proposed accepted_awaiting_group declined member removed resigned'
  code: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/chat/UserChat.kt
  code.proposed: 'STATE_INVITED = "invited"'
  code.accepted_awaiting_group: 'STATE_ACCEPTED = "accepted"'
  code.member: 'STATE_OPEN = "open"'
# The cell's boolean is true and its `when` is if_widens under by_scope: a message at its room's
# scope, entered in that room, does not widen (the table's `widens_when`). Cited as pinned.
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
- act: 'chat:* recant'
  roles: 'author'
  policy: 'selfAct'
  confirm: 'false'
- act: 'membership:{stage} attest'
  roles: 'founder member self'
  policy: 'cosigned'
  confirm: 'true'
```

```yaml csd:code_gaps
- id: revise-confirmed
  card: 'withdraw and recant are exits and take one step (CC 4.5.13): the signer keeps their own copy on every pin, which is the way back (CIRISConstitution, 2026-12-02)'
  code: 'Withdraw and Recant each open ChatRevisionConfirm (dialog_chat_withdraw, dialog_chat_recant) before sending'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ChatScreen.kt
  open_while: 'ChatRevisionConfirm\('
- id: revise-copy-says-permanent
  card: 'the sentence shown with a withdraw matches the node''s pin: on 0.5 and persist 62.0.2 the body is kept everywhere; on 62.0.3 other people''s copies of the words are removed and a copy already taken elsewhere is not recalled. It never says the act cannot be undone (the signer can send again)'
  code: 'en.json mobile.chat_revise_fact_permanent says This can''t be undone'
  where: client/shared/src/desktopMain/resources/localization/en.json
  open_while: 'This can.t be undone\. The original stays in the room'
- id: pair-open-unconfirmed
  card: 'the first open of a pair room founds it and invites the contact (membership:{stage} attest, confirm true, CC 4.5.13): it is sent from a four-fact ConfirmSheet (what moves, where it goes, that it widens, the way back)'
  code: 'People opens the chat, and so POST /v1/chat, on one tap when no invitation waits; no sheet'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ContactsScreen.kt
  open_while: 'if \(pairInvites\.containsKey\(c\.keyId\)\) confirmAccept = c else onOpenChat\(c\)'
- id: pair-decline-confirmed
  card: 'declining a pair-room invitation is a way out and takes one step (CC 4.5.13 reading, 2026-12-02)'
  code: 'People puts a ConfirmSheet (contacts_chat_decline) in front of declinePairInvite'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ContactsScreen.kt
  open_while: 'onConfirm = \{ confirmDecline = null; viewModel\.declinePairInvite'
- id: invite-refused-still-waiting
  card: '0.6: under a refused invitation the room is drawn as refused with the node''s reason, not as waiting'
  code: 'the reason is drawn in a notice above the room (state_chat_invite_not_sent), and the pair-waiting block (chat_pair_waiting) is still drawn under it, because the block is chosen without reading inviteNotSent'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ChatScreen.kt
  open_while: 'joining && refusalReasonId == null && refusalDetail == null ->'
- id: already-member-unread
  card: '0.6: POST /v1/chat answers already_member'
  code: 'ChatCommunity does not read already_member'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/chat/UserChat.kt
  open_until: 'already_member'
- id: invite-needs-introduction
  card: '0.6 until persist 62.0.3 person_rows (CIRISServer#921): the opener sends {key_id, introduction}, the introduction being the invitee''s GET /v1/self/device-rows; without it the node answers membership.invitee_has_no_binding_key, which the screen shows'
  code: 'StartChatRequest carries key_id only, and nothing reads /v1/self/device-rows'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/chat/UserChat.kt
  open_until: 'introduction'
  blocked_on: 'CIRISServer#921 (falls away at persist 62.0.3)'
- id: pair-invite-matched-by-room-id
  card: '0.6: a pair invitation names the opener by chat_with (their PERSON key); proposer_key_id is their ROOM key. An invitation is matched to a contact by chat_with'
  code: 'People matches an invitation to the contact whose chat_community_id equals its group_id'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ContactsViewModel.kt
  open_while: 'byRoom\[invite\.groupId\]'
- id: send-enabled-before-open
  card: 'Send is enabled only in an open room the node has answered for'
  code: 'canSend ignores the room; before the open answers, the press reaches send(), which returns without a word'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ChatScreen.kt
  open_while: 'val canSend = !sending && \(draft\.isNotBlank\(\) \|\| attached != null\) &&'
- id: reload-keeps-transcript
  card: 'while the room is asked again it is loading; the last transcript is not drawn as the answer (L3; the registry''s loading_known is the state for showing what was known)'
  code: 'chat_loading is drawn only when the timeline is empty; a re-read keeps the old rows drawn as chat_transcript'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ChatScreen.kt
  open_while: 'loading && timeline\.isEmpty\(\) ->'
- id: pair-declined-and-left
  card: 'a pair room''s membership has every state of member.stage: an invitation can be declined, and a member can be removed or resign'
  code: 'PairPhase has open, invited, joining and awaiting; a declined invitation still draws Waiting for them to accept, and a departed member is not drawn'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/chat/UserChat.kt
  open_until: 'STATE_DECLINED'
  model: 'member.stage.declined member.stage.removed member.stage.resigned'
- id: tombstoned-message
  card: 'a message can be tombstoned by the trust-root quorum (row.standing)'
  code: 'CegChatMessage has live, superseded, withdrawn and recanted; a tombstoned row maps to live'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/chat/UserChat.kt
  open_until: 'STATUS_TOMBSTONED'
  model: 'row.standing.tombstoned'
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| open / resolve a PAIR room | `POST /v1/chat` at the node URL | CIRISServer (`src/contacts_chat.rs:3787`) | live — idempotent; returns BEFORE any write when the community exists, so for an open room this is a read, and it is the only read that answers with the authoritative roster the header needs. **Pair-only**: `start_chat` builds "the two-member community for (owner, contact)"; a room of more than two is never asked of it |
| **the pair room by invitation** (0.5.218) | `POST /v1/chat` → `state` (`open` / `invited` / `accepted` / `awaiting_invitation`) + `proposal_id`; `member_key_ids` is the ACTIVE roster | CIRISServer (CIRISServer#706; `src/contacts_chat.rs::start_chat` and `pair_room_response`) | **0.5.218, called** — persist v52 admits a founding record only for its signers, so only the CREATOR (the lexicographically smaller fed-ID, edge's `PairRole`) founds the room and proposes the other person; the joiner's own `POST /v1/chat` accepts a held invitation from that contact (step 1) or answers `awaiting_invitation` and keeps the request on disk (`pair_intents`) until it lands. The client reads it into `PairPhase` (§2) and re-asks while waiting. **Server finding, not worked around beyond the roster check:** the joiner branch answers `awaiting_invitation` even after the joiner is seated (it returns before reading the room), so the client treats two active members as open and remembers an `accepted` answer for the session |
| the invitee's side | `GET /v1/self/invites` (`is_pair_room`), shown on the contact's People row (CSD-005); accept = this card's `POST /v1/chat` behind CSD-005's ConfirmSheet; decline = `POST /v1/self/invites/{proposal_id}/decline` | CIRISServer (`src/membership_invites.rs::inbox` / `answer`) | **0.5.218, called** — the hubs' inbox (CSD-106) leaves pair rooms out by design; People is where a person looks for someone to talk to, and `GET /v1/contacts` already carries the join key (`chat_community_id` = the invitation's `group_id`). The proposal's `proposer_key_id` is the other person's NODE (the room is founded with the node signer), so it is never used to name them |
| withdraw my invitation | `DELETE /v1/communities/{id}/invites/{proposal_id}` | CIRISServer (`src/communities.rs::withdraw_invite` → `membership_invites::withdraw`) | **not offered, by the server's rule**: the pair proposal is attested by the opener's NODE signer, and `withdraw` requires the caller's PERSON pen to be the proposer, so it refuses `membership.not_the_proposer` (403). The waiting state says the invitation stays open until they answer or it lapses (pair proposals carry `DEFAULT_INVITE_DAYS`, 14 days). **Ask (CIRISServer):** a pair-room withdraw the node signer may author, or a person-signed pair proposal |
| enter a room of more than two | `GET /v1/chat/{community_id}/messages` BY ID, no open call | CIRISServer | live — `list_room_messages` (CIRISServer#594; `main` 0.5.217 `:3592`, `integ/0.5.218` `:4051`): persist's admission is the membership gate, and a non-member is refused `chat.not_a_member`. The client's `enterRoom`. What CIRISServer#594 still lists as open — create/invite/revoke by chat routes, per-member reporting — is CSD-102's surface (`/v1/communities`), not a blocker here |
| the transcript | `GET /v1/chat/{community_id}/messages` at the node URL | CIRISServer (`src/contacts_chat.rs:3789`) | live — oldest first, structural composers already folded into each row's `status`; for a room, `handshake` beside it, never as a refusal |
| a row whose body did not open | `unopened_reason` (token) + `unopened_detail` on the transcript row | CIRISServer | **0.5.218** (CIRISServer#602): `UNOPENED_REASONS` at `src/contacts_chat.rs:3004-3012`, a test pins every edge arm lands in it. On 0.5.217 the same field carried edge's `Display` text; the client reads both (§2) |
| send | `POST /v1/chat/{community_id}/messages` at the node URL | CIRISServer (`src/contacts_chat.rs:3789`) | live — a `chat:message:v1` `scores` attestation, `attestation_upsert_local` + `attestation_promote(community)`; for a room, sealed to the fold under the room's DEK with no pair handshake gating it (`:3363` on `integ/0.5.218`) |
| a message's history | `GET /v1/chat/{community_id}/messages/{attestation_id}/history` → `{chain: [{attestation_id, op: post\|supersede\|withdraw\|recant, attesting_key_id, author, asserted_at, body?, reason?}]}`, oldest first | CIRISServer | **agreed, unreleased** (CIRISPersist#1155, edge `chat::ComposerReason`). Called by History (`getChatMessageHistory`, `api/ChatApi.kt`); a bare 404 is an older node, shown as the row's own record marked incomplete, never as a one-row history |
| replace, withdraw, recant one's own message | `POST /v1/chat/{community_id}/messages/{attestation_id}/{supersede\|withdraw\|recant}` — `{body}` for supersede, optional `{reason}` code for withdraw (`unspecified`, `sent_in_error`, `privacy`, `outdated`) and recant (`unspecified`, `incorrect`) | CIRISServer | **agreed, unreleased**. The node signs as the author with the person key it holds and resolves any id in the chain to its head. Refusals `chat.not_author`, `chat.message_not_found`, `chat.message_not_live`, `chat.message_too_large`, `chat.reason_invalid`. Enabled only where the transcript row's `viewer_ops` lists the op (author-only, live-only); absent `viewer_ops` is an older node (`reviseChatMessage`, `api/ChatApi.kt`) |
| the 16 KB ceiling | `MAX_MESSAGE_BYTES` (`src/contacts_chat.rs:146`) | CIRISServer | live — mirrored in the client at `ChatScreen.kt:72`, and it is a MIRROR: two constants, one number |
| the contact grant | `GET` / `POST /v1/contacts` | CIRISServer (`src/contacts_chat.rs:3784`) | live — CSD-005 |
| the room's handshake state | carried as a system entry with `message_id: chat.state.*` (`src/contacts_chat.rs:694-751`, `803-818`) | CIRISServer | live — and the client renders it correctly through `SystemNoteRow` + `chatEntryText`, whose fallback rules are id, then the server's English, never a blank line and never the raw key (CIRISClient#34) |
| **does this wait resolve by itself** | `converges_on_its_own` — present on `GET .../messages` (`:3742`) and on the contacts refusal (`:2063`), **absent from the send refusal** (`:2986-2996`) | CIRISServer | **missing on the one route that needs it** |
| where a file in chat is | `GET /v1/files/{id}/custody?cohort&room_id` | CIRISServer 0.5.218+ (`src/drive.rs`, custody) | called — `ui/screens/ChatScreen.kt:397`, as **Where is this file** (`mi_op_where_<id>`) on a message card's `⋮`, only on a row whose `content_type` is not `text/*`. **Dormant**: the chat plane refuses anything but text (`chat.unsupported_content_type`), so no row carries it today. The card is CSD-107's |
| a CEG family for `chat:message:v1` | `chat:*` (CC 3.1.9 / 3.3.11) | CIRISConstitution | **registered in rc6** (CIRISClient#150) — the body and draft rows bind it |
| the room's files panel: list | `GET /v1/drive?cohort=community&room_id={room}` | CIRISServer | **live** (0.5.242; `room_file` passes in the native harness: 64 KiB and a 3 MiB chunk DAG, bytes identical on the other member's node). `btn_chat_files` opens `chat_room_files_panel`, the Files card (CSD-007) for this room only; `viewer_duties` on this read and on the transcript (0.5.243) says whether the viewer moderates here |
| the panel: add, open, render policy | `POST /v1/files {cohort: community, room_id, …}`, `GET /v1/files/{id}?cohort=community&room_id=…`, `GET /v1/media/policy` | CIRISServer | **live** — the same calls as CSD-007, in this room |
| the panel: rename, move, withdraw a file you sent | `POST /v1/files/{id}/rename {filename}`, `POST /v1/files/{id}/move {cohort, room_id?, keep_source}`, `DELETE /v1/files/{id}?cohort&room_id` | CIRISServer | **live** (0.5.242), author only — CSD-007's acts, one action with two doors |
| (closure only) households and owned nodes | `GET /v1/families`, `GET /v1/setup/owned-nodes` | CIRISServer | **not called in a room**: the Files card reads them only for a family tab; the route checker's closure follows the shared composable |
| who sees those items | `viewer_duties` / `author_duties` | CIRISServer · CIRISPersist 61.0.2 (#1195) | **at the pin**: only a founder or a delegated holder has a duty in any room; before that tag a `majority` room lists every member, so the items stay unavailable there |
| moderate a message's author | none here — it opens the Moderation form (CSD-065) for the author in this room | — | a moderation event acts on the AUTHOR's key; drawn unavailable with "only a moderator of this room" for a non-moderator. "Report to the room's moderators" is drawn unavailable: no route (CIRISServer#665) |
| a moderator flags a message | `POST /v1/chat/{room}/items/{attestation_id}/flag {class?: reported\|infohazard}` | CIRISServer `src/contacts_chat.rs` (`adopt/edge-v45` `05cbe665`, for 0.5.246) | called — `api/ChatApi.kt` `moderateItem`. Behind `sheet_moderation_flag`; drawn for a holder of `moderate` only (CSD-065 §2.4). Not on a tag yet; not observed on a node |
| a moderator clears a live flag | `POST /v1/chat/{room}/items/{item_attestation_id}/clear` | CIRISServer, as above | called — `api/ChatApi.kt` `moderateItem`. One step, by the version that carries the flag |
| the author (or a reviewer) appeals a flag | `POST /v1/chat/{room}/items/{item_attestation_id}/reconsider {grounds}` | CIRISServer `src/contacts_chat.rs` (`adopt/edge-v45` `e9866938`, for 0.5.246) | called — `api/ChatApi.kt` `appealItem`. Behind `sheet_moderation_appeal`; on the viewer's own flagged message, or anyone's for a holder of `review` (CSD-065 §2.4). Not on a tag yet; not observed on a node |
| a reviewer rules on a filed appeal | `POST /v1/chat/{room}/items/{item_attestation_id}/rule {outcome}` | CIRISServer, as above | called — `api/ChatApi.kt` `appealItem`. Behind `sheet_moderation_rule`; drawn for a holder of `review` while an appeal is `filed` |
| see one flagged message | `POST /v1/chat/{room}/items/{item_attestation_id}/reveal` | CIRISServer (0.5.243) | called — `api/ChatApi.kt` `reveal`; the viewer's own consent, behind `RevealConfirm` (CSD-065 §2.4) |
| a file shown in the chat as an attachment | send `POST …/messages {body, attachment_attestation_id}`; the transcript's per-message `attachment`; the gate `accepts_attachments: true` on the transcript | CIRISServer 0.5.243 (needs CIRISEdge's unreleased consent fix) | **not offered in this client yet** (planned for client 0.5.238): an older node ignores the field and posts the caption without the file, so Attach is offered only where the transcript says `accepts_attachments: true` |

**Wrong host: none.** Every route here is the NODE's, on `:4243`. The three
calls (`startChat`, `listChatMessages`, `sendChatMessage`) take the node URL
from the same active-node provider People uses (`UserChatViewModel.nodeUrl`,
`ChatApi`), never `$baseUrl`, and `UserChatViewModelTest` pins where each goes.
An agent forwards them only from 2.12.1 (CIRISAgent#1213); this surface is not
served by the agent's brain, and the direct node URL works on every agent
version.

**What CC fixes for free, and the client obeys.** persist refuses a
community-scoped promotion unless `attested_key_id == attesting_key_id` and every
`subject_key_ids` entry is the producer (`CohortStandingRefusal::NamedSubject`),
so "both members hold revocation rights" is not expressible on a chat row — the
author alone withdraws their own message. And the read gate is persist's §4.3
predicate, resolved from the directory rather than caller-asserted: a non-member
is refused `GET .../messages` **even when they are the node's own owner**.
Authority over a node is not membership in a cohort, which is the whole point of
the tier and is why `chat.not_a_member` is a sentence the client renders rather
than a case it handles.

## 4. Flow (how)

Sign in; open People, pick a contact, open the chat.

```yaml
expect:
  state: populated
  visible: [chat_transcript, input_chat_body, btn_chat_send, btn_chat_refresh, btn_chat_back]
```

On a room whose peer has never opened it, the transcript carries one system note
and no messages:

```yaml
expect:
  count: {of: "chat_note_*", min: 1}
  count: {of: "chat_msg_*", eq: 0}
  state: empty
```

Type and send; the row comes back as an attestation card:

```yaml
expect:
  count: {of: "chat_msg_*", min: 1}
  text: {input_chat_body: ""}
```

Open a row's details (`ViewDetails` on the hamburger):

```yaml
expect:
  matches: {"chat_msg_*": "scope community"}
```

Try to send into a room you are not a member of:

```yaml
expect:
  state: error
  visible: [chat_refusal]
  absent: [chat_empty]
```

Open a room of more than two from Communities and affiliations › Chats › Communities (CSD-103's
`community_chat_row_*`): the transcript composes with no `POST /v1/chat`, the
header counts the room's members, and back returns to Chats, not to People:

```yaml
expect:
  screen: UserChat
  visible: [chat_transcript, input_chat_body, btn_chat_send]
```

```yaml
do:
  - click: btn_chat_back
expect:
  screen: CommunityChats
```

A row whose body did not open says so in words (`chat_msg_unopened_<id>`
carries the sentence), with the substrate's detail beneath, and the token never
reaches the screen. The flow cannot make a node produce one on demand, so this
is pinned at unit level instead
(`ChatEntryPresentationTest.every_documented_unopened_token_names_its_own_sentence`,
`…a_system_entry_that_did_not_open_falls_back_to_the_detail_never_the_token`),
and §5 disclaims it for the matrix.

## 5. QA plan

**The CSD/5 draft (§2.3), explored on a copy with its fences renamed
(2026-12-02, at registry draft 4 and the model pinned in `packaging/model/PIN.tsv`).**
`check_csd5.py` reaches **1,092 states**, derives 52 tags, and
accounts for every tag literal in `ChatScreen.kt` that carries `_chat_`. The
message send now passes. It fails on what §2.3 lists:

```
FAIL L6 ConfirmSheet withdraw puts a confirm in front of the write `withdraw`, which takes one step
FAIL L6 ConfirmSheet recant puts a confirm in front of the write `recant`, which takes one step
FAIL L6 Action save_replace sends the write `save_replace`, which is confirmed (it widens or has no way back), outside a ConfirmSheet's confirm
FAIL L9 Choice reason is never enabled
FAIL L5 ratchet: adds disabled Actions that draw no reason: refresh, save_replace, send
```

The first two are the screen's (`revise-confirmed`): the author's node keeps
the body, so the dialogs go. The third is the boolean standing until
`by_scope_change` is a decidable arm, after the cut (§2.3). The L9 line is the explorer's limit, not the screen's: an open ConfirmSheet's
only moves are confirm and cancel, so a picker inside the sheet (the optional
reason code) is never explored. CSD-070 avoids it by picking before the sheet
opens. The three undrawn reasons need `en.json` keys before adoption. No TLA+
module is committed for a draft; TLC is run when the card is adopted.
Read from source, not observed on a node: every `where:` clause. Observed on a
0.6 node: the facts of §2.4.

**0.5.218 and CIRISServer#698.** #698 is open. Its measurement on the 0.5.218 tree (edge v33.1, synthetic trust root) keyed the pair room in ~7 s with peers still ADVISORY and saw no `SignedTransportDestination` failures, so the half of #698 this flow fails on is probably release-bound and may clear with the 0.5.218 binary — unconfirmed on a released binary. On 0.5.218 a pair room does not exist after one side's `POST /v1/chat`. The CREATOR's open answers `invited`; the room is open only after the JOINER's own `POST /v1/chat` (or an accept) and the creator's widening. The draft flow therefore needs its peer side to open the chat too (the two-node fixture's peer must call `POST /v1/chat` for the leg's person) and must expect `chat_pair_waiting` on the side that opens first. It stays in drafts until it has run against a released 0.5.218 node. The waiting states, the legacy (no `state`) path, and the accept/decline wire are pinned at unit and wire level instead: `UserChatViewModelTest` (`theOpenerOfAnInvitedRoomWaitsForThemAndReadsNoTranscript`, `theRoomBecomesANormalRoomWhenTheyAccept`, `theInviteeWhoAcceptedIsJoiningEvenWhenTheNextAnswerSaysAwaitingInvitation`, `a0_5_217AnswerWithNoStateBehavesExactlyAsBefore`), `PairRoomInvitationTest`, `Server218ChatEvictWireTest`.

Spec complete and flow written (`testing/flows/drafts/csd-091-user-chat.yaml`, floor `>=0.5.225`, `fixture: two_node`): it enters the room from People by `btn_contacts_chat_${PEER_KEY_ID}` and asserts the peer's message by its attestation id (`chat_msg_${MESSAGE_ATTESTATION_ID}`), not a class count a system note could satisfy. It CANNOT go green on the released line: two unconferred v0.5.217 nodes never key the pair room (peers admitted ADVISORY, frames fail the SignedTransportDestination check), so no message crosses and `a_room_with_history` fails naming why (`evidence/blocked_upstream.tsv`). On Linux desktop the entry, composer and refresh steps pass; history fails as stated. **It stays in `drafts/`:** `a_room_with_history` fails on every leg for the upstream reason above (CIRISServer#698), so promoting it would redden the matrix for a defect the client does not have. It moves when the leg's node can key a pair room.

**Platforms.** All five for the transcript and the refusals; **two nodes** for
anything that involves the other side, which `testing/gate/node_fixture.py` does
not produce. A single-node suite can open a room, watch it sit in
`awaiting_peer`, and assert that the note renders and the send is refused — which
is most of what this card claims and none of what a conversation is.

**On a phone the composer owns the bottom edge (CIRISClient#186).** Below
the 900 dp rail the shell hides its circle bar (`shell_bottom_bar`) on this
screen — `screenHostsComposer` in `CIRISApp.kt` names Interact and a user/pair
chat — and keeps the top bar and the one back. The screen's own content pads by
the soft keyboard (`composerImePadding`, `ui/shell/ComposerInsets.kt`), not the
whole app, and the transcript scrolls to its newest message when the keyboard
opens. At rail width nothing changes. Pinned headless at 360 x 640 dp with a
300 dp keyboard: `ChatComposerOnPhoneTest`. **Not verified on a device:** iOS
was not built for this check, and Compose iOS's default
`OnFocusBehavior.FocusableAboveKeyboard` pans the view only when the focused
field would still be covered; with the inset applied it should not be.

**`input_chat_body` is drivable.** The composer registers
`rememberTextInputDriver("input_chat_body", …)` beside the `OutlinedTextField`
(`ChatScreen.kt`), so `/input` types into the draft the ViewModel owns.

**Not driven on the matrix: a locked row.** A row with `unopened_reason` needs
the far side's content to be absent or sealed to another reader, which the
single-node fixture cannot stage; its rendering is pinned at unit level (§4).

**The two buttons, by contrast, get it exactly right.** `btn_chat_send` and
`btn_chat_refresh` use `testableWithHandler` — which registers for automation
*without* adding a clickable — and the handler re-checks the same predicate the
Material `enabled` gates (`ChatScreen.kt:181`, `:313`). The reason is written at
both sites: `testableClickable` appends an UNCONDITIONAL clickable, so a
`/click` fires whatever `enabled` says, and a message is an attestation — the
duplicate is irreversible. This is the pattern CSD-082/083's `btn_next` is
missing, on a screen where the consequence is worse.

**`UserChat` is missing from the gate's own unreachable list, and that list is
dead code.** `FLOW_ONLY` (`testing/gate/screen_atlas.py:41`) names eleven
screens; `UserChat` is not one of them, and `"Manage"` is, though no
`Screen.Manage` exists in `CIRISApp.kt`. Neither omission is caught,
because the branch that reads the set (`screen_atlas.py:261`) sits inside a loop
over `nav_map.build()` — and **not one of the eleven is reachable by nav_map**,
so `if screen in FLOW_ONLY` never matches and the `[FLOW]` line it prints is
never printed. The set's only live effect is the `flow_only` array written
into `docs/atlas.json`, which is therefore a hand-maintained claim about coverage
rather than a derived fact — which is how it carries a screen that
does not exist and misses one that does. **Fix:** derive it as
`_screen_classes() - set(hops)`, the same subtraction `check_csd_v3.py:66-84`
already performs to validate a `flow_only:` surface. Then `Manage` disappears
and `UserChat` appears, both without an edit.

**Not tested here.** Delivery to the other member (two nodes); the MLS handshake
completing (`chat.state.ready` arrives when the peer's row replicates, on the
mesh's cadence); the entry-epoch guard, which the ViewModel documents at length
(`UserChatViewModel.kt:62-91`) and states plainly is **not pinned by a test** —
it takes a concrete `CIRISApiClient` rather than an interface, so the race cannot
be driven without a refactor; the long-press gesture (no `/long-press`); the
16 KB refusal at the wire, since the button gates it first.

**Stated limit.** This screen shows that a message was signed, by whom and for
whom — it does not show that it was *delivered*. `POST` returning is a local
commit plus a promotion; reaching the other member is anti-entropy's job and
nothing on this surface reports it. Until a delivery receipt exists
(`delivery_receipt:{stream_id}` is a registry family and no route carries it
here), the honest sentence is that one, and this CSD says it rather than letting
a sent bubble imply arrival.
