# Repository Guidelines

## Project Structure & Module Organization
- `client/` — the KMP client. It is authored here now (see "Working in `client/`" below); `client/VENDORING.md` §1 and §2 still govern: the state digest, and the classes that are never vendored.
- `ciris_client/` — the Python API consumers use to find the built bundles. No Kotlin is compiled by pip, ever.
- `localization/` — the OTHER thing this repo owns. `glossaries/` is 29 files of canonical terminology (3,045 pairs) plus each language's standing prose rules; `localize.py` is the translate → evaluate → repair pipeline that reads them; `glossary.py` parses them. The bundles themselves live under `client/` because that is where the app loads them from.
- `packaging/` — the flavor payload projects (`node`, `agent`) and the checks, 22 scripts today. Three run before anything is installed and are stdlib only: `stage_artifacts.py`, `check_vendoring.py`, `check_wheel_size.py`. The card checks are listed under "Cards, models and tests" below; `packaging/gates.sh` runs the release set in order.
- `FSD/` — the standards and the cards: `FSD/CSD/` is one card per screen with a generated roster (`FSD/CSD/README.md`), `FSD/CSD5.md` and `FSD/CSD5_GUIDE.md` are the screen standard and how to write to it. `CSD.md` at the root is CSD/3.
- `formal/` — the models. `formal/csd5/` holds one generated TLA+ module per modelled card.
- `testing/` — the QA runner: `flows/` (one flow per card), `gate/` (the driver, the session fixture, the case generator and the case proxy), and the unit tests of the checks.
- `compat/`, `docs/`, `evidence/` — the client and node compatibility matrix, design notes, and the evidence registry.
- `readiness/client.py` — the client build gates. One function per gate, registered with `@gate(id, question)`.
- `readiness/__main__.py` — the CLI, including `--client-tree`.
- The gate framework is **not** here. It lives in [CIRISGrace](../CIRISGrace) and is imported as `grace.gate`. Do not fork it; extend it there.
- Gates default to this repo's `client/` and still accept `--client-tree` for a consumer's copy.

## End to end: from ethics to UX
The full chain, with one worked thread (the halt), is in README.md "From ethics to UX". Every screen should trace back through it:

**ethics (M-1, the Charter's promises) → rules (CC sections) → model (CIRISConstitution `formal/`, `STATE_TABLE.tsv`) → manifests (`transitions.json`, `namespace_registry.json`, `ui_primitives.json`) → card (`FSD/CSD/CSD-NNN`) → code (`client/`) → words (29 locales) → running proof (flows, e2e, five-platform run).**

Layers 1–4 are owned by CIRISConstitution and are read-only here. Layers 5–8 are this repo's. Working rules:
- **Start from the card, and cite, don't retype.** A card's states, signers, policies and confirms come from the model through `csd:model`, checked by `packaging/check_csd_model.py` against `packaging/model/`. A count, a signer or a list of states written by hand in prose is the drift the v62 audit found on nine cards ("2 of 3"). Write "a strict majority of the standing roster", with N and m read from the node, never a literal.
- **Declare every mismatch between card and code in the same commit, in `csd:code_gaps`.** Give what the card says, what the code does, where, and an `open_while` / `open_until` pattern; add `model:` when it is a modelled state the code cannot show. Closing a gap means deleting its entry (and any "code lags" prose) in the commit that closes it, because `check_csd_code_gaps.py` fails otherwise. Never fake-close a gap by weakening its pattern.
- **When the card and the model disagree, the model wins in the card.** When the model and another source disagree (an audit, a peer session, the server's code), don't pick one: record it and tell the CIRISConstitution owner. The card cites the model as pinned until CC moves.
- **Re-pinning the model:** `python3 packaging/check_csd_model.py --vendor <full sha of a pushed CIRISConstitution commit>`, then fix every card the gate names in the same PR. The same step re-vendors `client/ceg/namespace_registry.json` and its match vectors (byte copies of CC's, never edited here; `--verify-pin` fails on one byte), so it also moves `Dimensions.kt` (`gen_dimension_table.py --write`), every card's `registry_sha256:` and the vendoring digest; `check_csd5.py --vendor` takes the same commit. `model-drift.yml` fails daily while the pin is not CIRISConstitution's newest `v1.0-rc*` tag (`-preN` included, newest by creation date, not by name).
- **Editions:** a v62 node reports `"edition": 2` on `GET /v1/federation/conformance`, and a 0.5.x node has no `edition` member. Gate v62 paths on that member, never on the server version string, and keep serving 0.5.x until the server says otherwise. A route with no 0.6 shape is written "0.6: pending (CIRISServer)" and never invented.
- **Open questions stay open,** with who decides, in the card. A card describes the ruling, not a guess at it.
- **The running-proof link is the weakest one.** A card that reaches `testable` needs a flow that drives it on a real node. Evidence from the earlier mesh does not count for v62.

## Cards, models and tests
Read this before saying anything about what a card covers. A count taken from a guess at the markers was wrong once (CIRISClient#391).
- **Three levels, told apart by their blocks.** CSD/3 (`CSD.md`): `csd:stage`, `csd:surface`, `csd:shows`, `csd:states`; every card has these. CSD/4 (`FSD/CSD4_EVALUATION.md`): `csd:tests` or `csd:topology`, what the node holds at one instant. CSD/5 (`FSD/CSD5.md`): `csd:inputs`, `csd:view` and `csd:acts` together, the screen as a function of its inputs.
- **`csd:model` is not the CSD/5 marker.** It is the binding to CIRISConstitution's model (states, signers, policies), checked by `check_csd_model.py`. A card can have either without the other.
- **Which cards are modelled:** the roster, `FSD/CSD/README.md`, has a column for it with each model's states, cases and covered cases. It is generated; `python3 packaging/gen_csd_roster.py --check` fails when it is stale or when a card's `**Standard**:` line and its blocks disagree. For one card, ask the checker: `python3 packaging/check_csd5.py FSD/CSD/CSD-NNN-*.md`.
- **What a modelled card gets.** `check_csd5.py` walks every state the three blocks allow and checks the registry's laws (`packaging/csd5/ui_primitives.json`, vendored byte for byte from CIRISConstitution; never edited here, proposals go to CC). `--write-tla` regenerates `formal/csd5/<card>.tla`, `.cfg` and `.join.json`; `--tlc <jar>` runs TLC on them; `--cases` regenerates `packaging/csd5/cases.json`, one case per member and outcome. The full gate takes several minutes.
- **Tests come from cases.** A test claims a case with a `csd-case:` marker; `check_csd_cases.py` fails a marker no card declares, and `uncovered_cases_baseline.json` is the ratchet for cases nothing covers yet.
- **Running a case on a real node:** `testing/gate/case_flows.py` derives a plan per case (`--dry`, `--freeze`, `--drive`, `--score`), and `ciris_harness.case_proxy` (CIRISHarness) sits between the app and the node and answers one armed route the way the case says. Flows in `testing/flows/` run on all five platforms; a flow under `testing/flows/drafts/` does not run.
- **The card runner is an engine with seams, packaged as `ciris-harness`** (`testing/gate/EXTRACTION.md`): its only source is [CIRISHarness](https://github.com/CIRISAI/CIRISHarness) (package, tests, examples, the reusable workflow `.github/workflows/harness.yml`), installed at the tag `testing/requirements.txt` pins (`python3 -m pip install -r testing/requirements.txt`; the caller `harness-five-platform.yml` names the same tag, and a bump is both lines). `testing/gate/<module>.py` for an engine module is a shim bound to the installed package, never a copy; this repo carries no `harness/`. Its paths come from `ciris-harness.json` at the root (manifest version 2, `harness_config.py`), it reaches `check_csd5.py` only through `csd_engine.py`, and this repo's app, navigation, failure type and pins plug in through `host_adapters.py`. The package is exactly `harness_config.ENGINE_MODULES` and imports nothing of this repo's (CIRISHarness's own layering test); `testing/test_harness_layering.py` fails when a shim defines anything, when any copy of the engine is in this tree, or when the pin, the caller's tag and the installed version disagree. `run`, `dial run`, `cover` and `chaos` write a run record naming the engine's version and every component's identity; `first_run replay <record>` fails before driving when a card or overlay moved the plan. The package's own tests run in CIRISHarness's CI; change the engine there, tag it, and bump the pin here.
- **Composition.** Two wizards that end in the same chain hand off to one card (`hands_off:` / `takes:` / `cited_by:`): CSD-082 and CSD-083 both end in CSD-147. A case of the chain is listed once per citing card.
- After changing a card: regenerate what it feeds (`--write-tla`, `--cases`, then the roster) in the same commit. The gates fail on any of the three being stale.

## Working in `localization/`
- The pipeline has THREE LANES and ONE DIRECTION: `translate → evaluate → repair`. `--lane` chooses where a run enters; it always flows through the rest. There is no path that writes an unreviewed string into a shipped bundle, and that is not an accident — Haiku fan-outs produced word-salad in 5 of 28 locales that structural validation could not see.
- **Glossary-first.** Terminology is decided before translation, not after. Every request carries the glossary terms that occur in its batch, that language's prose rules, and real shipped translations as anchors. A model asked to render "node" fresh will pick something; the corpus already decided.
- **A refusal is expressible and never final.** The translate lane asks for `refusals` rather than letting a model disguise "I cannot" as a bad string, then escalates that key — one key, not the batch — up a ladder whose last rung is a different model family. If every rung refuses, the run FAILS. English under a non-English locale is not a fallback, it is a silent demotion of that audience.
- **The judge is a different family from the drafter.** A judge sharing the drafter's weights shares its blind spots and prefers its own output.
- Say what this pipeline does not guarantee, every time: native fluency, dialect coverage, cultural adaptation of metaphor, legal review. Everything it writes is `draft` / `machine_reviewed` — machine-translated and MQM-reviewed by a judge of a different model family than the writer. There is NO native-reviewer pipeline, so do not write `needs_native_review` or otherwise imply a human sign-off is queued; state the limit instead of promising a review that is not coming.
- `localization/TRANSLATION_GUIDE.md` §3 is NOT documentation — `localize.py` parses those bullets into all three system prompts and refuses to start without them. A failure mode found by hand goes there, and the agents have it on the next run. Anywhere else and it is a lesson nobody re-reads.
- When the evaluate lane rejects every rung of the ladder, the answer is to TRANSLATE IT YOURSELF from the shipped corpus — `localization/TRANSLATION_GUIDE.md`. Not to lower the bar, and not to file it as somebody else's problem: the languages that get there are Tier 0, ranked first precisely because models are worst at them, so "wait for a native reviewer" is where those audiences get dropped.
- Anchors are EXEMPLARS. `MAX_ANCHOR_CHARS` exists because `prompts.language_guidance` was a key in this bundle whose Yoruba value was 31,297 characters (an engine string; the engine sections left the client bundle in #397, and `check_localization_sync.py` refuses their return), and lexical retrieval loved it: it contains most words, so it out-scored every genuinely similar UI string and cost ~8k tokens a request to teach nothing about button labels.

## Working in `client/`
- The tree is AUTHORED here, not copied. `client/VENDORING.md` §3 — the byte-identity-or-delta-row rule — was RETIRED at the three-way merge: git history is the declaration and the §1 state digest is the seal. `packaging/check_vendoring.py` asserts the digest and the never-vendor classes (§2); it has never asserted byte-identity to a vendor commit, and this file said it did (Codex, PR #19).
- Changing a file under `client/` means: make the change and re-record the digest (`python3 packaging/check_vendoring.py --print`) in the same commit. There is no row to add.
- Prefer pushing the change upstream to carrying it. The delta table is deliberately small so that keeping it small stays a decision someone makes, not a thing that erodes.
- Do not vendor the substrate. `androidApp/wheels/`, jniLibs, `iosApp/Resources*`, `iosApp/Frameworks/` and `iosApp/app_packages_native/` are other repos' release artifacts (§2). They are excluded on purpose and `.gitignore` does not protect you from `git add -f`.

## Build, Test, and Development Commands
- `pip install -e ../CIRISGrace && pip install -e .` (until `ciris-grace` is published).
- `python -m readiness` · `python -m readiness gates` · `python -m readiness run <id>`.
- Grade the other vendored tree: `python -m readiness --client-tree ~/CIRISAgent/client`.
- Node-dependent gates need `--node <url>`; without it they report `unimplemented`, not `pass`.

## Coding Style & Naming Conventions
- Python 3.10+, four-space indents, `snake_case`, type hints on public surfaces.
- Stdlib only beyond `ciris-grace`. The client toolchain is already heavy; the gate that inspects it must not be.
- Gate ids are `kebab-case`; each gate belongs to exactly one requisite class (`code`, `data`, `normative`) and says which in `MISSION.md` §3.
- Kotlin/Gradle/JSON are parsed with `re` and `json`, not by shelling out to a build. A readiness check that requires a build has already lost.

## Gate Rules
- Four statuses, no partial credit: `pass`, `fail`, `unimplemented`, `error`. `unimplemented` is not a pass.
- **A parser that finds nothing where the construct plainly exists must fail loudly**, not pass. `nav-gate-registry` fails when `enum class SubstrateGate` is present but zero entries parse — that check exists because the first version of that regex silently returned zero and reported green.
- Heuristic gates set `heuristic: true` in `detail` and say so in the summary. `surface-binding` is the current example.
- Gates never write to the client tree.

## Testing Guidelines
- Run every gate against **all three** trees before committing — this repo's `client/`, `CIRISServer/client` and `CIRISAgent/client`. They diverge, and a gate that only works on one is not done. `version-alignment` is the worked example: two layouts, one question.
- Also run against a stale checkout. Most of these gates are about drift, and drift is only visible when something is behind.
- Record actual output in the PR — the board, not a description of the board.
- A check added here must be shown to FAIL on a deliberate break before it is believed. Both `check_localization_sync.py` and `check_vendoring.py` were negative-tested against a planted defect; a check whose red path has never run is a check with an untested half.

## Commit & Pull Request Guidelines
- Conventional commits (`feat:`, `fix:`, `docs:`), atomic scope.
- Changing what a gate asks updates `MISSION.md` §3 and the README table in the same commit.
- Upstream-blocked findings go in `evidence/blocked_upstream.tsv` with a scannable predicate, not in a comment.

## Security & Configuration Tips
- No credentials here; `gh` supplies GitHub auth.
- **The extraction happened** (`MISSION.md` §5.1, 2026-08-20). This section used to read: *"Do not vendor client source into this repo ahead of an extraction decision — a partial copy would create a third tree to keep in sync, which is the problem this repo exists to measure."* That warning was right and has not expired; it has become a deadline. Until CIRISServer and CIRISAgent depend on the package and delete their copies, there ARE three trees, and this repo is one of them. The obligation is a row in `evidence/blocked_upstream.tsv` with a scannable predicate. Do not let it become the status quo.
- Do not add a second source for anything that already has one. The version lives in `VERSION` and is projected into the wheel and into `CLIENT_VERSION`; whether the agent surfaces are live is answered by the probed `ClientMode` and nowhere else (there is no build flavor — CIRISServer#479); the locale bundles are kept identical by a check, not by hand. Adding a committed copy of any of them re-opens the drift this repo was built to close.
- Locale bundles and specs read here may contain unreleased strings; treat `--json` output as internal.

## CI
- Every `apt-get` goes through `.github/actions/apt`: three mirrors in the mirrorlist with Azure last (one mirror is one point of failure: 2026-11-11 neither Azure nor `archive.ubuntu.com` answered a runner), `timeout 300`, `Acquire::Retries=3`. No exceptions — an unhardened `apt-get update` is a coin flip that costs a whole job when it loses.
- A PR that touches only cards, models and their checkers skips `ios-kotlin`: the `scope` job decides, and any path its `CARD_ONLY` list does not know is built. Pushes to main and manual runs always build it. The macOS runner is the scarce one (2026-12-02, a card PR's leg was cancelled unacquired), and every push to a PR cancels the run before it, so push a card PR once per batch of edits, not once per edit.
- `gradle` is REQUIRED. It shipped `continue-on-error` for one run to answer whether the vendored tree stands alone; it does, so the flag came off in the same PR. If you ever add an advisory job, write the condition for removing it next to the flag.
- **CI builds the iOS XCFramework; it is slow, not optional.** The `ios-xcframework` leg runs on `macos-15-intel` (14 GB) and takes hours; it is the entire wall clock of a publish. `packaging/build_xcframework_local.sh` on an Apple-silicon desktop is an optional shortcut: it uploads `shared-<key>.xcframework.zip` to the `xcframework-prebuilt` release and the leg then restores instead of building. The same upload rescues a tag whose leg failed: put the asset up, then `gh run rerun <publish run> --failed`. `packaging/xcframework_key.py` computes the key on both sides and its input list MIRRORS the `hashFiles(...)` in publish.yml's `XCFramework cache` step — change one, change the other in the same commit. `VERSION` is in that key deliberately (`generateBuildFlavor` compiles `CLIENT_VERSION` into `commonMain`), so a prebuilt is per release.
- The iOS leg's heaps are BOUNDED, on the leg and not in `client/gradle.properties`: `-Dorg.gradle.jvmargs=-Xmx2g` for Gradle and `-Pkotlin.native.disableCompilerDaemon=true -Pkotlin.native.jvmArgs=-Xmx8g` for the link, because KGP 2.0.21 runs the release link INSIDE the Gradle JVM by default and the property's `-Xmx8g` is larger than the runner (0.5.225: `GC overhead limit exceeded` at 37 min). The numbers are a budget for the 14 GB `macos-15-intel` runner, not a measurement — 4 GB on the 7 GB `macos-14` ran out of heap in 3.5 min on 0.5.226, and 10 GB on `macos-15-intel` left LLVM's native memory (outside the heap) too little, so 0.5.227 stalled paging — see the matrix comment in publish.yml before changing either. The hang watchdog kills only after three still heartbeats in a row (`WATCHDOG_STILL_WINDOWS`), because a paging process uses no CPU either.
- Do not reach for `gh run cancel` to stop a slow iOS leg: GitHub has no per-job cancel, so it takes the wheels and `release-assets` with it. The leg declines the work itself or not at all.
- The wheels job stages a placeholder when Gradle produced nothing, and the placeholder RAISES on every artifact lookup. Never make it return a path instead; a wheel that installs and silently contains no client is the failure mode this whole arrangement exists to prevent.
