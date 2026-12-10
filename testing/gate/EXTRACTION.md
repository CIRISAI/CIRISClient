# Lifting the card runner into CIRISHarness

This is what moving the card-driven QA runner into its own repository, CIRISHarness, would take. Nothing has moved
yet. The seams it depends on are in this tree and tested here; this file says what moves, what stays, and what each
consumer would write.

The rule for the split (Eric): definitions stay with their owners. The cards, overlays and dials stay here, the
adapter manifests in CIRISAgent, the topology catalogue in CIRISServer. The harness holds only the engine, pinned
versions and dials.

## 1. What moves: the engine

The list is `ENGINE_MODULES` in `testing/gate/harness_config.py`. That tuple is the future package and is the only
list; this table explains it.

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

`testing/test_harness_layering.py` keeps this list liftable. It reads every import in these modules with `ast`,
including imports inside functions, and fails on anything that is not the standard library, PyYAML or another
module on the list. It also fails on any use of `sys.path`. It was shown red with an import of `nav_map` planted in
`card_drive.py` (`card_drive.py:444 imports testing.gate.nav_map, which is not an engine module`), and its own
test plants six kinds of import (`test_a_planted_host_import_is_named`).

When the modules move, the only edit inside them is the package name: `from testing.gate import card_plan` becomes
`from ciris_harness import card_plan` (`ENGINE_PACKAGE` in `harness_config`). Their tests go with them:
`test_card_runner.py`, `test_case_proxy.py`, `test_case_proxy_queue.py`, `test_harness.py`,
`test_harness_layering.py` and the fake app `card_fake_app.py`. Those tests plan from this repo's cards, so in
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
  "harness": 1,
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

`host`, `cards`, `registry` and `card_model` are required. A member that a command needs but the manifest does not
set fails by name (`this run needs the harness member destinations`). Each member is resolved from an argument
(`first_run --manifest/--cards/--destinations/--cases`), then the manifest, then `CIRIS_HARNESS_<MEMBER>`. Paths in
the manifest are relative to the manifest's directory. The manifest is found from `--manifest`, then
`$CIRIS_HARNESS_MANIFEST`, then the first `ciris-harness.json` in the working directory or one of its parents. Nothing
is worked out from where the code sits. An unknown member, a member of the wrong type, a path that does not exist,
or a `harness` version other than 1 fails loudly, naming the member.

## 5. Pinning: how a consumer names the cards' commit

The engine and the definitions are pinned separately, as RATCHET pins its cases and its engine:

- **The engine by version.** A consumer pins `ciris-harness==X.Y.Z`, or a git URL at a commit until it is published.
  `run_record` writes `git describe` of the tree the manifest sits in. Once the engine is a package it should also
  write the package's own version (open question 5).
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
5. **The harness version in a record** is `git describe` of the consumer's tree, which is right while the engine is
   vendored here. A packaged engine should also record `importlib.metadata.version("ciris-harness")`.
6. **Bindings for API devices** are per-consumer JSON. The server's topology could generate them, and the cards could
   carry them (a `via:` already names the route; the `pick` path does not exist on a card). Whether `pick` belongs on
   the card is a CSD/5 question for CIRISConstitution, not for the harness.
7. **Replay of a `dial run` and of `cover`** checks the plan but does not re-drive. Re-driving a dial needs the
   devices again (devices.json, workers), so `replay --test-url` drives only `run` and `chaos` records.

## 8. What only a live run can show

Everything above was proven against fakes: the fake app (`card_fake_app.py`), in-memory nodes and a local HTTP
stub. None of it shows that a real node answers a binding's route with the shape the binding picks, that the five
platforms' automation servers satisfy `Screen` in every method a run uses, or that a record cut on one leg replays
on another. A real two-node `add_device` with `api_device`, and a five-platform leg writing a record and replaying it,
are the first live runs to make.
