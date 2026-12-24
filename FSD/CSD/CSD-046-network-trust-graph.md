# CSD-046 — The peer set as a graph (the Trust graph tile; the Map tile folded in)

**CSD**: CSD-046 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the route map
**Covers**: `Screen.NetworkTrustGraph` (`ui/screens/federation/NetworkTrustGraphScreen.kt` + `viewmodels/federation/NetworkTrustGraphViewModel.kt`). **`Screen.NetworkMap` is retired into it** (below).
**Reads with**: CSD-033 (the same peers as a list), CSD-104 (tapping a node opens the peer detail), CSD-051 (the hub)
**Flow**: `testing/flows/drafts/csd-046-network-trust-graph.yaml` (floor `>=0.5.225`)

```yaml csd:stage
stage: building
owner: CIRISClient
```

**Why there is no Map card (the dedup rule).** A map of the peer set calls the
same routes (`/v1/federation/peers`, `/v1/federation/identity`,
`/v1/federation/peers/{}`) and draws the same peer set in the same tiers —
canonical, trusted, the rest: no transport surfaces geo telemetry, so a map that
does not fabricate locations projects the peer list into concentric tiers. That
is the trust graph with the labels off. CSD-034 was reserved for it and is
unused. When a geo pipeline exists, a map is a new card with a new route, not
this one.

## 1. Mission (why)

**A person can see, at a glance, how this device's peers stand around it: the
canonical ones nearest, the ones this device has trusted next, everyone else
outside; and reach any one of them to check its key.**

Serves **Integrity**, as CSD-033 does: the tiers are this device's own recorded
judgements, not a reputation. The graph is a projection of the list; nothing on
it is computed that the list does not already carry.

**Where the code stands against that** (§2.2). The code draws two rings, not
three: canonical peers on the inner one, every other peer on the outer one in a
sector by its trust (gap `trusted-not-a-ring`). It also draws something the list
does not carry: each edge's opacity, from one more read per peer, which no node
on 0.6 or later answers with anything but `null` (gap `edges-drawn-from-reads-beyond-the-list`).
And the centre, this device, is drawn with no label at all, though the view
model reads the identity for it (gap `centre-not-labelled`).

## 2. Surface (what)

```yaml csd:surface
surface: null
screen: NetworkTrustGraph
flow_only: true
entry: More, this device (CSD-149 §2.7) → the Network hub, the row labelled Global Commons (CSD-051) → the Trust graph tile (`NetworkTile.TRUST_GRAPH`). The old grid of circles and tabs is deleted (CIRISClient#547 phase 2), so the screen is drawn only inside the shell. A node in the canvas calls `onPeerClick(keyId)` → Screen.NetworkPeerDetail (CSD-104)
```

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:peer_trust
    use: display-only
    type: "enum[trusted,untrusted,blocked,unknown]"
    example: "trusted"
    renders: "where a peer is drawn and its colour. The card: canonical inner, trusted middle, the rest outer. The code: canonical on the inner ring, every other peer on the outer ring in a sector by its trust (trusted top, unknown right, untrusted bottom, blocked left; gap trusted-not-a-ring)"
    tag: canvas_trust_graph
  - ceg: x_private:signer_key_id
    use: display-only
    type: string
    example: "ciris-node-4a19c2"
    renders: "the centre vertex's label: this device. The not-read glyph, an em dash, when the identity read did not answer, without failing the graph. Not drawn today: the centre has no label (gap centre-not-labelled)"
    tag: "proposed:txt_federation_trust_graph_centre"
```

```yaml csd:states
populated: {tag: canvas_trust_graph, renders: "the canvas with one vertex per peer the list named, around this device at the centre, the legend under it, and in the top bar the count line, '{count} peers · {canonical} canonical' (network.trust_graph.summary)"}
empty:     {tag: empty_trust_graph, renders: "'No peers to visualize.' (network.trust_graph.empty), over the canvas with only this device at its centre: a 200 whose list is empty. Today it is also drawn on the first frame, before the read is asked (gap empty-drawn-before-the-first-read)"}
loading:   {tag: "proposed:state_federation_trust_graph_peers__loading", renders: "a spinner over the empty canvas. Today a CircularProgressIndicator with no tag, drawn only while no peers are held (gaps loading-untagged, refresh-keeps-rows)"}
error:     {tag: federation_trust_graph_error, renders: "'Couldn't read this' (mobile.state_read_failed, mobile.state_read_failed_body), from ReadFailureBlock: no answer, a 5xx, a 404, or a body that does not decode. Never 'No peers to visualize.' with a red line under it. The code draws a 404 in a second block, federation_trust_graph_not_on_this_node (gap bare-404-drawn-as-not-on-this-node)"}
refused:   {tag: "proposed:state_federation_trust_graph_peers__refused", renders: "the operator gate's 401 or 403, to a caller off the node's host with no owner session: auth.not_signed_in, auth.session_expired or auth.not_the_owner. Not built: drawn today as the error block (gap gate-refusal-drawn-as-failed-read)"}
idle:      {tag: "proposed:state_federation_trust_graph_peers__idle", renders: "before the screen's first ask. The read is asked as the screen opens, so nothing rests here"}
```

### 2.1 The screen as a function of its inputs (CSD/5)

One read decides this screen: `peers`, the node's peer list. It is asked when
the screen is composed and again when the person presses refresh; there is no
timed read. A second read, `identity`, is asked with it and only labels the
centre vertex; its failure never fails the graph. There is no local state that
changes the drawing, no write and nothing to confirm. The screen reads no
`circle`, `window` or `mode`: both routes are the node's on every install, and
no AI assistant serves them.

What is drawn follows from the `peers` answer:

| `peers` | what the node sent | drawn |
|---|---|---|
| `ok`, `kind = listed`, rows | 200 `{peers: [...], total}` naming at least one peer | `populated`: a vertex per peer, the count line, the legend |
| `ok`, `kind = listed`, no rows | 200 with an empty list: the node knows no peer but itself, which it leaves out | `empty` |
| `ok`, `kind = denied` | the operator gate's 401 or 403 (§3.2) | `refused` |
| `failed` | no answer, a 5xx (the store, or a node that cannot resolve its own key), a 404, a body that does not decode | `error` |

The block's state follows the outcome of the read and nothing else: `empty` is
drawn only for an answer, `error` only for a read that failed, `loading` only
while one is out. That is the half of L3 a card owns; a read's transport outcome
is the client's (`CSD5_GUIDE.md`, "The laws, by where each comes from").

**The canvas is always drawn.** It holds this device at its centre in every
state, and peers only when the list named some. So the graph itself is not
guarded; its vertices are, through the act that opens one (`open_peer`, present
only with rows). The legend is drawn in every state too: it explains colours and
does not depend on any answer.

**A vertex opens the peer.** A tap on a vertex leaves this screen for the peer's
detail (CSD-104). The view model also records the tapped peer
(`selectPeer`, `NetworkTrustGraphViewModel.kt:91-93`) and the canvas would ring
it, but the same tap navigates away (`NetworkTrustGraphScreen.kt:158-161`), and
the view model is made anew with each visit (`remember`, `:93`), so the ring is
never seen. The model has no selection.

```yaml csd:inputs
reads:
  # GET /v1/federation/peers at the node's own address, with the session's bearer when there is one
  # (`listFederationPeers`, CIRISApiClient.kt:1749-1775), called inside runRead at NetworkTrustGraphViewModel.kt:80-83.
  # The route is the node's: merged into the read API on every v0.7.5 node (src/compose.rs:1530), and CIRISAgent
  # v3.0.13 declares no such path. The operator gate stands in front of it (src/federation_peers.rs:749-762,
  # src/auth/operator_gate.rs:35-47): a caller on the node's own host passes, any other needs the owner's session.
  #   listed  200 {peers: [LocalPeerState...], total} (list_peers, src/federation_peers.rs:505-518). The list is the
  #           directory's keys of the peer identity types and the announced-but-not-admitted peers, de-duplicated,
  #           with the node's own key left out (collect_peers, :425-502). `canonical` is the tombstone-aware
  #           predicate (:377-398); `trust` is the owner's sideband value, else "trusted" for an admitted key (:413)
  #           and "unknown" for an announced one (:479). An empty list is a node that knows no peer.
  #   denied  the gate's answer to a caller off the host: 401 {"error": "missing bearer session token"} or
  #           {"error": "invalid or expired session"}, 403 {"error": "federation peer sideband writes require the
  #           owner (SYSTEM_ADMIN) role"} (require_owner_session, src/federation_peers.rs:172-201). A sentence and no
  #           reason id (`err`, :114-116), so it is not named `refused` here and nothing is keyed on it (§3.2).
  # A 503 carries no reason id: {"error": "store: ..."} when the directory cannot be listed (:435) or the session
  # store cannot be read (:199), and {"error": "<self_identity::MESSAGE_TEXT> (...)"} when the node cannot resolve its
  # own key (:128-137, :426). With a 404 on a route every v0.7.5 node mounts, a timeout and a body that does not
  # decode (one peer row the client's model cannot read fails the whole list), they are `failed`.
  # The view model asks GET /v1/federation/peers/{key_id} once per listed peer before it holds the list
  # (fetchReachabilityCapped, :100-117, four at a time), and swallows each failure into a null reachability. That
  # read decides only an edge's opacity, which no guard reads, and at v0.7.5 its `reachability` is always null
  # (get_peer, src/federation_peers.rs:567-593, :590). It is part of this read's wait, not a read of its own here
  # (gap edges-drawn-from-reads-beyond-the-list).
  # `rows`: the list names at least one peer.
  peers:
    via: {verb: GET, path: /v1/federation/peers}
    of: []
    carries:
      kind: {type: enum, values: [listed, denied]}
      rows: {type: bool, facet: data}
    where:
      # Rows come with a 200 only.
      - "peers.kind = listed or not peers.rows"
  # GET /v1/federation/identity at the node's own address (`getFederationIdentity`, CIRISApiClient.kt:1719-1737),
  # asked after the peer read ends (NetworkTrustGraphViewModel.kt:84-85; a failure is swallowed). Public: no gate
  # (src/federation_surface.rs:102-115), always 200 {data: {signer_key_id, crate_version, server_version,
  # capabilities, keys_in_use}} (get_identity and identity, :117-158), and the peer counts only to the operator
  # (:150-157). `signer_key_id` is null when the node's key is unreadable and no mesh runs (:130-139). The client's
  # model requires a string signer and both counts (models/federation/FederationIdentity.kt:17-25), so a null signer
  # or a caller who is not the operator does not decode: `failed`. The answer that decodes always carries a signer,
  # so the read carries nothing beyond `ok`.
  identity:
    via: {verb: GET, path: /v1/federation/identity}
    of: []
defs:
  listed:   "peers = ok and peers.kind = listed"
  has_rows: "listed and peers.rows"
```

```yaml csd:view
flow: federation_trust_graph
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkTrustGraphScreen.kt
instances:
  - {id: page, primitive: CardShell, was: screen_federation_trust_graph}
  # One block for the peer read. `refused` is the gate's 401 or 403, which has no reason token to draw (§3.2).
  - id: peers
    primitive: StateBlock
    of: peers
    states:
      idle:      "peers = idle"
      loading:   "peers = pending"
      error:     "peers = failed"
      refused:   "peers = ok and peers.kind = denied"
      empty:     "listed and not peers.rows"
      populated: has_rows
    was: {error: [federation_trust_graph_error, federation_trust_graph_not_on_this_node], empty: empty_trust_graph}
    was_why: "a failed read is one state; the code draws a 404 in a second block, federation_trust_graph_not_on_this_node, whose sentence speaks of an AI assistant, and every v0.7.5 node mounts this route as its own, so a 404 here is the same failed read"
  # The canvas: this device at the centre in every state, a vertex per listed peer around it.
  - {id: tiers, primitive: GraphView, was: canvas_trust_graph}
  # The centre's label: this device's key id, from the identity read. Only an answer draws it; with none the card
  # puts the not-read glyph there (csd:shows), which is no reading and so not this instance.
  - {id: centre, primitive: FieldRow, of: identity, present: "identity = ok"}
  # The top bar's count line: how many peers the list named, and how many of them are canonical.
  - {id: count, primitive: Metric, of: peers, present: has_rows, shown: has_rows, sent: peers.rows}
  # What the colours and rings mean. No answer decides it.
  - {id: legend, primitive: CardShell}
```

```yaml csd:acts
acts:
  # Not a press: the screen asks when it is composed (LaunchedEffect(vm) { vm.load() }, NetworkTrustGraphScreen.kt:101).
  - {id: entry, present: "peers = idle", effect: [{ask: peers}, {ask: identity}]}
  # The top bar's refresh: always drawn and always enabled. It asks both again and sends nothing.
  - {id: refresh, effect: [{ask: peers}, {ask: identity}], was: btn_trust_graph_refresh}
  # A vertex: the tap leaves for the peer's detail (CIRISApp.kt:5093-5097, Screen.NetworkPeerDetail, CSD-104).
  - {id: open_peer, per: peer, present: has_rows, effect: [{leave: true}]}
```

**Reading the blocks.** Nothing on this screen writes. It reads the peer list
and draws it around this device; the identity read only labels the centre. The
canvas, its centre and the legend are there in every state, so a person always
sees where "this device" is; a vertex for a peer, and the count line above, need
a list with something in it. While the peer read is out nothing of an earlier
answer is drawn: the block is loading. Refresh is always enabled, as the code
has it: a press while a read is out asks again, which the model writes as an ask
that drops the answer first.

`refused` is one state for the operator gate's three answers. None carries an
id, so what the screen says follows from the status and from whether this
device sent a session, as CSD-048 §3.3 has it for the same gate:
`auth.not_signed_in` for a 401 to a read that carried no bearer,
`auth.session_expired` for one that carried a bearer, `auth.not_the_owner` for
the 403. The app meets the gate only when it reaches the node at an address
that is not loopback. A 5xx and a timeout are `error`, never a refusal.

**This screen reads no event stream.** `GET /v1/federation/events/{channel}`,
which the CSD-051 review found is not mounted at v0.7.5 (0.6: pending
(CIRISServer)), is not called here.

**What the model does not follow** (`CSD5.md` §6). Time: the per-peer reads
the list waits on, and two loads in flight after a quick second press. More than
one vertex: `open_peer` is checked for one peer, and the key in its tag keeps
two apart. Where a vertex is placed, its colour, an edge's opacity, the
legend's words, and the not-read glyph the centre carries while the identity
read has not answered (the `centre` instance is the label as read, present
only with an answer). Asking again drops the answer first, so the model draws
`loading` during a refresh; the code keeps the vertices there (gap
`refresh-keeps-rows`).

**Tags.** This card renames nothing in the Kotlin; `was:` records what the
screen has today, so the draft flow drives the same tags it does now.

| today (`NetworkTrustGraphScreen.kt`) | derived |
|---|---|
| `screen_federation_trust_graph` (`:145`) | `card_federation_trust_graph_page` |
| `btn_trust_graph_refresh` (`:130`) | `btn_federation_trust_graph_refresh` |
| `canvas_trust_graph` (`:302`) | `canvas_federation_trust_graph_tiers` |
| `federation_trust_graph_error`, `federation_trust_graph_not_on_this_node` (`ReadFailureBlock`, `:184-188`) | `state_federation_trust_graph_peers__error` |
| `empty_trust_graph` (`:212`) | `state_federation_trust_graph_peers__empty` |

Not in the Kotlin today: the block's root `state_federation_trust_graph_peers`
and its `__idle`, `__loading`, `__refused` and `__populated` bodies; the centre's
label `txt_federation_trust_graph_centre`; the count line
`stat_federation_trust_graph_count`; the legend
`card_federation_trust_graph_legend`; and a vertex,
`btn_federation_trust_graph_open_peer.<peer>`, which is a hit test on the canvas
with no tag. `entry` is not a control and draws nothing.

A rename touches the draft flow (`testing/flows/drafts/csd-046-network-trust-graph.yaml`,
which drives `screen_federation_trust_graph`, `canvas_trust_graph` and
`btn_trust_graph_refresh`) and the other repositories' federation tag lists
(CIRISAgent and CIRISServer `qa_runner/modules/web_ui/federation_screen_tags.py`,
which CSD-048 names for its tile).

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than §1, §2 and
§2.1 say, with a pattern that holds while it is so. `check_csd_code_gaps.py`
fails when an entry's pattern stops holding, so closing a gap means deleting
its entry in the same commit.

```yaml csd:code_gaps
- id: trusted-not-a-ring
  card: 'the peers stand in three tiers around this device: canonical nearest, the ones this device has trusted next, everyone else outside (section 1)'
  code: 'TrustGraphCanvas draws two rings: canonical peers on the inner one, and every other peer on the outer one, grouped by trust into fixed sectors (trusted top, unknown right, untrusted bottom, blocked left), so a trusted peer is no nearer than a blocked one'
  issue: 'CIRISClient#730'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkTrustGraphScreen.kt
  open_while: 'organic\.groupBy \{ it\.peer\.trust \}'
  blocked_on: 'section 6.1 question 2 (the client lead): whether the card''s three tiers or the code''s sectors are the ruling'
- id: edges-drawn-from-reads-beyond-the-list
  card: 'the graph is a projection of the peer list; nothing on it is computed that the list does not already carry (section 1)'
  code: 'before it holds the list the view model asks GET /v1/federation/peers/{key_id} once per peer, four at a time, and draws each edge with an opacity from the averaged per-medium reachability, or a default of 0.45 when none was sent. At v0.7.5 the node always sends reachability null (src/federation_peers.rs:590), so every edge is the default, the graph waits for one read per peer before it draws anything, and the legend says Edge opacity reflects per-medium reachability (network.trust_graph.legend.edge_hint)'
  issue: 'CIRISClient#730'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/federation/NetworkTrustGraphViewModel.kt
  open_while: 'fetchReachabilityCapped\(peerList\)'
  blocked_on: 'section 6.1 question 1 (the client lead): whether an edge draws anything until a node sends a per-peer figure'
- id: centre-not-labelled
  card: 'the centre vertex is this device, labelled with the key id the identity read answered, and the not-read glyph when that read did not answer (txt_federation_trust_graph_centre)'
  code: 'the screen collects vm.identity and never draws it: the centre is three circles with no label, so the identity read is asked on every load and changes nothing on screen. The view model also keeps the last identity when a re-read fails (it sets the value only on success, NetworkTrustGraphViewModel.kt:84-85), so a label drawn from it as it stands would show an earlier answer after a failed read'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkTrustGraphScreen.kt
  open_until: 'txt_federation_trust_graph_centre'
- id: gate-refusal-drawn-as-failed-read
  card: 'the operator gate''s 401 or 403 is an answer and draws the refused state, state_federation_trust_graph_peers__refused, with auth.not_signed_in, auth.session_expired or auth.not_the_owner'
  code: 'listFederationPeers throws a RuntimeException for every status that is not 2xx and drops the body, so a refusal draws federation_trust_graph_error, Couldn''t read this, with the exception''s English under it: Federation peer list failed: 401 Unauthorized'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkTrustGraphScreen.kt
  open_until: 'state_federation_trust_graph_peers__refused'
- id: bare-404-drawn-as-not-on-this-node
  card: 'a 404 on this route is a failed read and draws the error state: every v0.7.5 node mounts it as its own (src/compose.rs:1530)'
  code: 'ReadFailure.of reads any message holding 404 as NotOnThisNode, and ReadFailureBlock draws it as federation_trust_graph_not_on_this_node, an empty state with an info glyph rather than an error, with mobile.state_not_on_this_node, which says the thing belongs to an AI assistant and this device runs without one; that is not true of a route the node serves'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkTrustGraphScreen.kt
  open_while: 'tagPrefix = "federation_trust_graph"'
- id: empty-drawn-before-the-first-read
  card: 'before the first read is asked the block is idle; the empty sentence is drawn only for an answer (CSD/5 L3)'
  code: 'with no peers, no read in flight and no failure the screen draws empty_trust_graph, which is the first frame, before load() has set the loading flag: nothing holds not asked apart from an empty answer'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkTrustGraphScreen.kt
  open_until: 'state_federation_trust_graph_peers__idle'
- id: refresh-keeps-rows
  card: 'the person''s refresh is a read like the first: while it is out the block is loading, and no vertex of the earlier answer is drawn as the answer (CSD/5 L3)'
  code: 'refresh() is load(), which keeps the peers, and the spinner is drawn only while no peers are held, so after a press of refresh the old vertices and the count line stay and nothing says a read is out'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkTrustGraphScreen.kt
  open_while: 'peers\.isEmpty\(\) && loading ->'
- id: failed-reread-keeps-rows
  card: 'a read that fails draws the error state and no vertex (CSD/5 L3, whose named break is the last answer left on screen under an error)'
  code: 'after a refresh that fails the last peers and the count line stay drawn, with the exception''s English in an untagged card above the canvas (InlineError), and the read-failure block is drawn only while no peers are held'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkTrustGraphScreen.kt
  open_while: 'InlineError\(msg\)'
- id: loading-untagged
  card: 'the block says its state in a tag, state_federation_trust_graph_peers, with state_federation_trust_graph_peers__loading while a read is out'
  code: 'loading is a CircularProgressIndicator with no tag, and no tag carries the state as its value, so a flow cannot tell a pending read from a blank canvas'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkTrustGraphScreen.kt
  open_until: 'state_federation_trust_graph_peers__loading'
- id: parts-untagged
  card: 'a vertex is btn_federation_trust_graph_open_peer.<peer>, the count line is stat_federation_trust_graph_count and the legend is card_federation_trust_graph_legend'
  code: 'a vertex is a hit test on the canvas (detectTapGestures over the drawn positions) with no tag, and the count line and the legend register none, so no flow can open a peer from the graph, count its vertices or find the legend'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkTrustGraphScreen.kt
  open_until: '(?s)\A(?=.*btn_federation_trust_graph_open_peer)(?=.*stat_federation_trust_graph_count)(?=.*card_federation_trust_graph_legend)'
- id: back-from-a-vertex-lands-on-the-list
  card: 'a vertex opens the peer''s detail, and back from it returns to the graph it was opened from'
  code: 'back from Screen.NetworkPeerDetail goes to Screen.NetworkPeers, the list (CSD-033), whichever screen opened it, in both the legacy back map and the shell''s; NetworkPeerDetail does not carry where it came from'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 'is Screen\.NetworkPeerDetail -> Screen\.NetworkPeers'
```

Outside the model, and so not a gap of it: the legend says canonical peers are
the ones that "ship with the AI assistant" (`network.trust_graph.legend.canonical_hint`),
which is not what `canonical` means on the node (the directory's canonical
identity type, not withdrawn, `src/federation_peers.rs:377-398`), and names an AI
assistant on a screen that is the node's; a vertex's label is the first six
characters of the key id, since the node sends no alias
(`alias_override: None`, `src/federation_peers.rs:416`, `:482`); and the error block's
detail line is the exception's own English, outside the bundle
(`ui/screens/ReadFailure.kt:60`, drawn by `ui/primitives/StateBlock.kt`), as on
every screen that draws a read-failure block.

## 3. Contracts (who)

Read from source for this pass: CIRISServer v0.7.5 (`d8beb4f`) and CIRISAgent
v3.0.13. Nothing here was observed on a node (§5). The card was earlier
verified against CIRISServer 0.5.217; those lines were not read again.

### 3.1 The routes

| value | endpoint | owner | state |
|---|---|---|---|
| the peer set | `GET /v1/federation/peers` → `{peers: [LocalPeerState…], total}` | CIRISServer: `src/federation_peers.rs:505-518` (the handler), `:425-502` (the list), `:749-762` (the router, behind `require_operator`), merged at `src/compose.rs:1530`. CIRISAgent v3.0.13 declares no such path | live: `listFederationPeers` (`CIRISApiClient.kt:1749-1775`, the node's address). **The primary read**: the graph is drawn from it |
| the centre label | `GET /v1/federation/identity` → `{data: {signer_key_id, …}}` | CIRISServer: `src/federation_surface.rs:112` (public), `:117-158` | live: `getFederationIdentity` (`CIRISApiClient.kt:1719-1737`); **secondary**: its failure does not fail the graph. Read, and not drawn today (§2.2 `centre-not-labelled`) |
| per-peer reachability | `GET /v1/federation/peers/{key_id}` → `{peer, reachability: null}` | CIRISServer: `src/federation_peers.rs:567-593`, behind the same operator gate as the list (`:749-762`); 404 `peer not found` for a key the directory does not hold (`:575`), which is every announced-but-not-admitted peer | live: `getFederationPeer` from `fetchReachabilityCapped`, best-effort, failures swallowed. **Reachability is always null at v0.7.5** (`:590`): no node on 0.6 or later sends a per-peer figure ("47 keeps no per-peer ratio", the server's `FSD/SERVER_0_6_REV22_FEDERATION_SURFACE.md:100`; CSD-048 §3.2) |

### 3.2 The gate in front of the peer read

The same gate as CSD-048 §3.3, which gives its full table. `require_operator`
(`src/auth/operator_gate.rs:35-47`) lets a caller on the node's own host
through with no session; any other caller needs the owner's session
(`require_owner_session`, `src/federation_peers.rs:172-201`) and gets a 401 or
403 with `{"error": "<sentence>"}` and no `reason_id`, or a 503 when the session
store cannot be read. The 403's sentence speaks of "sideband writes" to a
caller who asked to read. CSD-048 §6.4 asks CIRISServer for ids on these
answers, filed as CIRISServer#1053, which names this route and the per-peer
one among the reads the gate fronts; with them `denied` becomes a refusal
keyed on `reason_id`. Until then the client can still tell the three apart by
status and by whether it sent a bearer, so the `refused` state is not blocked
on that ask (§2.2 `gate-refusal-drawn-as-failed-read`). The app on
a phone, and a desktop running its own node, reach the node on loopback and
never meet the gate.

## 4. Flow (how)

Open the hub, tap the Trust graph tile.

```yaml
expect:
  visible: [screen_federation_trust_graph, canvas_trust_graph, btn_trust_graph_refresh]
```

With the node down:

```yaml
expect:
  state: error
  visible: [federation_trust_graph_error]
  absent: [empty_trust_graph]
```

## 5. QA plan

Flow written (`testing/flows/drafts/csd-046-network-trust-graph.yaml`, floor `>=0.5.225`); it promotes to `testable` when it runs on the matrix. **It stays in `drafts/`:** `Screen.NetworkTrustGraph` is flow-only — `nav_map` derives no hop to it, so the runner waits for it after sign-in reaches Contacts, and the flow is `cannot-start` (red) on every leg. To move it: start on LayerGlobalCommons and tap its trust-graph tile (`tile_federation_trust_graph`), as csd-047 does.

The draft drives `screen_federation_trust_graph`, `canvas_trust_graph` and
`btn_trust_graph_refresh`, which §2.1 keeps as `was:` tags, so nothing it
asserts changes with this card. Its optional step asserts `tile_federation_map`
absent on the hub, which is CSD-051's surface, not this card's.

**Platforms.** All five. A vertex has no tag, so the populated assertion is the
canvas and the count is not assertable (the list, CSD-033, carries the count;
§2.2 `parts-untagged`).

**Not tested here.** Tapping a vertex (CSD-104's entry): it has no tag to press.

**Observed on a node, and read from source.** Nothing in §2.1 was observed on
a node. The answers of both reads and the gate's are read from source at
CIRISServer v0.7.5: `src/federation_peers.rs`, `src/federation_surface.rs`,
`src/auth/operator_gate.rs`, `src/self_identity.rs`, `src/compose.rs`. The
client at 0.6.18: the screen, the view model, `BaseFederationViewModel.kt`,
`ui/screens/ReadFailure.kt`, `CIRISApiClient.kt:1523-1530`, `:1719-1807`,
`models/federation/FederationIdentity.kt`, `CIRISApp.kt`. The one `where:`
clause (rows only with a 200) is read from the server's handler. That one peer
the client cannot decode fails the whole list is read from the client's model,
not seen.

**Unit tests.** None gives this view model an answer: no test holds that an
identity failure leaves the graph drawn, or that a refusal is told from a failed
read.

## 6. Delta — card vs API vs CC

* **One act, one card.** See the head of this file.
* **An identity failure does not fail the graph — fixed.** The two reads fail
  separately (`NetworkTrustGraphViewModel.kt:80-85`), so an unreadable identity
  never turns a readable peer list into an error. The identity is not drawn at
  all yet (§2.2).
* **Error is not empty — fixed while no peers are held.** A read that fails with
  no peers held draws the read-failure block, never the empty sentence. One that
  fails while peers are held leaves them under the exception's text (§2.2).

### 6.1 Open questions

1. **What an edge draws on a node that sends no per-peer figure.** Every node on
   0.6 or later answers `reachability: null`, so the code draws every edge at
   one default opacity under a legend that says opacity is reachability, after
   waiting for one read per peer. An edge can stop meaning anything but "this
   device knows this peer" until a node sends a figure, or the tile can wait for
   one. The server's own FSD says edge 47 "keeps no per-peer ratio"
   (`FSD/SERVER_0_6_REV22_FEDERATION_SURFACE.md:100`); CSD-048 §6.4 asks
   CIRISServer whether a 0.7 node will count reachability per medium
   (CIRISServer#1054, filed for the metrics read, not for this route).
   Decides: the client lead.
2. **Three tiers or two rings.** The mission puts trusted peers in a tier of
   their own. The code places them by sector on the outer ring. Whether the
   card's tiers or the code's sectors are the ruling is the client lead's; until
   then the card stands and the code is the gap.
