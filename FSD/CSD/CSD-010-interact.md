# CSD-010 — Interact (the agent conversation, in Just me › Chats)

**CSD**: CSD-010 · **Standard**: CSD/3 (`CSD.md`), CSD/5 draft (`CSD5.md`, §2.2, not adopted) · **Origin**: the Locked Spec, wave 1
**Flow**: unwritten — the tags below are the contract the flow will drive

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person talks to the agent they run, sees what it did and why, and can stop
it — and when there is no agent the circle says so instead of saying nothing
happened.** This is the one card in Just me › Chats, and Just me is the right
circle for an unarguable reason: the exchange is between the person and a key
they own, so nobody else is a party to it. Serves **Fidelity** (CC 3.1.5.2 —
"Be Honest"): the transcript, the reasoning timeline and the hallucination
banner are the same commitment at three grains, and the screen is where CC
3.1.5's `trace:*` is either delivered to the person or quietly not.

The falsifiable claim: **every agent turn on this screen is addressable by tag,
and every one of them can be traced back to the reasoning that produced it or
says it cannot be.** `msg_agent_0` exists so that the product's core feature
is something automation can assert.

## 2. Surface (what)

```yaml csd:surface
surface: interact
screen: Interact
```

`nav_map` derives `circle_agent -> tab_chats`: Interact is the only card the
Chats tab holds in Just me, so the shell shows it directly and the chain ends on
the tab (`CirclesNav.kt:87`, `Placement(NavSurface.Interact, Tab.CHATS,
setOf(AGENT), agentOnly = true)`).

```yaml csd:shows
registry_sha256: 5f8ff71fd1415c88179b73a8b7d9a047613b22cb81f609909ca9ab9ccc2a8d69
fields:
  - ceg: x_private:agent_reply_text
    use: display-only
    type: string
    example: "I can help with that — here is what I found."
    renders: "an agent bubble in the transcript, oldest first"
    tag: msg_agent_0
  - ceg: x_private:user_message_text
    use: emit
    type: string
    example: "what did you decide about the ticket?"
    renders: "the person's own bubble, echoed back from the same list the agent's reply lands in"
    tag: msg_user_0
  - ceg: trace:{form}:{version}
    bind: {form: complete, version: v1}
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "the reasoning timeline: one row per pipeline step (thought_start ❓, snapshot_and_context ▶, dma_results ≈, conscience_result ◎, action_result ⚠)"
    tag: "proposed:interact_timeline_row"
    blocked_by: [CIRISAgent#1210, CIRISConstitution#106]
  - ceg: dma:pdma:*
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "the ≈ row in the timeline — the four DMA verdicts on this turn"
    tag: "proposed:interact_timeline_dma"
    blocked_by: CIRISAgent#1210
  - ceg: conscience:coherence
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "the ◎ row — a conscience faculty's verdict on the drafted action"
    tag: "proposed:interact_timeline_conscience"
    blocked_by: CIRISAgent#1210
  - ceg: session:{kind}
    bind: {kind: claim}
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "WHICH OF MY DEVICES IS HANDLING THIS — not shown today. The node switcher names a node; it does not say this occurrence holds the exchange."
    tag: "proposed:interact_session_holder"
    blocked_by: CIRISAgent#1210
  - ceg: x_private:cognitive_state
    use: display-only
    type: "enum[WORK,DREAM,PLAY,SOLITUDE,WAKEUP,SHUTDOWN]"
    example: "WORK"
    renders: "the state signet in the bar — tap opens Cognitive Sessions (CSD-011)"
    tag: btn_agent_state
  - ceg: x_private:pending_deferrals
    use: display-only
    type: int
    example: 2
    renders: "a banner: human review requests waiting; tapping goes to Someone I trust"
    tag: "proposed:interact_pending_deferrals"
  - ceg: capacity:composite
    use: display-only
    type: float
    example: 0.68
    renders: "the cell visualization's health reading, drawn behind the transcript"
    tag: "proposed:interact_cellviz"
```

**The transcript tags are real and exhaustive by construction.**
`transcriptRole` (`ChatTranscriptTags.kt:14`) is a `when` with no `else`, so a
sixth `MessageType` is a compile error rather than an untagged row. The scheme
is `msg_<role>_<n>` counted per role from the oldest (`ChatTranscriptTags.kt:71`),
which is why `msg_agent_0` stays addressable however many ACTION rows the agent
interleaved ahead of it.

**Everything under `trace:*`, `dma:*` and `conscience:*` is `unconfirmed`, and
that is the honest reading of the wire.** The timeline is drawn from the SSE
symbol stream at `/v1/system/runtime/reasoning-stream`
(`ReasoningStreamClient.kt:77`), which emits an event *name* and a symbol — it
is not a `trace:complete:v1` envelope and carries no `trace_id`,
`agent_id_hash`, or producer signature. So the screen shows that reasoning
happened, in order; it does not show the attested artifact CC 3.1.5 names. A
person cannot verify from this screen that the timeline they are reading is the
trace that was signed.

**`capacity:composite` is display-only and must stay that way.** CC 3.4.5's
composition-context rule forbids placing a `scores` row whose `subject_key_ids`
include a party into any automated loop that selects that party's next action.
Drawing the composite behind the transcript is a read by the *person*; feeding
it back into the agent's context would be the violation. The client reads it at
`InteractViewModel.kt:616` and renders it into `cellVizState` only.

```yaml csd:states
populated: {tag: interact_transcript, renders: "the list of bubbles; the AI-hallucination banner sits above it permanently"}
empty:     {tag: "proposed:interact_empty", renders: "the first-run panel — EmptyStateView (InteractScreen.kt:1689) carries NO tag today, so an empty transcript is invisible to /tree"}
loading:   {tag: "proposed:interact_thinking", renders: "the processing indicator; NOT the empty panel"}
error:     {tag: msg_error_0, renders: "a red centred row IN the transcript — MessageType.ERROR routes through the same tag scheme, so the failure is a row the gate can name"}
```

`error` and `empty` cannot look alike here for a structural reason rather than a
cosmetic one: an error is a transcript row (`ErrorMessage`,
`InteractScreen.kt:2079`) and the empty state is the absence of the transcript.
The defect is on the other side — **the empty panel has no tag at all**, so
"the agent has never spoken to me" and "the transcript failed to compose" are
the same observation to the gate.

### 2.1 The agent is busy (SHED)

While a resource is at CRITICAL pressure the agent closes admission:
`POST /v1/agent/interact` (and `/message`) answer `503`, `Retry-After: 30`, and
`{"detail": {"error": "resource_shed", "reason": "RESOURCE_SHED", "resources":
[...], "retry_after_seconds": 30}}` (`routes/agent.py` `_raise_if_shed`,
v2.16.2-stable). It is runtime self-protection, not an agent decision, so it is
never rendered with DEFER or REJECT wording.

**Resending cannot duplicate.** The refusal happens in
`base_observer.handle_incoming_message` *before credit is charged and before
any task exists* (`base_observer.py:957-966`), so a shed message was not
admitted. The client therefore waits out `Retry-After` (delta-seconds or an
HTTP-date) and sends the SAME request again — `AgentShed.sendWithShedRetry`,
bounded at 3 sends and 120 s of waiting, every wait at least 1 s. A
`Retry-After` past the budget gives up at once rather than waiting. Any other
503 (handler missing, credit provider down) stays an error.

```yaml
busy:     {tag: chat_shed_notice, renders: "'The agent is busy — retrying in Ns' (mobile.interact_shed_retrying), counting down from Retry-After; the user's bubble stays, no error row"}
gave_up:  {tag: chat_shed_notice, renders: "'The agent is still busy, so your message was not sent…' (mobile.interact_shed_gave_up) with chat_shed_retry and chat_shed_dismiss; the unsent bubble is withdrawn and the text and attachments are back in input_message"}
```

`InteractShedTest` drives both against a real socket; `AgentShedWireTest`
proves the wait honours `Retry-After` in both forms and that a non-SHED 503 is
not resent.

### 2.2 The screen as a function of its inputs (CSD/5, DRAFT)

**These blocks are a draft, fenced `yaml csd5-draft:*` so the CSD/5 gate does
not adopt them.** Three things stand in the way, none of them in the blocks'
laws:

1. **The gate invents seven tags here.** `check_csd5.py` reads every
   `tagPrefix = "…"` as a ConfirmSheet and expands it to `sheet_<p>`,
   `<p>_fact_1..3`, `<p>_note`, `btn_<p>_confirm` and `btn_<p>_cancel`.
   `InteractScreen.kt` passes `tagPrefix = "interact_attachment"` to
   `AttachmentRefusalNotice`, which is a notice, not a sheet, and draws
   `interact_attachment_too_large`, `_unsupported_type` and `_too_many`
   (`PickTooLargeNotice.kt`). Adopting the card would mean accounting for seven
   tags that do not exist. The gate's tagPrefix rule should be limited to
   `ConfirmSheet(…, tagPrefix = …)` calls.
2. **The gate does not read `testableWithHandler(…)`**, so `input_message` and
   `btn_interact_debug_toggle` are invisible to it and cannot be named under
   `was:` (the composer's Field is recorded here in prose: its old tag is
   `input_message`).
3. **There is no 0.6 agent to check it against**: Interact on 0.6 is
   **0.6: pending (CIRISAgent)** (§2.3).
4. **The runtime note is not a StateBlock yet.** The model draws the runtime
   read as a block that is always present and is `error` when the read fails
   (L3). The code draws `state_interact_runtime` only while there is a sentence
   to say (paused, cannot be read, or a refusal), and after a read that fails
   for any reason but a 403 it keeps the last state it had, on purpose (§2.3:
   a brake must not vanish because one request timed out). Whether CSD/5 gets
   a way to say "the last answer stands" or the screen draws the failed read
   is open. Who decides: CIRISClient (Eric), before this card adopts.

The model below was explored on a copy with the fences renamed; §5 has the count.
Sending to the agent puts no row on a node: `POST /v1/agent/interact` is the
agent's own channel, so the write is `row: null` and takes one step. The
stop is a pause; it and the resume are `row: null` as well, and each takes one
step by Eric's ruling (§2.3). The status bar's instruments (credits, wallet, trust shield, node
switcher, the cell visualisation) are other cards' reads (§3, second table) and
are not followed, except the billing sign-in banner, whose tag carries this
screen's surface id.

```yaml csd5-draft:inputs
local:
  input:         {type: text}
  attached:      {type: bool}
  timeline_open: {type: bool}
  debug:         {type: bool}
  # The SHED notice after the bounded retries (AgentShed.sendWithShedRetry): the text and files are back in the composer.
  shed:          {type: enum, values: [none, gave_up]}
  # A send that never arrived, drawn as an ERROR row in the transcript (MessageType.ERROR, msg_error_<n>).
  send_failed:   {type: bool}
  # A pause or resume the agent declined, drawn with the agent's own reason (RuntimeRefusal).
  runtime_refused: {type: enum, values: [none, pause, resume]}
reads:
  history:
    of: []
    carries:
      # GET /v1/agent/history (routes/agent.py:981) names at least one message.
      any: {type: bool}
  credits:
    of: []
    carries:
      # GET /v1/api/billing/credits says the billing credential needs a fresh sign-in (BillingCredentialBanner).
      signin: {type: bool}
  runtime:
    of: []
    carries:
      # POST /v1/system/runtime/state says `processor_state: paused`. Anything else reads as running (RuntimeHold.of).
      paused:    {type: bool}
      # The read answered 403: this sign-in may not read or change the runtime (RuntimeHold.UNREADABLE).
      forbidden: {type: bool}
    where:
      - "not runtime.forbidden or not runtime.paused"
writes:
  # The agent's own channel, not a CEG row: no row, one step.
  send:           {sends: [input, attached], row: null, confirm: false}
  # POST /v1/system/runtime/pause and /resume (§2.3). Neither writes a row. One step each (Eric, 2026-12-02).
  pause:          {sends: [], row: null, confirm: false}
  resume:         {sends: [], row: null, confirm: false}
defs:
  populated: "history = ok and history.any"
  runtime_paused: "runtime = ok and runtime.paused"
  runtime_closed: "runtime = ok and runtime.forbidden"
```

```yaml csd5-draft:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/InteractScreen.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/AgentShedNotice.kt
instances:
  - id: history
    primitive: StateBlock
    of: history
    states:
      idle:      "history = idle"
      loading:   "history = pending"
      error:     "history = failed"
      empty:     "history = ok and not history.any"
      populated: populated
    was: {populated: interact_transcript}
  - {id: row, primitive: Transcript, of: history, per: message, present: populated}
  - {id: error_row, primitive: Transcript, per: message, present: send_failed}
  - {id: input, primitive: Field, var: input}
  - {id: attached, primitive: FieldRow, present: attached}
  - {id: attachment_policy, primitive: FieldRow, was: interact_attachment_policy}
  - {id: shed, primitive: FieldRow, present: "shed = gave_up", was: chat_shed_notice}
  - {id: timeline, primitive: CardShell, present: timeline_open}
  # The agent's runtime (§2.3). `refused` is the cannot-read state: a 403.
  - id: runtime
    primitive: StateBlock
    of: runtime
    states:
      idle:      "runtime = idle"
      loading:   "runtime = pending"
      error:     "runtime = failed"
      refused:   runtime_closed
      populated: "runtime = ok and not runtime.forbidden"
  # The agent's reason for a pause or resume it declined. The code draws it in the runtime note's own tag.
  - {id: runtime_refusal, primitive: FieldRow, present: "runtime_refused != none", was: state_interact_runtime}
```

```yaml csd5-draft:acts
acts:
  # The view model's poll (3 s; POLL_INTERVAL_MS). Not a press: it draws no control.
  - {id: poll, effect: [{ask: history}, {ask: credits}]}
  - id: send
    enabled: "input != blank or attached"
    reason: null
    shows: [attached]
    effect:
      - issue: send
        on_ok: [{set: {input: blank, attached: false, shed: none, send_failed: false}}, {ask: history}]
        on_refused: [{set: {shed: gave_up}}]
        on_fail: [{set: {send_failed: true}}]
    was: btn_send
  - id: shed_retry
    present: "shed = gave_up"
    shows: [attached]
    effect:
      - issue: send
        on_ok: [{set: {input: blank, attached: false, shed: none, send_failed: false}}, {ask: history}]
        on_refused: [{set: {shed: gave_up}}]
        on_fail: [{set: {send_failed: true}}]
    was: chat_shed_retry
  - {id: shed_dismiss, present: "shed = gave_up", effect: [{set: {shed: none}}], was: chat_shed_dismiss}
  - {id: attach, effect: [{set: {attached: true}}], was: btn_attach}
  - {id: remove_attachment, present: attached, effect: [{set: {attached: false}}]}
  - {id: toggle_timeline, effect: [{toggle: timeline_open}], was: btn_toggle_timeline}
  - {id: clear_timeline, present: timeline_open, effect: [{set: {timeline_open: false}}], was: btn_clear_timeline}
  - {id: debug_toggle, effect: [{toggle: debug}]}
  - {id: agent_state, effect: [{leave: true}], was: btn_agent_state}
  - {id: refresh_billing_signin, present: "credits = ok and credits.signin", effect: [{ask: credits}]}
  # The runtime read is asked when the screen connects and after each press. Not a press: it draws no control.
  - {id: runtime_read, effect: [{ask: runtime}]}
  # The stop. It pauses; the tag keeps its old name so existing flows still find the brake.
  - id: pause
    present: "not runtime_paused and not runtime_closed"
    effect:
      - {set: {runtime_refused: none}}
      - issue: pause
        on_ok: [{ask: runtime}]
        on_refused: [{set: {runtime_refused: pause}}, {ask: runtime}]
        on_fail: [{set: {runtime_refused: pause}}, {ask: runtime}]
    was: btn_emergency_stop
  - id: resume
    present: runtime_paused
    effect:
      - {set: {runtime_refused: none}}
      - issue: resume
        on_ok: [{ask: runtime}]
        on_refused: [{set: {runtime_refused: resume}}, {ask: runtime}]
        on_fail: [{set: {runtime_refused: resume}}, {ask: runtime}]
```

### 2.3 On a 0.6 node (edition 2), and Notes

A 0.6 node says `"edition": 2` on `GET /v1/federation/conformance`
(`NodeEdition`). Measured 2026-12-02:

* **Agent 2.24 does not boot on a 0.6 node**: an import fails, and then its
  database does not initialise. So no agent route on this card has a 0.6 shape.
  Every row of §3 that is the agent's is **0.6: pending (CIRISAgent)**, and no
  0.6 agent route is written here.
* **Open question (Eric decides):** shim agent 2.24 to boot on a 0.6 node, or
  wait for agent 3.0 and leave Just me › Chats without the agent on 0.6 until
  then. Until it is decided, a 0.6 node with no agent shows this circle's Chats
  as a node install does: `nav.empty.chats`, not a broken conversation.
* **Notes ("Just me") on 0.6.** Notes is CSD-008's surface; it is listed here
  because it shares Just me › Chats with this card. `GET /v1/notes` answers
  `{self_rooms, notes}`, each note in the chat message shape, and the first
  `POST /v1/notes` founds the self room. The client reads 0.5's
  `{room, notes: [{attestation_id, asserted_at, author_key_id, body?, state}]}`
  (`NoteListing`, `Drive.kt`) and, as of 2026-12-02, 0.6's shape too: an answer
  that has `self_rooms` is decoded as `V62Notes` and mapped onto the same
  listing, the first self room as the room (`CIRISApiClient.readNotes`,
  `DriveV62.kt`). Read from source; drawing it is CSD-008's.
* **The stop is one step, with no ConfirmSheet** (Eric, 2026-12-02, first
  relayed by CIRISConstitution: "no, don't wait for confirmation, stop is always
  easy since it is reversible"; Eric confirmed it directly the same day). It is CC 4.5.13's general form: a stop narrows
  and has a way back, so it is never confirmed. What is stopped is drawn at the
  press (L12). CC 4.5.13 asks that the way back exists, not that this surface
  offers it (CIRISConstitution, 2026-12-02): the agent is started again from the
  launcher, and the screen owes the person that sentence with the stop, so
  nobody presses a brake they do not know how to release. This does not reach the
  accord's halt, which is another row and keeps its cell. CC's table has no row
  for an agent runtime shutdown (it is not a CEG row), so L6 does not decide it;
  the card's `confirm: false` is this ruling's. It is one tap, and since
  2026-12-02 it calls `POST /v1/system/runtime/pause` (below).
* **The stop is a pause, not a shutdown** (Eric, 2026-12-02, first relayed by
  CIRISConstitution: "ask agent to make it reversible, should be a halt not
  shutdown, so pause the runtime, that is a feature"; Eric confirmed it
  directly the same day, and the code moved then). The routes exist in
  CIRISAgent v2.24.3-stable (the Agent's account, relayed by CC; not run here),
  owner or ADMIN only:

  | Press | Route | Answers |
  |---|---|---|
  | pause | `POST /v1/system/runtime/pause` `{reason?}` | `processor_state: paused`, `queue_depth`, and what was stopped: `current_step`, `current_step_schema`, `pipeline_state`. Paused already: `success: false`, "Already paused" |
  | resume | `POST /v1/system/runtime/resume` `{reason?}` | `processor_state: active`. Not paused: `success: false`, "Not paused". **Refused with `success: false` while an accord halt stands** |
  | read | `POST /v1/system/runtime/state` | `processor_state: paused \| active \| unknown`, `cognitive_state`. The screen draws from this read: the `cognitive_state` in the pause and resume answers is often "UNKNOWN" |

  Neither press writes a row (an in-memory event and a log line), so both are
  `row: null` and take one step, each drawing what it acts on (L12): pause shows
  the step the agent is held at (not drawn yet: the gap `pause-step-not-drawn`),
  and resume is present only while paused.
  What a pause does: the processor stops at the next pipeline step boundary and
  holds each thought there; a model call already sent completes and its result
  is held; nothing new is dispatched. A message sent while paused is accepted
  and queued (`POST /v1/agent/interact` answers outcome "paused"), and is
  processed after resume. The API stays up.

  **What the screen must not claim (the Agent's two gaps, as they are today):**
  a pause is in memory, so a restart or a crash of the agent comes back
  UNPAUSED and working. The screen says the agent is paused and that restarting
  it resumes it; it never says the agent stays paused until the person resumes
  it. And there is no durable record of who paused and when, so the screen shows
  none. Making the pause survive a restart is with Eric and CIRISAgent.

  **The accord halt is a second read** (CIRISAgent, 2026-12-02):
  `GET /v1/agent/status` (OBSERVER) carries `accord_halt {halted, reading,
  invocation_id, lapses_at, ...}`. The screen keys on `halted`. The four states:

  | State | Reads | Drawn |
  |---|---|---|
  | running | `halted: false`, `processor_state: active` | pause |
  | paused by the owner | `halted: false`, `processor_state: paused` | resume, and the step it is held at |
  | held by an accord halt | `halted: true`, whatever `processor_state` says | no resume; the `invocation_id` and `lapses_at` where present |
  | cannot be read | `halted: false`, and `/runtime/state` answers 403 | neither press; a sentence that this sign-in cannot see or change whether the agent is paused. Only a 403 gives this state. A read that fails any other way leaves the last state standing, because a brake must not vanish because one request timed out |

  The owner a default install's setup creates is SYSTEM_ADMIN, which passes
  ADMIN; any other sign-in may be OBSERVER, and for it the three runtime routes
  answer 403 (CIRISAgent, 2026-12-02; an owner arriving by Google or Apple on a
  fresh phone was not traced). The halt read is OBSERVER, so the held state
  stays readable for everyone.

  `reading: in_effect` is a halt the node reports. `not_halted` and `lapsed` are
  not halted. Any other `reading` means the agent could not read the latch; it
  then reads as halted (fail closed), and the screen says the agent cannot read
  the halt state, not that a halt was invoked. A halt can arrive over a pause:
  it is drawn as held, and the owner's pause still stands when the halt ends.
  Under a halt `POST /v1/agent/interact` answers 423
  `accord_halt_in_effect:<id>`. A single combined read does not exist; the Agent
  offered one, and whether to ask for it is Eric's.

  **What the code does (2026-12-02; Eric confirmed both rulings directly).**
  The stop on this screen pauses. `InteractViewModel` reads
  `POST /v1/system/runtime/state` when the screen connects and after each
  press (`refreshRuntimeHold`), and holds one of three values
  (`RuntimeHold`): `RUNNING`, `PAUSED` (`processor_state` is `paused`; any
  other word reads as running) and `UNREADABLE` (the read or a press answered
  403).

  | Held | Drawn |
  |---|---|
  | no answer yet, or `RUNNING` | `btn_emergency_stop`, text `mobile.interact_stop`: the pause (`pauseAgent`). The tag keeps its old name so existing flows still find the brake |
  | `PAUSED` | `btn_interact_resume`, text `mobile.runtime_resume` (`resumeAgent`), in place of the stop; and the note `state_interact_runtime` with `mobile.interact_paused_note`: the agent is paused, messages wait until it is resumed, and restarting the agent also resumes it |
  | `UNREADABLE` | neither button; the note with `mobile.interact_runtime_unreadable` |

  A pause or resume the agent declines is drawn in the same note, with the
  agent's own reason: `mobile.interact_pause_refused` or
  `mobile.interact_resume_refused`. It stands until the next press. A read
  that fails without a 403 changes nothing on screen, as the fourth-state row
  above says. The button follows the press's own answer, and the read that
  follows confirms it. Nothing on this screen calls the shutdown any more
  (§3).

  **What the code does not do yet,** each a gap below: it does not read the
  accord halt, so the "held by an accord halt" state is not drawn and a
  resume refused under a halt shows only the agent's refusal text
  (`accord-halt-unread`); and a pause does not draw the step the agent is held
  at (`pause-step-not-drawn`).

  **Not run against an agent.** Agent 2.24 does not boot on a 0.6 node, and
  this was not run against an agent on a 0.5 node either. Only a unit test
  covers it: `RuntimeHoldTest` (only `paused` reads as paused; only a 403
  hides the brake). The routes and their answers above are the Agent's
  account, read from source.

```yaml csd:code_gaps
- id: accord-halt-unread
  card: 'the screen reads accord_halt on GET /v1/agent/status and keys on halted: a halt is drawn as held by an accord halt, with no resume, and with the invocation_id and lapses_at where present'
  code: 'InteractViewModel reads only POST /v1/system/runtime/state, so a halt is not drawn; a resume the agent refuses under a halt shows the agent''s refusal text and the Resume button stays'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/InteractViewModel.kt
  open_until: 'accord_halt'
- id: pause-step-not-drawn
  card: 'a pause draws what it acts on: the step the agent is held at (current_step in the pause answer)'
  code: 'runtimeAct keeps only processor_state from the answer; the paused note says nothing of the step'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/InteractViewModel.kt
  open_until: 'currentStep|current_step'
- id: history-failure-drawn-as-empty
  card: 'a history read that failed is error, never the first-run panel (CSD/5 L3)'
  code: 'fetchHistory swallows a non-auth failure, and the screen draws EmptyStateView whenever messages is empty and not loading'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/InteractScreen.kt
  open_while: 'if \(messages\.isEmpty\(\) && !isLoading\)'
- id: empty-panel-untagged
  card: 'the first-run panel is an observable state (interact_empty today; state_interact_history = empty under CSD/5)'
  code: 'EmptyStateView registers no tag'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/InteractScreen.kt
  open_until: 'interact_empty'
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| the diagnostics panel's full logs | `GET /v1/telemetry/logs/download?tail_kib=N` → `application/zip` | CIRISAgent (the AGENT base URL only) | **2.17.0**. Asked by the panel's Download here, where the owner session exists (`InteractViewModel.downloadLogsZip`); saved beside the text bundle. 403 / 404 / a failure fall back to the bundle's 32 KiB tails and the panel says which it gave. The route's own row is CSD-029's |
| send a message | `POST /v1/agent/interact` | CIRISAgent (`routes/agent.py:1186` on v2.16.2-stable) | live — `AgentApi.kt:215`, called at `CIRISApiClient.kt:771`. **A SHED 503 is a named, retryable state** (agent 2.15+): see §2.1 |
| the paperclip's limits — types, per-file bytes and per-message count for images and documents | `GET /v1/agent/attachments/policy` | CIRISAgent (`routes/agent.py:1350`, `api_attachments.py:123`, CIRISAgent#1302) | live (exercised by the release gate's files flow against CIRISAgent 2.16.5) — `CIRISApiClient.getAttachmentPolicy`, read when chat opens (`InteractViewModel.loadAttachmentPolicy`) and driving the picker's types, the re-check before send and the count/size pre-refusal. **An older agent answers a bare 404**: the client's own constants (`AttachmentPolicy.CLIENT_FALLBACK`) apply, logged, and attaching is never blocked. The per-file verdicts come back on `POST /v1/agent/interact` as `attachments[]` (complete AND timeout) and are drawn by refusal id under each chip of the sent message (`msg_user_<n>_attachment_<i>`, `..._note`) |
| the transcript | `GET /v1/agent/history` | CIRISAgent (`routes/agent.py:981`) | live — `AgentApi.kt:113`; `nodeSkip`-guarded at `CIRISApiClient.kt:798`, so a bare node returns an empty list rather than 404ing |
| the reasoning timeline | `GET /v1/system/runtime/reasoning-stream` (SSE) | CIRISAgent (`routes/system_extensions.py:922`) | live, but **not** a `trace:complete:v1` envelope — see §2 |
| the cognitive state | `GET /v1/system/health` | CIRISAgent, merged by the node (`CIRISServer src/health.rs:589`) | live — the one route both hosts answer |
| the stop: pause the agent's runtime | `POST /v1/system/runtime/pause` | CIRISAgent (CSD-024 §3 has the route's row) | called: `InteractViewModel.pauseAgent`, from `btn_emergency_stop`. One step (§2.3). Not run against an agent |
| resume it | `POST /v1/system/runtime/resume` | CIRISAgent (CSD-024 §3) | called: `InteractViewModel.resumeAgent`, from `btn_interact_resume`, drawn only while paused. Not run against an agent |
| is it paused | `POST /v1/system/runtime/state` | CIRISAgent (CSD-024 §3: contracted as a read) | called: `InteractViewModel.refreshRuntimeHold`, when the screen connects and after each press |
| is an accord halt in effect | `GET /v1/agent/status`, member `accord_halt` | CIRISAgent | not called for this: the gap `accord-halt-unread` (§2.3) |
| shut the agent down | `POST /v1/system/shutdown` | CIRISAgent (`routes/system/shutdown.py:41`) | live. No control on this screen calls it since 2026-12-02: `InteractViewModel.shutdown` is still handed to the status bar (`onShutdown`), which draws no button for it. It is the GRACEFUL route, not `POST /emergency/shutdown` (`routes/emergency.py:174`, mounted outside the `/v1` prefix at `app.py:386`) |

| which occurrence holds this exchange | **no route** — `session:claim:v1` is CC 3.1.3.1, owned by CIRISPersist | CIRISPersist | **missing**; blocks `building` for `proposed:interact_session_holder` |
| a signed trace for a turn | **no route** — `/v1/system/runtime/reasoning-stream` carries symbols, not envelopes | CIRISAgent | **missing**; blocks `building` for the three `trace`/`dma`/`conscience` rows |

**Pause and resume are one action with two doors.** The Runtime screen
(CSD-024, `RuntimeViewModel`) calls the same `POST /v1/system/runtime/{action}`
for its own pause and resume. This screen's stop is a second door onto that
action, not a second card for it: the route's contract is CSD-024 §3's, and
this card states only what Interact draws around it (§2.3).
`packaging/csd_routes_baseline.json` records the pair as
`POST /v1/system/runtime/{} :: Interact, Runtime`.

**Reads this screen makes for the instruments it hosts.** Interact is the
shell's landing screen, so its `when` arm reaches the status bar, the cell
visualisation and the post-login bootstrap. Each row below is a READ whose card
is elsewhere; it is cited here because this screen calls it (agent handlers
under `ciris_engine/logic/adapters/api/routes/`, node handlers in CIRISServer
`src/`).

| value | endpoint | owner | state |
|---|---|---|---|
| credits in the status bar (`btn_credits`, CIRIS-proxy installs only); blocks sending when out — the card is CSD-056 | `GET /v1/api/billing/credits` | CIRISAgent `billing.py:643` | called — `InteractViewModel.kt:1196`. A failed read leaves the badge stale or hidden (`isLoaded` keeps its old value, `:1206`); it never shows 0 |
| "recent task completions" when a gratitude mote is tapped — the card is CSD-071 | `GET /v1/audit/entries` | CIRISAgent `audit.py:781` | called — `InteractViewModel.kt:2516`. **Defect:** a failure renders "No recent task completions" (`:2520`) — error as empty |
| memory motes / legacy cylinder nodes — the card is CSD-028 | `GET /v1/memory/timeline` | CIRISAgent `memory.py:488` | called — `graph/CellVisualization.kt:425`, `graph/LiveGraphBackground.kt:303`. No `nodeSkip` guard: a bare node 404s and the motes stay empty |
| a tapped memory mote's type, scope, attributes — the card is CSD-027 | `GET /v1/memory/{id}` | CIRISAgent `memory.py:817` | called — `InteractViewModel.kt:2489`. `createdAt` is filled from `updatedAt` (`CIRISApiClient.kt:11059`) |
| provider + "on the CIRIS proxy?" (decides the credits badge and send-blocking) — the card is CSD-021 | `GET /v1/setup/config` | CIRISAgent `setup/config.py:308` | called — `InteractViewModel.kt:1182` via `getLlmConfig` (`CIRISApiClient.kt:7627`). Not a fallback pair: this supplies provider and URL, the next row supplies the enabled flag; the real fallback is the local `.env` (`InteractViewModel.kt:1215`) |
| CIRIS services enabled? — the card is CSD-021 | `GET /v1/system/llm/ciris-services/status` | CIRISAgent `system/llm_routes.py:1121` | called — `CIRISApiClient.kt:7643` (same `getLlmConfig`). **Defect:** any failure reads as "enabled" (`:10675-10682`) and the proxy test also matches any base URL containing `proxy` (`:7656`) — a BYOK person can be shown a credits badge and blocked |
| the node list in the node-switcher pill (`btn_node_switcher`) — the card is CSD-035 | `GET /v1/setup/owned-nodes` | CIRISServer `auth/bootstrap.rs:1378` (route `:1489`) | called — `NodeSwitcherViewModel.kt:141`, on the NODE URL (correct host). `owner`, `nodes[].key_id`, `nodes[].is_self` match |
| "is this brain still unconfigured?" before promoting a switched node to AGENT — the card is CSD-080 | `GET /v1/setup/status` | CIRISAgent `setup/status.py:45`; node `auth/bootstrap.rs:1488` | called — `NodeSwitcherViewModel.kt:355`. The node answers loopback only, so after switching to a remote node it defaults to "configured" |
| none — dead branch | `GET /v1/setup/verify-status` | CIRISAgent `setup/attestation.py:292` | **never reached**: the branch at `CIRISApiClient.kt:7136-7138` runs only with a Play Integrity token and no caller passes one. Delete the branch; this row goes with it |
| a tapped adapter port's status and counts — the card is CSD-020 | `GET /v1/system/adapters/{id}` | CIRISAgent `system/adapters.py:807` | called — `InteractViewModel.kt:2394`; a failure is `SelectionDetail.Error` (distinct) |
| the adapter ports the cell visualisation draws, loaded by the post-login bootstrap — the card is CSD-020 | `GET /v1/system/adapters` | CIRISAgent `system/adapters.py` | called — `InteractViewModel.kt:693` (`listAdapters`) |
| the LLM bus arc's "n/m providers · req" — the card is CSD-021 | `GET /v1/system/llm/status` | CIRISAgent `system/llm_routes.py:327` | called — `InteractViewModel.kt:2415`; fields match `llm_schemas.py:124-139`; a failure falls back to the bare label |
| provider rows when the LLM arc is tapped — the card is CSD-021 | `GET /v1/system/llm/providers` | CIRISAgent `system/llm_routes.py:399` | called — `InteractViewModel.kt:2416`; fields match `llm_schemas.py:109-114`. **Defect:** a failure shows an empty list |
| the trust shield (`btn_trust_shield`) and the fast poll while attestation is pending — the card is CSD-052 | `GET /v1/system/verify-status` | CIRISServer `health.rs:612` (route `:683`); the agent relays (`auth_proxy.py:157`) | called — `InteractViewModel.kt:1151, 1234`. The node ignores `?refresh=true` |
| a tapped non-LLM bus arc's health and counts — the card is CSD-030 | `GET /v1/telemetry/unified` | CIRISAgent `telemetry.py:1854` | called — `InteractViewModel.kt:2443`. **Defect:** any failure is swallowed into zero counts (`CIRISApiClient.kt:9994`) |
| the pending-deferrals banner count (tap opens Wise Authority) — the card is CSD-041 | `GET /v1/wa/status` | CIRISAgent `wa.py:440` | called — `InteractViewModel.kt:1249`; `pending_deferrals` matches; a failure keeps the previous count |
| the wallet badge (`btn_wallet_badge`) — the card is CSD-057 | `GET /v1/wallet/status` | CIRISAgent `wallet.py:570` | called — `InteractViewModel.kt:705`. A failed read is `WalletBadgeState.NOT_READ` ("wallet not read", amber, the badge's `testable` value names the state; `WalletBadgeStateTest`), never "set up wallet" |
| the fleet-coherence cell signal (composite, fragility, category) — the card is CSD-004 | `GET /v1/my-data/capacity` | CIRISAgent `my_data.py` (`_compute_local_capacity`) | called — `InteractViewModel.kt:630` (`refreshCapacity`, agent-only, skipped in node mode) |
| report a message (`btn_moderation_*` → `sheet_moderation_proposal`) — the card is CSD-065 | `POST /v1/safety/reports` | **no handler on either host** | called — `ModerationViewModel.kt:96` → `CIRISApiClient.kt:1778`, and it fails every time: the agent forwards the unknown path to the node, which 404s. `blocked_by: CIRISServer#665`. Two more defects for CSD-065: the body puts a chat MESSAGE id into `target_key_id` (`InteractScreen.kt:1924` → `CIRISApiClient.kt:1784`), and the adult-only gate is not enforced (`ModerationViewModel.kt:55`) |

**Wrong-host risk, stated once.** Every route above is the AGENT's. The client
addresses the brain on `:8080` and the node on `:4243` and never conflates them
(`CIRISApp.kt:338-347`). On a run-without-AI install `syncBackendFromEnv`
re-points the agent client at the node, and `/v1/agent/*` does not exist there —
which is exactly why `getMessages` is `nodeSkip`-guarded and `sendMessage` is
not reachable, because the card is `agentOnly`.

## 4. Flow (how)

Sign in on an agent; land on `Interact`.

```yaml
expect:
  state: populated
  visible: [interact_transcript, input_message, btn_send, btn_agent_state]
```

Type into `input_message`, click `btn_send`, wait for the reply.

```yaml
expect:
  count: {of: "msg_user_*", min: 1}
  count: {of: "msg_agent_*", min: 1}
```

Open the reasoning timeline: click `btn_toggle_timeline`.

```yaml
expect:
  visible: [btn_clear_timeline]
```

On a node install the card is not listed at all: Just me › Chats renders
`nav.empty.chats`.

```yaml
expect:
  state: empty
  absent: [nav_epistemic_interact]
```

## 5. QA plan

**The CSD/5 draft (§2.2), explored on a copy with its fences renamed
(2026-12-02, with the pause, the resume and the runtime read in it).**
`check_csd5.py` reaches **21,504 states** and finds no law broken
in any of them. It fails only on what keeps the draft a draft: the seven tags
the gate invents from `tagPrefix = "interact_attachment"`
(`sheet_interact_attachment`, `interact_attachment_fact_1..3`,
`interact_attachment_note`, `btn_interact_attachment_confirm`, `_cancel`), and
the ratchet, because `send` can be disabled and draws no reason (no key exists
yet). No TLA+ module is committed for a draft. Read from source, not observed on
a node: the whole model; nothing of it can be observed on 0.6 until an agent
boots there (§2.3).

**Platforms.** All five. Interact is what CIRISAgent's five-platform gate leans
on, and `msg_agent_0` is the assertion it was missing.

**Not tested here.** The reasoning stream's ordering under reconnect (SSE resume
is not specified); the cell visualization's rendering (a canvas, not a tag
tree); the stop, its resume and the runtime note, which no flow drives and
which were not run against an agent (§2.3). `RuntimeHoldTest` is the only
test.

**On a phone the composer owns the bottom edge.** Below
the 900 dp rail the shell hides its circle bar (`shell_bottom_bar`) on this
screen — `screenHostsComposer` in `CIRISApp.kt` names Interact and a user/pair
chat — and keeps the top bar and the one back. The screen's own content pads by
the soft keyboard (`composerImePadding`, `ui/shell/ComposerInsets.kt`), not the
whole app, and the transcript scrolls to its newest message when the keyboard
opens. At rail width nothing changes. Pinned headless at 360 x 640 dp with a
300 dp keyboard: `ChatComposerOnPhoneTest`. **Not verified on a device:** iOS
is not built on Linux, and Compose iOS's default
`OnFocusBehavior.FocusableAboveKeyboard` pans the view only when the focused
field would still be covered; with the inset applied it should not be.

**Stated limit.** This screen does not show a verifiable trace. It shows that
reasoning occurred and in what order. Until a route carries `trace:complete:v1`
the honest sentence is that one, and the CSD says so rather than letting the
timeline imply attestation.
