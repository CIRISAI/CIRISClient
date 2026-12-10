# Lifting the card runner into CIRISHarness

This is what moving the card-driven QA runner into its own repository, CIRISHarness, takes, and how far it has
gone. The engine is now a package, `ciris-harness` (import name `ciris_harness`), laid out in `harness/` exactly as
the CIRISHarness repository will be: `pyproject.toml`, `src/ciris_harness/`, `tests/`, `examples/`,
`.github/workflows/harness.yml`, `README.md` and the AGPL `LICENSE` this repo carries. Lifting it is copying
`harness/` to a new repository. This file says what moved, what stays, and what each consumer writes.

The rule for the split (Eric): definitions stay with their owners. The cards, overlays and dials stay here, the
adapter manifests in CIRISAgent, the topology catalogue in CIRISServer. The harness holds only the engine, pinned
versions and dials.

## 1. What moved: the engine

The list is `ENGINE_MODULES` in `harness/src/ciris_harness/harness_config.py`, and the package is exactly that list
(the layering tests fail otherwise). `harness/src/ciris_harness/` is the engine's only source here: each old name,
`testing/gate/<module>.py`, is a shim that binds `testing.gate.<module>` to `ciris_harness.<module>` (the same module
object, so a patch of one is a patch of the other) and defines nothing. `testing/__init__.py` puts `harness/src`
first on the import path, so `python3 -m testing.gate.first_run`, the workflows and the tests run this tree's engine
with nothing installed, and an older `ciris-harness` in the interpreter cannot stand in for it.

| module | what it is |
|---|---|
| `harness_config` | `HarnessConfig`, the manifest reader, the engine list |
| `harness_ports` | the protocols (`Screen`, `Navigator`, `NodeReader`, `Executor`, `Rendezvous`, `ReachProvider`), the failure type, `register()` |
| `csd_engine` | the only route from the engine to the card loader and the explorer (see section 3) |
| `card_plan` | the planner over the explorer: traces, cover, chaos, the destinations check |
| `card_drive` | drives one device (a `Screen`) through a trace, then reads the node's post-condition |
| `card_dial` | dials: several devices, conversations, cross-device assertions |
| `card_coordinator` | one coordinator, local, remote and worker executors, the rendezvous kinds |
| `card_reach` | reachability providers (built in: `canonical`, `local`; `register_provider` for more) |
| `case_proxy` | fault injection in front of a node, with `/queue` |
| `api_device` | an executor for a device that is a bare HTTP API, not an app |
| `run_record` | the run record, digests, redaction, replay comparison |
| `first_run` | the CLI (`plan`, `run`, `cover`, `chaos`, `dial`, `worker`, `relay`, `reach`, `replay`) and the five-platform entry `establish` |
| `components` | every component (server, agent, client, edge) to one identity, lifted from `server_version.py` / `agent_version.py` (H2) |
| `run_spec` | the versioned run spec (`harness_run: 1`), a dial extended; `devices[].display_name`, `stills` |
| `capped` | the cap on the time a mesh is held, the mesh clock and watchdog, the identity TTL, the job literal (H18) |
| `resolve`, `mesh`, `teardown`, `verdict` | the bodies of the reusable workflow's jobs (H3) |
| `stills` | stills at named moments through the `Screen` seam, with a manifest beside the record (H20) |

The console entry is `ciris-harness` (`python -m ciris_harness`): the card runner's commands, plus `resolve`,
`components`, `mesh`, `teardown` and `verdict`.
`testing/test_harness_layering.py` keeps the package liftable. It reads every import in the package with `ast`,
including imports inside functions, and fails on anything that is not the standard library, PyYAML or another
module on the list, on a relative import and on any use of `sys.path`; it fails when the package and the list
differ, and when a shim carries code of its own. Its plants: eight kinds of import, a shim with a `def`, a shim
that does not bind itself. The package carries its own copy, `harness/tests/test_layering.py`, for when it stands
alone.

The move's only edit inside the modules was the package name (`from testing.gate import card_plan` became
`from ciris_harness import card_plan`). The package's own tests are in `harness/tests/` and need nothing of this
repo. The tests that plan from this repo's cards stay here (`test_card_runner.py`, `test_case_proxy.py`,
`test_case_proxy_queue.py`, `test_harness.py`, `test_harness_stills.py`, the fake app `card_fake_app.py`); in
CIRISHarness they need a pinned copy of the cards as a fixture (section 5).

## 2. What stays here, and why

- **The cards** (`FSD/CSD/`), **the destinations overlay** (`testing/gate/case_overlays/destinations/first_run.yaml`),
  **the case overlays** and **the dials** (`testing/gate/dials/`). These are definitions, and this repo owns them.
- **The gate**, `packaging/check_csd5.py`. It checks this repo's cards against this repo's Kotlin and writes this
  repo's TLA+ and cases. It keeps its own `ROOT`, `CARDS`, `REGISTRY` and `BASELINE`, set from where the file
  sits. That is correct for a tool of this repo, and it is why `python3 packaging/check_csd5.py` works with no
  arguments exactly as before. `test_harness.py::Config::test_the_gate_and_the_manifest_name_the_same_inputs`
  checks that the gate's paths and the manifest's are the same, so the two cannot drift apart.
- **This repo's adapters**, `testing/gate/host_adapters.py`. This is the only module that imports
  `testing.driver.TestAutomationServer`, `nav_map`, `run_flows`, `flow_helper` and `session_fixture` for the
  engine. The manifest names it (`"adapters": "testing.gate.host_adapters"`). The engine imports it by that name the
  first time it needs a host part, and calls `register_host()`.
- **The rest of the QA runner**: `run_flows.py`, `flow_spec.py`, `session_fixture.py`, `testing/driver.py`,
  `nav_map.py`, the flows. They drive this repo's app.
- **`case_flows.py`** stays for now. It takes its paths from the configuration and reaches the gate only through
  `csd_engine`, with no `sys.path` edit. Its drive path still imports `flow_helper`, `driver` and `run_flows`
  directly, so it would fail the layering test. Lifting it means moving its drive path onto `harness_ports`.

## 3. The engine and the gate: a facade, not a split

The planner needs only the card loader and the explorer, not the Kotlin scan, the TLA writer, the baselines or the
CLI. The boundary is `testing/gate/csd_engine.py`.

- It names exactly what the runner uses (`EXPORTS`, plus three private helpers under public names in `RENAMED`).
  Any other name raises `AttributeError ... is the gate's, not the runner's`.
- It loads the module from the path in the configuration (`card_model`) with `importlib.util`, not `sys.path`. It
  registers that module as `check_csd5`, so the gate's tests and the runner share one module object.

The split was not done because it cannot be done mechanically. The self-test plants defects by assigning the
module's own globals (`COLLAPSE`, `FORCE_COLLAPSE`, `read_mentioned`, `PART_BUDGET`, `MAX_STATES`, `CARDS`,
`BASELINE`, `DEAD_ENDS_BASELINE`, `ROWLESS_BASELINE`), and `Model` and `Explorer` read those globals when they run.
If `Model` and `Explorer` moved into their own module, those assignments would patch names the moved code no longer
reads. The self-test would still report 171/171 while testing less, and nothing would show it. Doing the split
properly means changing the self-test to patch the engine module and showing each plant still goes red. That is a
change to the gate, so it should be made and reviewed on its own.

Until then, the lift has two options. CIRISHarness can take `check_csd5.py` from a pinned CIRISClient commit as the
`card_model` (it is one file and already loaded by path), or the split can be made here first. The first works
today. The second is cleaner. The model also reads three inputs of its own from paths fixed in the gate: the
English strings (`EN_JSON`, for `reason:` keys), the namespace registry (`NAMESPACES`) and `transitions.json`
(`TRANSITIONS`). A consumer that loads another repo's cards gets this repo's copies of those three inputs (open
question 2).

## 4. The manifest a consumer commits

Each consumer commits `ciris-harness.json` at its root. This repo's:

```json
{
  "harness": 2,
  "host": "CIRISClient",
  "cards": "FSD/CSD",
  "registry": "packaging/csd5/ui_primitives.json",
  "card_model": "packaging/check_csd5.py",
  "overlays": "testing/gate/case_overlays",
  "destinations": "testing/gate/case_overlays/destinations/first_run.yaml",
  "cases": "packaging/csd5/cases.json",
  "dials": "testing/gate/dials",
  "source_root": "client",
  "adapters": "testing.gate.host_adapters"
}
```

In version 2 only `host` is required. `cards`, `registry` and `card_model` are needed only by a command that plans
cards, which names every one missing (`this command plans cards and needs the harness members ...`), so the
server, edge and RATCHET load a configuration without the client's cards. Version 2 adds flat path members:
`runs`, `topologies`, `bindings`, `known_red`, `log_gate`, `baselines`, `strings`, `namespaces`, `transitions`,
`formal`, `csd4_catalog`, `csd4_requirements`. Version 1 is still read exactly as before (the card members
required, the version-2 members refused by name with "make it `harness: 2`"). A member that a command needs but
the manifest does not set fails by name (`this run needs the harness member destinations`). Each member is resolved from an argument
(`first_run --manifest/--cards/--destinations/--cases`), then the manifest, then `CIRIS_HARNESS_<MEMBER>`. Paths in
the manifest are relative to the manifest's directory. The manifest is found from `--manifest`, then
`$CIRIS_HARNESS_MANIFEST`, then the first `ciris-harness.json` in the working directory or one of its parents. Nothing
is worked out from where the code sits. An unknown member, a member of the wrong type, a path that does not exist,
or a `harness` version other than 1 or 2 fails loudly, naming the member.

## 5. Pinning: how a consumer names the cards' commit

The engine and the definitions are pinned separately, as RATCHET pins its cases and its engine:

- **The engine by version.** A consumer pins `ciris-harness==X.Y.Z`, or a git URL at a tag until it is published.
  `run_record.engine_version` writes the installed distribution's version (`importlib.metadata`) when it is the
  package that is running, else `git describe` of the tree the package sits in (as here, in-tree), else the
  declared `__version__`, and says which; the consumer's `git describe` is written beside it. The reusable workflow
  installs the version in its `HARNESS_VERSION`, which a test holds to `__version__`.
- **The cards by commit, checked by digest.** A consumer that does not own the cards (the server, the agent,
  RATCHET) vendors them at a CIRISClient commit into a directory its manifest names. It records that commit next
  to them, for example in a `PIN` file, the way `packaging/csd5/PIN.tsv` pins the registry here. Every run record
  holds the sha256 of each card it read, the registry, the overlay and the dial. `replay <record>` re-plans and
  fails before driving anything if the plan has changed. It names the input whose digest moved and the first step
  that differs. A consumer's CI can replay a committed record on every bump of the pin. A red replay means the
  bump changed what is driven, and the record has to be recut on purpose.

## 6. What each consumer would write

### CIRISServer: `add_device` between two bare nodes, from its topology

The server's rig (`harness/native`) boots nodes from `topology.py` (`pair`, `pair-via-canonical`, ...) and drives
them over their HTTP API. `stage_add_device` in `scenarios.py` hand-writes the same exchange the cards describe:
`POST /v1/self/add-device`, then `POST /v1/setup/add-device` with the code. With the harness, the server keeps its
topology and writes bindings. The steps come from the cards:

```python
# harness/native/card_dial.py  (the server's own file)
from ciris_harness import api_device, card_coordinator as cc, card_dial as cd, card_plan as cp
from ciris_harness.harness_config import HarnessConfig

cfg = HarnessConfig.resolve()            # the server's ciris-harness.json: cards vendored at a pinned commit
j = cp.Journey(cfg=cfg)
steps = cd.conversation(j, "add_device", {"approver": "alice", "joiner": "phone"}, texts, {"visibility": "only_added"})["steps"]
nodes = boot(topology["pair"])           # the server's own topology.py: unchanged
ex = {n: api_device.ApiDevice(n, {"node": nodes[n].url}, BINDINGS[role], texts) for n, role in (("alice", "approver"), ("phone", "joiner"))}
report = cc.Coordinator(ex).run(steps)
```

`BINDINGS` is the server's: which route reads `device_contact_code` (`GET /v1/self/add-device`, `data.code`), what
body `send` posts (`{"code": "{contact}"}`), and so on. `test_harness.py::ApiDevices` runs exactly this conversation
between two in-memory bare nodes: the plan's own steps, through the same coordinator the apps use. Steps that only an
app can do (presses, picks, auto acts) are reported `ui-only`, never as pressed. A claim with no route bound to it
fails. Through `devices.json`, the CLI takes a device as `{"api": "<node url>", "bindings": "bindings.json"}`.

### CIRISAgent: the adapter wizard through the interpreter card (after CIRISClient#390)

CIRISClient#390 (open) adds one CSD/5 interpreter card for the agent's six adapter-wizard step types. The manifests
that fill it stay in the agent. With the harness, the agent's qa_runner plans the wizard from that card, using one
destination per adapter manifest, and drives it with the agent's own UI executor:

```json
{"harness": 1, "host": "CIRISAgent", "cards": "tools/qa_runner/cards", "registry": "tools/qa_runner/cards/ui_primitives.json",
 "card_model": "tools/qa_runner/cards/check_csd5.py", "destinations": "tools/qa_runner/csd5/adapter_destinations.yaml",
 "adapters": "tools.qa_runner.harness_adapters"}
```

`tools/qa_runner/harness_adapters.py` registers a `screen` built on the agent's `desktop_app_helper` / browser
helper (anything with `tree`, `click`, `input`, `scroll_to`, `inject_file`, `screen`, `state`) and the agent's
failure type. `adapter_destinations.yaml` would be generated from the adapter manifests: one destination per
adapter, with `holds:` reading `GET /v1/system/adapters` on the agent (`host: agent`). Then
`python -m ciris_harness.first_run run adapter_<name> --test-url ...` plans and drives it. The mock LLM's `$commands`
and the incidents-log gate stay in the qa_runner. They wrap the run and are not part of the engine. None of this
can be written until #390 lands, because the card does not exist yet.

### RATCHET: cards and dials pinned by digest

RATCHET fetches cases as JSONL by URL plus sha256, pins its engine by commit, and attests raw logs. The harness
fits the same way. RATCHET commits a manifest whose `cards`, `registry`, `destinations` and `dials` point at a
directory fetched from a CIRISClient commit and checked against a digest list. It pins `ciris-harness` by version.
It keeps the run record as the raw log it attests. A RATCHET case can then be "replay this record". `replay` already
refuses to drive when a digest has moved, and the record names the harness version, the configuration in effect and
every input's sha256. What RATCHET would add is the fetch-and-verify step for the card directory. That is its own
code, not the harness's.

### CIRISEdge: the seeded link layer as a reachability provider

Edge has no multi-process rig any more. Its `MemNet` (`src/mesh/link/mem.rs`) is a seeded in-process link layer
with partition, loss and duplicates. In the harness that is a `ReachProvider`: an object with a `name` and
`starts(devices, home, base_port)` returning `card_reach.NodeStart` items (arguments, environment, a note). Edge
would register one:

```python
from ciris_harness import card_reach
card_reach.register_provider(EdgeMem(seed=7, loss=0.05))      # name "edge-mem"
```

A dial then says `reach: edge-mem`. `test_harness.py::ReachProviders` registers exactly that shape and resolves a
dial with it. A built-in name cannot be taken. The open part is what those starts launch. `MemNet` lives inside one
Rust process, so every node of the dial would have to be one process (an edge test binary hosting N nodes on one
`MemNet` and serving each node's HTTP API on its own port). `api_device` executors would then drive those ports.
Edge has no such binary today (open question 4).

## 7. Open questions

1. **The real split of `check_csd5.py`** (section 3): when, and who changes the self-test so each plant reaches the
   moved code. Until then the harness loads one gate file by path.
2. **The model's own inputs.** `Model` reads `EN_JSON`, `NAMESPACES` and `TRANSITIONS` from fixed paths in the gate.
   Should they become manifest members (they are CIRISConstitution's manifests and this repo's strings), or should
   the harness vendor them with the engine? Not settled. The answer depends on who owns `transitions.json`
   downstream.
3. **`establish` and the five-platform switch.** `first_run.establish` is engine code, but its defaults
   (`DEFAULT_TEXTS`, `new_id` / `new_id_with_agent`, `CIRIS_CARD_MODE`, `first_run_card.json`) are this repo's
   five-platform legs. They could move into `host_adapters` as a registered "session" part, or stay as the engine's
   default first run. Not decided here.
4. **Edge's provider** needs a one-process, N-node binary with an HTTP API per node. Is that edge's to build, or is
   the in-process layer only for edge's own Rust tests? For Edge to decide.
5. **The harness version in a record**: settled. The record names the engine from `importlib.metadata` (with a
   `git describe` fallback) and the consumer by its `git describe` (section 5).
6. **Bindings for API devices** are per-consumer JSON. The server's topology could generate them, and the cards could
   carry them (a `via:` already names the route; the `pick` path does not exist on a card). Whether `pick` belongs on
   the card is a CSD/5 question for CIRISConstitution, not for the harness.
7. **Replay of a `dial run` and of `cover`** checks the plan but does not re-drive. Re-driving a dial needs the
   devices again (devices.json, workers), so `replay --test-url` drives only `run` and `chaos` records.

## 8. The reusable workflow, the cap and the components

`harness/.github/workflows/harness.yml` is the one workflow a consumer calls (`workflow_call`, 23 inputs, four
secrets named one by one) or runs by hand against any consumer (`workflow_dispatch`, the same plus `consumer`, 24
of 25). Jobs: `resolve` (inputs, manifest, run spec, components and the cap, once), `gate` (the destinations check
and the target's plan, when the consumer has cards), `mesh` and `platform` (the mesh-holding jobs), and `verdict`
(`if: always()`, the worst of the four statuses, outputs `verdict`, `record`, `record_sha256`, `known_red`).
`harness/examples/` holds the caller, manifest and run spec for this repo, the server, the agent and edge;
`harness/tests/test_workflow.py` checks them all statically.

**The cap is the time the mesh is held** (Eric, 2026-12-10). `duration_minutes` defaults to 20 and is clamped to 60
(clamped and said so, never refused). The mesh clock starts when the first node starts, so builds, downloads and
emulator or simulator bring-up do not count; a watchdog ends the mesh at the deadline and runs teardown; the record
and the summary state the seconds held against the cap. `CIRIS_NODE_IDENTITY_TTL_S` is set in every node's
environment from the mesh time left when it starts, plus teardown and a margin ((minutes + 15 + 10) x 60 s, floor
600). The mesh-holding jobs' `timeout-minutes` is a separate literal, 120, bounding bring-up (45) + the cap (60) +
teardown (15); a test holds the jobs to it. One mesh per repository: a per-repository, queued concurrency group at
the workflow level (on a matrix job, a group would have the third pending leg cancel the second).

**What runs, and what reports `unimplemented` by name.** Resolve, the gate and the verdict run. The `mesh` job needs
the native provider (H7) and the `platform` job the platform lift (H11); until then each writes an `unimplemented`
record naming the item, and the verdict is at best `unimplemented`. An input that asks for what the engine cannot
do yet (attest, clips, faults, A/B, lanes, a topology, known red) is named `unimplemented` in `resolve`, as is an
`edge:` rev (it needs the server built with a Cargo `[patch]`, H14). A display name (`devices[].display_name`) is
validated and recorded, and `unimplemented` in the app until the client has a test-mode switch for it; the test
label on the network is unchanged. This repo's five-platform workflow is not yet a caller
(`harness/examples/client/harness-caller.yml` is what it becomes), because its legs need H11.

## 9. What only a live run can show

Everything above was proven against fakes: the fake app (`card_fake_app.py`), in-memory nodes and a local HTTP
stub. None of it shows that a real node answers a binding's route with the shape the binding picks, that the five
platforms' automation servers satisfy `Screen` in every method a run uses, or that a record cut on one leg replays
on another. A real two-node `add_device` with `api_device`, and a five-platform leg writing a record and replaying it,
are the first live runs to make.
