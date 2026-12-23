# CSD-124 — Authority delegations (the right to issue, handed down one attenuating step at a time)

**CSD**: CSD-124 · **Standard**: CSD/3 (`CIRISClient/CSD.md`) + CSD/4 (`CIRISServer/FSD/CSD4.md`, catalogue entry T6, `csd:tests` in §3a); a CSD5 draft in §6, walked by `check_csd5_drafts.py` · **Origin**: the registry fold, FSD-005 §4–5
**Flow**: unwritten
**Reads with**: CSD-055 (the same primitive for a person's devices and agents; this card adds the two emission scopes and the chain), CSD-121 (roles are these edges), CSD-122 / CSD-125 (what a `license` / `grant` scope lets a delegate issue), `formal/authority_tree/`, `COMMON_CARDS_ANALYSIS.md` (recommends EXTEND CSD-055 §7 on adoption)
**Vendored from**: CIRISRegistry `FSD/CSD/CSD-124-authority-delegations.md`, branch `fold/org-as-affiliation`, commit `14fbcd0`. **Sections 1 to 5 are the vendored card.** Changes to them here are mechanical only: this line, `registry_sha256` re-pinned from `d58715660…` (CC rc12) to this repo's vendored rc6 registry (the re-pin step moves it with the registry; on 2026-12-21 the hash in the card is the vendored registry's, which says `1.0-rc24`), and the `csd:surface` fence relabelled plain `yaml` because the checker refuses a `proposed:` screen (CSD-108's precedent). Also: the `csd:tests` fence relabelled plain `yaml` until CIRISServer's `requirements.yaml` carries this card (`evidence/blocked_upstream.tsv`). **Section 6 is not vendored.** It was written in CIRISClient on 2026-12-22: a CSD/5 draft of this page, with its own `csd:model` and `csd:code_gaps` blocks. It is not in CIRISRegistry's copy and is proposed to CIRISRegistry, the card's owner. The clause of the header line above that names the draft was added with it. Where section 6 differs from sections 1 to 5 it says so (6.6) and leaves them as vendored.

```yaml csd:stage
stage: envisioned
owner: CIRISRegistry
```

## 1. Mission (why)

**A principal — an organization's founders, or anyone holding `sub_delegation`
from them — can hand a member the right to issue licences or grants on the
organization's behalf, bounded to a subset of what the principal holds, for a
term, with or without the right to hand it on; everyone involved can see the
whole chain above any edge and how deep it is; and ending an edge shows, before
the act, every edge and every issuance right below it that ends with it.**
Serves **Core Identity** and **Integrity**, on the one rule FSD-005 §5 settles:
**only delegation chains**. A licence and a grant are leaves; the right to issue
them is the delegable thing, and it rides delegation's rules — attenuation
(CC 4.5), the depth cap of five (CC 4.1.1), cycle refusal at admission
(persist v60, CIRISPersist#1031), revocation cascade, and `sub_delegation` as the
only way a chain grows (CC 4.4.3.4.3).

**The root is a human, and authority decays.** Every chain this card shows ends at
an accountable person: the founders of an affiliation, or the person themselves
(CC 3.4.7.3; ciris.ai/constitutional-mesh). Every edge carries a term, the charter's
`role_term` under the constitutional ceiling of 365 days (CC 4.4.3.2.8 C; persist
v60 `federation_delegation_term_required`), and is renewed by
re-conferral; a perpetual edge is refused at the door, and the card shows an edge's
remaining term beside its depth.

**The worked example: how a CIRIS licence gets issued (CC 2.4.1.2.1, 3.3.9,
4.4.3.4.3).** The root community `ciris-canonical` is founded by the
holders of the genesis bundle in force; every founder signs its founding record
(CEREMONY step 10; persist `edition2/trust_root_group.rs:12-20`), and its birth
counts at a strict majority of the bundle's holders (2·yes > N; N from the
bundle). What count its later acts (this `license` delegation among them) take,
its own `consensus_protocol` or the bundle's holders, is OPEN —
CIRISConstitution + persist (O4). Each signer's statement is one composite
statement over the same `delegates_to` payload; together they make one ordinary
`delegates_to` row: from
`ciris-canonical` (`community_id: ciris-canonical`) to a registrar's key,
`scope: [license]`, `delegation_valid_until` within the charter's `role_term`.
That registrar then signs `licensure:ciris-canonical:v1` rows alone, and
persist admits them because the `license` chain roots at an edge the quorum
cosigned naming the affiliation (persist v60). Three things the example is
not: it is **not `infra:license`** (there is no such scope and must be none; a
node key may carry only `infra:*`, CC 4.4.3.4.3, so an install can never
issue); it is **not a genesis-bundle member** (on v62, `ceg-genesis-bundle/2`
names the holders' and seats' key records, the seat bindings, the holders,
`serve_nodes` and a charter with `recovery_commitments`, `scope` and
`halt_fuse_secs`; the trust-root community's birth record is not in it — Verify
`genesis.rs:1-11`; CEREMONY step 10 — and a `license`
edge is a row the reader walks like any other); and it is **not a sale** (the
registrar is a role, with a term; nothing on the edge or the licence is paid
for). Any affiliation does the same under its own protocol with its own id.

**Who confers what, on v62 (CC 3.4.7.3 "Who confers", part_3:2508).** A
community's authority set confers its duties (`moderate`, `slash`, `takedown`,
`review`). A reader's trusted root confers a capability under that root (the
`infra:*` capabilities; mesh config by `trust:confers:v1`, CC 4.2.1). A node's
owner confers what the node reports. The accord confers nothing but what its
charter names: halts, lifecycle, re-bind and bundles. Eric's ruling "duties come
from the trust root, not the accord" reads, on this table, as the trust-root
community's (`ciris-canonical`'s) authority set for duties over what that root
anchors, and each community's own authority set for its own duties: the narrow reading (O14, ruled by Eric 2026-11-21):
`ciris-canonical`'s authority set covers `infra:serve`, `infra:attest` and the
root's own room; every other community's duties come from its own authority set
(CC 3.4.7.3 "Who confers"; CC 4.5.4 laws iv and v). A delegation onto a minor-band user
confers no duty (CC `bf02d42`, `minor_cannot_hold_duty`). The `license` and
`grant` chain rules on this card root at an affiliation's authority, not the
accord, so v62's accord changes leave them as they are.

**What CC says for this card.** `license` issues on behalf of a delegator that
holds licence authority by quorum, refused `licensure_delegator_not_authority`
otherwise, and the chain roots at that quorum (CC 4.4.3.4.3 "Enforced-admission
rule"; CC 2.4.1.2.1); every edge in a hierarchy is termed (CC 2.4.1; CC 4.4.3.2.8 C).
A `withdraws` of the affiliation's record ends every hierarchy edge and grant with it
(CC 4.4.3.2.8 "Succession and dissolution"), "standing under a withdrawn record is
gone for every later use" (CC 3.2 T4), while licences already issued stand and read
`lapsed`; the cascade sheet names dissolution as the one event that ends every edge
at once. An edge whose scope names a licence class the charter does not declare
confers the right to issue a row no reader honours ("Charter defaults"), and the
sheet says so when the scope is picked.

**Why this is not CSD-055.** CSD-055 is the device-code flow: a person offers a
code, a device approves it, the scopes are a person's own verbs. This card is
the same `delegates_to` primitive with two scopes CSD-055 does not offer —
`license` and `grant` — a delegator that is an affiliation's quorum rather than a
person, `community_id` on the edge, and the chain view CSD-055 marks `blocked_by:
CIRISServer#663`. The two should become one card when the chain read exists
(`COMMON_CARDS_ANALYSIS.md`: EXTEND CSD-055 §7); until then this document carries
the affiliation half so the Portal's org-admin acts have a home. The Portal's
org-admin role gate (`authorize_org_access`) is retired with the Portal; the
door is the edge.

**The enforced-admission rule is the card's whole contract.** CC 4.4.3.4.3: "an
issuance whose delegator does not itself hold the underlying authority is
refused at admission, not merely unweighted." The card therefore never lets a
delegator pick a scope it does not hold (TIGHTEN-ONLY, as CSD-055 already
implements for its scopes), and shows a refusal from the door as a refusal, by
its token, never as a success with a weaker row.

## 2. Surface (what)

```yaml
# csd:surface once the screen is declared in CIRISApp.kt
surface: proposed:authority-delegations
screen: proposed:AuthorityDelegations
```

Placement: Communities and Businesses › Rules (the affiliation's chain), and the
same card under My things for a person's own `license`/`grant` delegations
(a sole practitioner is their own authority). (Proposed on the grid; to be
re-placed by CSD-149 §2.7 when built.)

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:delegated_scope
    use: emit
    type: "list[string]"
    example: ["license", "sub_delegation"]
    renders: "'May issue' — license (licences under this authority), grant (grants over assets this principal owns or stewards), sub_delegation (hand this on, one step deeper); each glossed in CC 4.4.3.4.3's words; TIGHTEN-ONLY against the delegator's own effective scope; `infra:*` scopes are never offered here"
    tag: "proposed:list_delegation_scope_*"
  - ceg: x_private:delegate_key_id
    use: emit
    type: string
    example: "wa-registrar-3e90"
    renders: "'To' — a member's key (must be on the roster for an affiliation's edge); never a node key, which the door refuses for any agency scope"
    tag: "proposed:input_delegate_key"
  - ceg: x_private:delegator
    use: display-only
    type: string
    example: "ciris-canonical (strict majority of the founders, m of N as the node reports — 2 founders signed)"
    renders: "'From' — the person, or the affiliation with the cosigners that met its protocol; a root edge from an affiliation reads as the quorum's act, never as one founder's"
    tag: "proposed:txt_delegation_from_*"
  - ceg: x_private:delegation_depth
    use: display-only
    type: int
    example: 3
    renders: "'3 of 5' — this edge's depth below the root; at 5 the card offers no sub_delegation, because the door will refuse it (CC 4.1.1)"
    tag: "proposed:txt_delegation_depth_*"
    assert:
      number: {"proposed:txt_delegation_depth_*": {min: 1, max: 5}}
  - ceg: x_private:delegation_chain
    use: display-only
    type: "list[string]"
    example: ["ciris-canonical", "wa-registrar-3e90"]
    renders: "'From the founders, through {admin}, to {registrar}' — the chain above this edge, each link's receipt openable; the effective scope is the INTERSECTION along it, shown as such"
    tag: "proposed:list_delegation_chain_*"
    assert:
      count: {of: "proposed:list_delegation_chain_*", max: 6}
  - ceg: x_private:effective_scope
    use: display-only
    type: "list[string]"
    example: ["license"]
    renders: "'Effective: license' — what the delegate can actually issue after attenuation along the chain, which may be less than this edge's own scope says"
    tag: "proposed:txt_delegation_effective_*"
  - ceg: x_private:delegation_valid_until
    use: emit
    type: timestamp
    example: "2027-01-26T00:00:00Z"
    renders: "'Until' — required, within the charter's role_term (ceiling 365 days from delegation_valid_from, which defaults to the edge's asserted_at); an expired edge confers nothing and the card says 'expired', never hides it"
    tag: "proposed:input_delegation_until"
  - ceg: x_private:revoke_cascade
    use: display-only
    type: "list[string]"
    example: ["wa-clerk-77a0 (license)", "3 licences issued under this edge stay issued"]
    renders: "in the revoke confirm: every edge below this one that ends with it, AND the statement that issuances already made under it stay (a licence is revoked by its authority, not by the delegate's fall — CC 2.4.1.2.1: authority is judged at the licence's asserted_at); a root edge from an affiliation is withdrawn only by a cosigned withdraws (persist v60)"
    tag: "proposed:sheet_delegation_revoke_cascade_*"
  - ceg: x_private:admission_refusal
    use: display-only
    type: "enum[licensure_delegator_not_authority,scope_not_held,depth_exceeded,cycle,not_on_roster,federation_delegation_term_required]"
    example: "federation_delegation_term_required"
    renders: "'The node refused this: term_missing.' — the door's own token, with persist's rule (`term_missing`, `term_unreadable`, `over_ceiling`, `over_role_term`), shown as a refusal"
    tag: "proposed:txt_delegation_refused"
```

**Issued things outlive the edge they were issued under.** Withdrawing a
`license`-scoped edge stops the delegate issuing; it does not un-issue the
licences already admitted (their authority revokes them, CSD-122). The cascade
sheet says both, because an admin who thinks revoking a registrar revokes the
registrar's licences will act on the wrong belief.

```yaml csd:states
populated: {tag: "proposed:list_authority_delegations"}
empty:     {tag: "proposed:txt_authority_delegations_empty", renders: "Nobody has been delegated the right to issue for this organization. Only the founders can issue."}
loading:   {renders: "the frame with a progress affordance and NO sentence"}
error:     {tag: "proposed:txt_authority_delegations_error", renders: "Couldn't read delegations from this node, so this list is not complete."}
```

## 3. Contracts (who)

| What | Route | Owner | State |
|---|---|---|---|
| write a `delegates_to` with scope ⊆ {license, grant, sub_delegation, …}, `community_id`, and a term, from a person or an affiliation's quorum (cosigned) | none for `license`/`grant` scopes today; `POST /v1/auth/device/delegate` keeps the first scope only and sets a 600 s term | CIRISServer | `blocked_by: CIRISServer#752` (the doors; CIRISServer#751 is the walk cap 4 → 5 and the durable scoped door) |
| read inbound and outbound edges with chain and depth | none (`GET /v1/auth/device/grants` is flat, outbound-only, no `valid_until`) | CIRISServer | `blocked_by: CIRISServer#663` |
| withdraw an edge; the read reflects the cascade | partial (device grants revoke) | CIRISServer | `blocked_by: CIRISServer#663` |
| admission enforces attenuation, depth 5, cycle refusal, `sub_delegation`, the term, and the `license`/`grant` underlying-authority rule | CIRISPersist | CIRISPersist | confirmed — persist v60 (#1031 cycle, #1032 term lens + `as_of`, #1033 `grant` arm, #1048 term gate); `CLM-delegation-term` staged on CIRISServer#752 / CIRISEdge#896 for the doors and carriage |
| the affiliation's quorum as the chain's root (a root edge cosigned under the protocol, naming the affiliation) | `admission::licence_authority_set` | CIRISPersist | confirmed — persist v60 (CIRISPersist#1036) |
| edge's default depth 4 → 5 | CIRISEdge | CIRISEdge | `blocked_by: CIRISEdge#851` |

## 3a. Topology (CSD/4)

T6 is the entry: `delegation.chain` ("a delegation chain of length ≥ 2 stands")
is its last promise, refused by the builder today because "`POST
/v1/auth/device/delegate` writes owner→actor only; a chain needs the delegate's
own act" (CSD4.md §5). T18 carries the two ending atoms. `requirements.yaml`
carries no CSD-124 yet; the block is the entry to add.

```yaml
# `csd:tests` upstream. Relabelled plain `yaml` by the vendoring: CIRISServer's requirements.yaml
# (pinned here at v0.5.233, and still at v0.5.245) carries no CSD-124, and a card may not claim tests
# the server does not carry (evidence/blocked_upstream.tsv). The label returns with the server's entry.
CSD-124:
  catalogue_version: 3
  topology: T6
  tests:
    chain:
      at: [delegation.chain, community.member]
    withdrawn:
      at: [delegation.link.withdrawn]
    expired:
      at: [delegation.link.expired]
```

**What the vocabulary lacks for this card.** `withdrawn` and `expired` hold only in
T18 (`delegation_withdraw` / `delegation_expire`, both `known_red: CIRISServer#751`);
the planner reselects T18 for them. `delegation.chain` says a chain of length ≥ 2
stands and nothing about its scopes, so a `license`-scoped chain from an
affiliation's quorum is indistinguishable from a device grant chain; the README's
asks list `delegation.scope.license`, `delegation.scope.grant` and
`delegation.refused` (with the door's token: `scope_not_held`, `depth_exceeded`,
`cycle`, `federation_delegation_term_required`) as the atoms, and `cannot_act` as
the negative. `formal/authority_tree/` already enumerates the chain the flow drives.

## 4. Flow

Unwritten at `envisioned`. The chain `formal/authority_tree/` enumerates: root →
A (license, sub) → B (license) → B tries to issue to C and is refused (no
sub_delegation) → A tries to hand `grant` on and is refused (not held) → A tries
an edge with no term and is refused `term_missing` → root withdraws A → B's edge
is dead, the depth read says so, B's earlier licence issuance stands.

## 5. Acceptance

Unsigned. Not tested here: the device-code offer/approve flow (CSD-055), moderation
duties (the community's authority set; CSD-065 and the re-homed CSD-090), the
genesis ceremony (CSD-067/069, per O2).

## 6. Added in CIRISClient: the screen as a function of its inputs (a CSD/5 draft, proposed to CIRISRegistry)

**This section is not part of the vendored card.** Sections 1 to 5 are
CIRISRegistry's, as vendored. This section was written in CIRISClient on
2026-12-22 and is proposed to CIRISRegistry, the card's owner. Until
CIRISRegistry takes it, it is this repo's reading of the card and nothing more,
and where it, or CIRISConstitution at this repo's pin, differs from sections 1
to 5 it says so (6.6) and changes nothing there.

It writes the page as the three CSD/5 blocks of `FSD/CSD5.md`: what the page
reads, what it draws in each state, and what a person can do there. Nothing in
`client/` draws this card (the code gap `authority-delegations-screen-not-built`
below): `CIRISApp.kt` declares no such screen, and `CIRISApiClient.kt` makes no
call that writes or reads a `license`- or `grant`-scoped delegation. Two nearby
screens are not this one. CSD-055's Delegations (`Screen.Delegations`) is the
device-code flow, whose calls are `/v1/auth/device/*` (`listDelegations`,
`createDelegation`). CSD-090's duty conferral lists `license` and `grant` when
the node's vocabulary sends them and never lets them be ticked, because the
accord may not confer them (`DutyConferralViewModel.ACCORD_CANNOT_CONFER`).
`check_csd5.py` ties a card to its code through the tags its Kotlin draws, so
the card cannot be gated. The blocks are under draft fences and
`packaging/check_csd5_drafts.py` walks them: every state they allow, held to
the laws a gated card is held to. A draft has no TLA+ module and no cases. The
blocks move into gated fences when a screen is built and its Kotlin file is
named in the view.

**What the walked blocks hold, and what they do not.** The page as sections 1
and 2 give it: one principal's issuance delegations (an affiliation's, or the
reader's own), each edge with who it is from and to, the scope it carries and
the scope in effect after attenuation, its depth, its term, the chain above it
and what ending it ends with it, and the statement that issuances already made
under it stay. Its acts are section 1's two: Delegate (to, the scope, whether
it may be handed on, until, confirm) and End (one press, with the cascade
drawn beside it). Not in the walk: the delegate's own consent, which CC at the
pin requires and the card does not mention; the delegate laying an edge down;
opening a link's receipt; narrowing an edge (6.5). The open questions, each
with who decides, are in 6.7.

**What was read, and what was not.** Everything here was read from source:
CIRISServer v0.7.5 (`d8beb4f`), CIRISAgent 3.0.13 (its API routes),
CIRISConstitution at this repo's pin (`6fb9daef`; the vendored registry says
`1.0-rc24`) and this repo's `client/` (`CIRISApp.kt`, `CIRISApiClient.kt`,
`DutyConferralViewModel.kt`). CIRISRegistry's own tree was not read; of it,
only the copy vendored above. CIRISPersist and CIRISEdge were not read; what
section 3 says persist v60 and edge do is section 3's. **Nothing was observed
on a running node**: no node serves an issuance delegation to read (6.1).

### 6.1 The routes

The served routes are CIRISServer v0.7.5's `python/ciris_server/routes.tsv`
(242 routes). The only ones with `delegat` or `grant` in their path are the
device-code flow's and the contact requests' (`/v1/contacts/requests/{grant_id}/ignore`,
not this).

| What the page does | Route | On CIRISServer v0.7.5 |
|---|---|---|
| read the principal's edges, each with its chain, depth, effective scope and term (`edges`) | none | **0.6: pending (CIRISServer)**; section 3 cites CIRISServer#663, which asks for a chain read on the device route only (6.6, item 16). `GET /v1/auth/device/grants` is in `routes.tsv` and answers 501 `auth.delegation_unavailable` ("Acting on someone's behalf is not available on this device yet."), as every `/v1/auth/device/*` route does (`src/compose.rs:1337-1358`, the refusal body at `src/not_in_0_6.rs:25-31`). No node founds an affiliation either: founding any tier but `community` is refused 400 `community.tier_unknown` (`src/communities.rs:401-406`, CSD-120 6.1). |
| delegate (`delegate`) | none | **0.6: pending (CIRISServer)**; section 3 cites CIRISServer#752. `POST /v1/auth/device/delegate` answers the same 501. |
| end an edge (`end`) | none | **0.6: pending (CIRISServer)**; section 3 cites CIRISServer#663. `POST /v1/auth/device/revoke` answers the same 501. |

No `/v1/auth` prefix is among those a node forwards to its AI assistant
(`BRAIN_PREFIXES`, `src/brain_fold.rs:22-37`), and CIRISAgent 3.0.13 serves no
delegation route (`ciris_engine/logic/adapters/api/routes/`), so a node with an
AI assistant answers this page's reads as a bare node does.

### 6.2 What the model says, and what that changes on this page

The cells below are cited from the pinned model, not retyped;
`check_csd_model.py` holds them to `packaging/model/`.

```yaml csd:model
# The edge (CC `formal/STATE_TABLE.tsv`, the authority plane). On this page: `live` is an edge in force; `expired` one
# past its `delegation_valid_until`, drawn and never hidden (section 2); `withdrawn` one that was ended, which leaves
# the list; `refused` one the door did not admit, drawn as the write's refusal with its reason id.
- var: delegation.link
  states: 'live withdrawn expired refused'
# The two scopes this card adds to CSD-055's (section 1): the right to issue licences, and grants.
- var: delegation.scope
  states: 'license grant'
# Delegating: the family CSD-121 6.2 names for a role edge, provisionally (6.6, item 7). `confirm` is the cell's
# boolean; its `when` is `if_widens`.
- act: 'trust:{job}:{version} authorize'
  roles: 'self'
  policy: 'selfAct'
  confirm: 'true'
# Ending: the edge's author or its subject. A way out takes no confirm.
- act: 'trust:{job}:{version} withdraw'
  roles: 'author subject'
  policy: 'selfAct'
  confirm: 'false'
# The other family the pin points to for a capability delegation (6.6, item 7). Its count is the signer group's
# cosigned act where the act is a group's; it has no withdraw cell.
- act: 'self:delegates_to authorize'
  roles: 'self'
  policy: 'cosigned'
  confirm: 'true'
```

* **Which family an edge names. Provisional.** Section 1 says an edge is a
  `delegates_to` row and names no `dimension`. At the pin, `delegates_to` is a
  row type and a write names the family its `dimension` carries; CC 2.4.1.2's
  table gives "a capability delegation" the label `self:delegates_to`
  (`part_2_the_grammar.md:441`), CC 3.1.3 closes that label to "an owner's own
  `delegates_to` row" and "an affiliation's counted appointment of an officer"
  and says "a root's grant of a scope is `trust:confers:v1`"
  (`part_3_the_namespace.md:274-277`), and the transition table has no
  `withdraw` cell for `self:delegates_to`, so End could not be read against it.
  CSD-121 6.2 records the same and names `trust:{job}:{version}`; this draft
  names it too, so that a role (CSD-121) and an issuance delegation (here),
  which section 1 says are the same edge, are one family on both pages. The
  two `authorize` cells give the same confirm; they differ in the count, which
  the page does not state (the node says what an act needs). CIRISConstitution
  decides (6.7, question 1).
* **Where an edge is placed decides its confirm, and the card does not place
  it.** The `authorize` cell is confirmed only when it widens (`if_widens` on a
  `by_scope` row), and a row placed at the scope of the surface it is entered
  on does not widen (CC 4.5.13, the table's `widens_when`). Section 2 places
  the page (an affiliation's chain, and a person's own delegations under My
  things) and says nothing of where the edge is put down. Unlike a role
  (CSD-121, placed at `affiliations`), an issuance edge must be read by every
  reader who walks a licence or a grant issued under it to its authority
  (CC 2.4.1.3, "What the fold keys on"; CC 4.4.3.19, the enforced-admission
  rule), and a licence's placement is its class's (CSD-122 6.2), so the edge's
  is not the page's to assume. The draft's writes name no `row.scope`, and the
  gate reads each by the cell's boolean: Delegate is sent from the confirm of
  a sheet. If CIRISRegistry places the edge at the scope of the surface it is
  entered on, Delegate becomes one press of an Action; if the placement
  depends on what is picked, it becomes one write per placement, as CSD-122
  6.2 does for a licence (6.7, question 2).
* **Ending is one step.** The `withdraw` cell is `confirm: false`: a way out
  takes no confirm (L6). Section 2's "revoke confirm" is therefore not a sheet
  here (6.6, item 6). What ending severs is drawn beside the End Action before
  the press: the edges below, in the `cascade` slot of the edge's `chain`, and
  the statement that issuances made under it stay (`stays`).
* **Who may act.** Section 1: "an organization's founders, or anyone holding
  `sub_delegation` from them"; a root edge from an affiliation is "cosigned
  under the protocol". The cells give the authorize to `self` under `selfAct`
  and the withdraw to the edge's author or subject. The page counts nothing
  itself: the read says whether the reader may delegate for this principal
  (`edges.acts`), whether they may end an edge (`edges.ends`), and whether
  `sub_delegation` may be offered on a new edge (`edges.onward`); the node says
  what an act needs.

### 6.3 Notes on the blocks

* **One principal, one edge.** The page is opened for one principal (an
  affiliation, or the reader themselves), which is its input and not a list it
  picks from. It reads no `circle`: the two placements section 2 gives draw the
  same page, and what differs between them (whose edges, who may act, who
  signs) is the read's to say. Its writes say neither where their rows are
  placed nor where they are entered: the gate reads where a write is entered
  only beside where its row is placed, and the card places no row (6.2).
  `per:` instances are checked for one element, so each carried value of
  `edges` but `kind`, `acts`, `onward` and `any` stands for "this edge has it".
* **`edges`.** `state`: `live` or `expired` (6.2). `ends`: the reader may end
  this edge (its delegator, or one acting for the affiliation on a root edge).
  `issued`: issuances were made under this edge. The `where:` lines are the
  read's own consistency and no claim about a server: a value of an edge is at
  rest where there is no edge, `onward` is never said to a reader who may not
  delegate, and `ends` and `issued` rest on an expired edge, which offers no
  End and draws no cascade. No server serves the read (6.1).
* **A bare 404 on `edges` is not an empty list.** A node that answers the read
  with no reason id does not serve it: the block draws `not_on_this_node`,
  never `empty`. That is every node today. The value is backed by the code
  gap.
* **An edge's lines.** From (the person, or the affiliation with the
  cosigners that met its protocol, as the node sends them; a root edge from an
  affiliation reads as the quorum's act), To, May issue (the edge's own scope),
  Effective (the intersection along the chain, which may be less), the depth
  as the node sends it, Until, and the chain above the edge. An expired edge
  says so (`expired`). The client writes no number of its own: not the depth
  cap, not the term ceiling (6.6, items 4 and 13).
* **The Delegate form.** `delegate_open` opens it; one form is open at a time,
  and Refresh and End are absent while it is, so a press does not drop what
  was typed. To is typed (section 2: "a member's key"); picking from the roster
  is CSD-121's and CSD-103's. The scope is a Choice whose options are the
  scopes the delegator holds in effect, each glossed (section 2: TIGHTEN-ONLY;
  never an `infra:*` scope); the model keeps only whether one was picked
  (`picked`), or picked naming a licence class the charter does not declare
  (`undeclared`), which draws `class_undeclared` (section 1: "the sheet says
  so when the scope is picked"; CC 4.4.3.12, "Charter defaults"). Whether the
  edge may be handed on (`onward`) is asked only where the read says
  `sub_delegation` may be offered (section 2: none at the depth cap; and the
  delegator must hold it). Until carries the `ceiling` slot (the charter's
  `role_term`, as the node sends it, drawn before the press: a term past it
  concludes nothing, and one past the constitutional ceiling is refused, 6.6
  item 3) and the `error` slot (the node's refusal of the term).
* **Drawn only where it can be pressed.** The Review Action that opens the
  sheet is drawn once the form is complete, and not before. The bundle has no
  sentence that says why it could not be, and the draft invents none.
* **What a write's answer says.** `said` is `*_taken` when the node took the
  act (a 2xx), `refused` with the reason id it sent (section 2's
  `admission_refusal`, drawn as a refusal), `failed` on no answer. "Taken" is
  not "in force": an affiliation's act short of its protocol "is not refused;
  it waits" (CC 2.4, "Collection"), and a scoped edge seats its delegate only
  with the delegate's consent (CC 4.4.3.19; 6.5, item 1). A refused
  delegation leaves the form open with what was typed; an answer that it was
  taken, or no answer, closes it and reads the edges again.
* **Not modelled.** An edge that waits for the protocol's other voices or the
  delegate's consent, and where those are given. The names (of a principal, a
  delegate, a cosigner): a person is shown the name the node serves, and a key
  only behind details (CIRISClient#406). More than one edge at once, wording
  and layout.

### 6.4 The blocks

```yaml csd:code_gaps
- id: authority-delegations-screen-not-built
  card: 'a page of one principal''s issuance delegations (an affiliation''s, or the reader''s own): each edge with who it is from and to, its own and its effective scope, its depth, its term, the chain above it and what ending it ends; with Delegate (to, a scope the delegator holds, whether it may be handed on, until, confirm) and End (the cascade drawn beside it)'
  code: 'no screen draws this card and no client call writes or reads a license- or grant-scoped delegation, so the draft''s read `edges` is `via: none` and carries `kind = not_served` for every node there is today: CIRISApp.kt declares no AuthorityDelegations screen (Screen.Delegations is CSD-055''s device-code flow)'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_until: 'Screen\.AuthorityDelegations\b'
  blocked_on: 'CIRISServer#752 (as section 3 cites it for the write: the affiliation''s write doors, founding an affiliation and the durable scoped delegation door among them; it names no license- or grant-scoped edge and no read or ending of one, 6.6 item 16); CIRISServer#663 (as section 3 cites it for the read and the cascade: parent, depth and an inbound read on GET /v1/auth/device/grants, a device''s own grants, which v0.7.5 answers 501; it names no affiliation''s edges and no route that ends one); and no node founds an affiliation (CIRISServer v0.7.5, community.tier_unknown)'
```

```yaml csd5-draft:inputs
local:
  delegating: {type: bool, lives_while: can_act}
  to:         {type: text, lives_while: delegating}
  # The scope set picked. `picked`: one or more scopes the delegator holds. `undeclared`: the set names a licence class
  # the charter does not declare (6.3).
  scopes:     {type: enum, values: [none, picked, undeclared], lives_while: delegating}
  # Whether the edge carries `sub_delegation`. Asked only where the read says it may be offered.
  # Quoted: a bare `no` / `yes` is a YAML boolean, and the option tags came out `.False` / `.True` (CSD-083's form).
  onward:     {type: enum, values: [none, "no", "yes"], lives_while: "delegating and edges.onward"}
  until:      {type: text, lives_while: delegating}
  said:       {type: enum, values: [none, delegate_taken, end_taken, refused, failed], keyed_on: reason_id}
reads:
  # The principal's edges, each with its chain. No server serves this read (6.1) and no client call makes it.
  # `shown`: the node answered with the edges. `refused`: a refusal by its reason id. `not_served`: a 404 with no
  # reason id, a node without the route, which is every node today.
  edges:
    via: none
    gap: authority-delegations-screen-not-built
    of: []
    carries:
      kind:   {type: enum, values: [shown, refused, not_served], keyed_on: reason_id}
      # The reader may delegate for this principal (6.2).
      acts:   {type: bool, facet: data}
      # `sub_delegation` may be offered on a new edge: the delegator holds it and the edge would be within the cap.
      onward: {type: bool, facet: data}
      any:    {type: bool, facet: data}
      state:  {type: enum, values: [live, expired]}
      # The reader may end this edge.
      ends:   {type: bool, facet: data}
      # Issuances were made under this edge.
      issued: {type: bool, facet: data}
    where:
      - "edges.kind = shown or (not edges.acts and not edges.any)"
      - "edges.acts or not edges.onward"
      - "edges.any or (edges.state = live and not edges.ends and not edges.issued)"
      - "edges.state = live or (not edges.ends and not edges.issued)"
writes:
  # No route (6.1): 0.6: pending (CIRISServer). The family is provisional (6.2). No `row.scope`: the card does not place
  # the edge (6.2), so the gate reads the cell's boolean. No `entered_at:` either: the gate reads where a write is
  # entered only beside where its row is placed.
  delegate: {sends: [to, scopes, onward, until], row: {family: "trust:{job}:{version}", verb: authorize}, confirm: true, observed_by: edges}
  end:      {sends: [], row: {family: "trust:{job}:{version}", verb: withdraw}, confirm: false, observed_by: edges}
defs:
  shown:   "edges = ok and edges.kind = shown"
  has:     "shown and edges.any"
  can_act: "shown and edges.acts"
  live:    "has and edges.state = live"
  ready:   "delegating and to != blank and scopes != none and until != blank and (onward != none or not edges.onward)"
```

```yaml csd5-draft:view
flow: authority_delegations
kotlin: []
instances:
  - {id: page, primitive: CardShell}
  # Section 2's sentences are `empty` and `error`; `loading` draws the frame and no sentence.
  - id: edges
    primitive: StateBlock
    of: edges
    states:
      idle:             "edges = idle"
      loading:          "edges = pending"
      error:            "edges = failed"
      refused:          "edges = ok and edges.kind = refused"
      not_on_this_node: "edges = ok and edges.kind = not_served"
      empty:            "shown and not edges.any"
      populated:        has
  - {id: edge, primitive: ItemRow, of: edges, per: edge, present: has}
  - {id: from, primitive: FieldRow, of: edges, per: edge, present: has}
  - {id: to, primitive: FieldRow, of: edges, per: edge, present: has}
  - {id: may_issue, primitive: FieldRow, of: edges, per: edge, present: has}
  - {id: effective, primitive: FieldRow, of: edges, per: edge, present: has}
  - {id: depth, primitive: FieldRow, of: edges, per: edge, present: has}
  - {id: until, primitive: FieldRow, of: edges, per: edge, present: has}
  - {id: expired, primitive: FieldRow, of: edges, per: edge, present: "has and edges.state = expired"}
  # The chain above the edge (`link`), and the edges below it that end with it (`cascade`), as the node sent them.
  - {id: chain, primitive: LineageChain, of: edges, per: edge, slots: [link, cascade], present: has}
  # Drawn beside End: issuances already made under this edge stay issued (section 2).
  - {id: stays, primitive: FieldRow, of: edges, per: edge, present: "live and edges.ends and edges.issued"}
  # The Delegate form.
  - {id: form_to, primitive: Field, var: to, present: delegating}
  - {id: form_scope, primitive: Choice, var: scopes, present: delegating}
  - {id: class_undeclared, primitive: FieldRow, present: "delegating and scopes = undeclared"}
  - {id: form_onward, primitive: Choice, var: onward, present: "delegating and edges.onward"}
  - {id: form_until, primitive: Field, var: until, slots: [ceiling, error], present: delegating}
  - id: delegate
    primitive: ConfirmSheet
    while: ready
    shows: [to, scopes, onward, until]
    confirm:
      - issue: delegate
        on_ok:      [{set: {said: delegate_taken, delegating: false}}, {ask: edges}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed, delegating: false}}, {ask: edges}]
  # What the last act came to.
  - {id: delegate_taken, primitive: FieldRow, present: "said = delegate_taken"}
  - {id: end_taken, primitive: FieldRow, present: "said = end_taken"}
  - {id: refusal, primitive: FieldRow, present: "said = refused"}
  - {id: write_unknown, primitive: FieldRow, present: "said = failed"}
```

```yaml csd5-draft:acts
acts:
  # The page asks on its own when it is opened. The model writes that as a press; it is not a control.
  - {id: load, present: "edges = idle", effect: [{ask: edges}]}
  - {id: refresh, present: "edges in [ok, failed] and not delegating", effect: [{set: {said: none}}, {ask: edges}]}
  # Delegate: to, a scope, whether it may be handed on, until, confirm.
  - {id: delegate_open, present: "can_act and not delegating", effect: [{set: {delegating: true, said: none}}]}
  - {id: delegate_cancel, present: delegating, effect: [{set: {delegating: false}}]}
  - {id: delegate_review, present: ready, effect: [{open: delegate}]}
  # End: a way out, one step (L6), with the cascade drawn beside it.
  - id: end
    per: edge
    present: "live and edges.ends and not delegating"
    effect:
      - issue: end
        on_ok:      [{set: {said: end_taken}}, {ask: edges}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed}}, {ask: edges}]
```

### 6.5 What the walked blocks leave out

The fence below is a plain draft: no check reads it. It holds what sections 1
and 2, or CC at the pin, give this page and the walk leaves out, each with why.

```yaml csd5-draft
# 1. The delegate's consent. CC 4.4.3.19 at the pin: "A `delegates_to` that carries a scope places a duty, so it seats
#    its delegate only with the delegate's own consent: the delegate's second statement over that row's payload, or its
#    acceptance row answering the offer (CC 2.6.1.9)"; CC 4.5.5: "The delegation is two consents". Sections 1 to 5 do
#    not mention it (6.6, item 9). CSD-121 draws it for a role as Accept, one step, provisionally (its 6.2 and 6.7,
#    question 2). Left out until CIRISRegistry says whether the delegate accepts an issuance edge on this page or on
#    CSD-121's, and what the list draws for an edge that waits for it (6.7, question 3). It would be drawn on an edge
#    the read says is offered to the reader, with the scope, the term and the chain above on the page at the press.
writes:
  accept: {sends: [], row: {family: "trust:{job}:{version}", verb: authorize}, confirm: true}
# 2. The delegate laying an edge down. The `withdraw` cell names the edge's `subject` beside its `author`, so the
#    delegate may end an edge to them. Section 1 gives the delegate no act. Left out until it does (6.7, question 4).
# 3. Opening a link's receipt. Section 2: the chain is drawn "each link's receipt openable". No read serves a receipt
#    (6.1), and the receipt sheet is the same for every row of the chain; left out until the chain read exists.
# 4. Narrowing an edge. The cells have the way (`supersede` on `trust:{job}:{version}`, `widens` when the scope
#    changes, CC 4.4.3.14), and CSD-121's 6.7, question 3 asks which row narrows a role. Section 1 names no narrowing:
#    an edge is ended and a new one delegated. Left out until it does.
# 5. Renewal. Section 1: an edge "is renewed by re-conferral"; CC 4.4.3.12 C: "Renewal is only a fresh conferral". The
#    walk's Delegate is that conferral; a Renew act that opens the form with an expired edge's values is layout.
```

### 6.6 Where this section and sections 1 to 5 differ

Sections 1 to 5 carried the rc12 registry hash when vendored (the `Vendored
from` line), and their text cites section numbers from before the rc19 re-cut
(item 1), persist v60's tokens, and an earlier server. Each item gives what
they say, what was read at this repo's pin or in CIRISServer v0.7.5, and what
the draft does, and its heading says what it is weighed against. Nothing in
sections 1 to 5 is changed: they are CIRISRegistry's. Where they disagree with
CIRISConstitution at the pin, the model wins in this section (`AGENTS.md`), and
the change is proposed to CIRISRegistry, the card's owner, in one issue that carries every item below
(CIRISRegistry#158). Where the pin
disagrees with itself, neither is picked: both are recorded and the question is
in 6.7 for CIRISConstitution.

1. **Section numbers (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** "CC 4.4.3.4.3" (the scopes, the
   enforced-admission rule, `sub_delegation`) is CC 4.4.3.19; "CC 4.4.3.2.8"
   (and "CC 4.4.3.2.8 C", "Succession and dissolution") is CC 4.4.3.12;
   "CC 2.4.1.2.1" is CC 2.4.1.3 (`authority-triad`)
   (`formal/derivation/section_map_rc19.tsv`). "CC 3.4.7.3 'Who confers',
   part_3:2508": at the pin "Who confers" is a paragraph of CC 3.4.7
   (`part_3_the_namespace.md:2863`), and CC 3.4.7.3 starts below it (`:2935`).
   The attenuation rule section 1 cites as "CC 4.5" is CC 4.5.5's
   ("Deputization + attenuation", `part_4_composition_governance.md:1874`).
   CC 4.1.1, CC 3.3.9, CC 4.2.1 and CC 3.2 T4 resolve, and the dissolution
   cascade section 1 quotes is the pin's (`part_4_composition_governance.md:767-769`).
2. **Cycles (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Sections 1, 3 and 3a: "cycle refusal at
   admission (persist v60, CIRISPersist#1031)", and `cycle` in section 2's
   `admission_refusal`. CC 4.1.1 at the pin: "A walk over the `delegates_to`
   graph visits each key once, so a cycle adds no reach; a row that closes a
   cycle MUST NOT be refused or discounted for it", and a self-edge is no
   cycle (`part_4_composition_governance.md:22-23`). The draft offers no
   `cycle` reason of its own; a refusal is drawn by the reason id the node
   sends.
3. **The term refusal (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Sections 1 and 2:
   `federation_delegation_term_required`, with persist's rule tokens
   `term_missing`, `term_unreadable`, `over_ceiling` and `over_role_term`, each
   "shown as a refusal". CC at the pin: "An edge with no term, or a term past
   the 365-day ceiling, is refused `delegation_term_required`; one within the
   ceiling but past the charter's `role_term` concludes nothing, since that
   reads another row" (CC 4.4.3.12 C, `part_4_composition_governance.md:830`;
   CC 2.4.1, `part_2_the_grammar.md:327`). None of the five tokens is in CC
   at the pin, and an edge past `role_term` is not refused there. The draft
   draws the reason id the node sends and the `ceiling` slot of Until as the
   node sends it.
4. **The depth cap (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Sections 1 and 2: "the depth cap of
   five (CC 4.1.1)", "at 5 the card offers no sub_delegation, because the door
   will refuse it", `depth_exceeded`. CC at the pin: consumer policy caps
   traversal at 5 hops by default, "configurable", and "chains longer than the
   cap are treated as `attestation:self_verify` only" (CC 4.1.1, `:21`); "An
   edge beyond that depth concludes nothing, `deputy_depth_exceeded`" (CC
   4.5.5, `:1874`); and an affiliation's `hierarchy` may set "a configurable
   depth cap (> the CC 4.1.1 default-5 for deep secretariats)" (CC 4.4.3.12 C).
   So the cap is not always five, and an edge past it concludes nothing rather
   than being refused. The draft offers `sub_delegation` where the read says it
   may (`edges.onward`), draws the depth as the node sends it, and writes no
   number.
5. **What the enforced-admission rule does (card vs CC's text at the pin, and CC's text vs its state table; left as vendored, open, for CIRISConstitution).** Section 1 quotes
   CC: "an issuance whose delegator does not itself hold the underlying
   authority is refused at admission, not merely unweighted", and section 2
   lists `licensure_delegator_not_authority` and `scope_not_held` among the
   delegation's refusals. CC 4.4.3.19 at the pin: such an issuance "concludes
   nothing, and is not merely unweighted; where the authority row is not held,
   it waits for that row" (`part_4_composition_governance.md:1049`), and
   `licensure_delegator_not_authority` is the outcome of a `licensure` row,
   class `concludes_nothing` (`manifests/refusal_tokens.tsv:266`, CC 2.4.1.3),
   not of the delegation. `scope_not_held` and `not_on_roster` are not in CC
   at the pin. The pin's state table says otherwise: its `delegation.link`
   `refused` row, citing CC 4.4.3.19 and CC 2.4.1.3, reads "enforced admission:
   delegator lacks the underlying authority; refused, not unweighted"
   (`formal/STATE_TABLE.tsv:200`, text-only): the card's word, against CC's
   own text. Neither is picked here (6.7, question 7). The rule binds the
   licence or grant issued, which is CSD-122's and CSD-125's; on this page the
   delegator is offered only scopes it holds (section 1, TIGHTEN-ONLY), and the
   door's answer is drawn by its reason id.
6. **The revoke confirm (card vs CC's model at the pin; left as vendored, proposed to CIRISRegistry).** Section 2's
   `revoke_cascade` is drawn "in the revoke confirm". The pinned `withdraw`
   cell is `confirm: false`, and a way out takes no confirm (L6). The draft
   draws the same facts beside the End Action, before the press: the edges
   below in the chain's `cascade` slot, and `stays` (6.2). Section 1's "ending
   an edge shows, before the act, every edge and every issuance right below it
   that ends with it" holds.
7. **Which family an edge names (card vs CC at the pin, and CC's text vs its table; left as vendored, open, for CIRISConstitution).** Sections 1 and 3 say
   `delegates_to` and name no `dimension`. The pin points two ways (6.2). The
   draft names `trust:{job}:{version}`, as CSD-121 does.
8. **`ciris-canonical`, and the licence's family (card vs CC at the pin; left as vendored, open, proposed to CIRISRegistry).** Section 1's worked
   example makes `ciris-canonical` the root community whose founders delegate
   `license`, and its registrar signs `licensure:ciris-canonical:v1`. At the
   pin `ciris-canonical` "is a name and no id: it names an `infrastructure`
   room" (CC 3.2, `part_3_the_namespace.md:1416`), and the pinned family is
   `licensure:{authority_id}`, with no version segment and a key id as
   `{authority_id}` (CSD-122 6.6, item 2, records the same). The draft draws
   the principal by the name the node serves (6.7, question 6). Section 1's O4
   (whose count the root community's later acts take) stays open with it.
9. **The delegate's consent (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Sections 1 to 5 do not
   say that the delegate consents. CC 4.4.3.19 at the pin: a scoped edge
   "seats its delegate only with the delegate's own consent", and for a node's
   or an agent's key its owner consents too (`:1049`). The draft leaves the
   consent out of the walk (6.5, item 1) and reads a taken Delegate as taken,
   not in force (6.3).
10. **`minor_cannot_hold_duty` (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Section 1 cites "CC `bf02d42`,
    `minor_cannot_hold_duty`". The token is not in CC's `constitution/`,
    `manifests/` or `formal/` at the pin (it is in CC's copy of CSD-102 only).
    The rule is: "A minor is a ward, never a duty holder", and a duty-scoped
    `delegates_to` onto a `minor`-band user "confers no duty" and is void; "A
    void edge concludes nothing (`minor_appointment_void`, a fold reason)"
    (CC 3.2, `part_3_the_namespace.md:1328`, `:1332`;
    `manifests/refusal_tokens.tsv:283`, class `concludes_nothing`). So the pin
    names it `minor_appointment_void`, and it concludes nothing rather than
    being refused. The draft does not draw it; a refusal is drawn by the
    reason id the node sends.
11. **Section 3's server facts (card vs the server; left as vendored, for information).** Section 3: `POST
    /v1/auth/device/delegate` "keeps the first scope only and sets a 600 s
    term", `GET /v1/auth/device/grants` "is flat, outbound-only", and device
    grants revoke. Those are a 0.5.x node's. On v0.7.5 every `/v1/auth/device/*`
    route answers 501 `auth.delegation_unavailable` (6.1), and no route
    delegates a `license` or `grant` scope or reads a chain, as section 3 says.
12. **Placement (card vs this repo's shell; left as vendored, proposed to CIRISRegistry).** Section 2 places the page at
    "Communities and Businesses › Rules" and "My things", and says itself
    that it is to be re-placed by CSD-149 section 2.7. That was this repo's
    grid, which phase 2 of CIRISClient#547 deleted (CSD-149, "One shell").
    Under the destinations shell a card with no screen yet "is placed by its
    own card under §2.2 to §2.6" (CSD-149 section 2.7), so the card's owner
    places it under one of CSD-149's destinations.
13. **Numbers written out (card vs this repo's rule; left as vendored, proposed to CIRISRegistry).** "2·yes > N", "2 founders
    signed", "'3 of 5'", "the depth cap of five", "365 days" and "600 s" are
    typed by hand; this repo reads a count or a bound from the node and writes
    none (`AGENTS.md`, "cite, don't retype"). The draft draws who signed, the
    depth and the term's ceiling as the node sends them, and states no number.
14. **The tags (card vs the tag grammar; left as vendored, CIRISRegistry's to change).** Section 2 and its `csd:states`
    propose tags in the older naming, some under a prefix no primitive owns
    (`list`). The draft's tags are derived from its instances and its flow id
    `authority_delegations` (the card has no surface; `FSD/CSD5.md`, the tag
    grammar): `state_authority_delegations_edges` for the list (with its
    states), `row_authority_delegations_edge.<edge>` for an edge's row,
    `txt_authority_delegations_<id>` for each line (with `.<edge>` on an
    edge's own), `chain_authority_delegations_chain.<edge>` for the chain,
    `input_authority_delegations_<id>` for the fields,
    `opt_authority_delegations_<id>` for the choices,
    `btn_authority_delegations_<id>` for the acts, and
    `sheet_authority_delegations_delegate` for the sheet. The `tag:` lines of
    section 2 are CIRISRegistry's to change.
15. **Words a person reads (card vs this repo's wording rule; left as vendored, a wording proposal to CIRISRegistry).** Section 2 says
    "Couldn't read delegations from this node, so this list is not complete."
    and, for a refusal, "'The node refused this: term_missing.'"; a person in
    this client reads "this device", never "node". Proposed wording, for
    CIRISRegistry to take: "Couldn't read delegations from this device, so
    this list is not complete." and "This device refused this:" followed by
    the reason. Left as vendored; the draft's `error` state and its refusal
    line carry no sentence of their own.
16. **What the issues section 3 cites ask for (card vs CIRISServer's issues; left as vendored, for information).** Section 3 marks
    the write `blocked_by: CIRISServer#752` and the read and the ending
    `blocked_by: CIRISServer#663`. Read on 2026-12-22, both open with no
    comments. #752 is the affiliation's write doors under CC rc8: founding an
    affiliation, roles as scoped `delegates_to` edges in its `hierarchy` with a
    term, the licence doors, and the durable scoped delegation door with the
    walk cap (CIRISServer#751). It covers this page's write only as a role edge
    whose scope set may carry `license` or `grant`; it names neither scope on
    an edge, and no read or ending of one. #663 asks for an edge's parent and
    depth, and an inbound read, on `GET /v1/auth/device/grants`, the device
    grants a person has given (CSD-055's read), which v0.7.5 answers 501 (6.1). It
    names no affiliation's edges, no effective scope or term on the read, and
    no route that ends an edge. CIRISServer#831, the affiliations tier's
    tracker, names this card's tests and the atoms `delegation.scope.license`,
    `delegation.scope.grant` and `delegation.refused`, and cites #752 and #663
    for the doors and the chain read; no CIRISServer issue found by search
    names a route that reads or ends an issuance edge at affiliation scope. So
    #752 is this page's precondition and part of its write, and #663 is the
    shape its read would take on the device route; the gap's `blocked_on`
    says both, and where the rest is asked for is 6.7, question 9.
17. **The scope member's name (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Section 2's emitted field
    is `x_private:delegated_scope`. CC 2.4.1 at the pin: `scope` is "the
    [CC 2.1] member (a bare token or a set; the one name for this wire
    member, never `delegated_scope[]`)" (`part_2_the_grammar.md:327`). The
    draft sends the scopes picked (`scopes`) and names no wire member.
18. **Who ends a root edge from an affiliation (card vs CC's cells at the pin, and CC's text vs its cells; left as vendored, open, for CIRISConstitution).**
    Section 2: "a root edge from an affiliation is withdrawn only by a
    cosigned withdraws (persist v60)". CC's text agrees: "Retraction of a
    cosigned row is by the same quorum" (CC 2.4, `part_2_the_grammar.md:306`),
    and "a quorum's act is undone only by a quorum" (CC 2.4.1.1 rule 0,
    `:367`). The cells do not: the `trust:{job}:{version}` `withdraw` is by the
    edge's `author` or `subject` under `selfAct` (source `code-v61`);
    `self:delegates_to` has no `withdraw` cell, and its `authorize` cell's undo
    is `via: withdraw` under `selfAct` (source `cc-table`, citing CC 2.4.1.1);
    and the state table's `delegation.link` `withdrawn` row reads "withdraws
    by the principal; cascade" (`formal/STATE_TABLE.tsv:116`). Neither is
    picked here (6.7, question 5). The draft offers End where the read says
    the reader may end the edge (`edges.ends`), and the node says what the
    act needs.

### 6.7 Open questions

Each stays open until the one named settles it. The draft takes no side beyond
what 6.2 marks provisional.

1. **Which family an issuance edge names**: `self:delegates_to`,
   `trust:confers:v1` or another `trust:{job}` (6.2; 6.6, item 7), the same
   question as CSD-121's 6.7, question 1. Decides: CIRISConstitution.
2. **Where an issuance edge is placed**, which decides whether Delegate is
   confirmed (6.2): at the surface it is entered on, where its licences or
   grants are read, or by what is picked. Decides: CIRISRegistry for the
   card; CIRISConstitution if the placement is the family's.
3. **The delegate's consent**: whether it is asked on this page or on
   CSD-121's, which of CC 2.6.1.9's two forms it takes, and what the list
   draws for an edge that waits for it (6.5, item 1; 6.6, item 9). Decides:
   CIRISRegistry for the card; CIRISConstitution for the form.
4. **Whether the delegate may lay an edge down**, which the `withdraw` cell
   allows its subject (6.5, item 2). Decides: CIRISRegistry for the card;
   CIRISConstitution for the signer.
5. **Who ends a root edge from an affiliation**: the affiliation's quorum
   (section 2, "only by a cosigned withdraws"; CC 2.4, "Retraction of a
   cosigned row is by the same quorum") or the edge's author or subject (the
   cell, `selfAct`, source `code-v61`; the state table's `withdrawn` row says
   "withdraws by the principal", `formal/STATE_TABLE.tsv:116`; 6.6, item 18). Decides: CIRISConstitution for the
   cell, CIRISServer for the door.
6. **Which id the CIRIS licence's root carries, and whose count signs its
   `license` edge**, when `ciris-canonical` is an `infrastructure` room's
   name and no id (6.6, item 8; section 1's O4). Decides: CIRISConstitution;
   CIRISRegistry for the card.
7. **The refusals a delegation meets at the door, by their tokens**: the
   term (`delegation_term_required` at the pin, persist v60's
   `federation_delegation_term_required` in the card), the depth
   (`deputy_depth_exceeded`, concluding nothing), a cycle (refused in the
   card, never refused at the pin), and a scope not held (6.6, items 2 to 5).
   Decides: CIRISConstitution for the tokens and whether each refuses or
   concludes nothing; CIRISServer for what the door answers.
8. **Where the page opens** under the destinations shell (6.6, item 12).
   Decides: CIRISRegistry for the card, this repo's owner for CSD-149's
   placement.
9. **Where the routes this page needs are asked for**: a read of one
   principal's issuance edges with chain, effective scope and term, an
   ending of one at affiliation scope, and a person's own `license` or
   `grant` delegation, none of which CIRISServer#752 or #663 names (6.6,
   item 16). Decides: CIRISServer, on an issue this repo's owner files or
   folds into #752.
