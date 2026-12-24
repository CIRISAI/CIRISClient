# CSD-100 — The household (the Family hub, on Family › Rules)

**CSD**: CSD-100 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.3) · **Origin**: the plan's B5 Family; CIRISServer 0.5.216 (`/v1/families`, #627)
**Pairs with**: CSD-101 (the roster, on Family › People) · CSD-050 (the layer hub frame this renders inside) · CSD-106 (the invitee's inbox, drawn above the household on this hub)
**Under the destinations shell**: a group's members and invitations are on the one page every kind of group uses, CSD-103 (the client lead's decision of 2026-12-14, CSD-149 §6.3, 5; CIRISClient#383), which takes one group and draws that group (the client lead, 2026-12-18, CSD-149 §6.3, 11). This card cites it and owns no member list of its own there; the page is reached from the group's row on People (CSD-005 §2, CSD-149 §2.11) and from a chat's details (CSD-103 §1). CSD-149 §2.7 places this hub at **People, the household's page**. No press of the shell reaches it today (§2, gap `hub-not-reached`).
**Flow**: `testing/flows/drafts/csd-100-household.yaml` (staged; floor `unreleased`)

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person standing in Family can form a household, see which household they
are looking at and switch between the ones they are in, read how it decides
(`founder_only`, or a count of its members), and leave or dissolve it. A change
a household that counts signatures must sign shows who has signed and who has
not. What the network cannot do yet is said on the card rather than promised.**

A household is a CC 3.3.4 `family`: "a group of trusted nodes", "the wire-format
primitive for `cohort_scope: family` visibility scoping". "One identity MAY
belong to multiple families. Each family has its own DEK and its own membership
roster", so the card has a switcher and never assumes one. Serves **Contextual
Integrity**: `cohort_scope: family` content is structurally invisible outside
the roster (CC 5.2), so the roster and the rule that changes it are exactly
what decides who can read what the household shares.

Forming one needs an edition-one node (0.5.x) from CIRISServer 0.5.216 on
(CIRISServer#627). **A 0.6 node serves no household** (CIRISServer#908, "0.6:
families are not ported (no family scope on v62)"; §3): this app asks such a
node nothing and the hub says "Households aren't available on this device yet."

## 2. Surface (what)

```yaml csd:surface
surface: layer-family
screen: LayerFamily
```

**No new card: the Family hub IS the household.** The Family layer hub
(`LayerFamily`, CSD-050) has the mission "who is in this circle and the standing
rules that decide trust here". A second "Household" card beside it would be the
same idea under another name. So `LayerHubScreen` takes a `familyContent` slot,
and for the Family scope the household panel (`HouseholdPanel`,
`ui/screens/HouseholdsScreen.kt`) comes first, under the invitee's inbox
(CSD-106) and above the delegations card. The frame tag `layer_hub_family` and
`nav_epistemic_layer_family` are the hub's (CSD-050).

**Where it is reached.** The grid's Family › Rules that opened it was deleted
(CIRISClient#547). CSD-149 §2.7 places the hub under People, as the household's
page, and `destinationOf` files `Screen.LayerFamily` under People. No row of
People opens it: `GET /v1/communities` lists no household, so People draws no
household row (CSD-103 gap `households-on-this-page`), and the one way in left
in the code is the roster's "Go to Rules" (`onOpenHousehold`), whose own screen
nothing reaches (CSD-101). Gap `hub-not-reached`.

**The roster is not here.** Who is in the household is a People fact, and lives
on the roster (CSD-101). This card names only the **founders**, because under
`founder_only` they are the rule. Tapping the household row opens the roster.

**The accord family is not a household.** `AccordScreen`'s "accord family" is
the genesis bundle's lineage (its `family_key_id`), not a family row, on v62
(CC 4.2.6; persist `edition2/trust_root_group.rs:5-12`). On 0.5.x the node
reserves the `humanity-accord` id and answers 404 for it on every household
route (v0.5.255 `src/family_api.rs:516-519`, and the list leaves it out at
`:1009`). A 0.6 node serves no household route at all (§3). This card never
shows it.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:family_id
    use: display-only
    type: string
    example: "family:v1:9f2c4e…"
    renders: "one chip per household in the switcher (its name; the id only when the name is blank), the selected one marked; and the household row's mono meta line, middle-truncated"
    tag: households_switcher
  - ceg: x_private:family_name
    use: display-only
    type: string
    example: "The Okafors"
    renders: "Household — The Okafors"
    tag: household_name
  - ceg: x_private:consensus_protocol
    use: display-only
    type: string
    example: "quorum:2/3"
    renders: "Who decides — '{m} of {n} members must sign', both numbers read from the stored rule (consensus_protocol under it). founder_only reads 'A founder decides'. Any other string reads '<it>. This device can't make changes under that rule. You can still leave.'"
    tag: household_protocol
  - ceg: x_private:founders
    use: display-only
    type: "list[string]"
    example: ["You", "Bo"]
    renders: "Founders — You, Bo: the members whose role is founder, by contact name, else a short key; 'No founder is left' when none"
    tag: household_founders
  - ceg: x_private:my_role
    use: display-only
    type: "enum[founder,member]"
    example: "founder"
    renders: "You are — Founder. Absent: 'This was not provided.' in the error tone"
    tag: household_my_role
  - ceg: x_private:member_count
    use: display-only
    type: int
    example: 3
    renders: "Members — 3 members"
    tag: household_member_count
  - ceg: x_private:founded_at
    use: display-only
    type: timestamp
    example: "2026-09-20T10:00:00Z"
    renders: "Formed — 2026-09-20. Absent: 'This was not provided.' in the error tone"
    tag: household_founded
  - ceg: x_private:subject_key_ids
    use: display-only
    type: string
    example: "family:v1:9f2c4e…"
    renders: "the receipt on the household row: Who it is about — the family id (Wire)"
    tag: receipt_subject
  - ceg: x_private:attesting_key_id
    use: display-only
    type: string
    example: "wa-ada-88b1"
    renders: "Who sent it — the key that signed the current record (Wire). The node sends null for a row with no signed read, and the sheet then says 'This was not provided.' rather than guessing the founder"
    tag: receipt_attester
  - ceg: x_private:cohort_scope
    use: display-only
    type: string
    example: "family"
    renders: "Who can see it — the Family pill (Wire)"
    tag: receipt_scope
  - ceg: x_private:required_signatures
    use: display-only
    type: int
    example: 2
    renders: "the ceremony's '{signed} of {needed} signed' line, needed as the node's envelope answer said it"
    tag: household_change_signed_of
  - ceg: x_private:signers
    use: display-only
    type: "list[string]"
    example: ["me", "bo", "cy"]
    renders: "one chip per active member: 'You · proposed', 'Bo · signed', 'Cy · not yet'"
    tag: ceremony_household_change
  - ceg: x_private:household_name_draft
    use: emit
    type: string
    example: "The Okafors"
    renders: "the name field when forming a household (at most 200 characters, as the node allows)"
    tag: input_household_name
  - ceg: x_private:consensus_protocol_choice
    use: emit
    type: "enum[founder_only,majority,unanimous]"
    example: "founder_only"
    renders: "three chips: A founder decides (default, sent as no protocol) / Most members sign / Everyone signs. The node stores the last two as quorum:M/N over the founding roster"
    tag: opt_household_protocol_founder_only
  - ceg: x_private:membership_invitation
    use: display-only
    type: string
    example: "You form a household on your own. Once it exists, invite each person from Family › People; they join only by accepting."
    renders: "on a node that carries invitations (GET /v1/self/invites answers, ≥ 0.5.218) the form card drops its founding-member chips and says this instead, and the create sends no `members`: the node seats only the founder (`membership.founding_member_unsigned` otherwise). On an older node the chips stay. The invitee's inbox, accept and decline, sits above the household on this hub (CSD-106)"
    tag: household_create_found_alone
```

**The receipt's rule row is `NotSent`.** No `consent:scope` travels with a family
record, so the fifth fact is the node's silence and the sheet says so. The
dimension row shows the wire's own `"dimension": "family"` (v0.5.255
`src/family_api.rs:569-575`); the record has no registry dimension (a family is
a CC 3.3.4 `subject_kind`, not a CC 3.1 family), which is why every row above is
`x_private:`.

```yaml csd:states
populated: {tag: card_household, renders: "the switcher, the household row with its receipt, the rule card (name, who decides, founders, you are, members, formed), the governance sentence, Leave, Dissolve when this person's rule allows it, and the limits sentence"}
empty:     {tag: households_empty, renders: "You're not in a household yet. Form one here, then add people from your contacts. The form card (card_household_create) is shown above it, because an empty list has one useful next move"}
loading:   {tag: households_loading, renders: "a progress affordance and no sentence"}
error:     {tag: households_error, renders: "Couldn't read this (a failed read), or 'This device wouldn't list your households.' with the node's refusal by id (family.owner_session_required, …). A node without the routes renders households_not_on_this_node: This device can't form households yet. It needs ciris-server 0.5.216 or newer. A 0.6 node renders the same tag with: Households aren't available on this device yet."}
```

### 2.1 Governance decides what is offered

`governanceOf` reads the stored protocol the way the node's `Protocol::of` does
(v0.5.255 `src/family_api.rs:424-433`): `founder_only`, or `quorum:M/N` with
`2M > N`. `routeOf` then decides what each act becomes:

| act | founder_only, you are a founder | founder_only, you are not | quorum:M/N | any other protocol |
|---|---|---|---|---|
| dissolve (here), add, remove, role (CSD-101) | one call | not offered; the sentence says only a founder can | a **proposal** others must sign | not offered |
| leave | one call | one call | one call | one call |

A household that counts signatures is never offered a single call: the node
would refuse it `family.quorum_pending` (`needs_quorum`, `:1084-1089`, answered
by `dissolve` at `:1592-1594`) after the person had already acted. Leaving is
always the person's own act (the node's rule 5, `:33`; `leave` reads no
protocol, `:1393-1396`).

Who must sign is the node's rule, never a number this card types: a founder
under `founder_only`, and under `quorum:M/N` a strict majority of the
household's members, with M and N read from the stored rule. The model's roles,
policy and confirm for each row are cited in §2.4 (`csd:model`).

### 2.2 A change waiting on signatures

The quorum flow is `envelope → cosign → assemble`, and the node is
**stateless** about it: the envelope travels with the caller, each member
cosigns on their own node with their own pen, and any member assembles (v0.5.255
`src/family_api.rs:1730-1739`; the envelope route, `:1761-1926`, answers the
envelope and its signing bytes and keeps nothing). So the pending change lives
on the device that is carrying it (`HouseholdsViewModel.pending`, in memory):

* proposing shows a `CeremonyBlock` (`ceremony_household_change`): the proposal
  ("Remove Cy"), who proposed it, each active member as proposed / signed /
  not yet, and "{signed} of {needed} signed";
* **Sign it** (`btn_household_change_sign`) cosigns with this node's owner;
  **Say no** (`btn_household_change_refuse`) drops it from this device;
* **Copy for the others** (`btn_household_change_copy`) puts
  `{change_envelope, signatures}` on the clipboard; another member pastes it
  into `input_household_change_paste` and opens it (`btn_household_change_import`)
  on their own node, signs, and sends it back;
* **Make the change** (`btn_household_change_apply`) assembles once the node
  said the quorum is met, or the count reaches the number the envelope answer
  said is needed. The node verifies the quorum, not the client.

**Signing is the signature on the row.** A cosign signs the change envelope
and, since 0.5.218 (CIRISServer#908, persist v49), the exact rows the change
writes: a widening for an add, a removal for a remove, a widening carrying the
new role for a role change, and no row for a dissolve, whose terminal record the
envelope's signatures authorize (`family_rows`, `:725-767`; `cosign`,
`:1978-2057`). So the confirm belongs on Sign (CIRISClient#602), not on the
proposal: the envelope request signs nothing and keeps nothing, and is one
press (CSD-101 open question 1). The code puts no confirm in front of Sign or
Make the change, and does put one in front of the proposal (gaps
`sign-unconfirmed`, `apply-unconfirmed`, `propose-dissolve-confirmed`).

A pasted change for a household this person is not in on this node, or for a
`founder_only` household, is refused on the card
(`household_change_note`) and changes nothing.

### 2.3 The screen as a function of its inputs (CSD/5)

This section models what `HouseholdPanel` draws in
`ui/screens/HouseholdsScreen.kt`: the door (the node's edition), the list of
households and its switcher, the form card, the household row with its receipt,
the rule card, Leave and Dissolve, the change a household that counts
signatures is carrying, and the line the last act left. The same file draws the
roster (`HouseholdMembersScreen`, CSD-101, surface `household-members`); the
switcher, the refusal and notice lines and the three-fact sheet are one
composable each, drawn on both screens, so this card declares its own instances
for them on its own surface and names the same old tags under `was:` (CSD-101
does the same). The inbox above the household is CSD-106's
(`InvitesScreens.kt`), and the frame is CSD-050's (`LayerHubScreen.kt`); neither
is claimed here. `packaging/check_csd5.py` walks every state the blocks allow and
checks the laws in each (`FSD/CSD5.md`); the same model is `formal/csd5/CSD100.tla`.

**What the blocks describe: the right behaviour.** Where the Kotlin does
something else, the block says what the card wants and the difference is a
`csd:code_gaps` entry (§2.4); nothing is bent to pass. Everything here is **read
from source**: the client's Kotlin at this checkout, CIRISServer v0.5.255
(`src/family_api.rs`, the last 0.5 tag, which an edition-one node runs) and
CIRISServer v0.7.5 (`src/compose.rs`, `src/conformance.rs`). Nothing was
observed on a node in this revision.

* **The door is the edition.** `HouseholdsViewModel.served()` asks for
  households only on an edition-one node (no `edition` member on
  `GET /v1/federation/conformance`). Edition two (every 0.6 node) and a 0.5 node
  older than 0.5.216 are the card's two ends: one sentence, nothing to press
  (`terminal:`). The code draws the probe's first wait as the failed read and an
  edition it does not know as loading (gaps `hub-edition-pending-drawn-as-error`,
  `hub-edition-unknown-drawn-as-loading`), as the roster does.
* **Six confirms, decided by CC's cells** (`packaging/model/transitions.json`).
  Forming is a `group:roster` attest (the roster's first version, `put_family`,
  `:879-977`), confirmed at every scope: the checked block puts it behind a
  sheet (gap `create-unconfirmed`). Dissolving under `founder_only` writes one
  removal per member and then the empty record (`terminal_dissolve`,
  `:1630-1667`), a `membership:{stage}` attest at stage `removal`, confirmed
  (`dissolve_sheet`, as the code does). Leaving is the leaver's own removal
  (`leave_inner`, `:1400-1513`), the same family at stage `resignation`, whose
  cell is `confirm: false` (a way out): one step (gap `leave-confirmed`).
  Signing and making an add or a removal sign the widening or the removal
  row: confirmed (gaps `sign-unconfirmed`, `apply-unconfirmed`). Signing and
  making a role change or a dissolve sign the roster's next version, a
  `group:roster` supersede, which the cell takes in one step. The proposal
  signs no row (`row: null`, `confirm: false`).
* **Provisional, and why.** The server writes two rows for most of these acts,
  and the card files each by one of them; that is the card's reading, not a
  ruling. A removal under a rule that counts signatures is a supersede of the
  record that shrinks it (CC's `group:roster` supersede, `members:shrink`) and
  then the co-signed removal row (`:2233-2269`); the card files it by the row.
  A role change is a supersede of the record and then a co-signed widening that
  carries the new role (`:1556-1575`, `:2270-2296`; the signature is over that
  widening, `family_rows`, `:745-756`); the card, with CSD-101, files it by the
  record, as the roster's supersede. A dissolve under a rule that counts
  signatures is a terminal amendment of the record with `dissolved_at`
  (`quorum_terminal_dissolve`, `:1682-1728`), after which the node refuses
  every write to the household (`federation_group_dissolved`, `:2134-2143`),
  while CC's cell for `group:roster` supersede says it has a way back and
  CC 4.4.3.12 calls a dissolution "the `withdraws` of its record". These are
  recorded as a disagreement for CIRISConstitution, not decided here (open
  question 1).
* **A change being carried is a read of the app's own store** (`held`,
  `via: local`), as CSD-102's is: the node keeps nothing between the envelope
  and the assemble, so after a proposal, a signature or a paste the screen asks
  its store what change this household has waiting. A change proposed on the
  roster (CSD-101) is in the same store and is drawn here. The paste is checked
  by the app alone (`decodeCarry`, `importChange`): `paste_check` is that check.
* **Who "you" are, and the contacts** are read by the same view model
  (`GET /v1/setup/owned-nodes`, `GET /v1/contacts`) and are CSD-101's reads.
  Here they change only words (a name, "You") and whether Sign is offered, which
  the store answers (`held.signed`: the change carries this owner's signature).
* **Founding alone.** Whether the node carries invitations is
  `GET /v1/self/invites` answering (`InvitationsViewModel.support`), read by the
  inbox this hub composes (CSD-106's `load_inbox`): `support` here. A bare 404 is
  a node older than 0.5.218, where the founding-member chips stay and the
  limits sentence is true.

**Old tags.** `HouseholdTags` builds every tag from constants and one-line
builders, which the scan reads (`FSD/CSD5.md` §3), so each old tag is under
`was:`. The ceremony's tags come from `CeremonyBlock`'s `tagPrefix`, and the
three-fact sheet's from `ConfirmSheet`'s, as the roster's do.

```yaml csd:inputs
# The two ends the card means (CSD/5 L14): a node of another edition, which serves this app no household, and a 0.5
# node too old to have the routes. Neither has anything to press here; the person leaves by the shell.
terminal: "(edition = ok and edition.kind != one) or (families = ok and families.kind = not_served)"
terminal_why: "CSD-100 section 2.3, the door: a node that serves no household draws one sentence saying so and offers nothing; the household exists only where the node serves it"
local:
  # `var creating by remember` (HouseholdPanel): the form card is open beside a list that has households. The chip
  # toggles it.
  creating: {type: bool}
  # CreateHouseholdCard's own `remember`: the name (at most 200 characters) and the rule chosen.
  name:     {type: text, lives_while: form_shown}
  protocol: {type: enum, values: [founder_only, majority, unanimous], lives_while: form_shown}
  # PendingChangeBlock's `remember`: the change someone pasted.
  paste:    {type: text}
  # The household row's receipt sheet is open.
  receipt_open: {type: bool, lives_while: shown}
  # HouseholdsViewModel.notice and .refusal: what the last act came to, said once. The six notices are six sentences
  # a person reads under household_notice (households.notice_created "Household formed.", _left, _dissolved,
  # _proposed "Proposed. Sign it, then copy it to the others.", _signed, _applied), so each is its own value. refused
  # is the node's answer with its reason id (household_refusal, by id); failed is no answer, or a 5xx with no id
  # (NodeRefusal.isNoAnswer), drawn under the same tag as "it isn't known whether this was done"
  # (mobile.invites_no_answer).
  result: {type: enum, values: [none, created, left, dissolved, proposed, signed, applied, refused, failed], keyed_on: reason_id}
reads:
  # GET /v1/federation/conformance, asked by the app's own probe (CIRISApp.kt) and read here through
  # HouseholdsViewModel.edition(); this screen sends no request of its own for it.
  #   one:   no `edition` member (a 0.5.x node, NodeEdition.EDITION_1).
  #   two:   `"edition": 2` (a 0.6 node; CIRISServer v0.7.5 writes it, src/conformance.rs:503, :674).
  #   other: an `edition` member that is not 2 (NodeEdition.UNKNOWN from a node that answered).
  edition:
    via: {verb: GET, path: /v1/federation/conformance}
    of: []
    carries:
      kind: {type: enum, values: [one, two, other]}
  # GET /v1/families?after= at the node URL, every page (HouseholdsViewModel.reload), asked only of an edition-one node.
  # v0.5.255 src/family_api.rs list_families :990-1034: the owner gate admits a delegate for reads (:995), a missing
  # or foreign session is 401/403 family.owner_session_required (:276-282), a store failure 503 family.store_unavailable
  # (:258-265); every refusal carries its reason id (`refuse`, :146-152). listed: 200 {families, resume}, the fold of
  # households the owner is an active member of, the accord family left out (:1009). refused: a non-2xx the node
  # answered with an id. not_served: an id-less 404, a 0.5 node older than 0.5.216 with no households routes; the
  # client also reads 501 families.not_in_0_6 so, which only a 0.6 node sends and a 0.6 node is never asked.
  # Of the household shown (the selected one, else the first):
  #   may: direct, a founder where founders decide (Dissolve in one call); propose, a household that counts
  #        signatures (a proposal, and the change it carries); none, not a founder where founders decide, or a rule
  #        this app cannot read (governanceOf, routeOf). Leave is offered under every rule.
  families:
    via: {verb: GET, path: /v1/families}
    of: []
    carries:
      kind: {type: enum, values: [listed, refused, not_served], keyed_on: reason_id, served_by: node@1}
      # The list holds a household.
      any: {type: bool, facet: data}
      may: {type: enum, values: [direct, propose, none]}
    where:
      - "families.kind = listed or (not families.any and families.may = none)"
      - "families.any or families.may = none"
  # GET /v1/self/invites, read by the inbox this hub composes (InvitationsViewModel.support, CSD-106): listed is a
  # node that carries invitations (0.5.218 on), where a household is founded by its founder alone (v0.5.255
  # create_family :896-916 refuses any other founding member membership.founding_member_unsigned). not_served: an
  # id-less 404, a 0.5 node older than 0.5.218. refused: any other answer, which decides nothing (InviteSupport.UNKNOWN).
  support:
    via: {verb: GET, path: /v1/self/invites}
    of: []
    carries:
      kind: {type: enum, values: [listed, refused, not_served], keyed_on: reason_id, served_by: node@1}
  # HouseholdsViewModel.pending: the change this device is carrying for the household shown, in memory. The node keeps
  # none (v0.5.255 :1761-1926 answers the envelope and stores nothing). action: what it changes (the envelope's
  # `action`, :1741). signed: it carries this owner's signature (PendingChange.signedBy). met: the last cosign said
  # quorum_met, or the signatures reach the number the envelope answer said is needed.
  held:
    via: local
    of: []
    carries:
      action: {type: enum, values: [none, add, remove, role, dissolve]}
      signed: {type: bool, facet: data}
      met:    {type: bool, facet: data}
    where:
      - "held.action != none or (not held.signed and not held.met)"
  # importChange over the pasted text (decodeCarry): it is a change for a household that counts signatures and that
  # this person is in on this node. No request.
  paste_check:
    via: local
    of: [paste]
    carries:
      fits: {type: bool, facet: data}
writes:
  # POST /v1/families {name, consensus_protocol?, members?} (v0.5.255 create_family :879-977): the founder's signed
  # first record (put_family), the roster's first version. group:roster attest: the cell confirms it at every scope.
  # The code sends it from the button (gap `create-unconfirmed`). Founding members are sent only on a node that does
  # not carry invitations, and are not modelled (§2.3).
  create:
    via: {verb: POST, path: /v1/families}
    sends: [name, protocol]
    row: {family: "group:roster", verb: attest, scope: family}
    entered_at: family
    confirm: true
    observed_by: families
  # POST /v1/families/{id}/leave (leave :1380-1398, leave_inner :1400-1513): the leaver's own removal, signed by the
  # leaver, under any rule; the last founder of a household with others is refused family.last_founder (:1409-1411).
  # Under a rule that counts signatures a leaver who is on the record also writes the self-leave amendment, the record
  # minus their seat, signed by them alone (:1416-1506); the revocation is what replicates (:1507).
  # membership:{stage} attest at stage resignation: the cell is confirm false (a way out). The code asks a confirm
  # first (gap `leave-confirmed`).
  leave:
    via: {verb: POST, path: "/v1/families/{family_id}/leave"}
    sends: []
    row: {family: "membership:{stage}", verb: attest, scope: family}
    entered_at: family
    stage: resignation
    confirm: false
    observed_by: families
  # DELETE /v1/families/{id} under founder_only (dissolve :1584-1611, terminal_dissolve :1630-1667): one removal per
  # member, founders last, then the record superseded to an empty roster. membership:{stage} attest at stage removal,
  # confirmed (in CC's cell the last seat's removal withdraws the roster, `removal[last:seat]: cascade=group:roster/
  # over:withdrawn`). Provisional: the empty record is a second row (open question 1).
  dissolve:
    via: {verb: DELETE, path: "/v1/families/{family_id}"}
    sends: []
    row: {family: "membership:{stage}", verb: attest, scope: family}
    entered_at: family
    stage: removal
    confirm: true
    observed_by: families
  # POST /v1/families/{id}/changes/envelope {action: dissolve} in a household that counts signatures (:1761-1926):
  # the node answers the envelope, its signing bytes, the number needed and who may sign, and keeps nothing. It signs
  # no row and has a way back (Say no), so it is one press (CIRISClient#602). The code opens the sheet first (gap
  # `propose-dissolve-confirmed`).
  propose_dissolve:
    via: {verb: POST, path: "/v1/families/{family_id}/changes/envelope"}
    sends: []
    row: null
    confirm: false
  # POST /v1/families/{id}/changes/cosign {change_envelope, signatures} (cosign :1978-2057): this owner signs the
  # envelope and the rows the change writes (family_rows :725-767), and the node keeps nothing. The row is the one
  # the signature is over. add: a widening; remove: a removal; both confirmed (gap `sign-unconfirmed`).
  sign_add:
    via: {verb: POST, path: "/v1/families/{family_id}/changes/cosign"}
    sends: []
    row: {family: "membership:{stage}", verb: attest, scope: family}
    entered_at: family
    stage: widening
    confirm: true
    observed_by: held
  sign_remove:
    via: {verb: POST, path: "/v1/families/{family_id}/changes/cosign"}
    sends: []
    row: {family: "membership:{stage}", verb: attest, scope: family}
    entered_at: family
    stage: removal
    confirm: true
    observed_by: held
  # role and dissolve: the roster's next version. group:roster supersede, confirm false. Provisional (open question 1):
  # a role's signature is also over a widening that carries the new role (family_rows :745-756), which this card and
  # CSD-101 do not file it by; a dissolve's signature is over the envelope alone (:757-763).
  sign_role:
    via: {verb: POST, path: "/v1/families/{family_id}/changes/cosign"}
    sends: []
    row: {family: "group:roster", verb: supersede, scope: family}
    entered_at: family
    confirm: false
    observed_by: held
  sign_dissolve:
    via: {verb: POST, path: "/v1/families/{family_id}/changes/cosign"}
    sends: []
    row: {family: "group:roster", verb: supersede, scope: family}
    entered_at: family
    confirm: false
    observed_by: held
  # POST /v1/families/{id}/changes/assemble {change_envelope, signatures} (assemble :2084-2302): the node counts the
  # signatures against the rule and writes the change, the assembler's own pen signing it. An add is the co-signed
  # widening alone (:2152-2199); a removal and a role change are a supersede of the record under the quorum
  # (:2233-2250) and then the co-signed removal or widening row (:2256-2296); a dissolve is the terminal amendment
  # (:2134-2150). Filed by the same rows as the signature (gap `apply-unconfirmed` for add and remove; open
  # question 1 for remove and role).
  apply_add:
    via: {verb: POST, path: "/v1/families/{family_id}/changes/assemble"}
    sends: []
    row: {family: "membership:{stage}", verb: attest, scope: family}
    entered_at: family
    stage: widening
    confirm: true
    observed_by: families
  apply_remove:
    via: {verb: POST, path: "/v1/families/{family_id}/changes/assemble"}
    sends: []
    row: {family: "membership:{stage}", verb: attest, scope: family}
    entered_at: family
    stage: removal
    confirm: true
    observed_by: families
  apply_role:
    via: {verb: POST, path: "/v1/families/{family_id}/changes/assemble"}
    sends: []
    row: {family: "group:roster", verb: supersede, scope: family}
    entered_at: family
    confirm: false
    observed_by: families
  apply_dissolve:
    via: {verb: POST, path: "/v1/families/{family_id}/changes/assemble"}
    sends: []
    row: {family: "group:roster", verb: supersede, scope: family}
    entered_at: family
    confirm: false
    observed_by: families
defs:
  edition_one: "edition = ok and edition.kind = one"
  listed:      "edition_one and families = ok and families.kind = listed"
  shown:       "listed and families.any"
  quorum:      "shown and families.may = propose"
  form_shown:  "listed and (creating or not families.any)"
  alone:       "support = ok and support.kind = listed"
  legacy:      "support = ok and support.kind = not_served"
  held_card:   "quorum and held = ok and held.action != none"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HouseholdsScreen.kt
instances:
  # The door: which edition the node is. Only an edition-one node is asked for households. On edition two the code
  # says "Households aren't available on this device yet." under households_not_on_this_node. It draws the probe's
  # first wait as the failed read (gap `hub-edition-pending-drawn-as-error`) and an edition it does not know as loading
  # (gap `hub-edition-unknown-drawn-as-loading`).
  - id: door
    primitive: StateBlock
    of: edition
    present: "not edition_one"
    states:
      idle:             "edition = idle"
      loading:          "edition = pending"
      error:            "edition = failed"
      not_on_this_node: "edition = ok and edition.kind = two"
      unknown:          "edition = ok and edition.kind = other"
    was: {error: households_error, not_on_this_node: households_not_on_this_node}
  # The households read. The code draws loading before it is asked (gap `households-not-asked-drawn-as-loading`),
  # keeps the old list under a re-read (gap `hub-reread-keeps-list`), draws a 5xx with no id as the refusal (gap
  # `hub-read-no-answer-as-refusal`) and offers no Try again (gap `hub-read-failure-no-retry`).
  - id: households
    primitive: StateBlock
    of: families
    present: edition_one
    states:
      idle:             "families = idle"
      loading:          "families = pending"
      error:            "families = failed"
      refused:          "families = ok and families.kind = refused"
      not_on_this_node: "families = ok and families.kind = not_served"
      empty:            "listed and not families.any"
      populated:        shown
    was: {loading: households_loading, error: households_error, refused: households_error, not_on_this_node: households_not_on_this_node, empty: households_empty}
  # The switcher's row: one chip per household (the act `household`), Form another, and Refresh. Drawn whenever the
  # list answered, an empty list included (then it holds Refresh alone).
  - {id: switcher, primitive: CardShell, of: families, present: listed, was: households_switcher}
  # What the last act came to. Drawn while the list is drawn. The code also draws what the roster's last act left
  # (gap `messages-carried-from-the-roster`).
  - {id: refusal, primitive: FieldRow, present: "listed and result = refused", was: household_refusal}
  - {id: no_answer, primitive: FieldRow, present: "listed and result = failed", was: household_refusal}
  - {id: notice, primitive: FieldRow, present: "listed and result in [created, left, dissolved, proposed, signed, applied]", was: household_notice}
  # ── form one ──
  - {id: form, primitive: CardShell, present: form_shown, was: card_household_create}
  - {id: name, primitive: Field, var: name, present: form_shown, was: input_household_name}
  - {id: protocol, primitive: Choice, var: protocol, present: form_shown, was: "opt_household_protocol_$choice"}
  # "How many must sign is counted from who is in it when you form it." (households.create_quorum_note).
  - {id: quorum_note, primitive: FieldRow, present: "form_shown and protocol != founder_only"}
  - {id: found_alone, primitive: FieldRow, present: "form_shown and alone", was: household_create_found_alone}
  - {id: founding, primitive: Chip, per: contact, present: "form_shown and not alone", was: "chk_household_founding_$keyId"}
  - id: create_sheet
    primitive: ConfirmSheet
    while: form_shown
    shows: [name, protocol]
    confirm:
      - issue: create
        on_ok:      [{set: {creating: false, result: created}}, {ask: families}]
        on_refused: [{set: {creating: false, result: refused}}]
        on_fail:    [{set: {creating: false, result: failed}}, {ask: families}]
  # ── the household shown ──
  # The household row (its press opens the roster), with the receipt's hamburger. One row: the household shown.
  - {id: record, primitive: ItemRow, of: families, per: household, present: shown, was: household_record}
  - {id: receipt, primitive: ReceiptSheet, per: household, present: "shown and receipt_open"}
  - {id: household_card, primitive: CardShell, of: families, present: shown, was: card_household}
  - {id: name_row, primitive: FieldRow, of: families, present: shown, was: household_name}
  - {id: protocol_row, primitive: FieldRow, of: families, present: shown, was: household_protocol}
  - {id: founders_row, primitive: FieldRow, of: families, present: shown, was: household_founders}
  - {id: my_role_row, primitive: FieldRow, of: families, present: shown, was: household_my_role}
  - {id: member_count, primitive: FieldRow, of: families, present: shown, was: household_member_count}
  - {id: founded_row, primitive: FieldRow, of: families, present: shown, was: household_founded}
  # GovernanceNote: "Only a founder can change who is in this household. You can still leave it." under founder_only
  # (to a founder too) / "A change here needs {m} of {n} members to sign, each on their own device." / the rule as
  # the node wrote it and "This device can't make changes under that rule. You can still leave."
  - {id: rule_note, primitive: FieldRow, of: families, present: shown, was: household_governance_note}
  # The limits of a node that adds directly (0.5.216 and 0.5.217, §3.2): drawn only where they hold. The code says
  # them on every node (gap `hub-limits-said-on-every-node`).
  - {id: limits, primitive: FieldRow, present: "shown and legacy", was: household_limits}
  # The three facts (household, what changes, who signs). One composable (HouseholdConfirm), opened for whichever act
  # waits; on this card for a dissolve where founders decide.
  - id: dissolve_sheet
    primitive: ConfirmSheet
    while: "shown and families.may = direct"
    shows: []
    confirm:
      - issue: dissolve
        on_ok:      [{set: {result: dissolved, receipt_open: false}}, {ask: families}]
        on_refused: [{set: {result: refused}}]
        on_fail:    [{set: {result: failed}}, {ask: families}]
    was: {root: sheet_confirm_household, fact_1: confirm_household_fact_1, fact_2: confirm_household_fact_2, fact_3: confirm_household_fact_3, note: confirm_household_note, confirm: btn_confirm_household_confirm, cancel: btn_confirm_household_cancel}
  # ── the change this household is carrying ──
  - id: change
    primitive: Ceremony
    of: held
    per: change
    slots: [threshold, signer]
    present: held_card
    was: {root: ceremony_household_change, threshold: household_change_signed_of, signer: "household_change_signer_$signer"}
  # Signing or making an add or a removal signs its row: three facts first (not drawn by the code: gaps
  # `sign-unconfirmed`, `apply-unconfirmed`).
  - id: sign_add_sheet
    primitive: ConfirmSheet
    while: "held_card and not held.signed and held.action = add"
    shows: []
    confirm:
      - issue: sign_add
        on_ok:      [{set: {result: signed}}, {ask: held}]
        on_refused: [{set: {result: refused}}]
        on_fail:    [{set: {result: failed}}, {ask: families}, {ask: held}]
  - id: sign_remove_sheet
    primitive: ConfirmSheet
    while: "held_card and not held.signed and held.action = remove"
    shows: []
    confirm:
      - issue: sign_remove
        on_ok:      [{set: {result: signed}}, {ask: held}]
        on_refused: [{set: {result: refused}}]
        on_fail:    [{set: {result: failed}}, {ask: families}, {ask: held}]
  - id: apply_add_sheet
    primitive: ConfirmSheet
    while: "held_card and held.met and held.action = add"
    shows: []
    confirm:
      - issue: apply_add
        on_ok:      [{set: {result: applied}}, {drop: [held]}, {ask: families}]
        on_refused: [{set: {result: refused}}]
        on_fail:    [{set: {result: failed}}, {ask: families}]
  - id: apply_remove_sheet
    primitive: ConfirmSheet
    while: "held_card and held.met and held.action = remove"
    shows: []
    confirm:
      - issue: apply_remove
        on_ok:      [{set: {result: applied}}, {drop: [held]}, {ask: families}]
        on_refused: [{set: {result: refused}}]
        on_fail:    [{set: {result: failed}}, {ask: families}]
  # Someone else's change arrives as text, because the node has no inbox for it. Drawn for every household that
  # counts signatures.
  - {id: paste_card, primitive: CardShell, present: quorum, was: "card_${HouseholdTags.CHANGE}_paste"}
  - {id: paste, primitive: Field, var: paste, present: quorum, on_change: [{drop: [paste_check]}], was: input_household_change_paste}
  - {id: paste_note, primitive: FieldRow, of: paste_check, present: "quorum and paste_check = ok and not paste_check.fits", was: household_change_note}
```

```yaml csd:acts
acts:
  # Asked without a press. The edition is the app's own probe, repeated until the node answers. The households are
  # asked when the panel is composed (LaunchedEffect, HouseholdsViewModel.load) on an edition-one node; whether the
  # node carries invitations is asked by the inbox the hub composes (CSD-106).
  - {id: probe, present: "edition != ok", effect: [{ask: edition}]}
  - {id: load, present: "edition_one and families = idle", effect: [{ask: families}]}
  - {id: load_support, present: "support = idle", effect: [{ask: support}]}
  # The change this device is carrying is read from its own store whenever the panel draws a household that counts
  # signatures (`pending`, collected by HouseholdPanel), so a change proposed on the roster (CSD-101) is drawn here
  # without a press.
  - {id: load_held, present: "quorum and held = idle", effect: [{ask: held}]}
  # Try again on a read that failed or was refused. Not drawn by the code (gap `hub-read-failure-no-retry`).
  - {id: retry, present: "edition_one and (families = failed or (families = ok and families.kind = refused))", effect: [{ask: families}]}
  # Refresh, in the switcher (HouseholdsViewModel.load).
  - {id: refresh, present: listed, effect: [{ask: families}], was: btn_households_refresh}
  # A household's chip. The model follows one household (CSD5.md section 6, 3); what the press does to this screen's
  # own state is here: the last message goes (HouseholdsViewModel.select).
  - {id: household, per: household, present: shown, effect: [{set: {result: none}}], was: "chip_household_$familyId"}
  # ── form one ──
  # "Form another": toggles the form card and clears the last message. Drawn only beside a list that has households.
  - {id: create_open, present: shown, effect: [{toggle: creating}, {set: {result: none}}], was: btn_household_create_open}
  - {id: create_cancel, present: "form_shown and families.any", effect: [{set: {creating: false}}], was: btn_household_create_cancel}
  # "Form it": disabled while the name is blank (and while a write is out, which the model does not follow).
  - id: create_submit
    present: form_shown
    enabled: "name != blank"
    reason: family.name_empty
    effect: [{set: {result: none}}, {open: create_sheet}]
    was: btn_household_create_submit
  # ── the household shown ──
  # The household row's press: the roster (CSD-101).
  - {id: open_members, present: shown, effect: [{leave: true}], was: household_record}
  - {id: open_receipt, per: household, present: shown, effect: [{set: {receipt_open: true}}]}
  - {id: receipt_close, present: "shown and receipt_open", effect: [{set: {receipt_open: false}}]}
  # Leave: offered under every rule, one step.
  - id: leave
    present: shown
    effect:
      - set: {result: none}
      - issue: leave
        on_ok:      [{set: {result: left, receipt_open: false}}, {ask: families}]
        on_refused: [{set: {result: refused}}]
        on_fail:    [{set: {result: failed}}, {ask: families}]
    was: btn_household_leave
  # Dissolve: where founders decide, a founder's one call behind the three facts; where the household counts
  # signatures, the proposal, at the press. Nobody else is offered it.
  - {id: dissolve, present: "shown and families.may = direct", effect: [{set: {result: none}}, {open: dissolve_sheet}], was: btn_household_dissolve}
  - id: dissolve_propose
    present: quorum
    effect:
      - set: {result: none}
      - issue: propose_dissolve
        on_ok:      [{set: {result: proposed}}, {ask: held}]
        on_refused: [{set: {result: refused}}]
        on_fail:    [{set: {result: failed}}, {ask: families}]
    was: btn_household_dissolve
  # ── the change this household is carrying ──
  # Sign it: offered while this owner has not signed. An add or a removal opens its sheet; a role change or a dissolve
  # is signed at the press.
  - {id: sign_add, present: "held_card and not held.signed and held.action = add", effect: [{set: {result: none}}, {open: sign_add_sheet}], was: btn_household_change_sign}
  - {id: sign_remove, present: "held_card and not held.signed and held.action = remove", effect: [{set: {result: none}}, {open: sign_remove_sheet}], was: btn_household_change_sign}
  - id: sign_role
    present: "held_card and not held.signed and held.action = role"
    effect:
      - set: {result: none}
      - issue: sign_role
        on_ok:      [{set: {result: signed}}, {ask: held}]
        on_refused: [{set: {result: refused}}]
        on_fail:    [{set: {result: failed}}, {ask: families}, {ask: held}]
    was: btn_household_change_sign
  - id: sign_dissolve
    present: "held_card and not held.signed and held.action = dissolve"
    effect:
      - set: {result: none}
      - issue: sign_dissolve
        on_ok:      [{set: {result: signed}}, {ask: held}]
        on_refused: [{set: {result: refused}}]
        on_fail:    [{set: {result: failed}}, {ask: families}, {ask: held}]
    was: btn_household_change_sign
  # Say no: the change leaves this device (HouseholdsViewModel.discardChange). Nothing is sent.
  - {id: refuse, present: held_card, effect: [{drop: [held]}], was: btn_household_change_refuse}
  # Copy for the others: the envelope and the signatures so far, to the clipboard.
  - {id: copy, present: held_card, effect: [], was: btn_household_change_copy}
  # Make the change: enabled once the node said the quorum is met, or the signatures reach the number needed.
  - {id: apply_add, present: "held_card and held.action = add", enabled: "held.met", reason: family.quorum_pending, effect: [{set: {result: none}}, {open: apply_add_sheet}], was: btn_household_change_apply}
  - {id: apply_remove, present: "held_card and held.action = remove", enabled: "held.met", reason: family.quorum_pending, effect: [{set: {result: none}}, {open: apply_remove_sheet}], was: btn_household_change_apply}
  - id: apply_role
    present: "held_card and held.action = role"
    enabled: "held.met"
    reason: family.quorum_pending
    effect:
      - set: {result: none}
      - issue: apply_role
        on_ok:      [{set: {result: applied}}, {drop: [held]}, {ask: families}]
        on_refused: [{set: {result: refused}}]
        on_fail:    [{set: {result: failed}}, {ask: families}]
    was: btn_household_change_apply
  - id: apply_dissolve
    present: "held_card and held.action = dissolve"
    enabled: "held.met"
    reason: family.quorum_pending
    effect:
      - set: {result: none}
      - issue: apply_dissolve
        on_ok:      [{set: {result: applied}}, {drop: [held]}, {ask: families}]
        on_refused: [{set: {result: refused}}]
        on_fail:    [{set: {result: failed}}, {ask: families}]
    was: btn_household_change_apply
  # Open it: the pasted change is checked on this device and, if it fits, becomes the change carried.
  - id: import
    present: quorum
    enabled: "paste != blank"
    reason: households.change_paste_hint
    effect: [{ask: paste_check}, {ask: held}]
    was: btn_household_change_import
```

**What the model does not follow** (`CSD5.md` §6):

* **A write in flight.** While one is out the code disables Form it, Leave,
  Dissolve and Make the change and hides Sign it (`busy`); the model takes each
  write as one step and draws no disabled control for it.
* **The form card's own timing.** The code closes the card ("Form another")
  at the press of Form it and reports at the answer; the model closes it at the
  answer (each branch of `create` sets `creating` false). A list with no
  household keeps the card drawn either way.
* **The founding members.** On a node that does not carry invitations the form
  card offers one chip per contact and sends the picked ones as `members`; the
  model draws the chip and does not keep who is picked (as CSD-102 does), since
  every pick is drawn when it is sent. Whether this person has any contact is
  not a model value.
* **More than one household.** The switcher's chips are followed only for what
  they do to this screen's own state; the change being carried is drawn only for
  the household it names (`pending.familyId`), which the model folds into
  `held`. A pasted change for another household the person is in moves the
  selection to it (`importChange`); the model follows one household.
* **Text.** The pasted text is cleared when it opens a change; the model keeps
  a text only blank or filled and does not clear it there. A change that opens
  also clears the last refusal (`importChange`) and leaves a notice standing;
  the model's Open it leaves `result` as it was.
* **A re-read in flight.** The list keeps its last answer on screen while it is
  asked again (gap `hub-reread-keeps-list`); `ask` drops the answer first, so the
  model draws loading in that window.
* **After a write nobody answered** the code reads the households and the
  roster's invitations again (`rereadAfterNoAnswer`); the invitations are
  CSD-101's read, and every `on_fail` here asks `families`.
* **The receipt's five facts** are drawn by `ItemRow` and `ReceiptSheet`
  (`ui/primitives`), not by this file; the model draws the sheet and its open
  and close.

### 2.4 Where the code differs from this card, and the model it cites

Each entry is checked against the tree by `packaging/check_csd_code_gaps.py`.
When a gap closes, its entry is deleted in the same commit.

```yaml csd:code_gaps
- id: hub-not-reached
  card: 'the household is the household''s page on People (CSD-149 section 2.7), reached from its row on People like every group''s page (CSD-103 section 1)'
  code: 'no press of the shell reaches Screen.LayerFamily: People draws no household row (GET /v1/communities lists none, CSD-103 gap households-on-this-page), and the one way in is the roster''s Go to Rules, whose own screen nothing reaches (CSD-101)'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 'onOpenHousehold = \{ currentScreen = Screen\.LayerFamily \}'
  blocked_on: 'CIRISClient#383'
- id: create-unconfirmed
  card: 'forming a household is a group:roster attest, which CC confirms at every scope: Form it opens the three facts (which household, what changes, who signs) and the node is asked only from its confirm (section 2.3, the sheet create_sheet)'
  code: 'Form it sends POST /v1/families from the button; there is no sheet'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HouseholdsScreen.kt
  open_while: 'onClick = \{ onCreate\(name, protocol, if \(foundAlone\) emptyList\(\) else founding\.toList\(\)\) \}'
- id: leave-confirmed
  card: 'leaving is the person''s own resignation and a way out (membership:{stage} attest at stage resignation, the pinned cell confirm false): one step, no sheet (section 2.3, the act leave)'
  code: 'Leave opens the three-fact sheet (HouseholdAct.Leave through HouseholdsViewModel.request and HouseholdConfirm) and sends from its confirm'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HouseholdsScreen.kt
  open_while: 'onLeave = \{ viewModel\.request\(HouseholdAct\.Leave\) \}'
- id: propose-dissolve-confirmed
  card: 'proposing a dissolve in a household that counts signatures (POST /v1/families/{family_id}/changes/envelope) signs no row and keeps nothing on the node: one press, and the confirm is on the signature (CIRISClient#602; section 2.3, the act dissolve_propose)'
  code: 'Dissolve opens the three-fact sheet whatever the rule, and confirmHouseholdAct sends the proposal from its confirm (ActRoute.PROPOSE); the signature that follows is one press (gap sign-unconfirmed), so today this sheet is the only confirm before it: the fix moves the confirm to Sign first'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/HouseholdsViewModel.kt
  open_while: 'ActRoute\.PROPOSE -> propose\(family, act, null, null\)'
- id: sign-unconfirmed
  card: 'signing an add or a removal signs the widening or the removal row (v0.5.255 family_rows, cosign): Sign it opens the three facts first (section 2.3, the sheets sign_add_sheet and sign_remove_sheet; CIRISClient#602)'
  code: 'Sign it calls HouseholdsViewModel.sign at the press, whatever the change'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HouseholdsScreen.kt
  open_while: 'onSign = if \(!pending\.signedBy\(me\) && !busy\) \(\{ viewModel\.sign\(\) \}\) else null'
- id: apply-unconfirmed
  card: 'making an add or a removal writes the widening or the removal, the assembler''s own pen signing it: Make the change opens the three facts first (section 2.3, the sheets apply_add_sheet and apply_remove_sheet)'
  code: 'Make the change calls HouseholdsViewModel.apply at the press, whatever the change'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HouseholdsScreen.kt
  open_while: 'onClick = \{ viewModel\.apply\(\) \}'
- id: disabled-says-nothing
  card: 'a control that is drawn and disabled says why: Form it with no name (family.name_empty), Make the change before enough have signed (family.quorum_pending), Open it with nothing pasted (households.change_paste_hint) (section 2.3, the acts create_submit, apply_*, import)'
  code: 'the three buttons are drawn disabled with no sentence beside them'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HouseholdsScreen.kt
  open_while: 'enabled = !busy && \(pending\.quorumMet \|\| pending\.signatures\.size >= pending\.required\),'
- id: row-signatures-dropped
  card: 'a change is carried with every signer''s signatures as the node gave them, the threshold signature and the signatures over the rows the change writes (row_signatures, CIRISServer#908, persist v49 on 0.5.218), and Make the change sends them back, so the node can count a co-signed row (section 2.2)'
  code: 'FamilySignatureDto keeps member_id and the two threshold signatures only; the cosign answer''s row_signatures are dropped on decode, and the carried text, the next cosign and the assemble send signatures without them. At the assemble the node then finds no other signer''s scrub over the row (roster_rows.rs cosignatures_for :62-86 reads only row_signatures), so the widening or removal carries the assembler''s signature alone, which persist judges by the household''s rule (family_api.rs :2182-2190, :2262-2267, :2288-2295): under any rule that counts signatures (a strict majority of two or more members needs at least two) the add, the removal and the role change are refused, the removal and the role change only after the record''s supersede was written (:2244-2250). A dissolve signs no row and is unaffected. Read from source at CIRISServer v0.5.255, not observed on a node'
  issue: 'CIRISClient#629'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/federation/Family.kt
  open_while: '@SerialName\("mldsa65_signature_base64"\) val mldsa65SignatureBase64: String\? = null,\s*\n\)\s*\n\s*\n/\*\*\s*\n \* `POST /v1/families/\{id\}/changes/envelope`'
- id: hub-limits-said-on-every-node
  card: 'the limits sentence is said only where it holds, a node that adds directly (0.5.216 and 0.5.217, section 3.2), which GET /v1/self/invites answering an id-less 404 tells (section 2.3, the FieldRow limits)'
  code: 'the household card draws households.limits under every household, on a node that carries invitations too, where a new member and a new role do reach the other members and someone removed can be added back'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HouseholdsScreen.kt
  open_while: 'localizedString\("households\.limits"\), style = CirisTheme\.type\.body, color = t\.dim,'
- id: messages-carried-from-the-roster
  card: 'the hub opens with no message: the notice and the refusal it draws are what this screen''s last act came to (section 2.3, the local result)'
  code: 'the hub shares HouseholdsViewModel with the roster (CSD-101) and does not clear its notice or refusal when it opens, so what the roster''s last act came to ("Invitation sent", "Removed.", a refusal) is drawn on the hub'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HouseholdsScreen.kt
  open_while: 'LaunchedEffect\(viewModel\.edition\(\)\) \{ viewModel\.load\(\) \}\s*\n\s*var creating by remember'
- id: households-not-asked-drawn-as-loading
  card: 'before the households are asked for, the list is in its own idle state; loading is only while a read is in flight (CSD/5 L3)'
  code: 'HouseholdsViewModel starts its list as HouseholdsLoad.Loading, so households_loading is drawn before anything is asked'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/HouseholdsViewModel.kt
  open_while: 'MutableStateFlow<HouseholdsLoad>\(HouseholdsLoad\.Loading\)'
- id: hub-reread-keeps-list
  card: 'asking again drops the last answer first (CSD5.md section 6): a re-read of the households, from Refresh or after an act, draws loading until the node answers'
  code: 'reload sets Loading only when no list is held, so the old household, Leave and Dissolve included, stays drawn under a re-read'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/HouseholdsViewModel.kt
  open_while: 'if \(_load\.value !is HouseholdsLoad\.Loaded\) _load\.value = HouseholdsLoad\.Loading'
- id: hub-read-no-answer-as-refusal
  card: 'a households read that got no answer (nothing came back, or a 5xx with no reason id) is the failed read, error; refused is the node''s answer with its reason id (section 2.3, the read families)'
  code: 'reload takes every NodeRefusal but an id-less 404 and families.not_in_0_6 as the node''s refusal, so a 502 with no id is drawn as "This device wouldn''t list your households."'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/HouseholdsViewModel.kt
  open_while: 'NotOnThisNode\(e\.message\)\)\s*\n\s*else HouseholdsLoad\.Failed\(ReadFailure\.Failed\(e\.detail \?: e\.reasonId\), e\)'
- id: hub-read-failure-no-retry
  card: 'a households read that failed or was refused offers Try again, which asks it again (section 2.3, the act retry)'
  code: 'HouseholdsFailure draws the StateBlock with no action: the failed read says "Try refreshing" and nothing on the hub refreshes, since the switcher and its Refresh are drawn only once the list answered'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HouseholdsScreen.kt
  open_while: 'StateBlock\(state, tag = tag\)\s*\n\}'
- id: hub-edition-unknown-drawn-as-loading
  card: 'a node whose conformance answer names an edition this app does not know is its own end of the door, unknown, with a sentence saying so (section 2.3, the StateBlock door)'
  code: 'reload draws HouseholdsLoad.Loading for an edition that is neither one nor two from a node that answered, and asks nothing, so households_loading spins with no end'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/HouseholdsViewModel.kt
  open_while: 'else if \(unreachable\.invoke\(\)\) HouseholdsLoad\.Failed\(ReadFailure\.Failed\(null\)\)\s*\n\s*else HouseholdsLoad\.Loading'
- id: hub-edition-pending-drawn-as-error
  card: 'while the app''s probe of the edition waits for its first answer the door draws loading; error is only a probe that got no answer (section 2.3, the StateBlock door)'
  code: 'the app''s node capabilities start as NodeCapabilities.UNREACHABLE, the value a failed probe leaves, so before the first answer the hub draws "Couldn''t read this" (households_error)'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 'var nodeCapabilities by remember\(effectiveNodeUrl\) \{\s*\n\s*mutableStateOf\(ai\.ciris\.mobile\.shared\.models\.capability\.NodeCapabilities\.UNREACHABLE\)'
```

The card cites the model; it does not restate it.
`packaging/check_csd_model.py` holds these lines to the pinned
`transitions.json` and `STATE_TABLE.tsv` (CIRISConstitution `6fb9dae`).
`group.formed` is the household's founding (the founder's first row);
`group.quorum_change` is a change the household's rule holds until enough
members sign (`held`) and the change once they have (`applied`).

```yaml csd:model
- var: group.formed
  states: 'formed'
  code: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/HouseholdsViewModel.kt
  code.formed: 'HouseholdNotice\.CREATED'
- var: group.quorum_change
  states: 'held applied'
  code: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/HouseholdsViewModel.kt
  code.held: 'data class PendingChange\('
  code.applied: 'HouseholdNotice\.APPLIED'
# Forming: the roster's first version.
- act: 'group:roster attest'
  roles: 'member'
  policy: 'selfAct'
  confirm: 'true'
# Leaving (stage resignation, one step), a founder's dissolve (removal), and the rows a signature or an assemble
# puts for an add (widening) or a removal (removal). The cell is read by stage.
- act: 'membership:{stage} attest'
  roles: 'founder member self'
  policy: 'cosigned'
  confirm: 'true'
# A role change and a dissolve signed under a rule that counts signatures: the roster's next version.
- act: 'group:roster supersede'
  roles: 'member'
  policy: 'cosigned'
  confirm: 'false'
```

## 3. Contracts (who)

All node-owned, all at the node URL (`ClientHouseholds(apiClient, { nodeRoutes.value })`, read at each call),
never `$baseUrl`, and asked **only of an edition-one node**
(`HouseholdsViewModel.served()`): every read and every act goes through it, so
on edition two nothing below is sent. The 0.5 column is CIRISServer v0.5.255
(`src/family_api.rs`, routes mounted at `:2309-2326`), read from source at that
tag. The 0.6 column is CIRISServer v0.7.5, where households are not ported
(CIRISServer#908): the list, the create, one household and the invitations
answer 501 `families.not_in_0_6`, "Households aren't available on this device
yet." (`src/compose.rs:1366-1377`), and every other household route is not
mounted (`src/compose.rs:1561-1563`), so a node folded with an AI assistant
passes it to the assistant (`src/compose.rs:1612-1626`), which serves no
`/v1/families` (CIRISAgent v3.0.13 `routes/node_proxy.py`, the node's own 404
returned as it is).

| value | endpoint | owner | 0.5 (edition 1) | 0.6 (edition 2) |
|---|---|---|---|---|
| which edition | `GET /v1/federation/conformance` → no `edition` member, or `"edition": 2` | CIRISServer | **live**, asked by the app's own probe | **live** (`src/conformance.rs:503`, `:674`) |
| my households | `GET /v1/families?after=` → `{families, resume}` | CIRISServer | **live** (`:990-1034`); owner session, a delegate may read (`:995`); the fold, accord family left out; paged 100 (max 500) by id, `resume` = next `after`. The client follows `resume` (max 20 pages) | 0.6: pending (CIRISServer#908): 501 `families.not_in_0_6`; not asked |
| one household's view | `{family_id, name, consensus_protocol, founded_at, members[{key_id, role, joined_at}], my_role, envelope{subject, attester, cohort_scope, dimension, persist_row_hash}}` | CIRISServer | **live** (`view`, `:549-579`); `attester` is null for a row with no signed read (`authority_of`, `:538-547`) | 0.6: pending (CIRISServer#908) |
| read one | `GET /v1/families/{id}` | CIRISServer | **live** (`:1038-1051`); a non-member gets `family.not_found` 404, identical to an unknown id (`load`, `:516-534`). The hub reads the list and does not call this | 0.6: pending (CIRISServer#908): 501 `families.not_in_0_6`; not asked |
| form | `POST /v1/families {name, consensus_protocol?, members?}` → 201 + view | CIRISServer | **live** (`:879-977`); `majority` / `unanimous` stored as `quorum:M/N` over the founding roster (`normalize_protocol`, `:438-462`); a `members` naming anyone but the founder is refused 409 `membership.founding_member_unsigned` (`:896-916`) | 0.6: pending (CIRISServer#908): 501 `families.not_in_0_6`; not sent |
| dissolve | `DELETE /v1/families/{id}` → `{family_id, dissolved}` | CIRISServer | **live** (`:1584-1680`); a founder under `founder_only`; a household that counts signatures is refused `family.quorum_pending` and dissolves through the envelope | 0.6: pending (CIRISServer#908): not mounted; not sent |
| leave | `POST /v1/families/{id}/leave` → `{family_id, left}` | CIRISServer | **live** (`:1380-1513`); any rule; the last founder of a household with others is refused `family.last_founder` | 0.6: pending (CIRISServer#908): not mounted; not sent |
| propose | `POST /v1/families/{id}/changes/envelope {action, key_id?, role?}` → `{change_envelope, signing_bytes_base64, required_signatures, signers}` | CIRISServer | **live** (`:1761-1926`); a household that counts signatures only (`founder_only` refused `family.bad_consensus_protocol`). The hub proposes a dissolve; the roster proposes add, remove and role (CSD-101) | 0.6: pending (CIRISServer#908): not mounted; not sent |
| sign | `POST /v1/families/{id}/changes/cosign {change_envelope, signatures}` → `{signature, signatures, required_signatures, quorum_met}` | CIRISServer | **live** (`:1978-2057`); this node's owner signs the envelope and the rows it writes with their own pen; each signature carries `row_signatures` since 0.5.218 (`src/roster_rows.rs` `ChangeSignature`, flattened), which the client drops (gap `row-signatures-dropped`) | 0.6: pending (CIRISServer#908): not mounted; not sent |
| apply | `POST /v1/families/{id}/changes/assemble {change_envelope, signatures}` | CIRISServer | **live** (`:2084-2302`); the node verifies the quorum, the client only counts; a joiner who has not accepted is refused at an add (`membership.awaiting_acceptance`) | 0.6: pending (CIRISServer#908): not mounted; not sent |
| does this node carry invitations | `GET /v1/self/invites` | CIRISServer | **live at 0.5.218** (CSD-106); a bare 404 is an older node | **live** (CSD-106 R1); the hub is not drawn there |
| who to name | `GET /v1/contacts` | CIRISServer | **live** (`src/contacts_chat.rs`); the founding-member chips and the names on the founders row and the signer chips. Read through `listContacts(nodeBaseUrl)` (`ClientHouseholds.contacts`) | **live** (`src/contacts_chat.rs:762`); not asked by this view model there |
| who "you" are | `GET /v1/setup/owned-nodes` → `owner` | CIRISServer | **live**, on the device itself only; so the ceremony can say whether you have signed and the founders row can say "You" | **live**, loopback (`src/auth/bootstrap.rs:1867`); not asked by this view model there |
| add / remove / role / invite / withdraw | `POST /v1/families/{id}/members`, `DELETE …/members/{key_id}`, `POST …/members/{key_id}/role`, `POST …/invites`, `DELETE …/invites/{proposal_id}` | CIRISServer | **live, not called by this card**: the roster's acts (CSD-101, CSD-106). The hub's confirm is `confirmHouseholdAct()`, which sends only leave and dissolve (§3.1) | 0.6: pending (CIRISServer#908): `POST …/invites` 501, the rest not mounted |
| refusals | `{error, reason_id, detail}`; the `family.*` ids (`:146-290`) | CIRISServer | **live**; every id has an `en.json` key under `family.*`, rendered by id (`householdRefusalText`) | `families.not_in_0_6` has an `en.json` key (`households.pending_on_this_node` is the hub's sentence) |
| a store for pending changes | none: the envelope is carried by hand | CIRISServer | **not a route.** Stated in §2.2 and on the card, not faked. Ask not yet filed | none |
| rename | none | CIRISServer | **not a route** (the router, `:2309-2326`, has none). A household keeps the name it was formed with; the card says so and offers no rename. Ask not yet filed | none |

**The route check at v0.7.5** (`docs/handoff/server-routes-v0.7.5-2026-12-21.txt`)
lists `DELETE /v1/families/{}`, `POST …/leave`, `POST …/changes/envelope`,
`POST …/changes/assemble`, `POST …/members`, `POST …/members/{}/role`,
`DELETE …/members/{}` and `DELETE …/invites/{}` as called and not served on
edition 2, "ungated" or "unclassified". They are gated, in the view model
(`served()`, which the route map does not see), and they are 0.6: pending
(CIRISServer#908), not defects of the call. The first four are this card's; the
rest are CSD-101's and CSD-106's. Recording them is the lead's (the route
baseline), not this card's.

### 3.1 One door per act, one view model for two screens

Each act has exactly one control, on exactly one screen:

| act | the one control | screen | sent by |
|---|---|---|---|
| form, leave, dissolve, sign, apply | `btn_household_create_submit`, `btn_household_leave`, `btn_household_dissolve`, `btn_household_change_sign`, `btn_household_change_apply` | the hub (this card) | `create`, `confirmHouseholdAct()`, `sign()`, `apply()` |
| add, remove, make founder / member, invite, withdraw | `btn_household_member_pick_*`, `btn_household_member_remove_*`, `btn_household_member_role_*`, `btn_invitation_withdraw_*` | the roster (CSD-101, CSD-106) | `HouseholdsViewModel.confirmMemberAct()` |

The two screens share one `HouseholdsViewModel`, so the household picked in one
is the one shown in the other, and the change being carried is one store for
both. **The dispatcher is split by the kind of act**
(`HouseholdAct.OfHousehold`, leave and dissolve, and `HouseholdAct.OfMember`,
add, remove, role, invite, withdraw): each screen's confirm sends only its own
kind and leaves the other waiting, unsent
(`HouseholdsViewModelTest.theRostersConfirmNeverSendsAHouseholdAct`,
`theHubsConfirmNeverSendsAMemberAct`), so the route gate sees each household
write only on the screen that makes it.

**The one route that IS two doors, by design**:
`POST /v1/families/{id}/changes/envelope`. A quorum dissolve is proposed from
the hub and a quorum add / remove / role from the roster, each from the one
control that act has; the proposal is one route with an `action` field. It
is in `packaging/csd_routes_baseline.json` as that decision.

### 3.2 Stated limits (on the card, `household_limits`, and here)

These are the network's, not the card's, and the card says them rather than
promising otherwise:

1. **The name is fixed at forming.** No rename route (§3).

Persist v49 (CIRISPersist#910), which 0.5.218 builds on, makes an addition and
a role change their own signed rows that replicate, and lets someone removed be
added back (v0.5.255 `src/family_api.rs:84-88`). A 0.5.217 node (persist v48)
has two more limits — a roster change after forming reaches only that node, and
re-adding is refused `family.readd_unsupported` — and the card's
`household_limits` sentence says so. The card draws that sentence only where it
holds; the code draws it on every node (gap `hub-limits-said-on-every-node`).
*Adding* anyone at all waits on the invitation (§3.3).

### 3.3 Nobody joins without their own consent

**Adding someone to a household or a community requires their consent,
including founding members named when it is formed** (CIRISConstitution#133,
the normative text). Persist enforces it (CIRISPersist#955, v52): one inviter
proposes, the invitee accepts or declines, the quorum stays on the admitting
record, and an invitation expires in 30 days or less. Reverse quorum is not a
membership rule; it stays CSD-070's commons brake.

**CIRISServer 0.5.218** carries it (persist v52, edge v38). On this card
(CSD-106):

* **the invitee's inbox** is drawn first on this hub: household invitations
  addressed to the owner (`GET /v1/self/invites`), each with Accept behind a
  three-fact confirm and Decline in one step (CSD-106). On a node without the
  route it says "This device can't carry invitations yet", never "you have none".
* **form** with founding members: a create whose `members` names anyone but the
  founder is refused `membership.founding_member_unsigned`. On a node that
  carries invitations the form card offers no member chips and says to invite
  once the household exists (`household_create_found_alone`).
* **a quorum add** (propose / sign / apply, §2.2) is how a household that counts
  signatures seats someone who has ACCEPTED an invitation: persist admits the
  widening only on that acceptance (`membership.awaiting_acceptance`
  otherwise). It is proposed from the roster's accepted row (CSD-101 §3.3).

Unaffected: leave, dissolve, remove, role changes, and re-adding someone already
active (still `family.already_member`).

## 4. Flow (how)

`testing/flows/drafts/csd-100-household.yaml` (a draft: it does not run, and
the grid's Family › Rules it enters by is gone, CIRISClient#547). It names the
Kotlin's tags, which this card's CSD/5 section does not rename (each old tag is
under `was:`), so it drives the same controls it did. Three things it expects
change when the gaps of §2.4 close: `household_limits` with "can't be added back"
after forming holds only on a node that adds directly (gap
`hub-limits-said-on-every-node`), Form it will open a sheet before the household
exists (gap `create-unconfirmed`), and Leave will take one step (gap
`leave-confirmed`). Its dissolve step (three facts, then the household gone)
matches this card.

Sign in on an edition-one node ≥ 0.5.216 as its owner and open the hub. On a
node where the owner is in no household:

```yaml
expect:
  state: empty
  visible: [layer_hub_family, households_empty, card_household_create, input_household_name, btn_household_create_submit]
```

Form one (`input_household_name` → "Flow household", `btn_household_create_submit`):

```yaml
expect:
  state: populated
  visible: [households_switcher, household_record, card_household, household_protocol, household_founders, household_my_role, btn_household_leave, btn_household_dissolve]
  text: {household_protocol: "founder decides", household_my_role: "Founder"}
```

Open the receipt on the household row (the `btn_receipt_*` hamburger) — five
facts, the rule row `NotSent`. Dissolve → `sheet_confirm_household` with three
facts → confirm → the household is gone from the switcher.

## 5. QA plan

Spec complete and flow written (`testing/flows/drafts/csd-100-household.yaml`, floor `unreleased`); it becomes `testable` when the floor is no longer `unreleased`, a press of the shell reaches the hub (gap `hub-not-reached`), and the flow runs on the matrix (#97). **The floor stays `unreleased`:** the flow names the ConfirmSheet's `sheet_confirm_household`, `confirm_household_fact_1..3`, `btn_confirm_household_confirm` / `_cancel` (built from `tagPrefix`), which the flow tag check (`testing/test_flows.py::_client_tag_strings`: whole literals and `$`-headed prefixes only) cannot see; a promoted flow naming them goes red at the keyboard. The fix is in that check, not the flow. **A 0.6 node serves no household** (§3), so the flow needs an edition-one node; on a 0.6 node the hub draws `households_not_on_this_node` and nothing else.

**The CSD/5 model (§2.3).** `check_csd5.py` walks it; TLC on
`formal/csd5/CSD100.tla` must reach the same count. **Read from source, not
observed on a node:** every `where:`, every row and every refusal named in §2.3
and §3, from CIRISServer v0.5.255 and v0.7.5. Nothing in §2.3 was observed on a
node in this revision.

**Platforms.** All five; the card calls only the node.

**Tested (desktopTest).** `HouseholdsSupportTest`: the node's view decodes;
protocols parse the way the node parses them; a household that counts
signatures is never offered a single call; a founder acts in one call and
nobody else acts at all; leaving is always direct; signer states; a change
survives the trip between members; the receipt says what the node sent and what
it did not. `HouseholdsViewModelTest`: every page is read; a node without the
routes is not an empty household; a refused read keeps its id; a quorum
removal is a proposal, sign and apply carry the signatures; a pasted change for
another household is refused. No test claims a case of this card yet
(`csd-case: CSD-100`).

**Untested, and must be established on a live node.** The ceremony across two
real nodes (it needs a household that counts signatures whose record is on
both); whether the assemble of a co-signed add, removal or role change is
refused when the carried signatures have no `row_signatures`, as the v0.5.255
source says it is (gap `row-signatures-dropped`); `family.author_signer_unavailable` on a node whose owner pen
cannot open; the pager past 100 households.

**Not tested here.** Clipboard contents (no `/clipboard` endpoint); the flow
asserts the button, not what was copied.

## 6. Open questions

1. **Which row a role change, a counted removal and a dissolve put down.** A
   disagreement between the server's writes and the pinned cells, recorded for
   the CIRISConstitution owner and not decided here. CIRISServer v0.5.255
   writes a role change as a widening row carrying the new role (persist #910;
   `:1556-1575`), and under a rule that counts signatures as a supersede of the
   record and then that widening, which every signer signs (`:2233-2250`,
   `:2270-2296`, `family_rows` `:745-756`); a counted removal as a supersede that
   shrinks the record and then the co-signed removal row (`:2256-2269`); a
   founder's dissolve as one removal per member and an empty record
   (`:1630-1667`); and a dissolve under a rule that counts signatures as a
   terminal amendment of the record, after which every write to the household
   is refused (`:1682-1728`, `:2134-2143`). This card files the role change and
   the counted dissolve as `group:roster` supersede, whose cell takes one step
   and says it has a way back; the counted removal and the founder's dissolve as
   `membership:{stage}` at stage `removal`, confirmed (the pinned cell's
   `removal[last:seat]` withdraws the roster, which reads a founder's dissolve
   as removals). Filed by the widening it signs, a role change would be
   confirmed; filed by the record, a counted removal would not. CC 4.4.3.12
   calls a dissolution "the `withdraws` of its record" (said of communities and
   affiliations), and the pinned `group:roster` withdraw is also one step.
   Whether a household's dissolve is a removal, a supersede or a withdraw,
   which of the two rows a role change and a counted removal are judged by,
   and whether a terminal record has a way back, decide whether signing each is
   confirmed. Decides: CIRISConstitution (the family and the cell), then the
   client lead for where the sheet goes. Until then the blocks keep the cells as
   pinned and mark these rows provisional.
2. **Whether households come to 0.6.** CIRISServer#908 (open): persist 62 has no
   family scope. Decides: the owner's scope call for the 0.6 cut, served by
   CIRISServer. Until then the door is the edition and nothing is asked.
