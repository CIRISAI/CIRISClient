# CSD-005 — People (the Contacts surface, rebuilt on the primitives)

**CSD**: CSD-005 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, wave 0
**Flow**: `testing/flows/csd-005-people.yaml` (floor `>=0.5.225`)
**Reads with**: CSD-006 (the receipt it opens), CSD-091 (the chat a row opens), CSD-103 (the page a group's row opens), CSD-110 (Chats, where a chat is also a row), CSD-149 (the shell; People is its second destination), CSD-092 (the code card in its header), CSD-104 (the key check a row offers; blocked on CIRISServer#683)

```yaml csd:stage
stage: testable
day_one: true
owner: CIRISClient
```

## 1. Mission (why)

**A person can see who they have consented to exchange messages with, add
someone by their code, and open the receipt on any of them; above them, every
group they are in, each one press from that group's page — and the screen
says honestly when the node cannot answer.** The screen is wave 0's proof that
the nine primitives express a real surface: a list, an empty state, a loading
state, and an error state for a read that failed, which is never drawn as an
empty list. Serves **Contextual Integrity**: on 0.5 a contact is a
`consent:replication:v1` grant, and its receipt says so. On 0.6 a contact is an entry
in this node's own directory, signed by no one, and its receipt says that.

**Adding someone takes their contact code, pasted or scanned.** The input a person
shares is their contact code (CSD-092, CC 2.6.8). **On 0.5** (0.5.218), a v3 code that
names their devices resolves with no directory, so a stranger across a table is
addable; a fed-ID also works when this node's directory already knows them; a node
code does not, because a node cannot consent: the node refuses it as
`contacts.unresolvable`, and the card turns that into "That isn't a person's code" and
points at the contact code. **On 0.6** the add takes a person's contact code or a node
code (V4), both day one, and since 0.6.6 a bare federation ID, which the node looks up
(§3.1); one it cannot find is refused (404 `contacts.unknown_fed_id`, with a body),
and so is any code that is not V4. Paste is always present. The QR scan is an extra
way to fill the same field, never the only one.

## 2. Surface (what)

```yaml csd:surface
surface: contacts
screen: Contacts
```

**Under the destinations shell this card is the People list** (the client
lead's decision of 2026-12-14, CSD-149 §6.3, 5): the People destination opens
on it. It holds two sections, **Groups** above **Contacts** (the client lead,
2026-12-18, CSD-149 §6.3, 10, as recommended). A chat with a person also opens
from its row on Chats (CSD-110); the row's Open chat here stays. Every app draws
this (CIRISClient#383, `PeopleDestination.kt`; the destinations shell is the
app's only shell since CIRISClient#547).

**Groups: one row per group the person is in, each opening that group's page.**
The section is `GET /v1/communities` (its contract: CSD-103 §3.2 A1), and a row
opens CSD-103 for that group (`row_contacts_group.<group>`, the tag CSD-149
§2.11 plans through). A row draws the group's name as the node serves it and
its circle as a `ScopePill` (CSD-149 §2.3: this list spans circles). The pill
has no `group` slot here: the row is titled by the group's name, so the slot
would say it twice (the same call CSD-110 makes for a room's row). On 0.6 every
room says `cohort_scope: community`, and 0.6 founds no household (§2.1, the
acceptance). The rows are in the order of their names, which the section says
above them ("Sorted by name.", CSD-149 §2.6, 4). The row's press and its Open
chip are one act (`open_group`). Adding, inviting and removing a member are on
the group's page and not here (CSD-149 §2.2).

**Which rooms are groups.** Every room the read lists that the node does not
call a pair (`is_pair_room`, 0.5 `kind: pair`): a pair's roster is fixed and
it is a conversation, on Chats. A room of two that the node does not call a
pair is a group here, though Chats lists it as a chat (CSD-110 §2.0): it is
how a person reaches the page, the rule and Leave of a community of exactly
two (CIRISClient#523). A room the node marks `unfinished_chat` is no group either (CSD-110). The rule is
`peopleGroups` (`ContactsViewModel.kt`), and each row opens that group's own page (CSD-103). The room a 0.6 node keeps for notes to
self is never a group row while the notes read is answered: the row does not say
what a room is (CIRISServer#1027), so People reads `GET /v1/notes` once the groups
answered with any group, and a room whose id that answer names in `self_rooms`
(CSD-008 §3) is left out, by the same rule as CSD-110 §2.0 (the client lead,
2026-12-18, open question 11). Where the notes read did not answer, the room
cannot be told from a group of one and is drawn as one, with CSD-110's line for
the same read under the section ("Your notes couldn't be loaded."). A re-read of
the groups lets the notes answer go and asks it again. Where every listed group
is a room the notes answer names, no row is left, and the section says "You
aren't in a group yet." inside its populated block: the model checks one
group, so it cannot say "none left", and the sentence is the empty state's.

**The Groups section is its own read.** It asks when People opens and when the
person presses Refresh, and a read that failed or was refused is said in the
section's own line with its own Try again, while the contacts stay; a contact
read that failed leaves the groups drawn. Nothing in either section is drawn
from the other's read.

**New group.** The Groups section's header carries "New group" (`group_new`;
the client lead, 2026-12-19). It opens CSD-102's founding card, drawn here as
one `CardShell` (`founding`), as CSD-110 draws it beside New chat: the same
card, the same write and the same outcome lines, under the words "New group".
The write is CSD-102's and is not modelled here. A group founded this way is a
private room, founded by this person alone, the others invited; there is no
public option (private rooms only, until blocking and the moderation operations
are proven on a real node). Once the node applied the founding, the groups are
read again and the new group is a row of the section.

**One title (CSD-149 §2.1, 1).** Under the destinations shell the top bar says
"People", and the screen draws and publishes no title of its own. The search
field's hint is "Search people"; a pasted key id is still matched.

**A row shows a name, not a key (the client lead, 2026-12-19).** Under the
destinations shell a contact's row is titled by the person's name, with no
fragment of their key under it: the key is in the row's receipt, where it
already is. The fragment stays on a row only where it is what tells rows apart:
the row has no known name (it reads "Someone you haven't named yet"), or another
row of the list has the same name (`rowsThatShowTheirKey`,
`PeopleDestinationTest`). A held code's row keeps its fragment: it has no name
and no receipt. Beside "Open chat" a row doesn't say that the chat is open; it
says what is news: "No messages yet", or a request and where it stands.

**A row shows who it is.** A person is their letters in a circle, in the colour
they have in a chat (`InitialsCircle`); one without a name here is the outline of
a person, and a device the sign of devices. Until 0.7 the tile held the state of
the key, and since a 0.6 row carries none it was a question mark beside everybody.
What stands about the key is in the details, in words (`txt_contacts_key_state`:
"This person's key", then the stance the device sent; one it did not send is named with
what else was not provided). A group has the sign of several people, in its row and on "New
group"; "Add contact" has a person with a plus and "Share my code" a code.

**Contacts is People's first page** (CSD-149 §2.7, §2.11): `nav_map` derives
`destination_people`, and the shell shows it directly. (The grid of circles and
tabs placed it on People in every circle; it was deleted in phase 2 of
CIRISClient#547.) The visible title is "People"; the screen class, the nav id
and every `contacts_*` tag keep the Contacts name.

```yaml csd:shows
registry_sha256: 2143184473b97c5f807422276788a54a78a41798e68b720decd4dea968e125da
fields:
  - ceg: "consent:{kind}"
    bind: {kind: replication}
    use: display-only
    type: string
    example: "consent:replication:v1"
    renders: "What it is — on 0.6 the row carries no grant, so it is named under For support as not provided and names no consent (§3.1). In its place stands the app's own 'A contact kept on this device only. Nothing was signed.' (en mobile.receipt_contact_local), but not where a removal ends the contact on all of this person's devices (contacts:remove-ends-contact), which the same sheet says under Remove (CSD-006 §6, open question 3)"
    tag: receipt_dimension
  - ceg: x_private:subject_key_ids
    use: display-only
    type: "list[string]"
    example: ["wa-peer-4a19c2"]
    renders: "the heading of Details is their name; the key is under For support"
    tag: receipt_subject
  - ceg: x_private:attesting_key_id
    use: display-only
    type: string
    example: "wa-self-88b1"
    renders: "Who sent it — the granting key off the wire (GET /v1/contacts carries grant_receipt since 0.5.217), glossed 'The person who consented' because since 0.5.211 that is the owner's fed-ID, not this node. On a node that sends no grant it has no row and is named under For support as not provided — never 'this node' by rule"
    tag: receipt_attester
  - ceg: x_private:cohort_scope
    use: display-only
    type: string
    example: "federation"
    renders: "Who can see it — the grant's cohort_scope off the wire, folded to a circle. It is the consent AUDIENCE the person chose (peer.rs::add_contact, default federation), NOT a constant CC 3.3.7 fixes, so a grant-less row has none, and names it as not provided, rather than 'Everyone' by rule. What you send each other is not public either way."
    tag: receipt_scope
  - ceg: x_private:trust_state
    use: display-only
    type: "enum[trusted,untrusted,blocked,unknown]"
    example: "trusted"
    renders: "a chip on the row naming this node's stance on the contact's KEY: Key accepted / Key not accepted / Blocked / Key not decided — never 'trusted', because a contact is not a trust edge (CC, 2026-11-27); tagged per row (PeopleTags.rowTrust) so the state is readable without opening the receipt. Drawn ONLY when the node's row carries a `trust` member (`contacts.trust_sent`, §2.1). A 0.6 row has none (CIRISServer v0.6.7 `src/contacts_chat.rs` `list_contacts`), and an absent member is no chip, never 'Key not decided': that would be a stance nobody took (CIRISClient#372)"
    tag: "contacts_row_trust_*"
  - ceg: x_private:contact_input
    use: emit
    type: string
    example: "CIRIS-V3-AB12-CD34-…"
    renders: "the one Add contact field, labelled for a contact code; a fed-ID is also accepted. Scanning fills this same field and does NOT submit: adding someone writes a consent grant (CC 3.3.7), so the person sees what they scanned before they grant it"
    tag: input_contacts_add_key
  - ceg: x_private:contact_add_outcome
    use: display-only
    type: "enum[added,already,pending,refused]"
    example: "already"
    renders: "'{who} is saved as a contact.' on a fresh grant, and under it where the request to them stands (`contact_request` below), because a saved contact does not say whether that person was reached (CIRISClient#646); 'Already in your contacts.' when the node returns freshly_emitted: false (the same person twice is a no-op, not an error); 'pending' on ANY 2xx that carries a reason_id (202 contacts.awaiting_key_body: a v3 code names a key this node does not hold yet; also contacts.unreachable / contacts.awaiting_consent) — nothing was written, the card's line (contacts_add_pending) says {who} is not a contact yet and offers no Open chat, and the code becomes a pending row (CIRISClient#188); the refusal block otherwise. {who} is the person's name, never their key or urn (CIRISClient#406): with no name known the lines are 'This person isn't a contact yet…' (`contacts_add_pending_unnamed`) and 'This person is saved as a contact.' (`contacts_saved_unnamed`), a sentence of its own so the line never starts lowercase (CIRISClient#414). A refusal's detail is drawn only where it says something the headline does not: the node's own English for the same reason id is not drawn under the bundle's line (a truncated code read 'didn't come through whole' twice). Adding by federation ID a person this list already holds (matched on the person key: `key_id`, `fed_id` or `identity`) is 'Already in your contacts.' with that contact's chat offered, no request sent and no pending row; a not-yet whose key names a listed person is the same (`contactForPerson`, `ContactCodeViewModelTest.addingAnExistingContactByFederationId…`)"
    tag: contacts_add_already
  - ceg: x_private:pending_contact
    use: display-only
    type: string
    example: "bob-x"
    renders: "a row of its own ABOVE the contacts, never a contact row: 'Waiting for {who}'s key' ({who} is the person's name where this device knows it; with none, 'Waiting for this person's key', `contacts_pending_title_unnamed`: never the fed_id urn or the key, which is the row's mono meta line, CIRISClient#406), the node's sentence for the not-yet under it by reason_id, and a status line (contacts_pending_status_*: 'Asked {count} time(s); asks again on its own' / 'Stopped asking for now' / 'Not added: {why}' after a refusal by id). No receipt — no grant was signed — and no Chat chip: POST /v1/chat to a non-contact is chat.not_a_contact. Try again (btn_contacts_pending_retry_*) asks now; Forget (btn_contacts_pending_forget_*) drops the code and changes nothing on the node. The code is POSTed again on a bounded backoff (2 s doubling to 60 s, 20 asks, then it waits for a refresh) until the node answers without a reason_id, the key turns up in GET /v1/contacts on its own (ciris-server 0.5.231 completes it itself), or the node refuses"
    tag: "contacts_pending_*"
  - ceg: x_private:contact_reach
    use: display-only
    type: "enum[connected,sent,waiting_to_reach]"
    example: "waiting_to_reach"
    renders: "under a contact's name, from `reach` on the row and never inferred from `mutual` or a route: nothing on `connected`; 'Sent: waiting for them to answer' on `sent`; 'Waiting to reach them' on `waiting_to_reach`. A row that says either of the last two never says delivered, and a word the client does not know renders as `waiting_to_reach`"
    tag: "contacts_reach_*"
  - ceg: x_private:contact_request
    use: display-only
    type: "enum[sending,not_sent,not_known,waiting_for_them,declined,open]"
    example: "not_known"
    renders: "under a contact's name, where the request to them stands as far as this device was told since the app opened (CIRISClient#646; `ContactOpens`, in memory, the same value and the same words the chat draws, `ContactRequestLine.kt`): 'Your request is being sent.'; 'Your request hasn't been sent yet.' and the node's reason by its id, when it gave one; 'Your request may not have reached {who} yet.' after no answer, or an answer that could not be read; 'Waiting for {who} to accept', 'Opening the conversation with {who}' or 'Waiting for {who} to start it' while the room waits; '{who} declined your request.' where a node that keeps requests says so; nothing once it is open. It never says delivered. `not_sent` and `not_known` have Try again. Not drawn on a row whose own invitation waits, nor 'waiting' on a row that says they added this person back (`mutual`). While it is drawn, `reach` is not"
    tag: "txt_contacts_request.*"
  - ceg: x_private:contact_stale
    use: display-only
    type: "enum[stale,not_stale]"
    example: "stale"
    renders: "'Not heard from since {date}' from `last_heard_at` when `stale` is true, with the removal this card already offers. Only a label: someone away and someone who reinstalled and came back as a new person look the same here, so it says neither, and the row stays. `last_heard_at: null` is not stale"
    tag: "contacts_stale_*"
  - ceg: x_private:pair_room_invitation
    use: display-only
    type: string
    example: "chat:pair:v1:3f…"
    renders: "ciris-server 0.5.218 (CIRISServer#706): a two-person room opens by invitation, and the invitation waits in `GET /v1/self/invites` (`is_pair_room: true`). It is shown on the row of the contact it comes from — matched by the invitation's `group_id`, which IS that contact's `chat_community_id`, never by `proposer_key_id` (the other person's NODE); on 0.6 by `chat_with`, the person's key, because the 0.6 row names no room id; and only where the node proved who sent it, or does not say (`inviter_proven`, since 0.7.7): one it did not prove is never on this row, it stands apart in CSD-109's section — as the flag 'Wants to talk with you', with Accept and Decline in place of the Chat chip. Tapping the row or the receipt's Chat goes to the accept confirm too, because opening the chat IS accepting it. An invitation from someone who is not a contact is not shown here (a room with a non-contact cannot carry a message, `chat.not_a_contact`); a household's or community's invitation is CSD-106's inbox"
    tag: "contacts_chat_invite_*"
  - ceg: x_private:pair_room_answer
    use: emit
    type: "enum[accept,decline]"
    example: "accept"
    renders: "Accept, behind the shared ConfirmSheet with three facts: From (their name, or 'Someone you haven't named yet', then the head of their key so two people with one name can be told apart; never the whole urn, CIRISClient#414) · Who is in it ('You and {who}') · Who signs ('You. Your answer is signed for you and sent back to them.'), then the chat opens — `POST /v1/chat` accepts the held invitation from that contact (CSD-091) and the room reads 'Joining the conversation with {who}' until both devices have caught up. Decline, one step: the row says before the press 'If you decline, they will be told.', because a decline is a signed row that reaches them; the press sends `POST /v1/self/invites/{proposal_id}/decline`; a refusal is shown by its id (`contacts_chat_decline_refusal`) and the invitation stays"
    tag: "btn_contacts_chat_accept_*"
```

Once an Accept went out the row offers neither answer, whatever was read before the device took it; one that failed
brings them back. An invitation that the device lists after that is a new one and offers both again, also where it
has the same id: from server 0.6 on an invitation goes by its room's id, so one back into a chat this person left
has the id of the first (`ContactOpens.saidYes`, `ContactOpens.askingInbox`, `ContactsViewModel.pairInvites`). The
two buttons stand under the row's text, as those of a waiting code do, so each is whole on a phone with large text too.

**The receipt renders all five facts every time, and reads all five off the
wire.** Since ciris-server 0.5.217, `GET /v1/contacts` attaches
`grant_receipt` per row (`src/contacts_chat.rs:1704-1712`; built at
`src/peer.rs:1524-1559`)
carrying `attestation_id`, `attesting_key_id`, `dimension`, `subject_key_ids`,
`cohort_scope`, `for_key_id`, `consent_prefixes`, `asserted_at`, `valid_until`
and `row_expires_at`; the row's key is `grant`, `null` when the node holds no
readable receipt. `models/federation/Contact.kt` decodes it as `ContactGrant`
and `ui/screens/PeopleSupport.kt::contactReceipt` reads every fact from it:
`subject_key_ids` → who it is about, `attesting_key_id` → who sent it,
`cohort_scope` → who can see it, `dimension` → what it is, `consent_prefixes`
→ the rule it follows, `for_key_id` → which of my agents it is for
(`PeopleSupportTest.aContactReceiptWithTheGrantEnvelopeFillsAllFiveFactsFromTheWire`:
`wireFacts == 5`).

**A grant-less row says "not sent", never a guessed value.** Against a node
older than 0.5.217, or a `grant: null` row, the subject is the row's own key
(wire); on 0.5 the dimension is `ByRule` — a contact IS a `consent:replication:v1`
grant (CC 3.3.7) and the route serves nothing else (on 0.6 see §3.1: no consent is named); and the attester, the scope
and the rule are `NotSent`. The scope is not `ByRule`: the grant's
`cohort_scope` is the consent audience the person chose
(`peer.rs::add_contact`: `audience … unwrap_or(FEDERATION)`), so a grant-less
row cannot know it (`aContactReceiptWithoutAGrantSaysWhatItKnowsAndWhatItDoesNot`).
A member the grant carries but leaves empty is likewise `NotSent`, but for its signer: a consent that names none is `Missing`.

**Add contact is reachable whatever the list holds.** The header carries a
LABELLED action, `btn_contacts_add_open` ("Add contact", with a person and a
plus), in browse mode on every list — empty, populated, or holding only
pending rows. It toggles the add card, and opening it scrolls the list to the card: under
a few groups it is below the fold of a small phone. Over a list the node answered empty and
that is not searched, the card opens by itself as well, beside the empty state
(the flows depend on the card); over a populated list the header action is what
opens it. A read that failed, was refused or is still out opens nothing: nothing
is known about the list then. The populated list is the common case: the canonical shows up as
a contact on every trace-sending node (CIRISServer#775). The card stays up
while the last add's outcome is showing, so a first add from the forced card
does not vanish with its "Open chat" the moment the list stops being empty.

```yaml csd:states
populated: {tag: state_contacts_list__populated}
empty:     {tag: state_contacts_list__empty, renders: "No contacts yet (or: No contacts match “q”), drawn for every list the node answered empty (L3: an answered empty is drawn as empty, never as nothing). Over an empty, unsearched list the add card (card_contacts_add) is drawn BESIDE it, under it, because that list has exactly one useful next move; a list holding only pending rows is populated, not empty"}
loading:   {tag: state_contacts_list__loading, renders: "the frame with a progress affordance and NO sentence, on every read a person asked for: the rows of the last answer go when the list is asked again (L3). The list's own read, 10 s after its last answer, keeps them, and so does the read after this person's own removal or new name: the one removed goes with the answer to the removal, and the others stay where they are"}
error:     {tag: state_contacts_list__error, renders: "a read that failed (no answer, a 5xx, or a 404 with no reason id): 'No answer came back for your contacts' with Retry (btn_contacts_list_retry), and no row under it. A refusal: the node's reason by its id. Never the empty state, never the add card by itself, and no version of any server"}
```

**The tags are the destination's** (CIRISClient#547): People is drawn by the
destinations shell, every app's shell since 0.6.16, and it draws the names §2.1's
`list` block derives (`state_contacts_list__<state>`, `PeopleTags.LIST_*`); a
refusal there is `state_contacts_list__refused`, beside `error`. The contacts
picker Delegations opens (the same screen with no destination) still draws the
`was:` names (`contacts_list`, `contacts_empty`, `contacts_loading`,
`contacts_error`); the flows drive the destination's.

`error` and `empty` cannot look alike: `StateBlock` gives error the `danger`
tone, the `error` glyph, a hairline box and an uppercase label, and empty the
`mute` tone with none of those (`PrimitiveRulesTest.errorNeverLooksLikeEmpty`).

### 2.1 The screen as a function of its inputs (CSD/5)

The three blocks below are the People list in browse mode: what it holds, what it
draws from that, and what the person can do (`FSD/CSD5.md`, how-to in
`FSD/CSD5_GUIDE.md`). `packaging/check_csd5.py` walks every state they allow and
checks the thirteen laws in each; `formal/csd5/CSD005.tla` is the same model for TLC.
Where the blocks and `ContactsScreen.kt` disagree, the blocks say what the screen
must do and §6 lists the difference as a code gap.

**One surface, four cards.** `contacts` is shared with CSD-006 (the receipt),
CSD-092 (the code card in the header) and CSD-109 (who wants to connect: the first thing on the page, above
Groups, where somebody does; the ignored ones above the contacts).
This card takes the reading that they are one screen whose parts are drawn by
different files: this card models `ContactsScreen.kt`, CSD-092 owns
`ContactCodeCard.kt` and CSD-109 owns `ContactRequestsSection.kt`, and each adopts
for its own file. While the share-code card is open it replaces this body, so the
model is the body with that card closed. That reading is CIRISClient's to confirm
(§6, open questions). Picker mode (Delegations choosing a peer) reads another route
and is not modelled.

**What the model leaves out.** Search filters the held answer and asks nothing, so
it is an untracked field. "Added", "already a contact" and "waiting for their key"
are three words for one answered write (§6 item 2), and the add card's refusal is one
line for every refusal id. The device code is a second kind of answer to the same write: the
node answers 200 with `kind: node` when the code names a device and no person (§3.1).
The card then draws "That is a device's code, not a person's. Ask them for their contact
code: People → Share my code." (`mobile.contacts_add_device_code`,
`txt_contacts_add_device_code`), in the plain tone, with Close and with no "Open chat":
there is no person to open one with. It is an answer and never a refusal: the node did
record the device, and the list is read again. The write declares both kinds
(`answers: [user, node]`), so the model reaches `result = device_code` by the `node`
answer and draws that line as its own instance. A refused add and an add with no answer are two
values with two tags. A held code (CIRISClient#188) is a code the view model
holds, not a row the node sent: the model draws it from the `held` member of the
contacts answer, as the code does (a list of only held codes is not empty), and
leaves out its timing, the bounded backoff (2 s doubling to 60 s, 20 asks;
`CSD5.md` §6 item 1), and what Try again sends (the code the person already pasted,
which no field here shows). The small lines a row can carry under its name
(where the request to them stands, how far the add got, "not heard from since", "this grant does not cover chat") and the
line of a device's row are one `flagged` member: the model does not say which of them a
row has. A row whose every record is `kind: node` is a device this node can dial and no
person: it stays in the list, because the node holds it, says so under its name ("A
device, not a person. There is no one to chat with here.", `mobile.contacts_row_device`),
draws no Open chat on the row, and is removed from its receipt like any other row
(`DELETE /v1/contacts/{key_id}` removes the record whose node is that key, §3.1). Removal is one
answered write drawn as one of four wordings of the outcome line. A person whose code named several nodes is one row on 0.6, its second line saying how many nodes (`contacts_nodes`, no tag of its own). Picker mode (Delegations choosing a peer,
`GET /v1/federation/peers`) is another screen, now in `PeerPicker.kt`, modelled in CSD-055;
this file no longer draws it (§6, open question 3).

**The camera is context, not a read (CIRISConstitution#282, ruling 1; registry draft 7).**
Whether this device can scan a code is the context key `camera`, `ready` or `none`: a
fact of the device that the shell knows without asking a node, settled before the screen
opens. The card had it as a local read, `scanner`, with a read's four outcomes, of which
a person never saw the loading or the error. As context it has none of them: where
`camera = ready` the add card draws the scan control, and where `camera = none` it draws
the sentence that says to paste. A permission granted or refused while the screen is open
is a change of a context value, which ends the run: the screen opens again under the new
value and its locals start over (the add card as it opens, the field empty, no outcome
line). Context never carries a node's answer. Under the destinations shell the app settles
the value where the shell opens People (`CIRISApp.kt`, `settledCameraAccess`), before the
screen is composed: a camera this app may use, or may still ask to use, is `ready`; access
refused, or no camera, is `none`. The prompt is then the person's own press on the scan
control, and an answer that changes the value opens the screen again
(`ContactsScreen.kt`, `key(cameraContextOf(access))`). A run can say which value it has
(`CIRIS_VARIANT_CAMERA=ready|none`, test mode only), so a machine with a camera can show
what one without draws.

**An add sends the request, and the row says where it stands (CIRISClient#646).** What invites the
other person is not the add, which gives them only this person's two addressed rows (below), but
the first `POST /v1/chat`, which founds the room. It used to wait until the chat was opened, and
ended when that chat was left, reopened or slow; the row said "is now a contact" all the same. Now
an answered add asks it at once, except where an invitation from that person is already waiting:
asking would accept it, and accepting has its own sheet. One that was not proven (CSD-109) is not
from them and stops nothing. The card says so beside its button, before the press: "Adding someone
also sends them a request to chat." (`add_sends_request`). That adding someone by their code
delivers the request is the owner's ruling (2026-12-22). One request per person is out at a time,
held by the app above every screen (`ContactOpens`): the add, New chat (CSD-110), the chat
(CSD-091) and Try again join the one that is out, and leaving a screen ends nothing. It waits 90 s,
longer than the 30 s a node may itself wait inside that call. Coming back to the app looks once for
each request that did not leave or may not have (CSD-091 §2.3.1: a look sends nothing); sending it
again is the person's own Try again. Sign-out and another node end and forget all of them. Each
attempt has one request id, eight characters, in this app's log lines and in the header
`x-ciris-request-id` on `POST /v1/contacts` and `POST /v1/chat`. **Where the
node keeps the request itself** (the feature `contacts:connect-request`, since 0.7.7), and only
there, the add and the open say `connect_request: true`, and the node carries on after the screen,
the app or this device closes. The add then asks by itself: its answer carries the `request`, no
second call goes out, and an invitation from that person that was proven is accepted by the add
(the node's rule for this add, and for `POST /v1/chat` with or without the member). Where each
request stands is `GET /v1/contacts/connect-requests` `{requests, total}`, read with the contact
rows (on opening, on Refresh and on the 10 s read, also while the add card is open; no poll of its
own). One such read is open at a time and whoever asks shares it; Try again and Cancel wait for the
one that is out and then ask once more, so an answer from before the press is never shown
(CIRISClient#647, `SlowNodeReadsTest`). It feeds the same line: `preparing`, `finding_keys` and
`sending` are "being sent"; `held_for_them` (a mail node has it or has passed it on) and
`delivered` are "Waiting for {who} to accept"; `accepted` draws nothing; `declined` and `stopped`
("hasn't been sent yet") have their own. A `reason_id` (`connect.*`) adds the bundle's sentence for
it, and nothing where the bundle has none. Only `direction: out` is read: an `in` entry is an
invitation. Try again is then the node's own (`POST …/{request_id}/try`), also offered while it
waits for its next try, and "Cancel this request" (`DELETE …/{request_id}`) is offered while the
node is at it and nothing has left: what a mail node already has cannot be called back, and a
request that stopped (cancelled, or given up) has Try again alone. A stage this app does not know
changes nothing. The log has each stage with its reason and what each node answered. Not in the
model as a value of its own: it is one of the small lines a row can carry (`flagged`), and its Try
again is the unconfirmed first open (gap `add-sends-request`), so it is drafted and not gated.

**A press on a contact never invites (CSD-110 §2.0, CSD-091 §2.3.1).** It asks whether there is a
chat. There is: it opens. There is none: the start sheet of New chat opens over People
(`StartChatSheet`), and only its confirm invites. Anything else is one line on that row
(`txt_contacts_look`) and nothing opens. While this device is still getting the contacts from the
person's other device (`catching_up`, 0.7.8) the list says so in CSD-110's words and never that
there are none. A contact with no name says "No name yet", and where it came from when the node
says (`source`, 0.7.8). They asked this person: the accept sheet opens. People opens
as a visit of its own (CIRISClient#701): the whole list and no search, no line of the last visit, and
no sheet by itself. An add, a removal or a decline that was still out when People was left goes on;
what it did is in the list, and it is not said later. An
invitation marked `superseded` is on no row. A node before 0.7.8 also marked one from a person who
had started over, so there a press that finds no chat but such an invitation opens the accept sheet
for it. The model's `chat` leaves for the chat, which is the
first of these; the sheet's own model is CSD-110's.

```yaml csd5-draft
view:
  - {id: look, primitive: FieldRow, per: contact, tag: "txt_contacts_look.$keyId"}
  - {id: catching_up, primitive: FieldRow}
```

**One outcome line for the three writes that report on this screen (CIRISConstitution#282,
ruling 2).** The add, the remove and the decline each used to keep a line of their own,
each staying until closed, so a person could have three showing. The card now keeps one
local, `result`, and one line in one place, under the header and above the Groups section:
it says what the last of those writes left, and the next one's result replaces it. On the
ruling's conditions:

* **Every result is drawn when its write ends**, a refusal by its reason id. The add's
  answer, its device-code answer, its refusal and its no-answer; the removal's answer, its
  refusal and its no-answer; the decline's refusal and its no-answer. A decline that was
  answered clears the line and is shown by the invitation leaving the row (`observed_by:
  invites.waiting`).
* **No answer is never drawn as a refusal.** Each write's `on_fail` sets another value
  than its `on_refused`, and the add's two are two instances with two tags.
* **The line is attributable to one write: it names the act it answers.** Each value of
  `result` is one act's outcome (`add_refused`, `remove_failed`, `decline_refused`), and
  the words of each say which act it was.
* **An add's result that leaves the card open keeps the field in view** (client 0.7.0).
  The line is above the list, so its arrival pushes the list down by its height; on a
  phone that took the add card, and the code the person has to change, below the fold
  (Android harness, csd_005 federation-ID re-add). On the add's refusal, its no-answer or
  its device-code answer, while the card is drawn, the list scrolls to the card
  (`keepAddCardInView`, `addCardIndex`, `PeopleSupportTest`). Where the person is on the
  list is not a model value, so the model is unchanged.
* **A refusal can be replaced by a later result before the person has read it** (the
  ruling says so plainly). Nothing false stays on screen: who is a contact is what the
  list read says, and whether an invitation waits is what the inbox read says.

The line has one Close, which puts it away and changes nothing else; leaving the screen
lets go of it. It is not part of the add card and does not hold the card open. An answered
add empties the field, because the code was taken; a refused or unanswered one keeps the
code so it can be corrected, and the line stays until the next result or Close. "Open
chat" is offered on the line while it says a person was added. The retry of a held code
and the accept do not write to the line: the first is shown on the held row, the second
leaves the screen. The line names its act above its words ("Add contact", "Remove contact",
"Decline invitation"), because a refusal's own sentence is the node's reason and need not
say which act it refused. Under the destinations shell the app draws this line
(`PeopleDestination.kt` `PeopleOutcomeLine`, from `ContactsViewModel.outcome`, a snapshot
taken when the write ended). The grid drew three lines; it went in CIRISClient#547.

The
screen asks the contacts, the invitations, the peers and the groups when it opens, so `idle`
lasts only until then. Nothing is asked before that except when the owner's session arrives, which
is the earliest the owner-gated list can be answered: the app builds the list's model at startup,
before any session, and a read then is refused (401 `auth.owner_gate.missing_bearer`), which
Contacts used to draw right after the first run (CIRISClient#554). CSD/5 has no read a screen starts by itself, so the model
writes that first read as the act `load`, offered once while nothing has been asked
and drawn by no control (as CSD-093 writes `probe`). Refresh asks the same reads
again. A run that walks this card (`testing/gate/case_overlays/destinations/chat_with_person.yaml`)
lists `load` as the app's own act, so the person is never planned to press Refresh
to see their list.

**The list reads itself again (Eric, 2026-12-06: it is "supposed to refresh itself").**
While the list is on screen and has been answered, 10 s after the last answer the contacts
(`GET /v1/contacts`) and the invitations to talk (`GET /v1/self/invites`) are read
again. Nothing is drawn for the read: no spinner, and the rows stay. The answer is
shown only if the session and the node are still the ones on screen and it differs from
what is shown, and only when both reads answered. A quiet read that fails or is refused
draws nothing and keeps the list and its invitations; it is logged. It stands back
while the list's own read, an add, a decline or a remove is out, and while the add card,
a receipt or a confirm sheet is open, so a row is not replaced under an open sheet. One
runs at a time, and a slow answer lengthens the wait to as long as it took, up to 30 s
(CIRISClient#647). An answer to a read asked before a change the person made (an add, a
remove, a rename, a decline) is dropped for the read asked after it. Refresh remains, and is still where a failed read is reported. The
peers are not part of it.

**Every write here is checked against CC's table, read as CC reads L6 (CC 4.5.13).**

* **Adding a person signs two rows, so it is confirmed.** On 0.6, `POST
  /v1/contacts` writes the dial hints of the nodes the code names into this node's
  own directory (§3.1). When the person's key is open on this node, or another node
  of theirs answers for this one, it also signs the person's owner binding of that
  node and their device occurrence, both at `self`, both addressed to the contact,
  so that the contact's node can find them and seal an invitation to them (v0.7.5
  `src/contacts_chat.rs:1171`, `:1180`; `src/rooms.rs:4464-4543`). Once this node
  holds a key of the contact's, it sends them those rows, sealed
  (`send_contact_rows_sealed`, `src/rooms.rs:5111`). A row addressed to one
  recipient is placed at that recipient too, so it widens unless it is entered on
  a surface of that recipient alone (registry draft 8, CIRISConstitution#290),
  and the write says `addressed: true`. `identity:occurrence` attest confirms at
  every scope, so the model holds Add and Try again to that cell either way. The sheet in
  front of each says who is added (the name this device knows for a pasted ID, else the
  head of the code: a code holds no name to show), what their devices learn ("Which
  devices are yours, and how to reach them.", and that they are sent a request to chat)
  and who signs; only its confirm sends the write, once. The first open of the pair
  room is a confirmed step of its own (CSD-091: a `membership:{stage}` attest,
  confirm `true`). The app sends that open with the add, with no sheet (§6:
  `add-sends-request`). On 0.5 the add signed a `consent:replication` grant; this
  model follows 0.6. That first open is not in these blocks: its sheet is drawn or
  not by what the dry run's answer says, and an answer carrying members that the
  screen branches on comes after the cut (CIRISConstitution, 2026-12-02; open, owner
  CIRISConstitution). It stays written in CSD-091 §2.3.1.
* **Removing a contact is a way out.** On 0.5, the grant's withdraw; on 0.6 the node
  deletes its own directory entry, and from 0.7.7 on it also signs the withdrawals of what
  the add addressed to that contact (open question 6, CIRISConstitution: the model keeps
  0.5's withdraw row on this write). One step with no confirm, the way back (adding again)
  offered after it. CC's one condition: if the same press also destroyed the person's only
  copy of something, that part would be confirmed. A removal destroys no copy the person
  holds (on 0.6 a contact is a local directory entry; CC's ruling), so it is one step, on the
  receipt. Because nothing asks first, the receipt says what the press does before it is made
  (`remove_means`, `txt_contacts_remove_means`), by what this node does: on any edition other than 1
  (0.6, or not yet read) "They are taken off this device's list of contacts. Nothing is signed and
  nothing is sent to them."; on edition 1 (0.5) that the consent to share with them stops. A node
  that names the feature `contacts:remove-ends-contact` (since 0.7.7) signs the withdrawals of what
  was addressed to that contact (CC 2.6.8: withdrawing the binding ends the contact on every node of
  the signer), and there, and only there, it says "They are taken off your contacts on all your
  devices. Their devices are told that you ended it. Chats and groups you share stay, and you can
  both still write there." After the act the line says how far it reached, from the answer:
  `withdrawn_everywhere` true "Removed {who} from your contacts on all your devices.", false "Removed
  {who} from this device's contacts. Your other devices may still list them.", and today's sentence
  where the node sends none, or where nobody signed because the row named no person. {who} is what
  they were called while they were listed. The way back is on that line: "Add them again"
  (`btn_contacts_add_again`) opens the add card with their federation ID in its field where the row
  carried one, and the add asks its question as always. They stay listed on the other person's side,
  no longer `mutual`; no request appears there, and asking again is a new request.
* **Accepting an invitation to talk** attests a `membership:{stage}` row at stage
  `acceptance`, confirmed `always`, placed at `community`: every room the server founds,
  a two-person chat included, is a community, and households are not in 0.6 (CIRISServer
  775fd259 `src/rooms.rs:5551-5552`, `pr::accept_invitation(.., GroupKind::Community, ..)`
  put as `membership:acceptance`; the later-device path at `4653-4654` is the same call).
  The card said `family` until 2026-12-13, against CSD-091 §2.3 and the server; the
  `always` cell reads no scope, so the confirm does not move. No `observed_by` is given for it: the press leaves this screen,
  and the read that shows the acceptance is the chat screen's (CSD-091).
* **Declining one is a way out, one step** (CC 4.5.13), as is declining any
  invitation, a community's or a pair room's (CSD-106 draws the community ones). The
  decline writes a row: a `membership:{stage}` attest at stage `decline`, its
  `refs.answers` the proposal row, signed by the person the proposal names (CC's
  ruling; CIRISServer 0.6). It is not a withdraw, which is the inviter's verb. The
  pinned attest cell answers by stage (`packaging/model/PIN.tsv`): confirm is `true`,
  and `false` at stage `decline`. The write names its stage, the gate reads the cell
  there, and the decline is sent in one step from its Action. It reaches the other
  person, so the row says so before the press: "If you decline, they will be told."
  (`chat_decline_told`). It can't be taken back, and the answer to one can put another
  row where that one stood: after the rows were moved, none takes a Decline for 0.7 s
  (`rowsStand`; CSD-109).

```yaml csd:inputs
# `camera`: whether this device can scan a code, `ready` or `none`. A fact of the device that the shell knows
# without asking a node, settled before the screen opens (registry draft 7; CIRISConstitution#282, ruling 1). It
# is never a read: there is no loading and no error of it. A permission granted or refused while the screen is
# open ends the run, and the screen opens again under the new value with its locals at their start.
context: [window, camera]
local:
  add_open:       {type: bool}
  # "New group" is open: CSD-102's founding card, drawn in the Groups section.
  founding:       {type: bool}
  add_key:        {type: text}
  # THE ONE OUTCOME LINE (CIRISConstitution#282, ruling 2): what the last add, remove or decline left on the
  # screen, replaced by the next one's result. Each value names the act it answers, so the line is attributable
  # to one write. `*_refused` is the node's answer with its id (`reason_id`); `*_failed` is no answer, and is
  # never drawn as a refusal. `added` is the add's `kind: user` answer, `device_code` its `kind: node` answer.
  # A decline that was answered leaves no line of its own: the invitation is gone from the inbox read again.
  result:         {type: enum, values: [none, added, device_code, add_refused, add_failed, removed, remove_refused, remove_failed, decline_refused, decline_failed], keyed_on: reason_id}
  receipt_open:   {type: bool, lives_while: has_rows}
  forgot:         {type: bool, lives_while: "contacts = ok"}
reads:
  # GET /v1/contacts at the node URL, served by every node. The read is `failed` when
  # nothing readable arrived: no answer, a 5xx, or a status with no reason id. A 404 with
  # no body is one of those; it is a read that failed, and no state of this screen. A
  # non-2xx with a reason id is a refusal, which is an answer. Answers:
  # {contacts: [{contact, dial_hints, identity, key_id, kind, node, recorded_at}], total},
  # one row per node a code named, with no pubkeys.
  # `held` is the view model's own list of codes the node accepted without completing
  # (a 202 with a reason id, CIRISClient#188): drawn as rows above the contacts, never a
  # contact. `flagged` is one of the three small lines a row can carry under its name:
  # how far the add got, "not heard from since", "this contact's grant does not cover
  # chat". The model does not say which (§2.1 "What the model leaves out").
  contacts:
    via: {verb: GET, path: /v1/contacts}
    of: []
    carries:
      refused:      {type: bool}
      rows:         {type: bool, facet: data}
      keys_missing: {type: bool, facet: data}
      held:         {type: bool, facet: data}
      flagged:      {type: bool, facet: data}
      # The row carries a `trust` member: the node's stance on the contact's key. A 0.5
      # row (LocalPeerState) carries one. A 0.6 row does not: CIRISServer v0.6.7
      # src/contacts_chat.rs `list_contacts` builds each row from display_name, alias,
      # given_name, mutual, key_id, fed_id, node, identity, kind, dial_hints,
      # recorded_at, contact and, when known, chat_community_id and chat_started, and no
      # `trust`. Absent is not "undecided" (CIRISClient#372): no chip is drawn.
      trust_sent:   {type: bool, facet: data}
    where:
      - "not contacts.refused or not contacts.rows"
      - "contacts.rows or not contacts.keys_missing"
      - "contacts.rows or not contacts.flagged"
      - "not contacts.refused or not contacts.held"
      - "contacts.rows or not contacts.trust_sent"
  # GET /v1/self/invites, pair-room rows only (src/membership_invites.rs::inbox, 0.5.218; served
  # on 0.6 with the same route, §3.1).
  invites:
    via: {verb: GET, path: /v1/self/invites}
    of: []
    carries:
      waiting: {type: bool, facet: data}
  # GET /v1/communities at the node URL (its contract: CSD-103 §3.2 A1): the Groups section above the contacts (§2; the client
  # lead, 2026-12-18). `listed` is a 2xx, `refused` a non-2xx with a reason id. Every node this card meets serves the
  # route, so an answer with no reason id (a bare 404, a 5xx) is `failed`, never a fact about the node. `any`: at least
  # one room the node does not call a pair (`peopleGroups`, §2), a room of two included.
  groups:
    via: {verb: GET, path: /v1/communities}
    of: []
    carries:
      kind: {type: enum, values: [listed, refused], keyed_on: reason_id}
      any:  {type: bool, facet: data}
    where:
      # Only a list holds groups.
      - "groups.kind = listed or not groups.any"
  # GET /v1/notes (CSD-008), read here only for `self_rooms`: which listed room is the notes room a 0.6 node keeps
  # (CSD-110 §2.0, CIRISServer#1027; the client lead, 2026-12-18, open question 11). Nothing of the notes themselves is drawn on People. `{self_rooms, notes, total}`.
  notes:
    via: {verb: GET, path: /v1/notes}
    of: []
    carries:
      # The answer names this group's room in `self_rooms` (CSD-008 §3): it is the notes room, never a group row.
      names: {type: bool, facet: data}
writes:
  # POST /v1/contacts. 0.6: writes dial hints into this node's own directory (add_contact_for_owner, v0.7.5
  # src/contacts_chat.rs:1024) and, for a person, when the person's key is open here or on another node of theirs, signs two
  # rows addressed to the contact, both at `self`: the owner binding of that node and the device occurrence (section 2.1).
  # A row addressed to one recipient says so (`addressed: true`, registry draft 8, CIRISConstitution#290): it is read at
  # that recipient, so it widens wherever it is entered.
  add:     {via: {verb: POST, path: /v1/contacts}, sends: [add_key], row: {family: "identity:occurrence", verb: attest, scope: self, addressed: true}, confirm: true, answers: [user, node]}
  # The same route again for a held code (Try again). The code it sends is the one the person
  # already pasted and the pending row names; nothing new is typed. Writes what Add writes.
  retry:   {via: {verb: POST, path: /v1/contacts}, sends: [], row: {family: "identity:occurrence", verb: attest, scope: self, addressed: true}, confirm: true}
  # DELETE /v1/contacts/{key_id}, signed by the person (0.5.218). 0.6: removes this node's
  # dial-hint records for that key; up to 0.7.6 it answers {key_id, removed} and signs
  # nothing, from 0.7.7 on it also signs the withdrawals of what was addressed to them
  # (section 3.1).
  # Shows afterwards as the contact's row gone from the list the press reads again.
  remove:  {via: {verb: DELETE, path: "/v1/contacts/{key_id}"}, sends: [], row: {family: "consent:replication:{version}", verb: withdraw, scope: federation}, confirm: false, observed_by: contacts.rows}
  # POST /v1/self/invites/{proposal_id}/accept accepts that one invitation, sent by the chat that opens (CSD-091 §2.3.1). The pair
  # room is a community: CIRISServer 775fd259 src/rooms.rs:5551-5552 and 4653-4654 sign the
  # acceptance with `pr::accept_invitation(.., GroupKind::Community, ..)` as `membership:acceptance`,
  # and src/rooms.rs passes `GroupKind::Family` nowhere.
  accept:  {via: {verb: POST, path: "/v1/self/invites/{proposal_id}/accept"}, sends: [], row: {family: "membership:{stage}", verb: attest, scope: community}, stage: acceptance, confirm: true}
  # POST /v1/self/invites/{proposal_id}/decline: membership:{stage} attest at stage decline,
  # refs.answers = the proposal row, signed by the person it names. One step (CC 4.5.13;
  # the cell's `stages.decline`).
  # At the room's scope, a community: src/rooms.rs:4697-4698 `pr::decline_invitation(.., GroupKind::Community, ..)`,
  # and src/membership_invites.rs:151 answers `group_kind: "community"` (CIRISServer 775fd259).
  # Shows afterwards as no invitation waiting in the inbox the press reads again.
  # DELETE /v1/contacts/connect-requests/{request_id}: the node stops trying. A record of this node's own, no
  # row; offered only while nothing has left. Since 0.7.7, behind the feature `contacts:connect-request`.
  cancel_request: {via: {verb: DELETE, path: "/v1/contacts/connect-requests/{request_id}"}, sends: [], row: null, confirm: false, observed_by: contacts.flagged}
  decline: {via: {verb: POST, path: "/v1/self/invites/{proposal_id}/decline"}, sends: [], row: {family: "membership:{stage}", verb: attest, scope: community}, stage: decline, confirm: false, observed_by: invites.waiting}
defs:
  listed:   "contacts = ok and not contacts.refused"
  has_rows: "listed and contacts.rows"
  has_held: "listed and contacts.held and not forgot"
  shown:    "has_rows or has_held"
  # Opened by the person, or by itself over a list the node ANSWERED empty. A failed, refused
  # or unfinished read opens nothing. The outcome line is not part of the card and does not hold it open.
  add_card: "add_open or (listed and not shown)"
  can_scan: "camera = ready"
  cannot_scan: "camera = none"
  invited:  "has_rows and invites = ok and invites.waiting"
  has_groups: "groups = ok and groups.kind = listed and groups.any"
  # A group drawn as a group: not the notes room once the notes answer has named it (CSD-110's rule).
  group_row:  "has_groups and not (notes = ok and notes.names)"
```

`keys_missing` is the 0.5 arm in which the node holds a grant for a key it can no
longer project. A 0.6 row always carries `kind`, so it never has the flag, and the
code draws the flag from the row alone (`Contact.projectionMissing`), never from the
edition. The model therefore reads no edition: nothing the screen draws is chosen by
it except the wording named in §3.1, which the model does not branch on. `flagged` is
an over-approximation on 0.6, whose rows carry no reach, stale or grant. `trust_sent`
is read off the row the same way, never off the edition: the trust chip is drawn when
the row carries a `trust` member and not otherwise, and a 0.6 row never carries one.

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ContactsScreen.kt
  # The body People draws as the destinations shell's second place: the Groups section and the one outcome line.
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/PeopleDestination.kt
  # Where the tags of People are built (`PeopleTags`).
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/PeopleSupport.kt
instances:
  # ── Groups, above the contacts (§2). Its own block: a failed groups read never hides the contacts, nor the reverse. ──
  - id: groups
    primitive: StateBlock
    of: groups
    states:
      idle:      "groups = idle"
      loading:   "groups = pending"
      error:     "groups = failed"
      refused:   "groups = ok and groups.kind = refused"
      empty:     "groups = ok and groups.kind = listed and not groups.any"
      populated: has_groups
  # One row per group, opening that group's page (CSD-103). Its circle and group as the read serves them (CSD-149 §2.3).
  - {id: group, primitive: ItemRow, of: groups, per: group, present: group_row, was: "row_contacts_group.$id"}
  # The pill draws the circle the read serves. It has no `group` slot here: the row is titled by the group's name.
  - {id: group_scope, primitive: ScopePill, of: groups, per: group, present: group_row, was: "scope_contacts_group_scope.$id"}
  # Where the notes read got no answer, the notes room cannot be told from a group of one and is drawn as one; this line
  # says the notes could not be read, CSD-110's line for the same read ('Your notes couldn't be read from this device.').
  - {id: notes_unread, primitive: FieldRow, present: "has_groups and notes = failed"}
  # "New group": CSD-102's founding card, drawn here as one card. Its fields and its write are that card's.
  - {id: founding, primitive: CardShell, present: founding}
  # ── Contacts ──
  - id: list
    primitive: StateBlock
    of: contacts
    states:
      idle:             "contacts = idle"
      loading:          "contacts = pending"
      error:            "contacts = failed"
      refused:          "contacts = ok and contacts.refused"
      empty:            "listed and not shown"
      populated:        shown
    was: {loading: contacts_loading, error: contacts_error, refused: contacts_error, empty: contacts_empty, populated: contacts_list}
  - {id: search, primitive: Field, untracked: true}
  - {id: add, primitive: CardShell, present: add_card}
  - {id: add_key, primitive: Field, var: add_key, present: add_card}
  # What the field takes: a contact code, and on a 0.6 node a federation ID, which the device looks up.
  - {id: add_hint, primitive: FieldRow, present: add_card}
  # Said before the press, whatever the field holds: the add also sends the person a request to chat (CIRISClient#646).
  - {id: add_sends_request, primitive: FieldRow, present: add_card}
  - {id: add_submit_reason, primitive: FieldRow, present: "add_card and add_key = blank"}
  # The scan control, only on a device that can scan. A device with no camera draws the
  # sentence that says to paste instead, and no button.
  - {id: code, primitive: QrCode, prefix: scan, present: "add_card and can_scan", was: btn_scan_contact_code}
  # The Kotlin tag is `btn_scan_contact_code_status`, built as `${tag}_status` inside QrScanAction, which
  # the gate's scan cannot read, so no `was:` claims it ("Old tags" below).
  - {id: code_paste, primitive: QrCode, prefix: scan, slots: [paste], present: "add_card and cannot_scan"}
  # ── The one outcome line (CIRISConstitution#282, ruling 2). One place on the screen, under the header and above
  # the Groups section; each instance below is what that line says for one value of `result`, under its own tag,
  # and at most one is present. No answer is never drawn under a refusal's tag. ──
  - id: add_answered
    primitive: FieldRow
    present: "result = added"
    was: [contacts_add_pending, contacts_add_already]
    was_why: "one `kind: user` answer is drawn as one of three lines on the card ('added', 'waiting for their key', 'already in your contacts'); the model keeps one answer, §6 item 2"
  # The `kind: node` answer: a device's code, not a person's. Close, and no Open chat.
  - {id: add_device_code, primitive: FieldRow, present: "result = device_code"}
  - {id: add_refusal, primitive: FieldRow, present: "result = add_refused", was: contacts_add_refusal}
  - {id: add_not_known, primitive: FieldRow, present: "result = add_failed"}
  - id: remove_result
    primitive: FieldRow
    present: "result = removed or result = remove_refused or result = remove_failed"
    was: [contacts_remove_done, contacts_remove_remaining, contacts_remove_refusal]
    was_why: "one removal is drawn as one of three lines (removed from this node's list, with nothing signed or withdrawn; some grants still active; refused by its id or not known); the model keeps one answer"
  - {id: chat_decline_refusal, primitive: FieldRow, present: "result = decline_refused or result = decline_failed", was: contacts_chat_decline_refusal}
  - {id: pending, primitive: ItemRow, per: pending, present: has_held, was: "contacts_pending_$id"}
  - {id: pending_status, primitive: FieldRow, of: contacts, per: pending, present: has_held, was: "contacts_pending_status_$id"}
  # Pressing the row does what its chip does: Open chat, or the accept sheet while an
  # invitation waits (`contactPress`); a device's row has nothing to press.
  - {id: contact, primitive: ItemRow, per: contact, present: has_rows, was: "contacts_row_$keyId"}
  # Only a stance the node sent: a 0.6 row has no `trust` member, and no chip is drawn for it.
  - {id: trust, primitive: Chip, of: contacts, per: contact, present: "has_rows and contacts.trust_sent", was: "contacts_row_trust_$keyId"}
  - {id: reach, primitive: FieldRow, of: contacts, per: contact, present: "has_rows and contacts.flagged", was: "contacts_reach_$keyId"}
  # Where the request to them stands (CIRISClient#646), one of the small lines. Its Try again is in the draft fence.
  - {id: request, primitive: FieldRow, of: contacts, per: contact, present: "has_rows and contacts.flagged", was: "txt_contacts_request.$keyId"}
  # A Cancel or Try now on that request which was refused (its reason) or got no answer ("it isn't known whether this was
  # done"), until the next press or the next visit.
  - {id: request_not_done, primitive: FieldRow, of: contacts, per: contact, present: "has_rows and contacts.flagged", was: "txt_contacts_request_not_done.$keyId"}
  - {id: stale, primitive: FieldRow, of: contacts, per: contact, present: "has_rows and contacts.flagged", was: "contacts_stale_$keyId"}
  - {id: not_covered, primitive: FieldRow, of: contacts, per: contact, present: "has_rows and contacts.flagged", was: "contacts_chat_ineligible_$keyId"}
  # A row that is a device and no person (every record `kind: node`).
  - {id: device, primitive: FieldRow, of: contacts, per: contact, present: "has_rows and contacts.flagged", was: "txt_contacts_device.$keyId"}
  - {id: projection_missing, primitive: FieldRow, of: contacts, per: contact, present: "has_rows and contacts.keys_missing", was: "txt_contacts_projection_missing.$keyId"}
  # This device refuses them (CSD-152): "You blocked this person on this device."
  - {id: blocked, primitive: FieldRow, of: contacts, per: contact, present: "has_rows and contacts.flagged", was: "txt_contacts_blocked.$keyId"}
  - {id: chat_invite, primitive: FieldRow, of: invites, per: contact, present: invited, was: "contacts_chat_invite_$keyId"}
  # Decline takes one step, so the row says before it that they are told.
  - {id: chat_decline_told, primitive: FieldRow, of: invites, per: contact, present: invited, was: "txt_contacts_chat_decline_told.$keyId"}
  - {id: receipt, primitive: ReceiptSheet, per: contact, present: "has_rows and receipt_open"}
  # The stance on their key in words, where the device sent one: the row itself shows who it is.
  - {id: key_state, primitive: FieldRow, of: contacts, present: "has_rows and receipt_open and contacts.trust_sent"}
  # Remove takes one step, so the receipt says before it what it does on this node.
  - {id: remove_means, primitive: FieldRow, of: contacts, present: "has_rows and receipt_open"}

  - id: accept
    primitive: ConfirmSheet
    while: invited
    was: {root: sheet_contacts_chat_accept, note: contacts_chat_accept_note, fact_1: contacts_chat_accept_fact_1, fact_2: contacts_chat_accept_fact_2, fact_3: contacts_chat_accept_fact_3, confirm: btn_contacts_chat_accept_confirm, cancel: btn_contacts_chat_accept_cancel}
    confirm:
      # Accepting opens the chat; what the node said is the chat screen's (CSD-091).
      - issue: accept
        on_ok: [{leave: true}]
        on_refused: [{leave: true}]
        on_fail: [{leave: true}]
  # Add and Try again sign rows for a person (section 2.1): one sheet in front of each.
  - id: add_confirm
    primitive: ConfirmSheet
    while: "add_card and add_key != blank"
    was: {root: sheet_contacts_add, note: contacts_add_note, fact_1: contacts_add_fact_1, fact_2: contacts_add_fact_2, fact_3: contacts_add_fact_3, confirm: btn_contacts_add_confirm, cancel: btn_contacts_add_cancel}
    shows: [add_key]
    confirm:
      - issue: add
        on_ok:
          # An answered add took the code: the field empties. A refused or unanswered one keeps it, to be corrected.
          user: [{set: {result: added, add_key: blank}}, {ask: contacts}]
          node: [{set: {result: device_code, add_key: blank}}, {ask: contacts}]
        on_refused: [{set: {result: add_refused}}]
        on_fail: [{set: {result: add_failed}}, {ask: contacts}]
  - id: retry_confirm
    primitive: ConfirmSheet
    while: has_held
    was: {root: sheet_contacts_retry, note: contacts_retry_note, fact_1: contacts_retry_fact_1, fact_2: contacts_retry_fact_2, fact_3: contacts_retry_fact_3, confirm: btn_contacts_retry_confirm, cancel: btn_contacts_retry_cancel}
    confirm:
      - issue: retry
        on_ok: [{ask: contacts}]
        on_refused: []
        on_fail: [{ask: contacts}]
```

```yaml csd:acts
acts:
  - {id: back, present: "window = wide", effect: [{leave: true}]}
  - {id: code_open, effect: [{leave: true}], was: btn_contact_code_open}
  # The screen asks by itself when it opens (`LaunchedEffect(Unit) { viewModel.load() }`). It is not a control and no
  # tag is drawn for it; the model writes it as a press, offered once, while nothing has been asked (as CSD-093's
  # `probe`). A run does not press it: the journeys' overlays list it under `auto:`.
  - {id: load, present: "contacts = idle", effect: [{ask: contacts}, {ask: invites}, {ask: groups}, {drop: [notes]}]}
  - {id: refresh, enabled: "contacts != pending", reason: mobile.state_loading, effect: [{ask: contacts}, {ask: invites}, {ask: groups}, {drop: [notes]}]}
  # The notes read, asked on its own once the groups answered with any group: only then can one of them be the notes
  # room. Not a control. A re-read of the groups lets the notes answer go, and it is asked again after.
  - {id: load_notes, present: "has_groups and notes = idle", effect: [{ask: notes}]}
  # The Groups section's own Try again, under a groups read that failed or was refused; the contacts stay.
  - {id: groups_retry, present: "groups = failed or (groups = ok and groups.kind = refused)", effect: [{ask: groups}, {drop: [notes]}]}
  # A group's row opens that group's page (CSD-103), and signs nothing.
  - {id: open_group, per: group, present: has_groups, effect: [{leave: true}], was: "btn_contacts_open_group.$id"}
  # "New group", at the section's header whatever the groups read said: founding asks nothing of that read.
  - {id: group_new, present: "not founding", effect: [{set: {founding: true}}]}
  - {id: found_cancel, present: founding, effect: [{set: {founding: false}}]}
  # The list reads itself again 10 s after its last answer while it is on screen. It is not a control and no tag is
  # drawn for it. NOTE: the model's `ask` drops the old answer, so as modelled a read empties the list.
  # The code keeps the rows across the quiet read, and one that fails draws nothing (gap
  # `poll-keeps-answer`; a model limit, CSD5 §6, as CSD-094 has it).
  - {id: list_poll, present: has_rows, effect: [{ask: contacts}, {ask: invites}]}
  # The retry a failed read is drawn with, inside its error state.
  - {id: list_retry, present: "contacts = failed", effect: [{ask: contacts}, {ask: invites}]}
  - {id: add_open, effect: [{toggle: add_open}]}
  - id: add_submit
    present: add_card
    enabled: "add_key != blank"
    reason: mobile.contacts_add_submit_reason
    effect: [{open: add_confirm}]
  - {id: add_open_chat, present: "result = added", effect: [{leave: true}]}
  # The line's one Close, whatever it says. It puts the line away and changes nothing else.
  - id: result_dismiss
    present: "result != none"
    effect: [{set: {result: none}}]
    was: [btn_contacts_add_dismiss, btn_contacts_remove_dismiss, btn_contacts_chat_decline_refusal_dismiss]
    was_why: "the code draws three lines, one per write, each with its own Close; the card draws one line with one Close (CIRISConstitution#282, ruling 2; the grid's code, deleted in CIRISClient#547)"
  # The way back from a removal: the add card opens with their federation ID in its field where the row carried one (the
  # model can blank a text and not fill one), and the add asks its question as always. Nothing is sent by this press.
  - {id: add_again, present: "result = removed", effect: [{set: {result: none, add_open: true}}]}
  - id: pending_retry
    per: pending
    present: has_held
    effect: [{open: retry_confirm}]
    was: "btn_contacts_pending_retry_$id"
  - {id: pending_forget, per: pending, present: has_held, effect: [{set: {forgot: true}}], was: "btn_contacts_pending_forget_$id"}
  # Opens the chat there is. Where none is found, or nobody can say, nothing opens: CSD-110's sheet, or a line on the
  # row (`look`), and those are drafted below. A press here never invites.
  - {id: chat, per: contact, present: "has_rows and not invited", effect: [{leave: true}], was: "btn_contacts_chat_$keyId"}
  - {id: chat_accept, per: contact, present: invited, effect: [{open: accept}], was: "btn_contacts_chat_accept_$keyId"}
  # Cancel a request the node keeps, while nothing has left. The list and its lines are read again, and one that was
  # refused or got no answer says so on the row (`request_not_done`).
  - id: request_cancel
    per: contact
    present: "has_rows and contacts.flagged"
    effect:
      - issue: cancel_request
        on_ok: [{ask: contacts}]
        on_refused: [{ask: contacts}]
        on_fail: [{ask: contacts}]
    was: "btn_contacts_request_cancel.$keyId"
  - id: chat_decline
    per: contact
    present: invited
    effect:
      - issue: decline
        on_ok: [{set: {result: none}}, {ask: invites}]
        on_refused: [{set: {result: decline_refused}}]
        on_fail: [{set: {result: decline_failed}}, {ask: invites}]
    was: "btn_contacts_chat_decline_$keyId"
  - {id: receipt, per: contact, present: has_rows, effect: [{set: {receipt_open: true}}]}
  - {id: receipt_close, present: "has_rows and receipt_open", effect: [{set: {receipt_open: false}}]}
  # The receipt's own Open chat does what pressing the row does, with the receipt closed first. A device's receipt has
  # none. While an invitation waits the same button opens the accept sheet, as the row does (`chat_accept`).
  - {id: receipt_chat, per: contact, present: "has_rows and receipt_open and not invited", effect: [{leave: true}], was: "btn_receipt_act_chat_$keyId"}
  # Rename, only where the row carries a name member (§3): it closes the receipt and opens the sheet drafted below.
  - {id: receipt_rename, per: contact, present: "has_rows and receipt_open", effect: [{set: {receipt_open: false}}], was: "btn_receipt_act_rename_$keyId"}
  # Block… (or Unblock…), where the device names `peer:block`: the receipt closes and CSD-152's panel opens. It sends nothing.
  - {id: receipt_block, per: contact, present: "has_rows and receipt_open", effect: [{set: {receipt_open: false}}], was: "btn_receipt_act_block_$keyId"}
  - id: remove
    per: contact
    present: "has_rows and receipt_open"
    effect:
      - set: {receipt_open: false}
      - issue: remove
        on_ok: [{set: {result: removed}}, {ask: contacts}]
        on_refused: [{set: {result: remove_refused}}]
        on_fail: [{set: {result: remove_failed}}, {ask: contacts}]
    was: "btn_receipt_act_remove_$keyId"
```

**Which room is the notes'.** Server 0.7.9 says it on every row (`is_notes_room`): such a room is no group, and where
every row says it the notes are not asked for it (`peopleGroups`, `sayWhichIsNotes`). A server that doesn't say is read as
before, from the notes' own answer.

**The Groups section in the model.** The groups read is asked with the contacts when
People opens and on Refresh, and by the section's own Try again; it is drawn in its own
block, so a failed or refused groups read never hides the contacts, nor the reverse. The
notes read (`notes`, carrying `names`: the answer names this group's room in `self_rooms`)
is asked by `load_notes` once the groups answered with any group, and every ask of the
groups drops it; `group_row` leaves out a group the answer names, and `notes_unread` is the
line under a notes read that failed. Its cost is states: the card walked 385,356 before
the section, 1,601,868 with the section alone, and 2,818,380 with the notes rule, 181,620
under the 3,000,000 a card explored whole may have. With the camera as context and one
outcome line (CIRISConstitution#282, 2026-12-19) it walks **429,344** (79,328 stored, from
389,964), a seventh of the ceiling: the `scanner` read multiplied the card by 3.68 and the
three result locals by about 36 together, where `camera` multiplies it by 2 and `result` by
9.96 (`check_csd5.py --where CSD-005`). The notes are still asked only after the groups
answered. The section shares no value with the contacts and `csd:parts` could walk it
apart, and the card runner plans a journey through a card explored in parts since
ciris-harness 0.13.0 (CIRISHarness#73). At this size the card has no need of the split
and is explored whole (open question 12). "New group" adds one local bool, `founding`, which
doubles it: 858,688 states (158,656 stored). The two sheets in front of Add and of a pending
row's Try again (`add_confirm`, `retry_confirm`) make it **1,263,440** (364,368 stored), under
half of the ceiling.

Two things the screen draws are in a draft fence and not in the gated blocks. The fence is
read for the ids it names only, so that their tags are reported as drafted. Each `id`
below is the instance name the gate derives from the old tag in `tag`.

```yaml csd5-draft
sheets:
  # What this person calls a contact (CIRISClient#380). Not a ruling against the card: the rename is live and
  # described in §2 and §3, and is not yet in the gated blocks. Its tags are drafted here until it is modelled.
  - {id: rename, tag: sheet_contacts_rename}
  - {id: rename_input, tag: input_contacts_rename}
  - {id: rename_save, tag: btn_contacts_rename_save}
  - {id: rename_cancel, tag: btn_contacts_rename_cancel}
  - {id: rename_refusal, tag: txt_contacts_rename_refusal}
  # Try again on a request that did not leave (CIRISClient#646): the first open again, with no sheet in front
  # (gap `add-sends-request`).
  - {id: request_retry, tag: "btn_contacts_request_retry.$keyId"}
```

**The decline was a draft until the pin answered by stage.** It sat under a
`yaml csd5-draft` fence while the pinned attest cell confirmed every stage. The model
is now pinned at a commit whose cell has `stages` (`packaging/model/PIN.tsv`), so the
write, its refusal line and its two Actions are in the gated blocks above.

**Old tags.** Every tag this screen draws is under a `was:` in the blocks above,
or in the draft fence for the rename sheet and the request's Try again.
The list's four state tags are the derived ones in the flows
(`testing/flows/people.yaml`, `csd-005-people.yaml`), because the destination draws
them (CIRISClient#547); every other tag keeps its old name, and CIRISAgent's
five-platform gate drives the old names on its own client tree.
`python3 packaging/check_csd5.py --tags CSD-005` prints old to derived. A refusal on
the list and a read that failed are both drawn under `contacts_error`: the refusal
with the node's reason, the failed read with its retry (`btn_contacts_list_retry`).
`btn_contacts_add_submit`, `btn_contacts_add_open`, `btn_contacts_add_open_chat`,
`btn_contacts_refresh`, `btn_contacts_back`, `btn_contacts_list_retry` and
`txt_contacts_add_not_known` are already the derived names. The three Close buttons the
code draws (`btn_contacts_add_dismiss`, `btn_contacts_remove_dismiss`,
`btn_contacts_chat_decline_refusal_dismiss`) are the one Close of the outcome line,
`btn_contacts_result_dismiss`. One tag no `was:` can
claim: on a device with no camera `QrScanAction` draws its sentence as
`btn_scan_contact_code_status`, a name it builds from its `tag` argument, which the
gate's scan does not read. The model's name for it is `scan_contacts_code_paste__paste`.

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| contacts | `GET /v1/contacts` at the **node URL** | CIRISServer | live since 0.5.185. Read at the node URL, never `$baseUrl`: `listContacts(nodeUrl)`, on the same active-node provider as the add, the code and the removal (`ContactsViewModel.nodeUrl`). An agent older than 2.12.1 does not forward `/v1/contacts`, and the node URL works on every agent version. Pinned by `ContactCodeViewModelTest.theContactListIsReadFromTheNodeNotTheAgentFrontDoor` |
| the picker's identities (Delegations reaches this screen in picker mode) | `GET /v1/federation/peers` | CIRISServer | live. A delegation target need not be a contact, so the picker reads the wider peer store; cited here because this screen calls it |
| add a contact | `POST /v1/contacts` | CIRISServer | live; returns `consent_prefixes` |
| add by contact code | `POST /v1/contacts` with the code in `key_id` | CIRISServer | **live**: `AddContactRequest.key_id` takes a fed-ID **or** a fedcode and also accepts the aliases `code` and `contact` (`src/contacts_chat.rs:1732-1742`). The client sends `key_id` (`CIRISApiClient.kt:1490`), so no client change is needed to send a code |
| adding the same person twice | same route; `freshly_emitted: false` | CIRISServer | **live**: the standing grant already covers every prefix, so nothing is written (`contacts_chat.rs:1775-1778`). The card reads it as `proposed:contacts_add_already` |
| a code whose key this node does not hold yet | same route; **202** `{reason_id: contacts.awaiting_key_body, key_id, fed_id, converges_on_its_own: true}`, built by `refuse_with(StatusCode::ACCEPTED, …)` — nothing written | CIRISServer (`src/contacts_chat.rs:2499-2512`) · CIRISClient (the pending row) | **live, both halves.** A 2xx is not an add: after a 202 `listContacts` returns nothing for the code and `POST /v1/chat` fails 403 `chat.not_a_contact`. `AddContactResponse.pending` is "carries a `reason_id`", `AddContactOutcome.PENDING` never shows "added", the code is kept as a `PendingContact` row and POSTed again on a bounded backoff (`ContactsViewModel.startPendingLoop`: 2 s doubling to 60 s, 20 asks, a list refresh wakes or restarts it) until the node answers without a `reason_id` or refuses. **What the node does meanwhile depends on its version:** 0.5.221 writes nothing and never finishes the contact — the re-POST IS the contract there; from **0.5.231** (`pending_contacts`, `contacts_chat.rs:5257`, CIRISServer#777) the node holds the pasted code in memory for 24 h and re-runs the add itself every 10 s once the key is in its directory, so the contact completes with no second request — but a node restart drops that table, so the client's loop stays as the fallback. A pending whose key appears in `GET /v1/contacts` is dropped at the next list read (`settlePendingAgainst`); pinned by `PendingContactTest` and, on a real socket, `PendingContactWireTest` (202 → row → re-POST → 201 → added) |
| the person-facing copy of the contact refusals (CIRISClient#188 §2, CIRISServer#776) | the bundle's `contacts.*` entries, rendered by `reason_id` | CIRISClient (bundle) · CIRISServer (the English the node emits) | **partly blocked.** `contacts.unknown_fed_id` ("Admit the key first (peering) — an announced-but-unadmitted bookmark…"), `unreachable`, `awaiting_consent`, `consent_not_granted`, `code_commitment_mismatch` and `unresolvable` are plain (they match the server's wording, CIRISServer#776; pinned by `ContactCodeWireTest.theFedIdRefusalAndThePendingRowSpeakPlainly`). `contacts.awaiting_key_body` ("…fetched from the mesh…"), `key_pull_unavailable`, `malformed_code`, `prior_rung_incomplete` and `self_contact` are the server's operator sentence at the pin, and `check_localization_sync.py`'s `server-id-text` REQUIRES the bundle's English to equal what the server emits (a locale translated from a sentence the node does not say is the failure that check exists for) — so they change on the server first and re-sync here, `evidence/blocked_upstream.tsv` row 776. The pending row's own lines (`mobile.contacts_pending_*`, `mobile.contacts_add_pending`) are this repo's and are plain |
| the add entry point on a populated list (CIRISClient#187) | — (`btn_contacts_add_open`, header) | **CIRISClient** | **live** — a labelled text action (`CirisTextButton` with a person and a plus). Driven with one contact present by `csd-005-people.yaml::add_contact_is_still_offered_with_a_contact_listed` |
| "That isn't a person's code" | refusal `contacts.unresolvable` (400) | CIRISServer (id) · CIRISClient (copy) | the id is **live** (`contacts_chat.rs:529`); the bundle's copy is "That identifier does not resolve to a contact." (`en.json:644`). **Ask (CIRISClient card):** "That isn't a person's code. Ask them for their contact code: People › Share my contact code." |
| a code that does not decode | refusal `contacts.malformed_code` (400) | CIRISServer | live (`contacts_chat.rs:520`); bundle key present |
| a code from a newer CIRIS (CIRISClient#409) | the same refusal: today's node answers a whole code in a format it does not know with 400 `contacts.malformed_code` (token `fedcode_version` or `fedcode_kind` in `detail`), or 404 `contacts.unknown_fed_id` for a prefix above `CIRIS-V4-` | CIRISClient (the sentence) · CIRISServer (the id) | **live**. The version travels twice in a code (CIRISVerify `edition2::fedcode`): the prefix `CIRIS-V4-` and the payload's first byte `0x04`, then a kind byte 1..5, then a CRC-16 over the payload. `ContactCodeFormat` tells the two apart from the pasted text: a prefix above V4, or a V4 whose CRC holds and whose version or kind is unknown, is a whole code from a newer CIRIS, and the add's refusal line is "This code is from a newer version of CIRIS. Update CIRIS to add this contact." (`mobile.contacts_code_newer`, under `contacts_add_refusal`, with no token detail); a code whose base32 or CRC is broken keeps "didn't come through whole". Tests: `ContactCodeFormatTest`, `ContactCodeViewModelTest.aWholeCodeFromANewerCirisSaysUpdateNotDidntComeThroughWhole` / `aTruncatedCodeKeepsTheNodesDidntComeThroughWholeLine`. **Ask (CIRISServer):** a reason id of its own for a CRC-valid code in a newer format (for example `contacts.code_newer_format`), so the node says it and the client stops inferring it |
| a fed-ID this directory does not know | refusal `contacts.unknown_fed_id` (404) | CIRISServer | live; the bundle's copy says "Admit the key first (peering)". With codes available, the node's own detail is the better steer: "If they handed you a CODE, paste that instead" (`contacts_chat.rs:488-491`). **Ask (CIRISClient card):** point at the contact code, as for `unresolvable` |
| a pasted code on a separate node | same route, end to end | CIRISServer | **0.5.218**: `AddContactRequest.key_id` takes a fedcode and resolves it through `ciris_edge::contact::resolve` (`src/contacts_chat.rs`) |
| name a contact (this person's own label) | `PUT /v1/contacts/{key_id}/name {display_name: string or null}` → `{key_id, display_name, alias, given_name}`; owner session; 400 `names.not_a_name`, 400 `names.not_a_person`, 503 `names.store_unavailable` | CIRISServer `src/names.rs` (0.6.7) | **live** (CIRISClient#380): `api/CIRISApiClient.kt` `putContactName`, `ContactsViewModel.saveRename` (`ContactCodeViewModelTest.renamingAContact…`). Offered only on a row that carries `display_name`. Not driven on a node yet |
| remove a contact | `DELETE /v1/contacts/{key_id}`, signed by the person, never the node; the response lists `remaining_grants` | CIRISServer | **0.5.218** (`src/contacts_chat.rs` router `"/v1/contacts/{key_id}"` → `remove_contact`). The client side is live: `btn_receipt_act_remove_{keyId}` on the receipt sheet, one step with what it does said beside it (`txt_contacts_remove_means`), at the node URL (`ConsentWithdrawApi`). **Grants the node wrote before the person re-signed them cannot be withdrawn and stay live.** Each one in `remaining_grants` renders as a row in `contacts_remove_remaining` reading "Still active: written by this node before you signed your contacts, so it can't be withdrawn here", and the contact is NOT reported as removed while any remain; `contacts_remove_done` says "Removed" only when `remaining_grants` is empty. A 404 with no reason id is no answer: the line says it isn't known whether they were removed (`contacts_remove_refusal`, "not known" wording) and the list is read again |
| the groups this person is in (the Groups section, under the destinations shell) | `GET /v1/communities` at the node URL | CIRISServer (CSD-103 §3.2 A1) | **read** in the destinations shell (every app's since CIRISClient#547): `ContactsViewModel.loadGroups`, every room the node does not call a pair. `GET /v1/notes` is read after it for `self_rooms` only (§2) |
| found a group ("New group", under the destinations shell) | `POST /v1/communities` | CIRISServer (`create_community`; CSD-102 §3) | CSD-102's write, drawn here as its founding card (`CommunitiesViewModel.create`): one action with a door on People, on Chats (CSD-110) and on the circle's hub (CSD-102). A private room; no public option is sent or offered |
| the group just founded | `GET /v1/communities/{community_id}` | CIRISServer | `CommunitiesViewModel.select`, after the founding answers; People then reads the groups again |
| scan a code | `QrScanAction` primitive, `btn_scan_contact_code` | CIRISClient | **live**: `ui/primitives/QrScanAction.kt`; it fills `input_contacts_add_key` and never submits. Paste does not depend on it |
| how far an add got | `GET /v1/contacts` → `reach` (`connected`, `sent`, `waiting_to_reach`) on each row | CIRISServer | **read** (0.5.245, `src/contacts_chat.rs::contact_reach`; client 0.5.239 `Contact.reachState`, flag `contacts_reach_<key>`, `ContactReachTest`). `connected` is `mutual`; `sent` means a node of theirs is known so the grant can travel, not that it arrived; `waiting_to_reach` means no node of theirs is known here and nothing has left this node |
| when they were last heard from | `GET /v1/contacts` → `last_heard_at` (RFC 3339, null when nothing is held) and `stale` (14 days) on each row | CIRISServer | **read** (0.5.245, `contacts_chat.rs::last_heard_from`; client 0.5.239 `Contact.staleSince`, flag `contacts_stale_<key>`): the newest row held here that the person or one of their devices signed. A label only: a stale contact is never removed for the person |
| a fed-ID this node has never met, that the canonical can name | same route; **202** `{reason_id: contacts.awaiting_key_body, key_id, fed_id, source: "federation", converges_on_its_own: true}`, the same pending row a code gets | CIRISServer | **read** (0.5.245): the client's pending path already took any 202 with a `reason_id`, so the fed-ID add lands as the same pending row, whose words name the person and never a code. This was the 404 below. The 404 stays for a person the canonical cannot name. It needs the canonical on 0.5.245; on an older one the add is refused as before. The row must not say "their code": this add had none |
| the grant's envelope on the list route | `GET /v1/contacts` → `grant` (built by `peer.rs::grant_receipt`) | CIRISServer | **live since 0.5.217**; `src/contacts_chat.rs:1704-1712` |
| reading that envelope into the sheet | — | **CIRISClient** | **live** — `Contact.kt` decodes `grant` and `PeopleSupport.contactReceipt` renders all five facts from it (§2); a grant-less row names the attester, the scope and the rule as not provided, never a guess |
| an invitation to talk (0.5.218) | `GET /v1/self/invites` at the node URL — the pair-room rows (`is_pair_room`, `group_id` with the `chat:pair:v1:` prefix) | CIRISServer (`src/membership_invites.rs::inbox`) | **0.5.218, called** — read after every contact list (`ContactsViewModel.refreshPairInvites`), keyed by contact. A node without the route (bare 404) means "no invitations" and the list still shows; any other failure is logged and the rows stay as they are. Read through CSD-106's ONE inbox model and client method (`InviteInbox` / `InboxInvite`, `listMyInvites`), narrowed by `InviteInbox.pairRooms` (`PairRoomInvitationTest`) |
| accept it | `POST /v1/self/invites/{proposal_id}/accept` (CSD-091 §2.3.1); until client 0.7.2 `POST /v1/chat {key_id}` | CIRISServer (`src/contacts_chat.rs::start_chat`, step 1) | **0.5.218, called** — the person's own `POST /v1/chat` for that contact IS their consent to that pair room (`pair_intents.rs`); it accepts only an invitation whose proposer resolves to that contact. Reached only through the accept ConfirmSheet |
| decline it | `POST /v1/self/invites/{proposal_id}/decline` at the node URL | CIRISServer (`src/membership_invites.rs::answer`) | **0.5.218, called** — signed with the person's own pen; final for that invitation; the server forgets the person's standing request for that room. **Two doors on purpose, one client method (`declineInvite`):** pair-room invitations (one contact asking to talk) are declined here on that contact's row, beside Accept; group invitations (households, communities) are declined on the hubs' inbox (CSD-106). Recorded as a deliberate duplicate in `packaging/csd_routes_baseline.json`. Refusals by id (`membership.invite_expired`, `membership.already_answered`, …) |
| check a contact's key in person (CSD-104's ceremony from a People row) | `GET /v1/federation/peers/{key_id}/sas` over (my identity key, their identity key) | CIRISServer | **blocked: CIRISServer#683** (open). The node computes the code over its OWN node key and the other side's PERSON key, so two honest people never see the same code. No control is offered on the row while it is open; the row's control, once offered, sets `Screen.NetworkPeerDetail(contact.keyId)` — one line in `CIRISApp.kt`, no copy of that screen (CSD-104 §2) |

### 3.1 On 0.6 (edition 2)

Edition decides: gate every line below on `"edition": 2` from
`GET /v1/federation/conformance`, never on the server's version string; a 0.5.x node
has no `edition` member and keeps every row of §3. A member of the answer (`kind`,
`freshly_added`, `removed`) may stand in only as a fallback that claims less (a local
removal, no keys flag). Read from the 0.6 server source (`src/contacts_chat.rs`,
`src/membership_invites.rs`, `src/rooms.rs`, `src/self_devices.rs`, commit eb88049b);
nothing in this table was run on a node except the add's answer, the list row and the
requests 503 (observed 2026-12-02). Anything the client does not do is a code gap in §6.

| value | 0.6 |
|---|---|
| add a contact, `POST /v1/contacts` `{key_id}` (`code` and `contact` are accepted for it) | takes a **V4 code** (`fedcode-e2`) of kind `node` or `user`, writes the dial hint of each node the code names into this node's own directory (`FederationDirectory::put_dial_hints`), and signs for a person the two addressed rows of §2.1 when their key is open (`add_contact_for_owner`). Answers 200 `{key_id, identity, kind, nodes: [{node, dial_hints}], recorded_at, contact, freshly_added, device_rows_addressed, device_rows_not_addressed_reason}`. There is no `freshly_emitted`, no 202 and no `reason_id` on a success. "Added" is `freshly_added`, "already" is `freshly_added: false`. The client reads it so: `AddContactResponse.readsAsAdded` is `freshly_emitted`, or `freshly_added` when the answer has it, or else whether `kind` is present (`Contact.kt`). The first open of the pair room is a confirmed step of its own (CSD-091, `membership:{stage}` attest, confirm true) |
| add by a node code (V4, kind `node`) | the same route answers 200 with `kind: node`: the code's one endpoint becomes one dial-hint record. A node code names a device, for adding a device and for claiming one; it names no person (CIRISServer, 2026-12-05). People's add reads `kind` off the answer (`AddContactResponse.kind`) and draws the device-code line, never "is now a contact" and never "Open chat" (§2.1). The record the node wrote stays: it is in the next `GET /v1/contacts` as a row with `kind: node`, drawn as a device, and its receipt's Remove deletes it. The client does not delete it on its own: `freshly_added: false` says the record was already there, and one press sends one write. **Dated note, 2026-12-05:** this is the wheel held today (e06b8e71). From the next wheel the route refuses a device's code on a person-add, 400 `contacts.code_names_a_device`, with no row left; the add card draws that under its refusal line by id (same words as the device-code line). Both readings stand until that wheel is pinned |
| opening a chat with a device's row | refused: today 4xx `membership.invitee_has_no_binding_key`, and from the next wheel 400 `chat.contact_is_a_node` (CIRISServer, 2026-12-05). Both ids have English in the bundle. The row draws no Open chat, so the refusal is reached only from the receipt |
| add by a user's contact code (V4, kind `user`) | the same route; one record per node the code embeds, all under the person's identity (`kind: user`) |
| add by a bare fed-ID | Since 0.6.6 the node looks the person up: at once where they asked first (their owner binding addressed to this owner is held here), else by asking the nodes it is linked to for the person's announce package, for up to 12 s (`BY_ID_LOOKUP_WAIT`, v0.7.5 `src/contacts_chat.rs:1022`, `:1048-1085`). Found, the answer is a code's, `kind: user`. Not found, 404 `contacts.unknown_fed_id` ("We can't find them yet. Ask them for their contact code and paste that instead: a contact code works even before their details reach this device."), and its detail says whether rows of theirs are still on the way here. Anything that is neither such an ID (`urn:ietf:params:oauth:ckt:sha-256:…`) nor a V4 code answers the same 404 with no lookup. A 404 with this body is a refusal, never "not served". The card's hint names both: the contact code, and the federation ID the device then looks up (`mobile.contacts_add_hint_id`) |
| every refusal the add can answer | 400 `contacts.malformed_body` (empty input, or a body that is not `{"key_id": …}`, with a different detail; the bundle says "That didn't work, and it isn't anything you did. Update CIRIS, then try again."), 400 `contacts.code_without_pqc_commitment` (a pre-V4 code), 404 `contacts.unknown_fed_id`, 400 `contacts.malformed_code`, 400 `contacts.self_contact` (also when the code names this node among its nodes), 400 `contacts.unresolvable` (a code of an agent, a family or a community), 400 `contacts.code_names_no_node`, 403 `contacts.delegation_denied`, 503 `contacts.store_unavailable` (nothing changed); and, before any of these, 401 `auth.owner_gate.missing_bearer` / `invalid_session`, 403 `auth.owner_gate.not_owner`, 503 `auth.owner_gate.store_unavailable`. All have English in the bundle |
| the list, `GET /v1/contacts` | `{contacts: [{key_id, node, identity, kind, dial_hints, recorded_at, contact}], total}`, with no pubkeys, no `grant`, no `reach`, no `stale`, no `mutual`, and no `trust` (still none at v0.6.7, `list_contacts`: a row with no `trust` draws no trust chip, §2.1). **One row per node a code named**: `key_id` is the person's `identity` when the row has one, else the node, so a person added by a code that names two nodes is two rows with the same `key_id`. The client shows one row per person: records with one `key_id` are folded (`mergeContactsByKey`), keeping every node (`contacts_nodes`). A 0.6 row without keys is an ordinary row, never "can no longer resolve". The client folds the rows by `key_id` into one person row that keeps every node. It reads a row so: `Contact.projectionMissing` is true only for a row with no `kind` and no Ed25519 key, and every 0.6 row carries `kind` (`Contact.kt`). 503 `contacts.store_unavailable` when the directory cannot be read; 403 `contacts.delegation_denied`, and the four `auth.owner_gate.*` before them |
| remove a contact, `DELETE /v1/contacts/{key_id}` | removes every dial-hint record whose node or identity is `key_id` (a person's identity removes each of their nodes). Answers 200 `{key_id, removed: [node, …]}`; there is no `withdrawn` and no `remaining_grants`. Up to 0.7.6 it signs nothing and withdraws no consent: a contact on 0.6 is a local directory entry. Since 0.7.7, feature `contacts:remove-ends-contact`, it also signs, as the person, the withdrawals of the bindings and occurrences addressed to that contact, and answers `rows_withdrawn`, `withdrawal_signed_by` (`person_key`, `persons_other_node`, `this_devices_seated_key`), `withdrawn_everywhere` and `withdrawal_not_signed_reason` (logged, never drawn). 404 `contacts.no_contact_record` ("They aren't one of your contacts on this node"), the four `auth.owner_gate.*`, 403 `contacts.delegation_denied`, 503 `contacts.store_unavailable`. One step, no confirm (CC's ruling) |
| contact requests, `GET /v1/contacts/requests` (CSD-109's section) | answers 503 `contacts.store_unavailable` with an error that contains `contacts.awaits_persist`. Drawn as not on this node, never as an error. The client reads it so: a 503 whose reason or detail contains `awaits_persist` is `ContactRequestsRead.NotOnThisNode` (`ContactRequestsViewModel.load`) |
| sharing my code, "add me" (CSD-092's card) | the person's code, `GET /v1/self/contact-code`: 200 after a claim, format `fedcode-e2`; it can embed only this node on 0.6. This is the only route that answers a person's code (CIRISServer, 2026-12-05). The `contact_code`, `contact_qr_payload` and `contact_code_unavailable` members of the node-code answer (`GET /v1/federation/node-code`; V4, CIRISServer 844c0a74) name a NODE, for adding a device and for claiming, never for "add me": pasted into People's add they answer `kind: node`. The candidate answered 404 on `GET /v1/self/node-code` (observed 2026-12-04) and 200 on `GET /v1/federation/node-code` (the 0.5 node code) |
| declining any invitation, a community's or a pair room's | one step (CC 4.5.13). The row is a `membership:{stage}` attest at stage `decline`, `refs.answers` the proposal row, signed by the person the proposal names (CIRISServer 0.6). The pinned cell answers by stage, and at stage `decline` it is one step |
| the invitations to talk, `GET /v1/self/invites` | served (`membership_invites.rs`, merged into the chat router). Answers `{invitee_key_id, invites: [{proposal_id (the room id), group_kind: "community", group_id (the room id), group_name, is_pair_room, chat_with, superseded, private, role: null, proposer_key_id, proposed_at, expires_at}], contact_requests: [the people waiting for an answer, since 0.6.5; empty before]}`. A pair room is `is_pair_room: true`, matched to the contact whose `key_id` equals `chat_with` (a 0.6 row has no `chat_community_id`); a `superseded` one is not shown. Reading it needs the person's signing pen: 403 `membership.author_signer_unavailable` / `membership.delegate_may_not_answer`, 503 with the rooms' reason |
| accept an invitation to talk | `POST /v1/self/invites/{proposal_id}/accept` (CSD-091 §2.3.1) |
| decline it, `POST /v1/self/invites/{proposal_id}/decline` | 200 `{state: "declined", proposal_id, reply_id, group_kind, group_id, awaiting: null}`; signs a `membership:decline` row, `refs.answers` the proposal, by the person (`rooms.rs`). Refusals: 404 `membership.invite_not_found`, 403 `membership.delegate_may_not_answer`, 403 `membership.author_signer_unavailable`, 502 `chat.write_failed`, 503 `chat.store_unavailable`, and the four `auth.owner_gate.*`. English is in the bundle except, to check, `chat.write_failed` and `chat.store_unavailable` |
| the receipt on a row (`grant`) | 0.6 has no grant. On any edition other than 1 the receipt does not name a consent: what it is, who sent it, who can see it and the rule are named under "For support" as not provided. In the place of "What it is" stands the app's own "A contact kept on this device only. Nothing was signed.", but not on a node with `contacts:remove-ends-contact` (0.7.7 on): whether that sentence is true is CSD-006 §6, open question 3 |

## 4. Flow (how)

Sign in on a node; land on `Contacts`.

```yaml
expect:
  state: populated
  count: {of: "contacts_row_*", min: 1}
  visible: [contacts_list, input_contacts_search]
```

Open a receipt without a long-press: click `btn_receipt_<keyId>`.

```yaml
expect:
  visible: [sheet_receipt, txt_receipt_title, txt_receipt_support, btn_receipt_close]
  absent: [receipt_attester, receipt_scope]
  text: {txt_receipt_not_provided: "attesting_key_id, cohort_scope, dimension, consent:scope"}
```

0.6 sends no `grant` on a contact row (§3.1), so the sheet says what was not
provided rather than filling it in.

With a contact already listed, the add entry point is still there: the header's
`btn_contacts_add_open` is visible over the populated list, and clicking it
opens the add card.

```yaml
expect:
  visible: [contacts_list, btn_contacts_add_open]
  count: {of: "contacts_row_*", min: 1}
```

Add by contact code: open `btn_contacts_add_open`, paste a person's contact
code (CSD-092) into `input_contacts_add_key`, click `btn_contacts_add_submit`, and confirm
the sheet it opens (`btn_contacts_add_confirm`).

```yaml
expect:
  visible: [btn_contacts_add_open_chat]
  absent: [contacts_add_refusal]
```

Paste a code whose key this node does not hold yet (the node answers 202
`contacts.awaiting_key_body`): nothing is added and nothing says it was.

```yaml
expect:
  visible: [contacts_add_pending]
  absent: [btn_contacts_add_open_chat, contacts_add_refusal, contacts_add_already]
  count: {of: "contacts_pending_*", min: 1}
```

The row stays until the node answers the re-POST without a `reason_id`, the key
shows up in the list on its own, or the person forgets it; it never carries a
`btn_contacts_chat_*` chip.

Submit the same code again: nothing new is written and nothing is refused.

```yaml
expect:
  visible: [contacts_add_already]
  absent: [contacts_add_refusal]
```

On 0.6, paste a V4 node code (the code Network identity shows for this device): the node
answers 200 `kind: node`, and the card says it is a device's code.

```yaml
expect:
  visible: [txt_contacts_add_device_code, btn_contacts_add_dismiss]
  absent: [btn_contacts_add_open_chat, contacts_add_refusal]
  text: {txt_contacts_add_device_code: "a device's code, not a person's"}
```

The device is a row in the list, with `txt_contacts_device.<key>` under its name and no
`btn_contacts_chat_<key>`; its receipt's Remove takes it out. A code older than V4 is
refused 400 `contacts.code_without_pqc_commitment`, and a bare federation ID the node
cannot find 404 `contacts.unknown_fed_id`.

Scan instead of paste: `btn_scan_contact_code` fills `input_contacts_add_key`
and does not submit; `btn_contacts_add_submit` still asks, and the sheet's confirm is the act.

A row carries the node's stance on that contact's key as a chip only when the node sent
one (`trust` on the row; `contacts.trust_sent` in §2.1). It never says "trusted": a
contact is not a trust edge, and "trust" on a person's row means a row in their trust set
(CC, 2026-11-27). A 0.6 row has no `trust` member (CIRISServer v0.6.7
`src/contacts_chat.rs` `list_contacts`), so on a 0.6 node the row and its hamburger are
there and the chip is not: an absent stance is never drawn as "Key not decided"
(CIRISClient#372).

**What this person calls a contact (CIRISClient#380, server 0.6.7+).** A contact's receipt
offers *Rename* (`btn_receipt_act_rename_<keyId>`) only where the contact's own row carries a
`display_name` member (null counts): that member is what says the node serves names
(`Contact.nameServed`, read off the row and never off a version string). It opens one sheet
(`sheet_contacts_rename`): who is being named, a field (`input_contacts_rename`) that starts
from this person's own label (`alias`) and is empty when there is none, "Only you see this
name. Up to 64 characters.", Save name (`btn_contacts_rename_save`) and Cancel. Save sends
`PUT /v1/contacts/{key_id}/name {display_name}`; an empty name sends `null` and clears the
label, so the name the person gave themselves (`given_name`) shows again. There is no confirm
in front of it: the label stays on this node, nothing is signed and nothing reaches the
person. On the node's answer the sheet closes and the list is read again, so the row, the
chat's title and every sender line read what the node now serves. A refusal keeps the sheet
open with the node's reason (`txt_contacts_rename_refusal`: `names.not_a_name`,
`names.not_a_person`, `names.store_unavailable`); no answer is "This device didn't answer…".
What the server does not do, and the client does not paper over: a contact's `display_name`
is null until the contact states a name and it reaches a room both share; the label is kept
on this node only, so this person's other devices do not read it (`src/names.rs`, "WHAT IS
NOT"); **0.6: pending (CIRISServer)** for both.

A row's second line says what the node said about the conversation the row opens, and
nothing where it did not (CIRISClient#372: "No messages yet" beside a chat with nine
messages both ways). `chat_started: true` is "Conversation open" (nothing on People, whose row has "Open chat" beside it) and `false` is "No
messages yet". A row with no `chat_started` (a 0.6.6 row has none; 0.6.7 leaves it out
when it could not read the pair, `list_contacts`: "unreadable: null, never false") is
not read as false: the rooms are asked once (`GET /v1/communities`), a two-person room
whose `chat_with` is the contact is that contact's open conversation, and a contact
with no such room has no line about a chat at all (`Contact.chatLine`,
`withChatsFrom`). The last message and its time are on no row the node serves, on the
contact or on the room: **0.6: pending (CIRISServer)**, and the row does not invent
them.

```yaml
expect:
  visible: ["contacts_row_<keyId>", "btn_receipt_<keyId>"]
  absent: ["contacts_row_trust_<keyId>"]
```

Search for a string no contact matches → `contacts_empty`; clear it → the list
again. On a fresh node with no contacts → `contacts_empty` with `card_contacts_add`
under it.

## 5. QA plan

**`testable`**: the flow (`testing/flows/csd-005-people.yaml`, floor `>=0.5.225`, `fixture: two_node`) passes on all five legs of five-platform run 36775704425 (node v0.5.217) — Linux, macOS and Windows desktop, the Android emulator and the iOS simulator. On desktop `a_scan_is_offered_where_there_is_a_camera` skips by design (no camera, so no `btn_scan_contact_code`). The fixture waits for the peer's binding, not only its owner key (`reachable_nodes`, CIRISServer#699). The flow's `cleanup:` closes csd-092's contact-code card, clears any refusal and closes the add card (`when:` guards the header toggle), so on a short window the list is not pushed below the fold for csd_006.

**Platforms.** All five. The Contacts entry screen is what CIRISAgent's
five-platform gate leans on; no tag it drives has changed.

**An invitation to talk is pinned below the flow** (0.5.218): showing one needs a second person who opened a chat with the leg's person first, which the two-node fixture does not stage yet, so the row flag, the matching by room id, the 0.5.217 404 and the decline are pinned in `PairRoomInvitationTest` and on the wire in `Server218ChatEvictWireTest`. Not run on any leg.

**The pending row is pinned below the flow too**: a 202 needs a v3 code whose key body the leg's node does not hold, and the two-node fixture waits for the peer's key to cross BEFORE it adds (that is the point of the fixture), so the 202 → pending → re-POST → 201 path is pinned on a real socket in `PendingContactWireTest` (the server's exact 202 body shape) and the never-"added" rule, the backoff schedule, the bound, the refusal arm, the drop-on-list-read and the session clear in `PendingContactTest`. The header action with a contact present IS driven on the matrix (`add_contact_is_still_offered_with_a_contact_listed`).

**CSD/5 (§2.1): what is read from source and what was observed.** The `where:`
clauses on `contacts` and `invites` are read from the 0.5 server source §3 cites; the
`groups` read is this card's own, its contract stands in CSD-103 §3.2 A1, read from source; the Groups section was drawn on a
real 0.7.2 node under the destinations shell on 2026-12-19 (CIRISClient#383).
The 0.6 row shape, the 0.6 add answer and the requests 503 were observed on a real
0.6 node on 2026-12-02; the rest of §3.1 is read from the 0.6 server source, not run. `check_csd5.py` walks every
state of §2.1 and holds the thirteen laws in each: **1,263,440 states** (364,368 stored) with the two
sheets of Add and Try again (858,688 and 158,656 before them; 429,344 and 79,328 before
`founding`, "New group", 2026-12-19), over the 300,000 one part may have and under half of the
3,000,000 ceiling for a card explored whole. It was 2,818,380 (389,964
stored) until 2026-12-19, when the camera became context and the three result lines one
(CIRISConstitution#282; §2.1, "The Groups section in the model"). TLC walked the regenerated
`formal/csd5/CSD005.tla` on 2026-12-19, before `founding`: 429,344 distinct states, no invariant violated (run at the keyboard). The module since then is walked by CI's `csd5 (TLC)`. The model is the card's ruling: §6 lists the places the
code does not draw it yet.

**What a harness found on a 0.6 node, and what was changed for it (2026-12-05).** A proxy in
front of a real 0.6 node forced one answer per case and the built desktop app was read by its
tags (`ciris_harness.case_proxy`, CIRISHarness). It found: a 404 with no reason id drawn as "this node is
too old", and the first one sending the person to the node list; a refused or unanswered add
with no Close, kept after leaving the screen, the unanswered one under the refusal's tag; an
answered empty list drawn with no state; the add card opened over a failed and a refused read;
no loading state while the first read was out. Each is changed in the card and the code and
pinned in `PeopleListStatesTest`. None has been re-run on a node since the change, and the
flow `people.yaml` still asserts the old drawing (`contacts_empty` absent over a fresh node's
empty list).

**People as a destination, driven on a real node (2026-12-19, CIRISClient#383).** The desktop app on macOS under
`CIRIS_VARIANT_SHELL=destinations`, against ciris-server 0.7.2 started `--bootstrap none`, with a second person and a
group seeded (`testing/gate/task_seed.py`): the journey `group_member_invited_destinations`
(`testing/gate/case_overlays/destinations/group_member_invited.yaml`) drove 15 of 15 steps and every hold passed. It
presses People, waits for the contacts, the group and the notes answer, presses the group's row, and invites the
contact on the group's page. Read off the app's tree in the same session: the Groups section populated with the
group's row and its pill; the add card with the scan control where `camera = ready` and with the paste sentence
(`scan_contacts_code_paste__paste`) where the run set `camera = none`; and after an add the node refused (400
`contacts.malformed_code`), the one line under `txt_contacts_add_refusal` with `btn_contacts_result_dismiss`, the
code still in the field. One desktop, one node, the wide window. Not driven: a refused or failed groups read, the
notes room, a removal's and a decline's line, a real camera's permission prompt, a phone. Those are held below the
screen in `PeopleDestinationTest` (26 tests: the groups read's states, the notes rule, the two context values, every
value of `result`).

**Not tested here.** The long-press gesture (no `/long-press` endpoint); the
hamburger is the drivable equivalent. The camera half of the scan: it needs the
QrScanAction test double, and until that exists the paste path is the tested
path. The removal end to end and the pasted code from another node: both need
ciris-server >= 0.5.218 on the fixture's nodes. The `input_contact_code` tag is
deliberately NOT minted: the field already exists as `input_contacts_add_key`,
and renaming it would break the tag the five-platform gate drives.

## 6. Delta — card vs code, and open questions

The card cites the model; it does not restate it. `packaging/check_csd_model.py`
holds these lines to the pinned `transitions.json` and `STATE_TABLE.tsv`.

```yaml csd:model
# 0.5's add signed this grant; 0.6's signs the owner binding and the device occurrence, addressed to the contact (§2.1).
- act: 'consent:replication:{version} attest'
  roles: 'owner self'
  policy: 'selfAct'
  confirm: 'true'
- act: 'consent:replication:{version} withdraw'
  confirm: 'false'
- act: 'identity:occurrence attest'
  confirm: 'true'
- act: 'membership:{stage} attest'
  confirm: 'true'
- var: contact.state
  states: 'none requested contacts ignored blocked'
  code: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/federation/Contact*.kt
  code.none: 'val contacts: List<Contact> = emptyList\(\)'
  code.requested: 'data class ContactRequest\('
  code.contacts: 'data class Contact\('
  code.ignored: 'val ignored: List<ContactRequest>'
  code.blocked: 'data class BlockAnswer\('
```

Every place the code does not do what this card says. Each entry is checked
against the tree by `packaging/check_csd_code_gaps.py`, and is deleted in the
commit that closes it.

```yaml csd:code_gaps
- id: group-pill-folds-scopes
  card: 'the pill on a group''s row names the scope the read serves by its own name, one of the seven values of `cohort_scope`; the three scopes of the Commons are three pills and never one (registry draft 8, ScopePill; CSD-149 section 2.3)'
  code: 'GroupRow takes its pill from cohortScopeOf, which has five circles: a group at `species` or `biosphere` (or NodeCore''s `planet`) wears the pill of `federation`, and `community` and `affiliations` wear one pill. The app offers no way to make a group at the three widest scopes today'
  issue: 'CIRISClient#772'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ceg/Formatters.kt
  open_while: '"species", "biosphere", "planet", "federation" -> CohortScope\.GLOBAL_COMMONS'
- id: add-sends-request
  card: 'the first open of the pair room is the confirmed step (membership:{stage} attest, confirm true, CC 4.5.13; CSD-091 section 2.3.1): the four-fact sheet comes before it, also where the add or Try again is what sends it'
  code: 'an answered add sends it with no four-fact sheet of its own: the add''s own sheet (btn_contacts_add_confirm) is the only one, and says of the request that adding someone also sends them one. Try again on the row of a request that did not leave, or may not have (btn_contacts_request_retry), sends it again and asks nothing. Whether the four-fact sheet comes before these two is open (CIRISClient#646)'
  issue: 'CIRISClient#728'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ContactsViewModel.kt
  open_while: 'if \(added\.readsAsAdded\) sendRequest\('
- id: poll-keeps-answer
  card: 'the 10 s read is an `ask`, and the model''s `ask` drops the old answer first (CSD/5 L3): as modelled the list empties on every quiet read, and a failed one would draw the list''s error state. The model also polls only a list with rows; the code polls an answered empty list too'
  code: 'ContactsViewModel.poll keeps the rows and the invitations, never sets loading, and a failed or refused quiet read changes nothing on screen. The read after a removal or a new name keeps the rows too while it is out; one that fails is said, with no rows. The code is right for both; the model, as this card writes the read with `ask`, cannot say so; registry draft 8 has `reask` for a read that keeps what it holds, and this card is not rewritten to it yet (CSD5 §6, asked in CIRISConstitution#284)'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ContactsViewModel.kt
  open_while: '\[poll\] quiet read'
```

**Open questions.**

1. **What does 0.6's add write? Closed:** the dial hints in this node's own
   directory and, for a person, two signed rows addressed to them: this person's
   owner binding and device occurrence (§2.1). **Which cell reads an addressed
   row: closed** (registry draft 8, CIRISConstitution#290): such a row states
   `scope: self` and `addressed: true`, and is read as widening. Add and Try
   again say so and stay confirmed.
2. **Is declining an invitation to talk a way out? Closed:** yes, one step (CC 4.5.13),
   written as a `membership:{stage}` attest at stage `decline` (CC's ruling). The
   pinned attest cell answers by stage, and the decline is gated in §2.1.
3. **Four cards on one surface, and a fifth mode.** This card models `ContactsScreen.kt`
   alone and leaves `ContactCodeCard.kt` to CSD-092 and `ContactRequestsSection.kt` to
   CSD-109. Picker mode (Delegations choosing a peer) left this file for `PeerPicker.kt`.
   Who decides: CIRISClient (Eric), before CSD-092 or CSD-109 adopts. The picker is modelled in
   CSD-055 (Delegations, the screen that enters it).
4. **One row per node on 0.6.** `GET /v1/contacts` answers one row per node a code named,
   with the person's `identity` as `key_id` on each. Does the server mean one row per
   person (grouped), or is the client to group? Who decides: CIRISServer.
10. **The last message and its time on a People row** (CIRISClient#372). `GET /v1/contacts`
   and `GET /v1/communities` carry neither. Does the contact row gain `last_message_at`
   (and a preview), or is the client to read each chat? Who decides: CIRISServer. Until
   then the row says only whether the conversation is open.
7. **Whether this device can scan. Closed (CIRISConstitution#282, ruled 2026-12-19,
   registry draft 7):** it is context, the key `camera` with the values `ready` and
   `none`, settled before the screen opens and never a node's answer. A change of it
   ends the run and the screen opens again. The `scanner` read is gone from this card
   (§2.1). CSD-093 still reads its camera as a `scanner` read; moving it is that card's
   change (owner: CIRISClient).
8. **A write's answer has kinds. Closed (CIRISClient, 2026-12-05):** CSD/5 has
   `answers:` on a write (`FSD/CSD5.md`), and `add` declares `[user, node]`. The device
   line is its own instance and its own case (`add=done:node`,
   `result=device_code`).
13. **One outcome line for several writes. Closed (CIRISConstitution#282, ruled
   2026-12-19):** allowed, where every result is drawn when its write ends, no answer
   is kept apart from refused, and the line is attributable to one write. This card
   keeps one line that names the act it answers (§2.1). The app draws it
   (CIRISClient#383, #547).
9. **Should People's add take a device's code at all? Closed (CIRISServer, 2026-12-05):**
   no. From the next wheel `POST /v1/contacts` refuses a device's code on a person-add
   with 400 `contacts.code_names_a_device` and leaves no row. The add's refused outcome
   draws it by its id, like every refusal, in the same words as the device-code line.
   Dated note, 2026-12-05: the wheel held today (e06b8e71) still answers 200
   `kind: node`, so the card keeps both readings until the next wheel is the one pinned;
   the `kind: node` line and the device row go then.
6. **Is 0.6's removal a row-less local value (`row: null`)?** The model keeps 0.5's withdraw
   row on the write. Up to 0.7.6 the source writes no row; from 0.7.7 it signs the withdrawals
   of what the add addressed (`contacts:remove-ends-contact`), which is what the model has. Who
   decides: CIRISConstitution.
11. **Groups on People: decided** (the client lead, 2026-12-18, CSD-149 §6.3, 10, as
   recommended): a Groups section above the contacts, one row per group, from
   `GET /v1/communities`, each opening that group's page (§2). **The notes room: decided** (the
   client lead, 2026-12-18): People leaves it out by the same rule as CSD-110. A room
   whose id the notes answer names in `self_rooms` is never a group row while the notes
   read is answered; where the notes read did not answer it is drawn as a group of one,
   with CSD-110's line for the notes read. Every app draws the section
   (CIRISClient#383, #547). When CIRISServer#1027 puts a member on the room
   row that says what the room is, the notes read here can go.
12. **Splitting this card into parts. Not needed (2026-12-19).** With its Groups section
   and its notes rule the card was 2,818,380 states explored whole, 181,620 under the
   3,000,000 ceiling, and a split into `csd:parts` (CIRISClient#545) was the way out,
   once a journey could cross a split card (CIRISHarness#73, done in ciris-harness
   0.13.0). After CIRISConstitution#282 the card is 429,344 states explored whole (79,328
   stored), so it is not split. Whether CIRISClient#545 closes is the client lead's; the
   numbers are on it.
5. **Adding by a bare fed-ID on 0.6: served since 0.6.6** (§3.1). A person with an announced
   node is found and added. One who is not found is refused with `contacts.unknown_fed_id`, the
   same answer whether they are unannounced, do not exist or nobody asked has answered: a code
   or its QR is then the only way. Still open: whether the refusal gets the id CC 5.4.6 was
   read to ask for, `contacts.not_reachable_without_code`, which no server answers up to 0.7.8.
   Owner: CIRISServer.
