# CIRISHarness

The card-driven QA engine for CIRIS, as one package (`ciris-harness`, imported as `ciris_harness`).

This directory is laid out exactly as the CIRISHarness repository will be. Until that repository exists it lives
inside CIRISClient, and `harness/src/ciris_harness/` is the engine's only source: CIRISClient's old module names
(`testing/gate/card_plan.py` and the rest) are shims bound to these modules, not copies.

The rule for the split: definitions stay with their owners. The cards, overlays, dials, topologies, bindings and
run specs are the consumer's, named by the `ciris-harness.json` it commits at its root. The harness holds only the
engine.

## Install

    pip install "ciris-harness @ git+https://github.com/CIRISAI/CIRISHarness@v0.1.0"   # until it is on PyPI
    pip install -e harness/                                                              # from this tree

Python 3.10 or later. Dependencies: the standard library and PyYAML, and nothing else (`tests/test_layering.py`).

## Commands

    ciris-harness plan new_id --mode node                     # the card runner: plan, run, cover, chaos, dial, replay
    ciris-harness dial plan dials/five_devices.yaml
    ciris-harness components server=pin agent=none client=none
    ciris-harness resolve --github-output "$GITHUB_OUTPUT"    # the reusable workflow's resolve job
    ciris-harness verdict --merge records/ --github-output "$GITHUB_OUTPUT"
    ciris-harness platform run --leg '{"platform": "android", "mode": "run", "target": "new_id"}'   # one platform leg
    ciris-harness retry-on-fetch --cwd client -- ./gradlew assembleDebug   # a build retried only on a fetch failure
    ciris-harness --version

`python -m ciris_harness ...` is the same entry.

## What is here

| module | what it is |
|---|---|
| `harness_config` | the manifest (`ciris-harness.json`, versions 1 and 2), the engine list |
| `harness_ports` | the protocols a host implements (`Screen`, `Navigator`, `NodeReader`, ...) and `register()` |
| `csd_engine` | the one door to the card model (`check_csd5.py`, loaded by path from the manifest) |
| `card_plan`, `card_drive`, `card_dial`, `card_coordinator`, `card_reach`, `api_device`, `case_proxy` | planning and driving |
| `run_record` | the seeded, replayable run record; names the engine version from `importlib.metadata` |
| `first_run` | the card runner's command line |
| `components` | components to exact identities: `pin`, tags, `pypi:`, `wheel:<url>#sha256=`, `build:<ref>`, `edge:<rev>` |
| `run_spec` | the versioned run spec (`harness_run: 1`), a dial extended |
| `capped` | the cap: `duration_minutes` clamped to 60, job timeout, identity TTL, the run's deadline |
| `resolve`, `mesh`, `teardown`, `verdict` | the bodies of the reusable workflow's jobs |
| `stills` | stills at named moments, through the `Screen` seam, with a manifest |
| `platform_leg` | the platform port (H11): one app up on one runner, in the engine's order and limits, then the mode |
| `fetch_retry` | `retry-on-fetch`: a build retried only when its output names a fetch failure, never on a compile error |

## The reusable workflow

`.github/workflows/harness.yml` is called by a consumer's own short workflow (`workflow_call`) or run by hand
against any consumer (`workflow_dispatch`, input `consumer`). `examples/` holds the caller workflow, manifest and
run spec for CIRISClient, CIRISServer, CIRISAgent and CIRISEdge.

A mesh lives inside one run: `duration_minutes` defaults to 20 and is clamped to 60, each mesh-holding job's
`timeout-minutes` is 75 (the cap plus 15 for teardown and upload), every node gets `CIRIS_NODE_IDENTITY_TTL_S`
derived from the same duration, teardown runs under `if: always()`, and one mesh per repository runs at a time.

## Platform legs (H11)

The `platform` job runs one leg per requested platform (`linux`, `windows`, `macos`: a desktop app; `android`: an
emulator on a Linux runner; `ios`: a simulator on a macOS runner). The consumer supplies three things:

- **A declaration**, named by the manifest member `platform_legs`: per platform the build command (an argv, `${NAME}`
  from the job's environment, run through `retry-on-fetch`), its working directory, and any step limit it changes
  within the engine's ceilings. A platform it does not declare is `unimplemented` on that leg.
- **A host adapter**, registered with `harness_ports.register(platform=<factory>)`: a `PlatformHost` per platform
  with `boot`, `install`, `node`, `launch`, `health`, `entry` and `teardown`, each `(leg, timeout_s) -> str`.
  CIRISClient's is `testing/gate/platform_host.py`; `examples/agent/five-platform-modular-caller.yml` lists what
  CIRISAgent's would have to do, method by method.
- **Optionally, a setup hook** at `.github/actions/harness-platform/action.yml` (a composite action, run only when
  present) for what only an Action can do on the runner: another checkout, a second Python, an apt install, an app
  built by the consumer's own action. It reads `HARNESS_PLATFORM` and `HARNESS_SERVER_VERSION` / `_PYPI` /
  `_CANDIDATE`, and exports what its build line and adapter read through `$GITHUB_ENV`.

The engine owns the order (boot and install before the mesh clock; the clock starts at the node, which gets the
identity TTL; then launch, health, entry), each step's limit (a step that does not return is a TIMEOUT, by name),
teardown whatever happened (and again under `always()`), a record after every step (a leg killed mid-step names the
step it was in) and a board line per leg. After `entry`, mode `run` is the engine's card first run to the target,
then the run spec's suites whose `legs` name the platform; mode `suite` is the suites alone. A suite is an argv with
the leg's `{placeholders}` (`{name*}` for a word list, one argument each) and may `needs:` an earlier one. Every
step of the job has its own `timeout-minutes`, so a hang ends in a step and the records and the evidence still
upload (14 days).

## Verdicts

Four, and no partial credit: `pass`, `fail`, `unimplemented`, `error`. `unimplemented` is never a pass. A job the
harness cannot do yet (the native provider, a with-AI first run on a platform leg, a mode other than `run` or `suite`
on a leg, a Rust build for `edge:`) writes a record that says `unimplemented` and names why.

## Licence

AGPL-3.0-or-later, the same as CIRISClient (`LICENSE`).
