# CSD-156 — Manager (the AI agents a person runs on servers of their own)

**CSD**: CSD-156 · **Standard**: CSD/3 (`CSD.md`); a CSD5 draft in §2.1, walked by `check_csd5_drafts.py` · **Origin**: the owner, 2026-12-31: "we need ciris-manager-client to be a ciris feature, in the client if the node supports it"
**Reads with**: CSD-149 (the shell, which places this page), CSD-132 (Owned agents: which agents are bound to a person's identity, a different question), CSD-151 (Modules, a proposal: what a device runs beyond being a device)
**Sources read**: CIRISManager#53 (`ciris_manager_client/node_addon.py`, the routes; `ciris_manager/models.py`, `ciris_manager/api/routes/agents.py`, `ciris_manager/api/routes/deployment.py`, what the manager server answers)
**Flow**: unwritten. No screen draws this card and the client makes none of its calls (§3)

```yaml csd:stage
stage: sketched
owner: CIRISClient
```

## 1. Mission (why)

**A person who runs AI agents on servers of their own sees from the app which of them run, reads what one of them logged,
and starts, stops or restarts it.**

A **manager server** (CIRISManager) runs the agents. Today its owner reaches it with a command-line tool. The page is that
tool in the app, on a device whose node offers it. The keys and the sign-in to this device are the node's, as everywhere
in the app: this page has none of its own.

Serves **Autonomy** (the person who answers for an agent can stop it from the device in their hand) and **Transparency**
(an agent that is down is shown as down, with the server it should be on).

Falsifiable:

* **The page is not offered on a device whose node does not name `manager:server`** among its features.
* **Nothing is drawn for anyone but the device's owner**: no agent, no log, no button.
* **An agent's state is the manager's last answer.** A press never changes it by itself: the list is read again.
* **A manager that can't be reached is never an empty list**, and neither is one that ended the sign-in. Each says which.
* **An agent that runs in several places is several rows**, each with its server and its instance, and a press acts on
  that one only.
* **Restart and Stop ask first**, naming the agent and its server. Nothing is sent before the person confirms.
* **No setting's value and no token is on this page.**

## 2. Surface (what)

No `csd:surface` block yet (CSD-151's precedent). It belongs with what this device does: **More › this device**
(`nav_more_device`), a row of its own that is drawn only where the node names the feature. The placement is **OPEN (the
client lead, in CSD-149's map)**.

```yaml
# csd:surface once the screen is declared in CIRISApp.kt
surface: manager
screen: Manager
```

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:manager_server
    use: display-only
    type: string
    example: "agents.example.org"
    renders: "the first line: which manager server this device asks"
    tag: "proposed:txt_manager_server"
  - ceg: x_private:manager_agent
    use: display-only
    type: string
    example: "Datum · main · 2.9.4"
    renders: "one row per agent and instance: its name, its server, its instance where it has one, and its version"
    tag: "proposed:row_manager_agent.<agent>"
  - ceg: x_private:manager_agent_status
    use: display-only
    type: string
    example: "running"
    renders: "one word beside the name: Running, Stopped. A word this app does not know is shown as sent"
    tag: "proposed:chip_manager_agent_status.<agent>"
  - ceg: x_private:manager_agent_doing
    use: display-only
    type: string
    example: "WORK"
    renders: "in the opened row: what the agent said it is doing. An agent that said nothing: 'It did not say'"
    tag: "proposed:txt_manager_doing.<agent>"
  - ceg: x_private:manager_log
    use: display-only
    type: string
    example: "2026-12-31 20:17:12 INFO Agent started"
    renders: "in the opened row, after Read the log: its last 100 lines, as sent"
    tag: "proposed:txt_manager_log.<agent>"
  - ceg: x_private:manager_rollout
    use: display-only
    type: string
    example: "in_progress · 3 of 7 agents"
    renders: "'An update is being rolled out', with its state and how many agents have it. Not drawn when there is none"
    tag: "proposed:txt_manager_rollout"
  - ceg: x_private:manager_updates_waiting
    use: display-only
    type: int
    example: "1"
    renders: "how many updates wait for a decision. Not read: a dash, never zero"
    tag: "proposed:stat_manager_waiting"
```

All are `x_private:`: they are members of the manager server's answers, and no family carries them.

```yaml csd:states
populated: {tag: "proposed:state_manager_agents", renders: "one row per agent and instance, with its state"}
empty:     {tag: "proposed:state_manager_agents__empty", renders: "'The manager has no agents.' An answer: the manager said so"}
loading:   {tag: "proposed:state_manager_agents__loading", renders: "the list's loading block; Refresh is disabled and says 'Loading'"}
error:     {tag: "proposed:state_manager_agents__error", renders: "'Could not ask the manager.' with Refresh. The manager answering that it can't be reached, that the sign-in ended, or that the reader is not the owner are states of their own (`__unknown`, `__lapsed`, `__refused`)"}
```

### 2.1 The page as a function of its inputs (a CSD5 draft)

Nothing in `client/` draws this card, so it cannot be gated. `packaging/check_csd5_drafts.py` walks the blocks, held to
the laws a gated card is held to. They move into gated fences when the screen is built.

**What was observed, and what was read.** The node's add-on was run in a throwaway ciris-server 0.7.12 node with a
stand-in manager server (2026-12-31): the owner's list, the refusals without the owner's sign-in and after signing out were
observed. Everything else is read from source. Nothing was tried against a real manager server.

* **Two reads when the page opens**, and on Refresh: the agents, and the updates. The log is read when it is asked for.
* **One row stands for each** (`CSD5.md` §6, item 3). A closed row draws the name and the state. An opened row adds what
  the agent is doing, the log, and the buttons.
* **Start is offered on an agent that does not run, Stop and Restart on one that does.** Start takes one step.
* **Stop and Restart ask first** (the owner, 2026-12-31). An answer the agent is giving when it is stopped is lost, and
  starting it again does not bring it back: each is `way_back: none`, which L6 confirms, a stop too, wherever it is drawn.
  Each sheet has three facts: *which agent* (its name, server and instance), *what is lost* (an answer it is giving now)
  and *what comes after* (Stop: it stays off until somebody starts it; Restart: it is away until it is up again). A sheet
  goes when the agent is read as no longer running.
* **After any press the list is read again**, also after one with no answer.

```yaml csd:code_gaps
- id: manager-not-built
  issue: 'CIRISClient#767'
  card: 'the list of the agents a manager server runs, their log, a start, a stop and a restart for each, and the updates in progress and waiting (the draft''s reads `agents`, `log` and `updates` and its three writes)'
  code: 'no screen draws this card and the client makes no call for it (nothing under client/ names a /v1/manager path). The node''s routes are a draft (CIRISManager#53), and a node can''t name the feature yet (CIRISServer#1169). A node without the add-on answers a bare 404, which the draft''s read `agents` carries as `not_served` and nothing here reads'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_manager_agents'
  blocked_on: 'CIRISServer#1169: an adapter names its features, and says that it is not the AI assistant'
```

```yaml csd5-draft:inputs
local:
  # An agent's row is open. One row stands for each.
  expanded:     {type: bool}
  # What the last press left. It goes with the next press.
  write_result: {type: enum, values: [none, refused, not_known], keyed_on: reason_id}
reads:
  # GET /v1/manager/agents.
  #   listed:      200 {agents: [...]}.
  #   signed_out:  409 manager.not_signed_in | manager.sign_in_ended. Never a 401: that would end the session here.
  #   refused:     401 / 403 manager.owner_only.
  #   unreachable: 502 manager.not_reached | manager.refused, 503 manager.node_not_reached.
  #   not_served:  the bare 404 of a node without the add-on.
  agents:
    via: none
    gap: manager-not-built
    of: []
    carries:
      kind:    {type: enum, values: [listed, signed_out, refused, unreachable, not_served], keyed_on: reason_id}
      rows:    {type: bool, facet: data}
      # `status` of the row is `running`.
      running: {type: bool, facet: data}
    where:
      - "agents.kind = listed or (not agents.rows and not agents.running)"
      - "agents.rows or not agents.running"
  # GET /v1/manager/deployments: {current: DeploymentStatus or null, pending: {deployments: [...]}}.
  updates:
    via: none
    gap: manager-not-built
    of: []
    carries:
      said:    {type: bool, facet: data}
      rolling: {type: bool, facet: data}
    where:
      - "updates.said or not updates.rolling"
  # GET /v1/manager/agents/{agent_id}/logs?lines=100 with the row's server and instance: {logs}.
  log:
    via: none
    gap: manager-not-built
    of: []
    lives_while: open_row
    carries:
      kind: {type: enum, values: [lines, nothing, refused], keyed_on: reason_id}
writes:
  # POST /v1/manager/agents/{agent_id}/start | stop | restart with the row's server and instance. Each puts no row down.
  start:   {sends: [], row: null, confirm: false, in_flight: true, observed_by: agents}
  # Stop and Restart end an answer the agent is giving, and nothing brings that answer back.
  stop:    {sends: [], row: null, reach: navigated, way_back: none, confirm: true, in_flight: true, observed_by: agents}
  restart: {sends: [], row: null, way_back: none, confirm: true, in_flight: true, observed_by: agents}
defs:
  listed:   "agents = ok and agents.kind = listed"
  has_rows: "agents = ok and agents.kind = listed and agents.rows"
  open_row: "agents = ok and agents.kind = listed and agents.rows and expanded"
  acting:   "start = pending or stop = pending or restart = pending"
```

```yaml csd5-draft:view
flow: manager
kotlin: []
instances:
  - {id: page, primitive: CardShell}
  - id: agents
    primitive: StateBlock
    of: agents
    states:
      idle:             "agents = idle"
      loading:          "agents = pending"
      error:            "agents = failed"
      refused:          "agents = ok and agents.kind = refused"
      lapsed:           "agents = ok and agents.kind = signed_out"
      unknown:          "agents = ok and agents.kind = unreachable"
      not_on_this_node: "agents = ok and agents.kind = not_served"
      empty:            "listed and not agents.rows"
      populated:        has_rows
  - {id: server, primitive: FieldRow, of: agents, present: listed}
  - {id: rollout, primitive: FieldRow, of: updates, present: "listed and updates = ok and updates.rolling"}
  - {id: waiting, primitive: Metric, of: updates, present: listed, shown: "updates = ok and updates.said"}
  - {id: agent, primitive: ItemRow, of: agents, per: agent, present: has_rows}
  - {id: agent_status, primitive: Chip, of: agents, per: agent, present: has_rows}
  - {id: doing, primitive: FieldRow, of: agents, per: agent, present: open_row}
  - id: log
    primitive: StateBlock
    of: log
    per: agent
    present: open_row
    states:
      idle:      "log = idle"
      loading:   "log = pending"
      error:     "log = failed"
      refused:   "log = ok and log.kind = refused"
      empty:     "log = ok and log.kind = nothing"
      populated: "log = ok and log.kind = lines"
  - {id: log, primitive: FieldRow, of: log, per: agent, present: "open_row and log = ok and log.kind = lines"}
  - {id: acting, primitive: FieldRow, per: agent, present: "open_row and acting"}
  - {id: not_done, primitive: FieldRow, per: agent, present: "open_row and write_result = refused"}
  - {id: not_known, primitive: FieldRow, per: agent, present: "open_row and write_result = not_known"}
  - id: stop_agent
    primitive: ConfirmSheet
    while: "open_row and agents.running"
    shows: []
    confirm:
      - issue: stop
        on_ok:      [{set: {write_result: none}}, {ask: agents}]
        on_refused: [{set: {write_result: refused}}, {ask: agents}]
        on_fail:    [{set: {write_result: not_known}}, {ask: agents}]
  - id: restart_agent
    primitive: ConfirmSheet
    while: "open_row and agents.running"
    shows: []
    confirm:
      - issue: restart
        on_ok:      [{set: {write_result: none}}, {ask: agents}]
        on_refused: [{set: {write_result: refused}}, {ask: agents}]
        on_fail:    [{set: {write_result: not_known}}, {ask: agents}]
```

```yaml csd5-draft:acts
acts:
  # Not a press: the page asks when it opens.
  - {id: load, present: "agents = idle", effect: [{ask: agents}, {ask: updates}]}
  - {id: refresh, enabled: "agents != pending", reason: mobile.state_loading, effect: [{ask: agents}, {ask: updates}]}
  - {id: open, per: agent, present: has_rows, effect: [{toggle: expanded}]}
  - {id: read_log, per: agent, present: open_row, enabled: "log != pending", reason: mobile.state_loading, effect: [{ask: log}]}
  - id: start
    per: agent
    present: "open_row and not agents.running"
    enabled: "not acting"
    reason: mobile.state_loading
    effect:
      - issue: start
        on_ok:      [{set: {write_result: none}}, {ask: agents}]
        on_refused: [{set: {write_result: refused}}, {ask: agents}]
        on_fail:    [{set: {write_result: not_known}}, {ask: agents}]
  - id: stop
    per: agent
    present: "open_row and agents.running"
    enabled: "not acting"
    reason: mobile.state_loading
    effect: [{open: stop_agent}]
  - id: restart
    per: agent
    present: "open_row and agents.running"
    enabled: "not acting"
    reason: mobile.state_loading
    effect: [{open: restart_agent}]
```

### 2.2 What this page leaves out

* **Starting, or turning down, an update.** An update can remove what an agent has stored, so launching one from a phone
  needs a page that says what it removes first. This page only says that one waits.
* **An agent's settings.** The route answers names and whether each is set, never a value. A page for them comes later.
* **Making or removing an agent.**
* **More than one manager server.** The add-on is set to one.

## 3. Contracts (who)

Every route is the device's own node's, passed on to the add-on. All are owner only: the add-on asks the node who is
signed in on every request, and a helper's grant is refused.

| value | endpoint | owner | state |
|---|---|---|---|
| is the page offered | `manager:server` in `features` of `GET /v1/federation/conformance` | CIRISServer | **pending (CIRISServer)**: CIRISServer#1169 |
| the manager's address, and whether it accepts the sign-in | `GET /v1/manager/status` → `{server, signed_in, problem}` | CIRISManager | draft, CIRISManager#53 |
| the agents | `GET /v1/manager/agents` → `{agents: [{agent_id, agent_name, status, version, cognitive_state, server_id, occurrence_id, …}]}` | CIRISManager | draft, CIRISManager#53 |
| a log | `GET /v1/manager/agents/{agent_id}/logs?lines=&server_id=&occurrence_id=` → `{logs}` | CIRISManager | draft, CIRISManager#53 |
| start, stop, restart | `POST /v1/manager/agents/{agent_id}/{start,stop,restart}?server_id=&occurrence_id=` | CIRISManager | draft, CIRISManager#53 |
| the updates | `GET /v1/manager/deployments` → `{current, pending}` | CIRISManager | draft, CIRISManager#53 |

**The refusals** are `{error, reason_id}`: `manager.owner_only`, `manager.not_signed_in`, `manager.sign_in_ended`,
`manager.not_reached`, `manager.node_not_reached`, `manager.refused`, `manager.bad_request`. None has a sentence in any
bundle yet.

## 4. Flow (how)

Every tag is `proposed:`, derived from §2.1 (flow `manager`).

1. More › this device › Manager, drawn only where the node names the feature.
2. The page reads the agents and the updates.
3. The owner opens an agent's row: what it is doing, its log, and its buttons.
4. They press Restart. A sheet names the agent and its server and says what is lost. They confirm. The page says so while
   it is out, then reads the list again.

On a node without the add-on the entry is absent. Reached all the same:

```yaml
expect:
  visible: ["proposed:state_manager_agents__not_on_this_node"]
  absent:  ["proposed:row_manager_agent.datum", "proposed:btn_manager_stop.datum"]
```

## 5. QA plan

Not drivable: no screen. A stand-in manager server is enough for all of it, so no real agent is stopped by a test.

| Case | Expectation |
|---|---|
| a node that does not name the feature | no entry under More |
| a reader who is not the owner; a helper's grant | `refused`; no agent drawn |
| the manager's sign-in ended | `lapsed`, with how to sign in again; the session on this device goes on |
| the manager server down | `unknown`, never an empty list |
| no agents | `empty` |
| one agent on two servers | two rows; a press names its server and instance |
| Stop or Restart, then Cancel | nothing sent; the agent as it was |
| stop, and the manager refuses | the state as it was, and the reason |
| stop, and no answer | the list read again, and "may not have been done" |

## 6. Status and asks

Sketched, with a CSD5 draft (§2.1).

1. **Placement**, and the person's word for the page (the client lead).
2. **Restart and Stop ask first**: answered by the owner, 2026-12-31 (§2.1).
3. **How the owner signs in to the manager from here** (the owner). Today the command-line tool does it. The owner has
   ruled that the manager will accept their CIRIS identity; how is not designed, and this page then needs no sign-in of
   its own.
4. **Side by side with the AI assistant** (CIRISServer). A node takes one adapter, so a device with the assistant can't
   offer this page yet (CIRISServer#1169).
