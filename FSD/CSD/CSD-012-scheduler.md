# CSD-012 — Scheduler (what the AI assistant will do later, under This AI assistant)

**CSD**: CSD-012 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, wave 1
**Flow**: unwritten — the tags below are the contract the flow will drive

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**The owner can see every future act their agent has committed to, why it will
run and when, cancel any of them — and a count on this screen is a count that
was read.** Scheduling is the only place where an agent acts with nobody
watching, so it is the place where "what it will do" has to be legible in
advance rather than reconstructed from the audit afterwards. Serves the
**Tier-2 decision hierarchy** (CC 3.1.9.7): *nothing is done without a stated
reason for whom it serves* — a scheduled task carries a `goal_description`, and
that field is where the ladder either attaches or does not.

The falsifiable claim: **an empty task list on this screen means the agent
answered and listed no task.** The list, the numbers and what the agent is doing
are three reads, and each says on the page what came of it. Nothing of an earlier
answer stays drawn while a read is out or after it failed, a number is drawn only
from the answer that carried it, and a 200 with no `data` is a failed read, not a
list of none.

**A task created here runs, from CIRISAgent 3.1.3 on** (its makers' word, not run here). At its hour it becomes a request
in the chat of whoever planned it, and the answer comes there. One that fell due while the AI assistant was off runs late,
and says so. Up to 3.1.2 each one failed at its hour (§3): such a row reads "Failed", and the Quarantined tile counts it.
The page doesn't promise a run and names no place for the answer, because it can't tell which assistant it is on.

## 2. Surface (what)

```yaml csd:surface
surface: scheduler
screen: Scheduler
```

`nav_map` derives `destination_more -> nav_more_agent -> nav_epistemic_scheduler`
(CSD-149 §2.11, the row "More: the agent", whose label is "This AI assistant",
`nav.instrument.this_agent`). Every card of that row is agent-only
(`ShellEntry.MORE_AGENT`): `/v1/scheduler/*` is the agent's, and the row is
drawn only where the app's probed mode says an agent is attached.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:task_name
    use: emit
    type: string
    example: "Morning digest"
    renders: "the row's title, and the first field of the create form (mobile.scheduler_name)"
    tag: "row_scheduler_task.*"
  - ceg: approach:{goal_id}
    bind: {goal_id: "morning-digest"}
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "WHY IT RUNS — today a free-text `goal_description` the person types (mobile.scheduler_goal). CC 3.1.9.7 wants an approach bound to a Goal object; the route carries a sentence."
    tag: "txt_scheduler_task_goal.*"
    blocked_by: CIRISAgent#1208
  - ceg: x_private:schedule_cron
    use: emit
    type: string
    example: "0 9 * * *"
    renders: "the row's time line, in the person's language: a time every day, a time on one day of the week, every N hours or every N minutes (mobile.scheduler_when_daily, _weekly, _hours, _minutes), the times in UTC because the AI assistant counts in UTC. Any other expression is drawn as it is, with UTC beside it (mobile.scheduler_when_cron). A task that runs once draws mobile.scheduler_onetime and its date and time on this device's clock"
    tag: "txt_scheduler_task_when.*"
  - ceg: x_private:task_status
    use: display-only
    type: "enum[PENDING,ACTIVE,COMPLETE,FAILED,CANCELLED]"
    example: "PENDING"
    renders: "the status chip on the row, in the person's language (mobile.scheduler_status_*). The wire names five values (routes/scheduler.py:34); a v3.0.13 list carries PENDING, ACTIVE and FAILED only, because a completed or cancelled task leaves the list. FAILED is a quarantined task"
    tag: "chip_scheduler_task_status.*"
  - ceg: x_private:deferral_count
    use: display-only
    type: int
    example: 3
    renders: "'Deferred 3x' (mobile.scheduler_deferred), drawn only above 0: the agent put this off, and how often is a fact about the agent"
    tag: "txt_scheduler_task_deferred.*"
  - ceg: x_private:task_count
    use: display-only
    type: int
    example: 4
    renders: "'4 tasks' beside the list's heading (mobile.scheduler_task_count): how many there are: the answer's own `total` where that is more than the rows it listed (at most 50). From 3.1.3 on `total` counts all; before, only the listed ones. An em dash while the list was not read"
    tag: stat_scheduler_listed
  - ceg: x_private:tasks_pending
    use: display-only
    type: int
    example: 2
    renders: "the Pending tile: every task the scheduler holds as active (service.py:957), whatever its status word"
    tag: stat_scheduler_pending
  - ceg: x_private:recurring_tasks
    use: display-only
    type: int
    example: 1
    renders: "the Recurring tile: the active tasks that carry a cron expression"
    tag: stat_scheduler_recurring
  - ceg: x_private:tasks_completed_total
    use: display-only
    type: int
    example: 41
    renders: "the Completed tile: completions counted in memory since the agent started, so it returns to 0 when the agent restarts"
    tag: stat_scheduler_completed
  - ceg: x_private:tasks_dead_lettered
    use: display-only
    type: int
    example: 0
    renders: "the Quarantined tile: tasks the scheduler gave up on. An em dash when the answer does not carry the member"
    tag: "scheduler_stat_dead_lettered"
  - ceg: x_private:cognitive_state
    use: display-only
    type: string
    example: "work"
    renders: "the state card above the tiles (mobile.scheduler_cognitive), read from telemetry and not from the scheduler. The wire's word is lowercase; it is drawn in the person's language (mobile.interact_state_*), with one of the mobile.scheduler_state_*_desc lines under it. A word the app does not know is drawn as it was sent"
    tag: state_scheduler_agent_state__populated
  - ceg: commitment_fulfillment:{prior_contribution_id}
    bind: {prior_contribution_id: "unconfirmed"}
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "DID IT ACTUALLY RUN — not shown. `last_triggered_at` is on the wire; whether the commitment was kept is the CC 3.1.9.2 family and nothing emits it here."
    tag: "proposed:txt_scheduler_task_outcome"
    blocked_by: CIRISAgent#1208
```

**`approach:{goal_id}` is bound to show what the shape would be, and it is
`unconfirmed` because the wire has a sentence where CC has an identifier.**
CC 3.1.9.7 states that `goal_id` denotes a `Goal` object's identifier and a
composer MUST NOT read a scale out of it. `ScheduledTaskData.goalDescription`
(`CIRISApiClient.kt`) is free text the person typed into
`mobile.scheduler_goal`. So the card can render a reason and cannot join it to
anything — which is exactly the split-truth that rule closes.

**A stats read that was not answered draws "—" in the tiles, never 0.** CSD/3
§3: reading a missing value as a zero is a score where there is none. The dash
cannot say why there is no number, so the block under the tiles does
(`state_scheduler_counts`, §2.1).

The rows below are the list's states. The tiles' read and the state card's read
each have a block of their own in §2.1.

```yaml csd:states
populated: {tag: state_scheduler_list, renders: "one card per task under the heading. The block's own tag says it by its value, `populated`; scheduler_list is the scroll list of the whole page, drawn in every state"}
empty:     {tag: scheduler_empty, renders: "'No Scheduled Tasks' and 'Create a task to schedule automated actions': drawn only after a list read that succeeded and listed no task"}
loading:   {tag: scheduler_loading, renders: "a spinner in place of the rows. Nothing of an earlier answer is drawn beside it"}
error:     {tag: scheduler_error, renders: "'Couldn't read this' and its second line (mobile.state_read_failed, mobile.state_read_failed_body), never the exception's text: no answer, a status with no reason id, or a 200 that carries no list"}
not_on_this_node: {tag: scheduler_not_on_this_node, renders: "'This device doesn't have an AI assistant scheduler.' (mobile.scheduler_not_on_this_node): a 404 from a host with no such route"}
refused:   {tag: state_scheduler_list__refused, renders: "the AI assistant said no and says why: its owner has stopped it (a 423 whose detail.kind says so, notice.stop.text), or it has too many requests just now (a 429, mobile.state_too_many_requests)"}
```

`empty` and `error` are drawn differently, and where the list's read is, is one
value (`SchedulerScreenState.list`), so a failed read never presents as an empty
list.

### 2.1 The screen as a function of its inputs (CSD/5)

The blocks below describe the page: its three reads (the list, the stats
and what the agent is doing), each with a block that says its state; the four
tiles; the list; the cancel of a task; and the create form with the two bodies
its one Create button can send.
`packaging/check_csd5.py` walks every state they allow and checks the registry's
laws in each (`FSD/CSD5.md`).

Everything here is read from source: this repo's Kotlin, CIRISAgent v3.0.13
(`v3.0.13-stable`, `bd6021b`) and CIRISServer v0.7.5 (`d8beb4f`). Nothing in
this section was observed on a node.

**How an answer is classified.** The client sends all five routes to the node
(`NodeRoutes.baseFor`, `CIRISApiClient.kt:279`). CIRISServer serves none of them
itself: `/v1/scheduler` and `/v1/telemetry` are prefixes it keeps for the agent
(`src/brain_fold.rs:22-37`), and it passes every request it does not serve to
the agent it is folded with (`src/compose.rs:1612-1627`). So each answer is the
agent's, unless no agent is there.

| the answer | in the model | the block draws |
|---|---|---|
| 200 with `data` | `listed`, `counted`, `named` | `populated`, or `empty` for a list with no task |
| 200 whose `cognitive_state` is `"UNKNOWN"`: the agent has no processor to ask (`routes/telemetry.py:227`, `:277-285`) | `unknown` | `unknown` |
| 423 `{detail: {kind, message, since}}`: the owner's stop stands, and every `/v1` route off the allowlist answers a signed-in caller this way (`middleware/held_allowlist.py:52-81`). `kind` is the id, one of four the agent keeps stable (`schemas/runtime/agent_conditions.py:17-23`); v3.0.13 refuses a route with `stopped_by_owner` only | `refused` | `refused` |
| 429 `{detail, error: rate_limit_exceeded, retry_after}`: too many requests in the last minute (`middleware/rate_limiter.py`); `error` is the id | `refused` | `refused` |
| 404 from a host with no such route: the node's own when no agent is folded in, or an agent that does not mount the route | `not_here` | `not_on_this_node` |
| a status with a sentence and no id (the agent's 500 `detail=str(e)` and its 503 `Task scheduler service not available`, the node's 502 when it cannot reach the agent, which has an id from 0.7.7 on, §3), no answer at all, or a 200 that cannot be read | the read is `failed` | `error` |
| 401 | not in the model: the session layer answers it (`SessionRetry`, `CIRISApiClient.kt:266-271`) | the shell's sign-in |

**The cancel is confirmed, and that waits on a ruling.**
`DELETE /v1/scheduler/tasks/{task_id}` signs no row. The scheduler deletes the
task from memory (`service.py:735-764`). A cancelled task is not listed again,
no route restores it, and the list never carried its trigger prompt
(`ScheduledTaskResponse`, `routes/scheduler.py:28-40`; CIRISAgent#1482), so a
person cannot type it again from what this screen showed. That is a write with
no way back. The registry's L6 (`packaging/csd5/ui_primitives.json`, draft 7)
ends with two sentences that both bear on it: "A write that signs no row is
confirmed when it cannot be undone", and "A stop is confirmed or one step as CC
4.5.13 places it."
The card takes the first: the sheet names the task and says it cannot be brought
back. The Kotlin sends the DELETE at the tap (gap `cancel-sent-without-confirm`).
The second reading is that cancelling a task is a stop. CC 4.5.13 (the "One
step, or a confirmation" paragraph) places two kinds of stop: one that can be
undone, confirmed where its control is drawn on a surface the person reaches
without choosing to go to it and one step where it is reached by navigating;
and one whose delay can harm a person, one step wherever it is drawn. The
registry's grammar of writes (`model.writes`) reads the same paragraph for the
rest: a stop that cannot be undone and whose delay harms no one is confirmed.
So this cancel, which cannot be undone, takes one step only if a late cancel
can harm a person, for example when a task that should not run is due in a
minute. Whether it can is the owner's to rule, with CIRISConstitution for the
reading of CC 4.5.13 (§7, question 1). The card models the confirm until then,
because both readings give it while that is unruled. The same paragraph of CC makes a withdrawal one step where the signer's
node keeps a copy to attest again from; a cancel would have such a way back if
the list carried the trigger prompt and the screen could offer the task again,
and today it carries neither.

**What a cancel comes to.** Three outcomes, kept apart. The agent cancelled it:
the three reads are asked again. The agent declined (`cancel_result = declined`).
Or the answer does not say (`cancel_result = unknown`: no answer, a 5xx, the
node's 502, or the node's own 404 with no body, from a node that has no agent
folded in any more): it is not known whether the task was cancelled, and the
list is read again to find out. The agent's refusals of this route carry a
sentence and no id: 404 `Task not found: <id>` (`routes/scheduler.py:391`) and
403 `Insufficient permissions. Requires ADMIN role or higher.`
(`dependencies/auth.py:791-810`). So the outcome is named `declined` and not
`refused`. Its line says that the agent did not cancel the task, and after that
why, where the app has a sentence for it: the owner's stop and too many requests
by their ids, and for a 403 that this act needs the owner's account
(`auth.not_the_owner`). Since assistant 3.1.3 its refusals have ids
(`detail.reason_id`, `routes/scheduler.py`, `_REFUSALS`), each with a sentence of the app's: `scheduler.unavailable`,
`.time_both_given`, `.time_missing`, `.cron_invalid`, `.defer_until_invalid`, `.task_not_found`, `.dream_not_cancellable`,
`.failed`. An older one's 404 is said without a reason. `scheduler.unavailable` is a 503 and still a no: the scheduler was
never asked. `scheduler.failed` stays *not known*, because it may have failed half way. The list is read again after a decline too: a 404 means the list that
offered the task is old. Both lines name the task, because its row may be gone
from the list that is read then.

**What the model leaves out** (`CSD5.md` §6, and these):

* *Order and time.* The three reads are asked together and each is drawn when it
  answers; none waits for another. Nothing polls: `startPolling` reads once when
  the screen opens.
* *A write in flight.* The model's writes answer in one step. The Kotlin
  disables the form's fields and both of its buttons while the POST is out
  (`isCreatingTask`), and a row's Cancel while its DELETE is out (`cancelling`),
  so neither is sent twice.
* *A write that is out when the person leaves.* It goes on. The model starts each
  visit with nothing to say; the Kotlin says on the page, at the next visit, what
  it came to when it was not confirmed, under the same tags
  (`txt_scheduler_create_declined`, `txt_scheduler_create_unknown` and the two of
  the cancel). It says it above the list also when a new form is open by then: that
  form begins without it, since nothing was sent from it. The line stays until the
  next Refresh, the next Create or until the page is left.
* *Which task.* The sheet is one instance. The model does not carry which row
  opened it.
* *Who may write.* Create and Cancel need ADMIN on the agent
  (`routes/scheduler.py:295`, `:377`); the three reads need any session. No read
  on this screen carries the caller's role, so the model has no role, and a 403
  is the write's `declined` (§7, question 5).
* *More than fifty.* The client asks for `limit=50`. The agent cuts the list to
  the limit and then counts what is left (`routes/scheduler.py:221-233`), so no
  member of the answer says that more tasks exist.
* *What a row says.* The status word, the time phrase and the goal are text, and
  so is the line under the cron field that says what 09:00 UTC is on this
  device's clock (`cron_utc`). The model has that they are drawn, not what they
  say.
* *The second +.* The floating button (`floatingActionButton` in
  `SchedulerScreen.kt`) is a second drawing of `create` and carries no tag.
* *`entry`.* It is the screen asking when it opens, not a press. The tag derived
  for it, `btn_scheduler_entry`, exists in no Kotlin and is never drawn.
* *The back arrow.* The screen has none of its own: the shell's back (CSD-149)
  leaves it.

The old tags, and what CSD/5 derives for them (`check_csd5.py --tags CSD-012`
prints the same):

| derived (this model) | the Kotlin today |
|---|---|
| `card_scheduler_page` | `scheduler_list`: the page's scroll list, drawn in every state, holding the state card, the tiles and the list; `/scroll` reaches the page through it |
| `state_scheduler_list` (value: the state) | the same name, on the page's scroll list |
| `state_scheduler_list__loading` | `scheduler_loading`: a spinner in place of the rows |
| `state_scheduler_list__error`, `state_scheduler_list__not_on_this_node` | `scheduler_error`, `scheduler_not_on_this_node`, both from `ReadFailureBlock(tagPrefix = "scheduler")` |
| `state_scheduler_list__refused` | the same name |
| `state_scheduler_list__empty` | `scheduler_empty` |
| `state_scheduler_list__idle`, `state_scheduler_list__populated` | none |
| `stat_scheduler_quarantined` | `scheduler_stat_dead_lettered`, with its value |
| `stat_scheduler_pending`, `stat_scheduler_recurring`, `stat_scheduler_completed`, `stat_scheduler_listed` | the same names, on three tiles and the heading's count |
| `state_scheduler_counts` (value: the state), and its `__loading`, `__error`, `__refused`, `__not_on_this_node`, `__populated` | the same names: the first on the page's scroll list, `__populated` on the four tiles, the others under them |
| `state_scheduler_agent_state` (value: the state), and its `__loading`, `__error`, `__refused`, `__not_on_this_node`, `__unknown`, `__populated` | the same names: the first on the page's scroll list, the last two on `CognitiveStateCard` with the word it draws, the others in its place |
| `state_scheduler_counts__idle`, `state_scheduler_agent_state__idle` | none |
| `row_scheduler_task.<task>`, `chip_scheduler_task_status.<task>`, `txt_scheduler_task_goal.<task>`, `txt_scheduler_task_when.<task>`, `txt_scheduler_task_deferred.<task>`, `btn_scheduler_cancel.<task>` | the same names, on `ScheduledTaskCard` and its parts |
| `sheet_scheduler_cancel_task` and its slots | none: not built |
| `txt_scheduler_cancel_declined`, `txt_scheduler_cancel_unknown` | the same names, above the rows |
| `card_scheduler_create_form`, `btn_scheduler_create_close`, the form's fields and lines, `btn_scheduler_submit_repeating`, `btn_scheduler_submit_once` and the `__reason` of each | the same names, in `CreateTaskDialog` |
| `opt_scheduler_repeating.true`, `opt_scheduler_repeating.false` | `opt_scheduler_repeating`: one switch, with its value |
| `btn_scheduler_cron_preset.<preset>` | the same names: `daily_9am`, `weekly_mon`, `every_2h` |
| `btn_scheduler_create`, `btn_scheduler_refresh` | the same names |

```yaml csd:inputs
local:
  # The create form is open (SchedulerScreenState.showCreateDialog).
  creating:      {type: bool}
  # What the person typed. The dialog keeps them only while it is open (CreateTaskDialog, `remember`).
  name:      {type: text, lives_while: creating}
  goal:      {type: text, lives_while: creating}
  prompt:    {type: text, lives_while: creating}
  # The switch: off is a task that runs once, on is one that repeats.
  repeating: {type: bool, lives_while: creating}
  cron:      {type: text, lives_while: creating}
  hours:     {type: text, lives_while: creating}
  # The last create's outcome, drawn in the form until the next Create or until the form closes.
  #   declined: the AI assistant answered no, with a sentence and no id (400 "Invalid cron expression: ...", 403
  #     "Insufficient permissions. Requires ADMIN role or higher."), or with the framework's list of field errors (422, a
  #     field over its length); the owner's stop (423) carries `detail.kind`, too many requests (429) `error`.
  #   unknown: no answer, a 5xx, or a reply that cannot be read. It is not known whether the task was created.
  create_result: {type: enum, values: [none, declined, unknown], lives_while: creating}
  # The last cancel's outcome, drawn until the next refresh or the next cancel.
  #   declined: the AI assistant answered no. Its answers carry a sentence and no id (404 "Task not found: <id>",
  #     403 "Insufficient permissions. Requires ADMIN role or higher."); the owner's stop (423) carries `detail.kind`, too
  #     many requests (429) `error`.
  #   unknown: no answer, a 5xx, or a reply that is not the AI assistant's. It is not known whether the task was cancelled.
  cancel_result: {type: enum, values: [none, declined, unknown]}
reads:
  # GET /v1/scheduler/tasks?limit=50 (CIRISAgent v3.0.13, routes/scheduler.py:186; any signed-in session).
  #   listed: 200 {data: {tasks, total, active_count, recurring_count}}.
  #   refused: 423 {detail: {kind, message, since}}, the owner's stop (middleware/held_allowlist.py); `kind` is the id.
  #     Or 429 {error: rate_limit_exceeded, retry_after}, too many requests (middleware/rate_limiter.py); `error` is.
  #   not_here: a bare 404. This host has no such route: no AI assistant is attached (CIRISServer v0.7.5, src/compose.rs:1618).
  # A status with a sentence and no id (500, 503) is `failed`, and so is the node's 502, with its id or without.
  tasks:
    via: {verb: GET, path: /v1/scheduler/tasks}
    of: []
    carries:
      answer: {type: enum, values: [listed, refused, not_here], keyed_on: kind, served_by: agent}
      # At least one task is listed.
      rows: {type: bool, facet: data}
      # A listed task still stands (its status is PENDING or ACTIVE): the ones Cancel is drawn on (ScheduledTaskCard).
      standing: {type: bool, facet: data}
      # A listed task has deferral_count above 0.
      deferred: {type: bool, facet: data}
    where:
      # tasks, and what they carry, come with a 200 only (routes/scheduler.py:186-246).
      - "tasks.answer = listed or not tasks.rows"
      - "tasks.rows or not tasks.standing"
      - "tasks.rows or not tasks.deferred"
  # GET /v1/scheduler/stats (routes/scheduler.py:249; any signed-in session).
  #   counted: 200 {data: {tasks_scheduled_total, tasks_completed_total, tasks_failed_total, tasks_dead_lettered,
  #     tasks_pending, recurring_tasks, oneshot_tasks, scheduler_uptime_seconds}}; the response model requires every
  #     member but tasks_dead_lettered (routes/scheduler.py:74-87).
  #   refused and not_here: as for `tasks`.
  stats:
    via: {verb: GET, path: /v1/scheduler/stats}
    of: []
    carries:
      answer: {type: enum, values: [counted, refused, not_here], keyed_on: kind, served_by: agent}
      # The answer has `tasks_dead_lettered`. v3.0.13 always sends it (default 0; its description names #934, routes/scheduler.py:80-83);
      # an AI assistant from before CIRISAgent#934 does not.
      quarantine: {type: bool, facet: data}
    where:
      - "stats.answer = counted or not stats.quarantine"
  # GET /v1/telemetry/overview (routes/telemetry.py:682; any signed-in session). This screen reads `cognitive_state` only.
  #   named: 200 with one of wakeup, work, play, solitude, dream, shutdown (schemas/processors/states.py:10).
  #   unknown: 200 with "UNKNOWN": the AI assistant has no processor to ask (routes/telemetry.py:227, :277).
  #   refused and not_here: as for `tasks`.
  overview:
    via: {verb: GET, path: /v1/telemetry/overview}
    of: []
    carries:
      answer: {type: enum, values: [named, unknown, refused, not_here], keyed_on: kind, served_by: agent}
writes:
  # DELETE /v1/scheduler/tasks/{task_id} (routes/scheduler.py:373; ADMIN). Signs no row. The scheduler deletes the task
  # (service.py:735-764): a cancelled task is not listed again, no route restores it, and the list never carried its
  # trigger prompt (CIRISAgent#1482), so it cannot be typed again from this screen. No way back, so it is confirmed
  # (L6).
  cancel:
    via: {verb: DELETE, path: "/v1/scheduler/tasks/{task_id}"}
    sends: []
    row: null
    way_back: none
    confirm: true
    observed_by: tasks
  # POST /v1/scheduler/tasks (routes/scheduler.py:291; ADMIN). Signs no row; Cancel undoes it, so one step.
  #   create_repeating sends {name, goal_description, trigger_prompt, schedule_cron}.
  #   create_once sends {name, goal_description, trigger_prompt, defer_until}, the time worked out from the hours typed.
  create_repeating: {via: {verb: POST, path: /v1/scheduler/tasks}, sends: [name, goal, prompt, cron], row: null, confirm: false, observed_by: tasks}
  create_once:      {via: {verb: POST, path: /v1/scheduler/tasks}, sends: [name, goal, prompt, hours], row: null, confirm: false, observed_by: tasks}
defs:
  tasks_listed: "tasks = ok and tasks.answer = listed"
  has_rows:     "tasks = ok and tasks.answer = listed and tasks.rows"
  can_cancel:   "tasks = ok and tasks.answer = listed and tasks.rows and tasks.standing"
  counted:      "stats = ok and stats.answer = counted"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SchedulerScreen.kt
instances:
  # The page itself: the scroll list that holds everything below (SchedulerScreen.kt, the LazyColumn).
  - {id: page, primitive: CardShell, was: scheduler_list}
  # What the AI assistant is doing now.
  - id: agent_state
    primitive: StateBlock
    of: overview
    states:
      idle:             "overview = idle"
      loading:          "overview = pending"
      error:            "overview = failed"
      refused:          "overview = ok and overview.answer = refused"
      not_on_this_node: "overview = ok and overview.answer = not_here"
      unknown:          "overview = ok and overview.answer = unknown"
      populated:        "overview = ok and overview.answer = named"
  # The counts. The block says which state the read behind the four tiles is in; each tile draws its number, or an
  # em dash while the stats are not read.
  - id: counts
    primitive: StateBlock
    of: stats
    states:
      idle:             "stats = idle"
      loading:          "stats = pending"
      error:            "stats = failed"
      refused:          "stats = ok and stats.answer = refused"
      not_on_this_node: "stats = ok and stats.answer = not_here"
      populated:        counted
  - {id: pending, primitive: Metric, of: stats, shown: counted}
  - {id: recurring, primitive: Metric, of: stats, shown: counted}
  - {id: completed, primitive: Metric, of: stats, shown: counted}
  - {id: quarantined, primitive: Metric, of: stats, shown: "counted and stats.quarantine", sent: stats.quarantine, was: scheduler_stat_dead_lettered}
  # The list.
  - {id: listed, primitive: Metric, of: tasks, shown: tasks_listed}
  - id: list
    primitive: StateBlock
    of: tasks
    states:
      idle:             "tasks = idle"
      loading:          "tasks = pending"
      error:            "tasks = failed"
      refused:          "tasks = ok and tasks.answer = refused"
      not_on_this_node: "tasks = ok and tasks.answer = not_here"
      empty:            "tasks = ok and tasks.answer = listed and not tasks.rows"
      populated:        "tasks = ok and tasks.answer = listed and tasks.rows"
    was:
      loading: scheduler_loading
      error: scheduler_error
      not_on_this_node: scheduler_not_on_this_node
      empty: scheduler_empty
  - {id: task, primitive: ItemRow, of: tasks, per: task, present: has_rows, was: "row_scheduler_task.$id"}
  - {id: task_status, primitive: Chip, of: tasks, per: task, present: has_rows, was: "chip_scheduler_task_status.$id"}
  - {id: task_goal, primitive: FieldRow, of: tasks, per: task, present: has_rows, was: "txt_scheduler_task_goal.$id"}
  - {id: task_when, primitive: FieldRow, of: tasks, per: task, present: has_rows, was: "txt_scheduler_task_when.$id"}
  - {id: task_deferred, primitive: FieldRow, of: tasks, per: task, present: "has_rows and tasks.deferred", was: "txt_scheduler_task_deferred.$id"}
  # What the last cancel came to.
  - {id: cancel_declined, primitive: FieldRow, present: "cancel_result = declined"}
  - {id: cancel_unknown, primitive: FieldRow, present: "cancel_result = unknown"}
  - id: cancel_task
    primitive: ConfirmSheet
    while: can_cancel
    shows: []
    confirm:
      - issue: cancel
        on_ok:      [{ask: tasks}, {ask: stats}, {ask: overview}]
        # A task the AI assistant no longer holds answers 404: the list that offered it is old, so it is read again.
        on_refused: [{set: {cancel_result: declined}}, {ask: tasks}, {ask: stats}, {ask: overview}]
        on_fail:    [{set: {cancel_result: unknown}}, {ask: tasks}, {ask: stats}, {ask: overview}]
  # The create form, over the page (CreateTaskDialog).
  - {id: create_form, primitive: CardShell, present: creating}
  - {id: name, primitive: Field, var: name, present: creating}
  - {id: goal, primitive: Field, var: goal, present: creating}
  - {id: prompt, primitive: Field, var: prompt, present: creating}
  - {id: repeating, primitive: Choice, var: repeating, present: creating, was: opt_scheduler_repeating}
  - {id: cron, primitive: Field, var: cron, present: "creating and repeating"}
  # That the AI assistant counts in UTC, and what 09:00 UTC is on this device's clock.
  - {id: cron_utc, primitive: FieldRow, present: "creating and repeating"}
  - {id: hours, primitive: Field, var: hours, present: "creating and not repeating"}
  - {id: create_declined, primitive: FieldRow, present: "creating and create_result = declined"}
  - {id: create_unknown, primitive: FieldRow, present: "creating and create_result = unknown"}
```

```yaml csd:acts
acts:
  # Not a press: the screen asks its three reads when it opens (CIRISApp.kt, Screen.Scheduler -> startPolling).
  - {id: entry, present: "tasks = idle", effect: [{ask: tasks}, {ask: stats}, {ask: overview}]}
  - {id: refresh, present: "not creating", effect: [{set: {cancel_result: none}}, {ask: tasks}, {ask: stats}, {ask: overview}]}
  - {id: create, present: "not creating", effect: [{set: {creating: true}}]}
  - {id: create_close, present: creating, effect: [{set: {creating: false}}]}
  - {id: cancel, per: task, present: "can_cancel and not creating", effect: [{set: {cancel_result: none}}, {open: cancel_task}], was: "btn_scheduler_cancel.$id"}
  # The three ready-made times under the cron field. Each writes its expression into the field; a text in this model
  # is filled only by the Field's own step, so the press itself changes nothing here.
  - {id: cron_preset, per: preset, present: "creating and repeating", effect: [], was: [btn_scheduler_cron_preset.daily_9am, btn_scheduler_cron_preset.weekly_mon, btn_scheduler_cron_preset.every_2h]}
  # One button, "Create". Which body it sends follows the switch, so the model has it once for each.
  - id: submit_repeating
    present: "creating and repeating"
    enabled: "name != blank and goal != blank and prompt != blank and cron != blank"
    reason: mobile.scheduler_create_reason
    slots: [reason]
    effect:
      - {set: {create_result: none}}
      - issue: create_repeating
        on_ok:      [{set: {creating: false}}, {ask: tasks}, {ask: stats}, {ask: overview}]
        on_refused: [{set: {create_result: declined}}]
        on_fail:    [{set: {create_result: unknown}}, {ask: tasks}, {ask: stats}, {ask: overview}]
  - id: submit_once
    present: "creating and not repeating"
    enabled: "name != blank and goal != blank and prompt != blank and hours != blank"
    reason: mobile.scheduler_create_reason
    slots: [reason]
    effect:
      - {set: {create_result: none}}
      - issue: create_once
        on_ok:      [{set: {creating: false}}, {ask: tasks}, {ask: stats}, {ask: overview}]
        on_refused: [{set: {create_result: declined}}]
        on_fail:    [{set: {create_result: unknown}}, {ask: tasks}, {ask: stats}, {ask: overview}]
```

```yaml csd:parts
crossings: [creating, tasks, stats, overview]
parts:
  page:
    inputs: [cancel_result, creating, tasks, stats, overview, cancel, sheet]
    instances: [page, agent_state, counts, pending, recurring, completed, quarantined, listed, list, task,
      task_status, task_goal, task_when, task_deferred, cancel_declined, cancel_unknown, cancel_task,
      entry, refresh, cancel]
  form:
    inputs: [creating, tasks, stats, overview, name, goal, prompt, repeating, cron, hours, create_result,
      create_repeating, create_once]
    instances: [create_form, create, create_close, name, goal, prompt, repeating, cron, cron_utc, hours,
      create_declined, create_unknown, cron_preset, submit_repeating, submit_once]
```

**Reading the blocks.** `refresh`, `create` and a row's `cancel` are
absent while the form is open: the form is a dialog over the page, and nothing
under it can be pressed. A row's Cancel is drawn only where the list names a
task that is PENDING or ACTIVE (`tasks.standing`), as the Kotlin draws it
(`ScheduledTaskCard`). Each tile is always drawn and shows a number only
when the stats answered and sent it; the Quarantined tile also needs the answer
to carry `tasks_dead_lettered`, which v3.0.13 always sends and an agent older
than CIRISAgent#934 does not (the member's own description names that issue,
`routes/scheduler.py:80-83`).

*The two parts.* What is in the form and what is on the page share only that the
form is open and the three reads, so the walk takes them one after the other
(`csd:parts`, `CSD5.md` §7.2). `create` and `create_close` sit in the form's part
because they change `creating`, which makes the form's items reachable.

*The form.* One Create button sends one of two bodies, by the switch:
`{name, goal_description, trigger_prompt, schedule_cron}` for a task that
repeats, or `{name, goal_description, trigger_prompt, defer_until}` for one that
runs once, the time worked out on this device from the hours typed, of which the
field takes seven digits. While a field it needs is blank, Create is off and the
sentence under the fields says why (`mobile.scheduler_create_reason`). Each body
signs no row and Cancel takes the task back, so each takes one step.

*What a create comes to.* The agent's refusals of a create carry a sentence and
no id: 400 `Invalid cron expression: …`, 400 for both times or neither, 403 for a
caller below ADMIN. A field left empty or over its length is a 422 with the
framework's list of field errors and no id of the agent's. So the outcome is
`declined`, drawn in the form as one line in the person's language and not as the
agent's sentence, with the reason after it where the app has a sentence for one,
as for a cancel. No answer is `unknown`: it is not known whether the task was
created, and the three reads are asked again.

*The times.* The agent evaluates a cron expression in UTC, so a ready-made
"Daily 9am" is nine in the morning UTC. The line under the field says so, with
that time on this device's clock, and the row says UTC. The three ready-made
times write an expression into the field; in the model a text is filled only by
its own Field, so `cron_preset` changes nothing there.

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than what §2 and
§2.1 say, with a pattern that holds while it is so. `check_csd_code_gaps.py`
fails when an entry's pattern stops holding, so closing a gap means deleting its
entry in the same commit.

```yaml csd:code_gaps
- id: cancel-sent-without-confirm
  card: 'Cancel on a row opens a sheet that names the task and says it cannot be brought back, and the DELETE is sent from the sheet''s confirm (sheet_scheduler_cancel_task; CSD/5 L6, a write that signs no row and has no way back)'
  code: 'the row''s Cancel sends the DELETE at the tap'
  issue: 'CIRISClient#728'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SchedulerScreen.kt
  open_until: '(?s)\A(?=.*ConfirmSheet)(?=.*sheet_scheduler_cancel_task)'
  blocked_on: 'section 7, question 1: whether a late cancel of a scheduled task can harm a person, which would make it a stop that takes one step (CC 4.5.13)'
  decides: 'the owner; CIRISConstitution for the reading of CC 4.5.13'
```

**Strings the sheet needs that the English bundle does not hold.** Its title, its
facts (the task's name, when it runs, that it cannot be brought back) and its
confirm label. A label for the row's Cancel that is not the form's: both are
`mobile.common_cancel` today, one word for closing a form and for cancelling a
task.

## 3. Contracts (who)

Handlers are CIRISAgent v3.0.13's, under `ciris_engine/logic/adapters/api/`;
`service.py` is `ciris_engine/logic/services/lifecycle/scheduler/service.py`.

| value | endpoint | owner | state |
|---|---|---|---|
| the task list | `GET /v1/scheduler/tasks?limit=50` → 200 `{data: {tasks, total, active_count, recurring_count}}`; any session | CIRISAgent (`routes/scheduler.py:186`) | live: `CIRISApiClient.kt` (`getScheduledTasks`). `limit` is 1 to 200. The list is the scheduler's active and quarantined tasks (`service.py:766-789`), sorted by `defer_until`, cut to the limit, then counted (`:219-233`), so a cut list does not say it was cut (CIRISAgent#1480). The route also asks the graph for the dream schedules (`routes/scheduler.py:117-180`); at v3.0.13 that read fails on every call and is answered as none (CIRISAgent#1481) |
| the tiles | `GET /v1/scheduler/stats` → 200 `{data: {tasks_scheduled_total, tasks_completed_total, tasks_failed_total, tasks_dead_lettered, tasks_pending, recurring_tasks, oneshot_tasks, scheduler_uptime_seconds}}`; any session | CIRISAgent (`routes/scheduler.py:249`) | live: `CIRISApiClient.kt` (`getSchedulerStats`). `tasks_pending` is every task the scheduler holds as active (`service.py:957`); the totals are counted in memory since the agent started |
| create a task | `POST /v1/scheduler/tasks {name, goal_description, trigger_prompt, schedule_cron or defer_until}` → 200 with the task; ADMIN | CIRISAgent (`routes/scheduler.py:291`) | live: `CIRISApiClient.kt` (`createScheduledTask`). Refusals, each a sentence with no id: 400 both times or neither (`:312-320`), 400 `Invalid cron expression: …` (`:363-365`), 403 below ADMIN. A field empty or over its length (`:55-57`) is a 422 with the framework's list of field errors |
| cancel a task | `DELETE /v1/scheduler/tasks/{task_id}` → 200 `{data: {success, task_id, message}}`; ADMIN | CIRISAgent (`routes/scheduler.py:373`) | live: `CIRISApiClient.kt` (`cancelScheduledTask`). 404 `Task not found: <id>` for an id the scheduler does not hold (`:388-391`). It also clears a quarantined task (`service.py:756-762`), which this screen draws no control for |
| what the agent is doing | `GET /v1/telemetry/overview` → 200, read here for `cognitive_state` only; any session | CIRISAgent (`routes/telemetry.py:682`) | live: `CIRISApiClient.kt` (`getUnifiedTelemetry`). The wire's values are lowercase (`schemas/processors/states.py:10-18`), or `"UNKNOWN"` |
| whether a past run happened | **no route** — `commitment_fulfillment:*`, CC 3.1.9.2 | CIRISNodeCore | **missing**; blocks `building` for `proposed:txt_scheduler_task_outcome` |
| a Goal object to bind the task to | **no route** — `goal:{scale}` / `approach:{goal_id}`, CC 3.1.9.7 | CIRISNodeCore | **missing**; blocks `building` for `txt_scheduler_task_goal` |

**Host.** All five live routes are the agent's. The client sends them to the
node, and CIRISServer v0.7.5 passes them on: it serves no `/v1/scheduler` and no
`/v1/telemetry/overview` of its own (its route list has neither, and
`src/brain_fold.rs:22-37` names both prefixes as the agent's). Three answers are
the node's and not the agent's: a 404 when no agent is folded in
(`src/compose.rs:1626`), a 404 with the text `no such route on this node or its
brain` for a request that came round again (`src/proxy.rs:127-129`), and a 502
when the agent cannot be reached: to 0.7.6 plain text, `upstream <url>: <error>`,
which holds the address the node uses for the agent; since 0.7.7 `{error,
reason_id: proxy.agent_not_answering}`, or `proxy.agent_answer_not_passed` where
the agent answered and the node could not pass it on (CIRISServer#1055).

**While the owner's stop stands**, every one of the five answers 423 `{detail:
{kind: stopped_by_owner, message, since}}` to a signed-in caller
(`middleware/held_allowlist.py:39`, `:52-81`; none of the five is on the
allowlist, `:31-49`). The five calls keep the answer's status and body
(`AnsweredError`), so each read's block is `refused` with the sentence for the
stop, and a create or a cancel that met it is declined, with that sentence after
its own.

**No refusal of these routes has an id** except the 423 and the 429. A 400, 403,
404, 500 or 503 is `{"detail": "<a sentence>"}`, and a 422 is the framework's
list of field errors (`{"detail": [{type, loc, msg}]}`). So the client cannot
tell "not allowed" from "no such task" from "bad time" except by status, and has
a sentence in the person's language for the first of them only. CIRISAgent#1479
asks for a stable id on each, as the node's refusals carry.

**What the agent did with a created task up to 3.1.2** (from 3.1.3 on it runs it, §1). Read in v3.0.13's source and not
run. `POST /v1/scheduler/tasks` calls `schedule_task` (`routes/scheduler.py:325-332`),
which makes an id from the clock, keeps the task in memory and writes no task
row (`service.py:619-683`). At the task's first due time `_trigger_task` takes
the branch for a task with no deferral history (`service.py:552-557`), and
`_create_scheduled_thought` looks the id up among the task rows; finding none,
it quarantines the task and returns (`service.py:497-504`). The agent's own test
pins the quarantine for a missing row
(`tests/services/lifecycle/scheduler/test_deferred_reactivation.py:168-190`),
and the route's test replaces `schedule_task` with a mock
(`tests/adapters/api/test_scheduler_routes.py:277-278`). If this reading is
right, a task created on this screen is listed as Pending until it is due and
as Failed after, the Quarantined tile counts it, and it never runs. Tasks are
also held in memory only (`service.py:191-200`), so an agent that restarts lists
none of them, while its capabilities name `task_persistence` (`service.py:855`).
Both are filed, CIRISAgent#1477 (quarantined at its first due time) and
CIRISAgent#1478 (held in memory only), and CIRISAgent's to confirm or correct (§7,
question 2).

**On this device.** Create plans nothing here. Versions of the app before this
one did, without saying so: after a create the agent accepted they planned a
notification on this device, and on Android a worker, at a time worked out from
the expression's own digits on this device's clock, not in UTC, and it named the
task ("Running: <name>" on Android) whether or not the agent ran anything. Such a
reminder stays planned until it fires, and one for a task that repeats comes back
on an iPhone until it is removed: a cancel the agent accepted removes the
reminder of its task (`SchedulerViewModel.cancelTask`); for a task the agent no
longer lists, nothing on this screen does. Whether this device should remind a
person at all is open (§7, question 4).

## 4. Flow (how)

More › This AI assistant › Scheduler, on a device whose agent holds at least
one task. The cancel's sheet, marked `proposed:`, is not drawn yet (§2.2), so the
steps that cancel cannot be a flow today; the other tags are real.

```yaml
expect:
  state: populated
  visible: [btn_scheduler_create, btn_scheduler_refresh]
  count: {of: "row_scheduler_task.*", min: 1}
```

Create a task that repeats: `btn_scheduler_create`, fill the name, the goal and
the trigger, turn the switch on, pick "Daily 9am", press Create.

```yaml
expect:
  count: {of: "row_scheduler_task.*", min: 2}
  matches: {"txt_scheduler_task_when.*": "Every day at 09:00 UTC"}
```

Cancel it: the row's Cancel opens the sheet.

```yaml
expect:
  visible: [proposed:sheet_scheduler_cancel_task]
```

Then the sheet's confirm. The sheet goes, and the list is read again.

```yaml
expect:
  absent: [proposed:sheet_scheduler_cancel_task]
  count: {of: "row_scheduler_task.*", min: 1}
```

Point the client at an agent whose scheduler service is down (its 503) and
refresh.

```yaml
expect:
  state: error
  visible: [scheduler_error]
  absent: [scheduler_empty]
```

The last step is the one this card was written for. The tiles' own read fails
there too and says so under its dashes (`state_scheduler_counts__error`); what the
agent is doing is a read of its own and is drawn as it answered.

## 5. QA plan

**The CSD/5 model (§2.1).** `check_csd5.py` walks the card in its two parts, the
page in 3,038 states and the form in 94,570, and finds no law broken and no dead
end in either. The model is read from the Kotlin (`SchedulerScreen.kt`,
`SchedulerViewModel.kt`, `CIRISApiClient.kt`, `ReadFailure.kt`) and from the
agent's and the node's source at the versions §2.1 names. **Nothing of it was
observed on a node**: every `where:`, every classification of an answer and every
claim of §3 is read from source.

**Tests.** `SchedulerWireTest` answers the three reads, the create and the cancel
over a socket as the sources say the agent does; `SchedulerScreenDrawnTest` draws
and presses the page and the form for each; `SchedulerTimesTest` pins the words
for a time and the time that is sent. `StatusOnAPhoneTest` measures how far each
status, state and number stands out from its ground, in both brightnesses and
every palette, and draws the tiles at the width of a phone in every language.
`HonestStatesTest.scheduler_a_500_is_not_No_Scheduled_Tasks` (a failed list read
is kept, and the tiles' numbers stay unread) and `RuntimeGroupReviewTest` (the
create body, the quarantined count) pin parts of it.

**Platforms.** All five. The create form draws no notification or calendar
control on any of them, and Create does nothing on the device itself (§3, "On
this device").

**Not tested here.** Whether a created task runs at its time: the suite cannot
wait a day, nothing on the wire reports a past run (the `commitment_fulfillment`
row), and an assistant before 3.1.3 would not run it (§3).

**Upstream asks** (each with its evidence in §3):

- CIRISAgent: carry a `last_run_outcome` on `GET /v1/scheduler/tasks`, or say in
  the response that the agent does not track one. Today `last_triggered_at` says
  when it started and nothing says what happened, so a person who scheduled
  something cannot find out whether it worked.
- CIRISAgent#1477, #1478: confirm or correct that a task created through the
  route is quarantined at its first due time, and that tasks do not survive a
  restart.
- CIRISAgent#1479: a stable id on every refusal of the scheduler routes.
- CIRISAgent#1480: say when the list was cut (a count taken before the cut, or a
  `truncated` member).
- CIRISAgent#1481: the query for the dream schedules fails on every call and is
  answered as none (`routes/scheduler.py:178-180`), so the list is short without
  saying so. Once they are listed, say which rows the DELETE can cancel.
- CIRISServer#1055: answered in 0.7.7, a JSON body with a reason id on the 502,
  without the upstream's address in it.

## 7. Review — runtime group

Card checked against CIRISAgent `main` and CIRISServer `main` at that review, and
against CIRISAgent v3.0.13 and CIRISServer v0.7.5 for §2.1 and §3. Tests:
`client/shared/src/desktopTest/.../viewmodels/RuntimeGroupReviewTest.kt` and
`HonestStatesTest.kt` beside it.

**Closed**
- *Quarantine is visible.* `tasks_dead_lettered` (`routes/scheduler.py:80`) is
  the fourth tile, "Quarantined" (`scheduler_stat_dead_lettered`).
- *A missing stats envelope is a failed read* ("—"), not zeros.
- *The create body is serialized* (`schedulerCreateBody`), not hand-concatenated,
  so a newline or backslash in a prompt is valid JSON, not a 422.
- *Back.* The page draws no arrow of its own; the shell's goes to This AI
  assistant.
- *A failed list read is drawn as failed*, and a 404 as "not on this device"
  (`SchedulerScreenState.list`, `ReadFailureBlock`).

**Still open**
- The list does not say when it was cut (`blocked_by: CIRISAgent#1480`) and never
  carries the dream schedules, because that read fails on every call
  (`blocked_by: CIRISAgent#1481`). The outcome of a fired task is not on the wire
  (`blocked_by: CIRISAgent#1208`).
- Everything in §2.2.

**Open questions**, each with who decides:

1. *Is cancelling a scheduled task one step or confirmed?* The card models a
   confirm because the DELETE has no way back (§2.1). CC 4.5.13 gives a
   navigated stop one step only where the stop can be undone, which this one
   cannot; an irreversible stop takes one step when a delay in it can harm a
   person. So the question is whether a late cancel of a scheduled task can harm
   someone. **The owner decides**, with CIRISConstitution for the reading of
   CC 4.5.13. If it can, the write `cancel` keeps `way_back: none`, becomes a
   stop whose delay harms (the registry's `reach:` and `delay_harms: true`, which
   `check_csd5.py` does not read yet: neither is among its write keys) and takes
   `confirm: false`; the sheet goes, the row's act sends the DELETE, and gap
   `cancel-sent-without-confirm` is deleted.
2. *Does a task created here ever run, and does it survive a restart?* From 3.1.3
   on it does (§1). Up to 3.1.2, by the reading in §3, it does neither (CIRISAgent#1477, CIRISAgent#1478). Answered
   by CIRISAgent, 2026-12-24.
3. *Should a quarantined row offer a way to clear it?* The DELETE clears one, and
   the screen draws Cancel only on PENDING and ACTIVE rows. **The owner decides.**
4. *Should this device remind a person of a task it created, and offer the
   choice?* It did, without saying so (§3, "On this device"). Create plans
   nothing now, because the notice said that the task ran, and for a task that
   repeats it came at a guessed time. The owner was not asked before that
   change. Without the notice a person hears nothing when a task they created
   falls due, since the agent does not run it either (question 2). A reminder
   that says no more than this device knows is one for a task that is due once,
   at the time that was sent, in words that do not say the task runs, and named
   in the form before Create is pressed. **The owner decides.**
5. *Should Create and Cancel be absent for a sign-in below ADMIN, and how does
   the client learn the role?* Both are drawn to every sign-in and a 403 is the
   answer. **The owner decides** the drawing; **CIRISAgent** says where the role
   is read.
6. *Should Create be offered where the list says there is no scheduler here, or
   while the agent is stopped by its owner?* The model offers it, as the Kotlin
   does, and the write is then declined or gets no answer. **The owner decides.**
7. *Is a failed read of the dream schedules a short list or a failed list?*
   **CIRISAgent decides** (CIRISAgent#1481; §5).

**Stage:** building → building.
