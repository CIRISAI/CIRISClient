# CSD-121 — Members and roles (a role is a delegation, a member is a person who said yes)

**CSD**: CSD-121 · **Standard**: CSD/3 (`CIRISClient/CSD.md`) + CSD/4 (`CIRISServer/FSD/CSD4.md`, catalogue entry T6, `csd:tests` in §3a); a CSD5 draft in §6, walked by `check_csd5_drafts.py` · **Origin**: the registry fold, FSD-005
**Flow**: unwritten
**Reads with**: CSD-103 (the roster as every community has one), CSD-106 (invites), CSD-124 (the delegation a role is), CSD-043 (users on a node — not this), `COMMON_CARDS_ANALYSIS.md` (recommends FOLD INTO CSD-103 + CSD-055 §7 on adoption)
**Vendored from**: CIRISRegistry `FSD/CSD/CSD-121-members-and-roles.md`, branch `fold/org-as-affiliation`, commit `14fbcd0`. **Sections 1 to 5 are the vendored card.** Changes to them here are mechanical only: this line, `registry_sha256` re-pinned from `d58715660…` (CC rc12) to this repo's vendored rc6 registry (the re-pin step moves it with the registry; on 2026-12-21 the hash in the card is the vendored registry's, which says `1.0-rc24`), and the `csd:surface` fence relabelled plain `yaml` because the checker refuses a `proposed:` screen (CSD-108's precedent). Also: the `csd:tests` fence relabelled plain `yaml` until CIRISServer's `requirements.yaml` carries this card (`evidence/blocked_upstream.tsv`). **Section 6 is not vendored.** It was written in CIRISClient on 2026-12-21: a CSD/5 draft of this page, with its own `csd:model` and `csd:code_gaps` blocks. It is not in CIRISRegistry's copy and is proposed to CIRISRegistry, the card's owner. The clause of the header line above that names the draft was added with it. Where section 6 differs from sections 1 to 5 it says so (6.6) and leaves them as vendored.

```yaml csd:stage
stage: envisioned
owner: CIRISRegistry
```

## 1. Mission (why)

**An organization's admin can invite a person, see who has accepted, give a
member a role, narrow or end it, and see — for every role — the delegation it
is, who conferred it, and what it lets the member do; and a member can see the
same about themselves.** Serves **Autonomy** (nobody joins without their own
signed acceptance, CC 3.1.3.2) and **Justice** (a role is a scoped, attenuated,
revocable delegation, CC 4.4.3.2.8 C and CC 4.5, never a flag an administrator
sets on a user row).

**The Portal's `org_membership.role` enum becomes four presets over delegation
scopes** (FSD-005 §4; CC 3.3.9: "`OrgAdmin` / `KeyManager` / `Operator` /
`Viewer` are non-normative presets over scope sets, and admin scopes are open
vocabulary, their canonical presets published as data with the family model
manifest"): `OrgAdmin` carries `sub_delegation` +
`license` + `grant` + the affiliation's admin verbs; `KeyManager` the
key-binding right; `Operator` the operational verbs; `Viewer` nothing but
membership. The card offers the presets; the wire carries the scopes; the
receipt shows the scopes. An admin who wants a role no preset names picks the
scopes. Persist v60 (V205) dropped the `org_membership` table; the Portal's
user screens (`*OrgUser*`, `UpdateUserOrgRole`, `ListOrgMembers`) are retired,
not migrated.

**A member is a self, human or agent; the root is a human.** An agent joins through
its partnership (CC 4.4.3.4.3) and may hold a role (ciris.ai/philosophy: one
Constitution for NHI). The chain every role hangs from roots in the founders, who are
people (CC 3.4.7.3); a node is never a member of record and never a root.

**A role has a term, always.** `delegation_valid_until` is required on every edge
in an affiliation's `hierarchy` (CC 4.4.3.2.8 C); the
charter's `role_term` (CSD-120, integer days 1..=365) bounds it; re-conferral
renews it (ciris.ai/constitutional-mesh: authority "decays like everyone else's").
An edge with no term, past the ceiling, or past the charter's term is refused at
the door — persist v60 `federation_delegation_term_required` with the rule named
(`term_missing`, `term_unreadable`, `over_ceiling`, `over_role_term`; CIRISPersist#1048)
— so the card does not offer one: the founders are the roster root, not
an edge, and re-confer when terms lapse. A lapsed `moderate` role is a moderator
lapse under CC 4.5.4: the room auto-promotes or fails secure in the same step,
never an unmoderated window.

**What CC says for this card.** Admission is two consents in both kinds and an
`OrgAdmin` cannot seat anyone alone (CC 3.1.3.2; CC 3.3.9); the presets are
non-normative over scope sets (CC 3.3.9); in an affiliation every role edge is termed,
in a community only duty-bearing edges are (CC 2.4.1; CC 4.4.3.2.8 C). The admin
presets are DATA, the family model manifest carrying the config record's schema
(CC 4.4.3.2.8 "The record"), not a closed set in the text, so the four preset names
below are what the manifest ships and an affiliation may name its own; succession is
the charter's ("Succession and dissolution"): a successor seat or `dissolves_at`, and when the
last deciding seat lapses with neither the affiliation is dissolved at that instant
(every role edge ends with it; a community whose last founder leaves continues under
its protocol and may seat a founder by it).

**The floors bind power over members, not the count of voices (CC 4.4.3.2.8).**
Appointment is
"the body's signature under its protocol together with the appointee's own
`membership:acceptance` — two consents, as CC 3.1.3.2 already requires — so a
one-voice body may hire." Where the body has one deciding seat, an act against a
member — `membership:removal`, quarantine, slash, a takedown of the member's content —
"is admitted only when countersigned by a key outside the deciding seat: the designated
official where that key is not a seat, or a review-holder of the body that conferred or
oversees the affiliation; without one the act stands as a proposal in the
reconsideration path of CC 4.5.5, never as a decision." "The named-moderator duty of
CC 4.5.4 is discharged by the designated official." Two or more deciding seats decide
under their own protocol as a community does. Governance table row
`affiliation_member_action` (`governance_policy.tsv`: cosigned, the deciding seat +
one key outside it, 2/2); model `formal/affiliation/Affiliation.lean`
(`a2_one_voice_appoints_with_acceptance`, `a3_one_voice_removes_nobody_alone`,
`a3_seat_cannot_countersign_itself`, `a3_outside_countersign_admits`,
`a5_two_voices_decide_as_a_community`); wire door `CLM-affiliation-one-voice-countersign`
staged on CIRISPersist#1143. The card therefore has two sheets: the
appointment confirm names the appointee's acceptance as the second consent, and the
**member-action countersign sheet** (below) names, for a one-seat body, the outside key
that must countersign or the act files as a reconsideration proposal.

**Membership and role are two rows and two lists.** Membership is the
`membership:{stage}` sequence onto the roster (CSD-103 renders it). A role is a
`delegates_to` edge from the affiliation's root, or from a holder of
`sub_delegation`, to the member, carrying `community_id` so the term resolves
through the charter. Removing a role leaves the membership; removing the
membership (CSD-103) cascades every role, because the roster no longer names the
key the edges point at.

## 2. Surface (what)

```yaml
# csd:surface once the screen is declared in CIRISApp.kt
surface: proposed:affiliation-roles
screen: proposed:AffiliationRoles
```

Placement: Communities and Businesses › People, beside CSD-103's roster
(`AffiliationsRoster`). One row per member; the role chips on the row open this
card's role sheet.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "membership:{stage}"
    bind: {stage: acceptance}
    use: display-only
    type: timestamp
    example: "2026-10-08T14:02:11Z"
    renders: "'Member since' — the instant of THEIR acceptance row, never the inviter's proposal"
    tag: "proposed:txt_member_since_*"
  - ceg: x_private:role_preset
    use: emit
    type: "enum[OrgAdmin,KeyManager,Operator,Viewer,custom]"
    example: "KeyManager"
    renders: "the preset chip; picking one fills the scope set below and shows it before signing"
    tag: "proposed:select_role_preset_*"
  - ceg: x_private:delegated_scope
    use: emit
    type: "list[string]"
    example: ["sub_delegation", "license"]
    renders: "'May do' — the scope set on the edge, each scope glossed in the CC 4.4.3.4.3 words; TIGHTEN-ONLY against the conferrer's own scope (CC 4.5)"
    tag: "proposed:list_role_scope_*"
  - ceg: x_private:conferred_by
    use: display-only
    type: string
    example: "wa-admin-2b1c"
    renders: "'Conferred by' — the delegator's key; 'the founders' when the edge is cosigned by the quorum"
    tag: "proposed:txt_role_conferred_by_*"
  - ceg: x_private:delegation_depth
    use: display-only
    type: int
    example: 2
    renders: "'2 steps below the founders' — the chain above this role, capped at 5 (CC 4.1.1); an admin approving a role sees whether it is direct or a sub-delegation"
    tag: "proposed:txt_role_depth_*"
    assert:
      number: {"proposed:txt_role_depth_*": {min: 1, max: 5}}
  - ceg: x_private:delegation_valid_until
    use: emit
    type: timestamp
    example: "2027-01-06T00:00:00Z"
    renders: "'Until' — required, at most the charter's role_term days from now (ceiling 365); an expired role confers nothing and reads 'expired — renew?'; renewal is a new edge; the door's refusal is shown by its rule name"
    tag: "proposed:input_role_until_*"
  - ceg: x_private:member_action_countersign
    use: emit
    type: "enum[not_needed,designated_official,review_holder,proposal_only]"
    example: "designated_official"
    renders: "on removal / quarantine / slash / takedown of a member in a ONE-seat body: 'This organization has one deciding seat, so this act needs a countersign from outside it: {designated official} / {review-holder of the overseeing body}' with the signer picked; with none available the sheet says 'This will be filed as a reconsideration proposal (CC 4.5.5), not decided' — never a silent refusal; `not_needed` for two or more seats (their protocol carries the second voice)"
    tag: "proposed:sheet_member_action_countersign_*"
  - ceg: x_private:role_revoke_cascade
    use: display-only
    type: "list[string]"
    example: ["wa-clerk-77a0", "wa-clerk-9c13"]
    renders: "in the revoke confirm: 'Ending this role also ends 2 roles it conferred' — the subtree a withdrawal severs (CC 4.5), named before the act"
    tag: "proposed:sheet_role_revoke_cascade_*"
```

**The depth row is the one CSD-055 could not fill** (`delegation_depth:
unconfirmed, blocked_by CIRISServer#663`). This card has the same dependency and
says so in §3; it cannot pass `building` until a chain read exists. CSD-055 §3
also records that `GET /v1/auth/device/grants` carries no `expires_at` although
every edge has a term; the required-term rule above depends on that wire gap
closing in the same read.

```yaml csd:states
populated: {tag: "proposed:list_affiliation_roles"}
empty:     {tag: "proposed:txt_roles_empty", renders: "No roles conferred yet — every member is a member only. The founders hold the root."}
loading:   {renders: "the frame with a progress affordance and NO sentence"}
error:     {tag: "proposed:txt_roles_error", renders: "Couldn't read roles from this node, so this list is not complete."}
```

## 3. Contracts (who)

| What | Route | Owner | State |
|---|---|---|---|
| invite / accept / remove a member | CSD-106 / CSD-103 routes (`/v1/communities/{id}/…`) | CIRISServer | confirmed by those cards; an affiliation's invitations ride `GroupScope::Affiliations` (0.5.225) |
| confer a role (write a `delegates_to` with `community_id`, from a member with `sub_delegation`, or cosigned by the founders' quorum) | none at affiliation scope today (`POST /v1/auth/device/delegate` keeps one scope and a 600 s term) | CIRISServer | `blocked_by: CIRISServer#752` (the doors) |
| read roles with chain and depth | none (`GET /v1/auth/device/grants` is a flat list of device grants) | CIRISServer | `blocked_by: CIRISServer#663` |
| end a role (a `withdraws` on the edge) | none | CIRISServer | `blocked_by: CIRISServer#752` |
| scope attenuation, depth cap, cycle refusal and the term enforced at admission | CIRISPersist | CIRISPersist | confirmed — persist v60 (#1031 cycle, #1032 term lens, #1048 `federation_delegation_term_required`); `CLM-delegation-term` staged on CIRISServer#752 / CIRISEdge#896 |
| the three CC 3.3.9 kinds retired | CIRISPersist V205 | CIRISPersist | confirmed — persist v60; CC 3.3.9: "retired by amendment (CC 4.5.1): their names stay in this section so citations resolve, no substrate admits them as record kinds" |
| a one-seat body's act against a member admitted only with an outside countersign (`affiliation_member_action`, 2/2); appointment = protocol signature + acceptance | CIRISPersist | CIRISPersist | `blocked_by: CIRISPersist#1143` (`CLM-affiliation-one-voice-countersign` staged there) |

## 3a. Topology (CSD/4)

T6 is the entry (CSD4.md §2). `requirements.yaml` carries no CSD-121 yet; the
block is the entry the server must add (README, asks of CIRISServer) before the
card can claim it, and `check_csd4` reports the absence by name until then.

```yaml
# `csd:tests` upstream. Relabelled plain `yaml` by the vendoring: CIRISServer's requirements.yaml
# (pinned here at v0.5.233, and still at v0.5.245) carries no CSD-121, and a card may not claim tests
# the server does not carry (evidence/blocked_upstream.tsv). The label returns with the server's entry.
CSD-121:
  catalogue_version: 3
  topology: T6
  tests:
    roster:
      at: [community.formed, community.member]
    role_is_a_chain:
      at: [delegation.chain, community.member]
    term_lapsed:
      at: [delegation.link.expired]
```

**What the vocabulary lacks for this card.** `term_lapsed` holds only in T18
(`delegation_expire`, known red on CIRISServer#751); the planner reselects it and
says so. The role edge is T6's `delegation` relation, refused today because
"`POST /v1/auth/device/delegate` writes owner→actor only; a chain needs the
delegate's own act". No atom says a delegation was *refused* (a scope not held, a
missing term): CSD4_EVALUATION §4.2's `cannot_act(person, op, reason)` negative is
the missing piece, listed in the README's asks.

## 4. Flow

Unwritten at `envisioned`. The chain a flow will drive: founders confer
`OrgAdmin` on A → A confers `KeyManager` on B → A tries to confer a scope A does
not hold and is refused → A tries a term of 400 days and is refused
`over_ceiling` → the founders end A's role → B's role is gone, by cascade, and
the card showed that it would be before the act.

## 5. Acceptance

Unsigned. Not tested here: the roster's DEK rotation on removal (CSD-102), the
user accounts on a node (CSD-043, a different thing: a login, not a membership).

## 6. Added in CIRISClient: the screen as a function of its inputs (a CSD/5 draft, proposed to CIRISRegistry)

**This section is not part of the vendored card.** Sections 1 to 5 are
CIRISRegistry's, as vendored. This section was written in CIRISClient on
2026-12-21 and is proposed to CIRISRegistry, the card's owner. Until
CIRISRegistry takes it, it is this repo's reading of the card and nothing more,
and where it differs from sections 1 to 5 it says so (6.6) and changes nothing
there.

It writes the page as the three CSD/5 blocks of `FSD/CSD5.md`: what the page
reads, what it draws in each state, and what a person can do there. Nothing in
`client/` draws this card (the code gap `roles-screen-not-built` below), and
`check_csd5.py` ties a card to its code through the tags its Kotlin draws, so
the card cannot be gated. The blocks are under draft fences and
`packaging/check_csd5_drafts.py` walks them: every state they allow, held to
the laws a gated card is held to (8,365 states on 2026-12-21). A draft has no
TLA+ module and no cases. The blocks move into gated fences when a screen is
built and its Kotlin file is named in the view. What the walked blocks leave
out is in 6.5, and the open questions, each with who decides, are in 6.7.

**What was read, and what was not.** Everything here was read from source:
CIRISServer v0.7.5 (`d8beb4f`), CIRISConstitution at this repo's pin
(`6fb9daef`; the vendored registry says `1.0-rc24`) and this repo's `client/`
(`CIRISApp.kt`, where the screens are declared, and `CIRISApiClient.kt`, the
removal and how its answer is sorted). CIRISRegistry's own tree was not read;
of it, only the copy vendored above.
**Nothing was observed on a running node.** A v0.7.5 node has no affiliation
to open this page for (6.1); a 0.5.x node was not read, and section 3 says
its invitations rode `GroupScope::Affiliations`.

### 6.1 The routes

The served routes are CIRISServer v0.7.5's `python/ciris_server/routes.tsv`
(242 routes). None of them has a role, an officer, a countersign or an
affiliation in its path.

| What the page does | Route | On CIRISServer v0.7.5 |
|---|---|---|
| read the body and its members (`group`) | `GET /v1/communities/{community_id}` | Served, for a community room. Every room is `tier: community` (`src/communities.rs:281`), and founding with another tier is refused 400 `community.tier_unknown` (`:401`), so there is no affiliation to read: **0.6: pending (CIRISServer#752)**. Affiliations are not in 0.6.0 (the owner's ruling of 2026-12-02 on CIRISServer#919). The answer sends `joined_at: null` for every member (`:306`, CIRISServer#650), the role words `founder` and `member` and no `officer` (`role_of`, `:256`), and nothing of the charter (no `role_term`, no designated official, no `overseen_by`; CIRISServer#649). |
| read the roles of the body, each with its chain, term and state (`roles`) | none | **0.6: pending (CIRISServer#663)**. `GET /v1/auth/device/grants` is a device's own grants, and v0.7.5 answers it 501 `auth.delegation_unavailable` (`src/compose.rs:1345`, `src/not_in_0_6.rs:25`). |
| confer a role (`confer`) | none | **0.6: pending (CIRISServer#752)**. `POST /v1/auth/device/delegate` answers the same 501. |
| accept a role offered to you (`accept`) | none | **0.6: pending (CIRISServer#752)**. |
| end a role, or lay down your own (`end_role`) | none | **0.6: pending (CIRISServer#752)**. `POST /v1/auth/device/revoke` answers the same 501. |
| remove a member (`remove`) | `DELETE /v1/communities/{community_id}/members/{key_id}` | Served, for a community room (CSD-103 sections 3 and 3.2, A3; `remove_member`, `src/communities.rs:549`). Naming the reader's own key is a resignation (`:562`), so the page offers Remove on other people's rows only. Short of the room's count the node has already signed and stored the reader's voice (in a private room it also carries it to the other members), and answers 409 `community.quorum_pending` with no envelope; the member stays on the roster (`src/rooms.rs:7658-7688`). That answer is the write's `held` kind, drawn as a removal that waits and never as a refusal, as the client already sorts it (`CIRISApiClient.kt`, `communityChangeOutcome`, which returns `CommunityChangeOutcome.Pending` for that reason id). That an affiliation with one deciding seat holds the act for an outside countersign, and says who may give it: **0.6: pending (CIRISServer#752, CIRISPersist#1143)**. |
| the outside key's countersign | none | **0.6: pending (CIRISServer#752, CIRISPersist#1143)**. Not an act of this page (6.7, question 5). |

### 6.2 What the model says, and what that changes on this page

The cells below are cited from the pinned model, not retyped;
`check_csd_model.py` holds them to `packaging/model/`.

```yaml csd:model
# The role edge (CC `formal/STATE_TABLE.tsv`). On this page: `live` is a role in force; `expired` one past its term;
# `withdrawn` one that was ended, which leaves the list; `refused` one the door did not admit, drawn as the write's
# refusal with its reason id. The draft's `offered`, `held` and `ending_held` are not states of this variable
# (6.6, item 9).
- var: delegation.link
  states: 'live withdrawn expired refused'
# Conferring, and the member's own yes. `confirm` is the cell's boolean; its `when` is `if_widens`.
- act: 'trust:{job}:{version} authorize'
  roles: 'self'
  policy: 'selfAct'
  confirm: 'true'
# Ending: the one who conferred it, or the one who holds it.
- act: 'trust:{job}:{version} withdraw'
  roles: 'author subject'
  policy: 'selfAct'
  confirm: 'false'
# Removing a member. These are the cell's values over every stage; at stage `removal` it names `member` as the
# signer and is confirmed, and its count has a case of its own for an affiliation with one seat.
- act: 'membership:{stage} attest'
  roles: 'founder member self'
  policy: 'cosigned'
  confirm: 'true'
```

* **Which family a role edge is. Provisional.** Section 1 says a role is a
  `delegates_to` edge. `delegates_to` is a row type; a write names the family
  its `dimension` carries, and the pin points two ways.
  For `self:delegates_to`: CC 2.4.1.2's table gives "a capability delegation,
  a moderator's seat, a steward-binding" that family, and CC 3.1.3 says "A
  person's scoped delegation carries its scope in `scope` and
  `delegation_purpose`, under the labels above".
  For `trust:{job}:{version}`: the same CC 3.1.3 lists `self:delegates_to`
  under "Retired delegation labels", closed to an owner's own row and to "an
  affiliation's counted appointment of an officer", and says "a root's grant
  of a scope is `trust:confers:v1`"; `manifests/reactions.json` gives
  `trust:{job}:{version}`, at scope `affiliations`, the required term
  (`delegation_valid_until`, at most `charter.role_term`, citing
  CC 4.4.3.12) and has no entry for `self:delegates_to`;
  `manifests/family_model.json` says a `trust:confers` row may be a deputy's
  edge and leaves that open for `self:delegates_to` (`may_carry_under`: "a
  sentence saying whether a deputy's edge may carry this label, which claims
  no job, or always rides `trust:confers:v1` as a scope-carrying grant"); and
  the transition table gives `trust:{job}:{version}` the three transitions a
  role needs (authorize, supersede, withdraw) and `self:delegates_to` one,
  authorize.
  The way back of a `self:delegates_to` row is the structural `withdraws`,
  which the table does not list as a transition, so a write that ends such an
  edge has no cell to be read against (tried on a copy of this card:
  "`transitions.json` has no `withdraw` transition for `self:delegates_to`").
  The draft's three role writes therefore name `trust:{job}:{version}`.
  CIRISConstitution decides (6.7, question 1). Both families' `authorize`
  cells read the same way for L6, so the shape of the page does not turn on
  the answer; the family named in the three rows does.
* **Conferring is one step.** The cell is confirmed only when the row widens,
  and a row placed at the scope of the surface it is entered on does not widen
  (the table's `widens_when`, CC 4.5.13). A role conferred from the
  affiliation's own page lands at `affiliations` and is entered there, so
  `confer` is `confirm: false` and one press of an Action. Section 1's
  "appointment confirm" is therefore not a sheet here. What it was to say is
  drawn in the form, beside the Action: who the role is for (`form_for`), the
  scope set (`scope`), the term (`until`), and that the role is in force only
  once the member accepts it (`form_consent`).
* **The member's yes is one step. Provisional.** A delegation that carries a
  scope seats its delegate only with the delegate's own consent
  (CC 4.4.3.19, CC 2.7.5). CC 2.6.1.9 gives that consent two forms: "a second
  statement over the same payload, signed by the delegate", or "a
  `membership:acceptance:v1` row the delegate signs that answers the offer".
  The draft's `accept` is the first: the same family and verb as the
  conferral, one step. Under the second it would be a `membership:{stage}`
  attest at stage `acceptance`, which the table confirms at every scope, and
  Accept would be the confirm of a sheet (tried on a copy of this card: the
  gate then says `accept` must be confirmed). Which form a node takes is not
  stated anywhere this section could read (6.7, question 2).
* **Ending is one step.** Every `withdraw` cell is `confirm: false`: a way out
  takes no confirm (L6). Section 2's "revoke confirm" is therefore not a sheet
  here. What ending severs is drawn beside the End Action before the press, in
  the `cascade` slot of the role's `chain`.
* **Removing a member is confirmed.** `membership:{stage}` attest is confirmed
  at stage `removal` at every scope, so `remove` is sent only from the confirm
  of a sheet. That sheet is section 1's member-action countersign sheet.
* **Who signs, and who counts.** The table gives `authorize` to `self` and
  `withdraw` to the author or the subject. What an affiliation counts is
  CC 4.4.3.12's: its deciding seats are its officers, and a body with one
  officer needs a countersign from outside the officers for every counted act
  but admitting a member. For a removal the table has that case
  (`leaf=removal & group=affiliations & seats=one`). For the conferral or
  withdrawal of a `license` seat, which the same section counts, the family
  model's `count` cell for `trust:{job}:{version}` is a gap
  (CIRISConstitution#286), so the model does not say it (6.7, question 4).
  Ending has the same gap from the other side: the table's `withdraw` cell is
  one signature by the author or the subject (`selfAct`, its source
  `code-v61`), and CC 2.7.5 says of a duty a body placed that "the bound voice
  that ends the relation alone is the body, never one of its members". So an
  officer who was one of the voices of a conferral does not end it alone
  (CIRISConstitution#287), and the draft's End by its conferrer is taken and
  may then wait (`ending_held`, 6.3). The page states no number of seats or of
  signatures; the node says what an act needs (`group.countersign`, and a
  role's `held` and `ending_held` states).

### 6.3 Notes on the blocks

* **One body, one member, one role.** The page is opened for one affiliation,
  which is its input and not a list it picks from. `per:` instances are
  checked for one element, so each carried value of `group` but `kind` and
  `countersign` (the body's), and each carried value of `roles` but `kind`,
  `confers` and `any`, stands for "this element has it".
* **No circle context.** The page is an affiliation's and no other circle's.
  Each row is placed at `affiliations` and entered there.
* **The `where:` lines are the reads' own consistency,** and all but one are
  no claim about a server: a value of an element is at rest where there is no
  element to have it, `removes` is said of another person's row only, and
  `countersign` rests at `unsaid` where no Remove draws it. The one claim is
  `not (roles.mine and roles.by_me)`, the draft's reading of section 3's
  cycle refusal and of CC 2.7.5 (`roles.mine`, below); a body's count that
  names one of its own voices is question 10 (6.7). No server serves `roles`
  or an affiliation, so there is no source for more (6.1).
* **Two reads, one page.** `group` is CSD-103's read, the body and its
  members. `roles` is the read no server serves. Each has its own state block,
  so a page whose roles could not be read still draws its members and says the
  roles are not known. Section 2 puts a role's chip on its holder's member
  row; the model draws a role from `roles` alone, so a role is drawn (naming
  its holder) even where the members could not be read. Where the chip sits is
  layout.
* **A bare 404 on `roles` is not an empty list.** A node that answers the
  roles read with no reason id does not serve it: the block draws
  `not_on_this_node`, never `empty`. That is every node today. The value is
  backed by the code gap; it leaves the model when a server serves the read
  and every node this card meets has it.
* **`group.other`, `group.removes`.** `other`: the member row is another
  person's. `removes`: the reader also holds a deciding seat of this body. A
  role does not give that: "A delegated holder never stands in for the
  `consensus_protocol` on a roster or config change" (CC 3.3.9). A person's
  own row offers no Remove and no role form; leaving is CSD-102's. v0.7.5
  sends no `officer` role, so `removes` is never true on it.
* **`group.countersign`.** What the node says a removal needs here. `unsaid`:
  the node sent nothing about it (every node today). `not_needed`: the body
  has more than one officer, and its own rule carries the second voice.
  `designated_official`, `review_holder`: the body has one officer, and the
  key that may countersign is the designated official its record names, or a
  holder of `review` over the body its `overseen_by` names. `proposal_only`:
  one officer and no such key, so the act is held as a proposal in the
  reconsideration path (CC 4.4.3.12). The values are section 2's, plus
  `unsaid`. Only drawn lines read it.
* **`roles.confers`.** The reader may confer a role here: a deciding seat, or
  a role in force that carries `sub_delegation`. A reader who may not sees no
  form and no way to open one (L5: an act that is not the reader's is absent).
* **`roles.state`.** `live`: in force. `offered`: conferred, and waiting for
  the member's own yes. `held`: conferred, and waiting for other voices, the
  body's count or the outside countersign; not in force. `ending_held`: in
  force, and an ending of it waits for other voices: the body's count, where
  the body conferred it (CC 2.7.5, 6.2), or the outside countersign
  (CC 4.4.3.12, "One officer", names the conferral and the withdrawal of a
  `license` seat). `expired`: past its term; it confers nothing, and
  renewing it is a fresh conferral (CC 4.4.3.12 C). A role that was ended is
  not listed.
* **`roles.mine`, `roles.by_me`.** The role is the reader's own, or the
  reader conferred it (alone, or as one of the seats whose count did). They
  are the table's `subject` and `author`, the two who may end it. On a role
  that a body's count conferred the row's author is null (CC 2.6.1.3), so
  there `by_me` says only that the reader was one of the voices and is not
  the withdraw cell's `author` (CIRISConstitution#287; 6.7, question 4). A
  person does not confer a role on themselves: one conferrer's edge to
  itself is a cycle, which the door refuses (section 3), and in a count "no
  key admits itself" (CC 2.7.5). So the draft reads the two as never both
  true, and the form is offered neither on the reader's own row nor for the
  reader's own expired role. Whether a body's count may confer a role on one
  of the officers who sign it is not settled (6.7, question 10).
* **A role's own lines.** `role_open` opens them, one role at a time. Accept
  and End are drawn only with them open, so what is accepted or ended (the
  scope set, the term, who conferred it, and what ending it severs) is on the
  page at the press. The holder may lay down any role that has not expired;
  the conferrer may end one unless an ending of it already waits.
* **The form.** `confer_open` opens it from another person's member row, and
  `renew` from an expired role. A preset fills the scope set and the person
  may take scopes out of it (`scopes: picked`); `custom` starts from none.
  Changing the preset drops the picks. Only scopes the conferrer holds are
  offered (CC 4.5.5: a child's scope is within its parent's); a scope the
  reader may not give is absent, not disabled. The wire carries the scope
  set, not the preset's name (section 1): `preset` and `scopes` together are
  that set, and with `until` they are what `confer` sends, each drawn by its
  own control at the press (L12). The `until` field carries the `ceiling`
  slot (the charter's `role_term`, drawn before the node refuses; no read
  sends it today, and the client writes no number of its own in its place)
  and the `error` slot (the node's refusal of the term). A refused conferral leaves the form
  open with what was typed; an answer that it was taken, or no answer, closes
  it and reads the roles again.
* **The Confer Action is drawn only where it can be pressed.** The bundle has
  no sentence that says why it could not be (6.5), and the draft invents none.
* **The removal sheet.** `remove_open` opens it from a member's row. Its
  facts: who is removed and from which body; that every role the member holds
  here ends with the membership (section 1, "removing the membership cascades
  every role"); and what the node said the act needs, which is exactly one of
  five lines: the body's own count (`remove_by_count`, the numbers as the node
  sent them), or one of the four `countersign_*` lines. The sheet sends no
  pick of a countersigner (6.6, item 6). The second fact is section 1's, and
  the pin says it only in part: "An end of the holder's stay ends the duty
  seats conferred in that end's past, whether the end is the holder's own
  leave or a counted removal from the roster" (CC 4.5.4, of a room's duty
  seats, which an affiliation's `hierarchy` generalises, CC 4.4.3.12 C),
  while "A deputy needs no membership" (CC 4.5.5). The table's `change` cell
  for a removal names a re-key and, for the last seat, the end of the
  roster, and no cascade of `trust:{job}:{version}`; the withdrawal of a
  `group:roster` names one (`cascade=trust:{job}:{version}/under:lapsed`,
  CC 4.4.3.12). Which of a member's roles a removal ends is therefore not
  settled (6.7, question 11). The first two facts are the sheet's own fact
  slots, its wording, which the model does not guard; when a read says which
  roles end, the second names those and states no rule of its own.
* **What a write's answer says.** `said` is `*_taken` when the node took the
  act (a 2xx), `refused` with the reason id it sent, `failed` on no answer.
  A removal has one answer more, `removal_held`: the node signed the reader's
  voice, kept it, and holds the removal for the voices it still needs (the
  write's `held` kind; v0.7.5 answers it 409 `community.quorum_pending`, 6.1).
  It is drawn as a removal that waits, never as the node's no, and the member
  is still listed when `group` is read again. "Taken" is not "decided": a
  conferral waits for the member, and may wait for other voices; an ending
  may be held for a countersign. What the 2xx says beyond that is not
  modelled. After each the page reads again (a conferral, an acceptance and
  an ending read `roles`; a concluded removal reads both, a held one
  `group`), and the role's state and the member list say what the node
  holds.
* **Reading again.** `load` is the page asking when it is opened. `refresh`
  is absent while the form is open, so a press does not drop what was typed;
  it closes a role's open lines and clears the note of the last act.
* **Not modelled.** Inviting a person and accepting an invitation (CSD-106,
  CSD-103; section 3 says so). The outside key's countersign, and where that
  person is asked for it. Adding a voice to a conferral the body's count
  holds. The acting officer taking back a held removal or a held ending
  (CC 4.4.3.12: "The acting officer's withdrawal of the act clears it"); a
  held conferral is taken back with End, which its conferrer is offered on a
  `held` role. Which removals already wait, and on whose voices: the v0.7.5
  room read says how many voices a removal needs (`removal.voices_needed`,
  `src/communities.rs:321`) and lists no held removal; the room's pending
  list (`GET /v1/chat/{id}/pending`, CSD-106 R7) does, as `leaf: removal`
  rows with their voices. Decided (the client lead, CIRISClient#605): the
  roster flags the member "Removal waiting" with the voices the node sent
  and how many the rule needs, and does not offer Remove again while it is
  held (CSD-103 `member_removal`). This page has no act that adds a voice
  to a held removal, so none is offered in its place and the flag says
  "Waiting for the others"; such an act, when it comes, is drawn there. Narrowing a role (6.5). An
  officer's seat, which is a role of the membership itself and is taken away
  as a removal is (CC 4.4.3.12). Quarantine, slash and takedown of
  a member, which are moderation's acts and not this page's (CSD-065); in a
  body with one officer their sheets owe the same countersign lines. A role
  offered to an agent, which needs its owner's consent as well
  (CC 4.4.3.19). A role with more than one parent, which CC's `hierarchy`
  allows: `conferred_by` and `depth` are written for one. A dissolved
  affiliation, whose role edges all end with it (CC 4.4.3.12, "Succession and
  dissolution"); no read says it. A role admitted with a term past the
  charter's `role_term` (6.6, item 3). The names (a member's, a conferrer's):
  a person is shown the name the node serves, and a key only behind details
  (CIRISClient#406). More than one role or member at once, wording and layout.

### 6.4 The blocks

```yaml csd:code_gaps
- id: roles-screen-not-built
  card: 'a page of one affiliation''s members and their roles: it reads the roles of the body (each with its chain, its term and its state) and confers, accepts and ends them'
  code: 'no screen draws this card and no client call reads roles at affiliation scope, so the draft''s read `roles` is `via: none` and carries `kind = not_served` for every node there is today: CIRISApp.kt declares AffiliationsRoster (CSD-103''s roster) and no AffiliationRoles'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_until: 'AffiliationRoles'
  blocked_on: 'CIRISServer#752, CIRISServer#663 (as section 3 cites them: no route confers, reads or ends a role at affiliation scope)'
```

```yaml csd5-draft:inputs
local:
  # The role form is open: for the member whose row opened it, or for the holder of the expired role being renewed.
  forming: {type: bool, lives_while: can_confer}
  # The preset picked. The four names are CC 3.3.9's (section 1); `custom` is a scope set the person picks.
  preset:  {type: enum, values: [none, org_admin, key_manager, operator, viewer, custom], lives_while: forming}
  # The scope set as the person changed it. `none`: the picked preset's own set, untouched (for `custom`, nothing yet).
  scopes:  {type: enum, values: [none, picked], lives_while: "forming and preset != none"}
  # "Until": the instant the role ends.
  until:   {type: text, lives_while: forming}
  # One role's own lines are open (section 2's "role sheet").
  viewing: {type: bool, lives_while: has_roles}
  # What the last act came to. `*_taken`: the node took it (a 2xx), which is not yet "decided" (6.3).
  # `removal_held`: the node signed the reader's voice and holds the removal for more voices (6.3). `refused`: the
  # node's refusal, by its reason id. `failed`: no answer at all.
  said:    {type: enum, values: [none, confer_taken, accept_taken, end_taken, removal_taken, removal_held, refused, failed], keyed_on: reason_id}
reads:
  # GET /v1/communities/{community_id}: the body the page was opened for, and its members (CSD-103's read).
  # `shown`: the node served it. `gone`: 404 `community.not_found`, `community.left` or `community.removed`
  # (v0.7.5 `room_as_member`, src/communities.rs:175-202): the reader is not in it, or no longer, or it is not there.
  # `refused`: any other refusal, by its reason id (409 `community.seating` among them). An answer with no reason id
  # is `failed`.
  group:
    via: {verb: GET, path: "/v1/communities/{community_id}"}
    of: []
    carries:
      kind:        {type: enum, values: [shown, refused, gone], keyed_on: reason_id}
      # This member row is another person's, not the reader's own.
      other:       {type: bool, facet: data}
      # The reader holds a deciding seat of this body, and this member row is another person's.
      removes:     {type: bool, facet: data}
      # What the node says a removal needs here (6.3). `unsaid`: it sent nothing about it.
      countersign: {type: enum, values: [unsaid, not_needed, designated_official, review_holder, proposal_only]}
    where:
      - "group.kind = shown or not group.other"
      - "group.other or not group.removes"
      - "group.removes or group.countersign = unsaid"
  # The roles of this body. No server serves this read (6.1) and no client call makes it.
  # `shown`: the node answered with the roles. `refused`: a refusal by its reason id.
  # `not_served`: a 404 with no reason id, a node without the route, which is every node today.
  roles:
    via: none
    gap: roles-screen-not-built
    of: []
    carries:
      kind:    {type: enum, values: [shown, refused, not_served], keyed_on: reason_id}
      # The reader may confer a role here: a deciding seat, or a role in force that carries `sub_delegation`.
      confers: {type: bool, facet: data}
      # At least one role is listed.
      any:     {type: bool, facet: data}
      # This role's state (6.3).
      state:   {type: enum, values: [live, offered, held, ending_held, expired]}
      # This role is the reader's own.
      mine:    {type: bool, facet: data}
      # The reader conferred this role, alone or as one of the seats whose count did.
      by_me:   {type: bool, facet: data}
    where:
      - "roles.kind = shown or (not roles.confers and not roles.any)"
      - "roles.any or (roles.state = live and not roles.mine and not roles.by_me)"
      - "not (roles.mine and roles.by_me)"
writes:
  # No route (6.1): 0.6: pending (CIRISServer#752). The row is the model's reading, provisional (6.2).
  # The scope set sent is the one `preset` and `scopes` say; the preset's name is not sent.
  confer:   {sends: [preset, scopes, until], row: {family: "trust:{job}:{version}", verb: authorize, scope: affiliations}, entered_at: affiliations, confirm: false, observed_by: roles}
  # The member's own yes to a role offered to them: their statement over the same row, provisional (6.2). No route (6.1).
  accept:   {sends: [], row: {family: "trust:{job}:{version}", verb: authorize, scope: affiliations}, entered_at: affiliations, confirm: false, observed_by: roles}
  # The conferrer ends a role, or its holder lays it down. No route (6.1).
  end_role: {sends: [], row: {family: "trust:{job}:{version}", verb: withdraw, scope: affiliations}, entered_at: affiliations, confirm: false, observed_by: roles}
  # CSD-103's removal, at an affiliation. The route is served for a community room; the one-seat hold is pending (6.1).
  # The row is CC's cell, as CSD-103 section 3.3 has it; the server source does not state the family string.
  # Its answer has two kinds. `removed`: 200 `{op: remove}`, the removal concluded. `held`: the node signed the
  # reader's voice and holds the removal for more voices (the body's count, or the outside countersign); v0.7.5 says
  # so for a community room as 409 `community.quorum_pending` with no envelope, after the row is signed and stored
  # (src/rooms.rs:7658-7688), and the client already sorts that answer apart from a refusal
  # (CIRISApiClient.communityChangeOutcome, CommunityChangeOutcome.Pending). It is never drawn as the node's no.
  remove:   {via: {verb: DELETE, path: "/v1/communities/{community_id}/members/{key_id}"}, sends: [], row: {family: "membership:{stage}", verb: attest, scope: affiliations}, entered_at: affiliations, stage: removal, confirm: true, answers: [removed, held], observed_by: group}
defs:
  listed:      "group = ok and group.kind = shown"
  roles_shown: "roles = ok and roles.kind = shown"
  has_roles:   "roles_shown and roles.any"
  can_confer:  "roles_shown and roles.confers"
  role_open:   "has_roles and viewing"
  form_ready:  "forming and preset != none and until != blank and (preset != custom or scopes = picked)"
```

```yaml csd5-draft:view
flow: affiliation_roles
kotlin: []
instances:
  - {id: page, primitive: CardShell}
  # The body and its members, as the node served them.
  - id: group
    primitive: StateBlock
    of: group
    states:
      idle:      "group = idle"
      loading:   "group = pending"
      error:     "group = failed"
      refused:   "group = ok and group.kind = refused"
      gone:      "group = ok and group.kind = gone"
      populated: listed
  - {id: member, primitive: ItemRow, of: group, per: member, present: listed}
  # "Member since": the instant of the member's own acceptance where the node sent it, else that this node did not send it.
  - {id: member_since, primitive: FieldRow, of: group, per: member, present: listed}
  # The roles. Section 2's sentences are `empty` and `error`; `loading` draws the frame and no sentence.
  - id: roles
    primitive: StateBlock
    of: roles
    states:
      idle:             "roles = idle"
      loading:          "roles = pending"
      error:            "roles = failed"
      refused:          "roles = ok and roles.kind = refused"
      not_on_this_node: "roles = ok and roles.kind = not_served"
      empty:            "roles_shown and not roles.any"
      populated:        has_roles
  - {id: role, primitive: ItemRow, of: roles, per: role, present: has_roles}
  # The role's state, as the node's token: in force, offered, held, an ending held, expired.
  - {id: role_state, primitive: Chip, of: roles, per: role, present: has_roles}
  # Whom or what a role waits for, as the node says it: the member's yes, other voices, or the outside countersign.
  - {id: role_waits, primitive: FieldRow, of: roles, per: role, present: "has_roles and roles.state in [offered, held, ending_held]"}
  # One role's own lines. "May do": the scope set on the edge. "Conferred by": the conferrer's name, or the body's
  # deciding seats where the edge is their counted act. "Until": the term. The depth, and the chain above the role
  # with what ending it severs (`cascade`), each as the node sent it.
  - {id: may_do, primitive: FieldRow, of: roles, per: role, present: role_open}
  - {id: conferred_by, primitive: FieldRow, of: roles, per: role, present: role_open}
  - {id: role_until, primitive: FieldRow, of: roles, per: role, present: role_open}
  - {id: depth, primitive: FieldRow, of: roles, per: role, present: role_open}
  - {id: chain, primitive: LineageChain, of: roles, per: role, slots: [link, cascade], present: role_open}
  # The role form. Who it is for, and that the role is in force only once that person accepts it.
  - {id: form_for, primitive: FieldRow, present: forming}
  - {id: form_consent, primitive: FieldRow, present: forming}
  - {id: preset, primitive: Choice, var: preset, present: forming, on_change: [{set: {scopes: none}}]}
  # The scope set: the preset's, each scope with its gloss, which the person may narrow. On a screen its options are
  # the scopes themselves; the model keeps only whether the person changed the set.
  - {id: scope, primitive: Choice, var: scopes, present: "forming and preset != none"}
  - {id: until, primitive: Field, var: until, slots: [ceiling, error], present: forming}
  # What the last act came to (6.3).
  - {id: confer_taken, primitive: FieldRow, present: "said = confer_taken"}
  - {id: accept_taken, primitive: FieldRow, present: "said = accept_taken"}
  - {id: end_taken, primitive: FieldRow, present: "said = end_taken"}
  - {id: removal_taken, primitive: FieldRow, present: "said = removal_taken"}
  # A held removal: the reader's voice is signed and kept, and the member stays listed until the voices it waits for
  # are given. Never drawn as a refusal.
  - {id: removal_held, primitive: FieldRow, present: "said = removal_held"}
  - {id: refusal, primitive: FieldRow, present: "said = refused"}
  - {id: write_unknown, primitive: FieldRow, present: "said = failed"}
  # Section 1's member-action countersign sheet: the confirm of a removal.
  - id: remove
    primitive: ConfirmSheet
    while: "listed and group.removes"
    shows: []
    confirm:
      - issue: remove
        on_ok:
          removed: [{set: {said: removal_taken}}, {ask: group}, {ask: roles}]
          held:    [{set: {said: removal_held}}, {ask: group}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed}}, {ask: group}, {ask: roles}]
  # What the node said this removal needs, drawn in the sheet: exactly one of these five.
  - {id: remove_by_count, primitive: FieldRow, of: group, present: "sheet = remove and group.countersign = not_needed"}
  - {id: countersign_official, primitive: FieldRow, of: group, present: "sheet = remove and group.countersign = designated_official"}
  - {id: countersign_reviewer, primitive: FieldRow, of: group, present: "sheet = remove and group.countersign = review_holder"}
  - {id: countersign_proposal, primitive: FieldRow, of: group, present: "sheet = remove and group.countersign = proposal_only"}
  - {id: countersign_unsaid, primitive: FieldRow, of: group, present: "sheet = remove and group.countersign = unsaid"}
```

```yaml csd5-draft:acts
acts:
  # The page asks on its own when it is opened. The model writes that as a press; it is not a control.
  - {id: load, present: "group = idle", effect: [{ask: group}, {ask: roles}]}
  # Absent while the form is open, so a press does not drop what was typed.
  - {id: refresh, present: "not forming", effect: [{set: {said: none}}, {ask: group}, {ask: roles}]}
  - {id: role_open, per: role, present: "has_roles and not viewing and not forming", effect: [{set: {viewing: true, said: none}}]}
  - {id: role_close, present: role_open, effect: [{set: {viewing: false}}]}
  # Not on the reader's own row.
  - {id: confer_open, per: member, present: "listed and group.other and can_confer and not forming and not viewing", effect: [{set: {forming: true, said: none}}]}
  # An expired role is renewed by a fresh conferral: the same form. Not for the reader's own role.
  - {id: renew, per: role, present: "role_open and roles.state = expired and can_confer and not roles.mine", effect: [{set: {viewing: false, forming: true, said: none}}]}
  - {id: confer_cancel, present: forming, effect: [{set: {forming: false, said: none}}]}
  - id: confer
    present: form_ready
    effect:
      - issue: confer
        on_ok:      [{set: {said: confer_taken, forming: false}}, {ask: roles}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed, forming: false}}, {ask: roles}]
  - id: accept
    per: role
    present: "role_open and roles.state = offered and roles.mine"
    effect:
      - issue: accept
        on_ok:      [{set: {said: accept_taken}}, {ask: roles}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed}}, {ask: roles}]
  # The holder lays down a role that has not expired (an offered role is declined the same way); the conferrer ends
  # one unless an ending of it already waits. One step.
  - id: end
    per: role
    present: "role_open and ((roles.state in [live, offered, held] and (roles.mine or roles.by_me)) or (roles.state = ending_held and roles.mine))"
    effect:
      - issue: end_role
        on_ok:      [{set: {said: end_taken}}, {ask: roles}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed}}, {ask: roles}]
  - {id: remove_open, per: member, present: "listed and group.removes and not forming and not viewing", effect: [{set: {said: none}}, {open: remove}]}
```

### 6.5 What the walked blocks leave out

The fence below is a plain draft: no check reads it. It holds two things the
walked blocks leave out, each with why.

```yaml csd5-draft
# 1. The Confer Action as the form should draw it: present from the moment the form opens, and disabled with its
#    reason until the form is complete (L5). The walked blocks draw it only where it can be pressed, because the
#    English bundle has no key that says why it cannot be, and a card does not invent one. The nearest keys say
#    something else: `mobile.community_role_blank` ("Type the role first.") is the roster's typed word (CSD-102),
#    `mobile.community_add_key_needed` asks for a person's key, and `duty.verbs_none` ("No duty selected. A grant
#    with no scope confers nothing.") names a duty, which the bundle says a role is not (`mobile.community_role_body`).
#    The missing string, proposed in English, to be added with the screen through the translate lane:
#      "Pick what this role may do, and say when it ends."
acts:
  - id: confer
    present: forming
    enabled: form_ready
    # reason: the missing string above. No key exists today.
    effect:
      - issue: confer
        on_ok:      [{set: {said: confer_taken, forming: false}}, {ask: roles}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed, forming: false}}, {ask: roles}]
# 2. Narrowing a role (section 1: "narrow or end it"). Section 3 names no route for it, and CC names no row for it at
#    an affiliation. The nearest reading is the pin's for a shift of an agent's oversight mode, "a superseding
#    `delegates_to` (CC 2.4.1) carrying the new scope set", which it calls "the same naming and superseding machinery
#    that governs a community's duty holders" (CC 2.1). A `supersedes` replaces a row "by the same attester, or by
#    the same protocol for a cosigned row" (CC 2.4.1), and the table gives `supersede` of `trust:{job}:{version}` to
#    its `author`, so the narrowing is the conferrer's. It is written below as one step: a narrowing widens nothing,
#    and the edge it replaces stays at `affiliations`. The gate does not take it as one step today. The cell is
#    confirmed when the replacing row's scope is wider than the row it replaces (`by_scope_change`), a card cannot
#    yet say the scope of the row it replaces, and the gate then reads the cell's boolean (`check_csd5.py`,
#    `cc_confirm`). Tried on a copy of this card: "write `narrow` says `confirm: false` and CC's table says true".
#    The gate's way is the confirm of a sheet, a known over-confirmation that `FSD/CSD5.md` section 4 accepts for
#    this cut (CSD-091's Replace). The walked blocks leave narrowing out for another reason: no row is named for it
#    at an affiliation and no route serves it, so its write would guess at both. Until this is settled (6.7,
#    question 3) a person narrows a role with the two acts the page has, End and a new conferral, which costs more
#    than a narrowing would: it ends what the role conferred onward, and the member has to accept again. Its form
#    would be the role form's scope set, starting from the role's own set and offering removals only.
writes:
  narrow: {sends: [scopes], row: {family: "trust:{job}:{version}", verb: supersede, scope: affiliations}, entered_at: affiliations, confirm: false, observed_by: roles}
```

### 6.6 Where this section and sections 1 to 5 differ

Sections 1 to 5 were written against CC rc12 (the `Vendored from` line) and an
earlier server. Each item gives what they say, what was read at this repo's
pin or in CIRISServer v0.7.5, and what the draft does. Nothing in sections 1
to 5 is changed: they are CIRISRegistry's.

1. **Section numbers.** "CC 4.4.3.2.8" is CC 4.4.3.12 at the pin, and
   "CC 4.4.3.4.3" (the scopes, and an agent's partnership) is CC 4.4.3.19. The
   sentences section 1 quotes are rc12's wording; the pin's are in
   CC 4.4.3.12 ("The floors bind power over members", "One officer").
2. **Who decides.** Sections 1 to 3 say "the founders", "the founders'
   quorum" and "deciding seat" (the root of every chain, the body that
   re-confers, "'the founders' when the edge is cosigned by the quorum",
   "The founders hold the root."). The pin: "The deciding seats are its
   officers: members seated with `role: officer`", the founding record's
   signers listed with that role being the first, and "The body for every
   counted act of an affiliation is its officers under its declared protocol"
   (CC 4.4.3.12). The draft says "deciding seat" and names no role word; what
   a person reads is wording.
3. **A term past the charter's `role_term`.** Section 1 says such an edge "is
   refused at the door" (`over_role_term`), "so the card does not offer one".
   The pin: "An edge with no term, or a term past the 365-day ceiling, is
   refused `delegation_term_required`; one within the ceiling but past the
   charter's `role_term` concludes nothing, since that reads another row"
   (CC 4.4.3.12 C). So such a role may be admitted and confer nothing. The
   draft draws the charter's term in the `ceiling` slot before the press and
   has no state for a role that was admitted and concludes nothing (6.7,
   question 6).
4. **A lapsed `moderate` role.** Section 1: "the room auto-promotes or fails
   secure in the same step". The pin: "the room locks and elects
   (CC 4.5.13), read-only until a moderator is seated" (CC 4.4.3.12 C). Not
   drawn on this page.
5. **The appointment confirm and the revoke confirm.** Sections 1 and 2 put a
   confirm in front of conferring and of ending. The pinned cells make each
   one step from the affiliation's own page (6.2). The draft draws their
   content beside the Action instead.
6. **The countersigner is not picked.** Section 2's
   `member_action_countersign` is `use: emit`, "with the signer picked". The
   pin gives the acting officer nothing to pick: who may countersign is the
   record's (its designated official where that key is not an officer, or a
   holder of `review` over the body `overseen_by` names), and "A countersign
   row by an eligible outside key that names the act completes it"
   (CC 4.4.3.12). The draft draws who may countersign and sends no pick. The
   pin also holds more acts than the four section 1 lists: with one officer,
   "an officer's appointment or removal, any change of its record, a
   `license` seat's conferral or withdrawal, an onward acceptance edge, and
   dissolution". The draft's `held` and `ending_held` are that.
7. **Numbers written out.** "2/2" (sections 1 and 3, the
   `affiliation_member_action` row) is a count typed by hand; this repo reads
   a count from the node and writes none (AGENTS.md, "cite, don't retype").
   The depth assert in section 2 (`min: 1, max: 5`) holds a role to
   CC 4.1.1's default, and the pin lets an affiliation's `hierarchy` declare
   "a configurable depth cap (> the CC 4.1.1 default-5 for deep
   secretariats)", so the assert would fail a body that declared a deeper
   one. The draft draws the depth as the node sent it and bounds nothing.
8. **Names, not keys.** Section 2's "Conferred by" renders "the delegator's
   key" (example `wa-admin-2b1c`), and the cascade's example lists key ids. In this repo a
   person is shown the name the node serves, and a key only behind details
   (CIRISClient#406; `packaging/check_no_raw_ids.py`).
9. **`offered`, `held`, `ending_held`.** Section 2's states are the list's
   four. The draft adds a state per role, and three of its values are not
   states of the model's `delegation.link` (live, withdrawn, expired,
   refused), though the pin's text states each wait (CC 4.4.3.19 and
   CC 2.6.1.9, the delegate's consent; CC 2.7.5, the body's count;
   CC 4.4.3.12, the hold for a countersign). They are the draft's names for
   what a roles read would have to say (6.7, question 4).
10. **Section 3's server facts.** "an affiliation's invitations ride
    `GroupScope::Affiliations` (0.5.225)": v0.7.5 serves no affiliation tier
    (`src/communities.rs:281`, `:401`), an invitation answers
    `group_kind: community` (`:520`), and `GroupScope` is a placeholder for a
    name the substrate no longer exports (`src/gone/mod.rs:159`).
    "`POST /v1/auth/device/delegate` keeps one scope and a 600 s term" and
    "`GET /v1/auth/device/grants` is a flat list of device grants": on v0.7.5
    every `/v1/auth/device/*` route answers 501 `auth.delegation_unavailable`
    (`src/compose.rs:1345`).
11. **The presets.** Section 1 says the four preset names "are what the
    manifest ships", after CC 3.3.9 ("their canonical presets published as
    data with the family model manifest"). No manifest at the pin carries a
    preset or one of the four names (`manifests/*.json`), so the scope set
    each preset stands for is published nowhere this client can read it
    (6.7, question 7).
12. **Placement.** Section 2 places the page at "Communities and Businesses ›
    People". That is the grid, which is drawn only in test mode now. Under
    the destinations shell an affiliation's members are on People, the
    affiliation's page (CSD-149 section 2.7, the row `AffiliationsRoster`),
    and `CIRISApp.kt` opens that page for a group whose tier is
    `affiliations`. Where the roles are drawn on that page is CSD-149's and
    CSD-103's to place.
13. **One parent.** The pin's `hierarchy` "supports multi-parent DAG roles".
    Section 2's "Conferred by" and depth, and this draft's `conferred_by` and
    `depth`, are written for one parent.
14. **The tags.** Section 2 and its `csd:states` propose tags in the older
    naming, two of them under prefixes no primitive owns (`list`, `select`).
    The draft's tags are derived from its instances on the surface
    `affiliation_roles` (`FSD/CSD5.md`, the tag grammar):

    | Section 2 | Derived by the draft |
    |---|---|
    | `proposed:list_affiliation_roles`, `proposed:txt_roles_empty`, `proposed:txt_roles_error` | `state_affiliation_roles_roles`, whose value is the state (`populated`, `empty`, `error`, and the others in 6.4), with the body drawn in each (`__populated`, `__empty`, `__error`) |
    | `proposed:txt_member_since_*` | `txt_affiliation_roles_member_since.<member>` |
    | `proposed:select_role_preset_*` | `opt_affiliation_roles_preset.<preset>` |
    | `proposed:list_role_scope_*` | in the form, `opt_affiliation_roles_scope` (the model keeps only whether the set was changed); on a role's lines, `txt_affiliation_roles_may_do.<role>` |
    | `proposed:txt_role_conferred_by_*` | `txt_affiliation_roles_conferred_by.<role>` |
    | `proposed:txt_role_depth_*` | `txt_affiliation_roles_depth.<role>` |
    | `proposed:input_role_until_*` | in the form, `input_affiliation_roles_until` with `__ceiling` and `__error`; on a role's lines, `txt_affiliation_roles_role_until.<role>` |
    | `proposed:sheet_member_action_countersign_*` | `sheet_affiliation_roles_remove`, and in it one of `txt_affiliation_roles_remove_by_count`, `txt_affiliation_roles_countersign_official`, `..._reviewer`, `..._proposal` and `..._unsaid` |
    | `proposed:sheet_role_revoke_cascade_*` | `chain_affiliation_roles_chain__cascade.<role>`, beside End; there is no revoke sheet (item 5) |

    `btn_affiliation_roles_load` is derived for `load`, which is the page
    asking and not a press; no screen draws it. The `tag:` lines of section 2
    are CIRISRegistry's to change.

### 6.7 Open questions

Each stays open until the one named settles it. The draft takes no side beyond
what 6.2 marks provisional.

1. **Which family a role edge names** (`self:delegates_to`, or
   `trust:{job}:{version}` as `trust:confers:v1`), and with it which cells
   its conferral and its ending are read against. Decides: CIRISConstitution
   (CIRISConstitution#285; its own `may_carry_under` cell is `open`). The
   evidence is in 6.2.
2. **The form of the member's yes**: a second statement over the offer's
   payload, or a `membership:acceptance:v1` row answering it (CC 2.6.1.9
   allows both). It decides whether Accept is one step or the confirm of a
   sheet, and with it the form of the member's no: the draft lays an offered
   role down with End, the holder's `withdraw`, and under the second form a
   no may instead be a row answering the offer. Decides: CIRISConstitution
   for the model, CIRISServer for the form its door takes.
3. **Which row narrows a role**, and whether a supersede that keeps its scope
   is confirmed (6.5). Decides: CIRISConstitution; CIRISRegistry for whether
   the card keeps "narrow" in its mission.
4. **What a roles read says of a role that waits**: for the member's yes, for
   other voices, for the outside countersign on its conferral or on its
   ending. The model's `delegation.link` has no such state, and its `count`
   cell for `trust:{job}:{version}` is a gap. With it, whether one officer
   who was a voice of the body's conferral may end it alone: the `withdraw`
   cell is one signature (`selfAct`), and CC 2.7.5 says the body ends a
   relation the body placed (6.2). Decides: CIRISConstitution for the states
   and the cells (CIRISConstitution#286 for the count, CIRISConstitution#287
   for an ending by the body), CIRISServer for the read.
5. **Where the outside key countersigns**, where that person is told an act
   waits for them, and where a held conferral gets its further voices. No
   card draws either. Decides: CIRISRegistry (this card or another),
   CIRISServer for the routes.
6. **A role admitted with a term past the charter's `role_term`** "concludes
   nothing" at the pin and is not refused. What the roles read says of it, and
   whether a door may still refuse it as section 1 says persist does.
   Decides: CIRISConstitution and CIRISPersist.
7. **Where the presets' scope sets are published**, and what conferring
   `Viewer` writes, when section 1 gives it "nothing but membership". Decides:
   CIRISConstitution (CIRISConstitution#289; CC 3.3.9 says the family model
   manifest), CIRISRegistry for `Viewer`.
8. **Two things called "role" on one page.** The roster's word (`founder`,
   `member`, `officer`) is a "role" in CSD-102 and CSD-103, and the bundle
   says of it "A role is the roster's word ... It is not a duty"
   (`mobile.community_role_body`). This card calls a delegation a role, and
   CSD-149 puts both on the affiliation's one page. Decides: CIRISRegistry
   for this card's word, this repo's owner for the bundle.
9. **Which card draws an officer's appointment and the taking away of an
   officer's seat** (CC 4.4.3.12: the appointment "carries the role", and
   taking it away "is counted as a removal is"). This draft draws neither.
   Decides: CIRISRegistry.
10. **Whether a body's counted conferral may be started by the officer it
    names.** The draft offers the form on other people's rows only. Decides:
    CIRISConstitution.
11. **Which of a member's roles a removal ends.** Section 1 says removing the
    membership "cascades every role". The pin says it of duty seats
    (CC 4.5.4), says a deputy needs no membership (CC 4.5.5), and the table's
    `change` cell for a removal names no cascade of `trust:{job}:{version}`
    (6.3, "The removal sheet"). The removal sheet says what ends only as a
    read says it. Decides: CIRISConstitution (CIRISConstitution#288);
    CIRISServer for what the removal's answer or the roles read says ended.
12. **Which card draws an affiliation's members and Remove.** CSD-103's page
    draws them today, for every kind of group (`CommunityRosterScreen`, opened
    as `Screen.AffiliationsRoster` for a group whose tier is `affiliations`),
    and CSD-149 section 2.7 gives that page to CSD-103 with this card in
    brackets. This draft draws the member rows and Remove again, on its own
    surface. Whether the roles join CSD-103's page or this card keeps a page
    of its own: Decides: CIRISRegistry for this card, this repo's owner for
    CSD-103 and CSD-149.
