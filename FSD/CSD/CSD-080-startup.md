# CSD-080 — Startup (the screen before there is a shell)

**CSD**: CSD-080 · **Standard**: CSD/3 (`CSD.md`) · **Origin**: the Locked Spec, B10 (the paths every new user takes)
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
exit: "Login; or Setup directly under the HA addon; or, for a screen recreated over a backend that was already serving with its session open, the screen the person was on (§2.1)"
```

**`flow_only: true` is checked in both directions**, which is the point of it:
`Screen.Startup` must be declared in `CIRISApp.kt` (it is —
`object Startup : Screen()`, line 5710), must **not** be sidebar-reachable, and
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
`testing/gate/nav_map.py` derives hops from `CirclesNav.kt` placements and the
`NavSurface.X -> Screen.Y` table; `Screen.Startup` is in neither, and
`CIRISApp.kt:1789-1792` suppresses the sidebar entirely while it is on screen.
The gate names the same set: `Startup` is in `FLOW_ONLY`
(`testing/gate/screen_atlas.py:42`) and in `docs/atlas.json`'s `flow_only`.

CSD/3 §2.0 assumes every surface is in the sidebar and has no shape for a
pre-shell one. `flow_only:` is that shape, and all eight cards in the
CSD-080..087 range carry it. What it still cannot be cross-checked against is in
§5.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "health:liveness:{version}"
    bind: {version: v1}
    use: display-only
    type: string
    example: "18/22"
    renders: "18/22 services online — the node's own count, repeated, never derived"
    tag: "proposed:txt_startup_services"
    assert:
      matches: {proposed:txt_startup_services: "^[0-9]+/[0-9]+$"}
  - ceg: x_private:startup_phase
    use: display-only
    type: "enum[INITIALIZING,LOADING_RUNTIME,PREPARING,VERIFYING,STARTING_SERVER,WAITING_SERVER,LOADING_SERVICES,CHECKING_CONFIG,FIRST_RUN_SETUP,AUTHENTICATING,WAITING_FOR_AGENT,READY,ERROR]"
    example: "WAITING_SERVER"
    renders: "WAITING FOR BACKEND — the phase word, teal; yellow at FIRST-TIME SETUP, green at READY, red at ERROR"
    tag: "proposed:txt_startup_phase"
  - ceg: x_private:client_mode
    use: display-only
    type: "enum[NODE,AGENT,unprobed]"
    example: "NODE"
    renders: "on NODE the 22 cognitive-service lights are ABSENT, not zeroed — there is no brain to be 0/22 of"
    tag: "proposed:row_startup_service_lights"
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
    renders: "not drawn; it is the branch — true routes to Login (or to Setup under the HA addon), false to the stored-token path"
    tag: "proposed:txt_startup_setup_required"
  - ceg: x_private:startup_already_serving
    use: display-only
    type: bool
    example: true
    renders: "not drawn; it is the branch — true (the backend answered healthy on the FIRST check and this launch counted no lights) draws NO lights row and goes to READY at once; false is a start and draws them (§2.1)"
    tag: "proposed:row_startup_lights"
  - ceg: x_private:startup_error
    use: display-only
    type: string
    example: "Backend unreachable. Please restart the app."
    renders: "ENGINE FAILED in red, the message, then Retry ABOVE the debug block — the control is above the fold, the diagnosis below it"
    tag: "proposed:txt_startup_error"
```

**Only two tags on this screen are real**: `screen_startup`
(`StartupScreen.kt:148`) and `btn_startup_retry` (`StartupScreen.kt:357`). The
phase word, the elapsed counter, the prep lights, the service lights and the
service count are all untagged, so every value this screen exists to show is
`proposed:`. That is the honest state and it is also the gap: `screen_startup`
exists because "/tree is empty" is indistinguishable from "nothing
composed", and the same argument applies one level down — a harness can today
assert that Startup composed, and nothing about what it says.

```yaml csd:states
populated: {tag: screen_startup, renders: "on a start: phase word, elapsed counter, prep lights, and — on AGENT — the 22 service lights with a count. Over a backend that was already serving (§2.1): phase word, elapsed counter and status line, and NO lights row — lit ones would be a count nobody made"}
empty:     {tag: "proposed:txt_startup_no_services", renders: "NODE build: 'This node has no assistant services.' The 22-light row is absent rather than rendered at 0/22 — a zero is a score, an absence is a fact"}
loading:   {tag: screen_startup, renders: "on a start: the lights counting up with NO error block and NO retry control — loading is this screen's normal state, which is why error must look different. There is no loading state over a backend that was already serving: nothing is loading"}
error:     {tag: btn_startup_retry, renders: "'CIRIS engine failed to start', the message, Retry; plus proposed:txt_startup_error for the sentence"}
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
Connection, at a return to Startup (Retry, a reset, a change of node), and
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

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| liveness + service map + `data.agent.{folded,reachable}` | `GET /v1/system/health` | CIRISServer (`src/health.rs`, 0.5.168+) | live |
| `ClientMode` (NODE / AGENT / undetermined) | derived from the above, `models/ClientMode.kt` | CIRISClient | live |
| the node's own health, never enriched | `GET /v1/health` | CIRISServer `src/health.rs:585` — deliberately node-only (`:573-575`) and the boot drift-witness for the contract hashes it serves (`:563-565`) | live, **not called, correctly**: it cannot answer the folded question, which is why `getNodeHealth` moved to `/v1/system/health` (`CIRISApiClient.kt:6098-6103`, CIRISServer#390). The comments on the node-vs-agent gate (`CIRISApp.kt`) and on `clientMode` / `setClientMode` (`StartupViewModel.kt`) name `/v1/system/health` |
| boot progress, as the agent reports it | `GET /v1/system/startup-status` | CIRISAgent `routes/system/health.py:947` | live, **not called** — Startup counts services from the backend's console lines (`[SERVICE n/m]`, `StartupViewModel.kt:180`), from `service_status.json` on iOS with `/v1/telemetry/unified` as its fallback (`PythonRuntime.ios.kt:230, 313-318`), and as one pseudo-service on a node (`PythonRuntime.desktop.kt:683-689`). `PythonRuntime.ios.kt:313`'s comment says this route is polled; it is not (platform source, reported). It is the agent's own answer to "how far along am I" |
| is setup still required | `GET /v1/setup/status` | **both**: CIRISAgent `routes/setup/status.py:45` and CIRISServer `src/auth/bootstrap.rs` | live on the agent; **loopback-only on the node** (`src/auth/loopback.rs:44`, 403 off-host) |
| "the node answers, so setup is done" | node reachability probe on `:4243` | CIRISClient | live — `CIRISApp.kt:5051-5078` stops asking `:8080` after the run-without-AI hand-off (CIRISClient#48, **CLOSED**) |

**Two upstream defects land on this screen.**
`CIRIS_FORCE_FIRST_RUN` is re-read on every `/v1/setup/status` call, so
`setup_required` never clears and Startup re-opens the wizard in a loop —
**CIRISAgent#1195**, five rounds observed. And a client that did not launch the
node guesses `<home>/claim_pin` because the AGENT's status does not declare it
(the NODE does: `claim_pin_file` is a response field at
`CIRISServer src/auth/bootstrap.rs:1352`, populated `:1418-1436`, and `:1426`
says "the wizard reads claim_pin_file to locate the 0600 PIN file" — so #1196 is
CIRISAgent-only, with zero `claim_pin` hits in `routes/setup/status.py` on `main`) —
**CIRISAgent#1196**; it does not break Startup, but it is the reason the claim
this screen hands off to silently skips.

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
with a new NodeCode and claim PIN (CIRISServer `feat/release-by-roster-quorum`,
unreleased). Between the stop and the restart nothing answers, and Startup
shows its ordinary not-answering state. After the restart, `GET /v1/setup/status`
carries `data.wiped_after_release_at` (RFC 3339, only when, nothing of the
former owner) while the node is unclaimed, and Startup says: "This device was
released by its previous owner and erased. Claim it with the new PIN."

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
again for up to 90 s, then the error with Retry); `GET /v1/setup/status`; one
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

Cold start with the backend down for longer than the 60 × 500 ms budget.

```yaml
expect:
  state: error
  visible: [screen_startup, btn_startup_retry]
```

Press `btn_startup_retry` with the backend now up → the error block clears and
the phase advances; the screen leaves for `Login` (or `Setup` under the HA
addon) without a further press.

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

**Platforms.** All five. Startup is the first screen on every one of them and
`screen_startup` is what `wait_for_ui` keys off (`testing/gate/session_fixture.py:145`).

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

**What is still open, and it is not in this document.** `flow_only:` has a
second source that disagrees with it. `EpistemicNav.kt:395` lists five ids —
`startup`, `login`, `setup`, `server-connection`, `accord-ceremony` — and its
KDoc calls it "a single authoritative inventory for the no-orphans test in
`CirclesNavTest`". It is not: `ClaimNode`, `AddFederationId` and `VerifyAgent`
have **no `NavSurface` id at all**, so they are a third category the list cannot
model, and `flow_only:` has nothing to cross-check against. **Ask
(CIRISClient)**: either widen `FLOW_ONLY_SURFACES` to cover screens with no
surface id, or say in its KDoc that it inventories unplaced *surfaces* only. An
"authoritative inventory" that is silently partial is the same defect as a
parser returning zero and reporting green — and it is now the only thing
standing between `flow_only:` and being checked against the client itself
rather than only against the hop map.
