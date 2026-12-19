# Noise: two runs of one build, and the variant reaching the app

The A/B of the UX refactor (CIRISClient#546, under #385) compares two arms on one build. A difference between the
arms means something only when it is larger than the difference between two runs of the same arm, and that had not
been measured. This page measures it (A/A) for the two recorded tasks on Linux and Android, and shows that the A/B's
variant reaches the app on both platforms (CIRISClient#541).

## The runs

All runs are `harness-five-platform.yml` on Linux and Android, against `ciris-server` v0.7.1, at client 0.6.15.

| Run | What | Client commit | Engine | Verdict |
|---|---|---|---|---|
| [50401197479](https://github.com/CIRISAI/CIRISClient/actions/runs/50401197479) | `demo_variant_ab`, `ab_variant=CIRIS_VARIANT_DEMO=on`, stills | `59917aef` | ciris-harness 0.10.0 | pass, 4 of 4 legs |
| [50420614785](https://github.com/CIRISAI/CIRISClient/actions/runs/50420614785) | `ux_before_chat`, `ab=aa`, clips | `30707353` | ciris-harness 0.12.1 | pass, 4 of 4 legs |
| [50422978186](https://github.com/CIRISAI/CIRISClient/actions/runs/50422978186) | `ux_before_group`, `ab=aa`, clips | `30707353` | ciris-harness 0.12.1 | pass, 4 of 4 legs |
| [50427417318](https://github.com/CIRISAI/CIRISClient/actions/runs/50427417318) | `ux_before_chat`, `ab=aa`, stills | `30707353` | ciris-harness 0.12.1 | pass, 4 of 4 legs |
| [50437272128](https://github.com/CIRISAI/CIRISClient/actions/runs/50437272128) | `ux_before_group`, `ab=aa`, stills | `30707353` | ciris-harness 0.12.1 | pass, 4 of 4 legs |
| [50442263443](https://github.com/CIRISAI/CIRISClient/actions/runs/50442263443) | `demo_variant_ab` again, with the school held still | `25272870` | ciris-harness 0.13.0 | pass, 4 of 4 legs |

Between 0.10.0 and 0.12.1 the engine's `ab.py`, `stills.py`, `capture.py`, `journey.py`, `platform_leg.py`,
`first_run.py` and `card_plan.py` did not change, so the two pins compare and capture alike. `30707353` is this
branch rebased on #557 (CSD-005's groups overlay, without which the chat journey failed at its second step). It
holds the first run's school of fish still in test mode (below), so the variant run, at `59917aef`, is the only one
here that shows the moving school. The second variant run, at `25272870` (this branch with main merged in, so
the engine pin is 0.13.0), is the same spec with the school held still.

## How the pairs were made and compared

- **One dispatch is one A/A pair per platform.** `ab=aa` runs arm A's client in both arms with no variant, each arm
  on its own runner (`linux-a`, `linux-b`, `android-a`, `android-b`), against one server and one seed. Each runner
  builds the same commit, so "one build" is one source commit built once per leg. The A/B (#546) will run the same
  way, so its arms differ in the same ways and in the variant.
- **The verdict job runs `ab compare`** with Pillow 13.0.0 from the engine's hash-pinned wheels. It compares each
  arm's counts, plan, seconds and, with `capture: stills`, the stills of each moment: their sha256, the share of
  pixels that differ (`pixel_diff`), each arm's noise floor (its still against a second frame 0.4 s later) and
  `beyond_noise`, which is true when `pixel_diff` is more than 1.5 times the floor.
- **Each task ran twice per platform: with clips and with stills.** `ab compare` takes its moments from the stills
  manifest, and a filmed run takes no stills, so a clips run compares counts and seconds and no screens. The clips
  run is paced as the recordings were (`pace: {step_s: 1.0, end_s: 3.0}`), and the stills run is not paced.
- **Where the pixels differ** was read from the same stills with a short script (numpy, outside this repository):
  the share of pixels whose largest channel difference is above a tolerance, and the differing pixels grouped into
  regions, each with its box as fractions of the still (the form of a still's `mask:`). The clips were compared
  frame by frame at each step's time on the cut list. A device recorder writes a frame only when the screen
  changes, so the frame for a moment is the last one at or before it.

## The variant reaches the app

Run 50401197479. `platform_host` reads `/state` when the leg enters and records `info.variants` with what it gave
and what the app reported:

| Leg | Given | `/state` reports |
|---|---|---|
| `linux-a` | nothing | `CIRIS_VARIANT_DEMO: control` |
| `linux-b` | `CIRIS_VARIANT_DEMO=on` | `CIRIS_VARIANT_DEMO: on` |
| `android-a` | nothing | `CIRIS_VARIANT_DEMO: control` |
| `android-b` | `CIRIS_VARIANT_DEMO=on` | `CIRIS_VARIANT_DEMO: on` |

The desktop app takes the variant from its environment. The Android app takes it from the launch's intent extras
(`am start --es`), which `bringup` passes on every launch. Before this branch the spec's one device named
`platform: linux`, so an Android leg errored at its start with no device. Both arms plan the same 28 steps, 9 of
them the person's. iOS was not run (no macOS in this lane); it takes the variant as `SIMCTL_CHILD_*`, untested here.

## Counts and plans: no difference

In every pair the plans are the same: the steps, the person's steps, the navigation, and each step's card and act.

| Task | Steps | The person | Navigation |
|---|---|---|---|
| `chat_with_person` | 8 | 3 | 0 |
| `group_member_invited` | 10 | 6 | 2 |
| `new_id` (the variant run) | 28 | 9 | 0 |

A count is decided by the plan, not by the run, so any difference in a count between arms is the variant's.

## Seconds

Each pair, arm A against arm B. "Steps" is the sum of the step seconds (`seconds` in `ab compare`). "Journey" is
`journey.timing.wall_s`, the journey from its first step to its last with the pace held out. "Row" is the
journey's row in the leg's mode table (`wall_seconds` in `ab compare`): the whole `ciris-harness run` of the
journey, with the seed, the capture's start and the pace in it.

| Run | Platform | Steps (s) | Journey (s) | Row (s) | First run row (s) |
|---|---|---|---|---|---|
| chat, clips | Linux | 0.05 / 0.17 | 3.07 / 3.18 | 32.1 / 32.0 | 13.1 / 12.5 |
| chat, clips | Android | 0.16 / 0.47 | 3.15 / 3.46 | 41.2 / 41.0 | 19.2 / 18.6 |
| group, clips | Linux | 0.37 / 0.40 | 6.63 / 6.65 | 39.6 / 43.3 | 14.4 / 18.3 |
| group, clips | Android | 0.70 / 0.59 | 7.01 / 6.88 | 47.3 / 43.8 | 19.5 / 18.8 |
| chat, stills | Linux | 0.84 / 0.83 | 1.91 / 1.79 | 30.8 / 26.8 | 16.7 / 12.8 |
| chat, stills | Android | 1.39 / 1.29 | 2.95 / 3.26 | 29.6 / 29.5 | 11.8 / 13.2 |
| group, stills | Linux | 1.47 / 1.47 | 3.38 / 3.23 | 36.8 / 30.7 | 18.3 / 12.3 |
| group, stills | Android | 1.63 / 1.56 | 4.50 / 4.03 | 39.1 / 33.5 | 18.1 / 12.3 |

- **Steps and journey seconds differ by at most 0.47 s within a pair** (Android group, stills: 4.50 against 4.03 s). Most of a journey's step time is one or
  two steps that wait on the node (the chat's send, the group's invite). Android's chat step 6 took 0.08 s in one
  arm and 0.37 s in the other.
- **The row differs by up to 6.1 s (17%), and the first run's row by up to 6.0 s.** These are dominated by work that is not the
  app's: the seed making the other person and the group, the node answering, the recorder starting. Linux's
  `entry` alone took 4.7 to 12.3 s across these legs.
- **Clips and stills runs are not comparable in seconds.** A clips run holds the pace (1 s a step, 3 s at the end),
  and a stills run does not, so the same journey's row is 32 s filmed and 27 to 31 s with stills.

## Screens: what differed and why

### Stills between arms

| Run | Moment | Platform | `pixel_diff` | Floors (A, B) | `beyond_noise` | What differs |
|---|---|---|---|---|---|---|
| variant | `you_step` | Linux | 4.572% | 2.51%, 2.89% | true | the school of fish |
| variant | `you_step` | Android | 1.531% | 1.94%, 2.02% | false | the school of fish; status-bar icons |
| variant | `done` | Linux | 0.127% | 1.0, 0.123% | false | a still mid-transition (below) |
| variant | `done` | Android | 0.0152% | 0, 0 | true | the status-bar clock (one minute) |
| chat | `people` | Linux | 0.094% | 0, 0 | true | the person's key id |
| chat | `people` | Android | 0.195% | 0, 0 | true | the person's key id; 4 pixels of anti-aliasing |
| chat | `chat_open` | Linux | 0.026% | 0, 0 | true | the message's timestamp (milliseconds) |
| chat | `chat_open` | Android | 0.053% | 0, 0 | true | the message's timestamp |
| chat | `sent` | Linux | 0.052% | 0, 0 | true | both messages' timestamps |
| chat | `sent` | Android | 0.110% | 0, 0 | true | both messages' timestamps |
| group | `members` | Linux | 0.087% | 0, 0 | true | the founder's key id |
| group | `members` | Android | 0.246% | 0, 0 | true | the founder's key id; the status-bar clock |
| group | `picker` | Linux | 0.156% | 0, 0 | true | two key ids |
| group | `picker` | Android | 0.390% | 0, 0 | true | two key ids; the status-bar clock |
| group | `confirm` | Linux | 80.99% | 0.831, 0.828 | false | the confirm sheet sliding in, caught at two points |
| group | `confirm` | Android | 37.81% | 0.378, 0 | false | the scrim fading in: absent in arm A, drawn in arm B |
| group | `invited` | Linux | 0.093% | 0, 0 | true | the founder's key id; the invite's deadline (one digit) |
| group | `invited` | Android | 0.282% | 0, 0 | true | the key id; the deadline; the status-bar clock |

- **The school of fish.** The first run draws an animated school at the top of its first and last steps. Two frames
  of one arm 0.4 s apart differ by 1.9 to 2.9%, so two arms differ by as much. Every differing region of these
  stills is in the top fifth of the screen, where the school swims. The 4.43% that CIRISHarness#28 read as a
  blinking caret (run 49042962093) is the same school: its regions are two boxes across the top 18 to 21% of the
  still. This branch holds the school still in test mode (`UxVariants.holdsStill()`, read in `SchoolBand`); a scene
  that wants the motion asks with `CIRIS_VARIANT_MOTION=on`. **With it held still** (run 50442263443),
  `you_step` is identical between the arms on Linux (0.0, the same sha256) and 0.0148% on Android, against
  1.531% before. What is left on Android is the status-bar clock (300 pixels, the box at x 0.069, y 0.010) and
  14 pixels that differ by one level. Both arms' floors are 0, so `beyond_noise` is true there, which is the
  zero floor again (CIRISHarness#83); with the status bar masked (CIRISHarness#81), it is 14 pixels (0.0007%).
- **A still taken mid-transition.** In the second variant run `done` again caught the start-up screen leaving: on
  Linux both stills are the same and both floors are 1.0; on Android arm A was still at "Loading services" and arm B
  at "Ready", 2.6% apart, within arm A's own floor of 2.6%. Linux's `done` in the first run landed on the start-up screen in one arm ("Ready", 1.0 s) and
  on "Verifying token with backend" in the other (2.0 s), and arm A's second frame was already the next screen, so
  its floor was 1.0, the whole still. The engine takes a still when the step returns, not when the screen settles
  (CIRISHarness#81). The screen it landed on, Contacts reading "missing bearer session token", is CIRISClient#554.
- **Data that differs every run**: key ids (each run mints its own), message timestamps to the millisecond, the
  invite's deadline to the minute, and Android's status-bar clock. None is noise in the drawing; each is a value
  that is different in each run. Together they are 0.03 to 0.39% of a still a moment (the most: Android's group picker, two key ids and the clock).
- **A floor of 0 makes any difference "beyond noise".** On a settled screen two frames 0.4 s apart are identical,
  so the floor is 0 and `beyond_noise` (more than 1.5 times the floor) is true for one changed digit. All six chat
  moments and six of the eight group moments were flagged that way; the two that were not are the transitions,
  whose floors were large.

### Clips between arms

The clips were compared frame by frame at each step's time on the cut list (the recorder writes a frame only on a
change, so a step's frame is the last at or before it).

- **The video encoding.** On the same screen, from 0.15 to 0.9% of pixels differ, nearly all by 1 or 2 levels and
  at most 22, in soft bands along edges and text. Above a tolerance of 16, what remains is the data above.
- **The same data** as the stills: timestamps, key ids, the deadline, the clock.
- **Transitions.** Linux's group step 8 caught the invite's confirm sheet sliding in at two different points: 90% of
  pixels differ (6.2% by more than 16), because the scrim darkened the whole window by different amounts. Android's
  chat step 6 is the same, at 5.6%.
- **Frame timing.** On Android the recorder's frames fall at different times in each arm (step 8 of the chat at
  4.14 s and 4.40 s), so a step's frame can be before the screen changed in one arm and after it in the other.

## Thresholds proposed for the A/B (#546)

Each one is what these pairs showed as the difference between two runs of one build, with a margin.

| Measure | Proposed | Why |
|---|---|---|
| Steps, the person's steps, navigation, the plan | exact: any difference is the variant | No pair differed. They come from the plan, not from the run. |
| Step seconds, and the journey's `wall_s` | a difference counts above 0.75 s and 25% | The largest A/A difference was 0.47 s (Android group, 4.50 against 4.03 s; 10%). |
| The journey's row (`wall_seconds`), and the first run's row | not a verdict; reported only | Up to 6.1 s (17%) between identical arms, and the first run up to 6.0 s (33%), most of it the seed, the node and the recorder. |
| A still, data masked | a difference counts above 0.25% of pixels at a tolerance of 16 levels | With data masked or equal, the differences left were 4 pixels of anti-aliasing at 1 level. Unmasked data was 0.03 to 0.39% a moment, so 0.25% holds only with the data masked or seeded. |
| A still, the floor | a floor of at least 0.25%, not 1.5 times a floor of 0 | A floor of 0 flagged one changed digit as beyond noise at 12 of 14 moments (CIRISHarness#83). |
| A still mid-transition | not compared: retake when the step's two frames differ | Transitions gave floors of 0.38 to 1.0 (`done`, `confirm`); a still taken too early, not a difference between arms (CIRISHarness#81). |
| A clip frame | a difference counts above 0.5% of pixels at a tolerance of 16, outside transitions | Encoding moved up to 0.9% of pixels, by at most 22 levels. Above 16 levels, encoding and the unmasked data together left at most 0.21% on a settled screen. |

The masks this needs, as fractions of the still: the status bar on Android (y 0 to 0.035), key ids under a person
or a member, message timestamps, and the invite's deadline line. They move with the layout, so a moment's `mask:`
is set per moment. Whether to mask or to give the runs fixed data (a fixed clock in the app's test mode, seeded key
ids) is open; CIRISHarness#81 asks the engine for a status-bar demo mode, CIRISHarness#83 for a minimum floor and masks
that follow the data, and the rest is for the A/B's owner (#546) to decide.

## What this does not show

- iOS, macOS and Windows were not run.
- Each figure is from one pair. Two or three more pairs would make a range, not a point; the thresholds above have
  a margin for that and should be re-read when the A/B's first runs are in.
- The school held still was measured in one variant pair (run 50442263443), on Linux and Android only.
