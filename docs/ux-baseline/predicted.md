# Predicted: the four tasks under the destinations shell

> **Arm B is the app, and arm A is gone.** The destinations shell became every app's in 0.6.16 (CIRISClient#547) and
> the only one when phase 2 deleted the grid of circles and tabs. This page is the record of the A/B: arm A's numbers
> cannot be planned or run again (its run specs are recordings in [runs/](runs/)), and `CIRIS_VARIANT_SHELL` below
> selects nothing now; the commands plan the one shell without it. The numbers below were taken before the switch.

## Measured in the A/B (CIRISClient#546)

Both arms on one build (client `6bf646da`, ciris-harness v0.14.0); runs, seconds, stills and pairing are in
[ab.md](ab.md). Each row gives the person's steps and how many of them are navigation, with the prediction from the
sections below in brackets.

| Task | Mode | Platforms | Pairs completed | Arm A, measured (predicted) | Arm B, measured (predicted) |
|---|---|---|---|---|---|
| 1 setup | device only | Linux, Android | 3 of 3 each | 9, 0 (10, 0) | 9, 0 (10, 0) |
| 2 add a device, the approving desktop | device only | Linux owner, Android phone | 1 of 7 (CIRISServer#1029) | 6, 3 (6, 3) | 5, 2 (5, 2) |
| 3 chat | device only | Linux; Android | 3 of 3; 3 of 4 | 3, 0 (3, 0) | 3, 0 (3, 0) |
| 3 chat | with an AI assistant | Linux | 3 of 3 | 4, 1 (4, 1) | 3, 0 (3, 0) |
| 4 group | device only | Linux; Android | 3 of 3; 3 of 3 | 6, 2 (6, 2) | 6, 1 (6, 2) |
| 4 group | with an AI assistant | Linux | 3 of 4 | 7, 3 (7, 3) | 6, 1 (6, 2) |

- Task 1: 9 is the engine's count of `new_id`'s plan, and 10 is the README's count of the recording. Both arms are
  9.
- Task 4, arm B: the planned rows count the group's row as a shell press. B's journey counts it as People's own act
  (`open_group`), so its navigation is 1. The person's steps are the same 6.
- Not measured: iOS, Windows, and Android with an AI assistant (#210).

The UX refactor's four acceptance tasks (CIRISClient#385) in two arms. Arm A is today's app, the grid of circles
and tabs. Arm B is the shell CSD-149 describes: five destinations, the app opening on Chats.

**Arm B's numbers are plans from cards, not runs, except where a row says measured.** The app draws the shell's frame
under the variant since CIRISClient#543 (CSD-149 is `building`), the Chats list since CIRISClient#382 and My devices
with adding a device on it since CIRISClient#544; tasks 2 and 3 have measured arm-B rows (below). The group's row a
person presses inside People is still `proposed` in CSD-149 §2.11. Every other number below for arm B is what the cards
predict a person does, read
from CSD-149 §2.11 (how a person reaches each card), CSD-110 (the Chats list) and the cards each task already walks.
Arm A is measured where [README.md](README.md) has a recording, and planned from the cards where it has none; each
row says which.

## How the plans are made

With the engine's journey planner (ciris-harness v0.13.0, `ciris_harness.journey`; the journeys' plans are the
same as v0.10.0's, step for step):

```
ciris-harness plan chat_with_person --mode node|agent [--window compact]
ciris-harness plan group_member_invited --mode node|agent [--window compact]
ciris-harness plan chat_with_person_destinations --mode node|agent [--window compact]
ciris-harness plan group_member_invited_destinations --mode node|agent [--window compact]
python3 -m testing.gate.nav_map --screen CSD-094 [--node]
python3 -m testing.gate.first_run dial plan testing/gate/dials/five_devices.yaml
```

Since phase 2 of CIRISClient#547 these plan the one shell; at the time of the A/B the first two planned the grid and
the rest needed `CIRIS_VARIANT_SHELL=destinations`, as the paragraph below says.

The environment variable `CIRIS_VARIANT_SHELL=destinations` (the harness's `ab_variant` form, exported on a B leg)
selects arm B. The engine passes no variant: this repository's `shell` part (`testing/gate/host_adapters.py`) reads
it and answers from CSD-149 through `nav_map`. A journey has one `path:`, so arm B's chat, which a person finds on the
Chats list and not through People, is its own journey, `chat_with_person_destinations`, with the same seed, end and
holds. On a leg, arm B opens where its plan starts (Chats; CIRISClient#543) and walks the chat's row on CSD-110's list
(CIRISClient#382); a step through a row CSD-005 does not draw yet stops there. The run spec of arm B's chat is
`testing/gate/harness_runs/ux_after_chat.yaml`. Task 2 is a first run and a dial, not a journey. Since
v0.13.0 (CIRISHarness#74) the dial asks the shell part for CSD-094's card, and its plan is the person's presses to it,
marked navigation, in place of one `navigate` step to the card's own screen (`--screen CSD-094`: `IdentityManagement`
today; the page CSD-149 §2.11 draws it on under arm B). So both arms count that navigation the same way, as presses. `testing/test_journeys.py` holds every number below
that is planned.

## How the numbers are counted

The same way as [README.md](README.md):

- **Steps the person takes** are presses, picks and typed fields, navigation included. Steps the app takes by
  itself, and answers of the device's server, are not counted here.
- **Navigation** is the part of the person's steps spent reaching the screen where the task's own acts are.
- **Screens** are the pages the person sees: the page the app opens on, one for each navigation press, and one for
  each page a card opens. A sheet over a page is not counted.
- **Device only** is a device without an agent; **with an agent** is one with an agent attached. A desktop draws the
  wide layout and a phone the compact one.

## Task 1: finish setup

The shell does not change this task. Setup comes before the shell: none of its screens is drawn inside the frame
(CSD-149 §2.7, "Not in the map"), and both arms walk the same cards, CSD-083 and CSD-147.

| Mode | Arm A | Screens | Steps the person takes | Of which navigation | Arm B (planned) | Screens | Steps | Of which navigation |
|---|---|---|---|---|---|---|---|---|
| device only | measured (Linux, macOS, Windows, Android) | 4 | 10 | 0 | the same cards | 4 | 10 | 0 |
| with an agent | measured (iOS) | 5 | 12 | 0 | the same cards | 5 | 12 | 0 |

The brief's one-screen setup is a change to CSD-083, not to the shell, and is not in either arm.

## Task 2: add a second device

The new device's part is setup, before the shell, and does not change. The device that approves goes to the page
where requests are approved: `IdentityManagement` today (cards CSD-094 and CSD-095), and under arm B the page Your
devices opens on, CSD-133's, where CSD-149 §2.11 draws CSD-094's card.

| Device | Mode | Arm A | A: screens | A: steps | A: navigation | B: screens (planned) | B: steps | B: navigation |
|---|---|---|---|---|---|---|---|---|
| approving (desktop) | device only | measured (Linux, run 49226253460) | 4 | 6 | 3 | 3 | 5 | 2 |
| approving (desktop) | with an agent | planned | 4 | 6 | 3 | 3 | 5 | 2 |
| new (phone) | device only | measured (Android, run 49226253460) | 4 | 9 | 0 | 4 | 9 | 0 |

Measured under arm B (CIRISClient#544; the app with `CIRIS_VARIANT_SHELL=destinations`). Steps and navigation are the
run's own; a run records no screen count, so screens are the plan's.

| Device | Mode | Where | B: screens (plan) | B: steps (measured) | B: navigation (measured) | Predicted steps |
|---|---|---|---|---|---|---|
| approving (desktop) | device only | measured on a leg (Linux, run 50469585585, arm B; client `c07a5e6c`, server v0.7.2; the new device an Android phone on a second runner; scene passed, 67 of 67 steps) | 3 | 5 | 2 | 5 |
| approving (desktop) | device only | the same run's arm A (Linux; scene passed, 68 of 68 steps) | 4 | 6 | 3 | 6 |
| approving (desktop) | device only | measured locally (two macOS desktop apps on one Mac, each with its own ciris-server 0.7.2, the second dialling the first; client `feat/544-your-devices`, 2026-12-19; scene passed, 67 of 67 steps) | 3 | 5 | 2 | 5 |
| approving (desktop) | device only | the same run with the variant unset (arm A, 68 of 68 steps) | 4 | 6 | 3 | 6 |

- Arm A's navigation is My things, Devices & keys, then the keys row (`btn_my_things`, `nav_instrument_devices_keys`,
  `nav_epistemic_identity_management`). In the recording the engine pressed these three; the recording's page counts
  them apart from the person's three steps (start accepting requests, the request's approve, Approve on the sheet).
  Here they are counted with the person's.
- **Changed with ciris-harness v0.13.0 (CIRISHarness#74): the counts are now the dial's plan, not only this page's
  sum.** The dial plans the approver's navigation as the person's presses under each shell: three under arm A, two
  under arm B, each followed by the same three steps on CSD-094. The counts in the table do not move (6 and 5); what
  moves is that the plan says so itself. The plan of `ux_before_add_device` gains two steps under arm A (68, not 66)
  and one under arm B (67), and every step after the approver's first visit moves with them, so its stills are named
  by act (`docs/ux-baseline/runs/ux_before_add_device.yaml`). `testing/test_journeys.py` holds 6 and 5 through
  the dial.
- **Arm B, measured.** The approving device's five steps in the run are `destination_me`, `nav_me_devices`, then
  CSD-094's `device_open` ("Add a device" on the devices page), `device_approve_open` and the confirm `device_approve`.
  The prediction was 5, 2 of them navigation; the leg took 5, 2 of them navigation, and so did the local run. Arm A
  took 6 in both (three presses to My keys, then the same three). The app on the arm B legs reported
  `CIRIS_VARIANT_SHELL: destinations` on `/state`.
- **Run 50469585585's arm B legs read `error`, and the scene on them passed.** The error is the stills: the spec
  names two moments by arm A's step number (`phone_match`, `owner_approved`), and under arm B each number is the
  other device's step, so the leg records "step 50 never ran on device a" (Linux, 3 of 4 stills taken) and "step 44
  never ran on device b" (Android, 2 of 3). The stills named by act were taken on both arms. One spec is both arms, so
  this stays until a moment can be named without a number (CIRISHarness#82).
- Arm B's navigation is Me, then My devices (`destination_me`, `nav_me_devices`). CSD-149 §6.3, 12 is decided (the
  client lead, 2026-12-18): My devices opens on CSD-133's device list, and CSD-094's card, with "Add a device", is
  drawn on that page (CSD-149 §2.11, "One card drawn on another card's page"). Before the decision My devices listed
  its three cards and the keys row was a third press (`nav_epistemic_identity_management`): 6 steps, as in arm A.
  `testing/test_journeys.py` holds the 5 and fails on the old reading. The page is built behind the variant
  (CIRISClient#544).
- The phone's 9 steps count the wizard's step-opening reads as the app's, as the recording's page does.

## Task 3: find a chat with a person and send a message

| Mode | Window | Arm A | A: screens | A: steps | A: navigation | B: screens (planned) | B: steps | B: navigation |
|---|---|---|---|---|---|---|---|---|
| device only | wide | measured (Linux, run 49232342526) | 2 | 3 | 0 | 2 | 3 | 0 |
| device only | compact | measured (Android, run 49232342526) | 2 | 3 | 0 | 2 | 3 | 0 |
| with an agent | wide | planned | 3 | 4 | 1 | 2 | 3 | 0 |
| with an agent | wide | measured on main (Linux, run 50420676603; client 5fd3808c, server v0.7.1, agent 3.0.11, mock model) | 3 | 4 | 1 | 2 | 3 | 0 |
| with an agent | compact | measured (iOS, local simulator, mock model, 2026-12-14) | 3 | 4 | 1 | 2 | 3 | 0 |

Arm B, measured (the journey `chat_with_person_destinations` under `CIRIS_VARIANT_SHELL=destinations`):

| Mode | Window | Arm B | B: screens | B: steps | B: navigation | The app's own steps | Answers of the device's server |
|---|---|---|---|---|---|---|---|
| device only | wide | measured (macOS desktop, local, 2026-12-19; the client of CIRISClient#382's branch, ciris-server v0.7.2, ciris-harness v0.13.0) | 2 | 3 | 0 | 2 | 4 |
| device only | wide | measured (Linux, run 50468520507, arm B; client 39b32e7b, the compat pin's server, ciris-harness v0.13.0) | 2 | 3 | 0 | 2 | 4 |

- The Linux row is arm B of run 50468520507 (spec `ux_after_chat`, `ab_variant=CIRIS_VARIANT_SHELL=destinations`,
  stills): 9 of 9 steps, pass. Arm A of that run failed at CSD-110, as the spec says it must: without the variant
  this journey has no path, so that run is not an A/B of two paths. Arm A's measured path is the table above.
- The macOS row is one local run, not a leg of an A/B: a desktop app with its own home against a scratch server on
  this Mac, made owned by the first run `new_id` (28 steps, pass), then the journey: 9 of 9 steps driven, pass. The
  server lists the message as live with the words typed, and the other person's server lists it too. The run records
  no screen count, so screens are the plan's. A filmed leg and the with-an-agent rows are not measured.
- Arm B's plan counts 4 answers of the server where arm A's counts 3: the Chats list is drawn from several reads
  (CSD-110, one block per read), and the plan waits for the rooms and the notes before the person presses the row.
  With an agent it waits for the AI assistant's conversation too: 3 steps of the app's own and 5 answers. The
  person's steps do not move.

- The "measured on main" rows are runs of today's app with the agent on the runner (#542), not the A/B (#546). The
  steps and navigation are the run's; the run records no screen count, so screens are the plan's. Client 5fd3808c is
  main plus #552's harness-only commit. Android ran in the chat run too and stopped in the first run, before the task:
  its wizard's AI assistant step never reached the agent (#210, reopened with that run).
- Arm A: the app opens on People without an agent, where the chat opens from the person's row (Open chat). With an
  agent it opens on the agent's chat in Just me; the person presses the People tab, which opens Contacts at once on
  a phone as on a desktop. The phone's plan used to add the Contacts row (5 steps, 2 navigation). The iOS drive
  showed that the row is not there (`openTab` opens a tab's one card on every layout), and `nav_map` no longer
  plans it.
- Arm B: the app opens on Chats in both modes, and the chat is a row of that list (CSD-110 `open_pair`). The three
  steps are the row, typing the message, and Send. The screens are Chats and the chat. This is the journey
  `chat_with_person_destinations`. `chat_with_person` itself, planned under arm B, walks today's path through People
  with that shell's presses: one press (`destination_people`), so 4 steps of which 1 navigation, in both modes and
  both windows. That path is still there under arm B; it is not the shortest.
- In arm A the app takes 2 steps by itself and the server answers 3 times. Arm B's plan is in the note under the
  measured row above.
- Arm B assumes the conversation is listed on Chats. It is in this task: the run's seed makes it before the first
  step. Starting a chat with someone for the first time is not this task; under arm B it is New chat, the person's
  row, and the confirm of the sheet that says who will see it (CSD-110 §2.0).

## Task 4: add someone to a group

| Mode | Window | Arm A | A: screens | A: steps | A: navigation | B: screens (planned) | B: steps | B: navigation |
|---|---|---|---|---|---|---|---|---|
| device only | wide | measured (Linux, run 49226892189) | 3 | 6 | 2 | 3 | 6 | 2 |
| device only | compact | measured (Android, run 49226892189) | 3 | 6 | 2 | 3 | 6 | 2 |
| with an agent | wide | planned | 4 | 7 | 3 | 3 | 6 | 2 |
| with an agent | wide | measured on main (Linux, run 50432352636; client 5fd3808c, server v0.7.1, agent 3.0.11, mock model) | 4 | 7 | 3 | 3 | 6 | 2 |
| with an agent | compact | measured (iOS, local simulator, mock model, 2026-12-14) | 5 | 8 | 4 | 3 | 6 | 2 |

**Arm B, measured.** Two rows for this task, both device only on a wide window; its other arm B numbers are still plans.

| Mode | Window | Arm B | Screens | Steps the person takes | Of which navigation |
|---|---|---|---|---|---|
| device only | wide | measured (macOS desktop, local, 2026-12-19; the branch of CIRISClient#383, server 0.7.2, `--bootstrap none`; journey `group_member_invited_destinations`, 15 of 15 steps driven, every hold passed) | 3 | 6 | 1 |
| device only | wide | measured (Linux, run 50472499732, leg `linux-b`; client 34600c65, server v0.7.2; the same journey, 15 of 15 steps driven) | 3 | 6 | 1 |

- The measured row is the journey `group_member_invited_destinations`, which walks CSD-005 to the group's row: the
  row is that card's own act (`open_group`), so it counts as a step of the person's and not as navigation. The
  planned rows take the row as a shell press and count it as navigation. The person's steps are the same six either
  way: People, the group's row, Invite someone, the contact's row, Invite, Send invitation. The screens are Chats
  (where the app opens), People and the group's page; the run records no screen count, so 3 is the plan's.
- Run 50472499732 is an A/B of one spec (`ux_after_group`), so its other leg, `linux-a`, drove arm B's path on
  today's grid and stopped where the card draws the Groups section (4 of 14 steps): that is the gap
  `people-group-rows`, not a regression. Arm A's own numbers are the rows above, from `ux_before_group`.
- Not measured: with an agent, a compact window, and Windows, Android and iOS.

- Arm A: the People tab, then Community members (and, with an agent, the Communities circle first). On a phone
  with an agent the back arrow comes before the circle: the agent's chat puts the circle bar away (#186). The plan
  had missed that, and the iOS drive found it.
- Arm B: People, then the group's row (`destination_people`, `row_contacts_group.<group>`). The group's page is
  CSD-103's, and the four steps on it are the same in both arms: Invite someone, the contact's row, Invite, and Send
  invitation on the sheet.
- The group's row on People is in CSD-005's model (its Groups section, CSD-149 §6.3, 10, decided 2026-12-18), and
  the app draws it under the variant (CIRISClient#383). CSD-103's page is one group's (§6.3, 11, decided the same
  day): under the variant the row opens the page for that group alone, and the plan presses Invite someone on it.
  The app of that day could list every group in sections (CSD-103 gap `one-group-per-page`, closed on 2026-12-24),
  and the count is the same either way.

## What the predictions say, and what they do not

- On a device without an agent, the shell changes no count in tasks 1, 3 and 4; in task 2 it takes one press off
  approving the new device (below).
- With an agent, the shell removes the navigation of task 3: 1 press, on a desktop and on a phone. That press was
  measured on iOS, where the plan had said 2. In task 4 it removes one press on a desktop and two on a phone, where
  the back arrow out of the agent's chat is also gone. The app opens on Chats, and People is one press from
  anywhere. Task 2 takes one press fewer under arm B (5 steps, not 6), because My devices opens on the page the
  approve card is drawn on.
- These are counts of steps the cards give, on the shortest path from where the app opens. They say nothing about
  whether a person finds that path without help, which is the acceptance in CIRISClient#385 and needs people.
- They are not runs, except the rows marked measured. The same run specs under `CIRIS_VARIANT_SHELL=destinations`
  are arm B of an A/B, and the measured numbers replace these as they are made.
