# CSD-149 — The shell (five places named for the task; the circle is a label and a filter)

**CSD**: CSD-149 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.10) · **Origin**: CIRISClient#385 (the shell is a grid), with #381, #382 and #383; Eric, 2026-12-10 and again 2026-12-13: option 1 of #385, the circle as a label; his bar: *"best in class usable, which means a simple UX implementing best practices"*
**Reads with**: CSD-145 (the stop, in this card's top bar), CSD-146 (the conditions notice under it, the shell's `notice`), CSD-150 (the router switch on This device), CSD-006 (the receipt, one level down), CSD-110 (the Chats list), CSD-005 (the People list), CSD-103 (the one page of every group; CSD-100 to CSD-102 cite it), CSD-106 (invitations), CSD-007 (Files), CSD-091, CSD-010 and CSD-008 (the conversations a Chats row opens)
**Placed**: this card is the frame every placed card is drawn in: the top bar with the stop, the five destinations, and what the frame draws while a destination's list is read or could not be. **No screen of its own** (§2). The lists are their cards' (§6.3, 5): Chats is CSD-110, People CSD-005, Files CSD-007.
**Registry**: CIRISConstitution ruled #278 on 2026-12-13, as registry draft 6 (rc24, `a6405c2c`), and #251 and #281 on 2026-12-19; the pin is registry draft 7 (rc24-pre3, `6fb9daef`). The frame's CSD/5 model is §2.10 (`formal/csd5/CSD149.tla`); it models the frame and none of the lists.
**Flow**: none of its own. Its flows are #385's four acceptance tasks (§4). How a person reaches each placed card under this shell is §2.11, and `ciris-harness plan <journey> --mode node` prints a journey's plan from it (the host's `shell` part answers from this card; it is the only shell).

```yaml csd:stage
stage: building
day_one: true
owner: CIRISClient
```

> **The destinations shell is the app's only shell** (CIRISClient#547): phase 1
> (release 0.6.16) made it what every app draws, and phase 2 deleted the old
> grid (pick a circle, then a tab, then a card; `CirclesNav.kt`,
> `CirclesShell.kt`, My things) and the test-mode `CIRIS_VARIANT_SHELL` that
> drew it. On every platform the app opens on Chats inside this card's frame
> (`DestinationsShell.kt`), each screen placed by §2.7 (`destinationOf`). The
> recorded runs of the grid (`ux_before_*`) are kept as recordings in
> `docs/ux-baseline/` and no longer run. Parts of this card are still ahead of
> the code (Waiting for you, a circle on every row); §6.1 says what the code
> does and declares each difference as a gap.

## 1. Mission (why)

**A person opens the app onto their own conversations, finds everything else in
one of five places named for what they came to do, and reads on each thing the
circle it belongs to, so they know who will see it before they act.**

Serves **Contextual Integrity**: a circle is a visibility rule and nothing else
(`FSD/AGENTS_AND_NODE_TIER.md` §2.1, on CC 2.3.3, where `cohort_scope` is the
privacy and routing axis, and CC 4.4.3.2.1, where it decides who can read). So
the circle does not have to be a place a person goes to. It has to be said,
on the thing and before the act, wherever a person can write, send or share.
Serves **Autonomy** and **Transparency** through the stop (CSD-145), which
keeps one place in the top bar of every destination.

**Falsifiable:**

* After sign-in the app opens on Chats, which lists every conversation the
  person is in. No conversation is reachable only from a contact row.
* Every row of a list that spans circles carries its circle. No such row is
  drawn without one, whatever filter is picked.
* Nothing is written, sent or shared from a place where the screen has not
  already drawn who will be able to see it (§2.4).
* The stop is in the top bar of all five destinations, under one tag, in one
  position.
* Every row of §2.7 that is placed has one home, and each part of a card
  drawn in two places has its own (§2.8). A thing that waits for the person's
  answer has that one home and one more listing, under Waiting for you.
* An AI carries the AI mark in every list it appears in.
* Every list is in an order the screen states: by time, with the time on the
  row, or by a rule written above the list.
* `compact` and `wide` draw the same destinations, filters and rows, with one
  stated exception (§2.1, 3).

## 2. Surface (what)

The shell is a frame, not a screen, so there is no `csd:surface` the checker
can resolve; the block below is plain `yaml` for that reason (CSD-145's
precedent).

```yaml
surface: null
placed: the frame of every destination (the top bar, the destination bar or rail, the filter row)
```

While the app is not visible, after a 30-second grace, the client sends nothing until it returns, except during a call (`platform/AppVisibility.kt`, the one gate every request awaits).

### 2.1 The frame

1. **Top bar.** It names the open destination, or the opened thing with its
   circle. It never names one circle over a list that spans several. The stop
   (CSD-145, `btn_stop_everything`) is at its end, in every destination, in the
   same place, for a session that can stop the assistant (CSD-145 §2.1). This
   card adds nothing to the stop and changes nothing in it.
   **An open chat on a `compact` window has one line, not three:** back, the chat's name with the line under it, Call,
   the chat's "…", and the stop where it always is. "Chats" is not said while a chat is open. The name keeps what is left:
   Call is its sign alone there, and says "Call" to whoever has it read out (`ScreenTopBar` `oneLine`, 2026-12-25; before,
   "Chats", the name and the controls each had a line of their own on a phone). A wide window draws them apart, as every page.
2. **Conditions notice.** The place under the top bar is the shell's
   `notice` (CIRISConstitution#251, ruled 2026-12-19; registry draft 7, CC
   `csd/CSD.md` §5.2). A `notice_<kind>` is a standing state that the shell
   draws on every screen, outside every card; the kinds are `halt`, `stop`
   (an owner's stop), `call` (a ringing call) and `update`. What the ruling
   fixes, and this card takes as written:
   * A notice is present only while the answer it is drawn from says the
     state holds (L3). Its absence says nothing: a failed read draws no
     notice and no "all clear".
   * A control in a notice is an Action, bound by L5, L6 and L12.
   * A standing state is an answer and never context: it can begin while a
     screen is open. The shell reads it to draw the notice, and a card whose
     controls depend on it declares that read itself.
   * Resuming after an owner's stop is one step. The stop and its clearing
     sign no row, and a write that signs no row is confirmed only when it
     cannot be undone (L6); a clearing is undone by stopping again.

   `notice_stop` is built first (the ruling's order), so the frame does not
   ship the place empty. What each notice says and reads is CSD-146's, not this
   card's; it draws `notice_stop` under the destinations shell. Three
   things the ruling leaves open are §6.3, 13. The frame's model (§2.10)
   declares no notice: a notice is drawn outside every card.
3. **The device, when it isn't this one.** While the app is connected to another
   device, a line under the top bar names it on every page: "Connected to
   {name}" (`txt_shell_device`), by its name on the Devices page, else by its
   address. It opens Server Connection (CSD-084). It is a strip of its own, one
   thin line across the page (`ui/shell/OneDevice.kt` `DeviceInUse`), under an
   open chat's one line too, so the name, the call and the stop keep their
   places at 360 dp. On this device, and in a browser, nothing is drawn: the
   person knows where they are. A call's picture, which fills the page, has no
   strip; what one leaves to switch is asked first (CSD-084 §2.0).
4. **Destinations.** The five of §2.2, always in the same order, and after
   them, where an AI assistant is attached, its own item (§2.2, "The AI
   assistant has an item of its own"). On a
   `compact` window they are a bottom bar; on a `wide` window, a side rail
   (`window` is the registry's context key). Nothing else differs between the
   two, with one stated exception, kept from today's shell (§6.3, 7, decided):
   on `compact` the bar gives way to a chat's composer, so the keyboard does
   not cover the field (CIRISClient#186). The rail cannot be put away (the
   grid's `btn_rail_toggle` went with it, CIRISClient#547).
   Chats has the speech bubble, on the bar and on every row of a chat or a group; "a person with a plus" means adding
   somebody and nothing else. A row of Me or More has the sign of the card it begins with, the same as on the page behind it.
5. **My things is gone.** What was behind the avatar is under Me (what is
   about the person) or More (what is about this device and the system). §2.7
   places each row.

**Which way it reads.** Every page and every window over it is laid out the way of the language chosen in the app, from the
right in Arabic, Persian and Urdu, whatever the device is set to. Back, forward, Send and the sign of a closed part point
the other way there. A text without a letter of the page's script (a key, an address, a code, a line of a log, a message
in English) keeps its own order and stands on the page's side; a log and code in lines stay laid out from the left. The rule
is one place, `ui/primitives/ReadingDirection.kt`, and `client/tools/check_reading_direction.py` holds every page to it.

### 2.2 The five destinations

| Destination | Holds | Opens on |
|---|---|---|
| **Chats** | every conversation the person is in: people, groups, the household, community rooms, the agent, notes to self | one list, newest first, with what waits for the person above it (§2.5) |
| **People** | contacts; and groups (household, community, affiliation), each with **one** page that owns its members and its invitations | contacts and groups |
| **Files** | files across every circle | one list |
| **Me** | what is about the person: their ID, My devices, notifications, sign-in and lock, age and safety, privacy and consent, their data | those entries |
| **More** | what is about this device and the system: what is around the person, this device, the agent's configuration, rules, decisions, the record, help | seven rows (below) |

Each of the five is a `destination` of the registry's `shell_prefixes`, "a
top-level place of the shell that is not a circle" (registry draft 6, the
ruling on CIRISConstitution#278, item 4). `circle` stays the prefix of "a
circle drawn as a top-level place of the shell", which this shell has none
of; `tab` is "a tab of a top-level place" and `nav` "a row under a tab or a
top-level place".

The app opens on Chats. The agent's conversation and More's agent row are
drawn only where an agent is attached (the probed `ClientMode`, the registry's
`mode`).

**The AI assistant has an item of its own** (asked for on 2026-12-21: "With
AI installed an "AI assistant" or similar option should appear on the left").
Where an agent is attached, the bar and the rail draw **AI assistant** after
the five destinations and apart from them (on the rail, under a hairline), so
its arriving once the assistant answers moves none of them
(`destination_assistant`, §2.11). It opens the assistant's conversation
(CSD-010), the same act as its row on Chats, and it is the item marked while
that conversation is open; the top bar then names the conversation as its row
does, "Your AI assistant". It is a door, not a sixth destination: the
conversation stays placed in Chats (§2.7), `/state` reads `chats` on it, and
the plans still reach it from Chats (§2.11). That it stays a door, and does
not become a destination of its own, is decided (§6.3, 14). Its label is the
words of the Chats row's AI mark, "AI assistant" (`mobile.source_agent`), so
the item is marked as an AI by its name (§2.6, 3). With it the bar holds six
entries on a phone's width, and no label is ever cut (the client lead's
ruling, 0.7.0). The bar measures its labels with the device's own font and
each entry's real width. When every label fits whole in at most two lines at
a readable size, every label is drawn, all at one size: the largest from the
theme's label size down to 10 sp at which they all fit. When they do not all
fit, every entry shows its glyph and only the open entry shows its label:
that entry is given the width its label needs, and the others share the
rest. A label with a word wider than any entry can be takes a line of its
own under the glyphs. Never an ellipsis, never a word broken, never under
10 sp. Every entry keeps its name (its accessible name, and the text the
harness reads) and its tag whether or not its label is drawn, so a press
finds it either way. Checked at 320, 360, 393 and 402 dp, in each of the 29
languages, with six entries and five, on whatever font the machine has
(`BottomBarNarrowTest`). CIRISAgent run 50953197024 drew "AI assi…" at
320 dp, its stills "AI assist…" on an iPhone 17 Pro, and a fixed size cut
Bengali on Linux CI's fonts.

**Me also holds** who may act for the person (delegations), Billing, and the
app's and this device's preferences. These are the client lead's placements (§2.7, §2.8),
added to the owner's list in the table.

**More is seven rows, never one list.** It opens on Around you, the agent, this
device, rules, decisions, the record and help. Around you is first and on every
build (the owner, CIRISClient#757: "make it easier to find"): where the person is
and what is around them now is looked at often, and it is one page, so its row
opens it. The others are lists of their own, so the 32
map rows under More are never drawn flat: 1, 10, 13, 3, 3, 1 and 1 (§2.7). A
person who only chats never needs More: the stop is in the top bar, and
anything under More that needs their answer comes to Chats (§2.5).

**The person's word is "device".** The owner's ruling of 2026-12-14, from a
phone on which a person could not find or send logs: "why is it node instead
of device?", and "the local device is still called a node on the log screen
... my device has no link to logs". So what a person reads calls the thing
they hold **this device**, and their others **your devices**. "Node" is the
system's word: it is drawn only inside closed technical detail, and for a
machine that is not the person's own device (a server someone runs). Today
489 of the 6,391 English strings say "node" (CIRISClient#381 holds the
count and the check).

**This device is one page with two doors.** The row for this device under
Me, My devices, and More's "This device" row open the same page: whether
it is working, what it stores, its logs, and the technical detail closed
below them. Logs is one press from that page, and Help carries "Send logs",
which goes straight to Download and Share (CSD-029; CIRISClient#477: one
stream, Download always there).

The same page holds the switch that lets others reach this device directly
through the router (port mapping). The owner's ruling of 2026-12-14: it is
a setting, off by default, with one sentence saying what it opens and who
can then reach the device, and it is never a question in setup
(CIRISClient#369). The owner's ruling of 2026-12-23 replaces the last part: a
desktop's setup asks it once, as its last question, "Allow" or "Not now" with
nothing chosen beforehand; a desktop already set up is not asked, Android has
the switch alone, and an iPhone has neither (CSD-150 §2.0). The switch, its words and its states are CSD-150's; the
page draws it under its rows, and draws nothing where the device's node does
not serve the setting or the reader is not its owner.

**Depth is by picking.** A list of rows, then the picked thing's page, then,
closed inside it, its technical detail (#381). Adding, inviting and removing a
member happen on the group's page and nowhere else; a chat's details link to
that page (#383).

### 2.3 The circle is a label and a filter

1. **A label on the row.** Every row in a list that spans circles carries its
   circle as a `ScopePill`, with the group where the circle has more than one
   (the pill's `group` slot). The pill draws the scope of the surface the row
   opens, as the row's own read serves it: one of the registry's five
   circles, with its group. It does not draw another scope the item reports,
   such as the audience of a contact's grant, and it never draws a grouping
   of the client's own (registry draft 6, `ScopePill`).
2. **A filter over the list.** A fixed first filter, All, then one filter per
   circle, in `CohortScope`'s order and by the circle's name (`nav.circle.*`).
   A filter is local: picking one asks nothing new of the node and writes
   nothing. The filter's list is the client's own grouping (§6.3, 2), and it
   is never what a pill draws. A list of several circles is opened in no one
   circle: it reads no `circle` from the context, and a filter over it never
   stands for one (L6, draft 6). A write entered on the list is entered at
   `self` whatever filter is picked.
3. **The filter is never the statement.** With one circle picked, each row
   still carries its pill. A person who did not look at the filter row is told
   the same thing.
4. **Opening a thing is unchanged.** An opened chat, group page or file is in
   that thing's circle, as it is today.
5. **An empty filter says which filter.** "Nothing in Family yet" is not the
   sentence for an empty All, and neither is drawn for a read that failed
   (`csd:states` below).
6. **A circle with nothing in it is an honest zero (L3).** Local community
   has no hub and no row (§2.7), and stays as a filter. Picked on a node that
   does not serve it (no `communities.geographic` capability, CSD-102 §1), the
   list says so in one sentence, "Local community isn't available on this
   device yet.", from the node's own answer. On a node that serves it and holds
   nothing there, the list says "Nothing in Local community yet." Neither
   sentence is drawn when the read failed.
   The Chats list offers a circle in its filter only while a conversation can
   be in it, so it offers neither Local community nor Everyone today, and its
   room pill draws the circle without the group, because the row's title is
   the group's name (CSD-110 §6.1; proposed with CIRISClient#382, 2026-12-19, for the client lead to accept).

The registry and the client do not list the same circles. That is settled
(§6.3, 2): the pill draws the registry's, the filter is the client's. This
card writes "one per circle" for the filter and cites `CohortScope`; it does
not count them.

### 2.4 Who will see it, before the act

Wherever a person can write, send or share, the screen states who will be able
to see it **before** the act:

The rules below are CIRISConstitution's ruling on #278 (2026-12-13), held in
registry draft 6 as L6 (`a6405c2c`); the pin, draft 7, keeps it unchanged.

1. **On a row.** An act on a row is entered at the scope of that row's item
   (`entered_at: item`), on four conditions: every act that issues the write
   declares the row's `per:`; the row (an `ItemRow` with that `per:`) and its
   `ScopePill` are drawn wherever such an act is; the write sends nothing
   chosen or entered off the row (its `sends:` is empty); and no
   `DestinationPicker` places it. Where any of them fails, the act is entered
   on the list (item 3). What this costs, as the ruling states it:
   * An act on the wrong row goes to that row's room in one press. The pill
     is the only statement the person gets.
   * A reply typed on the list is confirmed, for a field at the top of the
     list and for a field drawn on each row, because a typed value belongs to
     the card and not to one row. The one-step path for typed content is the
     opened conversation.
   * A file added from a row is confirmed: the file is chosen off the row.
   * A write issued both on a row and off it is two writes. An Accept on a
     banner above the list is entered on the list.
   * The shell's own on-row acts do not move. Join or accept is a
     `membership:{stage}` attest at acceptance, `always`, so it meets a sheet
     wherever it is entered; decline is one step; approving a device is
     `identity:occurrence`, `always`, behind CSD-094's sheet; deny signs no
     row; withdrawing a contact is one step.

   That the pill draws the right scope, and that the write carries nothing
   from off its row, are this card's claim: no checker can see them (CSD.md
   §11, item 8).
2. **On a composer.** A composer says, in one sentence and before the send,
   who will see what is sent: the circle, and the group by name ("Everyone in
   Rivera household will see this."). The top bar's title is not that
   sentence.
3. **Off a row.** An act off every row (a new chat, adding a file, sharing
   something) is entered on the list, at `self`, and is confirmed exactly as
   its cell reads there: one step when its row is placed at `self` or the
   cell says one step, a sheet when its row widens or has no way back. A
   ConfirmSheet is never put in front of a write the rule leaves to one step,
   so a note to self takes one step.
   * **A pick places a row and decides nothing else.** A `DestinationPicker`
     chooses the scope a row is placed at, with its group. A pick never
     decides where a write is entered and is never the confirm; a pill on a
     picker's entry does not change that.
   * **A share or a forward is entered where the thing was chosen.** A
     destination picked or opened afterwards does not move it, so every share
     or forward into another room is confirmed, also when the client carries
     the thing into that room's composer first. Where the picker also offers
     `self`, or the place the thing was chosen, those placements take one
     step and the others a sheet, and the card that draws it declares two
     writes, because one boolean `confirm:` cannot say both.
   * **Opening a destination first is navigation.** A pick that opens a
     conversation signs nothing, and what is then typed there is entered on
     that conversation and takes one step.
   * **Starting a chat with a new person always meets a sheet.** Where the
     conversation exists, the pick opens it. Where it does not, the write that
     founds it is a `group:roster` attest and a `membership:{stage}` attest,
     both `always`, so it is confirmed whatever was picked. That sheet is
     where this section's "who will see it" is said. Whether the conversation
     exists is known only from a read that was answered (L3, L8).
   * **Adding a contact by code meets a sheet.** On 0.6 it signs, as the
     person, the rows that introduce their devices to the one who is added
     (CSD-005 §2.1), and removing the contact doesn't take back what was seen.
   * **Adding a file from Files** has two outcomes. Opened in the room, the
     add is entered on the room and takes one step. Started on the list, it
     is entered at `self`, whether a picker or a row names the room: one step
     into the person's own space, a sheet into any other.
4. **Widening is still confirmed.** L6 keeps its meaning: a write that
   widens, or has no way back, is sent only from a confirm, and every other
   write takes one step. A scope is a circle and its group, so a row placed
   in another group of the same circle widens.

### 2.5 Waiting for you

Anything that needs the person's answer is listed at the top of Chats, in a
section named Waiting for you above the list of conversations, **and** keeps its
permanent home (the client lead's decision of 2026-12-14, §6.3, 5: "Waiting for
you" above the list). CSD-110 draws it. Answering it in
either place is the same act on the same card.

| What waits | Card | Permanent home |
|---|---|---|
| an invitation to a household or a community | CSD-106 | People, on that group's page |
| a contact request | CSD-109 | People, with contacts |
| a device asking to join; a held change to your devices | CSD-094, CSD-095 | Me, under My devices |
| a ballot | CSD-070 | More, under decisions |
| a request from one of your devices | CSD-131 | More, under this device |
| a deferral sent to a person seated to answer it | CSD-041 | More, under decisions |
| an accord invocation this holder may answer | CSD-067 | More, under rules |

The first four are named in the decision. The last three follow from its rule
("anything that needs the person's answer") and are kept by the client lead
(2026-12-13): a deferral is an agent asking a named person, and must never be
buried.
The section is absent when nothing waits. A count beside it is drawn only when
every read it sums was answered (L4).

**Said on every page, and counted at its home** (Eric, 2026-12-26: "it needs to show up as a notification (we have a
notification system for deferrals etc...) in the app"). For two of these, a contact request (CSD-109 §2.2) and a decision asked
of the person (CSD-041), the shell draws a line under the notice's place, one at a time, requests first, with a way to put it
away; and a **count** on the destination that is their home, People and More, in the bar and in the rail, and in More beside
decisions and the card itself. Each count is one read's own list, never a sum over reads. The count of deferrals was kept
since the approvals' watch was built and drawn nowhere since the grid went. The line is not the notice of CSD-146, which is for
standing states. It is not drawn over a call's stage, nor on the page that shows the things themselves.

### 2.6 What the mission holds fixed

1. **Nothing is written before the person agrees.** Opening a destination,
   picking a filter and opening a row send nothing. A write is sent only from
   something the person answered (L12).
2. **Who signed it, who can see it and whether it stands are one level down,
   never removed.** The row says the plain thing; the receipt (CSD-006) and
   the closed technical section (#381) hold the rest, one pick away.
3. **An AI is marked as an AI in any list it appears in:** in Chats, in
   People, under My devices, in a group's members. A row is never left to
   read as a person because its owner is one (CSD-091 §1, CIRISClient#37).
4. **No list is ordered by a rule the screen cannot state.** Chats is newest
   first and each row shows its time. A list in another order names the rule
   above it. Nothing is ranked by a score the person is not shown.

### 2.7 Placement map

Every `Placement(...)` row and every My things row of `CirclesNav.kt` at
`0a0f94e6`, with where it goes. Totals: **Chats 4, People 8, Files 1, Me 11,
More 32, no row 2, removed 1**, of 59 rows. Three cards are drawn in two places
(CSD-022, CSD-065, CSD-066); each is counted once, at the place named first.
One page is newer than that commit and has its row here too: Notifications
(CSD-155), an entry of its own under Me, which makes Me 12.
Eight of these placements were not settled by the rules above. Seven are the
client lead's calls and one, Wallet, is Eric's ruling (both 2026-12-13); §2.8
lists them.

**Placed in a circle's tab today**

| Surface | Card | Today (tab: circles) | Moves to | Why, where it is not obvious |
|---|---|---|---|---|
| Files | CSD-007, CSD-107 | Files: Just me, Family, Communities | **Files** | |
| Interact | CSD-010 | Chats: Just me, agent only | **Chats** | the agent's conversation is a row, marked as an AI |
| Notes | CSD-008 | Chats: Just me | **Chats** | |
| Contacts | CSD-005, CSD-006, CSD-092, CSD-109 | People: every circle | **People**, contacts | one list, not one per circle (#382) |
| Users | CSD-043 | People: Communities | **More**, this device | it lists the sign-ins on this node, not the people in a circle (CSD-043 §1) |
| Moderation | CSD-065 | Safety: Local community, Communities, Everyone | **People**, the group's page; its Everyone form under **More**, rules | moderating a group is an act on that group, and one page owns it (#383); Everyone has no group page |
| ChildSafety | CSD-066 | Safety: every circle | **Me**, age and safety; its watchlist opt-in on the group's page (**People**) | the posture is about the person; the watchlist is turned on for one group, so the opt-in is on that group's page |
| Accord | CSD-067 | Safety: Everyone | **More**, rules | the halt authority is the system's |
| Constitutional | CSD-003 | Safety: Everyone | **More**, rules | stays beside Accord |
| LayerAgent | CSD-050 | Rules: Just me, agent only | no row | it reads nothing (CSD-050 §1), and a row that opens onto nothing breaks L9 in spirit |
| LayerFamily | CSD-100 (CSD-050, CSD-106) | Rules: Family | **People**, the household's page | the group's one page (#383) |
| LayerLocalCommunity | CSD-050 (CSD-106) | Rules: Local community | no row | nothing place-bound is served (CSD-102 §1); no row until a node serves one. The circle stays as a filter (§2.3, 6) |
| LayerGlobalCommunities | CSD-102 (CSD-050, CSD-106) | Rules: Communities | **People**, the community's page | the group's one page |
| LayerAffiliations | CSD-102 | Rules: Communities | **People**, the affiliation's page | the group's one page |
| LayerGlobalCommons | CSD-051 | Rules: Everyone | **More**, this device | what it opens is the node's transport settings (CSD-051 §1) |
| Trust | CSD-052 | Rules: every circle | **More**, this device | a fact about this install, the same in every circle (CSD-052 §1) |
| ManageConsent | CSD-053 | Rules: every circle | **Me**, privacy and consent | |
| Consent | CSD-054 | Rules: every circle, agent only | **Me**, privacy and consent | |
| Delegations | CSD-055 | Rules: every circle | **Me**, who may act for you | it is authority the person has handed out. On a 0.6 node the write cannot land until Persist 62.10 (CIRISClient#441, CIRISServer#995); CSD-055 is where that is said, and #441 asks it to |
| Billing | CSD-056 | Rules: Communities | **Me**, Billing | what a person pays is about the person |
| Wallet | CSD-057 (retired) | Rules: Communities | removed | removed (Eric, 2026-12-13). The row was in `CirclesNav.kt` at `0a0f94e6`; it, the screen and the card have since gone together (`numbers.tsv`). Not placed, and not under Me |
| HealthReputation | CSD-004, CSD-044 | Decisions: Local community, Communities, Everyone | **More**, decisions | |
| EnvironmentGraph | CSD-002 | Decisions: Local community | **More**, around you | the one place where the person's location is managed, and what is around them now (CIRISClient#757). It was under decisions until then |
| Commons | CSD-070 | Decisions: Everyone | **More**, decisions | a ballot also waits in Chats (§2.5). A row only on a device that serves its routes, the 0.5 line (CSD-070 §3) |
| Audit | CSD-071 | Record: every circle | **More**, the record | one list with the circle filter |
| HouseholdMembers | CSD-101 | People: Family | **People**, the household's page | |
| CommunityRoster | CSD-103 | People: Communities | **People**, the community's page | |
| AffiliationsRoster | CSD-103 (CSD-121) | People: Communities | **People**, the affiliation's page | |
| CommunityChats | CSD-110 | Chats: Communities | **Chats** | each room is a row; its invitations wait in Chats and live on the group's page |
| AffiliationsChats | CSD-110 | Chats: Communities | **Chats** | |

**Behind My things today**

| Surface | Card | Today (group) | Moves to | Why, where it is not obvious |
|---|---|---|---|---|
| IdentityManagement | CSD-037, CSD-094, CSD-095 | Devices & keys | **Me**, ID | the key roster (CSD-037) is the ID entry's; CSD-094's card and CSD-095's held changes are drawn on the page My devices opens on, CSD-133's (§2.11, "One card drawn on another card's page"), so approving a new device is under My devices (§2.5; §6.3, 12) |
| MyDevices | CSD-133 | Devices & keys | **Me**, My devices | My devices opens on this card's page, "Add a device" on it (§2.11; §6.3, 12) |
| Notifications | CSD-155 | none: a page added after the grid | **Me**, notifications | what CIRIS on this device may interrupt its person with is about the person. An entry only on a device that names `self:notifications` among its features (CSD-155 §2), never by a version |
| OwnedAgents | CSD-132 | Devices & keys | **Me**, My devices | an agent you own runs on a node you own; each row is marked as an AI |
| AgentSettings | CSD-022 | Devices & keys | **Me**, preferences; its agent half under **More**, the agent | language, place and sign out work on every build, and the agent's configuration does not (CSD-022 §1) |
| ClientInterface | CSD-026 | Devices & keys, agent only | **Me**, preferences | a preference of this device that never leaves it (CSD-026 §1); still drawn only where an agent is attached |
| Data | CSD-039 | Everything I shared | **Me**, your data | |
| Storage | CSD-040 | Everything I shared | **More**, this device | it counts what this node holds on disk (CSD-040 §1 calls its group wrong) |
| LLMSettings | CSD-021 | This agent | **More**, the agent | |
| Adapters | CSD-020 | This agent | **More**, the agent | |
| Services | CSD-016 | This agent | **More**, the agent | |
| Telemetry | CSD-030 | This agent | **More**, the agent | |
| Runtime | CSD-024 | This agent | **More**, the agent | |
| Sessions | CSD-011 | This agent | **More**, the agent | |
| Tickets | CSD-013 | This agent | **More**, the agent | |
| Scheduler | CSD-012 | This agent | **More**, the agent | |
| Tools | CSD-014 | This agent | **More**, the agent | |
| Skills | CSD-015 | This agent | **More**, the agent | |
| Nodes | CSD-035, CSD-131 | This node | **More**, this device | a node's request also waits in Chats (§2.5) |
| Transport | CSD-031 | This node | **More**, this device | |
| NetworkOps | CSD-036 | This node | **More**, this device | |
| Config | CSD-023 | This node | **More**, this device | |
| Logs | CSD-029 | This node | **More**, this device | |
| System | CSD-025 | This node | **More**, this device | |
| Memory | CSD-027 | This node | **More**, this device | |
| GraphMemory | CSD-028 | This node | **More**, this device | |
| NodeSelf | CSD-045 | This node | **More**, this device | |
| WiseAuthority | CSD-041 | Someone I trust, agent only | **More**, decisions | a deferral is a decision asked of a person; one that waits is also in Chats (§2.5) |
| Help | CSD-042 | Help | **More**, help | |

**Not placed today, and placed by this card.** A chat with a person (CSD-091,
`Screen.UserChat`) opens only from a contact row today. It is a row in Chats,
and still opens from the contact. A call (CSD-134) opens from its
conversation.

**Not in the map.** A card that says `flow_only: true` in its own
`csd:surface` has no row today and gets none here. It either opens from a
placed card and follows it (the Network tiles from CSD-051's hub, the trust
root from Accord), or it comes before the shell (startup, sign-in, first
run). Each such card's `entry:` names today's path and is rewritten when the
card it opens from moves.

A card with no screen yet (CSD-120 to CSD-126, CSD-135 to CSD-144) is placed
by its own card under §2.2 to §2.6. CSD-135 proposes the Files tab of each
circle, which is today's grid, and needs re-placing there.

### 2.8 Placements the rules did not settle

**Decided** by the client lead, 2026-12-13, as design calls under Eric's
decision of #385; Wallet is Eric's own ruling of the same day. Each is in the
map with its reason.

| Card | Decided | Reason |
|---|---|---|
| Moderation (CSD-065) | the group's page; the Everyone form under More, rules | moderating a group is an act on that group (#383: one page owns it) |
| The self hub (CSD-050, `LayerAgent`) | no row | it reads nothing; a row that opens onto nothing breaks L9 in spirit |
| The Local community hub (CSD-050) | no row until a node serves one; the circle stays as a filter | an honest zero (L3), said by the filter (§2.3, 6) |
| Delegations (CSD-055) | Me | it is authority the person has handed out |
| Billing (CSD-056) | Me | what a person pays is about the person. This card first recommended More, under the agent; that was overruled |
| Wallet (CSD-057) | removed, not placed | Eric, 2026-12-13: the wallet feature is removed; it was never fully enabled and held no funds. The card is retired and its code is gone (`numbers.tsv`) |
| Preferences (CSD-022, CSD-026) | the app's and this device's preferences under Me; CSD-022's agent half under More, the agent | one half works on every build and the other does not |
| CSD-066's per-group watchlist | an opt-in on the group's page; the posture stays under Me | the opt-in is for one group; the posture is about the person |

**Still open:**

1. **Whether CSD-022, CSD-065 and CSD-066 each become two cards.** Each is
   now drawn in two places, and a card names one surface. **Decides: the
   client lead**, in the PR that re-places each.
2. **CSD-055 does not yet say that its write cannot land on a 0.6 node.**
   CIRISClient#441 asks for it, as a `csd:code_gaps` entry or a "0.6: pending
   (CIRISServer)" line, until Persist 62.10 (CIRISServer#995). **Owner: the
   client lead**, in #441; not changed by this card.

### 2.9 Fields and states

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:shell_destination
    use: display-only
    type: "enum[chats,people,files,me,more]"
    example: "chats"
    renders: "the destination bar (compact) or rail (wide): Chats, People, Files, Me, More, always in that order, with the open one marked. The app opens on Chats. Drawn while a destination's list is read and when it could not be"
    tag: "destination_*"
  - ceg: x_private:shell_more_row
    use: display-only
    type: "enum[around,agent,device,rules,decisions,record,help]"
    example: "device"
    renders: "More's seven rows (§2.2): Around you, which opens its page, then the lists: the agent (only where an agent is attached), this device, rules, decisions, the record, help"
    tag: "nav_more_*"
  - ceg: x_private:shell_me_entry
    use: display-only
    type: string
    example: "devices"
    renders: "Me's entries (§2.11): ID, My devices, sign-in and lock, age and safety, privacy and consent, your data, who may act for you, Billing, preferences"
    tag: "nav_me_*"
```

**Every field is `x_private:`.** The registry names families of signed rows,
and a frame signs none. The `destination_` and `nav_` prefixes are the
registry's shell prefixes (`shell_prefixes`, draft 6), and the app draws the
tags (`ShellDestination.kt:81`, `:100-124`; §2.11 names the one it does not,
`nav_me_sign_in`). `state_frame_list` stays `proposed:`: the frame draws no
state of a list, the list's card does. What a row of a list draws (its circle,
its group, its time, the AI mark, the count beside Waiting for you) is the
list's card's: CSD-110 for Chats.

```yaml csd:states
populated: {tag: "proposed:state_frame_list", renders: "the open destination's list as its card draws it; the destinations and the stop around it"}
empty:     {tag: "proposed:state_frame_list", renders: "the list's own sentence for nothing, which its card draws only when every read behind the list answered with nothing (CSD-110 §2.1)"}
loading:   {tag: "proposed:state_frame_list", renders: "the frame, the destinations and the stop are drawn; the list shows progress and no sentence"}
error:     {tag: "proposed:state_frame_list", renders: "a line saying what could not be read from this device, from the list's card. The destinations and the stop stay. A list drawn from several reads, where one failed, shows the rows that were answered and a line naming what could not be read (CSD-110); it is never drawn as the whole list, and never as empty"}
```

### 2.10 The frame as a function of its inputs (CSD/5)

The three blocks below are the frame and nothing inside a list: the open
destination, the top bar with the stop, the bar or rail, More's seven rows, Me's
entries, and what the frame draws while the open destination's list is read
or could not be. `packaging/check_csd5.py` walks every state they allow and
checks the thirteen laws in each (`FSD/CSD5.md`); the same model is
`formal/csd5/CSD149.tla`.

**What the model says.**

* **The app opens on Chats.** `destination` starts at `chats`, whatever the
  build (`mode` decides only More's agent row).
* **The frame reads no `circle`.** A destination is opened in no one circle
  (L6, registry draft 6). The frame has no write, so it enters nothing
  anywhere; what is written from a list is the list's card's (§2.4).
* **The destinations and the stop are in every state**, the list's `pending`
  and `failed` included: neither has a `present:` guard.
* **A destination's list is its card's.** `list` stands for the reads of the
  card placed on the open destination (§2.7: CSD-110, CSD-005, CSD-007); the
  frame asks no route of its own (§3), so the read is `via: local`, and its
  routes are cited on that card. `ok` is every read of the list answered, and
  `failed` is any one that was not. It is taken over `destination` (L11):
  picking another destination drops the answer, so one destination's rows are
  never drawn under another's name. The list asks by itself when it opens; the
  model writes that as `load`, which is not a control.
* **Me and More read nothing at the frame.** Their rows are fixed; each opens
  its card, which reads what it reads. More's agent row is drawn only where an
  agent is attached (`mode = agent`).
* **The AI assistant's item is drawn only where an agent is attached**
  (`mode = agent`), in every destination, beside the five (§2.2). It opens the
  assistant's conversation, CSD-010's, so it leaves the frame like a row.
* **Opening a row and pressing the stop leave the frame.** The stop opens
  CSD-145's sheet, which is that card's; the frame follows nothing inside it.

**Two things the model cannot say.** The bar, the rail and More's and Me's rows
carry the registry's shell tags (`destination_<name>`, `nav_<name>`, §2.11),
which no instance derives: the grammar derives an instance's tag from its
primitive's prefix, and `destination` and `nav` are owned by the shell, not by
a primitive. So the model's derived tags (`opt_frame_destination.<name>`,
`btn_frame_more_<row>`, `btn_frame_open_entry.<entry>`) are the model's names
for those controls and are not what the Kotlin draws (§6.5, 8). And the
gate asks every CSD/5 card to name a Kotlin file it is tied to, and the file
that draws the frame (`DestinationsShell.kt`) draws the shell tags above, which
no instance derives, so naming it would make each a ratchet failure. `kotlin:` therefore names
`StopSheet.kt`, the sheet the frame's stop opens (CSD-145, which claims every
tag in it): none of its tags carries the surface word `frame`, so the tie
checks nothing yet (§6.5, 9). A file with a tag no card claims would not do:
naming a file makes each such tag a ratchet failure.

```yaml csd:inputs
# The frame reads no `circle` (L6, registry draft 6): a destination is opened in no one circle. `mode` decides More's
# agent row (the probed ClientMode, AGENTS.md).
context: [mode]
local:
  # The open destination. The app opens on Chats (§2.2); a press on the bar or the rail picks another.
  destination: {type: enum, values: [chats, people, files, me, more]}
reads:
  # The open destination's list as the card placed there answers it (§2.7: CSD-110 on Chats, CSD-005 on People,
  # CSD-007 on Files). The frame asks no route of its own (§3); this stands for that card's reads, which the card cites
  # and models, so it is `local`. `ok`: every read of the list answered; `failed`: one did not. Taken over the
  # destination (L11): picking another destination drops the answer.
  list:
    via: local
    of: [destination]
    carries:
      # the list has at least one row to draw
      any: {type: bool, facet: data}
defs:
  # A destination that opens on a list (Me and More open on fixed rows).
  listed: "destination in [chats, people, files]"
```

```yaml csd:view
flow: frame
# DestinationsShell.kt draws the frame, with the shell's tags, which no instance derives. StopSheet.kt is the sheet the
# frame's stop opens (CSD-145's); see "Two things the model cannot say" above.
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/shell/StopSheet.kt
instances:
  # The bar (compact) or the rail (wide): the five destinations in order, the open one marked. No `present:` guard: it
  # is drawn in every state, a list's pending and failed included.
  - {id: destination, primitive: Choice, var: destination, on_change: [{drop: [list]}]}
  # The top bar: it names the open destination, never one circle over a list that spans several (§2.1, 1).
  - {id: top_bar, primitive: CardShell}
  # The open destination's list, one block over its card's reads (the card draws one block per read inside it).
  - id: list
    primitive: StateBlock
    of: list
    present: listed
    states:
      idle:      "list = idle"
      loading:   "list = pending"
      error:     "list = failed"
      empty:     "list = ok and not list.any"
      populated: "list = ok and list.any"
```

```yaml csd:acts
acts:
  # The stop (CSD-145, `btn_stop_everything`): in the top bar of every destination, in every state, in one place. It
  # opens CSD-145's sheet, which is that card's. An observer's session has none where an assistant runs (CSD-145 §2.1):
  # what a session may do is no input of this model.
  - {id: stop, effect: [{leave: true}]}
  # The list asks by itself when its destination opens (the placed card's own read). Not a control.
  - {id: load, present: "listed and list = idle", effect: [{ask: list}]}
  # Me's entries (§2.11), one row each; an entry opens its card, or the list of its cards.
  - {id: open_entry, per: entry, present: "destination = me", effect: [{leave: true}]}
  # The AI assistant's item (§2.2, `destination_assistant`): after the five, in every destination, only where an agent
  # is attached. It opens the assistant's conversation (CSD-010), which is that card's.
  - {id: assistant, present: "mode = agent", effect: [{leave: true}]}
  # More's seven rows (§2.2). Around you opens its page (CSD-002); the others are a list each. The agent's row only where
  # an agent is attached.
  - {id: more_around, present: "destination = more", effect: [{leave: true}]}
  - {id: more_agent, present: "destination = more and mode = agent", effect: [{leave: true}]}
  - {id: more_device, present: "destination = more", effect: [{leave: true}]}
  - {id: more_rules, present: "destination = more", effect: [{leave: true}]}
  - {id: more_decisions, present: "destination = more", effect: [{leave: true}]}
  - {id: more_record, present: "destination = more", effect: [{leave: true}]}
  - {id: more_help, present: "destination = more", effect: [{leave: true}]}
```

### 2.11 How a person reaches each placed card (the shell's navigation)

This is the data `testing/gate/nav_map.py` reads for the shell
(`nav_map.hops_for`): §2.7's "Moves to" column, and the tags below. The frame
draws its tags in every app since CIRISClient#547 (`ui/shell/DestinationsShell.kt`,
CIRISClient#543), and the table's last column says which: **drawn**, or
**proposed** for a tag nothing draws yet (a plan through one is a prediction).
It is the only plan: the old grid, and its plan derived from `CirclesNav.kt`,
were deleted in phase 2 of CIRISClient#547.

**The rule.** A person reaches a placed card by pressing, in order:

1. the destination, unless the app already stands on that destination's first
   page (the app opens on Chats, so a task that starts in Chats presses none);
2. on Chats, People and Files, nothing more: the destination opens on its
   card's list (CSD-110, CSD-005, CSD-007). A conversation is a row of the
   Chats list, opened by CSD-110's own act, and a group's page is a group's
   row on People (below);
3. on Me and More, the entry or row that holds the card. An entry or row that
   holds one card opens it; one that holds several lists them, and the card's
   row there is tagged `nav_epistemic_<surface id>` (`NavTags.navTag`). An agent-only card is not listed without an agent,
   and Commons only on a device that serves its routes (§2.7).

The same on `compact` and `wide` (§2.1, 3).

| Place | Tag | Named in §2.7 as | Drawn |
|---|---|---|---|
| Chats | `destination_chats` | **Chats** | drawn |
| People | `destination_people` | **People** | drawn |
| Files | `destination_files` | **Files** | drawn |
| Me | `destination_me` | **Me** | drawn |
| More | `destination_more` | **More** | drawn |
| Bar and rail: the AI assistant | `destination_assistant` | Interact (CSD-010), the item after the five, only where an AI assistant is attached; a door to the conversation §2.7 places in Chats | drawn |
| More: around you | `nav_more_around` | around you | drawn |
| More: the agent | `nav_more_agent` | the agent | drawn |
| More: this device | `nav_more_device` | this device | drawn |
| More: rules | `nav_more_rules` | rules | drawn |
| More: decisions | `nav_more_decisions` | decisions | drawn |
| More: the record | `nav_more_record` | the record | drawn |
| More: help | `nav_more_help` | help | drawn |
| Me: ID | `nav_me_id` | ID | drawn |
| Me: My devices | `nav_me_devices` | My devices | drawn |
| Me: notifications | `nav_me_notifications` | notifications | drawn |
| Me: sign-in and lock | `nav_me_sign_in` | sign-in and lock | proposed |
| Me: age and safety | `nav_me_safety` | age and safety | drawn |
| Me: privacy and consent | `nav_me_privacy` | "Privacy" (`mobile.chat_reason_privacy`); its page begins with Blocked people (CSD-152 §2.2) | drawn |
| Me: your data | `nav_me_data` | your data | drawn |
| Me: who may act for you | `nav_me_delegations` | who may act for you | drawn |
| Me: Billing | `nav_me_billing` | Billing | drawn |
| Me: preferences | `nav_me_preferences` | preferences | drawn |
| People: a group's page | `row_contacts_group.<group>` | the group's page; the household's page; the community's page; the affiliation's page | drawn |
| Chats: a conversation | `row_community_chats_room.<room>` | a row of CSD-110's list | drawn |
| Chats: notes to self | `btn_community_chats_open_note.<room>` | Notes (CSD-008), its row of CSD-110's list | drawn |
| Chats: the AI assistant | `btn_community_chats_open_agent` | Interact (CSD-010), its row of CSD-110's list | drawn |

Notes to self and the AI assistant's conversation have a row each of their own
on the same list, opened by its own act (CSD-110 §2.0): a plan names that act,
not a conversation's row. A tag with `<room>` in it is the one row of that kind
on the list; a runner presses the one it finds. A conversation's row on Chats
is CSD-110's, and its list draws it (CIRISClient#382), with the act that opens it on the row
(`btn_community_chats_open_pair.<room>`, `btn_community_chats_open_room.<room>`).

A group's row on People is CSD-005's, and CSD-005's model draws it (§6.3, 10,
decided): the tag is the one its `ItemRow` derives, and the app draws it
(CIRISClient#383). A group's row opens that group's page (CSD-103, which takes the group as
its input; §6.3, 11, decided), and the page draws that one group: its members
and invitations, and under them the group itself, CSD-102's rule, roles,
moderators, held change, Moderation (CSD-065) and Leave (CIRISClient#547; §2.7,
"the group's one page"). The page draws its group from the group's own read,
and the group stands in the page's route. A household's row is not
drawn: `GET /v1/communities` lists no household and a 0.6 node founds none
(CSD-103 gap `households-on-this-page`).

**My devices opens on the device list** (the client lead, 2026-12-18, §6.3,
12). My devices is the one entry that holds several cards and does not list
them: it opens on CSD-133's page, the person's devices. "Add a device" is on
that page and is CSD-094's act, so it opens the window there and then, and the
requests a new device makes, with their Approve, are drawn on the same page,
above the list; CSD-095's held changes to your devices are drawn under them
(§2.5's "Me, under My devices"). The AI assistants you own (CSD-132) are a
row on that page: its last, under the list of devices (the client lead,
2026-12-19; §6.3, 12). It leads to another list and nothing on it waits for an
answer, so it is never above a request that does. The key roster (CSD-037) is the ID entry's. Approving a new
device is then Me, My devices, Add a device, the request's Approve, and
Approve on the sheet: five steps, two of them navigation, one press fewer than
a list of three cards. Built (CIRISClient#544): the page draws both cards
there.

The two tables below say it in the form the host's shell part reads
(`testing/gate/nav_map.py`, with §2.7 and the table of tags above). A card in
the first is reached where it is drawn, not on its own screen: a plan that
names the card (`nav_map --screen CSD-094`) lands on the page it is drawn on.
An entry in the second does not list the cards it holds: it opens on one
card's page, and each other card it holds is a row on that page, reached by
its own row's tag (`nav_epistemic_<surface id>`). Neither table holds
a tag, so the table of tags above reads neither row.

**One card drawn on another card's page.**

| Card | Its own screen | Drawn on the page of |
|---|---|---|
| CSD-094 | IdentityManagement | MyDevices |
| CSD-095 | IdentityManagement | MyDevices |

**An entry that opens on one card's page.**

| Entry | Opens on | The other cards it holds |
|---|---|---|
| Me: My devices | MyDevices | a row each on that page, its last (OwnedAgents) |

**An entry whose page is always opened.**

| Entry | What the page draws besides its rows | Its card |
|---|---|---|
| Me: privacy | who is blocked, above the rows, so the page is opened also where it holds one row | CSD-152 |

## 3. Contracts (who)

The shell calls no route of its own. Each list's reads are the cards' in
§2.7, and are cited there, not here.

| What the shell needs | Where it comes from | State |
|---|---|---|
| whether an agent is attached | the probed `ClientMode` (the one source, AGENTS.md) | exists |
| the window | `LocalLayoutBand` | exists, as three bands and not the registry's two (§6.1) |
| a destination's rows | the cards placed there (§2.7) | per card |
| a row's circle and group | that row's own read | per card. A read that does not carry its circle cannot be listed under All, and its card says so |
| a time on every Chats row | that row's own read | per card |
| what waits for the person | each kind's own read (§2.5) | per card. No one read serves all of them, and none is asked for here |
| an unread marker | nothing | the registry has the parts (a `Chip` on the row, an option of the filter); no node serves the read, so nothing is drawn (§6.3, 3; CIRISServer#1028) |
| a standing state for a notice (a halt, an owner's stop, a ringing call, an update) | each kind's own read | CSD-146's (§2.1, 2). A failed read draws no notice |

## 4. Flow (how)

Unwritten at `envisioned`. The flows are #385's four acceptance tasks, each
done by a new person without a help page, on a real node, on at least one
phone and one desktop: finish setup, add a second device, find a chat with a
person, add someone to a group. A recorded "before" of the four on today's
app comes first (#385, 2026-12-13; CIRISHarness#4 and #38 compare two
builds).

## 5. QA plan

Unsigned. `commonTest` holds the map (`ShellPlacementTest`: every surface
reached from one destination, a flow, or said to have no row), and, still to
be written, that
no row of a list of several circles is drawn without its pill. The flows hold
§2.4 as ruled on #278: an act on a row is not drawn without its row's pill; an
act off every row is entered at `self` and confirmed as its cell reads there,
so a note to self and an add by code take one step and a share into a room
meets a sheet; a pick is never the confirm; and starting a chat with a new
person always meets a sheet. Evidence from today's grid does not count for
this card.

**The CSD/5 model (§2.10).** `check_csd5.py` reaches **34 states** and finds no
law broken; TLC on `formal/csd5/CSD149.tla` must reach the same count. It is
small because the frame is: one destination, one stand-in read for the open
list, and rows that leave. The model's state count is the checker's; it was not
observed on a node or in an app.

**The shell's plans (§2.11).** `ciris-harness plan <journey> --mode node`
prints, for the journeys that cross the shell, the presses §2.11 predicts and
each card's own acts. `docs/ux-baseline/predicted.md` set them beside the old
grid's plans for the A/B of #385, which is history now that the grid is gone.

**Not tested here.** The stop (CSD-145). The conditions notice (CSD-146). What
each list reads (the cards in §2.7).

## 6. Delta: card vs code vs registry

### 6.1 What the code does today

* **One shell** (CIRISClient#543, #547). On every platform `DestinationsShell.kt`
  draws this card's frame around today's screens, placed by `destinationOf`
  (`ShellDestination.kt`): the five destinations, the AI assistant's item where
  one is attached, the stop, the notice under it (CSD-146), Me's entries and
  More's rows, opening on Chats. Phase 2 of #547 deleted the grid it replaced
  (`CirclesNav.kt`'s circles, tabs and instruments, `CirclesShell.kt`, My
  things, the rail toggle) and the test-mode `CIRIS_VARIANT_SHELL` that drew
  it. What the grid's own tests held that is still true is held against the
  shell (`ShellPlacementTest`).
* **The top bar names the opened thing** (§2.1, 1; CIRISClient#544). On a
  destination's first page it names the destination; on an entry's list or a
  card it names that entry or card, and the header under it keeps the back
  arrow and no second title. A screen that publishes its own title (a chat's
  name) still draws it in the header.
* **Lists.** Chats is CSD-110's one list (#382), People CSD-005's contacts and
  groups, and a group's row opens that group's page (CSD-103), which carries
  the group itself (CSD-102's detail, with Moderation and Leave) (#383). Files
  opens on the person's own files, with a row of choices for the household's
  and the community rooms' files (gap `files-one-list`). What
  each list does not yet do (newest first, a pill on every row, Waiting for
  you) is declared on its card, or below.
* **The window.** `LocalLayoutBand` has two thresholds, so three bands
  (two-column rows at 560, the rail at 900); the grid's third, where its tabs
  stopped scrolling, went with it. The rail cannot be put away.
* **Sign-out and the version** (CIRISClient#547). `btn_logout` on Me › ID
  (CSD-037) and Me › preferences (CSD-022) opens `sheet_sign_out`, the same
  three facts, before anything is signed out. The app's version is on More ›
  this device, `txt_app_version`.
* **Not reached in this shell** (CIRISClient#547; each is declared, not
  silent). The household's page (CSD-100, CSD-101): `GET /v1/communities`
  lists no household and a 0.6 node founds none, so no row of People opens it
  (CSD-103 gap `households-on-this-page`); the grid reached it, for the retired
  0.5 mesh, and went. Moderation's Everyone form, which §2.7 places under More,
  rules: not served yet (CIRISServer#1035), and More's rules row does not hold
  it (gap `shell-moderation-everyone` below; §2.8, open question 1).
  Moderation is reached from a group's page and from a message in a chat. The
  self hub and the Local community hub have no row by §2.8's decision. The
  community and affiliation hubs (CSD-102) and the affiliations' own rooms
  list are reached by no press either: the group's one page and the one Chats
  list hold what they held (§2.7).

```yaml csd:code_gaps
- id: shell-waiting-for-you
  card: 'what needs the person''s answer is listed at the top of Chats under Waiting for you, and keeps its home'
  code: 'the section at the top of Chats is not built. The shell says contact requests and decisions in one line on every page and counts them on People and More (section 2.5); the other kinds are drawn only on their own cards. The old grid''s count of CSD-095 roster changes waiting for this device (the badge on My things'' Devices & keys) went with the grid (CIRISClient#547) and is not drawn until this section is built'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/nav/*.kt
  open_until: 'waiting_for_you'
  blocked_on: 'CIRISClient#385'
- id: files-one-list
  card: 'Files is one list of files across every circle, each row with its circle (section 2.2, 2.7)'
  code: 'Files opens on the self cohort (Screen.Files()), and a row of choices above it opens the household''s and the community rooms'' files as separate lists (FilesCohortSwitch, opt_files_cohort.<cohort>), each choice drawn once its read says the person has that circle: the interim the grid''s Files tabs left when it was deleted (CIRISClient#547)'
  issue: 'CIRISClient#734'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 'ai\.ciris\.mobile\.shared\.ui\.screens\.files\.FilesCohortSwitch\('
- id: shell-moderation-everyone
  card: 'Moderation''s Everyone form is under More, rules (section 2.7); its group form is on the group''s page'
  code: 'More''s rules row holds Accord and Constitutional only, so Moderation is reached from a group''s page and from a message in a chat, never in its Everyone form; the node does not serve that form yet'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ShellDestination.kt
  open_while: 'listOf\(NavSurface\.Accord, NavSurface\.Constitutional\)'
  blocked_on: 'CIRISServer#1035'
```

**Not checked against the code, and so not declared:** whether every list
today marks an AI as an AI, and whether today's composers say who will see a
message. Both are claims about screens this card does not own. The cards that
own those lists declare them when they are re-placed.

**Why `day_one: true` on a card with no code.** `CSD.md` does not define the
marker. `FSD/CSD5.md` §5.1 does: a card that is on the day-one screen. Every
day-one screen is drawn inside the shell, so it fits. The marker asks nothing
of the code. It holds a gap's `blocked_on` to a tracked item, and prints this
card's gaps on the gate's day-one line, where they are the distance between
this card and what a new person meets today.

### 6.2 What the ruling makes possible (CSD/5)

Until 2026-12-13 a CSD/5 model of this card had nothing to stand on:
`context.circle` is one circle, fixed for a run, and Chats, People, Files and
the record list rows of several circles. CIRISConstitution ruled #278 without
adding a value for that. `mixed` is refused, and registry draft 6 (at
`a6405c2c`) says what such a list is instead: a surface opened in no one
circle, which reads no `circle`; a write entered on it says `entered_at:
self`; a write drawn on a row whose pill draws its item's scope says
`entered_at: item`; and the five places are `destination` prefixes.

So **a CSD/5 model of the shell is unblocked**, and `check_csd5.py` holds what
draft 6 adds: `entered_at: item` with its conditions, no pick as `entered_at`,
a pick of a circle read with its group, and five of the six breaks CC lists
(CC `csd/CSD.md` 6.2) planted in its self-test. The sixth, `opened_as_entry`,
is the card's claim: no checker can tell a share or a forward (CSD.md §11,
item 8). **The frame's blocks are §2.10** (2026-12-14), written once the client
lead decided which card owns each merged list (§6.3, 5): the lists' reads are
their cards', so the frame models none of them, and the Chats list's model is
CSD-110's. The registry is vendored byte for byte and is not edited here.

### 6.3 Open questions

1. **CIRISConstitution#278: ruled 2026-12-13**, registry draft 6 at
   `a6405c2c` (CIRISConstitution#278, comment 7683788471). Proposal 1
   (`context.circle: mixed`) is refused: the list reads no `circle` and a
   write entered on it is entered at `self`. Proposal 2 (a row's circle as the
   entry scope) is taken on conditions. Proposal 3 (a picker or a confirm) is
   changed: a pick places a row and is never the confirm. Proposal 4 (a top
   level in `shell_prefixes`) is taken as `destination`. §2.2, §2.3 and §2.4
   follow it. Closed.
2. **Which list of circles: answered** (the ruling on #278). The pill draws a
   scope that a read serves: one of the registry's five, with its group. The
   filter's list (the fold of community and affiliations, and Local
   community) is the client's own grouping. It is the client's to draw as a
   filter, and it is never what a pill draws. The filter's own list stays the
   client lead's.
3. **An unread marker and an unread filter: ruled** (CIRISConstitution#281,
   2026-12-19). The registry already carries both, with no new slot, state
   or draft: the marker is a `Chip` on the row, from a declared bool of the
   list read's answer (a count may be a `Metric` under a `shown:` guard,
   L4), and "Unread" is one more option of the list's filter `Choice`, a
   local. How far a person has read is a read of that person's own node,
   never a local and never this device's memory, and it is the reader's
   own: nothing draws one person's read position to another. No node serves
   it yet, so CSD-110 declares neither and says so (its §2.0), and adds both
   when the read exists. **Waits on: CIRISServer#1028** (item 2, the
   watermark). Closed for the registry.
4. **A list drawn from several reads: answered** (the ruling on #278). No
   registry change. `StateBlock` is "One block per read, so one surface may
   hold several", and L4 holds a number to its read. A count summed over
   reads is drawn only when every read was answered, which §2.5 already says.
   `csd:states` above says what this card draws when one read failed.
5. **Which card owns each merged list: decided** (the client lead,
   2026-12-14, as recommended). **CSD-110 is the Chats list**: every
   conversation the person is in, newest first, "Waiting for you" above it, a
   circle filter, a ScopePill on each row. **CSD-005 is the People list**:
   contacts, and groups. **CSD-103 is the one page every kind of group uses**
   for its members and invitations (CIRISClient#383); CSD-100, CSD-101 and
   CSD-102 cite it rather than each owning a member list. Files stays CSD-007,
   opened in no one circle. This card owns only the frame: the five
   destinations, the top bar with the stop, what is drawn when a destination's
   reads fail, and the rule of §2.4.
6. **The AI mark's source: answered** (the ruling on #278). A row's AI mark
   cites CC 3.4.14 (R1 and R2), the section L10 already cites. L10 covers
   Media only, so no law of the registry covers a row's mark today. A law for
   it would be a registry ask of its own, to CIRISConstitution; it is not
   filed.
7. **Two things today's shell does that the decision does not mention.** On
   `compact` the bar gives way to a chat's composer (CIRISClient#186, so the
   keyboard does not cover the field), and on `wide` the rail can be put away.
   **Decided** (the client lead, 2026-12-14, as recommended): the first is
   kept, as a stated exception to "nothing else differs" (§2.1, 3); the second
   is dropped (done with the grid, CIRISClient#547).
8. **CSD-146's number: landed** (2026-12-19). The card is
   `FSD/CSD/CSD-146-notice.md`, so `numbers.tsv` no longer reserves 146.
9. **What §2.8 leaves open:** whether three cards split, and CSD-055's
   0.6 line. **Decides: the client lead.** The eight placements themselves
   are decided (§2.8).
10. **The group rows on People: decided** (the client lead, 2026-12-18, as
    recommended). People opens on contacts and groups (§2.2), and a group's row
    opens its page. CSD-005 draws a "Groups" section above the contacts, one
    row per group, from `GET /v1/communities`,
    each an `ItemRow` that leaves for CSD-103 (CSD-005 §2, its model's `groups`
    part). §2.11's row tag is the one that `ItemRow` derives, and it is drawn
    (CIRISClient#383).
11. **One page per group: decided** (the client lead, 2026-12-18, as
    recommended). CSD-103 takes the group as its input and draws that one group
    (`GET /v1/communities/{community_id}`): its members, its invitations, add,
    invite and remove (CSD-103 §1 and its model). It is reached from the
    group's row on People and from a chat's details, which is how a group of
    two reaches it (CIRISClient#523). Built as decided, but for the door from a
    chat's details (CSD-103 gap `chat-details-open-no-group-page`).
12. **My devices as one page: decided** (the client lead, 2026-12-18, as
    recommended). My devices opens on CSD-133's list with "Add a device" on
    it, as the brief's Task 2 says, which takes one press off approving a new
    device (§2.11, "My devices opens on the device list"; planned at five
    steps, two of them navigation). Built (CIRISClient#544, CSD-133). The entry is called "My devices", the words
    the app ships (`nav.surface.my_devices`, in 29 locales; the client lead,
    2026-12-19); this card said "Your devices" before. **Where the AI assistants
    row sits on that page: decided** (the client lead, 2026-12-19). It is the
    page's last row, under the list of devices. The frame drew it above the
    page's content, above a request that waits; the page draws it now.

13. **What the ruling on the notice leaves open** (CIRISConstitution#251,
    2026-12-19: "not stated in draft 7"). Each stays open here and in
    CSD-146, and nothing in this card guesses at it:
    * the order when several notices hold;
    * whether a person may put a notice away, and whether it returns;
    * what an operating-system notification or a lock screen may carry.

    **Decides: CIRISConstitution** (CIRISConstitution#251 stays open for
    them). Until it does, the frame builds the place for `notice_stop`
    alone and so that it needs none of the three: one notice has no order,
    it is given no control that puts it away, and it sends no
    operating-system notification.

14. **The AI assistant on the left: decided** (asked for on 2026-12-21:
    "With AI installed an "AI assistant" or similar option should appear on
    the left"). Where an AI assistant is attached, the bar and the rail draw
    its item after the five, and it opens the assistant's conversation (§2.2,
    "The AI assistant has an item of its own"; built in
    `DestinationsShell.kt`). **Not a sixth destination: decided** (the client
    lead, 2026-12-21). The item stays the door phase 1 draws: it opens the
    assistant's conversation, More keeps its agent row (the assistant's
    configuration, ten cards of §2.7), and the conversation's placement stays
    in Chats, so §2.7, the model's `destination`, the plans and `/state` do
    not change. Why: the A/B (`docs/ux-baseline/ab.md`, tasks 3 and 4 with
    an AI assistant) found the shell's gain with an assistant to be the one
    press saved out of the assistant's chat, and the item on the left keeps
    that press saved; a sixth destination would add none, while five
    destinations stay one bar on a phone. Closed.

### 6.4 What moves with the shell, and is not changed by this card

* **The cards that name a circle and a tab** in their title or their placement
  line (CSD-008 "in Just me › Chats", CSD-037 "My things › Devices & keys",
  CSD-101 "on Family › People", and the like). Each is re-placed in the PR
  that moves it (#382 says the same of its four).
* **The tests of the old tree and its strings: done** in phase 2 of
  CIRISClient#547. `CirclesNavTest` became `ShellPlacementTest`, and the
  strings only the grid drew (`nav.empty.*`, `nav.circle_rule.*`,
  `nav.circle_sub.*`, `nav.my_things`, `nav.rail_*`, three of
  `nav.instrument.*`) left all 29 bundles. `nav.tab.*` and the other
  `nav.instrument.*` stay: the destinations and More's rows are named with
  them.
* **The standard's own hop** (§6.5, 3).

### 6.5 What the standards could not say (follow-ups, not fixed here)

Writing this card met nine places where a standard had no form for it. None
is changed in this PR. Each names who would change it.

| # | What was awkward | Where | Who would change it |
|---|---|---|---|
| 1 | No block for a card that is a frame and not a screen: `csd:surface` needs a `Screen`, so §2's block is plain `yaml` and the checker reads nothing from it (as on CSD-145 and CSD-108) | `CSD.md` §2.0, `check_csd_v3.py` | CSD/3, in this repo |
| 2 | `csd:states` is four states of one read. A list drawn from several reads has no form for "one of them failed" | `CSD.md` §2.2; the registry's `StateBlock`, one per read | CSD/3, in this repo. The registry needs no change: one `StateBlock` per read, several on one surface (§6.3, 4) |
| 3 | The standard encoded the grid this card retires: a surface's hop was derived as circle, tab, row, and `csd:surface` was resolved through the nav map of `CirclesNav.kt` | `CSD.md` §2.0, `check_csd_v3.py`, `testing/gate/nav_map.py` | done 2026-12-21, in phase 2 of CIRISClient#547: the hop is derived from §2.7 and §2.11 of this card |
| 4 | The registry's circles and the client's are different lists, so "one per circle" cites two sources that disagree | `ui_primitives.json` `context.circle`; `CohortScope.kt` | nobody: ruled on #278 (§6.3, 2). The pill cites the registry's list and the filter the client's |
| 5 | CSD-146 was cited by three cards with no row in `numbers.tsv`, so the roster listed it as free | `FSD/CSD/numbers.tsv` | done 2026-12-19: a `reserved` row (§6.3, 8) |
| 6 | `csd:code_gaps` wants one pattern per mismatch. While the shell was not built, most of this card's gaps were one fact about one file | `check_csd_code_gaps.py` | CSD/3, in this repo, if a card-wide "not built" form is wanted |
| 7 | AGENTS.md says every card has `csd:surface`, `csd:shows` and `csd:states`; the checker asks only for `csd:stage` at `envisioned`, and `CSD.md` §1 asks for the mission and the families touched | AGENTS.md, `check_csd_v3.py` `REQUIRED_AT` | CSD/3, in this repo: the three do not agree |
| 8 | An instance's tag is derived from its primitive's prefix, and the shell's prefixes (`destination`, `nav`, `circle`, `tab`) are owned by no primitive. So the frame's bar and rows are a `Choice` and Actions whose derived tags are not the shell tags the Kotlin draws (§2.10) | the registry's `grammar` and `shell_prefixes` | CIRISConstitution (the registry): a way for an instance to take a shell prefix, or a primitive that owns one. Not filed |
| 9 | Every CSD/5 card must name a Kotlin file, and a card ahead of its code has none. This card's frame is drawn now, but with the shell's tags alone (row 8). `StopSheet.kt` is named so the gate has one, and it ties nothing (§2.10) | `check_csd5.py` `check_kotlin` | CSD/5, in this repo: a form for a modelled card with no code yet |
