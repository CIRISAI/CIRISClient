# CSD-144 — Registry lookups (a build, a partner, a revocation, the transparency witnesses)

**CSD**: CSD-144 · **Standard**: CSD/3 (`CSD.md`); a CSD5 draft in §2.1, walked by `check_csd5_drafts.py` · **Origin**: the owner's request (2026-11-10) to fill the card set with the NodeCore and Registry screens
**Reads with**: CSD-087 (Verify an agent build: the build-by-hash lookup, which this card does not repeat), CSD-105 (Trust root: `/v1/trust-root/bundle`, live on CIRISServer), CSD-122 and CSD-123 (licences and partners, the write side), CSD-071 (Audit: whether an entry is in the log), CSD-149 (the shell, which places this page)
**Sources read**: first written against CIRISRegistry `origin/main` @ `f04b149` (`rust-registry/ciris-registry-core/src/api/http.rs`) and CIRISServer `origin/main` @ `7af5d4eb` (2026-11-09). Re-read on 2026-12-22 against CIRISServer v0.7.5 (`d8beb4f`; `src/registry_builds.rs`, `src/registry_legacy.rs`, `src/compose.rs`, `src/proxy.rs`, `python/ciris_server/routes.tsv`), CIRISAgent 3.0.13 (`ciris_engine/logic/adapters/api/`), CIRISRegistry `main` @ `1327273` (2026-12-08; every `http.rs` line cited below reads the same there as at `f04b149`), CIRISConstitution at this repo's pin (`6fb9dae`) and this repo's `client/`
**Flow**: unwritten. No screen draws this card and the client makes none of its four calls; at v0.7.5 no released node serves any of them (§3)

```yaml csd:stage
stage: sketched
owner: CIRISClient
```

## 1. Mission (why)

**A person can ask the federation's registry four public questions and get an
answer they can act on: what is registered for this version of a build, what a
key's partner standing is, whether something has been revoked, and which keys
witness the transparency log. When the registry cannot answer, the card says it
could not ask, never "no".**

**What is already covered, and so not here.** Build lookup **by hash** is
CSD-087's, against the missing `/v1/registry/lookup` (CIRISServer#669); the
node's flagged `GET /v1/builds/hash/{hash}` is the same question and CSD-087
§3 names it. The trust root's bundle is CSD-105's, and CIRISServer serves it
(v0.7.5 `src/trust_root_api.rs:375`, `routes.tsv:236`). The steward key
(`/v1/steward-key`) is the same handler as the bundle (`serve_v4_body`,
`src/trust_root_api.rs:375-376`) and needs no card of its own. This card holds the four
reads no card cites: `/v1/builds/{version}`, `/v1/partner/{key_id}`,
`/v1/revocation/{target_id}` and `/v1/transparency/witnesses`.

Falsifiable:

* **"Not revoked" is the registry's report, never the card's.** The card shows
  the answer as "The registry reports no revocation", with the time it
  checked, and a lookup that gets no answer is drawn as an error, never as
  "not revoked".
* **A licence status is shown in its own word.** `suspended` is reversible and
  `revoked` is terminal, and the registry keeps them apart on purpose
  (`licensure_status`, `http.rs:418-440`). `unspecified` is shown as "Not stated",
  never as issued.
* **A witness is shown with its keys and since when**, so a reader can compare a
  fingerprint out of band. The card claims nothing about a witness's
  independence, which the list does not carry.

## 2. Surface (what)

No `csd:surface` block yet (CSD-108's precedent). CSD-087 §3 recommends placing
a build's registry facts under More › the record (`nav_more_record`, CSD-149
§2.7), beside the other federation-wide records; this card takes that
placement, as one screen with four lookups. CSD-149 leaves a card with no
screen to place itself (CSD-149 §2.7, "A card with no screen yet"), so the
placement is **OPEN (the client lead, in CSD-149's map)**.

```yaml
# csd:surface once the screen is declared in CIRISApp.kt
surface: registry-lookup
screen: RegistryLookup
```

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "build:registered:{target}"
    bind: {target: python-source-tree}
    use: display-only
    type: string
    example: "2.12.1 · python-source-tree · registered 2026-10-02 · active"
    renders: "for a version (and optional project and target, `BuildVersionQuery`, http.rs:1149-1154): version, target, status, registered-at, source repo and commit, the build hash and the file-manifest hash with its file count (`BuildRecordResponse`, http.rs:1351-1374). A status this app does not know is shown verbatim"
    tag: "proposed:card_registry_lookup_build"
  - ceg: "provenance:slsa:{level}"
    bind: {level: l2}
    use: display-only
    type: unconfirmed
    example: "SLSA level 2"
    renders: "from `federation_provenance` when present; absent: 'No provenance recorded', not a level"
    tag: "proposed:txt_registry_lookup_build_provenance"
  - ceg: "partner_role:{role}"
    bind: {role: professional_medical}
    use: display-only
    type: string
    example: "PROFESSIONAL_MEDICAL"
    renders: "'Partner role: professional medical'. The registry sends the role in capitals (http.rs:456-463) while the family's vocabulary is lowercase and case-exact (registry rc6: refuse, never fold). The card shows the string as sent and does not fold it (§6)"
    tag: "proposed:txt_registry_lookup_partner_role"
  - ceg: "licensure:{authority_id}"
    bind: {authority_id: 3f1c9a2e-0b4d-4e8f-9a61-2d7c5e0f8b13}
    use: display-only
    type: "enum[issued,probation,restricted,suspended,revoked,lapsed,surrendered,reduced,unspecified]"
    example: "suspended"
    renders: "one row per licence: the authority id, the status in words, and the expiry. Suspended and revoked in different tones, with 'can be restored' only on suspended. The registry emits four of these today (issued, suspended, revoked, unspecified; http.rs:433-440); the rest are CC's vocabulary, accepted when sent"
    tag: "proposed:row_registry_lookup_licence.<authority_id>"
  - ceg: "bond_posted:{currency}"
    bind: {currency: USD}
    use: display-only
    type: unconfirmed
    example: "no bond reported"
    renders: "the bond when sent. The handler always sends `bond_posted: None` (http.rs:466-470), so today the row reads 'No bond reported' and never 'No bond'"
    tag: "proposed:txt_registry_lookup_bond"
  - ceg: "revocation:{entity_type}:{reason}"
    bind: {entity_type: license, reason: superseded}
    use: display-only
    type: string
    example: "revoked 2026-09-14 · 'key compromise reported by holder'"
    renders: "'Revoked on 14 Sep 2026' with the registry's reason text, or 'The registry reports no revocation (checked 09:12)'. The reason is free text (`reason_detail`), not the family's `{reason}` vocabulary, so it is shown as text and never mapped to a reason code"
    tag: "proposed:card_registry_lookup_revocation"
  - ceg: x_private:registry_lookup_witness
    use: display-only
    type: unconfirmed
    example: "witness-eu-1 · SHA256:9c1f… · YubiHSM · since 2026-06-01"
    renders: "one row per witness from `/v1/transparency/witnesses`: key id, fingerprint, hardware class, trusted since (`WitnessEntry`, http.rs:575-582). A plain answer, not a family: a Transparency Service signs a Receipt, which is not an attestation row"
    tag: "proposed:row_registry_lookup_witness.<witness_key_id>"
  - ceg: x_private:registry_lookup_query
    use: emit
    type: string
    example: "2.12.1"
    renders: "one field per lookup: a version (with project and target pickers), a key id, a target id"
    tag: "proposed:input_registry_lookup_query"
```

`build:registered:{target}`, `provenance:slsa:{level}`, `partner_role:{role}`,
`licensure:{authority_id}`, `bond_posted:{currency}` and
`revocation:{entity_type}:{reason}` are registered (rc6). The query field and the
witness row are `x_private:`. The witness row was bound to
`transparency_log:cosigned:{tree_size}`, which CC retired with the other
`transparency_log:*` families (CC 3.4.10 at this repo's pin; the stems are
`kind: retired` in `client/ceg/namespace_registry.json`) and did not replace:
the proof is a Transparency Service's own Receipt (CC 3.2, T6). Whether the registry
keeps `/v1/transparency/witnesses` after that is **OPEN (CIRISRegistry)**.

```yaml csd:states
populated: {tag: "proposed:state_registry_lookup_result", renders: "the answer card for the lookup asked"}
empty:     {tag: "proposed:state_registry_lookup_result__empty", renders: "'The registry has no build for 2.12.1 on python-source-tree.' A 404 with a body is an answer. For a revocation there is no empty state: 'no revocation' is the answer, drawn as such"}
loading:   {tag: "proposed:state_registry_lookup_result__loading", renders: "the submit control disabled; the previous answer cleared as soon as the query changes, as CSD-087 does"}
error:     {tag: "proposed:state_registry_lookup_result__error", renders: "'Could not ask the registry': this device did not answer. A device that answers it does not serve registry lookups is its own state (`__not_on_this_node`, 'This device does not look this up'), and a registry that answers it could not read its records is another (`__unknown`, §2.1). Never drawn as 'not found' or 'not revoked'"}
```

### 2.1 The screen as a function of its inputs (a CSD5 draft)

This section writes the screen as the three CSD/5 blocks of `FSD/CSD5.md`: what
it reads, what it draws in each state, and what a person can do there. Nothing
in `client/` draws this card and the client makes none of its four calls (the
code gaps below), so it cannot be gated. The blocks are under draft fences and
`packaging/check_csd5_drafts.py` walks them, held to the laws a gated card is
held to. A draft has no TLA+ module and no cases. The blocks move into gated
fences when a screen is built and its Kotlin file is named in the view.

**Not this card's: the build by hash.** CSD-087 draws that lookup
(`VerifyAgentScreen.kt`, gated in CSD-087 §2.1). This draft declares none of
its instances and asks none of its reads.

**What was read, and what was not.** Everything here was read from source, at
the versions in the header. Nothing was observed on a running node: no released
node serves any of the four reads (section 3).

**Reading the blocks.** The screen is four lookups, one under the other, each
with its own question, its own Look up control and its own answer; none
depends on another, and none writes anything, so no row is signed, no confirm
arises and no L6 question is asked. Section 2's one result block
(`state_registry_lookup_result`) is four here, one per lookup
(`state_registry_lookup_<lookup>_result`), and its one query field is a field
per question.

* **A build by version.** The person types a version, and may type a project
  and a target (the card's "pickers": it names no list to pick from, so the
  draft draws them as fields, section 2.2). Look up is drawn whenever the
  lookup is not out, and is disabled with "Required" until a version is typed.
  Editing any of the three drops the answer, so an answer is never drawn under
  a question it was not asked about. The answer is the build card (`found`),
  "The registry has no build for that version" (`missing`, a 404 that carries
  `error: not_found`), the registry saying it could not read its build rows
  (`unreadable`, a 503 that carries `error: unavailable`, drawn as `unknown`,
  never as not found), the registry's rate limit (`refused`, by its reason
  id, where the node's build registry serves it), or this device not serving
  the lookup (`not_served`, a 404 with no body or a plain-text one).
* **A key's partner standing.** The person types a key id. The answer is
  always drawn as an answer (`shown`), with the role as the registry sent it,
  one row per licence, "can be restored" only beside a suspended one, "No bond
  reported", and the revocation when it is active.
* **Whether something is revoked.** The person types a target id. The answer
  is "Revoked on <date>" with the registry's reason as text, or "The registry
  reports no revocation (checked <time>)" (section 1). There is no empty
  state: "no revocation" is the answer, drawn as such.
* **The transparency witnesses.** No question to type; Look up asks for the
  list. One row per witness, keyed by its key id, or the registry's "no
  witnesses" as `empty`. The card rules no load, so the draft asks on a press
  like the other three (section 2.2).
* **Answers each read can give.** Each read's answers are what the routes'
  owners send (section 3): an answer, and `not_served`, which is every answer
  a released node gives today. The build and revocation reads also have the
  node registry limiter's refusal by its reason id; the partner and witness
  reads have no refusal, because no node serves them (section 2.2). Each
  `not_served` is backed by its code gap and leaves the model when a node
  serves the route.
* **The `where:` lines are the reads' own consistency** (a value of an answer
  is at rest where there is no answer to have it); none is a claim about a
  server.

```yaml csd:code_gaps
- id: registry-build-lookup-not-built
  card: 'a lookup of a build by version, with an optional project and target, drawing the build record, no build, the registry''s could-not-read, its rate limit, or this device not serving it (the draft''s read `build`)'
  code: 'no screen draws this card and the client makes no call for it (CIRISApiClient.kt has no /v1/builds path). CIRISServer v0.7.5 carries GET /v1/builds/{version} only where CIRIS_REGISTRY_BUILDS=1 (src/registry_builds.rs:864-873, :897; src/compose.rs:1149-1155), and it is not in routes.tsv, so a released node answers it with a 404 and no reason id. So the read `build` is `via: none` and carries `answer = not_served`'
  issue: 'CIRISClient#738'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_registry_lookup_build_result'
  blocked_on: 'CIRISServer: the build registry mounted in a release (CIRIS_REGISTRY_BUILDS); then a screen here'
- id: registry-partner-lookup-not-served
  card: 'a lookup of a key''s partner standing: its role, its licences, its bond and whether a revocation is active (the draft''s read `partner`)'
  code: 'no screen draws this card, the client makes no call for it, and no host the client reaches serves GET /v1/partner/{key_id}: CIRISServer v0.7.5 mounts no such route (none in routes.tsv or src/*.rs) and CIRISAgent 3.0.13 has none, so a bare node answers a 404 with no body and a node with an AI assistant hands it on and answers the plain-text 404 of src/proxy.rs:127-128. Only CIRISRegistry''s own service serves it (http.rs:2884, handler :444). So the read `partner` is `via: none` and carries `answer = not_served`'
  issue: 'CIRISClient#738'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_registry_lookup_partner_result'
  blocked_on: 'CIRISServer: the partner read folded in from CIRISRegistry; then a screen here'
- id: registry-revocation-lookup-not-built
  card: 'a lookup of whether a target is revoked, "not revoked" drawn only as the registry''s report (the draft''s read `revocation`)'
  code: 'no screen draws this card and the client makes no call for it. CIRISServer v0.7.5 carries GET /v1/revocation/{id} only where CIRIS_REGISTRY_BUILDS=1 (src/registry_builds.rs:903) and it is not in routes.tsv, so a released node answers it with a 404 and no reason id. So the read `revocation` is `via: none` and carries `answer = not_served`'
  issue: 'CIRISClient#738'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_registry_lookup_revocation_result'
  blocked_on: 'CIRISServer: the revocation read mounted in a release (and a signer rule for entity revocations, CIRISConstitution); then a screen here'
- id: registry-witnesses-not-served
  card: 'the list of the transparency log''s witnesses, each with its key id, fingerprint, hardware class and since when (the draft''s read `witnesses`)'
  code: 'no screen draws this card, the client makes no call for it, and no host the client reaches serves GET /v1/transparency/witnesses: CIRISServer v0.7.5 mounts none, and CIRISAgent 3.0.13''s /v1/transparency router has only /feed, /policy, /status, /traces and /traces/latest (routes/transparency.py:153-479). A bare node answers a 404 with no body; a node with an AI assistant hands it on, and the AI assistant''s catch-all does not send a /v1/transparency path back (it is one of its own prefixes, runtime/brain_adapter.py:83) but answers its own JSON 404 {"detail": "Not Found"} (routes/node_proxy.py:225-236), with no reason id. Only CIRISRegistry''s own service serves it (http.rs:2890, handler :832). So the read `witnesses` is `via: none` and carries `answer = not_served`'
  issue: 'CIRISClient#738'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_registry_lookup_witnesses_result'
  blocked_on: 'CIRISRegistry and CIRISServer: whether the witness list survives CC retiring transparency_log:* (section 6, question 2); then a route on the node and a screen here'
```

```yaml csd5-draft:inputs
local:
  # The build lookup's question: a version (required), and a project and a target (optional; the card's pickers,
  # drawn as fields because the card names no list to pick from).
  version:   {type: text}
  project:   {type: text}
  target:    {type: text}
  # The partner lookup's question: a key id.
  key_id:    {type: text}
  # The revocation lookup's question: the id of what may be revoked.
  target_id: {type: text}
reads:
  # GET /v1/builds/{version}?project=&target=. CIRISRegistry's service serves it (http.rs:2905, handler :1663,
  # BuildRecordResponse :1351-1374). CIRISServer v0.7.5 carries the same path only where CIRIS_REGISTRY_BUILDS=1
  # (src/registry_builds.rs:864-873, :897), not in routes.tsv. Where it is switched on (src/registry_legacy.rs):
  #   found:      200, a BuildRecord (:227-243).
  #   missing:    404 {error: not_found, detail} (:53-55, :241): no standing build of that project and version.
  #   unreadable: 503 {error: unavailable, detail} (:57-59, :212): the node could not read its build rows.
  #   refused:    429 {error, reason_id: builds.rate_limited, refusal} with Retry-After 60, the registry's limiter
  #               in front of every registry route, the old read paths included (src/registry_builds.rs:338-356,
  #               :911-912).
  # A released node does not mount it, so its only answer is not_served: a 404 with no body on a node with no AI
  # assistant (no fallback, src/compose.rs:1626), the plain-text 404 of src/proxy.rs:127-128 on one with an AI
  # assistant (handed on, src/compose.rs:1612-1624, and back by the AI assistant's catch-all). Gap
  # registry-build-lookup-not-built.
  build:
    via: none
    gap: registry-build-lookup-not-built
    of: [version, project, target]
    carries:
      answer: {type: enum, values: [found, missing, unreadable, refused, not_served], keyed_on: reason_id}
  # GET /v1/partner/{key_id}. Served by CIRISRegistry's service only (http.rs:2884, handler :444-517):
  #   shown: 200 {key_id, partner_role, bond_posted, licensure[], revocation_active, revocation_reason, timestamp}.
  # No refusal is modelled: no node serves the route, so no node's refusal is known, and the Registry's own limiter
  # answers a 429 with no body and no reason id (http.rs:2869-2917; middleware/rate_limit.rs:135-145, :221-229) (section 2.2).
  # No host the client reaches serves it: not_served, a 404 with no body on a bare node, the plain-text 404 of
  # src/proxy.rs:127-128 on one with an AI assistant, which hands it back (gap registry-partner-lookup-not-served).
  partner:
    via: none
    gap: registry-partner-lookup-not-served
    of: [key_id]
    carries:
      answer:    {type: enum, values: [shown, not_served]}
      # partner_role is sent (a partner row with a known licence type, :456-463).
      role:      {type: bool, facet: data}
      # licensure holds an entry: a partner row whose organisation id is a UUID (:488-507). At most one today.
      licences:  {type: bool, facet: data}
      # That entry's status is `suspended`, the reversible one (licensure_status, :433-440).
      suspended: {type: bool, facet: data}
      # revocation_active: status revoked or a revocation reason on the row (:465).
      revoked:   {type: bool, facet: data}
    where:
      - "partner.answer = shown or (not partner.role and not partner.licences and not partner.suspended and not partner.revoked)"
      - "partner.licences or not partner.suspended"
  # GET /v1/revocation/{target_id}. CIRISRegistry's service (http.rs:2895, handler :1053-1085):
  #   answered: 200 {license_id, revoked, revoked_at, reason, checked_at}.
  #   refused:  by its reason id, the registry limiter's 429 where the node serves it (src/registry_builds.rs:338-356,
  #             :911-912).
  # CIRISServer v0.7.5 carries the path only where CIRIS_REGISTRY_BUILDS=1 (src/registry_builds.rs:903), not in
  # routes.tsv. A released node: not_served (gap registry-revocation-lookup-not-built).
  revocation:
    via: none
    gap: registry-revocation-lookup-not-built
    of: [target_id]
    carries:
      answer:  {type: enum, values: [answered, refused, not_served], keyed_on: reason_id}
      revoked: {type: bool, facet: data}
    where:
      - "revocation.answer = answered or not revocation.revoked"
  # GET /v1/transparency/witnesses. CIRISRegistry's service (http.rs:2890, handler :832-866):
  #   listed: 200 {witnesses[], timestamp, note}; an empty list carries a `note` (:853-857). A failed read is a 500
  #           (:835-838), no answer to this screen.
  # No refusal is modelled, for the partner read's reason (section 2.2).
  # No host the client reaches serves it: not_served, a 404 with no body on a bare node, and on one with an AI
  # assistant that assistant's own JSON 404 {"detail": "Not Found"}: /v1/transparency is its prefix, so its
  # catch-all does not hand it back (CIRISAgent routes/node_proxy.py:225-236, runtime/brain_adapter.py:83)
  # (gap registry-witnesses-not-served).
  witnesses:
    via: none
    gap: registry-witnesses-not-served
    of: []
    carries:
      answer: {type: enum, values: [listed, not_served]}
      any:    {type: bool, facet: data}
    where:
      - "witnesses.answer = listed or not witnesses.any"
defs:
  has_build:      "build = ok and build.answer = found"
  has_partner:    "partner = ok and partner.answer = shown"
  has_revocation: "revocation = ok and revocation.answer = answered"
  has_witnesses:  "witnesses = ok and witnesses.answer = listed"
```

```yaml csd5-draft:view
flow: registry_lookup
kotlin: []
instances:
  - {id: page, primitive: CardShell}
  # "Look something up in the registry".
  - {id: title, primitive: FieldRow}
  # The build lookup. Each field's edit drops the answer (L11).
  - {id: version, primitive: Field, var: version, on_change: [{drop: [build]}]}
  - {id: project, primitive: Field, var: project, on_change: [{drop: [build]}]}
  - {id: target, primitive: Field, var: target, on_change: [{drop: [build]}]}
  - id: build_result
    primitive: StateBlock
    of: build
    states:
      idle:             "build = idle"
      loading:          "build = pending"
      error:            "build = failed"
      populated:        has_build
      empty:            "build = ok and build.answer = missing"
      unknown:          "build = ok and build.answer = unreadable"
      refused:          "build = ok and build.answer = refused"
      not_on_this_node: "build = ok and build.answer = not_served"
  # The build card: version, target, status (verbatim when this app does not know it), registered-at, source repo
  # and commit, the build hash and the file-manifest hash with its file count.
  - {id: build, primitive: CardShell, present: has_build}
  # The SLSA level from federation_provenance, or "No provenance recorded", not a level.
  - {id: build_provenance, primitive: FieldRow, of: build, present: has_build}
  # The partner lookup.
  - {id: key_id, primitive: Field, var: key_id, on_change: [{drop: [partner]}]}
  - id: partner_result
    primitive: StateBlock
    of: partner
    states:
      idle:             "partner = idle"
      loading:          "partner = pending"
      error:            "partner = failed"
      populated:        has_partner
      not_on_this_node: "partner = ok and partner.answer = not_served"
  # "Partner role: PROFESSIONAL_MEDICAL" as sent, never folded; "No partner role reported" when none was sent.
  - {id: partner_role, primitive: FieldRow, of: partner, present: has_partner}
  # One row per licence: the authority id, the status in its own word, the expiry. Suspended and revoked in
  # different tones; `unspecified` as "Not stated", never as issued.
  - {id: licence, primitive: ItemRow, of: partner, per: authority_id, present: "has_partner and partner.licences"}
  # "Can be restored", only beside a suspended licence.
  - {id: licence_restorable, primitive: FieldRow, of: partner, per: authority_id, present: "has_partner and partner.licences and partner.suspended"}
  # "No bond reported" (the registry always sends none), never "No bond".
  - {id: bond, primitive: FieldRow, of: partner, present: has_partner}
  # The active revocation with its reason text.
  - {id: partner_revoked, primitive: FieldRow, of: partner, present: "has_partner and partner.revoked"}
  # The revocation lookup.
  - {id: target_id, primitive: Field, var: target_id, on_change: [{drop: [revocation]}]}
  - id: revocation_result
    primitive: StateBlock
    of: revocation
    states:
      idle:             "revocation = idle"
      loading:          "revocation = pending"
      error:            "revocation = failed"
      populated:        has_revocation
      refused:          "revocation = ok and revocation.answer = refused"
      not_on_this_node: "revocation = ok and revocation.answer = not_served"
  # "Revoked on 14 Sep 2026" with the reason as text, or "The registry reports no revocation (checked 09:12)".
  - {id: revocation, primitive: CardShell, present: has_revocation}
  # The witnesses.
  - id: witnesses_result
    primitive: StateBlock
    of: witnesses
    states:
      idle:             "witnesses = idle"
      loading:          "witnesses = pending"
      error:            "witnesses = failed"
      populated:        "has_witnesses and witnesses.any"
      empty:            "has_witnesses and not witnesses.any"
      not_on_this_node: "witnesses = ok and witnesses.answer = not_served"
  # One row per witness: key id, fingerprint, hardware class, trusted since. Nothing about its independence.
  - {id: witness, primitive: ItemRow, of: witnesses, per: witness_key_id, present: "has_witnesses and witnesses.any"}
```

```yaml csd5-draft:acts
acts:
  # Look up a build: drawn while no build lookup is out, disabled until a version is typed.
  - {id: build_ask, present: "build != pending", enabled: "version != blank", reason: mobile.common_required, effect: [{ask: build}]}
  # Look up a key's partner standing.
  - {id: partner_ask, present: "partner != pending", enabled: "key_id != blank", reason: mobile.common_required, effect: [{ask: partner}]}
  # Look up whether something is revoked.
  - {id: revocation_ask, present: "revocation != pending", enabled: "target_id != blank", reason: mobile.common_required, effect: [{ask: revocation}]}
  # Ask for the witness list. No question to type.
  - {id: witnesses_ask, present: "witnesses != pending", effect: [{ask: witnesses}]}
```

### 2.2 What the walked blocks leave out

* **The pickers.** Section 2 says "a version (with project and target
  pickers)". The card names no list of projects or targets, and no route serves
  one, so the draft draws both as optional fields. A picker needs that list
  first; the client lead decides when the screen is built.
* **When the witnesses are asked.** The card rules four lookups and no load.
  The draft asks the witness list on a press like the other three; asking it
  when the screen opens is the other reading, and the client lead's.
* **A refusal of the partner and witness reads.** No node serves either, so
  no node's refusal is known, and the draft models none rather than assume the
  build registry's limiter will front them. CIRISRegistry's own service puts
  both behind its public limiter, whose 429 has no body and no reason id
  (`http.rs:2869-2917`, `middleware/rate_limit.rs:135-145`, `:221-229`); the
  client does not reach that service. A refusal enters the model when a node
  serves the route and says how it refuses.
* **The AI assistant's own 429.** On a node with an AI assistant, a path the
  node does not serve passes through the AI assistant, whose rate limiter can
  answer first with `{error: rate_limit_exceeded, …}` (CSD-087 §2.1 reads it,
  as `refused` keyed on `error`). The draft keys `refused` on `reason_id`, the
  node's registry limiter's member, and leaves that 429 out: it belongs to
  routes the node does not serve, which leave the model as they are served.
* **The status words.** A build status this app does not know is drawn
  verbatim, a licence status in its own word, `unspecified` as "Not stated".
  The model does not tell words apart (`CSD5.md` §6).
* **More than one licence or witness at once.** `per:` rows are checked for one.

## 3. Contracts (who)

**At CIRISServer v0.7.5 (`d8beb4f`).** The client talks to its own node, and no
released node serves any of the four. Two of them are carried by the node's
build registry, mounted only where `CIRIS_REGISTRY_BUILDS=1`
(`src/registry_builds.rs:864-873`, `:892-904`; `src/compose.rs:1149-1155`),
which is "not part of a release until it is complete" and is not in
`routes.tsv`. The other two are on no node and on no AI assistant. A path the
node does not serve is a 404 with no body on a node with no AI assistant, and
on a node with one it is handed to the AI assistant and back, and answered with
the plain-text 404 "no such route on this node or its brain"
(`src/compose.rs:1612-1626`, `src/proxy.rs:127-128`). The witness path is the
exception: `/v1/transparency` is one of the AI assistant's own prefixes, so
its catch-all answers its own JSON 404 `{"detail": "Not Found"}` and does not
hand the request back (CIRISAgent 3.0.13 `routes/node_proxy.py:225-236`,
`runtime/brain_adapter.py:83`). None of these carries a reason id, so the
draft reads all of them as `not_served`.

**The routes as CIRISRegistry's own service serves them.** CIRISRegistry is
folding into CIRISServer (CSD-087 §1); a v0.7.x node takes over the registry
hostnames and answers the old read paths from edition-2 rows
(`src/registry_legacy.rs:1-26`). The fold has so far moved
`/v1/steward-key` and `/v1/trust-root/bundle` into a release, and two of this
card's four behind the flag. The CIRISRegistry cites are `main` @ `1327273`.

| value | endpoint | owner | state at the pins |
|---|---|---|---|
| a build by version | `GET /v1/builds/{version}?project=&target=` | CIRISRegistry (`http.rs:2905`, handler `:1663`); CIRISServer v0.7.5 `src/registry_legacy.rs:227-243`, mounted at `src/registry_builds.rs:897` | **not served by a released node**: on CIRISServer only where `CIRIS_REGISTRY_BUILDS=1`, not in `routes.tsv`. Answers there: 200 record, 404 `{error: not_found}`, 503 `{error: unavailable}`, 429 `{reason_id: builds.rate_limited}`. The client makes no call. Gap `registry-build-lookup-not-built` |
| a key's partner standing | `GET /v1/partner/{key_id}` → `{key_id, partner_role, bond_posted, licensure[], revocation_active, revocation_reason, timestamp}` | CIRISRegistry (`http.rs:2884`, handler `:444`) | **served by the Registry's own service only**; not on CIRISServer v0.7.5, not on CIRISAgent 3.0.13. Gap `registry-partner-lookup-not-served` |
| whether something is revoked | `GET /v1/revocation/{target_id}` → `{license_id, revoked, revoked_at, reason, checked_at}` | CIRISRegistry (`http.rs:2895`, handler `:1053`); CIRISServer v0.7.5 mounts the path at `src/registry_builds.rs:903` | **not served by a released node**: on CIRISServer only where `CIRIS_REGISTRY_BUILDS=1`, not in `routes.tsv`; the client makes no call. On the Registry the field is `license_id` whatever the target is. Gap `registry-revocation-lookup-not-built` |
| the transparency witnesses | `GET /v1/transparency/witnesses` → `{witnesses[], timestamp, note}` | CIRISRegistry (`http.rs:2890`, handler `:832`) | **served by the Registry's own service only**; not on CIRISServer v0.7.5; CIRISAgent 3.0.13's `/v1/transparency` has no `/witnesses` (`routes/transparency.py`). Gap `registry-witnesses-not-served` |
| build by hash | `GET /v1/registry/lookup`; the flagged `GET /v1/builds/hash/{hash}` | CIRISServer | **missing**, CIRISServer#669; CSD-087's (§3 there names the flagged path) |
| the trust-root bundle | `GET /v1/trust-root/bundle` | CIRISServer (v0.7.5 `src/trust_root_api.rs:375`, `routes.tsv:236`) | **live**; CSD-105's |

## 4. Flow (how)

Every tag is `proposed:`, derived from §2.1 (surface `registry_lookup`). Ask
whether a target is revoked on a node that does not serve the lookup, which is
every released node at v0.7.5:

```yaml
expect:
  visible: ["proposed:state_registry_lookup_revocation_result__not_on_this_node"]
  absent:  ["proposed:card_registry_lookup_revocation"]
```

## 5. QA plan

Not drivable: no screen. Once one is built it can be driven against any
released node for the four `not_on_this_node` states. The answered states need
a node that serves the routes; there, a lookup that gets no answer must be
drawn as the error state, never as "not found" or "not revoked" (§2,
`error`). Everything in §2.1
is **read from source**; nothing was observed on a node.

## 6. Status and asks

Sketched, with a CSD5 draft (§2.1).

Open questions, each with who decides:

1. **Which build-by-version read the screen asks** (CIRISServer). The node
   carries the flagged `GET /v1/builds/{version}` (§3) and an edition-2 read,
   `GET /v1/builds/{project}/{version}?target=` (`src/registry_builds.rs:30-33`,
   `:908`), which answers rows, not a build record. Until CIRISServer says which one a
   person's lookup is, the draft keeps the card's Registry contract.
2. **Whether the witness list survives** (CIRISRegistry, and CIRISServer as
   the host the fold moves to). CC retired `transparency_log:*` and did not
   replace it (§2). Until it is ruled, the draft keeps the read.
3. **Placement** (the client lead, in CSD-149's map): §2.

Asks, one repo each:

* **CIRISRegistry**: send `partner_role` in the family's lowercase
  vocabulary; send `bond_posted` or drop it; name the revocation response field
  for what it holds (`target_id`, not `license_id`).
* **CIRISServer**: serve the four reads as the Registry folds in.
