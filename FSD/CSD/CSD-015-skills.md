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

The falsifiable claim: **a green "No security issues found. This skill looks
safe." means a verifier said so.** It fails on the attester half. The scan is run by the importing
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
    renders: "on green mobile.skill_security_safe, or mobile.skill_security_caution when the scan named something minor; on the error tone mobile.skill_security_danger or mobile.skill_security_blocked, or mobile.skill_scan_failed for a report that names nothing: the AI assistant couldn't read the text, so nothing was scanned and no counts are drawn; absent means false. On the paste door the verdict carries `skill_security_verdict` (`safe` / `blocked`) and a preview with no report renders `skill_scan_missing` as an error"
    tag: skill_security_verdict
  - ceg: x_private:security_critical_count
    use: display-only
    type: int
    example: 0
    renders: "the counter under mobile.skill_severity_critical in the security report"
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

**Every word of the screen is the bundle's**, on both doors and in the held
list (`mobile.skill_*`; `SkillStudioWordsTest` draws the Studio with a bundle
that has no Latin letter). What the scanner says is content and stays as it
came, in English: a finding's title, description, evidence and recommendation,
the errors a check names, and, under the page's own sentence, what the AI
assistant says is wrong with a text it can't read (a 4xx; nothing else says what
to mend). How bad a finding is and what kind of trick it is are the bundle's
words (`mobile.skill_severity_*`, `mobile.skill_finding_*`), and the report's
own English `summary` is not drawn, nor an exception's text or a status code.

```yaml csd:states
populated: {tag: state_skills_held_list, renders: "one row per skill the AI assistant carries (item_imported_skill_{module}), each with its remove button, above the editor. The block's own tag says it by its value, `populated`"}
empty:     {tag: skills_held_empty, renders: "This AI assistant has no imported skills. (mobile.skill_held_empty): drawn only after a list read that succeeded and listed no skill. The editor and the paste door are still offered"}
loading:   {tag: skills_held_loading, renders: "the held list's spinner, in place of the rows (SkillsHeld.kt:73). The screen asks as it opens, so it is what the list starts with"}
error:     {tag: skills_held_error, renders: "Couldn't read this and its second line (mobile.state_read_failed, mobile.state_read_failed_body), from ReadFailureBlock (SkillsHeld.kt:75): no answer, or a status with no reason id, never the empty sentence. The exception's own English and its status code are in the log, never here. The second line says to refresh, and the button under it does (btn_skills_held_refresh)"}
not_on_this_node: {tag: skills_held_not_on_this_node, renders: "This isn't available here. It belongs to an AI assistant, and this device runs without one. (mobile.state_not_on_this_node): a 404 from a host with no such route"}
refused:   {tag: state_skills_held_list__refused, renders: "the AI assistant is stopped by its owner: a 423 whose detail.kind says so, drawn with notice.stop.text. An ended session, an account below admin and the rate limiter are said the same way, each with its own sentence"}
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
(`NodeRoutes.baseFor`, `CIRISApiClient.kt:292`), each through `agentHttpClient`
(`CIRISApiClient.kt:273-278`). CIRISServer serves none of them itself: it has no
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
| 401 | not in the model: the session layer answers it (`SessionRetry`, `CIRISApiClient.kt:249-256`) | the shell's sign-in |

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
that is not safe and names no finding (`:539-564`). Nothing was scanned then, so
the report says that the skill couldn't be checked, gives no verdict on its
safety and draws none of the four counts (`verdictKey`, `SkillStudioScreen.kt`).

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
  # Which step of the Studio is drawn (SkillStudioScreenState, SkillStudioScreen.kt:131-213). `checking` is the
  # check of the draft: Checking, SecurityReview and CheckFailed are the check's states. The import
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
  # The editor's open dialog (SkillStudioDialogState).
  dialog:         {type: enum, values: [none, tool, param, env, tag], lives_while: "studio = editing"}
  tool_name:      {type: text, lives_while: "dialog = tool"}
  param_required: {type: bool, lives_while: "dialog = param"}
  env_required:   {type: bool, lives_while: "dialog = env"}
  # The paste door (SkillImportViewModel: showImportDialog, imported). `open` is the text and the review, which the
  # scan's answer tells apart; `loaded` and `not_loaded` are a skill its import made, by auto_loaded.
  door:           {type: enum, values: [closed, open, loaded, not_loaded]}
  # What the person pasted, and the address they gave. Opening the door empties both (SkillImportViewModel.kt:150-155).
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
  # The editor (EditingScreen, SkillStudioScreen.kt:216-375), with the held list as its first item.
  - {id: studio, primitive: CardShell, present: editing, was: skill_editing}
  # What the AI assistant carries (SkillsHeldSection, SkillsHeld.kt:50-110).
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
  # The removal's sheet (SkillRemovalSheet, SkillsHeld.kt:179-194): which skill, what changes, who acts.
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
  # The preview of the SKILL.md the draft makes (PreviewScreen, SkillStudioScreen.kt:377-483). Its Security tab says
  # that the scan runs before import; it shows no verdict.
  - {id: preview_tab, primitive: Choice, var: tab, present: "studio = preview", was: [tab_skill_md, tab_security]}
  # The check of the draft and its report (SecurityReviewScreen, SkillStudioScreen.kt:485-572): the summary, the four
  # counts (none for a text that couldn't be read) and one card per finding, drawn inside `populated`; the answer's
  # errors are rows of their own.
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
  - {id: check_error, primitive: ItemRow, of: check, per: error, present: "checked and check.errors", was: "row_skills_check_error.$n"}
  # The SKILL.md that was checked, which is what Import sends (L12).
  - {id: checked_text, primitive: FieldRow, of: check, present: checked}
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
  # The review: one card per part of the parse (what it is, what it can do, what it needs) and one for what is sent.
  - {id: review_card, primitive: CardShell, of: scan, per: card, present: reviewing, was: "card_$title"}
  - {id: verdict, primitive: FieldRow, of: scan, present: "reviewing and scan.report", was: skill_security_verdict}
  - {id: finding, primitive: ItemRow, of: scan, per: finding, present: "reviewing and scan.report and scan.findings", was: "skill_security_finding_$i"}
  # A preview that carried no report: an error, and Import blocked (SkillImportDialog.kt:434-442).
  - {id: scan_missing, primitive: FieldRow, of: scan, present: "reviewing and not scan.report", was: skill_scan_missing}
  # What Import sends (L12): the whole text that was scanned, and the address the person gave, if any (SkillFileCard,
  # SkillImportDialog.kt:497-523).
  - {id: sent_text, primitive: FieldRow, of: scan, present: reviewing}
  - {id: sent_address, primitive: FieldRow, of: scan, present: "reviewing and source_url != blank"}
  - {id: import_declined, primitive: FieldRow, present: "door = open and import_result = declined"}
  - {id: import_unknown, primitive: FieldRow, present: "door = open and import_result = unknown"}
  - {id: door_loaded, primitive: FieldRow, present: "door = loaded"}
  - {id: door_not_loaded, primitive: FieldRow, present: "door = not_loaded"}
```

```yaml csd:acts
acts:
  # The screen asks for the list when it opens (CIRISApp.kt:2826); not a press.
  - {id: entry, present: "held = idle", effect: [{ask: held}]}
  # The held list.
  - {id: paste, present: free, effect: [{set: {door: open}}], was: btn_skill_paste}
  # Refresh, under a list that couldn't be read. Not for a refusal or a host without the route: asking again changes nothing.
  - {id: held_refresh, present: "free and held = failed", effect: [{ask: held}]}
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
  - {id: tool_save, present: "dialog = tool", enabled: "tool_name != blank", reason: mobile.skill_error_tool_name, slots: [reason], effect: [{set: {dialog: none, tools: true}}], was: btn_save_tool}
  - {id: tool_cancel, present: "dialog = tool", effect: [{set: {dialog: none}}], was: btn_cancel_tool}
  - {id: add_param, present: "dialog = tool", effect: [{set: {dialog: param}}], was: btn_add_parameter}
  # Back to the tool the parameter is for, with all that was typed for it (dismissDialog); so does a tap outside.
  - {id: param_cancel, present: "dialog = param", effect: [{set: {dialog: tool}}], was: btn_cancel_param}
  - {id: env_cancel, present: "dialog = env", effect: [{set: {dialog: none}}], was: btn_cancel_env}
  - {id: tag_cancel, present: "dialog = tag", effect: [{set: {dialog: none}}], was: btn_cancel_tag}
  # The preview.
  - {id: preview_back, present: "studio = preview", effect: [{set: {studio: editing}}], was: btn_preview_back}
  - {id: copy_md, present: "studio = preview", effect: [], was: btn_copy_md}
  # "Check for Problems" asks the agent to check the draft.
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
  # Back, where the check or the import came to nothing, returns to the editor with the draft (NotDoneScreen,
  # SkillStudioScreen.kt:599-620).
  - {id: error_back, present: "check_off or studio = declined or studio = unknown", effect: [{set: {studio: editing}}, {drop: [check]}]}
  # Done after an import leaves the screen for Adapters (ImportSuccessScreen's onDone).
  - {id: studio_done, present: "studio = loaded or studio = not_loaded", effect: [{leave: true}], was: btn_import_done}
```

**What the model leaves out** (`CSD5.md` §6, and these):

* *Order and time.* Each read answers on its own, and a write answers in one
  step. In the Kotlin the paste door's Import is disabled and says "Creating your
  skill..." while the POST is out (`importing`), the Studio draws the same words
  over the whole screen with no tag, and the removal has no state of its own: the
  sheet closes at the press, and the rows' remove buttons stay enabled while the
  DELETE is out (the same skill's is not sent a second time). An import that ends
  after its door was closed, or after the screen was left, takes nobody's place:
  the held list is read again.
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
  `SkillDraft.validate()` (`models/SkillImport.kt:261-277`): with a blank name,
  description or instructions, a name with other letters than the agent takes, or
  a tool or variable that lacks a part, Preview stays on the editor and draws an
  untagged list of what is missing (`DraftProblemsCard`), in the bundle's words;
  the list follows the draft as it is mended. In the model Preview always opens
  the preview; the agent's check of the same draft is `check`.
* *Programs, variables and parameters.* Adding and removing a program, and
  editing and removing an environment variable or a tag, are untagged controls
  in the Kotlin, and so is removing a parameter inside the tool dialog. Saving a
  parameter, a variable or a tag is in the draft fence below.
* *The door's second close.* The arrow at the top of the review and of the
  outcome closes the door like `door_close` and carries no tag
  (`SkillImportDialog.kt:141-147`); a tap outside the door closes it too
  (`onDismissRequest`).
* *Adapters' Import skill.* The Adapters card opens this screen with the paste
  door already open (`CIRISApp.kt:2990-2996`). In the model that is `paste`.
* *`entry`.* It is the screen asking when it opens, not a press. The tag derived
  for it, `btn_skills_entry`, exists in no Kotlin and is never drawn.
* *The editor's own back.* `btn_skill_back` (`SkillStudioScreen.kt:245-262`) is
  the top bar's `navigationIcon`, which `ScreenTopBar` drops inside the shell
  (`ui/shell/ScreenTopBar.kt:84-107`), and this screen is always inside it
  (`CIRISApp.kt:6575-6601`). The shell's own arrow leaves the screen for
  Adapters (`CIRISApp.kt:6561`), as on every card, so the model has no act for
  it. The preview's and the report's arrows are steps inside the screen
  (`flowNavigationIcon`), drawn always: `preview_back`, `review_back`.
* *How the file is written.* Its head is YAML, so every value a person typed is
  written there as a string in quotes: a colon, a `#`, a line break or a bare
  number would otherwise mean something else, and the AI assistant couldn't read
  the file or dropped the rest of the line (`SkillFileTextTest`).
* *What the draft says and the file does not.* `SkillDraft.toSkillMd()`
  (`models/SkillImport.kt:195`) writes the names of the environment variables and
  no more of them, and not what a tool costs. What the editor asks for besides
  (a variable's description, whether it is required, its default; a tool's cost)
  reaches the AI assistant from no door. What is sent is drawn before Import, so
  the person can see that it is not there.
* *Whether the scan is any good.* That the scan's answer is drawn as it came is
  this card's; whether the scanner catches a given hostile skill is not (§5).

The old tags, and what CSD/5 derives for them (`check_csd5.py --tags CSD-015`
prints the same):

| derived (this model) | the Kotlin today |
|---|---|
| `card_skills_studio` | `skill_editing`: the editor's Scaffold (`SkillStudioScreen.kt:241`) |
| `card_skills_held_section` | `card_skills_held`: the section's column (`SkillsHeld.kt:61`) |
| `state_skills_held_list` (value: the state) | the same name, on the section's column (`SkillsHeld.kt:62`) |
| `state_skills_held_list__loading`, `__empty`, `__error`, `__not_on_this_node` | `skills_held_loading`, `skills_held_empty`, `skills_held_error`, `skills_held_not_on_this_node` (`SkillsHeld.kt:70-86`, the last two from `ReadFailureBlock(tagPrefix = "skills_held")`) |
| `state_skills_held_list__refused` | the same name (`SkillsHeld.kt:75`) |
| `state_skills_held_list__idle`, `__populated` | none |
| `row_skills_skill.<skill>`, `btn_skills_remove_open.<skill>` | `item_imported_skill_{module}` (`SkillsHeld.kt:92`), `btn_delete_skill_{module}` (`SkillImportDialog.kt:743`) |
| `sheet_skills_remove` and its slots | `sheet_skill_remove`, `skill_remove_fact_1` to `_3`, `skill_remove_note`, `btn_skill_remove_confirm`, `btn_skill_remove_cancel` (`ConfirmSheet(tagPrefix = "skill_remove")`) |
| `txt_skills_remove_declined`, `txt_skills_remove_unknown` | the same names, under the list (`SkillsHeld.kt:97-102`) |
| `btn_skills_held_refresh` | the same name, under the list's error (`SkillsHeld.kt:77`) |
| `btn_skills_paste`, `btn_skills_door_close`, `btn_skills_source_show`, `btn_skills_analyze`, `btn_skills_door_import`, `btn_skills_door_done` | `btn_skill_paste`, `btn_skill_import_close`, `btn_show_source_url`, `btn_skill_analyze`, `btn_skill_import_confirm`, `btn_skill_import_done` |
| `input_skills_paste_text`, `input_skills_source` | `input_skill_md`, `input_skill_source_url`, both with input sinks (`SkillImportDialog.kt:92`) |
| `state_skills_scan_state` (value: the state) | the same name, on the door's column until its import made a skill (`SkillImportDialog.kt:166-169`) |
| `state_skills_scan_state__error`, `__refused`, `__not_on_this_node` | the same names, on why there is no review, above Analyze (`SkillImportDialog.kt:293-303`) |
| `state_skills_scan_state__idle`, `__loading`, `__populated` | none |
| `card_skills_review_card.<card>` | `card_{title}`, built from the card's translated title (`SkillImportDialog.kt:623`) |
| `txt_skills_verdict`, `row_skills_finding.<finding>`, `txt_skills_scan_missing` | `skill_security_verdict` (value `safe` or `blocked`), `skill_security_finding_{i}`, `skill_scan_missing` (`SkillImportDialog.kt:434-452`) |
| `txt_skills_sent_text`, `txt_skills_sent_address`, `txt_skills_checked_text` | the same names, on the text and the address Import sends (`SkillFileCard`, `SkillImportDialog.kt:497-523`; from the review `:455`, from the Studio's report `SkillStudioScreen.kt:568`) |
| `btn_skills_edit_first` | the same name, on "Edit First" (`SkillImportDialog.kt:466-471`) |
| `txt_skills_import_declined`, `txt_skills_import_unknown`, `txt_skills_door_loaded`, `txt_skills_door_not_loaded` | the same names (`SkillImportDialog.kt:204-211`, above the button the import can be asked for again with; `:536-537`) |
| `card_skills_metadata`, `card_skills_tags`, `card_skills_tools_card`, `card_skills_env_card`, `card_skills_binaries_card`, `card_skills_instructions_card` | `card_metadata`, `chip_tags_container`, `card_tools`, `card_env_vars`, `card_binaries`, `card_instructions` |
| `input_skills_name`, `input_skills_description`, `input_skills_version`, `input_skills_instructions` | `input_skill_name`, `input_skill_description`, `input_skill_version`, `input_instructions_md` |
| `btn_skills_preview`, `btn_skills_add_tool`, `btn_skills_tools_add`, `btn_skills_add_env`, `btn_skills_category` | `btn_skill_preview`, `fab_add_tool`, `btn_add_tool`, `btn_add_env_var`, `chip_category` |
| `row_skills_tool.<tool>`, `btn_skills_tool_edit.<tool>`, `btn_skills_tool_delete.<tool>` | `item_tool_{index}`, `btn_edit_tool_{index}`, `btn_delete_tool_{index}` |
| `btn_skills_tag_open` | the same name, on "Add a tag" (`SkillStudioCards.kt:186`) |
| `card_skills_tool_dialog`, `input_skills_tool_name_field`, `input_skills_tool_description`, `input_skills_tool_cost`, `input_skills_tool_when`, `btn_skills_tool_save`, `btn_skills_tool_cancel`, `btn_skills_add_param` | `dialog_edit_tool`, `input_tool_name`, `input_tool_description`, `input_tool_cost`, `input_tool_when_to_use`, `btn_save_tool`, `btn_cancel_tool`, `btn_add_parameter` |
| `btn_skills_tool_save__reason` | the same name, above Save while the tool has no name (`SkillStudioDialogs.kt:246-255`) |
| `card_skills_param_dialog`, `input_skills_param_name`, `_type`, `_description`, `_default`, `opt_skills_param_required_box.<option>`, `btn_skills_param_cancel` | `dialog_edit_parameter`, `input_param_name`, `_type`, `_description`, `_default`, `checkbox_param_required`, `btn_cancel_param` |
| `card_skills_env_dialog`, `input_skills_env_name`, `_description`, `_default`, `opt_skills_env_required_box.<option>`, `btn_skills_env_cancel` | `dialog_edit_env_var`, `input_env_name`, `_description`, `_default`, `checkbox_env_required`, `btn_cancel_env` |
| `card_skills_tag_dialog`, `input_skills_tag_field`, `btn_skills_tag_cancel` | `dialog_add_tag`, `input_tag`, `btn_cancel_tag` |
| `opt_skills_preview_tab.md`, `opt_skills_preview_tab.security`, `btn_skills_preview_back`, `btn_skills_copy_md`, `btn_skills_import_now` | `tab_skill_md`, `tab_security`, `btn_preview_back`, `btn_copy_md`, `btn_import_now` |
| `state_skills_report__loading`, `state_skills_report__error` | `skill_loading`, `skill_error`: the Studio's full-screen Loading, and why there is no report (`SkillStudioScreen.kt:170`, `:593`) |
| `state_skills_report` (value: the state) | the same name, on the full-screen Loading, the report and the screen that says why there is none (`SkillStudioScreen.kt:171`, `:495`, `:591`) |
| `state_skills_report__refused`, `__not_on_this_node` | the same names (`SkillStudioScreen.kt:594`) |
| `state_skills_report__populated` | none |
| `row_skills_check_error.<error>` | `row_skills_check_error.{n}`, by its place in the answer (`SkillStudioScreen.kt:558`) |
| `btn_skills_review_back`, `btn_skills_review_cancel`, `btn_skills_confirm_import` | `btn_security_back`, `btn_cancel_import`, `btn_confirm_import` |
| `btn_skills_error_back` | the same name, on Back (`SkillStudioScreen.kt:612-617`) |
| `txt_skills_studio_loaded`, `txt_skills_studio_not_loaded`, `txt_skills_studio_declined`, `txt_skills_studio_unknown` | the same names (`SkillStudioScreen.kt:637-648`, `:205-210`) |
| `btn_skills_studio_done` | `btn_import_done` (`SkillStudioScreen.kt:658`) |

**The three Saves are a draft.** Saving a parameter, an environment variable or
a tag is disabled until its dialog holds what it needs (`btn_save_param`,
`btn_save_env`, `btn_add_tag`: `SkillStudioDialogs.kt:435-436`, `:539-540`,
`:587-588`), and L5 asks that a disabled Action draws why. The bundle has no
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
  # ParameterListItem (SkillStudioDialogs.kt:293), inside the tool dialog.
  - {id: param, primitive: ItemRow, per: param, present: "dialog = tool and params", was: "item_param_$index"}
  # EnvVarListItem (SkillStudioCards.kt:403), on the variables card.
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

Nowhere that is known. A place where the Kotlin does something other than what
§2 and §2.1 say stands here as an entry, checked against the tree by
`packaging/check_csd_code_gaps.py`, and is deleted in the commit that closes it.

```yaml csd:code_gaps
[]
```

## 3. Contracts (who)

Rows generated by `python3 packaging/check_csd_routes.py --print CSD-015` and annotated. All five routes are the agent's (`routes/system/skill_import.py`, mounted under `/system`, `routes/system/__init__.py:39`, `:59`), and every one of them needs ADMIN (`AuthAdminDep`, `skill_import.py:31`). Line numbers are CIRISAgent v3.0.13 (`bd6021b`).

| value | endpoint | owner | state |
|---|---|---|---|
| validate + scan a draft | `POST /v1/system/adapters/import-skill/validate` | CIRISAgent (`validate_skill`, `skill_import.py:510-619`) | live — `validateSkill` (`CIRISApiClient.kt`), `SkillStudioViewModel.kt:415`. Response `SkillValidateResponse` (`:105`): `valid`, `errors[]`, `warnings[]`, `security` (required), `preview?`; parsed by `SkillImportWire`. A draft the agent cannot parse is a 200 with `valid: false` and a report that is not safe (`:539-564`). The Studio draws `security` and `errors`; `warnings` are open (§5, question 3). `preview` is null unless the draft has no error and the scan cleared it, and that is an answer like any other |
| preview a pasted SKILL.md | `POST /v1/system/adapters/import-skill/preview` | CIRISAgent (`preview_skill_import`, `:474-507`) | live — `previewSkillImport`, `SkillImportViewModel.kt:191`. Response `SkillPreviewResponse` (`:79`) INCLUDING `security`, which the client parses, so the paste door shows the scan beside the tools and requirements. Text the agent cannot parse is a 400 with the parser's sentence (`:496`) |
| import it | `POST /v1/system/adapters/import-skill` | CIRISAgent (`import_skill`, `:622-704`) | live — `importSkill`, from both doors (`SkillImportViewModel.kt:216`, `SkillStudioViewModel.kt:439`). The agent re-scans and answers **400** with `{message, findings[]}` when `safe_to_import` is false (`:658-669`); the client refuses the same before asking (`importAllowed()`), so the 400 is the backstop, not the UX. Request `SkillImportRequest` (`:39`); the client sends `skill_md_content`, `source_url?`, `auto_load: true`. The answer says `auto_loaded` and, in English, why a skill was not loaded (`:692-702`). The 409 the route documents for a skill already imported is never raised: an import over a held name writes over its folder (§2.1) |
| what is already imported | `GET /v1/system/adapters/imported-skills` | CIRISAgent (`list_imported_skills`, `:707-759`) | live — `listImportedSkills`, `SkillImportViewModel.kt:139`, drawn by `SkillsHeldSection`. `ImportedSkillsListResponse` `{skills[], total}` (`:144`); `ImportedSkillInfo` (`:131`) maps field-for-field to `ImportedSkillData`. It scans `~/ciris/adapters/imported_*/manifest.json` with `metadata.imported_from == "openclaw"`, so a skill imported by another path is invisible here |
| remove one | `DELETE /v1/system/adapters/imported-skills/{module_name}` | CIRISAgent (`delete_imported_skill`, `:762-806`) | live — `deleteImportedSkill`, `SkillImportViewModel.kt:257`, behind the ConfirmSheet. 404 `Imported skill '…' not found` when the name is not `imported_*` or the folder is gone (`:787`); 500 when `rmtree` fails (`:800`); the client RAISES rather than returning `false`; the screen says under the list that it was declined, or that it isn't known, and reads the list again |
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
wrapper tools, and the declared ones appear only in the whole text under it and
on the Studio's per-tool cards. `SkillImportResponse.tools_created` (`:682`) is the same pair.
`instructions_preview` is the first 500 characters of the instructions (`:430`).
The review does not draw them: it draws the text it sends, whole.
`SkillImportWire` parses every field of all four response models.

**Whether an imported skill's tools ask first is not said.** The review used to
carry a card that said "Yes, imported skills always ask permission first" and
that the AI assistant "needs to be fairly sure". No answer says either, and the
agent's import writes a skill's tools with no `dma_guidance` at all
(`_write_services`, `services/skill_import/converter.py`, CIRISAgent 3.1.1), so
that card is gone and nothing stands in its place (§5, question 6).

**Wrong owner, stated plainly.** CC 3.1.2 assigns `provenance:skill_import:*`
to the `attestation` component, repo CIRISVerify. The scan that produces the
verdict this screen renders runs inside CIRISAgent. That is not a client bug,
but it is the reason the client has no attester to show, and a CSD that
rendered "This skill looks safe" without saying so would be asserting a verification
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
`btn_copy_md` (puts the SKILL.md on the clipboard) →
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
report with no verdict and of a preview with no report (§1). `SkillsPageTest`
drives the held list, the paste door and the Studio through the real client over
a scripted AI assistant, one test per outcome of each read and each write, and
`SkillStudioWordsTest` reads every step and dialog of the Studio for a word
written in code.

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

**What a flow can drive.** The held list, the removal, the paste door and the
Studio. The type of a tool's parameter (`input_param_type`) and the category
(`chip_category`) are lists (`SkillMenuField`): a press opens them, their entries
carry no tag, and a flow picks by clearing the same tag and typing the value
(`integer`, `automation`) into it.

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
CIRISAgent — say in the preview whether an imported skill's tools ask before they
act: the import writes none of the guidance that would hold them back (§3).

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
6. *Does the review say whether the skill's tools ask first?* It said that they
   always do, which nothing the agent answers bears out (§3), so it says nothing
   now. Whether it should warn that they may act without asking: **the owner
   decides**, once **CIRISAgent** says what holds for a tool without guidance.
