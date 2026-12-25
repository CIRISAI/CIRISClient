# CSD-153 — Flagged in a chat (a moderator's flag, and the list of what is flagged)

**CSD**: CSD-153 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: CIRISClient#512; CIRISServer#911, CIRISServer#1035
**Pairs with**: CSD-091 (the chat it opens over, and the acts in a message's menu), CSD-007 (the same acts on a room's file), CSD-065 §2.4 (what a held item says)
**Flow**: none yet. `FlaggedItemsViewModelTest`, `BlockAndFlagDrawnTest` and `Server079WireTest` hold it.
**Card**: built — `ui/screens/FlaggedItemsPanel.kt`, `viewmodels/FlaggedItemsViewModel.kt`, `models/chat/RoomFlags.kt`

```yaml csd:stage
stage: building
day_one: true
owner: CIRISClient
```

Everything here hangs on the word `room:moderation` in `features` of `GET /v1/federation/conformance`. Without it nothing
is drawn and nothing is asked, as before server 0.7.9. The server's own proof of this part is still out (CIRISClient#512),
and private rooms stay the only rooms the app starts.

## 1. Mission (why)

**A moderator of a chat can hold one message or file back for everyone in it, see what is held and by whom, and take
their own flag back. Every member can still choose to see it, and to have it held again.**

Three limits, each said or shown and never left to be guessed:

* **Only a moderator's flag holds anything.** In a group founded in the app that is its founder. A flag by anybody else is
  on record, and the list says that it holds nothing back.
* **Only whoever flagged can take a flag back.** Clear is drawn on one's own flag alone.
* **There is no report to the room.** A member's `reported` would remove a message for everyone after 48 hours unless the
  room votes, and no server can take a vote yet, so one member could take away anybody's words. The server refuses it (501
  `moderation.report_not_served`), and the app offers none (CIRISServer#665, CIRISServer#873). There is no appeal either.

Serves **Integrity**: nothing is deleted, the item stays where it is, and who held it back is on record.

## 2. Surface (what)

```yaml csd:surface
surface: null                     # opened over a chat, not a place of its own
screen: UserChat
```

| what | where | tag |
|---|---|---|
| **Flag as potentially harmful…** | a message's ⋮ in a group of more than two, on somebody else's message; a room file's receipt. A confirm first: it changes what everyone sees | `mi_chat_flag_infohazard_<id>`, `btn_file_act_flag_infohazard_<id>`, `sheet_moderation_flag` |
| **Clear the flag** | the same places, and this list. One press | `mi_chat_clear_flag_<id>`, `btn_flagged_items_clear.<id>` |
| **Hide again** | under a message this person chose to see; a file's receipt. One press, for themselves alone | `btn_chat_hide_again.<id>`, `btn_file_act_hide_again_<id>` |
| **Flagged in this chat** | the chat's ⋮, for a moderator in a group of more than two | `btn_chat_more`, `btn_chat_flagged` |

What a held item says, and that Reveal is offered only where `may_reveal` is true, is CSD-065 §2.4's.

**Why the list has Clear as well.** A moderator's flag holds the item back from the moderator too. Once they choose to see
it, its row carries only the kind of flag and no longer who set it, so the message can't tell whether the flag is
theirs. The list can. (`GET /v1/chat/{id}/items/{item}/moderation` says it of one item; the app reads the list.)

**The kind of flag** is one, "potentially harmful" (`infohazard`). The server takes `reported` from a moderator as well;
offering both would put the word "report" on something that is none.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:flagged_item
    use: display-only
    type: string
    example: "A message from Ada"
    renders: "one row per flagged item, the newest flag first: whose message it is where it is in the transcript, else 'A message or file'; and 'Held back for everyone in this chat.' or 'Not held back.' Never its words: they are behind the flag"
    tag: "row_flagged_items_item.*"
  - ceg: x_private:item_flag
    use: display-only
    type: string
    example: "24 Dec 2026 · Ada flagged this as potentially harmful."
    renders: "one line per flag: when, who by name, as what; then 'The flag was taken back.', or that whoever flagged doesn't moderate the chat"
    tag: "txt_flagged_items_flag.*"
  - ceg: x_private:flag_clear
    use: emit
    type: string
    example: "att-1"
    renders: "Clear the flag, one press, on an item that carries this person's own standing flag"
    tag: "btn_flagged_items_clear.*"
```

```yaml csd:states
populated: {tag: state_flagged_items_list, renders: "the rows"}
empty:     {tag: state_flagged_items_list__empty, renders: "'Nothing is flagged in this chat.'"}
loading:   {tag: state_flagged_items_list__loading, renders: "the progress affordance"}
error:     {tag: state_flagged_items_list__error, renders: "the read that failed, never 'nothing is flagged'. A refusal is state_flagged_items_list__refused, with its sentence"}
```

### 2.1 The screen as a function of its inputs (CSD/5)

```yaml csd:inputs
context: []
local:
  note: {type: enum, values: [none, refused, failed], keyed_on: reason_id}
reads:
  # GET /v1/chat/{id}/flags, src/room_moderation.rs `room_flags`.
  flags:
    of: []
    via: {verb: GET, path: "/v1/chat/{community_id}/flags"}
    carries:
      kind: {type: enum, values: [listed, refused, not_mounted], keyed_on: reason_id}
      any:  {type: bool, facet: data}
      # The first item carries this person's own standing flag.
      mine: {type: bool, facet: data}
    where:
      - "flags.kind = listed or not flags.any"
      - "flags.any or not flags.mine"
writes:
  # POST /v1/chat/{id}/items/{item}/clear: this person's own flags on the item are withdrawn.
  clear: {via: {verb: POST, path: "/v1/chat/{community_id}/items/{attestation_id}/clear"}, sends: [], row: {family: "content_class:{class}", verb: withdraw, scope: community}, confirm: false, observed_by: flags.mine}
defs:
  rows: "flags = ok and flags.kind = listed and flags.any"
```

```yaml csd:view
flow: flagged_items
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/FlaggedItemsPanel.kt
instances:
  - {id: sheet, primitive: CardShell, present: "flags != idle", was: sheet_flagged_items}
  - id: list
    primitive: StateBlock
    of: flags
    present: "flags != idle"
    states:
      loading:          "flags = pending"
      error:            "flags = failed"
      refused:          "flags = ok and flags.kind = refused"
      not_on_this_node: "flags = ok and flags.kind = not_mounted"
      empty:            "flags = ok and flags.kind = listed and not flags.any"
      populated:        rows
  - {id: item, primitive: ItemRow, of: flags, per: item, present: rows, was: "row_flagged_items_item.$id"}
  - {id: flag, primitive: FieldRow, of: flags, per: flag, present: rows, was: "txt_flagged_items_flag.$id"}
  - {id: note, primitive: FieldRow, present: "flags != idle and note != none"}
```

```yaml csd:acts
acts:
  # The press that opens the list, drawn on the chat (`btn_chat_flagged`).
  - {id: open, present: "flags = idle", effect: [{set: {note: none}}, {ask: flags}]}
  - {id: refresh, present: "flags != idle", enabled: "flags != pending", reason: mobile.state_loading, slots: [], effect: [{ask: flags}]}
  - id: clear
    per: item
    present: "rows and flags.mine"
    was: "btn_flagged_items_clear.$id"
    effect:
      - issue: clear
        on_ok:      [{set: {note: none}}, {ask: flags}]
        on_refused: [{set: {note: refused}}, {ask: flags}]
        on_fail:    [{set: {note: failed}}, {ask: flags}]
  - {id: close, present: "flags != idle", effect: [{drop: [flags]}, {set: {note: none}}]}
```

## 3. Contracts (who)

Read from CIRISServer `1a967af6` (`src/room_moderation.rs`, `src/rooms/flags.rs`), next/0.7.9. **Not observed on a running
server.**

| value | endpoint | owner | state |
|---|---|---|---|
| whether a flag holds anything | `GET /v1/federation/conformance` → `features` has `room:moderation` | CIRISServer | in 0.7.9 |
| the list | `GET /v1/chat/{id}/flags` → `{community_id, items: [{community_id, item_attestation_id, flags: [{flag_attestation_id, class, flagged_by, by_moderator, retractions, cleared, asserted_at_ms}], waiting}], hold_served}` | CIRISServer | any member may read it; the app offers it to a moderator, whose list it is |
| flag | `POST /v1/chat/{id}/items/{item}/flag {"class":"infohazard"}` | CIRISServer | from the message's menu and the file's receipt (`moderateRoomItem`), `content_class:{class}` attest, confirmed |
| clear | `POST /v1/chat/{id}/items/{item}/clear` | CIRISServer | 409 `moderation.nothing_to_clear` where no flag of theirs stands |
| see it, hide it again | `POST …/reveal`, `POST …/hide` | CIRISServer | each member for themselves. 409 `moderation.cannot_be_shown`, `moderation.nothing_to_hide` |
| who moderates | the room's row, `duty_holders.moderate` with `my_key_id` | CIRISServer `src/communities.rs` | read off `GET /v1/communities/{id}` (`RoomRosterRead.viewerDuties`) |

## 4. Flow (how)

None yet: a group of three on servers of 0.7.9. The founder flags a member's message; it is held for all three; each
opens it for themselves and hides it again; the list names the founder; Clear shows it to everyone.

## 5. QA plan

* `FlaggedItemsViewModelTest`: what holds and what doesn't, who can take a flag back, a refusal and a silence apart, and
  what a message's menu offers with and without the word.
* `BlockAndFlagDrawnTest`: the list over the real chat page, a key never drawn for a name, Hide again.
