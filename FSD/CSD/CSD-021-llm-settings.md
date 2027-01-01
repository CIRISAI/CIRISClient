# CSD-021 — LLM (what the agent thinks with)

**CSD**: CSD-021 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, "This node"
**Flow**: unwritten — the tags below are the contract the flow will drive

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can see which models their agent reasons with, in what order, whose
key is paying, and turn the hosted option off — and the screen says plainly
when a provider is broken rather than silently routing around it.**

This is the most consequential setting in the app: it names the weights that
produce every `trace:complete:v1` the agent will ever emit. CC 3.1.5 makes a
trace "an agent's own reasoning trace carried envelope-native", and CC 3.4.5
makes it pro-self — only the agent may emit one about itself. The identity of
the model that produced that reasoning is therefore part of the agent's own
record, and nothing in the CEG registry names it. See §6.

## 2. Surface (what)

```yaml csd:surface
surface: llm-settings
screen: LLMSettings
```

`nav_map` derives `destination_more -> nav_more_agent ->
nav_epistemic_llm_settings`, correctly agent-only (`ShellEntry.MORE_AGENT`) — a
bare node has no brain to give a model to. In the destinations shell it is under
More › the AI assistant (CSD-149 §2.7).

```yaml csd:shows
registry_sha256: 2143184473b97c5f807422276788a54a78a41798e68b720decd4dea968e125da
fields:
  - ceg: x_private:llm_provider_name
    use: read
    type: string
    example: "openai"
    renders: "openai_byok — a provider row of the bus (`GET /v1/system/llm/providers`)"
    tag: "row_llm_settings_provider.${provider.name}"
  - ceg: x_private:llm_model_id
    use: read
    type: string
    example: "gpt-4o-mini"
    renders: "NOT DRAWN. The provider list's answer names no model (LLMProviderStatus: name, healthy, enabled, priority, metrics, circuit_breaker), and the one composable that drew the configured model (`ProvidersContent`, the old BYOK form) is never called (§2.2). The model is chosen only while adding a provider (`opt_llm_settings_cloud_model`)"
    tag: "proposed:txt_llm_settings_provider_model"
  - ceg: x_private:llm_base_url
    use: read
    type: string
    example: "http://192.168.1.40:11434/v1"
    renders: "NOT DRAWN for a provider the bus holds, for the same reason; a discovered server's address is drawn on its row while adding it (`row_llm_settings_server.${server.id}`)"
    tag: "proposed:txt_llm_settings_provider_url"
  - ceg: x_private:llm_api_key
    use: read
    type: string
    example: "sk-…redacted"
    renders: "Your key — typed while adding a cloud provider, masked; the app posts it to the AI assistant and does not keep it (the form lets it go at the press, `CloudProviderForm.take`)"
    tag: input_llm_settings_cloud_key
  - ceg: x_private:llm_provider_priority
    use: read
    type: int
    example: 1
    renders: "Critical / Primary / Standard / Backup / Last resort — the priority the AI assistant keeps for a provider, a menu per provider under Advanced (`PUT /v1/system/llm/providers/{name}/priority`). Its bus doesn't follow it (gap `priority-not-followed`), so a line above the menus says so and no provider's row carries it"
    tag: "btn_llm_settings_priority_menu.${provider.name}"
  - ceg: x_private:llm_circuit_breaker_state
    use: display-only
    type: "enum[closed,open,half_open]"
    example: "open"
    renders: "Paused after errors; tried again by itself — drawn per provider under Advanced (ProviderCircuitBreakerRow: Healthy / Paused after errors / Testing Recovery, with Reset when not closed), on the provider's own row, and as a count in the status overview (`N paused`)"
    tag: "txt_llm_settings_breaker.${provider.name}"
  - ceg: x_private:ciris_services_enabled
    use: read
    type: bool
    example: true
    renders: "Use CIRIS's hosted models — a switch under Advanced. Turning it off takes one step in the model (§2.1: the enable route undoes it); the code puts a confirm in front of the switch and none in front of the Disable button on the Providers card (gap `hosted-off-confirmed`, open question §7.1)"
    tag: btn_llm_settings_switch_off
  - ceg: "config:{scope}"
    bind: {scope: llm}
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "What this node is running, as an auditable record (CC 3.1.9: 'published as an auditable record rather than inferred from behaviour'). NOT EMITTED: no `config:llm` row exists, so the only answer to 'what is my agent thinking with' is this screen's own read-back."
    tag: "proposed:llm_config_receipt"
    blocked_by: CIRISAgent#1209
```

**`config:llm` is the field that should exist and does not.** Everything else
here is `x_private:` because the CEG registry has exactly one model-named
family — `judge_model:verdict:{model_id}` (CC 3.1.9.4), which is the benchmark
judge's verdict and not the agent's own reasoning substrate. `config:{scope}`
is the right family and `llm` is a legitimate open-vocabulary scope
(CC 3.1.9 canonical scopes are `admission`, `replication`, `moderation`,
`transport`, `load`; the vocabulary is open per CC 4.5.1.1).

```yaml csd:states
populated: {tag: state_llm_settings_providers_state, renders: "one row per provider the bus holds. The block's own tag says it by its value, `populated`"}
empty:     {tag: state_llm_settings_providers_state__empty, renders: "'No AI provider yet. Add one below.', drawn only when the read ANSWERED with none (L3), as 'No loaded adapter brings a model.' is for the adapters' list. The add section stays the one useful next action"}
loading:   {tag: state_llm_settings_providers_state__loading, renders: "a progress affordance and no sentence, while the read is out"}
error:     {tag: state_llm_settings_providers_state__error, renders: "a persistent sentence with the reason where the list would be; the configuration, the bus, the adapter list and the server search each have a block of their own that says the same of theirs. Before the setup review a failed `GET /v1/system/llm/providers` or `GET /v1/system/adapters` became an empty list and read exactly like 'none' (`LlmSettingsReadStateTest`, red against it). What a write came to is one line per section instead (§2.1 `said`), which goes by itself"}
```

### 2.1 The screen as a function of its inputs (CSD/5)

Read from the Kotlin, not from a run: `ui/screens/LLMSettingsScreen.kt` (the screen and its sections),
`ui/components/LocalLlmDiscovery.kt` (the server search the Add section mounts),
`viewmodels/LLMSettingsViewModel.kt` and `viewmodels/SettingsViewModel.kt` (the reads and writes they make),
`api/LlmConfigCheck.kt` (the key check), `api/CIRISApiClient.kt` (each call) and the LLMSettings arm of
`CIRISApp.kt` (both view models are the app's, `viewModel { … }`, so a section opened on one visit is open on the
next; the model starts every section closed). Every route below except the owner hint is the AI assistant's: the
app sends it to this device's node, which passes every route it does not serve to its AI assistant (CIRISServer
v0.7.5 `src/compose.rs:1612-1626`). Nothing on this screen signs a row.

```yaml csd:inputs
# No context key: the screen draws the same whatever the window and the mode (the shell offers it only with an AI
# assistant, ShellEntry.MORE_AGENT; the back arrow that read the window is never drawn, section 2.2's draft fence).
local:
  # The four collapsible sections (LLMSettingsViewModel `adaptersExpanded`, `providersExpanded`, `addProviderExpanded`,
  # `advancedExpanded`), each closed until its header is pressed. The status overview is always drawn; the
  # Authentication section reads only this device's stored token, sends nothing, and is not modelled.
  open_adapters:  {type: bool}
  open_providers: {type: bool}
  open_add:       {type: bool}
  open_advanced:  {type: bool}
  # What the last write of a part came to, said in a line of its own for ten seconds (LLMSettingsViewModel `said`,
  # SAID_FOR_MS): the AI assistant said no (declined), with its reason, or no answer came (unknown).
  said:     {type: enum, values: [none, declined, unknown]}
  adv_said: {type: enum, values: [none, declined, unknown]}
  add_said: {type: enum, values: [none, declined, unknown]}
  # A provider's priority menu is open (ProviderCircuitBreakerRow `priorityExpanded`, remembered by the row).
  priority_open: {type: bool, lives_while: "open_advanced and providers = ok and providers.rows"}
  # The cloud form (viewmodels/CloudProviderForm.kt): open, the provider picked, the key typed, the model chosen.
  # Remembered by the card, so closing the Add section lets them go; the key is cleared at the press of Add, and when
  # another provider is picked: it was typed for the one before (CIRISClient#744).
  cloud_open:  {type: bool, lives_while: open_add}
  cloud_type:  {type: enum, values: [openai, other], lives_while: open_add}
  cloud_key:   {type: text, lives_while: open_add}
  cloud_model: {type: enum, values: [none, picked], lives_while: "open_add and check = ok and check.models in [live, cached]"}
  # The model picker of a found server that lists more than one model (LocalLlmDiscovery.kt `ServerModelPicker`).
  server_pick: {type: bool, lives_while: "open_add and discovery = ok and discovery.found and discovery.many"}
  # The model picked in it (`selectedModelForAdd`): the server's first as the picker opens, or another one the person
  # pressed; `other` stands for any one of them.
  server_model: {type: enum, values: [first, other], lives_while: "open_add and discovery = ok and discovery.found and discovery.many and server_pick"}
reads:
  # GET /v1/setup/config (CIRISAgent v3.0.13, ciris_engine/logic/adapters/api/routes/setup/config.py:309-343;
  # `_require_auth_if_configured` :268-284), then GET /v1/system/llm/ciris-services/status (CIRISApiClient.getLlmConfig).
  #   200 {data: {llm_provider, llm_base_url, llm_model, ...}} from the assistant's environment.
  #   401 "Authentication required" (config.py:280-284): a sentence, no id, so `failed`, as a 5xx, the node's 502
  #   (src/proxy.rs:283) and a timeout are. The owner's stop (423 {detail: {kind: stopped_by_owner}},
  #   middleware/held_allowlist.py) is drawn by the shell's notice on every screen (registry draft 7, notice_stop);
  #   this card draws a read it refuses as one that could not be read, for this read and every read below.
  # `proxy`: the client's own reading, "CIRIS proxy" when the status says hosted is allowed and the base URL names
  # ciris.ai or ciris-services, as the assistant itself tells its own (CIRISApiClient.kt `urlIsCirisProxy`; a person's own
  # proxy is not CIRIS's). It is what the AI assistant is set to, not whether hosted is allowed, and not who answers: the
  # bus picks among every provider it holds (`providers.own`).
  # It is false whenever the status asked here said barred, so the Providers section's hosted card (and its Turn
  # back on) is drawn while hosted is barred only between a Disable on this visit and the next configuration read
  # (the next visit, or Refresh). The model keeps `proxy` and `hosted` apart, which allows that window; what is said of
  # who serves the requests follows `hosted` and the list in it, not `proxy` alone (`mode_line`, `proxy_line`).
  config:
    via: {verb: GET, path: /v1/setup/config}
    of: []
    carries:
      proxy: {type: bool, facet: data}
  # GET /v1/auth/owner-hint, served by the node itself, no session (CIRISServer v0.7.5 src/auth/session.rs:1273-1310,
  # router :1325). 200 {owner_hint: null | {masked_email, first_name, auth_type, oauth_provider}}; 503 "store: ..."
  # (:1278), which is `failed`. `offered`: oauth_provider is a sign-in provider (Google or Apple), the owner's ruling
  # of CIRISClient#389 (SetupSteps.kt `hostedAiOfferFor`). A null hint (no owner yet; not reachable by a signed-in
  # owner) says nothing of how an owner signs in, so it is `failed` too.
  owner:
    via: {verb: GET, path: /v1/auth/owner-hint}
    of: []
    carries:
      offered: {type: bool, facet: data}
  # GET /v1/system/llm/ciris-services/status (routes/system/llm_routes.py:1127-1145; setup-or-ADMIN :71-98, whose 401
  # and 403 are sentences, so `failed`). 200 {data: {disabled, message}}. `allowed`: not disabled.
  hosted:
    via: {verb: GET, path: /v1/system/llm/ciris-services/status}
    of: []
    carries:
      allowed: {type: bool, facet: data}
  # GET /v1/system/adapters (routes/system/adapters.py:164; require_observer), filtered here to the adapters whose
  # services_registered names LLM (LLMSettingsViewModel `bringsModel`). 200 {data: {adapters, total_count, running_count}}.
  # `rows`: at least one LLM adapter. The api adapter registers no LLM service (adapters/api/adapter.py:161-186), so the
  # Kotlin's hiding of Remove for type `api` never applies in this list.
  adapters:
    via: {verb: GET, path: /v1/system/adapters}
    of: []
    carries:
      rows: {type: bool, facet: data}
  # GET /v1/system/llm/status (llm_routes.py:327-396; setup-or-ADMIN). 200 {data: {distribution_strategy,
  # total_requests, ..., providers_total, providers_available, circuit_breakers_open, uptime_seconds}}; 503 "LLM bus
  # not available" (:106-120), a sentence, `failed`. What it says is wording here, not modelled.
  bus:
    via: {verb: GET, path: /v1/system/llm/status}
    of: []
  # GET /v1/system/llm/providers (llm_routes.py:399-475; setup-or-ADMIN; 503 as for the bus). 200 {data: {providers:
  # [{name, healthy, enabled, priority, metrics, circuit_breaker}], total_count}}, read from the service registry.
  # `rows`: at least one provider. `tripped`, of the modelled row: its breaker is open or half open (:443-451).
  # `own`: at least one that isn't CIRIS's, by the AI assistant's own rule for them, "ciris" in the name (:1066). Beside a
  # person's own provider it registers hosted AI too (`ciris_proxy_fallback`), and the bus picks among both.
  providers:
    via: {verb: GET, path: /v1/system/llm/providers}
    of: []
    carries:
      rows:    {type: bool, facet: data}
      tripped: {type: bool, facet: data}
      own:     {type: bool, facet: data}
    where:
      - "providers.rows or not providers.tripped"
      - "providers.rows or not providers.own"
  # This device's own probe of whether it could run a model (probeLocalInferenceCapability, asked once as the screen
  # opens). No route. `capable`: isReady.
  capability:
    via: local
    of: []
    carries:
      capable: {type: bool, facet: data}
  # POST /v1/setup/discover-local-llm (routes/setup/llm_routes.py:237-284; setup-or-auth :33-54, whose 401 is a
  # sentence), asked by Discover Servers. 200 {data: {servers: [{id, label, url, server_type, models, ...}],
  # total_count, discovery_methods, error}}. A scan that threw is a 200 with no servers and `error: str(e)`
  # (:276-284): a sentence and no id, so it is `failed`, and the client throws it as that.
  # `found`: at least one server. `many`: the modelled server lists more than one model.
  discovery:
    via: {verb: POST, path: /v1/setup/discover-local-llm}
    of: []
    carries:
      found: {type: bool, facet: data}
      many:  {type: bool, facet: data}
    where:
      - "discovery.found or not discovery.many"
  # Check Key & Fetch Models: POST /v1/setup/list-models (llm_routes.py:222-234; setup-or-auth), taken over the
  # provider and the key (LlmConfigCheck.kt `checkLlmConfig`: the list is the key's check). It names the provider's own
  # address (CloudProviders.kt): for an id it has no address for, the AI assistant asks api.openai.com with the key it was
  # given (llm_validation.py `_PROVIDER_BASE_URLS`). 200 {data: {provider, models, total_count, source, error}}
  # (setup/llm_validation.py:773-820): `live`, the provider's own list; `cached`, the static table the agent falls back
  # to when the key is refused or the provider does not answer (:776-811); `none`, an empty list. A non-2xx is
  # `failed` (CIRISApiClient.listModels returns source "error", and `checkLlmConfig` throws it).
  check:
    via: {verb: POST, path: /v1/setup/list-models}
    of: [cloud_type, cloud_key]
    carries:
      models: {type: enum, values: [live, cached, none]}
writes:
  # PUT /v1/system/adapters/{adapter_id}/reload (adapters.py:1013; ADMIN). Signs no row; a second reload restarts it
  # again, so one step. The same act as CSD-020's reload (§3.1 below).
  reload_adapter:
    via: {verb: PUT, path: "/v1/system/adapters/{adapter_id}/reload"}
    sends: []
    row: null
    confirm: false
    observed_by: adapters
  # DELETE /v1/system/adapters/{adapter_id} (adapters.py:948; ADMIN). Signs no row. No route this screen calls puts the
  # adapter back, so it is confirmed, as CSD-020 confirms the same act.
  remove_adapter:
    via: {verb: DELETE, path: "/v1/system/adapters/{adapter_id}"}
    sends: []
    row: null
    way_back: none
    confirm: true
    observed_by: adapters
  # DELETE /v1/system/llm/providers/{name} (llm_routes.py:752-811; setup-or-ADMIN; 404 "Provider '<name>' not found"
  # :776, 500 :781, sentences). Unregisters the provider and deletes its saved configuration in the graph
  # (persist_delete_provider). The key it was added with is not kept by this
  # device, so putting it back is typing the key again: no
  # way back, so it is confirmed, by the same reading CSD-020 gives an adapter's removal. One that the AI assistant
  # makes itself at every start (`ciris_secondary`, `ciris_proxy_fallback`, a replica, an adapter's own) is not in the
  # saved configuration and is back after its next start; its name alone doesn't tell. The sheet says what is deleted of
  # one the person added, and nothing of a return (0.8.2; until then it said that one which came with the AI assistant is back).
  # The one that setup made (`<provider>_primary`) isn't in it either: it is built from the .env at every start, and the
  # removal should take the lines it is built from (persistence/llm_providers.py:80-125, :393-401). `local_primary` loses
  # its model, a localhost address and the stand-in for a key, and keeps a key that a person typed; any other loses no
  # line. With its key it is back after the next start, and the sheet says that (gap `setup-provider-comes-back`).
  remove_provider:
    via: {verb: DELETE, path: "/v1/system/llm/providers/{name}"}
    sends: []
    row: null
    way_back: none
    confirm: true
    observed_by: providers
  # POST /v1/system/llm/ciris-services/disable (llm_routes.py:1035-1078; setup-or-ADMIN; 500 "Failed to persist
  # CIRIS_SERVICES_DISABLED to .env" :1057). Sets the flag in .env and unregisters every provider whose name holds
  # "ciris" at once. POST .../enable (:1087-1117) clears the flag, and the providers come back at the next restart, so
  # it has a way back and takes one step (L6; open question §7.1). This screen offers Turn back on only to an owner
  # who signs in with Google or Apple (CIRISClient#389), so for any other owner the way back is not here: §7.1. Two
  # doors send it: the Providers card's button and the Advanced switch, one write each so each section is its own part.
  hosted_off_card:
    via: {verb: POST, path: /v1/system/llm/ciris-services/disable}
    sends: []
    row: null
    confirm: false
    observed_by: hosted
  hosted_off:
    via: {verb: POST, path: /v1/system/llm/ciris-services/disable}
    sends: []
    row: null
    confirm: false
    observed_by: hosted
  # POST /v1/system/llm/ciris-services/enable (llm_routes.py:1087-1117; setup-or-ADMIN). Takes effect at the AI
  # assistant's next restart. Sent only for an owner who signs in with Google or Apple (CIRISClient#389).
  # No `via:` on these two: the client builds the path with `cirisServicesTogglePath(enable = true)`
  # (api/DeviceAuthWire.kt), which the route map (packaging/check_csd_routes.py) does not resolve, so the map has no
  # call for it to name. The call is CIRISApiClient.enableCirisServices.
  hosted_on_card:
    sends: []
    row: null
    confirm: false
    observed_by: hosted
  hosted_on:
    sends: []
    row: null
    confirm: false
    observed_by: hosted
  # PUT /v1/system/llm/distribution (llm_routes.py:483-519; setup-or-ADMIN; 503 :106-120). In memory only: another
  # pick undoes it. One step.
  set_strategy:
    via: {verb: PUT, path: /v1/system/llm/distribution}
    sends: []
    row: null
    confirm: false
    observed_by: bus
  # POST /v1/system/llm/providers/{name}/circuit-breaker/reset (llm_routes.py:527-589; 404 :552 for a provider whose
  # breaker the bus has not made yet). Closes the breaker; the bus opens it again on the next failures. One step.
  reset_breaker:
    via: {verb: POST, path: "/v1/system/llm/providers/{name}/circuit-breaker/reset"}
    sends: []
    row: null
    confirm: false
    observed_by: providers
  # PUT /v1/system/llm/providers/{name}/priority (llm_routes.py:665-745; 404 :695, 500 :703). In the registry and in
  # the saved configuration; another pick undoes it. One step. The priority sent is the menu item pressed.
  set_priority:
    via: {verb: PUT, path: "/v1/system/llm/providers/{name}/priority"}
    sends: []
    row: null
    confirm: false
    observed_by: providers
  # POST /v1/system/llm/providers (llm_routes.py:816-1027; setup-or-ADMIN): 409 a provider of that name exists
  # (:890-898), 400 no model named (:920-934), 503 no time service (:868), 500 (:1027); the client reads the 4xx's
  # `detail` (CIRISApiClient.addLlmProvider). Registers and saves the provider; removing it is remove_provider. One step.
  # The cloud form sends the provider, the key and the model; the name and the base URL follow from the provider.
  add_cloud:
    via: {verb: POST, path: /v1/system/llm/providers}
    sends: [cloud_type, cloud_key, cloud_model]
    row: null
    confirm: false
    observed_by: providers
  # The same route for a found server: its address, its label as the name, the model picked (or its only one), no key.
  # What is sent is the row pressed, drawn by that row.
  add_server:
    via: {verb: POST, path: /v1/system/llm/providers}
    sends: []
    row: null
    confirm: false
    observed_by: providers
defs:
  proxy_on:      "config = ok and config.proxy"
  allowed:       "hosted = ok and hosted.allowed"
  barred:        "hosted = ok and not hosted.allowed"
  offered:       "owner = ok and owner.offered"
  adapter_rows:  "open_adapters and adapters = ok and adapters.rows"
  provider_rows: "open_providers and providers = ok and providers.rows"
  breaker_rows:  "open_advanced and providers = ok and providers.rows"
  cloud_form:    "open_add and cloud_open"
  listed_models: "check = ok and check.models in [live, cached]"
  servers:       "open_add and discovery = ok and discovery.found"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/LLMSettingsScreen.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/LocalLlmDiscovery.kt
instances:
  # ── The page and its status overview (`StatusOverviewCard`).
  - {id: page, primitive: CardShell}
  # The AI configuration's read, a block of its own: no section waits for it.
  - id: config_state
    primitive: StateBlock
    of: config
    states:
      idle:      "config = idle"
      loading:   "config = pending"
      error:     "config = failed"
      populated: "config = ok"
  # Mode: CIRIS Proxy, where the AI assistant is set to it and hosted AI is allowed; else BYOK. Where it is set to it and
  # the status was not read, which of the two isn't known, and nothing is said.
  - {id: mode_line, primitive: FieldRow, of: config, present: "config = ok and (not config.proxy or hosted = ok)"}
  - {id: overview, primitive: CardShell}
  # The bus's figures: distribution, providers healthy, latency, uptime, error rate, and the paused-providers chip.
  # Drawn only from an answer.
  - id: status
    primitive: StateBlock
    of: bus
    states:
      idle:      "bus = idle"
      loading:   "bus = pending"
      error:     "bus = failed"
      populated: "bus = ok"
  - {id: auth, primitive: CardShell}

  # ── Adapters (`AdaptersContent`): the LLM adapters, each with Reload and Remove.
  - {id: adapters_section, primitive: CardShell}
  - id: adapters_state
    primitive: StateBlock
    of: adapters
    present: open_adapters
    states:
      idle:      "adapters = idle"
      loading:   "adapters = pending"
      error:     "adapters = failed"
      empty:     "adapters = ok and not adapters.rows"
      populated: "adapters = ok and adapters.rows"
  - {id: adapter, primitive: ItemRow, of: adapters, per: adapter, present: adapter_rows, was: "row_llm_settings_adapter.${adapter.adapterId}"}
  - id: remove_adapter_sheet
    primitive: ConfirmSheet
    while: adapter_rows
    shows: []
    was: {fact_1: llm_settings_remove_adapter_sheet_fact_1, fact_2: llm_settings_remove_adapter_sheet_fact_2, fact_3: llm_settings_remove_adapter_sheet_fact_3, note: llm_settings_remove_adapter_sheet_note, confirm: btn_llm_settings_remove_adapter_sheet_confirm, cancel: btn_llm_settings_remove_adapter_sheet_cancel}
    confirm:
      - issue: remove_adapter
        on_ok:      [{set: {said: none}}, {ask: adapters}, {ask: providers}, {ask: hosted}, {ask: owner}]
        on_refused: [{set: {said: declined}}, {ask: adapters}]
        on_fail:    [{set: {said: unknown}}, {ask: adapters}]

  # ── Providers (`RegisteredProvidersContent`): the bus's providers, and the hosted card when CIRIS serves the requests.
  - {id: providers_section, primitive: CardShell}
  # That the requests go through CIRIS, with the sign-in provider's name: only while the bus holds CIRIS's own providers
  # and no other, because any provider it holds can get them.
  - {id: proxy_line, primitive: FieldRow, of: providers, present: "open_providers and proxy_on and providers = ok and providers.rows and not providers.own"}
  - id: providers_state
    primitive: StateBlock
    of: providers
    present: open_providers
    states:
      idle:      "providers = idle"
      loading:   "providers = pending"
      error:     "providers = failed"
      empty:     "providers = ok and not providers.rows"
      populated: "providers = ok and providers.rows"
  # A provider: its name, health, status and request count. Not its priority, which nothing follows (§2.2).
  - {id: provider, primitive: ItemRow, of: providers, per: provider, present: provider_rows, was: "row_llm_settings_provider.${provider.name}"}
  - id: remove_provider_sheet
    primitive: ConfirmSheet
    while: provider_rows
    shows: []
    was: {fact_1: llm_settings_remove_provider_sheet_fact_1, fact_2: llm_settings_remove_provider_sheet_fact_2, fact_3: llm_settings_remove_provider_sheet_fact_3, note: llm_settings_remove_provider_sheet_note, confirm: btn_llm_settings_remove_provider_sheet_confirm, cancel: btn_llm_settings_remove_provider_sheet_cancel}
    confirm:
      - issue: remove_provider
        on_ok:      [{set: {said: none}}, {ask: providers}, {ask: adapters}, {ask: hosted}, {ask: owner}]
        on_refused: [{set: {said: declined}}, {ask: providers}]
        on_fail:    [{set: {said: unknown}}, {ask: providers}]
  # `HostedAiCard`: drawn while the AI assistant is set to CIRIS's proxy.
  - {id: hosted_card, primitive: CardShell, present: "open_providers and proxy_on"}
  # As `switch_state` in Advanced.
  - {id: hosted_card_state, primitive: FieldRow, of: hosted, present: "open_providers and proxy_on and hosted = ok"}
  # Hosted is off and the owner signs in locally: the wizard's sentence, and no button (CIRISClient#389).
  - {id: needs_provider_card, primitive: FieldRow, of: owner, present: "open_providers and proxy_on and barred and owner = ok and not owner.offered"}
  - {id: said_line, primitive: FieldRow, present: "said != none"}

  # ── Add Provider (`AddProviderContent`): on this device, a server found on the network, a cloud provider.
  - {id: add_section, primitive: CardShell}
  - {id: local_card, primitive: CardShell, present: open_add}
  # A capable device: why starting a model here is closed (mobile.on_device_not_yet), and nothing that says it is available.
  - {id: on_device_card, primitive: FieldRow, of: capability, present: "open_add and capability = ok and capability.capable"}
  - {id: server_card, primitive: CardShell, present: open_add}
  - id: discovery_state
    primitive: StateBlock
    of: discovery
    present: open_add
    states:
      idle:      "discovery = idle"
      loading:   "discovery = pending"
      error:     "discovery = failed"
      empty:     "discovery = ok and not discovery.found"
      populated: "discovery = ok and discovery.found"
  # Nothing found yet, or nothing found, on a capable device: the same closed note in place of Start Local Server.
  - {id: on_device_start, primitive: FieldRow, of: capability, present: "open_add and capability = ok and capability.capable and (discovery = idle or (discovery = ok and not discovery.found))"}
  - {id: server, primitive: ItemRow, of: discovery, per: server, present: servers, was: "row_llm_settings_server.${server.id}"}
  # The model picker of a server with several models: one row per model the server lists, the first picked as it opens.
  - {id: server_picker, primitive: CardShell, of: discovery, present: "server_pick and servers and discovery.many"}
  - {id: server_model, primitive: Choice, var: server_model, present: "server_pick and servers and discovery.many", was: "opt_llm_settings_server_model.$key"}
  - {id: cloud_card, primitive: CardShell, present: open_add}
  - {id: cloud_type, primitive: Choice, var: cloud_type, present: cloud_form, on_change: [{drop: [check]}, {set: {cloud_key: blank}}], was: [opt_llm_settings_cloud_type, "opt_llm_settings_cloud_type.$id"]}
  - {id: cloud_key, primitive: Field, var: cloud_key, present: cloud_form, on_change: [{drop: [check]}]}
  # Fetching models..., the check's verdict (key, models, chosen model), and its failure.
  - {id: check_wait, primitive: FieldRow, present: "cloud_form and check = pending"}
  - {id: check_result, primitive: FieldRow, of: check, present: "cloud_form and check = ok"}
  - {id: check_failed, primitive: FieldRow, present: "cloud_form and check = failed"}
  - {id: cloud_model, primitive: Choice, var: cloud_model, present: "cloud_form and listed_models", was: [opt_llm_settings_cloud_model, "opt_llm_settings_cloud_model.$key"]}
  - {id: add_said_line, primitive: FieldRow, present: "add_said != none"}

  # ── Advanced (`AdvancedSettingsContent`): how the bus picks, each provider's breaker and priority, the hosted switch.
  - {id: advanced_section, primitive: CardShell}
  # The strategy the bus answered, marked among the four.
  - {id: strategy_now, primitive: FieldRow, of: bus, present: "open_advanced and bus = ok"}
  # A provider's breaker: Healthy, Paused after errors, or Testing Recovery.
  - {id: breaker, primitive: FieldRow, of: providers, per: provider, present: breaker_rows, was: "txt_llm_settings_breaker.${provider.name}"}
  # That a priority is saved and not followed: any of these providers can get the messages (gap `priority-not-followed`).
  - {id: order_line, primitive: FieldRow, of: providers, present: breaker_rows}
  - {id: switch_card, primitive: CardShell, present: open_advanced}
  # Disabled; Using CIRIS AI Proxy, where the AI assistant is set to it and the bus holds one of CIRIS's providers; allowed
  # but not in use, where it isn't set to it, the list was read and holds none of CIRIS's; and where neither is known to be
  # so, only that it is allowed (`hostedStateKey`).
  - {id: switch_state, primitive: FieldRow, of: hosted, present: "open_advanced and hosted = ok"}
  # Off, for an owner who may turn it on: it applies after the AI assistant restarts.
  - {id: restart_line, primitive: FieldRow, of: owner, present: "open_advanced and barred and offered"}
  - {id: adv_said_line, primitive: FieldRow, present: "adv_said != none"}
```

```yaml csd:acts
acts:
  # The screen's composition, not controls: as it opens it reads the configuration (SettingsViewModel.refresh) and
  # the bus, the adapters, the providers, the hosted switch and the owner (LLMSettingsViewModel.enter), and probes this
  # device.
  - {id: read_config,     present: "config = idle",     effect: [{ask: config}]}
  - {id: read_owner,      present: "owner = idle",      effect: [{ask: owner}]}
  - {id: read_hosted,     present: "hosted = idle",     effect: [{ask: hosted}]}
  - {id: read_adapters,   present: "adapters = idle",   effect: [{ask: adapters}]}
  - {id: read_bus,        present: "bus = idle",        effect: [{ask: bus}]}
  - {id: read_providers,  present: "providers = idle",  effect: [{ask: providers}]}
  - {id: read_capability, present: "capability = idle", effect: [{ask: capability}]}
  # The top bar's refresh asks all six again.
  - id: refresh
    effect: [{ask: config}, {ask: owner}, {ask: hosted}, {ask: adapters}, {ask: bus}, {ask: providers}]

  # ── Adapters
  - {id: toggle_adapters, effect: [{toggle: open_adapters}]}
  - id: reload
    per: adapter
    present: adapter_rows
    effect:
      - {set: {said: none}}
      - issue: reload_adapter
        on_ok:      [{ask: adapters}, {ask: providers}, {ask: hosted}, {ask: owner}]
        on_refused: [{set: {said: declined}}, {ask: adapters}]
        on_fail:    [{set: {said: unknown}}, {ask: adapters}]
    was: "btn_llm_settings_reload.${adapter.adapterId}"
  - {id: remove_adapter, per: adapter, present: adapter_rows, effect: [{set: {said: none}}, {open: remove_adapter_sheet}], was: "btn_llm_settings_remove_adapter.${adapter.adapterId}"}

  # ── Providers
  - {id: toggle_providers, effect: [{toggle: open_providers}]}
  - {id: remove_provider, per: provider, present: provider_rows, effect: [{set: {said: none}}, {open: remove_provider_sheet}], was: "btn_llm_settings_remove_provider.${provider.name}"}
  # The hosted card's Disable (one step, as the code has it) and its Turn back on, for an owner who may.
  - id: hosted_off_card
    present: "open_providers and proxy_on and allowed"
    effect:
      - {set: {said: none}}
      - issue: hosted_off_card
        on_ok:      [{ask: hosted}, {ask: providers}, {ask: adapters}, {ask: owner}]
        on_refused: [{set: {said: declined}}, {ask: hosted}]
        on_fail:    [{set: {said: unknown}}, {ask: hosted}]
  - id: hosted_on_card
    present: "open_providers and proxy_on and barred and offered"
    effect:
      - {set: {said: none}}
      - issue: hosted_on_card
        on_ok:      [{ask: hosted}, {ask: providers}, {ask: adapters}, {ask: owner}]
        on_refused: [{set: {said: declined}}, {ask: hosted}]
        on_fail:    [{set: {said: unknown}}, {ask: hosted}]
  # Not a control: the line goes by itself after ten seconds.
  - {id: said_gone, present: "said != none", effect: [{set: {said: none}}]}

  # ── Add Provider
  # Closing the section lets the cloud form and its check go (they are remembered by the card).
  - {id: toggle_add, effect: [{toggle: open_add}, {drop: [check]}]}
  # Discover Servers (LocalLlmDiscovery.kt `DiscoverButton`): disabled while the search is out, and it says so.
  - {id: discover, present: open_add, slots: [reason], enabled: "discovery != pending", reason: mobile.llm_discovering, effect: [{set: {server_pick: false}}, {ask: discovery}]}
  # A found server: pressing it marks it chosen, which nothing on this screen reads. Nothing is asked of the server for
  # it, and it gets no key.
  - {id: select_server, per: server, present: servers, effect: [], was: "btn_llm_settings_select_server.${server.id}"}
  # Add as Provider: a server with one model, or none, is added at once; one with several opens the picker first.
  - id: add_server
    per: server
    present: "servers and not discovery.many"
    effect:
      - {set: {add_said: none}}
      - issue: add_server
        on_ok:      [{ask: providers}]
        on_refused: [{set: {add_said: declined}}, {ask: providers}]
        on_fail:    [{set: {add_said: unknown}}, {ask: providers}]
    was: "btn_llm_settings_add_server.${server.id}"
  - {id: add_server_pick, per: server, present: "servers and discovery.many and not server_pick", effect: [{set: {server_pick: true}}], was: "btn_llm_settings_add_server_pick.${server.id}"}
  - id: picker_add
    present: "server_pick and servers and discovery.many"
    effect:
      - {set: {server_pick: false, add_said: none}}
      - issue: add_server
        on_ok:      [{ask: providers}]
        on_refused: [{set: {add_said: declined}}, {ask: providers}]
        on_fail:    [{set: {add_said: unknown}}, {ask: providers}]
  - {id: picker_cancel, present: "server_pick and servers and discovery.many", effect: [{set: {server_pick: false}}]}
  # The cloud card's header opens and closes the form.
  - {id: cloud_toggle, present: open_add, effect: [{toggle: cloud_open}]}
  # Check Key & Fetch Models, offered while a key is typed and no list is held.
  - {id: check, present: "cloud_form and cloud_key != blank and check != pending and not listed_models", effect: [{ask: check}]}
  # Not a control: a live list picks its recommended model for the person (CloudProviderForm.kt `pickedForThePerson`);
  # a cached list picks nothing.
  - {id: auto_model, present: "cloud_form and check = ok and check.models = live and cloud_model = none", effect: [{set: {cloud_model: picked}}]}
  # Add: needs a model, because the AI assistant refuses a provider with none (llm_routes.py:920-934). The form closes
  # and the key is cleared at the press.
  - id: add_cloud
    present: "cloud_form and cloud_key != blank"
    slots: [reason]
    enabled: "cloud_model = picked"
    reason: mobile.settings_select_model
    effect:
      - {set: {add_said: none}}
      - issue: add_cloud
        on_ok:      [{ask: providers}]
        on_refused: [{set: {add_said: declined}}, {ask: providers}]
        on_fail:    [{set: {add_said: unknown}}, {ask: providers}]
      - {set: {cloud_key: blank, cloud_open: false}}
      - {drop: [check]}
  - {id: add_said_gone, present: "add_said != none", effect: [{set: {add_said: none}}]}

  # ── Advanced
  - {id: toggle_advanced, effect: [{toggle: open_advanced}]}
  # One of the four strategies (`StrategyOption`), offered once the bus said which one it uses.
  - id: pick_strategy
    per: strategy
    present: "open_advanced and bus = ok"
    effect:
      - {set: {adv_said: none}}
      - issue: set_strategy
        on_ok:      [{ask: bus}, {ask: providers}, {ask: hosted}, {ask: owner}]
        on_refused: [{set: {adv_said: declined}}, {ask: bus}]
        on_fail:    [{set: {adv_said: unknown}}, {ask: bus}]
    was: "btn_llm_settings_pick_strategy.$strategy"
  # Reset, on a provider whose breaker is not closed.
  - id: reset
    per: provider
    present: "breaker_rows and providers.tripped"
    effect:
      - {set: {adv_said: none}}
      - issue: reset_breaker
        on_ok:      [{ask: providers}, {ask: bus}, {ask: hosted}, {ask: owner}]
        on_refused: [{set: {adv_said: declined}}, {ask: providers}]
        on_fail:    [{set: {adv_said: unknown}}, {ask: providers}]
    was: "btn_llm_settings_reset.${provider.name}"
  # A provider's priority field opens its menu; an item sends that priority.
  - {id: priority_menu, per: provider, present: breaker_rows, effect: [{toggle: priority_open}], was: "btn_llm_settings_priority_menu.${provider.name}"}
  - id: set_priority
    prefix: mi
    per: priority
    present: "breaker_rows and priority_open"
    effect:
      - {set: {priority_open: false, adv_said: none}}
      - issue: set_priority
        on_ok:      [{ask: providers}, {ask: bus}, {ask: hosted}, {ask: owner}]
        on_refused: [{set: {adv_said: declined}}, {ask: providers}]
        on_fail:    [{set: {adv_said: unknown}}, {ask: providers}]
    was: "mi_llm_settings_set_priority.$priority"
  # The hosted switch. On: off in one step (the code confirms it; gap `hosted-off-confirmed`). Off: on for an owner
  # who signs in with Google or Apple; for one who signs in locally it is disabled and says why. While the owner is
  # not read, it is not drawn.
  - id: switch_off
    present: "open_advanced and allowed"
    effect:
      - {set: {adv_said: none}}
      - issue: hosted_off
        on_ok:      [{ask: hosted}, {ask: providers}, {ask: bus}, {ask: owner}]
        on_refused: [{set: {adv_said: declined}}, {ask: hosted}]
        on_fail:    [{set: {adv_said: unknown}}, {ask: hosted}]
  - id: switch_on
    present: "open_advanced and barred and owner = ok"
    slots: [reason]
    enabled: offered
    reason: mobile.setup_agent_hosted_absent
    effect:
      - {set: {adv_said: none}}
      - issue: hosted_on
        on_ok:      [{ask: hosted}, {ask: providers}, {ask: bus}, {ask: owner}]
        on_refused: [{set: {adv_said: declined}}, {ask: hosted}]
        on_fail:    [{set: {adv_said: unknown}}, {ask: hosted}]
  - {id: adv_said_gone, present: "adv_said != none", effect: [{set: {adv_said: none}}]}
```

**Reading the blocks.** Five sections in four parts (below): the page with the status overview and
Refresh; Adapters and Providers together, which share the one open-sheet slot that holds the two confirms; Add
Provider; and Advanced. Nothing here signs a row,
so no family of CC's `manifests/transitions.json` answers for a confirm: each write's confirm follows from its
`way_back` (registry draft 7: a rowless write with no way back is confirmed, one with a way back takes one step).
Removing an adapter or a provider is confirmed: no route this screen calls puts either back. Everything else takes
one step: a reload, a strategy, a reset and a priority are undone by another press, and turning hosted AI off is
undone by turning it on (open question §7.1). A read that has not answered draws nothing of its answer: no figures in
the overview, no strategy marked, no "none" in a list before the list came. Each write's outcome is one line that
goes by itself: the AI assistant's no and no answer are said apart, and each reads again what it may have
changed. After a write the AI assistant accepted, the code reads all five of the bus, the adapters, the providers, the hosted switch and the
owner (`loadStatus`); a write's `on_ok` asks those its own part draws, and each section's own read is asked by the
page's Refresh and on opening, which every other part sees as a free ask. Hosted AI is offered to turn on only to an
owner who signs in with Google or Apple; to one who signs in locally the switch is disabled and draws the wizard's
sentence (CIRISClient#389). Starting a model on this device stays closed (§4): the start card is never drawn
(draft fence below), and its closed note stands where it would be.

`--parts CSD-021` would cut finer; the parts below are the screen's sections, so that a section's toggle, its
controls and its outcome line are one part, and the open-sheet slot with both confirms is the Adapters and Providers
part.

```yaml csd:parts
crossings: [config, owner, hosted, adapters, bus, providers]
parts:
  page:
    inputs: [config, owner, hosted, adapters, bus, providers]
    instances: [page, config_state, mode_line, overview, status, auth, read_config, read_owner, read_hosted,
      read_adapters, read_bus, read_providers, refresh]
  sections:
    inputs: [config, owner, hosted, adapters, providers, open_adapters, open_providers, said, sheet, reload_adapter,
      remove_adapter, remove_provider, hosted_off_card, hosted_on_card]
    instances: [adapters_section, adapters_state, adapter, remove_adapter_sheet, providers_section, proxy_line,
      providers_state, provider, remove_provider_sheet, hosted_card, hosted_card_state, needs_provider_card, said_line,
      toggle_adapters, reload, remove_adapter, toggle_providers, remove_provider, hosted_off_card, hosted_on_card,
      said_gone]
  add:
    inputs: [providers, open_add, capability, discovery, check, server_pick, server_model, cloud_open, cloud_type,
      cloud_key, cloud_model, add_said, add_cloud, add_server]
    instances: [add_section, local_card, on_device_card, server_card, discovery_state, on_device_start, server,
      server_picker, server_model, cloud_card, cloud_type, cloud_key, check_wait, check_result, check_failed,
      cloud_model, add_said_line, read_capability, toggle_add, discover, select_server, add_server, add_server_pick,
      picker_add, picker_cancel, cloud_toggle, check, auto_model, add_cloud, add_said_gone]
  advanced:
    inputs: [owner, hosted, bus, providers, open_advanced, priority_open, adv_said, set_strategy, reset_breaker,
      set_priority, hosted_off, hosted_on]
    instances: [advanced_section, strategy_now, breaker, order_line, switch_card, switch_state, restart_line, adv_said_line,
      toggle_advanced, pick_strategy, reset, priority_menu, set_priority, switch_off, switch_on, adv_said_gone]
```

### 2.2 Where the code differs from the card

The model above is the screen as it should be drawn, under the names it derives (a `was:` holds what the Kotlin
writes for a keyed one). Where the code does something else, the difference is one entry below, and
`packaging/check_csd_code_gaps.py` proves each entry against the tree. Three are left: one waits for an answer (§7.1), and
two for the AI assistant, whose own work the page can only describe.

```yaml csd:code_gaps
- id: hosted-off-confirmed
  card: 'turning hosted AI off takes one step from both doors (L6: it signs no row and Turn back on undoes it); the code''s confirm is written under the draft fence below'
  code: 'the Advanced switch opens a confirm (btn_confirm_disable_ciris, btn_cancel_disable_ciris) and only its Disable sends; the Providers card''s Disable sends at once'
  issue: 'CIRISClient#728'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/LLMSettingsScreen.kt
  open_while: 'showDisableDialog = true'
  decides: 'Eric (the screen), CIRISConstitution (whether a way back that waits for a restart, or that this screen offers only to some owners, is a way back under L6): §7.1'
- id: priority-not-followed
  card: 'a provider''s priority is the order the AI assistant asks its providers in: the next one only where the one before it fails'
  code: 'the AI assistant (3.1.1, 3.1.2) saves the priority and its bus never finds it: it looks a provider up by `id(service)` (logic/buses/llm_bus.py:1643) and the registry keeps it under its `service_name` (logic/registries/base.py:136), so all count the same and the strategy picks among all of them. Hosted AI beside a person''s own provider (`ciris_proxy_fallback`), or one meant as a spare, gets messages whenever it is picked. The page says so above the menus (txt_llm_settings_order_line) and draws no priority on a row; both go back once a version follows it'
  issue: 'CIRISClient#706'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/LLMSettingsScreen.kt
  open_while: 'mobile\.llm_order_not_followed'
  blocked_on: 'CIRISAgent: its bus has to look a priority up under the name the provider is kept by'
- id: setup-provider-comes-back
  card: 'a provider that is removed is gone, with its key'
  code: 'the AI assistant (3.1.1, 3.1.2) keeps the lines that setup wrote for its provider (`<provider>_primary`), the key among them, and has it again after its next start; for `local_primary` only where it has a key that a person typed. The question before the removal says that it comes back and that its key stays saved'
  issue: 'CIRISClient#706'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/LLMSettingsScreen.kt
  open_while: 'mobile\.llm_remove_provider_effect_kept'
  blocked_on: 'CIRISAgent: removing such a provider has to clear its key, address and model lines (persistence/llm_providers.py `clear_primary_provider_env_vars`)'
```

The code's confirm in front of the Advanced switch, as the model would hold it were it ruled for. It is not gated:
`hosted_off` signs no row and Turn back on undoes it, so registry draft 7 refuses a confirm on it
(`rowless_undoable_confirmed`). It stays here until §7.1 is answered (gap `hosted-off-confirmed`), and its two tags
stay unclaimed. *Whose the mismatch is*: the card's open question, not the code's defect alone.

The fence also holds the tags in the Kotlin that no person can reach, each under an id so the gate knows they are
accounted for. *The back arrow* (`btn_back`): ScreenTopBar draws no navigationIcon inside the shell
(`ui/shell/ScreenTopBar.kt`, `LocalInsideShell`), and this screen is drawn only inside it (`CIRISApp.kt`, the `moreScreens`
arm; only Startup, Login, MeshUpgraded, Setup and ServerConnection are drawn outside, `showSidebar`). *Start Local
Server* (`card_start_local_server`, `btn_start_local_server`, LocalLlmDiscovery.kt): drawn only when
`onDeviceNotYet()` is null, which it never is while `ON_DEVICE_INFERENCE_ENABLED` is false (the owner's ruling of
2026-12-13, §4). *The old BYOK form* (`ProvidersContent`, `ProviderCard`: `input_llm_provider`,
`menu_provider_$key`, `txt_llm_on_device_not_yet.$key`, the default `txt_llm_on_device_not_yet`, `input_llm_model`,
`input_base_url`, `input_api_key`, `btn_save_settings`): private composables no call reaches, as are `CirisProxyContent`
and `LocalServersContent`. The form is removable, with what `SettingsViewModel` holds for it alone
(`onProviderChanged`, `saveSettings`): nothing but tests hangs on it. Nothing moves these into the gated blocks: deleting the code deletes the
ids here, and the start card comes back with the on-device switch (its own card change then).

```yaml csd5-draft
acts:
  # Never drawn: inside the shell ScreenTopBar has no navigationIcon. The shell's own back leaves.
  - {id: back, effect: [{leave: true}], was: btn_back}
  # Never drawn while ON_DEVICE_INFERENCE_ENABLED is false.
  - {id: start_local, effect: [], was: [card_start_local_server, btn_start_local_server]}
  # ProvidersContent: never called.
  - {id: byok_provider, effect: [], was: [input_llm_provider, "menu_provider_$key", "${LLM_ON_DEVICE_NOT_YET_TAG}.$key"]}
  - {id: byok_model, effect: [], was: input_llm_model}
  - {id: byok_base_url, effect: [], was: input_base_url}
  - {id: byok_key, effect: [], was: input_api_key}
  - {id: byok_save, effect: [], was: btn_save_settings}
  # The Advanced switch's confirm, as the code has it.
  - {id: switch_off_confirm, present: "open_advanced and allowed", effect: [{open: hosted_off_sheet}]}
writes:
  hosted_off: {via: {verb: POST, path: /v1/system/llm/ciris-services/disable}, sends: [], row: null, confirm: true, observed_by: hosted}
instances:
  - id: hosted_off_sheet
    primitive: ConfirmSheet
    while: "open_advanced and allowed"
    shows: []
    was: {confirm: btn_confirm_disable_ciris, cancel: btn_cancel_disable_ciris}
    confirm:
      - issue: hosted_off
        on_ok:      [{ask: hosted}]
        on_refused: [{set: {adv_said: declined}}, {ask: hosted}]
        on_fail:    [{set: {adv_said: unknown}}, {ask: hosted}]
```

### 2.3 What was seen on a node, and what was read

Nothing on this card was seen on a node for its CSD/5 blocks. No flow drives this screen (section 4 is unwritten),
no answer was kept and no run was recorded. The page is drawn and pressed over scripted answers in
`LlmSettingsPageTest`, with the real client and both view models, and `LlmSettingsWordsTest` draws every part and
every question of it with a bundle that has no Latin letter: a word that is left is written in code. Every answer,
refusal and `where:` above was read in source: CIRISServer
v0.7.5 (`d8beb4f8`; `src/auth/session.rs` `owner_hint`, `src/compose.rs` the brain fallback, `src/proxy.rs`),
CIRISAgent v3.0.13 (`ciris_engine/logic/adapters/api/routes/system/llm_routes.py`, `routes/system/adapters.py`,
`routes/setup/config.py`, `routes/setup/llm_routes.py`, `routes/setup/llm_validation.py`,
`middleware/held_allowlist.py`, `adapters/api/adapter.py`; `logic/persistence/llm_providers.py`,
`logic/runtime/service_initializer.py`), and this repo's Kotlin as named in section 2.1.

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| bus status | `GET /v1/system/llm/status` | CIRISAgent | live (`routes/system/llm_routes.py:327-396`, setup-or-ADMIN) |
| providers | `GET /v1/system/llm/providers` | CIRISAgent | live (`llm_routes.py:399-475`); names no model and no base URL |
| add one | `POST /v1/system/llm/providers` | CIRISAgent | live (`llm_routes.py:816-1027`); 400 with no model (`:920-934`), 409 for a name in use (`:890-898`) |
| remove one | `DELETE /v1/system/llm/providers/{name}` | CIRISAgent | live (`llm_routes.py:752-811`); a `<provider>_primary` keeps the `.env` lines that rebuild it at the next start, its key among them (§2.2 `setup-provider-comes-back`) |
| reorder | `PUT /v1/system/llm/providers/{name}/priority` | CIRISAgent | live (`llm_routes.py:665-745`): saved, and not followed (§2.2 `priority-not-followed`) |
| distribution strategy | `PUT /v1/system/llm/distribution` | CIRISAgent | live (`llm_routes.py:483-519`), in memory only |
| reset a breaker | `POST /v1/system/llm/providers/{name}/circuit-breaker/reset` | CIRISAgent | live (`llm_routes.py:527-589`) |
| breaker config | `PUT /v1/system/llm/providers/{name}/circuit-breaker/config` | CIRISAgent | live (`llm_routes.py:592-660`), **not called**: `LLMSettingsViewModel.updateCircuitBreakerConfig` has no caller |
| hosted-services status | `GET /v1/system/llm/ciris-services/status` | CIRISAgent | live (`llm_routes.py:1127-1145`) |
| turn hosted off | `POST /v1/system/llm/ciris-services/disable` | CIRISAgent | live (`llm_routes.py:1035-1078`) |
| turn hosted on | `POST /v1/system/llm/ciris-services/enable` | CIRISAgent | live (`llm_routes.py:1087-1117`, setup-or-ADMIN) — **called**: `enableCirisServices` from `btn_llm_settings_switch_on` and `btn_llm_settings_hosted_on_card`, so undoing `disable` needs no Start over (CSD-039 section 1.1) |
| how the owner signs in | `GET /v1/auth/owner-hint` | CIRISServer (the node, no session) | live (`src/auth/session.rs:1273-1310`) — `getOwnerHint`, from `LLMSettingsViewModel.readHostedAiOffer` |
| list a provider's models | `POST /v1/setup/list-models` | CIRISAgent | live (`setup/llm_routes.py:222-234`, setup-or-auth) — `CIRISApiClient.listModels`, from `checkLlmConfig` (`api/LlmConfigCheck.kt`, the cloud form's check). Opening the page sends no key (`TypedSecretsStayPutTest.openingSettingsSendsNoStoredKey`) |
| find a local server | `POST /v1/setup/discover-local-llm` | CIRISAgent | live (`setup/llm_routes.py:237-284`) — `CIRISApiClient.discoverLocalLlmServers`, from `LocalLlmDiscovery.kt` (`LocalLlmServerDiscovery`) |
| start the local server it found | `POST /v1/setup/start-local-server` | CIRISAgent (`setup/llm_routes.py:286`, setup-or-ADMIN) | **live, not reached from this screen** — `CIRISApiClient.startLocalLlmServer`, from `LocalLlmDiscovery.kt`, whose start card is never drawn while `ON_DEVICE_INFERENCE_ENABLED` is false (§4; §2.2's draft fence) |
| write the primary LLM to the agent's `.env` | `PUT /v1/setup/llm` | CIRISAgent (`setup/config.py:399`) | **live, not reached from this screen** — `CIRISApiClient.updateLlmConfig`, from `SettingsViewModel.saveSettings`, whose only button (`btn_save_settings`) is in `ProvidersContent`, which nothing calls |
| the model capability catalogue | `GET /v1/setup/models`, `GET /v1/setup/models/{provider_id}` | CIRISAgent (`setup/llm_routes.py:93, 138`; setup-only) | live, **not called** — only generated stubs. `list-models` asks the provider live; this is the agent's own table of what each model can do, and the card never shows it |
| `config:llm` as a record | — **unconfirmed** | CIRISAgent | blocks `building` for `llm_config_receipt` |

Nothing under `/v1/system/llm` exists on CIRISServer, which is correct — this
is the brain's configuration, not the node's.

### 3.1 Every route this screen calls (generated)

<!-- generated: python3 packaging/check_csd_routes.py --print CSD-021 (screen LLMSettings; heuristic) -->
| value | endpoint | owner | state |
|---|---|---|---|
| `getLlmConfig` | `GET /v1/setup/config` | CIRISAgent (front door) | called — `viewmodels/SettingsViewModel.kt:333` |
| `discoverLocalLlmServers` | `POST /v1/setup/discover-local-llm` | CIRISAgent (front door) | called — `ui/components/LocalLlmDiscovery.kt:154` |
| `startLocalLlmServer` | `POST /v1/setup/start-local-server` | CIRISAgent (front door) | called — `ui/components/LocalLlmDiscovery.kt:172` |
| `listAdapters` | `GET /v1/system/adapters` | CIRISAgent (front door) | called — `viewmodels/LLMSettingsViewModel.kt:231` |
| `removeAdapter` | `DELETE /v1/system/adapters/{}` | CIRISAgent (front door) | called — `viewmodels/LLMSettingsViewModel.kt:315` |
| `reloadAdapter` | `PUT /v1/system/adapters/{}/reload` | CIRISAgent (front door) | called — `viewmodels/LLMSettingsViewModel.kt:298` |
| `disableCirisServices` | `POST /v1/system/llm/ciris-services/disable` | CIRISAgent (front door) | called — `viewmodels/LLMSettingsViewModel.kt:471` |
| `getCirisServicesStatus`, `getLlmConfig` | `GET /v1/system/llm/ciris-services/status` | CIRISAgent (front door) | called — `viewmodels/LLMSettingsViewModel.kt:225, viewmodels/SettingsViewModel.kt:333` |
| `updateLlmDistributionStrategy` | `PUT /v1/system/llm/distribution` | CIRISAgent (front door) | called — `viewmodels/LLMSettingsViewModel.kt:325` |
| `getLlmProviders` | `GET /v1/system/llm/providers` | CIRISAgent (front door) | called — `viewmodels/LLMSettingsViewModel.kt:241` |
| `addLlmProvider` | `POST /v1/system/llm/providers` | CIRISAgent (front door) | called — `viewmodels/LLMSettingsViewModel.kt:406, viewmodels/LLMSettingsViewModel.kt:426` |
| `deleteLlmProvider` | `DELETE /v1/system/llm/providers/{}` | CIRISAgent (front door) | called — `viewmodels/LLMSettingsViewModel.kt:391` |
| `resetLlmCircuitBreaker` | `POST /v1/system/llm/providers/{}/circuit-breaker/reset` | CIRISAgent (front door) | called — `viewmodels/LLMSettingsViewModel.kt:334` |
| `updateLlmProviderPriority` | `PUT /v1/system/llm/providers/{}/priority` | CIRISAgent (front door) | called — `viewmodels/LLMSettingsViewModel.kt:365` |
| `getLlmBusStatus` | `GET /v1/system/llm/status` | CIRISAgent (front door) | called — `viewmodels/LLMSettingsViewModel.kt:237` |

**This card and Adapters (CSD-020) are two doors to one act, on purpose.** Both
call `DELETE /v1/system/adapters/{id}` and `PUT /v1/system/adapters/{id}/reload`
(the route map's duplicate pair 8). Adapters manages every adapter; this card
shows only the ones whose `services_registered` includes `LLM`
(`LLMSettingsViewModel.kt` `bringsModel`), because a person fixing "what is my agent
thinking with" should not have to find the brain's adapter among the
communication ones. Same routes, same act, narrower list — so this card keeps
its two controls and does not grow others (no configure, no add), and CSD-020
stays the owner of adapter management. CSD-020 §3.1 records the same agreement
from its side.

## 4. Flow (how)

Open More › the AI assistant › LLM, then the Advanced section (`btn_llm_settings_toggle_advanced`).

```yaml
expect:
  state: populated
  visible: [card_llm_settings_switch_card, btn_llm_settings_switch_off]
```

Add a provider: `btn_llm_settings_cloud_toggle` → type, key, check, model, Add.

```yaml
expect:
  visible: [opt_llm_settings_cloud_type, input_llm_settings_cloud_key, btn_llm_settings_check]
```

```yaml
expect:
  visible: [opt_llm_settings_cloud_model, btn_llm_settings_add_cloud]
```

Turn hosted services off: `btn_llm_settings_switch_off`. In the model this is one step (§2.1; open question §7.1);
the code opens the confirm below first (gap `hosted-off-confirmed`), and the Providers card's own Disable button
sends at once.

**Turning hosted on is for an owner who signed in with Google or Apple** (CIRISClient#389, Eric's
narrowing of 2026-12-10: a local-login owner cannot switch to hosted AI, and there is no linking
step to get there). The screen asks the node how its owner signs in (`GET /v1/auth/owner-hint`,
`oauth_provider`; served by the node on 0.5 and on 0.6, `src/auth/session.rs`) and then:

| the owner signs in with | `btn_llm_settings_switch_on`, `btn_llm_settings_hosted_on_card` | said |
|---|---|---|
| Google or Apple | offered | the restart line, as before |
| a password (`oauth_provider` null) | the switch is disabled, the button is absent | the wizard's sentence (`mobile.setup_agent_hosted_absent`): `btn_llm_settings_switch_on__reason`, `txt_llm_settings_needs_provider_card` |
| not read (the read failed, or no owner) | neither is drawn | nothing: the screen does not claim either |

Turning hosted OFF stays open to everyone, and `enableCirisServices` sends nothing unless the owner
is a provider owner (`hostedAiOfferFor`, `HostedAiOfferTest`). In the third row the switch is left
out until the owner is read, because either sentence would be a guess and L5 refuses a disabled
control with none.

```yaml
expect:
  visible: [btn_confirm_disable_ciris, btn_cancel_disable_ciris]
```

**The model on this device is closed** (the owner's ruling, 2026-12-13, verbatim: "Disable on device
LLM inference as an option behind "needs more testing, coming soon or use BYOK""). The switch is one
constant, `ON_DEVICE_INFERENCE_ENABLED` (`SetupRequest.kt`), `false` on every device, whatever the
capability check (`LocalInferenceCapability`) says; that check and its own "coming soon" block stay
for when it re-opens. The reason, everywhere it is drawn, is `mobile.on_device_not_yet`: "Needs more
testing. Coming soon. For now, use your own API key with a provider (BYOK)."

| where | while it is closed |
|---|---|
| the old provider picker (`input_llm_provider`, its row `menu_provider_mobile_local`) | **not drawn on this screen**: it is in `ProvidersContent`, which nothing calls (§2.2's draft fence). The view-model guard stands (`onProviderChanged` refuses it, `refusesOnDevicePick`), and the wizard draws the closed row (CSD-083) |
| Add provider, "On this device" | the **last** of the three cards, as in setup (CSD-083 §2.3.1; Eric, 2026-12-26). On a capable device only the reason (`txt_llm_settings_on_device_card`), without "available" above it |
| "Start Local Inference" (`card_start_local_server`, `btn_start_local_server`) | **absent** on a capable device; the reason is drawn in its place (`txt_llm_settings_on_device_start`), so nothing starts a model here |
| an agent that already runs on it (provider `mobile_local`) | **not switched off.** Its provider stays in the bus's list like any other; the note under the current provider (`txt_llm_on_device_not_yet`) and the "On-Device (Local Gemma 4)" line were drawn by `ProvidersContent`, which nothing calls, so this screen no longer draws them |

Nobody can newly pick it; nobody already on it loses it. The view-model half is covered by
`OnDeviceNotYetTest`; the screen half of rows one and four is code no person reaches.

## 5. QA plan

**Platforms.** All five. `discoverLocalLlmServers` uses mDNS and a 12-second
probe; it is driven only on desktop, where a stub server can be stood up.

**Not tested here.** A real provider key (CI has none); `btn_llm_settings_check` is
driven against a stub. The circuit breaker cannot be opened on demand without
a failing provider, so `txt_llm_settings_breaker` is asserted over a scripted answer only
(`LlmSettingsPageTest`).

**Read from source, not observed on a node.** Every `where:`, every answer and every outcome of §2.1 (§2.3).
A flow that drives §4 on a real node is what moves them from read to seen.

## 6. Card vs API vs CC — the delta

1. **Placement is right.** Agent-only, under More › the AI assistant (CSD-149
   §2.7), is exactly where a brain's substrate belongs. No change.
2. **Whose setting is it?** The AGENT's — but paid for by the PERSON. The key
   in `input_llm_settings_cloud_key` is the person's, and the screen says nothing about where
   it goes or whether it is stored. `AdapterConfigData` at least documents
   "sanitized — no secrets"; this screen has no equivalent note.
3. **The breaker is drawn, one section away.** Advanced draws each provider's
   breaker (Healthy / Paused after errors / Testing Recovery, with Reset), the
   Providers list says the same on the provider's row, and the overview counts
   the paused ones. A bus that was not answered has no figures and no chip, and a
   figure its answer left out is drawn as "—", never as a 0.
   Neither the list nor anything else here says which model a provider is asked
   for (§2, `llm_model_id`).
4. **`enable` is reachable — closed.** `enableCirisServices` calls the route
   (`CirisServicesToggleTest`), so undoing `disable` needs no Start over (CSD-039 section 1.1); the
   copy says it applies after the AI assistant restarts, which is what the route does.
   The answer's `disabled: false` is taken as applied, and the status is read again
   (`LlmSettingsPageTest`).
5. **CC gap — ask (CIRISAgent).** Publish the running LLM configuration as a
   `config:llm` row under CC 3.1.9 / CC 3.4.5 (self-or-owner). Today "what is
   my agent thinking with" is answerable only by reading this screen, which is
   the definition of inferring configuration from behaviour rather than from a
   record — the thing CC 3.1.9 exists to replace. Emit it at `cohort_scope:
   self` by the CC 3.4.5.1 smallest-scope default; the provider name and model
   id are not secrets but the base URL of a home LAN server is.

## 7. Open questions (who decides)

1. **Is turning hosted AI off confirmed?** (Eric for the screen; CIRISConstitution for whether a way back that
   waits for a restart, or that this screen offers only to some owners, is a way back under L6.) It signs no row.
   The model reads `POST .../enable` as its way back, so registry draft 7 makes it one step
   (`rowless_undoable_confirmed` refuses a confirm), which the model holds. Calling it a stop (CSD-145) would not
   change that: it is reached by navigating, and a navigated stop that can be undone takes one step. A confirm
   follows only if the answer is "no way back", and two things argue for that and are not ruled: Turn back on
   clears the flag at once but the hosted providers return only when the AI assistant next restarts, which nothing
   on this screen does, so an owner who has added no provider of their own is left with nothing to think with until
   then; and this screen offers Turn back on only to an owner who signs in with Google or Apple (CIRISClient#389:
   hosted AI is billed to that account), so for a local-login owner, or one whose sign-in was not read, the way back
   is not here. If that is the ruling, the write splits by `offered`: one step where Turn back on is offered,
   confirmed (`way_back: none`) where it is not. The code confirms the switch and not the Providers card's button.
   Until it is answered the code's confirm is in §2.2's draft fence.
2. **Should removing a BYOK provider be confirmed?** (Eric.) The model confirms it, by the reading CSD-020 gives an
   adapter's removal (no route this screen calls puts it back without the key typed again). If a removal that
   only costs retyping a key is to take one step, the write splits into two and the boot primaries keep the confirm.

