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
from Interact's Local badge, and from the node switcher's add (§2). On a desktop that makes it a surface
before sign-in where a person can say the default node is the wrong one.

## 2. Surface (what)

```yaml csd:surface
surface: null
screen: ServerConnection
flow_only: true
entry: "Login's status chip, drawn on a desktop only (`btn_server_status` -> `onServerSettings`); Interact's Local badge (`onOpenSystem`); the node switcher's add (`onAddNode`). Each sets `Screen.ServerConnection` in CIRISApp.kt. The page of a device too old for the app draws this screen in its own place (`btn_node_too_old_connection`, CSD-080 §2.4)"
exit: "the arrow (`btn_server_back`) and the system's own back alike: Login when there is no session, otherwise homeTarget (Chats under the destinations shell); from the page of a device too old for the app, into the app, or to that page again while such a device is still set"
```

No nav hop: `ServerConnection` is one of the screens the nav tree does not
reach (`flow_only()` in `testing/gate/screen_atlas.py`, derived from
`nav_map`), and no frame is drawn while it shows (`showSidebar` is false for it
in CIRISApp.kt, and `destinationOf` gives it no destination). CSD-080 §2
records why `flow_only:` is a checked key.

**The `exit:`.** Back returns to Login without a session and to `homeTarget`
with one (`serverConnectionBack`, for the arrow and for the system's back) —
never to `Screen.Interact`, the assistant's chat, on an install without an
assistant or before sign-in. The arrow is drawn at every
width: the screen hides it only under `LocalIsCompactWindow`, which nothing in
the client provides, so its default, false, holds (the comment beside it about
a global overlay button is stale). The legacy back map
(`Screen.ServerConnection, Screen.ClaimNode -> Screen.Interact`) still names
Interact; only the shell's arrow uses its value, and no shell is drawn here,
so it never decides this screen's back. ClaimNode is CSD-085's, so that line is
reported, not changed. Opened from the page of a device too old for the app,
both ways back close it and go nowhere else (`turnedAway`): the app opens where
its start stood, or that page is drawn again.

```yaml csd:shows
registry_sha256: 2143184473b97c5f807422276788a54a78a41798e68b720decd4dea968e125da
fields:
  - ceg: "peer_reachability:{network}"
    bind: {network: loopback}
    use: display-only
    type: "enum[CONNECTED_LOCAL,CONNECTED_REMOTE,CONNECTING,DISCONNECTED,ERROR]"
    example: "CONNECTED_LOCAL"
    renders: "a status row with a coloured dot: Connected / Connecting / Disconnected / Couldn't connect; the tag carries the enum name. Any answer is Connected, a read that got none is Couldn't connect, and Disconnected is said only of a node the person stopped here (§2.1)"
    tag: txt_server_status
    assert:
      one_of: {txt_server_status: [CONNECTED_LOCAL, CONNECTED_REMOTE, CONNECTING, DISCONNECTED, ERROR]}
  - ceg: "health:liveness:{version}"
    bind: {version: v1}
    use: display-only
    type: string
    example: "degraded"
    renders: "the node's own status word, ok or degraded (CIRISServer 0.7.5, src/health.rs), as it came: every answer is a 200, and degraded is an answer. Asked every five seconds while the screen is up"
    tag: chip_server_health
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
    renders: "the Local or Remote badge, and which controls are drawn: Restart and Stop for this device's own node, Disconnect for another device's"
    tag: chip_server_place
  - ceg: x_private:recent_connections
    use: display-only
    type: "list[string]"
    example: ["http://192.168.50.8:4243", "http://127.0.0.1:4243"]
    renders: "a list of addresses used before, at most five; the one set now carries a 'Current' chip instead of a connect control. One tag per row (`row_`/`btn_connect_recent_`/`btn_remove_recent_` + the address folded to [a-z0-9_]), so each row is addressable"
    tag: "row_server_recent_${tagSuffix}"
  - ceg: x_private:server_error
    use: display-only
    type: string
    example: "CIRIS doesn't answer at http://192.168.50.8:4243. The app keeps trying."
    renders: "why the last thing here did not go through, in the person's language: nothing answers at the address set (mobile.server_no_answer), until the person closes the line or the node answers; or what a press could not do (mobile.server_not_an_address, device_too_old_for_app, server_not_saved, server_left_running, server_still_running, server_start_failed), until they close it or press again. A line goes too when the next read makes it untrue: that CIRIS still runs, with a silence, which is then said in its place, and that it didn't start again, with an answer"
    tag: txt_server_error
```

**The tags.** The status word (`txt_server_status`), the address
(`txt_server_url`), the error line and each remembered row carry tags; the row
controls are per row and drivable. The node's own word and its assistant's
state are chips of their own (`chip_server_health`, `chip_server_assistant`),
each beside who says it; a flow reads the place from the badge
(`chip_server_place`) or through `txt_server_status` (`_LOCAL` / `_REMOTE`), and
the block's state from `state_server_status`. The outcome line, both close
controls and the Current chip carry tags too.

```yaml csd:states
populated: {tag: state_server_status, renders: "the node answered: Connected, its own word and its assistant's state as they came; the local controls when this device's own node is the one set, the address field, and the remembered addresses. The block's own tag says it by its value, `populated`"}
empty:     {tag: txt_server_no_recent, renders: "'No previous connections on this device.', said, not implied by an absent section, and only of a record that was read. One that could not be read draws a line of its own (txt_server_recent_unread) and neither the address set nor a list"}
loading:   {tag: txt_server_status, renders: "CONNECTING: from the opening of the screen until the first answer, and from a press's move until its own read lands, with a small spinner before the word; nothing covers the page. While a press asks another device what it is, nothing has moved: the word stays that of the device set, and only the spinner turns. The five-second poll draws nothing while it asks"}
error:     {tag: txt_server_error, renders: "the line under the title saying why the last thing here did not go through: no answer at the address set, or what a press could not do, such as connect to a CIRIS too old for the app, or without encryption over the internet. It stays until the person closes it, however often the node is asked; an answer takes the silence's own line away, the next press takes a press's. That CIRIS still runs gives way to the silence's line once nothing answers, and that it didn't start again goes with the next answer"}
```

`error` collapsing into `empty`/`idle` is the failure CSD/3 §2.2 names.
`ConnectionStatus.ERROR` has its own word, apart from
`mobile.server_status_disconnected`: `ServerConnectionStatusTest` pins that the
two words differ, and `ServerConnectionScreenDrawnTest` that a read with no
answer gets the first and only a node the person stopped the second.

### 2.0 One device answers (0.8)

**Everything the app shows and does goes to the device it is connected to.** People, chats, files, groups, invitations,
calls, blocking, the AI assistant and its stop, settings, the sign-in: one address, the one this screen draws, whether it
was set here or on the Devices page (CSD-035). There is no second one behind it.

**Some pages stay with the device in the person's hand.** Its CIRIS answers them to nobody but the app on the same device,
or they need a key plugged in here:

| Page | Why it can't be another device's |
|---|---|
| Trust root (CSD-105) | the device answers it only on itself (CIRISServer `src/trust_root_api.rs`, `require_loopback`) |
| My devices with release, and adding or approving a device (CSD-133, CSD-094, CSD-095) | the list and the approval are answered only on the device itself (`src/auth/bootstrap.rs`, `src/add_device.rs`) |
| Claiming a device, a federation ID, keys on a USB stick (CSD-085, CSD-086, CSD-037) | the device in hand signs, with its own key or the one plugged in |
| Sharing between your devices (CSD-053) | it pairs the device in hand with another of the person's |
| Who may act for you (CSD-055) | decided for 0.8: a right given on the wrong device is hard to see |
| Accord (CSD-067) | the holder's key is plugged in here, and the device answers it only on itself (`src/accord_invoke.rs`) |

While the app is connected to another device, each of them draws two things in place of its content: "This page is about
this device. The app is connected to {name}." (`txt_this_device_only`) and a button back (`btn_this_device_only_back`),
which connects to this device again. **One is excepted: the halt.** Accord stays open with the halt alone and says which
device it goes to (CSD-067 section 2.0). A way to stop is never behind a way back.

In a browser there is no device in hand. The page's address is somebody's server, and the app there has no CIRIS of its
own. These pages say that they need the app on the device itself, and offer nothing.

**Start over and Erase everything** (CSD-039) are offered only while the app is connected to this device.

**What a switch does.** Connect, a remembered address, Disconnect and Set active on the Devices page do the same:

1. Where something would end, the person is asked first, in one question that names what applies (`sheet_connect_leaves`):
   the call this device is in, and what is typed and not sent (a message to a person, a room or the AI assistant, a changed
   message or note, a file picked for one, a message that didn't leave). Where there is nothing of it, nobody is asked.
2. What the first device showed is gone at once: rooms, people, what was typed and not sent, and whatever was on its way.
   It isn't kept hidden: the parts of the app that held it are ended, as on Start over (`AppSession.kt`), so the other
   device can never send or show it. A message that had already left is the first device's to deliver.
3. The app goes on with its session at the new device, if it has one from this run. If not, Login says so and names the
   device: "Sign in to {name}" (CSD-081). It never goes on with another device's session (section 2, "Whose a session is").
   Signing out ends the sessions of this run at every device. Where the app asks for a sign-in again after being away
   (CSD-081, "Require sign-in every time"), going to another device and back is no way round it, and neither is this page:
   its way back leads to Login until somebody has signed in.
   Going back to the app's own CIRIS from another port of this computer begins anew as well.
4. Every page names the device under its bar while it isn't this one (CSD-149 section 2.1).

### 2.1 The screen as a function of its inputs (CSD/5)

**Where the screen begins, and what was read.** The view model is made when the
app starts (CIRISApp.kt, `serverConnectionViewModel`; Login's chip draws its
status too). Then it hands the saved address to the API client for the whole
app, reads the remembered addresses and starts the five-second health read.
Opening the screen begins again: nothing of the last visit is drawn, and the
record and the node are asked anew. Leaving it ends the read. So the read begun
at the app's start runs until the person first leaves this screen, and only
while it is up after that: Login's chip, which draws the same status, then
keeps the last word it had (CSD-081's to answer; reported, not changed). The
model writes the entry as `open`, which asks both. The health answer and its carried value are read in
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
  # A press here (Connect, Disconnect, a remembered address, Restart, Stop) has not ended yet, its own read included
  # (`press`). The screen's own poll does not set it, and waits for it.
  waiting: {type: bool, lives_while: "health = pending"}
  # The person stopped the node this app runs on this device. Nothing is asked until they start it or connect elsewhere.
  stopped: {type: bool, lives_while: "health = idle"}
  # The line saying what the last press here came to is drawn (`outcome`), until it is closed, a read fails or the next press.
  outcome_shown: {type: bool, lives_while: "health != failed"}
  # The last press's own work did not go through: the CIRIS at the address pressed is too old for the app, this device's
  # record was not saved, or the runtime did not stop or start.
  # One flag for all of them, so it can't say that the line on a node still running ends with a silence, and the one on a
  # node not started with an answer (`ServerTrouble.isOver`).
  act_failed: {type: bool}
  # The person closed the line that says why (no answer came, or the press did not go through). It stays closed while the
  # node stays silent, however often it is asked; an answer or a press ends that, and the next failure is said again.
  error_closed: {type: bool, lives_while: "health != ok"}
reads:
  # GET /v1/system/health at the address this device is set to, with no session: the route is unauthenticated
  # (CIRISServer v0.7.5 src/health.rs `folded_health`), and the address may be one the person just typed.
  # The node answers 200 whatever its state; its `status` is `ok` or `degraded`, drawn as it came (Chip `health`).
  # Another code, or an answer that names no `status`, is not the node's: the read has failed.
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
      # The app can end that node: on a computer. Not on a phone, where the node lives in the app's own process.
      ends_node:   {type: bool, facet: data}
      any:         {type: bool, facet: data}
      row_current: {type: bool, facet: data}
    where:
      - "setting.any or not setting.row_current"
      - "setting.runs_node or not setting.ends_node"
writes:
  # `connect` and `recall` first ask the device at that address what it is (GET /v1/federation/conformance, no session, five
  # seconds at most). One that names no `edition` is of the 0.5 line, on which the app doesn't open (CSD-080 section 2.4):
  # nothing is kept, nothing is moved, and the write has failed. Nor where nothing answers at all. An error and a number the app doesn't know refuse
  # nothing. `home` asks nothing: the way back to this device's own node is always open.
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
  # On a phone, in place of Restart and Stop: how CIRIS is closed.
  - {id: closes, primitive: FieldRow, of: setting, present: "local_node and not setting.ends_node"}
  - {id: url, primitive: Field, var: address}
  - {id: recent, primitive: ItemRow, of: setting, per: connection, present: has_rows, was: "row_server_recent_$tagSuffix"}
  - {id: current, primitive: Chip, of: setting, per: connection, present: "has_rows and setting.row_current", was: "chip_server_current.$tagSuffix"}
  - {id: no_recent, primitive: FieldRow, of: setting, present: "setting = ok and not setting.any"}
  - {id: recent_unread, primitive: FieldRow, present: "setting = failed"}
```

```yaml csd:acts
acts:
  - {id: open, present: "health = idle and not stopped", effect: [{ask: setting}, {ask: health}]}
  - {id: poll, present: "health in [ok, failed]", effect: [{ask: health}]}
  - {id: back, effect: [{leave: true}]}
  - id: connect
    present: "address != blank"
    slots: [reason]
    enabled: "not waiting"
    reason: mobile.server_status_connecting
    was: {root: btn_connect, reason: btn_connect__reason}
    effect:
      - {set: {act_failed: false}}
      - {set: {error_closed: false}}
      - {set: {outcome_shown: false}}
      - issue: connect
        on_ok:   [{set: {address: blank}}, {set: {waiting: true}}, {set: {outcome_shown: true}}, {ask: setting}, {ask: health}]
        on_fail: [{set: {act_failed: true}}]
  - id: disconnect
    present: "known and setting.remote"
    slots: [reason]
    enabled: "not waiting"
    reason: mobile.server_status_connecting
    was: {root: btn_disconnect, reason: btn_disconnect__reason}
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
    slots: [reason]
    enabled: "not waiting"
    reason: mobile.server_status_connecting
    was: {root: "btn_connect_recent_$tagSuffix", reason: "btn_connect_recent_${tagSuffix}__reason"}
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
        on_ok:   [{ask: setting}]
        on_fail: [{set: {error_closed: false}}, {set: {act_failed: true}}]
  - id: restart
    present: "local_node and setting.ends_node"
    slots: [reason]
    enabled: "not waiting"
    reason: mobile.server_status_connecting
    was: {root: btn_restart_server, reason: btn_restart_server__reason}
    effect:
      - {set: {act_failed: false}}
      - {set: {error_closed: false}}
      - {set: {outcome_shown: false}}
      - issue: restart
        on_ok:   [{set: {waiting: true}}, {set: {outcome_shown: true}}, {ask: setting}, {ask: health}]
        on_fail: [{set: {act_failed: true}}, {ask: health}]
  - id: stop
    present: "local_node and setting.ends_node and health in [pending, ok]"
    slots: [reason]
    enabled: "not waiting"
    reason: mobile.server_status_connecting
    was: {root: btn_stop_server, reason: btn_stop_server__reason}
    effect:
      - {set: {act_failed: false}}
      - {set: {error_closed: false}}
      - {set: {outcome_shown: false}}
      - issue: stop
        on_ok:   [{set: {stopped: true}}, {set: {outcome_shown: true}}, {drop: [health]}]
        on_fail: [{set: {act_failed: true}}, {ask: health}]
  - {id: outcome_close, present: "outcome_shown and (health = ok or stopped)", effect: [{set: {outcome_shown: false}}]}
  - {id: error_close, present: error_drawn, effect: [{set: {error_closed: true}}, {set: {act_failed: false}}]}
```

**One press at a time.** While a press is out every other is held, with the word
for what is out: `mobile.server_status_connecting`, or
`mobile.server_status_stopping` while a Stop is (the model has no state for a
write on its way, so it names the first alone). A press asks the node once, and
the five-second round goes on when the press has ended.

**Which address.** The one the app asks: the drawn address, the badge and the
status word follow a move made elsewhere (the node switcher, the endpoint
probe). A press that moves it saves it first, and one that couldn't be saved
moves nothing. The health read carries no session. Disconnect goes to this device's own node; on the web, where the
app runs none, to the address the page came from.

**Whose a session is.** Every request with an `Authorization` header carries the session that the addressed device
itself issued; a request to any other address carries none. Many routes name their device themselves, whatever address the
app asks, so it is decided in the one place every request passes last (`api/SessionRetry.kt`), against the address the
request really goes to: scheme, host and port, and this device under its loopback names as one. Who issued a session is
written down where its answer is read, by the address that answered (`auth/SessionOrigins.kt`), and is kept beside it over
a restart. One nobody wrote down goes nowhere: a session kept by a version before 0.8 is not used, and Login says why it
asks once more (CSD-081 section 4.2). A redirect is not followed. The token that keeps somebody signed in goes to this
device alone. `EveryCallsSessionTest` calls every function of the client with the addresses of two devices;
`SessionGoesToItsDeviceTest` holds the same on every platform, the browser's too, where the first device is the page's own
address.

**The first device is not a link's to name.** A phone and a computer start with their own node, or with the address whoever
starts the program gives it (`CIRIS_NODE_URL`). In a browser it is the device that served the page. `?api=<address>` in the
page's address names another for whoever builds and tests the app, and counts only on a page this computer itself served
(`localhost`, `127.0.0.1`, `[::1]`) and for an address the app may connect to; anywhere else it is left alone and said once
in the log, by kind (`platform/PageDevice.kt`, `PageDeviceTest`). That Home Assistant signs the person in is
known by the ingress path it opens the page under; `?ha=1`, `?addon=1` and `?ingress=1` say it on such a page of this
computer alone, and where somebody came from says nothing (`openedByHomeAssistant`). A link that opens the Android app (`ciris://oauth`) brings a sign-in's
code or its error, and the iPhone app takes none (`EntryPointsTest`). A device code does name an address: it is asked only
at the person's press, without a session, and has to answer with the key that is in the code (CSD-085).

**Unencrypted only at home (CIRISClient#746).** `http://` sends everything readable for whoever is on the way, the
sign-in first. At home a device is reached by its number, without a certificate. So `http://` goes to this device and to
addresses at home, and `https://` goes anywhere. The rule is one function over the text of an address, with a table as its
test (`platform/PlainHttp.kt` `mayConnect`, `PlainHttpTest`): `localhost`, loopback, the private and the link-local ranges
of IPv4 and IPv6, `100.64.0.0/10`, names that end in `.local`, `.home.arpa`, `.internal` or `.lan`, and names without a dot,
which can't be told apart from a neighbour's by their text. `fritz.box` is refused: `.box` is an ending on the public
internet. A number is read as the address it is, with one part or four; what programs read differently (a leading zero,
hexadecimal, a backslash, a dot that is another sign) is refused. An address that is typed without `https://` is `http://`.

It is asked before the first request, the question whether a device is too old included, wherever the app takes on an
address: typed and remembered here, a device code (CSD-085, CSD-035), a switch to a device on the list (CSD-035), and the
address kept here, at the next start. The API client refuses the move once more. Refused, nothing moves and nothing is
kept; the line gives both ways out, `https://` and the device's number at home. A kept address that is refused stays kept:
the app starts on this device's own node, says it once in place of the app, on the page of CSD-080 §2.4 with its button to
this screen, and here at every visit until it is moved elsewhere. *Not covered:* the address a host starts the app with
(`CIRIS_NODE_URL`, the page a browser loaded), which is not the person's to type.

**A device whose CIRIS is too old for the app.** The app doesn't open on a node
of the 0.5 line (CSD-080 §2.4), and the address kept here is the one the next
start asks. So Connect and a remembered address first ask the device there what
it is, by its own answer and never by a version (`ServerConnectionViewModel.tooOld`).
A too old one is neither moved to nor kept: the address set, its status and the
list stay, what was typed stays in its field, and the line says that the CIRIS
at that address is too old and is to be updated there. One where nothing
answers isn't moved to either, and the line says that everything stays as it was:
the app would stand there with nothing to show and nobody to sign in to. Disconnect asks nothing. An address an earlier version kept can still be
such a device's; the next start then draws the page of CSD-080 §2.4, whose
button opens this screen.

**What Stop stops.** The node this app started, and nothing else. One that something
else started is left running, and the line says that; so does one that still
answers after the stop. "Stopped" is said once nothing answers at the address
any more. A stopped node stays stopped: neither the poll nor the app's own
watcher starts it again (`BackendHold.stop`), on this visit or a later one,
until the person presses Restart here or Try again on Login's banner.
Connecting elsewhere doesn't start it either, and another device's node is
watched as ever meanwhile.

**On a phone neither is offered (0.8).** The node and the AI assistant run in the app's own process, and nothing the app
can call ends both and lets them start again: the node's own stop route (`:4243`, CIRISServer `src/local_shutdown.rs`) ends
the node alone, the assistant's `main()` goes on, and nothing could start the node before the app is closed; the
assistant's route is at `:8080`, where the app sends nothing. A button that says afterwards that it couldn't is worse than
none. In their place the page says how CIRIS is closed (`txt_server_closes`). Read in CIRISAgent's apps at v3.1.2-stable,
which are what people install, and not tried on a phone. On Android (`apps/android`, `NodeLifecycle.kt`): 30 s after the
person leaves, the node sleeps; the service stays on purpose and its notification says "CIRIS is asleep"; swiping the app
away does not end it (no `onTaskRemoved`), only Android's own limit for such a service does. So the sentence names the
phone's own way, Apps, CIRIS, Force stop, in the words Android's settings have in each language (AOSP; there are none in
Hausa and Yoruba, which describe it). On an iPhone (`apps/ios`): swiping the app away ends it. This repository's
`client/androidApp` and `client/iosApp` are its own hosts and do otherwise. *Asked of CIRISAgent (CIRISClient#714):* one stop at the node's address that ends both,
and a `main()` that can be called again.

**Where the code differs.** The model can't say that a timed read keeps its last
answer (`poll-keeps-answer`).

```yaml csd:code_gaps
- id: poll-keeps-answer
  card: 'the five-second read is an `ask`, and the model''s `ask` drops the old answer first (CSD/5 L3): as modelled the status block is loading for every quiet read'
  code: 'the round asks every POLL_INTERVAL_MS (5 s) and keeps the old word until the next answer or failure lands; nothing says a read is out. The code is right for a timed read; the model, as this card writes the read with `ask`, cannot say so; registry draft 8 has `reask` for a read that keeps what it holds, and this card is not rewritten to it yet (CSD5 §6, item 1, the reading CSD-005 carries)'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ServerConnectionViewModel.kt
  open_while: 'while \(watched\) \{\s*\n\s*readNode\(\)\s*\n\s*pace\.pause\(roundMs\)'
```

## 3. Contracts (who)

Read from source (CIRISServer v0.7.5, CIRISAgent 3.0.13, this tree); none of
these rows was observed on a node for the CSD/5 pass.

| value | endpoint | owner | state |
|---|---|---|---|
| is it answering, and what is it | `GET /v1/system/health`, unauthenticated: 200 whatever the node's state, `status` `ok` or `degraded`, `degraded_mode`, `warnings`, and `cognitive_state` when an assistant is folded in and answers | CIRISServer (`src/health.rs`: `folded_health`, `fold_brain_degradation`, `for_caller`) / CIRISAgent (`routes/system/health.py`, folded in) | **called** — `CIRISApiClient.getNodeHealth` from `ServerConnectionViewModel.readNode`: every five seconds from the app's start until the screen is first left, then while it is up, and once after each press. No session goes with it. After a stop, `answersAt` asks the same route whether anything still answers. Up to 0.7.5 a pair whose assistant is well answers `degraded` (below) |
| is it a device the app opens on | `GET /v1/federation/conformance`, unauthenticated; every node since 0.6 names `edition` in it | CIRISServer (`src/conformance.rs`) | **called** — `CIRISApiClient.getNodeCapabilities` from `ServerConnectionViewModel.tooOld`, once per press on Connect or on a remembered address, before anything is kept or moved. An answer without `edition` is a node of the 0.5 line (`NodeRoutes.servesOldEdition`) and is refused; an error, no JSON and no answer within five seconds are not. What a 0.5 node answers was read from one (`ciris-server` 0.5.255, `NodeTooOldWireTest`) |
| node-only liveness | `GET :4243/health` | CIRISServer (`src/health.rs`, `plain_health`) | not called by this screen; the endpoint probe asks it (`platform/BackendEndpoint.kt`, `NODE_ONLY_ENDPOINT`) |
| is a node's read API up | `GET /v1/identity` — unauthenticated | CIRISServer `src/compose.rs:2582`; CIRISAgent `routes/node_identity.py:52` proxies the folded node's, so the client has one address | not called by this screen; **live** elsewhere — `CIRISApiClient.isLocalNodeUp` (from `NodeSwitcherViewModel`), and the desktop runtime's probes (`PythonRuntime.desktop.kt`, which asks `/v1/identity`, then `/v1/system/health`) |
| attach this install to a Portal-registered record | `POST /v1/setup/connect-node` · `GET /v1/setup/connect-node/status` · `POST /v1/setup/reset-device-auth` | CIRISServer `src/auth/device_auth.rs:371-377` | **not this card's, and no screen calls them today.** Their client methods, `CIRISApiClient.connectToNode`, `pollNodeAuthStatus` and `resetDeviceAuthOnServer`, have no caller; the setup card that named them (CSD-082) was folded into CSD-083 on 2026-12-10. What they return — the template, adapters and stewardship tier an organisation approved — configures the agent at completion; they do not change which node this client talks to |
| restart / stop the node this app runs | platform runtime control, not HTTP (`PythonRuntime.shutdown`, `startServer`) | CIRISClient (`PythonRuntime.*`) | live on desktop. Not offered on Android and iOS, where `shutdown` does not end the node (§2). The web build runs none (`PythonRuntimeProtocol.runsNode`) and draws neither control |
| what a remote node's setup state is | `GET /v1/setup/status`, `GET /v1/setup/owned-nodes` | CIRISServer (`src/auth/bootstrap.rs:1865`, `loopback_reads`) | **wrong-host by construction** — both are loopback-only and 403 off-host (`docs/FSD-remote-first-run-claim.md` §3.1, measured on 0.5.190; still loopback-only in v0.7.5's source). This client cannot ask a remote node whether it is set up or whether it has an owner |
| remembered addresses, and the address set | local storage (`SecureStorage`: `recent_server_connections`, `current_server_url`) | CIRISClient | live; the remembered addresses are read when the app starts and at every opening of the screen, the saved address once, when the app starts |

**One base, the node (CIRISServer#1041; server 0.7.4).** An address typed or remembered on the AI
assistant's port (`:8080`) is taken as that assistant's node on the same host, `:4243`
(`platform/NodeRoutes.kt`); the app sends nothing to `:8080`, and the node forwards the assistant's
routes. The `:8080` example above is what a person may type, not where the app connects: the
screen draws and remembers the node's address, the one it asks.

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
| `getNodeCapabilities` | `GET /v1/federation/conformance` | CIRISServer | called — `viewmodels/ServerConnectionViewModel.kt:400` |
| `answersAt`, `getNodeHealth` | `GET /v1/system/health` | ?, CIRISServer | called — `viewmodels/ServerConnectionViewModel.kt:333, viewmodels/ServerConnectionViewModel.kt:503` |

**Why CSD-080 and this card stay two cards.** Both ask whether a backend
answers. Startup asks the runtime it just launched, once, on a cold start, and
has no input; this screen asks the address the person chose, every five
seconds, and exists to change that choice. A merged card would put an address
field on the boot screen or a boot phase on the connection dialog. The overlap
is the probe, not the act. This screen calls `/v1/system/health`, and
`/v1/federation/conformance` before it moves to another device; it does not ask
`/v1/setup/status`, which the table above says no client can ask of a remote node.

## 4. Flow (how)

Open it from Login's status chip (a desktop) or from Interact's Local badge.

```yaml
expect:
  state: populated
  visible: [input_server_url, btn_server_back]
```

`btn_connect` is drawn once an address is typed, so this step does not expect
it.

Connect to an address nothing is listening on:

```yaml
expect:
  state: error
  visible: [txt_server_error]
  absent: [txt_server_no_recent]
```

The status word is `ERROR`, and the line stays until the person closes it or the
node answers.

Connect to a live node, then leave:

```yaml
expect:
  state: populated
  matches: {"txt_server_status": "^CONNECTED_(LOCAL|REMOTE)$"}
```

Any node that answers will do: one that says `degraded`, or whose assistant is
shutting down, is connected too.

All three steps can be driven: `input_server_url` declares its sink
(`rememberTextInputDriver`) and the status and error tags exist.

## 5. QA plan

**Platforms.** Every build draws it. Desktop, Android and iOS run a node in the
app; the web build has no local runtime (`PythonRuntime.wasmJs.kt`), and no
local controls are drawn there (`setting.runs_node` false).

**Observed on a node, and read from source.** Nothing on this card was
observed on a node for the CSD/5 pass. The health answer's shape and the fold
are read in CIRISServer v0.7.5 (`src/health.rs`: `folded_health`,
`fold_brain_degradation`, `for_caller`, `plain_health`) and CIRISAgent 3.0.13
(`routes/system/health.py` `get_system_health`; `routes/system/helpers.py`
`determine_overall_status`). The screen's behaviour is read in
`ServerConnectionScreen.kt`, `ServerConnectionViewModel.kt`,
`CIRISApiClient.getNodeHealth`, `platform/NodeRoutes.kt`,
`PythonRuntime.wasmJs.kt` and CIRISApp.kt. Every `csd:code_gaps` entry is a
reading of that source.

**What makes it drivable.** (1) `input_server_url` declares its input sink
(`rememberTextInputDriver`, the same driver `CirisTextField` uses);
`btn_server_back` takes a press from a test and is drawn at every width. (2) Tags for
the status word, the address, the error line, the remembered rows and the empty
list. (3) Per-row tags on the remembered list. (4) ERROR has its own word.
(5) The node's own word and its assistant's state are chips.
`ServerConnectionScreenDrawnTest` draws the whole page over real sockets and
presses it. Open: the card-vs-CC delta in §3 — a URL and a dot where the spec
wants the node's identity — is unchanged.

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
   one?** Today the session stays on the API client: nothing is sent to the new
   address, and it is sent again if the person comes back. Decides: the client
   lead.
3. **A reason for Connect while the field is blank.** The bundle has no
   sentence that says to type an address first, so the card draws Connect only
   once one is typed. A new key, through the translate lane, would let Connect
   stay drawn and say why. Decides: the client lead.
