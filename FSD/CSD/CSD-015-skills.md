# CSD-015 — Skills (importing someone else's code into your agent)

**CSD**: CSD-015 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, wave 1
**Flow**: unwritten — the tags below are the contract the flow will drive

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**Before a person gives their agent a skill somebody else wrote, they see what
it will be able to do, who scanned it, and what the scan found — and a scan
that did not answer is never read as a pass.** This is the only surface in the
client where third-party executable content crosses into the agent, so it is
the one place where the CC 3.1.2 provenance ladder has to be visible rather than
assumed. CC 3.4.5 puts `provenance:skill_import:{source}` in the
artifact-integrity class and states the reason it is not consent-gated: *a
forger never consents to verification.*

The falsifiable claim: **a green "SAFE TO IMPORT" banner means a verifier said
so.** It fails on the attester half. The scan is run by the importing
agent itself (`_build_preview`, `routes/system/skill_import.py:386-432`, which
runs `SkillSecurityScanner`), not by CIRISVerify, which CC 3.1.2 names as the owner
of the family — so the verdict is a self-report about a third party's code, with
no attester shown and no signature to check (CIRISAgent#1203).

Both sides of the wire fail closed. The agent's `SecurityReportResponse`
defaults `safe_to_import` to `False` (`skill_import.py:72`), and the client matches: the
model default is `false` (`models/SkillImport.kt`), the wire parse reads an
absent field as `false` (`api/SkillImportWire.kt`), and a preview that carries
no report at all is drawn as an error with Import blocked — a scan nobody ran
is not a clear scan (`SkillPreviewData.importAllowed()`; `SkillImportWireTest`
pins all three).

## 2. Surface (what)

```yaml csd:surface
surface: skills
screen: SkillStudio
```

`nav_map` derives `destination_more -> nav_more_agent -> nav_epistemic_skills`
(More, This AI assistant, Skills) under the destinations shell every person's
app draws (CSD-149; `ShellEntry.MORE_AGENT`, `ShellDestination.kt`).
The card is offered only where an AI assistant is attached: an entry draws its
agent-only cards only then (`ShellEntry.cards(hasAgent)`), and every card of
`MORE_AGENT` is agent-only. That is correct: there is nothing to import a skill
into on a device without an AI assistant.

**One card, two doors.** Importing a skill is one act — a skill crossing into
the agent — with two ways of arriving at the SKILL.md: write it here (the
Studio: `validate`, then `import`) or paste one somebody else wrote (the paste
door: `preview`, then `import`). Both end in
`POST /v1/system/adapters/import-skill`. `Screen.SkillStudio` hosts both: the
paste door is its dialog (`SkillImportDialog`, `SkillImportViewModel`), and the
screen also lists what the agent already carries (`SkillsHeldSection`) and lets
the person remove a skill behind a ConfirmSheet. `screenToSurface` maps the one
screen to `NavSurface.Skills`; the Adapters card's "Import skill" affordance
opens the paste door on the Skills screen.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: provenance:skill_import:{source}
    bind: {source: clipboard}
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "WHERE IT CAME FROM AND WHO VOUCHED — the draft carries a sourceUrl string; no attestation, no attesting key, no signature"
    tag: "proposed:skill_provenance"
    blocked_by: CIRISAgent#1203
  - ceg: x_private:security_safe_to_import
    use: display-only
    type: bool
    example: false
    renders: "SAFE TO IMPORT on green, or ISSUES FOUND on the error tone; absent means false. On the paste door the verdict carries `skill_security_verdict` (`safe` / `blocked`) and a preview with no report renders `skill_scan_missing` as an error"
    tag: skill_security_verdict
  - ceg: x_private:security_critical_count
    use: display-only
    type: int
    example: 0
    renders: "the Critical counter in the security report"
    tag: "proposed:skill_security_critical"
  - ceg: x_private:security_findings
    use: display-only
    type: "list[string]"
    example: ["shell invocation in tool `deploy`"]
    renders: "one row per finding, under the counters; on the paste door each is `skill_security_finding_{i}`"
    tag: skill_security_finding_0
  - ceg: x_private:skill_name
    use: emit
    type: string
    example: "weather-lookup"
    renders: "the metadata card's first field, and the name the imported module takes"
    tag: "proposed:skill_name"
  - ceg: x_private:skill_tools
    use: emit
    type: "list[string]"
    example: ["get_forecast", "get_alerts"]
    renders: "WHAT IT WILL BE ABLE TO DO — one card per tool the skill defines; `fab_add_tool` adds another"
    tag: fab_add_tool
  - ceg: x_private:skill_required_binaries
    use: display-only
    type: "list[string]"
    example: ["curl"]
    renders: "programs on the host this skill expects to run"
    tag: "proposed:skill_required_binaries"
  - ceg: x_private:tools_created
    use: display-only
    type: "list[string]"
    example: ["get_forecast", "get_alerts"]
    renders: "the success panel: what the agent gained, named"
    tag: btn_import_done
  - ceg: x_private:imported_skills
    use: display-only
    type: "list[string]"
    example: ["imported_weather_lookup"]
    renders: "SKILLS THIS AGENT CARRIES — one `item_imported_skill_{module}` row per skill from `GET /imported-skills`, each with `btn_delete_skill_{module}`"
    tag: card_skills_held
```

**The security-report strings on the Studio path are hardcoded English.**
"Skill Studio", "Preview", "Security Report", "SAFE TO IMPORT" /
"ISSUES FOUND" and "Import" / "Blocked" (`SkillStudioScreen.kt`) are literals,
not `localizedString` keys. The paste door is localized (`mobile.skill_*`), as
are the held list, the scan-missing state and removal (`mobile.skill_held_*`,
`skill_scan_missing*`, `skill_import_blocked`, `skill_remove_*`,
`skill_paste_door`). The Studio literals are a client ask (gap
`studio-words-in-english`).

```yaml csd:states
populated: {tag: state_skills_held_list, renders: "one row per skill the AI assistant carries (item_imported_skill_{module}), each with its remove button, above the editor. The block's own tag says it by its value, `populated`"}
empty:     {tag: skills_held_empty, renders: "This AI assistant has no imported skills. (mobile.skill_held_empty): drawn only after a list read that succeeded and listed no skill. The editor and the paste door are still offered"}
loading:   {tag: skills_held_loading, renders: "the held list's spinner, in place of the rows (SkillsHeld.kt:57). The view model starts in this state, so it is drawn before the list is asked as well"}
error:     {tag: skills_held_error, renders: "Couldn't read this and its second line (mobile.state_read_failed, mobile.state_read_failed_body), from ReadFailureBlock (SkillsHeld.kt:59): no answer, or a status with no reason id, never the empty sentence. Under them, in muted type, the exception's English message, such as Failed to list imported skills: 503 Service Unavailable. The second line says to refresh, and this screen has no refresh"}
not_on_this_node: {tag: skills_held_not_on_this_node, renders: "This isn't available here. It belongs to an AI assistant, and this device runs without one. (mobile.state_not_on_this_node): a 404 from a host with no such route"}
refused:   {tag: "proposed:state_skills_held_list__refused", renders: "the AI assistant is stopped by its owner: a 423 whose detail.kind says so, drawn with notice.stop.text. Not built: drawn today as the error block (gap held-list-state-not-said)"}
```

The held list's built states are on distinct tags, and its error is never
drawn as its empty sentence. The Studio's check has its own Loading and Error
(`skill_loading`, `skill_error`); the import in flight (`Importing`) carries no
tag. §2.1 has every state of the three reads.

**Removal is behind a ConfirmSheet** (`sheet_skill_remove`, facts
`skill_remove_fact_1..3`, `btn_skill_remove_confirm` / `_cancel`): which skill,
what changes (its tools leave the agent and the adapter directory is deleted),
and who acts (the signed-in admin — the route is ADMIN-gated, and the agent
records no signature for a removal). Removal cannot be undone from this screen:
the list never carried the SKILL.md, so the only way back is to paste the text
again from wherever it came from, with a fresh scan.

### 2.1 The screen as a function of its inputs (CSD/5)

The three blocks below describe the screen: the held list and its removal, the
paste door with its scan and its import, and the Studio with its editor, its
dialogs, its preview, the AI assistant's check of the draft and its import.
`packaging/check_csd5.py` walks every state they allow and checks the registry's
laws in each (`FSD/CSD5.md`). Three of the editor's Saves, and the rows they put
on the draft, are in a fourth fence the gate does not check, because the
sentences they need do not exist yet ("The three Saves are a draft", after the
blocks).

Everything here is read from source: this repo's Kotlin, CIRISAgent v3.0.13
(`v3.0.13-stable`, `bd6021b`) and CIRISServer v0.7.5 (`d8beb4f`). Nothing in
this section was observed on a node.

**How an answer is classified.** The client sends all five routes to the node
(`NodeRoutes.baseFor`, `CIRISApiClient.kt:279`), each through `agentHttpClient`
(`CIRISApiClient.kt:266-271`). CIRISServer serves none of them itself: it has no
`/v1/system/adapters` route, and `/v1/system` is not one of the prefixes it
keeps for the agent (`src/brain_fold.rs:22-37`), so each request reaches the
agent through the fallback that passes every request the node does not serve to
the agent it is folded with (`src/compose.rs:1612-1627`). With no agent folded
in, that fallback is not installed (`:1626`) and the node answers its own 404.

| the answer | in the model | the screen draws |
|---|---|---|
| 200 | `listed`, `previewed`, `checked`; a write is done, and an import is `loaded` or `not_loaded` by its `auto_loaded` | the list (`empty` when it lists no skill), the review, the report, the outcome |
| 423 `{detail: {kind, message, since}}`: the owner's stop stands. Every `/v1` route off the allowlist answers a signed-in caller this way (`middleware/held_allowlist.py:52-81`), and no `/v1/system/adapters` route is on it (`:31-35`) | a read is `refused`, keyed on `kind`; a write is `declined` | the refused state, with the sentence that says the AI assistant is stopped (`notice.stop.text`) |
| 404 from a host with no such route: the node's own when no agent is folded in, or an agent that does not mount the routes (FastAPI's `{"detail": "Not Found"}`) | `not_here` | `not_on_this_node` |
| a status with a sentence and no id: 400 `detail=str(e)` for text the agent cannot parse (`skill_import.py:496`, `:648`), 400 `{message, findings}` for a scan that did not clear the skill (`:658-669`), 404 `Imported skill '…' not found` (`:787`), 403 `Insufficient permissions. Requires ADMIN role or higher.` (`dependencies/auth.py:791-810`), the framework's 422 | a read is `failed`; a write is `declined` | `error` for a read; the declined line for a write |
| a 5xx (the agent's `Failed to parse skill`, `Failed to convert skill`, `Failed to delete`), the node's plain-text 502 when it cannot reach the agent (`src/proxy.rs:281-283`), the node's own 404 after a write, no answer at all, or a 200 that cannot be read | a read is `failed`; a write is `unknown` | `error` for a read; the unknown line for a write, and the held list is read again |
| 401 | not in the model: the session layer answers it (`SessionRetry`, `CIRISApiClient.kt:244-249`) | the shell's sign-in |

The card reads no `mode`: it is offered only where an AI assistant is attached
(§2), so every state here has one, and a host that answers 404 anyway is
`not_on_this_node`. It reads no `window` either: the editor's own back arrow is
never drawn inside the shell (below, "What the model leaves out").

**The scans are reads.** `POST …/import-skill/preview` and
`POST …/import-skill/validate` write nothing: each parses the text and runs the
agent's scanner, and neither writes a file (`preview_skill_import`,
`skill_import.py:474-507`; `validate_skill`, `:510-619`). Their answers decide
what Import offers: the review and its verdict, and whether Import is enabled. A
CSD/5 preview is held or not held and carries no value, so a dry run whose
answer the screen branches on cannot be written as one (the reading CSD-091
§2.3.1 records, CIRISConstitution 2026-12-02). The card writes each as a read
taken over the text it scans (`of:`): a change to the text, or to the address on
the paste door, lets the answer go (L11), and Import is drawn only while the
scan of the current text is held, which is what L7 asks of a preview.

**What carries the verdict.** `scan.report` is whether the preview carried a
report: `security` is optional in `SkillPreviewResponse` (`skill_import.py:79-94`).
The agent's `_build_preview` always fills it (`:386-432`), and the client draws a
preview without one as `skill_scan_missing`, with Import blocked (§1).
`scan.safe` is `safe_to_import`, which defaults to false on the wire (`:72`) and
in the client (`SkillImportWire`). `scan.findings` is whether the report lists a
finding. The `where:` lines say what the scanner can answer: a report that is
not safe names a finding, because the scanner clears a skill exactly when it
found nothing critical or high (`services/skill_import/scanner.py:240`), and a
safe report may still list findings of lower severity. The Studio's `check.safe`
is the same member of the validate answer, which carries its report at the top
level and always (`SkillValidateResponse`, `skill_import.py:105`).
`check.errors` is whether the answer lists errors: when the agent cannot parse
the draft it answers 200 with `valid: false`, the parser's error, and a report
that is not safe and names no finding (`:539-564`).

**What an import comes to.** Four outcomes, kept apart. The agent wrote the skill
and loaded it into the running AI assistant (`loaded`: `auto_loaded` is true). It
wrote the skill and did not load it (`not_loaded`): the code admission refused it,
because no live `admission:unit` row names the digest of the files just written
(`unit_admission_refusal`, `skill_import.py:435-447`; CC 2.7.11, CIRISConstitution
`formal/admission/`), or the load failed. The agent says which only in its
English `message`, after `; not loaded:` or as ` (restart to activate)`
(`:692-702`). It declined (`declined`), with a sentence and no id, so the line
cannot say why (§3 carries the ask for ids). Or the answer does not say
(`unknown`), and the held list is read again to find out whether the skill was
written.

**The removal is confirmed; the import takes one step.** L6
(`packaging/csd5/ui_primitives.json`): "A write that signs no row is confirmed when
it cannot be undone", and "No other write without a row is confirmed." Neither
write here signs a row (the agent records no signature for either). A removal
cannot be undone: the agent unloads the adapter and deletes its folder
(`delete_imported_skill`, `skill_import.py:762-806`, `shutil.rmtree` at `:798`),
and the list never carried the SKILL.md (`ImportedSkillInfo`, `:131`), so the
person cannot import it again from what this screen showed. So it is sent from
the sheet's confirm, and the sheet names the skill, what changes and who acts.
An import has a way back, the removal, so it takes one step, with one exception
the model cannot see: when the skill's module name is one the agent already
holds, the agent writes the new files over that skill's folder
(`services/skill_import/converter.py:168-172`, `mkdir(exist_ok=True)`), and the
409 "Skill already imported" the route documents is never raised
(`skill_import.py:626`). The skill it replaced cannot be brought back from what
this screen showed, and neither the review nor the report says that the name is
held. Whether such an import is confirmed, or refused by the agent, is open (§5,
question 2). The model keeps one step for every import, as the code does,
because no input of this card says that the name is held.

```yaml csd:inputs
local:
  # Which step of the Studio is drawn (SkillStudioScreenState, SkillStudioScreen.kt:133-200). `checking` is the
  # check of the draft: its full-screen Loading, the SecurityReview and the Error are the check's states. The import
  # in flight (Importing) is not held: a write here answers in one step. The last four are the import's outcomes:
  #   loaded / not_loaded: the agent wrote the skill, and loaded it into the running AI assistant or did not;
  #   declined: it answered no with a sentence and no id, or with the owner's stop;
  #   unknown: no answer, a 5xx, or the node's 502 or bare 404. It is not known whether the skill was written.
  studio:         {type: enum, values: [editing, preview, checking, loaded, not_loaded, declined, unknown]}
  # The draft's name, the one part of the draft an act here tests; the rest of the draft is drawn and not tracked.
  draft:          {type: text}
  # The draft has a tool (SkillDraft.tools is not empty).
  tools:          {type: bool}
  # The preview's tab (PreviewTab: SKILL_MD, SECURITY).
  tab:            {type: enum, values: [md, security], lives_while: "studio = preview"}
  # The editor's open dialog (SkillStudioDialogState). ConfirmDelete is never constructed, so it is not here.
  dialog:         {type: enum, values: [none, tool, param, env, tag], lives_while: "studio = editing"}
  tool_name:      {type: text, lives_while: "dialog = tool"}
  param_required: {type: bool, lives_while: "dialog = param"}
  env_required:   {type: bool, lives_while: "dialog = env"}
  # The paste door (SkillImportViewModel: showImportDialog, importPhase). `open` is PASTE and PREVIEW, which the
  # scan's answer tells apart; `loaded` and `not_loaded` are RESULT, by auto_loaded.
  door:           {type: enum, values: [closed, open, loaded, not_loaded]}
  # What the person pasted, and the address they gave. Opening the door empties both (SkillImportViewModel.kt:97-105).
  skill_md:       {type: text, lives_while: "door = open"}
  source_url:     {type: text, lives_while: "door = open"}
  # The address field is shown (PasteContent's `showSource`).
  source_open:    {type: bool, lives_while: "door = open"}
  # The door's last import that wrote nothing it can name, until the next Analyze or Import; the values as for `studio`.
  import_result:  {type: enum, values: [none, declined, unknown], lives_while: "door = open"}
  # The last removal's outcome, until the next removal starts.
  remove_result:  {type: enum, values: [none, declined, unknown]}
reads:
  # GET /v1/system/adapters/imported-skills (list_imported_skills, skill_import.py:707-759; ADMIN): the imported_*
  # folders whose manifest says imported_from openclaw. A folder of skills that does not exist is an empty list.
  held:
    via: {verb: GET, path: /v1/system/adapters/imported-skills}
    of: []
    carries:
      answer: {type: enum, values: [listed, refused, not_here], keyed_on: kind, served_by: agent}
      rows:   {type: bool, facet: data}
    where:
      - "held.answer = listed or not held.rows"
  # POST /v1/system/adapters/import-skill/preview (preview_skill_import, skill_import.py:474-507; ADMIN): parses the
  # pasted text, scans it and writes nothing. A read, not a preview, because its answer decides what Import offers.
  #   report: the answer carries `security`; safe: its safe_to_import; findings: it lists a finding.
  scan:
    via: {verb: POST, path: /v1/system/adapters/import-skill/preview}
    of: [skill_md, source_url]
    carries:
      answer:   {type: enum, values: [previewed, refused, not_here], keyed_on: kind, served_by: agent}
      report:   {type: bool, facet: data}
      safe:     {type: bool, facet: data}
      findings: {type: bool, facet: data}
    where:
      - "scan.answer = previewed or not (scan.report or scan.safe or scan.findings)"
      - "scan.report or not (scan.safe or scan.findings)"
      # the scanner clears a skill exactly when it found nothing critical or high (scanner.py:240)
      - "scan.safe or scan.findings or not scan.report"
  # POST /v1/system/adapters/import-skill/validate (validate_skill, skill_import.py:510-619; ADMIN): the Studio's
  # check of the draft it built. Writes nothing; its report is always there.
  #   safe: the report's safe_to_import; errors: the answer lists errors (the parser's, or the name's format).
  check:
    via: {verb: POST, path: /v1/system/adapters/import-skill/validate}
    of: [draft]
    carries:
      answer: {type: enum, values: [checked, refused, not_here], keyed_on: kind, served_by: agent}
      safe:   {type: bool, facet: data}
      errors: {type: bool, facet: data}
    where:
      - "check.answer = checked or not (check.safe or check.errors)"
writes:
  # POST /v1/system/adapters/import-skill (import_skill, skill_import.py:622-704; ADMIN), with auto_load true. Signs
  # no row and has a way back, the removal, so one step (L6). It sends the text and the address from the paste door,
  # or the SKILL.md the Studio builds from its draft. It answers whether the skill was loaded (auto_loaded).
  # `row: null` is what the route does, not a family left out: the agent writes files and signs nothing.
  # provenance:skill_import:{source} (CC 3.1.2) is the verifier's attestation (CIRISVerify), not the person's
  # press, and no route emits it (CIRISAgent#1203, §2); admission:unit (CC 2.7.11), which lets the written
  # skill load, is signed by a person's key and no act of this card signs one (§5, question 5).
  import_door:
    via: {verb: POST, path: /v1/system/adapters/import-skill}
    sends: [skill_md, source_url]
    row: null
    confirm: false
    answers: [loaded, not_loaded]
    observed_by: held
  import_studio:
    via: {verb: POST, path: /v1/system/adapters/import-skill}
    sends: [draft]
    row: null
    confirm: false
    answers: [loaded, not_loaded]
    observed_by: held
  # DELETE /v1/system/adapters/imported-skills/{module_name} (delete_imported_skill, skill_import.py:762-806; ADMIN):
  # unloads the adapter and deletes its folder. Signs no row and cannot be undone, so it is confirmed (L6).
  remove:
    via: {verb: DELETE, path: "/v1/system/adapters/imported-skills/{module_name}"}
    sends: []
    row: null
    way_back: none
    confirm: true
    observed_by: held
defs:
  editing:   "studio = editing"
  # the editor with nothing in front of it: no door, no dialog
  free:      "studio = editing and door = closed and dialog = none"
  listed:    "held = ok and held.answer = listed"
  has_rows:  "held = ok and held.answer = listed and held.rows"
  # the paste door shows the review: the scan of the current text was answered with a preview
  reviewing: "door = open and scan = ok and scan.answer = previewed"
  pasting:   "door = open and not reviewing"
  checked:   "studio = checking and check = ok and check.answer = checked"
  check_off: "studio = checking and (check = failed or (check = ok and check.answer != checked))"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SkillStudioScreen.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SkillsHeld.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/SkillImportDialog.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/SkillStudioCards.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/SkillStudioDialogs.kt
instances:
  # The editor (EditingScreen, SkillStudioScreen.kt:204-363), with the held list as its first item.
  - {id: studio, primitive: CardShell, present: editing, was: skill_editing}
  # What the AI assistant carries (SkillsHeldSection, SkillsHeld.kt:39-84).
  - {id: held_section, primitive: CardShell, present: editing, was: card_skills_held}
  - id: held_list
    primitive: StateBlock
    of: held
    present: editing
    states:
      idle:             "held = idle"
      loading:          "held = pending"
      error:            "held = failed"
      refused:          "held = ok and held.answer = refused"
      not_on_this_node: "held = ok and held.answer = not_here"
      empty:            "listed and not held.rows"
      populated:        has_rows
    was: {loading: skills_held_loading, empty: skills_held_empty, error: skills_held_error, not_on_this_node: skills_held_not_on_this_node}
  - {id: skill, primitive: ItemRow, of: held, per: skill, present: "editing and has_rows", was: "item_imported_skill_${skill.moduleName}"}
  # The last removal's outcome, under the list.
  - {id: remove_declined, primitive: FieldRow, present: "editing and remove_result = declined"}
  - {id: remove_unknown, primitive: FieldRow, present: "editing and remove_result = unknown"}
  # The removal's sheet (SkillRemovalSheet, SkillsHeld.kt:100-115): which skill, what changes, who acts.
  - id: remove
    primitive: ConfirmSheet
    while: has_rows
    shows: []
    was: {root: sheet_skill_remove, fact_1: skill_remove_fact_1, fact_2: skill_remove_fact_2, fact_3: skill_remove_fact_3, note: skill_remove_note, confirm: btn_skill_remove_confirm, cancel: btn_skill_remove_cancel}
    confirm:
      - set: {remove_result: none}
      - issue: remove
        on_ok: [{ask: held}]
        on_refused: [{set: {remove_result: declined}}, {ask: held}]
        on_fail: [{set: {remove_result: unknown}}, {ask: held}]
  # The editor's cards (SkillStudioCards.kt). Each card folds; the model has the fields, not the folding.
  - {id: metadata, primitive: CardShell, present: editing, was: card_metadata}
  - {id: name, primitive: Field, var: draft, present: editing, was: input_skill_name}
  - {id: description, primitive: Field, untracked: true, present: editing, was: input_skill_description}
  - {id: version, primitive: Field, untracked: true, present: editing, was: input_skill_version}
  - {id: tags, primitive: CardShell, present: editing, was: chip_tags_container}
  - {id: tools_card, primitive: CardShell, present: editing, was: card_tools}
  - {id: tool, primitive: ItemRow, per: tool, present: "editing and tools", was: "item_tool_$index"}
  - {id: env_card, primitive: CardShell, present: editing, was: card_env_vars}
  - {id: binaries_card, primitive: CardShell, present: editing, was: card_binaries}
  - {id: instructions_card, primitive: CardShell, present: editing, was: card_instructions}
  - {id: instructions, primitive: Field, untracked: true, present: editing, was: input_instructions_md}
  # The editor's dialogs (SkillStudioDialogs.kt).
  - {id: tool_dialog, primitive: CardShell, present: "dialog = tool", was: dialog_edit_tool}
  - {id: tool_name_field, primitive: Field, var: tool_name, present: "dialog = tool", was: input_tool_name}
  - {id: tool_description, primitive: Field, untracked: true, present: "dialog = tool", was: input_tool_description}
  - {id: tool_cost, primitive: Field, untracked: true, present: "dialog = tool", was: input_tool_cost}
  - {id: tool_when, primitive: Field, untracked: true, present: "dialog = tool", was: input_tool_when_to_use}
  - {id: param_dialog, primitive: CardShell, present: "dialog = param", was: dialog_edit_parameter}
  - {id: param_name, primitive: Field, untracked: true, present: "dialog = param", was: input_param_name}
  - {id: param_type, primitive: Field, untracked: true, present: "dialog = param", was: input_param_type}
  - {id: param_description, primitive: Field, untracked: true, present: "dialog = param", was: input_param_description}
  - {id: param_default, primitive: Field, untracked: true, present: "dialog = param", was: input_param_default}
  - {id: param_required_box, primitive: Choice, var: param_required, present: "dialog = param", was: [checkbox_param_required]}
  - {id: env_dialog, primitive: CardShell, present: "dialog = env", was: dialog_edit_env_var}
  - {id: env_name, primitive: Field, untracked: true, present: "dialog = env", was: input_env_name}
  - {id: env_description, primitive: Field, untracked: true, present: "dialog = env", was: input_env_description}
  - {id: env_default, primitive: Field, untracked: true, present: "dialog = env", was: input_env_default}
  - {id: env_required_box, primitive: Choice, var: env_required, present: "dialog = env", was: [checkbox_env_required]}
  - {id: tag_dialog, primitive: CardShell, present: "dialog = tag", was: dialog_add_tag}
  - {id: tag_field, primitive: Field, untracked: true, present: "dialog = tag", was: input_tag}
  # The preview of the SKILL.md the draft makes (PreviewScreen, SkillStudioScreen.kt:365-462). Its Security tab says
  # that the scan runs before import; it shows no verdict.
  - {id: preview_tab, primitive: Choice, var: tab, present: "studio = preview", was: [tab_skill_md, tab_security]}
  # The check of the draft and its report (SecurityReviewScreen, SkillStudioScreen.kt:465-540): the summary, the four
  # counts and one card per finding, drawn inside `populated`; the answer's errors are rows of their own.
  - id: report
    primitive: StateBlock
    of: check
    present: "studio = checking"
    states:
      loading:          "check = pending"
      error:            "check = failed"
      refused:          "check = ok and check.answer = refused"
      not_on_this_node: "check = ok and check.answer = not_here"
      populated:        "check = ok and check.answer = checked"
    was: {loading: skill_loading, error: skill_error}
  - {id: check_error, primitive: ItemRow, of: check, per: error, present: "checked and check.errors"}
  # The Studio's import, by outcome.
  - {id: studio_loaded, primitive: FieldRow, present: "studio = loaded"}
  - {id: studio_not_loaded, primitive: FieldRow, present: "studio = not_loaded"}
  - {id: studio_declined, primitive: FieldRow, present: "studio = declined"}
  - {id: studio_unknown, primitive: FieldRow, present: "studio = unknown"}
  # The paste door (SkillImportDialog.kt): the text and the address, the scan, the review, the outcome.
  - id: scan_state
    primitive: StateBlock
    of: scan
    present: "door = open"
    states:
      idle:             "scan = idle"
      loading:          "scan = pending"
      error:            "scan = failed"
      refused:          "scan = ok and scan.answer = refused"
      not_on_this_node: "scan = ok and scan.answer = not_here"
      populated:        reviewing
  - {id: paste_text, primitive: Field, var: skill_md, present: pasting, on_change: [{drop: [scan]}], was: input_skill_md}
  - {id: source, primitive: Field, var: source_url, present: "pasting and source_open", on_change: [{drop: [scan]}], was: input_skill_source_url}
  # The review: one card per part of the parse (what it is, what it can do, what it needs, how it works, safety).
  - {id: review_card, primitive: CardShell, of: scan, per: card, present: reviewing, was: "card_$title"}
  - {id: verdict, primitive: FieldRow, of: scan, present: "reviewing and scan.report", was: skill_security_verdict}
  - {id: finding, primitive: ItemRow, of: scan, per: finding, present: "reviewing and scan.report and scan.findings", was: "skill_security_finding_$i"}
  # A preview that carried no report: an error, and Import blocked (SkillImportDialog.kt:433-446).
  - {id: scan_missing, primitive: FieldRow, of: scan, present: "reviewing and not scan.report", was: skill_scan_missing}
  - {id: import_declined, primitive: FieldRow, present: "door = open and import_result = declined"}
  - {id: import_unknown, primitive: FieldRow, present: "door = open and import_result = unknown"}
  - {id: door_loaded, primitive: FieldRow, present: "door = loaded"}
  - {id: door_not_loaded, primitive: FieldRow, present: "door = not_loaded"}
```

```yaml csd:acts
acts:
  # The screen asks for the list when it opens (CIRISApp.kt:2670); not a press.
  - {id: entry, present: "held = idle", effect: [{ask: held}]}
  # The held list.
  - {id: paste, present: free, effect: [{set: {door: open}}], was: btn_skill_paste}
  - {id: remove_open, per: skill, present: "free and has_rows", effect: [{set: {remove_result: none}}, {open: remove}], was: "btn_delete_skill_${skill.moduleName}"}
  # The paste door. Its close is drawn in every phase, and a tap outside the door does the same.
  - {id: door_close, present: "door != closed", effect: [{set: {door: closed}}, {drop: [scan]}], was: btn_skill_import_close}
  - {id: source_show, present: "pasting and not source_open", effect: [{set: {source_open: true}}], was: btn_show_source_url}
  # Analyze: disabled while the text is blank or a scan is out. The sentence above the field says what to paste.
  - {id: analyze, present: pasting, enabled: "skill_md != blank and scan != pending", reason: mobile.skill_import_paste_hint, effect: [{set: {import_result: none}}, {ask: scan}], was: btn_skill_analyze}
  # Edit First closes the door, as the Kotlin does (onDismiss); opening the door again empties the text (§5, question 1).
  - {id: edit_first, present: reviewing, effect: [{set: {door: closed}}, {drop: [scan]}]}
  # Import: only a scan that ran and cleared the skill may import it (SkillPreviewData.importAllowed()).
  - id: door_import
    present: reviewing
    enabled: "scan.report and scan.safe"
    reason: mobile.skill_import_blocked
    shows: [skill_md, source_url]
    was: btn_skill_import_confirm
    effect:
      - set: {import_result: none}
      - issue: import_door
        on_ok:
          loaded:     [{set: {door: loaded}}, {drop: [scan]}, {ask: held}]
          not_loaded: [{set: {door: not_loaded}}, {drop: [scan]}, {ask: held}]
        on_refused: [{set: {import_result: declined}}]
        on_fail: [{set: {import_result: unknown}}, {ask: held}]
  - {id: door_done, present: "door = loaded or door = not_loaded", effect: [{set: {door: closed}}], was: btn_skill_import_done}
  # The editor.
  - {id: preview, present: free, effect: [{set: {studio: preview}}], was: btn_skill_preview}
  # The floating + and the tools card's own Add both open a new tool.
  - {id: add_tool, present: free, effect: [{set: {dialog: tool}}], was: fab_add_tool}
  - {id: tools_add, present: free, effect: [{set: {dialog: tool}}], was: btn_add_tool}
  - {id: tool_edit, per: tool, present: "free and tools", effect: [{set: {dialog: tool}}], was: "btn_edit_tool_$index"}
  # Deleting a tool takes one step: it changes the draft, which nothing has sent yet.
  - {id: tool_delete, per: tool, present: "free and tools", effect: [{set: {tools: false}}], was: "btn_delete_tool_$index"}
  - {id: add_env, present: free, effect: [{set: {dialog: env}}], was: btn_add_env_var}
  - {id: tag_open, present: free, effect: [{set: {dialog: tag}}]}
  # The category chip opens a menu of eight categories; what it picks is not tracked.
  - {id: category, present: free, effect: [], was: chip_category}
  # The dialogs. The Saves of a parameter, a variable and a tag are in the draft fence below.
  - {id: tool_save, present: "dialog = tool", enabled: "tool_name != blank", reason: mobile.skill_error_tool_name, effect: [{set: {dialog: none, tools: true}}], was: btn_save_tool}
  - {id: tool_cancel, present: "dialog = tool", effect: [{set: {dialog: none}}], was: btn_cancel_tool}
  - {id: add_param, present: "dialog = tool", effect: [{set: {dialog: param}}], was: btn_add_parameter}
  - {id: param_cancel, present: "dialog = param", effect: [{set: {dialog: none}}], was: btn_cancel_param}
  - {id: env_cancel, present: "dialog = env", effect: [{set: {dialog: none}}], was: btn_cancel_env}
  - {id: tag_cancel, present: "dialog = tag", effect: [{set: {dialog: none}}], was: btn_cancel_tag}
  # The preview.
  - {id: preview_back, present: "studio = preview", effect: [{set: {studio: editing}}], was: btn_preview_back}
  - {id: copy_md, present: "studio = preview", effect: [], was: btn_copy_md}
  # "Import as Adapter" asks the agent to check the draft first.
  - {id: import_now, present: "studio = preview", effect: [{set: {studio: checking}}, {ask: check}], was: btn_import_now}
  # The report.
  - {id: review_back, present: checked, effect: [{set: {studio: editing}}, {drop: [check]}], was: btn_security_back}
  - {id: review_cancel, present: checked, effect: [{set: {studio: editing}}, {drop: [check]}], was: btn_cancel_import}
  - id: confirm_import
    present: checked
    enabled: "check.safe"
    reason: mobile.skill_import_blocked
    shows: [draft]
    was: btn_confirm_import
    effect:
      - issue: import_studio
        on_ok:
          loaded:     [{set: {studio: loaded}}, {drop: [check]}]
          not_loaded: [{set: {studio: not_loaded}}, {drop: [check]}]
        on_refused: [{set: {studio: declined}}, {drop: [check]}]
        on_fail: [{set: {studio: unknown}}, {drop: [check]}, {ask: held}]
  # Go Back on the error screen returns to the editor with the draft (ErrorScreen, SkillStudioScreen.kt:556-587).
  - {id: error_back, present: "check_off or studio = declined or studio = unknown", effect: [{set: {studio: editing}}, {drop: [check]}]}
  # Done after an import leaves the screen for Adapters (ImportSuccessScreen's onDone).
  - {id: studio_done, present: "studio = loaded or studio = not_loaded", effect: [{leave: true}], was: btn_import_done}
```

**What the model leaves out** (`CSD5.md` §6, and these):

* *Order and time.* Each read answers on its own, and a write answers in one
  step. In the Kotlin the paste door's Import is disabled and says "Creating your
  skill..." while the POST is out (`isLoading`), the Studio draws a full-screen
  "Importing skill as adapter..." with no tag, and the removal has no state of
  its own: the sheet closes at the press, and the rows' remove buttons stay
  enabled while the DELETE is out.
* *How many.* `skill`, `tool`, `review_card`, `finding` and `check_error` each
  stand for any number of rows.
* *Which skill.* The sheet is one instance. The model does not carry which row
  opened it.
* *Who may act.* Every route here needs ADMIN on the agent (`AuthAdminDep`,
  `skill_import.py:31`), the reads included. No read carries the caller's role,
  so a 403 is a failed read or a declined write (§3).
* *The draft's content.* The model tracks the skill's name, whether it has a
  tool, and the tool dialog's name. The description, version, category (a menu
  of eight), tags, environment variables, programs and instructions are drawn
  and edited and not tracked, and the cards fold, which is layout. A tool opened
  for editing starts blank in the model, because an effect can only blank a text;
  in the Kotlin it starts with the tool's own values.
* *The draft's own check.* Before the preview the Kotlin runs
  `SkillDraft.validate()` (`models/SkillImport.kt:253-273`): with a blank name,
  description or instructions, or a tool or variable with no name, Preview stays
  on the editor and draws an untagged list of English sentences
  (`ValidationErrorsCard`, gap `draft-check-in-english`). In the model Preview
  always opens the preview; the agent's check of the same draft is `check`.
* *Programs, variables and parameters.* Adding and removing a program, and
  editing and removing an environment variable or a tag, are untagged controls
  in the Kotlin, and so is removing a parameter inside the tool dialog. Saving a
  parameter, a variable or a tag is in the draft fence below.
* *The door's second close.* The arrow at the top of the review and of the
  outcome closes the door like `door_close` and carries no tag
  (`SkillImportDialog.kt:134-140`); a tap outside the door closes it too
  (`onDismissRequest`).
* *Adapters' Import skill.* The Adapters card opens this screen with the paste
  door already open (`CIRISApp.kt:2831-2837`). In the model that is `paste`.
* *`entry`.* It is the screen asking when it opens, not a press. The tag derived
  for it, `btn_skills_entry`, exists in no Kotlin and is never drawn.
* *The editor's own back.* `btn_skill_back` (`SkillStudioScreen.kt:236-242`) is
  the top bar's `navigationIcon`, which `ScreenTopBar` drops inside the shell
  (`ui/shell/ScreenTopBar.kt:84-107`), and this screen is always inside it
  (`CIRISApp.kt:2590-2594`, `:6477-6560`). The shell's own arrow leaves the
  screen for Adapters (`CIRISApp.kt:6460`), as on every card, so the model has no
  act for it. The preview's and the report's arrows are steps inside the screen
  (`flowNavigationIcon`), drawn always: `preview_back`, `review_back`.
* *The delete dialog.* `ConfirmDeleteDialog` (`SkillStudioDialogs.kt:559-600`) is
  drawn for `SkillStudioDialogState.ConfirmDelete`, which nothing constructs, so
  its three tags are never drawn. Deleting a tool takes one step.
* *Whether the scan is any good.* That the scan's answer is drawn as it came is
  this card's; whether the scanner catches a given hostile skill is not (§5).

The old tags, and what CSD/5 derives for them (`check_csd5.py --tags CSD-015`
prints the same):

| derived (this model) | the Kotlin today |
|---|---|
| `card_skills_studio` | `skill_editing`: the editor's Scaffold (`SkillStudioScreen.kt:227`) |
| `card_skills_held_section` | `card_skills_held`: the section's column (`SkillsHeld.kt:47`) |
| `state_skills_held_list` (value: the state) | the same name, on the section's column (`SkillsHeld.kt:50`); it says `loading` before the first ask and `error` for the owner's stop (gap `held-list-state-not-said`) |
| `state_skills_held_list__loading`, `__empty`, `__error`, `__not_on_this_node` | `skills_held_loading`, `skills_held_empty`, `skills_held_error`, `skills_held_not_on_this_node` (`SkillsHeld.kt:56-66`, the last two from `ReadFailureBlock(tagPrefix = "skills_held")`) |
| `state_skills_held_list__idle`, `__refused`, `__populated` | none |
| `row_skills_skill.<skill>`, `btn_skills_remove_open.<skill>` | `item_imported_skill_{module}` (`SkillsHeld.kt:72`), `btn_delete_skill_{module}` (`SkillImportDialog.kt:727`) |
| `sheet_skills_remove` and its slots | `sheet_skill_remove`, `skill_remove_fact_1` to `_3`, `skill_remove_note`, `btn_skill_remove_confirm`, `btn_skill_remove_cancel` (`ConfirmSheet(tagPrefix = "skill_remove")`) |
| `txt_skills_remove_declined`, `txt_skills_remove_unknown` | none |
| `btn_skills_paste`, `btn_skills_door_close`, `btn_skills_source_show`, `btn_skills_analyze`, `btn_skills_door_import`, `btn_skills_door_done` | `btn_skill_paste`, `btn_skill_import_close`, `btn_show_source_url`, `btn_skill_analyze`, `btn_skill_import_confirm`, `btn_skill_import_done` |
| `input_skills_paste_text`, `input_skills_source` | `input_skill_md`, `input_skill_source_url`, both with input sinks (`SkillImportDialog.kt:85`) |
| `state_skills_scan_state` (value: the state), `state_skills_scan_state__error` | the same names, on the door's column while the text or the review is drawn (`SkillImportDialog.kt:154-165`) and on its error card before a review (`:169-182`); they say `error` for a refusal and for a host with no such route too (gap `scan-state-not-said`) |
| `state_skills_scan_state__idle`, `__loading`, `__refused`, `__not_on_this_node`, `__populated` | none |
| `card_skills_review_card.<card>` | `card_{title}`, built from the card's translated title (`SkillImportDialog.kt:607`) |
| `txt_skills_verdict`, `row_skills_finding.<finding>`, `txt_skills_scan_missing` | `skill_security_verdict` (value `safe` or `blocked`), `skill_security_finding_{i}`, `skill_scan_missing` (`SkillImportDialog.kt:438-456`) |
| `btn_skills_edit_first` | the same name, on "Edit First" (`SkillImportDialog.kt:499-502`) |
| `txt_skills_import_declined`, `txt_skills_import_unknown`, `txt_skills_door_loaded`, `txt_skills_door_not_loaded` | none: one error card, untagged once a review is drawn, and one result for both outcomes |
| `card_skills_metadata`, `card_skills_tags`, `card_skills_tools_card`, `card_skills_env_card`, `card_skills_binaries_card`, `card_skills_instructions_card` | `card_metadata`, `chip_tags_container`, `card_tools`, `card_env_vars`, `card_binaries`, `card_instructions` |
| `input_skills_name`, `input_skills_description`, `input_skills_version`, `input_skills_instructions` | `input_skill_name`, `input_skill_description`, `input_skill_version`, `input_instructions_md` |
| `btn_skills_preview`, `btn_skills_add_tool`, `btn_skills_tools_add`, `btn_skills_add_env`, `btn_skills_category` | `btn_skill_preview`, `fab_add_tool`, `btn_add_tool`, `btn_add_env_var`, `chip_category` |
| `row_skills_tool.<tool>`, `btn_skills_tool_edit.<tool>`, `btn_skills_tool_delete.<tool>` | `item_tool_{index}`, `btn_edit_tool_{index}`, `btn_delete_tool_{index}` |
| `btn_skills_tag_open` | the same name, on "+ Add Tag" (`SkillStudioCards.kt:210-214`) |
| `card_skills_tool_dialog`, `input_skills_tool_name_field`, `input_skills_tool_description`, `input_skills_tool_cost`, `input_skills_tool_when`, `btn_skills_tool_save`, `btn_skills_tool_cancel`, `btn_skills_add_param` | `dialog_edit_tool`, `input_tool_name`, `input_tool_description`, `input_tool_cost`, `input_tool_when_to_use`, `btn_save_tool`, `btn_cancel_tool`, `btn_add_parameter` |
| `card_skills_param_dialog`, `input_skills_param_name`, `_type`, `_description`, `_default`, `opt_skills_param_required_box.<option>`, `btn_skills_param_cancel` | `dialog_edit_parameter`, `input_param_name`, `_type`, `_description`, `_default`, `checkbox_param_required`, `btn_cancel_param` |
| `card_skills_env_dialog`, `input_skills_env_name`, `_description`, `_default`, `opt_skills_env_required_box.<option>`, `btn_skills_env_cancel` | `dialog_edit_env_var`, `input_env_name`, `_description`, `_default`, `checkbox_env_required`, `btn_cancel_env` |
| `card_skills_tag_dialog`, `input_skills_tag_field`, `btn_skills_tag_cancel` | `dialog_add_tag`, `input_tag`, `btn_cancel_tag` |
| `opt_skills_preview_tab.md`, `opt_skills_preview_tab.security`, `btn_skills_preview_back`, `btn_skills_copy_md`, `btn_skills_import_now` | `tab_skill_md`, `tab_security`, `btn_preview_back`, `btn_copy_md`, `btn_import_now` |
| `state_skills_report__loading`, `state_skills_report__error` | `skill_loading`, `skill_error`: the Studio's full-screen Loading and Error (`SkillStudioScreen.kt:135`, `:561`) |
| `state_skills_report` (value: the state) | the same name, on the full-screen Loading, the report and the full-screen Error (`SkillStudioScreen.kt:136`, `:479`, `:567`); it says `error` for a refusal and for a host with no such route too (gap `check-state-not-said`), and after an import that failed (gap `studio-outcomes-one-error-screen`) |
| `state_skills_report__refused`, `__not_on_this_node`, `__populated`; `row_skills_check_error.<error>` | none |
| `btn_skills_review_back`, `btn_skills_review_cancel`, `btn_skills_confirm_import` | `btn_security_back`, `btn_cancel_import`, `btn_confirm_import` |
| `btn_skills_error_back` | the same name, on "Go Back" (`SkillStudioScreen.kt:587-592`) |
| `txt_skills_studio_loaded`, `txt_skills_studio_not_loaded`, `txt_skills_studio_declined`, `txt_skills_studio_unknown` | none: one success screen for both loaded and not loaded, and the error screen for the rest |
| `btn_skills_studio_done` | `btn_import_done` (`SkillStudioScreen.kt:630`) |

**The three Saves are a draft.** Saving a parameter, an environment variable or
a tag is disabled until its dialog holds what it needs (`btn_save_param`,
`btn_save_env`, `btn_add_tag`: `SkillStudioDialogs.kt:391-392`, `:490-491`,
`:538-539`), and L5 asks that a disabled Action draws why. The bundle has no
sentence for any of them, and this card cannot add one, so the three Saves, and
the rows a saved parameter or variable puts on the draft (`item_param_{index}`,
`item_env_var_{index}`), are in the fence below and not in the gated blocks. The
keys it names are proposed: `mobile.skill_param_name_needed` ("Give the parameter
a name"), `mobile.skill_env_name_needed` ("Give the variable a name") and
`mobile.skill_tag_needed` ("Type a tag the skill does not have yet"). When the
bundle holds them, the fence moves into the blocks, and the three Fields it
tracks (`param_name`, `env_name`, `tag_field`) lose `untracked: true`.

```yaml csd5-draft
local:
  param_name: {type: text, lives_while: "dialog = param"}
  env_name:   {type: text, lives_while: "dialog = env"}
  tag:        {type: text, lives_while: "dialog = tag"}
  # The tool in the dialog has a parameter; the draft names an environment variable.
  params:     {type: bool}
  envs:       {type: bool}
view:
  # ParameterListItem (SkillStudioDialogs.kt:213), inside the tool dialog.
  - {id: param, primitive: ItemRow, per: param, present: "dialog = tool and params", was: "item_param_$index"}
  # EnvVarListItem (SkillStudioCards.kt:419), on the variables card.
  - {id: env_var, primitive: ItemRow, per: env_var, present: "editing and envs", was: "item_env_var_$index"}
acts:
  # enabled = name.isNotBlank(); back to the tool dialog (saveParameter).
  - {id: param_save, present: "dialog = param", enabled: "param_name != blank", reason: mobile.skill_param_name_needed, effect: [{set: {dialog: tool, params: true}}], was: btn_save_param}
  # enabled = name.isNotBlank().
  - {id: env_save, present: "dialog = env", enabled: "env_name != blank", reason: mobile.skill_env_name_needed, effect: [{set: {dialog: none, envs: true}}], was: btn_save_env}
  # enabled = tag.isNotBlank() && tag !in currentTags; the model holds no list of tags, so only the first half.
  - {id: tag_add, present: "dialog = tag", enabled: "tag != blank", reason: mobile.skill_tag_needed, effect: [{set: {dialog: none}}], was: btn_add_tag}
```

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than what §2 and
§2.1 say. `packaging/check_csd_code_gaps.py` fails when an entry's pattern stops
holding, so closing a gap means deleting its entry in the same commit.

```yaml csd:code_gaps
- id: held-list-state-not-said
  card: 'the held list is in exactly one state and says which (state_skills_held_list, whose value is the state): idle before the first ask, loading, error, refused while the owner''s stop stands (notice.stop.text), not_on_this_node, empty or populated'
  code: 'the view model starts in Loading (SkillImportViewModel.kt:42), so before anything is asked the spinner is drawn and the block''s tag says loading; the owner''s stop is drawn as skills_held_error, and the tag says error, because listImportedSkills throws the status alone for every status but 2xx and ReadFailure.of calls everything but a 404 a failed read'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SkillsHeld.kt
  open_until: 'state_skills_held_list__refused'
- id: scan-state-not-said
  card: 'the paste door''s scan says its state (state_skills_scan_state): idle before Analyze, loading while the preview is out, error when it got no answer or a status with no id, refused while the owner''s stop stands, not_on_this_node for a host with no such route, populated when the agent answered with a preview'
  code: 'every status but 2xx draws one card with "Preview failed: Preview failed: " and the body as received, in English, and no answer draws the same card with the exception''s text (SkillImportViewModel.kt:141, previewSkillImport), so the owner''s stop, a host with no such route and text the agent cannot parse look alike, and the block''s tag says error for each. The door''s one isLoading is also true while a removal is out, so a door opened then says loading, and Analyzing on its button, with no scan out'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SkillImportViewModel.kt
  open_while: '_error\.value = "Preview failed: \$\{e\.message\}"'
- id: check-state-not-said
  card: 'the Studio''s check of the draft says its state (state_skills_report): loading while the check is out, error when it got no answer, refused while the owner''s stop stands, not_on_this_node for a host with no such route, populated when the agent answered with its report'
  code: 'every failure of the check is one full-screen error (skill_error) with the English "Validation failed: Validation failed: " and the body as received, so the owner''s stop and a host with no such route are drawn as a failed read, and the block''s tag says error for them. The Studio starts on the same full-screen Loading until its empty draft is made, so for a frame the tag says loading with no check out'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SkillStudioViewModel.kt
  open_while: 'message = "Validation failed: \$\{e\.message\}"'
- id: check-errors-dropped
  card: 'the report lists the errors the agent''s check names (row_skills_check_error), so a draft the agent cannot parse says why it is blocked'
  code: 'validateAndShowSecurityReport keeps the answer''s security report and drops valid, errors and warnings; a draft the agent cannot parse is drawn as ISSUES FOUND with "Cannot validate: parsing failed", four zero counts and no finding'
  issue: 'CIRISClient#706'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SkillStudioViewModel.kt
  open_until: 'response\.errors'
- id: remove-outcome-not-drawn
  card: 'a removal the agent declined and a removal that got no answer are two lines under the held list (txt_skills_remove_declined, txt_skills_remove_unknown), each in the person''s language; the earlier line goes when the next removal starts, and after either outcome the list is read again'
  code: 'confirmRemoval puts the exception''s text in the paste door''s error, which is drawn only while the paste door is open and is emptied when it opens (openImportDialog), so a declined or unanswered removal is never drawn; the list is read again only after a removal that succeeded'
  issue: 'CIRISClient#706'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SkillImportViewModel.kt
  open_while: '_error\.value = e\.message \?: e::class\.simpleName'
- id: door-import-outcomes-one-card
  card: 'on the paste door, an import the agent declined and an import that got no answer are two lines (txt_skills_import_declined, txt_skills_import_unknown), each in the person''s language; after no answer the held list is read again'
  code: 'importSkill draws "Import failed: Import failed: " and the body as received, in English, in one untagged card for every status but 2xx and for no answer alike, and reads nothing again'
  issue: 'CIRISClient#706'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SkillImportViewModel.kt
  open_while: '_error\.value = "Import failed: \$\{e\.message\}"'
- id: door-not-loaded-drawn-as-ready
  card: 'after an import the paste door says whether the agent loaded the skill (txt_skills_door_loaded) or wrote it and did not load it (txt_skills_door_not_loaded), each in the person''s language'
  code: 'ResultContent draws the same title (Skill Created!), Skill imported! and, under the tools, "Your skill is ready. The AI assistant can use it now." whether auto_loaded is true or not; that the skill was not loaded, and why, is only in the agent''s English message, drawn as received'
  issue: 'CIRISClient#706'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/SkillImportDialog.kt
  open_until: 'autoLoaded'
- id: studio-not-loaded-drawn-as-ready
  card: 'after an import from the Studio the screen says whether the agent loaded the skill (txt_skills_studio_loaded) or wrote it and did not load it (txt_skills_studio_not_loaded)'
  code: 'ImportSuccessScreen draws "Skill Imported Successfully!", the module and the tools created, in English, whatever auto_loaded says, and the view model keeps neither auto_loaded nor the agent''s message, the only place the refusal to load is said'
  issue: 'CIRISClient#706'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SkillStudioScreen.kt
  open_until: 'autoLoaded'
- id: studio-outcomes-one-error-screen
  card: 'an import from the Studio that the agent declined and one that got no answer are two lines (txt_skills_studio_declined, txt_skills_studio_unknown), each in the person''s language; after no answer the held list is read again'
  code: 'importAsAdapter draws every status but 2xx, and no answer, as the check''s error screen (skill_error, with state_skills_report saying error) with "Import failed: Import failed: " and the body as received, in English, and reads nothing again'
  issue: 'CIRISClient#706'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SkillStudioViewModel.kt
  open_while: 'message = "Import failed: \$\{e\.message\}"'
- id: scan-answer-outlives-the-text
  card: 'the review is of the text Import sends: a change to the text or the address lets the scan go, and Import sends the text that was scanned (CSD/5 L11, L12)'
  code: 'the text field stays editable while the preview is out, and when the answer arrives the review is drawn whatever the field then holds; the automation input sinks write the text in any phase; importSkill sends the field''s text at the press (SkillImportViewModel.kt:149), not the text that was scanned. The agent scans again at import, so an unsafe text is still refused'
  issue: 'CIRISClient#706'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SkillImportViewModel.kt
  open_while: 'fun importSkill\(\) \{\s*val content = _skillMdContent\.value'
- id: review-cuts-the-instructions
  card: 'at the press of Import the review draws what is sent: the whole of the text (CSD/5 L12)'
  code: 'the review draws the agent''s instructions_preview, which the agent cuts to 500 characters (skill_import.py:430), and this client cuts it again to 15 lines (SkillImportDialog.kt:426); nothing says that it is cut'
  issue: 'CIRISClient#706'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/SkillImportDialog.kt
  open_while: 'preview\.instructionsPreview'
- id: address-not-shown-at-import
  card: 'at the press of Import the review draws the address the person gave, which Import sends with the text (CSD/5 L12)'
  code: 'PreviewAsCards draws no address: the field is hidden after Analyze, and the agent''s echo of it (source_url) is parsed and not drawn'
  issue: 'CIRISClient#706'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/SkillImportDialog.kt
  open_until: '(?s)private fun PreviewAsCards\(.*?(?:sourceUrl|skill_import_source).*?private fun ResultContent'
- id: studio-report-shows-no-draft
  card: 'at the press of Import on the Studio''s report the SKILL.md it sends is drawn (CSD/5 L12)'
  code: 'SecurityReviewScreen draws the summary, the counts and the findings; the SKILL.md is drawn only on the preview, a step before'
  issue: 'CIRISClient#706'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SkillStudioScreen.kt
  open_until: '(?s)private fun SecurityReviewScreen\(.*?(?:SkillMdPreview|markdown).*?private fun LoadingScreen'
- id: copy-does-nothing
  card: 'Copy on the preview puts the SKILL.md on the clipboard'
  code: 'the button''s onClick is an empty comment and its automation handler is empty, so a press does nothing'
  issue: 'CIRISClient#706'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SkillStudioScreen.kt
  open_while: 'onClick = \{ /\* Copy to clipboard \*/ \}'
- id: studio-blocked-in-english
  card: 'Import on the Studio''s report, disabled while the scan has not cleared the draft, draws why in the person''s language (mobile.skill_import_blocked; CSD/5 L5)'
  code: 'the disabled button''s label is the English word Blocked, written in code'
  issue: 'CIRISClient#706'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SkillStudioScreen.kt
  open_while: '"Import" else "Blocked"'
- id: tool-save-says-nothing
  card: 'Save in the tool dialog, disabled while the tool has no name, draws why (mobile.skill_error_tool_name; CSD/5 L5)'
  code: 'Save Tool is disabled with no sentence'
  issue: 'CIRISClient#706'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/SkillStudioDialogs.kt
  open_until: 'skill_error_tool_name'
- id: studio-words-in-english
  card: 'the Studio''s words are the bundle''s, in the person''s language; the bundle holds several already (mobile.skill_studio, mobile.skill_preview, mobile.skill_security_title)'
  code: 'the Studio''s titles, buttons, report, dialogs and cards are English written in code (Skill Studio, Preview, Import as Adapter, Security Report, SAFE TO IMPORT, ISSUES FOUND, Cancel, Go Back, Loading..., Importing skill as adapter..., Skill Imported Successfully!, Save Tool, Add Parameter)'
  issue: 'CIRISClient#706'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/*/SkillStudio*.kt
  open_while: 'Text\("[A-Z]'
- id: draft-check-in-english
  card: 'the sentences of the draft''s own check are the bundle''s (mobile.skill_error_name_required, mobile.skill_error_name_format, mobile.skill_error_desc_required, mobile.skill_error_tool_name, mobile.skill_error_tool_desc)'
  code: 'SkillDraft.validate() builds English sentences in code, and ValidationErrorsCard draws them with no tag'
  issue: 'CIRISClient#706'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/SkillImport.kt
  open_while: 'add\("Skill name is required"\)'
- id: parameter-of-an-unsaved-tool-lost
  card: 'Add Parameter keeps the tool typed so far, and Save on the parameter puts it on that tool and goes back to its dialog (the draft''s `param_save`)'
  code: 'Add Parameter replaces the tool''s dialog with the parameter''s and keeps only the tool''s place in the draft, so what was typed there and not saved is gone. A tool that was never saved has no place (-1), and Save on its parameter then changes nothing and leaves the dialog open'
  issue: 'CIRISClient#706'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SkillStudioViewModel.kt
  open_while: 'val toolIndex = dialogState\.toolIndex\s*if \(toolIndex in draft\.tools\.indices\)'
```

## 3. Contracts (who)

Rows generated by `python3 packaging/check_csd_routes.py --print CSD-015` and annotated. All five routes are the agent's (`routes/system/skill_import.py`, mounted under `/system`, `routes/system/__init__.py:39`, `:59`), and every one of them needs ADMIN (`AuthAdminDep`, `skill_import.py:31`). Line numbers are CIRISAgent v3.0.13 (`bd6021b`).

| value | endpoint | owner | state |
|---|---|---|---|
| validate + scan a draft | `POST /v1/system/adapters/import-skill/validate` | CIRISAgent (`validate_skill`, `skill_import.py:510-619`) | live — `validateSkill` (`CIRISApiClient.kt`), `SkillStudioViewModel.kt:498`. Response `SkillValidateResponse` (`:105`): `valid`, `errors[]`, `warnings[]`, `security` (required), `preview?`; parsed by `SkillImportWire`. A draft the agent cannot parse is a 200 with `valid: false` and a report that is not safe (`:539-564`). The Studio draws `security` only (gap `check-errors-dropped`) |
| preview a pasted SKILL.md | `POST /v1/system/adapters/import-skill/preview` | CIRISAgent (`preview_skill_import`, `:474-507`) | live — `previewSkillImport`, `SkillImportViewModel.kt:135`. Response `SkillPreviewResponse` (`:79`) INCLUDING `security`, which the client parses, so the paste door shows the scan beside the tools and requirements. Text the agent cannot parse is a 400 with the parser's sentence (`:496`) |
| import it | `POST /v1/system/adapters/import-skill` | CIRISAgent (`import_skill`, `:622-704`) | live — `importSkill`, from both doors (`SkillImportViewModel.kt:161`, `SkillStudioViewModel.kt:525`). The agent re-scans and answers **400** with `{message, findings[]}` when `safe_to_import` is false (`:658-669`); the client refuses the same before asking (`importAllowed()`), so the 400 is the backstop, not the UX. Request `SkillImportRequest` (`:39`); the client sends `skill_md_content`, `source_url?`, `auto_load: true`. The answer says `auto_loaded` and, in English, why a skill was not loaded (`:692-702`). The 409 the route documents for a skill already imported is never raised: an import over a held name writes over its folder (§2.1) |
| what is already imported | `GET /v1/system/adapters/imported-skills` | CIRISAgent (`list_imported_skills`, `:707-759`) | live — `listImportedSkills`, `SkillImportViewModel.kt:87`, drawn by `SkillsHeldSection`. `ImportedSkillsListResponse` `{skills[], total}` (`:144`); `ImportedSkillInfo` (`:131`) maps field-for-field to `ImportedSkillData`. It scans `~/ciris/adapters/imported_*/manifest.json` with `metadata.imported_from == "openclaw"`, so a skill imported by another path is invisible here |
| remove one | `DELETE /v1/system/adapters/imported-skills/{module_name}` | CIRISAgent (`delete_imported_skill`, `:762-806`) | live — `deleteImportedSkill`, `SkillImportViewModel.kt:199`, behind the ConfirmSheet. 404 `Imported skill '…' not found` when the name is not `imported_*` or the folder is gone (`:787`); 500 when `rmtree` fails (`:800`); the client RAISES with the agent's reason rather than returning `false`, and the screen draws neither (gap `remove-outcome-not-drawn`) |
| an attested import provenance | **no route** — `provenance:skill_import:{source}`, CC 3.1.2 | CIRISVerify | **missing**; blocks `building` for `proposed:skill_provenance`. `blocked_by: CIRISAgent#1203` |

**Refusals.** Each route can also answer 423 `{detail: {kind: "stopped_by_owner", message, since}}` while the owner's stop stands (`middleware/held_allowlist.py:52-81`), and 403 `Insufficient permissions. Requires ADMIN role or higher.` to a sign-in below ADMIN (`dependencies/auth.py:791-810`). The 423 carries an id; every other refusal of these routes is a sentence with no id (§2.1, "How an answer is classified").

**Host check.** All five routes are the AI assistant's. CIRISServer has no
`/v1/system/adapters` route in `src/`; its own `/v1/system/*` routes are
`health` (`src/health.rs:614`), `verify-status` (`:709`), `local-shutdown` and
`data/*` (`src/system_data.rs`). It passes the rest to the agent it is folded
with (`src/compose.rs:1612-1627`), and with none it answers its own 404, which
the card draws as `not_on_this_node`. The card is offered only where an AI
assistant is attached (§2), so a device without one never asks.

**Field check, preview/import.** `SkillPreviewResponse.tools` is always the
two-element `["skill:{name}", "skill:{name}:info"]` (`:425`), not the tools the
SKILL.md declares — the paste door's "What it can do" card therefore names the
wrapper tools, and the Studio's per-tool cards are the only place the declared
tools appear. `SkillImportResponse.tools_created` (`:682`) is the same pair.
`instructions_preview` is the first 500 characters of the instructions (`:430`).
`SkillImportWire` parses every field of all four response models; what the
screens then leave undrawn is in §2.2 (`check-errors-dropped`,
`studio-not-loaded-drawn-as-ready`, `address-not-shown-at-import`,
`review-cuts-the-instructions`).

**Wrong owner, stated plainly.** CC 3.1.2 assigns `provenance:skill_import:*`
to the `attestation` component, repo CIRISVerify. The scan that produces the
verdict this screen renders runs inside CIRISAgent. That is not a client bug,
but it is the reason the client has no attester to show, and a CSD that
rendered "SAFE TO IMPORT" without saying so would be asserting a verification
that nobody performed.

## 4. Flow (how)

More → This AI assistant → Skills (`destination_more`, `nav_more_agent`,
`nav_epistemic_skills`). The held list loads first.

```yaml
expect:
  visible: [card_skills_held, btn_skill_paste, btn_skill_preview, fab_add_tool]
  any_of: [skills_held_empty, item_imported_skill_*, skills_held_error, skills_held_not_on_this_node]
```

Paste door: `btn_skill_paste`, then `input_skill_md` a SKILL.md in which the
scanner finds nothing, then `btn_skill_analyze`. (A skill with only medium or
low findings is cleared too, and draws its findings.)

```yaml
expect:
  visible: [skill_security_verdict, btn_skill_import_confirm]
  count: {of: "skill_security_finding_", eq: 0}
```

`btn_skill_import_confirm`, then `btn_skill_import_done`; the held list refreshes.

```yaml
expect:
  visible: [item_imported_skill_imported_weather_lookup]
```

Paste a SKILL.md carrying a shell invocation, then `btn_skill_analyze`.

```yaml
expect:
  count: {of: "skill_security_finding_", min: 1}
  # btn_skill_import_confirm is present and DISABLED, labelled "Blocked by the scan"
```

Remove: `btn_delete_skill_imported_weather_lookup`.

```yaml
expect:
  visible: [sheet_skill_remove, skill_remove_fact_1, skill_remove_fact_2, skill_remove_fact_3]
```

`btn_skill_remove_confirm`; the row is gone and the list re-reads.

Studio door (unchanged): `btn_skill_preview` → `tab_skill_md`, `tab_security`,
`btn_copy_md` (which does nothing today, gap `copy-does-nothing`) →
`btn_import_now` → `btn_confirm_import` → `btn_import_done`, which leaves the
screen for Adapters.

## 5. QA plan

**The CSD/5 model (§2.1).** `check_csd5.py` reaches 4,984 states for the gated
blocks and finds no law broken and no dead end in any of them; TLC, run on the
module it writes (`formal/csd5/CSD015.tla`), finds the same 4,984 distinct
states and no invariant violated. The three Saves of the editor's dialogs are a
draft the gate does not walk (§2.1, "The three Saves are a draft"). The model is
read from the Kotlin (`SkillStudioScreen.kt`, `SkillsHeld.kt`,
`SkillImportDialog.kt`, `SkillStudioCards.kt`, `SkillStudioDialogs.kt`,
`SkillImportViewModel.kt`, `SkillStudioViewModel.kt`, `CIRISApiClient.kt`,
`ReadFailure.kt`, `CIRISApp.kt`) and from the agent's and the node's source at
the versions §2.1 names (CIRISAgent v3.0.13, `bd6021b`; CIRISServer v0.7.5,
`d8beb4f`). **Nothing of it was observed on a node**: every `where:`, every
classification of an answer, every outcome of an import or a removal and every
claim of §3 is read from source. `SkillImportWireTest` pins the parse of a
preview with its report and of the held list, and the fail-closed reading of a
report with no verdict and of a preview with no report (§1).

**Platforms.** All five. The editor is plain Compose; the clipboard paste path
differs per platform and is driven through the automation server rather than a
real clipboard (`input_skill_md`, `input_skill_source_url` have input sinks).

**Not tested here.** Whether an imported skill's tools actually run — that is
CSD-014's inventory, one refresh later. Whether the scanner catches any
particular class of hostile skill: the client asserts that findings are shown
and that the button is blocked, never that the scan is good. Whether a skill is
admitted to load (`admission:unit`): that is the agent's, and the screen only
says what the answer said.

**Tags.** The paste door's analyze button is `btn_skill_analyze`, distinct from
the Studio's `btn_skill_preview`; `btn_show_source_url`,
`btn_skill_import_confirm` and `btn_skill_import_done` are `testableClickable`.
The tags CSD/5 derives for them, and the ones not drawn yet, are the table at
the end of §2.1. A rename to the derived tags also touches
`client/tools/ui_drivable_baseline.json`, the `/act` example in
`client/CLAUDE.md` (`input_skill_md`) and CIRISAgent's QA runner
(`tools/qa_runner/modules/web_ui/desktop_app_helper.py:584`, `input_skill_md`).
No flow under `testing/flows/` drives this screen yet.

**The Studio is not drivable yet.** `client/tools/check_ui_drivable.py` keeps
in its baseline the Studio's fields, which have no input sink (`input_skill_name`,
the tool, parameter, variable and tag fields), and `btn_import_now`,
`btn_confirm_import`, `btn_cancel_import`, `btn_import_done` and the two tabs,
which carry a tag and no handler (`client/tools/ui_drivable_baseline.json`). A
flow can drive the held list, the removal and the paste door; it reaches the
Studio only by a click at an element's centre, which that check exists to rule
out.

**Upstream asks.**
CIRISVerify / CIRISAgent — emit `provenance:skill_import:{source}` with an
attesting key on the import route, so the person is shown who vouched rather
than a colour (CIRISAgent#1203).
CIRISAgent — `SkillPreviewResponse.tools` names the wrapper pair, not the
declared tools; a person reviewing a third party's skill should see the tools
it declares.
CIRISAgent — a stable id on every refusal of the five skill routes: the 400s
for text it cannot parse and for a scan that did not clear the skill, the 404
of a removal, the 500s, and the 403 of the role check. Today each is a sentence,
so the client can say only that the AI assistant declined.
CIRISAgent — raise the 409 `import_skill` documents for a skill already
imported, or say in the preview that the name is held: today an import over a
held name writes over that skill's folder with no warning (§2.1).
CIRISAgent — say why a skill was not loaded in a member, not only in the English
`message` (`; not loaded: …`, ` (restart to activate)`).
CIRISClient — the gaps in §2.2.

**Open questions**, each with who decides:

1. *What does Edit First do?* Its label says the person can change the text
   before importing it. The button closes the paste door, and opening the door
   again empties the text (`closeImportDialog`, `openImportDialog`). The card
   models what the code does. Whether it should go back to the paste step with
   the text kept: **the owner decides**.
2. *Is an import over a held name confirmed, or refused?* Such an import cannot
   be undone (§2.1), which by L6 makes it a write that is confirmed, and the
   model cannot see the case. **The owner decides** whether the screen asks
   (it would need the held list's names beside the preview's `module_name`),
   **CIRISAgent** whether the route refuses it with its documented 409, and
   **CIRISConstitution** the reading of L6 for a write that replaces.
3. *Should the Studio draw the agent's warnings?* The check also answers
   `warnings` ("Description is recommended", "Instructions are empty"). The card
   draws its errors and not its warnings. **The owner decides.**
4. *Who vouches for a skill?* The verdict is the importing agent's own scan;
   CC 3.1.2 names CIRISVerify. **CIRISVerify and CIRISAgent decide**
   (CIRISAgent#1203).
5. *Who signs the skill's `admission:unit`?* The agent loads an imported
   skill only under a live `admission:unit` row naming the digest of the files
   it wrote (`unit_admission_refusal`, `skill_import.py:433-445`; CC 2.7.11),
   a row the namespace registry reserves to a person's key, with its signers
   and its confirm in the pinned model's `attest` cell
   (`packaging/model/transitions.json`). No act on
   this card signs one, and no other card does, so a `not_loaded` outcome for
   that reason has no next step here. Whether this screen offers the
   admission after an import, and at which scope: **the owner decides**, with
   **CIRISConstitution** for the reading of CC 2.7.11 for a skill the person
   imported themselves.
