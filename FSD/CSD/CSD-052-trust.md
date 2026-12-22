# CSD-052 — Trust (the attestation ladder, misnamed and misplaced)

**CSD**: CSD-052 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, Rules tab
**Flow**: unwritten

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can see how far the software they are running has climbed the
verification ladder — which checks passed, which did not, and what the failure
was — without being told this is a fact about the people in the circle.** Serves
**Integrity**: CC 3.1.2 says these prefixes *"serve integrity: each is a
checkable claim about how far a build, key, or license has climbed the trust
ladder"*, and CC 3.4.5 adds the part the placement gets wrong — artifact-integrity
verification *"scores builds, manifests, licenses and certificates — **not a
subject's conduct or capacity**"*.

**The card is called Trust and sat in the Rules tab of all five circles** in the
deleted grid (`Placement(NavSurface.Trust, Tab.RULES, ALL)`, until
CIRISClient#547; CSD-149 §2.7 now places it once, under More › this device). It is
`TrustPage` — "Full-page view of CIRISVerify attestation status"
(`TrustPage.kt:56`) — a property of this one install, identical in all five
circles, that changes not at all when you move from Just me to Everyone. CC
keeps three trust vocabularies apart on purpose: **attestation/provenance** for
a binary's integrity (CC 3.1.2, 3.4.5), **`trust:{job}:{version}`** for which
root a node obeys (CC 3.1.1), and **`licensure:*` / `capacity:*`** for a
person's or agent's standing (CC 2.4.1.2.1, 3.1.8.1). This card renders the
first and is named for the second, in a tab where a person is looking for the
third. The placement is fixed (§2); the name is not (gap `named-trust`, §6
question 1).

## 2. Surface (what)

```yaml csd:surface
surface: trust
screen: Trust
```

`nav_map` derives `destination_more -> nav_more_device -> nav_epistemic_trust`
(CSD-149 §2.7). In the Kotlin: `ShellEntry.MORE_DEVICE` (`nav_more_device`,
labelled `nav.instrument.this_node`) lists `NavSurface.Trust` on every build,
with or without an AI assistant (`ShellDestination.kt:114-120`;
`destinationOf(Screen.Trust)` is More, `:60`), and its row is labelled
`nav.surface.trust`, "Trust" (`ui/nav/EpistemicNav.kt:165-166`). The page's
title is `mobile.screen_trust_security`, "Trust & Security"
(`TrustPage.kt:147`). One more way in: the trust shield in the AI assistant's
conversation (`btn_trust_shield`, `InteractScreen.kt:1399`, wired to
`Screen.Trust` at `CIRISApp.kt:3282-3285`), drawn only where that conversation
is. The screen is drawn only inside the destinations shell (`CIRISApp.kt:2601-2605`,
`:6389-6418`).

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: attestation:self_verify
    use: display-only
    type: bool
    example: true
    renders: "Level 1 — Binary loaded. Pass / fail, with binary=<n> under it."
    tag: "proposed:row_attestation_self_verify"
  - ceg: attestation:hardware_rooted
    use: display-only
    type: bool
    example: false
    renders: "Level 2 — Environment. Pass / fail, with hw=<bool>, type=<first 10 chars>."
    tag: "proposed:row_attestation_hardware_rooted"
  - ceg: attestation:registry_consensus
    use: display-only
    type: string
    example: "2/3"
    renders: "Level 3 — Registry cross-validation. n-of-3 sources: Registry, DNS, HTTPS, each with its own mark."
    tag: "proposed:row_attestation_registry_consensus"
  - ceg: "provenance:build_manifest:{target}"
    use: display-only
    type: bool
    example: true
    renders: "Level 4 — File integrity. module=<bool>, file=<bool>."
    tag: "proposed:row_attestation_file_integrity"
  - ceg: attestation:agent_integrity
    use: display-only
    type: bool
    example: false
    renders: "Level 5 — Full trust. audit=<bool>, key=<first 10 chars of the registry key status>."
    tag: "proposed:row_attestation_agent_integrity"
  - ceg: x_private:max_level
    use: display-only
    type: int
    example: 4
    renders: "AI assistant validated - Awaiting identity confirmation (mobile.trust_status_agent; amber at 4, green at 5)"
    tag: "proposed:text_trust_max_level"
```

**Rung 4 is not CC's rung 4, and a CSD is where that has to be said.** CC 3.1.2's
ladder is `self_verify` → `hardware_rooted` → `registry_consensus` →
**`license_validity`** → `agent_integrity`. The screen's L4 is module and file
integrity (`TrustPage.kt:601-603`, `module=…, file=…`; the tier itself passes on
`moduleIntegrityOk`, `:1238`), which is `provenance:build_manifest:{target}`
territory, and `attestation:license_validity` is rendered nowhere. So the card
shows five rungs, four of which are CC's, in an order a reader will take for
CC's. Either the binding above is right and the label "Level 4" is wrong, or
CIRISVerify's ladder has diverged from CC 3.1.2; the CSD cannot settle that, and
the ask is on CIRISVerify (§3, §6 question 2).

Every `shows:` row is `proposed:` because **no verdict carries a test tag**. The
tier headers are tagged now (`item_tier_<n>`, `TrustPage.kt:1292`), but as the
toggle that opens a tier, not as its verdict; the summary's level, each tier's
verdict and what an opened tier says are untagged (gap `parts-untagged`, §2.2).
What is tagged today: the loading card (`trust_loading`), the tier column
(`trust_tiers`), the not-attempted verdict (`text_trust_not_attempted`), the
fabric card and its rows (`trust_fabric_card`, `fabric_row_<name>`), the
refresh, retry, back, learn-more and two copy controls, the log's toggle, and
four lines and toggles that a v0.7.5 node never lets the page draw (§2.1, the
draft fence).

```yaml csd:states
populated: {tag: trust_tiers, renders: "the summary card (Attestation Level n/5 and a verdict line), the five tier rows with their verdicts, the Verify Log card, the substrate components card where the AI assistant listed them, and 'Learn more about CIRISVerify'"}
empty:     {tag: text_trust_not_attempted, renders: "the node answered and holds no federation key: the summary's verdict line reads 'Pending - Attestation not yet started' (mobile.trust_status_pending, TrustPage.kt:451) in grey, above the same five tiers. Not an empty page: the tiers are drawn"}
loading:   {tag: trust_loading, renders: "the progress affordance and mobile.trust_running, 'Running attestation checks...' (TrustPage.kt:337-354), in place of everything else"}
error:     {tag: btn_trust_retry, renders: "the ErrorCard at TrustPage.kt:356-385 — surfaceError tone, mobile.trust_failed ('Attestation Failed'), the failure's English text, and this retry button. It says the attestation failed when the read did (gap read-failure-called-attestation-failed)"}
```

`error` is the one state whose tag is a control inside it; the card itself has
no tag, and no tag says which state the page is in (gap `state-not-said`). The
four states are nonetheless *drawn* apart: `ErrorCard` uses `surfaceError`, the
loading card a spinner, and the not-attempted verdict grey.

### 2.1 The screen as a function of its inputs (CSD/5)

Two reads, one block, no writes. The page asks the node's
`GET /v1/system/verify-status` when it opens and draws the ladder from the
answer; Refresh and Retry ask it again, and with an AI assistant attached a
timed read asks it every 5 s. It also asks `GET /v1/system/fabric` once, as it
opens, and draws the substrate components card from it if, and only if, the AI
assistant listed them. The comments in `csd:inputs` cite CIRISServer v0.7.5
(`d8beb4f`) and CIRISAgent v3.0.13.

**What a v0.7.5 node answers, and what that leaves of the page.** The app sends
every route to the node (`platform/NodeRoutes.kt`), and the node serves
`/v1/system/verify-status` itself in every mode: its own routes match before the
brain fallback (`src/compose.rs:1612-1626`), so with or without an AI assistant
the answer is the node's. That answer is one fixed shape (`src/health.rs:637-702`):
`loaded: true`, `binary_ok: true`, `binary_self_check: "ok"`, `audit_ok: true`,
`level_pending: false`, `max_level` 0, 2 or 4, `key_status` and
`attestation_status` by whether the node holds its federation key, and a
`checks` map. It never sends `diagnostic_info`, `sources`, `env_ok`, the DNS and
HTTPS flags, `module_integrity_ok`, `file_integrity_ok`, `registry_key_status`
or any file list.

**The AI assistant's own answer is not reached.** CIRISAgent v3.0.13 serves a
`GET /v1/system/verify-status` of its own on its port
(`routes/verify_status.py:196-200`): it asks the node and answers the attestation
fields from the AI assistant's last attestation, `binary_self_check`,
`level_pending`, `sources`, the file maps and `diagnostic_info` among them
(`:16-40`, `merge` at `:178`; the fields are `AttestationResult`'s,
`schemas/services/attestation.py`). It was written for this page, and its note
names this page's Level 0 by its cause (`:26-31`). The app never reads it: every
route goes to the node's port (`NodeRoutes.baseFor`), the node's own route
matches before its brain fallback, and the node does not pass `/v1/system` to
its AI assistant (`_BRAIN_PREFIXES`, CIRISAgent v3.0.13
`logic/runtime/brain_adapter.py:75-90`). So everything below holds with an AI
assistant too. The comment in `getVerifyStatus` that says the AI assistant's
front door relays the path (`CIRISApiClient.kt:10305-10312`) describes the
routing before the one-base rule. Which answer the page should read is §6
question 4. So, read from source and not seen on a node:

- **Every node is drawn at Level 0 of 5.** Level 1 passes only when
  `binary_self_check == "verified"` (`SetupState.kt:723`, `TrustPage.kt:1192`);
  the node says `"ok"` (`health.rs:688`). Every higher level needs Level 1, so
  the summary reads "Attestation Level 0/5" on every node (gap
  `binary-check-vocabulary`).
- **What the node did not send is drawn as failed.** The client defaults every
  absent check to `false` (`CIRISApiClient.kt:10358-10369`) and the tiers draw
  each as ✗ and count it (gap `unsent-drawn-as-failed`).
- **The device-attestation flow never starts here.** The page asks the platform
  for Play Integrity only when `level_pending` is true (`TrustPage.kt:130-131`),
  and the node always says false (`health.rs:690`). That holds with an AI
  assistant attached as well: the AI assistant's own answer would say true
  while its device check waits for the platform's token (CIRISAgent v3.0.13
  `routes/verify_status.py:8-14`), and the app does not read it. So no phone
  climbs the device rung from this page today.
- **Some of the page is never drawn**: the trust-root hosts' notes (L3), the two
  file-mismatch toggles and every file section (L4) need members the node does
  not send. They are in the draft fence below, not in the gated blocks.
- **Copy (the Verify Log's) is drawn disabled on every answered page**: it
  needs `diagnostic_info`. A press on it still runs, and copies the English
  words "No diagnostics" (gap `copy-pressable-while-off`).

**The page reads `mode`** (`isNode`, `TrustPage.kt:88`): with an AI assistant
attached the read is asked every 5 s (`:100-115`); on a node it is asked once
(`:112`). The badge "AI assistant v…" is drawn only with an AI assistant
(`:468-482`), and it draws the node's own version (gap
`assistant-badge-is-node-version`); it is untagged and not modelled.

```yaml csd:inputs
context: [mode]
local:
  # The open tier: TierCardsSection's expandedTier (TrustPage.kt:1172), one tier at a time. It is remembered inside the
  # page's answered branch (:226-255), so it is forgotten when the loading or the error card replaces that branch. The
  # model checks one tier (CSD5 section 6, item 3).
  tier_open: {type: bool, lives_while: "verify = ok"}
  # The Verify Log opened: DiagnosticsLogCard's expanded (:2787), inside the same branch.
  log_open: {type: bool, lives_while: "verify = ok"}
reads:
  # GET /v1/system/verify-status, the node's own (CIRISServer v0.7.5 src/health.rs:707-714, merged at src/compose.rs:1165-1174
  # on every node). No gate: "Unauthenticated like /v1/system/health" (health.rs:635-636), and the client sends no session
  # (CIRISApiClient.kt:10316). The node's own routes match before the brain fallback (compose.rs:1612-1626), so the answer
  # is the node's in either mode. The AI assistant's own route of this path (CIRISAgent v3.0.13
  # routes/verify_status.py:196-200), which would add its attestation, is on its port and is not reached: the app sends
  # every route to the node's port (NodeRoutes.baseFor), and the node does not pass /v1/system to it
  # (brain_adapter.py:75-90). Section 6, question 4.
  #   ok: 200 {data: {loaded: true, binary_ok: true, version, agent_version (the node's own CARGO_PKG_VERSION), role:
  #     fabric-node, hardware_type, hardware_backed, key_storage_mode, key_status, key_id, ed25519_fingerprint,
  #     attestation_status, registry_ok, audit_ok: true, binary_self_check: "ok", max_level, level_pending: false,
  #     attestation_mode, platform_os, platform_arch, checks, disclaimer}} (health.rs:664-702). The handler has no
  #     refusal and takes no query, so Refresh's `?refresh=true` is the same read.
  #   key: the node holds its federation key (this_node_id answered, :639-640): key_status "active", attestation_status
  #     "verified" (:678-680). Without it "none" and "not_attempted", which the summary draws as not attempted.
  # No diagnostic_info member either, so the Verify Log's Copy is drawn disabled on every answered page (the draft fence
  # below; a press still runs, gap copy-pressable-while-off).
  # Any other answer is `failed`: no answer, a timeout (30 s, CIRISApiClient.kt:10290-10297), the node's 500 from its
  # panic layer (compose.rs:1663), a bare 404 from a node too old to mount the route, a body with no `data`.
  # getVerifyStatus catches every one and returns loaded = false with the message (:10467-10472), which the page draws
  # as its error card (TrustPage.kt:211-224).
  verify:
    via: {verb: GET, path: /v1/system/verify-status}
    of: []
    carries:
      key: {type: bool, facet: data}
  # GET /v1/system/fabric, the AI assistant's (CIRISAgent v3.0.13 routes/system/fabric.py:74-104, require_observer), which
  # a node with an AI assistant passes on (every route the node does not serve goes to the brain, CIRISServer v0.7.5
  # src/compose.rs:1612-1626; the node's routes.tsv has no system/fabric). Asked once, as the page opens
  # (TrustPage.kt:117-124), with the session (CIRISApiClient.kt:3490-3492).
  #   listed: 200 {data: {components: five, persist, edge, verify, lenscore, nodecore, each {name, loaded,
  #     runtime_version, embedded_version: null, registry_hash_status: "pending"}, note}} (fabric.py:76-104). Never
  #     empty, and every status is "pending" on v3.0.13.
  #   refused: 423 {detail: {kind: stopped_by_owner, message, since}}, the owner's stop, to a caller with a valid session
  #     (middleware/held_allowlist.py:52-81; the route is off the allowlist, :28-31). `kind` is the id.
  #   declined: 401 {detail: "Missing authorization header" | "Invalid authorization format" | ...}
  #     (dependencies/auth.py:169-185). A sentence and no id, so nothing is keyed on it.
  #   limited: 429 {detail, error: rate_limit_exceeded, retry_after, message} (middleware/rate_limiter.py:300-316).
  #   not_here: a bare 404. A node with no AI assistant mounts no fallback, so the path is no route there
  #     (compose.rs:1619-1626); a brain without the route sends it back and the node answers 404 "no such route on this
  #     node or its brain" (src/proxy.rs:126-129). No id.
  # Any other answer is `failed`: the node's 502 when its AI assistant does not answer (src/proxy.rs:281-284), a 5xx,
  # a timeout (10 s, CIRISApiClient.kt:3483-3486), a body that does not decode. The page draws the card for `listed`
  # only; every other answer, and a failure, draws nothing (TrustPage.kt:119-123, :243).
  fabric:
    via: {verb: GET, path: /v1/system/fabric}
    of: []
    carries:
      answer: {type: enum, values: [listed, refused, declined, limited, not_here], keyed_on: kind, served_by: agent}
defs:
  answered: "verify = ok"
  fabric_listed: "verify = ok and fabric = ok and fabric.answer = listed"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TrustPage.kt
instances:
  # The page's one block (TrustPage.kt:207-256): the loading card, the error card, or the answered page. The loading
  # card is also drawn before the first ask (`loading` starts true, :74); the model's idle is the instant before it.
  - id: ladder
    primitive: StateBlock
    of: verify
    states:
      idle:      "verify = idle"
      loading:   "verify = pending"
      error:     "verify = failed"
      populated: answered
    was:
      loading: trust_loading
      populated: trust_tiers
  # The summary card (TrustSummaryCard, :387-512): "Attestation Level n/5", a level this device computes from the node's
  # checks (calculateActualLevel, SetupState.kt:721-746), and its verdict line.
  - {id: summary, primitive: CardShell, of: verify, present: answered}
  - {id: level, primitive: FieldRow, of: verify, present: answered}
  # The verdict line when the node says it has not attempted attestation (no federation key) and the level is 0, which
  # it always is on v0.7.5 (:412, :451, :458).
  - {id: not_attempted, primitive: FieldRow, of: verify, present: "answered and not verify.key", was: text_trust_not_attempted}
  # The five tiers (TierCardsSection, :1165-1264): a header with its badge, title and checks line, coloured by its verdict.
  - {id: tier, primitive: ItemRow, of: verify, per: tier, present: answered}
  - {id: tier_verdict, primitive: Chip, of: verify, per: tier, present: answered}
  # What an opened tier says (L1Content ... L5Content): its explanation toggle and its detail rows.
  - {id: tier_detail, primitive: FieldRow, of: verify, per: tier, present: "answered and tier_open"}
  # The Verify Log card (DiagnosticsLogCard, :2782-2867) and, opened, its text: the log, or "No diagnostics available.
  # Tap refresh to re-run attestation." (mobile.trust_no_diagnostics), which is what a v0.7.5 node leaves.
  - {id: log, primitive: CardShell, of: verify, present: answered}
  - {id: log_text, primitive: FieldRow, of: verify, present: "answered and log_open"}
  # The substrate components (FabricVersionsCard, :289-335), drawn under an answered page when the AI assistant listed
  # them: one row per component, its runtime version and its registry-hash status ("Pending" for all five on v3.0.13).
  - {id: fabric, primitive: CardShell, of: fabric, present: fabric_listed, was: trust_fabric_card}
  - {id: component, primitive: ItemRow, of: fabric, per: component, present: fabric_listed, was: "fabric_row_${c.name}"}
```

```yaml csd:acts
acts:
  # Not a press: the page asks both as it opens (TrustPage.kt:100-124).
  - {id: entry, present: "verify = idle", effect: [{ask: verify}, {ask: fabric}]}
  # Not a press: with an AI assistant attached, every 5 s (:113); on a node the loop ends after the first read (:112).
  - {id: poll, present: "mode = agent and verify in [ok, failed]", effect: [{ask: verify}]}
  # The top bar's refresh (:166-193), disabled while a refresh or retry is out (`enabled = !loading`, :190). Its
  # testableClickable is not given that `enabled`, so a press on the disabled glyph still runs (gap
  # refresh-pressable-while-off).
  - {id: refresh, enabled: "verify != pending", reason: mobile.state_loading, effect: [{ask: verify}], was: btn_trust_refresh}
  # The error card's retry (:376-382).
  - {id: retry, present: "verify = failed", effect: [{ask: verify}], was: btn_trust_retry}
  # A tier's header opens it, or closes it (:1289-1292).
  - {id: open_tier, per: tier, present: answered, effect: [{toggle: tier_open}], was: "item_tier_$level"}
  # "Copy Diagnostics" in the fifth tier's opened content (:2364-2378): copies diagnostic_info, or the English words "No
  # diagnostics" when there is none (:238), which on v0.7.5 is always. Drawn only in tier 5; the model checks one tier.
  - {id: copy_tier_log, present: "answered and tier_open", effect: [], was: btn_l5_copy_diagnostics}
  # The Verify Log's header opens it (:2791-2794).
  - {id: open_log, present: answered, effect: [{toggle: log_open}], was: item_diagnostics_log}
  # "Learn more about CIRISVerify" (:245-254): opens https://ciris.ai/trust in the browser, outside the app.
  - {id: learn_more, present: answered, effect: [], was: btn_learn_more}
```

**Reading the blocks.** Nothing on this screen writes. It asks the node one
question and draws the answer as a ladder, and it asks the AI assistant, once,
which substrate components it runs. While the question is out the page is the
loading card and nothing of an earlier answer is drawn; Refresh is disabled and
says why (gap `refresh-reason`: it says nothing today). When no answer can be
read, the page is the error card with Retry. When the node answers, the page
draws the summary, the five tiers, the Verify Log (with a Copy drawn disabled,
since a v0.7.5 node sends no log) and the learn-more link, and,
if the AI assistant listed them, the substrate components. A node with no
federation key is drawn as "Pending - Attestation not yet started"; one with a
key, at Level 0 and "Issues Detected" (§2.1, gap `binary-check-vocabulary`).
An opened tier and an opened log close when the page next draws the loading or
error card, as the Kotlin forgets them there. The 5 s read is modelled as the
same ask, which drops the answer first; the code keeps the page drawn while a
timed read is out (gap `poll-keeps-answer`). The fifth tier's copy and the learn-more
link change nothing on the screen (`effect: []`): the copy puts text on the
clipboard, the link leaves for the browser.

**What the gated blocks leave out, and why it is a draft.** The fence below is
not checked by the gate, which reads only the `id:`s it names.

```yaml csd5-draft
instances:
  # L3Content's notes (TrustHostsNotes, TrustPage.kt:3029-3048, called at :1735): how many trust-root hosts could not be
  # reached, and that two disagree. Drawn only when the answer lists `sources` (VerifySources.of, SetupState.kt:856-879).
  - {id: hosts_unreachable, primitive: FieldRow, of: verify, present: "answered and tier_open"}
  - {id: hosts_disagree, primitive: FieldRow, of: verify, present: "answered and tier_open"}
acts:
  # L4ContentUnified's toggles (:2115-2160): files whose disk hash and AI assistant's hash differ, and files whose hash
  # differs from the registry's. Drawn only when the answer carries module_integrity_summary and the two maps.
  - {id: disk_agent_mismatch, per: tier, present: "answered and tier_open", effect: []}
  - {id: registry_mismatch, per: tier, present: "answered and tier_open", effect: []}
  # The Verify Log's Copy (:2808-2814): drawn on every answered page, enabled only when the answer carries
  # diagnostic_info, which v0.7.5 never sends. Its reason would be mobile.trust_no_diagnostics (gap copy-reason). Its
  # testableClickable is not given that `enabled`, so a press on the greyed Copy still copies "No diagnostics" (:238;
  # gap copy-pressable-while-off).
  - {id: copy_log, present: answered, enabled: "verify = ok and verify.diagnostics", reason: mobile.trust_no_diagnostics, effect: []}
  # The top bar's back arrow (:148-165): ScreenTopBar's navigationIcon on a window that is not compact. Inside the shell
  # ScreenTopBar draws no navigationIcon (ui/shell/ScreenTopBar.kt:84-106), and this page is drawn only inside it
  # (CIRISApp.kt:2601-2605, :6389-6418). The shell's own back leaves.
  - {id: back, effect: [{leave: true}]}
```

*Why it is a draft.* Each of these is in the Kotlin and is drawn, or usable, in
no state a person can reach against CIRISServer v0.7.5: the host notes need
`sources`, the two mismatch toggles need `module_integrity_summary`,
`disk_agent_mismatch` and `registry_mismatch_files`, and the log's Copy needs
`diagnostic_info`, none of which the node's answer has (`health.rs:664-702`);
the back arrow is never drawn inside the shell. As gated instances each would be
one that is never present, or an Action never enabled (L9). The Copy is the one
a person sees: a greyed "Copy" on every answered page that no answer of the
node's enables, and that still copies "No diagnostics" when pressed. The file sections
of L4 (`CollapsibleFileSection`, `:2232-2284`) and the explanation toggles of
every tier (`ExplanationDropdown`, `:2440-2460`) build their tags from a
transformed title (`"item_file_section_${title.lowercase()...}"`,
`"item_explanation_${...}"`) that the gate does not read; the file sections are
never drawn on v0.7.5 either, and the explanation toggles are part of
`tier_detail`. *Whose the mismatch is.* The client's, with the node's: code written for the
AI assistant's verify-status, which at CIRISAgent v3.0.13 still sends every one
of those members (`AttestationResult` in `schemas/services/attestation.py`:
`diagnostic_info`, `module_integrity_summary`, `disk_agent_mismatch`,
`registry_mismatch_files`, `sources`) on its own port, where the app no longer
asks (§2.1, §6 question 4). *What moves it.* A node that sends those members,
or a page that reads the AI assistant's answer, moves the first four into the
gated blocks with a carried value each and a `where:` read from that source;
deleting the code deletes them. Nothing moves the back
arrow; deleting it from `TrustPage.kt` deletes its entry. `item_disk_agent_mismatch`,
`item_registry_mismatch` and `btn_copy_diagnostics` do not carry the surface
word, so this fence does not excuse them: they are the file's unclaimed tags.

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than what §2 and
§2.1 say, with a pattern that holds while it is so. `check_csd_code_gaps.py`
fails when an entry's pattern stops holding, so closing a gap means deleting its
entry in the same commit.

```yaml csd:code_gaps
- id: named-trust
  card: 'the row and the title name what the screen shows: this install''s software attestation, attestation/provenance (CC 3.1.2, 3.4.5). Not "Trust", which CC keeps for trust:{job}:{version}, the root a node obeys (CC 3.1.1), and which a person reads as about people (licensure:*, capacity:*). What it is called instead is the owner''s to choose (section 6, question 1)'
  code: 'the More row is labelled nav.surface.trust ("Trust") and the page''s title is mobile.screen_trust_security ("Trust & Security")'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/nav/EpistemicNav.kt
  open_while: 'labelKey = "nav\.surface\.trust"'
- id: state-not-said
  card: 'the page is in exactly one state and says which (state_trust_ladder, whose value is the state): idle before the first ask, loading while a read is out, error when none could be read, populated when the node answered'
  code: 'no tag carries the state: trust_loading marks the loading card (also drawn before the first ask) and trust_tiers the tier column of the answered page, and the error card has no tag of its own, only its retry'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TrustPage.kt
  open_until: '"state_trust_ladder"'
- id: read-failure-called-attestation-failed
  card: 'a read that could not be read is the error state: "Couldn''t read this" and its second line (mobile.state_read_failed, mobile.state_read_failed_body). It says nothing about the attestation, which nobody read'
  code: 'getVerifyStatus catches every failure (no answer, a timeout, any status but 200, a body with no data) and returns loaded = false with the message, and the page draws that as ErrorCard: "Attestation Failed" (mobile.trust_failed) over the English exception text'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TrustPage.kt
  open_while: 'text = localizedString\("mobile\.trust_failed"\)'
- id: poll-keeps-answer
  card: 'the 5 s read is an `ask`, and the model''s `ask` drops the old answer first (CSD/5 L3): as modelled the page is the loading card on every timed read'
  code: 'with an AI assistant attached the page asks every 5 s and keeps the last answer drawn while the read is out; the answer replaces it, so a timed read that fails draws the error card and one that succeeds the page again, and Refresh stays enabled while a timed read is out. The code is right for a timed read; the model cannot say so (CSD5 section 6, as CSD-016 has it)'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TrustPage.kt
  open_while: 'kotlinx\.coroutines\.delay\(5000\)'
  blocked_on: 'CIRISConstitution: a timed read that keeps its answer cannot be written in CSD/5 yet'
- id: refresh-reason
  card: 'Refresh, disabled while the read is out, says why (mobile.state_loading)'
  code: 'the refresh glyph is disabled while a refresh or retry is out, with no words'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TrustPage.kt
  open_until: 'mobile\.state_loading'
- id: refresh-reruns-nothing
  card: 'Refresh asks the node again, and no word on the page promises more than that'
  code: 'Refresh sends GET ?refresh=true, drops its answer, waits 3 s and asks again; the v0.7.5 handler takes no query (CIRISServer src/health.rs:637), so both are the same read and the 3 s is a wait for nothing. The opened Verify Log tells the person "Tap refresh to re-run attestation" (mobile.trust_no_diagnostics), which the node does not do'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TrustPage.kt
  open_while: 'kotlinx\.coroutines\.delay\(3000\)'
- id: copy-reason
  card: 'the Verify Log''s Copy, disabled while the answer has no log, says why beside it (mobile.trust_no_diagnostics)'
  code: 'Copy is a greyed TextButton with no words; the sentence is drawn only inside the opened log. On v0.7.5 it is never enabled: the node sends no diagnostic_info'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TrustPage.kt
  open_while: 'enabled = !diagnostics\.isNullOrEmpty\(\)'
- id: binary-check-vocabulary
  card: 'Level 1, binary loaded, passes when the node says its CIRISVerify binary is loaded and its self-check passed (attestation:self_verify)'
  code: 'Level 1 passes only on binary_self_check == "verified" (calculateActualLevel and the tier), and CIRISServer v0.7.5 sends "ok" (src/health.rs:688). Every level above needs Level 1, so every node is drawn "Attestation Level 0/5", and a node with its key as "Issues Detected - Verification incomplete"'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SetupState.kt
  open_while: 'val l1Passed = binaryOk && binarySelfCheck == "verified"'
  blocked_on: 'CIRISServer, with CIRISVerify: one word for a passed self-check ("ok" is a literal on the node; "verified" is CIRISVerify''s and the AI assistant''s word, AttestationResult.binary_self_check). CIRISAgent v3.0.13 records the mismatch (routes/verify_status.py:26-31) and answers with its own value on its own port, which the app no longer reaches (section 6, question 4); not yet asked of CIRISServer'
- id: unsent-drawn-as-failed
  card: 'a check the node did not send is drawn as not reported, never as failed and never counted against a level (CSD/5 L3, L4: a not_sent fact is not a value)'
  code: 'getVerifyStatus defaults every absent check to false, and the tiers draw each with a cross in the error tone and count it: the DNS and HTTPS flags, env_ok, file_integrity_ok, module_integrity_ok, play_integrity_ok, registry_key_status (drawn "Not_checked" as pending, and still counted against Level 5), sources. CIRISServer v0.7.5 sends none of them (src/health.rs:664-702). Its own checks map is misread (parseChecks expects an object per check and the node sends a bool, so each becomes ok = false) and drawn nowhere, and role is dropped'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'dnsUsOk = \(data\["dns_us_ok"\] as\? JsonPrimitive\)\?\.content\?\.toBoolean\(\) \?: false'
- id: refresh-pressable-while-off
  card: 'Refresh, disabled while the read is out, cannot be pressed (CSD/5 L5: a disabled control is not an act)'
  code: 'the IconButton is given enabled = !loading, its testableClickable modifier is not, and that modifier adds a clickable of its own (enabled by default, TestAutomation.kt:347-367), so a press on the disabled glyph, a pointer''s or a driven one, sends the read again while one is out'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TrustPage.kt
  open_while: 'Modifier\.testableClickable\("btn_trust_refresh"\) \{'
- id: copy-pressable-while-off
  card: 'the Verify Log''s Copy, disabled while the answer has no log, cannot be pressed'
  code: 'the TextButton is given enabled = !diagnostics.isNullOrEmpty(), its testableClickable modifier is not, so a press on the greyed Copy still runs onCopyDiagnostics and puts the English words "No diagnostics" on the clipboard; on v0.7.5 that is every press'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TrustPage.kt
  open_while: 'Modifier\.testableClickable\("btn_copy_diagnostics"\) \{ onCopy\(\) \}'
- id: assistant-badge-is-node-version
  card: 'what is drawn as the AI assistant''s version is the AI assistant''s own report (CC 3.4.5: a running configuration is a self-report)'
  code: 'with an AI assistant attached the summary draws "AI assistant v{version}" (mobile.trust_agent_ver) from agent_version, which the node fills with its own version (CIRISServer v0.7.5 src/health.rs:671, env!("CARGO_PKG_VERSION"))'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TrustPage.kt
  open_while: 'mobile\.trust_agent_ver'
  blocked_on: 'CIRISServer: agent_version on GET /v1/system/verify-status carries the node''s version'
- id: parts-untagged
  card: 'the summary is card_trust_summary with its level (txt_trust_level); each tier is row_trust_tier.<tier> with its verdict (chip_trust_tier_verdict.<tier>) and, opened, its detail (txt_trust_tier_detail.<tier>); the Verify Log is card_trust_log and, opened, txt_trust_log_text'
  code: 'TrustSummaryCard, the tiers'' badges and contents, and DiagnosticsLogCard register no tag of their own (the tier header''s item_tier_<n> is its toggle), so a flow can press a tier open and cannot read whether it passed'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TrustPage.kt
  open_until: '(?s)\A(?=.*card_trust_summary)(?=.*txt_trust_level)(?=.*row_trust_tier)(?=.*chip_trust_tier_verdict)(?=.*txt_trust_tier_detail)(?=.*card_trust_log)(?=.*txt_trust_log_text)'
- id: words-built-in-code
  card: 'every word the page draws, speaks or copies is in the person''s language, from the bundle'
  code: 'the tier titles ("Binary Loaded", "Environment", "Registry Network", "Registry & Audit"), the checks lines, every explanation, the detail rows'' labels and values ("Registry Key", "Audit Trail", "Verified", "Pending"), "Verify Log", "Level Debug"''s rows, the icons'' spoken labels ("Back", "Refresh") and the words "No diagnostics" that the fifth tier''s Copy puts on the clipboard are English literals'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TrustPage.kt
  open_while: 'title = "Binary Loaded"|text = "Verify Log"|"No diagnostics"'
```

**Strings these need that the English bundle does not hold.** A line for a
check the node did not report (not "failed"). Strings that exist and fit:
`mobile.state_read_failed` and `mobile.state_read_failed_body` for `error`,
`mobile.state_loading` for `loading` and Refresh's reason,
`mobile.trust_no_diagnostics` for Copy's reason (without its second sentence,
which promises a re-run the node does not do).

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| the ladder | `GET /v1/system/verify-status` | CIRISServer | live, the node's own, no gate (v0.7.5 `src/health.rs:637-714`, merged `src/compose.rs:1165-1174`). Called by `getVerifyStatus` (`CIRISApiClient.kt:10272`) in both modes: the node serves it before its brain fallback. CIRISAgent v3.0.13 serves the same path on its own port with its attestation merged in (`routes/verify_status.py:196-200`); the app does not reach it (§2.1, §6 question 4) |
| substrate fabric versions | `GET /v1/system/fabric` (best-effort, never gates the page, `TrustPage.kt:117-124`) | **CIRISAgent** (v3.0.13 `routes/system/fabric.py:74`) | live, **agent-only** — CIRISServer v0.7.5 does not serve it (`routes.tsv` has no `system/fabric`), so it reaches the AI assistant through the node's brain fallback and is a bare 404 on a node with none; the card then quietly does not appear |
| the mobile device attestation (Play Integrity / App Attest) | `GET /v1/setup/verify-status` | **CIRISAgent** (v3.0.13 `routes/setup/attestation.py:297`) | live, and agent-only — correctly gated off on a node (`TrustPage.kt:88, 130-131`). **From this page it never starts against v0.7.5, with an AI assistant or without**: it waits for `level_pending: true`, the node always sends false (`health.rs:690`), and the AI assistant's answer that would say true is not read (§2.1) |
| Android: Play Integrity nonce → verify → report failure | `GET /v1/setup/play-integrity/nonce`, `POST …/verify`, `POST …/failed` | CIRISAgent v3.0.13 `routes/setup/attestation.py:544, 615, 658` | **live** — `CIRISApiClient.getPlayIntegrityNonce` / `verifyPlayIntegrity` / `reportPlayIntegrityFailed` (`CIRISApiClient.kt:12108, 12163, 12235`), driven by `androidApp/.../integrity/PlayIntegrityManager.kt:41, 96, 80`. The token then rides `GET /v1/setup/verify-status?mode=full` (`CIRISApiClient.kt:10301-10304`). Not re-read for this card |
| iOS: App Attest nonce → verify, and its status | `GET /v1/setup/app-attest/nonce`, `POST /v1/setup/app-attest/verify`, `GET /v1/setup/attestation-status` | CIRISAgent v3.0.13 `routes/setup/attestation.py:369, 442, 336` | live, **not called — there is no iOS half in the client at all**, not dead code: zero `app-attest` or `AppAttest` call sites in `shared/` (the only `DCAppAttest` mention is a doc comment, `models/federation/SelfLogin.kt:44`). An iPhone therefore never climbs the device rung Android can |
| (not this card) emit a CEG attestation | `POST /v1/auth/attestation` | CIRISServer v0.7.5 `src/auth/attestation.rs:29-41` — a person's client asking the node to record a claim it signed, answered with a named 501 at v0.7.5 (module doc `:1-6`), not a device attestation | mounted, **correctly not called.** It is not a "device attestation to the node", and it is not a read: verify status is `/v1/system/verify-status`, row one (`CIRISApiClient.kt:10313-10316`) |
| which family each rung IS | — | CIRISVerify | **both are emitted** — `attestation:license_validity` at `ciris-verify-core/src/federation_provenance.rs:107` (bundle field `attest_bundle.rs:160-162`), `provenance:build_manifest:{target}` via `BuildManifest::to_attestation_entries`. And there is no upstream "L4" to bind to: **CIRISVerify dropped the L1–L5 numbering from its wire strings in v3.7.0** (`docs/THREAT_MODEL.md:761` — "the ladder concept … now it lives only in consumer-side policy, where it belongs"). |

**The last row is why the five rungs are consumer-side policy, and the CSD must
say so rather than claim a CC rung.** The node's `verify-status` payload
(CIRISServer v0.7.5 `src/health.rs:664-702`) names none of the five
`attestation:*` families: it sends a coarse `max_level` of 0/2/4 plus
`checks: {verify_loaded, key_registered, audit_chain, hardware_backed}` — no
`module_integrity_ok`, no `file_integrity_ok`, which is exactly what
`TrustPage.kt:601-603` draws as "Level 4". The client ignores `max_level` too: it
computes the level itself (`calculateActualLevel`, `SetupState.kt:721-746`) and
shows the node's number only in "Level Debug" (`TrustPage.kt:624-633`). The
binding in §2 is defensible as this client's own policy. It cannot be justified
as CC 3.1.2's rung 4, because CIRISVerify no longer has one.

The node/agent split on this screen is handled well and is worth keeping when the
card moves: the node serves its own `verify-status`, so the tiers load on a bare
node; only the mobile device-attestation flow is agent-gated, and the 5-second
poll is dropped on a node because a substrate attestation is static
(`TrustPage.kt:97-115`). What the tiers then *say* on a node is not honest yet
(gaps `binary-check-vocabulary`, `unsent-drawn-as-failed`). And the split is
undone by the routing: with an AI assistant attached the page still reads the
node's answer, not the AI assistant's, so the agent-gated flow never starts
either (§6 question 4).

### A superseded manifest (design note, from CIRISPersist#1029)

**The case.** A registered CanonicalBuild manifest can carry the wrong wheel
hash: CIRISPersist#1029 is 20 rows across aarch64-linux and windows, for 53.0.1
through 53.1.8, under which a verifier older than CIRISVerify 20.1.0 passes a
v29 wheel as v53.1.8. The remedy re-posts the corrected rows. CIRISRegistry upserts on
`(project, version, target)` and keeps no history, so the re-post replaces the
bad row silently. CIRISRegistry#144 asks for append-only history and a
`superseded: [{previous_binary_hash, previous_manifest_hash, superseded_at}]`
member on the manifest reads. CC 3.1.2.1 calls such a rebuild a `supersedes`.

**How the Level 4 row (`provenance:build_manifest:{target}`) should read once
that member exists:**

* **The current manifest passes.** The row is green as usual. Under it, in
  the neutral tone: "Manifest re-registered {superseded_at}. It replaces one
  that carried the wrong hash (CIRISPersist#1029)." This is a fact about the
  registry's history, not a warning about this install.
* **This install matches only the superseded hash.** This is never green. The
  row reads "Matches a superseded manifest, not the current one" in the danger
  tone. That is the rollback case 20.1.0 closes on the verifier side.
* **A verdict computed before the supersede.** Any cached or reported Level 4
  result older than `superseded_at` reads "Checked against a manifest since
  replaced. Re-run." It is never shown as a pass or a fail.

**What the card does.** Nothing: the node's `verify-status` carries no
manifest identity, and the registry carries no history. So this is a design
note, not a `shows:` row. The same three readings apply to CSD-087's lookup
when its `build:registered:{target}` record grows the member. **It is not a
purge.** The re-post is the registry's own row, and CSD-108 §7 says so.

## 4. Flow (how)

Unwritten. More › this device › Trust, on a v0.7.5 node. What a flow can assert
today, from the tags the Kotlin has:

```yaml
expect:
  state: populated
  visible: [trust_tiers, item_tier_1, item_tier_5, item_diagnostics_log, btn_trust_refresh, btn_learn_more]
  absent: [trust_loading, btn_trust_retry, btn_trust_back]
```

A node with no federation key also draws `text_trust_not_attempted`; one with a
key does not. With an AI assistant attached, `trust_fabric_card` and five
`fabric_row_<name>` rows are drawn under the tiers. Pressing `item_tier_5` draws
`btn_l5_copy_diagnostics`. A flow cannot yet assert any verdict
(gap `parts-untagged`), and any flow that asserted Level 1 passing would fail on
every node (gap `binary-check-vocabulary`).

## 5. QA plan

**Platforms.** All five. The page reads the node in every mode, so all five
exercise the same answer; the 5 s read runs only where an AI assistant is
attached, and the device-attestation branch does not start against v0.7.5.

**Read from source, not observed on a node.** Everything in §2.1 and §3 was read
from source for this card: CIRISServer v0.7.5 (`d8beb4f`) —
`src/health.rs:619-714`, `src/compose.rs:1165-1174, 1605-1663`,
`src/proxy.rs:124-129, 281-284`, `python/ciris_server/routes.tsv`; CIRISAgent
v3.0.13 — `routes/system/fabric.py`, `middleware/held_allowlist.py:20-85`,
`dependencies/auth.py:169-185`, `middleware/rate_limiter.py:298-317`,
`routes/verify_status.py`, `logic/runtime/brain_adapter.py:56-117`,
`schemas/services/attestation.py` (`AttestationResult`); and the
client's `TrustPage.kt`, `SetupState.kt` (`calculateActualLevel`,
`VerifySources`), `CIRISApiClient.kt` (`getVerifyStatus`, `getFabricVersions`),
`NodeRoutes.kt`, `ShellDestination.kt`, `ScreenTopBar.kt`, `TestAutomation.kt`
(`testableClickable`) and `CIRISApp.kt`
(`Screen.Trust`). None of the `where:` clauses, none of the answers and none of
the drawings were observed on a node for this card.

**Not tested here.**
* Whether a rung's verdict is correct. The CSD asserts what is rendered; the
  claim itself is CIRISVerify's.
* The mobile attestation callback, which needs a real Play Integrity / App
  Attest token, and which this page does not start against v0.7.5.

**The recommendation, so it is on the record.** Trust should move to **My things
› This node** (done: CSD-149 §2.7 places it under More › this device). It is one install's integrity, identical in all five circles, and
CC 3.4.5 puts artifact-integrity verification explicitly outside "a subject's
conduct or capacity" — which is what a person opening Rules in the Local community
circle is looking for. The word "Trust" should go with it or be given up: CSD-050
shows that `LayerHubScreen` already has a section called Trust meaning
`trust:{job}:{version}`, and More's Rules entry (`nav_more_rules`) holds a row
labelled "Trust Root" (`nav.surface.accord`, CSD-067), so the word names two
different things on one destination, and neither is the one about people (gap
`named-trust`).

## 6. Open questions

1. **What the screen is called.** The card says not "Trust" (§1, §5); it does
   not say what instead ("Software check", "This device's integrity", …), and
   the row label and the page title move together. *Who decides:* the owner
   (CIRISClient), through the translate lane for the words.
2. **Rung 4.** Whether the screen's Level 4 (module and file integrity,
   `provenance:build_manifest:{target}`) should be labelled as CC 3.1.2's rung
   4 (`license_validity`), or whether the client's ladder should say it is its
   own policy (§2). *Who decides:* CIRISVerify, with CIRISConstitution for the
   ladder's order.
3. **What a node should send.** The node's answer cannot pass Level 2 and up
   (it runs none of those checks and says so in a comment, `health.rs:681-685`),
   so the page will read Level 0 or 1 on every node even once gap
   `binary-check-vocabulary` closes. Whether the ladder should be drawn for a
   node at all, or the node's own `checks` drawn in its place, is open. *Who
   decides:* the owner (CIRISClient), with CIRISServer for the answer's shape.
4. **Which answer the page reads with an AI assistant.** CIRISAgent v3.0.13
   answers `/v1/system/verify-status` on its own port with its attestation
   merged over the node's (`routes/verify_status.py:1-40`), and it was written
   for this page. Since the app sends every route to the node's port
   (`NodeRoutes.kt`, CIRISServer#1041), the node answers that path itself and
   the AI assistant's answer is never read: no Level 1 from its self-check, no
   `level_pending` to start the device check, no trust-root hosts, no file
   lists, no log. Whether the node should pass this one path to a folded AI
   assistant, the node's answer should carry the AI assistant's attestation, or
   the page should ask the AI assistant by another route is not ruled here.
   *Who decides:* CIRISServer, with CIRISAgent (whose answer it is); then the
   owner (CIRISClient) for what the page draws from it. Not yet filed.

## Known defects

* `GET /v1/system/verify-status` is served by the NODE (`health.rs:637`), before
  its brain fallback; `/v1/setup/verify-status` and `/v1/system/fabric` are
  agent-only, so on a node with no AI assistant the fabric card quietly
  disappears, and a fabric read that is refused or fails draws nothing either.
* **Unknown shown as failure.** Gap `unsent-drawn-as-failed`.
* **Level 0 everywhere.** Gap `binary-check-vocabulary`.
* **The AI assistant's attestation is never read.** With an AI assistant
  attached the page reads the node's answer, so the device check never starts
  and the level never rises from it (§2.1, §6 question 4).
* **Two disabled controls can be pressed.** Refresh while the read is out, and
  the Verify Log's Copy, which then copies "No diagnostics" (gaps
  `refresh-pressable-while-off`, `copy-pressable-while-off`).
* **A read failure is called an attestation failure.** `getVerifyStatus`
  catches everything and returns `loaded=false` with the message; the page does
  draw its error card for it (an earlier version of this card said the error
  state never fires), but as "Attestation Failed" (gap
  `read-failure-called-attestation-failed`).
* Node side: hardware type is hard-coded `SOFTWARE_ONLY` (v0.7.5
  `compose.rs:1171-1174`), so `max_level` never exceeds 2.
