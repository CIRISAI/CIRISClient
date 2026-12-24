# CSD-048 — The transports this node carries traffic on (the Interfaces tile)

**CSD**: CSD-048 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the route map
**Covers**: `Screen.NetworkInterfaces` (`ui/screens/federation/NetworkInterfacesScreen.kt` + `viewmodels/federation/NetworkInterfacesViewModel.kt`)
**Reads with**: **CSD-049** (the Queue tile: the same `GET /v1/federation/metrics` snapshot, projected per plane instead of per medium — two doors, see §6), CSD-051 (the hub)
**Flow**: `testing/flows/drafts/csd-048-network-interfaces.yaml` (floor `>=0.5.225`)

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can see each medium this node moves bytes over — tcp, bluetooth,
lora, whatever the node reports — with bytes in, bytes out and how reachable
its peers are on it; and a medium the node reports nothing on is absent, not a
row of zeros.**

Serves **Fidelity and Transparency** (CC 1.11 `fidelity`: "Provide accurate,
clear, complete, and truthful information"): the transports are the node's own
report, polled every 10 s, projected and never invented. This card cited CC
3.1.9 before; at the pinned CIRISConstitution (`6fb9dae`) that section is the
`node` namespace, not this principle.

**Where this stands.** No node on 0.6 or later reports traffic per medium. Its
answer to this card's one read keeps the family names of 0.5 and keys them by
the name of an edge counter instead of by medium, and it names reachability
among the fields it has no source for (§3.2). On every such node the true
drawing is "this node counts nothing per medium" (§2.1, `not_on_this_node`),
and the rows of the mission are drawn only from a 0.5.x node. The code does not
tell the two answers apart yet: it draws the counter names as transports
(§6.1). What the tile is for on those nodes is open (§6.3, question 1).

## 2. Surface (what)

```yaml csd:surface
surface: null
screen: NetworkInterfaces
flow_only: true
entry: More, this device (CSD-149 §2.7) → the transport hub (CSD-051) → the Interfaces tile (`NetworkTile.INTERFACES`); on the old grid, Everyone › Rules › Global Commons
```

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:transport_id
    use: display-only
    type: string
    example: "tcp"
    renders: "one row per medium a per-medium answer names: the union of the keys of transport_bytes_in_total and transport_bytes_out_total and of the media in the reachability keys. An answer keyed by counter name names no medium and draws no row (section 2.1)"
    tag: "card_transport_{id}"
  - ceg: x_private:transport_bytes
    use: display-only
    type: int
    example: 48213
    renders: "bytes in and bytes out on the row, each a count since the node started. A number is drawn only when the node named this medium in that family; otherwise an em dash, never a zero (section 2.1, L4)"
    tag: "card_transport_{id}"
  - ceg: x_private:peer_reachability_ratio
    use: display-only
    type: float
    example: 0.75
    renders: "the mean of the per-peer ratios the node sent for that medium, with the number of peers it is taken over; an em dash and no number when the node sent none. The code draws the words 'Not yet measured' there (section 6.1)"
    tag: "card_transport_{id}"
```

```yaml csd:states
populated: {tag: card_transport_tcp, renders: "one row per medium a per-medium answer names; tcp on a 0.5.x node that carries tcp traffic"}
empty:     {tag: empty_interfaces, renders: "a per-medium answer that names no medium. The bundle's sentence is 'No transports configured.', which says more than the node did (section 6.1)"}
loading:   {tag: "proposed:state_federation_interfaces_list__loading", renders: "a read is out. Today a CircularProgressIndicator that registers nothing, drawn only while no rows are held (section 6.1)"}
error:     {tag: federation_interfaces_error, renders: "no answer, a 404 or a 5xx, or a body that does not decode: 'Couldn't read this', never the empty sentence. The code draws a 404 in a second block, federation_interfaces_not_on_this_node, and draws the gate's 401 or 403 here too (section 6.1)"}
refused:   {tag: "proposed:state_federation_interfaces_list__refused", renders: "the operator gate answered 401 or 403 to a caller that is off the node's host and holds no owner session. Not built: drawn today as the error block (section 6.1)"}
not_on_this_node: {tag: "proposed:state_federation_interfaces_list__not_on_this_node", renders: "the node answered and counts nothing per medium: every node on 0.6 or later. Not built: the code draws the node's counter names as rows (section 6.1)"}
```

### 2.1 The screen as a function of its inputs (CSD/5)

One read decides this screen: `metrics`. It is asked when the screen is
composed, again every 10 s while the screen is drawn, and when the person
presses refresh. There is no local state, no write and nothing to confirm. The
screen reads no `circle`, `window` or `mode`: the route is the node's on every
install.

An answer is one of three kinds, and the kind decides what is drawn:

| `metrics.kind` | what the node sent | drawn |
|---|---|---|
| `per_medium` | the three families keyed by medium: a 0.5.x node (§3.2) | one row per medium the answer names (`populated`), or `empty` when it names none |
| `per_token` | the families keyed by the name of an edge counter, reachability `{}` and named in `unsourced`: every node on 0.6 or later (§3.2) | `not_on_this_node`: the node answered, and it counts nothing per medium. No row |
| `denied` | the operator gate's 401 or 403, to a caller that is off the node's host and holds no owner session (§3.3) | `refused` |

No answer, a status this card names no body for, or a body that does not
decode is `failed`, and draws `error`.

The block's state follows the outcome of the read and nothing else: `empty` is
drawn only for an answer, `error` only for a read that failed, `loading` only
while one is out. That is the half of L3 a card owns. It has no CIRISConstitution
source: a read's transport outcome is the client's (`CSD5_GUIDE.md`, "The laws,
by where each comes from").

**A row is one medium.** It carries three figures, each a Metric: bytes in,
bytes out and reachability. A figure shows a number only when the node sent one
for that medium. That is L4, carried in part from CIRISConstitution
`manifests/choice_item.cddl` (`fact.provenance`) and `manifests/view.cddl`
(`kind`), where a `not_sent` fact is not a value. A figure the node did not
send keeps its line and draws the not-read glyph, an em dash, never a zero:
that is the registry's Metric, and the client has the glyph (`NOT_READ`,
`ui/screens/ReadFailure.kt:54`). The code draws `0 B` for a byte figure that
was not sent. For reachability it draws the words "Not yet measured"
(`network.interfaces.not_measured`): no number, and a promise of one that the
answer does not make (§6.1).

Reachability is the mean of the per-peer ratios the node sent for that medium,
drawn with the number of peers it is taken over. It is a projection of what was
sent, and the row says how many peers are in it.

**The model draws no status word.** The node sends none for a medium. The code
draws one of its own (§6.1; §6.3, question 2).

```yaml csd:inputs
reads:
  # GET /v1/federation/metrics at the node's own address, with the session's bearer when there is one
  # (`getFederationMetrics`, CIRISApiClient.kt:3417-3438). The route is the node's (CIRISServer v0.7.5 routes.tsv; no AI
  # assistant serves it). The operator gate stands in front of it (src/auth/operator_gate.rs:35-47): a caller on the
  # node's own host passes, any other needs the owner's session.
  #   denied      the gate's answer to a caller off the host: 401 `{"error": "missing bearer session token"}` or
  #               `"invalid or expired session"`, 403 `{"error": "... require the owner (SYSTEM_ADMIN) role"}`
  #               (src/federation_peers.rs:172-201). A sentence and no reason id (`err`, :114-116), so it is not
  #               named `refused` here and nothing is keyed on it.
  #   per_token   200 from an edition-2 node (0.6 and later; src/federation_surface.rs:190-214): the two byte families
  #               are keyed by the name of an edge counter (`mesh_row_received_bytes`, `mesh_row_served_bytes`,
  #               :81-82), `peer_reachability_ratio` is `{}` and is named in `unsourced` (:83, :90-95, :204). Told by
  #               the answer's own `metrics_totals` member (:214). No medium is named anywhere in it.
  #   per_medium  200 from a 0.5.x node: the three families are keyed by medium ("tcp"), reachability by
  #               "{peer_key_id}:{medium}". Read by this card at 0.5.217 (section 3); not read again for this pass.
  #               The server's FSD at v0.7.5 restates the byte families' 0.5 key as the transport id (REV22 FSD, s. 3).
  # `rows`: the answer names at least one medium. `bytes_in`, `bytes_out`, `reach`: that family names the row's medium.
  # A 5xx (the gate's 503 `store: ...` included) and a 404 carry no reason id, on a route every supported node serves:
  # they are `failed`, as a timeout and a body that does not decode are.
  metrics:
    via: {verb: GET, path: /v1/federation/metrics}
    of: []
    carries:
      kind:      {type: enum, values: [per_medium, per_token, denied]}
      rows:      {type: bool, facet: data}
      bytes_in:  {type: bool, facet: data}
      bytes_out: {type: bool, facet: data}
      reach:     {type: bool, facet: data}
    where:
      # A row is a medium, and only a per-medium answer names one.
      - "metrics.kind = per_medium or not metrics.rows"
      # The three are facts about a listed row.
      - "metrics.rows or (not metrics.bytes_in and not metrics.bytes_out and not metrics.reach)"
      # A medium is listed because one of the three families names it (`collateTransports`: the union of their keys).
      - "not metrics.rows or metrics.bytes_in or metrics.bytes_out or metrics.reach"
defs:
  listed:   "metrics = ok and metrics.kind = per_medium"
  has_rows: "listed and metrics.rows"
```

```yaml csd:view
flow: federation_interfaces
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkInterfacesScreen.kt
instances:
  - {id: page, primitive: CardShell, was: screen_federation_interfaces}
  # One block for the one read. `refused` is the gate's 401 or 403, which has no reason token to draw (section 3).
  # `not_on_this_node` is a node that answers and counts nothing per medium.
  - id: list
    primitive: StateBlock
    of: metrics
    states:
      idle:             "metrics = idle"
      loading:          "metrics = pending"
      error:            "metrics = failed"
      refused:          "metrics = ok and metrics.kind = denied"
      not_on_this_node: "metrics = ok and metrics.kind = per_token"
      empty:            "listed and not metrics.rows"
      populated:        has_rows
    was: {error: [federation_interfaces_error, federation_interfaces_not_on_this_node], empty: empty_interfaces}
    was_why: "a failed read is one state; the code draws a 404 in a second block, federation_interfaces_not_on_this_node, and every supported node serves this route, so a 404 here is the same failed read"
  # One row per medium the answer names. The three figures are on every row; each shows a number only when the node
  # sent one for that medium (L4).
  - {id: transport, primitive: ItemRow, of: metrics, per: transport, present: has_rows, was: "card_transport_${row.id}"}
  - {id: bytes_in, primitive: Metric, of: metrics, per: transport, present: has_rows, shown: "has_rows and metrics.bytes_in", sent: metrics.bytes_in}
  - {id: bytes_out, primitive: Metric, of: metrics, per: transport, present: has_rows, shown: "has_rows and metrics.bytes_out", sent: metrics.bytes_out}
  - {id: reach, primitive: Metric, of: metrics, per: transport, present: has_rows, shown: "has_rows and metrics.reach", sent: metrics.reach}
```

```yaml csd:acts
acts:
  # The screen asks when it is composed, and again every 10 s while it is drawn. Neither is a control.
  - {id: entry, present: "metrics = idle", effect: [{ask: metrics}]}
  - {id: poll, present: "metrics in [ok, failed]", effect: [{ask: metrics}]}
  # The top bar's refresh: always drawn and always enabled. It asks again and sends nothing.
  - {id: refresh, effect: [{ask: metrics}]}
```

`check_csd5.py` walks 13 states and finds no law broken and no dead end: the
refresh is drawn in every one of them. The way back out is the shell's
(CSD-149), not this card's.

**What the model does not follow** (`CSD5.md` §6). Time: the 10 s between two
polls, and two reads in flight at once. More than one row: a `per:` instance is
checked for one medium, and the key in the tag keeps two rows apart. The words
of a sentence and the format of a figure. Asking again drops the answer first,
so between two answers of the 10 s read the model draws `loading`. The code
keeps the rows there, and for a timed read the code is right: the model cannot
say so (§6.1, `poll-keeps-answer`; §6.3, question 3). Past its background
grace the app holds every request until it is visible again, a call aside
(`AppVisibilityGate`, `CIRISApiClient.kt:250-271`), so the 10 s read does not
leave then.

**Tags.** This card renames nothing in the Kotlin; `was:` records what the
screen has today.

| today (`NetworkInterfacesScreen.kt`) | derived |
|---|---|
| `screen_federation_interfaces` | `card_federation_interfaces_page` |
| `btn_federation_interfaces_refresh` | the same |
| `federation_interfaces_error`, `federation_interfaces_not_on_this_node` | `state_federation_interfaces_list__error` |
| `empty_interfaces` | `state_federation_interfaces_list__empty` |
| `card_transport_${row.id}` | `row_federation_interfaces_transport.<transport>` |

Not in the Kotlin today: the block's root `state_federation_interfaces_list`,
its `__idle`, `__loading`, `__refused`, `__not_on_this_node` and `__populated`
bodies, and the three figures (`stat_federation_interfaces_bytes_in.<transport>`,
`stat_federation_interfaces_bytes_out.<transport>`,
`stat_federation_interfaces_reach.<transport>`). `entry` and `poll` are not
controls and draw nothing.

A rename touches the draft flow and two other repositories' tag lists, which
name `screen_federation_interfaces`, `btn_federation_interfaces_refresh` and
`card_transport_{id}`: CIRISAgent
`tools/qa_runner/modules/web_ui/federation_screen_tags.py` and CIRISServer
`qa/qa_runner/modules/web_ui/federation_screen_tags.py`.

## 3. Contracts (who)

Read from source for this pass: CIRISServer v0.7.5 (`d8beb4f`) and CIRISAgent
v3.0.13 (`bd6021b`). Nothing here was observed on a node (§5). The 0.5 column
is this card's earlier reading at CIRISServer 0.5.217: the server checkout read
for this pass holds v0.7.5 only, so the 0.5 lines were not read again. Where the
server's own FSD restates a 0.5 key at v0.7.5, the table cites it.

### 3.1 The route

| value | endpoint | owner | state |
|---|---|---|---|
| the snapshot | `GET /v1/federation/metrics` → `{data: {transport_bytes_in_total, transport_bytes_out_total, peer_reachability_ratio, …}}` | CIRISServer: `src/federation_surface.rs:104-115` (the router, behind `require_operator`), `:183-185` (the handler: 200 for every caller the gate lets through), `:190-258` (the body). Listed in v0.7.5's `routes.tsv`. CIRISAgent v3.0.13 declares no such path and proxies the node's federation prefix (`routes/node_proxy.py:103`) | live: `getFederationMetrics` (`CIRISApiClient.kt:3417-3438`, the node's address), called at `NetworkInterfacesViewModel.kt:84` (the open and the refresh) and `:97` (the poll, every 10 s) |

The client's own comment says the node has served this route since
ciris-server 0.5.115 (`CIRISApiClient.kt:3418`), below the oldest node the app
supports (0.5.168, `compat/matrix.json`). On the 0.6 line it came back at rev
22, in a build that still called itself 0.5.255 (CIRISServer
`FSD/SERVER_0_6_REV22_FEDERATION_SURFACE.md`, §1 and §6), so before any build
numbered 0.6. A 404 on it is therefore not a fact about a supported node, and
this card draws it as a failed read.

The remote-device view reads the same body for another device the person owns,
over the mesh relay (`RemoteNodeViewModel.kt:69`). That screen is not this
card's.

### 3.2 The two shapes of a 200

| member | a 0.5.x node (read at 0.5.217) | a node on 0.6 or later (read at v0.7.5) |
|---|---|---|
| `transport_bytes_in_total` | keyed by medium: application envelope bytes by transport id (the server's FSD restates this 0.5 key at v0.7.5, its §3) | `{}`, or `{"mesh_row_received_bytes": n}`: body bytes of rows received (`src/federation_surface.rs:81`, folded at `:193-199`) |
| `transport_bytes_out_total` | keyed by medium | `{}`, or `{"mesh_row_served_bytes": n}`: body bytes of rows served (`:82`) |
| `peer_reachability_ratio` | keyed `"{peer_key_id}:{medium}"` (`src/federation_surface.rs:222` at 0.5.217) | always `{}` and named in `unsourced` (`:83`, `:90-95`, `:204`). "47 keeps no per-peer ratio" (the server's FSD, §3) |
| what says which shape this is | neither member on the right: the client's model of the answer, written against 0.5, has no field for them (`models/federation/FederationMetrics.kt`) | `unsourced` (`:204`) and `metrics_totals` (`:214`). `plane_note` is on both lines, with different words |
| a figure per medium | live | **0.6: pending (CIRISServer)**. Edge 47 keeps its counters by node, link and peer (`src/mesh_runtime.rs:1288-1306`), not by medium |

The screen is to tell the two apart by what the node says of itself, never by
its version string: the answer's own `metrics_totals` member, or the `edition`
the node reports at the conformance route (AGENTS.md, "Editions"). Neither is
read by this screen today (§6.1). The version string would not tell them apart anyway:
the build that restored the route still called itself 0.5.255 (the server's
FSD, its example body).

The server's note wrote the restored shape for a reader that adds up each
family's values: "The client sums each family's values … so its totals read the
47 counters without a change" (§2 of that FSD). That holds for the Queue tile
(CSD-049). This screen does not sum. It takes each key of the two byte families
as the name of a medium, and the note does not speak of that reader.

On a 0.5.x node `collateTransports` (`NetworkInterfacesViewModel.kt:127-163`)
takes the medium of a reachability key as what follows the peer key's `:`, so a
peer and medium pair is never its own row (`|` was the retired agent route's
separator, and is still read).

### 3.3 The gate in front of it

`require_operator` (`src/auth/operator_gate.rs:35-47`) lets a caller on the
node's own host through with no session (`caller_is_loopback`,
`src/auth/loopback.rs:38-42`). That is the app on a phone, and on a desktop
that runs its own node. Any other caller needs the owner's session
(`require_owner_session`, `src/federation_peers.rs:172-201`), and gets one of:

| status | body | when | drawn |
|---|---|---|---|
| 401 | `{"error": "missing bearer session token"}` | no bearer (`:181-186`) | `refused` |
| 401 | `{"error": "invalid or expired session"}` | the bearer names no session (`:198`) | `refused` |
| 403 | `{"error": "federation peer sideband writes require the owner (SYSTEM_ADMIN) role"}` | a session that is not the owner's (`:194-197`) | `refused` |
| 503 | `{"error": "store: …"}` | the node could not read its session store (`:199`) | `error` |

None of the four carries a `reason_id` (`err`, `:114-116`), and the 403's
sentence is about sideband writes on a read of metrics. So the card cannot key
the refusal on an id, and names the answer `denied` (§6.4, ask 1). Until the
node sends an id the screen has only the status, and whether it sent a bearer,
to go by. A 401 to a read that carried no bearer is the fact
`auth.not_signed_in` says in the bundle ("You are not signed in. Sign in as
this device's owner, then try again."); a 401 to a read that carried one is the
fact `auth.session_expired` says ("Your session is no longer valid. Sign in
again to continue."); a 403 is the fact `auth.not_the_owner` says. The 503 has
a sentence in the bundle too (`auth.owner_gate.store_unavailable`); with no id
on the wire it stays a failed read here.

The server already gives these same four answers ids at its other owner gates:
`auth.owner_gate.missing_bearer`, `auth.owner_gate.invalid_session`,
`auth.owner_gate.not_owner` and `auth.owner_gate.store_unavailable`
(`src/contacts_chat.rs:299-340`, whose comment says every refusal there carries
a typed reason id because a client localizes that surface; the first two also
at `src/auth/remember.rs:227-232`), and `auth.not_signed_in`,
`auth.not_the_owner` and `auth.session_expired` (`src/auth/oauth_link.rs:118-168`).

The app meets this gate only when it reaches the node at an address that is
not loopback, which in practice is a node on another machine. On a desktop that
is `CIRIS_NODE_URL` naming one
(`desktopApp/src/main/kotlin/ai/ciris/desktop/Main.kt:133-136`, kept in
`LOCAL_NODE_URL`, `CIRISApiClient.kt:463`). The web build is given the page's
origin as its node (`shared/src/wasmJsMain/kotlin/Main.kt:74-82`); where its
read of this route goes was not followed for this pass.

A 401 is sent again once when the session changed while the read was out
(`SessionRetry`, installed on every client the API class makes,
`CIRISApiClient.kt:233-249`, `:266-271`). What this card draws is the answer
that stands after that.

The handler itself has no refusal and nothing in it is a stub; the server's
every-route test reached no backstop answer at rev 22 (its FSD, §5). Were the
handler to panic, the node's backstop would answer 501 `server.not_in_0_6`
(`src/panic_refusal.rs`): a status this card names no body for, and so a failed
read.

## 4. Flow (how)

Open the hub, tap the Interfaces tile.

```yaml
expect:
  visible: [screen_federation_interfaces, btn_federation_interfaces_refresh]
```

With a node that reports per medium and carries tcp traffic (a 0.5.x node; no
node on 0.6 or later reports a medium, §3.2):

```yaml
expect:
  state: populated
  count: {of: "card_transport_*", min: 1}
```

With the node down:

```yaml
expect:
  state: error
  visible: [federation_interfaces_error]
  absent: [empty_interfaces]
```

On a node on 0.6 or later the card expects `not_on_this_node` and no
`card_transport_*`. No flow can assert that until the state is built: its tag
is still proposed (§2).

## 5. QA plan

Flow written (`testing/flows/drafts/csd-048-network-interfaces.yaml`, floor `>=0.5.225`); it promotes to `testable` when it runs on the matrix. **It stays in `drafts/`:** `Screen.NetworkInterfaces` is flow-only — `nav_map` derives no hop to it, so the runner waits for it where the app opens, and the flow is `cannot-start` (red) on every leg. To move it: start on LayerGlobalCommons and tap its interfaces tile (`tile_federation_interfaces`), as csd-047 does.

**Before the flow is promoted.** Its optional step runs when at least one
`card_transport_*` is drawn, and then expects `card_transport_tcp`. On a node
on 0.6 or later that has booked a row counter, the rows drawn are the counter
rows of §6.1: the step runs and fails, because no such node draws a tcp row. On
one that has booked none the step is skipped, and the flow is green over the
empty sentence. Neither says anything about a medium. The step needs a node
that reports per medium, or it goes while no node does. The flow's description
also cites two server lines of 0.5 (`:697`, `:222`); the file is 258 lines at
v0.7.5.

**Platforms.** All five. A LoRa or Bluetooth row needs hardware; the matrix
asserts tcp. No row can be asserted on a node on 0.6 or later: it names no
medium.

**Not tested here.** RSSI / SNR rows (no node reports them yet; the view model
sets both to null, `NetworkInterfacesViewModel.kt:159-160`, so that text is
never drawn).

**Observed on a node, and read from source.** Nothing in this card was
observed on a node: the shapes of §3.2 and the gate's answers of §3.3 are read
from source, and no body of this route was kept from any node. Read from source:
CIRISServer v0.7.5 (`d8beb4f`):
`src/federation_surface.rs`, `src/auth/operator_gate.rs`,
`src/auth/loopback.rs`, `src/auth/oauth_link.rs`, `src/federation_peers.rs`,
`src/contacts_chat.rs`, `src/auth/remember.rs`,
`src/mesh_runtime.rs`, `src/field_log.rs`, `src/panic_refusal.rs`,
`FSD/SERVER_0_6_REV22_FEDERATION_SURFACE.md`, `tests/federation_surface_rev22.rs`
and the wheel's `routes.tsv`. CIRISAgent v3.0.13 (`bd6021b`): its routes and
`routes/node_proxy.py`. The client at 0.6.18 (`b336d12`): the screen, the view
model, `BaseFederationViewModel.kt`, `ui/screens/ReadFailure.kt`,
`ui/primitives/StateBlock.kt`, `CIRISApiClient.kt:3417-3438`,
`api/SessionRetry.kt`, `api/AppVisibilityGate.kt` and
`models/federation/FederationMetrics.kt`.
Of the three `where:` clauses of §2.1, the first is read from the server's
source at v0.7.5 (an answer keyed by counter name names no medium). The other
two say what the carried facts mean, and follow the client's own collation
(`collateTransports`). The per-medium shape is this card's earlier reading at
0.5.217 and was not read again; the server's FSD at v0.7.5 restates the byte
families' 0.5 key (the transport id), not the reachability key.

**Unit tests.** `NetworkScreensHonestyTest` (commonTest) holds the `:`
separator of the reachability key for this view model, and, on a probe of the
base view model every Network screen shares (not this one), that a failed
primary read is recorded and a later success clears it. No test gives this view
model an answer in the 0.6 shape, a refusal, or a read that fails while rows
are held.

## 6. Delta — card vs API vs CC

* **One snapshot, two doors.** Interfaces and Queue (CSD-049) both read
  `GET /v1/federation/metrics` and nothing else. They are kept as two cards
  because they answer different questions of one read: this card is *per medium*
  (which radio carries what), the Queue is *per plane* (application vs
  replication, queue depth, failures). Neither mutates. Folding them would make
  one long card of two unrelated tables; the rule that fires on a shared
  *mutating* route does not fire here, and the same read behind two views is
  named in both CSDs.
* **One row per medium — fixed, for a per-medium answer.** The reachability
  key's separator is `:`, so rows do not multiply per peer.
* **Error is not empty — fixed while no rows are held.** A read that fails
  while no rows are held draws the read-failure block. One that fails while
  rows are held leaves them on screen under the exception's text (§6.1).

### 6.1 What the code does today

Each entry is checked against the tree by `check_csd_code_gaps.py`, and is
deleted in the commit that closes it.

```yaml csd:code_gaps
- id: tokens-drawn-as-transports
  card: 'a row is a medium, and only a per-medium answer names one. An answer keyed by counter name (every node on 0.6 or later) draws not_on_this_node, state_federation_interfaces_list__not_on_this_node, and no row'
  code: 'collateTransports takes every key of the two byte families as a transport id, so on a node on 0.6 or later the screen draws up to two cards named mesh_row_received_bytes and mesh_row_served_bytes, and the empty sentence when the node has booked neither counter'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkInterfacesScreen.kt
  open_until: 'state_federation_interfaces_list__not_on_this_node'
- id: missing-bytes-drawn-as-zero
  card: 'a byte figure shows a number only when the node named that medium in that family (CSD/5 L4), and the not-read glyph, an em dash, when it did not'
  code: 'collateTransports reads a medium missing from transport_bytes_in_total or transport_bytes_out_total as 0, and the card draws 0 B'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/federation/NetworkInterfacesViewModel.kt
  open_while: '\?: 0L'
- id: reach-not-sent-drawn-in-words
  card: 'a reachability figure the node did not send draws the not-read glyph, an em dash, as the registry''s Metric has it'
  code: 'formatReach draws network.interfaces.not_measured, Not yet measured: no number, and a promise of one that the answer does not make'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkInterfacesScreen.kt
  open_while: 'network\.interfaces\.not_measured'
- id: gate-refusal-drawn-as-failed-read
  card: 'the operator gate''s 401 or 403 is an answer and draws the refused state, state_federation_interfaces_list__refused'
  code: 'getFederationMetrics throws a RuntimeException for every status that is not 2xx and drops the body, so a refusal draws federation_interfaces_error, Couldn''t read this, with Try refreshing under it and, as its detail line, the exception''s English: Federation metrics fetch failed: 401 Unauthorized'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkInterfacesScreen.kt
  open_until: 'state_federation_interfaces_list__refused'
- id: bare-404-drawn-as-not-on-this-node
  card: 'a 404 with no reason id on this route is a failed read and draws the error state: every supported node serves the route'
  code: 'ReadFailureBlock draws a 404 as federation_interfaces_not_on_this_node with mobile.state_not_on_this_node, which says the thing belongs to an AI assistant and this device runs without one; that is not true of a route the node serves'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkInterfacesScreen.kt
  open_while: 'tagPrefix = "federation_interfaces"'
- id: failed-reread-keeps-rows
  card: 'a read that fails draws the error state and no row (CSD/5 L3, whose named break is the last answer left on screen under an error). For a timed read that fails, section 6.3 question 3 is open; exception text over old rows is neither answer'
  code: 'after a failed poll or refresh the last rows stay, with the exception text in an untagged card above them (TransientError); the next read clears that text when it starts, so on a node that keeps failing it goes and comes back every 10 s'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkInterfacesScreen.kt
  open_while: 'TransientError'
- id: refresh-keeps-rows
  card: 'the person''s refresh is a read like the first: while it is out the block is loading, and no row of the earlier answer is drawn as the answer (CSD/5 L3)'
  code: 'refreshNow goes straight to the read and keeps the rows, and the screen draws its progress indicator only while no rows are held, so after a press of refresh the old rows stay and nothing says a read is out'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/federation/NetworkInterfacesViewModel.kt
  open_while: 'fun refreshNow\(\) \{\s+viewModelScope\.launch \{\s+runRead\("getFederationMetrics"\)'
- id: poll-keeps-answer
  card: 'the 10 s read is an `ask`, and the model''s `ask` drops the old answer first (CSD/5 L3): as modelled the rows go and the block is loading on every timed read'
  code: 'the timed read keeps the rows while it is out. The code is right for a timed read; the model cannot say so (CSD5 section 6, raised with CIRISConstitution for CSD-094''s 3 s read). Build the code''s behaviour, not the flicker. What a timed read that fails leaves on screen is the gap failed-reread-keeps-rows'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/federation/NetworkInterfacesViewModel.kt
  open_while: 'runRead\("getFederationMetrics:auto"\)'
- id: empty-drawn-before-the-first-read
  card: 'before the first read is asked the block is idle; the empty sentence is drawn only for an answer (CSD/5 L3)'
  code: 'with no rows, no read in flight and no failure the screen draws empty_interfaces, which is the first frame, before refreshNow has set the loading flag: nothing holds not asked apart from an empty answer'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkInterfacesScreen.kt
  open_until: 'state_federation_interfaces_list__idle'
- id: loading-untagged
  card: 'the block says its state in a tag, state_federation_interfaces_list, with state_federation_interfaces_list__loading while a read is out'
  code: 'loading is a CircularProgressIndicator with no tag, and no tag carries the state as its value, so a flow cannot tell a pending read from a blank screen'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkInterfacesScreen.kt
  open_until: 'state_federation_interfaces_list__loading'
- id: figures-untagged
  card: 'each figure of a row is its own Metric with a tag: stat_federation_interfaces_bytes_in, stat_federation_interfaces_bytes_out and stat_federation_interfaces_reach, keyed by the medium'
  code: 'the lines of a card are untagged text inside card_transport_<id>, so no flow can read a figure'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkInterfacesScreen.kt
  open_until: 'stat_federation_interfaces_bytes_in'
- id: status-word-is-the-clients
  card: 'a row draws what the node sent: the medium, its two byte figures and its reachability. The node sends no status for a medium and the row draws none'
  code: 'statusOf grades each row Active, Idle, Degraded or Unknown from the cumulative byte totals and a 0.5 cut on the mean reachability, and the card draws that word twice, beside the name and under the label Status, with a coloured dot; Idle (no bytes either way, reachability at or above the cut) is drawn in red'
  issue: 'CIRISClient#730'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkInterfacesScreen.kt
  open_while: 'labelForStatus\(status\)'
  blocked_on: 'section 6.3 question 2 (the client lead): whether a word this device derives belongs on the row'
- id: two-reads-at-open
  card: 'the screen asks once when it is composed'
  code: 'the composition calls refreshNow and startAutoRefresh together and the loop reads at once, so two reads go out at open, and the first to end clears the loading flag while the other is still out'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkInterfacesScreen.kt
  open_while: 'vm\.refreshNow\(\)\s+vm\.startAutoRefresh'
- id: empty-sentence-says-configured
  card: 'the empty state says what the node said: it reported no transport'
  code: 'network.interfaces.empty reads No transports configured, a statement about configuration that the answer does not make'
  issue: 'CIRISClient#717'
  where: client/shared/src/desktopMain/resources/localization/en.json
  open_while: 'No transports configured'
```

Outside the model, and so not a gap of it: the card draws bytes in with an up
arrow and bytes out with a down arrow (`NetworkInterfacesScreen.kt:233`,
`:237`); the label "Reach %" is followed by a value that carries its own `%`,
and the value is put together in code with no plural, so one peer reads
"(1 peers)" (`:308`); the error block's detail line is the exception's own
English, outside the bundle (`ui/screens/ReadFailure.kt:60`, drawn by
`ui/primitives/StateBlock.kt:159-160`, shared by every screen that draws a
read-failure block); and the view model's comments still describe the
reachability key as `{peer_key_id}|{transport}` and cite a server line of 0.5
(`NetworkInterfacesViewModel.kt:24-26`, `:60-61`, `:133-134`).

### 6.2 Sentences the bundle does not have

Two states of §2.1 have no true sentence in `en.json`. They are listed here and
not added by this card.

| state | what it has to say | today |
|---|---|---|
| `not_on_this_node` | this device does not count traffic for each transport | no key. The shared `mobile.state_not_on_this_node` is about a device with no AI assistant, which is not this |
| `empty` | this device reported no transport | `network.interfaces.empty`, "No transports configured." |

`refused` needs no new sentence: §3.3 names the three the bundle has.

### 6.3 Open questions

1. **What the Interfaces tile is for on a node on 0.6 or later.** The node
   counts rows and their body bytes, not media, and keeps no per-peer ratio.
   The tile can wait for a count per medium (CIRISServer says whether edge 47
   will keep one, §6.4), be redrawn over what the node does send, or leave the
   hub until then. What the node sends today: the two row byte totals, and in
   the `host` member `direct_links` and `media_links`
   (`src/federation_surface.rs:218-225`). `media_links` counts the links that
   carry a call's media (`src/field_log.rs:269`), not transports. The server's
   note says the peers themselves are on the node's state read and its mesh
   read, which this card does not call. Decides: the client lead, once
   CIRISServer has answered. Until then this card draws `not_on_this_node`.
2. **The status word.** Whether a word this device derives (Active, Idle,
   Degraded, Unknown) belongs on a row that otherwise draws only what the node
   sent. If it stays it needs a label that says whose reading it is, and a rule
   for "Degraded" that the node owns and not a cut the client chose. Decides:
   the client lead.
3. **What a timed read leaves on screen.** The grammar drops an answer when it
   asks again, so a card with a timed read draws `loading` between two answers
   or leaves the read out of its model. CSD-005, CSD-091 and CSD-094 carry the
   same gap and record it as raised with CIRISConstitution for CSD-094's 3 s
   read. This card follows them for a read that is out: the rows stay. Still
   open for this screen is a timed read that fails. As modelled it draws the
   error state and no row. The other answer is the last rows under a line that
   says when they were read and that the last read failed; the registry names
   a `freshness` slot on StateBlock and gives it no meaning, and this answer
   carries no time to put in it. A third answer is already written down for
   other screens: CSD-005 and CSD-091 record that a failed quiet read changes
   nothing on screen, which leaves the last rows with no sign that they are
   old. Decides: CIRISConstitution for the grammar and the slot; the client
   lead for what this screen draws meanwhile.

### 6.4 Asks to other repositories

1. **CIRISServer: the operator gate's refusals carry no reason id.**
   `require_owner_session` answers `{"error": …}` through `err`
   (`src/federation_peers.rs:114-116`, `:181-199`), and the operator gate
   returns that answer for this read (`src/auth/operator_gate.rs:43-46`). Its
   403 says "federation peer sideband writes require the owner (SYSTEM_ADMIN)
   role" to a caller who asked for metrics. The same four answers already
   carry ids at the server's other owner gates: `auth.owner_gate.missing_bearer`,
   `invalid_session`, `not_owner` and `store_unavailable`
   (`src/contacts_chat.rs:299-340`, with the same English for the first two;
   `src/auth/remember.rs:227-232`), and `auth.not_signed_in`,
   `auth.session_expired`, `auth.not_the_owner` (`src/auth/oauth_link.rs:118-168`).
   The client's bundle has English for both families. The gate fronts more than
   this read (`require_operator` is layered at `src/telemetry_logs.rs:185`,
   `src/telemetry_otlp.rs:48`, `src/federation_peers.rs:759`,
   `src/operator_surface.rs:50` and `src/memory_api.rs:593`), so the ids would
   reach every screen that reads one of those. With the ids, `denied` becomes a
   refusal keyed on `reason_id`.
2. **CIRISServer, with CIRISEdge: nothing is counted per medium on 0.6.** The
   byte families hold one edge counter each and reachability has no source
   (`src/federation_surface.rs:81-83`, `:90-95`). What this card needs is
   either a count of bytes in and out per medium, and what stands for
   reachability per medium, or the statement that edge 47 will keep neither,
   so the tile can be redrawn or removed (§6.3, question 1). It also needs one
   member that says what the byte families are keyed by: today that is said
   only in the prose of `plane_note`, and a client can infer it from
   `metrics_totals` being there. The rest is this repo's: the server's FSD
   leaves the move of the client's reads to the client (its §7, "move the
   metrics reads to the 47 tokens … or keep summing the families"), so the
   counter names drawn as transports are a client defect (§6.1,
   `tokens-drawn-as-transports`), not the server's.
3. **CIRISConstitution: the `freshness` slot of StateBlock has no meaning in
   the registry** (`manifests/ui_primitives.json`, the StateBlock entry's
   `slots`), and no card can say "the last answer stands while the next is
   asked" (§6.3, question 3). The second half is the question CSD-094 records
   as raised; the slot is what this card adds to it.
