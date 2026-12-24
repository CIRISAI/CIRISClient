# CSD-050 — The layer hub (one card, four scopes)

**CSD**: CSD-050 · **Standard**: CSD/3 (`CSD.md`) · **Origin**: the Locked Spec, Rules tab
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
  (`ShellDestination.kt`), as CSD-149 §2.8 decided ("no row"), and no row,
  entry or back of the shell names either. Nothing sets `currentScreen` to
  `LayerAgent`. The one assignment of `LayerLocalCommunity` is Environment's
  own back arrow (`onNavigateBack = { currentScreen =
  Screen.LayerLocalCommunity }`), passed as `ScreenTopBar`'s `navigationIcon`,
  which `ScreenTopBar` drops inside the shell, where the shell owns back; and
  Environment is only ever shown inside the shell (its back, the shell's and
  the system's, is `destinationsBack`: More's rows).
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

So everything below describes a composable that compiles and that no person
can open. Gaps `self-and-local-hubs-no-row` and `group-hubs-no-row` (§6) say so
in the form the gate checks. Whether this card stays at CSD/3, becomes a
whole-card draft, or is retired is the client lead's to decide; it is not
brought to CSD/5, because a CSD/5 view of a screen nobody reaches would model
nothing a person sees.

**What `LayerHubScreen` draws for each scope, were it reached** (`LayerHubScreen.kt`,
`CIRISApp.kt`'s five `Screen.Layer*` arms):

| circle | screen | what the hub reads | the card that owns it |
|---|---|---|---|
| Family | `LayerFamily` | the household — `GET /v1/families` and its acts, at the node URL — then the delegations card | CSD-100 (`familyContent`); its roster is CSD-101 |
| Local community | `LayerLocalCommunity` | **not available yet** (CSD-102 §1). The hub draws what the tier is (place-bound: the people near you, for a person who opted in to share their rough location and is sharing it now), that it is coming soon, and that chats and rooms are in Communities; then the Environment card (only where an AI assistant is attached). CSD-102 §1 also asks for the person's held intent here; the code holds none (CSD-102 gap `local-community-availability-not-read`). **No founding, no rooms, no chats and no local roster; People holds only the person's own Contacts, as in every circle.** Whether this node carries geographic communities is the `communities.geographic` member of `GET /v1/federation/identity` capabilities, **0.6: pending (CIRISServer)**; nothing location is served on 0.6 (CIRISServer e06b8e71) and the client invents no route | CSD-102 |
| Communities and affiliations | `LayerGlobalCommunities`, `LayerAffiliations` | the community section at `tier: community`, and on its sibling card at `tier: affiliations` — `GET /v1/communities`, `GET /v1/communities/{id}` and its acts, at the node URL | CSD-102 (`communities`) |
| Just me | `LayerAgent` | **nothing.** Three sections — Identities, Trust, Policies — each a localized sentence describing rows no route serves | this CSD, and it is the gap |

**Where a circle has a group of its own, the description-only sections are not
drawn.** The household takes their place on Family, the community section on
Communities and affiliations, and the explainer alone on Local community
(`LayerHubScreen.kt`, `return@Column` after the section). Under a real roster they would read as a
second list with nobody in it, which is the error-looks-like-empty failure in a
new costume. They remain only on Just me, where there is nothing else to draw.

**`EDGE_PEERRESOLVER` is not a cohort view.** It is the node's internal
Reticulum transport-address resolver (`src/compose.rs`), not a client-facing
listing. The hub's doc comment says what each circle reads.

## 2. Surface (what)

### 2.0 Four surfaces, one screen — and why `scopes:` must be refused for the fifth

```yaml csd:surface
surface: layer-agent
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
differ in the `${scope.id}` suffix on the frame tag and in which slot is
filled. `check_csd_v3.py` reads only `surface:` and `screen:` from this block
and ignores the extra key, so the file validates while the operator is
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
    tag: "proposed:layer_hub_scope"
  - ceg: x_private:cohort_identities
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "Just me: who is here — one row per identity visible at this scope. Today: a sentence describing those rows, and no rows. (Family and the two community circles show their real rosters through CSD-100/101 and CSD-102/103.)"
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
  Policies section can never be more than a sentence, whatever the node learns
  to serve.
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
(CSD-102 §1). Just me also has exactly one state: it asks nothing, so a node that refuses,
a node too old to answer and a circle with nobody in it all render the same
three paragraphs. That is why the tags above stay `proposed:`.

**The frame tags are in the code, on a screen nobody reaches**:
`layer_hub_${scope}` on every circle, and `layer_section_identities_agent`,
`layer_section_trust_agent`, `layer_section_policies_agent` on Just me only;
`local_community_explainer`, `local_community_not_available`,
`card_local_community_environment` and `btn_open_environment` on Local
community; `card_family_delegations` and `btn_open_delegations` on Family. They
are composed only if a hub is shown, and §1 says why none is. They are frames,
not values, so no `shows:` row binds them.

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
`layer_hub_family`, and `testing/flows/drafts/csd-102-communities.yaml`) are
drafts and do not run, and no hop of the shell reaches a hub for a flow to land
on (§1). Just me's rows are `proposed:` and `CSD.md` §2.1.1 forbids a proposed
tag in a flow; the three frame tags would assert only that three sentences
composed.

The flow this CSD needs CIRISServer#662 for:

```yaml
expect:
  state: populated
  count: {of: "layer_row_identity_*", min: 1}
  visible: [layer_section_identities_agent, layer_section_trust_agent, layer_section_policies_agent]
```

## 5. QA plan

**Platforms.** All five.

**Not tested here.**
* Anything Just me's three sections claim to show. There is no data.
* The per-scope feature cards: the Environment card
  (`card_local_community_environment`) needs `hasAgent`; the delegations card
  (`card_family_delegations`) belongs to CSD-055.
* The household and community sections — CSD-100/101 and CSD-102/103 test them. Local community draws no section of its own.
* That Just me's copy means what the Locked Spec means. It still describes an
  agent-and-its-occurrences reading of the circles
  (`commons.layer.agent.subtitle`: "The AI assistant itself — implicit self at
  every scale."); the Family copy is not drawn, because the household takes its
  place.

## 6. Status

* **Not reached**: no press of the shell opens any of the four hubs (§1); the
  two gaps below hold that against the tree.
* **Read from source, not run**: the description-only sections are not
  composed under the community section or the household (`return@Column` after
  each in `LayerHubScreen.kt`). No flow has observed it since the grid was
  deleted, and none can (§4). Moderation receives the room's id from the
  community card (CSD-102 §3.2).
* **Open**: Just me asks nothing — CIRISServer#662 (no cohort-scoped roster)
  and CIRISConstitution#109 (no `trust_policy` family). Whether the card stays
  at CSD/3, becomes a whole-card draft or is retired: **decides: the client
  lead**.
* **Stage**: `building` (three rows `blocked_by`, `proposed:` tags, and no way
  in).

### 6.1 Code gaps

Where the card and the Kotlin disagree. The card still describes four hubs a
person stands in; the code composes them and reaches none.

```yaml csd:code_gaps
- id: self-and-local-hubs-no-row
  card: 'standing in Just me or Local community, a person reads this hub: Just me''s three sections, Local community''s not-available-yet explainer (section 1)'
  code: 'destinationOf files Screen.LayerAgent and Screen.LayerLocalCommunity under No destination (CSD-149 section 2.8: no row); nothing sets currentScreen to LayerAgent, and the one assignment of LayerLocalCommunity is Environment''s navigationIcon, which ScreenTopBar drops inside the shell, so LayerHubScreen at these two scopes is composed by no press of a person'
  issue: 'CIRISClient#734'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ShellDestination.kt
  open_while: 'Screen\.LayerAgent, Screen\.LayerLocalCommunity, Screen\.AddFederationId,\s*-> null'
- id: group-hubs-no-row
  card: 'standing in Family or Communities and affiliations, a person reads this hub with the circle''s own group in it (section 1)'
  code: 'destinationOf files Screen.LayerFamily, LayerGlobalCommunities and LayerAffiliations under People, but no row of People opens them: nothing sets currentScreen to the two community hubs, LayerFamily is set only from HouseholdMembers, which only the Family hub opens, and ShellPlacementTest lists all three in noRow'
  where: client/shared/src/commonTest/kotlin/ai/ciris/mobile/shared/ShellPlacementTest.kt
  open_while: 'NavSurface\.LayerFamily, NavSurface\.HouseholdMembers,\s*NavSurface\.LayerGlobalCommunities, NavSurface\.LayerAffiliations'
  blocked_on: 'CIRISClient#383'
```
