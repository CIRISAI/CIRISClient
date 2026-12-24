# CSD-049 — What this node has sent, received and is still carrying (the Queue tile)

**CSD**: CSD-049 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the route map
**Covers**: `Screen.NetworkQueue` (`ui/screens/federation/NetworkQueueScreen.kt` + `viewmodels/federation/NetworkQueueViewModel.kt`)
**Reads with**: **CSD-048** (the Interfaces tile: the same snapshot per medium — two doors, CSD-048 §6), CSD-051 (the hub)
**Flow**: `testing/flows/drafts/csd-049-network-queue.yaml` (floor `>=0.5.225`)

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can see whether this node is actually moving records: what it has
sent and received on the application plane, what is still queued, what failed,
and — separately, because the first four say nothing about it — whether
replication is carrying records to and from peers. A counter nobody read is
never drawn as 0.**

Serves **Fidelity and Transparency** (CC 1.11 `fidelity`: "Provide accurate,
clear, complete, and truthful information"): every figure is the node's own
report, polled every 5 s, and never invented. This card cited CC 3.1.9 before;
at the pinned CIRISConstitution (`6fb9dae`) that section is the `node`
namespace, not this principle. On a 0.5.x node the node's own `plane_note` was
the mission in the node's words: the envelope counters "are the APPLICATION
plane … anti-entropy replication increments none of them, so 0 there says
nothing about carriage". A card that showed only the four counters would tell
an operator a silent node was healthy (CIRISServer#377).

**Where this stands.** A node on 0.6 or later (edition 2) has no application
plane and no durable queue. Its answer keeps 0.5's member names and fills each
family with edge 47 row counters (§3.2). The served replication total is one
of the sent figure's own counters: `replication_envelopes_served_total` is the
`mesh_row_served` that `envelopes_sent_total` also holds. The applied total
is edge 47's admit and apply counters, which no drawn figure holds. It sends no queue
depth (`null`, named in `unsourced`) and neither replication standing. So on
every such node the queue depth is "—", and the replication card says the node
does not report replication. What the two-plane split is for on those nodes is
open (§6.3, question 1).

## 2. Surface (what)

```yaml csd:surface
surface: null
screen: NetworkQueue
flow_only: true
entry: More, this device (CSD-149 §2.7) → the Network hub, the row labelled Global Commons (CSD-051) → the Queue tile (`NetworkTile.QUEUE`, `tile_federation_queue`). The old grid of circles and tabs is deleted (`ui/shell/DestinationsShell.kt`, CIRISClient#547 phase 2), so the screen is drawn only inside the shell
```

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:durable_queue_depth
    use: display-only
    type: int
    example: 3
    renders: "Queued: 3 — or '—' when the node sent no number: before the first snapshot is read, and always on a node on 0.6 or later, which serves null and names it in `unsourced`"
    tag: text_queue_depth
  - ceg: x_private:envelopes_sent_total
    use: display-only
    type: int
    example: 120
    renders: "Sent: 120 (summed over the family's keys: envelope kinds on 0.5.x, edge 47 row counters on 0.6 or later)"
    tag: text_envelopes_sent
  - ceg: x_private:envelopes_received_total
    use: display-only
    type: int
    example: 98
    renders: "Received: 98"
    tag: text_envelopes_received
  - ceg: x_private:send_failures_total
    use: display-only
    type: int
    example: 0
    renders: "Send failures: 0, warning-toned when > 0; '—' when not read"
    tag: text_send_failures
  - ceg: x_private:carriage_standing
    use: display-only
    type: "enum[unreadable,not_exercised,idle,moving,withholding]"
    example: "moving"
    renders: "Sending records to peers — Moving; 'Not tried yet (untested, not clean)' for not_exercised; the raw token when unknown. Sent by 0.5.x nodes with the replication plane only; no node on 0.6 or later sends it"
    tag: text_carriage_standing
  - ceg: x_private:receive_standing
    use: display-only
    type: "enum[unreadable,not_exercised,idle,converged,applying,refusing]"
    example: "converged"
    renders: "Receiving records from peers — Up to date. As carriage_standing: 0.5.x only"
    tag: text_receive_standing
  - ceg: x_private:replication_served_total
    use: display-only
    type: int
    example: 15
    renders: "Records served: 15 (summed over kinds), drawn with the two standings; '—' when the node did not send it"
    tag: text_replication_served
  - ceg: x_private:replication_applied_total
    use: display-only
    type: int
    example: 4
    renders: "Records applied: 4"
    tag: text_replication_applied
```

```yaml csd:states
populated: {tag: text_queue_depth, renders: "the page: the three top figures, the replication card, the two failure counts and the throughput card"}
empty:     {tag: text_replication_not_reported, renders: "'This device does not report replication yet … not the same as nothing moving' — the replication card on a node that sends no replication standing (every node on 0.6 or later, and a 0.5.x node older than the plane fields); the counters above still render"}
loading:   {tag: "proposed:state_federation_queue_snapshot__loading", renders: "a read is out and no snapshot is held. Today a CircularProgressIndicator that registers no tag (section 2.2)"}
error:     {tag: federation_queue_error, renders: "the read-failure block in place of the whole page when no snapshot was ever read: 'Couldn't read this'. A 404 is drawn today as federation_queue_not_on_this_node, a second block (section 2.2). A later poll that fails keeps the last reading beneath an untagged card holding the exception's text (section 2.2)"}
refused:   {tag: "proposed:state_federation_queue_snapshot__refused", renders: "the operator gate's 401 or 403, to a caller that is off the node's host and holds no owner session. Not built: drawn today as the error block (section 2.2)"}
idle:      {tag: "proposed:state_federation_queue_snapshot__idle", renders: "before the screen's first ask. The read is asked as the screen opens; the code draws the whole page, dashes and the not-reported line, in that first frame (section 2.2)"}
```

### 2.1 The screen as a function of its inputs (CSD/5)

One read decides this screen: `snapshot`, the node's `GET
/v1/federation/metrics`. It is asked when the screen is composed, again every
5 s while the screen is drawn, and when the person presses refresh. There is no
local state, no write and nothing to confirm. The screen reads no `circle`,
`window` or `mode`: the route is the node's on every install, an AI assistant's
or not. It does not read the federation event stream
(`/v1/federation/events/{channel}`, not mounted at v0.7.5) or any other route,
and it does not ask which edition the node is: both editions serve this route
in one envelope, and what differs is which members carry a reading (§3.2).

**What an answer carries that changes the drawing.** The figures of the top row,
the failures and the throughput are drawn from every answer: each family is a
JSON object on both lines, and the client sums its values. Three facts decide
the rest:

| carried | true when | false when |
|---|---|---|
| `answer` | `figures`: a 200 | `denied`: the operator gate's 401 or 403 (§3.3) |
| `depth` | `durable_queue_depth` is a number (a 0.5.x node from 0.5.223 that could count its queue; before that a per-class map, which the client sums) | it is `null`: always on 0.6 or later (`unsourced`), and on a 0.5.x node that could not count it |
| `plane` | the node sent a replication standing: a 0.5.x node with the replication plane | it sent neither: every node on 0.6 or later (the server's FSD, §2: "are not served", and §7: "not served on 0.6 and stay null") and a 0.5.x node older than the plane |

The queue depth is a Metric that shows a number only when the node sent one
(L4, carried in part from CIRISConstitution `manifests/choice_item.cddl`,
`fact.provenance`, and `manifests/view.cddl`, `kind`: a `not_sent` fact is not
a value); otherwise it keeps its place and draws the not-read glyph, an em dash
(`NOT_READ`, `ui/screens/ReadFailure.kt:54`). The replication card draws the two
standings, by token, and the served and applied totals when the node sent a
standing, and the line that the node does not report replication when it sent
neither. That is what the code does, and it is the card's ruling for a 0.5.x
node. On a node on 0.6 or later the totals are sent and not drawn. For the
served total that hides nothing, because it is a counter the sent figure
already holds; the applied total (`mesh_row_admitted` and the accord applied
counters, §3.2) is in no figure the screen draws. Whether to draw them is §6.3,
question 1.

The block's state follows the outcome of the read and nothing else: `error` is
drawn only for a read that failed, `loading` only while one is out, `refused`
only for the gate's answer. That is the half of L3 a card owns; it has no
CIRISConstitution source (`CSD5_GUIDE.md`, "The laws, by where each comes
from").

```yaml csd:inputs
reads:
  # GET /v1/federation/metrics at the node's own address, with the session's bearer when there is one
  # (`getFederationMetrics`, CIRISApiClient.kt:3450-3471), called at NetworkQueueViewModel.kt:58 (the open and the refresh)
  # and :66-68 (the poll, every 5 s). The route is the node's (CIRISServer v0.7.5 routes.tsv:123; `/v1/federation` is a
  # node prefix no brain proxies, src/federation_surface.rs:19-20), so a device with an AI assistant and one without get
  # the same answers. The operator gate stands in front of it (src/federation_surface.rs:104-115,
  # src/auth/operator_gate.rs:35-47): a caller on the node's own host passes with no session
  # (src/auth/loopback.rs:38-42), any other needs the owner's session.
  #   figures   200 {data: {...}} for every caller the gate lets through: the handler has no refusal
  #             (src/federation_surface.rs:183-185). The body (:190-258) holds every 0.5 family as a JSON object of the
  #             edge 47 tokens folded into it (FAMILY_TOKENS, :66-86), `durable_queue_depth: null` (:200),
  #             `mesh_started`, `unsourced`, `plane_note`, `metrics_totals` (:202-214), and no `carriage_standing` or
  #             `receive_standing`. A 0.5.x node's body was read by this card at 0.5.217 and not read again for this
  #             pass (section 3.2).
  #   denied    the gate's answer to a caller off the host: 401 {"error": "missing bearer session token"} or
  #             {"error": "invalid or expired session"}, 403 {"error": "federation peer sideband writes require the owner
  #             (SYSTEM_ADMIN) role"} (src/federation_peers.rs:172-201). A sentence and no reason id (`err`, :114-116),
  #             so it is not named `refused` here and nothing is keyed on it (CIRISServer#1053).
  # `depth`: durable_queue_depth is a number (or a 0.5 per-class map, which getQueueDepth sums). `plane`: the node sent a
  # replication standing.
  # A 5xx (the gate's 503 {"error": "store: ..."} included) and a 404 carry no reason id, on a route every supported node
  # serves: they are `failed`, as a timeout and a body that does not decode are.
  snapshot:
    via: {verb: GET, path: /v1/federation/metrics}
    of: []
    carries:
      answer: {type: enum, values: [figures, denied]}
      depth:  {type: bool, facet: data}
      plane:  {type: bool, facet: data}
    where:
      # The gate's refusal carries no snapshot.
      - "answered or (not snapshot.depth and not snapshot.plane)"
defs:
  answered: "snapshot.answer = figures"
  has:      "snapshot = ok and snapshot.answer = figures"
```

```yaml csd:view
flow: federation_queue
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkQueueScreen.kt
instances:
  - {id: page, primitive: CardShell, was: screen_federation_queue}
  # One block for the one read. `refused` is the gate's 401 or 403, which has no reason token to draw (section 3.3).
  - id: snapshot
    primitive: StateBlock
    of: snapshot
    states:
      idle:      "snapshot = idle"
      loading:   "snapshot = pending"
      error:     "snapshot = failed"
      refused:   "snapshot = ok and snapshot.answer = denied"
      populated: has
    was: {error: [federation_queue_error, federation_queue_not_on_this_node]}
    was_why: "a failed read is one state; the code draws a 404 in a second block, federation_queue_not_on_this_node, and every supported node serves this route, so a 404 here is the same failed read"
  # The top row. The depth shows a number only when the node sent one (L4); the two counts are the sums of their
  # families, which every answer holds.
  - {id: depth, primitive: Metric, of: snapshot, present: has, shown: "has and snapshot.depth", sent: snapshot.depth, was: text_queue_depth}
  - {id: sent, primitive: Metric, of: snapshot, present: has, shown: has, was: text_envelopes_sent}
  - {id: received, primitive: Metric, of: snapshot, present: has, shown: has, was: text_envelopes_received}
  # The replication card: the two standings and the two totals when the node sent a standing, the not-reported line
  # when it sent neither.
  - {id: replication, primitive: CardShell, of: snapshot, present: has, was: card_queue_replication}
  - {id: not_reported, primitive: FieldRow, of: snapshot, present: "has and not snapshot.plane", was: text_replication_not_reported}
  - {id: carriage, primitive: Chip, of: snapshot, present: "has and snapshot.plane", was: text_carriage_standing}
  - {id: receive, primitive: Chip, of: snapshot, present: "has and snapshot.plane", was: text_receive_standing}
  - {id: served, primitive: Metric, of: snapshot, present: "has and snapshot.plane", shown: "has and snapshot.plane", sent: snapshot.plane, was: text_replication_served}
  - {id: applied, primitive: Metric, of: snapshot, present: "has and snapshot.plane", shown: "has and snapshot.plane", sent: snapshot.plane, was: text_replication_applied}
  # The failures and the throughput.
  - {id: send_failures, primitive: Metric, of: snapshot, present: has, shown: has, was: text_send_failures}
  - {id: verify_failures, primitive: Metric, of: snapshot, present: has, shown: has, was: text_verify_failures}
  - {id: bytes_in, primitive: Metric, of: snapshot, present: has, shown: has}
  - {id: bytes_out, primitive: Metric, of: snapshot, present: has, shown: has}
```

```yaml csd:acts
acts:
  # The screen asks when it is composed, and again every 5 s while it is drawn. Neither is a control.
  - {id: entry, present: "snapshot = idle", effect: [{ask: snapshot}]}
  - {id: poll, present: "snapshot in [ok, failed]", effect: [{ask: snapshot}]}
  # The top bar's refresh: always drawn and always enabled. It asks again and sends nothing.
  - {id: refresh, effect: [{ask: snapshot}]}
```

**Reading the blocks.** Nothing on this screen writes: it reads one route and
draws what came back. While no answer is held the block is idle, loading or in
error, and no figure is drawn. Once the node has answered with a snapshot,
every figure is drawn; the queue depth is a number only when the node sent one,
and on a node on 0.6 or later it never does. The replication card's body
follows whether the node sent a standing. The gate's refusal is its own state,
not a failed read. The way back out is the shell's (CSD-149), not this card's.

**What the model does not follow** (`CSD5.md` §6). Time: the 5 s between two
polls, and two reads in flight at once. The words of a sentence, the format of
a figure, the warning tone of a failure count above zero, and the proportions
of the sent and received bar. A standing's token beyond sent or not: the screen
draws a known token in words and an unknown one as sent. Each standing apart:
the model has one fact for both, and the code draws the body when either is
sent and "—" for the other. Asking again drops the answer first, so between
two answers of the 5 s read the model draws `loading`; the code keeps the page,
and for a timed read the code is right (§2.2, `poll-keeps-answer`). Past its
background grace the app holds every request until it is visible again
(`AppVisibilityGate`, `CIRISApiClient.kt`), so the 5 s read does not leave then.

**Tags.** This card renames nothing in the Kotlin; `was:` records what the
screen has today.

| today (`NetworkQueueScreen.kt`) | derived |
|---|---|
| `screen_federation_queue` | `card_federation_queue_page` |
| `btn_federation_queue_refresh` | the same |
| `federation_queue_error`, `federation_queue_not_on_this_node` | `state_federation_queue_snapshot__error` |
| `text_queue_depth`, `text_envelopes_sent`, `text_envelopes_received` | `stat_federation_queue_depth`, `stat_federation_queue_sent`, `stat_federation_queue_received` |
| `card_queue_replication` | `card_federation_queue_replication` |
| `text_replication_not_reported` | `txt_federation_queue_not_reported` |
| `text_carriage_standing`, `text_receive_standing` | `chip_federation_queue_carriage`, `chip_federation_queue_receive` |
| `text_replication_served`, `text_replication_applied` | `stat_federation_queue_served`, `stat_federation_queue_applied` |
| `text_send_failures`, `text_verify_failures` | `stat_federation_queue_send_failures`, `stat_federation_queue_verify_failures` |

Not in the Kotlin today: the block's root `state_federation_queue_snapshot` and
its `__idle`, `__loading`, `__refused` and `__populated` bodies, and the two
throughput figures (`stat_federation_queue_bytes_in`,
`stat_federation_queue_bytes_out`). `entry` and `poll` are not controls and
draw nothing.

A rename touches the draft flow and two other repositories' tag lists, which
name these tags: CIRISAgent
`tools/qa_runner/modules/web_ui/federation_screen_tags.py` and CIRISServer
`qa/qa_runner/modules/web_ui/federation_screen_tags.py`.

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than §2 and §2.1
say, with a pattern that holds while it is so. `check_csd_code_gaps.py` fails
when an entry's pattern stops holding, so closing a gap means deleting its
entry in the same commit.

```yaml csd:code_gaps
- id: gate-refusal-drawn-as-failed-read
  card: 'the operator gate''s 401 or 403 is an answer and draws the refused state, state_federation_queue_snapshot__refused, with the sentence its status names (section 3.3)'
  code: 'getFederationMetrics throws a RuntimeException for every status that is not 2xx and drops the body, so a refusal draws federation_queue_error, Couldn''t read this, with Try refreshing under it and, as its detail line, the exception''s English: Federation metrics fetch failed: 401 Unauthorized'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkQueueScreen.kt
  open_until: 'state_federation_queue_snapshot__refused'
  blocked_on: 'CIRISServer#1053: the operator gate''s refusals carry no reason id'
- id: bare-404-drawn-as-not-on-this-node
  card: 'a 404 with no reason id on this route is a failed read and draws the error state: every supported node serves the route'
  code: 'ReadFailure.of reads the 404 in the exception''s message as an absent route, and ReadFailureBlock draws federation_queue_not_on_this_node with mobile.state_not_on_this_node, which says the thing belongs to an AI assistant and this device runs without one; that is not true of a route the node serves'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkQueueScreen.kt
  open_while: 'tagPrefix = "federation_queue"'
- id: page-drawn-before-the-first-read
  card: 'before the first read is asked the block is idle, and no figure, no dash and no not-reported line is drawn as the answer (CSD/5 L3)'
  code: 'with no snapshot, no read in flight and no failure the screen draws the whole page, which is the first frame, before refreshNow has set the loading flag: every figure as —, the replication card''s line that this device does not report replication, and the bar''s legend as Sent: 0 and Received: 0'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkQueueScreen.kt
  open_until: 'state_federation_queue_snapshot__idle'
- id: legend-draws-unread-as-zero
  card: 'a count nobody read is never drawn as 0 (section 1)'
  code: 'SentReceivedBar is given the two counts with ?: 0L, so its legend draws Sent: 0 and Received: 0 whenever no snapshot is held and the page is drawn'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkQueueScreen.kt
  open_while: 'sent = vm\.envelopesSent \?: 0L'
- id: loading-untagged
  card: 'the block says its state in a tag, state_federation_queue_snapshot, with state_federation_queue_snapshot__loading while a read is out'
  code: 'loading is a CircularProgressIndicator with no tag, and no tag carries the state as its value, so a flow cannot tell a pending read from a blank screen'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkQueueScreen.kt
  open_until: 'state_federation_queue_snapshot__loading'
- id: failed-reread-keeps-counters
  card: 'a read that fails draws the error state and no figure (CSD/5 L3, whose named break is the last answer left on screen under an error). For a timed read that fails, section 6.3 question 2 is open; exception text over old figures is neither answer'
  code: 'after a failed poll or refresh the last snapshot stays drawn, with the exception''s English in an untagged card above it (the error banner); the next read clears that text when it starts, so on a node that keeps failing it goes and comes back every 5 s'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkQueueScreen.kt
  open_while: 'error\?\.let \{ msg ->'
- id: refresh-keeps-counters
  card: 'the person''s refresh is a read like the first: while it is out the block is loading, and no figure of the earlier answer is drawn as the answer (CSD/5 L3)'
  code: 'refreshNow goes straight to the read and keeps the snapshot, and the screen draws its progress indicator only while no snapshot is held, so after a press of refresh the old figures stay and nothing says a read is out'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/federation/NetworkQueueViewModel.kt
  open_while: 'fun refreshNow\(\) \{\s+viewModelScope\.launch \{\s+runRead\("getFederationMetrics"\)'
- id: poll-keeps-answer
  card: 'the 5 s read is an `ask`, and the model''s `ask` drops the old answer first (CSD/5 L3): as modelled the figures go and the block is loading on every timed read'
  code: 'the timed read keeps the snapshot while it is out. The code is right for a timed read; the model cannot say so (CSD5 section 6, CIRISConstitution#284). Build the code''s behaviour, not the flicker. What a timed read that fails leaves on screen is the gap failed-reread-keeps-counters'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/federation/NetworkQueueViewModel.kt
  open_while: 'runRead\("getFederationMetrics:auto"\)'
  blocked_on: 'CIRISConstitution#284: a timed read that keeps its answer cannot be written in CSD/5 yet'
- id: two-reads-at-open
  card: 'the screen asks once when it is composed'
  code: 'the composition calls refreshNow and startAutoRefresh together and the loop reads at once, so two reads go out at open, and the first to end clears the loading flag while the other is still out'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkQueueScreen.kt
  open_while: 'vm\.refreshNow\(\)\s+vm\.startAutoRefresh'
- id: figures-tagged-as-text
  card: 'each figure is a Metric with its own stat_ tag (stat_federation_queue_depth and the rest of section 2.1), the throughput figures included, and the two standings are chips'
  code: 'the figures carry text_ tags, the replication card card_queue_replication, and bytes in and bytes out carry none, so no flow can read the throughput'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkQueueScreen.kt
  open_until: 'stat_federation_queue_bytes_in'
```

## 3. Contracts (who)

Read from source for this pass: CIRISServer v0.7.5 and CIRISAgent v3.0.13.
Nothing here was observed on a node (§5). The 0.5 column is this card's
earlier reading at CIRISServer 0.5.217, not read again for this pass.

### 3.1 The route

| value | endpoint | owner | state |
|---|---|---|---|
| the snapshot | `GET /v1/federation/metrics` → `{data: {envelopes_sent_total, envelopes_received_total, send_failures_total, verify_failures_total, durable_queue_depth, durable_enqueued_total, transport_bytes_in_total, transport_bytes_out_total, peer_reachability_ratio, inline_text_subscriber_count, replication_envelopes_served_total, replication_applied_total, mesh_started, edge_version, unsourced, plane_note, metrics_totals, host, persist_ask, replication_sessions}}` | CIRISServer: `src/federation_surface.rs:104-115` (the router, behind `require_operator`), `:183-185` (the handler), `:190-258` (the body); `routes.tsv:123`. A node prefix no brain proxies (`:19-20`) | live: `getFederationMetrics` (`CIRISApiClient.kt:3450-3471`, the node's address), polled every 5 s |
| the standing vocabularies | `carriage_standing` ∈ `unreadable|not_exercised|idle|moving|withholding`; `receive_standing` ∈ `unreadable|not_exercised|idle|converged|applying|refusing` (`src/operator_surface.rs:391-421`, `:486-525` at 0.5.217) | CIRISServer | 0.5.x only. Not served on 0.6 or later (the server's `FSD/SERVER_0_6_REV22_FEDERATION_SURFACE.md` §2 and §7: "not served on 0.6 and stay null") |
| the fields the screen does not draw | `withholds_by_reason`, `apply_refusals_by_kind`, `replication_round_routing`, `bootstrap_door_outcomes`, `blob_route_refusals` (0.5.x); `mesh_started`, `unsourced`, `metrics_totals`, `host`, `persist_ask`, `replication_sessions` (0.6 or later) | CIRISServer | not modelled. The 0.5 maps belong to the diagnostics tile (`Screen.NetworkDiagnostics`, no CSD in this group); the client's model of the answer has no field for the 0.6 members (`models/federation/FederationMetrics.kt`) |

The route is the node's on both lines, below the oldest node the app supports;
on the 0.6 line it came back at rev 22 (the server's FSD, §1-§2), before any
build numbered 0.6. A 404 is therefore not a fact about a supported node, and
this card draws it as a failed read. The remote-device view reads the same body
for another device the person owns over the mesh relay
(`RemoteNodeViewModel.kt`); that screen is not this card's.

### 3.2 What each figure is, on each line

| drawn | a 0.5.x node (read at 0.5.217) | a node on 0.6 or later (read at v0.7.5) |
|---|---|---|
| queue depth | rows resident in the durable queue, one number since 0.5.223 (a per-class map before, which `getQueueDepth` sums); `null` when it could not count them | always `null`, named in `unsourced` (`src/federation_surface.rs:90-95`, `:200`): "47 has no durable outbound queue" (the server's FSD, §3). Drawn "—" |
| sent / received | application envelopes by kind; replication increments neither (`plane_note`) | the sum of edge 47 row counters: rows served plus accord rows and objects sent, rows received plus accord rows and objects received (`:67-71`). "47 has no application envelope" (the server's FSD, §3). `mesh_row_served` is in both `envelopes_sent_total` and `replication_envelopes_served_total` (`:67`, `:84`) |
| send / verify failures | by transport and cause | `mesh_node_send_failed`, `mesh_peer_send_seal_failed`, `blob_wire_send_failed`; `seal_open_failed`, `seal_replayed`, `seal_truncated`, `mesh_request_bad_proof` (`:72-79`) |
| bytes in / out | application envelope bytes | body bytes of rows received and served (`:81-82`) |
| the two standings | sent | not sent: the replication card draws the not-reported line |
| records served / applied | sent, drawn with the standings | sent (`mesh_row_served`; `mesh_row_admitted` and the accord applied counters, `:84-85`) and not drawn, because no standing is sent |

On 0.6 or later a token edge has not booked yet is absent from its family, and
edge's reader takes a missing counter as zero (the server's FSD, §2). With no
mesh running every family is `{}` and `mesh_started` is `false` (`:190-202`);
the screen draws those sums as 0, and does not read `mesh_started` (§6.3,
question 1).

### 3.3 The gate in front of it

`require_operator` (`src/auth/operator_gate.rs:35-47`) lets a caller on the
node's own host through with no session (`src/auth/loopback.rs:38-42`): the app
on a phone, and on a desktop that runs its own node. Any other caller needs the
owner's session (`require_owner_session`, `src/federation_peers.rs:172-201`),
and gets one of:

| status | body | drawn |
|---|---|---|
| 401 | `{"error": "missing bearer session token"}` (`:181-186`) | `refused`, `auth.not_signed_in` |
| 401 | `{"error": "invalid or expired session"}` (`:198`) | `refused`, `auth.session_expired` |
| 403 | `{"error": "federation peer sideband writes require the owner (SYSTEM_ADMIN) role"}` (`:194-197`) | `refused`, `auth.not_the_owner` |
| 503 | `{"error": "store: …"}` (`:199`) | `error` |

None carries a reason id (`err`, `:114-116`; CIRISServer#1053), and the 403's
sentence is about sideband writes on a read of metrics. CSD-048 §3.3 and §6.4
set out the same gate, the ids the server gives these answers at its other
owner gates, and the ask; this card shares them. Every one of these is drawn
today as a failed read (§2.2). The route has no 423 and no 429: no owner's stop
and no rate limiter stands in front of it at v0.7.5.

## 4. Flow (how)

Open the hub, tap the Queue tile.

```yaml
expect:
  state: populated
  visible: [screen_federation_queue, text_queue_depth, text_envelopes_sent, text_envelopes_received, card_queue_replication]
```

On a node on 0.6 or later (no queue depth, no standing):

```yaml
expect:
  visible: [text_queue_depth, text_replication_not_reported]
  absent: [text_carriage_standing, text_receive_standing]
```

On a 0.5.x node that reports the replication plane:

```yaml
expect:
  visible: [text_carriage_standing, text_receive_standing]
  one_of: {text_carriage_standing: [unreadable, not_exercised, idle, moving, withholding]}
```

With the node down:

```yaml
expect:
  state: error
  visible: [federation_queue_error]
  absent: [text_queue_depth]
```

## 5. QA plan

Flow written (`testing/flows/drafts/csd-049-network-queue.yaml`, floor `>=0.5.225`); it promotes to `testable` when it runs on the matrix. **It stays in `drafts/`:** `Screen.NetworkQueue` is flow-only — `nav_map` derives no hop to it, so the runner waits for it after sign-in reaches Contacts, and the flow is `cannot-start` (red) on every leg. To move it: start on LayerGlobalCommons and tap its queue tile (`tile_federation_queue`), as csd-047 does.

**Before the flow is promoted.** Its step `a_read_counter_is_a_number` runs
whenever `text_queue_depth` is drawn and expects a number, and on every node on
0.6 or later the depth is "—" (§3.2): the step runs and fails. It needs a 0.5.x
node that counts its queue, or a `requires:` on a number. Its step
`the_replication_plane_has_a_standing` is skipped on every such node, because
the not-reported line is drawn. The flow drives today's tags; §2.1 renames
none.

**Platforms.** All five.

**Not tested here.** The 0.5.x diagnostic maps and the 0.6 members the screen
does not draw (§3.1); the sent/received bar's proportions.

**Observed on a node, and read from source.** Nothing in this card was
observed on a node. Read from source: CIRISServer v0.7.5
(`src/federation_surface.rs`, `src/auth/operator_gate.rs`,
`src/auth/loopback.rs`, `src/federation_peers.rs`, `src/mesh_runtime.rs`,
`FSD/SERVER_0_6_REV22_FEDERATION_SURFACE.md`, `routes.tsv`); the client
(`NetworkQueueScreen.kt`, `NetworkQueueViewModel.kt`,
`BaseFederationViewModel.kt`, `ui/screens/ReadFailure.kt`,
`models/federation/FederationMetrics.kt`, `CIRISApiClient.kt:3450-3471`,
`CIRISApp.kt` where the tile opens the screen). The `where:` clause of §2.1
follows the gate's bodies (§3.3). The 0.5.x shape, the standings and their
vocabularies are this card's earlier reading at 0.5.217 and were not read
again.

**Unit tests.** `NetworkScreensHonestyTest` (commonTest) holds, on a probe of
the base view model every Network screen shares, that a failed primary read is
recorded and a later success clears it. No test gives this view model an answer
in the 0.6 shape, a refusal, or a read that fails while a snapshot is held.

## 6. Delta — card vs API vs CC

* **Every field the card draws is read — fixed** (§3), including the subscriber
  count under the key the node sends (not drawn on this screen).
* **No zeros where nothing was read — fixed for the figures, not for the
  bar's legend.** Every figure is null until read and drawn as `—`; the legend
  under the sent and received bar draws 0 (§2.2, `legend-draws-unread-as-zero`).
* **The plane that carries records is shown — on a 0.5.x node.** The card
  shows carriage and receive standings and the replication totals, with the
  node's caveat that the application counters say nothing about them. No node
  on 0.6 or later sends a standing (§3.2).
* **Two doors with CSD-048**, stated there and here.

### 6.1 Sentences the bundle does not have

`refused` needs none: §3.3 names the three the bundle has. The not-reported
line (`network.queue.replication.not_reported`, "This device does not report
replication yet …") is true of what a node on 0.6 or later sends, and depends
on §6.3, question 1: if the totals are drawn without the standings, the line
and the note under the totals ("The two standings here do") need new words.

### 6.2 Defects outside the model

The view model is made with `remember { NetworkQueueViewModel(apiClient) }`
(`NetworkQueueScreen.kt:66`): a fresh one each visit, so each visit starts
idle, as the model has it. It is owned by no `ViewModelStore`, so `onCleared`
never runs; the composition's `onDispose` stops the poll, which is what
matters. The `onIssueClick` parameter is taken and never used.

### 6.3 Open questions

1. **What the Queue tile says on a node on 0.6 or later.** The mission's two
   planes are 0.5's. Edge 47 has no application envelope and no durable queue;
   the sent and received counts include the rows replication serves and
   receives; the served replication total is one of the sent count's own
   counters, and the applied total (rows admitted, accord rows and objects
   applied) is drawn nowhere (§3.2). The tile can be redrawn over what the node sends (one plane of row
   counters, with `mesh_started` read so that a node with no mesh does not draw
   its empty families as 0, and the served and applied totals drawn without
   standings), wait for the standings to come back, or leave the hub until
   then. Decides: the client lead, once CIRISServer says whether edge 47 will
   report carriage and receive standings. Until then this card draws what the
   code draws: "—" for the depth and the not-reported line.
2. **What a timed read leaves on screen.** CSD-048 §6.3 question 3, the same
   for this screen: as modelled a timed read that fails draws the error state
   and no figure; the code keeps the last figures under the exception's text.
   Decides: CIRISConstitution for the grammar and StateBlock's `freshness`
   slot (CIRISConstitution#284); the client lead for what this screen draws
   meanwhile.

### 6.4 Asks to other repositories

1. **CIRISServer: the operator gate's refusals carry no reason id**
   (CIRISServer#1053; CSD-048 §6.4, ask 1).
2. **CIRISServer, with CIRISEdge: the replication standings on 0.6.** Whether
   edge 47 will report what `carriage_standing` and `receive_standing` said on
   0.5, or that it will not, so §6.3 question 1 can be decided.
