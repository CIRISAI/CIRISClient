# CSD-110 — The rooms you talk in (Communities and affiliations › Chats)

**CSD**: CSD-110 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the route-coverage gate (#111): the routes `CommunityChats` / `AffiliationsChats` call are cited by a CSD on that screen
**Covers**: `Screen.CommunityChats` and its siblings `Screen.AffiliationsChats` and `Screen.LocalChats` — one composable, `CommunityChatsScreen` (`ui/screens/CommunitiesScreens.kt`), over the tier's `CommunitiesViewModel`. CSD-103 §2.0 describes these screens, but its `csd:surface` names only the roster, and a chats screen is not a roster sibling.
**Reads with**: CSD-103 (who is in each room), CSD-102 (the community itself), CSD-091 (the chat a pair room opens)
**Flow**: none yet — every step it could take on one node is CSD-103's list-state steps under other tags; a pair room needs a second person

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**In Communities and affiliations, the Chats tab holds one list per tier. Each
says what the tier is, shows the invitations waiting, offers Found one, and
lists the rooms this person is in at that tier, as the node's fold has them. A
two-person room opens the chat.** It is where the circle opens, because a room
nobody can find without being told (Eric's first room) is not browsable. The Locked Spec gives every circle a Chats
tab; without this card the non-self circles' Chats tabs would be empty while
the conversation they are named for is reachable only from a contact (CSD-091
§2). Serves **Contextual Integrity**: the rows here are only rooms the
caller is active in, which is all `GET /v1/communities` serves (CC 2.1, a
roster is never globally enumerable).

**Pair rooms are listed with Communities, on the wire's say-so.** A pair room comes
back with `kind: pair, tier: community` (`src/communities.rs::room_json` :1362;
`Tier::of` :150 reads an absent policy blob as `community`). Which circle a
pair room appears in is therefore not a client-side audience judgment: the
wire says `community`, and `community` is the Communities list
(`ui/nav/CohortScope.kt`). A pair room is
never an affiliations chat.

## 2. Surface (what)

```yaml csd:surface
surface: community-chats
screen: CommunityChats
scopes: [community-chats, affiliations-chats]
```

`nav_map` derives `circle_local_community -> tab_chats` and
`circle_global_communities -> tab_chats`: each is its tab's only card, so the
chain ends on the tab.

```yaml csd:shows
registry_sha256: 5f8ff71fd1415c88179b73a8b7d9a047613b22cb81f609909ca9ab9ccc2a8d69
fields:
  - ceg: x_private:community_room_kind
    use: display-only
    type: "enum[pair,room]"
    example: "pair"
    renders: "'Two people' under a pair room, '{n} people' under a room of more than two. Rooms of more than two first, then pairs, each group by name"
    tag: "community_chat_row_*"
  - ceg: x_private:community_name
    use: display-only
    type: string
    example: "Allotment"
    renders: "a room's name; a pair room is titled by the contact it is with (alias, else the short key), because a pair room's record has no name of its own"
    tag: "community_chat_row_*"
  - ceg: x_private:pair_room_contact
    use: display-only
    type: string
    example: "wa-ann-7c31…"
    renders: "resolved, never printed: the contact whose derived `chat_community_id` IS the room's id. Tapping the row opens CSD-091's chat with that contact. A pair room with no such contact carries 'Not a contact any more. The room is still there and nothing can leave it.' and does not open"
    tag: "flag_community_chat_not_a_contact_*"
  - ceg: x_private:room_open_by_id
    use: display-only
    type: string
    example: "chat:room:v1:allotment"
    renders: "resolved, never printed: a room of more than two is opened BY ITS ID — tapping the row opens CSD-091's chat on `GET/POST /v1/chat/{id}/messages` (CIRISServer#594). `POST /v1/chat` is never asked for it"
    tag: "community_chat_row_*"
```

```yaml csd:states
populated: {tag: community_chats_list, renders: "one row per room at this tier, pair rooms included"}
empty:     {tag: community_chats_empty, renders: "No rooms here yet. A chat with a contact appears here once it is opened."}
loading:   {tag: community_chats_loading, renders: "the loading block, never the empty sentence"}
error:     {tag: community_chats_error, renders: "Could not read your communities. … This is not a report that you have none. — the node's reason id, localized"}
```

`community_chats_not_on_this_node` is the fifth: an id-less 404 is the route
not mounted ("This node doesn't serve communities yet. It needs CIRISServer
0.5.216 or later."), never "no rooms".

**A room of more than two opens by its id** (CSD-091). The chat screen enters
a room by community id and reads `GET /v1/chat/{id}/messages` directly
(N-member rooms, CIRISServer#594), never through `POST /v1/chat {key_id}`, the
pair-room door; the tap hands the room to it (`onOpenRoom`), and back returns
to this tab. A pair room opens through its contact, and one whose contact is
gone says "Not a contact any more" and does not open.

**Inside a room.** A room opened from here is CSD-091's chat: its top bar
carries `btn_chat_files`, the room's own files (CSD-007 in room mode), and each
message's ⋮ carries History, the author's revisions where the node allows them,
and, on someone else's message, the moderation items (CSD-065).

### 2.1 The screen as a function of its inputs (CSD/5)

The three blocks below are the list of rooms as a function of one read and one
thing the person opens. `packaging/check_csd5.py` walks every state they allow
and checks the twelve laws in each (`FSD/CSD5.md`); the same model is
`formal/csd5/CSD110.tla`. This screen puts no row on the node itself. Founding a
room opens CSD-102's founding card here, and that card's write (a
`membership:{stage}` founding record) is CSD-102's to model; it is drawn here as
one `CardShell` and nothing inside it is followed. The invitee's inbox at the top
of the Communities and Affiliations lists is CSD-106's and is not modelled here
either.

**The tie to the Kotlin is empty today, and that is a gate limit, not a
pass.** `CommunitiesScreens.kt` builds every tag of this screen from
`CommunityTags` constants (`const val CHATS_LIST = "community_chats_list"`,
`fun chatRow(id)`), and `check_csd5.py` reads only string literals handed to
`testable(…)`, `tag = "…"` and their kin. So the scan finds none of this card's
tags, and a `was:` naming one would fail as "no named Kotlin file has it". The old
tags are therefore listed here, not under `was:`:

| derived (this model) | the Kotlin today |
|---|---|
| `state_community_chats_rooms` (value: the state) | `community_chats_loading`, `community_chats_error`, `community_chats_not_on_this_node`, `community_chats_empty`, `community_chats_list` |
| `row_community_chats_room.<room>` | `community_chat_row_<slug>` |
| `txt_community_chats_not_a_contact.<room>` | `flag_community_chat_not_a_contact_<slug>` |
| `btn_community_chats_refresh` | `btn_community_chats_refresh` (the same) |
| `btn_community_chats_found_open` | `btn_community_create_open` (`CommunityTags.CREATE_OPEN`) |
| `card_community_chats_founding` | `card_community_create` (`CommunityTags.CREATE_CARD`) |
| `btn_community_chats_open_room.<room>`, `btn_community_chats_open_pair.<room>` | the row itself is the press |

Raised with the gate's owners: read `const val` tags and the `CommunityTags`
builders, or move the tags to literals at the call site, before this card's
rename.

```yaml csd:inputs
local:
  founding: {type: bool}
reads:
  rooms:
    of: []
    carries:
      # listed: GET /v1/communities answered (list_communities, src/communities.rs:1418).
      # refused: a non-2xx with a reason id. not_mounted: an id-less 404, the route
      # is not on this node (CommunitiesViewModel.classify).
      kind:    {type: enum, values: [listed, refused, not_mounted]}
      # at least one room at this tier, pair rooms included (roomsFor, includePairs = true)
      any:     {type: bool}
      # the room is a pair room (`kind: pair`, src/communities.rs::kind_of :202)
      pair:    {type: bool}
      # GET /v1/contacts names a contact whose chat_community_id is the room's id.
      # Best effort: a failed contacts read is no contact (CSD-110 §3).
      contact: {type: bool}
    where:
      # Only a list names rooms.
      - "rooms.kind = listed or (not rooms.any and not rooms.pair and not rooms.contact)"
      # A room's kind and contact are a room's: no room, neither.
      - "rooms.any or (not rooms.pair and not rooms.contact)"
      # Only a pair room is with a contact (pairContact).
      - "rooms.pair or not rooms.contact"
defs:
  listed: "rooms = ok and rooms.kind = listed and rooms.any"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/CommunitiesScreens.kt
instances:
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
  - {id: room, primitive: ItemRow, of: rooms, per: room, present: listed}
  - {id: not_a_contact, primitive: FieldRow, of: rooms, per: room, present: "listed and rooms.pair and not rooms.contact"}
  - {id: founding, primitive: CardShell, present: founding}
```

```yaml csd:acts
acts:
  - {id: refresh, effect: [{ask: rooms}]}
  - {id: found_open, present: "not founding", effect: [{set: {founding: true}}]}
  - {id: found_cancel, present: founding, effect: [{set: {founding: false}}]}
  - {id: open_room, per: room, present: "listed and not rooms.pair", effect: [{leave: true}]}
  - {id: open_pair, per: room, present: "listed and rooms.pair", enabled: "rooms.contact",
     reason: mobile.community_chat_not_a_contact, effect: [{leave: true}]}
```

**CC's L6 readings (CC 4.5.13, 2026-12-02) change nothing in this model**,
because it issues no write. Two writes drawn here belong to other cards: the
founding record (CSD-102; a `membership:{stage}` attest, which the table
confirms always), and the inbox's Decline (CSD-106), which today stands behind
`AnswerConfirm`. CC settled it (CC 4.5.13, 2026-12-02): declining ANY
invitation, a community's as well as a pair room's, is a way out and takes one
step. The row is an attest on `membership:{stage}` at stage decline (the
server's `membership:decline`, `refs.answers` the proposal, signed by the
invitee). The pinned cell says `confirm: true` for every stage and over-states
it for decline and resignation; the mismatch is the table's, and CC adds an arm
by stage at the next pin. The inbox drawn on this list asks for a confirm before a decline, so that
is a code gap here (`invite-decline-confirmed`); an accept stays confirmed
(`membership:{stage}` attest, `confirm: true`).

The screen asks `rooms` on its own when it is composed (`LaunchedEffect`); the
model writes that as the refresh press, which the Kotlin also offers. A pair
room whose contact is gone is drawn with its sentence and does not open: the
model's disabled `open_pair` with that sentence as its reason is the same thing,
since the row has no press and the flag beside it is the reason.

### 2.2 On a 0.6 node (edition 2)

A 0.6 node says `"edition": 2` on `GET /v1/federation/conformance`; the client
reads it in `NodeEdition` and gates v62 paths on it, never on a version string.
Measured on a real 0.6 node (2026-12-02):

* **The Local list draws no invitations.** That is this card's rule and the
  code's (`invitations?.takeUnless { viewModel.local }`): a local room's
  invitation carries no `cohort_subkind`, so it is drawn on the Communities list,
  where `inboxFor` matches it by tier. Card and code agree, so it is not a code
  gap. **Open (CIRISServer):** whether a 0.6 invitation carries
  `cohort_subkind`, which is what would let the Local list draw its own.
* **"The Communities hub has card rows with no tags."** Read against the code:
  every room row is an `ItemRow` that registers `community_chat_row_<slug>`
  whether or not it can be pressed (`ItemRow.kt`, the `else -> shell.testable`
  branch), the list registers `community_chats_list`, and the nav rows above
  it register `nav_epistemic_<surface>` (`TabPage.kt`). No row is drawn without
  a tag in this tree. What a tree reader would miss is that every one of those
  tags is built from a constant (the table in §2.1), which the CSD/5 scan cannot
  see. If the observation meant rows with no kind or tier labels, the client
  defaults an absent `kind` to `room` and an absent `tier` to `community`
  (`CommunityRoom.kt`), so a 0.6 row without them lands on Communities as a room
  of `member_count` people. **Open (CIRISServer, then this card):** the 0.6 row
  shape of `GET /v1/communities`, re-read before §3 is marked 0.6.
* **A call in a public room is refused** `409 call_room_has_no_key`, en "Calls in
  public rooms wait on moderation." The room this list opens still offers Call,
  because the room's privacy is not plumbed to `ChatScreen`. That gap is CSD-134's
  (`public-room-call-shown`) and is not repeated here. The refusal's sentence is
  in the bundle now, so the call screen says it in words.
* **A pair room is one room per pair for the opener** (CIRISServer `d05e8183`),
  and after acceptance it has ONE id on both sides, the founder's. If both people
  press before either holds the other's invitation, there are two rooms and no
  tie-break yet (CSD-091 §2.4; open, owners CIRISServer and CIRISEdge, suggested
  rule: the lower community id wins and the other side withdraws its own); this
  list would then show two pair rows for one contact. It resolves a pair row to
  the contact whose derived `chat_community_id` is the room's id
  (`pairContact`). **Open (CIRISServer):** whether a contact's
  `chat_community_id` on 0.6 is that founder's id. Until it is read, a 0.6 pair
  row may say "Not a contact any more" for a contact who is one. Not filed as a
  code gap, because the 0.6 contact shape is not read yet.

```yaml csd:code_gaps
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
```

## 3. Contracts (who)

CIRISServer 0.5.217, `src/communities.rs`; node URL
only, as CSD-102 §3 states and pins.

| value | route | handler | notes |
|---|---|---|---|
| the rooms | `GET /v1/communities` | `list_communities` :1418 | every room the caller is ACTIVE in, pair rooms included (`kind_of` :202); the tier filter is the client's, on the row's `tier` |
| found a room | `POST /v1/communities` | `create_community` | sends `tier`; a local room also sends `cohort_subkind: geographic`, which a node ignores until CIRISServer#852 (CSD-102 §1) |
| the room just selected | `GET /v1/communities/{id}` | `CommunitiesViewModel.select` | after founding, the list opens the new room |
| the invitee's inbox | `GET /v1/self/invites` · `POST /v1/self/invites/{id}/accept` · `POST /v1/self/invites/{id}/decline` | CIRISServer (CSD-106) | drawn on Communities and Affiliations, not on Local rooms: an invitation carries no `cohort_subkind` yet |
| the contact a pair room is with | `GET /v1/contacts` | `list_contacts`, `src/contacts_chat.rs` (CSD-005) | each contact carries the derived `chat_community_id`; the pair room whose id equals it is that contact's. Best effort: a failed contacts read leaves every pair room listed as "not a contact any more", which is the honest reading of "no grant this node can see" |
| opening a pair room | `POST /v1/chat` `{key_id}` | `contacts_chat.rs::start_chat` | not called here — CSD-091's `UserChatViewModel.enter` calls it on the chat screen this row opens |
| opening a room of more than two | `GET /v1/chat/{id}/messages`, `POST /v1/chat/{id}/messages` | `contacts_chat.rs` (CIRISServer#594) | not called here — the row hands the room's id to CSD-091's chat screen, which reads and writes the room by id |
| a pair room still joining (0.5.218) | `GET /v1/communities` lists the rooms the caller is ACTIVE in | CIRISServer (`src/communities.rs::list_communities`) | **by the route, not listed here**: since 0.5.218 a pair room opens by invitation (CIRISServer#706), and until both people are seated the invitee is in no room, so the Chats list cannot show an invitation; the opener's one-member room is listed only once its record is held. An invitation to talk is shown on the contact's People row (CSD-005) and the waiting room in the chat itself (CSD-091 `chat_pair_waiting`) |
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
needs CSD-102's founding on a node with contacts.

## 5. QA plan

**Platforms.** All five; the chain ends on the tab.

**Acceptance — functional**
1. A pair room lists under Communities and never under Affiliations (`CommunitiesLogicTest.chatsShowPairRoomsAtTheCommunityTierOnly`).
2. A pair room resolves to the contact whose `chat_community_id` is its id, and
   to nobody otherwise (`CommunitiesLogicTest.aPairRoomIsWithTheContactWhosePairIdItIs`).
3. A room of more than two opens by its id, never through `POST /v1/chat`
   (`UserChatViewModelTest` pins the chat side).

**The CSD/5 model (§2.1).** `check_csd5.py` reaches **18 states** and finds no
law broken; TLC on `formal/csd5/CSD110.tla` reaches the same 18 distinct states and finds no invariant violated. It is small
because the screen is: one read, one disclosure, and presses that leave. What it
does not tie is the Kotlin, because the screen's tags are constants the scan
cannot see (§2.1). Read from source, not observed on a node: every `where:`
clause. Observed on a 0.6 node: the facts of §2.2.

**Not tested here.** The transcript — CSD-091's. Whether the fold is right —
the node's.
