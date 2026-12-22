# VENDORING — `client/`

This tree is the **tree of record** for the CIRIS Kotlin Multiplatform client.
It began as a vendored copy; since the three-way merge recorded below it is
authored here, and the copies in CIRISServer and CIRISAgent are the ones with
a retirement date: see [`../README.md`](../README.md) § *The consumption
contract* and [`../FSD/ONE_CLIENT_N_NODES.md`](../FSD/ONE_CLIENT_N_NODES.md)
§3.

---

## 1. Provenance

The tree is a merge lineage, not a copy of any one upstream state. The
original extraction was a true three-way merge (FSD §3): base
[`CIRISAI/CIRISAgent`](https://github.com/CIRISAI/CIRISAgent) `client/` @
`6083bdf` (2.9.28) vendored byte-identically in commit `dc17f56`, ours the
eight PR #1 extraction deltas (§4), theirs CIRISServer @ `a2433ba` (0.5.185).
Upstream states have since been pulled per §8; this ledger records **each
upstream's last merged state** — the branch point the next pull starts from:

| Upstream | Last merged state | Input commit | Pulled |
|---|---|---|---|
| `CIRISAI/CIRISServer` | `v0.7.5` (`d8beb4f86e1a7a167afdc9362b9c44719fe9dc55`) | `v0.7.5` (tagged 2026-12-20, tag object 284361ac: edge v47.5.3, persist v63.2.1, verify v25.0.0; no store migration from 0.7.4. No new refusal id and no wire change. Trust root version 2 (two more serve nodes) ships in the release, and a node no longer hands a later trust root to a peer; a node dials every serve node of the trust root it holds in an order drawn at each start, and its helper for direct links is the first that answers, always an IPv4 address (#1044); a node whose own route became contested has a mesh again. Its package requires ciris-client >=0.6.16,<0.8: 0.6.16 is the first client that carries `auth.claim.owned_by_another` and that reaches node and assistant on the node's port alone. It names `node:forwards-agent-routes` exactly as 0.7.4 does. Known limits: #1029 (add-device, intermittent; a retry within 15 minutes is refused), #1037, #1042, #1043, #1046, CIRISEdge#1169, #1170, #1174, #1185; blocking a person and room moderation are not served yet (#1035). Before it: `v0.7.4` (tagged 2026-12-19, tag object b84119be: edge v47.5.2, persist v63.2.1, verify v25.0.0; no store migration from 0.7.3. A node with an AI assistant passes every request it does not serve to the assistant, streamed both ways and WebSockets included, and names `node:forwards-agent-routes` in `features` of `GET /v1/federation/conformance` while it does (CIRISServer#1041); this client sends every route to the node and, on an install with an AI assistant, refuses a node that does not name it (`mobile.node_too_old_for_app`). A node that already has an owner takes a claim from that owner only, refused as 409 `auth.claim.owned_by_another` (new id, in the bundle here); a second device joined by the code signs for its person with its own key (#1040); an invitation into a room of three is bounded at 30 s (#1030); `GET /v1/operations` lists only the operations the node serves, none today. Known limits: #1029 (add-device, intermittent), #1037, CIRISEdge#1169, #1170, #1174, #1184; blocking a person and room moderation are not served yet (#1035). Before it: `v0.7.3` (tagged 2026-12-19, tag object 628a77a4: edge v47.5.1 (its own device list and the lists it lacks, CIRISEdge#1178), persist v63.2.1, verify v25.0.0; no store migration from 0.7.2. A claim never mints a person's key record, and a person whose key had two alike first records reads as one person again; a removed device's key is retired, so a device added again gets a new key; a successor of the trust root in force imports with no confirmation, so `POST /v1/trust-root/import` no longer answers 409 `trust_root.later_bundle_unconfirmed` and ignores `confirm_later_bundle`; one new route this client does not call, `GET /v1/federation/key-record/{key_id}`; the Linux wheels carry the TPM plugin. It names no new client floor: 0.7.2's, client 0.6.15, stands. Its known limits are 0.7.2's, and adding a device can still hang (CIRISServer#1029, CIRISEdge#1166, both open at the tag). Before it: `v0.7.2` (`f5a5be9026f9f231560b915219b98141544edc82`), client 0.6.15 pairs with server 0.7.2, tagged 2026-12-18: edge v47.5.0, persist v63.2.0 (Kernel 0.7.14), verify v25.0.0, the 0.7.2 call protocol behind `chat:call:devices`, a client floor of 0.6.15. Run here on this commit before the tag: call scenarios 9 ran, 0 failed; the call matrix 17 of 17 in one call and 18 of 18 with a call per cell (CIRISClient#530). Before it: `next/0.7.2` (`7b121ce3548926d516800e2337101db0ebca3cae`), untagged, the build client 0.6.15 was released against: persist 63.1.0 (1254f929), edge 08610c42 with the call-rejoin fix (CIRISEdge#1148) and media in a private room's call. Before it: `v0.6.8` (`775fd259d85edb0a4e9779bbe07ec361b12b8670`): agent 3.0.7 ships server 0.6.8: persist v62.6.1, edge v47.3.1, a held Google sign-in (`auth.oauth.hold_*`, #980) and a node's seats following its person's rooms (#976). Before it: `v0.6.7` (`010f8732b153ca5a665efd6eb50f59eb0e832dcb`): client 0.6.6 pairs with server 0.6.7: edge v47.2.3, persist v62.5.3. It adds served names on contacts, rooms, members and authors (`display_name`, `author_name`, `GET/PUT /v1/self/name`, `PUT /v1/contacts/{key}/name`, `PUT /v1/communities/{id}/name`) and 409 `community.seating` with `Retry-After` while a room seats an accepted invitee. Before it: `v0.6.4` (`2abdc8351ae6ae4b90ed1d620fe476ca7d0fd8b9`): client 0.6.4 pairs with server 0.6.4: edge v47.1.0, persist v62.3.0, a flag day for room-key grants; `room_file_max_bytes` is the room-file upload cap. Before it: `test-0.6.0-ac5a073e` (`ac5a073e`), the 0.6.0 prerelease client 0.6.0 was built against (edition 2, edge v47.0.2, persist v62.1.0, verify v23.15.0). Before that: the release tag: 0.5.255 (#891) carries calls that reach people on edge v45.3.1, persist v61.4.4 and verify v22.2.4: `reach` per person before a call (edge 45.3 peer_reach as `reachable_now` and `reach_state`), ringing on `GET /v1/calls/events` with decline, busy, a 45 s timeout and the opener's `alert` (feature `chat:call:ring`), `in_call` naming each other person and their nodes, and `keyframe_wanted`; calls stay at four people. Its client floor is `ciris-client>=0.5.243,<0.6`. Before it, 0.5.254 (#890): the LTS calls cut on edge 45.2.1) | 2026-12-18 |
| `CIRISAI/CIRISAgent` | `v2.9.36-stable` (`c211a9ff330ab5821002a159c13741cdd74609bb`) | `merge/agent-v2.9.36` | 2026-08-24 |

The §2 exclusion set (extended: `.ciris_keys/`, `__pycache__/`, `*.pyc`,
`local.properties`, `substrate.lock.json`) applies to every pull.

For the artifact manifest (`packaging/stage_artifacts.py`), the newest content
source is the pair a bisect wants:

| | |
|---|---|
| **Source repo** | [`CIRISAI/CIRISServer`](https://github.com/CIRISAI/CIRISServer) |
| **Commit** | `53d1ffb5d15cfab8558d12676d4433e4322a6a91` |

### The state digest

The tree's current recorded state — sha256-of-sha256s over every git-tracked
file under `client/` except this one:

**state digest:** `89035d440796032d5751f3ed10cd6bbd0baa299cb7ecaee40ef9595625cbae0c`

`packaging/check_vendoring.py` asserts it on every push, and refuses any
tracked file matching a §2 never-vendor class. **Any commit that touches
`client/` re-records this line in the same commit**
(`python3 packaging/check_vendoring.py --print`) — one mechanical line, and it
is what forces this file's diff, and therefore the provenance question, into
every review that moves the tree. Git history is the changelog; this digest is
the seal.

---

## 2. What was deliberately NOT vendored

2537 files / ~235 MB of the upstream `client/` tree are **prebuilt binaries
produced by other repositories' releases**, staged into the client tree so an
Xcode or Gradle build could find them without a network fetch.

| Excluded path | Files | Size | What it actually is |
|---|---:|---:|---|
| `client/androidApp/wheels/` | 6 | 86.1 MB | `ciris_server` abi3 wheels (0.5.176), one per Android ABI |
| `client/iosApp/app_packages_native/` | 9 | 61.4 MB | `ciris_server` `_native.abi3.so` + friends, iOS |
| `client/iosApp/Resources/` | 2512 | 39.1 MB | `ciris_engine` + `ciris_adapters` Python tree, rsynced in by the Xcode build phase |
| `client/iosApp/Resources.zip` | 1 | 27.2 MB | the zip of the above, rebuilt on every Xcode build |
| `client/androidApp/src/main/jniLibs/` | 4 | 28.1 MB | `libciris_verify_ffi.so`, `libllama_server.so` |
| `client/iosApp/Frameworks/` | 5 | 9.2 MB | `CIRISVerify.xcframework` |
| `client/androidApp/src/main/assets/bin/` | 1 | 11.2 MB | `llama-server-arm64` |

**Three of them are now IN, as of CIRISClient#24.** `iosApp/Frameworks/`,
`iosApp/app_packages_native/` and `iosApp/Resources.zip` (~55 MB) are vendored.
The argument below still holds and was overruled deliberately: the iOS leg of
the five-platform gate **cannot build without them**, and so had never passed —
17 runs, 17 failures. We bought a third copy's worth of drift risk in exchange
for an end-to-end test on a platform we ship. If they drift, the symptom will
be an iOS build that passes here and fails on a device, so re-hydrate them from
CIRISAgent's `refresh-ios-substrate.yml` output when that workflow moves.

`iosApp/Resources/` stays OUT, and not as a compromise: the 137 MB tree is only
read by the rsync build phase, which is guarded on `$CIRIS_ROOT/ciris_engine`
— a directory this repo does not have — so in this tree the phase no-ops and
Xcode consumes the committed `Resources.zip`. Vendoring the tree would add 137
MB that nothing here reads.

**`Python.xcframework` is materialized in CI, not vendored.** The gate's macOS
job downloads `beeware/Python-Apple-support` 3.10-b14 — the same asset
briefcase would — and `embed_native_frameworks.sh` (re-vendored from the
agent) reads its per-arch `lib-arm64/` / `lib-x86_64/` simulator layout. The
same job takes the agent's *tracked* `apps/ios` substrate (`Resources.zip`,
`app_packages_native`, `Frameworks`, `substrate.lock.json`), refreshed to the
agent's own pin by `tools/update_substrate_libs.py`, and cross-builds the
simulator natives with the agent's `build_sim_natives` recipe. **The copies
vendored here are stale and partial** — this tree's `Resources.zip` is a
77-file stub with no `python/lib` and no `ciris_engine` — and the gate does not
use them; they remain for a device build on a developer machine until they are
re-hydrated from the same artifact.

**Why they were out.** This repo exists so that one client is built once and
consumed as a dependency, instead of each consumer keeping its own copy. A
vendored copy of *CIRISVerify's* and *CIRISServer's* release binaries inside
the client is the same defect one level down — and the copy here would be a
third one, drifting against the two that already exist. `androidApp/wheels/`
was already a release behind the tree that carried it (`ciris_server` 0.5.176
against a `CLIENT_VERSION` of 0.5.181) at the moment of vendoring, which is the
argument stated as a fact.

Two of them (`iosApp/Resources/`, `iosApp/Frameworks/`) are listed in the
client's **own** `client/iosApp/.gitignore` and exist upstream only because
they were force-added.

**How to re-hydrate them** for a device build:

- **Android** — `pip download ciris-server==<VERSION> --platform android_24_arm64_v8a …`
  into `client/androidApp/wheels/`. The ABI list is in
  `client/androidApp/build.gradle`.
- **iOS** — CIRISAgent's `.github/workflows/refresh-ios-substrate.yml` produces
  the set it can (`app_packages_native/`, `Frameworks/`, `Resources/`,
  `Resources.zip`, `substrate.lock.json`) on a macOS runner and uploads it as
  the `ios-substrate-refresh` artifact. **It does not produce
  `Python.xcframework`**, and that gap is the reason `xcodebuild` cannot run in
  this repo's CI (CIRISClient#24). The three inputs, precisely:

  | Input | Published anywhere? | What it would take here |
  |---|---|---|
  | `Python.xcframework` | No — no CIRISAI repo publishes it, and CIRISAgent git-ignores its own `apps/ios/Frameworks/` | It is the output of a `briefcase build iOS` of CIRISAgent's `ios/CirisiOS`; `iosApp/scripts/prepare_python_bundle.sh` reads it from a hardcoded path on one machine. Upstream is `beeware/Python-Apple-support` (`3.10-b14` ships `Python-3.10-iOS-support.b14.tar.gz`), which IS fetchable — but the simulator `lib-dynload` layout `embed_native_frameworks.sh` reads is the briefcase build's, so adopting it is a port, not a download. |
  | `CIRISVerify.xcframework` | Partly — `ciris-verify-vX.Y.Z-ios.tar.gz` carries a **library-style, static** `CirisVerify.xcframework` (`libciris_verify_ffi.a`) | The project needs the **framework-style, dynamic** one (`iosApp/CLAUDE.md`, key constraint 1: `ctypes.CDLL` cannot `dlsym` a static archive), which CIRISAgent's `tools/update_ciris_verify.py --local` builds. The tarball does carry the `.dylib` and the release carries `ciris_verify.h`, so it is reconstructible — by re-implementing another repo's packaging in this one, which is what §2 exists to refuse. |
  | `Resources.zip` | No | 27 MB, zipped from CIRISAgent's `ciris_engine/` + `ciris_adapters/`, which are not in this repo in any form. The Xcode target lists it as a **source**, so the project does not build without it. This is the one with no path through it. |

  What CI does instead, since none of that is needed to catch a Swift call into
  a Kotlin symbol that does not exist: `build.yml`'s `ios-kotlin` job links
  `:shared:linkDebugFrameworkIosSimulatorArm64` and runs `swiftc -typecheck`
  over every Swift source against it, with a canary proving the type-checker is
  actually resolving Kotlin members before the check is trusted.
- **Python runtime tree** (Android Chaquopy, iOS Resources) — staged from a
  CIRISAgent checkout by its `tools.dev.stage_runtime`; point Gradle at one
  with `-PcirisAgentRoot=/path/to/CIRISAgent`. The `syncPythonSources` task
  refuses with this remedy when none is present, instead of a
  `ModuleNotFoundError` three tasks deep in Chaquopy.
- `client/iosApp/substrate.lock.json` records which `ciris-server` the excluded
  iOS binaries were built from. The agent tree vendored it; the server tree does
  not, and the merge followed the server: it arrives with rehydration (the
  workflow above writes it) and is git-ignored here alongside what it pins.

Nothing here can be rebuilt from this repo alone, which is the honest statement
of the boundary: **this repo owns the client, not the substrate it drives.**

---

## 3. Local deltas — RETIRED at the merge

The delta table that stood here enumerated the eight changes PR #1 made on top
of the byte-identical vendor commit. It existed because the tree was a copy and
every departure from the copy needed a declaration. Since the three-way merge
(§1) the tree is authored here: git history is the declaration, the §1 state
digest is the seal, and a change worth coordinating with the consumers is a
change worth a cherry-pick or an upstream issue, not a table row.

The eight deltas themselves are folded into the merge and documented where they
live: the flavor generation in §4, the `Sync` removal in §5, the localization
checker in §6. What replaced the table's job:

- **Undeclared drift** — the §1 state digest, re-recorded by every commit that
  touches `client/` (per-file hashes, so no file can move silently).
- **Never-vendor classes** — `packaging/check_vendoring.py` refuses substrate
  binaries, key material, compiled Python, and `local.properties` outright (§2).
- **Upstream coordination** — pulls are merges (§8), so a change made here can
  no longer be silently reverted by a re-vendor. That quiet middle was the
  reason the table had to exist.

---

## 4. The drift, and what each piece became

Three things differed between the CIRISServer copy and the CIRISAgent copy of
this tree. None of them were disagreements about the code; all three were the
same source configured two ways with no way to say so. Two are now build
inputs derived from one file each; the third turned out not to be a build
question at all.

| # | Drift | Was | Is now | Selected by |
|---|---|---|---|---|
| 1 | `CIRISBuild.HAS_AGENT` | `const val` hand-edited per repo — `false` in CIRISServer, `true` in CIRISAgent | **deleted** (CIRISServer#479). It briefly became a generated build flavor; that was still the wrong question. An agent IS a node that has had a brain added, so "are the agent surfaces live?" is about the ATTACHED NODE and is answered at runtime by the probed `ClientMode`. One artifact ships and narrows itself. `CIRISBuild.kt` is a committed tombstone carrying the reasoning. | the probe: `data.agent.{folded,reachable}` from the merged `/v1/system/health` (CIRISServer#390) |
| 2 | `CLIENT_VERSION` | `const val` in `models/ClientMode.kt`, hand-edited, kept in step by a script in one repo and by nothing in the other | generated from the repo-root `VERSION` file, the same file the Python package version comes from | `VERSION` (override: `-PclientVersion=`) |
| 3 | localization bundles | 29 languages in 6 mirrored copies, kept identical by a checker that lived outside `client/` | 4 in-tree mirrors, checker vendored to `client/tools/` and run in CI | — (see §5, §6) |
| 4 | `generated-api/` | 1107 committed files, generator not in the build graph | unchanged, provenance documented | — (see §7) |

**There is no build flavor.** `-PhasAgent` existed for two days and is gone
with the constant it selected, along with `ciris.hasAgent` in
`gradle.properties` and the node/agent split in the packaging payload. It was
a real improvement on a hand-edited `const val` — it at least gave the fork a
name and made both sides buildable — but it kept the premise that the answer
is a property of the ARTIFACT, and that premise is what CIRISServer#479
reported: a node that gains a brain keeps the node UX until someone reinstalls
a different build. It also cost two ~63 MiB desktop bundles to say one thing,
which does not fit in one wheel. `stage_artifacts.py` still takes `--flavor`,
but only to RECORD which build produced the staged jar; it no longer selects a
destination.

The flag is deleted rather than deprecated. A build constant nothing reads is
the CIRISServer#365 shape (nine `mesh_config` keys, zero consumers), and
leaving it would invite the next compile-time branch — which is the thing that
has to stop being possible. Every default is node-first: a surface that has
not yet learned the answer shows the node behaviour, because offering agent
affordances on a brainless node is a door onto a wall, while the reverse
merely arrives a moment late. `NavGatingTest` pins that direction.

**Why generate `CLIENT_VERSION` rather than patch it.** Its own KDoc upstream
warns that mutating it at build time "recompiled the whole Compose client and
defeated the desktop-JAR gradle cache every leg (CIRISServer#272)".
Generation does not reintroduce that: the generated file's content is a pure
function of the version, so it is byte-stable across builds of the same
version and the cache holds. It is invalidated exactly when the version
changes — which is when a rebuild is correct. What #272 actually cost was a
value that differed *per CI leg*.

---

## 5. The localization mirrors, and a landmine the extraction disarms

Upstream, `tools/dev/check_localization_sync.py` guards **six** `en.json`
mirrors. Two of them are not in this repo:

| Mirror | Here? | |
|---|---|---|
| `client/androidApp/src/main/assets/localization` | ✅ | primary bundle; carries `manifest.json` |
| `client/desktopApp/src/main/resources/localization` | ✅ | |
| `client/iosApp/iosApp/localization` | ✅ | |
| `client/shared/src/desktopMain/resources/localization` | ✅ | |
| `client/iosApp/Resources/app/localization` | ❌ | inside the excluded iOS substrate (§2); regenerated by the Xcode build phase |
| `ciris_engine/data/localized` | ❌ | CIRISAgent's **server-side prompt** bundle — never was in `client/` |

The four that remain are exactly the four `readiness`'s `locale-parity` gate
already checks, so the extracted tree's mirror set and the gate's list now
agree. The two that left become **cross-repo obligations**, recorded as rows in
[`../evidence/blocked_upstream.tsv`](../evidence/blocked_upstream.tsv) rather
than as an assumption that someone remembers.

### The landmine

`androidApp/build.gradle` and `desktopApp/build.gradle.kts` each registered a
Gradle **`Sync`** task copying `../../localization/*.json` into a committed
bundle directory, wired to `preBuild` / `processResources`.

At the vendored commit, upstream `localization/` contains **zero** `*.json`
files (4 tracked files: one `CLAUDE.md`, three `.txt`). A `Sync` with an empty
source does not copy nothing — it makes the destination match the source, so it
**deletes all 30 committed files in its destination**: the 29 locales *and*
`manifest.json`. The Android one's destination is `src/main/assets/localization`
— the primary bundle, and `manifest.json` is the supported-language list that
`CLAUDE.md` names as the source of truth and that every parity check reads.

The `exclude "manifest.json"` on the task's *source* filter does not protect the
destination; it only means the file would not be copied back in. A `Sync`'s
delete pass considers everything in the destination, so the one file the task
takes visible care of is a file it removes.

Upstream this is latent (the path resolves to a real, if empty, directory).
Extracted, `../../localization` resolves outside this repo entirely. Either
way the answer is the same: **the committed bundles are the source of truth
here.** Both tasks are removed. The file immediately below the Android one
carries a comment explaining this exact Gradle hazard for a *different* task —
the lesson was learned once and not applied to its neighbours.

This is reported upstream, not just fixed here: the same two tasks are live in
CIRISAgent and in CIRISServer's copy.

---

## 6. `check_localization_sync.py`

`client/tools/check_localization_sync.py`, adopted from the **CIRISServer**
copy at the 0.5.185 three-way merge and pulled forward with every §8 merge
since. It superseded the key-parity checker originally vendored from
CIRISAgent `tools/dev/`: byte-identity across the four bundles, runtime
`resolveKey` semantics, placeholder parity, and a mutation self-test that
breaks each check on purpose and requires every one to fire.

`REPO_ROOT = Path(__file__).resolve().parents[2]` resolves to the repo root
from either location, so the mirror paths keep their `client/` prefix and the
file runs unmodified from a consumer's checkout.

**One adaptation, and it is a POINTER rather than a skip.** Five of the twelve
checks compare what the server EMITS against what `en.json` defines, by
scanning the Rust sources that carry the emission sites. Those sources live in
CIRISServer; the bundles live here. `--server-src <checkout>` says where they
are, and it is **repeatable and has no opt-out**: a run that cannot find them
FAILS and prints the remedy.

That is deliberate, and it replaced a `--no-server-src` flag that declared the
absence and reported `SKIP`. The declaration was honest about the file layout
and wrong about everything else — the sources are public and one checkout
away, this repo owns the localizations, and a guard reporting green over a
denominator of zero is the exact shape this file's own rules forbid. Pointed
at a real checkout the five checks grade **303 emitted ids** rather than none.

The pointer is scoped to ONE tree (`EMITTER_FOR_ROOT`), which is not a detail:
the self-test's synthetic fixtures must never see it. One mutation *deletes* a
fixture's `src/` to prove a nowhere-to-scan run is caught, and a global pointer
would quietly rescue it by scanning CIRISServer instead — a green line proving
nothing.

`_prove_the_debt_list_is_kept_honest` needs the emitters for the same reason
one level up: without them every `KNOWN_UNLOCALIZED` entry reads as "no longer
emitted", so its real-tree half would fail for the absence rather than for a
defect *and* its GONE half would pass vacuously. It says so and fails, rather
than skipping.

```bash
# CI pins the checkout to the commit §1 records as CIRISServer's last merged
# state (`check_vendoring.py --merged-ref CIRISServer`) — the emitter set this
# tree was actually reconciled against. NOT v$(cat VERSION): the client LEADS
# (0.5.189 ships so CIRISServer 0.5.189 can pin it), so that tag need not exist.
python3 client/tools/check_localization_sync.py --self-test --server-src ~/CIRISServer
python3 client/tools/check_localization_sync.py --server-src ~/CIRISServer            # errors block
python3 client/tools/check_localization_sync.py --server-src ~/CIRISServer --strict   # warnings block too
```

Run from the repo root. CI runs the self-test first, then the `--strict`
form — a gate whose red path has never run is a gate with an untested half.

The two mirrors that were never under `client/` (§5) remain cross-repo
obligations in [`../evidence/blocked_upstream.tsv`](../evidence/blocked_upstream.tsv).

---

## 7. `generated-api/`

1107 committed files under `client/generated-api/`, produced by
[openapi-generator](https://openapi-generator.tech) from
`client/openapi.json` using `client/openapi-generator-config.yaml`:

```yaml
generatorName: kotlin
library: multiplatform
inputSpec: ./openapi.json
packageName: ai.ciris.api
```

Regeneration, from `client/`:

```bash
npx @openapitools/openapi-generator-cli generate -c openapi-generator-config.yaml
```

**Nothing runs this.** The generator is not a Gradle task, so drift between
`openapi.json` and the 1107 files is silent, and `openapi.json` is itself a
*committed copy* of a spec the node does not serve. Both facts are already
rows in `../evidence/blocked_upstream.tsv` (CIRISConformance#86) and are why
`readiness`'s `generated-api-drift` gate reports `unimplemented` rather than
`pass`. The extraction does not change this; it does put the generator config
and the generated output in the same repo as the build that consumes them,
which is where a generator task would have to live.

---

## 8. Pulling from upstream — merges, not wipes

Until CIRISServer and CIRISAgent consume the wheel, their trees keep moving.
The wipe-and-reapply procedure that stood here is retired: it is exactly how a
re-vendor silently reverts local work. A pull is now a three-way merge, the
same shape as §1:

```bash
# in a CIRISClient checkout, on a branch
git checkout -b merge/<upstream>-<short-sha> <the commit recorded in §1 as that upstream's last merged state>
rm -rf client && git -C <upstream-checkout> archive <sha> client | tar x
# apply §2's exclusion set (see packaging/check_vendoring.py FORBIDDEN)
rm -rf client/iosApp/Resources client/iosApp/Frameworks \
       client/iosApp/app_packages_native client/iosApp/Resources.zip \
       client/androidApp/wheels client/androidApp/src/main/jniLibs \
       client/androidApp/src/main/assets/bin
find client \( -name .ciris_keys -o -name __pycache__ \) -type d -prune -exec rm -rf {} +
find client -name '*.pyc' -delete; rm -f client/local.properties
git checkout <current-branch> -- client/VENDORING.md   # not upstream's to write
git add -A client && git commit
git checkout <working-branch> && git merge merge/<upstream>-<short-sha>
# resolve, re-record the §1 state digest, update §1's merge inputs — same commit
```

Conflicts are the point: they are the places where this tree and upstream both
moved, surfaced for a decision instead of settled by whichever copy ran last.

Direction of travel: once the consumers depend on the published wheel, their
copies are deleted, pulls stop, and §1 records a history rather than a sync
obligation.
