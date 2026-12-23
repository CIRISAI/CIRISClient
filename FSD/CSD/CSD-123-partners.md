# CSD-123 — Partners (recognition, role, forums: the half of a partner that is not a licence)

**CSD**: CSD-123 · **Standard**: CSD/3 (`CIRISClient/CSD.md`) + CSD/4 (`CIRISServer/FSD/CSD4.md`, catalogue entry T6, `csd:tests` in §3a); a CSD5 draft in §6, walked by `check_csd5_drafts.py` · **Origin**: the registry fold, FSD-004 §4.2 / FSD-005
**Flow**: unwritten
**Reads with**: CSD-122 (the licence half), CSD-120 (both sides are affiliations), CSD-124 (what the partner may do on the org's behalf is a delegation, never a partner field), `COMMON_CARDS_ANALYSIS.md` (KEEP; CSD-043 §2's placeholder bind of `partner_role:{role}` points here)
**Vendored from**: CIRISRegistry `FSD/CSD/CSD-123-partners.md`, branch `fold/org-as-affiliation`, commit `14fbcd0`. **Sections 1 to 5 are the vendored card.** Changes to them here are mechanical only: this line, `registry_sha256` re-pinned from `d58715660…` (CC rc12) to this repo's vendored rc6 registry (the re-pin step moves it with the registry; on 2026-12-21 the hash in the card is the vendored registry's, which says `1.0-rc24`), and the `csd:surface` fence relabelled plain `yaml` because the checker refuses a `proposed:` screen (CSD-108's precedent). Also: the `csd:tests` fence relabelled plain `yaml` until CIRISServer's `requirements.yaml` carries this card (`evidence/blocked_upstream.tsv`). **Section 6 is not vendored.** It was written in CIRISClient on 2026-12-21: a CSD/5 draft of this page, with its own `csd:model` and `csd:code_gaps` blocks. It is not in CIRISRegistry's copy and is proposed to CIRISRegistry, the card's owner. The clause of the header line above that names the draft was added with it. Where section 6 differs from sections 1 to 5 it says so (6.6) and leaves them as vendored.

```yaml csd:stage
stage: envisioned
owner: CIRISRegistry
```

## 1. Mission (why)

**An organization can recognise another organization or key as a partner in a
named role, state the forums they share, see every partner it recognises and
every organization that recognises it, and end a recognition — and a reader can
tell recognition apart from licence.** Serves **Fidelity**: CC 2.4.1.2.1 keeps
"who grants the licence", "who vouches for the attester" and "what external force
it carries" apart, and FSD-004 §4.2 split `RegisterPartner` into a recognition
half and a licence half for the same reason.

**A partner is three families, none of them `partner_record`.** The Portal's
`partner_record` bundled recognition (`partner_id`, `org_id`), standing
(`license_type`, `status`), capability (`capabilities_granted/denied`,
`max_autonomy_tier`) and obligation (`requires_supervisor`, limits) in one
quorum-signed row. On CEG those are: the role, `partner_role:{role}:v1`; the
standing, a licence (CSD-122), which now carries the typed payload persist v60
ported from `PartnerRecord` (capabilities, limits, `revision`); the obligations,
`duty:{kind}:v1` on the licence; the capabilities, the `scope` of a
`delegates_to` where they are agency (CSD-124) and the licence where they are
standing; forum participation, `multilateral_participation:{forum}:{kind}:v1`.
The `partner_record` subject kind is **retired**, by amendment (CC 3.3.9) and in
persist v60 (V205, `federation_envelope_kind_retired`).
The monotonic `revision` the record carried lives on in the licence payload.

**A role is not a price.** The Portal's six
`license_type`s — community, community_plus, professional_medical,
professional_legal, professional_financial, professional_full — were tiers with a
fee, a bond and a monthly charge, and `UpgradeToPartner` was the sale. CIRIS sells
no licences and the Portal is decommissioned; the tiers, the
prices and `GetPartnerActivity`'s "health assessment" are **retired, not
migrated**. `partner_role:{role}` is open vocabulary (`{role}` is a `vocab`
segment) naming what the partner IS to the recogniser — `supervising_physician`,
`vendor`, `member_practice`, `auditor` — never what it paid.

**A partner can be found (CC 4.4.3.2.8 "Public face").** Every affiliation's
existence, `community_key_id`, officers' roles and declared licence classes are
Commons-visible; a non-public one carries a `community:listing:v1` row naming those
four things (CSD-120). So the partner picker below resolves an id or a code against
that public face and shows the four things before the recognising act; a social
community may be recognised and may itself license ("Who may license"), the partner's
`declared_cohort` being shown, never a gate.

**"Anyone can define their own partners."** Recognition is a `scores` row by the
recognising affiliation about the partner's key, cosigned under its own
`consensus_protocol`. It needs no steward quorum outside the affiliation's own,
and no registry. Whether a reader weights it is consumer policy (CC 4.4.4).

## 2. Surface (what)

```yaml
# csd:surface once the screen is declared in CIRISApp.kt
surface: proposed:partners
screen: proposed:Partners
```

Placement: Communities and Businesses › People (partners are the organizations
this one works with) with the issuing controls behind the affiliation's role
gate.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "partner_role:{role}"
    bind: {role: supervising_physician}
    use: emit
    type: string
    example: "supervising_physician"
    renders: "one row per partner: '{name} — supervising physician, recognised {when}'; open vocabulary, the recogniser's own words; no tier, no price"
    tag: "proposed:row_partner_*"
  - ceg: x_private:partner_key_id
    use: emit
    type: string
    example: "aff-mercy-clinic-41d0"
    renders: "'Partner' — the other affiliation's id or a key; added by code or id, never by email"
    tag: "proposed:input_partner_key"
  - ceg: x_private:recognised_by
    use: display-only
    type: string
    example: "aff-ciris-l3c-9f2a"
    renders: "'Recognised by' — the row's attester, so an inbound recognition reads as THEIR claim about us"
    tag: "proposed:txt_partner_recognised_by_*"
  - ceg: "multilateral_participation:{forum}:{kind}"
    bind: {forum: ciris-medical-compact, kind: voting}
    use: emit
    type: "list[string]"
    example: ["ciris-medical-compact:voting"]
    renders: "'Forums' — membership / voting / proposal_filing / observer_status per named body"
    tag: "proposed:list_partner_forums_*"
  - ceg: x_private:licence_summary
    use: display-only
    type: "list[string]"
    example: ["issued"]
    renders: "'Licence: issued' — CSD-122's status set for this partner under THIS authority, opened from the row; absent when no licence is held, which is not an error"
    tag: "proposed:txt_partner_licence_*"
  - ceg: x_private:recognition_direction
    use: display-only
    type: "enum[outbound,inbound,mutual]"
    example: "mutual"
    renders: "'Mutual' when both affiliations recognise each other; CC 2.3.2.4: bilateral ratification is consumer policy, so this is a display fold, not a wire state"
    tag: "proposed:chip_partner_direction_*"
  - ceg: "revocation:{entity_type}:{reason}"
    bind: {entity_type: partner, reason: ended}
    use: emit
    type: string
    example: "revocation:partner:ended:v1"
    renders: "'End recognition' — a withdraws on the recognition row, plus this row when the reason is to be stated; forward-only, never a resurrect"
    tag: "proposed:btn_partner_end_*"
```

```yaml csd:states
populated: {tag: "proposed:list_partners"}
empty:     {tag: "proposed:txt_partners_empty", renders: "No partners recognised yet, and no organization has recognised this one that this node knows of."}
loading:   {renders: "the frame with a progress affordance and NO sentence"}
error:     {tag: "proposed:txt_partners_error", renders: "Couldn't read partners from this node, so this list is not complete."}
```

## 3. Contracts (who)

| What | Route | Owner | State |
|---|---|---|---|
| recognise (write `partner_role:{role}:v1` about the partner, cosigned by the affiliation) | none today | CIRISServer | `blocked_by: CIRISServer#752` |
| forums (`multilateral_participation:*` rows) | none | CIRISServer | `blocked_by: CIRISServer#752` |
| read outbound and inbound recognitions | none (FSD-004 proposed reads over `partner_record`, now retired) | CIRISServer | `blocked_by: CIRISServer#752` |
| end (withdraws + optional `revocation:partner:*`) | none | CIRISServer | `blocked_by: CIRISServer#752` |
| the `partner_record` subject kind retired | CIRISPersist V205 | CIRISPersist | confirmed — persist v60; CC 3.3.9: "The three kinds below are retired by amendment (CC 4.5.1): their names stay in this section so citations resolve, no substrate admits them as record kinds" |

## 3a. Topology (CSD/4)

T6 is the entry. `requirements.yaml` carries no CSD-123 yet; the block is the
entry to add.

```yaml
# `csd:tests` upstream. Relabelled plain `yaml` by the vendoring: CIRISServer's requirements.yaml
# (pinned here at v0.5.233, and still at v0.5.245) carries no CSD-123, and a card may not claim tests
# the server does not carry (evidence/blocked_upstream.tsv). The label returns with the server's entry.
CSD-123:
  catalogue_version: 3
  topology: T6
  tests:
    recognised:
      at: [community.formed, community.member]
    licence_beside_it:
      at: [authority.licensing, community.member]
```

**What the vocabulary lacks for this card.** A recognition is a scores row by one
affiliation about another, and T6 builds one community, so a second affiliation to
recognise does not exist in any entry; no atom names a recognition row or its
direction. The README's asks list `recognition.outbound`, `recognition.inbound` and
`recognition.mutual` (a display fold, so the last may be a derived atom) and a second
`community` relation at the affiliations tier on T6.

## 4. Flow

Unwritten at `envisioned`. The chain: A recognises B in a role → B's card shows
an inbound recognition → B recognises A → both read `mutual` → A issues B a
licence (CSD-122) and B's row shows it → A ends the recognition and the licence
is untouched, because they are two things.

## 5. Acceptance

Unsigned. Not tested here: the licence itself (CSD-122), capability intersection
for a deployment (`VerifyDeployment`, FSD-004 §6.3, still open).

## 6. Added in CIRISClient: the screen as a function of its inputs (a CSD/5 draft, proposed to CIRISRegistry)

**This section is not part of the vendored card.** Sections 1 to 5 are
CIRISRegistry's, as vendored. This section was written in CIRISClient on
2026-12-21 and is proposed to CIRISRegistry, the card's owner. Until
CIRISRegistry takes it, it is this repo's reading of the card and nothing more,
and where it, or CIRISConstitution at this repo's pin, differs from sections 1
to 5 it says so (6.6) and changes nothing there.

It writes the page as the three CSD/5 blocks of `FSD/CSD5.md`: what the page
reads, what it draws in each state, and what a person can do there. Nothing in
`client/` draws this card (the code gap `partners-screen-not-built` below):
`CIRISApp.kt` declares no such screen, and `CIRISApiClient.kt` makes no call
that reads or writes a `partner_role`, a `multilateral_participation` or a
`revocation` row (its `partnership*` calls are the AI assistant's consent
partnership, CSD-054's, and not this). The family appears in the client only as
the generated registry entry in `ceg/Dimensions.kt`. `check_csd5.py` ties a
card to its code through the tags its Kotlin draws, so the card cannot be
gated. The blocks are under draft fences and `packaging/check_csd5_drafts.py`
walks them: every state they allow, held to the laws a gated card is held to. A
draft has no TLA+ module and no cases. The blocks move into gated fences when a
screen is built and its Kotlin file is named in the view.

**What the walked blocks hold, and what they do not.** The page as section 2
places it: one affiliation's partners, each row outbound, inbound or mutual,
with its role, who recognised whom, its forums and, where one is held, its
licence line. Its acts are section 1's three: Recognise (look the partner up
by id or code, see its public face, name the role, confirm), state a forum on a
partner this affiliation recognises (confirm), and End a recognition (one
press). Not in the walk: End's second row, the stated reason; a partner that is
a single key with no public face; removing a forum or changing a role; any act
of the recognised side (6.5). The open questions, each with who decides, are in
6.7.

**What was read, and what was not.** Everything here was read from source:
CIRISServer v0.7.5 (`d8beb4f`), CIRISAgent 3.0.13 (its API routes),
CIRISConstitution at this repo's pin (`6fb9daef`; the vendored registry says
`1.0-rc24`) and this repo's `client/` (`CIRISApp.kt`, `CIRISApiClient.kt`).
CIRISRegistry's own tree was not read; of it, only the copy vendored above.
CIRISPersist was not read; what section 1 says persist v60 does is section 1's.
**Nothing was observed on a running node**: no node serves a partner to read
(6.1).

### 6.1 The routes

The served routes are CIRISServer v0.7.5's `python/ciris_server/routes.tsv`
(242 routes). None has `partner`, `recogni`, `forum` or `multilateral` in its
path.

| What the page does | Route | On CIRISServer v0.7.5 |
|---|---|---|
| read the affiliation's partners, outbound and inbound (`partners`) | none | **0.6: pending (CIRISServer)**; section 3 cites CIRISServer#752. The server's fold knows the family: it composes `partner_role:*` as enumerated, the most recent authorised row winning (`polarity_for`, `src/compose_policy.rs:186-196`, the prefix at `:100`), and no route reads it. No node founds an affiliation either: founding any tier but `community` is refused 400 `community.tier_unknown` (`src/communities.rs:401-406`, CSD-120 6.1), so there is no affiliation to open this page for. |
| look a partner up by id or code, for its public face (`lookup`) | none | **0.6: pending (CIRISServer)**; the public face and the `community:listing` row are CSD-120's, and section 3 of CSD-120 cites CIRISPersist#1143 for them. |
| recognise (`recognise`) | none | **0.6: pending (CIRISServer)**; section 3 cites CIRISServer#752. |
| state a forum (`add_forum`) | none | **0.6: pending (CIRISServer)**; section 3 cites CIRISServer#752. |
| end a recognition (`end`) and state why (6.5) | none | **0.6: pending (CIRISServer)**; section 3 cites CIRISServer#752. |

One nearby answer is not this page's. `/v1/partnership` is among the prefixes
a node forwards to its AI assistant (`BRAIN_PREFIXES`, `src/brain_fold.rs:34`),
and CIRISAgent 3.0.13 serves it (`routes/partnership.py:377`, with
`/options`, `/pending`, `/metrics`, `/history/{user_id}` and `/decide`): a
person's consent partnership with the AI assistant, the bilateral
`consent:partnership_*` pair, not one organization's recognition of another.
A node with an AI assistant therefore answers this page's reads as a bare node
does.

### 6.2 What the model says, and what that changes on this page

The cells below are cited from the pinned model, not retyped;
`check_csd_model.py` holds them to `packaging/model/`.

```yaml csd:model
# Recognising: the role row about the partner. `confirm` is the cell's boolean, its `when` is `if_widens`.
- act: 'partner_role:{role} attest'
  roles: 'registered'
  policy: 'selfAct'
  confirm: 'true'
# Ending: the withdrawal of the role row. A way out takes no confirm.
- act: 'partner_role:{role} withdraw'
  roles: 'author subject'
  policy: 'selfAct'
  confirm: 'false'
# Stating a forum the partner shares.
- act: 'multilateral_participation:{forum}:{kind} attest'
  roles: 'registered'
  policy: 'selfAct'
  confirm: 'true'
# The row section 2 adds to End when a reason is stated (6.5, item 1).
- act: 'revocation:{entity_type}:{reason} attest'
  roles: 'registered self'
  policy: 'selfAct'
  confirm: 'true'
```

* **No state variable is cited, on purpose.** The pin has a
  `recognition.state` (`outbound`, `inbound`; STATE_TABLE), and it is not this
  card's recognition: it is entered by "this reader's delegates_to(reader →
  authority) bearing trust:accepts:v1", the Who-I-trust edge of CC 4.4.3.34
  that CSD-122's reader half reads, and it names no `partner_role` row.
  Citing it would claim this list draws a trust-set edge, which the page
  neither reads nor writes. What a recognition is in the model is 6.6, item 2,
  and 6.7, question 1.
* **Where a row is placed decides its confirm, and the card does not place
  it.** Each attest above is confirmed only when it widens (`if_widens` on a
  `by_scope` row), and a row placed at the scope of the surface it is entered
  on does not widen (CC 4.5.13, the table's `widens_when`). Section 1 says
  who signs a recognition and section 2 where the page is, and neither says at
  which scope the role row or a forum row is put down. So the draft's writes
  name no `row.scope`, and the gate reads each by the cell's boolean: Recognise
  and a forum are sent from the confirm of a sheet, provisionally. If
  CIRISRegistry places them at the affiliation's own scope, and the page is
  entered at that scope, each becomes one press of an Action; if it places
  them wider, the sheets stay (6.7, question 5).
* **Ending is one step.** The `withdraw` cell is `confirm: false`: a way out
  takes no confirm (L6). Section 2 calls End "forward-only, never a
  resurrect": recognising the partner again afterwards is a fresh Recognise.
* **Who may act.** Section 2 puts "the issuing controls behind the
  affiliation's role gate", and section 1 says the row is "cosigned under its
  own `consensus_protocol`". The cells give the attest to a `registered` key
  under `selfAct`, and the withdraw to the row's author or its subject (6.6,
  item 4). The page counts nothing itself: the read says whether the reader
  may act for this affiliation (`partners.acts`), and the node says what an
  act needs.

### 6.3 Notes on the blocks

* **One body, one partner.** The page is opened for one affiliation, which is
  its input and not a list it picks from. It reads no `circle`: it is the
  affiliation's and no other circle's (section 2). Its writes say neither
  where their rows are placed nor where they are entered: the gate reads where
  a write is entered only beside where its row is placed, and the card places
  no row (6.2). `per:` instances are checked for one element, so each
  carried value of `partners` but `kind`, `acts` and `any` stands for "this
  partner has it".
* **`partners`.** `direction` is section 2's chip: `outbound` (this
  affiliation recognises the partner), `inbound` (the partner recognises this
  affiliation; the row is their claim about us), `mutual` (both). `forums`:
  the node sent at least one forum line for the partner. `licence`: a licence
  this affiliation issued is held about the partner (CSD-122's status set,
  drawn as one line; absent is not an error, section 2). `acts`: the reader
  may act for this affiliation (6.2).
* **Recognised by.** Drawn on an inbound or mutual row, so an inbound
  recognition reads as the other affiliation's claim (section 2,
  `recognised_by`). An outbound row is this affiliation's own.
* **The Recognise form.** `recognise_open` opens it; one form is open at a
  time (`doing`), and Refresh is absent while one is, so a press does not drop
  what was typed. The person types the partner's id or code (section 2: "added
  by code or id, never by email") and looks it up. `lookup` is asked over that
  text (`of: [partner]`), and typing again drops its answer (L11). A found
  partner draws its public face, the four things CC 4.4.3.12 makes
  Commons-visible (existence, its id, its officers' roles, the licence classes
  its record declares), and its declared cohort, which is shown and never a
  gate (section 1). Only then are the role and the Review Action drawn, so the
  public face is on the page before the recognising act (section 1). The role
  is typed: section 1's `{role}` is the recogniser's own words (6.6, item 3).
  A role the node does not admit is the node's refusal by its id: the pinned
  match vectors refuse an uppercase role `namespace_dimension_case_malformed`.
* **The forum form.** Opened from a row this affiliation recognises
  (outbound or mutual). It names the body (`forum`, typed: the registry's
  `{forum}` is a value segment) and the kind of participation (`fkind`), the
  four kinds section 2 and CC 3.1.1 list. The registry marks `{kind}` open
  vocabulary, so the list draws any kind the node sends; the form offers the
  four.
* **End.** Drawn on a row this affiliation recognises, and on no inbound row:
  section 1 gives the recognised side no act (6.6, item 4).
* **Drawn only where it can be pressed.** Each Action that sends or opens a
  sheet is drawn once its form is complete, and not before. The bundle has no
  sentence that says why one could not be, and the draft invents none.
* **What a write's answer says.** `said` is `*_taken` when the node took the
  act (a 2xx), `refused` with the reason id it sent, `failed` on no answer.
  "Taken" is not "decided": an affiliation's act short of its protocol "is not
  refused; it waits" (CC 2.4, "Collection"). After each the page reads again,
  and the list says what the node holds.
* **Not modelled.** A recognition that waits for the protocol's other voices,
  and where an officer adds one. Opening the licence from its line (CSD-122's
  page, itself a draft). The names (of a partner, an attester): a person is
  shown the name the node serves, and a key only behind details
  (CIRISClient#406). More than one partner or forum at once, wording and
  layout.

### 6.4 The blocks

```yaml csd:code_gaps
- id: partners-screen-not-built
  card: 'a page of one affiliation''s partners: every partner it recognises and every organization that recognises it, each with its role, its forums and its licence line, with Recognise (after a lookup of the partner''s public face), a forum, and End'
  code: 'no screen draws this card and no client call reads or writes a partner_role, multilateral_participation or revocation row, so the draft''s reads `partners` and `lookup` are `via: none` and each carries `kind = not_served` for every node there is today: CIRISApp.kt declares no Partners screen'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_until: 'Screen\.Partners\b'
  blocked_on: 'CIRISServer#752 (as section 3 cites it: no route reads, recognises, states a forum or ends a recognition; its text names the affiliation''s write doors and no partner route, 6.6 item 7); and no node founds an affiliation (CIRISServer v0.7.5, community.tier_unknown)'
```

```yaml csd5-draft:inputs
local:
  doing:   {type: enum, values: [none, recognise, forum], lives_while: can_act}
  partner: {type: text, lives_while: "doing = recognise"}
  role:    {type: text, lives_while: "doing = recognise"}
  forum:   {type: text, lives_while: "doing = forum"}
  fkind:   {type: enum, values: [none, membership, voting, proposal_filing, observer_status], lives_while: "doing = forum"}
  said:    {type: enum, values: [none, recognise_taken, forum_taken, end_taken, refused, failed], keyed_on: reason_id}
reads:
  partners:
    via: none
    gap: partners-screen-not-built
    of: []
    carries:
      kind:      {type: enum, values: [shown, refused, not_served], keyed_on: reason_id}
      acts:      {type: bool, facet: data}
      any:       {type: bool, facet: data}
      direction: {type: enum, values: [outbound, inbound, mutual]}
      forums:    {type: bool, facet: data}
      licence:   {type: bool, facet: data}
    where:
      - "partners.kind = shown or (not partners.acts and not partners.any)"
      - "partners.any or (partners.direction = outbound and not partners.forums and not partners.licence)"
  lookup:
    via: none
    gap: partners-screen-not-built
    of: [partner]
    carries:
      kind: {type: enum, values: [shown, refused, not_served], keyed_on: reason_id}
writes:
  # No `row.scope`: the card does not place the row (6.2), so the gate reads the cell's boolean. No `entered_at:`
  # either: the gate reads where a write is entered only beside where its row is placed. Recognise's and a forum's
  # `confirm: true` are provisional (6.7, question 5): placed at the affiliation's scope with the page entered there,
  # each would not widen and would take one step. End's `confirm: false` holds wherever the row is placed.
  recognise: {sends: [partner, role], row: {family: "partner_role:{role}", verb: attest}, confirm: true, observed_by: partners}
  add_forum: {sends: [forum, fkind], row: {family: "multilateral_participation:{forum}:{kind}", verb: attest}, confirm: true, observed_by: partners}
  end:       {sends: [], row: {family: "partner_role:{role}", verb: withdraw}, confirm: false, observed_by: partners}
defs:
  shown:      "partners = ok and partners.kind = shown"
  has:        "shown and partners.any"
  can_act:    "shown and partners.acts"
  ours:       "has and partners.direction in [outbound, mutual]"
  on_ours:    "can_act and ours and doing = none"
  found:      "doing = recognise and lookup = ok and lookup.kind = shown"
  forum_ready: "doing = forum and forum != blank and fkind != none"
```

```yaml csd5-draft:view
flow: partners
kotlin: []
instances:
  - {id: page, primitive: CardShell}
  - id: partners
    primitive: StateBlock
    of: partners
    states:
      idle:             "partners = idle"
      loading:          "partners = pending"
      error:            "partners = failed"
      refused:          "partners = ok and partners.kind = refused"
      not_on_this_node: "partners = ok and partners.kind = not_served"
      empty:            "shown and not partners.any"
      populated:        has
  - {id: partner_row, primitive: ItemRow, of: partners, per: partner, present: has}
  - {id: role, primitive: FieldRow, of: partners, per: partner, present: has}
  - {id: direction, primitive: Chip, of: partners, per: partner, present: has}
  - {id: recognised_by, primitive: FieldRow, of: partners, per: partner, present: "has and partners.direction in [inbound, mutual]"}
  - {id: forums, primitive: FieldRow, of: partners, per: partner, present: "has and partners.forums"}
  - {id: licence, primitive: FieldRow, of: partners, per: partner, present: "has and partners.licence"}
  # The Recognise form: the partner's id or code, its public face, then the role.
  - {id: form_partner, primitive: Field, var: partner, present: "doing = recognise", on_change: [{drop: [lookup]}]}
  - id: lookup
    primitive: StateBlock
    of: lookup
    present: "doing = recognise"
    states:
      idle:             "lookup = idle"
      loading:          "lookup = pending"
      error:            "lookup = failed"
      refused:          "lookup = ok and lookup.kind = refused"
      not_on_this_node: "lookup = ok and lookup.kind = not_served"
      populated:        found
  - {id: face_id, primitive: FieldRow, of: lookup, present: found}
  - {id: face_officers, primitive: FieldRow, of: lookup, present: found}
  - {id: face_classes, primitive: FieldRow, of: lookup, present: found}
  - {id: face_cohort, primitive: FieldRow, of: lookup, present: found}
  - {id: form_role, primitive: Field, var: role, present: found}
  - id: recognise
    primitive: ConfirmSheet
    while: "found and role != blank"
    shows: [partner, role]
    confirm:
      - issue: recognise
        on_ok:      [{set: {said: recognise_taken, doing: none}}, {drop: [lookup]}, {ask: partners}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed, doing: none}}, {drop: [lookup]}, {ask: partners}]
  # The forum form, for a partner this affiliation recognises.
  - {id: form_for, primitive: FieldRow, of: partners, present: "doing = forum"}
  - {id: form_forum, primitive: Field, var: forum, present: "doing = forum"}
  - {id: form_kind, primitive: Choice, var: fkind, present: "doing = forum"}
  - id: add_forum
    primitive: ConfirmSheet
    while: forum_ready
    shows: [forum, fkind]
    confirm:
      - issue: add_forum
        on_ok:      [{set: {said: forum_taken, doing: none}}, {ask: partners}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed, doing: none}}, {ask: partners}]
  # What the last act came to.
  - {id: recognise_taken, primitive: FieldRow, present: "said = recognise_taken"}
  - {id: forum_taken, primitive: FieldRow, present: "said = forum_taken"}
  - {id: end_taken, primitive: FieldRow, present: "said = end_taken"}
  - {id: refusal, primitive: FieldRow, present: "said = refused"}
  - {id: write_unknown, primitive: FieldRow, present: "said = failed"}
```

```yaml csd5-draft:acts
acts:
  # The page asks on its own when it is opened. The model writes that as a press; it is not a control.
  - {id: load, present: "partners = idle", effect: [{ask: partners}]}
  - {id: refresh, present: "partners in [ok, failed] and doing = none", effect: [{set: {said: none}}, {ask: partners}]}
  # Recognise: look the partner up, see its public face, name the role, confirm.
  - {id: recognise_open, present: "can_act and doing = none", effect: [{set: {doing: recognise, said: none}}]}
  - {id: form_cancel, present: "doing != none", effect: [{set: {doing: none}}, {drop: [lookup]}]}
  - {id: look_up, present: "doing = recognise and partner != blank and lookup in [idle, failed]", effect: [{ask: lookup}]}
  - {id: recognise_review, present: "found and role != blank", effect: [{open: recognise}]}
  # A forum the partner shares.
  - {id: forum_open, per: partner, present: on_ours, effect: [{set: {doing: forum, said: none}}]}
  - {id: forum_review, present: forum_ready, effect: [{open: add_forum}]}
  # End: a way out, one step (L6). Drawn on a row this affiliation recognises, never on an inbound one.
  - id: end
    per: partner
    present: on_ours
    effect:
      - issue: end
        on_ok:      [{set: {said: end_taken}}, {ask: partners}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed}}, {ask: partners}]
```

### 6.5 What the walked blocks leave out

The fence below is a plain draft: no check reads it. It holds what sections 1
and 2 give this page and the walk leaves out, each with why.

```yaml csd5-draft
# 1. End's stated reason. Section 2: End is "a withdraws on the recognition row, plus this row when the reason is to
#    be stated", the row being `revocation:{entity_type}:{reason}` with `entity_type: partner`. Three things are
#    open. (a) One press sends one write, with what was drawn at the press (L12), so the two rows would be two acts
#    or one route that writes both; the card says neither, and does not say whether the revocation row alone ends
#    the recognition. (b) `{reason}` is a vocabulary segment with no values at the pin (the registry lists none; the
#    card's example is `ended`), so the form has nothing to offer. (c) Its way back: CC 3.1.1 calls the row
#    "Immediate, non-rollbackable"; its cell says a withdraw undoes it (`undo` derived true, `confirm.when:
#    if_widens`). While no scope is named the confirm is `true` either way: read by CC's text the row has no way back,
#    and read by its cell the boolean stands (6.2). Placed at the affiliation's scope and entered there, only the
#    text would keep it confirmed, so the dispute decides it. What moves it into the walk: 6.7, question 4. It would be drawn
#    on a row this affiliation recognises, from a sheet that names the partner and the reason and says the reason
#    is stated to every reader of the row.
writes:
  end_stated: {sends: [reason], row: {family: "revocation:{entity_type}:{reason}", verb: attest}, confirm: true}
# 2. A partner that is a single key. Section 1: "recognise another organization or key"; the picker resolves "an id
#    or a code against that public face". A key that is not an affiliation or a community has no public face
#    (CC 4.4.3.12 gives one to an affiliation), so there are no four things to show before the act. Left out until
#    the card says what the picker shows for one (6.7, question 6).
# 3. Removing a forum line, and changing a partner's role. The cells have the ways (`withdraw` and `supersede` on
#    `multilateral_participation:{forum}:{kind}`, `supersede` on `partner_role:{role}`), and the server folds
#    `partner_role:*` as enumerated, the most recent authorised row winning (6.1). Section 1 names neither act.
#    Left out until it does (6.7, questions 7 and 8).
# 4. The recognised side's acts. The `partner_role:{role}` withdraw cell names the row's `subject` beside its
#    `author`, so the partner could withdraw a recognition about it. Section 1 gives an inbound row no act, and
#    CC 2.4 says cosigned rows close the subject's withdrawal (6.6, item 4). Left out until it is ruled (6.7,
#    question 3).
```

### 6.6 Where this section and sections 1 to 5 differ

Sections 1 to 5 carried the rc12 registry hash when vendored (the `Vendored
from` line), and their text cites section numbers from before the rc19 re-cut
(item 1) and an earlier server. Each item gives what they say, what was read at
this repo's pin or in CIRISServer v0.7.5, and what the draft does, and its
heading says what it is weighed against. Nothing in sections 1 to 5 is changed:
they are CIRISRegistry's. Where they disagree with CIRISConstitution at the
pin, the model wins in this section (`AGENTS.md`), and the change is proposed
to CIRISRegistry, the card's owner, in one issue that carries every item below
(CIRISRegistry#157). Where the pin disagrees with itself (a cell
and CC's text, or CC's text and its registry), neither is picked: both are
recorded and the question is in 6.7 for CIRISConstitution.

1. **Section numbers (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** "CC 2.4.1.2.1" is CC 2.4.1.3 at the pin
   (`authority-triad`; the three things it keeps apart are at
   `part_2_the_grammar.md:466-468`, the third of them reading "*what external
   legal force it carries*" at `:468`, where section 1 quotes "what external
   force it carries"); "CC 4.4.3.2.8 'Public face'" and "'Who
   may license'" are CC 4.4.3.12 (`part_4_composition_governance.md:763`,
   `:775`; `formal/derivation/section_map_rc19.tsv`). Section 1's "Whether a
   reader weights it is consumer policy (CC 4.4.4)": CC 4.4.4 at the pin is
   "Sovereign-Registered equivalence" and sends the reader's policy to CC
   4.4.3.34 ("A reader's policy weights it by its signer"). CC 2.3.2.4,
   CC 3.3.9 and CC 4.5.1 resolve, and section 3's quotation of CC 3.3.9 is the
   pin's (`part_3_the_namespace.md:2443`).
2. **What a recognition is (card vs CC's model at the pin; left as vendored, proposed to CIRISRegistry; what the model calls a recognition is open for CIRISConstitution).** Section 1: a
   recognition is a `scores` row, `partner_role:{role}:v1`, by the
   recognising affiliation about the partner's key; section 3a asks for atoms
   `recognition.outbound`, `recognition.inbound` and `recognition.mutual`. At
   the pin CC has the first two (`formal/STATE_TABLE.tsv:196-197`, variable
   `recognition.state`; `manifests/topology_vocabulary.json`, `added_in: 6`),
   bound to another row: "this reader's delegates_to(reader → authority)
   bearing trust:accepts:v1 with trust_classes / trust_depth", meaning "this
   reader's own trust-set entry recognises another authority as a licensor"
   (CC 4.4.3.34). There is no `mutual`. And CC 3.3.9 says "a partner is
   `licensure:{community_key_id}:v1` with `partner_role:{role}` for the tier
   and `duty:{kind}` for obligations" (`part_3_the_namespace.md:2452`), so a
   partner at the pin is a licence with a role; section 1's recognition with
   no licence has no sentence of its own there, though its row is admissible
   alone (the cell in 6.2). The draft writes section 1's row and cites no
   `recognition.state` (6.2). Decides: 6.7, question 1.
3. **The role vocabulary (card vs CC's text: left as vendored, proposed to CIRISRegistry; CC's text vs its registry and its appendix: open for CIRISConstitution).** Section 1:
   `{role}` is open vocabulary, the Portal's tiers "retired, not migrated",
   "never what it paid". CC 3.1.1's table at the pin: "Partner status
   (`community` / `community_plus` / `professional_medical` /
   `professional_legal` / `professional_financial` / `professional_full` —
   lowercase per CC 3.1.7 R3)", polarity `enumerated`
   (`part_3_the_namespace.md:25`), which CC's rule inventory reads as "role
   values are the six listed" (`formal/derivation/rule_inventory.tsv:817`),
   and CC 3.3.9 calls the role "the tier". The pinned registry
   (`client/ceg/namespace_registry.json`) repeats the six in the family's
   description and gives `{role}` the class `vocab`, which its `case_rule`
   reads as "CC-defined vocabulary", with no `values` and no `open: true`
   (the mark `multilateral_participation`'s `{kind}` carries); so the registry
   does not call `{role}` open either, and lists nothing a form could offer.
   Its match vector resolves `partner_role:sample:v1` (`sample` is not one of
   the six), and CC's own compliance forms resolve roles
   outside the six (`formal/derivation/compliance_wire_forms.tsv:761-773`),
   and CC 8 lists "Various `partner_role:*` specializations" as "Cross-source
   design discussion needed" (`part_8_appendices.md:320`). The pin disagrees
   with itself. The draft takes the role as typed text and draws the node's
   refusal by its id (6.3).
4. **Who signs, and who ends (card and CC's text vs the cells at the pin; left as vendored; CC's text vs its cells: open for CIRISConstitution).** Section 1: the
   row is "cosigned under its own `consensus_protocol`"; CC 2.4 brings
   "partner records" onto the plane as cosigned rows, so that one signer or
   one subject cannot undo them, and "Retraction of a cosigned row is by the
   same quorum" (`part_2_the_grammar.md:302`, `:306`). The cells: the attest
   by a `registered` key under `selfAct` (source `derived`); the withdraw by
   the row's `author` or `subject` under `selfAct` (source `code-v61`), so a
   partner could withdraw a recognition about it. The confirms are the same
   either way. The draft offers End to the recognising affiliation only, and
   nothing on an inbound row (6.5, item 4); who signs is the node's to say.
5. **End's second row (card vs CC at the pin: left as vendored, proposed to CIRISRegistry; CC's text vs its cell: open for CIRISConstitution).** Section 2's End writes a
   `revocation:partner:{reason}` row "when the reason is to be stated". At the
   pin `{reason}` has no values, and the row's way back is in dispute between
   CC 3.1.1's text ("Immediate, non-rollbackable", `part_3_the_namespace.md:26`)
   and its cell (a withdraw undoes it), as CSD-122 6.6 records for a licence's
   revocation. The draft walks End as the withdrawal alone (6.5, item 1).
6. **'Mutual' and CC 2.3.2.4 (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Section 2's `recognition_direction`:
   "CC 2.3.2.4: bilateral ratification is consumer policy, so this is a
   display fold". CC 2.3.2.4 at the pin rules the `consent:partnership_grant`
   / `consent:partnership_accept` pair under one `bilateral_pair_id`
   (`part_2_the_grammar.md:241-243`, which reads it from CC 3.3.5 step 4,
   where the pair is named: `part_3_the_namespace.md:1995-2003`), not two
   `partner_role` rows, so the
   cite holds by analogy only. The draft draws `mutual` as the node sends it
   and folds nothing itself.
7. **Section 3's server facts (card vs the server and CIRISServer#752; left as vendored, proposed to CIRISRegistry).** v0.7.5 serves none of the four
   routes, and no affiliation (6.1), as section 3 says. Section 3 marks
   each of the four `blocked_by: CIRISServer#752`. That issue, read on
   2026-12-22 (open, with no comments), is the affiliation's write doors under CC
   rc8: self-founding, roles as scope presets with a term, licence doors and
   licence-class scope, the durable scoped delegation. It names no partner,
   recognition, forum or `partner_role` route. So #752 is a precondition of
   this page (founding an affiliation is in it; 6.1) and not the route that
   serves it: at v0.7.5 no CIRISServer issue found by search names one
   (`partner_role` finds only #423, the consent partnership's signing, and
   closed conformance issues). The gap's `blocked_on` says both; where the
   partner routes are asked for is 6.7, question 10.
8. **Placement (card vs this repo's shell; left as vendored, proposed to CIRISRegistry).** Section 2 places the page at "Communities and
   Businesses › People". That was this repo's grid, which phase 2 of
   CIRISClient#547 deleted (CSD-149, "One shell"). Under the destinations
   shell a card with no screen yet "is placed by its own card under §2.2 to
   §2.6" (CSD-149 section 2.7), so the card's owner places it under one of
   CSD-149's destinations.
9. **The tags (card vs the tag grammar; left as vendored, CIRISRegistry's to change).** Section 2 and its `csd:states` propose tags in the
   older naming, some under a prefix no primitive owns (`list`). The draft's
   tags are derived from its instances and its flow id `partners` (the card
   has no surface; `FSD/CSD5.md`, the tag grammar): `state_partners_partners`
   and `state_partners_lookup` for the list and the lookup (with their
   states), `row_partners_partner_row.<partner>` for a partner's row,
   `txt_partners_<id>` for each line (with `.<partner>` on a partner's own),
   `chip_partners_direction.<partner>`,
   `input_partners_<id>` for the fields, `opt_partners_form_kind` for the
   kinds, `btn_partners_<id>` for the acts, and `sheet_partners_<id>` for the
   two sheets. The `tag:` lines of section 2 are CIRISRegistry's to change.
10. **Words a person reads (card vs this repo's wording rule; left as vendored, a wording proposal to CIRISRegistry).** Section 2's
    `csd:states` sentences say "…no organization has recognised this one
    that this node knows of." and "Couldn't read partners from this node, so
    this list is not complete."; a person in this client reads "this device",
    never "node". Proposed wording, for CIRISRegistry to take: "No partners
    recognised yet, and no organization has recognised this one that this
    device knows of." and "Couldn't read partners from this device, so this
    list is not complete." Left as vendored; the draft's `empty` and `error`
    states carry no sentence of their own.
11. **The typed licence payload (card vs CC's text at the pin: left as vendored, proposed to CIRISRegistry; CC's text vs its family model: open for CIRISConstitution).** Section 1:
    the standing is a licence "which now carries the typed payload persist v60
    ported from `PartnerRecord` (capabilities, limits, `revision`)", and "The
    monotonic `revision` the record carried lives on in the licence payload."
    CC's text at the pin: of the three retired kinds, "no substrate admits
    them as record kinds, and everything they carried lives on the
    affiliation record" (CC
    3.3.9, `part_3_the_namespace.md:2443`); "the retired `partner_record` (CC
    3.3.9) constitutes nothing" (CC 3.4.9, `:2987`). CC's own family model
    gives the `licensure:{authority_id}` row's body as "typed licence /
    partner_record payload (check_licence_payload,
    check_partner_record_revision)", source `prose`
    (`manifests/family_model.json:57283`), and CC 6.1.1 still names
    "`revision` anti-rollback for `revocation` / `partner_record` /
    `org_membership`" (`part_6_the_coherence_mathematics.md:33`). The pin
    disagrees with itself, as CSD-122 6.6 records for a licence. The draft
    reads no licence payload: its licence line is CSD-122's status set (6.3).
    Decides: 6.7, question 11.

### 6.7 Open questions

Each stays open until the one named settles it. The draft takes no side beyond
what 6.2 says it reads from the cells.

1. **What a recognition is**: section 1's `partner_role:{role}` row by the
   recognising affiliation, or the trust-set edge CC's `recognition.state`
   names (6.6, item 2); and whether a partner without a licence is a partner
   at all (CC 3.3.9). Decides: CIRISConstitution for the model; CIRISRegistry
   for the card.
2. **Whether `{role}` is open vocabulary or the six listed** (6.6, item 3).
   Decides: CIRISConstitution.
3. **Who recognises and who ends**: the affiliation's quorum (CC 2.4,
   section 1) or one registered key and the row's author or subject (the
   cells); and whether the partner may withdraw a recognition about it (6.6,
   item 4; 6.5, item 4). Decides: CIRISConstitution for the cells,
   CIRISServer for the door.
4. **End's stated reason**: one act or two, whether the revocation row alone
   ends a recognition, the `{reason}` vocabulary, and whether that row has a
   way back (6.5, item 1). Decides: CIRISConstitution for the row, its
   vocabulary and its way back; CIRISRegistry for the card's act.
5. **Where the role row and a forum row are placed**, which decides whether
   Recognise and a forum are confirmed (6.2). Decides: CIRISRegistry for the
   card; CIRISConstitution if the placement is the family's.
6. **What the picker shows for a partner that is a single key**, with no
   public face (6.5, item 2). Decides: CIRISRegistry.
7. **Who may remove or change a forum line**, and whether the partner states
   its own (6.5, item 3). Decides: CIRISRegistry for the card;
   CIRISConstitution for the signer.
8. **Changing a partner's role**: a fresh recognition or a supersession of
   the role row (6.5, item 3). Decides: CIRISRegistry for the card.
9. **Where the page opens** under the destinations shell (6.6, item 8).
   Decides: CIRISRegistry for the card, this repo's owner for CSD-149's
   placement.
10. **Which issue carries the partner routes** (read, recognise, a forum,
    end): section 3 cites CIRISServer#752, whose text names none of them
    (6.6, item 7). Decides: CIRISServer.
11. **Whether a licence carries a typed payload ported from `PartnerRecord`**
    (capabilities, limits, a monotonic `revision`), or whether what the
    retired record carried lives on the affiliation record with nothing typed
    in its place (6.6, item 11). Decides: CIRISConstitution for the text and
    the family model; CIRISPersist for whether persist admits the payload;
    CIRISRegistry for section 1.
