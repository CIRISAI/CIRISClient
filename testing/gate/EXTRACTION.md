# Lifting the card runner into CIRISHarness

This is what moving the card-driven QA runner into its own repository, CIRISHarness, took. The engine is a
package, `ciris-harness` (import name `ciris_harness`), and its repository is
[CIRISAI/CIRISHarness](https://github.com/CIRISAI/CIRISHarness): `pyproject.toml`, `src/ciris_harness/`, `tests/`,
`examples/`, `.github/workflows/harness.yml`, `README.md` and the AGPL `LICENSE`. This repository consumes it at the
tag `testing/requirements.txt` pins (section 0). This file says what moved, what stays, and what each consumer
writes. Paths below that name the engine's files (`src/...`, `tests/...`, `examples/...`) are in CIRISHarness.

The rule for the split (Eric): definitions stay with their owners. The cards, overlays and dials stay here, the
adapter manifests in CIRISAgent, the topology catalogue in CIRISServer. The harness holds only the engine, pinned
versions and dials.

## 0. Done

**2026-12-11, `v0.1.0`** (CIRISAI/CIRISHarness tag `v0.1.0`, commit `a5b3d7a`). The repository was split out of this
one's `harness/` with its history (`git subtree split`), and CIRISClient now consumes it.

- **Moved** (deleted here; CIRISHarness is the only source): `harness/` whole (the package `src/ciris_harness/`, its
  `tests/`, `examples/`, `README.md`, `LICENSE`, `pyproject.toml` and the reusable workflow), the generated copy
  `.github/workflows/harness.yml`, and its drift check `packaging/check_harness_copy.py` with its tests (the
  condition written beside them, "delete when CIRISHarness is public", was met). `build.yml` no longer runs the
  package's tests; CIRISHarness's `tests.yml` does, on Python 3.10 and 3.13.
- **The pin**: `testing/requirements.txt`, one line,
  `ciris-harness @ git+https://github.com/CIRISAI/CIRISHarness@v0.1.0` (a requirements file and not a pyproject extra,
  because PyPI refuses a published distribution with a direct URL dependency). The caller's `uses:` names the same
  tag; `testing/test_harness_layering.py` fails when the two or the installed version disagree. Every CI job that
  runs engine code installs it with `python3 -m pip install -r testing/requirements.txt`.
- **Stayed**: one shim, `testing/gate/first_run.py` (bound to the installed package, so `python3 -m
  testing.gate.first_run ...`, the command the cards and dials cite, works unchanged; the other eleven shims were
  deleted once every caller imported `ciris_harness` directly), `ciris-harness.json`, the
  host adapters (`host_adapters.py`, `platform_host.py`), the cards, overlays, dials, `harness_legs.yaml`,
  `harness_runs/`, the setup hook `.github/actions/harness-platform`, and the tests that plan from this repository's
  cards (`test_harness.py`, `test_card_runner.py`, `test_harness_stills.py`, `test_first_run_observe.py`,
  `test_harness_caller.py`, the consumer half of `test_harness_layering.py`).

**What v0.1.0 still assumes of this repository** (bugs to fix in CIRISHarness, not patched around here):

1. `examples/*/harness-caller.yml` and `tests/test_workflow.py` / `tests/test_platform_workflow.py` tell a consumer to
   call `CIRISAI/CIRISHarness/.github/workflows/harness.yml@v1`. There is no `v1` tag (only `v0.1.0`), so a consumer
   that copies an example gets a workflow that does not resolve.
2. The reusable workflow's `HARNESS_INSTALL` still prefers a consumer's `harness/` directory ("the dogfood consumer
   (CIRISClient) carries the engine it tests under harness/"). No consumer carries one now; the branch is dead and
   its comment is wrong.
3. `tests/test_resolve.py::test_this_repos_adapters_say_what_pin_means` and
   `tests/test_native.py::test_a_dial_of_api_devices_runs_on_the_nodes_with_each_owner_session` look for
   CIRISClient two directories up (`parents[2]`) and skip when it is not there, so standalone they always skip:
   the adapters' `pins()` and the `platform: api` dial planned from real cards are now exercised nowhere.
   `tests/test_engine_version.py` still describes `pip install -e harness`.
4. Docstrings in the package still describe CIRISClient's paths as "this repo's" (`harness_ports.Screen`,
   `card_drive`), which reads wrong from CIRISHarness.

### The inventory: what is engine, what is adapter, what was the old runner

Taken 2026-12-11 after the switch, over every runner and orchestration file, workflow, action and test in this
repository (Eric: "our existing harness needs to be aggressively deleted so we stop maintaining/using it, only the
new central harness is to be used"). Three classes. ENGINE is in CIRISHarness and is deleted here. HOST ADAPTER is
this repository's knowledge that a harness port calls, and stays, slimmed to what the port calls; each row names the
port. LEGACY RUNNER is orchestration the harness now does, and is deleted. Rows marked *last commit* go in the
separate final commit "ci: retire five-platform-live-qa.yml (the harness caller replaces it)", because
`five-platform-live-qa.yml` is the only gate proven on runners and they are what it runs; drop that commit and they
stay, working.

**ENGINE (deleted here; CIRISHarness)**

| file | what happened |
|---|---|
| `harness/` (package, tests, examples, workflow) | deleted; installed from the pin |
| `.github/workflows/harness.yml`, `packaging/check_harness_copy.py` | deleted; the caller uses CIRISHarness's workflow |
| `testing/gate/{api_device, card_coordinator, card_dial, card_drive, card_plan, card_reach, case_proxy, csd_engine, harness_config, harness_ports, run_record}.py` | shims, deleted: every caller imports `ciris_harness` |
| `testing/gate/first_run.py` | the one shim kept: `python3 -m testing.gate.first_run` is the CLI the cards and dials cite |

**HOST ADAPTER (kept; the port that calls it)**

| file | port, and what it is called for |
|---|---|
| `ciris-harness.json` | the manifest every engine command resolves from |
| `testing/gate/host_adapters.py` | `adapters`: `register_host()` (screen, navigator, failure, platform) and `pins()` for `resolve` |
| `testing/driver.py` | `screen` (`harness_ports.Screen`): the app's automation server |
| `testing/gate/nav_map.py`, `flow_helper.py`, `run_flows.navigate` | `navigator`: reach a card's screen the way the flows do |
| `testing/gate/session_fixture.py` (129 lines, was 738) | `failure` (`SessionUnavailable`); `log_in` for `run_flows.sign_in` after the card run lands on Login |
| `testing/gate/platform_host.py` | `platform` (`PlatformHost`: boot, install, node, launch, health, entry, teardown) |
| `testing/gate/bringup.py` | `platform`: the emulator, simulator and desktop plans `platform_host` runs (boot, launch, teardown) |
| `testing/gate/platforms.py` | `platform.entry`: the screenshot capture of the walk |
| `testing/gate/run_platform.py` (slimmed in the last commit to `Report`, `state_problems`, `walk`) | `platform.entry`: the smoke walk |
| `testing/gate/candidate_artifacts.py` | `platform.install`: the candidate's jar, APK or app |
| `testing/gate/node_guard.py`, `node_env.py` | `platform.node`: ports free, the mesh guard, the node's environment |
| `testing/gate/server_version.py` | `pins()`: the server pin `client/VENDORING.md` §1 records |
| `testing/gate/run_flows.py`, `flow_spec.py`, `csd_doc.py`, `attachment_fixtures.py`, `two_node.py`, `console.py` | the `flows` suite the caller declares (`harness_runs/five_platform.yaml`); `two_node down` also in `platform.teardown` |
| `testing/gate/harness_legs.yaml`, `harness_runs/`, `case_overlays/`, `dials/`, `testing/flows/` | definitions: the legs' builds, the run spec, overlays, destinations, dials, flows |
| `.github/actions/harness-platform`, `apt`, `ios-sim-app` | the platform job's setup hook and what it uses |
| `testing/card_fake_app.py` | the fake `Screen` the card tests drive |

**KEPT, NOT A RUNNER THE HARNESS REPLACES**

| file | why it stays |
|---|---|
| `testing/run_e2e.py`, `testing/node_fixture.py`, `testing/gate/node_fixture.py`, `testing/cases.py` | build.yml's `e2e-desktop`: the desktop client against four node configurations on every push. The harness has no such matrix; moving it is a run spec with a topology per corner |
| `testing/gate/case_flows.py` | per-case derive, freeze, drive and score through the case proxy (AGENTS.md). The engine plans cases (`cover`, `chaos`) but has no per-case arm-and-score; its drive path is this repo's (section 2) |
| `testing/gate/screen_atlas.py`, `build_screen_atlas_site.py`, `atlas_context.py`, `atlas_explainer.py` | the screen atlas, a documentation generator, not a runner |
| `packaging/gradle_retry.sh` | `ios-sim-app` still builds through it (the engine's `retry-on-fetch` is its port for the legs) |

**LEGACY RUNNER (deleted)**

| file | lines | why |
|---|---|---|
| `session_fixture.run_setup` and everything only it used | 609 of 738 | the scripted first run; the card runner makes every session |
| `testing/gate/setup_outcomes.py` | 78 | the scripted first run's step checks |
| `run_flows.first_run_mode`, `CIRIS_FIRST_RUN`, the `script` option of `first_run` | - | the switch between the two first runs |
| `testing/gate/platform_procs.py` | 125 | vendored, never imported |
| `testing/test_setup_outcomes.py`, `test_session_fixture_with_ai.py`, the `run_setup` tests | 69 + 219 + ~250 | tested only the above |
| *last commit:* `.github/workflows/five-platform-live-qa.yml` | 1214 | the old gate; the caller replaces it, schedule included |
| *last commit:* `run_platform.py`'s CLI, leg orchestration, flows and call hooks and board | ~340 of 508 | `platform_leg` owns the order, the limits and the board |
| *last commit:* `testing/gate/call_video.py`, `optional_skips.py`, `build_qa_gallery.py`, `agent_version.py`, `secret_scan.py`, `testing/flows/optional_skips_baseline.json`, `session_fixture.LlmChoice` | 673 + 213 + 294 + 91 + 110 + 76 | read the old report shape or serve only the old workflow's legs (call check, skip ratchet, gallery, with-AI legs); each is a gap below |
| *last commit:* `.github/actions/ciris-agent`, `.github/actions/ciris-node` | 115 + 167 | used only by the old workflow (`platform_host.node` starts the node itself) |
| *last commit:* `test_five_platform_workflow.py`, `test_five_platform_with_ai.py`, `test_call_video.py`, `test_optional_skips.py`, `test_agent_version.py`, `test_secret_scan.py`, and the old-workflow halves of `test_node_env.py`, `test_node_guard.py`, `test_flows.py`, `test_flow_attach.py` | | tested only the above |

**What the caller cannot express yet** (for CIRISClient#400; each was covered by the old workflow):

1. **With-AI legs on a provider's model** (`linux-ai`, `windows-ai`, `ios-ai`, the release gate). On the agent's mock
   model they are expressed (CIRISClient#542): the caller's `model: mock:llm`, an `_agent` run spec naming the
   `components.agent`, the host installing and starting that ciris-agent on every leg but iOS
   (`platform_host.ClientPlatform`, `install`, `node`, `ai`; Android's app reaches it through `adb reverse`), and the
   engine driving `new_id_with_agent`. A provider's model still needs the key handling (the old `LlmChoice`, the
   secret scan before upload) and a caller that passes its secret.
2. **Call-video** (CSD-134, `--call-video`): a second desktop client on the peer. Needs a suite with its own CLI and
   a placeholder for the leg's desktop jar (and a jar on the mobile legs).
3. **The screenshot gallery**: `capture: stills` is `unimplemented` in the workflow (H20 needs the platform job).
4. **The optional-skip ratchet**: a suite with `needs: [flows]` judging `flows.json`, and a ratchet over all legs in
   `verdict`.
5. **`candidate_version`** (flows' `client: >X` floors): no input or placeholder for `--client-version`.
6. **`ios_agent_ref`**: the hook builds the iOS app against the agent's default branch only.
7. **The peer's evidence** (`peer.log`, `values.json` of the two-node fixture): in the work dir, not uploaded.

## 1. What moved: the engine

The list is `ENGINE_MODULES` in CIRISHarness's `src/ciris_harness/harness_config.py`, and the package is exactly that
list (its layering test fails otherwise). The installed package is the engine's only source, and this repository's
code imports it as `ciris_harness`. One old name stays, `testing/gate/first_run.py`, a shim that binds
`testing.gate.first_run` to `ciris_harness.first_run` (the same module object) and defines nothing, for the CLI. `testing/__init__.py` touches no import path;
when the engine is not installed, importing it fails naming `python3 -m pip install -r testing/requirements.txt`.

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
| `platform_leg` | the platform port and the `platform` job's body (H11): a host's `PlatformHost` driven in the engine's order and limits (section 10) |
| `fetch_retry` | `retry-on-fetch`, lifted from `packaging/gradle_retry.sh`: a build retried only on a fetch failure |

The console entry is `ciris-harness` (`python -m ciris_harness`): the card runner's commands, plus `resolve`,
`components`, `mesh`, `teardown`, `verdict`, `platform` and `retry-on-fetch`.
CIRISHarness's `tests/test_layering.py` keeps the package standalone: it reads every import in the package with
`ast`, including imports inside functions, and fails on anything that is not the standard library, PyYAML or another
module on the list, on a relative import and on any use of `sys.path`, and when the package and the list differ.
This repository's `testing/test_harness_layering.py` holds the consumer's half: a shim that carries code of its own,
any copy of the engine in this tree (a `ciris_harness` directory, or a file named after an engine module outside the
shims), the engine imported from this tree, and a pin that disagrees with the caller's tag or the installed version.
Its plants: a shim with a `def`, a shim that does not bind itself, a vendored package and a stray module, and five
pin disagreements.
Two files share an engine module's name and are not the engine. `packaging/cards_bundle.py` builds the release's
cards bundle, and CIRISHarness 0.6.0 named the module that fetches it `cards_bundle`. `testing/gate/call_matrix.py`
is this repository's call matrix runner, and CIRISHarness 0.12.0 named its own `call_matrix` (`ciris-harness
call-matrix`, which runs the manifest's `call_matrix` member); it is the older of the two and not a copy, and
CIRISClient#528 step 3 replaces it with the engine's command, which deletes its exemption too. The test
exempts each by its exact path (`NAMESAKES`), and fails an exemption when the file is gone, when the engine has no
module of that name, or when the file defines half or more of the engine module's functions and classes. Its
plants, for each: the engine's own module at that path, the same name at another path, and a missing file; and a
name that is no module's.

The move's only edit inside the modules was the package name (`from testing.gate import card_plan` became
`from ciris_harness import card_plan`). The package's own tests are in CIRISHarness's `tests/` and need nothing of
this repo (but see section 0, "What v0.1.0 still assumes of this repository"). The tests that plan from this repo's cards stay here (`test_card_runner.py`, `test_case_proxy.py`,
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
  first time it needs a host part, and calls `register_host()`. Its `platform` part is
  `testing/gate/platform_host.py`, this repo's five legs behind the engine's platform port (section 10).
- **The rest of the QA runner**: `run_flows.py`, `flow_spec.py`, `session_fixture.py`, `testing/driver.py`,
  `nav_map.py`, the flows. They drive this repo's app.
- **`case_flows.py`** stays for now. It takes its paths from the configuration and reaches the gate only through
  `csd_engine`, with no `sys.path` edit. Its drive path still imports `flow_helper`, `driver` and `run_flows`
  directly, so it would fail the layering test. Lifting it means moving its drive path onto `harness_ports`.

## 3. The engine and the gate: a facade, not a split

The planner needs only the card loader and the explorer, not the Kotlin scan, the TLA writer, the baselines or the
CLI. The boundary is `ciris_harness.csd_engine` (CIRISHarness).

- It names exactly what the runner uses (`EXPORTS`, plus three private helpers under public names in `RENAMED`).
  Any other name raises `AttributeError ... is the gate's, not the runner's`.
- It loads the module from the path in the configuration (`card_model`) with `importlib.util`, not `sys.path`. It
  registers that module as `check_csd5`, so the gate's tests and the runner share one module object.

The split was not done because it cannot be done mechanically. The self-test plants defects by assigning the
module's own globals (`COLLAPSE`, `FORCE_COLLAPSE`, `read_mentioned`, `FACETS`, `FORCE_FACETS`, `facet_mentioned`,
`PART_BUDGET`, `MAX_STATES`, `CARDS`, `BASELINE`, `DEAD_ENDS_BASELINE`, `ROWLESS_BASELINE`), and `Model` and
`Explorer` read those globals when they run.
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

CIRISHarness's `.github/workflows/harness.yml` is the one workflow a consumer calls (`workflow_call`, 23 inputs, four
secrets named one by one) or runs by hand against any consumer (`workflow_dispatch`, the same plus `consumer`, 24
of 25). Jobs: `resolve` (inputs, manifest, run spec, components and the cap, once), `gate` (the destinations check
and the target's plan, when the consumer has cards), `mesh` and `platform` (the mesh-holding jobs), and `verdict`
(`if: always()`, the worst of the four statuses, outputs `verdict`, `record`, `record_sha256`, `known_red`).
CIRISHarness's `examples/` holds the caller, manifest and run spec for this repo, the server, the agent and edge;
its `tests/test_workflow.py` checks them all statically.

**The cap is the time the mesh is held** (Eric, 2026-12-10). `duration_minutes` defaults to 20 and is clamped to 60
(clamped and said so, never refused). The mesh clock starts when the first node starts, so builds, downloads and
emulator or simulator bring-up do not count; a watchdog ends the mesh at the deadline and runs teardown; the record
and the summary state the seconds held against the cap. `CIRIS_NODE_IDENTITY_TTL_S` is set in every node's
environment from the mesh time left when it starts, plus teardown and a margin ((minutes + 15 + 10) x 60 s, floor
600). The mesh-holding jobs' `timeout-minutes` is a separate literal, 120, bounding bring-up (45) + the cap (60) +
teardown (15); a test holds the jobs to it. One mesh per repository: a per-repository, queued concurrency group at
the workflow level (on a matrix job, a group would have the third pending leg cancel the second).

**What runs, and what reports `unimplemented` by name.** Resolve, the gate and the verdict run, and the `platform`
job brings each leg up through the consumer's adapter (section 10). The `mesh` job runs the engine's own provider
(section 11): a consumer's suites, the native provider's topology with its schedule and `platform: api` dial, or the
long jump. An input that asks for what the engine cannot do yet (attest, clips, faults, A/B, lanes, known red with
no suite to carry it, a droppable or fold node, a schedule op other than add/kill/restart) is named `unimplemented`
in `resolve`, as is an
`edge:` rev (it needs the server built with a Cargo `[patch]`, H14). A display name (`devices[].display_name`) is
validated and recorded, and `unimplemented` in the app until the client has a test-mode switch for it; the test
label on the network is unchanged. This repo's first caller is `.github/workflows/harness-five-platform.yml`
(section 10); it is the gate now, nightly, and `five-platform-live-qa.yml` is retired (section 0).

## 9. What only a live run can show

Everything above was proven against fakes: the fake app (`card_fake_app.py`), in-memory nodes and a local HTTP
stub. None of it shows that a real node answers a binding's route with the shape the binding picks, that the five
platforms' automation servers satisfy `Screen` in every method a run uses, or that a record cut on one leg replays
on another. A real two-node `add_device` with `api_device`, and a five-platform leg writing a record and replaying it,
are the first live runs to make.

## 10. The platform legs (H11), and this repo as the first caller

**The port.** `ciris_harness.platform_leg` defines `PlatformHost`: `boot`, `install`, `node`, `launch`, `health`,
`entry`, `teardown`, each `(leg, timeout_s) -> str`, raising to fail and `StepUnimplemented` for what a host cannot
do yet. The engine owns the order and the invariants bringup.py learned (installed before forwarded, the node before
the app), each step's limit per kind (`LIMITS_S`; an emulator boot 20 min, a desktop 2), the mesh clock from the
`node` step (bring-up does not count; the node gets `CIRIS_NODE_IDENTITY_TTL_S`, and a watchdog tears down at the
deadline), teardown whatever happened, a record after every step and a board line. Then the mode: `run` is the
engine's card first run to the target (`ciris-harness run <target> --test-url ...`), then the run spec's suites
whose `legs` name the platform; `suite` is the suites alone. A suite is an argv with the leg's `{placeholders}`,
never a shell line. Any other mode, and `run` with a model other than mock, is `unimplemented` by name.

**This repo's adapter** is `testing/gate/platform_host.py` (`ClientPlatform`), registered by `host_adapters.py`. It is
bringup.py's plans (plus the emulator boot as a plan, `android_emulator_plan`, replacing
reactivecircus/android-emulator-runner whose `script:` was the whole leg) and `run_platform.walk` as the `entry`
step. The manifest names `testing/gate/harness_legs.yaml` (the build per platform) and `testing/gate/harness_runs/`
(`five_platform.yaml`: the `flows` suite). `.github/actions/harness-platform` is the setup hook (apt, the agent
checkout and Chaquopy's Python for Android, `ios-sim-app` for iOS).

**The caller** is `.github/workflows/harness-five-platform.yml`, dispatch only,
`uses: CIRISAI/CIRISHarness/.github/workflows/harness.yml@v<pin>`. `testing/test_harness_caller.py` checks the
inputs it passes against that workflow at the pinned tag (a clone named by `CIRIS_HARNESS_CHECKOUT`; build.yml
makes one).

**What the caller covers of five-platform-live-qa.yml (retired 2026-12-11; the rows name its jobs and steps as they
were), and what it does not yet.**

| old step or job | the caller | what it needs, when not covered |
|---|---|---|
| `server` job: one server version for every leg | covered by `resolve` (components, `server: pin` or the input); each leg reads `HARNESS_COMPONENTS` | |
| `server` job: one agent version (with AI) | covered by `resolve` (`components.agent` of the run spec: the `_agent` specs say `pin`, CIRISAgent's latest release); `ClientPlatform.install` installs exactly that | |
| CIRISAgent checkout, apt `xvfb xauth nasm`, Python 3.10 for Chaquopy, the §2 wheels rehydrated, a candidate server's Android wheels | covered by the hook | |
| setup-java 17, PyYAML | covered (the declaration's `java`; the harness's own dependency) | |
| the node binary downloaded per platform | covered (`ClientPlatform.install`, `gh release download` of the run's tag) | |
| Build the candidate through `gradle_retry.sh` | covered (the declared build through `retry-on-fetch`) | the Android leg no longer builds the desktop jar; only the call check's peer used it |
| Resolve the artifacts (`candidate_artifacts`) | covered (`install`) | |
| Start the node (`ciris-node`: ports free, `--home`, `--bootstrap none`, `laptop`, TTL, `/health`, mesh guard) | covered (`ClientPlatform.node`); the TTL now comes from the mesh clock, not the fixed 10800 s | |
| the smoke walk (`/health`, UI composed, entry screen, `/state`, `/undrivable`, ghosts, screenshot) | covered (`health`, and `entry` runs `run_platform.walk`) | |
| the first session (`first_run: card` / `card-lenient`) | covered (the engine's first run to `new_id`, `--lenient` from `strictness`) | (the scripted first run, `first_run: script`, is deleted) |
| the CSD flows (`--flows testing/flows`) | covered (suite `flows`: `run_flows` against the same app, reusing the session) | `candidate_version` (`--client-version`) has no input; it needs a spec value or a placeholder |
| the two-node fixture (`fixture: two_node` flows, `--node-binary`, the peer torn down under `always()`) | covered in part: the flows suite passes the leg's server binary and a peer work dir, and the leg's teardown runs `two_node down` | the peer's `peer.log` and `values.json` sit in the work dir, which is not uploaded; moving them needs `--peer-work` under `evidence/` without the peer's home |
| "Was the node seeded" and a fresh node for Android | not needed: every leg is its own runner with its own node | |
| Enable KVM; the emulator (35 min bound); `adb logcat -d` | covered (the job's KVM step; `boot` under the engine's 20 min limit inside a 100 min step; logcat in teardown) | |
| call-video (`--call-video`, the second desktop client, CSD-134) | not covered | a suite that drives `call_video.run` without `run_platform`'s argparse namespace, and a peer jar on the mobile legs |
| optional-skips ratchet (per leg, and over all legs in the gallery job) | not covered | a suite with `needs: [flows]` that judges `flows.json`; `optional_skips` reads run_platform's report shape today |
| iOS logs: os_log, the app's Documents logs, `kotlin_crash.log`, DiagnosticReports | covered in part (`teardown` copies them into the evidence) | the identity-dir listing, the `.ips` frame summary in the log, `MANIFEST.txt` and `substrate.lock.json` |
| `ios_agent_ref` | not covered (the hook builds against the agent's default branch) | a spec value read by the hook |
| `linux-ai`, `windows-ai`, `ios-ai` (with AI, the release gate) | covered on the mock model (`model: mock:llm`): the agent installed and started as the `ciris-agent` action did (`ClientPlatform.install`, `node`), the host's `ai` part, `new_id_with_agent` driven by the engine's first run | a provider's model: the key handling (`LlmChoice`, the secret scan before upload) and a caller that passes the secret |
| the screenshot gallery (`build_qa_gallery`) | not covered | a verdict-side step over `harness-evidence-platform-*`; the gallery reads run_platform's `reports/<leg>.json` |
| board line per leg | covered (the engine's; with the server version and mesh seconds) | the optional-skip count and the embedded node version are not on it |
| three runners for five targets (linux+android, macos+ios) | not kept: one runner per leg (two macOS runners) | pairing in `resolve`'s matrix |
| nightly `schedule`; `concurrency` per ref, cancel in progress | the schedule moved onto the caller (06:00 UTC); concurrency is the harness's, one queued run per repository | |

**What only a real CI run can show.** That the hook's `uses: ./.github/actions/...` resolves from inside the called
workflow; that the emulator boots under the plan, within 20 minutes, without reactivecircus; that the iOS app the
hook built launches from `CIRIS_IOS_APP` and its embedded node takes the TTL through `SIMCTL_CHILD_`; that
`cmd.exe /c gradlew.bat` builds on the Windows runner; that a node started by `ClientPlatform.node` is torn down by
the engine's process-group teardown; that the flows suite finds the session the card first run made; that a step's
`timeout-minutes` leaves the `always()` steps time to upload. Every job installs
`ciris-harness` from CIRISHarness@v0.1.0 (this repository has no `harness/` for `HARNESS_INSTALL` to prefer).

## 11. The mesh job: the suite port (H4), the native provider (H7), the long jump (H5), the schedule (H19)

All engine (`suite`, `install`, `native`, `roll`; `mesh.native_provider` ties them), so nothing of this repository
is involved: CIRISClient's own runs keep to the platform job. What a peer gets, and how it is proven:

| item | in the engine | proven by |
|---|---|---|
| H4 suite port | `suite.py`: the command, the slots, the window, the formats (native, agent qa_runner, junit, json), redaction by key and value | `tests/test_suite.py` with a fake suite and a planted bearer; and CIRISServer-067's own `harness/native` scenarios run through it against a real 0.6.7 binary on this desktop (below) |
| component install | `install.py`: tag, candidate, `pypi:` (sha256 against resolve's), `wheel:` (sha256), checked by `--version`; `build:`/`edge:` unimplemented | `tests/test_install.py` (fake processes; no network) |
| H7 native provider | `native.py`: topology (the server's built-ins and format), port plan 5100-5299, boot, console claim, teardown registration, TTL per node from the clock | `tests/test_native.py` on a stub node; `tests/test_native_real.py` on a real 0.6.7 (`HARNESS_REAL_SERVER_BIN`): a pair booted, claimed, `mesh_started`, restarted on its home with the same node key, killed and restarted, torn down |
| H19 minimal | `native.Scheduler`: add, kill, restart at `t+<n>`; refusals in `resolve` | stub tests; the real test's restart and kill |
| H5 roll | `roll.py`: from-version or fixture, baseline, deny, ready, the consumer's check | `tests/test_roll.py` on stubs; a real 0.6.7 -> 0.6.7 jump with CIRISServer's `check_longjump_state.py` as the oracle |
| `seat_peer_memory` (CIRISEdge#1117) | `peer_churn.py`: one seat (`--bootstrap none`, claimed), `churn` throwaway peers `churn_wave` at a time, each bootstrapped only to the seat's loopback transport (a guard refuses anything else), claimed, announced, waited for until the seat knows it, SIGKILLed, home deleted; the seat's `mallinfo2.uordblks` and sessions read at the baseline, every `sample_every` peers, after the last and after `settle`; known-red marks per version; returning peers after the settle and after a seat restart (the forced drop is `unimplemented` by name); `resolve` refuses a churn that cannot fit the cap. It mirrors CIRISServer `next/0.6.8` f67af51b's own case, whose suite-port form is `examples/server/seat-peer-memory-suite.yaml` | `tests/test_peer_churn.py` on the stub node (a seat whose heap grows per session, one whose heap stays flat, one with no mallinfo2; known red still red and fixed; the cap refusal; each settings refusal and the loopback guard with a planted red; teardown after a failed run). Run for real on this desktop with 0.6.7 and 30 peers: macOS answers `mallinfo2: null`, so the verdict is `unimplemented`. The memory verdict needs a Linux runner |
| `platform: api` dial | `card_dial` takes `api`; `mesh.run_dial` plans from the consumer's cards, one `ApiDevice` per node with its owner session | planned from this repository's cards with a recording coordinator; NOT driven on a node: the server's route bindings for the cards (H9) do not exist |

**What was run against a real binary, and what was not.** On this desktop (macOS), with
`ciris-server 0.6.7` from a local venv (not a pinned install): the native provider's pair (boot, claim, restart,
kill), the long jump 0.6.7 -> 0.6.7, and CIRISServer-067 `harness/native` scenarios through the suite port (results
in the report of the change that added this section). Not run anywhere: the mesh job on a GitHub runner, an install
from PyPI or a candidate's assets, a roll from a 0.5.x release (the 0.5.255 binary here starts a node on `--help`,
so it was not used), a fixture download, and any `platform: api` dial step on a node.

## 12. Journeys: a task across cards, in the engine

The UX refactor is judged on four tasks (CIRISClient#385). Two of them, find a chat with a person and add someone
to a group, are JOURNEYS here (`case_overlays/destinations/chat_with_person.yaml`, `group_member_invited.yaml`).
ciris-harness 0.9.0 could load them and not plan them, so `testing/gate/task_run.py` planned and drove them from the
engine's parts as a leg suite. Each row below was a request to CIRISHarness; CIRISHarness#57 (`ciris_harness.journey`)
does all ten, and `task_run.py` and its tests are deleted. What stays here is this repository's: the journey files, the
two host parts in `host_adapters.py` (`shell`: nav_map's opening and presses; `seed`: `task_seed.py`), the run specs
(`harness_runs/ux_before_chat.yaml`, `ux_before_group.yaml`: the journey as the device's destination, no suite), and
`testing/test_journeys.py`, which holds the counts to the baseline's.

Where the engine's word differs from the request: `ends_showing:` is `ends_on:`; the destination that makes the app
owned is the journey's `owned_by:` (else the leg's target); a still may also follow an answer (`CSD-091.room`); the
manifest's `destinations` is the directory. What the engine's journey does not do (as `task_run.py` did not): arm the
case proxy, cycles, `replay`.

The UX refactor (CSD-149's destinations shell, the app's default since CIRISClient#547) rides the same seam: the
engine asks the `shell` part with no variant, so the part reads `CIRIS_VARIANT_SHELL` itself (absent, `control` or
`destinations`: nav_map.opening_destinations, hops_destinations; `circles`, the old grid a test-mode run can still ask
for: nav_map.opening, hops_from). What the engine does not take is a journey whose PATH differs by variant: a destination has one
`path:` and refuses an unknown member, so the chat as a person does it under that shell is a second journey,
`chat_with_person_destinations`. A `variants: {<name>: {path: [...]}}` member, chosen by the leg's variant, would
let one journey carry both arms; that is a request to CIRISHarness, not code here.

| # | file | what 0.9.0 does | what a journey needs | test that would show it |
|---|---|---|---|---|
| J1 | `card_plan.py` (`plan`, `_plan_from`, `Destination`) | plans ONE card, or a wizard and the chain its `hands_off:` names | a destination's `path:`: legs in order, each a card walked from its start to its `to:` marks (`through: <act>`, `until: <guard>`, an answer a mark names keeping the rest of the node's default answer) | two fixture cards, a path over both: the plan has each card's steps in order, is the same twice, and a `through:` naming no act is a PlanError naming the mark |
| J2 | `harness_ports.py` (Navigator), `card_plan.py` | a `navigate` step is ONE step the host performs, only in a dial | `reach: <Screen>` in a path: the host says where a signed-in app opens (`opening(has_agent)`) and which tags reach a screen from a place (`hops(place, screen, has_agent, window)`); each tag is one `press` step, counted, paced and filmed, and the last is checked by the app's own screen name | a fake navigator giving two tags: two `you press` steps, `capture.held_after` true of each, a wrong arrival a DriveFailure naming the screen |
| J3 | `platform_leg.py` (`run_mode`), `first_run.py` (`cmd_run`), `resolve.py` (`pace_checks`) | a leg's `run` starts on a first-run app and passes `--mode`; `plan` then refuses any card that has no `mode` context (`CSD-005: no start with mode = node`), and resolve counts a paced run's holds the same way | `needs: owned` on a journey: the leg first reaches the consumer's first-run destination (not part of the task's clip), calls a host `seed` part with the journey's `seed:` (it returns values and owner sessions), plans from where the app stands (`Screen.state()`), then films; `--mode` is given only to a card that declares `mode`; a start that is not where the app opens is refused by name | a fake leg: the record has the prelude and the seed as rows, the clip's first cut is the task's first step, and a journey over a card with `context: [window]` plans |
| J4 | `harness_config.py` (`destinations`) | one file | a directory, or a list: one journey per file, a destination's name unique across them | two files: `plan` finds a destination of each; the same name in both is refused naming both files |
| J5 | `card_drive.py` (`check_holds`, `pick`) | fixed routes on the node or the agent; `name[k]` | `{name}` in `read`, `pick` and `is` (a seed's value, a text the run typed); `name[k=v]`; `host:` any host the seed made (the peer); `then:` (a call over the API, then holds) recorded apart from the task's own holds | a fake `get`: a route with `{room_id}`, a pick by `[body={draft}]`, a hold on `host: peer` |
| J6 | `card_plan.py` (`CardGraph.tags_of`) | a pick gets only the old tags an option owns, and `_option_owns` refuses a keyed one | a Choice claimed by a keyed `was:` family that no option owns (`row_community_add_contact_$key`, the gate's `was_family`) gives the family to the pick | a Choice with `was: "row_$key"`: the pick step's tags include it |
| J7 | `card_plan.py` (`allowed_edges`) | never sends a write with one of its `sends:` texts blank | not when the act's own `enabled:` holds with it blank (CSD-103 `invite`: `add_key != blank or picked = contact`); or the overlay's `blank_ok` | that card shape: the pick alone reaches the confirm |
| J8 | `card_drive.py` (`settle`) | strict asks the app for every instance the model draws; lenient asks for none | `not_drawn: {instance: <gap id>}` (optionally `under: <sheet>`) in the overlay: an instance a declared `csd:code_gaps` entry says the code does not draw is not asked for, the record says which and why, and a gap the card no longer declares fails the plan | a card with a gap and one without: the first passes strict with the instance absent and names the gap; the second is a PlanError |
| J9 | `run_spec.py`, `stills.py` | a still is `after: <step number>` | `after: <act id>` (or `<card>.<act>`): arm A's and arm B's plans differ in length, and a numbered still lands on different moments | two plans of different lengths, one spec: both stills are taken after the same act |
| J10 | `platform_leg.py` (`_values`), `ab.py` | a suite is not told the leg's `capture`; `ab compare` reads steps and seconds of the first run only | `{capture}` and `{capture_dir}` as slots; the comparison reading a task's `counts` (steps, the person's, navigation) and seconds | a suite command naming `{capture}`; a comparison over two task records |

