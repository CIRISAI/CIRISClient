# CSD-141 — Events (a listing, who is going, and whether it is still on)

**CSD**: CSD-141 · **Standard**: CSD/3 (`CSD.md`); a CSD5 draft in §2.1, walked by `check_csd5_drafts.py` · **Origin**: the owner's request (2026-11-10) to fill the card set with the NodeCore and Registry screens
**Reads with**: CSD-135 (Feeds, where an event row opens this card), CSD-102 (Communities, whose members an event is usually for), CSD-136 (Library, the same page form for another kind)
**Sources read**: first written against CIRISNodeCore `feat-scale-model-v0.7-fountain` @ `93b94e0` (`src/ingest.rs:870-990`, `SCHEMA.md:1168-1200`) and CIRISServer `origin/main` @ `7af5d4eb` (2026-11-09). Re-read on 2026-12-21 against CIRISServer v0.7.5 (`d8beb4f`), CIRISAgent 3.0.13, CIRISConstitution at this repo's pin (`6fb9daef`), CIRISNodeCore `main` @ `6d6a4ac` (2026-12-08; the lines cited below read the same there as at `93b94e0`) and this repo's `client/`. CIRISServer v0.7.5 does not depend on NodeCore, so no server lockfile names a NodeCore revision
**Flow**: unwritten. No route and no screen

```yaml csd:stage
stage: sketched
owner: CIRISClient
```

## 1. Mission (why)

**A person can see an event's title, time and place, whether it is open,
cancelled, moved or over, how many people say they are going, and can say they
are going themselves.**

Falsifiable:

* **Cancelled and moved are never drawn as "on".** NodeCore carries state on
  existing rows: cancellation is `withdraws` against the listing, a reschedule is
  `supersedes` with `differs_in: ["start_time", "venue"]`, and the lifecycle is
  a separate `event:lifecycle:{state}` score (`open`, `cancelled`, `completed`,
  `superseded`), with admission "implicitly `open`" (`SCHEMA.md:1174-1178`; CC
  3.3.8 and CC 3.3.13 say the same). The card draws the state from those rows. A
  listing with no lifecycle row is shown as "Open (no update since it was
  listed)", which is what NodeCore means, and not as a confirmed "Open".
* **A moved event shows the new time, and says it moved.** The superseding
  listing's time and place are drawn, with "Moved from 14 Nov 18:00" beside them.
* **The going count says whose count it is.** `event:rsvp_count` is a
  "publisher-asserted RSVP tally" (CC 3.3.8). Individual RSVPs are rows from
  attendees: CC 3.3.8 calls them "the underlying `topical_relation:rsvps` edge
  set", "the auditable individual attestations", and NodeCore says the same
  (`SCHEMA.md:1343`: "RSVPs ride `topical_relation:rsvps`"). The card shows
  "Organiser says 42 going" and, separately, "8 people you know are going" from
  the rows this node holds, and never adds the two.
* **Saying "I'm going" attests a row, and the model decides whether it is
  confirmed.** The row is `topical_relation:rsvps` (section 2). CC's cell for
  its attest confirms it only where it widens (`transitions.json`,
  `topical_relation:{kind}` attest: `confirm` `if_widens`, `widens` `by_scope`),
  and a row placed at `self` or at the scope of the surface it is entered on
  does not widen (law L6, from CC `formal/event_lifecycle` `confirm_is_lookup`).
  The page is opened in the circle the event is in (section 2), so an RSVP
  placed in that circle would take one step. **Where an RSVP is placed is not
  ruled**, by this card or by CC (section 6, question 3), so the card keeps its
  ConfirmSheet, naming the event and who will see the row: the cell's boolean,
  which never under-states. If the RSVP is ruled to go in the event's own
  circle, the sheet comes off and "I'm going" takes one step; placed anywhere
  wider, the sheet stays. Taking it back is a `withdraw`, which the cell never
  confirms, and takes one step with no sheet.

## 2. Surface (what)

No `csd:surface` block yet (CSD-108's precedent). A detail screen opened from a
feed row (CSD-135); a calendar view is out of scope until a list read exists.
The feed reads no circle, and a row opens its item's page in that item's scope
(the registry's L6: "the scope of a row's item is the scope of the surface that
the row opens"), so this page is opened in the circle the event is in.

```yaml
# csd:surface once the screen is declared in CIRISApp.kt
surface: null
flow_only: true
screen: Event
entry: "an event row in CSD-135's feeds"
```

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:event_title
    use: display-only
    type: string
    example: "Seed swap at the library"
    renders: "the heading (`title`)"
    tag: "proposed:txt_events_title"
  - ceg: x_private:event_time
    use: display-only
    type: string
    example: "Sat 14 Nov 2026, 10:00 to 13:00"
    renders: "`starts_at` and `ends_at` in the reader's time zone; no `ends_at`: 'from 10:00, no end given'"
    tag: "proposed:txt_events_time"
  - ceg: x_private:event_venue
    use: display-only
    type: "enum[physical,virtual,hybrid]"
    example: "physical"
    renders: "Physical: name and address. Virtual: the URL as text, opened only by a tap that says it leaves the app. Hybrid: both (ingest.rs:898-915). A map is not drawn; `geo` is shown as coordinates only if present"
    tag: "proposed:txt_events_venue"
  - ceg: x_private:event_ticket_policy
    use: display-only
    type: "enum[open,approval_required,invitation_only,paid]"
    example: "approval_required"
    renders: "'Anyone can come' · 'The organiser approves each person' · 'By invitation' · 'Paid'. Paid shows no price: the listing carries none"
    tag: "proposed:chip_events_policy"
  - ceg: x_private:event_capacity
    use: display-only
    type: int
    example: 60
    renders: "'Room for 60'; absent: nothing drawn (None means unlimited or unstated, SCHEMA.md:1191)"
    tag: "proposed:stat_events_capacity"
  - ceg: "event:lifecycle:{state}"
    bind: {state: cancelled}
    use: display-only
    type: "enum[open,cancelled,completed,superseded]"
    example: "cancelled"
    renders: "a state banner: 'Cancelled by the organiser on 12 Nov' (danger tone) · 'Moved' with the new time · 'Over' · 'Open'. A state this app does not know is shown verbatim, never as Open"
    tag: "proposed:txt_events_state"
  - ceg: event:rsvp_count
    use: display-only
    type: int
    example: 42
    renders: "'Organiser says 42 going', with the time it was stated"
    tag: "proposed:stat_events_rsvp_count"
  - ceg: x_private:event_rsvp_rows
    use: display-only
    type: unconfirmed
    example: "8"
    renders: "'8 people you know are going', from the attendees' `topical_relation:rsvps` rows this node holds, with their names on tap. Kept apart from the organiser's count"
    tag: "proposed:stat_events_rsvp_known"
  - ceg: topical_relation:rsvps
    use: emit
    type: unconfirmed
    example: "going"
    renders: "'I'm going' behind a ConfirmSheet: the event, and who will see that you are going (section 1; where the row is placed is section 6, question 3). Taking it back is its own button, one step, with no sheet"
    tag: "proposed:btn_events_rsvp"
  - ceg: event:attendance
    use: display-only
    type: unconfirmed
    example: "Attended (organiser)"
    renders: "after the event, 'The organiser records that you attended', only when an `event:attendance` row names the reader"
    tag: "proposed:txt_events_attended"
```

`event:lifecycle:{state}`, `event:rsvp_count` and `event:attendance` are
registered (CC 3.1.9, owned by CIRISNodeCore). The listing's fields are payload
fields, `x_private:` for the reason CSD-135 §2 states. **The RSVP row is
`topical_relation:rsvps`**: `topical_relation:{kind}` is registered (CC 3.3.11,
an open vocabulary whose canonical kinds include `rsvps`), and CC 3.3.8 and
NodeCore's `SCHEMA.md:1343` both name it. An earlier reading of this card said
the RSVP had no registered family, from NodeCore's other line, "`scores` from
attendee key_ids on `entity_key_id`" (`SCHEMA.md:1174`, `ingest.rs:879-880`),
which names no dimension; the two lines are one row, a `scores` attestation on
that dimension. What CC leaves unsaid is in §6, question 2.

```yaml csd:states
populated: {tag: "proposed:state_events_event__populated", renders: "title, state banner, time, venue, policy, capacity, then the two going counts"}
empty:     {tag: "proposed:state_events_rsvp__empty", renders: "'No one you know has said they are going.' Only when the RSVP read answered with none; an event itself is never 'empty'"}
loading:   {tag: "proposed:state_events_event__loading", renders: "the title from the feed row; no state banner until the lifecycle read answers, because a missing banner would read as Open"}
error:     {tag: "proposed:state_events_event__error", renders: "'Could not read this event', with the node's words. A failed lifecycle read is `state_events_lifecycle__error`: 'Could not check whether this event is still on', in place of the banner, never Open"}
not_on_this_node: {tag: "proposed:state_events_event__not_on_this_node", renders: "'This device doesn't offer events yet.' A 404 with no reason id, which is every node today (section 3); never the error sentence"}
```

### 2.1 The page as a function of its inputs (a CSD5 draft)

This section writes the page as the three CSD/5 blocks of `FSD/CSD5.md`: what
the page reads, what it draws in each state, and what a person can do there.
Nothing in `client/` draws this card (the code gap `event-screen-not-built`
below), so it cannot be gated. The blocks are under draft fences and
`packaging/check_csd5_drafts.py` walks them, held to the laws a gated card is
held to. A draft has no TLA+ module and no cases. The blocks move into gated
fences when a screen is built and its Kotlin file is named in the view.

**What was read, and what was not.** Everything here was read from source, at
the versions in the header. Nothing was observed on a running node, and no node
of any version serves an event, its state, its counts or its RSVPs to observe.

* **Four reads, each its own block,** the four rows of section 3: the listing,
  its state, the organiser's count with the reader's attendance, and the RSVPs.
  The card rules that a failed state read is never drawn as Open, so the state
  is its own block and the banner is drawn only from its answer. The page asks
  all four when it is opened (`load`). The heading is drawn from the feed row
  the page was opened from (section 2's loading state), so it is not a read.
* **Three answers each, as CSD-135 reads them.** An answer (`shown`,
  `composed`, `read`, `listed`); `refused`, a refusal by its reason id;
  `not_served`, a 404 with no reason id. No node serves any of the four
  (section 3), so every node answers `not_served` today and each block draws
  `not_on_this_node`. Each value is backed by its code gap and leaves the model
  when a server serves the route.
* **The state.** `open` (a lifecycle row says so), `unstated` (no lifecycle row:
  "Open (no update since it was listed)"), `cancelled`, `moved`, `over`
  (`completed`), and `other`, a state this app does not know, drawn verbatim.
  The compose that folds `event:lifecycle:*`, `withdraws` and `supersedes` into
  one of these does not exist (section 3); `lifecycle.state` is what it is asked
  to return.
* **Moved.** While the state read says `moved`, the listing's own time and place
  are not drawn, because they are the old ones; `moved` draws the superseding
  listing's time and place with "Moved from" the old time. Section 6 asks
  NodeCore for that compose "with the superseding listing's fields", so the new
  place comes with the state read, and its link with it (`lifecycle.online`).
  While the state read is pending or failed, the listing's time is drawn with no
  banner, never with an Open one.
* **Saying you are going.** `rsvp` is drawn only where the state read says the
  event is open, with a lifecycle row or with none: CC 3.3.8's `open` is the
  state in which "RSVPs [are] accepted", and section 4's flow has no RSVP on a
  cancelled event. It is drawn only once the RSVP read has answered and the
  person's own row is not among them (`rsvps.mine`), so the page never offers
  "I'm going" to someone it has not checked. `rsvp_withdraw` takes it back
  wherever the person's own row stands, in every state, a cancelled event
  included: a way out is never hidden behind the state. `rsvp` opens the
  ConfirmSheet `going`, whose confirm sends the row; `rsvp_withdraw` takes one
  step (section 1). Both re-read the RSVPs on an answer or on no answer; a
  refusal is drawn with its reason (`said`).
* **Where the row goes is not said.** Neither write names a `scope:` or an
  `entered_at:`, because the card rules no placement (section 6, question 3).
  The gate then reads each by its cell's boolean: the attest is confirmed and
  the withdraw is not. Once the placement is ruled, both writes name it, and
  an RSVP placed in the event's circle drops the sheet.
* **The scope pill.** `circle` draws the circle the event is in, as the listing
  serves it (`cohort_scope`, `ingest.rs:967-968`). The draft reads `circle`
  from the context because the page is opened in the event's circle (section
  2); it is not a claim that an RSVP is placed there.
* **The two counts.** `rsvp_count` is the organiser's number, drawn only where
  an `event:rsvp_count` row stands (`counts.stated`); `rsvp_known` is the count
  of rows from people the person knows, and its names are drawn on a tap
  (`rsvp_names`, `names`). They are two Metrics, never one sum. `empty` is the
  RSVP read's answer with none, never the event's.
* **Attendance.** `attended` is drawn only where an `event:attendance` row names
  the reader (`counts.attended`).
* **The link.** A virtual or hybrid place's URL is drawn as text and opened only
  by `open_link`, which leaves the app.
* **No control of its own beyond those.** The card rules no retry and no
  refresh, so the page asks its reads once when it is opened; the way back is
  the shell's (CSD-149). `terminal:` says so.
* **The `where:` lines are the reads' own consistency** (a value of an answer
  is at rest where there is no answer to have it), and none is a claim about a
  server: no server serves any of the four reads.

```yaml csd:code_gaps
- id: event-screen-not-built
  card: 'a page that draws one event listing: its title, time, place, ticket policy, capacity and the circle it is in (the draft''s read `listing`)'
  code: 'no screen draws this card and no client call reads an event: CIRISApp.kt declares no screen for it, the route map has no event route, and no server serves one (CIRISServer v0.7.5 does not link NodeCore, Cargo.toml:123; NodeCore has only build_event_listing_payload and ingest_event_listing, src/ingest.rs:1834 and :3427). So the read `listing` is `via: none` and carries `kind = not_served`'
  issue: 'CIRISClient#737'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_events_event'
  blocked_on: 'CIRISServer: NodeCore folds in at Server 1.0 (Cargo.toml, the ciris-node-core line), then a route for an event; then a screen here'
- id: event-lifecycle-not-composed
  card: 'whether the event is still on: open, open with no update, cancelled, moved (with the new time and place), over, or a state this app does not know (the draft''s read `lifecycle`)'
  code: 'no client call reads it, no route serves it, and no NodeCore function composes it: nothing reads event:lifecycle:*, withdraws and supersedes together for a listing (NodeCore main 6d6a4ac src/compose.rs names no event listing; its only `event` is the wise-authority WaEvent). So the read `lifecycle` is `via: none` and carries `kind = not_served`'
  issue: 'CIRISClient#737'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_events_lifecycle'
  blocked_on: 'CIRISNodeCore: a compose of a listing''s current state, with the superseding listing''s fields; then CIRISServer: a route for it'
- id: event-counts-not-read
  card: 'the organiser''s stated count and whether the organiser records that the reader attended (the draft''s read `counts`)'
  code: 'no client call reads them and no route serves them: they are scores rows on event:rsvp_count and event:attendance (CC 3.3.8), and nothing in CIRISServer v0.7.5 or NodeCore''s compose.rs reads either. So the read `counts` is `via: none` and carries `kind = not_served`'
  issue: 'CIRISClient#737'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_events_counts'
  blocked_on: 'CIRISNodeCore: a read of an event''s event:rsvp_count and event:attendance rows; then CIRISServer: a route for it'
- id: event-rsvps-not-read
  card: 'the RSVPs this node holds for the event, from people the person knows, and the person''s own (the draft''s read `rsvps`); and saying "I''m going" and taking it back, a topical_relation:rsvps row attested and withdrawn (the draft''s writes `going` and `not_going`)'
  code: 'no client call reads or writes an RSVP and no route serves either: CIRISServer v0.7.5 routes.tsv has none, and NodeCore has no RSVP function (src/ingest.rs:879-880 and SCHEMA.md:1174, :1343 describe the row only). So the read `rsvps` is `via: none` and carries `kind = not_served`, and the two writes have no `via:`'
  issue: 'CIRISClient#737'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_events_rsvp'
  blocked_on: 'CIRISNodeCore: an RSVP list and an RSVP attest and withdraw; then CIRISServer: routes for them'
```

```yaml csd5-draft:inputs
# The page is opened in the circle the event is in (section 2): a feed row opens its item's page in that item's scope.
# Where an RSVP is placed is not ruled (section 6, question 3), so no write names this circle.
context: [circle]
# The card rules no retry and no refresh: once the page has asked, the way on is the shell's.
terminal: "listing != idle"
terminal_why: "CSD-141 section 2.1, No control of its own beyond those: the page asks its reads once when it is opened and the card rules no retry or refresh; the way back is the shell's (CSD-149)"
local:
  # What the last RSVP or take-back came to, when it was not applied: a refusal by its reason id, or no answer.
  said:  {type: enum, values: [none, refused, failed], keyed_on: reason_id}
  # The names of the people the person knows who are going, opened by a tap on their count.
  names: {type: bool, lives_while: has_known}
reads:
  # The listing: NodeCore's `external_content` payload for an `event_listing` (`build_event_listing_payload`,
  # src/ingest.rs:1834; `EventListingSource`, :931-987: title, starts_at, ends_at, venue, capacity,
  # ticket_grant_policy, cohort_scope). No server serves it and no client call makes it (section 3).
  # Answers: `shown`, the listing; `refused`, by its reason id; `not_served`, a 404 with no reason id, which every
  # node answers today.
  listing:
    via: none
    gap: event-screen-not-built
    of: []
    carries:
      kind:     {type: enum, values: [shown, refused, not_served], keyed_on: reason_id}
      # The place has a URL: `Virtual` or `Hybrid` (ingest.rs:898-915).
      online:   {type: bool, facet: data}
      # The place carries `geo` (`Physical` or `Hybrid`, optional).
      geo:      {type: bool, facet: data}
      # The listing states a capacity (`None` = unlimited or unstated, ingest.rs:962-964).
      capacity: {type: bool, facet: data}
    where:
      - "listing.kind = shown or (not listing.online and not listing.geo and not listing.capacity)"
  # Whether the event is still on: a compose of `event:lifecycle:{state}`, `withdraws` and `supersedes` for the
  # listing, with the superseding listing's time and place when it moved. No such compose exists (section 3).
  # Answers: `composed`; `refused`, by its reason id; `not_served`, a 404 with no reason id.
  lifecycle:
    via: none
    gap: event-lifecycle-not-composed
    of: []
    carries:
      kind:   {type: enum, values: [composed, refused, not_served], keyed_on: reason_id}
      # `open` (a lifecycle row), `unstated` (no lifecycle row: implicitly open, SCHEMA.md:1178), `cancelled`,
      # `moved` (`superseded`), `over` (`completed`), `other` (a state this app does not know).
      state:  {type: enum, values: [open, unstated, cancelled, moved, over, other]}
      # The new place of a moved event has a URL.
      online: {type: bool, facet: data}
    where:
      - "lifecycle.kind = composed or lifecycle.state = open"
      - "lifecycle.state = moved or not lifecycle.online"
  # The organiser's stated count (`event:rsvp_count`) and the reader's attendance (`event:attendance`), scores rows
  # on the event (CC 3.3.8). Nothing reads them. Answers: `read`; `refused`, by its reason id; `not_served`.
  counts:
    via: none
    gap: event-counts-not-read
    of: []
    carries:
      kind:     {type: enum, values: [read, refused, not_served], keyed_on: reason_id}
      # An `event:rsvp_count` row stands.
      stated:   {type: bool, facet: data}
      # An `event:attendance` row names the reader.
      attended: {type: bool, facet: data}
    where:
      - "counts.kind = read or (not counts.stated and not counts.attended)"
  # The RSVPs this node holds for the event, `topical_relation:rsvps` rows (CC 3.3.8, SCHEMA.md:1343). Nothing reads
  # them. Answers: `listed`, maybe none; `refused`, by its reason id; `not_served`.
  rsvps:
    via: none
    gap: event-rsvps-not-read
    of: []
    carries:
      kind: {type: enum, values: [listed, refused, not_served], keyed_on: reason_id}
      # At least one row is from a person the person knows.
      any:  {type: bool, facet: data}
      # The person's own row stands.
      mine: {type: bool, facet: data}
    where:
      - "rsvps.kind = listed or (not rsvps.any and not rsvps.mine)"
writes:
  # "I'm going": a `topical_relation:rsvps` row on the event. Where it is placed is not ruled (section 6, question 3),
  # so it names no scope and is read by the cell's boolean: confirmed. Provisional: placed in the event's circle, where
  # the page is entered, it would not widen and would take one step (section 1).
  going:     {sends: [], row: {family: "topical_relation:{kind}", verb: attest}, confirm: true, observed_by: rsvps}
  # Taking it back: a withdraw of that row, which the cell never confirms, wherever it was placed.
  not_going: {sends: [], row: {family: "topical_relation:{kind}", verb: withdraw}, confirm: false, observed_by: rsvps}
defs:
  has_listing: "listing = ok and listing.kind = shown"
  stated:      "lifecycle = ok and lifecycle.kind = composed"
  is_on:       "stated and lifecycle.state in [open, unstated]"
  moved:       "stated and lifecycle.state = moved"
  has_counts:  "counts = ok and counts.kind = read"
  listed:      "rsvps = ok and rsvps.kind = listed"
  has_known:   "listed and rsvps.any"
```

```yaml csd5-draft:view
flow: events
kotlin: []
instances:
  - {id: page, primitive: CardShell}
  # The heading: from the feed row the page was opened from (CSD-135), then the listing's `title`. Not a read.
  - {id: title, primitive: FieldRow}
  - id: event
    primitive: StateBlock
    of: listing
    states:
      idle:             "listing = idle"
      loading:          "listing = pending"
      error:            "listing = failed"
      refused:          "listing = ok and listing.kind = refused"
      not_on_this_node: "listing = ok and listing.kind = not_served"
      populated:        has_listing
  # The listing's own time and place, not drawn while the state read says it moved (they are the old ones).
  - {id: time, primitive: FieldRow, of: listing, present: "has_listing and not moved"}
  - {id: venue, primitive: FieldRow, of: listing, present: "has_listing and not moved"}
  # Coordinates, only where the place carries `geo`. No map.
  - {id: geo, primitive: FieldRow, of: listing, present: "has_listing and listing.geo and not moved"}
  - {id: policy, primitive: Chip, of: listing, present: has_listing}
  # "Room for 60"; nothing where the listing states none.
  - {id: capacity, primitive: Metric, of: listing, present: "has_listing and listing.capacity", shown: "has_listing and listing.capacity", sent: listing.capacity}
  # The circle the event is in, as the listing serves it: where an RSVP goes.
  - {id: circle, primitive: ScopePill, of: listing, present: has_listing}
  - id: lifecycle
    primitive: StateBlock
    of: lifecycle
    states:
      idle:             "lifecycle = idle"
      loading:          "lifecycle = pending"
      error:            "lifecycle = failed"
      refused:          "lifecycle = ok and lifecycle.kind = refused"
      not_on_this_node: "lifecycle = ok and lifecycle.kind = not_served"
      populated:        stated
  # The banner: Open · Open (no update since it was listed) · Cancelled · Moved · Over · the state verbatim.
  - {id: state, primitive: FieldRow, of: lifecycle, present: stated}
  # The superseding listing's time and place, with "Moved from" the old time.
  - {id: moved, primitive: FieldRow, of: lifecycle, present: moved}
  - id: counts
    primitive: StateBlock
    of: counts
    states:
      idle:             "counts = idle"
      loading:          "counts = pending"
      error:            "counts = failed"
      refused:          "counts = ok and counts.kind = refused"
      not_on_this_node: "counts = ok and counts.kind = not_served"
      populated:        has_counts
  # "Organiser says 42 going", with the time it was stated.
  - {id: rsvp_count, primitive: Metric, of: counts, present: "has_counts and counts.stated", shown: "has_counts and counts.stated", sent: counts.stated}
  # "The organiser records that you attended."
  - {id: attended, primitive: FieldRow, of: counts, present: "has_counts and counts.attended"}
  - id: rsvp
    primitive: StateBlock
    of: rsvps
    states:
      idle:             "rsvps = idle"
      loading:          "rsvps = pending"
      error:            "rsvps = failed"
      refused:          "rsvps = ok and rsvps.kind = refused"
      not_on_this_node: "rsvps = ok and rsvps.kind = not_served"
      empty:            "listed and not rsvps.any"
      populated:        has_known
  # "8 people you know are going". Never added to the organiser's count.
  - {id: rsvp_known, primitive: Metric, of: rsvps, present: has_known, shown: has_known, sent: rsvps.any}
  # Their names, on a tap of the count.
  - {id: known_name, primitive: FieldRow, of: rsvps, per: attendee, present: "has_known and names"}
  # "Couldn't send that" with the node's reason, or "No answer from this device".
  - {id: said, primitive: FieldRow, present: "said != none"}
  # Section 1's sheet in front of "I'm going": its confirm sends the row.
  - id: going
    primitive: ConfirmSheet
    while: "has_listing and is_on and listed and not rsvps.mine"
    shows: []
    confirm:
      - issue: going
        on_ok:      [{ask: rsvps}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed}}, {ask: rsvps}]
  # The sheet's facts: the event, and who will see that the person is going (where the row goes: section 6, question 3).
  - {id: going_event, primitive: FieldRow, of: listing, present: "sheet = going"}
  - {id: going_seen_by, primitive: FieldRow, present: "sheet = going"}
```

```yaml csd5-draft:acts
acts:
  # The page asks on its own when it is opened, for all four. The model writes that as a press; it is not a control.
  - {id: load, present: "listing = idle", effect: [{ask: listing}, {ask: lifecycle}, {ask: counts}, {ask: rsvps}]}
  # "I'm going": opens its ConfirmSheet, only on an open event, once the RSVPs say the person's own row is not there.
  - {id: rsvp, present: "has_listing and is_on and listed and not rsvps.mine", effect: [{set: {said: none}}, {open: going}]}
  # Taking it back: one step, wherever the person's own row stands, whatever the event's state.
  - id: rsvp_withdraw
    present: "listed and rsvps.mine"
    effect:
      - {set: {said: none}}
      - issue: not_going
        on_ok:      [{ask: rsvps}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed}}, {ask: rsvps}]
  # A tap on the known count shows or hides the names.
  - {id: rsvp_names, present: has_known, effect: [{toggle: names}]}
  # A virtual or hybrid place's URL, opened by a tap that says it leaves the app.
  - {id: open_link, present: "(has_listing and listing.online and not moved) or (moved and lifecycle.online)", effect: [{leave: true}]}
```

### 2.2 What the walked blocks leave out

* **An event at `species` or `biosphere`.** The draft reads the page's circle
  from the context, one of the registry's five circles. An event at a scope no
  circle names (CSD-135 §6, question 5) opens a page in no circle, and where an
  RSVP to it is placed is not settled (§6, question 3).
* **Where an RSVP is placed.** Neither write names a scope (section 2.1), so
  the sheet in front of "I'm going" is the cell's boolean. It over-confirms an
  RSVP placed in the event's own circle, which would take one step, and is
  right for one placed wider (§6, question 3).
* **RSVP and the ticket policy.** The card does not say whether "I'm going"
  differs for an event the organiser approves, that is by invitation, or that is
  paid; the draft offers the same sheet for all four (§6, question 4).
* **RSVP to a moved event.** CC 3.3.8 accepts RSVPs in `open`; a moved event is
  `superseded`, and whether an RSVP then names the old listing or the new one is
  not said. The draft offers no RSVP while the state is `moved` (§6, question 5).
* **Adults only.** An RSVP joins no room and no community, so the adults-only
  rule for starting or joining one is not this page's. An event listed for a
  community is seen by its members, who joined under that rule; the node
  enforces it and the page draws nothing of its own for it. An RSVP to an
  event in a physical place does tell its readers where a person will be and
  when; whether that needs an age rule of its own is not ruled (§6,
  question 6).
* **Ticket transfer** (`delegates_to`, `SCHEMA.md:1177`): out of scope, as
  section 3 says.
* **More than one name at once, wording and layout.** The model checks one name
  (`per:` instances are checked for one), and does not tell the four reads'
  words apart.

## 3. Contracts (who)

**There is no route.** CIRISServer v0.7.5 does not link NodeCore (`Cargo.toml:123`:
"ciris-node-core — folds in at Server 1.0"), and none of the 242 routes in its
`python/ciris_server/routes.tsv` serves an event, its state, its counts or its
RSVPs (`GET /v1/calls/events` is the calls ringing stream, `src/call_routes.rs:2828`,
not this card's). A path the node does not serve goes on to the node's AI
assistant where one is loaded (`src/compose.rs:1612-1626`, "THE BRAIN
FALLBACK"); the assistant hands it back, and the node answers 404 "no such
route on this node or its brain" (`src/proxy.rs:127-128`). A node with no AI
assistant mounts no fallback and answers a 404 with no body. Neither carries a
reason id, so the draft reads both as `not_served` (CSD-135 §3 reads the same
path the same way). CIRISAgent 3.0.13 has no event or RSVP route. A route the
server serves answers a refusal as `{error, reason_id, detail}`
(`src/accord_invoke.rs:94`), which is what the draft's `keyed_on: reason_id`
reads.

| value | endpoint | owner | state |
|---|---|---|---|
| the listing | no route; NodeCore library function `build_event_listing_payload` (`src/ingest.rs:1834`), `ingest_event_listing` (`:3427`); Python `build_event_listing_payload` (`src/python.rs:745`) | CIRISNodeCore; CIRISServer folds NodeCore at Server 1.0 | **missing** |
| lifecycle state (with cancel and move folded in) | no route and **no function**: no compose reads `event:lifecycle:*`, `withdraws` and `supersedes` together for a listing (`src/compose.rs` names no event listing; its only `WaEvent` is the wise authority's) | CIRISNodeCore | **missing** |
| organiser's count; attendance | no route; `scores` rows on `event:rsvp_count`, `event:attendance` (CC 3.3.8) | CIRISNodeCore | **missing** |
| RSVP (send, withdraw, list) | no route and no function; a `topical_relation:rsvps` row from the attendee (CC 3.3.8, CC 3.3.11, `SCHEMA.md:1343`) | CIRISNodeCore | **missing** |
| ticket transfer | spec only: `delegates_to` (`SCHEMA.md:1177`) | CIRISNodeCore | **missing**; out of scope for this card |

## 4. Flow (how)

Every tag is `proposed:`. Open a cancelled event:

```yaml
expect:
  state: populated
  one_of: {"proposed:txt_events_state": ["Cancelled"]}
  absent: ["proposed:btn_events_rsvp"]
```

On a node without the route, which is every node today:

```yaml
expect:
  visible: ["proposed:state_events_event__not_on_this_node", "proposed:state_events_lifecycle__not_on_this_node"]
  absent:  ["proposed:txt_events_state", "proposed:btn_events_rsvp"]
```

## 5. QA plan

Not drivable until a screen exists. Everything in §2.1 is read from source; no
claim was observed on a node. When routes exist: one listing cancelled by
`withdraws` with no lifecycle row, one moved by `supersedes`; assert both
banners, and assert that a failed lifecycle read never draws "Open" and never
offers "I'm going". Assert that "I'm going" puts down one row only from its
sheet's confirm (or in one step, if question 3 rules it into the event's
circle), that taking it back is one step and is offered on the cancelled event,
and that the organiser's count and the known count are never one number.

## 6. Status and asks

Sketched. The page is written as a CSD5 draft (§2.1); no screen draws it.

Open questions, each with who decides:

1. **The lifecycle compose's answer**: the six states the draft reads, and the
   superseding listing's fields on a move. Decides: CIRISNodeCore, when it
   writes the compose.
2. **What an RSVP row says.** CC names the family (`topical_relation:rsvps`) and
   calls `topical_relation` an inter-content edge (CC 3.3.11), while an RSVP is
   a person's row about an event; CC states no value beyond "going" (no "maybe",
   no "not going" short of a withdraw). Decides: CIRISConstitution.
3. **Where an RSVP is placed.** Neither CC nor this card says. In the event's
   own circle, where the page is opened, it does not widen and takes one step;
   at `self` likewise; anywhere wider it widens and keeps the ConfirmSheet
   (section 1). Until it is ruled the draft names no scope and keeps the sheet.
   Also where an RSVP to an event at `species` or `biosphere` goes. Decides:
   CIRISConstitution for the placement rule, the client lead for whether the
   page offers more than one.
4. **RSVP under each ticket policy** (`approval_required`, `invitation_only`,
   `paid`): whether "I'm going" is a request, is refused, or is the same row.
   Decides: CIRISNodeCore, then the client lead.
5. **RSVP to a moved event**: whether it names the old listing or the new one,
   and whether existing RSVPs carry over. Decides: CIRISNodeCore.
6. **An age rule for saying you will be somewhere.** The adults-only rule
   covers starting and joining rooms and communities, and an RSVP is neither;
   an RSVP to an in-person event still tells a circle where and when a person
   will be. Decides: the owner (a safety policy).

Asks, one repo each:

* **CIRISNodeCore**: a compose that returns a listing's current state from
  `event:lifecycle:*`, `withdraws` and `supersedes`, with the superseding
  listing's fields; a read of an event's `event:rsvp_count` and
  `event:attendance` rows; an RSVP list, attest and withdraw on
  `topical_relation:rsvps`; a list read of events by circle and time.
* **CIRISServer**: the event, its state, its counts and its RSVPs as routes at
  Server 1.0, refusals in the `{error, reason_id, detail}` envelope its other
  routes use, and an RSVP write.
* **CIRISConstitution**: questions 2 and 3.
