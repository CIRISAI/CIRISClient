# CSD-146 — What holds now (the notice on every screen)

**CSD**: CSD-146 · **Standard**: CSD/5 (`FSD/CSD5.md`) · **Origin**: Eric, 2026-12-04: a card for the conditions a person must see whatever screen they are on, and "the client is responsible for making the resume accessible easily"; revived by the owner's decision of 2026-12-19, after CIRISConstitution ruled the construct (CIRISConstitution#251, registry draft 7)
**Reads with**: CSD-149 (the shell: the notice's place, under the top bar, and §6.3 item 13), CSD-145 (the stop in the top bar, and §3.2, the owner's signed stop and resume), CSD-010 (Interact, while the agent is stopped), CSD-067 and CSD-003 (the accord halt), CSD-134 (rings and the call bar)
**Placed**: in the shell, under the top bar, on every screen, outside every card (CSD-149 §2.1, 2). **No screen of its own.**
**Flow**: none yet (§5).

```yaml csd:stage
stage: building
owner: CIRISClient
```

> **What is built.** `notice_stop`, in the destinations shell's place for the notice
> (CIRISClient#543), the app's one shell since CIRISClient#547. The other three kinds are declared in §2.1 with
> what each would read; none is drawn (§2.1, §6.3).

## 1. Mission (why)

**Whatever screen you are on, you can see what holds your AI assistant or your node
right now, and, if the way out is yours, take it in one step. A notice is drawn only
from an answer that says the state holds, and never from a guess.**

An owner's stop holds until that owner clears it, in every layout and across restarts
(CSD-145 §3.2). Today nothing outside Interact says so: a person in Chats or People
whose AI assistant is stopped sees messages go unanswered and nothing that says why,
and an owner who cannot find the way to resume has an AI assistant that is off for
good. Serves **Transparency** (the true state is in front of the person, CC 4.5.13)
and **Autonomy** (the owner's own stop is theirs to lift, in one step).

**Falsifiable:** with the agent's conditions read answering `stopped_by_owner`, every
screen of the destinations shell draws `notice_stop` within one read; with the list
empty, nothing is drawn; with the read failed or refused, nothing is drawn and no line
says "nothing holds".

## 2. Surface (what)

The notice is not a screen, so it has no `csd:surface`; it is the shell's (CSD-149
§2.1, 2). What the ruling fixes (registry draft 7, CC `csd/CSD.md` §5.2, `FSD/CSD5.md`
draft 7), and this card takes as written:

* A `notice_<kind>` is a standing state that the shell draws on every screen, outside
  every card. Its kind is `halt`, `stop` (an owner's stop), `call` (a ringing call)
  or `update`.
* A notice is present only while the answer it is drawn from says the state holds
  (L3). Its absence says nothing: a failed read draws no notice and no "all clear".
* A control in a notice is an Action, bound by L5, L6 and L12.
* A standing state is an answer and never context: it can begin while a screen is
  open, so the notice reads it again while the shell is drawn.
* Resuming after an owner's stop is one step. The stop and its clearing sign no row,
  and a write that signs no row is confirmed only when it cannot be undone (L6); a
  clearing is undone by stopping again, so the resume asks no confirm.

### 2.1 The four kinds, and what each reads today

| Kind | What it says | The read today | Drawn |
|---|---|---|---|
| `stop` | the AI assistant on this device is stopped, and stays stopped until its owner resumes it | `GET {agent}/v1/agent/conditions`, an entry of `kind: stopped_by_owner` (§3, row 1). Served by the agent; the client did not call it before this card | **yes**, under the variant, where an AI assistant is attached (`mode = agent`). A device with no AI assistant has no owner's stop to read |
| `halt` | an accord halt is in force | `GET {node}/v1/accord/halt-status` (`halted: true`), which the Accord screen already reads (`AccordViewModel`); the agent also reports `accord_halt` on its health and `halted` in its conditions | **no.** The read exists; drawing a second notice beside the stop needs the order of several notices, which the ruling leaves open (CSD-149 §6.3, 13). Gap `notice-halt-not-drawn` |
| `call` | a call is ringing | `GET {node}/v1/calls/ringing` and its event stream (`calls/Ringing.kt`); CSD-134's ring banner already draws it over every screen, in both shells | **no**, for the same reason; the ring banner stays as it is. Gap `notice-call-not-drawn` |
| `update` | a newer build of this app is available | **none.** No route answers "a newer build exists for this device": `GET /v1/builds/{version}` looks a build up by a version the caller already names | **no**, and never invented. Gap `notice-update-no-read` |

CSD-149 §2.1, 2 builds the place for `notice_stop` first (the ruling's order) and so
that it needs none of the three open questions: one notice has no order, it is given
no control that puts it away, and it sends no operating-system notification.

### 2.2 `notice_stop`

A line under the top bar, on every screen of the destinations shell, while the
conditions read lists `stopped_by_owner`: "Your AI assistant on this device is stopped.
It stays stopped until its owner resumes it." The notice draws neither
`by` nor `reason` (CSD-145 §3.2, row 5). It is not dismissed, it has no order, and it
sends no notification (CSD-149 §6.3, 13).

**Resume**, one press, no confirm (L6, above), is offered only to the owner: the
conditions read gives `by` to the owner's session and `null` to any other (CSD-145
§3.2, row 5), so a non-null `by` is the read's own word that the reader may resume
(L5). The press composes the resume on this device's node and posts it to the agent
unchanged (§3, rows 2 and 3), then reads the conditions again. While it is out the
notice says "Resuming your AI assistant…" and has no button to press a second time,
and it goes on saying so once the agent has taken the resume, until the read after
it says whether the stop still holds. A refusal, at the node or at the agent, is said
in a line under the notice by its own sentence, the one its id names (CSD-145 §3.2),
and the notice stays, because the read still says the stop holds; a refusal with no
id, or one there are no words for, is "Your AI assistant was not resumed. Nothing
changed.", and so is a press this device never signed. No answer from the agent is no
refusal, since it may have taken the resume: "No answer came back, so it isn't known
whether your AI assistant was resumed."

### 2.3 CSD/5, the notice

```yaml csd:inputs
# The notice is the shell's, drawn outside every card (CSD-149 §2.1, 2). `mode` decides whether there is an agent whose
# conditions can be read.
context: [mode]
# A device with no AI assistant has no owner's stop to read, so the notice ends there on purpose (CSD/5 L14).
terminal: "mode = node"
terminal_why: "CSD-146 section 2.1: an owner's stop is the agent's; with no AI assistant attached there is no conditions read and nothing to draw or press"
local:
  # Set by the press's answer: a refusal, drawn by the sentence of its id. It stays until the next press, or until the
  # read says that the stop no longer holds.
  refused: {type: bool, lives_while: "resume = done"}
reads:
  # GET /v1/agent/conditions on the agent, with the session (CSD-145 §3.2, row 5). `stopped`: an entry of kind
  # stopped_by_owner is listed. `owner`: that entry's `by` is not null, which the agent gives the owner's session only.
  # Read while the shell is drawn and again after every press.
  conditions:
    via: {verb: GET, path: /v1/agent/conditions}
    of: []
    carries:
      stopped: {type: bool, facet: data}
      owner: {type: bool, facet: data}
writes:
  # The owner's resume: composed by this device's node, POST /v1/self/emergency-shutdown/resume/compose, and posted to
  # the agent unchanged, POST /v1/emergency/resume (CSD-145 §3.2, rows 2 and 4). No row on the node. Undone by
  # stopping again, so no confirm (L6).
  resume:
    sends: []
    via: {verb: POST, path: /v1/emergency/resume}
    row: null
    confirm: false
    in_flight: true
    observed_by: conditions
defs:
  stopped_now: "mode = agent and conditions = ok and conditions.stopped"
```

```yaml csd:view
flow: notice
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/shell/NoticePlace.kt
instances:
  # The notice itself: present only while the read says the stop holds (L3). Its shell tag is `notice_stop`
  # (registry draft 7's `notice` prefix), which no instance derives (§6.4); `was` ties it to this instance.
  - {id: stop, primitive: FieldRow, present: stopped_now, was: notice_stop}
  # "Resuming your AI assistant…", in the button's place. The model draws nothing while the read after a press is out;
  # the app keeps the notice and this line until that read answers, so an accepted resume never offers the button again.
  - {id: resuming, primitive: FieldRow, present: "stopped_now and resume = pending"}
  - {id: not_resumed, primitive: FieldRow, present: "stopped_now and (resume = failed or (resume = done and refused))"}
```

```yaml csd:acts
acts:
  # The notice asks by itself when the shell is drawn, and again every 10 s while it is (a standing state can begin
  # while a screen is open). Neither is a control.
  - {id: load, present: "mode = agent and conditions = idle", effect: [{ask: conditions}]}
  - {id: poll, present: "mode = agent and conditions in [ok, failed]", effect: [{ask: conditions}]}
  - id: resume
    present: "stopped_now and conditions.owner and resume != pending"
    effect:
      - issue: resume
        on_ok: [{set: {refused: false}}, {ask: conditions}]
        on_refused: [{set: {refused: true}}, {ask: conditions}]
        on_fail: [{set: {refused: false}}, {ask: conditions}]
```

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:agent_stopped_by_owner
    use: display-only
    type: bool
    example: "true"
    renders: "the notice under the top bar on every screen: your AI assistant on this device is stopped, and stays stopped until its owner resumes it"
    tag: "notice_stop"
  - ceg: x_private:agent_resume
    use: emit
    type: bool
    example: "POST /v1/emergency/resume {the node's composed RESUME}"
    renders: "Resume, for the owner only: one press, no confirm"
    tag: "btn_notice_resume"
```

```yaml csd:states
populated: {tag: "notice_stop", renders: "the conditions read lists stopped_by_owner: the notice, and Resume for the owner"}
empty:     {tag: "notice_stop", renders: "the read lists nothing that stops the agent: no notice is drawn"}
loading:   {tag: "notice_stop", renders: "before the first answer: no notice is drawn"}
error:     {tag: "notice_stop", renders: "the read failed or was refused: no notice is drawn, and no line says nothing holds (L3)"}
```

## 3. Contracts (who)

| # | value | endpoint | owner | state |
|---|---|---|---|---|
| 1 | what holds the agent | `GET {agent}/v1/agent/conditions`, with the session → `{revision, agent, conditions: [{kind, since, by, reason}]}`, unwrapped | CIRISAgent | served (CIRISAgent `routes/agent.py` `get_conditions`, any valid session; on the held allowlist, so it answers while the agent is stopped). `kind` is `stopped_by_owner`, `paused`, `halted` or `setup_incomplete`. `by` and `reason` of the owner's stop go to the owner's session only. The notice reads `stopped_by_owner` and whether its `by` is set, and the `agent` member as the resume's target. Run on this device: §5 |
| 2 | compose the owner's resume | `POST {node}/v1/self/emergency-shutdown/resume/compose`, body `{target_agent_id}` = row 1's `agent`, with the session | CIRISServer | served (0.7.2 `src/emergency_compose.rs`): loopback caller, the owner's own session, the owner's key on this node; answers the signed `RESUME` command. Refusals as CSD-145 §3.2, row 1 |
| 3 | resume the agent | `POST {agent}/v1/emergency/resume`, body row 2's answer unchanged | CIRISAgent | served (CIRISAgent `routes/emergency.py`): 409 `emergency.not_stopped` when nothing is stopped; the other refusals are CSD-145 §3.2's table |
| 4 | is a halt in force | `GET {node}/v1/accord/halt-status` | CIRISServer | served, read by the Accord screen; not read by the notice (§2.1) |
| 5 | is a call ringing | `GET {node}/v1/calls/ringing` and its stream | CIRISServer | served, read by CSD-134's ring banner; not read by the notice (§2.1) |
| 6 | is a newer build available | none | n/a | **no route** (§2.1) |

## 4. Flow (how)

1. The destinations shell is drawn (every app's shell since CIRISClient#547) with an AI
   assistant attached: the notice reads the conditions, then again every 10 seconds
   while the shell is drawn.
2. The answer lists `stopped_by_owner`: `notice_stop` is drawn, with Resume when the
   reader is the owner.
3. Resume: row 2, then row 3, then the read again, and "Resuming your AI assistant…"
   with no button until that read answers. The notice goes when the read no
   longer lists the stop; a refusal leaves it, with the refusal's sentence, and no
   answer leaves it, saying that it isn't known.

## 5. QA plan

| Case | Expectation |
|---|---|
| the read lists `stopped_by_owner`, the owner's session | `notice_stop` and `btn_notice_resume` on every screen of the destinations shell |
| the same, another session (`by` null) | `notice_stop`, no Resume |
| the read lists nothing, or only `paused`, `halted`, `setup_incomplete` | no notice |
| the read fails, or answers 401 | no notice, and no line saying nothing holds |
| Resume, accepted | the read again; the notice goes when the stop no longer holds |
| Resume, while it is out, and once it was taken until the read answers | "Resuming your AI assistant…"; no Resume to press again |
| Resume, refused | the sentence of the refusal's id; with no id, or one nobody has words for, "Your AI assistant was not resumed. Nothing changed."; the notice stays, with Resume |
| Resume, this device doesn't answer the compose | "Your AI assistant was not resumed. Nothing changed."; the notice stays, with Resume |
| Resume, the AI assistant doesn't answer | "No answer came back, so it isn't known whether your AI assistant was resumed."; the notice stays, with Resume |
| arm A (no variant) | no notice, no read of the conditions |

`DestinationsShellTest`'s neighbour, `NoticeStopTest` (desktopTest), holds the first
five against the read's own shape, and which sentence each answer to Resume gets;
`NoticePlaceDrawnTest` draws the press, from the button to the read after it. A local
run on this device's agent is recorded in the PR that builds this.

## 6. Delta: card vs code vs registry

### 6.1 What the code does today

* `NoticePlace.kt` draws `notice_stop` in the destinations shell's place for the
  notice, from row 1, with Resume through rows 2 and 3.
* The old grid of circles and tabs, which drew no notice, was deleted in phase 2
  of CIRISClient#547, so the notice's place is in every shell the app draws.
* The halt and the ring are drawn by their own screens and banner, as before.

```yaml csd:code_gaps
- id: notice-halt-not-drawn
  card: 'the notice names an accord halt on every screen while halt-status says halted'
  code: 'the halt is drawn on the Accord screen only; the notice draws the owner''s stop alone until the order of several notices is ruled (CSD-149 §6.3, 13)'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/shell/NoticePlace.kt
  open_until: 'notice_halt'
  blocked_on: 'CIRISConstitution#251'
- id: notice-call-not-drawn
  card: 'a ringing call is a notice'
  code: 'CSD-134''s ring banner draws a ring over every screen in both shells; the notice place does not take it until the order is ruled'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/shell/NoticePlace.kt
  open_until: 'notice_call'
  blocked_on: 'CIRISConstitution#251'
- id: notice-update-no-read
  card: 'a newer build of this app is a notice'
  code: 'no route says a newer build exists for this device, so nothing is drawn'
  issue: 'CIRISClient#722'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/shell/NoticePlace.kt
  open_until: 'notice_update'
  blocked_on: 'CIRISServer'
```

### 6.2 What the ruling leaves open (CSD-149 §6.3, 13)

Each stays open here, and nothing in this card guesses at it:

* the order when several notices hold (so the halt and the ring are not drawn here);
* whether a person may put a notice away, and whether it returns;
* what an operating-system notification or a lock screen may carry.

**Decides: CIRISConstitution** (CIRISConstitution#251 stays open for them).

### 6.3 Open

* **A device with no AI assistant.** An owner's stop is the agent's; a node alone has
  none to read. Whether a node-only device has standing states of its own for this
  place (its own halt aside) is not asked of the registry yet. **Decides: the client
  lead.**
* **An update read.** No server route says a newer build exists for this device. To
  ask of CIRISServer, not filed.

### 6.4 What the standards could not say

| # | What was awkward | Who would change it |
|---|---|---|
| 1 | The shell's `notice_<kind>` tag is derived by no instance: the grammar derives a tag from a primitive's prefix, and `notice` is the shell's. The model's names for the notice's rows are its own (CSD-149 §6.5, 8, the same for `destination`) | CIRISConstitution (the registry) |
| 2 | A notice is drawn outside every card, so no card's walk holds the notice rule (`FSD/CSD5.md`, draft 7); this card models the notice as if it were a card, over the one read it is drawn from | CSD/5, in this repo |
