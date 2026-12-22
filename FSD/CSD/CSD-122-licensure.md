# CSD-122 — Licensure (any authority, under its own key, says who may practise)

**CSD**: CSD-122 · **Standard**: CSD/3 (`CIRISClient/CSD.md`) + CSD/4 (`CIRISServer/FSD/CSD4.md`, catalogue entry T6, `csd:tests` in §3a); a CSD5 draft in §6, walked by `check_csd5_drafts.py` · **Origin**: the registry fold, FSD-005; CIRISRegistry#139
**Flow**: unwritten
**Reads with**: CSD-120 (the authority is an affiliation), CSD-124 (a `license`-scoped delegate issues on its behalf; the worked chain to `ciris-canonical` is there), CSD-123 (the recognition that sits beside a licence), CSD-052 (the attestation ladder — not this), `COMMON_CARDS_ANALYSIS.md` (KEEP)
**Vendored from**: CIRISRegistry `FSD/CSD/CSD-122-licensure.md`, branch `fold/org-as-affiliation`, commit `14fbcd0`. **Sections 1 to 5 are the vendored card.** Changes to them here are mechanical only: this line, `registry_sha256` re-pinned from `d58715660…` (CC rc12) to this repo's vendored rc6 registry (the re-pin step moves it with the registry; on 2026-12-21 the hash in the card is the vendored registry's, which says `1.0-rc24`), and the `csd:surface` fence relabelled plain `yaml` because the checker refuses a `proposed:` screen (CSD-108's precedent). Also: the `csd:tests` fence relabelled plain `yaml` until CIRISServer's `requirements.yaml` carries this card (`evidence/blocked_upstream.tsv`). **Section 6 is not vendored.** It was written in CIRISClient on 2026-12-21: a CSD/5 draft of this page, with its own `csd:model` and `csd:code_gaps` blocks. It is not in CIRISRegistry's copy and is proposed to CIRISRegistry, the card's owner. The clause of the header line above that names the draft was added with it. Where section 6 differs from sections 1 to 5 it says so (6.6) and leaves them as vendored.

```yaml csd:stage
stage: envisioned
owner: CIRISRegistry
```

## 1. Mission (why)

**An authority — an organization or a single key — can issue a licence to a
subject, put it on probation or restrict it, suspend and reinstate it, revoke it,
record that it lapsed, and attach the duties that come with it; a subject can
see every licence held under every authority with every live status; and a
reader anywhere can look a key up and get the status set, never a blended
scalar.** Serves **Fidelity** and **Justice**, on CC 2.4.1.2.1 and 3.1.1:
`licensure:{authority_id}` is open-emitter — "anyone may be an authority under
their own key" — and `suspended` is reversible while `revoked` is terminal, "a
status a consumer MUST NOT infer from the other."

**Nobody sells a licence, and CIRIS least of all.** The Portal issued CIRIS
licences for a fee by tier (Community, Professional, Enterprise, Safety-Critical)
through Stripe; CIRIS sells no licences and portal.ciris.ai is decommissioned. The
Portal screens this card stood in for — `RegisterPartner`'s licence half, `RevokeEntity(license)`,
`ListExpiringLicenses` — are **retired, not migrated**. The model is fully
decentralised: anyone can be their own licensor; it only matters who trusts
them. A reader chooses how it trusts through its own **Who I trust** set
(CC 4.4.3.8 "Who I trust"): the shipped root is one default,
removable entry in that set, which is how the accord's own licences work out of
the box and why the root is never the only trust knob.

**A CIRIS licence is a row under the root community (CC 2.4.1.2.1, 3.3.9,
4.4.3.4.3).** The CIRIS L3C licensing authority
is the root community `ciris-canonical`'s authority set. The accord itself
signs no licence: CC 4.2.1, "accord keys cannot sign grants or licenses"; its
signatures are valid only on the enumeration (halts, lifecycle, re-bind,
bundles). Holders signing `ciris-canonical`'s rows act as its **founders**, not
with accord authority: the accord's powers are closed (CC 4.2.1, restated at CC
3.2). The count is the community's `consensus_protocol`, `quorum:M/N` over the
founders, with M their strict majority (CC 3.2, CC 4.4.3.18; any other M is
refused at founding and at a supersedes,
`federation_community_consensus_protocol_violation`). A licence is issued by the
authority's own authority set (CC 2.4.1.3) and reviewed by it (CC 4.5.4). (O10,
answered: CIRISConstitution's reading, relayed 2026-11-21 (rc22 `3004759`).) Say "the founders of `ciris-canonical`, at its quorum", never
"the accord". `ciris-canonical` is founded by the holders of the genesis bundle in force,
every founder signing its founding record (CEREMONY step 10; CC 3.2,
`CLM-canonical-founders-accord`). So the dimension is
**`licensure:ciris-canonical:v1`** — the root community's `community_key_id`,
NOT `licensure:humanity-accord:v1`: the accord is the genesis bundle's lineage and
the halt, not a licensor; its witnessing (transparency services) is off at
genesis, with no witness members (Eric's ruling, SCITT; CC `7beaf20`). The row is a **cosigned row** admitted under the
cosigned-row rule (CC 2.1: "the family declares its `consensus_protocol`
source … for `licensure:{community_key_id}` the authority named in the
dimension") at its signed `asserted_at`, cosigned by that community's quorum
(its birth counts at a strict majority of the bundle's holders, 2·yes > N;
the count for its later acts, a licence among them, is OPEN —
CIRISConstitution + persist, O4) **or** signed by a key
holding a plain `license`-scoped `delegates_to` from `ciris-canonical`, itself
cosigned under that quorum (CC 2.4.1.2.1, 3.3.9, 4.4.3.4.3). **There is no
`infra:license` and there must be none**: `license` is an agency scope in the
CC 4.4.3.4.3 table, and a node key (identity_type ⊇ node) may carry only
`infra:*` scopes, so a licence can never be issued by an install. The `license`
delegation is an ordinary cosigned row the reader walks, never a member of the
genesis bundle (on v62 `ceg-genesis-bundle/2` names the holders' and seats'
key records, the seat bindings, the holders, `serve_nodes` and a charter, and
nothing else is a root; the trust-root community's birth record is not in it —
Verify `genesis.rs:1-11`; CEREMONY step 10).

**Any affiliation is its own licensor, on the same rule.** A state board, a
clinic, a guild issues `licensure:{its community_key_id}:v1` cosigned under its
own `consensus_protocol` (CC 2.4.1.2.1: "Anyone"). **A community may
license too** (CC 4.4.3.2.8 "Who may license"): "Anyone may be an authority under
their own key, a community included; the licence classes an authority issues are its
charter's declaration, and a community whose charter declares a class with legal
weight has taken on the affiliation's duties for it — the data limbs of this record
bind the issuer of such a licence whatever its `declared_cohort` says." So the issuing
side of this card is offered to every community, and a class with legal weight brings
CSD-120's limbs (and CSD-132's records duties) with it. A Sovereign key scoring
`licensure:CA_medical_board` is wire-identical to a steward scoring it
(CC 4.4.4).

**The reader half: a licence is honoured iff the reader's own Who-I-trust walk
reaches its authority for its class (CC 4.4.3.8 "Who I trust").** The
reader's trust set is its OWN `delegates_to(reader → authority)` rows bearing
`trust:accepts:v1`, which it signs, adds and removes freely; the shipped root is
one such entry, written at first run. Each entry names the authority **as a
licensor** (every class its charter declares) or **for a class set** (medical,
legal, financial: the classes listed on the edge and no other), and **how far**
(`trust_depth`: `0` honours that authority's own licences; `n` honours, within
the five-hop cap, the licensors that authority itself trusts for the class, `n`
more hops — licensors of licensors, which is a walk over the authorities' own
acceptance edges, NOT a `license`-scoped delegation chain, which only conveys
issuing under one authority). The reader honours a `licensure:{authority_id}:v1`
row iff its breadth-first walk from its own edges reaches the issuing authority
for the row's class and that authority's charter declares the class; at each hop
the depth is the lesser and the classes the intersection, so the walk only
narrows. A licence confers no trust; removing an entry removes exactly what
reached through it; an empty set honours nothing. The proofs are CC
`formal/trust_set/TrustSet.lean`: `no_trust_without_my_edge`,
`empty_set_honours_nothing`, `licence_confers_no_trust`, `removal_only_removes`,
`reaches_mono_budget`. A licence that fails the walk is **read, not refused**:
`licence_issuer_not_trusted` or `licence_class_not_trusted`, and the card says
which. The wire members `trust_classes` and `trust_depth` ride inside the reader's
own signature on the edge (CIRISPersist#1142: refusals
`trust_accepts_classes_malformed`, `trust_accepts_depth_out_of_range`). The
reader's surface for the set is the Who-I-trust extension of CSD-105
(`COMMON_CARDS_ANALYSIS.md`); this card only shows the verdict and which entry
carried it.

**A licence does not chain.** Holding one confers no power to issue one. The only
way a key other than the authority issues `licensure:A` is a `license`-scoped
delegation from A (CSD-124), refused at admission otherwise
(`licensure_delegator_not_authority`). The card never offers "delegate this
licence"; it offers "delegate the right to issue".

**The authority of an organization is its affiliation id** (CC 3.3.9:
"a partner is `licensure:{community_key_id}:v1` with `partner_role:{role}` for
the tier and `duty:{kind}` for obligations"). The Portal's `license_type` enum
is gone from the wire: the practised domain is the authority, the obligations are
`duty:{kind}`, and the typed licence payload persist v60 carries
(`partner_record` as an envelope member on the `licensure:` row, with the
`revision` anti-rollback against the authority's own held licences) replaces the
Portal's `PartnerRecord`.

## 2. Surface (what)

```yaml
# csd:surface once the screen is declared in CIRISApp.kt
surface: proposed:licensure
screen: proposed:Licensure
```

Placement: Communities and Businesses › Rules for the issuing side (an
affiliation's licences), and My things › Devices & keys for the holding side (my
licences). (Proposed on the grid; to be re-placed by CSD-149 §2.7 when built.) One screen, two scopes.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "licensure:{authority_id}"
    bind: {authority_id: ciris-canonical}
    use: emit
    type: "enum[issued,probation,restricted,suspended,revoked,lapsed,surrendered,reduced]"
    example: "issued"
    renders: "one row per (subject, authority, status): 'Issued by ciris-canonical on {when}, until {valid_until}'; several statuses may be live at once and each is its own row; the bind is the worked example (a CIRIS licence), any affiliation's id goes in its place"
    tag: "proposed:row_licence_*"
    assert:
      one_of: {"proposed:row_licence_*": [issued, probation, restricted, suspended, revoked, lapsed, surrendered, reduced]}
  - ceg: x_private:licence_status_set
    use: display-only
    type: "list[string]"
    example: ["issued", "probation"]
    renders: "'Standing: issued, on probation' — the SET, composed (persist `licensure::status_set_for`); never 'active' as a scalar; `revoked` present ⇒ terminal, shown first"
    tag: "proposed:txt_licence_standing_*"
  - ceg: x_private:authority_id
    use: display-only
    type: string
    example: "ciris-canonical"
    renders: "'Authority' — the affiliation (named) or the key; the licence's provenance (CC 2.4.1.2.1); for ciris-canonical the card says 'the root community, founded by the holders of the genesis in force' (dropping 'accord' if O10 rules the founder role separate) and nothing grander"
    tag: "proposed:txt_licence_authority_*"
  - ceg: x_private:cosigned_under
    use: display-only
    type: string
    example: "strict majority of the founders (m of N, as the node reports) — 2 founders signed"
    renders: "'Signed by' — the scrub set that met the authority's protocol at asserted_at (persist v60: the full scrub set ∩ the roster at the instant, evaluated under the community's own protocol); one member's signature alone reads 'testimony, not a licence'"
    tag: "proposed:txt_licence_cosigned_*"
  - ceg: x_private:issued_under_delegation
    use: display-only
    type: string
    example: "att-7f3a…"
    renders: "'Issued by {key}, under a licence-scoped delegation from {authority}' when the issuer is not the authority; the delegation's receipt opens (CSD-124)"
    tag: "proposed:txt_licence_issued_under_*"
  - ceg: x_private:asserted_at
    use: display-only
    type: timestamp
    example: "2026-10-28T09:00:00Z"
    renders: "'As of' — authority is judged at the row's signed asserted_at (CC 2.4.1.2.1 'Authority is judged at issuance'; persist v60); a later withdrawal of the issuer's delegation stops future issuance and does not reclassify this row; a row signed more than 72 h ago whose standing no longer holds at receipt is `asserted_at_stale`, shown as refused"
    tag: "proposed:txt_licence_as_of_*"
  - ceg: "duty:{kind}"
    bind: {kind: inform}
    use: emit
    type: "list[string]"
    example: ["inform", "review_policy"]
    renders: "'Comes with' — the duties attached (ODRL kinds: compensate, attribute, inform, obtain_consent, ensure_exclusivity, delete, next_policy, anonymize, review_policy); supervision-required becomes `duty:review_policy` with the supervisor named"
    tag: "proposed:list_licence_duties_*"
  - ceg: x_private:valid_until
    use: emit
    type: timestamp
    example: "2027-10-01T00:00:00Z"
    renders: "'Until' on the row; past it, the row is not live (CC 2.1) and the card says 'expired' — NOT `lapsed`, which only the authority can say"
    tag: "proposed:txt_licence_until_*"
  - ceg: x_private:reinstate
    use: emit
    type: bool
    example: true
    renders: "'Reinstate' on a suspended row — a cosigned `withdraws` on the suspended row, never a new `issued`; absent on a revoked row"
    tag: "proposed:btn_licence_reinstate_*"
  - ceg: x_private:licence_class
    use: display-only
    type: string
    example: "medical"
    renders: "'Class: medical' — the class the row carries; honoured only if the authority's charter declares it (TrustSet.lean `undeclared_class_never_honoured`; CC 4.4.3.2.8 'Charter defaults': the charter enumerates the classes it issues, and a row in an undeclared class is admitted as a row and honoured by no reader, `licence_class_not_trusted`; the charter is read at read, so a class a later amendment drops stops matching)"
    tag: "proposed:txt_licence_class_*"
  - ceg: "trust:{job}:{version}"
    bind: {job: accepts, version: v1}
    use: display-only
    type: "enum[honoured,licence_issuer_not_trusted,licence_class_not_trusted]"
    example: "honoured"
    renders: "'Honoured — through your entry for {authority} (medical, depth 0)' / 'through {authority} → {licensor} (2 hops)' / 'Not honoured: you do not trust this issuer' / 'Not honoured: you trust {authority} for legal, not medical' — the reader's own walk, never the node's opinion; the entry named opens the Who-I-trust list (CSD-105 extension). The family is reserved (CC 3.1.1) and this card only reads it"
    tag: "proposed:chip_licence_trust_*"
    assert:
      one_of: {"proposed:chip_licence_trust_*": [honoured, licence_issuer_not_trusted, licence_class_not_trusted]}
  - ceg: x_private:licence_audience
    use: display-only
    type: "enum[federation,affiliations,named_readers]"
    example: "federation"
    renders: "'Who can verify this' — the cohort_scope the licence's CLASS declares in the charter (`licence_audiences`, CSD-120), the smallest that fits (CC 1.13.3.4); a practice licence meant for strangers is federation-scope by its nature, an internal credential is not. There is no public default. The authority head (roster, protocol, `license` edges) travels on its own planes at a scope a verifier can reach"
    tag: "proposed:txt_licence_visibility"
  - ceg: x_private:re_emitted_to
    use: emit
    type: "list[string]"
    example: ["wa-state-board-verifier-3c0e"]
    renders: "'Readers' — present only for a class not declared public; the re-emission is a NEW cosigned row (`reemission_of` = the held licence's id) at the same scope with the readers in subject_key_ids, payload and status unchanged (CC 2.4.1.2.1; persist v60), never a carriage of the public row; refusals shown by name: `re_emission_names_no_reader`, `re_emission_target_unknown`, `re_emission_diverges`"
    tag: "proposed:list_licence_readers"
  - ceg: x_private:subject_view
    use: display-only
    type: "list[string]"
    example: ["ciris-canonical: issued", "aff-state-board-77c1: suspended"]
    renders: "'Licences about you' — every licence row this node holds whose subject is me, by authority, with its status set (CC 4.5.5 'Subject standing': a subject can see every licence about them); a claim about a person they cannot see fails ciris.ai/values (informed agency)"
    tag: "proposed:list_my_licences"
  - ceg: x_private:appeal
    use: emit
    type: string
    example: "reconsideration:suspension_unfounded"
    renders: "'Contest' on a row about me — files a `reconsideration:{grounds}` (CC 3.1.9.2; CC 2.4.1.1; CC 4.5.5) addressed to the authority; a subject's own `withdraws` against a licence is refused (persist v60 `SUBJECT_WITHDRAWS_CARVE_OUT`); the row stays as it is until the authority's set, plus any `review`-scoped chain from it, acts"
    tag: "proposed:btn_licence_contest_*"
  - ceg: "attestation:license_validity"
    use: display-only
    type: "enum[verified,single_source,unknown]"
    example: "single_source"
    renders: "'Verify has not co-signed this licence (confidence ≤ 0.5)' — CC 3.4.9 composition for a licence under the default root only; absent for every other authority"
    tag: "proposed:chip_licence_cosigned_*"
```

**No card ranks authorities.** A reader decides which authorities to trust (CC 4.4.4;
CC 4.4.3.8; ciris.ai/constitutional-mesh: "every client chooses which roots to
trust"). The card lists what is held and who said it; it never sorts a state board
above a sole practitioner, and never sorts `ciris-canonical` above either. The root
is not the only trust knob: a reader that removes it keeps every licensor entry it
added, and the licences that reached through those entries stay honoured
(`removal_only_removes`); what it loses is federation at the server tier until it
attaches another root (CC 4.4.3.8 items 4–5: licensor trust is not root trust).
What of an affiliation is Commons-visible (CC 4.4.3.2.8 "Public face"):
its existence, its `community_key_id`, its officers' roles and the licence classes its
charter declares; "a licence keeps no public default, being a claim about a person
scoped per class in the charter". So a verifier can always find the authority and learn
which classes it issues, and never learns who holds a licence except at the class's
declared scope (CSD-120 carries the public face).

**`lapsed` and `expired` are different words on purpose.** A row whose
`valid_until` has passed is no longer live; `lapsed` is the authority saying so
on the record — or the record saying so: when the authority is dissolved (the
`withdraws` of its record, CC 4.4.3.2.8 "Succession and dissolution") "an issued licence
stands, authority having been judged at issuance, and reads `lapsed` from the
dissolution instant for every later use, nobody being left to suspend or revoke it;
a reader's trust walk no longer reaches a dissolved authority." The card renders
that `lapsed` with 'the authority was dissolved on {when}' and never fabricates a
`lapsed` or a `revoked` from a date alone (FSD-004 §4.3).

**Nothing on this card has a price.** No fee, no bond, no tier, no "contact
sales"; a licence class is a line in the charter, and whether anyone honours it
is the reader's trust.

```yaml csd:states
populated: {tag: "proposed:list_licences"}
empty:     {tag: "proposed:txt_licences_empty", renders: "No licences issued by this organization yet. / You hold no licences this node knows of."}
loading:   {renders: "the frame with a progress affordance and NO sentence"}
error:     {tag: "proposed:txt_licences_error", renders: "Couldn't read licences from this node. This is not a report that none are held."}
```

## 3. Contracts (who)

| What | Route | Owner | State |
|---|---|---|---|
| issue / change status (write a `licensure:{authority_id}:v1` scores row about the subject) as an act of the affiliation under its current `consensus_protocol` — the `/changes/{envelope,cosign,assemble}` pattern; one signer only where the protocol says so | none today | CIRISServer | `blocked_by: CIRISServer#752` (the doors) |
| re-emit a licence to named readers (`reemission_of`, `subject_key_ids`) | none | CIRISServer | `blocked_by: CIRISServer#752`; admission confirmed (persist v60); carriage `blocked_by: CIRISEdge#895` (`CLM-licence-audience`) |
| reinstate (a cosigned `withdraws` on the suspended row) | none | CIRISServer | `blocked_by: CIRISServer#752` |
| attach a duty (`duty:{kind}:v1` row referencing the licence) | none | CIRISServer | `blocked_by: CIRISServer#752` |
| read a subject's licences per authority, as a status set; list by authority | none (FSD-004 proposed `GET /v1/licensure/{key_id}?authority=`) | CIRISServer | `blocked_by: CIRISServer#752`; the persist read and list-by-authority exist (persist v60, CIRISPersist#1035) |
| admission refuses an issuer that is neither the authority's quorum nor a `license`-scoped delegate (`licensure_delegator_not_authority`); authority judged at `asserted_at`; `asserted_at_stale` past 72 h | CIRISPersist | CIRISPersist | confirmed — persist v60 (CIRISPersist#1036) |
| the authority of an affiliation resolves to whatever its active `consensus_protocol` admits | `admission::licence_authority_set` | CIRISPersist | confirmed — persist v60 |
| the typed licence payload (`partner_record` member), `revision` anti-rollback, skew bound | CIRISPersist | CIRISPersist | confirmed — persist v60 |
| a subject's `withdraws` against a licence refused; `reconsideration:{grounds}` is the contest | CIRISPersist | CIRISPersist | confirmed — persist v60 (CC 2.4.1.1; CC 4.5.5) |
| the `license` delegation from `ciris-canonical` to an issuing key (the CIRIS worked chain) | CSD-124 | CIRISServer | `blocked_by: CIRISServer#752`; no genesis-bundle change is asked and none is wanted |
| the reader's Who-I-trust walk at read (`honoured` / `licence_issuer_not_trusted` / `licence_class_not_trusted`); `trust_classes` + `trust_depth` on `trust:accepts:v1` | persist | CIRISPersist | `blocked_by: CIRISPersist#1142` |
| add / remove a Who-I-trust entry (any authority, a class set, a depth), the root included | none; `POST /v1/trust-root/import` and `DELETE /v1/trust-root/{id}` write and remove a ROOT's edge only | CIRISServer | CSD-105 extension (`COMMON_CARDS_ANALYSIS.md`); the door is in the README's asks of CIRISServer |
| authority judged at issuance; contest by reconsideration | — | — | CC 2.4.1.2.1 "Authority is judged at issuance"; CC 4.5.5 "Subject standing" |
| a licence under a dissolved authority reads `lapsed` from the dissolution instant; a class the charter does not declare is admitted and honoured by no reader | persist fold / reader walk | CIRISPersist | `blocked_by: CIRISPersist#1143` (`CLM-affiliation-dissolution`) and #1142 (the walk) |

## 3a. Topology (CSD/4)

T6 is the entry: its `authority` relation ("a licensing authority is affiliated",
`authority.licensing`) is the one CSD4.md §5 says waits on this card set.
`requirements.yaml` carries no CSD-122 yet; the block is the entry to add.

```yaml
# `csd:tests` upstream. Relabelled plain `yaml` by the vendoring: CIRISServer's requirements.yaml
# (pinned here at v0.5.233, and still at v0.5.245) carries no CSD-122, and a card may not claim tests
# the server does not carry (evidence/blocked_upstream.tsv). The label returns with the server's entry.
CSD-122:
  catalogue_version: 3
  topology: T6
  tests:
    issued_by_the_authority:
      at: [authority.licensing, community.member]
    issued_by_a_delegate:
      at: [authority.licensing, delegation.chain]
```

**What the vocabulary lacks for this card.** `authority.licensing` says an
authority is affiliated; no atom says a *licence row* stands, nor its status set
(`issued` → `suspended` → reinstated → `revoked`), nor that a reader honoured or
did not honour it (`licence_issuer_not_trusted`, `licence_class_not_trusted`, CC
4.4.3.8). The README's asks list `licence.issued`, `licence.status.suspended`,
`licence.status.revoked`, `licence.honoured` and `licence.not_trusted` as the atoms
this card needs, and a reader-side relation for the Who-I-trust edge (`trust_accepts`
with `trust_classes` / `trust_depth`, CIRISPersist#1142). The CIRIS case needs an
`infrastructure` root with seated founders (`quorum: 2`), which TOPOLOGY.md §2.1
types and the builder refuses until the ceremony can mint it; the card tests the
CIRIS chain on T6's key root with the affiliation standing for `ciris-canonical`
and `founder_only` standing for the root community's count (O4), and says so.

## 4. Flow

Unwritten at `envisioned`. The chain: the affiliation issues → suspends → the
status set reads `issued, suspended` → reinstates (withdraws) → reads `issued` →
a `license`-scoped delegate issues a second licence and the row names the
delegation → a member without the scope is refused at the door → the subject
contests one row and the row is unchanged → the authority revokes and the row
is terminal. The reader half (TrustSet.lean's worked world): a reader with only
the shipped root honours the CIRIS licence and not the board's → adds the board
for `medical`, depth 0 → the clinician's licence is honoured, the board's legal
licence reads `licence_class_not_trusted`, a stranger's medical licence reads
`licence_issuer_not_trusted` → removes the root → the CIRIS licence is no longer
honoured, the clinician's still is, and the un-federated warning shows.

## 5. Acceptance

Unsigned. Not tested here: Verify's co-signature of a licence under the default
root (CC 3.4.9), the attestation ladder (CSD-052), the accord's halt (CSD-129).

## 6. Added in CIRISClient: the screen as a function of its inputs (a CSD/5 draft, proposed to CIRISRegistry)

**This section is not part of the vendored card.** Sections 1 to 5 are
CIRISRegistry's, as vendored. This section was written in CIRISClient on
2026-12-21 and is proposed to CIRISRegistry, the card's owner. Until
CIRISRegistry takes it, it is this repo's reading of the card and nothing more,
and where it differs from sections 1 to 5 it says so (6.6) and changes nothing
there.

It writes the page as the three CSD/5 blocks of `FSD/CSD5.md`: what the page
reads, what it draws in each state, and what a person can do there. Nothing in
`client/` draws this card (the code gap `licensure-screen-not-built` below):
`CIRISApp.kt` declares no such screen and `CIRISApiClient.kt` makes no call
that reads or writes a licence. `check_csd5.py` ties a card to its code through
the tags its Kotlin draws, so the card cannot be gated. The blocks are under
draft fences and `packaging/check_csd5_drafts.py` walks them: every state they
allow, held to the laws a gated card is held to. A draft has no TLA+ module and
no cases. The blocks move into gated fences when a screen is built and its
Kotlin file is named in the view.

**What the walked blocks hold, and what they do not.** The page as section 2
places it, in its two scopes: the licences about the reader (My things), with
the status set, the reader's own verdict and Contest; and one affiliation's
licences (Communities and Businesses), with Issue, the status changes, a duty,
Reinstate and re-emission. Revoking is **not** in the walk: whether a
`revoked` row has a way back is where the card and CC's text disagree with the
pinned cell, and the draft does not pick one (6.5, item 1). Nor are a
community's or a single key's licences, or a stranger's lookup of a key (6.5).
The open questions, each with who decides, are in 6.7.

**What was read, and what was not.** Everything here was read from source:
CIRISServer v0.7.5 (`d8beb4f`), CIRISAgent 3.0.13, CIRISConstitution at this
repo's pin (`6fb9daef`; the vendored registry says `1.0-rc24`), CIRISRegistry
at the tag `v-ceg-1.0-rc29` (`ee565dc`, its `rust-registry/ciris-registry-core/src/api/http.rs`
only) and this repo's `client/` (`CIRISApp.kt`, `CIRISApiClient.kt`).
CIRISPersist was not read; what section 3 says persist v60 confirms is
section 3's. **Nothing was observed on a running node**: no node serves a
licence to read (6.1).

### 6.1 The routes

The served routes are CIRISServer v0.7.5's `python/ciris_server/routes.tsv`.
None has `licen`, `duty` or `reconsideration` in its path, and CIRISAgent
3.0.13 serves no licence route either (`ciris_engine/logic/adapters/api`), so a
node with an AI assistant answers the same.

| What the page does | Route | On CIRISServer v0.7.5 |
|---|---|---|
| read the licences about the reader, each with its status set and the reader's verdict (`mine`) | none | **0.6: pending (CIRISServer)**; section 3 cites CIRISServer#752 for the read and CIRISPersist#1142 for the walk. The server links a composer that caps a `licensure:*` fold from one steward (`Composer::licensure_cap`, `src/compose_policy.rs:1003`), and no route calls it. |
| read one affiliation's licences (`issued`) | none | **0.6: pending (CIRISServer)**; section 3 cites CIRISServer#752. No node founds an affiliation either: founding any tier but `community` is refused 400 `community.tier_unknown` (`src/communities.rs:401-406`, CSD-120 6.1). |
| issue; record a status; attach a duty; re-emit; reinstate; revoke | none | **0.6: pending (CIRISServer)**; section 3 cites CIRISServer#752 for each. |
| contest (`reconsideration:{grounds}`) | none | **0.6: pending (CIRISServer)**. |

A nearby answer is not this page's read. CIRISRegistry at
`v-ceg-1.0-rc29` serves `GET /v1/partner/{key_id}` (`http.rs:2921`, handler
`:694-750`), whose `licensure` list carries one entry per Portal partner row
with `status: "active"` or `"inactive"` (`:732-739`): the blended scalar
section 2 forbids, from the Portal table section 1 retires. Server 0.7.0
nodes took over the registry's hostnames (`src/registry_legacy.rs:3-4`) and
serve no `/v1/partner`, and the client does not call it.

### 6.2 What the model says, and what that changes on this page

The cells below are cited from the pinned model, not retyped;
`check_csd_model.py` holds them to `packaging/model/`.

```yaml csd:model
# A licence's life (CC `formal/STATE_TABLE.tsv`, the authority plane). `held` is a `licensure:{authority_id}` row;
# `revoked` and `suspended` are entered by a `revocation:*` row there (6.6, item 3); `contested` by the subject's
# `reconsideration:{grounds}`. Only `held` is modelled; the other three are text-only at the pin.
- var: licence.state
  states: 'held revoked contested suspended'
# The reader's verdict, unsigned and local: the reader's own walk reaches the issuer for the class and the charter
# declares it, or not.
- var: licence.reader
  states: 'honoured not_trusted'
# Issuing, recording a status, re-emitting. The policy is the authority's count (`count`: act=group =>
# cosigned_act@dimension_authority); `confirm` is the cell's boolean, its `when` is `if_widens`.
- act: 'licensure:{authority_id} attest'
  roles: 'registered'
  policy: 'cosigned'
  confirm: 'true'
# Reinstating: the withdrawal of the suspended row. A way back takes no confirm.
- act: 'licensure:{authority_id} withdraw'
  roles: 'author'
  policy: 'selfAct'
  confirm: 'false'
# Attaching a duty. The roles cell is a gap at the pin.
- act: 'duty:{kind} attest'
  policy: 'selfAct'
  confirm: 'true'
# The subject's contest (stage `filing`: review or subject).
- act: 'reconsideration:{grounds} attest'
  roles: 'review subject'
  policy: 'selfAct'
  confirm: 'true'
# The row STATE_TABLE names for revoking and suspending (6.6, item 3).
- act: 'revocation:{entity_type}:{reason} attest'
  roles: 'registered self'
  policy: 'selfAct'
  confirm: 'true'
```

* **Where a licence is placed decides its confirm.** Every attest above is
  confirmed only when it widens (`if_widens` on a `by_scope` row), and a row
  placed at the scope of the surface it is entered on does not widen
  (CC 4.5.13, the table's `widens_when`). The issuing side is the
  affiliation's own page, entered at `affiliations`. Where the licence is
  placed is not the person's pick: "its `cohort_scope` is the authority's
  declared choice *per licence class* in the affiliation's charter, the
  smallest that fits" (CC 2.4.1.3, "A licence has no public default"). So a
  licence in a class placed at the federation widens and is issued from the
  confirm of a sheet; one in a class placed at the affiliation is one press of
  an Action. One boolean `confirm:` cannot say both (`FSD/CSD5.md` §4), so the
  draft declares two writes for each act, `*_wide` and `*_own`, and the class
  the person picks decides which is drawn. Which member of the charter carries
  a class's placement is open (6.6, item 6).
* **A status is a licence row at the licence's own placement.** Recording
  probation, a restriction, a suspension or a lapse is a new
  `licensure:{authority_id}` row about the same subject (CC 3.1.1: "More than
  one status MAY be live concurrently"). The draft places it where the licence
  it qualifies is placed, and a duty no wider ("A duty MUST NOT be placed wider
  than the permission it attaches to", CC 3.1.1, `duty:{kind}`). That is the
  draft's reading; no sentence at the pin places a status row.
* **Reinstating is one step.** The `withdraw` cell is `confirm: false`: a way
  back takes no confirm (L6). Section 2 calls it "a cosigned `withdraws`"; the
  cell's signer is the row's author under `selfAct` (source `code-v61`) and
  CC 2.4 says "Retraction of a cosigned row is by the same quorum" (6.6, item
  4). The page states no count; the node says what an act needs.
* **Contesting is confirmed.** The subject files `reconsideration:{grounds}`
  from their own page (`self`), and the row is placed where the authority that
  rules on it can read it ("A's authority set ... plus any holder of a
  `review`-scoped chain from that set", CC 4.5.5). Any placement wider than
  `self` widens from `self`, so Contest is sent from the confirm of a sheet
  whatever that placement is. The draft names `affiliations`, provisionally
  (6.7, question 5). A subject never withdraws a licence about them: "A licence
  subject contests by reconsideration, never by withdrawal" (CC 4.5.5, and the
  kept list of CC 2.4.1.1), so the holder's side offers no Withdraw.
* **Who may issue.** "X holds licence authority for `A`" means "X's key *is*
  `A`, or holds a `license`-scoped delegation whose chain resolves to `A`"
  (CC 2.4.1.3); an affiliation's own act is cosigned under its current
  `consensus_protocol`, and "one founder suffices only where the protocol says
  so" (CC 2.4.1.3). The read says whether the reader may act here
  (`issued.issues`); the page counts nothing itself. An issuance whose chain
  does not resolve is refused by its reason id
  (`licensure_delegator_not_authority`, `licensure_authority_locked`).

### 6.3 Notes on the blocks

* **One page, two scopes, by circle.** The page reads the context `circle`.
  Opened at `self` it is the holder's page (My things); opened at
  `affiliations` it is one affiliation's page. The model starts in every
  circle, and in the other three it draws the frame and nothing else, which the
  blocks declare as `terminal:` (section 2 places the page in those two).
* **One licence, one form.** `per:` instances are checked for one element, so
  each carried value of `mine` but `kind` and `any`, and of `issued` but `kind`,
  `issues` and `any`, stands for "this licence has it". `doing` says which of
  the authority's forms is open (Issue, a status, a duty, re-emission); one is
  open at a time, and Refresh is absent while one is, so a press does not drop
  what was typed.
* **`mine`.** `verdict` is the reader's own walk (CC 4.4.3.34; section 2's
  `trust:{job}:{version}` field): `honoured`, or one of the two ways it is
  read and not honoured. It is drawn only for a licence that is still live: one
  past its `valid_until` reads "expired" (CC 2.1), and one under a dissolved
  authority reads `lapsed` "from the dissolution instant" (CC 4.4.3.12); "The
  reader honours a ... row iff it has not lapsed" (CC 4.4.3.34). `through` is
  the entry that carried an honoured licence. `verified` is section 2's
  `attestation:license_validity` chip, sent only for a licence under the
  default root (`none` otherwise). `delegated` and `duties` draw their lines
  only where the node sent them.
* **`issued`.** `issues`: the reader holds licence authority here (6.2).
  `placed`: where this licence's class is placed (`wide`: at the federation;
  `own`: at the affiliation). `suspended`: a suspended row stands in its set,
  which is where Reinstate is drawn; `revoked`: a revoked row stands, and then
  Reinstate is not drawn (section 2). Re-emission is offered only for a licence
  placed at the affiliation: "Where the class is not public they are
  re-emitted to the readers who validate them" (CC 2.4.1.3).
* **The class picker.** The form offers the classes the charter declares
  (CSD-120 draws them). The model keeps only where the picked class's licences
  are placed (`class`: `wide`, `own`), which is what decides the confirm. A
  charter that declares no class offers none, and the form cannot be completed
  (it can be cancelled).
* **Drawn only where it can be pressed.** Each Action that sends or opens a
  sheet is drawn once its form is complete, and not before. The bundle has no
  sentence that says why one could not be, and the draft invents none.
* **What a write's answer says.** `said` is `*_taken` when the node took the
  act (a 2xx), `refused` with the reason id it sent, `failed` on no answer.
  "Taken" is not "decided": an affiliation's act short of its protocol "is not
  refused; it waits" (CC 2.4, "Collection"), and a contest is ruled later by
  the authority. After each the page reads again, and the list says what the
  node holds.
* **Not modelled.** A licence row that waits for the protocol's other voices,
  and where an officer adds one. The status set as more than one line: the
  standing line draws the set, `revoked` first (section 2). The names (of an
  authority, a licensee, a signer): a person is shown the name the node
  serves, and a key only behind details (CIRISClient#406). More than one
  licence at once, wording and layout.

### 6.4 The blocks

```yaml csd:code_gaps
- id: licensure-screen-not-built
  card: 'one page, two scopes: the licences held about the reader, each with its status set, the reader''s own verdict and Contest; and one authority''s licences, with Issue, the status changes, Reinstate, duties and re-emission'
  code: 'no screen draws this card and no client call reads or writes a licence, so the draft''s reads `mine` and `issued` are `via: none` and each carries `kind = not_served` for every node there is today: CIRISApp.kt declares no Licensure screen'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_until: 'Licensure'
  blocked_on: 'CIRISServer#752 (as section 3 cites it: no route reads, issues or changes a licence); CIRISPersist#1142 (the reader''s walk, as section 3 cites it)'
```

```yaml csd5-draft:inputs
context: [circle]
terminal: "circle in [family, community, federation]"
terminal_why: "section 2, Placement: the page is placed for my licences (My things) and for an affiliation's (Communities and Businesses); the draft opens it in no other circle (a community's licences are 6.5)"
local:
  contesting: {type: bool, lives_while: has_mine}
  grounds:    {type: enum, values: [none, new_evidence, procedural_error, quorum_compromise], lives_while: contesting}
  doing:      {type: enum, values: [none, issue, status, duty, reemit], lives_while: can_issue}
  subject:    {type: text, lives_while: "doing = issue"}
  class:      {type: enum, values: [none, wide, own], lives_while: "doing = issue"}
  until:      {type: text, lives_while: "doing = issue"}
  status:     {type: enum, values: [none, probation, restricted, suspended, lapsed], lives_while: "doing = status"}
  duty:       {type: enum, values: [none, picked], lives_while: "doing = duty"}
  readers:    {type: text, lives_while: "doing = reemit"}
  said:       {type: enum, values: [none, contest_taken, issue_taken, status_taken, duty_taken, reinstate_taken, reemit_taken, refused, failed], keyed_on: reason_id}
reads:
  mine:
    via: none
    gap: licensure-screen-not-built
    of: []
    carries:
      kind:      {type: enum, values: [shown, refused, not_served], keyed_on: reason_id}
      any:       {type: bool, facet: data}
      verdict:   {type: enum, values: [honoured, issuer_not_trusted, class_not_trusted]}
      expired:   {type: bool, facet: data}
      dissolved: {type: bool, facet: data}
      delegated: {type: bool, facet: data}
      duties:    {type: bool, facet: data}
      verified:  {type: enum, values: [none, verified, single_source, unknown]}
    where:
      - "mine.kind = shown or not mine.any"
      - "mine.any or (mine.verdict = honoured and not mine.expired and not mine.dissolved and not mine.delegated and not mine.duties and mine.verified = none)"
  issued:
    via: none
    gap: licensure-screen-not-built
    of: []
    carries:
      kind:      {type: enum, values: [shown, refused, not_served], keyed_on: reason_id}
      issues:    {type: bool, facet: data}
      any:       {type: bool, facet: data}
      placed:    {type: enum, values: [wide, own]}
      suspended: {type: bool, facet: data}
      revoked:   {type: bool, facet: data}
      delegated: {type: bool, facet: data}
      duties:    {type: bool, facet: data}
    where:
      - "issued.kind = shown or (not issued.issues and not issued.any)"
      - "issued.any or (issued.placed = wide and not issued.suspended and not issued.revoked and not issued.delegated and not issued.duties)"
writes:
  # Contest's `scope: affiliations` is provisional (6.7, question 5): the pin names who rules on it and no scope. Any
  # scope but `self` widens from `self`, so `confirm: true` holds wherever CIRISConstitution places it.
  contest:        {sends: [grounds], row: {family: "reconsideration:{grounds}", verb: attest, scope: affiliations}, entered_at: self, stage: filing, confirm: true, observed_by: mine}
  issue_wide:     {sends: [subject, class, until], row: {family: "licensure:{authority_id}", verb: attest, scope: federation}, entered_at: affiliations, confirm: true, observed_by: issued}
  issue_own:      {sends: [subject, class, until], row: {family: "licensure:{authority_id}", verb: attest, scope: affiliations}, entered_at: affiliations, confirm: false, observed_by: issued}
  # A status as a `licensure:{authority_id}` row is CC 3.1.1's and section 2's reading; STATE_TABLE enters `suspended`
  # by a `revocation:*` row (6.6, item 3). Provisional until 6.7, question 2; the confirm is the same either way.
  status_wide:    {sends: [status], row: {family: "licensure:{authority_id}", verb: attest, scope: federation}, entered_at: affiliations, confirm: true, observed_by: issued}
  status_own:     {sends: [status], row: {family: "licensure:{authority_id}", verb: attest, scope: affiliations}, entered_at: affiliations, confirm: false, observed_by: issued}
  duty_wide:      {sends: [duty], row: {family: "duty:{kind}", verb: attest, scope: federation}, entered_at: affiliations, confirm: true, observed_by: issued}
  duty_own:       {sends: [duty], row: {family: "duty:{kind}", verb: attest, scope: affiliations}, entered_at: affiliations, confirm: false, observed_by: issued}
  reinstate_wide: {sends: [], row: {family: "licensure:{authority_id}", verb: withdraw, scope: federation}, entered_at: affiliations, confirm: false, observed_by: issued}
  reinstate_own:  {sends: [], row: {family: "licensure:{authority_id}", verb: withdraw, scope: affiliations}, entered_at: affiliations, confirm: false, observed_by: issued}
  reemit:         {sends: [readers], row: {family: "licensure:{authority_id}", verb: attest, scope: affiliations}, entered_at: affiliations, confirm: false, observed_by: issued}
defs:
  mine_shown:   "circle = self and mine = ok and mine.kind = shown"
  has_mine:     "mine_shown and mine.any"
  live:         "has_mine and not mine.expired and not mine.dissolved"
  authority:    "circle = affiliations"
  issued_shown: "authority and issued = ok and issued.kind = shown"
  has_issued:   "issued_shown and issued.any"
  can_issue:    "issued_shown and issued.issues"
  on_licence:   "can_issue and issued.any and doing = none"
  issue_ready:  "doing = issue and subject != blank"
```

```yaml csd5-draft:view
flow: licensure
kotlin: []
instances:
  - {id: page, primitive: CardShell}
  # The holder's side: licences about the reader.
  - id: mine
    primitive: StateBlock
    of: mine
    present: "circle = self"
    states:
      idle:             "mine = idle"
      loading:          "mine = pending"
      error:            "mine = failed"
      refused:          "mine = ok and mine.kind = refused"
      not_on_this_node: "mine = ok and mine.kind = not_served"
      empty:            "mine_shown and not mine.any"
      populated:        has_mine
  - {id: held, primitive: ItemRow, of: mine, per: licence, present: has_mine}
  - {id: authority, primitive: FieldRow, of: mine, per: licence, present: has_mine}
  - {id: standing, primitive: FieldRow, of: mine, per: licence, present: has_mine}
  - {id: class, primitive: FieldRow, of: mine, per: licence, present: has_mine}
  - {id: as_of, primitive: FieldRow, of: mine, per: licence, present: has_mine}
  - {id: until, primitive: FieldRow, of: mine, per: licence, present: has_mine}
  - {id: signed_by, primitive: FieldRow, of: mine, per: licence, present: has_mine}
  - {id: issued_under, primitive: FieldRow, of: mine, per: licence, present: "has_mine and mine.delegated"}
  - {id: duties, primitive: FieldRow, of: mine, per: licence, present: "has_mine and mine.duties"}
  - {id: expired, primitive: FieldRow, of: mine, per: licence, present: "has_mine and mine.expired"}
  - {id: dissolved, primitive: FieldRow, of: mine, per: licence, present: "has_mine and mine.dissolved"}
  - {id: verdict, primitive: Chip, of: mine, per: licence, present: live}
  - {id: through, primitive: FieldRow, of: mine, per: licence, present: "live and mine.verdict = honoured"}
  - {id: verified, primitive: Chip, of: mine, per: licence, present: "has_mine and mine.verified != none"}
  - {id: grounds, primitive: Choice, var: grounds, present: contesting}
  - id: contest
    primitive: ConfirmSheet
    while: "contesting and grounds != none"
    shows: [grounds]
    confirm:
      - issue: contest
        on_ok:      [{set: {said: contest_taken, contesting: false}}, {ask: mine}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed, contesting: false}}, {ask: mine}]
  # The authority's side: the licences this affiliation issued.
  - id: issued
    primitive: StateBlock
    of: issued
    present: authority
    states:
      idle:             "issued = idle"
      loading:          "issued = pending"
      error:            "issued = failed"
      refused:          "issued = ok and issued.kind = refused"
      not_on_this_node: "issued = ok and issued.kind = not_served"
      empty:            "issued_shown and not issued.any"
      populated:        has_issued
  - {id: licence, primitive: ItemRow, of: issued, per: licence, present: has_issued}
  - {id: licensee, primitive: FieldRow, of: issued, per: licence, present: has_issued}
  - {id: licence_standing, primitive: FieldRow, of: issued, per: licence, present: has_issued}
  - {id: licence_class, primitive: FieldRow, of: issued, per: licence, present: has_issued}
  - {id: licence_as_of, primitive: FieldRow, of: issued, per: licence, present: has_issued}
  - {id: licence_until, primitive: FieldRow, of: issued, per: licence, present: has_issued}
  - {id: licence_signed_by, primitive: FieldRow, of: issued, per: licence, present: has_issued}
  - {id: licence_issued_under, primitive: FieldRow, of: issued, per: licence, present: "has_issued and issued.delegated"}
  - {id: licence_duties, primitive: FieldRow, of: issued, per: licence, present: "has_issued and issued.duties"}
  - {id: audience, primitive: FieldRow, of: issued, per: licence, present: has_issued}
  - {id: licence_readers, primitive: FieldRow, of: issued, per: licence, present: "has_issued and issued.placed = own"}
  # The forms. Which licence a status, duty or re-emission form is for.
  - {id: form_for, primitive: FieldRow, of: issued, present: "doing in [status, duty, reemit]"}
  - {id: form_subject, primitive: Field, var: subject, present: "doing = issue"}
  - {id: form_class, primitive: Choice, var: class, present: "doing = issue"}
  - {id: form_until, primitive: Field, var: until, present: "doing = issue"}
  - {id: form_status, primitive: Choice, var: status, present: "doing = status"}
  - {id: form_duty, primitive: Choice, var: duty, present: "doing = duty"}
  - {id: form_readers, primitive: Field, var: readers, present: "doing = reemit"}
  - id: issue_wide
    primitive: ConfirmSheet
    while: "issue_ready and class = wide"
    shows: [subject, class, until]
    confirm:
      - issue: issue_wide
        on_ok:      [{set: {said: issue_taken, doing: none}}, {ask: issued}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed, doing: none}}, {ask: issued}]
  - id: status_wide
    primitive: ConfirmSheet
    while: "doing = status and status != none and issued.placed = wide"
    shows: [status]
    confirm:
      - issue: status_wide
        on_ok:      [{set: {said: status_taken, doing: none}}, {ask: issued}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed, doing: none}}, {ask: issued}]
  - id: duty_wide
    primitive: ConfirmSheet
    while: "doing = duty and duty != none and issued.placed = wide"
    shows: [duty]
    confirm:
      - issue: duty_wide
        on_ok:      [{set: {said: duty_taken, doing: none}}, {ask: issued}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed, doing: none}}, {ask: issued}]
  # What the last act came to.
  - {id: contest_taken, primitive: FieldRow, present: "said = contest_taken"}
  - {id: issue_taken, primitive: FieldRow, present: "said = issue_taken"}
  - {id: status_taken, primitive: FieldRow, present: "said = status_taken"}
  - {id: duty_taken, primitive: FieldRow, present: "said = duty_taken"}
  - {id: reinstate_taken, primitive: FieldRow, present: "said = reinstate_taken"}
  - {id: reemit_taken, primitive: FieldRow, present: "said = reemit_taken"}
  - {id: refusal, primitive: FieldRow, present: "said = refused"}
  - {id: write_unknown, primitive: FieldRow, present: "said = failed"}
```

```yaml csd5-draft:acts
acts:
  # The page asks on its own when it is opened. The model writes that as a press; it is not a control.
  - {id: load_mine, present: "circle = self and mine = idle", effect: [{ask: mine}]}
  - {id: load_issued, present: "authority and issued = idle", effect: [{ask: issued}]}
  - {id: refresh_mine, present: "circle = self and mine in [ok, failed] and not contesting", effect: [{set: {said: none}}, {ask: mine}]}
  - {id: refresh_issued, present: "authority and issued in [ok, failed] and doing = none", effect: [{set: {said: none}}, {ask: issued}]}
  # The holder's one act: Contest, which files a reconsideration with the authority.
  - {id: contest_open, per: licence, present: "has_mine and not contesting", effect: [{set: {contesting: true, said: none}}]}
  - {id: contest_cancel, present: contesting, effect: [{set: {contesting: false}}]}
  - {id: contest_review, present: "contesting and grounds != none", effect: [{open: contest}]}
  # The authority's acts.
  - {id: issue_open, present: "can_issue and doing = none", effect: [{set: {doing: issue, said: none}}]}
  - {id: form_cancel, present: "doing != none", effect: [{set: {doing: none}}]}
  - {id: issue_review, present: "issue_ready and class = wide", effect: [{open: issue_wide}]}
  - id: issue_own
    present: "issue_ready and class = own"
    effect:
      - issue: issue_own
        on_ok:      [{set: {said: issue_taken, doing: none}}, {ask: issued}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed, doing: none}}, {ask: issued}]
  - {id: status_open, per: licence, present: on_licence, effect: [{set: {doing: status, said: none}}]}
  - {id: status_review, present: "doing = status and status != none and issued.placed = wide", effect: [{open: status_wide}]}
  - id: status_own
    present: "doing = status and status != none and issued.placed = own"
    effect:
      - issue: status_own
        on_ok:      [{set: {said: status_taken, doing: none}}, {ask: issued}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed, doing: none}}, {ask: issued}]
  - {id: duty_open, per: licence, present: on_licence, effect: [{set: {doing: duty, said: none}}]}
  - {id: duty_review, present: "doing = duty and duty != none and issued.placed = wide", effect: [{open: duty_wide}]}
  - id: duty_own
    present: "doing = duty and duty != none and issued.placed = own"
    effect:
      - issue: duty_own
        on_ok:      [{set: {said: duty_taken, doing: none}}, {ask: issued}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed, doing: none}}, {ask: issued}]
  # Reinstate: a way back, one step (L6). Drawn on a suspended licence, never on a revoked one (section 2).
  - id: reinstate_wide
    per: licence
    present: "on_licence and issued.suspended and not issued.revoked and issued.placed = wide"
    effect:
      - issue: reinstate_wide
        on_ok:      [{set: {said: reinstate_taken}}, {ask: issued}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed}}, {ask: issued}]
  - id: reinstate_own
    per: licence
    present: "on_licence and issued.suspended and not issued.revoked and issued.placed = own"
    effect:
      - issue: reinstate_own
        on_ok:      [{set: {said: reinstate_taken}}, {ask: issued}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed}}, {ask: issued}]
  # Re-emission to named readers: only for a licence whose class is not placed at the federation (section 2).
  - {id: reemit_open, per: licence, present: "on_licence and issued.placed = own", effect: [{set: {doing: reemit, said: none}}]}
  - id: reemit
    present: "doing = reemit and readers != blank"
    effect:
      - issue: reemit
        on_ok:      [{set: {said: reemit_taken, doing: none}}, {ask: issued}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed, doing: none}}, {ask: issued}]
```

### 6.5 What the walked blocks leave out

The fence below is a plain draft: no check reads it. It holds what section 1
gives this page and the walk leaves out, each with why.

```yaml csd5-draft
# 1. Revoking. Section 2: Reinstate is "absent on a revoked row"; CC 3.1.1: "`suspended` is reversible; `revoked` is
#    terminal". So a revocation has no way back, and L6 confirms an act with no way back wherever it is entered. The
#    pinned cell for the row says otherwise: `licensure:{authority_id}` attest has `undo: {value: true, via:
#    withdraw}` (source `derived`) and `confirm.when: if_widens`, so a revocation placed at the affiliation would be
#    one press. The same holds for the row STATE_TABLE names for it, `revocation:{entity_type}:{reason}` attest
#    (`undo` derived true, `if_widens`), whose own registry line says "Immediate, non-rollbackable" (CC 3.1.1), and
#    CC 2.4.1.1 lists it under "Never withdrawn" ("An entity revocation ... are never withdrawn either"). Two
#    sources at one pin disagree, and the draft does not pick one: the card's and the text's reading is written
#    below, and the walk would refuse it against the cell ("write `revoke_own` says `confirm: true` and CC's table
#    says false"). What moves it into the walk: CIRISConstitution rules whether a revocation has a way back, and
#    which row carries it (6.7, questions 1 and 2). It would be drawn on a licence that is not revoked, from a sheet
#    that says the licence ends for good and names the licensee, the class and the authority.
writes:
  revoke_wide: {sends: [], row: {family: "licensure:{authority_id}", verb: attest, scope: federation}, entered_at: affiliations, confirm: true}
  revoke_own:  {sends: [], row: {family: "licensure:{authority_id}", verb: attest, scope: affiliations}, entered_at: affiliations, confirm: true}
# 2. A community's licences, and a single key's. Section 1: "the issuing side of this card is offered to every
#    community", and an authority may be "an organization or a single key" (CC 2.4.1.3: "Anyone"; CC 4.4.3.12, "Who
#    may license": "a community included"). The page would be the same, entered at `community` (or at `self` for a
#    key's own licences), and the gate holds one circle per write, so each of the authority's writes would be
#    declared once more per circle. Section 2 places the issuing side for an affiliation only, and a community with
#    no duty holder "issues no licence" (`licensure_authority_locked`, CC 2.4.1.3). Left out until CIRISRegistry
#    places the page for them (6.7, question 7).
# 3. Looking a key up. Section 1: "a reader anywhere can look a key up and get the status set". Section 2 places
#    no page for it, and the read is the same as `mine` asked about another key, with the verdict and no Contest.
#    Left out until it is placed (6.7, question 7).
# 4. `surrendered` and `reduced`. They are in the status vocabulary (CC 3.1.1; section 2's `licensure` field), but
#    section 1 gives the authority no such act (it issues, puts on probation, restricts, suspends, reinstates,
#    revokes, records a lapse, attaches duties), and nothing at the pin says who records a surrender or a reduction.
#    The status form offers the acts section 1 names, revoking aside (item 1); the list draws any status the node
#    sends. Left out until it is ruled (6.7, question 9).
```

### 6.6 Where this section and sections 1 to 5 differ

Sections 1 to 5 carried the rc12 registry hash when vendored (the `Vendored
from` line), but their text is of several editions: they cite section numbers
from before the rc19 re-cut (item 1) beside one that exists only after it (CC
4.4.3.18) and a reading relayed at rc22 (O10), and an earlier server. Each item
gives what they say, what was read at this repo's
pin or in CIRISServer v0.7.5, and what the draft does, and its heading says
what it is weighed against. Nothing in sections 1 to 5 is changed: they are
CIRISRegistry's. Where they disagree with CIRISConstitution at the pin, the
model wins in this section (`AGENTS.md`), and the change is proposed to
CIRISRegistry, the card's owner, in one issue that carries every item below
(CIRISRegistry#156). Where the pin disagrees with itself (a cell
and CC's text), neither is picked: both are recorded and the question is in
6.7 for CIRISConstitution.

1. **Section numbers (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** "CC 2.4.1.2.1" is CC 2.4.1.3 at the pin
   (`authority-triad`); "CC 4.4.3.2.8" is CC 4.4.3.12; "CC 4.4.3.8 'Who I
   trust'" is CC 4.4.3.34 (`policy-direct`); "CC 4.4.3.4.3" (the scopes) is
   CC 4.4.3.19 (`formal/derivation/section_map_rc19.tsv`). CC 4.4.3.8 still
   exists at the pin as another section (deterministic resolution), and CC
   4.4.3.34 has no "Who I trust" heading and no numbered items, so "CC 4.4.3.8
   items 4–5" has no target. Two quotations are cited to a section that does
   not hold them at the pin: section 1's cosigned-row rule, "(CC 2.1: 'the
   family declares its `consensus_protocol` source … for
   `licensure:{community_key_id}` the authority named in the dimension')", is
   CC 2.4 (`part_2_the_grammar.md:304`), where it reads "the authority
   community named in the dimension"; and "CC 4.2.1, 'accord keys cannot sign
   grants or licenses'" is CC 4.2.3 (`part_4_composition_governance.md:268`),
   where it reads "accord keys cannot sign consent grants or licenses" and
   credits CC 4.2.1's scope isolation. Section 1's "Who may license"
   quotation says "a community whose charter declares a class with legal
   weight"; the pin says "A community whose record declares a class with
   legal weight", the declaration being carried "on the signed community
   record beside `declared_cohort`" (CC 4.4.3.12).
2. **`ciris-canonical`, and the dimension (card vs CC at the pin; left as vendored, open, proposed to CIRISRegistry).** Sections 1 and 2 make
   `licensure:ciris-canonical:v1` the CIRIS licence, with `ciris-canonical`
   the root community whose founders issue it. At the pin `ciris-canonical`
   "is a name and no id: it names an `infrastructure` room" and "is no root
   and no part of the pin" (CC 3.2, `part_3_the_namespace.md:1416`; the
   worked example at `:1151-1160`, "\"ciris-canonical\" is no id"), and "The
   organisation that operates the canonical services is one such affiliation"
   (CC 3.3.9, `:2455`). The pinned registry's family is
   `licensure:{authority_id}`, with no version segment, and its
   `{authority_id}` is a key id (`pattern` in
   `client/ceg/namespace_registry.json`), which a name does not match; CC
   4.4.3.34 writes `licensure:{authority_id}:v1`. The draft names the
   registry's family and draws the authority by the name the node serves.
   Which id the CIRIS licence carries, and whose count signs it, is 6.7
   question 3 (CSD-120 6.6, item 11, and its 6.7, question 7, record the same).
3. **Which row suspends and revokes (card and CC's text vs the model at the pin; left as vendored, open, for CIRISConstitution).** Sections 1 and 2, and CC 3.1.1: a
   status on a `licensure:{authority_id}` row (`issued` ... `reduced`).
   STATE_TABLE: `revoked` is entered by "revocation:* by the authority" and
   `suspended` by "bounded revocation:* by the authority" (`licence.state`,
   text-only). The draft writes a status as a `licensure:{authority_id}` row
   (the confirm is the same either way, 6.2) and leaves revoking out (6.5,
   item 1; 6.7, question 1).
4. **Reinstate's signer (card and CC's text vs the cell at the pin; left as vendored, open, for CIRISConstitution).** Section 2: "a cosigned `withdraws` on the
   suspended row". The cell: the row's `author`, `selfAct`, source `code-v61`;
   CC 2.4: "Retraction of a cosigned row is by the same quorum". The confirm
   is false either way; who signs is the node's to say (6.7, question 4).
5. **Re-emission (CC's text vs CC's register at the pin; left as vendored, open, for CIRISConstitution).** Section 2: "a NEW cosigned row (`reemission_of` = the held
   licence's id) at the same scope with the readers in subject_key_ids". CC's
   text: "re-emitted as new rows, signed and cosigned again, each addressed to
   one reader by `for_key_id` and naming no reader in `subject_key_ids`"
   (CC 2.4.1.3, "A licence has no public default"). CC's own register row
   `CLM-licence-audience` (`constitution/claims.tsv:408`) says "new signed,
   cosigned rows with the readers in subject_key_ids", as section 2 does. The
   pin disagrees with itself, and neither is picked (6.7, question 10).
   `reemission_of` and section 2's three refusals
   (`re_emission_names_no_reader`, `re_emission_target_unknown`,
   `re_emission_diverges`) appear nowhere in CC at the pin; section 2 sources
   them to persist v60, which was not read. The draft sends the readers the
   person typed and names no member.
6. **The licence classes (card vs CC at the pin; left as vendored, open, proposed to CIRISRegistry).** Section 2's `licence_audience`: the
   `cohort_scope` each class declares in the charter (`licence_audiences`,
   CSD-120). The pin says the placement is "the authority's declared choice
   *per licence class* in the affiliation's charter" (CC 2.4.1.3), and the
   declaration it describes is `licence_classes`, "each with its
   `legal_weight` stated true or false", with no placement (CC 4.4.3.12, "Who
   may license"). The draft takes the placement per class (6.2) and names no
   member (CSD-120 6.7, question 3).
7. **The typed licence payload (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Section 1: `partner_record` "replaces the
   Portal's `PartnerRecord`". The pin: "the retired `partner_record`
   (CC 3.3.9) constitutes nothing" (CC 3.4.9). The draft draws no payload.
8. **Numbers written out (card vs this repo's rule; left as vendored, proposed to CIRISRegistry).** "2·yes > N", "`quorum: 2`", "2 founders signed",
   "72 h" and "confidence ≤ 0.5" are typed by hand; this repo reads a count or
   a bound from the node and writes none (AGENTS.md, "cite, don't retype").
   The draft draws who signed, the as-of instant and the Verify chip as the
   node sends them, and states no number.
9. **Contest (card vs CC at the pin; left as vendored, open, proposed to CIRISRegistry).** Section 2: "files a `reconsideration:{grounds}` ... addressed
   to the authority". The pin names who may rule on it (CC 4.5.5; CC 4.5.4:
   "the review of a licence stays with the authority that issued it") and no
   scope it is placed at. The draft names `affiliations`, provisionally (6.2; 6.7,
   question 5).
10. **The duty's signer (card vs the cell at the pin; left as vendored, open, for CIRISConstitution).** Section 2's `duty:{kind}` is emitted by the
    authority. The pinned cell's `roles` is a gap. The draft issues it from
    the reader who may issue here, and the node says whether it admits it.
11. **The verdict and a lapsed licence (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Section 2's verdict has three
    values. The pin honours a licence "iff it has not lapsed" and the walk
    holds (CC 4.4.3.34), so a lapsed or expired licence is neither honoured
    nor one of the two refusals. The draft draws no verdict for a licence that
    is not live, and draws why instead (6.3).
12. **Section 3's server facts (card vs the server; left as vendored, for information).** v0.7.5 serves no licence route, and no
    affiliation (6.1). `POST /v1/trust-root/import` and
    `DELETE /v1/trust-root/{root_key_id}` are served (`routes.tsv`), as
    section 3 says.
13. **Placement (card vs this repo's shell; left as vendored, proposed to CIRISRegistry).** Section 2 places the page at "Communities and Businesses ›
    Rules" and "My things › Devices & keys". That was this repo's grid, which
    phase 2 of CIRISClient#547 deleted (CSD-149, "One shell"). Under the destinations shell a card with no screen yet "is
    placed by its own card under §2.2 to §2.6" (CSD-149 section 2.7), so the
    card's owner places it under one of CSD-149's destinations.
14. **The tags (card vs the tag grammar; left as vendored, CIRISRegistry's to change).** Section 2 and its `csd:states` propose tags in the older
    naming, some under a prefix no primitive owns (`list`). The draft's tags are derived from its
    instances and its flow id `licensure` (the card has no surface; `FSD/CSD5.md`,
    the tag grammar): `state_licensure_mine` and `state_licensure_issued` for
    the two lists (with `populated`, `empty`, `error`, `refused`,
    `not_on_this_node`), `row_licensure_<id>.<licence>` for a licence's row,
    `txt_licensure_<id>.<licence>` for each line of a licence,
    `chip_licensure_verdict.<licence>` and `chip_licensure_verified.<licence>`,
    `opt_licensure_<id>` for the choices, `input_licensure_<id>` for the
    fields, `btn_licensure_<id>` for the acts, and `sheet_licensure_<id>` for
    the four sheets. The `tag:` lines of
    section 2 are CIRISRegistry's to change.
15. **Words a person reads (card vs this repo's wording rule; left as vendored, a wording proposal to CIRISRegistry).** Section 2's `csd:states` sentences say "You
    hold no licences this node knows of." and "Couldn't read licences from
    this node."; a person in this client reads "this device", never "node".
    Proposed wording, for CIRISRegistry to take: "You hold no licences this
    device knows of." and "Couldn't read licences from this device. This is
    not a report that none are held." Left as vendored; the draft's `empty`
    and `error` states carry no sentence of their own.
16. **The stale-row rule (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Section 2's `asserted_at`: "a row signed more
    than 72 h ago whose standing no longer holds at receipt is
    `asserted_at_stale`, shown as refused". The pin refuses on age alone: a
    row whose admission walks a `delegates_to` chain, a licence among them,
    is refused `asserted_at_stale` when its `asserted_at` precedes the
    receiver's clock by more than the window `W`, judged once, "at the
    instant the row is first received at that node", and "The window decides
    no standing" (CC 2.6.7, `part_2_the_grammar.md:2134-2138`). Proposed: the
    field says a licence first received more than the window after it was
    signed is refused `asserted_at_stale` and is re-signed, whatever its
    standing, and names the window rather than the number (item 8). The
    draft draws a refusal by the reason id the node sends.

### 6.7 Open questions

Each stays open until the one named settles it. The draft takes no side beyond
what 6.2 marks provisional.

1. **Whether a revocation has a way back**, and so whether Revoke is
   confirmed wherever it is entered. CC 3.1.1's text says `revoked` is
   terminal and a `revocation:*` row non-rollbackable; both pinned cells say
   a withdraw undoes the row (6.5, item 1). Decides: CIRISConstitution.
2. **Which row suspends and revokes**: a status on `licensure:{authority_id}`
   (CC 3.1.1, sections 1 and 2) or a `revocation:*` row (STATE_TABLE).
   Decides: CIRISConstitution.
3. **Which id the CIRIS licence carries, and whose count signs it**, when
   `ciris-canonical` is an `infrastructure` room's name and no id, and the
   canonical services' operator is "one such affiliation" (6.6, item 2).
   Section 1's O4 (the count for the root community's later acts) stays open
   with it. Decides: CIRISConstitution; CIRISRegistry for the card.
4. **Who reinstates**: the suspended row's author alone (the cell) or the
   authority's quorum (CC 2.4, section 2). Decides: CIRISConstitution for the
   cell, CIRISServer for the door.
5. **Where a contest is placed**, so that the authority's set and its
   reviewers can read it, and what the subject sees of it afterwards
   (`contested`, text-only in STATE_TABLE). Decides: CIRISConstitution.
6. **Which member of the charter places a class's licences** (6.6, item 6;
   CSD-120 6.7, question 3). Decides: CIRISConstitution and CIRISPersist.
7. **Where the page opens for a community's licences, for a single key's,
   and for looking a key up** (6.5, items 2 and 3). Decides: CIRISRegistry for
   the card, this repo's owner for CSD-149's placement.
8. **Who may attach a duty to a licence**: the cell's `roles` is a gap.
   Decides: CIRISConstitution.
9. **Who records `surrendered` and `reduced`**, and from which page (6.5,
   item 4). Decides: CIRISConstitution for the signer; CIRISRegistry for the
   card.
10. **Where a re-emitted licence names its readers**: by `for_key_id`, one
    row per reader, naming no reader in `subject_key_ids` (CC 2.4.1.3), or
    with the readers in `subject_key_ids` (CC's `CLM-licence-audience`,
    section 2) (6.6, item 5). Decides: CIRISConstitution.
