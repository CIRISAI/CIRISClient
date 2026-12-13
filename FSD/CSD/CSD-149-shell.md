# CSD-149 — The shell (five places named for the task; the circle is a label and a filter)

**CSD**: CSD-149 · **Standard**: CSD/3 (`CSD.md`) · **Origin**: CIRISClient#385 (the shell is a grid), with #381, #382 and #383; Eric, 2026-12-10 and again 2026-12-13: option 1 of #385, the circle as a label; his bar: *"best in class usable, which means a simple UX implementing best practices"*
**Reads with**: CSD-145 (the stop, in this card's top bar), CSD-146 (the conditions notice under it: unassigned, drafted in PR #358), CSD-006 (the receipt, one level down), CSD-091, CSD-110, CSD-010 and CSD-008 (the conversations), CSD-005 (contacts), CSD-100 to CSD-103 and CSD-106 (groups, their members and invitations), CSD-007 (files)
**Placed**: this card is the frame every placed card is drawn in: the top bar, the five destinations, the filter row. **No screen of its own** (§2).
**Registry**: a CSD/5 model of this card is blocked on CIRISConstitution#278 (§6.2). It carries no `csd:inputs`, `csd:view` or `csd:acts`.
**Flow**: none. The shell this card describes is not built (§6.1); its flows are #385's four acceptance tasks (§4).

```yaml csd:stage
stage: envisioned
day_one: true
owner: CIRISClient
```

> **This card is ahead of its code on purpose.** The app today is the grid:
> pick a circle, then a tab, then a card (`CirclesNav.kt`). Nothing below is
> built. §6.1 says what the code does and declares each difference as a gap.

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
* Every card in §2.7 is reached from exactly one destination. A thing that
  waits for the person's answer has that one home and one more listing, under
  Waiting for you.
* An AI carries the AI mark in every list it appears in.
* Every list is in an order the screen states: by time, with the time on the
  row, or by a rule written above the list.
* `compact` and `wide` draw the same destinations, filters and rows.

## 2. Surface (what)

The shell is a frame, not a screen, so there is no `csd:surface` the checker
can resolve; the block below is plain `yaml` for that reason (CSD-145's
precedent).

```yaml
surface: null
placed: the frame of every destination (the top bar, the destination bar or rail, the filter row)
```

### 2.1 The frame

1. **Top bar.** It names the open destination, or the opened thing with its
   circle. It never names one circle over a list that spans several. The stop
   (CSD-145, `btn_stop_everything`) is at its end, in every destination, in the
   same place. This card adds nothing to the stop and changes nothing in it.
2. **Conditions notice.** Shown under the top bar when it has something to
   say, and absent otherwise. It is CSD-146's, which is not assigned yet (a
   draft is in PR #358). This card reserves the place and says nothing about
   its content.
3. **Destinations.** The five of §2.2, always in the same order. On a
   `compact` window they are a bottom bar; on a `wide` window, a side rail
   (`window` is the registry's context key). Nothing else differs between the
   two. One existing exception is open, not decided here: on `compact` the bar
   gives way to a chat's composer (CIRISClient#186; §6.3, 7).
4. **My things is gone.** What was behind the avatar is under Me (what is
   about the person) or More (what is about the node and the system). §2.7
   places each row.

### 2.2 The five destinations

| Destination | Holds | Opens on |
|---|---|---|
| **Chats** | every conversation the person is in: people, groups, the household, community rooms, the agent, notes to self | one list, newest first, with what waits for the person above it (§2.5) |
| **People** | contacts; and groups (household, community, affiliation), each with **one** page that owns its members and its invitations | contacts and groups |
| **Files** | files across every circle | one list |
| **Me** | what is about the person: their ID, Your devices, sign-in and lock, age and safety, privacy and consent, their data | those entries |
| **More** | what is about the node and the system: the node, the agent's configuration, rules, decisions, the record, help | those entries |

The app opens on Chats. The agent's conversation and More's agent entry are
drawn only where an agent is attached (the probed `ClientMode`, the registry's
`mode`).

**Depth is by picking.** A list of rows, then the picked thing's page, then,
closed inside it, its technical detail (#381). Adding, inviting and removing a
member happen on the group's page and nowhere else; a chat's details link to
that page (#383).

### 2.3 The circle is a label and a filter

1. **A label on the row.** Every row in a list that spans circles carries its
   circle as a `ScopePill`, with the group where the circle has more than one
   (the pill's `group` slot).
2. **A filter over the list.** A fixed first filter, All, then one filter per
   circle, in `CohortScope`'s order and by the circle's name (`nav.circle.*`).
   A filter is local: picking one asks nothing new of the node and writes
   nothing.
3. **The filter is never the statement.** With one circle picked, each row
   still carries its pill. A person who did not look at the filter row is told
   the same thing.
4. **Opening a thing is unchanged.** An opened chat, group page or file is in
   that thing's circle, as it is today.
5. **An empty filter says which filter.** "Nothing in Family yet" is not the
   sentence for an empty All, and neither is drawn for a read that failed
   (`csd:states` below).

The registry and the client do not list the same circles (§6.3, 2). This card
writes "one per circle" and cites `CohortScope`; it does not count them.

### 2.4 Who will see it, before the act

Wherever a person can write, send or share, the screen states who will be able
to see it **before** the act:

1. **On a row.** An act on a row acts in that row's circle, and the row's pill
   is beside it.
2. **On a composer.** A composer says, in one sentence and before the send,
   who will see what is sent: the circle, and the group by name ("Everyone in
   Rivera household will see this."). The top bar's title is not that
   sentence.
3. **Off a row.** An act that is not on a row (a new chat, adding a file,
   sharing something) either opens a `DestinationPicker` first, where each
   place says who is there, or is confirmed by a sheet that says it. It is
   never sent unconfirmed by default (CIRISConstitution#278, proposal 3).
4. **Widening is still confirmed.** L6 keeps its meaning: a write that
   widens, or has no way back, is sent only from a confirm, and every other
   write takes one step. What a write on a row of a mixed list is "entered
   on" is proposal 2 of #278, and is pending.

### 2.5 Waiting for you

Anything that needs the person's answer is listed at the top of Chats, under a
filter named Waiting for you, **and** keeps its permanent home. Answering it in
either place is the same act on the same card.

| What waits | Card | Permanent home |
|---|---|---|
| an invitation to a household or a community | CSD-106 | People, on that group's page |
| a contact request | CSD-109 | People, with contacts |
| a device asking to join; a held change to your devices | CSD-094, CSD-095 | Me, under Your devices |
| a ballot | CSD-070 | More, under decisions |
| a request from one of your nodes | CSD-131 | More, under the node |
| a deferral sent to a person seated to answer it | CSD-041 | More, under decisions |
| an accord invocation this holder may answer | CSD-067 | More, under rules |

The first four are named in the decision. The last three follow from its rule
("anything that needs the person's answer") and are this card's reading of it.
The filter is absent when nothing waits. A count beside it is drawn only when
every read it sums was answered (L4).

### 2.6 What the mission holds fixed

1. **Nothing is written before the person agrees.** Opening a destination,
   picking a filter and opening a row send nothing. A write is sent only from
   something the person answered (L12).
2. **Who signed it, who can see it and whether it stands are one level down,
   never removed.** The row says the plain thing; the receipt (CSD-006) and
   the closed technical section (#381) hold the rest, one pick away.
3. **An AI is marked as an AI in any list it appears in:** in Chats, in
   People, under Your devices, in a group's members. A row is never left to
   read as a person because its owner is one (CSD-091 §1, CIRISClient#37).
4. **No list is ordered by a rule the screen cannot state.** Chats is newest
   first and each row shows its time. A list in another order names the rule
   above it. Nothing is ranked by a score the person is not shown.

### 2.7 Placement map

Every `Placement(...)` row and every My things row of `CirclesNav.kt` at
`0a0f94e6`, with where it goes. "open" points at §2.8. Totals: **Chats 4,
People 7, Files 1, Me 7, More 32, open 8**, of 59 rows.

**Placed in a circle's tab today**

| Surface | Card | Today (tab: circles) | Moves to | Why, where it is not obvious |
|---|---|---|---|---|
| Files | CSD-007, CSD-107 | Files: Just me, Family, Communities | **Files** | |
| Interact | CSD-010 | Chats: Just me, agent only | **Chats** | the agent's conversation is a row, marked as an AI |
| Notes | CSD-008 | Chats: Just me | **Chats** | |
| Contacts | CSD-005, CSD-006, CSD-092, CSD-109 | People: every circle | **People**, contacts | one list, not one per circle (#382) |
| Users | CSD-043 | People: Communities | **More**, the node | it lists the sign-ins on this node, not the people in a circle (CSD-043 §1) |
| Moderation | CSD-065 | Safety: Local community, Communities, Everyone | open (1) | |
| ChildSafety | CSD-066 | Safety: every circle | **Me**, age and safety | the posture is about the person; its per-group watchlist is open (8) |
| Accord | CSD-067 | Safety: Everyone | **More**, rules | the halt authority is the system's |
| ProvisionAccordHolder | CSD-068 | Safety: Everyone | **More**, rules | stays beside Accord |
| Constitutional | CSD-003 | Safety: Everyone | **More**, rules | stays beside Accord |
| LayerAgent | CSD-050 | Rules: Just me, agent only | open (2) | |
| LayerFamily | CSD-100 (CSD-050, CSD-106) | Rules: Family | **People**, the household's page | the group's one page (#383) |
| LayerLocalCommunity | CSD-050 (CSD-106) | Rules: Local community | open (3) | |
| LayerGlobalCommunities | CSD-102 (CSD-050, CSD-106) | Rules: Communities | **People**, the community's page | the group's one page |
| LayerAffiliations | CSD-102 | Rules: Communities | **People**, the affiliation's page | the group's one page |
| LayerGlobalCommons | CSD-051 | Rules: Everyone | **More**, the node | what it opens is the node's transport settings (CSD-051 §1) |
| Trust | CSD-052 | Rules: every circle | **More**, the node | a fact about this install, the same in every circle (CSD-052 §1) |
| ManageConsent | CSD-053 | Rules: every circle | **Me**, privacy and consent | |
| Consent | CSD-054 | Rules: every circle | **Me**, privacy and consent | |
| Delegations | CSD-055 | Rules: every circle | open (4) | |
| Billing | CSD-056 | Rules: Communities | open (5) | |
| Wallet | CSD-057 | Rules: Communities | open (6) | |
| HealthReputation | CSD-004, CSD-044 | Decisions: Local community, Communities, Everyone | **More**, decisions | |
| EnvironmentGraph | CSD-002 | Decisions: Local community | **More**, decisions | |
| Commons | CSD-070 | Decisions: Everyone | **More**, decisions | a ballot also waits in Chats (§2.5) |
| Audit | CSD-071 | Record: every circle | **More**, the record | one list with the circle filter |
| HouseholdMembers | CSD-101 | People: Family | **People**, the household's page | |
| CommunityRoster | CSD-103 | People: Communities | **People**, the community's page | |
| AffiliationsRoster | CSD-103 (CSD-121) | People: Communities | **People**, the affiliation's page | |
| CommunityChats | CSD-110 | Chats: Communities | **Chats** | each room is a row; its invitations wait in Chats and live on the group's page |
| AffiliationsChats | CSD-110 | Chats: Communities | **Chats** | |

**Behind My things today**

| Surface | Card | Today (group) | Moves to | Why, where it is not obvious |
|---|---|---|---|---|
| IdentityManagement | CSD-037, CSD-094, CSD-095 | Devices & keys | **Me**, ID and Your devices | |
| MyDevices | CSD-133 | Devices & keys | **Me**, Your devices | |
| OwnedAgents | CSD-132 | Devices & keys | **Me**, Your devices | an agent you own runs on a node you own; each row is marked as an AI |
| AgentSettings | CSD-022 | Devices & keys | open (7) | |
| ClientInterface | CSD-026 | Devices & keys, agent only | open (7) | |
| Data | CSD-039 | Everything I shared | **Me**, your data | |
| Storage | CSD-040 | Everything I shared | **More**, the node | it counts what this node holds on disk (CSD-040 §1 calls its group wrong) |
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
| Nodes | CSD-035, CSD-131 | This node | **More**, the node | a node's request also waits in Chats (§2.5) |
| Transport | CSD-031 | This node | **More**, the node | |
| NetworkOps | CSD-036 | This node | **More**, the node | |
| Config | CSD-023 | This node | **More**, the node | |
| Logs | CSD-029 | This node | **More**, the node | |
| System | CSD-025 | This node | **More**, the node | |
| Memory | CSD-027 | This node | **More**, the node | |
| GraphMemory | CSD-028 | This node | **More**, the node | |
| NodeSelf | CSD-045 | This node | **More**, the node | |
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

### 2.8 Open placements

The rules above do not settle these. Each has a recommendation. The client
lead proposes and Eric decides (#385).

1. **Moderation (CSD-065).** It is about a group, and Safety is not a
   destination. *Recommended:* a group's moderator and the duty holder's acts
   go on that group's page (People); reporting is an act on the row being
   reported; for Everyone, which has no group page, More under rules, beside
   Accord.
2. **The self hub (CSD-050, `LayerAgent`).** It reads nothing: three sentences
   about rows no route serves (CSD-050 §1). *Recommended:* no row in the new
   shell. What it would list at this scope, the person's own devices, is
   under Me.
3. **The Local community hub (CSD-050, `LayerLocalCommunity`).** Nothing
   place-bound is served (CSD-102 §1). *Recommended:* no row until a node
   serves it. The Local community filter stays, and its empty sentence says it
   is not available yet.
4. **Delegations (CSD-055).** A rule by today's reading, and about the person
   by this card's. *Recommended:* Me, beside the ID, because it is who may
   act as this person. A grant that waits for approval is also in Chats.
5. **Billing (CSD-056).** It has no circle (CC 3.3.10 keeps it off the wire).
   *Recommended:* More, under the agent: it is what is left to spend on the
   agent.
6. **Wallet (CSD-057).** *Recommended:* Me, beside the ID: the wallet is the
   signing key seen from the money side (CSD-057 §1).
7. **This device's preferences (CSD-022, CSD-026).** Language, where the
   person is, sign out, and how this device draws the agent. Neither Me nor
   More names them. *Recommended:* Me, as part of sign-in and lock, for what
   works on every build; the agent's half of CSD-022 moves to More under the
   agent, so the card splits; CSD-026 goes with the agent's half, because it
   does nothing without one.
8. **CSD-066's per-group watchlist.** The card is placed in Me; its opt-in is
   about one group. *Recommended:* the opt-in is offered on that group's page
   to the person who holds the duty, and Me shows the posture and which
   groups have it on.

### 2.9 Fields and states

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:shell_destination
    use: display-only
    type: "enum[chats,people,files,me,more]"
    example: "chats"
    renders: "the destination bar (compact) or rail (wide): Chats, People, Files, Me, More, always in that order, with the open one marked. The app opens on Chats"
    tag: "proposed:destination_*"
  - ceg: x_private:circle_filter
    use: display-only
    type: string
    example: "all"
    renders: "the filter row over a list that spans circles: All first, then one per circle in `CohortScope`'s order, by the circle's name. A local choice: picking one sends nothing"
    tag: "proposed:opt_shell_filter.*"
  - ceg: x_private:row_circle
    use: display-only
    type: string
    example: "family"
    renders: "on every row of a list that spans circles: the row's circle as a ScopePill ('Family'), drawn whatever filter is picked"
    tag: "proposed:scope_shell_row.*"
  - ceg: x_private:row_group
    use: display-only
    type: string
    example: "Rivera household"
    renders: "the pill's group, where the circle has more than one: 'Family · Rivera household'. The group's name as the node serves it, never an id"
    tag: "proposed:scope_shell_row__group.*"
  - ceg: x_private:act_audience
    use: display-only
    type: string
    example: "family, Rivera household"
    renders: "on a composer, and before an act that is not on a row: one sentence saying who will be able to see it ('Everyone in Rivera household will see this.'), drawn before the send"
    tag: "proposed:scope_shell_audience"
  - ceg: x_private:row_is_ai
    use: display-only
    type: bool
    example: true
    renders: "the AI mark on a row that is an agent, in every list: Chats, People, Your devices, a group's members"
    tag: "proposed:chip_shell_ai.*"
  - ceg: x_private:row_time
    use: display-only
    type: timestamp
    example: "2026-12-13T09:41:00Z"
    renders: "on a row of a list ordered by time: the time it is ordered by ('09:41', 'Tuesday'), so the order is one the person can check"
    tag: "proposed:row_shell_item.*"
  - ceg: x_private:waiting_count
    use: display-only
    type: int
    example: 3
    renders: "beside Waiting for you: how many things wait for this person's answer. Drawn only when every read it sums was answered; otherwise no number, and a line naming what could not be read"
    tag: "proposed:opt_shell_filter__tally.waiting_for_you"
```

**Every field is `x_private:`.** The registry names families of signed rows,
and a frame signs none. A row's circle is its envelope's `cohort_scope` (CC
2.3.3), which is a field and not a family. The `destination_` prefix is a
placeholder: the registry's `shell_prefixes` has no top level but `circle`
(#278, proposal 4).

```yaml csd:states
populated: {tag: "proposed:state_shell_list", renders: "the open destination's rows, each with its circle; in Chats, what waits for the person first"}
empty:     {tag: "proposed:state_shell_list__empty", renders: "one sentence that names the filter: 'No conversations yet.' under All, 'Nothing in Family yet.' under Family. Only when every read behind the list answered with nothing"}
loading:   {tag: "proposed:state_shell_list__loading", renders: "the frame, the destinations and the stop are drawn; the list shows progress and no sentence"}
error:     {tag: "proposed:state_shell_list__error", renders: "'Couldn't read your conversations from this node.' The destinations and the stop stay. A list drawn from several reads, where one failed, shows the rows that were answered and a line naming what could not be read; it is never drawn as the whole list, and never as empty"}
```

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
| an unread marker | nothing | not in the registry, and no read serves it (§6.3, 3) |

## 4. Flow (how)

Unwritten at `envisioned`. The flows are #385's four acceptance tasks, each
done by a new person without a help page, on a real node, on at least one
phone and one desktop: finish setup, add a second device, find a chat with a
person, add someone to a group. A recorded "before" of the four on today's
app comes first (#385, 2026-12-13; CIRISHarness#4 and #38 compare two
builds).

## 5. QA plan

Unsigned. When the shell is built: `commonTest` holds the map (every surface
in exactly one destination, as `CirclesNavTest` holds today's tree), that no
row of a mixed list is drawn without its pill, and that an act off a row
cannot be sent without a picker or a confirm. Evidence from today's grid does
not count for this card.

**Not tested here.** The stop (CSD-145). The conditions notice (CSD-146). What
each list reads (the cards in §2.7).

## 6. Delta: card vs code vs registry

### 6.1 What the code does today

* **The grid.** `CirclesNav.kt` is the one nav tree, in its own words "five
  circles, seven tabs, six instruments". A `Placement` puts a surface in one
  tab for a set of circles; an `Instrument` lists surfaces behind the avatar
  (`btn_my_things`). `CirclesShell.kt` draws the circles as the bottom bar or
  the rail, the tabs as a strip above the content, and names the circle and
  its rule in the top bar.
* **The circle is said once, for the page.** The top bar's `shell_circle_name`
  and the rule line under it come from the circle the person walked through,
  not from the thing on the screen. No list spans circles, so no row carries
  one.
* **Conversations are split** (#382): the agent and notes under Just me,
  rooms under Communities, nothing under Family, and a chat with a person
  under no tab.
* **Members are managed by kind of group** (#383): `HouseholdMembers`,
  `CommunityRoster` and `AffiliationsRoster` are three cards.
* **The window.** `LocalLayoutBand` has three thresholds (two-column rows at
  560, tabs that stop scrolling at 700, the rail at 900), and the rail can be
  put away with `btn_rail_toggle`. The tab threshold goes with the tabs.
* **What already matches.** The stop is in the top bar of every circle and tab
  (CSD-145). The bar becomes a rail on a wide window.

```yaml csd:code_gaps
- id: shell-circle-first
  card: 'the first choice is one of five destinations named for the task; a circle is a filter over a list'
  code: 'the bottom bar and the rail draw one entry per circle (CirclesNav.circles), and a strip of tabs sits under the top bar'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/shell/CirclesShell.kt
  open_while: 'CirclesNav\.circleTag\(c\)'
  blocked_on: 'CIRISConstitution#278 (proposal 4); CIRISClient#385'
- id: shell-placed-by-circle-and-tab
  card: 'every card is reached from exactly one destination (the placement map)'
  code: 'a Placement binds a surface to one tab and a set of circles, so one card is listed in up to every circle'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/nav/CirclesNav.kt
  open_while: 'val tab: Tab,'
  blocked_on: 'CIRISClient#385'
- id: shell-my-things
  card: 'what is about the person is under Me and what is about the node and the system is under More; there is no My things'
  code: 'six instruments sit behind the avatar in the top bar'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/nav/CirclesNav.kt
  open_while: 'const val MY_THINGS_TAG = "btn_my_things"'
  blocked_on: 'CIRISClient#385'
- id: shell-one-chats-list
  card: 'Chats is one list of every conversation the person is in, newest first, and the app opens on it'
  code: 'conversations are placed per circle: the agent and notes in Just me, rooms in Communities, none in Family, and a chat with a person is in no tab'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/nav/CirclesNav.kt
  open_while: 'Placement\(NavSurface\.CommunityChats, Tab\.CHATS'
  blocked_on: 'CIRISClient#382; CIRISConstitution#278'
- id: shell-one-people-list
  card: 'People holds one list of contacts'
  code: 'Contacts is placed in the People tab of every circle'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/nav/CirclesNav.kt
  open_while: 'Placement\(NavSurface\.Contacts, Tab\.PEOPLE, ALL\)'
  blocked_on: 'CIRISClient#382'
- id: shell-one-page-per-group
  card: 'each group has one page that owns its members and its invitations'
  code: 'members are a card per kind of group (HouseholdMembers, CommunityRoster, AffiliationsRoster), beside the hub that holds the group itself'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/nav/CirclesNav.kt
  open_while: 'Placement\(NavSurface\.HouseholdMembers, Tab\.PEOPLE'
  blocked_on: 'CIRISClient#383'
- id: shell-circle-on-the-thing
  card: 'a row of a list that spans circles carries its circle, and a composer says who will see what is sent, before the send'
  code: 'the circle is named once, in the top bar, from the circle the person navigated through'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/shell/CirclesShell.kt
  open_while: '"shell_circle_name"'
  blocked_on: 'CIRISConstitution#278 (proposals 1 to 3)'
- id: shell-waiting-for-you
  card: 'what needs the person''s answer is listed at the top of Chats under Waiting for you, and keeps its home'
  code: 'each thing that waits is drawn only on its own card; the nav tree has no such filter'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/nav/*.kt
  open_until: 'waiting_for_you'
  blocked_on: 'CIRISClient#385'
```

**Not checked against the code, and so not declared:** whether every list
today marks an AI as an AI, and whether today's composers say who will see a
message. Both are claims about screens this card does not own. The cards that
own those lists declare them when they are re-placed.

### 6.2 Why this card is not modelled (CSD/5)

A CSD/5 card is a function of its context, and `context.circle` in the pinned
registry (`packaging/csd5/ui_primitives.json`) is one circle, fixed for a run.
Chats, People, Files and the record list rows of several circles, so no value
of `circle` is true of them, and L6 has no surface to compare a row's scope
with. CIRISConstitution#278 proposes the value (`mixed`), the per-row reading
of L6 and a top level for `shell_prefixes`. Until it is ruled, this card is
CSD/3 only and cites the registry as pinned. The registry is vendored byte for
byte and is not edited here.

### 6.3 Open questions

1. **CIRISConstitution#278**, proposals 1 to 4 (`context.circle: mixed`; a
   pill per row, with the row's circle as an act's `entered_at`; a picker or a
   confirm for an act off a row; a neutral top level in `shell_prefixes`).
   **Decides: CIRISConstitution.** Asked 2026-12-10 and again 2026-12-13; no
   answer. A refusal of 4 alone leaves the cards on `circle` and `tab`
   prefixes under this shell, which the client can live with. A refusal of 1
   to 3 leaves §2.3 and §2.4 as this card's rules with no model behind them.
2. **Which list of circles.** The filter is the client's (`CohortScope`); the
   registry's `context.circle` is the wire's. They differ: the client folds
   `community` and `affiliations` into one circle and has Local community,
   which has no registry value. Under `mixed`, which list a row's pill takes
   its value from is not said. **Decides: CIRISConstitution**, with #278; the
   filter's own list is the client lead's.
3. **An unread marker and an unread filter.** The registry has no slot or
   state for unread, and no read says how far a person has read. This card
   draws neither. **To ask of CIRISConstitution** (the registry) and of
   CIRISServer (the read); not filed yet.
4. **A list drawn from several reads.** The registry gives one `StateBlock`
   per read. A list that interleaves rows of several reads by time, where one
   read failed, has no state of its own; `csd:states` above says what this
   card draws. **Decides: CIRISConstitution**, with #278.
5. **Which card owns each merged list.** *Recommended:* CSD-110 becomes the
   Chats list, CSD-005 the People list, and CSD-103 the one page every kind of
   group uses, with CSD-100, CSD-101 and CSD-102 folded into it or citing it.
   **Decides: the client lead**, in #382 and #383.
6. **The AI mark's source.** CSD-091 cites CIRISClient#37, and L10 covers
   Media only. Which CC section a row's AI mark cites is not known here.
   **Decides: CIRISConstitution.**
7. **Two things today's shell does that the decision does not mention.** On
   `compact` the bar gives way to a chat's composer (CIRISClient#186, so the
   keyboard does not cover the field), and on `wide` the rail can be put away.
   *Recommended:* keep the first, as a stated exception to "nothing else
   differs"; drop the second. **Decides: the client lead.**
8. **CSD-146's number.** Three cards cite it, the card is in PR #358, and
   `numbers.tsv` has no row for it, so the roster lists 146 as free.
   **Decides: the client lead.**
9. **The open placements** of §2.8. **Decides: Eric.**

### 6.4 What moves with the shell, and is not changed by this card

* **The cards that name a circle and a tab** in their title or their placement
  line (CSD-008 "in Just me › Chats", CSD-037 "My things › Devices & keys",
  CSD-101 "on Family › People", and the like). Each is re-placed in the PR
  that moves it (#382 says the same of its four).
* **CSD/3 itself.** `CSD.md` §2.0 derives a surface's hop as circle, tab,
  row, and `check_csd_v3.py` resolves `csd:surface` through
  `testing/gate/nav_map.py`, which reads `CirclesNav.kt`. All three change
  with the tree.
* **The tests of today's tree** (`CirclesNavTest`: nothing orphaned, nothing
  placed twice) and the strings `nav.tab.*`, `nav.instrument.*`,
  `nav.empty.*` and `nav.circle_rule.*`.
