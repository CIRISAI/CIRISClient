# CSD-126 — Affiliation keys (register, rotate, revoke, escrow — and the registry holds nothing)

**CSD**: CSD-126 · **Standard**: CSD/3 (`CIRISClient/CSD.md`) + CSD/4 (`CIRISServer/FSD/CSD4.md`, catalogue entry T6, `csd:tests` in §3a); a CSD5 draft in §6, walked by `check_csd5_drafts.py` · **Origin**: the registry fold, FSD-004 §4.3 / §6.1; CIRISRegistry#65, #66; CIRISPersist#752
**Flow**: unwritten
**Reads with**: CSD-037 (a person's own devices and keys — the same primitives for one person), CSD-095 (the self roster's held changes), CSD-104 (a key this device knows), CSD-121 (the `KeyManager` role that may do this), CSD-105 (the trust root), `COMMON_CARDS_ANALYSIS.md` (recommends FOLD INTO CSD-037 + CSD-055 §7 on adoption)
**Vendored from**: CIRISRegistry `FSD/CSD/CSD-126-affiliation-keys.md`, branch `fold/org-as-affiliation`, commit `14fbcd0`. **Sections 1 to 5 are the vendored card.** Changes to them here are mechanical only: this line, `registry_sha256` re-pinned from `d58715660…` (CC rc12) to this repo's vendored rc6 registry (the re-pin step moves it with the registry; on 2026-12-22 the hash in the card is the vendored registry's, which says `1.0-rc24`), and the `csd:surface` fence relabelled plain `yaml` because the checker refuses a `proposed:` screen (CSD-108's precedent). Also: the one `csd:shows` row for `key:revocation` moved, unchanged, into the plain `yaml` block after it, because the pinned rc6 registry did not carry that family (the registry vendored since, `1.0-rc24`, carries it; the row stays where the vendoring put it, and the comment beside it is stale: 6.6, item 2); the `csd:tests` fence relabelled plain `yaml` until CIRISServer's `requirements.yaml` carries this card (`evidence/blocked_upstream.tsv`). **Section 6 is not vendored.** It was written in CIRISClient on 2026-12-22: a CSD/5 draft of this page, with its own `csd:model` and `csd:code_gaps` blocks. It is not in CIRISRegistry's copy and is proposed to CIRISRegistry, the card's owner. The clause of the header line above that names the draft was added with it, and what the line above calls CSD-104 is that card's title here. Where section 6 differs from sections 1 to 5 it says so (6.6) and leaves them as vendored.

```yaml csd:stage
stage: envisioned
owner: CIRISRegistry
```

## 1. Mission (why)

**An organization's key manager can register a key the organization holds,
rotate it with a successor it committed to in advance, revoke it, and place it
in escrow with a named custodian; everyone can see which keys speak for the
organization and since when; and no service anywhere holds the organization's
private key for it.** Serves **Integrity**, on FSD-004 §6.1 (settled): the
Registry signing *as* a partner with no `delegates_to` edge was delegation
laundering (CC 4.1.1), so `GenerateKeyPair` and `RequestSignature` are gone and
stay gone. Keys are self-custodied; what the federation holds is the public
record.

**The Portal's key screens are retired, not migrated.**
`ActivateKey`, `RotateKey`, `RevokeKey`, `Register*Key`,
`RequestKeyEscrow`/`RequestKeyRecovery` were operations on registry-custodied
keys, each charged per key by tier (issuance fee plus a refundable bond); with
portal.ciris.ai decommissioned there is no custodian to charge and nothing to
charge for. Here they are operations a person performs on a key they hold,
which the affiliation recognises, and the only "activation" is a signed row.

**What "the organization's key" means on CEG.** An affiliation signs through its
founders' quorum and the keys its members hold roles with (CSD-121). A key
"registered to the organization" is a member's self-signed `key:record:v1`
(persist v57 writes it on registration under the key's own name) bound to the
affiliation by a `delegates_to` edge carrying the `KeyManager` scope, cosigned
under the affiliation's protocol — CC 3.3.9: "a keyless affiliation's key
manager holds the registration binding under the quorum's cosignature" — not a
key the affiliation owns apart from a person. The `ciris-canonical` installs
(`ciris-canonical-1`) are node keys seated by the accord's blessing, carry only
`infra:*`, and never sign a licence (CSD-122).

**What CC says for this card.** An agent key held for an organisation names the
affiliation in its owner-binding's `community_id`, cosigned under the affiliation's
protocol, and `slash` and `quarantine` reach the affiliation's keys as well as the
steward's (CC 3.2, "The organisation is on the bond"); `archive_custody` is the
affiliation-only custodian role that lets retained records survive member turnover
where a community gets rotation only (CC 4.4.3.2.8 B). The escrow custodian this card
names is that role when the charter declares it. On dissolution (the record's
`withdraws`, CC 4.4.3.2.8 "Succession and dissolution") the `KeyManager` binding ends with every
other hierarchy edge, but "custody rows and the record itself stand on the record":
the keys' public records, their revocations and the escrow index stay readable, and
rows those keys signed before the instant still verify; the card lists them struck
through under 'the organization was dissolved on {when}'. `blocked_by:
CIRISPersist#1143` (`CLM-affiliation-dissolution`).

## 2. Surface (what)

```yaml
# csd:surface once the screen is declared in CIRISApp.kt
surface: proposed:affiliation-keys
screen: proposed:AffiliationKeys
```

Placement: Communities and Businesses › Rules, behind the `KeyManager` role;
mirrors CSD-037's layout so a person who manages their own devices recognises
the controls.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:key_id
    use: display-only
    type: string
    example: "wa-ciris-l3c-signing-7d2f"
    renders: "one row per key that speaks for the organization: its id, who holds it, since when"
    tag: "proposed:row_affiliation_key_*"
  - ceg: x_private:held_by
    use: display-only
    type: string
    example: "wa-registrar-3e90"
    renders: "'Held by' — the member whose self-signed record it is; never 'the registry'"
    tag: "proposed:txt_key_held_by_*"
  - ceg: x_private:bound_under
    use: display-only
    type: string
    example: "strict majority of the founders (m of N, as the node reports) — 2 founders signed"
    renders: "'Bound to this organization by' — the cosigned KeyManager edge (CC 3.3.9); a binding one founder signed alone reads 'not bound'"
    tag: "proposed:txt_key_bound_under_*"
  - ceg: x_private:pre_rotation_commitment
    use: emit
    type: string
    example: "52de6e5b…5736"
    renders: "'Successor committed' — the hash of the next key set, published before it is needed (CC 3.2 T3); a key with none shows 'no successor committed — rotation would be a fresh registration'"
    tag: "proposed:txt_key_successor_*"
  - ceg: x_private:rotation
    use: emit
    type: string
    example: "wa-ciris-l3c-signing-8a01"
    renders: "'Rotate to' — the successor the commitment named; a supersession, the old key's rows stay verifiable"
    tag: "proposed:btn_key_rotate_*"
  - ceg: x_private:escrow_custodian
    use: emit
    type: string
    example: "wa-counsel-11be"
    renders: "'In escrow with' — a named custodian (steward, attorney, dual custody); the node keeps the custody index (persist's `registry_key_escrows`, CIRISPersist#752), the custodian keeps the material"
    tag: "proposed:txt_key_escrow_*"
  - ceg: x_private:recovery_request
    use: emit
    type: "enum[requested,approved,refused]"
    example: "requested"
    renders: "'Recovery requested by {who} on {when}' — the custodian's approval is their own signed act; the card never implies the node can release anything"
    tag: "proposed:txt_key_recovery_*"
  - ceg: "ownership:{relation}:{target_kind}:{version}"
    bind: {relation: responsible_party, target_kind: node, version: v1}
    use: display-only
    type: string
    example: "ownership:responsible_party:node:v1"
    renders: "'Responsible party' on a node key the organization operates — the single live steward (CC 3.2); an owner-binding that names an affiliation is admitted only cosigned under its protocol (persist v60 #1062, `owner_binding_affiliation_refused:*`); cardinality ≠ 1 is shown as an error, not a list"
    tag: "proposed:txt_key_responsible_*"
```

```yaml
# Held out of `csd:shows` by the vendoring, unchanged: `key:revocation` is registered at CIRISConstitution
# HEAD and is not in this repo's pinned rc6 registry (client/ceg/namespace_registry.json), so the
# checker refuses it as an unregistered bare prefix. It moves back when that registry is re-pinned.
fields:
  - ceg: "key:revocation"
    use: display-only
    type: string
    example: "key:revocation:v1"
    renders: "'Revoked on {when} by {who}' — revoker-signed, judged without the subject's record, never withdrawn (CC 3.1.3); `revoked_after` bounds it, no bound revokes all (CC 2.4.1.1); the row stays listed, struck through"
    tag: "proposed:row_key_revoked_*"
```

```yaml csd:states
populated: {tag: "proposed:list_affiliation_keys"}
empty:     {tag: "proposed:txt_affiliation_keys_empty", renders: "No keys registered to this organization beyond its founders'."}
loading:   {renders: "the frame with a progress affordance and NO sentence"}
error:     {tag: "proposed:txt_affiliation_keys_error", renders: "Couldn't read this organization's keys from this node, so this list is not complete."}
```

## 3. Contracts (who)

| What | Route | Owner | State |
|---|---|---|---|
| register a key (self-signed `key:record:v1` + the cosigned `KeyManager` binding) | partial: a person registers their own (`/v1/federation/self-key-record`, CSD-037); the affiliation binding is CSD-124's edge | CIRISServer | `blocked_by: CIRISServer#752` |
| rotate (supersession under a pre-rotation commitment) | none | CIRISServer | `blocked_by: CIRISServer#752` |
| revoke (`key:revocation`, with or without `revoked_after`) | partial (own devices, CSD-037; `POST /v1/admin/deadmit` preview/commit per CSD4.md §5) | CIRISServer | unconfirmed |
| escrow / recovery (custody index) | none; `registry_key_escrows` exists in persist (CIRISPersist#752) | CIRISServer | `blocked_by: CIRISServer#752`; no custodian is sold: the custodian is whoever the affiliation names |
| list keys that speak for an affiliation (outbound `KeyManager` edges with their records) | none | CIRISServer | `blocked_by: CIRISServer#663` (the same inbound/outbound chain read CSD-055 waits on) |
| an owner-binding naming an affiliation admitted only cosigned under its protocol | CIRISPersist | CIRISPersist | confirmed — persist v60 (#1062) |

## 3a. Topology (CSD/4)

T6 is the entry (the affiliation and the `KeyManager` edge as a `delegation`);
the revocation atoms live in **T19** (`key.revocation.revoked_after`,
`key.revocation.revoked_all`) and the self-roster changes in T10.
`requirements.yaml` carries no CSD-126 yet; the block is the entry to add.

```yaml
# `csd:tests` upstream. Relabelled plain `yaml` by the vendoring: CIRISServer's requirements.yaml
# (pinned here at v0.5.233, and still at v0.5.245) carries no CSD-126, and a card may not claim tests
# the server does not carry (evidence/blocked_upstream.tsv). The label returns with the server's entry.
CSD-126:
  catalogue_version: 3
  topology: T6
  tests:
    bound:
      at: [delegation.chain, community.member]
    revoked_after:
      at: [key.revocation.revoked_after]
    revoked_all:
      at: [key.revocation.revoked_all]
```

**What the vocabulary lacks for this card.** The two revocation tests hold only in
T19 (`deadmit`, `PENDING_BUILDER`); the planner reselects it. No atom names a
pre-rotation commitment, a rotation to the committed successor, or an escrow with a
named custodian: the README's asks list `key.successor_committed`, `key.rotated` and
`key.escrowed`. The private key never being on any node is a property of the client,
pinned in its own tests, not of the fixture: no `holds_no_row` negative can state it,
because the key *record* is public by design.

## 4. Flow

Unwritten at `envisioned`. The chain: a KeyManager registers a key with a
successor commitment → the founders cosign the binding → the key signs a
licence (CSD-122) → rotation to the committed successor → the earlier licence
still verifies → revoke the old key with `revoked_after` → it is struck through
and still listed, and rows it signed before the bound still verify.

## 5. Acceptance

Unsigned. Not tested here: a person's own devices (CSD-037), the self roster's
held changes (CSD-095), the trust root's keys (CSD-105), hardware custody classes.

## 6. Added in CIRISClient: the screen as a function of its inputs (a CSD/5 draft, proposed to CIRISRegistry)

**This section is not part of the vendored card.** Sections 1 to 5 are
CIRISRegistry's, as vendored. This section was written in CIRISClient on
2026-12-22 and is proposed to CIRISRegistry, the card's owner. Until
CIRISRegistry takes it, it is this repo's reading of the card and nothing more,
and where it, or CIRISConstitution at this repo's pin, differs from sections 1
to 5 it says so (6.6) and changes nothing there.

It writes the page as the three CSD/5 blocks of `FSD/CSD5.md`: what the page
reads, what it draws in each state, and what a person can do there. Nothing in
`client/` draws this card (the code gap `affiliation-keys-screen-not-built`
below): `CIRISApp.kt` declares no such screen, and `CIRISApiClient.kt` makes no
call that lists the keys bound to an affiliation, binds one, rotates one,
revokes one or records an escrow. Nearby screens are not this one: CSD-037's
Devices & keys and CSD-133's My devices (`Screen.MyDevices`) are a person's own
keys and devices, and the client's only key-record read,
`getSelfKeyRecord` (`GET /v1/federation/self-key-record`), asks a node for its
own signer key. `check_csd5.py` ties a card to its code through the tags its
Kotlin draws, so the card cannot be gated. The blocks are under draft fences and
`packaging/check_csd5_drafts.py` walks them: every state they allow, held to
the laws a gated card is held to. A draft has no TLA+ module and no cases. The
blocks move into gated fences when a screen is built and its Kotlin file is
named in the view.

**What the walked blocks hold, and what they do not.** The page as sections 1
and 2 give it: the keys that speak for one affiliation, each with who holds it
and since when, whether its binding to the affiliation is in force, its
successor (committed, or rotated to), its revocation (with a bound, or of
everything) drawn struck through and still listed, its escrow and any recovery
request as the node sends them, and the responsible party on a node key the
affiliation operates; and the line that says the affiliation was dissolved.
Its acts are three of section 1's four: Register (a key, confirm), Rotate (one
press, to the committed successor) and Revoke (with or without a bound,
confirm). Not in the walk: placing a key in escrow and asking for its recovery,
whose row is not settled at the pin; ending a key's binding; lowering a
revocation's bound; the key's own record, which is the holder's; and an
owner's revocation of a key the affiliation owns (6.5). The
open questions, each with who decides, are in 6.7.

**What was read, and what was not.** Everything here was read from source:
CIRISServer v0.7.5 (`d8beb4f`), CIRISAgent 3.0.13 (its API routes),
CIRISConstitution at this repo's pin (`6fb9daef`; the vendored registry says
`1.0-rc24`) and this repo's `client/` (`CIRISApp.kt`, `CIRISApiClient.kt`,
`ceg/Dimensions.kt`), and the CIRISServer, CIRISPersist and CIRISRegistry issues
section 3 cites, on 2026-12-22. CIRISRegistry's own tree was not read; of it,
only the copy vendored above. CIRISPersist and CIRISEdge were not read; what
sections 1 to 3 say persist does is theirs. **Nothing was observed on a running
node**: no node serves this page's read (6.1).

### 6.1 The routes

The served routes are CIRISServer v0.7.5's `python/ciris_server/routes.tsv`
(242 routes). None lists, binds, rotates or escrows an affiliation's keys.

| What the page does | Route | On CIRISServer v0.7.5 |
|---|---|---|
| read the keys bound to one affiliation, each with its holder, binding, successor, revocation, escrow and responsible party (`keys`) | none | **0.6: pending (CIRISServer)**; section 3 cites CIRISServer#663, which asks for a chain read on the device grants route and names no affiliation's keys (6.6, item 13). The one key read served is `GET /v1/federation/key-record/{key_id}` (`routes.tsv:122`; `src/federation_admin.rs:122-140`): one key's own `key:record`, or 404, not what speaks for an affiliation. No node founds an affiliation either: founding any tier but `community` is refused 400 `community.tier_unknown` (`src/communities.rs:401-406`, CSD-120 6.1). |
| register a key: the binding that makes it speak for the affiliation (`register`) | none | **0.6: pending (CIRISServer)**; section 3 cites CIRISServer#752. Section 3's "a person registers their own (`/v1/federation/self-key-record`)": on v0.7.5 that route is a GET of the node's own self-signed key record (`routes.tsv:132`; `src/federation_admin.rs:17-18`, `:149-153`), and registers nothing (6.6, item 11). |
| rotate a key to its committed successor (`rotate`) | none | **0.6: pending (CIRISServer)**; section 3 cites CIRISServer#752, which does not name it (6.6, item 13). |
| revoke a key, with or without `revoked_after` (`revoke`) | none | **0.6: pending (CIRISServer)**. Section 3's `POST /v1/admin/deadmit` is not in `routes.tsv`: the node mounts no `/v1/admin/*`, its operations catalogue serves none (`SERVED` is empty, `src/operations_catalogue.rs:224`, "empty until `/v1/admin/*` is restored (CIRISServer#1035)", `:236-237`), and de-admission is a node's admission rung under `slash` (`:146-154`), not a key's revocation (6.6, item 11). The key-ending routes served are a person's own: `POST /v1/self/devices/{key}/remove` and `POST /v1/self/occurrence/revoke` (`routes.tsv:178`, `:198`), CSD-133's and CSD-037's, not this page's. |
| place a key in escrow; ask for its recovery | none | **0.6: pending (CIRISServer)**; not in the walk (6.5, item 1). |

No `/v1/federation`, `/v1/self` or `/v1/admin` prefix is among those a node
forwards to its AI assistant (`BRAIN_PREFIXES`, `src/brain_fold.rs:22-37`), and
CIRISAgent 3.0.13 serves no route that binds, rotates, revokes or escrows a key
(`ciris_engine/logic/adapters/api/routes/`), so a node with an AI assistant
answers this page's read as a bare node does.

### 6.2 What the model says, and what that changes on this page

The cells below are cited from the pinned model, not retyped;
`check_csd_model.py` holds them to `packaging/model/`.

```yaml csd:model
# A key's revocation (CC `formal/STATE_TABLE.tsv`, the self plane). `none`: no revocation; `revoked_after`: one whose
# bound spares the rows the key signed before it; `revoked_all`: one with no bound, which voids every row the key signed.
- var: key.revocation
  states: 'none revoked_after revoked_all'
# A key's succession: a successor committed in advance, and the rotation to it (6.6, item 4).
- var: key.succession
  states: 'committed rotated'
# The model's escrow is an `archive_custody` custodian holding the per-epoch archive key, not a signing key's material
# (6.6, item 6). Cited so the difference is read against the model, not hidden.
- var: key.escrow
  states: 'escrowed'
# The key's own record: the holder's self-signed `key:record`, which section 1 says registration rests on. It is the
# holder's write (CSD-037), not this page's.
- act: 'key:record attest'
  roles: 'self'
  policy: 'cosigned'
  confirm: 'true'
# Rotating, provisionally: a supersession of the key's record by its committed successor (6.6, item 5).
- act: 'key:record supersede'
  roles: 'author'
  policy: 'selfAct'
  confirm: 'false'
# Revoking. No way back: the cell has no undo, and CC 2.4.1.1 lists it under "Never withdrawn".
- act: 'key:revocation attest'
  roles: 'self owner member'
  policy: 'selfAct'
  confirm: 'true'
# Lowering a revocation's bound (6.5, item 3).
- act: 'key:revocation supersede'
  roles: 'author'
  policy: 'selfAct'
  confirm: 'false'
# Registering: the cosigned `KeyManager` edge section 1 names, in the family CSD-121 6.2 and CSD-124 6.2 name for an
# edge, provisionally (6.6, item 7). `confirm` is the cell's boolean; its `when` is `if_widens`.
- act: 'trust:{job}:{version} authorize'
  roles: 'self'
  policy: 'selfAct'
  confirm: 'true'
# Ending the binding (6.5, item 2). A way out with a way back takes no confirm.
- act: 'trust:{job}:{version} withdraw'
  roles: 'author subject'
  policy: 'selfAct'
  confirm: 'false'
# The other binding the pin names for a key an organisation operates: the owner-binding naming the affiliation in
# `on_behalf_of`, counted under the affiliation's protocol (6.6, items 7 and 8).
- act: 'ownership:{relation}:{target_kind}:{version} authorize'
  roles: 'owner'
  policy: 'cosigned'
  confirm: 'true'
```

* **Which row registers a key. Provisional.** Section 1: a key registered to
  the organization is a member's self-signed `key:record` "bound to the
  affiliation by a `delegates_to` edge carrying the `KeyManager` scope,
  cosigned under the affiliation's protocol", and section 3 calls the binding
  "CSD-124's edge". The pin: "a role is a `delegates_to` edge in the
  `hierarchy` whose `scope` set names what the member may do. `OrgAdmin` /
  `KeyManager` / `Operator` / `Viewer` are non-normative presets over scope
  sets", and "a keyless affiliation's key manager holds the registration
  binding under the quorum's cosignature" (CC 3.3.9,
  `part_3_the_namespace.md:2451`, `:2455`). The family such an edge names is
  CSD-121's and CSD-124's open question (their 6.7, question 1); this draft
  names `trust:{job}:{version}` as they do, so a role, an issuance delegation
  and a key's binding, which sections 1 of the three cards say are the same
  edge, are one family on all three pages. For a `node` or `agent` key the
  affiliation operates, the pin's binding is a different row: the
  owner-binding naming the affiliation in `on_behalf_of`, "cosigned under that
  affiliation's protocol" (CC 3.2, `part_3_the_namespace.md:1251`), cited
  above. Both cells give Register the same confirm. CIRISConstitution decides
  (6.7, question 1).
* **Where the binding is placed decides its confirm, and the card does not
  place it.** The `authorize` cell is confirmed only when it widens
  (`if_widens` on a `by_scope` row), and a row placed at the scope of the
  surface it is entered on does not widen (CC 4.5.13, the table's
  `widens_when`). Section 1 says "everyone can see which keys speak for the
  organization", which is wider than the affiliation; CSD-121 places a role
  edge at `affiliations`. The draft's Register names no `row.scope`, and the
  gate reads it by the cell's boolean: it is sent from the confirm of a sheet.
  If CIRISRegistry places the binding at the affiliation, Register becomes one
  press of an Action (6.7, question 2). Nothing the person picks on this page
  moves the placement, so there is one write, not one per placement.
* **Revoking has no way back, so it is confirmed wherever it is entered.** The
  `key:revocation` `attest` cell's `confirm` is `when: always` and its `undo`
  is false; CC 2.4.1.1: "A `key:revocation:v1` row is withdrawn by nobody,
  because revocation is non-rollbackable" (`part_2_the_grammar.md:401`), and
  the registry's line says "**Never withdrawn**" (CC 3.1.3,
  `part_3_the_namespace.md:249`). So Revoke is sent from the confirm of a
  sheet (L6: a write with no way back is confirmed), and the sheet says the
  key ends for good, and what stands (with a bound, rows signed before it).
  Where the row is placed is not the person's pick either: "A revocation is
  placed where the record of the key it revokes is placed" (`:249`). One write.
* **Rotating is one step. Provisional.** Section 2: "a supersession, the old
  key's rows stay verifiable". The pin writes a rotation the same way: "rotation
  is the next key's record cosigned by the old key. The next key's record names
  the old key's `key:record` row in `refs` as its `target`, the row it
  supersedes" (CC 3.1.3, `part_3_the_namespace.md:247`; CC 2.4.1.1, "A
  rotation is a record of another key that names the old key's record ... It
  carries the old key's signature", `part_2_the_grammar.md:421`). The
  `key:record` `supersede` cell is `confirm: false` with no `when` (it does not
  widen, and a further supersession is its way back), and its change cell
  reads `replace[recovery]: by=committed_key` (CC 2.1). The gate reads the
  cell's boolean, which is false, so Rotate is one press of an Action. It is
  provisional because the cell is the generic supersede (`roles: author`), and
  whether a member's key carries the commitment it rotates to is open (6.6,
  items 4 and 5; 6.7, question 3).
* **Who may act.** Section 1: "an organization's key manager". The pin: "Three
  may revoke a key, and no other. The key revokes itself. Its owner revokes it
  under the owner-binding ... The roster that seats it revokes it by its
  count", and "A revocation signed by any other key revokes nothing: it
  concludes nothing, `key_revocation_no_standing`" (CC 2.4.1.1,
  `part_2_the_grammar.md:417`); a rotation carries the old key's own signature
  (`:421`). So a key manager revokes or rotates a key it holds, and no one
  revokes a member's key for the affiliation (6.6, item 3). The page's Revoke
  is the key's own revocation, by its holder: "Only the key's own revocation
  ends its liveness, and only it carries `revoked_after`" (`:417`). An owner's
  revocation of a `node` or `agent` key the organisation owns carries no bound,
  "leaves the key live and unowned" and ends the owner-binding's standing
  (`:417`); it is not this page's Revoke (6.5, item 6). The page counts nothing
  itself: the read says whether the reader may register here
  (`keys.registers`), and per key whether the reader may rotate it
  (`keys.rotates`) or revoke it (`keys.revokes`); the node says what an act
  needs.

### 6.3 Notes on the blocks

* **One affiliation, one key.** The page is opened for one affiliation, which
  is its input and not a list it picks from. It reads no `circle`. `per:`
  instances are checked for one element, so each carried value of `keys` but
  `kind`, `registers`, `dissolved` and `any` stands for "this key has it".
  Its writes say neither where their rows are placed nor where they are
  entered: the gate reads where a write is entered only beside where its row
  is placed, and the card places none (6.2).
* **`keys`.** `bound`: the binding is in force (section 2's "Bound to this
  organization by", with who signed as the node sends them); a binding short
  of the affiliation's protocol is drawn `not_bound` (section 2's "not bound";
  6.6, item 9). `succession`: `none`, `committed` (a successor is committed,
  section 2's "Successor committed") or `rotated` (this key was rotated to its
  successor and stopped). `revocation`: the model's three states.
  `escrowed` and `recovery`: section 2's escrow line and recovery request, as
  the node sends them. `responsible`: on a `node` key the affiliation
  operates, `one` live owner, or `unowned`, which section 2 draws as an error
  ("cardinality ≠ 1"; at the pin a key whose bindings name a second owner "has
  no owner at all", and an unresolvable walk "MUST refuse",
  `part_3_the_namespace.md:2956`); `none` on any other key. The `where:` lines
  are the read's own consistency and no claim about a server: a value of a key
  is at rest where there is no key, a dissolved affiliation offers no
  registration, a recovery is asked only of an escrowed key, a key rotates
  only from a committed successor, and a revoked key offers neither act. No
  server serves the read (6.1).
* **A bare 404 on `keys` is not an empty list.** A node that answers the read
  with no reason id does not serve it: the block draws `not_on_this_node`,
  never `empty`. That is every node today. The value is backed by the code
  gap.
* **A key's lines.** The key, Held by (section 2: the member whose
  self-signed record it is, "never 'the registry'"), Since, the binding, the
  successor line, the revocation line, escrow, recovery and the responsible
  party. A revoked key stays listed, struck through (section 2). The client
  writes no number of its own: not a count of founders, not a protocol's `m`
  of `N` (6.6, item 12).
* **Dissolution.** Section 1: on dissolution the bindings end, "custody rows
  and the record itself stand on the record" (CC 4.4.3.12,
  `part_4_composition_governance.md:769`), and the card lists the keys "struck
  through under 'the organization was dissolved on {when}'". The `dissolved`
  line is drawn above the list; a dissolved affiliation offers no Register.
  Whether a holder may still rotate or revoke their own key there is the
  node's to say (`keys.rotates`, `keys.revokes`), since the key is theirs.
* **The Register form.** `register_open` opens it; one form is open at a
  time, and Refresh and the per-key acts are absent while one is, so a press
  does not drop what was typed. The key is typed (section 2's `key_id`);
  picking a member from the roster is CSD-121's. The Review Action that opens
  the sheet is drawn once a key is typed, and not before.
* **The Revoke form.** `revoke_open` on a key opens it, with the key it is for
  drawn at its head (`revoke_for`). The extent is a Choice: with a bound (a
  `revoked_after` instant, typed; "everything after the bound is suspect, and
  everything before it is not unmade") or of everything (no bound: "Absent
  member = revoke-all"; CC 2.4.1.1, `part_2_the_grammar.md:413`). The Review
  Action is drawn once the extent is complete. The sheet says the revocation
  is never withdrawn.
* **What a write's answer says.** `said` is `*_taken` when the node took the
  act (a 2xx), `refused` with the reason id it sent, `failed` on no answer.
  "Taken" is not "in force": an affiliation's act short of its protocol "is
  not refused; it waits" (CC 2.4, "Collection", `part_2_the_grammar.md:304`),
  and a revocation signed by a key with no standing "concludes nothing"
  rather than being refused (`:417`). A refused act leaves its form open with
  what was typed; an answer that it was taken, or no answer, closes it and
  reads the keys again.
* **Not modelled.** A binding that waits for the protocol's other voices, and
  where a founder adds one. The names (of a holder, a custodian, a signer): a
  person is shown the name the node serves, and a key only behind details
  (CIRISClient#406). More than one key at once, wording and layout.

### 6.4 The blocks

```yaml csd:code_gaps
- id: affiliation-keys-screen-not-built
  card: 'a page of the keys that speak for one affiliation: each with its holder, since when, its binding, its successor, its revocation (struck through and still listed), its escrow and recovery and its responsible party; with Register (a key, confirm), Rotate (to the committed successor) and Revoke (with or without a bound, confirm)'
  code: 'no screen draws this card and no client call lists, binds, rotates, revokes or escrows an affiliation''s key, so the draft''s read `keys` is `via: none` and carries `kind = not_served` for every node there is today: CIRISApp.kt declares no AffiliationKeys screen (Screen.MyDevices is CSD-133''s, a person''s own devices)'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_until: 'Screen\.AffiliationKeys\b'
  blocked_on: 'CIRISServer#752 for Register only (the affiliation''s write doors: founding an affiliation, and roles as scoped delegates_to edges with KeyManager among the presets); no CIRISServer issue asks for the list of keys bound to an affiliation, a rotation, a revocation of a key held for one, or the escrow index (6.6 item 13; 6.7 question 7); CIRISServer#663, which section 3 cites for the list, is parent, depth and an inbound read on GET /v1/auth/device/grants, the owner''s device-authorization grants (CSD-055''s read, which v0.7.5 answers 501 auth.delegation_unavailable), and names no affiliation''s keys; and no node founds an affiliation (CIRISServer v0.7.5 refuses any tier but community, community.tier_unknown)'
```

```yaml csd5-draft:inputs
local:
  registering: {type: bool, lives_while: can_register}
  key:         {type: text, lives_while: registering}
  revoking:    {type: bool, lives_while: has}
  # How far the revocation reaches. `after`: with a `revoked_after` bound, typed in `after`. `all`: no bound.
  extent:      {type: enum, values: [none, after, all], lives_while: revoking}
  after:       {type: text, lives_while: "revoking and extent = after"}
  said:        {type: enum, values: [none, register_taken, rotate_taken, revoke_taken, refused, failed], keyed_on: reason_id}
reads:
  # The keys bound to the affiliation. No server serves this read (6.1) and no client call makes it.
  # `shown`: the node answered with the keys. `refused`: a refusal by its reason id. `not_served`: a 404 with no
  # reason id, a node without the route, which is every node today.
  keys:
    via: none
    gap: affiliation-keys-screen-not-built
    of: []
    carries:
      kind:        {type: enum, values: [shown, refused, not_served], keyed_on: reason_id}
      # The reader may register a key for this affiliation (6.2).
      registers:   {type: bool, facet: data}
      # The affiliation's record was withdrawn (section 1, dissolution).
      dissolved:   {type: bool, facet: data}
      any:         {type: bool, facet: data}
      # The key's binding to the affiliation is in force.
      bound:       {type: bool, facet: data}
      succession:  {type: enum, values: [none, committed, rotated]}
      revocation:  {type: enum, values: [none, revoked_after, revoked_all]}
      escrowed:    {type: bool, facet: data}
      # Section 2's `requested`, `approved`, `refused`: the custodian's answer, not a refusal by the node, so its no is
      # named `declined` here (CSD-016's form).
      recovery:    {type: enum, values: [none, requested, approved, declined]}
      responsible: {type: enum, values: [none, one, unowned]}
      # The reader may rotate this key (it holds it, and a successor is committed).
      rotates:     {type: bool, facet: data}
      # The reader may revoke this key: it holds it, so the revocation is the key's own (6.2).
      revokes:     {type: bool, facet: data}
    where:
      - "keys.kind = shown or (not keys.registers and not keys.dissolved and not keys.any)"
      - "not keys.dissolved or not keys.registers"
      - "keys.any or (keys.bound and keys.succession = none and keys.revocation = none and not keys.escrowed and keys.responsible = none and not keys.rotates and not keys.revokes)"
      - "keys.escrowed or keys.recovery = none"
      - "keys.succession = committed or not keys.rotates"
      - "keys.revocation = none or (not keys.rotates and not keys.revokes)"
writes:
  # No route (6.1): 0.6: pending (CIRISServer). The families are provisional (6.2). No `row.scope`: the card places no
  # binding, and a revocation is placed where the key's record is (6.2), so the gate reads each cell's boolean. No
  # `entered_at:` either: the gate reads where a write is entered only beside where its row is placed.
  register: {sends: [key], row: {family: "trust:{job}:{version}", verb: authorize}, confirm: true, observed_by: keys}
  rotate:   {sends: [], row: {family: "key:record", verb: supersede}, confirm: false, observed_by: keys}
  revoke:   {sends: [extent, after], row: {family: "key:revocation", verb: attest}, confirm: true, observed_by: keys}
defs:
  shown:          "keys = ok and keys.kind = shown"
  has:            "shown and keys.any"
  can_register:   "shown and keys.registers"
  idle_form:      "not registering and not revoking"
  register_ready: "registering and key != blank"
  revoke_ready:   "revoking and (extent = all or (extent = after and after != blank))"
```

```yaml csd5-draft:view
flow: affiliation_keys
kotlin: []
instances:
  - {id: page, primitive: CardShell}
  # Section 1: the keys stay listed under the dissolution, struck through.
  - {id: dissolved, primitive: FieldRow, of: keys, present: "shown and keys.dissolved"}
  # Section 2's sentences are `empty` and `error`; `loading` draws the frame and no sentence.
  - id: keys
    primitive: StateBlock
    of: keys
    states:
      idle:             "keys = idle"
      loading:          "keys = pending"
      error:            "keys = failed"
      refused:          "keys = ok and keys.kind = refused"
      not_on_this_node: "keys = ok and keys.kind = not_served"
      empty:            "shown and not keys.any"
      populated:        has
  - {id: key, primitive: ItemRow, of: keys, per: key, present: has}
  - {id: held_by, primitive: FieldRow, of: keys, per: key, present: has}
  - {id: since, primitive: FieldRow, of: keys, per: key, present: has}
  - {id: bound_under, primitive: FieldRow, of: keys, per: key, present: "has and keys.bound"}
  - {id: not_bound, primitive: FieldRow, of: keys, per: key, present: "has and not keys.bound"}
  - {id: successor, primitive: FieldRow, of: keys, per: key, present: "has and keys.succession = committed"}
  - {id: no_successor, primitive: FieldRow, of: keys, per: key, present: "has and keys.succession = none"}
  - {id: rotated, primitive: FieldRow, of: keys, per: key, present: "has and keys.succession = rotated"}
  # Struck through and still listed (section 2). The two say different things: rows signed before the bound stand,
  # or every row the key signed is void.
  - {id: revoked_after, primitive: FieldRow, of: keys, per: key, present: "has and keys.revocation = revoked_after"}
  - {id: revoked_all, primitive: FieldRow, of: keys, per: key, present: "has and keys.revocation = revoked_all"}
  - {id: escrow, primitive: FieldRow, of: keys, per: key, present: "has and keys.escrowed"}
  - {id: recovery, primitive: Chip, of: keys, per: key, present: "has and keys.recovery != none"}
  - {id: responsible, primitive: FieldRow, of: keys, per: key, present: "has and keys.responsible = one"}
  - {id: unowned, primitive: FieldRow, of: keys, per: key, present: "has and keys.responsible = unowned"}
  # The Register form.
  - {id: form_key, primitive: Field, var: key, present: registering}
  - id: register
    primitive: ConfirmSheet
    while: register_ready
    shows: [key]
    confirm:
      - issue: register
        on_ok:      [{set: {said: register_taken, registering: false}}, {ask: keys}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed, registering: false}}, {ask: keys}]
  # The Revoke form: which key it is for, and how far it reaches.
  - {id: revoke_for, primitive: FieldRow, of: keys, present: revoking}
  - {id: form_extent, primitive: Choice, var: extent, present: revoking}
  - {id: form_after, primitive: Field, var: after, present: "revoking and extent = after"}
  - id: revoke
    primitive: ConfirmSheet
    while: revoke_ready
    shows: [extent, after]
    confirm:
      - issue: revoke
        on_ok:      [{set: {said: revoke_taken, revoking: false}}, {ask: keys}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed, revoking: false}}, {ask: keys}]
  # What the last act came to.
  - {id: register_taken, primitive: FieldRow, present: "said = register_taken"}
  - {id: rotate_taken, primitive: FieldRow, present: "said = rotate_taken"}
  - {id: revoke_taken, primitive: FieldRow, present: "said = revoke_taken"}
  - {id: refusal, primitive: FieldRow, present: "said = refused"}
  - {id: write_unknown, primitive: FieldRow, present: "said = failed"}
```

```yaml csd5-draft:acts
acts:
  # The page asks on its own when it is opened. The model writes that as a press; it is not a control.
  - {id: load, present: "keys = idle", effect: [{ask: keys}]}
  - {id: refresh, present: "keys in [ok, failed] and idle_form", effect: [{set: {said: none}}, {ask: keys}]}
  # Register: a key, confirm.
  - {id: register_open, present: "can_register and idle_form", effect: [{set: {registering: true, said: none}}]}
  - {id: register_cancel, present: registering, effect: [{set: {registering: false}}]}
  - {id: register_review, present: register_ready, effect: [{open: register}]}
  # Rotate: one step, to the successor the commitment named (6.2).
  - id: rotate
    per: key
    present: "has and keys.rotates and idle_form"
    effect:
      - issue: rotate
        on_ok:      [{set: {said: rotate_taken}}, {ask: keys}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed}}, {ask: keys}]
  # Revoke: no way back, so confirmed (L6), with or without a bound.
  - {id: revoke_open, per: key, present: "has and keys.revokes and idle_form", effect: [{set: {revoking: true, said: none}}]}
  - {id: revoke_cancel, present: revoking, effect: [{set: {revoking: false}}]}
  - {id: revoke_review, present: revoke_ready, effect: [{open: revoke}]}
```

### 6.5 What the walked blocks leave out

The fence below is a plain draft: no check reads it. It holds what sections 1
and 2, or CC at the pin, give this page and the walk leaves out, each with why.

```yaml csd5-draft
# 1. Escrow and recovery. Section 1: the key manager can "place it in escrow with a named custodian"; section 2: "the
#    node keeps the custody index (persist's `registry_key_escrows`, CIRISPersist#752), the custodian keeps the
#    material", and "the custodian's approval is their own signed act". Which row, if any, records an escrow is not
#    settled: persist's index is "custody metadata never key material" and "constitutionally NOT an envelope plane"
#    (CIRISPersist#752, which would make it a write that signs no row, as below); CC's `archive_custody` is a
#    custodian of per-epoch archive keys that "Rides the key-grant/escrow cascade" (CC 4.4.3.12 B,
#    `part_4_composition_governance.md:818-821`), not of a signing key; and no registered family records a request or
#    a custodian's approval (6.6, item 6). Left out until CIRISConstitution says whether a signing key is escrowed at
#    all and by which row (6.7, question 4). The walk draws the escrow line and the recovery state the node sends.
writes:
  escrow: {sends: [custodian], row: null, confirm: false}
# 2. Ending a key's binding. The `trust:{job}:{version}` `withdraw` cell gives it to the edge's author or subject, one
#    step (a way out with a way back). Section 1 names no such act, but it is the affiliation's own way to stop a key
#    speaking for it, since the affiliation may not revoke a member's key (6.2; 6.6, item 3). CSD-121's End is the same
#    row for a role. Left out until CIRISRegistry says whether this page offers it (6.7, question 5).
  unbind: {sends: [], row: {family: "trust:{job}:{version}", verb: withdraw}, confirm: false}
# 3. Lowering a revocation's bound. "A later revocation MAY lower it and MUST NOT raise it" (CC 2.4.1.1); the cell is
#    `key:revocation` `supersede`, one step, its change `replace: field=revoked_after:lower`. Section 2 names no such
#    act. Left out until it does.
# 4. The key's own record. Section 1: registration rests on "a member's self-signed `key:record:v1`"; section 3: "a
#    person registers their own (CSD-037)". It is the holder's write, on their own device, not this page's.
# 5. Registering a `node` or `agent` key the affiliation operates under its owner-binding (`on_behalf_of`, CC 3.2).
#    Section 2 draws its responsible party; section 1 gives this page no act that writes the owner-binding, which is
#    the steward's (CSD-131, CSD-132). Left out.
# 6. An owner's revocation of a `node` or `agent` key the organisation owns. CC 2.4.1.1: the owner "revokes it under
#    the owner-binding ... and that ends the owner-binding's standing"; it "leaves the key live and unowned", and only
#    the key's own revocation carries `revoked_after` (`part_2_the_grammar.md:417`). So it takes no extent, and a sheet
#    for it would not say the key ends. Section 1 gives the key manager Revoke and names no owner's revocation; it is
#    the owner-binding's, with item 5. Left out.
```

### 6.6 Where this section and sections 1 to 5 differ

Sections 1 to 5 carried the rc12 registry hash when vendored (the `Vendored
from` line), and their text cites section numbers from before the rc19 re-cut
(item 1), persist's tokens, and an earlier server. Each item gives what they
say, what was read at this repo's pin or in CIRISServer v0.7.5, and what the
draft does, and its heading says what it is weighed against. Nothing in
sections 1 to 5 is changed: they are CIRISRegistry's. Where they disagree with
CIRISConstitution at the pin, the model wins in this section (`AGENTS.md`), and
the change is proposed to CIRISRegistry, the card's owner, in one issue that carries every item below
(CIRISRegistry#159). Where the pin
disagrees with itself, neither is picked: both are recorded and the question is
in 6.7 for CIRISConstitution.

1. **Section numbers (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** "CC 4.4.3.2.8 B" (`archive_custody`) and
   "CC 4.4.3.2.8 'Succession and dissolution'" are CC 4.4.3.12 B and CC
   4.4.3.12, "Succession and dissolution"
   (`part_4_composition_governance.md:806`, `:765`;
   `formal/derivation/section_map_rc19.tsv:211`). Section 1's "(CC 3.2, 'The
   organisation is on the bond')": the CC 3.2 paragraph it paraphrases is "A
   key held for an organisation" (`part_3_the_namespace.md:1251`), and "the
   organisation is on the bond" is a sentence of CC 4.5.13
   (`part_4_composition_governance.md:2181`), citing CC 3.2. "CC 3.2 T3" for
   the pre-rotation commitment resolves: the rule "A recovery commitment binds
   key material, never a name" (`:1392`) sits under T3 (`:1381`), before T4
   (`:1396`), and the pin's CDDL cites it as "CC 3.2 T3"
   (`manifests/signed_object_v2.cddl:240`). CC 4.1.1, CC 3.3.9 (the
   quotation matches `:2455`), CC 3.1.3 and CC 2.4.1.1 resolve.
2. **`key:revocation` and the vendored registry (vendoring note; left where the vendoring put it).** The `Vendored from` line
   moved section 2's `key:revocation` row out of `csd:shows` "because the
   pinned rc6 registry does not carry that family", and the comment above the
   plain block says it "moves back when that registry is re-pinned". The
   registry vendored at this repo's pin (`client/ceg/namespace_registry.json`,
   `1.0-rc24`, the `registry_sha256` the card carries) registers
   `key:revocation` (CC 3.1.3; reserved, "revoker-signed, judged without the
   subject's record; never withdrawn"), and the client's generated table has
   it (`Dimensions.kt`, `keyRevocation`). The row is not moved back here: this
   section edits nothing in sections 1 to 5. Moving it back is a vendoring
   change, for whoever next re-vendors the card from CIRISRegistry, and the
   stale comment goes with it.
3. **Who may revoke (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Section 1: "An organization's key manager can
   ... revoke it". CC 2.4.1.1: "Three may revoke a key, and no other": the key
   itself, its owner under the owner-binding, and the roster that seats it by
   its count; any other revoker "revokes nothing: it concludes nothing,
   `key_revocation_no_standing`" (`part_2_the_grammar.md:417`). A member's key
   bound to the affiliation by an edge is the member's, not the
   affiliation's. The draft offers Revoke, the key's own revocation, where the
   read says the reader holds the key (`keys.revokes`), names ending the
   binding as the affiliation's own way out (6.5, item 2), and leaves an
   owner's revocation out (6.5, item 6).
4. **The pre-rotation commitment (card and CC's state table vs CC's text at the pin; left as vendored, open, for CIRISConstitution).** Section 2: a key's "Successor committed — the
   hash of the next key set, published before it is needed", and a key with
   none "rotation would be a fresh registration". The pin's text: "A rotation
   is a record of another key that names the old key's record ... It carries
   the old key's signature" (CC 2.4.1.1, `part_2_the_grammar.md:421`; CC 3.1.3,
   `part_3_the_namespace.md:247`), with no commitment before it; the commitments the pin defines are an accord
   holder's recovery commitment (CC 4.2.6; `recovery_commitments`,
   `part_2_the_grammar.md:66`) and a charter's `pre_rotation_commitment` of
   the earlier form (CC 8.11.9, `part_8_appendices.md:4033`), and a key record
   of this form carries no commitment member beyond a room key's
   `seat_commitment` (`manifests/signed_object_v2.cddl:219-229`). The pin's state table models
   `key.succession` `committed` → `rotated` ("pre-rotation commitment ...
   over the successor keys' public key material", `formal/STATE_TABLE.tsv:203-204`).
   The draft follows the table and section 2: Rotate is offered where the read
   says a successor is committed (6.7, question 3).
5. **Rotation's row (card, cell and CC's text at the pin agree; left as vendored, for information).** Section 2: "a supersession". CC 3.1.3
   writes a rotation as the next key's record, cosigned by the old key, naming
   the old key's `key:record` row as "the row it supersedes"
   (`part_3_the_namespace.md:247`), and the `key:record` `supersede` cell (its
   change `replace[recovery]: by=committed_key`) is one step (6.2). The draft
   takes the supersession; it stays provisional only because the cell is the
   generic supersede and the commitment is open (item 4).
6. **Escrow (card vs CC at the pin; left as vendored, open, proposed to CIRISRegistry).** Section 1: "the escrow custodian this card names is
   [`archive_custody`] when the charter declares it", and section 2 escrows the
   key that speaks for the organization, "the custodian keeps the material".
   At the pin `archive_custody` is "an institutional archive-key
   custodian/escrow role holding per-epoch archive keys decoupled from the live
   roster" that "Rides the key-grant/escrow cascade" (CC 4.4.3.12 B,
   `part_4_composition_governance.md:818-821`), and the model's
   `key.escrow` `escrowed` is the same (`formal/STATE_TABLE.tsv:205`): an
   archive key, not a signing key. No registered family records an escrow of a
   signing key, a recovery request, or a custodian's approval. CIRISPersist#752
   (closed; its comment says it shipped in persist v38.0.0) made the index a
   consumer table, "never key material", "constitutionally NOT an envelope
   plane". The draft draws the escrow line and the recovery state the node
   sends, and leaves the acts out (6.5, item 1).
7. **Which row binds a key (card vs CC at the pin; left as vendored, open, for CIRISConstitution).** Sections 1 and 3 say
   a `delegates_to` edge with the `KeyManager` scope, "CSD-124's edge", and
   name no `dimension`. The draft names `trust:{job}:{version}`, as CSD-121 and
   CSD-124 do; for a `node` or `agent` key the pin's binding is the
   owner-binding (6.2).
8. **The owner-binding naming an affiliation (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Section 1: an agent key held for an
   organisation "names the affiliation in its owner-binding's `community_id`".
   The pin: the owner-binding names the affiliation "in `on_behalf_of`", and
   "The `community_id` of a binding places the row and names no
   organisation"; the row "is cosigned under that affiliation's protocol",
   and "The affiliation answers alongside the steward once its count is met"
   (CC 3.2, `part_3_the_namespace.md:1251`). How such a binding is admitted,
   which sections 2 and 3 give as persist v60's (#1062) with its token, is
   item 17: that is v60's behaviour, stricter than the pin's text, and
   `owner_binding_affiliation_refused` is not a Constitution token. The draft
   states no rule of admission: it draws the responsible party as the node
   sends it.
9. **"Not bound" (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Section 2: "a binding one founder signed alone reads
   'not bound'". The pin counts an affiliation's act under its own
   `consensus_protocol`, and "a row short of its protocol by signatures alone
   is not refused; it waits" (CC 2.4, "Collection",
   `part_2_the_grammar.md:304`). So whether one founder's voice binds is the
   protocol's to say, not one. Proposed: section 2 says a binding short of
   the affiliation's protocol reads "not bound" while it waits. The draft
   draws `bound_under` or `not_bound` as the node sends it.
10. **`ciris-canonical` (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Section 1: "The `ciris-canonical` installs
    (`ciris-canonical-1`) are node keys seated by the accord's blessing". At
    the pin `ciris-canonical` "is a name and no id: it names an
    `infrastructure` room" (CC 3.2, `part_3_the_namespace.md:1416`), and the
    organisation that operates the canonical services "is one such
    affiliation" (CC 3.3.9, `:2455`); CSD-122 6.6, item 2, records the same.
    Proposed: section 1 names `ciris-canonical` as a room's name, not an
    install's id. The draft names no install.
11. **Section 3's server facts (card vs the server; left as vendored, for information).** Section 3: register "partial: a person registers their
    own (`/v1/federation/self-key-record`, CSD-037)"; revoke "partial (own
    devices, CSD-037; `POST /v1/admin/deadmit` preview/commit per CSD4.md §5)".
    On v0.7.5 `/v1/federation/self-key-record` is a GET of the node's own
    self-signed record, and no `/v1/admin/*` route is mounted; de-admission
    is a node's rung under `slash`, not a key's revocation (6.1). A person's
    own device and occurrence are ended by `/v1/self/devices/{key}/remove`
    and `/v1/self/occurrence/revoke` (CSD-133, CSD-037).
12. **Numbers written out (card vs this repo's rule; left as vendored, proposed to CIRISRegistry).** Section 2's example "2 founders signed" is
    typed by hand; this repo reads a count from the node and writes none
    (`AGENTS.md`, "cite, don't retype"). Its "(m of N, as the node reports)"
    is the form this repo uses. The draft draws who signed as the node sends
    it, and states no number.
13. **What the issues section 1 and 3 cite ask for (card vs the issues; left as vendored, for information).** Read on 2026-12-22.
    CIRISServer#752 (open, no comments) is the affiliation's write doors under
    CC rc8: founding, roles as scoped `delegates_to` edges with `KeyManager`
    among the presets and a mandatory term, the licence doors, and the durable
    scoped delegation door. It covers this page's Register only as a role edge
    whose preset is `KeyManager`, and names no key list, rotation, revocation
    or escrow. CIRISServer#663 (open, no comments) asks for an edge's parent
    and depth and an inbound read on `GET /v1/auth/device/grants`, a person's
    device grants (CSD-055's read); it names no affiliation's keys.
    CIRISServer#831, the affiliations tier's tracker, names this card's tests
    and the atoms `key.successor_committed`, `key.rotated` and `key.escrowed`,
    and cites #752 and #663 for the doors and the chain read. CIRISPersist#752
    is closed (item 6). CIRISPersist#1143, which section 1 cites for
    dissolution, is the one-voice countersign door for an act against a member
    of a one-seat affiliation; its text names no dissolution, though CC's claim
    register stages `CLM-affiliation-dissolution` on it
    (`constitution/claims.tsv:519`). CIRISRegistry#65 and #66 (open) are the
    generic key-registration routes and the self-at-login routes of the
    retired registry, for a person's own keys. No CIRISServer issue found by
    search names a route that lists an affiliation's keys, rotates a key to a
    committed successor, revokes a key at affiliation scope, or records an
    escrow; a search for "escrow" finds CIRISServer#762, persist's `escrow_*`
    in the wheel for the AI assistant's retirement record, not this page. So
    #752 is this page's precondition and part of Register, and #663 is not
    this page's read; the gap's `blocked_on` says both, and where the rest is
    asked for is 6.7, question 7.
14. **Placement (card vs this repo's shell; left as vendored, proposed to CIRISRegistry).** Section 2 places the page at "Communities and
    Businesses › Rules, behind the `KeyManager` role". That was this repo's
    grid, which phase 2 of CIRISClient#547 deleted (CSD-149, "One shell").
    Under the destinations shell a card with no screen yet "is placed by its
    own card under §2.2 to §2.6" (CSD-149 section 2.7), so the card's owner
    places it under one of CSD-149's destinations.
15. **The tags (card vs the tag grammar; left as vendored, CIRISRegistry's to change).** Section 2 and its `csd:states` propose tags in the older
    naming, some under a prefix no primitive owns (`list`). The draft's tags
    are derived from its instances and its flow id `affiliation_keys` (the
    card has no surface; `FSD/CSD5.md`, the tag grammar):
    `state_affiliation_keys_keys` for the list (with its states),
    `row_affiliation_keys_key.<key>` for a key's row,
    `txt_affiliation_keys_<id>` for each line (with `.<key>` on a key's own),
    `chip_affiliation_keys_recovery.<key>`, `input_affiliation_keys_<id>` for
    the fields, `opt_affiliation_keys_<id>` for the choice,
    `btn_affiliation_keys_<id>` for the acts, and
    `sheet_affiliation_keys_register` and `sheet_affiliation_keys_revoke` for
    the sheets. The `tag:` lines of section 2 are CIRISRegistry's to change.
16. **Words a person reads (card vs this repo's wording rule; left as vendored, a wording proposal to CIRISRegistry).** Section 2's `csd:states`
    error says "Couldn't read this organization's keys from this node, so this
    list is not complete."; a person in this client reads "this device", never
    "node". Proposed wording, for CIRISRegistry to take: "Couldn't read this
    organization's keys from this device, so this list is not complete." Left
    as vendored; the draft's `error` state carries no sentence of its own.
17. **An owner-binding naming an affiliation, before the affiliation's count is met (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).**
    Section 2's `ownership` row: "an owner-binding that names an affiliation
    is admitted only cosigned under its protocol (persist v60 #1062,
    `owner_binding_affiliation_refused:*`)"; section 3: "an owner-binding
    naming an affiliation admitted only cosigned under its protocol",
    "confirmed — persist v60 (#1062)". CC 3.2, "A key held for an
    organisation": the binding "is cosigned under that affiliation's
    protocol", each voice "a further statement over the same payload, counted
    at that head", and "The affiliation answers alongside the steward once its
    count is met, and until then the binding binds the steward alone"
    (`part_3_the_namespace.md:1251`). Its one refusal is for a binding whose
    `on_behalf_of` "names a group that is no affiliation",
    `owner_binding_not_an_affiliation` (`:1251`;
    `manifests/refusal_tokens.tsv:304`). A binding not yet cosigned is not
    refused: it binds the steward alone until the count is met, as an
    affiliation's act short of its protocol "is not refused; it waits" (CC
    2.4, "Collection", `part_2_the_grammar.md:304`).
    `owner_binding_affiliation_refused` is not a Constitution token: no CC
    section names it and `manifests/refusal_tokens.tsv` does not list it. In
    `manifests/family_model.json` it sits in the
    `ownership:{relation}:{target_kind}:{version}` row's `evidence`
    `door_tokens`, source `code-v61` (`:67194-67213`, the token at `:67205`),
    taken from CIRISPersist's release-61 census (`:7`): a record of what
    persist's code did at release 61, not the rule. So sections 2 and 3 state
    persist v60's behaviour, which is stricter than CC's text, and section 3's
    "confirmed" confirms that behaviour, not the rule. Whether persist has
    moved is CIRISPersist's to check. Proposed wording, for CIRISRegistry to
    take: section 2's row renders "'Responsible party' on a node key the
    organization operates — the single live steward (CC 3.2); an owner-binding
    that names an affiliation in `on_behalf_of` binds the steward alone until
    the affiliation's count is met under its protocol, and the affiliation
    answers alongside the steward once it is; one whose `on_behalf_of` names a
    group that is no affiliation is refused `owner_binding_not_an_affiliation`
    (CC 3.2); cardinality ≠ 1 is shown as an error, not a list"; section 3's
    row reads "an owner-binding naming an affiliation binds the steward alone
    until the affiliation's count is met, and the affiliation answers
    alongside once it is (CC 3.2); refused only where `on_behalf_of` names no
    affiliation", its state "whether persist matches CC 3.2: CIRISPersist's to
    check". Left as vendored. The draft states no rule of admission and draws
    the responsible party as the node sends it; whether the affiliation
    answers alongside yet is no value its read carries, as a binding that
    waits is not modelled (6.3). CIRISConstitution has said that
    `owner_binding_not_an_affiliation` becomes a non-conclusion ("concludes
    nothing") rather than a door refusal; this item states the pin as it
    stands and follows that change at the next pin.

### 6.7 Open questions

Each stays open until the one named settles it. The draft takes no side beyond
what 6.2 marks provisional.

1. **Which row binds a key to an affiliation**: a `delegates_to` edge with the
   `KeyManager` scope and which family it names (`trust:{job}:{version}`,
   `self:delegates_to` or another; the same question as CSD-121's and
   CSD-124's 6.7, question 1), and for a `node` or `agent` key, the
   owner-binding with `on_behalf_of` (6.2; 6.6, items 7 and 8). Decides:
   CIRISConstitution.
2. **Where the binding is placed**, which decides whether Register is
   confirmed (6.2): at the affiliation, as CSD-121 places a role, or wider,
   so that "everyone can see which keys speak for the organization". Decides:
   CIRISRegistry for the card; CIRISConstitution if the placement is the
   family's.
3. **Whether a rotation needs a commitment**: the pin writes a rotation as the
   successor's record superseding the old key's, cosigned by the old key (CC
   3.1.3, CC 2.4.1.1), with no commitment before it, while the state table
   models `key.succession` `committed` before `rotated` and the cell's change
   replaces `by=committed_key`. Whether a member's key carries a pre-rotation
   commitment at all, when the key record of this form has no member for one,
   and so whether section 2's "no successor committed — rotation would be a
   fresh registration" holds (6.6, items 4 and 5). Decides:
   CIRISConstitution.
4. **Whether a signing key is escrowed, and by which row**: CC's
   `archive_custody` holds archive keys, persist's index signs no row, and no
   family records a recovery request or a custodian's approval (6.5, item 1;
   6.6, item 6). Decides: CIRISConstitution; CIRISRegistry for whether the
   card keeps escrow at all.
5. **Whether this page ends a key's binding**, the affiliation's way to stop a
   key speaking for it when it may not revoke the key (6.5, item 2; 6.6, item
   3). Decides: CIRISRegistry for the card.
6. **Where the page opens** under the destinations shell (6.6, item 14).
   Decides: CIRISRegistry for the card, this repo's owner for CSD-149's
   placement.
7. **Where the routes this page needs are asked for**: a read of the keys
   bound to one affiliation with their holder, binding, succession,
   revocation, escrow and responsible party; a rotation; a revocation of a key
   held for an affiliation; and the escrow index, none of which CIRISServer#752
   or #663 names (6.6, item 13). Decides: CIRISServer, on an issue this repo's
   owner files or folds into #752.
