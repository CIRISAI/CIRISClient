# CSD-023 — Config (what this node is running, and what a root asks of it)

**CSD**: CSD-023 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, "This node"
**Flow**: unwritten — the tags below are the contract the flow will drive

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can read every setting their node is running, change one, and see
separately what a trust root is asking of it — and the two planes never look
like one list.**

CC 3.1.9 makes a node's configuration "an auditable record rather than
inferred from behaviour", and CC 3.4.5 makes `config:{scope}` **self-or-owner**:
"a third-party assertion of what you are running is a rumour." This screen is
where the owner half of that rule is exercised. The mesh-config plane is the
opposite direction — a subscribed trust root's `mesh_config:{key}` rows
(CC 3.1.9.2, relieve-never-expand, most-restrictive-across-roots) — and the
screen reads it without being able to author it.

## 2. Surface (what)

```yaml csd:surface
surface: config
screen: Config
```

`nav_map` derives `destination_more -> nav_more_device ->
nav_epistemic_config`. Not agent-only (`ShellEntry.MORE_DEVICE`), and that is **correct**: `/v1/config`
is served by the node, so a bare node has real config to
show. `ConfigScreen`'s own header comment already states the two-plane rule.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "config:{scope}"
    bind: {scope: transport}
    use: read
    type: string
    example: "net.radio.frequency_hz = 915000000"
    renders: "net.radio.frequency_hz — 915000000. The dotted key, its value, and when and by whom it changed."
    tag: "row_config_setting.${item.key}"
  - ceg: x_private:config_updated_by
    use: display-only
    type: string
    example: "wa-owner-4a19c2"
    renders: "Changed by you, 3 days ago — `updated_by` / `updated_at` on the list route. CC 3.4.5 makes the emitter the whole claim, so this row is not decoration."
    tag: "txt_config_changed_by.${item.key}"
  - ceg: x_private:config_is_sensitive
    use: display-only
    type: bool
    example: true
    renders: "******** with a `mobile.config_sensitive` chip in the warning tone, and a Show press (`btn_config_reveal_{key}`) that draws the value until Hide (ConfigScreen.kt:479-505, :530-533). Masked when `is_sensitive` is true, or, when the answer has no `is_sensitive` (this device's never does: ConfigEntry has no such member, src/graph_config.rs:258-271 at v0.7.5; pending (CIRISServer)), when the key's name says secret (`configMasked`, `ConfigWire.kt`), so `auth.admin_key_ids` is masked by its name. The edit field of a masked value is dots until Show (`btn_config_edit_reveal`, ConfigScreen.kt:583-601)"
    tag: "txt_config_sensitive.${item.key}"
  - ceg: x_private:config_cohort_scope
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "Who can see this setting — 'Just you' for an admission or transport leaf, 'the peers that route to you' for a load leaf. NOT SENT: `GET /v1/config` returns key/value/updated_at/updated_by and no envelope, so the screen cannot tell a self-scoped secret from a federated one. CC 3.4.5.1 note 1 makes this a per-row fact and REQUIRES `admission` and `transport` to be emitted at `self`."
    tag: "proposed:row_config_scope"
    blocked_by: CIRISServer#660
  - ceg: "mesh_config:{key}"
    bind: {key: baseline.moderation}
    use: display-only
    type: string
    example: "mesh_config:baseline.moderation"
    renders: "What the root asks — one mesh-config row, its value, the root that signed it, and whether it is durable or emergency (chip_mesh_config_durable / chip_mesh_config_emergency; emergency TTL ≤ 72 h per CC 3.1.9.2)"
    tag: item_mesh_config_header
  - ceg: x_private:mesh_config_root
    use: read
    type: string
    example: "wa-root-9f3e11"
    renders: "Asked by — the trust root this row came from; the field the owner types when submitting"
    tag: input_mesh_config_root
  - ceg: x_private:mesh_config_delegation_id
    use: read
    type: string
    example: "del-7c2a"
    renders: "Under which delegation — the delegation a mesh-config write rides"
    tag: input_mesh_config_delegation
```

**`config_cohort_scope` is the `unconfirmed` that matters.** CC 3.4.5.1
explicitly refuses to pin the family to one scope — scope is per row, and the
leaf's content decides: `admission` (admin key ids) and `transport` (bootstrap
peers) **MUST** be `self`; `load` may go wider. A screen that lets an owner
edit a config key without showing which of those it is cannot warn them.

```yaml csd:states
populated: {tag: "proposed:config_sections"}
empty:     {tag: "proposed:config_empty", renders: "ConfigScreen.kt:230-245 — 'No configurations found': an answered list with no setting, or a search or category that matches none of the settings answered (the narrowing is this device's own; §2.1)"}
loading:   {tag: "proposed:config_loading", renders: "ConfigScreen.kt:136-145 — a progress affordance while `configData.sections` is empty; no sentence"}
error:     {tag: "proposed:config_error", renders: "ConfigScreen.kt:219-229 — `ReadFailureBlock` ('Couldn't read this'), carried in `ConfigScreenData.readFailure`, so a failed read no longer lands on the search-miss sentence. Every non-2xx is drawn here too, refusals included (§2.1, gap `list-answers-one-error`)"}
```

### 2.1 The screen as a function of its inputs (CSD/5)

The screen is a function of two reads, the person's search, category and the
sections they open, the edit dialog, and the two writes. Every call goes to
the node at `LOCAL_NODE_URL` whatever the app is attached to (`ConfigViewModel`,
`nodeUrl`; §7, the host rule), and the mesh plane's read goes there too
(`CIRISApiClient.getMeshConfig`, `nodeUrl = LOCAL_NODE_URL`). Line numbers below
are CIRISServer v0.7.5 and CIRISAgent v3.0.13, **read from source**; nothing
here was observed on a node. The node serves the three config routes itself
(`src/config_api.rs:405-422`, merged at `src/compose.rs:1473`), behind two
gates on every method: the node must be owned (`require_owner_bound`,
`:161-186`) and the session must be the owner's (`require_owner`, `:111-140`).
Every refusal of theirs carries a `reason_id` (`err`, `:80-94`).

```yaml csd:inputs
local:
  # The search box and the category chips (ConfigViewModel `_searchQuery`, `_selectedCategory`). They narrow what is
  # drawn of the answer, on this device, and ask nothing (ConfigScreen.kt:211-217): neither is a question to the node,
  # so no answer is dropped when they change. Whether the narrowing leaves a row is text content the model does not
  # keep (CSD5.md §6 item 4); `empty` stands for both. The view model is the app's (CIRISApp.kt:1738), so both outlive
  # the screen; the model opens with them at their start.
  query:         {type: text}
  # `all`, or `one` of the three chips drawn (CONFIG_CATEGORIES.take(3), ConfigScreen.kt:337).
  category:      {type: enum, values: [all, one]}
  # A section of the list is open (ConfigViewModel `_expandedSections`): its settings are drawn. One section stands
  # for each (CSD5.md §6 item 3).
  section_open:  {type: bool}
  # The edit dialog is up (ConfigScreen `editingConfig`, a remember), and what is typed in it. The dialog is modal:
  # nothing under it can be pressed.
  editing:       {type: bool}
  edit_text:     {type: text, lives_while: editing}
  # What the last change or delete came to, drawn under the list. refused: the node answered no, with its reason id
  # (every config refusal but the delegation gate's 403, which puts `delegation_denied` in `error`,
  # src/auth/gate.rs:251-263). failed: no answer, or one that cannot be read; the list is read again.
  write_result:  {type: enum, values: [none, refused, failed], keyed_on: reason_id}
  # The mesh plane's card is open (MeshConfigSection `expanded`, a remember that starts true). The section leaves the
  # composition while the list is read again, and comes back open.
  mesh_open:     {type: bool, init: true, lives_while: "list != pending"}
  # One key of the mesh plane is unfolded (SettingRow `open`, a remember).
  mesh_key_open: {type: bool, lives_while: "mesh_answered and mesh.keys"}
  # Show was pressed on a masked setting's row (ConfigItemRow `revealed`, remember(item.key), ConfigScreen.kt:451): its
  # value is drawn in clear until Hide. The row leaves the composition when its section closes, and the flag with it;
  # a read that does not answer a list (failed, refused, unreadable) drops the rows too. A re-read that answers keeps
  # the row and the flag (gap `reread-keeps-list`). The row also leaves, and the flag is forgotten, when a search or a
  # chip narrows its section away or a scroll takes it out of the lazy list; the model keeps neither the narrowing
  # (CSD5.md §6 item 4) nor the scroll, so it keeps the flag there: the code masks again sooner, never later.
  value_shown:   {type: bool, lives_while: masked_row}
  # Show was pressed in the edit dialog of a masked setting (EditConfigDialog `revealed`, :562): until then the field
  # is one line of dots (PasswordVisualTransformation, :583, :598-601).
  edit_shown:    {type: bool, lives_while: "editing and masked_row"}
reads:
  # GET /v1/config at the node (CIRISApiClient.listConfigs, host = LOCAL_NODE_URL; src/config_api.rs:254-272). This
  # device's settings, with or without an AI assistant: the screen never asks the AI assistant's
  # `/v1/agent/config` (that is listAssistantConfigs, which no screen calls; §3, §7).
  #   listed: 200, a bare map {key: {key, value, version, updated_by, scope, previous_version}} (ConfigEntry,
  #     src/graph_config.rs:258-271), the newest live row per key, a tombstone skipped (list_configs, :1075-1081;
  #     :406-418). No `updated_at`, no
  #     `is_sensitive`, no cohort scope: every config row is placed at `self` (CONFIG_COHORT_SCOPE, :133-153).
  #   refused: 403 {error, reason_id: config.node_unowned} when the node has no owner (:178-184), or
  #     config.not_owner for a session that is not the owner's (:133-136).
  #   unreadable: 503 config.store_unavailable when the node's identity or the session store cannot be read
  #     (:138, :166-172), or 500 config.read_failed when the config plane cannot be listed (:267-270). Both are
  #     answers with an id: the node says its own store did not read.
  #   not_served: a 404 with no reason id, from a node that does not mount /v1/config. v0.7.5 mounts it, so this is a
  #     node older than the route (gap `not-served-words`).
  # A 401 (config.missing_bearer, config.invalid_session) is the session layer's (SessionRetry, installed on
  # agentHttpClient). A body that cannot be read is `failed`.
  list:
    via: {verb: GET, path: /v1/config}
    of: []
    carries:
      kind: {type: enum, values: [listed, refused, unreadable, not_served], keyed_on: reason_id}
      # The node holds at least one setting. A fresh node may hold none: nothing in list_configs promises a row.
      rows: {type: bool, facet: data}
      # The setting drawn is masked (ConfigViewModel.organizeConfigs -> configMasked, ConfigWire.kt): the row's
      # `is_sensitive` when the answer has one, which the node's never does (ConfigEntry above), so the key's name
      # decides (configKeyLooksSensitive: key, secret, token, auth, private, seed and the like). One setting stands
      # for each; the edit dialog of a setting reads the same flag (ConfigScreen.kt:271-272).
      masked: {type: bool, facet: data}
    where:
      - "list.kind = listed or not list.rows"
      - "list.rows or not list.masked"
  # GET /v1/mesh-config at the node (CIRISApiClient.getMeshConfig), asked when the section is drawn
  # (MeshConfigSection.kt:281) and on its Refresh. The route is a 0.5.x node's (CIRISServer#346, #365); 0.6: pending
  # (CIRISServer). v0.7.5 mounts no mesh-config route: src/compose.rs:1440-1449 is a comment, routes.tsv names no
  # such path, and docs/handoff/server-routes-v0.7.5-2026-12-21.txt lists the call as unserved on edition 2.
  #   answered: a 0.5.x node's plane (MeshConfigRead). Its shapes (standing, refusal, settings or none) are the
  #     draft's below, not re-read here at a pinned source.
  #   not_served: edition 2. A bare node answers axum's 404 with an empty body; a node with an AI assistant folded
  #     passes the request to it (src/compose.rs:1612-1625, src/proxy.rs:120-129), and CIRISAgent answers FastAPI's
  #     default 404 {"detail": "Not Found"}: nothing under ciris_engine/logic/adapters/api names a mesh-config path
  #     (its 404s are only logged, app.py:302-316).
  #     `served_by: node@1`: on a 0.6 node the 404 is the right answer, and the screen says so.
  mesh:
    via: {verb: GET, path: /v1/mesh-config}
    of: []
    carries:
      kind: {type: enum, values: [answered, not_served], served_by: node@1}
      # The plane answers with at least one key.
      keys: {type: bool, facet: data}
    where:
      - "mesh.kind = answered or not mesh.keys"
writes:
  # PUT /v1/config/{key} {value, reason: "Updated via mobile app"} at the node (ConfigViewModel.updateConfig; the
  # value is sent with the JSON type it was read with when the text parses as that type, configValueFor; gap
  # `edit-type-not-kept` for text that does not). src/config_api.rs:310-360 -> graph_config::set_config
  # (src/graph_config.rs:1092-1158): one config:{key} row placed at self (ClaimScope::SelfCollective, :1143), signed by
  # the node on the owner's session. A key this screen lists is in force, so the row REPLACES the node's row on that
  # key (`replaces: prior`, :1145; a `supersedes`, :30-40): a supersede. CC's cell (config:{scope} supersede) confirms
  # it only when it widens, by_scope_change, and a config row stays at self; the gate reads a supersede by the cell's
  # boolean (CSD5.md §4, known over-confirmation for this cut), so the card puts a sheet in front (gap
  # `edit-no-sheet`). CSD-031's Apply writes the same row through the same route and is modelled the same way.
  #   ok: 200, the new entry. refused: 403 config.not_owner / config.node_unowned (:80-94) / config.delegated_session
  #   (:102-106), 403 delegation_denied (`config_write` bounded out of a delegate's grant, :155-157,
  #   src/auth/gate.rs:251-263), 400 config.bad_request (:326-335), 409 config.owner_row_in_force (the owner, not the
  #   node, wrote the row in force) or config.key_undecided (two claims stand, none in force) (:50-61,
  #   graph_config.rs:1118-1123). 501 config.set_awaits_persist (:62-69) is a dormant arm: nothing in v0.7.5's src/
  #   raises it. failed: 500 config.write_failed (:70-75; config.prior_unreadable lands here), 503
  #   config.store_unavailable, any other 5xx, or no answer. A 401 is the session layer's, as for `list`.
  edit:
    via: {verb: PUT, path: "/v1/config/{key}"}
    sends: [edit_text]
    row: {family: "config:{scope}", verb: supersede, scope: self}
    entered_at: self
    confirm: true
    observed_by: list
  # DELETE /v1/config/{key} at the node (ConfigViewModel.deleteConfig). src/config_api.rs:364-398 ->
  # graph_config::delete_config (:1160-1177): a tombstone, set_config with a null value, so the same supersede of the
  # node's row at self, and the key reads as absent after it (the list skips a null latest, :406-421). Nothing is
  # removed; putting the key again sets it again, though not from this screen (§2.1, "Reading the blocks").
  # ok: 200 {status: deleted, key}. Refusals and failures as for `edit`.
  delete:
    via: {verb: DELETE, path: "/v1/config/{key}"}
    sends: []
    row: {family: "config:{scope}", verb: supersede, scope: self}
    entered_at: self
    confirm: true
    observed_by: list
defs:
  listed:        "list = ok and list.kind = listed"
  listed_rows:   "list = ok and list.kind = listed and list.rows"
  setting_rows:  "list = ok and list.kind = listed and list.rows and section_open"
  masked_row:    "list = ok and list.kind = listed and list.rows and section_open and list.masked"
  mesh_answered: "mesh = ok and mesh.kind = answered"
  mesh_drawn:    "list != pending and mesh_open"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ConfigScreen.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/MeshConfigSection.kt
instances:
  # The node's own settings. While the list is out the whole body is the progress affordance, mesh plane included
  # (ConfigScreen.kt:136-145).
  - id: settings
    primitive: StateBlock
    of: list
    states:
      idle:             "list = idle"
      loading:          "list = pending"
      error:            "list = failed"
      # Not the owner's session, or a node with no owner (config.not_owner, config.node_unowned).
      refused:          "list = ok and list.kind = refused"
      # The node could not read its own store (config.store_unavailable, config.read_failed).
      unknown:          "list = ok and list.kind = unreadable"
      not_on_this_node: "list = ok and list.kind = not_served"
      empty:            "listed and not list.rows"
      populated:        listed_rows
    was: {loading: config_loading, error: config_error, not_on_this_node: config_not_on_this_node, empty: config_empty, populated: "item_config_section_$section"}
  # The list under the top bar (search, chips, the mesh plane, the self plane), drawn whenever the list is not out.
  - {id: body, primitive: CardShell, present: "list != pending", was: config_sections}
  - {id: search, primitive: Field, var: query, present: "list != pending and not editing", was: input_config_search}
  - {id: category, primitive: Choice, var: category, present: "list != pending and not editing", was: [chip_config_category_all, "chip_config_category_${category.id}"]}
  # One section (the key's first dotted word, or adapter.<name>), with its count of settings.
  - {id: section, primitive: ItemRow, of: list, per: section, present: listed_rows, was: "row_config_section.${section.name}"}
  # One setting of an open section: its dotted key, its value, and who changed it ("Updated: {date} by {user}"; the
  # node sends `updated_by` and no time, gap `changed-at-not-sent`).
  - {id: setting, primitive: ItemRow, of: list, per: setting, present: setting_rows, was: "row_config_setting.${item.key}"}
  # The value: in clear when the setting is not masked or Show was pressed; else ******** (configValueShown,
  # ConfigScreen.kt:441-442, :530-533; the `was:` tag is on both, its text is the drawn one). A masked setting also
  # carries the `mobile.config_sensitive` chip (:479-491).
  - {id: value, primitive: FieldRow, of: list, per: setting, present: "setting_rows and (not list.masked or value_shown)", was: "txt_config_value_$tagKey"}
  - {id: value_masked, primitive: FieldRow, of: list, per: setting, present: "masked_row and not value_shown", was: "txt_config_value_masked.${item.key}"}
  - {id: sensitive, primitive: FieldRow, of: list, per: setting, present: masked_row, was: "txt_config_sensitive.${item.key}"}
  - {id: changed_by, primitive: FieldRow, of: list, per: setting, present: setting_rows, was: "txt_config_changed_by.${item.key}"}
  # The edit dialog: the key, and the value to write. For a masked setting the field is one line of dots until the
  # dialog's Show (`masked_row and not edit_shown`, ConfigScreen.kt:583, :598-601): one field and one tag either way,
  # and its text is never held by the automation surface while the setting is masked, shown or not
  # (SensitiveInputs.mark, :563-566).
  - {id: edit_value, primitive: Field, var: edit_text, present: editing}
  # The change, confirmed (gap `edit-no-sheet`: the Kotlin's Save sends at once).
  - id: edit
    primitive: ConfirmSheet
    while: editing
    shows: [edit_text]
    confirm:
      - issue: edit
        on_ok:      [{set: {editing: false}}, {ask: list}]
        on_refused: [{set: {editing: false, write_result: refused}}]
        on_fail:    [{set: {editing: false, write_result: failed}}, {ask: list}]
  # The delete, confirmed: the key, and what deleting it does (gap `delete-says-no-way-back` for its words).
  - id: delete
    primitive: ConfirmSheet
    while: listed_rows
    was: {confirm: btn_config_confirm_delete, cancel: btn_config_cancel_delete}
    confirm:
      - issue: delete
        on_ok:      [{ask: list}]
        on_refused: [{set: {write_result: refused}}]
        on_fail:    [{set: {write_result: failed}}, {ask: list}]
  # What a change or delete came to (gap `write-outcome-not-drawn`): refused by its reason id, or not known.
  - {id: write_refused, primitive: FieldRow, present: "write_result = refused"}
  - {id: write_not_known, primitive: FieldRow, present: "write_result = failed"}
  # The mesh plane, at the head of the list and walled off from the self plane below it.
  - id: mesh
    primitive: StateBlock
    of: mesh
    present: mesh_drawn
    states:
      idle:             "mesh = idle"
      loading:          "mesh = pending"
      error:            "mesh = failed"
      # A 0.6 node: the plane is not served here (gaps `mesh-asked-ungated`, `mesh-not-served-unsaid`).
      not_on_this_node: "mesh = ok and mesh.kind = not_served"
      populated:        mesh_answered
    was: {populated: "item_mesh_config_key_${setting.key}"}
  # One key the plane answers, its effective value beside its consumption label (MeshConfigSection.kt:495-625);
  # unfolded, its provenance, its roots and their TTLs. The rest of the plane's body is the draft below.
  - {id: mesh_key, primitive: ItemRow, of: mesh, per: key, present: "mesh_drawn and mesh_answered and mesh.keys", was: "row_config_mesh_key.${setting.key}"}
  - {id: mesh_key_provenance, primitive: FieldRow, of: mesh, per: key, present: "mesh_drawn and mesh_answered and mesh.keys and mesh_key_open", was: "txt_config_mesh_key_provenance.${setting.key}"}
  # "Below: this device's own configuration, set by its owner." (surfaces.mesh_config.self_plane_below).
  - {id: self_plane_below, primitive: FieldRow, present: "list != pending"}
```

```yaml csd:acts
acts:
  # Not a press: the screen asks the list each time it opens (CIRISApp.kt, Screen.Config -> startPolling ->
  # loadConfigs; stopPolling on leaving lets the next opening ask again).
  - {id: entry, present: "list = idle", effect: [{ask: list}]}
  # Not a press: the mesh section asks the plane when it is drawn (MeshConfigSection.kt:281, a LaunchedEffect), and it
  # is drawn only once the list is no longer out (ConfigScreen.kt:136-196), so the plane is asked after the list
  # answers, not beside it. The section asks again each time it comes back into the composition; the model asks once,
  # and the plane's own Refresh is the way to ask again.
  - {id: entry_mesh, present: "list != idle and list != pending and mesh = idle", effect: [{ask: mesh}]}
  # Off while the list is out, and says why (gap `refresh-off-no-reason`).
  - {id: refresh, present: "not editing", enabled: "list != pending", reason: mobile.common_loading, effect: [{ask: list}]}
  - {id: section_toggle, per: section, present: "listed_rows and not editing", effect: [{toggle: section_open}], was: "item_config_section_$section"}
  # Show / Hide on a masked setting's row (ConfigScreen.kt:494-505). It asks nothing.
  - {id: value_reveal, per: setting, present: "masked_row and not editing", effect: [{toggle: value_shown}], was: "btn_config_reveal_$tagKey"}
  - {id: edit_open, per: setting, present: "setting_rows and not editing", effect: [{set: {editing: true, write_result: none}}], was: "btn_config_edit_$tagKey"}
  # Show / Hide in the edit dialog of a masked setting (:584-597).
  - {id: edit_reveal, present: "editing and masked_row", effect: [{toggle: edit_shown}], was: btn_config_edit_reveal}
  - {id: edit_save, present: editing, effect: [{open: edit}], was: btn_config_dialog_save}
  - {id: edit_cancel, present: editing, effect: [{set: {editing: false}}], was: btn_config_dialog_cancel}
  - {id: delete_open, per: setting, present: "setting_rows and not editing", effect: [{set: {write_result: none}}, {open: delete}], was: "btn_config_delete_$tagKey"}
  # The mesh plane's header folds and unfolds it; its Refresh asks the plane again.
  - {id: mesh_toggle, present: "list != pending and not editing", effect: [{toggle: mesh_open}], was: item_mesh_config_header}
  - {id: mesh_refresh, present: "list != pending and not editing", enabled: "mesh != pending", reason: mobile.common_loading, effect: [{ask: mesh}], was: btn_mesh_config_refresh}
  - {id: mesh_key_unfold, per: key, present: "mesh_drawn and mesh_answered and mesh.keys and not editing", effect: [{toggle: mesh_key_open}], was: "item_mesh_config_key_${setting.key}"}
```

**Reading the blocks.** The screen asks the node for its settings each time it
opens, and the mesh plane once its section is drawn, after the list has
answered. While the list is out the
whole body is one progress affordance; Refresh is off then and says why
("Loading...", `mobile.common_loading`). An answer is one of five things, each
its own state: the settings, none, a refusal by its id (not the owner's
session, or a node with no owner), the node saying its own store did not read,
or a bare 404 from a node without the route. The search and the chips narrow
what is drawn and ask nothing. A section opens to its settings; each setting has
Edit and Delete. A setting is masked when its key's name says it is a secret
(this device's answer marks none, so the name decides): its value is drawn as
`********` beside a "Sensitive" chip, and Show draws it until Hide; its edit
field is dots until the dialog's own Show. Show asks nothing. Edit raises a dialog with the value; Save puts a change in
front of the person, and the change is sent only from its confirm. Delete is
sent only from its confirm. Either one, when the node refuses it, leaves a line
with the refusal's id; when no answer comes, a line that says it is not known
whether it was made, and the list is read again. Both rows are the node's own
`config:{key}` row at `self`: placed nowhere wider, so neither widens; both are
supersedes, which the gate confirms by the cell's boolean (CSD5.md §4), and CC's
cell would let both take one step (the CC source: `transitions.json`,
`config:{scope}` supersede, `confirm.when: if_widens`, `widens.when:
by_scope_change`; `confirm_is_lookup`). The row has a way back: CC's `undo` cell
for it is a supersede (not `gap`), and a deleted key is set again by setting it,
so nothing on this screen may say a delete cannot be undone (gap
`delete-says-no-way-back`). That way back is the table's, not this screen's:
the list holds only keys that are set, and the screen offers no way to set a
key it does not list (the node's `POST /v1/config`, `src/config_api.rs:198-245`,
has no call here; CSD-031 sets its own seven radio keys). So after a delete the
person must know the key and its value to restore it elsewhere, and the sheet
should say that the setting will read as unset on this device. Whether this
screen should offer setting an unlisted key, or putting back the value it just
deleted, is open (decides: CIRISClient, the owner of this card).

The mesh plane is a 0.5.x node's. On a v0.7.5 node (edition 2) its read is a
bare 404, and the section says the plane is not on this device. On a 0.5.x node
it answers, and each key is drawn with its value and its consumption label; a
press unfolds the key's provenance. What else the answered plane draws, and its
two write paths, are the draft below.

*The back arrow is a draft.* `ConfigScreen` passes `btn_config_back` as
`ScreenTopBar`'s `navigationIcon`, and `ScreenTopBar` drops `navigationIcon`
inside the shell (`ui/shell/ScreenTopBar.kt`, `LocalInsideShell`), which wraps
this screen, so the button is never drawn; the shell's own arrow leaves.
Deleting the button closes gap `back-never-drawn`; then delete this fence too.

```yaml csd5-draft
acts:
  - {id: back, effect: [{leave: true}]}
```

*The mesh plane's body and its writes are a draft* (whose: CIRISServer, which
rebuilds the plane for 0.6; what moves it: the 0.6 routes, read at a pinned
source). The gated read above stops at "answered". What the Kotlin draws of an
answered plane (MeshConfigSection.kt:395-490: the standing and its sentence, the
roots and the unreadable ones, the registry with no values when `settings` is
null, the history, the result of a write) and the two write paths
(`MeshConfigWriteDialog`, :809-989) follow a 0.5.x shape that no v0.7.5 or
v3.0.13 source holds, so their `where:`, rows and branches cannot be cited here.
What is already known from the Kotlin and CC's table, recorded so that it is not
lost: both writes put down a `mesh_config:{key}` row, whose CC cell confirms an
attest when it widens; the row's scope is not read here, so `confirm:` is
provisional. The Kotlin sends either write straight from the dialog, with no
sheet, and the durable write's Submit is enabled before its dry run is taken and
sends values the dry run did not cover when they were edited after it (L7, L11).
The dry run's and the submit's `testableClickable` handlers are empty (`{}`,
MeshConfigSection.kt:954, :968), so a driven press does nothing.

```yaml csd5-draft
reads:
  mesh_history: {via: {verb: GET, path: /v1/mesh-config/history}, of: [], carries: {kind: {type: enum, values: [answered, not_served], served_by: node@1}}}
previews:
  dry_run: {covers: [mesh_key_pick, mesh_value, mesh_root, mesh_delegation, mesh_grounds, mesh_ratifies]}
writes:
  # provisional: the row's scope is not read at a pinned source. `federation` is ConfigScreen.kt:57's word for the
  # plane ("the federation-scoped mesh-config plane"), not a route's; the sheet in front of each is the card's, and
  # the Kotlin has none.
  durable: {via: {verb: POST, path: /v1/mesh-config/durable}, sends: [mesh_key_pick, mesh_value, mesh_root, mesh_delegation, mesh_grounds, mesh_ratifies], previewed_by: dry_run, row: {family: "mesh_config:{key}", verb: attest, scope: federation}, confirm: true}
  relief:  {via: {verb: POST, path: /v1/mesh-config/relief}, sends: [mesh_key_pick, mesh_value, mesh_root, mesh_delegation, mesh_grounds, mesh_ttl], row: {family: "mesh_config:{key}", verb: attest, scope: federation}, confirm: true}
instances:
  - {id: key_picker, primitive: Choice}
  - {id: value, primitive: Field}
  - {id: root, primitive: Field}
  - {id: delegation, primitive: Field}
  - {id: grounds, primitive: Field}
  - {id: ratifies, primitive: Field}
  - {id: ttl, primitive: Field}
  - {id: durable, primitive: Choice}
  - {id: emergency, primitive: Choice}
acts:
  - {id: write, effect: [{set: {mesh_writing: true}}]}
  - {id: write_cancel, effect: [{set: {mesh_writing: false}}]}
  - {id: dry_run, effect: [{call: dry_run}]}
  - {id: submit, effect: [{open: durable_sheet}]}
  - {id: clear_result, effect: [{set: {mesh_result: none}}]}
  - {id: history, effect: [{ask: mesh_history}]}
```

**Where the code differs.** Each entry below is a reading of the client's
source today, not observed on a node.

```yaml csd:code_gaps
- id: back-never-drawn
  card: 'the screen draws no back of its own: inside the shell the shell''s arrow leaves'
  code: 'ConfigScreen passes btn_config_back as ScreenTopBar''s navigationIcon, which ScreenTopBar drops inside the shell (ui/shell/ScreenTopBar.kt, LocalInsideShell), and the shell wraps the screen, so the tag is in the Kotlin and never drawn'
  issue: 'CIRISClient#734'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ConfigScreen.kt
  open_while: 'testableClickable\("btn_config_back"\)'
- id: list-answers-one-error
  card: 'each answer that is not a list is its own state: a refusal by its reason id (refused: config.not_owner, config.node_unowned), the node''s own store not read (unknown: config.store_unavailable, config.read_failed); only a reply that cannot be read is error'
  code: 'listConfigs sends through configList, which throws "API error: HTTP <status>" for every non-2xx without reading the body, so ReadFailure.of makes each one but a 404 Failed (a 404 is NotOnThisNode by the status in the message, whatever its body) and the screen draws "Couldn''t read this" for a refusal as for no answer'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'private suspend fun configList\([\s\S]{0,500}if \(!response\.status\.isSuccess\(\)\) \{\s*\n[^\n]*\n\s*throw RuntimeException\("API error: HTTP \$\{response\.status\.value\}"\)'
- id: not-served-words
  card: 'a bare 404 on the list (the read `list` carries kind = not_served: a node without the route) is drawn as not on this device, in words that say this device does not have the setting list yet'
  code: 'ConfigScreen passes no notOnThisNode to ReadFailureBlock, so the default mobile.state_not_on_this_node is drawn: it says the screen belongs to an AI assistant and this device runs without one, which is false of the node''s own config'
  issue: 'CIRISClient#711'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ConfigScreen.kt
  open_while: 'tagPrefix = "config",\s*\n\s*\)'
- id: reread-keeps-list
  card: 'a read in flight draws loading and nothing of the previous answer (L3)'
  code: 'the progress affordance is drawn only while sections is empty, so Refresh, a write''s re-read and every opening after the first keep the previous list drawn, with no loading, until the answer; a masked value Show revealed stays revealed through the re-read (ConfigItemRow''s remember(item.key) stays with the row)'
  issue: 'CIRISClient#711'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ConfigScreen.kt
  open_while: 'if \(isLoading && configData\.sections\.isEmpty\(\)\)'
- id: refresh-off-no-reason
  card: 'Refresh is off while the list is out, and says why (mobile.common_loading, L5)'
  code: 'the IconButton is disabled on isLoading, which a write also sets, and draws no reason; testableClickable is not passed enabled, so a driven press refreshes while it is off'
  issue: 'CIRISClient#700'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ConfigScreen.kt
  open_while: 'enabled = !isLoading,\s*\n\s*modifier = Modifier\.testableClickable\("btn_config_refresh"\)'
- id: edit-no-sheet
  card: 'Save puts the change in front of the person (sheet_config_edit) and the PUT is sent only from its confirm: the gate reads a supersede by its cell''s boolean (CSD5.md §4). CC''s cell confirms a supersede only when it widens the row''s scope, and a config row stays at self, so when the gate reads by_scope_change this sheet leaves the card and the gap closes with it'
  code: 'the dialog''s Save calls onUpdateConfig at once and closes the dialog'
  issue: 'CIRISClient#734'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ConfigScreen.kt
  open_until: 'sheet_config_edit'
  decides: 'CIRISConstitution (the gate reading by_scope_change, after the cut)'
- id: save-off-no-reason
  card: 'a Save that is off says why (L5); the model keeps no equality of texts (CSD5.md §6 item 4), so it holds Save on'
  code: 'Save is disabled while the text equals the value the dialog opened with, draws no reason, and en.json has no key that says the value is unchanged'
  issue: 'CIRISClient#711'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ConfigScreen.kt
  open_while: 'enabled = editedValue != currentValue'
- id: edit-field-label
  card: 'the edit field is labelled as the setting''s value'
  code: 'the field is labelled with mobile.tickets_notes_hint, "Optional - additional context", a support ticket''s note label'
  issue: 'CIRISClient#711'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ConfigScreen.kt
  open_while: 'label = \{ Text\(localizedString\("mobile\.tickets_notes_hint"\)\) \}'
- id: write-outcome-not-drawn
  card: 'a change or a delete the node refuses leaves a line with its reason id (write_refused); one with no answer leaves a line that says it is not known whether it was made (write_not_known), and the list is read again'
  code: 'updateConfig and deleteConfig throw "API error: HTTP <status>" without reading the reason id; the view model puts an English sentence in _error, which CIRISApp only logs, and reads the list again only on success. A refused or failed write draws nothing: the dialog has closed and the old value stays. A list or object edited into text that is not its JSON is refused on this device (configValueFor) the same silent way'
  issue: 'CIRISClient#711'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ConfigViewModel.kt
  open_while: '_error\.value = "Failed to update configuration: \$\{e\.message\}"'
- id: edit-type-not-kept
  card: 'an edit is written with the JSON type the value was read with; text that is not of that type is not sent, and the screen says so'
  code: 'configValueFor sends text that does not parse as the number or boolean a key was read as as a JSON string (the fall-through return), so a typo in a number or boolean setting changes the key''s type on the node, where the reader of that key (snap.i64(), snap.bool(), no coercion, src/graph_config.rs:385-397 at v0.7.5) no longer finds its value'
  issue: 'CIRISClient#711'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/ConfigWire.kt
  open_while: 'toDoubleOrNull\(\)\?\.let \{ return JsonPrimitive\(it\) \}\s*\n\s*\}\s*\n\s*return JsonPrimitive\(text\)'
- id: delete-says-no-way-back
  card: 'the delete sheet says what deleting does (the setting will read as unset on this device) and never that it cannot be undone: CC''s undo cell for the row is a supersede, not gap, the node keeps the history (a tombstone, src/graph_config.rs:1160-1176), and setting the key again sets it, though not from this screen (§2.1)'
  code: 'the sheet draws mobile.config_delete_confirm, which ends "This cannot be undone."'
  issue: 'CIRISClient#711'
  where: client/androidApp/src/main/assets/localization/en.json
  open_while: '"config_delete_confirm": "[^\n]*This cannot be undone'
- id: changed-at-not-sent
  card: 'when a setting changed is drawn only when the node sent it; the node sends updated_by and no time (ConfigEntry, src/graph_config.rs:258-271)'
  code: 'organizeConfigs fills a missing updated_at with the English word "Unknown", and the row reads "Updated: Unknown by <id>"'
  issue: 'CIRISClient#711'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ConfigViewModel.kt
  open_while: 'updatedAt = config\.updatedAt \?: "Unknown"'
- id: english-in-code
  card: 'every word drawn is in the person''s language'
  code: 'a section''s count is the English "<n> items", and the category chips and badges are the English labels of CONFIG_CATEGORIES (Adapters, Services, Security, ...)'
  issue: 'CIRISClient#711'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ConfigScreen.kt
  open_while: 'text = "\$\{section\.items\.size\} items"'
- id: mesh-asked-ungated
  card: 'the mesh plane is asked of a 0.5.x node; a node that reports "edition": 2 has no mesh-config route, and the section says the plane is not on this device'
  code: 'MeshConfigViewModel asks GET /v1/mesh-config of every node, edition 2 included (docs/handoff/server-routes-v0.7.5-2026-12-21.txt lists the call as unserved)'
  issue: 'CIRISClient#711'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/MeshConfigViewModel.kt
  open_while: '_read\.value = apiClient\.getMeshConfig\(\)'
  blocked_on: 'CIRISServer (the 0.6 mesh-config routes: 0.6 pending)'
- id: mesh-not-served-unsaid
  card: 'a 404 on the mesh plane (mesh.kind = not_served) draws not on this device'
  code: 'decodeSurfaceBody decodes the body whatever the status: a bare node''s empty 404 body becomes an exception whose text is drawn raw, and an AI assistant''s forwarded 404 {"detail": "Not Found"} decodes as a MeshConfigRead with every default, so the plane is drawn as an unknown-values plane with an empty standing, and Write and History are offered'
  issue: 'CIRISClient#711'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'return try \{\s*\n\s*jsonConfig\.decodeFromString\(serializer, raw\)'
- id: mesh-error-raw
  card: 'a failed read of the mesh plane draws the read-failed words (error)'
  code: 'the section draws the exception''s message in the error colour, as English or as a status line'
  issue: 'CIRISClient#711'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/MeshConfigSection.kt
  open_while: 'error\?\.let \{\s*\n\s*Text\(\s*\n\s*text = it,'
- id: mesh-reread-keeps-plane
  card: 'a read of the mesh plane in flight draws loading and nothing of the previous answer (L3)'
  code: 'the progress affordance is drawn only while no plane is held; a re-read keeps the previous plane, and a failed re-read keeps it drawn under the error text'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/MeshConfigSection.kt
  open_while: 'if \(loading && read == null\)'
- id: mesh-refresh-off-no-reason
  card: 'the mesh plane''s Refresh is off while its read is out, and says why (mobile.common_loading, L5)'
  code: 'the IconButton is disabled on loading and draws no reason; testableClickable is not passed enabled'
  issue: 'CIRISClient#700'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/MeshConfigSection.kt
  open_while: 'enabled = !loading,\s*\n\s*modifier = Modifier\.testableClickable\("btn_mesh_config_refresh"\)'
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| the config list | `GET /v1/config` | **this device** (CIRISServer `src/config_api.rs`) | live. CIRISAgent serves the same path (`routes/config.py`), but every route goes to the node, which answers this one itself and does not pass it on: the screen reads this device's settings whatever is attached, which is what it means (§7, host rule) |
| change one | `PUT /v1/config/{key}` | **this device** | live |
| delete one | `DELETE /v1/config/{key}` | **this device** | live |
| whether a value is secret | `is_sensitive` on each row of `GET /v1/config` | CIRISServer | 0.6: pending (CIRISServer): the node's `ConfigEntry` has no such member (`src/graph_config.rs`). Meanwhile the client masks by the key's name (`configMasked`); a value the AI assistant flags keeps its flag |
| the AI assistant's own settings (no screen) | `GET /v1/agent/config`, `GET` / `PUT /v1/agent/config/{key}` | CIRISAgent | pending (CIRISAgent 3.1): the alias the node passes on. No screen reads them: the AI assistant's settings are reached through their own cards (LLM, adapters, interface). The client's one door is `CIRISApiClient.configPath` (`getConfig`, `listAssistantConfigs`, `updateAssistantConfig`); until the alias is served the AI assistant answers 404 and those calls read and write `/v1/config`, this device's settings, not the AI assistant's |
| the mesh plane | `GET /v1/mesh-config` | CIRISServer | 0.5.x live. 0.6: pending (CIRISServer): 0.7.5 mounts no `/v1/mesh-config` (only a comment, `src/compose.rs:1440-1449`), and CIRISAgent 3.0.13 serves none, so a with-AI node 404s too |
| its history | `GET /v1/mesh-config/history` | CIRISServer | 0.5.x live. 0.6: pending (CIRISServer) |
| durable form | `/v1/mesh-config/durable` | CIRISServer | 0.5.x live. 0.6: pending (CIRISServer) |
| relief form | `/v1/mesh-config/relief` | CIRISServer | 0.5.x live. 0.6: pending (CIRISServer) |
| a row's `cohort_scope` | `GET /v1/config` — **not sent per row** | CIRISServer | v0.7.5 places every config row at `self` by rule (`src/graph_config.rs:133-153`), so the scope is known and not drawn; a per-row envelope is still the ask (CIRISServer#660) and still blocks `row_config_scope` |

Both hosts serve `/v1/config`, but since 0.6.16 the app sends every route to
the node, so this screen's contract is this device's alone.

## 4. Flow (how)

Open More › this device › Config.

```yaml
expect:
  state: populated
  count: {of: "row_config_*", min: 1}
  visible: [input_config_search, btn_config_refresh]
```

Search for a key that exists.

```yaml
expect:
  state: populated
  visible: [row_config_net_radio_frequency_hz]
```

Search for one that does not → the empty state; clear → the list again.

Edit a value: the row → the dialog → save.

```yaml
expect:
  visible: [input_config_edit_value, btn_config_dialog_save, btn_config_dialog_cancel]
```

The mesh plane.

```yaml
expect:
  visible: [btn_mesh_config_refresh, btn_mesh_config_history]
```

Submit a mesh-config row with a dry run first.

```yaml
expect:
  visible: [btn_mesh_config_dry_run, btn_mesh_config_write, btn_mesh_config_write_cancel]
```

## 5. QA plan

**Platforms.** All five.

**Observed and read.** Everything in §2.1 (each `where:`, each answer and
each row) is **read from source** at CIRISServer v0.7.5 and CIRISAgent
v3.0.13; none of it was observed on a node.

**Not tested here.** A real trust-root signature: the mesh plane is driven
against a node with one seeded root, and the "most-restrictive-across-roots"
fold (CC 3.1.9.2) needs two, which the gate does not stand up.

## 6. Card vs API vs CC — the delta

1. **Placement is right and the two-plane split is already documented in
   code** (`ConfigScreen.kt:52`–`60`). The mesh plane has genuinely good tags
   (twenty of them, including the dry-run and the confirm). The self plane had
   five and no row tag; its sections and settings now carry their own
   (`row_config_section`, `row_config_setting`).
2. **The self plane's error state is drawn; its refusals and its writes'
   outcomes are not.** A failed list read is now `ReadFailureBlock`
   (`config_error`), no longer the search-miss sentence. But every non-2xx is
   drawn as that same failure, a refusal by its id included
   (`list-answers-one-error`), and a refused or failed change or delete draws
   nothing at all (`write-outcome-not-drawn`, §2.1). The node's list marks no
   value sensitive (v0.7.5 `ConfigEntry` has no `is_sensitive`), so the screen
   masks by the key's name (`configMasked`; `auth.admin_key_ids` is masked by
   it) and draws Show beside a masked value. **Ask (CIRISServer):** whether to
   mark the keys whose values the screen should mask; the name stays the
   fallback for an answer with no mark.
3. **CC conflict — the one substantive one.** This screen lets an owner change
   a `config:{scope}` value without showing that row's `cohort_scope`. CC
   3.4.5.1 makes that scope the difference between "your admin key ids stay on
   this device" and "your admin key ids are on the federation". **Ask
   (CIRISServer): return each config row's envelope — at minimum
   `cohort_scope` and the scope leaf the key belongs to — on `GET /v1/config`.**
   The client can then render "Just you" / "peers that route to you" per row
   and refuse to widen one. **v0.7.5 answers half of this by rule:** every
   config row is authored at `cohort_scope: self` (`CONFIG_COHORT_SCOPE`,
   `src/graph_config.rs:133-153`; `set_config` places it at `SelfCollective`,
   `:1143`), so no row this screen writes widens, which is why §2.1's writes
   are placed at `self`. The list still carries no per-row envelope, so the
   screen draws no scope line; CIRISServer#660 stays the ask.
4. **The categories are cosmetic.** `CONFIG_CATEGORIES` is a client-side
   list of seven labels (`adapters`, `services`, `security`, `database`,
   `limits`, `workflow`, `telemetry`) matched by key prefix, and only the
   first three render (`ConfigScreen.kt:337`, `.take(3)`). They are not CC
   `{scope}` values. Either map them onto the CC canonical scopes
   (`admission`, `replication`, `moderation`, `transport`, `load`) or stop
   calling them categories — a second vocabulary for the same thing is the
   drift this repo measures.
5. **Whose setting is it?** The NODE's, attested by the owner. That is exactly
   what CC 3.4.5 says, and it is the right reading of the card.

## 7. Review — runtime group

Card checked against CIRISAgent `main` and CIRISServer `main`. Tests: `client/shared/src/desktopTest/.../viewmodels/RuntimeGroupReviewTest.kt`.

**Duplicate pair (Config ↔ Transport CSD-031): two doors onto one store, kept.**
Both write `PUT /v1/config/{key}`. Config is the generic key/value editor of the
node's config (host rule, below). Transport is a TYPED form over exactly seven
node keys (`net.radio.*`, read by the node's reconciler,
`config_reconcile.rs:217-224`) and always writes them AT THE NODE
(`LOCAL_NODE_URL`). On a bare node the two write the same store; Transport is
the form that knows the types and the ranges, Config the escape hatch. Folding
Transport into Config would lose the typing.

**Closed**
- *The node's shape.* CIRISServer answers `GET /v1/config` with a bare
  `{key: ConfigEntry}` map and `PUT` with a bare entry (`config_api.rs:210,297`),
  not the agent's `{data: …}` envelope. `parseConfigListBody` /
  `parseConfigItemBody` (`api/ConfigWire.kt`) read both, so the list loads on a
  node and a successful PUT is reported as one.
- *Values keep their type.* The node reads `snap.bool()` / `snap.i64()` without
  coercion, so an edit writes the type the value had (`configValueFor`), not a
  string.
- *Back arrow* goes to This node. Since superseded: inside the destinations shell the screen's own arrow is never drawn and the shell's arrow leaves (§2.1, gap `back-never-drawn`).

**Still open**
- No cohort envelope on `GET /v1/config`, and one PUT per key:
  `blocked_by: CIRISServer#660`.
- No `is_sensitive` on this device's rows: pending (CIRISServer). The screen
  masks a value whose key's name says secret (key, secret, token, password,
  credential, auth, private, seed and the like; generous on purpose) and draws
  Show beside it, so the owner reads it on purpose. `ConfigMaskingTest`.
- **The AI assistant's raw settings have no screen**, and this card does not
  add one. They are reached through their own cards (LLM, adapters,
  interface). Every route goes to the node since 0.6.16, and the node answers
  `/v1/config` itself, so a call that means the AI assistant's settings goes
  through `CIRISApiClient.configPath` with `ConfigScope.ASSISTANT`:
  `/v1/agent/config` (pending (CIRISAgent 3.1)), and this device's
  `/v1/config` when the AI assistant answers 404 there (remembered until the
  mode or the address changes) or there is none. `ConfigSourceTest`.
- Error bodies differ (`{detail}` agent, `{error}` + `reason_id` node). On the node, which is all this screen reads, the list draws every refusal as a failed read and the writes draw none (§2.1 gaps `list-answers-one-error`, `write-outcome-not-drawn`).
- **Host rule: This node › Config always edits THE NODE's
  config**, at the node URL, whatever the app is attached to. The agent's
  `GraphConfigService` is a separate store: `ConfigNode`s in the agent's own
  SQLite graph (`config_service/service.py`, `graph.search("type:config")`),
  not CEG attestations, and the agent's `/v1/config` does not forward to the
  node (`routes/config.py`). The node's store is Config-as-CEG
  (`graph_config.rs`: signed `config:{key}:v1` rows at `cohort_scope: self`)
  and only "mirrors" the agent's model in shape. So the agent's config is NOT a
  subset of the node's; the fold is CIRISAgent#840 (CEG-native agent). The
  agent's raw config has no card: its consumers (LLM, adapters, interface) have
  their own cards under This agent. `ConfigViewModel`
  takes `nodeUrl` and `RuntimeGroupReviewTest.config_reads_writes_and_deletes_at_the_node_never_the_agent`
  pins it.

**Stage:** building → building.
