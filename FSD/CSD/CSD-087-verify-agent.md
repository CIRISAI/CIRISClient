# CSD-087 — Verify an agent build (the surface shipped ahead of its API)

**CSD**: CSD-087 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, B10 (a flow-only screen)
**Overlaps**: reached from ManageNodes (CSD-035) and from AI assistants you own (CSD-132, "Check its build"), so it touches the node-identity area
**Flow**: `testing/flows/drafts/csd-087-verify-agent.yaml` (floor `>=0.5.224`); it drives the notice only, because no node at v0.7.5 declares `registry:lookup`, so the form is never drawn (see §5)

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**Look an agent build up by hash and say whether the registry has it and whether
it is still good — and when the node cannot answer, say WHICH kind of cannot.**
Serves **CC 3.4.5** in its self-report reading: a status this client cannot read
is not a verdict it may invent. On a revocation check a guess is a lie in both
directions — guess `REGISTERED` and a revoked build looks fine, guess `REVOKED`
and a good one is condemned — so an unknown wire status renders as the raw
string (`AgentVerification.kt:17-24`).

**This is the first surface shipped AHEAD of its API, so what it does when the
capability is missing IS the feature.** No node released today serves
`registry:lookup`; CIRISRegistry is still folding into CIRISServer. Four
outcomes, none of them a blank screen and none of them an error:
`UNDECLARED` (the node predates the declaration — an upgrade is the fix),
`ABSENT` (the node declared its capabilities and this was not among them),
`UNDETERMINED` (the node said it does not know), `UNREACHABLE` (we could not
ask). Three different remedies — upgrade, use another node, retry — and folding
any two of them into one sentence is a false diagnosis.

## 2. Surface (what)

```yaml csd:surface
surface: null
screen: VerifyAgent
flow_only: true
entry: "two: ManageNodes `btn_manage_nodes_verify` (ManageNodesScreen.kt:501-503 → onVerifyAgent, CIRISApp.kt:4634), and a row's Check its build on AI assistants you own, `btn_owned_agent_verify_<key>` (OwnedAgentsScreen.kt:153-156 → onVerify, CIRISApp.kt:3855; CSD-132 models that act). Neither passes a hash"
exit: "Screen.ManageNodes (CIRISApp.kt:4604, and the shell's back, :6383), whichever entry opened it; from CSD-132 that is not where the person came from (gap `back-ignores-entry`)"
```

`screenToSurface` maps this Screen to `NavSurface.Nodes` (`CIRISApp.kt:7617-7620`),
so the Nodes card stays lit while it is drawn, and the shell files it under More
(`ShellDestination.kt:60`). No nav hop: `VerifyAgent` is flow-only, derived by
`screen_atlas.flow_only()` and held by `testing/test_nav_map.py:151`; CSD-080 §2
records why `flow_only:` is a checked key.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "build:registered:{target}"
    bind: {target: agent}
    use: display-only
    type: "enum[REGISTERED,DEPRECATED,REVOKED,UNKNOWN]"
    example: "REGISTERED"
    renders: "the verdict card. DEPRECATED and REVOKED colour the card `errorContainer` (`isDiscouraged`); UNKNOWN shows the node's RAW status string beside the word rather than mapping it to either end"
    tag: card_verify_result
  - ceg: "provenance:build_manifest:{target}"
    bind: {target: agent}
    use: display-only
    type: string
    example: "sha256:9f2c…"
    renders: "the hash that was looked up, echoed back so the card cannot be read against the wrong query"
    tag: "proposed:txt_verify_hash_echo"
  - ceg: "revocation:{entity_type}:{reason}"
    bind: {entity_type: agent, reason: superseded}
    use: display-only
    type: string
    example: "superseded"
    renders: "on a REVOKED record, the reason the registry gave — a revocation with no stated ground is a verdict the operator cannot act on"
    tag: "proposed:txt_verify_revocation"
  - ceg: attestation:self_verify
    use: display-only
    type: bool
    example: false
    renders: "`hasAttestation` on the record — whether the build carries one at all"
    tag: "proposed:txt_verify_attested"
  - ceg: x_private:agent_hash
    use: emit
    type: string
    example: "9f2c1b…"
    renders: "the hash field; it appears ONLY once the capability is PRESENT — offering a form against a node that cannot serve it is the dead-control defect"
    tag: input_verify_hash
  - ceg: x_private:capability_state
    use: display-only
    type: "enum[PRESENT,ABSENT,UNDECLARED,UNDETERMINED,UNREACHABLE]"
    example: "UNDECLARED"
    renders: "one of four notices, each with its own remedy; PRESENT renders NOTHING (the notice returns early) and the form appears instead"
    tag: card_verify_capability
  - ceg: x_private:lookup_outcome
    use: display-only
    type: "enum[Found,NotFound,Unavailable]"
    example: "NotFound"
    renders: "'No record of this build' (the registry answered) and 'Could not check' (it did not) are DIFFERENT cards. The first is an answer an operator can act on; the second is not"
    tag: card_verify_result
```

**Two `shows:` rows carry the same tag** (`card_verify_result`), because the card
renders the status and the outcome together. That is honest and it is also the
limit of what `§4` can assert: a `text:` predicate on one tag cannot tell the
`NotFound` card from a `Found`-with-`UNKNOWN`-status card. A per-fact tag is the
ask.

```yaml csd:states
populated: {tag: card_verify_result, renders: "the record: hash, type, version, status, registered-at, whether it carries an attestation"}
empty:     {tag: card_verify_result, renders: "`LookupResult.NotFound` — 'No record of this build', 'The registry answered and holds nothing for this hash.' This is a RESULT, not an absence, and it must never be drawn as a blank card"}
loading:   {tag: btn_verify_submit, renders: "the submit control disabled while `inFlight`; the previous result is cleared the moment the hash changes, so a stale verdict never sits under a new query"}
error:     {tag: card_verify_capability, renders: "the could-not-ask family — UNREACHABLE ('Could not reach this device'), UNDETERMINED ('This device could not determine what it can do'), UNDECLARED ('This device cannot say whether it verifies builds'), ABSENT ('This device does not verify builds'), each with its own sentence. Each gets btn_verify_retry_probe, because an operator can upgrade the node or install registry support at the SAME url"}
```

`empty` and `error` here are the distinction the whole screen is built on, and
the code states it three times over — `CapabilityState`, `LookupResult` and
`ModeProbe` all encode "silence is not an answer"
(`models/capability/NodeCapabilities.kt:62-79`). `populated` and `empty` are
the drawings for a node that serves the lookup, and no host does at CIRISServer
v0.7.5 or CIRISAgent v3.0.13 (§2.1): they are kept here as what the screen draws
when CIRISServer#669 lands, and are not in the gated model.

### 2.1 The screen as a function of its inputs (CSD/5)

Two reads, no write. The screen draws what this device's node declares it can
do (`GET /v1/federation/conformance`, its `capabilities`), and only where that
declaration names `registry:lookup` does it draw the hash field and Check, whose
press asks `GET /v1/registry/lookup?agent_hash=`. Nothing on this screen signs a
row or changes anything on the node, so no confirm and no L6 question arises.

**What the node can answer, at the pins.** The declaration is the node's own
route, unauthenticated and always 200 at v0.7.5, and its `capabilities` member
is always on the wire there: a list, or `null` when the node could not read its
own key record. The member is missing only on a node older than 0.5.193, which
the client still serves. A list names `registry:lookup` only where this node's
own key record carries that role; no code at v0.7.5 confers it, so a node
answers `absent` or `undetermined` unless a record carrying the role reached
its directory. A node that did declare it still serves no lookup: the route is
in neither the node's route list nor CIRISAgent v3.0.13's, so a bare node
answers a bare 404, and a node with an AI assistant hands the request to it,
whose catch-all hands it back to the node, which answers 404 to a request it
has already forwarded. That 404 is the lookup's answer at the pins
(`not_served`), and it is the gap `registry-lookup-not-served`, blocked on
CIRISServer#669. On a node with an AI assistant the AI assistant's rate
limiter can answer first, with a 429 (`limited`). The answers the screen is
built to draw for a served route (a record, or no record) are in the draft
fence below, not in the model: no host sends them yet.

```yaml csd:inputs
context: []
local:
  # The build hash typed into the field (VerifyAgentScreen.kt:229, :271-279). Kept per node URL, so it survives the
  # form going away and coming back; the model keeps one node (CSD5 section 6).
  hash: {type: text}
reads:
  # GET /v1/federation/conformance on this device's node (CIRISApiClient.kt:12549-12591, getNodeCapabilities; the
  # reader is CapabilityWire.parse, models/capability/CapabilityWire.kt:103-137). CIRISServer v0.7.5 serves it itself,
  # unauthenticated, and always answers 200 with the declaration (src/federation_admin.rs:931-934, mounted at
  # :1019-1022; routes.tsv:118). Not forwarded to an AI assistant. What `capabilities` holds:
  #   present:      a list naming registry:lookup. The list is the conferred scopes on this node's own key record
  #                 (src/conformance.rs:481-495, :565-586), and conferred_scopes takes every namespaced token in the
  #                 record's roles, identity_type and capability_roles (src/mesh_genesis.rs:36-47, :55-94), so a record
  #                 carrying registry:lookup puts it here. No code at v0.7.5 confers it (the token is in a doc comment
  #                 only, src/mesh_genesis.rs:43). Read from source.
  #   absent:       a list without it, the empty list included (src/conformance.rs:1005-1017 holds [] apart from null).
  #   undetermined: `null`: the node could not read its own key record, or its key has no directory record yet
  #                 (src/conformance.rs:565-582; the boot cache, :537-555 and :650-652). The member is always
  #                 serialized (no skip_serializing_if, :495).
  #   undeclared:   no `capabilities` member: a node older than 0.5.193, which added it (src/conformance.rs:510-511).
  #                 No v0.7.5 node sends this.
  # `failed` is everything CapabilityWire reads as UNREACHABLE: no answer, a timeout, a non-2xx, an empty or
  # unparseable body, a member that is neither null nor a list of strings (CapabilityWire.kt:104-136,
  # CIRISApiClient.kt:12565-12568, :12584-12591).
  caps:
    via: {verb: GET, path: /v1/federation/conformance}
    of: []
    carries:
      declared: {type: enum, values: [present, absent, undetermined, undeclared]}
  # GET /v1/registry/lookup?agent_hash=<hash> on this device's node (CIRISApiClient.kt:12452-12546, lookupAgentHash),
  # asked only from Check, with no session (no Authorization header). Served by no host at the pins: it is not in
  # CIRISServer v0.7.5's routes.tsv and no src/*.rs mounts it, and CIRISAgent v3.0.13 has no route for it. So:
  #   not_served: a 404 with no id. A node with no AI assistant mounts no fallback (src/compose.rs:1626), so the path
  #               is no route there. A node with one hands it to the AI assistant (src/compose.rs:1612-1624,
  #               src/proxy.rs:120-123, marked x-ciris-forwarded-by, :150); the AI assistant's /v1 catch-all hands it
  #               back to the node with that header kept (routes/node_proxy.py:218-289, mounted app.py:403; only
  #               hop headers dropped, :78), and the node answers 404 "no such route on this node or its brain" to a
  #               request it already forwarded (src/proxy.rs:127-128), passed back with its status (node_proxy.py:
  #               283-289, src/proxy.rs:170-173). Where the AI assistant cannot reach the node it answers 404 itself
  #               (node_proxy.py:262-267). The owner's stop changes nothing here: the request carries no session, and
  #               a path only the catch-all matches is let through (middleware/held_allowlist.py:68-74). Expected and
  #               missing: gap registry-lookup-not-served (CIRISServer#669).
  #   limited:    429 {detail, error: rate_limit_exceeded, retry_after, message}, the AI assistant's rate limiter where
  #               it is enabled (middleware/rate_limiter.py:300-323, :348-349; app.py:99-111), which runs before the
  #               catch-all. Its id is `error`. A node with no AI assistant has no limiter on this path.
  # `failed` is no answer: a timeout (10 s, CIRISApiClient.kt:12458-12461), a refused connect, the node's 502 when its
  # AI assistant does not answer (src/proxy.rs:167, :281-284), any other 5xx. The client draws every non-2xx and every
  # throw as one Unavailable (CIRISApiClient.kt:12466-12481): the 404 and the 429 among them (gap
  # not-served-drawn-as-no-answer).
  lookup:
    via: {verb: GET, path: /v1/registry/lookup}
    of: [hash]
    carries:
      answer: {type: enum, values: [not_served, limited], keyed_on: error}
defs:
  # The node declared registry:lookup: the notice returns nothing and the form is drawn (VerifyAgentScreen.kt:67-68,
  # :222, :270).
  form: "caps = ok and caps.declared = present"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/VerifyAgentScreen.kt
flow: verify
instances:
  # "Verify a build" (mobile.verify_title), always drawn (VerifyAgentScreen.kt:259-264).
  - {id: title, primitive: FieldRow}
  # What the declaration says, in exactly one state. `unknown` is the node's own "I could not read my record"
  # (undetermined); `not_on_this_node` is a node that said it does not do this (absent) and one too old to say
  # (undeclared), each with its own title and sentence (mobile.verify_absent_*, mobile.verify_undeclared_*), because
  # their remedies differ: another device, or an upgrade. No tag carries this state today (gap states-not-said).
  - id: declared
    primitive: StateBlock
    of: caps
    states:
      idle:             "caps = idle"
      loading:          "caps = pending"
      error:            "caps = failed"
      unknown:          "caps = ok and caps.declared = undetermined"
      not_on_this_node: "caps = ok and caps.declared in [absent, undeclared]"
      populated:        form
  # The notice: a title and a sentence for each of the four could-not-serve answers (VerifyAgentScreen.kt:61-128),
  # drawn in place of the form. Under `failed` it says this device did not answer (mobile.verify_unreachable_*). It is
  # the frame the `declared` block's states are drawn in, so it names no read of its own (L3 is the block's). The
  # code also draws it before the first answer and keeps the last one drawn while the probe is asked again (gap
  # unanswered-drawn-as-unreachable).
  - {id: capability, primitive: CardShell, present: "caps = failed or (caps = ok and caps.declared != present)"}
  # The form, only where the node declared the capability (VerifyAgentScreen.kt:270-290). An edit drops the answer
  # (`result = null`, :271, :274).
  - {id: hash, primitive: Field, var: hash, present: form, on_change: [{drop: [lookup]}]}
  # What the lookup came to, in exactly one state, under the form. `refused` is the AI assistant's rate limiter,
  # keyed on its `error`. No tag carries it today (gap states-not-said).
  - id: lookup
    primitive: StateBlock
    of: lookup
    present: form
    states:
      idle:             "lookup = idle"
      loading:          "lookup = pending"
      error:            "lookup = failed"
      refused:          "lookup = ok and lookup.answer = limited"
      not_on_this_node: "lookup = ok and lookup.answer = not_served"
  # The result card (VerifyAgentResult, VerifyAgentScreen.kt:131-195, drawn at :289 once a check came back). For a
  # 404 the card says this device does not verify builds (mobile.verify_absent_title, the notice's words for the
  # same fact); for a 429 it says to wait and check again (a sentence the bundle does not hold); for no answer it
  # says the check could not be made (mobile.verify_unavailable_*). The code draws all three as the last (gap
  # not-served-drawn-as-no-answer). Like the notice, it is the frame the `lookup` block's answered and failed states
  # are drawn in.
  - {id: result, primitive: CardShell, present: "form and lookup in [ok, failed]"}
```

```yaml csd:acts
acts:
  # Not a control: the app's probe of this device's node, asked at launch and on a node switch
  # (CIRISApp.kt:1408-1424). Modelled as asked when the screen opens; the code draws the app's last answer (gap
  # probe-answer-is-the-apps).
  - {id: probe, present: "caps = idle", effect: [{ask: caps}]}
  # Not a control: NodeReprobe.untilAnswered asks again, on a backoff of 2 s to 30 s, while the answer is no answer
  # or `null` (api/NodeReprobe.kt:30-53; `answered`, CIRISApp.kt:1414).
  - {id: reprobe, present: "caps = failed or (caps = ok and caps.declared = undetermined)", effect: [{ask: caps}]}
  # Check again, in the notice, for every answer that is not the capability: an owner can upgrade the node or have
  # the role conferred at the same address (VerifyAgentScreen.kt:110-125; capabilityProbeAttempt++, CIRISApp.kt:4599).
  - {id: retry_probe, present: "caps = failed or (caps = ok and caps.declared != present)", effect: [{ask: caps}]}
  # Check. Disabled while the field is blank or a check is out (VerifyAgentScreen.kt:280-288, the same guard on the
  # Button and on testableClickable). The code draws no reason (gap submit-reason-not-drawn).
  - id: submit
    present: form
    enabled: "hash != blank and lookup != pending"
    reason: mobile.common_required
    effect: [{ask: lookup}]
  # Back (mobile.claim_node_back) leaves to Manage nodes (VerifyAgentScreen.kt:292-297; CIRISApp.kt:4604).
  - {id: back, effect: [{leave: true}]}
```

**Reading the blocks.** The screen first needs this device's declaration. While
it is out the notice says so; when the node did not answer it says the device
did not answer and offers Check again, and the app asks again by itself on a
backoff. A node that says it could not read its own record (`null`) is the
`unknown` state, asked again the same way. A node that answered with a list
without `registry:lookup`, or one too old to carry the list at all, is
`not_on_this_node`, each with its own sentence, because one remedy is another
device and the other an upgrade. Check again is offered for every one of these,
since an owner can upgrade the node or have the role conferred at the same
address. Only a list that names `registry:lookup` draws the form instead. Check
is disabled until a hash is typed and while a check is out; it sends the hash,
and the hash is in the field when it is pressed. Editing the hash drops the
answer, so a verdict is never drawn under a hash it was not asked about. At the
pins the lookup's answer is a 404, drawn as `not_on_this_node` with the
notice's own words for that fact, or, on a node with an AI assistant, that AI
assistant's 429, drawn as `refused`; no answer is `error`. The notice keeps two
answers apart that the `declared` block files as one state: a node that said it
does not do this and one too old to say get different words, because the
remedies differ. Back always leaves.

What the code does otherwise is §2.2. The largest item is not the client's: the
route is not served (`registry-lookup-not-served`).

**The answers of a served route are a draft.** The fence below is not checked.
It records what the screen is built to read once a node serves the route: the
shape is the client's reading of CIRISPortal's `/verify` (`AgentVerification.kt`,
`CIRISApiClient.kt:12485-12545`), not any server's source, because none at the
pins has one.

```yaml csd5-draft
reads:
  lookup:
    via: {verb: GET, path: /v1/registry/lookup}
    of: [hash]
    carries:
      # found: 200 with a record whose `agent_hash` is the hash asked and whose `status` is readable;
      # not_found: 200 `{found: false}`; not_served: a 404 with no id (until CIRISServer#669); limited: the AI
      # assistant's 429.
      answer: {type: enum, values: [found, not_found, not_served, limited], keyed_on: error}
      # DEPRECATED or REVOKED: the card is drawn errorContainer; REVOKED adds mobile.verify_revoked_warning.
      discouraged: {type: bool, facet: data}
instances:
  - id: lookup
    primitive: StateBlock
    of: lookup
    present: form
    states:
      idle:             "lookup = idle"
      loading:          "lookup = pending"
      error:            "lookup = failed"
      populated:        "lookup = ok and lookup.answer = found"
      empty:            "lookup = ok and lookup.answer = not_found"
      refused:          "lookup = ok and lookup.answer = limited"
      not_on_this_node: "lookup = ok and lookup.answer = not_served"
```

*Why it is a draft.* No host at CIRISServer v0.7.5 or CIRISAgent v3.0.13 serves
the route, so `found` and `not_found` have no server source to cite, and a
`where:` for them would be invented. *Whose the mismatch is.* CIRISServer's
(CIRISServer#669: the capability can be declared and the route cannot be
served). *What moves it.* The route served: then the answer's shape is read from
the server's source, the two values join the gated `lookup` read, and the
result card's `populated` and `empty` join the gated block. A 200 the client
cannot read (another hash, no hash, no status) is drawn as Unavailable today
(`CIRISApiClient.kt:12503-12531`); whether that is `error` or a state of its own
is decided then, from what the server sends.

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin, or the node, does something other than
§2 and §2.1 say, with a pattern that holds while it is so.
`check_csd_code_gaps.py` fails when an entry's pattern stops holding, so closing
a gap means deleting its entry in the same commit.

```yaml csd:code_gaps
- id: registry-lookup-not-served
  card: 'a node that declares registry:lookup serves GET /v1/registry/lookup, and the lookup read answers with a record or with no record'
  code: 'the client asks it (lookupAgentHash), and no host serves it: CIRISServer v0.7.5 mounts no such route and CIRISAgent v3.0.13 has none to forward to, so the lookup''s only answer is a bare 404 (`lookup.answer = not_served`). A node can still declare the capability (any conferred namespaced role reaches the list), so the form can be drawn against a node that cannot answer it'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'client\.get\("\$nodeUrl/v1/registry/lookup"\)'
  blocked_on: 'CIRISServer#669'
- id: states-not-said
  card: 'the declaration and the lookup each say which state they are in, on state_verify_declared and state_verify_lookup (the states of the `declared` and `lookup` blocks of section 2.1), each with the state as its value'
  code: 'no tag carries either state: card_verify_capability is drawn for every answer but the capability, with no value, so a flow cannot tell no answer from null from an older node; card_verify_result has no value, and nothing is drawn while a check is out'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/VerifyAgentScreen.kt
  open_until: '(?s)\A(?=.*state_verify_declared)(?=.*state_verify_lookup)'
- id: unanswered-drawn-as-unreachable
  card: 'until the declaration is answered the notice says it is being asked (CSD/5 L3), and a re-ask (Check again, or the backoff) drops the last answer while it is out'
  code: 'the app''s probe starts as NodeCapabilities.UNREACHABLE, so before the first answer the notice says this device did not answer (mobile.verify_unreachable_*) and offers Check again; and every re-ask leaves the last answer drawn until the next one lands'
  issue: 'CIRISClient#722'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 'var nodeCapabilities by remember\(effectiveNodeUrl\) \{\s*mutableStateOf\(ai\.ciris\.mobile\.shared\.models\.capability\.NodeCapabilities\.UNREACHABLE\)'
- id: probe-answer-is-the-apps
  card: 'as modelled, the declaration is asked when the screen opens (`caps = idle`, then the probe)'
  code: 'the declaration is the app''s: asked at launch, on a node switch and until answered, and kept per node URL, so the screen opens on the last answer for this device. That is right for one question about one device; CSD/5 has no way to write a read the shell holds before a screen opens'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 'LaunchedEffect\(effectiveNodeUrl, activeProfileId, capabilityProbeAttempt, nodeReprobeEpoch\)'
  blocked_on: 'CIRISConstitution: a read held across visits cannot be written in CSD/5 yet'
- id: not-served-drawn-as-no-answer
  card: 'a 404 from the lookup is the node saying it does not serve it (`not_on_this_node`), drawn with the notice''s words for that fact (mobile.verify_absent_title); a 429 from the AI assistant''s rate limiter is its no (`refused`, keyed on error: rate_limit_exceeded), drawn as wait and check again (a sentence the bundle does not hold yet); only no answer is drawn as a check that could not be made'
  code: 'lookupAgentHash turns every non-2xx into Unavailable("the node answered HTTP 404", or 429) without reading the body, and the card draws it as "Could not check" and "the registry did not answer" (mobile.verify_unavailable_*), with that English reason appended'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: '"the node answered HTTP \$\{resp\.status\.value\}"'
- id: resubmit-keeps-old-answer
  card: 'pressing Check drops the last answer while the new check is out (CSD/5 L3)'
  code: 'submit sets inFlight and launches without clearing `result`, so pressing Check again on the same hash leaves the last verdict drawn until the new one lands'
  issue: 'CIRISClient#722'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/VerifyAgentScreen.kt
  open_while: 'inFlight = true\s*scope\.launch'
- id: edit-while-checking-waits
  card: 'editing the hash while a check is out lets that check go: its answer is dropped and Check is enabled for the new hash'
  code: 'the edit clears the result, but inFlight stays set until the old check returns (up to its 10 s timeout), so Check stays disabled for the new hash; the old answer is then discarded'
  issue: 'CIRISClient#722'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/VerifyAgentScreen.kt
  open_while: 'if \(hash\.trim\(\) == submitted\) result = r'
- id: submit-reason-not-drawn
  card: 'Check, disabled, says why: a build hash is needed, or a check is out (mobile.common_required stands in; the bundle has no sentence for either)'
  code: 'the button is disabled with no words'
  issue: 'CIRISClient#722'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/VerifyAgentScreen.kt
  open_until: 'mobile\.common_required'
- id: words-built-in-code
  card: 'every word the screen draws is in the person''s language, from the bundle, and says "this device", not "node" (the registry''s raw status token excepted: it is the registry''s, drawn as sent)'
  code: 'a record''s date is drawn as the English "registered <date>", and Unavailable''s reasons are English sentences built in CIRISApiClient ("the node answered HTTP 404", "the node answered about a different build than the one asked about", "the node returned a record without the hash it verified", or an exception''s own message), appended to the bundle''s sentence'
  issue: 'CIRISClient#722'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/VerifyAgentScreen.kt
  open_while: 'Text\("registered \$\{r\.registeredAt\}"'
- id: back-ignores-entry
  card: 'Back returns to the screen that opened this one: Manage nodes (CSD-035), or AI assistants you own (CSD-132)'
  code: 'Back, and the shell''s back, always go to Manage nodes, so a person who pressed Check its build on My devices lands on a screen under More they did not come from'
  issue: 'CIRISClient#722'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 'Screen\.VerifyAgent -> Screen\.ManageNodes'
- id: absent-names-another-node
  card: 'the notice of a device without the registry says that it can''t check builds, and names another device only once a server serves the lookup (`registry-lookup-not-served`)'
  code: 'mobile.verify_absent_body ends with Another node can, in every language, and no released server serves GET /v1/registry/lookup'
  issue: 'CIRISClient#722'
  where: client/shared/src/desktopMain/resources/localization/en.json
  open_while: '"verify_absent_body": "[^"]*Another node can\.'
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| what this node confers | `GET /v1/federation/conformance` → `capabilities: Option<Vec<String>>` | CIRISServer (v0.7.5 `src/conformance.rs:481-495`; served at `src/federation_admin.rs:931-934`) | live, unauthenticated, always 200 — and `null` vs `[]` is deliberately distinguished server-side, for exactly the reason the client distinguishes UNDETERMINED from ABSENT |
| look a build up by hash | `GET /v1/registry/lookup` | CIRISServer | **not served at v0.7.5**: not in `routes.tsv` and no `src/*.rs` mounts it; `registry:lookup` appears only in a doc comment (`src/mesh_genesis.rs:43`). CIRISAgent v3.0.13 has no such route either, so a node that forwards to its AI assistant still answers 404. **CIRISServer#669 OPEN** |

**The `null` vs `[]` distinction is not merely documented, it is pinned.**
`src/conformance.rs:481-495` states it and
`unknown_capabilities_are_null_not_an_empty_list` (`src/conformance.rs:1005-1019`)
holds it, so the client's UNDETERMINED-vs-ABSENT split is safe to assert. At
v0.7.5 the member is always serialized, so UNDECLARED comes only from a node
older than 0.5.193 (§2.1).

**The one upstream ask.** **CIRISServer#669** — "`registry:lookup`
can be advertised on the conformance wire and cannot be served". The declaration
(CIRISServer#499, closed) is the `capabilities` field in the row above.
Until a node declares the capability, it renders `card_verify_capability` and the
form never appears, which is the designed behaviour. A node whose key a root
conferred `registry:lookup` on would draw the form and answer its every check
with a 404: that is the defect #669 names, and the card's gap
`registry-lookup-not-served`.

**A build read the node carries, not mounted.** v0.7.5 has the build registry
(0.7.0, CIRISServer#867) and, beside it, the old registry's read paths answered
from edition-2 rows, among them `GET /v1/builds/hash/{hash}` (a build found by
its file tree's digest) and `GET /v1/revocation/{id}`
(`src/registry_builds.rs:892-904`, `src/registry_legacy.rs:1-26`). A node
mounts them only when `CIRIS_REGISTRY_BUILDS=1` (`src/registry_builds.rs:864-873`,
`src/compose.rs:1149-1157`); they are not in `routes.tsv`, so no released node
serves them. Whether that read is the one this screen should ask, and whether
its hash is the build hash a person types here, is open: CIRISServer decides,
on #669. Until then the card keeps the client's call.

**The card-vs-CC delta.** The Locked Spec has no "verify" tab. A build's
registration and revocation status is an `Everyone`/`GLOBAL_COMMONS` fact —
`build:registered:*` and `revocation:*` are both `registry`-owned families, and
the commons is where federation-wide records live. This screen reaches it
through *More › this device › Nodes* (the deleted grid's *My things › This node
› manage nodes*), which frames a commons fact as a device setting, and from a
row of AI assistants you own (CSD-132). **Recommended placement: More › Record**
(`nav_more_record`, CSD-149 §2.7), alongside the other federation-wide
attestations, with both entries kept as shortcuts. Open; CSD-149's placement
table is where it is decided (the client lead).

## 4. Flow (how)

Open it against any node released today.

```yaml
expect:
  state: error
  visible: [txt_verify_title, card_verify_capability, btn_verify_retry_probe]
  absent: [input_verify_hash, btn_verify_submit]
```

Press `btn_verify_retry_probe` — the probe re-runs
(`capabilityProbeAttempt++`, `CIRISApp.kt:4599`) and the same notice returns.

Against a node that declares `registry:lookup` and serves the route (none does
yet, CIRISServer#669), with a registered hash:

```yaml
expect:
  state: populated
  visible: [input_verify_hash, btn_verify_submit, card_verify_result]
  absent: [card_verify_capability]
```

With a hash the registry does not hold:

```yaml
expect:
  state: empty
  visible: [card_verify_result]
```

**Only the first step runs today**, and it runs on every platform because it is
the only state any node can produce. The draft flow's tags are the card's
derived tags unchanged (`check_csd5.py --tags CSD-087`: no `was:`), so the
CSD/5 blocks change nothing it drives; its `state:` lines are CSD/3's, as no tag
carries the state yet (gap `states-not-said`).

## 5. QA plan

**Platforms.** All five — and the notice is worth running on all five
precisely because it is the only path, so a screen that fails to compose there
fails everywhere at once. On a v0.7.5 node it is ABSENT or UNDETERMINED, never
UNDECLARED.

**Not tested here.** Every PRESENT-capability state: there is no node that
serves the route, so `Found` / `NotFound` and all four `AgentStatus` values are
unreachable from a live fixture, and the form needs a node whose key carries a
conferred `registry:lookup`, which no v0.7.5 code makes. They want a fake —
`LookupResult` is a sealed interface over plain data, so a unit test over
`VerifyAgentResult` would cover the four verdicts and the discouraged colouring
without a node at all, and nothing does that today.

**`input_verify_hash` is drivable now.** It registers a driver
(`rememberTextInputDriver`, `VerifyAgentScreen.kt:271`), and
`client/tools/check_ui_drivable.py --list` no longer names it.

**What is observed and what is read from source.** Everything in §2.1's
`where:` comments, and every answer of both reads, is **read from source**
(CIRISServer v0.7.5, CIRISAgent v3.0.13, the client); no flow has run this card
against a v0.7.5 node.

## Verification

§3: `GET /v1/registry/lookup` has no route on CIRISServer v0.7.5 (`routes.tsv`,
`src/*.rs`; `registry:lookup` is only a doc comment, `mesh_genesis.rs:43`) nor
in CIRISAgent v3.0.13, CIRISServer#669 is open (checked 2026-12-21), and the
client is gated on the capability. Nothing to compare field by field until the
route exists.
