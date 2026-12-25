# CSD-010 — Interact (the agent conversation, in Just me › Chats)

**CSD**: CSD-010 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.2) · **Origin**: the Locked Spec, wave 1
**Reads with**: CSD-145 (the owner's stop and what Interact draws while it stands), CSD-146 (the notice), CSD-024 (Runtime: the other door onto pause and resume), CSD-067 and CSD-003 (the accord halt)
**Flow**: unwritten — the tags below are the contract the flow will drive

```yaml csd:stage
stage: building
day_one: true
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

`nav_map` derives `destination_chats -> btn_community_chats_open_agent`: the
AI assistant's conversation is a row of the Chats list, drawn only where an AI
assistant is attached (CSD-110 §2.0; CSD-149 §2.7, §2.11). The bar and the rail
also draw its own item, `destination_assistant` (CSD-149 §2.2), which opens it.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:agent_reply_text
    use: display-only
    type: string
    example: "I can help with that — here is what I found."
    renders: "an agent bubble in the transcript, oldest first, with its time by this device's clock, and its date where that is another day"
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
    renders: "the reasoning timeline: one row per pipeline step, with its time to the second and named as the emoji legend names it (thought_start ❓, snapshot_and_context ▶, dma_results ≈, conscience_result ◎, action_result ⚠)"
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
    renders: "the cognitive-state word in the status bar — tap opens Cognitive Sessions (CSD-011). `btn_agent_state` is a different control: the processing-state icon beside the composer, which opens the emoji legend"
    tag: btn_interact_open_sessions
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
empty:     {tag: state_interact_history__empty, renders: "the first-run panel (EmptyStateView)"}
loading:   {tag: state_interact_history__loading, renders: "the first read in flight: a spinner above the list, and the first-run panel is NOT drawn"}
error:     {tag: state_interact_history__error, renders: "a first read that failed, until one answers: the refusal's own sentence, or mobile.interact_history_unread; what this device sent meanwhile is drawn under it. A send with no known outcome is a system row, msg_system_<n>, beside the person's own bubble"}
```

`error` and `empty` must not look alike: a failed first read says `error` and why,
never the first-run panel, so "the agent has never spoken to me" and "the history
could not be read" are two observations, to the gate and to the person. The page
asks again by itself at its next poll, so the block has no Refresh and says that
the app keeps trying. Once a read has answered, a later one that fails takes
nothing away. Test: `InteractScreenDrawnTest`.
A message the agent's history marks as an error is a transcript row (`ErrorMessage`,
`msg_error_<n>`); a send with no known outcome is not that: it is a system row
(`msg_system_<n>`).

### 2.1 The agent is busy (SHED)

While a resource is at CRITICAL pressure the agent closes admission:
`POST /v1/agent/interact` (and `/message`) answer `503`, `Retry-After: 30`, and
`{"detail": {"error": "resource_shed", "reason": "RESOURCE_SHED", "resources":
[...], "retry_after_seconds": 30}}` (`routes/agent.py` `_raise_if_shed`,
v2.16.2-stable). It is runtime self-protection, not an agent decision, so it is
never rendered with DEFER or REJECT wording. (On 0.6 whether the agent keeps this
answer's shape is not stated: §3.)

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

### 2.2 The screen as a function of its inputs (CSD/5)

The three blocks below describe the screen as the Kotlin draws it today, on a 0.5
node and on a 0.6 node alike: the screen reads no edition (§2.3 says why it
need not). `packaging/check_csd5.py` walks every state they allow and checks the
thirteen laws in each (`FSD/CSD5.md`). Sending to the agent puts no row on a
node: `POST /v1/agent/interact` is the agent's own channel, so the write is
`row: null` and takes one step. The pause and the resume are `row: null` as well,
and each takes one step by Eric's ruling (§2.3). The status bar's instruments
(credits, trust shield, node switcher, the cell visualisation) are other
cards' reads (§3, second table) and are not followed, except the billing sign-in
banner, whose tag carries this screen's surface id.

**What the model says about the transcript.** The history is asked when the
screen opens (`load`) and again only if that first read failed (`reload`, the
next poll). Every later poll adds rows and takes nothing away: a poll that is
slow, fails or answers with fewer rows leaves the rows already drawn
(`fetchHistory` merges, it never replaces), which is why `poll` sets `added` and
never asks `history` again. `added` is also set by a send: the person's own
bubble is drawn the moment they send, before any answer.

**What the model leaves out** (CSD5.md §6, and these, each said here so that
nothing is merged quietly):

* *Time.* The history poll (every 6 s, every 3 s while a reply is awaited), the
  60 s audit and health polls, and the SHED countdown. `shed` has one drawn value, `gave_up`; the
  countdown notice (`busy`, §2.1) lasts inside one send and has no press of its
  own.
* *Why Send is off.* Send and the composer are also off while an earlier send
  waits for its answer and while the app is not connected; those two have no
  sentence, and the model has the one cause that has one (nothing to send). The
  paperclip says its own (`btn_attach__reason`, `mobile.interact_attach_full`): a
  message that already carries as many files as it can.
* *The brake after a press.* After a pause or resume the button follows the
  press's own answer at once, and a re-read that fails for any reason but a 403
  leaves the last state standing (a brake must not vanish because one request
  timed out). The model asks `runtime` again, which drops the answer, so for one
  round trip, and after a failed re-read, it offers the pause where the screen
  still offers the resume. The first answer is not yet known in either, so the
  pause is offered, as the screen does. Whether CSD/5 gets a way to say "the
  last answer stands" is open (CIRISConstitution for the registry; Eric for the
  card).
* *The diagnostics panel.* The `?` button opens a panel (`DebugLogsBlock`, the
  text bundle and the logs download, §3) that carries no tag and holds nothing
  this card models; the model keeps no state for it (`debug_toggle` changes
  nothing). The button is drawn only while the live background is on, a Settings
  value this card does not read, so the model draws it always. The emoji legend
  dialog is modelled (`legend_open`), since its close control exists only while
  it is open.
* *Credits and the session.* A send is also refused in the client, with a system
  row and no request, when the session is expired, the billing credential is
  stale or the hosted proxy has no credits (`sendMessage`). `billing_stale` is the
  banner's input: the token layer pushes it, it is not the answer of a read (the
  credits route's own expired credential is its 401), so the model has no credits
  read. The session-expired banner (`btn_sign_in_again`) is the shell's and is
  not modelled.
* *Other refusals and the unreachable case.* A 4xx refusal (a 423 included) and a connection that never opened are drawn as the SHED give-up is (bubble
  withdrawn, text and files back), with a system row in place of the notice; the
  model has one refusal, the SHED.
* *A message taken just before an accord halt.* The 423 then names the task the
  agent holds (`held_task_id`): not a refusal, the agent has the message. The
  bubble stays, the composer stays empty and a system row says so
  (`mobile.interact_send_taken_held`); the model has it as a send of unknown
  outcome, whose bubble alone carries the mark.
* *What the halt's line holds.* The halt's own sentence, its invocation and the
  time it lapses unconfirmed, each where the answer names it (§2.3.2). Under a
  halt the paused note says that the pause outlives it, not that messages wait.
* *A later send and an earlier system row.* A system row is a transcript
  message: a later good send does not remove it, so `on_ok` leaves `send_failed`
  as it was.
* *Moderation and the status bar.* `btn_moderate_<id>` (CSD-065), the node
  switcher, the trust shield, credits and the cell visualisation are
  other cards' (§3).
* *Which person.* Interact is the one card in Just me; the model reads no circle
  or window.

The old tags, and what CSD/5 derives for them (`check_csd5.py --tags CSD-010`
prints the same). A tag the scan cannot read is listed here and not under `was:`:

| derived (this model) | the Kotlin today |
|---|---|
| `state_interact_history` (value: the state) | the same name, on the box that holds the list, the first-run panel or the failure |
| `state_interact_history__populated` | `interact_transcript` (`was:`): the list, drawn while it has rows or the first read is pending |
| `state_interact_history__loading`, `__empty`, `__error` | the same names, on the spinner, the first-run panel and the failure |
| `state_interact_history__idle` | none: the spinner is drawn from the start, before the read is asked |
| `msg_interact_row.<message>`, `msg_interact_added_row.<message>`, `msg_interact_system_row.<message>` | `msg_<role>_<n>`: `ChatTranscriptTags.kt` builds it as a string template over a role word and a count, which the scan cannot read, plus `msg_user_latest`, `msg_reply_latest` and `msg_user_latest_attachment_<i>`; a file chip is `msg_user_<n>_attachment_<i>` and its note `..._note`; the not-confirmed mark of a send of unknown outcome is `msg_user_<n>_unconfirmed` (built as `${rowTag}_unconfirmed`; `msg_user_latest_unconfirmed` is not drawn) |
| `input_interact_input` | `input_message` (`was:`) |
| `btn_interact_send` | `btn_send` (`was:`); why it is off is `btn_send__reason` |
| `btn_interact_attach` | `btn_attach` (`was:`), its reason `btn_attach__reason`; the chosen files are `attachment_strip` (`txt_interact_attached`, `was:`), a file is `attachment_chip_<i>` and its remove button `btn_interact_remove_attachment.<i>` |
| `txt_interact_attachment_policy`, `txt_interact_attachment_too_large`, `..._unsupported_type`, `..._too_many` | `interact_attachment_policy` (a probe: where the paperclip's limits came from), `interact_attachment_too_large`, `..._unsupported_type`, `..._too_many` (`was:`); each refusal has `<tag>_dismiss` |
| `txt_interact_shed` and its two buttons | `chat_shed_notice`, `chat_shed_retry`, `chat_shed_dismiss` (`was:`) |
| `btn_interact_toggle_timeline`, `btn_interact_clear_timeline` | `btn_toggle_timeline`, `btn_clear_timeline` (`was:`) |
| `btn_interact_legend_toggle`, `btn_interact_legend_close` | `btn_agent_state`, `btn_close_legend` (`was:`). **`btn_agent_state` is the processing-state icon beside the composer and opens the emoji legend**; it does not open Cognitive Sessions: the cognitive-state word in the status bar does (`btn_interact_open_sessions`, the same) |
| `btn_interact_debug_toggle` | `btn_interact_debug_toggle` (the same) |
| `btn_interact_refresh_billing_signin` | the same |
| `card_interact_timeline`, `card_interact_legend` | the same |
| `state_interact_runtime` (value: the state) | the same name, on the status bar, which holds the brake. The state is the last read's own (idle, loading, error, refused, populated); the button and the note follow the last answer |
| `state_interact_runtime__populated`, `__refused`, `__error` | the same names, on the sentence under the bar: the paused note, that this sign-in cannot read it, or that it was never read. Running has no sentence, and a read that failed after an answer leaves that answer's |
| `state_interact_runtime__idle`, `__loading` | none |
| `txt_interact_runtime_refusal` | the same name: the refusal, a row of its own beside the paused or unreadable sentence |
| `txt_interact_halt`, `txt_interact_halt_unread` | the same names: the accord's halt, or that the agent could not read whether there is one (§2.3.2) |
| `btn_interact_pause`'s old name, `btn_interact_resume` | `btn_emergency_stop` (`was:`, the pause), `btn_interact_resume` (the same) |

`load`, `reload`, `poll`, `stream_step`, `runtime_read` and `halt_read` are not presses: they
are the screen asking, and the model's own moves. The `btn_interact_*` tags
derived for them exist in no Kotlin and are never drawn. `billing_signin`
derives `txt_interact_billing_signin`, the banner; its sentence is read under
`btn_interact_refresh_billing_signin_text`, and its button is
`btn_interact_refresh_billing_signin`, the same name.

```yaml csd:inputs
local:
  input:           {type: text}
  attached:        {type: bool}
  # The transcript holds a row beyond the first answer: the person's own bubble, or a row a later poll brought.
  added:           {type: bool}
  # The reasoning stream has given the timeline at least one step (BubbleNet draws nothing before that).
  events:          {type: bool}
  timeline_open:   {type: bool}
  legend_open:     {type: bool}
  # The SHED notice after the bounded retries (AgentShed.sendWithShedRetry): the text and files are back in the composer.
  shed:            {type: enum, values: [none, gave_up]}
  # A send whose outcome is not known (no answer in time, a dropped connection, a 5xx that is not the SHED): the person's bubble stays marked as not yet confirmed and a system row says so (MessageType.SYSTEM, msg_system_<n>). The composer is not refilled.
  send_failed:     {type: bool}
  # The paperclip's refusal, shown until dismissed (AttachmentRefusal).
  pick_refusal:    {type: enum, values: [none, too_large, unsupported_type, too_many]}
  # A pause or resume the agent declined, drawn with the agent's own reason (RuntimeRefusal); `unconfirmed` is one that got no answer in time: the client cannot tell whether the agent took it.
  runtime_refused: {type: enum, values: [none, pause, resume, unconfirmed]}
  # The billing credential needs a fresh sign-in and the hosted proxy is the model (CreditStatus.billingCredentialStale, pushed by the token layer, not by a read this screen draws).
  billing_stale:   {type: bool}
reads:
  history:
    via: {verb: GET, path: /v1/agent/history}
    of: []
    carries:
      # GET /v1/agent/history names at least one message.
      any: {type: bool}
  runtime:
    via: {verb: POST, path: "/v1/system/runtime/{action}"}
    of: []
    carries:
      # POST /v1/system/runtime/state says `processor_state: paused`. Anything else reads as running (RuntimeHold.of).
      paused:    {type: bool}
      # The read answered 403: this sign-in may not read or change the runtime (RuntimeHold.UNREADABLE).
      forbidden: {type: bool}
    where:
      - "not runtime.forbidden or not runtime.paused"
  # The accord's halt (§2.3.2): `accord_halt` on the agent's status. Any signed-in person may read it.
  halt:
    via: {verb: GET, path: /v1/agent/status}
    of: []
    carries:
      # `halted`: true for every `reading` but `not_halted` and `lapsed`.
      halted:    {type: bool, facet: data}
      # `reading: in_effect`. Halted without it: the agent could not look up whether there is a halt, and holds its work.
      in_effect: {type: bool, facet: data}
    where:
      - "halt.halted or not halt.in_effect"
writes:
  # The agent's own channel, not a CEG row: no row, one step.
  send:   {via: {verb: POST, path: /v1/agent/interact}, sends: [input, attached], row: null, confirm: false}
  # POST /v1/system/runtime/pause and /resume (§2.3). Neither writes a row. One step each (Eric, 2026-12-02).
  pause:  {via: {verb: POST, path: "/v1/system/runtime/{action}"}, sends: [], row: null, confirm: false}
  resume: {via: {verb: POST, path: "/v1/system/runtime/{action}"}, sends: [], row: null, confirm: false}
defs:
  runtime_paused: "runtime = ok and runtime.paused"
  runtime_closed: "runtime = ok and runtime.forbidden"
  held: "halt = ok and halt.halted"
```

```yaml csd:view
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
      empty:     "history = ok and not history.any and not added"
      populated: "history = ok and (history.any or added)"
    was: {populated: interact_transcript}
  - {id: row, primitive: Transcript, of: history, per: message, present: "history = ok and history.any"}
  - {id: added_row, primitive: Transcript, per: message, present: added}
  - {id: system_row, primitive: Transcript, per: message, present: send_failed}
  - {id: input, primitive: Field, var: input, was: input_message}
  - {id: attached, primitive: FieldRow, present: attached, was: attachment_strip}
  - {id: attachment_policy, primitive: FieldRow, was: interact_attachment_policy}
  - {id: attachment_too_large, primitive: FieldRow, present: "pick_refusal = too_large", was: interact_attachment_too_large}
  - {id: attachment_unsupported_type, primitive: FieldRow, present: "pick_refusal = unsupported_type", was: interact_attachment_unsupported_type}
  - {id: attachment_too_many, primitive: FieldRow, present: "pick_refusal = too_many", was: interact_attachment_too_many}
  - {id: shed, primitive: FieldRow, present: "shed = gave_up", was: chat_shed_notice}
  - {id: timeline, primitive: CardShell, present: "events and timeline_open"}
  - {id: legend, primitive: CardShell, present: legend_open}
  - {id: billing_signin, primitive: FieldRow, present: billing_stale}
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
  # The accord's halt, by its invocation and the time it lapses; or that the agent could not read whether there is one.
  - {id: halt, primitive: FieldRow, present: "held and halt.in_effect"}
  - {id: halt_unread, primitive: FieldRow, present: "held and not halt.in_effect"}
  # The agent's reason for a pause or resume it declined.
  - {id: runtime_refusal, primitive: FieldRow, present: "runtime_refused in [pause, resume] or (runtime_refused = unconfirmed and runtime != ok)"}
```

```yaml csd:acts
acts:
  # The view model starts reading history when the screen opens (startPolling), and the credits with it.
  - {id: load, present: "history = idle", effect: [{ask: history}]}
  # The next poll of a first read that failed.
  - {id: reload, present: "history = failed", effect: [{ask: history}]}
  # Every later poll: rows arrive, and nothing already drawn is taken away. Not a press: it draws no control.
  - {id: poll, effect: [{set: {added: true}}]}
  # A step of the reasoning stream arrives. Not a press.
  - {id: stream_step, effect: [{set: {events: true}}]}
  - id: send
    enabled: "input != blank or attached"
    reason: mobile.interact_send_needs_content
    shows: [attached]
    effect:
      - issue: send
        on_ok: [{set: {input: blank, attached: false, shed: none, added: true}}]
        on_refused: [{set: {shed: gave_up}}]
        on_fail: [{set: {send_failed: true, added: true}}, {ask: history}]
    slots: [reason]
    was: {root: btn_send, reason: btn_send__reason}
  - id: shed_retry
    present: "shed = gave_up"
    shows: [attached]
    effect:
      - issue: send
        on_ok: [{set: {input: blank, attached: false, shed: none, added: true}}]
        on_refused: [{set: {shed: gave_up}}]
        on_fail: [{set: {send_failed: true, added: true}}, {ask: history}]
    was: chat_shed_retry
  - {id: shed_dismiss, present: "shed = gave_up", effect: [{set: {shed: none}}], was: chat_shed_dismiss}
  - {id: attach, slots: [reason], effect: [{set: {attached: true}}], was: {root: btn_attach, reason: btn_attach__reason}}
  - {id: attach_refused_large, effect: [{set: {pick_refusal: too_large}}]}
  - {id: attach_refused_type, effect: [{set: {pick_refusal: unsupported_type}}]}
  - {id: attach_refused_count, effect: [{set: {pick_refusal: too_many}}]}
  - {id: dismiss_attachment_refusal, present: "pick_refusal != none", effect: [{set: {pick_refusal: none}}]}
  # One per attached file; its tag ends in the file's place in the strip, from 0. The model follows one file, so
  # removing it leaves none.
  - {id: remove_attachment, per: file, present: attached, effect: [{set: {attached: false}}], was: "btn_interact_remove_attachment.$index"}
  - {id: toggle_timeline, present: events, effect: [{toggle: timeline_open}], was: btn_toggle_timeline}
  # Clears the steps; the panel stays marked open, and draws again when a step arrives.
  - {id: clear_timeline, present: "events and timeline_open", effect: [{set: {events: false}}], was: btn_clear_timeline}
  - {id: legend_toggle, effect: [{toggle: legend_open}], was: btn_agent_state}
  - {id: legend_close, present: legend_open, effect: [{set: {legend_open: false}}], was: btn_close_legend}
  # Opens the diagnostics panel (DebugLogsBlock) over the screen: nothing else on the screen changes, and the model keeps no state for it ("what the model leaves out").
  - {id: debug_toggle, effect: []}
  # The cognitive-state word in the status bar opens Cognitive Sessions (CSD-011).
  - {id: open_sessions, effect: [{leave: true}]}
  # The token layer reports the billing credential lapsed. Not a press.
  - {id: billing_lapses, effect: [{set: {billing_stale: true}}]}
  # A fresh provider sign-in; one that fails is followed by another lapse, so the states are the same.
  - id: refresh_billing_signin
    present: billing_stale
    effect: [{set: {billing_stale: false}}]
    was: [btn_interact_refresh_billing_signin, btn_interact_refresh_billing_signin_text, btn_interact_refresh_billing_signin_waiting]
    was_why: "the banner's button, its sentence and its waiting note are one shared component (BillingCredentialBanner) whose tags are all built from the button's tag; the sentence and the note are not controls"
  # The runtime read is asked when the screen connects and after each press. Not a press: it draws no control.
  - {id: runtime_read, effect: [{ask: runtime}]}
  # The halt is asked with it, and by the open page every minute, every 15 s while one stands. Not a press.
  - {id: halt_read, effect: [{ask: halt}]}
  # The stop. It pauses; the tag keeps its old name so existing flows still find the brake.
  - id: pause
    present: "not runtime_paused and not runtime_closed"
    effect:
      - {set: {runtime_refused: none}}
      - issue: pause
        on_ok: [{ask: runtime}]
        on_refused: [{set: {runtime_refused: pause}}, {ask: runtime}]
        on_fail: [{set: {runtime_refused: unconfirmed}}, {ask: runtime}]
    was: btn_emergency_stop
  # Not under a halt: the agent answers a resume there with `success: false`.
  - id: resume
    present: "runtime_paused and not held"
    effect:
      - {set: {runtime_refused: none}}
      - issue: resume
        on_ok: [{ask: runtime}]
        on_refused: [{set: {runtime_refused: resume}}, {ask: runtime}]
        on_fail: [{set: {runtime_refused: unconfirmed}}, {ask: runtime}]
```

The chat and what holds the agent share no input, so the card is explored as two
parts (CSD5.md §7.2, `csd:parts`; `--parts CSD-010` derives the same two): the
transcript with its composer, and the pause with the accord's halt.

```yaml csd:parts
crossings: []
parts:
  chat:
    inputs: [added, attached, billing_stale, events, history, input, legend_open, pick_refusal, send, send_failed, shed, timeline_open]
    instances: [added_row, attach, attach_refused_count, attach_refused_large, attach_refused_type, attached, attachment_policy,
      attachment_too_large, attachment_too_many, attachment_unsupported_type, billing_lapses, billing_signin, clear_timeline,
      debug_toggle, dismiss_attachment_refusal, history, input, legend, legend_close, legend_toggle, load, open_sessions,
      poll, refresh_billing_signin, reload, remove_attachment, row, send, shed, shed_dismiss, shed_retry, stream_step, system_row,
      timeline, toggle_timeline]
  runtime:
    inputs: [halt, pause, resume, runtime, runtime_refused]
    instances: [halt, halt_read, halt_unread, pause, resume, runtime, runtime_read, runtime_refusal]
```

**Reading the blocks.** `send` is disabled while the composer holds nothing and
nothing is attached, and says why (`mobile.interact_send_needs_content`). It lists
`attached` under `shows:` because the paperclip's chips are drawn above the
composer, not by the Field. A send has four outcomes. *Refused*: the agent answered no (a SHED 503 that outlasted the bounded retries, §2.1; a 401, 402, 403 or 422); the bubble is withdrawn, the text and files go back to the composer and the refusal is drawn (the SHED notice, or one system row with the refusal's sentence). *Held*: a 423 is a refusal too, and the sentence says what holds the agent: "stopped by its owner" (`mobile.interact_send_held_owner`) when the 423's `kind` is `stopped_by_owner`, otherwise a general "held" line (`mobile.interact_send_held`), also when the body cannot be read. A 423 that names a `held_task_id` is no refusal (§2.2, "a message taken just before an accord halt"). *Could not reach*: the connection never opened (refused, unresolved, no route), so nothing was sent; no mark, the text comes back and `mobile.interact_send_unreachable` says so. *Sent*. *Unknown*: no answer in time, a connection dropped after the request left, or a 5xx that is not the SHED; the agent may have it. The bubble stays, marked "Not confirmed" (tag `msg_user_<n>_unconfirmed`, text `mobile.interact_send_unconfirmed_mark`), one system row says so (`mobile.interact_send_unconfirmed`), the composer is not refilled so nothing is sent twice, and history is read at 3 s until the agent's copy replaces the bubble (`send_failed` is this case). In the model, a send with no known outcome asks the history read again (CSD/5 §5.1, three outcomes), as the code does: the confirming read at 3 s, which replaces the bubble when the agent has the message. The model keeps one refusal, the SHED; the other refusals and the unreachable case share its act (§2.2). A pause or a resume the agent declines is `runtime_refused`, drawn with the agent's own reason. One that gets no answer is `unconfirmed`: the sentence says the client could not tell whether the agent took it, and the read that follows shows what the agent now says. Neither stands past the next press. A 423 on a send belongs to the refused class, prompts CSD-145's conditions read, and has the page ask at once what holds the agent (§2.3.2). L6: neither the send, the pause nor the resume widens or has no way back,
and none puts a row, so none is confirmed (§2.3).

### 2.3 On a 0.6 node (edition 2), and Notes

A 0.6 node says `"edition": 2` on `GET /v1/federation/conformance`
(`NodeEdition`). **This screen reads no edition and needs none.** Every route it
calls keeps its path and verb on the agent for 0.6, and the one thing that
differs, a refusal while the owner's stop stands (§2.3.1), arrives as the
agent's own answer, not as a node edition. Where a row of §3 says the 0.6 shape
is unverified, the client does not branch on it; it reads what the agent sends.
If a 0.6 shape ever needs a branch, the client picks by `edition`, never by a
version string.

* **Which agent.** Measured 2026-12-02: agent 2.24 does not boot on a 0.6 node
  (an import fails, then its database does not initialise). The agent for 0.6 is
  the 3.0 line. Everything in this card taken from it is **provisional
  (CIRISAgent)**: its OpenAPI (`openapi-agent-0.6-branch.json`, regenerated 2026-12-04 from the
  wheel at server 25e82372) and its shapes file were read from branch
  `feat/m4-next-composite`, unreleased and not run end to end. The OpenAPI
  names every route, its request and its refusals, but types none of the 200 bodies this card
  reads (`/v1/agent/interact`, `/v1/agent/history`, `/v1/agent/status`,
  `/v1/agent/attachments/policy`), so those answers are written as the 0.5 ones
  with "0.6 body unverified". The earlier open question, whether to shim agent
  2.24 onto 0.6 or wait for 3.0, is overtaken by the 3.0 branch; **Eric
  confirms** that nothing is shimmed. Until an agent is folded, a 0.6 node shows
  this circle's Chats as a node install does: `nav.empty.chats`.
* **Two bases.** The client has `baseUrl` (the agent's own port) and `nodeUrl`
  (the node). Every route of the first table of §3 and the instrument reads of
  the second are called on `baseUrl`. The node forwards these agent prefixes:
  `/v1/agent`, `/v1/interact`, `/v1/audit`, `/v1/telemetry`, `/v1/tools`,
  `/v1/wa`, `/v1/tickets`, `/v1/transparency`, `/v1/scheduler`, `/v1/emergency`,
  `/v1/dsar`, `/v1/partnership`, `/v1/billing`, `/v1/connectors`, and the writes
  of `/v1/memory` (agent owner, confirmed with the server owner, 2026-12-04;
  `src/proxy.rs`, `src/memory_api.rs`). It does not forward the agent's
  `/v1/system/*`, `/v1/setup/*` or `/v1/my-data/*`: the node answers
  `/v1/system/health` itself with the agent's folded in (`src/health.rs`), and
  has its own `GET /v1/my-data/lens-identifier`. The client calls those on
  `baseUrl`, so nothing breaks, and **a 404 for them on the node's base is not
  "no agent"**.
* **Notes ("Just me") on 0.6.** Notes is CSD-008's surface; it is listed here
  because it shares Just me › Chats with this card. `GET /v1/notes` answers
  `{self_rooms, notes}`, each note in the chat message shape, and the first
  `POST /v1/notes` founds the self room. The client reads 0.5's
  `{room, notes: [{attestation_id, asserted_at, author_key_id, body?, state}]}`
  (`NoteListing`, `Drive.kt`) and, as of 2026-12-02, 0.6's shape too: an answer
  that has `self_rooms` is decoded as `V62Notes` and mapped onto the same
  listing, the first self room as the room (`CIRISApiClient.readNotes`,
  `DriveV62.kt`). Read from source; drawing it is CSD-008's.

#### 2.3.1 What Interact shows when the agent is held

Four things can hold the agent. Each is a different act with a different way
out, and the screen never merges them (CSD-145 §2, CC 4.2.1).

| Held | Who clears it | What Interact shows | Whose card |
|---|---|---|---|
| **stopped by its owner** | the owner, from the top bar, from Interact's note or from CSD-146's notice | While the stop stands, every route this screen calls except the allowlist answers `423 {"detail": {"kind": "stopped_by_owner", "message", "since"}}` to a signed-in caller (provisional (CIRISAgent); a caller with no session or a bad token gets the ordinary 401 and nothing about the stop). The composer and the pause control give way to one note that says who stopped it and since when; Resume is on that note for the owner only. Not drawn today | **CSD-145** (§2.2, §2.3, and its gaps `owner-stop-423` and `owner-stop-drawn`); the notice is CSD-146's |
| **paused by its owner** | the owner, with Resume on this screen | the pause note (§2.3.2) and Resume, in place of the pause | this card |
| **held by an accord halt** | the accord's own act | no Resume; the halt, by its invocation and the time it lapses, or that the agent could not read whether there is one (§2.3.2) | CSD-067 and CSD-003 |
| **setup not complete** | finishing setup | the agent reports `setup_incomplete` in its conditions; Interact draws nothing for it | CSD-082, CSD-083 |

Reading what holds the agent on 0.6 is `GET /v1/agent/conditions`
(provisional (CIRISAgent); §3). It needs a signed-in session and is served
while the agent is stopped; its entries carry `kind`, `since`, `by` and
`reason`, and the owner's stop and the owner's pause give `by` and `reason` to
the owner's session only. **Open (Eric, with CIRISAgent):** whether Interact's
pause note on 0.6 is read from `conditions` (kind `paused`) in place of today's
`POST /v1/system/runtime/state`. This card keeps the runtime read, which is what
the code calls.

#### 2.3.2 The pause and the resume

In this section "the stop" is the button's old name for the pause. The owner's
stop, which holds the agent until the owner clears it, is CSD-145's and is
another act (§2.3.1).

* **The stop is one step, with no ConfirmSheet** (Eric, 2026-12-02, first
  relayed by CIRISConstitution: "no, don't wait for confirmation, stop is always
  easy since it is reversible"; Eric confirmed it directly the same day). It is CC 4.5.13's general form: a stop narrows
  and has a way back, so it is never confirmed. What is stopped is drawn at the
  press (L12). CC 4.5.13 asks that the way back exists, not that this surface
  offers it (CIRISConstitution, 2026-12-02). It was written when the stop shut
  the agent down and the way back was the launcher; the stop now pauses, and the
  way back is Resume on this same control, drawn at once, with the paused note
  saying so. This does not reach the accord's halt, which is another row and keeps its cell. CC's table has no row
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
  | pause | `POST /v1/system/runtime/pause` `{reason?}` | `processor_state: paused`, `queue_depth`, and what was stopped: `current_step`, `current_step_schema`, `pipeline_state`. Paused already: `success: false`, "Already paused"; 3.1.1 answers as it did the first time |
  | resume | `POST /v1/system/runtime/resume` `{reason?}` | `processor_state: active`. Not paused: `success: false`, "Not paused". **Refused with `success: false` while an accord halt stands** |
  | read | `POST /v1/system/runtime/state` | `processor_state: paused \| active \| unknown`, `cognitive_state`. The screen draws from this read: the `cognitive_state` in the pause and resume answers is often "UNKNOWN" |

  Neither press writes a row (an in-memory event and a log line), so both are
  `row: null` and take one step, each drawing what it acts on (L12): pause shows
  the step the agent is held at, by its name, where the answer names one, and
  resume is present only while paused. Assistant 3.1.1 names its first step,
  `start_round`, in the answer to every pause, whatever it was doing (seen
  2026-12-24): that says nothing of what is held, so no step is shown for it.
  What a pause does: the processor stops at the next pipeline step boundary and
  holds each thought there; a model call already sent completes and its result
  is held; nothing new is dispatched. A message sent while paused is accepted
  and queued (`POST /v1/agent/interact` answers outcome "paused"), and is
  processed after resume. The API stays up.

  **What the screen must not claim.** From assistant 3.0.13 a pause is kept on
  disk and a restart comes back paused (read in its source, not run here); before
  that it was in memory, and a restart came back working. So the screen says that
  the agent is paused and that messages wait, and nothing about a restart: the
  next read says how it is. The routes this screen reads name neither who paused
  nor when, so it shows neither.

  **The accord halt is a second read** (CIRISAgent, 2026-12-02):
  `GET /v1/agent/status` (OBSERVER) carries `accord_halt {halted, reading,
  invocation_id, lapses_at, ...}`. The screen keys on `halted`. The four states:

  | State | Reads | Drawn |
  |---|---|---|
  | running | `halted: false`, `processor_state: active` | pause |
  | paused by the owner | `halted: false`, `processor_state: paused` | resume, and the step it is held at |
  | held by an accord halt | `halted: true`, whatever `processor_state` says | no resume; the `invocation_id` and `lapses_at` where present. The pause stays: one pressed under a halt still holds when the halt ends |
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
  403). Beside them stands the state of the read itself (`RuntimeRead`), which is
  the value of `state_interact_runtime`. The halt (`AccordHaltSeen`) is read with
  it (`readWhatHolds`), after a send that met a 423, and by the open page every
  minute, every 15 s while one stands (`watchAccordHalt`): no press announces a
  halt, and under one none is left that would notice its end. A halt that could
  not be read leaves the last answer standing. When one ends, the runtime is read
  again.

  | Held | Drawn |
  |---|---|
  | no answer yet, or `RUNNING` | `btn_emergency_stop`, text `mobile.interact_stop`: the pause (`pauseAgent`). The tag keeps its old name so existing flows still find the brake |
  | `PAUSED` | `btn_interact_resume`, text `mobile.runtime_resume` (`resumeAgent`), in place of the stop; and the note `state_interact_runtime__populated` with `mobile.interact_paused`: the agent is paused and messages wait until it is resumed; under it the step (`mobile.interact_paused_at_step`), where the pause's answer named one the bundle has a name for, `start_round` aside |
  | `UNREADABLE` | neither button; the note `state_interact_runtime__refused` with `mobile.interact_runtime_unreadable` |
  | nothing was ever read, and the read failed | the pause; the note `state_interact_runtime__error`: the refusal's own sentence, or `mobile.interact_runtime_unread` |
  | a halt (`halted: true`), over any of these | `txt_interact_halt` with `mobile.interact_halt_held`, the invocation and the time it lapses unconfirmed; or `txt_interact_halt_unread` with `mobile.interact_halt_unread` for any `reading` but `in_effect`. Resume is not drawn; the paused note says that the pause outlives the halt (`mobile.interact_paused_under_halt`) |

  A pause or resume the agent declines is a row of its own beside that note
  (`txt_interact_runtime_refusal`), with the agent's own reason:
  `mobile.interact_pause_refused` or `mobile.interact_resume_refused`. It
  stands until the next press. One that got no answer says there that it isn't
  known (`mobile.interact_runtime_unconfirmed`), until the next read of the
  agent's state answers: from then on the button says how it is. A read
  that fails without a 403 changes nothing on screen, as the fourth-state row
  above says. The button follows the press's own answer, and the read that
  follows confirms it. No Interact control calls the shutdown; the shell's Stop everything does, through `InteractViewModel.shutdown(emergency = true)`, and its sheet shows sending, sent or not confirmed (CSD-145 §6.1). The client opens no WebSocket to the agent, so the 1008 close of `/v1/agent/stream` while stopped does not reach it. A 423 on a send says "stopped by its owner" for that kind and a general "held" line for any other (§2.2); a 423's `kind` may be any condition type (`stopped_by_owner`, `paused`, `halted`, `setup_incomplete`), not only the owner's stop.

  **Not run against an agent.** This was not run against an agent on a 0.5
  node, and the agent for 0.6 has not run on a released 0.6 wheel. Two tests
  cover it: `RuntimeHoldTest` (only `paused` reads as paused; only a 403 hides
  the brake) and `InteractScreenDrawnTest` (the page over a socket, with the
  answers of assistant 3.1.1's source). The routes and their answers above are
  the Agent's account, read from source.

  **Where the code differs.** In one place: a tap on the live cell is read and
  not answered (`live-cell-tap-unanswered`).

```yaml csd:code_gaps
- id: live-cell-tap-unanswered
  card: 'a tap on the live cell says what was tapped: an adapter, a bus and its counts, a memory, the recent task completions (section 3), in the person''s language'
  code: 'the app reads what was tapped, and the panel that says it (FgDetailPanel) is drawn only in the cell''s full-screen view. Nothing opens that view since its toggle left the status bar for want of room, so nothing is said. The panel''s own words are written in code, in English ("Agent core", "running", "No recent task completions"). Either the view gets a way in and the bundle''s words, or the view, the panel and these reads go'
  issue: 'CIRISClient#703'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/InteractScreen.kt
  open_while: '(?s)\A(?!.*[^=!]= VisualizationMode\.FOREGROUND\b)(?!.*= visualizationMode\.next\(\)).*"Agent core"'
```

### 2.4 What the assistant warns of

`warnings` of `GET /v1/system/health` carries a `code`, a `message` and a severity. The banner says it in the app's own
words, by the code (`models/HealthWarningWords.kt`, 29 languages); a code the app doesn't know keeps its `message`. Read in
CIRISAgent at `release/3.1.3` (`routes/system/health.py`):

| code | what it says |
|---|---|
| `store_not_writable` (error, 3.1.3) | nothing can be saved on this device, so what the assistant learns or does isn't kept |
| `disk_almost_full` (error, below 200 MB, 3.1.3), `disk_space_low` (warning, below 1 GB, 3.1.3) | how little is free |
| `adapter_needs_reauth`, `adapters_config_stale`, `adapters_failed_to_load` | an adapter needs a sign-in, is gone, or didn't start |
| `hardware_trust_degraded` | the hardware's security is reduced |
| `wakeup_step_rejected` | the assistant declined to start its work; waiting doesn't change that |
| `node_unclaimed` | the device has no owner yet |
| `occurrence_identity`, `shared_claim_not_persisted`, `shared_task_stranded` | an assistant that runs as several copies |

Not in the table: the warnings about its AI provider (`llm_*`, `no_llm_provider`). The assistant writes those in the person's
language, for the person's role, with the provider and the model in them, so its `message` stands.

## 3. Contracts (who)

Every row names what 0.5 serves and what 0.6 serves. **"provisional (CIRISAgent)"
means read from the agent's 0.6 OpenAPI (`openapi-agent-0.6-branch.json`)
or its shapes file (`shapes.txt`): unreleased, not run end to end. The OpenAPI is
`openapi-agent-0.6-branch.json`, regenerated 2026-12-04.** Where it says "0.6 body unverified", that OpenAPI names the route and its
request but types no 200 body. The agent's routes are called on `baseUrl`, the
agent's own port (§2.3). The client picks nothing by edition here.

| value | endpoint | owner | 0.5 | 0.6 |
|---|---|---|---|---|
| the diagnostics panel's full logs | `GET /v1/telemetry/logs/download?tail_kib=N` → `application/zip` | CIRISAgent (the AGENT base URL only) | **2.17.0**. Asked by the panel's Download here, where the owner session exists (`InteractViewModel.downloadLogsZip`); saved beside the text bundle. 403 / 404 / a failure fall back to the bundle's 32 KiB tails and the panel says which it gave. The route's own row is CSD-029's | path and verb in the provisional OpenAPI; query and body unverified. The node forwards `/v1/telemetry` |
| send a message | `POST /v1/agent/interact` | CIRISAgent (`routes/agent.py:1186` on v2.16.2-stable) | live (`AgentApi.kt:215`, called at `CIRISApiClient.kt:771`). Request `{message, images?, documents?}`; a SHED 503 is a named, retryable state (§2.1) | **provisional (CIRISAgent).** Request `InteractRequest {message (required), context?: {channel_id?, metadata?, reply_to_id?, thread_id?}, images?: [ImagePayload], documents?: [DocumentPayload]}`; the client sends the first, third and fourth. Statuses the OpenAPI lists: 200 (body unverified), 402 insufficient credits, 403 insufficient permissions (SEND_MESSAGES: ADMIN and above, or OBSERVER with a grant), 422, 503. While the owner's stop stands: 423 `HeldRefusalBody {detail: {kind, message, since}}`, `kind` is the held condition (`stopped_by_owner` for the owner's stop; any condition type may arrive), listed in the OpenAPI for this route, for a caller with a valid session only (CSD-145 §3 row 6). Whether the SHED 503 (`Retry-After`, `resource_shed`) and 0.5's `423 accord_halt_in_effect:<id>` keep their shape on 0.6: **not stated**; open (CIRISAgent) |
| the paperclip's limits | `GET /v1/agent/attachments/policy` | CIRISAgent (`routes/agent.py:1350`, `api_attachments.py:123`, CIRISAgent#1302) | live. `CIRISApiClient.getAttachmentPolicy`, read when chat opens (`InteractViewModel.loadAttachmentPolicy`); an older agent answers a bare 404 and the client's own constants (`AttachmentPolicy.CLIENT_FALLBACK`) apply. The per-file verdicts come back on `POST /v1/agent/interact` as `attachments[]` and are drawn by refusal id under each chip (`msg_user_<n>_attachment_<i>`, `..._note`) | path and verb in the provisional OpenAPI; 0.6 body unverified. A bare 404 still means the client's constants |
| the transcript | `GET /v1/agent/history?limit=50` | CIRISAgent (`routes/agent.py:981`) | live (`AgentApi.kt:113`); `nodeSkip`-guarded at `CIRISApiClient.kt:1039`, so a bare node returns an empty list rather than 404ing | **provisional (CIRISAgent).** Query `limit` (1 to 200, default 50) and `before` (date-time, the client never sends it); statuses 200 (0.6 body unverified: the client reads `data.messages[]` of `{id, content, message_type, timestamp, is_agent}`), 422, 500. Held: 423 `HeldRefusalBody` (`stopped_by_owner`), listed in the OpenAPI |
| the reasoning timeline | `GET /v1/system/runtime/reasoning-stream` (SSE) | CIRISAgent (`routes/system_extensions.py:922`) | live, but **not** a `trace:complete:v1` envelope; see §2 | **provisional (CIRISAgent).** 200 untyped; 422; 423; 500; 503. On a 423 or a 503 the timeline simply stops; nothing is drawn for it |
| the cognitive state, and "is the agent up" | `GET /v1/system/health` | CIRISAgent, merged by the node (`CIRISServer src/health.rs:589`) | live: the one route both hosts answer | served by both. The node answers it itself with the agent's health folded in (`src/health.rs:611`, `folded_health`); the agent's own is in the provisional OpenAPI and is **open with no session**, and is on the held allowlist (the OpenAPI lists no 423 for it). **While the owner's stop holds the agent its `cognitive_state` is null** (provisional (CIRISAgent), agent owner 2026-12-04; the stop is read from `GET /v1/agent/conditions`). A null state is drawn as no state: not as a state word, not as "starting", and never as the working state |
| the stop: pause the agent's runtime | `POST /v1/system/runtime/pause` | CIRISAgent (CSD-024 §3 has the route's row) | called: `InteractViewModel.pauseAgent`, from `btn_emergency_stop`. One step (§2.3.2). Not run against an agent | **provisional (CIRISAgent).** The route is `POST /v1/system/runtime/{action}` with body `RuntimeAction {reason?}`, ADMIN. 200 `{data: RuntimeControlResponse {success, message, processor_state, queue_depth, cognitive_state?, current_step?, current_step_schema?, pipeline_state?}, metadata}`; 400 invalid action, 422, 500, 503 runtime control not available. The client sends no body. Held: 423 `HeldRefusalBody` (`stopped_by_owner`), listed in the OpenAPI |
| resume it | `POST /v1/system/runtime/resume` | CIRISAgent (CSD-024 §3) | called: `InteractViewModel.resumeAgent`, from `btn_interact_resume`, drawn only while paused. Not run against an agent | as the pause row, `{action}` = `resume` |
| is it paused | `POST /v1/system/runtime/state` | CIRISAgent (CSD-024 §3: contracted as a read) | called: `InteractViewModel.refreshRuntimeHold`, when the screen connects and after each press | as the pause row, `{action}` = `state`. A 403 is read as "this sign-in may not see or change it" (0.5's account; the provisional OpenAPI lists no 403 for it) |
| is an accord halt in effect | `GET /v1/agent/status`, member `accord_halt` | CIRISAgent | called: `CIRISApiClient.getAccordHalt`, with the session, as often as §2.3.2 says. An agent that sends no `accord_halt` reports none | assistant 3.1.1 (its source): `{halted, reading, invocation_id?, received_at?, fuse_secs?, lapses_at? (an unconfirmed halt only), lapsed_at?, confirmed?, valid_signers?, read_error?, read_at}`; 423 while the owner's stop stands. The node serves `GET /v1/accord/halt-status` in the open (`src/accord_halt_status.rs`, CSD-003 §3) |
| what holds the agent | `GET /v1/agent/conditions` | CIRISAgent | served (CIRISAgent `routes/agent.py`; CSD-146 §3, row 1) | **CSD-145's and CSD-146's row.** `{agent, revision, conditions: [{kind, since, by, reason}]}`, `kind` one of `stopped_by_owner`, `paused`, `halted` (reported only), `setup_incomplete`. Needs a signed-in session (observer level is enough), else 401; served while stopped. `by` and `reason` of the owner's stop and pause go to the owner's session only, null for any other. Interact does not call it today (§2.3.1); CSD-146's notice does, under the destinations shell |
| shut the agent down | `POST /v1/system/shutdown` | CIRISAgent (`routes/system/shutdown.py:41`) | live. No Interact control calls it; the shell's Stop everything does through `InteractViewModel.shutdown(emergency = true)` (CSD-145 §6.1). It is the GRACEFUL route, not `POST /emergency/shutdown` (`routes/emergency.py:174`) | **provisional (CIRISAgent).** 200 `ShutdownResponse {status, message, shutdown_initiated, timestamp}`; 403 shutdown already in progress; 422; 423 `HeldRefusalBody`; 500. `POST /v1/emergency/shutdown` and `/resume` are CSD-145's; the node forwards `/v1/emergency` |
| which occurrence holds this exchange | **no route**: `session:claim:v1` is CC 3.1.3.1, owned by CIRISPersist | CIRISPersist | **missing**; blocks `building` for `proposed:interact_session_holder` | not on 0.6 either: the node serves `GET /v1/self/sessions` (`src/session_claims.rs`), which has no screen, and whether it answers this is not stated (open, CIRISServer) |
| a signed trace for a turn | **no route**: `/v1/system/runtime/reasoning-stream` carries symbols, not envelopes | CIRISAgent | **missing**; blocks `building` for the three `trace`/`dma`/`conscience` rows | `0.6: pending (CIRISAgent)`; nothing in the provisional OpenAPI carries one. The screen keeps the timeline and says what it is (§5, stated limit) |

**Refusal ids this screen can meet, and their English.** `resource_shed` (503, the
SHED notice, `mobile.interact_shed_retrying` and `mobile.interact_shed_gave_up`);
402 (`mobile.credits_no_credits`, but not for `billing_error`: there the billing
service failed, and the generic failure is drawn);
423 `stopped_by_owner` (provisional (CIRISAgent)): **no English yet**, the
sentence is CSD-145 §2.4's `agent_stop.*` and is not in the bundle;
423 `accord_halt_in_effect` (`mobile.interact_send_held`; with a `held_task_id`,
`mobile.interact_send_taken_held`); the 403 of the runtime routes
(`mobile.interact_runtime_unreadable`) and of a send
(`mobile.interact_send_not_allowed`). Every other refusal of a send draws the
sentence of its reason id or its status (`refusedBecause`, CIRISClient#699), or the
generic failure where neither has one (`sendRefusedKey`); none is read out of an
error's text.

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
`src/`). All are called on `baseUrl` unless the row says the node's.

| value | endpoint | owner | 0.5 | 0.6 |
|---|---|---|---|---|
| credits in the status bar (`btn_credits`, CIRIS-proxy installs only); the card is CSD-056 | `GET /v1/api/billing/credits` | CIRISAgent `billing.py:643` | called: `InteractViewModel.kt:1196`. A failed read leaves the badge stale or hidden; it never shows 0. The model does not read it (§2.2: the stale-credential banner comes from the token layer) | **provisional (CIRISAgent).** Typed `CreditStatusResponse`; 401 "Billing credential expired, sign in again (reason: AUTH_EXPIRED)"; 422; 423; 503. (The node forwards `/v1/billing`, not `/v1/api/billing`; the client calls the agent's port.) |
| "recent task completions" when a gratitude mote is tapped; the card is CSD-071 | `GET /v1/audit/entries` | CIRISAgent `audit.py:781` | called: `InteractViewModel.fetchSelectionDetail`. A failure is said (`mobile.state_read_failed`, or the refusal's own sentence), not drawn as "No recent task completions", and each task is dated in the person's own time, in the panel that nothing opens today (`live-cell-tap-unanswered`) | path and verb in the provisional OpenAPI; body unverified. The node forwards `/v1/audit` |
| memory motes / legacy cylinder nodes; the card is CSD-028 | `GET /v1/memory/timeline?hours&include_edges&include_metrics` | CIRISAgent `memory.py:488` | called: `graph/CellVisualization.kt:425`, `graph/LiveGraphBackground.kt:303`. No `nodeSkip` guard: a bare node 404s and the motes stay empty | in the provisional OpenAPI, and the node serves the read itself (`src/memory_api.rs`: `{data: {memories, edges, start_time, end_time, total, buckets}}`, operator-gated: the node's own host or its owner). Writes go to the agent |
| a tapped memory mote's type, scope, attributes; the card is CSD-027 | `GET /v1/memory/{id}` | CIRISAgent `memory.py:817` | called: `InteractViewModel.kt:2489`. `createdAt` is filled from `updatedAt` (`CIRISApiClient.kt:11059`) | in the provisional OpenAPI, and served by the node (`{data: GraphNode}`, first scope that holds it) |
| provider + "on the CIRIS proxy?" (decides the credits badge and send-blocking); the card is CSD-021 | `GET /v1/setup/config` | CIRISAgent `setup/config.py:308` | called: `InteractViewModel.kt:1182` via `getLlmConfig` (`CIRISApiClient.kt:7627`). The real fallback is the local `.env` (`InteractViewModel.kt:1215`) | path in the provisional OpenAPI (`GET`, `PUT`); body unverified. The setup 409 (`owner_not_verifiable`, `node_unclaimed`) is the setup cards' (CSD-082) |
| CIRIS services enabled?; the card is CSD-021 | `GET /v1/system/llm/ciris-services/status` | CIRISAgent `system/llm_routes.py:1121` | called: `CIRISApiClient.getLlmConfig`. Hosted is the address that names `ciris.ai` or `ciris-services`, as the assistant itself tells it (`logic/runtime/billing_helpers.py` `CIRIS_PROXY_DOMAINS`), unless this read says that hosted AI is off; not answered, the address alone decides, and with no configuration read at all the local `.env` does, by the address in it and by its `CIRIS_SERVICES_DISABLED` (`usesCirisHostedAi`, one rule on every platform). A person's own proxy is not CIRIS's: no credits badge, no send held for credits | path and verb in the provisional OpenAPI; body unverified |
| the node list in the node-switcher pill (`btn_node_switcher`); the card is CSD-035 | `GET /v1/setup/owned-nodes` | CIRISServer `auth/bootstrap.rs:1732` (route `:1846`) | called: `NodeSwitcherViewModel.kt:141`, on the NODE URL. `owner`, `nodes[].key_id`, `nodes[].is_self` match | **the node's, loopback only, same route.** `{owner, nodes: [{key_id, is_self, announced, label, roster_member, agents}]}` (`src/auth/bootstrap.rs`, read at eb88049b); not in the agent's OpenAPI. The client reads three of the members |
| "is this brain still unconfigured?" before promoting a switched node to AGENT; the card is CSD-080 | `GET /v1/setup/status` | CIRISAgent `setup/status.py:45`; node `auth/bootstrap.rs:1845` | called: `NodeSwitcherViewModel.kt:355`. The node answers loopback only, so after switching to a remote node it defaults to "configured" | both serve it: the agent's is in the provisional OpenAPI (and stays answerable while stopped), the node's is loopback only (`src/auth/bootstrap.rs:1845`). Body unverified for the agent |
| whether the switched node forwards the assistant's routes, which decides where "unconfigured" is read (CIRISClient#605) | `GET /v1/federation/conformance` | CIRISServer | called: `NodeSwitcherViewModel.kt:483` (`getNodeCapabilities`, `node:forwards-agent-routes` in `features`) | served by every 0.6 and later node; the feature from 0.7.4. With it, `cognitive_state` `SETUP` in the folded health is the assistant's first run; without it, the setup status as before. A switch pressed in the pill asks this route first (`:399`): a device too old for the app is not switched to, and the pill's own line says so (`card_nodes_banner`, CSD-035 §2.1) |
| none: dead branch | `GET /v1/setup/verify-status` | CIRISAgent `setup/attestation.py:292` | **never reached**: the branch at `CIRISApiClient.kt:9553` runs only with a Play Integrity token and no caller passes one. Delete the branch; this row goes with it | in the provisional OpenAPI; still never reached |
| a tapped adapter port's status and counts; the card is CSD-020 | `GET /v1/system/adapters/{id}` | CIRISAgent `system/adapters.py:807` | called: `InteractViewModel.kt:2394`; a failure is `SelectionDetail.Error` (distinct) | path and verb in the provisional OpenAPI; body unverified |
| the adapter ports the cell visualisation draws, loaded by the post-login bootstrap; the card is CSD-020 | `GET /v1/system/adapters` | CIRISAgent `system/adapters.py` | called: `InteractViewModel.kt:693` (`listAdapters`) | as the row above |
| the LLM bus arc's "n/m providers · req"; the card is CSD-021 | `GET /v1/system/llm/status` | CIRISAgent `system/llm_routes.py:327` | called: `InteractViewModel.fetchSelectionDetail`, where the read of the providers names none; fields match `llm_schemas.py:124-139`; a failure is said, in the panel that nothing opens today (`live-cell-tap-unanswered`) | path and verb in the provisional OpenAPI; body unverified |
| provider rows when the LLM arc is tapped; the card is CSD-021 | `GET /v1/system/llm/providers` | CIRISAgent `system/llm_routes.py:399` | called: `InteractViewModel.fetchSelectionDetail`; fields match `llm_schemas.py:109-114`; a failure is said, not drawn as no providers, in the panel that nothing opens today (`live-cell-tap-unanswered`) | path in the provisional OpenAPI (`GET`, `POST`); body unverified |
| the trust shield (`btn_trust_shield`) and its one reader, which never stops for the session: every 5 s while an attestation is pending for its first minute and then doubling to 60 s (a level that stays pending is not read at 5 s for the session, CIRISClient#476), every 60 s once the level is settled, backing off (5 s doubling to 60 s) after a read that failed, and at once when the screen opens or the app returns to the foreground. A read that failed draws the shield as not read ("…"), never as a level (CIRISClient#456). A read that answers "pending" asks the host for the device attestation: at once the first time, then again while the level stays pending, one minute after the ask before and doubling to an hour (`DeviceAttestationAsk`; it was asked once per process, so an ask that failed was the last). Nothing on this card waits on the shield, its read or the attestation: the composer, the send and every other control are drawn and usable whatever the shield says. The launch makes no trust read of its own (`LaunchWiringTest`); the card is CSD-052 | with an AI assistant `GET /v1/agent/verify-status`; node-only, and the fallback, `GET /v1/system/verify-status` | `/v1/agent/verify-status`: CIRISAgent 3.1 (`release/3.1.0`), the assistant's merged answer, passed through by the node. `/v1/system/verify-status`: CIRISServer `health.rs:612` (route `:706`), the node's own | called: `TrustChipPoll` (`InteractViewModel.trustPoll`), on `baseUrl` (`CIRISApiClient.getVerifyStatus`), which reads the assistant's route whenever the probed mode is AGENT and the node's on a node-only install, or on a 404 from an assistant before 3.1; `TrustChipPollTest`, `VerifyStatusSourceTest`. `?refresh=true` rides on either | **Decided with CIRISAgent (CIRISClient#476).** The node answers `/v1/system/verify-status` itself with `max_level: 2` and `level_pending: false` as literals and cannot forward it (a loop), so read with an assistant it never said "pending" and the device attestation was never asked for (a phone held level 1 pending on agent 3.0.6 to 3.0.9; the owner's phone read 1 of 5 on 3.0.13). From CIRISAgent 3.1 the assistant serves its merged `{data: {loaded, max_level, level_pending, ...}}` at `/v1/agent/verify-status`, the same shape, and the app reads it; a pending answer asks the host for the device attestation (`onPending`). |
| a tapped non-LLM bus arc's health and counts; the card is CSD-030 | `GET /v1/telemetry/unified` | CIRISAgent `telemetry.py:1854` | called: `InteractViewModel.fetchSelectionDetail` (`CIRISApiClient.getBusTelemetry`). A failure is said, a count the answer does not hold is not drawn, and an answer that holds none for this bus says so (`mobile.trust_not_reported`), in the panel that nothing opens today (`live-cell-tap-unanswered`) | path and verb in the provisional OpenAPI; body unverified |
| the pending-deferrals banner count (tap opens Wise Authority); the card is CSD-041 | `GET /v1/wa/deferrals` | CIRISAgent `wa.py:264` | called: `InteractViewModel.fetchHealthData`; the pending deferrals that page lists, so a shipped template's base link is not counted (CSD-041 §2.1); a failure keeps the previous count | path and verb in the provisional OpenAPI; body as `getDeferralList` reads it. The node forwards `/v1/wa` |
| the fleet-coherence cell signal (composite, fragility, category); the card is CSD-004 | `GET /v1/my-data/capacity` | CIRISAgent `my_data.py` (`_compute_local_capacity`) | called: `InteractViewModel.kt:630` (`refreshCapacity`, agent-only, skipped in node mode) | path and verb in the provisional OpenAPI; body unverified. The node does not forward `/v1/my-data`; the client calls the agent's port |
| report a message (`btn_moderation_*` → `sheet_moderation_proposal`); the card is CSD-065 | `POST /v1/safety/reports` | **no handler on either host** | called: `ModerationViewModel.kt:96` → `CIRISApiClient.kt:1778`, and it fails every time: the agent forwards the unknown path to the node, which 404s. `blocked_by: CIRISServer#665`. Two more defects for CSD-065: the body puts a chat MESSAGE id into `target_key_id` (`InteractScreen.kt:1924` → `CIRISApiClient.kt:1784`), and the adult-only gate is not enforced (`ModerationViewModel.kt:55`) | `0.6: pending (CIRISServer)`. `/v1/safety/*` is not mounted on 0.6 and whether it returns is not stated (server owner, 2026-12-04); an unmounted route answers a bare 404, observed on the 0.6 candidate. The screen shows CSD-065's `not_on_this_node`, not a report that failed |

**One host, stated once.** Every route above is the AGENT's unless a row says
the node's, and every one of them is SENT TO THE NODE's read API: from
CIRISServer 0.7.4 the node forwards every route it does not serve to a folded
AI assistant, streamed, WebSockets included, and the app sends nothing to the
assistant's `:8080` (CIRISServer#1041; the owner's decision of 2026-12-19;
`platform/NodeRoutes.kt`). On an install with an AI assistant a node that does
not name `node:forwards-agent-routes` in `features` is refused before this
screen is drawn, as one of the 0.5 line is on every install (CSD-080 §2.4). On a run-without-AI install there is no assistant behind the
node and `/v1/agent/*` answers nothing: which is exactly why `getMessages` is
`nodeSkip`-guarded and `sendMessage` is not reachable, because the card is
`agentOnly`.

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

**The CSD/5 model (§2.2).** `check_csd5.py` reaches 7,294 states in the card's two
parts (7,168 in the chat, 126 in the pause and the halt) and finds no law broken in
any of them. It is kept small by what the model leaves out (§2.2: the diagnostics panel has no state, the billing banner is a local input rather than a read, and a later good send leaves the earlier system row alone); the legend, the paperclip's refusal and the two notices stay independent because the code lets each stand with the others. The model is read from the Kotlin
(`InteractScreen.kt`, `InteractViewModel.kt`, `ChatInputBarWithBubbles`,
`AgentShedNotice.kt`), not observed on a node: **nothing of §2.2 has been run
against an agent**, on 0.5 or on 0.6. `InteractShedTest`, `AgentShedWireTest`,
`RuntimeHoldTest` and `ChatTranscriptTagsTest` pin parts of it at unit level;
`InteractScreenDrawnTest` draws the whole page against a socket (the halt, the
pause, a history that failed, why Send is off).
Every `where:` is the card's reading of the agent's source; the 0.6 rows of §3
are read from the agent's provisional OpenAPI and shapes (unreleased) and the
node's source at eb88049b.

**Platforms.** All five. Interact is what CIRISAgent's five-platform gate leans
on, and `msg_agent_0` is the assertion it was missing.

**Not tested here.** The reasoning stream's ordering under reconnect (SSE resume
is not specified); the cell visualization's rendering (a canvas, not a tag
tree); the pause, its resume, the runtime note and the halt, which no flow drives
and which were not run against an agent (§2.3.2): `RuntimeHoldTest` and
`InteractScreenDrawnTest` are their only tests. What this screen draws while the
owner's stop stands is CSD-145's flow.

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
