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
    type: "enum[getting_started,features,settings,privacy,troubleshooting,limits]"
    example: "privacy"
    renders: "an expandable card per section, titled from mobile.help_section_<id>"
    tag: "item_help_{sectionId}"
  - ceg: x_private:help_item
    use: display-only
    type: "list[string]"
    example: ["mobile.help_q_data_stored", "mobile.help_a_data_kept"]
    renders: "a question and its answer inside the expanded card; every string is a localization key, so all 29 bundles carry it. The number of languages is the app's own list, never a number in a sentence"
    tag: "txt_help_answer.*"
  - ceg: x_private:app_version
    use: display-only
    type: string
    example: "0.5.224"
    renders: "This app: v0.5.224 (1187) — from getAppVersion() / getAppBuildNumber(), the PLATFORM's idea of the version (mobile.help_version_app)"
    tag: txt_help_version
  - ceg: x_private:node_version
    use: display-only
    type: string
    example: "0.7.8"
    renders: "This device: v0.7.8 — this device's own version, read by the shell when it connected and handed in as a string (mobile.help_version_device); while nothing has answered, 'This device hasn't answered, so its version isn't known.' (mobile.help_version_device_unknown), never a missing row"
    tag: txt_help_device_version
  - ceg: x_private:limits_statement
    use: display-only
    type: "list[string]"
    example: ["mobile.help_q_limit_deletion", "mobile.help_a_limit_deletion", "CC 3.3.1"]
    renders: "the sixth section, What this app can't do: machine translation (CC 1.15.4), scores the AI assistant never reads (CC 3.4.5), a removed device that keeps what it had (CC 4.5.12.1, CC 3.3.6.1), a deletion request with no confirmation (CC 3.3.1); each a question, its answer and its reference"
    tag: "txt_help_answer.limits"
```

```yaml csd:states
populated: {tag: help_sections}
empty:     {tag: "proposed:help_empty", renders: "not reachable — `getHelpSections()` is a compiled-in list, so the populated state is the only one the data can produce"}
loading:   {tag: "proposed:help_loading", renders: "not reachable — nothing is fetched"}
error:     {tag: "proposed:help_error", renders: "not reachable — nothing can fail"}
```

**Three of the four states are genuinely unreachable, and that is the point of
this card.** Help takes no `apiClient`, makes no call, and reads one compiled-in
list plus two platform functions; this device's version is handed to it. CSD/3 §2.2 requires all four to be declared;
declaring them as unreachable with the reason is the honest form, and it is a
property worth pinning in a test, because the first dependency added here is the
one that breaks the promise the instrument makes.

### 2.1 The screen as a function of its inputs (CSD/5)

A person reaches Help in two ways, and it is the same page in both.

* **Inside the shell**: More › help (`nav_more_help`, `ShellEntry.MORE_HELP`)
  opens `Screen.Help`, which `CIRISApp.kt` draws as `HelpScreen`. The shell's own
  back leaves it.
* **On a page that has no shell**: the start, the wait after setup, sign-in, the
  address of a device, setup, "the mesh was upgraded" and "this device is too old
  for this app". Each draws a control named Help (`btn_help_open`, `HelpLink`
  in `HelpDoor.kt`). It lays the page over the one the person is on, which stays
  composed behind it, so nothing typed or waited for there is lost, and out of
  reach, so no key meant for Help presses what lies under it; Help's back arrow or
  the phone's back returns to it. When the start ends while Help is read, Help
  stays, and its back leads to the app that opened behind it. The starting page
  stops turning through the languages while Help lies over it, so Help is read in
  the person's own.

**No reads, no writes, no context.** `HelpScreen` takes `onNavigateBack`, this
device's version as a string and a `Modifier`: no `apiClient`, no mode, no
window. It draws one compiled-in list (`getHelpSections()`: five sections of
three questions and `limits` with four, every string a bundle key), the app's
own version from two platform functions (`getAppVersion()`,
`getAppBuildNumber()`) and this device's version as the shell last read it, or
the sentence that it isn't known. Nothing is asked of the node or of the AI
assistant here, so `csd:inputs` holds two locals and no read: the empty, loading
and error states of §2's `csd:states` are unreachable by construction, and no
StateBlock stands for them.

```yaml csd:inputs
local:
  # Help is on the screen. On a page without the shell it starts false and `open` sets it (HelpDoor, `open`). Inside the
  # shell the page itself is Help: there it holds from the start, `open` and `back` are not drawn, and the shell leaves.
  shown:    {type: bool}
  # A section's card is open (HelpScreen, `expandedSections`, a `remember` of the composable: every visit opens
  # with every section closed, and several may be open at once). The model checks one section (CSD5 section 6, item 3).
  expanded: {type: bool, lives_while: shown}
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HelpScreen.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HelpDoor.kt
instances:
  # The page: the scroll list that holds everything below.
  - {id: page, primitive: CardShell, present: shown, was: help_sections}
  # The welcome card: mobile.help_welcome_title and mobile.help_welcome_desc.
  - {id: welcome, primitive: CardShell, present: shown}
  # One card per compiled-in section, titled from its bundle key, with a chevron that is spoken in the person's language
  # (mobile.common_expand, mobile.common_collapse).
  - {id: section, primitive: ItemRow, per: section, present: shown, was: "row_help_section.${section.id}"}
  # What an opened section draws: each of its questions and its answer, both bundle keys, and in `limits` the CC
  # reference under each. One instance stands for all of a section's pairs; the tag's text has them, one per line.
  - {id: answer, primitive: FieldRow, per: section, present: "shown and expanded", was: "txt_help_answer.${section.id}"}
  # "Need More Help?" and its two links out of the app.
  - {id: support, primitive: CardShell, present: shown}
  # The about card: mobile.help_about_name, this app's version and build from the platform, this device's version as the
  # shell read it (or that it isn't known), and the copyright line.
  - {id: about, primitive: CardShell, present: shown}
  - {id: version, primitive: FieldRow, present: shown}
  - {id: device_version, primitive: FieldRow, present: shown}
```

```yaml csd:acts
acts:
  # "Help" on a page without the shell (HelpLink). It is drawn on the pages of other cards and opens this one over them.
  - {id: open, present: "not shown", effect: [{set: {shown: true}}], was: btn_help_open}
  # A section's card: a press opens it or closes it.
  - {id: toggle, per: section, present: shown, effect: [{toggle: expanded}], was: "item_help_${section.id}"}
  # "Report an Issue on GitHub": opens HelpLinks.REPORT in the browser. The screen stays:
  # the browser opens over the app and nothing here changes currentScreen or expandedSections (CSD-081's privacy
  # link is modelled the same way). Nothing is sent to the node.
  - {id: report, present: shown, effect: [], was: btn_help_github}
  # "View Documentation": opens HelpLinks.DOCS in the browser. The screen stays, as above;
  # nothing is sent to the node.
  - {id: docs, present: shown, effect: [], was: btn_help_docs}
  # The arrow in the page's top bar, back to the page Help lies over. Inside the shell ScreenTopBar draws no arrow
  # (ui/shell/ScreenTopBar.kt).
  - {id: back, present: shown, effect: [{set: {shown: false}}], was: btn_help_back}
```

**Reading the blocks.** Help is a page of fixed text. A person opens and closes
sections, each of which shows its questions and answers once open, and can
follow either of two links out of the app, to the issue tracker or the
documentation; both open the browser over the app and change nothing on the
screen, which is still Help behind it. The app's version is always drawn, and so
is this device's, or that it isn't known. Nothing else on the screen depends on
the node, the AI assistant, the circle, the window or the mode, so it is the same
on every build and in every state of the connection, which is the property §1
asks for, before a person has signed in or set a device up as much as after.

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than what §1, §2,
§2.1 and §6 say, with a pattern that holds while it is so.
`check_csd_code_gaps.py` fails when an entry's pattern stops holding, so closing
a gap means deleting its entry in the same commit. §2.1 models the code; these
are what the code does not yet do of what the card asks.

```yaml csd:code_gaps
- id: faq-assumes-assistant
  card: 'Help tells a person what this thing is on any build and whether or not an AI assistant is attached (section 1); whether one is attached is the probed ClientMode, not a build'
  code: 'getHelpSections takes no mode and every device gets the same nineteen answers, most of the first fifteen about the AI assistant (what CIRIS is, "an ethical AI assistant that runs on your device", chatting, credits, cognitive states, tools, BYOK, why CIRIS is not responding), pointing at screens the shell draws only where an AI assistant is attached (CSD-149 section 2.11, rule 3)'
  issue: 'CIRISClient#731'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HelpScreen.kt
  open_while: 'private fun getHelpSections\(\): List<HelpSection>'
  owner: CIRISClient
- id: report-goes-to-agent-tracker
  card: '"Report an issue" is about the app a person is holding, a client screen (section 6)'
  code: 'HelpLinks.REPORT, the only target of btn_help_github, is CIRISAgent''s issue tracker (HelpScreen.kt, HelpLinks); which tracker a person''s report belongs in is the client lead''s call'
  issue: 'CIRISClient#731'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HelpScreen.kt
  open_while: 'REPORT = "https://github\.com/CIRISAI/CIRISAgent/issues"'
  owner: CIRISClient
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| the FAQ | `getHelpSections()`, compiled in (`HelpScreen.kt`) | CIRISClient | live, offline |
| the app version | `getAppVersion()` / `getAppBuildNumber()` | CIRISClient (per-platform) | live, offline |
| GitHub issues | `btn_help_github` → `HelpLinks.REPORT`, `https://github.com/CIRISAI/CIRISAgent/issues` | external | live |
| docs | `btn_help_docs` → `HelpLinks.DOCS`, `https://ciris.ai/docs` | external | live |
| the node's version | `GET /v1/system/health` | CIRISServer v0.7.8 (`src/health.rs`: the node's own health is the base and its AI assistant's is merged on top, so `version` is the node's) | live and **uncalled here**: the app reads it when it connects, for the version-mismatch banner (`CIRISApiClient.getNodeHealth`, `CIRISApp.kt` `probeGateOnce`), and hands what it read to Help |
| the node's own version, unenriched | `GET /v1/health` | CIRISServer v0.7.5 `src/health.rs:610` (handler `server_health`, `:83`) — node-only by design (`:598-600`: "a caller that wants the node's own answer must keep having somewhere to get it") | live and **uncalled anywhere in the client** — the client reads `/v1/system/health` (`CIRISApiClient.kt:9215`) and `:4243/health` (`BackendEndpoint.kt:76`). For a Help card that says "this is the device you are talking to", this is the route that cannot be answered by a folded brain. The route-coverage report said the client "falls back to" it; it does not — only comments name it (`CIRISApp.kt:1996`, `BackendEndpoint.kt:68-73`, `CIRISApiClient.kt:9204-9210`) |

## 4. Flow (how)

On a client with **no node configured at all** — the hardest case, and the one
this card exists for — press Help on the page the app is on: the first step of
setup, or sign-in (`btn_help_open`). With a device and a session it is More › help,
and the page is the same.

```yaml
expect:
  state: populated
  count: {of: "item_help_*", eq: 6}
  visible: [txt_help_version, txt_help_device_version]
```

Expand the privacy section: click `item_help_privacy`.

```yaml
expect:
  visible: [txt_help_answer.privacy]
```

## 5. QA plan

**Platforms.** All five, **and every one of them in the offline state**. The
version strings are the only per-platform code on the screen, so a shot per
platform is the test.

**Not tested here.** The two external links (they leave the app); the
translations themselves, which `check_localization_sync.py` owns and which no
flow should re-assert.

**Observed or read.** Everything in §2.1 and §2.2 is **read from source**
(`HelpScreen.kt`, `HelpDoor.kt`, `CIRISApp.kt` at this tree); no flow
has driven the screen yet. `HelpDrawnTest` draws it: Help over each of the seven
pages without a shell and back, the four limits with their references, both
versions, the answers that name what this device keeps and what erasing does,
and the chevron's spoken word in another language. The screen makes no call, so
there is no node answer to observe.

## 6. Delta — card vs API vs CC

* **Help says what the app cannot do** (built; CC 1.15.4 is the reason it has
  to). The sixth section, `limits`, holds four things this repo already knew and
  had written only where a person never reads: every sentence that isn't English
  is translated by a machine, with **no native-reviewer pipeline** behind it;
  capacity scores are an operator-facing render the AI assistant never reads
  (CC 3.4.5); removing a device does **not** take back what was already shared
  (CC 4.5.12.1, CC 3.3.6.1); a deletion request has no completion receipt today
  (CSD-039 §6).
* **Help answers "what version am I on?" for this device too** (built). A node too
  old to serve a route is a legitimate, visible refusal (CSD-005 shows the
  pattern), and this is the person's next question. The version is the one the
  shell read when it connected; while nothing has answered, the row says that.
* **A property kept by a test.** Help has no `apiClient` parameter and must keep
  not having one: `HelpDrawnTest` draws the whole page with a version string and
  nothing else. The device's version arrives as an already-resolved string passed
  in by the shell, not as a fetch on this screen.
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
* **What Help says is true of this app.** The number of languages is the app's
  own list (29). What this device keeps is named, and that what a person sends to
  people is held on their devices too, and what an AI assistant is told goes to
  the online AI service it uses. Erasing is Data's two acts, by the names they
  have there, and no answer promises more than CSD-039 does. "Report
  an issue" links to CIRISAgent's tracker for what
  is a client screen (§2.2 `report-goes-to-agent-tracker`; which tracker is the
  client lead's call), and there is no root `screen_help` tag. No route, as
  required.
* **Placement.** Correct inside the shell, and structurally so: an instrument of
  its own, a row of More (`nav_more_help`, CSD-149 §2.7), needing nothing. No
  circle would be right — Help is not about an audience. Before sign-in it is a
  control on the page the person is on (§2.1).
* **The FAQ assumes an AI assistant.** Most of the fifteen answers above `limits`
  are about the
  AI assistant (chatting, credits, cognitive states, tools), and a device with no
  AI assistant attached gets the same list (§2.2 `faq-assumes-assistant`). What
  Help should say there is open; the client lead decides.
