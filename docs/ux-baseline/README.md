# UX baseline: the app before the refactor

The recorded "before" of the UX refactor (CIRISClient#385): each of its four acceptance tasks on client 0.6.11,
planned from the cards and driven on real apps in CI by CIRISHarness. The same run specs were the A arm of every
A/B against the new shell.

**A record, not a runnable baseline.** The grid of circles and tabs these runs drove was deleted in phase 2 of
CIRISClient#547; the destinations shell (CSD-149) is the only shell. The arm-A run specs are kept in [runs/](runs/),
out of `testing/gate/harness_runs/`, so no workflow, gate or test runs them. The same tasks in the one shell are
`testing/gate/harness_runs/ux_after_*.yaml`.

The clips are kept on the release
[`ux-baseline-0.6.11`](https://github.com/CIRISAI/CIRISClient/releases/tag/ux-baseline-0.6.11), because a workflow
run's artifacts expire after 14 days. Each file there has its sha256 in `SHA256SUMS`.

| Task | Run spec | Page | Recorded |
|---|---|---|---|
| Finish setup | `testing/gate/harness_runs/capture_all.yaml` | [first_run.md](first_run.md) | five platforms |
| Add a second device | `docs/ux-baseline/runs/ux_before_add_device.yaml` | [add_device.md](add_device.md) | a Linux desktop and an Android phone, on two runners |
| Find a chat with a person | `docs/ux-baseline/runs/ux_before_chat.yaml` | [chat_with_person.md](chat_with_person.md) | Linux, Android |
| Add someone to a group | `docs/ux-baseline/runs/ux_before_group.yaml` | [group_member_invited.md](group_member_invited.md) | Linux, Android |
| Noise: two runs of one build (A/A), and the variant reaching the app | `ux_before_chat.yaml`, `ux_before_group.yaml`, `demo_variant_ab.yaml` | [noise.md](noise.md) | Linux, Android, client 0.6.15 |

[predicted.md](predicted.md) sets these beside arm B, the destinations shell of CSD-149: plans from the cards, and
measured rows where a screen is built behind the variant (Task 2, CIRISClient#544).

The last two tasks start on a device that already has a CIRIS ID. Their run specs take the app through the first
run, then run the task as an engine journey (`ciris-harness plan <name> --mode node` prints its plan), so each run
leaves two clips per platform: the first run's, and the task's under `task/`.

The chat and group tasks were recorded on the app without the agent, which opens on People. The app with the agent
opens elsewhere, so its navigation is longer; that recording is not made yet.

## How to read the numbers

- **Steps the person takes** are presses, picks and typed fields. Steps the app takes by itself, and answers of the
  device's server, are counted apart.
- **Navigation** is the part of the person's steps spent reaching the screen: a circle, a tab, a row of a tab's
  list. Setup has no shell, so the first-run page has no such column.
- **Seconds are paced, not a person's time.** A filmed run holds one second after each step the person takes
  (`pace: {step_s: 1.0}`), so a clip's length follows the step count. Compare steps and screens between arms, and
  seconds only between two runs with the same pace.
  A task's clip also holds one second before its first step and two after its last, so it opens on the screen
  the person starts from and ends on the one they end on.
- A clip is `verified` when the engine read it back with ffmpeg and its length matches the run's window.
