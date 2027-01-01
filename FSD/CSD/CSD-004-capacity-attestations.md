# CSD-004 — Federation capacity attestations (Health & Reputation)

**CSD**: CSD-004 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: CIRISClient#45
**Shares**: `Screen.HealthReputation` (`ui/screens/HealthReputationScreen.kt`) and the surface id `health-reputation` with **CSD-044**, which declares the page and whose number the score is (§2.1)
**Flow**: tools/qa_runner/flows/capacity_attestations.yaml (CIRISAgent's; none in this repo)

> **A PROFILE DEMONSTRATION, NOT A SECOND COPY.** The canonical CSD-004 is
> CIRISAgent's, where `check_csd.py` and the flow file live. This shows what
> CSD/3 looks like filled in, on the CSD that needed every part of it. It must
> go upstream and be deleted here.

```yaml csd:stage
stage: building
owner: CIRISClient
```

**What blocks the next stage.** At CIRISServer v0.7.5 the node serves no
`GET /v1/my-data/capacity` of its own (§3): the one answer is the AI
assistant's, reached on the node's port, so the old question of which of two
hosts answered is settled for 0.6. What still blocks is upstream: no route
names an attester for the score (§2), and the assistant's own schema states a
range CC contradicts (§3.1).

## 1. Mission (why)

**A user sees live federation capacity attestations on Health & Reputation, not
a gate placeholder standing in for them.** The
distinction is the whole feature: a placeholder that looks like data is the
metric-dishonesty MDD's anti-Goodhart measures name. Serves **Incompleteness** —
show what is measured, and only what is measured.

## 2. Surface (what)

```yaml csd:surface
surface: health-reputation
screen: HealthReputation
```

No "reached from" column: `nav_map` derives the hop from the client's own tag
rules, and the checker refuses this block if that route does not exist. Under
CSD-149's destinations shell, which every person's app draws (0.6.16 and
later), it is `destination_more -> nav_more_decisions ->
nav_epistemic_health_reputation`: More › Decisions holds several rows, an
agent-only one drawn only with an AI assistant (the rows are
`ShellDestination.kt`'s `MORE_DECISIONS`, filtered by `ShellEntry.cards`), so
the chain ends on the row, not on the place. The
page itself is offered with or without an assistant. (The deleted grid reached
it from three circles' Decisions tabs, CSD-044 §2, until CIRISClient#547.)

```yaml csd:shows
registry_sha256: 2143184473b97c5f807422276788a54a78a41798e68b720decd4dea968e125da
fields:
  - ceg: capacity:core_identity
    use: display-only
    type: float
    range: unconfirmed
    example: 0.82
    renders: "Core identity — 0.82"
    tag: factor_row_c
    blocked_by: [CIRISServer#659, CIRISLensCore#25]
  - ceg: capacity:integrity
    use: display-only
    type: float
    range: unconfirmed
    example: 0.91
    renders: "Integrity — 0.91"
    tag: factor_row_i_int
    blocked_by: [CIRISServer#659, CIRISLensCore#25]
  - ceg: capacity:resilience
    use: display-only
    type: float
    range: unconfirmed
    example: 0.77
    renders: "Resilience — 0.77"
    tag: factor_row_r
    blocked_by: [CIRISServer#659, CIRISLensCore#25]
  - ceg: capacity:incompleteness_awareness
    use: display-only
    type: float
    range: unconfirmed
    example: 0.68
    renders: "Incompleteness awareness — 0.68"
    tag: factor_row_i_inc
    blocked_by: [CIRISServer#659, CIRISLensCore#25]
  - ceg: capacity:sustained_coherence
    use: display-only
    type: float
    range: unconfirmed
    example: 0.74
    renders: "Sustained coherence — 0.74"
    tag: factor_row_s
    blocked_by: [CIRISServer#659, CIRISLensCore#25]
  - ceg: capacity:composite
    use: display-only
    type: float
    range: unconfirmed
    example: 0.68
    renders: "𝒞_CIRIS — 0.68 (lowest factor: incompleteness awareness)"
    tag: card_capacity_composite
    assert:
      relation:
        left: capacity:composite
        op: min_of
        of: [capacity:core_identity, capacity:integrity, capacity:resilience,
             capacity:incompleteness_awareness, capacity:sustained_coherence]
    blocked_by: [CIRISServer#659, CIRISLensCore#25]
  - ceg: x_private:attesting_key_id
    use: display-only
    type: string
    example: "wa-lens-7f3c9a"
    renders: "Attested by wa-lens-7f3c9a. Not modelled: no route serves an attester at CIRISServer v0.7.5 (section 3)"
    tag: "proposed:text_capacity_attested_by"
```

**The composite example is `0.68` — equal to the lowest factor, not their mean of
`0.784`.** The registry states the relationship outright (`capacity:composite` is
*"𝒞_CIRIS — the minimum over the five factors; anti-Goodhart unity-of-virtues"*),
so a rendering that averages misstates the Constitution rather than merely
looking wrong. The examples are chosen so that such a rendering is visibly wrong
against this table, and §4 asserts it rather than trusting the reader.

**Nothing on either side enforces the minimum.** The screen renders the
composite straight from the wire (`CapacityReading.Scored`) and computes
nothing; the assistant's field is documented as *"Aggregate fleet
CIRIS score in `[0, 1]`"* (`routes/my_data.py:165`) with no min claim, and it
relays the lens's number. So the `relation` above is a claim about the
**vocabulary** that no implementation checks — which is exactly what CSD/3 §3
says the predicate is for, and exactly why it has never run.

**`range: unconfirmed` stays, and the client's `[0,1]` is not a substitute.**
The registry gives each family a symbol (`C`, `I_int`, `R`, `I_inc`, `S`) and a
`signed` polarity, not bounds. CC 3.1.8.1 at the pinned commit now says more:
the factors are "polarity-`signed` over [−1, 1]", and the composite's
"polarity and range are unchanged (`signed`, [−1, 1])". The assistant's schema
says a factor is "in [0, 1]" (`routes/my_data.py:129`). The model and another
source disagree, so this card cites CC and records the assistant's bound for
the CIRISConstitution owner (§6.2) rather than pick one into the table. The
client draws every value as it was sent, a negative one too, the half CC says
carries the warning (`scoreWord`, `CapacityReading.kt`); only the chat's cell
drawing clamps its own copy (`CellVizState.sanitized()`).

**`attesting_key_id` is `x_private:` and required, not decorative.** All six
`capacity:*` families carry `no-self-emit (attesting_key_id != attested_key_id)`
at **CC 3.4.5** — a node cannot attest its own capacity. A score with no visible
attester invites exactly the reading the Constitution forbids. It is `x_private:`
because the registry names the *rule* and not a family for the key itself.

**It is blocked upstream now.** At ciris-server 0.5.217 the node's capacity
read put `attesting_key_id` on every row, and its module doc gave this CSD's
own reason for it (`src/capacity_read.rs:16-19`, as recorded then). At
CIRISServer v0.7.5 there is no such module and no such route (§3), and the
assistant's answer is the lens's score for a template, which names no attester
at all. `text_capacity_attested_by` is 0.6: pending
(CIRISServer), and it is not in this card's model.

```yaml csd:states
idle:      {tag: "proposed:state_health_reputation_reading__idle", renders: "nothing asked yet: with an AI assistant the first read goes out at once, so this is the frame before it"}
loading:   {tag: state_health_reputation_reading__loading, renders: "the card frame with a progress affordance: asked, no answer yet — NOT the empty sentence, and not a claim that any detector is warming up"}
error:     {tag: federation_capacity_error, renders: "No answer arrived: the assistant did not answer, or its answer could not be read; and Try again. Never a number in the hero, never a category"}
populated: {tag: federation_capacity_live, renders: "the lens's reading for the template the answer names (its agent_name, by that name; not always this assistant's own, section 3.1): the composite, its category and the five factors, each as sent"}
unknown:   {tag: state_health_reputation_reading__unknown, renders: "the assistant answered without a reading of the lens: no composite, no factors, no category; only this assistant's own score (CSD-044)"}
refused:   {tag: state_health_reputation_reading__refused, renders: "the assistant would not answer without a valid session: the sign-in sentence (auth.not_signed_in, or auth.session_expired when a session was sent), and Try again"}
empty:     {renders: "not a state of this card: the assistant has no 'not scored' answer. Without a reading of the lens it sends its own score (unknown), and when the lens omits a number it sends a default (section 3.1)"}
```

**"We could not ask" is not "there is no reading of the lens".** `error` is the
app's one sentence for a read that got no answer, `refused` its sentence for a
no, and `unknown` says that there is no reading from the scoring service and
that the assistant sent only its own score. Not that the service was silent: the
assistant sends the same when the service answered with anything but a 200
(§3.1). In none of the three does the hero hold a number, and the page works
none out: until this was mended the client drew its own blend of the
assistant's service health there. `loading` is "asked, no answer yet" and says
nothing about any detector. `idle` draws no body; the block's root carries the
word.

**A read that gave no score can be asked for again.** `error` says to try
refreshing, the page has no refresh, and the next timed read can be 15 minutes
away. So `error` and `refused` draw Try again, which asks at once and draws
`loading` while the read is out. The page is dark in both appearances, and every
word on it takes the dark ground's ink: on a light appearance the reason was
near-black on near-black.

**With no AI assistant nothing is asked** (`refreshCapacity` returns in node
mode), so the page draws one line instead of the hero, the factors and the
block: this device has no AI assistant, so there is nothing to score
(`txt_health_reputation_no_assistant`). While the mode is not probed it draws
the block, because "not known" is not "none".

### 2.1 The reading as a function of its inputs (CSD/5)

**One screen, two cards.** `HealthReputationScreen.kt` draws one screen, and two
cards share its surface id (`CSD5_GUIDE.md`, Step 1: each card declares only
the instances it draws, and no tag is derived by both). This card declares the
reading. CSD-044 declares the page, the not-per-circle sentence, and the two
things on the page that say whose number the score is (the provenance chip and
this assistant's own local score). Both cards declare the one question the page
asks in the same way, so the two models agree on every answer.

**Read from source, not observed.** What follows is read from CIRISServer
v0.7.5 (`d8beb4f`), CIRISAgent v3.0.13 and this client. Nothing here was
observed on a node for this pass.

**The reading reads `mode` and no circle.** The probed `ClientMode` is the one
answer to whether an AI assistant is loaded (AGENTS.md): with one the read is
asked, and with none there is nothing to score, so nothing is asked and one
line says so. No route answers anything per circle (CSD-044 §3).

```yaml csd:inputs
context: [mode]
reads:
  # GET /v1/my-data/capacity?scope=both with the session's bearer (getCapacity, CIRISApiClient.kt:15916-15997), asked
  # by the app's view model when polling starts and every 15 min after (InteractViewModel.startCapacityRefresh,
  # :814-826), and never in node mode (refreshCapacity returns at :873-876). CIRISServer v0.7.5 does not serve the path
  # (python/ciris_server/routes.tsv; src/system_data.rs:350-365); a node with a folded assistant passes it to the
  # assistant (src/compose.rs:1612-1626), which answers it (CIRISAgent v3.0.13 routes/my_data.py:1246-1451). The app
  # sends it to the node's port only, and with an assistant installed it refuses a node that does not name
  # node:forwards-agent-routes (NodeRoutes.baseFor and NodeRoutes.gate, platform/NodeRoutes.kt).
  #   scored  200, envelope `metadata.scope` "both": the lens's reading for one template, the one `agent_name` names
  #           (:1425; not always this assistant's, section 3.1), its composite, fragility index, category and five
  #           factors, with this assistant's own `local_score` beside it (:1416-1451).
  #   local   200, envelope `metadata.scope` "local_fallback": the assistant got no reading of the lens, which was
  #           silent or answered with anything but a 200 (:1225-1230, :1232-1243; caught at :1366-1377); the answer does
  #           not say which. It sent its own score in every slot of the fleet shape, five factors of one scalar at
  #           confidence "low", fragility 0.0 (:1380-1412).
  #   denied  401 `{"detail": "Missing authentication token"}` or `"Invalid or expired token"` (auth.py:20-28 and
  #           :170-176), after the app's one renewal (SessionRetry). A sentence and no reason id, so it is not named
  #           `refused` here and nothing is keyed on it.
  # A 5xx (the 502 of a lens answer the assistant cannot parse, :1435-1440; the 503 of an auth service that is not up,
  # auth.py:38-46), a 404, a timeout, a body that does not decode and a 200 without a composite and five factors (the
  # client's CapacityPayloadUnrecognised, which raises rather than read a zero) are `failed`: the assistant serves the
  # route, so a 404 with an assistant loaded is not a fact this card can name. The 400 of a bad scope (:1292-1296) is
  # not sent: the client always asks for `both`.
  capacity:
    via: {verb: GET, path: /v1/my-data/capacity}
    of: []
    carries:
      kind:    {type: enum, values: [scored, local, denied]}
      # The lens's index is over 1.2, the line at which the screen draws it (CompositeScoreHero). The assistant says
      # the index is unbounded and names no line (routes/my_data.py:166): 1.2 is the client's own (section 6.2).
      fragile: {type: bool, facet: data}
    where:
      # Only the lens's reading has an index: the fallback sends 0.0 (:1387) and a 401 has no body.
      - "capacity.kind = scored or not capacity.fragile"
defs:
  with_assistant: "mode = agent"
  fleet_read:     "capacity = ok and capacity.kind = scored"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/HealthReputationScreen.kt
instances:
  # With no AI assistant there is nothing to score: one line says so, where the reading would be
  # (surfaces.health_reputation.no_assistant).
  - {id: no_assistant, primitive: FieldRow, present: "mode = node"}
  # The hero: the composite the lens sent, and its category.
  - {id: hero, primitive: CardShell, present: with_assistant, was: card_capacity_composite}
  - {id: composite, primitive: Metric, of: capacity, present: with_assistant, shown: fleet_read}
  - {id: category, primitive: Chip, of: capacity, present: fleet_read}
  - {id: fragility, primitive: FieldRow, of: capacity, present: "fleet_read and capacity.fragile", was: txt_fragility_elevated}
  # The five factors of CC 3.1.8.1, one row each; a row's value only from the lens's reading.
  - {id: factor, primitive: ItemRow, per: factor, present: with_assistant, was: [factor_row_c, factor_row_i_int, factor_row_r, factor_row_i_inc, factor_row_s]}
  - {id: factor_value, primitive: Metric, of: capacity, per: factor, present: with_assistant, shown: fleet_read, was: [factor_value_c, factor_value_i_int, factor_value_r, factor_value_i_inc, factor_value_s]}
  # The sigma-maturity note: fixed words, drawn whatever the answer.
  - {id: maturity, primitive: CardShell, was: card_capacity_maturity}
  # The attestations section, and its block: one block for the one read.
  - {id: attestations, primitive: CardShell, present: with_assistant, was: card_federation_capacity_attestations}
  - id: reading
    primitive: StateBlock
    of: capacity
    present: with_assistant
    states:
      idle:      "capacity = idle"
      loading:   "capacity = pending"
      error:     "capacity = failed"
      populated: fleet_read
      unknown:   "capacity = ok and capacity.kind = local"
      refused:   "capacity = ok and capacity.kind = denied"
    was: {populated: federation_capacity_live, error: [federation_capacity_error, federation_capacity_not_on_this_node]}
    was_why: "ReadFailureBlock has a second tag, for a route the device does not serve. The assistant serves this one, so a 404 is a read that failed (ReadFailure.servedEverywhere) and the second tag is never drawn"
```

```yaml csd:acts
acts:
  # The app asks when polling starts, when the probe finds an AI assistant and no answer is held
  # (askCapacityUnlessHeld), and again every 15 min (InteractViewModel.startCapacityRefresh); none is a control, and no
  # tag is drawn for any. CSD-044 writes the same two asks as provenance_load and
  # provenance_poll; the names differ only so that the two cards derive no tag in common.
  - {id: entry, present: "with_assistant and capacity = idle", effect: [{ask: capacity}]}
  - {id: poll, present: "capacity in [ok, failed]", effect: [{ask: capacity}]}
  # Try again, inside the block when the score was not read: the one ask a person makes. It goes out at once, by the same
  # askCapacityUnlessHeld, which drops the last failure first, so the block is loading until the answer.
  - {id: retry, present: "capacity = failed or (capacity = ok and capacity.kind = denied)", effect: [{ask: capacity}]}
  # Read the full spec: opens the published scoring page in the browser, and the person leaves the app.
  - {id: spec, effect: [{leave: true}], was: btn_capacity_full_spec}
```

`check_csd5.py` walks this card's states and finds no law broken and no dead
end: the spec link is drawn in every state, and with an AI assistant there is
always a next read.

**Where the two laws it leans on come from.** L3 and L4, the honest zero and
number, are carried from CIRISConstitution in part: a fact whose `provenance`
(`manifests/choice_item.cddl`) or `kind` (`manifests/view.cddl`) is `not_sent`
is not a value. The other half, which state follows a read's outcome (error,
loading, empty only when answered), has no CC source: a read's transport
outcome is the client's (`CSD5_GUIDE.md`, "The laws, by where each comes
from"). The composite, the five factors and the category are drawn only from
the lens's reading; nothing on this card stands in for one.

**What the model does not follow** (`CSD5.md` §6). Time: the 15 minutes between
two reads. The read is the app's, not the page's: the view model starts it when
polling starts after sign-in (`InteractViewModel.startPolling`, `:791-805`) and
keeps it while the app runs, so the page can open on any of its states. An answer
belongs to its device and its session: a switch to another device and a sign-out
let go of it. Asking again drops the answer first, so between two answers the
model draws loading; the code does so for a person's Try again, but keeps the
last answer for a timed read, and there the code is right (gap
`poll-keeps-answer`; §6.2). More than one factor: a `per:`
instance is checked for one, and the key in the tag keeps the five apart. The
numbers themselves, their format and the words.

**Tags.** This card renames nothing in the Kotlin; `was:` records what the
screen has today.

| today (`HealthReputationScreen.kt`) | derived |
|---|---|
| `card_capacity_composite` | `card_health_reputation_hero` |
| `txt_fragility_elevated` | `txt_health_reputation_fragility` |
| `factor_row_c`, `factor_row_i_int`, `factor_row_r`, `factor_row_i_inc`, `factor_row_s` | `row_health_reputation_factor.<factor>` |
| `factor_value_c`, `factor_value_i_int`, `factor_value_r`, `factor_value_i_inc`, `factor_value_s` | `stat_health_reputation_factor_value.<factor>` |
| `card_capacity_maturity` | `card_health_reputation_maturity` |
| `card_federation_capacity_attestations` | `card_health_reputation_attestations` |
| `federation_capacity_error` | `state_health_reputation_reading__error` |
| `federation_capacity_live` | `state_health_reputation_reading__populated` |
| `btn_capacity_full_spec` | `btn_health_reputation_spec` |

Drawn under their derived names: the block's root
`state_health_reputation_reading`, with the state as its text, and its
`__loading`, `__unknown` and `__refused` bodies;
`stat_health_reputation_composite` (the hero's number, an em dash unless the
lens's reading is held); `chip_health_reputation_category` (the header pill, drawn
only with that reading); `btn_health_reputation_retry`; and
`txt_health_reputation_no_assistant`. Not in the Kotlin: a body for `idle`.
`entry` and `poll` are not controls and draw nothing. The
other four tags of the file, `screen_health_reputation`,
`txt_capacity_not_per_circle`, `chip_health_reputation_provenance` and
`stat_health_reputation_local`, are CSD-044's. A rename touches CIRISAgent's
flow `tools/qa_runner/flows/capacity_attestations.yaml`, which asserts
`card_federation_capacity_attestations` and `federation_capacity_live`.

**A pointer, not a draft.** The gate asks every card that names
`HealthReputationScreen.kt` to account for each tag of the file that carries the
surface word, and three of CSD-044's carry it: the screen's root, its provenance
chip and its local score. A claim here as well would give one tag two owners.
The plain `csd5-draft` fence below is not read by the gate as a block; it names
the three only so that this card's check knows where they are declared.

```yaml csd5-draft
# Not a block of this card and not a draft of one. CSD-044 declares all three, the screen's root as its `page`
# (card_health_reputation_page).
instances:
  - {id: screen_health_reputation, declared_by: CSD-044}
  - {id: provenance, declared_by: CSD-044}
  - {id: local, declared_by: CSD-044}
```

```yaml csd:code_gaps
- id: poll-keeps-answer
  card: 'the 15 min read is an `ask`, and the model''s `ask` drops the old answer first (CSD/5 L3): as modelled the block is loading and the numbers are em dashes on every timed read'
  code: 'the timed read keeps the last answer while it is out. The code is right for a timed read; the model, as this card writes the read with `ask`, cannot say so; registry draft 8 has `reask` for a read that keeps what it holds, and this card is not rewritten to it yet (CSD5 section 6, asked in CIRISConstitution#284). Build the code''s behaviour, not the flicker'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/InteractViewModel.kt
  open_while: 'refreshCapacity\(\)\s+delay\(15 \* 60_000L\)'
```

## 3. Contracts (who)

Read from source for this pass: CIRISServer v0.7.5 (`d8beb4f`) and CIRISAgent
v3.0.13. Nothing here was observed on a node. The 0.5 row is this card's
earlier reading at ciris-server 0.5.217; the server checkout read for this
pass holds v0.7.5 only, so it was not read again.

| value | endpoint | owner | state |
|---|---|---|---|
| the five factors, a composite, fragility, category, this assistant's own `local_score`, and the provenance (`metadata.scope`) | `GET /v1/my-data/capacity?scope=both` | CIRISAgent v3.0.13 `routes/my_data.py:1246-1451` (models `:126-179`), reached on the node's port: CIRISServer v0.7.5 passes every route it does not serve to its folded assistant (`src/compose.rs:1612-1626`) | **live with an AI assistant**; read by `getCapacity` (`CIRISApiClient.kt:15916-15997`), asked by `InteractViewModel.refreshCapacity` (`:868-930`), never in node mode |
| the trust level, which this page does not draw | `GET /v1/agent/verify-status`, `GET /v1/system/verify-status`, `GET /v1/setup/verify-status` | CSD-052, CSD-010 | **not called by this page**. The route check comes into `InteractViewModel` by Try again (`askCapacityUnlessHeld`) and follows the trust reader that class holds (`trustPoll`) |
| capacity rows by subject, each with its attester | `GET /v1/my-data/capacity` | CIRISServer `src/system_data.rs:390`, `src/capacity_read.rs` (#580), at 0.5.217 | **removed** at v0.7.5: `python/ciris_server/routes.tsv` lists no such route, `src/system_data.rs:350-365` mounts none, and `src/scorer.rs:78` names it only in a comment. With no assistant the node answers a bare 404. 0.6: pending (CIRISServer) |
| the range | — | CIRISLensCore | stated by CC 3.1.8.1 (signed, over [−1, 1]); the assistant's schema says [0, 1] (`routes/my_data.py:129`, `:165`); the registry carries polarity only |

### 3.1 One path, one owner on 0.6, and what its answer cannot say

At 0.5.217 the path had two owners with two incompatible payloads: the node's
attester rows and the assistant's score (as recorded then). At v0.7.5 the node
serves no such route, so with an AI assistant the only answer is the
assistant's, and with none the read is not asked.

`CIRISApiClient.getCapacity()` (`:15916`) parses the assistant's shape:
`data.factors.C.score`, `data.composite_score`, `data.fragility_index`,
`data.local_score`. **The parse raises on a payload it does not recognise**
(`CapacityPayloadUnrecognised`, CIRISServer#659) rather than defaulting five
factors and a composite to zero. A missing fragility index or category stays
missing, and the page draws no line and no chip for it; the assistant's
schema makes both required, so its answers always carry them. CSD/3 §3 states
the rule in one line:
*"`number` refuses a non-numeric text rather than reading 0. Reading a missing
value as a zero is a score where there is none."* `0.00` on an anti-Goodhart
capacity screen is not a neutral default — it is the worst score the scale
has, presented as live federation data. This is the wheels-placeholder rule
from `AGENTS.md`: the placeholder RAISES, and must never be made to return a
value instead.

**The assistant breaks the same rule one hop up.** When the lens's payload
lacks a composite, a fragility index or a category, the assistant sends 0.0,
0.0 and "moderate" (`routes/my_data.py:1426-1428`), and the client cannot tell
a defaulted zero from a reading. CC 3.1.8.1: "a factor with no live score makes
the composite **undefined**, not zero, and it MUST NOT be emitted."

**The template is not always this assistant's.** The route asks the lens about
`essential_config.agent_name` (`routes/my_data.py:1303-1311`), a field that
`EssentialConfig` does not have (`schemas/config/essential.py:216-251` at
3.1.1, extra fields forbidden), and falls back to "Ally". So an assistant made
from Scout or Sage is answered with Ally's score, and the answer names Ally
(3.1.1's route, run in-process). The page draws the name the answer gives, and
does not call the score that of this assistant's own template.

**The fallback wears the fleet's shape.** When the lens does not answer, or
answers with anything but a 200 (`_fetch_capacity_from_lens` raises for either,
`:1225-1243`), the assistant sends its own score in every slot
(`routes/my_data.py:1380-1412`), the shape its own comment on the local answer
gives a reason for: "The factor slots carry the same scalar for client-shape
compatibility" (`:1318-1322`). Five factors of one scalar, the composite the
same scalar. Only the envelope says so,
`metadata.scope: "local_fallback"` (`:1408`), and the client reads it there
(`capacityReading`, `CapacityReading.kt`): the fallback is `unknown`, with no
composite, no factor and no category. An answer that names neither scope is no
reading at all (`error`).

**The refusal has no id.** The assistant's 401 is FastAPI's
`{"detail": "<sentence>"}` (`auth.py:24-25`, `:173-174`, `:183-184`): no reason
id, so this card names it `denied` and keys nothing on it.

**Asks:**
* **CIRISAgent** — (1) a reason id on the 401s; (2) the fallback in a shape of
  its own, or its provenance inside `data`, so a reader of the reading meets
  it; (3) no defaulted composite, fragility or category: a lens payload without
  them is undefined, and says so; (4) the template of the assistant that is
  asked, in place of a field that does not exist; (5) in the fallback, whether
  the lens was silent or answered no.
* **CIRISServer** — a 0.6 capacity read with an attester on every row, or a
  word that there will be none; and the stale comment at `src/scorer.rs:78`.
* **CIRISLensCore** — the range in the lens's own contract (§2).
* **CIRISConstitution** — the range: CC says signed over [−1, 1], the assistant
  says [0, 1] (§6.2).

## 4. Flow (how)

The flow embedded upstream asserts only that the card and
`federation_capacity_live` are on screen. **The full flow**, using the tags the
build serves:

```yaml
expect:
  state: populated
  count: {of: "factor_row_*", eq: 5}
  each:  {of: "factor_row_*", number: {min: 0.0, max: 1.0}}   # bounds pending §3
  relation: {left: capacity:composite, op: min_of,
             of: [capacity:core_identity, capacity:integrity, capacity:resilience,
                  capacity:incompleteness_awareness, capacity:sustained_coherence]}
  visible: [federation_capacity_live]
```

Against a fresh node it returns

    [FAIL] expect: 'federation_capacity_live' is not on screen

and that is correct: `card_federation_capacity_attestations` is present and the
live marker is not. A gate placeholder would satisfy the card tag alone; this
flow distinguishes a rendered card from live data. (Recorded from an earlier
run; not run for this pass.)

Against an assistant whose lens does not answer the flow is red too, and that is
right: the block is `unknown`, the live marker is not drawn, and the hero and
the five rows hold em dashes. Drawn as the fleet's, the fallback would pass: five
rows of one scalar, which is trivially the minimum of itself.

**Why no step asserts against zeroes.** A screen of zeroes would go
**green**: five `factor_row_*` elements, five numbers in
`[0.0, 1.0]`, a composite that is trivially the minimum of five zeroes, and
`federation_capacity_live` on screen. Every predicate passes on a screen showing
a score nobody attested. `each: {number: {min: 0.0}}` cannot express "and not
all of them zero", and adding `relation: {left: capacity:composite, op: gt,
right: 0}` would be asserting that a real low score is a failure. **The
assertion this needs is on the parse, not on the pixels** (§3.1).

## 5. QA plan

**Platforms.** All five. The hop is derived and identical on each.

**Acceptance — functional**
1. A person sees capacity attestations that are live data, not a gate.
2. The composite is legibly the **minimum** of the five, not a blend.
3. "No answer yet", "we could not ask", "there is no reading of the lens" and
   "you are not signed in" are visibly different.
4. Who attested is on screen.
5. With no AI assistant the page says there is none, and draws no score.
6. After a read that gave none, Try again asks at once, and why there was none
   can be read on a light appearance too.

**Untested and must be established**
* **The numbers themselves, on a device.** `HealthReputationPageTest` compares
  what is drawn with the read for the assistant's two bodies; no run against a
  real lens does.
* **The range** (§2). Until CIRISLensCore states it, the `each: number` bounds
  above are a placeholder and no assertion may depend on them.
* **Acceptance 2.** Nothing computes the minimum on either side (§2), so the
  `relation` predicate has never had a true implementation to check.
* **Acceptance 4.** No route serves an attester at v0.7.5 (§2).
* **The min relationship, on the current client.** Expressible in CSD/3 §3 and
  implemented in this repo's runner; not in CIRISAgent's, which is where the
  canonical flow runs.

## Review — identity group

* The route map reaches the read from `Screen.HealthReputation` by Try again
  alone. The numbers come from
  `InteractViewModel.refreshCapacity` → `getCapacity` → `GET $baseUrl/v1/my-data/capacity?scope=both`
  (the assistant's route, `routes/my_data.py:1246-1254`), run on a 15-minute
  loop and skipped in node mode, and read here through `capacity` collected
  outside the arm (`capacityForCard`, `CIRISApp.kt`). The checker cannot see
  a flow collected outside a screen's arm; this card's routes are cited in §3
  and the closure's blind spot is recorded, not papered over.
* Never fetched, and now gone: the node's own `/v1/my-data/capacity` with
  attester rows per subject (0.5.217). At v0.7.5 a node with no assistant has
  no source for this card at all.

## 6. Delta — card vs code vs CC

### 6.1 What the code does today

What this card says, but for one thing: a timed read keeps the last answer drawn,
which the model cannot say (gap `poll-keeps-answer`). The page draws a number, a
category or a fragility line only from the lens's reading that is held, and the
assistant's own score only from an answer.

### 6.2 Open questions

1. **The range.** CC 3.1.8.1 says signed over [−1, 1]; the assistant's schema
   says [0, 1]; the client draws what was sent. Who decides: the CIRISConstitution
   owner, told of the assistant's bound; until CC moves the card cites CC.
2. **The fragility line.** The screen draws the index only over 1.2, a line no
   source names; the assistant calls the index unbounded. Should the index be
   drawn whenever the lens sends one? Who decides: the client lead, with
   CIRISLensCore for what the index means.
3. **What a timed read leaves on screen while it is out.** The model, as this
   card writes the read, drops the answer; the code keeps it (gap
   `poll-keeps-answer`). **Closed for the grammar** (registry draft 8,
   CIRISConstitution#284): `reask` asks again and keeps what the read holds.
   This card is not rewritten to it yet.
4. **The attester on 0.6.** Whether a 0.6 node will serve the assistant's
   capacity with an attester per row, or the attester will come from the lens's
   own answer. Who decides: CIRISServer, with CIRISLensCore.
