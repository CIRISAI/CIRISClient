# CSD-011 — Cognitive Sessions (the AI assistant's own state, under More › This AI assistant)

**CSD**: CSD-011 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, wave 1
**Flow**: unwritten — the tags below are the contract the flow will drive

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**The person who runs an AI assistant can see whether it is working or in one of
its sessions, put it into DREAM, PLAY or SOLITUDE deliberately, and bring it
back to WORK — and the screen never claims a state it did not read.** It is an
instrument and not a circle's card because the audience is the AI assistant's
owner, not a cohort: no other party is entitled to an opinion about whether this
AI assistant is dreaming. Serves **Fidelity** (CC 1.11 `fidelity`: "Provide
accurate, clear, complete, and truthful information"): a state banner is a claim
about the AI assistant. CC 3.4.5 says the same of configuration in its
`config:{scope}` row, "a third-party assertion of what you are running is a
rumour"; a *client* assertion of it, with nothing read, is worse.

The falsifiable claim: **a state drawn on this screen is the AI assistant's
answer to a read made during this visit.** It holds once the visit's first read
has landed: the view model no longer seeds `WORK`, and a failed read is drawn
(`ReadFailureBlock`, `SessionsScreen.kt:107-113`). It fails before that. Nothing
is read when the screen opens: the first read waits 3 s
(`SessionsViewModel.startPolling`, `POLL_INTERVAL_MS`). And the view model lives
as long as the app (`CIRISApp.kt`, `viewModel { SessionsViewModel(apiClient) }`),
so for those 3 s a second visit draws the first visit's state as if it were now
(gaps `first-read-waits`, `last-visit-drawn`).

**The name is wrong and this CSD says so up front.** CC 3.1.3.1 gives
`session:*` a settled meaning — *which occurrence of a self is handling an
addressed, stateful exchange* — a routing table over a person's devices, keyed
`(community, session)`, ceiling `Cohort`. That is a **Devices & keys** concern
about the person. This screen is the AI assistant's mood. The two share a word
and nothing else, and the surface id `sessions` is the one a later reader will
search for.

## 2. Surface (what)

```yaml csd:surface
surface: sessions
screen: Sessions
```

Under CSD-149's destinations shell, the one every person's app draws, a person
reaches it at More › This AI assistant › Sessions:
`destination_more -> nav_more_agent -> nav_epistemic_sessions`
(`python3 testing/gate/nav_map.py --screen Sessions`). It holds the card only
where an AI assistant is attached: `ShellEntry.cards(hasAgent)` filters out every
agent-only card, and every card of `ShellEntry.MORE_AGENT` is one
(`ShellDestination.kt`). So a device that runs without one has no route to it (`nav_map.py --screen
Sessions --node`: no route), which is right, because the write below is the AI
assistant's. Interact's status line opens it as well: the state word there is a
press (`InteractScreen.kt:928-929`, CSD-010's `open_sessions`). The old top
menu's `menu_sessions` (`CIRISApp.kt:7305`) belongs to a bar that neither shell
draws.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:cognitive_state
    use: display-only
    type: "enum[WORK,DREAM,PLAY,SOLITUDE,WAKEUP,SHUTDOWN,SETUP,WAKEUP_ERROR]"
    example: "WORK"
    renders: "the banner at the top: the state the node passed on from the AI assistant, upper-cased, with the colour the state carries. In the card it is drawn only for an answer that names a state (section 2.1); the Kotlin draws an em dash in every other state (gap banner-drawn-unread)"
    tag: txt_sessions_current_state
  - ceg: x_private:transition_target
    use: emit
    type: "enum[DREAM,PLAY,SOLITUDE,WORK]"
    example: "WORK"
    renders: "the press names the state it asks for: Return to Work asks for WORK, a session's start asks for that session (the draft fence of section 2.1). Today each press opens a dialog and the dialog's confirm sends (gap transition-behind-a-dialog)"
    tag: "proposed:btn_sessions_return_to_work"
```

`session:{kind}` is not a field of this screen. The registry family the
surface's name collides with (CC 3.1.3.1, which of the person's occurrences
holds an exchange) is neither read nor written here, so it has no row above.
An earlier draft listed it as an `unconfirmed` field `blocked_by:
CIRISAgent#1210`; that issue is about the conversation surface's
`trace:complete:v1`, not about sessions, and no issue asks for a
`session:claim` route (§3).

**The state vocabulary is `x_private:` because the registry has no family for
an AI assistant's own state.** The words on the wire are the AI assistant's:
`work`, `dream`, `play`, `solitude`, `wakeup` and `shutdown` in lower case
(the `AgentState` values, CIRISAgent `schemas/processors/states.py:10-18`), and
`SETUP` and `WAKEUP_ERROR` in upper case (`routes/system/helpers.py:58-71`,
`routes/system/health.py:911-913`). The client upper-cases them all. The two
upper-case words would fail the registry's `vocab_pattern`
(`^[a-z0-9][a-z0-9_.-]*$`, compared byte-exact, `_meta.case_rule`), so a family
for this would first need the AI assistant to send one case. The view model also
keeps the state before the last request (`previousState`); nothing draws it, and
this card does not ask for it.

```yaml csd:states
idle:      {tag: "proposed:state_sessions_agent_state__idle", renders: "nothing read yet: only until the read the screen asks when it opens. Today nothing is asked for 3 s, and the em dash tagged sessions_state_unknown, or the last visit's state, stands there (gaps first-read-waits, last-visit-drawn)"}
populated: {tag: "proposed:state_sessions_agent_state__populated", renders: "the banner names the state the AI assistant reported (txt_sessions_current_state); the session it names carries ACTIVE; Return to Work is drawn while the AI assistant is in DREAM, PLAY or SOLITUDE"}
empty:     {tag: sessions_state_unknown, renders: "the node answered and named no state: no AI assistant is folded in, the node could not reach it, or the owner's stop stands. CSD/5 calls this the block's `unknown` (state_sessions_agent_state__unknown). The Kotlin draws an em dash tagged sessions_state_unknown, and draws it before anything is read and beside a failure too (gap unknown-drawn-unread)"}
loading:   {tag: "proposed:state_sessions_agent_state__loading", renders: "a read is out, and the refresh says why it is off (mobile.state_loading). Not built: the Kotlin leaves the last state drawn and only disables the refresh glyph (gaps refresh-keeps-answer, refresh-reason)"}
error:     {tag: sessions_error, renders: "'Couldn't read this' and its second line (mobile.state_read_failed, mobile.state_read_failed_body), from ReadFailureBlock (SessionsScreen.kt:107-113): no answer, or one that cannot be read. A failure whose message names 404 is drawn instead as sessions_not_on_this_node, 'This device doesn't have an AI assistant, so it has no cognitive state.' (gap failed-404-drawn-as-no-assistant)"}
```

`empty` and `error` are drawn differently, and the difference is reachable: a
read that fails draws `sessions_error`, and an answer that names no state draws
only the em dash. What is still drawn as something else is declared in §2.2.

### 2.1 The screen as a function of its inputs (CSD/5)

The three blocks below describe the screen: one read (the state, from the
node's health), the block that says which state that read is in, the banner, the
three session cards with ACTIVE on the one the state names, Return to Work and
what it came to. `packaging/check_csd5.py` walks every state they allow and
checks the registry's laws in each (`FSD/CSD5.md`). The three starts are in a
fourth fence the gate does not check, because the sentence a start needs while
it is off does not exist yet ("The starts are a draft", after the blocks).

Everything here is read from source: this repo's Kotlin, CIRISAgent v3.0.13
(`v3.0.13-stable`, `bd6021b`) and CIRISServer v0.7.5 (`d8beb4f`). Nothing in
this section was observed on a node.

**No `mode` in the model.** The screen is offered only where an AI assistant is
attached (§2), so `mode` is `agent` wherever it can be drawn. If the AI
assistant goes away while the screen is open, the node still answers the read,
with no state in it, and the block is `unknown`; the model needs no input for
that.

**How the read's answer is classified.** The client sends the read to the node
(`CIRISApiClient.getSystemStatus`, `GET $baseUrl/v1/system/health`). CIRISServer
serves that route itself on every node (`src/health.rs`, `router_with_brain`,
`:601-617`, mounted unconditionally, `src/compose.rs:1134-1137`). Its handler,
`folded_health` (`src/health.rs:217-266`), always answers 200 and needs no
session. The node's own health is the base. When an AI assistant is folded in
and answers the node's probe within 3 s, the node copies its `cognitive_state`
on top (`:226-262`), from the AI assistant's own health (CIRISAgent
`routes/system/health.py:860-987`).

| the answer | in the model | the block draws |
|---|---|---|
| 200 whose `cognitive_state` is `work`, `dream`, `play` or `solitude` | `health.state` is that value | `populated`; the session it names carries ACTIVE; Return to Work while in a session |
| 200 with any other word: `wakeup`, `shutdown`, `SETUP` (first run, no processor yet, `helpers.py:58-71`), `WAKEUP_ERROR` (a wakeup step was rejected, `health.py:900-913`) | `other` | `populated`: the banner draws the word, no session is active and none can be started |
| 200 with no `cognitive_state`, or `null`: no AI assistant is folded in (`data.agent.folded: false`), the node did not reach it within 3 s (`agent.reachable: false`, `src/health.rs:221-247`), the owner's stop stands (`health.py:959-967`), or the AI assistant has no processor (`helpers.py:66-71`) | `none` | `unknown` |
| no answer, a status other than 200 (which this node never sends on this route), or a body that cannot be read | the read is `failed` | `error` |

The answer also says whether an AI assistant is folded in and whether it
answered (`data.agent.{folded, reachable}`). The client does not read it
(`getSystemStatus` keeps `status`, `role`, `cognitive_state` and the service
counts), so the model has one value, `none`, for every answer without a state.
Whether the screen should tell those apart is §7, question 3.

**What a request comes to.** Return to Work sends
`POST /v1/system/state/transition {target_state: "WORK", reason}`
(`CIRISApiClient.transitionCognitiveState`). The node does not serve that route:
it passes every request it does not serve to the AI assistant folded in with it
(the brain fallback, `src/compose.rs:1612-1627`, 0.7.4 and later). The AI
assistant's handler (`routes/system/runtime.py:133-233`) needs an ADMIN session
(`AuthAdminDep`, `:38`) and asks its state machine to move
(`services/runtime/control_service/service.py:534-574`). The request signs no
row: the state lives in memory, in the AI assistant's state manager
(`processors/support/state_manager.py`). Another request takes it back, and a
DREAM also ends by itself after 30 minutes (`main_processor.py:1596-1600`). So
it has a way back and takes one step (L6). The registry has no ruling that lets
a confirm stand in front of a write that signs no row and can be undone
(`rowless_confirm_unruled`), and Return to Work is a way out of a session, which
takes no confirm in any case. The Kotlin opens a dialog first (gap
`transition-behind-a-dialog`).

| the answer | in the model | drawn |
|---|---|---|
| 200 `{data: {success: true, message: "Transition to WORK initiated successfully"}}` | `on_ok` | the state is read again |
| 200 with `success: false`, "could not be initiated": the state machine did not move, because the move is not in its table from the current state, the AI assistant's template turns that state off (`state_manager.py:132-212`), or it has no processor (`service.py:545-548`) | `on_refused`: `declined` | one line, and the state read again |
| 400 `Invalid target state …`, 401 (no session, or one that expired), 403 `Insufficient permissions. Requires ADMIN role or higher.` (`dependencies/auth.py:802-808`), each a sentence with no id | `on_refused`: `declined` | the same |
| 423 `{detail: {kind: "stopped_by_owner", message, since}}`: the owner's stop stands (`middleware/held_allowlist.py:52-81`); the one answer with an id | `on_refused`: `declined` | the same |
| 500, 503 (`Runtime control service not available`, `State transition not supported by …`), the node's 502 when it cannot reach the AI assistant (`src/proxy.rs:281-283`), the node's bare 404 once no AI assistant is folded in (no fallback is mounted then, `src/compose.rs:1619-1627`), no answer | `on_fail`: `unknown` | one line, and the state read again |

A refusal of this route carries a sentence and no id, so the outcome is named
`declined` and not `refused`, and the line cannot say which refusal it was
(§3 carries the ask for ids). The line's words are not modelled. The Kotlin has
a sentence for a 403 (`mobile.sessions_error_forbidden`), the one refusal it can
name from the status alone. A 503 from the AI assistant says plainly that
nothing moved. The model still has it as `unknown`, because a 5xx is never a
refusal, and the state read again shows what holds.

```yaml csd:inputs
local:
  # What the last request to change the state came to, drawn until the next request or a refresh.
  #   declined: the AI assistant answered and did not move. Its answers carry a sentence and no id: 200 with
  #     `success: false`, 400, 401, 403; the owner's stop (423) carries `detail.kind`.
  #   unknown: no answer, a 5xx (the AI assistant's 500 and 503, the node's 502), or the node's bare 404 once no
  #     AI assistant is folded in. The state read again says what holds.
  transition_result: {type: enum, values: [none, declined, unknown]}
reads:
  # GET /v1/system/health on the node, with the session but needing none (CIRISServer v0.7.5, src/health.rs
  # `folded_health`, :217-266): always 200, with the AI assistant's `cognitive_state` copied in when the node reached it.
  #   work, dream, play, solitude: the state named (CIRISAgent v3.0.13, routes/system/health.py:873; AgentState).
  #   other: any other word: wakeup, shutdown, SETUP (helpers.py:58-71), WAKEUP_ERROR (health.py:911-913).
  #   none: the answer names no state: no AI assistant folded in, none reached in 3 s, the owner's stop, no processor.
  health:
    via: {verb: GET, path: /v1/system/health}
    of: []
    carries:
      state: {type: enum, values: [work, dream, play, solitude, other, none]}
writes:
  # POST /v1/system/state/transition {target_state: WORK, reason} (CIRISAgent routes/system/runtime.py:133-233; ADMIN),
  # passed on by the node's brain fallback (CIRISServer src/compose.rs:1612-1627). Signs no row: the state machine
  # moves in memory. Another request takes it back, so it takes one step (L6).
  work:
    via: {verb: POST, path: /v1/system/state/transition}
    sends: []
    row: null
    confirm: false
    observed_by: health
defs:
  named:      "health = ok and health.state != none"
  in_session: "health = ok and health.state in [dream, play, solitude]"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SessionsScreen.kt
instances:
  # Which state the read of the AI assistant's state is in.
  - id: agent_state
    primitive: StateBlock
    of: health
    states:
      idle:      "health = idle"
      loading:   "health = pending"
      error:     "health = failed"
      unknown:   "health = ok and health.state = none"
      populated: named
    was:
      error: [sessions_error, sessions_not_on_this_node]
      unknown: sessions_state_unknown
    was_why: "a failed read is one state: the code draws it in two blocks, sessions_error, and sessions_not_on_this_node for a failure whose message names 404, which no node answers on this route (gap failed-404-drawn-as-no-assistant); and the code's em dash sessions_state_unknown is the card's unknown, drawn by the code whenever no state is held (gap unknown-drawn-unread)"
  # The banner: the state as the node passed it on, with the colour the state carries.
  - {id: current_state, primitive: FieldRow, of: health, present: named}
  # The three sessions, each a card with what it is for, and ACTIVE on the one the state names.
  - {id: dream, primitive: CardShell}
  - {id: play, primitive: CardShell}
  - {id: solitude, primitive: CardShell}
  - {id: dream_active, primitive: Chip, of: health, present: "health = ok and health.state = dream"}
  - {id: play_active, primitive: Chip, of: health, present: "health = ok and health.state = play"}
  - {id: solitude_active, primitive: Chip, of: health, present: "health = ok and health.state = solitude"}
  # What the last request came to.
  - {id: transition_declined, primitive: FieldRow, present: "transition_result = declined"}
  - {id: transition_unknown, primitive: FieldRow, present: "transition_result = unknown"}
```

```yaml csd:acts
acts:
  # Not a press: the screen asks when it opens (CIRISApp.kt, Screen.Sessions -> startPolling).
  - {id: entry, present: "health = idle", effect: [{ask: health}]}
  # Not a press either: the read again every 3 s while the screen is drawn (SessionsViewModel.startPolling).
  - {id: poll, present: "health in [ok, failed]", effect: [{ask: health}]}
  # The top bar's refresh. Off while a read is out, and says why.
  - {id: refresh, enabled: "health != pending", reason: mobile.state_loading, effect: [{set: {transition_result: none}}, {ask: health}]}
  # Back to WORK from a session: one press, no confirm (L6; a way out).
  - id: return_to_work
    present: in_session
    was: btn_return_to_work
    effect:
      - {set: {transition_result: none}}
      - issue: work
        on_ok:      [{ask: health}]
        on_refused: [{set: {transition_result: declined}}, {ask: health}]
        on_fail:    [{set: {transition_result: unknown}}, {ask: health}]
```

**Reading the blocks.** The block is in exactly one state. The banner and each
ACTIVE chip are drawn only from an answer that names the state: a read that is
out drops the last one (as modelled; the code keeps it for the timed read, gap
`poll-keeps-answer`). Return to Work is drawn only while the AI assistant is in
DREAM, PLAY or SOLITUDE, the three states it brings it back from. Every outcome
of a request, the one that took included, reads the state again, and that read,
not the request's answer, is what the banner draws: the AI assistant reads its
`current_state` straight after the request and puts the target in when it reads
none (`runtime.py:209`), so that member is not a reading. Refresh clears the line
about the last request.

**The starts are a draft.** The fence below is not checked by the gate, which
reads only the `id:`s it names. It holds the three starts and their writes.

*Why it is a draft.* A start is off from every state but WORK, and on the
session already active (`SessionsScreen.kt:162-183`, `:342`), and an Action that
is off names the sentence that says why (L5). No string of the English bundle
says it. The key the fence names, `mobile.sessions_start_needs_work`, does not
exist yet; its English would be "A session starts only while the AI assistant
is in WORK." The gate refuses a `reason:` the bundle does not hold, and this
card does not write `reason: null`.

*Whose the mismatch is.* The client's. The bundle lacks the string and the
Kotlin draws none (gap `start-off-without-reason`).

*What moves it into the gated blocks.* Add the string to the bundle through the
translate lane. Then move the fence's `writes:` into `csd:inputs` and its
`acts:` into `csd:acts`.

```yaml csd5-draft
writes:
  # The same route as `work`, with the session's state as `target_state`. From WORK the AI assistant's table takes
  # each of the three (state_manager.py:67-69) unless its template turns that state off.
  dream:    {via: {verb: POST, path: /v1/system/state/transition}, sends: [], row: null, confirm: false, observed_by: health}
  play:     {via: {verb: POST, path: /v1/system/state/transition}, sends: [], row: null, confirm: false, observed_by: health}
  solitude: {via: {verb: POST, path: /v1/system/state/transition}, sends: [], row: null, confirm: false, observed_by: health}
acts:
  - id: start_dream
    enabled: "health = ok and health.state = work"
    reason: mobile.sessions_start_needs_work
    effect:
      - {set: {transition_result: none}}
      - issue: dream
        on_ok:      [{ask: health}]
        on_refused: [{set: {transition_result: declined}}, {ask: health}]
        on_fail:    [{set: {transition_result: unknown}}, {ask: health}]
  - id: start_play
    enabled: "health = ok and health.state = work"
    reason: mobile.sessions_start_needs_work
    effect:
      - {set: {transition_result: none}}
      - issue: play
        on_ok:      [{ask: health}]
        on_refused: [{set: {transition_result: declined}}, {ask: health}]
        on_fail:    [{set: {transition_result: unknown}}, {ask: health}]
  - id: start_solitude
    enabled: "health = ok and health.state = work"
    reason: mobile.sessions_start_needs_work
    effect:
      - {set: {transition_result: none}}
      - issue: solitude
        on_ok:      [{ask: health}]
        on_refused: [{set: {transition_result: declined}}, {ask: health}]
        on_fail:    [{set: {transition_result: unknown}}, {ask: health}]
```

*What the draft says.* Each start is one press on its session's card, with no
dialog, for the reason Return to Work has none: it signs no row and another
request takes it back. Its outcomes are Return to Work's. A start is drawn on
every card and is off unless the AI assistant is in WORK, the one state the
Kotlin starts a session from; the AI assistant's table also takes PLAY to
SOLITUDE and WAKEUP to DREAM (`state_manager.py:66`, `:72`), which this screen
does not offer (§7, question 2).

**The back arrow is a draft too.** The screen draws no back arrow of its own:
the shell's arrow (`btn_nav_back`, CSD-149) leaves it. `SessionsScreen` passes
one, `btn_sessions_back`, as `ScreenTopBar`'s `navigationIcon` on a wide
window (`SessionsScreen.kt:62-66`), and `ScreenTopBar` drops `navigationIcon`
inside the shell (`LocalInsideShell`, `ui/shell/ScreenTopBar.kt`). The shell
wraps every signed-in screen, Sessions included (`CIRISApp.kt`, `showSidebar`
leaves out only Startup, Login, MeshUpgraded, Setup and ServerConnection), so
the Kotlin's button is never drawn. The fence names it so that its tag is
accounted for. Deleting the button closes gap `back-never-drawn`; then delete
this fence too.

```yaml csd5-draft
acts:
  - {id: back, effect: [{leave: true}]}
```

**What the model leaves out** (`CSD5.md` §6, and these):

* *Time.* The 3 s between two reads; the 3 s the screen waits before its first
  (gap `first-read-waits`); the 30 minutes after which a DREAM ends by itself.
* *A request in flight.* The model's writes answer in one step. The Kotlin
  turns the refresh off while a request is out (`isLoading || isTransitioning`,
  `CIRISApp.kt`, `Screen.Sessions`) and drops a second request while one is out
  (`SessionsViewModel.initiateSession`).
* *Which read is out.* The model has one read. The Kotlin turns the refresh off
  for the person's own read and not for the timed one; the model turns it off
  whenever the read is out.
* *Who may write.* The request needs an ADMIN session on the AI assistant. No
  read on this screen carries the caller's role, so the model has none, and a
  403 is `declined`.
* *The words.* What the outcome line says, what the dialog says, and the
  session cards' descriptions and the warning above them (`mobile.sessions_warning`).
* *Back.* The shell's own arrow (`btn_nav_back`, CSD-149) leaves; the
  screen's own is never drawn (the draft fence above, gap `back-never-drawn`).
  A flow leaves with `btn_nav_back`.
* *`entry` and `poll`.* Neither is a press. The tags derived for them,
  `btn_sessions_entry` and `btn_sessions_poll`, exist in no Kotlin and are never
  drawn.

Outside the model, and so not a gap of it: the error block's detail line is the
exception's own English, outside the bundle ("Health check failed: 503 Service
Unavailable", `CIRISApiClient.getSystemStatus`; `ui/screens/ReadFailure.kt:60`,
drawn by `ui/primitives/StateBlock.kt:159-160`, shared by every screen that
draws a read-failure block).

The old tags, and what CSD/5 derives for them (`check_csd5.py --tags CSD-011`
prints the same):

| derived (this model) | the Kotlin today |
|---|---|
| `state_sessions_agent_state` (value: the state), `__idle`, `__loading`, `__populated` | none: no tag says which state the block is in (gap `state-untagged`) |
| `state_sessions_agent_state__error` | `sessions_error`, and `sessions_not_on_this_node` for a failure whose message names 404, both from `ReadFailureBlock(tagPrefix = "sessions")` (`SessionsScreen.kt:107-113`) |
| `state_sessions_agent_state__unknown` | `sessions_state_unknown`, the banner's em dash (`:257`), drawn whenever no state is held (gap `unknown-drawn-unread`) |
| `txt_sessions_current_state` | the same name, on the banner (`:222`), drawn in every state (gap `banner-drawn-unread`) |
| `card_sessions_dream`, `card_sessions_play`, `card_sessions_solitude` | none: `SessionCard` registers no tag (gap `cards-untagged`) |
| `chip_sessions_dream_active`, `chip_sessions_play_active`, `chip_sessions_solitude_active` | none: the ACTIVE label is untagged text (gap `active-untagged`) |
| `txt_sessions_transition_declined`, `txt_sessions_transition_unknown` | none: not built (gap `transition-outcome-undrawn`) |
| `btn_sessions_refresh` | the same name (`:82`) |
| draft: `btn_sessions_back` | the same name (`:65`), passed on a wide window and dropped by `ScreenTopBar` inside the shell, which wraps this screen: never drawn (gap `back-never-drawn`) |
| `btn_sessions_return_to_work` | `btn_return_to_work` (`:192`), which opens the dialog whose `btn_confirm_session` sends (gap `transition-behind-a-dialog`) |
| draft: `btn_sessions_start_dream`, `btn_sessions_start_play`, `btn_sessions_start_solitude` | `btn_initiate_${title.lowercase()}` (`:343`), built from the translated title (gap `start-tag-from-title`) |
| no instance | `btn_confirm_session` and `btn_cancel_session` (`:380`, `:388`): the dialog the card does not have |

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than what §2 and
§2.1 say, with a pattern that holds while it is so. `check_csd_code_gaps.py`
fails when an entry's pattern stops holding, so closing a gap means deleting its
entry in the same commit.

```yaml csd:code_gaps
- id: first-read-waits
  card: 'the screen asks for the state when it opens (entry): the block is loading until the first answer of the visit lands'
  code: 'nothing is read when the screen opens: startPolling waits POLL_INTERVAL_MS (3 s) before its first read, and until then the screen draws whatever the view model holds (gap last-visit-drawn)'
  issue: 'CIRISClient#704'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SessionsViewModel.kt
  open_while: 'while \(isActive\) \{\s+pace\.pause\(POLL_INTERVAL_MS\)'
- id: last-visit-drawn
  card: 'an answer belongs to the visit that asked for it: a visit starts with nothing read (CSD/5 L11)'
  code: 'the view model is made once for the app (CIRISApp.kt, viewModel { SessionsViewModel(apiClient) }) and stopPolling keeps the last reading, so a later visit draws the earlier visit''s state, or its failure, as current until its own first read lands 3 s in'
  issue: 'CIRISClient#701'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SessionsViewModel.kt
  open_until: '_currentState\.value = CognitiveStateReading\(\)'
- id: poll-keeps-answer
  card: 'the 3 s read is an `ask`, and the model''s `ask` drops the old answer first (CSD/5 L3): as modelled the banner goes and the block is loading on every timed read'
  code: 'the timed read keeps the last state drawn while it is out and replaces it when the answer lands. The code is right for a timed read; the model cannot say so (CSD5 section 6, item 1, as CSD-048 and CSD-084 carry it). Build the code''s behaviour, not the flicker'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SessionsViewModel.kt
  open_while: 'pace\.pause\(POLL_INTERVAL_MS\)'
- id: refresh-keeps-answer
  card: 'the person''s refresh is a read like the first: while it is out the block is loading, and the last state is not drawn as the answer (CSD/5 L3)'
  code: 'refresh() keeps the last state, its banner and its ACTIVE label drawn until the answer lands; only the refresh glyph says a read is out, by being disabled'
  issue: 'CIRISClient#704'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SessionsViewModel.kt
  open_while: '_isLoading\.value = true\s+_errorMessage\.value = null\s+viewModelScope\.launch'
- id: state-untagged
  card: 'the block says which state it is in, in its root tag state_sessions_agent_state, with a body for each state, loading while a read is out (CSD/5 L2)'
  code: 'no tag carries the block''s state, and nothing is drawn while a read is out'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SessionsScreen.kt
  open_until: 'state_sessions_agent_state'
- id: unknown-drawn-unread
  card: 'the block is unknown only for an answer that names no state; before the first answer it is idle or loading, and after a failure it is error alone (CSD/5 L2, L3)'
  code: 'CurrentStateBanner tags its em dash sessions_state_unknown whenever no state is held: before anything is read, and beside sessions_error after a failure, because recordFailure empties the state; a failed read is drawn in two states at once'
  issue: 'CIRISClient#704'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SessionsScreen.kt
  open_while: 'if \(currentState == null\) Modifier\.testable\("sessions_state_unknown"\)'
- id: banner-drawn-unread
  card: 'the banner (txt_sessions_current_state) is drawn only for an answer that names a state (CSD/5 L3)'
  code: 'the banner is drawn in every state, with an em dash (NOT_READ) under Current State when no state is held'
  issue: 'CIRISClient#704'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SessionsScreen.kt
  open_while: 'testable\("txt_sessions_current_state", currentState \?: NOT_READ\)'
- id: failed-404-drawn-as-no-assistant
  card: 'a read that failed is error, whatever status came: every node serves /v1/system/health (CIRISServer src/health.rs router_with_brain, mounted unconditionally in src/compose.rs), so a 404 is no answer of this node'
  code: 'recordFailure classifies with ReadFailure.of, which reads a message naming 404 (getSystemStatus throws Health check failed: 404 Not Found) as NotOnThisNode, and the screen draws sessions_not_on_this_node, This device doesn''t have an AI assistant, so it has no cognitive state.'
  issue: 'CIRISClient#704'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SessionsViewModel.kt
  open_while: 'failure = ReadFailure\.of\(e\)'
- id: refresh-reason
  card: 'Refresh, off while the state is being read, says why (mobile.state_loading)'
  code: 'the refresh glyph is disabled while isLoading (its own read, or a request) with no words'
  issue: 'CIRISClient#700'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SessionsScreen.kt
  open_until: 'mobile\.state_loading'
- id: return-offered-off-the-three
  card: 'Return to Work is drawn only while the state read is DREAM, PLAY or SOLITUDE, the three states it brings the AI assistant back from'
  code: 'the screen draws it for every state but WORK, WAKEUP, SHUTDOWN and UNKNOWN, so SETUP, WAKEUP_ERROR and any other word get it; canReturnToWork(), which leaves out SETUP and WAKEUP_ERROR, is called by nothing. Under WAKEUP_ERROR the AI assistant would take the request (state_manager.py BASE_TRANSITIONS has WAKEUP to WORK with no condition) and so leave a wakeup whose step it rejected'
  issue: 'CIRISClient#704'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SessionsScreen.kt
  open_while: 'currentState\.state !in listOf\("WORK", "WAKEUP", "SHUTDOWN", "UNKNOWN"\)'
- id: transition-behind-a-dialog
  card: 'a request to change the state is one press: it signs no row and another request takes it back, so nothing stands in front of it (CSD/5 L6, rowless_confirm_unruled); Return to Work is a way out of a session, and a way out takes no confirm'
  code: 'every press of Return to Work or Initiate opens ConfirmSessionDialog (btn_confirm_session, btn_cancel_session), whose title and question repeat the session card, and the request is sent from its confirm'
  issue: 'CIRISClient#728'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SessionsScreen.kt
  open_while: 'ConfirmSessionDialog\('
  decides: 'the owner, and CIRISConstitution for a registry ruling if a confirm is to stay (section 7, question 1)'
- id: transition-outcome-undrawn
  card: 'what the last request came to is drawn until the next request or a refresh, declined (txt_sessions_transition_declined) or not known (txt_sessions_transition_unknown), and the state is read again at once whatever came'
  code: 'the view model writes statusMessage and errorMessage and the Screen.Sessions arm of CIRISApp.kt only logs them, so a declined or unanswered request draws nothing, and after one nothing is read until the next 3 s round. The words it would draw: a 400 as Invalid state requested, a 401 as Authentication required, a 403 as Only an administrator can change this AI assistant''s cognitive state., a 503 as State transition not supported (the AI assistant''s 503 also means its control service is missing), any other failure as Failed to transition with the exception''s English, and a 200 that did not move as the AI assistant''s own English sentence'
  issue: 'CIRISClient#704'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SessionsScreen.kt
  open_until: 'txt_sessions_transition_declined'
- id: cards-untagged
  card: 'each session is a card with its own tag: card_sessions_dream, card_sessions_play, card_sessions_solitude'
  code: 'SessionCard registers no tag on its card'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SessionsScreen.kt
  open_until: 'card_sessions_dream'
- id: active-untagged
  card: 'ACTIVE on the session the state read names is a chip with its tag: chip_sessions_dream_active, chip_sessions_play_active, chip_sessions_solitude_active'
  code: 'the ACTIVE label is untagged text inside SessionCard'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SessionsScreen.kt
  open_until: 'chip_sessions_dream_active'
- id: start-off-without-reason
  card: 'a start that is off says why, in a sentence the bundle does not have yet (mobile.sessions_start_needs_work, A session starts only while the AI assistant is in WORK.); the three starts are the draft fence of section 2.1'
  code: 'Initiate is disabled from every state but WORK, and on the session already active, with nothing that says why'
  issue: 'CIRISClient#704'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SessionsScreen.kt
  open_until: 'mobile\.sessions_start_needs_work'
- id: start-tag-from-title
  card: 'each start has one tag in every language: btn_sessions_start_dream, btn_sessions_start_play, btn_sessions_start_solitude'
  code: 'the Initiate button''s tag is built from the translated title, btn_initiate_${title.lowercase()}: btn_initiate_dream in English, btn_initiate_sueño in Spanish, btn_initiate_夢 in Japanese, so a flow written to the card finds no start outside English'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SessionsScreen.kt
  open_while: 'testableClickable\("btn_initiate_\$\{title\.lowercase\(\)\}"\)'
- id: back-never-drawn
  card: 'the screen draws no back arrow of its own; the shell''s arrow (btn_nav_back) leaves it'
  code: 'SessionsScreen passes a back IconButton tagged btn_sessions_back as navigationIcon on a wide window, which ScreenTopBar drops inside the shell, and the shell wraps this screen: the button is never drawn'
  issue: 'CIRISClient#734'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SessionsScreen.kt
  open_while: 'testableClickable\("btn_sessions_back"\)'
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| the AI assistant's cognitive state | `GET /v1/system/health` | CIRISServer serves it on every node (`src/health.rs`, `folded_health`, `:217-266`) and copies in the AI assistant's `cognitive_state` (CIRISAgent `routes/system/health.py:860-987`) | live — read by `CIRISApiClient.getSystemStatus`, every 3 s while the screen is drawn (`SessionsViewModel.startPolling`) and on Refresh |
| request a transition | `POST /v1/system/state/transition` | CIRISAgent (`routes/system/runtime.py:133-233`, ADMIN); the node passes it on to the AI assistant folded in with it (CIRISServer `src/compose.rs:1612-1627`) | live — `SystemApi.transitionCognitiveStateV1SystemStateTransitionPost`, via `CIRISApiClient.transitionCognitiveState` |
| which occurrence holds an exchange | **no route** — `session:claim:v1`, CC 3.1.3.1 | CIRISPersist | **missing**, and not this screen's job; recorded so the name collision is on the record |

**Host check.** The read is the node's: CIRISServer answers `/v1/system/health`
itself, with or without an AI assistant, and adds the AI assistant's state when
it reaches it. The write is the AI assistant's: CIRISServer has no route of its
own for `/v1/system/state/transition` and passes it on through the brain
fallback, which is mounted only when an AI assistant is folded in. Without one
the node answers a bare 404, which the card has as `unknown`. The card being
agent-only is what keeps that from being met in practice.

**Asked of CIRISAgent.** (1) The refusals of
`/v1/system/state/transition` carry a sentence and no id: 400, 401 and 403 are
`detail` strings, and a request the state machine would not take is a 200 with
`success: false` and "could not be initiated", which says neither why (not from
this state, turned off by the template, no processor) nor what would be taken.
A stable reason id on each would let this screen say which. (2) A request for
WORK is taken from WAKEUP, a wakeup whose step was rejected included
(`WAKEUP_ERROR` on health), because the state machine's table has WAKEUP to WORK
with no condition (`state_manager.py:65`); `health.py:900-913` says such an AI
assistant has not completed the sequence that authorises it to work. Whether an
ADMIN request may end it that way is the AI assistant's to say. (3) No answer of
the AI assistant says which of DREAM, PLAY and SOLITUDE its template turns on:
the state machine drops the moves the template turns off
(`state_manager.py:132-150`), and nothing under its `adapters/api/` reads the
template's `cognitive_behaviors`. So a start is offered for a state the AI
assistant will not take, and the person learns it only afterwards, from the
declined line (not drawn today, gap `transition-outcome-undrawn`). Saying which
are on would let the screen leave those starts off and say why.

## 4. Flow (how)

More › This AI assistant › Sessions, on an AI assistant in WORK, signed in as
ADMIN. Before the first expect, wait one round (3 s):
nothing is read sooner on opening (gap `first-read-waits`). After a request the
AI assistant took, the view model reads the state again at once; after one it
did not take, nothing is read until the next round (gap
`transition-outcome-undrawn`).

```yaml
expect:
  visible: [btn_sessions_refresh, txt_sessions_current_state]
  absent: [btn_return_to_work, sessions_error]
  text: {txt_sessions_current_state: "WORK"}
```

Today a start takes two presses: `btn_initiate_dream`, then `btn_confirm_session`
(the card's one press is `btn_sessions_start_dream`, a draft). `btn_initiate_dream`
is the English tag: it is built from the translated title (gap
`start-tag-from-title`).

```yaml
expect:
  visible: [btn_return_to_work]
  text: {txt_sessions_current_state: "DREAM"}
```

Press `btn_return_to_work`, then `btn_confirm_session` (the card's one press is
`btn_sessions_return_to_work`).

```yaml
expect:
  absent: [btn_return_to_work]
  text: {txt_sessions_current_state: "WORK"}
```

With the owner's stop standing on the AI assistant (its stopped record,
CIRISAgent `utils/emergency_stop.py`), wait one round. While the stop stands the
AI assistant's health names no state (`routes/system/health.py:959-967`), and
the node passes on none. No screen of this app stands that stop today: the
shell's Stop everything is a different act, a shutdown, after which, on the
desktop where CSD-145 measured it (§3.1, row 1), nothing answers the read.

```yaml
expect:
  visible: [sessions_state_unknown]
  absent: [btn_return_to_work, sessions_error]
```

Point the client at an address where nothing answers: the read fails.

```yaml
expect:
  visible: [sessions_error]
```

Today `sessions_state_unknown` is drawn beside `sessions_error` there (gap
`unknown-drawn-unread`); the flow should not lean on its absence until that
gap closes.

## 5. QA plan

**Platforms.** All five. Nothing here is platform-specific; the three cards and
the dialog are plain Compose.

**Not tested here.** Whether the AI assistant actually dreams — the screen
asserts the request was taken and then reads the state, not that the cognitive
loop did anything with it. The 3 s poller's behaviour across app backgrounding
(the request layer holds every request while the app is in the background past
its grace, `AppVisibilityGate`).

**Upstream asks.** Three, to CIRISAgent, in §3: ids on the refusals of
`/v1/system/state/transition`, whether WORK may be taken from a rejected
wakeup, and which sessions the template turns on. The rest is CIRISClient's
own (§2.2).

## 7. Review — runtime group

Card checked against CIRISAgent v3.0.13 and CIRISServer v0.7.5. Tests:
`client/shared/src/desktopTest/.../viewmodels/RuntimeGroupReviewTest.kt`
(`sessions_a_403_says_admin_only`,
`sessions_an_accepted_request_is_not_written_as_an_arrival`,
`sessions_setup_is_not_a_state_you_return_to_work_from`) and
`HonestStatesTest.kt` (`sessions_is_not_seeded_WORK`).

**Closed**
- *Error mapping.* `transitionCognitiveState` checks `response.success`, so a
  400/401/403/503 reaches the view model's status branches instead of failing
  while decoding the error body as a transition; 403 has its own sentence
  (`mobile.sessions_error_forbidden`). None of those sentences is drawn yet
  (gap `transition-outcome-undrawn`).
- *A request is not an arrival.* The AI assistant reads `current_state` straight
  after REQUESTING the transition and puts the target in when it reads none
  (`runtime.py:209` on v3.0.13), so that value is not a reading. The view model
  reads health again instead.
- *Not seeded WORK.* The view model starts unread (`CognitiveStateReading()`),
  and a failed read is drawn (`ReadFailureBlock`).

**Corrected.** This section said that "Return to work" offered from SETUP and
WAKEUP_ERROR was excluded. Only the view model's `canReturnToWork()` leaves them
out, and the screen does not call it: the button is still drawn under both
(gap `return-offered-off-the-three`). The note also said neither state takes
WORK. SETUP does not (no processor yet). WAKEUP_ERROR does, as WAKEUP does (§3,
ask 2).

**Questions, each with who decides.**
1. Should a confirm stand in front of a change of state? The card says no (L6:
   it signs no row and has a way back; Return to Work is a way out). Keeping the
   dialog needs a ruling the registry does not have (`rowless_confirm_unruled`).
   Decides: the owner, with CIRISConstitution for the registry.
2. Should the screen offer every move the AI assistant's table takes, PLAY to
   SOLITUDE and WAKEUP to DREAM among them, or only starts from WORK, as today?
   Decides: the client lead.
3. Should the screen say why the answer names no state (no AI assistant folded
   in, not reached, the owner's stop), which the node's answer already tells
   apart (`data.agent.{folded, reachable}`) save for the stop? Decides: the
   client lead; the stop is told only to a session, by CC's ruling of
   2026-12-04 (`health.py:959-963`).
4. The sentence for a start that is off, `mobile.sessions_start_needs_work`,
   does not exist. Its English is proposed in §2.1; it goes in through the
   translate lane. Decides: the client lead.

**Stage:** building → building.
