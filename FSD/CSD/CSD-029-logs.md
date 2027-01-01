# CSD-029 — Logs (one stream of what happened on this device)

**CSD**: CSD-029 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.6) · **Origin**: the Locked Spec, "This node"; the owner's ruling of 2026-12-14 (CIRISClient#477)
**Flow**: unwritten — the tags below are the contract the flow will drive
**Built**: `ui/screens/LogsScreen.kt`, `viewmodels/LogsViewModel.kt`, `api/LogsDownloadApi.kt`; tested by `LogsOneStreamTest`, `LogsScreenDrawnTest`, `LogsDownloadTest`, `LogsShareTest`, `ShareFileIosTest`

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can read what happened on their device, and send it to someone who
can help, from any state the screen is in.**

**The ruling** (Eric, 2026-12-14, CIRISClient#477), after a person on an Android
phone could not send logs for a call problem:

> "that is a huge bug, and why is it node instead of device? Fix that, download
> always available, logs are one stream, that is what filter is for"

What had happened: the screen opened on **Source: Node**, and with that source
the top bar drew Filter and refresh only. Download was drawn for the Agent
source alone (0.6.11, `onDownload != null && !isNodeMode`), Share only after a
download, and nothing said to change the source. The person concluded there was
no way to send logs, and the evidence for a poor call was lost.

The ruling has four parts, and each is a rule of this card:

1. **Download is always drawn.** It takes no source, no mode and no filter. It
   is disabled in one state only, while a download is being prepared, and the
   screen says that in words (§2.2).
2. **Logs are one stream.** There is no source to choose before a list is
   shown. This device's lines and the agent's are one list ordered by time, each
   line carrying where it came from; the filter narrows it. When the agent does
   not answer, the device's lines still show and the screen says whose are
   missing.
3. **The word is "device".** "Node" is our word, not the person's. Nothing a
   person reads on this screen says "node".
4. **Share is the act after Download, on every phone.**

This card used to hold up its source picker as "the pattern the other eleven
should copy". It is withdrawn: a picker in front of a list is a choice the
person has to get right before they see anything, and one of its two values hid
the screen's most important act.

## 2. Surface (what)

```yaml csd:surface
surface: logs
screen: Logs
```

`nav_map` derives `destination_more -> nav_more_device ->
nav_epistemic_logs`. Not agent-only (`ShellEntry.MORE_DEVICE`): the screen is drawn on every install, and
on one with no agent the list is the device's lines and Download writes the
device's own file (§2.3).

```yaml csd:shows
registry_sha256: 2143184473b97c5f807422276788a54a78a41798e68b720decd4dea968e125da
fields:
  - ceg: x_private:log_origin
    use: display-only
    type: "enum[device,agent]"
    example: "device"
    renders: "Device / Agent (mobile.source_device, mobile.source_agent) on every line: where the line came from. The tag's value is `device` or `agent`"
    tag: "proposed:txt_logs_row_origin_20260925093129_000_2x7q9"
  - ceg: x_private:log_origin_filter
    use: read
    type: "enum[all,device,agent]"
    example: "all"
    renders: "Source: All / Device / Agent, in the filter. Drawn only on an install with both origins; all by default"
    tag: "proposed:chip_logs_origin_all"
  - ceg: x_private:log_level
    use: read
    type: "enum[ALL,INFO,WARN,ERROR]"
    example: "INFO"
    renders: "the level filter, a MINIMUM: ALL, INFO+, WARN+, ERROR+. INFO+ by default. `txt_logs_level_shown` says which, with the filter closed. Each row carries its own level"
    tag: "proposed:chip_logs_level_info"
  - ceg: x_private:log_service
    use: read
    type: string
    example: "federation"
    renders: "federation — the service filter, built from the services of the lines read"
    tag: chip_logs_service_all
  - ceg: x_private:log_timestamp
    use: display-only
    type: timestamp
    example: "2026-09-25T09:31:29.000Z"
    renders: "09:31:29 — the row's time, monospaced"
    tag: "proposed:logs_row_ts_20260925093129_000_2x7q9"
  - ceg: x_private:log_message
    use: display-only
    type: string
    example: "peer wa-peer-4a19c2 admitted"
    renders: "the row's text, on its own line under the row's facts. The tag is the row's time to the second, its fractional digits when the host sends them, and a short hash of its id — a flow matches on the 14-digit prefix (logs_row_msg_20260925093129*)"
    tag: "proposed:logs_row_msg_20260925093129_000_2x7q9"
  - ceg: x_private:log_auto_scroll
    use: read
    type: bool
    example: true
    renders: "Follow new lines — a switch; on by default"
    tag: switch_logs_auto_scroll
  - ceg: x_private:log_download
    use: emit
    type: string
    example: "Downloads/ciris-logs-20261214T081201Z.zip"
    renders: "Download logs, in the top bar, always. What it did is one line under the bar (`logs_download_result`): where the file is, and whose logs it holds"
    tag: btn_logs_download
  - ceg: x_private:log_share
    use: emit
    type: string
    example: "ciris-logs-20261214T081201Z.zip"
    renders: "Share, a filled button under the result line once a file was written, where the app has a share sheet (Android, iOS). On a desktop: Show in folder (`btn_logs_show_in_folder`)"
    tag: btn_logs_share
  - ceg: "trace_summary:{kind}"
    bind: {kind: log}
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "What this log is, constitutionally. NOT APPLICABLE TODAY and that is the honest answer: the log routes return operational log lines, not a CC 3.1.5 trace. The field is declared so the CSD states the distinction rather than implying a log is evidence."
    tag: "proposed:logs_provenance_note"
    blocked_by: CIRISAgent#1210
```

**The `trace_summary` row is a deliberate negative.** A person reading this
screen after an incident will treat what they see as a record. Under CC 3.1.5 /
CC 3.4.5 a record of an agent's reasoning is a `trace:*` — signed, pro-self,
emitter-bound. A log line is none of those: it is unsigned, third-party-
writable in principle, and carries no `attesting_key_id`. The screen should say
so once rather than letting a person infer weight it does not have.

```yaml csd:states
populated: {tag: logs_list, renders: "the one stream: every origin's lines, oldest first, the newest at the bottom, at most one page of them"}
empty:     {tag: logs_empty, renders: "a read that was ANSWERED and matched nothing: 'No logs matching current filters'. Never under a failed read"}
loading:   {tag: logs_loading, renders: "a progress affordance while the first read is in flight, no sentence"}
error:     {tag: logs_error, renders: "no origin's route was listed, and at least one did not answer. The failure is said in the reader's language, never as a status; lines read before it, over the same question, stay under it, and `logs_empty` is not drawn"}
```

**Part of the stream missing is not one of the four states, and is said.** When
one origin answers and another does not, the list is `populated` with the lines
that came (the device's are drawn while the AI assistant's are still awaited), and a
line above it says whose are missing: `txt_logs_unread_agent`
("The AI assistant isn't answering, so only this device's lines are shown.") or
`txt_logs_unread_device`. It is never drawn as an empty list or as the whole
answer: where all that was read is nothing, and an origin did not answer, that
line stands and `logs_empty` does not.

**An origin that says no is not one that failed.** It answered, and its reason is
what is drawn (`state_logs_agent__refused`, `state_logs_device__refused`): the
owner's stop, too many requests, or an account that may not see this device's
log. Where this install has both origins a line above the reason says whose lines
are not shown (`txt_logs_missing_agent`, `txt_logs_missing_device`). The other's
lines stay. Where one says no and the other does not answer, each has its line and
its reason, and that second one is `logs_error`.

### 2.1 One stream, and what narrows it

| what | how |
|---|---|
| the list | every origin's page merged by timestamp, oldest first (`mergeLogLines`); a line with no readable time sorts as the oldest; cut to the newest page |
| where a line came from | who wrote it, not who handed it over: `LogOrigin.DEVICE` (the node's own log) or `LogOrigin.AGENT`, drawn on the line as "Device" or "Agent". An AI assistant from 3.1.1 hands over the node's lines too, under the service `ciris_node`; they are the device's (`linesByWriter`, below) |
| level | a minimum. ALL, INFO+, WARN+, ERROR+; INFO+ by default, because a node can write a DEBUG line a millisecond during a call (#477, "Related") |
| source | All, Device, Agent. Narrowing to one origin asks only that origin's route |
| service | every service of the lines read, by its whole name. While one is picked those of the last read without it stay on offer, and the row is always drawn: a picked service with no line is never left on with nothing to take it off |
| search | over the lines already read: message, service, level. Nothing is asked of the node |
| page | 50, 100 or 200 lines; 100 by default. The list never holds more |

**The device's lines come by two ways, and are drawn once.** The AI assistant's
answer (from CIRISAgent 3.1.1) holds the node's lines beside its own. Where the
node runs as a program of its own, the device's own route has the same lines, and
the assistant's copy goes. Where the node runs inside the assistant's process (every
phone, the Linux package) it writes no file of its own, the device's route answers
with none, and the assistant's copy is the only one: it is drawn as the device's.
Narrowed to Device, the screen then asks the assistant for `service=ciris_node`, once
a refresh, and says nothing if that second place has none either.

Which origins an install has comes from two facts the client already reads: the
node's `edition` (`GET /v1/federation/conformance`, never the version string)
and the probed `ClientMode` (`logsAsks`).

| install | asked | drawn as |
|---|---|---|
| edition 2, an agent | `GET /v1/node/telemetry/logs` and `GET /v1/telemetry/logs` | Device and Agent |
| edition 2, no agent | `GET /v1/node/telemetry/logs` | Device |
| before edition 2 or edition unread, an agent | `GET /v1/telemetry/logs` | Agent |
| before edition 2 or edition unread, no agent | `GET /v1/telemetry/logs` | Device |

### 2.2 Acts, and what each says when it cannot be pressed

A disabled act names its reason (`packaging/csd5/ui_primitives.json`, law 5);
an act that does not apply on a platform is absent, not disabled.

| act | tag | drawn | pressable | when it is not |
|---|---|---|---|---|
| Download logs | `btn_logs_download` | **always**: every install, every source state, every filter, every download state | in every state but one | while a download is being prepared it is disabled, and `logs_download_result` reads `mobile.logs_download_working`, "Preparing the logs…" |
| Share | `btn_logs_share` | once a download wrote a file, where the app has a share sheet (`canShareFiles()`: Android with the logs FileProvider, iOS) | always when drawn | absent on desktop and the web, which have no share sheet; absent before a file exists |
| Show in folder | `btn_logs_show_in_folder` | once a download wrote a file, on a desktop with a file manager (`canRevealFiles()`) | always when drawn | absent on phones and the web |
| Filter / Hide | `btn_logs_toggle_filters` | always | always | |
| Refresh | `btn_logs_refresh` | always | always; a second press replaces the read in flight | |
| level, source, service, page chips | `chip_logs_level_*`, `chip_logs_origin_*`, `chip_logs_service_*`, `chip_logs_limit_*` | in the filter; the source chips only on an install with both origins | always | |
| one line | `item_log_entry_*` | every line; its details open under it (the trace it belongs to and what its writer sent with it), where it has some | always | |
| Follow new lines | `switch_logs_auto_scroll` | in the filter | always | |

### 2.3 What Download writes

Download ends with a file wherever this device can write one. Which file, and
what the screen says (`logs_download_result`):

| the install, and the agent's answer | written | the screen says |
|---|---|---|
| an agent; 200 | the agent's zip: the tail of every agent log and every node log under `<CIRIS_HOME>/logs`, redacted, with a MANIFEST | `mobile.logs_download_saved` (how many files, where) |
| **no agent** (the agent's route is not asked) | this device's own file | `mobile.logs_download_device_saved`, "Saved this device's logs to {where}" |
| an agent; the node answers 502 for it (#374), or nothing answers | this device's own file | `mobile.logs_download_agent_silent` |
| an agent; any other failure | this device's own file | `mobile.logs_download_local_only`, with the reason's own sentence (the owner's stop, too many requests, an ended session, the id a node or an agent names), or the agent's words where the app has none for it |
| an agent before 2.17.0 (404) | this device's own file | `mobile.logs_download_too_old`, then `mobile.logs_download_device_saved` |
| not the owner (403) | this device's own file | `mobile.logs_download_not_owner`, then `mobile.logs_download_device_saved` |
| nothing can be written here (the web) | nothing | `mobile.logs_download_not_written`, or the failure alone, in words: `mobile.logs_download_failed` with the reason as above, and `proxy.agent_not_answering` for an agent that isn't answering |

**This device's own file** is one text file (`DebugBundle`): the reason at the
top, the app's facts (versions, platform), the app's own recent log buffer, on
Android the tails of the agent's log files read from the app's own storage, and
then the node's own log lines read from the device route of §2.1, up to 2,000
of them, redacted like the rest. When the node refuses that read the file says
"not read" and the status, and is still written. It is not the agent's zip, and
the screen never says it is.

Before the ruling, an install with no agent got no file at all: Download was
not drawn there, and the route behind it is the agent's, which a node with no
agent does not serve (read from source; its status there was not observed, and
a 404 would have read as "This agent is too old"). Not owning the agent, or an
old agent, also ended with nothing.

### 2.4 Share, per platform

| platform | after a file is written |
|---|---|
| Android | Share opens the system chooser on a copy under the app's cache (`<cache>/logs/`), through the `<package>.logs` FileProvider. The saved file is also in Downloads. An Android host that does not declare the provider draws no Share (CIRISAgent declares it since 2.17.0; this repo's `androidApp` does) |
| iOS | Share presents `UIActivityViewController` (AirDrop, Mail, Messages, Save to Files) on a copy written under the app's temporary directory, never Documents, from the key window's top view controller, anchored for iPad. The shared library presents it itself; the host has nothing to call. Where the app keeps `UIFileSharingEnabled` off (CIRISAgent's, because the node's home is in Documents) it is the only way a file leaves the app: Files doesn't list the folder, and the result line names the app and the file alone. This repository's app has it on, and the line says where Files lists the copy: Files app › iPhone › CIRIS › the file (`placeOnIphone`) |
| desktop | no share sheet. The saved path is shown, and Show in folder opens the folder |
| the web | nothing can be saved; the screen says so |

### 2.5 What the list costs, and its bound

The list reads itself; that is a cost on the device and on the node, so it is
bounded and stated.

* **When.** Once when the screen opens, afresh: level INFO+, no search, every origin
  and service, and no line of the visit before (a filter from last time would hide
  lines with nothing on screen to say so). Then every 10 s, only while the screen
  is drawn, the app is in front of the person and no call or ring is live
  (`AppVisibility.isQuietForeground`). In the background and during a call the
  loop is parked: no timer, no request, no new list drawn. During a call the
  screen says so (`txt_logs_paused`, "Paused during a call. Tap refresh to load
  now."). Refresh is the person asking and reads once, in any state.
* **After a no.** An origin that is stopped or had too many requests is asked again
  with the rest: the answer can change by itself. One that says no for another
  reason (the account, an ended session) isn't asked by the timer; its reason stays
  until Refresh, a changed filter or the next visit asks again. Where nothing is left
  to ask, `txt_logs_auto_refresh` is not drawn.
* **How much.** One refresh is one request per origin when the newest page
  holds nothing below the level, or is not full: the usual case, and all there
  is to ask at ALL. When lines below the level crowd a full page, that origin
  is asked once per level at or above the one wanted until the next manual
  refresh or filter change, because both hosts match a level exactly: at INFO+,
  three requests to the node and four to the agent. Narrowed to Device on an install
  whose device route has no lines, the same again to the agent (§2.1). One refresh at
  a time, never overlapping.
* **How large.** Each request asks for one page (50, 100 or 200 lines), and the
  list never holds more than one page.

### 2.6 The blocks

```yaml csd:inputs
# `mode` says whether there is an AI assistant on this device. With none, only the device's own route is asked. The
# blocks describe a node of edition 2 (CIRISServer 0.6 and later); §2.1 has what an older one is asked.
context: [mode]
local:
  # The filter panel is open (LogsScreen.kt `showFilters`, a remember: closed each time the screen opens).
  filters:   {type: bool}
  # The lowest level shown. INFO+ is picked at first, and that is said above the list (`level_shown`), because it hides
  # lines: a node can write a DEBUG line a millisecond during a call (#477). `other` stands for ALL, WARN+ and ERROR+.
  level:     {type: enum, values: [info, other]}
  # Whose lines are asked for; offered only where there is an AI assistant.
  origin:    {type: enum, values: [all, device, agent]}
  # `one` stands for any one service of the lines read.
  service:   {type: enum, values: [all, one]}
  # How many lines one read asks for, 100 at first. `other` stands for 50 and 200.
  page:      {type: enum, values: [hundred, other]}
  # Narrows the lines already read, and asks nothing.
  search:    {type: text}
  # Follow new lines: the list goes to the newest one when it comes.
  follow:    {type: bool, init: true}
  # The one line whose details are open.
  open_line: {type: bool, lives_while: lines}
  # A call or a ring is live: the list doesn't read itself again until it ends (§2.5).
  paused:    {type: bool}
  # What the last download left (§2.3). Every one but `none` is a file on this device.
  #   saved: every log file there is: the AI assistant's zip or, where there is no assistant, this device's own file.
  #   own_only: the AI assistant answered and gave no zip (403 to a person who isn't the owner, 404 from one before
  #     2.17.0, or another refusal with its own words): this device's own file, and the line says why.
  #   unanswered: the AI assistant did not answer: this device's own file, and the line says so.
  # On the web nothing can be saved, and the same line says that instead (mobile.logs_download_not_written).
  download_result: {type: enum, values: [none, saved, own_only, unanswered]}
reads:
  # GET /v1/node/telemetry/logs?level&service&limit (CIRISApiClient.getNodeOwnLogs; CIRISServer src/telemetry_logs.rs):
  # the lines this device's node wrote.
  #   listed: 200 {data: {logs, total, has_more}}, newest first. None where the node writes no file: inside the AI
  #     assistant's process its lines are in the assistant's answer only (§2.1).
  #   declined: 403 from the gate (require_operator): asked from another computer, without the owner's session. A
  #     sentence and no id.
  # A 401 is the session layer's (SessionRetry). A reply that can't be read is `failed`.
  device:
    via: {verb: GET, path: /v1/node/telemetry/logs}
    of: [level, service, page]
    carries:
      answer: {type: enum, values: [listed, declined]}
      # At least one line.
      any: {type: bool, facet: data}
    where:
      - "device.answer = listed or not device.any"
  # GET /v1/telemetry/logs?level&service&limit (CIRISApiClient.getSystemLogs; CIRISAgent routes/telemetry.py), asked
  # only where there is an AI assistant; the node passes it on.
  #   listed: 200 {data: {logs, total, has_more}}, newest first: the assistant's log, its audit trail and, since 3.1.1,
  #     the node's lines under the service `ciris_node`.
  #   refused: 423 {detail: {kind: stopped_by_owner, message, since}}, the owner's stop. `kind` is the id.
  #   limited: 429 {error: rate_limit_exceeded}.
  # The assistant's 500 and 503, the node's 502 when the assistant does not answer (proxy.agent_not_answering), no
  # answer at all and a reply that can't be read are `failed`.
  agent:
    via: {verb: GET, path: /v1/telemetry/logs}
    of: [level, service, page]
    carries:
      answer: {type: enum, values: [listed, refused, limited], keyed_on: kind}
      any: {type: bool, facet: data}
    where:
      - "agent.answer = listed or not agent.any"
writes:
  # GET /v1/telemetry/logs/download?tail_kib=N (CIRISApiClient.downloadLogsZip; CIRISAgent, from 2.17.0): the zip of
  # every log file on this device. It writes a file here and nothing on the node, so it signs nothing and takes one
  # step. Where there is no AI assistant that route is not asked: the device's own file is written from the lines of
  # `device`'s route (§2.3), and the press ends as `saved`.
  download: {via: {verb: GET, path: /v1/telemetry/logs/download}, sends: [], row: null, confirm: false, in_flight: true}
defs:
  device_lines: "device = ok and device.answer = listed and device.any"
  agent_lines:  "agent = ok and agent.answer = listed and agent.any"
  lines:        "device_lines or agent_lines"
  # What the filter asks for was asked and answered.
  device_done:  "origin = agent or (device = ok and device.answer = listed)"
  agent_done:   "mode = node or origin = device or (agent = ok and agent.answer = listed)"
  # It answered, and the answer is no.
  device_no:    "device = ok and device.answer = declined"
  agent_no:     "agent = ok and (agent.answer = refused or agent.answer = limited)"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/LogsScreen.kt
instances:
  # ── what the last download did, one line under the bar ──
  - {id: downloading, primitive: FieldRow, of: download, present: "download = pending", was: logs_download_result}
  - {id: saved, primitive: FieldRow, present: "download_result = saved", was: logs_download_result}
  - {id: saved_own_only, primitive: FieldRow, present: "download_result = own_only", was: logs_download_result}
  - {id: saved_unanswered, primitive: FieldRow, present: "download_result = unanswered", was: logs_download_result}
  # ── the filter ──
  - {id: search, primitive: Field, var: search, present: filters}
  # A changed filter is another question: the lines on screen go at the press (L11), and the screen asks again.
  - {id: level, primitive: Choice, var: level, present: filters, on_change: [{drop: [device, agent]}], was: "chip_logs_level_$which"}
  - {id: origin, primitive: Choice, var: origin, present: "filters and mode = agent", on_change: [{drop: [device, agent]}], was: "chip_logs_origin_$which"}
  - {id: service, primitive: Choice, var: service, present: filters, on_change: [{drop: [device, agent]}], was: [chip_logs_service_all, "chip_logs_service_$service"]}
  - {id: page, primitive: Choice, var: page, present: filters, on_change: [{drop: [device, agent]}], was: "chip_logs_limit_$limit"}
  - {id: follow, primitive: Choice, var: follow, present: filters, was: switch_logs_auto_scroll}
  # ── whose lines are missing. Nothing is said of the device's where the AI assistant's answer brought them along (§2.1) ──
  # It did not answer, and the other's lines are shown.
  - {id: unread_agent, primitive: FieldRow, present: "origin = all and agent = failed and device = ok and device.answer = listed"}
  - {id: unread_device, primitive: FieldRow, present: "mode = agent and origin = all and device = failed and agent = ok and agent.answer = listed"}
  # It said no, or it did not answer while the other said no: the line names whose lines, and the block under it why.
  - {id: missing_agent, primitive: FieldRow, present: "mode = agent and origin != device and (agent_no or (agent = failed and device_no))"}
  - {id: missing_device, primitive: FieldRow, present: "mode = agent and origin != agent and (device_no or (device = failed and agent_no))"}
  # ── what the list is: how many lines, from which level, and whether it follows ──
  # An em dash until something was read (L4).
  - {id: count, primitive: FieldRow}
  - {id: level_shown, primitive: FieldRow}
  - {id: following, primitive: FieldRow, present: follow}
  # ── the two reads, drawn as one list ──
  - id: device
    primitive: StateBlock
    of: device
    present: "origin != agent"
    states:
      idle:      "device = idle"
      loading:   "device = pending"
      error:     "device = failed"
      # The account that asks may not see this device's log (auth.not_the_owner).
      refused:   device_no
      empty:     "device = ok and device.answer = listed and not device.any"
      populated: device_lines
    was: {loading: logs_loading, error: [logs_error, logs_not_on_this_node], populated: logs_list}
    was_why: "ReadFailureBlock draws a failed read as logs_error. The other tag it makes, logs_not_on_this_node, is never drawn here: the routes asked are ones this device's edition serves, so the view model has a 404 as a failure too (servedEverywhere)"
  - id: agent
    primitive: StateBlock
    of: agent
    present: "mode = agent and origin != device"
    states:
      idle:      "agent = idle"
      loading:   "agent = pending"
      error:     "agent = failed"
      # The owner's stop (notice.stop.text), or too many requests.
      refused:   agent_no
      empty:     "agent = ok and agent.answer = listed and not agent.any"
      populated: agent_lines
    was: {loading: logs_loading, error: [logs_error, logs_not_on_this_node], populated: logs_list}
    was_why: "As for `device`: logs_not_on_this_node is never drawn"
  # One line of the stream, whoever wrote it: its time, how severe, whose, which part of the program, and its words.
  - {id: line, primitive: ItemRow, per: line, present: lines, was: "row_logs_line.${log.rowKey}"}
  - {id: line_time, primitive: FieldRow, per: line, present: lines, was: "logs_row_ts_${log.rowKey}"}
  - {id: line_level, primitive: Chip, per: line, present: lines, was: "chip_logs_line_level.${log.rowKey}"}
  - {id: line_origin, primitive: Chip, per: line, present: lines, was: "txt_logs_row_origin_$rowKey"}
  - {id: line_service, primitive: FieldRow, per: line, present: lines, was: "txt_logs_line_service.${log.rowKey}"}
  - {id: line_words, primitive: FieldRow, per: line, present: lines, was: "logs_row_msg_${log.rowKey}"}
  # Its details, where the line has some.
  - {id: line_more, primitive: FieldRow, per: line, present: "lines and open_line", was: "txt_logs_line_more.${log.rowKey}"}
  # The one sentence for nothing: every read asked for answered, and with no line; or the search leaves none of them.
  - {id: nothing_found, primitive: FieldRow, present: "(device_done and agent_done and not lines) or (lines and search != blank)", was: logs_empty}
  # ── what the list does by itself ──
  # Not where the device's no is all there is: nothing is asked again by itself. (Narrowed to Device beside an AI
  # assistant, that second place is still asked, §2.1.)
  - {id: auto_refresh, primitive: FieldRow, present: "not paused and not (mode = node and device_no)"}
  - {id: paused, primitive: FieldRow, present: paused}
```

```yaml csd:acts
acts:
  # Not a press: the screen asks what its filter needs when it opens, and whenever it has let go of the last answer.
  - {id: ask_device, present: "origin != agent and device = idle", effect: [{ask: device}]}
  - {id: ask_agent, present: "mode = agent and origin != device and agent = idle", effect: [{ask: agent}]}
  # Not a press: every 10 s while the screen is drawn, the app is in front and no call is live (§2.5).
  # The device's no stands until the person asks again (§2.5); the AI assistant's can pass by itself.
  - {id: poll, present: "not paused and device != pending and agent != pending and not device_no", effect: [{drop: [device, agent]}]}
  - {id: poll_agent, present: "not paused and device_no and agent != idle and agent != pending", effect: [{drop: [agent]}]}
  # Not a press: a call or a ring begins, and ends.
  - {id: call, effect: [{toggle: paused}]}
  - id: download
    enabled: "download != pending"
    reason: mobile.logs_download_working
    effect:
      - {set: {download_result: none}}
      - issue: download
        on_ok:      [{set: {download_result: saved}}]
        on_refused: [{set: {download_result: own_only}}]
        on_fail:    [{set: {download_result: unanswered}}]
  # Share where the app has a share sheet (Android, iOS), Show in folder on a desktop; neither on the web (§2.4).
  - {id: share, present: "download_result != none", effect: []}
  - {id: show_in_folder, present: "download_result != none", effect: []}
  - {id: toggle_filters, effect: [{toggle: filters}]}
  # A press while a read is out replaces it.
  - {id: refresh, effect: [{drop: [device, agent]}]}
  - {id: open_line, per: line, present: lines, effect: [{toggle: open_line}], was: "item_log_entry_${log.id}"}
```

**Reading the blocks.** The two reads are one list: a row is a line of either, and
which of the two wrote it stands on the row. Each read has its own state, so that a
silent AI assistant and an empty device log are never one sentence. A filter lets
go of both answers at the press, and `ask_device` / `ask_agent` then ask only the
routes the filter needs.

**What the model leaves out.** Whether a search leaves any line (the model has the
rows and `nothing_found` together where the box is filled; the screen draws one or
the other); the second place the device's lines are looked for (§2.1); how many
requests one read is (§2.5); that a phone, a desktop and the web offer different
acts after a download (§2.4); and that the last download's line and its Share are
still there when the screen is opened again, as its file is.

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| the agent's lines | `GET /v1/telemetry/logs?level&service&limit` | **both** on 0.5; the AGENT's on 0.6 | 0.5: live on CIRISServer and CIRISAgent (`telemetry.py`). **0.6 (edition 2, rev 21): `/v1/telemetry` is a brain prefix** (`src/brain_fold.rs` `BRAIN_PREFIXES`): the node reverse-proxies it to the agent and serves nothing there itself. `level` is an exact match (`telemetry_logs_reader.py`, `entry.level != level.upper()`); the agent spells a warning `WARNING` and has `CRITICAL`. Since CIRISAgent 3.1.1 one stream, newest first: the agent's log, its audit trail and the node's lines under the service `ciris_node` (their WARN as WARNING, their TRACE as DEBUG), with `has_more` true when more than a page was found. The client puts either order right (`newestPage`) |
| the device's lines, 0.6 | `GET /v1/node/telemetry/logs?level&service&limit` | CIRISServer | **served on 0.6** (`src/telemetry_logs.rs`, operator-gated: the owner's session), `{data: {logs[], total, has_more}}`, newest first. `level` is an exact, case-insensitive match; the node spells a warning `WARN` and writes TRACE and DEBUG. Each request reads every un-archived `ciris-server.log*` file whole before it filters (read from source, `read_entries`) |
| the log download | `GET /v1/telemetry/logs/download?tail_kib=N` → `application/zip`, `Content-Disposition` filename `ciris-logs-<UTC>.zip`, `X-CIRIS-Log-Files` | CIRISAgent (a brain route; on a folded 0.6 install it is reached through the node's proxy) | **2.17.0**. Owner session (ADMIN): 403 otherwise; 404 on an older agent. A node with no agent mounts no proxy for it (read from source), and the client does not ask it there |
| a node-only download | — | CIRISServer | **0.6: pending (CIRISServer).** No route hands over the node's log FILES without an agent. The device's own file (§2.3) carries the node's lines through the read route instead |
| available services | the lines read | **both** | derived client-side |

Read from source: CIRISServer `775fd259` (the pinned ref) for `telemetry_logs.rs`,
`proxy.rs` and `brain_fold.rs`; CIRISAgent `main` for `telemetry_logs_reader.py`.
Not observed on a node for this card's change.

### 3.1 What answers 502 (CIRISClient#374)

Field report, Pixel 6, agent 3.0.2 / server 0.6.6: Download logs said "HTTP 502" and the log list
"API error: HTTP 502", while the node's `/health` answered ok. Read against CIRISServer
`candidate-0.6.9-c1` (`a4a24739`) and CIRISAgent `main`:

* **Neither agent handler has a 502.** `download_logs` and `get_system_logs` read files and the
  audit service; they make no call to the node. The agent's own proxy towards the node
  (`node_proxy.py`) does answer 502, as JSON with a `detail`, but never for `/v1/telemetry`, which it
  refuses to forward.
* **The node's reverse proxy does** (`src/proxy.rs`): when the agent behind it does not answer, every
  brain prefix answers 502. To 0.7.6 the body is plain text, `upstream <url>: <error>`; since 0.7.7 it
  is `{error, reason_id: proxy.agent_not_answering}` (CIRISServer#1055), and
  `proxy.agent_answer_not_passed` where the agent answered and the node could not pass it on. The
  client read `detail` from JSON only, so the person saw a bare status. So the node was up and the
  agent behind it was not answering; the node's `/health` does not say that.
* **The client asked the agent's route for the device's lines on 0.6**, through the proxy, so a
  silent agent hid a running node's logs. The device's own route is asked now, always.

What the screen does: a 502 in either of the node's two shapes for a silent agent is
`LogsDownload.AgentNotAnswering`. The download then writes this device's own file (§2.3) and says
`mobile.logs_download_agent_silent`. An answer that was not passed on is `agent; any other failure`,
and its reason is the id's own sentence from the bundle. Neither
that nor any other row of §2.3 reads as the zip having been saved (`LogsDownloadTest`,
`LogsDownloadWireTest`, `LogsOneStreamTest`).

Not the client's, written up for CIRISServer and CIRISAgent (no issue filed from here): the node's
health reads ok while its folded agent is down; the node's log route has no minimum-level filter and reads whole files per
request, which is what makes "INFO and above" several requests (§2.5); and the agent's reader
labels its log's wall-clock time as UTC, so on a device whose clock is not on UTC the two origins'
lines may interleave by the zone offset (not verified on a device).

## 4. Flow (how)

Open More › this device › Logs, on any install.

```yaml
expect:
  state: populated
  count: {of: "logs_row_msg_*", min: 1}
  visible: [btn_logs_download, btn_logs_toggle_filters, btn_logs_refresh, txt_logs_level_shown]
  absent: [dropdown_logs_source, menu_logs_source_node, menu_logs_source_agent]
  text: {txt_logs_level_shown: "INFO+"}
```

Press Download.

```yaml
expect:
  visible: [btn_logs_download, logs_download_result]
```

On a phone, once the result names a place.

```yaml
expect:
  visible: [btn_logs_share]
```

Open the filter on an install with an agent, and choose Agent.

```yaml
expect:
  visible: [chip_logs_origin_all, chip_logs_origin_device, chip_logs_origin_agent]
  count: {of: "txt_logs_row_origin_*", min: 1}
```

Search for a string no line contains.

```yaml
expect:
  state: empty
  visible: [logs_empty, btn_logs_download]
  absent: [logs_error]
```

Point the app at a node that answers no log read.

```yaml
expect:
  state: error
  visible: [logs_error, btn_logs_download]
  absent: [logs_empty]
```

Stop the AI assistant, and open Logs.

```yaml
expect:
  state: populated
  visible: [txt_logs_missing_agent, state_logs_agent__refused, btn_logs_download]
  absent: [logs_error, logs_empty, txt_logs_unread_agent]
```

## 5. QA plan

**Unit, on every platform's test run** (`LogsOneStreamTest`, common): the merged
list is ordered and each line keeps its origin; the origin filter shows only
that origin and asks only its route; a silent agent leaves the device's lines
and is said; nothing answering is an error and never an empty list; an origin
that says no keeps its reason, hides nothing of the other's, and is asked again by
the timer only where the answer can change; the level
is a minimum and INFO by default; the requests per refresh, counted against a
fake of both routes, in the usual case and under a DEBUG flood; no request
while the app is in the background past the grace or while a call is live, and
one on Refresh; Download in every mode (no agent, an agent, a silent, old or
refusing agent, not the owner) ends with a file; Share hands over whichever
file was written. A line is listed once and under who wrote it, wherever the node
runs; a line keeps its place in the list when the next read answers; a changed
filter lets go of the lines at once; the device's lines are there while a slow
agent is still asked; a picked service can always be taken off; and the screen
opens afresh, without the last visit's search and filter.

**The composed screen** (`LogsScreenDrawnTest`, desktop): Download is on the
tree for every install and every download state; no `dropdown_logs_source` or
`menu_logs_source_*` tag exists; each row carries its origin; Share follows a
saved download where the app can share, the folder on a desktop. Each of the two
reads has its own state on the tree, the count is "—" until something was read,
and each end of a download has its own tag. A no draws whose lines are not shown
and its reason, and no status.

**Over a real socket** (`LogsDownloadWireTest`, `AnsweredNoWireTest`, desktop): both
routes, the ends of a download, what a line's writer sent with it, and the sentence
each no comes out as.

**The cases of §2.6** run against a real node, and on a device with the AI
assistant, by `testing/realnode/card_cases.py`; what they need beside this card is
in `testing/gate/case_overlays/CSD-029.yaml`.

**iOS** (`ShareFileIosTest`): `canShareFiles()` is true, and the copy handed to
the sheet is written outside Documents.

**Not verified on a device**, by anyone, for this change: the iOS share sheet
on an iPhone and its popover on an iPad; the Android chooser from this repo's
own app; Show in folder on Windows and Linux; the list during a real call.

**Platforms.** All five. Auto-scroll is a list-state animation that behaves
differently per platform and is worth asserting on each: the assertion is that
the last row is visible after a refresh, not that the animation ran.

## 6. Card vs API vs CC — the delta

1. **Placement is right.** Shown on every install; one origin fewer on an
   install with no agent, never a hidden act.
2. **A picker in front of a list is not a pattern to copy** (§1). An agent-only
   CALL takes the `agentOnly` flag (CSD-020 §6.1); an agent-only PART of a
   screen is drawn as what is missing, with the rest still there.
3. **CC: nothing to bind, and the CSD says why.** An operational log is not a
   CEG object. The risk is the opposite of the usual one — not that the screen
   under-claims, but that a person over-reads it. `logs_provenance_note` is
   one sentence of prose that closes that gap: *"These are operating notes,
   not signed records."* Not built.

```yaml csd:code_gaps
- id: ios-saved-copy-not-reachable
  card: 'the result line names a place the person can reach (§2.3)'
  code: 'on an iPhone whose app keeps UIFileSharingEnabled off (CIRISAgent''s), Files does not list the app''s folder, so the line names the app and the file alone and Share (§2.4) is the way out. Saving through the system''s own sheet, where the person picks the folder, would name a place'
  issue: 'CIRISClient#713'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/platform/DebugBundleExport.kt
  open_while: 'if \(!listed\) return'
- id: poll-keeps-answer
  card: 'the 10 s read is an `ask`, and the model''s `ask` drops the old answer first (CSD/5 L3): as modelled the lines go and the blocks are loading on every timed read'
  code: 'load(isAutoRefresh = true) keeps the lines, or the last failure, drawn while the read is out, and the answer replaces them. The code is right for a timed read; the model, as this card writes the read with `ask`, cannot say so; registry draft 8 has `reask` for a read that keeps what it holds, and this card is not rewritten to it yet (CSD5 section 6, as CSD-005, CSD-016 and CSD-020 have it)'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/LogsViewModel.kt
  open_while: 'load\(isAutoRefresh = true\)'
  blocked_on: 'the rewrite of this card to `reask`, which registry draft 8 has for a read that keeps its answer (CSD5 section 4)'
- id: refresh-keeps-lines
  card: 'while a pressed Refresh is out no line is drawn, and after a failed one the error stands alone: the model''s `ask` drops the old answer first, and a failed read holds none (CSD/5 L3)'
  code: 'the lines stay drawn until the new answer lands, and a failed Refresh leaves them under logs_error: they answered the same question, and what was logged before a failure is what a person came for. The blocks themselves say loading, then error. The model cannot say so, as for the timed read; a changed filter does let go of them at the press'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/LogsViewModel.kt
  open_while: 'it\.copy\(isLoading = true, error = null, answered = emptyMap\(\), silent = emptySet\(\), unread = emptySet\(\), origins'
  blocked_on: 'the rewrite of this card to `reask`, which registry draft 8 has for a read that keeps its answer (CSD5 section 4)'
```

## 7. Review — runtime group

Card checked against CIRISAgent `main` and CIRISServer `main`. Tests: `client/shared/src/desktopTest/.../viewmodels/RuntimeGroupReviewTest.kt`.

**Closed**
- *WARN on both hosts.* The agent emits and matches `WARNING`
  (`telemetry_logs_reader.py:168`), the node `WARN` (`telemetry_logs.rs:136`),
  and both match exactly, so a route that may be either host is asked for each
  spelling (`wireLevelsAtOrAbove`).
- *Back arrow*: the screen has none of its own; the shell's leaves it.
- *CRITICAL.* ERROR+ asks the agent for `CRITICAL` too.
- *`has_more`* was always false on the agent; CIRISAgent 3.1.1 counts before it cuts.
- *What a line's writer sent with it* (`context.error_details`, `context.metadata`,
  `correlation_id`) is under the open line; the client used to drop it.

**Still open**
- The app's own log buffer is in the device's file (§2.3) and not in the list.
  Whether the list should carry it as a third origin: Eric decides.

**Stage:** building → building.
