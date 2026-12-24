# CSD-026 — Interface (how this device draws the agent)

**CSD**: CSD-026 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, "This node"
**Flow**: unwritten — the tags below are the contract the flow will drive
**Built**: `ui/screens/VizSettingsScreen.kt`; `SettingsViewModel` (`cellVizConfig`, `cellVizSaveError`, `updateCellVizConfig`, `resetCellVizConfig`); `ui/screens/graph/CellVizConfigStore.kt` and `CellVizConfig.sanitized`; tested by `CellVizConfigStoreTest` and `CellVizConfigWriteFailureTest`

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can tune how the living visualization of the AI assistant's chat
(the cell) behaves on THIS device, and what they set stays on this device.**

Every other card on this shelf is about a node or an AI assistant. This one is
about one device's app. Twenty-three controls over `CellVizConfig` (eighteen
sliders and five steppers: rotation and breathing, the membrane and its
openings, adapter ports, memory motes, the nucleus), kept in this device's
`SecureStorage` under `viz_config_*` keys and read back when the app starts.
`CellVizConfig` has thirty fields; the other seven (the three bus-arc widths,
the memory query period, and the gratitude and caught-bubble limits) are kept
and not offered (`CellVizConfigStoreTest`, `intentionallyHidden`). No route, no
attestation, no cohort scope. That is not a gap; it is the correct answer for
a device preference, and this CSD exists partly to say so explicitly so nobody
"fixes" it by syncing it.

One value leaves the device as part of a question, never as a setting: the
memory window (`memoryLoadWindowHours`) is the `hours` of the timeline read the
cell makes to the node this app is set to (§3). The page's line under the
header says nothing here is sent anywhere, which overclaims for that one value
(`locality-overclaims`; §6, question 3).

## 2. Surface (what)

```yaml csd:surface
surface: client-interface
screen: VizSettings
exit: "back, from the shell's arrow (btn_nav_back) or the system back, to the page it was opened from: Me › Preferences, or Settings from its Visualization card (CSD-022). Today both go to Settings (back-lands-on-settings)"
```

Under the destinations shell, which every person's app draws (CSD-149),
`nav_map` derives `destination_me -> nav_me_preferences ->
nav_epistemic_client_interface` (Me › Preferences › Interface). Settings'
Visualization card, `btn_viz_settings` (CSD-022), is a second door. Both are
drawn only where an AI assistant is attached: Preferences drops the card on a
device without one (`ShellEntry.cards(hasAgent)`; `ClientInterface` is in
`ShellEntry.ME_PREFERENCES`'s agent-only set), and Settings draws its door only on the
assistant's plane (`SettingsPlanes.showsAgentPlane`). Without an AI assistant
the page is not reachable, which is right: the cell is drawn only in the
assistant's chat. The row says Interface (`nav.surface.client_interface`); the
page it opens, and Settings' door, say Visualization
(`mobile.viz_settings_title`).

The page is always drawn inside the shell, which draws its title and the back
arrow (`btn_nav_back`). The screen's own arrow, `btn_back`, is never drawn:
`ScreenTopBar` drops `navigationIcon` inside the shell (`LocalInsideShell`).

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:viz_rotation_deg_per_sec
    use: read
    type: float
    example: 6.0
    renders: "Rotation speed — 6.0 °/sec, a slider from 0.0 to 45.0, the bounds `CellVizConfig.sanitized` holds it to"
    tag: viz_settings_rotationDegPerSec
  - ceg: x_private:viz_membrane_radius_fraction
    use: read
    type: float
    example: 0.26
    renders: "Membrane radius fraction — 0.26, a slider from 0.15 to 0.48"
    tag: viz_settings_membraneRadiusFraction
  - ceg: x_private:viz_min_openings
    use: read
    type: int
    example: 3
    renders: "Min openings — 3, between a - and a + (the row's own `_minus` and `_plus`), its range 0..8 printed under the name"
    tag: viz_settings_minOpenings
  - ceg: x_private:viz_max_openings
    use: read
    type: int
    example: 5
    renders: "Max openings — 5; never below Min openings, though its printed range says 0..8"
    tag: viz_settings_maxOpenings
  - ceg: x_private:viz_max_memory_motes
    use: read
    type: int
    example: 200
    renders: "Max memory motes — 200, in steps of 10 from 0 to 500"
    tag: viz_settings_maxMemoryMotes
  - ceg: x_private:viz_memory_load_window_hours
    use: read
    type: int
    example: 24
    renders: "Memory load window — 24 h, from 1 to 168. This one is NOT purely cosmetic: it is the `hours` of the timeline read the cell makes (§3)."
    tag: viz_settings_memoryLoadWindowHours
  - ceg: x_private:viz_breathe_period_sec
    use: read
    type: float
    example: 6.0
    renders: "Breathing period — 6.0 s, a slider from 2.0 to 30.0"
    tag: viz_settings_breathePeriodSec
  - ceg: x_private:viz_config_persisted
    use: display-only
    type: bool
    example: true
    renders: "'These settings are kept on this device only. Nothing here is sent anywhere or seen by anyone else.' — under the header. `CellVizConfigStore` writes `viz_config_<field>` to SecureStorage field by field, so a value that cannot be read back is its default and the others keep theirs."
    tag: viz_settings_locality_note
```

**Every field is `x_private:` and that is the finding, not an omission.** There
is no CEG family for a device's rendering preferences, and there should not be
— a CEG row is a claim addressed to somebody. The one field worth a second
look is `viz_settings_memoryLoadWindowHours`, which sets the `hours` parameter
on a real memory read; it is a preference that changes what is fetched.

```yaml csd:states
populated: {tag: viz_settings_list, renders: "the page: what it tunes, the line that says it is kept on this device, then the five groups of controls (Rotation & rhythm, Membrane & openings, Adapter ports, Memory & performance, Nucleus), each drawing the value this device holds, then Reset to defaults"}
empty:     {tag: "proposed:card_client_interface_page", renders: "not reachable: every setting always has a value, its default until the person moves it, so the page is never without one. Declared rather than omitted"}
loading:   {tag: "proposed:card_client_interface_page", renders: "not reachable: the values are the app's own (SettingsViewModel, made once for the app), filled from this device's storage when the app starts, so the page draws them at once"}
error:     {tag: viz_settings_error, renders: "a write that did not stick: 'Some changes didn't save on this device (…). They'll go back to their previous values next time the app starts.' A value that cannot be read back at the start is its default, by design (§6, item 3)"}
```

### 2.1 The screen as a function of its inputs (CSD/5)

**Where the screen begins, and what was read.** The values are the app's own:
`SettingsViewModel` is made once for the app (CIRISApp.kt, `viewModel {
SettingsViewModel(...) }`), and its `init` reads them from this device's
storage (`loadDisplaySettings`, `CellVizConfigStore.load`), a key that is
missing or cannot be read being its default. So the page draws them at once
and asks nothing: it has no StateBlock and no loading. Every write is this
device's (`via: local`) and signs no row. Each move of a slider and each press
of a step writes every kept value (`CellVizConfigStore.save`, all thirty keys)
and the page says when one did not stick (`unsaved`, `viz_settings_error`); the
next write that sticks takes the line away. Reset to defaults removes every
kept value, and what was set before is kept nowhere, so it is `way_back: none`
and is asked first, CC's ruling for a write that signs no row and cannot be
undone (`reset-in-one-tap`). The one read the card adds is whether the
assistant's chat draws the cell on this device at all (`drawn`); the screen
does not read it today (`tunes-what-is-not-drawn`).

What the model leaves out, said here so nobody reads it in. A slider is an
Action: each move is a press that writes, because CSD/5 has no continuous
control and a Choice may not write. The values themselves are not modelled, so
neither is a step greyed at the end of its range (`step-at-bound-no-reason`) or
a maximum held to its minimum (`paired-range-drawn-wide`). `unsaved` starts
false at each visit; in the app the line belongs to the app's view model and
outlives a visit, which is right, because the device still holds the older
values. Nothing here was observed on a node or a device (§5).

```yaml csd:inputs
context: []
local:
  # The last write to this device's storage did not stick (`cellVizSaveError`): a save that reported a key it could not
  # write, or a reset that could not remove one. The next write that sticks takes it away.
  unsaved: {type: bool}
reads:
  # Whether the AI assistant's chat draws the cell on this device, the thing every control here tunes: the live
  # background is on (`liveBackgroundEnabled`), this device passes the probe (`probeCellVizCapability`) and the classic
  # view is not forced (`forceClassicViz`); InteractScreen draws CellVisualization only then. All three are this
  # device's own and no route answers them; the screen reads none of them today.
  drawn:
    via: none
    gap: tunes-what-is-not-drawn
    of: []
    carries:
      cell: {type: bool, facet: data}
writes:
  # Each move writes every value this device keeps for the cell to its own storage (`CellVizConfigStore.save`).
  save:  {via: local, sends: [], row: null, confirm: false}
  # Reset to defaults: every kept value is removed (`CellVizConfigStore.clear`) and the defaults are drawn.
  reset: {via: local, sends: [], row: null, way_back: none, confirm: true}
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/VizSettingsScreen.kt
instances:
  # The page: what it tunes, then the five groups of controls, then Reset to defaults.
  - {id: page, primitive: CardShell, was: viz_settings_list}
  # "These settings are kept on this device only. ..." (mobile.viz_settings_locality_note), under the header.
  - {id: locality, primitive: FieldRow, was: viz_settings_locality_note}
  # "Some changes didn't save on this device (...). They'll go back to their previous values next time the app starts."
  - {id: unsaved, primitive: FieldRow, present: unsaved, was: viz_settings_error}
  # That this device draws the classic view in the AI assistant's chat (or none), so nothing here changes what is drawn.
  - {id: no_effect, primitive: FieldRow, of: drawn, present: "drawn = ok and not drawn.cell"}
  # A whole-number setting: its name, its range, and its value between - and +.
  - id: stepper
    primitive: FieldRow
    per: setting
    was: [viz_settings_minOpenings, viz_settings_maxOpenings, viz_settings_maxMemoryMotes, viz_settings_moteBirthMs,
          viz_settings_memoryLoadWindowHours]
  # "Reset to defaults?": every value on this page goes back to its default, and what was set is not kept anywhere.
  - id: reset
    primitive: ConfirmSheet
    shows: []
    confirm:
      - issue: reset
        on_ok:   [{set: {unsaved: false}}]
        on_fail: [{set: {unsaved: true}}]
```

```yaml csd:acts
acts:
  # Opening the page asks whether the chat draws the cell here (gap tunes-what-is-not-drawn). Not a control.
  - {id: entry, present: "drawn = idle", effect: [{ask: drawn}]}
  # A slider. Each move writes the new value, and every other kept value, to this device's storage.
  - id: slider
    per: setting
    was: [viz_settings_rotationDegPerSec, viz_settings_breathePeriodSec, viz_settings_breatheScaleAmp,
          viz_settings_membraneRadiusFraction, viz_settings_openingGrowSec, viz_settings_openingShrinkSec,
          viz_settings_openingStableMinSec, viz_settings_openingStableMaxSec, viz_settings_openingMinWidthDeg,
          viz_settings_openingMaxWidthDeg, viz_settings_openingDriftMaxDegPerSec, viz_settings_portRadiusPx,
          viz_settings_portSegmentMarginDeg, viz_settings_portInactiveAlpha, viz_settings_moteRadiusPx,
          viz_settings_moteDriftAmpPx, viz_settings_moteDriftPeriodSec, viz_settings_nucleusRadiusFraction]
    effect:
      - issue: save
        on_ok:   [{set: {unsaved: false}}]
        on_fail: [{set: {unsaved: true}}]
  # A step's -, one step down (ten for the motes, a hundred milliseconds for a mote's birth), and its +, one step up.
  - id: step_down
    per: setting
    was: [viz_settings_minOpenings_minus, viz_settings_maxOpenings_minus, viz_settings_maxMemoryMotes_minus,
          viz_settings_moteBirthMs_minus, viz_settings_memoryLoadWindowHours_minus]
    effect:
      - issue: save
        on_ok:   [{set: {unsaved: false}}]
        on_fail: [{set: {unsaved: true}}]
  - id: step_up
    per: setting
    was: [viz_settings_minOpenings_plus, viz_settings_maxOpenings_plus, viz_settings_maxMemoryMotes_plus,
          viz_settings_moteBirthMs_plus, viz_settings_memoryLoadWindowHours_plus]
    effect:
      - issue: save
        on_ok:   [{set: {unsaved: false}}]
        on_fail: [{set: {unsaved: true}}]
  # Reset to defaults asks first (sheet `reset`; gap reset-in-one-tap).
  - {id: reset, effect: [{open: reset}], was: viz_settings_reset}
  # The shell's back arrow (btn_nav_back) and the system back (exit:).
  - {id: back, effect: [{leave: true}]}
```

**Where the code differs.** Each entry below is a reading of the client's
source today. In short: the page tunes a cell some devices never draw and says
nothing about it; Reset erases in one press and does not say when it failed;
a step at its end is greyed with no reason, and three maxima are drawn with a
range they cannot take; the saves of quick moves are not ordered on Android;
the page's words other than its title, its locality line and its save line are
English written in code, and the save line's detail is too; the locality line
overclaims; and back always goes to Settings.

```yaml csd:code_gaps
- id: tunes-what-is-not-drawn
  card: 'the page asks whether the AI assistant''s chat draws the cell on this device (read `drawn`: the live background is on, the device passes the probe, the classic view is not forced) and, where it does not, says that nothing here changes what is drawn (txt_client_interface_no_effect)'
  code: 'the screen reads none of the three. On a phone the probe turns down (CellVizCapability.android.kt, .ios.kt: a 32-bit Android, or too little memory), with Force classic view on, or with the live background off, InteractScreen draws LiveGraphBackground, which takes no CellVizConfig, or nothing, and every control here moves a number that changes nothing seen'
  issue: 'CIRISClient#703'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/VizSettingsScreen.kt
  open_until: 'txt_client_interface_no_effect'
- id: reset-in-one-tap
  card: 'Reset to defaults asks first (sheet_client_interface_reset): every kept value is removed and what was set is kept nowhere, so it is a write that signs no row and has no way back (L6)'
  code: 'viz_settings_reset calls resetCellVizConfig at once, from its onClick and from its test handler: one press, or a slip, erases every value set on this page with no question and no undo'
  issue: 'CIRISClient#703'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/VizSettingsScreen.kt
  open_while: 'testableClickable\("viz_settings_reset"\) \{ viewModel\.resetCellVizConfig\(\) \}'
- id: reset-outcome-not-said
  card: 'a reset says its outcome as a save does: when every kept value was removed the line that says a change did not save goes, and when one could not be removed that line is drawn (unsaved)'
  code: 'resetCellVizConfig calls CellVizConfigStore.clear as a bare statement, and clear ignores the Result of each delete (CellVizConfigStore.kt): a value this device could not remove is said nowhere, the page draws the default, and the old value is back at the next start. Neither path touches cellVizSaveError, so a line left by an earlier save outlives the reset that made it untrue'
  issue: 'CIRISClient#703'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SettingsViewModel.kt
  open_while: '^\s*CellVizConfigStore\.clear\(secureStorage\)\s*$'
- id: step-at-bound-no-reason
  card: 'a step that cannot go further is drawn disabled and says why, that the value is at the end of its range (L5)'
  code: 'StepperButton dims itself at the end of the range (enabled = value > min, value < max) and draws no reason. It does not pass enabled to testableClickable, so the dimmed step stays clickable and is announced as enabled: a press does nothing, and /click answers as if it pressed (TestAutomation.kt, testableClickable). The bundle has no sentence for the reason (section 6, item 7), and the model does not follow the values, so it draws each step enabled'
  issue: 'CIRISClient#703'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/VizSettingsScreen.kt
  open_while: 'private fun StepperButton\(\s*tag: String,\s*label: String,\s*enabled: Boolean,\s*onClick: \(\) -> Unit,\s*\)'
- id: paired-range-drawn-wide
  card: 'a control''s range is the range its value can take: Max openings starts at Min openings, Opening stable max at Opening stable min, Opening max width at Opening min width'
  code: 'the three are drawn from a fixed bottom (min = 0, 0.2f and 1f) while CellVizConfig.sanitized raises each to its partner, so a press of Max openings - at Min openings, or a drag of either other maximum below its minimum, writes every kept value and leaves the value where it was, with nothing said; the printed range (0..8 for Max openings) says otherwise'
  issue: 'CIRISClient#703'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/VizSettingsScreen.kt
  open_while: 'value = config\.maxOpenings,\s*\n\s*min = 0,|value = config\.openingStableMaxSec,\s*\n\s*min = 0\.2f,|value = config\.openingMaxWidthDeg,\s*\n\s*min = 1f,'
- id: saves-race
  card: 'what the page draws after the last move is what this device keeps, and what the next start draws'
  code: 'each move of a slider launches its own save of all thirty keys (updateCellVizConfig, viewModelScope.launch) and nothing orders them. On Android each key is written on the IO pool (SecureStorage.android.kt, withContext(Dispatchers.IO)), so the saves of two moves can interleave key by key and an earlier position can be the one kept; the save line then says what the last save to finish found. Read in source, not observed'
  issue: 'CIRISClient#703'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SettingsViewModel.kt
  open_while: 'viewModelScope\.launch \{\s*\n\s*try \{\s*\n\s*val failed = CellVizConfigStore\.save\(secureStorage, sanitized\)'
- id: save-line-english
  card: 'the line that says a change did not save is in the person''s language whole, and counts what this page offers'
  code: 'its {what} is English written in the view model: n of 30 settings (CellVizConfigStore.ALL_KEYS, which counts the seven values the page does not offer), or an exception''s message, or unknown error'
  issue: 'CIRISClient#703'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SettingsViewModel.kt
  open_while: '_cellVizSaveError\.value = "\$\{failed\.size\} of |_cellVizSaveError\.value = e\.message \?: "unknown error"'
- id: labels-english
  card: 'every word the page draws is a bundle string, in the person''s language'
  code: 'only the title, the locality line and the save line are; the header (Cell visualization tuning and its paragraph), the five group titles, the 23 control names, their units and Reset to defaults are English written in VizSettingsScreen.kt, in an app that keeps 29 bundles at parity'
  issue: 'CIRISClient#703'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/VizSettingsScreen.kt
  open_while: 'label = "[A-Z]|SectionCard\(title = "|Text\("Reset to defaults"\)|text = "Cell visualization tuning"'
- id: locality-overclaims
  card: 'the line under the header is true of every value on the page: nothing here leaves this device, or the line says what does (section 6, question 3)'
  code: 'mobile.viz_settings_locality_note says nothing here is sent anywhere or seen by anyone else, while the memory window is sent as the hours of the timeline read the cell makes to the node this app is set to (CellVisualization.kt, getGraphData)'
  issue: 'CIRISClient#703'
  where: client/shared/src/desktopMain/resources/localization/en.json
  open_while: 'Nothing here is sent anywhere or seen by anyone else'
- id: back-lands-on-settings
  card: 'back, from the shell''s arrow and from the system back alike, returns to the page the person opened this one from (exit:): Me › Preferences, or Settings from its Visualization card'
  code: 'both back maps in CIRISApp.kt send Screen.VizSettings to Screen.Settings, the shell''s before its own rule is asked (destinationsBack, ShellDestination.kt: a card goes back to the page that opened it), so from Me › Preferences › Interface back lands on the AI assistant''s settings, a page the person did not come from, and the Preferences list is skipped'
  issue: 'CIRISClient#703'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 'Screen\.VizSettings -> Screen\.Settings'
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| every control | — | **device** (`SecureStorage`, `viz_config_*`) | live, no route: `CellVizConfigStore` (`ALL_KEYS`, thirty keys; `load`, `save` through `saveWith`, `clear`), read when the app starts by `SettingsViewModel.loadDisplaySettings` |
| the thing being tuned | `GET /v1/memory/timeline?hours=…` | **both** | live, and not called by this screen: the cell in the AI assistant's chat calls it (`CellVisualization.kt`, `getGraphData(hours = cfg.memoryLoadWindowHours, limit = cfg.maxMemoryMotes)`, through `CIRISApiClient.getGraphData`). Node: CIRISServer v0.7.5 `src/memory_api.rs` `get_timeline` (operator-gated; `hours` defaults to 24 and is at least 1; it takes no `limit`, so the client trims the answer). Agent: CIRISAgent 3.0.13 `ciris_engine/logic/adapters/api/routes/memory.py` `get_timeline`. Read in source, not observed |
| a failed persist | — | **this repo** | **live** for a save: `CellVizConfigStore.saveWith` returns the keys that did not persist (best effort per key), `SettingsViewModel.cellVizSaveError` carries it, and the screen draws `viz_settings_error` (`CellVizConfigWriteFailureTest`). Not for a reset (`reset-outcome-not-said`) |

No node or agent route backs this screen. That is the whole contract.

**Where the window is read.** `viz_settings_memoryLoadWindowHours` is used in
`CellVisualization.kt` (`hours = cfg.memoryLoadWindowHours`, in the effect keyed
on it and on `cfg.maxMemoryMotes`). `LiveGraphBackground.kt`, the classic view,
asks with `hours = 24` and `limit = 200` written in and takes no config.
`InteractScreen.kt` draws one or the other (`useCellViz`), so a flow that moves
the slider and asserts the background changed asserts nothing on a device that
draws the classic view (`tunes-what-is-not-drawn`).

## 4. Flow (how)

With an AI assistant attached, open Me › Preferences › Interface
(`destination_me`, `nav_me_preferences`, `nav_epistemic_client_interface`).

```yaml
expect:
  state: populated
  count: {of: "viz_settings_*", min: 23}
```

Press `viz_settings_minOpenings_plus` once, from the default (3).

```yaml
expect:
  visible: [viz_settings_minOpenings_plus, viz_settings_minOpenings_minus]
  number: {viz_settings_minOpenings: {min: 0, max: 8}}
```

Restart the app and reopen.

```yaml
expect:
  number: {viz_settings_minOpenings: {eq: 4}}
```

The restart assertion is the only one that tests what this screen is for.

## 5. QA plan

**Observed.** Nothing: no node and no device was run for this card. Everything
in it is read from source: this client tree, and the read-only checkouts of
CIRISServer v0.7.5 and CIRISAgent 3.0.13.

**Platforms.** All five, and the persistence assertion matters per platform:
`SecureStorage` is a different implementation on each (the Keychain on iOS,
EncryptedSharedPreferences on Android, an encrypted preferences node on a
computer, localStorage on the web), and the field-by-field write is exactly
the thing that fails differently on each one. On Android the saves of quick
moves are not ordered (`saves-race`), so a flow there should move a control
once and wait before it restarts.

**The device must draw the cell.** On a phone the probe turns down, or with
Force classic view on, every control here changes nothing drawn
(`tunes-what-is-not-drawn`); a run should say which view its device draws.

**Not tested here.** The visual result. A control changing a number is
drivable; whether the membrane looks right is not, and this CSD does not
pretend otherwise. Reset is not run on a developer's device: it erases what
was set there, in one press today (`reset-in-one-tap`).

## 6. Card vs API vs CC — the delta

1. **Whose setting is it? The PERSON's, on this DEVICE** — the only card in
   this area of which that is true. The Locked Spec put it under "This node";
   the shells moved it to Me › Preferences (CSD-149) and, in the grid, to
   Devices & keys, which fits better: it is this app's interface, not a node's.
2. **Only where an AI assistant is attached, at every door — closed.** The cell
   is drawn only in the assistant's chat (`InteractScreen`), so without an
   assistant there is nothing to tune and the page is not reachable (§2).
   `switch_live_background` sits in the device-preferences section of Settings
   and is drawn without an assistant too: a harmless, inert switch.
3. **Write failures are shown, for a save — closed (§3).** A slider that does
   not persist would look identical to one that does until the next launch, so
   `CellVizConfigStore` surfaces a write failure and the screen draws it. A
   reset's failure is not said (`reset-outcome-not-said`). A value that cannot
   be read back at the start is its default, and the others keep theirs: by
   design, kept from the first version of this card.
4. **Title localized — closed** (`mobile.viz_settings_title`), with the locality
   line and the save line. The rest of the page is English written in code
   (`labels-english`), and so is the save line's detail (`save-line-english`).
5. **CC: nothing to bind, deliberately.** No family, no scope, no attester. A
   device preference is not a claim. This is the one card in this area where
   "no CEG binding" is the correct answer rather than a gap, and the
   `viz_settings_locality_note` field exists to make the screen say so.
6. **The locality line overclaims for one value** (`locality-overclaims`): the
   memory window is sent, as a question's `hours`, to the node this app is set
   to (§1, §3). Question 3 below.
7. **Words the bundle does not have yet.** A reason for a step at the end of
   its range (`step-at-bound-no-reason`); the line that says this device draws
   the classic view, so nothing here changes what is drawn (`no_effect`); and
   the reset sheet's title, its fact and its two buttons (`reset`). Each comes
   through the translate lane with the code that draws it.

**Open questions.** Each stays open until the one named answers it.

1. **Is Reset a write with no way back?** As modelled it is, so it is asked
   first (L6, CC's ruling for a write that signs no row and cannot be undone).
   An undo, keeping the previous values until the person leaves the page,
   would give it a way back and make one press enough. Decides: the client
   lead.
2. **On a device that does not draw the cell, should the page say so, or not
   be offered?** As modelled it says so (`no_effect`), because the person may
   turn Force classic view off or the live background on. Hiding the doors, as
   they are hidden without an AI assistant, is the other answer. Decides: the
   client lead.
3. **The locality line, or the window?** Either the line names the memory
   window as the one value that goes to the node this app is set to, or the
   cell stops sending it (reads a fixed window and trims on the device, as it
   already trims to `maxMemoryMotes`). The line must be true either way.
   Decides: the client lead.
