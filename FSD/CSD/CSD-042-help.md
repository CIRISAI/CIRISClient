# CSD-042 — Help (More › help)

**CSD**: CSD-042 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, wave 1
**Flow**: unwritten — the tags below are the contract the flow will drive

```yaml csd:stage
stage: sketched
owner: CIRISClient
```

## 1. Mission (why)

**A person can find out what this thing is, what it keeps, what it cannot do, and
who to ask — from any screen, on any build, whether or not anything is
reachable.**

Serves **CC 1.15.4** (Incompleteness Awareness), whose third bullet is the one a
help surface is accountable to: *"Transparent Signalling: Clearly communicate
uncertainty and reasons for deferral."* CC 7.1.1 repeats it as a duty —
*"communicate limits"* — and because `capacity:incompleteness_awareness` is one
of the five factors and `capacity:composite` is their **minimum** (CC 3.1.8.1), a
surface that hides its limits caps the whole composite. Help is where the limits
are said out loud.

It is also the only card in the app that must work when **nothing** works, which
is why it is its own instrument rather than a section of Account.

## 2. Surface (what)

```yaml csd:surface
surface: help
screen: Help
```

`nav_map` derives `destination_more -> nav_more_help`: the row's only card,
which it opens (CSD-149 §2.11).

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:help_section_id
    use: display-only
    type: "enum[getting_started,features,settings,privacy,troubleshooting]"
    example: "privacy"
    renders: "an expandable card per section, titled from mobile.help_section_<id>"
    tag: "item_help_{sectionId}"
  - ceg: x_private:help_item
    use: display-only
    type: "list[string]"
    example: ["mobile.help_q_data_stored", "mobile.help_a_data_stored"]
    renders: "a question and its answer inside the expanded card; every string is a localization key, so all 29 bundles carry it"
    tag: "proposed:help_item_{key}"
  - ceg: x_private:app_version
    use: display-only
    type: string
    example: "0.5.224"
    renders: "v0.5.224 (1187) — from getAppVersion() / getAppBuildNumber(), the PLATFORM's idea of the version (HelpScreen.kt:208)"
    tag: "proposed:help_app_version"
  - ceg: x_private:node_version
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "NOT RENDERED. The card shows the app's version and never the node's, so 'this device is too old for X' — the one refusal the no-gating rule allows — cannot be diagnosed from Help."
    tag: "proposed:help_node_version"
  - ceg: x_private:limits_statement
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "NOT RENDERED. There is no section saying what this build does NOT do — no machine-translation disclosure, no 'no native reviewer', no named CC gaps. See §6."
    tag: "proposed:help_limits"
```

```yaml csd:states
populated: {tag: "proposed:help_sections"}
empty:     {tag: "proposed:help_empty", renders: "not reachable — `getHelpSections()` is a compiled-in list, so the populated state is the only one the data can produce"}
loading:   {tag: "proposed:help_loading", renders: "not reachable — nothing is fetched"}
error:     {tag: "proposed:help_error", renders: "not reachable — nothing can fail"}
```

**Three of the four states are genuinely unreachable, and that is the point of
this card.** Help takes no `apiClient`, makes no call, and reads one compiled-in
list plus two platform functions. CSD/3 §2.2 requires all four to be declared;
declaring them as unreachable with the reason is the honest form, and it is a
property worth pinning in a test, because the first dependency added here is the
one that breaks the promise the instrument makes.

### 2.1 The screen as a function of its inputs (CSD/5)

The screen is built and a person reaches it today: More › help (`nav_more_help`,
`ShellEntry.MORE_HELP`, `ShellDestination.kt:124`) opens `Screen.Help`, which
`CIRISApp.kt:4026-4033` draws as `HelpScreen` inside the shell
(`ShellDestination.kt:67-71` places it under More; `showSidebar`,
`CIRISApp.kt:2601-2605`, keeps the shell for every screen but the five
pre-shell ones). What follows models that screen as the Kotlin draws it
(`HelpScreen.kt`), not the sketch in §2's `csd:shows`; where the two differ is
§2.2.

**No reads, no writes, no context.** `HelpScreen` takes `onNavigateBack` and a
`Modifier` and nothing else (`HelpScreen.kt:50-53`): no `apiClient`, no mode, no
window beyond the back arrow below. It draws one compiled-in list
(`getHelpSections()`, `HelpScreen.kt:315-361`, five sections of three
questions, every string a bundle key) and the app's own version from two
platform functions (`getAppVersion()`, `getAppBuildNumber()`,
`HelpScreen.kt:208`). Nothing is asked of the node or of the AI assistant, at
CIRISServer v0.7.5 or CIRISAgent v3.0.13 or any other, so `csd:inputs` holds one
local and no read: the empty, loading and error states of §2's `csd:states` are
unreachable by construction, and no StateBlock stands for them.

```yaml csd:inputs
local:
  # A section's card is open (HelpScreen.kt:55, `expandedSections`, a `remember` of the composable: every visit opens
  # with every section closed, and several may be open at once). The model checks one section (CSD5 section 6, item 3).
  expanded: {type: bool}
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HelpScreen.kt
instances:
  # The page: the scroll list that holds everything below (HelpScreen.kt:89-99).
  - {id: page, primitive: CardShell, was: help_sections}
  # The welcome card: mobile.help_welcome_title and mobile.help_welcome_desc (HelpScreen.kt:101-128).
  - {id: welcome, primitive: CardShell}
  # One card per compiled-in section, titled from its bundle key, with a chevron (HelpScreen.kt:131-143, :224-277).
  - {id: section, primitive: ItemRow, per: section}
  # What an opened section draws: each of its questions and its answer, both bundle keys (HelpScreen.kt:261-274,
  # :279-300). One instance stands for the section's three pairs.
  - {id: answer, primitive: FieldRow, per: section, present: expanded}
  # "Need More Help?" and its two links out of the app (HelpScreen.kt:146-185).
  - {id: support, primitive: CardShell}
  # The about card: mobile.help_about_name, the app's version and build from the platform, and the copyright line
  # (HelpScreen.kt:188-219). The version is this build's own; this device's (the node's) version is not drawn (section 2.2).
  - {id: about, primitive: CardShell}
  - {id: version, primitive: FieldRow}
```

```yaml csd:acts
acts:
  # A section's card: a press opens it or closes it (HelpScreen.kt:131-143, :236-238).
  - {id: toggle, per: section, effect: [{toggle: expanded}], was: "item_help_${section.id}"}
  # "Report an Issue on GitHub": opens HelpLinks.REPORT in the browser (HelpScreen.kt:162-171, :35). The screen stays:
  # the browser opens over the app and nothing here changes currentScreen or expandedSections (CSD-081's privacy
  # link is modelled the same way). Nothing is sent to the node.
  - {id: report, effect: [], was: btn_help_github}
  # "View Documentation": opens HelpLinks.DOCS in the browser (HelpScreen.kt:173-182, :36). The screen stays, as above;
  # nothing is sent to the node.
  - {id: docs, effect: [], was: btn_help_docs}
```

**Reading the blocks.** Help is a page of fixed text. A person opens and closes
sections, each of which shows its questions and answers once open, and can
follow either of two links out of the app, to the issue tracker or the
documentation; both open the browser over the app and change nothing on the
screen, which is still Help behind it. The app's version is
always drawn. Nothing on the screen depends on the node, the AI assistant, the
circle, the window or the mode, so it is the same on every build and in every
state of the connection, which is the property §1 asks for once a person is
inside the shell. Getting there before sign-in, with no device set up, is not
possible today (§2.2, `help-only-inside-shell`).

**The back arrow is a draft.** The fence below is not checked by the gate, which
reads only the `id:` it names.

```yaml csd5-draft
acts:
  # HelpScreen.kt:61-81: the arrow is ScreenTopBar's navigationIcon, on a window that is not compact. Inside the shell
  # ScreenTopBar draws no navigationIcon (ui/shell/ScreenTopBar.kt:84-106), and this screen is drawn only inside the
  # shell (CIRISApp.kt:4026-4033; only Startup, Login, MeshUpgraded, Setup and ServerConnection are drawn without it,
  # `showSidebar`, :2601-2605), so the arrow is never drawn. The shell's own back leaves.
  - {id: back, effect: [{leave: true}]}
```

*Why it is a draft.* `btn_help_back` is in the Kotlin, so the model must
account for it, and it is drawn in no state a person can reach: as a gated act
it would be an instance that is never present. *Whose the mismatch is.* The
client's: the arrow is code that cannot run. *What moves it.* Nothing moves it
into the gated blocks. Deleting the arrow from `HelpScreen.kt` deletes this
fence with it.

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than what §1, §2,
§2.1 and §6 say, with a pattern that holds while it is so.
`check_csd_code_gaps.py` fails when an entry's pattern stops holding, so closing
a gap means deleting its entry in the same commit. §2.1 models the code; these
are what the code does not yet do of what the card asks.

```yaml csd:code_gaps
- id: help-only-inside-shell
  card: 'Help is reachable from any screen, whether or not anything is reachable, including on a client with no device set up at all (section 1, section 4)'
  code: 'Help is drawn only inside the shell, at More > help (Screen.Help, CIRISApp.kt:4026-4033). The five pre-shell screens (Startup, Login, MeshUpgraded, Setup, ServerConnection; showSidebar, CIRISApp.kt:2601-2605) offer no way to it, so a person who cannot sign in or has not set up a device cannot open it; only the documentation link on the under-18 refusal reaches out (YouStep.kt:163)'
  issue: 'CIRISClient#725'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/**/*.kt
  open_until: 'onHelpClick|onOpenHelp|Screen\.Help\b'
  owner: CIRISClient
- id: device-version-not-drawn
  card: 'Help shows this device''s version beside the app''s, resolved by the shell and passed in as a string (never fetched on this screen), and says plainly when this device cannot be reached rather than leaving the row out (section 2 x_private:node_version, section 6)'
  code: 'HelpScreen takes onNavigateBack and a Modifier only, and the about card draws the app''s version and build from the platform (getAppVersion, getAppBuildNumber) and nothing of the device''s'
  issue: 'CIRISClient#104'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HelpScreen.kt
  open_until: 'nodeVersion|deviceVersion'
  owner: CIRISClient
- id: limits-section-missing
  card: 'a sixth section, limits, says what this build does not do, each with its CC reference (CC 1.15.4): machine-translated strings with no native-reviewer pipeline; capacity scores are an operator-facing render; revoking a device does not re-encrypt what was already shared; a deletion request has no completion receipt (section 2 x_private:limits_statement, section 6)'
  code: 'getHelpSections lists five sections (getting_started, features, settings, privacy, troubleshooting) and no limits section'
  issue: 'CIRISClient#104'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HelpScreen.kt
  open_until: 'id = "limits"'
  owner: CIRISClient
- id: answers-untrue
  card: 'what Help says is true: the app ships 29 languages (29 bundles beside en.json, manifest.json languages_count 29); what a person sends to people is held on their devices too, not only on this one (CIRISServer v0.7.5 contacts_chat.rs:12, a chat message is promoted to its room); a deletion request has no completion receipt (CSD-039 section 2: the node does not issue one, and the AI assistant issues none yet), so no answer claims GDPR Art. 17 is met (section 6)'
  code: 'mobile.help_a_language says "16 supported languages"; mobile.help_a_data_stored says conversation history, memories and preferences are stored "locally on your device" and names nothing that leaves it; mobile.help_a_delete_data says it "follows GDPR Article 17 guidelines"'
  issue: 'CIRISClient#694'
  where: client/androidApp/src/main/assets/localization/en.json
  open_while: '16 supported languages|preferences locally on your device|GDPR Article 17'
  owner: CIRISClient
- id: faq-assumes-assistant
  card: 'Help tells a person what this thing is on any build and whether or not an AI assistant is attached (section 1); whether one is attached is the probed ClientMode, not a build'
  code: 'getHelpSections takes no mode and every device gets the same fifteen answers, most of them about the AI assistant (what CIRIS is, "an ethical AI assistant that runs on your device", chatting, credits, cognitive states, tools, BYOK, why CIRIS is not responding), pointing at screens the shell draws only where an AI assistant is attached (CSD-149 section 2.11, rule 3)'
  issue: 'CIRISClient#731'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HelpScreen.kt
  open_while: 'private fun getHelpSections\(\): List<HelpSection>'
  owner: CIRISClient
- id: report-goes-to-agent-tracker
  card: '"Report an issue" is about the app a person is holding, a client screen (section 6)'
  code: 'HelpLinks.REPORT, the only target of btn_help_github, is CIRISAgent''s issue tracker (HelpScreen.kt:35, :163); which tracker a person''s report belongs in is the client lead''s call'
  issue: 'CIRISClient#731'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HelpScreen.kt
  open_while: 'REPORT = "https://github\.com/CIRISAI/CIRISAgent/issues"'
  owner: CIRISClient
- id: words-built-in-code
  card: 'every word the screen draws or speaks is in the person''s language, from the bundle'
  code: 'the section chevron''s spoken label is English ("Collapse", "Expand") though mobile.common_collapse and mobile.common_expand exist'
  issue: 'CIRISClient#725'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HelpScreen.kt
  open_while: 'if \(isExpanded\) "Collapse" else "Expand"'
  owner: CIRISClient
- id: parts-untagged
  card: 'the welcome card is card_help_welcome; a section is row_help_section.<section>, and what an opened section draws is txt_help_answer.<section>; the support card is card_help_support; the about card is card_help_about, with the version line txt_help_version (section 2.1). Section 4 asserts the version is visible and an opened answer is drawn'
  code: 'the welcome, support and about cards, a section''s card, its questions and answers and the version line register no tag, so a flow can see a section only by its press (item_help_<id>) and can assert neither the version nor an opened answer'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HelpScreen.kt
  open_until: '(?s)\A(?=.*card_help_welcome)(?=.*row_help_section)(?=.*txt_help_answer)(?=.*card_help_support)(?=.*card_help_about)(?=.*txt_help_version)'
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| the FAQ | `getHelpSections()`, compiled in (`HelpScreen.kt:315-361`) | CIRISClient | live, offline |
| the app version | `getAppVersion()` / `getAppBuildNumber()` (`HelpScreen.kt:208`) | CIRISClient (per-platform) | live, offline |
| GitHub issues | `btn_help_github` → `HelpLinks.REPORT`, `https://github.com/CIRISAI/CIRISAgent/issues` (`HelpScreen.kt:35`) | external | live |
| docs | `btn_help_docs` → `HelpLinks.DOCS`, `https://ciris.ai/docs` (`HelpScreen.kt:36`) | external | live |
| the node's version | `GET /v1/system/health` | CIRISServer v0.7.5 (`src/health.rs`, the base the brain enriches, `router_with_brain`) | live and **uncalled here**; the app already reads it once per connection for the version-mismatch banner (`CIRISApiClient.getNodeHealth`, `CIRISApiClient.kt:9215`; `CIRISApp.kt:1993-1998`), so the shell holds it to pass in (§2.2 `device-version-not-drawn`) |
| the node's own version, unenriched | `GET /v1/health` | CIRISServer v0.7.5 `src/health.rs:610` (handler `server_health`, `:83`) — node-only by design (`:598-600`: "a caller that wants the node's own answer must keep having somewhere to get it") | live and **uncalled anywhere in the client** — the client reads `/v1/system/health` (`CIRISApiClient.kt:9215`) and `:4243/health` (`BackendEndpoint.kt:76`). For a Help card that says "this is the device you are talking to", this is the route that cannot be answered by a folded brain. The route-coverage report said the client "falls back to" it; it does not — only comments name it (`CIRISApp.kt:1996`, `BackendEndpoint.kt:68-73`, `CIRISApiClient.kt:9204-9210`) |

## 4. Flow (how)

On a client with **no node configured at all** — the hardest case, and the one
this card exists for — open More › help.

```yaml
expect:
  state: populated
  count: {of: "item_help_*", eq: 5}
  visible: ["proposed:help_app_version"]
```

Expand the privacy section: click `item_help_privacy`.

```yaml
expect:
  visible: ["proposed:help_item_mobile.help_q_data_stored"]
```

## 5. QA plan

**Platforms.** All five, **and every one of them in the offline state**. The
version strings are the only per-platform code on the screen, so a shot per
platform is the test.

**Not tested here.** The two external links (they leave the app); the
translations themselves, which `check_localization_sync.py` owns and which no
flow should re-assert.

**Observed or read.** Everything in §2.1 and §2.2 is **read from source**
(`HelpScreen.kt`, `CIRISApp.kt`, `ShellDestination.kt` at this tree); no flow
has driven the screen yet. The screen makes no call, so there is no node answer
to observe.

## 6. Delta — card vs API vs CC

* **The help card does not say what the app cannot do.** This is the substantive
  gap, and CC 1.15.4 is the reason it counts as one. Concretely missing, from
  things this repo already knows: that every non-English string is
  machine-translated and MQM-reviewed by a judge of a different model family than
  the writer, with **no native-reviewer pipeline** behind it; that capacity scores
  are an operator-facing render the agent never reads (CC 3.4.5); that revoking a
  device does **not** re-encrypt what was already shared (CC 4.5.12.1, CC 3.3.6.1);
  that a deletion request has no completion receipt today (CSD-039 §6). **Ask
  (CIRISClient):** add a sixth section, `limits`, holding exactly those, with the
  CC reference on each. Each is a sentence this repo has already written
  somewhere a user will never read.
* **Help cannot diagnose the one refusal the no-gating rule permits.** A node too
  old to serve a route is a legitimate, visible refusal (CSD-005 shows the
  pattern), and the person's next question is "what version am I on?" — which
  Help answers for the app and not for the node. **Ask (CIRISClient):** show the
  node's version beside the app's, from `GET /v1/system/health`, and say plainly
  when the node is unreachable rather than omitting the row.
* **A property worth a test, not a fix.** Help has no `apiClient` parameter and
  must keep not having one. **Ask (CIRISClient):** a unit test asserting
  `HelpScreen`'s signature takes no client — the same shape as
  `narrowingIsPurelySubtractive`, guarding a promise that is currently kept only
  by habit. The node-version row above is the first thing that will tempt someone
  to break it; it should arrive as an optional, already-resolved string passed in
  by the shell, not as a fetch on this screen.
* **`screenToSurface` names every screen — closed.** An in-shell detail screen
  with no nav row of its own maps to its **parent** surface, so the parent stays
  lit while you are inside it (`CIRISApp.kt:7574-7576`: *"A chat keeps the
  surface it was opened from lit — Contacts, or a circle's Chats tab — it is a
  leaf of that surface, not a sidebar destination of its own."*). So `Screen.ClaimNode` and `Screen.VerifyAgent` map to
  `NavSurface.Nodes`: both are entered from inside the shell
  (`btn_manage_nodes_verify` is VerifyAgent's only entry) and exit to
  `Screen.ManageNodes`. The four pre-login screens (`Screen.Startup`,
  `Screen.Login`, `Screen.Setup`, `Screen.ServerConnection`) map to `null`: they
  are outside the shell and have no parent, and `screenToSurface` must be right
  on its own rather than relying on `showSidebar` to exclude them.
  `AddFederationId` stays `null` — it returns to `addFederationIdReturnScreen`
  and can be auto-pushed over the landing screen by the catch-up effect, so it
  has no single parent (`CIRISApp.kt:7621-7623`). Help stays `NavSurface.Help`
  (`CIRISApp.kt:7611`, and back, `:7677`). **CSD-085** owns the claim screen, **CSD-087** the
  verify screen, and **CSD-035** the Nodes card whose row stays lit. This card's
  flow asserts arrival on Help by an `item_help_*` element, not by the
  highlighted nav row.
* **What Help says is the gap.** `help_a_language` claims "16 supported
  languages" when 29 bundles ship; `help_a_data_stored` says data is stored
  "locally on your device", when what a person sends to people is held on
  their devices too; `help_a_delete_data` claims
  GDPR Art. 17 with no completion receipt (CSD-039). Those three belong in the
  `limits` section asked for above, corrected (§2.2 `answers-untrue`). "Report
  an issue" links to CIRISAgent's tracker (`HelpScreen.kt:35`, `:163`) for what
  is a client screen (§2.2 `report-goes-to-agent-tracker`; which tracker is the
  client lead's call), and there is no root `screen_help` tag. No route, as
  required.
* **Placement.** Correct inside the shell, and structurally so: an instrument of
  its own, a row of More (`nav_more_help`, CSD-149 §2.7), needing nothing. No
  circle would be right — Help is not about an audience. It is not reachable
  before sign-in, which §1 and §4 ask for (§2.2 `help-only-inside-shell`).
* **The FAQ assumes an AI assistant.** Most of its fifteen answers are about the
  AI assistant (chatting, credits, cognitive states, tools), and a device with no
  AI assistant attached gets the same list (§2.2 `faq-assumes-assistant`). What
  Help should say there is open; the client lead decides.
