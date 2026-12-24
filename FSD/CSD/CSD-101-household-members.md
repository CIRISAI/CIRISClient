# CSD-101 — Household members (the roster, on Family › People)

**CSD**: CSD-101 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.2) · **Origin**: the plan's B5 Family; CIRISServer 0.5.216 (`/v1/families/{id}/members`)
**Pairs with**: CSD-100 (the household itself, in the Family hub on Family › Rules) · CSD-005 (People: where a person becomes a contact first)
**Under the destinations shell**: a group's members and invitations are on the one page every kind of group uses, CSD-103 (the client lead's decision of 2026-12-14, CSD-149 §6.3, 5; CIRISClient#383), which takes one group and draws that group (the client lead, 2026-12-18, CSD-149 §6.3, 11). This card cites it and owns no member list of its own there; the page is reached from the group's row on People (CSD-005 §2, CSD-149 §2.11) and from a chat's details (CSD-103 §1).
**Flow**: `testing/flows/drafts/csd-101-household-members.yaml` (floor `>=0.5.225`), a draft since 0.6.16: its door, Family › People, went with the old grid (CIRISClient#547), and no household is reachable in the shell (CSD-103 gap `households-on-this-page`)

```yaml csd:stage
stage: testable
owner: CIRISClient
```

## 1. Mission (why)

**Standing in Family › People, a person can see who is in the household they
are looking at, with each member's role, and — when the household's rule lets
them — add someone from their contacts, remove a member, or make a member a
founder. When the rule does not let them, the card says who can.**

The roster is CC 3.3.4's `members: [{key_id, joined_at, role}]` as the node's
fold reads it (record minus revocations, `active_members`), so it is who is in
the household now. Serves **Contextual Integrity**: CC 4.4.3.4.1 wraps every
extant `cohort_scope: family` DEK to a new member on admission ("I added Carol
to the household"), so adding someone lets them read what the household
already shared. The confirm says exactly that.

## 2. Surface (what)

```yaml csd:surface
surface: household-members
screen: HouseholdMembers
```

No press of the shell reaches this roster or the hub (CIRISClient#547: the
grid of circles and tabs that reached it, from Family › People beside
Contacts, was deleted). It is not agent-only: the node serves it, an
edition-one node from 0.5.216 on. The shell reaches neither: `GET /v1/communities` lists no household and a 0.6 node
founds none (CSD-149 §2.11; CSD-103 gap `households-on-this-page`).

**Why a card of its own in People, and not a filter on Contacts.** A contact
is a `consent:replication:v1` grant (CSD-005); a member is a row on a family's
roster. They are different records with different receipts, and one person can
be either without the other. Contacts does no scope filtering today and a
filtered contact list would claim a membership the grant does not carry. The
two meet in one place: **a member is added from your contacts**, because the
node admits only a registered identity (`family.unknown_member_key`) and People
is where you come to know someone.

The switcher at the top is the same one as CSD-100's, driven by the same view
model, so the household chosen in Rules is the one shown here.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:family_members
    use: display-only
    type: "list[string]"
    example: ["wa-ada-88b1", "wa-bo-4a19"]
    renders: "one row per active member: the contact's name if they are one, 'You' for the owner, else a short key; the mono key under it; 'joined 2026-09-20'"
    tag: household_members_list
  - ceg: x_private:member_role
    use: display-only
    type: "enum[founder,member]"
    example: "founder"
    renders: "a chip on the row: Founder (brand) or Member (mute); any other role the node sends is shown as sent. 'You' as a second chip on the owner's own row"
    tag: "household_member_{keyId}"
  - ceg: x_private:member_add
    use: emit
    type: string
    example: "wa-cy-19c2"
    renders: "Add someone → a card listing contacts who are not already members; picking one opens the three-fact confirm, or, under a rule that counts signatures, sends the proposal at the press (section 2.2). No contacts: 'There's nobody to add. Add them in People first, then come back.'"
    tag: btn_household_member_add_open
  - ceg: x_private:member_remove
    use: emit
    type: string
    example: "wa-bo-4a19"
    renders: "Remove, on each row but your own; the confirm says they get nothing new and keep what they have, and, on a node that adds directly, that they can't be added back. Under a rule that counts signatures it is a proposal the others sign"
    tag: "btn_household_member_remove_{keyId}"
  - ceg: x_private:member_role_change
    use: emit
    type: "enum[founder,member]"
    example: "founder"
    renders: "Make founder / Make member, on each row but your own; one press, the change or, under a rule that counts signatures, its proposal (section 2.2)"
    tag: "btn_household_member_role_{keyId}"
  - ceg: x_private:membership_invitation
    use: emit
    type: string
    example: "wa-cy-19c2"
    renders: "on a node that carries invitations (≥ 0.5.218, detected by GET /v1/families/{id}/invites answering) Add someone is 'Invite someone': picking a contact opens the three-fact confirm 'Invite Cy?' and sends POST /v1/families/{id}/invites; the roster then shows them under the members as 'Invited: waiting for them to accept · expires {date}' until they accept or decline (CSD-106). On an older node (a bare 404 on that route) the button stays Add someone and the direct add below stands"
    tag: btn_household_member_add_open
```

**No hamburger on a member row.** The node sends one envelope per household,
not per member, and a membership is a fold over rows (the record, its growths
and the revocations) rather than one signed claim. The household's receipt is
on the household row in CSD-100. A member row is a reading of that record, and
drawing a receipt on it would name an attester the node never sent.

**Your own row offers nothing.** Removing yourself is leaving (0.5.217,
`family_api.rs:977-981`), which is the household's act and lives in CSD-100.
When the node would not say which key is the owner's (`GET /v1/setup/owned-nodes`
refused, unanswered, or naming no owner), no row can be told apart from yours,
so no remove or role control is offered at all, and the roster says why (the
StateBlock `own`, §2.2). The code says nothing (gap `own-key-unread-silent`).

```yaml csd:states
populated: {tag: household_members_list, renders: "the switcher, the governance sentence when you cannot change the roster, one row per member, the invitations under them (CSD-106), Invite someone or Add someone when you can, and, on a node that adds directly, the limits sentence"}
empty:     {tag: household_members_no_household, renders: "You're not in a household yet. Form one in Family › Rules. With btn_household_members_go_rules. A household always has at least its founder, so an empty roster is not a state: the empty state is having no household"}
loading:   {tag: household_members_loading, renders: "a progress affordance and no sentence"}
error:     {tag: household_members_error, renders: "the failed read (Couldn't read this), or the node's refusal by its id (This device wouldn't list your households.); a node that serves no households draws household_members_not_on_this_node instead: every 0.6 node, where this app asks nothing and says Households aren't available on this device yet. (en households.pending_on_this_node), and a 0.5 node older than 0.5.216 (households.not_on_this_node)"}
```

### 2.1 Who may change the roster

The same rule as CSD-100 §2.1 (`routeOf`): a founder of a `founder_only`
household acts in one call; in a household whose rule counts signatures
(`quorum:M/N`, a strict majority this app reads from `consensus_protocol`) an
invitation is one inviter's, and every other add, remove and role change
becomes a proposal the others sign (CSD-100 §2.2). Proposing signs nothing:
it is one press, and the proposer's own signature is put on at the hub (§2.2,
open question 1). The code opens the three-fact sheet first, whose who-signs
fact reads "You propose it. It happens once {m} of {n} members have signed.",
with both numbers read from the node's rule (gap `propose-confirmed`). Anyone
else sees "Only a founder can change who is in this household. You can still
leave it." (`household_governance_note`) and no controls.

### 2.2 The screen as a function of its inputs (CSD/5)

What the roster draws is decided by five reads (the node's edition, the
households, the contacts, the owner key and the invitations of the household
shown), two values of the screen's own (the add card is open; what the last
write came to) and seven writes. Two ends are meant, the door: a node of
another edition serves this app no household, and a 0.5 node older than
0.5.216 has none of the routes. Each draws one sentence and offers nothing,
and the person leaves by the shell.

Everything below is read from source: the client's Kotlin at this checkout
and CIRISServer v0.7.5. The screen asks for households only on an edition-one
node (0.5.x), whose source is not in this checkout, so what those routes answer
is as the client reads them and as section 3 was written, from 0.5.217 and
0.5.218, by an earlier revision of this card. Nothing here was observed on a
node in this review.

This card is the first to name `HouseholdsScreen.kt`. The tags the households
hub draws there (CSD-100's: the list, the create card, the household card and
its signed changes) carry no `household_members` and no card's model accounts
for them yet, so they are in the gate's record of unclaimed tags
(`unclaimed_tags` in `packaging/csd5/baseline.json`; `python3
packaging/check_csd5.py --unclaimed CSD-101` lists them) until CSD-100's model
claims them.

```yaml csd:inputs
# The two ends the card means (CSD/5 L14): a node of another edition, which serves this app no household, and a 0.5
# node too old to have the routes. Neither has anything to press; the person leaves by the shell.
terminal: "(edition = ok and edition.kind != one) or (families = ok and families.kind = not_served)"
terminal_why: "CSD-101 section 2.2, the door: a node that serves no household draws one sentence saying so and offers nothing; the roster exists only where the node serves it"
local:
  # `var adding by remember { mutableStateOf(false) }` (HouseholdMembersScreen): the add card is open. It is not keyed
  # on the household, so it stays open when the switcher moves.
  adding: {type: bool}
  # HouseholdsViewModel.notice and .refusal: what the last write came to. runFor clears both and sets at most one.
  # refused is the node's answer to the write: a non-2xx with its reason id, or one below 500 with none, which is
  # drawn by its status. failed is no answer: nothing came back, or a 5xx with no id (NodeRefusal.isNoAnswer), and the
  # households and the invitations are read again, since the write may have been made.
  result: {type: enum, values: [none, invited, added, removed, role_changed, proposed, refused, failed], keyed_on: reason_id}
reads:
  # GET /v1/federation/conformance, asked by the app's own probe (CIRISApp.kt, NodeReprobe.untilAnswered, again until
  # the node answers) and read here through HouseholdsViewModel.edition(): this screen sends no request of its own.
  #   one:   the answer has no `edition` member (a 0.5.x node, NodeEdition.EDITION_1).
  #   two:   `"edition": 2` (a 0.6 node, EDITION_2; CIRISServer v0.7.5 writes it, src/conformance.rs:503, :674).
  #   other: an `edition` member that is not the number 2 (NodeEdition.UNKNOWN, from a node that answered).
  # A non-2xx, or a body that cannot be read, is a failed read (NodeCapabilities.UNREACHABLE).
  edition:
    via: {verb: GET, path: /v1/federation/conformance}
    of: []
    carries:
      kind: {type: enum, values: [one, two, other]}
  # GET /v1/families?after= at the node URL, every page (HouseholdsViewModel.reload), asked only of an edition-one
  # node. listed: 200. refused: a non-2xx the node answered, drawn by its reason id (with none, by its status); a 5xx
  # with no id is no answer, failed (gap `read-no-answer-as-refusal`). not_served: an id-less 404, a 0.5 node older than 0.5.216
  # that has no households routes; an edition-one node serves the route from 0.5.216 on. The client also reads the
  # named 501 `families.not_in_0_6` as not_served; only a 0.6 node sends it, and a 0.6 node is never asked.
  # The other values are of the household shown (the selected one, else the first):
  #   may: what its rule lets this person do to the roster (governanceOf, routeOf). direct: a founder of a household
  #        whose founders decide. propose: a household that counts signatures, where a change is proposed and the
  #        others sign. none: not a founder where founders decide, or a rule this app cannot read.
  #   rule_read: the rule is one this app reads (`founder_only`, or the count the node writes in `consensus_protocol`).
  families:
    via: {verb: GET, path: /v1/families}
    of: []
    carries:
      kind: {type: enum, values: [listed, refused, not_served], keyed_on: reason_id, served_by: node@1}
      # The list holds a household.
      any: {type: bool, facet: data}
      may: {type: enum, values: [direct, propose, none]}
      rule_read: {type: bool, facet: data}
    where:
      - "families.kind = listed or not families.any"
      - "families.any or (families.may = none and families.rule_read)"
      - "families.rule_read or families.may = none"
  # GET /v1/contacts at the node URL, asked by reload after the households whatever they answered: who can be picked,
  # and the names on the rows. refused: a non-2xx, the node's answer (the code folds it into a failed read, gap
  # `contacts-refusal-drawn-as-failure`). other: a contact who is not a member of the household shown and has no open
  # invitation into it. Only an edition-one node is asked; v0.7.5 serves the same route behind the owner gate
  # (src/contacts_chat.rs:762, 403 contacts.delegation_denied at :770), which this screen never reaches.
  contacts:
    via: {verb: GET, path: /v1/contacts}
    of: []
    carries:
      kind: {type: enum, values: [listed, refused], keyed_on: reason_id}
      other: {type: bool, facet: data}
    where:
      - "contacts.kind = listed or not contacts.other"
  # GET /v1/setup/owned-nodes at the node URL (HouseholdsApi.myKeyId): the owner's key, so a row can be told to be the
  # person's own. named: 200 with `owner` a key. unnamed: 200 with `owner: null`, a node nobody has claimed. refused: a
  # non-2xx. own: the member row followed is the owner's. Asked again only while no key is held. The code takes every
  # answer but a key as null and says nothing (gap `own-key-unread-silent`). Only an edition-one node is asked;
  # v0.7.5 serves the route on the device itself only (src/auth/bootstrap.rs:1693 `owner`, null when unclaimed;
  # require_loopback, src/auth/loopback.rs:44, 403 auth.loopback_only), which this screen never reaches.
  me:
    via: {verb: GET, path: /v1/setup/owned-nodes}
    of: []
    carries:
      kind: {type: enum, values: [named, unnamed, refused], keyed_on: reason_id}
      own: {type: bool, facet: data}
    where:
      - "me.kind = named or not me.own"
  # GET /v1/families/{family_id}/invites for the household shown (reloadInvites): the door. absent: an id-less 404, an
  # edition-one node older than 0.5.218, which adds directly; an edition-one node serves the route from 0.5.218 on.
  # Any other answer, a refusal with its id among them, is a node that carries invitations. The rows this read draws
  # (who was invited, Withdraw, Propose adding) are CSD-106's.
  invites:
    via: {verb: GET, path: "/v1/families/{family_id}/invites"}
    of: []
    carries:
      absent: {type: bool, absent_route: true, served_by: node@1}
writes:
  # POST /v1/families/{family_id}/invites {key_id}: one inviter proposes; the person joins only by accepting.
  # membership:{stage} attest at stage proposal (CC 3.1.3.2); the pinned cell is confirm true there.
  invite: {via: {verb: POST, path: "/v1/families/{family_id}/invites"}, sends: [], row: {family: "membership:{stage}", verb: attest, scope: family}, entered_at: family, stage: proposal, confirm: true, observed_by: invites}
  # POST /v1/families/{family_id}/members {key_id}: the direct add of a node with no invitations route (0.5.216 and
  # 0.5.217). The roster grows: stage widening, confirm true. Two answers (HouseholdsViewModel.add): the add, and 202
  # `{state: "invited"}`, 0.5.218's alias for the invitation, said as an invitation and never as Added.
  add: {via: {verb: POST, path: "/v1/families/{family_id}/members"}, sends: [], row: {family: "membership:{stage}", verb: attest, scope: family}, entered_at: family, stage: widening, confirm: true, answers: [added, invited], observed_by: families}
  # DELETE /v1/families/{family_id}/members/{key_id}: a signed revocation of the membership. Stage removal, confirm true.
  remove: {via: {verb: DELETE, path: "/v1/families/{family_id}/members/{key_id}"}, sends: [], row: {family: "membership:{stage}", verb: attest, scope: family}, entered_at: family, stage: removal, confirm: true, observed_by: families}
  # POST /v1/families/{family_id}/members/{key_id}/role {role}: at 0.5.216 and 0.5.217 a new version of the
  # household's record with the member's role changed (`supersede_family`, v0.5.216 family_api.rs:1125-1145). From
  # 0.5.218 on (persist v49, #910) it is a widening row carrying the new role, signed by the founder and put through
  # `add_member` (v0.5.255 family_api.rs:1556-1575); the record is not rewritten. The row below is the 0.5.216 one,
  # group:roster supersede (the pinned cell is confirm false, another supersede undoes it, so one step); whether the
  # widening the node writes now is that row or `membership:{stage}` at stage widening (confirmed) is not settled
  # here (open question 5). The code asks a confirm first (gap `role-change-confirmed`).
  role: {via: {verb: POST, path: "/v1/families/{family_id}/members/{key_id}/role"}, sends: [], row: {family: "group:roster", verb: supersede, scope: family}, entered_at: family, confirm: false, observed_by: families}
  # POST /v1/families/{family_id}/changes/envelope {action: add|remove|role, key_id, role?} in a household that counts
  # signatures. The answer is an envelope with its signing bytes, the signatures it needs and who may sign (section 3).
  # The node keeps nothing (models/federation/Family.kt:72-76): this app holds the envelope with no signature
  # (HouseholdsViewModel.propose), and the proposer signs, carries and applies it on the hub (CSD-100). So the step
  # signs no row and has a way back (the hub lets the change go), and it is one press (CSD5.md L6). The code puts the
  # three-fact sheet in front of all three (gap `propose-confirmed`; open question 1).
  propose_add:    {via: {verb: POST, path: "/v1/families/{family_id}/changes/envelope"}, sends: [], row: null, confirm: false}
  propose_remove: {via: {verb: POST, path: "/v1/families/{family_id}/changes/envelope"}, sends: [], row: null, confirm: false}
  propose_role:   {via: {verb: POST, path: "/v1/families/{family_id}/changes/envelope"}, sends: [], row: null, confirm: false}
defs:
  edition_one: "edition = ok and edition.kind = one"
  listed:      "edition_one and families = ok and families.kind = listed"
  shown:       "listed and families.any"
  can_change:  "shown and families.may != none"
  direct:      "shown and families.may = direct"
  counted:     "shown and families.may = propose"
  legacy:      "invites = ok and invites.absent"
  me_named:    "me = ok and me.kind = named"
  other_row:   "me_named and not me.own"
  picking:     "can_change and adding"
  offer:       "picking and contacts = ok and contacts.kind = listed and contacts.other"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HouseholdsScreen.kt
instances:
  # The door: which edition the node is. Only an edition-one node is asked for households. On edition two the code
  # says "Households aren't available on this device yet." It draws the probe's first wait as the failed read (gap
  # `edition-pending-drawn-as-error`) and an edition it does not know as loading (gap `edition-unknown-drawn-as-loading`).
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
    was: {error: household_members_error, not_on_this_node: household_members_not_on_this_node}
  # The households read. `empty` is having no household (a household always has its founder, so an empty roster is
  # not a state); `populated` is the roster of the household shown. The code keeps the old roster drawn under a re-read
  # (gap `reread-keeps-roster`), draws a 5xx with no id as the refusal (gap `read-no-answer-as-refusal`) and offers no
  # Try again (gap `read-failure-no-retry`).
  - id: roster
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
    was: {loading: household_members_loading, error: household_members_error, refused: household_members_error, not_on_this_node: household_members_not_on_this_node, empty: household_members_no_household, populated: household_members_list}
  # The switcher's row (one chip per household, and Refresh); the chips are acts below.
  - {id: switcher, primitive: CardShell, of: families, present: shown, was: households_switcher}
  # What the last write came to. One line at a time; the code draws them only while the roster is drawn, and does not
  # clear what the hub's last act left (gap `messages-carried-from-the-hub`).
  - {id: refusal, primitive: FieldRow, present: "shown and result = refused", was: household_refusal}
  - {id: no_answer, primitive: FieldRow, present: "shown and result = failed", was: household_refusal}
  - {id: notice, primitive: FieldRow, present: "shown and result in [invited, added, removed, role_changed, proposed]", was: household_notice}
  # Why nothing can be changed: "Only a founder can change who is in this household. You can still leave it.", or
  # the rule as the node wrote it and "This device can't make changes under that rule. You can still leave."
  - {id: rule_note, primitive: FieldRow, of: families, present: "shown and families.may = none and families.rule_read", was: household_governance_note}
  - {id: rule_unread, primitive: FieldRow, of: families, present: "shown and not families.rule_read", was: household_governance_note}
  # One row per member: the name (a contact's alias, "You", else a short key), the key, when they joined, the role.
  - {id: member, primitive: ItemRow, of: families, per: member, present: shown, was: "household_member_$keyId"}
  # Which member is the person: the owner key read. Until it names a key no row can be told from the person's own,
  # so no row offers a control, and this block says why (loading, the failed read, the refusal by its id, or a node
  # that names no owner). Not drawn by the code (gap `own-key-unread-silent`); its sentences are not in the bundle.
  - id: own
    primitive: StateBlock
    of: me
    present: can_change
    states:
      loading:   "me = pending"
      error:     "me = failed"
      refused:   "me = ok and me.kind = refused"
      empty:     "me = ok and me.kind = unnamed"
      populated: me_named
  # The add card and who can be picked. The code draws the contacts' first wait as nobody to add (gap
  # `contacts-pending-drawn-as-empty`) and their refusal as the failed read (gap `contacts-refusal-drawn-as-failure`).
  - {id: add_card, primitive: CardShell, present: picking, was: card_household_member_add}
  - id: candidates
    primitive: StateBlock
    of: contacts
    present: picking
    states:
      loading:   "contacts = pending"
      error:     "contacts = failed"
      refused:   "contacts = ok and contacts.kind = refused"
      empty:     "contacts = ok and contacts.kind = listed and not contacts.other"
      populated: "contacts = ok and contacts.kind = listed and contacts.other"
    was: {error: household_member_add_no_contacts, empty: household_member_add_no_contacts}
  # The limits of a node that adds directly (section 3.2): a new member or role reaches only this device, and someone
  # removed can't be added back. The code says them on every node (gap `limits-said-on-every-node`).
  - {id: limits, primitive: FieldRow, present: "shown and legacy", was: household_limits}
  # The three facts (household, what changes, who signs). One composable in the code (HouseholdConfirm), opened for
  # whichever act waits; this card opens it for the three writes that change who is in the household.
  - id: invite
    primitive: ConfirmSheet
    while: can_change
    shows: []
    confirm:
      - issue: invite
        on_ok:      [{set: {result: invited}}, {ask: families}, {ask: contacts}, {ask: invites}]
        on_refused: [{set: {result: refused}}]
        on_fail:    [{set: {result: failed}}, {ask: families}, {ask: contacts}, {ask: invites}]
    was: {root: sheet_confirm_household, fact_1: confirm_household_fact_1, fact_2: confirm_household_fact_2, fact_3: confirm_household_fact_3, note: confirm_household_note, confirm: btn_confirm_household_confirm, cancel: btn_confirm_household_cancel}
  - id: add
    primitive: ConfirmSheet
    while: can_change
    shows: []
    confirm:
      - issue: add
        on_ok:
          added:   [{set: {result: added}}, {ask: families}, {ask: contacts}, {ask: invites}]
          invited: [{set: {result: invited}}, {ask: families}, {ask: contacts}, {ask: invites}]
        on_refused: [{set: {result: refused}}]
        on_fail:    [{set: {result: failed}}, {ask: families}, {ask: contacts}, {ask: invites}]
    was: {root: sheet_confirm_household, fact_1: confirm_household_fact_1, fact_2: confirm_household_fact_2, fact_3: confirm_household_fact_3, note: confirm_household_note, confirm: btn_confirm_household_confirm, cancel: btn_confirm_household_cancel}
  - id: remove
    primitive: ConfirmSheet
    while: can_change
    shows: []
    confirm:
      - issue: remove
        on_ok:      [{set: {result: removed}}, {ask: families}, {ask: contacts}, {ask: invites}]
        on_refused: [{set: {result: refused}}]
        on_fail:    [{set: {result: failed}}, {ask: families}, {ask: contacts}, {ask: invites}]
    was: {root: sheet_confirm_household, fact_1: confirm_household_fact_1, fact_2: confirm_household_fact_2, fact_3: confirm_household_fact_3, note: confirm_household_note, confirm: btn_confirm_household_confirm, cancel: btn_confirm_household_cancel}
```

```yaml csd:acts
acts:
  # Asked without a press. The edition is the app's own probe, repeated until the node answers. The households, the
  # contacts and the owner key are asked when the screen is composed (`LaunchedEffect`, HouseholdsViewModel.load), and
  # the invitations of the household shown once there is one, and again when the switcher moves.
  - {id: probe, present: "edition != ok", effect: [{ask: edition}]}
  - {id: load, present: "edition_one and families = idle", effect: [{ask: families}, {ask: contacts}, {ask: me}]}
  - {id: load_door, present: "shown and invites = idle", effect: [{ask: invites}]}
  # Try again on a read that failed or was refused. Not drawn by the code (gap `read-failure-no-retry`).
  - {id: retry, present: "edition_one and (families = failed or (families = ok and families.kind = refused))", effect: [{ask: families}]}
  # No household: the way to where one is formed (the hub, CSD-100).
  - {id: go_rules, present: "listed and not families.any", effect: [{leave: true}], was: btn_household_members_go_rules}
  # Refresh, in the switcher: everything this page reads is asked again. The owner key is asked again only while
  # none is held. The code leaves the invitations out (gap `refresh-leaves-invitations`).
  - {id: refresh, present: "shown and me_named", effect: [{ask: families}, {ask: contacts}, {ask: invites}], was: btn_households_refresh}
  - {id: refresh_all, present: "shown and not me_named", effect: [{ask: families}, {ask: contacts}, {ask: invites}, {ask: me}], was: btn_households_refresh}
  # A household's chip. The model follows one household (CSD5.md section 6, 3); what the press does to this screen's
  # own state is here: the last message goes, and the invitations are let go and asked again for the one now shown.
  - {id: household, per: household, present: shown, effect: [{set: {result: none}}, {drop: [invites]}], was: "chip_household_$familyId"}
  # Invite someone (a node with invitations) or Add someone (a node that adds directly).
  - {id: add_open, present: "can_change and not adding", effect: [{set: {adding: true, result: none}}], was: btn_household_member_add_open}
  - {id: add_cancel, present: picking, effect: [{set: {adding: false}}], was: btn_household_member_add_cancel}
  # A contact's chip in the add card: closes the card and opens the sheet for what this node and this rule allow, or,
  # under a rule that counts signatures on a node that adds directly, sends the proposal at the press.
  - {id: pick_invite, per: contact, present: "offer and not legacy", effect: [{set: {adding: false, result: none}}, {open: invite}], was: "btn_household_member_pick_$keyId"}
  - {id: pick_add, per: contact, present: "offer and legacy and direct", effect: [{set: {adding: false, result: none}}, {open: add}], was: "btn_household_member_pick_$keyId"}
  - id: pick_propose
    per: contact
    present: "offer and legacy and counted"
    effect:
      - {set: {adding: false, result: none}}
      - issue: propose_add
        on_ok:      [{set: {result: proposed}}]
        on_refused: [{set: {result: refused}}]
        on_fail:    [{set: {result: failed}}, {ask: families}, {ask: contacts}, {ask: invites}]
    was: "btn_household_member_pick_$keyId"
  # Make founder / Make member, on every row but the person's own. One step: the direct change (the pinned cell), or
  # its proposal, which signs nothing.
  - id: role
    per: member
    present: "direct and other_row"
    effect:
      - issue: role
        on_ok:      [{set: {result: role_changed}}, {ask: families}, {ask: contacts}, {ask: invites}]
        on_refused: [{set: {result: refused}}]
        on_fail:    [{set: {result: failed}}, {ask: families}, {ask: contacts}, {ask: invites}]
    was: "btn_household_member_role_$keyId"
  - id: role_propose
    per: member
    present: "counted and other_row"
    effect:
      - issue: propose_role
        on_ok:      [{set: {result: proposed}}]
        on_refused: [{set: {result: refused}}]
        on_fail:    [{set: {result: failed}}, {ask: families}, {ask: contacts}, {ask: invites}]
    was: "btn_household_member_role_$keyId"
  # Remove, on every row but the person's own: the sheet for the direct removal, or the proposal at the press.
  - {id: remove_open, per: member, present: "direct and other_row", effect: [{set: {result: none}}, {open: remove}], was: "btn_household_member_remove_$keyId"}
  - id: remove_propose
    per: member
    present: "counted and other_row"
    effect:
      - {set: {result: none}}
      - issue: propose_remove
        on_ok:      [{set: {result: proposed}}]
        on_refused: [{set: {result: refused}}]
        on_fail:    [{set: {result: failed}}, {ask: families}, {ask: contacts}, {ask: invites}]
    was: "btn_household_member_remove_$keyId"
```

**What the model does not follow** (CSD5.md section 6):

* A write in flight. While one is sent the code disables Add someone and
  ignores presses on the rows' chips (`busy`); the model takes each write as
  one step, so it draws no disabled control and no reason for one.
* What a write's answer says beyond done, refused or no answer. A confirmed
  invitation answered with an id-less 404 (a node that adds directly) is drawn
  as the client's own refusal, `mobile.invites_node_adds_directly`, and the
  roster then offers Add; a direct add refused `membership.consent_required`
  reads the invitations route again (section 3.3). In the model both are a
  refusal, and the door stays what the invitations read last said.
* The door across a household switch. The code keeps what the invitations
  route answered (`HouseholdsViewModel.inviteSupport`, a fact of the node and
  not of the household) when the switcher moves; the model reads the door from
  the invitations of the household shown, so between the press and the new
  answer the model offers Invite where the code still offers Add.
* The owner key after a write. The code asks it again on every re-read while
  it holds none; the model asks it again only from Refresh.
* More than one element of a collection, and more than one household. A chip
  of the switcher is followed only for what it does to this screen's own state.
* The invitations under the members (pending rows, Withdraw, Propose adding)
  are CSD-106's, drawn on this screen. Their outcomes are said in the same two
  lines (`household_notice`, `household_refusal`), which this model follows
  only for its own writes.

### 2.3 Where the code differs from this card

Each entry is checked against the tree by `packaging/check_csd_code_gaps.py`.

```yaml csd:code_gaps
- id: role-change-confirmed
  card: 'a role change in a household whose founders decide is group:roster supersede, which the pinned cell takes in one step (it widens nothing and another supersede undoes it): Make founder and Make member send it at the press (section 2.2, the act role)'
  code: 'Make founder and Make member open the three-fact sheet (HouseholdAct.Role through HouseholdsViewModel.request and HouseholdConfirm) and send the change only from its confirm, whatever the rule'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HouseholdsScreen.kt
  open_while: 'onRole = \{ role -> viewModel\.request\(HouseholdAct\.Role\('
- id: propose-confirmed
  card: 'under a rule that counts signatures, proposing an add, a removal or a role change (POST /v1/families/{family_id}/changes/envelope) signs no row: the node answers an envelope to sign and keeps nothing, and the proposer signs it on the hub (CSD-100). A rowless step with a way back is one press (CSD5.md L6; section 2.2, the writes propose_add, propose_remove and propose_role; open question 1)'
  code: 'every proposal from the roster opens the three-fact sheet first (who signs: households.signs_quorum) and is sent from its confirm (HouseholdsViewModel.confirmMemberAct, ActRoute.PROPOSE). The hub puts the proposer''s own signature on with one press (CeremonyBlock onSign, HouseholdsViewModel.sign), so today this sheet is the only confirm before that signature: the fix moves the confirm to the signature on the hub first, and only then takes it off the proposal'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/HouseholdsViewModel.kt
  open_while: 'ActRoute\.PROPOSE -> propose\(family, act, act\.keyId'
- id: own-key-unread-silent
  card: 'until the owner key is read no row can be told from the person''s own, so no row offers a control, and the roster says why: loading, the failed read, the refusal by its id, or a node that names no owner (section 2.2, the StateBlock own)'
  code: 'HouseholdsViewModel.reload takes every answer of GET /v1/setup/owned-nodes but a key (a refusal, no answer, owner null) as null and says nothing: the rows lose their controls with no sentence, and the bundle has no sentence for the four states'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/HouseholdsViewModel.kt
  open_while: '_myKeyId\.value = try \{ api\.myKeyId\(\) \} catch \(e: Exception\) \{ null \}'
- id: read-failure-no-retry
  card: 'a households read that failed or was refused offers Try again, which asks it again (section 2.2, the act retry)'
  code: 'HouseholdsFailure draws the StateBlock with no action: the failed read says "Try refreshing" (mobile.state_read_failed_body) and nothing on the screen refreshes, since the switcher and its Refresh are drawn only with a household'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HouseholdsScreen.kt
  open_while: 'StateBlock\(state, tag = tag\)\s*\n\}'
- id: refresh-leaves-invitations
  card: 'Refresh asks again for everything the roster reads: the households, the contacts, the invitations of the household shown, and the owner key while none is held (section 2.2, the acts refresh and refresh_all)'
  code: 'the roster''s Refresh is HouseholdsViewModel.load, which reads the households, the contacts and the owner key and not the invitations; they are read again only when the switcher moves or after a write'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HouseholdsScreen.kt
  open_while: 'onCreate = null,\s*\n\s*onRefresh = viewModel::load,'
- id: reread-keeps-roster
  card: 'asking again drops the last answer first (CSD5.md section 6): a re-read of the households, from Refresh or after a write, draws loading until the node answers'
  code: 'reload sets Loading only when no list is held, so the old roster, its controls included, stays drawn under a re-read'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/HouseholdsViewModel.kt
  open_while: 'if \(_load\.value !is HouseholdsLoad\.Loaded\) _load\.value = HouseholdsLoad\.Loading'
- id: read-no-answer-as-refusal
  card: 'a households read that got no answer (nothing came back, or a 5xx with no reason id) is the failed read, error; refused is the node''s answer with its reason id (section 2.2, the read families)'
  code: 'reload takes every NodeRefusal but an id-less 404 and families.not_in_0_6 as the node''s refusal, so a 502 with no id is drawn as "This device wouldn''t list your households." over "The request was refused (502)."'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/HouseholdsViewModel.kt
  open_while: 'NotOnThisNode\(e\.message\)\)\s*\n\s*else HouseholdsLoad\.Failed\(ReadFailure\.Failed\(e\.detail \?: e\.reasonId\), e\)'
- id: contacts-pending-drawn-as-empty
  card: 'the add card says who can be picked only once GET /v1/contacts has answered; while it is asked, the card draws loading (section 2.2, the StateBlock candidates)'
  code: 'the contacts are a bare list that starts empty and is kept under a re-read, so the add card draws "There''s nobody to add" (household_member_add_no_contacts) before the first answer, and the previous list under a re-read'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/HouseholdsViewModel.kt
  open_while: 'private val _contacts = MutableStateFlow<List<Contact>>\(emptyList\(\)\)'
- id: contacts-refusal-drawn-as-failure
  card: 'a refusal of GET /v1/contacts (the node answered no, with its reason id) is its own state of the add card, drawn by the reason; a read that got no answer is error (section 2.2, the StateBlock candidates)'
  code: 'reload folds every exception of the contacts read into contactsFailed, so a refusal and no answer both draw "Couldn''t read your contacts, so there''s nobody to pick from right now." under the same tag as no contacts'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/HouseholdsViewModel.kt
  open_while: '_contactsFailed\.value = false\s*\n\s*\} catch \(e: Exception\) \{'
- id: edition-unknown-drawn-as-loading
  card: 'a node whose conformance answer names an edition this app does not know is its own end of the door, unknown, with a sentence saying so (section 2.2, the StateBlock door)'
  code: 'reload draws HouseholdsLoad.Loading for an edition that is neither one nor two from a node that answered, and asks nothing, so household_members_loading spins with no end; the bundle has no households sentence for it (mobile.delegations_edition_unread says the same of another screen)'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/HouseholdsViewModel.kt
  open_while: 'else if \(unreachable\.invoke\(\)\) HouseholdsLoad\.Failed\(ReadFailure\.Failed\(null\)\)\s*\n\s*else HouseholdsLoad\.Loading'
- id: edition-pending-drawn-as-error
  card: 'while the app''s probe of the edition waits for its first answer the door draws loading; error is only a probe that got no answer (section 2.2, the StateBlock door)'
  code: 'the app''s node capabilities start as NodeCapabilities.UNREACHABLE, the value a failed probe leaves, so before the first answer the roster draws "Couldn''t read this" (household_members_error)'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 'var nodeCapabilities by remember\(effectiveNodeUrl\) \{\s*\n\s*mutableStateOf\(ai\.ciris\.mobile\.shared\.models\.capability\.NodeCapabilities\.UNREACHABLE\)'
- id: limits-said-on-every-node
  card: 'the limits sentence and the removal''s "can''t be added back" are said only on a node that adds directly (0.5.216 and 0.5.217, section 3.2), which the invitations route answering an id-less 404 tells (section 2.2, the FieldRow limits)'
  code: 'the roster draws households.limits under every roster, and the removal confirm says households.remove_what ("they can''t be added back") on every node, a node that carries invitations included'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HouseholdsScreen.kt
  open_while: '\}\s*\n\s*Text\(localizedString\("households\.limits"\), style = type\.body'
- id: messages-carried-from-the-hub
  card: 'the roster opens with no message: the notice and the refusal it draws are what this screen''s last write came to (section 2.2, the local result)'
  code: 'the roster shares HouseholdsViewModel with the hub (CSD-100) and does not clear its notice or refusal when it opens, so what the hub''s last act came to ("Household formed.", "Signed.", a refusal) is drawn on the roster'
  issue: 'CIRISClient#733'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HouseholdsScreen.kt
  open_while: 'LaunchedEffect\(viewModel\.edition\(\)\) \{ viewModel\.load\(\) \}\s*\n\s*// The invitations of the household shown'
```

## 3. Contracts (who)

Node-owned, at the node URL, and asked only of an edition-one node (0.5.x).
The line numbers are of CIRISServer 0.5.217 and 0.5.218, `src/family_api.rs`,
as an earlier revision of this card read them; that source is not in this
checkout, so they were not read again in this review. On a 0.6 node households
have no shape: at CIRISServer v0.7.5 the list, the create, one household and
the invitations answer 501 `families.not_in_0_6`, "Households aren't available
on this device yet." (`src/compose.rs:1368-1377`), and every other households
route (members, role, changes, leave, dissolve, withdraw) is not mounted
(`src/compose.rs:1557-1563`). This app asks
none of them there: the edition is the door (§2.2). Each row says its 0.6 state.

| value | endpoint | owner | state |
|---|---|---|---|
| which edition the node is | `GET /v1/federation/conformance` → no `edition` member (0.5.x), `"edition": 2` (0.6) | CIRISServer | **live**, asked by the app's own probe and not by this screen; v0.7.5 writes the member (`src/conformance.rs:503`, `:674`) |
| the roster | `members[{key_id, role, joined_at}]` in the list view | CIRISServer | **live from 0.5.216** (`view`, `:541-571`); the fold, never the raw record. 0.6: pending (CIRISServer#908), 501 `families.not_in_0_6` |
| the households, and which one is shown | `GET /v1/families?after=` → `{families, resume}` | CIRISServer | **live from 0.5.216** (`:748-792`); the same read the hub makes, through the shared view model, so the switcher here is the switcher there. An id-less 404 is an older node (`household_members_not_on_this_node`). 0.6: pending (CIRISServer#908), 501 `families.not_in_0_6` |
| add | `POST /v1/families/{id}/members {key_id, role?}` → view + `dek_rewrap` | CIRISServer | **live at 0.5.216 and 0.5.217** (`:858-921`); founder_only founder only; the target must be a registered identity (`check_addable`, `:925-947`); the node re-wraps existing DEKs to them and reports it. **At 0.5.218 it is an alias for the invitation** and answers 202 `{state: "invited"}`, which the client says as an invitation, never "Added" (the write's answer `invited`, §2.2; §3.3). Called only on a node without the invites route. 0.6: pending (CIRISServer#908), not mounted |
| invite | `POST /v1/families/{id}/invites {key_id, role?}` → 202 `{state: "invited", proposal_id, …, expires_at}` | CIRISServer | **live at 0.5.218** (`family_api.rs::invite` :1121); a founder under founder_only, any member under a quorum (one inviter; the quorum stays on the seating). Sent by `confirmMemberAct()` for `HouseholdAct.Invite` (CSD-106). 0.6: pending (CIRISServer#908), 501 `families.not_in_0_6` |
| the invitations | `GET /v1/families/{id}/invites` → `{invites: [{proposal_id, invitee_key_id, role, proposer_key_id, proposed_at, expires_at, state, reply_id}], seated_now, dek_rewrap}` | CIRISServer | **live at 0.5.218** (`list_invites` :1195); read on opening the roster and when the switcher moves (`loadInvites`), not by Refresh (gap `refresh-leaves-invitations`). An id-less 404 is an older node: the roster keeps the direct add. A founder's read also seats an accepted invitee of a founder_only household. 0.6: pending (CIRISServer#908), 501 `families.not_in_0_6` |
| withdraw | `DELETE /v1/families/{id}/invites/{proposal_id}` | CIRISServer | **live at 0.5.218** (`withdraw_invite` :1269); CSD-106's act, drawn on this screen; offered on your own pending rows only; the node refuses anyone else `membership.not_the_proposer`. 0.6: pending (CIRISServer#908), not mounted |
| remove | `DELETE /v1/families/{id}/members/{key_id}` → view + `removed` | CIRISServer | **live from 0.5.216** (`:969-1004`); the last founder cannot be removed (`family.last_founder`). 0.6: pending (CIRISServer#908), not mounted |
| role | `POST /v1/families/{id}/members/{key_id}/role {role}` → view | CIRISServer | **live from 0.5.216** (`:1091-1149`); a role is a short non-empty name (`family.bad_role`). 0.6: pending (CIRISServer#908), not mounted |
| quorum add / remove / role | `POST /v1/families/{id}/changes/envelope {action: add\|remove\|role, key_id, role?}` → `{change_envelope, signing_bytes_base64, required_signatures, signers}` | CIRISServer | **live from 0.5.216** (`:1244-1386`); the node keeps nothing (the client's model, `models/federation/Family.kt:72-76`, citing `family_api.rs:1219-1231`), and the proposal is signed, carried and applied from the hub (cosign / assemble, CSD-100). **At 0.5.218** an `add` is a co-signed widening persist admits only on the joiner's live acceptance (`membership.awaiting_acceptance` at assemble otherwise): the roster offers it as "Propose adding" on an accepted invitation's row (§3.3). 0.6: pending (CIRISServer#908), not mounted |
| who to add | `GET /v1/contacts` | CIRISServer | **live** (`src/contacts_chat.rs`); the only source. The v3 contact code (CSD-092) would let a person find someone first; it is unmerged, so this card picks from existing contacts. v0.7.5 serves it behind the owner gate (`src/contacts_chat.rs:762`) |
| who "you" are | `GET /v1/setup/owned-nodes` → `owner` | CIRISServer | **live**, on the device itself only (v0.7.5: `src/auth/bootstrap.rs:1867`, behind `require_loopback`, which refuses `auth.loopback_only`) |
| refusals | `family.unknown_member_key`, `family.already_member`, `family.not_a_member`, `family.last_founder`, `family.readd_unsupported`, `family.bad_role`, `family.not_authorized`, `family.quorum_pending`, … | CIRISServer | **live on 0.5.x**; each named here has an `en.json` key and renders by id (`household_refusal`). 0.6: none, as no route is served |
| leave / dissolve | `POST /v1/families/{id}/leave`, `DELETE /v1/families/{id}` | CIRISServer | **live on 0.5.x, not called by this card**: the hub's acts (CSD-100). This screen's confirm is `confirmMemberAct()`, which sends only add, invite, withdraw, remove and role, or their proposal (§3.1). 0.6: pending (CIRISServer#908), not mounted |

### 3.1 One door per act, one view model for two screens

Invite, add, remove and role have their controls here
(`btn_household_member_pick_*`, `btn_household_member_remove_*`,
`btn_household_member_role_*`) and are sent today by
`HouseholdsViewModel.confirmMemberAct()`, every one of them from the sheet: the
role change and the proposals are one press in §2.2 (gaps
`role-change-confirmed` and `propose-confirmed`). Leave, dissolve, sign and
apply have theirs on the hub and are sent by `confirmHouseholdAct()` (CSD-100
§3.1). Both screens share one view model so the household picked in one is the
one shown in the other, and so the notice and the refusal one screen leaves
are drawn on the other (gap `messages-carried-from-the-hub`). Two confirms keep
each write on the screen that makes it, so the route gate sees it there. Only `POST /v1/families/{id}/changes/envelope` is
two doors by design (a quorum roster change from here, a quorum dissolve from
the hub) and is recorded as that decision.

### 3.2 Stated limits

Persist v49 (CIRISPersist#910), which 0.5.218 builds on, makes an addition and
a role change signed rows that replicate (`src/family_api.rs:57-61`, `:1296`),
and lets a removed member be added back (`:1099-1100`). Against a 0.5.217 node
(persist v48) two limits hold: an added member or new role reaches only that
node, and re-adding is refused `family.readd_unsupported`, which the removal
confirm says. Adding anyone waits on their acceptance (§3.3). The card draws
the limits, and the removal's "can't be added back", only where they hold: a
node that adds directly, which the invitations route answering an id-less 404
tells (§2.2, `limits`). The code says them on every node (gap
`limits-said-on-every-node`). Whether the last sentence of `households.limits`,
"A household keeps the name it was formed with.", holds on 0.5.218 was not
read (open question 4).

### 3.3 Nobody joins without their own consent

**Adding someone to a household or a community requires their consent**,
founding members included (CIRISConstitution#133; persist enforces it in
CIRISPersist#955, v52: one inviter proposes, the invitee accepts or declines,
the quorum stays on the admitting record, expiry 30 days or less).
**CIRISServer 0.5.218** carries it (persist v52, edge v38). On this card
(CSD-106):

* **the add control is "Invite someone"** on a node that answers
  `GET /v1/families/{id}/invites`. Picking a contact opens the confirm
  (household · "{name} gets an invitation that lasts 14 days. They join only
  if they accept…" · "You, as a founder" or, under a quorum, "Once they accept,
  M of N members sign to bring them in") and sends `POST …/invites`.
* **pending rows** under the members, one per invitation the node reports and
  never counted as members: pending (with "expires {date}" and, on your own,
  Withdraw), accepted ("waiting to be seated" under founder_only, which the
  founder's own read of the invitations completes; "waiting for the members to
  sign" under a quorum, with **Propose adding**, the existing envelope `add`),
  declined, expired. Contacts already invited are not offered again.
* **an older node** (a bare 404 on the invites route) keeps "Add someone" and
  the direct add as written above. A confirmed invitation that meets a bare 404
  sends nothing in its place and the roster switches to Add with
  `mobile.invites_node_adds_directly`; a direct add answered 409
  `membership.consent_required` (an unreleased node build, CIRISServer#700)
  re-reads the invites route and offers Invite if it is served.

Unaffected: remove, role changes, and re-adding someone already active (still
`family.already_member`).

## 4. Flow (how)

`testing/flows/drafts/csd-101-household-members.yaml` (floor `>=0.5.225`,
`shell: circles`), a draft since 0.6.16: it does not run, and the shell it
drives is gone (CIRISClient#547). Its one step entered by `circle_family ->
tab_people -> nav_epistemic_household_members` on the old grid and expected the door of a node that serves no households:

```yaml
expect:
  visible: [household_members_not_on_this_node]
  absent: [household_members_error, household_members_list, household_members_no_household, btn_household_member_add_open]
```

On a 0.6 node that is the door's `not_on_this_node`, decided by the edition,
with nothing asked of `/v1/families` (§2.2). The flow's own description still
says the households read meets an id-less 404 on 0.6.0, which this app no
longer asks. The steps that drove the populated roster, the no-household state
and the add card are in git history and come back when a node serves
households.

## 5. QA plan

**`testable`, in question.** The stage rests on a flow that is now a draft
(it does not run) and on five-platform run 36775704425 against node v0.5.217,
of the flow as it then was (not re-checked in this review): evidence from the
earlier mesh, which does not count for v62 (AGENTS.md). Whether the stage
stays is the client lead's call (open question 3).
`x_private:membership_invitation` is confirmed by persist
v52 and the invites routes in CIRISServer 0.5.218 (CSD-106); the invite,
pending rows and inbox are driven by CSD-106's draft flow (floor `unreleased`).
Nothing in this card's §2.2 was observed on a node in this review: it is read
from the client's source and CIRISServer v0.7.5's.

**Platforms.** All five.

**Tested (commonTest).** The routing rule and the founder / member / quorum
cases (`HouseholdsSupportTest`, `HouseholdsViewModelTest`), that this screen's
confirm never sends a hub act (`theRostersConfirmNeverSendsAHouseholdAct`), and
and, until CIRISClient#547 deleted it with the grid, `CirclesNavTest` held the
placement (Family › People beside Contacts, and no second household card in
Family › Rules). `ShellPlacementTest` now holds that no press reaches it, as
said above.
No test claims a case of this card yet (`csd-case: CSD-101`).

**Untested, and must be established on a live node.** Adding a real contact
(it needs a second identity registered on the node); `dek_rewrap.excluded`,
which the card does not show; a role name other than founder or member
arriving from another node.

## 6. Open questions

1. **A quorum proposal: rowless, or the row it leads to?**
   `POST /v1/families/{id}/changes/envelope` signs nothing and the node keeps
   nothing (`models/federation/Family.kt:72-76`), so this card takes it as a
   rowless step with a way back, one press (CSD5.md L6), with the proposer's
   confirm on their own signature at the hub. CSD-106 reads the same route
   (`seat_propose`, its Propose adding) the same way since CIRISClient#602
   (the upstream review): it signs no row, it is one press, and the confirm
   belongs on the cosign, CSD-100's Sign (CSD-106 gap `seat-propose-confirmed`).
   Decides: CIRISConstitution (how L6 reads a step of a
   cosigned change that signs no row), then the client lead for where the
   sheet goes. Until then the code's sheet stays (gap `propose-confirmed`).
2. **Whether households come to 0.6.** CIRISServer v0.7.5 answers 501
   `families.not_in_0_6` on the list, the create, one household and the
   invitations, and mounts no member, role or change route (§3). Decides: the
   owner's scope call for the 0.6 cut, served by CIRISServer
   (CIRISServer#908, open; CSD-106 open question 3). Until then the door is
   the edition and nothing is asked.
3. **The stage.** `testable` rests on a draft flow and on a run of the earlier
   mesh (§5). Decides: the client lead.
4. **The name sentence.** Whether "A household keeps the name it was formed
   with." holds on 0.5.218 was not read here (its source is not in this
   checkout). Decides: CIRISServer (what 0.5.218 serves), then the client lead
   for which sentences the limits line keeps (gap `limits-said-on-every-node`).
5. **Which row a direct role change signs.** §2.2 names `group:roster`
   supersede, one step, which is what 0.5.216 and 0.5.217 wrote (a new version
   of the record, `supersede_family`). From 0.5.218 on the route signs a
   widening row carrying the new role and puts it through `add_member`
   (v0.5.255 `family_api.rs:1556-1575`); a widening is `membership:{stage}` at
   stage widening in the model, whose pinned cell is confirmed. Read from
   source, not observed. Decides: CIRISConstitution (which family a household
   role widening is), then the client lead for the `role` write and gap
   `role-change-confirmed`.
