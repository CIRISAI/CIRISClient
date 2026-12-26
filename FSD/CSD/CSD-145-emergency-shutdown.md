# CSD-145 — Stop everything (stop the assistant on this device)

**CSD**: CSD-145 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (§2.3) · **Origin**: CIRISServer's v62 trust-root audit (2026-11-21); Eric, 2026-12-05: *"That is the correct stop everything for client, the client held stop is when stopping a remote agent via this nodes signer and is a server feature we do not need for day 0."* and *"Owner stop is in the UI (stop everything) and needs to work"*; the confirm sheet stays (Eric, 2026-12-05, which replaces the one-press ruling of 2026-12-02 for this control)
**Reads with**: CSD-010 (Interact: the pause, a different act), CSD-024 (Runtime), CSD-067 and CSD-003 (the accord halt, another act), CSD-146 (conditions notice)
**Placed**: the shell's top bar, in every circle and tab (`btn_stop_everything`), opening `StopSheet`. **No screen of its own** (§2).
**Flow**: none in `testing/`. CIRISAgent's five-platform gate presses it as the last step of each leg and checks from outside that the agent stopped (desktop measured on agent d2b65ab8, 2026-12-05, §3).

```yaml csd:stage
stage: sketched
day_one: true
owner: CIRISClient
```

> **Day zero is the stop as built.** "Stop everything" asks the assistant on
> this device to shut down, with the owner's session, behind one confirm. The
> signed stop that holds across a restart, with its resume, is for stopping a
> REMOTE agent through this node's signer. It is a server feature, not this
> card's and not day zero (§2.4, §3.2).

## 1. Mission (why)

**A person whose assistant runs on this device can stop it from any screen, with
one confirm, and is told the truth about whether it stopped.**

The control is always in the same place, so it is there when it is needed. The
app says "stopped" only from the assistant's own answer, never from the press
alone. Serves **Autonomy** (the person's own assistant answers to them) and
**Transparency** (stopped or still running, as the assistant says).

**Falsifiable:** with an assistant on this device and the owner signed in, the
press and its confirm leave the assistant's health read unanswered within a few
seconds on desktop, and the sheet says it stopped; a refused press leaves it
running and the sheet says it was not stopped.

## 2. Surface (what)

The control is part of the shell, not a screen, so there is no `csd:surface` the
checker can resolve; the block below is plain `yaml` for that reason (CSD-146's
and CSD-108's precedent).

```yaml
surface: null
placed: the top bar of the app shell (every circle, every tab), opening StopSheet
```

### 2.1 The stop

1. **Stop everything** in the top bar opens the sheet. On an assistant install
   (the probed `ClientMode.isAgent`) it is a confirm with two facts: what is
   asked (the assistant shuts down now) and what stays (files, circles and every
   record). Cancel closes it and sends nothing.
2. The confirm sends the assistant's system shutdown with the session
   (`POST {agent}/v1/system/shutdown`, §3 row 1). While it is in flight the sheet
   says so and offers no confirm and no cancel.
3. After the answer the sheet **stays open** and asks the assistant again through
   the health read the app already makes (`GET /v1/system/health`, §3 row 2):
   * accepted, and then nobody is found by any read over 5 s: **stopped** ("Your
     assistant has stopped.");
   * accepted, and the last health read is answered by it: **asked**, not stopped
     ("Your assistant was asked to stop and is still answering. Press again if it
     keeps running.");
   * refused, or no answer to the press: **not stopped** (today's
     `nav.stop.not_confirmed`).
   * pressed again with no answer, after a stop that was accepted: what became of the
     first one is asked, as above, and said where it has ended or is ending. Otherwise
     the second press is not confirmed.
   * accepted, and the last read told nothing: **unclear** ("The stop was accepted,
     but this device can't tell whether your AI assistant has ended."), with
     *Look again*, which asks the health and sends nothing a second time.
   * accepted, and the last read says `SHUTDOWN`: **still ending** ("Your AI assistant
     is still shutting down."), with *Look again* as well.
   Close is offered on all five. While it is being checked the sheet says
   "Stopping..." over a moving line, and that the assistant was asked.

   **What each answer proves** (`StopEvidence.kt`; server at 0.7.8, assistant at
   v3.1.2-stable). "Stopped" is never a guess: what can't be told apart is unclear.

   | answer | where it is made | read as |
   |---|---|---|
   | connection refused | an embedded node ends with its assistant (§3.1 row 2, measured on desktop) | nobody |
   | connection taken and dropped without an answer | an assistant that is ending (measured below) | nothing |
   | 200, `agent: {folded: true, reachable: false}` | `src/health.rs` `folded_health`: the assistant refused the connection, or answered with an error, or took over 3 s, or was unreadable | not told apart: the assistant is asked through the node (`GET /v1/agent/conditions`, which the node passes on), and that answer decides |
   | 502 with `proxy.agent_not_answering` | `src/proxy.rs` `agent_not_answering`: the node's own word, when the connection to the assistant failed | nobody |
   | 502 with `proxy.agent_answer_not_passed` | `src/proxy.rs`: the assistant did answer | nothing |
   | any other 5xx, a 503 of a starting or resuming assistant with it | the assistant itself (`routes/system/helpers.py`, "Runtime not available") | nothing |
   | 404 | not of a node: it always serves its health (`src/health.rs` `router_with_brain`) | nothing |
   | 401, 403, 423, 429, an answer that can't be read | this sign-in, or this app's own pace | nothing |
   | no answer in time, no network, no name | the way there, or a port that something still holds | nothing |
   | 200 with a cognitive state, or `reachable: true` | the assistant answered the node | it runs |
   | 200 with `SHUTDOWN` | the assistant answered: it is ending, and has not ended. This stop is forced, so there is nothing to negotiate: `execute_shutdown` arms the emergency stop with a grace of 5 s (`routes/system/helpers.py`) | ending (until 0.8 this was read as stopped) |
   | 200 that says nothing of an assistant | `folded: false` | nothing |

   **Why 5 s** (`STOP_REFUSALS_APART_MS`). Measured on a fast computer, assistant 3.1.2
   with server 0.7.8, one run each, in seconds after the stop. This stop is the forced one.

   | | forced, idle | forced, thinking with a slow model | not forced, idle |
   |---|---|---|---|
   | `cognitive_state: shutdown` | never: `work` to the end | never | 0.1 |
   | `status` critical or degraded | 2.0 | 2.0 | about 5 |
   | the node's port refuses | 2.3 | 4.4 | 5.2 |
   | the assistant takes a connection and drops it | 2.6 | 4.9 | 5.5 |
   | the process has ended | 3.4 | 6.4 | 6.5 |

   So the port refuses up to 2.1 s before the end, and a small computer is slower: the
   refusals that say "stopped" lie at least 5 s apart, with nothing else between them. One
   read took 2.3 s, so a slow one is no sign of anything. `status` is never judged by, and
   "Stopping..." does not wait for `SHUTDOWN`: it stands from the accepted stop until it is
   known or the time is up, also while the health says `work`. The time is 20 s
   (`STOP_ASKED_FOR_MS`), so a port that first refuses at 12 s still comes to "stopped".

   **A message the assistant was still answering** gets a 500 when the stop comes. The chat
   says then that it was stopped (`mobile.interact_send_stopped`), and not that something
   went wrong.

   **Two limits.** A refused connection proves that the device's own port is closed. On
   a computer the assistant runs in that same process; if the device ran as a separate
   process and fell over by itself, the sheet would still say "stopped". And an older
   device without the reason id gives "can't tell" where the sheet used to say "stopped".

   **It is always the forced one.** The confirm sends `force: true`, and nothing in the
   app asks for a shutdown without it (`InteractStopOutcomeTest`): the unused bar on the
   AI assistant's page that did is gone.
4. **What a stop on a computer also stops.** On desktop the device's node runs in
   the assistant's process, so the node goes with it: the app loses this device
   as well as the assistant until it is opened again. The "what stays" fact says
   so on desktop (§2.2), and what is asked says that opening the app again
   starts it. On a phone the runtime is embedded and the process does
   not end; what the route does there is unmeasured (§6.3).
5. **It does not outlast a restart.** Opening the app again starts the assistant.
   That is this control's nature, not a defect; the stop that holds is §2.4's.

**Who sees it.** The control is offered only to a session that can stop the
assistant. The assistant's shutdown asks for an administrator, so an observer's
session gets no control where an assistant runs (`stopOffered`). What the session
may do is this device's own word, the `role` of `GET /v1/auth/me`, asked when a
session begins. While that isn't known (no answer yet, or a failed read) the
control stays: it is better refused once than missing for its owner when it is
needed, and a refused press is still drawn as not stopped. On an install with no
assistant the sheet says nothing is running for you (`stop_nothing_running`),
and the button stays where it always is, for every session.

**Which assistant.** The stop goes to the device the app is connected to. While that isn't this one, the sheet names it
in its first fact: "The AI assistant on {name} shuts down now." (`stop_fact_1`).

### 2.2 What the person is told

Keys under `nav.stop.*`; English only until the pipeline runs.

| key | English | state |
|---|---|---|
| `nav.stop_everything` | Stop everything | exists |
| `nav.stop.title` | Stop everything? | exists |
| `nav.stop.fact_what_ask` | Your AI assistant on this device shuts down now. Opening the app again starts it. | built (CC's reading, §6.2: say plainly that a restart brings it back) |
| `nav.stop.fact_keeps` | Your files, your circles and every record stay exactly as they are. | exists |
| `nav.stop.fact_keeps_desktop` | Your files, your circles and every record stay. This device goes offline with your AI assistant until you open the app again. | built, desktop only |
| `nav.stop.stopped` | Your AI assistant has stopped. Open the app again to start it. | built |
| `nav.stop.still_running` | Your AI assistant was asked to stop and is still answering. Press again if it keeps running. | built |
| `nav.stop.sent` | Your AI assistant was asked to shut down. Checking that it has… | built: the line while the health read is asked again, with no Close |
| `nav.stop.still_ending` | Your AI assistant is still shutting down. | built |
| `nav.stop.unclear` | The stop was accepted, but this device can't tell whether your AI assistant has ended. | built |
| `nav.stop.not_confirmed` | This app could not confirm that your AI assistant was asked to shut down. It may still be running. | exists |
| `nav.stop.nothing_body` | No assistant is thinking or acting on this device, so there is nothing to stop. … | exists |

### 2.3 CSD/5, the sheet

The sheet is `StopSheet.kt`, a `ConfirmSheet` with `tagPrefix` `stop` on an
assistant install and a plain "nothing is running" sheet otherwise. Its write
puts no row on the node, so `row: null`. The confirm is the card's (Eric,
2026-12-05). The `shut_down` and `still_running` instances are the re-read of
§2.1 step 3 (`InteractViewModel.rereadAfterStop`): the health read is asked once
a second for up to 20 s, and what each answer proves is §2.1's table. Nobody found
by any read over 5 s is stopped. Still running is said only where the last read was
answered by it. A read can take the whole time by itself, so after one that found
nobody it is asked on until that is settled. Until 0.8 (0.7.2 and before) the
sheet could say "still answering" of an assistant that had stopped, and "stopped"
after two failed reads of any kind. `sent` is drawn only
while that runs.

```yaml csd:inputs
context: [mode]
local:
  opened:  {type: bool}
  refused: {type: bool, lives_while: opened}
reads:
  # GET /v1/system/health on the agent: asked through the node (InteractViewModel.rereadAfterStop, getNodeHealth). After an
  # accepted stop on desktop it stops answering (health = failed). `shut_down`: the node that outlives it says that it can't
  # reach it, asked through GET /v1/agent/conditions (502 proxy.agent_not_answering). Asked again after an accepted press.
  health:
    via: {verb: GET, path: /v1/system/health}
    of: []
    carries:
      shut_down: {type: bool}
      # The last read told nothing: refused to this person, or failed on this side.
      unclear: {type: bool, facet: data}
      # It answers that it is shutting down.
      ending: {type: bool, facet: data}
    where:
      - "not (health.shut_down and health.unclear)"
      - "not (health.ending and (health.shut_down or health.unclear))"
writes:
  # The agent's own system shutdown, posted from the confirm with the session. No row on the node. A stop (registry draft 7):
  # its control is in the shell's top bar on every surface, so the person reaches it without choosing to go to it
  # (`reach: landing`), and a restart undoes it, so it is confirmed (CC 4.5.13; Eric, 2026-12-05).
  stop:
    sends: []
    via: {verb: POST, path: /v1/system/shutdown}
    row: null
    reach: landing
    confirm: true
    in_flight: true
    observed_by: health
```

```yaml csd:view
flow: stop
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/shell/StopSheet.kt
instances:
  - id: confirm
    primitive: ConfirmSheet
    while: "opened and mode = agent"
    shows: []
    was: [sheet_stop, stop_fact_1, stop_fact_2, stop_fact_3, stop_note, btn_stop_confirm, btn_stop_cancel]
    was_why: "the gate expands the sheet's tagPrefix `stop` into these seven; the sheet draws two facts and a confirm and cancel, and the other tags are the template's"
    confirm:
      - issue: stop
        on_ok:      [{set: {refused: false}}, {ask: health}]
        on_refused: [{set: {refused: true}}, {ask: health}]
        on_fail:    [{set: {refused: false}}, {ask: health}]
  - {id: sending, primitive: FieldRow, present: "opened and mode = agent and stop = pending", was: state_stop_sending}
  - {id: sent, primitive: FieldRow, present: "opened and mode = agent and stop = done and not refused", was: state_stop_sent}
  - {id: not_confirmed, primitive: FieldRow, present: "opened and mode = agent and (stop = failed or (stop = done and refused))", was: state_stop_not_confirmed}
  # What the agent's health says after an accepted press: nobody there is stopped; an answer of its own is
  # still running (section 2.1's table). The Kotlin draws one line at a time: `sent` while the health is asked again, then one of
  # these two. The guard above keeps `sent` beside them.
  - {id: shut_down, primitive: FieldRow, present: "opened and mode = agent and stop = done and not refused and (health = failed or (health = ok and health.shut_down))", was: state_stop_stopped}
  - {id: still_running, primitive: FieldRow, of: health, present: "opened and mode = agent and stop = done and not refused and health = ok and not health.shut_down and not health.unclear and not health.ending", was: state_stop_still_running}
  - {id: still_ending, primitive: FieldRow, of: health, present: "opened and mode = agent and stop = done and not refused and health = ok and health.ending", was: state_stop_still_ending}
  - {id: unclear, primitive: FieldRow, of: health, present: "opened and mode = agent and stop = done and not refused and health = ok and health.unclear", was: state_stop_unclear}
  - {id: nothing_running, primitive: FieldRow, present: "opened and mode = node", was: stop_nothing_running}
```

```yaml csd:acts
acts:
  - {id: show, present: "not opened", effect: [{set: {opened: true}}, {open: confirm}]}
  - {id: close, present: "opened and mode = agent and stop in [done, failed]", effect: [{drop: [stop, health]}, {set: {opened: false}}], was: btn_stop_close}
  - {id: check_again, present: "opened and mode = agent and stop = done and not refused and health = ok and (health.unclear or health.ending)", effect: [{ask: health}]}
  - {id: nothing_close, present: "opened and mode = node", effect: [{set: {opened: false}}]}
```

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:agent_stop
    use: emit
    type: unconfirmed
    example: "POST /v1/system/shutdown {reason, confirm, force}"
    renders: "Stop everything, after its confirm: asks the assistant on this device to shut down with the session; nothing is drawn as stopped until its health read says so"
    tag: "btn_stop_confirm"
  - ceg: x_private:agent_stop_result
    use: display-only
    type: unconfirmed
    example: "health: no answer"
    renders: "what the health read says after the press: stopped, still running, or not stopped when the press was refused or got no answer"
    tag: "state_stop_stopped"
```

```yaml csd:states
populated: {tag: "state_stop_stopped", renders: "after an accepted press the health read says the assistant stopped"}
empty:     {tag: "state_stop_still_running", renders: "after an accepted press the assistant still answers running"}
loading:   {tag: "state_stop_sending", renders: "the press is in flight: no confirm and no cancel"}
error:     {tag: "state_stop_not_confirmed", renders: "the press was refused or got no answer: not stopped"}
```

### 2.4 Not this card: the held stop of a remote agent

The signed stop (composed by a node's signer, verified by the agent, held across
a restart until the owner clears it, with a resume on the same control) is for
stopping a **remote** agent through this node's signer. Eric, 2026-12-05: a
server feature, not needed for day zero. §3.2 keeps what was read of its routes
so the work is not lost; a card for it is written when the server builds it.
None of it is a gap of this card.

The pause (CSD-010, CSD-024) and the accord halt (CSD-067) are different acts with
different ways out; this control borrows neither (CC 4.2.1.2 keeps them apart).

## 3. Contracts (who)

### 3.1 The stop as built

| # | value | endpoint | owner | state |
|---|---|---|---|---|
| 1 | stop the assistant | `POST {agent}/v1/system/shutdown`, body `{reason: "Emergency shutdown", confirm: true, force: true}`, with the session (`CIRISApiClient.emergencyShutdown`) | CIRISAgent | **measured on desktop** (CIRISAgent session, agent d2b65ab8 on the previous 0.6 server wheel, linux, mock model, scratch home, 2026-12-05): no session 401; an observer's session 403; the owner's session 200 with `shutdown_initiated: true`. The process ended 3.1 s after the 200 and the agent's port refused connections. In that layout the node runs in the agent's process, so the node's read API went down with it. A plain restart comes back with no conditions and answers: nothing holds. **Phones: not run** (the runtime is embedded; §6.3). |
| 2 | is it still running | `GET {agent}/v1/system/health` (`getNodeHealth`), open with no session | CIRISAgent | served. After an accepted stop on desktop it stops answering within about 5 s (connection refused). A health answer whose cognitive state is `SHUTDOWN` comes from an assistant that is ending and has not ended. |

### 3.2 Not day zero: the remote agent's signed stop (server feature)

Kept from the earlier draft of this card, read from source and the agent's
provisional branch, **not run**, and **not this card's** (§2.4). Rows 1 and 2
are CIRISServer 0.6 source (`src/emergency_compose.rs`, eb88049b); rows 3 to 6
are CIRISAgent's provisional account (`feat/m4-next-composite`, 2026-12-04).

| # | value | endpoint | owner | state |
|---|---|---|---|---|
| 1 | compose the owner's stop | `POST {node}/v1/self/emergency-shutdown/compose`, body `{reason, target_agent_id?, expires_at?}` (all three read from the handler); the app sends `reason` = `owner stops the agent` (until the node defaults it, §6.3) and, always, `target_agent_id` = the `agent` member of the agent's entry (row 5, or CSD-146's node read when it exists), unchanged | CIRISServer | **served on 0.6 (source), today:** the caller is loopback (checked first), the session is the owner's own (a delegated session is refused `community.author_signer_unavailable`), and the owner's key is held on this node. Answers 200 with the signed command (`command_id`, `command_type: SHUTDOWN_NOW`, `expires_at`, `issued_at`, `reason`, `signer_key_id`, `target_agent_id`, `signature`). Refusals (`{error, reason_id}`): 400 `emergency.compose.reason_required` (empty reason); 400 `emergency.compose.bad_expires_at` (the app sends none); 500 `emergency.compose.sign_failed`; 401 `auth.owner_gate.missing_bearer`, `auth.owner_gate.invalid_session`; 403 `auth.owner_gate.not_owner`, `auth.owner_gate.node_unowned`, `emergency.compose.delegated_session` (next wheel), `community.author_signer_unavailable` (a delegated session today, a node that does not hold the owner's key, or a key that cannot be opened now); 503 `auth.owner_gate.store_unavailable`, `auth.owner_gate.no_self_identity`. A caller that is not loopback is refused 403 with a plain-text body and **no reason id** (the app tells it from the JSON 403s by the missing `reason_id`). **Server owner's word, next wheel (not run):** a delegated session is refused 403 `emergency.compose.delegated_session`; neither route needs a body (the reasons default to "owner stops the agent" and "owner resumes the agent"); `target_agent_id` defaults to the agent the node carries when unsent (the app still sends it); the loopback refusal becomes JSON 403 `auth.loopback_only`. **The caller no longer needs to be loopback (owner session from anywhere): 0.6: pending (owner's decision, CIRISServer)** |
| 2 | compose the owner's resume | `POST {node}/v1/self/emergency-shutdown/resume/compose`, body `{target_agent_id}`, always (the same member as row 1); no `reason` | CIRISServer | **served on 0.6 (source), today:** the same gate, refusals and body as row 1 except that no reason is required: the node writes it ("owner resumes the agent"), so the one-step resume has no field. The agent refuses a resume with no target (row 4), so the app always sends it. Answers 200 with a command whose `command_type` is `RESUME`. The command type is inside the signed bytes: a stop is never replayed as a resume. The same next-wheel changes and the same pending decision as row 1 |
| 3 | stop the agent | `POST {agent}/v1/emergency/shutdown`, body the row 1 answer, unchanged | CIRISAgent | **unverified (CIRISAgent, provisional).** The command's `target_agent_id`, when present, must be this agent's key reference (else 403 `emergency.command_wrong_target`). A stop with no target is accepted. A command is accepted only if issued later than the last one the agent accepted (else 403 `emergency.command_replayed`). The signature is the authentication: no session header is needed, and the app does not rely on one. 200 `{data: {command_received, command_verified, shutdown_initiated, …}}`; the answer goes out first and the stop follows. The agent is not exited: its API stays up so a resume has a listener, and a restart comes back stopped. A repeat while a stop stands answers 200 with the first one's result. Refusals `{detail: {reason_id, message}}`, below |
| 4 | resume the agent | `POST {agent}/v1/emergency/resume`, body the row 2 answer, unchanged | CIRISAgent | **unverified (CIRISAgent, provisional).** 200 `{data: {command_received, command_verified, resumed_at, processor_resumed, conditions}}`. `conditions` is the full answer taken after the stop record was removed, so it no longer lists `stopped_by_owner`. `processor_resumed: false` means another hold stands (a pause, an accord halt; then listed in `conditions`) or no processor is bound, and **is not a failed resume**. Agent owner's word, provisional: after the 200 the stop is over; the app shows what `conditions` still lists and does not wait or poll for the processor. Refusals as row 3, plus 409 `emergency.not_stopped`. A resume names the one agent it restarts: with no target it is refused 403 `emergency.resume_needs_target` (CC 7.5.5 at v1.0-rc23-pre14 (4007c95d), ahead of this repo's pin; the sentences are quoted in §6.2. A stop with no target is accepted) |
| 5 | what holds the agent | `GET {agent}/v1/agent/conditions` (**CSD-146's notice reads it, under the destinations shell (CIRISClient#543), for `stopped_by_owner` and the `agent` member; the server's one read of the node and its agent, `GET /v1/self/conditions`, is 0.6: pending (CIRISServer)**) → `{agent, revision, conditions: [{kind, since, by, reason}]}` | CIRISAgent | **unverified (CIRISAgent, provisional).** A valid session is required (observer level is enough); without one it answers 401. Only `/v1/system/health` is open with no session. `agent` is the agent's key reference (ckt URN), null only if its engine is not up. `kind` is `stopped_by_owner`, `paused`, `halted` (reported only) or `setup_incomplete`. Read from the agent's record on disk, so it is right from the first request after a restart. Served while stopped. `by` and `reason` of the owner's stop and pause go to the owner's session only; any other session gets the members with value null (agent owner's word, provisional; "owner's session" is the session user id equal to the node owner's wa_id as the node reports it, and not the owner when that read fails). The app reads `kind = stopped_by_owner` and `since`, and draws neither `by` nor `reason` |
| 6 | every other agent route while stopped | any agent route outside the allowlist | CIRISAgent | **unverified (CIRISAgent, provisional).** Answers **423** `{detail: {kind: "stopped_by_owner", message, since}}` **only to a request with a valid session**; no session or a bad token gets the ordinary 401 with nothing about the stop. `GET /v1/setup/status` keeps answering while stopped. The allowlist is `/v1/auth*`, `/v1/system/health`, `/v1/agent/conditions`, `/emergency*`, `/v1/emergency*` and `/v1/system/local-shutdown`. A 423 whose `detail.kind` is anything else (an accord halt's `accord_halt_in_effect:<id>`, an unclaimed node's `node_unclaimed`) is not this card's |

**How the app reads the 423.** The API layer reads a 423 whose `detail.kind` is
exactly `stopped_by_owner` as a typed outcome, not as a generic failure, and
whatever screen asked is told the agent is stopped. The stopped state therefore draws after sign-in; before it, nothing says stopped. The typed outcome is a
**prompt to ask row 5**, never the state itself: the app draws stopped only from
row 5's answer, and a 423 with another kind, or no `kind`, changes nothing here.

**Refusals, and the sentence the app draws for each** (agent ids from rows 3 and 4,
read in agent 3.1.1, `routes/emergency.py`; compose ids from rows 1 and 2). The key
is the id itself (`emergency.not_stopped`), in every language. CSD-146's notice draws
them for the resume; the stop of this card sends none of these commands. The two ids
that only the signed stop can get (`shutdown_service_unavailable`, `shutdown_failed`)
have no sentence in the bundle until something sends one.

| id | status | sentence |
|---|---|---|
| `emergency.compose.reason_required` | 400 | Say why you are stopping your AI assistant. |
| `emergency.compose.bad_expires_at` | 400 | Choose an end time later than now. |
| `emergency.compose.delegated_session` | 403 | Only the owner can stop or resume their AI assistant; a delegated session can't. |
| `emergency.compose.sign_failed` | 500 | Your key did not sign, so nothing was sent. |
| `emergency.invalid_command_type` | 400 | Your AI assistant doesn't know this kind of command. Nothing changed. |
| `emergency.command_stale` | 403 | The command was too old when it reached your AI assistant. Try again to send a new one. |
| `emergency.command_from_future` | 403 | The command is dated later than your AI assistant's clock. Check the date and time on this device. |
| `emergency.command_expired` | 403 | The command's time ran out before your AI assistant took it. Try again to send a new one. |
| `emergency.accord_holder_uses_halt` | 403 | An accord holder can't stop or resume an AI assistant this way. The accord halt is for that. |
| `emergency.signer_record_not_held` | 403 | Your AI assistant doesn't have the record of the key that signed this command yet. Try again later. |
| `emergency.signer_not_valid` | 403 | The key that signed this command isn't valid now. Nothing changed. |
| `emergency.bad_signature` | 403 | The command's signature doesn't match. Nothing changed. |
| `emergency.signer_not_owner` | 403 | Only this AI assistant's owner can stop or resume it. This command was signed by someone else. |
| `emergency.engine_unavailable` | 503 | Your AI assistant can't check the command right now. Try again in a moment. |
| `emergency.shutdown_service_unavailable` | 503 | none yet: the signed stop is not built |
| `emergency.shutdown_failed` | 500 | none yet: the signed stop is not built |
| `emergency.not_stopped` | 409 | Your AI assistant isn't stopped, so there is nothing to resume. |
| `emergency.resume_failed` | 500 | Your AI assistant tried to start again and failed. |
| `emergency.command_replayed` | 403 | Your AI assistant has already acted on a newer command. Try again to send a new one. |
| `emergency.command_wrong_target` | 403 | This command was for a different AI assistant. Nothing changed. |
| `emergency.resume_needs_target` | 403 | The command didn't say which AI assistant to resume. Nothing changed. |

The other answers to a resume, as the notice draws them (`notResumedKey`): a 401 is
`auth.session_expired`; `auth.owner_gate.not_owner` is `auth.not_the_owner`, which says the
same as the gate's own sentence; `community.author_signer_unavailable`,
`auth.loopback_only` and `auth.owner_gate.store_unavailable` have a sentence under their
own id; `auth.owner_gate.node_unowned`, `auth.owner_gate.no_self_identity`, an answer with
no id and an id nobody has words for are "Your AI assistant was not resumed. Nothing
changed."; no answer to the compose is the same sentence, since nothing was sent to the
assistant, and no answer to the resume itself says that it isn't known. A 404 on the
conditions read is `not_on_this_node`, not a refusal. The reason of a stop is a fixed
English value inside signed bytes; CSD-146 does not draw it as a sentence.

**Nothing in the node's source says what row, if any, the stop puts down.** The
compose handler logs that a command was composed and signed; the agent writes
its own audit entry on a verified command. Neither is a CEG row, which is why
the draft's writes are `row: null`.

| value | endpoint | owner | state |
|---|---|---|---|
| what holds the node and its agent, in one read | `GET /v1/self/conditions` and the `conditions` event | CIRISServer | **0.6: pending (CIRISServer).** CSD-146 §3 owns the shape; the server owner's answer (2026-12-04) is that each agent-scoped entry carries `agent`, the agent's ckt URN, the value both compose routes take as `target_agent_id`. Until the read exists this card takes the target from row 5's `agent` member; the app never derives it |
| the stop on 0.5.x | none | n/a | **0.6: pending (CIRISServer)** for a node without `edition`: the compose routes are not there. See §6.1 for what the control does today |

## 4. Flow (how)

One device running an assistant with its node (desktop), the owner signed in.
**Driven by CIRISAgent's five-platform gate as the last step of each leg; desktop
measured (§3.1), phones not yet.**

1. From any screen press Stop everything. The sheet names what is asked and what stays; press Cancel and nothing is sent.
2. Press it again and confirm. The sheet says it is sending, with no confirm or cancel.
3. Within about 5 s the health read gets no answer: the sheet says the assistant has stopped. From outside, the agent's port refuses connections.
4. As an observer session: the top bar has no Stop everything. A press sent before this device had said who is signed in is answered 403 and the sheet says it was not stopped. The assistant keeps answering.
5. On an install with no assistant the sheet says nothing is running for you.

## 5. QA plan

`commonTest`: the confirm sends nothing until pressed; a refused shutdown (403) and
a thrown call draw `not_confirmed`, never `sent` or `stopped`; after an accepted
press the health re-read draws `stopped` on nobody there over 5 s,
`still_running` on an answer of its own, `still_ending` on `SHUTDOWN`, `unclear` on the rest; the sheet never says stopped from the press
alone. `StopOfferedTest`: an observer's session has no control where an assistant
runs, every other has, and so has one whose role isn't known. Live: CIRISAgent's gate (§4) on all five platforms, claiming only the
platforms it has run. **CSD/5:** the gated blocks of §2.3 (flow `stop`,
`StopSheet.kt`), all of them drawn.

## 6. Delta: card vs code vs CC

### 6.1 What the code does today

* **The control.** `btn_stop_everything` in the top bar of every destination (`DestinationsShell.kt`, `NavTags.STOP_TAG`), for a session that can stop the assistant (`stopOffered`), opens `StopSheet`; on an assistant install a confirm (`btn_stop_confirm`, `btn_stop_cancel`, `stop_fact_1`, `stop_fact_2`) whose confirm calls `InteractViewModel.shutdown(emergency = true)`. Then `state_stop_sending`, `state_stop_sent` while the health is asked again, and `state_stop_stopped`, `state_stop_still_running` or `state_stop_not_confirmed`, with `btn_stop_close`. With no assistant, `sheet_stop` and `stop_nothing_running`.
* **What it sends.** `POST /v1/system/shutdown` through `CIRISApiClient.emergencyShutdown`; a non-2xx throws a `NodeRefusal` and is drawn as not confirmed.
* **After the press.** `InteractViewModel.rereadAfterStop` asks `getNodeHealth` again and draws `state_stop_stopped` or `state_stop_still_running`; `state_stop_sent` is the checking line in between. On desktop the what-stays fact is `nav.stop.fact_keeps_desktop`.

```yaml csd:code_gaps
[]
```

### 6.2 Open at CIRISConstitution

1. **CC 7.5.5 does not bind this control** (CC owner's reading, 2026-12-05, of
   7.5.5 at v1.0-rc23-pre14 (4007c95d), ahead of this repo's pin; verify at the
   re-pin). Reading (3) separates turning an agent off, which any person may do
   at any time and is never gated, from the owner's stop, which holds until the
   owner clears it. A local shutdown that a restart undoes is the first act. The
   CC owner asks that the screen not present it as a stop that holds: the sheet
   says that opening the app again starts it (§2.2). Whether the label "Stop
   everything" itself promises more is Eric's.
2. **The confirm was a ruled exception to L6; under draft 7 it is the law.**
   Registry draft 7 (CC 85eadc1df removed `rowless_confirm_allowed`) reads a
   stop by where its control is drawn: this write says `reach: landing` (the
   shell's top bar, on every surface), can be undone (a restart), and so is
   confirmed, which the gate checks (`landing_stop_unconfirmed`,
   `navigated_stop_confirmed`). What follows is the history. `ui_primitives.json` L6: "Every
   other write takes one step: an Action sends it and no sheet stands in front
   of it." This write puts no row (`row: null`), so no transitions cell says
   `confirm: true`, and L6 as written makes it one step (as did Eric's
   2026-12-02 word to CC, and CC 4.5.13 for row writes). The CC owner put the
   choice to Eric: (a) one step under L6, or (b) L6 gains a ruled confirm for a
   row-null write. **Eric, 2026-12-05: confirm** (option b). CC wrote
   it into L6 as the stop's placement, not as a named exception.
3. `transitions.json` has no family for the owner's stop (CIRISConstitution #251,
   item 3). This control writes no row, so it needs no cell; the signed stop
   gets its family when CIRISServer builds it.

### 6.3 Open

* **Through the node (CIRISServer#1041; server 0.7.4). Who decides: CIRISServer.** The app now
  sends every route to the node's read API, the stop and the health re-read included
  (`{agent}` in §3.1 is the node's base). That holds only if the node FORWARDS
  `POST /v1/system/shutdown` to the folded assistant rather than serving a `/v1/system/shutdown`
  of its own, and if the re-read's `GET /v1/system/health`, which the node serves itself, says
  the assistant stopped (`data.agent.reachable: false`) where the assistant's own port used to
  refuse the connection. Read from the v0.7.4 source (`8b61556b`), both hold: the node serves
  only `/v1/system/local-shutdown` (`src/local_shutdown.rs`), so `/v1/system/shutdown` is
  forwarded, and its health writes `{"folded": true, "reachable": false}` when the folded
  assistant does not answer (`src/health.rs`). CIRISServer confirmed both on #1041, also read
  and not run: on an embedded install (desktop, phone) the node stops with the assistant, so
  the re-read is refused; with a separate node process the node keeps answering and says the
  assistant does not. The re-read counts either, over 5 s, as stopped, the second only
  after the node has said the same of a route it passes on
  (`InteractViewModel.rereadAfterStop`). Read is not run: until a live 0.7.4 install stops and
  re-reads through the node, the stop on an install with an AI assistant is not claimed.
* **Phones (CIRISAgent's gate).** On Android and iOS the runtime is embedded and
  the process does not end; what `/v1/system/shutdown` does there, and therefore
  what the re-read will see, is unmeasured. Until a phone leg runs, only desktop
  is claimed.
