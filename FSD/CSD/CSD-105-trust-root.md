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
- id: untrust-behind-confirm
  card: 'withdrawing this device''s acceptance takes one step: the row is trust:{job}:{version} withdraw, whose pinned confirm cell is false (a way out, L6)'
  code: 'Un-trust opens a destructive ConfirmSheet (sheet_trust_root_untrust) and sends only from its confirm'
  issue: 'CIRISClient#721'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TrustRootScreen.kt
  open_while: 'untrustStage as\? UntrustStage\.Confirming'
  # Do not close this by taking the sheet away while the open question of section 2.2 stands: a server before 0.7.7
  # takes no un-trust back, and the sheet is the only thing between the press and every root-gate failing closed.
  blocked_on: 'section 2.2 "Open": CIRISConstitution (the cell); CIRISServer answered with its accept route in 0.7.7'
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
since withdrawing is a way out, and trust it again in one step (§2.2).**
Serves **Core Identity** and **Integrity**. Since CIRISServer 0.6 the node
offers less than this: its import roots no lineage this device does not
already hold (§2.2), and the page says so.

CC 3.2 makes both levers a MUST, not a feature: *"A conformant consumer MUST be
able to re-root: untrust the canonical group, pin a different … community
instead or in addition, or run with none"* (`part_3_the_namespace.md:637`), and
T3 makes un-trust *one row* — *"remove the acceptance edge and every downstream
gate … fails closed emergently"* (`:714`). `DELETE /v1/trust-root/{id}` is that
row; `POST /v1/trust-root/import` is the "instead or in addition". A client that
runs the genesis ceremony and cannot adopt or revoke a root has built the
walled garden CC 3.2 names as the failure.

**Two facts the screen refuses to blur.** Installing a seed's records makes a
root KNOWN; writing this node's `trust:accepts` edge makes it TRUSTED. A 0.5
server reports the two acts of its import apart (`src/trust_root_api.rs:281-291`)
and so does the screen; since 0.6 an import does the first only, and the second
is an act of its own ("Trust again", §2.2). And the loopback refusal is a fact about *where this device is*,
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
  "Kept, and nothing has changed yet" is named and neutral
  (`txt_trust_root_import_waiting`).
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
  2 of the adopt confirm is the bundle's `family_key_id`, read from the holders'
  voices in the seed (`seedStatements`, `SeedStatements.kt`; Verify
  `genesis.rs:1-20`). Its holders, seats and object id are the node's to show
  before the import (CIRISServer#404).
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
* **Routes.** `trust-root`, `/import` and `DELETE /{id}` are kept and
  re-implemented, `/lineage-head`, `/statements` and `/{id}/accept` are new, and
  `/bundle` is a frozen body for old Verify releases; what 0.7.8 serves is read
  from source in §2.2. What `GET /v1/trust-root` lists first is **OPEN —
  CIRISServer (O6)**.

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
    renders: "the posture card — ENTRENCHED is the one green arm; PRE_GENESIS names the missing leg, except (0.5.x only; v62 has no bake and no `bake_not_adopted`, §1.1) when persist v53 says the leg's newer bake was not adopted (`reason.kind: bake_not_adopted`): with `held_root_in_force` it reads 'Newer root not adopted: the previous root stays in force ({leg} leg)', never 'not rooted', and the node's banner (persist's ROOT NOT ADOPTED) rides beneath as given; DIVERGENT is danger; a listing without a posture (since 0.6) is read from its own members, `entrenched` as ENTRENCHED, fewer `valid` than `held` as DIVERGENT, none of them as PRE_GENESIS, and since it names no leg the sentence names none; UNREADABLE is the error treatment; a token this app has not heard of is shown verbatim and never green"
    tag: txt_trust_posture_state
  - ceg: x_private:node_accepts_root
    use: display-only
    type: bool
    example: true
    renders: "'Trusted by this device: Yes: this device's acceptance reaches it' from `owner_accepts` (since 0.6; null is 'This device did not say'), and on a 0.5 node from verdict.edge_exists, never from the wire's `accepted` (CIRISServer#681)"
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
  - ceg: x_private:trusted_again
    use: display-only
    type: string
    example: "This device trusts humanity-accord again."
    renders: "what 'Trust again' did: the owner's acceptance of the root was signed, or there was nothing to sign because the device already trusts it"
    tag: txt_trust_root_accept_result
  - ceg: x_private:genesis_object_id
    use: display-only
    type: string
    example: "9f3a0c1d2e4b5a67"
    renders: "'Fingerprint': the object id of the genesis this device runs on (`genesis` of the lineage; a server before 0.7, its bundle's fingerprint), what a person compares out of band; beside it the root (`family_key_id`) and the newest seed of the lineage"
    tag: txt_trust_root_bundle_fingerprint
  - ceg: x_private:import_placed
    use: display-only
    type: string
    example: "Adopted. Versions of this root now held from the seed: 1."
    renders: "since 0.6, what the import placed; 'Kept, and nothing has changed yet' (txt_trust_root_import_waiting) when too few of the root's holders have signed the seed so far, which is a state and never a failure"
    tag: txt_trust_root_import_placed
  - ceg: x_private:import_installed
    use: display-only
    type: bool
    example: true
    renders: "0.5 only: 'Installed — yes': the seed's records were written (the root is KNOWN)"
    tag: txt_trust_root_import_installed
  - ceg: x_private:import_accepted
    use: display-only
    type: bool
    example: true
    renders: "0.5 only: 'Accepted — yes': this node's trust:accepts edge was written (the root is TRUSTED); installed-but-not-accepted is its own sentence"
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
    renders: "the witness quorum over the root's current lineage head — what CC 3.2 T4a says a consumer MUST hold before attaching. The head itself is served since 0.7.0 and stands in the seed card (txt_trust_root_bundle_head); no node serves cosignatures over it"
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
empty:     {tag: trust_root_empty, renders: "'This device reports no roots at all.' — since 0.6 the answer of a node with no genesis in force (roots_in_force, src/mesh_genesis.rs:189-208); a 0.5 node always listed the accord"}
loading:   {tag: trust_root_loading, renders: "the StateBlock spinner while GET /v1/trust-root is in flight; nothing below it prints its empty sentence"}
error:     {tag: trust_root_error, renders: "'Could not read this device's trust root.' with what came back beneath; a refusal under the same tag says its own sentence instead (trustRootRefusalKey) — and NOT trust_root_loopback_only, which is its own block: a fact about where this device is"}
```

**Four blocks that are not the same block.** `trust_root_loading`,
`trust_root_empty`, `trust_root_error` and `trust_root_loopback_only` are four
tags on four renderings (`TrustRootFailureBlock`), plus `trust_root_not_on_this_node`
for a node that predates the routes (404, no `reason_id`). The flow's second
leg asserts the loopback block *and the absence of* `card_trust_posture` and
`trust_root_empty`, because a phone rendering "no roots" for a node that trusts
the accord is the precise lie CIRISServer#652 exists to prevent.

**While the app is connected to another device** this page draws one sentence and a button back to this device in place of
its content (CSD-084 section 2.0): it is about the device in the person's hand.

### 2.1 The two confirms, three facts each

* **Adopt** (`sheet_trust_root_import`): *which node* — this node, by URL;
  *what changes* — the root the holders' voices in the seed name, that its
  records are added, and that no root becomes trusted by it, since the device
  takes a seed only of a root it already runs on (§2.2); a seed whose root the
  app can't read says that instead of a name; *who signs* — the root's holders,
  who already did: this device signs nothing. For a 0.5 node, whose import does
  accept the root, the seed is the old bundle, the root is the one its
  `genesis-charter` attestation names (`mesh_genesis::charter_root_key_id`), and
  facts 2 and 3 say that the device will trust it and writes its own
  `trust:accepts` edge. The app holds no keys. Plus a `note`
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
  three facts move beside the button; the code still draws the sheet (gap
  `untrust-behind-confirm`). Neither promises a way back, which a server before
  0.7.7 does not have; on a 0.5 node the third fact says that adopting the seed
  again restores trust, which is true there. The way back itself, "Trust again",
  stands on the root's card once the device says it holds the root and doesn't
  trust it.

### 2.2 The screen as a function of its inputs (CSD/5)

The three blocks below are this screen as a function of two reads (the listing
and the served seed), of what the person has typed, picked and pressed, and of
the two writes. `packaging/check_csd5.py` walks every state they allow and checks
the laws in each (`FSD/CSD5.md`); the same model is `formal/csd5/CSD105.tla`. The
card has no surface id, so the flow id `trust_root` stands in for it in every tag.

**The model follows the card; the code gaps name what the code does today.**
Every `where:` and every outcome below is **read from source** at CIRISServer
0.7.8 (`src/trust_root_api.rs`, `src/mesh_genesis.rs`, `src/auth/loopback.rs`,
`src/auth/refusal.rs`); nothing here was observed on a node. What changed since
the 0.5 node, and what the screen does with it (`TrustRootTest`,
`SeedStatementsTest`, `TrustRootScreenTest`):

* **The listing changed shape** (`trust_root_api.rs:63-102`):
  `{owner, roots[{root, bundle, owner_accepts}], entrenched, banner, held, valid,
  has_head, forks, other_roots, statements}`, with no `posture` and no verdict.
  A root is named by `root`, its acceptance is `owner_accepts`, and the posture
  is read from `entrenched`, `held` and `valid`. The model keeps the per-root
  lines the code draws (the acceptance, and the 0.5 verdict's lines); this node
  answers only the acceptance, so there the verdict lines say "This device did
  not say", the end of a verdict included: "Nothing in it expires on time alone"
  would be a promise nobody made. Which of them the card keeps is open with the
  route shapes (CIRISServer, O1; §1.1).
* **The loopback refusal has an id now**, `403 auth.loopback_only`
  (`auth/loopback.rs`, `require_loopback`); it is drawn as the place fact, as a
  403 without an id is.
* **Adopt sends the seed's statements**, `{statements}` or `{statements_base64}`
  as they stand in the seed (`trustRootImportBody`), since the door refuses
  anything else `400 trust_root.malformed_body` (`:114-152`). A JSON object that
  lists none is refused here, with nothing sent; only for a 0.5 node is the old
  bundle sent, `{bundle, allegiance_from?}`. The door reads no `allegiance_from`
  and ignores `confirm_later_bundle` (`:117-132`), so the optional address field
  the card keeps has no effect on it.
* **The import roots nothing new.** The route hands persist's door no
  anchor (`put_genesis_bundle(&stmts, None)`, `:153`), and "a first bundle of
  another lineage is still refused by the door, which this route offers no
  anchor" (`:123-128`): `409 trust_root.import_refused`. What it can place is a
  bundle of a lineage this device already holds, a later one or the one in force
  again. So CC 3.2's "pin a different community
  instead or in addition" is not offered by this node from this screen; that is
  CIRISServer's to answer (§1.1, O1), and the page's intro and the adopt confirm
  say what the import does instead.
* **`GET /v1/trust-root/bundle` is the frozen v4 registry body** (`serve_v4_body`),
  byte for byte the same on every node, so it says nothing of this one. The
  object id to compare is `genesis` on `GET /v1/trust-root/lineage-head`
  (`lineage_head_body`), and that is what the seed card shows, with the lineage's
  `family_key_id` and its head; `head: null` is two later bundles against each
  other. The old route is asked only where the new one answers a bare 404. The
  statements themselves are `GET /v1/trust-root/statements`, which this screen
  does not read.

**Adopting has no way back; un-trusting is a way out.** Since 0.6 an import
places the holders' signed genesis statements through persist's door
(`Engine::put_genesis_bundle`, `:153`) and signs no row of this device's; no
route removes a placed statement, and an un-trust keeps the records
(`records_retained: true`). So `adopt_seed` is a write with no row and
no way back, which registry draft 7 confirms (`way_back: none`, `confirm: true`,
`FSD/CSD5.md` §5.1): it is sent only from the sheet's confirm. It writes no
acceptance and, since it roots no lineage this device does not hold, leads to
none: an acceptance is one per lineage (`mesh_genesis.rs:125-130`), and the
owner's is written at `self` by the node (`accept_root(... SelfScope)`), never
by this route. Un-trust withdraws every live `trust:accepts:v1` edge a key on
this device signed (`withdraw_trust_acceptance`, `mesh_genesis.rs:507-603`):
the row is `trust:{job}:{version}` `withdraw`, whose pinned cell is
`confirm: false` (CC `manifests/transitions.json`; the table's way back is an
`authorize` by the same signer), so it takes one step. That `authorize` is "Trust
again" (`accept_root`, 0.7.7): the same row, signed by the owner's key for this
request, placed at `self` and withdrawn as before, so it widens nothing, has a
way back, and takes one step too; what it does stands beside the button. It is
offered on a root the device holds and says it doesn't trust, and a server
without the route answers a bare 404, said as "This device can't take an
un-trust back yet".

**Open: the model and the node disagree on un-trust's way back.** Who decides:
CIRISConstitution (the `undo` and `confirm` cells of `trust:{job}:{version}`
`withdraw`) and CIRISServer (whether a re-accept is offered); Eric rules if
they differ. The pinned table says a withdrawn acceptance is undone by a new
`authorize` at `self` by the same signer (`undo: {via: authorize}`), so the
withdraw is a way out and its cell is `confirm: false`. A node from 0.6 to
0.7.6 offers no such `authorize`: an import writes no acceptance and no other
route this screen reaches writes one, so there un-trusting cannot be taken back.
Since 0.7.7 the server's half is answered: `POST /v1/trust-root/{root_key_id}/accept`
writes the device's acceptance again (CIRISServer#1079; 409 `trust_root.not_in_force`,
`trust_root.no_owner` or `trust_root.owner_pen_unavailable`, 404 `trust_root.not_held`),
and the screen offers it. What is left is that the owner's key may not open on
this device, and then the way back is on another one. Per
AGENTS.md the card
does not pick a side: it carries the pinned cell, `confirm: false`, marked
**provisional**, records the disagreement here, and the CIRISConstitution owner
is to be told (it is the cell's to move). Until it is settled the code's confirm
sheet stays (gap `untrust-behind-confirm` is `blocked_on` this question, so it is
not closed by taking the sheet away), and it promises no way back. Recorded
2026-12-21; the way back is on the screen since 2026-12-24.

```yaml csd:inputs
context: [window]
local:
  # The two text fields of the adopt card. A seed loaded from a file fills `seed` exactly as typing does.
  seed:       {type: text}
  allegiance: {type: text}
  # A pick the platform's file picker refused as too large (FilePickerDialog, TrustRootScreen.kt:210-223). Whether the
  # picker is open is not an input: this screen draws nothing for it, and its answers are the acts below (as CSD-010).
  too_large: {type: bool}
  # What the adopt card says under its buttons (ImportStage, TrustRootViewModel.kt): a text that is no seed (not a JSON
  # object, or one that lists no signed statements; nothing sent), or the answer of the last adopt. placed / waiting are
  # the two kinds of a 2xx since 0.6; accepted / known_only / unread those of a 0.5 node.
  adopt_at:   {type: enum, values: [idle, not_json, placed, waiting, accepted, known_only, unread, refused, failed], keyed_on: reason_id}
  # What the last un-trust said, and the last "Trust again" (UntrustStage, AcceptStage, TrustRootViewModel.kt).
  untrust_at: {type: enum, values: [idle, done, refused, failed], keyed_on: reason_id}
  accept_at:  {type: enum, values: [idle, done, refused, failed], keyed_on: reason_id}
reads:
  # GET /v1/trust-root (CIRISServer 0.7.8 src/trust_root_api.rs, list_roots :63-102), loopback-gated and nothing
  # else (router; no session is read). Asked at the node URL the app runs beside (CIRISApp.kt, Screen.TrustRoot).
  #   listed:   200 {owner, roots[{root, bundle, owner_accepts}], entrenched, banner, held, valid, has_head, forks,
  #             other_roots, statements} (:86-99). On a 0.5 node (CIRISServer#400 to 0.5.x) the 0.5 shape
  #             {posture, banner, entrenched, roots[{root_key_id, root_kind, accepted, verdict}]} (this card's section 3).
  #   refused:  403 {error, reason_id: auth.loopback_only} from any caller not on this device (src/auth/loopback.rs:44-57
  #             require_loopback; src/auth/refusal.rs:67-71), whose sentence is a fact about place, not about roots;
  #             or 503 {error, reason_id: trust_root.genesis_unreadable, detail} when the genesis cannot be read (:100).
  #   not_here: a bare 404 from a node older than the routes (before CIRISServer#400); every node since serves it.
  # Anything else (a timeout, a body that does not decode, a no without an id) is `failed`.
  roots:
    via: {verb: GET, path: /v1/trust-root}
    of: []
    carries:
      answer: {type: enum, values: [listed, refused, not_here], keyed_on: reason_id, served_by: node}
      # The listing names at least one root (since 0.6 one per lineage in force, roots_in_force, mesh_genesis.rs:189-208).
      rows: {type: bool, facet: data}
      # 0.5 only: persist's posture said `unreadable`. Since 0.6 no posture is sent, so this is never set there.
      unreadable: {type: bool, facet: data}
      # The node sent an operator banner (posture.banner(), :91; null once entrenched).
      banner: {type: bool, facet: data}
      # The root's acceptance is not reported false (owner_accepts is true, false or null, :76-79), so
      # Un-trust is offered: an unknown acceptance is still withdrawable (the node answers `withdrawn: false`).
      withdrawable: {type: bool, facet: data}
      # A listing of today's form reports the root's acceptance false, so "Trust again" is offered. A 0.5 node has no
      # such route, and an acceptance it did not say is no reason to sign one.
      acceptable: {type: bool, facet: data}
      # 0.5 only, per root: the verdict carried an `error`; its lines then say so instead of valid/charter/halt/bounded.
      eval_error: {type: bool, facet: data}
      # 0.5 only, per root: the verdict carried a signer count, a drill band, held keys' hardware.
      quorum:  {type: bool, facet: data}
      drill:   {type: bool, facet: data}
      holders: {type: bool, facet: data}
    where:
      - "roots.answer = listed or not (roots.rows or roots.unreadable or roots.banner)"
      - "roots.rows or not (roots.withdrawable or roots.acceptable or roots.eval_error or roots.quorum or roots.drill or roots.holders)"
      # `owner_accepts: false` is of today's form, which carries no verdict and no posture.
      - "not (roots.acceptable and (roots.unreadable or roots.eval_error or roots.quorum or roots.drill or roots.holders))"
  # GET /v1/trust-root/lineage-head, public (no loopback gate, no session; serve_lineage_head, public_router).
  #   shown:        200 {genesis, head, heads[{object_id, version, prev, family_key_id, ...}], served_by}
  #                 (lineage_head_body). `head` is null when two later bundles stand against each other.
  #   not_in_force: 409 {reason_id: trust_root.bundle_not_in_force}: the node holds no genesis in force (:341).
  #   not_here:     a bare 404: a node before 0.7 has no such route. GET /v1/trust-root/bundle is then asked, which such
  #                 a node answers with its own seed {bundle, community, bundle_fingerprint, charter_root_key_id,
  #                 served_by}, or 409 as above (CIRISServer#726), or a bare 404 before 0.5.220; the card is then
  #                 simply not drawn. A node since 0.7 is never asked there: its answer is the registry's, not its own.
  # A failure draws nothing either (servedBundleRead): the card is absent, never an error over the listing.
  bundle:
    via: {verb: GET, path: /v1/trust-root/lineage-head}
    of: []
    carries:
      answer: {type: enum, values: [shown, not_in_force, not_here], keyed_on: reason_id, served_by: node}
      # The answer says how the lineage goes on: its newest bundle, or that there is none. A server before 0.7 doesn't.
      head: {type: bool, facet: data}
    where:
      - "bundle.answer = shown or not bundle.head"
writes:
  # POST /v1/trust-root/import (import_root :114-165), loopback-gated. Places the holders' signed genesis
  # statements; this device signs nothing (no row), and nothing removes a placed statement (no way back).
  #   2xx: {placed, entrenched, banner} (:156-160): `placed` counts the offered bundles that read as valid, one already
  #        held included; at least one, `placed`; none, `waiting` (the voices are kept, too few to count yet). The 0.5
  #        node answered {installed, accepted, ...}: both, `accepted`;
  #        installed and not accepted, `known_only` (TrustRootTest.anImportInstalledButNotAcceptedIsNeverASuccess);
  #        anything else, `unread` (a line the answer said nothing about says "This device did not say").
  #   refused: 400 trust_root.malformed_body (:135, :141, :147, :151), 409 trust_root.import_refused (:163),
  #        403 auth.loopback_only, and on 0.5.220 422 trust_root.bundle_unlabelled. Each carries reason_id.
  adopt_seed:
    via: {verb: POST, path: /v1/trust-root/import}
    sends: [seed, allegiance]
    row: null
    way_back: none
    confirm: true
    in_flight: true
    answers: [placed, waiting, accepted, known_only, unread]
    observed_by: roots
  # DELETE /v1/trust-root/{root_key_id} (delete_root :177-212), loopback-gated. Withdraws each live
  # trust:accepts:v1 edge a key on this device signed (owner, node, engine; mesh_genesis.rs:507-603), placed at self
  # like the acceptance it retires (mesh_genesis.rs:131, SelfScope).
  #   200: {root_key_id, withdrawn, records_retained: true, entrenched, banner} (:193-202); `withdrawn: false` is
  #        "nothing to withdraw", a success.
  #   refused: 422 trust_root.withdraw_failed (:205-210; also when the owner's acceptance is live and the owner's pen
  #        is not on this device, mesh_genesis.rs:579-588), 400 trust_root.no_root (:179-185), 403 auth.loopback_only.
  # confirm: false is the pinned cell (trust:{job}:{version} withdraw) and PROVISIONAL: a server before 0.7.7 has no
  # way back (section 2.2, "Open").
  withdraw:
    via: {verb: DELETE, path: "/v1/trust-root/{root_key_id}"}
    sends: []
    row: {family: "trust:{job}:{version}", verb: withdraw, scope: self}
    entered_at: self
    confirm: false
    in_flight: true
    observed_by: roots.withdrawable
  # POST /v1/trust-root/{root_key_id}/accept (accept_root :225-277, since 0.7.7), loopback-gated. The owner's key signs
  # one trust:accepts:v1 edge naming the root's bundle in force, placed at self; the way back from `withdraw`.
  #   200: {root_key_id, accepted, entrenched, banner}; `accepted: false` is "nothing to sign", a success.
  #   refused: 404 trust_root.not_held, 409 trust_root.not_in_force, trust_root.no_owner,
  #        trust_root.owner_pen_unavailable, 422 trust_root.accept_failed, 403 auth.loopback_only. Each carries reason_id.
  #   A server before 0.7.7 answers a bare 404: `failed`, with a sentence of its own (nothing changed).
  accept:
    via: {verb: POST, path: "/v1/trust-root/{root_key_id}/accept"}
    sends: []
    row: {family: "trust:{job}:{version}", verb: authorize, scope: self}
    entered_at: self
    confirm: false
    in_flight: true
    observed_by: roots.withdrawable
defs:
  listed:   "roots = ok and roots.answer = listed"
  has_rows: "roots = ok and roots.answer = listed and roots.rows"
  readable: "roots = ok and roots.answer = listed and not roots.unreadable"
  seed_card: "roots = ok and roots.answer = listed and bundle = ok"
  # One change at a time: while one is out, whatever starts another is off and says so.
  free: "adopt_seed != pending and withdraw != pending and accept != pending"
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
  # (what the model leaves out, item 1).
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
  # The posture card: what the device says of its own genesis; since 0.6 read from the listing's own members.
  - {id: posture, primitive: CardShell, of: roots, present: readable, was: card_trust_posture}
  - {id: posture_state, primitive: FieldRow, of: roots, present: readable, was: txt_trust_posture_state}
  - {id: posture_banner, primitive: FieldRow, of: roots, present: "readable and roots.banner", was: txt_trust_posture_banner}
  - {id: posture_unreadable, primitive: FieldRow, of: roots, present: "listed and roots.unreadable", was: trust_root_posture_unreadable}
  # The seed this device runs on, for the out-of-band compare; drawn only under a listing.
  - {id: served_bundle, primitive: CardShell, of: bundle, present: "seed_card and bundle.answer = shown"}
  - {id: bundle_fingerprint, primitive: FieldRow, of: bundle, present: "seed_card and bundle.answer = shown"}
  - {id: bundle_charter_root, primitive: FieldRow, of: bundle, present: "seed_card and bundle.answer = shown"}
  - {id: bundle_head, primitive: FieldRow, of: bundle, present: "seed_card and bundle.answer = shown and bundle.head"}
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
  # The last "Trust again": in flight, its answer, or the node's no.
  - {id: accept_sending, primitive: FieldRow, of: accept, present: "accept = pending"}
  - {id: accept_result, primitive: FieldRow, present: "accept_at = done"}
  - {id: accept_error, primitive: FieldRow, present: "accept_at in [refused, failed]"}
  # Adopt a seed.
  - {id: adopt, primitive: CardShell, was: card_trust_root_import}
  - {id: seed, primitive: Field, var: seed}
  - {id: allegiance_from, primitive: Field, var: allegiance}
  - {id: pick_too_large, primitive: FieldRow, present: too_large, was: trust_root_pick_too_large}
  - {id: import_not_json, primitive: FieldRow, present: "adopt_at = not_json", was: trust_root_import_not_json}
  - {id: import_sending, primitive: FieldRow, of: adopt_seed, present: "adopt_seed = pending", was: trust_root_import_sending}
  - {id: import_placed, primitive: FieldRow, present: "adopt_at = placed"}
  - {id: import_waiting, primitive: FieldRow, present: "adopt_at = waiting"}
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
          placed:     [{set: {adopt_at: placed}}, {ask: roots}, {ask: bundle}]
          waiting:    [{set: {adopt_at: waiting}}, {ask: roots}, {ask: bundle}]
          accepted:   [{set: {adopt_at: accepted}}, {ask: roots}, {ask: bundle}]
          known_only: [{set: {adopt_at: known_only}}, {ask: roots}, {ask: bundle}]
          unread:     [{set: {adopt_at: unread}}, {ask: roots}, {ask: bundle}]
        on_refused: [{set: {adopt_at: refused}}, {ask: roots}, {ask: bundle}]
        on_fail:    [{set: {adopt_at: failed}}, {ask: roots}, {ask: bundle}]
    cancel: [{set: {adopt_at: idle}}]
```

```yaml csd:acts
acts:
  # Not a press: the screen asks both when it opens (LaunchedEffect -> TrustRootViewModel.enter), with nothing of an
  # earlier visit left on it; only a change still on its way keeps its line.
  - {id: entry, present: "roots = idle", effect: [{ask: roots}, {ask: bundle}]}
  # The top bar's back arrow, drawn only on a wide window.
  - {id: back, present: "window = wide", effect: [{leave: true}]}
  # The top bar's refresh; disabled while the listing is out, and testable with the same `enabled`.
  - {id: refresh, enabled: "roots != pending", reason: mobile.state_loading, slots: [reason], effect: [{ask: roots}, {ask: bundle}]}
  # Un-trust, on each root whose acceptance is not reported false. One step: a way out (L6), no sheet. The three
  # facts the code puts in its sheet are this button's words (section 2.1). The code still opens a sheet (gap
  # untrust-behind-confirm; the fence below holds its tags).
  - id: untrust
    per: root
    present: "has_rows and roots.withdrawable"
    enabled: free
    reason: mobile.change_being_sent
    slots: [reason]
    was: {root: "btn_trust_root_untrust_$s", reason: "btn_trust_root_untrust_${s}__reason"}
    # What the last "Trust again" said goes with the press, as that one lets go of the last un-trust.
    effect:
      - set: {untrust_at: idle, accept_at: idle}
      - drop: [accept]
      - issue: withdraw
        on_ok:      [{set: {untrust_at: done}}, {ask: roots}, {ask: bundle}]
        on_refused: [{set: {untrust_at: refused}}, {ask: roots}, {ask: bundle}]
        on_fail:    [{set: {untrust_at: failed}}, {ask: roots}, {ask: bundle}]
  # Trust again, on each root the device holds and says it doesn't trust; what it does stands beside it.
  - id: accept
    per: root
    present: "has_rows and roots.acceptable"
    enabled: free
    reason: mobile.change_being_sent
    slots: [reason]
    was: {root: "btn_trust_root_accept.$s", reason: "btn_trust_root_accept.${s}__reason"}
    effect:
      - set: {accept_at: idle, untrust_at: idle}
      - drop: [withdraw]
      - issue: accept
        on_ok:      [{set: {accept_at: done}}, {ask: roots}, {ask: bundle}]
        on_refused: [{set: {accept_at: refused}}, {ask: roots}, {ask: bundle}]
        on_fail:    [{set: {accept_at: failed}}, {ask: roots}, {ask: bundle}]
  # Dismiss clears both results (dismissResults, TrustRootViewModel.kt).
  - {id: untrust_dismiss, present: "untrust_at = done", effect: [{set: {untrust_at: idle, adopt_at: idle}}, {drop: [withdraw]}]}
  # Load a file: opens the platform picker, which this screen does not draw. A picked file fills `seed` as typing does
  # (one it cannot read as text empties it), and a dismissal changes nothing; a file over the limit is refused, the one
  # answer this screen draws. The picker's answers are not presses on this screen.
  - {id: seed_file, effect: []}
  - {id: pick_refused_large, effect: [{set: {too_large: true}}]}
  - {id: too_large_dismiss, present: too_large, effect: [{set: {too_large: false}}]}
  # Review: the seed is parsed here first (prepareImport, TrustRootViewModel.kt). A JSON object that lists signed
  # statements opens the confirm (for a 0.5 node, any JSON object); anything else says which of the two it is not and
  # sends nothing. The second branch is the same press, so it has no tag. Either way the last adopt's answer goes.
  # Disabled while the seed is blank (the card's body says what to paste) or a change is out, which it says beneath.
  - {id: import_review, enabled: "seed != blank and free", reason: mobile.change_being_sent, slots: [reason],
     effect: [{set: {adopt_at: idle}}, {drop: [adopt_seed]}, {open: import}]}
  - {id: import_review_not_json, present: "seed != blank and free", effect: [{set: {adopt_at: not_json}}, {drop: [adopt_seed]}]}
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
only from the sheet's confirm. One change goes at a time: while one is out,
Review, Un-trust and Trust again are off and say so.
Un-trust takes one step (the pinned cell, provisional while §2.2's open
question stands; the code keeps its sheet) and is offered on every root whose
acceptance is not reported false; Trust again takes one step and is offered on
every root whose acceptance is. Each write's answer is drawn below its card, and every outcome,
the refusal and the failure included, reads the listing and the seed again,
since a write the node did not answer may or may not have landed.

**What the model leaves out** (`FSD/CSD5.md` §6 has the general list):

1. **Which refusal.** A refusal is drawn by its id, with the sentence of that
   id alone; an id the app has no sentence for is drawn with the node's own
   words. The listing's: the place
   sentence for `auth.loopback_only` (`trust_root_loopback_only`), else the
   generic block (`trust_root_error`); the model keeps one `refused`, and both
   tags are its body (`was:`). Adopt's and Un-trust's: the place sentence
   (`_loopback_only`), a node without the route (`_not_on_this_node`), the
   unlabelled-bundle guidance (`_bundle_unlabelled`, 0.5.220), or the generic
   block; Trust again draws each of them under its one error tag. The model keeps
   `refused` and `failed`, and the write's named
   sentences are held under the fence below. A write that `failed` says that it
   may or may not have happened, never that something could not be read.
2. **What the per-root lines say.** Tone, the drill band's words and the
   un-trust consequence ("the last root" against "others remain", conservative:
   an unknown acceptance does not count as another root) are the Kotlin's
   (`untrustConsequence`, `TrustRootTest`).

**Tags the gate does not model, and why.** The code draws today, and the card
retires, the un-trust sheet (gap `untrust-behind-confirm`). The other entries
are the failure block's named sentences for one refusal of a write or of the
listing, which the model keeps as one `refused` (item 1): the listing's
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
CIRISPersist `federation/trust_root.rs` at the pinned version, and re-read from
source at CIRISServer 0.7.8 (§2.2): the listing, the adopt body and answer, the
loopback refusal and the served seed all changed shape since, and the client
reads both. Where a row below gives a 0.5 shape it says so.

| value | endpoint | owner | state |
|---|---|---|---|
| which roots this node accepts, and its genesis posture | `GET /v1/trust-root` | CIRISServer `src/trust_root_api.rs:415` (handler `:83`) | **live on this node's own machine, called** — `CIRISApiClient.getTrustRoots` (node URL) from `TrustRootViewModel.refresh`. Since 0.6 `{owner, roots[{root, bundle, owner_accepts}], entrenched, banner, held, valid, has_head, forks, other_roots, statements}`; on 0.5 `{posture, banner, entrenched, roots[{root_key_id, root_kind, accepted, verdict}]}` (`:55-80`). Both are read by `TrustRootListingDto` / `TrustRootEntryDto` (`TrustRootTest.todaysListingNamesItsRootAndWhetherTheOwnerAcceptsIt`). **Remote reach** `blocked_by: CIRISServer#652` — the router is loopback-layered (`:422-424`); off the machine the screen renders `trust_root_loopback_only` |
| the verdict, leg by leg | `roots[].verdict` — persist's `TrustRootVerdict` verbatim (`:76-79`) | CIRISPersist `federation/trust_root.rs:374-420` | **read whole**: `edge_exists`, `root_self_declares`, `charter_has_recovery`, `last_drill_at`, `drill_freshness`, `halt_latched`, `valid`, `root_kind`, `charter_quorum{distinct_holders, required, roster_size}` (`signer_count` on v62, §1.1), `holders_hardware[]`, `holders_hardware_attested`, `bounded_until`, `error` → `trustRootView`, pinned by `TrustRootTest.theVerdictIsReadWhole`. The two charter legs are the T3 legs and have their own row |
| adopt a portable seed on this node | `POST /v1/trust-root/import` `{bundle, allegiance_from?}` | `src/trust_root_api.rs:416` (handler `:227`) | **Since 0.6: `{statements}` or `{statements_base64}` as the seed lists them, answered `{placed, entrenched, banner}` (§2.2)** → `txt_trust_root_import_placed`, or `_waiting` when none counted yet; 400 `trust_root.malformed_body` and 409 `trust_root.import_refused` have a sentence each. Pinned: `TrustRootScreenTest.aSeedIsSentAsItsStatementsAndItsConfirmSaysWhatThatDoes`. On 0.5.x **live on this node's own machine, called** — `importTrustRoot`; parsed locally first (`TrustRootViewModel.prepareImport`: not a JSON object → `trust_root_import_not_json`, nothing sent), then the ConfirmSheet, then the send. Response `{installed, accepted, posture, entrenched, banner}` (`:215-226`) → `txt_trust_root_import_installed` / `_accepted`, and when installed and not accepted the named state `trust_root_import_not_yet_accepted` — "Imported, not yet accepted" with why (the node does not hold the root's genesis records yet and retries at the next start or import, or the acceptance could not be written) and the node's banner as small print; never a success. From 0.5.220 (CIRISServer#726) a DEFERRED acceptance reports `accepted: false` here. Pinned: `TrustRootTest.anImportInstalledButNotAcceptedIsNeverASuccess`. Refusals by id: `trust_root.bad_request`, `.bad_bundle` (not a `GenesisBundle` — CC 3.2 T5: *a bare record list is not a seed and MUST fail to parse*), `.bundle_refused` (does not verify; nothing changed), `.install_failed`; each has its own sentence (`trustRootRefusalKey`). **0.5.220** (persist v53, CC 3.2 T4a; `src/trust_root_api.rs`): an old bundle whose trust rows carry no job labels is refused **422 `trust_root.bundle_unlabelled`** before anything installs — on v53 it would install as no charter at all; before 0.5.220 the same bundle answered `200 installed: true, accepted: false`. Rendered as `trust_root_import_bundle_unlabelled`: the title "This seed is from before the final genesis. Nothing was installed." and, in place of the node's English, the client's guidance (`trustRootRefusalBodyKey`): what an unlabelled bundle is, and that a version 3 seed from the final genesis is what to import. The node's own words go beneath the guidance as small print: from CIRISServer#726 a labelled charter with an unlabelled GRANT is the same refusal and that detail names the row. Pinned: `TrustRootTest.anUnlabelledBundleIsANamedRefusalWithGuidanceNotTheNodesRawText`, `TrustRootTest.aLabelledCharterWithAnUnlabelledGrantIsTheSameRefusalAndItsDetailNamesTheRow`. `allegiance_from` (CIRISServer#632 / CIRISEdge#671) is offered as an optional field. **Remote reach** `blocked_by: CIRISServer#652` |
| the genesis this node runs on, and its lineage's head | `GET /v1/trust-root/lineage-head` → `{genesis, head, heads[{object_id, version, prev, family_key_id, …}], served_by}` | CIRISServer 0.7.0 and later (`src/trust_root_api.rs` `serve_lineage_head`, PUBLIC — no loopback gate, no session) | **called** — `CIRISApiClient.getTrustRootLineage` from `TrustRootViewModel.refresh`, no bearer; `card_trust_root_served_bundle` shows `genesis` as the fingerprint, `family_key_id` as the charter root and the head as `txt_trust_root_bundle_head`. A bare 404 is a node before 0.7, which is then asked at the row below. Pinned: `TrustRootTest.theLineageNamesItsGenesisItsRootAndItsHead`, `TrustRootScreenTest.todaysListingAndTheGenesisThisDeviceRunsOn` |
| the bundle a node before 0.7 runs on (since 0.7 this route is the frozen v4 registry body, §2.2, and is not asked) | `GET /v1/trust-root/bundle` → `{bundle, community, bundle_fingerprint, charter_root_key_id, served_by}` (`community` null before a v3 bundle) | CIRISServer#726 (`src/trust_root_api.rs::serve_bundle` @ `4da726e8`, PUBLIC — no loopback gate, no session; headed for 0.5.220) | **called where the lineage route is absent** — `CIRISApiClient.getTrustRootBundle`, no bearer; `card_trust_root_served_bundle` shows `txt_trust_root_bundle_fingerprint` and `txt_trust_root_bundle_charter_root` for the out-of-band compare. A node without the route answers a bare 404 and the card is simply absent (never a failed listing). A node not entrenched on the bundle it carries answers `409 trust_root.bundle_not_in_force` (CIRISServer#726: a bake it did not adopt must not be advertised as its root); that is the named state `trust_root_bundle_not_in_force`, "This device isn't running on its seed yet, so it has no seed to show for comparison." — neutral tone, never an error (`ServedBundleRead.NotInForce`; `TrustRootTest.aNodeNotOnItsBundleIsANamedStateAndAnOlderNodeShowsNoCard`). Pinned: `TrustRootBundleWireTest`, `TrustRootTest.theServedBundleShowsItsFingerprintAndCharterRoot` |
| un-trust a root | `DELETE /v1/trust-root/{root_key_id}` | `src/trust_root_api.rs:417-420` (handler `:360`) | **live on this node's own machine, called** — `untrustRoot` behind the destructive ConfirmSheet (the card's rule is one step, §2.2; gap `untrust-behind-confirm`). Response `{root_key_id, withdrawn, records_retained, entrenched, banner}` (`:388-396`) → `txt_trust_root_untrust_{withdrawn,records_retained,entrenched}`; refusals `trust_root.no_root`, `.withdraw_failed` by id. From CIRISServer#726 the delete withdraws EVERY live acceptance of the root (an upgraded node held its pre-v53 edge and the labelled one; on v62 there is one acceptance edge, §1.1); "Acceptance withdrawn" is exactly true, and the copy claims nothing about the owner's acceptance. **Remote reach** `blocked_by: CIRISServer#652` |
| trust a root again | `POST /v1/trust-root/{root_key_id}/accept` | CIRISServer `src/trust_root_api.rs:225-277` at 0.7.8 | **served since 0.7.7** (CIRISServer#1079): writes the device's acceptance again. 409 `trust_root.not_in_force`, `trust_root.no_owner`, `trust_root.owner_pen_unavailable`; 404 `trust_root.not_held`, 422 `trust_root.accept_failed`, a sentence each. **Called** — `CIRISApiClient.acceptTrustRoot` from "Trust again" (`btn_trust_root_accept.<root>`), one step (§2.2). Pinned: `TrustRootScreenTest.anUnTrustedRootCanBeTrustedAgain`, `.aRootThatCannotBeTrustedAgainSaysWhy` |
| this node's own acceptance, as the wire states it | `roots[].accepted` | CIRISServer | 0.5 only (since 0.6 the acceptance is `owner_accepts`, §2.2); **wrong on the wire, deliberately unread** — `list_roots` fills it from `verdict.user_accepts` (`:106-109`), a field `TrustRootVerdict` does not have; it is `false` for every root including the one the node is entrenched under. CIRISServer#681. The screen reads `verdict.edge_exists` (`TrustRootTest.acceptanceIsReadFromEdgeExistsNotTheBrokenAcceptedField`) |
| the root's kind | `roots[].root_kind` | CIRISServer / CIRISPersist | `Family` / `Key` on the wire (the enum has no `rename_all`), lowercase in the handler's doc (`:71-72`) — compared case-insensitively, shown verbatim when unknown. CIRISServer#681 |
| the lineage head and its witness quorum | `GET /v1/trust-root/lineage-head` `?since=<digest>` → the head chain since genesis, each bundle by `prev` with its Receipts (empty on 0.7.5: no charter names transparency services yet); 404 `trust_root.head_unknown`, 409 `trust_root.bundle_not_in_force` | CIRISServer 0.7.5 `src/trust_root_api.rs:371` (handler `:255`) | **served from 0.7.0, the head called and shown** (the row above; `?since` is not sent). The cosignatures over a head are still not served, so `row_trust_root_head_<root>` stays proposed: CC 3.2 T4a / T6 make holding a witnessed, fresh head a MUST *before attaching*, and the acceptance edge MUST carry `attached_head_digest`; `import_root` writes the edge with neither. `blocked_by: CIRISServer#693` (the lineage-head cosign route, rc6) |
| a seed's fingerprint before it is installed | **missing** — `import_root` installs and accepts in one call; `ImportResponse` carries no `root_key_id` or `fingerprint` | CIRISServer | **blocks** the T5 out-of-band step here; the sheet's `trust_root_import_note` states the limit. `blocked_by: CIRISServer#404` (the comment on that issue is this ask) |
| who may call these | `require_loopback` and nothing else (`:422-424`) | CIRISServer | **weaker than `/v1/self/identity`** for "the most consequential local act there is" (the module's own words, `:26-29`): no owner session, no Origin check. CIRISServer#404's fix. The client already sends the owner bearer (`token`), so an owner gate lands without a client change |

**The loopback refusal is typed as a place, not a verdict.** `require_loopback`
answered a bare 403 with a text body and no `reason_id` on 0.5 (`src/auth/loopback.rs`; since 0.7 it sends `auth.loopback_only`, §2.2);
`trustRootFailure` maps a 403 with no id, with that id, or with `trust_root.loopback_required`, the
id CIRISServer#652 asked for, to `TrustRootFailure.LoopbackOnly`, every other
refusal with an id to `Refused(reasonId, detail)`, a 404 with no id to
`NotOnThisNode`, and any other no without an id to `Failed`. Pinned by `TrustRootTest.theLoopbackRefusalIsItsOwnFailure`.

**What CC 3.2 says this screen still cannot do.** T4a: *"A consumer that
attaches a root … MUST hold that root's current lineage head together with a
witness quorum of cosignatures over it"* — a node serves the head since 0.7.0 and
no cosignatures over it, so adopting here is
attaching on the bundle's self-verification alone, which T5 scopes to
*tamper-evident, never authentic*. Without CIRISServer#693 and #404, the
confirm's note is the whole of the mitigation, and this CSD says so rather than
moving the field to `proposed:` where it would read as a client gap.

## 4. Flow (how)

Real tags only. The screen is flow-only, so `testing/gate/nav_map.py` derives no hop
to it; the entry is asserted by CSD-067 §4 (`btn_accord_open_trust_root`)
and the draft flow states the precondition rather than encoding it.

On the node's own machine, against an entrenched node (since 0.6 the lines of
the verdict say "This device did not say", §2.2):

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

Paste an object that lists no signed statements, `{"version": 3}`, and review:
refused locally too, under the same tag, with nothing sent (a 0.5 node reads the
old bundle, and there the confirm opens). Paste a seed of the root `mesh-test`
(`GET /v1/trust-root/statements` of a test mesh), review, and cancel:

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
plane may go down.

```yaml
expect:
  visible: [sheet_trust_root_untrust, trust_root_untrust_fact_1,
            trust_root_untrust_fact_2, trust_root_untrust_fact_3]
  text:
    trust_root_untrust_fact_1: "humanity-accord"
    trust_root_untrust_fact_2: "trace:*"
```

*Cannot yet assert on a runner:* the import, un-trust and trust-again end to end.
Adopting needs a signed seed, and un-trusting the only root takes the node's
`trace:*` plane down; they are pinned by `TrustRootTest` and `TrustRootScreenTest`
over a stand-in device, and the draft flow walks
the confirms against a scratch node and cancels them.

## 5. QA plan

**Platforms.** Desktop in practice — every route is loopback-only, and the
client is co-located with its node only there. The screen composes on all five
and renders the loopback refusal on the other four, which is the assertion.

**Acceptance — functional**
1. "Could not read", "not on this machine", "no such route" and "no roots" are
   four renderings.
2. Acceptance is read from `owner_accepts` (on a 0.5 node from the verdict's
   edge), not the wire's `accepted`.
3. Adopt opens a three-fact confirm and sends nothing until it is confirmed;
   un-trust takes one step (L6), with its three facts beside the button, and
   trusting the root again takes one step.
4. Placed and trusted are never said as one: an adopt says that it makes no root
   trusted, and a 0.5 node's installed and accepted are reported apart.

**Not tested here.**
* **The confirms' effects.** A real import needs a signed bundle; a real
  un-trust of the only root drops the node's `trace:*` plane. Both are pinned
  at the model and over a stand-in device (`TrustRootTest`, `TrustRootScreenTest`)
  and not exercised on a runner.
* **The verdict.** Whether `valid` is right is persist's question; the screen
  draws what it says.
* **Acceptance 3's fingerprint leg** — there is no fingerprint to compare
  (§3, CIRISServer#404), and no witnessed head (CIRISServer#693).
