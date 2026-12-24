# CSD-020 — Adapters (the channels the agent acts through)

**CSD**: CSD-020 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, "This node"
**Flow**: unwritten — the tags below are the contract the flow will drive

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can see every channel their agent can act through, what each one
lets the agent do, and take one away — and the screen never shows "no
adapters" when it means "this build has no agent to adapt."**

An adapter is not a plugin. It is the concrete form of a delegation: the owner
gave the brain `agency:message_io` (CC 4.4.3.4.3, the `agency:*` / `infra:*`
split), and an adapter is where that scope touches a real platform. Serves
**Contextual Integrity**: the flow a Discord adapter opens is a transmission
principle the owner agreed to, and the screen is the only place they can see it
or close it.

The screen also carries the OAuth wizard — the one place in this app where a
person hands a third party's credential to their agent. CC 2.4.1.2.1 names
that act precisely: it is a **grant**, not a delegation and not a licence, and
"a grant is non-transferable by default." The screen says none of this today.

## 2. Surface (what)

```yaml csd:surface
surface: adapters
screen: Adapters
```

The screen is More › This AI assistant › Adapters: `nav_map.hops_for` gives
`destination_more -> nav_more_agent -> nav_epistemic_adapters` under the
destinations shell (CSD-149), the app's only shell. The surface is in More's
agent entry, every card of which is agent-only (`ShellEntry.MORE_AGENT`,
`ShellDestination.kt`), and More lists only what `hasAgent` allows
(`ShellEntry.cards`), so a device with no AI assistant is not
offered it (§6, item 1).

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "agent_files:{kind}:{platform_or_target}"
    bind: {kind: adapter, platform_or_target: discord}
    use: display-only
    type: string
    example: "agent_files:adapter:discord"
    renders: "Discord — the adapter this row is. The family is the adapter's BYTES (CC 3.1.1 / CC 3.1.9.1), which is what a person is trusting when they load one."
    tag: "adapters_row_*"
  - ceg: x_private:adapter_is_running
    use: display-only
    type: "enum[running,stopped,needs_reauth]"
    example: "running"
    renders: "a chip on the row: Running / Stopped / Sign in again"
    tag: "proposed:adapters_row_state_discord"
  - ceg: x_private:services_registered
    use: display-only
    type: "list[string]"
    example: ["communication", "tool", "wise_authority"]
    renders: "What this gives the AI assistant — Messaging · Tools · Wise Authority. Today this is `GET /v1/system/adapters/{id}`'s `services_registered`, rendered as a bare list with no statement that these ARE the agent's new abilities."
    tag: "adapters_services_*"
  - ceg: x_private:adapter_tools
    use: display-only
    type: "list[string]"
    example: ["send_message", "list_channels"]
    renders: "What it can do there — send_message, list_channels (`tools` on the details route)"
    tag: "adapters_tools_*"
  - ceg: x_private:agency_scope
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "Under which grant — `agency:message_io` (CC 4.4.3.4.3). NOT SENT: no adapter route carries the `delegates_to` row this adapter runs under, so the sheet says 'This device did not send this.' rather than leaving a blank."
    tag: "proposed:adapters_receipt_scope"
    blocked_by: CIRISAgent#1211
  - ceg: x_private:oauth_grant_scope
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "What you are about to hand over — the external OAuth scopes (e.g. Home Assistant `read`+`control`). NOT SENT: `startAdapterConfiguration` returns a step list, never the scope string in the authorize URL."
    tag: "proposed:wizard_oauth_scope"
    blocked_by: CIRISAgent#1211
  - ceg: x_private:adapter_metrics
    use: display-only
    type: int
    example: 1284
    renders: "1,284 messages · 0 errors · up 6d — `metrics` on the details route"
    tag: "adapters_metrics_*"
  # §7 — connectors: database credentials handed to the SQL adapter via /v1/connectors.
  - ceg: x_private:connector
    use: display-only
    type: string
    example: "Orders · sql · sql_postgres_1a2b3c4d"
    renders: "one card per connector: name, type and id — never the credential, which no route returns"
    tag: adapters_connector_0
  - ceg: x_private:connector_standing
    use: display-only
    type: "enum[registered,healthy,unhealthy,disabled]"
    example: "registered"
    renders: "Handed over, never tested. That is not proof the AI assistant can use it. — never 'Connected'"
    tag: adapters_connector_standing_0
  - ceg: x_private:connector_grant
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "What it lets your AI assistant do — the SQL adapter's seven tools, labelled as what ANY SQL connector grants, because no route says what this one does"
    tag: adapters_connector_grant_0
    blocked_by: CIRISAgent#1211
  - ceg: x_private:connector_delegation
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "Delegation record: None. Handing this credential over wrote no delegation or consent record."
    tag: adapters_connector_delegation_0
    blocked_by: CIRISAgent#1211
  - ceg: x_private:connector_test
    use: display-only
    type: "enum[passed,failed,not_run]"
    example: "not_run"
    renders: "Did not run. The AI assistant reported success without touching the database: … (tool bus unavailable, skipped)"
    tag: adapters_connector_test_result_0
```

**Two fields are `unconfirmed` on purpose and they are the constitutionally
load-bearing ones.** A person looking at this screen cannot learn (a) which
delegation scope the adapter runs under, or (b) what the OAuth grant they are
about to sign actually permits. Both are facts the substrate holds and no route
returns. CC 2.4.1.2.1's whole point is that a licence, a grant and a delegation
are three different things with three revocation paths; a UI that renders all
three as a green "Connected!" has collapsed them.

```yaml csd:states
populated: {tag: adapters_list, renders: "one card per adapter under the header, and the connectors section under them (§7). adapters_list is the scroll list, drawn whenever rows are held: while a re-read is out and after one failed too, so it does not say the state alone (gaps list-state-not-said, refresh-keeps-rows, failed-reread-keeps-rows)"}
empty:     {tag: adapters_empty, renders: "'No Adapters' and 'Tap + to add your first adapter' (mobile.adapter_no_adapters, mobile.adapter_tap_add), and the connectors section under them: drawn only after a list read that succeeded and listed none"}
loading:   {tag: adapters_loading, renders: "a spinner in place of the list, no sentence. The card draws it for every read that is out; the Kotlin only while no rows are held (gap refresh-keeps-rows)"}
error:     {tag: adapters_error, renders: "'Couldn't read this' and 'Nothing here is a reading until this works. Try refreshing.' (mobile.state_read_failed, mobile.state_read_failed_body), from ReadFailureBlock: no answer, or a status with no reason id. With rows held the same failure is a line over them (adapters_refresh_error), and the rows stay (gap failed-reread-keeps-rows)"}
not_on_this_node: {tag: adapters_not_on_this_node, renders: "'This isn't available here. It belongs to an AI assistant, and this device runs without one.' (mobile.state_not_on_this_node): a 404 from a host with no such route, or a host the client knows runs without an AI assistant, which it does not ask. The + is not drawn"}
refused:   {tag: "proposed:state_adapters_list__refused", renders: "the AI assistant is stopped by its owner: a 423 whose detail.kind says so, drawn with notice.stop.text. Not built: drawn today as the error block (gap owners-stop-drawn-as-failed)"}
```

**`error` and `empty` are different pixels.** A failed
`GET /v1/system/adapters` never tells the person "No Adapters · Tap + to add
your first adapter": the view model keeps `listFailure` (`ReadFailure.of`),
`listAdapters` throws `RouteNotOnThisHost` on a host the client knows runs
without an AI assistant rather than answering an empty success, and
`adaptersBody()` decides LOADING / FAILED / EMPTY / LIST (pure;
`AdaptersBodyTest`). The `+` is not offered where the routes are absent. One
empty is not the client's to catch: the AI assistant answers 200 with no
adapters when it could not build its own answer (`adapters.py:224-227`), and
that is drawn as `empty` (§6, item 9).

**Removing an adapter is behind a three-fact ConfirmSheet**
(`sheet_adapter_remove`, `btn_adapter_remove_confirm` / `_cancel` today;
§2.1 derives `sheet_adapters_remove_adapter` and its slots): *which adapter*
(name · id), *what changes*, and *who signs* (nobody: it is a request to your
own AI assistant, and no delegation record is written or withdrawn,
CIRISAgent#1211). The second fact says the adapter "may come back on the next
restart; this card does not read that". In v3.0.13 the removal deletes the
adapter's saved configuration (`adapter_manager.py:432-453`) and disables it in
the agent's `.env` (`adapters.py:986-994`), so it comes back only if one of
those writes failed, which the agent logs and does not answer;
`GET /v1/system/adapters/persisted` is uncalled. Adding it again is the wizard
from the start.

**Every control on a row is drivable**: `btn_adapter_expand_<type>`,
`btn_adapter_reload_<type>`, `btn_adapter_remove_<type>`,
`btn_adapter_reauth_<type>`, `btn_adapter_edit_config_<type>`, and
`btn_add_menu_cancel`, which runs its act for automation. §2.1 says what each
becomes in the derivation.

### 2.1 The screen as a function of its inputs (CSD/5)

The blocks below describe the page: the list of adapters, with what an open
row says about its adapter; the reload and the removal of an adapter; the
connectors section (§7), with the test and the removal of a connector; the add
menu; and the wizard, which adds an adapter or opens one again from its row.
`packaging/check_csd5.py` walks every state they allow and checks the
registry's laws in each (`FSD/CSD5.md`). Three presses are in fences the gate
does not check, after the blocks: the page's own back arrow, which the Kotlin
never draws, and two inside the wizard whose reason sentences do not exist yet.

Everything here is read from source: this repo's Kotlin, CIRISAgent v3.0.13
(`v3.0.13-stable`, `bd6021b`) and CIRISServer v0.7.5 (`d8beb4f`). Nothing in
this section was observed on a node.

**How an answer is classified.** The client sends every route of this screen
to the node it is signed in to (`NodeRoutes.baseFor`, in `updateBaseUrl`,
`CIRISApiClient.kt:312-318`). CIRISServer serves none of them itself:
`/v1/connectors` is one of the prefixes the agent declares, which the node
checks no route of its own shadows (`src/brain_fold.rs:22-37`, `:88-90`), and
it passes every request it does not serve, `/v1/system/adapters` and all under
it included, to the agent it is folded with (`src/compose.rs:1612-1627`).
So each answer is the agent's, unless no agent is there. While the owner's stop
stands, the agent answers every one of these routes 423 to a signed-in caller
(`middleware/held_allowlist.py:52-81`).

| the answer | in the model | the screen draws |
|---|---|---|
| 200 with `data` | a read is `listed` (the detail: `read`); a write was applied, or, in the wizard, its answer is the kind of step the session is on now | `populated`, or `empty` for a list with nothing in it; the wizard's next step |
| 200 whose `data.success` is false, with a sentence in `message` or `error`: an adapter the agent would not reload, remove or load (`adapter_manager.py:400`, `adapters.py:932-939`, `:1061-1072`), a step it did not take ("Session not found", "Session expired", `adapter_configuration/service.py:277-285`), a configuration it did not apply (`adapter_config.py:706`) | a write's `on_refused` | the write's `_declined` line |
| 423 `{detail: {kind, message, since}}`: the owner's stop. `kind` is the id, one of four the agent keeps stable (`schemas/runtime/agent_conditions.py:17-23`); v3.0.13 refuses with `stopped_by_owner` only | a read's `refused`; a write's `on_refused` | `refused`; the write's `_declined` line |
| 403 with a sentence and no id: "Only administrators can list connectors" (`connectors.py:341-345`), "Insufficient permissions. Requires ADMIN role or higher." (`dependencies/auth.py:806-807`), "Requires ADMIN role" (`adapter_config.py:70-72`) | `admin_only` on the connectors and on the catalog; a write's `on_refused` | `refused`, said as admin-only for the connectors (`adapters.connectors_admin_only`); the write's `_declined` line |
| 404 with a sentence: "Adapter '<id>' not found" (`adapters.py:832`), "Connector <id> not found" (`connectors.py:429-432`, `:573-576`), "Session '<id>' not found" (`adapter_config.py:686`) | the detail's `gone`; a write's `on_refused` | `gone`; the write's `_declined` line |
| 404 from a host with no such route: the node's own, when no agent is folded in. The list is not asked at all on a host the client knows runs without an AI assistant (`nodeSkip`, `RouteNotOnThisHost`, `CIRISApiClient.kt:300-306`, `:10983`) | `not_here` | `not_on_this_node` |
| a status with a sentence and no id (503 "Runtime control service not available", 500 `str(e)`, the node's plain-text 502 when it cannot reach the agent, `src/proxy.rs:167`), no answer, or a 200 that cannot be read | a read is `failed`; a write's `on_fail` | `error`; the write's `_unknown` line |
| 401 | not in the model: the session layer answers it (`SessionRetry`, `CIRISApiClient.kt:244-245`) | the shell's sign-in |

The agent sends none of its refusals of these routes with an id of its own
(§6, item 9). So a write's refusal is named `declined`, not `refused`, and its
line cannot say which refusal it was; only the owner's stop carries a `kind`,
which is what the reads' `refused` is keyed on. A 200 with `success: false` is
a refusal although its status says success: the screen must read `success`
before it says anything was done.

```yaml csd:inputs
local:
  # A row is open (AdaptersViewModel.expandedAdapterIds). One row is modelled.
  expanded:     {type: bool}
  # What is over the page: the add menu (AdaptersScreen `showAddMenu`) or the wizard (AdapterWizardDialog).
  dialog:       {type: enum, values: [closed, menu, wizard]}
  # What the last reload or removal came to, drawn until the next one starts or the person refreshes.
  #   *_declined: the AI assistant answered no. Its answers carry a sentence and no id: a 200 with success false
  #     ("Unable to unload last adapter providing COMM service: <id>", adapter_manager.py:400; "Reload failed: ..."),
  #     404 "Adapter '<id>' not found", 400 "Failed to unload adapter: ...", 403 "Insufficient permissions. Requires
  #     ADMIN role or higher." (dependencies/auth.py:806-807); and the owner's stop (423), which carries `detail.kind`.
  #   *_unknown: no answer, or a 5xx. It is not known whether the adapter was reloaded or removed.
  act_result:   {type: enum, values: [none, reload_declined, reload_unknown, remove_declined, remove_unknown]}
  # The last connector test's outcome (AdapterConnectorsViewModel.tests), drawn on the row until the next test.
  #   passed / failing / skipped: the three kinds of the test's 200 (the write's `answers`).
  #   declined: 403 "Only administrators can test connectors" (connectors.py:422-425), 404 "Connector <id> not
  #     found" (:429-432), or the owner's stop. unknown: no answer, or a 5xx.
  tested:       {type: enum, values: [none, passed, failing, skipped, declined, unknown]}
  # The last connector removal that did not happen: declined (403 :566-569, 404 :573-576, the owner's stop) or
  # unknown (no answer, a 5xx).
  conn_removal: {type: enum, values: [none, declined, unknown]}
  # Where the wizard is. `catalog`: the list of what can be added, before any configuration session. `none`: a session
  # asked for from a row (Re-authenticate, Edit) did not start, and there is nothing to show but why. Otherwise the
  # kind of step the AI assistant's session is on, named by its `step_type` (ConfigStepData.stepType), so the members
  # are the six step types a manifest may declare (CIRISAgent v3.0.13, schemas/runtime/manifest.py:211, ConfigurationStep
  # `step_type: Literal["discovery", "oauth", "device_auth", "select", "input", "confirm"]`), and a manifest step the
  # card cannot draw is a member it lacks: `discovery`, with what the scan the client runs at once found, and
  # `discovery_empty` when it found nothing; `oauth`, a sign-in in the browser; `device_auth`, a sign-in by a code the
  # person types at the provider (RFC 8628; gap device-auth-drawn-as-oauth); `select`, with its options; `confirm`,
  # the summary of what will be applied; `input`, a form of the manifest's fields. `ready`: the sign-in moved the
  # session past its last step, and nothing is applied until the person presses Apply.
  at:           {type: enum, values: [catalog, none, discovery, discovery_empty, oauth, device_auth, select, confirm, input, ready], lives_while: "dialog = wizard"}
  # What the wizard's last call came to: declined (the AI assistant said no, in a sentence: a 200 with success false
  # and its `error` or `message`, 403 "Requires ADMIN role", 404 "Adapter '<type>' not found" or "Session '<id>' not
  # found", the owner's stop) or unknown (no answer, a 5xx, or no sign-in within two minutes).
  wizard_error: {type: enum, values: [none, declined, unknown], lives_while: "dialog = wizard"}
reads:
  # GET /v1/system/adapters (CIRISAgent v3.0.13, routes/system/adapters.py:164; require_observer, so any signed-in
  # session). On a host with no AI assistant the client does not ask (`listAdapters` throws RouteNotOnThisHost,
  # CIRISApiClient.kt `nodeSkip`), and a node with none attached answers a bare 404: both are `not_here`.
  #   listed:   200 {data: {adapters, total_count, running_count}}.
  #   refused:  423 {detail: {kind, message, since}}, the owner's stop (middleware/held_allowlist.py); `kind` is the id.
  #   not_here: see above.
  # A status with a sentence and no id (503 "Runtime control service not available", 500 str(e)) is `failed`.
  # `rows`: at least one adapter is listed. `reauth`, of the listed adapter (one is modelled): `needed` when the
  # agent says needs_reauth, `offered` when it says has_auth_step and not needs_reauth, `none` otherwise
  # (a RuntimeAdapterStatus passes through, adapters.py:198-206; an auto-loaded adapter is converted without either,
  # :125-151, so both are false).
  adapters:
    via: {verb: GET, path: /v1/system/adapters}
    of: []
    carries:
      answer: {type: enum, values: [listed, refused, not_here], keyed_on: kind, served_by: agent}
      rows:   {type: bool, facet: data}
      reauth: {type: enum, values: [none, offered, needed]}
    where:
      - "adapters.answer = listed or not adapters.rows"
      - "adapters.rows or adapters.reauth = none"
  # GET /v1/system/adapters/{adapter_id} (adapters.py:807; require_observer), asked the first time a row is opened.
  #   read:    200, an AdapterStatusSchema (:861-871).
  #   gone:    404 "Adapter '<id>' not found" (:832): the adapter left between the list and the press.
  #   refused: the owner's stop, as for `adapters`.
  # No bare 404: the route is mounted with the list's, and is asked only after the list answered with rows.
  # `services`, `tools`: services_registered and tools are not empty. `metrics`: the answer has `metrics`, which the
  # agent sends only when the adapter handled a message or had an error (:841-854).
  detail:
    via: {verb: GET, path: "/v1/system/adapters/{adapter_id}"}
    of: []
    carries:
      answer:   {type: enum, values: [read, gone, refused], keyed_on: kind, served_by: agent}
      services: {type: bool, facet: data}
      tools:    {type: bool, facet: data}
      metrics:  {type: bool, facet: data}
    where:
      - "detail.answer = read or (not detail.services and not detail.tools and not detail.metrics)"
  # GET /v1/connectors (routes/connectors.py:328). Admin only: any other role gets 403 "Only administrators can list
  # connectors" (:341-345), a sentence and no id, so it is `admin_only` and not `refused`.
  #   listed: 200 {data: {connectors, total}}. refused: the owner's stop. not_here: as for `adapters`.
  connectors:
    via: {verb: GET, path: /v1/connectors}
    of: []
    carries:
      answer: {type: enum, values: [listed, admin_only, refused, not_here], keyed_on: kind, served_by: agent}
      rows:   {type: bool, facet: data}
    where:
      - "connectors.answer = listed or not connectors.rows"
  # GET /v1/system/adapters/loadable (adapters.py:595; require_admin), asked when "Add adapter" is pressed.
  #   listed:     200 {data: {adapters, ...}}, LoadableAdapterInfo per type (:699-738).
  #   admin_only: 403 "Insufficient permissions. Requires ADMIN role or higher." (dependencies/auth.py:806-807).
  #   refused:    the owner's stop. not_here: a bare 404, from a host with no AI assistant: the + is drawn while the
  #     list's own read is out or failed, and `getLoadableAdapters` is not node-skipped.
  # `rows`: at least one type whose dependencies are present (the wizard lists only those). `setup`, of the type
  # modelled: it has a configuration wizard (`requires_configuration`, :703) rather than loading as it is (:728).
  types:
    via: {verb: GET, path: /v1/system/adapters/loadable}
    of: []
    carries:
      answer: {type: enum, values: [listed, admin_only, refused, not_here], keyed_on: kind, served_by: agent}
      rows:   {type: bool, facet: data}
      setup:  {type: bool, facet: data}
    where:
      - "types.answer = listed or (not types.rows and not types.setup)"
      - "types.rows or not types.setup"
writes:
  # PUT /v1/system/adapters/{adapter_id}/reload (adapters.py:1013; ADMIN). Signs no row. The agent unloads the
  # adapter and loads it again with the config the request carries (:1043-1058); this client sends none, and persist
  # false (`reloadAdapter`, AdapterActionRequest(config = null, persist = false)). It restarts the adapter, and a second
  # reload restarts it again, so it takes one step. What the unload also does is declared, not modelled: it deletes
  # the adapter's saved configuration (adapter_manager.py:432-453), the load saves none while persist is false
  # (:1520-1542), and only a saved adapter is started with the agent (initialization_steps.py:349-399); §6, item 8.
  reload:
    via: {verb: PUT, path: "/v1/system/adapters/{adapter_id}/reload"}
    sends: []
    row: null
    confirm: false
    observed_by: adapters
  # DELETE /v1/system/adapters/{adapter_id} (adapters.py:948; ADMIN). Signs no row. The agent stops the adapter,
  # unregisters its services and deletes its saved configuration (adapter_manager.py:432-453, :1604), and takes it out
  # of the enabled list in .env (adapters.py:991). No route this screen calls puts it back: adding it again is the
  # wizard from the start, credentials and sign-in included. No way back, so it is confirmed (L6).
  remove:
    via: {verb: DELETE, path: "/v1/system/adapters/{adapter_id}"}
    sends: []
    row: null
    way_back: none
    confirm: true
    observed_by: adapters
  # POST /v1/connectors/{connector_id}/test (connectors.py:405; admin only). Always 200 with `success` in `data`
  # (:440-478): `failing` is success false; `skipped` is a success whose message says the test did not run ("(tool bus
  # unavailable, skipped)" :385, "(simulated)" :402); `passed` is any other success. The agent stores healthy or
  # unhealthy on the record either way (:454). Runs past its press: the row draws the test while it is out.
  connector_test:
    via: {verb: POST, path: "/v1/connectors/{connector_id}/test"}
    sends: []
    row: null
    confirm: false
    in_flight: true
    answers: [passed, failing, skipped]
    observed_by: connectors
  # DELETE /v1/connectors/{connector_id} (connectors.py:548; admin only). "This is a destructive operation and cannot be
  # undone" (:556): the record leaves the route's memory (:581), and the SQL tools keep their own copy (:583-585). No way
  # back, so it is confirmed (L6).
  connector_remove:
    via: {verb: DELETE, path: "/v1/connectors/{connector_id}"}
    sends: []
    row: null
    way_back: none
    confirm: true
    observed_by: connectors
  # POST /v1/system/adapters/{adapter_type} (adapters.py:882; ADMIN), for a type with no wizard. Signs no row; undone
  # by removing the adapter. 200 with success false and the load's error as `message` when it did not load (:932-939).
  # The client sends no config and persist false (`loadAdapter` -> loadAdapterWithConfig(config = null, persist = false)),
  # so the adapter runs until the agent restarts.
  load:
    via: {verb: POST, path: "/v1/system/adapters/{adapter_type}"}
    sends: []
    row: null
    confirm: false
    observed_by: adapters
  # POST /v1/system/adapters/{adapter_type}/configure/start (adapter_config.py:258; setup or ADMIN). Opens a
  # configuration session in the agent's memory; nothing the agent does changes until `complete`. Its answer is the
  # session and its first step; for a first step of kind discovery the client runs the scan at once (a step with no
  # data, `executeDiscoveryStepInternal`), and the kinds discovery / discovery_empty are what that scan answered.
  # 404 "Adapter '<type>' not found" (:297, :317), 403 "Requires ADMIN role" (:70-72), 500 str(e) (:322).
  start:
    via: {verb: POST, path: "/v1/system/adapters/{adapter_type}/configure/start"}
    sends: []
    row: null
    confirm: false
    answers: [discovery, discovery_empty, oauth, device_auth, select, confirm, input]
  # The same call, made from a row: Re-authenticate (with the adapter's auth step as `start_step_id`) or Edit.
  restart:
    via: {verb: POST, path: "/v1/system/adapters/{adapter_type}/configure/start"}
    sends: []
    row: null
    confirm: false
    answers: [discovery, discovery_empty, oauth, device_auth, select, confirm, input]
  # POST /v1/system/adapters/configure/{session_id}/step (adapter_config.py:395; setup or ADMIN), and then, as the
  # client does, GET /v1/system/adapters/configure/{session_id} (:325) for where the session is now
  # (`handleStepResult`): the kind of the next step, or `finished` when the session is past its last step, upon which
  # the client sends `complete`. A step the agent did not take is a 200 with success false and its `error` (:416-423).
  step:
    via: {verb: POST, path: "/v1/system/adapters/configure/{session_id}/step"}
    sends: []
    row: null
    confirm: false
    answers: [discovery, discovery_empty, oauth, device_auth, select, confirm, input, finished]
  # The sign-in: the same step route with `callback_base_url` (`initiateOAuthStep`). Its answer carries the provider's
  # authorize address, which the client opens in the browser; the person signs in there, the provider calls the agent
  # back (:486, :568), and the client reads the session every second (`startOAuthPolling`) until the step moves on. So
  # it runs past its press, and its answer is where the session moved to. No authorize address is the agent declining;
  # two minutes with no move is no answer. Stopping it leaves nothing on the agent that this screen can see: the
  # session is in its memory, and is not completed. On a `device_auth` step the same press is the device sign-in
  # (adapter_configuration/service.py:539-628): the step carries the address it signs in at (`portal_url`, :557; a
  # discovery step before it keeps what was picked as `base_url`, :321, not as `portal_url`), the agent answers the provider's verification address
  # and a `user_code` the person types there, and the client sends the step again with `poll: true` until the agent
  # answers `complete` (the step moves on) or a refusal; `pending` is no move yet.
  authorize:
    via: {verb: POST, path: "/v1/system/adapters/configure/{session_id}/step"}
    sends: []
    row: null
    confirm: false
    in_flight: true
    answers: [discovery, discovery_empty, oauth, device_auth, select, confirm, input, finished]
    stop: {by: stop_sign_in, leaves: nothing}
  # POST /v1/system/adapters/configure/{session_id}/complete (adapter_config.py:656; setup or ADMIN). Applies the
  # session's configuration and loads the adapter, saved to start with the agent (persist true). Signs no row; undone by
  # removing the adapter. 200 with success false, "Configuration validation or application failed for <type>" (:706),
  # when it was not applied; a load that fails after an applied configuration is still success true, with the error
  # in `message` (:702-704), which is why the list is read again after every outcome.
  complete:
    via: {verb: POST, path: "/v1/system/adapters/configure/{session_id}/complete"}
    sends: []
    row: null
    confirm: false
    observed_by: adapters
defs:
  page_open:   "dialog = closed"
  listed:      "adapters = ok and adapters.answer = listed"
  has_rows:    "adapters = ok and adapters.answer = listed and adapters.rows"
  not_here:    "adapters = ok and adapters.answer = not_here"
  detail_read: "detail = ok and detail.answer = read"
  conn_shown:  "adapters in [ok, failed]"
  conn_rows:   "adapters in [ok, failed] and connectors = ok and connectors.answer = listed and connectors.rows"
  in_wizard:   "dialog = wizard"
  on_catalog:  "dialog = wizard and at = catalog"
  types_rows:  "types = ok and types.answer = listed and types.rows"
  in_session:  "dialog = wizard and at in [discovery, discovery_empty, oauth, device_auth, select, confirm, input, ready]"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AdaptersScreen.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AdapterConnectorsSection.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/AdapterWizardDialog.kt
instances:
  # The header: how many adapters the AI assistant listed; an em dash when the list was not read.
  - {id: count, primitive: Metric, of: adapters, shown: listed}
  # The list: one block for the one read.
  - id: list
    primitive: StateBlock
    of: adapters
    states:
      idle:             "adapters = idle"
      loading:          "adapters = pending"
      error:            "adapters = failed"
      refused:          "adapters = ok and adapters.answer = refused"
      not_on_this_node: not_here
      empty:            "listed and not adapters.rows"
      populated:        has_rows
    was:
      populated: adapters_list
      empty: adapters_empty
      loading: adapters_loading
      error: [adapters_error, adapters_refresh_error]
      not_on_this_node: [adapters_not_on_this_node, adapters_refresh_not_on_this_node]
    was_why: "a failed read is one state, with rows or without: the code draws it as a page (adapters_error, adapters_not_on_this_node) when no rows are held and as a line over the last rows (adapters_refresh_*) when they are, and the rows it keeps are the gap failed-reread-keeps-rows"
  # One row per adapter.
  - {id: adapter, primitive: ItemRow, of: adapters, per: adapter, present: has_rows, was: "adapters_row_$adapter"}
  - {id: adapter_state, primitive: Chip, of: adapters, per: adapter, present: has_rows}
  - {id: reauth_needed, primitive: FieldRow, of: adapters, per: adapter, present: "has_rows and adapters.reauth = needed"}
  # What the open row says about its adapter.
  - id: detail
    primitive: StateBlock
    of: detail
    per: adapter
    present: "has_rows and expanded"
    states:
      idle:      "detail = idle"
      loading:   "detail = pending"
      error:     "detail = failed"
      refused:   "detail = ok and detail.answer = refused"
      gone:      "detail = ok and detail.answer = gone"
      populated: detail_read
  - {id: services, primitive: FieldRow, of: detail, per: adapter, present: "has_rows and expanded and detail_read and detail.services", was: "adapters_services_$key"}
  - {id: services_none, primitive: FieldRow, of: detail, per: adapter, present: "has_rows and expanded and detail_read and not detail.services"}
  - {id: tools, primitive: FieldRow, of: detail, per: adapter, present: "has_rows and expanded and detail_read and detail.tools", was: "adapters_tools_$key"}
  - {id: tools_none, primitive: FieldRow, of: detail, per: adapter, present: "has_rows and expanded and detail_read and not detail.tools"}
  - {id: activity, primitive: Metric, of: detail, per: adapter, present: "has_rows and expanded and detail_read and detail.metrics", shown: detail_read, was: "adapters_metrics_$key"}
  # What the last reload or removal came to.
  - {id: reload_declined, primitive: FieldRow, present: "act_result = reload_declined"}
  - {id: reload_unknown, primitive: FieldRow, present: "act_result = reload_unknown"}
  - {id: remove_declined, primitive: FieldRow, present: "act_result = remove_declined"}
  - {id: remove_unknown, primitive: FieldRow, present: "act_result = remove_unknown"}
  - id: remove_adapter
    primitive: ConfirmSheet
    while: has_rows
    shows: []
    confirm:
      - issue: remove
        on_ok:      [{ask: adapters}]
        on_refused: [{set: {act_result: remove_declined}}, {ask: adapters}]
        on_fail:    [{set: {act_result: remove_unknown}}, {ask: adapters}]
    was: {root: sheet_adapter_remove, fact_1: adapter_remove_fact_1, fact_2: adapter_remove_fact_2, fact_3: adapter_remove_fact_3, note: adapter_remove_note, confirm: btn_adapter_remove_confirm, cancel: btn_adapter_remove_cancel}
  # Connectors (section 7), under the list once the list has an answer.
  - {id: connectors_section, primitive: CardShell, present: conn_shown, was: adapters_connectors}
  - id: connectors
    primitive: StateBlock
    of: connectors
    present: conn_shown
    states:
      idle:             "connectors = idle"
      loading:          "connectors = pending"
      error:            "connectors = failed"
      refused:          "connectors = ok and connectors.answer in [admin_only, refused]"
      not_on_this_node: "connectors = ok and connectors.answer = not_here"
      empty:            "connectors = ok and connectors.answer = listed and not connectors.rows"
      populated:        "connectors = ok and connectors.answer = listed and connectors.rows"
    was:
      loading: adapters_connectors_loading
      error: adapters_connectors_error
      not_on_this_node: adapters_connectors_not_on_this_node
      refused: adapters_connectors_admin_only
      empty: adapters_connectors_empty
  - {id: connector, primitive: ItemRow, of: connectors, per: connector, present: conn_rows, was: "adapters_connector_$i"}
  - {id: standing, primitive: FieldRow, of: connectors, per: connector, present: conn_rows, was: "adapters_connector_standing_$i"}
  - {id: grant, primitive: FieldRow, of: connectors, per: connector, present: conn_rows, was: "adapters_connector_grant_$i"}
  - {id: delegation, primitive: FieldRow, of: connectors, per: connector, present: conn_rows, was: "adapters_connector_delegation_$i"}
  - {id: testing, primitive: FieldRow, of: connector_test, per: connector, present: "conn_rows and connector_test = pending"}
  - {id: test_result, primitive: FieldRow, per: connector, present: "conn_rows and tested != none and connector_test != pending", was: "adapters_connector_test_result_$i"}
  - {id: connector_remove_declined, primitive: FieldRow, per: connector, present: "conn_rows and conn_removal = declined"}
  - {id: connector_remove_unknown, primitive: FieldRow, per: connector, present: "conn_rows and conn_removal = unknown"}
  - id: remove_connector
    primitive: ConfirmSheet
    while: conn_rows
    shows: []
    confirm:
      - issue: connector_remove
        on_ok:      [{set: {tested: none}}, {ask: connectors}]
        on_refused: [{set: {conn_removal: declined}}, {ask: connectors}]
        on_fail:    [{set: {conn_removal: unknown}}, {ask: connectors}]
    was: {root: sheet_connector_remove, fact_1: connector_remove_fact_1, fact_2: connector_remove_fact_2, fact_3: connector_remove_fact_3, note: connector_remove_note, confirm: btn_connector_remove_confirm, cancel: btn_connector_remove_cancel}
  # The add menu, over the page (an AlertDialog, untagged).
  - {id: add_menu, primitive: CardShell, present: "dialog = menu"}
  # The wizard, over the page (AdapterWizardDialog).
  - {id: wizard, primitive: CardShell, present: in_wizard}
  - id: types
    primitive: StateBlock
    of: types
    present: on_catalog
    states:
      idle:             "types = idle"
      loading:          "types = pending"
      error:            "types = failed"
      refused:          "types = ok and types.answer in [admin_only, refused]"
      not_on_this_node: "types = ok and types.answer = not_here"
      empty:            "types = ok and types.answer = listed and not types.rows"
      populated:        types_rows
  - {id: wizard_declined, primitive: FieldRow, present: "in_wizard and wizard_error = declined"}
  - {id: wizard_unknown, primitive: FieldRow, present: "in_wizard and wizard_error = unknown"}
  # A discovery step: what the scan found is a list of presses (acts, `discovered`); the address field is under it.
  - {id: nothing_found, primitive: FieldRow, present: "in_wizard and at = discovery_empty"}
  - {id: manual_url, primitive: Field, untracked: true, present: "in_wizard and at in [discovery, discovery_empty]", was: input_manual_url}
  # A sign-in step, while the person signs in in the browser.
  - {id: waiting, primitive: FieldRow, of: authorize, present: "in_wizard and authorize = pending"}
  # A device sign-in, while it is out: the code to type and where to type it (the answer's user_code and address).
  - {id: user_code, primitive: FieldRow, of: authorize, present: "in_wizard and at = device_auth and authorize = pending"}
  # A select step's options, a confirm step's summary of what will be applied, an input step's fields.
  - {id: options, primitive: FieldRow, present: "in_wizard and at = select"}
  - {id: collected, primitive: FieldRow, present: "in_wizard and at = confirm"}
  - {id: config_field, primitive: Field, per: field, untracked: true, present: "in_wizard and at = input", was: "input_config_${field.name}"}
  # The sign-in moved the session past its last step: nothing is applied yet.
  - {id: signed_in, primitive: FieldRow, present: "in_wizard and at = ready"}
```

```yaml csd:acts
acts:
  # Not presses: the screen asks when it opens (CIRISApp.kt, Screen.Adapters, DisposableEffect -> fetchAdapters), and
  # again every 10 s while it is drawn (startPolling, POLL_INTERVAL_MS).
  - {id: entry, present: "adapters = idle", effect: [{ask: adapters}]}
  - {id: poll, present: "adapters in [ok, failed]", effect: [{ask: adapters}]}
  # The open row asks its detail the first time it is opened (toggleExpanded -> fetchAdapterDetails).
  - {id: detail_entry, present: "has_rows and expanded and detail = idle", effect: [{ask: detail}]}
  # The connectors section asks when it is first drawn (LaunchedEffect -> AdapterConnectorsViewModel.load).
  - {id: connectors_entry, present: "conn_shown and connectors = idle", effect: [{ask: connectors}]}
  # The list of types is asked when the wizard shows it and holds none: after Back, which lets the held list go.
  - {id: types_entry, present: "on_catalog and types = idle", effect: [{ask: types}]}
  - id: refresh
    present: page_open
    enabled: "adapters != pending"
    reason: mobile.state_loading
    effect: [{set: {act_result: none}}, {ask: adapters}]
    was: btn_adapters_refresh
  - {id: expand, per: adapter, present: "has_rows and page_open", effect: [{toggle: expanded}], was: "btn_adapter_expand_$key"}
  - id: reload
    per: adapter
    present: "has_rows and page_open"
    effect:
      - {set: {act_result: none}}
      - issue: reload
        on_ok:      [{drop: [detail]}, {ask: adapters}]
        on_refused: [{set: {act_result: reload_declined}}, {ask: adapters}]
        on_fail:    [{set: {act_result: reload_unknown}}, {ask: adapters}]
    was: "btn_adapter_reload_$key"
  - {id: remove, per: adapter, present: "has_rows and page_open", effect: [{set: {act_result: none}}, {open: remove_adapter}], was: "btn_adapter_remove_$key"}
  # A row opens the wizard on its own adapter: Re-authenticate where the agent says the adapter has a sign-in step
  # (the banner's button while it needs one, the row's otherwise), Edit in the open row.
  - id: reauth
    per: adapter
    present: "has_rows and page_open and adapters.reauth in [offered, needed]"
    effect:
      - {set: {dialog: wizard}}
      - {set: {wizard_error: none}}
      - issue: restart
        on_ok:
          discovery:       [{set: {at: discovery}}]
          discovery_empty: [{set: {at: discovery_empty}}]
          oauth:           [{set: {at: oauth}}]
          device_auth:     [{set: {at: device_auth}}]
          select:          [{set: {at: select}}]
          confirm:         [{set: {at: confirm}}]
          input:           [{set: {at: input}}]
        on_refused: [{set: {at: none}}, {set: {wizard_error: declined}}]
        on_fail:    [{set: {at: none}}, {set: {wizard_error: unknown}}, {ask: adapters}]
    was: "btn_adapter_reauth_$key"
  - id: edit_config
    per: adapter
    present: "has_rows and page_open and expanded"
    effect:
      - {set: {dialog: wizard}}
      - {set: {wizard_error: none}}
      - issue: restart
        on_ok:
          discovery:       [{set: {at: discovery}}]
          discovery_empty: [{set: {at: discovery_empty}}]
          oauth:           [{set: {at: oauth}}]
          device_auth:     [{set: {at: device_auth}}]
          select:          [{set: {at: select}}]
          confirm:         [{set: {at: confirm}}]
          input:           [{set: {at: input}}]
        on_refused: [{set: {at: none}}, {set: {wizard_error: declined}}]
        on_fail:    [{set: {at: none}}, {set: {wizard_error: unknown}}, {ask: adapters}]
    was: "btn_adapter_edit_config_$key"
  # The +: absent where the routes are not (AdaptersScreen, `listFailure !is ReadFailure.NotOnThisNode`).
  - {id: add, present: "page_open and not not_here", effect: [{set: {dialog: menu}}], was: btn_add_menu}
  - {id: skill_studio, present: "dialog = menu", effect: [{leave: true}], was: btn_skill_studio}
  - {id: import_skill, present: "dialog = menu", effect: [{leave: true}], was: btn_import_skill}
  - {id: add_adapter, present: "dialog = menu", effect: [{set: {dialog: wizard}}, {ask: types}], was: btn_add_adapter}
  - {id: menu_cancel, present: "dialog = menu", effect: [{set: {dialog: closed}}], was: btn_add_menu_cancel}
  # The wizard's frame: X before a session, Back and X in one.
  - {id: wizard_close, present: "in_wizard and at in [catalog, none]", effect: [{set: {dialog: closed}}, {drop: [types]}], was: btn_wizard_close}
  - {id: wizard_back, present: "in_session and authorize != pending", effect: [{set: {at: catalog}}, {set: {wizard_error: none}}, {drop: [types]}], was: btn_wizard_back}
  - {id: wizard_dismiss, present: "in_session and authorize != pending", effect: [{set: {dialog: closed}}, {drop: [types]}], was: btn_wizard_dismiss}
  # The sign-in's Stop: while the browser leg is out, the X ends the wait and closes the wizard.
  - {id: stop_sign_in, present: "in_wizard and authorize = pending", effect: [{drop: [authorize]}, {set: {dialog: closed}}, {drop: [types]}]}
  # A type: one with a wizard starts a session, one without is loaded as it is.
  - id: pick_setup
    per: type
    present: "on_catalog and types_rows and types.setup"
    effect:
      - {set: {wizard_error: none}}
      - issue: start
        on_ok:
          discovery:       [{set: {at: discovery}}]
          discovery_empty: [{set: {at: discovery_empty}}]
          oauth:           [{set: {at: oauth}}]
          device_auth:     [{set: {at: device_auth}}]
          select:          [{set: {at: select}}]
          confirm:         [{set: {at: confirm}}]
          input:           [{set: {at: input}}]
        on_refused: [{set: {wizard_error: declined}}]
        on_fail:    [{set: {wizard_error: unknown}}, {ask: types}]
    was: "item_adapter_type_${adapter.adapterType}"
  - id: pick_load
    per: type
    present: "on_catalog and types_rows and not types.setup"
    effect:
      - {set: {wizard_error: none}}
      - issue: load
        on_ok:      [{set: {dialog: closed}}, {ask: adapters}]
        on_refused: [{set: {wizard_error: declined}}, {ask: adapters}]
        on_fail:    [{set: {wizard_error: unknown}}, {ask: adapters}]
  # A discovery step: pick what the scan found, or scan again when it found nothing.
  - id: discovered
    per: item
    present: "in_wizard and at = discovery"
    effect:
      - {set: {wizard_error: none}}
      - issue: step
        on_ok:
          discovery:       [{set: {at: discovery}}]
          discovery_empty: [{set: {at: discovery_empty}}]
          oauth:           [{set: {at: oauth}}]
          device_auth:     [{set: {at: device_auth}}]
          select:          [{set: {at: select}}]
          confirm:         [{set: {at: confirm}}]
          input:           [{set: {at: input}}]
          finished:
            - issue: complete
              on_ok:      [{set: {dialog: closed}}, {ask: adapters}]
              on_refused: [{set: {wizard_error: declined}}, {ask: adapters}]
              on_fail:    [{set: {wizard_error: unknown}}, {ask: adapters}]
        on_refused: [{set: {wizard_error: declined}}]
        on_fail:    [{set: {wizard_error: unknown}}, {ask: adapters}]
    was: "item_discovered_${item.id}"
  - id: rescan
    present: "in_wizard and at = discovery_empty"
    effect:
      - {set: {wizard_error: none}}
      - issue: step
        on_ok:
          discovery:       [{set: {at: discovery}}]
          discovery_empty: [{set: {at: discovery_empty}}]
          oauth:           [{set: {at: oauth}}]
          device_auth:     [{set: {at: device_auth}}]
          select:          [{set: {at: select}}]
          confirm:         [{set: {at: confirm}}]
          input:           [{set: {at: input}}]
          finished:
            - issue: complete
              on_ok:      [{set: {dialog: closed}}, {ask: adapters}]
              on_refused: [{set: {wizard_error: declined}}, {ask: adapters}]
              on_fail:    [{set: {wizard_error: unknown}}, {ask: adapters}]
        on_refused: [{set: {wizard_error: declined}}]
        on_fail:    [{set: {wizard_error: unknown}}, {ask: adapters}]
  # A sign-in step: the browser leg (oauth), or the code typed at the provider (device_auth).
  - id: sign_in
    present: "in_wizard and at in [oauth, device_auth] and authorize != pending"
    effect:
      - {set: {wizard_error: none}}
      - issue: authorize
        on_ok:
          discovery:       [{set: {at: discovery}}]
          discovery_empty: [{set: {at: discovery_empty}}]
          oauth:           [{set: {at: oauth}}]
          device_auth:     [{set: {at: device_auth}}]
          select:          [{set: {at: select}}]
          confirm:         [{set: {at: confirm}}]
          input:           [{set: {at: input}}]
          finished:        [{set: {at: ready}}]
        on_refused: [{set: {wizard_error: declined}}]
        on_fail:    [{set: {wizard_error: unknown}}, {ask: adapters}]
    was: btn_oauth_sign_in
  # The sign-in moved the session past its last step: Apply completes it.
  - id: finish
    present: "in_wizard and at = ready"
    effect:
      - {set: {wizard_error: none}}
      - issue: complete
        on_ok:      [{set: {dialog: closed}}, {ask: adapters}]
        on_refused: [{set: {wizard_error: declined}}, {ask: adapters}]
        on_fail:    [{set: {wizard_error: unknown}}, {ask: adapters}]
  # A confirm step: "Confirm & Apply" takes the step, and the session past its last step is completed.
  - id: apply
    present: "in_wizard and at = confirm"
    effect:
      - {set: {wizard_error: none}}
      - issue: step
        on_ok:
          discovery:       [{set: {at: discovery}}]
          discovery_empty: [{set: {at: discovery_empty}}]
          oauth:           [{set: {at: oauth}}]
          device_auth:     [{set: {at: device_auth}}]
          select:          [{set: {at: select}}]
          confirm:         [{set: {at: confirm}}]
          input:           [{set: {at: input}}]
          finished:
            - issue: complete
              on_ok:      [{set: {dialog: closed}}, {ask: adapters}]
              on_refused: [{set: {wizard_error: declined}}, {ask: adapters}]
              on_fail:    [{set: {wizard_error: unknown}}, {ask: adapters}]
        on_refused: [{set: {wizard_error: declined}}]
        on_fail:    [{set: {wizard_error: unknown}}, {ask: adapters}]
    was: btn_wizard_confirm
  # A select step: "Next", or "Complete" on the session's last step, sends the options ticked (`submitSelection`).
  - id: choose_next
    present: "in_wizard and at = select"
    effect:
      - {set: {wizard_error: none}}
      - issue: step
        on_ok:
          discovery:       [{set: {at: discovery}}]
          discovery_empty: [{set: {at: discovery_empty}}]
          oauth:           [{set: {at: oauth}}]
          device_auth:     [{set: {at: device_auth}}]
          select:          [{set: {at: select}}]
          confirm:         [{set: {at: confirm}}]
          input:           [{set: {at: input}}]
          finished:
            - issue: complete
              on_ok:      [{set: {dialog: closed}}, {ask: adapters}]
              on_refused: [{set: {wizard_error: declined}}, {ask: adapters}]
              on_fail:    [{set: {wizard_error: unknown}}, {ask: adapters}]
        on_refused: [{set: {wizard_error: declined}}]
        on_fail:    [{set: {wizard_error: unknown}}, {ask: adapters}]
    was: [btn_wizard_next, btn_wizard_complete]
    was_why: "one button, drawn as Next or as Complete by whether the step is the session's last, which the model does not carry (the session past its last step is the answer `finished`); an input step's button draws the same two tags and is in the draft fence (`submit_form`)"
  # Connectors.
  - id: connector_test
    per: connector
    present: "conn_rows and page_open"
    enabled: "connector_test != pending"
    reason: mobile.setup_testing
    effect:
      - {set: {tested: none}}
      - issue: connector_test
        on_ok:
          passed:  [{set: {tested: passed}}, {ask: connectors}]
          failing: [{set: {tested: failing}}, {ask: connectors}]
          skipped: [{set: {tested: skipped}}, {ask: connectors}]
        on_refused: [{set: {tested: declined}}, {ask: connectors}]
        on_fail:    [{set: {tested: unknown}}, {ask: connectors}]
    was: "btn_connector_test_$i"
  - {id: connector_remove, per: connector, present: "conn_rows and page_open", effect: [{set: {conn_removal: none}}, {open: remove_connector}], was: "btn_connector_remove_$i"}
```

```yaml csd:parts
crossings: [adapters, dialog, at, wizard_error, act_result, connectors, tested]
parts:
  page:
    inputs: [adapters, detail, expanded, act_result, dialog, at, wizard_error, reload, restart]
    instances: [count, list, adapter, adapter_state, reauth_needed, detail, services, services_none, tools, tools_none, activity, reload_declined, reload_unknown, entry, poll, detail_entry, refresh, expand, reload, reauth, edit_config]
  sheets:
    inputs: [sheet, adapters, act_result, connectors, tested, conn_removal, dialog, remove, connector_remove]
    instances: [remove_adapter, remove_connector, remove_declined, remove_unknown, connector_remove_declined, connector_remove_unknown, remove, connector_remove]
  connectors:
    inputs: [connectors, tested, connector_test, adapters, dialog]
    instances: [connectors_section, connectors, connector, standing, grant, delegation, testing, test_result, connectors_entry, connector_test]
  wizard:
    inputs: [dialog, at, wizard_error, types, adapters, load, start, step, authorize, complete]
    instances: [add_menu, wizard, types, wizard_declined, wizard_unknown, nothing_found, manual_url, waiting, user_code, options, collected, config_field, signed_in, types_entry, add, skill_studio, import_skill, add_adapter, menu_cancel, wizard_close, wizard_back, wizard_dismiss, stop_sign_in, pick_setup, pick_load, discovered, rescan, sign_in, finish, apply, choose_next]
```

**Reading the blocks.**

*What is over the page.* `dialog` says whether the add menu or the wizard is
open. While either is, nothing on the page under it can be pressed
(`page_open`): the menu is an AlertDialog and the wizard a full dialog
(`AdapterWizardDialog`), and each closes before the page takes a press again.

*The list.* The screen asks for the list when it opens and every ten seconds
while it is drawn (`entry`, `poll`); Refresh asks again and is off while a read
is out, with `mobile.state_loading` as its reason. The header's count is drawn
only from a list that was read: before that, and after a read that failed, it
is an em dash. The `+` is offered unless the list's answer says this host has
no adapter routes. One adapter is modelled. Whether its row offers
Re-authenticate, and whether it says the adapter needs it, is the list's
`reauth`: `needed` draws the banner with its button, `offered` the row's own
button, `none` neither (RuntimeAdapterStatus `needs_reauth`, `has_auth_step`,
`adapters.py:198-206`).

*An open row.* Opening a row asks for its detail the first time
(`detail_entry`), and what the detail says is a block of its own, with `gone`
for an adapter that left between the list and the press. A reload the agent
made lets the held detail go, so the next open asks again (`drop: [detail]`).
Services and tools are drawn when the detail names some, and "None" only when
the detail was read and named none. The activity line is drawn only when the
answer has `metrics`, which the agent sends once the adapter has handled a
message or had an error (`adapters.py:841-854`).

*Reload and removal.* Each reads the list again whatever its outcome: after a
decline the list that offered it may be old, and after no answer it is not
known whether anything changed. Each outcome is one line (`act_result`), drawn
until the next reload, removal or refresh. The removal is confirmed (L6): no
route this screen calls puts the adapter back (the write's comment). No write
on this screen signs a row, so no family of CC's `manifests/transitions.json`
answers for its confirm; each confirm here follows from the write's
`way_back`, and is the card's own until CC rules on adapter management. The
reload takes one step, because a second reload restarts the adapter again; what a
reload does besides, in v3.0.13, is §6, item 8.

*Connectors.* The section is drawn once the list has an answer or has failed:
the Kotlin draws it under the list, the empty card and the error card, and not
while the first read is out (`AdaptersScreen.kt:162-229`). It asks once, when
first drawn. A test runs past its press (`connector_test`, `in_flight: true`):
while it is out the row says so and Test is off, with `mobile.setup_testing` as
its reason. Its three answers are told apart as §7 says, so a test the agent
says it skipped is drawn as not run, never as passed. A connector's removal is
confirmed like an adapter's, and a removal the agent made clears the test line.

*The wizard.* "Add adapter" opens the wizard on the catalog and asks for the
types (`add_adapter`). A type with a configuration wizard starts a session
(`pick_setup`); one without is loaded as it is (`pick_load`), and the wizard
closes once the agent loaded it. The answer of a session's call is the kind of
step it is on, named by the manifest's `step_type`: `discovery` (after the
scan the client runs at once, with what it found) or `discovery_empty` (it
found nothing), `oauth` (a sign-in in the browser), `device_auth` (a sign-in by
a code), `select` (with its options), `confirm` (the summary of what will be
applied), `input` (a form), and `finished` once the session is past its last
step. Those are the six step types a manifest may declare (CIRISAgent v3.0.13,
`schemas/runtime/manifest.py:211`), each a member of `at`, so a manifest step
this card cannot draw is a member it lacks, found when a run is planned rather
than on a device (CIRISHarness#94). No manifest in v3.0.13 declares a
`device_auth` step; it is drawn because the schema allows one. A press inside a session sends the step and lands on the next kind;
a press whose step finishes the session sends `complete` after it, which
applies the configuration, loads the adapter and saves it to start with the AI
assistant (`persist: true`). Re-authenticate and Edit open the wizard straight
on their adapter's session (`restart`). When that session does not start, the
wizard shows why and nothing else (`at = none`), and its X closes it. In a
session, Back returns to the catalog and asks for the types again, and X closes
the wizard. Neither is drawn while a sign-in is out.

*The sign-in.* `sign_in` sends the step with a callback address. The agent
answers with the provider's authorize address, which the client opens in the
browser, and the client reads the session until the step moves on
(`authorize`, `in_flight: true`). While it is out the wizard says it is waiting
(`waiting`) and offers one control, its Stop (`stop_sign_in`), which ends the
wait and closes the wizard; it leaves nothing on the agent that this screen can
see. On a `device_auth` step the same press asks the agent for a code: the
answer is the provider's verification address and the code to type there,
which the wizard draws while the sign-in is out (`user_code`), and the client
sends the step again until it moves on. The Kotlin draws this step as the
browser sign-in and cannot finish it (gap `device-auth-drawn-as-oauth`). A sign-in that moves the session past its last step applies nothing by
itself: the wizard says the sign-in is done (`signed_in`), and Apply sends
`complete` (`finish`). The registry refuses a write sent by the answer of a
write in flight (L12), so what is applied is sent at a press.

*Outcomes in the wizard.* `wizard_error` is what the wizard's last call came
to: `declined`, one line in the person's language, or `unknown`, no answer (a
5xx, or no sign-in within two minutes). After no answer the list is read again,
because a `complete` or a `load` with no answer may have added the adapter; a
session that did not start from the catalog reads the catalog again instead.

**What the model leaves out** (`CSD5.md` §6, and these):

* *One of each.* One adapter, one connector, one type and one discovered item
  are modelled, and an input step's fields are not tracked. The two sheets do
  not carry which row opened them. The Kotlin keeps a set of open rows and a
  detail per adapter (`expandedAdapterIds`, `adapterDetails`).
* *Time.* The list is asked when the screen opens and every ten seconds while
  it is drawn (`startPolling`, `POLL_INTERVAL_MS`). The sign-in's session is
  read every second for up to two minutes (`startOAuthPolling`), every two
  seconds by the dialog while it waits (`OAuthStepContent`), and once when the
  app comes back to the foreground (`checkOAuthOnResume`); each waits for its
  last answer, and one of these reads is open at a time (CIRISClient#647). The model has each as
  a read that may answer at any step, and the two minutes as the sign-in's
  `unknown`.
* *Writes in flight.* The model keeps two in flight, the sign-in and a
  connector's test. The Kotlin ignores a reload or a removal pressed while
  another is out, and turns Refresh off meanwhile (`operationInProgress`;
  `isLoading = isAdaptersLoading || adaptersOperationInProgress`, CIRISApp.kt).
  While any wizard call is out it draws a spinner and "Loading" in place of the
  wizard's content (`AdapterWizardDialog.kt:129-141`), so no press inside it can
  be made then.
* *A step is two calls.* The client sends the step and then reads the session
  for where it is (`handleStepResult`), and runs a discovery or select step it
  lands on at once with no data, for its scan or its options
  (`executeDiscoveryStepInternal`, `fetchSelectOptionsInternal`). The model has
  the pair as one write whose answer is the step the session landed on.
* *Where a session starts.* Re-authenticate starts the session at the
  adapter's sign-in step (`startStepId = authStepId`), Edit at the first. Both
  are `restart`, and its answer says where the session is.
* *Who may write.* Every write here needs ADMIN on the agent, and the wizard's
  also take the first-run setup session (`require_setup_or_admin`). The list and
  the detail need any session (`require_observer`); the connectors and the
  catalog need ADMIN. No read on this screen carries the caller's role, so the
  model has none: a 403 is a write's decline, and `admin_only` on the two reads
  that answer it.
* *What a row says.* The name, the type, the Running or Stopped chip, the
  banner's reason, the open row's configuration (`mobile.adapter_no_config`
  when it has none), the services and tools, the count of messages and errors.
  The model has that each is drawn, not what it says.
* *A select step's ticks.* The options are checkboxes the Kotlin starts from
  each option's `default_enabled`. The model sends what is ticked without
  tracking it (§8, question 2). The Kotlin turns the step's Next off while it
  has no options, which is not a state of the model: options that never came,
  or a step that offered none (gap `select-options-failure-spins`).
* *The menu's other two.* Skill Studio and Import skill leave this screen for
  screens with cards of their own.
* *The screen asking.* `entry`, `poll`, `detail_entry`, `connectors_entry` and
  `types_entry` are not presses. The tags derived for them
  (`btn_adapters_entry` and the rest) exist in no Kotlin and are never drawn.

The old tags, and what CSD/5 derives for them (`check_csd5.py --tags CSD-020`
prints the same):

| derived (this model) | the Kotlin today |
|---|---|
| `state_adapters_list` (value: the state) | none: no tag says which state the list is in (gap `list-state-not-said`) |
| `state_adapters_list__populated` | `adapters_list`: the list's scroll column, drawn whenever rows are held (`AdaptersScreen.kt:211-212`) |
| `state_adapters_list__empty`, `state_adapters_list__loading` | `adapters_empty`, `adapters_loading` (`:172`, `:200`) |
| `state_adapters_list__error`, `state_adapters_list__not_on_this_node` | `adapters_error`, `adapters_not_on_this_node` from `ReadFailureBlock(tagPrefix = "adapters")` while no rows are held (`:163`), and `adapters_refresh_error`, `adapters_refresh_not_on_this_node`, a line over the rows when some are (`:208`): one state each, merged |
| `state_adapters_list__idle`, `state_adapters_list__refused` | none |
| `stat_adapters_count` | none: the header's count is untagged (gap `header-drawn-unread`) |
| `row_adapters_adapter.<adapter>` | `adapters_row_<type>` (`:217`): one tag per adapter type, not per adapter (gap `rows-keyed-by-type`) |
| `btn_adapters_expand`, `btn_adapters_reload`, `btn_adapters_remove`, `btn_adapters_reauth`, `btn_adapters_edit_config` (each `.<adapter>`) | `btn_adapter_expand_<type>`, `btn_adapter_reload_<type>`, `btn_adapter_remove_<type>`, `btn_adapter_reauth_<type>` (the banner's and the row's, `:564`, `:788`), `btn_adapter_edit_config_<type>` |
| `txt_adapters_services`, `txt_adapters_tools`, `stat_adapters_activity` (each `.<adapter>`) | `adapters_services_<type>`, `adapters_tools_<type>`, `adapters_metrics_<type>` (`:664`, `:699`, `:740`) |
| `chip_adapters_adapter_state`, `txt_adapters_reauth_needed`, `txt_adapters_services_none`, `txt_adapters_tools_none` (each `.<adapter>`) | none: drawn and untagged (gap `row-lines-untagged`) |
| `state_adapters_detail.<adapter>` and its states | none: the detail's state is not kept (gap `detail-failure-drawn-as-none`) |
| `txt_adapters_reload_declined`, `txt_adapters_reload_unknown`, `txt_adapters_remove_declined`, `txt_adapters_remove_unknown` | none: the outcome is logged, not drawn (gap `act-outcomes-not-drawn`) |
| `sheet_adapters_remove_adapter` and its slots | `sheet_adapter_remove`, `adapter_remove_fact_1` to `_3`, `adapter_remove_note`, `btn_adapter_remove_confirm`, `btn_adapter_remove_cancel` (ConfirmSheet, `tagPrefix = "adapter_remove"`) |
| `btn_adapters_refresh` | the same name (`:118`) |
| `btn_adapters_add`, `card_adapters_add_menu`, `btn_adapters_skill_studio`, `btn_adapters_import_skill`, `btn_adapters_add_adapter`, `btn_adapters_menu_cancel` | `btn_add_menu` (`:138`); the menu itself untagged; `btn_skill_studio`, `btn_import_skill`, `btn_add_adapter`, `btn_add_menu_cancel` (`:270`, `:309`, `:348`, `:388`) |
| `card_adapters_connectors_section`; `state_adapters_connectors__loading`, `__error`, `__not_on_this_node`, `__refused`, `__empty` | `adapters_connectors`; `adapters_connectors_loading`, `_error`, `_not_on_this_node`, `_admin_only`, `_empty` (`AdapterConnectorsSection.kt`) |
| `state_adapters_connectors` itself, `__idle`, `__populated` | none (gap `connectors-tags-not-drawn`) |
| `row_adapters_connector`, `txt_adapters_standing`, `txt_adapters_grant`, `txt_adapters_delegation`, `txt_adapters_test_result` (each `.<connector>`) | `adapters_connector_<i>`, `adapters_connector_standing_<i>`, `adapters_connector_grant_<i>`, `adapters_connector_delegation_<i>`, `adapters_connector_test_result_<i>` |
| `txt_adapters_testing`, `txt_adapters_connector_remove_declined`, `txt_adapters_connector_remove_unknown` (each `.<connector>`) | none: a test in flight is a spinner under the result's tag, and a removal that did not happen is a line or a ReadFailureBlock under `adapters_connector_remove_<i>` (gap `connectors-tags-not-drawn`) |
| `btn_adapters_connector_test`, `btn_adapters_connector_remove` (each `.<connector>`) | `btn_connector_test_<i>`, `btn_connector_remove_<i>` |
| `sheet_adapters_remove_connector` and its slots | `sheet_connector_remove`, `connector_remove_fact_1` to `_3`, `connector_remove_note`, `btn_connector_remove_confirm`, `btn_connector_remove_cancel` |
| `card_adapters_wizard`; `state_adapters_types` and its states | none: the dialog and its catalog are untagged (gap `wizard-tags-not-drawn`) |
| `btn_adapters_wizard_close`, `btn_adapters_wizard_back`, `btn_adapters_wizard_dismiss` | `btn_wizard_close`, `btn_wizard_back` (one slot, by whether a session is open, `AdapterWizardDialog.kt:101-102`), `btn_wizard_dismiss` (`:115`) |
| `btn_adapters_pick_setup.<type>`, `btn_adapters_pick_load.<type>` | `item_adapter_type_<type>` for both (`:263`; gap `type-press-one-tag`) |
| `btn_adapters_discovered.<item>`, `input_adapters_manual_url` | `item_discovered_<id>` (`:694`), `input_manual_url` (`:664`) |
| `btn_adapters_sign_in` | `btn_oauth_sign_in` (`:967`) |
| `btn_adapters_stop_sign_in`, `txt_adapters_waiting` | none: while the sign-in waits, the frame's X (`btn_wizard_dismiss`) closes the wizard and stops it, and the waiting text is untagged |
| `txt_adapters_user_code` | none: a device sign-in's code is never drawn (gap `device-auth-drawn-as-oauth`) |
| `btn_adapters_choose_next` | `btn_wizard_next`, or `btn_wizard_complete` on the session's last step (`:1058`), merged |
| `btn_adapters_apply` | `btn_wizard_confirm` (`:514`) |
| `input_adapters_config_field.<field>` | `input_config_<name>` (`:763`, `:785`, `:831`, `:845`) |
| `btn_adapters_rescan`, `btn_adapters_finish`, `txt_adapters_nothing_found`, `txt_adapters_options`, `txt_adapters_collected`, `txt_adapters_signed_in`, `txt_adapters_wizard_declined`, `txt_adapters_wizard_unknown` | none ("Retry scan", the step's texts and the error line are untagged; Apply after a sign-in is not built) |
| `btn_adapters_entry`, `btn_adapters_poll`, `btn_adapters_detail_entry`, `btn_adapters_connectors_entry`, `btn_adapters_types_entry` | none, and none is drawn: they are the screen asking |

`btn_adapters_back` is the Kotlin's name and is drafted (below); `btn_submit_manual_url` is the one tag of these files that no block claims (the draft, below).

**The back arrow is a draft.** The fence below is not checked by the gate,
which reads only the `id:` it names. `AdaptersScreen` passes its arrow,
`btn_adapters_back`, as `ScreenTopBar`'s `navigationIcon`, and `ScreenTopBar`
drops `navigationIcon` inside the shell (`ui/shell/ScreenTopBar.kt:84-106`):
"two arrows meaning different things in the same corner". The shell wraps every
signed-in screen, this one included (CIRISApp.kt `showSidebar`, `:2590-2594`;
`LocalInsideShell provides true`, `:6503-6507`, `:6556-6560`), and its own
arrow leaves. So the Kotlin's arrow is never drawn, and its width guard
(`LocalIsCompactWindow`, which nothing provides) never matters. The fence names
the act so that its tag is accounted for. Deleting the arrow closes gap
`back-never-drawn`; then delete the fence too.

```yaml csd5-draft
acts:
  # AdaptersScreen.kt:91-112. Never drawn: ScreenTopBar drops navigationIcon inside the shell, and the shell wraps
  # this screen. The shell's own back leaves.
  - {id: back, effect: [{leave: true}]}
```

**Two presses are a draft.** The fence below is not checked by the gate either.
It holds two presses inside the wizard, with the text each sends.

*Why it is a draft.* Each is off until something is typed, and a disabled
Action names the sentence that says why (L5). "Connect" under a discovery step's
address field is off while the field is blank (`AdapterWizardDialog.kt:674-675`),
and an input step's Next or Complete is off until every field marked `*` is
filled (`:1102-1104`). No string of the English bundle says either. The keys the
fence names do not exist yet: `mobile.adapter_url_reason` ("Type the address
first.") and `mobile.adapter_step_required_reason` ("Fill in the fields marked
* first."). The gate refuses a `reason:` the bundle does not hold, and this card
does not write `reason: null`.

*Whose the mismatch is.* The client's. The bundle lacks both strings and the
Kotlin draws neither (gap `wizard-off-without-reason`).

*What moves it into the gated blocks.* Add the two strings to the bundle
through the translate lane. Then move the fence's `local:` into `csd:inputs`,
put its `manual_url` and `config_field` in place of the gated ones (which are
`untracked: true` there), add its two acts to `csd:acts`, and add `url`,
`value` and the two acts to the wizard part. The input step's button draws the
select step's two tags today (`:1099-1100`, `:1058`), which `choose_next`
claims; it needs its own before the merge.

```yaml csd5-draft
local:
  # What the person typed in a discovery step's address field, and in an input step's field (one is modelled, a
  # required one). The dialog keeps each while its step is drawn (`manualUrl`, `fieldValues`).
  url:   {type: text, lives_while: "dialog = wizard and at in [discovery, discovery_empty]"}
  value: {type: text, lives_while: "dialog = wizard and at = input"}
view:
  # In place of the gated manual_url and config_field.
  - {id: manual_url, primitive: Field, var: url, present: "in_wizard and at in [discovery, discovery_empty]", was: input_manual_url}
  - {id: config_field, primitive: Field, per: field, var: value, present: "in_wizard and at = input", was: "input_config_${field.name}"}
acts:
  # "Connect": the address typed, sent as the discovery step's answer (`submitManualUrl`).
  - id: submit_url
    present: "in_wizard and at in [discovery, discovery_empty]"
    enabled: "url != blank"
    reason: mobile.adapter_url_reason
    effect:
      - {set: {wizard_error: none}}
      - issue: step
        on_ok:
          discovery:       [{set: {at: discovery}}]
          discovery_empty: [{set: {at: discovery_empty}}]
          oauth:           [{set: {at: oauth}}]
          device_auth:     [{set: {at: device_auth}}]
          select:          [{set: {at: select}}]
          confirm:         [{set: {at: confirm}}]
          input:           [{set: {at: input}}]
          finished:
            - issue: complete
              on_ok:      [{set: {dialog: closed}}, {ask: adapters}]
              on_refused: [{set: {wizard_error: declined}}, {ask: adapters}]
              on_fail:    [{set: {wizard_error: unknown}}, {ask: adapters}]
        on_refused: [{set: {wizard_error: declined}}]
        on_fail:    [{set: {wizard_error: unknown}}, {ask: adapters}]
    was: btn_submit_manual_url
  # "Next", or "Complete" on the session's last step: the fields, sent as the input step's answer (`submitWizardStep`).
  - id: submit_form
    present: "in_wizard and at = input"
    enabled: "value != blank"
    reason: mobile.adapter_step_required_reason
    effect:
      - {set: {wizard_error: none}}
      - issue: step
        on_ok:
          discovery:       [{set: {at: discovery}}]
          discovery_empty: [{set: {at: discovery_empty}}]
          oauth:           [{set: {at: oauth}}]
          device_auth:     [{set: {at: device_auth}}]
          select:          [{set: {at: select}}]
          confirm:         [{set: {at: confirm}}]
          input:           [{set: {at: input}}]
          finished:
            - issue: complete
              on_ok:      [{set: {dialog: closed}}, {ask: adapters}]
              on_refused: [{set: {wizard_error: declined}}, {ask: adapters}]
              on_fail:    [{set: {wizard_error: unknown}}, {ask: adapters}]
        on_refused: [{set: {wizard_error: declined}}]
        on_fail:    [{set: {wizard_error: unknown}}, {ask: adapters}]
```

*What the draft says.* Each press sends what was typed as the step's answer
and lands where the step's other presses land. A field left blank is not sent:
the press is off, and the line under it says why. The step's `sends` stays
empty in the gated `step` write, so merging the fence also means the write
names what it sends (`url` from the address field, `value` from the form) and
the two Fields stop being untracked.

**Why four parts.** The card's whole state space is the product the gate prints,
about 4.0 × 10^16, so it is walked as four parts (`FSD/CSD5.md` §7.2) that meet
only at their crossings: the list's read, `dialog`, `at`, `wizard_error`,
`act_result`, the connectors' read and `tested`. The page holds the list, the
rows, the detail, the reload and the two presses that open the wizard from a
row, which is why `restart`, `at` and `wizard_error` are among its inputs; the
sheets hold both ConfirmSheets and the presses that open them, since a sheet
slot puts every sheet and its openers in one part; the connectors hold their
section, its read and the test; the wizard holds the menu, the catalog, every
step and the sign-in. Each part walks the others' changes as free steps. The
gate walks 73,074 states in all (page 37,440, sheets 20,082, wizard 10,368,
connectors 5,184); TLC is run on the modules `--write-tla` regenerates from
these blocks.

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than what §2 and
§2.1 say, with a pattern that holds while it is so. `check_csd_code_gaps.py`
fails when an entry's pattern stops holding, so closing a gap means deleting its
entry in the same commit.

```yaml csd:code_gaps
- id: list-state-not-said
  card: 'the list''s block says its state in a tag of its own (state_adapters_list, with __idle, __loading, __error, __refused, __not_on_this_node, __empty and __populated)'
  code: 'no tag says the state: adapters_list is the scroll column, drawn whenever rows are held, while a re-read is out and after one failed too, and a failed read is two tags (adapters_error, adapters_refresh_error) by whether rows are held'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AdaptersScreen.kt
  open_until: '"state_adapters_list"'
- id: refresh-keeps-rows
  card: 'while a read of the list is out the block is loading (state_adapters_list__loading), whatever an earlier read listed: the model''s `ask` drops the old answer first (CSD/5 L3)'
  code: 'adaptersBody() puts held rows before isLoading, so while Refresh''s read is out the rows stay drawn and pressable and only the disabled Refresh says a read is out; adapters_loading is drawn only while no rows are held. Keeping the rows is the better screen; the model cannot say so, as for the timed read (poll-keeps-answer)'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AdaptersScreen.kt
  open_while: 'adapterCount > 0 -> AdaptersBody\.LIST\s*\n\s*isLoading -> AdaptersBody\.LOADING'
  blocked_on: 'CIRISConstitution: a read that keeps its answer cannot be written in CSD/5 yet'
- id: failed-reread-keeps-rows
  card: 'a read of the list that failed is the error block (state_adapters_list__error) and draws no rows: the model''s failed read holds no answer'
  code: 'fetchAdaptersInternal keeps the rows when a read fails, so with rows held a failed read, timed or pressed, leaves them drawn and pressable under a ReadFailureBlock line (adapters_refresh_error, adapters_refresh_not_on_this_node). The code is right for a timed read; the model cannot say so (as poll-keeps-answer)'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AdaptersScreen.kt
  open_while: 'tagPrefix = "adapters_refresh"'
  blocked_on: 'CIRISConstitution: a read that keeps its answer cannot be written in CSD/5 yet'
- id: poll-keeps-answer
  card: 'the 10 s read is an `ask`, and the model''s `ask` drops the old answer first (CSD/5 L3): as modelled the rows go and the block is loading on every timed read'
  code: 'startPolling asks every POLL_INTERVAL_MS (10 s) through fetchAdaptersInternal, which sets no loading, so the last rows, or the last failure, stay drawn while the read is out and Refresh stays on; the answer replaces them. The code is right for a timed read; the model cannot say so (CSD5 section 6, as CSD-005, CSD-016 and CSD-084 have it)'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/AdaptersViewModel.kt
  open_while: 'pace\.pause\(POLL_INTERVAL_MS\)\s*\n\s*try \{\s*\n\s*fetchAdaptersInternal\(\)'
  blocked_on: 'CIRISConstitution: a timed read that keeps its answer cannot be written in CSD/5 yet'
- id: owners-stop-drawn-as-failed
  card: 'the owner''s stop is the list''s `refused`, a 423 whose detail.kind says so, drawn with notice.stop.text (state_adapters_list__refused); on the detail and the catalog it is their `refused`, and on a write its decline'
  code: 'listAdapters throws RuntimeException("API error: HTTP <status>") for every status that is not a success, and ReadFailure.of reads that as Failed unless it says 404: a 423 draws "Couldn''t read this". getAdapterDetails, getLoadableAdapters and the wizard''s calls throw a sentence with the status the same way, and the connectors read a 423 as Failed (gap connector-answers-misread)'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: '(?s)override suspend fun listAdapters\(\): AdaptersListData \{.{0,900}?throw RuntimeException\("API error: HTTP \$\{response\.status\}"\)'
- id: header-drawn-unread
  card: 'the header''s count (stat_adapters_count) is drawn only from a list that was read, and is an em dash before that and after a read that failed (L4); whether the read worked is the list''s block, and the header has no word of its own for it'
  code: 'AdapterStatusHeader draws "<n> adapters" from the held rows, so "0 adapters" before the first answer and the old count after a failed read, and "Connected" or "Disconnected" from isConnected, which starts false, so "Disconnected" is drawn before anything was asked; neither is tagged'
  issue: 'CIRISClient#707'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AdaptersScreen.kt
  open_while: 'text = "\$adapterCount \$\{localizedString\("mobile\.nav_adapters"\)\.lowercase\(\)\}"'
- id: detail-failure-drawn-as-none
  card: 'the open row''s detail is a block of its own (state_adapters_detail): loading while it is out, error when it failed, refused while the owner''s stop stands, gone for an adapter that left; "None" under services or tools only when the detail was read and named none (L3)'
  code: 'fetchAdapterDetails catches every failure and only logs it, so the open row draws "None" under Services and Tools, as if the AI assistant had named none, while the read is out and after it failed, refused or found the adapter gone; it is asked again only when the row is closed and opened'
  issue: 'CIRISClient#707'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/AdaptersViewModel.kt
  open_while: '// Don''t throw - just log and leave details unavailable'
- id: detail-kept-after-reload
  card: 'a reload the AI assistant made lets the held detail go (`drop: [detail]`), so the next open of the row asks again'
  code: 'toggleExpanded asks only while no detail is held for the adapter, and reloadAdapter leaves the held detail as it is: after a reload the open row keeps the services, tools and counts read before it'
  issue: 'CIRISClient#707'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/AdaptersViewModel.kt
  open_while: '(?s)fun reloadAdapter\(adapterId: String\) \{(?:(?!_adapterDetails|fetchAdapterDetails)(?!\n    \}\n).)*\n    \}\n'
- id: act-outcomes-not-drawn
  card: 'what the last reload or removal came to is one line on the page (txt_adapters_reload_declined, txt_adapters_reload_unknown, txt_adapters_remove_declined, txt_adapters_remove_unknown), in the person''s language, until the next reload, removal or refresh'
  code: 'reloadAdapter and removeAdapter put the outcome in statusMessage, which CIRISApp only logs ("[Screen.Adapters] Status: ...") and AdaptersScreen never receives: a reload or a removal the AI assistant declined, or that got no answer, looks like nothing happened. The texts it holds also carry the agent''s English sentence ("Failed to reload adapter: {error}")'
  issue: 'CIRISClient#707'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AdaptersScreen.kt
  open_until: '(?s)\A(?=.*txt_adapters_reload_declined)(?=.*txt_adapters_reload_unknown)(?=.*txt_adapters_remove_declined)(?=.*txt_adapters_remove_unknown)'
- id: act-failure-not-reread
  card: 'a reload or a removal reads the list again whatever its outcome: applied, declined or unknown'
  code: 'reloadAdapter and removeAdapter read the list again only after an answer that parsed; a refused status (400, 403, 404, 423), a 5xx or no answer throws, and the catch reads nothing, so the list keeps what it showed before the press'
  issue: 'CIRISClient#707'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/AdaptersViewModel.kt
  open_while: '(?s)fun (?:reload|remove)Adapter\(adapterId: String\) \{(?:(?!\n    \}\n).)*?// Refresh the list\s*\n\s*fetchAdaptersInternal\(\)\s*\n\s*\} catch \(e: Exception\) \{(?:(?!fetchAdaptersInternal)(?!\n    \}\n).)*\n    \}\n'
- id: refresh-off-without-reason
  card: 'Refresh is off while a read of the list is out, and the sentence that says why is drawn with it (mobile.state_loading, L5)'
  code: 'the IconButton is enabled = !isLoading and draws only its icon; isLoading is also true while a reload or a removal is out (CIRISApp.kt), which no sentence says either'
  issue: 'CIRISClient#700'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AdaptersScreen.kt
  open_until: 'mobile\.state_loading'
- id: test-off-without-reason
  card: 'a connector''s Test is off while its test is out, and the sentence that says why is drawn with it (mobile.setup_testing, L5)'
  code: 'the Test button is enabled = !testing, and while the test is out the row draws a glyph with no words where the result goes'
  issue: 'CIRISClient#707'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AdapterConnectorsSection.kt
  open_until: 'mobile\.setup_testing'
- id: rows-keyed-by-type
  card: 'one row per adapter, tagged by the adapter (row_adapters_adapter.<adapter>), so two adapters of one type are two rows a flow can tell apart'
  code: 'the row and every control on it are tagged by the adapter''s type (adapters_row_${adapter.type.lowercase()}, btn_adapter_reload_$key and the rest): two adapters of one type draw the same tags'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AdaptersScreen.kt
  open_while: '"adapters_row_\$\{adapter\.type\.lowercase\(\)\}"'
- id: row-words-in-code
  card: 'every word on a row is a string of the bundle, in the person''s language'
  code: 'the row writes "Re-auth needed", "<n> msgs" and "<n> errors" in English in the Kotlin'
  issue: 'CIRISClient#707'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AdaptersScreen.kt
  open_while: '"Re-auth needed"|\} msgs"|\} errors"'
- id: row-lines-untagged
  card: 'the row''s state chip (chip_adapters_adapter_state), the banner that says it needs signing in again (txt_adapters_reauth_needed), the open row''s "None" lines (txt_adapters_services_none, txt_adapters_tools_none) and the add menu (card_adapters_add_menu) carry their tags'
  code: 'each is drawn and none is tagged, so a flow cannot tell which state a row is in, or that the menu is open'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AdaptersScreen.kt
  open_until: '(?s)\A(?=.*chip_adapters_adapter_state)(?=.*txt_adapters_reauth_needed)(?=.*txt_adapters_services_none)(?=.*txt_adapters_tools_none)(?=.*card_adapters_add_menu)'
- id: connector-answers-misread
  card: 'the owner''s stop (a 423 with detail.kind) is the connectors read''s `refused`, and a test''s or a removal''s decline; a test''s or a removal''s 404 "Connector <id> not found" is its decline (the connector left the list)'
  code: 'agentReadOf reads every 404 as NotOnThisNode and every status but 2xx and 403 as Failed: a 423 draws "Couldn''t read this" on the section or under the row, and a test or a removal of a connector that left draws "This isn''t available here"'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/AgentRead.kt
  open_while: 'status == 404 -> AgentRead\.Failed\(ReadFailure\.NotOnThisNode\("HTTP 404"\)\)|\A(?!(?s:.*)\b423\b)'
- id: connector-removal-words
  card: 'a removal the AI assistant declined is one line under the row, saying it was not removed (txt_adapters_connector_remove_declined)'
  code: 'a 403 on a removal draws adapters.connectors_admin_only, "Only this AI assistant''s administrators can see its connectors.", which is about seeing them and does not say the connector is still there'
  issue: 'CIRISClient#707'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AdapterConnectorsSection.kt
  open_while: 'AgentRead\.AdminOnly -> Text\(localizedString\("adapters\.connectors_admin_only"\)'
- id: connectors-reread-on-reentry
  card: 'the connectors section asks for the list once, when it is first drawn, and again after a test or a removal'
  code: 'CIRISApp asks in a LaunchedEffect(Unit) inside the section, so it asks again each time the section enters composition: each time the list''s body changes between the rows, the empty card and the error card (three call sites), and each time the section scrolls back into the list; each ask draws the loading block first'
  issue: 'CIRISClient#707'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 'LaunchedEffect\(Unit\) \{ connectorsVm\.load\(\) \}'
- id: connectors-tags-not-drawn
  card: 'the connectors block says its state (state_adapters_connectors), a test in flight is a line of its own (txt_adapters_testing), and a removal that did not happen is a line in the person''s language (txt_adapters_connector_remove_declined, txt_adapters_connector_remove_unknown)'
  code: 'no tag says the block''s state; a test in flight is a glyph under the result''s tag; a removal that did not happen is the admin-only line or a ReadFailureBlock under adapters_connector_remove_<i>, which shows the failure''s English detail'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AdapterConnectorsSection.kt
  open_until: '(?s)\A(?=.*"state_adapters_connectors")(?=.*txt_adapters_testing)(?=.*txt_adapters_connector_remove_declined)(?=.*txt_adapters_connector_remove_unknown)'
- id: types-pending-not-drawn
  card: '"Add adapter" opens the wizard at once, and its catalog block is loading while the types are asked (state_adapters_types__loading)'
  code: 'addAdapter opens the dialog only after the types answered (_showWizardDialog is set after getLoadableAdapters returns): while the read is out the menu has closed and nothing is drawn, and + and Add adapter can be pressed again, asking a second time'
  issue: 'CIRISClient#707'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/AdaptersViewModel.kt
  open_while: '_loadableAdapters\.value = adapters\s*\n\s*_showWizardDialog\.value = true'
- id: types-failure-words
  card: 'the catalog block says what its read came to: error, refused (the owner''s stop, or admin-only), not_on_this_node, empty, in the person''s language'
  code: 'every failure of the types read is one English sentence with the status in it, "Failed to load adapters: Failed to fetch loadable adapters: <status>", drawn alone in the dialog; a 403 for a caller below ADMIN reads the same'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/AdaptersViewModel.kt
  open_while: '"Failed to load adapters: \$\{e\.message\}"'
- id: wizard-errors-in-code
  card: 'what a wizard call came to is one line in the person''s language: declined (txt_adapters_wizard_declined) or unknown (txt_adapters_wizard_unknown)'
  code: 'the view model writes its own English around the exception''s message ("Failed to start wizard: ...", "Failed to start re-authentication: ...", "Failed to select item: ...", "Failed to submit URL: ...", "Failed to submit step: ...", "Failed to get OAuth URL from server: ...", "OAuth initiation failed: ...", "OAuth authentication timed out. Please try again.") and the dialog draws it as it is; a decline and no answer read alike'
  issue: 'CIRISClient#707'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/AdaptersViewModel.kt
  open_while: '"Failed to start wizard: \$\{e\.message\}"|"Failed to start re-authentication: \$\{e\.message\}"|"Failed to submit step: \$\{e\.message\}"|"OAuth authentication timed out\. Please try again\."'
- id: step-refusal-not-drawn
  card: 'a step the AI assistant did not take (a 200 with success false and its error: "Session not found", "Session expired", a field it would not accept) is the wizard''s declined line, and the session stays where it was'
  code: 'handleStepResult never reads the step''s success or error: it reads the session again and draws whatever step it is on, so a step the AI assistant refused looks like a press that did nothing'
  issue: 'CIRISClient#707'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/AdaptersViewModel.kt
  open_until: 'result\.error\b'
- id: complete-failure-cleared
  card: 'a `complete` the AI assistant declined (success false, "Configuration validation or application failed") or that got no answer keeps the wizard open with its line (wizard_error declined or unknown), and the list is read again'
  code: 'the client reads complete''s success only to log it and then closes the wizard; when complete throws, it sets "Failed to apply configuration: ..." and calls closeWizard, which clears it at once. Either way the wizard closes as if the adapter were added'
  issue: 'CIRISClient#707'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/AdaptersViewModel.kt
  open_while: '(?s)val completeResult = apiClient\.completeAdapterConfiguration\((?:session|updatedSession)\.sessionId\)\s*\n\s*logInfo\(method, "Config applied: success=\$\{completeResult\.success\}, message=\$\{completeResult\.message\}"\)\s*\n\s*\} catch|_wizardError\.value = "Failed to apply configuration: \$\{e\.message\}"\s*\}\s*closeWizard\(\)'
- id: select-options-failure-spins
  card: 'a select step is drawn with its options (at = select); options that do not come are the wizard''s unknown line, and a step that offers none says so'
  code: 'fetchSelectOptionsInternal only logs a failure, and keeps an empty answer as no options; with no options the step draws a spinner for ever and its Next is off with no sentence, and the person can only go back or close'
  issue: 'CIRISClient#707'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/AdaptersViewModel.kt
  open_while: '\} catch \(e: Exception\) \{\s*\n\s*logError\(method, "Failed to fetch select options: \$\{e\.message\}"\)\s*\n\s*\}|logInfo\(method, "No select options returned"\)\s*\n\s*\}'
- id: edit-config-opens-nothing
  card: 'Edit on an open row opens the wizard on that adapter''s session at once (edit_config: dialog = wizard)'
  code: 'editAdapterConfig only calls startWizard, which never sets _showWizardDialog: an Edit that starts draws nothing, and the next "Add adapter" opens the wizard on that session in place of the catalog (the dialog draws a held session first); only an Edit that fails is seen, through its error'
  issue: 'CIRISClient#707'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/AdaptersViewModel.kt
  open_while: '(?s)\A(?=.*fun editAdapterConfig\(adapterType: String\) \{\s*val method = "editAdapterConfig"\s*logInfo\([^\n]*\)\s*// Re-use existing wizard flow\s*startWizard\(adapterType\)\s*\})(?=.*fun startWizard\(adapterType: String\) \{(?:(?!_showWizardDialog)(?!\n    \}\n).)*\n    \}\n)'
- id: back-does-not-stop-sign-in
  card: 'while a sign-in is out the wizard offers its Stop and nothing else (stop_sign_in ends the wait and closes the wizard); Back and X are drawn only when no sign-in is out'
  code: 'Back stays drawn while the sign-in waits, and wizardBack only clears the session and the error: it does not cancel the poll, which runs on for up to two minutes and then sets "OAuth authentication timed out", drawn over the catalog long after the person went back (the dialog stays open after Back; only closeWizard cancels the poll)'
  issue: 'CIRISClient#707'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/AdaptersViewModel.kt
  open_while: '(?s)fun wizardBack\(\) \{(?:(?!oauthPollJob)(?!\n    \}\n).)*\n    \}\n'
- id: back-keeps-held-types
  card: 'Back in a session returns to the catalog and asks for the types again (wizard_back drops types; types_entry asks)'
  code: 'wizardBack keeps the types held from the last ask and asks nothing: back from a session opened from the catalog draws the old catalog, and back from a session opened from a row (Re-authenticate), where no types are held, draws "Unable to load adapter types" with only the X'
  issue: 'CIRISClient#707'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/AdaptersViewModel.kt
  open_while: '(?s)fun wizardBack\(\) \{(?:(?!_loadableAdapters)(?!\n    \}\n).)*\n    \}\n'
- id: sign-in-completes-without-press
  card: 'a sign-in that moves the session past its last step applies nothing by itself: the wizard says the sign-in is done (txt_adapters_signed_in) and Apply sends complete (finish, btn_adapters_finish)'
  code: 'onOAuthStepAdvanced sends complete as soon as the poll sees the session past its last step, with no press, and closes the wizard; Apply after a sign-in is not built'
  issue: 'CIRISClient#707'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/AdaptersViewModel.kt
  open_while: '(?s)private suspend fun onOAuthStepAdvanced\(.{0,900}?completeAdapterConfiguration\(updatedSession\.sessionId\)'
- id: device-auth-drawn-as-oauth
  card: 'a device_auth step (at = device_auth) is a sign-in by a code: Sign in sends the step with the device''s address (portal_url), draws the user_code and the verification address the AI assistant answers (txt_adapters_user_code) while it waits, and sends the step again with poll true until the AI assistant says complete'
  code: 'the dialog draws device_auth as the browser sign-in (OAuthStepContent); initiateOAuthStep sends only callback_base_url, and executeConfigurationStep reads only data.oauth_url, so the AI assistant''s answer is drawn as "Failed to get OAuth URL from server": with no portal_url sent it is success false "No portal_url provided" (adapter_configuration/service.py:599-605), and were one sent it would be verification_uri and user_code (:614-628), with no oauth_url"; the code is never drawn, and the poll reads the session, never sending the step with poll true, which is the only call that moves a device_auth step on (:561-596)'
  issue: 'CIRISClient#707'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/AdapterWizardDialog.kt
  open_while: '"oauth", "device_auth" -> \{\s*\n\s*// OAuth / device auth step\s*\n\s*OAuthStepContent\('
- id: type-press-one-tag
  card: 'a type with a configuration wizard and one that loads as it is are two presses with two tags (btn_adapters_pick_setup.<type>, btn_adapters_pick_load.<type>)'
  code: 'both are one card tagged item_adapter_type_<type>, which starts a session or loads the adapter by requires_configuration; a flow cannot tell from the tag which it presses'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/AdapterWizardDialog.kt
  open_until: 'btn_adapters_pick_load'
- id: wizard-tags-not-drawn
  card: 'the wizard (card_adapters_wizard), its catalog block (state_adapters_types), its outcome lines, the step texts (txt_adapters_nothing_found, txt_adapters_waiting, txt_adapters_options, txt_adapters_collected, txt_adapters_signed_in) and the presses Retry scan, Stop and Apply after a sign-in (btn_adapters_rescan, btn_adapters_stop_sign_in, btn_adapters_finish) carry their tags'
  code: 'the dialog, the catalog''s states, the error line, the step texts and "Retry scan" are untagged; Stop is the frame''s X (btn_wizard_dismiss); Apply after a sign-in is not built (gap sign-in-completes-without-press)'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/AdapterWizardDialog.kt
  open_until: '(?s)\A(?=.*card_adapters_wizard)(?=.*"state_adapters_types")(?=.*txt_adapters_wizard_declined)(?=.*txt_adapters_wizard_unknown)(?=.*txt_adapters_nothing_found)(?=.*txt_adapters_waiting)(?=.*txt_adapters_options)(?=.*txt_adapters_collected)(?=.*txt_adapters_signed_in)(?=.*btn_adapters_rescan)(?=.*btn_adapters_stop_sign_in)(?=.*btn_adapters_finish)'
- id: wizard-off-without-reason
  card: 'Connect under a discovery step''s address, and an input step''s Next or Complete, are off until something is typed, and the sentence that says why is drawn with each (L5; the draft fence in §2.1)'
  code: 'Connect is enabled = manualUrl.isNotBlank() && !isLoading and the input step''s button is off until every required field is filled, each with no sentence; the bundle has no string for either'
  issue: 'CIRISClient#707'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/AdapterWizardDialog.kt
  open_until: '(?s)\A(?=.*mobile\.adapter_url_reason)(?=.*mobile\.adapter_step_required_reason)'
- id: back-never-drawn
  card: 'the screen draws no back arrow of its own; the shell''s arrow leaves it'
  code: 'AdaptersScreen passes a back IconButton tagged btn_adapters_back as navigationIcon, which ScreenTopBar drops inside the shell, and the shell wraps this screen: the button is never drawn'
  issue: 'CIRISClient#734'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AdaptersScreen.kt
  open_while: 'testableClickable\("btn_adapters_back"\)'
- id: wizard-submit-runs-while-greyed
  card: 'a step of the adapter wizard is sent once, and only when its required fields are filled'
  code: 'only the button gets `enabled`, so its test modifier''s own press stays on: the keyboard, a mouse on the control''s rim and the test server''s /click run it while it is greyed (a touch does not). The wizard''s five send buttons (btn_wizard_confirm, btn_wizard_next, btn_wizard_complete, btn_submit_manual_url, btn_oauth_sign_in) then send the step again or too early; AdaptersViewModel.submitWizardStep has no guard'
  issue: 'CIRISClient#629'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/AdapterWizardDialog.kt
  open_while: 'testableClickable\("btn_wizard_confirm"\) \{'
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| the adapter list | `GET /v1/system/adapters` | CIRISAgent (`adapters.py:164`) | live — on a device with no AI assistant `listAdapters` does not ask and throws `RouteNotOnThisHost` (`CIRISApiClient.kt:10983`), rendered `adapters_not_on_this_node` |
| one adapter's detail | `GET /v1/system/adapters/{adapter_id}` | CIRISAgent (`adapters.py:807`) | live |
| what may be added | `GET /v1/system/adapters/loadable` | CIRISAgent | live (`adapters.py:595`) — **not node-skipped; 404s on a node with no AI assistant attached** |
| every adapter module type | `GET /v1/system/adapters/types` | CIRISAgent (`adapters.py:237`) | live, **wired and unreached** — `getModuleTypes` (`CIRISApiClient.kt:11158`) has no caller |
| the ones with a config wizard | `GET /v1/system/adapters/configurable` | CIRISAgent (`adapters.py:533`) | live, **wired and unreached** — `getConfigurableAdapters` (`CIRISApiClient.kt:11213`) has no caller; `loadable` (above) is what the card reads |
| what survives a restart | `GET /v1/system/adapters/persisted` · `DELETE /v1/system/adapters/{adapter_type}/persisted` | CIRISAgent (`adapters.py:273, 315`) | live, **not called** — the card cannot say which loaded adapters will come back after a restart, or stop one from coming back |
| discovered adapters with eligibility | `GET /v1/system/adapters/available` | CIRISAgent (`adapters.py:368`) | live, **not called** |
| install a missing adapter's dependencies | `POST /v1/system/adapters/{adapter_name}/install` | CIRISAgent (`adapters.py:395`) | live, **not called** |
| re-check eligibility after installing | `POST /v1/system/adapters/{adapter_name}/check-eligibility` | CIRISAgent (`adapters.py:487`) | live, **not called** — so an ineligible adapter has no path to becoming eligible from this card |
| load one | `POST /v1/system/adapters/{adapter_type}` | CIRISAgent (`adapters.py:882`) | live |
| reload one | `PUT /v1/system/adapters/{adapter_id}/reload` | CIRISAgent (`adapters.py:1013`) | live — **also called from LLM settings (CSD-021)**, a second door on purpose (§3.1) |
| remove one | `DELETE /v1/system/adapters/{adapter_id}` | CIRISAgent (`adapters.py:948`) | live, behind the removal sheet (`sheet_adapter_remove` today) — **also called from LLM settings (CSD-021)**, a second door on purpose (§3.1) |
| start the wizard | `POST /v1/system/adapters/{adapter_type}/configure/start` | CIRISAgent | live (`adapter_config.py:258`) |
| one wizard step | `POST /v1/system/adapters/configure/{session_id}/step` | CIRISAgent | live (`adapter_config.py:395`) |
| session status | `GET /v1/system/adapters/configure/{session_id}` | CIRISAgent | live (`adapter_config.py:325`) |
| finish | `POST /v1/system/adapters/configure/{session_id}/complete` | CIRISAgent | live (`adapter_config.py:656`) |
| OAuth return (browser) | `GET /v1/system/adapters/configure/{session_id}/oauth/callback` | CIRISAgent | live, **unauthenticated** — `state` must equal `session_id` (`adapter_config.py:486`, checked at `:525`) |
| OAuth return (deep link) | `GET /v1/system/adapters/oauth/callback` | CIRISAgent | live; generic across providers, `state` carries `provider:session_id` (`adapter_config.py:568`, split at `:610-611`) |
| the scope the adapter runs under | — **unconfirmed** | CIRISAgent | blocks `building` for `adapters_receipt_scope` |
| the OAuth scopes being granted | — **unconfirmed** | CIRISAgent | blocks `building` for `wizard_oauth_scope` |
| connectors — the list (§7) | `GET /v1/connectors` | CIRISAgent (`routes/connectors.py:328`) | live; **admin only** (`:341-345`) — `listConnectors`, called from `AdapterConnectorsViewModel` |
| connectors — test one (§7) | `POST /v1/connectors/{connector_id}/test` | CIRISAgent (`connectors.py:405`) | live; admin only — a failed test is HTTP 200 with `success: false`; a "skipped"/"(simulated)" success is drawn as **did not run** |
| connectors — remove one (§7) | `DELETE /v1/connectors/{connector_id}` | CIRISAgent (`connectors.py:548`) | live; admin only; irreversible, behind the three-fact ConfirmSheet — removes the route's record only (`:583-585`) |
| connectors — register (§7) | `POST /v1/connectors/sql` | CIRISAgent (`connectors.py:199`) | live, **not called** — the SQL adapter's wizard is the add door; a second form for the same credential is a duplicate |
| connectors — update (§7) | `PATCH /v1/connectors/{connector_id}` | CIRISAgent (`connectors.py:481`) | live, **not called** — `enabled` is a flag nothing that uses the connection reads (`:519-521`) |

Agent routes are read from CIRISAgent v3.0.13 (`v3.0.13-stable`, `bd6021b`):
`routes/system/adapters.py`, `routes/system/adapter_config.py` and
`routes/connectors.py` under `ciris_engine/logic/adapters/api/`. On CIRISServer
v0.7.5 none of these is served by the server itself: each reaches the agent
through the node's fallback for what it does not serve
(`src/compose.rs:1612-1627`; `/v1/connectors` is also one of the agent's
declared prefixes, `src/brain_fold.rs:22-37`), or is answered with the
plain-text 502 of `src/proxy.rs:167` when the agent does not answer.

### 3.1 The other doors to these routes, and why each is one

The route gate lists four adapter writes that another card also makes. Each
pair is one act with two doors, decided rather than drifted into:

| route | other card | why it is a second door, not a second card |
|---|---|---|
| `DELETE /v1/system/adapters/{id}`, `PUT …/{id}/reload` | LLM settings (CSD-021) | That card lists only the adapters whose `services_registered` includes `LLM`, so a person fixing "what is my agent thinking with" need not find the brain's adapter among the channels. Same act, narrower list; it keeps those two controls and grows no others. **This card owns adapter management** — load, configure, re-authorise and every adapter. CSD-021 §3 records the same agreement from its side. |
| `POST …/{adapter_type}/configure/start`, `…/configure/{session}/step`, `…/configure/{session}/complete` | Setup (CSD-082, the with-AI first run) | The same wizard, run once during setup to give a new agent its first channel. Setup is a one-way path that ends; this card is where the channel is changed afterwards. Neither lists or removes the other's adapters. |
| `POST /v1/system/adapters/{adapter_type}` | Data management (CSD-039) | `DataManagementViewModel.enableAccordMetrics` loads exactly one adapter, `ciris_accord_metrics` with `consent_given: true` and `persist: true`, as the act of opting in — it is a consent control that happens to be carried by an adapter load. That card loads that one type and manages nothing; this card is where it is then seen, and removed. The route is uncited on CSD-039 (its owner's gap, in the baseline). |

**Nothing under `/v1/system/adapters` is the node's own.** CIRISServer
v0.7.5's route literals in `src/` under `/v1/system` are `data/reset-account`,
`data/wipe-signing-key`, `health`, `local-shutdown`,
`runtime/reasoning-stream` and `verify-status`. A node with an AI assistant
folded in passes every adapter and connector route to it (§3, the note under
the table); a node with none answers each of them with a bare 404, which the
card draws as `not_on_this_node`, never as `empty`.

## 4. Flow (how)

More › This AI assistant › Adapters (`destination_more`, `nav_more_agent`,
`nav_epistemic_adapters`), on a device with an AI assistant that has at least
one adapter loaded. No flow drives this screen yet (**Flow** above, and the
connectors' draft in §7); these are the steps one would write, in today's
tags, with the card's own tag where the code draws none.

```yaml
expect:
  state: populated
  count: {of: "adapters_row_*", min: 1}
  visible: [btn_adapters_refresh, btn_add_menu]
```

Expand a row with `btn_adapter_expand_<type>` (a row is keyed by its type
today, gap `rows-keyed-by-type`).

```yaml
expect:
  visible: [adapters_services_discord, adapters_tools_discord, adapters_metrics_discord]
```

Add one: `btn_add_menu`, then `btn_add_adapter`, then a type
(`item_adapter_type_<type>`), and the wizard opens on its first step.

```yaml
expect:
  visible: [btn_wizard_back, btn_wizard_dismiss]
  absent: [btn_wizard_close]
```

On an adapter that signs in elsewhere (Home Assistant), the sign-in step.

```yaml
expect:
  visible: [btn_oauth_sign_in, "proposed:wizard_oauth_scope"]
```

**That step fails today, and until CIRISAgent#1211**: no route says what the
sign-in grants (§3, §6 item 6).

With the owner's stop standing (CSD-145), open the screen.

```yaml
expect:
  state: refused
  visible: ["proposed:state_adapters_list__refused"]
  absent: [adapters_empty, adapters_error]
```

**That step fails today**: the 423 is drawn as `adapters_error` (gap
`owners-stop-drawn-as-failed`).

On a device with no AI assistant, More does not list Adapters. Reached there
anyway (the test server's `/navigate`), the list is never asked for
(`nodeSkip`, `CIRISApiClient.kt:10983`) and the screen says the surface is not
here.

```yaml
expect:
  state: not_on_this_node
  visible: [adapters_not_on_this_node]
  absent: [adapters_empty, btn_add_menu]
```

The last block is the point of this CSD: a device with no AI assistant is
never told it has no adapters.

## 5. QA plan

**Platforms.** All five. The OAuth leg differs per platform (Android deep
link `ciris://oauth/callback` → the generic callback route; desktop and iOS use
the system browser and the per-session HTML callback), so the OAuth step is
driven on Android and desktop at minimum.

**Not tested here.** A real third-party authorization (no Home Assistant in
CI); the wizard is driven to the OAuth step and stopped. `needs_reauth` is not
reproducible without expiring a real token.

## 6. Card vs API vs CC — the delta

1. **Offered without an AI assistant — closed.** Adapters is in More's agent
   entry, every card of which is agent-only (`ShellEntry.MORE_AGENT`), and it
   lists only what `hasAgent` allows (`ShellEntry.cards`), so a device with no AI assistant is not
   offered it. CC 4.4.3.4.3: a node key MUST carry only `infra:*` scopes, and
   an adapter IS the `agency:message_io` surface.
2. **A false empty — closed.** `listAdapters` throws `RouteNotOnThisHost` on a
   device with no AI assistant instead of answering `[]`
   (`CIRISApiClient.kt:10983`).
3. **No error state — closed.** `listFailure` and `adaptersBody()` (§2). The
   owner's stop is still drawn as the error (gap `owners-stop-drawn-as-failed`).
4. **Undrivable — closed for the list, open below it.** The list, the rows,
   the empty, loading and error states, every row control and the removal
   sheet carry tags (§2). What is untagged, or drawn under one tag for two
   things, is in §2.2: `row-lines-untagged`, `connectors-tags-not-drawn`,
   `wizard-tags-not-drawn`, `type-press-one-tag`.
5. **Remove without the three facts — closed.** ConfirmSheet (§2).
6. **The CC gap, and it is the important one — open.** Nothing on this screen
   names the delegation an adapter runs under or the grant an OAuth step
   confers. **Ask (CIRISAgent#1211):** return the adapter's
   `delegated_scope[]` on `GET /v1/system/adapters/{id}`, and the external scope
   list on `POST .../configure/start`, so the wizard can say what is being
   handed over *before* the browser opens rather than "Connected!" after.
7. **Open, client side:** a failed detail read (`GET /v1/system/adapters/{id}`)
   leaves `details` null and the expanded row draws "None" under Tools: the
   same collapse one level down (gap `detail-failure-drawn-as-none`).
8. **Open, CIRISAgent: a reload forgets the adapter's saved configuration.**
   `PUT …/{adapter_id}/reload` unloads the adapter, and the unload deletes its
   saved configuration (`_cleanup_adapter_from_runtime`,
   `adapter_manager.py:432-453`, the delete at `:450`). The load that follows
   uses only the configuration the request carries (`config = body.config or
   {}`, `adapters.py:1050-1052`) and saves it only when the request asks
   (`_save_adapter_config_to_graph`, `adapter_manager.py:1520-1543`). This
   client sends no configuration and `persist: false`
   (`CIRISApiClient.kt:11023`), and only a saved adapter is loaded when the
   AI assistant starts (`initialization_steps.py:349-399`, from `:562`). So an
   adapter reloaded here runs now, and is gone after the next restart, with
   the settings its wizard saved (an address, a token). The reload's own
   docstring says it is for "applying configuration changes without full
   restart". **Ask (CIRISAgent):** reload with the adapter's own saved
   configuration and persistence when the request carries none, or say in the
   answer that the saved configuration is gone. Until then the card says the
   reload restarts the adapter and declares the rest in the write's comment;
   it does not model it (question 3, §8).
9. **Open, CIRISAgent: refusals with no reason id.** Every refusal these routes
   give is a sentence: a 403 or 404 `detail` string, a 400 "Failed to unload
   adapter: …", or HTTP 200 with `data.success: false` and the reason in
   `message` (`adapters.py:932-939`, `:1061-1072`; a configuration step's
   "Session not found" and "Session expired",
   `adapter_configuration/service.py:277-285`). The card models each as a
   decline drawn in the person's language with the sentence left out (§2.1,
   "How an answer is classified"). Three answers say less than happened:
   * a list read that fails validation answers HTTP 200 with an empty list
     (`adapters.py:224-227`), which this client must draw as "No Adapters";
   * `…/complete` answers `success: true` when the configuration was applied
     and the adapter then failed to load, with " - adapter load error: …"
     appended to the message (`adapter_config.py:688-704`);
   * `DELETE /v1/system/adapters/{adapter_id}` says nothing of whether the
     saved configuration and the `.env` entry were removed
     (`adapters.py:986-994`).
   **Ask (CIRISAgent):** a stable reason id on every refusal and on a failed
   step, an error status (not an empty 200) when the list cannot be read, and
   `success: false` (or a separate `loaded: false`) when the adapter did not
   load.
10. **Open, CIRISAgent: three adapters offer what is always refused.** The
   adapters the AI assistant starts with (`api_bootstrap`,
   `cirisverify_bootstrap`, `accordmetrics_bootstrap`) can be neither reloaded
   nor removed: the reload answers 400, the removal HTTP 200 with
   `success: false`. The list doesn't mark them, so every row offers both
   (CIRISClient#707). **Ask (CIRISAgent):** a member on each row of
   `GET /v1/system/adapters` that says whether it can be reloaded and removed;
   the row then offers only what can work.

**Stage:** building → building (`agency_scope`, `oauth_grant_scope`,
`connector_grant`, `connector_delegation` are `blocked_by: CIRISAgent#1211`).

## 7. Connectors — the same credential, through a second door

**Not a second card** (the no-duplicate-cards rule), because **a connector is a
configuration of an adapter this card already manages.** From CIRISAgent
v3.0.13:

* `ciris_adapters/external_data_sql/manifest.json` declares a wizard whose
  `connection_server` step asks for `host`, `port`, `database`, `user`,
  `password` (typed `password`) and `connector_id` — this card's "+ → Add
  adapter" already hands exactly that credential to the agent.
* `POST /v1/connectors/sql` (`routes/connectors.py:199`) takes the same fields,
  keeps them in a module-level dict (`_connector_registry`, `:144`), and
  hands them to that same adapter by calling its `initialize_sql_connector`
  tool on the tool bus (`:283-292`).

**How a connector differs from an adapter, from the code.** An adapter is a
loaded module that registers services on the agent's buses (`GET
/v1/system/adapters/{id}` → `services_registered`, `tools`); it is persisted
as adapter config and survives a restart. A connector is one credential fed
INTO one adapter's tool service: it registers nothing of its own, lives only
in the route's memory (a restart empties the list while the adapter may still
hold the connection), and does nothing at all unless `external_data_sql` is
loaded — if the tool-bus call fails the route logs it and still answers
`registered` (`:293-298`). An adapter is the channel; a connector is a key
handed to it.

**What the section shows** (`AdapterConnectorsSection.kt`, under the adapter
list; `AdapterConnectorsViewModel`):

* **What it grants.** For `sql`, the seven tools the SQL adapter exposes for
  every connector (`external_data_sql/service.py:193-199`): find, export,
  **delete** and anonymise a person's rows, verify deletion, stats, and
  read-only queries (`_validate_sql_query`, `:1167`). Labelled as what any
  SQL connector grants, because no route says what THIS one does
  (CIRISAgent#1211) — hence `blocked_by` on `adapters_connector_grant_<i>`.
* **Never the secret.** `ConnectorInfo` carries no `config` (`connectors.py:113-123`) and
  `ConnectorDto` has no field to put one in (`AgentConnectorsTest.
  theSecretHasNowhereToLand`).
* **Never "Connected".** The standing line says what is known:
  `registered` → "Handed over, never tested. That is not proof the AI
  assistant can use it." (`adapters.connector_standing_registered`); `healthy`/`unhealthy` → the last test's stored result;
  `disabled` → a mark the SQL tools never read (`:519-521`).
* **No delegation record — said, not implied.** `adapters_connector_delegation_<i>`
  reads "None. Handing this credential over wrote no delegation or consent
  record (CIRISAgent#1211)." #1211 names exactly this collapse for the OAuth
  wizard; a connector is the same act with a database password.
* **Test results as what ran.** `POST /v1/connectors/{id}/test` answers
  "success" without running anything when the tool bus is absent
  ("(tool bus unavailable, skipped)", `:385`) and for every REST connector
  ("(simulated)", `:401-402`), and then stores `healthy` (`:454`). The
  section shows those as **"Did not run"**, never as a pass
  (`connectorTestOutcome`).

**What the section deliberately does not do.**
* **Add.** The SQL adapter's wizard is the add path; a second form for the
  same credential is the duplication the card rules forbid.
* **Enable/disable.** `PATCH {enabled}` flips a flag nothing that uses the
  connection reads (`:519-521`); a switch with no effect is a false control.
* **Edit config.** It would mean re-typing a password into a field the agent
  merges blind (`:515-516`).

**Remove is irreversible, so it is confirmed.** `DELETE /v1/connectors/{id}`
"cannot be undone" (`:556`) and removes only the route's record — "The
SQLToolService in the adapter handles its own lifecycle" (`:583-585`). The
ConfirmSheet (`sheet_connector_remove`) names three facts: **who** — the
connector's name and id; **what changes** — it leaves the list for good, the
agent's SQL tools may keep the connection until the agent restarts, and
changing the database password is what cuts it now; **who signs** — nobody,
because no delegation was recorded when it was handed over, so there is none
to withdraw.

**Contracts.**

| value | endpoint | owner | state |
|---|---|---|---|
| the list | `GET /v1/connectors` | CIRISAgent (`connectors.py:328`) | live; **admin only** (`:341-345`). `data`: `connectors[]` of `ConnectorInfo` {`connector_id`, `connector_type`, `connector_name`, `status`, `registered_at`, `last_tested?`, `last_test_result?`, `total_requests`}, `total` |
| test one | `POST /v1/connectors/{id}/test` | CIRISAgent (`:405`) | live; admin only. `data`: `ConnectorTestResult` {`connector_id`, `success`, `message`, `latency_ms`, `tested_at`} — a failed test is HTTP 200 with `success: false` |
| remove one | `DELETE /v1/connectors/{id}` | CIRISAgent (`:548`) | live; admin only |
| register | `POST /v1/connectors/sql` | CIRISAgent (`:199`) | live; **not called** (the wizard is the add path) |
| update | `PATCH /v1/connectors/{id}` | CIRISAgent (`:481`) | live; **not called** (see above) |
| what this connector grants | — | CIRISAgent | **not served**; `blocked_by: CIRISAgent#1211` |
| the delegation it runs under | — | CIRISAgent | **not served**; `blocked_by: CIRISAgent#1211` |

**States.** `adapters_connectors` (the section) with `adapters_connector_<i>`
rows (populated) · `adapters_connectors_empty` "No database has been handed
to your AI assistant this way since it last started." (empty) ·
`adapters_connectors_loading` · `adapters_connectors_error` /
`adapters_connectors_not_on_this_node` (error) · `adapters_connectors_admin_only`
for the 403. Controls: `btn_connector_test_<i>`, `btn_connector_remove_<i>`,
`btn_connector_remove_confirm` / `btn_connector_remove_cancel`.

**Flow.** `testing/flows/drafts/csd-020-adapter-connectors.yaml` (floor
`unreleased`).

**The delta (asks).**
1. `ConnectorTestResult` needs a `performed: bool`; the client should not
   have to match "skipped" and "(simulated)" in English to know a test never
   ran, and `status` must not become `healthy` on a test that did not run.
2. `POST /connectors/sql` must fail when the tool-bus registration fails,
   instead of logging and answering `registered` (`:293-298`).
3. `DELETE` must also drop the connector from the SQL tool service, or say
   in its response that it did not (`:583-585`).
4. The connector list must survive a restart, or the route must say it is
   volatile (`:144`); today a restart hides every connector the adapter may
   still be holding.
5. `POST /connectors/sql`'s 400 tells the caller to "Use POST /connectors for
   other types" (`:237`); no such route exists.

## 8. Open questions (who decides)

1. **Should an adapter loaded as it is come back after a restart?** `pick_load`
   sends `persist: false` (`loadAdapter`, `CIRISApiClient.kt:11331-11333`), so
   an adapter with no wizard runs until the AI assistant restarts and is then
   gone, while one added through the wizard is saved (`complete` sends
   `persist: true`). Nothing on the screen says which kind a row is. The card
   describes what the client sends and says it on the write. **Who decides:**
   the owner, for the client; CIRISAgent, if the route's default should move.
2. **May a select step start with its options ticked?** The Kotlin ticks each
   option whose `default_enabled` is true (`AdapterWizardDialog.kt:991`), and
   one whose value it cannot read (`:1014`), so Next can send a choice the
   person did not make. `CSD5.md` §5.1 lets a question start answered only with
   a ruling and the words for the other answer (`preselected`). The card does
   not model the ticks (§2.1, "What the model leaves out"), so it gives
   neither, and it does not guess the ruling. **Who decides:** the owner, and
   CIRISConstitution for the ruling if the ticks stay.
3. **What should a reload keep?** §6, item 8: in v3.0.13 a reload forgets the
   adapter's saved configuration. The client could send the configuration back
   with `persist: true`, but it would have to read it first, secrets included,
   from the detail; or the route could keep what it had. **Who decides:**
   CIRISAgent. Until then the card models a restart and nothing else.
4. **Should a press that finishes a session apply it without a review?** When
   a discovered item, a select step's Next or a form's Next moves the session
   past its last step, the client sends `complete` at once, and the adapter is
   loaded and saved with no review in between unless the adapter's manifest has
   a confirm step. It can be undone by removing the adapter, so L6 does not ask
   for a confirm. **Who decides:** the owner.
