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

`nav_map` derives `destination_me -> nav_me_preferences ->
nav_epistemic_agent_settings`: this screen is Me › preferences (CSD-149 section
2.11), in the app's only shell since CIRISClient#547. Present in BOTH modes:
`NavSurface.AgentSettings` is in `ShellEntry.ME_PREFERENCES` and not in its
agent-only set (only `ClientInterface` is), because settings are this device's
too (language, ground) and every build's. CSD-149 places its agent half under More › the agent
and asks whether this card becomes two (CSD-149 section 2.8, still open,
question 1; the client lead decides).

### 2.0.1 The three planes on this screen, which the code does not separate

| plane | sections | works without an agent? |
|---|---|---|
| **the PERSON's, on this device** | language, theme, brightness, live background, classic-viz, the Visualization entry | yes — all local (`SecureStorage`) |
| **the PERSON's, on the node** | sign out, data management, consent, and one row that says where the person is and opens Around you (CSD-002) | yes |
| **the AGENT's** | AI configuration → LLM, agent mode, attestation, set up the AI assistant again | no |

**Set up the AI assistant again** changes how the AI assistant is set up and keeps
the person's data and key. It is neither of the two acts that clear this device,
Start over and Erase everything (CSD-039 section 1.1), and its confirm says where
those are. With no AI assistant it is not drawn. It clears a file in this device's
own home, so it is for this device's own AI assistant only: it is not drawn while
another device's CIRIS is open, nor in a browser, which has no such file. The same
holds for the first setup of one, "Set up the AI assistant" (`SettingsPlanes.offersSetUp`).

**What opens is the assistant's own steps** (CIRISClient#743; CSD-083 §2.6): its AI
provider and the review. The person has this page open as the owner, so nothing about
their CIRIS ID, their sign-in or who sees them is asked or sent. After "again" CIRIS
starts anew. One mark kept on this device (`AssistantSetupDue`, a yes and nothing else)
opens the steps once the person is signed in; it goes when they finish or leave.

The screen gates the agent's plane — agent mode, AI
configuration, the Interface entry, setting up the AI assistant again — on the probed
`ClientMode` (`SettingsPlanes`, `hasAgent` threaded from `CIRISApp.kt`). The three planes are one scroll (§6.3).

**The location is not managed here** (CIRISClient#757). One row, "Where you are", says the place in words, or that it is not
set, or that it could not be read, and opens Around you (CSD-002), the one page where it is searched, changed and taken
away and where first run's question about local communities is answered again. The row is on every build: with an AI
assistant it reads what the assistant holds, without one what is kept on this device.

```yaml csd:shows
registry_sha256: 2143184473b97c5f807422276788a54a78a41798e68b720decd4dea968e125da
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
    use: display-only
    type: string
    example: "Lagos, Nigeria"
    renders: "Where you are: the place, in words, in the row that opens Around you (CSD-002), where it is changed"
    tag: txt_agent_settings_where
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
    renders: "This app verified itself — an attestation ladder. CC 3.4.5 files this as a pro-self statement about the emitter, so it is the one integrity claim this screen may make about itself. NOT DRAWN on this screen: the ladder is CSD-052's."
    tag: "proposed:settings_attestation_level"
  - ceg: "hardware_custody:{platform}"
    bind: {platform: android}
    use: display-only
    type: float
    example: 1.0
    renders: "Held in this phone's secure hardware — the Play Integrity / App Attest rung. NOT DRAWN on this screen (CSD-052)."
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
empty:     {tag: state_agent_settings_place_state, renders: "not a whole-page state: the device preferences always have values. The one empty is the row Where you are, by its value `empty`: 'Not set' (mobile.settings_not_set)"}
loading:   {tag: settings_loading, renders: "mobile.settings_loading_config while the AI configuration is read, in the AI configuration section only, with every other section drawn, sign out included. The mode (state_agent_settings_mode_state__loading) and the row Where you are (state_agent_settings_place_state) say it in their own sections"}
error:     {tag: state_agent_settings_ai_config__error, renders: "a read that got no answer, or an answer with no reason id, said in its own section and never as the values it would have drawn: the AI configuration (state_agent_settings_ai_config__error), the mode (state_agent_settings_mode_state__error, with Retry) and where you are (the row's value `error`, 'Couldn't read where you are.')"}
```

### 2.1 The screen as a function of its inputs (CSD/5)

Read from the Kotlin, not from a run: `ui/screens/SettingsScreen.kt` (the screen and its sections
`AgentModeSection`, `AiConfigSection`, `PreferencesSection`, `LocationSection`, `LocalCommunitiesSection`,
`DisplaySettingsSection`, `SetUpAgainCard`, `AppInfoSection`), `ui/components/AgentModeSelector.kt` (the mode
the assistant is set to and a button for each other one), `viewmodels/SettingsViewModel.kt` (every read and
write the screen makes; the view model is the app's, so `enter` takes the last visit's search and outcomes
away) and the Settings arm of `CIRISApp.kt` (what the shell hands the screen). `SettingsPageTest` draws the
page against an assistant that answers by a script and brings each of its states and outcomes about;
`LookSettingsDrawnTest` draws the palettes and brightnesses in every language, and a store that refuses a pick. Where the
code and this model differ, section 2.2 says so, one gap at a time.

```yaml csd:inputs
# `mode` is the probed ClientMode the shell hands over as `hasAgent` (CIRISApp.kt, the Settings arm): `agent` when
# an AI assistant answers through this device's node, `node` when none does. The assistant's plane (its mode, its
# AI configuration, Interface, re-run setup) and Refresh are drawn only with one.
context: [mode]
local:
  # The language menu is open (PreferencesSection, `languageExpanded`).
  language_open:   {type: bool}
  # This device's preferences, kept in SecureStorage and sent nowhere (SettingsViewModel `toggleLiveBackground`,
  # `toggleForceClassicViz`, `setColorTheme`, `setBrightnessPreference`, all four through `LookKeeper`). Each starts at
  # one value; a pick reaches the others.
  live_background: {type: bool}
  classic_viz:     {type: bool}
  theme:           {type: enum, values: [scarlet, babydoll, vapor, gold, garden, forest, arctic, lapis, eggplant, lime, grim, elite, contrast]}
  brightness:      {type: enum, values: [system, light, dark]}
  # The last switch of the assistant's mode: stored, to take effect when the assistant restarts; declined by the
  # assistant (too little disk for Server, or a sentence with no id); or no answer came.
  mode_result:     {type: enum, values: [none, restart, declined, unknown]}
  # Setting up the AI assistant again could not delete its configuration.
  reset_failed:    {type: bool}
reads:
  # Which of the four preferences above this device kept, asked by each pick (`LookKeeper.notKept`): its store can refuse
  # one, a locked keyring for example. No route answers it. The app writes a pick as it is made and has the answer when
  # the write has ended; the model's `failed` and the wait before the answer draw no line.
  kept:
    via: local
    of: [live_background, classic_viz, theme, brightness]
    carries:
      live_background: {type: bool, facet: data}
      classic_viz:     {type: bool, facet: data}
      theme:           {type: bool, facet: data}
      brightness:      {type: bool, facet: data}
  # Whether this device's assistant still needs setup. The shell asks at its gate (CIRISApp.kt `brainUnconfigured`)
  # and hands the answer to this screen, which draws false for a read that failed. On a node that names
  # `node:forwards-agent-routes` (server 0.7.4 and later, with an assistant) the assistant's own `cognitive_state`
  # in GET /v1/system/health says it: SETUP is `unconfigured` (`brainUnconfiguredFrom`, ClientMode.kt). Elsewhere
  # it is GET /v1/setup/status, no session (CIRISServer src/auth/bootstrap.rs `setup_status`, loopback only),
  # setup_required and not has_env_file, which the node answers about its own first run.
  setup:
    via: {verb: GET, path: /v1/setup/status}
    of: []
    carries:
      unconfigured: {type: bool, facet: data}
  # GET /v1/setup/config on the assistant, through the node (CIRISAgent routes/setup/config.py `get_current_config`,
  # `_require_auth_if_configured`), then GET /v1/system/llm/ciris-services/status (routes/system/llm_routes.py);
  # with a CIRIS address and no answer to that one the read is `failed` (`LlmConfigData.proxyKnown`). The provider,
  # the model and whether the CIRIS proxy carries the requests are wording here, not modelled. An answer with no reason id (the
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
  # The place of a device with no AI assistant: the person's own words, kept on this device (PlaceHereStore, CSD-002).
  place_kept:
    via: local
    of: []
    carries:
      named: {type: bool, facet: data}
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
  # Set up the AI assistant again (the code: rerun setup). Neither Start over nor Erase everything (CSD-039 section 1.1): it
  # keeps all data and the key. It deletes this device's .env (EnvFileUpdater.deleteEnvFile) and restarts the app into the wizard
  # (AppRestarter.restartApp; gap rerun-closes-on-desktop). No route. The configuration it
  # deletes cannot be put back, so it is confirmed (L6).
  rerun_setup:
    via: local
    sends: []
    row: null
    way_back: none
    confirm: true
defs:
  mode_read:   "mode = agent and agent_mode = ok"
  config_read: "mode = agent and config = ok"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SettingsScreen.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/AgentModeSelector.kt
instances:
  # The page. Every section is drawn whatever the assistant's reads say.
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
  # After a removal assistant 3.1.3 answers `none` (no provider: "Not set") or `ciris` (only CIRIS's hosted AI is left: as the hosted AI).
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
  # Where you are, in one row (WhereRow): how the assistant's read stands, and the place in words. Without an assistant
  # the words are this device's own. The row opens Around you (act `where`).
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
  - {id: where_text, primitive: FieldRow, was: txt_agent_settings_where}
  # Display (DisplaySettingsSection). Classic visualization is offered only over the live background. The palettes and the
  # brightnesses are drawn by their names in the person's language (mobile.settings_palette_*, mobile.settings_brightness_*)
  # and kept by their ids.
  - {id: live_background, primitive: Choice, var: live_background, on_change: [{ask: kept}], was: switch_live_background}
  - {id: classic_viz, primitive: Choice, var: classic_viz, enabled: live_background, on_change: [{ask: kept}], was: switch_force_classic_viz}
  - {id: theme, primitive: Choice, var: theme, on_change: [{ask: kept}], was: "chip_color_$theme"}
  - {id: brightness, primitive: Choice, var: brightness, on_change: [{ask: kept}], was: "chip_brightness_$pref"}
  # Under a pick this device did not keep, with the setting's own name: "Some changes didn't save on this device (Color
  # Palette). They'll go back to their previous values next time the app starts." (mobile.viz_settings_save_error, the
  # sentence of CSD-026). A pick of the same setting that is kept takes it away. In the app the line outlives a visit: the
  # device still holds the older value.
  - {id: live_background_unsaved, primitive: FieldRow, of: kept, present: "kept = ok and not kept.live_background"}
  - {id: classic_viz_unsaved, primitive: FieldRow, of: kept, present: "kept = ok and not kept.classic_viz"}
  - {id: theme_unsaved, primitive: FieldRow, of: kept, present: "kept = ok and not kept.theme"}
  - {id: brightness_unsaved, primitive: FieldRow, of: kept, present: "kept = ok and not kept.brightness"}
  # Its confirmation: what it clears (the AI assistant's settings), what it keeps (conversations, memory, audit logs, the
  # key), and where clearing data is, from mobile.settings_ai_setup_again_confirm and _body. Its note is for a computer
  # only, where the app closes (mobile.settings_ai_setup_again_closes; gap rerun-closes-on-desktop).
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
  # Refresh reads the AI configuration again (SettingsViewModel.refresh), and nothing else; off while that read is out.
  - {id: refresh, present: "mode = agent", enabled: "config != pending", reason: mobile.state_loading, effect: [{ask: config}], slots: [reason], was: {root: btn_refresh, reason: btn_refresh__reason}}
  # A failed read of the mode or of where you are is offered again, under its error.
  - {id: mode_retry, present: "mode = agent and agent_mode = failed", effect: [{ask: agent_mode}]}
  - {id: read_kept_place, present: "mode = node and place_kept = idle", effect: [{ask: place_kept}]}
  # To Around you (CSD-002), where the place is changed.
  - {id: where, effect: [{leave: true}]}
  # The way into the wizard on a device with no configured assistant (CIRISAgent#1075): the assistant's own steps
  # (CSD-083 section 2.6). Not drawn with another device's CIRIS open nor in a browser (`SettingsPlanes.offersSetUp`).
  - {id: set_up_agent, present: "mode = node and setup = ok and setup.unconfigured", effect: [{leave: true}], was: btn_set_up_agent}
  # The LLM settings (CSD-021).
  - {id: llm_settings, present: "mode = agent", effect: [{leave: true}], was: btn_llm_settings}
  # A switch of the assistant's mode, one per mode it is not set to. One step (L6); the outcome is drawn under the
  # buttons and the mode is read again. While a switch is out all three are off and say so (mobile.settings_saving):
  # one at a time.
  - id: to_client
    present: "mode_read and agent_mode.current != client"
    effect:
      - {set: {mode_result: none}}
      - issue: set_mode
        on_ok: [{set: {mode_result: restart}}, {ask: agent_mode}]
        on_refused: [{set: {mode_result: declined}}, {ask: agent_mode}]
        on_fail: [{set: {mode_result: unknown}}, {ask: agent_mode}]
    slots: [reason]
    was: {root: btn_mode_client, reason: btn_mode_client__reason}
  - id: to_proxy
    present: "mode_read and agent_mode.current != proxy"
    effect:
      - {set: {mode_result: none}}
      - issue: set_mode
        on_ok: [{set: {mode_result: restart}}, {ask: agent_mode}]
        on_refused: [{set: {mode_result: declined}}, {ask: agent_mode}]
        on_fail: [{set: {mode_result: unknown}}, {ask: agent_mode}]
    slots: [reason]
    was: {root: btn_mode_proxy, reason: btn_mode_proxy__reason}
  # Server needs the free space the read's answer names (server_minimum_disk_bytes) where the assistant keeps its
  # data, and the answer says whether it is there (server_eligible); below it the button is off, with the free and
  # the needed space drawn (network.mode_card.server_disk_gate), both from the read's answer.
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
    was: {root: btn_mode_server, reason: [tooltip_mode_disk_gate, btn_mode_server__reason]}
    was_why: "two lines can say why it is off: too little free space, or a switch that is out"
  # Language: the field opens the menu of the bundles the app shipped with; a pick sets the app's language on this device.
  - {id: language, effect: [{toggle: language_open}], was: dropdown_language}
  - {id: pick_language, prefix: mi, per: language, present: language_open, effect: [{set: {language_open: false}}], was: "language_${language.code}"}
  # Interface (CSD-026), the assistant's renderer.
  - {id: viz_settings, present: "mode = agent", effect: [{leave: true}], was: btn_viz_settings}
  # Sign out hands to the shell's sign-out, as CSD-037's does (CSD-149; CSD-037 section 2.5).
  - {id: sign_out, effect: [{leave: true}], was: btn_logout}
  # Set up the AI assistant again: with none, there is no configuration to delete. It deletes this device's own, so it is
  # drawn neither with another device's CIRIS open nor in a browser (`SettingsPlanes.offersSetUp`); `mode` tells no
  # such devices apart.
  - {id: rerun, present: "mode = agent", effect: [{set: {reset_failed: false}}, {open: rerun_confirm}], was: btn_rerun_setup}
  # Data management (CSD-039) and consent (CSD-053).
  - {id: data_management, effect: [{leave: true}], was: btn_data_management}
  - {id: consent, effect: [{leave: true}], was: btn_consent}
```

The three planes of section 2.0.1 share nothing but `mode`, so the card is explored as three parts
(CSD5.md, `csd:parts`): the assistant's plane, the row Where you are, and this device's own preferences with the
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
  where:
    inputs: [mode, place, place_kept]
    instances: [place_state, where_text, read_place, read_kept_place, where]
  device:
    inputs: [mode, language_open, live_background, classic_viz, theme, brightness, kept]
    instances: [page, language, pick_language,
      live_background, live_background_unsaved, classic_viz, classic_viz_unsaved, theme, theme_unsaved, brightness,
      brightness_unsaved, sign_out, data_management, consent, app_info, app_version]
```

### 2.2 Where the code differs from the card

The model above is the screen as it should be drawn. The code draws most of it, under its old tags (the
the `was:` entries). Where it does something else, the difference is one entry below, and
`packaging/check_csd_code_gaps.py` proves each entry against the tree. Three are left. One waits for the
owner: a switch of the mode is confirmed. The second:
on a computer, setting up the AI assistant again closes the app and nothing starts it again. The third: on a device
that has an owner the wizard sets up no AI assistant. After the settings were cleared there the person would sign in
to an app without one, and only Start over, which clears the data, would bring one back. So setting it up again
isn't offered there, and the door for an AI assistant that isn't set up yet leads to the owner's sign-in.

```yaml csd:code_gaps
- id: mode-switch-confirmed
  card: 'a switch is one step (L6): PUT /v1/system/agent-mode signs no row and switching back undoes it, so the model has no confirm; the code''s confirm is written under the draft fence below'
  code: 'a press opens dialog_mode_confirm, which names the mode and says when it takes effect (mobile.settings_agent_mode_confirm), and only its btn_mode_confirm, labelled Save, sends the PUT; btn_mode_cancel sends nothing'
  issue: 'CIRISClient#728'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SettingsScreen.kt
  open_while: 'dialog_mode_confirm'
  blocked_on: 'the open question in section 7: is a switch that takes effect only when the assistant restarts confirmed, like a stop (CSD-145), or one step'
  decides: 'CIRISConstitution (the rule), Eric (the screen)'
- id: rerun-closes-on-desktop
  card: 'once setting up the AI assistant again is confirmed the app goes on into the wizard, on a computer as on a phone'
  code: 'on a computer the app ends itself and nothing starts it again (AppRestarter.desktop.kt); the question says so (mobile.settings_ai_setup_again_closes), and setup opens when the person has started CIRIS again and signed in'
  issue: 'CIRISClient#703'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SettingsScreen.kt
  open_while: 'settings_ai_setup_again_closes'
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

This screen draws no attestation: the unused `TrustSecurityCard` was deleted from SettingsScreen.kt
(CIRISClient#638). The attestation ladder is CSD-052's; the two `csd:shows` rows for it above stay `proposed:`.

### 2.3 What was seen on a node, and what was read

One run is behind this card, for the assistant's setup on a device with an owner (2026-12-24, a test device with an owner and
assistant 3.1.1, no network). With the assistant's .env deleted and CIRIS started again, `GET /v1/setup/status` said
`setup_required: false`, there was no claim PIN file, and `POST /v1/self/identity`, the wizard's first step, was
refused (409 `self_identity.alias_held` under the owner's name, `self_identity.owner_held` under another).
`POST /v1/setup/complete` on the assistant's own port was taken, and the assistant worked again.

Nothing else on this card was seen on a node. No flow drives this screen (section 4 is unwritten), no answer was
kept and no run was recorded. Every answer and refusal above was read in source: CIRISServer v0.7.5
(`src/auth/bootstrap.rs` `setup_status`, `src/auth/session.rs` `logout`, `src/proxy.rs`, which forwards to
the folded assistant only what the node does not serve), CIRISAgent v3.0.13 (`ciris_engine/logic/adapters/api/`
`routes/system/agent_mode.py`, `routes/setup/location.py`, `routes/setup/config.py`,
`routes/system/llm_routes.py`, `dependencies/auth.py`), and this repo's Kotlin as named in section 2.1.

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| sign out | `POST /v1/auth/logout` | **CIRISServer** | live (`src/auth/session.rs` `logout`: 204, or 401 `auth.session.missing_bearer` with no bearer and `auth.session.invalid_token` with a dead one). The node serves it itself, so the assistant's own logout is never reached from the app. **This screen does not send it**: `btn_logout` hands to the shell's sign-out (`CIRISApp.kt`, the Settings arm, `signOut.ask()` under the destinations shell), whose confirm sends it (CSD-149; CSD-037 section 2.5) |
| where you are | `GET /v1/setup/location` | CIRISAgent | live (`location.py` `get_current_location`, no session) — `CIRISApiClient.getCurrentLocation` from `SettingsViewModel.readPlace`. Asked only with an assistant: a node does not serve it and has nobody to forward it to |
| the country list | `GET /v1/setup/countries` | CIRISAgent (`setup/location.py:237`) | live, **wired and unreached, deliberately**. It returns every country it knows, with its currency code. The place picker is search-only (`location-search` already returns the country of each hit), so it does not need it, and no CC clause asks for a country list. The display-currency dropdown that once sat beside it is gone: its one reader was the wallet, removed on 2026-12-13. Wiring it would be a second source for a value that already has one (AGENTS.md). Candidate for removal from `CIRISApiClientProtocol` |
| the agent's mode (client / proxy / server) | `GET` · `PUT /v1/system/agent-mode` | **CIRISAgent** (`routes/system/agent_mode.py`: `get_agent_mode` is OBSERVER, `put_agent_mode` SYSTEM_ADMIN) | live — `AgentModeSection`, agent builds only. GET answers `{data: AgentModeStatus}`. PUT answers 200 `{data, requires_restart: true}` (always true: it stores the mode and restarts nothing), 400 `{"error": "INSUFFICIENT_DISK", available_bytes, required_bytes}`, a 401 or 403 that is a sentence with no id (`dependencies/auth.py`), and a 500 that is a sentence. One step on this card (L6); the code confirms first (gap `mode-switch-confirmed`). **This card owns it** (route map duplicate pair 9): it is the agent's configuration, like the AI configuration beside it, and nothing a node serves. Two other screens read the mode and set nothing: the Network hub (`NetworkViewModel.loadAgentMode`, CSD-051) and Storage (`StorageScreen`, CSD-036) |
| the LLM config read-back | `GET /v1/setup/config` | CIRISAgent | live (`routes/setup/config.py` `get_current_config`; once configured it needs a session, and its 401 is the sentence `Authentication required`) — `CIRISApiClient.getLlmConfig`, which skips it under `nodeSkip` and returns an empty configuration; then `GET /v1/system/llm/ciris-services/status` (`routes/system/llm_routes.py`): with a CIRIS address and no answer to that one, who serves the requests isn't known, and the read is a failed one (`LlmConfigData.proxyKnown`) |
| the node's setup status | `GET /v1/setup/status` | **CIRISServer** | live (`src/auth/bootstrap.rs` `setup_status`, loopback, no session): the NODE's first run, `setup_required` its first run and `config_exists` the negation. The node answers it itself and never forwards it (`src/proxy.rs`, the test at :397 and :408), so the assistant's own (`routes/setup/status.py`) is never reached. Read by the shell, not this screen, and only from a node that does not name `node:forwards-agent-routes`; from one that does, `btn_set_up_agent` is keyed by the assistant's own `cognitive_state` in `GET /v1/system/health` (`CIRISApp.kt:1996-2005`, `brainUnconfiguredFrom`) |
| language / theme / viz | — | **device** | `SecureStorage`; no route, correctly |
| self-attestation | `GET /v1/setup/verify-status` · `/attestation-status` | CIRISAgent | live (`setup/attestation.py`); the node's `/v1/system/verify-status` is a different route. **Not called from this screen**; the ladder is CSD-052's |
| this build's locale manifest | — **nothing emits it** | **CIRISClient** | **missing, and ours.** CIRISVerify verifies `provenance:build_manifest:{target}:locale:{lang_code}` from v3.8.0 — `ciris-verify-core/src/federation_provenance.rs:56`, constructor `:160`, longest-prefix dispatch `:432`. What is absent is the PRODUCER: nothing in this repo outside `FSD/CSD/` names `build_manifest` — no workflow, no packaging script, no pinned `ciris-verify`. We ship the locale bundles (AGENTS.md: "`localization/` — the OTHER thing this repo owns"), so only we can sign them. **CIRISClient#102** |

### 3.1 Every route this screen calls (generated)

<!-- generated: python3 packaging/check_csd_routes.py --print CSD-022 (screen Settings; heuristic) -->
| value | endpoint | owner | state |
|---|---|---|---|
| `getLlmConfig` | `GET /v1/setup/config` | CIRISAgent (front door) | called — `viewmodels/SettingsViewModel.kt:368` |
| `getAgentMode` | `GET /v1/system/agent-mode` | CIRISAgent (front door) | called — `viewmodels/SettingsViewModel.kt:486` |
| `setAgentMode` | `PUT /v1/system/agent-mode` | CIRISAgent (front door) | called — `viewmodels/SettingsViewModel.kt:508` |
| `getLlmConfig` | `GET /v1/system/llm/ciris-services/status` | CIRISAgent (front door) | called — `viewmodels/SettingsViewModel.kt:368` |

Opening this page sends no key and asks for no list of models (`TypedSecretsStayPutTest.openingSettingsSendsNoStoredKey`):
`SettingsViewModel.fetchModelsForProvider` is called only from the old provider form, which nothing draws.

`CIRISServer` v0.7.5 serves sixteen `/v1/setup/` method and path pairs of its own (its wheel's
`routes.tsv`), among them `/v1/setup/status`, `/root`, `/connect-node`, `/owned-nodes`, `/claim-remote`,
`/consent-disclosure` and `/reset-device-auth` — **and no `/v1/setup/location*`, `/config` or
`/list-models`**. Those reach the folded assistant through the node's forwarding (`src/proxy.rs`), and
nothing when the node has no assistant.

## 4. Flow (how)

Open Me › preferences (`nav_me_preferences`), on a node build.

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
   `ShellPlacementTest` (`aBareNodeCanSignOutThroughMyIdentity`,
   `theNodeBuildIsASubsetOfTheAgentBuild`) asserts the *nav tree*: a node build
   has no LLM settings. `SettingsScreen` is a second door to `btn_llm_settings`
   and `btn_viz_settings` that the tree does not see, so `hasAgent` is threaded
   into `SettingsScreen`, the agent plane is gated on it, and
   `SettingsPlanesTest` pins *reachability*. The screen's own back arrow
   (`btn_back`, to `homeTarget`) is never drawn: the screen is drawn only inside
   the shell, whose `ScreenTopBar` drops a screen's `navigationIcon` (section 2.2,
   the draft fence); the shell's back leaves.
2. **Where you are is changed on Around you** (CSD-002, CIRISClient#757), on every
   build. This screen reads it for its one row. The AI assistant keeps it in its
   .env file behind three `/v1/setup/location*` routes; a node serves none of
   them (CIRISServer#668), so without an assistant it is the person's own words,
   kept on this device.
3. **The three planes are one scroll.** A person cannot tell that language is
   theirs, and AI configuration is the brain's. The
   `## 2.0.1` table is the split the screen should render as three cards with
   three headings.
4. **CC:** `attestation:self_verify` and `hardware_custody:{platform}` are the
   two families this screen genuinely emits about itself, and CC 3.4.5's
   disposition note confirms they are pro-self statements needing no consent
   gate. They were drawn as a level ladder with no CEG binding; today the
   ladder is drawn nowhere on this screen (section 2.2). Binding them, where CSD-052 draws the ladder, would
   let the receipt sheet explain what "Level 4" means in the same vocabulary
   the rest of the app uses.
5. **Localization:** `dropdown_language` picks among the shipped bundles and attests
   nothing about them. `provenance:build_manifest:{target}:locale:{lang_code}`
   (CC 3.1.2) is the family that answers "is the Yorùbá you are reading the
   signed one". **Ask (CIRISVerify / this repo): carry the per-locale manifest
   digest into the build so the picker can show it.**
6. **A switch of the assistant's mode is stored, not in effect.**
   `PUT /v1/system/agent-mode` writes the mode and answers
   `requires_restart: true` every time, and nothing restarts the assistant.
   The screen says so: the line above the buttons names the mode the
   assistant is set to, and the outcome line says that the mode takes effect
   when the assistant restarts (`mode_restart`). Who restarts it is
   section 7's second question.
7. **The door to set up an assistant later asks the assistant.** On a node that
   names `node:forwards-agent-routes` (server 0.7.4 and later, with an assistant)
   the assistant's own state in the node's `GET /v1/system/health`,
   `cognitive_state: SETUP`, says that it still needs setup, and `btn_set_up_agent`
   is drawn (`brainUnconfiguredFrom`, `models/ClientMode.kt:142-146`;
   CIRISClient#605). `GET /v1/setup/status` is about the node itself (CIRISServer
   `src/auth/bootstrap.rs` `setup_status`) and says no once the node is claimed; it
   is asked only where that name is missing, and an app with an assistant on such a
   node is refused before anything is drawn (`NodeTooOldForAppScreen`), as a node
   of the 0.5 line is on every install (CSD-080 §2.4).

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
   *Settled* (kept here so the number still points somewhere): the assistant's
   own `cognitive_state` in the node's `GET /v1/system/health`, since server
   0.7.4 (section 6, number 7).
4. **Is the sign-out confirm ruled?** This screen hands sign-out to the
   shell's, which confirms it. The question is CSD-037's section 7, question 3:
   Eric for the screen, CIRISConstitution for the rule, and whether its gated
   home is CSD-149.
5. **Can the local-communities answer be taken back?** Moved with the question to
   CSD-002 (gap `communities-no-unanswer` there).
6. **Does this card become two?** Its agent half is placed under More › the
   agent and the rest under Me › preferences. CSD-149 section 2.8, still
   open, question 1: the client lead decides, in the PR that re-places it.
