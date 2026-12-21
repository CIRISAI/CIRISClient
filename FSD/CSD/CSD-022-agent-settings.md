# CSD-022 — Settings (every build's, and the agent's, on one screen)

**CSD**: CSD-022 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, "This node"
**Reads with**: CSD-021 (the LLM settings this screen opens), CSD-036 and CSD-051 (the other readers of the assistant's mode; this screen is the one that switches it), CSD-037 (the sign-out this screen hands to), CSD-081 (the require-sign-in row drawn in the sign-in section), CSD-149 (the shell: Me › preferences)
**Flow**: unwritten — the tags below are the contract the flow will drive

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**On any build, a person can change their language, say where they are, and
sign out. On an agent build the same screen also carries the brain's
configuration — and the two must not be confused, because one of them works
without an agent and the other does not.**

`Screen.Settings` is the only surface in the app that both builds reach and
that a person must be able to reach: it is where a run-without-AI owner signs
out. That makes it the
app's floor, and a floor that silently offers agent-only doors is not a floor.

## 2. Surface (what)

```yaml csd:surface
surface: agent-settings
screen: Settings
```

`nav_map` derives `btn_my_things -> nav_instrument_devices_keys ->
nav_epistemic_agent_settings`. Present in BOTH modes: `NavSurface.AgentSettings`
is in the `devices-keys` instrument and not in its `agentOnly` set (`CirclesNav.kt`,
`instruments`: "Settings is this device's too — language, ground — and every
build's").

That is the old grid's path, drawn only under `CIRIS_VARIANT_SHELL=circles` in
test mode. Under the destinations shell, every person's app since
CIRISClient#547, this screen is Me › preferences (`nav_me_preferences`,
CSD-149 section 2.11). CSD-149 places its agent half under More › the agent
and asks whether this card becomes two (CSD-149 section 2.8, still open,
question 1; the client lead decides).

### 2.0.1 The three planes on this screen, which the code does not separate

| plane | sections | works without an agent? |
|---|---|---|
| **the PERSON's, on this device** | language, theme, brightness, live background, classic-viz, the Visualization entry | yes — all local (`SecureStorage`) |
| **the PERSON's, on the node** | ground (location), sign out, re-run setup, data management, consent | sign out yes; **ground no** |
| **the AGENT's** | AI configuration → LLM, agent mode, attestation | no |

The screen gates the agent's plane — agent mode, AI
configuration, the Interface entry — and the ground search on the probed
`ClientMode` (`SettingsPlanes`, `hasAgent` threaded from `CIRISApp.kt`). On a
node build the ground section says why it is absent
(`txt_settings_location_needs_agent`) instead of offering a search its node
cannot serve. The three planes are one scroll (§6.3).

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "provenance:build_manifest:{target}:locale:{lang_code}"
    bind: {target: ciris_client, lang_code: yo}
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "Yorùbá — and, once the route carries it, whether THIS build's Yorùbá bundle is the signed one (CC 3.1.2, per-locale signed sub-manifest). NOT SENT today: the picker lists the bundles the app shipped with and attests nothing about them."
    tag: dropdown_language
    blocked_by: CIRISClient#102
  - ceg: x_private:user_location
    use: read
    type: string
    example: "Lagos, Nigeria"
    renders: "Where you are — searched (`GET /v1/setup/location-search`) and set (`POST /v1/setup/location`). AGENT-ONLY ROUTE (§3). The search box is `input_agent_settings_search` in the model (section 2.1); the code draws it with no tag (gap `ground-has-no-states`)."
    tag: "proposed:input_agent_settings_search"
  - ceg: x_private:brightness_preference
    use: read
    type: "enum[system,light,dark]"
    example: "system"
    renders: "Follow the system / Light / Dark"
    tag: "chip_brightness_${pref.name.lowercase()}"
  - ceg: x_private:live_background_enabled
    use: read
    type: bool
    example: true
    renders: "Show the memory behind the conversation — a device preference; the thing it enables (LiveGraphBackground) renders only on Interact, which is agent-only"
    tag: switch_live_background
  - ceg: "attestation:self_verify"
    use: display-only
    type: float
    example: 1.0
    renders: "This app verified itself — the attestation card's level ladder (mobile.settings_attestation_*). CC 3.4.5 files this as a pro-self statement about the emitter, so it is the one integrity claim this screen may make about itself. NOT DRAWN today: `TrustSecurityCard` in SettingsScreen.kt is defined and never called, so the screen shows no attestation; the ladder's card is CSD-052."
    tag: "proposed:settings_attestation_level"
  - ceg: "hardware_custody:{platform}"
    bind: {platform: android}
    use: display-only
    type: float
    example: 1.0
    renders: "Held in this phone's secure hardware — the Play Integrity / App Attest rung. NOT DRAWN today, with the rest of `TrustSecurityCard` (never called)."
    tag: "proposed:settings_platform_attestation"
  - ceg: x_private:session_end
    use: read
    type: bool
    example: true
    renders: "Sign out. The one control that must work on every build. This screen sends nothing: it hands to the shell's sign-out, whose confirm sends `POST /v1/auth/logout` (section 3)."
    tag: btn_logout
```

```yaml csd:states
populated: {tag: settings_loaded, renders: "the page (card_agent_settings_page in the model): every section of this device's own preferences, and, with an AI assistant, its plane and the ground. Each read the assistant answers has its own state block in its section (section 2.1)"}
empty:     {tag: "proposed:state_agent_settings_place_state__empty", renders: "not a whole-page state: the device preferences always have values. The one empty is the ground's, an assistant that answered and holds no place (Where you are is not set), and the search's, no place found (state_agent_settings_places_state__empty). Neither is drawn today (gap ground-has-no-states)"}
loading:   {tag: settings_loading, renders: "mobile.settings_loading_config while the AI configuration is read. The model draws it in the AI configuration section only (state_agent_settings_ai_config__loading) with every other section drawn; the code draws it in place of the whole page, sign out included (gap page-waits-for-config). The mode and the ground have their own loading states, not drawn today"}
error:     {tag: "proposed:state_agent_settings_ai_config__error", renders: "a read that got no answer, or an answer with no reason id, said in its own section and never as the values it would have drawn: the AI configuration (state_agent_settings_ai_config__error), the mode (state_agent_settings_mode_state__error, with Retry) and where you are (state_agent_settings_place_state__error, with Retry). Today a failed configuration read is drawn as the .env file's values, a failed mode read as the exception's English text, and a failed ground read as no place (gaps config-failure-drawn-as-config, mode-section-has-no-states, ground-has-no-states)"}
```

### 2.1 The screen as a function of its inputs (CSD/5)

Read from the Kotlin, not from a run: `ui/screens/SettingsScreen.kt` (the screen and its sections
`AgentModeSection`, `PreferencesSection`, `LocationSection`, `LocalCommunitiesSection`,
`DisplaySettingsSection`), `ui/components/AgentModeSelector.kt` (the mode segments),
`viewmodels/SettingsViewModel.kt` (the reads and writes it makes) and the Settings arm of `CIRISApp.kt`
(what the shell hands the screen). Where the code and this model differ, section 2.2 says so, one gap at
a time.

```yaml csd:inputs
# `mode` is the probed ClientMode the shell hands over as `hasAgent` (CIRISApp.kt, the Settings arm): `agent` when
# an AI assistant answers through this device's node, `node` when none does. The assistant's plane (its mode, its
# AI configuration, Interface, re-run setup), the ground and Refresh are drawn only with one.
context: [mode]
local:
  # The language menu is open (PreferencesSection, `languageExpanded`).
  language_open:   {type: bool}
  # This device's preferences, kept in SecureStorage and sent nowhere (SettingsViewModel `toggleLiveBackground`,
  # `toggleForceClassicViz`, `setColorTheme`, `setBrightnessPreference`). Each starts at one value; a pick reaches
  # the others.
  live_background: {type: bool}
  classic_viz:     {type: bool}
  theme:           {type: enum, values: [scarlet, babydoll, vapor, gold, garden, forest, arctic, lapis, eggplant, lime, grim, elite, contrast]}
  brightness:      {type: enum, values: [system, light, dark]}
  # Whether the person wants local communities when they come (LocalCommunityIntentStore): kept on this device
  # only, written nowhere, and never an answer to a location grant (CSD-088).
  communities:     {type: enum, values: [unanswered, "yes", "no"]}
  # The place search's text. Blank stands for fewer than two characters, which `searchLocations` never sends.
  query:           {type: text}
  # The menu of places under the search is open: an edit opens it; a pick and Clear close it.
  results_open:    {type: bool}
  # The last pick of a place: the assistant said it did not save it (a sentence, no id), or no answer came.
  place_result:    {type: enum, values: [none, not_saved, unknown]}
  # The last switch of the assistant's mode: stored, to take effect when the assistant restarts; declined by the
  # assistant (too little disk for Server, or a sentence with no id); or no answer came.
  mode_result:     {type: enum, values: [none, restart, declined, unknown]}
  # Re-running setup could not delete this device's configuration.
  reset_failed:    {type: bool}
reads:
  # GET /v1/setup/status on the node, no session (CIRISServer src/auth/bootstrap.rs `setup_status`, loopback only).
  # `unconfigured`: setup_required and not config_exists. The shell asks it at its gate (CIRISApp.kt
  # `brainUnconfigured`) and hands the answer to this screen, which draws false for a read that failed. The node
  # answers it about its own first run, not the assistant's (section 2.2, gap `set-up-door-reads-the-node`).
  setup:
    via: {verb: GET, path: /v1/setup/status}
    of: []
    carries:
      unconfigured: {type: bool, facet: data}
  # GET /v1/setup/config on the assistant, through the node (CIRISAgent routes/setup/config.py `get_current_config`,
  # `_require_auth_if_configured`), then GET /v1/system/llm/ciris-services/status (routes/system/llm_routes.py),
  # whose failure the client reads as "enabled" (`CIRISApiClient.getLlmConfig`). The provider, the model and whether
  # the CIRIS proxy carries the requests are wording here, not modelled. An answer with no reason id (the
  # assistant's 401 is a sentence) is `failed`, as a 5xx is.
  config:
    via: {verb: GET, path: /v1/setup/config}
    of: []
  # GET /v1/system/agent-mode on the assistant (CIRISAgent routes/system/agent_mode.py `get_agent_mode`, OBSERVER):
  # AgentModeStatus {mode, available_disk_bytes, server_minimum_disk_bytes, server_eligible, data_dir}, every member
  # required. `current`: the mode the assistant is set to. `server_ok`: server_eligible. A 401 or 403 is a sentence
  # with no id, so it is `failed`.
  agent_mode:
    via: {verb: GET, path: /v1/system/agent-mode}
    of: []
    carries:
      current:   {type: enum, values: [client, proxy, server]}
      server_ok: {type: bool, facet: data}
  # GET /v1/setup/location on the assistant (CIRISAgent routes/setup/location.py, `get_current_location`, no
  # session): where the person said they are, from the assistant's .env. `configured`: it holds a place.
  place:
    via: {verb: GET, path: /v1/setup/location}
    of: []
    carries:
      configured: {type: bool, facet: data}
  # GET /v1/setup/location-search?q=&limit=10 on the assistant (location.py `search_locations`, no session), taken
  # over the typed text after a 300 ms pause (SettingsViewModel `searchLocations`). `any`: it named a place.
  places:
    via: {verb: GET, path: /v1/setup/location-search}
    of: [query]
    carries:
      any: {type: bool, facet: data}
writes:
  # PUT /v1/system/agent-mode (agent_mode.py `put_agent_mode`, SYSTEM_ADMIN). It signs no row, and switching back
  # undoes it, so it takes one step (L6). A 200 always says requires_restart: the assistant runs in the new mode
  # once it restarts. A 400 `{"error": "INSUFFICIENT_DISK"}` and a 401 or 403 (a sentence, no id) are its no; a
  # 500, a timeout or a dropped connection is no answer, and whether the mode was stored is not known.
  set_mode:
    via: {verb: PUT, path: /v1/system/agent-mode}
    sends: []
    row: null
    confirm: false
    observed_by: agent_mode
  # POST /v1/setup/location (location.py `update_user_location`, no session): writes the place into the assistant's
  # .env. It signs no row and another pick undoes it, so one step. A 200 with success false (a sentence, no id) and
  # a 422 are its no. The place sent is the row picked, drawn by that row.
  set_place:
    via: {verb: POST, path: /v1/setup/location}
    sends: []
    row: null
    confirm: false
    observed_by: place
  # Re-run setup: deletes this device's .env (EnvFileUpdater.deleteEnvFile) and restarts the app into the wizard
  # (AppRestarter.restartApp). No route. The configuration it deletes cannot be put back, so it is confirmed (L6).
  rerun_setup:
    via: local
    sends: []
    row: null
    way_back: none
    confirm: true
defs:
  mode_read:   "mode = agent and agent_mode = ok"
  config_read: "mode = agent and config = ok"
  searching:   "mode = agent and results_open and query != blank and places in [pending, failed, ok]"
  has_places:  "mode = agent and results_open and places = ok and places.any"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SettingsScreen.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/AgentModeSelector.kt
instances:
  # The page. Every section is drawn whatever the assistant's reads say (gap `page-waits-for-config`).
  - {id: page, primitive: CardShell, was: settings_loaded}
  # The assistant's AI configuration: the read's state, then how it reaches its model (the PROXY or BYOK badge and
  # the line under it). The door to the LLM settings (CSD-021) is an act.
  - id: ai_config
    primitive: StateBlock
    of: config
    present: "mode = agent"
    states:
      idle:      "config = idle"
      loading:   "config = pending"
      error:     "config = failed"
      populated: config_read
    was: {loading: settings_loading}
  - {id: ai_route, primitive: FieldRow, of: config, present: config_read}
  # The assistant's mode (AgentModeSection): the read's state; the mode it is set to, as a line; a button for each
  # other mode (csd:acts); and the last switch's outcome.
  - id: mode_state
    primitive: StateBlock
    of: agent_mode
    present: "mode = agent"
    states:
      idle:      "agent_mode = idle"
      loading:   "agent_mode = pending"
      error:     "agent_mode = failed"
      populated: mode_read
  - {id: modes, primitive: CardShell, of: agent_mode, present: mode_read, was: segment_agent_mode}
  - {id: mode_now, primitive: FieldRow, of: agent_mode, present: mode_read}
  - {id: mode_restart, primitive: FieldRow, present: "mode = agent and mode_result = restart"}
  - {id: mode_declined, primitive: FieldRow, present: "mode = agent and mode_result = declined"}
  - {id: mode_unknown, primitive: FieldRow, present: "mode = agent and mode_result = unknown"}
  # Where you are (LocationSection). With no assistant, the one line that says why it cannot be set.
  - {id: place_needs_agent, primitive: FieldRow, present: "mode = node", was: txt_settings_location_needs_agent}
  - id: place_state
    primitive: StateBlock
    of: place
    present: "mode = agent"
    states:
      idle:      "place = idle"
      loading:   "place = pending"
      error:     "place = failed"
      empty:     "place = ok and not place.configured"
      populated: "place = ok and place.configured"
  # The search: an edit lets the old answer go and opens the menu; the search is asked after the pause (csd:acts).
  - {id: search, primitive: Field, var: query, present: "mode = agent", on_change: [{drop: [places]}, {set: {results_open: true}}]}
  - id: places_state
    primitive: StateBlock
    of: places
    present: searching
    states:
      loading:   "places = pending"
      error:     "places = failed"
      empty:     "places = ok and not places.any"
      populated: "places = ok and places.any"
  - {id: place_not_saved, primitive: FieldRow, present: "mode = agent and place_result = not_saved"}
  - {id: place_unknown, primitive: FieldRow, present: "mode = agent and place_result = unknown"}
  # Local communities (LocalCommunitiesSection): kept on this device only.
  - {id: communities_card, primitive: CardShell, slots: [title], was: {title: txt_settings_local_communities_title}}
  - {id: communities, primitive: Choice, var: communities, was: "opt_settings_local_communities.${tagKey.first}"}
  - {id: communities_unanswered, primitive: FieldRow, present: "communities = unanswered", was: txt_settings_local_communities_unanswered}
  # Display (DisplaySettingsSection). Classic visualization is offered only over the live background.
  - {id: live_background, primitive: Choice, var: live_background, was: switch_live_background}
  - {id: classic_viz, primitive: Choice, var: classic_viz, enabled: live_background, was: switch_force_classic_viz}
  - {id: theme, primitive: Choice, var: theme, was: "chip_color_$theme"}
  - {id: brightness, primitive: Choice, var: brightness, was: "chip_brightness_$pref"}
  # Re-run setup's confirmation: what it deletes (the configuration) and what it keeps (conversations, memory,
  # audit logs), from mobile.settings_rerun_setup_confirm_title and _message.
  - id: rerun_confirm
    primitive: ConfirmSheet
    shows: []
    was: {confirm: btn_reset_confirm, cancel: btn_reset_cancel}
    confirm:
      - issue: rerun_setup
        on_ok: [{leave: true}]
        on_fail: [{set: {reset_failed: true}}]
  - {id: reset_not_done, primitive: FieldRow, present: reset_failed}
  # App info. The version is this build's; the mode row is the AI configuration's, so it is drawn from its answer.
  - {id: app_info, primitive: CardShell}
  - {id: app_version, primitive: FieldRow}
  - {id: app_mode, primitive: FieldRow, of: config, present: config_read}
```

```yaml csd:acts
acts:
  # The screen's composition, not controls: with an assistant it reads the AI configuration, the mode and where
  # you are (SettingsScreen's and AgentModeSection's LaunchedEffect); without one, the shell's answer about setup.
  - {id: read_config, present: "mode = agent and config = idle", effect: [{ask: config}]}
  - {id: read_mode, present: "mode = agent and agent_mode = idle", effect: [{ask: agent_mode}]}
  - {id: read_place, present: "mode = agent and place = idle", effect: [{ask: place}]}
  - {id: read_setup, present: "mode = node and setup = idle", effect: [{ask: setup}]}
  # Refresh reads the AI configuration again (SettingsViewModel.refresh), and nothing else.
  - {id: refresh, present: "mode = agent", effect: [{ask: config}], was: btn_refresh}
  # A failed read of the mode or of where you are is offered again, under its error.
  - {id: mode_retry, present: "mode = agent and agent_mode = failed", effect: [{ask: agent_mode}]}
  - {id: place_retry, present: "mode = agent and place = failed", effect: [{ask: place}]}
  # The way into the wizard on a device with no configured assistant (CIRISAgent#1075): straight to Setup (CSD-083).
  - {id: set_up_agent, present: "mode = node and setup = ok and setup.unconfigured", effect: [{leave: true}], was: btn_set_up_agent}
  # The LLM settings (CSD-021).
  - {id: llm_settings, present: "mode = agent", effect: [{leave: true}], was: btn_llm_settings}
  # A switch of the assistant's mode, one per mode it is not set to. One step (L6); the outcome is drawn under the
  # buttons and the mode is read again.
  - id: to_client
    present: "mode_read and agent_mode.current != client"
    effect:
      - {set: {mode_result: none}}
      - issue: set_mode
        on_ok: [{set: {mode_result: restart}}, {ask: agent_mode}]
        on_refused: [{set: {mode_result: declined}}, {ask: agent_mode}]
        on_fail: [{set: {mode_result: unknown}}, {ask: agent_mode}]
    was: btn_mode_client
  - id: to_proxy
    present: "mode_read and agent_mode.current != proxy"
    effect:
      - {set: {mode_result: none}}
      - issue: set_mode
        on_ok: [{set: {mode_result: restart}}, {ask: agent_mode}]
        on_refused: [{set: {mode_result: declined}}, {ask: agent_mode}]
        on_fail: [{set: {mode_result: unknown}}, {ask: agent_mode}]
    was: btn_mode_proxy
  # Server needs the free space the read's answer names (server_minimum_disk_bytes) where the assistant keeps its
  # data, and the answer says whether it is there (server_eligible); below it the button is off, with the free and
  # the needed space drawn (network.mode_card.server_disk_gate), from the read's answer. The English value of that
  # key also types the minimum by hand ("Requires ≥256 GB free disk"), beside its {required} parameter.
  - id: to_server
    present: "mode_read and agent_mode.current != server"
    slots: [reason]
    enabled: "agent_mode.server_ok"
    reason: network.mode_card.server_disk_gate
    effect:
      - {set: {mode_result: none}}
      - issue: set_mode
        on_ok: [{set: {mode_result: restart}}, {ask: agent_mode}]
        on_refused: [{set: {mode_result: declined}}, {ask: agent_mode}]
        on_fail: [{set: {mode_result: unknown}}, {ask: agent_mode}]
    was: {root: btn_mode_server, reason: tooltip_mode_disk_gate}
  # Language: the field opens the menu of the bundles the app shipped with; a pick sets the app's language on this device.
  - {id: language, effect: [{toggle: language_open}], was: dropdown_language}
  - {id: pick_language, prefix: mi, per: language, present: language_open, effect: [{set: {language_open: false}}], was: "language_${language.code}"}
  # The search, asked after the pause in typing (not a control).
  - {id: search_now, present: "mode = agent and query != blank and places = idle", effect: [{ask: places}]}
  # A place in the menu: sends it, closes the menu, and reads where you are again.
  - id: pick_place
    prefix: mi
    per: place
    present: has_places
    effect:
      - {set: {results_open: false, place_result: none}}
      - issue: set_place
        on_ok: [{ask: place}]
        on_refused: [{set: {place_result: not_saved}}, {ask: place}]
        on_fail: [{set: {place_result: unknown}}, {ask: place}]
  # Clear the search (the field's trailing button, and a tap outside the menu).
  - {id: clear_search, present: "mode = agent and query != blank and not (places = pending)", effect: [{set: {query: blank, results_open: false}}, {drop: [places]}]}
  # Interface (CSD-026), the assistant's renderer.
  - {id: viz_settings, present: "mode = agent", effect: [{leave: true}], was: btn_viz_settings}
  # Sign out hands to the shell's sign-out, as CSD-037's does (CSD-149; CSD-037 section 2.5).
  - {id: sign_out, effect: [{leave: true}], was: btn_logout}
  # Re-run setup is the assistant's: with none, there is no configuration to delete.
  - {id: rerun, present: "mode = agent", effect: [{set: {reset_failed: false}}, {open: rerun_confirm}], was: btn_rerun_setup}
  # Data management (CSD-039) and consent (CSD-053).
  - {id: data_management, effect: [{leave: true}], was: btn_data_management}
  - {id: consent, effect: [{leave: true}], was: btn_consent}
```

The three planes of section 2.0.1 share nothing but `mode`, so the card is explored as three parts
(CSD5.md, `csd:parts`): the assistant's plane, the ground, and this device's own preferences with the
doors out. `--parts CSD-022` derived the same three components; the names and the grouping are the
planes'.

```yaml csd:parts
crossings: [mode]
parts:
  assistant:
    inputs: [mode, setup, config, agent_mode, mode_result, set_mode, rerun_setup, reset_failed, sheet]
    instances: [read_setup, set_up_agent, ai_config, ai_route, read_config, refresh, llm_settings, mode_state, modes,
      mode_now, mode_restart, mode_declined, mode_unknown, read_mode, mode_retry, to_client, to_proxy, to_server,
      viz_settings, rerun, rerun_confirm, reset_not_done, app_mode]
  ground:
    inputs: [mode, place, places, query, results_open, place_result, set_place]
    instances: [place_needs_agent, place_state, read_place, place_retry, search, search_now, places_state, pick_place,
      clear_search, place_not_saved, place_unknown]
  device:
    inputs: [mode, language_open, live_background, classic_viz, theme, brightness, communities]
    instances: [page, language, pick_language, communities_card, communities, communities_unanswered,
      live_background, classic_viz, theme, brightness, sign_out, data_management, consent, app_info, app_version]
```

### 2.2 Where the code differs from the card

The model above is the screen as it should be drawn. The code draws most of it, under its old tags (the
the `was:` entries). Where it does something else, the difference is one entry below, and
`packaging/check_csd_code_gaps.py` proves each entry against the tree. The largest are: the whole page waits
for the AI configuration; a failed read is drawn as values (the .env file's for the configuration, Proxy and
0 GB for the mode, no place for where you are); a switch of the mode is confirmed and its outcome is not
said; and the one door to set up an assistant later is keyed on an answer that is never true on a claimed node.

```yaml csd:code_gaps
- id: page-waits-for-config
  card: 'every section is drawn whatever the assistant''s reads say: the AI configuration''s read has its own loading state in its own section (state_agent_settings_ai_config__loading), and sign out, the language and the rest are drawn while it is pending'
  code: 'while isLoading (SettingsViewModel.loadLlmConfig, on every open, every build) SettingsScreen draws settings_loading in place of the whole page, sign out included'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SettingsScreen.kt
  open_while: 'if \(isLoading\) \{'
- id: config-failure-drawn-as-config
  card: 'a configuration read that got no answer, or an answer with no reason id (the assistant''s 401 is a sentence), is drawn as failed in its own section (state_agent_settings_ai_config__error), never as values'
  code: 'SettingsViewModel.loadLlmConfig catches the failure, logs that it is falling back to .env, and draws the provider and model of the .env file or of secure storage as if the assistant had answered'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SettingsViewModel.kt
  open_while: 'falling back to \.env'
- id: app-info-mode-unanswered
  card: 'App info''s mode row is drawn from the AI configuration''s answer, and only once it has come (app_mode, present when config_read)'
  code: 'InfoRow(mobile.settings_mode) is drawn on every build from isCirisProxy, which starts false: it says BYOK before an answer, after a failed read, and on a node build with no assistant (CIRISApiClient.getLlmConfig returns an empty configuration under nodeSkip)'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SettingsScreen.kt
  open_while: 'InfoRow\(localizedString\("mobile\.settings_mode"\)'
- id: app-version-hardcoded
  card: 'App info''s version row is this build''s version (app_version)'
  code: 'the row says "2.1.0 (KMP)", a literal, on every build; the build''s version is CLIENT_VERSION, projected from VERSION'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SettingsScreen.kt
  open_while: '"2\.1\.0 \(KMP\)"'
- id: mode-section-has-no-states
  card: 'the mode''s read has its own states in its section (state_agent_settings_mode_state: loading, error with Retry, populated), and the line naming the mode and the buttons are drawn only from an answer (mode_read)'
  code: 'AgentModeSection starts at mutableStateOf(AgentMode.PROXY) with no status, so before an answer it draws Proxy as the mode in effect and the Server button off with 0 GB free; a failed read draws the exception''s own text (errorMsg = e.message), leaves Proxy marked as the mode with Client still pressable, and offers no Retry'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SettingsScreen.kt
  open_while: 'mutableStateOf\(AgentMode\.PROXY\)'
- id: mode-in-effect-is-a-button
  card: 'the mode the assistant is set to is a line (txt_agent_settings_mode_now); a button is offered for each other mode only (to_client, to_proxy, to_server)'
  code: 'AgentModeSelector draws the three modes as three buttons, the one in effect among them; a press on that one does nothing and says nothing (onModeChange keeps only a target that is not the mode)'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SettingsScreen.kt
  open_while: 'if \(target != mode\) pendingMode = target'
- id: mode-switch-confirmed
  card: 'a switch is one step (L6): PUT /v1/system/agent-mode signs no row and switching back undoes it, so the model has no confirm; the code''s confirm is written under the draft fence below'
  code: 'a press opens dialog_mode_confirm (network.mode_card.confirm_change_*), and only its btn_mode_confirm, labelled Restart Edge, sends the PUT; btn_mode_cancel sends nothing'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SettingsScreen.kt
  open_while: 'dialog_mode_confirm'
  blocked_on: 'the open question in section 7: is a switch that takes effect only when the assistant restarts confirmed, like a stop (CSD-145), or one step'
  decides: 'CIRISConstitution (the rule), Eric (the screen)'
- id: mode-outcome-unsaid
  card: 'the outcome of a switch stays under the buttons until the next one: stored, to take effect when the assistant restarts (txt_agent_settings_mode_restart); the assistant''s no (txt_agent_settings_mode_declined); no answer, so whether it was stored is not known (txt_agent_settings_mode_unknown); and the mode is read again'
  code: 'on success AgentModeSection marks the new mode as in effect and never reads requiresRestart (AgentModeChangeResult.Success carries it), and nothing restarts the assistant, though the confirm''s button says Restart Edge; the disk refusal is an untagged line (network.mode_card.insufficient_disk_error) and every other failure an untagged line of the answer''s or the exception''s English text; the mode is not read again'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SettingsScreen.kt
  open_until: 'requiresRestart'
- id: mode-no-answer-as-refusal
  card: 'a switch that got no answer (a 500, a timeout, a dropped connection) is on_fail, mode_unknown; only a 400, a 401 or a 403 is the assistant''s no (mode_declined)'
  code: 'CIRISApiClient.setAgentMode returns AgentModeChangeResult.Failure for every status but 200 and the disk 400, and for an exception, so no answer and a no are one value and the screen says the same for both'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'AgentModeChangeResult\.Failure\(e\.message'
- id: ground-has-no-states
  card: 'where you are has its own states (state_agent_settings_place_state: loading, error with Retry, empty, populated); the search box is input_agent_settings_search; the search''s answer is drawn as loading, error, no place found, or the places (state_agent_settings_places_state, mi_agent_settings_pick_place)'
  code: 'LocationSection draws the current place only when currentLocationDisplay is not null, so a failed read (loadCurrentLocation sets null) and a place never set draw the same nothing; the box, its clear button and the places carry no tag; a failed or empty search draws nothing (searchLocations sets an empty list). The view model is the app''s (CIRISApp), so the last search''s text and places are still there on the next visit'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SettingsScreen.kt
  open_while: 'currentLocationDisplay\?\.let \{ location ->'
- id: place-outcome-transient
  card: 'the outcome of a pick stays under the search until the next pick, the assistant''s no (txt_agent_settings_place_not_saved) or no answer (txt_agent_settings_place_unknown), and where you are is read again'
  code: 'SettingsViewModel.selectLocation puts Failed to save location and the assistant''s sentence, or Failed to update location and the exception, in a snackbar, in English, gone after a few seconds; CIRISApiClient.updateUserLocation turns an exception into a success-false answer, so no answer is drawn as the assistant''s no; on success the place drawn is the answer''s, not a read'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SettingsViewModel.kt
  open_while: '_errorMessage\.value = "Failed to save location: '
- id: place-read-on-node
  card: 'with no assistant nothing about where you are is read (read_place is present only when mode = agent)'
  code: 'SettingsScreen''s LaunchedEffect calls viewModel.loadCurrentLocation() on every build, so a node build sends GET /v1/setup/location, which the node does not serve itself and has no assistant to forward to'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SettingsScreen.kt
  open_while: 'viewModel\.refresh\(\)\n\s*viewModel\.loadCurrentLocation\(\)'
- id: rerun-on-node
  card: 'Re-run setup is the assistant''s: present only when mode = agent'
  code: 'btn_rerun_setup is drawn on every build, outside the agent plane''s gate; on a node build, with no assistant to configure, it still deletes this device''s .env file and restarts the app into the wizard'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SettingsScreen.kt
  open_while: 'btn_viz_settings(?:(?!hasAgent)[\s\S])*btn_rerun_setup'
- id: rerun-failure-transient
  card: 'a re-run that could not delete the configuration says so under the button until the next press (txt_agent_settings_reset_not_done)'
  code: 'SettingsViewModel.rerunSetupWizard puts Failed to re-run setup and the exception''s text in a snackbar, in English, gone after a few seconds'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SettingsViewModel.kt
  open_while: '_errorMessage\.value = "Failed to re-run setup: '
- id: refresh-on-node
  card: 'Refresh reads the AI configuration again, so it is present only with an assistant (mode = agent)'
  code: 'btn_refresh is drawn in the top bar on every build; on a node build it repeats a read that getLlmConfig skips'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SettingsScreen.kt
  open_while: 'actions = \{\s*IconButton\(\s*onClick = \{ viewModel\.refresh\(\) \}'
- id: set-up-door-reads-the-node
  card: 'Set up your assistant (set_up_agent) is offered when this device''s node has no configured assistant (setup.unconfigured)'
  code: 'the shell computes brainUnconfigured from GET /v1/setup/status as setup_required and not config_exists (CIRISApp.kt); the node answers that route itself and never forwards it (CIRISServer src/auth/bootstrap.rs setup_status: setup_required is the node''s own first run and config_exists its negation), so the value is true only before the node is claimed and btn_set_up_agent is never drawn to a signed-in person. The other ways into Setup in CIRISApp.kt are on sign-in and first run, so a person who chose no assistant has no door to add one later'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 's\.setup_required && !s\.has_env_file'
  blocked_on: 'CIRISServer: no route says whether the node''s folded assistant still needs setup (section 7, question 3)'
  owner: CIRISServer
- id: models-listed-unused
  card: 'this screen draws no list of models: the provider and the model are the AI configuration''s answer, and choosing them is CSD-021''s'
  code: 'SettingsViewModel.applyConfig calls fetchModelsForProvider for a configuration that has a key, which sends POST /v1/setup/list-models on every open; nothing on this screen draws the result'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SettingsViewModel.kt
  open_while: 'fetchModelsForProvider\(config\.provider\)'
- id: communities-no-unanswer
  card: 'the answer is a Choice over its three values (opt_agent_settings_communities): unanswered, yes and no, so an answer can be taken back'
  code: 'LocalCommunitiesSection offers yes and no only; once answered, the question cannot be put back to unanswered on this screen'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SettingsScreen.kt
  open_until: 'LocalCommunityIntent\.UNANSWERED to \(|opt_agent_settings_communities\.unanswered'
  decides: 'Eric: whether an answer can be taken back here, or the question offers yes and no only once answered'
- id: lines-untagged
  card: 'every line the model draws carries its derived tag, among them the AI configuration''s route line (txt_agent_settings_ai_route), the re-run confirmation (sheet_agent_settings_rerun_confirm), the communities card (card_agent_settings_communities_card) and App info (card_agent_settings_app_info, txt_agent_settings_app_version, txt_agent_settings_app_mode)'
  code: 'the provider and model line under LLM settings, the reset AlertDialog itself (its buttons are btn_reset_confirm and btn_reset_cancel), the communities column and the App info rows carry no tag'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SettingsScreen.kt
  open_until: '(?s)\A(?=.*txt_agent_settings_ai_route)(?=.*sheet_agent_settings_rerun_confirm)(?=.*card_agent_settings_communities_card)(?=.*card_agent_settings_app_info)'
```

The code's confirm before a switch, as the model would hold it if it were ruled for. It is not gated:
`set_mode` signs no row and switching back undoes it, so L6 (`rowless_confirm_unruled`) refuses a confirm on
it, and the one rowless write a confirm is allowed on is CSD-145's stop. It stays here, and its three tags stay
unclaimed (`--unclaimed CSD-022`), until section 7's first question is answered (gap `mode-switch-confirmed`).

The fence also holds the top bar's back arrow (`btn_back`). It is in the Kotlin, so the model must account for
it, and it is drawn in no state a person can reach: as a gated act it would be an instance that is never present.
The mismatch is the client's (code that cannot run), and nothing moves it into the gated blocks: deleting the arrow
from `SettingsScreen.kt` deletes its entry here.

```yaml csd5-draft
acts:
  # SettingsScreen's top bar: the arrow is ScreenTopBar's navigationIcon. Inside the shell ScreenTopBar draws no
  # navigationIcon (ui/shell/ScreenTopBar.kt, LocalInsideShell), and this screen is drawn only inside the shell (both
  # shells in CIRISApp.kt provide LocalInsideShell; only Startup, Login, MeshUpgraded, Setup and ServerConnection are
  # drawn without it, `showSidebar`), so btn_back is never drawn. The shell's own back leaves.
  - {id: back, effect: [{leave: true}]}
writes:
  set_mode: {via: {verb: PUT, path: /v1/system/agent-mode}, sends: [], row: null, confirm: true, observed_by: agent_mode}
instances:
  - id: mode_confirm
    primitive: ConfirmSheet
    shows: []
    was: {root: dialog_mode_confirm, confirm: btn_mode_confirm, cancel: btn_mode_cancel}
    confirm:
      - issue: set_mode
        on_ok: [{set: {mode_result: restart}}, {ask: agent_mode}]
        on_refused: [{set: {mode_result: declined}}, {ask: agent_mode}]
        on_fail: [{set: {mode_result: unknown}}, {ask: agent_mode}]
```

The `TrustSecurityCard`, `AttestationSection` and `AttestationCheckRow` composables in SettingsScreen.kt are
defined and never called, so the five tags they hold (`btn_copy_attestation_logs`, `btn_retry_attestation`,
`btn_refresh_attestation`, `btn_toggle_raw_details`, `btn_learn_more`) are drawn by nothing and claimed by no
card. The attestation ladder is CSD-052's; the two `csd:shows` rows for it above stay `proposed:`.

### 2.3 What was seen on a node, and what was read

Nothing on this card was seen on a node. No flow drives this screen (section 4 is unwritten), no answer was
kept and no run was recorded. Every answer and refusal above was read in source: CIRISServer v0.7.5
(`src/auth/bootstrap.rs` `setup_status`, `src/auth/session.rs` `logout`, `src/proxy.rs`, which forwards to
the folded assistant only what the node does not serve), CIRISAgent v3.0.13 (`ciris_engine/logic/adapters/api/`
`routes/system/agent_mode.py`, `routes/setup/location.py`, `routes/setup/config.py`,
`routes/system/llm_routes.py`, `dependencies/auth.py`), and this repo's Kotlin as named in section 2.1.

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| sign out | `POST /v1/auth/logout` | **CIRISServer** | live (`src/auth/session.rs` `logout`: 204, or 401 `auth.session.missing_bearer` with no bearer and `auth.session.invalid_token` with a dead one). The node serves it itself, so the assistant's own logout is never reached from the app. **This screen does not send it**: `btn_logout` hands to the shell's sign-out (`CIRISApp.kt`, the Settings arm, `signOut.ask()` under the destinations shell), whose confirm sends it (CSD-149; CSD-037 section 2.5) |
| search a place | `GET /v1/setup/location-search?q=&limit=10` | CIRISAgent | live (`routes/setup/location.py` `search_locations`, no session; `q` of 2 to 100 characters) — `CIRISApiClient.searchLocations` from `SettingsViewModel.searchLocations`, after a 300 ms pause. Not offered on a node build (`SettingsPlanes`); a failure is drawn as no places today (gap `ground-has-no-states`) |
| set your ground | `POST /v1/setup/location` | CIRISAgent | live (`location.py` `update_user_location`, no session): 200 `{success, message, location_display}`, and `success: false` with a sentence and no id is its no — `CIRISApiClient.updateUserLocation` from `SettingsViewModel.selectLocation`. Not offered on a node build (gap `place-outcome-transient` for how its outcome is drawn) |
| read your ground | `GET /v1/setup/location` | CIRISAgent | live (`location.py` `get_current_location`, no session) — `CIRISApiClient.getCurrentLocation` from `SettingsViewModel.loadCurrentLocation`. **Sent on every build**, a node build included, where the node does not serve it and has no assistant to forward it to (gap `place-read-on-node`) |
| the country list | `GET /v1/setup/countries` | CIRISAgent (`setup/location.py:237`) | live, **wired and unreached, deliberately**. It returns every country it knows, with its currency code. The place picker is search-only (`location-search` already returns the country of each hit), so it does not need it, and no CC clause asks for a country list. The display-currency dropdown that once sat beside it is gone: its one reader was the wallet, removed on 2026-12-13. Wiring it would be a second source for a value that already has one (AGENTS.md). Candidate for removal from `CIRISApiClientProtocol` |
| the agent's mode (client / proxy / server) | `GET` · `PUT /v1/system/agent-mode` | **CIRISAgent** (`routes/system/agent_mode.py`: `get_agent_mode` is OBSERVER, `put_agent_mode` SYSTEM_ADMIN) | live — `AgentModeSection`, agent builds only. GET answers `{data: AgentModeStatus}`. PUT answers 200 `{data, requires_restart: true}` (always true: it stores the mode and restarts nothing), 400 `{"error": "INSUFFICIENT_DISK", available_bytes, required_bytes}`, a 401 or 403 that is a sentence with no id (`dependencies/auth.py`), and a 500 that is a sentence. One step on this card (L6); the code confirms first and drops `requires_restart` (gaps `mode-switch-confirmed`, `mode-outcome-unsaid`). **This card owns it** (route map duplicate pair 9): it is the agent's configuration, like the AI configuration beside it, and nothing a node serves. The Network hub's `ModeCard` (LayerGlobalCommons, CSD-051) is the duplicate: a cohort surface calling an agent-only route, which 404s on a node build |
| the LLM config read-back | `GET /v1/setup/config` | CIRISAgent | live (`routes/setup/config.py` `get_current_config`; once configured it needs a session, and its 401 is the sentence `Authentication required`) — `CIRISApiClient.getLlmConfig`, which skips it under `nodeSkip` and returns an empty configuration; then `GET /v1/system/llm/ciris-services/status` (`routes/system/llm_routes.py`), whose failure is read as enabled. A failed read is drawn from .env today (gap `config-failure-drawn-as-config`) |
| the node's setup status | `GET /v1/setup/status` | **CIRISServer** | live (`src/auth/bootstrap.rs` `setup_status`, loopback, no session): the NODE's first run, `setup_required` its first run and `config_exists` the negation. The node answers it itself and never forwards it (`src/proxy.rs`, the test at :397 and :408), so the assistant's own (`routes/setup/status.py`) is never reached. Read by the shell, not this screen (`CIRISApp.kt` `brainUnconfigured`); it keys `btn_set_up_agent` (gap `set-up-door-reads-the-node`) |
| language / theme / viz | — | **device** | `SecureStorage`; no route, correctly |
| self-attestation | `GET /v1/setup/verify-status` · `/attestation-status` | CIRISAgent | live (`setup/attestation.py`); the node's `/v1/system/verify-status` is a different route. **Not called from this screen**: the calls are inside `TrustSecurityCard`, which nothing draws (section 2.2); the ladder is CSD-052's |
| this build's locale manifest | — **nothing emits it** | **CIRISClient** | **missing, and ours.** CIRISVerify verifies `provenance:build_manifest:{target}:locale:{lang_code}` from v3.8.0 — `ciris-verify-core/src/federation_provenance.rs:56`, constructor `:160`, longest-prefix dispatch `:432`. What is absent is the PRODUCER: nothing in this repo outside `FSD/CSD/` names `build_manifest` — no workflow, no packaging script, no pinned `ciris-verify`. We ship the locale bundles (AGENTS.md: "`localization/` — the OTHER thing this repo owns"), so only we can sign them. **CIRISClient#102** |

### 3.1 Every route this screen calls (generated)

<!-- generated: python3 packaging/check_csd_routes.py --print CSD-022 (screen Settings; heuristic) -->
| value | endpoint | owner | state |
|---|---|---|---|
| `getLlmConfig` | `GET /v1/setup/config` | CIRISAgent (front door) | called — `viewmodels/SettingsViewModel.kt:320` |
| `listModels` | `POST /v1/setup/list-models` | CIRISAgent (front door) | called — `viewmodels/SettingsViewModel.kt:576` |
| `getCurrentLocation` | `GET /v1/setup/location` | CIRISAgent (front door) | called — `viewmodels/SettingsViewModel.kt:1156` |
| `updateUserLocation` | `POST /v1/setup/location` | CIRISAgent (front door) | called — `viewmodels/SettingsViewModel.kt:1124` |
| `searchLocations` | `GET /v1/setup/location-search` | CIRISAgent (front door) | called — `viewmodels/SettingsViewModel.kt:1099` |
| `getAgentMode` | `GET /v1/system/agent-mode` | CIRISAgent (front door) | called — `ui/screens/SettingsScreen.kt:2242` |
| `setAgentMode` | `PUT /v1/system/agent-mode` | CIRISAgent (front door) | called — `ui/screens/SettingsScreen.kt:2261` |
| `getLlmConfig` | `GET /v1/system/llm/ciris-services/status` | CIRISAgent (front door) | called — `viewmodels/SettingsViewModel.kt:320` |

`POST /v1/setup/list-models` is sent by `SettingsViewModel.fetchModelsForProvider` and drawn by nothing here
(gap `models-listed-unused`).

`CIRISServer` v0.7.5 serves sixteen `/v1/setup/` method and path pairs of its own (its wheel's
`routes.tsv`), among them `/v1/setup/status`, `/root`, `/connect-node`, `/owned-nodes`, `/claim-remote`,
`/consent-disclosure` and `/reset-device-auth` — **and no `/v1/setup/location*`, `/config` or
`/list-models`**. Those reach the folded assistant through the node's forwarding (`src/proxy.rs`), and
nothing when the node has no assistant.

## 4. Flow (how)

Open Me › preferences (`nav_me_preferences`), on a node build. On the old grid, in test mode only, the
path is My things → Devices & keys → Settings.

```yaml
expect:
  state: populated
  visible: [dropdown_language, btn_logout]
  absent: [btn_llm_settings, btn_viz_settings]
```

The `absent:` line is pinned by `SettingsPlanesTest` (§6.1).

Change the language.

```yaml
expect:
  visible: ["language_yo"]
```

Sign out. Under the destinations shell the shell's confirm (`sheet_sign_out`, CSD-149) comes first, and
its confirm signs out.

```yaml
expect:
  screen: Login
```

On an agent build, the agent plane is present.

```yaml
expect:
  visible: [btn_llm_settings, btn_viz_settings, btn_data_management, btn_consent]
```

## 5. QA plan

**Platforms.** All five, and this is the surface where that matters most: sign
out must work on every platform, and a stale `clientMode=AGENT` can put one
platform on Interact and hide a node-build defect there.

**Not tested here.** Play Integrity / App Attest cannot be satisfied in CI, so
the attestation card is driven to its unverified rung and the rung is asserted;
the verified rung is a device test.

## 6. Card vs API vs CC — the delta

1. **Reachability, not membership — closed.**
   `CirclesNavTest.settingsLivesUnderThisDeviceOnEveryBuild` and
   `theNodeBuildIsASubsetOfTheAgentBuild` assert the *nav tree*: a node build
   has no LLM settings. `SettingsScreen` is a second door to `btn_llm_settings`
   and `btn_viz_settings` that the tree does not see, so `hasAgent` is threaded
   into `SettingsScreen`, the agent plane is gated on it, and
   `SettingsPlanesTest` pins *reachability*. The screen's own back arrow
   (`btn_back`, to `homeTarget`) is never drawn: the screen is drawn only inside
   the shell, whose `ScreenTopBar` drops a screen's `navigationIcon` (section 2.2,
   the draft fence); the shell's back leaves.
2. **Ground is agent-only.** Where you are is kept by the assistant, in its
   .env file, behind three `/v1/setup/location*` routes the node does not
   serve itself. This is the card the Locked Spec calls "ground" — it
   belongs to the PERSON and should work on every build. **Ask (CIRISServer):
   serve `/v1/setup/location`, or move the person's ground off the agent.**
   The client half is mostly closed: a node build does not offer the search,
   and says why (`txt_settings_location_needs_agent`); it still sends the
   read (gap `place-read-on-node`). The server half is CIRISServer#668, which
   also asks for the agent mode as a node fact; when a node answers it,
   `SettingsPlanes` widens to offer both on a node build.
3. **The three planes are one scroll.** A person cannot tell that language is
   theirs, ground is the node's, and AI configuration is the brain's. The
   `## 2.0.1` table is the split the screen should render as three cards with
   three headings.
4. **CC:** `attestation:self_verify` and `hardware_custody:{platform}` are the
   two families this screen genuinely emits about itself, and CC 3.4.5's
   disposition note confirms they are pro-self statements needing no consent
   gate. They were drawn as a level ladder with no CEG binding; today the
   ladder is drawn nowhere on this screen (`TrustSecurityCard` is never
   called, section 2.2). Binding them, where CSD-052 draws the ladder, would
   let the receipt sheet explain what "Level 4" means in the same vocabulary
   the rest of the app uses.
5. **Localization:** `dropdown_language` picks among the shipped bundles and attests
   nothing about them. `provenance:build_manifest:{target}:locale:{lang_code}`
   (CC 3.1.2) is the family that answers "is the Yorùbá you are reading the
   signed one". **Ask (CIRISVerify / this repo): carry the per-locale manifest
   digest into the build so the picker can show it.**
6. **A switch of the assistant's mode is stored, not in effect.**
   `PUT /v1/system/agent-mode` writes the mode and answers
   `requires_restart: true` every time; nothing restarts the assistant, and
   the client drops the flag, so the screen shows the new mode as the one in
   effect. The code's confirm promises the restart (its button reads
   Restart Edge) and nothing performs it. The card draws the truth, that the
   mode takes effect when the assistant restarts (`mode_restart`); who
   restarts it is section 7's second question.
7. **The door to set up an assistant later reads the node.** The shell asks
   `GET /v1/setup/status` whether the assistant needs setup, and the node
   answers it about itself (CIRISServer `src/auth/bootstrap.rs`
   `setup_status`; the proxy test in `src/proxy.rs` asserts the assistant's
   answer is never reached). On a claimed node the answer is always no, so
   `btn_set_up_agent` is never drawn. **Ask (CIRISServer): a route, or a
   member of the node's own answer, that says whether the folded assistant
   still needs setup** (section 7, question 3).

## 7. Open questions (who decides)

1. **Is a switch of the assistant's mode one step or confirmed?** It signs no
   row and switching back undoes it, so L6 gives it one step, and the card
   models one step; but it takes effect only when the assistant restarts,
   which is what CSD-145's stop is confirmed for. CIRISConstitution decides
   the rule (`rowless_confirm_unruled`), Eric the screen. Until then the code's
   confirm is a gap (`mode-switch-confirmed`) and its model is under the draft
   fence in section 2.2.
2. **After a switch, does the client restart the assistant, or say that the
   switch waits for the next restart?** Eric, with CIRISAgent, whose PUT
   always answers `requires_restart: true` and restarts nothing. The card
   draws the second (`txt_agent_settings_mode_restart`).
3. **Which route says whether this device's assistant still needs setup?**
   CIRISServer: the node answers `GET /v1/setup/status` about its own first
   run and never forwards it, so the client cannot ask the assistant's
   `routes/setup/status.py`. Until it is answered, the one door to add an
   assistant later is never drawn (gap `set-up-door-reads-the-node`).
4. **Is the sign-out confirm ruled?** This screen hands sign-out to the
   shell's, which confirms it. The question is CSD-037's section 7, question 3:
   Eric for the screen, CIRISConstitution for the rule, and whether its gated
   home is CSD-149.
5. **Can the local-communities answer be taken back?** The card's Choice
   offers unanswered again; the code offers yes and no only once answered.
   Eric decides (gap `communities-no-unanswer`).
6. **Does this card become two?** Its agent half is placed under More › the
   agent and the rest under Me › preferences. CSD-149 section 2.8, still
   open, question 1: the client lead decides, in the PR that re-places it.
