# Predicted: the four tasks under the destinations shell

The UX refactor's four acceptance tasks (CIRISClient#385) in two arms. Arm A is today's app, the grid of circles
and tabs. Arm B is the shell CSD-149 describes: five destinations, the app opening on Chats.

**Arm B's numbers are plans from cards, not runs.** The app draws the shell's frame under the variant since
CIRISClient#543 (CSD-149 is `building`), but no B leg has been recorded, and the rows a person presses inside Chats and
People are still `proposed` in CSD-149 §2.11. Each number below for arm B is what the cards predict a person does, read
from CSD-149 §2.11 (how a person reaches each card), CSD-110 (the Chats list) and the cards each task already walks.
Arm A is measured where [README.md](README.md) has a recording, and planned from the cards where it has none; each
row says which.

## How the plans are made

With the engine's journey planner (ciris-harness v0.13.0, `ciris_harness.journey`; the journeys' plans are the
same as v0.10.0's, step for step):

```
ciris-harness plan chat_with_person --mode node|agent [--window compact]
ciris-harness plan group_member_invited --mode node|agent [--window compact]
CIRIS_VARIANT_SHELL=destinations ciris-harness plan chat_with_person_destinations --mode node|agent [--window compact]
CIRIS_VARIANT_SHELL=destinations ciris-harness plan group_member_invited --mode node|agent [--window compact]
CIRIS_VARIANT_SHELL=destinations ciris-harness plan group_member_invited_destinations --mode node|agent [--window compact]
python3 -m testing.gate.nav_map --screen CSD-094 [--node] [--variant destinations]
[CIRIS_VARIANT_SHELL=destinations] python3 -m testing.gate.first_run dial plan testing/gate/dials/five_devices.yaml
```

The environment variable `CIRIS_VARIANT_SHELL=destinations` (the harness's `ab_variant` form, exported on a B leg)
selects arm B. The engine passes no variant: this repository's `shell` part (`testing/gate/host_adapters.py`) reads
it and answers from CSD-149 through `nav_map`. A journey has one `path:`, so arm B's chat, which a person finds on the
Chats list and not through People, is its own journey, `chat_with_person_destinations`, with the same seed, end and
holds. On a leg, arm B opens where its plan starts (Chats; CIRISClient#543); a step through a row CSD-110 or CSD-005
does not draw yet stops there. Task 2 is a first run and a dial, not a journey. Since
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

- Arm A's navigation is My things, Devices & keys, then the keys row (`btn_my_things`, `nav_instrument_devices_keys`,
  `nav_epistemic_identity_management`). In the recording the engine pressed these three; the recording's page counts
  them apart from the person's three steps (start accepting requests, the request's approve, Approve on the sheet).
  Here they are counted with the person's.
- **Changed with ciris-harness v0.13.0 (CIRISHarness#74): the counts are now the dial's plan, not only this page's
  sum.** The dial plans the approver's navigation as the person's presses under each shell: three under arm A, two
  under arm B, each followed by the same three steps on CSD-094. The counts in the table do not move (6 and 5); what
  moves is that the plan says so itself. The plan of `ux_before_add_device` gains two steps under arm A (68, not 66)
  and one under arm B (67), and every step after the approver's first visit moves with them, so its stills are named
  by act (`testing/gate/harness_runs/ux_before_add_device.yaml`). `testing/test_journeys.py` holds 6 and 5 through
  the dial.
- Arm B's navigation is Me, then Your devices (`destination_me`, `nav_me_devices`). CSD-149 §6.3, 12 is decided (the
  client lead, 2026-12-18): Your devices opens on CSD-133's device list, and CSD-094's card, with "Add a device", is
  drawn on that page (CSD-149 §2.11, "One card drawn on another card's page"). Before the decision Your devices listed
  its three cards and the keys row was a third press (`nav_epistemic_identity_management`): 6 steps, as in arm A.
  `testing/test_journeys.py` holds the 5 and fails on the old reading.
- The phone's 9 steps count the wizard's step-opening reads as the app's, as the recording's page does.

## Task 3: find a chat with a person and send a message

| Mode | Window | Arm A | A: screens | A: steps | A: navigation | B: screens (planned) | B: steps | B: navigation |
|---|---|---|---|---|---|---|---|---|
| device only | wide | measured (Linux, run 49232342526) | 2 | 3 | 0 | 2 | 3 | 0 |
| device only | compact | measured (Android, run 49232342526) | 2 | 3 | 0 | 2 | 3 | 0 |
| with an agent | wide | planned | 3 | 4 | 1 | 2 | 3 | 0 |
| with an agent | wide | measured on main (Linux, run 50420676603; client 5fd3808c, server v0.7.1, agent 3.0.11, mock model) | 3 | 4 | 1 | 2 | 3 | 0 |
| with an agent | compact | measured (iOS, local simulator, mock model, 2026-12-14) | 3 | 4 | 1 | 2 | 3 | 0 |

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
- In both arms the app takes 2 steps by itself and the server answers 3 times.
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

**Arm B, measured.** One row for this task; its other arm B numbers are still plans (a local run on one desktop, not a recorded leg).

| Mode | Window | Arm B | Screens | Steps the person takes | Of which navigation |
|---|---|---|---|---|---|
| device only | wide | measured (macOS desktop, local, 2026-12-19; the branch of CIRISClient#383, server 0.7.2, `--bootstrap none`; journey `group_member_invited_destinations`, 15 of 15 steps driven, every hold passed) | 3 | 6 | 1 |

- The measured row is the journey `group_member_invited_destinations`, which walks CSD-005 to the group's row: the
  row is that card's own act (`open_group`), so it counts as a step of the person's and not as navigation. The
  planned rows take the row as a shell press and count it as navigation. The person's steps are the same six either
  way: People, the group's row, Invite someone, the contact's row, Invite, Send invitation. The screens are Chats
  (where the app opens), People and the group's page; the run records no screen count, so 3 is the plan's.
- Not measured: with an agent, a compact window, and any platform but this Mac's desktop.

- Arm A: the People tab, then Community members (and, with an agent, the Communities circle first). On a phone
  with an agent the back arrow comes before the circle: the agent's chat puts the circle bar away (#186). The plan
  had missed that, and the iOS drive found it.
- Arm B: People, then the group's row (`destination_people`, `row_contacts_group.<group>`). The group's page is
  CSD-103's, and the four steps on it are the same in both arms: Invite someone, the contact's row, Invite, and Send
  invitation on the sheet.
- The group's row on People is in CSD-005's model (its Groups section, CSD-149 §6.3, 10, decided 2026-12-18), and
  the app draws it under the variant (CIRISClient#383). CSD-103's page is one group's (§6.3, 11, decided the same
  day): under the variant the row opens the page for that group alone, and the plan presses Invite someone on it.
  Today's app lists every group in sections (CSD-103 gap `one-group-per-page`), and the count is the same either
  way.

## What the predictions say, and what they do not

- On a device without an agent, the shell changes no count in tasks 1, 3 and 4; in task 2 it takes one press off
  approving the new device (below).
- With an agent, the shell removes the navigation of task 3: 1 press, on a desktop and on a phone. That press was
  measured on iOS, where the plan had said 2. In task 4 it removes one press on a desktop and two on a phone, where
  the back arrow out of the agent's chat is also gone. The app opens on Chats, and People is one press from
  anywhere. Task 2 takes one press fewer under arm B (5 steps, not 6), because Your devices opens on the page the
  approve card is drawn on.
- These are counts of steps the cards give, on the shortest path from where the app opens. They say nothing about
  whether a person finds that path without help, which is the acceptance in CIRISClient#385 and needs people.
- They are not runs. When the shell is built behind `CIRIS_VARIANT_SHELL=destinations`, the same run specs are arm
  B of an A/B, and the measured numbers replace these.
