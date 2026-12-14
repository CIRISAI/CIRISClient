# Before: a person adds a second device

A phone is added to the CIRIS ID a person already has on a desktop. The desktop is taken to the destination `new_id`
first, because the task needs an ID to add to. Then the phone is taken to `add_device` of it
(`testing/gate/case_overlays/destinations/first_run.yaml`: the destination and the conversation `add_device`, cards
CSD-094 on the desktop, CSD-083, CSD-093 and CSD-147 on the phone).

- **Run:** CIRISClient run [49226253460](https://github.com/CIRISAI/CIRISClient/actions/runs/49226253460),
  2026-12-14, spec `testing/gate/harness_runs/ux_before_add_device.yaml`, mode `scene`, `capture: marketing` (clips
  and stills), pace one second after each step the person takes and two seconds after each beat.
- **Devices:** `a`, the desktop app on a Linux runner (a 1200 x 800 window); `b`, the Android app on an emulator on
  a second runner (Pixel 2 profile, Android 11, 1080 x 1920). Each device has its own node. Both nodes start as a
  shipped install does and meet through the canonical.
- **Versions:** client 0.6.11 (`client/` as on main at `2243d8a2`; the run's commit is `4b39c73d`, which changes
  only the run spec, the caller and the test host), ciris-server v0.6.13, CIRISHarness v0.9.0 plus
  CIRISHarness#55 (commit `f4dbb117`), released since as v0.9.1.
- **Result:** the scene passed, 66 of 66 steps, every beat `pass`. Both screens drew the same number, `339036`
  (the plan's `agree` step reads it from each screen). The phone ended signed in. Afterwards the phone's node
  reported one direct link to another node (recorded, not judged). Both clips were verified by the engine and read
  again by hand.

## Numbers

The task itself is steps 28 to 64 of the plan. Steps 1 to 27 are the desktop's own first run, and steps 65 and 66
sign both devices out at their nodes.

| Device | Part | Screens | Steps | The person takes | The app takes | Answers | The engine's | Clip | Frames |
|---|---|---|---|---|---|---|---|---|---|
| Desktop `a` (Linux) | the task | 1 and a sheet | 12 | 3, and 3 taps to reach the screen | 2 | 4 | 3 | 156.0 s | 780 |
| Phone `b` (Android) | the task | 4, then People | 25 | 9 | 9 | 6 | 1 | 134.6 s | 403 |
| Desktop `a` (Linux) | its own first run, before the task | 4 | 27 | 10 | 11 | 6 | 0 | in the same clip | |

How the columns are counted:

- **The person takes** is presses, picks and typed fields. On the desktop: `device_open`, `device_approve_open`
  and the confirm `device_approve`. On the phone: `you_add_device`, the name, the code, `send`, `you_next`,
  `secure_next`, the pick of who can find you, `private_next_review` and `review_apply`.
- **The 3 taps to reach the screen** are not steps of the cards. The plan says "open IdentityManagement" and the
  engine goes there the way the app's own navigation does: My things, Devices & keys, then the keys screen.
- **The app takes** is what the app does by itself: on the desktop its two polls for requests; on the phone the
  wizard's three reads as its steps open (`open_signin`, `open_options`, `open_disclosure`), the section's probe,
  the hand-off to Review, three Apply items (`run_join`, `run_session`, `run_privacy`) and `auto_open`.
- **Answers** are the node's.
- **The engine's** are not a person's and not the app's: on the desktop the navigation, reading the code off the
  screen and comparing the two screens' numbers; on the phone an observation of its node's links.
- **This page and [first_run.md](first_run.md) count four acts differently.** The plan prints `open_signin`,
  `use_local`, `open_options` and `open_disclosure` as "press ...", and first_run.md counts them with the person.
  CSD-083 says they are reads the wizard makes when a step opens, "not controls", and the plan marks them `app`.
  This page follows the card. Counted the other way, the phone has 12 steps of the person's and 6 of the app's,
  and the desktop's first run 14 and 7.
- The picks of "Only people I add" on both devices come from the spec (`answers.visible: false`). A test device
  is not announced. A person who keeps the screen's own choice does not make that pick.

### Seconds

A filmed run is paced, and a scene across two runners also waits on the mailbox between them. So these are not a
person's time.

| What | Seconds |
|---|---|
| The whole scene, first step to last, with its holds | 156.4 |
| The desktop's 40 steps, without holds (scene record) | 7.5 |
| of those, its 12 steps of the task | 3.4 |
| The phone's 26 steps, without holds, on the phone's own runner (worker record) | 4.4 |
| The phone's 26 steps as the desktop's runner timed them, mailbox included (scene record) | 94.5 |

One step on the phone took 1.9 to 9.3 seconds as the desktop's runner timed it, mailbox included, and 0.0 to 1.1
seconds for the phone to perform. Compare the two arms of an A/B on the worker record's seconds and on the step
counts, not on the scene record's seconds for the phone.

| Beat | Device | Steps | Seconds, with holds |
|---|---|---|---|
| `owner_makes_id` | desktop | 1 to 27 | 14.2 |
| `owner_shows_code` | desktop | 28 to 33 | 5.9 |
| `phone_first_step` | phone | 34 to 35 | 10.6 |
| `phone_sends_code` | phone | 36 to 40 | 22.6 |
| `same_number_and_words` | both | 41 to 43 | 10.5 |
| `owner_approves` | desktop | 44 to 47 | 3.6 |
| `phone_finishes` | phone | 48 to 64 | 58.6 |
| `both_landed` | both | a wait | 5.0 |
| `end` | both | 65 to 66 | 8.4 |

## What the person does

On the desktop, already signed in:

1. Opens My things, then Devices & keys, then the keys screen (3 taps).
2. Presses the control that starts accepting requests (1). The page then draws a QR code, the code as text (277
   characters with its hyphens), a Copy button and a countdown from ten minutes.

On the phone, on its first setup screen:

3. Presses the control that adds this device to an existing CIRIS ID (1). It is below the fold of that screen on
   this phone, so the person scrolls to it first.
4. Types a name for the device, which the screen marks optional, enters the code, and sends the request (3). In
   this recording the engine types the code. A person scans the QR code or pastes the code.

On both:

5. Reads the six digits and five words on the phone and on the desktop. On the desktop they are below the fold of
   the page until it is scrolled.

On the desktop:

6. Presses the request's approve button, then Approve on the sheet "Add this device?" (2).

On the phone:

7. Presses Next on the first screen and on "Keep this device yours" (2).
8. On "Your privacy": picks "Only people I add" and presses Next (2).
9. On Review: presses Apply (1).

Then the phone runs three items by itself ("Join your CIRIS ID", "Sign you in", "Save your privacy choices"),
shows the startup screen, and opens on People.

## What the clips show

One line for each beat. Times are from the desktop clip, whose clock is the scene's.

| Beat | The desktop clip | The phone clip |
|---|---|---|
| `owner_makes_id`, 0 to 14 s | The setup screens, then "Setting up" with each line turning to Done. | The first setup screen, "Tell us about yourself", waiting. |
| `owner_shows_code`, 16 to 22 s | "Devices & keys", "My keys", then "Approve a new device" with the QR code, the code and "Accepting new requests: 9:59". | The same first screen. |
| `phone_first_step`, 24 to 35 s | The code, and the countdown running. | The page scrolls and becomes "Add this device", with "Add this device to your CIRIS ID". |
| `phone_sends_code`, 37 to 59 s | The same. | The name `qa-49226253460-1-android-b` is typed, then the code. "Reaching your other device..." appears. |
| `same_number_and_words`, 61 to 72 s | The top of the same page. The request is below the fold. | "Check that this number and these words match the ones on your other device: 339 036". The words are under "More below". |
| `owner_approves`, 74 to 78 s | The page scrolls to "Does this match your new device? 339 036, science recycle total assist current", "Waiting for your decision". The sheet "Add this device?" opens and Approve is pressed. The request's line then says "Added". | The same number. |
| `phone_finishes`, 80 to 138 s | The same page: the line "Added", and under it "Confirmed. The device is added when its line below says Added." | "Keep this device yours", "Your privacy" with "Only people I add" picked, "Setting up" with its three lines, the startup screen ("READY", "Authenticating..."), then People. |
| `both_landed` and `end`, 140 to 156 s | The same page, the line "Added". | People. The clip's last frame is People with its list still loading. |

The stills, each taken in two frames:

| Still | Device | After step | What it shows |
|---|---|---|---|
| `owner_code` | desktop | 33 | "Approve a new device": the QR code, the code, the countdown. |
| `phone_first_step` | phone | 35 | "Add this device", before anything is typed. |
| `phone_match` | phone | 42 | The name and the code filled in, and "339 036". |
| `owner_match` | desktop | 46 | "339 036", the five words, and the sheet "Add this device?" over them. |
| `owner_approved` | desktop | 48 | The request after Approve: its line says "Added", 21 seconds after it was shown. |
| `phone_done` | phone | 64 | People, with "No contacts yet". |
| `owner_end` | desktop | 65 | The same page 65 seconds later, the line still "Added". |

## Files

On the release [`ux-baseline-0.6.11`](https://github.com/CIRISAI/CIRISClient/releases/tag/ux-baseline-0.6.11),
each with its sha256 in `SHA256SUMS`. In the run they are the artifacts named in the last column.

| File on the release | What | Artifact of the run |
|---|---|---|
| `add_device-linux-a.mp4` | the desktop's clip, 156.0 s, 780 frames, 1200 x 800 | `harness-clips-linux` (`a.mp4`) |
| `add_device-android-b.mp4` | the phone's clip, 134.6 s, 403 frames, 1080 x 1920 | `harness-clips-android` (`b.mp4`) |
| `add_device-<platform>.clip.json` | the engine's verification of the clip | `harness-clips-<platform>` (`manifest.json`) |
| `add_device-<platform>.cuts.json` | the time of every step, beat, still and clip edge | `harness-capture-<platform>` (`cuts.json`) |
| `add_device-linux-a.<still>.png`, 4 files | the desktop's stills | `harness-capture-linux` (`stills/`) |
| `add_device-android-b.<still>.png`, 3 files | the phone's stills | `harness-capture-android` (`stills/`) |
| `add_device-<platform>.stills.json` | the stills' manifest | `harness-capture-<platform>` (`stills/manifest.json`) |
| `add_device-linux.scene-record.json` | the scene's record: the plan and every step | `harness-records-platform-linux` (`scene-linux.json`) |
| `add_device-android.worker-record.json` | the phone's own steps and seconds | `harness-records-platform-android` (`worker-android.json`) |
| `add_device.run-record.json` | the merged run record | `harness-record` |

Each clip was read back with ffmpeg after download: the durations and frame counts above, and the sha256 in each
`clip.json`, are what was found. Frames were looked at from the start, the middle and the end of both clips.

## Running it again

```
gh workflow run harness-five-platform.yml -f mode=scene -f spec=ux_before_add_device \
  -f platforms="linux android" -f capture=marketing -f server_version=v0.6.13 -f duration_minutes=30
```

As an A/B, add `-f ab=<arm B's client>`. Both arms are planned from the cards of the commit the run is dispatched
from.

## Not in this recording

- **A Mac and an iPhone.** `ux_before_add_device_apple.yaml` is the same task with the same cuts. The cards plan it
  (73 steps) and resolve accepts it. It has not run.
- **How a person moves the code.** The engine reads the code from the desktop and types it on the phone. Scanning
  the QR code, Copy and Paste are not on film.
- **A person's time.** The run is paced, and each step on the phone waits for the mailbox between the two runners.
  The phone's clip is slower than a person.
- **The phone clip's own clock.** The clip lasts 134.6 s and was recorded over 176.6 s. The phone's
  `cuts.json` is on the runner's clock, so its times do not point at the same frames of the clip.
- **The node's own account of the join.** A scene checks each step against what the screen draws. It does not read
  the destination's post-conditions from the node afterwards (`GET /v1/setup/add-device` and the others), as a
  first run to one destination does.
- **A run on the released engine.** The run used CIRISHarness#55 at `f4dbb117`. That code is released as v0.9.1,
  which this repo now pins; the scene has not been run again on the tag.
- **A phone clip longer than three minutes.** `screenrecord` stops at 180 s, and a longer clip is joined from
  segments. That join failed in an earlier run (49221559712) and is fixed. This run's clip was 176.6 s, one
  segment, so the fix was shown on that earlier run's two segments by hand and in a unit test, not in CI.
- **An A/B.** This spec has run as one arm only.
