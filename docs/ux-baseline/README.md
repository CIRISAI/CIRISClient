# UX baseline: the app before the refactor

The recorded "before" of the UX refactor (CIRISClient#385): each of its four acceptance tasks on client 0.6.11,
planned from the cards and driven on real apps in CI by CIRISHarness. The same run specs are the A arm of every
A/B against the new shell.

The clips are kept on the release
[`ux-baseline-0.6.11`](https://github.com/CIRISAI/CIRISClient/releases/tag/ux-baseline-0.6.11), because a workflow
run's artifacts expire after 14 days. Each file there has its sha256 in `SHA256SUMS`.

| Task | Run spec | Page | Recorded |
|---|---|---|---|
| Finish setup | `testing/gate/harness_runs/capture_all.yaml` | [first_run.md](first_run.md) | five platforms |
| Add a second device | `testing/gate/harness_runs/ux_before_add_device.yaml` | [add_device.md](add_device.md) | a Linux desktop and an Android phone, on two runners |
| Find a chat with a person | not yet | not yet | no |
| Add someone to a group | not yet | not yet | no |

## How to read the numbers

- **Steps the person takes** are presses, picks and typed fields. Steps the app takes by itself, and answers of the
  device's server, are counted apart.
- **Seconds are paced, not a person's time.** A filmed run holds one second after each step the person takes
  (`pace: {step_s: 1.0}`), so a clip's length follows the step count. Compare steps and screens between arms, and
  seconds only between two runs with the same pace.
- A clip is `verified` when the engine read it back with ffmpeg and its length matches the run's window.
