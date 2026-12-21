# CSD-044 — Health & Reputation, the card in its circles (Decisions)

**CSD**: CSD-044 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, wave 1
**Shares**: `Screen.HealthReputation` (`ui/screens/HealthReputationScreen.kt`) and the surface id `health-reputation` with **CSD-004**, which declares the reading (§2.1)
**Flow**: unwritten — the tags below are the contract the flow will drive

> **SCOPE — this is not a second CSD-004.** `CSD-004-capacity-attestations.md`
> owns the reading: the composite, the five `capacity:*` factor rows, the
> federation-attestations sub-section and its states. This document owns the
> page and the question CSD-004 never asks: **what does the page show that is
> about the circle, and whose number is the score?** Where the two overlap,
> CSD-004 is normative and this file defers to it. The overlap this card once
> asserted on purpose, five factor rows at 1.00 under a composite of "—", is
> closed in the code (§2, §6).

```yaml csd:stage
stage: sketched
owner: CIRISClient
```

## 1. Mission (why)

**A person who opens this page can see how they and their AI assistant are regarded
*in a circle* — and can tell a reading from a default, and a circle-specific
standing from a global one.**

Serves **CC 4.3 rule 2**, the sharpest statement CC makes about reputation.
It is written of the Wise Authorities' conduct record, which composes "on
`scores` exactly as `moderation_track_record` does for moderators" and "is
relative and positional, never a single global score, and never a substrate
verdict." This card holds the page's standing to the same rule; that is the
card's reading of CC, not CC's text. The two families CC registers for a
standing within a cohort are parameterised by it —
`coherence_standing:{cohort}` and `manifold_conformity:{cohort}` (CC 3.1.8.3)
— and the page renders neither, in any circle.

## 2. Surface (what)

```yaml csd:surface
surface: health-reputation
screen: HealthReputation
```

Every person's app draws CSD-149's destinations shell (0.6.16 and later), where
this page is a row of More › Decisions, beside Environment Graph, Commons and,
with an AI assistant, Wise Authority (`ShellDestination.kt`, `MORE_DECISIONS`
and `ShellEntry.cards`); the page is offered with or without one. `nav_map` derives
`destination_more -> nav_more_decisions -> nav_epistemic_health_reputation`. It
is opened in no circle. The grid of circles, drawn only under
`CIRIS_VARIANT_SHELL=circles` in test mode, still places it in three circles'
Decisions tabs (`CirclesNav.kt`, `NEIGHBOURS_OUT`: Local community, Communities
and affiliations, and Everyone), with the same bytes in all three. Either way
the page reads no circle: it draws the same thing wherever it is opened (§2.1).

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "coherence_standing:{cohort}"
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "NOT RENDERED, in any circle. This is the family that would make the page mean something different in Local community than in Everyone — the standing of this subject within one cohort. No route serves it (section 3)."
    tag: "proposed:standing_row_cohort"
    blocked_by: CIRISLensCore#25
  - ceg: "manifold_conformity:{cohort}"
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "NOT RENDERED. Same family shape, same absence."
    tag: "proposed:conformity_row_cohort"
    blocked_by: CIRISLensCore#25
  - ceg: capacity:composite
    use: display-only
    type: float
    range: unconfirmed
    example: 0.68
    renders: "the 36sp hero, or an em dash where no fleet reading is held. CSD-004 owns this row (its `composite`); it is repeated here only because the provenance chip says whose number it is."
    tag: card_capacity_composite
    blocked_by: [CIRISServer#659, CIRISLensCore#25]
  - ceg: x_private:score_provenance
    use: display-only
    type: "enum[both,local_fallback]"
    example: "both"
    renders: "a chip: the token the assistant sent in the answer's `metadata.scope`, both (the fleet's reading, with this assistant's own score beside it) or local_fallback (the lens did not answer, and only this assistant's own score was sent). The only thing on screen saying whose number the hero is. Today it is LOCAL + FLEET or FLEET ONLY, untagged, and keyed on something else (gap provenance-not-the-token)."
    tag: "proposed:chip_health_reputation_provenance"
  - ceg: x_private:local_score
    use: display-only
    type: float
    example: 0.71
    renders: "Local: 0.71, this assistant's own score as the answer's `local_score` gives it; an em dash where no answer is held. Today it is the Local half of the untagged line Local: 0.71 · Fleet: 0.68, and mostly the client's own blend (gap local-is-the-clients-blend)."
    tag: "proposed:stat_health_reputation_local"
  - ceg: x_private:circle_context
    use: display-only
    type: string
    example: "One score for the AI assistant, the same in every circle. CIRIS cannot yet measure standing within a single circle."
    renders: "a sentence under the header saying the number is NOT this circle's — the honest interim until a per-cohort standing exists. The page still does not vary by circle"
    tag: txt_capacity_not_per_circle
  - ceg: x_private:consent_scope_analyze
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "NOT RENDERED. CC 3.4.5: at federation tier a `capacity:*` row requires the subject's live grant whose scope covers `analyze:capacity`; a subject that declines analysis cannot be scored, and its composite is undefined and MUST NOT be emitted. The assistant's answer does not say whether a score was withheld for want of that grant, so the page has no rendering for 'not scored because not consented' — see section 6."
    tag: "proposed:txt_capacity_unconsented"
    blocked_by: CIRISAgent#1219
```

**The pre-fetch factor rows are fixed.** This card used to assert a placement
defect wearing a rendering defect's clothes: `CompositeScoreHero` drew an em
dash before the first answer while `FactorRow` drew `CellVizState.DEFAULT`,
which is 1.0 on every factor, so the screen said `min(1,1,1,1,1) = —`. The
factor rows now draw `factorReading` (`HealthReputationScreen.kt:472-473`),
which is `null` ("—") unless a fleet answer is held, and the comment there
cites this card. What is still drawn from no answer — the hero's number and
the category after a failed read — is CSD-004's to declare, and it does
(CSD-004 §2.1).

```yaml csd:states
populated: {tag: screen_health_reputation, renders: "the page: the not-per-circle sentence, CSD-004's reading, and, under an answer of either kind, the provenance chip and this assistant's own local score"}
empty:     {renders: "not a state of this page: no route answers a standing for one circle (section 3), and the assistant has no 'not scored' answer — it falls back to its own score instead (CSD-004 section 3)"}
loading:   {tag: federation_capacity_warming_up, renders: "CSD-004 owns this: its block in loading; the provenance chip is absent and the local score is an em dash"}
error:     {tag: federation_capacity_local_only, renders: "CSD-004 owns this: its block in error (no answer arrived); the provenance chip is absent and the local score is an em dash. A refusal is CSD-004's refused state, not this"}
```

### 2.1 The page as a function of its inputs (CSD/5)

**One screen, two cards.** `HealthReputationScreen.kt` draws one screen, and two
cards share its surface id (`CSD5_GUIDE.md`, Step 1: each card declares only
the instances it draws, and no tag is derived by both). CSD-004 declares the
reading: the hero and its composite, the category, the fragility line, the five
factors, the maturity note, the attestations section with its block, the line
drawn when there is no AI assistant, and the spec link. This card declares the
page, the sentence that says the score is not the circle's, and the two things
on the page that say whose number the score is: the provenance chip and this
assistant's own local score. Both cards declare the one question the page asks
in the same way, so the two models agree on every answer.

**Read from source, not observed.** What follows is read from CIRISServer
v0.7.5 (`d8beb4f`), CIRISAgent v3.0.13 and this client. Nothing here was
observed on a node for this pass.

**The page reads no circle.** `context:` names `mode` alone: the probed
`ClientMode` is the one answer to whether an AI assistant is loaded (AGENTS.md),
and with none there is nothing to score, so nothing is asked. A circle is not
read, because no route answers anything per circle (§3).

```yaml csd:inputs
context: [mode]
reads:
  # GET /v1/my-data/capacity?scope=both with the session's bearer (getCapacity, CIRISApiClient.kt:15916-15997), asked
  # by the app's view model when polling starts and every 15 min after (InteractViewModel.startCapacityRefresh,
  # :814-826), and never in node mode (refreshCapacity returns at :873-876). CIRISServer v0.7.5 does not serve the path
  # (python/ciris_server/routes.tsv; src/system_data.rs:350-365); a node with a folded assistant passes it to the
  # assistant (src/compose.rs:1612-1626), which answers it (CIRISAgent v3.0.13 routes/my_data.py:1246-1451):
  #   scored  200, envelope `metadata.scope` "both": the lens's reading for the assistant's template, with this
  #           assistant's own `local_score` beside it (:1416-1451).
  #   local   200, envelope `metadata.scope` "local_fallback": the lens did not answer (its 502 or 504, or any error,
  #           caught at :1366-1377), and the assistant sent its own score in every slot of the fleet shape, five
  #           factors of one scalar at confidence "low", with `local_score` the same scalar (:1380-1412).
  #   denied  401 `{"detail": "Missing authentication token"}` or `"Invalid or expired token"` (auth.py
  #           _extract_token_string :20-28 and get_current_user :170-176), after the app's one renewal (SessionRetry). A
  #           sentence and no reason id, so it is not named `refused` here and nothing is keyed on it.
  # A 5xx (the 502 of a lens answer the assistant cannot parse, :1435-1440; the 503 of an auth service that is not up),
  # a 404, a timeout and a body that does not decode are `failed`: the assistant serves the route, so a 404 with an
  # assistant loaded is not a fact this page can name. The 400 of a bad scope (:1292-1296) is not sent: the client
  # always asks for `both`.
  capacity:
    via: {verb: GET, path: /v1/my-data/capacity}
    of: []
    carries:
      kind: {type: enum, values: [scored, local, denied]}
defs:
  # Either 200: the answer carries this assistant's own score and says which of the two it is.
  answered: "capacity = ok and capacity.kind in [scored, local]"
# With no AI assistant nothing is asked, and the page offers nothing of its own to press; the way back is the shell's.
terminal: "mode = node"
terminal_why: "CSD-044 section 2.1: with no AI assistant the page asks nothing and offers nothing of its own; the way back is the shell's (CSD-149)"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HealthReputationScreen.kt
instances:
  - {id: page, primitive: CardShell, was: screen_health_reputation}
  # One score for the assistant, the same in every circle: no route serves a standing within one circle (section 3).
  - {id: not_per_circle, primitive: FieldRow, was: txt_capacity_not_per_circle}
  # Whose number the hero is: the token the assistant sent in `metadata.scope` (gap provenance-not-the-token).
  - {id: provenance, primitive: Chip, of: capacity, present: answered}
  # This assistant's own score, `local_score`, sent with every 200. An em dash otherwise (gap local-is-the-clients-blend).
  - {id: local, primitive: Metric, of: capacity, present: "mode = agent", shown: answered}
```

```yaml csd:acts
acts:
  # The app asks when polling starts and again every 15 min (InteractViewModel.startCapacityRefresh); neither is a
  # control of this page, and no tag is drawn for either. CSD-004 writes the same two asks as `entry` and `poll`; the
  # names differ only so that the two cards derive no tag in common.
  - {id: provenance_load, present: "mode = agent and capacity = idle", effect: [{ask: capacity}]}
  - {id: provenance_poll, present: "capacity in [ok, failed]", effect: [{ask: capacity}]}
```

`check_csd5.py` walks this card's states and finds no law broken. With an AI
assistant there is always a next read, the timed one; with none, the page asks
nothing and has nothing of its own to press, which `terminal:` says.

**What the model does not follow** (`CSD5.md` §6). Time: the 15 minutes between
two reads. The read is the app's, not the page's: the view model starts it when
polling starts after sign-in (`InteractViewModel.startPolling`, `:791-805`) and
keeps it while the app runs, so the page can open on any of its states. Asking
again drops the answer first, so between two answers the model holds none; the
code keeps the last one, and for a timed read the code is right (gap
`poll-keeps-answer`). The words of the chip and the format of the number.

**Tags.** This card renames nothing in the Kotlin; `was:` records what the
screen has today.

| today (`HealthReputationScreen.kt`) | derived |
|---|---|
| `screen_health_reputation` | `card_health_reputation_page` |
| `txt_capacity_not_per_circle` | `txt_health_reputation_not_per_circle` |

Not in the Kotlin today: `chip_health_reputation_provenance` (the LOCAL + FLEET
chip, untagged text inside `card_capacity_composite`) and
`stat_health_reputation_local` (the untagged Local · Fleet line). The two asks,
`provenance_load` and `provenance_poll`, are not controls and draw nothing.
CSD-004 declares every other tag of the file (its §2.1 table); its plain draft fence
names `screen_health_reputation` only to say that this card declares it.

```yaml csd:code_gaps
- id: provenance-not-the-token
  card: 'the chip draws the token the assistant sent in the answer''s metadata.scope (both, or local_fallback when the lens did not answer), and is drawn only under one of those two answers'
  code: 'the chip keys on whether the client holds any local score (hasLocal): LOCAL + FLEET whenever it does, which includes the lens fallback (where the composite and the five factors are the one local scalar) and a failed read (where the local score is the client''s own blend, or 0), and FLEET ONLY whenever it does not. The chip is drawn in every state, node mode included, where no reading is asked and it still says FLEET. CapacityApiResponse does not parse the envelope''s metadata at all (success, data and message only)'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HealthReputationScreen.kt
  open_while: 'text = if \(hasLocal\) "LOCAL \+ FLEET" else "FLEET ONLY",'
- id: local-is-the-clients-blend
  card: 'Local is the assistant''s own score as its answer gives it (local_score, sent with every 200), and nothing else'
  code: 'recomputeLocalScore writes the client''s own blend (60/40 of the share of services online and of whether an LLM key or the CIRIS proxy is set, computeLocalScore) over the answer''s local_score on every status poll and every LLM-config read that changes it, so the Local figure is mostly this device''s reckoning of the assistant''s service health, not the assistant''s answer; when either input is unknown the blend is null and the Local line goes'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/InteractViewModel.kt
  open_while: '_cellVizState\.value = prev\.copy\(localScore = newLocal\)\.sanitized\(\)'
- id: local-after-failure
  card: 'a read that got no answer, or a refusal, holds no local score: the figure is an em dash (CSD/5 L3, L4)'
  code: 'refreshCapacity''s failure branch, which a 401 also takes, keeps the client''s blend as the local score, or 0 when no blend is held, and the hero draws Local: 0.00 · Fleet: —'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/InteractViewModel.kt
  open_while: 'val localScore = _cellVizState\.value\.localScore \?: 0f'
- id: poll-keeps-answer
  card: 'the 15 min read is an `ask`, and the model''s `ask` drops the old answer first (CSD/5 L3): as modelled the chip goes and the figure is an em dash on every timed read'
  code: 'the timed read keeps the last answer while it is out. The code is right for a timed read; the model cannot say so (CSD5 section 6, raised with CIRISConstitution for CSD-094''s 3 s read). Build the code''s behaviour, not the flicker'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/InteractViewModel.kt
  open_while: 'refreshCapacity\(\)\s+delay\(15 \* 60_000L\)'
- id: provenance-untagged
  card: 'the chip and the figure carry tags, chip_health_reputation_provenance and stat_health_reputation_local'
  code: 'both are untagged text inside card_capacity_composite, so no flow can read whose number the hero is'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HealthReputationScreen.kt
  open_until: 'chip_health_reputation_provenance'
```

## 3. Contracts (who)

Read from source for this pass: CIRISServer v0.7.5 (`d8beb4f`) and CIRISAgent
v3.0.13. Nothing here was observed on a node.

| value | endpoint | owner | state |
|---|---|---|---|
| the assistant's capacity reading, its provenance token (`metadata.scope`) and its own `local_score` | `GET /v1/my-data/capacity?scope=both` | CIRISAgent v3.0.13 `routes/my_data.py:1246-1451`, reached on the node's port: the node passes every route it does not serve to its folded assistant (CIRISServer `src/compose.rs:1612-1626`) | live with an AI assistant. **CSD-004 owns the read**: `getCapacity` (`CIRISApiClient.kt:15916`), asked by `InteractViewModel.refreshCapacity` and collected outside the screen's arm (`capacityForCard`, `CIRISApp.kt:2600`), so the route walker sees no call from `Screen.HealthReputation` |
| `coherence_standing:{cohort}` for a named cohort | — | CIRISLensCore | **missing** — no route on either host |
| `manifold_conformity:{cohort}` for a named cohort | — | CIRISLensCore | **missing** |
| the owner's own stance on capacity analysis | `GET /v1/self/consent/capacity-analysis` | CIRISServer `src/capacity_consent.rs` | live at v0.7.5 (`{scope, for_key, stance, row}`); setup and the Data screen read it (`api/CapacityConsent.kt`); **not called by this page** |
| whether a score was withheld for want of a live `analyze:capacity` grant | — | CIRISAgent | **missing** — the answer does not say. **CIRISAgent#1219** |
| the factors' range | — | CIRISLensCore | CC 3.1.8.1 now states it (signed, over [−1, 1]); CSD-004 §3 carries the row |

The node's own read at the same path, with an attester on every row, was live
at 0.5.217 (CSD-004 §3) and is not served at v0.7.5: `routes.tsv` lists no
such route and `src/system_data.rs:350-365` mounts none, though
`src/scorer.rs:78` still names it in a comment. A 0.6 read is pending
(CIRISServer).

## 4. Flow (how)

Sign in on a node with an AI assistant and open More › Decisions › Health &
Reputation.

```yaml
expect:
  state: populated
  visible: [screen_health_reputation, card_capacity_composite, "proposed:chip_health_reputation_provenance"]
  count: {of: "factor_row_*", eq: 5}
```

Under the grid of circles (test mode, `CIRIS_VARIANT_SHELL=circles`), open the
same page from Local community and then from Everyone.

```yaml
expect:
  visible: [txt_capacity_not_per_circle]
```

The page says, wherever it is opened, that the number is not the circle's. The
assertion this CSD exists for — two circles, two standings,
`relation: {left: "coherence_standing:{cohort}", op: ne, …}` — cannot be
written: there is no second value to compare, because the page has no cohort
parameter at all (CIRISLensCore#25).

Before the first answer:

```yaml
expect:
  visible: [federation_capacity_warming_up]
  absent: ["proposed:chip_health_reputation_provenance"]
```

## 5. QA plan

**Platforms.** All five. Under the destinations shell the page is in one place;
the circle switch is a test of the grid variant only, and no existing flow
performs it.

**Not tested here.** Everything CSD-004 covers: the federation-attestations
sub-section, the `min_of` relation, the maturity note, the attester row. The
`relation` predicate itself, which `flow_spec.py` does not implement (CSD/3 §5).

## 6. Delta — card vs API vs CC

* **One page, no cohort.** The grid's Decisions tab is documented in
  `CirclesNav.kt` as "how the circle is doing … standing and health", and this
  page shows how the *agent* is doing, identically wherever it is opened.
  CC 4.3 rule 2 says a conduct record "is relative and positional, never a
  single global score"; CC 3.1.8.3 registers the two cohort-parameterised
  families that would make it relative. **Ask (CIRISLensCore, via
  CIRISServer):** serve `coherence_standing:{cohort}` and
  `manifold_conformity:{cohort}` for the cohort the person is standing in.
  **Ask (CIRISClient):** once one is served, pass the circle into the screen
  and name it on the card. Until then the page carries
  `txt_capacity_not_per_circle`, "One score for the AI assistant, the same in
  every circle", so a repeated identical page does not teach the person that
  the circles do not matter.
* **The pre-fetch factors are no longer the most flattering reading.** Five
  rows at 1.00 under a composite of "—" were drawn until `factorReading`
  (`HealthReputationScreen.kt:472-473`) guarded them: they now draw an em dash
  unless a fleet answer is held. The ask is done. What still draws a number from
  no answer is the hero, after a failed read (CSD-004, gap
  `composite-after-failure`).
* **Whose number it is.** The assistant says it in the answer's envelope,
  `metadata.scope` "both" or "local_fallback" (`routes/my_data.py:1408`,
  `:1449`), and the client drops the envelope's metadata (`CapacityApiResponse`,
  `CIRISApiClient.kt:18841-18845`). The chip guesses instead, and the Local
  figure is mostly the client's own blend (gaps `provenance-not-the-token`,
  `local-is-the-clients-blend`). **Ask (CIRISAgent):** put the provenance in
  `data`, where a reader of the reading meets it, rather than only in the
  envelope (CSD-004 §3.1).
* **CC 3.4.5's consent gate has no rendering.** "A subject that declines
  analysis cannot be scored. Its `capacity:composite` is undefined and MUST NOT
  be emitted." Undefined-because-unconsented and not-read-yet are different
  facts and the page draws neither. The node now serves the owner's own stance
  (`GET /v1/self/consent/capacity-analysis`, CIRISServer
  `src/capacity_consent.rs`), but a stance is not an answer about whether this
  score was withheld. **Ask (CIRISAgent):** distinguish them on the wire
  (CIRISAgent#1219). Note CC 3.4.5 ("Consent before scoring, and the read
  boundary") also says that "An agent may read the rows filed about it, never
  the composed outputs" is not a substrate read rule — so the fix is a
  distinct state, not a redaction.
* **CC guardrail for the neighbouring card.** Whatever CSD-039 eventually lists
  under "Everything I shared" must not let a subject withdraw these rows:
  CC 2.4.1.1's kept list forbids a named party to withdraw "a `capacity:*` or
  `detection:*` finding made by someone else", and says it contests a kept row
  by `reconsideration:{grounds}`, with standing at CC 4.5.5. This page is where
  a "contest this" affordance belongs.
* **Placement.** Decisions is the right place. The objection to three circles
  stands for the grid, where the page is placed in three circles' Decisions
  tabs while it does not vary by circle. Under the destinations shell (CSD-149
  §2.7) it is one row of More › Decisions and is opened in no circle, which is
  what this card asked for. This card used to cite CC 4.4.3.2.1 for the
  smallest cohort with a non-self scope; no such section exists at the pinned
  CIRISConstitution commit, so the citation is dropped.

### 6.1 Open questions

1. **Which circle is a standing asked for, when the page is opened in none?**
   Under the destinations shell the page has no circle to pass. A per-cohort
   standing needs the person to name the cohort, or the page to show one row
   per circle the person is in. Who decides: the client lead, with CSD-149's
   owner, once CIRISLensCore serves a per-cohort read (CIRISLensCore#25).
2. **Is the provenance the assistant's to state in `data`?** Today it is in the
   envelope only (§6). Who decides: CIRISAgent.
