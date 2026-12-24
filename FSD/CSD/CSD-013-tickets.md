# CSD-013 — Tickets (the duties other people's requests put on this node)

**CSD**: CSD-013 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, wave 1
**Flow**: unwritten — the tags below are the contract the flow will drive

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**Someone outside this node asked it to do something the operator is obliged to
do — see the ask, see the deadline, see whether it was met.** Every other card
under This AI assistant is about what the operator chose; this one is about what was
asked of them. The screen's own title is "Tickets & Privacy"
(`mobile.screen_tickets`), and the honest reading of that is: this is where a
data-subject request lands. Serves **`duty:{kind}`** (CC 3.1.1) — *an
obligation attached to a permission, the thing a permission-and-prohibition
grammar cannot express* — and composes with the CC 3.3.1 deletion ladder, where
`consent:deletion_sla:{days}` is the producer's commitment and
`consent:deletion_complete` is the producer's attestation that it was kept.

The falsifiable claim, and it fails today: **"completed" on this screen means
the duty was discharged.** `status == "completed"` is a row in the agent's own
ticket table (`routes/tickets.py`), written by the operator's own process. CC
3.1.1 says a duty's discharge is evidenced by
`commitment_fulfillment:{prior_contribution_id}` (CC 3.1.9.2). CC 3.3.1 D1
states that *the evidence of deletion is the absence, not a new artifact* — the
row withdrawn, superseded or hard-deleted — and that an affirmative
`consent:deletion_complete` is *evidence toward* it and never a substitute.
This screen shows none of them. It shows a word.

## 2. Surface (what)

```yaml csd:surface
surface: tickets
screen: Tickets
```

Under the destinations shell (CSD-149), which every person's app draws, the
screen is a page of More › This AI assistant (`nav_more_agent`; `ShellEntry.MORE_AGENT`
in `ShellDestination.kt`). It is offered only while the client has an AI
assistant: `ShellEntry.cards` drops every card `ShellEntry.isAgentOnly` names, and
every card of `MORE_AGENT` is one. **That placement is the one this card
disputes**, see §3. Inside the shell the screen draws no back arrow of its own:
the shell's arrow leaves it (§2.1, the draft fence).

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: duty:{kind}
    bind: {kind: dsar_access}
    use: display-only
    type: string
    example: "DSAR_ACCESS"
    renders: "the process chip on the row: which standard operating procedure (SOP) this request rides, drawn as the agent's id"
    tag: "chip_tickets_ticket_sop.*"
  - ceg: x_private:subject_email
    use: display-only
    type: string
    example: "someone@example.org"
    renders: "WHO ASKED: another living person's contact address, in a list"
    tag: "txt_tickets_ticket_email.*"
  - ceg: x_private:ticket_status
    use: display-only
    type: "enum[pending,assigned,in_progress,blocked,deferred,completed,cancelled,failed]"
    example: "pending"
    renders: "a coloured status chip (StatusBadge). Five of the agent's eight statuses have a word in the person's language; assigned, blocked and deferred are drawn as the wire word (gap status-words-missing)"
    tag: "chip_tickets_ticket_status.*"
  - ceg: x_private:ticket_deadline
    use: display-only
    type: timestamp
    example: "2026-10-25T00:00:00Z"
    renders: "Deadline, in the open row: the date the duty is owed by. Not drawn when the agent sends none"
    tag: "txt_tickets_ticket_deadline.*"
  - ceg: x_private:ticket_priority
    use: display-only
    type: int
    example: 9
    renders: "an URGENT chip at 8 and above (TicketData.isUrgent), whatever the status (§5.1 Q3); the number itself in the open row"
    tag: "chip_tickets_ticket_urgent.*"
  - ceg: consent:deletion_complete
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "WAS IT ACTUALLY DONE: not on this screen. CC 3.3.1 makes this the producer's attestation that revoked content was evicted; the wire carries a local status word instead."
    tag: "proposed:txt_tickets_ticket_deletion_complete"
    blocked_by: [CIRISAgent#1207, CIRISServer#671]
  - ceg: x_private:ticket_automated
    use: display-only
    type: bool
    example: true
    renders: "Automated, in the open row: the agent filed the ticket itself (its own proposals, core_tool_service/service.py:792); a request made on this screen is false"
    tag: "chip_tickets_ticket_automated.*"
```

**The deadline is `x_private:`, and no longer for want of a family.** The
registry now carries CC 3.3.1's three-segment leaves (`consent:deletion_sla:{days}`,
`consent:deletion_complete`, `consent:scope:{kind}`), so the field for whether
the deletion was done names `consent:deletion_complete` itself. The deadline is
still private: `consent:deletion_sla:{days}` is a producer's commitment, made
when it publishes, to delete within a window after a revocation. A ticket's
deadline is the day a request is owed by, the process's `deadline_days` counted
from the day it was filed (`routes/tickets.py`, `create_new_ticket`). No family
names that.

**The stat tiles cost a second full fetch of every ticket.**
`CIRISApiClient.getTicketStats` does not call a stats route; it calls
`listTickets(limit = 1000)` and counts in the client. So drawing four numbers
pulls up to a thousand other people's email addresses across the wire on every
refresh, the counts stop at a thousand with nothing to say so, and the `urgent`
tile is `priority >= 8` counted over every status, closed tickets included. A
count is not worth a thousand identities.

The rows below are the list's states, `state_tickets_list` in §2.1. A state the
Kotlin does not draw yet is written `proposed:` with its derived tag.

```yaml csd:states
populated: {tag: state_tickets_list, renders: "one card per ticket the AI assistant listed, newest first, at most 50. The block's own tag says it by its value, `populated`; tickets_list is the scroll list of the whole page, drawn in every state"}
empty:     {tag: tickets_empty, renders: "No tickets found (mobile.tickets_no_tickets): the AI assistant answered and listed no ticket. Also drawn today for the first frame, before anything is asked (gap empty-drawn-before-the-first-read)"}
loading:   {tag: tickets_loading, renders: "a spinner in place of the rows. The Kotlin draws it there on a first visit only; over rows it already has it draws a small one under them (gap rows-kept-under-a-reread)"}
error:     {tag: tickets_error, renders: "the read failed: no answer, or a status with a sentence and no id. The card draws mobile.state_read_failed and its second line; the Kotlin draws the view model's English sentence with the exception in it (gap error-drawn-as-exception-text)"}
refused:   {tag: "proposed:state_tickets_list__refused", renders: "the AI assistant is stopped by its owner: a 423 whose detail.kind says so. Drawn today as the error card (gap owners-stop-drawn-as-failure)"}
not_on_this_node: {tag: "proposed:state_tickets_list__not_on_this_node", renders: "a bare 404: the node has no AI assistant to pass the route to. Drawn today as the error card (gap no-assistant-drawn-as-failure)"}
```

**A failure in the agent's ticket store is not an error here.** The error card is
reached from the load path (`TicketsViewModel.fetchTickets` sets `error` when
the call throws), but the agent's `list_tickets` returns an empty list when its
store throws (CIRISAgent `persistence/models/tickets.py:435-469`), so the route
answers 200 with no tickets and the screen draws "No tickets found". That is the
agent's defect (§5, upstream asks); the card draws what was answered.

### 2.1 The screen as a function of its inputs (CSD/5)

The screen is a function of three reads, the person's two filters, the open
row and the create form. Every route is the AI assistant's: the app sends it to
the node, and a node with an assistant folded in passes every route it does not
serve itself to the assistant (CIRISServer v0.7.5 `src/compose.rs:1612-1627`;
`/v1/tickets` is one of `BRAIN_PREFIXES`, `src/brain_fold.rs:22-37`). Line
numbers below are CIRISAgent v3.0.13 and CIRISServer v0.7.5.

```yaml csd:inputs
local:
  # The filter row is open (TicketsScreen.kt `showFilters`, a remember: closed each time the screen opens).
  filters_open:  {type: bool}
  # The two filters. `all` asks for every ticket; `one` stands for any one option picked (below the blocks).
  status_filter: {type: enum, values: [all, one]}
  type_filter:   {type: enum, values: [all, one]}
  # A row is open and draws its detail (TicketsScreen.kt `expandedTicketId`). One row stands for every row.
  opened:        {type: bool, lives_while: has_rows}
  # The create form is open, for the process whose Create was pressed (TicketsScreenState.showCreateDialog).
  creating:      {type: bool}
  # What the person typed. The form keeps it only while it is open (CreateTicketDialog, `remember`).
  email:         {type: text, lives_while: creating}
  user_id:       {type: text, lives_while: creating}
  notes:         {type: text, lives_while: creating}
  # The last create's outcome.
  #   declined: the AI assistant answered no, drawn in the form, which stays open. Its answers: the owner's
  #     stop (423, detail.kind), and the framework's list of field errors (422).
  #   unknown: no answer, a 5xx (500, 501, the node's 502), or a reply that is not the AI assistant's (a bare 404).
  #     It is not known whether the request was made: the form closes, a line on the page says so, and the
  #     list and the counts are read again.
  create_result: {type: enum, values: [none, declined, unknown]}
reads:
  # GET /v1/tickets?limit=50 with status_filter and ticket_type when picked (routes/tickets.py:401-435,
  # `list_all_tickets`; any signed-in session). ADMIN, AUTHORITY and SYSTEM_ADMIN list every ticket; anyone else
  # only their own (`_sees_every_ticket`, `_owns_ticket`, :438-458).
  #   listed: 200 with a list of TicketResponse (:73-91), newest first.
  #   refused: 423 {detail: {kind, message, since}}, the owner's stop (middleware/held_allowlist.py); `kind` is the id.
  #   not_here: a bare 404. The node has no AI assistant to pass the route to (src/compose.rs:1619-1626).
  # A status with a sentence and no id (500, 503, the node's 502) is `failed`.
  tickets:
    via: {verb: GET, path: /v1/tickets}
    of: [status_filter, type_filter]
    carries:
      answer: {type: enum, values: [listed, refused, not_here], keyed_on: kind, served_by: agent}
      # At least one ticket is listed.
      rows: {type: bool, facet: data}
      # A listed ticket has priority 8 or more (TicketData.isUrgent).
      urgent: {type: bool, facet: data}
      # A listed ticket has a deadline, and one a completed_at (both Optional in TicketResponse).
      deadline: {type: bool, facet: data}
      completed: {type: bool, facet: data}
      # A listed ticket is automated: the agent filed it itself.
      automated: {type: bool, facet: data}
    where:
      - "tickets.answer = listed or not tickets.rows"
      - "tickets.rows or not tickets.urgent"
      - "tickets.rows or not tickets.deadline"
      - "tickets.rows or not tickets.completed"
      - "tickets.rows or not tickets.automated"
  # GET /v1/tickets?limit=1000, counted on this device (CIRISApiClient.getTicketStats): no count route exists.
  #   counted: 200; the tiles count the listed tickets by status, at most 1000 of them.
  #   refused and not_here: as for `tickets`.
  stats:
    via: {verb: GET, path: /v1/tickets}
    of: []
    carries:
      answer: {type: enum, values: [counted, refused, not_here], keyed_on: kind, served_by: agent}
      # At least one counted ticket has priority 8 or more.
      urgent: {type: bool, facet: data}
    where:
      - "stats.answer = counted or not stats.urgent"
  # GET /v1/tickets/sops (routes/tickets.py:209-235): the processes a request can be made under, then
  # GET /v1/tickets/sops/{sop} for each one (:238-281), one after another, for its deadline, stages and description.
  #   listed: 200 with a list of process ids; the four DSAR processes are always among them (default_dsar_sops.py).
  #   refused and not_here: as for `tickets`. A 500 "Tickets configuration not available" is `failed`.
  sops:
    via: {verb: GET, path: /v1/tickets/sops}
    of: []
    carries:
      answer: {type: enum, values: [listed, refused, not_here], keyed_on: kind, served_by: agent}
      # At least one process is listed.
      rows: {type: bool, facet: data}
    where:
      - "sops.answer = listed or not sops.rows"
  # GET /v1/tickets/{ticket_id} (routes/tickets.py:379-398), asked when a row is opened. The answer replaces the
  # row (TicketsScreenState.withTicket); a 404, for a ticket that is gone or is not the caller's, and a failure
  # leave the listed copy, which is still an answer. Nothing on the screen tells its outcomes apart.
  ticket_detail:
    via: {verb: GET, path: "/v1/tickets/{ticket_id}"}
    of: []
writes:
  # POST /v1/tickets {sop, email, user_identifier, notes} (routes/tickets.py:284-376; any signed-in session).
  # Signs no row. The agent files the request as pending and its work processor takes pending tickets up by
  # itself (work_processor.py:472-489, 757): an access request ends in an email of the person's data to the
  # address typed, a deletion request in the deletion (default_dsar_sops.py). This screen offers no cancel,
  # so a request once made has no way back from here, and it is confirmed (L6; §5.1 Q2).
  # A caller below ADMIN files a ticket for their own user id whatever they type (:352-354).
  create:
    via: {verb: POST, path: /v1/tickets}
    sends: [email, user_id, notes]
    row: null
    way_back: none
    confirm: true
    observed_by: tickets
defs:
  listed:    "tickets = ok and tickets.answer = listed"
  has_rows:  "tickets = ok and tickets.answer = listed and tickets.rows"
  counted:   "stats = ok and stats.answer = counted"
  has_types: "sops = ok and sops.answer = listed and sops.rows"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TicketsScreen.kt
instances:
  # The page: the scroll list that holds everything under the tiles (TicketsScreen.kt, the LazyColumn).
  - {id: page, primitive: CardShell, was: tickets_list}
  # The tiles (TicketStatsRow): each drawn once the count answered. Urgent is drawn only when one is counted.
  - {id: pending, primitive: Metric, of: stats, present: counted, shown: counted}
  - {id: in_progress, primitive: Metric, of: stats, present: counted, shown: counted}
  - {id: completed, primitive: Metric, of: stats, present: counted, shown: counted}
  - {id: urgent, primitive: Metric, of: stats, present: "counted and stats.urgent", shown: counted}
  # The processes a request can be made under (SOPProfilesSection), each with its Create.
  - id: request_types
    primitive: StateBlock
    of: sops
    states:
      idle:             "sops = idle"
      loading:          "sops = pending"
      error:            "sops = failed"
      refused:          "sops = ok and sops.answer = refused"
      not_on_this_node: "sops = ok and sops.answer = not_here"
      empty:            "sops = ok and sops.answer = listed and not sops.rows"
      populated:        has_types
  - {id: request_type, primitive: ItemRow, of: sops, per: sop, present: has_types, was: "row_tickets_request_type.${metadata.sop}"}
  # The filters (TicketFiltersSection). Picking one asks the list again for it.
  - {id: status_filter, primitive: Choice, var: status_filter, present: "filters_open and not creating", on_change: [{ask: tickets}], was: [opt_tickets_status_filter, "opt_tickets_status_filter.$status"]}
  - {id: type_filter, primitive: Choice, var: type_filter, present: "filters_open and not creating", on_change: [{ask: tickets}], was: [opt_tickets_type_filter, "opt_tickets_type_filter.$type"]}
  # The list.
  - id: list
    primitive: StateBlock
    of: tickets
    states:
      idle:             "tickets = idle"
      loading:          "tickets = pending"
      error:            "tickets = failed"
      refused:          "tickets = ok and tickets.answer = refused"
      not_on_this_node: "tickets = ok and tickets.answer = not_here"
      empty:            "listed and not tickets.rows"
      populated:        has_rows
    was:
      loading: tickets_loading
      error: tickets_error
      empty: tickets_empty
  # One card per ticket (TicketCard): its id, the status, type and process chips, URGENT, who asked, when.
  - {id: ticket, primitive: ItemRow, of: tickets, per: ticket, present: has_rows, was: "row_tickets_ticket.$id"}
  - {id: ticket_status, primitive: Chip, of: tickets, per: ticket, present: has_rows, was: "chip_tickets_ticket_status.$id"}
  - {id: ticket_type, primitive: Chip, of: tickets, per: ticket, present: has_rows, was: "chip_tickets_ticket_type.$id"}
  - {id: ticket_sop, primitive: Chip, of: tickets, per: ticket, present: has_rows, was: "chip_tickets_ticket_sop.$id"}
  - {id: ticket_urgent, primitive: Chip, of: tickets, per: ticket, present: "has_rows and tickets.urgent", was: "chip_tickets_ticket_urgent.$id"}
  - {id: ticket_email, primitive: FieldRow, of: tickets, per: ticket, present: has_rows, was: "txt_tickets_ticket_email.$id"}
  - {id: ticket_submitted, primitive: FieldRow, of: tickets, per: ticket, present: has_rows, was: "txt_tickets_ticket_submitted.$id"}
  # The open row's detail.
  - {id: ticket_priority, primitive: FieldRow, of: tickets, per: ticket, present: "has_rows and opened", was: "txt_tickets_ticket_priority.$id"}
  - {id: ticket_deadline, primitive: FieldRow, of: tickets, per: ticket, present: "has_rows and opened and tickets.deadline", was: "txt_tickets_ticket_deadline.$id"}
  - {id: ticket_updated, primitive: FieldRow, of: tickets, per: ticket, present: "has_rows and opened", was: "txt_tickets_ticket_updated.$id"}
  - {id: ticket_completed, primitive: FieldRow, of: tickets, per: ticket, present: "has_rows and opened and tickets.completed", was: "txt_tickets_ticket_completed.$id"}
  - {id: ticket_automated, primitive: Chip, of: tickets, per: ticket, present: "has_rows and opened and tickets.automated", was: "chip_tickets_ticket_automated.$id"}
  # What the last create came to when it is not known: on the page, once the form has closed.
  - {id: create_unknown, primitive: FieldRow, present: "create_result = unknown"}
  # The create form, over the page (CreateTicketDialog).
  - {id: create_form, primitive: CardShell, present: creating}
  - {id: email, primitive: Field, var: email, present: creating}
  - {id: user_id, primitive: Field, var: user_id, present: creating}
  - {id: notes, primitive: Field, var: notes, present: creating}
  - {id: create_declined, primitive: FieldRow, present: "creating and create_result = declined"}
  # Before the request is sent: the process, the address, the user id and the notes, and that it cannot be
  # taken back from this screen.
  - id: create_sheet
    primitive: ConfirmSheet
    while: creating
    shows: [email, user_id, notes]
    confirm:
      - issue: create
        on_ok:      [{set: {creating: false}}, {ask: tickets}, {ask: stats}, {ask: sops}]
        on_refused: [{set: {create_result: declined}}]
        on_fail:    [{set: {creating: false, create_result: unknown}}, {ask: tickets}, {ask: stats}]
```

```yaml csd:acts
acts:
  # Not a press: the screen asks its three reads when it opens (CIRISApp.kt, Screen.Tickets -> startPolling -> refresh).
  - {id: entry, present: "tickets = idle", effect: [{ask: tickets}, {ask: stats}, {ask: sops}]}
  - {id: refresh, present: "not creating", enabled: "tickets != pending", reason: mobile.common_loading, effect: [{set: {create_result: none}}, {ask: tickets}, {ask: stats}, {ask: sops}]}
  - {id: toggle_filters, present: "not creating", effect: [{toggle: filters_open}]}
  # A row opens and closes on a press of the card; opening it asks for that ticket again.
  - {id: expand, per: ticket, present: "has_rows and not opened and not creating", effect: [{set: {opened: true}}, {ask: ticket_detail}], was: "btn_tickets_expand.$id"}
  - {id: collapse, per: ticket, present: "has_rows and opened and not creating", effect: [{set: {opened: false}}], was: "btn_tickets_collapse.$id"}
  # Create on a process's card opens the form for that process.
  - {id: create, per: sop, present: "has_types and not creating", effect: [{set: {creating: true, create_result: none}}], was: "btn_tickets_create.${metadata.sop}"}
  - {id: create_close, present: creating, effect: [{set: {creating: false, create_result: none}}]}
  # Create Request: the sheet before the request is sent. Off until an address is typed.
  - {id: submit, present: creating, enabled: "email != blank", reason: mobile.tickets_email_required, effect: [{set: {create_result: none}}, {open: create_sheet}]}
```

**Reading the blocks.** The screen asks its three reads when it opens and again
on Refresh, which is off while the list's own read is out and says why with
"Loading..." (`mobile.common_loading`). A filter takes effect at once: the list
is asked again over it, and an answer to the old question is not drawn (L11).
The counts and the processes are not filtered. Nothing under the form can be
pressed while it is open: it is a dialog over the page. The page's reads still
answer behind it.

*The filters.* `one` stands for any one option, so the model checks one picked
value against All and not each of them. The status filter offers All and the
eight statuses the agent writes: pending, assigned, in_progress, blocked,
deferred, completed, cancelled and failed (the `update_ticket` tool's list,
`core_tool_service/service.py:1206-1216`). The second filter offers All and the
ticket types the agent files under. No route says which types those are: the
four processes the agent ships all file under `dsar`, and its own proposals,
which the list also holds, under `proposal` (`core_tool_service/service.py:62`).
What this filter should be is open (§5.1 Q4). The route also takes `sop=` and
`email=`; the view model carries both and nothing on the screen sets them.

*A row.* Each listed ticket is one card, keyed by its `ticket_id`. It draws the
id, the status, the type and the process, URGENT where the priority is 8 or
more, the address that asked and when it was filed. Opened, it draws the
priority, the deadline where there is one, when it last changed, when it was
completed where it was, and Automated where the agent filed it itself. The user
identifier and the notes, each where the agent sent one, are lines of the open
row the model does not follow. Opening a row asks for that ticket again and
draws the fresh copy; the model keeps no status for that read (CSD5.md §7.3),
because nothing on the screen tells its outcomes apart.

*The counts.* The four tiles count the tickets of one read of at most 1000
(`getTicketStats`), by status. They are drawn once that read answered; before,
and after it failed or was refused, there are no tiles. Urgent is drawn only
when one is counted. With more than a thousand tickets the counts are low and
nothing says so (§5, upstream asks).

*The processes.* Each process the agent lists is a card with its Create. Its
name, its deadline in days, its count of stages and its description come from
its own read (`GET /v1/tickets/sops/{sop}`), asked for each process after the
list. The model has the list and those reads as one read. A process whose own
read fails is still drawn, by its id, and can still be chosen: the request
needs nothing else.

*Making a request.* Create on a process's card opens the form: the address
(required), the user identifier and the notes. Create Request is off while the
address is blank and says why ("Email is required",
`mobile.tickets_email_required`). The Kotlin also refuses an address with no
"@" or no "." when pressed; the model does not follow what a text holds, so it
does not have that check. Create Request opens the sheet, which shows the
process, the address, the user identifier and the notes, and says that the
request cannot be taken back from this screen. Confirm sends it.

- Made: the form closes and the list, the counts and the processes are read again.
- Declined: the form stays, with a line in it saying that the AI assistant
  answered no (the owner's stop, or a field it would not take).
- Not known (no answer, a 5xx, or a reply that is not the AI assistant's): the
  form closes, a line on the page says it is not known whether the request was
  made, and the list and the counts are read again. Typing it again could file
  it twice, so the person sees the list first. The agent answers 500 "Ticket
  created but failed to retrieve" for a request it did make (`routes/tickets.py:370-374`).

A caller below ADMIN who types another person's user identifier files the
ticket for their own (`routes/tickets.py:352-354`); the form does not say so.

*What the card leaves out.* A 401 is not this screen's: the session layer asks
once more after a recovery and, when the session has ended, the app goes to
sign-in (`auth/SessionGate.kt`). Who may see which tickets is the agent's rule
(the reads above); the model has one caller.

*The back arrow is a draft.* The fence below is not checked by the gate, which
reads only the `id:` it names. The screen draws no back arrow inside the
shell. `TicketsScreen` passes one, `btn_tickets_back`, as `ScreenTopBar`'s
`navigationIcon`, and `ScreenTopBar` drops `navigationIcon` inside the shell
(`LocalInsideShell`): "two arrows meaning different things in the same corner".
The shell wraps every signed-in screen, Tickets included (CIRISApp.kt,
`showSidebar`), and its own arrow leaves. So the Kotlin's button is never drawn.
The fence names it so that its tag is accounted for. Deleting the button closes
gap `back-never-drawn`; then delete the fence too.

```yaml csd5-draft
acts:
  - {id: back, effect: [{leave: true}]}
```

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than what §2 and
§2.1 say, with a pattern that holds while it is so. `check_csd_code_gaps.py`
fails when an entry's pattern stops holding, so closing a gap means deleting its
entry in the same commit.

```yaml csd:code_gaps
- id: rows-kept-under-a-reread
  card: 'while the list''s read is out the list block is loading and no row is drawn (CSD/5 L3); each visit starts with nothing read'
  code: 'TicketsScreen draws the rows it already has with a small spinner under them while a re-read is out (a refresh, a filter, a create); the view model is the app''s (CIRISApp.kt, viewModel { TicketsViewModel(apiClient) }), so a second visit draws the last visit''s rows before anything is asked'
  issue: 'CIRISClient#726'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TicketsScreen.kt
  open_while: 'if \(state\.isLoading && state\.tickets\.isNotEmpty\(\)\)'
- id: rows-kept-after-a-failed-read
  card: 'a list read that failed is the error state and draws no row (CSD/5 L3)'
  code: 'fetchTickets keeps the last rows when the call throws, so the error card is drawn above rows from an earlier answer, and a filter that failed leaves the rows of the last one'
  issue: 'CIRISClient#726'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/TicketsViewModel.kt
  open_while: 'isLoading = false,\s*error = "Failed to load tickets'
- id: empty-drawn-before-the-first-read
  card: 'empty is drawn only after the AI assistant answered and listed no ticket'
  code: 'TicketsScreenState.showsEmpty() is true for the initial state (no rows, not loading, not refreshing, no error), so a first visit draws No tickets found for the frame before startPolling runs'
  issue: 'CIRISClient#726'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/TicketsViewModel.kt
  open_while: 'fun showsEmpty\(\): Boolean = tickets\.isEmpty\(\) && !isLoading && !isRefreshing && error == null$'
- id: list-waits-for-the-request-types
  card: 'the three reads are asked together when the screen opens and on Refresh, and the list is loading from the moment its read is asked'
  code: 'refresh() reads the process list and then each process one after another (fetchSupportedSops and fetchSopMetadata are suspend calls) before it asks for the tickets; in that time the list draws neither the spinner nor No tickets found, and on a second visit the last visit''s rows'
  issue: 'CIRISClient#726'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/TicketsViewModel.kt
  open_while: 'private suspend fun fetchSupportedSops\(\)'
- id: error-drawn-as-exception-text
  card: 'the error state draws mobile.state_read_failed and mobile.state_read_failed_body, in the person''s language'
  code: 'the error card draws the view model''s English sentence with the exception in it (Failed to load tickets: API error: HTTP 503), and the same card carries a failed create (Failed to create ticket: ...)'
  issue: 'CIRISClient#726'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TicketsScreen.kt
  open_while: '\.testable\("tickets_error", error\)'
- id: owners-stop-drawn-as-failure
  card: 'a 423 whose detail.kind is the owner''s stop is the refused state of each block, and declined for a create'
  code: 'every ticket call throws RuntimeException("API error: HTTP <status>") for any status but 2xx and the body is not read, so the owner''s stop is drawn as a list read that failed, as no tiles and no processes, and as a failed create'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/**/Tickets*.kt
  open_until: 'AgentHeldException|stopped_by_owner|NodeRefusal'
- id: no-assistant-drawn-as-failure
  card: 'a bare 404 is the not_on_this_node state of each block: the node has no AI assistant to pass the route to'
  code: 'a 404 is thrown as API error: HTTP 404 and drawn as the error card, like any failure'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/**/Tickets*.kt
  open_until: 'ReadFailure|not_on_this_node'
- id: filters-kept-across-visits
  card: 'each visit starts with both filters at All'
  code: 'the filter lives in the app''s view model and stopPolling() resets nothing but its start flag, while the filter row (showFilters) starts closed: a second visit lists the last filter''s tickets with the filters hidden'
  issue: 'CIRISClient#701'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/TicketsViewModel.kt
  open_while: 'logInfo\(method, "Stopping ticket polling"\)\s*dataLoadStarted = false\s*\}'
- id: status-filter-lacks-statuses
  card: 'the status filter offers All and the eight statuses the agent writes'
  code: 'TicketFiltersSection offers five (pending, in_progress, completed, failed, cancelled); assigned, blocked and deferred cannot be picked'
  issue: 'CIRISClient#726'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TicketsScreen.kt
  open_while: 'listOf\("pending", "in_progress", "completed", "failed", "cancelled"\)'
- id: type-filter-invents-types
  card: 'the type filter offers All and only types the AI assistant files under (which ones is §5.1 Q4)'
  code: 'TicketFiltersSection offers dsar, access, delete, export and correct, written in the Kotlin: the agent files nothing under the last four, so each always lists nothing, and proposal, which it does file under, is not offered'
  issue: 'CIRISClient#726'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TicketsScreen.kt
  open_while: 'listOf\("dsar", "access", "delete", "export", "correct"\)'
- id: status-words-missing
  card: 'each of the agent''s eight statuses is drawn in the person''s language'
  code: 'StatusBadge has words for five; assigned, blocked and deferred are drawn as the wire word with its first letter raised (Blocked), in English under every locale'
  issue: 'CIRISClient#726'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TicketsScreen.kt
  open_while: 'else -> Pair\(semantic\.inactive, status\.replaceFirstChar'
- id: tiles-kept-after-a-failed-read
  card: 'the tiles are drawn only while the count read has answered (CSD/5 L4)'
  code: 'fetchStats swallows a failure and keeps the last counts, so the tiles of an earlier answer, or of an earlier visit, stay drawn after a count that failed, was refused or is still out'
  issue: 'CIRISClient#726'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/TicketsViewModel.kt
  open_while: '// Don''t set error - stats are optional'
- id: request-types-state-not-drawn
  card: 'the processes block says its state (state_tickets_request_types): loading, error, refused, not_on_this_node, empty or populated'
  code: 'the block''s tag says idle, loading, populated or error only: fetchSupportedSops logs a failure and keeps nothing of it, so a refusal, a node with no AI assistant and an answer that lists no process all read error, and a re-read that failed leaves the last processes drawn as populated. On the screen nothing is drawn for any of these, so a person whose processes did not load sees no Create and no reason'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/TicketsViewModel.kt
  open_while: 'logError\(method, "Failed to fetch SOPs: \$\{e\.message\}"\)(\s+//[^\n]*)?\s+\}'
- id: request-type-dropped-when-its-read-fails
  card: 'every process the agent lists is drawn with its Create; one whose own read failed is drawn by its id'
  code: 'fetchSopMetadata keeps only the processes whose own read answered and SOPProfilesSection draws those, so a process whose read failed has no card and cannot be chosen'
  issue: 'CIRISClient#726'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TicketsScreen.kt
  open_while: 'items\(sopMetadata\.values\.toList\(\)'
- id: refresh-off-without-reason
  card: 'Refresh is off while the list''s read is out and draws why (mobile.common_loading)'
  code: 'the refresh IconButton is disabled while isLoading and draws no reason'
  issue: 'CIRISClient#700'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TicketsScreen.kt
  open_while: 'enabled = !state\.isLoading,'
- id: create-sent-without-confirm
  card: 'Create Request opens a confirm sheet that shows the process, the address, the user identifier and the notes; the request is sent from its confirm (CSD/5 L6, way_back none)'
  code: 'Create Request in CreateTicketDialog sends the request at the press, with no sheet'
  issue: 'CIRISClient#689'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TicketsScreen.kt
  open_until: 'ConfirmSheet\('
- id: create-outcome-drawn-behind-the-form
  card: 'declined is a line in the form, which stays open; not known closes the form, draws a line on the page and reads the list and the counts again'
  code: 'every failed create sets the page''s error to Failed to create ticket: <exception>, drawn on the page behind the form, which stays open; a refusal and no answer are not told apart, and nothing is read again'
  issue: 'CIRISClient#726'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/TicketsViewModel.kt
  open_while: 'error = "Failed to create ticket: \$\{e\.message\}"'
- id: create-pressed-with-a-blank-email
  card: 'Create Request is off while the address is blank and draws why (mobile.tickets_email_required)'
  code: 'Create Request is on with a blank address; a press draws Email is required under the field and sends nothing'
  issue: 'CIRISClient#726'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TicketsScreen.kt
  open_while: 'if \(email\.isBlank\(\)\) \{\s*emailError = errorEmailRequired'
- id: request-type-names-in-english
  card: 'a process''s name, its GDPR article and a ticket''s type are drawn in the person''s language, or as the agent''s id'
  code: 'SOPMetadataData.displayName, SOPMetadataData.gdprArticle and TicketData.displayType are English strings written in the API client (Data Access Request, GDPR Article 15, Access Request), drawn on the process card, the form''s title and the row under every locale'
  issue: 'CIRISClient#726'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: '"DSAR_ACCESS" -> "Data Access Request"'
- id: back-never-drawn
  card: 'the screen draws no back arrow of its own; the shell''s arrow leaves it'
  code: 'TicketsScreen passes a back IconButton tagged btn_tickets_back as navigationIcon, which ScreenTopBar drops inside the shell, and the shell wraps this screen: the button is never drawn'
  issue: 'CIRISClient#734'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TicketsScreen.kt
  open_while: 'testableClickable\("btn_tickets_back"\)'
```

## 3. Contracts (who)

Every row is CIRISAgent v3.0.13 (`ciris_engine/logic/adapters/api/routes/tickets.py`,
router prefix `/tickets` at `:51`, mounted under `/v1` in `app.py:384-392`), reached
through the node: CIRISServer v0.7.5 has no ticket route of its own and passes
the request, path and query unchanged, to the AI assistant folded into it
(`src/compose.rs:1612-1627`, `src/proxy.rs`). Every route needs a signed-in
session (`get_current_user`). While the owner's stop stands each answers 423
`{detail: {kind: stopped_by_owner, message, since}}` to a signed-in caller
(`middleware/held_allowlist.py`). The client calls the list and the create with
a trailing slash (`TicketsApi.listAllTicketsV1TicketsGet`,
`TicketsApi.createNewTicketV1TicketsPost`, `"/v1/tickets/"`); the agent strips it
in a middleware (`app.py:296-316`, `redirect_slashes=False`), so there is no
307 and no second request.

| value | endpoint | owner | state |
|---|---|---|---|
| the ticket list | `GET /v1/tickets` | CIRISAgent (`list_all_tickets`, `routes/tickets.py:401-435`) | **called** (`TicketsViewModel.fetchTickets` → `CIRISApiClient.listTickets`, `limit=50`). ADMIN, AUTHORITY and SYSTEM_ADMIN list every ticket, anyone else only their own (`_sees_every_ticket`, `_owns_ticket`, `:438-458`). A failure of the agent's store answers 200 `[]` (`persistence/models/tickets.py:435-469`). `TicketResponse` (`:73-91`) → `TicketData`: the client drops `correlation_id` and `agent_occurrence_id` |
| the counts | `GET /v1/tickets` | CIRISAgent | **called** a second time with `limit=1000` and counted on this device (`CIRISApiClient.getTicketStats`). There is no count route: `GET /v1/tickets/stats` does not exist (`blocked_by: CIRISAgent#1207`) |
| one ticket | `GET /v1/tickets/{ticket_id}` | CIRISAgent (`get_ticket_by_id`, `routes/tickets.py:379-398`) | **called** when a row is opened (`TicketsViewModel.selectTicket` → `TicketsScreenState.withTicket`, `TicketsStateTest`). 404 `Ticket {id} not found` for a ticket that is gone and for one that is not the caller's alike (`_ticket_for`, `:464-469`) |
| make a request | `POST /v1/tickets` | CIRISAgent (`create_new_ticket`, `routes/tickets.py:284-376`) | **called** (`TicketsViewModel.createTicket`). 201 with the ticket, status `pending`, the deadline the process's `deadline_days` from now. 501 for a process the agent does not support, 500 when it cannot load the process, cannot write the ticket, or wrote it and cannot read it back (`:370-374`), 422 for a field it will not take. Each with a sentence and no id. `createTicket` drops `metadata` from the answer |
| the processes | `GET /v1/tickets/sops` | CIRISAgent (`list_supported_sops`, `routes/tickets.py:209-235`) | **called**. The four DSAR processes are always listed (`default_dsar_sops.py:174-177`); 500 `Tickets configuration not available` otherwise |
| one process | `GET /v1/tickets/sops/{sop}` | CIRISAgent (`get_sop_metadata`, `routes/tickets.py:238-281`) | **called**, once per listed process. 404 `SOP '{sop}' not supported by this agent` |
| cancel one | `DELETE /v1/tickets/{ticket_id}` | CIRISAgent (`cancel_ticket`, `routes/tickets.py:638-673`) | **not called.** A soft cancel at v3.0.13: `delete_ticket` sets the status to `cancelled`, because persist has no hard delete (`persistence/models/tickets.py:471-504`; its note cites CIRISAgent#763, which is closed). CC 3.3.1 D1 counts only a row withdrawn, superseded or hard-deleted as evidence of deletion, so this is not that path either; whether the screen should offer it is §5.1 Q2 |
| proof the duty was discharged | **no route** — `consent:deletion_complete`, CC 3.3.1 | CIRISAgent as producer | **missing**; blocks `building` for `proposed:txt_tickets_ticket_deletion_complete` |

**Wrong circle, and the reason is legal rather than aesthetic.** A data-subject
request is an obligation on the **controller** — the person who runs the node —
and it does not become optional because they chose to run without AI.
CIRISServer v0.7.5 serves `/v1/auth/erasure` (`src/auth/erasure.rs:63`) and
`/v1/system/data/*` (`src/system_data.rs`) but no ticket route of its own:
`/v1/tickets` and `/v1/dsar` appear in its `src/` only in `BRAIN_PREFIXES`
(`src/brain_fold.rs:22-37`), the prefixes a folded node passes to its AI
assistant. The card is offered only with an AI assistant (§2), so **a
run-without-AI install has no inbound-request surface at all**. Two consistent
fixes exist and one must be chosen: give the node the ticket routes and offer
the card without an assistant, or state plainly that a node without an agent
accepts no requests (§5.1 Q1; CIRISServer#671). Leaving it as it is means the obligation is
invisible on exactly the install that cannot automate it.

**States.** `TicketsScreenState.showsEmpty()` keeps the empty line and the error
card apart, and off while a read is out (`TicketsStateTest`). Still open:
`refresh()` (`TicketsViewModel.refresh`) launches the list and the counts in
their own coroutines, so its `catch` never runs and `isRefreshing` clears as
soon as they are launched; and `startPolling` loads once and never polls.

## 4. Flow (how)

More › This AI assistant › Tickets, on an AI assistant that has handled a DSAR.

```yaml
expect:
  state: populated
  visible: [btn_tickets_refresh, btn_tickets_toggle_filters]
  count: {of: "row_tickets_ticket.*", min: 1}
```

Open the filters and pick a status no ticket has.

```yaml
expect:
  state: empty
  visible: [tickets_empty]
```

Have the list answer 503 (the case proxy arms `GET /v1/tickets`) and refresh.
A failure of the agent's own store does not reach this state: it answers 200
with no tickets (§2).

```yaml
expect:
  state: error
  visible: [tickets_error]
  absent: [tickets_empty]
```

## 5. QA plan

**Platforms.** All five. The expandable card and the two dropdown filters are
plain Compose.

**What was observed, and what was read.** Nothing on this card was observed on
a node. Every claim about the routes, their answers and their roles was read
from source: CIRISAgent v3.0.13 (`v3.0.13-stable`, `bd6021b`) and CIRISServer
v0.7.5 (`d8beb4f`). Every claim about the screen was read from this repo's
Kotlin. The route map's live probe (`routes_by_card.md`) got 401 on every ticket
route, which says only that each needs a session.

**Not tested here.** Whether a DSAR was actually answered — nothing on the wire
reports it (see the `consent:deletion_complete` row). The budget-envelope keys
in `TicketData.metadata`, which belong to the HITL approval seam and are read by
`BudgetApprovalSeam`, not drawn here.

**Upstream asks.**
CIRISAgent — add `GET /v1/tickets/stats` so four counters stop costing a
thousand rows of other people's PII, and emit `consent:deletion_complete` (or
say the agent does not) when a deletion process closes (both CIRISAgent#1207,
open); answer a failure of the ticket store as a failure, not as 200 `[]`
(`list_tickets`, `persistence/models/tickets.py:435-469`; `get_ticket` turns
the same failure into a 404, `:240-254`); give the ticket routes' refusals a
reason id beside the sentence (401, 404, 500, 501 carry prose only; the 423 has
`kind`); a hard delete once persist has one (the note in `delete_ticket` cites
CIRISAgent#763, which is closed; no open issue in CIRISAgent or CIRISPersist
names `ticket_delete`).
CIRISServer — CIRISServer#671, open: a node without an AI assistant has no
surface for a data-subject request (§3, "Wrong circle"; §5.1 Q1).
CIRISConstitution — none open. The old ask, that the registry had no
three-segment `consent:` leaves, is met: the pinned registry has
`consent:deletion_sla:{days}`, `consent:deletion_complete` and
`consent:scope:{kind}`.

### 5.1 Open questions

| # | question | who decides |
|---|---|---|
| Q1 | Does a node without an AI assistant accept data-subject requests? Either the node serves the ticket routes and the card is offered without an assistant, or the app says plainly that such a node accepts none (§3, "Wrong circle"; filed as CIRISServer#671, open) | CIRISServer's owner, with Eric for where the card sits |
| Q2 | Should the screen offer the cancel the agent serves (`DELETE /v1/tickets/{ticket_id}`, a soft cancel)? Until it does, a request made here has no way back from the screen, so the card confirms it (§2.1); the work a pending request starts (an email of the person's data, a deletion) has none at all | Eric |
| Q3 | Is a finished ticket urgent? The URGENT chip and the Urgent tile count priority 8 or more whatever the status, and the agent's access and deletion processes default to 8 and 9 (`default_dsar_sops.py:18, 58`), so a request completed long ago is still URGENT | Eric |
| Q4 | What is the second filter for? Every process the agent ships files under one type, `dsar`, and its own proposals under `proposal`; the route also filters by process (`sop=`), which would tell an access request from a deletion | Eric |
