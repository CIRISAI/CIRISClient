# CSD-052 — Trust (the attestation ladder, misnamed and misplaced)

**CSD**: CSD-052 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, Rules tab
**Flow**: unwritten

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can see whether the software on this device is what was published, on
every platform, with or without an AI assistant; and, where there is an AI
assistant, how far it has climbed the verification ladder: which checks passed,
which failed, and which were not made. Nothing is called wrong unless something
was found wrong, and none of it is a fact about the people in the circle.** Serves
**Integrity**: CC 3.1.2 says these prefixes *"serve integrity: each is a
checkable claim about how far a build, key, or license has climbed the trust
ladder"*, and CC 3.4.5 adds the part the placement gets wrong — artifact-integrity
verification *"scores builds, manifests, licenses and certificates — **not a
subject's conduct or capacity**"*.

**The card is called Trust and sat in the Rules tab of all five circles** in the
deleted grid (`Placement(NavSurface.Trust, Tab.RULES, ALL)`, until
CIRISClient#547; CSD-149 §2.7 now places it once, under More › this device). It is
`TrustPage`, a property of this one install, identical in all five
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
(`TrustPage.kt`). One more way in: the trust shield in the AI assistant's
conversation (`btn_trust_shield`, `InteractScreen.kt:1399`, wired to
`Screen.Trust` at `CIRISApp.kt:3282-3285`), drawn only where that conversation
is. The screen is drawn only inside the destinations shell (`CIRISApp.kt:2601-2605`,
`:6389-6418`).

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:manifest_state
    use: display-only
    type: string
    example: verified
    renders: "This device's own software check, on every install: the sentence for its state and reason (section 2.2), when it was checked, and the files that differ when the answer names them. The answer carries it since CIRISServer 0.7.7"
    tag: "txt_trust_check_state.device"
  - ceg: attestation:self_verify
    use: display-only
    type: bool
    example: true
    renders: "Level 1 — Binary loaded (section 2.3)."
    tag: "chip_trust_tier_verdict.1"
  - ceg: attestation:hardware_rooted
    use: display-only
    type: bool
    example: false
    renders: "Level 2 — Environment, and the phone's platform check (section 2.3)."
    tag: "chip_trust_tier_verdict.2"
  - ceg: attestation:registry_consensus
    use: display-only
    type: string
    example: "2/3"
    renders: "Level 3 — Registry cross-validation. n-of-3 sources: Registry, DNS, HTTPS, each with its own mark."
    tag: "chip_trust_tier_verdict.3"
  - ceg: "provenance:build_manifest:{target}"
    use: display-only
    type: bool
    example: true
    renders: "Level 4 — the AI assistant's code; also drawn as its own software check (section 2.2)."
    tag: "chip_trust_tier_verdict.4"
  - ceg: attestation:agent_integrity
    use: display-only
    type: bool
    example: false
    renders: "Level 5 — the registry key and the audit trail (section 2.3)."
    tag: "chip_trust_tier_verdict.5"
  - ceg: x_private:max_level
    use: display-only
    type: int
    example: 4
    renders: "The level this device computes, with an AI assistant only (section 2.3), and the line under it. The answer's own max_level is drawn in Level Debug only"
    tag: "txt_trust_level"
```

**Rung 4 is not CC's rung 4, and a CSD is where that has to be said.** CC 3.1.2's
ladder is `self_verify` → `hardware_rooted` → `registry_consensus` →
**`license_validity`** → `agent_integrity`. The screen's L4 is module and file
integrity (`TrustLadder.code`), which is `provenance:build_manifest:{target}`
territory, and `attestation:license_validity` is rendered nowhere. So the card
shows five rungs, four of which are CC's, in an order a reader will take for
CC's. Either the binding above is right and the label "Level 4" is wrong, or
CIRISVerify's ladder has diverged from CC 3.1.2; the CSD cannot settle that, and
the ask is on CIRISVerify (§3, §6 question 2).

Each verdict carries a tag whose text is the verdict (`chip_trust_tier_verdict.<n>`:
`passed`, `failed`, `unsettled`, `not_there`, `not_reported`, `not_available`), and
each software check two whose text is the state and the reason
(`txt_trust_check_state.<part>`, `txt_trust_check_reason.<part>`, `part` being
`device` or `assistant`). They are for a driver: no id is drawn.

```yaml csd:states
populated: {tag: "card_trust_check.device", renders: "this device's software check; with an AI assistant also its check, its level with a verdict line and what was and was not checked, the five tiers and the Verify Log, and the substrate components where the AI assistant listed them; then the versions the answer names and 'Learn more about CIRISVerify'"}
empty:     {tag: text_trust_not_attempted, renders: "with an AI assistant, and an answer that says attestation was not attempted or has not finished once: the verdict line reads 'Pending - Attestation not yet started' (mobile.trust_status_pending) in grey, above the same five tiers. Not an empty page"}
loading:   {tag: trust_loading, renders: "the progress affordance and mobile.trust_running, 'Running attestation checks...', in place of everything else"}
error:     {tag: btn_trust_retry, renders: "the ErrorCard — surfaceError tone, mobile.trust_failed ('Attestation Failed'), the failure's English text, and this retry button. It says the attestation failed when the read did (gap read-failure-called-attestation-failed)"}
```

The page's own tag, `state_trust_ladder`, carries which of `loading`, `error` and
`populated` it is in.

### 2.1 The screen as a function of its inputs (CSD/5)

Two reads, one block, no writes. The page asks for the answer when it opens and
draws it; Refresh and Retry ask again, and while a check is waiting a timed read
asks at the trust chip's pace. It also asks
`GET /v1/system/fabric` once, as it opens, and draws the substrate components
card from it if, and only if, the AI assistant listed them. The comments in
`csd:inputs` cite CIRISServer v0.7.5 (`d8beb4f`; v0.7.6's answer is the same,
`src/health.rs`), CIRISAgent v3.0.13 and CIRISAgent 3.1 (`release/3.1.0` at
`847c694`, released as v3.1.0-stable on 2026-12-22). What CIRISServer 0.7.7 adds
is read from its source (`src/health.rs:657-747`,
`src/self_manifest.rs:595-641`).

**Whose answer the page reads (since CIRISClient#618).** One call,
`getVerifyStatus` (`CIRISApiClient.kt:10283`), asks one of two routes, both on
the node's port (`platform/NodeRoutes.kt`), by the probed mode and never by a
version string (`:10326-10341`):

- **Node-only:** the node's own `GET /v1/system/verify-status`.
- **With an AI assistant, and before the mode is probed:** first
  `GET /v1/agent/verify-status`, which the node does not serve and passes to its
  AI assistant (brain fallback, `src/compose.rs:1612-1626`). CIRISAgent 3.1
  answers it with the node's answer and its own attestation over it
  (`routes/verify_status.py:203-212`, `merge` at `:185-200`). CIRISAgent v3.0.13
  has no such route: `/v1/agent` is a prefix the node passes to it, and a path
  under it that it does not serve is its 404 (`routes/node_proxy.py:225-235`).
  On a 404 the app reads the node's own answer instead, and does not ask the
  AI assistant's route again until the mode or the address changes
  (`CIRISApiClient.kt:287-291, 320, 10332-10336`). Before the mode is probed,
  any other answer that is not a 200 is not taken as the AI assistant's either:
  the node's own is read (`:10338`). Once the mode is probed as with an AI
  assistant, that answer is the read's answer, a refusal included.

**What the node answers.** Its own route, matched before the brain fallback, and it
cannot pass that path on (the AI assistant's handler of it asks the node for it: a
loop, 3.1 `routes/verify_status.py:42-47`). To v0.7.6 its answer carries no
`diagnostic_info`, `sources`, `env_ok`, DNS or HTTPS flags, `module_integrity_ok`,
`file_integrity_ok`, `registry_key_status` or file list, and no `manifest`. Each of
these is drawn as not reported and left out of the level (§2.3).

**What the AI assistant's 3.1 answer adds.** It keeps the node's value for what
the node says about itself (`NODE_OWNED`, `:76-93`) and takes the AI assistant's for
every other field of its `AttestationResult` (`:19-41`), with a field it has no value
for left out, never `null` (`exclude_none`, `:190`). A flag has a default, so it is
never left out: it is `false` both when a check failed and when nothing ran. Two
things tell those apart, and the page reads both:

- **Before the first attestation** the answer says `attestation_status: "pending"`
  (`:173-182`) and every flag is its default. None of them is read as a failure.
- **`module_integrity_ok: false`** is "files differ" only when a list or a count says
  which or how many (`python_failed_modules`, `files_failed_list`,
  `disk_agent_mismatch`, `registry_mismatch_files`, the summary's `failed`,
  `files_failed`, `python_modules_failed`). Files that are only missing are not
  failures there (`attestation/tree_verify.py`). With none, no record of the version
  was found, and the page says so.

A member the AI assistant has no field for passes through (`merge`), so the node's
`manifest` and `verify_version` reach the app with an AI assistant at 3.1.0 as well.
`level_pending` is true while its device check waits for the platform's token; the
page then asks the host for it (`deviceAttestationCallback`), with an AI assistant
only. That is the host's platform call, and the model leaves it out (CSD5 section 6,
items 4 and 5). When neither the node nor the AI assistant's attestation answered,
the 3.1 answer is a 200 with `loaded: false` and "The device check has not finished
yet.", which the page draws as its error card and reads again.

**The page reads `mode`** (`isNode`). Node-only it draws this device's check, the
CIRISVerify badge when it is sent, and the learn-more link: no level and no tiers,
which such an install could never raise. The badge "AI assistant v…" is drawn only
with an AI assistant (gap `assistant-badge-is-node-version`). The badge "CIRISVerify
v…" is `verify_version`, and there is none when the answer has no such member:
`version` is the node's own release. Both are untagged and not modelled.

```yaml csd:inputs
context: [mode]
local:
  # The open tier: TierCardsSection's expandedTier, one tier at a time. It is remembered inside the
  # page's answered branch, so it is forgotten when the loading or the error card replaces that branch. The
  # model checks one tier (CSD5 section 6, item 3).
  tier_open: {type: bool, lives_while: "verify = ok"}
  # The Verify Log opened: DiagnosticsLogCard's expanded, inside the same branch.
  log_open: {type: bool, lives_while: "verify = ok"}
reads:
  # The attestation: one call, getVerifyStatus (CIRISApiClient.kt:10283), to one of two routes on the node's port by the
  # probed mode (:10326-10341). No gate on either, and the client sends no session (:10300-10307, :10330).
  # NO `via:`, on purpose. A read names one route and this one asks two: GET /v1/agent/verify-status with an AI assistant
  # (and before the mode is probed), GET /v1/system/verify-status node-only and after the AI assistant's 404. And the
  # route map (packaging/check_csd_routes.py) sees neither: both are built as ".../verify-status$q", `q` being Refresh's
  # "?refresh=true" or "", and the map reads that `$q` as a path segment (GET /v1/agent/{}, GET /v1/system/{}). Naming
  # either would hide the other. `read verify` is recorded in the baseline's inputs_without_via until the map resolves it.
  #   node-only, and the fallback: GET /v1/system/verify-status, the node's own (CIRISServer v0.7.5
  #     src/health.rs:707-714, merged at src/compose.rs:1165-1174, matched before the brain fallback, :1612-1626).
  #     "Unauthenticated like /v1/system/health" (health.rs:635-636). 200 {data: {loaded, binary_ok, version,
  #     agent_version (the node's own CARGO_PKG_VERSION), role: fabric-node, hardware_type, hardware_backed,
  #     key_storage_mode, key_status, key_id, ed25519_fingerprint, attestation_status, registry_ok, audit_ok,
  #     binary_self_check, max_level, level_pending, attestation_mode, platform_os, platform_arch, checks, disclaimer}}.
  #     No refusal, and it takes no query, so Refresh's `?refresh=true` is the same read.
  #   with an AI assistant: GET /v1/agent/verify-status, which the node does not serve and so passes to its AI assistant
  #     (compose.rs:1612-1626; /v1/agent is among the AI assistant's own brain prefixes, 3.1 brain_adapter.py:75-90).
  #     CIRISAgent 3.1 (release/3.1.0, 847c694; routes/verify_status.py:203-212): it asks the node's /v1/system/verify-status
  #     with the same query (:130-156, 5 s) and answers 200 {data: merge(node, its last attestation)} (:185-200): the
  #     node's value for NODE_OWNED (:76-93), the AI assistant's AttestationResult for every other field it has a value
  #     for (schemas/services/attestation.py:53-275), the node's keys it has no field for (role, disclaimer) passed
  #     through. It reads; it never starts an attestation (:16-17), so `?refresh=true` re-runs nothing here either.
  #     The node did not answer: the AI assistant's result alone. No result yet: level_pending: true,
  #     attestation_status "pending", max_level 0 (:173-182). Neither: the same with loaded: false and error "The device
  #     check has not finished yet." (:49-52, :188-189), a 200 the page draws as its error card, as the note intends
  #     ("treats as not read and asks again"). The route is not on the AI assistant's held allowlist
  #     (middleware/held_allowlist.py:27-49): while its owner's stop stands a caller with no session, which this read
  #     is, gets 401 (:64-75); off the rate limiter's exempt list (middleware/rate_limiter.py:158-169), so a 429 too.
  #     CIRISAgent v3.0.13: no such route; /v1/agent is brain-owned there and an unserved path under it is 404 "Not
  #     Found" (routes/node_proxy.py:183-188, :225-235). On a 404 the client reads the node's route above and does not
  #     ask this one again until the mode or the address changes (CIRISApiClient.kt:287-291, :320, :10332-10336).
  #     Before the mode is probed, any answer but a 200 sends it to the node's route too (:10338).
  #   since 0.7.7 (CIRISClient#638): the node's data also carries `manifest`
  #     {project, version, target, state, reason_id, checked_at, row_id, standing, approval, files, files_failed_count,
  #     files_failed} and `verify_version`, and `?refresh=true` starts a check, at most one a minute. CIRISAgent 3.1.0 has
  #     no field of either name, so its answer passes both through (`merge`). `agent_manifest`, the same members for the
  #     AI assistant: pending (CIRISAgent), its name proposed. None of the three was seen on a node.
  #   ok: a 200 whose data says loaded: true. What the page branches on, and from whose answer:
  #   manifest: this device's own check, by `manifest.state`. absent: the answer has no such member (every node to
  #     0.7.6). unknown: a state this app does not list, or a member it cannot read (SoftwareManifest.parse).
  #   files_named: `manifest.files_failed` names files. Sent with a mismatch, to the owner's session or on the device
  #     itself; the client sends no session, so for now only on the device itself.
  #   attempted: false exactly when the summary draws "Pending - Attestation not yet started": attestation_status is
  #     "not_attempted" (the node's, when it holds no federation key) or "pending" (the AI assistant's, before its first
  #     attestation, when every flag is sent as false), and no check failed (TrustLadder.heading).
  #   pending: the AI assistant's answer is not settled: level_pending, attestation_status "pending", or its own check
  #     waiting (TrustPagePoll.waiting). Read only with an AI assistant.
  #   diagnostics: the answer carries diagnostic_info (attestation.py:68), which enables the Verify Log's Copy and is
  #     what the fifth tier's Copy copies. Never from the node.
  #   hosts_unreachable, hosts_disagree: the answer lists `sources` (attestation.py:214-217) with a host not reached, or
  #     two verified hosts whose bundles differ (VerifySources.of, SetupState.kt); the third tier then draws a
  #     note for each (TrustHostsNotes). Never from the node.
  #   disk_mismatch, registry_mismatch: the answer carries module_integrity_summary (attestation.py:174-177), which
  #     draws the fourth tier's unified view, and a non-empty disk_agent_mismatch or registry_mismatch_files
  #     (:187-193), each drawn as a toggle over its file list. Never from the node.
  #   The node's answer carries none of the last six; a `where:` reads the answer, not the context, so the model lets
  #   every answer carry them. Node-only the page draws nothing from them (the tiers are not there).
  # Any other answer is `failed`: no answer, a timeout (30 s), the node's 500 from its
  # panic layer (compose.rs:1663), the node's 502 when its AI assistant does not answer (src/proxy.rs:281-284), the AI
  # assistant's 401 or 429 above (v3.0.13's limiter is the same and also stands before its 404: there a 429 is not a
  # 404, so it fails the read and the route is asked again; middleware/rate_limiter.py:158-170, :328-339, keyed per IP
  # for a caller with no session, :259-272), a bare 404 on the node's route (a node too old to mount it), a body with no
  # `data`, a 200 with loaded: false. getVerifyStatus catches every one and
  # returns loaded = false with the message, which the page draws as its error card.
  # With an AI assistant the node's own answer is not read in their place once the mode is probed.
  verify:
    of: []
    carries:
      manifest: {type: enum, values: [absent, verified, files_match_with_caches, mismatch, not_registered, waiting, not_checkable, unknown], keyed_on: state}
      files_named: {type: bool, facet: data}
      attempted: {type: bool, facet: data}
      pending: {type: bool, facet: data}
      diagnostics: {type: bool, facet: data}
      hosts_unreachable: {type: bool, facet: data}
      hosts_disagree: {type: bool, facet: data}
      disk_mismatch: {type: bool, facet: data}
      registry_mismatch: {type: bool, facet: data}
    where:
      - "verify.manifest = mismatch or not verify.files_named"
  # GET /v1/system/fabric, the AI assistant's (CIRISAgent v3.0.13 routes/system/fabric.py:74-104, require_observer), which
  # a node with an AI assistant passes on (every route the node does not serve goes to the brain, CIRISServer v0.7.5
  # src/compose.rs:1612-1626; the node's routes.tsv has no system/fabric). Asked once, as the page opens
  # (TrustPage.kt), with the session (CIRISApiClient.kt:3501-3502).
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
  # a timeout (10 s, CIRISApiClient.kt:3494-3497), a body that does not decode. The page draws the card for `listed`
  # only; every other answer, and a failure, draws nothing.
  fabric:
    via: {verb: GET, path: /v1/system/fabric}
    of: []
    carries:
      answer: {type: enum, values: [listed, refused, declined, limited, not_here], keyed_on: kind, served_by: agent}
defs:
  answered: "verify = ok"
  # The answered page's second half: only with an AI assistant is there a level (CIRISClient#638).
  levelled: "verify = ok and mode = agent"
  fabric_listed: "verify = ok and fabric = ok and fabric.answer = listed"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TrustPage.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SoftwareCheckCard.kt
instances:
  # The page's one block: the loading card, the error card, or the answered page. The loading
  # card is also drawn before the first ask (`loading` starts true); the model's idle is the instant before it.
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
  # A software check (SoftwareCheckCard), one component drawn for each `part`: `device`, this device's, on every install,
  # and `assistant`, the AI assistant's, where there is one (section 2.2). The model checks one part, the device's; the
  # assistant's is the same drawing from its own answer. The state's and the reason's tags carry the ids as text for a
  # driver; what is drawn is the sentence.
  - {id: check, primitive: CardShell, of: verify, per: part, present: answered, was: "card_trust_check.$part"}
  - {id: check_state, primitive: FieldRow, of: verify, per: part, present: answered, was: "txt_trust_check_state.$part"}
  - {id: check_reason, primitive: FieldRow, of: verify, per: part, present: answered, was: "txt_trust_check_reason.$part"}
  - {id: check_files, primitive: FieldRow, of: verify, per: part, present: "answered and verify.files_named", was: "txt_trust_check_files.$part"}
  # The summary card (TrustSummaryCard), with an AI assistant only: "Attestation Level n/5", a level this device computes
  # (TrustLadder, section 2.3), the verdict line, and which levels passed, failed and were not checked.
  - {id: summary, primitive: CardShell, of: verify, present: levelled}
  - {id: level, primitive: FieldRow, of: verify, present: levelled}
  - {id: verdict, primitive: FieldRow, of: verify, present: "levelled and verify.attempted"}
  # The verdict line when the attestation was not attempted or has not finished once, and nothing failed.
  - {id: not_attempted, primitive: FieldRow, of: verify, present: "levelled and not verify.attempted", was: text_trust_not_attempted}
  # The five tiers (TierCardsSection), with an AI assistant only: a header with its badge, title and checks line,
  # coloured by its verdict.
  - {id: tiers, primitive: CardShell, of: verify, present: levelled, was: trust_tiers}
  - {id: tier, primitive: ItemRow, of: verify, per: tier, present: levelled, was: "row_trust_tier.$level"}
  - {id: tier_verdict, primitive: Chip, of: verify, per: tier, present: levelled, was: "chip_trust_tier_verdict.$level"}
  # What an opened tier says (L1Content ... L5Content): its explanation toggle and its detail rows.
  - {id: tier_detail, primitive: FieldRow, of: verify, per: tier, present: "levelled and tier_open", was: "txt_trust_tier_detail.$level"}
  # The third tier's notes (TrustHostsNotes, drawn when the answer lists `sources`): how many
  # trust-root hosts could not be reached, and that two disagree. Only the AI assistant's answer lists them. Drawn in
  # tier 3 only; the model checks one tier.
  - {id: hosts_unreachable, primitive: FieldRow, of: verify, present: "levelled and tier_open and verify.hosts_unreachable"}
  - {id: hosts_disagree, primitive: FieldRow, of: verify, present: "levelled and tier_open and verify.hosts_disagree"}
  # The Verify Log card (DiagnosticsLogCard), with an AI assistant only, and, opened, its text: the log, or "Not
  # reported" (mobile.trust_not_reported) when the answer carries none.
  - {id: log, primitive: CardShell, of: verify, present: levelled}
  - {id: log_text, primitive: FieldRow, of: verify, present: "levelled and log_open"}
  # The substrate components (FabricVersionsCard), drawn under an answered page when the AI assistant listed
  # them: one row per component, its runtime version and its registry-hash status ("Pending" for all five on v3.0.13).
  - {id: fabric, primitive: CardShell, of: fabric, present: fabric_listed, was: trust_fabric_card}
  - {id: component, primitive: ItemRow, of: fabric, per: component, present: fabric_listed, was: "fabric_row_${c.name}"}
```

```yaml csd:acts
acts:
  # Not a press: the page asks both as it opens.
  - {id: entry, present: "verify = idle", effect: [{ask: verify}, {ask: fabric}]}
  # Not a press: the page reads again while something is waiting, every 5 s for a minute and then doubling to 60 s
  # (TrustPagePoll, at TrustChipPoll's pace), and at no other state. What waits: this device's check; with an AI
  # assistant also its own answer, and a read that failed (its "not finished yet" is one). Leaving the page ends it.
  - {id: poll, present: "(verify = ok and (verify.manifest = waiting or (mode = agent and verify.pending))) or (mode = agent and verify = failed)", effect: [{ask: verify}]}
  # The top bar's refresh: one GET with ?refresh=true, and what comes back is drawn. Disabled while a refresh or retry
  # is out.
  - {id: refresh, enabled: "verify != pending", reason: mobile.state_loading, effect: [{ask: verify}], was: btn_trust_refresh}
  # The error card's retry.
  - {id: retry, present: "verify = failed", effect: [{ask: verify}], was: btn_trust_retry}
  # A tier's header opens it, or closes it (ExpandableTierCard).
  - {id: open_tier, per: tier, present: levelled, effect: [{toggle: tier_open}], was: "item_tier_$level"}
  # "Copy Diagnostics" in the fifth tier's opened content: copies diagnostic_info, or the English words "No
  # diagnostics" when there is none. Drawn only in tier 5; the model checks
  # one tier.
  - {id: copy_tier_log, present: "levelled and tier_open", effect: [], was: btn_l5_copy_diagnostics}
  # The Verify Log's header opens it.
  - {id: open_log, present: levelled, effect: [{toggle: log_open}], was: item_diagnostics_log}
  # The Verify Log's Copy: enabled only when the answer carries diagnostic_info, which only the AI assistant's answer
  # can. It says nothing about why it is off (gap copy-reason). The clipboard is not the screen: no effect.
  - {id: copy_log, present: levelled, enabled: "verify.diagnostics", reason: mobile.trust_not_reported, effect: [], was: btn_copy_diagnostics}
  # The fourth tier's unified view (L4ContentUnified): a toggle over the files whose disk hash and AI
  # assistant's hash differ, and one over the files whose hash differs from the registry's, each drawn when its map is
  # not empty. Each opens a list of paths that carries no tag, which the model does not follow (no effect). Only the AI
  # assistant's answer carries the maps. Drawn in tier 4 only; the model checks one tier.
  - {id: disk_agent_mismatch, present: "levelled and tier_open and verify.disk_mismatch", effect: [], was: item_disk_agent_mismatch}
  - {id: registry_mismatch, present: "levelled and tier_open and verify.registry_mismatch", effect: [], was: item_registry_mismatch}
  # "Learn more about CIRISVerify": opens https://ciris.ai/trust in the browser, outside the app.
  - {id: learn_more, present: answered, effect: [], was: btn_learn_more}
```

**Reading the blocks.** Nothing on this screen writes. It asks one question,
of the AI assistant where there is one and of the node where there is none (or
where the AI assistant is older than 3.1), and draws this device's software check
from the answer and, with an AI assistant, that one's check and its level; it
asks the AI assistant, once, which substrate components it runs. While the
question is out the page is the loading card and nothing of an earlier answer is
drawn; Refresh is disabled and says why (gap `refresh-reason`: it says nothing
today). When no answer can be read, the page is the error card with Retry. When
an answer is read, the page draws this device's check and the learn-more link; with
an AI assistant also its check, the summary, the five tiers, the Verify Log with its
Copy (enabled only when the answer carries a log) and, if it listed them, the
substrate components. An opened tier also draws the hosts' notes and the
file-mismatch toggles the answer calls for. An opened tier and an opened log close
when the page next draws the loading or error card, as the Kotlin forgets them
there. The timed read is modelled as the same ask, which drops the answer first; the
code keeps the page drawn while a timed read is out (gap `poll-keeps-answer`). The
two copies, the mismatch toggles and the learn-more link change nothing on the
screen the model follows (`effect: []`). The device check the AI assistant's answer
can ask for is the host's, and is left out (§2.1).

**What the gated blocks leave out, and why it is a draft.** The fence below is
not checked by the gate, which reads only the `id:`s it names.

```yaml csd5-draft
acts:
  # The top bar's back arrow: ScreenTopBar's navigationIcon on a window that is not compact. Inside the shell
  # ScreenTopBar draws no navigationIcon (ui/shell/ScreenTopBar.kt:84-106), and this page is drawn only inside it
  # (CIRISApp.kt:2601-2605, :6389-6418). The shell's own back leaves.
  - {id: back, effect: [{leave: true}]}
```

*Why it is a draft.* The back arrow is in the Kotlin and is drawn in no state a
person can reach: this page is drawn only inside the shell, whose top bar draws
no navigation icon. As a gated act it would be one never present (L9). *What
moves it.* Nothing; deleting it from `TrustPage.kt` deletes its entry. The file
sections of L4 (`CollapsibleFileSection`) and the explanation toggles of every tier
(`ExplanationDropdown`) build their tags from a transformed title that the gate does
not read; both are part of `tier_detail`.

### 2.2 A software check (one component, drawn for each part)

`SoftwareCheckCard`, given a title: "This device" for `manifest`, "AI assistant" for
`agent_manifest`. The check's `state` decides what is drawn and its `reason_id`
which sentence says it (`self_manifest.*`, in every bundle). It is read by the
member and never by a version. A node sends `manifest` since 0.7.7;
`agent_manifest`: pending (CIRISAgent).

| `state` | colour | the line when the reason has no sentence |
|---|---|---|
| `verified` | good, and the only one that is | `self_manifest.verified` |
| `files_match_with_caches` | neutral | `self_manifest.files_match_with_caches`, with `{caches}` from `files.caches`, or "unknown" |
| `mismatch` | problem, and the only one that is | `self_manifest.files_differ` |
| `not_registered` | neutral; needs attention for `record_withdrawn`, `row_refused` and `approval_refused` | `mobile.trust_check_incomplete` |
| `waiting` | neutral | `mobile.trust_check_incomplete` |
| `not_checkable` | neutral | `mobile.trust_check_incomplete` |
| a state not in this list, or a member that cannot be read | neutral | "Unknown" (`mobile.settings_unknown`), whatever the reason |
| no member | neutral | "Not reported" (`mobile.trust_not_reported`) |

* A reason that states an outcome (`verified`, `files_match_with_caches`,
  `files_differ`) is said only under that outcome's state.
* Under the sentence, each only when the answer carries it: how many files were
  checked, passed, not checked and failed (each its own count; "not checked" is never
  added to the failures), when it was checked, and the paths that differ.
* `files` is null until the files were compared. 0.7.7 sends `checked`, `passed`,
  `failed`, `missing`, `unexpected`, `caches`, `not_files`, `unreadable` and `reason`
  in it. `checked`, `passed`, `not_checked` and `caches` are read as counts; any
  other member, and one that is not a count, is left out.
* `row_id`, `standing` and `approval` are not drawn.

**The AI assistant's, until it sends `agent_manifest`**, from the same component:

| its answer | drawn as |
|---|---|
| a list or count of files that differ (§2.1) | `mismatch`, with the paths, at most 20 |
| `module_integrity_ok: true` | `verified` |
| no `module_integrity_ok` | not reported |
| `false`, before its first attestation | `waiting` (`not_checked_yet`) |
| `false` on a phone | `not_checkable` (`phone_app`): this check is not available there |
| `false`, and no record in the summary | `not_registered` (`not_registered`) |
| `false`, a record, and nothing that differs (files it lists are missing) | `not_checkable`, with the general line |

**Asking again.** While a check is `waiting` and the page is open, every 5 s for a
minute, then doubling to every 60 s, counted from the answer and never sooner than that
answer took, up to 30 s (CIRISClient#647); any other state ends it, and so does leaving
(`TrustPagePoll`). Refresh is one GET with `?refresh=true`, and what comes back is
drawn. The device starts at most one check a minute, so what comes back may be the
last one, and no sentence promises more.

**What each install sees.**

| install | this device | AI assistant | level |
|---|---|---|---|
| node-only, to 0.7.6 | "Not reported" | not drawn | none |
| node-only, 0.7.7 and later | its state | not drawn | none |
| AI assistant before 3.1 (its 404, then the node's answer), to 0.7.6 | "Not reported" | "Not reported" | 1: the self-check passed, L2 to L4 not reported. "Nothing was found wrong." (gap `level-beside-an-older-assistant`) |
| AI assistant before 3.1, 0.7.7 and later | its state | "Not reported" | 0, read from this device's answer, whose `binary_ok` is false because it ran no self-check (gap `level-beside-an-older-assistant`) |
| 3.1.0 on a desktop, version registered, no identity key | as the node above | files match | 4, "AI assistant validated - Awaiting identity confirmation"; L1 not checked |
| 3.1.0 on a desktop, version not registered | as the node above | no published record found | 3, "Nothing was found wrong."; L1 and L4 not checked |
| 3.1.0 on a desktop, files differ | as the node above | files differ, and which | 3, "Issues Detected" |
| 3.1.0 on a phone, device check passed | as the node above | can't be compared on phones | 3, "Nothing was found wrong."; L4 not checked |
| 3.1.0 on a phone, device check waiting | as the node above | the same | 1, "Nothing was found wrong." |
| 3.1.0 on a phone, device check failed | as the node above | the same | 1, "Issues Detected" |

### 2.3 The level, with an AI assistant

`TrustLadder` (`viewmodels/TrustLadder.kt`). Every row is a row of `TrustLadderTest`.
**The level is the highest one that passed with nothing failed, unsettled or missing
below it.** "Left out" is a check that neither passes nor holds the level back.
"Holds" is a check that is not a failure and that no level is claimed past.
**Levels 4 and 5 need level 4 itself to have passed**: they are claims about the AI
assistant's code, and one never checked holds the level at 3, whatever level 5 says.

| level: check | platform | value, or absent | drawn | the level |
|---|---|---|---|---|
| 1: `binary_self_check` | any | `verified` (the AI assistant's word) or `ok` (the node's), and `binary_ok` not false | passed | passes |
| | any | `failed`, `mismatch`, `tampered`, `signature_invalid`; or `binary_ok` false beside a passed word or no word | failed | stops |
| | any | `unavailable:…` (every desktop, where CIRISVerify is inside the device's own library) | not available | left out |
| | any | absent | not reported | left out |
| | any | any other word | pending | holds |
| 1: `function_self_check` | any | `verified` | passed | not counted |
| | any | failed, beside a passed self-check | failed; the heading says so | not lowered, as before |
| | any | a function is named in `functions_failed_list`, and no passed self-check | failed | stops |
| | any | failed, none named, self-check unavailable (the same missing manifest) | not available | left out |
| | any | absent, or `unavailable:…` | not reported, not available | left out |
| 2: `env_ok` | any | true / false / absent | passed / failed / not reported | passes / stops / left out |
| 2: device check (`play_integrity_ok`, and the host's live result) | phone | passed | passed | passes |
| | phone | `level_pending`, or being asked now | pending | holds |
| | phone | false, or the host's result is a failure or an error | failed | stops |
| | phone | the host says it is not supported | pending | holds: a check made impossible never reads higher than one that failed |
| | phone | absent | not reported | left out; level 2 itself is not passed |
| | desktop | anything but passed | not available | left out |
| | not sent | false | failed | stops: nothing is excused on an unread platform |
| 3: trust-root hosts (`sources`) | any | one verified, none disagreeing; or, with no list, 2 of 3 agree | passed | passes |
| | any | two disagree; or one was reached and none verified; or, with no list, 1 of 3 | failed | stops |
| | any | none reached | pending: not a failure | holds |
| | any | absent | not reported | left out |
| 4: the AI assistant's code (§2.2) | any | files differ, whatever else is said | failed | stops |
| | any | `module_integrity_ok` true, or its own check `verified` | passed | passes |
| | desktop | false, no record of the version | incomplete | holds |
| | phone | false, and nothing differs | not available, and why (§2.2) | holds at 3 |
| | any | absent | not reported | holds at 3 |
| | any | its own check needs attention (a withdrawn or refused record) | incomplete | holds |
| 5: `registry_key_status` | any | active | passed | passes |
| | any | inactive, revoked, expired, invalid | failed | stops |
| | any | `not_found` | as sent, neutral | holds at 4 |
| | any | `not_checked`, any other word / absent | pending / not reported | level 5 is not passed |
| 5: `audit_ok` | any | true / false / absent | passed / failed / not reported | passes / stops / level 5 is not passed |

* **Colour.** Red is a failed check and nothing else, green a passed one. Pending, not there,
  not reported and not available are grey.
* **A level with two checks** is as good as the worse one: failed, then pending, then
  not there, then not reported. One that is not available leaves it to the other.
* **Before the first attestation** (`attestation_status: "pending"`) a false is not a
  value: every check of the AI assistant's is pending. `audit_ok` is the node's own.
* **A key held by software** (`hardware_backed` false) is drawn in amber on levels 1
  and 2 and lowers neither. Level 2's card used to fail on it while the level passed.
* **Level 5 with a check left out below level 4** is never called full: that line and its green are
  for five levels passed.

**The heading**, first that holds: a check failed → "Issues Detected"; not attempted,
or not finished once → "Pending - Attestation not yet started"; all five passed →
"Identity Validated"; level 4 → "AI assistant validated - Awaiting identity
confirmation"; else "Nothing was found wrong." Under it, by number: which levels
passed, which failed, and which were not checked.

### 2.4 Where the code is behind the card

Each entry is a place where the Kotlin does something other than what §2 and
§2.1 say, with a pattern that holds while it is so. `check_csd_code_gaps.py`
fails when an entry's pattern stops holding, so closing a gap means deleting its
entry in the same commit.

```yaml csd:code_gaps
- id: named-trust
  card: 'the row and the title name what the screen shows: this install''s software attestation, attestation/provenance (CC 3.1.2, 3.4.5). Not "Trust", which CC keeps for trust:{job}:{version}, the root a node obeys (CC 3.1.1), and which a person reads as about people (licensure:*, capacity:*). What it is called instead is the owner''s to choose (section 6, question 1)'
  code: 'the More row is labelled nav.surface.trust ("Trust") and the page''s title is mobile.screen_trust_security ("Trust & Security")'
  issue: 'CIRISClient#722'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/nav/EpistemicNav.kt
  open_while: 'labelKey = "nav\.surface\.trust"'
- id: read-failure-called-attestation-failed
  card: 'a read that could not be read is the error state: "Couldn''t read this" and its second line (mobile.state_read_failed, mobile.state_read_failed_body). It says nothing about the attestation, which nobody read'
  code: 'getVerifyStatus catches every failure (no answer, a timeout, any status but 200, a body with no data) and returns loaded = false with the message, and the page draws that, and a 200 that says loaded: false, as ErrorCard: "Attestation Failed" (mobile.trust_failed) over the English exception text. Since #618, with the mode probed as with an AI assistant, that includes the node''s 502 when its AI assistant does not answer and the AI assistant''s 401 (its owner''s stop; the read sends no session) or 429, none of them about the attestation'
  issue: 'CIRISClient#695'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TrustPage.kt
  open_while: 'text = localizedString\("mobile\.trust_failed"\)'
- id: poll-keeps-answer
  card: 'the timed read is an `ask`, and the model''s `ask` drops the old answer first (CSD/5 L3): as modelled the page is the loading card on every timed read'
  code: 'while a check is waiting the page asks again and keeps the last answer drawn while that read is out; the answer replaces it, so a timed read that fails draws the error card and one that succeeds the page again, and Refresh stays enabled while a timed read is out. The code is right for a timed read; the model cannot say so (CSD5 section 6, as CSD-016 has it)'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/TrustPagePoll.kt
  open_while: 'pace\.pause\(paceMs'
  blocked_on: 'CIRISConstitution: a timed read that keeps its answer cannot be written in CSD/5 yet'
- id: refresh-reason
  card: 'Refresh, disabled while the read is out, says why (mobile.state_loading)'
  code: 'the refresh glyph is disabled while a refresh or retry is out, with no words'
  issue: 'CIRISClient#700'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TrustPage.kt
  open_until: 'mobile\.state_loading'
- id: copy-reason
  card: 'the Verify Log''s Copy, disabled while the answer has no log, says why beside it (mobile.trust_not_reported)'
  code: 'Copy is a greyed TextButton with no words; "Not reported" is drawn only inside the opened log'
  issue: 'CIRISClient#722'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TrustPage.kt
  open_while: 'enabled = !diagnostics\.isNullOrEmpty\(\)'
- id: assistant-badge-is-node-version
  card: 'what is drawn as the AI assistant''s version is the AI assistant''s own report (CC 3.4.5: a running configuration is a self-report)'
  code: 'with an AI assistant attached the page draws "AI assistant v{version}" (mobile.trust_agent_ver) from agent_version. Where the node''s answer is read with an AI assistant (one before 3.1, after its 404; or before the mode is probed, after a refusal) that is the node''s own version (CIRISServer v0.7.5 src/health.rs:671, env!("CARGO_PKG_VERSION")). From the AI assistant''s 3.1 answer it is the AI assistant''s (agent_version is not node-owned, CIRISAgent 3.1 routes/verify_status.py:30-35)'
  issue: 'CIRISClient#722'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TrustPage.kt
  open_while: 'mobile\.trust_agent_ver'
  blocked_on: 'CIRISServer: agent_version on GET /v1/system/verify-status carries the node''s version; an AI assistant from 3.1 answers /v1/agent/verify-status, so this is left for one before 3.1'
- id: words-built-in-code
  card: 'every word the page draws, speaks or copies is in the person''s language, from the bundle'
  code: 'the tier titles ("Binary Loaded", "Environment", "Registry Network", "Registry & Audit"), the checks lines, every explanation, the detail rows'' labels and values ("Registry Key", "Audit Trail", "Verified", "Pending"), "Verify Log", "Level Debug"''s rows, the icons'' spoken labels ("Back", "Refresh") and the words "No diagnostics" that the fifth tier''s Copy puts on the clipboard are English literals'
  issue: 'CIRISClient#722'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TrustPage.kt
  open_while: '"Binary Loaded"|text = "Verify Log"|"No diagnostics"'
- id: level-beside-an-older-assistant
  card: 'a level is drawn from the AI assistant''s own answer; this device''s answer alone makes none (section 2.2)'
  code: 'beside an AI assistant before 3.1, whose /v1/agent/verify-status is a 404, the ladder is computed from this device''s own answer: level 1 to 0.7.6, and on 0.7.7 and later level 0 of 5, beside "Nothing was found wrong."'
  issue: 'CIRISClient#722'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TrustPage.kt
  open_while: 'val ladder = TrustLadder\.of\(status, deviceAttestationResult, deviceAttestationLoading\)\s*TrustSummaryCard\(status, ladder\)'
```

Strings that exist and fit the entries above: `mobile.state_read_failed` and
`mobile.state_read_failed_body` for `error`, `mobile.state_loading` for `loading`
and Refresh's reason.

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| the ladder, with an AI assistant | `GET /v1/agent/verify-status` | **CIRISAgent** 3.1 (v3.1.0-stable; `routes/verify_status.py:203-212`): the node's `data` with the AI assistant's attestation over it, the same shape (`merge`, `:185-200`); a v0.7.5 node passes the path to its AI assistant (brain fallback, `src/compose.rs:1612-1626`) | read by `getVerifyStatus` (`CIRISApiClient.kt:10283`, the choice at `:10326-10341`) whenever the probed mode is AGENT (never by a version string), and before the mode is probed; `VerifyStatusSourceTest`. CIRISAgent v3.0.13 has no such route: a brain path it does not serve is its 404 (`routes/node_proxy.py:225-235`), and the app then reads the node's row below and does not ask again until the mode or the address changes (`CIRISApiClient.kt:287-291, 320`) |
| the ladder, node-only (and the fallback) | `GET /v1/system/verify-status` | CIRISServer | live, the node's own, no gate (v0.7.5 `src/health.rs:637-714`, merged `src/compose.rs:1165-1174`). The node answers it **itself**, and cannot pass it on: the AI assistant's handler of the same path asks the node for it (a loop, 3.1 `routes/verify_status.py:42-47`). Read node-only, after the AI assistant's 404, and, before the mode is probed, when the AI assistant's answer is not a 200 (`CIRISApiClient.kt:10328-10338`). Read with an AI assistant (CIRISClient 0.6.16 to #618), it hid the AI assistant's level and its pending device check (the owner's phone on 3.0.13: 1 of 5 where 3.0.11 read 4). CIRISAgent v3.0.13 serves this path on its own port too (`routes/verify_status.py:196-200`), which the app does not reach |
| this device's own software check | `manifest` and `verify_version` on `GET /v1/system/verify-status`; `?refresh=true` starts one, at most one a minute | CIRISServer | **live since 0.7.7** (`src/health.rs:657-747`; CIRISClient#638). Read by the member. Today the read carries no session, so `files_failed` is there only when the app runs on the device it asks (loopback) |
| the AI assistant's own software check | `agent_manifest` on `GET /v1/agent/verify-status`, the same members | CIRISAgent | **pending (CIRISAgent)**, its name proposed. Until then `module_integrity_ok`, its summary and its lists (§2.2) |
| substrate fabric versions | `GET /v1/system/fabric` (best-effort, never gates the page) | **CIRISAgent** (v3.0.13 `routes/system/fabric.py:74`) | live, **agent-only** — CIRISServer v0.7.5 does not serve it (`routes.tsv` has no `system/fabric`), so it reaches the AI assistant through the node's brain fallback and is a bare 404 on a node with none; the card then quietly does not appear |
| the mobile device attestation (Play Integrity / App Attest) | `GET /v1/setup/verify-status` | **CIRISAgent** (v3.0.13 `routes/setup/attestation.py:297`) | live, and agent-only — correctly gated off on a node. It starts from this page only when the answer says `level_pending: true` and the host gave the page a device-attestation callback. The node's answer does not say true, so with an AI assistant before 3.1 it never starts; the AI assistant's 3.1 answer says true while its device check waits (3.1 `routes/verify_status.py:8-14, 173-182`), and then it does (§2.1) |
| Android: Play Integrity nonce → verify → report failure | `GET /v1/setup/play-integrity/nonce`, `POST …/verify`, `POST …/failed` | CIRISAgent v3.0.13 `routes/setup/attestation.py:544, 615, 658` | **live** — `CIRISApiClient.getPlayIntegrityNonce` / `verifyPlayIntegrity` / `reportPlayIntegrityFailed` (`CIRISApiClient.kt:15143, 15198, 15262`), driven by `androidApp/.../integrity/PlayIntegrityManager.kt:41, 96, 80`. The token then rides `GET /v1/setup/verify-status?mode=full` (`CIRISApiClient.kt:10312-10314`). Not re-read for this card |
| iOS: App Attest nonce → verify, and its status | `GET /v1/setup/app-attest/nonce`, `POST /v1/setup/app-attest/verify`, `GET /v1/setup/attestation-status` | CIRISAgent v3.0.13 `routes/setup/attestation.py:369, 442, 336` | live, **not called — there is no iOS half in the client at all**, not dead code: zero `app-attest` or `AppAttest` call sites in `shared/` (the only `DCAppAttest` mention is a doc comment, `models/federation/SelfLogin.kt:44`). An iPhone therefore never climbs the device rung Android can |
| (not this card) emit a CEG attestation | `POST /v1/auth/attestation` | CIRISServer v0.7.5 `src/auth/attestation.rs:29-41` — a person's client asking the node to record a claim it signed, answered with a named 501 at v0.7.5 (module doc `:1-6`), not a device attestation | mounted, **correctly not called.** It is not a "device attestation to the node", and it is not a read: verify status is rows one and two (`CIRISApiClient.kt:10326-10341`) |
| which family each rung IS | — | CIRISVerify | **both are emitted** — `attestation:license_validity` at `ciris-verify-core/src/federation_provenance.rs:107` (bundle field `attest_bundle.rs:160-162`), `provenance:build_manifest:{target}` via `BuildManifest::to_attestation_entries`. And there is no upstream "L4" to bind to: **CIRISVerify dropped the L1–L5 numbering from its wire strings in v3.7.0** (`docs/THREAT_MODEL.md:761` — "the ladder concept … now it lives only in consumer-side policy, where it belongs"). |

**The last row is why the five rungs are consumer-side policy, and the CSD must
say so rather than claim a CC rung.** The node's `verify-status` payload
(CIRISServer v0.7.5 `src/health.rs:664-702`) names none of the five
`attestation:*` families: it sends a coarse `max_level` of 0/2/4 plus
`checks: {verify_loaded, key_registered, audit_chain, hardware_backed}` — no
`module_integrity_ok`, no `file_integrity_ok`, which is what the page draws as
"Level 4". The client ignores `max_level` too: it computes the level itself
(`TrustLadder`, §2.3) and shows the answer's number only in "Level Debug". The
binding in §2 is defensible as this client's own policy. It cannot be justified
as CC 3.1.2's rung 4, because CIRISVerify no longer has one.

The page keeps the two apart: this device's own check on every install, and the
AI assistant's check, level and phone's platform check only where there is one.
With an AI assistant the page reads its answer since #618; one before 3.1 answers
404 there and the page reads the node's (§2.1, §2.2, §6 question 4).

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

Unwritten. More › this device › Trust, node-only on a v0.7.6 node:

```yaml
expect:
  state: populated
  visible: [state_trust_ladder, card_trust_check.device, txt_trust_check_state.device, btn_trust_refresh, btn_learn_more]
  absent: [trust_loading, btn_trust_retry, btn_trust_back, card_trust_check.assistant, card_trust_summary, trust_tiers]
```

`txt_trust_check_state.device` reads `not_reported` there and the check's state from
0.7.7 on. With an AI assistant, `card_trust_check.assistant`, `card_trust_summary`,
`txt_trust_level`, `trust_tiers`, five `item_tier_<n>` and `item_diagnostics_log`
are drawn too, and `trust_fabric_card` with five `fabric_row_<name>` rows. Pressing
`item_tier_5` draws `btn_l5_copy_diagnostics`. What each install reads is §2.2's
last table; `TrustPageTest` holds it against a stub, not a node.

## 5. QA plan

**Platforms.** All five. Node-only the page reads the node's answer; with an
AI assistant it reads the AI assistant's at 3.1 and the node's after a 404
before it. The timed read runs while a check is waiting, and the
device-attestation branch starts only from the AI assistant's 3.1 answer, where
the host gave the page its callback.

**Read from source, not observed on a node.** Everything in §2.1 and §3 was read
from source for this card: CIRISServer v0.7.5 (`d8beb4f`) —
`src/health.rs:619-714`, `src/compose.rs:1165-1174, 1605-1663`,
`src/proxy.rs:124-129, 281-284`, `python/ciris_server/routes.tsv`; CIRISAgent
v3.0.13 — `routes/system/fabric.py`, `middleware/held_allowlist.py:20-85`,
`dependencies/auth.py:169-185`, `middleware/rate_limiter.py:298-317`,
`routes/verify_status.py`, `routes/node_proxy.py:183-188, 218-235`,
`logic/runtime/brain_adapter.py:56-117`,
`schemas/services/attestation.py` (`AttestationResult`); CIRISAgent 3.1
(v3.1.0-stable) — `routes/verify_status.py`,
`middleware/held_allowlist.py`, `middleware/rate_limiter.py:158-169`,
`logic/runtime/brain_adapter.py:75-90`, `schemas/services/attestation.py`; and the
client's `TrustPage.kt`, `TrustLadder.kt`, `SoftwareCheck.kt`,
`TrustPagePoll.kt`, `SetupState.kt` (`VerifySources`), `CIRISApiClient.kt` (`getVerifyStatus`, `getFabricVersions`),
`NodeRoutes.kt`, `ShellDestination.kt`, `ScreenTopBar.kt`, `TestAutomation.kt`
(`testableClickable`) and `CIRISApp.kt`
(`Screen.Trust`). None of the `where:` clauses, none of the answers and none of
the drawings were observed on a node for this card.

**Not tested here.**
* Whether a rung's verdict is correct. The CSD asserts what is rendered; the
  claim itself is CIRISVerify's.
* `manifest`, `verify_version`, `agent_manifest` and a check started by Refresh, on
  a node: none is released. `TrustPageTest` and `SoftwareCheckTest` read stub
  answers in the agreed shape.
* What it looks like on each of the five platforms, with an AI assistant (its code
  check open) and without: the stills CIRISClient#638 asks for.
* The mobile attestation callback, which needs a real Play Integrity / App
  Attest token, and which this page starts only from the AI assistant's 3.1
  answer (never against the pins).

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
3. **What the page draws node-only.** *Settled* (kept here so the number still
   points somewhere). No level: this device's own software check in its place
   (§2.2). *Decided by:* the owner (CIRISClient#638), with CIRISServer for the
   answer's shape (sent since 0.7.7).
4. **Which answer the page reads with an AI assistant.** *Settled* (kept here
   so the number still points somewhere). CIRISAgent serves its merged answer
   at a path the node does not serve and so passes on,
   `GET /v1/agent/verify-status` (3.1, `routes/verify_status.py:42-47,
   203-212`; the node cannot pass `/v1/system/verify-status` on, since the AI
   assistant's handler asks the node for it), and the page reads it whenever
   the probed mode is with an AI assistant, falling back to the node's own on a
   404 (CIRISClient#618). *Decided by:*
   CIRISAgent (the route, 3.1) and the owner (CIRISClient, #618).

## Known defects

* `GET /v1/system/verify-status` is served by the NODE (`health.rs:637`), before
  its brain fallback, for the node alone; with an AI assistant the ladder is
  `GET /v1/agent/verify-status` (CIRISAgent 3.1), and the node's answer is read
  only after the AI assistant's 404 (§3, since #618). `/v1/setup/verify-status`
  and `/v1/system/fabric` are agent-only, so on a node with no AI assistant the
  fabric card quietly disappears, and a fabric read that is refused or fails
  draws nothing either.
* **The AI assistant's attestation is not read before 3.1.** CIRISAgent v3.0.13
  answers `/v1/agent/verify-status` with a 404, so the page reads the node's answer,
  the device check never starts and levels 2 to 5 stay not reported (§2.1).
* **A read failure is called an attestation failure.** `getVerifyStatus`
  catches everything and returns `loaded=false` with the message; the page does
  draw its error card for it (an earlier version of this card said the error
  state never fires), but as "Attestation Failed" (gap
  `read-failure-called-attestation-failed`). With an AI assistant there are
  more ways in since #618: a 502 from the node when its AI assistant does not
  answer, the AI assistant's 401 while its owner's stop stands (the read sends
  no session) or its 429, and its 200 that says
  `loaded: false` ("The device check has not finished yet.") are each drawn
  so, where the node's own answer was read before.
* Node side: hardware type is hard-coded `SOFTWARE_ONLY` (v0.7.5
  `compose.rs:1171-1174`), so `max_level` never exceeds 2.
