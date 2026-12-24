# CSD-084 — Server connection (which node this client is talking to)

**CSD**: CSD-084 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, B10 · **Reads against**: `FSD/ONE_CLIENT_N_NODES.md`
**Flow**: unwritten — the steps in §4 can be driven by tag, within the limits §5 names

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**One client, N nodes: this screen is where a person says which one, and it must
never let "I cannot reach it" look like "I am still trying".** Serves
**CC 3.2** — a node is an owned key with one responsible party, so "which node"
is a question about *whose* substrate is answering, not a preference. It is
reached from Login's status chip on a desktop (CSD-081, `btn_server_status`),
from Interact's Local badge and the node detail's `btn_fg_detail_open_system`,
and from the node switcher's add (§2). On a desktop that makes it a surface
before sign-in where a person can say the default node is the wrong one.

The screen does not keep the promise in bold yet. A read that gets no answer is
drawn "Disconnected", the word for a node the person left, and an answer whose
status is not `ok` is drawn "Connecting...", the word for a read still out
(§2.1, `failed-read-says-disconnected`, `answer-drawn-as-trying`).

## 2. Surface (what)

```yaml csd:surface
surface: null
screen: ServerConnection
flow_only: true
entry: "Login's status chip, drawn on a desktop only (`btn_server_status` -> `onServerSettings`); Interact's Local badge and the node detail's `btn_fg_detail_open_system` (`onOpenSystem`); the node switcher's add (`onAddNode`). Each sets `Screen.ServerConnection` in CIRISApp.kt"
exit: "the arrow (`btn_server_back`): Login when there is no session, otherwise homeTarget (Chats under the destinations shell). Android's system back goes to homeTarget either way (`system-back-ignores-session`)"
```

No nav hop: `ServerConnection` is one of the screens the nav tree does not
reach (`flow_only()` in `testing/gate/screen_atlas.py`, derived from
`nav_map`), and no frame is drawn while it shows (`showSidebar` is false for it
in CIRISApp.kt, and `destinationOf` gives it no destination). CSD-080 §2
records why `flow_only:` is a checked key.

**The `exit:`.** The arrow returns to Login without a session and to
`homeTarget` with one — never to `Screen.Interact`, the assistant's chat, on an
install without an assistant or before sign-in. The arrow is drawn at every
width: the screen hides it only under `LocalIsCompactWindow`, which nothing in
the client provides, so its default, false, holds (the comment beside it about
a global overlay button is stale). The legacy back map
(`Screen.ServerConnection, Screen.ClaimNode -> Screen.Interact`) still names
Interact; only the shell's arrow uses its value, and no shell is drawn here,
so it never decides this screen's back. ClaimNode is CSD-085's, so that line is
reported, not changed.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "peer_reachability:{network}"
    bind: {network: loopback}
    use: display-only
    type: "enum[CONNECTED_LOCAL,CONNECTED_REMOTE,CONNECTING,DISCONNECTED,ERROR]"
    example: "CONNECTED_LOCAL"
    renders: "a status row with a coloured dot: Connected / Connecting / Disconnected / Couldn't connect; the tag carries the enum name. Today a read that got no answer sets DISCONNECTED, the same word as a stopped node, and an answer whose status is not ok sets CONNECTING (§2.1)"
    tag: txt_server_status
    assert:
      one_of: {txt_server_status: [CONNECTED_LOCAL, CONNECTED_REMOTE, CONNECTING, DISCONNECTED, ERROR]}
  - ceg: "health:liveness:{version}"
    bind: {version: v1}
    use: display-only
    type: string
    example: "degraded"
    renders: "the node's own status word, ok or degraded (CIRISServer 0.7.5, src/health.rs): every answer is a 200, and degraded is an answer. Asked every five seconds while the screen is up (startPolling/stopPolling). The code reads the word to pick its own and never draws it"
    tag: "proposed:chip_server_health"
  - ceg: x_private:server_url
    use: emit
    type: string
    example: "http://192.168.50.8:8080"
    renders: "the address field — 'Connect to a node running somewhere else.', and its label 'Node address'"
    tag: input_server_url
  - ceg: x_private:is_local_server
    use: display-only
    type: bool
    example: true
    renders: "the Local or Remote badge, and which controls act: Restart and Stop for this device's own node (today drawn greyed for another device's, local-controls-when-remote), Disconnect for another device's"
    tag: "proposed:chip_server_place"
  - ceg: x_private:recent_connections
    use: display-only
    type: "list[string]"
    example: ["http://192.168.50.8:8080", "http://127.0.0.1:8080"]
    renders: "a list of addresses used before, at most five; the one set now carries a 'Current' chip instead of a connect control. One tag per row (`row_`/`btn_connect_recent_`/`btn_remove_recent_` + the address folded to [a-z0-9_]), so each row is addressable"
    tag: "row_server_recent_${tagSuffix}"
  - ceg: x_private:server_error
    use: display-only
    type: string
    example: "Could not verify connection to server"
    renders: "why the last thing done here did not go through, in English the view model writes (Could not verify connection to server; Restart failed: and the exception; Server is shutting down), until a poll round that reads the node as connected, or gets no answer, clears it"
    tag: txt_server_error
```

**The tags.** The status word (`txt_server_status`), the address
(`txt_server_url`), the error line and each remembered row carry tags; the row
controls are per row and drivable (`testableClickable`). The node's own status
word is not drawn at all (the code reads it to choose its enum word), and the
badge carries no tag, so both stay `proposed:`; a flow reads the place through
`txt_server_status` (`_LOCAL` / `_REMOTE`). The outcome line, both close
controls and the Current chip carry tags too; the badge does not (`lines-untagged`).

```yaml csd:states
populated: {tag: "proposed:row_server_recent", renders: "the status row, the local controls when this device's own node is the one set, the address field, and the remembered addresses"}
empty:     {tag: txt_server_no_recent, renders: "'No previous connections on this device.', said, not implied by an absent section. Today it is also what a record that could not be read draws (recent-read-failure-drawn-empty)"}
loading:   {tag: txt_server_status, renders: "CONNECTING: the status word changes at a press, and a spinner covers the screen until the press's own read lands; the five-second poll draws nothing while it asks"}
error:     {tag: txt_server_error, renders: "the line under the title saying why the last thing done here did not go through. Today it is drawn after a press and for an assistant that is shutting down, and a poll round that reads the node as connected, or gets no answer, clears it within five seconds; a poll that gets no answer draws Disconnected and no line (failed-read-says-disconnected)"}
```

`error` collapsing into `empty`/`idle` is the failure CSD/3 §2.2 names.
`ConnectionStatus.ERROR` has its own word, apart from
`mobile.server_status_disconnected`, and `ServerConnectionStatusTest` pins that
the two words differ. It does not pin which status a failed read gets, and
today that is DISCONNECTED: the collapse §2.2 names happens on this screen's
own poll (`failed-read-says-disconnected`).

### 2.1 The screen as a function of its inputs (CSD/5)

**Where the screen begins, and what was read.** The view model is made when the
app starts (CIRISApp.kt, `serverConnectionViewModel`; Login's chip draws its
status too). Its `init` reads this device's record (the remembered addresses
and the saved address, which it hands to the API client for the whole app) and
starts the five-second health read. Leaving the screen stops that read and
entering starts it again; the record is not read again
(`setting-read-once-at-start`). So the read begun at the app's start runs
until the person first leaves this screen, and only while it is up after that:
Login's chip, which draws the same status, then keeps the last word it had
(CSD-081's to answer; reported, not changed). The model writes the entry as
`open`, which asks both. The health answer and its carried value are read in
CIRISServer v0.7.5 (`src/health.rs`: `folded_health`,
`fold_brain_degradation`) and CIRISAgent 3.0.13 (`routes/system/health.py`,
`routes/system/helpers.py`); none of it was observed on a node (§5). Every write is this device's own
(`via: local`): it changes which address the app asks, this device's list, or
the node process this app runs, and signs no row.

```yaml csd:inputs
context: []
local:
  # The node address the person types. Blank or filled.
  address: {type: text}
  # A read the person started here (Connect, Disconnect, a remembered address, Restart) has not answered yet (`isLoading`).
  # The screen's own poll does not set it.
  waiting: {type: bool, lives_while: "health = pending"}
  # The person stopped the node this app runs on this device. Nothing is asked until they start it or connect elsewhere.
  stopped: {type: bool, lives_while: "health = idle"}
  # The line saying what the last press here came to is drawn (`statusMessage`), until it is closed, a read fails or the next press.
  outcome_shown: {type: bool, lives_while: "health != failed"}
  # The last press's own work did not go through: this device's record was not saved, or the runtime did not stop or start.
  act_failed: {type: bool}
  # The person closed the line that says why (no answer came, or the press did not go through). The next failure draws it again.
  error_closed: {type: bool, lives_while: "health = failed or act_failed"}
reads:
  # GET /v1/system/health at the address this device is set to, with no session: the route is unauthenticated
  # (CIRISServer v0.7.5 src/health.rs `folded_health`), and the address may be one the person just typed.
  # The node answers 200 whatever its state; its `status` is `ok` or `degraded`, drawn as it came (Chip `health`).
  health:
    via: {verb: GET, path: /v1/system/health}
    of: []
    carries:
      # The answer names the AI assistant's state (`cognitive_state`); only a node with an assistant folded in adds it.
      assistant: {type: bool, facet: data}
  # This device's own record, read from the app and from no route: whether the address set is another device's
  # (`remote`), whether this app runs a node here (`runs_node`), and the remembered addresses.
  setting:
    via: local
    of: []
    carries:
      remote:      {type: bool, facet: data}
      runs_node:   {type: bool, facet: data}
      any:         {type: bool, facet: data}
      row_current: {type: bool, facet: data}
    where:
      - "setting.any or not setting.row_current"
writes:
  connect: {via: local, sends: [address], row: null, confirm: false}
  recall:  {via: local, sends: [], row: null, confirm: false}
  home:    {via: local, sends: [], row: null, confirm: false}
  forget:  {via: local, sends: [], row: null, confirm: false}
  restart: {via: local, sends: [], row: null, confirm: false}
  stop:    {via: local, sends: [], row: null, confirm: false}
defs:
  known:       "setting = ok"
  local_node:  "setting = ok and setting.runs_node and not setting.remote"
  has_rows:    "setting = ok and setting.any"
  error_drawn: "(health = failed or act_failed) and not error_closed"
```

```yaml csd:view
flow: server
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ServerConnectionScreen.kt
instances:
  - id: status
    primitive: StateBlock
    of: health
    states:
      idle:      "health = idle"
      loading:   "health = pending"
      error:     "health = failed"
      populated: "health = ok"
    was: txt_server_status
  # The node's own status word, ok or degraded, as it came.
  - {id: health, primitive: Chip, of: health, present: "health = ok"}
  # The AI assistant's state as the answer names it (WORK, SETUP, SHUTDOWN and the rest).
  - {id: assistant, primitive: Chip, of: health, present: "health = ok and health.assistant"}
  # Why the last thing did not go through: no answer came, or the press's own work failed.
  - {id: error, primitive: FieldRow, present: error_drawn}
  - {id: outcome, primitive: FieldRow, present: "outcome_shown and (health = ok or stopped)"}
  - {id: url, primitive: FieldRow, of: setting, present: known}
  - {id: place, primitive: Chip, of: setting, present: known}
  - {id: url, primitive: Field, var: address}
  - {id: recent, primitive: ItemRow, of: setting, per: connection, present: has_rows, was: "row_server_recent_$tagSuffix"}
  - {id: current, primitive: Chip, of: setting, per: connection, present: "has_rows and setting.row_current", was: "chip_server_current.$tagSuffix"}
  - {id: no_recent, primitive: FieldRow, of: setting, present: "setting = ok and not setting.any"}
```

```yaml csd:acts
acts:
  - {id: open, present: "health = idle and not stopped", effect: [{ask: setting}, {ask: health}]}
  - {id: poll, present: "health in [ok, failed]", effect: [{ask: health}]}
  - {id: back, effect: [{leave: true}]}
  - id: connect
    present: "address != blank"
    enabled: "not waiting"
    reason: mobile.server_status_connecting
    was: btn_connect
    effect:
      - {set: {act_failed: false}}
      - {set: {error_closed: false}}
      - {set: {outcome_shown: false}}
      - issue: connect
        on_ok:   [{set: {address: blank}}, {set: {waiting: true}}, {set: {outcome_shown: true}}, {ask: setting}, {ask: health}]
        on_fail: [{set: {act_failed: true}}]
  - id: disconnect
    present: "known and setting.remote"
    enabled: "not waiting"
    reason: mobile.server_status_connecting
    was: btn_disconnect
    effect:
      - {set: {act_failed: false}}
      - {set: {error_closed: false}}
      - {set: {outcome_shown: false}}
      - issue: home
        on_ok:   [{set: {waiting: true}}, {set: {outcome_shown: true}}, {ask: setting}, {ask: health}]
        on_fail: [{set: {act_failed: true}}]
  - id: connect_recent
    per: connection
    present: "has_rows and not setting.row_current"
    enabled: "not waiting"
    reason: mobile.server_status_connecting
    was: "btn_connect_recent_$tagSuffix"
    effect:
      - {set: {act_failed: false}}
      - {set: {error_closed: false}}
      - {set: {outcome_shown: false}}
      - issue: recall
        on_ok:   [{set: {waiting: true}}, {set: {outcome_shown: true}}, {ask: setting}, {ask: health}]
        on_fail: [{set: {act_failed: true}}]
  - id: remove_recent
    per: connection
    present: has_rows
    was: "btn_remove_recent_$tagSuffix"
    effect:
      - issue: forget
        on_ok: [{ask: setting}]
  - id: restart
    present: local_node
    enabled: "not waiting"
    reason: mobile.server_status_connecting
    was: btn_restart_server
    effect:
      - {set: {act_failed: false}}
      - {set: {error_closed: false}}
      - {set: {outcome_shown: false}}
      - issue: restart
        on_ok:   [{set: {waiting: true}}, {set: {outcome_shown: true}}, {ask: setting}, {ask: health}]
        on_fail: [{set: {act_failed: true}}, {ask: health}]
  - id: stop
    present: "local_node and health in [pending, ok]"
    enabled: "not waiting"
    reason: mobile.server_status_connecting
    was: btn_stop_server
    effect:
      - {set: {act_failed: false}}
      - {set: {error_closed: false}}
      - {set: {outcome_shown: false}}
      - issue: stop
        on_ok:   [{set: {stopped: true}}, {set: {outcome_shown: true}}, {drop: [health]}]
        on_fail: [{set: {act_failed: true}}, {ask: health}]
  - {id: outcome_close, present: "outcome_shown and (health = ok or stopped)", effect: [{set: {outcome_shown: false}}]}
  - {id: error_close, present: error_drawn, effect: [{set: {error_closed: true}}]}
```

**Where the code differs.** Each entry below is a reading of the client's
source today. In short: the code draws a failed read as "Disconnected" and some
answers as "Connecting..." or "Couldn't connect"; it never draws the node's own
word; its five-second poll runs under a press and after a Stop; its error line
lasts one poll round and its outcome line outlives a failure; Connect, Restart
and Stop are drawn greyed with no reason where the card draws them absent or
says why; the web build draws local controls that do nothing; the address it
draws can be the typed one, or an old one after a switch made elsewhere; its
lines are English written in code; and its health read carries the session.
Since 2026-12-21 that session is the node's that issued it: a move the person
makes by hand keeps it with that node, so a typed address is not handed it.

**What Stop stops.** The node this app started, and nothing else. One that something
else started is left running, and the line says that. A stopped node stays stopped:
neither the poll nor the app's own watcher starts it again.

```yaml csd:code_gaps
- id: failed-read-says-disconnected
  card: 'a read that got no answer is the error state: the status word is mobile.server_status_error (Couldn''t connect) and a line says the node did not answer, until the person closes it or a read answers'
  code: 'checkConnectionStatus sets DISCONNECTED (Disconnected, the word for a deliberate disconnect) when the read fails and clears the error line, so a node that stopped answering reads as one the person left. ERROR is set only after a press or for an assistant that is shutting down. ServerConnectionStatusTest pins that the two words differ, not which one a failed read gets'
  issue: 'CIRISClient#714'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ServerConnectionViewModel.kt
  open_while: 'ConnectionStatus\.DISCONNECTED\s*\n\s*_errorMessage\.value = null'
- id: answer-drawn-as-trying
  card: 'any answer is the populated state, and the node''s own status word is drawn as it came (chip_server_health: ok or degraded on CIRISServer 0.7.5)'
  code: 'an answer whose status is not ok and that names no live assistant state (WORK, SETUP, WAKEUP, PLAY, SOLITUDE, DREAM) sets CONNECTING, drawn Connecting..., the word for a read that has not answered: a node that answers degraded reads as still being tried for as long as it answers. The node''s word is read and never drawn'
  issue: 'CIRISClient#714'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ServerConnectionViewModel.kt
  open_while: 'else -> \{\s*\n\s*_connectionStatus\.value = ConnectionStatus\.CONNECTING'
- id: assistant-stopping-drawn-as-failure
  card: 'an answer whose assistant state is SHUTDOWN is an answer: populated, with the assistant''s state drawn as it came (chip_server_assistant)'
  code: 'cognitive_state SHUTDOWN sets ERROR (Couldn''t connect) and the English line Server is shutting down, which draws an answer as a failure and names the node for the assistant'
  issue: 'CIRISClient#714'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ServerConnectionViewModel.kt
  open_while: 'cogState == "SHUTDOWN" -> \{\s*\n\s*_connectionStatus\.value = ConnectionStatus\.ERROR'
- id: poll-keeps-answer
  card: 'the five-second read is an `ask`, and the model''s `ask` drops the old answer first (CSD/5 L3): as modelled the status block is loading for every quiet read'
  code: 'startPolling asks every POLL_INTERVAL_MS (5 s) and keeps the old word until the next answer or failure lands; nothing says a read is out. The code is right for a timed read; the model cannot say so (CSD5 §6, item 1, the reading CSD-005 carries)'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ServerConnectionViewModel.kt
  open_while: 'pace\.pause\(POLL_INTERVAL_MS\)'
- id: status-before-an-answer
  card: 'before the first read of a visit answers, the status block is idle or loading: nothing is said of a node that has not answered'
  code: 'the view model starts at DISCONNECTED (Disconnected) before anything is asked, and a later visit draws the last word of the earlier one until its first read lands'
  issue: 'CIRISClient#714'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ServerConnectionViewModel.kt
  open_while: 'MutableStateFlow\(ConnectionStatus\.DISCONNECTED\)'
- id: poll-runs-under-a-press
  card: 'while a press waits for its read (Connect, Disconnect, a remembered address, Restart) that read is the only one out'
  code: 'the poll keeps its five-second round during the press: a round inside a Restart''s two-second wait between stop and start draws Disconnected under the spinner, and a round can land between a press and its own read'
  issue: 'CIRISClient#714'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ServerConnectionViewModel.kt
  open_while: 'while \(isActive\) \{\s*\n\s*checkConnectionStatus\(\)'
- id: error-line-lasts-one-round
  card: 'the line saying why a press did not go through stays until the person closes it or presses again (act_failed, error_closed)'
  code: 'a poll round that reads the node as connected sets errorMessage to null, and a round that gets no answer does too (failed-read-says-disconnected), so Restart failed, Stop failed and Could not verify connection to server are drawn until the next round, five seconds at most'
  issue: 'CIRISClient#714'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ServerConnectionViewModel.kt
  open_while: 'ConnectionStatus\.CONNECTED_REMOTE\s*\n\s*\}\s*\n\s*_errorMessage\.value = null'
- id: outcome-outlives-failure
  card: 'the outcome line says what the last press came to; it goes at the next press, when a read fails, or when the person closes it'
  code: 'statusMessage is cleared only by its close (clearStatus): Connected to an address stays beside a node that stopped answering, and a failed Restart leaves Restarting server... under its own error line'
  issue: 'CIRISClient#714'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ServerConnectionViewModel.kt
  open_until: '_statusMessage\.value = null[\s\S]*_statusMessage\.value = null'
- id: connect-drawn-while-blank
  card: 'Connect is drawn once an address is typed, and is disabled with mobile.server_status_connecting while a press waits'
  code: 'btn_connect is drawn at all times and greyed while the field is blank, with nothing that says why (CSD/5 L5); the bundle holds no sentence that says to type an address first (§5, open question 3)'
  issue: 'CIRISClient#714'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ServerConnectionScreen.kt
  open_while: 'enabled = !isLoading && urlInput\.isNotBlank\(\)'
- id: recent-acts-not-held
  card: 'a remembered address''s connect is disabled, with mobile.server_status_connecting, while a press waits'
  code: 'btn_connect_recent_<address> is never disabled, and the spinner''s overlay is a Box with a background and no pointer handler, so a second connect can start while the first is out; the first to end lifts the overlay while the other still waits'
  issue: 'CIRISClient#714'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ServerConnectionScreen.kt
  open_while: 'testableClickable\("btn_connect_recent_\$tagSuffix"\) \{'
- id: held-acts-draw-no-reason
  card: 'while a press waits, Connect, Disconnect, Restart and Stop stay drawn, disabled, and say why (mobile.server_status_connecting)'
  code: 'they are greyed under a spinner with no words (CSD/5 L5); the status word above may say Connecting..., but the poll can change it while the press waits (poll-runs-under-a-press)'
  issue: 'CIRISClient#714'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ServerConnectionScreen.kt
  open_until: 'mobile\.server_status_connecting'
- id: local-controls-when-remote
  card: 'Restart and Stop are drawn only while this device''s own node is the one set (local_node); another device''s address draws neither'
  code: 'the local controls are drawn whenever the view model holds a runtime, and both buttons are greyed with no reason while the address is another device''s (enabled = !isLoading && isLocalServer)'
  issue: 'CIRISClient#714'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ServerConnectionScreen.kt
  open_while: 'enabled = !isLoading && isLocalServer'
- id: stop-drawn-when-silent
  card: 'Stop is drawn while this device''s node is being read or has answered; with no answer, or after a stop, it is not drawn and Restart is the act offered'
  code: 'Stop stays drawn and greyed with no reason while the word is DISCONNECTED, which is also the word for a read that failed and for the time before the first answer'
  issue: 'CIRISClient#714'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ServerConnectionScreen.kt
  open_while: 'connectionStatus != ConnectionStatus\.DISCONNECTED'
- id: local-controls-on-web
  card: 'Restart and Stop are drawn only where this app runs a node on this device (setting.runs_node: desktop, Android, iOS)'
  code: 'isDesktop is pythonRuntime != null and CIRISApp always passes a runtime, so the web build draws the local controls too. Its runtime''s shutdown and startServer do nothing (PythonRuntime.wasmJs.kt), so on a localhost address Stop says Server stopped and Restart says it restarted, and Restart then sets the address to that runtime''s empty serverUrl'
  issue: 'CIRISClient#714'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ServerConnectionViewModel.kt
  open_while: 'MutableStateFlow\(pythonRuntime != null\)'
- id: stop-keeps-polling
  card: 'after Stop nothing is asked until the person presses Restart or connects elsewhere (stopped; health dropped)'
  code: 'stopLocalServer does not stop the poll: within five seconds its round asks the stopped address again and draws what it gets, while Server stopped stays drawn'
  issue: 'CIRISClient#714'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ServerConnectionViewModel.kt
  open_until: 'fun stopLocalServer\(\)[\s\S]*?stopPolling\(\)[\s\S]*?fun removeRecentConnection'
- id: recent-read-failure-drawn-empty
  card: 'this device''s record is an app read: one that could not be read draws neither the address set nor No previous connections on this device'
  code: 'loadRecentConnections logs a failed storage read and returns, so the list stays empty and the screen says No previous connections on this device'
  issue: 'CIRISClient#714'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ServerConnectionViewModel.kt
  open_while: 'logError\("loadRecentConnections", "Failed to load: \$\{e\.message\}"\)\s*\n\s*\}'
- id: drawn-address-is-typed
  card: 'the address drawn (txt_server_url) is the one this device asks, the node''s (§3, One base, the node)'
  code: 'connectToUrl draws the address as typed and normalised (http://host:8080) while apiClient asks NodeRoutes.baseFor of it (http://host:4243); the remembered list keeps the typed form too'
  issue: 'CIRISClient#714'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ServerConnectionViewModel.kt
  open_while: '_currentUrl\.value = normalizedUrl'
- id: address-not-followed
  card: 'the address drawn, the place chip and the status word are about the one node this device asks now'
  code: '_currentUrl and isLocalServer change only through this view model (its start, its connects, Restart). A switch in the node switcher (NodeSwitcherViewModel.switchTo) or by the endpoint probe (platform/BackendEndpoint.kt) moves apiClient.baseUrl without it, and the poll then draws the new node''s word beside the old address'
  issue: 'CIRISClient#714'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ServerConnectionViewModel.kt
  open_until: '_currentUrl\.value = apiClient\.baseUrl'
- id: setting-read-once-at-start
  card: 'opening the screen reads this device''s record again (open asks setting)'
  code: 'the record is read once, by the view model''s init when the app starts (CIRISApp makes the view model for Login''s chip too); entering the screen only starts the poll again'
  issue: 'CIRISClient#701'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ServerConnectionScreen.kt
  open_while: 'LaunchedEffect\(Unit\) \{\s*\n\s*viewModel\.startPolling\(\)\s*\n\s*\}'
- id: system-back-ignores-session
  card: 'leaving goes to Login without a session and home with one, from the arrow and from the system back alike (exit:)'
  code: 'the arrow does (onBack in the Screen.ServerConnection branch), but Android''s system back takes the shared handler''s last branch, placedBackTarget(...) ?: homeTarget(), and this screen has no surface, so it goes home with or without a session'
  issue: 'CIRISClient#714'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_until: 'Screen\.ServerConnection\b[^\n]*->[^\n]*Screen\.Login'
- id: lines-not-localized
  card: 'every line the screen draws is a bundle string, in the person''s language'
  code: 'the outcome and error lines are English sentences written in the view model (Connected to and the address, Server stopped, Restarting server..., Server restarted successfully, Could not verify connection to server, Connection failed: and the exception, Server is shutting down)'
  issue: 'CIRISClient#714'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ServerConnectionViewModel.kt
  open_while: '_statusMessage\.value = "Server stopped"'
- id: lines-untagged
  card: 'the outcome line is txt_server_outcome with its close btn_server_outcome_close, the error line''s close is btn_server_error_close, the Local or Remote badge is chip_server_place and a remembered address''s Current is chip_server_current.<connection>'
  code: 'the Local or Remote badge registers no tag; the others do'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ServerConnectionScreen.kt
  open_until: 'chip_server_place'
- id: health-sends-session
  card: 'the health read carries no session: the route is unauthenticated, and the address may be one the person has just typed'
  code: 'getSystemStatus sends authHeader(), the session''s bearer token, on every health read. It goes only to the node that issued it: Connect and the node switcher call CIRISApiClient.keepSessionWithCurrentNode before they move the base, and authHeader withholds a session pinned to another node (SessionStaysWithItsNodeTest). Before 2026-12-21 the first read after Connect sent the old node''s session to the typed address'
  issue: 'CIRISClient#714'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'client\.get\("\$baseUrl/v1/system/health"\) \{\s*\n\s*authHeader\(\)\?\.let \{ header\("Authorization", it\) \}'
- id: stop-says-stopped-for-a-server-left-running
  card: 'Server stopped is said only when the node this app started has stopped. A node something else started is left running, and the line says so'
  code: 'PythonRuntime.shutdown returns without stopping a node this app did not start and tells the caller nothing, and stopLocalServer says Server stopped after it all the same (desktop)'
  issue: 'CIRISClient#714'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ServerConnectionViewModel.kt
  open_while: 'pythonRuntime\.shutdown\(\)\s*_connectionStatus\.value = ConnectionStatus\.DISCONNECTED\s*_statusMessage\.value = "Server stopped"'
- id: stop-does-not-hold-the-watcher
  card: 'after Stop nothing starts the node until the person presses Restart or connects elsewhere (`stopped`)'
  code: 'Stop holds nothing back (BackendHold), as Restart does. By the source the desktop''s watcher finds the address refused a few seconds later and starts the node again'
  issue: 'CIRISClient#714'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ServerConnectionViewModel.kt
  open_until: 'fun stopLocalServer\(\)[\s\S]*?BackendHold\.hold\(\)[\s\S]*?fun removeRecentConnection'
```

## 3. Contracts (who)

Read from source (CIRISServer v0.7.5, CIRISAgent 3.0.13, this tree); none of
these rows was observed on a node for the CSD/5 pass.

| value | endpoint | owner | state |
|---|---|---|---|
| is it answering, and what is it | `GET /v1/system/health`, unauthenticated: 200 whatever the node's state, `status` `ok` or `degraded`, `degraded_mode`, `warnings`, and `cognitive_state` when an assistant is folded in and answers | CIRISServer (`src/health.rs`: `folded_health`, `fold_brain_degradation`, `for_caller`) / CIRISAgent (`routes/system/health.py`, folded in) | **called** — `CIRISApiClient.getSystemStatus` from `ServerConnectionViewModel.checkConnectionStatus`: every five seconds from the app's start until the screen is first left, then while it is up, and once after each press. It sends the session's bearer token, to the node that issued it only (`health-sends-session`). Up to 0.7.5 a pair whose assistant is well answers `degraded` (below) |
| node-only liveness | `GET :4243/health` | CIRISServer (`src/health.rs`, `plain_health`) | not called by this screen; the endpoint probe asks it (`platform/BackendEndpoint.kt`, `NODE_ONLY_ENDPOINT`) |
| is a node's read API up | `GET /v1/identity` — unauthenticated | CIRISServer `src/compose.rs:2582`; CIRISAgent `routes/node_identity.py:52` proxies the folded node's, so the client has one address | not called by this screen; **live** elsewhere — `CIRISApiClient.isLocalNodeUp` (from `NodeSwitcherViewModel`), and the desktop runtime's probes (`PythonRuntime.desktop.kt`, which asks `/v1/identity`, then `/v1/system/health`) |
| attach this install to a Portal-registered record | `POST /v1/setup/connect-node` · `GET /v1/setup/connect-node/status` · `POST /v1/setup/reset-device-auth` | CIRISServer `src/auth/device_auth.rs:371-377` | **not this card's, and no screen calls them today.** Their client methods, `CIRISApiClient.connectToNode`, `pollNodeAuthStatus` and `resetDeviceAuthOnServer`, have no caller; the setup card that named them (CSD-082) was folded into CSD-083 on 2026-12-10. What they return — the template, adapters and stewardship tier an organisation approved — configures the agent at completion; they do not change which node this client talks to |
| restart / stop the node this app runs | platform runtime control, not HTTP (`PythonRuntime.shutdown`, `startServer`) | CIRISClient (`PythonRuntime.*`) | live on desktop, Android and iOS. On the web build `shutdown` and `startServer` do nothing (`PythonRuntime.wasmJs.kt`) and the controls are drawn anyway (`local-controls-on-web`) |
| what a remote node's setup state is | `GET /v1/setup/status`, `GET /v1/setup/owned-nodes` | CIRISServer (`src/auth/bootstrap.rs:1865`, `loopback_reads`) | **wrong-host by construction** — both are loopback-only and 403 off-host (`docs/FSD-remote-first-run-claim.md` §3.1, measured on 0.5.190; still loopback-only in v0.7.5's source). This client cannot ask a remote node whether it is set up or whether it has an owner |
| remembered addresses, and the address set | local storage (`SecureStorage`: `recent_server_connections`, `current_server_url`) | CIRISClient | live; read once when the app starts (`setting-read-once-at-start`) |

**One base, the node (CIRISServer#1041; server 0.7.4).** An address typed or remembered on the AI
assistant's port (`:8080`) is taken as that assistant's node on the same host, `:4243`
(`platform/NodeRoutes.kt`); the app sends nothing to `:8080`, and the node forwards the assistant's
routes. The `:8080` examples above are what a person may type, not where the app connects. The
screen still draws the typed form (`drawn-address-is-typed`).

**A pair with a well assistant answered `degraded` up to 0.7.5 (CIRISServer#1057; read in source,
not run).** From 0.7.6 `ok` and `healthy` both count as well (`src/health.rs:584-589` at 0.7.8).
Before, `fold_brain_degradation` marked the pair degraded whenever the assistant's `status` was
present and was not `ok` (`brain_status_bad`). CIRISAgent 3.0.13 says `healthy` for a well
assistant (`determine_overall_status` in `routes/system/helpers.py`: `initializing`, `critical`,
`healthy` or `degraded`, never `ok`), and the fold's tests at 0.7.5 feed an assistant that says
`ok` (`tests/folded_health.rs`). So a node up to 0.7.5 with a well assistant folded in should
answer `status: degraded` and `degraded_mode: true`, and the node's word this card draws says
degraded for a well pair. The card draws the word as it comes and does not read it again for the
node.

**The card-vs-CC delta.** The Locked Spec has no "server connection" concept:
which node is answering is a property of the attachment, and
`FSD/ONE_CLIENT_N_NODES.md` §1 is explicit that capability is one bit today
(`ClientMode`) and that `NodeProfile` carries no role, version or capability
set. This screen shows a URL and a dot where the spec wants the node's identity
— its key, its owner, its version, what it can serve. Until then it is a
transport dialog wearing a node's name.

### 3.1 Every route this screen calls (generated)

<!-- generated: python3 packaging/check_csd_routes.py --print CSD-084 (screen ServerConnection; heuristic) -->
| value | endpoint | owner | state |
|---|---|---|---|
| `getSystemStatus` | `GET /v1/system/health` | CIRISAgent (front door) | called — `viewmodels/ServerConnectionViewModel.kt:157` |

**Why CSD-080 and this card stay two cards.** Both ask whether a backend
answers. Startup asks the runtime it just launched, once, on a cold start, and
has no input; this screen asks the address the person chose, every five
seconds, and exists to change that choice. A merged card would put an address
field on the boot screen or a boot phase on the connection dialog. The overlap
is the probe, not the act. This screen calls `/v1/system/health` and nothing
else; it does not ask `/v1/setup/status`, which the table above says no client
can ask of a remote node.

## 4. Flow (how)

Open it from Login's status chip (a desktop) or from Interact's Local badge.

```yaml
expect:
  state: populated
  visible: [input_server_url, btn_server_back]
```

`btn_connect` is drawn greyed while the field is blank today; the card draws it
once an address is typed (`connect-drawn-while-blank`), so this step does not
expect it.

Connect to an address nothing is listening on:

```yaml
expect:
  state: error
  visible: [txt_server_error]
  absent: [txt_server_no_recent]
```

Read it within five seconds of the press: the next poll round clears the line
(`error-line-lasts-one-round`), and the status word is `DISCONNECTED`, not
`ERROR` (`failed-read-says-disconnected`).

Connect to a live node, then leave:

```yaml
expect:
  state: populated
  matches: {"txt_server_status": "^CONNECTED_(LOCAL|REMOTE)$"}
```

A node that answers `degraded` with no live assistant state reads `CONNECTING`
here today (`answer-drawn-as-trying`), so the live node of this step is a bare
node that answers `ok` or a pair whose assistant is in a live state.

All three steps can be driven: `input_server_url` declares its sink
(`rememberTextInputDriver`) and the status and error tags exist.

## 5. QA plan

**Platforms.** Every build draws it. Desktop, Android and iOS run a node in the
app; the web build has no local runtime (`PythonRuntime.wasmJs.kt`:
`shutdown` and `startServer` do nothing), and the card draws no local controls
there (`setting.runs_node` false). Today the web build draws them anyway
(`local-controls-on-web`).

**Observed on a node, and read from source.** Nothing on this card was
observed on a node for the CSD/5 pass. The health answer's shape and the fold
are read in CIRISServer v0.7.5 (`src/health.rs`: `folded_health`,
`fold_brain_degradation`, `for_caller`, `plain_health`) and CIRISAgent 3.0.13
(`routes/system/health.py` `get_system_health`; `routes/system/helpers.py`
`determine_overall_status`). The screen's behaviour is read in
`ServerConnectionScreen.kt`, `ServerConnectionViewModel.kt`,
`CIRISApiClient.getSystemStatus`, `platform/NodeRoutes.kt`,
`PythonRuntime.wasmJs.kt` and CIRISApp.kt. Every `csd:code_gaps` entry is a
reading of that source.

**What makes it drivable.** (1) `input_server_url` declares its input sink
(`rememberTextInputDriver`, the same driver `CirisTextField` uses);
`btn_server_back` is `testableClickable` and drawn at every width. (2) Tags for
the status word, the address, the error line, the remembered rows and the empty
list. (3) Per-row tags on the remembered list. (4) ERROR has its own word. Open:
the node's status word and the assistant's state are not drawn (§2.1); the
badge carries no tag (`lines-untagged`); and the card-vs-CC delta in §3 — a URL and a dot where the
spec wants the node's identity — is unchanged.

**Open questions.** Each stays open until the one named answers it.

1. **Is this screen's Stop the act CSD-145 confirms?** Stop here ends the node
   process this app runs (`PythonRuntime.shutdown`, no route, no row) in one
   press; Restart brings it back. CSD-145's stop everything is a stop
   drawn on the shell's bar (`reach: landing`), so L6 confirms it (registry
   draft 7). If the two are one act, this one is a stop too, and reached by
   navigating to this screen (`reach: navigated`) it takes one press; if not,
   the card should say why one press is enough here. Decides: the owner, with
   CIRISConstitution for the registry.
2. **Should connecting to another node end the session made with the old
   one?** Today the session stays on the API client, kept with the node that
   issued it: nothing is sent to the new address, and it is sent again if the
   person comes back (since 2026-12-21; before, it went to the new address
   with the first read, `health-sends-session`). Decides: the client lead.
3. **A reason for Connect while the field is blank.** The bundle has no
   sentence that says to type an address first, so the card draws Connect only
   once one is typed. A new key, through the translate lane, would let Connect
   stay drawn and say why. Decides: the client lead.
