# CSD-050 — The layer hub (one card, four scopes)

**CSD**: CSD-050 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, Rules tab
**Flow**: none, and none can run: no press of the shell reaches any of the four hubs (§1, "Reached by nobody today"); CSD-100's and CSD-102's flows that drove them are drafts (`testing/flows/drafts/`), and Just me's rows are `proposed:` and may not enter a flow
**Covers**: `layer-agent`, `layer-family`, `layer-local-community`, `layer-global-communities`.
**Does NOT cover**: `layer-global-commons` — see CSD-051 and §2.0.

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**Standing in a circle, a person can see who is in it and the standing rules
that decide what happens to it — or read the honest sentence saying the node
was not asked.** It was the first card in every circle's Rules tab and
answered the question the tab was named for. Serves **Contextual Integrity**: `cohort_scope`
is CC 2.3.3's privacy/routing axis, and a circle IS a `cohort_scope`, so the
card that names the scope is the card that says what may cross out of it.

**Reached by nobody today.** The Rules tab this card was written for went
with the grid of circles and tabs (phase 2 of CIRISClient#547), and the
destinations shell (CSD-149) gives none of the four hubs a way in.
`LayerHubScreen` is still composed by five arms of `CIRISApp.kt`'s screen
switch (`Screen.LayerAgent`, `LayerFamily`, `LayerLocalCommunity`,
`LayerGlobalCommunities`, `LayerAffiliations`), and no press of a person
reaches any of them:

* **Just me and Local community.** `destinationOf` files `Screen.LayerAgent`
  and `Screen.LayerLocalCommunity` under "No destination"
  (`ShellDestination.kt`), and no row, entry or back of the shell names
  either. That is decided, not a fault (CSD-149 §2.8): the self hub reads
  nothing, and the Local community hub gets a row once a node serves one.
  Until then this card says what the two hold and claims no way in to them.
  Nothing sets `currentScreen` to `LayerAgent`. The one assignment of
  `LayerLocalCommunity` is Environment's own back arrow (`onNavigateBack = {
  currentScreen = Screen.LayerLocalCommunity }`), passed as `ScreenTopBar`'s
  `navigationIcon`, which `ScreenTopBar` drops inside the shell, where the
  shell owns back; and Environment is only ever shown inside the shell (its
  back, the shell's and the system's, is `destinationsBack`: More's rows).
* **Family, Communities and affiliations.** `destinationOf` files all three
  under People (CSD-149 §2.7: the group's page), but no row of People opens
  them. Nothing sets `currentScreen` to `LayerGlobalCommunities` or
  `LayerAffiliations`; a group's row opens CSD-103's page instead.
  `LayerFamily` is set only by the household roster's way back
  (`HouseholdMembers`' `onOpenHousehold`), and only the Family hub opens that
  roster (CSD-100 gap `hub-not-reached`, CSD-103 gap `households-on-this-page`).
* `ShellPlacementTest.kt` says the same in the code: all five surfaces are in
  its `noRow` set, "reached by no press of the shell". A process-held screen is
  not a way in either: `ScreenResume` holds only what was shown in this
  process, and none of the five can be shown.

So everything below describes a composable that compiles and that no person can
open. The gap `group-hubs-no-row` (§6) says it of the Family hub and the
Communities and affiliations hub in the form the gate checks; for the other two
it is what was decided. The page is in every build all the same, so §2.1 writes
it in CSD/5 like any other: what it would draw is held to this card, and the
blocks claim no way in. Whether it is taken out of the app, with the household
pages it holds, is open (CIRISClient#733), and the owner decides.

**What `LayerHubScreen` draws for each scope, were it reached** (`LayerHubScreen.kt`,
`CIRISApp.kt`'s five `Screen.Layer*` arms):

| circle | screen | what the hub reads | the card that owns it |
|---|---|---|---|
| Family | `LayerFamily` | the household — `GET /v1/families` and its acts, at the node URL — then the delegations card | CSD-100 (`familyContent`); its roster is CSD-101 |
| Local community | `LayerLocalCommunity` | **not available yet** (CSD-102 §1). The hub draws what the tier is (place-bound: the people near you, for a person who opted in to share their rough location and is sharing it now), that it is coming soon, and that chats and rooms are in Communities; then the Environment card (only where an AI assistant is attached). CSD-102 §1 also asks for the person's held intent here; the code holds none (CSD-102 gap `local-community-availability-not-read`). **No founding, no rooms, no chats and no local roster; People holds only the person's own Contacts, as in every circle.** Whether this node carries geographic communities is the `communities.geographic` member of `GET /v1/federation/identity` capabilities, **0.6: pending (CIRISServer)**; nothing location is served on 0.6 (CIRISServer e06b8e71) and the client invents no route | CSD-102 |
| Communities and affiliations | `LayerGlobalCommunities`, `LayerAffiliations` | the community section at `tier: community`, and on its sibling card at `tier: affiliations` — `GET /v1/communities`, `GET /v1/communities/{id}` and its acts, at the node URL | CSD-102 (`communities`) |
| Just me | `LayerAgent` | **nothing.** Three sections, Identities, Trust and Trust policies, each saying "This isn't available on this device yet.": no route serves their rows | this CSD |

**Where a circle has a group of its own, those three sections are not
drawn.** The household takes their place on Family, the community section on
Communities and affiliations, and the explainer alone on Local community
(`LayerHubScreen.kt`, `return@Column` after the section). Under a real roster they would read as a
second list with nobody in it, which is the error-looks-like-empty failure in a
new costume. They remain only on Just me, where there is nothing else to draw,
and there they say the honest sentence: nothing was asked.

**`EDGE_PEERRESOLVER` is not a cohort view.** It is the node's internal
Reticulum transport-address resolver (`src/compose.rs`), not a client-facing
listing. The hub's doc comment says what each circle reads.

## 2. Surface (what)

### 2.0 Four surfaces, one screen — and why `scopes:` must be refused for the fifth

```yaml csd:surface
surface: null
flow_only: true
screen: LayerAgent
entry: "no press of the shell reaches any of the four: CSD-149 §2.8 gives the self and Local community hubs no row, no row of People opens the Family or Communities hub, and the grid that reached them was deleted (CIRISClient#547)"
scopes: [layer-agent, layer-family, layer-local-community, layer-global-communities]
```

No press of the shell reaches the four hubs as screens of their own (CSD-149
§2.7, §2.8): the self hub (`layer-agent`) and the Local community hub have no
row by §2.8's decision; the household's hub (`layer-family`) is not reached
because People draws no household row (`GET /v1/communities` lists none,
CSD-103 gap `households-on-this-page`), and a group's row on People opens
CSD-103's page, never this hub; and what the Communities hub held for a group
is on that group's one page (CSD-103, from its row on People). The deleted grid reached each from its
circle's Rules tab, until CIRISClient#547. All four
route to one composable, `LayerHubScreen(scope = …)`, so the route gate treats
them as SIBLINGS (`check_csd_routes.py`, "one composable, many screens"): a
route cited by CSD-100 or CSD-102 is cited for all four. `--print CSD-050`
lists the community, contact and invitation routes even for Just me, because
the composable is handed the community and invitation view models
(`communities`, `invitations`); the household's routes sit behind the
`familyContent` lambda and are not listed. That is a fact about the shared
composable, not about Just me's UI — the `familyContent`, `communities` and
`invitations` slots are null on `LayerAgent`.

**`scopes:` is the right operator and this file is its first user.** The four
differ in the circle the header names and in which slot is filled. No one of
the four surfaces stands for the page, so `surface:` is null and the tags take
the flow's id, `layer_hub` (§2.1). `check_csd_v3.py` knows the key `scopes:` and
checks nothing of what it lists, so the file validates while the operator is
unimplemented — the "specification of work, not work done" posture `CSD.md` §5
takes for the v3 predicates.

**And it must carry a refusal, or it will lie the first time it is used.**
`layer-global-commons` looks like the fifth member — same naming, same tab,
same `NavSurface` shape — and it is not: `Screen.LayerGlobalCommons` renders
`NetworkScreen`, the transport hub (CSD-051). **The rule: `scopes:` is a load
error unless every listed surface resolves to the same `screen:`.**
`layer-global-commons` is the negative test, and it is a real one.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:cohort_scope
    use: display-only
    type: "enum[self,family,community,affiliations,species,biosphere,federation]"
    example: "self"
    renders: "the circle you are standing in, as its own name — Just me / Family / Local community / Communities and affiliations — in the header"
    tag: txt_layer_hub_scope
  - ceg: x_private:cohort_identities
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "Just me: who is here — one row per identity visible at this scope. Today: that this isn't available on this device yet, and no rows. (Family and the two community circles show their real rosters through CSD-100/101 and CSD-102/103.)"
    tag: "proposed:layer_row_identity"
    blocked_by: CIRISServer#662
  - ceg: "trust:{job}:{version}"
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "Trusted / Not trusted, and by which conferral — trust:confers:v1 from a root this node accepted, or a direct grant"
    tag: "proposed:layer_row_trust"
    blocked_by: CIRISServer#662
  - ceg: x_private:trust_policy
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "Trust policies — the standing rules that trust someone here without being asked each time"
    tag: "proposed:layer_row_policy"
    blocked_by: CIRISConstitution#109
```

**Two of these four have no family to be named by, and that is the finding.**

* `cohort_scope` is a CC 2.1 envelope member, not a registry family, so it is
  `x_private:` by the convention CSD-004 set. Its value set is **`self /
  family / community / affiliations / species / biosphere / federation`** (CC
  2.5). The client says `planet` where CC says `biosphere`
  (`CohortScope.kt`), and CC 3.1.9.7 forbids reconciling the two vocabularies.
* **`trust_policy` has no registry row** (CIRISConstitution#109), so the
  section Trust policies can never be more than a sentence, whatever the node
  learns to serve.
* `trust:{job}:{version}` is **reserved** (CC 3.1.1), so `display-only` is
  checkable here: the hub shows conferrals and accepts, and mints neither.

```yaml csd:states
populated: {tag: "proposed:layer_row_identity", renders: "Just me: at least one identity row under Who is here. Family: CSD-100's household_record. Communities: CSD-102's communities_list"}
empty:     {tag: "proposed:layer_empty", renders: "Just me: Nobody is here yet. Family: households_empty. Communities: communities_empty"}
loading:   {tag: "proposed:layer_loading", renders: "Just me: nothing to load. Family: households_loading. Communities: communities_loading"}
error:     {tag: "proposed:layer_error", renders: "Just me: nothing is asked, so nothing can fail. Family: households_error / households_not_on_this_node. Communities: communities_error / communities_not_on_this_node. Local community: one fixed state, \"not available yet\", because it asks nothing (CSD-102 §1)"}
```

**The states are real on two circles and `proposed:` on two.** Family and
Communities and affiliations have four distinct states each, with real tags,
owned by CSD-100 and CSD-102 — error never draws as empty there. Local community
has one, "not available yet": it asks nothing until a node serves the opt-in
(CSD-102 §1). Just me also has exactly one state: it asks nothing, so on a node that would refuse,
on one too old to answer and in a circle with nobody in it the same three
sections say that this isn't available yet. That is why the tags above stay `proposed:`.

### 2.1 The page as a function of its inputs (CSD/5)

What is modelled is the page the build holds, `LayerHubScreen.kt`, whichever of
the five arms draws it. No press leads to it (§1), so nobody has seen a state
below on a device; the blocks say what each hub draws, and the gate holds the
Kotlin to them. Everything here was **read from source**, and drawn by
`LayerHubDrawnTest` (§5).

**It asks nothing.** The page has no read and no write of its own. What is asked
on it is asked by the parts of other cards that it holds: on Family the
household, with the invitations above it (`HouseholdPanel`; CSD-100, CSD-106),
and on Communities and affiliations the community section, with the invitations
too (`CommunityGovernanceSection`; CSD-102, CSD-106). Each has its own blocks
there, and none of its tags is declared here. So this page has no StateBlock, and
no case: a case is something read or written (`CSD5.md` §5.1).

**Two things decide what it draws.**

* *Which hub it is*, `hub` below: the `scope` its arm passes, the same for as
  long as the page is drawn, so the page is explored for each (`takes:`). It is a
  local value and not the registry's `circle`, which has no word for Local
  community (`CohortScope.LOCAL_COMMUNITY`, `cegScope = null`). Communities and
  affiliations is one hub here: both of its arms pass `GLOBAL_COMMUNITIES` and
  draw the same page, and the tier they differ in is the community section's.
* *Whether an AI assistant is attached*, `mode` (`hasAgent = clientMode?.isAgent
  ?: false`; one not yet probed counts as none). It decides one thing: the
  Environment card on Local community.

```yaml csd:inputs
context: [mode]
# Set by the arm of CIRISApp.kt that draws the page and not changed while it is drawn: so the page is explored for each.
takes: [hub]
local:
  # The `scope` of the arm. LayerAgent: just_me. LayerFamily: family. LayerLocalCommunity: local_community.
  # LayerGlobalCommunities and LayerAffiliations: communities.
  hub: {type: enum, values: [just_me, family, local_community, communities]}
# Where this page has nothing of its own to press.
terminal: "hub in [just_me, communities] or (hub = local_community and mode = node)"
terminal_why: "section 1: Just me asks nothing and Local community is not available yet, so each only says so (with an AI assistant Local community also has the Environment card); on Communities and affiliations every press is the community section's (CSD-102, CSD-106)"
```

```yaml csd:view
flow: layer_hub
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/commons/LayerHubScreen.kt
instances:
  # The page: everything below is in it and, between them, the parts of the other cards.
  - {id: page, primitive: CardShell}
  # The circle's own name (`circleName`, the one the scope pill has), in the header. Under it, on Local community and on
  # Communities and affiliations, one line on what the circle is.
  - {id: scope, primitive: FieldRow}
  # Just me: what is to be listed here (section 2), each with "This isn't available on this device yet."
  - {id: identities, primitive: CardShell, present: "hub = just_me"}
  - {id: trust, primitive: CardShell, present: "hub = just_me"}
  - {id: policies, primitive: CardShell, present: "hub = just_me"}
  # Local community: what it is (mobile.local_community_body), then in one line that it is coming soon and that chats and
  # rooms are in Communities.
  - {id: local_community, primitive: CardShell, present: "hub = local_community"}
  - {id: not_available, primitive: FieldRow, present: "hub = local_community"}
  # The way to CSD-002's page: its title, and the five kinds its items are sorted into (want, need, have, can borrow, can
  # barter).
  - {id: environment, primitive: CardShell, present: "hub = local_community and mode = agent", was: card_local_community_environment}
  # The way to CSD-055's page: its title, and whom it is about (mobile.delegations_subtitle). It is under the household.
  - {id: delegations, primitive: CardShell, present: "hub = family"}
```

```yaml csd:acts
acts:
  # Opens Screen.EnvironmentInfo.
  - {id: open_environment, present: "hub = local_community and mode = agent", effect: [{leave: true}], was: btn_open_environment}
  # Opens Screen.Delegations.
  - {id: open_delegations, present: "hub = family", effect: [{leave: true}]}
```

**Reading the blocks.** Every hub names its circle. Just me then has three
sections with nothing in them, and each says that it isn't available on this
device yet. Family has the household and, under it, a card that opens
Delegations. Local community says what it is and that it is coming soon; with an
AI assistant a card under it opens the Environment page. Communities and
affiliations has the community section and nothing of this page's own. The page
changes nothing: each of its two presses opens another page. The shell's top bar
over it (CSD-149 §2.1, 1) says the circle's name too; over Communities and
affiliations it names the tier, Communities or Affiliations.

**What the model leaves out** (`CSD5.md` §6, and these):

* *What the other cards draw on it*, as said above: a hub of the model is this
  page's frame, and a person would see the household or the communities in it.
* *The rows Just me is to have.* No route serves them (§3), so they are not in
  the blocks; the three sections are.
* *The line under the circle's name.* It is a fixed sentence. Just me and Family
  have none: the subtitles written for them (`commons.layer.agent.subtitle`,
  `commons.layer.family.subtitle`) tell of an AI assistant and its copies, which
  is not what the two circles are, so they are no longer drawn. Nor are the
  descriptions the three sections had (`commons.layer.*.identities_description`,
  `.trust_description` and `.policies_description`).

The tags, as CSD/5 derives them (`check_csd5.py --tags CSD-050` prints the same):

| derived (this model) | the Kotlin today |
|---|---|
| `card_layer_hub_page`, `txt_layer_hub_scope` | the same, on every hub |
| `card_layer_hub_identities`, `card_layer_hub_trust`, `card_layer_hub_policies` | the same, on Just me |
| `card_layer_hub_local_community`, `txt_layer_hub_not_available` | the same, on Local community |
| `card_layer_hub_environment` | `card_local_community_environment` |
| `btn_layer_hub_open_environment` | `btn_open_environment` |
| `card_layer_hub_delegations`, `btn_layer_hub_open_delegations` | the same, on Family; before this card was on CSD/5, `card_family_delegations` and `btn_open_delegations` |

The two of the Environment card keep their old names, which CSD-002 §4 has as what
CIRISAgent's flow `environment_card.yaml` waits for and presses. The two of the
Delegations card do not, and CIRISAgent's `delegation_card.yaml` still waits for
the old ones: CSD-055 §6 lists them with what else that flow has to change.

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| the household (Family) | `GET /v1/families` and the five household writes | CIRISServer `src/family_api.rs` | **live, called** — CSD-100 §3 is the table (node URL) |
| the community at a tier (Communities) | `GET /v1/communities`, `GET /v1/communities/{id}`, and found / role / leave / dissolve / cosign / assemble | CIRISServer `src/communities.rs` | **live, called** — CSD-102 §3 is the table (node URL) |
| names for keys on those cards | `GET /v1/contacts` | CIRISServer `src/contacts_chat.rs` | **live, called** by both view models — CSD-005 |
| identities at a cohort scope (Just me) | none | CIRISServer | **missing**. `GET /v1/federation/peers` (`src/federation_peers.rs:597`) takes no scope parameter. CIRISServer#662 |
| trust state per identity, grouped by scope | `PUT /v1/federation/peers/{key_id}/trust` sets one | CIRISServer | **missing** for the read shape. CIRISServer#662 |
| one identity, opened | `GET /v1/federation/peers/{key_id}` | CIRISServer | **live — not called by this card**; CSD-104's peer detail is the door a Just me row would open |
| trust policies at a scope | none | CIRISServer + CIRISConstitution | **missing on both**; no route and no family (CIRISConstitution#109) |

## 4. Flow (how)

**None, and none can run today.** The owners' flows that landed on these hubs
(`testing/flows/drafts/csd-100-household.yaml`, which asserts
`card_layer_hub_page`, and `testing/flows/drafts/csd-102-communities.yaml`) are
drafts and do not run, and no hop of the shell reaches a hub for a flow to land
on (§1). Just me's rows are `proposed:` and `CSD.md` §2.1.1 forbids a proposed
tag in a flow; the tags of its three sections would assert only that three
sentences composed.

The flow this CSD needs CIRISServer#662 for:

```yaml
expect:
  state: populated
  count: {of: "layer_row_identity_*", min: 1}
  visible: [card_layer_hub_identities, card_layer_hub_trust, card_layer_hub_policies]
```

## 5. QA plan

**Platforms.** All five.

**Tested.** `LayerHubDrawnTest` draws every hub of §2.1 with and without an AI
assistant: the circle's name, exactly the tags the blocks say, every sentence on
Just me, Family and Local community, that under the group section of Communities
and affiliations nothing of this page's own is drawn, and that each of the two
presses opens its page once. It draws those first three under the shell's top bar
too, and both say one name. No marker names a case, because the card has none.

**Not tested here.**
* Anything Just me's three sections are to show. There is no data.
* The pages the two cards open: CSD-002 and CSD-055.
* The household and community sections — CSD-100/101 and CSD-102/103 test them. Local community draws no section of its own.

## 6. Status

* **Not reached**: no press of the shell opens any of the four hubs (§1). For
  Just me and Local community that is decided (CSD-149 §2.8); for the other
  two the gap below holds it against the tree.
* **Drawn by a test, not run on a device**: Just me's three sections are not
  composed under the community section or the household (`return@Column` after
  each in `LayerHubScreen.kt`). No flow has observed it since the grid was
  deleted, and none can (§4). Moderation receives the room's id from the
  community card (CSD-102 §3.2).
* **Open**: Just me asks nothing — CIRISServer#662 (no cohort-scoped roster)
  and CIRISConstitution#109 (no `trust_policy` family). Whether the page is
  taken out of the app, with the household pages it holds (CIRISClient#733):
  **decides: the owner**.
* **Stage**: `building` (three rows `blocked_by`, `proposed:` tags, and no way
  in).

### 6.1 Code gaps

Where the card and the Kotlin disagree. The card describes the Family hub
and the Communities and affiliations hub as places a person stands in; the
code composes them and no press reaches them.

```yaml csd:code_gaps
- id: group-hubs-no-row
  card: 'standing in Family or Communities and affiliations, a person reads this hub with the circle''s own group in it (section 1)'
  code: 'destinationOf files Screen.LayerFamily, LayerGlobalCommunities and LayerAffiliations under People, but no row of People opens them: nothing sets currentScreen to the two community hubs, LayerFamily is set only from HouseholdMembers, which only the Family hub opens, and ShellPlacementTest lists all three in noRow'
  where: client/shared/src/commonTest/kotlin/ai/ciris/mobile/shared/ShellPlacementTest.kt
  open_while: 'NavSurface\.LayerFamily, NavSurface\.HouseholdMembers,\s*NavSurface\.LayerGlobalCommunities, NavSurface\.LayerAffiliations'
  blocked_on: 'CIRISClient#383'
```
