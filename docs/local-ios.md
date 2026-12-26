# The iOS leg on this Mac

iOS harness work runs on a local simulator. The owner ruled it on 2026-12-14: "Use a local simulator for ios".
GitHub's hosted macOS runners are scarce. That day they held up three releases, and nobody waits on a macOS CI
result while a release needs those runners. So the UX refactor's runs, the A/B and the recordings run here. The CI
iOS leg (`harness-five-platform.yml`) stays for the scheduled run and the release runs.

## The one command

```sh
python3 -m testing.gate.local_ios capture_all --capture clips --server v0.6.13
```

It takes a run spec from `testing/gate/harness_runs`, then:

| flag | default | |
|---|---|---|
| `--server` | `pin` | the run's ciris-server: `pin`, `vX.Y.Z` or `test-X.Y.Z-<8 hex>`, resolved as CI resolves it |
| `--capture` | `none` | `none`, `stills`, `clips` or `marketing` |
| `--variant CIRIS_VARIANT_<NAME>=<value>` | none | a UX variant the app reads in test mode; repeatable |
| `--simulator` | `CIRIS-gate-iPhone` | the simulator's name or UDID |
| `--keep-simulator` | off | leave it booted at the end (it is shut down otherwise) |
| `--cache` | `$TMPDIR/ciris-local-ios` | the staging tree, the substrate and the build; refused inside the repository |
| `--out` | `<cache>/runs/<spec>-<UTC time>` | the run's `records/`, `evidence/`, `capture/` and `run-record.json` |
| `--agent-ref` | CIRISAgent's default branch now | the agent commit the app embeds |
| `--duration-minutes` | the spec's | minutes the leg may hold its node |
| `--model` | `mock` | `mock` is a node run. `mock:<name>` is a with-AI leg on the agent's mock model, launched with `CIRIS_MOCK_LLM=true`, and is what a phone journey needs (`ux_before_chat`, `ux_before_group`). A real provider is refused |
| `--rebuild` | off | build the app again even when nothing it is made from moved |
| `--build-only` | off | build or reuse the app, print where it is, and stop |

## What it needs

- macOS with Xcode and an iOS simulator runtime, and the named simulator (`xcrun simctl list devices available`).
- A venv with the engine at the pin: `python3 -m venv .venv && .venv/bin/python -m pip install -r testing/requirements.txt`.
  Run the command with that venv's `python3`. On a filming leg it installs `testing/gate/ffmpeg-requirements.txt`
  into the same venv, as the CI setup hook does. Homebrew's own Python refuses pip installs, so use a venv.
- `python3.10` on `PATH` (`brew install python@3.10`), for the cp310 simulator natives. The module makes a 3.10 venv
  of its own in the cache.
- JDK 17, Rust with the `aarch64-apple-ios-sim` target (the action adds it), `gh` signed in (it fetches the agent,
  BeeWare's runtime, the server binary and any prebuilt framework), and `ANDROID_HOME` (it defaults to
  `/opt/homebrew/share/android-commandlinetools`, because Gradle configures the whole project).
- At least 8 GB free where the cache is. It stops below that.
- Ports 4242, 4243 and 8080 free. The app's embedded node binds them on the loopback the simulator shares with the
  Mac. The CI action kills whatever holds them. This command does not: it stops and names the process.

## What it does

It runs the CI `platform` job's steps in the same order, through the same engine (`python -m ciris_harness`, the
version `testing/requirements.txt` pins):

1. `resolve`, with the inputs `harness-five-platform.yml` passes: target `new_id`, client `pin`, agent `none`,
   model `mock`, platforms `ios`. This gives the run's one server, the mesh minutes, the identity TTL and the leg.
2. `platform declare` exports `HARNESS_SERVER_VERSION`, `_PYPI` and `_CANDIDATE`.
3. The setup hook's iOS part. On a filming leg it installs ffmpeg (`CIRIS_FFMPEG`, `HARNESS_FFMPEG`). It builds the
   simulator app and boots the named simulator (`xcrun simctl bootstatus -b`). Then it exports `CIRIS_IOS_APP`,
   `CIRIS_IOS_UDID` and `CIRIS_IOS_EMBEDDED`.
4. `platform run`, then `platform teardown`, then the evidence scrub (`ciris-harness teardown`), then
   `verdict --merge` into `run-record.json`.
5. It shuts the simulator down and writes `local-host.json` beside the records.

**The app is built by `.github/actions/ios-sim-app`'s own steps.** The module reads the action's `run:` blocks
from `action.yml` and runs them with bash. The GitHub variables those blocks read point at a staging copy of this
tree. The module does each `uses:` step itself:

- the agent checkout: the tarball of the agent's default branch at a named commit;
- `setup-python` 3.10: a 3.10 venv;
- `actions/cache`: a stamp file.

Pinned assets are fetched the way the action fetches them: BeeWare's `3.10-b14` support package, BeeWare's
simulator wheels, the pydantic-core sdist from PyPI, and `shared-simdebug-<key>.framework.zip` from the
`xcframework-prebuilt` release when one exists for this tree's key. If the action renames a step or uses an
expression the module does not know, the build stops and names it (`testing/test_local_ios.py`). Gradle and
xcodebuild run under the machine's build lock, the file `/tmp/ciris-gradle.lock`, held as `/usr/bin/lockf` holds it. When another build holds the lock, the
module waits for it and never breaks it.

Nothing is written into this tree. The action lays the substrate into `client/iosApp` over files git tracks. This
module lays it into `<cache>/stage`, which is an rsync copy of the working tree. The copy includes uncommitted
edits, so a local run builds what is on disk, not only what is committed.

## How long it takes

Measured on this Mac (Apple silicon, 16 GB, Xcode 26.4), the run spec `capture_all` with `capture: clips`:

| | the app | the leg | total |
|---|---|---|---|
| cold (empty cache, no prebuilt framework for the key) | 258 s | 69 s | 359 s (6 min) |
| warm (the app reused) | 1 s | 54 s | 71 s |

"Cold" means an empty cache, which forced a Gradle link. This Mac's own toolchain caches were already warm:
`~/.gradle`, `~/.konan` and `~/.cargo`. On a Mac that has never built the client, Gradle first downloads Kotlin/Native
and the dependencies.

The app's 258 s break down into the agent tarball (24 s), the substrate (17 s), the natives (33 s) and the
Gradle link plus xcodebuild (179 s). On a hosted runner the iOS leg's job took 30 minutes (run 49359704763, 18:45 to
19:15) before any queueing for a runner.

The cold build fetches and refreshes the substrate, builds the simulator natives, links `shared.framework` with
Gradle and runs xcodebuild. A warm run reuses the app when these are unchanged: the agent commit, `action.yml`, the
framework key (`packaging/xcframework_key.py`) and the iOS project's sources. A change to Kotlin moves the framework
key and relinks incrementally in the staging tree. When the agent's default branch moves, the substrate is laid
again. Pass `--agent-ref <sha>` to hold the agent still across an A/B.

## Where the cache lives

`$TMPDIR/ciris-local-ios` by default:

- `stage/`: the copy of the tree, with the substrate, Gradle's `build/` and Xcode's `dd/`. It is about 1.3 GB after a build.
- `py310/`: the 3.10 venv.
- `stamp.json`: what the last app was built from.
- `runs/`: one directory per run.

Delete the directory to start cold. macOS may clear `$TMPDIR` after a reboot.

## Every main page opens: a must before a release

A desktop test passed where the app ended on an iPhone (`ui/primitives/ReadOr.kt`: a chat, on 3 of 7 openings). So before a
release each main page is opened in the simulator, from the framework that ships:

1. **The app as it ships.** Take the simulator slice of the release's `ciris-client-<VERSION>.xcframework.zip`, put its
   `shared.framework` where the build looks for the linked one (`<cache>/stage/client/shared/build/bin/iosSimulatorArm64/debugFramework/`),
   write the key of that tree (`python3 packaging/xcframework_key.py`) as `simfw_key` in `<cache>/stamp.json`, and run `--build-only`
   from a checkout of the tag. Only the Swift shell is built then. The debug framework alone proves nothing for the store.
2. **An owned app.** `python3 -m testing.gate.local_ios ux_after_chat_agent --model mock:llm --capture stills --keep-simulator`, then start
   the app again in test mode (`testing/gate/bringup.py` has the variables). `simctl launch --console-pty` returns only when the app
   ends: start it in the background, with its output in a file. A crash of Kotlin says its reason there and nowhere else, or
   leaves a report in `~/Library/Logs/DiagnosticReports`.
3. `python3 testing/realnode/ios_pages.py <folder>`: every page of the bar, of Me and of More, with a picture of each.
4. `testing/realnode/case.sh ios_calls.py <round> <label> <port>`: a chat opened five times, two calls that come in, one that goes out.

A simulator home lasts about 30 starts. The harness gives its node an end (`CIRIS_NODE_IDENTITY_TTL_S`), for which every start
writes new identity rows; after about 30 the node's route has too many to name and it runs without a mesh for good
(`mesh_node_own_hello_over_bound` in its log, seen 2026-12-25 with server 0.7.8). Make a new home before that, by step 2.
A home without that setting doesn't grow so.

## What differs from the CI leg

| | CI (`macos-15` hosted runner) | here |
|---|---|---|
| Xcode, simulator | the runner image's Xcode; the newest numbered non-Pro iPhone of the newest iOS runtime | Xcode 26.4, iOS 26.4; the simulator you name |
| Python running the engine | 3.12 (`setup-python`) | the venv's (3.14 on this Mac) |
| Python for the natives | 3.10 from `setup-python` | a venv of Homebrew's 3.10 |
| the agent | `actions/checkout` of the default branch, a git checkout | the same commit's tarball. Before the agent's `update_substrate_libs.py` runs, the module extracts the `Resources.zip` members that are not on disk. In a fresh tarball that is the same set the tool extracts after asking `git ls-files`, so the tool finds the tree materialised and does not call git |
| ports 4242, 4243, 8080 | freed by killing the holder | checked; a held port stops the run |
| the shared framework | actions cache, then the prebuilt asset, then Gradle | the staging tree's last link when the key matches, then the prebuilt asset, then Gradle |
| the record's `request.runs_on` | `macos-15` | `local` |
| where the records go | uploaded as artifacts for 14 days | `--out`, on this disk |

## A record made here says so

The engine's records say nothing about the host. `platform-ios.json`, `first_run-ios.json`, `journey-ios.json` and
`run-record.json` carry the components, the request and the steps. They carry no runner name, run id or hostname.
Two things in them still differ from a CI record:

- `request.runs_on` is `local`. Resolve plans `macos-15`, and this module overwrites it on the leg.
- `info.artifact` is a path under the cache, not `/Users/runner/work/...`.

Beside the records, the module writes `local-host.json`. It names the host, the macOS version, Xcode, the
simulator and its runtime, the Python, the engine version, the app (the embedded server, the agent commit, whether
the run built it) and the tree's commit and whether it was dirty. It also says `"where": "local"` and the timings.
Before you publish a run's files (for example as a UX baseline), keep `local-host.json` with them.

**A request for CIRISHarness** (not changed here): give the run record a `host` member, the same in every record a
leg writes. The member would carry `kind` (`github-actions` or `local`), the runner name and image (or the
hostname), and `GITHUB_RUN_ID` and `GITHUB_RUN_ATTEMPT` when they are set. The `verdict --merge` record should keep
it. A record from a developer's machine would then say so in the engine's own words, and the `ab compare` that
reads two arms could refuse to compare a local arm with a hosted one without saying it.

## Proof (2026-12-14)

Both runs went against ciris-server v0.6.13 with `capture: clips`, on `CIRIS-gate-iPhone` (iOS 26.4). The app
embedded ciris-server 0.6.13 from CIRISAgent `aca4b63a`.

**(a) `capture_all`, the first run to `new_id`, on this tree (main at `7c5feed2`).** CI run 49216217860
(`docs/ux-baseline/first_run.md`) had 35 steps, 12 of them the person's.

| | steps | the person's | the app's | the node's | clip | frames |
|---|---|---|---|---|---|---|
| CI, 49216217860 (engine 0.9.0) | 35 | 12 | 13 | 10 | 19.0 s | 721 |
| local, cold | 35 | 12 | 14 | 9 | 16.4 s | 587 |
| local, warm | 35 | 12 | 14 | 9 | 15.6 s | 559 |

The 35 steps are the same steps in the same order, label for label, from `press open_signin` to
`press auto_open`. The split between the app and the node differs by one step:

- The CI record was cut by engine 0.9.0. It has no `by` on its steps, so the baseline page counted by hand.
- The local record has engine 0.10.0's own `counts`. That count puts the CSD-083 to CSD-147 handoff (step 17) with
  the app. It puts `signin_read` with the node, and only eight of the node's per-item answers.

The clip is shorter because this Mac drives the same steps faster. The simulator writes frames only when the
screen changes, so a faster run gives fewer frames. ffmpeg verified both local clips. Three frames were read by
eye from each clip:

- the You step (1 of 5);
- Review, "Ready when you are" (5 of 5);
- after `auto_open`, the app open on People.

The CI clip ended on the startup screen. The local clip goes one screen further, because the app here reaches its
first screen before the recorder stops.

**(b) `ux_before_chat`, the chat task.** CI run 49359704763 had 8 steps, 3 of them the person's and 0 of them
navigation. That run was made on `58b54c36` with engine 0.9.1, when the task was a suite after the first run to
`new_id`.

| | tree | result | steps | the person's | navigation | clip |
|---|---|---|---|---|---|---|
| CI, 49359704763 | `58b54c36`, engine 0.9.1 | PASS | 8 | 3 | 0 | 14.2 s, 75 frames |
| local | `58b54c36`, engine 0.9.1 (the same tree, archived) | PASS | 8 | 3 | 0 | 6.5 s, 36 frames |
| local | main `7c5feed2`, engine 0.10.0 | ERROR before the task | | | | |

On the same tree, the local run matches CI's numbers exactly. The clip shows People, then the chat with Sam Rivera
and his seeded message, then the draft "Yes. See you at ten." being sent. Its window was 8.6 s against CI's
23.3 s.

On main the journey first stopped before the task, and the cause was not this Mac. The fixes are on this branch:

1. The iOS app carries the agent, so the leg makes the app owned with `new_id_with_agent`. Its plan used the
   overlay's default `device.on_device: false` and picked `agent_provider.local`, which a phone does not draw. The
   host's `facts` part now reads `onDeviceModel` from the app's `/state`, so a phone plans a provider with a key.
2. That plan needs the `api_key` text, which only a with-AI leg is given. The client lead ruled that phone journeys
   run as with-AI MOCK legs (`--model mock:llm`). The iOS host now has an `ai` part: the app is launched with
   `CIRIS_MOCK_LLM=true`, and its embedded agent is handed over at `127.0.0.1:8080`.
3. The plan pressed the Contacts row after the People tab on a phone. The app opens a tab's only card on every
   layout, so `nav_map` no longer plans that press.
4. On a phone the agent's chat puts the circle bar away (#186), so a circle press from there comes after the back
   arrow. `nav_map` now plans that press too.

With these, both journeys passed on the simulator with the agent set up:

| journey | steps | the person's | navigation | clip |
|---|---|---|---|---|
| `chat_with_person` | 9 | 4 | 1: `tab_people` | 5.0 s, 106 frames |
| `group_member_invited` | 12 | 8 | 4: `btn_nav_back`, `circle_global_communities`, `tab_people`, `nav_epistemic_community_roster` | 10.1 s, 180 frames |

Both clips open on the agent's chat (Interact) in "Just me". They are on the release `ux-baseline-0.6.11` as
`*-ios-agent.*`, and `docs/ux-baseline/chat_with_person.md` and `group_member_invited.md` describe them.
