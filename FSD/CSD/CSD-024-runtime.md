# CSD-024 — Runtime (the AI assistant's reasoning, stopped mid-thought)

**CSD**: CSD-024 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, "This node"
**Flow**: unwritten — the tags below are the contract the flow will drive

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**The owner of an AI assistant can pause it mid-thought, walk it forward one
step point at a time, see where in its pipeline each step left it, and let it
run again — and the screen says when this sign-in may not do that, rather than
drawing controls that cannot be pressed.**

This is the one surface where a person watches reasoning stop and move on
rather than reading its result. What it draws is not the record CC 3.1.5 names.
`trace:{form}:{version}` is a signed envelope, and CC 3.4.5 makes it pro-self:
"A trace records its own producer's reasoning; a trace someone else minted about
you is a claim, not a trace." The step point drawn here is the AI assistant's
answer to a step: unsigned, and kept only for the visit. A signed
`trace:complete:v1` of a stepped round is an ask (§6, item 5).

The falsifiable claim: **what this screen draws about the AI assistant is its
answer to a read made during this visit, and a control is drawn only where that
answer says it applies.** Neither half holds today. The view model lives as long
as the app (`CIRISApp.kt`, `viewModel { RuntimeViewModel(apiClient) }`), so a
visit opens on the last visit's state (gap `last-visit-drawn`), and the three
controls are drawn in every state, turned off with no reason (gap
`controls-drawn-off`). §2.2 lists every place the code is behind.

## 2. Surface (what)

```yaml csd:surface
surface: runtime
screen: Runtime
```

Under the destinations shell (CSD-149), which every person's app draws, Runtime
is a card of More › This AI assistant: `destination_more -> nav_more_agent ->
nav_epistemic_runtime` (`testing/gate/nav_map.py`, `hops_destinations`). That
entry lists its agent-only cards only where an AI assistant is attached
(`ShellDestination.kt`, `ShellEntry.cards`), so a node with none is never
offered this screen. System (CSD-025) opens it from its processor card
(`btn_system_open_runtime`, `SystemScreen.kt` `ProcessorReadCard`), which it
draws only while an AI assistant is attached. **Step is only here.** Pause and
Resume are also Interact's stop and its Resume (CSD-010 §2.3.2), through the
same route; System has no runtime control of its own.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:step_point
    use: display-only
    type: "enum[start_round,gather_context,perform_dmas,perform_aspdma,conscience_execution,recursive_aspdma,recursive_conscience,finalize_action,perform_action,action_complete,round_complete]"
    example: "perform_aspdma"
    renders: "Current Step: 3. Perform ASPDMA (mobile.runtime_current_step, mobile.step_perform_aspdma) — where the last step left the AI assistant, in the bundle's step names (mobile.step_*), drawn after a step on this visit while the AI assistant is still read as paused. The values are the members of the AI assistant's StepPoint (CIRISAgent v3.0.13, schemas/services/runtime_control.py:81). Not the trace CC 3.1.5 names: an unsigned answer, kept for the visit"
    tag: txt_runtime_step_point
  - ceg: x_private:step_time_ms
    use: display-only
    type: int
    example: 412
    renders: "Time: 412ms (mobile.runtime_time) — how long the AI assistant says the last step took, beside the step point"
    tag: txt_runtime_step_time
  - ceg: x_private:processor_state
    use: display-only
    type: "enum[active,paused]"
    example: "paused"
    renders: "PAUSED (mobile.runtime_paused) or RUNNING (mobile.runtime_running) — what the state read says; the wire says active for running. Drawn only from an answer; Resume and Step are drawn while it says paused, Pause while it says running"
    tag: chip_runtime_processor_state
  - ceg: x_private:cognitive_state
    use: display-only
    type: "enum[WAKEUP,WORK,PLAY,SOLITUDE,DREAM,SHUTDOWN]"
    example: "WORK"
    renders: "WORK, under Cognitive State (system.system_cognitive_state) — the state the read sent, drawn only from an answer. CIRISAgent v3.0.13 sends the string None here in place of a state (section 3)"
    tag: txt_runtime_cognitive_state
  - ceg: x_private:queue_depth
    use: display-only
    type: int
    example: 3
    renders: "3, under Queue Depth (system.system_queue_depth) — the items waiting, as the read sent the number, drawn only from an answer. In CSD/5 a Metric, stat_runtime_queue_depth"
    tag: txt_runtime_queue_depth
  - ceg: x_private:runtime_forbidden
    use: display-only
    type: bool
    example: true
    renders: "This sign-in can't see or change whether the AI assistant is paused. (mobile.interact_runtime_unreadable) — the line of the refused block when the AI assistant answers 403, in place of every value and control. In CSD/5 txt_runtime_forbidden"
    tag: runtime_admin_required
```

```yaml csd:states
idle:      {tag: "proposed:state_runtime_processor__idle", renders: "nothing read yet: only until the read the screen asks when it opens. Today the last visit's state, or RuntimeData's defaults (UNKNOWN, em dashes, three controls turned off), stand there (gap last-visit-drawn)"}
populated: {tag: "proposed:state_runtime_processor__populated", renders: "the processor chip (RUNNING or PAUSED), the cognitive state and the queue depth; Pause while running, Resume and Step while paused; after a step, where it stopped and how long it took"}
empty:     {tag: txt_runtime_queue_depth, renders: "running with nothing waiting: the queue depth reads 0, as the AI assistant sent it. The screen has no empty state of its own (CSD/5 draws this as populated), and an AI assistant that could not read its queue sends 0 too (section 3)"}
loading:   {tag: "proposed:state_runtime_processor__loading", renders: "a read is out, and the refresh says why it is off (mobile.state_loading). Not built: the first read of a visit draws nothing, and a refresh leaves the last answer drawn (gaps state-untagged, refresh-reason)"}
error:     {tag: runtime_error, renders: "'Couldn't read this' and its second line (mobile.state_read_failed, mobile.state_read_failed_body), from ReadFailureBlock (RuntimeScreen.kt:122), with the exception's English under them: no answer, a 5xx, the node's 502. A 401 and a 423 are drawn here today (gaps lapsed-drawn-as-failure, held-drawn-as-failure)"}
refused:   {tag: "proposed:state_runtime_processor__refused", renders: "the AI assistant answered and would not say: a 403, 'This sign-in can't see or change whether the AI assistant is paused.' (txt_runtime_forbidden); or a 423, the owner's stop, notice.stop.text (txt_runtime_held). No value and no control is drawn"}
lapsed:    {tag: "proposed:state_runtime_processor__lapsed", renders: "a 401 that stands after the client's one retry: 'Your session is no longer valid. Sign in again to continue.' (auth.session_expired)"}
not_on_this_node: {tag: runtime_not_on_this_node, renders: "'This device doesn't have an AI assistant runtime to control.' (mobile.runtime_not_on_this_node): the node's bare 404 once no AI assistant is behind it"}
```

**The default-object failure is closed.** `RuntimeData` used to seed
`cognitiveState = "WORK"` and `queueDepth = 0`, so a failed read looked like an
AI assistant up and idle. Both are null until read now, a failed read nulls them
again (`RuntimeViewModel.fetchRuntimeStateInternal`), and the failure is drawn
(`ReadFailureBlock`, `RuntimeScreen.kt:122`). What a failure still leaves
standing (the processor word, the controls, the step lines) is in §2.2.

### 2.1 The screen as a function of its inputs (CSD/5)

**Read from source; nothing here was observed on a node.** The answers below are
read in CIRISAgent v3.0.13 (`v3.0.13-stable`, `bd6021b`) and CIRISServer v0.7.5
(`d8beb4f`). No request of this card was sent to a running node or AI assistant
for this card. The client is read in `RuntimeScreen.kt`, `RuntimeViewModel.kt`,
`CIRISApiClient.kt` (`getRuntimeState`, `pauseRuntime`, `resumeRuntime`,
`singleStepProcessor`) and `api/RuntimeWire.kt` (`parseRuntimeStepBody`).

**No `mode` in the model, and no context at all.** The screen is offered only
where an AI assistant is attached (§2). If the AI assistant goes away while the
screen is open, the node stops passing the route on and answers a bare 404,
which is the read's `not_here`.

**What the read comes to.** The state is read with
`POST /v1/system/runtime/state` (`CIRISApiClient.getRuntimeState`, through the
generated `controlRuntimeV1SystemRuntimeActionPost`). The node does not serve
it: it passes every route it does not serve to the AI assistant folded in with
it (the brain fallback, `src/compose.rs:1612-1627`, 0.7.4 and later;
`src/proxy.rs`, `proxy`). The AI assistant's handler
(`routes/system/runtime.py:82-130`) needs an ADMIN session (`AuthAdminDep`,
`:38`) and answers `execute_state_action` (`routes/system/helpers.py:618-632`)
before anything else runs.

| the answer | in the model | the block draws |
|---|---|---|
| 200 with `processor_state: "paused"` | `answer = paused` | `populated`: PAUSED, the cognitive state, the queue depth; Resume and Step |
| 200 with `processor_state: "active"`: any processor status but PAUSED, ERROR included (what the status read returns when it fails, `services/runtime/control_service/service.py:1386-1398`) | `running` | `populated`: RUNNING, the cognitive state, the queue depth; Pause |
| 403 `Insufficient permissions. Requires ADMIN role or higher.` (`dependencies/auth.py:802-808`): the sign-in is not ADMIN | `forbidden` | `refused`, with the line that says this sign-in can't see or change whether the AI assistant is paused |
| 423 `{detail: {kind: "stopped_by_owner", message, since}}`: the owner's stop stands, told to a signed-in caller (`middleware/held_allowlist.py:52-81`) | `held` | `refused`, with the line that says the AI assistant is stopped by its owner. The shell's notice carries the owner's resume (CSD-146) |
| 401 that stands after `SessionRetry` sent the read again once with a renewed session (`api/SessionRetry.kt`): `Invalid session token`, `Missing authorization header` and the like (`dependencies/auth.py:173-181`, `:338`) | `signed_out` | `lapsed`: the session ended, sign in again |
| the node's bare 404: no AI assistant is behind it, so no fallback is mounted (`src/compose.rs:1619-1627`) | `not_here` | `not_on_this_node`: this device has no AI assistant runtime to control |
| no answer; a 500 (the handler's exception, `runtime.py:128-130`); a 503 (`Runtime control service not available`, `helpers.py:475-482`; `Identity verification unavailable`, when the node could not judge the session, `dependencies/auth.py:355-388`); the node's 502 when it cannot reach the AI assistant (`src/proxy.rs:281-283`); a body that cannot be read | the read is `failed` | `error` |

The 403 and the 401 carry a sentence and no id, and only the 423 carries one
(`detail.kind`). So no value of `answer` is named `refused`: the 403 and the 401
are told apart by their status alone (§3 carries the ask for ids). The words
drawn for each are not modelled.

**What a press comes to.** Pause and Resume post to the same route with
`action` `pause` or `resume` and a fixed reason (`Mobile app pause request`).
Step posts `POST /v1/system/runtime/step` (`routes/system_extensions.py:290-337`,
ADMIN), another handler, which answers before `/runtime/{action}` can because
`system_extensions.router` is mounted first (`api/app.py:367-368`).

| the answer | in the model | drawn |
|---|---|---|
| 200 with `success: true`: "Processing paused[ at step: …]", "Processing resumed", or "Single step completed: …" with `step_point` and `processing_time_ms` | `on_ok` | Pause and Resume: the state is read again. Step: where it stopped and how long it took, under the paused state already read |
| 200 with `success: false`: a pause that failed, said as "Already paused" whatever the cause (`helpers.py:565-592`); a resume refused under an accord halt, under the owner's stop, or with nothing paused, all three said as "Not paused" (`helpers.py:595-615`); a step refused under a halt or while not paused (`service.py:262-282`) | `on_refused`: `pause_declined`, `resume_declined`, `step_declined` | one line with the AI assistant's sentence, and the state read again |
| 401, 403 and 423, as on the read | `on_refused`, the same | the same |
| no answer, 500, 503, the node's 502, the node's bare 404 once no AI assistant is behind it | `on_fail`: `unconfirmed` | one line that says it is not known whether the AI assistant got it, and the state read again |

A declined press says why in the AI assistant's own words
(`mobile.interact_pause_refused`, `mobile.interact_resume_refused`: "The AI
assistant didn't pause: {reason}"); the bundle has no sentence for a declined
step yet (§7, question 3). A press with no answer says
`mobile.interact_runtime_unconfirmed`, as Interact does for the same requests.

**L6: one press each, but a step that performs an action.** None of the three signs a row. Pause writes the owner's
pause record into the AI assistant's data directory before it stops
(`service.py:366-433`; `utils/owner_pause.py`: "a local act of the owner on
their own agent: no signed row, no trace event"), with an entry in its own audit
log, and the pause holds across a restart until a Resume clears it. Resume takes
a pause back and Pause takes a resume back, so each takes one step, as the owner
ruled for the same two requests on Interact (CSD-010 §2.3.2, 2026-12-02). A step
that stops short of PERFORM_ACTION lets the AI assistant take one step point of
its thinking and leaves it paused, so by the same reading it takes one step too.
A step that reaches PERFORM_ACTION dispatches the action the AI assistant
selected, which may speak or call a tool outside the app, and nothing takes that
back: it has no way back and is confirmed (`step_dispatch`, `way_back: none`),
and the sheet names the action as the last step's answer gave it
(`selected_action`), never typed. Decided by the client lead, 2026-12-21 (§7,
question 2). Which step is which is read from the step's own answer, because the
state read carries no step point (CIRISAgent#1483): until a step was answered on
this visit the next one is `unknown`, and an unknown step is confirmed too, with
the sheet saying that this device cannot see which action it may perform. The
registry has no ruling that lets a confirm stand in front of a write that signs
no row and can be undone (`rowless_confirm_unruled`), and none is needed: a
thinking step stays one press.

```yaml csd:inputs
context: []
local:
  # What the last press of Pause, Resume or Step came to, drawn until the next press or a refresh.
  #   pause_declined, resume_declined, step_declined: the AI assistant answered and did not do it. Its answers carry a
  #     sentence and no id: a 200 with `success: false`, a 401 or a 403; the owner's stop (423) carries `detail.kind`.
  #   unconfirmed: no answer, a 5xx (the AI assistant's 500 and 503, the node's 502), or the node's bare 404 once no
  #     AI assistant is behind it. The state read again says what holds.
  act_note: {type: enum, values: [none, pause_declined, resume_declined, step_declined, unconfirmed]}
  # A step was taken on this visit and the AI assistant has not been read as anything but paused since: the step
  # point it stopped at and the time it took are drawn. Any answer that is not `paused` ends it.
  stepped: {type: bool, lives_while: "runtime != ok or runtime.answer = paused"}
  # What the next step will do, as the AI assistant's last step answer said it (the state read carries no step point,
  # CIRISAgent#1483), and lasting as long as the paused state it was read under:
  #   unknown: no step was answered on this visit since the AI assistant was last read as paused, so this device cannot
  #     see whether the next step performs an action. Confirmed, on the safe side (section 7, question 2).
  #   thinking: the last step stopped short of FINALIZE_ACTION; the next one does not dispatch. One press.
  #   dispatch: the last step's step_point was finalize_action, and its step_result carries `selected_action`
  #     (StepResultFinalizeAction, schemas/services/runtime_control.py): the next step is PERFORM_ACTION. Confirmed,
  #     naming that action.
  next_step: {type: enum, values: [unknown, thinking, dispatch], lives_while: "runtime != ok or runtime.answer = paused"}
reads:
  # POST /v1/system/runtime/state (CIRISAgent v3.0.13, routes/system/runtime.py:82-130, helpers.py:618-632; ADMIN),
  # passed on by the node's brain fallback (CIRISServer v0.7.5, src/compose.rs:1612-1627).
  #   running: 200 with processor_state `active`: any processor status but PAUSED.
  #   paused: 200 with processor_state `paused`.
  #   forbidden: 403 "Insufficient permissions. Requires ADMIN role or higher." (dependencies/auth.py:802-808): a sentence, no id.
  #   signed_out: 401 that stands after the client's one retry with a renewed session (api/SessionRetry.kt): a sentence, no id.
  #   held: 423 {detail: {kind: stopped_by_owner, message, since}}, the owner's stop (middleware/held_allowlist.py:52-81).
  #   not_here: a bare 404: no AI assistant is behind the node, so no fallback is mounted (src/compose.rs:1619-1627).
  # No answer, a 5xx (the AI assistant's 500 and 503, the node's 502) or a body that cannot be read is `failed`.
  runtime:
    via: {verb: POST, path: "/v1/system/runtime/{action}"}
    of: []
    carries:
      answer: {type: enum, values: [running, paused, forbidden, signed_out, held, not_here], served_by: agent}
writes:
  # POST /v1/system/runtime/pause (the same route; ADMIN). Signs no row: the AI assistant writes its owner-pause record
  # on disk, then stops before its next step (services/runtime/control_service/service.py:366-433, utils/owner_pause.py).
  # Resume takes it back, so it takes one step (L6; the owner's ruling of 2026-12-02, CSD-010 section 2.3.2).
  pause:
    via: {verb: POST, path: "/v1/system/runtime/{action}"}
    sends: []
    row: null
    confirm: false
    observed_by: runtime
  # POST /v1/system/runtime/resume. Signs no row: it clears the owner-pause record (service.py:443-533). Pause takes it back.
  resume:
    via: {verb: POST, path: "/v1/system/runtime/{action}"}
    sends: []
    row: null
    confirm: false
    observed_by: runtime
  # POST /v1/system/runtime/step (routes/system_extensions.py:290-337; ADMIN). Signs no row. The AI assistant moves on
  # one step point and stays paused. No read shows where it stopped: the step's own answer does, and says what the next
  # step will do (`answers`: dispatch when its step_point is finalize_action, else thinking).
  # A step known to stop short of PERFORM_ACTION is thinking, taken back by nothing and harming nothing: one press.
  step:
    via: {verb: POST, path: /v1/system/runtime/step}
    sends: []
    row: null
    confirm: false
    answers: [thinking, dispatch]
  # The same request, when the step will (dispatch) or may (unknown) reach PERFORM_ACTION: the AI assistant dispatches
  # the action it selected, which may speak or call a tool outside the app, and nothing takes that back. So it has no
  # way back and is confirmed (L6; the client lead's ruling of 2026-12-21, section 7, question 2).
  step_dispatch:
    via: {verb: POST, path: /v1/system/runtime/step}
    sends: []
    row: null
    way_back: none
    confirm: true
    answers: [thinking, dispatch]
defs:
  running_now: "runtime = ok and runtime.answer = running"
  paused_now:  "runtime = ok and runtime.answer = paused"
  answered:    "runtime = ok and runtime.answer in [running, paused]"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/RuntimeScreen.kt
instances:
  # Which state the read of the AI assistant's runtime is in.
  - id: processor
    primitive: StateBlock
    of: runtime
    states:
      idle:             "runtime = idle"
      loading:          "runtime = pending"
      error:            "runtime = failed"
      populated:        answered
      refused:          "runtime = ok and runtime.answer in [forbidden, held]"
      lapsed:           "runtime = ok and runtime.answer = signed_out"
      not_on_this_node: "runtime = ok and runtime.answer = not_here"
    was:
      error: runtime_error
      not_on_this_node: runtime_not_on_this_node
  # Why it would not say: this sign-in may not see or change the runtime (a 403).
  - {id: forbidden, primitive: FieldRow, of: runtime, present: "runtime = ok and runtime.answer = forbidden", was: runtime_admin_required}
  # Why it would not say: the owner's stop stands (a 423).
  - {id: held, primitive: FieldRow, of: runtime, present: "runtime = ok and runtime.answer = held"}
  # Running or paused, as the AI assistant said it.
  - {id: processor_state, primitive: Chip, of: runtime, present: answered}
  # Its cognitive state (WORK, DREAM, ...), as the read sent it.
  - {id: cognitive_state, primitive: FieldRow, of: runtime, present: answered}
  # How many items wait in its queue.
  - {id: queue_depth, primitive: Metric, of: runtime, present: answered, shown: answered, was: txt_runtime_queue_depth}
  # Where the last step stopped and how long it took, while the AI assistant is still read as paused.
  - {id: step_point, primitive: FieldRow, present: "stepped and paused_now"}
  - {id: step_time, primitive: FieldRow, present: "stepped and paused_now"}
  # The action the next step will perform, as the last step's answer named it (`selected_action`), never typed.
  - {id: next_action, primitive: FieldRow, present: "paused_now and next_step = dispatch"}
  # The step points a step walks (the AI assistant's StepPoint), and what each is.
  - {id: pipeline, primitive: CardShell}
  # What the last press came to.
  - {id: act_note, primitive: FieldRow, present: "act_note != none"}
  # Before a step that will or may perform an action. fact_1 names the action as the last step's answer gave it
  # (next_action) when the step will dispatch; when this device cannot see where the pipeline is, it says that this
  # step may perform an action the AI assistant has selected and this device cannot see which. Nothing is typed.
  - id: step_sheet
    primitive: ConfirmSheet
    while: "paused_now and next_step != thinking"
    shows: []
    confirm:
      - issue: step_dispatch
        on_ok:
          thinking: [{set: {stepped: true, next_step: thinking}}]
          dispatch: [{set: {stepped: true, next_step: dispatch}}]
        on_refused: [{set: {act_note: step_declined}}, {ask: runtime}]
        on_fail:    [{set: {act_note: unconfirmed, next_step: unknown}}, {ask: runtime}]
```

```yaml csd:acts
acts:
  # Not a press: the screen asks when it opens (CIRISApp.kt, Screen.Runtime -> startPolling, which reads at once).
  - {id: entry, present: "runtime = idle", effect: [{ask: runtime}]}
  # Not a press either: the read again every 2 s while the screen is drawn (RuntimeViewModel.startPolling).
  - {id: poll, present: "runtime in [ok, failed]", effect: [{ask: runtime}]}
  # The top bar's refresh. Off while a read is out, and says why.
  - {id: refresh, enabled: "runtime != pending", reason: mobile.state_loading, effect: [{set: {act_note: none}}, {ask: runtime}]}
  # The way out.
  - {id: back, effect: [{leave: true}]}
  # Pause, while the AI assistant says it is running. One press.
  - id: pause
    present: running_now
    was: btn_pipeline_pause
    effect:
      - {set: {act_note: none}}
      - issue: pause
        on_ok:      [{ask: runtime}]
        on_refused: [{set: {act_note: pause_declined}}, {ask: runtime}]
        on_fail:    [{set: {act_note: unconfirmed}}, {ask: runtime}]
  # Resume, while it says it is paused. One press.
  - id: resume
    present: paused_now
    was: btn_pipeline_resume
    effect:
      - {set: {act_note: none}}
      - issue: resume
        on_ok:      [{set: {stepped: false}}, {ask: runtime}]
        on_refused: [{set: {act_note: resume_declined}}, {ask: runtime}]
        on_fail:    [{set: {act_note: unconfirmed}}, {ask: runtime}]
  # One step, while it says it is paused and the next step is known not to perform an action. One press.
  - id: step
    present: "paused_now and next_step = thinking"
    was: btn_pipeline_step
    effect:
      - {set: {act_note: none}}
      - issue: step
        on_ok:
          thinking: [{set: {stepped: true, next_step: thinking}}]
          dispatch: [{set: {stepped: true, next_step: dispatch}}]
        on_refused: [{set: {act_note: step_declined}}, {ask: runtime}]
        on_fail:    [{set: {act_note: unconfirmed, next_step: unknown}}, {ask: runtime}]
  # The step that will (dispatch) or may (unknown) perform an action: the sheet first.
  - {id: step_ask, present: "paused_now and next_step != thinking", effect: [{set: {act_note: none}}, {open: step_sheet}]}
```

**Reading the blocks.** The block is in exactly one state. The processor chip,
the cognitive state and the queue depth are drawn only from an answer that says
running or paused: a refusal, a lapsed session, a failed read or no AI
assistant draws none of them, and none of the three controls. Pause is drawn
only while the read says running, Resume and Step only while it says paused, so
no control is ever drawn turned off and none needs a reason. Step is one of two
acts on the same request: `step`, one press, once the last step's answer said
the next one stops short of PERFORM_ACTION; `step_ask`, which opens the sheet,
while the next step will perform the named action or this device cannot see
whether it will (`next_step`, which also ends when the AI assistant is read as
anything but paused). Every outcome of a
press reads the state again, except a step that was taken: it leaves the paused
state as read, and draws where the step stopped. The step lines last while the
AI assistant is still read as paused; any answer that is not `paused`, a resume
from another screen or device included, ends them (`stepped`'s `lives_while`).
Refresh clears the line about the last press.

**What the model leaves out** (`CSD5.md` §6, and these):

* *Time.* The 2 s between two reads (`RuntimeViewModel`, `POLL_INTERVAL_MS`)
  and how long a step takes.
* *A press in flight.* The model's writes answer in one step. The Kotlin turns
  the three controls and the refresh off while a press is out (`isLoading`).
* *Which read is out.* The model has one read, and turns the refresh off
  whenever it is out. The Kotlin turns it off for the person's refresh and for a
  press, not for the first read or the timed one.
* *The words.* What each line says: the AI assistant's sentence in a declined
  line, the cognitive state's word (v3.0.13 sends the string `None`, §3), and
  the instructions under the pipeline.
* *The pipeline card's marks.* Which step point is current and which are done
  comes from the step's answer; the model has the card as one instance.
* *Back inside the shell.* The top bar's arrow (`btn_runtime_back`,
  `RuntimeScreen.kt:76`) is drawn only where the screen is the whole window:
  inside the shell `ScreenTopBar` drops a screen's `navigationIcon`
  (`ui/shell/ScreenTopBar.kt`), and the shell's own arrow (`btn_nav_back`,
  CSD-149) leaves. A flow inside the shell leaves with `btn_nav_back`.
* *`entry` and `poll`.* Neither is a press. The tags derived for them,
  `btn_runtime_entry` and `btn_runtime_poll`, exist in no Kotlin and are never
  drawn.

Outside the model, and so not a gap of it: the error block's detail line is the
exception's own English, outside the bundle ("API error: HTTP 503",
`CIRISApiClient.getRuntimeState`; `ui/screens/ReadFailure.kt`, drawn by the
shared `StateBlock`, as on every screen that draws a read-failure block). The
task list (`TaskCard`, `RuntimeScreen.kt:629`) is never drawn: `getRuntimeState`
always returns no tasks, because the state read sends none.

The old tags, and what CSD/5 derives for them (`check_csd5.py --tags CSD-024`
prints the same):

| derived (this model) | the Kotlin today |
|---|---|
| `state_runtime_processor` (value: the state) | the same name, on the whole page (`:65`) |
| `state_runtime_processor__idle`, `__loading`, `__populated`, `__refused`, `__lapsed` | none: no body of their own (gap `state-untagged`) |
| `state_runtime_processor__error`, `state_runtime_processor__not_on_this_node` | `runtime_error` and `runtime_not_on_this_node`, from `ReadFailureBlock(tagPrefix = "runtime")` (`RuntimeScreen.kt:122-126`). A 401 and a 423 are drawn as `runtime_error` (gaps `lapsed-drawn-as-failure`, `held-drawn-as-failure`) |
| `txt_runtime_forbidden` | `runtime_admin_required`, `AdminWarningCard` (`:594`), whose second sentence is not true (gap `forbidden-sentence`) |
| `txt_runtime_held` | none: a 423 is drawn as a failure (gap `held-drawn-as-failure`) |
| `chip_runtime_processor_state` | the same name, on the status word of `PipelineControlCard` (`:261`), drawn in every state (gap `processor-word-unread`) |
| `txt_runtime_cognitive_state` | the same name (`:358`), drawn in every state (gap `values-drawn-unread`) |
| `stat_runtime_queue_depth` | `txt_runtime_queue_depth` (`:366`), drawn in every state (gap `values-drawn-unread`) |
| `txt_runtime_step_point`, `txt_runtime_step_time` | the same names, on Current Step and Step Time of `PipelineStatusCard` (`:381`, `:389`), drawn in every state (gaps `step-lines-drawn-always`, `step-lines-outlive`) |
| `card_runtime_pipeline` | the same name, on `H3EREPipelineCard` (`:491`) |
| `txt_runtime_act_note` | none: not built (gap `act-outcome-undrawn`) |
| `btn_runtime_pause`, `btn_runtime_resume`, `btn_runtime_step` | `btn_pipeline_pause`, `btn_pipeline_resume`, `btn_pipeline_step` (`:282`, `:295`, `:308`), drawn in every state (gap `controls-drawn-off`) |
| `btn_runtime_step_ask`, `sheet_runtime_step_sheet` and its slots, `txt_runtime_next_action` | none: Step sends at once whatever the next step does (gap `step-dispatch-unconfirmed`) |
| `btn_runtime_refresh` | the same name (`:93`) |
| `btn_runtime_back` | the same name (`:76`), drawn outside the shell only |
| no instance | the stream card (gap `stream-line-from-poll`), the Tokens line (gap `step-lines-drawn-always`), the Last Step Details card (gap `step-lines-outlive`), and the task list, which is never drawn |

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than what §2 and
§2.1 say, with a pattern that holds while it is so. `check_csd_code_gaps.py`
fails when an entry's pattern stops holding, so closing a gap means deleting its
entry in the same commit.

```yaml csd:code_gaps
- id: state-untagged
  card: 'the block says which state it is in, in its root tag state_runtime_processor, with a body for each state: loading while a read is out, refused and lapsed with their lines (CSD/5 L2)'
  code: 'the root tag says the state, and nothing on the screen does while a read is out: the first read of a visit draws nothing (startPolling never sets isLoading, so on a later visit the tag too says the last visit''s state until the answer), and a refresh or a press leaves the last answer drawn with only the refresh glyph and the three controls turned off. A failed read is ReadFailureBlock (runtime_error, runtime_not_on_this_node), drawn above the processor word and the step lines it keeps'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/RuntimeScreen.kt
  open_until: 'state_runtime_processor__loading'
- id: controls-drawn-off
  card: 'Pause is drawn only while the read says running, Resume and Step only while it says paused; before an answer, under a refusal, a lapsed session, a failed read or no AI assistant, none of the three is drawn (CSD/5 L3, L5)'
  code: 'PipelineControlCard draws all three in every state, each turned on from isAdmin, the last processor word and isLoading, and turned off with no reason drawn: all three before the first answer (isAdmin starts false), under a 403, and while a press is out. A failed read, a 401 and a 423 keep isAdmin and the processor word, so the last answer''s controls stay on under the error block'
  issue: 'CIRISClient#704'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/RuntimeScreen.kt
  open_while: 'enabled = isAdmin && isPaused && !isLoading'
- id: processor-word-unread
  card: 'the processor chip (chip_runtime_processor_state) is drawn only from an answer that says running or paused, in the bundle''s words (mobile.runtime_running, mobile.runtime_paused)'
  code: 'the status line draws processorState.uppercase() in every state: UNKNOWN before the first answer (the RuntimeData default), the wire''s ACTIVE for running, and the last answer''s word under a 403, a 401, a 423 or a failed read, since only an answer changes it. mobile.runtime_running and mobile.runtime_paused are in the bundle and nothing draws them'
  issue: 'CIRISClient#704'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/RuntimeScreen.kt
  open_while: 'text = processorState\.uppercase\(\)'
- id: values-drawn-unread
  card: 'the cognitive state (txt_runtime_cognitive_state) and the queue depth (stat_runtime_queue_depth) are drawn only from an answer that says running or paused (CSD/5 L3, L4)'
  code: 'both are drawn in every state, with an em dash (NOT_READ) while nothing is read: before the first answer, under a 403, a 401, a 423 or a failed read. The cognitive state is the word as sent, so the string None that CIRISAgent v3.0.13 sends in place of a state (section 3) is drawn as if it were one'
  issue: 'CIRISClient#704'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/RuntimeScreen.kt
  open_while: 'value = cognitiveState \?: NOT_READ'
- id: step-lines-drawn-always
  card: 'the step point and its time (txt_runtime_step_point, txt_runtime_step_time) are drawn after a step taken on this visit, only while the AI assistant is still read as paused, with the bundle''s step names (mobile.step_*); no tokens line is drawn, because the AI assistant sends no count'
  code: 'PipelineStatusCard draws Current Step, Step Time and Tokens in every state: None (mobile.common_none) and the English N/A before any step, and N/A for tokens always (tokens_used is always null, section 3). The step names come from getStepDisplayName, English written in the code and numbered unlike the pipeline card (4. Conscience against mobile.step_conscience_execution, 4. Conscience Execution)'
  issue: 'CIRISClient#704'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/RuntimeScreen.kt
  open_while: 'tokensUsed\?\.toString\(\) \?: "N/A"'
- id: step-lines-outlive
  card: 'the step lines end with any answer that is not paused (a resume, the owner''s stop, a refusal) and with the visit (CSD/5 L11)'
  code: 'every read copies the step fields into its reading: currentStepPoint, lastStepTimeMs, tokensUsed, lastStepResult (the Last Step Details card) and completedSteps (the done marks of the pipeline card). resumeRuntime clears currentStepPoint and lastStepResult only, nothing clears completedSteps, and a resume made from another screen or device clears nothing'
  issue: 'CIRISClient#704'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/RuntimeViewModel.kt
  open_while: 'completedSteps = _runtimeData\.value\.completedSteps'
- id: act-outcome-undrawn
  card: 'what the last press came to is drawn (txt_runtime_act_note) until the next press or a refresh: declined, with the AI assistant''s own sentence (mobile.interact_pause_refused, mobile.interact_resume_refused, and for a step a string the bundle lacks, section 7), or not known (mobile.interact_runtime_unconfirmed); after either the state is read again at once'
  code: 'the view model writes error (Pause failed:, Resume failed:, Step failed: and the exception''s English) and statusMessage, and the Screen.Runtime arm of CIRISApp.kt only logs runtimeError, so a declined or unanswered press draws nothing, and after one nothing is read until the next 2 s round'
  issue: 'CIRISClient#704'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/RuntimeScreen.kt
  open_until: 'txt_runtime_act_note'
- id: held-drawn-as-failure
  card: 'a 423 is the owner''s stop: the block is refused and its line (txt_runtime_held) says the AI assistant is stopped by its owner (notice.stop.text)'
  code: 'getRuntimeState throws API error: HTTP 423, ReadFailure.of reads that as Failed, and the screen draws runtime_error with the English as its detail line'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/RuntimeViewModel.kt
  open_until: 'AgentHeldException|\b423\b'
- id: lapsed-drawn-as-failure
  card: 'a 401 that stands after the client''s one retry with a renewed session is a session that ended: the block is lapsed and says to sign in again (auth.session_expired)'
  code: 'getRuntimeState throws API error: HTTP 401 and the screen draws runtime_error with the English as its detail line'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/RuntimeViewModel.kt
  open_until: '\b401\b'
- id: forbidden-sentence
  card: 'under a 403 the block is refused and its line (txt_runtime_forbidden) says this sign-in can''t see or change whether the AI assistant is paused (mobile.interact_runtime_unreadable, the sentence CSD-010 draws for the same answer)'
  code: 'AdminWarningCard (runtime_admin_required) draws mobile.runtime_admin_required and mobile.runtime_admin_hint, which says the current state can be viewed. It cannot: the state read is ADMIN too, so a 403 reads nothing. The card is drawn below the controls, the status line and the pipeline, which stay drawn'
  issue: 'CIRISClient#704'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/RuntimeScreen.kt
  open_while: 'mobile\.runtime_admin_hint'
- id: stream-line-from-poll
  card: 'the screen opens no stream and draws no stream line; the reasoning stream is Interact''s (CSD-010)'
  code: 'StreamStatusCard draws Real-time Stream, Connected and a count of updates from the poll succeeding (streamConnected = true, // Simulated), and the instructions (mobile.runtime_instruction_1, _3, _5) say the screen is connected to the reasoning stream and shows reasoning live'
  issue: 'CIRISClient#704'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/RuntimeViewModel.kt
  open_while: 'streamConnected = true, // Simulated'
- id: last-visit-drawn
  card: 'an answer belongs to the visit that asked for it: a visit starts with nothing read (CSD/5 L11)'
  code: 'the view model is made once for the app (CIRISApp.kt, viewModel { RuntimeViewModel(apiClient) }) and stopPolling keeps everything it holds, so a later visit draws the earlier visit''s processor word, its controls (isAdmin is kept, so they are on) and its step lines until its own first read lands'
  issue: 'CIRISClient#701'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/RuntimeViewModel.kt
  open_until: '_runtimeData\.value = RuntimeData\(\)'
- id: poll-keeps-answer
  card: 'the 2 s read is an `ask`, and the model''s `ask` drops the old answer first (CSD/5 L3): as modelled the values go and the block is loading on every timed read'
  code: 'the timed read keeps the last answer drawn while it is out and replaces it when the answer lands. The code is right for a timed read; the model cannot say so (CSD5 section 6, item 1, as CSD-011 carries it). Build the code''s behaviour, not the flicker'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/RuntimeViewModel.kt
  open_while: 'pace\.pause\(POLL_INTERVAL_MS\)'
- id: step-dispatch-unconfirmed
  card: 'a step that will reach PERFORM_ACTION, or may (no step answered on this visit), is sent only from the confirm of a sheet that names the action from the last step''s answer (selected_action) or says this device cannot see which; only a step known to stop short of it takes one press (L6; section 7, question 2)'
  code: 'Step (btn_pipeline_step) calls onSingleStep, which sends POST /v1/system/runtime/step at once in every case; nothing reads selected_action from the answer and no sheet stands in front of a dispatching step'
  issue: 'CIRISClient#704'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/RuntimeScreen.kt
  open_while: 'testableClickable\("btn_pipeline_step"\) \{ onSingleStep\(\) \}'
- id: refresh-reason
  card: 'Refresh, off while the state is being read, says why (mobile.state_loading)'
  code: 'the refresh glyph is turned off while isLoading (the person''s refresh, or a press) with no words'
  issue: 'CIRISClient#700'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/RuntimeScreen.kt
  open_until: 'mobile\.state_loading'
- id: pipeline-acts-run-while-greyed
  card: 'Pause, Resume and Step do nothing while one of them is on its way, in the state they do not apply to, or for someone who is not an administrator'
  code: 'only the button gets `enabled`, so its test modifier''s own press stays on: the keyboard, a mouse on the control''s rim and the test server''s /click run it while it is greyed (a touch does not). btn_pipeline_pause, btn_pipeline_resume and btn_pipeline_step then send the act, and RuntimeViewModel has no guard'
  issue: 'CIRISClient#629'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/RuntimeScreen.kt
  open_while: 'testableClickable\("btn_pipeline_pause"\) \{'
```

## 3. Contracts (who)

Every route below is the AI assistant's. The app sends it to the node (one base
for every route, `platform/NodeRoutes.kt`), and a node with an AI assistant
folded in passes it on (CIRISServer v0.7.5, `src/compose.rs:1612-1627`, the
brain fallback); a node with none answers a bare 404. Rows are CIRISAgent
v3.0.13, read in source.

| value | endpoint | owner | state |
|---|---|---|---|
| the state read | `POST /v1/system/runtime/state` | CIRISAgent | served: `POST /v1/system/runtime/{action}` (`routes/system/runtime.py:82-130`, ADMIN, body `RuntimeAction` required), `execute_state_action` (`routes/system/helpers.py:618-632`). Called by `getRuntimeState` |
| pause | `POST /v1/system/runtime/pause` | CIRISAgent | served, the same route: `execute_pause_action`, `create_pause_response` (`helpers.py:492-503`, `:565-592`); the owner-pause record (`services/runtime/control_service/service.py:366-433`). Called by `pauseRuntime` |
| resume | `POST /v1/system/runtime/resume` | CIRISAgent | served, the same route: `execute_resume_action` (`helpers.py:595-615`), `service.py:443-533`. Called by `resumeRuntime` |
| one step | `POST /v1/system/runtime/step` | CIRISAgent | served by **another route** (`routes/system_extensions.py:290-337`, ADMIN, body optional), reached first because `system_extensions.router` is mounted before `system.router` (`api/app.py:367-368`). Called by `singleStepProcessor` |
| the live step stream | `GET /v1/system/runtime/reasoning-stream` | CIRISAgent | served (`system_extensions.py:903`); opened by Interact (CSD-010), never by this screen |
| queue | `GET /v1/system/runtime/queue` | CIRISAgent | served (`system_extensions.py:39`); not called |
| release memory | `POST /v1/system/runtime/memory/release` | CIRISAgent | served (`routes/system/runtime.py:47-78`, ADMIN); not called, and not a control this card offers |

The node itself serves `GET /v1/system/health` and copies the AI assistant's
cognitive state into it (CSD-011 §2.1); this screen does not read it.

**The state read is `state`, not `status`.** `validate_runtime_action` allows
`pause`, `resume` and `state` (`helpers.py:485-489`), so any other action
answers 400; the client posts `action = "state"` (`getRuntimeState`). `state`
returns before anything else runs (`runtime.py:115-117`), and its helper reads
and changes nothing. It is still a read on a mutating POST route
(CIRISAgent#1209).

**What the state read sends, and what it gets wrong.** `execute_state_action`
answers `processor_state` `paused` or `active`, `cognitive_state`, and
`queue_depth`. Three of those are not what they say:

* `cognitive_state` is `str(getattr(agent_processor, "_current_state", None))`
  (`service.py:1356`), and `AgentProcessor` has no `_current_state`
  (`processors/core/main_processor.py:63`; its state is
  `get_current_state()`, `:1689-1695`). So the read sends the string `"None"`
  for every AI assistant with a processor. The pause and resume answers carry
  the real state (`get_cognitive_state`, `helpers.py:83-94`), and the screen
  does not draw them.
* When the status read fails, `get_runtime_status` returns `processor_status`
  ERROR (`service.py:1386-1398`), which the state read sends as `active`.
* When the queue cannot be read, the queue depth is sent as 0
  (`service.py:1360-1363`; `get_processor_queue_status`, `:584`).

**What a refusal carries.** The 403 (`dependencies/auth.py:802-808`) and the
401s (`:173-181`, `:338`) carry a sentence and no id. A runtime action that the
AI assistant would not do answers 200 with `success: false` and a sentence: a
failed pause says "Already paused" whatever happened (`helpers.py:565-592`), and
a resume refused under the accord halt or the owner's stop says "Not paused"
(`helpers.py:595-615`), though the service names the reason
(`service.py:443-470`: the halt's refusal reason, `stopped_by_owner`). A step
refused under a halt embeds the halt's id in the sentence
(`service.py:235-251`). Only the 423 of the owner's stop carries an id
(`middleware/held_allowlist.py:52-81`, `detail.kind`), the same one
`GET /v1/agent/conditions` reports.

**What a step answers.** `SingleStepResponse` (`system_extensions.py:238-337`):
`success`, `message` ("Single step completed: …" or "Single step failed: …"),
`step_point` (a `StepPoint`, lower case), `step_result`, `pipeline_state`,
`processing_time_ms` (0.0 when none was measured), and `tokens_used`, which is
always null ("Not yet implemented in ProcessorControlResponse"). The client
reads `step_point`, `processing_time_ms` and `tokens_used` by hand
(`parseRuntimeStepBody`); a `success: false` is `RuntimeActionDeclined`.

**The pause outlives a restart.** The owner's pause is a record in the AI
assistant's data directory, read at start before the processor dispatches
anything, and removed only by a resume (`utils/owner_pause.py`). Interact's
paused note says "Restarting the AI assistant also resumes it."
(`mobile.interact_paused_note`), which v3.0.13 does not do; that sentence is
CSD-010's.

## 4. Flow (how)

Open More › This AI assistant › Runtime with an AI assistant attached, signed in
as its owner (ADMIN).

```yaml
expect:
  state: populated
  visible: [state_runtime_processor__populated, chip_runtime_processor_state, txt_runtime_cognitive_state, stat_runtime_queue_depth, btn_runtime_pause, btn_runtime_refresh]
  absent: [btn_runtime_resume, btn_runtime_step]
```

Pause.

```yaml
expect:
  visible: [btn_runtime_resume, btn_runtime_step]
  absent: [btn_runtime_pause]
```

Step once.

```yaml
expect:
  visible: [txt_runtime_step_point, txt_runtime_step_time, btn_runtime_resume]
```

Resume.

```yaml
expect:
  visible: [btn_runtime_pause]
  absent: [txt_runtime_step_point, txt_runtime_step_time]
```

Signed in below ADMIN.

```yaml
expect:
  visible: [state_runtime_processor__refused, txt_runtime_forbidden]
  absent: [btn_runtime_pause, btn_runtime_resume, btn_runtime_step, chip_runtime_processor_state]
```

On a node with no AI assistant.

```yaml
expect:
  absent: [nav_epistemic_runtime]
```

## 5. QA plan

**Platforms.** All five, but the step controls are driven on desktop only:
pausing a real AI assistant mid-round in CI on five platforms multiplies the
flake surface for one assertion.

**Cases.** The model's cases come from the gate (`check_csd5.py --cases`), one
per member and outcome; a flow claims one with a `csd-case:` marker. The
refusals (403, 401, 423) and the unanswered press are driven through the case
proxy (`ciris_harness.case_proxy`), which answers the one armed route the way the
case says.

**Not tested here.** The reasoning stream (Interact's, CSD-010).

## 6. Card vs API vs CC — the delta

1. **Agent-only — closed.** Every route of this screen is the AI assistant's,
   passed on by the node only while one is folded in (§3), and the screen is
   offered only where one is attached (§2). There is no reasoning to step
   through without one. The same holds for Telemetry (CSD-030) and Adapters
   (CSD-020).
2. **The error state — mostly closed.** A failed read is drawn
   (`ReadFailureBlock`) and no longer looks like an AI assistant in WORK with an
   empty queue (§2). What it still leaves standing, and the 401 and 423 it
   draws as failures, are in §2.2.
3. **Tags.** The model derives a tag for every value and state (§2.1). The
   Kotlin tags the state, the processor word, the cognitive state, the queue
   depth, the step lines, the pipeline card, the controls and the failure
   blocks; loading, a refusal and a lapsed session have no body of their own
   (gap `state-untagged`).
4. **A read on a POST route.** `getRuntimeState` posts `action = "state"` to
   the control route; `state` is a pure read (§3) on a mutating route.
   `GET /v1/system/runtime/queue` exists and is not called. **Ask (CIRISAgent):
   give the read its own GET** (CIRISAgent#1209).
5. **CC, and a genuine future ask.** What this screen shows is the substance of
   a `trace:complete:v1`. CC 3.1.5's trace is signed, pro-self (CC 3.4.5), and
   carries exactly one of an inline `trace` or a `manifest`; this screen's step
   point is none of those: it is the step's answer, kept for the visit. That is
   defensible for a live debugger. It stops being defensible the moment a
   person is asked to trust what they saw here: a paused and stepped round
   should be able to produce its `trace:complete:v1`, and the screen should
   offer it (CIRISAgent#1210 is the same ask for Interact's timeline). Recorded
   as an ask, not a defect.
6. **The answers say less than they know (CIRISAgent).** The state read sends
   `"None"` as the cognitive state, `active` for a processor whose status could
   not be read, and 0 for a queue it could not read; a declined resume says
   "Not paused" over the halt or the owner's stop that refused it; no refusal of
   these routes but the 423 carries an id; and a step never sends a token count
   (§3, every line read in source).

## 7. Review — runtime group

Card checked against CIRISAgent v3.0.13 and CIRISServer v0.7.5, in source
(§2.1). Tests: `client/shared/src/desktopTest/.../viewmodels/RuntimeGroupReviewTest.kt`.

**Closed**
- *Step reads its own shape.* `POST /v1/system/runtime/step`
  (`system_extensions.py:290`, ADMIN) answers a `SingleStepResponse`
  (`step_point`, `processing_time_ms`, `tokens_used`), not a
  `RuntimeControlResponse`; `parseRuntimeStepBody` (`api/RuntimeWire.kt`) reads
  it.
- *A declined act is not reported as done.* A 200 with `success: false` is
  `RuntimeActionDeclined`, never "Runtime paused". It is not drawn either (gap
  `act-outcome-undrawn`).
- *Admin is read, not assumed.* `isAdmin` is false until a state read answers,
  and a 403 sets `adminRefused`. The controls are still drawn, turned off, under
  a 403 and before the first answer (gap `controls-drawn-off`).

**Open questions** (each stays open until the one named decides):

1. *A stream, or no stream line?* The screen draws a stream line from its poll
   (gap `stream-line-from-poll`). The card has none; whether Runtime should open
   the reasoning stream as Interact does is a design call. Decides: the client
   lead.
2. *A step that reaches PERFORM_ACTION.* **Decided** (client lead,
   2026-12-21): a step that will reach PERFORM_ACTION is confirmed, and the
   confirm names the action the AI assistant is about to take, as the AI
   assistant reports it, never typed. A performed action can act outside the app
   and may not be undoable, so it is the `way_back: none, confirm: true` class
   this card's batch already uses; stepping through thinking can be taken back
   and stays one press. Where this device cannot see whether the next step
   performs an action (no step answered on this visit; the state read carries no
   step point), the step is confirmed on the safe side, the client lead's
   reading: a confirm the person did not need costs one press, and a missed one
   can let an action out unannounced. The ask that would remove the unknown case
   is CIRISAgent#1483. The Kotlin does not confirm yet (gap
   `step-dispatch-unconfirmed`).
3. *A declined step's sentence.* The bundle has "The AI assistant didn't pause:
   {reason}" and "… didn't resume: {reason}", and nothing for a step. The string
   goes through the translate lane. Decides: the client lead.
4. *The state read on a POST route* (§6, item 4). Decides: CIRISAgent
   (CIRISAgent#1209).
5. *`trace:complete:v1` from a stepped round* (§6, item 5). Decides:
   CIRISAgent, and CIRISConstitution for the trace's shape.

**Stage:** building → building. Every route is confirmed in source and the model
is gated (§2.1); the flow is unwritten, nothing was run against a node, and the
tags in §4 are the model's, some of them drawn under an old name or not yet
(§2.1, §2.2).
