# CSD-030 — Telemetry (what the agent costs, and where that goes)

**CSD**: CSD-030 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, "This node"
**Flow**: none yet — the screen is built and reached (§2.1), and a destination's row and the add form can be driven by their tags

```yaml csd:stage
stage: envisioned
owner: CIRISClient
```

## 1. Mission (why)

**A person can see what their agent is consuming, and — more importantly —
every outside place their telemetry is being sent to, with the ability to stop
one.**

The second half is the reason this card matters more than its name suggests.
`Telemetry` is not only a dashboard: it is the app's OTLP export console, where
an owner points their agent's metrics, logs and traces at a third-party
endpoint with a bearer token. That is a **flow**, in the Contextual Integrity
sense — data leaving the node to a party the node's other records know nothing
about — and it is configured here with no consent record and no receipt.

## 2. Surface (what)

```yaml csd:surface
surface: telemetry
screen: Telemetry
```

`nav_map` derives `destination_more -> nav_more_agent ->
nav_epistemic_telemetry`, agent-only (`ShellEntry.MORE_AGENT`), as it must be —
every route is `/v1/telemetry/overview` or `/v1/telemetry/export/*`, and
`CIRISServer` serves neither. (The deleted grid listed it under This node,
outside its `agentOnly` set, until CIRISClient#547.)

```yaml csd:shows
registry_sha256: 2143184473b97c5f807422276788a54a78a41798e68b720decd4dea968e125da
fields:
  - ceg: x_private:export_destination_endpoint
    use: read
    type: string
    example: "https://otlp.example.net/v1/metrics"
    renders: "otlp.example.net — where this device's telemetry is being sent (mobile.telemetry_endpoint)"
    tag: "txt_telemetry_destination_endpoint.*"
  - ceg: x_private:export_destination_signals
    use: read
    type: "list[string]"
    example: ["metrics", "logs", "traces"]
    renders: "What is being sent — Metrics · Logs · Reasoning traces (mobile.telemetry_signals, mobile.telemetry_signal_traces). The third one is the one that matters: `traces` means the AI assistant's reasoning leaves the device, and the form and the sheet say so (mobile.telemetry_traces_warning)."
    tag: "chip_telemetry_destination_signals.*"
  - ceg: x_private:export_destination_auth
    use: read
    type: "enum[none,bearer,header]"
    example: "bearer"
    renders: "Bearer token (mobile.telemetry_auth_type / mobile.telemetry_bearer) — the credential the AI assistant presents to that endpoint"
    tag: "proposed:telemetry_dest_auth_d1"
  - ceg: x_private:export_destination_enabled
    use: read
    type: bool
    example: true
    renders: "Sending — a toggle; the one control that stops the flow"
    tag: "btn_telemetry_disable.*"
  - ceg: x_private:export_destination_interval
    use: read
    type: int
    example: 60
    renders: "Every 60 seconds (mobile.telemetry_interval)"
    tag: "proposed:telemetry_dest_interval_d1"
  - ceg: "consent:{kind}"
    bind: {kind: scope}
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "Under whose consent — the grant that permits this export. NOT SENT and NOT EMITTED: creating a destination writes no `consent:scope:*` row, so nothing in the audit answers 'who agreed to send my traces to otlp.example.net'. CC 3.4.5 makes `consent:scope:*` subject-emitted; the subject of an agent's traces is the agent and, through `subject_key_ids`, the people it talked to."
    tag: "proposed:telemetry_dest_consent_d1"
  - ceg: "health:liveness:{version}"
    bind: {version: v1}
    use: display-only
    type: "enum[operational,degraded,outage]"
    example: "operational"
    renders: "21 of 23 services healthy (mobile.telemetry_health / mobile.telemetry_online)"
    tag: stat_telemetry_services_online
  - ceg: x_private:resource_usage
    use: display-only
    type: int
    example: 412
    renders: "CPU 12% · Memory 412 MB · Disk 2.1 GB (mobile.telemetry_cpu_usage / _memory_usage / mobile.system_disk)"
    tag: stat_telemetry_memory
  - ceg: x_private:tokens_24h
    use: display-only
    type: int
    example: 184203
    renders: "184,203 tokens in 24 hours (mobile.telemetry_tokens_24h)"
    tag: stat_telemetry_tokens_24h
```

**`telemetry_dest_consent_d1` is the field this CSD was written for.** An
export destination is a standing instruction to send an agent's traces to a
named third party. Under CC 3.1.5 a trace is the agent's own record; under
CC 2.3.3 the visibility axis is decided per envelope by the emitter under the
CC 1.13.3.4 smallest-scope default. Configuring a permanent egress to an
arbitrary HTTPS endpoint is the widest possible scope, set by an owner, with no
row recording that it happened.

```yaml csd:states
populated: {tag: telemetry_overview}
empty:     {tag: telemetry_destinations_empty, renders: "mobile.telemetry_no_export ('No export destinations configured. Tap + to add one.'). This is the GOOD empty: the safe state, stated plainly — and only when the destinations read answered with none (§2.1)."}
loading:   {tag: telemetry_loading, renders: "the frame with a progress affordance and no sentence"}
error:     {tag: telemetry_error, renders: "mobile.state_read_failed. A failed overview read draws no metrics (TelemetryData.readFailure, TelemetryScreen.kt `ReadFailureBlock`), and a failed destinations read draws its own error in place of the empty line. A write that did not land is no state of a read: it has lines of its own (§2.1, `write_declined`, `write_unknown`, `form_declined`)."}
```

The defaults-as-health failure this card first recorded (a failed read drawn as
`TelemetryData()`, zero services and cognitive state WORK) is fixed: a failed or
absent read draws no metric, and `cognitiveState` is null, drawn `—`, when the
read did not carry it.

### 2.1 The screen as a function of its inputs (CSD/5)

**What is built, and what is not.** `TelemetryScreen.kt` draws the screen, and
the shell reaches it: CSD-149 §2.7 places Telemetry under More › the AI
assistant, and `ShellEntry.MORE_AGENT` (`ShellDestination.kt`) draws that row
only where an AI assistant is attached (`agentOnly = null`: every card of the
row). So these blocks are gated and name the Kotlin. They model what the screen
draws and sends today, with the laws' corrections where the Kotlin breaks one,
each declared in §2.2. What §1 and §6 envision and nothing on the screen does,
a `consent:scope:*` record and receipt for an export, is not modelled. It is a
code gap (`export-consent-not-recorded`).

Every claim about the AI assistant and the node below is **read from source**
(CIRISAgent v3.0.13, CIRISServer v0.7.5); no flow has driven this screen.

**Two reads, five writes.** The overview, `GET /v1/telemetry/overview`, is
asked when the screen opens and every 5 s while it is drawn. The export
destinations, `GET /v1/telemetry/export/destinations`, are asked when it opens,
on Refresh, and after each write. Neither is the node's: the node serves
nothing under `/v1/telemetry` (`python/ciris_server/routes.tsv` has only
`/v1/node/telemetry/*`) and passes the request to its AI assistant
(`src/compose.rs:1612-1626`). The destinations routes are ADMIN only
(`telemetry_export.py`, `AuthAdminDep`); the overview takes any signed-in
session.

**A destination is a flow out of the device.** Once a destination is enabled,
the AI assistant's export scheduler pushes the chosen signals to the endpoint
at its interval, checking every 10 s, with the stored credential in the
`Authorization` or a custom header when its type is not none
(`telemetry_export_scheduler.py:126-212`; started with
the API adapter, `adapter.py:962-975`). `traces` are the AI assistant's
reasoning events (`:311-345`). What has been pushed cannot be called back: no
route recalls it, and the endpoint is a third party. So, as rowless writes
(none of these routes signs a row; they rewrite the AI assistant's stored list
of destinations, `telemetry_export.py:151-162`):

- **create**, **update** and **enable** have no way back (`way_back: none`) and
  are confirmed. Each starts, widens or redirects the flow. Two of them are
  over-confirmed, and the card says so rather than hiding it: an update that
  only narrows (fewer signals, or Off), which has a way back, and a create with
  its form's switch Off, which starts nothing until it is enabled (and
  enabling is confirmed). The gate cannot hold a confirm that depends on what
  the form holds (CSD5_GUIDE, Step 2), so the boolean stands for both.
- **test** sends a request to the endpoint now, even for a destination that is
  off (`telemetry_export.py:398-460`: a HEAD, then a GET on 405), and, when the
  stored type is Bearer, Basic or Header and a credential is stored, the
  `Authorization` or custom header built from it (`:417-431`). That is a
  request, and usually the credential, leaving the device to a third party (the
  party the credential is for, but on a destination that is off, before any
  export was allowed to reach it), so it has no way back and is confirmed.
  Whether a connectivity test to an endpoint the owner configured deserves that
  friction is open, for the owner (Eric) to rule; the card applies L6 as
  written until then.
- **disable** is the way out of the flow. It is a stop (`reach: navigated`: the
  card is reached by choosing it), it can be undone by enabling again, and it
  takes one step.
- **delete** also stops the flow (the scheduler reads the list again at each
  check, `telemetry_export_scheduler.py:131-137`), and discards the stored
  credential. The destinations routes never answer the credential
  (`_sanitize_destination`, `:173-179`, answers `***REDACTED***`), so this
  screen cannot give it back: adding the destination again needs the
  credential typed again. It has no way back for what it discards, so it is
  confirmed. The way out stays one step, because disable is.

```yaml csd:inputs
local:
  # The add/edit form over the page (TelemetryViewModel._showDestinationDialog, with _editingDestination null for add).
  form:      {type: enum, values: [closed, add, edit]}
  # The form's values (ExportDestinationDialog's remembered state), gone when the form closes. A text is blank or
  # filled; the model's texts start blank, where the code's interval starts at "60" and the edit form's name, endpoint
  # and interval start as the destination's (see "Reading the blocks").
  name:      {type: text, lives_while: "form != closed"}
  endpoint:  {type: text, lives_while: "form != closed"}
  format:    {type: enum, values: [otlp, prometheus, graphite], lives_while: "form != closed"}
  # Which signals are ticked. `none`: no box; `with_traces`: traces among them. Starts at metrics alone.
  signals:   {type: enum, values: [without_traces, with_traces, none], lives_while: "form != closed"}
  auth_type: {type: enum, values: [none, bearer, basic, header], lives_while: "form != closed"}
  # The credential (bearer token, user:password, or header value), drawn masked; never prefilled. Gone when the auth
  # type is none: the form keeps what was typed in memory, but Save sends only what the chosen type's own fields show
  # (exportAuthFor, models/TelemetryExport.kt), so under none no credential leaves the app.
  secret:    {type: text, lives_while: "form != closed and auth_type != none"}
  # The custom header's name, for the header auth type only; under any other type Save leaves it out (exportAuthFor).
  header:    {type: text, lives_while: "form != closed and auth_type = header"}
  interval:  {type: text, lives_while: "form != closed"}
  enabled:   {type: bool, init: true, lives_while: "form != closed"}
  # What the last write that is not a test came to, when it did not land:
  #   declined: the AI assistant answered no (see `writes`). unknown: no answer, or a 5xx.
  result:    {type: enum, values: [none, declined, unknown]}
  # The last test's outcome on its row (TelemetryViewModel._testResult), until it is tapped away or another test starts.
  #   answered: the AI assistant's 200, a TestResult (whether the endpoint answered is what it says, not modelled).
  #   declined: the AI assistant's no. unknown: no answer.
  tested:    {type: enum, values: [none, answered, declined, unknown]}
reads:
  # GET /v1/telemetry/overview (CIRISAgent v3.0.13, routes/telemetry.py:682-701; AuthObserverDep, the lowest role, so
  # any signed-in session). The node passes it to its AI assistant (CIRISServer v0.7.5, src/compose.rs:1612-1626).
  #   read:     200 {data: SystemOverview} (telemetry.py:423-456; routes/telemetry_models.py:38-66), built from defaults
  #     (cognitive_state "UNKNOWN", zeros, telemetry.py:223-237) and updated from whichever services answer.
  #   refused:  423 {detail: {kind: stopped_by_owner, message, since}}, the owner's stop (middleware/held_allowlist.py:
  #     64-81). `kind` is the id.
  #   declined: 401 {detail: "Missing authorization header" | "Invalid authorization format" | ...}
  #     (dependencies/auth.py:169-185), when the client's session gate lets it stand. A sentence and no id.
  #   limited:  429 {detail, error: rate_limit_exceeded, retry_after} (middleware/rate_limiter.py:300-316).
  #   not_here: a bare 404. A node with no AI assistant mounts no fallback (src/compose.rs:1619-1626), and a brain that
  #     does not serve the path is answered 404 "no such route on this node or its brain" (src/proxy.rs:126-129).
  # A 503 (telemetry or time service not initialized, telemetry.py:255-260), a 500, the node's 502 (src/proxy.rs:
  # 281-284), a timeout and a body that does not decode are `failed`.
  overview:
    via: {verb: GET, path: /v1/telemetry/overview}
    of: []
    carries:
      answer: {type: enum, values: [read, refused, declined, limited, not_here], keyed_on: kind, served_by: agent}
  # GET /v1/telemetry/export/destinations (routes/telemetry_export.py:185-210; AuthAdminDep).
  #   listed:   200 {data: {destinations, total}}, each with auth_value "***REDACTED***" when set (:173-179).
  #   refused:  the owner's stop (423), as for `overview`.
  #   declined: 401 as for `overview`, and 403 "Insufficient permissions. Requires ADMIN role or higher."
  #     (dependencies/auth.py:802-808) for every role below ADMIN. Sentences, no id.
  #   limited:  429, as for `overview`.
  #   not_here: a bare 404, as for `overview`.
  # 503 "Config service not available" (:192-194), a 500 (:208-210) and no answer are `failed`.
  # `rows`: at least one destination. `active`, of the destination modelled: its `enabled`.
  destinations:
    via: {verb: GET, path: /v1/telemetry/export/destinations}
    of: []
    carries:
      answer: {type: enum, values: [listed, refused, declined, limited, not_here], keyed_on: kind, served_by: agent}
      rows:   {type: bool, facet: data}
      active: {type: bool, facet: data}
    where:
      - "destinations.answer = listed or not destinations.rows"
      - "destinations.rows or not destinations.active"
writes:
  # POST /v1/telemetry/export/destinations (telemetry_export.py:246-298; ADMIN). Signs no row: it appends to the AI
  # assistant's stored list of destinations (:151-162, :283-284). Enabled by default (:71), so the scheduler pushes to the
  # endpoint at its next 10 s check (telemetry_export_scheduler.py:126-160). Declined: 400 "Destination with name '...'
  # already exists" (:263-268), 422 for an endpoint that is not http(s) or an interval outside 10..3600 (:70, :73-79),
  # 403, 401, the owner's stop. The client sends `ExportDestinationCreate`; members equal to their defaults are left
  # out (kotlinx encodeDefaults false), which the agent reads as the same defaults.
  create:
    via: {verb: POST, path: /v1/telemetry/export/destinations}
    sends: [name, endpoint, format, signals, auth_type, secret, header, interval, enabled]
    row: null
    way_back: none
    confirm: true
    observed_by: destinations
  # PUT /v1/telemetry/export/destinations/{destination_id} (telemetry_export.py:301-356; ADMIN), from the edit form.
  # Partial: only the members sent change (:327, exclude_unset), so a blank credential, which the client leaves out,
  # keeps the stored one; a blank header name would keep the stored one too, so Save waits for a name. For a type of none
  # the client sends auth_value as null (updateBody, models/TelemetryExport.kt), which is applied: none leaves no
  # credential. Declined: 404 "Destination '<id>' not found" (:322-323), 422, 403, 401, the owner's stop.
  update:
    via: {verb: PUT, path: "/v1/telemetry/export/destinations/{destination_id}"}
    sends: [name, endpoint, format, signals, auth_type, secret, header, interval, enabled]
    row: null
    way_back: none
    confirm: true
    observed_by: destinations
  # The same PUT with {enabled: true}, from the row's switch (TelemetryViewModel.setDestinationEnabled).
  enable:
    via: {verb: PUT, path: "/v1/telemetry/export/destinations/{destination_id}"}
    sends: []
    row: null
    way_back: none
    confirm: true
    observed_by: destinations
  # The same PUT with {enabled: false}. The scheduler skips a destination that is off at its next check
  # (telemetry_export_scheduler.py:136-137). The stop of the flow; enabling again undoes it.
  disable:
    via: {verb: PUT, path: "/v1/telemetry/export/destinations/{destination_id}"}
    sends: []
    row: null
    reach: navigated
    confirm: false
    observed_by: destinations
  # DELETE /v1/telemetry/export/destinations/{destination_id} (telemetry_export.py:359-395; ADMIN). "Active exports will
  # stop immediately" (:366), and the stored credential goes with it. Declined: 404 (:378-379), 403, 401, the stop.
  delete:
    via: {verb: DELETE, path: "/v1/telemetry/export/destinations/{destination_id}"}
    sends: []
    row: null
    reach: navigated
    way_back: none
    confirm: true
    observed_by: destinations
  # POST /v1/telemetry/export/destinations/{destination_id}/test (telemetry_export.py:398-472; ADMIN). The AI assistant
  # sends a HEAD (a GET on 405) to the endpoint with the stored credential (:417-442) and answers 200 with a TestResult
  # whatever the endpoint said (:444-467). Declined: 404 (:414-415), 403, 401, the owner's stop.
  test:
    via: {verb: POST, path: "/v1/telemetry/export/destinations/{destination_id}/test"}
    sends: []
    row: null
    way_back: none
    confirm: true
    observed_by: destinations
defs:
  read_ok:   "overview = ok and overview.answer = read"
  listed:    "destinations = ok and destinations.answer = listed"
  has_rows:  "destinations = ok and destinations.answer = listed and destinations.rows"
  form_full: "name != blank and endpoint != blank and interval != blank and signals != none and (auth_type != header or header != blank)"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TelemetryScreen.kt
instances:
  # The page: the scroll list that holds everything below (TelemetryScreen.kt, the LazyColumn).
  - {id: page, primitive: CardShell}
  # The overview's block. `refused` is the AI assistant's no: the owner's stop (keyed on detail.kind), a 401, or the
  # rate limiter's 429. Populated is the overview card the answer fills (ServicesOverviewCard, `telemetry_overview`).
  - id: reading
    primitive: StateBlock
    of: overview
    states:
      idle:             "overview = idle"
      loading:          "overview = pending"
      error:            "overview = failed"
      refused:          "overview = ok and overview.answer in [refused, declined, limited]"
      not_on_this_node: "overview = ok and overview.answer = not_here"
      populated:        read_ok
    was:
      loading: telemetry_loading
      error: telemetry_error
      not_on_this_node: telemetry_not_on_this_node
      populated: telemetry_overview
  # What the overview answered: services online of the total, the cognitive state, CPU and memory, and the day's
  # messages, tasks and errors (the AI assistant's numbers), the tokens of a day and the disk it uses
  # (routes/telemetry_models.py:50-62). A member the answer does not carry is an em dash, never a 0.
  - {id: services_online, primitive: Metric, of: overview, present: read_ok, shown: read_ok}
  - {id: cognitive_state, primitive: FieldRow, of: overview, present: read_ok}
  - {id: cpu, primitive: Metric, of: overview, present: read_ok, shown: read_ok}
  - {id: memory, primitive: Metric, of: overview, present: read_ok, shown: read_ok}
  - {id: disk, primitive: Metric, of: overview, present: read_ok, shown: read_ok}
  - {id: messages, primitive: Metric, of: overview, present: read_ok, shown: read_ok}
  - {id: tasks, primitive: Metric, of: overview, present: read_ok, shown: read_ok}
  - {id: errors, primitive: Metric, of: overview, present: read_ok, shown: read_ok}
  - {id: tokens_24h, primitive: Metric, of: overview, present: read_ok, shown: read_ok}
  # Service Health: the same counts again as rows (TelemetryViewModel.buildServiceHealthItems).
  - {id: health, primitive: ItemRow, of: overview, per: health_item, present: read_ok, was: "row_telemetry_health.${item.id}"}
  # The export destinations' block, under the "Export Destinations" heading.
  - id: destinations
    primitive: StateBlock
    of: destinations
    states:
      idle:             "destinations = idle"
      loading:          "destinations = pending"
      error:            "destinations = failed"
      refused:          "destinations = ok and destinations.answer in [refused, declined, limited]"
      not_on_this_node: "destinations = ok and destinations.answer = not_here"
      empty:            "listed and not destinations.rows"
      populated:        has_rows
    was:
      error: telemetry_destinations_error
      not_on_this_node: telemetry_destinations_not_on_this_node
      empty: telemetry_destinations_empty
  # One card per destination (ExportDestinationCard): its name, where it sends, what it sends, in which format. The
  # switch's position is the destination's `enabled` (the acts enable and disable).
  - {id: destination, primitive: ItemRow, of: destinations, per: destination, present: has_rows, was: "row_telemetry_destination.${destination.id}"}
  - {id: destination_endpoint, primitive: FieldRow, of: destinations, per: destination, present: has_rows, was: "txt_telemetry_destination_endpoint.${destination.id}"}
  - {id: destination_signals, primitive: Chip, of: destinations, per: destination, present: has_rows, was: "chip_telemetry_destination_signals.${destination.id}"}
  - {id: destination_format, primitive: Chip, of: destinations, per: destination, present: has_rows, was: "chip_telemetry_destination_format.${destination.id}"}
  # The last test's outcome on the row tested.
  - {id: test_result, primitive: FieldRow, per: destination, present: "has_rows and tested != none", was: "txt_telemetry_test_result.${destination.id}"}
  # What the last write came to when it did not land, on the page once no form is open.
  - {id: write_declined, primitive: FieldRow, present: "form = closed and result = declined"}
  - {id: write_unknown, primitive: FieldRow, present: "form = closed and result = unknown"}
  # The add/edit form, over the page (ExportDestinationDialog, an AlertDialog).
  - {id: form, primitive: CardShell, present: "form != closed"}
  - {id: name, primitive: Field, var: name, present: "form != closed"}
  - {id: endpoint, primitive: Field, var: endpoint, present: "form != closed"}
  - {id: format, primitive: Choice, var: format, present: "form != closed", was: [opt_telemetry_format, "opt_telemetry_format.$f"]}
  - {id: signals, primitive: Choice, var: signals, present: "form != closed", was: "opt_telemetry_signals.$pick"}
  # What traces hold, as soon as they are ticked (mobile.telemetry_traces_warning). The sheets before a save and before a
  # destination is turned on say it again in their note.
  - {id: traces_warning, primitive: FieldRow, present: "form != closed and signals = with_traces"}
  - {id: auth_type, primitive: Choice, var: auth_type, present: "form != closed", was: [opt_telemetry_auth_type, "opt_telemetry_auth_type.$a"]}
  - {id: secret, primitive: Field, var: secret, present: "form != closed and auth_type != none"}
  - {id: header, primitive: Field, var: header, present: "form != closed and auth_type = header"}
  - {id: interval, primitive: Field, var: interval, present: "form != closed"}
  - {id: enabled, primitive: Choice, var: enabled, present: "form != closed"}
  - {id: form_declined, primitive: FieldRow, present: "form != closed and result = declined"}
  # Before a new destination is saved: where it sends, in which format and how often; what; with which credential (its
  # kind, never its value). The note says what traces hold when they are ticked, and that what has been sent stays sent,
  # or that the destination is saved switched off.
  - id: confirm_create
    primitive: ConfirmSheet
    while: "form = add"
    shows: [name, endpoint, format, signals, auth_type, secret, header, interval, enabled]
    confirm:
      - issue: create
        on_ok:      [{set: {form: closed}}, {ask: destinations}]
        on_refused: [{set: {result: declined}}]
        on_fail:    [{set: {form: closed, result: unknown}}, {ask: destinations}]
    was: {fact_1: telemetry_confirm_create_fact_1, fact_2: telemetry_confirm_create_fact_2, fact_3: telemetry_confirm_create_fact_3, note: telemetry_confirm_create_note, confirm: btn_telemetry_confirm_create_confirm, cancel: btn_telemetry_confirm_create_cancel}
  # The same before an edit is saved.
  - id: confirm_update
    primitive: ConfirmSheet
    while: "form = edit"
    shows: [name, endpoint, format, signals, auth_type, secret, header, interval, enabled]
    confirm:
      - issue: update
        on_ok:      [{set: {form: closed}}, {ask: destinations}]
        on_refused: [{set: {result: declined}}]
        on_fail:    [{set: {form: closed, result: unknown}}, {ask: destinations}]
    was: {fact_1: telemetry_confirm_update_fact_1, fact_2: telemetry_confirm_update_fact_2, fact_3: telemetry_confirm_update_fact_3, note: telemetry_confirm_update_note, confirm: btn_telemetry_confirm_update_confirm, cancel: btn_telemetry_confirm_update_cancel}
  # Before a destination that is off is turned on: where it sends and what, from the row.
  - id: confirm_enable
    primitive: ConfirmSheet
    while: "has_rows and not destinations.active"
    shows: []
    confirm:
      - issue: enable
        on_ok:      [{ask: destinations}]
        on_refused: [{set: {result: declined}}]
        on_fail:    [{set: {result: unknown}}, {ask: destinations}]
    was: {fact_1: telemetry_confirm_enable_fact_1, fact_2: telemetry_confirm_enable_fact_2, fact_3: telemetry_confirm_enable_fact_3, note: telemetry_confirm_enable_note, confirm: btn_telemetry_confirm_enable_confirm, cancel: btn_telemetry_confirm_enable_cancel}
  # Before a destination is deleted: nothing more is sent to this destination (and nothing is said of its address, which
  # another destination may have too: only a second name is refused, telemetry_export.py:263-268), its credential is gone
  # with it, and what was sent stays sent.
  - id: confirm_delete
    primitive: ConfirmSheet
    while: has_rows
    shows: []
    confirm:
      - issue: delete
        on_ok:      [{ask: destinations}]
        on_refused: [{set: {result: declined}}]
        on_fail:    [{set: {result: unknown}}, {ask: destinations}]
    was: {fact_1: telemetry_confirm_delete_fact_1, fact_2: telemetry_confirm_delete_fact_2, fact_3: telemetry_confirm_delete_fact_3, note: telemetry_confirm_delete_note, confirm: btn_telemetry_confirm_delete_confirm, cancel: btn_telemetry_confirm_delete_cancel}
  # Before a test: a request reaches the endpoint now, with the stored credential when there is one, whether the
  # destination is on or off.
  - id: confirm_test
    primitive: ConfirmSheet
    while: has_rows
    shows: []
    confirm:
      - issue: test
        on_ok:      [{set: {tested: answered}}]
        on_refused: [{set: {tested: declined}}]
        on_fail:    [{set: {tested: unknown}}, {ask: destinations}]
```

```yaml csd:acts
acts:
  # Not a press: the screen asks both reads when it opens (CIRISApp.kt, Screen.Telemetry -> startPolling, whose first
  # cycle asks at once, and loadExportDestinations).
  - {id: entry, present: "overview = idle", effect: [{ask: overview}, {ask: destinations}]}
  # Not a press: every 5 s while the screen is drawn (POLL_INTERVAL_MS) the overview is asked again.
  - {id: poll, present: "overview in [ok, failed]", effect: [{ask: overview}]}
  # The top bar's refresh: both reads again. Disabled while the overview is out, and it says why.
  - {id: refresh, present: "form = closed", slots: [reason], enabled: "overview != pending", reason: mobile.state_loading,
     effect: [{set: {result: none}}, {ask: overview}, {ask: destinations}]}
  # The + beside "Export Destinations": opens the empty form. Only once the list answered.
  - {id: add, present: "listed and form = closed", effect: [{set: {form: add, result: none}}]}
  # A row's edit: opens the form on that destination.
  - {id: edit, per: destination, present: "has_rows and form = closed", effect: [{set: {form: edit, result: none}}], was: "btn_telemetry_edit.${destination.id}"}
  # The form's Cancel, or a tap outside it.
  - {id: cancel, present: "form != closed", effect: [{set: {form: closed, result: none}}]}
  # The form's Save: the sheet first. Off until the name, the endpoint and the interval are filled, a signal is ticked
  # and a custom header has its name (the AI assistant takes one without: it exports under X-API-Key, and its test then
  # fails, :430 and telemetry_export_scheduler.py:209), and its reason names what is missing after the word
  # ("Required: Name, Endpoint"). Off too while a write is out.
  - {id: save, present: "form = add", slots: [reason], enabled: form_full, reason: mobile.common_required,
     effect: [{set: {result: none}}, {open: confirm_create}]}
  - {id: save_changes, present: "form = edit", slots: [reason], enabled: form_full, reason: mobile.common_required,
     effect: [{set: {result: none}}, {open: confirm_update}]}
  # The row's switch, turned on: the sheet first.
  - {id: enable, per: destination, present: "has_rows and not destinations.active and form = closed",
     effect: [{set: {result: none}}, {open: confirm_enable}], was: "btn_telemetry_enable.${destination.id}"}
  # The row's switch, turned off: one step, the way out of the flow.
  - id: disable
    per: destination
    present: "has_rows and destinations.active and form = closed"
    effect:
      - {set: {result: none}}
      - issue: disable
        on_ok:      [{ask: destinations}]
        on_refused: [{set: {result: declined}}]
        on_fail:    [{set: {result: unknown}}, {ask: destinations}]
    was: "btn_telemetry_disable.${destination.id}"
  # The row's delete: the sheet first.
  - {id: delete, per: destination, present: "has_rows and form = closed", effect: [{set: {result: none}}, {open: confirm_delete}], was: "btn_telemetry_delete.${destination.id}"}
  # The row's test: the sheet first (gap test-sent-without-confirm). A new test clears the last one's line. While one is
  # out no second one is sent: every row's test is off, with the reason beside it (the model's writes take no time).
  - {id: test, per: destination, slots: [reason], present: "has_rows and form = closed", effect: [{set: {tested: none}}, {open: confirm_test}], was: {root: "btn_telemetry_test.${destination.id}", reason: "btn_telemetry_test__reason.${destination.id}"}}
  # A tap on the test's line clears it.
  # Not while the form is open: the AlertDialog is modal over the row.
  - {id: clear_test, per: destination, present: "has_rows and tested != none and form = closed", effect: [{set: {tested: none}}], was: "btn_telemetry_clear_test.${destination.id}"}
```

**Reading the blocks.** The overview is asked when the screen opens and every
5 s after, and Refresh asks it and the destinations again; Refresh is off while
the overview's read is out and says why. While the overview is out nothing of
an earlier answer is drawn as the answer (a timed read keeps the last one, gap
`poll-keeps-answer`). An answer draws the services online of the total, the
cognitive state, CPU, memory and disk, the day's messages, tasks, errors and
tokens, each the AI assistant's number, and the same counts again as Service
Health rows; what the answer did not carry is an em dash. The AI assistant
builds its overview from zeros and fills in what its services answered, so a 0
it sent can't be told from one nobody measured (an ask of CIRISAgent, as in
CSD-025 §6). A failed read draws "Couldn't read this" and no number; a
bare 404 draws "This device doesn't report AI assistant telemetry."

The destinations block is its own read with its own outcome. "No export
destinations configured" is drawn only when the AI assistant answered with
none: that is the safe state, and a read that is still out or failed must not
look like it. A role below ADMIN is answered 403 and sees the refusal, not an
empty list, and no +.

*Adding or editing.* The form holds the name, the endpoint, the format, which
signals, the credential type with the credential (masked) and, for a custom
header, its name, the interval, and whether it is on. The credential and the
header name are sent only while their fields are drawn: under None neither is
sent, under Bearer or Basic the header name is not, whatever was typed before
the type changed. On an edit, None clears the credential: the update sends
`auth_value` as null, and the sheet says that the saved credential is removed;
a type kept with its field left blank keeps it, and the sheet says that. As
soon as traces are ticked the form says what they hold and where they go
(`mobile.telemetry_traces_warning`), and the sheet says it again before
anything is saved (CIRISClient#686). Save is off until the name, endpoint and
interval are filled, a signal is ticked and a custom header has its name, and
says "Required" with the names of what is missing. Save opens the sheet, which
states what will be sent and to whom, the credential's kind (never its value),
and that what has been sent can't be called back, or that the destination is
saved switched off. Confirm sends it.
Made: the form closes and the list is read again. Declined (a name already used,
an interval outside 10–3600 s, an endpoint that is not http(s), a role below
ADMIN, the owner's stop): a line in the form, which stays open. Not known: the
form closes, a line on the page says it is not known whether it was saved, and
the list is read again.

The model's texts start blank, where the code's interval starts at "60" and the
edit form's name, endpoint and interval start as the destination's. So the
model reaches Save only after those are typed. A person can save sooner; what
is drawn and sent then is what the model has once they are typed, so the model
misses no state that draws or sends anything else. The format's three names
(OTLP, Prometheus, Graphite) are product names, the same in every language.

*A destination's row.* The switch turned on opens a sheet (the flow starts
again), which says what traces hold when the destination takes them; turned off
it is one step (the flow stops at the AI assistant's next check). Delete opens
a sheet, which speaks of this destination and not of its address: another one
may send to the same address, and goes on. Test should open one, because a test
reaches the endpoint now, with the stored credential when there is one (gap
`test-sent-without-confirm`). A test's 200 is drawn on its row until it is
tapped away; whether the endpoint answered is what the 200 says, which the
model does not follow (CSD5.md §6, item 2). A refusal and no answer are each
their own line.

*What a pass does not tell you.* That a destination that is off stops sending:
the client sends `enabled: false` and the AI assistant decides (§5). That the
export scheduler is running: it starts with the API adapter only when the
telemetry and config services are up (`adapter.py:962-975`), and nothing on
this screen says whether it did.

**The back arrow is a draft.** The fence below is not checked by the gate,
which reads only the `id:` it names.

```yaml csd5-draft
acts:
  # TelemetryScreen.kt: the arrow is ScreenTopBar's navigationIcon, on a window that is not compact. Inside the shell
  # ScreenTopBar draws no navigationIcon (ui/shell/ScreenTopBar.kt:84-106), and this screen is drawn only inside the
  # shell (CIRISApp.kt `showSidebar`), so the arrow is never drawn. The shell's own back leaves.
  - {id: back, effect: [{leave: true}]}
```

*Why it is a draft.* `btn_telemetry_back` is in the Kotlin, so the model must
account for it, and it is drawn in no state a person can reach. *Whose the
mismatch is.* The client's: the arrow is code that cannot run. *What moves it.*
Nothing moves it into the gated blocks; deleting the arrow from
`TelemetryScreen.kt` deletes this fence with it.

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than what §2 and
§2.1 say, with a pattern that holds while it is so. `check_csd_code_gaps.py`
fails when an entry's pattern stops holding, so closing a gap means deleting its
entry in the same commit.

```yaml csd:code_gaps
- id: poll-keeps-answer
  card: 'the 5 s read is an `ask`, and the model''s `ask` drops the old answer first (CSD/5 L3): as modelled the overview goes and the block is loading on every timed read'
  code: 'startPolling asks every POLL_INTERVAL_MS (5 s) and keeps the last overview, or the last failure, drawn while the read is out; Refresh stays enabled while a timed read is out. Right for a timed read; the model, as this card writes the read with `ask`, cannot say so; registry draft 8 has `reask` for a read that keeps what it holds, and this card is not rewritten to it yet (CSD5 section 6, as CSD-016 has it)'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/TelemetryViewModel.kt
  open_while: 'pace\.pause\(POLL_INTERVAL_MS\)'
  blocked_on: 'the rewrite of this card to `reask`, which registry draft 8 has for a read that keeps its answer (CSD5 section 4)'
- id: test-sent-without-confirm
  card: 'Test opens a sheet that says a request reaches the endpoint now, with the stored credential when there is one, whether the destination is on or off; the test is sent from its confirm (CSD/5 L6, way_back none). Whether a test deserves the sheet is open, for the owner (Eric) to rule'
  code: 'the row''s test IconButton sends the POST at the press'
  issue: 'CIRISClient#728'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TelemetryScreen.kt
  open_while: 'IconButton\(onClick = onTest, modifier'
- id: export-consent-not-recorded
  card: 'an export destination created or enabled is a consent:scope row naming the endpoint and the signals, drawn on the row as a receipt: who asked, what leaves, to whom, since when (telemetry_dest_consent_d1, section 6, item 4)'
  code: 'no row is written and none is drawn; the routes rewrite the AI assistant''s stored list of destinations and the row draws name, endpoint, signals and format only'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TelemetryScreen.kt
  open_until: 'telemetry_dest_consent'
  blocked_on: 'CIRISAgent#1204'
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| the overview | `GET /v1/telemetry/overview` | CIRISAgent | live (`telemetry.py:681`) — generated `getTelemetryOverviewV1TelemetryOverviewGet` (`CIRISApiClient.kt:6141, 9801, 9846`) — **404 on a node** |
| destinations | `GET /v1/telemetry/export/destinations` | CIRISAgent | live (`telemetry_export.py`) — **404 on a node** |
| add one | `POST /v1/telemetry/export/destinations` | CIRISAgent | live |
| edit one | `PUT /v1/telemetry/export/destinations/{id}` | CIRISAgent | live |
| remove one | `DELETE /v1/telemetry/export/destinations/{id}` | CIRISAgent | live |
| test one | `POST /v1/telemetry/export/destinations/{id}/test` | CIRISAgent | live |
| resource history | `GET /v1/telemetry/resources/history` | CIRISAgent | live (`telemetry.py:1917`); **not called** (stub `TelemetryApi.kt:216`) |
| current resource usage | `GET /v1/telemetry/resources` | CIRISAgent (`telemetry.py:748`) | live, **not called** (stub `TelemetryApi.kt:251`) |
| every metric, detailed | `GET /v1/telemetry/metrics` | CIRISAgent (`telemetry.py:966`) | live, **not called** (stub `TelemetryApi.kt:100`) — the card draws the overview's summary and cannot open one number |
| one metric over time | `GET /v1/telemetry/metrics/{metric_name}?hours=` | CIRISAgent (`telemetry.py:1756`) | live, **not called** (stub `TelemetryApi.kt:65`) — this is the drill-down a tile needs |
| reasoning traces | `GET /v1/telemetry/traces` | CIRISAgent (`telemetry.py:1260`) | live, **not called** (stub `TelemetryApi.kt:178`) |
| the unified view | `GET /v1/telemetry/unified?view&category` | CIRISAgent (`telemetry.py:1854`) | live — not called by this card: iOS probes it for boot progress (`PythonRuntime.ios.kt:230`). `getUnifiedTelemetry` (`CIRISApiClient.kt:9795`) is misnamed: it reads `overview` |
| ad-hoc query | `POST /v1/telemetry/query` | CIRISAgent (`telemetry.py:1717`) | live, **not called** (stub `TelemetryApi.kt:406`) |
| OTLP passthrough | `GET /v1/telemetry/otlp/{signal}` | CIRISAgent (`telemetry.py:639`) | live; machine export for a collector, not a card read |
| the agent's delivery receipt | `GET /v1/system/runtime/delivery-receipt` | CIRISAgent (`routes/system/runtime.py:98`) | live, **not called** — the agent's half of the trace receipt, i.e. whether what telemetry says was sent was held |
| a consent row for an export | — **unconfirmed** | CIRISAgent | blocks `building` for `telemetry_dest_consent_d1` |

`CIRISServer` v0.7.5 serves nothing under `/v1/telemetry`; its own are
`/v1/node/telemetry/logs` and `/v1/node/telemetry/otlp/metrics`
(`python/ciris_server/routes.tsv:155-156`), and every `/v1/telemetry` request
is passed to the AI assistant (§2.1). Agent rows are CIRISAgent `main`; §2.1
re-reads the ones this screen calls at v3.0.13. The node's own counters, `GET /v1/federation/metrics`
(`src/federation_surface.rs:697`), are NOT drawn here: their only readers are the
network hub's Interfaces and Queue tiles (`NetworkInterfacesViewModel.kt:86`,
`NetworkQueueViewModel.kt:56`), so they are cited in CSD-051. A node build's
Telemetry card has no node read at all.

## 4. Flow (how)

Open More › This AI assistant › Telemetry on an install with an AI assistant.

```yaml
expect:
  state: populated
  visible: [stat_telemetry_memory, stat_telemetry_tokens_24h, stat_telemetry_services_online]
```

With no export configured.

```yaml
expect:
  visible: [telemetry_destinations_empty]
```

Add a destination.

```yaml
expect:
  visible: [txt_telemetry_destination_endpoint.d1, chip_telemetry_destination_signals.d1, telemetry_dest_auth_d1, telemetry_dest_consent_d1]
```

Turn it off.

```yaml
expect:
  state: populated
  visible: [btn_telemetry_enable.d1]
```

On a node build.

```yaml
expect:
  absent: [nav_epistemic_telemetry]
```

The third fails today: a destination's card draws neither the credential's kind
nor the consent (§2.2, `export-consent-not-recorded`).

## 5. QA plan

**Platforms.** All five for the dashboard. The export destination CRUD is
driven on desktop against a stub collector; `POST .../test` needs a reachable
endpoint.

**Not tested here.** That the export actually stops when the toggle is off.
The client sets `enabled = false` and the agent decides; nothing on this side
can observe the egress. That is worth stating rather than implying: **the one
thing a person uses this control for is the one thing this screen cannot
confirm.**

## 6. Card vs API vs CC — the delta

1. **Wrong build — fixed.** The shell now draws Telemetry only under More ›
   the AI assistant, and that row only where an AI assistant is attached
   (`ShellEntry.MORE_AGENT`, `agentOnly = null`). A failed read draws no
   zeroed dashboard (§2, `csd:states`).
2. **Every part carries its tag.** The numbers, the two blocks' states, a
   destination's row with its switch, test, edit and delete, and every field of
   the add dialog. (`btn_telemetry_back` is never drawn inside the shell.)
3. **A write that did not land says so — closed.** The two reads' failures are
   drawn (`readFailure`, `destinationsFailure`), and so is a write's no, with
   its reason, and a write with no answer, after which the list is read again.
4. **CC conflict — the substantive one.** Configuring a telemetry export is a
   consent-relevant act with no consent record. **Ask (CIRISAgent): emit a
   `consent:scope:*` row (CC 3.3.1 / CC 3.4.5) when an export destination is
   created or enabled, naming the endpoint and the signal set,** so the audit
   can answer where an agent's traces have been going. And render it here as a
   receipt: *who asked, what leaves, to whom, since when.*
5. **The `traces` signal deserves a warning — given (CIRISClient#686).**
   Exporting `metrics` is operational. Exporting `traces` sends the agent's
   reasoning — and, through `subject_key_ids`, material about the people it
   reasoned about — off the node. The form says so when they are ticked, and
   the sheet before a save and before a destination is turned on says it again.
6. **Recommended placement: unchanged, but split.** The dashboard half belongs
   under This node. The export console is arguably an "Everything I shared"
   card, since that instrument is where a person looks for "what has left
   here". Recorded as an option, not a proposal: splitting one screen across
   two instruments is a cost, and the `consent:scope:*` receipt in (4) would
   surface the export in Everything I shared without moving the control.
7. **A custom header without a name.** The form asks for the name, so this
   screen sends none without. The routes take one: the export then sends the
   credential as `X-API-Key` (`telemetry_export_scheduler.py:209`), the test
   raises on the missing name (`telemetry_export.py:430`; seen in-process at
   3.1.1), and an edit that leaves the name out keeps the last one. **Ask
   (CIRISAgent): refuse a custom header without a name, or let the test use the
   name the export uses.**

## 7. Review — runtime group

Card checked against CIRISAgent `main` and CIRISServer `main`. Tests: `client/shared/src/desktopTest/.../viewmodels/RuntimeGroupReviewTest.kt`.

**Checked:** all six `/v1/telemetry/export/destinations*` routes exist on main and
the field names match; `auth_value` comes back `***REDACTED***` and the edit form
correctly does not prefill it.

**Still open**
- A telemetry export is a standing egress with no consent record:
  `blocked_by: CIRISAgent#1204`.

**Stage:** envisioned → envisioned. The screen exists and is wired, so
"envisioned" undersells it, but the consent gap above is a CC MUST the card does
not meet; promoting it would say otherwise.
