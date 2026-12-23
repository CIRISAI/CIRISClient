# CSD-120 — Affiliation (an organization is a community gathered by necessity)

**CSD**: CSD-120 · **Standard**: CSD/3 (`CIRISClient/CSD.md`) + CSD/4 (`CIRISServer/FSD/CSD4.md`, catalogue entry T6, `csd:tests` in §3a); a CSD5 draft in §6, walked by `check_csd5_drafts.py` · **Origin**: the registry fold, FSD-005
**Flow**: unwritten
**Reads with**: CSD-102 (founding and governance of any community — this card is the affiliation-specific charter on top of it), CSD-121 (who is in it), CSD-124 (the hierarchy under it), `COMMON_CARDS_ANALYSIS.md` (recommends EXTEND CSD-102 §2.3 on adoption)
**Vendored from**: CIRISRegistry `FSD/CSD/CSD-120-affiliation.md`, branch `fold/org-as-affiliation`, commit `14fbcd0`. Changes here are mechanical only: this line, `registry_sha256` re-pinned from `d58715660…` (CC rc12) to this repo's vendored rc6 registry, and the `csd:surface` fence relabelled plain `yaml` because the checker refuses a `proposed:` screen (CSD-108's precedent). Also: the one `csd:shows` row for `community:listing` moved, unchanged, into the plain `yaml` block after it, because the pinned rc6 registry does not carry that family. **Section 6 is not vendored.** It was written in CIRISClient on 2026-12-21: a CSD/5 draft of this page, with its own `csd:model` and `csd:code_gaps` blocks. It is not in CIRISRegistry's copy and is proposed to CIRISRegistry, the card's owner. The clause of the header line above that names the draft was added with it. Where section 6 differs from sections 1 to 5 it says so (6.6) and leaves them as vendored.

```yaml csd:stage
stage: envisioned
owner: CIRISRegistry
```

## 1. Mission (why)

**A person can found an organization under their own key, declare what kind of
institution it is and how it handles what it holds, see those declarations as
every member sees them on joining, nest it under a parent, and dissolve it — and
no administrator anywhere is asked.** Serves **Justice** and **Contextual
Integrity**, on CC 4.4.3.2.8: an affiliation gathers by necessity, shares the
community machinery, and adds institutional governance "through one declared
config record … visible to members on joining — there are no undeclared
institutional powers."

**An organization IS this card.** The Portal's `CreateOrganization` was a
`SYSTEM_ADMIN` act writing an `organization` row; FSD-005 §1 rules the
organization is the affiliation, and CC 3.3.9 says so in its own words: "The
Portal's `Organization` is a community at `cohort_scope: affiliations` and nothing
about an organisation is a record kind of its own."
Persist v60 (migration V205) dropped the `organization` table and retired the
replication kind; the Portal screen that wrote it is **retired, not migrated**
(portal.ciris.ai is decommissioned). Founding is
self-founding (CC 3.2: a community is born by its founders' signatures), and
`org_id` is the affiliation's `community_key_id`, which is also the
`authority_id` of every licence it issues (CSD-122).

**CIRIS is one such affiliation, and uses this card.** The root community
`ciris-canonical`, founded by the holders of the genesis bundle in force
(every founder signs its founding record, CEREMONY step 10; CC 3.2,
`CLM-canonical-founders-accord`), is the affiliation whose licences are
`licensure:ciris-canonical:v1` (CSD-122). It has a charter like any other. On
v62 its birth record is **not** in the genesis bundle: `ceg-genesis-bundle/2`
names key records, seat bindings, the holders, `serve_nodes` and a charter only
(Verify `genesis.rs:1-11`; persist `trust_root_group.rs:5-9`), and the community
is founded after the genesis. It is the shipped default root, never a different
kind of thing.

**Mandatory-with-default, not mandatory-to-author.** CC 4.4.3.2.8 ships a no-op
default and archetype presets, so a five-person committee sets one field
(`affiliation_archetype: informal_adhoc`) and is served by construction. The card
must make the small case small: a founder who picks an archetype and nothing
else has a complete charter. Persist v60 types the record
(`AffiliationConfig` at `policy_blob.affiliation_config`, CIRISPersist#1034)
and validates `licence_audiences` at the community door
(`licence_audience_invalid`).

## 2. Surface (what)

```yaml
# csd:surface once the screen is declared in CIRISApp.kt
surface: proposed:affiliation-charter
screen: proposed:AffiliationCharter
```

Placement: Communities and Businesses › Rules, mounted on the hub beside
CSD-102's governance section (the community IS the circle's group; the charter
is the affiliation's addition; CSD-102's `affiliations_declared_record` row,
`blocked_by: CIRISServer#649`, is the placeholder this card fills). The founding
flow is CSD-102's founding flow with `cohort_scope: affiliations` and one more
step, the charter.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:community_key_id
    use: display-only
    type: string
    example: "ciris-canonical"
    renders: "the affiliation's id, shown as the id its licences will carry: 'Licences you issue are signed as licensure:ciris-canonical:v1'"
    tag: "proposed:txt_affiliation_id"
  - ceg: x_private:declared_cohort
    use: emit
    type: "enum[community,affiliations]"
    example: "affiliations"
    renders: "set at the found door and shown read-only after: 'This record is an affiliation' — the one member that names the kind (CC 4.4.3.2.8 'The record'); a key that wants both founds two records; the card never offers to flip it"
    tag: "proposed:txt_declared_cohort"
  - ceg: x_private:affiliation_archetype
    use: emit
    type: "enum[informal_adhoc,nonprofit_board,healthcare_provider,legal_practice,gov_body,igo,custom]"
    example: "healthcare_provider"
    renders: "'What kind of institution' — a preset that pre-fills everything below; `custom` opens the matrix"
    tag: "proposed:select_affiliation_archetype"
  - ceg: x_private:membership_basis
    use: emit
    type: "enum[voluntary-total,ascriptive,role-assigned,employment-contract]"
    example: "employment-contract"
    renders: "'Why people belong' — the necessity axis, orthogonal to the tier (the kibbutz catch)"
    tag: "proposed:select_membership_basis"
  - ceg: x_private:classification_scheme
    use: emit
    type: "list[string]"
    example: ["internal"]
    renders: "'Classes of what we hold' — default one class, `internal`; each class binds a crypto tier, retention, disclosure bar"
    tag: "proposed:list_classification"
  - ceg: x_private:retention_policy
    use: emit
    type: "list[string]"
    example: ["internal: rotate-forward"]
    renders: "'How long, per class' — floor and ceiling per class; the default rides the noise floor unchanged"
    tag: "proposed:list_retention"
  - ceg: x_private:disclosure_posture
    use: emit
    type: "enum[privacy-seeking,transparency-seeking]"
    example: "privacy-seeking"
    renders: "'Who can read what we publish' — whole cohort under the DEK, or per-class promotion to Commons"
    tag: "proposed:select_disclosure"
  - ceg: x_private:consensus_protocol
    use: emit
    type: string
    example: "strict majority of the founders (2·yes > N)"
    renders: "'How this organization decides' — the full range of persist's quorum models, chosen at founding (CSD-102 offers it for any community) and changeable later by a decision of the active quorum; the same rule signs a licence, a role, a charter change. ciris-canonical's birth counts at a strict majority of the genesis bundle's holders (N from the bundle); the count for its later acts, its own consensus_protocol or the bundle's holders, is OPEN — CIRISConstitution + persist (O4)"
    tag: "proposed:select_consensus_protocol"
  - ceg: x_private:role_term
    use: emit
    type: int
    example: 90
    renders: "'How long a role lasts, in days' — the charter's term for every role and issuance edge, integer days 1..=365 (CC 4.4.3.2.8 C, the constitutional ceiling); absent means the 365-day ceiling applies, and a supersession may lower it and never raise it (CC 4.4.3.2.8 'Charter defaults'); a small affiliation may choose ninety; renewal is a fresh conferral; an edge past it is refused `federation_delegation_term_required` (`over_role_term`)"
    tag: "proposed:select_role_term"
    assert:
      number: {"proposed:select_role_term": {min: 1, max: 365}}
  - ceg: x_private:licence_audiences
    use: emit
    type: "list[string]"
    example: ["practice: federation", "internal_credential: affiliations"]
    renders: "'The kinds of licence we issue, and who can check each' — the charter ENUMERATES the licence classes (CC 4.4.3.2.8 'Charter defaults') and, per class, the cohort_scope the licence and its authority head are placed at (`affiliation_config.licence_audiences`, persist v60); the smallest that fits (CC 1.13.3.4); no public default; a class not declared public cannot be issued at commons scope (`licence_audience_refused: class_not_declared_public`); a row in a class not listed here is admitted and honoured by no reader (`licence_class_not_trusted`), and the sheet says so before an issuer tries"
    tag: "proposed:list_licence_audiences"
  - ceg: x_private:parent_affiliation
    use: emit
    type: string
    example: "aff-ciris-l3c-9f2a"
    renders: "'Part of' — nests this affiliation under a parent (CC 4.4.3.2.8 C: hierarchy may nest sub-affiliations); replaces parent_org_id"
    tag: "proposed:input_parent_affiliation"
  - ceg: x_private:succession
    use: emit
    type: "enum[successor_seat,dissolves_at]"
    example: "successor_seat"
    renders: "'If the last deciding seat lapses' — a successor seat, or a wind-down date; with neither, the affiliation is dissolved the instant its last seat lapses (CC 4.4.3.2.8 'Succession and dissolution'), and the sheet says so"
    tag: "proposed:select_succession"
  - ceg: x_private:dissolves_at
    use: emit
    type: timestamp
    example: "2027-01-01T00:00:00Z"
    renders: "'Winds down on' — optional; a committee that ends with its event leaves no zombie cohort"
    tag: "proposed:input_dissolves_at"
  - ceg: x_private:dissolution_facts
    use: display-only
    type: "list[string]"
    example: ["seats lapse", "roles and grants end", "licences stand, read lapsed", "custody stands", "no merge, no split"]
    renders: "the dissolve confirm's facts (CC 4.4.3.2.8 'Succession and dissolution'): this is a `withdraws` of the record; every seat lapses at its effective_at; every role edge and grant ends with it; what the organization issued STANDS and reads `lapsed` from this instant (nobody is left to revoke); custody rows and the record itself stand; members keep what they can already read and may re-sign it into a new cohort; there is no merge and no split — a successor founds a new record"
    tag: "proposed:sheet_dissolve_facts"
  - ceg: x_private:public_face
    use: display-only
    type: "list[string]"
    example: ["exists", "ciris-canonical", "officers: N founders (the holders of the genesis bundle in force)", "classes: practice"]
    renders: "'What strangers can see' — existence, the id, officers' roles, declared licence classes (CC 4.4.3.2.8 'Public face'): Commons-visible for every affiliation, with no privacy presumption; the roster beyond the officers reaches members only"
    tag: "proposed:txt_public_face"
  - ceg: x_private:listing_row
    use: emit
    type: bool
    example: true
    renders: "'Publish our listing' — for an affiliation that is not `cohort_subkind: public`: a federation-scope `community:listing:v1` row (reserved family, founder-signed; the founders' quorum signs it at the found door) naming the four public-face things and nothing else; a public affiliation needs none"
    tag: "proposed:btn_publish_listing"
  - ceg: x_private:charter_version
    use: display-only
    type: int
    example: 3
    renders: "'Charter version 3 — changed by {who} on {when}'; a change is a supersession of the record, never an edit"
    tag: "proposed:txt_charter_version"
  - ceg: "membership:{stage}"
    bind: {stage: acceptance}
    use: display-only
    type: int
    example: 12
    renders: "'12 members have accepted this charter' — a member sees the declarations on joining; their acceptance row is the evidence"
    tag: "proposed:txt_charter_accepted_by"
```

```yaml
# Held out of `csd:shows` by the vendoring, unchanged: `community:listing` is registered at CIRISConstitution
# HEAD and is not in this repo's pinned rc6 registry (client/ceg/namespace_registry.json), so the
# checker refuses it as an unregistered bare prefix. It moves back when that registry is re-pinned.
fields:
  - ceg: "community:listing"
    use: display-only
    type: string
    example: "community:listing:v1"
    renders: "'Listed since {when}' — the row strangers find the organization by; absent for a `public` affiliation, which is the listing"
    tag: "proposed:txt_listing_row"
```

**What CC 4.4.3.2.8 says for this card.** The charter's limbs are the affiliation's
and a social community declares none of them ("The assumption each tier carries",
"One member is enough", C); `dissolves_at` is the affiliation's wind-down
("Lifecycle"); the scope is a `cohort_scope` value sharing the community crypto tier
and feed band (CC 2.1; CC 4.4.3.2.1; CC 4.4.3.3). **The record** declares its kind in
one member, `declared_cohort` (`community` or `affiliations`), one record is one kind,
a key that wants both founds two, and the config record's schema rides the family
model manifest as data ("The record"); **charter defaults**: an absent `role_term`
means the 365-day ceiling, a charter may lower it and never raise it; the charter
enumerates the licence classes it issues, and a row in an undeclared class is
admitted and honoured by no reader ("Charter defaults"); **public face**: existence,
`community_key_id`, officers' roles and declared licence classes are
Commons-visible, `cohort_subkind: public` is admissible, and a non-public affiliation
carries a federation-scope `community:listing:v1` row naming those four things and
nothing else ("Public face"); **succession and dissolution**: the charter names a
successor seat or `dissolves_at`; dissolution is the record's `withdraws`; seats
lapse at its `effective_at`, hierarchy edges and grants end with it, custody rows and
the record stand, content stays readable to its key holders and may be re-signed
into a new cohort, an issued licence stands and reads `lapsed`; there is no merge and
no split ("Succession and dissolution"); **the scopes**: `affiliations` sits beside
`community`, neither wider nor narrower ("The scopes"). Register rows
`CLM-affiliation-public-face` and `CLM-affiliation-dissolution` are staged on
CIRISPersist#1143.

**One member is enough (CC 4.4.3.2.8).** "An affiliation may have one member — a
sole practitioner — and holds, processes and licenses under this record's limbs from
its creation; the limbs attach to the record and its subjects, never to a head-count.
Members of an affiliation hold no governance vote unless its charter grants one; the
deciding seats are its officers under its `consensus_protocol`." So founding a
one-person affiliation is allowed and the card offers it: a sole founder with
`founder_only` has a complete charter and may issue licences at once (CC 4.5.12.5:
`founder_only` is "admissible for an affiliation only under the one-voice countersign
rule of CC 4.4.3.2.8"). What a one-voice body may not do alone is act against a member
(CSD-121). The worked world is CC `formal/affiliation/Affiliation.lean`
(`a1_data_regime_at_any_size`, `solo_is_bound_by_the_limbs`, `solo_hires`).

**Every emitted field is a member of one signed record.** The charter is the
affiliation's config record, superseded as a whole (CC 4.4.3.2.8: "DECLARED at
creation"). A card that saved fields one at a time would produce N versions for
one edit and N receipts for one act. A roster or config change is cosigned under
the protocol; a delegated holder never stands in for it (CC 3.3.9).

**Nothing here costs money.** The Portal charged an issuance fee and a bond per
key by tier; that schedule went with the Portal. Founding an affiliation is a
signed row, and the only Sybil cost is the one the Constitution already states
for any community: a quorum of accountable people (CC 3.2 T7).

```yaml csd:states
populated: {tag: "proposed:card_affiliation_charter"}
empty:     {tag: "proposed:txt_charter_none", renders: "This organization has declared nothing beyond the default — one class, rotate-forward, privacy-seeking. That is a complete charter."}
loading:   {renders: "the frame with a progress affordance and NO sentence"}
error:     {tag: "proposed:txt_charter_error", renders: "Couldn't read this organization's charter from this node. This is not a report that it has none."}
```

## 3. Contracts (who)

| What | Route | Owner | State |
|---|---|---|---|
| found an affiliation | `POST /v1/communities` with `tier: affiliations` | CIRISServer | confirmed as a tier label (0.5.225: invitations ride `GroupScope::Affiliations`); the charter step is below |
| write / supersede the charter (typed config record) | none today | CIRISServer | `blocked_by: CIRISServer#649` — the storage side is persist v60 (CIRISPersist#1034: `AffiliationConfig`, declared cohort, V089 CHECK fix); the door is CIRISServer#752 |
| read the charter | none today | CIRISServer | `blocked_by: CIRISServer#649` |
| nest under a parent | charter member `hierarchy` | CIRISPersist | confirmed — typed in `AffiliationConfig` (v60) |
| dissolve (the record's `withdraws`; seats lapse, edges and grants end, custody and licences stand, licences read `lapsed`) | CSD-102's `DELETE /v1/communities/{id}` for the door | CIRISServer; CIRISPersist for the semantics | door confirmed by CSD-102 §3; semantics `blocked_by: CIRISPersist#1143` (`CLM-affiliation-dissolution`) |
| `declared_cohort` set at the found door; one record is one kind | `POST /v1/communities` | CIRISServer; persist `declared_cohort` (v60, #1034) | `blocked_by: CIRISServer#752` (the door takes `tier`, not the record member) |
| the public face: the four Commons-visible things; `cohort_subkind: public`; the `community:listing:v1` row for a non-public affiliation | none | CIRISServer; CIRISPersist | `blocked_by: CIRISPersist#1143` (`CLM-affiliation-public-face`) |
| succession: a successor seat or `dissolves_at`; dissolution at the last seat's lapse with neither | charter member | CIRISPersist | `blocked_by: CIRISPersist#1143` |
| `licence_audiences` validated at the community door | `licence_audience_invalid` | CIRISPersist | confirmed — persist v60 |

## 3a. Topology (CSD/4)

The catalogue entry this card tests on is **T6** (`CIRISServer/FSD/CSD4.md` §2:
"an affiliation, a licensing authority, a delegation chain", `serves: CSD-120–126`).
The block is the card's entry in the server's `requirements.yaml`, which it already
carries for CSD-120; `check_csd4` compares the two. `catalogue_version` is the
client's pin (`packaging/csd4/PIN.md`, 3); the server's catalogue is at 5, and T6
differs between 3 and 5 only in its own `catalogue_version` field.

```yaml csd:tests
CSD-120:
  catalogue_version: 3
  topology: T6
  tests:
    affiliation:
      at: [community.formed, community.member]
    licensing:
      at: [authority.licensing, community.member]
    chain:
      at: [delegation.chain]
```

**What the vocabulary lacks for this card.** T6 builds the affiliation with a lone
founder (`founder_only`), so `community.formed` at the affiliations tier is reachable
today; `authority.licensing` is past the `authority` relation the builder refuses
("a licensing authority affiliation has no route", CSD4.md §5). The charter itself is
a transition the flow writes (no config record, then version 1, then version 2 after
one supersession) and no atom names it: the README's asks list `affiliation.charter.declared`
and `affiliation.charter.superseded` as the two atoms to add, and a cosigned
supersession under the community's count (OPEN, O4) needs T5's `quorum_change` + `cosign` at the
affiliations tier, which no entry builds.

## 4. Flow

Unwritten at `envisioned`. The steps a flow will drive: found with an archetype →
read back the charter → supersede one field → the version increments and the
previous version is still readable → a second person joins and the acceptance row
names the charter version they accepted.

## 5. Acceptance

Unsigned. What this card will not test: the DEK cascade and forward secrecy on
removal (CSD-102's), lawful-access declarations (CC 4.4.3.2.8 D — CSD-130, never
covert, always `hard_case:*`). The public face is this card's (the four things are
members of the record, CC 4.4.3.2.8 "Public face"; `COMMON_CARDS_ANALYSIS.md`).

## 6. Added in CIRISClient: the screen as a function of its inputs (a CSD/5 draft, proposed to CIRISRegistry)

**This section is not part of the vendored card.** Sections 1 to 5 are
CIRISRegistry's, as vendored. This section was written in CIRISClient on
2026-12-21 and is proposed to CIRISRegistry, the card's owner. Until
CIRISRegistry takes it, it is this repo's reading of the card and nothing more,
and where it, or CIRISConstitution at this repo's pin, differs from sections 1
to 5 it says so (6.6) and changes nothing there.

It writes the charter page as the three CSD/5 blocks of `FSD/CSD5.md`: what
the page reads, what it draws in each state, and what a person can do there.
Nothing in `client/` draws this card (the code gap `charter-screen-not-built`
below). CSD-102's page draws one line in its place for an affiliation, the
sentence that the declared record has no route (its instance
`affiliations_terms`, which is CSD-102's and not declared here). So the card
cannot be gated, and the blocks are under draft fences that
`packaging/check_csd5_drafts.py` walks: every state they allow, held to the
laws a gated card is held to. A draft has no TLA+ module and no cases.

**What the walked blocks hold, and what they do not.** The page as section 2
rules it: the charter read, its four states, and the declarations drawn from
it. **They hold no write.** Section 1's acts are four: found (CSD-102's
founding flow with one step more), change the charter, publish the listing,
and dissolve (CSD-102's door). Founding and dissolving are CSD-102's sheets.
Changing the charter is a supersession of the community record, at the pin
the `group:roster` family's `supersede`; its form sends members whose shape is
open (6.7 questions 3 and 4) and a one-officer change is held for a countersign
the card does not draw (6.2). Publishing the listing is ruled by the card at
the found door and signed by a holder the pin names differently. Both are in
6.5, outside the walk, with why. The open questions, each with who decides, are in 6.7.

**What was read, and what was not.** Everything here was read from source:
CIRISServer v0.7.5 (`d8beb4f`), CIRISAgent 3.0.13, CIRISConstitution at this
repo's pin (`6fb9daef`; the vendored registry says `1.0-rc24`) and this repo's
`client/` (`CIRISApp.kt`, `CIRISApiClient.kt`). CIRISRegistry's own tree was
not read; of it, only the copy vendored above. **Nothing was observed on a
running node**: a v0.7.5 node has no affiliation to open this page for (6.1).

### 6.1 The routes

The served routes are CIRISServer v0.7.5's `python/ciris_server/routes.tsv`
(242 routes). None has `charter` or `affiliation` in its path, and CIRISAgent
3.0.13 serves no `/v1/communities` route, so a node with an AI assistant
answers the same.

| What the page does | Route | On CIRISServer v0.7.5 |
|---|---|---|
| read the charter (`charter`) | none | **0.6: pending (CIRISServer)**; section 3 cites CIRISServer#649. The nearest read, `GET /v1/communities/{community_id}`, answers `tier: "community"` and `cohort_scope: "community"` as literals for every room and carries no member of the config record (`room_json`, `src/communities.rs:249-330`, the literals at `:281-282`; `consensus_protocol` at `:284` is the one member it shares with the charter). |
| found an affiliation (CSD-102) | `POST /v1/communities` | Served, for a community room. Any `tier` but `community` is refused 400 `community.tier_unknown`, "Only community rooms can be created." (`src/communities.rs:401-406`), so nothing is founded at `affiliations` and there is no affiliation to open this page for. |
| change the charter (6.5) | none | **0.6: pending (CIRISServer)**; section 3 cites CIRISServer#649 and #752. |
| publish the listing (6.5) | none | **0.6: pending (CIRISServer)**; section 3 cites CIRISPersist#1143. |
| dissolve (CSD-102) | `DELETE /v1/communities/{id}` (`CIRISApiClient.dissolveCommunity`) | Not mounted, not even as a 501 door: a bare 404 (the router, `src/communities.rs:1762-1781`; CSD-102 section 3 says the same). |

### 6.2 What the model says, and what that changes on this page

The cells below are cited from the pinned model, not retyped;
`check_csd_model.py` holds them to `packaging/model/`.

```yaml csd:model
# The charter (CC `formal/STATE_TABLE.tsv`, the governance plane). `declared`: the community record with
# `declared_cohort: affiliations` and its config members, at creation. `superseded`: a `supersedes` of that record,
# by the officers under the consensus protocol. On this page `charter.version` is the count of these.
- var: affiliation.charter
  states: 'declared superseded'
# A change of the charter (6.5): the community record's next version. CC states the record's config members as
# `group:roster`'s body (`formal/derivation/body_text.tsv`), and its withdraw cascades cite CC 4.4.3.12 (dissolution).
- act: 'group:roster supersede'
  roles: 'member'
  policy: 'cosigned'
  confirm: 'false'
# The listing row strangers find a non-public affiliation by (6.5). Its signer is the model's.
- act: 'community:listing attest'
  roles: 'moderate'
  policy: 'selfAct'
  confirm: 'true'
```

* **The charter is the community record, and the record is `group:roster`.**
  CC 4.4.3.12, "The record": "The affiliation's declared config is that
  record's own members", and the record declares its kind in one member,
  `declared_cohort`. Every member section 2 emits is a member of that record,
  as section 2 says ("Every emitted field is a member of one signed record").
  At the pin CC states those members (`declared_cohort`, the limbs,
  `licence_classes` with `legal_weight`, `membership_basis`, `hierarchy`) as
  the body of `group:roster`, "a family's or community's roster version: the
  signed roster record at a version" (CC 3.1.3; the registry's row in
  `client/ceg/namespace_registry.json`; CC `formal/derivation/body_text.tsv`).
  So a change of the charter is `group:roster` `supersede`, the cell above:
  cosigned, one step (`confirm: false`, another supersede undoes it), as
  CSD-100 already reads it for a household. Dissolution is the same family's
  `withdraw`, whose cascades (seats and grants lapse, licences read `lapsed`,
  custody stands) cite CC 4.4.3.12; it is CSD-102's sheet. The cell's
  signer is `member` (source `code-v61`), where CC 4.4.3.12 names the
  officers as the body for every counted act (6.7 question 1).
* **Who changes it, and when it waits.** STATE_TABLE gives `superseded` to
  "officers under consensus_protocol" (`formal/STATE_TABLE.tsv`, the
  `affiliation.charter` rows). CC 4.4.3.12, "One officer": while an
  affiliation has one officer, "any change of its record" and "dissolution"
  each need a countersign by a key outside the officers and are "held until"
  countersigned. The page states no count; the node says what an act needs.
  No read says it today (6.1).
* **The listing's signer is a `moderate` holder.** The cell above, and CC
  3.1.1: "signed by a current `moderate`-holder of the community it names;
  one live row per community". Section 2 says "founder-signed; the founders'
  quorum signs it at the found door" (6.6, item 4).

### 6.3 Notes on the blocks

* **One affiliation.** The page is opened for one affiliation, which is its
  input and not a list it picks from. It reads no circle: it is the
  affiliation's own page.
* **One read.** `charter` is the community record's config members as a
  reader of the page would need them. No server serves it (6.1) and no client
  call makes it, so it is `via: none` and its `kind` is `not_served` on every
  node today: a bare 404 is drawn `not_on_this_node`, never `empty`. The value
  leaves the model when a server serves the read.
* **`populated` and `empty`.** `charter.declared`: the record carries a config
  member beyond `declared_cohort`. Without one, section 2's `empty` sentence is
  drawn: the default (one class, `rotate-forward`, `privacy-seeking`) is a
  complete charter (CC 4.4.3.12, "Mandatory-with-default"). The two limbs a
  value MUST resolve for (classification, retention) and the disclosure
  posture, whose default is `privacy-seeking` (CC 4.4.3.12 A), are drawn as
  rows only under `populated`; under `empty` the sentence says them.
* **What every answer draws.** Whatever the record declares, the page draws
  the affiliation's id, its kind, how it decides (`consensus_protocol`), the
  role term, its succession, what strangers can see, the charter's version and
  the count of members who accepted it. A value with a default is drawn with
  it: an absent `role_term` is the constitutional ceiling (CC 4.4.3.12,
  "Charter defaults"), drawn as the ceiling and never as a number the client
  writes itself.
* **Optional declarations are drawn only when declared.** The archetype, the
  membership basis, the licence classes and "Part of" are each absent until
  declared, and an absent one is not a value the node failed to send. CC
  4.4.3.12 says so of `hierarchy` ("The optional limbs ... are absent until
  declared") and of `licence_classes` ("absent meaning none declared", "Who
  may license"); the default charter is reached with no archetype ("A
  5-person committee sets one field"), and the pin gives `membership_basis`
  no default. `overseen_by` is optional too ("The record MAY carry"). Each is its own
  carried bool. An undeclared charter declares none of them (the second
  `where:`).
* **Succession is one of three lines.** A successor seat, a wind-down date,
  or neither; with neither the page says what the pin says happens: the
  affiliation is dissolved at the instant its last deciding seat lapses
  (CC 4.4.3.12, "Succession and dissolution"; section 2's `select_succession`,
  "and the sheet says so"). The default charter has no succession, so that
  line is drawn under `empty` too.
* **The listing.** `charter.public`: the record is `cohort_subkind: public`.
  `charter.listed`: a live `community:listing` row names it. The two are
  independent in the model: at the pin a public community has its own listing
  row too (CC 3.1.1, `community:listing`), which section 2 says it does not
  need (6.6, item 4).
* **The count.** "N members have accepted this charter" is a Metric, drawn
  only with an answer; not sent is an em dash, never zero. What it counts is
  6.7 question 5.
* **Reading again.** `load` is the page asking when it is opened, not a
  control. `refresh` asks again after any answer.
* **Not modelled.** The dissolve confirm's facts (section 2,
  `dissolution_facts`): they belong to CSD-102's dissolve sheet. The founding
  step (CSD-102's flow). The B to D limbs of CC 4.4.3.12 (compartments, legal
  hold, designated officials, lawful access and the rest) other than "Part
  of": section 2 names none of them, and the card does not rule how they are
  drawn. Who the
  officers are (the public face names their roles; CSD-121 and CSD-103 draw
  the people). Wording, layout, and more than one affiliation at once.

### 6.4 The blocks

```yaml csd:code_gaps
- id: charter-screen-not-built
  card: 'a page of one affiliation''s charter: it reads the community record''s declared config and draws its declarations, its succession, its public face, its version and who accepted it'
  code: 'no screen draws this card and no client call reads the charter, so the draft''s read `charter` is `via: none` and carries `kind = not_served` for every node there is today: CIRISApp.kt declares LayerAffiliations and AffiliationsRoster (CSD-102''s hub and CSD-103''s roster) and no AffiliationCharter'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_until: 'AffiliationCharter'
  blocked_on: 'CIRISServer#649 (as section 3 cites it: no route reads or writes the charter); and no node founds an affiliation (CIRISServer v0.7.5, community.tier_unknown)'
```

```yaml csd5-draft:inputs
reads:
  # The charter: the community record's config members (6.1, 6.3). No server serves this read and no client call
  # makes it. `shown`: the node answered with the record. `refused`: a refusal by its reason id. `not_served`: a 404
  # with no reason id, a node without the route, which is every node today (6.1).
  charter:
    via: none
    gap: charter-screen-not-built
    of: []
    carries:
      kind:       {type: enum, values: [shown, refused, not_served], keyed_on: reason_id}
      # The record carries a config member beyond `declared_cohort` (section 2's `populated`; without one, `empty`).
      declared:   {type: bool, facet: data}
      # Each optional declaration, sent only where the record declares it (CC 4.4.3.12).
      archetype:  {type: bool, facet: data}
      basis:      {type: bool, facet: data}
      classes:    {type: bool, facet: data}
      part_of:    {type: bool, facet: data}
      # The charter's succession: a successor seat, a wind-down date, or neither (CC 4.4.3.12).
      succession: {type: enum, values: [none, successor_seat, dissolves_at]}
      # `cohort_subkind: public`, and a live `community:listing` row naming the affiliation. Independent (6.3).
      public:     {type: bool, facet: data}
      listed:     {type: bool, facet: data}
    where:
      # Nothing of a record rests where no record was read.
      - "charter.kind = shown or (not charter.declared and not charter.public and not charter.listed)"
      # An undeclared charter declares none of the optional members and no succession.
      - "charter.declared or (not charter.archetype and not charter.basis and not charter.classes and not charter.part_of and charter.succession = none)"
defs:
  charter_shown: "charter = ok and charter.kind = shown"
  populated:     "charter_shown and charter.declared"
```

```yaml csd5-draft:view
flow: affiliation_charter
kotlin: []
instances:
  - {id: page, primitive: CardShell}
  # The charter's one block. Section 2's sentences are `empty` and `error`; `loading` draws the frame and no sentence.
  - id: charter
    primitive: StateBlock
    of: charter
    states:
      idle:             "charter = idle"
      loading:          "charter = pending"
      error:            "charter = failed"
      refused:          "charter = ok and charter.kind = refused"
      not_on_this_node: "charter = ok and charter.kind = not_served"
      empty:            "charter_shown and not charter.declared"
      populated:        populated
  # Drawn for every record: the id licences are signed as, the kind (`declared_cohort`, read-only), how it decides,
  # the role term (the declared one, or the constitutional ceiling), what strangers can see, the version and who
  # changed it last, and the count of members who accepted it.
  - {id: affiliation_id, primitive: FieldRow, of: charter, present: charter_shown}
  - {id: kind, primitive: FieldRow, of: charter, present: charter_shown}
  - {id: decides, primitive: FieldRow, of: charter, present: charter_shown}
  - {id: role_term, primitive: FieldRow, of: charter, present: charter_shown}
  - {id: public_face, primitive: FieldRow, of: charter, present: charter_shown}
  - {id: version, primitive: FieldRow, of: charter, present: charter_shown}
  - {id: accepted, primitive: Metric, of: charter, present: charter_shown, shown: charter_shown}
  # The mandatory limbs, drawn as rows when the record declares beyond the default (under `empty` the sentence says them).
  - {id: classification, primitive: FieldRow, of: charter, present: populated}
  - {id: retention, primitive: FieldRow, of: charter, present: populated}
  - {id: disclosure, primitive: FieldRow, of: charter, present: populated}
  # The optional declarations, each only where declared.
  - {id: archetype, primitive: FieldRow, of: charter, present: "populated and charter.archetype"}
  - {id: basis, primitive: FieldRow, of: charter, present: "populated and charter.basis"}
  - {id: licence_classes, primitive: FieldRow, of: charter, present: "populated and charter.classes"}
  - {id: part_of, primitive: FieldRow, of: charter, present: "populated and charter.part_of"}
  # Succession: exactly one of three lines.
  - {id: successor, primitive: FieldRow, of: charter, present: "charter_shown and charter.succession = successor_seat"}
  - {id: dissolves_at, primitive: FieldRow, of: charter, present: "charter_shown and charter.succession = dissolves_at"}
  - {id: no_succession, primitive: FieldRow, of: charter, present: "charter_shown and charter.succession = none"}
  # The listing: that the record is public, and since when a listing row names it.
  - {id: public, primitive: FieldRow, of: charter, present: "charter_shown and charter.public"}
  - {id: listed_since, primitive: FieldRow, of: charter, present: "charter_shown and charter.listed"}
```

```yaml csd5-draft:acts
acts:
  # The page asks on its own when it is opened. The model writes that as a press; it is not a control.
  - {id: load, present: "charter = idle", effect: [{ask: charter}]}
  # Asks again after any answer, so an error or a refusal is never a dead end.
  - {id: refresh, present: "charter in [ok, failed]", effect: [{ask: charter}]}
```

### 6.5 What the walked blocks leave out

The fence below is a plain draft: no check reads it. It holds the two writes
section 1 gives this page, each with why it is outside the walk.

```yaml csd5-draft
# 1. Changing the charter. Section 2: "a change is a supersession of the record, never an edit"; the whole record is
#    superseded at once ("Every emitted field is a member of one signed record"). The row is the community record's
#    next version, `group:roster` `supersede` at the affiliation (6.2), whose pinned cell is `confirm: false`: one
#    step, no sheet in front. It is left out of the walk for three reasons, none of them a missing cell. (a) What it
#    sends is open: section 2's `licence_audiences` and "Part of" are not the pin's `licence_classes` and
#    `overseen_by`/`hierarchy` (6.7, questions 3 and 4), so `sends:` cannot be settled. (b) CC 4.4.3.12 makes it a
#    counted act of the officers, held for an outside countersign while there is one officer; the card rules no held
#    state and no countersign on this page, and the cell's signer (`member`) is not the officers (6.7, question 1).
#    (c) No server serves the door (section 3: CIRISServer#649, #752; 6.1). Its form would be section 2's emitted
#    members, opened from the populated or empty charter, with the archetype pre-filling the rest and `custom`
#    opening the matrix. What moves it into the walk: (a) and (b) settled, and the door served.
writes:
  change_charter: {sends: [archetype, basis, classification, retention, disclosure, decides, role_term, licence_classes, part_of, succession], row: {family: "group:roster", verb: supersede, scope: affiliations}, entered_at: affiliations, confirm: false}
# 2. Publishing the listing (section 2's `btn_publish_listing`). The cell is pinned (6.2: `community:listing` attest,
#    a `moderate` holder, `confirm: true`, `when: always`), so it would be issued from the confirm of a sheet. It is
#    left out because the card does not settle where it is pressed: section 2 has "the founders' quorum signs it at
#    the found door", which is CSD-102's founding flow and not this page, while the pin says one live row,
#    signed by a current `moderate` holder, and that a non-public affiliation "carries" one (6.6, item 4; 6.7,
#    question 2). No server serves it either (6.1).
  publish_listing: {sends: [], row: {family: "community:listing", verb: attest, scope: federation}, entered_at: affiliations, confirm: true}
```

### 6.6 Where this section and sections 1 to 5 differ

Sections 1 to 5 were written against CC rc12 (the `Vendored from` line) and an
earlier server. Each item gives what they say, what was read at this repo's
pin or in CIRISServer v0.7.5, and what the draft does. Nothing in sections 1
to 5 is changed: they are CIRISRegistry's. Where they disagree with
CIRISConstitution at the pin, the model wins in this section (`AGENTS.md`),
the item gives the vendored wording and the pin's with its CC cite, and the
change is proposed to CIRISRegistry, the card's owner, in one issue that carries
every item below (CIRISRegistry#155). Where they disagree
with something else (the server, this repo's shell, the tag grammar), the item
records it. Where the pin and another source disagree (persist v60), neither
is picked: both are recorded and the question is in 6.7 for
CIRISConstitution.

1. **Section numbers (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** "CC 4.4.3.2.8", throughout sections 1, 2 and 5, is
   CC 4.4.3.12 at the pin. Section 2's "(CC 2.1; CC 4.4.3.2.1; CC 4.4.3.3)",
   for the scope that shares the community crypto tier and feed band, reads
   at the pin "(CC 2.1; CC 4.4.3.4, the crypto tier; CC 4.4.3.12)". Section
   1's quotation of CC 4.5.12.5, "the one-voice countersign rule of
   CC 4.4.3.2.8", names CC 4.4.3.12 at the pin. This section cites the pin's
   numbers throughout.
2. **The licence classes (card vs CC at the pin and persist v60; left as vendored, open, proposed to CIRISRegistry).** Section 2's
   `list_licence_audiences` calls the member `licence_audiences`, each class
   with the `cohort_scope` its licence is placed at (persist v60). The pin:
   "The declaration is carried on the signed community record beside
   `declared_cohort` as `licence_classes`, a list of the class names the
   authority issues under, each with its `legal_weight` stated true or false"
   (CC 4.4.3.12, "Who may license"), and the scope per class is the
   authority's declared choice in the charter (CC 2.4.1.3,
   `CLM-licence-audience`); persist v60 carries both as
   `affiliation_config.licence_audiences`, a shape the pin does not name. The
   line proposed to CIRISRegistry names both. The draft draws the declared
   classes as one row (`licence_classes`) and models neither shape (6.7,
   question 3).
3. **A term past the charter's `role_term` (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Section 2's `select_role_term`:
   "an edge past it is refused `federation_delegation_term_required`
   (`over_role_term`)". The pin: "An edge with no term, or a term past the
   365-day ceiling, is refused `delegation_term_required`; one within the
   ceiling but past the charter's `role_term` concludes nothing" (CC 4.4.3.12
   C). The draft draws the term and says nothing of the door (CSD-121 6.6
   item 3 records the same).
4. **The listing (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Section 2's `btn_publish_listing`: "founder-signed; the
   founders' quorum signs it at the found door", and "a public affiliation
   needs none"; its `txt_listing_row`: "absent for a `public` affiliation,
   which is the listing". The pin: the row is "signed by a current
   `moderate`-holder of the community it names; one live row per community"
   (CC 3.1.1, `community:listing`; the cell in 6.2), and a public community
   has its own listing row, "A public community's own discovery row", the
   same family (CC 3.1.1; CC 4.4.3.4, the public room). Where the card offers
   it, and whether a non-public affiliation may be unlisted, stays open (6.7,
   question 2). The draft keeps `public` and `listed` independent and leaves
   publishing out (6.5).
5. **"Part of" (card vs CC at the pin; left as vendored, open, proposed to CIRISRegistry).** Section 2's `parent_affiliation`
   ("nests this affiliation under a parent ... replaces parent_org_id")
   cites `hierarchy`, which at the pin "may nest federated sub-affiliations"
   (CC 4.4.3.12 C): true. The pin's record may also carry `overseen_by`, "one
   group id: the body that conferred or oversees the affiliation" (CC
   4.4.3.12, "The record"), which section 2 (the `parent_affiliation` line
   and its paragraph on "The record") does not name. The draft draws one
   "Part of" row and does not say which member it is (6.7, question 4).
6. **Dissolution (card vs the server, and card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** *The server:* section 3 makes CSD-102's
   `DELETE /v1/communities/{id}` the door and says "door confirmed by CSD-102
   §3"; v0.7.5 mounts no such route, not even as a 501 door, so it is a bare
   404 (`src/communities.rs:1762-1781`, 6.1), and CSD-102 §3 says the same.
   *The pin:* section 2's `dissolution_facts` says "this is a `withdraws` of
   the record", and its paragraph "dissolution is the record's `withdraws`".
   At the pin dissolution "reads as the `withdraws` of its record at the
   dissolution instant. It is a verdict of every reader's fold" (CC
   4.4.3.12, "What dissolution ends"), and among what it ends, a dissolved
   authority's own `trust:accepts:v1` edges end, which section 2 does not
   list. It is a counted act of the officers, held for an outside countersign
   while there is one officer (CC 4.4.3.12, "One officer"). The model's row is
   `group:roster` `withdraw`, whose cascades cite CC 4.4.3.12 (6.2; item 14).
   CSD-102 draws the dissolve sheet; section 2's `dissolution_facts` are that
   sheet's (6.7, question 6).
7. **The `community:listing` field held out of `csd:shows` (a vendoring step; left as vendored).** The vendoring
   note above says the pinned registry does not carry `community:listing`.
   The registry pinned now (`client/ceg/namespace_registry.json`,
   `cc_version: 1.0-rc24`) does carry it (`prefix: community:listing`,
   reserved). The note's condition for moving it back is met; moving it is a
   vendoring step and is not made here.
8. **The acceptance count (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Section 4's flow ends "a second person joins and
   the acceptance row names the charter version they accepted". At the pin a
   `membership:acceptance` names the proposal it answers (`refs.answers`) and
   restates the role offered (CC 3.1.3.2, `membership:{stage}`); no member of
   it names a charter version. The step proposed to CIRISRegistry: "a second
   person joins and accepts". Section 2's `txt_acceptance_count`, "their
   acceptance row is the evidence", has the same gap: what the count counts
   is 6.7 question 5.
9. **Placement (card vs this repo's shell; left as vendored, proposed to CIRISRegistry).** Section 2 places the page at "Communities and Businesses ›
   Rules". That was the grid, which was deleted in phase 2 of
   CIRISClient#547 (CSD-149 §2.11). Under the destinations shell a card with
   no screen yet "is placed by its own card under §2.2 to §2.6" (CSD-149
   §2.7), so the affiliation's own page is for this card's owner to place
   under those rules, with CSD-102.
10. **The tags (card vs the tag grammar; left as vendored, CIRISRegistry's to change).** Section 2 and its `csd:states` propose tags in the older
    naming, several under prefixes no primitive owns (`select`, `list`;
    `input`, `sheet` and `card` are owned, by Field, ConfirmSheet and
    CardShell). The draft's tags are derived from its instances
    on the surface `affiliation_charter` (`FSD/CSD5.md`, the tag grammar):
    `state_affiliation_charter_charter` for the four states (and `refused`,
    `not_on_this_node`), `txt_affiliation_charter_<id>` for each row, and
    `stat_affiliation_charter_accepted` for the count. The `tag:` lines of
    section 2 are CIRISRegistry's to change.
11. **`ciris-canonical` (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Section 1: "The root community `ciris-canonical`,
    founded by the holders of the genesis bundle in force ... is the
    affiliation whose licences are `licensure:ciris-canonical:v1` (CSD-122)
    ... It is the shipped default root, never a different kind of thing."
    Section 2 uses `ciris-canonical` as an affiliation's id: the
    `txt_affiliation_id` example (`"ciris-canonical"`, rendered "Licences you
    issue are signed as licensure:ciris-canonical:v1"), the
    `txt_public_face` example ("ciris-canonical", "officers: N founders (the
    holders of the genesis bundle in force)"), and the
    `select_consensus_protocol` line ("ciris-canonical's birth counts at a
    strict majority of the genesis bundle's holders"). The pin:
    "`ciris-canonical` is a name and no id: it names an `infrastructure` room
    with a derived id, founded after the genesis by a birth row its founders
    sign", the accord's holders, each signing it once (CC 3.2, the worked
    example and "The root is the bundle's lineage"; CC 3.1.3.2, "Founding";
    `CLM-canonical-founders-accord`); "the room is no root and no part of the
    pin" (CC 3.2); the shipped default root is the accord's bundle, not a
    community (CC 3.2, "Default trust, not forced root"); a room's name is a
    label and never its id (CC 3.2); and "The organisation that operates the
    canonical services is one such affiliation and uses the same rows" (CC
    3.3.9), which is not the room. So an affiliation's id is its
    `community_key_id` and its licences are signed as
    `licensure:{community_key_id}:v1`; the public face's officers are
    "officers' roles". Section 1's sentence that the room's birth record is
    not in v62's genesis bundle agrees with the pin. Which `authority_id`
    CIRIS's licences carry is CSD-122's (6.7, question 7).
12. **What one officer may do (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Section 1: a sole founder with
    `founder_only` "may issue licences at once", and what a one-voice body
    may not do alone "is act against a member (CSD-121)". The pin: an
    affiliation "licenses once it can confer a `license` seat" (CC 4.4.3.12,
    "One member is enough"); a one-officer body may alone admit a member and
    lay its own role down, and nothing else: every other counted act (an act
    against a member, an officer's appointment or removal, any change of its
    record, a `license` seat's conferral or withdrawal, an onward acceptance
    edge, dissolution) "is held until it is countersigned" by a key outside
    the officers, and one whose record names no designated official and no
    `overseen_by` "admits members and does nothing else" (CC 4.4.3.12, "One
    officer"). So a sole founder does not issue licences at once (CSD-121,
    CSD-122). The draft rules no held state on this page (6.7, question 1).
13. **The Sybil cost (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Section 1: "the only Sybil cost is the one the
    Constitution already states for any community: a quorum of accountable
    people (CC 3.2 T7)." At the pin T7 is the liveness rule of an
    `infrastructure` room's own roster (CC 3.2, T7 "Scope"), and an
    affiliation may have one member. What holds one voice back is not a
    price: in a community one voice never decides who is in a room (CC
    4.5.13, "The floor of two voices"), and a one-officer affiliation's acts
    beyond admission wait for an outside countersign (CC 4.4.3.12, "One
    officer"). Section 1's "no fee" is unchanged by the pin.
14. **The record's family (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Sections 1 to 3 name no family for the charter
    (section 3: "write / supersede the charter (typed config record)",
    "dissolve (the record's `withdraws` ...)"). At the pin CC states the
    record's config members (`declared_cohort`, the limbs, `licence_classes`)
    as the body of `group:roster`, the community's signed roster record (CC
    3.1.3; CC's `formal/derivation/body_text.tsv`), so a charter change is
    that family's `supersede` and dissolution its `withdraw` (6.2). The draft
    cites both cells.
15. **"this node" in a sentence a person reads (vendored wording vs this repo's person-words rule; left as vendored, proposed to CIRISRegistry).** Section 2's `csd:states`
    `error` sentence: "Couldn't read this organization's charter from this
    node. This is not a report that it has none." That block is part of the
    vendored text: it is in CIRISRegistry's copy at `14fbcd0`, section 2, and
    the `Vendored from` line names no change to it, so it is left as
    vendored. What a person reads says
    "this device", not "node" (this repo's word rule). The sentence proposed
    to CIRISRegistry: "Couldn't read this organization's charter from this
    device. This is not a report that it has none." The draft's `error` state
    is that sentence's (6.4), and this repo draws it with "this device".
16. **The quotations in section 1 (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Section 1 quotes CC as "through one
    declared config record … visible to members on joining — there are no
    undeclared institutional powers." The pin's sentence: "config record.
    Everything in that record is DECLARED at creation and visible to members
    on joining. There are no undeclared institutional powers." (CC
    4.4.3.12). Section 1's quotation of "One member is enough" ("An
    affiliation may have one member — a sole practitioner — and holds,
    processes and licenses under this record's limbs from its creation; the
    limbs attach to the record and its subjects, never to a head-count.
    Members of an affiliation hold no governance vote unless its charter
    grants one; the deciding seats are its officers under its
    `consensus_protocol`.") is rc12's. The pin's: "An affiliation may have
    one member, a sole practitioner. Its data limbs bind it from its
    creation, and it licenses once it can confer a `license` seat (One
    officer, below). The limbs attach to the record and its subjects, never
    to a head-count." and "Members of an affiliation hold no governance vote
    unless its charter grants one. The deciding seats are its officers:
    members seated with `role: officer`." (CC 4.4.3.12). Item 12 is what
    that changes.
17. **How the organization decides (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Section 2's
    `select_consensus_protocol`: example "strict majority of the founders
    (2·yes > N)", "the full range of persist's quorum models", and "the same
    rule signs a licence, a role, a charter change". At the pin the field
    takes the closed vocabulary of CC 3.3.4 (CC 4.5.12.5 names it; a value
    such as `majority`), and the officers under it are the body for every
    counted act of an affiliation, a licence seat, a role and a charter
    change among them (CC 4.4.3.12, "One member is enough"); with one
    officer, every act but admission is held for an outside countersign (CC
    4.4.3.12, "One officer"; item 12). The draft draws the protocol as one
    row (`decides`) and states no count: the node says what an act needs
    (6.2).
18. **Succession (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Section 2's `select_succession`: with neither a
    successor seat nor a wind-down date, "the affiliation is dissolved the
    instant its last seat lapses". The pin's "Succession and dissolution"
    (CC 4.4.3.12) dissolves it when its last *deciding* seat lapses, as the
    same line's own label says ("If the last deciding seat lapses"). The
    draft's `no_succession` line is the pin's (6.3).
19. **The found door on v0.7.5 (card vs the server; left as vendored).** Section 3: founding is
    `POST /v1/communities` with `tier: affiliations`, "confirmed as a tier
    label (0.5.225 ...)". v0.7.5 refuses any `tier` but `community` with 400
    `community.tier_unknown`, "Only community rooms can be created."
    (`src/communities.rs:401-406`, 6.1), so no v0.7.5 node founds an
    affiliation. Section 3 is left; the code gap `charter-screen-not-built`
    names it as a blocker.

### 6.7 Open questions

Each stays open until the one named settles it. The draft takes no side.

1. **Who signs a change of the record, and what the page draws while it
   waits.** The pinned cell is `group:roster` `supersede`, `confirm: false`,
   cosigned, signer `member` (source `code-v61`); CC 4.4.3.12 makes every
   counted act of an affiliation its officers' under its protocol, and holds
   a one-officer change for an outside countersign (6.2). The model and the
   cell's source disagree on the signer; neither is picked. Decides:
   CIRISConstitution (the signer); CIRISRegistry (whether this page draws the
   held change and its countersign, or CSD-121 does).
2. **Where the listing is published**: at the found door (CSD-102's flow) or
   from this page, by its `moderate` holder (the pin); and whether a
   non-public affiliation may be unlisted at all, when the pin says it
   "carries" one. Decides: CIRISConstitution for the obligation;
   CIRISRegistry for where the card offers it.
3. **The shape of the licence-class declaration**: `licence_audiences` with a
   scope per class (persist v60) or `licence_classes` with `legal_weight`
   (CC 4.4.3.12) plus the per-class scope of CC 2.4.1.3. Decides:
   CIRISConstitution and CIRISPersist.
4. **Which member "Part of" is**: `overseen_by` (the record) or a parent edge
   of `hierarchy`. Decides: CIRISConstitution; CIRISRegistry for the card's
   word.
5. **What "accepted this charter" counts**, when no acceptance row names a
   charter version at the pin: the members admitted under the current
   version, all members, or a row that does not exist yet. Decides:
   CIRISConstitution for the row; CIRISRegistry for the line.
6. **Which card draws an affiliation's dissolve sheet**, with the facts
   section 2 gives and the countersign a one-officer body needs. CSD-102
   draws a dissolve sheet for every community today. Decides: CIRISRegistry
   for this card; this repo's owner for CSD-102.
7. **Which `authority_id` CIRIS's licences carry**, now that `ciris-canonical`
   is an `infrastructure` room and no id, and the affiliation that operates
   the canonical services is another body (6.6, item 11). Decides:
   CIRISConstitution; CSD-122 (CIRISRegistry) for the card.
