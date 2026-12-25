# CSD-151 — Modules (what this device runs beyond being a device, and the switch for each)

**CSD**: CSD-151 · **Standard**: CSD/3 (`CSD.md`); a CSD5 draft in §2.1, walked by `check_csd5_drafts.py` · **Origin**: the owner's request of 2026-12-23, after a push gateway was switched on by an environment variable: "I hate having any logic that is special", "create a card for loading server modules", "we need a manifest standard and adapter interface"
**Reads with**: CSD-150 (Direct connections: the switch this card's switch copies), CSD-023 (this device's settings, where a module's own settings are rows), CSD-020 (Adapters: the AI assistant's, a different thing with a near name), CSD-149 (the shell, which places this page), and CIRISServer `FSD/SERVER_MODULES.md` (the manifest, the interface and the two routes; **proposed**, on the branch `docs/server-modules`, not merged and not ruled)
**Sources read**: CIRISServer `next/0.7.8` @ `7d7fee6` (`src/adapter.rs`, `src/compose.rs`, `src/proxy.rs`, `src/graph_config.rs`, `src/config_api.rs`, `src/self_network.rs`, `src/registry_integrity.rs`, `python/ciris_server/routes.tsv`); CIRISConstitution at this repo's pin (`6fb9dae`: CC 2.7.11, CC 3.1.9, `packaging/model/transitions.json`); CIRISAgent `32756ce` (`ciris_engine/schemas/runtime/manifest.py`, `ciris_engine/logic/runtime/brain_adapter.py`); CIRISStudy `6a705c29` and CIRISStatus v0.3.76, as the two modules that exist; this repo's `client/`
**Flow**: unwritten. No screen draws this card, the client makes none of its calls, and no node serves them (§3)

```yaml csd:stage
stage: sketched
owner: CIRISClient
```

## 1. Mission (why)

**The owner of a device can see everything it runs beyond being a device: what each
module is, what it opens on this device and to whom, what it reaches outside the mesh
and what it sends there, what it records, keeps and needs. Each is off until the owner
turns it on, and the owner can turn it off again.**

A **module** is code a device runs that it does not need in order to be a device: a
door between the device and something outside the mesh, or a service some devices offer
and others do not. Three exist or are being written: a status page (CIRISStatus), a
research record (CIRISStudy) and a push gateway. A fourth is in every node already:
device integrity, which checks that a phone's app is genuine. Today each is switched on
by which program was installed or by a variable in the program's environment, so its
owner can neither see it nor change it from the app (CIRISServer
`FSD/SERVER_MODULES.md` §1).

Serves **Autonomy** (what a person's device does for others is theirs to allow, and
nothing is on that they did not turn on) and **Transparency** (what a module opens and
reaches is on the page before its switch, in the node's own account of it).

Falsifiable:

* **Nothing is drawn for anyone but the device's owner**: no module, no state, no
  switch.
* **A device that does not serve the list says so.** That is every released node today,
  and it is drawn as "This device does not offer this", never as an empty list.
* **The switch is never drawn without what it does.** It is in the opened row only,
  under six lines: what the module opens on this device and to whom, which requests from
  other devices it answers, what it reaches outside the mesh and what it sends there,
  what it records, what it keeps on this device, and what it needs. A line with nothing
  to say reads "Nothing", and is never left out.
* **A switch reads on only when the node's last answer said so.** A refused press
  leaves it where it was, with the reason. A press with no answer reads the list again
  and says the change may not have been made.
* **"Running" is the node's word.** A module that is on and not running is drawn as
  waiting, with what it waits for, as starting, or as stopped, with the reason. It is
  never drawn as running because its switch is on.
* **The author's words are marked as the author's.** A module's description is its
  author's sentence and is drawn as a quotation. Everything else on the row is read
  from the doors the manifest states, never from the description.

## 2. Surface (what)

No `csd:surface` block yet (CSD-108's and CSD-144's precedent). The page belongs with
what is about this device: **More › this device** (`nav_more_device`, CSD-149 §2.7,
§2.11), a row of its own beside this device's settings. CSD-149 leaves a card with no
screen to place itself (CSD-149 §2.7, "A card with no screen yet"), so the placement is
**OPEN (the client lead, in CSD-149's map)**.

```yaml
# csd:surface once the screen is declared in CIRISApp.kt
surface: modules
screen: Modules
```

**The person's word.** "Module" is the builders' word. What a person reads is the client
lead's, and this card's English is a draft of it (§6, 6). The page is never called
"Adapters": that is CSD-020's, the AI assistant's own, and a device with an AI assistant
has both.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: config:{scope}
    use: display-only
    type: bool
    example: "true"
    renders: "a module's switch (the setting `modules.<name>` of this device), which the node writes on the owner's session and the client never writes: on or off as the node's last answer says, drawn only in the opened row, under the six lines"
    tag: "proposed:btn_modules_turn_on.<name>"
  - ceg: x_private:module_identity
    use: display-only
    type: string
    example: "notify · 0.1.0 · \"Wakes a phone through Apple's and Google's push services. Sends no message content.\""
    renders: "one row per module: its name, its version, and its author's description as a quotation with the author's name"
    tag: "proposed:row_modules_module.<name>"
  - ceg: x_private:module_source
    use: display-only
    type: string
    example: "Built into this version of CIRIS. Works only when asked."
    renders: "the first line of the opened row: that the module is part of this app's build (`held_by: build`), and whether it works when nobody asks it (`background`)"
    tag: "proposed:txt_modules_source.<name>"
  - ceg: x_private:module_state
    use: display-only
    type: "enum[off,waiting,starting,running,failed,rejected]"
    example: "waiting"
    renders: "one word beside the name: Off, Waiting, Starting, Running, Stopped, Cannot run here. A word this app does not know is shown as sent"
    tag: "proposed:chip_modules_module_state.<name>"
  - ceg: x_private:module_routes
    use: display-only
    type: "list[string]"
    example: "/study/v1 and everything under it · GET · anyone who can reach this device"
    renders: "'Opens on this device': one line per path, with who may call it (anyone, this device only, a signed-in session, the owner only). None: 'Nothing'"
    tag: "proposed:txt_modules_opens.<name>"
  - ceg: x_private:module_requests
    use: display-only
    type: "list[string]"
    example: "wake · any device on the mesh"
    renders: "'Answers other devices': one line per kind of request, with who may ask. None: 'Nothing'"
    tag: "proposed:txt_modules_answers.<name>"
  - ceg: x_private:module_hosts
    use: display-only
    type: "list[string]"
    example: "api.push.apple.com · a device's push token, the app's id and a fixed alert; no message content and no sender"
    renders: "'Reaches outside the mesh': one line per host, with the manifest's account of what is sent to it. None: 'Nothing'"
    tag: "proposed:txt_modules_reaches.<name>"
  - ceg: x_private:module_rows
    use: display-only
    type: "list[string]"
    example: "writes observation:reachability, signed as this device"
    renders: "'Records': the families it writes, which this device signs, and the families it reads, as names. A family this app's registry does not know is shown as written, and says so. None: 'Nothing'"
    tag: "proposed:txt_modules_records.<name>"
  - ceg: x_private:module_files
    use: display-only
    type: "list[string]"
    example: "the push token each device registered, by key id"
    renders: "'Keeps on this device': what each file holds, in the manifest's words. Never a path. None: 'Nothing'"
    tag: "proposed:txt_modules_keeps.<name>"
  - ceg: x_private:module_needs
    use: display-only
    type: "list[string]"
    example: "Apple's APNs signing key (.p8) · missing"
    renders: "'Needs': each setting and each secret the manifest names, with whether this device has it. Never a value. None: 'Nothing'"
    tag: "proposed:txt_modules_needs.<name>"
```

`config:{scope}` is registered (CC 3.1.9: "A node's declared operating configuration").
The rest are `x_private:`: they are members of the node's answer, read from the module's
manifest, and no family carries them. Two families a later cut would bind are not read
here: `provenance:build_manifest:{target}` (the build that carries the module) and
`admission:unit` (a module from outside the build, §2.3).

```yaml csd:states
populated: {tag: "proposed:state_modules_list", renders: "one row per module this device's build carries: name, version, the author's description, and its state"}
empty:     {tag: "proposed:state_modules_list__empty", renders: "'This version of CIRIS carries no modules for this device.' An answer: the node said its build has none"}
loading:   {tag: "proposed:state_modules_list__loading", renders: "the list's loading block; Refresh is disabled and says 'Loading'"}
error:     {tag: "proposed:state_modules_list__error", renders: "'Could not ask this device.' with Refresh. A device that answers it does not serve the list is its own state (`__not_on_this_node`), and an answer that the reader is not the owner is another (`__refused`); neither is drawn as an empty list"}
```

### 2.1 The page as a function of its inputs (a CSD5 draft)

This section writes the page as the three CSD/5 blocks of `FSD/CSD5.md`: what it reads,
what it draws in each state, and what a person can do there. Nothing in `client/` draws
this card and no node serves its routes (the code gap below), so it cannot be gated. The
blocks are under draft fences and `packaging/check_csd5_drafts.py` walks them, held to
the laws a gated card is held to. A draft has no TLA+ module and no cases. The blocks
move into gated fences when a screen is built and its Kotlin file is named in the view.

**What was read, and what was not.** The node's side of this card is a proposal
(CIRISServer `FSD/SERVER_MODULES.md` §6 and §7), written from source the same day as
this card. Nothing here was observed on a node, because no node has a module set.

**Reading the blocks.**

* **One read.** The page asks this device's node for its modules when it opens, on
  Refresh, after a press that got no answer, and while a module is starting. The answer
  is a list (`listed`), the owner gate's refusal by its reason id (`refused`), or a
  device that does not serve the route (`not_served`).
* **One row stands for each** (`CSD5.md` §6, item 3). Its switch is `stored`, and its
  state is the node's word: off (`switched_off`), `waiting`, `starting`, `running`,
  `failed`, or `rejected`
  (the node refused the module when it started: its manifest, its name, or a route or
  request kind another already has; it cannot run in this build).
* **A row is closed until it is opened.** A closed row draws the name, the author's
  description and the state. An opened row adds the six lines, the reason when the
  module is waiting, stopped or rejected, and the switch under them.
* **The switch is CSD-150's.** It is the node's answer, it is disabled while a press is
  out and says "Saving...", and no sheet stands in front of it: the row it stores is a
  setting of this device at `self`, entered at `self`, which CC's table does not
  confirm, and the same press turns it off again. What the press does is above it
  already.
* **A rejected module has no way on.** Its switch is drawn only if it is stored on, so
  the owner can still turn it off.
* **Not on this page:** entering a module's settings or its secrets, and admitting a
  module from outside the build (§2.2, §2.3).
* **The `where:` lines are the read's own consistency** (a row's values are at rest
  where there is no row to have them; a module whose switch is off is off or rejected).
  None is a claim about a server that exists.

```yaml csd:code_gaps
- id: modules-list-not-built
  issue: 'CIRISClient#745'
  card: 'the list of the modules this device''s build carries, each with its manifest, its switch and its state (the draft''s read `modules`), and a switch for each (the draft''s writes `turn_on` and `turn_off`)'
  code: 'no screen draws this card and the client makes no call for it (nothing under client/ names a /v1/modules path). No node serves one: CIRISServer next/0.7.8 (7d7fee6) has no module set and no /v1/modules in routes.tsv, and a node runs at most one adapter, chosen by which program was installed (src/compose.rs:152). A node with no AI assistant answers the path with a 404 and no body; one with an AI assistant hands it on (src/compose.rs:1694-1701), the AI assistant hands it back (it is none of its prefixes, CIRISAgent ciris_engine/logic/runtime/brain_adapter.py:75-90), and the node answers the plain-text 404 of src/proxy.rs:127-128. So the read `modules` is `via: none` and carries `kind = not_served`, and the two writes name no route'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_modules_list'
  blocked_on: 'CIRISServer: the module set and its two routes (FSD/SERVER_MODULES.md sections 6 and 7; proposed, and the owner rules on its section 12 first); then a screen here'
```

```yaml csd5-draft:inputs
local:
  # A module's row is open: its six lines, its reason and its switch are drawn. The page keeps it while it is up, so a
  # row stays open across a re-read. One row stands for each (CSD5.md section 6, item 3).
  expanded:     {type: bool}
  # What the last press left when it was not saved. It goes with the next press (CSD-150's local of the same name).
  write_result: {type: enum, values: [none, refused, not_known], keyed_on: reason_id}
reads:
  # The list of this device's modules. PROPOSED: GET /v1/modules at this device's own node (CIRISServer
  # FSD/SERVER_MODULES.md section 7), owner only. Pending (CIRISServer): no node serves it (gap modules-list-not-built).
  #   listed:  200 {modules: [{name, version, manifest_sha256, held_by, enabled, state, reason_id?, needs, secrets,
  #            manifest}]}. An empty list is an answer: this build carries none.
  #   refused: 401 / 403 / 503 auth.owner_gate.* by its reason id (today's gate, src/contacts_chat.rs `require_owner`,
  #            as GET /v1/self/network/port-mapping answers): no session, not the owner, or the node could not tell.
  #   not_served: a device whose build has no module set, which is every released node. Its two shapes are in the gap.
  modules:
    via: none
    gap: modules-list-not-built
    of: []
    carries:
      kind:  {type: enum, values: [listed, refused, not_served], keyed_on: reason_id}
      # The build carries at least one module.
      rows:  {type: bool, facet: data}
      # The row's switch as the node holds it (`enabled`): the setting `modules.<name>`, where never set reads as off.
      stored: {type: bool, facet: data}
      # The row's state, the node's word (FSD/SERVER_MODULES.md section 6). `switched_off` is the node's "off", written
      # out because YAML reads a bare off as false:
      #   switched_off: the switch is off. waiting: on, and a setting or a secret it requires is missing (`needs`
      #   lists them).
      #   starting: on, and its start has not answered. running: started. failed: on, and its start said no for a
      #   cause that is not a missing need, or its loop ended with an error (`reason_id`). rejected: the node did not
      #   accept the module when it started, whatever the switch says (`reason_id`: its manifest, its name, a route or
      #   a request kind that is taken).
      state: {type: enum, values: [switched_off, waiting, starting, running, failed, rejected], keyed_on: state}
    where:
      - "modules.kind = listed or (not modules.rows and not modules.stored and modules.state = switched_off)"
      - "modules.rows or (not modules.stored and modules.state = switched_off)"
      # The switch off: the module is off, or rejected. The switch on: never off.
      - "modules.stored or modules.state in [switched_off, rejected]"
      - "not modules.stored or modules.state != switched_off"
writes:
  # PROPOSED: PUT /v1/modules/{name} {"enabled": true|false} (FSD/SERVER_MODULES.md section 7; pending (CIRISServer)), so
  # neither write names a route. The node stores one config:{key} row (`modules.<name>`) at `self` through
  # graph_config::set_config, signed by the node on the owner's session, as the port-mapping switch does
  # (src/self_network.rs `set`), then starts or stops the module in the running node and answers that module's entry.
  # The first is an attest; CC's cell (config:{scope} attest) confirms it only if it widens, and a row at self entered
  # at self does not. A later one replaces the node's own row on the key, a supersede, whose cell confirms only a
  # change of scope; the gate reads a supersede by its boolean (CSD5.md section 4, a known over-confirmation), so both
  # presses are written as the attest they are the first time, as CSD-150 writes them.
  #   ok: 200, the module's entry. Refused, by its reason id: 401 / 403 / 503 auth.owner_gate.*, 404 modules.unknown,
  #   400 config.bad_request. One refusal has its id elsewhere: a delegate may not write config, and the delegation
  #   gate's 403 puts `delegation_denied` in `error` (src/auth/gate.rs `deny_response`), as CSD-023 records.
  #   Unknown: any 5xx (the 503 config.write_failed is one), or silence; the list is read again.
  turn_on:
    sends: []
    row: {family: "config:{scope}", verb: attest, scope: self}
    entered_at: self
    confirm: false
    in_flight: true
    observed_by: modules
  turn_off:
    sends: []
    row: {family: "config:{scope}", verb: attest, scope: self}
    entered_at: self
    confirm: false
    in_flight: true
    observed_by: modules
defs:
  listed:   "modules = ok and modules.kind = listed"
  has_rows: "modules = ok and modules.kind = listed and modules.rows"
  open_row: "modules = ok and modules.kind = listed and modules.rows and expanded"
  saving:   "turn_on = pending or turn_off = pending"
```

```yaml csd5-draft:view
flow: modules
kotlin: []
instances:
  - {id: page, primitive: CardShell}
  # The list's one block. `refused` is the owner gate's answer; `not_on_this_node` is a device with no module set.
  - id: list
    primitive: StateBlock
    of: modules
    states:
      idle:             "modules = idle"
      loading:          "modules = pending"
      error:            "modules = failed"
      refused:          "modules = ok and modules.kind = refused"
      not_on_this_node: "modules = ok and modules.kind = not_served"
      empty:            "listed and not modules.rows"
      populated:        has_rows
  # What the page is, above the list: "What this device does beyond being a device. Each is off until you turn it on."
  - {id: what, primitive: FieldRow, of: modules, present: listed}
  # One row per module: name, version, and the author's description as a quotation.
  - {id: module, primitive: ItemRow, of: modules, per: module, present: has_rows}
  # Its state in one word.
  - {id: module_state, primitive: Chip, of: modules, per: module, present: has_rows}
  # The opened row's first line: "Built into this version of CIRIS", and whether it works when nobody asks it.
  - {id: source, primitive: FieldRow, of: modules, per: module, present: open_row}
  # The six lines. Each is drawn for every module, and reads "Nothing" where the manifest states an empty door.
  - {id: opens, primitive: FieldRow, of: modules, per: module, present: open_row}
  - {id: answers, primitive: FieldRow, of: modules, per: module, present: open_row}
  - {id: reaches, primitive: FieldRow, of: modules, per: module, present: open_row}
  - {id: records, primitive: FieldRow, of: modules, per: module, present: open_row}
  - {id: keeps, primitive: FieldRow, of: modules, per: module, present: open_row}
  - {id: needs, primitive: FieldRow, of: modules, per: module, present: open_row}
  # Why it is not running, by the node's reason id: what it waits for, why it stopped, why it cannot run here.
  - {id: waiting_for, primitive: FieldRow, of: modules, per: module, present: "open_row and modules.state = waiting"}
  - {id: stopped, primitive: FieldRow, of: modules, per: module, present: "open_row and modules.state = failed"}
  - {id: cannot_run, primitive: FieldRow, of: modules, per: module, present: "open_row and modules.state = rejected"}
  # The press: out, refused with its reason, or unanswered ("This may not have been saved.").
  - {id: saving, primitive: FieldRow, per: module, present: "open_row and saving"}
  - {id: not_saved, primitive: FieldRow, per: module, present: "open_row and write_result = refused"}
  - {id: not_known, primitive: FieldRow, per: module, present: "open_row and write_result = not_known"}
```

```yaml csd5-draft:acts
acts:
  # Not a press: the page asks when it opens.
  - {id: load, present: "modules = idle", effect: [{ask: modules}]}
  # Not a press: while a module is starting the page asks again, a few seconds after the last answer.
  - {id: poll, present: "has_rows and modules.state = starting and not saving", effect: [{ask: modules}]}
  # The top bar's Refresh. Disabled while the read is out, and it says why.
  - {id: refresh, enabled: "modules != pending", reason: mobile.state_loading, effect: [{ask: modules}]}
  # A row's tap opens or closes it.
  - {id: open, per: module, present: has_rows, effect: [{toggle: expanded}]}
  # One switch per module, in the opened row under the six lines: `turn_on` while the node says off, `turn_off` while
  # it says on. A rejected module is not offered `turn_on`. The answer to the press is the module's entry, so the
  # client draws it and asks nothing more; the model writes that as the ask.
  - id: turn_on
    per: module
    present: "open_row and not modules.stored and modules.state != rejected"
    enabled: "not saving"
    reason: mobile.settings_saving
    effect:
      - issue: turn_on
        on_ok: [{set: {write_result: none}}, {ask: modules}]
        on_refused: [{set: {write_result: refused}}]
        on_fail: [{set: {write_result: not_known}}, {ask: modules}]
  - id: turn_off
    per: module
    present: "open_row and modules.stored"
    enabled: "not saving"
    reason: mobile.settings_saving
    effect:
      - issue: turn_off
        on_ok: [{set: {write_result: none}}, {ask: modules}]
        on_refused: [{set: {write_result: refused}}]
        on_fail: [{set: {write_result: not_known}}, {ask: modules}]
```

### 2.2 What the walked blocks leave out

* **A module's settings and secrets.** The Needs line says whether each is there. A
  setting is a row of this device (`<name>.<setting>`), and CSD-023 edits a setting that
  is set and "offers no way to set a key it does not list" (CSD-023 §2.1); a secret is
  a file the person who runs the device places on it, and no route takes one
  (CIRISServer `FSD/SERVER_MODULES.md` §7). So a module that needs either cannot be made
  ready from the app in this cut, and the row says what it waits for. Entering them
  here is §6, 3.
* **More than one module at once.** `per:` rows are checked for one. `expanded` and
  `write_result` are one row's; the screen keeps each per row.
* **The timed read.** While a module is starting the page asks again, and the model's
  ask drops the answer first (L3). A screen that keeps the list drawn while a timed read
  is out is right, and declares it as its own gap when it is built (as CSD-150's
  `poll-keeps-answer`).
* **The words.** The state's word, the six lines' sentences and the reason sentences
  are text; the model does not tell them apart (`CSD5.md` §6).
* **A reason this app has no sentence for.** A reason id the app does not know is drawn
  as the id itself, never as a sentence about another cause.
* **The Constitution's seven capability words.** A manifest states them
  (`unit_capabilities`; CC 2.7.11: `compute`, `read`, `net_send`, `submit`, `sign`,
  `store_write`, `actuate`), and this page does not draw them: CC lists the seven and
  defines none, and the six lines say the same thing in particulars (which hosts, which
  rows). They are for an admission, which is not this card (§2.3).

### 2.3 What "load" means here, and what it does not

The Constitution rules what a device may run (CC 2.7.11, at this repo's pin):

> A host MUST NOT execute a unit outside its attested build, in any mode, unless it
> holds a live `admission:unit` row naming that exact digest.

> A unit inside an attested build runs under the build's own attestation: the build's
> manifest names it, and the host holds the counted grant of the pipeline that signed
> it (CC 3.1.2.1).

**This card is the first half.** Every module it lists is part of this device's build.
Nothing is installed or downloaded: the code is already in the app, and the owner
decides whether it runs. That is the only kind an iPhone can have, since it loads no
code from outside the app.

**The second half is not this card.** A module from outside the build would need a
row a person signs naming its digest and what it may do, a new one at least every day
(the agent's schema sets the longest lease at 86,400 s), and a receipt from a
transparency log before it runs. The row is `admission:unit`, whose attest CC's table
confirms when it widens; the node has no loader for it and asks the store nothing about
it (CIRISServer `FSD/SERVER_MODULES.md` §3). When that exists it is a card of its own,
with a confirm, and this page lists what it admitted. **Decides whether it is built: the
owner** (§6, 1).

## 3. Contracts (who)

**No node serves either route.** Both are proposed in CIRISServer
`FSD/SERVER_MODULES.md` §7 and neither is ruled, so each is **pending (CIRISServer)**
and may change before it is built.

| value | endpoint (proposed) | owner | state |
|---|---|---|---|
| the modules this device's build carries, each with its manifest, switch and state | `GET /v1/modules` → `{modules: [{name, version, manifest_sha256, held_by, enabled, state, reason_id?, needs, secrets, manifest}]}` | CIRISServer, owner only | **pending (CIRISServer)**: proposed, not built. Gap `modules-list-not-built` |
| turn one on or off | `PUT /v1/modules/{name}` `{"enabled": true\|false}` → that module's entry | CIRISServer, owner only; a delegate may not write config | **pending (CIRISServer)**: proposed, not built |
| the stored switch | a `config:{scope}` row, key `modules.<name>`, at `self` | CIRISServer `src/graph_config.rs` (`set_config`) | the config plane is live (0.7.x); this key is not written by anything yet |

**What the page reads from a manifest** (`ciris-module.json`, CIRISServer
`FSD/SERVER_MODULES.md` §4): the module's name, version, description and author;
`routes` (path, methods, who); `requests` (name, who); `hosts` (host, sends); `rows`
(reads, writes); `files` (holds); `configuration` and `secrets` (description, required);
and `background`. The node sends the manifest whole, so the page shows what was built
and adds nothing of its own.

**The refusals.** The owner gate's ids (`auth.owner_gate.*`) carry sentences about
contacts and chat, so each is read as the `config.*` id of the same name, as CSD-150
does. A press's bad body and a failed save are this device's settings' own
(`config.bad_request`, `config.write_failed`). `modules.unknown` and the reasons a
module is not running (`modules.needs_setting`, `modules.needs_secret`,
`modules.start_failed`, `modules.manifest_refused`, `modules.name_taken`,
`modules.route_taken`, `modules.request_kind_taken`) are proposed ids with no sentence
in any bundle yet.

## 4. Flow (how)

Every tag is `proposed:`, derived from §2.1 (flow `modules`).

1. More › this device › the page: it asks this device's node for its modules.
2. The owner opens a module's row and reads what it opens, answers, reaches, records,
   keeps and needs.
3. They turn it on. The node stores the setting, starts the module and answers; the row
   reads Running, or Waiting with what it waits for.
4. Turning it off is the same press. The module stops; what it kept stays on the device.

On every released node, which serves no list:

```yaml
expect:
  visible: ["proposed:state_modules_list__not_on_this_node"]
  absent:  ["proposed:row_modules_module.notify", "proposed:btn_modules_turn_on.notify"]
```

## 5. QA plan

Not drivable: no screen and no route. Once both exist:

| Case | Expectation |
|---|---|
| a node without the route (a bare 404, and the plain-text 404 of a node with an AI assistant) | `not_on_this_node`, never an empty list |
| a reader who is not the owner; no session | `refused`, with the reason; no module drawn |
| a build that carries none | `empty` |
| a closed row | no switch, no six lines |
| an opened row | all six lines, an empty door as "Nothing"; the switch under them |
| a module off | Off; the switch off |
| on, a required secret missing | Waiting, and what it waits for; never Running |
| on, started | Running |
| on, its start refused, or its loop ended | Stopped, with the reason id's sentence |
| rejected when the node started | Cannot run here, with the reason; no way to turn it on |
| a refused press | the switch as it was, and the reason |
| a press with no answer | the list read again, and "may not have been saved" |
| CIRIS restarted with a module on | still on, and Running again or Waiting |

The node's half of these is one harness scenario for every module (CIRISServer
`FSD/SERVER_MODULES.md` §8), which turns each module on the way an owner does. **Nothing
here has been observed on a node**; every claim about the server is read from source or
is the proposal's.

## 6. Status and asks

Sketched, with a CSD5 draft (§2.1).

Open questions, each with who decides:

1. **Whether a device may load a module from outside its build** (the owner). This card
   covers modules in the build only (§2.3). It rules out a module from outside the
   project until that is built.
2. **Whether the page is drawn on a device whose build carries none** (the client lead).
   The draft draws it and says so. Hiding the row is the other reading.
3. **Entering a module's settings and secrets from the app** (the owner, with the client
   lead). Not in this cut (§2.2). The AI assistant's adapters do it with a wizard
   (CSD-020), which is the model to copy when it is ruled.
4. **Whether what a canonical runs is something anyone may read** (the owner;
   CIRISConstitution if it needs a row). This page is its owner's only: every config row
   is placed at `self`, which is not sent to other nodes. A person whose phone is woken
   through a canonical cannot see from their own device that the canonical runs a
   gateway to Apple and Google.
5. **Whether turning a module on needs more than a setting** (CIRISConstitution). CC's
   table confirms a `config:{scope}` row only when it widens, and this one does not, so
   the draft puts no sheet in front: the gate refuses `confirm: true` where the table
   says false (L6). A module that sends or signs for others is a larger act than a
   preference; if CC rules a confirm for it, the write changes and a sheet goes in front.
6. **The person's word for a module, and the words in 28 languages** (the client lead).
   English is the client lead's; the rest are translated by the pipeline.
7. **Placement** (the client lead, in CSD-149's map): §2.

Asks, one repo each:

* **CIRISServer**: rule on `FSD/SERVER_MODULES.md` §12, then build the set and its two
  routes; this card's contract moves with them.
* **CIRISConstitution**: question 5.
