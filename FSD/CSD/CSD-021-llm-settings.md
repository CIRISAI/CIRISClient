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
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:llm_provider_name
    use: read
    type: string
    example: "openai"
    renders: "openai_byok — a provider row of the bus (`GET /v1/system/llm/providers`), untagged today (§2.2 gap `parts-untagged`)"
    tag: "proposed:row_llm_settings_provider"
  - ceg: x_private:llm_model_id
    use: read
    type: string
    example: "gpt-4o-mini"
    renders: "NOT DRAWN. The provider list's answer names no model (LLMProviderStatus: name, healthy, enabled, priority, metrics, circuit_breaker), and the one composable that drew the configured model (`ProvidersContent`, the old BYOK form) is never called (§2.2). The model is chosen only while adding a provider (`input_add_provider_model`)"
    tag: "proposed:txt_llm_settings_provider_model"
  - ceg: x_private:llm_base_url
    use: read
    type: string
    example: "http://192.168.1.40:11434/v1"
    renders: "NOT DRAWN for a provider the bus holds, for the same reason; a discovered server's address is drawn on its row while adding it (`server_${server.id}`)"
    tag: "proposed:txt_llm_settings_provider_url"
  - ceg: x_private:llm_api_key
    use: read
    type: string
    example: "sk-…redacted"
    renders: "Your key — typed while adding a cloud provider, masked; the app posts it to the AI assistant and does not keep it (AddProviderCard clears it at the press)"
    tag: input_add_provider_api_key
  - ceg: x_private:llm_provider_priority
    use: read
    type: int
    example: 1
    renders: "Primary / Backup / Last Resort — the order the bus tries providers in, a menu per provider under Advanced (`PUT /v1/system/llm/providers/{name}/priority`)"
    tag: "priority_${provider.name}"
  - ceg: x_private:llm_circuit_breaker_state
    use: display-only
    type: "enum[closed,open,half_open]"
    example: "open"
    renders: "Paused due to errors — drawn per provider under Advanced (ProviderCircuitBreakerRow: Active and protecting / Paused due to errors / Testing recovery..., with Reset when not closed), and as a count in the status overview (`N provider(s) paused`); untagged (gap `parts-untagged`)"
    tag: "proposed:txt_llm_settings_breaker"
  - ceg: x_private:ciris_services_enabled
    use: read
    type: bool
    example: true
    renders: "Use CIRIS's hosted models — a switch under Advanced. Turning it off takes one step in the model (§2.1: the enable route undoes it); the code puts a confirm in front of the switch and none in front of the Disable button on the Providers card (gap `hosted-off-confirmed`, open question §7.1)"
    tag: switch_ciris_services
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
populated: {tag: "proposed:llm_providers_list"}
empty:     {tag: llm_providers_empty, renders: "'No providers registered' — in the model only when the read ANSWERED with none; the code also draws it before the first answer and while a read is out, because `llmReadState` sees an empty list and no error (gap `empty-before-answer`). The add section stays the one useful next action"}
loading:   {tag: "proposed:llm_loading", renders: "a progress affordance and no sentence"}
error:     {tag: llm_providers_error, renders: "a persistent sentence with the reason where the list would be (`llm_providers_error`, and `llm_adapters_error` for the adapter list). Before the setup review a failed `GET /v1/system/llm/providers` or `GET /v1/system/adapters` became an empty list and read exactly like 'none' (`LlmSettingsReadStateTest`, red against it). Action failures still use the transient snackbar"}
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
  # What the last write of a part came to, said until the snackbar goes (LLMSettingsScreen.kt:169-182): the AI
  # assistant said no (declined), or no answer came (unknown). The code says both alike (gap `outcomes-transient`).
  said:     {type: enum, values: [none, declined, unknown]}
  adv_said: {type: enum, values: [none, declined, unknown]}
  add_said: {type: enum, values: [none, declined, unknown]}
  # A provider's priority menu is open (ProviderCircuitBreakerRow `priorityExpanded`, remembered by the row).
  priority_open: {type: bool, lives_while: "open_advanced and providers = ok and providers.rows"}
  # The cloud form (AddProviderCard): open, the provider picked, the key typed, the model chosen. Remembered by the
  # card, so closing the Add section lets them go; the key is cleared at the press of Add.
  cloud_open:  {type: bool, lives_while: open_add}
  cloud_type:  {type: enum, values: [openai, other], lives_while: open_add}
  cloud_key:   {type: text, lives_while: open_add}
  cloud_model: {type: enum, values: [none, picked], lives_while: "open_add and check = ok and check.models in [live, cached]"}
  # The model picker of a found server that lists more than one model (LocalLlmDiscovery.kt:264-338).
  server_pick: {type: bool, lives_while: "open_add and discovery = ok and discovery.found and discovery.many"}
reads:
  # GET /v1/setup/config (CIRISAgent v3.0.13, ciris_engine/logic/adapters/api/routes/setup/config.py:309-343;
  # `_require_auth_if_configured` :268-284), then GET /v1/system/llm/ciris-services/status (CIRISApiClient.getLlmConfig).
  #   200 {data: {llm_provider, llm_base_url, llm_model, ...}} from the assistant's environment.
  #   401 "Authentication required" (config.py:280-284): a sentence, no id, so `failed`, as a 5xx, the node's 502
  #   (src/proxy.rs:283) and a timeout are. The owner's stop (423 {detail: {kind: stopped_by_owner}},
  #   middleware/held_allowlist.py) is drawn by the shell's notice on every screen (registry draft 7, notice_stop);
  #   this card draws a read it refuses as one that could not be read, for this read and every read below.
  # `proxy`: the client's own reading, "CIRIS proxy" when the status says hosted is allowed and the base URL names
  # ciris or proxy (CIRISApiClient.kt `urlIsCirisProxy`). It is who serves the requests, not whether hosted is allowed;
  # but it is false whenever the status asked here said barred, so the Providers section's hosted card (and its Turn
  # back on) is drawn while hosted is barred only between a Disable on this visit and the next configuration read
  # (the next visit, or Refresh). The model keeps `proxy` and `hosted` apart, which allows that window.
  # In BYOK mode the configuration read also posts the key this device stored for the provider to
  # POST /v1/setup/list-models, whose answer only the never-called old form reads: not modelled (gap
  # `open-lists-models-unread`).
  config:
    via: {verb: GET, path: /v1/setup/config}
    of: []
    carries:
      proxy: {type: bool, facet: data}
  # GET /v1/auth/owner-hint, served by the node itself, no session (CIRISServer v0.7.5 src/auth/session.rs:1273-1310,
  # router :1325). 200 {owner_hint: null | {masked_email, first_name, auth_type, oauth_provider}}; 503 "store: ..."
  # (:1278), which is `failed`. `offered`: oauth_provider is a sign-in provider (Google or Apple), the owner's ruling
  # of CIRISClient#389 (SetupSteps.kt `hostedAiOfferFor`). A null hint (no owner yet; not reachable by a signed-in
  # owner) is not offered.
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
  # services_registered names LLM (LLMSettingsViewModel.loadStatus). 200 {data: {adapters, total_count, running_count}}.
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
  providers:
    via: {verb: GET, path: /v1/system/llm/providers}
    of: []
    carries:
      rows:    {type: bool, facet: data}
      tripped: {type: bool, facet: data}
    where:
      - "providers.rows or not providers.tripped"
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
  # (:276-284): a sentence and no id, so this card reads it as `failed` (gap `scan-error-as-none`).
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
  # provider and the key (LlmConfigCheck.kt `checkLlmConfig`: with no model chosen yet it skips validate-llm and the
  # list is the key's check, :164-201). 200 {data: {provider, models, total_count, source, error}}
  # (setup/llm_validation.py:773-820): `live`, the provider's own list; `cached`, the static table the agent falls back
  # to when the key is refused or the provider does not answer (:776-811); `none`, an empty list. A non-2xx is
  # `failed` (CIRISApiClient.listModels returns source "error" with no models, which the check draws as a failure).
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
  # :776, 500 :781, sentences). Unregisters the provider and deletes its saved configuration, graph and .env
  # (persist_delete_provider; for a boot primary, any `<provider>_primary`, it comments out the .env lines that
  # rebuild it at start, persistence/llm_providers.py:385-420). The key it was added with is not kept by this
  # device, so putting it back is typing the key again, and a boot primary comes back only by running setup again: no
  # way back, so it is confirmed, by the same reading CSD-020 gives an adapter's removal.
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
  # ── The page and its status overview (LLMSettingsScreen.kt:282-298, :414-555).
  - {id: page, primitive: CardShell}
  # The AI configuration's read. The code draws `llm_loading` in place of every section while it is out (gap
  # `page-waits-for-config`); the model draws it as this block only.
  - id: config_state
    primitive: StateBlock
    of: config
    states:
      idle:      "config = idle"
      loading:   "config = pending"
      error:     "config = failed"
      populated: "config = ok"
    was: {loading: llm_loading}
  # Mode: CIRIS Proxy or BYOK, the configuration's `proxy`.
  - {id: mode_line, primitive: FieldRow, of: config, present: "config = ok"}
  - {id: overview, primitive: CardShell}
  # The bus's figures: distribution, providers healthy, latency, uptime, error rate, and the paused-providers chip.
  # Drawn only from an answer (gap `bus-failure-drawn-as-values`).
  - id: status
    primitive: StateBlock
    of: bus
    states:
      idle:      "bus = idle"
      loading:   "bus = pending"
      error:     "bus = failed"
      populated: "bus = ok"
  - {id: auth, primitive: CardShell}

  # ── Adapters (:301-314, :586-743): the LLM adapters, each with Reload and Remove.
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
    was: {error: llm_adapters_error, empty: llm_adapters_empty}
  - {id: adapter, primitive: ItemRow, of: adapters, per: adapter, present: adapter_rows}
  - id: remove_adapter_sheet
    primitive: ConfirmSheet
    while: adapter_rows
    shows: []
    confirm:
      - issue: remove_adapter
        on_ok:      [{set: {said: none}}, {ask: adapters}, {ask: providers}, {ask: hosted}, {ask: owner}]
        on_refused: [{set: {said: declined}}, {ask: adapters}]
        on_fail:    [{set: {said: unknown}}, {ask: adapters}]

  # ── Providers (:317-334, :833-1011): the bus's providers, and the hosted card when CIRIS serves the requests.
  - {id: providers_section, primitive: CardShell}
  # "Using CIRIS proxy", with the sign-in provider's name.
  - {id: proxy_line, primitive: FieldRow, of: config, present: "open_providers and proxy_on"}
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
    was: {error: llm_providers_error, empty: llm_providers_empty, populated: llm_providers_list}
  # A provider: its name, health, priority badge, status and request count.
  - {id: provider, primitive: ItemRow, of: providers, per: provider, present: provider_rows}
  - id: remove_provider_sheet
    primitive: ConfirmSheet
    while: provider_rows
    shows: []
    confirm:
      - issue: remove_provider
        on_ok:      [{set: {said: none}}, {ask: providers}, {ask: adapters}, {ask: hosted}, {ask: owner}]
        on_refused: [{set: {said: declined}}, {ask: providers}]
        on_fail:    [{set: {said: unknown}}, {ask: providers}]
  # CirisServicesCard (:1017-1111): drawn while CIRIS serves the requests.
  - {id: hosted_card, primitive: CardShell, present: "open_providers and proxy_on"}
  - {id: hosted_card_state, primitive: FieldRow, of: hosted, present: "open_providers and proxy_on and hosted = ok"}
  # Hosted is off and the owner signs in locally: the wizard's sentence, and no button (CIRISClient#389).
  - {id: needs_provider_card, primitive: FieldRow, of: owner, present: "open_providers and proxy_on and barred and owner = ok and not owner.offered", was: txt_ciris_services_needs_provider}
  - {id: said_line, primitive: FieldRow, present: "said != none"}

  # ── Add Provider (:337-360, :1888-2146): on this device, a server found on the network, a cloud provider.
  - {id: add_section, primitive: CardShell}
  - {id: local_card, primitive: CardShell, present: open_add}
  # A capable device: "Device capable", and why starting a model here is closed (mobile.on_device_not_yet).
  - {id: on_device_card, primitive: FieldRow, of: capability, present: "open_add and capability = ok and capability.capable", was: "${LLM_ON_DEVICE_NOT_YET_TAG}.card"}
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
  - {id: on_device_start, primitive: FieldRow, of: capability, present: "open_add and capability = ok and capability.capable and (discovery = idle or (discovery = ok and not discovery.found))", was: "${LLM_ON_DEVICE_NOT_YET_TAG}.start"}
  - {id: server, primitive: ItemRow, of: discovery, per: server, present: servers}
  # The model picker of a server with several models; its first model is picked as it opens.
  - {id: server_picker, primitive: CardShell, of: discovery, present: "server_pick and servers and discovery.many"}
  - {id: cloud_card, primitive: CardShell, present: open_add}
  - {id: cloud_type, primitive: Choice, var: cloud_type, present: cloud_form, on_change: [{drop: [check]}], was: [input_add_provider_type, "menu_provider_$id"]}
  - {id: cloud_key, primitive: Field, var: cloud_key, present: cloud_form, on_change: [{drop: [check]}], was: input_add_provider_api_key}
  # Fetching models..., the check's verdict (key, models, chosen model), and its failure.
  - {id: check_wait, primitive: FieldRow, present: "cloud_form and check = pending"}
  - {id: check_result, primitive: FieldRow, of: check, present: "cloud_form and check = ok"}
  - {id: check_failed, primitive: FieldRow, present: "cloud_form and check = failed"}
  - {id: cloud_model, primitive: Choice, var: cloud_model, present: "cloud_form and listed_models", was: [input_add_provider_model, "menu_model_$model"]}
  - {id: add_said_line, primitive: FieldRow, present: "add_said != none"}

  # ── Advanced (:363-376, :2266-2491): how the bus picks, each provider's breaker and priority, the hosted switch.
  - {id: advanced_section, primitive: CardShell}
  # The strategy the bus answered, marked among the four.
  - {id: strategy_now, primitive: FieldRow, of: bus, present: "open_advanced and bus = ok"}
  # A provider's breaker: Active and protecting, Paused due to errors, or Testing recovery.
  - {id: breaker, primitive: FieldRow, of: providers, per: provider, present: breaker_rows}
  - {id: switch_card, primitive: CardShell, present: open_advanced, was: card_ciris_services}
  # Disabled, Using CIRIS proxy, or Available but not in use (the status and the configuration's `proxy`).
  - {id: switch_state, primitive: FieldRow, of: hosted, present: "open_advanced and hosted = ok"}
  # Off, for an owner who may turn it on: it applies after the AI assistant restarts.
  - {id: restart_line, primitive: FieldRow, of: owner, present: "open_advanced and barred and offered"}
  - {id: adv_said_line, primitive: FieldRow, present: "adv_said != none"}
```

```yaml csd:acts
acts:
  # The screen's composition, not controls: as it opens it reads the configuration (SettingsViewModel.refresh) and
  # the bus, the adapters, the providers, the hosted switch and the owner (LLMSettingsViewModel.loadStatus,
  # LLMSettingsScreen.kt:148-151), and probes this device.
  - {id: read_config,     present: "config = idle",     effect: [{ask: config}]}
  - {id: read_owner,      present: "owner = idle",      effect: [{ask: owner}]}
  - {id: read_hosted,     present: "hosted = idle",     effect: [{ask: hosted}]}
  - {id: read_adapters,   present: "adapters = idle",   effect: [{ask: adapters}]}
  - {id: read_bus,        present: "bus = idle",        effect: [{ask: bus}]}
  - {id: read_providers,  present: "providers = idle",  effect: [{ask: providers}]}
  - {id: read_capability, present: "capability = idle", effect: [{ask: capability}]}
  # The top bar's refresh asks all six again (:253-258; gap `refresh-test-path`).
  - id: refresh
    effect: [{ask: config}, {ask: owner}, {ask: hosted}, {ask: adapters}, {ask: bus}, {ask: providers}]
    was: btn_refresh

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
  - {id: remove_adapter, per: adapter, present: adapter_rows, effect: [{set: {said: none}}, {open: remove_adapter_sheet}]}

  # ── Providers
  - {id: toggle_providers, effect: [{toggle: open_providers}]}
  - {id: remove_provider, per: provider, present: provider_rows, effect: [{set: {said: none}}, {open: remove_provider_sheet}]}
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
    was: btn_enable_ciris_services
  # Not a control: the snackbar goes by itself after a few seconds.
  - {id: said_gone, present: "said != none", effect: [{set: {said: none}}]}

  # ── Add Provider
  # Closing the section lets the cloud form and its check go (they are remembered by the card).
  - {id: toggle_add, effect: [{toggle: open_add}, {drop: [check]}]}
  # Discover Servers (LocalLlmDiscovery.kt:355-383): disabled while the search is out, and it says so.
  - {id: discover, present: open_add, enabled: "discovery != pending", reason: mobile.llm_discovering, effect: [{set: {server_pick: false}}, {ask: discovery}], was: btn_discover_servers}
  # A found server: pressing it marks it chosen (SettingsViewModel.selectServer), which nothing on this screen reads.
  - {id: select_server, per: server, present: servers, effect: [], was: "server_${server.id}"}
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
    was: "btn_add_provider_${server.id}"
  - {id: add_server_pick, per: server, present: "servers and discovery.many and not server_pick", effect: [{set: {server_pick: true}}], was: "btn_add_provider_${server.id}"}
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
  - {id: cloud_toggle, present: open_add, effect: [{toggle: cloud_open}], was: card_add_provider}
  # Check Key & Fetch Models, offered while a key is typed and no list is held.
  - {id: check, present: "cloud_form and cloud_key != blank and check != pending and not listed_models", effect: [{ask: check}], was: btn_fetch_models}
  # Not a control: a live list picks its recommended model for the person (AddProviderCard, :1311-1316); a cached
  # list picks nothing.
  - {id: auto_model, present: "cloud_form and check = ok and check.models = live and cloud_model = none", effect: [{set: {cloud_model: picked}}]}
  # Add: needs a model, because the AI assistant refuses a provider with none (llm_routes.py:920-934; gap
  # `add-without-model`). The form closes and the key is cleared at the press, as the code does.
  - id: add_cloud
    present: "cloud_form and cloud_key != blank"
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
    was: btn_add_provider_submit
  - {id: add_said_gone, present: "add_said != none", effect: [{set: {add_said: none}}]}

  # ── Advanced
  - {id: toggle_advanced, effect: [{toggle: open_advanced}]}
  # One of the four strategies (StrategyOption, :2286-2309), offered once the bus said which one it uses.
  - id: pick_strategy
    per: strategy
    present: "open_advanced and bus = ok"
    effect:
      - {set: {adv_said: none}}
      - issue: set_strategy
        on_ok:      [{ask: bus}, {ask: providers}, {ask: hosted}, {ask: owner}]
        on_refused: [{set: {adv_said: declined}}, {ask: bus}]
        on_fail:    [{set: {adv_said: unknown}}, {ask: bus}]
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
  # A provider's priority field opens its menu; an item sends that priority.
  - {id: priority_menu, per: provider, present: breaker_rows, effect: [{toggle: priority_open}], was: "priority_${provider.name}"}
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
    was: "priority_${provider.name}_$priority"
  # The hosted switch. On: off in one step (the code confirms it; gap `hosted-off-confirmed`). Off: on for an owner
  # who signs in with Google or Apple; for one who signs in locally it is disabled and says why. While the owner is
  # not read, the model does not draw it (gap `switch-drawn-without-reason`).
  - id: switch_off
    present: "open_advanced and allowed"
    effect:
      - {set: {adv_said: none}}
      - issue: hosted_off
        on_ok:      [{ask: hosted}, {ask: providers}, {ask: bus}, {ask: owner}]
        on_refused: [{set: {adv_said: declined}}, {ask: hosted}]
        on_fail:    [{set: {adv_said: unknown}}, {ask: hosted}]
    was: switch_ciris_services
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
    was: {root: switch_ciris_services, reason: txt_ciris_services_needs_provider}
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
the overview, no strategy marked, no "none" in a list before the list came. Each write's outcome is one line until
the snackbar goes: the AI assistant's no and no answer are said apart, and each reads again what it may have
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
    inputs: [providers, open_add, capability, discovery, check, server_pick, cloud_open, cloud_type, cloud_key,
      cloud_model, add_said, add_cloud, add_server]
    instances: [add_section, local_card, on_device_card, server_card, discovery_state, on_device_start, server,
      server_picker, cloud_card, cloud_type, cloud_key, check_wait, check_result, check_failed, cloud_model,
      add_said_line, read_capability, toggle_add, discover, select_server, add_server, add_server_pick, picker_add,
      picker_cancel, cloud_toggle, check, auto_model, add_cloud, add_said_gone]
  advanced:
    inputs: [owner, hosted, bus, providers, open_advanced, priority_open, adv_said, set_strategy, reset_breaker,
      set_priority, hosted_off, hosted_on]
    instances: [advanced_section, strategy_now, breaker, switch_card, switch_state, restart_line, adv_said_line,
      toggle_advanced, pick_strategy, reset, priority_menu, set_priority, switch_off, switch_on, adv_said_gone]
```

### 2.2 Where the code differs from the card

The model above is the screen as it should be drawn. The code draws most of it, under its old tags (the `was:`
entries). Where it does something else, the difference is one entry below, and
`packaging/check_csd_code_gaps.py` proves each entry against the tree. The largest: a read that has not answered is
drawn as values (the overview's figures, the strategy, "on" for the hosted switch, "none" for a list); removing an
adapter, and removing any provider but two, takes one tap; Add sends a provider with no model, which the AI
assistant refuses; turning hosted AI off also deletes the local primary; and a successful Turn back on is reported
as a failure.

```yaml csd:code_gaps
- id: page-waits-for-config
  card: 'every section is drawn whatever the configuration read says; the read has its own block (state_llm_settings_config_state), loading while it is out'
  code: 'while SettingsViewModel.isLoading (the configuration read, on every open) the screen draws llm_loading in place of every section, the bus, the adapters and the providers included'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/LLMSettingsScreen.kt
  open_while: 'if \(isLoading\) \{\s*Box\(\s*modifier = modifier\s*\.fillMaxSize\(\)\s*\.padding\(paddingValues\)\s*\.testable\("llm_loading"\)'
- id: config-failure-drawn-as-config
  card: 'a configuration read that got no answer, or an answer with no reason id, is drawn as failed (state_llm_settings_config_state__error), and nothing that depends on whether CIRIS serves the requests (the mode line, the proxy line, the hosted card) is drawn from it'
  code: 'SettingsViewModel.loadLlmConfig falls back to the .env file or secure storage and sets isCirisProxy from it, so the Mode line, the Providers section''s proxy line and the hosted card follow values the AI assistant did not send'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SettingsViewModel.kt
  open_while: 'falling back to \.env'
- id: hosted-failure-read-as-allowed
  card: 'the hosted switch, its line and the hosted card''s buttons are drawn from an answer of GET /v1/system/llm/ciris-services/status only'
  code: 'cirisServicesEnabled starts true, getCirisServicesStatus returns true for a non-2xx or an exception, and loadStatus keeps true for a failure ("Default to enabled if we can''t check"), so before an answer and after a failed read the switch is drawn on and Disable is offered'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/LLMSettingsViewModel.kt
  open_while: 'true // Default to enabled if we can.t check'
- id: bus-failure-drawn-as-values
  card: 'the overview''s figures, the paused-providers chip and the strategy marked under Advanced are drawn from an answer of GET /v1/system/llm/status only (state_llm_settings_status, txt_llm_settings_strategy_now); before it, and after a failure, none is drawn (CSD/5 L3, L4)'
  code: 'StatusOverviewCard draws "0/0 healthy", "Automatic", "-" and the Healthy chip for a bus status that is null, and AdvancedSettingsContent marks Automatic (LATENCY_BASED) and offers the four strategies: no answer and a failure look like a healthy bus'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/LLMSettingsScreen.kt
  open_while: 'llmBusStatus\?\.allCircuitBreakersHealthy \?: true'
- id: empty-before-answer
  card: 'No LLM-capable adapters loaded and No providers registered are drawn only when the read answered with none (empty); before the first answer and while a read is out the list''s block is idle or loading'
  code: 'llmReadState(isEmpty, error) is EMPTY for an empty list with no error, which is also the list before any answer and while a read is out, so llm_adapters_empty and llm_providers_empty are drawn then'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/LLMSettingsScreen.kt
  open_while: 'llmReadState\(adapters\.isEmpty\(\), readError\)'
- id: refresh-test-path
  card: 'Refresh (btn_llm_settings_refresh) asks all six reads again, from a press and from a flow alike'
  code: 'the IconButton''s onClick calls viewModel.refresh() and llmViewModel.loadStatus(), and its testableClickable handler, which /click runs, calls viewModel.refresh() only, so a flow''s press of btn_refresh reads the configuration and nothing else'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/LLMSettingsScreen.kt
  open_while: 'testableClickable\("btn_refresh"\) \{ viewModel\.refresh\(\) \}'
- id: add-without-model
  card: 'Add (btn_llm_settings_add_cloud) is enabled only with a model chosen, and says why while it is not (mobile.settings_select_model): the AI assistant refuses a provider with no model (llm_routes.py:920-934)'
  code: 'canAdd is true with a key and no model list, so Add is enabled before Check Key & Fetch Models and sends no model, which the AI assistant refuses 400 every time; with a blank key Add is disabled and says nothing'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/LLMSettingsScreen.kt
  open_while: 'val canAdd = apiKey\.isNotBlank\(\) && \(fetchedModels\.isEmpty\(\) \|\| selectedModel != null\)'
- id: check-verdict-outlives-input
  card: 'a change of the provider or the key, and the press of Add, let the check''s answer go (CSD/5 L11): its key verdict, its model list and its failure'
  code: 'a change of the provider or of the key clears the model list, the choice and the error and keeps configCheck, so the key verdict under the field and the models row still say what was checked for the old provider or key; Add keeps it too'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/LLMSettingsScreen.kt
  open_while: 'LaunchedEffect\(selectedProvider\) \{\s*fetchedModels = emptyList\(\)\s*selectedModel = null\s*fetchError = null\s*\}'
- id: adapter-remove-one-tap
  card: 'removing an adapter is confirmed (sheet_llm_settings_remove_adapter_sheet): no route this screen calls puts it back, as CSD-020 rules for the same act'
  code: 'the adapter row''s Remove calls removeAdapter at once, with no confirm'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/LLMSettingsScreen.kt
  open_while: 'onClick = \{ llmViewModel\.removeAdapter\(adapter\.adapterId\) \}'
- id: provider-remove-one-tap
  card: 'removing any provider is confirmed (sheet_llm_settings_remove_provider_sheet): the key it was added with is not kept here, and a boot primary comes back only by running setup again'
  code: 'requestDeleteProvider confirms only ciris_primary and local_primary (isSystemProvider) and deletes every other provider at once, a cloud boot primary (`<provider>_primary`, service_initializer.py:1274-1281) included, whose deletion comments out the .env lines that rebuild it (llm_providers.py:385-420)'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/LLMSettingsViewModel.kt
  open_while: 'providerName in listOf\("ciris_primary", "local_primary"\)'
- id: hosted-off-confirmed
  card: 'turning hosted AI off takes one step from both doors (L6: it signs no row and Turn back on undoes it); the code''s confirm is written under the draft fence below'
  code: 'the Advanced switch opens a confirm (btn_confirm_disable_ciris, btn_cancel_disable_ciris) and only its Disable sends; the Providers card''s Disable sends at once'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/LLMSettingsScreen.kt
  open_while: 'showDisableDialog = true'
  decides: 'Eric (the screen), CIRISConstitution (whether a way back that waits for a restart, or that this screen offers only to some owners, is a way back under L6): §7.1'
- id: hosted-off-copy
  card: 'nothing on this screen says hosted AI can be turned back on to an owner who cannot turn it on (CIRISClient#389)'
  code: 'the confirm says "You can turn CIRIS services back on here later" (mobile.llm_settings_disable_ciris_reversible) to every owner, a local-login owner included, for whom the switch stays disabled once off'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/LLMSettingsScreen.kt
  open_while: 'mobile\.llm_settings_disable_ciris_reversible'
- id: disable-deletes-primaries
  card: 'turning hosted AI off is the disable route alone (hosted_off, hosted_off_card), which unregisters the providers whose name holds ciris and sets the flag (llm_routes.py:1035-1078)'
  code: 'disableCirisServices first deletes ciris_primary and local_primary through DELETE /v1/system/llm/providers/{name}, so it also removes the person''s own local server (local_primary is the boot primary on a local server, on the network or on this device, service_initializer.py:1274-1281, not CIRIS''s) and comments out the .env lines that rebuild both at start (llm_providers.py:385-420), which the disable route leaves; the card copy says "Both CIRIS providers will be removed"'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/LLMSettingsViewModel.kt
  open_while: 'apiClient\.deleteLlmProvider\("local_primary"\)'
- id: enable-success-read-as-failure
  card: 'a Turn back on the AI assistant applied is taken as applied and the status is read again (hosted_on on_ok), which answers allowed at once: the route clears the flag in the running process (llm_routes.py:1087-1117; llm_providers.py:192-200), though the hosted providers come back only at the next restart, as its own sentence says'
  code: 'CIRISApiClient.enableCirisServices returns success = data.disabled, which the enable route answers false (llm_routes.py:1114-1117), so every applied enable takes the failure branch of LLMSettingsViewModel.enableCirisServices: the switch is not set on, the status is not read again, and the route''s own success sentence is put up as the error (the snackbar draws an error and a success alike); a non-2xx says "Failed to disable CIRIS services"'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: '(?s)cirisServicesTogglePath\(enable = true\)(?:(?!suspend fun).)*?success = disabled,'
- id: switch-drawn-without-reason
  card: 'the switch, while hosted AI is off, is drawn once the owner is read: enabled for an owner who signs in with Google or Apple, disabled with the wizard''s sentence for one who signs in locally (btn_llm_settings_switch_on__reason); while the owner is not read it is not drawn'
  code: 'the Switch is drawn whatever the owner read said, disabled with no sentence when it failed or the hint was null (HostedAiOffer.UNKNOWN)'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/LLMSettingsScreen.kt
  open_while: 'enabled = isCirisServicesEnabled \|\| offer == HostedAiOffer\.OFFERED'
- id: outcomes-transient
  card: 'what each write came to is one line until the snackbar goes (said_line, adv_said_line, add_said_line): the AI assistant''s no (declined) apart from no answer (unknown), and the write reads again what it may have changed, whatever the outcome'
  code: 'every view-model write puts an English sentence in errorMessage for both, since each client call throws on any non-2xx (the AI assistant''s 4xx and a timeout alike), and reads again (loadStatus) only after a success'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/LLMSettingsViewModel.kt
  open_while: '(?s)fun reloadAdapter\(adapterId: String\)(?:(?!\n    fun ).)*?_errorMessage\.value = "Failed to reload adapter: \$\{e\.message\}"'
- id: discovery-failure-drawn-as-none
  card: 'a search that got no answer, a non-2xx, or a 200 whose error says the scan threw (llm_routes.py:276-284) is drawn as failed (state_llm_settings_discovery_state__error), never as no servers'
  code: 'CIRISApiClient.discoverLocalLlmServers returns an empty list for a non-2xx and for an exception, and ignores the answer''s error, so LocalLlmServerDiscovery''s error line is never reached and every failure reads "No servers found"'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: '(?s)suspend fun discoverLocalLlmServers(?:(?!suspend fun).)*?logError\(method, "API returned error status: \$\{response\.status\}"\)\s*return emptyList\(\)'
- id: discovery-none-before-search
  card: 'before any search the discovery block is idle and says nothing of servers (state_llm_settings_discovery_state__idle); no servers is said only after a search answered with none'
  code: 'LocalLlmServerDiscovery draws its no-servers branch whenever no search is out, the list is empty and there is no error, which is also before the first press of Discover Servers, so a device that cannot run a model reads "No servers found. Ensure your LLM server is running on the network." before anything was searched'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/LocalLlmDiscovery.kt
  open_while: '\} else if \(!state\.isDiscovering && state\.discoveredServers\.isEmpty\(\) && state\.errorMessage == null\) \{'
- id: add-cloud-unknown-provider
  card: 'Add (btn_llm_settings_add_cloud) sends the provider, the key and the model for every provider the cloud form offers (add_cloud)'
  code: 'addCloudProvider knows a base URL only for openai, anthropic, openrouter, deepseek, together, groq and deepinfra; for the other providers the form offers (Google AI, Mistral, Cohere, xAI, Azure OpenAI) it sends nothing and says "Unknown provider: <id>", after the press has already cleared the typed key and closed the form'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/LLMSettingsViewModel.kt
  open_while: '_errorMessage\.value = "Unknown provider: \$providerId"'
- id: open-lists-models-unread
  card: 'the screen asks only what it draws (section 2.1 reads); a key is sent only from the cloud form, by Check Key & Fetch Models and Add'
  code: 'on every configuration read that answers BYOK (each visit and each Refresh), SettingsViewModel.applyConfig loads the API key this device stored for the provider and posts it to POST /v1/setup/list-models (fetchModelsForProvider), whose answer only ProvidersContent, the old form nothing calls, reads'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SettingsViewModel.kt
  open_while: 'fetchModelsForProvider\(config\.provider\)'
- id: parts-untagged
  card: 'every block, row and control the model draws carries its derived tag: the overview (card_llm_settings_overview, state_llm_settings_status), a provider (row_llm_settings_provider), its removal (btn_llm_settings_remove_provider, sheet_llm_settings_remove_provider_sheet), an adapter''s reload and removal, a breaker (txt_llm_settings_breaker) and its reset, the four strategies, the section headers, the found server''s model picker (its Add and Cancel) and the outcome lines'
  code: 'none of these carries a tag: the section headers are bare clickables, the delete icon, Reload, Remove, Reset and the strategies have no test tag, and the system-provider dialog and the server model picker are untagged AlertDialogs, so a flow can drive the add form and the hosted switch and nothing else'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/LLMSettingsScreen.kt
  open_until: '(?s)\A(?=.*row_llm_settings_provider)(?=.*btn_llm_settings_remove_provider)(?=.*state_llm_settings_status)(?=.*btn_llm_settings_reset)'
- id: words-built-in-code
  card: 'every word the screen draws is in the person''s language, from the bundle'
  code: 'most of the screen is English written in code: the section titles Adapters and Add Provider, the overview''s labels, No providers registered, the system-provider and disable dialogs, the hosted card, the strategy names, the breaker states and the add forms'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/LLMSettingsScreen.kt
  open_while: '"Delete System Provider\?"|"Disable CIRIS Services\?"|"No providers registered"'
```

The code's confirm in front of the Advanced switch, as the model would hold it were it ruled for. It is not gated:
`hosted_off` signs no row and Turn back on undoes it, so registry draft 7 refuses a confirm on it
(`rowless_undoable_confirmed`). It stays here until §7.1 is answered (gap `hosted-off-confirmed`), and its two tags
stay unclaimed. *Whose the mismatch is*: the card's open question, not the code's defect alone.

The fence also holds the tags in the Kotlin that no person can reach, each under an id so the gate knows they are
accounted for. *The back arrow* (`btn_back`): ScreenTopBar draws no navigationIcon inside the shell
(`ui/shell/ScreenTopBar.kt`, `LocalInsideShell`), and this screen is drawn only inside it (`CIRISApp.kt`, the `moreScreens`
arm; only Startup, Login, MeshUpgraded, Setup and ServerConnection are drawn outside, `showSidebar`). *Start Local
Server* (`card_start_local_server`, `btn_start_local_server`, LocalLlmDiscovery.kt:490-591): drawn only when
`onDeviceNotYet()` is null, which it never is while `ON_DEVICE_INFERENCE_ENABLED` is false (the owner's ruling of
2026-12-13, §4). *The old BYOK form* (`ProvidersContent`, `ProviderCard`, LLMSettingsScreen.kt:1582-1880: `input_llm_provider`,
`menu_provider_$key`, `txt_llm_on_device_not_yet.$key`, the default `txt_llm_on_device_not_yet`, `input_llm_model`,
`input_base_url`, `input_api_key`, `btn_save_settings`): private composables no call reaches, as are `CirisProxyContent`
(:1521) and `LocalServersContent` (:2153). Nothing moves these into the gated blocks: deleting the code deletes the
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
no answer was kept and no run was recorded. Every answer, refusal and `where:` above was read in source: CIRISServer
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
| remove one | `DELETE /v1/system/llm/providers/{name}` | CIRISAgent | live (`llm_routes.py:752-811`); a `<provider>_primary` also loses the `.env` lines that rebuild it (`persistence/llm_providers.py:385-420`) |
| reorder | `PUT /v1/system/llm/providers/{name}/priority` | CIRISAgent | live (`llm_routes.py:665-745`) |
| distribution strategy | `PUT /v1/system/llm/distribution` | CIRISAgent | live (`llm_routes.py:483-519`), in memory only |
| reset a breaker | `POST /v1/system/llm/providers/{name}/circuit-breaker/reset` | CIRISAgent | live (`llm_routes.py:527-589`) |
| breaker config | `PUT /v1/system/llm/providers/{name}/circuit-breaker/config` | CIRISAgent | live (`llm_routes.py:592-660`), **not called**: `LLMSettingsViewModel.updateCircuitBreakerConfig` has no caller |
| hosted-services status | `GET /v1/system/llm/ciris-services/status` | CIRISAgent | live (`llm_routes.py:1127-1145`) |
| turn hosted off | `POST /v1/system/llm/ciris-services/disable` | CIRISAgent | live (`llm_routes.py:1035-1078`) |
| turn hosted on | `POST /v1/system/llm/ciris-services/enable` | CIRISAgent | live (`llm_routes.py:1087-1117`, setup-or-ADMIN) — **called**: `enableCirisServices` from `switch_ciris_services` and `btn_enable_ciris_services`, so undoing `disable` needs no Start over (CSD-039 section 1.1); its success is read as a failure today (gap `enable-success-read-as-failure`) |
| how the owner signs in | `GET /v1/auth/owner-hint` | CIRISServer (the node, no session) | live (`src/auth/session.rs:1273-1310`) — `getOwnerHint`, from `LLMSettingsViewModel.readHostedAiOffer` |
| list a provider's models | `POST /v1/setup/list-models` | CIRISAgent | live (`setup/llm_routes.py:222-234`, setup-or-auth) — `CIRISApiClient.listModels`, from `checkLlmConfig` (`api/LlmConfigCheck.kt`, the cloud form's check), and on every BYOK configuration read from `SettingsViewModel.fetchModelsForProvider` with the key this device stored, whose answer nothing drawn reads (gap `open-lists-models-unread`) |
| find a local server | `POST /v1/setup/discover-local-llm` | CIRISAgent | live (`setup/llm_routes.py:237-284`) — `CIRISApiClient.discoverLocalLlmServers`, from `LocalLlmDiscovery.kt:104-138` (`LLMSettingsViewModel.discoverLocalServers` has no caller) |
| start the local server it found | `POST /v1/setup/start-local-server` | CIRISAgent (`setup/llm_routes.py:286`, setup-or-ADMIN) | **live, not reached from this screen** — `CIRISApiClient.startLocalLlmServer`, from `LocalLlmDiscovery.kt:140-209`, whose start card is never drawn while `ON_DEVICE_INFERENCE_ENABLED` is false (§4; §2.2's draft fence) |
| write the primary LLM to the agent's `.env` | `PUT /v1/setup/llm` | CIRISAgent (`setup/config.py:399`) | **live, not reached from this screen** — `CIRISApiClient.updateLlmConfig`, from `SettingsViewModel.saveSettings`, whose only button (`btn_save_settings`) is in `ProvidersContent`, which nothing calls |
| the model capability catalogue | `GET /v1/setup/models`, `GET /v1/setup/models/{provider_id}` | CIRISAgent (`setup/llm_routes.py:93, 138`; setup-only) | live, **not called** — only generated stubs. `list-models` asks the provider live; this is the agent's own table of what each model can do, and the card never shows it |
| `config:llm` as a record | — **unconfirmed** | CIRISAgent | blocks `building` for `llm_config_receipt` |

Nothing under `/v1/system/llm` exists on CIRISServer, which is correct — this
is the brain's configuration, not the node's.

### 3.1 Every route this screen calls (generated)

<!-- generated: python3 packaging/check_csd_routes.py --print CSD-021 (screen LLMSettings; heuristic) -->
| value | endpoint | owner | state |
|---|---|---|---|
| `getLlmConfig` | `GET /v1/setup/config` | CIRISAgent (front door) | called — `viewmodels/SettingsViewModel.kt:318` |
| `discoverLocalLlmServers` | `POST /v1/setup/discover-local-llm` | CIRISAgent (front door) | called — `ui/components/LocalLlmDiscovery.kt:113` |
| `listModels` | `POST /v1/setup/list-models` | CIRISAgent (front door) | called — `viewmodels/SettingsViewModel.kt:568` |
| `startLocalLlmServer` | `POST /v1/setup/start-local-server` | CIRISAgent (front door) | called — `ui/components/LocalLlmDiscovery.kt:151` |
| `listAdapters` | `GET /v1/system/adapters` | CIRISAgent (front door) | called — `viewmodels/LLMSettingsViewModel.kt:179` |
| `removeAdapter` | `DELETE /v1/system/adapters/{}` | CIRISAgent (front door) | called — `viewmodels/LLMSettingsViewModel.kt:312` |
| `reloadAdapter` | `PUT /v1/system/adapters/{}/reload` | CIRISAgent (front door) | called — `viewmodels/LLMSettingsViewModel.kt:280` |
| `disableCirisServices` | `POST /v1/system/llm/ciris-services/disable` | CIRISAgent (front door) | called — `viewmodels/LLMSettingsViewModel.kt:806` |
| `getCirisServicesStatus`, `getLlmConfig` | `GET /v1/system/llm/ciris-services/status` | CIRISAgent (front door) | called — `viewmodels/LLMSettingsViewModel.kt:166, viewmodels/SettingsViewModel.kt:318` |
| `updateLlmDistributionStrategy` | `PUT /v1/system/llm/distribution` | CIRISAgent (front door) | called — `viewmodels/LLMSettingsViewModel.kt:346` |
| `getLlmProviders` | `GET /v1/system/llm/providers` | CIRISAgent (front door) | called — `viewmodels/LLMSettingsViewModel.kt:212` |
| `addLlmProvider` | `POST /v1/system/llm/providers` | CIRISAgent (front door) | called — `viewmodels/LLMSettingsViewModel.kt:620, viewmodels/LLMSettingsViewModel.kt:694` |
| `deleteLlmProvider` | `DELETE /v1/system/llm/providers/{}` | CIRISAgent (front door) | called — `viewmodels/LLMSettingsViewModel.kt:530, viewmodels/LLMSettingsViewModel.kt:775` |
| `resetLlmCircuitBreaker` | `POST /v1/system/llm/providers/{}/circuit-breaker/reset` | CIRISAgent (front door) | called — `viewmodels/LLMSettingsViewModel.kt:380` |
| `updateLlmProviderPriority` | `PUT /v1/system/llm/providers/{}/priority` | CIRISAgent (front door) | called — `viewmodels/LLMSettingsViewModel.kt:461` |
| `getLlmBusStatus` | `GET /v1/system/llm/status` | CIRISAgent (front door) | called — `viewmodels/LLMSettingsViewModel.kt:205` |

**This card and Adapters (CSD-020) are two doors to one act, on purpose.** Both
call `DELETE /v1/system/adapters/{id}` and `PUT /v1/system/adapters/{id}/reload`
(the route map's duplicate pair 8). Adapters manages every adapter; this card
shows only the ones whose `services_registered` includes `LLM`
(`LLMSettingsViewModel.loadStatus`), because a person fixing "what is my agent
thinking with" should not have to find the brain's adapter among the
communication ones. Same routes, same act, narrower list — so this card keeps
its two controls and does not grow others (no configure, no add), and CSD-020
stays the owner of adapter management. CSD-020 §3.1 records the same agreement
from its side.

## 4. Flow (how)

Open More › the AI assistant › LLM, then the Advanced section (its header is untagged today, gap
`parts-untagged`).

```yaml
expect:
  state: populated
  visible: [card_ciris_services, switch_ciris_services]
```

Add a provider: `card_add_provider` → type, key, fetch models, submit.

```yaml
expect:
  visible: [input_add_provider_type, input_add_provider_api_key, btn_fetch_models]
```

```yaml
expect:
  visible: [input_add_provider_model, btn_add_provider_submit]
```

Turn hosted services off: `switch_ciris_services`. In the model this is one step (§2.1; open question §7.1);
the code opens the confirm below first (gap `hosted-off-confirmed`), and the Providers card's own Disable button
sends at once.

**Turning hosted on is for an owner who signed in with Google or Apple** (CIRISClient#389, Eric's
narrowing of 2026-12-10: a local-login owner cannot switch to hosted AI, and there is no linking
step to get there). The screen asks the node how its owner signs in (`GET /v1/auth/owner-hint`,
`oauth_provider`; served by the node on 0.5 and on 0.6, `src/auth/session.rs`) and then:

| the owner signs in with | `switch_ciris_services` when off, `btn_enable_ciris_services` | said |
|---|---|---|
| Google or Apple | offered | the restart line, as before |
| a password (`oauth_provider` null) | the switch is disabled, the button is absent | `txt_ciris_services_needs_provider`: the wizard's sentence (`mobile.setup_agent_hosted_absent`) |
| not read (the read failed, or no owner) | the model draws no switch while hosted is off; the code draws it disabled, the button absent | nothing: the screen does not claim either |

Turning hosted OFF stays open to everyone, and `enableCirisServices` sends nothing unless the owner
is a provider owner (`hostedAiOfferFor`, `HostedAiOfferTest`). The third row is drawn without a
reason in the code; the model leaves the switch out until the owner is read, because either sentence
would be a guess and L5 refuses a disabled control with none (gap `switch-drawn-without-reason`).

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
| Add provider, "Local (On-Device)" on a capable device | the capability line, then the reason (`txt_llm_on_device_not_yet.card`) |
| "Start Local Inference" (`card_start_local_server`, `btn_start_local_server`) | **absent** on a capable device; the reason is drawn in its place (`txt_llm_on_device_not_yet.start`), so nothing starts a model here |
| an agent that already runs on it (provider `mobile_local`) | **not switched off.** Its provider stays in the bus's list like any other; the note under the current provider (`txt_llm_on_device_not_yet`) and the "On-Device (Local Gemma 4)" line were drawn by `ProvidersContent`, which nothing calls, so this screen no longer draws them |

Nobody can newly pick it; nobody already on it loses it. The view-model half is covered by
`OnDeviceNotYetTest`; the screen half of rows one and four is code no person reaches.

## 5. QA plan

**Platforms.** All five. `discoverLocalLlmServers` uses mDNS and a 12-second
probe; it is driven only on desktop, where a stub server can be stood up.

**Not tested here.** A real provider key (CI has none); `btn_fetch_models` is
driven against a stub. The circuit breaker cannot be opened on demand without
a failing provider, so `txt_llm_settings_breaker` is asserted only in a unit test over the
bus-status decode.

**Read from source, not observed on a node.** Every `where:`, every answer and every outcome of §2.1 (§2.3).
A flow that drives §4 on a real node, with the gaps of §2.2 closed enough to tag the providers and their
controls (`parts-untagged`), is what moves them from read to seen.

## 6. Card vs API vs CC — the delta

1. **Placement is right.** Agent-only, under More › the AI assistant (CSD-149
   §2.7), is exactly where a brain's substrate belongs. No change.
2. **Whose setting is it?** The AGENT's — but paid for by the PERSON. The key
   in `input_add_provider_api_key` is the person's, and the screen says nothing about where
   it goes or whether it is stored. `AdapterConfigData` at least documents
   "sanitized — no secrets"; this screen has no equivalent note.
3. **The breaker is drawn, one section away.** Advanced draws each provider's
   breaker (Active and protecting / Paused due to errors / Testing recovery,
   with Reset), and the overview counts the paused ones; the Providers list
   marks an open breaker only as unhealthy. What still routes around a failure
   silently is the overview drawn with no answer: a failed bus read shows
   "Healthy" and "0/0 healthy" (gap `bus-failure-drawn-as-values`). Neither the
   list nor anything else here says which model a provider is asked for (§2,
   `llm_model_id`).
4. **`enable` is reachable — closed.** `enableCirisServices` calls the route
   (`CirisServicesToggleTest`), so undoing `disable` needs no Start over (CSD-039 section 1.1); the
   copy says it applies after the AI assistant restarts, which is what the route does.
   But the client reads the route's `disabled: false` as failure, so an applied
   enable takes the failure branch: the switch stays off and the status is not
   read again (gap `enable-success-read-as-failure`);
   `CirisServicesToggleTest` checks the path, not the answer.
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

