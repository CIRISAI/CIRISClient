# CSD-110 — Chats (every conversation the person is in, the first page of the app)

**CSD**: CSD-110 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the route-coverage gate (#111); rewritten 2026-12-14 as the Chats list by the client lead's decision on CSD-149 §6.3, 5 (CIRISClient#385, #382)
**Covers**: under the destinations shell (CSD-149), the list the Chats destination opens on, which is where the app opens: `ChatsScreen` (`ui/screens/ChatsScreen.kt`) over `ChatsViewModel`, drawn for `Screen.CommunityChats` in the destinations shell (CIRISClient#382), which every app draws since CIRISClient#547 (CSD-149 §2.7). The old grid, drawn only under the test-mode `CIRIS_VARIANT_SHELL=circles` until phase 2 deletes it, still draws its own screen for `Screen.CommunityChats` and its sibling `Screen.AffiliationsChats`: one composable, `CommunityChatsScreen` (`ui/screens/CommunitiesScreens.kt`), over the tier's `CommunitiesViewModel`, the rooms of one tier. Both files are this card's; §6 declares where the grid is behind it.
**Reads with**: CSD-149 (the frame it is drawn in, and the rule of §2.4 it follows), CSD-091 (the chat a row opens), CSD-008 (notes to self, a row here), CSD-010 (the agent's conversation, a row here), CSD-106 and CSD-109 (invitations and contact requests, under Waiting for you), CSD-094 (a device asking to join, under Waiting for you), CSD-005 (the people New chat picks from), CSD-103 (who is in each room), CSD-102 (founding a group)
**Flow**: none of its own yet. Arm B of `chat_with_person` walks this card (the journey `chat_with_person_destinations`: `ciris-harness plan chat_with_person_destinations --mode node`, the default shell since CIRISClient#547); its runs are in `docs/ux-baseline/predicted.md`

```yaml csd:stage
stage: building
day_one: true
owner: CIRISClient
```

> **The list is what every app draws** (CIRISClient#547, the destinations shell
> made the default, CSD-149 §2.7): the merged list, its filter, its pills and
> New chat (`ChatsScreen.kt`). Waiting for you is not built in either shell.
> The old grid, drawn only under the test-mode `CIRIS_VARIANT_SHELL=circles`
> until phase 2 deletes it, draws the rooms of one tier, as before. §6 declares each difference, and each gap
> stays open until the destinations shell is the default (CSD-149 §6.1).

## 1. Mission (why)

**A person opens the app onto every conversation they are in, in one list,
newest first, each row saying the circle it is in and when it last moved; what
waits for their answer is above it; and they start a chat from here, told who
will see it before anything is written.**

Serves **Contextual Integrity**: a conversation's circle is who can read it
(CC 2.3.3, `cohort_scope`), so every row draws it as a `ScopePill`, whatever
filter is picked (CSD-149 §2.3). The list is opened in no one circle: it reads
no `circle`, and the one write entered on it, founding a chat with a new
person, is entered at `self` and meets a sheet (registry draft 6, L6; the
ruling on CIRISConstitution#278). Serves **Transparency**: the list is in an
order the screen states (newest first, each row's time drawn), and a list drawn
from several reads never draws one that failed as nothing (L3).

**Falsifiable:**

* After sign-in the app opens here, and the list holds the rooms the person is
  in (two-person chats included), their notes to self, and, where an agent is
  attached, the agent's conversation, marked as an AI.
* A chat between two people is one row titled by the other person, whether or
  not the node calls the room a pair. It is never listed as a community.
* Notes to self is one row whenever the notes read answered, also before the
  first note, and the room the node keeps for it is never a second row.
* Every row carries its circle. A filter narrows the list and asks the node
  nothing.
* "No conversations yet." is drawn only when every read behind the list
  answered with nothing. A read that failed is a line naming what could not be
  read, beside the rows the others answered.
* A count beside Waiting for you is drawn only when every read it sums was
  answered.
* Opening a row signs nothing. Picking a person in New chat opens the
  conversation that exists; where none exists, a sheet says who will see it
  before the chat is founded.

## 2. Surface (what)

```yaml csd:surface
surface: community-chats
screen: CommunityChats
scopes: [community-chats, affiliations-chats]
```

The surface id and the screen class keep today's names: the screen is renamed
with the code that builds the list, and its tags move then with `was:` rows.
Today `nav_map` derives `circle_global_communities -> tab_chats`; under the
destinations shell the list is the Chats destination's first page, which the
app opens on (CSD-149 §2.11), so no press reaches it.

### 2.0 What the list holds

| Row | From | Opens | Its circle |
|---|---|---|---|
| a room of more than two | `GET /v1/communities` | CSD-091, by the room's id | the room's `cohort_scope` (on 0.6, `community`), with its name as the group |
| a two-person chat | `GET /v1/communities` (`is_pair_room`, or a count of two: `CommunityRoom.isTwoPersonChat`) | a pair: CSD-091, through its contact. A room of two the node does not call a pair: CSD-091, by the room's id | the same; it is titled by the other person |
| a room of one | `GET /v1/communities` | CSD-091, by the room's id | the same |
| notes to self | `GET /v1/notes`; the room it names in `self_rooms` is this row, not a room row | CSD-008 | `self` |
| the agent's conversation | `GET /v1/agent/history`, only where an agent is attached | CSD-010 | `self`, marked as an AI |

**Newest first, once a node serves the time; by name until then, and the list
says so.** The aim is that each row draws the time of its last message and the
list is in that order. No read serves that time (§2.2, §3; asked in
CIRISServer#1028, which says the client ships by name), and a time is never
drawn from no read (L3). So the rows are in this order, a rule the screen
states (CSD-149 §2.6, 4): the AI assistant's conversation where one is
attached, notes to self, then the rooms in order of the title drawn, with the
line "Sorted by name." above them (`mobile.chats_order_by_name`). When a node
serves the time, the row's time joins the model with that read, the order
becomes newest first and the line goes. The default build's rooms list is in
two groups, each by name and each under its own heading: the communities
("Your communities"), then the chats between two people ("People") (gap
`chats-newest-first`). The page's name, "Chats", is drawn once, by the frame's
top bar; the list draws no title of its own.

**A chat between two people is not a community.** A row is a two-person chat
when the node calls the room a pair (0.6 `is_pair_room`, 0.5 `kind: pair`), or
counts exactly two people in it (`member_count`, or the `members` it listed when
that is larger). Never the room's name. A room of three or more is a community's
room. A room of one is listed with the communities too: a community just founded
has only its founder, and the row that a 0.6 node founds for notes to self has
no member that tells it apart (§2.2). The rule is `CommunityRoom.isTwoPersonChat`
and it is the same one CSD-102 and its moderation picker leave a row out by.
The line under a row reads that same count (`CommunitiesViewModel.chatPeople`):
a row with three members listed and no `member_count` says three people, and
only a row with neither says that who is in it isn't known.

**On this list a chat between two people is a row like any other** (the rule
since client 0.6.15, #515). It sits in the one order, newest first, with no
heading of its own: the default build's two headings, "Your communities" and
"People", go with the grouping (gap `chats-newest-first`). It is titled by the other person:
the contact the pair's `chat_with` names, or the contact whose
`chat_community_id` is the room's id (`CommunitiesViewModel.chatContact`), by
the contact's name and never a key (`chatRowTitle`). Its line says "Two people"
only where the node counts two (an opener's room before the other accepts says
one). A pair opens through its contact; any other room of two opens by its id,
under the title its row shows. Its pill is the room's circle, as for every room.

**A room's pill is its circle, without the group slot.** The pill draws the
circle the room's own row serves (`cohort_scope`; a 0.5 row sends none, and its
`tier`, community or affiliations, is the Communities circle). CSD-149 §2.3, 1
adds the group "where the circle has more than one". On this list the group is
the room, and the row's title is its name, so a pill reading "Communities ·
Allotment" beside the title "Allotment" would say it twice: the pill draws the
circle alone (proposed with CIRISClient#382, 2026-12-19, for the client lead to accept).

**A community of exactly two is drawn as a chat** (CIRISClient#523), because the
row does not say what the room is (CIRISServer#1027). Its group page, with its
rule, its members and Leave, is CSD-103's, the one page of every group
(CSD-149 §6.3, 5). A person reaches it from the chat's details (CSD-091) and
from the group's row on People (CSD-005), not from this list: a row here opens
the conversation.

**Notes to self is one row, and its room is not a second one.** The row is drawn
whenever `GET /v1/notes` answered, with no notes too: it is how a person writes
the first one (CSD-008), and with none its line says so ("No notes yet. Notes
stay in Just me, on your own devices.", `mobile.notes_empty`). A 0.6 node keeps the notes in a room of one
that `GET /v1/communities` also lists, which the rooms read alone cannot tell
from a community somebody founded alone (CIRISServer#1027). The notes answer
names that room in `self_rooms` (CSD-008 §3), so a room whose id is there is
the notes row and is not drawn as a room. Where the notes read did not answer,
the room cannot be told and is drawn as a room of one, beside the line that
says the notes could not be read (gap `chats-self-room-listed`).

**The AI assistant's conversation.** Only where an agent is attached (the
probed `ClientMode`, the registry's `mode`), one row, titled "Your AI
assistant" (`mobile.chat_your_agent`; the person's word for it, by the owner's
ruling, CIRISClient#381; never "agent"), and carrying the AI mark, a chip
reading "AI assistant" (`mobile.source_agent`; CC 3.4.14, R1 and R2), so it
never reads as a person. Its circle is `self`. A history read that failed is its own line;
the rows of the other reads stay.

**The circle filter.** Above the list: All first, then one per circle a
conversation can be in today, in `CohortScope`'s order and by the circle's
name (`nav.circle.*`; CSD-149 §2.3): Just me, Family, Communities and
affiliations (`ChatsList.FILTERS`). Local community joins when a node serves
place-bound rooms (CSD-102 §1, CIRISServer#852), and nothing on this list is
open to everyone (rooms are private), so neither is offered while no row can
be in it: an option that can only ever say "nothing" is not drawn (the client
lead's call, 2026-12-19; CSD-149 §2.3, 6 keeps Local community as a filter,
and that difference is recorded in §6.1 below). It
is local: picking one asks nothing and writes nothing, and it is never the
statement: each row keeps its pill. Under a filter with nothing in it, the
sentence names the filter ("Nothing in Family yet."), and only when every read
answered. The model keeps two values, `all` and `circle`, where `circle`
stands for any one circle picked: what one circle draws, every circle draws,
and the Kotlin keys the option by the circle's id.

**Unread: this card draws no unread marker and no Unread filter, by ruling
(CIRISConstitution#281, ruled 2026-12-19).** The registry already has the
parts, so no registry change is waited for. Whether a conversation has
something unread is a declared bool of the list read's answer, per row, drawn
as a `Chip` that declares the row's `per:`; a count may be drawn too, as a
`Metric` with a `shown:` guard, where the node sends one (L4), and the card
does not require a count. "Unread" is one more option of the filter's
`Choice`, a local, beside the circle options, and like them it is not context.
How far a person has read is held by that person's own node, so it is a read:
it is not a local, and it is not this device's memory of what it showed. Under
L3 nothing is drawn until the node answers, and a failed read draws no marker
and never "nothing unread". The mark is the reader's own: nothing draws one
person's read position to another. **No node serves that read yet**
(CIRISServer#1028, item 2, after CIRISServer#460's watermark), and L9 refuses
an instance no reachable state draws, so the blocks of §2.1 declare neither
the `Chip` nor the option. Both are added, with the read, when a node serves
it. The read's shape is CIRISServer's and is not written here.

**Waiting for you.** Above the list, a section of what waits for the person's
answer, each row with its pill, each opening the card where it is answered
(CSD-149 §2.5: it keeps its permanent home there). The model holds the rule
over two reads: the invitations and contact requests in the person's inbox
(`GET /v1/self/invites`, CSD-106 and CSD-109) and the devices asking to join
(`GET /v1/self/add-device`, CSD-094). The section is absent when nothing waits.
The count beside it is drawn only when both answered (L4). The other kinds of
CSD-149 §2.5 (a ballot, a request from one of your devices, a deferral, an
accord invocation, a held change to your devices) join the same rule, each a
read of its own card; they are not in the model (gap `chats-other-waiting`).

**Opening is navigation.** Pressing a row opens its conversation and signs
nothing (the ruling on #278: "a pick that opens a conversation signs nothing");
what is typed there is entered on that conversation (CSD-091).

**New chat.** Above the list. It opens the people the person has as contacts
(`GET /v1/contacts`). Picking a person:

* where a conversation with them exists, opens it (navigation, one press);
* where none exists, opens a sheet, in the words the bundle already has for
  an invitation to a chat: "Start a conversation with {who}?", then three
  facts. Who can read it: "You and {who}, and nobody else". What changes:
  "{who} gets an invitation to this chat and can accept or decline it." Who
  signs: "You. This device signs the invitation as you." Its confirm, "Start
  chat", founds the two-person chat (`POST /v1/chat`),
  which is a `membership:{stage}` attest at stage proposal and a `group:roster`
  attest, both `always` (CC's cell), so it is confirmed whatever was picked;
* whether a conversation exists is known only from the rooms read, answered:
  until then the person's row says so and offers neither.

A pick is never the confirm, and the sheet is where "who will see it" is said
(CSD-149 §2.4, 3).

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:community_room_kind
    use: display-only
    type: "enum[pair,room]"
    example: "pair"
    renders: "'Two people' under a chat between two people (a pair room: 0.5 `kind: pair`, 0.6 `is_pair_room`; or a room the node counts two people in, `CommunityRoom.isTwoPersonChat`, §2.0), '{n} people' under a room of more than two. The row's meta line; it has no tag of its own today"
    tag: "txt_community_chats_two_people.*"
  - ceg: x_private:community_name
    use: display-only
    type: string
    example: "Allotment"
    renders: "a room's name; a pair room is titled by the contact it is with (their name, else 'Someone you haven't named yet'; never a key or the room's id, CIRISClient#414), because a pair room's record has no name of its own: the founding name a 0.6 node gives one ('chat') is nobody's choice and is not shown, only the `display_name` the node serves for it. A room whose id is a contact's `chat_community_id` is that contact's chat whatever its row says about being a pair (`CommunitiesViewModel.chatContact`, `chatRowTitle`). A room of more than two with no name is 'Conversation'. Two rows that would read the same carry the head of the person's (or the room's) key after the name ('Eric iPhone · AAAAAAAA…'), and only those rows: a served name is a label, not an identity (CIRISClient#380, `CommunitiesViewModel.tellApart`)"
    tag: "community_chat_row_*"
  - ceg: x_private:pair_room_contact
    use: display-only
    type: string
    example: "wa-ann-7c31…"
    renders: "resolved, never printed: the contact the pair room is with (0.6 `chat_with`; 0.5 the contact whose derived `chat_community_id` IS the room's id). Tapping the row opens CSD-091's chat with that contact. A pair room with no such contact carries 'Not a contact any more. The room is still there and nothing can leave it.' and does not open"
    tag: "txt_community_chats_not_a_contact.*"
  - ceg: x_private:room_open_by_id
    use: display-only
    type: string
    example: "chat:room:v1:allotment"
    renders: "resolved, never printed: a room of more than two is opened BY ITS ID — tapping the row opens CSD-091's chat on `GET/POST /v1/chat/{id}/messages` (CIRISServer#594). `POST /v1/chat` is never asked for it"
    tag: "community_chat_row_*"
  - ceg: x_private:row_circle
    use: display-only
    type: string
    example: "community"
    renders: "on every row, the conversation's circle as a ScopePill, as the row's own read serves it ('Communities and affiliations'), drawn whatever filter is picked. Never a grouping of the client's own (CSD-149 §2.3, 1). The group slot is not drawn: the row's title is the group's name (§2.0)"
    tag: "scope_community_chats_room_scope.*"
  - ceg: x_private:row_time
    use: display-only
    type: timestamp
    example: "2026-12-13T09:41:00Z"
    renders: "not drawn, and not in the model, until a node serves it (CIRISServer#1028): on every row, the time of its last message ('09:41', 'Tuesday'), the list newest first by it. Until then the rows are in order of name"
    tag: "proposed:txt_community_chats_room_time.*"
  - ceg: x_private:row_order
    use: display-only
    type: string
    example: "Sorted by name."
    renders: "above the room rows, the rule they are in order of, while no node serves a last-message time (CSD-149 §2.6, 4: a list in another order than newest first names the rule above it)"
    tag: "txt_community_chats_order"
  - ceg: x_private:circle_filter
    use: display-only
    type: string
    example: "all"
    renders: "the filter row above the list: All first, then one per circle a conversation can be in today, in `CohortScope`'s order, by the circle's name. Local: picking one sends nothing"
    tag: "opt_community_chats_filter.*"
  - ceg: x_private:row_is_ai
    use: display-only
    type: bool
    example: true
    renders: "the AI mark on the AI assistant's conversation: a chip reading 'AI assistant' on the row titled 'Your AI assistant' (CC 3.4.14, R1 and R2; CSD-149 §2.6, 3)"
    tag: "chip_community_chats_agent_ai"
  - ceg: x_private:notes_row
    use: display-only
    type: string
    example: "Notes to self"
    renders: "one row whenever the notes read answered, opening CSD-008; with no notes its line says 'No notes yet. Notes stay in Just me, on your own devices.'. The room the notes answer names in `self_rooms` is this row and is never also drawn as a room (§2.0)"
    tag: "row_community_chats_note.*"
  - ceg: x_private:waiting_count
    use: display-only
    type: int
    example: 2
    renders: "beside Waiting for you: how many things wait for this person's answer. Drawn only when every read it sums was answered; otherwise no number, and each read that failed says so in its own line"
    tag: "proposed:txt_community_chats_waiting_count"
  - ceg: x_private:start_audience
    use: display-only
    type: string
    example: "You and Sam Rivera, and nobody else"
    renders: "on the New chat sheet, before the chat is founded: who will see it (CSD-149 §2.4, 3: starting a chat with a new person always meets a sheet, and the sheet says who will see it)"
    tag: "community_chats_start_fact_1"
```

```yaml csd:states
populated: {tag: community_chats_list, renders: "the rows every answered read gave, in the order the line above them states, each with its pill; Waiting for you above them when something waits"}
empty:     {tag: community_chats_empty, renders: "'No conversations yet.' under All, 'Nothing in {circle} yet.' under a circle. Only when every read behind the list answered with nothing. Today the rooms list draws `community_empty` ('You are not in any community yet…') from the rooms read alone (gap `chats-empty-from-one-read`)"}
loading:   {tag: community_chats_loading, renders: "each read in flight draws its own progress, never the empty sentence"}
error:     {tag: community_chats_error, renders: "a read that failed is a line naming what could not be read ('Your notes couldn't be read from this device.'), beside the rows the other reads answered; a refusal says the node refused, only a failure says it did not answer"}
```

`community_chats_not_on_this_node` is the fifth: an id-less 404 is the route
not mounted ("This node doesn't serve communities yet. It needs CIRISServer
0.5.216 or later."), never "no rooms".

**A room of more than two opens by its id** (CSD-091). The chat screen enters
a room by community id and reads `GET /v1/chat/{id}/messages` directly
(N-member rooms, CIRISServer#594), never through `POST /v1/chat {key_id}`, the
pair-room door; the tap hands the room to it (`onOpenRoom`), and back returns
to this list. A pair room opens through its contact, and one whose contact is
gone says "Not a contact any more" and does not open.

**Inside a room.** A room opened from here is CSD-091's chat: its top bar
carries `btn_chat_files`, the room's own files (CSD-007 in room mode), and each
message's ⋮ carries History, the author's revisions where the node allows them,
and, on someone else's message, the moderation items (CSD-065).

### 2.1 The list as a function of its inputs (CSD/5)

The three blocks below are the list as a function of six reads, a filter, New
chat and its sheet. `packaging/check_csd5.py` walks every state they allow and
checks the thirteen laws in each (`FSD/CSD5.md`); the same model is
`formal/csd5/CSD110.tla`.

**One block per read** (the registry's `StateBlock`, "one surface may hold
several"; the ruling on #278, item 4). Each read is drawn in its own state, so
one that failed is said in its own line and the rows of the others stay. The
list's own sentence for nothing (`list_empty`, `filter_empty`) is drawn only
when every conversation read answered with nothing; with an agent attached the
agent's conversation is always a row, so the sentence is never drawn there.

**What CSD-149 decided, and where it is here.** The list reads no `circle`
(`context:` names `mode` only). The filter is a local `Choice` with no effect:
it asks nothing and sends nothing. Every row draws its `ScopePill` with no
filter in its guard. Opening a row, a waiting row or an existing conversation
is a press that leaves (`leave`), and signs nothing. The one write is `start`,
entered on the list at `self` (`entered_at: self`), placed at the pair room's
scope (`community`), at stage `proposal`, and confirmed: CC's cell for
`membership:{stage}` attest is `always` there, and the row widens from `self`
besides. It sends nothing chosen on the list (`sends: []`): the person is the
row the sheet names, and the sheet says who will see the chat (`fact_1`).

**A chat between two people, notes to self and the AI assistant, in the
model.** The rooms answer carries `two` (`CommunityRoom.isTwoPersonChat`: a
pair, or a count of two) and `self` (the room is the one the notes answer names
in `self_rooms`). A room's line is `two_people` or `room_people` by `two`. A
room's contact is a two-person chat's (`chatContact`), so `contact` needs `two`,
and New chat finds an existing conversation in a room of two with that contact,
a pair or not. A room that is `self` is not drawn as a room while the notes read
is answered (`room_row`): the notes row stands for it, and it is drawn whenever
`notes = ok`, its block saying `empty` before the first note. The AI assistant's
row, pill and mark are drawn only in `mode = agent`, and only from an answered
history read.

**What the model leaves out.** Which circle a row is in, and so which rows a
circle filter hides (a `per:` instance is checked for one element, CSD5 §6
item 3). For the same reason the model draws `filter_empty` only when every
read answered with nothing; the Kotlin also draws it when the picked circle
alone holds no row and every read answered (`ChatsList.answered`). The order of
rows beyond its stated rule; the time on a row, which joins the model with the
read that serves it; which person was picked (the
picked person and the room the rooms read says exists are one element, the
card's claim). Whether a room of two is a community of two (the node does not
say, CIRISServer#1027): both are `two`. The five other kinds of Waiting for you (gap
`chats-other-waiting`). Answering a waiting thing here: a waiting row opens
its card, where the answer is that card's write (CSD-106, CSD-109, CSD-094).
Founding a group (`founding`) is CSD-102's write, drawn here as one
`CardShell` as before. Under the destinations shell the action beside New chat
reads "New group" (`mobile.people_group_new`; the client lead, 2026-12-19), and
the card is titled the same; it founds a private room and offers no public
option. The same action is at the head of People's Groups section (CSD-005 §2).
Today's grid keeps "Found a community".

**The tie to the Kotlin.** `CommunitiesScreens.kt` builds the rooms list's tags
from `CommunityTags` constants and builders, and each old tag is claimed under
`was:`:

| derived (this model) | the Kotlin today |
|---|---|
| `screen_community_chats` (the page) | `screen_community_chats` (`CommunityTags.CHATS`) |
| `state_community_chats_rooms` (value: the state) | `community_chats_loading`, `community_chats_error`, `community_chats_not_on_this_node`, `community_chats_empty`, `community_chats_list` |
| `row_community_chats_room.<room>` | `community_chat_row_<slug>` |
| `txt_community_chats_not_a_contact.<room>` | `txt_community_chats_not_a_contact.<slug>` (the same) |
| `btn_community_chats_refresh` | `btn_community_chats_refresh` (the same) |
| `btn_community_chats_found_open` | `btn_community_create_open` (`CommunityTags.CREATE_OPEN`) |
| `card_community_chats_founding` | `card_community_create` (`CommunityTags.CREATE_CARD`) |
| `btn_community_chats_open_room.<room>`, `btn_community_chats_open_pair.<room>` | the row itself is the press |
| `txt_community_chats_two_people.<room>`, `txt_community_chats_room_people.<room>` | the row's meta line (`chatPeople`), drawn with no tag of its own |
| every other instance | not drawn by the default build (§6) |

`ChatsScreen.kt`, the list in the destinations shell, draws the derived tags as they
are, keyed by the room's id (its last part), the notes room's, or the person's
key (`.$key`, claimed under `was:`). A block's own tag carries its state as its
value (`state_community_chats_rooms` says `populated`), and the state's own tag
is drawn where the state draws something (`state_community_chats_rooms__loading`).
A row's tag is on the row and its press is the act's (`row_community_chats_room.<room>`
around `btn_community_chats_open_pair.<room>`). The sheet's tags are the ones
`ConfirmSheet` builds from its prefix (`sheet_community_chats_start`,
`community_chats_start_fact_1`, `btn_community_chats_start_confirm`). It draws
no instance of Waiting for you (`waiting`, `waiting_count`, `inbox`, `invite`,
`invite_scope`, `devices`, `device`, `device_scope`): gap `chats-waiting-above`.

`flag_community_chat_room_unopenable_<slug>` (`chatUnopenable`) is built and
never drawn: a room of more than two opens by its id now, so no row carries it.

```yaml csd:inputs
# The list is opened in no one circle: it reads no `circle` (L6, since registry draft 6). `mode` decides the agent's row.
context: [mode]
local:
  # The circle filter: All, or one circle picked (`circle` stands for any one; §2.0). Local: no effect, no read.
  filter:       {type: enum, values: [all, circle]}
  founding:     {type: bool}
  # New chat's list of people is open.
  picking:      {type: bool}
  # What the last start left on the list: the node's refusal with its id, or no answer at all.
  start_result: {type: enum, values: [none, refused, failed], keyed_on: reason_id, lives_while: picking}
reads:
  # GET /v1/communities: every room the caller is ACTIVE in, two-person chats included (0.6 `is_pair_room`,
  # `chat_with`; §2.2). On 0.6 every row's `cohort_scope` is `community`: the pill's circle.
  rooms:
    via: {verb: GET, path: /v1/communities}
    of: []
    carries:
      # listed: GET /v1/communities answered (list_communities, src/communities.rs:1418).
      # refused: a non-2xx with a reason id. not_mounted: an id-less 404, the route
      # is not on this node (CommunitiesViewModel.classify).
      kind:    {type: enum, values: [listed, refused, not_mounted]}
      # at least one room, pair rooms included (roomsFor, includePairs = true)
      any:     {type: bool}
      # the room is a pair room (0.5 `kind: pair`; 0.6 `is_pair_room: true`)
      pair:    {type: bool}
      # the room is a chat between two people (`CommunityRoom.isTwoPersonChat`, client 0.6.15, #515): the node calls it
      # a pair, or counts exactly two people in it (`member_count`, or `members` when longer). Never the room's name.
      two:     {type: bool, facet: data}
      # the room is this person's notes-to-self room: its id is one the notes answer names in `self_rooms` (CSD-008 §3).
      # The client can tell it only while the notes read is answered (`room_row`); a room of one otherwise.
      self:    {type: bool, facet: data}
      # the chat of two is with one of the person's contacts (`chatContact`: a pair's 0.6 `chat_with`, or the contact
      # whose `chat_community_id` is the room's id). Best effort: a failed contacts read is no contact (CSD-110 §3).
      contact: {type: bool}
    where:
      # Only a list names rooms.
      - "rooms.kind = listed or (not rooms.any and not rooms.pair and not rooms.contact and not rooms.two and not rooms.self)"
      # A room's kind and contact are a room's: no room, none of them.
      - "rooms.any or (not rooms.pair and not rooms.contact and not rooms.two and not rooms.self)"
      # A pair is a chat of two (isTwoPersonChat reads isPair first).
      - "not rooms.pair or rooms.two"
      # Only a chat of two is a contact's chat (chatContact).
      - "rooms.two or not rooms.contact"
      # The notes room has a roster of one: it is neither a pair nor a room of two.
      - "not rooms.self or not rooms.two"
  # GET /v1/notes (CSD-008): the person's notes to self, one row in this list. `{self_rooms, notes: [...], total}`.
  notes:
    via: {verb: GET, path: /v1/notes}
    of: []
    carries:
      any: {type: bool, facet: data}
  # GET /v1/agent/history (CSD-010): the agent's conversation, one row, only where an agent is attached (it is the
  # agent's route, asked only in `mode = agent`).
  agent:
    via: {verb: GET, path: /v1/agent/history}
    of: []
  # GET /v1/self/invites (CSD-106, CSD-109): invitations to a group or a chat, and contact requests, that wait for this
  # person's answer (src/membership_invites.rs `inbox`).
  inbox:
    via: {verb: GET, path: /v1/self/invites}
    of: []
    carries:
      waiting: {type: bool, facet: data}
  # GET /v1/self/add-device (CSD-094): a device asking to join, held for the person's answer (a row in phase `held`).
  devices:
    via: {verb: GET, path: /v1/self/add-device}
    of: []
    carries:
      waiting: {type: bool, facet: data}
  # GET /v1/contacts (CSD-005): the people New chat picks from, asked when it opens.
  contacts:
    via: {verb: GET, path: /v1/contacts}
    of: []
    carries:
      rows: {type: bool, facet: data}
writes:
  # POST /v1/chat {key_id}: founds the two-person chat with the picked person and invites them (CIRISServer
  # src/communities.rs `start_chat`; on 0.6 the pair room is a community, CSD-005 `accept`). The founding signs a
  # `group:roster` attest and a `membership:{stage}` attest at stage proposal, both `always` in CC's cell: one confirm
  # covers both (the model holds one row per write, the proposal). Entered on the list, at `self` (registry draft 6),
  # placed at the room's scope. Shows afterwards as the pair room in the rooms read, which the unknown branch asks again.
  start: {via: {verb: POST, path: /v1/chat}, sends: [], row: {family: "membership:{stage}", verb: attest, scope: community}, entered_at: self, stage: proposal, confirm: true, observed_by: rooms.pair}
defs:
  listed:    "rooms = ok and rooms.kind = listed and rooms.any"
  # A room drawn as a room: not the notes room once the notes answer has named it (§2.0).
  room_row:  "listed and not (rooms.self and notes = ok)"
  has_notes: "notes = ok and notes.any"
  has_agent: "mode = agent and agent = ok"
  # Every conversation read answered with nothing: only then is the list's sentence drawn (L3). An attached agent's
  # conversation is always a row.
  nothing:   "mode = node and rooms = ok and rooms.kind = listed and not rooms.any and notes = ok and not notes.any"
  waits:     "(inbox = ok and inbox.waiting) or (devices = ok and devices.waiting)"
  # Whether a conversation with the picked person exists is known only from an answered list (L3, L8).
  known:     "rooms = ok and rooms.kind = listed"
  has_chat:  "known and rooms.two and rooms.contact"
  people:    "picking and contacts = ok and contacts.rows"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/CommunitiesScreens.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ChatsScreen.kt
instances:
  - {id: screen, primitive: CardShell, was: screen_community_chats}
  # The circle filter: no effect, no read. Never the statement: no row's pill reads it.
  # The Kotlin keys an option by the circle's id (`opt_community_chats_filter.$key`), and the row's own tag carries the pick.
  - {id: filter, primitive: Choice, var: filter, was: [opt_community_chats_filter, "opt_community_chats_filter.$key"]}
  # ── the conversations, one block per read ──
  - id: rooms
    primitive: StateBlock
    of: rooms
    states:
      idle:             "rooms = idle"
      loading:          "rooms = pending"
      error:            "rooms = failed"
      refused:          "rooms = ok and rooms.kind = refused"
      not_on_this_node: "rooms = ok and rooms.kind = not_mounted"
      empty:            "rooms = ok and rooms.kind = listed and not rooms.any"
      populated:        listed
    was: {loading: community_chats_loading, error: community_chats_error, refused: community_chats_error, not_on_this_node: community_chats_not_on_this_node, empty: community_chats_empty, populated: community_chats_list}
  - {id: room, primitive: ItemRow, of: rooms, per: room, present: room_row, was: ["community_chat_row_$id", "row_community_chats_room.$key"]}
  # The circle alone: on this list the group is the room, and the row's title is its name (§2.0).
  - {id: room_scope, primitive: ScopePill, of: rooms, per: room, present: room_row, was: "scope_community_chats_room_scope.$key"}
  # The rule the room rows are in order of, above them: by name, while no read serves a last-message time (§2.0).
  - {id: order, primitive: FieldRow, of: rooms, present: room_row}
  # The row's line: "Two people" under a chat of two (titled by the other person), the count under any other room.
  - {id: two_people, primitive: FieldRow, of: rooms, per: room, present: "room_row and rooms.two"}
  - {id: room_people, primitive: FieldRow, of: rooms, per: room, present: "room_row and not rooms.two"}
  - {id: not_a_contact, primitive: FieldRow, of: rooms, per: room, present: "room_row and rooms.pair and not rooms.contact", was: ["txt_community_chats_not_a_contact.$id", "txt_community_chats_not_a_contact.$key"]}
  - id: notes
    primitive: StateBlock
    of: notes
    states:
      idle:      "notes = idle"
      loading:   "notes = pending"
      error:     "notes = failed"
      empty:     "notes = ok and not notes.any"
      populated: has_notes
  # Notes to self is one row whenever the read answered, before the first note too: it is where that note is written.
  # Keyed by the notes room (`self_rooms`), the one element.
  - {id: note, primitive: ItemRow, of: notes, per: note, present: "notes = ok", was: "row_community_chats_note.$key"}
  - {id: note_scope, primitive: ScopePill, of: notes, per: note, present: "notes = ok", was: "scope_community_chats_note_scope.$key"}
  - id: agent
    primitive: StateBlock
    of: agent
    present: "mode = agent"
    states:
      idle:      "agent = idle"
      loading:   "agent = pending"
      error:     "agent = failed"
      populated: "agent = ok"
  - {id: agent_row, primitive: ItemRow, of: agent, per: agent, present: has_agent, was: row_community_chats_agent_row.agent}
  - {id: agent_scope, primitive: ScopePill, of: agent, present: has_agent}
  # The AI mark (CC 3.4.14, R1 and R2): the agent's row never reads as a person.
  - {id: agent_ai, primitive: Chip, of: agent, present: has_agent}
  # The list's sentence for nothing, naming the filter: only when every read answered with nothing.
  - {id: list_empty, primitive: FieldRow, present: "nothing and filter = all"}
  - {id: filter_empty, primitive: FieldRow, present: "nothing and filter = circle"}
  # ── Waiting for you, above the list ──
  - {id: waiting, primitive: CardShell, present: waits}
  # The count is drawn only when every read it sums answered (L4).
  - {id: waiting_count, primitive: FieldRow, of: inbox, present: "waits and inbox = ok and devices = ok"}
  - id: inbox
    primitive: StateBlock
    of: inbox
    states:
      idle:      "inbox = idle"
      loading:   "inbox = pending"
      error:     "inbox = failed"
      empty:     "inbox = ok and not inbox.waiting"
      populated: "inbox = ok and inbox.waiting"
  - {id: invite, primitive: ItemRow, of: inbox, per: invite, present: "inbox = ok and inbox.waiting"}
  - {id: invite_scope, primitive: ScopePill, of: inbox, per: invite, present: "inbox = ok and inbox.waiting", slots: [group]}
  - id: devices
    primitive: StateBlock
    of: devices
    states:
      idle:      "devices = idle"
      loading:   "devices = pending"
      error:     "devices = failed"
      empty:     "devices = ok and not devices.waiting"
      populated: "devices = ok and devices.waiting"
  - {id: device, primitive: ItemRow, of: devices, per: request, present: "devices = ok and devices.waiting"}
  - {id: device_scope, primitive: ScopePill, of: devices, per: request, present: "devices = ok and devices.waiting"}
  - {id: founding, primitive: CardShell, present: founding, was: card_community_create}
  # ── New chat ──
  - id: people
    primitive: StateBlock
    of: contacts
    present: picking
    states:
      loading:   "contacts = pending"
      error:     "contacts = failed"
      empty:     "contacts = ok and not contacts.rows"
      populated: people
  - {id: person, primitive: ItemRow, of: contacts, per: contact, present: people, was: "row_community_chats_person.$key"}
  # Whether a conversation with them exists is not known until the rooms read answered: the row says so.
  - {id: person_unknown, primitive: FieldRow, of: contacts, per: contact, present: "people and not known", was: "txt_community_chats_person_unknown.$key"}
  - {id: start_refused, primitive: FieldRow, present: "picking and start_result = refused"}
  - {id: start_unknown, primitive: FieldRow, present: "picking and start_result = failed"}
  # Who will see it, before the chat is founded (CSD-149 §2.4, 3): fact_1 says it.
  - id: start
    primitive: ConfirmSheet
    while: people
    shows: []
    was: {confirm: btn_community_chats_start_confirm, cancel: btn_community_chats_start_cancel, fact_1: community_chats_start_fact_1, fact_2: community_chats_start_fact_2, fact_3: community_chats_start_fact_3, note: community_chats_start_note}
    confirm:
      - issue: start
        on_ok:      [{set: {picking: false}}, {leave: true}]
        on_refused: [{set: {start_result: refused}}]
        on_fail:    [{set: {start_result: failed}}, {ask: rooms}]
```

```yaml csd:acts
acts:
  # The list asks by itself when it opens (`LaunchedEffect`) and again every 10 s while it is on
  # screen (`ChatsViewModel.poll`, People's interval); the Kotlin also offers the press. The model writes all three as
  # this press. NOTE: the model's `ask` drops the old answer, so as modelled a read empties the list; the quiet 10 s
  # read keeps the rows, and one that fails changes nothing (gap `poll-keeps-answer`; a model limit, CSD5 section 6,
  # as CSD-005 has it). Not a control when the list opens or reads itself.
  - {id: refresh, effect: [{ask: rooms}, {ask: notes}, {ask: inbox}, {ask: devices}], was: btn_community_chats_refresh}
  # The agent's conversation is asked only where an agent is attached. Not a control.
  - {id: load_agent, present: "mode = agent", effect: [{ask: agent}]}
  - {id: found_open, present: "not founding and not picking", effect: [{set: {founding: true}}], was: btn_community_create_open}
  - {id: found_cancel, present: founding, effect: [{set: {founding: false}}]}
  # Opening a row is navigation and signs nothing.
  # Any room the node does not call a pair, a room of two included, opens by its id (CSD-091).
  - {id: open_room, per: room, present: "room_row and not rooms.pair", effect: [{leave: true}], was: "btn_community_chats_open_room.$key"}
  - {id: open_pair, per: room, present: "room_row and rooms.pair", enabled: "rooms.contact",
     reason: mobile.community_chat_not_a_contact, effect: [{leave: true}], was: "btn_community_chats_open_pair.$key"}
  - {id: open_note, per: note, present: "notes = ok", effect: [{leave: true}], was: "btn_community_chats_open_note.$key"}
  - {id: open_agent, present: has_agent, effect: [{leave: true}]}
  # A waiting row opens the card where it is answered (its permanent home, CSD-149 §2.5).
  - {id: open_invite, per: invite, present: "inbox = ok and inbox.waiting", effect: [{leave: true}]}
  - {id: open_device, per: request, present: "devices = ok and devices.waiting", effect: [{leave: true}]}
  # New chat: the people the person has as contacts.
  - {id: new_chat, present: "not picking and not founding", effect: [{set: {picking: true}}, {ask: contacts}]}
  - {id: new_chat_close, present: picking, effect: [{set: {picking: false}}, {drop: [contacts]}]}
  - {id: people_retry, present: "picking and contacts = failed", effect: [{ask: contacts}]}
  # Picking a person: the conversation that exists opens (navigation); where none exists, the sheet (who will see it).
  - {id: pick_open, per: contact, present: "people and has_chat", effect: [{leave: true}], was: "btn_community_chats_pick_open.$key"}
  - {id: pick_new, per: contact, present: "people and known and not has_chat", effect: [{open: start}], was: "btn_community_chats_pick_new.$key"}
```

**CC's L6 readings change nothing for the rows.** Opening is navigation. The
one write, `start`, is confirmed (above). Two writes drawn from here belong to
other cards: the founding record (CSD-102; a `membership:{stage}` attest,
confirmed always), and an invitation's Accept and Decline (CSD-106), answered
on that card after a waiting row opens it. CC settled the decline (CC 4.5.13,
2026-12-02): declining any invitation is a way out and takes one step; the
inbox this list draws today asks a confirm before a decline (gap
`invite-decline-confirmed`).

A pair room whose contact is gone is drawn with its sentence and does not open:
the model's disabled `open_pair` with that sentence as its reason is the same
thing, since the row has no press and the flag beside it is the reason.

### 2.2 On a 0.6 node (edition 2)

A 0.6 node says `"edition": 2` on `GET /v1/federation/conformance`; the client
reads it in `NodeEdition` and gates v62 paths on it, never on a version string.
Measured on a real 0.6 node (2026-12-02):

* **There is no Local list.** An invitation to any room is drawn on the
  Communities list, where `inboxFor` matches it by tier. On 0.6 an invitation
  carries no `cohort_subkind` (`src/membership_invites.rs`, the inbox) and the
  node founds no local room; **0.6: pending (CIRISServer#852)**. The code's
  `invitations?.takeUnless { viewModel.local }` goes with the local view model.
* **"The Communities hub has card rows with no tags."** Read against the code:
  every room row is an `ItemRow` that registers `community_chat_row_<slug>`
  whether or not it can be pressed (`ItemRow.kt`, the `else -> shell.testable`
  branch), the list registers `community_chats_list`, and the nav rows above
  it register `nav_epistemic_<surface>` (`TabPage.kt`). No row is drawn without
  a tag in this tree. What a tree reader would miss is that every one of those
  tags is built from a constant (the table in §2.1), which the CSD/5 scan cannot
  see. The 0.6 row shape is read from source (the bullets below).
* **A call in a public room is refused** `409 call_room_has_no_key`, en "Calls in
  public rooms wait on moderation." The room this list opens still offers Call,
  because the room's privacy is not plumbed to `ChatScreen`. That gap is CSD-134's
  (`public-room-call-shown`) and is not repeated here. The refusal's sentence is
  in the bundle now, so the call screen says it in words.
* **A pair room is one room per pair** (CIRISServer `d05e8183`). If both people
  open before either holds the other's invitation, the 0.6 node keeps the lower
  room id on both sides and leaves the other out of `GET /v1/communities`
  (`settle_pair_races`, `src/communities.rs`; the invitation is shown
  `superseded`). On this list a pair row resolves to its contact by `chat_with` on 0.6 and by
  the derived `chat_community_id` on 0.5 (`pairContact`, next bullets).

* **The 0.6 room row marks a pair room** (`src/communities.rs` `room_json` :190).
  Every row of `GET /v1/communities` says `"kind": "room"`, `"tier": "community"`,
  `"cohort_scope": "community"`, `is_pair_room` (bool) and `chat_with` (the
  contact's key, else null), and carries `community_id`, `name`, `private`,
  `consensus_protocol`, `founded_at`, `member_count`, `max_people` (null),
  `my_key_id`, `my_role`, `members`, `roles`, `duty_holders`, `call`. A row is a
  pair when `is_pair_room` is true, or `kind` is `pair` (0.5). Its contact is the
  one `chat_with` names, else (0.5) the contact whose `chat_community_id` is the
  room's id (`pairContact`). A pair row says "Two people" only when two people
  are in it: the opener's room before the other person accepts has one member and
  says so. A pair room's roster is fixed: adding a member answers `409
  community.pair_room_fixed` and the room offers no Add or Invite.
* **`is_pair_room` is one device's record, so the count is read too** (CIRISServer
  v0.7.1, read from source). `room_json` sets it from `pair_with`, which reads the
  record the node writes when it opens or accepts a chat (`record_pair`). A room of
  two that a device holds no such record for arrives with `is_pair_room: false`,
  `kind: room` and the founding name, and was listed under "Your communities"
  (CIRISClient 0.6.14 on a 0.7.1 node). The row's `member_count` is the roster's
  length, so a count of two makes it a two-person chat here (§2.0). The node sends
  nothing that tells a community of exactly two from a chat, nor the room it founds
  for notes to self from a community of one: asked in CIRISServer#1027.
* **`GET /v1/contacts` on 0.6 has no `chat_community_id`.** Its rows are
  `{key_id, node, identity, kind, dial_hints, recorded_at, contact: true}` (the
  dial-hint records), so on 0.6 the contact comes from `chat_with` alone.
* **The row carries no time of its last message.** Nothing in the 0.6 room row
  above is a last-message time; `founded_at` is when the room began. Newest
  first needs one: **0.6: pending (CIRISServer#1028)**, and the row's time is drawn
  from no read until it is served; the list is in order of name and says so (§2.0).

* **`POST /v1/communities` on 0.6** reads `name`, `members`, `tier`, `private`
  only; `cohort_subkind` is not read (CSD-102 §3 has the contract).

### 2.2.1 What an invitation into a room lets the new member read

An invitation sent from a room's People list (CSD-103) is confirmed on a sheet whose
*what changes* fact says "They will be able to read the messages already in this room."
This card draws the room those rows are in: a person seated later reads what was said
before they came, because read access follows the roster (CC 5.2). The sentence is
CSD-106's and CSD-103's sheet carries it; it is repeated here so the Chats reader
knows why an older message can have a reader who joined after it was sent.

### 2.3 What a room's chat says about who is in it (CSD-091's screen, ruled here)

The chat screen's top bar, its transcript and its waiting block are
`ChatScreen.kt`, CSD-091's; the rules below are the Communities side of them
(this card owns the room rows they read), and CSD-091 cites them. Read at
CIRISServer e06b8e71 (`communities.rs::room_json`): a room row carries
`is_pair_room`, `chat_with` (the OTHER person, for a pair room), `member_count`,
and `members: [{key_id, role, is_me, person?}]`. `person` is the person behind a
key and is present only where this device's node knows it: always in a public
room (the key is the person), for the reader's own entry, and for a private
room's other member only when the node opened that member's binding. So a
non-founder in a room of three may not be told who the third person is.

* **A pair names the other person from `chat_with`**, read from the room row, not
  worked out from who has written: "You and {name}", `name` the contact's name,
  else "someone you haven't named yet" (never their key, CIRISClient#406). The
  count never appears for a pair.
* **A room of more than two says how many and who it can name:** "{count} people:
  {names}"; with some unnamed, "{count} people: {names}, and {unnamed} this
  device can't name yet"; with none named, "{count} people. You are one of them.
  This device can't name the others yet." `count` is `member_count`; a name is
  the contact whose key is the member's `person`. It never says "node".
* **Nothing known is its own line:** "This room's list of people hasn't arrived on
  this device yet." (a read pending or failed), never a count of one.
* **A sender is named when the person is a contact.** A message's author is a
  room key in a private room; it maps to a person through `members[].person`,
  and the person to the contact's name. In a pair, any message not mine is from
  `chat_with`. Where no name is known, the line says "Member {short key}" so it
  reads as a person, not as an error.
* **A pair that is not open yet says the true step**, from `PairPhase`: waiting
  for them to accept; accepted and waiting to be seated here ("Joining the
  conversation with {name}", the screen opens it by itself, there is no composer
  yet); or waiting for their side to start it. The top-bar line follows the same
  phase, never "Not started yet" after the invitation was accepted.

## 3. Contracts (who)

CIRISServer 0.5.217 and 0.6 (edition 2), `src/communities.rs`; node URL only,
as CSD-102 §3 states and pins, except the agent's conversation, which is the
agent's.

| value | route | handler | notes |
|---|---|---|---|
| the rooms (0.5) | `GET /v1/communities` | `list_communities` :1418 | every room the caller is ACTIVE in, pair rooms included (`kind_of` :202); the tier filter is the client's, on the row's `tier` |
| the rooms (0.6, edition 2) | `GET /v1/communities` | `src/communities.rs::list_communities` :280 | `200 {communities: [room…], total, resume: null}`; each row as §2.2 lists, `kind` always `room`, `is_pair_room` and `chat_with` mark a pair room, `cohort_scope` is the pill's circle. A pair room of ours that lost a both-opened race is left out. Refusals, each `{error, reason_id}`: `401 auth.owner_gate.missing_bearer`, `401 auth.owner_gate.invalid_session`, `403 auth.owner_gate.not_owner`, `403 community.delegation_denied` (a delegate without `chat_read`), `503 chat.store_unavailable`, `503 auth.owner_gate.store_unavailable`, `503 auth.owner_gate.no_self_identity`, `403 auth.owner_gate.node_unowned`, `503 community.undecided`. An empty 404 is the route not mounted (`not_on_this_node`); a 404 with a body is a refusal |
| notes to self | `GET /v1/notes` | CSD-008 §3 | `{self_rooms, notes: [...], total}`; the row's circle is `self` |
| the agent's conversation | `GET /v1/agent/history` (the agent's) | CSD-010 §3 | asked only where an agent is attached; the row is marked as an AI |
| what waits: invitations and contact requests | `GET /v1/self/invites` | CIRISServer `src/membership_invites.rs` `inbox` (CSD-106, CSD-109) | `{invitee_key_id, invites: [...], contact_requests}`; each invitation carries `group_kind`, `group_name`, `is_pair_room` |
| the invitee's inbox drawn on today's list (0.6: each invitation also carries `group_kind: community`, `is_pair_room`, `chat_with`, `superseded`) | `GET /v1/self/invites` · `POST /v1/self/invites/{id}/accept` · `POST /v1/self/invites/{id}/decline` | CIRISServer (CSD-106) | today drawn on Communities and Affiliations, not on Local rooms (an invitation carries no `cohort_subkind` yet), with Accept and Decline on the row. Under Waiting for you a row opens CSD-106, where the answer is that card's write (§2.1) |
| what waits: a device asking to join | `GET /v1/self/add-device` | CIRISServer `src/add_device.rs:1378` (CSD-094) | a row in phase `held` waits for the owner's answer |
| the people New chat picks from | `GET /v1/contacts` | `list_contacts`, `src/contacts_chat.rs` (CSD-005) | whether a conversation with them exists comes from the rooms read (`chat_with`), never from this one on 0.6 |
| found a chat with a new person | `POST /v1/chat` `{key_id}` | `start_chat` (`src/communities.rs` on 0.6; `contacts_chat.rs` on 0.5) | founds the pair room and invites the other person: a `group:roster` attest and a `membership:{stage}` attest at stage proposal, both confirmed always (CC's cell). Today CSD-091's `UserChatViewModel.enter` calls it when the chat screen opens, with no sheet (gap `chats-start-without-sheet`) |
| the node's edition | `GET /v1/federation/conformance` | CIRISServer (CSD-102 §3) | `CommunitiesViewModel.refresh` reads `edition` (`2` is 0.6, no member is 0.5.x) once, for the founding card; the list itself is drawn the same on both and reads no edition, so it is context, not an input |
| found a room | `POST /v1/communities` | `create_community` | CSD-102's write; sends `tier` and nothing else of place; `cohort_subkind` is **0.6: pending (CIRISServer#852)** |
| the room just selected | `GET /v1/communities/{id}` | `CommunitiesViewModel.select` | after founding, the list opens the new room |
| opening a room of more than two | `GET /v1/chat/{id}/messages`, `POST /v1/chat/{id}/messages` | `contacts_chat.rs` (CIRISServer#594) | not called here — the row hands the room's id to CSD-091's chat screen |
| a room's last message time | none | — | **0.6: pending (CIRISServer#1028, item 1)**: no room row of `GET /v1/communities` or `GET /v1/communities/{id}` carries one (§2.2; `founded_at` is when the room began). `GET /v1/chat/{id}/messages` lists a room's messages with their times, one read per room; the list does not ask it, because that is as many reads as rooms on every opening and a time the room row is asked to carry. So the rows are in order of name (§2.0) |
| whether a conversation has something unread | none | — | **0.6: pending (CIRISServer#1028)**: no read says how far a person has read, so the list draws no unread marker and no Unread filter (§2.0; CIRISConstitution#281) |
| a room's files | the files panel of CSD-091 (`btn_chat_files`), this room's drive | CIRISServer | **live** (0.5.242) — CSD-091 §3 has the routes |

## 4. Flow (how)

Land on `CommunityChats`.

```yaml
expect:
  visible: [screen_community_chats, btn_community_chats_refresh]
  absent:  [community_chats_not_on_this_node]
```

*Cannot assert on one node:* a pair row (`community_chat_row_*` with a
contact) and the chat it opens need a peered contact; a room of more than two
needs CSD-102's founding on a node with contacts. *Cannot assert at all yet:*
the merged list, the filter, Waiting for you and New chat (§6).

## 5. QA plan

**Platforms.** All five.

**Acceptance — functional (today's rooms list)**
1. A pair room lists under Communities and never under Affiliations (`CommunitiesLogicTest.chatsShowPairRoomsAtTheCommunityTierOnly`).
1a. A room the node counts two people in is a chat whatever it is named, lists after the communities, and a room of three named "chat" is a community (`CommunitiesLogicTest.aRoomTheNodeCountsTwoPeopleInIsAChatAndIsNotListedWithTheCommunities`, `aNameNeverMakesARoomAChatAndACountOfTwoAlwaysDoes`, `aChatOfTwoIsWhatTheNodeMarkedOrCountedAndAnUncountedRoomIsNeither`). The first two fail on the code before the rule ("expected [r-three, r-new, r-self] but was [r-three, r-new, r-two, r-self]"). On a node: `testing/flows/csd-110-two-person-chat.yaml` (the fixture's chat is a row of Chats); added 2026-12-17 and not run on any leg yet.
2. A pair room resolves to the contact whose `chat_community_id` is its id, and
   to nobody otherwise (`CommunitiesLogicTest.aPairRoomIsWithTheContactWhosePairIdItIs`).
3. A room of more than two opens by its id, never through `POST /v1/chat`
   (`UserChatViewModelTest` pins the chat side).

**The list.** `ChatsListTest` (desktopTest) holds, on the
pure `ChatsList` and on `ChatsViewModel` over a fake node: a chat of two, a
room and the notes row are rows of one list in order of title, and the notes
room is never a second row; the AI assistant's row only where one is attached
and its read answered; every row has a circle and a filter keeps only its
circle; a read that failed gives no row and leaves the others; `nothing` only
when every read answered with nothing; a refusal, a route that is not mounted
and a failure are three states; picking a person with a chat returns it and
sends nothing, one without opens the sheet, and neither happens before the
rooms read answered; the confirm sends `POST /v1/chat` once, a refusal stays on
the list, and no answer reads the rooms again; the quiet 10 s read brings a
new chat and a failed one changes nothing. On a node: the journey
`chat_with_person_destinations`, run on a desktop against ciris-server v0.7.2
on 2026-12-19 (9 of 9 steps; `docs/ux-baseline/predicted.md`).
Not built: the count beside Waiting for you.

**The CSD/5 model (§2.1).** `check_csd5.py` reaches **80,060 states** (57,020 before the
chat of two, the notes room and the notes row were modelled, 2026-12-18) and finds
no law broken; TLC on `formal/csd5/CSD110.tla` must reach the same count. The
six reads multiply; none can be merged without saying two reads were one. Read from
source, not observed on a node: every `where:` clause and the routes of §3
beyond the rooms list. Observed on a 0.6 node: the facts of §2.2.

**Not tested here.** The transcript — CSD-091's. Whether the fold is right —
the node's. Answering a waiting thing — its card's.

## 6. Delta: card vs code

Every place the code does not do what this card says. The list this card
describes is drawn by the destinations shell (`ChatsScreen.kt`, CIRISClient#382),
every app's shell since CIRISClient#547; the old grid, drawn only under the
test-mode `CIRIS_VARIANT_SHELL=circles`, draws the rooms list of one tier. A gap
whose pattern is the grid's code stays open until that code is deleted (phase 2
of #547; CSD-149 §6.1): a release build still carries it. Each
entry says which build it is about.

### 6.1 Where this card and CSD-149 differ

CSD-149 §2.3, 6 keeps Local community as a filter that says, when picked, that
it isn't available on this device. This card offers a circle in the filter only
while a conversation can be in it (§2.0), so Local community and Everyone are
not options. CSD-149 §2.3, 1 gives a pill its group; a room's pill here draws
the circle alone, because the row's title is the group's name. Both are proposed with CIRISClient#382
(2026-12-19) for the client lead to accept, and CSD-149 cites this section.

```yaml csd:code_gaps
- id: chat-roster-from-chat-answer
  card: 'a pair names the other person from the room row''s chat_with; a room says member_count and names the members whose person it knows, from members[].person (section 2.3)'
  code: 'on edition 2 the top bar reads the room row (chat_with, member_count, members[].person); before the edition is known, or on a node that names none, it still falls to the chat answer''s memberKeyIds'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ChatScreen.kt
  open_while: 'pairRoster\(community\?\.memberKeyIds'
- id: not-asked-drawn-as-loading
  card: 'before the rooms are asked for, the list is in its own idle state; loading is only while a read is in flight (CSD/5 L3)'
  code: 'roomsOrState draws community_chats_loading for CommunityListRead.NotAsked as well as for Loading'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/CommunitiesScreens.kt
  open_while: 'CommunityListRead\.NotAsked, CommunityListRead\.Loading ->'
- id: invite-decline-confirmed
  card: 'declining an invitation is a way out and takes one step (CC 4.5.13, 2026-12-02); only accepting is confirmed'
  code: 'the inbox''s Decline opens AnswerConfirm, as Accept does: request() asks a confirm whatever the answer'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/InvitationsViewModel.kt
  open_while: '_confirming\.value = InviteAnswerAsk\(invite, accept\)'
- id: failure-drawn-as-refusal
  card: 'a refusal (the node answered no) and a failure (nothing readable arrived) are two states, refused and error'
  code: 'classify folds a transport failure into CommunityReadFailure.Refused(null, message), so both draw community_chats_error'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/CommunitiesViewModel.kt
  open_while: 'else -> CommunityReadFailure\.Refused\(null'
- id: reread-keeps-list
  card: 'a re-read is pending until the node answers, and the list shows the loading block while it is (CSD/5 L3)'
  code: 'refresh leaves a Loaded list drawn while the re-read is in flight, with nothing saying a read is out'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/CommunitiesViewModel.kt
  open_while: 'if \(_rooms\.value !is CommunityListRead\.Loaded\) _rooms\.value = CommunityListRead\.Loading'
- id: refusal-body-says-no-answer
  card: 'a refusal says the node refused, in its reason''s words; only a failure says the node did not answer'
  code: 'CommunityFailureBlock draws community_read_failed_body ("The node was asked and did not answer") under every Refused, a reason id included'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/CommunitiesScreens.kt
  open_while: 'body = s\("community_read_failed_body"\),'
- id: poll-keeps-answer
  card: 'a re-read is pending until the node answers, and each read is drawn in its own state while it is (CSD/5 L3)'
  code: 'the list reads itself again every 10 s with the rows kept while the read is out, and a quiet read that fails changes nothing: a list that went stale says so only at the next read the person asks for'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ChatsViewModel.kt
  open_while: 'private fun <T> quiet\('
- id: chats-one-list
  card: 'one list of every conversation the person is in, across circles, and the app opens on it (CSD-149 section 2.2)'
  code: 'ChatsScreen.kt draws it in the destinations shell, which every app draws since CIRISClient#547; the old grid, drawn only under the test-mode CIRIS_VARIANT_SHELL=circles until phase 2 deletes it, does not: its screen lists the rooms of one tier and is placed in the Chats tab of Communities and affiliations only'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/nav/CirclesNav.kt
  open_while: 'Placement\(NavSurface\.CommunityChats, Tab\.CHATS'
  blocked_on: 'CIRISClient#382'
- id: chats-self-room-listed
  card: 'the room the notes answer names in self_rooms is the notes-to-self row, drawn once; it is never also drawn as a room (section 2.0)'
  code: 'ChatsScreen.kt draws it in the destinations shell, which every app draws since CIRISClient#547; the old grid, drawn only under the test-mode CIRIS_VARIANT_SHELL=circles until phase 2 deletes it, does not: its rooms list reads no notes answer, so on a 0.6 node the notes room is listed as a community of one (roomsFor, CIRISServer#1027)'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/CommunitiesViewModel.kt
  open_until: 'selfRooms'
  blocked_on: 'CIRISClient#382'
- id: chats-notes-and-agent-are-rows
  card: 'notes to self (one row whenever the notes read answered, with no notes too) and the AI assistant''s conversation are rows of this list (section 2.0)'
  code: 'ChatsScreen.kt draws it in the destinations shell, which every app draws since CIRISClient#547; the old grid, drawn only under the test-mode CIRIS_VARIANT_SHELL=circles until phase 2 deletes it, does not: there Notes and Interact are reached only as screens of their own, placed in the Chats tab of Just me'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/nav/CirclesNav.kt
  open_while: 'Placement\(NavSurface\.Notes, Tab\.CHATS'
  blocked_on: 'CIRISClient#382'
- id: chats-scope-pill
  card: 'every row draws its circle as a ScopePill, with its group, whatever filter is picked'
  code: 'ChatsScreen.kt draws it in the destinations shell, which every app draws since CIRISClient#547; the old grid, drawn only under the test-mode CIRIS_VARIANT_SHELL=circles until phase 2 deletes it, does not: its room row draws its name and its count of people, and no row carries a circle'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/CommunitiesScreens.kt
  open_until: 'scope_community_chats_'
  blocked_on: 'CIRISClient#385'
- id: chats-circle-filter
  card: 'a filter row above the list, All then one per circle, local: it asks nothing and sends nothing'
  code: 'ChatsScreen.kt draws it in the destinations shell, which every app draws since CIRISClient#547; the old grid, drawn only under the test-mode CIRIS_VARIANT_SHELL=circles until phase 2 deletes it, does not: there the circle is chosen before the list, in the shell''s bar, and the list has no filter'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/CommunitiesScreens.kt
  open_until: 'opt_community_chats_filter'
  blocked_on: 'CIRISClient#385'
- id: chats-newest-first
  card: 'one order for every row, a chat between two people in it like any other, with the rule stated above the rows: by name while no node serves a last-message time, newest first with the row''s time once one does (section 2.0)'
  code: 'ChatsScreen.kt draws it in the destinations shell, which every app draws since CIRISClient#547; the old grid, drawn only under the test-mode CIRIS_VARIANT_SHELL=circles until phase 2 deletes it, does not: it lists the communities first under "Your communities", then the chats between two people under "People", each by name, and states no rule'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/CommunitiesViewModel.kt
  open_while: 'compareBy<CommunityRoom> \{ it\.isTwoPersonChat \}'
  blocked_on: 'CIRISClient#382'
- id: chats-empty-from-one-read
  card: 'one sentence for nothing, drawn only when every read behind the list answered with nothing, naming the filter'
  code: 'ChatsScreen.kt draws it in the destinations shell, which every app draws since CIRISClient#547; the old grid, drawn only under the test-mode CIRIS_VARIANT_SHELL=circles until phase 2 deletes it, does not: there the rooms read alone draws community_empty ("You are not in any community yet")'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/CommunitiesScreens.kt
  open_while: 'emptyMessage = s\("community_empty\$tierKey"\)'
  blocked_on: 'CIRISClient#382'
- id: chats-waiting-above
  card: 'Waiting for you above the list: invitations, contact requests and devices asking to join, each with its pill, a count only when every read answered'
  code: 'not built in either build. The community inbox (CSD-106) is drawn at the top of the list with Accept and Decline on the row: every room''s invitations in the destinations shell, one tier''s on the old grid (CIRIS_VARIANT_SHELL=circles). No section, no pills, no count; an invitation to a two-person chat (answered on People, with the contact), an invitation to a household, contact requests and devices are not drawn here, and the list asks neither GET /v1/self/add-device nor a count'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/CommunitiesScreens.kt
  open_while: 'InvitationsInbox\(inv, InboxInvite\.KIND_COMMUNITY'
  blocked_on: 'CIRISClient#385'
- id: chats-other-waiting
  card: 'a ballot, a request from one of your devices, a deferral, an accord invocation and a held change to your devices also wait here (CSD-149 section 2.5); not in this model'
  code: 'each is drawn only on its own card'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/CommunitiesScreens.kt
  open_until: 'waiting_for_you'
  blocked_on: 'CIRISClient#385'
- id: chats-new-chat
  card: 'New chat on the list: pick a person; an existing conversation opens, a new one meets the sheet'
  code: 'ChatsScreen.kt draws it in the destinations shell, which every app draws since CIRISClient#547; the old grid, drawn only under the test-mode CIRIS_VARIANT_SHELL=circles until phase 2 deletes it, does not: there a chat with a person starts only from that person''s row on People (CSD-005 Open chat)'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/CommunitiesScreens.kt
  open_until: 'btn_community_chats_new_chat'
  blocked_on: 'CIRISClient#382'
- id: chats-start-without-sheet
  card: 'starting a chat with a new person meets a sheet that says who will see it, before POST /v1/chat founds it (the ruling on CIRISConstitution#278)'
  code: 'New chat on the list founds it from the sheet''s confirm. Every other way in still founds it with no sheet: the chat screen sends POST /v1/chat when it opens (People''s Open chat, and again after the sheet, where the node answers with the room that exists)'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/UserChatViewModel.kt
  open_while: 'callTyped\("startChat"\)'
  blocked_on: 'CIRISClient#385'
```

**Not checked against the code, and so not declared:** that the pill draws the
scope the row's read serves and not another the item reports (the registry's
`ScopePill`; CSD.md §11, item 8: the card's claim), and that the sheet names
the right person.
