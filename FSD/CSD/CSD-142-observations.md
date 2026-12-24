# CSD-142 — Observations (a notice others can support, rebut or ask to clarify)

**CSD**: CSD-142 · **Standard**: CSD/3 (`CSD.md`); a CSD5 draft in §2.1, walked by `check_csd5_drafts.py` · **Origin**: the owner's request (2026-11-10) to fill the card set with the NodeCore and Registry screens
**Reads with**: CSD-065 (Moderation: a formal allegation, which this is not), CSD-143 (Drafts: a private observation before it is shared), CSD-135 (Feeds), CSD-141 (Events: the same draft form for another kind)
**Sources read**: first written against CIRISNodeCore `feat-scale-model-v0.7-fountain` @ `93b94e0` (`SCHEMA.md` §4.20–§4.21, `src/payloads/notification.rs`, `src/payloads/notification_response.rs`) and CIRISServer `origin/main` @ `7af5d4eb`. Re-read on 2026-12-21 against CIRISServer v0.7.5 (`d8beb4f`), CIRISAgent 3.0.13, CIRISConstitution at this repo's pin (`6fb9daef`; the vendored registry says `1.0-rc24`), CIRISNodeCore `main` @ `6d6a4ac` (2026-12-08; `SCHEMA.md`, `src/ingest.rs`, `src/compose.rs`, `src/python.rs` and both payload files are byte-identical there and at `93b94e0`, so the lines cited below read the same at both) and this repo's `client/`. CIRISServer v0.7.5 does not depend on NodeCore, so no server lockfile names a NodeCore revision
**Flow**: unwritten. No route and no screen

```yaml csd:stage
stage: sketched
owner: CIRISClient
```

## 1. Mission (why)

**A person can post an observation about the world or about something they did,
and others can say they support it, rebut it, or ask for clarification, each with
a reason, without anyone making an accusation.**

NodeCore's `notification` is "peer-to-peer fire-and-forget update about the
environment or the results of an action" (`SCHEMA.md:737-738`), and its
`notification_response` is a peer's `support`, `rebut` or `clarify` with a
required rationale: "peers concur with or dispute an observation without
escalating to a §4.11 `moderation_event` formal accusation" (`SCHEMA.md:772-776`).

Falsifiable:

* **A response is never a verdict.** The card shows the counts of each stance
  and the reasons, and draws no "true" or "false" from them. NodeCore says
  "aggregation is consumer-policy" (`SCHEMA.md:797-798`) and defines none, so the
  card counts and does not weigh. The three counts are the node's: where an
  answer carries none, none is drawn, never a zero.
* **Rebut is not report.** Rebutting an observation sends a
  `notification_response`; reporting it is CSD-065's flow and a different row.
  The two buttons are apart and named differently, because confusing a
  disagreement with an allegation is the error §4.21 exists to prevent.
* **An anomaly is marked as one.** The `anomaly` category "MAY require
  witness-set at consumer policy" (`notification.rs:26-27`); the card labels it
  "Anomaly" and does not hide it, and it states no witness rule the node has not
  sent.
* An expired observation (`expires_at` past) is shown greyed with "No longer
  current (expired 3 Nov)", not removed.
* **An observation or a response marked as made or changed by AI says so.** An
  AI assistant reporting "the results of an action" is exactly what a
  `notification` carries. CC 3.4.14 R1 makes `content_class:generated` and
  `generated_modified` mandatory on any Contribution carrying content, text
  included, and R2 makes an AI assistant's content attested under a key whose
  `identity_type` contains `agent`; its conformance paragraph says "the client
  renders agent-versus-human origin from the signed envelope"
  (`part_3_the_namespace.md:3334-3344` at the pin). The page draws the marking
  where an observation or a response carries one, and never "Not AI" where it
  carries none. That is CC's rule winning in the card, as on CSD-135 and
  CSD-139, not a law of the gate: L10 is about Media, and this page draws none.
  NodeCore's two payloads carry no marking member (`NotificationPayload`,
  `notification.rs:43-60`; `NotificationResponsePayload`,
  `notification_response.rs:29-39`), so which member of an answer will carry it
  is not known (§6, question 6).

## 2. Surface (what)

No `csd:surface` block yet (CSD-108's precedent). A list of observations at a
circle, each opening to its responses. Where the page is placed under the
destinations shell is not ruled: CSD-149 names no place for it (§6, question 8).

```yaml
# csd:surface once the screen is declared in CIRISApp.kt
surface: observations
screen: Observations
```

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:notification_title
    use: display-only
    type: string
    example: "Reticulum transport degraded on eu-1 region"
    renders: "the row's title, with its category chip and the sender"
    tag: "proposed:row_observations_notice.<contribution_id>"
  - ceg: x_private:notification_author
    use: display-only
    type: string
    example: "key:7f21c0…"
    renders: "the sender, by CSD-135's rule for an author: 'You' where the key is the person's own, and never on an observation an AI assistant attested; else the name the node serves for the key; else 'someone you haven't named yet' (`mobile.person_unnamed`). Never the key"
    tag: "proposed:txt_observations_sender.<contribution_id>"
  - ceg: x_private:notification_category
    use: display-only
    type: "enum[environment,action_result,state_change,anomaly]"
    example: "environment"
    renders: "'About the world' · 'Something I did' · 'My state changed' · 'Anomaly'. An operator-defined category (the `Custom` variant, notification.rs:28-30) is shown verbatim"
    tag: "proposed:chip_observations_category.<contribution_id>"
  - ceg: "content_class:{class}"
    bind: {class: generated}
    use: display-only
    type: "enum[generated,generated_modified]"
    example: "generated"
    renders: "a chip on the row of an observation marked as made or changed by AI: 'Made with AI' for `content_class:generated`, 'Changed with AI' for `content_class:generated_modified`, and the first also for an observation attested under an AI assistant's key, one whose `identity_type` contains `agent` (CC 3.4.14 R1 and R2). An observation with no marking draws no chip and never says 'Not AI'. The words are CSD-135's proposal and no key holds them yet"
    tag: "proposed:chip_observations_ai_origin.<contribution_id>"
  - ceg: x_private:notification_context
    use: display-only
    type: string
    example: "Packet loss climbing past 30%…"
    renders: "the observation's text, in full on the detail view"
    tag: "proposed:txt_observations_context"
  - ceg: x_private:notification_subject_ref
    use: display-only
    type: string
    example: "edge_node_eu_1"
    renders: "'About: edge_node_eu_1', verbatim. It is a free-form reference (SCHEMA.md:760); the card links it only when it is a contribution id this node holds"
    tag: "proposed:txt_observations_subject"
  - ceg: x_private:notification_evidence
    use: display-only
    type: "list[string]"
    example: ["trace_01HX…", "trace_01HY…"]
    renders: "one row per evidence reference, verbatim"
    tag: "proposed:txt_observations_evidence.<n>"
  - ceg: x_private:notification_expires_at
    use: display-only
    type: timestamp
    example: "2026-11-16T00:00:00Z"
    renders: "'Current until 16 Nov'; past it, the row is greyed with 'No longer current (expired 16 Nov)'"
    tag: "proposed:txt_observations_expires.<contribution_id>"
  - ceg: x_private:notification_stance_count
    use: display-only
    type: unconfirmed
    example: "3 support · 1 rebut · 2 ask to clarify"
    renders: "three counts, never combined into a score, from the node's answer; where the answer carries none, none is drawn (never a zero)"
    tag: "proposed:stat_observations_stance.<stance>"
  - ceg: x_private:notification_response
    use: display-only
    type: unconfirmed
    example: "rebut · key:fc01… · 'Our probes in the same region show no loss.'"
    renders: "one Transcript row per response: the stance, who, when and the required rationale"
    tag: "proposed:msg_observations_response.<contribution_id>"
  - ceg: "content_class:{class}"
    bind: {class: generated}
    use: display-only
    type: "enum[generated,generated_modified]"
    example: "generated"
    renders: "the same chip on a response marked as made or changed by AI, by the observation's rule"
    tag: "proposed:chip_observations_response_ai_origin.<contribution_id>"
  - ceg: x_private:notification_response
    use: emit
    type: unconfirmed
    example: "clarify"
    renders: "three actions, Support · Rebut · Ask to clarify, each opening a field for the reason (required, SCHEMA.md:792) and optional evidence, sent from a ConfirmSheet naming the observation and the stance (drafted, not walked: whether a response has a way back NodeCore and CC answer differently, section 2.1). Report is a separate action that leaves for CSD-065"
    tag: "proposed:btn_observations_respond_support, proposed:btn_observations_respond_rebut, proposed:btn_observations_respond_clarify"
  - ceg: x_private:notification
    use: emit
    type: unconfirmed
    example: "environment · 'Water main burst on 5th Street'"
    renders: "Post an observation: title, text, category, optional subject and evidence, optional expiry; sent from a ConfirmSheet naming the circle it goes to"
    tag: "proposed:btn_observations_post"
```

**No registered family fits, and one must not be borrowed.** `notification` and
`notification_response` are Contribution `subject_kind`s in NodeCore
(`SCHEMA.md:218-219`), not dimensions, so every payload field is `x_private:`
(CSD-135 §2's finding); the AI marking is a registered family,
`content_class:{class}` (CC 3.3.12), bound as CSD-139 binds it. Three families
come close and none is this:

* the `observation:` stem has two leaves at the pin, `observation:reachability`
  and `observation:access_assumption`, and both are reserved first-person
  observations, signed by the observer about its own view
  (`attesting_key_id == attested_key_id`, registry `reserved_rule`, CC 3.1.9.4).
  A reachability probe and a witness's access assumption are not a person's
  notice to a circle;
* `contribution:{subject_kind}` (CC 3.1.9.3) is "a node's Contribution on a
  subject kind ... The node signs it under its own key, at federation scope".
  An observation is signed by the person who makes it, at a circle;
* `moderation:{allegation_type}` is deliberately not bound: binding it would
  draw a response as an allegation.

**CC and NodeCore disagree here, and the card does not pick.** CC's subject_kind
catalogue at the pin names neither kind, and CC 3.1.7 R1 and R2(b) say a row of
a family with no registry row is refused `namespace_family_unregistered`, and
that "a producer MUST NOT ship a dimension family this Part does not register"
(`part_3_the_namespace.md:665-677`). CC 3.5 also reads support, rebut and
clarify differently: "Refers-to-prior", "Contradicts-prior" and
"Clarifies-prior" are emergent from scores on the same dimension and object as
the prior row (`part_3_the_namespace.md:3353-3358`), not a stance in a payload of
a second kind. NodeCore defines the two kinds and names no dimension for either.
**CIRISConstitution** decides whether these kinds are registered and how a
response is written; **CIRISNodeCore** whether its payloads move (§6,
question 1). Either way each write puts down a row, a Contribution or a
score, so neither may say `row: null`, which is for a write that puts down
none (`FSD/CSD5.md` §5.1). CSD-108's `row: null` tombstone is not a precedent
here: whether that tombstone is a family row at all is the open half of
CIRISConstitution#165. Until a family is registered, both writes are held out
of the walk (section 2.1).

```yaml csd:states
populated: {tag: "proposed:state_observations_list", renders: "observations at this circle, in the order the node sent them, each with its stance counts where the node sent them"}
empty:     {tag: "proposed:state_observations_list__empty", renders: "'No observations shared at this circle.' Only on an answered empty list"}
loading:   {tag: "proposed:state_observations_list__loading", renders: "the frame with a progress affordance and no sentence"}
error:     {tag: "proposed:state_observations_list__error", renders: "'Could not read observations', in the words this device was sent where it sent any. A failed responses read under a drawn observation is `state_observations_responses__error`, never '0 support'"}
not_on_this_node: {tag: "proposed:state_observations_list__not_on_this_node", renders: "'This device doesn't offer observations yet.' A 404 with no reason id, which is every node today (section 3); never the empty sentence and never the error sentence"}
```

### 2.1 The page as a function of its inputs (a CSD5 draft)

This section writes the page as the three CSD/5 blocks of `FSD/CSD5.md`: what
the page reads, what it draws in each state, and what a person can do there.
Nothing in `client/` draws this card (the code gap `observations-not-listed`
below), so it cannot be gated. The blocks are under draft fences and
`packaging/check_csd5_drafts.py` walks them, held to the laws a gated card is
held to. A draft has no TLA+ module and no cases. The blocks move into gated
fences when a screen is built and its Kotlin file is named in the view.

**What was read, and what was not.** Everything here was read from source, at
the versions in the header. Nothing was observed on a running node, and no node
of any version serves an observation, its responses or its counts to observe.

* **Two reads, each its own block**, the first two rows of section 3: the
  observations at the circle (`list`), asked at the context `circle`, which is
  settled before the page opens, and one observation with its responses
  and counts (`responses`). The card's states rule that a failed responses read
  is drawn under a drawn observation, never as "0 support", so the responses are
  their own block. The page asks for the list when it is opened (`load`), and
  for an observation's responses when the person opens it (`open`); closing it
  (`close`) lets the answer go.
* **The circle.** The page is a list "at a circle" (section 2), so the list is
  asked at the context `circle` and the ScopePill names it. Where an
  observation or a response is placed is not ruled by this card (§6,
  question 3).
* **Three answers each, as CSD-135 reads them.** An answer (`listed`,
  `composed`); `refused`, a refusal by its reason id; `not_served`, a 404 with
  no reason id. No node serves either read (section 3), so every node answers
  `not_served` today and each block draws `not_on_this_node`. Each value is
  backed by its code gap and leaves the model when a server serves the route.
* **A row.** Its title and category (`notice`, `title`, `category`; a category
  this app does not know is shown verbatim, and the words of the four are not
  modelled), its sender by CSD-135's rule (`sender`), its AI marking where it
  carries one (`ai_origin`), "Current until" (`expires`) or, past it, "No longer
  current" with the row greyed (`expired`; the row stays), and its three counts
  where the list's answer carries them (`row_stance`, one Metric for the three
  side by side). The rows are drawn in the order the node sent them; the card
  ranks nothing (section 1).
* **An opened observation.** Its text (`context`), "About:" its subject where it
  names one (`subject`), one line per evidence reference (`evidence`), the three
  counts where the answer carries them (`stance`, one per stance), and one
  Transcript per response (`response`) with its AI marking where it carries one
  (`response_ai_origin`). `empty` is that answer with no response: the counts
  may then say zero, because the node said so.
* **Responding and posting are drafted and not walked.** The fence after the
  three blocks holds both writes with everything that exists only for them:
  the three stances, the reason and evidence fields, Send, the sheet `respond`
  naming the observation, the compose, the sheet `share` naming the circle, and
  the line that draws a refusal. The walk cannot hold either truthfully, for
  two reasons that are not the card's to settle.
  * *Each puts down a row of no registered family* (section 2). The gate takes
    a `row:` only of a family the pinned registry carries, and `row: null`
    would say the write puts down no row, which is false (`FSD/CSD5.md` §5.1).
  * *Whether either row has a way back, NodeCore and CC answer differently.*
    For a response, NodeCore says no: `cancellation` is "not applicable to:
    completed transactions (`*_response`, …)" (`SCHEMA.md:1045-1048`). For an
    observation, NodeCore says both: §4.21 says the originator "MAY follow up
    with a `cancellation` (§4.28)" (`SCHEMA.md:795-797`), and §4.28's
    "Applicable to" list does not name `notification` (`SCHEMA.md:1039-1043`).
    CC lets the key that signed any row withdraw it, with no condition (CC
    2.4.1.1 rule 1, `part_2_the_grammar.md:367`; "Withdraws-prior",
    `part_3_the_namespace.md:3356`). A walked rowless write would have to pick
    one with `way_back: none`, or lose the sheet the card rules. The card picks
    neither.

  The card's sheets stay as the card rules them: a response and an observation
  are each sent only from a ConfirmSheet's confirm. The fence moves into the
  walk when CIRISConstitution registers a family for each kind: that family's
  cell then decides the confirm and each write names its scope (§6, questions
  1, 2 and 3).
* **Report.** `report`, on an opened observation, leaves the page for CSD-065.
  It is drawn apart from the three responses and named differently (section
  1). It hands nothing over: CSD-065's form files against keys at a community
  and does not take an observation as its target today, nor cite this card
  back. Whether it should is the client lead's (§6, question 7).
* **No control of its own beyond those.** The card rules no retry and no
  refresh, so the page asks for its list once when it is opened; the way back is
  the shell's (CSD-149). `terminal:` says so.
* **The `where:` lines are the reads' own consistency** (a value of a row or of
  a response is at rest where there is none to have it, and only an observation
  with an expiry can be past it), and none is a claim about a server: no server
  serves either read.

```yaml csd:code_gaps
- id: observations-not-listed
  card: 'a page that lists the observations at a circle, each with its title, category, sender, AI marking, expiry and stance counts (the draft''s read `list`); and posting one (the drafted write `post`)'
  code: 'no screen draws this card and no client call reads or writes an observation: CIRISApp.kt declares no screen for it, the route map has no observation route, and no server serves one (CIRISServer v0.7.5 does not link NodeCore, Cargo.toml:123; routes.tsv has none of its 242 routes for it). NodeCore defines the payloads (src/payloads/notification.rs:43, notification_response.rs:29) and no function builds, ingests or lists either; its Python surface has only the generic build_contribution_envelope (src/python.rs:117-129). So the read `list` is `via: none` and carries `kind = not_served`'
  issue: 'CIRISClient#737'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_observations_list'
  blocked_on: 'CIRISNodeCore: a compose that lists notifications at a scope; CIRISConstitution: a registered family for the row (section 2); then CIRISServer: routes at Server 1.0 (Cargo.toml, the ciris-node-core line); then a screen here'
- id: observation-responses-not-composed
  card: 'one observation with its text, subject, evidence, stance counts and responses (the draft''s read `responses`); and responding to it with support, rebut or ask to clarify, with a reason (the drafted write `respond`)'
  code: 'no client call reads or writes a response, no route serves one, and no NodeCore function composes one: nothing in NodeCore main 6d6a4ac src/ names notification outside src/payloads/ and a doc comment (src/ingest.rs:579). So the read `responses` is `via: none` and carries `kind = not_served`, and the write `respond` has no `via:`'
  issue: 'CIRISClient#737'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_observations_responses'
  blocked_on: 'CIRISNodeCore: a compose that returns a notification with its responses and stance counts, and a response write; CIRISConstitution: a registered family for the row; then CIRISServer: routes for them'
```

```yaml csd5-draft:inputs
# The page is a list at a circle (section 2). Both writes, respond and post, are held out of the walk (section 2.1,
# the fence after these blocks): each puts down a row of no registered family.
context: [circle]
# The card rules no retry and no refresh: once the page has asked, the way on is the shell's.
terminal: "list != idle"
terminal_why: "CSD-142 section 2.1, No control of its own beyond those: the page asks for its list once when it is opened and the card rules no retry or refresh; the way back is the shell's (CSD-149)"
local:
  # An observation is opened to its responses.
  opened:    {type: bool, lives_while: has_rows}
reads:
  # The observations at the circle: `notification` Contributions (`NotificationPayload`, src/payloads/notification.rs:43-60:
  # title, context, category, subject_ref, evidence_refs, expires_at; SCHEMA.md:742-762). No compose lists them and no
  # server serves them (section 3). Answers: `listed`, maybe none; `refused`, by its reason id; `not_served`, a 404
  # with no reason id, which every node answers today.
  list:
    via: none
    gap: observations-not-listed
    # Asked at the context `circle`, which is settled before the page opens and does not change on it.
    of: []
    carries:
      kind:      {type: enum, values: [listed, refused, not_served], keyed_on: reason_id}
      # At least one observation is at the circle.
      any:       {type: bool, facet: data}
      # This row carries its three stance counts.
      counted:   {type: bool, facet: data}
      # This observation names an `expires_at` (optional, notification.rs:57-59).
      expires:   {type: bool, facet: data}
      # That instant is past (`is_active_at`, notification.rs:65-70).
      expired:   {type: bool, facet: data}
      # This observation is marked as made or changed by AI (CC 3.4.14 R1, R2). Which member carries it is not known.
      generated: {type: bool, facet: data}
    where:
      - "list.kind = listed or not list.any"
      # A row's counts, expiry and marking are a row's: with no row, none is set.
      - "list.any or (not list.counted and not list.expires and not list.generated)"
      # Only an observation with an expiry can be past it.
      - "list.expires or not list.expired"
  # One observation with its responses and their counts: the compose section 6 asks NodeCore for. Responses are
  # `notification_response` Contributions (`NotificationResponsePayload`, src/payloads/notification_response.rs:29-39:
  # notification_id, stance, rationale, evidence_refs). No such compose exists (section 3).
  # Answers: `composed`, maybe with no response; `refused`, by its reason id; `not_served`.
  responses:
    via: none
    gap: observation-responses-not-composed
    of: []
    carries:
      kind:      {type: enum, values: [composed, refused, not_served], keyed_on: reason_id}
      # The observation names a subject (`subject_ref`, optional).
      subject:   {type: bool, facet: data}
      # The observation names evidence (`evidence_refs`, optional).
      evidence:  {type: bool, facet: data}
      # The answer carries the three stance counts.
      counted:   {type: bool, facet: data}
      # At least one response.
      any:       {type: bool, facet: data}
      # This response is marked as made or changed by AI (CC 3.4.14 R1, R2).
      generated: {type: bool, facet: data}
    where:
      - "responses.kind = composed or (not responses.subject and not responses.evidence and not responses.counted and not responses.any)"
      # A response's marking is a response's: with no response, none is set.
      - "responses.any or not responses.generated"
defs:
  listed:        "list = ok and list.kind = listed"
  has_rows:      "listed and list.any"
  has_detail:    "responses = ok and responses.kind = composed"
  has_responses: "has_detail and responses.any"
```

```yaml csd5-draft:view
flow: observations
kotlin: []
instances:
  - {id: page, primitive: CardShell}
  # The circle the list is of.
  - {id: circle, primitive: ScopePill, of: list, present: listed}
  - id: list
    primitive: StateBlock
    of: list
    states:
      idle:             "list = idle"
      loading:          "list = pending"
      error:            "list = failed"
      refused:          "list = ok and list.kind = refused"
      not_on_this_node: "list = ok and list.kind = not_served"
      empty:            "listed and not list.any"
      populated:        has_rows
  # One row per observation, in the order the node sent them.
  - {id: notice, primitive: ItemRow, of: list, per: observation, present: has_rows}
  - {id: title, primitive: FieldRow, of: list, per: observation, present: has_rows}
  # 'About the world' · 'Something I did' · 'My state changed' · 'Anomaly', or a category this app does not know, verbatim.
  - {id: category, primitive: Chip, of: list, per: observation, present: has_rows}
  # "You", the name the node serves for the key, or "someone you haven't named yet" (CSD-135's rule).
  - {id: sender, primitive: FieldRow, of: list, per: observation, present: has_rows}
  # The AI marking the observation carries, in the words csd:shows proposes. None, and never "Not AI", where it
  # carries none.
  - {id: ai_origin, primitive: Chip, of: list, per: observation, present: "has_rows and list.generated"}
  # "Current until 16 Nov".
  - {id: expires, primitive: FieldRow, of: list, per: observation, present: "has_rows and list.expires and not list.expired"}
  # "No longer current (expired 3 Nov)", the row greyed and kept.
  - {id: expired, primitive: FieldRow, of: list, per: observation, present: "has_rows and list.expired"}
  # The three counts side by side, never one score; nothing where the row carries none.
  - {id: row_stance, primitive: Metric, of: list, per: observation, present: has_rows, shown: "has_rows and list.counted", sent: list.counted}
  - id: responses
    primitive: StateBlock
    of: responses
    # Drawn only on an opened observation, which asks for its responses as it opens: never idle while drawn.
    present: opened
    states:
      loading:          "responses = pending"
      error:            "responses = failed"
      refused:          "responses = ok and responses.kind = refused"
      not_on_this_node: "responses = ok and responses.kind = not_served"
      empty:            "has_detail and not responses.any"
      populated:        has_responses
  # The observation's text, in full.
  - {id: context, primitive: FieldRow, of: responses, present: has_detail}
  # "About: edge_node_eu_1", verbatim.
  - {id: subject, primitive: FieldRow, of: responses, present: "has_detail and responses.subject"}
  # One line per evidence reference, verbatim.
  - {id: evidence, primitive: FieldRow, of: responses, per: evidence, present: "has_detail and responses.evidence"}
  # Support · Rebut · Ask to clarify, one count each, where the answer carries them.
  - {id: stance, primitive: Metric, of: responses, per: stance, present: has_detail, shown: "has_detail and responses.counted", sent: responses.counted}
  # One per response: the stance, who, when and the rationale.
  - {id: response, primitive: Transcript, of: responses, per: response, present: has_responses}
  # The AI marking a response carries, by the observation's rule.
  - {id: response_ai_origin, primitive: Chip, of: responses, per: response, present: "has_responses and responses.generated"}
```

```yaml csd5-draft:acts
acts:
  # The page asks on its own when it is opened. The model writes that as a press; it is not a control.
  - {id: load, present: "list = idle", effect: [{ask: list}]}
  # A row opens the observation to its responses.
  - {id: open, per: observation, present: "has_rows and not opened", effect: [{set: {opened: true}}, {ask: responses}]}
  # Closing it lets its answer go.
  - {id: close, present: opened, effect: [{set: {opened: false}}, {drop: [responses]}]}
  # Report is CSD-065's flow: it leaves this page. Apart from the three responses, and named differently (section 1).
  # What CSD-065 receives from here is not ruled (section 6, question 7).
  - {id: report, present: has_detail, effect: [{leave: true}]}
```

**The drafted writes, not walked.** Why they are drafts is the "Responding and
posting are drafted and not walked" item above: each puts down a row of no
registered family, which the gate cannot take and `row: null` would deny
(CIRISConstitution's to decide), and NodeCore and CC answer differently whether
either row has a way back (CIRISNodeCore's and CIRISConstitution's). The `row:`
lines below say `unregistered` for that reason; the gate reads only the ids in
this fence. What moves it into the walked blocks: CIRISConstitution registers a
family for each kind, whose cell then decides each `confirm:`, and each write
names its scope.

```yaml csd5-draft
# Responding, on an opened observation whose text is drawn (`has_detail`), so a person never responds to an
# observation whose text the page has not drawn.
local:
  # The stance of the response being written: none until Support, Rebut or Ask to clarify is pressed.
  stance:    {type: enum, values: [none, support, rebut, clarify], lives_while: opened}
  # The reason, required (`rationale`, SCHEMA.md:792), and the evidence, optional (`evidence_refs`, :793).
  rationale: {type: text, lives_while: "stance != none"}
  refs:      {type: text, lives_while: "stance != none"}
  # What the last write came to, when it was not applied: a refusal by its reason id, or no answer.
  said:      {type: enum, values: [none, refused, failed], keyed_on: reason_id}
writes:
  # A `notification_response` (SCHEMA.md §4.21), signed by the person: a row of no registered family (section 2),
  # so neither a family nor `row: null`. NodeCore: no way back (SCHEMA.md:1045-1048); CC: its signer may withdraw it
  # (CC 2.4.1.1 rule 1). Confirmed as the card rules; the cell decides once a family is registered.
  respond: {sends: [stance, rationale, refs], row: unregistered, confirm: true, observed_by: responses}
instances:
  - {id: rationale, primitive: Field, var: rationale, present: "stance != none"}
  - {id: refs, primitive: Field, var: refs, present: "stance != none"}
  # "Couldn't send that" with the reason this device was sent, or "No answer from this device".
  - {id: said, primitive: FieldRow, present: "said != none"}
  - id: respond
    primitive: ConfirmSheet
    while: "has_detail and stance != none and rationale != blank"
    shows: [stance, rationale, refs]
    confirm:
      - issue: respond
        on_ok:      [{set: {stance: none}}, {ask: responses}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed}}, {ask: responses}]
  # The sheet names the observation responded to (its title, from its row).
  - {id: respond_to, primitive: FieldRow, of: list, present: "sheet = respond"}
acts:
  - {id: respond_support, present: has_detail, effect: [{set: {stance: support, said: none}}]}
  - {id: respond_rebut,   present: has_detail, effect: [{set: {stance: rebut, said: none}}]}
  - {id: respond_clarify, present: has_detail, effect: [{set: {stance: clarify, said: none}}]}
  # Send opens the sheet. Disabled until a reason is typed: a response without one is not a response (SCHEMA.md:792).
  # The reason is the reason field's own label, "Reason (required)", the closest true key; no key says "type a reason
  # to send" for this page.
  - {id: send, present: "has_detail and stance != none", enabled: "rationale != blank", reason: network_ops.self.dialog.reason_label, effect: [{set: {said: none}}, {open: respond}]}
```

```yaml csd5-draft
# Posting, from the list.
local:
  # The compose is open.
  composing: {type: bool, lives_while: listed}
  # Required: `title`, `context`, `category` (SCHEMA.md:757-759). Optional: `subject_ref`, `evidence_refs`,
  # `expires_at` (:760-762). No category is picked for the person.
  post_title:    {type: text, lives_while: composing}
  post_text:     {type: text, lives_while: composing}
  post_category: {type: enum, values: [unset, environment, action_result, state_change, anomaly], lives_while: composing}
  post_subject:  {type: text, lives_while: composing}
  post_refs:     {type: text, lives_while: composing}
  post_expiry:   {type: enum, values: [none, set], lives_while: composing}
writes:
  # A `notification` (SCHEMA.md §4.20), signed by the person: a row of no registered family (section 2). NodeCore says
  # both whether it can be cancelled (SCHEMA.md:795-797 against :1039-1043); CC: its signer may withdraw it (CC 2.4.1.1
  # rule 1). Confirmed as the card rules (a row that reaches a whole circle); the cell decides once a family exists.
  post: {sends: [post_title, post_text, post_category, post_subject, post_refs, post_expiry], row: unregistered, confirm: true, observed_by: list}
instances:
  - {id: post_title, primitive: Field, var: post_title, present: composing}
  - {id: post_text, primitive: Field, var: post_text, present: composing}
  - {id: post_category, primitive: Choice, var: post_category, present: composing}
  - {id: post_subject, primitive: Field, var: post_subject, present: composing}
  - {id: post_refs, primitive: Field, var: post_refs, present: composing}
  - {id: post_expiry, primitive: Choice, var: post_expiry, present: composing}
  - id: share
    primitive: ConfirmSheet
    while: "composing and post_title != blank and post_text != blank and post_category != unset"
    shows: [post_title, post_text, post_category, post_subject, post_refs, post_expiry]
    confirm:
      - issue: post
        on_ok:      [{set: {composing: false}}, {ask: list}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed}}, {ask: list}]
  # The circle it goes to (section 2's sheet).
  - {id: share_circle, primitive: ScopePill, present: "sheet = share"}
acts:
  - {id: post, present: "listed and not composing", effect: [{set: {composing: true}}]}
  - {id: post_send, present: composing, enabled: "post_title != blank and post_text != blank and post_category != unset", effect: [{open: share}]}
```

### 2.2 What the walked blocks leave out

* **Responding and posting** are drafted above and not walked (section 2.1), so
  the walk checks neither sheet, neither write's three outcomes, nor the
  disabled Send. Where a posted observation or a response is placed, the
  circle the list is of or one the person picks, is not ruled (§6, question
  3); the drafted sheet names the circle the list is of. The drafted
  `post_send` has no `reason:` yet: no key in `en.json` says that a title, a
  text and a category are needed.
* **Withdrawing one's own observation or response.** Section 3 names
  `cancellation` for an observation, and NodeCore's §4.28 does not list
  `notification` among the kinds it applies to, and excludes `*_response`; CC
  lets the signer withdraw either row (§6, question 2). The card draws no
  control for it, so the draft has none.
* **The subject as a link.** The card links "About:" only when it names a
  contribution id this node holds. No read says whether it does, so the draft
  draws the subject as text.
* **Who may respond.** The card does not say whether a person may respond to
  their own observation, to an expired one, or twice; the draft offers the three
  stances on every opened observation (§6, question 4).
* **The anomaly's witness rule.** NodeCore leaves it to "consumer policy"
  (`SCHEMA.md:764-768`); the card states none and draws the category only.
* **Adults only.** Posting and responding join no room and no community; an
  observation is placed at a circle the person already reads. Whether posting
  or responding at Everyone, which is public, needs an age rule of its own is
  not ruled (§6, question 9).
* **More than one row, response or evidence line at once, wording and layout.**
  The model checks one of each (`per:` instances are checked for one), and does
  not tell the four categories' words apart, nor the three stances' words on a
  Transcript row.

## 3. Contracts (who)

**There is no route.** CIRISServer v0.7.5 does not link NodeCore (`Cargo.toml:123`:
"ciris-node-core — folds in at Server 1.0"), and none of the 242 routes in its
`python/ciris_server/routes.tsv` serves an observation, a response or a count;
nothing in its `src/` names a notification of this kind. A path the node does
not serve goes on to the node's AI assistant where one is loaded
(`src/compose.rs:1612-1626`, "THE BRAIN FALLBACK"); the assistant hands it
back (CIRISAgent `ciris_engine/logic/adapters/api/routes/node_proxy.py`,
`forward_to_node`), and the node, finding its own forwarding header on it,
answers 404 "no such route on this node or its brain"
(`src/proxy.rs:127-128`). A node with no AI assistant mounts no fallback and
answers a 404 with no body. Neither carries a reason id, so the draft reads both
as `not_served` (CSD-135 §3 reads the same path the same way). CIRISAgent 3.0.13
has no observation or notification-response route. A route the server serves
answers a refusal as `{error, reason_id, detail}` (`src/accord_invoke.rs:91-95`),
which is what the draft's `keyed_on: reason_id` reads.

| value | endpoint | owner | state |
|---|---|---|---|
| observations at a circle | no route and **no function**: the payload is defined (`NotificationPayload`, `src/payloads/notification.rs:43`) but no compose lists notifications | CIRISNodeCore; CIRISServer folds NodeCore at Server 1.0 | **missing** |
| one observation with its responses and counts | no route and no function; payload `NotificationResponsePayload` (`src/payloads/notification_response.rs:29`) | CIRISNodeCore | **missing** |
| post an observation; respond | no route; NodeCore's Python surface exports only the generic `build_contribution_envelope` (`src/python.rs:117-129`, whose doc names seven other kinds) | CIRISNodeCore / CIRISServer | **missing** |
| withdraw one's observation or response | `cancellation` (§4.28), per `SCHEMA.md:795-797`; §4.28's own list does not name `notification` (`SCHEMA.md:1039-1043`) and excludes `*_response` (`:1045-1048`); CC lets a row's signer withdraw it (CC 2.4.1.1 rule 1) | CIRISNodeCore / CIRISConstitution | **missing**; not settled (§6, question 2) |
| the row's family | no family of the pinned registry carries either kind (section 2) | CIRISConstitution | **missing** |

## 4. Flow (how)

Every tag is `proposed:`. Open an observation with responses:

```yaml
expect:
  state: populated
  count: {of: "proposed:stat_observations_stance.*", eq: 3}
  visible: ["proposed:btn_observations_respond_rebut"]
```

On a node without the route, which is every node today:

```yaml
expect:
  visible: ["proposed:state_observations_list__not_on_this_node"]
  absent:  ["proposed:state_observations_list__empty", "proposed:row_observations_notice.*"]
```

## 5. QA plan

Not drivable until a screen exists. Everything in §2.1 is read from source; no
claim was observed on a node. When routes exist: assert the three counts match
the response rows; assert Rebut sends a `notification_response` and never a
`moderation_event`; assert a response is sent only from its sheet's confirm and
never without a reason; assert a failed responses read draws its error under a
drawn observation, never "0 support"; assert an expired observation stays in
the list, greyed; assert an observation marked `content_class:generated`, or
attested by an AI assistant's key, draws its AI chip and its sender is never
"You", and an unmarked one draws none.

## 6. Status and asks

Sketched. The page is written as a CSD5 draft (§2.1); no screen draws it.

Open questions, each with who decides:

1. **The rows' family.** NodeCore defines `notification` and
   `notification_response` as subject_kinds (`SCHEMA.md:218-219`) and names no
   dimension for either; CC's catalogue names neither, its registry has no
   family for them, and CC 3.1.7 refuses a row of an unregistered family
   (`namespace_family_unregistered`). CC 3.5 reads support, rebut and clarify as
   scores on the prior row's own dimension, not as a stance payload. Until it is
   settled neither write is walked (§2.1): each puts down a row, so neither may
   say `row: null`. Decides: CIRISConstitution (register a family, or say how a
   response is written); CIRISNodeCore (its payloads).
2. **Whether an observation or a response can be withdrawn.** For an
   observation NodeCore says both: §4.21 says the originator "MAY follow up
   with a `cancellation`" (`SCHEMA.md:795-797`), and §4.28 lists the kinds a
   cancellation applies to without `notification` (`SCHEMA.md:1039-1043`). For
   a response NodeCore says no: `*_response` is "not applicable"
   (`SCHEMA.md:1045-1048`). CC lets the key that signed any row withdraw it,
   with no condition (CC 2.4.1.1 rule 1, `part_2_the_grammar.md:367`). This
   decides whether either write has a way back, and so what its confirm is.
   The card records the disagreement and does not pick. Decides: CIRISNodeCore
   (its cancellation rule) and CIRISConstitution (whether rule 1 reaches these
   rows); the two disagree today and both are told.
3. **Where an observation and a response are placed.** The card says a list "at
   a circle" and a sheet "naming the circle it goes to", and nothing about a
   response. Whether a row placed at the circle the list is of takes a sheet
   or one step is the cell of the family CIRISConstitution registers. Decides:
   CIRISConstitution for the placement rule, the client lead for whether the
   page offers more than one circle.
4. **Who may respond, and when**: to one's own observation, to an expired one,
   more than once. Decides: CIRISNodeCore (what it admits), then the client lead.
5. **The compose answers**: whether the list carries each row's three counts,
   and the reason ids of a refusal. Decides: CIRISNodeCore, when it writes the
   composes; CIRISServer, for the routes.
6. **Which member of an answer carries the AI marking** (CC 3.4.14) of an
   observation or a response: NodeCore's payloads carry none. Decides:
   CIRISConstitution for the marking, CIRISNodeCore for the member, the client
   lead for the words.
7. **Report from an observation**: whether CSD-065 takes an observation as the
   target of a report. CSD-065's report form today files against keys typed at
   a community (`input_moderation_targets`, a `moderation:{allegation_type}`
   row at `community`), names no observation and does not cite this card back,
   so the drafted `report` leaves this page and hands nothing over. Decides:
   the client lead (CSD-065 is CIRISClient's card).
8. **Where the page lives under the destinations shell.** CSD-149 names no
   place for it. Decides: the client lead (CSD-149 §2.7).
9. **An age rule for public observations.** The adults-only rule covers starting
   and joining rooms and communities; posting or responding at Everyone is
   neither, and is public. Decides: the owner (a safety policy).
10. **A private local observation becoming one of these** (CSD-143).
    `promote_payload` changes `sub_kind` within `external_content` only
    (`is_promotable_sub_kind`, `src/ingest.rs:2852-2862`), and `notification` is
    a different `subject_kind`, so today it cannot; the person would post anew.
    `LocalKind::Observation` is documented as "heading toward `notification`
    promotion" (`src/ingest.rs:579-580`), which the code does not do. Decides:
    CIRISNodeCore.

Asks, one repo each:

* **CIRISConstitution**: question 1; question 2 (CC 2.4.1.1 rule 1 against
  NodeCore's §4.28); and question 3 once a family exists.
* **CIRISNodeCore**: a compose that lists notifications at a scope (with each
  row's stance counts) and one that returns a notification with its responses
  and stance counts; a write for each kind; give each row its CC 3.4.14
  marking; rule on whether a `notification` can be cancelled (§4.21 against
  §4.28) and square `*_response` with CC 2.4.1.1 rule 1; say whether a local
  `observation` promotes into a `notification`.
* **CIRISServer**: list, post and respond routes at Server 1.0, refusals in the
  `{error, reason_id, detail}` envelope its other routes use.
