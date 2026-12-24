# CSD-150 — Direct connections (setup's last question, and the switch on This device)

**CSD**: CSD-150 · **Standard**: CSD/5 (`FSD/CSD5.md`) · **Origin**: CIRISClient#369; the owner's rulings of 2026-12-14 and 2026-12-23 (§2.0)
**Reads with**: CSD-149 (the shell: This device is its page, More › this device, §2.2), CSD-134 (calls: what a direct connection carries, and the relay), CSD-023 (this device's other settings and their refusals), CSD-031 (Transport: how this device is reachable), CSD-083 and CSD-147 (setup: the question comes after Apply, before the app opens)
**Placed**: the switch on This device (More › this device), under its rows and above the app's version (CSD-149 §2.2, §2.11); the question at the end of setup, after CSD-147's page and before the app opens. **No screen of its own.**
**Flow**: none yet (§5).

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can let their own router pass connections through to this device, so calls
and files need no relay, and knows before they press what that opens, to whom, and what
it does not change. It is theirs to allow, and nothing chooses for them.**

Serves **Autonomy** (opening the home network is the person's choice, off until they
make it) and **Transparency** (what it opens stands above the switch at all times, and
what the router did is said as the node says it).

**Falsifiable:** on a node that does not serve the setting, or for anyone but the
device's owner, This device draws no switch and no sentence about routers; on a fresh
install the switch reads off until the owner allows it; setup asks once, after Apply, only
when the node says to, with neither answer chosen or recommended, and finishes whether or
not the node answers; no other screen names it; and the switch never reads on unless the
node's last answer said so.

## 2. Surface (what)

It is drawn on the shell's page (CSD-149) and at the end of the wizard, so it has no
surface of its own.

```yaml csd:surface
surface: null
screen: MorePage
flow_only: true
entry: "More › this device, for the switch; the end of setup (CSD-147), for the question"
exit: "none of its own on This device; an answer, or Open, opens the app at the end of setup"
```

### 2.0 The rulings

| When | What the owner ruled |
|---|---|
| 2026-12-14 | A setting, off by default, on This device, with one sentence saying what it opens and who can then reach the device. **Never a question in setup.** |
| 2026-12-23 | Replaces the last sentence: "It IS a setup question on desktop installs"; "we can not go popping holes in routers without consent". One question at the end of setup on a desktop, "Allow" or "Not now", nothing chosen beforehand. A desktop already set up is not asked ("No, no need, we have very few installs"): it has the switch, like Android. On an iPhone nothing is drawn. |

The second ruling was given in the server's session and relayed to this repo by the
coordinator; CIRISClient#369 does not carry it yet.

**The node says where.** Whether to ask (`ask`: nobody has answered yet, and it is neither
a server install nor a phone), whether the device has the setting at all (`offered`: not
on an iPhone) and what holds (`enabled`: the stored answer, and without one on for a
server install only) are the node's, since 0.7.7 (`src/self_network.rs:38-71`). The app
does not decide any of them by platform, with one exception: on an older node, which says
none, an iPhone draws nothing. On an older node the question is never put.

### 2.1 The question

* **When.** After Apply has ended with an owner session, because only then can the node say
  whether to ask and take the answer. The wizard's four steps and Review say nothing of it.
* **What.** The title "Let other devices connect to this one directly?", the same words as
  above the switch, and "Not now" and "Allow", drawn alike. Neither is recommended.
* **Both answers are stored**, "Not now" as off, so the node does not say to ask again.
* **It never holds setup.** The node has 6 s to say whether to ask; without an answer the
  app opens, and the owner has the switch. A stored answer opens the app. One that was
  refused or got no answer says so, and "Open" goes on; so does one that takes over 5 s.
* **Only this device's own node is asked.** For a node on another machine the question is
  never put.

### 2.2 The switch

* **What it opens, and to whom, is always above the switch**, before the first press and
  after it. No sheet stands in front: the setting widens no row (§2.3), and turning it
  off again is the same press.
* **The switch is the node's answer.** It moves when the answer to the press does. While
  the press is out it is disabled and "Saving..." says why. A refusal leaves it where it
  was, with the reason; no answer reads the setting again and says it is not known.
* **"Takes effect the next time CIRIS starts."** is drawn only while the node answers
  `applies: next_boot`, which it does when the setting and the running mesh differ. The
  router's word is then still about the setting before the change, so it is not drawn.
* **What the router did** is one sentence, or none:

| `running.status` | Drawn |
|---|---|
| `mapped` | Your router opened the port. |
| `pending`, `renewing` | Asking your router… |
| `no_gateway` | Your router didn't answer. Some routers don't offer this, or have it switched off. |
| `failed` | Your router refused. |
| `cgnat` | Your router isn't connected to the internet directly: another router or your internet provider sits in between, so this can't work here. |
| `remove_failed` | Your router didn't close the port, so it may stay open for up to two hours, or until the router restarts. |
| `off`, `removed`, a word not listed here, or no running mesh | nothing |

* **No address, no port and no count is ever drawn.** The node sends counts; the client
  reads the word only. One yes covers every port the node asks for, though the words say
  "a port".
* **Drawn only for this device.** When the app is on another node, that node's router is
  not this device's, so nothing is read and nothing is drawn (§6.2, 3).
* **Nothing is drawn until the first answer**, and nothing when there is none: before an
  answer it is not known that this node serves the setting (§6.2, 1).

The page reads when it opens, after a press that got no answer, and, while the router is
being asked, 15 s after the last answer. In no other state does it ask again by itself.

### 2.3 The question and the switch as a function of their inputs (CSD/5)

One answer decides both, so they are one model: the question is present while the node says
to ask, the switch whenever the setting is offered. Which page draws which is §2.1 and §2.2.

```yaml csd:inputs
# A device whose node does not serve the setting, or whose reader is not its owner, draws nothing here on purpose; the
# rest of This device is CSD-149's.
terminal: "setting = failed or (setting = ok and setting.kind != served)"
terminal_why: "CSD-150 section 1: on a node that does not serve the setting, or for anyone but the owner, This device draws no switch and no sentence about routers"
local:
  # What the last press left when it was not saved. It goes with the next press.
  write_result: {type: enum, values: [none, refused, not_known], keyed_on: reason_id}
reads:
  # GET /v1/self/network/port-mapping (CIRISServer 0.7.6 src/self_network.rs `read`), at this device's own node.
  #   served: 200 {setting, asked, applies, running}, to the owner.
  #   refused: 401 / 403 / 503 auth.owner_gate.* (src/contacts_chat.rs `require_owner`): not the owner, no session, or
  #     the node could not tell. Nothing is drawn for any of them.
  #   not_served: a bare 404, from a node older than 0.6.14.
  #   not_offered: 200 with `offered: false` (an iPhone, since 0.7.7), or on an iPhone a 200 without the member.
  setting:
    via: {verb: GET, path: /v1/self/network/port-mapping}
    of: []
    carries:
      kind: {type: enum, values: [served, refused, not_served, not_offered], keyed_on: reason_id, served_by: node@1}
      # What holds: `enabled` (0.7.7), else `setting`, where false and null (never asked) are both off.
      stored: {type: bool}
      # `applies: next_boot`: the running mesh does not follow the setting yet (`applies()`).
      next_boot: {type: bool}
      # `ask` (0.7.7): put the question now. Absent on an older node, which reads as no. Never with the setting on.
      ask: {type: bool, facet: data}
      # `running.status` (`status_of()`), by the sentence it draws. `none`: off, removed, no running mesh, or a word this
      # client does not know. `asking`: pending or renewing.
      router: {type: enum, values: [none, opened, asking, no_answer, refused, shared_address, still_open], keyed_on: status}
    where:
      - "setting.kind = served or (not setting.ask and not setting.stored and not setting.next_boot and setting.router = none)"
      - "not setting.ask or (not setting.stored and not setting.next_boot and setting.router = none)"
      # The mesh asks a router only while mapping is on in it: with the setting in force and off, it is off, removed, or
      # a removal that failed; with it on, never those.
      - "setting.next_boot or setting.stored or setting.router in [none, still_open]"
      - "setting.next_boot or not setting.stored or setting.router != still_open"
      # Waiting for the next start, the running mesh is the other way round.
      - "not setting.next_boot or not setting.stored or setting.router in [none, still_open]"
      - "not setting.next_boot or setting.stored or setting.router != still_open"
writes:
  # PUT /v1/self/network/port-mapping {"enabled": true|false} (src/self_network.rs `set` -> graph_config::set_config):
  # one config:{key} row (`transport.port_mapping`, ConfigScope::Local) at `self`, signed by the node on the owner's
  # session. The first is an attest; CC's cell (config:{scope} attest) confirms it only if it widens, and a row at self
  # entered at self does not. A later one replaces the node's own row on the key, a supersede, whose cell confirms only
  # a change of scope; the gate reads a supersede by its boolean (CSD5.md section 4, a known over-confirmation), so both
  # presses are written as the attest they are the first time.
  #   ok: 200, the same body as the read. refused: 401/403/503 auth.owner_gate.*, 403 delegation_denied (a delegate may
  #   not write config), 400 config.bad_request, 503 config.write_failed. No answer: the setting is read again.
  turn_on:
    via: {verb: PUT, path: /v1/self/network/port-mapping}
    sends: []
    row: {family: "config:{scope}", verb: attest, scope: self}
    entered_at: self
    confirm: false
    in_flight: true
    observed_by: setting
  turn_off:
    via: {verb: PUT, path: /v1/self/network/port-mapping}
    sends: []
    row: {family: "config:{scope}", verb: attest, scope: self}
    entered_at: self
    confirm: false
    in_flight: true
    observed_by: setting
defs:
  served: "setting = ok and setting.kind = served"
  asks: "setting = ok and setting.ask"
  saving: "turn_on = pending or turn_off = pending"
```

```yaml csd:view
flow: direct_connect
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/shell/DirectConnect.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/setup/RouterStep.kt
instances:
  # The question's page, setup's last. Its Next is "Open", drawn when an answer was not stored or takes long.
  - {id: question, primitive: StepFlow, per: step, slots: [next], present: asks, was: step_direct_connect_question}
  # What it opens and who can then reach the device: above the switch, whenever the switch is drawn.
  - {id: what, primitive: FieldRow, present: served}
  - {id: saving, primitive: FieldRow, present: "served and saving"}
  - {id: not_saved, primitive: FieldRow, present: "served and write_result = refused"}
  - {id: not_known, primitive: FieldRow, present: "served and write_result = not_known"}
  - {id: next_start, primitive: FieldRow, of: setting, present: "served and setting.next_boot"}
  # One sentence for what the router did (the table of section 2).
  - {id: router, primitive: FieldRow, of: setting, present: "served and not setting.next_boot and setting.router != none"}
```

```yaml csd:acts
acts:
  # This device asks when it opens. Not a control.
  - {id: load, present: "setting = idle", effect: [{ask: setting}]}
  # And 15 s after the last answer, only while the router is being asked about a setting in force. Not a control.
  - {id: poll, present: "served and not setting.next_boot and setting.router = asking and not saving", effect: [{ask: setting}]}
  # The question's two answers, both stored. The app then opens (CSD-147's `review_open`, which is that card's).
  - id: allow
    present: asks
    enabled: "not saving"
    reason: mobile.settings_saving
    effect:
      - issue: turn_on
        on_ok: [{set: {write_result: none}}, {ask: setting}]
        on_refused: [{set: {write_result: refused}}]
        on_fail: [{set: {write_result: not_known}}, {ask: setting}]
  - id: not_now
    present: asks
    enabled: "not saving"
    reason: mobile.settings_saving
    effect:
      - issue: turn_off
        on_ok: [{set: {write_result: none}}, {ask: setting}]
        on_refused: [{set: {write_result: refused}}]
        on_fail: [{set: {write_result: not_known}}, {ask: setting}]
  # One switch: it is `turn_on` while the node says off, and `turn_off` while it says on. The answer to the press is the
  # read's own body, so the client draws it and asks nothing more; the model writes that as the ask.
  - id: turn_on
    present: "served and not setting.stored"
    enabled: "not saving"
    reason: mobile.settings_saving
    effect:
      - issue: turn_on
        on_ok: [{set: {write_result: none}}, {ask: setting}]
        on_refused: [{set: {write_result: refused}}]
        on_fail: [{set: {write_result: not_known}}, {ask: setting}]
  - id: turn_off
    present: "served and setting.stored"
    enabled: "not saving"
    reason: mobile.settings_saving
    effect:
      - issue: turn_off
        on_ok: [{set: {write_result: none}}, {ask: setting}]
        on_refused: [{set: {write_result: refused}}]
        on_fail: [{set: {write_result: not_known}}, {ask: setting}]
```

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: config:{scope}
    use: display-only
    type: bool
    example: "true"
    renders: "the stored setting (`transport.port_mapping`), which the node writes and the client never does: the switch, 'Let other devices connect to this one directly', with what it opens and who can then reach the device above it at all times"
    tag: "btn_direct_connect_turn_on"
  - ceg: x_private:port_mapping_applies
    use: display-only
    type: "enum[now,next_boot]"
    example: "next_boot"
    renders: "'Takes effect the next time CIRIS starts.' for next_boot; nothing for now"
    tag: "txt_direct_connect_next_start"
  - ceg: x_private:port_mapping_status
    use: display-only
    type: "enum[off,pending,mapped,renewing,failed,no_gateway,cgnat,removed,remove_failed]"
    example: "mapped"
    renders: "one sentence for what the router did (the table of section 2), or nothing. Never an address, a port or a count"
    tag: "txt_direct_connect_router"
```

```yaml csd:states
populated: {tag: "txt_direct_connect_what", renders: "the node answered the owner: what it opens, the switch as the node says it, and what the router did"}
empty:     {tag: "txt_direct_connect_what", renders: "never asked (`setting: null`) is off: the same section with the switch off and no sentence about the router. A server install is on without an answer (`enabled`, since 0.7.7) and is drawn as populated"}
loading:   {tag: "txt_direct_connect_what", renders: "before the first answer: nothing is drawn"}
error:     {tag: "txt_direct_connect_what", renders: "no route, not the owner, or no answer: nothing is drawn, and nothing says the router is closed"}
```

### 2.4 What the model leaves out

* A later quiet read that gets no answer keeps what is drawn (gap `poll-keeps-answer`,
  as every timed read here); one that says there is no such route, or that the reader is
  not the owner, takes the section away.
* No binding to CIRISConstitution's model (AGENTS.md): CIRISConstitution's model holds no state for a router mapping: the
  row is an ordinary `config:{scope}` value of this device.

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| the setting, whether it is in force, and the router's word | `GET /v1/self/network/port-mapping` → `{setting: bool\|null, asked, applies: now\|next_boot, running: {enabled, status, …counts}\|null}` | CIRISServer (`src/self_network.rs`), owner only | served since 0.6.14. Read from source at 0.7.6 |
| whether to ask, what holds, whether it is offered | `ask`, `enabled`, `offered` on the same answer | CIRISServer | served since 0.7.7. Read from source at 0.7.7 |
| turn it on or off | `PUT /v1/self/network/port-mapping {enabled}` → the same body | CIRISServer, owner only; a delegate may not write config | served since 0.6.14. Read from source at 0.7.6 |

The refusals are drawn with this device's settings' sentences (`config.*`, CSD-023). The
owner gate's own ids (`auth.owner_gate.*`) carry sentences about contacts and chat, so
each is read as the `config.*` id of the same name.

**What the node does with a yes.** At its next start, and since 0.7.7 at once, the
mesh asks the router by PCP, then NAT-PMP, then UPnP, for its own connections and
never for the node's HTTP API.

### 3.1 What each platform needs

| Platform | What asking the router needs | Where it stands |
|---|---|---|
| Desktop | nothing the app adds. macOS 15 and later asks about the local network by itself after a yes, and the app says nothing more | not run |
| Android | nothing to add. The permission and the multicast lock for local discovery exist already, held by the app's `PythonRuntimeService` while the backend runs; the router's UPnP answers are sent to this device alone | read from source |
| iPhone and iPad | not offered (§2.0), so nothing is asked of the router and this card needs no permission there | read from source: the router's UPnP search is multicast, which iOS allows only with an entitlement Apple grants |

## 4. Flow (how)

0. A desktop's first run: Apply ends, the node says to ask, and the person answers "Allow"
   or "Not now". The app opens.
1. More › this device: the page asks this device's node for the setting.
2. The owner reads what it opens and to whom, and turns the switch on. The node stores
   it and answers; the switch reads on, with "Takes effect the next time CIRIS starts."
3. CIRIS starts again. The page says what the router did. (From 0.7.7 a change holds at once.)
4. Turning it off is the same press, and takes effect the same way.

## 5. QA plan

| Case | Expectation |
|---|---|
| a node without the route (404), a reader who is not the owner (403), no answer | nothing drawn |
| `setting: null` | off, or on where the node says `enabled: true` (a server install, since 0.7.7) |
| each `running.status`, an unknown word, no `running` | the sentence of §2's table, or none |
| `applies: next_boot` | the next-start line, and no router sentence |
| a refused press | the switch as it was, and the reason |
| a press with no answer | the setting read again, and "may not have been made" |
| `offered: false`; `offered` absent on an iPhone | nothing drawn |
| `ask` true at the end of setup | the question; either answer is stored once and the app opens; it is not put again |
| `ask` false or absent, no route, not the owner, a silent node | setup goes on; a silent node holds it 6 s at most |
| an answer refused, unanswered or slow in setup | it says so, and Open goes on |
| the wizard's steps before Apply, and every other screen | no mention |

`DirectConnectTest` and `RouterStepTest` (desktopTest) hold these against the node's own
bodies and the real wizard. **Nothing
here has been observed on a node or with a router**; every claim about the server is read
from source.

## 6. Delta: card vs code vs registry

### 6.1 What the code does today

`ui/shell/DirectConnect.kt` draws the switch, placed by `DestinationPage` on More › this
device; `ui/screens/setup/RouterStep.kt` draws the question, put by `SetupWizard` once Apply
has ended.

```yaml csd:code_gaps
- id: poll-keeps-answer
  card: 'the 15 s read is an `ask`, and the model''s `ask` drops the old answer first (CSD/5 L3): as modelled the section goes on every timed read'
  code: 'the timed read keeps the section drawn while it is out, and one with no answer changes nothing. The code is right for a timed read; the model cannot say so (CSD5 section 6, as CSD-005 and CSD-094 have it)'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/shell/DirectConnect.kt
  open_while: 'pace\.pause\(DirectConnect\.ASK_AGAIN_MS\)'
- id: this-device-second-door
  card: 'the row for this device under Me, My devices, opens the same page (CSD-149 section 2.2)'
  code: 'This device is reached from More only, so the switch has one door'
  issue: 'CIRISClient#713'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/MyDevicesScreen.kt
  open_until: 'MorePage\("device"\)'
```

### 6.2 Open

1. **A first read with no answer draws nothing**, so an owner whose node is slow sees no
   switch until the page is opened again. The other way, a line with Try again, would
   speak of a setting this node may not have. **Decides: the client lead.**
2. **The words in 28 languages.** English is the client lead's; the rest are translated by
   the pipeline.
3. **Another node of the same owner.** The switch could be drawn for it where a page shows
   that node, named for that device. This device's page shows no other node, so it is not
   built. **Decides: the client lead.**
