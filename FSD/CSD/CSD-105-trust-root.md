# CSD-105 — This device's trust root (the Accord card's detail: posture, adopt a seed, un-trust)

**CSD**: CSD-105 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.2) · **Origin**: split from CSD-067
§3.1 / §4. The Accord card answers *what the root
is*; this leaf answers *whether THIS node trusts it* and carries the two re-root
levers. It is its own `Screen`, so the route checker keys it by its own routes and
CSD-067 could not cite them for it (CSD.md §4.1: a citation counts on the screen
or a sibling, and a leaf that renders a different composable is neither)
**Flow**: `testing/flows/drafts/csd-105-trust-root.yaml` — draft, `client: "unreleased"`
**Sibling leaf**: CSD-108 (Steward purge), another leaf of Accord. This card acts
on THIS node's acceptance of a root. CSD-108 acts on the canonical's corpus,
under that root's cosigned `takedown_notice`, and its tombstones replicate. Only
the loopback-refusal rendering is shared (`purge_loopback_only` follows
`trust_root_loopback_only`).

```yaml csd:stage
stage: building
owner: CIRISClient
```

**Code gaps.** Where this card and the client code disagree today, each proven against the tree by `packaging/check_csd_code_gaps.py`. Closing one means deleting its entry in the same commit.

```yaml csd:code_gaps
- id: charter-quorum
  card: 'the verdict field is signer_count (a clean break, no alias)'
  code: 'trustRootView reads signer_count on v62 and unknown nodes, and charter_quorum only for edition-1 nodes, which still send it'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/federation/TrustRoot.kt
  open_while: '"charter_quorum" // edition 1 only'
  blocked_on: 'retiring 0.5.x support'
- id: bake-not-adopted
  card: 'posture has no bake_not_adopted on v62.0; the arms carry {leg, detail}'
  code: 'TrustRoot.kt still models bake_not_adopted'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/federation/TrustRoot.kt
  open_while: 'bake_not_adopted'
  blocked_on: 'O1'
- id: standing-stalled
  card: 'Stalled (revocations leave too few active founders) is its own standing, neither Rooted nor NotRooted'
  code: 'GenesisState has no stalled arm'
  issue: 'CIRISClient#736'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/federation/TrustRoot.kt
  open_until: 'STALLED'
  model: root.standing.Stalled
  blocked_on: 'O1'
- id: lineage-head-unread
  card: 'the lineage head is read before attaching (CC 3.2 T4a / T6); GET /v1/trust-root/lineage-head serves the head chain since 0.7.0'
  code: 'no client method reads GET /v1/trust-root/lineage-head; the import attaches with no head'
  issue: 'CIRISClient#734'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_until: 'v1/trust-root/lineage-head'
- id: listing-wire-shape
  card: 'the listing is read in the shape CIRISServer v0.7.5 sends: {owner, roots[{root, bundle, owner_accepts}], entrenched, banner, held, valid, has_head, forks, other_roots, statements} (src/trust_root_api.rs:63-101); a root is named by `root` and its acceptance is `owner_accepts`'
  code: 'TrustRootListingDto reads posture and roots[{root_key_id, root_kind, accepted, verdict}] (the 0.5 shape), so on v0.7.5 the posture reads as a state this app does not know, every root is drawn with a blank id and every line of it as not said, Un-trust is offered on every root, and it sends DELETE /v1/trust-root/ with an empty id, which no route of the node matches: the node passes it to the AI assistant or answers a bare 404 (src/compose.rs:1612-1626), drawn as trust_root_untrust_not_on_this_node, and nothing is withdrawn'
  issue: 'CIRISClient#629'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/federation/TrustRoot.kt
  open_until: '"owner_accepts"'
- id: loopback-refusal-unread
  card: 'off this device the answer is the loopback sentence (trust_root_loopback_only), a fact about place, never the generic refusal block; v0.7.5 answers 403 {reason_id: auth.loopback_only} (src/auth/loopback.rs require_loopback, src/auth/refusal.rs:67-71)'
  code: 'trustRootFailure maps a 403 to LoopbackOnly only when reason_id is absent or trust_root.loopback_required, so the v0.7.5 refusal is drawn as an unnamed refusal under trust_root_error and the loopback block is never drawn'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/federation/TrustRoot.kt
  open_until: 'auth\.loopback_only'
- id: import-wire-shape
  card: 'adopting sends what the v0.7.5 door reads, {statements: [hex]} or {statements_base64: [...]} (src/trust_root_api.rs:114-152), and reads {placed, entrenched, banner} (:154-161); fact 2 of the confirm names the root the statements found'
  code: 'importTrustRoot sends {bundle, allegiance_from?}, which v0.7.5 reads as no statements and refuses 400 trust_root.malformed_body (:150-151) every time; TrustRootImportResult reads installed/accepted, which v0.7.5 does not send; seedCharterRoot looks for a genesis-charter attestation a v62 seed does not carry'
  issue: 'CIRISClient#629'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'put\("bundle", bundle\)'
- id: served-bundle-frozen
  card: 'the seed card shows the genesis this device runs on, for the out-of-band compare of its object id (section 1.1): on v0.7.5 GET /v1/trust-root/lineage-head answers that id as `genesis`, with the head and the lineage''s family_key_id (src/trust_root_api.rs:265-322, :371), and GET /v1/trust-root/statements serves the statements themselves (serve_bundle :234-247, :369)'
  code: 'getTrustRootBundle reads GET /v1/trust-root/bundle, which v0.7.5 answers with the frozen v4 registry body for old Verify releases, the same bytes on every node (:325-334, :375). Its served_by is an object ({node_key_id, accepts_this_root}) where TrustRootBundleDto reads a string, so the decode throws and servedBundleRead(e) draws no seed card at all (TrustRoot.kt:126-128); were it read, its fingerprint would be the v4 registry''s, not this device''s genesis'
  issue: 'CIRISClient#721'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'v1/trust-root/bundle"\)'
- id: untrust-behind-confirm
  card: 'withdrawing this device''s acceptance takes one step: the row is trust:{job}:{version} withdraw, whose pinned confirm cell is false (a way out, L6)'
  code: 'Un-trust opens a destructive ConfirmSheet (sheet_trust_root_untrust) and sends only from its confirm'
  issue: 'CIRISClient#721'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TrustRootScreen.kt
  open_while: 'untrustStage as\? UntrustStage\.Confirming'
  # Do not close this by taking the sheet away while the open question of section 2.2 stands: on v0.7.5 nothing
  # takes an un-trust back, and the sheet is the only thing between the press and every root-gate failing closed.
  blocked_on: 'section 2.2 "Open": CIRISConstitution (the cell); CIRISServer answered with its accept route in 0.7.7'
- id: refusal-ids-unread
  card: 'each refusal v0.7.5 sends has its own sentence: trust_root.genesis_unreadable, trust_root.malformed_body, trust_root.import_refused, trust_root.withdraw_failed, trust_root.no_root, auth.loopback_only'
  code: 'trustRootRefusalKey knows only the 0.5 ids, so genesis_unreadable, malformed_body and import_refused are drawn as This device refused ({id})'
  issue: 'CIRISClient#721'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/federation/TrustRoot.kt
  open_until: '"trust_root\.import_refused"'
- id: untrust-copy-way-back
  card: 'no copy promises a way back this screen does not offer: on v0.7.5 an import writes no acceptance (src/trust_root_api.rs:153-161) and no other route this screen reaches writes one (section 2.2)'
  code: 'mobile.trust_root_untrust_signs tells the person that adopting the seed again restores trust'
  issue: 'CIRISClient#721'
  where: client/androidApp/src/main/assets/localization/en.json
  open_while: 'adopting the seed again restores trust'
- id: adopt-copy-acceptance
  card: 'the adopt confirm says who signs what the import writes: on v0.7.5 the import places the holders'' signed genesis statements and this device signs nothing (src/trust_root_api.rs:153-161)'
  code: 'mobile.trust_root_import_signs says this device writes its own acceptance, and the owner''s too'
  issue: 'CIRISClient#721'
  where: client/androidApp/src/main/assets/localization/en.json
  open_while: 'This device writes its own acceptance'
- id: adopt-copy-trusts
  card: 'fact 2 of the adopt confirm says what the import changes: on v0.7.5 it places a bundle of a lineage this device already holds (a later bundle, or the one in force again) and makes no root trusted; a first bundle of any other lineage is refused, since the route passes the door no anchor (src/trust_root_api.rs:123-128, :153)'
  code: 'mobile.trust_root_import_what says "It will trust {root}, and every trace:* row it serves will rest on that root", and mobile.trust_root_import_what_unknown says it will trust the root the charter names'
  issue: 'CIRISClient#721'
  where: client/androidApp/src/main/assets/localization/en.json
  open_while: 'It will trust \{root\}'
- id: untrust-way-back-not-offered
  card: 'on a device whose server serves it (0.7.7 and later), a root this device holds and no longer trusts offers to be trusted again (section 2.2)'
  code: 'no client method calls POST /v1/trust-root/{root_key_id}/accept (CIRISServer#1079, src/trust_root_api.rs:225-277 at 0.7.8), so from this app an un-trust cannot be taken back'
  issue: 'CIRISClient#721'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_until: '/v1/trust-root/[^"\n]*/accept'
```

**Model.** What this card draws and offers, cited from CIRISConstitution's formal model (pinned in `packaging/model/`) and held to it by `packaging/check_csd_model.py`: a modelled state the card leaves out, or a signer, policy or confirm that differs, fails CI.

```yaml csd:model
- var: root.standing
  states: 'NotRooted Stalled Rooted'
  code: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/federation/TrustRoot.kt
  code.NotRooted: 'PRE_GENESIS'
  code.Rooted: 'ENTRENCHED'
```

**Root head, with witnessing off.** For the genesis lineage the head is `none`, `current` (a founder-quorum signature descending by `prev_head_digest` from the anchored head) or `frozen` on equivocation; `witnessed_fresh` and `stale` never occur in it (CC 3.2 T6, CC 5.3.4; CIRISConstitution's reading, 2026-11-21). The pinned STATE_TABLE has no `current` yet and CC will add it, so `root.head` is not cited here until it does: citing it now would card witness states this lineage cannot reach.

## 1. Mission (why)

**A person on the node's own machine can see whether this node accepts a
trust root (on v62: the root identity reference whose community the genesis
holders founded; on 0.5.x the accord family), whether persist finds that root sound — leg by
leg — and can adopt a different portable seed, behind a confirm that says which
node, what changes, and who signs, or withdraw the node's acceptance in one step,
since withdrawing is a way out (§2.2).**
Serves **Core Identity** and **Integrity**. On CIRISServer v0.7.5 the node
offers less than this: its import roots no lineage this device does not
already hold, and nothing takes an un-trust back (§2.2).

CC 3.2 makes both levers a MUST, not a feature: *"A conformant consumer MUST be
able to re-root: untrust the canonical group, pin a different … community
instead or in addition, or run with none"* (`part_3_the_namespace.md:637`), and
T3 makes un-trust *one row* — *"remove the acceptance edge and every downstream
gate … fails closed emergently"* (`:714`). `DELETE /v1/trust-root/{id}` is that
row; `POST /v1/trust-root/import` is the "instead or in addition". A client that
runs the genesis ceremony and cannot adopt or revoke a root has built the
walled garden CC 3.2 names as the failure.

**Two facts the screen refuses to blur.** Installing a seed's records makes a
root KNOWN; writing this node's `trust:accepts` edge makes it TRUSTED — the
server reports the two acts apart (`src/trust_root_api.rs:281-291`) and so does
the screen. And the loopback refusal is a fact about *where this device is*,
never about *what this node trusts*: off the node's machine the answer is a
sentence, not an empty list.

### 1.1 On v62 (audit of 2026-11-21)

**This edition begins a new mesh.** Nothing of the earlier mesh carries: its
roots, bundles (v1–v4), holders A1/B1/C1, canonical records and family rows give
no standing here. A node upgrading to it deletes its earlier store and starts
before its genesis, and an earlier-form bundle offered to it is refused as
`earlier_form_object` (CEREMONY intro and §4; CC 2.6.1.12; persist
`src/store/edition_upgrade.rs:257` `delete_earlier_store`;
`edition2/genesis.rs:1745`).

The two levers (adopt, un-trust) and the four failure blocks still hold. What
changes:

* **Import is statements plus an anchor**, not a `GenesisBundle` JSON: persist
  `Engine::put_genesis_bundle(statements, Some(anchor))`. The anchor is the
  holders' thumbprints until the genesis's object id is published, then the
  **bundle object id** (`bundle_object_id`, CC 5.3.4: "the genesis's object id
  is published once step 4 is signed"; CEREMONY step 5; Verify
  `genesis.rs:126-140`). A node anchored by object id holds any other genesis
  void. The out-of-band compare is of the object id, before import; CIRISServer#404's
  ask becomes "show the object id and the anchor before import".
* **Refusals are Verify's tokens:** `genesis_bundle_malformed` (with reasons
  such as `recovery_commitment_shared`, `scope_missing_infra`),
  `genesis_bundle_not_anchored`, `genesis_bundle_count_unmet`,
  `genesis_bundle_row_invalid` (details such as `seat_dial_hints_missing`),
  `genesis_bundle_row_unplaced`, `genesis_holder_custody`, and
  `earlier_form_object` for any v1–v4 bundle (Verify `genesis.rs:540-555`).
* **"Held short" is a state, not a failure.** Voices may arrive one at a time;
  "imported, waiting for more voices" is named and neutral.
* **The posture's four arms stand**, each with `{leg, detail}`, `leg ∈ {anchor,
  canonical}` (persist `federation/genesis/posture.rs:233-250`). There is **no**
  `bake_not_adopted` and no bake on v62.0. Details to render (not parse): "no
  `ceg-genesis-bundle/2` is held" (before the genesis); "a fork of the genesis …
  a reader roots on neither" (`PreGenesis{leg: anchor}`, `:430-433`), shown as
  "this node roots on neither; re-anchor by the object id" (CEREMONY §5); "held
  genesis bundles no longer read Valid" (divergent).
* **The verdict's `charter_quorum` is now `signer_count`** (same members; a clean
  break with no alias, persist `federation/trust_root.rs:596-597`). Its wording is
  "a strict majority of the standing accord roster (2·yes > N; N from the holders
  of the bundle in force)", with the numbers as the node reports them.
  **Built:** `trustRootView(entry, edition)` reads `signer_count` on a v62 or
  unknown-edition node and `charter_quorum` only on an edition-1 node
  (`/v1/federation/conformance` → `edition`; `TrustRootTest`).
* **What the confirm names.** bundle/2 has no `genesis-charter` attestation. Fact
  2 of the adopt confirm is the bundle's `family_key_id`, its holders (count N),
  its seats and its object id (Verify `genesis.rs:1-20`).
* **The seats' dial hints** are the cold-start seed: each seat's binding carries
  signed, ordered `dial_hints` (at most 8, CC rc22 `3004759`; at least one `tcp`; a host is a DNS
  name or an IP literal), signed by the seat's own custody. Once a link is up
  the seat's live signed route row supersedes them (CC part_5:738; CC 2.6.8;
  refusals `seat_dial_hints_missing`, `dial_hint_malformed`).
* **Witnesses.** The SCITT model replaces witnesses with transparency services.
  The genesis charter is witnessed-off with no witnessing member (Eric's
  ruling); a later charter adding services is a later bundle at a strict
  majority. The field shape is **OPEN — CIRISConstitution rc22 (O5)**.
* **One acceptance edge.** `trust:accepts:v1` names the root's held head (T4a);
  the pre-v53 legacy edge is gone (persist `edition2/fixture_trust_root.rs:14`).
* **The halt's reach.** Only a node holding a live acceptance edge is in the
  halt's reach, and un-trust stops the next halt, not one already latched (CC
  4.2.1; CC 4.2.6, second residual).
* **Routes.** `trust-root`, `/import`, `DELETE /{id}` and `/bundle` are kept and
  re-implemented; their shapes are 0.6: pending (CIRISServer, O1), and what
  v0.7.5 serves is read from source in §2.2. What
  `GET /v1/trust-root` lists first is **OPEN — CIRISServer (O6)**.

## 2. Surface (what)

```yaml csd:surface
surface: null                     # NOT a NavSurface — a leaf of the Accord card
flow_only: true                   # no sidebar row reaches it
screen: TrustRoot                 # `object TrustRoot : Screen()` — CIRISApp.kt
entry: Accord's `btn_accord_open_trust_root` (`AccordTrustRootEntry.kt`; `onOpenTrustRoot`, CIRISApp.kt) — More › rules › Accord (CSD-149 §2.7; CSD-067 §2), then the row
exit: back to `Screen.Accord`; `screenToSurface` keeps `NavSurface.Accord` lit (`ScreenToSurfaceTest.theStatedConventionStillHolds`)
```

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:genesis_posture
    use: display-only
    type: "enum[entrenched,pre_genesis,divergent,unreadable,unknown]"
    example: "entrenched"
    renders: "the posture card — ENTRENCHED is the one green arm; PRE_GENESIS names the missing leg, except (0.5.x only; v62 has no bake and no `bake_not_adopted`, §1.1) when persist v53 says the leg's newer bake was not adopted (`reason.kind: bake_not_adopted`): with `held_root_in_force` it reads 'Newer root not adopted: the previous root stays in force ({leg} leg)', never 'not rooted', and the node's banner (persist's ROOT NOT ADOPTED) rides beneath as given; DIVERGENT is danger; UNREADABLE is the error treatment; a token this app has not heard of is shown verbatim and never green"
    tag: txt_trust_posture_state
  - ceg: x_private:node_accepts_root
    use: display-only
    type: bool
    example: true
    renders: "'Trusted by this device: Yes: this device's acceptance reaches it' from verdict.edge_exists, never from the wire's `accepted` (CIRISServer#681); on v0.7.5 the fact is `owner_accepts` (gap listing-wire-shape)"
    tag: "row_trust_root_accepted_${root}"
  - ceg: x_private:root_valid
    use: display-only
    type: bool
    example: true
    renders: "persist's trust_root_valid gate for this root; unknown when the root could not be evaluated"
    tag: "row_trust_root_valid_${root}"
  - ceg: x_private:charter_legs
    use: display-only
    type: string
    example: "self-declares this root: yes · carries a recovery commitment: yes"
    renders: "the two charter legs of CC 3.2 T3 (root_self_declares, charter_has_recovery), so a person un-trusting on a failed verdict sees which leg failed"
    tag: "row_trust_root_charter_${root}"
  - ceg: x_private:charter_quorum
    use: display-only
    type: string
    example: "2 of 2 required (roster 3)"
    renders: "the count over the seated holders — met in ink, short in danger. On v62 the verdict field is `signer_count` (was `charter_quorum`, a clean break, §1.1), read as a strict majority of the standing roster with m and N from the node"
    tag: "row_trust_root_quorum_${root}"
  - ceg: "hardware_custody:{platform}"
    bind: {platform: yubikey_5_fips}
    use: display-only
    type: "list[string]"
    example: ["ExternalSecureElement"]
    renders: "one row per seated holder: the class Layer A found, Layer A / Layer B pass·fail·unchecked, and the refusal sentence when there is one"
    tag: "row_trust_root_holder_${root}_${holder}"
  - ceg: x_private:drill_band
    use: display-only
    type: "enum[green,yellow,red]"
    example: "green"
    renders: "the last drill, banded 0–90 · 90–180 · 180+/never (CC 3.2 T4) — a signal, so no band is ever drawn in the danger tone"
    tag: "row_trust_root_drill_${root}"
  - ceg: "accord:halt_status"
    use: display-only
    type: "enum[halted,not_halted,unknown]"
    example: "not_halted"
    renders: "whether the halt latch is set on this root, as persist reports it"
    tag: "row_trust_root_halt_${root}"
  - ceg: x_private:bounded_until
    use: display-only
    type: string
    example: "2026-12-01T00:00:00Z"
    renders: "when this verdict can first stop holding on time alone, or 'nothing time-bounded'"
    tag: "row_trust_root_bounded_${root}"
  - ceg: x_private:import_installed
    use: display-only
    type: bool
    example: true
    renders: "'Installed — yes': the seed's records were written (the root is KNOWN)"
    tag: txt_trust_root_import_installed
  - ceg: x_private:import_accepted
    use: display-only
    type: bool
    example: true
    renders: "'Accepted — yes': this node's trust:accepts edge was written (the root is TRUSTED); installed-but-not-accepted is its own sentence"
    tag: txt_trust_root_import_accepted
  - ceg: x_private:untrust_withdrawn
    use: display-only
    type: string
    example: "humanity-accord"
    renders: "which acceptance was withdrawn, or that there was none to withdraw; records retained; whether the node is still entrenched"
    tag: txt_trust_root_untrust_withdrawn
  - ceg: x_private:witnessed_head
    use: display-only
    type: unconfirmed
    blocked_by: CIRISServer#693
    example: "head 9f3a… · no transparency services at genesis — the genesis charter is witnessed-off; a later bundle, at a strict majority of the standing roster, may add them (O5)"
    renders: "the root's current lineage head and the witness quorum over it — what CC 3.2 T4a says a consumer MUST hold before attaching. The head is served since 0.7.0 and not read (gap `lineage-head-unread`); no node serves cosignatures over it"
    tag: "proposed:row_trust_root_head_${root}"
  - ceg: x_private:seed_fingerprint
    use: display-only
    type: unconfirmed
    blocked_by: CIRISServer#404
    example: "3f9a0c1d2e4b5a67"
    renders: "the seed's fingerprint BEFORE it is installed, for the out-of-band comparison CC 3.2 T5 calls a first-class step; import installs and accepts in one call and previews nothing. On v62 the value is the bundle's object id (before its publication, the holders' thumbprints), §1.1"
    tag: "proposed:txt_trust_root_import_fingerprint"
```

**`x_private:` throughout, on purpose.** The values this screen draws are
persist's *verdict* about a root and the node's *posture* — `TrustRootVerdict`
and `GenesisPosture` (CIRISPersist v48.0.0 `federation/trust_root.rs:374`,
`genesis/posture.rs:255`) — not CEG rows. The one CEG object underneath, the
node's own `delegates_to(node → root)` bearing `trust:accepts:v1` (CC 3.1.1),
is what `DELETE` removes and `import` writes; the screen shows its *existence*
(`edge_exists`) and never the row. `accord:halt_status` and
`hardware_custody:{platform}` bind the same way CSD-067 binds them.

```yaml csd:states
populated: {tag: card_trust_posture, renders: "the posture card, then one card per root the node lists (on 0.5.x humanity-accord is always first, trust_root_api.rs:156-157; what lists first on v62 is OPEN, O6), then the adopt-a-seed card"}
empty:     {tag: trust_root_empty, renders: "'This device reports no roots at all.' — on v0.7.5 the answer of a node with no genesis in force (roots_in_force, src/mesh_genesis.rs:189-208); a 0.5 node always listed the accord"}
loading:   {tag: trust_root_loading, renders: "the StateBlock spinner while GET /v1/trust-root is in flight; nothing below it prints its empty sentence"}
error:     {tag: trust_root_error, renders: "'Could not read this device's trust root.' with the node's detail — and NOT trust_root_loopback_only, which is its own block: a fact about where this device is"}
```

**Four blocks that are not the same block.** `trust_root_loading`,
`trust_root_empty`, `trust_root_error` and `trust_root_loopback_only` are four
tags on four renderings (`TrustRootFailureBlock`), plus `trust_root_not_on_this_node`
for a node that predates the routes (404, no `reason_id`). The flow's second
leg asserts the loopback block *and the absence of* `card_trust_posture` and
`trust_root_empty`, because a phone rendering "no roots" for a node that trusts
the accord is the precise lie CIRISServer#652 exists to prevent.

### 2.1 The two confirms, three facts each

* **Adopt** (`sheet_trust_root_import`): *which node* — this node, by URL;
  *what changes* — the root the seed's charter names, read from the
  `genesis-charter` attestation the way the server reads it
  (`mesh_genesis::charter_root_key_id`; on v62 there is no such attestation and
  the fact is the bundle's `family_key_id`, holders, seats and object id, §1.1); *who signs* — this node writes its own
  `trust:accepts` edge, the app holds no keys. **On v0.7.5 two of these change**
  (§2.2): the import places a bundle of a lineage this device already holds and
  trusts nothing new, so fact 2 names that lineage and says no root becomes
  trusted (gap `adopt-copy-trusts`); and this device signs nothing, the holders'
  statements are placed as signed, so fact 3 says so (gap `adopt-copy-acceptance`).
  Plus a `note`
  (`trust_root_import_note`), which is not a fourth fact: the node offers no
  preview of a seed before installing it, so the T5 out-of-band comparison
  cannot happen here (CIRISServer#404), and the sheet says so instead of
  pretending to a check.
* **Un-trust** (`sheet_trust_root_untrust`, destructive): *which root*; *what
  changes* — when it is the last accepted root, that every root-requiring gate
  fails closed and no `trace:*` row is served (`untrustConsequence`, conservative:
  a root whose acceptance is unknown does not count as "another remains"); *who
  signs* — this node withdraws its own edge; the root's records are kept.
  **The card's rule is now one step, with no sheet** (§2.2): the row is a
  `withdraw` of `trust:{job}:{version}`, whose pinned `confirm` cell is false,
  and a confirm in front of a way out is refused like a missing one (L6). The
  three facts move beside the button, and none of them promises a way back
  (on v0.7.5 there is none, §2.2 "Open"); the code still draws the sheet, and
  its third fact says adopting the seed again restores trust, which is not
  true on v0.7.5 (gaps `untrust-behind-confirm`, `untrust-copy-way-back`).

### 2.2 The screen as a function of its inputs (CSD/5)

The three blocks below are this screen as a function of two reads (the listing
and the served seed), of what the person has typed, picked and pressed, and of
the two writes. `packaging/check_csd5.py` walks every state they allow and checks
the laws in each (`FSD/CSD5.md`); the same model is `formal/csd5/CSD105.tla`. The
card has no surface id, so the flow id `trust_root` stands in for it in every tag.

**The model follows the card; the code gaps name what the code does today.**
Every `where:` and every outcome below is **read from source** at CIRISServer
v0.7.5 (`src/trust_root_api.rs`, `src/mesh_genesis.rs`, `src/auth/loopback.rs`,
`src/auth/refusal.rs`); nothing here was observed on a node. Five things the
v0.7.5 node does that the code does not yet follow are gaps, not states:

* **The listing changed shape** (`trust_root_api.rs:63-101`):
  `{owner, roots[{root, bundle, owner_accepts}], entrenched, banner, held, valid,
  has_head, forks, other_roots, statements}`, with no `posture` and no verdict.
  The code reads the 0.5 shape, so on v0.7.5 every root is drawn with a blank id
  and every line as "This device did not say", Un-trust is offered on every
  root, and it sends `DELETE /v1/trust-root/` with an empty id, which no node
  route matches: it reaches the AI assistant or a bare 404 and is drawn as "this
  device can't report its trust root yet", and nothing is withdrawn
  (`listing-wire-shape`). The model keeps the per-root lines the code draws (the
  acceptance, and the 0.5 verdict's lines); v0.7.5 sends an answer only for the
  acceptance (`owner_accepts`), so there the verdict lines can only say "This
  device did not say". Which of them the card keeps for v0.7.5 is open with the
  route shapes (CIRISServer, O1; §1.1).
* **The loopback refusal has an id now**, `403 auth.loopback_only`
  (`auth/loopback.rs`, `require_loopback`). The code reads a 403 as the place
  fact only without an id, so the place sentence is never drawn on v0.7.5
  (`loopback-refusal-unread`).
* **Adopt sends what the 0.5 node read** (`{bundle, allegiance_from?}`); the
  v0.7.5 door reads `{statements}` or `{statements_base64}` and refuses anything
  else `400 trust_root.malformed_body` (`:114-152`), so every adopt from this
  client is refused today (`import-wire-shape`). The v0.7.5 door reads no
  `allegiance_from` (an unknown member, dropped) and reads `confirm_later_bundle`
  only to ignore it (`:117-132`), so the optional address field the card keeps
  has no effect on v0.7.5.
* **The import roots nothing new on v0.7.5.** The route hands persist's door no
  anchor (`put_genesis_bundle(&stmts, None)`, `:153`), and "a first bundle of
  another lineage is still refused by the door, which this route offers no
  anchor" (`:123-128`): `409 trust_root.import_refused`. What it can place is a
  bundle of a lineage this device already holds, a later one or the one in force
  again (the test at `:464-473`). So CC 3.2's "pin a different community
  instead or in addition" is not offered by this node from this screen; that is
  CIRISServer's to answer (§1.1, O1), and the adopt confirm's copy that says the
  device "will trust" the seed's root is a gap (`adopt-copy-trusts`).
* **`GET /v1/trust-root/bundle` is the frozen v4 registry body** on v0.7.5,
  byte for byte the same on every node (`:325-334`, `:375`). Its `served_by` is
  an object where the client reads a string, so the read fails and no seed card
  is drawn; read, it would show the registry's fingerprint, not this device's.
  The object id to compare is `genesis` on `GET /v1/trust-root/lineage-head`
  (`:316-321`), and the statements themselves are `GET /v1/trust-root/statements`
  (`:369`); the client reads neither (`served-bundle-frozen`, `lineage-head-unread`).
* **Three sentences promise what v0.7.5 does not do**: that adopting the seed
  again restores trust, that adopting writes this device's acceptance, and that
  the device will trust the seed's root (`untrust-copy-way-back`,
  `adopt-copy-acceptance`, `adopt-copy-trusts`).

**Adopting has no way back; un-trusting is a way out.** On v0.7.5 an import
places the holders' signed genesis statements through persist's door
(`Engine::put_genesis_bundle`, `:153`) and signs no row of this device's; no
route removes a placed statement, and an un-trust keeps the records
(`records_retained: true`, `:197`). So `adopt_seed` is a write with no row and
no way back, which registry draft 7 confirms (`way_back: none`, `confirm: true`,
`FSD/CSD5.md` §5.1): it is sent only from the sheet's confirm. It writes no
acceptance and, since it roots no lineage this device does not hold, leads to
none: an acceptance is one per lineage (`mesh_genesis.rs:125-130`), and the
owner's is written at `self` by the node (`accept_root(... SelfScope)`), never
by this route. Un-trust withdraws every live `trust:accepts:v1` edge a key on
this device signed (`withdraw_trust_acceptance`, `mesh_genesis.rs:507-603`):
the row is `trust:{job}:{version}` `withdraw`, whose pinned cell is
`confirm: false` (CC `manifests/transitions.json`; the table's way back is an
`authorize` by the same signer), so it takes one step.

**Open: the model and the node disagree on un-trust's way back.** Who decides:
CIRISConstitution (the `undo` and `confirm` cells of `trust:{job}:{version}`
`withdraw`) and CIRISServer (whether a re-accept is offered); Eric rules if
they differ. The pinned table says a withdrawn acceptance is undone by a new
`authorize` at `self` by the same signer (`undo: {via: authorize}`), so the
withdraw is a way out and its cell is `confirm: false`. v0.7.5 offers this
screen no such `authorize` a person can choose: an import writes no acceptance
(`trust_root_api.rs:153-161`), and no other route this screen reaches writes
one, so on a v0.7.5 node un-trusting cannot be taken back from here. Since
0.7.7 the server's half is answered: `POST /v1/trust-root/{root_key_id}/accept`
writes the device's acceptance again (CIRISServer#1079; 409 `trust_root.not_in_force`,
`trust_root.no_owner` or `trust_root.owner_pen_unavailable`, 404 `trust_root.not_held`),
and the app does not offer it (gap `untrust-way-back-not-offered`). Per
AGENTS.md the card
does not pick a side: it carries the pinned cell, `confirm: false`, marked
**provisional**, records the disagreement here, and the CIRISConstitution owner
is to be told (it is the cell's to move, or CIRISServer's to offer the
re-accept). Until it is settled: no words on this screen promise a way back
(gap `untrust-copy-way-back`), and the code's confirm sheet stays (gap
`untrust-behind-confirm` is `blocked_on` this question, so it is not closed by
taking the sheet away). Recorded 2026-12-21.

```yaml csd:inputs
context: [window]
local:
  # The two text fields of the adopt card. A seed loaded from a file fills `seed` exactly as typing does.
  seed:       {type: text}
  allegiance: {type: text}
  # A pick the platform's file picker refused as too large (FilePickerDialog, TrustRootScreen.kt:210-223). Whether the
  # picker is open is not an input: this screen draws nothing for it, and its answers are the acts below (as CSD-010).
  too_large: {type: bool}
  # What the adopt card says under its buttons (ImportStage, TrustRootViewModel.kt:46-55): a seed that is not a JSON
  # object (nothing sent), or the answer of the last adopt. accepted / known_only / unread are the three kinds of a 2xx.
  adopt_at:   {type: enum, values: [idle, not_json, accepted, known_only, unread, refused, failed], keyed_on: reason_id}
  # What the last un-trust said (UntrustStage, TrustRootViewModel.kt:58-64).
  untrust_at: {type: enum, values: [idle, done, refused, failed], keyed_on: reason_id}
reads:
  # GET /v1/trust-root (CIRISServer v0.7.5 src/trust_root_api.rs:394, list_roots :63-102), loopback-gated and nothing
  # else (:401-403; no session is read). Asked at the node URL the app runs beside (CIRISApp.kt, Screen.TrustRoot).
  #   listed:   200 {owner, roots[{root, bundle, owner_accepts}], entrenched, banner, held, valid, has_head, forks,
  #             other_roots, statements} (:86-99). On a 0.5 node (CIRISServer#400 to 0.5.x) the 0.5 shape
  #             {posture, banner, entrenched, roots[{root_key_id, root_kind, accepted, verdict}]} (this card's section 3).
  #   refused:  403 {error, reason_id: auth.loopback_only} from any caller not on this device (src/auth/loopback.rs:44-57
  #             require_loopback; src/auth/refusal.rs:67-71), whose sentence is a fact about place, not about roots;
  #             or 503 {error, reason_id: trust_root.genesis_unreadable, detail} when the genesis cannot be read (:100).
  #   not_here: a bare 404 from a node older than the routes (before CIRISServer#400); every v0.7.5 node serves it.
  # Anything else (a timeout, a body that does not decode) is `failed`.
  roots:
    via: {verb: GET, path: /v1/trust-root}
    of: []
    carries:
      answer: {type: enum, values: [listed, refused, not_here], keyed_on: reason_id, served_by: node}
      # The listing names at least one root (v0.7.5: one per lineage in force, roots_in_force, mesh_genesis.rs:189-208).
      rows: {type: bool, facet: data}
      # 0.5 only: persist's posture said `unreadable`. v0.7.5 sends no posture, so this is never set there.
      unreadable: {type: bool, facet: data}
      # The node sent an operator banner (v0.7.5 posture.banner(), :91; null once entrenched).
      banner: {type: bool, facet: data}
      # The root's acceptance is not reported false (v0.7.5 owner_accepts is true, false or null, :76-79), so
      # Un-trust is offered: an unknown acceptance is still withdrawable (the node answers `withdrawn: false`).
      withdrawable: {type: bool, facet: data}
      # 0.5 only, per root: the verdict carried an `error`; its lines then say so instead of valid/charter/halt/bounded.
      eval_error: {type: bool, facet: data}
      # 0.5 only, per root: the verdict carried a signer count, a drill band, held keys' hardware.
      quorum:  {type: bool, facet: data}
      drill:   {type: bool, facet: data}
      holders: {type: bool, facet: data}
    where:
      - "roots.answer = listed or not (roots.rows or roots.unreadable or roots.banner)"
      - "roots.rows or not (roots.withdrawable or roots.eval_error or roots.quorum or roots.drill or roots.holders)"
  # GET /v1/trust-root/bundle, public (no loopback gate, no session; :375, public_router :365-385).
  #   shown:        200 {bundle, community, bundle_fingerprint, charter_root_key_id, served_by}. On v0.7.5 this is the
  #                 frozen v4 registry body (V4_TRUST_ROOT_BODY, :325-334), the same on every node, whose served_by is an
  #                 object the client cannot decode, so the read fails and no card is drawn (gap served-bundle-frozen).
  #   not_in_force: 409 {reason_id: trust_root.bundle_not_in_force} on 0.5.220 to 0.6 (CIRISServer#726); v0.7.5 never sends it here.
  #   not_here:     a bare 404 from a node older than 0.5.220; the card is then simply not drawn.
  # A failure draws nothing either (servedBundleRead, TrustRoot.kt:126-128): the card is absent, never an error over the listing.
  bundle:
    via: {verb: GET, path: /v1/trust-root/bundle}
    of: []
    carries:
      answer: {type: enum, values: [shown, not_in_force, not_here], keyed_on: reason_id, served_by: node}
writes:
  # POST /v1/trust-root/import (:395, import_root :114-165), loopback-gated. Places the holders' signed genesis
  # statements; this device signs nothing (no row), and nothing removes a placed statement (no way back).
  #   2xx: {placed, entrenched, banner} (:156-160). The 0.5 node answered {installed, accepted, ...}: both, `accepted`;
  #        installed and not accepted, `known_only` (TrustRootTest.anImportInstalledButNotAcceptedIsNeverASuccess);
  #        anything else, `unread` (both lines say no: what v0.7.5's body decodes to today, gap import-wire-shape).
  #   refused: 400 trust_root.malformed_body (:135, :141, :147, :151), 409 trust_root.import_refused (:163),
  #        403 auth.loopback_only, and on 0.5.220 422 trust_root.bundle_unlabelled. Each carries reason_id.
  adopt_seed:
    via: {verb: POST, path: /v1/trust-root/import}
    sends: [seed, allegiance]
    row: null
    way_back: none
    confirm: true
    in_flight: true
    answers: [accepted, known_only, unread]
    observed_by: roots
  # DELETE /v1/trust-root/{root_key_id} (:396-399, delete_root :177-212), loopback-gated. Withdraws each live
  # trust:accepts:v1 edge a key on this device signed (owner, node, engine; mesh_genesis.rs:507-603), placed at self
  # like the acceptance it retires (mesh_genesis.rs:131, SelfScope).
  #   200: {root_key_id, withdrawn, records_retained: true, entrenched, banner} (:193-202); `withdrawn: false` is
  #        "nothing to withdraw", a success.
  #   refused: 422 trust_root.withdraw_failed (:205-210; also when the owner's acceptance is live and the owner's pen
  #        is not on this device, mesh_genesis.rs:579-588), 400 trust_root.no_root (:179-185), 403 auth.loopback_only.
  # confirm: false is the pinned cell (trust:{job}:{version} withdraw) and PROVISIONAL: v0.7.5 offers this screen no re-accept
  # (section 2.2, "Open").
  withdraw:
    via: {verb: DELETE, path: "/v1/trust-root/{root_key_id}"}
    sends: []
    row: {family: "trust:{job}:{version}", verb: withdraw, scope: self}
    entered_at: self
    confirm: false
    in_flight: true
    observed_by: roots.withdrawable
defs:
  listed:   "roots = ok and roots.answer = listed"
  has_rows: "roots = ok and roots.answer = listed and roots.rows"
  readable: "roots = ok and roots.answer = listed and not roots.unreadable"
  seed_card: "roots = ok and roots.answer = listed and bundle = ok"
```

```yaml csd:view
flow: trust_root
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TrustRootScreen.kt
instances:
  - {id: page, primitive: CardShell, was: screen_trust_root}
  # The listing's one block. `refused` is the node's no with its id, and its body is the sentence that id selects
  # (TrustRootFailureBlock draws exactly one): for auth.loopback_only the place sentence, trust_root_loopback_only,
  # "Only an app running on this device itself can see or change its trust root.", a fact about where this device
  # is and never a report about roots; for any other id, trust_root_error. Which refusal is left out of the model
  # (what the model leaves out, item 2). On v0.7.5 the code draws auth.loopback_only as trust_root_error and never
  # the place sentence (gap loopback-refusal-unread).
  - id: roots
    primitive: StateBlock
    of: roots
    states:
      idle:             "roots = idle"
      loading:          "roots = pending"
      error:            "roots = failed"
      refused:          "roots = ok and roots.answer = refused"
      not_on_this_node: "roots = ok and roots.answer = not_here"
      empty:            "listed and not roots.rows"
      populated:        has_rows
    was: {loading: trust_root_loading, error: trust_root_error, refused: [trust_root_error, trust_root_loopback_only], not_on_this_node: trust_root_not_on_this_node, empty: trust_root_empty, populated: "row_trust_root_accepted_$s"}
    was_why: "TrustRootFailureBlock draws a refusal of the listing under one of two tags chosen by its reason id: the place sentence for the loopback refusal, the generic block for any other; both are the node's no with its id, so the model has one refused state whose words follow the id"
  # The posture card: what the device says of its own genesis. On v0.7.5 no posture is sent (gap listing-wire-shape).
  - {id: posture, primitive: CardShell, of: roots, present: readable, was: card_trust_posture}
  - {id: posture_state, primitive: FieldRow, of: roots, present: readable, was: txt_trust_posture_state}
  - {id: posture_banner, primitive: FieldRow, of: roots, present: "readable and roots.banner", was: txt_trust_posture_banner}
  - {id: posture_unreadable, primitive: FieldRow, of: roots, present: "listed and roots.unreadable", was: trust_root_posture_unreadable}
  # The seed this device runs on, for the out-of-band compare; drawn only under a listing (TrustRootScreen.kt:153-155).
  - {id: served_bundle, primitive: CardShell, of: bundle, present: "seed_card and bundle.answer = shown"}
  - {id: bundle_fingerprint, primitive: FieldRow, of: bundle, present: "seed_card and bundle.answer = shown"}
  - {id: bundle_charter_root, primitive: FieldRow, of: bundle, present: "seed_card and bundle.answer = shown"}
  - {id: bundle_not_in_force, primitive: FieldRow, of: bundle, present: "seed_card and bundle.answer = not_in_force", was: trust_root_bundle_not_in_force}
  # One card per root the listing names, and its lines.
  - {id: root, primitive: CardShell, of: roots, per: root, present: has_rows, was: "card_trust_root_$s"}
  - {id: accepted, primitive: FieldRow, of: roots, per: root, present: has_rows, was: "row_trust_root_accepted_$s"}
  - {id: eval_error, primitive: FieldRow, of: roots, per: root, present: "has_rows and roots.eval_error", was: "row_trust_root_eval_error_$s"}
  - {id: valid, primitive: FieldRow, of: roots, per: root, present: "has_rows and not roots.eval_error", was: "row_trust_root_valid_$s"}
  - {id: charter, primitive: FieldRow, of: roots, per: root, present: "has_rows and not roots.eval_error", was: "row_trust_root_charter_$s"}
  - {id: quorum, primitive: FieldRow, of: roots, per: root, present: "has_rows and roots.quorum", was: "row_trust_root_quorum_$s"}
  - {id: drill, primitive: FieldRow, of: roots, per: root, present: "has_rows and roots.drill", was: "row_trust_root_drill_$s"}
  - {id: halt, primitive: FieldRow, of: roots, per: root, present: "has_rows and not roots.eval_error", was: "row_trust_root_halt_$s"}
  - {id: bounded, primitive: FieldRow, of: roots, per: root, present: "has_rows and not roots.eval_error", was: "row_trust_root_bounded_$s"}
  # One line per held key.
  - {id: holder, primitive: FieldRow, of: roots, per: holder, present: "has_rows and roots.holders", was: "row_trust_root_holder_${s}_$hs"}
  # The last un-trust: in flight, its answer, or the node's no.
  - {id: untrust_sending, primitive: FieldRow, of: withdraw, present: "withdraw = pending", was: trust_root_untrust_sending}
  - {id: untrust_result, primitive: CardShell, present: "untrust_at = done"}
  - {id: untrust_withdrawn, primitive: FieldRow, present: "untrust_at = done"}
  - {id: untrust_records_retained, primitive: FieldRow, present: "untrust_at = done"}
  - {id: untrust_entrenched, primitive: FieldRow, present: "untrust_at = done"}
  - {id: untrust_error, primitive: FieldRow, present: "untrust_at in [refused, failed]", was: trust_root_untrust_error}
  # Adopt a seed.
  - {id: adopt, primitive: CardShell, was: card_trust_root_import}
  - {id: seed, primitive: Field, var: seed}
  - {id: allegiance_from, primitive: Field, var: allegiance}
  - {id: pick_too_large, primitive: FieldRow, present: too_large, was: trust_root_pick_too_large}
  - {id: import_not_json, primitive: FieldRow, present: "adopt_at = not_json", was: trust_root_import_not_json}
  - {id: import_sending, primitive: FieldRow, of: adopt_seed, present: "adopt_seed = pending", was: trust_root_import_sending}
  - {id: import_installed, primitive: FieldRow, present: "adopt_at in [accepted, known_only, unread]"}
  - {id: import_accepted, primitive: FieldRow, present: "adopt_at in [accepted, known_only, unread]"}
  - {id: import_not_yet_accepted, primitive: FieldRow, present: "adopt_at = known_only", was: trust_root_import_not_yet_accepted}
  - {id: import_error, primitive: FieldRow, present: "adopt_at in [refused, failed]", was: trust_root_import_error}
  # The adopt confirm: which device, the root the seed names, who signs; and the note that no fingerprint can be
  # compared here (CIRISServer#404). It draws the seed through fact 2; the optional address stays in its field beneath.
  - id: import
    primitive: ConfirmSheet
    while: "seed != blank"
    shows: [seed]
    was: {note: trust_root_import_note, fact_1: trust_root_import_fact_1, fact_2: trust_root_import_fact_2, fact_3: trust_root_import_fact_3, confirm: btn_trust_root_import_confirm, cancel: btn_trust_root_import_cancel}
    confirm:
      - set: {adopt_at: idle}
      - issue: adopt_seed
        on_ok:
          accepted:   [{set: {adopt_at: accepted}}, {ask: roots}, {ask: bundle}]
          known_only: [{set: {adopt_at: known_only}}, {ask: roots}, {ask: bundle}]
          unread:     [{set: {adopt_at: unread}}, {ask: roots}, {ask: bundle}]
        on_refused: [{set: {adopt_at: refused}}, {ask: roots}, {ask: bundle}]
        on_fail:    [{set: {adopt_at: failed}}, {ask: roots}, {ask: bundle}]
    cancel: [{set: {adopt_at: idle}}]
```

```yaml csd:acts
acts:
  # Not a press: the screen asks both when it opens (LaunchedEffect -> TrustRootViewModel.refresh, :121-139).
  - {id: entry, present: "roots = idle", effect: [{ask: roots}, {ask: bundle}]}
  # The top bar's back arrow, drawn only on a wide window (TrustRootScreen.kt:119-128).
  - {id: back, present: "window = wide", effect: [{leave: true}]}
  # The top bar's refresh; disabled while the listing is out (:131-135), and testable with the same `enabled`.
  - {id: refresh, enabled: "roots != pending", reason: mobile.state_loading, effect: [{ask: roots}, {ask: bundle}]}
  # Un-trust, on each root whose acceptance is not reported false. One step: a way out (L6), no sheet. The three
  # facts the code puts in its sheet are this button's words (section 2.1). The code still opens a sheet (gap
  # untrust-behind-confirm; the fence below holds its tags).
  - id: untrust
    per: root
    present: "has_rows and roots.withdrawable"
    was: "btn_trust_root_untrust_$s"
    effect:
      - set: {untrust_at: idle}
      - issue: withdraw
        on_ok:      [{set: {untrust_at: done}}, {ask: roots}, {ask: bundle}]
        on_refused: [{set: {untrust_at: refused}}, {ask: roots}, {ask: bundle}]
        on_fail:    [{set: {untrust_at: failed}}, {ask: roots}, {ask: bundle}]
  # Dismiss clears both results (dismissResults, TrustRootViewModel.kt:210-217).
  - {id: untrust_dismiss, present: "untrust_at = done", effect: [{set: {untrust_at: idle, adopt_at: idle}}]}
  # Load a file: opens the platform picker, which this screen does not draw. A picked file fills `seed` as typing does
  # (one it cannot read as text empties it), and a dismissal changes nothing; a file over the limit is refused, the one
  # answer this screen draws. The picker's answers are not presses on this screen.
  - {id: seed_file, effect: []}
  - {id: pick_refused_large, effect: [{set: {too_large: true}}]}
  - {id: too_large_dismiss, present: too_large, effect: [{set: {too_large: false}}]}
  # Review: the seed is parsed here first (prepareImport, TrustRootViewModel.kt:89-99). A JSON object opens the
  # confirm; anything else says so and sends nothing. The second branch is the same press, so it has no tag.
  # Disabled while the seed is blank (the card's body says what to paste) or an adopt is out.
  - {id: import_review, enabled: "seed != blank and adopt_seed != pending", reason: mobile.trust_root_import_body,
     effect: [{set: {adopt_at: idle}}, {open: import}]}
  - {id: import_review_not_json, present: "seed != blank and adopt_seed != pending", effect: [{set: {adopt_at: not_json}}]}
```

**Reading the blocks.** The screen asks two things when it opens: the
listing, which is loopback-only, and the served seed, which is public. The
posture card, the seed card and one card per root are drawn only under a
listing, so a refusal, a failed read or a node without the routes never draws
"no roots": the listing's block is `refused` when the node said no with its
id, and when that id is `auth.loopback_only` its body is the place sentence
and nothing else; `error` when nothing readable came back; and
`not_on_this_node` for a bare 404. The seed card is drawn only when the seed
read answered, and a failed seed read draws nothing. Adopt is a parse, then the
three-fact sheet, then the send: the seed and the optional address are sent
only from the sheet's confirm, and Review is disabled while an adopt is out.
Un-trust takes one step (the pinned cell, provisional while §2.2's open
question stands; the code keeps its sheet) and is offered on every root whose
acceptance is not reported false. Each write's answer is drawn below its card, and every outcome,
the refusal and the failure included, reads the listing and the seed again,
since a write the node did not answer may or may not have landed.

**What the model leaves out** (`FSD/CSD5.md` §6 has the general list):

1. **The view model outlives the screen.** `TrustRootViewModel` is the app's
   (`CIRISApp.kt`, `viewModel { TrustRootViewModel(apiClient) }`), so the last
   adopt or un-trust result is drawn again when the screen is opened again,
   while the two text fields start blank (`remember`). The model starts each
   run with no result.
2. **Which refusal.** A refusal is drawn by its id. The listing's: the place
   sentence for `auth.loopback_only` (`trust_root_loopback_only`), else the
   generic block (`trust_root_error`); the model keeps one `refused`, and both
   tags are its body (`was:`). Either write's: the place sentence
   (`_loopback_only`), a node without the route (`_not_on_this_node`), the
   unlabelled-bundle guidance (`_bundle_unlabelled`, 0.5.220), or the generic
   block; the model keeps `refused` and `failed`, and the write's named
   sentences are held under the fence below.
3. **Order of the two reads.** The seed read is not dropped when the listing is
   asked again, so for a moment an earlier seed card can sit under a new
   listing. The model drops both at each ask.
4. **What the per-root lines say.** Tone, the drill band's words and the
   un-trust consequence ("the last root" against "others remain", conservative:
   an unknown acceptance does not count as another root) are the Kotlin's
   (`untrustConsequence`, `TrustRootTest`).

**Tags the gate does not model, and why.** The code draws today, and the card
retires, the un-trust sheet (gap `untrust-behind-confirm`). The other entries
are the failure block's named sentences for one refusal of a write or of the
listing, which the model keeps as one `refused` (item 2): the listing's
`trust_root_bundle_unlabelled` is drawn only for a 0.5.220 import's id and is
never sent by `GET /v1/trust-root`. What moves each into the gated blocks: the
sheet goes when the code takes it away (the gap closes and these ids are
deleted); the refusal sentences when a write's answer may carry its id into the
model (`FSD/CSD5.md` §6 item 11, CIRISConstitution after the cut).

```yaml csd5-draft
instances:
  # The code's destructive un-trust sheet (TrustRootScreen.kt:247-267): sheet_trust_root_untrust, its three facts,
  # its note slot (no note is passed) and its two buttons. Retired by L6; the gated act above is one step.
  - {id: untrust, primitive: ConfirmSheet}
  - {id: trust_root_untrust_fact_1}
  - {id: trust_root_untrust_fact_2}
  - {id: trust_root_untrust_fact_3}
  - {id: trust_root_untrust_note}
  - {id: untrust_confirm}
  - {id: untrust_cancel}
  # TrustRootFailureBlock's named sentences (TrustRootScreen.kt:275-319), per prefix.
  # (A tag with no primitive prefix is named here whole.)
  - {id: trust_root_bundle_unlabelled}
  - {id: trust_root_import_loopback_only}
  - {id: trust_root_import_not_on_this_node}
  - {id: trust_root_import_bundle_unlabelled}
  - {id: trust_root_untrust_loopback_only}
  - {id: trust_root_untrust_not_on_this_node}
  - {id: trust_root_untrust_bundle_unlabelled}
```

## 3. Contracts (who)

Verified against ciris-server 0.5.217, `src/trust_root_api.rs`, and
CIRISPersist `federation/trust_root.rs` at the pinned version. **To re-verify
against server 0.6 and persist v62 once the routes exist (0.6: pending,
CIRISServer, O1); §1.1 lists what changes.** Re-read at CIRISServer v0.7.5 in
§2.2 (read from source): the listing, the adopt body and answer, the loopback
refusal and the served seed all changed shape, and the client follows none of
the four yet (gaps `listing-wire-shape`, `import-wire-shape`,
`loopback-refusal-unread`, `served-bundle-frozen`). The rows below are the 0.5
shapes the code was written against.

| value | endpoint | owner | state |
|---|---|---|---|
| which roots this node accepts, and its genesis posture | `GET /v1/trust-root` | CIRISServer `src/trust_root_api.rs:415` (handler `:83`) | **live on this node's own machine, called** — `CIRISApiClient.getTrustRoots` (node URL) from `TrustRootViewModel.refresh` (`:112`). Body `{posture, banner, entrenched, roots[{root_key_id, root_kind, accepted, verdict}]}` (`:55-80`), modelled field for field by `TrustRootListingDto` / `TrustRootEntryDto`. **Remote reach** `blocked_by: CIRISServer#652` — the router is loopback-layered (`:422-424`); off the machine the screen renders `trust_root_loopback_only` |
| the verdict, leg by leg | `roots[].verdict` — persist's `TrustRootVerdict` verbatim (`:76-79`) | CIRISPersist `federation/trust_root.rs:374-420` | **read whole**: `edge_exists`, `root_self_declares`, `charter_has_recovery`, `last_drill_at`, `drill_freshness`, `halt_latched`, `valid`, `root_kind`, `charter_quorum{distinct_holders, required, roster_size}` (`signer_count` on v62, §1.1), `holders_hardware[]`, `holders_hardware_attested`, `bounded_until`, `error` → `trustRootView`, pinned by `TrustRootTest.theVerdictIsReadWhole`. The two charter legs are the T3 legs and have their own row |
| adopt a portable seed on this node | `POST /v1/trust-root/import` `{bundle, allegiance_from?}` | `src/trust_root_api.rs:416` (handler `:227`) | **On v62: statements + an anchor, Verify's refusal tokens, "held short" as a state (§1.1); wire shape 0.6: pending (CIRISServer).** On 0.5.x **live on this node's own machine, called** — `importTrustRoot`; parsed locally first (`TrustRootViewModel.prepareImport`: not a JSON object → `trust_root_import_not_json`, nothing sent), then the ConfirmSheet, then the send. Response `{installed, accepted, posture, entrenched, banner}` (`:215-226`) → `txt_trust_root_import_installed` / `_accepted`, and when installed and not accepted the named state `trust_root_import_not_yet_accepted` — "Imported, not yet accepted" with why (the node does not hold the root's genesis records yet and retries at the next start or import, or the acceptance could not be written) and the node's banner as small print; never a success. From 0.5.220 (CIRISServer#726) a DEFERRED acceptance reports `accepted: false` here. Pinned: `TrustRootTest.anImportInstalledButNotAcceptedIsNeverASuccess`. Refusals by id: `trust_root.bad_request`, `.bad_bundle` (not a `GenesisBundle` — CC 3.2 T5: *a bare record list is not a seed and MUST fail to parse*), `.bundle_refused` (does not verify; nothing changed), `.install_failed`; each has its own sentence (`trustRootRefusalKey`). **0.5.220** (persist v53, CC 3.2 T4a; `src/trust_root_api.rs`): an old bundle whose trust rows carry no job labels is refused **422 `trust_root.bundle_unlabelled`** before anything installs — on v53 it would install as no charter at all; before 0.5.220 the same bundle answered `200 installed: true, accepted: false`. Rendered as `trust_root_import_bundle_unlabelled`: the title "This seed is from before the final genesis. Nothing was installed." and, in place of the node's English, the client's guidance (`trustRootRefusalBodyKey`): what an unlabelled bundle is, and that a version 3 seed from the final genesis is what to import. The node's own words go beneath the guidance as small print: from CIRISServer#726 a labelled charter with an unlabelled GRANT is the same refusal and that detail names the row. Pinned: `TrustRootTest.anUnlabelledBundleIsANamedRefusalWithGuidanceNotTheNodesRawText`, `TrustRootTest.aLabelledCharterWithAnUnlabelledGrantIsTheSameRefusalAndItsDetailNamesTheRow`. `allegiance_from` (CIRISServer#632 / CIRISEdge#671) is offered as an optional field. **Remote reach** `blocked_by: CIRISServer#652` |
| the bundle this node runs on (on v62: the route serving the bundle of this form and its object id, with the holders' thumbprints as the default anchor, CEREMONY §1; `community` is not in bundle/2; shape 0.6: pending, CIRISServer) | `GET /v1/trust-root/bundle` → `{bundle, community, bundle_fingerprint, charter_root_key_id, served_by}` (`community` null before a v3 bundle) | CIRISServer#726 (`src/trust_root_api.rs::serve_bundle` @ `4da726e8`, PUBLIC — no loopback gate, no session; headed for 0.5.220) | **called** — `CIRISApiClient.getTrustRootBundle` from `TrustRootViewModel.refresh`, no bearer; `card_trust_root_served_bundle` shows `txt_trust_root_bundle_fingerprint` and `txt_trust_root_bundle_charter_root` for the out-of-band compare. A node without the route answers a bare 404 and the card is simply absent (never a failed listing). A node not entrenched on the bundle it carries answers `409 trust_root.bundle_not_in_force` (CIRISServer#726: a bake it did not adopt must not be advertised as its root); that is the named state `trust_root_bundle_not_in_force`, "This device isn't running on its seed yet, so it has no seed to show for comparison." — neutral tone, never an error (`ServedBundleRead.NotInForce`; `TrustRootTest.aNodeNotOnItsBundleIsANamedStateAndAnOlderNodeShowsNoCard`). Pinned: `TrustRootBundleWireTest`, `TrustRootTest.theServedBundleShowsItsFingerprintAndCharterRoot` |
| un-trust a root | `DELETE /v1/trust-root/{root_key_id}` | `src/trust_root_api.rs:417-420` (handler `:360`) | **live on this node's own machine, called** — `untrustRoot` behind the destructive ConfirmSheet (the card's rule is one step, §2.2; gap `untrust-behind-confirm`). Response `{root_key_id, withdrawn, records_retained, entrenched, banner}` (`:388-396`) → `txt_trust_root_untrust_{withdrawn,records_retained,entrenched}`; refusals `trust_root.no_root`, `.withdraw_failed` by id. From CIRISServer#726 the delete withdraws EVERY live acceptance of the root (an upgraded node held its pre-v53 edge and the labelled one; on v62 there is one acceptance edge, §1.1); "Acceptance withdrawn" is exactly true, and the copy claims nothing about the owner's acceptance. **Remote reach** `blocked_by: CIRISServer#652` |
| trust a root again | `POST /v1/trust-root/{root_key_id}/accept` | CIRISServer `src/trust_root_api.rs:225-277` at 0.7.8 | **served since 0.7.7** (CIRISServer#1079): writes the device's acceptance again. 409 `trust_root.not_in_force`, `trust_root.no_owner`, `trust_root.owner_pen_unavailable`; 404 `trust_root.not_held`. Not called (gap `untrust-way-back-not-offered`) |
| this node's own acceptance, as the wire states it | `roots[].accepted` | CIRISServer | **wrong on the wire, deliberately unread** — `list_roots` fills it from `verdict.user_accepts` (`:106-109`), a field `TrustRootVerdict` does not have; it is `false` for every root including the one the node is entrenched under. CIRISServer#681. The screen reads `verdict.edge_exists` (`TrustRootTest.acceptanceIsReadFromEdgeExistsNotTheBrokenAcceptedField`) |
| the root's kind | `roots[].root_kind` | CIRISServer / CIRISPersist | `Family` / `Key` on the wire (the enum has no `rename_all`), lowercase in the handler's doc (`:71-72`) — compared case-insensitively, shown verbatim when unknown. CIRISServer#681 |
| the lineage head and its witness quorum | `GET /v1/trust-root/lineage-head` `?since=<digest>` → the head chain since genesis, each bundle by `prev` with its Receipts (empty on 0.7.5: no charter names transparency services yet); 404 `trust_root.head_unknown`, 409 `trust_root.bundle_not_in_force` | CIRISServer 0.7.5 `src/trust_root_api.rs:371` (handler `:255`) | **served from 0.7.0, not called** (`csd:code_gaps` `lineage-head-unread`): the client reads no head before attaching, and the cosignatures over a head are still not served, so this still `row_trust_root_head_<root>`: CC 3.2 T4a / T6 make holding a witnessed, fresh head a MUST *before attaching*, and the acceptance edge MUST carry `attached_head_digest`; `import_root` writes the edge with neither. `blocked_by: CIRISServer#693` (the lineage-head cosign route, rc6) |
| a seed's fingerprint before it is installed | **missing** — `import_root` installs and accepts in one call; `ImportResponse` carries no `root_key_id` or `fingerprint` | CIRISServer | **blocks** the T5 out-of-band step here; the sheet's `trust_root_import_note` states the limit. `blocked_by: CIRISServer#404` (the comment on that issue is this ask) |
| who may call these | `require_loopback` and nothing else (`:422-424`) | CIRISServer | **weaker than `/v1/self/identity`** for "the most consequential local act there is" (the module's own words, `:26-29`): no owner session, no Origin check. CIRISServer#404's fix. The client already sends the owner bearer (`token`), so an owner gate lands without a client change |

**The loopback refusal is typed as a place, not a verdict.** `require_loopback`
answered a bare 403 with a text body and no `reason_id` on 0.5 (`src/auth/loopback.rs`; v0.7.5 sends `auth.loopback_only`, §2.2);
`trustRootFailure` maps a 403 with no id — or `trust_root.loopback_required`, the
id CIRISServer#652 asks for — to `TrustRootFailure.LoopbackOnly`, every other
refusal to `Refused(reasonId, detail)`, and a 404 with no id to
`NotOnThisNode`. Pinned by `TrustRootTest.theLoopbackRefusalIsItsOwnFailure`.

**What CC 3.2 says this screen still cannot do.** T4a: *"A consumer that
attaches a root … MUST hold that root's current lineage head together with a
witness quorum of cosignatures over it"* — a node serves the head since 0.7.0 and
no cosignatures over it, and this client reads neither, so adopting here is
attaching on the bundle's self-verification alone, which T5 scopes to
*tamper-evident, never authentic*. Without CIRISServer#693 and #404, the
confirm's note is the whole of the mitigation, and this CSD says so rather than
moving the field to `proposed:` where it would read as a client gap.

## 4. Flow (how)

Real tags only. The runner cannot walk the hop (flow-only, CSD-069 §2.3's
open ask); the entry is asserted by CSD-067 §4 (`btn_accord_open_trust_root`)
and the draft flow states the precondition rather than encoding it.

On the node's own machine, against an entrenched node (a 0.5 node: on v0.7.5
the root's tags are not keyed `humanity_accord`, since the code reads a blank
id, and its lines say "This device did not say"; gap `listing-wire-shape`):

```yaml
expect:
  visible: [screen_trust_root, card_trust_posture, txt_trust_posture_state,
            card_trust_root_humanity_accord, row_trust_root_accepted_humanity_accord,
            row_trust_root_charter_humanity_accord,
            card_trust_root_import, input_trust_root_seed, btn_trust_root_import_review]
  absent:  [trust_root_loopback_only, trust_root_error, trust_root_not_on_this_node]
```

From any other device the same step renders the refusal, never an empty list
(CIRISServer#652):

```yaml
expect:
  visible: [trust_root_loopback_only]
  absent:  [card_trust_posture, trust_root_empty]
```

Type `not json` into `input_trust_root_seed` and press
`btn_trust_root_import_review` — refused locally, nothing sent, no confirm:

```yaml
expect:
  visible: [trust_root_import_not_json]
  absent:  [sheet_trust_root_import]
```

Paste a seed-shaped object whose charter names `mesh-test`, review, and cancel:

```yaml
expect:
  visible: [sheet_trust_root_import, trust_root_import_fact_1,
            trust_root_import_fact_2, trust_root_import_fact_3, trust_root_import_note]
  text:
    trust_root_import_fact_2: "mesh-test"
```

Press `btn_trust_root_untrust_humanity_accord` on a node whose only accepted
root is the accord, then cancel. This step drives the sheet the code draws
today and the card retires (gap `untrust-behind-confirm`): once Un-trust is one
step, pressing it withdraws, and the step must move to a scratch node whose
plane may go down. On v0.7.5 the root's tags are also not keyed
`humanity_accord`: the code reads a blank id (gap `listing-wire-shape`).

```yaml
expect:
  visible: [sheet_trust_root_untrust, trust_root_untrust_fact_1,
            trust_root_untrust_fact_2, trust_root_untrust_fact_3]
  text:
    trust_root_untrust_fact_1: "humanity-accord"
    trust_root_untrust_fact_2: "trace:*"
```

*Cannot yet assert on a runner:* the import and un-trust confirms end to end.
Adopting needs a signed seed, and un-trusting the only root takes the node's
`trace:*` plane down; both are pinned by `TrustRootTest` and the draft flow walks
the confirms against a scratch node and cancels them.

## 5. QA plan

**Platforms.** Desktop in practice — every route is loopback-only, and the
client is co-located with its node only there. The screen composes on all five
and renders the loopback refusal on the other four, which is the assertion.

**Acceptance — functional**
1. "Could not read", "not on this machine", "no such route" and "no roots" are
   four renderings.
2. Acceptance is read from the verdict's edge, not the wire's `accepted`.
3. Adopt opens a three-fact confirm and sends nothing until it is confirmed;
   un-trust takes one step (L6), with its three facts beside the button.
4. Installed and accepted are reported apart.

**Not tested here.**
* **The confirms' effects.** A real import needs a signed bundle; a real
  un-trust of the only root drops the node's `trace:*` plane. Both are pinned
  at the model (`TrustRootTest`) and not exercised on a runner.
* **The verdict.** Whether `valid` is right is persist's question; the screen
  draws what it says.
* **Acceptance 3's fingerprint leg** — there is no fingerprint to compare
  (§3, CIRISServer#404), and no witnessed head (CIRISServer#693).
