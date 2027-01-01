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
answer says it applies.** The view model lives as long as the app
(`CIRISApp.kt`, `viewModel { RuntimeViewModel(apiClient) }`), so it puts what it
holds back to nothing when the page is opened and when it is left
(`startPolling`, `stopPolling`), and the page draws from the answer alone.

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
registry_sha256: 2143184473b97c5f807422276788a54a78a41798e68b720decd4dea968e125da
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
    renders: "WORK, under Cognitive State (system.system_cognitive_state) — the state the read sent, in the bundle's word for it (mobile.interact_state_*), drawn only from an answer. CIRISAgent v3.0.13 sends the string None here in place of a state (section 3), which is drawn as a dash"
    tag: txt_runtime_cognitive_state
  - ceg: x_private:queue_depth
    use: display-only
    type: int
    example: 3
    renders: "3, under Queue Depth (system.system_queue_depth) — the items waiting, as the read sent the number, drawn only from an answer"
    tag: stat_runtime_queue_depth
  - ceg: x_private:runtime_forbidden
    use: display-only
    type: bool
    example: true
    renders: "This sign-in can't see or change whether the AI assistant is paused. (mobile.interact_runtime_unreadable) — the line of the refused block when the AI assistant answers 403, in place of every value and control"
    tag: txt_runtime_forbidden
  - ceg: x_private:selected_action
    use: display-only
    type: "enum[observe,speak,tool,reject,ponder,defer,memorize,recall,forget,task_complete]"
    example: "speak"
    renders: "Speak, under Next action (mobile.runtime_next_action, mobile.interact_action_*) — the action the next step carries out, as the last step's answer named it, while the AI assistant is still read as paused; also the first line of the sheet in front of that step. An action the bundle has no word for is drawn as sent"
    tag: txt_runtime_next_action
```

```yaml csd:states
idle:      {tag: state_runtime_processor, renders: "nothing read yet: only until the read the screen asks when it opens. The tag says `idle` and the block draws nothing: no word, no number, no control"}
populated: {tag: state_runtime_processor__populated, renders: "the processor chip (RUNNING or PAUSED), the cognitive state and the queue depth; Pause while running, Resume and Step while paused; after a step, where it stopped and how long it took"}
empty:     {tag: stat_runtime_queue_depth, renders: "running with nothing waiting: the queue depth reads 0, as the AI assistant sent it. The screen has no empty state of its own (CSD/5 draws this as populated), and an AI assistant that could not read its queue sends 0 too (section 3)"}
loading:   {tag: state_runtime_processor__loading, renders: "a spinner in place of the values and the controls: a read is out, or a press is (then with 'Working…', mobile.files_act_working, under it). Refresh is off and says why (mobile.state_loading)"}
error:     {tag: state_runtime_processor__error, renders: "'Couldn't read this' and its second line (mobile.state_read_failed, mobile.state_read_failed_body), from ReadFailureBlock, never the exception's text: no answer, a 5xx, the node's 502, a processor word that is neither active nor paused"}
refused:   {tag: state_runtime_processor__refused, renders: "the AI assistant answered and would not say: a 403, 'This sign-in can't see or change whether the AI assistant is paused.' (txt_runtime_forbidden); a 423, the owner's stop, notice.stop.text (txt_runtime_held); or a 429, 'Too many requests. Try again in a moment.' (mobile.state_too_many_requests). No value and no control is drawn"}
lapsed:    {tag: state_runtime_processor__lapsed, renders: "a 401 that stands after the client's one retry: 'Your session is no longer valid. Sign in again to continue.' (auth.session_expired)"}
not_on_this_node: {tag: state_runtime_processor__not_on_this_node, renders: "'This device doesn't have an AI assistant runtime to control.' (mobile.runtime_not_on_this_node): the node's bare 404 once no AI assistant is behind it"}
```

**A read that failed is not an AI assistant at rest.** What the read came to is
one value (`RuntimeRead`): the processor word, the cognitive state and the queue
depth live inside an answer, so nothing of them is there to draw before one,
under a no or after a failure.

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
| 429 `{detail, error: "rate_limit_exceeded", retry_after, message}`: the route is rate limited, sixty a minute by default (`middleware/rate_limiter.py:300-322`), and this page asks thirty of them; `error` is the id | `throttled` | `refused`, with the line that says there were too many requests |
| no answer; a 500 (the handler's exception, `runtime.py:128-130`); a 503 (`Runtime control service not available`, `helpers.py:475-482`; `Identity verification unavailable`, when the node could not judge the session, `dependencies/auth.py:355-388`); the node's 502 when it cannot reach the AI assistant (`src/proxy.rs:281-283`); a body that cannot be read | the read is `failed` | `error` |

The 403 and the 401 carry a sentence and no id, and only the 423 (`detail.kind`)
and the 429 (`error`) carry one. So no value of `answer` is named `refused`: the 403 and the 401
are told apart by their status alone (§3 carries the ask for ids). The words
drawn for each are not modelled.

**What a press comes to.** Pause and Resume post to the same route with
`action` `pause` or `resume` and a fixed reason (`Mobile app pause request`).
Step posts `POST /v1/system/runtime/step` (`routes/system_extensions.py:290-337`,
ADMIN), another handler, which answers before `/runtime/{action}` can because
`system_extensions.router` is mounted first (`api/app.py:367-368`).

| the answer | in the model | drawn |
|---|---|---|
| 200 with `success: true`: "Processing paused[ at step: …]", "Processing resumed", or "Single step completed: …" with `step_point` and `processing_time_ms` | `on_ok` | Pause and Resume: the state is read again. Step: where it stopped and how long it took, under the paused state already read; an em dash for each the answer did not say |
| 200 with `success: false`: a pause that failed, said as "Already paused" whatever the cause (`helpers.py:565-592`); a resume refused under an accord halt, under the owner's stop, or with nothing paused, all three said as "Not paused" (`helpers.py:595-615`); a step refused under a halt or while not paused (`service.py:262-282`) | `on_refused`: `pause_declined`, `resume_declined`, `step_declined` | one line with the AI assistant's sentence, and the state read again |
| 401, 403, 423 and 429, as on the read | `on_refused`, the same | the same, with the reason in the bundle's words where it has them (`declinedBecause`) |
| no answer, 500, 503, the node's 502, the node's bare 404 once no AI assistant is behind it | `on_fail`: `unconfirmed` | one line that says it is not known whether the AI assistant got it, and the state read again |

A declined press says why in the AI assistant's own words
(`mobile.interact_pause_refused`, `mobile.interact_resume_refused`: "The AI
assistant didn't pause: {reason}"; for a step `mobile.runtime_step_refused`, "The
AI assistant didn't take the step: {reason}"). A press with no answer says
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
this visit the next one is `unknown`, and it stays so after an answer that does
not say where the step stopped (`unseen`; 3.0.13 and 3.1.1 say it for no step,
§3). An unknown step is confirmed too, with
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
  # point it stopped at and the time it took are drawn. Any answer that is not `paused` ends it, but for "asked too
  # often" (throttled), which says nothing of it. So does a Resume that was done, and a Resume or a step without an
  # answer. What the next step will do (`next_step`) goes with it.
  stepped: {type: bool, lives_while: "runtime != ok or runtime.answer in [paused, throttled]"}
  # What the next step will do, as the AI assistant's last step answer said it (the state read carries no step point,
  # CIRISAgent#1483), and lasting as long as the paused state it was read under:
  #   unknown: no step was answered on this visit since the AI assistant was last read as paused, or the answer did not
  #     say where the step stopped (`unseen`), or named no action at finalize_action, so this device cannot see whether
  #     the next step performs an action, or which. Confirmed, on the safe side (section 7, question 2).
  #   thinking: the last step stopped short of FINALIZE_ACTION; the next one does not dispatch. One press.
  #   dispatch: the last step's step_point was finalize_action, and its step_result carries `selected_action`
  #     (StepResultFinalizeAction, schemas/services/runtime_control.py): the next step is PERFORM_ACTION. Confirmed,
  #     naming that action.
  next_step: {type: enum, values: [unknown, thinking, dispatch], lives_while: "runtime != ok or runtime.answer in [paused, throttled]"}
reads:
  # POST /v1/system/runtime/state (CIRISAgent v3.0.13, routes/system/runtime.py:82-130, helpers.py:618-632; ADMIN),
  # passed on by the node's brain fallback (CIRISServer v0.7.5, src/compose.rs:1612-1627).
  #   running: 200 with processor_state `active`: any processor status but PAUSED.
  #   paused: 200 with processor_state `paused`.
  #   forbidden: 403 "Insufficient permissions. Requires ADMIN role or higher." (dependencies/auth.py:802-808): a sentence, no id.
  #   signed_out: 401 that stands after the client's one retry with a renewed session (api/SessionRetry.kt): a sentence, no id.
  #   held: 423 {detail: {kind: stopped_by_owner, message, since}}, the owner's stop (middleware/held_allowlist.py:52-81).
  #   throttled: 429 {error: rate_limit_exceeded, retry_after} (middleware/rate_limiter.py:300-322); `error` is the id.
  #   not_here: a bare 404: no AI assistant is behind the node, so no fallback is mounted (src/compose.rs:1619-1627).
  # No answer, a 5xx (the AI assistant's 500 and 503, the node's 502) or a body that cannot be read is `failed`.
  runtime:
    via: {verb: POST, path: "/v1/system/runtime/{action}"}
    of: []
    carries:
      answer: {type: enum, values: [running, paused, forbidden, signed_out, held, throttled, not_here], served_by: agent}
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
  # step will do (`answers`: dispatch when its step_point is finalize_action and it names the action, unseen when it
  # says neither, else thinking).
  # A step known to stop short of PERFORM_ACTION is thinking, taken back by nothing and harming nothing: one press.
  step:
    via: {verb: POST, path: /v1/system/runtime/step}
    sends: []
    row: null
    confirm: false
    answers: [thinking, dispatch, unseen]
  # The same request, when the step will (dispatch) or may (unknown) reach PERFORM_ACTION: the AI assistant dispatches
  # the action it selected, which may speak or call a tool outside the app, and nothing takes that back. So it has no
  # way back and is confirmed (L6; the client lead's ruling of 2026-12-21, section 7, question 2).
  step_dispatch:
    via: {verb: POST, path: /v1/system/runtime/step}
    sends: []
    row: null
    way_back: none
    confirm: true
    answers: [thinking, dispatch, unseen]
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
      refused:          "runtime = ok and runtime.answer in [forbidden, held, throttled]"
      lapsed:           "runtime = ok and runtime.answer = signed_out"
      not_on_this_node: "runtime = ok and runtime.answer = not_here"
  # Why it would not say: this sign-in may not see or change the runtime (a 403).
  - {id: forbidden, primitive: FieldRow, of: runtime, present: "runtime = ok and runtime.answer = forbidden"}
  # Why it would not say: the owner's stop stands (a 423).
  - {id: held, primitive: FieldRow, of: runtime, present: "runtime = ok and runtime.answer = held"}
  # Running or paused, as the AI assistant said it.
  - {id: processor_state, primitive: Chip, of: runtime, present: answered}
  # Its cognitive state (WORK, DREAM, ...), as the read sent it.
  - {id: cognitive_state, primitive: FieldRow, of: runtime, present: answered}
  # How many items wait in its queue.
  - {id: queue_depth, primitive: Metric, of: runtime, present: answered, shown: answered}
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
    was: {fact_1: runtime_step_sheet_fact_1, fact_2: runtime_step_sheet_fact_2, fact_3: runtime_step_sheet_fact_3, note: runtime_step_sheet_note, confirm: btn_runtime_step_sheet_confirm, cancel: btn_runtime_step_sheet_cancel}
    confirm:
      - issue: step_dispatch
        on_ok:
          thinking: [{set: {stepped: true, next_step: thinking}}]
          dispatch: [{set: {stepped: true, next_step: dispatch}}]
          unseen:   [{set: {stepped: true, next_step: unknown}}]
        on_refused: [{set: {act_note: step_declined}}, {ask: runtime}]
        on_fail:    [{set: {act_note: unconfirmed, stepped: false, next_step: unknown}}, {ask: runtime}]
```

```yaml csd:acts
acts:
  # Not a press: the screen asks when it opens (CIRISApp.kt, Screen.Runtime -> startPolling, which reads at once).
  - {id: entry, present: "runtime = idle", effect: [{ask: runtime}]}
  # Not a press either: the read again every 2 s while the screen is drawn (RuntimeViewModel.startPolling).
  - {id: poll, present: "runtime in [ok, failed]", effect: [{ask: runtime}]}
  # The top bar's refresh. Off while a read is out, and says why.
  - {id: refresh, enabled: "runtime != pending", reason: mobile.state_loading, slots: [reason], effect: [{set: {act_note: none}}, {ask: runtime}]}
  # The way out.
  - {id: back, effect: [{leave: true}]}
  # Pause, while the AI assistant says it is running. One press.
  - id: pause
    present: running_now
    effect:
      - {set: {act_note: none}}
      - issue: pause
        on_ok:      [{ask: runtime}]
        on_refused: [{set: {act_note: pause_declined}}, {ask: runtime}]
        on_fail:    [{set: {act_note: unconfirmed}}, {ask: runtime}]
  # Resume, while it says it is paused. One press.
  - id: resume
    present: paused_now
    effect:
      - {set: {act_note: none}}
      - issue: resume
        on_ok:      [{set: {stepped: false, next_step: unknown}}, {ask: runtime}]
        on_refused: [{set: {act_note: resume_declined}}, {ask: runtime}]
        on_fail:    [{set: {act_note: unconfirmed, stepped: false, next_step: unknown}}, {ask: runtime}]
  # One step, while it says it is paused and the next step is known not to perform an action. One press.
  - id: step
    present: "paused_now and next_step = thinking"
    effect:
      - {set: {act_note: none}}
      - issue: step
        on_ok:
          thinking: [{set: {stepped: true, next_step: thinking}}]
          dispatch: [{set: {stepped: true, next_step: dispatch}}]
          unseen:   [{set: {stepped: true, next_step: unknown}}]
        on_refused: [{set: {act_note: step_declined}}, {ask: runtime}]
        on_fail:    [{set: {act_note: unconfirmed, stepped: false, next_step: unknown}}, {ask: runtime}]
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
state as read, and draws where the step stopped. After a Resume or a step that got
no answer nobody knows where the AI assistant stands, so the step lines end, and
what the next step will do is unknown again. A Resume that was done ends them too,
even when the next read finds the AI assistant paused: it ran on in between.
Otherwise the step lines last while the
AI assistant is still read as paused; any answer that is not `paused`, a resume
from another screen or device included, ends them (`stepped`'s `lives_while`).
Refresh clears the line about the last press.

**What the model leaves out** (`CSD5.md` §6, and these):

* *Time.* The 2 s between two reads (`RuntimeViewModel`, `POLL_INTERVAL_MS`)
  and how long a step takes.
* *A press in flight.* The model's writes answer in one step. The Kotlin draws
  the block as `loading` while a press is out, with "Working…" under the
  spinner (`RuntimeData.pressing`): a press may be changing what was read, so
  nothing of the last answer stands beside it, no control is there to be pressed
  twice, and none is ever drawn turned off. A press that is still out when the
  page is left is not sent again. Its outcome is not the next visit's, and the
  state is read again once it is back.
* *The words.* What each line says: the AI assistant's sentence in a declined
  line, the cognitive state's word (v3.0.13 sends the string `None`, §3, drawn as
  a dash), and
  the instructions under the pipeline.
* *The pipeline card's marks.* Which step point is current and which are done
  comes from the step's answer; the model has the card as one instance.
* *Back inside the shell.* The top bar's arrow (`btn_runtime_back`)
  is drawn only where the screen is the whole window:
  inside the shell `ScreenTopBar` drops a screen's `navigationIcon`
  (`ui/shell/ScreenTopBar.kt`), and the shell's own arrow (`btn_nav_back`,
  CSD-149) leaves. A flow inside the shell leaves with `btn_nav_back`.
* *`entry` and `poll`.* Neither is a press. The tags derived for them,
  `btn_runtime_entry` and `btn_runtime_poll`, exist in no Kotlin and are never
  drawn.

The derived names (`check_csd5.py --tags CSD-024` prints them) are the Kotlin's,
but for the sheet's: its facts, its note and its two buttons keep the names
`ConfirmSheet` gives every sheet (`runtime_step_sheet_fact_1`,
`runtime_step_sheet_note`, `btn_runtime_step_sheet_confirm`,
`btn_runtime_step_sheet_cancel`). `state_runtime_processor__idle` has no body, and
`btn_runtime_back` is drawn outside the shell only. The list of the page scrolls
as `runtime_list`.

### 2.2 Where the code is behind the card

One is open, and it is the model's. An entry here is a place where the Kotlin does
something other than what §2 and §2.1 say, with a pattern that holds while it is
so. `check_csd_code_gaps.py` fails when an entry's pattern stops holding, so
closing a gap means deleting its entry in the same commit.

```yaml csd:code_gaps
- id: poll-keeps-answer
  card: 'the 2 s read is an `ask`, and the model''s `ask` drops the old answer first (CSD/5 L3): as modelled the values go and the block is loading on every timed read'
  code: 'the timed read keeps the last answer drawn while it is out and replaces it when the answer lands. The code is right for a timed read; the model, as this card writes the read with `ask`, cannot say so; registry draft 8 has `reask` for a read that keeps what it holds, and this card is not rewritten to it yet (CSD5 section 6, item 1, as CSD-011 carries it). Build the code''s behaviour, not the flicker'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/RuntimeViewModel.kt
  open_while: 'pace\.pause\(POLL_INTERVAL_MS\)'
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
reads `step_point`, `processing_time_ms` and `selected_action` by hand
(`parseRuntimeStepBody`), looks for the step point and the action in
`step_result` and its `summary` too, takes 0.0 as "not measured", and draws no
token count; a `success: false` is `RuntimeActionDeclined`. 3.0.13 and 3.1.1
send `step_point: null` with every step: the point they look for is not in the
result they are given. So the next step is never known not to act, and each one
is confirmed until an AI assistant says where a step stopped (CIRISAgent#1483).

**The pause outlives a restart.** The owner's pause is a record in the AI
assistant's data directory, read at start before the processor dispatches
anything, and removed only by a resume (`utils/owner_pause.py`).

## 4. Flow (how)

Open More › This AI assistant › Runtime with an AI assistant attached, signed in
as its owner (ADMIN).

```yaml
expect:
  state: populated
  visible: [state_runtime_processor__populated, chip_runtime_processor_state, txt_runtime_cognitive_state, stat_runtime_queue_depth, btn_runtime_pause, btn_runtime_refresh]
  absent: [btn_runtime_resume, btn_runtime_step, btn_runtime_step_ask]
```

Pause. No step was taken yet, so what the next one does isn't known, and it is
asked about.

```yaml
expect:
  visible: [btn_runtime_resume, btn_runtime_step_ask]
  absent: [btn_runtime_pause, btn_runtime_step, txt_runtime_step_point]
```

Press the step.

```yaml
expect:
  visible: [sheet_runtime_step_sheet, runtime_step_sheet_fact_1, runtime_step_sheet_note, btn_runtime_step_sheet_confirm, btn_runtime_step_sheet_cancel]
```

Confirm it.

```yaml
expect:
  visible: [txt_runtime_step_point, txt_runtime_step_time, btn_runtime_resume]
  absent: [sheet_runtime_step_sheet]
```

Resume.

```yaml
expect:
  visible: [btn_runtime_pause]
  absent: [txt_runtime_step_point, txt_runtime_step_time, btn_runtime_step_ask]
```

Signed in below ADMIN.

```yaml
expect:
  visible: [state_runtime_processor__refused, txt_runtime_forbidden]
  absent: [btn_runtime_pause, btn_runtime_resume, btn_runtime_step, btn_runtime_step_ask, chip_runtime_processor_state]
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
2. **The error state — closed.** A failed read is drawn as one
   (`ReadFailureBlock`), a no with its own line, and neither leaves anything of
   an earlier answer standing (§2.1).
3. **Tags — closed.** The model derives a tag for every value and state, and the
   Kotlin draws them (§2.1).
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
(§2.1). Tests: `client/shared/src/desktopTest/.../viewmodels/RuntimeWireTest.kt`
(the read, the presses and a visit on a socket),
`.../ui/screens/RuntimeScreenDrawnTest.kt` (what each state draws, and the sheet),
`.../viewmodels/RuntimeGroupReviewTest.kt`.

**Closed**
- *Step reads its own shape.* `POST /v1/system/runtime/step`
  (`system_extensions.py:290`, ADMIN) answers a `SingleStepResponse`
  (`step_point`, `processing_time_ms`, `tokens_used`), not a
  `RuntimeControlResponse`; `parseRuntimeStepBody` (`api/RuntimeWire.kt`) reads
  it.
- *A declined act is not reported as done.* A 200 with `success: false` is
  `RuntimeActionDeclined`, never "Runtime paused", and the page says so with the
  AI assistant's reason.
- *A control is drawn where an answer says it applies.* Before the first answer,
  under a no and after a failure there is none.

**Open questions** (each stays open until the one named decides):

1. *A stream?* This screen reads the state every two seconds and draws no stream
   line. Whether Runtime should open the reasoning stream as Interact does is a
   design call. Decides: the client lead.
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
   is CIRISAgent#1483.
3. *A declined step's sentence.* **Closed**: "The AI assistant didn't take the
   step: {reason}" (`mobile.runtime_step_refused`).
4. *The state read on a POST route* (§6, item 4). Decides: CIRISAgent
   (CIRISAgent#1209).
5. *`trace:complete:v1` from a stepped round* (§6, item 5). Decides:
   CIRISAgent, and CIRISConstitution for the trace's shape.

**Stage:** building → building. Every route is confirmed in source and the model
is gated (§2.1); the flow is unwritten, nothing was run against a node, and the
tags in §4 are the ones the page draws (§2.1).
