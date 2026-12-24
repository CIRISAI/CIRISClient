# CSD-080 — Startup (the screen before there is a shell)

**CSD**: CSD-080 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.2) · **Origin**: the Locked Spec, B10 (the paths every new user takes)
**Flow**: unwritten — the tags below are the contract the flow will drive

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**While the substrate comes up, the screen says what is happening; when it
cannot come up, it says that instead of looking like a slow success.** Startup
is the only surface a person sees before any circle, tab or instrument exists,
and everything it renders is the node's own report about itself. Serves
**CC 3.4.5.1** (a self-report is testimony, not proof): the client repeats the
node's liveness count verbatim and never invents one. The principle CSD-003
states applies here in its strongest form — a surface that renders a failed read
as a quiet one tells the user a more flattering thing than the truth, and on
this screen there is no other screen to correct it from.

**A substrate that is already up is not coming up (CIRISClient#459).** The
sentence above has a second half: the screen must not say "starting" about a
backend that is already serving. Android can destroy the Activity while the
process, the runtime and the node all live, and the new Activity composes this
screen again. Its lights then counted nothing, because a running backend prints
no new "service started" lines, and the person watched "LOADING SERVICES 0 / 22"
for about ten seconds and read it as a restart. So the lights are for a start,
and §2.1 says when one is shown.

## 2. Surface (what)

```yaml csd:surface
surface: null
screen: Startup
flow_only: true
entry: "cold start, or a screen recreated while the process lived — both are the router's initial value (`mutableStateOf<Screen>(Screen.Startup)`, CIRISApp.kt)"
exit: "a device with no owner: the wizard (Setup), after the mesh-upgrade notice where the node says a 0.5.x mesh was reset. A device with an owner: Login, home, home with the sign-in sheet, or, for a screen recreated over a backend that was already serving with its session open, the screen the person was on (§2.1)"
```

**`flow_only: true` is checked in both directions**, which is the point of it:
`Screen.Startup` must be declared in `CIRISApp.kt` (it is —
`object Startup : Screen()`, line 7480), must **not** be sidebar-reachable, and
must say how a person arrives, since no hop can
(`check_csd_v3.py`, `SURFACE_KEYS` and the `flow_only` branch).

**Why an unknown key is a load error.** A key the checker does not read is
silently ignored: with `screen_class:` in place of `screen:`,
`surface.get("screen")` returns `None` and both reachability branches are
skipped. Measured on CSD-035, a genuinely placed card, one line changed per run:

```
screen_class: ManageNodes  ->  [OK]     # the intended use
screen_class: Telemetry    ->  [OK]     # a CSD asserting Nodes-is-Telemetry, green
screeen: ManageNodes       ->  [OK]     # an ordinary typo, identical result
screen: Telemetry          ->  [FAIL] surface: 'nodes' derives 'nav_epistemic_nodes' but
                                       Screen.Telemetry is reached via 'nav_epistemic_telemetry'
```

A wrong screen passed, and a fat-finger was indistinguishable from intent —
AGENTS.md's loud-failure rule at the key-name layer. `SURFACE_KEYS` refuses
any key it does not read, so all three of those greens are red.

**There is no nav hop, and that is the defining property of this card.**
`testing/gate/nav_map.py` derives hops from CSD-149's placement map (§2.7, §2.11)
and the `NavSurface.X -> Screen.Y` table; `Screen.Startup` is in neither, and
`CIRISApp.kt:2573-2577` suppresses the sidebar entirely while it is on screen.
The gate derives the same set: `flow_only()` (`testing/gate/screen_atlas.py:43-54`)
is every member of `sealed class Screen` the nav map does not reach, and
`Startup` is in it and in `docs/atlas.json`'s `flow_only`.

CSD/3 §2.0 assumes every surface is in the sidebar and has no shape for a
pre-shell one. `flow_only:` is that shape, and all seven cards in the
CSD-080..087 range carry it (CSD-082 was folded into CSD-083). What it still
cannot be cross-checked against is in §5.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "health:liveness:{version}"
    bind: {version: v1}
    use: display-only
    type: string
    example: "18/22"
    renders: "18 of the 22 service lights lit and, while the count is below its total, '18/22 services online': the AI assistant's own count of its services, from the line it prints as each one starts, repeated and never worked out. Not drawn when the runtime reported no count this launch, nor once the node has said there is no AI assistant (§2.2: `services`). Not built: the grid is drawn whatever was counted (`service-lights-without-count`), and a start that counted none ends with all of them lit (`startup-lights-filled-in`)"
    tag: "proposed:stat_startup_services"
    assert:
      matches: {proposed:stat_startup_services: "^[0-9]+/[0-9]+$"}
  - ceg: x_private:startup_prep_steps
    use: display-only
    type: string
    example: "5/8"
    renders: "5 of the 8 prep lights lit and 'Preparing Environment... 5/8'; all 8 and 'Environment Ready' in green when done. The runtime's own count of its prep steps (§2.2: `prep`). Not built: a start that printed none ends with all 8 lit (`startup-lights-filled-in`)"
    tag: "proposed:stat_startup_prep"
  - ceg: x_private:startup_verify_steps
    use: display-only
    type: string
    example: "7/11"
    renders: "7 of the 11 attestation lights lit and 'Platform Attestation... 7/11'; 'Platform Attestation Complete' in green at 11. It counts the runtime's start-up lines and says nothing about what the attestation found (§3; §2.2: `verify`). Not built: a start that printed none ends with all 11 lit and the green line (`startup-lights-filled-in`)"
    tag: "proposed:stat_startup_verify"
  - ceg: x_private:startup_phase
    use: display-only
    type: "enum[INITIALIZING,LOADING_RUNTIME,PREPARING,VERIFYING,STARTING_SERVER,LOADING_SERVICES,READY,ERROR]"
    example: "LOADING_SERVICES"
    renders: "LOADING SERVICES — the phase word of the start of CIRIS on this device, teal; green at READY, red at ERROR. In the language the screen is drawn in (not built: `phase-word-english`). What it reads after the start is open (§5)"
    tag: "proposed:txt_startup_phase"
  - ceg: x_private:startup_status_line
    use: display-only
    type: string
    example: "Checking setup status..."
    renders: "one line under the lights saying what the app is doing now, in the language the screen is drawn in (not built for every line: `status-line-english`, `status-line-english-launch`)"
    tag: "proposed:txt_startup_status"
  - ceg: x_private:client_mode
    use: display-only
    type: "enum[NODE,AGENT,unprobed]"
    example: "NODE"
    renders: "not drawn; it decides the service lights. On NODE they are ABSENT, not zeroed — there is no AI assistant to be 0/22 of. While the question is unanswered they are drawn if the runtime reported a count (§2.2: `gate`, `services`)"
  - ceg: x_private:startup_elapsed_seconds
    use: display-only
    type: int
    example: 7
    renders: "7.0s"
    tag: "proposed:txt_startup_elapsed"
  - ceg: x_private:setup_required
    use: display-only
    type: bool
    example: true
    renders: "not drawn; it is the branch — true (a device with no owner) leaves for the wizard, after the mesh-upgrade notice where the node reports one; false leaves for the session check (§2.2: `setup`)"
  - ceg: x_private:startup_already_serving
    use: display-only
    type: bool
    example: true
    renders: "not drawn; it is the branch — true (the backend answered healthy on the FIRST check and this launch counted no lights) draws NO lights row and goes to READY at once; false is a start and draws them (§2.1; §2.2: `runtime`)"
  - ceg: x_private:startup_wiped_after_release_at
    use: display-only
    type: timestamp
    example: "2026-12-01T09:30:00Z"
    renders: "'This device was released by its previous owner and erased. Claim it with the new PIN.' Only that it happened; nothing of the former owner (§3). Where it is drawn is open (§5). Not built: `released-device-not-said`"
    tag: "proposed:txt_startup_released"
  - ceg: x_private:startup_error
    use: display-only
    type: string
    example: "Timed out waiting for the services to start (0 of 22 online)."
    renders: "'Engine Failed to Start' in red, the reason, then Retry ABOVE the diagnostics block — the control is above the fold, the diagnosis below it. The reason is the node's or the AI assistant's own where one was given, and says what did not answer where nothing did, in the person's language (not built for every reason: `error-reason-english`, `setup-failure-drawn-as-start-failure`)"
    tag: txt_startup_error_reason
```

**Ten tags on this screen are real**, all in `StartupScreen.kt`: the root
`screen_startup` (line 165); under the error, `txt_startup_error_reason` (379),
`txt_startup_error_hint` (387) and `btn_startup_retry` (394); and the two waits
(`StartupNodeTags`, `StartupBrainTags`, lines 457-474): `startup_waiting_node`,
`startup_node_unreachable`, `btn_startup_node_retry`, `startup_waiting_brain`,
`startup_brain_unreachable`, `btn_startup_brain_retry`. The phase word, the
elapsed counter, the status line (and the `[CONSOLIDATOR]` line the runtime
prints, repeated under it while one is open), the language name, the prep,
attestation and service lights and their counts are untagged, so those rows
above are `proposed:` (`startup-lines-untagged`). `screen_startup` exists
because "/tree is empty" is indistinguishable from "nothing composed", and the
same argument applies one level down: a harness can today assert that Startup
composed, that it is waiting on the node or on the kind-of-node question, and
that it stopped with an error, and nothing about the phase, the counts or the
status line. The tags §2.2 derives are the names the rows above use; the five
old names (the root's, `screen_startup`, and the four of the two waits) map to
them under `was:` and nothing is renamed now.

**The phase word is the phase of the start, not of the launch.** The enum
(`StartupPhase`, `StartupViewModel.kt:1122-1144`) declares thirteen members and
eight are ever set. Nothing sets `WAITING_SERVER`, `CHECKING_CONFIG`,
`FIRST_RUN_SETUP`, `AUTHENTICATING` or `WAITING_FOR_AGENT`, because the launch's
later steps run inside an effect keyed on the phase, and changing the phase
would cancel them (`CIRISApp.kt:2046`, `:2132`, `:2405`). So the word reads READY,
in green, from the moment the start has answered: through the wait for the
node, the kind-of-node question, the first-run check and the session check, and
above the node's and the kind-of-node errors. What it should read there is open
(§5).

**The phase word and the status line read one state** (client 0.7.0). They
were two flows written at different moments: the ready line was written 1.2 s
before the phase moved, so a first run on Windows, macOS and Android ended on
"LOADING SERVICES" above "CIRIS is ready" (CIRISAgent runs 50667551922 and
50675152654, the `end` still). The screen now draws both from one value,
`StartupViewModel.line` (`StartupLine`: a phase and the words said under it).
Every line is said with the phase it belongs to, and every phase change carries
the line over, so the two cannot disagree; the ready line is said under READY
(`StartupLineTest`).

```yaml csd:states
populated: {tag: screen_startup, renders: "on a start: phase word, elapsed counter, the prep and attestation lights, and — where there is an AI assistant — its service lights. Over a backend that was already serving (§2.1): phase word, elapsed counter and status line, and NO lights row — lit ones would be a count nobody made"}
empty:     {tag: screen_startup, renders: "there is no empty state: every read of this screen answers yes, no or a refusal, never a list. Where the node says there is no AI assistant the service lights are ABSENT rather than drawn at 0/22 — a zero is a score, an absence is a fact — and nothing is drawn in their place (§2.2: `services`)"}
loading:   {tag: screen_startup, renders: "on a start: the lights counting up with NO error block and NO retry control — loading is this screen's normal state, which is why error must look different. Then one line at a time while the app waits for the node, asks what kind of node it is and asks whether it has an owner. There is no loading state for the start over a backend that was already serving: nothing is loading"}
error:     {tag: btn_startup_retry, renders: "'Engine Failed to Start', the reason (txt_startup_error_reason) and Retry, for a start that failed. A first-run check that got no answer, or that the node refused, is the setup read's own error with Retry (§2.2). Today one with no answer is drawn as a failed start, title included, where nothing answers, and opens the wizard where the node answers its health; one the node refused opens the wizard (`setup-failure-drawn-as-start-failure`, `first-run-failure-read-as-fresh`, `setup-refusal-not-told-apart`). The wait for the node and the kind-of-node question each have an error of their own, with their own Retry (btn_startup_node_retry, btn_startup_brain_retry)"}
```

`error` and `loading` are the pair that must not look alike here, not `error`
and `empty`: a startup that is merely slow and a startup that has failed are the
same picture until the red block appears, and the retry control is the only
element that exists in one and not the other.

### 2.1 When the lights are shown, and where the screen leaves to (CIRISClient#459)

**The rule** is one function, `skipsStartupLights` (`StartupViewModel.kt`), and
it reads two facts:

- **healthy on the first check.** The runtime's `startServer()` polls health;
  `answeredFirstHealthCheck` (`PythonRuntimeProtocol`) is true when the first
  poll answered. A backend that had to be waited for, even once, is a start.
- **no lights counted this launch.** Prep, verify and service lights all at
  zero, read before the two fallbacks that fill prep and verify in.

Both true: there is no start to show. The screen goes to READY at once, with no
service-lights wait and no "ready" pause, and draws no lights row. Anything
else is a start and is shown as one: the lights count, the wait runs, and the
states above apply unchanged. One line in the log says which path was taken
(`[STARTUP][PATH]`).

**Where the screen leaves to.** The router's `currentScreen` belongs to one
composition, and the view models to one Activity; neither outlives a recreated
Activity. The process keeps the route (`ScreenResume`, `ScreenResume.kt`): the
last screen shown inside the shell, forgotten at Login, Setup and Server
Connection, at a return to Startup (Retry, Start over or Erase everything of CSD-039 section 1.1, a change of node), and
with the process. A screen recreated over a backend that was already serving
(healthy on the first check, or a view model that was READY before the
composition began, which is what a configuration change leaves) lands there
instead of on the first screen, once its session check has passed
(`resumeTarget`):

| the person was on | they return to |
|---|---|
| a room, a circle's tab, an instrument, a files list | the same one: the route carries everything the screen reads |
| a call | its room. The call ended with the screen that held it, and joining again is the person's choice |
| a card the shell opens by name | that card |
| a leaf entered with state the old screen held (a peer's detail, a claim in progress) | the card it is a leaf of |
| a screen with no card (Add Federation ID) | the ordinary landing |
| a route the shell no longer offers: a tab or an instrument it does not list, a card placed nowhere | the ordinary landing, never a blank page |

What is NOT kept is the screen's contents: a returned-to screen loads again
from the node, and a draft, a scroll position or an open sheet is gone.

**The session decides first.** The route is used only where the launch check
lands on home with the session open. On a phone that signs in once
(CSD-081 §4.2) that is the session kept on the device. Where the person signs
in every time, the session is held by the composition and is lost with it, so
a recreated screen lands on Login and the held route is forgotten.

**Open, and not this card's to decide:** whether a session that is open in a
live process should survive a recreated screen where sign-in is required
every time. Today it does not. CIRISClient#67 ruled that "a session already
open in this process is not a restore" for a phase change; a recreated
Activity is the same process. Decides: the client lead, in CSD-081.

**The way in that is closed.** `.MainActivity` is `singleTop`, so a tap on the
foreground-service notification or on the launcher icon no longer stacks a
second copy over the first. What remains is Android destroying the Activity
while the process lives, and that is the case this section makes quick.

**Per platform.** The rule is common code. On Android it is the reported case.
On iOS and desktop it never skips today, because both report the prep steps as
complete from the first poll (`getPrepStatus` returns 8 of 8), which this rule
reads as lights counted. Neither showed the ten-second wait: iOS replays the
service lights from `service_status.json` where the agent wrote one, and
desktop counts one service the moment the node answers, so a reconnect there
is about a second. iOS declares one scene (`UIApplicationSupportsMultipleScenes`
false) and the desktop app opens one window, so neither has Android's second
copy; a second desktop process is a second client with its own session.
"Healthy on the first check" decides nothing by itself: on iOS it is true at
every launch, because Swift waits for the server before Compose loads. The
lights rule also needs no lights counted, and the return needs a route the
process held, which a new process does not have.

### 2.2 The screen as a function of its inputs (CSD/5)

Startup has no surface id (`surface: null`), so its tags take the flow id
`startup` (`flow:` in `csd:view`). The blocks model the launch in the order the
code asks (`StartupViewModel.startCIRIS`, then the
`LaunchedEffect(phase, nodeWaitRetries)` of `CIRISApp.kt`):

1. the start of CIRIS on this device (`runtime`);
2. the wait for this device's node to answer (`node`);
3. two questions asked of that node side by side: what kind of node it is
   (`gate`), and whether it has an owner (`setup`, with `owner_seen`);
4. the way out: the wizard (CSD-083), with the mesh-upgrade notice first where
   the node says a 0.5.x mesh was reset (CSD-088), or the session check
   (CSD-081 §4.2), which ends on Login, on home, or on the screen the person
   was on (§2.1).

**Each wait is one read.** The code asks `node`, `gate` and `setup` again and
again until a deadline (`NodeBindWait`: 250 ms doubling to 2 s, for 90 s, or
for the start-up budget where that is longer; the first-run check: every
500 ms, 61 times). A node nobody has heard since it was started has ten minutes
instead (section 2.3). The model keeps one read for the whole wait: `pending` while
it is being asked, `failed` when the deadline passed with no usable answer,
`ok` on the first answer that settles it. Those are the code's own three states
(`NodeWait.Idle`, `Waiting`, `TimedOut`). For `gate`, an answer that says an AI
assistant is attached and has not answered the node yet
(`data.agent = {folded: true, reachable: false}`) settles nothing: the read
stays `pending` and is asked again, and past the deadline the error's last line
is what the node said.

**The session check is not modelled here.** Once the node has an owner, Startup
stays drawn while the launch loads the kept session and asks the node about it
(`GET /v1/auth/me`, `POST /v1/auth/refresh`, `POST /v1/auth/remember/session`;
§3), and it leaves whatever the answers are. Which screen it leaves to is
CSD-081 §4.2's rule, so the model has one way out for it (`to_session`), and
those three routes are cited in §3 and are not writes of this card.

**After the wizard.** Setup's last step returns to this screen while CIRIS
restarts (`reconfiguring`, `CIRISApp.kt`). The same blocks describe it, with three
differences the model does not hold. The wait for the node is the hold's own: it
asks once a second for 240 s and draws no block, only the status line
(`mobile.status_reconfiguring`). An owned node leaves for Login, because the
restart ended the wizard's session. And the pass is drawn as the wizard's last
step carried on, not as a cold start (`afterSetup`, `StartupScreen.kt`
`AfterSetupHold`; decided on 2026-12-21, when the first-run footage cut from the
wizard to two seconds of navy and back). That includes the wait before this
screen opens, while the kind-of-node question is asked again (the Setup arm's
hold, which `/screen` already reports as Startup). It is drawn on the person's
ground, under the band the wizard's first and last steps draw, with the wizard's
own words for the moment Apply is done (`mobile.setup_apply_title_done`,
`mobile.setup_apply_done`), the app's loading mark and the same wait blocks. Its
status line is drawn once the pass has run for four seconds, so a long wait says
what it waits for and the usual pass of a second or two is not narrated. The
navy, the phase word, the elapsed time and the lights are a cold start's: the
navy continues the platform's launch window, and the lights would count a start
this pass is not. The languages do not rotate in it: the wizard was read in the
person's language, and the pass stays in it. Its time-out is `setup = failed`
here, drawn as a launch's error, and its Retry starts the launch again. Under the
Home Assistant add-on the app does not run the node: the `node` wait is skipped,
and an owned node opens home directly. No fixture drives either.

**The diagnostics block.** Under the error the screen draws the block Login and
Interact also draw (`ui/components/DebugLogsBlock.kt`, `StartupScreen.kt:431`;
nothing is drawn where the platform cannot make a bundle). The model keeps no
state for it and names none of its four tags, as CSD-010 does not.

```yaml csd:inputs
context: []
reads:
  # The start of CIRIS on this device, as the platform runtime reports it (`StartupViewModel.startCIRIS`). It is no call of the
  # shared API client: the progress is the backend's own console lines (the prep and verify steps, `[SERVICE n/m] STARTED`), and
  # the wait ends when the platform's own liveness poll answers (`PythonRuntime.*.kt`: Android and iOS ask the node's
  # GET /v1/system/health, or GET /health where the install has no AI assistant; desktop asks GET /v1/identity).
  # `failed`: the runtime ended, or nothing answered in the ten minutes a first answer has (section 2.3), the services did not come up in 60 s, or the backend ended its own start
  # with a line that names no code.
  # `kind`: `started` is a start that was shown and ended ready. `already_serving` is a backend that answered its first check with
  # no light counted this launch (section 2.1). `refused` is the AI assistant ending its own start with a stable code on its
  # console, `[FATAL_CODE] <code> key=value` (CIRISAgent 3.0.13 `ciris_engine/logic/utils/directory_setup.py:207-217`, the one
  # code it prints), followed by the `[FATAL_EXIT]` that ends the wait. Only Android's shell prints that line
  # (`apps/android/src/main/python/mobile_main.py:1336-1337`); elsewhere the same failure ends as `failed`, by the runtime's time.
  # `prep`, `verify`, `services`: the runtime reported that count this launch. Over a backend that was already serving none was
  # (`skipsStartupLights`, `StartupViewModel.kt:1081-1086`), which is the `where:`.
  runtime:
    via: local
    of: []
    carries:
      kind: {type: enum, values: [started, already_serving, refused], keyed_on: fatal_code, reasons: [disk_space]}
      prep: {type: bool, facet: data}
      verify: {type: bool, facet: data}
      services: {type: bool, facet: data}
    where:
      - "runtime.kind != already_serving or not (runtime.prep or runtime.verify or runtime.services)"
  # GET /v1/system/health on this device's own node, asked until anything answers (`awaitNodeBound`, `isNodeReachable`; any HTTP
  # response counts, `CIRISApiClient.isEndpointAnswering`). Where the install has no AI assistant the path is the node's
  # GET /health. CIRISServer 0.7.5 `src/health.rs:609-614` serves both with no session.
  node:
    via: {verb: GET, path: /v1/system/health}
    of: []
  # GET /v1/system/health on this device's own node, read for what kind of node it is (`probeGateOnce`, `getNodeHealth`). The node
  # answers 200 with `data.agent = {folded, reachable}` (CIRISServer 0.7.5 `src/health.rs:217-266`): no AI assistant attached; one
  # attached and answering; or one attached that did not answer the node within 3 s, which is asked again and is `pending` here.
  # `agent`: the AI assistant's screens apply (`ClientMode.AGENT`): one is attached, answering and set up. Only the AI assistant
  # can say it is set up. On a node that names `node:forwards-agent-routes` in GET /v1/federation/conformance, its answer is the
  # `cognitive_state` this same health carries: `SETUP` is not set up (CIRISAgent 3.0.13 reports it only in first run; the client
  # lead's ruling on CIRISClient#605). Elsewhere the app asks GET /v1/setup/status, `setup_required && !has_env_file`
  # (`brainUnconfiguredFrom`, `ClientMode.kt`).
  gate:
    via: {verb: GET, path: /v1/system/health}
    of: []
    carries:
      agent: {type: bool, facet: data}
  # GET /v1/setup/status on this device's own node (`checkFirstRunStatus`). CIRISServer 0.7.5 `src/auth/bootstrap.rs:1776-1819`
  # answers 200 `{data: {is_first_run, setup_required, config_exists, ...}}` to a caller on the device itself, and
  # `src/auth/loopback.rs:44-55` answers any other caller 403 `{error, reason_id: auth.loopback_only}` (`src/auth/refusal.rs:67-71`).
  # The node serves this route itself: an AI assistant's route of the same name is never reached through it (`src/proxy.rs:351`,
  # `:397-408`). `kind`: `first_run` is a node with no owner; `owned` is a node with one, by this answer or by `owner` in
  # GET /v1/setup/owned-nodes; `refused` is that 403, which the app does not tell apart today (`setup-refusal-not-told-apart`).
  # `prior_mesh`: the answer carries `prior_mesh` (a 0.5.x mesh was reset on this device and setup has not completed since,
  # `src/prior_mesh.rs:279-291`). The handler sends it whatever `is_first_run` says. The app reads it with a second GET of the
  # same route (`priorMesh`, `CIRISApp.kt:2194-2197`), and a failed second read draws no notice (CSD-088).
  setup:
    via: {verb: GET, path: /v1/setup/status}
    of: []
    carries:
      kind: {type: enum, values: [first_run, owned, refused], keyed_on: reason_id, reasons: [auth.loopback_only]}
      prior_mesh: {type: bool, facet: data}
    where:
      - "setup.kind != refused or not setup.prior_mesh"
  # GET /v1/setup/owned-nodes on this device's own node, asked beside `setup` (`probeNodeOwnership`): `owner` is the owner on
  # record, absent on a node nobody has claimed (CIRISServer 0.7.5 `src/auth/bootstrap.rs:1753-1770`, 200 always, behind the same
  # 403). Nothing is drawn from it by name; what it says is part of `setup.kind`.
  owner_seen:
    via: {verb: GET, path: /v1/setup/owned-nodes}
    of: []
defs:
  # CIRIS is serving on this device: a start that ended ready, or a backend that was already serving.
  up: "runtime = ok and runtime.kind != refused"
  # The node has said there is no AI assistant to draw for.
  no_agent: "gate = ok and not gate.agent"
  # The error block is drawn: its title, the reason, Retry and the diagnostics block.
  stopped: "runtime = failed or (runtime = ok and runtime.kind = refused) or setup = failed or (setup = ok and setup.kind = refused)"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/StartupScreen.kt
flow: startup
instances:
  # The screen root is a shell tag (`screen_startup`, the one tag every launch draws). It is listed so the scan accounts for it;
  # its derived name is `card_startup_page`, and the old name stands under `was:` until the rename.
  - {id: page, primitive: CardShell, was: screen_startup}
  # The phase word, the seconds since the start, and the status line. Always drawn.
  - {id: phase, primitive: FieldRow}
  - {id: elapsed, primitive: FieldRow}
  - {id: status, primitive: FieldRow}
  # The name of the language the screen is drawn in, until the start has settled, while the screen turns through the languages
  # (`!phase.settled`: drawn before the start is asked too).
  - {id: language, primitive: FieldRow, present: "runtime = idle or runtime = pending"}
  # The start. While it is pending, the three rows of lights and their labels are its progress: each lit light is one line the
  # runtime printed, against a total the app knows (8, 11, and the runtime's own m of `[SERVICE n/m]`). `error` and `refused` are
  # the error block: the title, `error_reason`, Retry, and under them the diagnostics block. `populated` is READY.
  - id: runtime
    primitive: StateBlock
    of: runtime
    states:
      idle:          "runtime = idle"
      loading_known: "runtime = pending"
      error:         "runtime = failed"
      refused:       "runtime = ok and runtime.kind = refused"
      populated:     up
  # The counts that stay on screen once the start has answered. Each is drawn only when the runtime reported it (L4), so none is
  # drawn over a backend that was already serving. `services` counts the AI assistant's services, and is not drawn once the node
  # has said there is none to draw for.
  - {id: prep, primitive: Metric, of: runtime, present: "up and runtime.prep", shown: "up and runtime.prep", sent: runtime.prep}
  - {id: verify, primitive: Metric, of: runtime, present: "up and runtime.verify", shown: "up and runtime.verify", sent: runtime.verify}
  - {id: services, primitive: Metric, of: runtime, present: "up and runtime.services and not no_agent", shown: "up and runtime.services and not no_agent", sent: runtime.services}
  # Waiting for this device's node, and no answer by the deadline (`NodeWaitBlock`). The waiting words are the status line, with
  # a tag a runner can read; the error says where the app asked and for how long, with Retry.
  - id: node
    primitive: StateBlock
    of: node
    present: "node = pending or node = failed"
    states:
      loading: "node = pending"
      error:   "node = failed"
    was: {loading: startup_waiting_node, error: startup_node_unreachable}
  # Asking what kind of node this is (`BrainWaitBlock`): a line while it is asked, and past the deadline an error with Retry that
  # says no usable answer came, with what the node last said under it.
  - id: brain
    primitive: StateBlock
    of: gate
    present: "gate = pending or gate = failed"
    states:
      loading: "gate = pending"
      error:   "gate = failed"
    was: {loading: startup_waiting_brain, error: startup_brain_unreachable}
  # Asking whether this device has an owner. `loading` is the status line; `error` and `refused` are the error block.
  - id: setup
    primitive: StateBlock
    of: setup
    present: "setup = pending or setup = failed or (setup = ok and setup.kind = refused)"
    states:
      loading: "setup = pending"
      error:   "setup = failed"
      refused: "setup = ok and setup.kind = refused"
  # The reason under the error's title: the node's or the AI assistant's own reason where one was given, and what did not answer
  # where nothing did. The hint is drawn for a reason that has one (out of storage: what to free, then Retry).
  - {id: error_reason, primitive: FieldRow, present: stopped}
  - {id: error_hint, primitive: FieldRow, of: runtime, present: "runtime = ok and runtime.kind = refused"}
```

```yaml csd:acts
acts:
  # The screen starts CIRIS itself when it is first drawn (`StartupScreen.kt:140-144`). Not a control.
  - {id: start, present: "runtime = idle", effect: [{ask: runtime}]}
  # Once CIRIS is serving, the app waits for this device's node (`awaitNodeBound`). Not a control.
  - {id: bind, present: "up and node = idle", effect: [{ask: node}]}
  # The node answered: what kind of node it is, and whether it has an owner, are asked. Not controls.
  - {id: probe, present: "node = ok and gate = idle", effect: [{ask: gate}]}
  - {id: check, present: "node = ok and setup = idle", effect: [{ask: setup}, {ask: owner_seen}]}
  # Retry under the error: the whole launch again (`StartupViewModel.retry`), so every later answer is let go. The view model
  # keeps the last kind-of-node answer until the probe answers again (`retry-keeps-gate`).
  - {id: retry, present: stopped, effect: [{drop: [node, gate, setup, owner_seen]}, {ask: runtime}]}
  # Retry on the node's error: the wait again (`retryNodeWait`).
  - {id: node_retry, present: "node = failed", effect: [{ask: node}]}
  # Retry on the kind-of-node error: the question again (`retryBrainProbe`).
  - {id: brain_retry, present: "gate = failed", effect: [{ask: gate}]}
  # The ways out. None is a control: the app leaves by itself once the answers are in.
  # A device with no owner whose node says a 0.5.x mesh was reset: the notice first (CSD-088), whatever the kind-of-node answer.
  - {id: to_notice, present: "setup = ok and setup.kind = first_run and setup.prior_mesh", effect: [{leave: true}]}
  # A device with no owner: the wizard (CSD-083). It is not opened until the kind-of-node answer is in, because its steps depend
  # on it (`composedScreen`, `ComposedScreen.kt`); until then this screen stays drawn, after the notice too.
  - {id: to_setup, present: "setup = ok and setup.kind = first_run and gate = ok", effect: [{leave: true}]}
  # A device with an owner: the session check, which ends on Login, on home, on home with the sign-in sheet, or on the screen the
  # person was on (CSD-081 section 4.2; section 2.1 here).
  - {id: to_session, present: "setup = ok and setup.kind = owned", effect: [{leave: true}]}
```

**Where the code does not draw this yet.** Each entry is checked against the
Kotlin by `packaging/check_csd_code_gaps.py`. All of it was read from source
(this tree, CIRISServer 0.7.5, CIRISAgent 3.0.13-stable); none of it was
observed on a node.

```yaml csd:code_gaps
- id: startup-lights-filled-in
  card: 'each light is a line the runtime printed, and a count is drawn only where the runtime reported it (L4; section 2.2: `prep`, `verify`, `services`)'
  code: 'two fallbacks fill the counts in. Once the backend answers, a prep or verify count still at 0 is set to its total; then `showReadyAndComplete` sets prep and verify to their totals and, where no service was counted, lights every service light at once. A start that printed nothing ends on 8 of 8, 11 of 11, ''Platform Attestation Complete'' in green and every service lit'
  issue: 'CIRISClient#723'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/StartupViewModel.kt
  open_while: 'ALL LIGHTS AT ONCE|FALLBACK: verify was 0|Ensure all lights are populated'
- id: service-lights-without-count
  card: 'the service lights are drawn only where the runtime reported a count this launch, and not once the node has said there is no AI assistant (section 2.2: `services`)'
  code: 'the grid is drawn whenever the kind-of-node answer is not NODE, no answer yet included, whatever was counted: dark where no service printed its line, or lit by the fallback of `startup-lights-filled-in`. Two runtimes report a count the client made: the web build a constant 22 of 22 (`PythonRuntime.wasmJs.kt:35`), desktop 1 of 1 once the node answers (`PythonRuntime.desktop.kt:618-627`)'
  issue: 'CIRISClient#723'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/StartupScreen.kt
  open_while: 'showServiceLights = showLights && clientMode\?\.isNode != true$'
- id: services-wait-unbounded
  card: 'the start is `failed` when the services did not come up in 60 s: the error block with Retry (section 2.2: `runtime`)'
  code: 'while a `[CONSOLIDATOR]` line is open the 60 s limit does not apply. A runtime that stops before it prints the end of its consolidation, and does not answer health again, keeps the screen counting with no error and no Retry'
  issue: 'CIRISClient#723'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/StartupViewModel.kt
  open_while: 'attempts < maxAttempts \|\| _consolidatorStatus\.value != null'
- id: error-reason-english
  card: 'the reason under the error''s title is in the person''s language: the node''s or the AI assistant''s own where one was given, what did not answer where nothing did'
  code: 'a cause with no stable code (`StartupError.Raw`) has no localized text, so its English detail is drawn as it came: the runtime''s exception (desktop: ''Cannot connect to CIRIS server at <url>. Please ensure the server is running.''; iOS: ''Server not responding at <url> after 600s''), a `[FATAL]` line, or a literal of the launch'
  issue: 'CIRISClient#723'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/StartupError.kt
  open_while: 'is StartupError\.Raw -> null'
- id: retry-keeps-gate
  card: 'Retry lets every later answer go, the kind-of-node answer included (section 2.2: `retry`)'
  code: '`StartupViewModel.retry` resets the start and keeps `clientMode`: after a NODE answer, the restarted start draws no service lights until the probe answers again'
  issue: 'CIRISClient#723'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/StartupViewModel.kt
  open_until: 'fun retry\(\) \{[^}]*(_clientMode\.value = null|setClientMode\(null\))'
- id: setup-refusal-not-told-apart
  card: 'a setup read the node refuses (403 `auth.loopback_only`: it answers that route only to a caller on the device itself) is `setup.kind = refused`: the error block with the node''s own reason, which the bundle carries as `auth.loopback_only`, and Retry (section 2.2)'
  code: 'the refusal is not told apart from no answer. `getSetupStatus` reads the 403 body as no data and throws; the first-run check asks again for 30 s (at once where the backend is the node alone) and then, because the node answers its health, asks `probeNodeOwnership`, which reads its own two refused reads as FRESH. The wizard opens for a device whose node would not say whether it has an owner'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/StartupScreen.kt
  open_until: 'state_startup_setup__refused'
- id: first-run-failure-read-as-fresh
  card: 'a first-run check with no usable answer by its deadline is `setup = failed`: the error block with Retry (section 2.2)'
  code: 'where the node answers its health and the setup read keeps failing, `checkFirstRunStatus` ends by asking `probeNodeOwnership`, whose failed reads make FRESH (`nodeOwnershipFrom(null, null)`), logs ''treating as first-run'' and returns true: the wizard opens instead of the error'
  issue: 'CIRISClient#723'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 'treating as first-run'
- id: setup-failure-drawn-as-start-failure
  card: 'a first-run check with no answer stops the launch with the error block, whose reason says what did not answer, in the person''s language, with Retry (section 2.2: `setup`, `error_reason`)'
  code: 'the reason is the English line ''Backend unreachable. Please restart the app.'', which tells the person to restart the app beside a Retry, under the title ''Engine Failed to Start'' and with the lights turned red, though the start had finished. The bundle has no line for this failure'
  issue: 'CIRISClient#723'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 'onErrorDetected\("Backend unreachable'
- id: status-line-english
  card: 'the status line is in the language the screen is drawn in'
  code: 'the start writes English literals to it: ''Python ready'', ''Connected to CIRIS'', ''<n> / <m> services'', ''Setup required'', ''Preparing environment... <n>/8'', ''Attestation: Level <l> (<p>/<t> checks)'' and others; the rest are bundle strings'
  issue: 'CIRISClient#723'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/StartupViewModel.kt
  open_while: '\bsay\("'
- id: status-line-english-launch
  card: 'the status line is in the language the screen is drawn in'
  code: 'the launch''s session step writes English literals to it: ''Token load timeout!'', ''Token exchange complete'', ''Token verified OK'', ''Refreshing... <n>s'', ''Running in limited mode (no LLM)'', ''No stored token, login required'', and error lines that end in the first 30 characters of an exception'
  issue: 'CIRISClient#723'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 'startupViewModel\.setStatus\("'
- id: phase-word-english
  card: 'the phase word is in the language the screen is drawn in'
  code: 'it is `StartupPhase.displayName` (read through `StartupViewModel.line`), one English word or phrase per phase (''LOADING SERVICES'', ''READY'', ''ERROR''), drawn as it is'
  issue: 'CIRISClient#723'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/StartupScreen.kt
  open_while: 'text = line\.phase\.displayName'
- id: startup-lines-untagged
  card: 'the phase word, the elapsed counter, the status line, the language name and the three counts each carry the tag section 2.2 derives: `txt_startup_phase`, `txt_startup_elapsed`, `txt_startup_status`, `txt_startup_language`, `stat_startup_prep`, `stat_startup_verify`, `stat_startup_services`'
  code: 'none of them is tagged: a runner can read that Startup composed, that it waits on the node or on the kind-of-node question, and that it stopped with an error, and nothing about the phase, the counts or the status line'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/StartupScreen.kt
  open_until: '\A(?=[\s\S]*txt_startup_phase)(?=[\s\S]*txt_startup_elapsed)(?=[\s\S]*txt_startup_status)(?=[\s\S]*txt_startup_language)(?=[\s\S]*stat_startup_prep)(?=[\s\S]*stat_startup_verify)(?=[\s\S]*stat_startup_services)'
- id: released-device-not-said
  card: 'after a release, while the node is unclaimed, GET /v1/setup/status carries `wiped_after_release_at` and the person is told that the device was released by its previous owner and erased (section 3)'
  code: 'no Kotlin reads the field, which CIRISServer 0.7.5 sends (`src/auth/bootstrap.rs:1802-1808`), and the bundle has no string for the sentence'
  issue: 'CIRISClient#723'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'wiped_after_release_at|wipedAfterReleaseAt'
  blocked_on: 'section 5: where the sentence is drawn'
```

### 2.3 The first answer of a start (server 0.7.7)

A node that changes its store at its first start after an update runs and
answers nothing meanwhile: seconds on a computer, a minute or more on a phone.
The version before cannot open the store afterwards. So silence before the first
answer is not a failure.

* **It is waited for as long as it lives, up to ten minutes** (`FirstStart`):
  not started again, not ended, on every platform. A refused connection is "not
  up yet" while the host says the process lives, and where the host cannot tell.
  A host that says it has ended is believed at once. The time is time awake: a
  phone that sleeps in the middle loses none of it.
* **One that dies before its first answer is started once more** by the desktop
  app, inside the same start and under the same line; a second death is the
  error with Retry. Exit 75 is no death (CSD-039). On Android the supervisor
  starts the service again and the wait goes on; on an iPhone the runtime is a
  thread of the app, so its end is the error.
* **An error that says nothing answered goes away by itself** when something
  does: it is asked every two seconds while it is drawn. One with another cause
  stays.
* **A node that dies after it has answered** is started again at the
  supervisor's next look: the desktop app holds the process and asks it, not the
  port.
* **A node that has answered since it was started and falls silent** has the
  shorter waits: 5 s after a resume, 90 s here.
* **What the person sees** is `startup_waiting_node` with its seconds, on the
  status line, from the fifth second on; a step the backend names itself stands
  for three seconds first. On an iPhone the same words stand under the steps
  Swift draws while this screen does not exist yet. No error is drawn meanwhile.
* **After ten minutes** it is said, with Retry. Retry waits again: it starts
  nothing beside a node that lives and does not end it.
* **Android** stops its service three minutes after the app goes to the
  background, but not while a start has not answered, for at most ten minutes
  since it began. **An iPhone** gives an app in the background some seconds and
  then suspends it, the node with it; both go on when the app is opened again. If
  iOS ends the suspended app, the next opening is a new start, and what becomes
  of the half-changed store is the node's: pending (CIRISServer).
* **A desktop app closed in the middle** ends the node it started by its ordinary
  stop, and gives it 15 s before a harder one (5 s for a node that has answered).

**No second node beside another program's.** Before the desktop app starts a
node it asks whether another process has the home open, and waits for that one,
up to the same ten minutes, instead of starting. In this order (`HomeHolder`,
`PythonRuntime.desktop.kt`):

1. the launcher started the backend and looks after it: it says so with
   `CIRIS_BACKEND_BY_LAUNCHER=1` (CIRISAgent 3.1.1), or, older, gives the app two
   addresses or the AI assistant's. The app then never starts or restarts one,
   and stops one only for Start over or Erase everything (CSD-039). When that backend dies the app says "The AI assistant stopped", with a
   Retry that looks again and starts nothing;
2. `<home>/run/ciris-agent.json` or `<home>/data/serving.json` names a process
   that lives and started when the file says;
3. a port the node needs is held.

If it answers, it is used; if it leaves, the start goes on; if neither happens,
the app says who has the home open and starts nothing. It is never ended.

Tests: `FirstStartTest`, `BackendSupervisorTest`, `StartupFirstAnswerTest`,
`OneNodePerHomeTest`, `HomeHolderTest`. Not yet observed on a node that changes
its store: pending (CIRISServer 0.7.7).

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| liveness + service map + `data.agent.{folded,reachable}` | `GET /v1/system/health` | CIRISServer (`src/health.rs`, 0.5.168+) | live |
| `ClientMode` (NODE / AGENT / undetermined) | derived from the above, `models/ClientMode.kt` | CIRISClient | live |
| the node's own health, never enriched | `GET /v1/health` | CIRISServer 0.7.5 `src/health.rs:610` — deliberately node-only (`:598-600`) and the boot drift-witness for the contract hashes it serves (`:584-590`) | live, **not called, correctly**: it cannot answer the folded question, which is why `getNodeHealth` moved to `/v1/system/health` (`CIRISApiClient.kt:9165-9176`, CIRISServer#390). The comments on the node-vs-agent gate (`CIRISApp.kt`) and on `clientMode` / `setClientMode` (`StartupViewModel.kt`) name `/v1/system/health` |
| boot progress, as the agent reports it | `GET /v1/system/startup-status` | CIRISAgent 3.0.13 `routes/system/health.py:1023` | live, **not called** — Startup counts services from the backend's console lines (`[SERVICE n/m]`, `StartupViewModel.kt:422`), from `service_status.json` on iOS with `/v1/telemetry/unified` as its fallback (`PythonRuntime.ios.kt:205-218`), and on desktop as one pseudo-service once the node answers (`PythonRuntime.desktop.kt:618-627`). `PythonRuntime.ios.kt:301`'s comment says this route is polled; it is not (`:306` reads the file). It is the agent's own answer to "how far along am I" |
| is setup still required | `GET /v1/setup/status` | CIRISServer 0.7.5 `src/auth/bootstrap.rs:1776-1819`, served by the node itself: the agent's route of that name (CIRISAgent 3.0.13 `routes/setup/status.py:46-47`) is not reached through the node (`src/proxy.rs:351`, `:397-408`) | live; **loopback-only** (`src/auth/loopback.rs:44-55`, 403 `auth.loopback_only` to a caller off the device) |
| is the AI assistant set up | `cognitive_state` in `GET /v1/system/health` where the node names `node:forwards-agent-routes`; `GET /v1/setup/status` elsewhere | CIRISAgent 3.0.13 `routes/system/helpers.py` `get_cognitive_state_safe` (`SETUP` only before the processor starts, in first run), passed through the node's folded health; read by `brainUnconfiguredFrom` (`ClientMode.kt`) in `probeGateOnce` and the node switch | live (the client lead's ruling, CIRISClient#605) |
| whether the node has an owner | `GET /v1/setup/owned-nodes`, then `GET /v1/setup/status` | CIRISServer 0.7.5 `src/auth/bootstrap.rs:1753-1771`; asked by CIRISClient `probeNodeOwnership` (`CIRISApp.kt:7020-7042`) | live. Where the backend is the node alone (after the run-without-AI hand-off, CIRISClient#48, closed), answering is not owned: the check asks these two and a node with no owner (FRESH) is a first run (`CIRISApp.kt:6802-6837`). Two refused or failed reads make FRESH too (`first-run-failure-read-as-fresh`, `setup-refusal-not-told-apart`) |

**Two upstream defects were reported against this screen, and at these
versions neither reaches it.** `CIRIS_FORCE_FIRST_RUN` is still read on every
first-run check of the agent (CIRISAgent 3.0.13
`ciris_engine/logic/setup/first_run.py:178-182`, **CIRISAgent#1195**), but
Startup asks the node's own `/v1/setup/status`, which the node answers from
whether it has an owner. And the agent's status now declares the claim PIN file
(`routes/setup/status.py:84`, `claim_pin_file`; **CIRISAgent#1196**), as the
node's does (`src/auth/bootstrap.rs:1634`, set at `:1782-1786`; `:1790` says
"the wizard reads claim_pin_file to locate the 0600 PIN file"). This is what
the source at those versions does; whether either issue is closed was not
checked.

**Why this card and CSD-084 overlap 100% on routes.** The route map pairs them
because both cite `/v1/system/health` and `/v1/setup/status`. The probe is
shared; the act is not. Startup asks the runtime this app just launched, once,
with nothing for the person to choose; ServerConnection asks a URL the person
chose and exists to change it. Folding them would put a URL field on the boot
screen. CSD-084 §3.1 says the same from its side.

**Why `check_csd_routes.py --print CSD-080` finds no route.** The checker
follows calls from `Screen.Startup`'s composable, and Startup's reads run from
`StartupViewModel`/`PythonRuntime` and from the `LaunchedEffect(phase)` in
`CIRISApp.kt` — not from the screen. The rows above are cited from those call
sites; the heuristic's miss is the checker's, not a missing call.

**A released device.** When a release of this device lands (CSD-037,
CSD-095), its node writes `released.json` in its home and stops; at its next
boot it erases its data, keys and identity and comes back as a brand-new node,
with a new NodeCode and claim PIN (CIRISServer 0.7.5 `src/device_release.rs`:
the marker at `:41`, `wipe_if_released` at `:237`). Between the stop and the
restart nothing answers, and Startup shows its ordinary not-answering state.
After the restart, `GET /v1/setup/status` carries `data.wiped_after_release_at`
(only when, nothing of the former owner) while the node is unclaimed
(`src/auth/bootstrap.rs:1802-1808`, `device_release::wiped_at` at `:51`), and
the person is told: "This device was released by its previous owner and
erased. Claim it with the new PIN." The client reads none of it and the bundle
has no string for it (`released-device-not-said`). Where the sentence is drawn
is open (§5): Startup leaves for the wizard as soon as that answer is in, and
the server's own doc gives it to "the first-run screen"
(`src/device_release.rs:43-47`).

**The session a launch opens (CIRISClient#436).** Where the person signs in
once, Startup's token step is: the stored session; when it is missing or the
node refuses it, the remember token (`POST /v1/auth/remember/session`, its new
token kept, its session adopted); only then Login. The rule, its gate
(`signin-state` `owner_signin.remember`; never a version string) and its tests
are CSD-081 §4.2's; Startup only calls `StaySignedIn.launchSession` before its
existing check. 0.6: pending (CIRISServer#992).

**A session is handed on once it has settled (CIRISClient#455).** Where the
launch renews the stored session (`POST /v1/auth/refresh`, which revokes the
one presented), it renews before any screen or watch is given the session, so
nothing reads with a session the node has just revoked: the approval watch's
first read used to answer 401 about 25 s after every launch on a phone. While
the app runs, a read that crosses a renewal is answered 401 for the old
session; the API client waits for the swap and sends that read again, once,
with the session held now, and any other 401 stands (`SessionGate`,
`SessionRetry`; CSD-081 §4.2). Tests: `SessionGateTest`, `SessionRetryTest`.

**What the launch sends, and what it waits on (CIRISClient#476).** Between the
backend answering and the first screen, Startup stays drawn and these run one
after another, each a wait the person sits through: the node's bind (asked
again for up to 90 s once this start has heard it, and for up to ten minutes
before that (section 2.3), then the error with Retry); `GET /v1/setup/status`; one
gate probe (`GET /v1/system/health`); the first-run check (`/v1/setup/status`,
then `GET /v1/setup/owned-nodes`, asked again every 500 ms for up to 30 s
while the backend does not answer); the kept session's load (5 s); `GET
/v1/auth/me` (10 s); the renewal, `POST /v1/auth/refresh` (15 s); `GET
/v1/system/health` with the session (10 s); and, where there is an agent, its
WORK state (200 ms polls, 30 s). The times are each request's own limit, not
what a healthy node takes. Three rules hold across them:

* **No stand-in is sent as a session.** A host builds the client before anyone
  has signed in and passes a stand-in (`pending` on Android, an empty string
  on iOS and in the browser). It is no session and no `Authorization` header
  is sent for it; a node used to log a refused bearer one second into every
  launch (`SessionRetryTest.aHostsStandInForNoSessionYetIsNotSentAsABearer`).
* **The stored session is renewed before the client holds it.** The session
  the node is about to revoke is sent on the renewal alone; the client is
  given the renewed one, or the stored one when nothing was renewed
  (`LaunchWiringTest`).
* **The launch waits on nothing about attestation.** It makes no trust read;
  the trust shield's one reader starts with the first screen and draws "…"
  until a read answers (CSD-010 §3). The "Platform Attestation" row on this
  screen counts the runtime's own start-up lines and gates nothing.

The billing token is looked at here too, off this path: when the provider ID
token `.env` holds is past its hour, it is renewed silently as soon as the
silent sign-in exists, and written back with `.config_reload` tripped, before
the agent is refused with it (CSD-056 §2; `TokenManagerHandshakeTest`).

## 4. Flow (how)

Cold start with the backend up.

```yaml
expect:
  state: loading
  visible: [screen_startup]
  absent: [btn_startup_retry]
```

Cold start with the backend down for longer than the runtime's own wait
(`runtime = failed`, §2.2).

```yaml
expect:
  state: error
  visible: [screen_startup, btn_startup_retry]
```

Press `btn_startup_retry` with the backend now up → the error block clears and
the phase advances; the screen leaves without a further press, by one of the
ways out of §2.2 (`to_notice`, `to_setup` or `to_session`).

A screen recreated while the process lived, the backend already serving and
the session open (§2.1).

```yaml
expect:
  state: populated
  visible: [screen_startup]
  absent: [btn_startup_retry]
```

The screen leaves, without a press and without the lights wait, for the screen
the person was on.

## 5. QA plan

**Platforms.** All five. Startup is the first screen on every one of them.
`wait_for_ui` (`testing/driver.py:346`) waits for a tree that is not empty,
and while Startup counts, `screen_startup` is the one element that makes it so.

**Not tested here.** The phase sequence (untagged — a flow can assert arrival at
Startup and nothing about what it says); the prep and service lights (untagged);
the language rotation; the HA-addon branch (no fixture). Every `proposed:` tag
above is a one-line `.testable(...)` away and none of them is asserted until
it is tagged.

**The recreated screen (§2.1) is unit-tested and not yet driven.**
`StartupAlreadyServingTest` holds the rule and the view model to it on a test
clock: against a backend that answers healthy on the first check and prints no
service lines, READY within one second of `startCIRIS()`. `ScreenResumeTest`
holds what the process keeps and where a recreated screen returns. No flow
drives it, because the runner has no step that destroys the Activity and keeps
the process. The probe that step needs is "after foreground, `/screen` is what
it was before background, and never Startup for longer than the session
check": a process identity alone passed in the reported case while the person
saw a restart. **Ask (CIRISHarness)**: that step, on Android.

**Open, and this card's owner decides (the client lead, CIRISClient).**

- **What the phase word reads after the start.** It is the phase of the
  start, and nothing can change it later without cancelling the launch's
  effect (§2), so it reads READY in green through the wait for the node, the
  kind-of-node question and the first-run and session checks, and above the
  node's and the kind-of-node errors. A green READY over an error is two
  states at once.
- **Where the released-device sentence is drawn** (§3). Startup leaves for
  the wizard the moment the first-run answer is in (`to_setup`), so a line
  drawn here is on screen for no time. The wizard's first step (CSD-083) is
  the other place, and that card's owner decides with this one's.
- **What a refused setup read offers besides Retry.** The node refuses that
  read for as long as the app is not on its device, so Retry gets the same
  refusal. The way to change the node is CSD-084's, and Startup does not open
  it.

**What is still open, and it is not in this document.** `flow_only:` has a
second source that disagrees with it. `ui/nav/EpistemicNav.kt:431` lists five ids —
`startup`, `login`, `setup`, `server-connection`, `accord-ceremony` — and its
KDoc calls it "a single authoritative inventory for the no-orphans test in
`ShellDestinationTest`" (`CirclesNavTest` before CIRISClient#547). It is not: `ClaimNode`, `AddFederationId` and `VerifyAgent`
have **no `NavSurface` id at all**, so they are a third category the list cannot
model, and `flow_only:` has nothing to cross-check against. **Ask
(CIRISClient)**: either widen `FLOW_ONLY_SURFACES` to cover screens with no
surface id, or say in its KDoc that it inventories unplaced *surfaces* only. An
"authoritative inventory" that is silently partial is the same defect as a
parser returning zero and reporting green — and it is now the only thing
standing between `flow_only:` and being checked against the client itself
rather than only against the hop map.
