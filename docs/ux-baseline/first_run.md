# Before: a person finishes setup

A new CIRIS ID on a device that has none, to the destination `new_id` (`testing/gate/case_overlays/destinations/first_run.yaml`).

- **Run:** CIRISClient run 49216217860, 2026-12-14, spec `capture_all`, `capture: clips`, pace one second a step.
- **Versions:** client 0.6.11 (main at `2243d8a2`), ciris-server v0.6.13, CIRISHarness v0.9.0.
- **Result:** the destination held on all five platforms; every clip verified.

## Numbers

| Platform | Mode | Screens | Steps | The person takes | The app takes | Answers | Clip | Frames |
|---|---|---|---|---|---|---|---|---|
| Linux | device only | 4 | 28 | 10 | 10 | 8 | 13.0 s | 65 |
| macOS | device only | 4 | 28 | 10 | 10 | 8 | 18.4 s | 92 |
| Windows | device only | 4 | 28 | 10 | 10 | 8 | 12.0 s | 60 |
| Android | device only | 4 | 28 | 10 | 10 | 8 | 14.6 s | 65 |
| iOS | with the agent | 5 | 35 | 12 | 13 | 10 | 19.0 s | 721 |

The plan names three of the app's steps "press" (`open_signin`, `open_options`, `open_disclosure`, and on iOS
`open_device`). They are reads the wizard asks when a step opens, not controls (CSD-083), so they are counted as
the app's. The registry does not yet say who performs an act; that is asked of it as draft 7.

The screens are You, Secure, Private and Review; the iOS app carries the agent, so it has Your agent as well.

## What the person does (Linux, macOS, Windows, Android)

1. Chooses a local account (1 press).
2. **You:** picks "18 or older", types a name, a username, a password and the password again, presses Next (6).
3. **Secure:** presses Next (1).
4. **Private:** presses Next (1).
5. **Review:** presses Apply (1).

Then the app runs seven items by itself (identity, claim, session, age, visibility, privacy, open), each answered by
the device's server, and opens. With the three reads above, that is ten steps the app takes.

On iOS the person also answers "Your agent" with "no" and presses Next (12 steps); the app runs nine items and
four reads.

## What the clips show

- The first frames are the You step ("Tell us about yourself").
- The clip ends on the startup screen ("Loading services", "Agent Runtime Ready!"). It stops when the app takes its
  last step, so the first screen the person can use is not on film.
- On Android, a frame at 8 seconds shows step 3 of 4 with an empty page and "More below".

## Files

`first_run-<platform>.mp4`, `first_run-<platform>.clip.json` (the verification), `first_run-<platform>.cuts.json`
(the time of every step) and `first_run.run-record.json`, on the release `ux-baseline-0.6.11`.

## Not in this recording

- The first screen after setup. The run spec needs a last moment that waits for it.
- An earlier filmed run on the tree just before 0.6.11 (run 49167905480) is not kept; its artifacts expire on
  2026-12-27.
