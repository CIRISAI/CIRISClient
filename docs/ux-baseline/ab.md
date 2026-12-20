# The A/B: the four tasks, today's grid against the destinations shell

This page is CIRISClient#546, the measure of the UX refactor (#385). Arm A is the grid of circles and tabs; arm B is
CSD-149's destinations shell (`CIRIS_VARIANT_SHELL=destinations`). Both arms ran on one build: client commit
`6bf646da` (VERSION 0.6.15, branch `ux/546-ab`), on `harness-five-platform.yml` with ciris-harness v0.14.0, on
2026-12-19 and 2026-12-20. Every number here is **measured** unless a row says planned. They are judged against the
thresholds accepted on #546 from the A/A measurement in [noise.md](noise.md):

- **Exact:** steps, the person's steps and navigation. Any difference is the variant.
- **Seconds:** a step's seconds, or a journey's driven `wall_s`, differ only when the difference is above both 0.75 s
  and 25%. The journey's row (`wall_seconds`) is reported, not judged.
- **Stills:** a still differs when more than 0.25% of its pixels differ at a tolerance of 16 levels, with the data
  masked. A still caught mid-transition is retaken, not compared.

Since CIRISClient#547 (0.6.16), arm B is the app's default and the grid is drawn only under
`CIRIS_VARIANT_SHELL=circles`. The runs here are older than that switch. Arm A is the build with no variant, and
arm B is the same build with the variant.

## What it shows, in short

- **Setup (task 1).** The arms do not differ. Both take 28 steps, 9 of them the person's, none navigation. The
  only still that differs is the last one: the screen the app opens on after setup (People in A, Chats in B).
- **Add a device (task 2).** The approving desktop takes 5 steps under B against 6 under A: one press less, and that
  press is navigation, as predicted. The phone's side is the same in both arms, still for still. Only 1 of 7 pairs
  completed: the owner's match step fails on server v0.7.3 in 8 of 14 arms (`mesh_request_bad_proof`,
  CIRISServer#1029), in both arms alike.
- **Find a chat and send a message (task 3).**
  - Without an AI assistant: the same 3 steps of the person's in both arms, no navigation, and no difference in
    seconds.
  - With an AI assistant: B removes the one press, People from the assistant's chat. That is 3 steps against 4,
    0 navigation against 1, and about 1 s less driven time (1.00 s and 55% of the steps' own seconds). It is above
    both thresholds.
- **Invite someone to a group (task 4).**
  - Without an AI assistant: the same 6 steps of the person's. B has 1 navigation against 2, because the group's
    row is People's own act, not a shell press. B waits for People's reads before the person presses, so on Linux
    its driven time is 1.14 s and 25.1% longer (at the threshold), and on Android 1.68 s and 23% longer (under 25%).
  - With an AI assistant: B takes 6 steps against 7 and 1 navigation against 3, with 1.04 s (41%) less of the
    steps' own seconds.
- **Two defects found in arm B,** both with evidence below:
  - On a phone, the two-person chat's row on Chats draws no name (fixed in 0.6.16, CIRISClient#593).
  - The new phone's add-a-device wizard sends the person to "My things › Devices & keys", a path the destinations
    shell does not have.

## How the arms are paired

The engine runs one spec in both arms of an A/B (`ab_variant`), and a journey has one path. Tasks 3 and 4 have a
different path in each arm (`chat_with_person` against `chat_with_person_destinations`, `group_member_invited`
against `group_member_invited_destinations`). So each pair of those tasks is **two dispatches on one commit and one
server**, both with `ab_variant=CIRIS_VARIANT_SHELL=destinations`:

1. `ux_before_<task>`: its arm A is today's path on today's app. Its arm B is today's path under the shell, and is
   not used here.
2. `ux_after_<task>`: its arm B is the shell's path on the shell. Its arm A fails by construction: B's journey has
   no path on the grid.

`ciris-harness ab compare` (v0.14.0) then ran over arm A's records and capture of the first dispatch and arm B's of
the second. `ab.discover` pairs records by the `arm` each platform record names, so it reads them as one A/B. The
scripts that did this were scratch and are not kept: they download the two runs' artifacts
`harness-records-platform-<leg>`, `harness-capture-<leg>` and `harness-records-resolve`, put arm A's of one run and
arm B's of the other under one `records/` and `capture/`, and run `ciris-harness ab compare`.

Tasks 1 and 2 take one path in both arms, because setup comes before the shell and the dial plans the approver's
presses through the shell part. So each pair is one dispatch of `capture_all` or `ux_before_add_device` with the
same variant, and the verdict job's own `ab compare` is the comparison (artifact `harness-ab`).

**Does pairing across two dispatches add noise?** The two arms of a pair come from two runs, with two seeds and two
sets of runners. noise.md measured A/A pairs within one run, so the same arm was compared across runs:

| Compared | Runs | Masked stills | `wall_s` | Row |
|---|---|---|---|---|
| chat, arm A against arm A | 50528374868 / 50546890623 (Linux, Android) | 0.00% at every moment | 0.11 s, 0.38 s | 5.6 s, 5.6 s |
| chat, arm B against arm B | 50528386203 / 50546899330 | 0.00% at every moment | 0.01 s, 0.62 s | 0.2 s, 7.0 s |
| group, arm A against arm A | 50532525623 / 50540813719 | 0.00% at every moment | 0.31 s, 0.15 s | 7.0 s, 3.0 s |
| group, arm B against arm B | 50532533127 / 50540821831 | 0.00% at every moment | 0.14 s, 0.04 s | 1.1 s, 1.6 s |

So pairing across two dispatches adds nothing beyond what noise.md measured within one run: at most 0.62 s (13%) of
`wall_s`, and up to 7 s of the row. With the masks, a settled screen of one build reads the same pixels in any run:
every arm-B moment of three runs had the same pixel difference from arm A to four decimals.

## The runs

All on client `6bf646da`, with `capture: stills`. "Server" is the run's `server_version`.

| Task | Mode | Platforms | Server | Pairs (A run / B run) |
|---|---|---|---|---|
| 1 setup | device only | Linux, Android | v0.7.3 | 50565308698, 50589352011, 50601921574 (one run each) |
| 2 add a device | device only | Linux (owner) and Android (new phone) | v0.7.3 | 50565299773, 50576538266, 50598071379, 50603812878, 50607110983, 50616232888, 50618609021 (one run each) |
| 3 chat | device only | Linux, Android | v0.7.3 | 50528374868 / 50528386203; 50536722348 / 50536730897; 50546890623 / 50546899330; 50609048065 / 50611161975 (Android only) |
| 3 chat | with an AI assistant | Linux | v0.7.1 | 50555807390 / 50555814206; 50570835761 / 50570842542; 50592943223 / 50578398467 |
| 4 group | device only | Linux, Android | v0.7.3 | 50532525623 / 50532533127; 50540813719 / 50540821831; 50551713340 / 50551721333 |
| 4 group | with an AI assistant | Linux | v0.7.1 | 50560198516 / 50560205424; 50573086291 / 50573092336; 50596640901 / 50605718501; 50613348176 / 50614704190 |

- **With-AI legs** were dispatched on v0.7.1 with `model=mock:llm`. The spec's agent resolved to
  ciris-agent v3.0.12, whose record names its own pinned ciris-server 0.7.3. The host starts that agent's node as the
  device's node, so the device in a with-AI leg ran 0.7.3, and the run's v0.7.1 was the peer's binary. This holds
  for both arms alike.
- **Android with an AI assistant** was not run: it waits on #210.
- **iOS** was not run. The owner's rule is no macOS CI, and the local simulator was out of this lane.
- **Windows** was not run.
- **The variant reached the app** on every B leg: `/state` reported `CIRIS_VARIANT_SHELL: destinations` on arm B and
  `control` on arm A (`info.variants` in each platform record).
- **Runs cancelled by the repository's one-mesh concurrency group** were dispatched again and are not listed:
  50576545233, 50578392523, 50582788882 and 50582795932. GitHub keeps one pending run per group, so a newer
  dispatch cancels the older pending one.

## Task 1: finish setup

| Platform | Arm | Steps | The person's | Navigation | `steps_s` median [range] | Row median [range] |
|---|---|---|---|---|---|---|
| Linux | A | 28 | 9 | 0 | 1.49 [1.43–1.53] | 19.1 [19.0–20.6] |
| Linux | B | 28 | 9 | 0 | 1.51 [1.43–1.63] | 20.8 [16.1–20.9] |
| Android | A | 28 | 9 | 0 | 1.80 [1.74–2.18] | 21.9 [21.1–25.1] |
| Android | B | 28 | 9 | 0 | 1.77 [1.69–1.84] | 20.8 [18.3–21.4] |

- 3 of 3 pairs completed on both platforms. Predicted: the same cards in both arms. Measured: the same counts.
  predicted.md's 10 steps is README's count of the recording, and the engine counts 9 person steps in `new_id`'s
  plan, in both arms.
- Stills:
  - `you_step` is identical in every pair (0.00%).
  - `done` differs because it is where the app opens after setup: People in A, Chats in B. On Linux the difference
    is 35.7% in all 3 pairs, beyond noise.
  - On Android `done` read 43.1% in one pair, beyond noise. In the other two it was caught mid-transition (each
    arm's own floor was 99.8% and 25.7%), so it is to be retaken, not compared.

## Task 2: add a second device

The plan of the whole scene (the owner's own first run, the phone's wizard, the approval):

| Arm | Steps | The person's | Navigation | The approving device's steps (predicted) |
|---|---|---|---|---|
| A | 68 | 27 | 3 | 6, 3 of them navigation (6) |
| B | 67 | 26 | 2 | 5, 2 of them navigation (5) |

- **Completed: 1 of 7 pairs** (run 50616232888). The phone's legs passed in all 14 arms. The owner's (Linux) leg
  failed at the match in 8 of 14 arms: 4 of 7 in A and 4 of 7 in B. Every one of the 8 has
  `mesh_request_bad_proof` in its evidence, which is CIRISServer#1029 on v0.7.3, so these are not differences
  between the arms.
- **Seconds by beat** (median [range], every arm that reached the beat):

  | Beat | Arm A | Arm B |
  |---|---|---|
  | "Show the code": the navigation plus Add a device | 8 steps, 6.4 s [6.2–6.4] in 7 arms | 7 steps, 5.3 s [5.2–5.3] in 7 arms |
  | "Same number and words" | 11.1 s [10.7–12.2] in 3 arms | 12.0 s [10.6–12.0] in 3 arms |
  | "Owner approves" | 4.2 s [4.2–4.3] | 3.9 s [3.7–4.3] |

  B's "show the code" is 1.1 s and 17% faster: above 0.75 s but under 25%, so not a difference by the rule. It
  leans the way the press it removes would.
- **Stills in the completed pair:**
  - The phone's `phone_first_step` (0.00%) and `phone_match` (0.02%) are the same in both arms: setup comes before
    the shell.
  - Every owner's moment is beyond noise: `owner_code` 34.8%, `owner_match` 20.5%, `owner_approved` 30.1% and
    `owner_end` 30.1%. They show the two pages: A's My keys in the circle frame, and B's My devices in the
    destinations frame with "Approve a new device" at the top.
  - The phone's `phone_done` (43.1%) is where the phone opens once it is signed in: People in A, Chats in B.
- **Defect, arm B:** the new phone's wizard (CSD-083 and CSD-093) still says "On your other device, open My things ›
  Devices & keys and choose Accept new requests". Under the destinations shell the other device has no My things;
  the card is under Me › My devices. `phone_first_step` is identical in both arms, so arm B's phone shows the same
  words (for example run 50576538266, leg android-b).

## Task 3: find a chat with a person and send a message

| Mode | Platform | Pairs | Arm | Steps | The person's | Navigation | `steps_s` | `wall_s` | Row |
|---|---|---|---|---|---|---|---|---|---|
| device only | Linux | 3 of 3 | A | 8 | 3 | 0 | 0.83 [0.83–0.83] | 2.67 [2.58–2.69] | 35.1 [29.5–35.2] |
| device only | Linux | | B | 9 | 3 | 0 | 0.83 [0.82–1.12] | 2.54 [2.53–2.96] | 31.0 [30.8–35.4] |
| device only | Android | 3 of 4 | A | 8 | 3 | 0 | 1.65 [1.61–1.72] | 5.01 [4.85–5.23] | 40.3 [34.7–40.5] |
| device only | Android | | B | 9 | 3 | 0 | 1.57 [1.44–1.81] | 4.74 [4.12–5.08] | 33.3 [30.6–37.6] |
| with an AI assistant | Linux | 3 of 3 | A | 9 | 4 | 1 | 1.83 [1.81–1.85] | 3.77 [3.67–3.82] | 34.7 [30.6–56.4] |
| with an AI assistant | Linux | | B | 11 | 3 | 0 | 0.83 [0.80–0.83] | 2.61 [2.39–2.68] | 34.9 [27.4–55.7] |

- **Predicted against measured:**
  - Device only, predicted 3 and 0 in both arms; measured 3 and 0.
  - With an AI assistant, predicted A 4 and 1, B 3 and 0; measured A 4 and 1, B 3 and 0.
  - B's extra steps are the app's and the node's: the notes read, and with an assistant that conversation's read,
    before the person looks.
- **Seconds:**
  - Device only: no difference. Every gap is under 0.75 s.
  - With an AI assistant: B is 1.00 s (55%) less in `steps_s` and 1.16 s (31%) less in `wall_s`. Both are above the
    thresholds. The step that accounts for it is A's `press tab_people`, the People tab from the assistant's chat:
    1.01 s in every pair. No step both arms take differs.
- **Incomplete:** one Android pair. Run 50536722348's android-a leg failed in the Gradle build's fetch (infra,
  before the task), so a fourth pair was run.
- **Stills** (every pair the same to the decimal):
  - `chat_open` and `sent` differ by 13.7% and 17.0% on Linux, 16.3% and 21.7% on Android, and 12.8% and 16.3% with
    an AI assistant. All are beyond noise.
  - They show the frame. A has the circle rail, the circle's header and its tabs (Files, Chats, People, …). B has
    the five destinations (the rail on a desktop, the bottom bar on a phone) and a "Chats" title. The conversation
    is the same and sits about 48 px higher in B.
  - Where the app opens is a different moment in each arm (A `people`, B `chats`), so it is not compared.
- **Defect, arm B, phones:** on Android's compact window, the two-person chat's row on Chats draws the glyph, the
  "Two people" chip (wrapped onto two lines) and the "Communities and affiliations" pill, and no name. Linux draws
  "Sam Rivera".
  - Evidence: still `chats`, leg android-b of runs 50528386203, 50536730897 and 50546899330, the same pixels in all
    three. The row's tag is `row_community_chats_room.<key>`, and its testable text carries the title, so the
    driver found it.
  - The likely cause is in `ItemRow` (`client/shared/.../ui/primitives/ItemRow.kt`). The trailing pill is measured
    before the weighted column. Inside the column, the chips are measured before the title, which has
    `weight(1f, fill = false)`. So a long circle label plus a chip leaves the title no width.
  - **Fixed in 0.6.16** (CIRISClient#593): `ItemRow` keeps half the row, at least 120 dp, for the text, and chips
    wrap under the title. `ItemRowNarrowTest` fails on the measured commit `6bf646da` and passes on the fix. The
    stills here are of `6bf646da`, before the fix.

## Task 4: add someone to a group

| Mode | Platform | Pairs | Arm | Steps | The person's | Navigation | `steps_s` | `wall_s` | Row |
|---|---|---|---|---|---|---|---|---|---|
| device only | Linux | 3 of 3 | A | 10 | 6 | 2 | 1.48 [1.47–1.48] | 4.54 [4.47–4.78] | 33.1 [31.7–38.7] |
| device only | Linux | | B | 15 | 6 | 1 | 1.47 [1.45–1.48] | 5.68 [5.54–6.20] | 34.5 [33.4–41.1] |
| device only | Android | 3 of 3 | A | 10 | 6 | 2 | 1.77 [1.67–1.78] | 7.39 [7.15–7.54] | 42.7 [42.5–45.7] |
| device only | Android | | B | 15 | 6 | 1 | 1.70 [1.57–1.71] | 9.07 [9.04–9.08] | 42.4 [39.2–44.0] |
| with an AI assistant | Linux | 3 of 4 | A | 11 | 7 | 3 | 2.51 [2.49–2.51] | 5.68 [5.46–5.93] | 56.1 [46.0–65.8] |
| with an AI assistant | Linux | | B | 15 | 6 | 1 | 1.47 [1.46–1.48] | 5.52 [5.34–6.04] | 55.2 [55.0–61.4] |

- **Predicted against measured.** The planned B rows take the group's row as a shell press, so they predicted
  6 steps with 2 navigation. B's journey walks CSD-005, where the row is that card's own act (`open_group`), so it
  measured 6 steps with 1 navigation, in both modes.
  - Device only: A 6 and 2 as predicted; B 6 and 1.
  - With an AI assistant: A 7 and 3 as predicted; B 6 and 1.
- **Seconds:**
  - Device only: B waits for People's reads (the groups and the contacts) before the row is pressed. That is 5 more
    steps of the app's and the node's, with no step of the person's added. On Linux, B's `wall_s` is 1.14 s and
    25.1% longer: at the threshold, and counted as a difference. On Android it is 1.68 s and 23% longer: under 25%,
    so not a difference, but the same way. `steps_s` does not differ, and no step both arms take differs.
  - With an AI assistant: B is 1.04 s (41%) less in `steps_s`, above the thresholds. The step that accounts for it
    is A's first press out of the assistant's chat, `circle_global_communities`, 1.01 s in every pair. `wall_s`
    does not differ.
- **Incomplete:** one with-AI pair. Arm A of run 50560198516 failed after the person's task: the hold that the
  invited person's `role` is `member` on GET /v1/communities/{id} read None. That is on today's path, not arm B, so
  a fourth pair was run.
- **Stills** (every pair the same):
  - `members`, `picker`, `confirm` and `invited` differ by 15.3%, 24.4%, 15.2% and 15.1% on Linux, by 29.3%, 26.3%,
    8.6% and 28.9% on Android, and by 16.4%, 28.1%, 16.4% and 16.7% with an AI assistant. All are beyond noise.
  - Besides the frame, B's page is one group's (CSD-103, decided 2026-12-18). It is titled with the group's name,
    with no "Community members" or "Who is in each room" heading, and two shorter lines on what is not shown yet.
  - Also in B: the member's row draws no key id under the name ("gate founder", where A draws the key id).
    Whether that is wanted is for CSD-103.
  - `people` is B's alone (People with its Groups section).

## What this does not say

- These are counts and seconds of an engine driving the shortest path. They do not say whether a person finds that
  path without help. That was the usability round (#449), which the owner skipped.
- Not measured: iOS; Windows; Android with an AI assistant (#210); and clips. The runs took stills, so no
  `ux-ab-<version>` release of clips was made.
- Task 2 rests on one completed pair because of CIRISServer#1029. Its counts are the plan's, and they are the same in
  every arm that ran. Its seconds come from every arm that reached each beat.
