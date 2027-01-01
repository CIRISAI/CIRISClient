# CSD-091 — User chat (one room, two people, every message an attestation)

**CSD**: CSD-091 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.3; three controls sit under a draft fence, §2.3 says why) · **Origin**: the Locked Spec, leftovers
**Flow**: `testing/flows/drafts/csd-091-user-chat.yaml` (floor `>=0.5.225`)
**Reads with**: CSD-134 (calls, which this card's header will start), CSD-005 (People, where a pair room starts), CSD-103 (the Chats tab that lists rooms), CSD-006 (the receipt every row carries), CSD-107 (Where is this file, on a row that is a file)

```yaml csd:stage
stage: building
day_one: true
owner: CIRISClient
```

## 1. Mission (why)

**Two people talk, and the transcript says what each message IS — who signed it,
who wrote it, who can see it, and whether it still stands.** Serves
**Contextual Integrity**: the room is a two-member community, its messages are
`cohort_scope: community`, and the same `consent:replication:v1` grant that makes
someone a contact (CSD-005) is the edge the message travels on. (Not on a node that names
`contacts:remove-ends-contact`, 0.7.7: there the chat outlives the contact, §2.3, 5.) Take the grant
away and the room still renders and nothing can leave it — which is why
`POST /v1/contacts` and `POST /v1/chat` are one story and a 0.5 node refuses a chat
with a non-contact by name (`chat.not_a_contact`; a 0.6 node has no contact test, §2.4).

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
screen: UserChat                  # `data class UserChat(...) : Screen()` (CIRISApp.kt)
scopes: [agent, family, local_community, global_communities, global_commons]
entry: "two doors (CSD-149 §2.11). (1) A row of the Chats list (CSD-110, `ChatsScreen`): a pair row opens through its contact, a room of more than two opens BY ID. (2) A contact's Open chat on People (CSD-005)"
exit: "back to WHERE THE ROOM WAS OPENED FROM — `Screen.UserChat.from`, Contacts or the Chats list (CIRISApp.kt — the back map, the arm's `onBack`, and the shell's legacy map all read it); `screenToSurface` keeps THAT surface lit while the room is open — a chat is a leaf of the surface it was opened from, not a destination beside it. Until this review all three sites hard-coded `Screen.Contacts`, so a room opened from Chats went back to People"
```

**Placement, resolved.** A chat is a row of the one Chats list (CSD-110;
CSD-149 §2.7: `destination_chats -> row_community_chats_room.<room>`). A pair
room is `tier: community` on the wire, so its row carries the Communities circle
on the substrate's backing and not by a client guess;
Contacts keeps the "start one" move, because starting a pair room is
`POST /v1/chat` with a contact's key and that key lives on the People row. The
same list holds the AI assistant's conversation (where one is attached) and
notes to self; no row is in Family or Everyone yet, which is a fact about the
wire (no family-tier room read; a pair room is never `federation`), not a gap
in this card.

**A room of more than two opens by its id, and never through `POST /v1/chat`.**
`start_chat` is "the two-member community for (owner, contact)" and refuses
anything else; `GET /v1/chat/{id}/messages` and `POST /v1/chat/{id}/messages`
serve an N-member room by id (CIRISServer#594: `list_room_messages`, and
`send_message`'s roster branch — on `main` 0.5.217 at `src/contacts_chat.rs:3592`
and `:2910`, on `integ/0.5.218` at `:4051` and `:3363`).
`enterRoom(communityId, name, memberCount)` enters by id, and the Chats row
opens it (`UserChatViewModelTest.aRoomOfMoreThanTwoIsEnteredByItsIdAndNeverThroughPostChat`).
**Names, never keys (CIRISClient#406).** The chat's title is the other person's name (the node's
served name, then a saved one), else "Someone you haven't named yet"; the line under it is "You and
{who}" with "someone you haven't named yet" in place of a name, never a key fragment ("9UyQcGYmCA7x…").
A room with no name is titled "Chat", never its id. A message card's header is WHO SAID IT ("You",
the person's name, "Your agent"), never the 64-hex row hash, which stays in the details the card opens
and in its tags. "attested by" names the device that carried the message: "your laptop" when this
person named it, "your device" for a message they sent, "{person}'s device" for someone else's,
never its key. The rule is checked by `packaging/check_no_raw_ids.py` (a urn, key id or 64-hex in a
title, a header or a sentence fails; `packaging/raw_ids_baseline.json` is its ratchet).

**The words can be selected and copied, across messages (CIRISClient#586).** The transcript
(`chat_transcript`) is one selection, not one per bubble: drag over several messages and copy,
and what is copied is what the rows show, the sender line, its time and the words; a card's
kind badge, trust badge and menu are not in it. Select-all then copy gives the whole
conversation in order, not only the rows on screen: the list draws the visible rows only, so
on a keyboard (Ctrl+A, Cmd+A on a Mac or an iPad, then Ctrl+C or Cmd+C) the copy is built from
every row of the timeline (`ChatTranscriptCopy.kt`), one "who · when" line and the words per
row. A click or a drag, or any other key, ends that and the selection copies itself. On a
phone, Android and iOS, a long press on a message's words starts the selection with handles
and the platform's Copy and Select all; there Select all reaches the rows drawn on screen, as
the platform's own selection does, and the whole-conversation copy is a keyboard's.

The header's member count comes from the room row (`GET /v1/communities`),
because the transcript carries no roster and the only read that returns one is
the pair-only open. Creating a room, adding to it and leaving it are CSD-102's
routes, not this card's.

```yaml csd:shows
registry_sha256: 2143184473b97c5f807422276788a54a78a41798e68b720decd4dea968e125da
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
    renders: "the '(moderator)' badge beside the author, its own tagged element, in a room of more than two only: a two-person chat has no one to moderate, so it is not drawn there (CIRISClient#406). RESERVED — the client reads the duties the node resolved from the live `delegates_to` chain (`author_duties`). Moderation is a duty, not a role: a plain member holding a scoped delegation moderates, and a roster founder with no live chain does not"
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
  - ceg: x_private:room_label
    use: display-only
    type: string
    example: "The plot"
    renders: "what this person calls the room (CIRISClient#380, server 0.6.7+). The title follows the room's own row once it is read: this person's `label`, else the room's name. In a room of more than two whose row carries a `label` member (null counts; that member is what says the node takes one, never a version string) the top bar offers Rename (`btn_chat_rename`), which opens one sheet (`sheet_chat_rename`): the room's name, a field (`input_chat_rename`) that starts from this person's own label and is empty when there is none, 'Only you see this name. Up to 64 characters.', Save name (`btn_chat_rename_save`) and Cancel. Save sends `PUT /v1/communities/{community_id}/name {display_name}`; an empty name sends null and clears the label. No confirm: the label stays on this node and nothing is sent to the room. A refusal keeps the sheet open with the node's reason (`txt_chat_rename_refusal`). A two-person chat offers none: it is named by naming the person, on People (CSD-005). A rename every member sees has no route: the room's shared name is the one its founding states (`src/names.rs`), 0.6: pending (CIRISServer)"
    tag: btn_chat_rename
  - ceg: x_private:room_gone
    use: display-only
    type: "enum[left,removed]"
    example: "left"
    renders: "the person is no longer in this room (server 0.6.10): the room's routes on their node answer 404 `community.left` (the node holds their own resignation) or 404 `community.removed` (it holds the room's removal of them), final and with no `Retry-After`. The open room says the reason's own line in the refusal block, 'You left this room.' or 'You were removed from this room.', with no detail under it (the node's English names the room by its id), never a generic error and never a load that does not end; the room is not read again by itself. A message sent into such a room is held as not sent with the same line and offers Remove and no Try again; nothing is retried. Limit, the server's: the reason is read from rows on the answering node, so a second device that has not yet received a resignation made on another device answers `community.not_found` (which the 0.6.6 fallback retries for about 40 s) until the row arrives, and `community.left` after"
    tag: chat_refusal
  - ceg: x_private:unsent_message
    use: display-only
    type: string
    example: "Not sent"
    renders: "a message the node refused, held at the end of the conversation, above the composer (CIRISClient#371): its words, then 'Not sent' and the node's reason for the refusal (its `reason_id` localized; its English detail when the bundle has no line), then 'Try again' (`btn_chat_unsent_retry.<id>`) and 'Remove' (`btn_chat_unsent_remove.<id>`). While the node says 'not yet' and the send is tried again by itself, and during a 'Try again', it reads 'Sending…' and offers neither. Nothing was written, so Remove withdraws nothing. A refusal is never a banner over the room and never loses the words. Each refused message is its own row; they belong to the room and are there on coming back to it, for as long as the app runs (they are not stored)"
    tag: "txt_chat_unsent.*"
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
  - ceg: x_private:contact_request
    use: display-only
    type: "enum[sending,not_sent,not_known,waiting_for_them,open]"
    example: "not_known"
    renders: "a pair whose first open is out, did not leave or may not have, in the words the person's row on People says it in (CSD-005 `contact_request`, one value and one drawing; CIRISClient#646). Under the progress mark: 'Your request is being sent.'. In place of the refusal's own words: 'Your request hasn't been sent yet.' with the node's reason by its id, or 'Your request may not have reached {who} yet.' after no answer or an answer that could not be read, each with Try again. A refused invitation (`invitation_refused`) is the same line above the room. A pair the lists already say is open keeps the plain no-answer sentence"
    tag: chat_refusal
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
empty:     {tag: chat_empty, renders: "for a pair: 'No messages yet. What you write here is encrypted for the two of you.'; for a room of more than two: 'No messages yet. What you write here is encrypted for the members of this room.' (it doesn't say that nobody else reads along: an owner can lend a sign-in that may read chats on their own device, and a member can be an AI assistant) Rendered ONLY from an answered read, so an unstarted conversation and a refused read are two observations"}
loading:   {tag: chat_loading, renders: "a bare progress affordance, on every read the person asks for (opening the chat, Refresh, Try again), and without the last answer's rows; `transcriptLoaded` tells 'empty' from 'not asked yet'"}
error:     {tag: chat_refusal, renders: "the bundle's sentence for the node's typed `reason_id`, alone, in an error container above the transcript (the node's own words only where the bundle has no sentence for it), and NO `chat_empty` under it. `chat.not_a_contact`, `chat.not_a_member` and `chat.message_too_large` each name a different next move and would otherwise all be red text. A node sends `chat.not_a_member` since 0.7.7, for a room it holds that this person is not in; an older one says `community.not_found` there, which has a line of its own. There is no `chat.empty_message` here: the composer never sends an empty message (Send is disabled on a blank draft with nothing attached, and `send()` returns without asking the node)"}
waiting:   {tag: chat_pair_waiting, renders: "a pair room between its two steps (0.5.218): who it waits on and what happens next, as a StateBlock (the HOLD glyph; SYNC while joining), never `chat_empty` and never `chat_refusal`. No composer: every waiting phase clears when the OTHER side's row arrives, and the screen looks again 15 s after the last answer (`recheck`, §2.3.1); the top bar's refresh looks now. What §2.3.1 offers in it is offered there and nowhere else. An invitation that did not reach them is not waited for: that is `refused`, and nothing of this is drawn (§2.4)"}
```

**A room that isn't ready is not an error.** On 0.5, sending into a room whose
handshake has not completed returns `503` with `reason_id = chat.state.awaiting_peer`
(CIRISServer `src/contacts_chat.rs:2986-2996`), and the server's own
`converges_on_its_own()` says that state resolves with nobody doing anything.
The message is not put under a banner: it is held at the end of the conversation, "Sending…"
while the client tries again by itself and then "Not sent" with the reason (§2.3, `send`). One
message at a time goes out in a chat, and no other chat waits for it.

**History and revisions.** A message's ⋮ offers History: its lifecycle — the
original, then each replacement, withdrawal or recantation, with who signed it
and when (`GET …/history`; on a node without the route, the row's own record,
marked incomplete, never a one-row history). On 0.6 (edition 2) the route is
retired, so the item is not drawn at all. Replace puts the text back in the
composer (`chat_editing_banner`) and Send writes a supersede. One that was refused, or
got no answer, while the person was in another chat, or was writing something else in
this one, is no message and so no "Not sent" row: its words wait, and go back into this
chat's box, with the message they change and what became of them, when the chat is next
opened or refreshed with that box empty. Withdraw and
Recant take one step, with no question first: the screen sends the act and then
says, in a note the person dismisses (`txt_chat_revise_note`,
`btn_chat_revise_note_dismiss`), what it did (the transcript's `withdraw_effect`,
§2.3.1). On a 0.5 node the optional reason code (visible to everyone in the room) is
picked in the message's own menu: one item per code
(`mi_chat_withdraw_<code>_<id>`, `mi_chat_recant_incorrect_<id>`), and the plain
item sends none; on a 0.6 node no reason is sent. All three are enabled only where
the row's `viewer_ops` lists them.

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

### 2.3 The screen as a function of its inputs (CSD/5)

The three blocks below are the chat screen as a function of one read (the room),
what the person has typed, and one write (a message). `packaging/check_csd5.py` walks
every state they allow and checks the thirteen laws in each (`FSD/CSD5.md`). Each
write's `confirm:` is CC's reading of L6 (CC 4.5.13), pinned in
`packaging/model/PIN.tsv` and `packaging/csd5/PIN.tsv` (registry draft 4); the message
send passes the gate as written. **Three controls are held out of the gated blocks,
under a `csd5-draft` fence, for reasons that are not the pin's** (the fence's ids
are what the gate reads, and §5 has its lines):

1. **Replace.** Its cell widens `by_scope_change`. A decidable arm for that comes
   after the cut (CIRISConstitution, 2026-12-02). Until then the boolean stands and
   never under-states, so Replace is confirmed in the model, and the owner ruled
   (2026-12-02) that Replace stays confirmed until after the cut. The ruling spoke of
   the Files card's Replace; it did not speak about editing a message's text, so the
   model's cell is what the card says. The screen sends the edit in one step, so the
   gate refuses it, it stays under the fence, and the mismatch is the gap
   `replace-unconfirmed`. Owner: CIRISConstitution, for the arm.
2. **Replace stays under the fence on its own.** Withdraw and Recant, which the
   draft once held here too, are one step in the screen and gated below.
3. **The open room reads itself again (Eric, 2026-12-06: it is "supposed to refresh
   itself").** While an open room is on screen, 5 s after the last answer the transcript is read again
   (`GET /v1/chat/{community_id}/messages`), and the room's files: on 0.6 every time, because
   its transcript has no file rows, so a file added or held changes nothing in it; on 0.5
   when the messages changed. A held file's name so leaves the chat, a copied conversation
   and the open files panel (`FilesViewModel.follow`) with that read. While a call is on screen with its chat closed, the
   messages alone are read, for the count on the call's Chat control (CSD-134 §2.8); opening the chat reads the files too. One read of a room's files is
   open at a time, shared by the chat and its files panel, and never one from before a flag, a
   reveal, an upload or a removal. Nothing is drawn for the read: no spinner, and the transcript stays. The
   answer is shown only if the same room is still open and it differs from what is
   shown. A quiet read that fails or is refused draws nothing and keeps the transcript;
   it is logged. One that is answered after a read that failed shows the conversation again
   and takes that failure's line away. It stands back while the room's own read, a send, an edit or a
   withdraw is out, and one runs at a time; a slow answer lengthens the wait to as long
   as it took, up to 30 s, and an answer from before a message was sent is dropped for
   the read after it (CIRISClient#647). **A read the person asks for** (opening the chat,
   Refresh, Try again) is not quiet: the room is loading until the answer is here, without
   the last answer's rows, and a failure is said. The reader's place in the conversation is
   kept over it. **The read after the person's own act** (a message sent, changed or withdrawn) keeps
   the rows while it is out, and one that fails is said, with no rows. A pair room that is still joining keeps its own
   recheck, 15 s after the last one answered. The same screen serves a community room (CSD-110).
4. **Send and Refresh draw their reasons** (`txt_chat_send_reason`,
   `txt_chat_refresh_reason`). Send is on only in an open room whose read was answered, with
   something to send. Its reason says which of these it is: the room is being read
   (`mobile.state_loading` on the first read of a visit, and `mobile.chat_refresh_reason_loading`, which says
   "again", on a later one; Refresh says the same); its read was refused, by that refusal's own sentence, or the
   room isn't open (`mobile.chat_send_reason_room_not_open`); there is nothing to send
   (`mobile.chat_input_hint`, which the empty field says itself); the message is too long. A held message's Try again is off in the first
   two cases, and says the same. The edit's Send reason
   (`txt_chat_save_replace_reason`) sits with Replace under the fence.
5. **The contact is removed and the chat stays.** On a node that names
   `contacts:remove-ends-contact` (0.7.7), a chat of two whose contact ended is a room
   from then on (`UserChatViewModel.contactEnded`): reading, writing, files and leaving
   work by the room's id. Open at that moment, it stays as it is, with its words, its
   draft and a message on its way. `POST /v1/chat` is not asked again for that person,
   by Try again either, because it founds
   and invites, and would ask them back. Call stays, as the room's call: it names the
   room and never the contact. A contact has ended when a contacts list that named them
   no longer does (`ContactsViewModel.endedContacts`), here or by a removal on another
   device; a list that was not read says nothing. Added again, the chat is opened
   through the contact again, in the same room.

| write | confirm | why | the pinned table | the screen |
|---|---|---|---|---|
| a message (`chat:*` attest, `scope: community`, `entered_at: community`) | **false** | a message typed in a room's composer, at that room's scope, does not widen. It widens when the row is placed at another scope than the surface it was entered on: sharing from Just me into a room, forwarding to another room | `confirm: if_widens`, `widens: by_scope`, and `by_scope` is read from where the row is entered (the table's `widens_when`): false here. The card and the pin agree | one step. Not a code gap |
| Withdraw, Recant (`chat:*` withdraw / recant) | **false** | a way out takes one step unless the same press destroys the person's only copy (CC 4.5.13). It does not: the author's node KEEPS the body, on 0.5 and 0.6 (CIRISServer, 2026-12-02). The `withdraws` / `recants` composer row targets the original; only file rows are byte-cut | `confirm: false` | one step, from the message's menu, then a note that says what it did. Not a code gap |
| Replace (`chat:*` supersede) | **true in the model**, until the arm exists | the body is kept (a `supersedes` composer row targets the original), and the same room at the same scope does not widen, so the reading could be one step. `by_scope_change` as a decidable arm comes after the cut (CIRISConstitution, 2026-12-02); until then the boolean stands | `confirm: true`, `widens: by_scope_change`, read by the boolean | one step: the gap `replace-unconfirmed`. Over-confirmed in the model for a replacement at the same scope until the arm exists |

**An open belongs to the app, not to this screen (CIRISClient#646).** Leaving the chat,
opening it again or opening another one used to cancel the `POST /v1/chat` that was out, and
the node's work ended with the connection. Now the screen joins the one request the app holds
for that person (`ContactOpens`; CSD-005 §2.1 has its rules and its log lines) and stops only
its own waiting. A late answer updates what is known of that person and is never drawn in
another room: the entry that asked is checked before anything is published
(`UserChatViewModel.entryEpoch`). `request_retry` is Try again: under a
request that did not go it sends it again, and under a room's read that failed or was
refused it reads the room again. Pressed while the page's own look is out, it waits for that
look, and is sent unless the look found the chat. It is not offered once the node said the
person is out of the room. **Where the node keeps the request** (`contacts:connect-request`, since server 0.7.7;
CSD-005 §2.1) the open says `connect_request: true` and can answer 202 with `community_id: null`
and the `request`: there is no room yet. The waiting block then says the request's own line, with
Try again and "Cancel this request" where the node still can, no composer, and the 15 s look that
a waiting room already has. An answer that can't be read, or one with neither a room nor a
request, is "may not have reached".

**A room can become a contact's chat while it is open.** A room from an invitation that was not
proven (CSD-109) is an ordinary room with no name of theirs, until the node proves who invited;
then the same room is the chat with that contact. A room entered by its id has its own row read
again every sixth poll (30 s), and only its title follows. 
**The open chat can go by another id, and it is the same chat.** Two people can have had several
rooms, and a node with `chat:one-per-person` (0.7.8) gives them as one chat,
whose id can change. When an open, a read, a send or the room's own row answers another
`community_id`, the app takes it without a word (`UserChatViewModel.adopt`): the messages, the
draft, the attachment, the messages held as not sent and the place in the list stay, and what is
asked next names the new id. A message or a file from an older room is put where its time belongs.
The list moves to the end only for a row that is new at the end.

**What is not promised.** Both people end in one room once both have updated and their rows have
arrived. With 0.7.7 or older on the other side that cannot be said, and this side then still shows
everything in one chat. So no sentence says "always one chat" without "once both have updated".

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

**The sheet is CSD-110's** (`StartChatSheet`: who can read it, what changes, who signs, and under
them the way back), for New chat and for a contact pressed on People alike. The way back it names
is the one there is: "You can leave this chat at any time." An invitation that was sent can't be withdrawn
(§3), so the sheet doesn't promise that.

**Opening a chat never founds one.** This screen used to send `POST /v1/chat` whenever a chat was
opened, read again or returned to, and that route founds a chat and invites the person where the
node holds none. On a second device whose rows had not arrived, a tap invited somebody. Now it
looks (`ContactOpens.look`; CSD-110 §2.0 has the question and its answers) and enters the chat by
its id. These send `POST /v1/chat`, and nothing else does (`OpenWhy`,
`NobodyIsInvitedUnaskedTest`):

| the press | where it is said that it invites |
|---|---|
| the start sheet's confirm | on the sheet |
| adding a person, accepting their contact request | beside the button, and on the sheet (CSD-005, CSD-109) |
| Try again under a request the person made | the request's own line. With no such request it is not sent |

One exception, which is no press and founds nothing: on a 0.5 node the opener's own `POST` is
what seats the other person once they accepted, and the pair's id is made from the two people. So
there, and only for a pair already known to wait, the 15 s ask is still that `POST`
(`OpenWhy.FINISH`).

**An invitation is accepted by its own route**, `POST /v1/self/invites/{proposal_id}/accept`,
once, when this screen opens from the accept sheet (CSD-005): that one and no other.

**What the look says instead of a chat**, in the waiting block, with Look again: there is none
yet; it isn't known yet; this device is still getting the chats from the other device; they
invited this person. Where there is none, or this person's own invitation ran out, Start chat opens
the start sheet here too. An answer that says nothing about a chat already on screen takes nothing away.

**Every wait has an end.** After two minutes on screen (`WAIT_SAYS_MS`) a wait's second sentence
becomes "This is taking longer than usual. You can wait here, or leave and come back later." and
Look again is offered. It asks and sends nothing. Leave stays. This holds for joining, for waiting
for them to accept and for their side to start. A request the node keeps has its own line with
Cancel, and one that did not go has Try again; neither is asked again by itself.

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
others, and never that the retraction cannot be undone. Only a file row is
byte-cut.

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
it says the body is kept. This device says which (CIRISServer c04e9b6f, pushed, not
run here): `GET /v1/chat/{id}/messages` carries a top-level
`withdraw_effect: {message, file}`.

| `withdraw_effect` | `message` | `file` |
|---|---|---|
| persist 62.0.2 (a 0.5 node, and earlier 0.6 pins) | `body_kept` | `bytes_cut_at_author` |
| persist 62.0.3 (the re-pin; what `eb88049b` sends, hard-coded) | `words_removed_except_signer` | `bytes_removed_except_signer` |
| absent (a 0.5 node) | read as `body_kept` | read as `bytes_cut_at_author` |

Any other value is unknown, and the screen says a cautious sentence after the act
(it claims neither that the words were removed nor that they were kept); it asks
nothing first. The file half is CSD-007's, and it **keeps its confirm whatever `file` says**
(the owner, 2026-12-02: file withdraw and file Replace stay confirmed until after
CIRISConstitution's cut). Only a MESSAGE withdraw is one step.

**A call's opening row.** On 0.6 the transcript carries a row with
`dimension: chat:call:v1` and no words. The screen shows it as a line,
"{who} started a call" (`mobile.call_notice`). The screen model has no
transcript entry kind for it yet, so this is **uncited**; CC adds the kind with
its join work and the card cites it then. The line's tag is
`note_chat_call.<attestation id>` (`CallNoteRow`, `ChatScreen.kt`); `csd:view`
in §2.3 names it `call_note`. The server owner says a `chat:call:v1` entry does appear in the transcript, with a null `body`, and the room read carries a `call` summary beside it (§2.4); not observed on a node.

Declining a pair-room invitation is also a way out, one step; that press is on
People (CSD-005). §5 has the model's count and every line the gate fails on.

The surface id is the flow's, `chat`, so the derived tags are the ones the
Kotlin already draws wherever they can be (`btn_chat_send`, `input_chat_body`,
`btn_chat_refresh`, …). The one Send button is two acts, `send` (gated) and
`save_replace` (under the draft fence), because it writes two different rows. The room is one read,
`room`: for a pair it is the look (§2.3.1) and then, once the pair is open,
`GET /v1/chat/{id}/messages`; for a room of more than two it is the `GET` alone
and its phase is always `open`. Opening a pair the first time also founds the
room and proposes the other person (a `membership:{stage}` row). That press is
on People (CSD-005), not here, so it is not a write of this model; what it must
be is in §2.3.1. The moderation
items under a message's ⋮ (CSD-065) and the files panel's own acts (CSD-007) are
not followed.

```yaml csd:inputs
context: []
local:
  draft:         {type: text}
  attached:      {type: bool}
  files_open:    {type: bool}
  # The chat's ⋮ is open. What it holds is pressed in there.
  menu_open:     {type: bool}
  write_refused: {type: bool}
  # A message the node refused is held at the end of the conversation as "Not sent", with the node's reason,
  # "Try again" and "Remove" (CIRISClient#371). The code holds each refused message; the model holds whether any is.
  unsent:        {type: bool}
  # What the node said to the last send it refused. Two of its reasons are final (server 0.6.10) and are named,
  # so each is a case: the person left the room, or was removed from it. The held message says that line and
  # offers no Try again.
  send_result:   {type: enum, values: [none, refused], keyed_on: reason_id, reasons: [community.left, community.removed]}
  # what a withdraw or recant did, said after it and dismissed by the person (txt_chat_revise_note)
  revise_note:   {type: bool}
  # CSD-065's reveal confirm for a withheld row, drawn over the transcript
  revealing:     {type: bool}
  # A wait has been on screen for two minutes (`WAIT_SAYS_MS`): it says so and offers Look again.
  waited:        {type: bool}
reads:
  room:
    of: []
    via: {verb: GET, path: "/v1/chat/{community_id}/messages"}
    # The two refusals that are final (server 0.6.10): the person left, or was removed. Named so each has a case.
    reasons: [community.left, community.removed]
    carries:
      # A typed refusal (chat.not_a_member, community.not_found, …), on the open or the read.
      refused:        {type: bool}
      # pairPhase (models/chat/UserChat.kt) from POST /v1/chat's `state`; always open for a room of more than two.
      # A 0.6 opener's answer carries no `state` at all (src/communities.rs start_chat), which is read as open.
      # `none`, `getting`, `not_known`: the look found no chat to enter (§2.3.1).
      phase:          {type: enum, values: [open, invited, joining, awaiting, none, getting, not_known]}
      # 0.6 (src/communities.rs start_chat): `invitation_refused: {reason_id, error}` on the opener's answer,
      # null when the invitation left. The client reads it (ChatCommunity.invitationRefused) and holds its
      # reason id for the room (UserChatViewModel.inviteNotSent).
      invite_refused: {type: bool}
      # the transcript names at least one message
      any:            {type: bool}
      # The transcript names a row that is not a plain message, or a message that carries a line of its own: a
      # system note, a file's row, a call's opening row, a duty badge, an unopened body, a moderation note, an
      # attachment, a file inside the message, an answer to another message, a withheld row. The model does not say
      # which (as CSD-005's `flagged`). A transcript of plain
      # messages has none, and draws none of them.
      extras:         {type: bool, facet: data}
      # a row's `viewer_ops` lists supersede, withdraw and recant (author-only, live-only; 0.6 sends it)
      ops:            {type: bool}
      # the transcript says `accepts_attachments: true` (0.5.243; a 0.6 transcript has no such member)
      attach:         {type: bool}
      # the node answered edition 2 (GET /v1/federation/conformance): a 0.6 node
      v62:            {type: bool}
      # Server 0.6.10: the person is no longer in the room. 404 `community.left` when this node holds their own
      # resignation, 404 `community.removed` when it holds the room's removal of them. Final, no `Retry-After`,
      # on every member route of the room (the read, the send and the others behind the membership check).
      # The reason is read from rows on THIS node: a second device that has not yet received a resignation made
      # elsewhere answers `community.not_found` until the row arrives, and then `community.left`.
      gone:           {type: enum, values: [here, left, removed]}
    where:
      # Being out of the room is a refusal of the read, by one of those two ids.
      - "room.gone = here or room.refused"
      - "not room.refused or (room.phase = open and not room.invite_refused and not room.any and not room.ops and not room.attach)"
      # No transcript is read until the pair is open (UserChatViewModel.openPair).
      - "room.phase = open or (not room.any and not room.ops and not room.attach)"
      - "room.any or not room.ops"
      - "room.any or not room.extras"
      # 0.5.218 sends `invited` with a refused invitation never. A 0.6 opener's answer has no `state`, so it is open; a
      # later look finds the person alone in the chat, which is `invited`, and what the node said about the invitation stays.
      - "not room.invite_refused or (room.v62 and room.phase in [open, invited])"
      # A 0.6 node's look never says that the other side starts it. Its transcript has no `accepts_attachments`.
      - "not room.v62 or (room.phase != awaiting and not room.attach)"
writes:
  # DELETE /v1/contacts/connect-requests/{request_id} (CSD-005 `cancel_request`): the node stops trying. No row.
  cancel_request: {via: {verb: DELETE, path: "/v1/contacts/connect-requests/{request_id}"}, sends: [], row: null, confirm: false, observed_by: room}
  # A message typed in this room's composer, at this room's scope, does not widen, so it takes one
  # step (L6; the pinned table's `widens_when`): placed at the scope of the surface it is entered on.
  send: {via: {verb: POST, path: "/v1/chat/{community_id}/messages"}, sends: [draft, attached], row: {family: "chat:*", verb: attest, scope: community}, entered_at: community, confirm: false}
  # "Try again" on a held message: the same words to the same room, by the same route (CIRISClient#371).
  send_again: {via: {verb: POST, path: "/v1/chat/{community_id}/messages"}, sends: [unsent], row: {family: "chat:*", verb: attest, scope: community}, entered_at: community, confirm: false}
  # One step (CC's cell, and the owner, 2026-12-02): no sheet in front. The author's node keeps the body.
  # On a 0.5 node the person may have picked a reason code in the message's menu: each code is its own
  # menu item and so its own press; a 0.6 node reads none, and the screen sends none.
  withdraw: {via: {verb: POST, path: "/v1/chat/{community_id}/messages/{attestation_id}/{op}"}, sends: [], row: {family: "chat:*", verb: withdraw, scope: community}, confirm: false}
  recant:   {via: {verb: POST, path: "/v1/chat/{community_id}/messages/{attestation_id}/{op}"}, sends: [], row: {family: "chat:*", verb: recant, scope: community}, confirm: false}
  # POST /v1/chat/{id}/items/{item}/hide (0.7.7): this viewer's own choice to see a held message is withdrawn. For them alone.
  hide:     {via: {verb: POST, path: "/v1/chat/{community_id}/items/{attestation_id}/hide"}, sends: [], row: {family: "view_consent:{class}", verb: withdraw, scope: community}, confirm: false}
  # POST /v1/communities/{id}/leave: this person's own resignation, membership:{stage} attest at stage
  # resignation. The pinned cell is confirm false there (CC 4.5.13: a way out), as CSD-102's leave.
  # Every room the app lists, a two-person chat included: a person can always leave a room (the owner's
  # ruling, CIRISServer#1071), so no last-founder refusal is keyed.
  leave:
    via: {verb: POST, path: "/v1/communities/{community_id}/leave"}
    sends: []
    row: {family: "membership:{stage}", verb: attest, scope: community}
    entered_at: community
    stage: resignation
    confirm: false
    observed_by: room
defs:
  answered:  "room = ok and not room.refused"
  open_room: "answered and room.phase = open"
  populated: "open_room and room.any"
  joining:   "answered and room.phase != open"
  # The node said the person left or was removed: final.
  room_gone: "room = ok and room.gone != here"
```

```yaml csd:view
flow: chat
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ChatScreen.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ChatMessages.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ChatDetails.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ChatPhotoViewer.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ChatPhotosStrip.kt
instances:
  - id: room
    primitive: StateBlock
    of: room
    states:
      idle:      "room = idle"
      loading:   "room = pending"
      error:     "room = failed"
      # Also an invitation that did not reach them: the notice above says why, and nobody is waited for.
      refused:   "room = ok and (room.refused or (room.invite_refused and room.phase != open))"
      waiting:   "answered and room.phase != open and not room.invite_refused"
      empty:     "open_room and not room.any"
      populated: "open_room and room.any"
    was: {loading: chat_loading, error: chat_refusal, refused: chat_refusal, waiting: chat_pair_waiting, empty: chat_empty, populated: chat_transcript}
  - {id: row, primitive: Transcript, of: room, per: message, present: populated, was: "chat_msg_$id"}
  - {id: system, primitive: Transcript, prefix: note, of: room, per: message, present: "populated and room.extras", was: "chat_note_${message.attestationId}"}
  - {id: file_added, primitive: Transcript, prefix: note, of: room, per: file, present: "populated and room.extras", was: "note_chat_file_added.${row.entry.attestationId}"}
  # Section 2.6: a photo of the room, in place of that line, where the device makes copies; and what its place says meanwhile.
  - {id: photo, primitive: CardShell, of: room, per: file, present: "populated and room.extras", was: ["media_chat_photo.${one.id}", "media_chat_photo.${p.id}"]}
  - {id: picture_coming, primitive: FieldRow, of: room, per: message, present: "populated and room.extras", was: ["txt_media_chat_picture.$m", "txt_media_chat_picture.$p", "txt_$tag"]}
  # The large view, one photo after the other: the photo itself, and which of how many it is.
  - {id: picture_whole, primitive: CardShell, of: room, per: message, present: "populated and room.extras", was: "media_chat_picture_whole.${photo.id}"}
  - {id: picture_position, primitive: FieldRow, of: room, present: "populated and room.extras", was: txt_chat_picture_position}
  # Before they are sent: the photos chosen, what they say of themselves, and what became of one that didn't go.
  - {id: photos_chosen, primitive: CardShell, of: room, present: "populated and room.extras", was: card_chat_photos}
  - {id: photo_chosen, primitive: CardShell, of: room, per: photo, present: "populated and room.extras", was: "media_chat_chosen.${p.key}"}
  - {id: photos_say, primitive: FieldRow, of: room, present: "populated and room.extras", was: txt_chat_photos_say}
  - {id: photos_reading, primitive: FieldRow, of: room, present: "populated and room.extras", was: txt_chat_photos_reading}
  - {id: photos_unread, primitive: FieldRow, of: room, present: "populated and room.extras", was: txt_chat_photos_unread}
  - {id: photos_smaller, primitive: FieldRow, of: room, present: "populated and room.extras", was: txt_chat_photos_smaller}
  - {id: photo_sending, primitive: FieldRow, of: room, per: photo, present: "populated and room.extras", was: "txt_chat_photo_sending.${p.key}"}
  - {id: photo_not_sent, primitive: FieldRow, of: room, per: photo, present: "populated and room.extras", was: "txt_chat_photo_not_sent.${p.key}"}
  - {id: picture_saved, primitive: FieldRow, of: room, present: "populated and room.extras", was: txt_chat_picture_saved}
  # A `chat:call:v1` row: no words, drawn as the line "{who} started a call" (mobile.call_notice).
  - {id: call_note, primitive: Transcript, prefix: note, of: room, per: message, present: "populated and room.extras", was: "note_chat_call.${message.attestationId}"}
  # 0.6: the file a message carries inside itself, by its name and size. Its bytes are not in the transcript.
  - {id: inline_file, primitive: FieldRow, of: room, per: message, present: "populated and room.extras", was: "txt_chat_inline_file.$id"}
  # 0.6: what a message answers, above its words: that message's words, or that it is an earlier one.
  - {id: reply_to, primitive: FieldRow, of: room, per: message, present: "populated and room.extras", was: "txt_chat_reply_to.$id"}
  # 0.6: the opener's invitation did not leave. The node's reason, by id, above the room's block.
  - id: invite_not_sent
    primitive: StateBlock
    of: room
    present: "room = ok and room.invite_refused"
    states:
      refused: "room = ok and room.invite_refused"
    was: {refused: state_chat_invite_not_sent}
  - {id: duty_badge, primitive: Chip, of: room, per: message, present: "populated and room.extras", was: "chat_msg_duty_badge_${m.id}"}
  - {id: unopened, primitive: FieldRow, of: room, per: message, present: "populated and room.extras", was: "chat_msg_unopened_${m.id}"}
  - {id: moderation_note, primitive: FieldRow, of: room, per: message, present: "populated and room.extras", was: "chat_moderation_note_$id"}
  # In the place of what somebody wrote whom this device refuses (CSD-152): one line, with Show and Hide.
  # The day's own line, over its first message.
  - {id: day, primitive: FieldRow, of: room, per: day, present: "populated and room.extras", was: "txt_chat_day.$it"}
  # A long name is cut in the middle and keeps its ending.
  - {id: file_name, primitive: FieldRow, of: room, per: message, present: "populated and room.extras", was: "txt_chat_file_name.$id"}
  - {id: time, primitive: FieldRow, of: room, per: message, present: "populated and room.extras", was: "txt_chat_time.${m.id}"}
  - {id: blocked, primitive: FieldRow, of: room, per: row, present: "populated and room.extras", was: "txt_chat_blocked.$key"}
  # Somebody is blocked and a member here isn't known yet (CSD-152). The model says neither, as for `blocked`.
  - {id: members_unknown, primitive: FieldRow, of: room, present: "populated and room.extras"}
  - {id: write_refusal, primitive: FieldRow, present: write_refused, was: chat_refusal}
  # A refused send, held: its words, "Not sent" (or "Sending…" while it is tried) and the node's reason.
  - {id: unsent, primitive: FieldRow, per: held, present: "unsent and not joining", was: "txt_chat_unsent.$id"}
  - {id: attached, primitive: FieldRow, present: "attached and not joining", was: chat_attached}
  # Disabled Send says why, and only then (the over-ceiling case is the counter's, not modelled: a text is blank or filled).
  # The header's line under the title (txt_chat_roster); always drawn. Its three wordings are in §2.4.
  - {id: roster, primitive: FieldRow}
  - {id: send_reason, primitive: FieldRow, present: "not joining and not ((draft != blank or attached) and open_room)"}
  # Refresh is disabled while the room is read; it says why, only then.
  - {id: refresh_reason, primitive: FieldRow, present: "room = pending"}
  # What a withdraw or recant did: the transcript's withdraw_effect, or the cautious sentence, or "no answer".
  - {id: revise_note, primitive: FieldRow, present: revise_note}
  # CSD-065's RevealConfirm, over a withheld row.
  - {id: reveal_confirm, primitive: CardShell, present: revealing}
  # What proves a message, from its menu, and a picture's safe copy, whole. The model holds neither as open: they stand
  # with the rest that only some messages bring (`room.extras`), so that no plan waits for a sheet nobody opened.
  - {id: details, primitive: CardShell, of: room, present: "populated and room.extras", was: sheet_chat_details}
  - {id: picture, primitive: CardShell, of: room, present: "populated and room.extras", was: sheet_chat_picture}
  # The menu of one message, and under an entry that can't be pressed now, why.
  - {id: message_menu, primitive: CardShell, of: room, per: message, present: "populated and room.extras", was: ["card_menu_${m.id}", "card_menu_${p.id}"]}
  - {id: message_menu_why, primitive: FieldRow, of: room, per: message, present: "populated and room.extras", was: "${a.tag}_why"}
  - {id: details_signed_by, primitive: FieldRow, of: room, per: message, present: "populated and room.extras", was: "txt_provenance_message_${message.attestationId}"}
  - {id: details_time, primitive: FieldRow, of: room, present: "populated and room.extras"}
  - {id: details_encrypted, primitive: FieldRow, of: room, present: "populated and room.extras"}
  - {id: details_type, primitive: FieldRow, of: room, present: "populated and room.extras"}
  - {id: details_status, primitive: FieldRow, of: room, present: "populated and room.extras"}
  - {id: length_counter, primitive: FieldRow, present: "draft != blank and not joining", was: chat_length_counter}
  - {id: body, primitive: Field, var: draft, present: "not joining"}
  - {id: room_files, primitive: CardShell, present: "files_open and room = ok", was: chat_room_files_panel}
```

```yaml csd:acts
acts:
  # 0.6: a public room has no call, and its header has no Call (`chatCallOffered`, CSD-134 §3). Which rooms are public
  # is on the room's own row, not in this card's `room` read, so the model does not hold it.
  - {id: call, present: "room = ok", effect: [{leave: true}]}
  - {id: files, present: "room = ok and menu_open", effect: [{set: {files_open: true, menu_open: false}}]}
  - {id: files_close, present: files_open, effect: [{set: {files_open: false}}]}
  # The screen opens the room by itself when it is composed (`LaunchedEffect(communityId, contactKeyId)`,
  # `viewModel.enter` / `enterRoom`). It is not a control and no tag is drawn for it; the model writes it as a press,
  # offered once, while the room has not been asked (as CSD-093's `probe`). A run does not press it: the journeys'
  # overlays list it under `auto:`.
  - {id: load, present: "room = idle", effect: [{ask: room}]}
  # On the first read of a visit the reason reads `mobile.state_loading` (§2.3, point 4).
  - {id: refresh, present: menu_open, enabled: "room != pending", reason: mobile.chat_refresh_reason_loading, effect: [{ask: room}, {set: {menu_open: false}}]}
  # Try again, in the line that says the request did not leave or may not have, or that the room's read failed (CIRISClient#646).
  - {id: request_retry, present: "room = failed or (room = ok and not room_gone and (room.refused or room.invite_refused or room.phase != open))", effect: [{ask: room}]}
  # Two minutes pass. Not a control.
  - {id: wait_passes, present: "joining and not waited", effect: [{set: {waited: true}}]}
  # Look again: asks whether the chat is there now, and sends nothing.
  - {id: look_again, present: "joining and not room.invite_refused and (waited or room.phase in [none, getting, not_known])", effect: [{set: {waited: false}}, {ask: room}]}
  # Opens CSD-110's start sheet over this screen; its confirm is that card's write.
  - {id: start, present: "answered and room.phase = none", effect: [{leave: true}]}
  # Cancel a request the node keeps, in the waiting block, while nothing of it has left. The model does not say that last part.
  - id: request_cancel
    present: "joining and not room.invite_refused"
    effect:
      - issue: cancel_request
        on_ok: [{ask: room}]
        on_refused: [{ask: room}]
        on_fail: [{ask: room}]
  # The open room reads itself again 5 s after its last answer while it is on screen (Eric, 2026-12-06). It is not a
  # control and no tag is drawn for it. NOTE: the model's `ask` drops the old answer, so as modelled a
  # read empties the transcript. The code keeps it across this quiet read, and one that fails
  # or is refused draws nothing (gap `poll-keeps-answer`; a model limit, CSD5 §6, as CSD-094 has it).
  # The `ask` in the branches of `send`, `withdraw` and `recant` keeps it too, and says a failure.
  - {id: room_poll, present: open_room, effect: [{ask: room}]}
  # No answer: the screen says it does not know (mobile.chat_send_unknown, in the revise note), re-reads the
  # room, keeps the draft in the box and resends nothing.
  # Refused (CIRISClient#371): the node wrote nothing, and the message is held in the conversation as "Not
  # sent" with the node's reason (`unsent`), not put back under a banner and never dropped. A refusal the node
  # marks "not yet" (409 `community.seating` with `Retry-After`, the only not-yet from 0.6.7 on; any other reasoned
  # 409 / 503 with `Retry-After`; and the bare 404 `community.not_found`, kept only as the 0.6.6 fallback, because
  # that node answered it while a seat was confirmed and nothing on the answer tells the two apart: no version
  # string is read) is tried again by itself, waiting the node's `Retry-After` (at most 30 s) or 5 s, up to nine
  # tries; from the first of those the message reads "Sending…" in the conversation, and it becomes "Not sent"
  # only when the tries run out. Not modelled: those tries are one `send` whose answer is its last.
  - id: send
    present: "not joining"
    enabled: "(draft != blank or attached) and open_room"
    reason: mobile.chat_input_hint
    shows: [attached]
    effect:
      - issue: send
        on_ok: [{set: {draft: blank, attached: false, write_refused: false, send_result: none}}, {ask: room}]
        # Refused: nothing was written. The words leave the box and stay in the conversation as not sent, and
        # the room is read again: what refused the words is the room's state too. Where the refusal is
        # `community.left` or `community.removed` that read answers `room.gone`, the held message says why
        # ("You left this room." / "You were removed from this room.") and offers no Try again.
        on_refused: [{set: {unsent: true, draft: blank, attached: false, send_result: refused}}, {ask: room}]
        on_fail: [{set: {revise_note: true}}, {ask: room}]
  # A held message: "Try again" sends it once more; "Remove" lets it go (nothing was written, nothing is withdrawn).
  - id: unsent_retry
    per: held
    was: "btn_chat_unsent_retry.$id"
    # Not offered once the node said the person is out of the room: that answer is final. Remove still is.
    present: "unsent and not joining and not room_gone"
    enabled: open_room
    reason: mobile.chat_send_reason_room_not_open
    shows: [unsent]
    effect:
      - issue: send_again
        on_ok: [{set: {unsent: false, send_result: none}}, {ask: room}]
        on_refused: [{set: {unsent: true, send_result: refused}}]
        on_fail: [{ask: room}]
  - {id: unsent_remove, per: held, was: "btn_chat_unsent_remove.$id", present: "unsent and not joining", effect: [{set: {unsent: false, send_result: none}}]}
  # One step, from the message's menu (mi_chat_withdraw_<code>_<id>, mi_chat_recant_<code>_<id>); the note says what it did.
  # On one's own messages only: the menu of another's doesn't have it.
  - id: withdraw
    per: message
    present: populated
    enabled: room.ops
    reason: mobile.chat_op_not_permitted
    effect:
      - issue: withdraw
        on_ok: [{set: {write_refused: false, revise_note: true}}, {ask: room}]
        on_refused: [{set: {write_refused: true}}]
        on_fail: [{set: {revise_note: true}}, {ask: room}]
  - id: recant
    per: message
    present: populated
    enabled: room.ops
    reason: mobile.chat_op_not_permitted
    effect:
      - issue: recant
        on_ok: [{set: {write_refused: false, revise_note: true}}, {ask: room}]
        on_refused: [{set: {write_refused: true}}]
        on_fail: [{set: {revise_note: true}}, {ask: room}]
  - {id: revise_note_dismiss, present: revise_note, effect: [{set: {revise_note: false}}]}
  # Leave the room: one step (L6), on every room once it is read, not once the node said the person is out
  # (`room_gone`). Applied: back to the list the room was opened from, and the Chats list says once what was left (CSD-110 `left`). Refused: the node's reason, by id.
  # No answer: not known whether it went through; the note says so (mobile.chat_leave_unknown) and the room
  # is read again, which answers `community.left` if it did. Not offered on the chat beside a call (CSD-134).
  - id: leave
    present: "room = ok and not room_gone and menu_open"
    effect:
      - set: {menu_open: false}
      - issue: leave
        on_ok: [{leave: true}]
        on_refused: [{set: {write_refused: true}}]
        on_fail: [{set: {revise_note: true}}, {ask: room}]
  # CSD-065 §2.4: see one withheld row. The sheet and its route are CSD-065's; on 0.6 since 0.7.7. Drawn only where the
  # node says this viewer may see it (`moderation.may_reveal`, absent on an older node).
  - {id: reveal, per: message, present: "populated and room.extras", effect: [{set: {revealing: true}}], was: "btn_moderation_reveal_$id"}
  - {id: reveal_close, present: revealing, effect: [{set: {revealing: false}}]}
  # Take that choice back, one step: only on a message this viewer chose to see, on a device that names `room:moderation`.
  - id: hide_again
    per: message
    was: "btn_chat_hide_again.$id"
    present: "populated and room.extras"
    effect:
      - issue: hide
        on_ok: [{set: {write_refused: false}}, {ask: room}]
        on_refused: [{set: {write_refused: true}}, {ask: room}]
        on_fail: [{set: {revise_note: true}}, {ask: room}]
  # Show or hide one message of a blocked person, on this device. It asks and sends nothing.
  - {id: blocked_show, per: row, present: "populated and room.extras", effect: [], was: "btn_chat_blocked_show.$key"}
  # The chat's ⋮ (`ChatMoreMenu`), beside Call and always drawn: Files, Rename (under the fence), Refresh, then Flagged in this
  # chat for a moderator in a group (CSD-153) and Block… in a chat of two (CSD-152), and Leave apart from them. The model says
  # neither which kind of room it is nor who moderates. It closes by a press beside it, which is no control of the page.
  - {id: more, present: "not menu_open", effect: [{set: {menu_open: true}}]}
  - {id: more_close, present: menu_open, effect: [{set: {menu_open: false}}]}
  # This chat's own notifications (CSD-155): the other person's in a chat of two, the chat's where there are more. Only on
  # a device that names `self:notifications`, and in a chat opened as a room only once its roster is read.
  - {id: notifications, present: "room = ok and menu_open", effect: [{leave: true}]}
  - {id: flagged, present: "room = ok and menu_open", effect: [{leave: true}]}
  - {id: block, present: "room = ok and menu_open", effect: [{leave: true}]}
  - {id: attach, present: "open_room and room.attach", effect: [{set: {files_open: true}}]}
  - {id: pick_file, present: "files_open and room = ok", effect: [{set: {attached: true, files_open: false}}]}
  - {id: attachment_remove, present: "attached and not joining", effect: [{set: {attached: false}}]}
  - {id: file_added_open, per: file, present: "populated and room.extras", effect: [{set: {files_open: true}}], was: "btn_chat_file_added_open.${row.entry.attestationId}"}
  # The message's menu: Copy and Select text ask nothing, and Details opens `sheet_chat_details`. Reply is under the fence.
  - {id: select, per: message, present: "populated and room.extras", effect: []}
  - {id: message_more, per: message, present: "populated and room.extras", effect: [], was: "btn_chat_message_more.${m.id}"}
  - {id: picture_open, per: message, present: "populated and room.extras", effect: [], was: ["media_chat_picture.${m.id}", "media_chat_picture.${p.id}"]}
  - {id: details_copy, per: id, present: "populated and room.extras", effect: [], was: [btn_chat_details_copy_id, btn_chat_details_copy_author, btn_chat_details_copy_device]}
  - {id: details_close, present: "populated and room.extras", effect: []}
  # Saves the file as it was sent. The model holds no saving: a read of the node, and a write on this device.
  - {id: picture_save, present: "populated and room.extras", effect: [], was: btn_chat_picture_save}
  # Photos chosen and not sent yet. The model holds no picking: the choosing, taking out and sending are each photo's own.
  - {id: to_new, present: "populated and room.extras", effect: []}
  - {id: photo_remove, per: photo, present: "populated and room.extras", effect: [], was: "btn_chat_photo_remove.${p.key}"}
  - {id: photo_again, per: photo, present: "populated and room.extras", effect: [], was: "btn_chat_photo_again.${p.key}"}
  - {id: photo_send, present: "populated and room.extras", effect: [], was: btn_chat_photo_send}
  - {id: photo_with, present: "populated and room.extras", effect: [], was: btn_chat_photo_with}
  - {id: photo_without, present: "populated and room.extras", effect: [], was: btn_chat_photo_without}
  - {id: picture_before, present: "populated and room.extras", effect: [], was: btn_chat_picture_before}
  - {id: picture_next, present: "populated and room.extras", effect: [], was: btn_chat_picture_next}
  - {id: picture_close, present: "populated and room.extras", effect: []}
  - {id: attachment_open, per: message, present: "populated and room.extras", effect: [{set: {files_open: true}}], was: "btn_chat_attachment_$id"}
```

**Draft, not gated: Replace.** This fence is not a `csd:` block, so `check_csd5.py`
does not read it; it names the ids the Kotlin's tags belong to. Replace is
confirmed in the model until `by_scope_change` is a decidable arm, which the screen's
one step does not match (`replace-unconfirmed`). The edit's own controls (the banner,
the cancel, the Send reason, a Send that writes a supersede) are one thing with
Replace, so they sit here too. The `room.ops` member is the row's `viewer_ops`
listing supersede (Replace), withdraw and recant (author-only, live-only).

```yaml csd5-draft
local:
  editing: {type: bool}
writes:
  # by_scope_change: the composer cannot change the room's scope, so a replacement never widens. The
  # arm that says so comes after the cut; until then the boolean stands: confirmed in the model.
  save_replace: {sends: [draft], row: {family: "chat:*", verb: supersede, scope: community}, entered_at: community, confirm: true}
view:
  # The ids are the Kotlin tags, where the gate reads a drafted instance from the tag (no `_chat_` in the middle).
  - {id: chat_editing_banner, primitive: FieldRow, present: "editing and not joining"}
  # What the next message answers. It only adds `reply_to` to `send`, and the model has no state for it yet.
  - {id: replying, primitive: FieldRow}
  # What this person calls the room (CIRISClient#380): live, described in §2, not yet in the gated blocks.
  # `rename` is in the chat's ⋮ (`btn_chat_rename`) and the sheet it opens (`sheet_chat_rename`, `input_chat_rename`).
  - {id: rename, primitive: CardShell}
  - {id: rename_save, primitive: FieldRow}
  - {id: rename_cancel, primitive: FieldRow}
  - {id: rename_refusal, primitive: FieldRow}
  - {id: save_replace_reason, primitive: FieldRow, present: "editing and not joining and draft = blank"}
acts:
  - {id: save_replace, present: "not joining and editing", enabled: "draft != blank and open_room", reason: mobile.chat_replace_reason_empty,
     effect: [{issue: save_replace, on_ok: [{set: {draft: blank, editing: false}}, {ask: room}], on_refused: [{set: {write_refused: true}}], on_fail: [{set: {revise_note: true}}, {ask: room}]}]}
  - {id: reply, per: message, present: "populated and open_room", effect: []}
  - {id: reply_cancel, present: "not joining", effect: []}
  - {id: edit_cancel, present: "editing and not joining", effect: [{set: {editing: false, draft: blank}}]}
  - {id: replace, per: message, present: populated, enabled: "room.ops", reason: mobile.chat_op_not_permitted, effect: [{set: {editing: true}}]}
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
  send does not clear the notice. Nothing sends the invitation again by itself: the notice has
  Try again, and goes when a look finds both in the chat. A look that finds this person alone in it
  (`invited`) changes nothing of that: the room's block is `refused` and draws nothing of its own under
  the notice, and the line under the title says that the request was not sent, never that the chat waits
  for them. `already_member` is read (`ChatCommunity.alreadyMember`).
* **An invitation names its person.** A pair invite carries
  `is_pair_room: true` and `chat_with: <the opener's PERSON key>`; its
  `proposer_key_id` is the opener's ROOM key. So an invitation is matched to a
  contact by `chat_with`; on 0.5 by `group_id` equal to the contact's derived
  `chat_community_id`. People does both (`ContactsViewModel.kt:634`, `:677`).
  Since 0.7.7 `chat_with` is null until the node has proven who invites
  (`inviter_proven`, CSD-106 R1).
* **Accepting has its own route** (§2.3.1). On older clients, when the joiner sent `POST /v1/chat` with
  `key_id` equal to `chat_with`, the node accepted and answered
  `{state: "accepted", community_id, freshly_created: false, reply_id,
  awaiting}`. The client already reads `accepted` as joining.
* **An invitation is sealed to the invitee's devices (CIRISServer#921).** A node that
  holds no key of a device of theirs asks the nodes it knows for their device rows
  and waits for them (`src/rooms.rs`, `fetch_invitee_rows`, since 0.6.0; since 0.7.4
  for 30 seconds at most). So the client sends `key_id` and no `introduction`, which
  the route still takes. When no key comes, the node answers
  `membership.invitee_has_no_binding_key`, en "That person has no device that can
  receive an invitation yet." (the string is in `en.json`). It rides
  `invitation_refused` on a 2xx and is drawn in the notice above.
* **Both people open first (read from the 0.6 source at `eb88049b`,
  `communities.rs` `settle_pair_races`, not run here).** If neither node holds the
  other's invitation when each person presses, both found a room. On every mail
  read, a node holding a pair invitation beside its own unseated pair room accepts
  the invitation if and only if that invitation's room id is the LOWER one, and
  remembers it as the pair; the other side keeps its own room and is seated by that
  acceptance. The server keeps the lower room id, and the losing room is marked
  superseded and **left out of `GET /v1/communities`**, so the Chats list shows one
  room for the pair. Nothing is declined. `GET /v1/self/invites` marks the
  invitation that lost `superseded: true`; the screen offers nothing to accept on
  it. The client's two-app run has not driven this case.
* **After acceptance a pair room has ONE id on both sides**: the lower of the two.
* **Who is in a pair room is always drawn from what the client can know** (the
  header line `txt_chat_roster`, always drawn). On 0.6, and before the edition is known, the
  line is read from the room's own row, CSD-110 §2.3: "You and {name}" for a pair,
  and for a room of more than two "This room's list of people hasn't arrived on this device yet." until the row is
  read (`mobile.chat_roster_unknown`). A pair in which two or more other people have written says
  "At least {count} people… Seen writing here: {names}" until its row is read. A 0.5 node's row is not
  read (CSD-110, gap `chat-roster-from-chat-answer`), and the line reads
  one of three ways: the node's own count when the node sent a roster of two or
  more; "Who else is in this room isn't known." (`mobile.chat_subtitle_roster_unknown`) when it did not;
  and "At least {count} people…" when the node's roster
  has more than two, or two or more other people have been seen writing. "At least" is
  a floor. **The card does not promise that a silent third reader is ever shown:**
  a member who has only read is in no row, so only the node's roster could show one,
  and a 0.6 node does not send it. In the Chats list the same rule applies: "Two
  people" only for a count of two, a "who is in it is not said" line for none.
* **Relay-only chat is open (CIRISServer#926).** A pair of nodes that reach
  each other only through a relay cannot chat yet.
* **A body with a file loses the body (CIRISServer#922).** A message with both
  a caption and an attachment lands without the caption on 0.6.
* **Read from the 0.6 source at `eb88049b`, not run on a node:** the transcript,
  send, history and revision routes. §3.1 has each contract. What it changes on the
  screen:
  * **The room is open without a `state`.** A 0.6 opener's `POST /v1/chat` answer has
    `member_key_ids` of this person alone and no `state`, so `pairPhase` reads it as
    open: the composer is drawn at once, beside the notice if the invitation did not
    leave. The "Waiting for {who} to accept" block (`invited`) comes from a 0.5.218
    node only; on 0.6 only `accepted` (the joiner's own accept) draws a waiting
    block. The model says so in `where:` (`room.v62`).
  * **No `accepts_attachments`.** The 0.6 transcript has no such member, so Attach
    (`btn_chat_attach`) is not offered, and the send takes no
    `attachment_attestation_id` (a file in a message is `{file: {name, mime,
    data_base64}}` or a `file:v1` row through the files routes; CSD-007).
  * **No `viewer_duties`.** The moderator's items fall back to `author_duties` on the
    viewer's own messages, which 0.6 fills from the room's duty holders. Since 0.7.9 the room's own row
    says it (`duty_holders` with `my_key_id`), also before the viewer has written anything. Flag and clear are drawn on
    edition 2 only where the device names `room:moderation` in `features`, in a room of more than two (CSD-153); appeal,
    ruling, a report and "Moderate the author" are not, and nothing of them is called (§3.1).
    **Reveal is** (since server 0.7.7), on a held message and on a held file's line, only where
    `moderation.may_reveal` is not false. What a held row says is CSD-065 §2.4's; a held file's line names
    no file (the person's own reads "You" and why it is held), and a held message's own file or attachment
    opens only where the message does.
  * **History is not drawn on edition 2:** the route is retired, so the control is
    hidden rather than answering with a one-row record.
  * **A withdraw or recant takes no reason.** The node reads `{body}` for a supersede
    and nothing for the other two; edition 2 sends no reason and the menu offers none.
  * **A row that did not open** carries `unopened_reason` of `no_body`,
    `malformed_body`, `key_not_held` or `open_failed`, and no `unopened_detail`; each
    has a sentence of its own now. `key_not_held` says "This message opens here as soon as this
    device has its key." It names no time and promises none: on a device that was just added the key
    comes by itself, for a message from before the person joined it may never come. A FILE row that did not open has no readable
    name either: its line reads "{who} added a file this node can't open"
    (`chat_file_added_unread`) and the files panel titles it "Name can't be read
    here" (`files_name_unread`), never "Untitled", which would say it has no name.
  * **Who wrote it, and how they are named** (F7, CIRISServer 2026-12-05): `author`
    is the writer's room key and stays who they are (pair rosters, "mine"). A node
    that has opened that key's binding, or a public room, adds `author_person`, the
    writer's fed-ID, and the speaker and call lines are labelled by it, the same short
    key their contact row shows. Absent, the room key's short form is shown, as before.
  * **The transcript says what a withdraw does.** `withdraw_effect` is
    `{message: words_removed_except_signer, file: bytes_removed_except_signer}`, the
    persist 62.0.3 reading of §2.3.1. The client reads it and says it after the act.
  * **File rows and call rows in the transcript** (the server owner, read from code
    at `eb88049b`, 2026-12-04). `GET /v1/chat/{id}/messages` filters out `file:v1`
    rows (`list_messages`): a file added through the files routes is not in it, and
    the client draws its "added a file" line from the files read. A file sent inside
    a chat message is a chat row with inner type "file" and does appear (the `file`
    member above). A `chat:call:v1` row does appear, as an entry with
    `dimension: "chat:call:v1"` and a null `body`, and the room read carries a
    `call` summary as well; the client draws the entry as "{who} started a call".
    The call entry's presence was not found in the `messages()` source I read, and
    neither is observed on a node.
* **A message that carries a `file`, a `reaction` or a `reply_to`.** The client reads
  all three. A row with a file shows the file's name and size under the words
  (`txt_chat_inline_file.<id>`), and a file-only row is drawn. An answer says above its words what it
  answers (`txt_chat_reply_to.<id>`): "In reply to: {words}" with that message's first line, or its file's name; and
  "In reply to an earlier message." where this transcript has no words for it (it is not here, it was
  taken back, it is held, or it did not open). `reply_to` names the row as it was then, so a message
  edited since is found by the id in its `edits`; one edited twice since is an earlier message. A reaction is a
  row with no words: it is read, and no row is drawn for it. Whether
  reactions should be drawn is Eric's.
* **A message's id is its edit head.** After an edit `attestation_id` is the new row's
  and `edits` names the one it replaced, so `chat_msg_<id>` changes with an edit.
* **Call and Files are drawn before the room answers,** for a room entered by id: the
  buttons need only the room's id, which `enterRoom` sets before the read. The model
  says `room = ok`; the difference is small and is not a gap the gate can hold.
* **After the joiner's accept** the chat says it is joining until a look finds both in it.
  Not driven on a node yet.
* **Where the person is not in the room,** a node up to 0.7.6 answers 404
  `community.not_found` for a room it does not hold and for one it holds without this
  person seated. Since 0.7.7 a chat read or write of the second is 403 `chat.not_a_member`
  (`src/communities.rs:189-204, 244`); a room it does not hold, and the room's own row
  (`GET /v1/communities/{id}`), stay 404 `community.not_found`. Someone who left or was
  removed is told that instead (`gone`). Both sentences are in the bundle, so the node's
  own words (`refusalDetail`) are not drawn.
* **There is no contact test on 0.6.** `POST /v1/chat` does not refuse
  `chat.not_a_contact`; the room is founded and the invitation sent. §1's "the node
  refuses a chat with a non-contact by name" is a 0.5 sentence. So a chat opened after a
  removal must not ask it (§2.3, 5), and no opening does (§2.3.1).

**Somebody this device refuses (CSD-152).** Where `peer:block` is in `features`, the chat asks about each person it knows in it, when it
opens and when it learns of another (CSD-152 says how). What such a person wrote in a room both are still in stands behind one line, "A
message from someone you blocked, hidden on this device.", with Show and Hide for each; a file they added stands behind the
same line. Their words are not quoted above somebody's answer, and copying the chat leaves out what is not open. Whose a
message is goes by the person the device names for it (`author_person`, else the room's own row, read again every 30 seconds
while the room is open): one whose author it can't name yet is drawn, and goes behind the line once the device knows, without
the page being opened again. An answer that no longer names somebody, or a read that failed, takes nothing away. While
somebody is blocked and a member here isn't known yet, or the device can't tell now who is blocked, one line says so (`txt_chat_members_unknown`): "This device doesn't
know yet who everyone here is. Messages from someone you blocked may show until it does." Otherwise there is no such line.
Without the word nothing is asked and nothing is hidden.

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
5. **Eric / CIRISServer:** do the two chat items routes that are still not mounted
   (reconsider, rule) return? Flag, clear and reveal have, with 0.7.7. Until they
   do, their row is `0.6: pending (CIRISServer)`. **The invitation withdraw is
   answered** (CIRISServer, 2026-12-05): not in 0.6.0, no withdraw verb.
6. **To be observed on the candidate:** the `chat:call:v1` entry in `GET /v1/chat/{id}/messages` (the server owner says it appears; the `messages()` source I read does not read that dimension), and that `file:v1` rows are filtered out (§2.4).
7. **CIRISServer:** will a 0.6 opener's answer carry `state` (`invited`, and the
   rest), so the screen can say whom the room waits on? At `eb88049b` it has none and
   the room draws open with the composer (§2.4).
8. **CIRISServer:** will a withdraw or recant take a `reason` on 0.6 (§3.1)?
9. **CIRISServer:** can a pair room be widened beyond two on 0.6? If it can, the header's "at least" floor is the most the client can say.
10. **CIRISServer:** can the room read (`GET /v1/chat/{id}/messages`, or `GET /v1/communities/{id}`) carry the roster for a pair room, so "who is in it" is the node's word and not a floor?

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
  code: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ContactOpens.kt
  code.proposed: 'ChatWithPerson\.WAITING_FOR_THEM ->'
  code.accepted_awaiting_group: 'ChatWithPerson\.ACCEPTED ->'
  code.declined: '"declined" -> RequestStage\.DECLINED'
  code.member: 'ChatWithPerson\.CHAT -> ChatRequestState\(RequestStage\.OPEN'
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
- id: counter-past-half-ceiling
  card: 'the model draws the byte counter under every draft that is not blank: a text is blank or filled in the model (CSD5.md section 6), so it cannot say "past half the ceiling"'
  code: 'the counter is drawn only when the draft is past half the ceiling (8,192 of 16,384 bytes), which is what csd:shows says of it; a short message draws none'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ChatScreen.kt
  open_while: 'if \(draftBytes > MAX_MESSAGE_BYTES / 2\)'
- id: poll-keeps-answer
  card: 'the 5 s read is an `ask`, and the model''s `ask` drops the old answer first (CSD/5 L3): as modelled the transcript empties on every quiet read, and a failed one would draw the room''s error state'
  code: 'UserChatViewModel.poll keeps the transcript, never sets loading, and a failed or refused quiet read changes nothing on screen. The read after the person''s own act (a message sent, changed or withdrawn) keeps the rows too while it is out; one that fails is said, with no rows. The code is right for both; the model, as this card writes the read with `ask`, cannot say so; registry draft 8 has `reask` for a read that keeps what it holds, and this card is not rewritten to it yet (CSD5 §6, asked in CIRISConstitution#284)'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/UserChatViewModel.kt
  open_while: '\[poll\] quiet read'
- id: pair-declined-and-left
  card: 'a pair room''s membership has every state of member.stage: a member can be removed or resign'
  code: 'an invitation they declined is said ("{who} declined your request."), and so is that this person left or was removed. That the other person left is not: a chat on screen stays as it is, and a later look says that there is no chat with them yet'
  issue: 'CIRISClient#740'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ContactOpens.kt
  open_until: 'RequestStage\.(LEFT|REMOVED|RESIGNED)'
  model: 'member.stage.removed member.stage.resigned'
- id: tombstoned-message
  card: 'a message can be tombstoned by the trust-root quorum (row.standing)'
  code: 'CegChatMessage has live, superseded, withdrawn and recanted; a tombstoned row maps to live'
  issue: 'CIRISClient#740'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/chat/UserChat.kt
  open_until: 'STATUS_TOMBSTONED'
  model: 'row.standing.tombstoned'
- id: replace-unconfirmed
  card: 'Replace (a message''s edit) is confirmed in the model until `by_scope_change` is a decidable arm (CC cell; the owner, 2026-12-02: Replace stays confirmed until after the cut)'
  code: 'Replace puts the text in the composer and Send writes the supersede in one step, with no sheet'
  issue: 'CIRISClient#728'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ChatScreen.kt
  open_while: 'if \(canSend\) viewModel\.send\(\)'
```

### 2.5 How a message looks

**Status:** built 2026-12-24 at the owner's word: "make it look like a proper app". `ui/screens/ChatMessages.kt` draws
it from plain values, `ChatScreen.kt` says what those are, and `models/chat/ChatLines.kt` decides what stands together.
`ChatPreviewTest` draws it on a phone and in a window, light and dark, right to left and at twice the text size; the
pictures are on `docs/design/chat/index.html`. Where an earlier paragraph says how a row is drawn, this section replaces
it; what each line says, and when, stays.

**A message is who, what and when.** Everything that proves it is one press away and not on it.

| | |
|---|---|
| **Sides** | One's own at the end side, everybody else's at the start side, in the reading direction. One's own have a soft tint of the theme the person chose, and Send has the same; the others the card's ground with a hairline |
| **Colour** | Where a theme's tint comes near the ground of a warning, as in the red one, one's own messages are neutral instead: they must never look like one that failed. `ownMessageGround` decides it by how far apart the two look, and a test holds it for every theme on both grounds |
| **Runs** | One person's messages with nothing between them, on one day and no more than five minutes apart, stand close together. The first has the name, the last the time and the circle with the initials (`chatPlaces`, with its own test). A message without a readable time stands by itself: it is never given a neighbour's |
| **Who** | In a room of more than two, once for each run. In a chat of two not at all: the title says it. Whoever writes as an AI is always named, with the assistant's mark, in a chat of two as well |
| **When** | "14:05" under a run, and the day in a line of its own: "Today", "Yesterday", or the date |
| **Width** | At most four fifths of a phone and 520 dp in a window |
| **The menu** | Not on a tap: people tap while they scroll and read. A long press opens it, and with a pointer a right click or the "…" beside the message, which shows under the mouse and on keyboard focus. A screen reader has it as an action of the message. In it: Reply, Copy, Select text, then what else may be done, and Details last. Withdraw, Recant and Replace stand only on one's own messages |
| **The bar** | Call, and the chat's own "…" (`btn_chat_more`). In there: Files, Rename, Notifications (`btn_chat_notifications`: this chat's own, on CSD-155's page for the other person of a chat of two and for the chat where there are more; only on a device that keeps such settings), Refresh, what a moderator and a chat of two have besides, and Leave at the end, below a line with room on both sides, so that nobody leaves by a slip of the finger. Leave is one step, as before (the owner's ruling, CIRISServer#1071; CC 4.5.13) |
| **A tap** | Opens what is a thing of its own: a file, a picture, the message that is quoted |
| **An AI assistant** | Has its own mark where a person has a circle: another shape, a star in it, no letters, no shield. Its words say "AI assistant" beside it |

**What stays on the message, because it changes what a person should think of it:** "Sending…", "Not sent" and why, with
Try again and Remove; "Edited"; that its author withdrew it, or says it was false; that it is held, why, and Show it or
Hide again; that somebody the person blocked wrote it; that an AI wrote it; and that its seal doesn't match. That last one
is drawn in the danger colour with a mark, and says so in words: it is never behind the menu. Every other reason a message
did not open is one calm sentence in place of the words.

**Where each thing on the old row went.** Nothing is lost:

| Was | Now |
|---|---|
| The badge "MESSAGE" | gone |
| "1-of-1" with its mark | gone: a message has one signature, and that says nothing |
| "attested by …" and its device, `txt_provenance_message_<id>` | Details, "Signed by" and "Device" |
| The time in that line | under the last message of a run, `txt_chat_time.<id>`; the full time in Details |
| The name in the header of every row | over the first of a run, in a room of more than two |
| "(moderator)", `chat_msg_duty_badge_<id>` | beside the name, the same tag |
| "withdrawn", "superseded", "recanted" as a struck-through badge | in place of the words, or after the time |
| The content type, where it is not text | Details |
| The line of type, scope and status, the two keys, who revised it and the subjects, unfolded in the row | Details |
| "In reply to: …", `txt_chat_reply_to.<id>` | over the words, beside a line of its own; the same tag |
| The file's name and size, `txt_chat_inline_file.<id>`, and "Open attached file", `btn_chat_attachment_<id>` | one row in the message: a mark for the type, the name, the size, Open; the same tags |
| `chat_moderation_note_<id>`, `btn_moderation_reveal_<id>`, `chat_msg_unopened_<id>` | on the message, the same tags |
| `card_menu_<id>` | the menu, the same tag; opened by a press on the message |
| The not-sent rows over the field, `txt_chat_unsent.<id>` | the last messages of the conversation, where they were written; the same tags |
| "Write something to send." under the field | the field says it itself: "Write a message" (below) |

**Details** (`sheet_chat_details`) is a sheet. Every line of it is in words, or not there:

* **Sent**, with date and time. An edited message says **Edited** and that time instead: a 0.6 node serves the time of the
  last edit and not when it was first sent (`src/rooms.rs`, `asserted_at_ms` of the current row). So it has no time of
  sending under it in the chat either, and opens no day there.
* **Signed by**, the name, and beneath it what is wrong with the signature, where the device said so. That it is right is
  not said: the transcript doesn't say it.
* **Encrypted for** "The members of this chat", where the room's own row says that it is private. Never "who can see it":
  nothing promises who reads. Where nothing says it, there is no such line.
* **Type** for a file only, and **Status** only where it isn't the usual one: withdrawn, replaced, recanted, held or not opened.
* Then, apart from these, **For support**: ID, Key and Device, each to be copied, and what this device's store said of a
  message that did not open.

**A short chat** stands over the field, where the next message goes, and not at the top of the page.

**The field.** An empty field has its own hint, "Write a message", and that is the reason Send is off (L5: a disabled act
names its reason where a person sees it, `txt_chat_send_reason`). Any other reason stands under the field as before: the
room isn't open, the message is too long. Send is a round button and Attach a paperclip, each with its name for a screen
reader.

**Reply.** From the menu, on a 0.6 node, on a live message. A line over the field says what is being answered
(`txt_chat_replying`), with Cancel. It goes out as `reply_to` on the send route (`src/communities.rs`), and a message that
didn't leave keeps what it answers when it is sent again.

**The line under the title of a group** never counts an AI assistant as a person: "3 people and Ada's AI assistant", "3
people, 2 AI assistants". It names only members it has a name for, never by a piece of a key. It is never cut: where the names don't fit, only the numbers are said (`WhoLine`). A 0.6 node does
not say which member is an AI (`author_kind` is `voice` for every member of a private room), so there the line says "4
members", which is true of all of them. *Asked of CIRISServer:* the kind of each member on the room's row.

**Pictures.** The place for a picture is there; the picture waits for the node. The client draws only bytes the person's
own node encoded anew (CC 5.3.2.12, CSD-007), and no released node serves them. So the place opens on
`renditions: true` in `GET /v1/media/policy`, and by nothing else. Then: the size is asked first and the message keeps that
room from the start, so nothing jumps; while the picture is on its way there is a calm ground; its name is what a screen
reader hears; a press shows it whole. Until then, and for every other file, the file's row. *Asked of CIRISServer
(CIRISServer#1004):* `GET /v1/chat/{room}/files/{id}/rendition?size=thumb|display|info`. `ChatPictures` asks for it,
two at a time and each once, and gives a decoder only bytes whose digest is the one the node sent with them; a copy that is
refused or doesn't match leaves the file's row. Tested against a stand-in (`ChatPicturesTest`), because no released node
serves it. A photo is a file of the room and has a row of its own: section 2.6.

### 2.6 Photos (CIRISServer 0.7.10, for client 0.8.2)

**Status:** decided and built 2026-12-25, tested against a stand-in (`ChatPhotosDrawnTest`, `ChatPicturesTest`, `PhotosToSendTest`,
`PhotoNotesTest`), and played on macOS with three nodes of the test build `1289d890`: photos of 12 and 48 megapixels, four together, taken back and flagged while open whole, and
sent without and with what they say, the file at the other side read byte by byte. **Not run:** the pickers of iPhone and Android, which are only compiled; a HEIC; a real phone. What the server does is read from its source at the test build
`test-0.7.10-1289d890` (`src/renditions.rs`, `src/communities.rs`, `tests/pictures_v0710.rs`) and from what its session
says of the next one. No released node does it yet.

**Two ways a picture comes.** One of up to 12,288 bytes rides in its message (section 2.5). A photo is larger: it is a file of
the room, its row is in `GET /v1/chat/{room}/files` and not among the messages, and the chat puts it where its time says
(`roomTimeline`). Until now that row was one line, "Ada added photo.jpg to this room".

**A photo is drawn like a message.** Where the row says that it is a picture (`format` is `image/…`), is `live`, opened here
and isn't held, and the node makes copies (`renditions: true`), it stands in a bubble at its author's side, joins that
person's run, and has the name and the time where a message has them. A press opens it whole. Its menu has Open, Block in a group, and
"More about this file", which goes to it in the chat's Files, where taking back, flagging and "Where is this file" are. Any other
file, and a picture no copy comes of, keeps its line.

**Two to four sent together** are one picture block: two beside each other, three as a large one and two small, four in a square.
They belong together where one person sent them on one day, with nothing between them and no more than ten seconds from one to
the next (those chosen together go straight after each other; one sent by itself a little earlier stays by itself); a fifth begins the next block. The block has its size from the first moment, whatever the photos' own are, and each is cut to
its cell. Each is still a file of its own: it opens by itself, and has its own menu (a long press, a right click). One that is taken back leaves the block, and
the others take its room.

**Sharp on a phone.** The node's `thumb` is 320 px on its long edge, a third of what a phone's screen draws there. So the chat asks for `chat`
(1,080 px) where the media policy names it in `rendition_sizes`, as the test build after `1289d890` will, and else for `display` (2,048 px). It keeps either no larger
than it is drawn, at most 1,200 px, so that a chat of photos doesn't fill a phone's memory: 24 of them at once. The large view asks for `display`.

**Its room, so that nothing jumps.** `picture` on the row has the width and the height, once this device has looked at it
before; else `size=info` is asked first. Until either is known the photo has a square place. That is the one change of size
there can be, once, and a person who stands at the end of the chat still stands at the end after it. Whoever has scrolled up to read is not moved, by that or by
anything new that comes: "New messages: 2" stands over the end of the page instead, and a press goes there (`btn_chat_to_new`). Only their own message takes them to the end by itself. `placeholder` (a
thumbhash, about 25 bytes, turned into colours by arithmetic and by no decoder) is drawn in that place until the picture is there. The
row's own words about size are its sender's and are not used.

**On its way.** A calm ground and "On its way". Where the node says how much is there (`received` and `size` in the answer), "1.2 of 3.4 MB" and
a line that fills. No spinner. The status decides what happens next, never a list of ids:

| The node answers | The app |
|---|---|
| 200 | draws it, if the digest is that of the bytes |
| 409 | it is on its way, and the node fetches it on behind its answer: asks again after 1, 1, 2, 2, 4, 8, 15 and then every 30 seconds |
| 409 `blob_no_candidate_holder`, 404 `files.bytes_not_held` | nobody it could come from can be asked: asks again after 1, 2, 5 and then every 10 minutes, and says "Not here yet" |
| 410 | taken back: never again, and the picture goes |
| 413, 415, 422 | no picture can be made of it: never again; the file's line |
| 403 | held: the picture goes, and the row says what a held file's row says; asked anew once the row is no longer held |
| any other 404 | there is no such file: the line, never again |
| no answer, 5xx | not known: asks again as for `files.bytes_not_held`, and says nothing of it |

It asks only for photos that are in sight, four at a time so that one that has to come first doesn't hold the others, for at most 15 seconds each, and stops when the chat is left.
(The test build after `1289d890` answers within 1.2 seconds that a copy isn't here; the first took 20.)

**Gone means gone at once.** A photo that was taken back, flagged and held, or whose author this person blocked, goes from the
chat with the next reading of the room, and from memory. If it is open whole just then, that view closes too, and so does one opened from
a message. A copy lives in memory alone: never on the disk, never in a cache of the system's, at most 24 of them, and none
after the chat is left.

**The whole picture** stands on the dark ground, whichever the app has. A swipe goes to the chat's next photo and to the one before, in the chat's order, and "3 of 7" says where one is; a
computer has the arrow keys and two buttons for it. Two fingers or a double tap make it larger, up to four times, and move it about, never beyond its edges; a swipe goes on only when it is at its
own size. Until the large copy is here the chat's own is drawn, so nothing is ever blank. It has the way back, by its button, the system's back and Escape, and **Save a copy**. What is saved is the file as it was sent,
checked against its digest and by the same rule as in Files (CSD-007 `RenderTier.inspect`): it is written, and no decoder of ours or the platform's is
given it. It says where it was saved, or that it wasn't.

**Sending.** The paperclip of the field opens **Photo** and **File**, where the node makes copies; elsewhere nobody would see a photo, and it opens the files at once as before. A message of a 0.6 node carries no file of the room, so there File opens the chat's Files, where one is added. Photo opens what the system has for that, and never asks for the whole library:

| | |
|---|---|
| iPhone | the system's photo picker (`PHPickerViewController`), which needs no permission. HEIC is made into JPEG on the phone, because the node makes no copy of HEIC; what the photo says of itself goes along into the JPEG |
| Android | the system's photo picker (`PickVisualMedia`). Android itself takes the place out of what it hands over unless an app asks for more; this app doesn't |
| Computer | the file dialog, for pictures. On a Mac the HEIC of an iPhone too, which macOS makes into a JPEG in memory with all it says; Windows and Linux can't read one, so it isn't offered there |

**A huge photo.** The node makes no copy of one over 33 megapixels, over 16,384 pixels on a side, or over 16 MB (`src/media_render.rs`, 413), and it would show as a line. The app makes it
smaller on the sender's device, to 24 megapixels and 12 MB at most, and says so: "Made smaller so that it can be shown." What the photo says of itself goes
along unless the person leaves it out. The original can still go, from File.

Up to ten at once. They stand over the field, each with its own ×, before anything is sent. Each goes as its own file, in the
order they were picked, one after another; one that isn't taken stays there with its reason and Try again, and the others go on. An
own photo is drawn from the person's own device like anybody else's: from the node's copy. Before it is sent, a small picture of it is made by the
system's own means: it is the person's own, picked on this device, and nobody sent it (CC 5.3.2.12 is about what is received). The words in the field stay there: they are
a message of their own. A photo of which nobody knows whether it came is never sent again by itself; the line says to look in the chat first.

**What a photo says of itself** (CIRISClient#486; the owner's rule of 2026-12-14: tell the person, take nothing out by default). Before
sending, the app reads the photo's own notes: where it was taken, when, with which camera, and a name written in it. It reads them
as bytes (`APP1` and `eXIf`), without decoding the picture. Where there are any, a line over the field says which, in plain words,
"These photos also contain: the place, the time, the camera used" ("This photo also contains: …" when it is the only one), and in place of the one button that sends them stand two of the same weight:
**Send without these details** and **Send with these details**, beside each other, or one under the other where a phone has no room. The field's own Send is away while photos wait for that
choice: two ways to send at once would leave open which does what. What is typed stays there. Neither is preselected or remembered. Where there are none, there is Send, and nothing is said.

* *Without these details* leaves the picture's own data as it is, byte for byte, and leaves out the notes: Exif, XMP, IPTC and comments, and the
  small preview inside them. It keeps which way up the photo is, and its colours. The file goes as "photo.jpg": a camera's own names hold the day. Where the app can't be certain that it got everything, it doesn't send, and says so.
* *With these details* sends the photo with everything it says of itself: the file unchanged, or, of a HEIC or a huge one, the JPEG made of it with all its notes. The button speaks of
  the notes and never says that the file is the original.
* The line says what was found and never that a photo is "safe" or "anonymous": what can be seen in it stays in it.

**Not in 0.8.2:** a picture that moves stands still; no words sent with a photo; no camera inside the chat; no Photo in the browser.

**The words** are a person's: "On its way", "Not here yet", never "rendition", "metadata" or "Exif".

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| the file of a picture, to save it | `GET /v1/chat/{room}/files/{id}` | CIRISServer | the bytes with their SHA-256, for a file of the room and for one inside a message (0.6 on); asked only by Save a copy (section 2.6) |
| a picture's safe copy | `GET /v1/chat/{room}/files/{id}/rendition?size=thumb\|display\|info` | CIRISServer | from 0.7.10 (CIRISServer#1004, section 2.6). Asked only where `GET /v1/media/policy` says `renditions: true` (`ChatPictures`, §2.5) |
| open / resolve a PAIR room | `POST /v1/chat` at the node URL | CIRISServer (`src/contacts_chat.rs:3787`) | live — idempotent; returns BEFORE any write when the community exists, so for an open room this is a read, and it is the only read that answers with the authoritative roster the header needs. **Pair-only**: `start_chat` builds "the two-member community for (owner, contact)"; a room of more than two is never asked of it |
| **the pair room by invitation** (0.5.218) | `POST /v1/chat` → `state` (`open` / `invited` / `accepted` / `awaiting_invitation`) + `proposal_id`; `member_key_ids` is the ACTIVE roster | CIRISServer (CIRISServer#706; `src/contacts_chat.rs::start_chat` and `pair_room_response`) | **0.5.218, called** — persist v52 admits a founding record only for its signers, so only the CREATOR (the lexicographically smaller fed-ID, edge's `PairRole`) founds the room and proposes the other person; the joiner's own `POST /v1/chat` accepts a held invitation from that contact (step 1) or answers `awaiting_invitation` and keeps the request on disk (`pair_intents`) until it lands. The client reads it into `PairPhase` (§2) and re-asks while waiting. **Server finding, not worked around beyond the roster check:** the joiner branch answers `awaiting_invitation` even after the joiner is seated (it returns before reading the room), so the client treats two active members as open and remembers an `accepted` answer for the session |
| the request a node keeps | `GET /v1/contacts/connect-requests` (CSD-005 §2, one open read per node, shared with People) and, for Try again and Cancel, `POST …/{request_id}/try`, `DELETE …/{request_id}` | CIRISServer | served since 0.7.7, only where the node names `contacts:connect-request`. `ContactOpens.readKept`; the chat asks for it after a press and otherwise draws what People's read brought |
| the invitee's side | `GET /v1/self/invites` (`is_pair_room`), shown on the contact's People row (CSD-005); accept = `POST /v1/self/invites/{proposal_id}/accept`, sent by this screen behind CSD-005's ConfirmSheet; decline = `POST /v1/self/invites/{proposal_id}/decline` | CIRISServer (`src/membership_invites.rs::inbox` / `answer`) | **0.5.218, called** — the hubs' inbox (CSD-106) leaves pair rooms out by design; People is where a person looks for someone to talk to, and `GET /v1/contacts` already carries the join key (`chat_community_id` = the invitation's `group_id`). The proposal's `proposer_key_id` is the other person's NODE (the room is founded with the node signer), so it is never used to name them |
| withdraw my invitation | `DELETE /v1/communities/{id}/invites/{proposal_id}` | CIRISServer (`src/communities.rs::withdraw_invite` → `membership_invites::withdraw`) | **not offered, by the server's rule**: the pair proposal is attested by the opener's NODE signer, and `withdraw` requires the caller's PERSON pen to be the proposer, so it refuses `membership.not_the_proposer` (403). The waiting state says the invitation stays open until they answer or it lapses (pair proposals carry `DEFAULT_INVITE_DAYS`, 14 days). **Ask (CIRISServer):** a pair-room withdraw the node signer may author, or a person-signed pair proposal |
| enter a room of more than two | `GET /v1/chat/{community_id}/messages` BY ID, no open call | CIRISServer | live — `list_room_messages` (CIRISServer#594; `main` 0.5.217 `:3592`, `integ/0.5.218` `:4051`): persist's admission is the membership gate, and a non-member is refused `chat.not_a_member`. The client's `enterRoom`. What CIRISServer#594 still lists as open — create/invite/revoke by chat routes, per-member reporting — is CSD-102's surface (`/v1/communities`), not a blocker here |
| the transcript | `GET /v1/chat/{community_id}/messages` at the node URL | CIRISServer (`src/contacts_chat.rs:3789`) | live — oldest first, structural composers already folded into each row's `status`; for a room, `handshake` beside it, never as a refusal |
| a row whose body did not open | `unopened_reason` (token) + `unopened_detail` on the transcript row | CIRISServer | **0.5.218** (CIRISServer#602): `UNOPENED_REASONS` at `src/contacts_chat.rs:3004-3012`, a test pins every edge arm lands in it. On 0.5.217 the same field carried edge's `Display` text; the client reads both (§2) |
| send | `POST /v1/chat/{community_id}/messages` at the node URL | CIRISServer (`src/contacts_chat.rs:3789`) | live — a `chat:message:v1` `scores` attestation, `attestation_upsert_local` + `attestation_promote(community)`; for a room, sealed to the fold under the room's DEK with no pair handshake gating it (`:3363` on `integ/0.5.218`) |
| leave | `POST /v1/communities/{community_id}/leave` at the node URL (CSD-102's route; `leaveCommunity`, through `ChatApi.leave`) | CIRISServer (`leave_community`) | live; a 0.5 node refuses a pair room `community.pair_room_fixed`, drawn by its id. Sent from `btn_chat_leave` on every room, one step |
| a message's history | `GET /v1/chat/{community_id}/messages/{attestation_id}/history` → `{chain: [{attestation_id, op: post\|supersede\|withdraw\|recant, attesting_key_id, author, asserted_at, body?, reason?}]}`, oldest first | CIRISServer | **agreed, unreleased** (CIRISPersist#1155, edge `chat::ComposerReason`); not in 0.7.5, and CIRISAgent 3.0.13 does not serve it to a with-AI node. 0.6: pending (CIRISServer). Called by History (`getChatMessageHistory`, `api/ChatApi.kt`); a bare 404 is an older node, shown as the row's own record marked incomplete, never as a one-row history |
| replace, withdraw, recant one's own message | `POST /v1/chat/{community_id}/messages/{attestation_id}/{supersede\|withdraw\|recant}` — `{body}` for supersede, optional `{reason}` code for withdraw (`unspecified`, `sent_in_error`, `privacy`, `outdated`) and recant (`unspecified`, `incorrect`) | CIRISServer | **agreed, unreleased**. The node signs as the author with the person key it holds and resolves any id in the chain to its head. Refusals `chat.not_author`, `chat.message_not_found`, `chat.message_not_live`, `chat.message_too_large`, `chat.reason_invalid`. Enabled only where the transcript row's `viewer_ops` lists the op (author-only, live-only); absent `viewer_ops` is an older node (`reviseChatMessage`, `api/ChatApi.kt`) |
| the 16 KB ceiling | `MAX_MESSAGE_BYTES` (`src/contacts_chat.rs:146`) | CIRISServer | live — mirrored in the client at `ChatScreen.kt:72`, and it is a MIRROR: two constants, one number |
| the contact grant | `GET` / `POST /v1/contacts` | CIRISServer (`src/contacts_chat.rs:3784`) | live — CSD-005 |
| the room's handshake state | carried as a system entry with `message_id: chat.state.*` (`src/contacts_chat.rs:694-751`, `803-818`) | CIRISServer | live — and the client renders it correctly through `SystemNoteRow` + `chatEntryText`, whose fallback rules are id, then the server's English, never a blank line and never the raw key (CIRISClient#34) |
| **does this wait resolve by itself** | `converges_on_its_own` — present on `GET .../messages` (`:3742`) and on the contacts refusal (`:2063`), **absent from the send refusal** (`:2986-2996`) | CIRISServer | **missing on the one route that needs it** |
| a room file's details | `GET /v1/files/{id}/meta` | CIRISServer: ciris-server 0.6.0 wheel (server commit ebed33ab), `routes.tsv` line 119, `GET /v1/files/{attestation_id}/meta`; handler read at e06b8e71 `src/communities.rs` | called when a file's receipt opens in the room's files panel; the panel is CSD-007's screen and the contract is CSD-007 §3.2 |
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
| a file shown in the chat as an attachment | send `POST …/messages {body, attachment_attestation_id}`; the transcript's per-message `attachment`; the gate `accepts_attachments: true` on the transcript | CIRISServer 0.5.243 (needs CIRISEdge's unreleased consent fix) | **offered** (`btn_chat_attach`) only where the transcript says `accepts_attachments: true`, since an older node ignores the field and posts the caption without the file. **0.6: pending (CIRISServer):** the 0.6 transcript has no such member and the send takes no `attachment_attestation_id`, so Attach is not offered there (§3.1) |

### 3.1 On a 0.6 node (edition 2)

The client picks by `edition` on `GET /v1/federation/conformance` (edition 2 is 0.6;
no member is 0.5.x), never by a version string. Read from the 0.6 source at
`eb88049b` (`src/communities.rs`, `src/rooms.rs`), **not run on a node**, except
where §2.4 says measured. Each 0.6 route below is on the NODE's host; auth refusals
are `auth.owner_gate.*`, a delegated session is refused `community.delegation_denied`
on a read and `community.delegate_may_not_author` on a write.

| value | 0.5 (the table above) | 0.6 |
|---|---|---|
| open a pair room | `POST /v1/chat {key_id}` → `state`, `proposal_id`, `member_key_ids` | **served, a different shape.** `POST /v1/chat {key_id, introduction?: [hex string], dry_run?: bool}`. Founder or re-invite → `{community_id, community_name, member_key_ids: [this person's room key], cohort_scope: "community", freshly_created, already_member, invitation_refused: null \| {reason_id, error}, invitation_id}`; no `state`, no `proposal_id`. Accept (the other person's invitation is held) → `{state: "accepted", community_id, community_name, cohort_scope, freshly_created: false, already_member: false, reply_id, invitation_id: null, invitation_refused: null, awaiting}`. Dry run → `{dry_run: true, state: would_found \| would_invite \| would_accept \| already_member, would_found, would_invite, would_accept, already_member, community_id \| null}`, nothing written. Refusals: 400 `chat.with_self` (this person's key, or the node's), 400 `community.malformed`, 403 `community.author_signer_unavailable`, 403 `community.delegate_may_not_author`, and the room layer's own (an accept returns its `membership.*` refusals as they are; founding can refuse 503 `community.undecided` or `chat.room_keys_unavailable`). A refused invitation is a 200 with `invitation_refused.reason_id` (`membership.invitee_has_no_binding_key`, 409 inside, when no key of a device of theirs comes, §2.4). **No `chat.not_a_contact`:** there is no contact test |
| the transcript | `GET /v1/chat/{id}/messages` → `messages`, `total`, `ready`, `handshake`, `viewer_duties`, `accepts_attachments`, `converges_on_its_own` | **served, a different shape.** `{community_id, cohort_scope: "community", kind: "room", messages, total, ready: true, epoch, withdraw_effect: {message, file}}`. No `handshake`, `viewer_duties`, `accepts_attachments` or `converges_on_its_own`. Each entry: `attestation_id`, `attesting_key_id` (= `attested_key_id`), `author`, `attestation_type` (`scores`, or `supersedes` on an edited head), `status` (`live`, `withdrawn`, `recanted`; never `superseded`: an edit is its head, with `edits` naming the row it replaces), `status_attestation_id`, `viewer_ops` (`supersede`, `withdraw`, `recant` on this person's own live row, `[]` otherwise), `body` (null for a reaction, a withdrawn or recanted row, and a row that did not open; `""` for a message that carries a file), `unopened_reason` (`no_body`, `malformed_body`, `key_not_held`, `open_failed`; only on a live row), `content_type: "text/plain"`, `asserted_at`, `mine`, `kind` (always `"message"`), `author_kind` (`voice` in a private room, `person` in a public one), `relation` (`self` or `other`), `author_duties`, `reply_to`, `reaction` (the emoji), `file` (`{name, mime, size, sha256}`), and **`dimension`** on every entry (`chat:message:v1` here). Oldest first by the row's signed instant. Refusals: 404 `community.not_found` (no such room, or this person is not seated in it) |
| send | `POST /v1/chat/{id}/messages {body, content_type?, attachment_attestation_id?}` | **served, a different shape.** `{body?, content_type?: "text/plain", reply_to?: row id (64 hex), reaction?: emoji, file?: {name, mime?, format?, data_base64}}`; `attachment_attestation_id` is not read. Answer `{attestation_id, community_id, cohort_scope, message: <an entry above> \| null, fully_readable, excluded_key_ids}`. Refusals: 400 `chat.message_size` (empty, or over 16 KiB: the same ceiling as 0.5, `MAX_TEXT_BYTES`; **there is no `chat.empty_message` or `chat.message_too_large`**), 415 `chat.unsupported_content_type`, 400 `community.malformed` (a reaction without `reply_to`, or a `reply_to` that is not 64 hex), 503 `community.undecided`, 503 `chat.room_keys_unavailable`, 413 `chat.file_too_large_inline` (a file in a message is at most 12,288 bytes), 400 `community.malformed`, 404 `community.not_found`, 403 `community.author_signer_unavailable`, 403 `community.delegate_may_not_author`, and the room layer's own (`chat.write_failed` 502, `chat.store_unavailable` 503, `chat.epoch_closed` 409). A message's `attestation_id` after an edit is its head's |
| leave | `POST /v1/communities/{id}/leave` | **served** (CSD-102 §3): 200 `{community_id, op: "leave", attestation_id}`. No last-founder and no pair-room check: a person can always leave a room (the owner's ruling, CIRISServer#1071), and the client keys no `community.last_founder`. After it, the room's reads answer 404 `community.left` |
| replace, withdraw, recant | `POST …/messages/{id}/{supersede\|withdraw\|recant}` with `{body}` or `{reason}` | **served, a different shape.** `{body}` for `supersede` (a non-empty body, else 400 `community.malformed`; no 16 KiB check on this route; 400 `community.malformed` too when the id is not a row id); `withdraw` and `recant` read no member: **a `reason` is dropped.** Answer `{attestation_id, community_id, op, supersedes \| withdraws \| recants: <the row id sent>}`. Refusals: 404 `chat.message_not_found`, 403 `chat.not_the_author`, 404 `chat.unknown_revision_op`, 404 `community.not_found`. There is no `chat.message_not_live`, `chat.not_author`, `chat.reason_invalid` or `chat.message_too_large` on this route. |
| a message's history | `GET …/messages/{id}/history` | **retired on 0.6, not ported** (the server owner, 2026-12-04; REV6). No route; the path matches the revise route's, which takes POST only, so a GET is answered 405 (read from the router, not run). The row is `0.6: pending (CIRISServer)` only in the sense that nothing replaces it: the screen does not draw the History control on edition 2 |
| a moderator's flag, clear, appeal, ruling, a viewer's reveal | `POST /v1/chat/{room}/items/{id}/{flag\|clear\|reconsider\|rule\|reveal}` | **Reveal, hide, flag and clear: served since 0.7.7, and drawn by the word `room:moderation` (0.7.9), but for Reveal, which goes by `may_reveal`** (`src/room_moderation.rs:473-475`). Reveal is drawn where a row says so (§2.4); flag and clear are not drawn on edition 2 (CIRISClient#512). Reconsider and rule: **0.6: pending (CIRISServer).** Not mounted, "not day one" (the server owner, 2026-12-04; open question 5): a control for a route that is not mounted is hidden, not shown greyed |
| withdraw my invitation | `DELETE /v1/communities/{id}/invites/{proposal_id}` | **0.6: not in 0.6.0** (CIRISServer, 2026-12-05): no withdraw verb; a sent invitation lapses or is declined; the next wheel answers 501 `community.invite_withdraw_not_in_0_6`.
| the room's row, for who is in it | `GET /v1/chat/{room}/messages` carries no roster | `GET /v1/communities/{id}` (`UserChatViewModel.loadRoster`, edition 2 only): the room row, the node's word for who is in a pair room; a failed read is `RoomRosterRead.Failed`, never a roster (open question 10 asks whether the messages read could carry it) |
| a room's files: list, add, open | `GET /v1/drive?cohort=community&room_id=`, `POST /v1/files {cohort, room_id}`, `GET /v1/files/{id}` | **served, a different shape,** and CSD-007's: `GET /v1/chat/{id}/files` → `{community_id, files: [{attestation_id, author, name, format, size, sha256, digest, status, unopened_reason, asserted_at}]}`; `POST /v1/chat/{id}/files {name, format?, data_base64}` → 201 `{attestation_id, community_id, size, inline: false}`; `POST /v1/files {community_id?, …}` is the same write with the room in the body; `GET /v1/chat/{id}/files/{row}` and `GET /v1/files/{row}` answer `{attestation_id, community_id, name, format, size, sha256, data_base64}` (404 `files.not_found`, 409 `files.bytes_not_held`, 410 `files.withdrawn`). The client calls the first three through `ClientDrive` on edition 2; **it does not call `GET /v1/chat/{id}/files/{row}`**, it reads `GET /v1/files/{row}` |
| rename or move a room file | `POST /v1/files/{id}/rename`, `POST /v1/files/{id}/move` | **served, and refused:** 501 `files.revision_awaits_persist`, en "Renaming, moving or replacing a file isn't available yet." (the id is not in the bundle; CSD-007's gap). Shown as unavailable, never as an error to retry |
| a withdrawn file | `DELETE /v1/files/{id}?cohort&room_id` | **served:** `DELETE /v1/files/{id}` (the person's own file row). CSD-007's |
| pending widenings and removals of this room | not on 0.5 | **served, and not this screen's:** `GET /v1/chat/{id}/pending` → `{community_id, pending, waiting_on_you}` and `POST /v1/chat/{id}/pending/{row}/voice` → `{community_id, attestation_id, leaf, concluded, voices}` (409 `community.not_pending`, `community.already_voiced`, `community.subject_may_not_voice`). They are a room's governance, not its conversation: no control on this screen reads or sends them. Reported to the owner of room governance (CSD-102) |
| a public room's open door | not on 0.5 | **served, and not this screen's:** `POST /v1/communities/{id}/join` → 409 `membership.join_by_vouch_only` for a public room ("A member has to vouch for you before you can join this room."), 403 `community.private_room` for a private one, 404 `community.not_found`; it never seats anyone (`rooms.rs::join_public`; the server owner, 2026-12-04: no screen for it). Join is asking a member to vouch (CSD-102, CSD-110) |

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
  visible: [chat_transcript, input_chat_body, btn_chat_send, btn_chat_more]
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
  - click: btn_nav_back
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

**The CSD/5 model (§2.3, 2026-12-05, registry draft 4 and the model pinned in
`packaging/model/PIN.tsv`).** `check_csd5.py` finds no law broken, and accounts for
every tag literal in `ChatScreen.kt` that carries `_chat_` (the dialogs and their
`${op}` tags are gone). The counts are whatever the gate prints; the remaining
failures are the generated module (`--write-tla` is the coordinator's one step) and
ratchets other cards' files raised.

What the draft fence holds out (Replace and its controls) and why is §2.3. Read from source, not observed on a node: every
`where:` clause and every 0.6 row of §3.1. Observed on a 0.6 node: the facts of §2.4
marked measured.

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

**Pinned without a node** (`ChatVisitTest`, `ChatScreenDrawnTest`): a chat opened again is a new
visit; which reads drop the rows and which keep them; an act that ends after the person went to another
chat, or back, says nothing there and loses no words, those of a Replace included; Send and a held message's Try again say why they are off; a refused
invitation is not waited for; a file, a reply and a reaction in the conversation.

**Not tested here.** Delivery to the other member (two nodes); the MLS handshake
completing (`chat.state.ready` arrives when the peer's row replicates, on the
mesh's cadence); the long-press gesture (no `/long-press`); the
16 KB refusal at the wire, since the button gates it first.

**Stated limit.** This screen shows that a message was signed, by whom and for
whom — it does not show that it was *delivered*. `POST` returning is a local
commit plus a promotion; reaching the other member is anti-entropy's job and
nothing on this surface reports it. Until a delivery receipt exists
(`delivery_receipt:{stream_id}` is a registry family and no route carries it
here), the honest sentence is that one, and this CSD says it rather than letting
a sent bubble imply arrival.
