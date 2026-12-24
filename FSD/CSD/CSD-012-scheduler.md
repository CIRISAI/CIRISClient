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
answered and listed no task.** It did not hold until the list's failure was
kept: a list read that throws is now `tasksFailure`
(`SchedulerViewModel.kt:167-177`), drawn as `scheduler_error` or
`scheduler_not_on_this_node`, and the empty card waits for a read that succeeded
(`SchedulerScreen.kt:205`). It still fails in one place: a 200 with no `data` is
turned into an empty list (`CIRISApiClient.kt:15255-15261`). The other two reads
are not drawn as what they are either: a telemetry read that failed is the word
UNKNOWN (`SchedulerViewModel.kt:147-153`), and a stats read that failed is four
dashes with nothing said, or a count this device made from the list
(`SchedulerViewModel.kt:184-185`). §2.2 declares each.

A second claim this card cannot make, and says so: **a task created here
runs.** Read in CIRISAgent v3.0.13's source and not run, a task made through
`POST /v1/scheduler/tasks` is quarantined at its first due time and never runs
(§3, "What the agent does with a created task"). The screen offers Create, and
the only sign of that outcome it can draw is a row whose chip reads "Failed" and
a number on the Quarantined tile.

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
    tag: "proposed:row_scheduler_task"
  - ceg: approach:{goal_id}
    bind: {goal_id: "morning-digest"}
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "WHY IT RUNS — today a free-text `goal_description` the person types (mobile.scheduler_goal). CC 3.1.9.7 wants an approach bound to a Goal object; the route carries a sentence."
    tag: "proposed:txt_scheduler_task_goal"
    blocked_by: CIRISAgent#1208
  - ceg: x_private:schedule_cron
    use: emit
    type: string
    example: "0 9 * * *"
    renders: "the row's time line. cronToHumanReadable writes the expression back in English built in code (CIRISApiClient.kt:17986): 'Daily at 9:00'. A task that runs once draws 'One-time:' and the timestamp as sent (gap row-words-built-in-code). The form's own 'Every 2h' (0 */2 * * *) comes back as 'Daily at */2:00' (gap every-2h-drawn-as-daily)"
    tag: "proposed:txt_scheduler_task_when"
  - ceg: x_private:task_status
    use: display-only
    type: "enum[PENDING,ACTIVE,COMPLETE,FAILED,CANCELLED]"
    example: "PENDING"
    renders: "the status chip on the row. The wire names five values (routes/scheduler.py:34); a v3.0.13 list carries PENDING, ACTIVE and FAILED only, because a completed or cancelled task leaves the list. FAILED is a quarantined task"
    tag: "proposed:chip_scheduler_task_status"
  - ceg: x_private:deferral_count
    use: display-only
    type: int
    example: 3
    renders: "'Deferred 3x' (mobile.scheduler_deferred), drawn only above 0: the agent put this off, and how often is a fact about the agent"
    tag: "proposed:txt_scheduler_task_deferred"
  - ceg: x_private:task_count
    use: display-only
    type: int
    example: 4
    renders: "'4 tasks' beside the list's heading (mobile.scheduler_task_count): this device's count of the rows the answer listed, at most 50. Drawn today in every state, as '0 tasks' when nothing was read (gap task-count-drawn-unread)"
    tag: "proposed:stat_scheduler_listed"
  - ceg: x_private:tasks_pending
    use: display-only
    type: int
    example: 2
    renders: "the Pending tile: every task the scheduler holds as active (service.py:957), whatever its status word"
    tag: "proposed:stat_scheduler_pending"
  - ceg: x_private:recurring_tasks
    use: display-only
    type: int
    example: 1
    renders: "the Recurring tile: the active tasks that carry a cron expression"
    tag: "proposed:stat_scheduler_recurring"
  - ceg: x_private:tasks_completed_total
    use: display-only
    type: int
    example: 41
    renders: "the Completed tile: completions counted in memory since the agent started, so it returns to 0 when the agent restarts"
    tag: "proposed:stat_scheduler_completed"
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
    renders: "the state card above the tiles (mobile.scheduler_cognitive), read from telemetry and not from the scheduler. The wire's word is lowercase and is drawn as received, with one of the mobile.scheduler_state_*_desc lines under it (gap agent-state-word-as-received)"
    tag: "proposed:state_scheduler_agent_state"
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
(`CIRISApiClient.kt:17948`) is free text the person typed into
`mobile.scheduler_goal`. So the card can render a reason and cannot join it to
anything — which is exactly the split-truth that rule closes.

**A stats read that was not answered draws "—" in the tiles, never 0.** CSD/3
§3: reading a missing value as a zero is a score where there is none. The dash
cannot say why there is no number, so the card adds a block that does
(`state_scheduler_counts`, §2.1).

The rows below are the list's states. The tiles' read and the state card's read
each have a block of their own in §2.1.

```yaml csd:states
populated: {tag: "proposed:state_scheduler_list__populated", renders: "one card per task under the heading. Nothing marks this state today: scheduler_list is the scroll list of the whole page, drawn in every state (gap list-state-not-said)"}
empty:     {tag: scheduler_empty, renders: "'No Scheduled Tasks' and 'Create a task to schedule automated actions' (SchedulerScreen.kt:208): drawn only after a list read that succeeded and listed no task"}
loading:   {tag: scheduler_loading, renders: "a spinner (SchedulerScreen.kt:138). The card draws it in place of the rows; the Kotlin draws it at the top of the page and leaves the last answer under it"}
error:     {tag: scheduler_error, renders: "'Couldn't read this' and its second line (mobile.state_read_failed, mobile.state_read_failed_body), from ReadFailureBlock (SchedulerScreen.kt:199): no answer, or a status with no reason id. Under them, in muted type, the exception's English message ('Failed to fetch scheduled tasks: HTTP 503 ...'), which the shared StateBlock draws for every read failure (StateBlock.kt:159-160)"}
not_on_this_node: {tag: scheduler_not_on_this_node, renders: "'This device doesn't have an AI assistant scheduler.' (mobile.scheduler_not_on_this_node): a 404 from a host with no such route"}
refused:   {tag: "proposed:state_scheduler_list__refused", renders: "the agent is stopped by its owner: a 423 whose detail.kind says so, drawn with notice.stop.text. Not built: drawn today as the error block (gap owners-stop-drawn-as-failed)"}
```

`empty` and `error` are drawn differently, and since the list's failure was kept
the difference is reachable: a list read that fails draws `scheduler_error`, a
404 draws `scheduler_not_on_this_node`, and the empty card waits for a read that
succeeded. What is still drawn as something else is declared in §2.2.

### 2.1 The screen as a function of its inputs (CSD/5)

The three blocks below describe the page: its three reads (the list, the stats
and what the agent is doing), each with a block that says its state; the four
tiles; the list; the cancel of a task; and the create form as something that
opens and closes.
`packaging/check_csd5.py` walks every state they allow and checks the registry's
laws in each (`FSD/CSD5.md`). What is inside the form is in a fourth fence the
gate does not check, because one string it needs does not exist yet ("The form
is a draft", after the blocks).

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
| 404 from a host with no such route: the node's own when no agent is folded in, or an agent that does not mount the route | `not_here` | `not_on_this_node` |
| a status with a sentence and no id (the agent's 500 `detail=str(e)` and its 503 `Task scheduler service not available`, the node's 502 when it cannot reach the agent, which has an id from 0.7.7 on, §3), no answer at all, or a 200 that cannot be read | the read is `failed` | `error` |
| 401 | not in the model: the session layer answers it (`SessionRetry`, `CIRISApiClient.kt:266-271`) | the shell's sign-in |

**The cancel is confirmed, and that waits on a ruling.**
`DELETE /v1/scheduler/tasks/{task_id}` signs no row. The scheduler deletes the
task from memory (`service.py:735-764`). A cancelled task is not listed again,
no route restores it, and the list never carried its trigger prompt
(`ScheduledTaskResponse`, `routes/scheduler.py:28-40`), so a person cannot type
it again from what this screen showed. That is a write with no way back. The
registry's L6 (`packaging/csd5/ui_primitives.json`, draft 7) ends with two
sentences that both bear on it: "A write that signs no row is confirmed when it
cannot be undone", and "A stop is confirmed or one step as CC 4.5.13 places it."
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
`refused`, and the line it draws cannot say which of the two it was (§3 carries
the ask for ids). The list is read again after a decline too: a 404 means the
list that offered the task is old, or that the row is one of the dream schedules
the list carries and the scheduler does not hold. Those are listed as PENDING or
ACTIVE (`routes/scheduler.py:147-154`), so Cancel is drawn on them, and each
cancel of one answers 404 (§3).

**What the model leaves out** (`CSD5.md` §6, and these):

* *Order and time.* The view model asks the three reads one after another
  (telemetry, stats, tasks) and draws all three answers in one update when the
  last arrives (`SchedulerViewModel.kt:142-201`). In the model each read answers
  on its own. Nothing polls: `startPolling` reads once when the screen opens.
* *A write in flight.* The model's writes answer in one step. The Kotlin
  disables the form's fields and both of its buttons while the POST is out
  (`isCreatingTask`); the cancel has no in-flight state at all.
* *Which task.* The sheet is one instance. The model does not carry which row
  opened it.
* *Who may write.* Create and Cancel need ADMIN on the agent
  (`routes/scheduler.py:295`, `:377`); the three reads need any session. No read
  on this screen carries the caller's role, so the model has no role, and a 403
  is the write's `declined` (§7, question 5).
* *More than fifty.* The client asks for `limit=50`. The agent cuts the list to
  the limit and then counts what is left (`routes/scheduler.py:221-233`), so no
  member of the answer says that more tasks exist.
* *What a row says.* The status word, the time phrase and the goal are text. The
  model has that they are drawn, not what they say.
* *The second +.* The floating button (`SchedulerScreen.kt:110`) is a second
  drawing of `create` and carries no tag.
* *`entry`.* It is the screen asking when it opens, not a press. The tag derived
  for it, `btn_scheduler_entry`, exists in no Kotlin and is never drawn.
* *The untagged error card.* `SchedulerScreen.kt:147-162` draws `state.error` as
  received. A failed read cannot set it, because each read has its own catch;
  today it carries the cancel's failure sentence and whatever `refresh()`'s
  outer catch caught. The model has the two cancel lines in its place.
* *Back on a narrow window.* The top bar's arrow is drawn on a wide window only
  (`SchedulerScreen.kt:65`). On a narrow one the shell's own control goes back
  (CSD-149), so `back` is absent there.
* *This device's own reminder.* After a create the agent accepted, the client
  plans a notification on this device (§3, "On this device"). No input of this
  card says so, and neither does the form (gap `device-reminder-not-said`).

The old tags, and what CSD/5 derives for them (`check_csd5.py --tags CSD-012`
prints the same):

| derived (this model) | the Kotlin today |
|---|---|
| `card_scheduler_page` | `scheduler_list`: the page's scroll list, drawn in every state, holding the state card, the tiles and the list (`SchedulerScreen.kt:123-127`); `/scroll` reaches the page through it |
| `state_scheduler_list` (value: the state) | none: no tag says which state the list is in |
| `state_scheduler_list__loading` | `scheduler_loading`: a spinner at the top of the page, above whatever was drawn before (`:132-144`) |
| `state_scheduler_list__error`, `state_scheduler_list__not_on_this_node` | `scheduler_error`, `scheduler_not_on_this_node`, both from `ReadFailureBlock(tagPrefix = "scheduler")` (`:199-203`) |
| `state_scheduler_list__empty` | `scheduler_empty` (`:208`) |
| `state_scheduler_list__idle`, `state_scheduler_list__populated`, `state_scheduler_list__refused` | none |
| `stat_scheduler_quarantined` | `scheduler_stat_dead_lettered`, with its value (`:358`) |
| `stat_scheduler_pending`, `stat_scheduler_recurring`, `stat_scheduler_completed`, `stat_scheduler_listed` | none: three tiles and the heading's count, all untagged |
| `state_scheduler_counts` and its states | none |
| `state_scheduler_agent_state` and its states | none: `CognitiveStateCard` is untagged |
| `row_scheduler_task.<task>`, `chip_scheduler_task_status.<task>`, `txt_scheduler_task_goal.<task>`, `txt_scheduler_task_when.<task>`, `txt_scheduler_task_deferred.<task>`, `btn_scheduler_cancel.<task>` | none: `ScheduledTaskCard` registers no tag |
| `sheet_scheduler_cancel_task` and its slots, `txt_scheduler_cancel_declined`, `txt_scheduler_cancel_unknown` | none: not built |
| `card_scheduler_create_form`, `btn_scheduler_create_close` | none: `CreateTaskDialog` registers no tag |
| `btn_scheduler_back`, `btn_scheduler_create`, `btn_scheduler_refresh` | the same names (`:68`, `:84`, `:94`) |

```yaml csd:inputs
context: [window]
local:
  # The create form is open (SchedulerScreenState.showCreateDialog). What is in the form is the csd5-draft fence below.
  creating:      {type: bool}
  # The last cancel's outcome, drawn until the next refresh or the next cancel.
  #   declined: the AI assistant answered no. Its answers carry a sentence and no id (404 "Task not found: <id>",
  #     403 "Insufficient permissions. Requires ADMIN role or higher."); the owner's stop (423) carries `detail.kind`.
  #   unknown: no answer, a 5xx, or a reply that is not the AI assistant's. It is not known whether the task was cancelled.
  cancel_result: {type: enum, values: [none, declined, unknown]}
reads:
  # GET /v1/scheduler/tasks?limit=50 (CIRISAgent v3.0.13, routes/scheduler.py:186; any signed-in session).
  #   listed: 200 {data: {tasks, total, active_count, recurring_count}}.
  #   refused: 423 {detail: {kind, message, since}}, the owner's stop (middleware/held_allowlist.py); `kind` is the id.
  #   not_here: a bare 404. This host has no such route: no AI assistant is attached (CIRISServer v0.7.5, src/compose.rs:1618).
  # A status with a sentence and no id (500, 503) is `failed`, and so is the node's 502, with its id or without.
  tasks:
    via: {verb: GET, path: /v1/scheduler/tasks}
    of: []
    carries:
      answer: {type: enum, values: [listed, refused, not_here], keyed_on: kind, served_by: agent}
      # At least one task is listed.
      rows: {type: bool, facet: data}
      # A listed task still stands (its status is PENDING or ACTIVE): the ones Cancel is drawn on (SchedulerScreen.kt:492).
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
  # trigger prompt, so it cannot be typed again from this screen. No way back, so it is confirmed (L6).
  cancel:
    via: {verb: DELETE, path: "/v1/scheduler/tasks/{task_id}"}
    sends: []
    row: null
    way_back: none
    confirm: true
    observed_by: tasks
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
  # The page itself: the scroll list that holds everything below (SchedulerScreen.kt:123-127).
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
  - {id: task, primitive: ItemRow, of: tasks, per: task, present: has_rows}
  - {id: task_status, primitive: Chip, of: tasks, per: task, present: has_rows}
  - {id: task_goal, primitive: FieldRow, of: tasks, per: task, present: has_rows}
  - {id: task_when, primitive: FieldRow, of: tasks, per: task, present: has_rows}
  - {id: task_deferred, primitive: FieldRow, of: tasks, per: task, present: "has_rows and tasks.deferred"}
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
  # The create form, over the page.
  - {id: create_form, primitive: CardShell, present: creating}
```

```yaml csd:acts
acts:
  # Not a press: the screen asks its three reads when it opens (CIRISApp.kt, Screen.Scheduler -> startPolling -> refresh).
  - {id: entry, present: "tasks = idle", effect: [{ask: tasks}, {ask: stats}, {ask: overview}]}
  - {id: refresh, present: "not creating", effect: [{set: {cancel_result: none}}, {ask: tasks}, {ask: stats}, {ask: overview}]}
  - {id: back, present: "window = wide and not creating", effect: [{leave: true}]}
  - {id: create, present: "not creating", effect: [{set: {creating: true}}]}
  - {id: create_close, present: creating, effect: [{set: {creating: false}}]}
  - {id: cancel, per: task, present: "can_cancel and not creating", effect: [{set: {cancel_result: none}}, {open: cancel_task}]}
```

**Reading the blocks.** `refresh`, `back`, `create` and a row's `cancel` are
absent while the form is open: the form is a dialog over the page, and nothing
under it can be pressed. A row's Cancel is drawn only where the list names a
task that is PENDING or ACTIVE (`tasks.standing`), as the Kotlin draws it
(`SchedulerScreen.kt:492`). Each tile is always drawn and shows a number only
when the stats answered and sent it; the Quarantined tile also needs the answer
to carry `tasks_dead_lettered`, which v3.0.13 always sends and an agent older
than CIRISAgent#934 does not (the member's own description names that issue,
`routes/scheduler.py:80-83`).

**The form is a draft.** The fence below is not checked by the gate, which reads
only the `id:`s it names. It holds the inside of the create form: six inputs,
the two bodies one Create button can send, the two outcome lines, and the Create
button itself.

*Why it is a draft.* Create is disabled until the name, the goal, the trigger
and the time are filled (`SchedulerScreen.kt:658-659`), and a disabled Action
names the sentence that says why (L5). No string of the English bundle says it.
The key the fence names, `mobile.scheduler_create_reason`, does not exist yet;
its English would be "Fill in the name, the goal, the trigger and the time
first." The gate refuses a `reason:` the bundle does not hold, and this card
does not write `reason: null`.

*Whose the mismatch is.* The client's. The bundle lacks the string and the
Kotlin draws none (gap `create-off-without-reason`).

*What moves it into the gated blocks.* Add the string to the bundle through the
translate lane. Then move the fence's `local:` and `writes:` into `csd:inputs`,
its `view:` into `csd:view` and its `acts:` into `csd:acts`, and add the parts
split written out after the fence.

```yaml csd5-draft
local:
  # What the person typed. The dialog keeps them only while it is open (SchedulerScreen.kt:525-530, `remember`).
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
  #     field over its length); the owner's stop (423) carries `detail.kind`.
  #   unknown: no answer, a 5xx, or a reply that cannot be read. It is not known whether the task was created.
  create_result: {type: enum, values: [none, declined, unknown], lives_while: creating}
writes:
  # POST /v1/scheduler/tasks (routes/scheduler.py:291; ADMIN). Signs no row; Cancel undoes it, so one step.
  #   create_repeating sends {name, goal_description, trigger_prompt, schedule_cron}.
  #   create_once sends {name, goal_description, trigger_prompt, defer_until}, the time worked out from the hours typed.
  create_repeating: {via: {verb: POST, path: /v1/scheduler/tasks}, sends: [name, goal, prompt, cron], row: null, confirm: false, observed_by: tasks}
  create_once:      {via: {verb: POST, path: /v1/scheduler/tasks}, sends: [name, goal, prompt, hours], row: null, confirm: false, observed_by: tasks}
view:
  - {id: name, primitive: Field, var: name, present: creating}
  - {id: goal, primitive: Field, var: goal, present: creating}
  - {id: prompt, primitive: Field, var: prompt, present: creating}
  - {id: repeating, primitive: Choice, var: repeating, present: creating}
  - {id: cron, primitive: Field, var: cron, present: "creating and repeating"}
  - {id: hours, primitive: Field, var: hours, present: "creating and not repeating"}
  - {id: create_declined, primitive: FieldRow, present: "creating and create_result = declined"}
  - {id: create_unknown, primitive: FieldRow, present: "creating and create_result = unknown"}
acts:
  # The three ready-made times under the cron field. Each writes its expression into the field; a text in this model
  # is filled only by the Field's own step, so the press itself changes nothing here.
  - {id: cron_preset, per: preset, present: "creating and repeating", effect: []}
  # One button, "Create". Which body it sends follows the switch, so the model has it once for each.
  - id: submit_repeating
    present: "creating and repeating"
    enabled: "name != blank and goal != blank and prompt != blank and cron != blank"
    reason: mobile.scheduler_create_reason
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
    effect:
      - {set: {create_result: none}}
      - issue: create_once
        on_ok:      [{set: {creating: false}}, {ask: tasks}, {ask: stats}, {ask: overview}]
        on_refused: [{set: {create_result: declined}}]
        on_fail:    [{set: {create_result: unknown}}, {ask: tasks}, {ask: stats}, {ask: overview}]
```

*What the draft says.* One Create button sends one of two bodies, by the switch:
`{name, goal_description, trigger_prompt, schedule_cron}` for a task that
repeats, or `{name, goal_description, trigger_prompt, defer_until}` for one that
runs once, the time worked out on this device from the hours typed. Each signs
no row and Cancel takes it back, so each takes one step. The agent's refusals of
a create carry a sentence and no id: 400 `Invalid cron expression: …`, 400 for
both times or neither, 403 for a caller below ADMIN. A field left empty or over
its length is a 422 with the framework's list of field errors and no id of the
agent's. So the outcome is `declined`, drawn in the form as one line in the
person's language and not as the agent's sentence. No answer is
`unknown`: it is not known whether the task was created, and the three reads are
asked again. The Kotlin draws the response body as received for both (gap
`create-outcomes-collapsed`). The three ready-made times write a cron expression
into the field; in the model a text is filled only by its own Field, so
`cron_preset` changes nothing there.

*What the walk of the whole says.* Spliced into the gated blocks in a scratch
copy, with `mobile.common_required` standing in for the missing key, the card
walks 375,594 states and breaks no law. That is over the 300,000 a card may
have, so the merge needs the split below, with which it walks 100,646 (the form
94,570, the page 6,076), no law broken and no dead end. `create` and
`create_close` sit in the form's part because they change `creating`, the
crossing that makes the form's items reachable.

    crossings: [creating, tasks, stats, overview]
    parts:
      page:
        inputs: [window, cancel_result, creating, tasks, stats, overview, cancel, sheet]
        instances: [page, agent_state, counts, pending, recurring, completed, quarantined, listed, list, task,
          task_status, task_goal, task_when, task_deferred, cancel_declined, cancel_unknown, cancel_task,
          entry, refresh, back, cancel]
      form:
        inputs: [creating, tasks, stats, overview, name, goal, prompt, repeating, cron, hours, create_result,
          create_repeating, create_once]
        instances: [create_form, create, create_close, name, goal, prompt, repeating, cron, hours,
          create_declined, create_unknown, cron_preset, submit_repeating, submit_once]

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than what §2 and
§2.1 say, with a pattern that holds while it is so. `check_csd_code_gaps.py`
fails when an entry's pattern stops holding, so closing a gap means deleting its
entry in the same commit.

```yaml csd:code_gaps
- id: agent-state-failure-drawn-as-unknown
  card: 'the block for what the agent is doing says its state (state_scheduler_agent_state): loading while the read is out, error when it failed, refused while the owner''s stop stands, not_on_this_node for a host with no such route, and unknown only when the answer itself says UNKNOWN (CSD/5 L3)'
  code: 'refresh() starts from the word UNKNOWN and keeps it when the telemetry read throws (the catch only logs), so before the first answer, and after a read that failed, was refused or found no route, the card draws UNKNOWN with "Unknown state" under it, as if the agent had answered so; while a read is out the last word stays drawn under the spinner; CognitiveStateCard carries no tag'
  issue: 'CIRISClient#705'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SchedulerViewModel.kt
  open_while: 'var cognitiveState = "UNKNOWN"'
- id: counts-state-not-drawn
  card: 'the read behind the four tiles says its state (state_scheduler_counts): loading, error, refused, not_on_this_node or populated'
  code: 'nothing says which state the stats read is in: before the first answer the tiles are em dashes, while a read is out the last numbers stay drawn, and a read that failed, was refused or found no route draws em dashes (in Pending and Recurring the list''s counts instead when the list was read, gap tiles-fall-back-to-the-list); the failure is only logged'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SchedulerScreen.kt
  open_until: '"state_scheduler_counts"'
- id: tiles-fall-back-to-the-list
  card: 'Pending and Recurring are the stats answer''s own numbers (tasks_pending, recurring_tasks), or an em dash when the stats were not read (CSD/5 L4)'
  code: 'when the stats read failed and the list was read, the two tiles draw this device''s count over the rows listed: at most 50 rows, dream schedules included, and for Pending only the rows whose status is PENDING, where the agent''s tasks_pending counts every active task'
  issue: 'CIRISClient#705'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SchedulerViewModel.kt
  open_while: 'statsData\?\.(recurringTasks|tasksPending) \?: tasks'
- id: list-state-not-said
  card: 'the list is in exactly one state and says which (state_scheduler_list, whose value is the state): idle before the first ask, loading in place of the rows while a read is out, then error, refused, not_on_this_node, empty or populated'
  code: 'no tag carries the list''s state: scheduler_list is the scroll container of the whole page (card_scheduler_page here), drawn in every state with no value; the spinner (scheduler_loading) is drawn above the last answer, so old rows, old tiles and an old failure block stay drawn while a read is out, on a second visit as well; before the first answer, and for a list that has tasks, nothing marks the state'
  issue: 'CIRISClient#705'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SchedulerScreen.kt
  open_until: '"state_scheduler_list"'
- id: task-count-drawn-unread
  card: 'the count beside the list''s heading is drawn only when the list was read (stat_scheduler_listed, CSD/5 L4); otherwise an em dash'
  code: 'the heading draws state.tasks.size in every state: "0 tasks" before the first answer, after a read that failed and on a host with no scheduler'
  issue: 'CIRISClient#705'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SchedulerScreen.kt
  open_while: 'state\.tasks\.size\.toString\(\)'
- id: owners-stop-drawn-as-failed
  card: 'a 423 whose detail.kind is the owner''s stop is the refused state of each block, drawn with the sentence that says the agent is stopped by its owner (notice.stop.text)'
  code: 'the three calls throw on every status but 2xx with the status alone in the message (the list''s and the stats'' calls log the body and do not read it), so the owner''s stop is drawn as a read that failed (the list), as four dashes (the tiles) and as UNKNOWN (the state)'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SchedulerViewModel.kt
  open_until: 'AgentHeldException|stopped_by_owner|Refused'
- id: empty-envelope-drawn-as-empty
  card: 'empty is a 200 whose data lists no task; a 200 with no data cannot be read and is error'
  code: 'getScheduledTasks turns a 200 with no data into an empty list, which the screen draws as "No Scheduled Tasks"'
  issue: 'CIRISClient#705'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'No data in response, returning empty list'
- id: cancel-sent-without-confirm
  card: 'Cancel on a row opens a sheet that names the task and says it cannot be brought back, and the DELETE is sent from the sheet''s confirm (sheet_scheduler_cancel_task; CSD/5 L6, a write that signs no row and has no way back)'
  code: 'the row''s Cancel sends the DELETE at the tap'
  issue: 'CIRISClient#728'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SchedulerScreen.kt
  open_until: '(?s)\A(?=.*ConfirmSheet)(?=.*sheet_scheduler_cancel_task)'
  blocked_on: 'section 7, question 1: whether a late cancel of a scheduled task can harm a person, which would make it a stop that takes one step (CC 4.5.13)'
  decides: 'the owner; CIRISConstitution for the reading of CC 4.5.13'
- id: cancel-outcomes-collapsed
  card: 'a cancel the agent declined and a cancel that got no answer are two lines (txt_scheduler_cancel_declined, txt_scheduler_cancel_unknown), each in the person''s language; the earlier line goes when the next cancel starts, and after either outcome the three reads are asked again'
  code: 'cancelScheduledTask returns false for every status but 2xx and for no answer alike; the view model then draws one English sentence written in code, in a card with no tag, keeps it until the next refresh, and asks nothing again'
  issue: 'CIRISClient#705'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SchedulerViewModel.kt
  open_while: 'error = "Failed to cancel task"'
- id: rows-untagged
  card: 'a task is row_scheduler_task.<task>, with chip_scheduler_task_status, txt_scheduler_task_goal, txt_scheduler_task_when and txt_scheduler_task_deferred, and its Cancel is btn_scheduler_cancel.<task>'
  code: 'ScheduledTaskCard registers no tag, so a flow can neither find a task nor press its Cancel'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SchedulerScreen.kt
  open_until: '(?s)\A(?=.*row_scheduler_task)(?=.*chip_scheduler_task_status)(?=.*txt_scheduler_task_goal)(?=.*txt_scheduler_task_when)(?=.*txt_scheduler_task_deferred)(?=.*btn_scheduler_cancel)'
- id: tiles-untagged
  card: 'the tiles are stat_scheduler_pending, stat_scheduler_recurring, stat_scheduler_completed and stat_scheduler_quarantined, each with its value, and the heading''s count is stat_scheduler_listed'
  code: 'only the fourth tile is tagged, as scheduler_stat_dead_lettered'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SchedulerScreen.kt
  open_until: '(?s)\A(?=.*stat_scheduler_pending)(?=.*stat_scheduler_recurring)(?=.*stat_scheduler_completed)(?=.*stat_scheduler_quarantined)(?=.*stat_scheduler_listed)'
- id: create-form-untagged
  card: 'the form is card_scheduler_create_form and its close is btn_scheduler_create_close; its fields, switch, ready-made times and Create carry the tags the draft fence derives'
  code: 'CreateTaskDialog registers no tag at all, and the floating + is a second drawing of btn_scheduler_create with no tag'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SchedulerScreen.kt
  open_until: '(?s)\A(?=.*card_scheduler_create_form)(?=.*btn_scheduler_create_close)'
- id: create-off-without-reason
  card: 'Create, disabled until the name, the goal, the trigger and the time are filled, draws the sentence that says so (mobile.scheduler_create_reason, a key the bundle does not hold yet; CSD/5 L5)'
  code: 'the button is disabled with no sentence'
  issue: 'CIRISClient#705'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SchedulerScreen.kt
  open_until: 'scheduler_create_reason'
- id: create-outcomes-collapsed
  card: 'a create the agent declined and a create that got no answer are two lines in the form, each in the person''s language; after no answer the three reads are asked again'
  code: 'createScheduledTask throws one exception for every status but 2xx with the response body in its message, the dialog draws that text as received, and nothing is asked again'
  issue: 'CIRISClient#705'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SchedulerViewModel.kt
  open_while: 'createTaskError = e\.message'
- id: row-words-built-in-code
  card: 'the status chip and the time line are in the person''s language, from the bundle'
  code: 'statusDisplay and cronToHumanReadable build English in code ("Scheduled", "Daily at 9:00", "Weekly on Monday at 9:00"), and a task that runs once draws "One-time:" and the timestamp as sent'
  issue: 'CIRISClient#705'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: '"PENDING" -> "Scheduled"|"Daily at \$hour|"One-time: \$deferUntil'
- id: agent-state-word-as-received
  card: 'the state card''s word is in the person''s language, from the bundle, above its line'
  code: 'CognitiveStateCard draws the wire''s word as received ("work", lowercase, in every language) above the bundle''s line for it'
  issue: 'CIRISClient#705'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SchedulerScreen.kt
  open_while: 'text = state,'
- id: every-2h-drawn-as-daily
  card: 'the time line says when the task runs: a task made with the form''s own "Every 2h" (0 */2 * * *) reads as every two hours'
  code: 'cronToHumanReadable tries "daily" first, and its test asks only that the minute and the hour are not "*", so 0 */2 * * * is drawn "Daily at */2:00" and the branch for every N hours below it is never reached'
  issue: 'CIRISClient#705'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: '(?s)minute != "\*" && hour != "\*" && dayOfMonth == "\*" && month == "\*" && dayOfWeek == "\*" ->\s*"Daily at \$hour.*hour\.removePrefix\("\*/"\)'
- id: long-delays-sent-wrong
  card: 'a task that runs once is sent for the time typed: that many hours from now'
  code: 'the dialog multiplies the hours as a 32-bit number before it makes milliseconds of them, so more than 596,523 hours (about 68 years) wraps round to a wrong time, at first one in the past, and a number too long for 32 bits is sent as one hour from now'
  issue: 'CIRISClient#705'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SchedulerScreen.kt
  open_while: 'toIntOrNull\(\) \?: 1|hours \* 60 \* 60 \* 1000L'
- id: device-reminder-not-said
  card: 'the form says what Create does on this device as well as on the agent, and Create does only that'
  code: 'after a create the agent accepted, createTask plans a notification on this device (enableNotification is true and nothing on the screen changes it) at a time worked out on the device, which reads only the minute and the hour of a cron expression; the form says nothing of it'
  issue: 'CIRISClient#705'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SchedulerViewModel.kt
  open_while: 'enableNotification: Boolean = true'
```

**Strings these need that the English bundle does not hold.** The reason Create
is off (`mobile.scheduler_create_reason`). The cancel sheet's title, its facts
(the task's name, when it runs, that it cannot be brought back) and its confirm
label. The two cancel lines and the two create lines (declined; no answer, so
not known). The status words, the time phrases and the words for what the agent
is doing (`mobile.scheduler_state_*_desc` holds only the line under each). A
label for the row's Cancel that is not the form's: both are
`mobile.common_cancel` today, one word for closing a form and for cancelling a
task. Strings that exist and fit:
`notice.stop.text` for `refused`, `mobile.state_read_failed` and
`mobile.state_read_failed_body` for `error`, `mobile.state_loading` for
`loading`, `mobile.state_not_on_this_node` for the two blocks that have no
sentence of their own.

## 3. Contracts (who)

Handlers are CIRISAgent v3.0.13's, under `ciris_engine/logic/adapters/api/`;
`service.py` is `ciris_engine/logic/services/lifecycle/scheduler/service.py`.

| value | endpoint | owner | state |
|---|---|---|---|
| the task list | `GET /v1/scheduler/tasks?limit=50` → 200 `{data: {tasks, total, active_count, recurring_count}}`; any session | CIRISAgent (`routes/scheduler.py:186`) | live: `CIRISApiClient.kt:15215` (`getScheduledTasks`). `limit` is 1 to 200. The list is the scheduler's active and quarantined tasks (`service.py:766-789`) and the dream schedules read from the graph (`routes/scheduler.py:117-180`), sorted by `defer_until`, cut to the limit, then counted (`:219-233`) |
| the tiles | `GET /v1/scheduler/stats` → 200 `{data: {tasks_scheduled_total, tasks_completed_total, tasks_failed_total, tasks_dead_lettered, tasks_pending, recurring_tasks, oneshot_tasks, scheduler_uptime_seconds}}`; any session | CIRISAgent (`routes/scheduler.py:249`) | live: `CIRISApiClient.kt:15276` (`getSchedulerStats`). `tasks_pending` is every task the scheduler holds as active (`service.py:957`); the totals are counted in memory since the agent started. The dream schedules the list carries are in none of these numbers |
| create a task | `POST /v1/scheduler/tasks {name, goal_description, trigger_prompt, schedule_cron or defer_until}` → 200 with the task; ADMIN | CIRISAgent (`routes/scheduler.py:291`) | live: `CIRISApiClient.kt:15329` (`createScheduledTask`). Refusals, each a sentence with no id: 400 both times or neither (`:312-320`), 400 `Invalid cron expression: …` (`:363-365`), 403 below ADMIN. A field empty or over its length (`:55-57`) is a 422 with the framework's list of field errors |
| cancel a task | `DELETE /v1/scheduler/tasks/{task_id}` → 200 `{data: {success, task_id, message}}`; ADMIN | CIRISAgent (`routes/scheduler.py:373`) | live: `CIRISApiClient.kt:15391` (`cancelScheduledTask`). 404 `Task not found: <id>` for an id the scheduler does not hold, a dream schedule's included (`:388-391`). It also clears a quarantined task (`service.py:756-762`), which this screen draws no control for |
| what the agent is doing | `GET /v1/telemetry/overview` → 200, read here for `cognitive_state` only; any session | CIRISAgent (`routes/telemetry.py:682`) | live: `CIRISApiClient.kt:12699` (`getUnifiedTelemetry`). The wire's values are lowercase (`schemas/processors/states.py:10-18`), or `"UNKNOWN"` |
| whether a past run happened | **no route** — `commitment_fulfillment:*`, CC 3.1.9.2 | CIRISNodeCore | **missing**; blocks `building` for `proposed:txt_scheduler_task_outcome` |
| a Goal object to bind the task to | **no route** — `goal:{scale}` / `approach:{goal_id}`, CC 3.1.9.7 | CIRISNodeCore | **missing**; blocks `building` for `proposed:txt_scheduler_task_goal` |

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
allowlist, `:31-49`). The client reads that body for the chat's send
(`AgentHeldException`, `CIRISApiClient.kt:877-883`) and for setup; the scheduler
calls do not, so here it is a thrown status (gap `owners-stop-drawn-as-failed`).

**No refusal of these routes has an id** except the 423. A 400, 403, 404, 500
or 503 is `{"detail": "<a sentence>"}`, and a 422 is the framework's list of
field errors (`{"detail": [{type, loc, msg}]}`). So the client cannot tell
"not allowed" from "no such task" from "bad time" except by status, and cannot
draw the reason in the person's language. Ask (CIRISAgent): a stable
id on each, as the node's refusals carry.

**What the agent does with a created task.** Read in v3.0.13's source and not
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
right, a task created on this screen is listed as Scheduled until it is due and
as Failed after, the Quarantined tile counts it, and it never runs. Tasks are
also held in memory only (`service.py:191-200`), so an agent that restarts lists
none of them, while its capabilities name `task_persistence` (`service.py:855`).
Both are CIRISAgent's to confirm or correct (§7, question 2).

**On this device.** `SchedulerScreenState.notificationOptions`
(`SchedulerViewModel.kt:23-27`, `:67`) is the device's and no host's. Nothing on
the screen draws or changes it, so it is always "notify, no calendar entry".
After a create the agent accepted, `createTask` plans a notification on this
device and, on Android, a worker (`SchedulerViewModel.kt:268-304`); a cancel the
agent accepted removes both (`:389-395`). The time is worked out on the device:
`calculateNextCronTrigger` reads only the minute and the hour of a cron
expression (`:346-374`), so "every 2 hours" and "weekly on Monday" both notify at
the next 9:00. On iOS the first create asks the person for permission to notify
(`ScheduledTaskNotifications.ios.kt:61-66`). On Android the worker posts
"Running: <name>" and "CIRIS is executing your scheduled task..." at that time
(`ScheduledTaskNotifications.android.kt:550-554`), in English written in code,
whether or not the agent ran anything. A browser does none of it. The form says
nothing of any of this (gap `device-reminder-not-said`; §7, question 4).

## 4. Flow (how)

More › This AI assistant › Scheduler, on a device whose agent holds at least
one task. The tags marked `proposed:` are not drawn yet (§2.2), so no step below
can be a flow today; `btn_scheduler_create` and `btn_scheduler_refresh` are
real.

```yaml
expect:
  state: populated
  visible: [btn_scheduler_create, btn_scheduler_refresh]
  count: {of: "proposed:row_scheduler_task.*", min: 1}
```

Create a task that repeats: `btn_scheduler_create`, fill the name, the goal and
the trigger, turn the switch on, pick "Daily 9am", press Create.

```yaml
expect:
  count: {of: "proposed:row_scheduler_task.*", min: 2}
  matches: {proposed:txt_scheduler_task_when: "Daily at 9:00"}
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
  count: {of: "proposed:row_scheduler_task.*", min: 1}
```

Point the client at an agent whose scheduler service is down (its 503) and
refresh.

```yaml
expect:
  state: error
  visible: [scheduler_error]
  absent: [scheduler_empty]
```

The last step is the one this card was written for. It holds for the list today
(`scheduler_error` is drawn and `scheduler_empty` is not). It does not hold for
the tiles or the state card, which draw dashes and the word UNKNOWN (§2.2).

## 5. QA plan

**The CSD/5 model (§2.1).** `check_csd5.py` reaches 4,036 states for the gated
blocks and finds no law broken and no dead end in any of them. The create form's
inside is a draft the gate does not walk (§2.1, "The form is a draft"). The
model is read from the Kotlin (`SchedulerScreen.kt`, `SchedulerViewModel.kt`,
`CIRISApiClient.kt`, `ReadFailure.kt`) and from the agent's and the node's
source at the versions §2.1 names. **Nothing of it was observed on a node**:
every `where:`, every classification of an answer and every claim of §3 is read
from source. Two unit tests pin parts of it:
`HonestStatesTest.scheduler_a_500_is_not_No_Scheduled_Tasks` (a failed list read
is kept, and the tiles' numbers stay unread) and `RuntimeGroupReviewTest` (the
create body, the quarantined count).

**Platforms.** All five. The create form draws no notification or calendar
control on any of them; what each platform does after a create is in §3, "On
this device", and is not asserted.

**Not tested here.** Whether a created task runs at its time: the suite cannot
wait a day, nothing on the wire reports a past run (the `commitment_fulfillment`
row), and by the reading in §3 it would not run. Notification permission
grants, which are a platform dialog.

**Upstream asks** (each with its evidence in §3):

- CIRISAgent: carry a `last_run_outcome` on `GET /v1/scheduler/tasks`, or say in
  the response that the agent does not track one. Today `last_triggered_at` says
  when it started and nothing says what happened, so a person who scheduled
  something cannot find out whether it worked.
- CIRISAgent: confirm or correct that a task created through the route is
  quarantined at its first due time, and that tasks do not survive a restart.
- CIRISAgent: a stable id on every refusal of the scheduler routes.
- CIRISAgent: say when the list was cut (a count taken before the cut, or a
  `truncated` member), and say which rows the DELETE can cancel: a dream
  schedule is listed and its cancel answers 404.
- CIRISAgent: a failed query for the dream schedules is answered as none
  (`routes/scheduler.py:178-180`), so a list can be short without saying so.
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
- *Active is not Pending.* `activeCount` comes from the list's `active_count`.
- *Back arrow* goes to This AI assistant.
- *A failed list read is drawn as failed*, and a 404 as "not on this device"
  (`tasksFailure`, `ReadFailureBlock`).

**Still open**
- Dream tasks from the graph are listed but `cancel_task` does not know their ids
  (404, shown as "Failed to cancel task"); the outcome of a fired task is not on
  the wire. `blocked_by: CIRISAgent#1208`.
- `cancelScheduledTask` collapses a 403, a 404, a 423, a 5xx and no answer into
  `false` (gap `cancel-outcomes-collapsed`).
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
2. *Does a task created here ever run, and does it survive a restart?* By the
   reading in §3 it does neither. **CIRISAgent decides** what is true and what
   the route should do; until then this screen offers a Create whose task is
   quarantined when it falls due.
3. *Should a quarantined row offer a way to clear it?* The DELETE clears one, and
   the screen draws Cancel only on PENDING and ACTIVE rows. **The owner decides.**
4. *Should the form say that this device will notify, and offer the choice?*
   The options exist in the state and nothing draws them. **The owner decides.**
5. *Should Create and Cancel be absent for a sign-in below ADMIN, and how does
   the client learn the role?* Both are drawn to every sign-in and a 403 is the
   answer. **The owner decides** the drawing; **CIRISAgent** says where the role
   is read.
6. *Should Create be offered where the list says there is no scheduler here, or
   while the agent is stopped by its owner?* The model offers it, as the Kotlin
   does, and the write is then declined or gets no answer. **The owner decides.**
7. *Is a failed read of the dream schedules a short list or a failed list?*
   **CIRISAgent decides** (§5).

**Stage:** building → building.
