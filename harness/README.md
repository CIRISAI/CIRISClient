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
    ciris-harness mesh --kind mesh --chunk '{"mode": "suite", "spec": "harness/runs/native.yaml", "target": "all"}'
    ciris-harness install --work "$W"                         # the components resolve decided, each in a venv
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
| `suite` | the suite port (H4): a consumer's command against the pinned components, its report ingested and redacted |
| `install` | the components `resolve` decided, installed in venvs on the runner and checked (`build:` unimplemented) |
| `native` | the native provider (H7): `ciris-server` nodes on loopback from a topology, the port plan, the schedule (H19) |
| `roll` | mode `roll` (H5): the long jump, a from-version's home booted by the to-version, the consumer's check the oracle |
| `peer_churn` | the native provider's built-in case `seat_peer_memory` (CIRISEdge#1117): throwaway peers against one seat, its heap read |
| `fetch_retry` | `retry-on-fetch`: a build retried only when its output names a fetch failure, never on a compile error |

## The reusable workflow

`.github/workflows/harness.yml` is called by a consumer's own short workflow (`workflow_call`) or run by hand
against any consumer (`workflow_dispatch`, input `consumer`). `examples/` holds the caller workflow, manifest and
run spec for CIRISClient, CIRISServer, CIRISAgent and CIRISEdge.

A mesh lives inside one run: `duration_minutes` defaults to 20 and is clamped to 60, each mesh-holding job's
`timeout-minutes` is 120 (bring-up 45, the cap 60, teardown and upload 15), every node gets `CIRIS_NODE_IDENTITY_TTL_S`
derived from the same duration, teardown runs under `if: always()`, and one mesh per repository runs at a time.

## The mesh job: suites, the native provider, the long jump

The `mesh` job installs what `resolve` decided (`install`: `pin`, tags, candidates, `pypi:`, `wheel:`, each in its
own venv, its `--version` or sha256 checked; `build:` and `edge:` are `unimplemented` by name, as the harness runs
no Rust or wheel build), then by mode:

- **`suite`**: the run spec's `suites:` without `legs:`. Each is a command (`{server_bin}`, `{target}`,
  `{known_red_flag}`, `{work}`, ...; `{{`/`}}` for a literal brace), run in the consumer's checkout in its own process
  group with `CIRIS_NODE_IDENTITY_TTL_S`, stopped at the mesh deadline or its own `timeout_minutes`. Its report is
  ingested by `format`: `native` (CIRISServer's report.json: PASS, SKIPPED unimplemented, FAIL, BROKEN/CRASH/
  UNREALIZABLE error, FIXED a fail under strict, KNOWN_RED listed in the `known_red` output), `agent` (the
  qa_runner's `--json`: PASS, SKIP unimplemented, the incidents gate's CANNOT CERTIFY an error), `junit`, `json`.
  The record is redacted by key (token, secret, password, authorization, api key, the suite's `redact:`) and by
  value (every such string, and every secret-named environment value, wherever it appears; CIRISServer#977).
- **`run`/`dial`** with a `topology`: the native provider boots it (canonical first, a bootstrap per node, the console
  claim per person, `hidden`; `droppable` and `fold` unimplemented), ports 5100-5299 (never a suite's or
  card_reach's), every home under the runner temp, registered with its process group and owner session for
  teardown; the clock starts at the first node and the watchdog runs teardown at the deadline. `schedule:` entries
  `add` (a `late` node or a new one), `kill` (`signal`, `restart_after_s`) and `restart` run at `t+<n>m|s`; one at or
  after the deadline is refused in `resolve`, and `flap`, `cut`, `upgrade`, `roll`, `wait` and `after:` timings are
  unimplemented by name. A dial whose devices are `platform: api` is planned from the consumer's cards and driven on
  the nodes (`api_device`, each with its node's owner session); then the suites run with `{nodes}`.
- **`roll`**: the spec's `roll:` (a from-version from PyPI, or a fixture artifact picked by the consumer's script),
  booted until ready and stopped; `baseline`; the to-version on the same home, a `deny` line in its log a fail; the
  consumer's `check` is the oracle. The `target` input is the from-version (or the fixture's `<run id>/<name>`).

## The case `seat_peer_memory` (CIRISEdge#1117)

Does a seat's memory grow with the number of peers that ever connected? `peer_churn.py` runs the server's own case
(CIRISServer `next/0.6.8` f67af51b, `stage_churn` + `stage_seat_memory`) on the native provider, with the same waits,
samples and option names:

- **The seat**: one node, a private root (`--bootstrap none`), claimed. Its heap is read first (the baseline).
- **The peers**: `churn` throwaways (default 200), `churn_wave` at a time (8). Each gets a fresh home under the work
  directory and boots bootstrapped only to the seat's loopback transport. Any other bootstrap is refused before the
  process starts. Each is claimed by a fresh person and announces. The case then waits (60 s, every 2 s) until the
  seat answers 200 on `GET /v1/federation/peers/<its key>`. This is the server's arrival signal: the node has no
  sync-complete signal. Then the peer is SIGKILLed and its home is deleted. Its log is kept.
- **The readings**: `GET /v1/node/diagnostics/memory` (`mallinfo2.uordblks`, `hblkhd`, `proc.RssAnon`) and
  `GET /v1/federation/metrics` (sessions started, ended and live, and kept-session gauges when the node has them).
  They are taken at the baseline, every `sample_every` peers (at the first wave boundary past each multiple), after
  the last peer, and after `settle` seconds. Each reading has its wall time, mesh time and peer count.
- **The verdict**: `fail` when the settled heap still holds more than `peer_heap_kb` (64) KiB per peer that has gone,
  or when a reading while peers come and go exceeds the baseline by more than `connected_heap_mb` (48) MiB. The
  record names the KiB per peer either way. `error` when fewer than nine in ten peers arrived. `mallinfo2` is glibc's
  count, so on macOS (or any non-gnu build) the case is `unimplemented`, naming the OS. The `ps` resident size is
  recorded there, but only as a number.
- **Known red**: `known_red: [{case: seat_peer_memory, issue: CIRISEdge#1117, versions: ["0.6.7"]}]` in the run spec
  (or the manifest's `known_red` file). On a listed version a failing memory step is listed still red and does not
  fail the run; `include_known_red` makes it a fail. A passing one is `fixed`, which is a fail under `strict`: take
  the mark off. Both appear in the workflow's `known_red` output.
- **Returning peers**: `returning` (3) homes are kept. They come back after the settle and again after a seat
  restart. Each must be known to the seat again, in session with it again, and quiet. The leg the issue asks for (the
  running seat drops a gone peer's state on demand) is `unimplemented` by name: no route forces it and no gauge shows
  it. Asking for that leg (`return_after_drop: true`) makes the case `unimplemented`.
- **The cap**: `resolve` estimates the case's mesh time: seat, `churn x per_peer_s`, settle, returning legs. It
  refuses a `churn` that does not fit and says how many peers would. At `per_peer_s` 1.0 that is 840 peers in 20
  minutes. That figure is three times the server's Linux bench (0.335 s per peer at wave 8). This Mac measured 0.15.

Two ways to run it. Natively: `examples/server/seat-peer-memory.yaml`, or dispatch mode `run` with target
`seat_peer_memory` (the defaults, no known-red mark). Through the suite port, with the server's own rig:
`examples/server/seat-peer-memory-suite.yaml`. That way needs Linux and has no returning half.

`examples/server/` (mesh-harness and upgrade-longjump) and `examples/agent/` (upgrade-longjump) are callers, each
saying line by line what of the workflow it replaces is covered and what is not.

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
harness cannot do yet (a `build:` component, a droppable link, a with-AI first run on a platform leg, a mode other than `run` or `suite`
on a leg, a Rust build for `edge:`) writes a record that says `unimplemented` and names why.

## Licence

AGPL-3.0-or-later, the same as CIRISClient (`LICENSE`).
