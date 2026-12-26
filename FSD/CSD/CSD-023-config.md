# CSD-023 — Config (what this node is running)

**CSD**: CSD-023 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, "This node"
**Flow**: unwritten — the tags below are the contract the flow will drive

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can read every setting their node is running, and change one.**

CC 3.1.9 makes a node's configuration "an auditable record rather than
inferred from behaviour", and CC 3.4.5 makes `config:{scope}` **self-or-owner**:
"a third-party assertion of what you are running is a rumour." This screen is
where the owner half of that rule is exercised.

## 2. Surface (what)

```yaml csd:surface
surface: config
screen: Config
```

`nav_map` derives `destination_more -> nav_more_device ->
nav_epistemic_config`. Not agent-only (`ShellEntry.MORE_DEVICE`), and that is **correct**: `/v1/config`
is served by the node, so a bare node has real config to
show.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "config:{scope}"
    bind: {scope: transport}
    use: read
    type: string
    example: "net.radio.frequency_hz = 915000000"
    renders: "net.radio.frequency_hz — 915000000. The dotted key, its value, and by whom it changed, with the time when the answer has one."
    tag: "row_config_setting.${item.key}"
  - ceg: x_private:config_updated_by
    use: display-only
    type: string
    example: "wa-owner-4a19c2"
    renders: "Updated by wa-owner-4a19c2 — `updated_by` on the list route, and `updated_at` before it when the answer has one, which this device's never does (ConfigEntry, src/graph_config.rs:258-271). CC 3.4.5 makes the emitter the whole claim, so this row is not decoration."
    tag: "txt_config_changed_by.${item.key}"
  - ceg: x_private:config_is_sensitive
    use: display-only
    type: bool
    example: true
    renders: "******** with a `mobile.config_sensitive` chip in the warning tone, and a Show press (`btn_config_reveal_{key}`) that draws the value until Hide (ConfigItemRow). Masked when `is_sensitive` is true, or, when the answer has no `is_sensitive` (this device's never does: ConfigEntry has no such member, src/graph_config.rs:258-271 at v0.7.5; pending (CIRISServer)), when the key's name says secret (`configMasked`, `ConfigWire.kt`), so `auth.admin_key_ids` is masked by its name. The edit field of a masked value is dots until Show (`btn_config_edit_reveal`, EditConfigDialog)"
    tag: "txt_config_sensitive.${item.key}"
  - ceg: x_private:config_cohort_scope
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "Who can see this setting — 'Just you' for an admission or transport leaf, 'the peers that route to you' for a load leaf. NOT SENT: `GET /v1/config` returns key/value/version/updated_by and no envelope, so the screen cannot tell a self-scoped secret from a federated one. CC 3.4.5.1 note 1 makes this a per-row fact and REQUIRES `admission` and `transport` to be emitted at `self`."
    tag: "proposed:row_config_scope"
    blocked_by: CIRISServer#660
```

**`config_cohort_scope` is the `unconfirmed` that matters.** CC 3.4.5.1
explicitly refuses to pin the family to one scope — scope is per row, and the
leaf's content decides: `admission` (admin key ids) and `transport` (bootstrap
peers) **MUST** be `self`; `load` may go wider. A screen that lets an owner
edit a config key without showing which of those it is cannot warn them.

**`mesh_config:{key}` is not bound here.** What a subscribed trust root asks of
a node (CC 3.1.9.2) has no route on CIRISServer 0.7.8, so no screen reads it.
The plane is CIRISServer's (CIRISServer#346, CIRISServer#365).

```yaml csd:states
populated: {tag: state_config_settings__populated}
empty:     {tag: config_empty, renders: "'No configurations found': an answered list with no setting, or a search or category that matches none of the settings answered (the narrowing is this device's own; §2.1)"}
loading:   {tag: config_loading, renders: "a progress affordance in place of the whole body while the list is read, or a change or a delete is out; no sentence"}
error:     {tag: config_error, renders: "`ReadFailureBlock` ('Couldn't read this'), carried in `ConfigScreenData.readFailure`. An answer that is no draws state_config_settings__refused with its own sentence, and a store the device says it could not read draws state_config_settings__unknown"}
```

### 2.1 The screen as a function of its inputs (CSD/5)

The screen is a function of one read, the person's search, category and the
sections they open, the edit dialog, and the two writes. Every call goes to
the node at `LOCAL_NODE_URL` whatever the app is attached to (`ConfigViewModel`,
`nodeUrl`; §7, the host rule). Line numbers below
are CIRISServer v0.7.5 and CIRISAgent v3.0.13, **read from source**; nothing
here was observed on a node. The node serves the three config routes itself
(`src/config_api.rs:405-422`, merged at `src/compose.rs:1473`), behind two
gates on every method: the node must be owned (`require_owner_bound`,
`:161-186`) and the session must be the owner's (`require_owner`, `:111-140`).
Every refusal of theirs carries a `reason_id` (`err`, `:80-94`).

```yaml csd:inputs
local:
  # The search box and the category chips (ConfigViewModel `_searchQuery`, `_selectedCategory`). They narrow what is
  # drawn of the answer, on this device, and ask nothing: neither is a question to the node, so no answer is dropped
  # when they change. Whether the narrowing leaves a row is text content the model does not keep (CSD5.md §6 item 4);
  # `empty` stands for both. The view model is the app's and outlives the screen, so opening the screen puts both, the
  # open sections and the last change's line back to their start (startPolling).
  query:         {type: text}
  # `all`, or `one` of the three chips drawn (CONFIG_CATEGORIES.take(3)).
  category:      {type: enum, values: [all, one]}
  # A section of the list is open (ConfigViewModel `_expandedSections`): its settings are drawn. One section stands
  # for each (CSD5.md §6 item 3).
  section_open:  {type: bool}
  # The edit dialog is up (ConfigScreen `editingConfig`, a remember), and what is typed in it. The dialog is modal:
  # nothing under it can be pressed. `blank` stands for the text the dialog opened with, which is the setting's value:
  # the model keeps no equality of texts (CSD5.md §6 item 4).
  editing:       {type: bool}
  edit_text:     {type: text, lives_while: editing}
  # What the last change or delete came to, drawn over the list. refused: the node answered no, with its reason id
  # (every config refusal but the delegation gate's 403, which puts `delegation_denied` in `error`,
  # src/auth/gate.rs:251-263). failed: no answer, or one that cannot be read; the list is read again.
  write_result:  {type: enum, values: [none, refused, failed], keyed_on: reason_id}
  # Show was pressed on a masked setting's row (ConfigItemRow `revealed`, remember(item.key)): its
  # value is drawn in clear until Hide. The row leaves the composition when its section closes, and the flag with it;
  # every read of the list drops the rows, so a value that was shown is masked again after it. The row also leaves, and
  # the flag is forgotten, when a search or a chip narrows its section away or a scroll takes it out of the lazy list;
  # the model keeps neither the narrowing
  # (CSD5.md §6 item 4) nor the scroll, so it keeps the flag there: the code masks again sooner, never later.
  value_shown:   {type: bool, lives_while: masked_row}
  # Show was pressed in the edit dialog of a masked setting (EditConfigDialog `revealed`): until then the field is one
  # line of dots (PasswordVisualTransformation).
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
  #     answers with an id: the node says its own store did not read. The first id is a change's as well and its
  #     sentence is about saving, so both are said in the second one's words, "This device couldn't read its settings."
  #   not_served: a 404 with no reason id, from a node that does not mount /v1/config. v0.7.5 mounts it, so this is a
  #     node older than the route: "This isn't available on this device yet."
  # A 401 (config.missing_bearer, config.invalid_session) is the session layer's (SessionRetry, installed on
  # agentHttpClient). A body that cannot be read is `failed`.
  list:
    via: {verb: GET, path: /v1/config}
    of: []
    carries:
      kind: {type: enum, values: [listed, refused, unreadable, not_served], keyed_on: reason_id, served_by: node}
      # The node holds at least one setting. A fresh node may hold none: nothing in list_configs promises a row.
      rows: {type: bool, facet: data}
      # The setting drawn is masked (ConfigViewModel.organizeConfigs -> configMasked, ConfigWire.kt): the row's
      # `is_sensitive` when the answer has one, which the node's never does (ConfigEntry above), so the key's name
      # decides (configKeyLooksSensitive: key, secret, token, auth, private, seed and the like). One setting stands
      # for each; the edit dialog of a setting reads the same flag.
      masked: {type: bool, facet: data}
    where:
      - "list.kind = listed or not list.rows"
      - "list.rows or not list.masked"
writes:
  # PUT /v1/config/{key} {value, reason: "Updated via mobile app"} at the node (ConfigViewModel.updateConfig; the
  # value is sent with the JSON type it was read with, configEdit; text that is not of that type is not sent, and the
  # dialog says which type it takes). src/config_api.rs:310-360 -> graph_config::set_config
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
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ConfigScreen.kt
instances:
  # The node's own settings. While the list is out the whole body is the progress affordance; the app draws it for a
  # change or a delete that is out, too.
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
  # The list under the top bar (search, chips, the settings), drawn whenever the list is not out.
  - {id: body, primitive: CardShell, present: "list != pending", was: config_sections}
  - {id: search, primitive: Field, var: query, present: "list != pending and not editing", was: input_config_search}
  - {id: category, primitive: Choice, var: category, present: "list != pending and not editing", was: [chip_config_category_all, "chip_config_category_${category.id}"]}
  # One section (the key's first dotted word, or adapter.<name>), with its count of settings.
  - {id: section, primitive: ItemRow, of: list, per: section, present: listed_rows, was: "row_config_section.${section.name}"}
  # One setting of an open section: its dotted key, its value, and who changed it ("Updated by {user}": the node sends
  # `updated_by` and no time; an answer with a time reads "Updated: {date} by {user}").
  - {id: setting, primitive: ItemRow, of: list, per: setting, present: setting_rows, was: "row_config_setting.${item.key}"}
  # The value: in clear when the setting is not masked or Show was pressed; else ******** (configValueShown; the
  # `was:` tag is on both, its text is the drawn one). A masked setting also carries the `mobile.config_sensitive` chip.
  - {id: value, primitive: FieldRow, of: list, per: setting, present: "setting_rows and (not list.masked or value_shown)", was: "txt_config_value_$tagKey"}
  - {id: value_masked, primitive: FieldRow, of: list, per: setting, present: "masked_row and not value_shown", was: "txt_config_value_masked.${item.key}"}
  - {id: sensitive, primitive: FieldRow, of: list, per: setting, present: masked_row, was: "txt_config_sensitive.${item.key}"}
  - {id: changed_by, primitive: FieldRow, of: list, per: setting, present: setting_rows, was: "txt_config_changed_by.${item.key}"}
  # The edit dialog: the key, and the value to write. For a masked setting the field is one line of dots until the
  # dialog's Show (`masked_row and not edit_shown`): one field and one tag either way, and its text is never held by the
  # automation surface while the setting is masked, shown or not (SensitiveInputs.mark).
  - {id: edit_value, primitive: Field, var: edit_text, present: editing}
  # What the field is: the setting's value.
  - {id: edit_value_label, primitive: FieldRow, present: editing}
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
  # The delete, confirmed. Its three facts: the key; that this device will treat it as not set, and that this page
  # cannot set it again; that this device signs it and only its owner can see it.
  - id: delete
    primitive: ConfirmSheet
    while: listed_rows
    was: {fact_1: config_delete_fact_1, fact_2: config_delete_fact_2, fact_3: config_delete_fact_3, note: config_delete_note, confirm: btn_config_delete_confirm, cancel: btn_config_delete_cancel}
    confirm:
      - issue: delete
        on_ok:      [{ask: list}]
        on_refused: [{set: {write_result: refused}}]
        on_fail:    [{set: {write_result: failed}}, {ask: list}]
  # What a change or delete came to, over the list: refused, with the sentence for its reason id, or not known.
  - {id: write_refused, primitive: FieldRow, present: "write_result = refused"}
  - {id: write_not_known, primitive: FieldRow, present: "write_result = failed"}
```

```yaml csd:acts
acts:
  # Not a press: the screen asks the list each time it opens (CIRISApp.kt, Screen.Config -> startPolling ->
  # loadConfigs; stopPolling on leaving lets the next opening ask again).
  - {id: entry, present: "list = idle", effect: [{ask: list}]}
  # Off while the list is out, and says why. The app turns it off for a save or a delete that is out, too.
  - {id: refresh, present: "not editing", enabled: "list != pending", reason: mobile.state_loading, slots: [reason], effect: [{set: {write_result: none}}, {ask: list}]}
  - {id: section_toggle, per: section, present: "listed_rows and not editing", effect: [{toggle: section_open}], was: "item_config_section_$section"}
  # Show / Hide on a masked setting's row. It asks nothing.
  - {id: value_reveal, per: setting, present: "masked_row and not editing", effect: [{toggle: value_shown}], was: "btn_config_reveal_$tagKey"}
  - {id: edit_open, per: setting, present: "setting_rows and not editing", effect: [{set: {editing: true, write_result: none}}], was: "btn_config_edit_$tagKey"}
  # Show / Hide in the edit dialog of a masked setting.
  - {id: edit_reveal, present: "editing and masked_row", effect: [{toggle: edit_shown}], was: btn_config_edit_reveal}
  # Off while the text is the value the dialog opened with, and says so. It is off, too, for a text that is not of the
  # setting's type, and then the reason names the type: a whole number, a number, true or false, or a list or group.
  - id: edit_save
    present: editing
    slots: [reason]
    enabled: "edit_text != blank"
    reason: mobile.config_edit_unchanged
    effect: [{open: edit}]
    was: {root: btn_config_dialog_save, reason: btn_config_dialog_save__reason}
  - {id: edit_cancel, present: editing, effect: [{set: {editing: false}}], was: btn_config_dialog_cancel}
  - {id: delete_open, per: setting, present: "setting_rows and not editing", effect: [{set: {write_result: none}}, {open: delete}], was: "btn_config_delete_$tagKey"}
```

**Reading the blocks.** The screen asks the node for its settings each time it
opens. While the list is out the
whole body is one progress affordance; Refresh is off then and says why
("Loading", `mobile.state_loading`). An answer is one of five things, each
its own state: the settings, none, a refusal by its id (not the owner's
session, or a node with no owner), the node saying its own store did not read,
or a bare 404 from a node without the route. The search and the chips narrow
what is drawn and ask nothing. A section opens to its settings; each setting has
Edit and Delete. A setting is masked when its key's name says it is a secret
(this device's answer marks none, so the name decides): its value is drawn as
`********` beside a "Sensitive" chip, and Show draws it until Hide; its edit
field is dots until the dialog's own Show. Show asks nothing. Edit raises a
dialog with the value. Save is off, and says why, until the text is another
value of the setting's type; then it puts a change in front of the person, and
the change is sent only from its confirm. Delete is sent only from its confirm.
Either one, when the node refuses it, leaves a line over the list with the
sentence for the refusal's id; when no answer comes, a line that says it is not
known whether it was made, and the list is read again. The line goes at the next
Edit, Delete or Refresh, and with the visit. Both rows are the node's own
`config:{key}` row at `self`: placed nowhere wider, so neither widens; both are
supersedes, which the gate confirms by the cell's boolean (CSD5.md §4), and CC's
cell would let both take one step (the CC source: `transitions.json`,
`config:{scope}` supersede, `confirm.when: if_widens`, `widens.when:
by_scope_change`; `confirm_is_lookup`). The row has a way back: CC's `undo` cell
for it is a supersede (not `gap`), and a deleted key is set again by setting it,
so nothing on this screen may say a delete cannot be undone. That way back is
the table's, not this screen's: the list holds only keys that are set, and the screen offers no way to set a
key it does not list (the node's `POST /v1/config`, `src/config_api.rs:198-245`,
has no call here; CSD-031 sets its own seven radio keys). So after a delete the
person must know the key and its value to restore it elsewhere, and the sheet
says so, and that this device will treat the setting as not set. Whether this
screen should offer setting an unlisted key, or putting back the value it just
deleted, is open (decides: CIRISClient, the owner of this card).

**Where the code differs.** Each entry below is a reading of the client's
source today, not observed on a node.

```yaml csd:code_gaps
- id: edit-no-sheet
  card: 'Save puts the change in front of the person (sheet_config_edit) and the PUT is sent only from its confirm: the gate reads a supersede by its cell''s boolean (CSD5.md §4). CC''s cell confirms a supersede only when it widens the row''s scope, and a config row stays at self, so when the gate reads by_scope_change this sheet leaves the card and the gap closes with it'
  code: 'the dialog''s Save calls onUpdateConfig at once and closes the dialog'
  issue: 'CIRISClient#734'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ConfigScreen.kt
  open_until: 'sheet_config_edit'
  decides: 'CIRISConstitution (the gate reading by_scope_change, after the cut)'
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| the config list | `GET /v1/config` | **this device** (CIRISServer `src/config_api.rs`) | live. CIRISAgent serves the same path (`routes/config.py`), but every route goes to the node, which answers this one itself and does not pass it on: the screen reads this device's settings whatever is attached, which is what it means (§7, host rule) |
| change one | `PUT /v1/config/{key}` | **this device** | live |
| delete one | `DELETE /v1/config/{key}` | **this device** | live |
| whether a value is secret | `is_sensitive` on each row of `GET /v1/config` | CIRISServer | 0.6: pending (CIRISServer): the node's `ConfigEntry` has no such member (`src/graph_config.rs`). Meanwhile the client masks by the key's name (`configMasked`); a value the AI assistant flags keeps its flag |
| the AI assistant's own settings (no screen) | `GET /v1/agent/config`, `GET` / `PUT /v1/agent/config/{key}` | CIRISAgent | pending (CIRISAgent 3.1): the alias the node passes on. No screen reads them: the AI assistant's settings are reached through their own cards (LLM, adapters, interface). The client's one door is `CIRISApiClient.configPath` (`getConfig`, `listAssistantConfigs`, `updateAssistantConfig`); until the alias is served the AI assistant answers 404 and those calls read and write `/v1/config`, this device's settings, not the AI assistant's |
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

Search for a key that exists (`net.announce_ownership`, on a node its owner announced)
and unfold its section; a search does not unfold it.

```yaml
expect:
  state: populated
  visible: ["row_config_setting.net.announce_ownership"]
```

Search for one that does not → the empty state; clear → the list again.

Edit a value: the row → the dialog → save. Save is off, and says why, until the
text is another value of the setting's type.

```yaml
expect:
  visible: [input_config_edit_value, txt_config_edit_value_label, btn_config_dialog_save, btn_config_dialog_save__reason, btn_config_dialog_cancel]
```

Delete one: the row → the sheet.

```yaml
expect:
  visible: [sheet_config_delete, config_delete_fact_1, config_delete_fact_2, config_delete_fact_3, btn_config_delete_confirm, btn_config_delete_cancel]
```

## 5. QA plan

**Platforms.** All five.

**Observed and read.** Everything in §2.1 (each `where:`, each answer and
each row) is **read from source** at CIRISServer v0.7.5 and CIRISAgent
v3.0.13; none of it was observed on a node.

## 6. Card vs API vs CC — the delta

1. **Placement is right**, and the list's sections and settings carry their
   own tags (`row_config_section`, `row_config_setting`).
2. **The list's error state, its refusals and its writes' outcomes are
   drawn.** A failed list read is `ReadFailureBlock` (`config_error`), a
   refusal is drawn by its id, and a change or delete that was refused, or that
   nobody answered, leaves its line over the list (§2.1). The node's list marks no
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
   first three render (`.take(3)`). They are not CC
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
  coercion, so an edit writes the type the value had (`configEdit`), not a
  string, and text that is not of that type is not sent.
- *Back arrow* goes to This node. Since superseded: the screen has no arrow of its own any more, and the shell's arrow
  leaves.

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
- Error bodies differ (`{detail}` agent, `{error}` + `reason_id` node). On the node, which is all this screen reads, the list, a change and a delete each say a refusal by its id.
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
