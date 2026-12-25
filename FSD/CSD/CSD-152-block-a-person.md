# CSD-152 — Block a person (one panel, from wherever you meet them)

**CSD**: CSD-152 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: CIRISClient#512, CIRISClient#736; CIRISServer#1023
**Pairs with**: CSD-005 (a contact's details), CSD-091 (a chat), CSD-104 (a peer's page), CSD-106 (an invitation to a group), CSD-109 (a contact request). Each opens THIS panel; none builds its own.
**Flow**: none yet. What it draws and sends is held by `BlockPersonViewModelTest`, `BlockAndFlagDrawnTest`, `Server079WireTest` and, on real servers, `BlockOnRealNodesTest`.
**Card**: built — `ui/components/BlockPersonSheet.kt`, `viewmodels/BlockPersonViewModel.kt`, `models/federation/ContactBlock.kt`

```yaml csd:stage
stage: building
day_one: true
owner: CIRISClient
```

`building`, not `testable`: no flow drives it yet, and server 0.7.9 is not released.

## 1. Mission (why)

**A person can stop somebody from reaching them on this device, knows before they press what that stops and what it
doesn't, and is told afterwards what it did.**

Until server 0.7.9 a block was a mark on the device and stopped nothing, and the app said so. With the word `peer:block`
in `features` of `GET /v1/federation/conformance` the device refuses the person (CC 3.4), and this panel is offered.
Without the word nothing of this card is drawn and nobody is asked for: the network's peer page keeps its old mark and
its old sentence (CSD-104).

Four things the panel must not leave out, because each would be found out too late:

* **What it doesn't stop.** In a larger group both are in, the person's messages still arrive and a call they start there
  still rings. The app hides the messages (below); it does not leave the group for anybody.
* **That the chat is left for good.** The device leaves every chat with only the two in it. Unblocking brings none back:
  that takes a new invitation.
* **That the person can see it.** They aren't told, and the panel doesn't say that they are. They can see that the chat
  was left, and the panel says that.
* **That it is this device alone.** The refusal is a row about this device, and no other device of the person takes it
  over. Leaving the chat does reach their other devices (CIRISServer#1112).

Serves **Autonomy** and **Contextual Integrity**: who may reach a person is theirs to say.

## 2. Surface (what)

```yaml csd:surface
surface: null                     # one panel over whichever page opened it, not a place of its own
screen: MePage                    # the list of section 2.2; the panel itself opens over Contacts, a chat and the others
flow_only: true
entry: "Me › Privacy, for the list; Block… or Unblock… wherever a person is met (the table below), for the panel"
exit: "Close, which leaves the person on the page the panel stood over"
```

One panel, a bottom sheet drawn once by the app (`BlockPersonHost`), opened by one act wherever a person is met. It is
never one press away from the thing somebody meant: it stands in a menu or in the person's details, and beside a Decline
it is the quieter chip.

| where | CSD | the way in | tag |
|---|---|---|---|
| a contact's details | CSD-005 | the row's receipt → **Block…** or **Unblock…**, after Remove | `btn_receipt_act_block_<key>` |
| a chat of two | CSD-091 | the chat's ⋮ → **Block…** | `btn_chat_more`, `btn_chat_block` |
| a message in a group | CSD-091 | the message's ⋮ → **Block…**, where the device can name its author as a person | `mi_chat_block_<id>` |
| a contact request | CSD-109 | **Block…**, the last and quietest chip | `btn_contact_request_block_<id>` |
| an invitation to a group | CSD-106 | **Block…**, only where the device proved whose it is | `btn_layer_family_block.<id>` |
| a peer's page | CSD-104 | **Block…**, or the control's Blocked | `btn_peer_detail_block`, `btn_trust_blocked` |

An invitation that only claims to be from somebody offers no Block: the person it names may have sent nothing.

**The panel is the question.** The row it signs is about the person's own device (`config:{scope}` at `self`), which the
registry answers in one step, so no second "are you sure?" stands behind it. It explains, and its button acts. Before:

| sentence | tag |
|---|---|
| "Block {who}?", and once it is answered only the name | `txt_block_person_title` |
| "What it stops: contact requests, chats and calls between you, and invitations that say they are from them. You leave the chat with them." | `txt_block_person_stops` |
| "What it doesn't stop: what they write in a larger group you are both in, or a call they start there. This device hides their messages there where it can tell that they are from them, and you can open each one." | `txt_block_person_not_stopped` |
| "You are both in: {groups}", where the device can name any | `txt_block_person_together` |
| "They can see that you left the chat." | `txt_block_person_seen` |
| "This is for this device only. On your other devices, block them there too." | `txt_block_person_elsewhere` |
| "You can unblock them later. The chat doesn't come back by itself: it takes a new invitation." | `txt_block_person_way_back` |

After, from the answer and nothing else: blocked on this device; that the chat was left, or that it couldn't be, with the
device's reason; the larger groups both are still in; that an invitation from them is still in the list. A block
drops nothing that was here before it: such an invitation stays, can be declined there, and accepting it is refused
(`block.inviter_refused`, or `block.refusal_undecided` while the device can't tell yet; both have a sentence).

**The larger groups** are `block.still_together`. A group can be missing from it, where the device doesn't know who a
member is, and none is wrong, so the general sentence stands whether or not any is named. A server that sends no such
member is read from the groups' own rows (`sharedWith`). `rooms_not_left` is another thing: a chat of two that could not
be left.

**In a group both are in**, what a blocked person wrote stands behind one line, "A message from someone you blocked,
hidden on this device.", with Show and Hide (CSD-091). Several in a row by the same person are one line, "3 messages from
someone you blocked, hidden on this device.", and Show shows them all; another person's message, or a new day, begins anew. A file they added
stands behind the same kind of line, in the chat and in the room's files (CSD-007). It is hidden by this app, on this
device; the server filters nothing in a larger group, and the message is there. **It can miss:** a member of a private
group is known by a key of that group, and the device learns whose it is only after they join.

* A member without a `person` is "not known yet", never "not blocked". The chat reads the group again while it is open, hides
  what they wrote once it knows, and until then says that it doesn't know everybody yet (CSD-091).
* **How long it takes, measured** on servers of 0.7.9 before its release (2026-12-24, `testing/realnode/member_known.py`, one
  run each). In the wheel of `de213a88` everybody in a group of three knew everybody within 6 s after the last one came
  in, with names and without, and also where the blocker was in the group before the blocked person came. In the wheel of
  `b3f05819`, as in the released 0.7.8, whoever was in first never learned a later member without a name (not within
  300 s), with a block or without one, and the later one needed about 60 s. So the line below stands for some seconds, and
  for good only on such an older server. The app doesn't unblock by itself to find out, and the page doesn't suggest it:
  until the next block the person could reach the owner.

**Unblocking** sends the neutral word, `unknown`: any word but `blocked` lifts the block, and for a person the server
keeps none, so nothing is said of them that this person didn't choose (`UNBLOCK_WORD`).

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:block_panel
    use: display-only
    type: "enum[idle,loading,populated,refused,error]"
    example: "idle"
    renders: "the panel's own state: explained, being sent, what came of it, refused with the device's reason, or not known"
    tag: state_block_person_panel
  - ceg: x_private:block_groups
    use: display-only
    type: "list[string]"
    example: ["Garden", "Allotment"]
    renders: "'You are both in: Garden, Allotment', and afterwards 'You are still both in: Garden, Allotment. This device hides their messages there.' Never an id"
    tag: txt_block_person_together
  - ceg: x_private:block_act
    use: emit
    type: string
    example: "blocked"
    renders: "Block, and for somebody who is blocked, Unblock. One press each, on the panel that explained it"
    tag: btn_block_person_block
  - ceg: x_private:blocked_person
    use: display-only
    type: string
    example: "Ada"
    renders: "one row per blocked person: their name, 'Blocked since 24 Dec 2026', and Unblock…"
    tag: "row_blocked_person.*"
```

```yaml csd:states
populated: {tag: txt_block_person_outcome, renders: "what came of it, sentence by sentence, and Close"}
empty:     {tag: txt_block_person_stops, renders: "before the press: what a block stops and doesn't, with Cancel and Block"}
loading:   {tag: txt_block_person_saving, renders: "while it is sent: both buttons are off, and this line says why"}
error:     {tag: txt_block_person_outcome, renders: "refused: the device's reason in a sentence. No answer: 'No answer: it isn't known whether this was done.', and who is blocked is read again"}
```

### 2.2 Everybody who is blocked

**A person finds whom they blocked, and unblocks them, without having to meet them again.** On Me › Privacy itself
(`nav_me_privacy`, CSD-149 §2.7), above the rows that lead to the pages about consent: nobody looks for a blocked person
under "consent" (seen on pictures of a window as large as a phone, 2026-12-24, when it stood on CSD-053's page). Read from `GET /v1/self/blocked` when the
page opens, on Refresh, and after every block or unblock.

* One row per person, the newest block first, as the server orders them: this person's own name for them, else the name
  they gave themselves, else "Someone you haven't named yet" with the head of their key; "Blocked since {date}", and nothing about a time where
  the server has none (`since: null`, a block an old version kept); and **Unblock…**, which opens the panel above. The row itself unblocks nobody.
* Under the rows: "This is for this device only. On your other devices, block them there too."
* Nobody: "Nobody is blocked on this device." It is said only by an answer that names nobody. A read that fails says that
  it failed, never that nobody is blocked.
* A server without the list (404), or without `peer:block`: no card at all. Unblock is then where the person is met.

### 2.1 The screen as a function of its inputs (CSD/5)

One panel, two acts, one read. The read is whether this device refuses the person (`refused` of
`GET /v1/federation/peers/{key_id}`): it decides whether the panel blocks or unblocks. Where the server has
`GET /v1/self/blocked`, that one list answers for everybody; a server without it (404) is asked about each person a page
draws, one after another. The list of peers is no source: it holds devices and services and no person, so nobody blocked is
in it (seen on a server of 0.7.9). It is asked by the page that draws somebody and once more after every block or unblock;
an answer stands for a minute. **Three things, never two:** blocked, not blocked, and not known. A read that fails keeps
whoever was blocked, so a slow device never brings a hidden message up, and of everybody else it can't be told: a group
then says so (`txt_chat_members_unknown`, CSD-091), and the device is asked again. The same goes for somebody the device
holds no record of. On a server without the list, a group whose members aren't known yet has that line only once somebody
blocked was drawn since the app started. The opening press belongs to the
page it is on; the act `ask` below is that press as far as this card is concerned.

```yaml csd:inputs
context: []
local:
  open:   {type: bool}
  # What the last act came to (`BlockStage`).
  result: {type: enum, values: [none, blocked, unblocked, refused, failed], keyed_on: reason_id}
reads:
  # GET /v1/federation/peers/{key_id}, src/federation_peers.rs: `refused` is a block that stands. The word `blocked` alone is not one.
  peers:
    of: []
    # `GET /v1/self/blocked` says it of everybody at once; without that route (`not_mounted`) this one says it of one.
    via: {verb: GET, path: "/v1/federation/peers/{key_id}"}
    carries:
      kind:    {type: enum, values: [listed, refused, not_mounted], keyed_on: reason_id}
      refused: {type: bool}
      any:     {type: bool, facet: data}
    where:
      - "peers.any or not peers.refused"
      - "peers.kind != refused or not peers.any"
writes:
  # PUT /v1/federation/peers/{key_id}/trust {"trust": "blocked", "refuse": true} (src/peer_block.rs): one `config:refused_peer`
  # row about this device, signed by it, and the person's own leaving of every room of exactly two.
  block:   {via: {verb: PUT, path: "/v1/federation/peers/{key_id}/trust"}, sends: [], row: {family: "config:{scope}", verb: attest, scope: self}, confirm: false, observed_by: peers.refused}
  # The same route with {"trust": "unknown"}: the refusal rows are withdrawn.
  unblock: {via: {verb: PUT, path: "/v1/federation/peers/{key_id}/trust"}, sends: [], row: {family: "config:{scope}", verb: withdraw, scope: self}, confirm: false, observed_by: peers.refused}
defs:
  asking:  "open and result = none"
  lifting: "peers = ok and peers.refused"
  rows:    "peers = ok and peers.kind = listed and peers.any"
```

```yaml csd:view
flow: block_person
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/BlockPersonSheet.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/BlockedPeopleCard.kt
instances:
  # Section 2.2, on another page than the panel, which opens over it.
  - {id: card, primitive: CardShell, present: "peers != idle and not (peers = ok and peers.kind = not_mounted)", was: card_blocked_people}
  - id: list
    primitive: StateBlock
    of: peers
    present: "peers != idle and not (peers = ok and peers.kind = not_mounted)"
    states:
      loading:   "peers = pending"
      error:     "peers = failed"
      refused:   "peers = ok and peers.kind = refused"
      empty:     "peers = ok and peers.kind = listed and not peers.any"
      populated: rows
  - {id: person, primitive: ItemRow, of: peers, per: person, present: rows, was: "row_blocked_person.$key"}
  - {id: list_elsewhere, primitive: FieldRow, of: peers, present: rows, was: txt_blocked_people_elsewhere}
  - {id: sheet, primitive: CardShell, present: open, was: sheet_block_person}
  # After the answer it is the name alone, and nothing where the person has none.
  - {id: title, primitive: FieldRow, present: open}
  - {id: stops, primitive: FieldRow, present: "asking and not lifting"}
  - {id: not_stopped, primitive: FieldRow, present: "asking and not lifting"}
  - {id: seen, primitive: FieldRow, present: "asking and not lifting"}
  - {id: way_back, primitive: FieldRow, present: asking}
  - {id: elsewhere, primitive: FieldRow, present: "open and ((result = none and not lifting) or result = blocked)"}
  # The next four go by the device's answer: any of them, or none. The model draws them with the outcome.
  - {id: together, primitive: FieldRow, present: "open and ((result = none and not lifting) or result = blocked)"}
  - {id: left, primitive: FieldRow, present: "open and result = blocked"}
  - {id: not_left, primitive: FieldRow, present: "open and result = blocked"}
  - {id: held, primitive: FieldRow, present: "open and result = blocked"}
  - {id: outcome, primitive: FieldRow, present: "open and result != none"}
```

```yaml csd:acts
acts:
  - {id: ask, present: "not open", effect: [{set: {open: true, result: none}}, {ask: peers}]}
  - {id: refresh, present: "peers != idle and not (peers = ok and peers.kind = not_mounted)", enabled: "peers != pending", reason: mobile.state_loading, slots: [], effect: [{ask: peers}], was: btn_blocked_people_refresh}
  - {id: from_list, per: person, present: "rows and not open", effect: [{set: {open: true, result: none}}], was: "btn_blocked_person_unblock.$key"}
  - id: block
    present: "asking and not lifting"
    effect:
      - issue: block
        on_ok:      [{set: {result: blocked}}, {ask: peers}]
        on_refused: [{set: {result: refused}}, {ask: peers}]
        on_fail:    [{set: {result: failed}}, {ask: peers}]
  - id: unblock
    present: "asking and lifting"
    effect:
      - issue: unblock
        on_ok:      [{set: {result: unblocked}}, {ask: peers}]
        on_refused: [{set: {result: refused}}, {ask: peers}]
        on_fail:    [{set: {result: failed}}, {ask: peers}]
  - {id: close, present: open, effect: [{set: {open: false, result: none}}]}
```

**What the model leaves out.** `state_block_person_panel` and `txt_block_person_saving` follow the write while it is on
its way; the model sends instantly (`CSD5.md` §6 item 1). The model has one person and one read: the list and the panel
are two pages of it, and after a block or an unblock the code reads the list again without drawing that it does. Close is off until it is back. The groups named before the
press are read from `GET /v1/communities` when the panel opens; a read that fails names none.

```yaml csd5-draft
view:
  # The panel's own state and the line beside the buttons that are off, both of the write while it is on its way.
  - {id: panel, primitive: StateBlock, tag: state_block_person_panel}
  - {id: saving, primitive: FieldRow, tag: txt_block_person_saving}
```

## 3. Contracts (who)

Read from CIRISServer (`src/peer_block.rs`), and observed on servers of 0.7.9 built from `b3f05819` and `de213a88`
(`testing/realnode/block_and_flag.py`, 2026-12-24): block, unblock, `left_rooms`, `still_together`, `refused` of one person.

| value | endpoint | owner | state |
|---|---|---|---|
| whether a block stops anything | `GET /v1/federation/conformance` → `features` has `peer:block` | CIRISServer | in 0.7.9. The word decides, never a version |
| everybody who is blocked | `GET /v1/self/blocked` → `blocked[].{key_id, display_name, since, refusal_rows}`, `total` | CIRISServer | in 0.7.9 (from `de213a88` on), and recorded there: with nobody, with one, and after unblocking. `display_name` is null for whoever has no name. 503 where the store can't be read, never an empty list |
| whether one person is, where that route is not served | `GET /v1/federation/peers/{key_id}` → `peer.refused`, for each person a page draws | CIRISServer `src/federation_peers.rs` | since 0.7.7. `trust` reads `trusted` for a known key though nobody chose it, so it is never drawn as this person's judgment (`LocalPeerState.shownTrust`) |
| block | `PUT /v1/federation/peers/{key_id}/trust {"trust":"blocked","refuse":true}` → `{data, block: {refused, left_rooms, rooms_not_left, still_together, held_invitations, …}}` | CIRISServer `src/peer_block.rs` | without `refuse` it stays the mark it was. A block that is there already writes nothing |
| unblock | the same route, `{"trust":"unknown"}` → `{data, block: {refused, withdrawn_rows, label_kept}}` | CIRISServer | `label_kept: false` for a person: the word is not kept, and the app says nothing of it |
| refusals | `peer.block_self`, `peer.block_malformed`, `peer.block_store_unavailable`, `peer.trust_malformed`, `PEER_NOT_FOUND` | CIRISServer | each has its sentence in the bundle |
| the groups both are in, before the press | `GET /v1/communities` → `members[].person` | CIRISServer | named only where the device knows who a member is |

## 4. Flow (how)

None yet: it needs two people on two servers of 0.7.9. What it has to show: a blocked person's contact request, chat and
call no longer arrive; the chat of two is left on both; a group both are in stays, with their messages behind the line;
unblocking lets a new invitation in and brings no chat back.

## 5. QA plan

* `BlockPersonViewModelTest`: the panel's stages from the device's answer; no answer is not a block; a block that stands is
  never said to be gone; without the word nothing is asked.
* `BlockAndFlagDrawnTest`: from a message's menu to the panel and to the line in the group, on the real chat page.
* `Server079WireTest`: `refuse` goes out with a block and with nothing else; who is blocked, from recorded answers.
* `BlockOnRealNodesTest` with `testing/realnode/app_blocks.py`: the app's page, view models and client on real servers.
* Not tested here: a call that a blocked person starts in a group, which still rings.
