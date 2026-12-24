# CSD-033 — The peers this node holds (the Peers tile)

**CSD**: CSD-033 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the route map
**Covers**: `Screen.NetworkPeers` (`ui/screens/federation/NetworkPeersScreen.kt` + `viewmodels/NetworkPeersViewModel.kt`)
**Reads with**: **CSD-104** (a peer row opens `Screen.NetworkPeerDetail`: trust, appearance and the short-code ceremony live there, not here), CSD-046 (the same peer set drawn as a graph), CSD-051 (the hub)
**Flow**: `testing/flows/drafts/csd-033-network-peers.yaml` (floor `>=0.5.225`)

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can see every node this node knows — which are canonical, which
they have trusted, blocked or never judged — filter by that, and add a peer
from a node code. A peer list that could not be read never looks like an
empty one.**

Serves **Integrity**: the trust a row shows is *this node's* recorded judgement
(`LocalPeerState.trust`, a `config:*` sideband row at `cohort_scope: self`, CC
3.4.5.1), not a reputation. Changing it is CSD-104's act, behind the row.

## 2. Surface (what)

```yaml csd:surface
surface: null
screen: NetworkPeers
flow_only: true
entry: More › This device › Global Commons (the Network hub, CSD-051; CSD-149 §2.7) → the Peers tile (`NetworkTile.PEERS`, `tile_federation_peers`); also the back target of Screen.NetworkPeerDetail (CSD-104)
```

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:peer_key_id
    use: display-only
    type: string
    example: "ciris-node-9f21ab"
    renders: "one row per peer, alias or key id, canonical badge, trust chip; tapping it opens CSD-104"
    tag: "peer_row_{keyId}"
  - ceg: x_private:peer_trust
    use: display-only
    type: "enum[trusted,untrusted,blocked,unknown]"
    example: "unknown"
    renders: "the trust chip on the row, and the filter row above the list"
    tag: "peer_row_{keyId}"
  - ceg: x_private:show_ciris_infrastructure
    use: display-only
    type: bool
    example: false
    renders: "a switch: show the canonical CIRIS infrastructure peers or hide them"
    tag: switch_show_infra
  - ceg: x_private:node_code
    use: emit
    type: string
    example: "CIRIS-V1-…"
    renders: "the paste field in the add-peer sheet (drivable), the scan button, and the submit"
    tag: input_add_peer_code
```

```yaml csd:states
populated: {tag: list_peers}
empty:     {tag: empty_peers, renders: "'No peers yet' with the add-peer affordance — only after a read that returned zero rows"}
loading:   {renders: "CircularProgressIndicator while loading and the list is empty"}
error:     {tag: federation_peers_error, renders: "the read-failure block in place of the list: no answer, a 5xx, a 404 (every node this client serves mounts the route) or a body that does not decode. The code draws a 404 in a second block, federation_peers_not_on_this_node (gap bare-404-drawn-as-not-on-this-node). Never the dismissable banner over 'No peers yet'"}
```

### 2.1 The screen as a function of its inputs (CSD/5)

One read and one write. The screen asks `GET /v1/federation/peers` of this
device's node when it opens, when Refresh is pressed, when a filter is picked
and when the switch is turned on. The add sheet sends `POST
/v1/system/peers/add-from-code`, which is the AI assistant's. What each can
answer is read from the source of CIRISServer v0.7.5 and CIRISAgent v3.0.13,
cited in `csd:inputs`. **Read from source, not observed on a node:** every
`where:` clause, every answer named below, and the claim that a refusal of the
list carries no reason id. The hub's Peers tile that opens this screen is
CSD-051's instance (`open_tile`); this card models only `NetworkPeersScreen.kt`.

**Reading the blocks.**

* **The list.** The read is asked over the filter (`of: [filter]`): the client
  asks for the whole list and keeps the rows the filter names
  (`listFederationPeers`: "Node ignores the filter params — filter locally
  instead"), so a filter picked is a new question and the old answer is let go.
  The switch is not part of the question: turning it off hides the canonical
  rows of the answer held, and turning it on asks again in the code, to get back
  the rows the view model threw away (`setShowCirisInfrastructure`). The model
  keeps the whole answer and draws it through the switch, so it does not ask on
  the switch. A row is drawn when the answer holds a peer that is not canonical,
  or a canonical one with the switch on; the list is `empty` when the node
  answered and no row is drawn.
* **What the node can say.** A list (200). A refusal from the operator gate,
  401 or 403, whose body is one English sentence under `error` and no id:
  `declined`, drawn in the block's `refused` state. The gate lets the node's own
  host through, so the app meets it only when it addresses a node off its host
  (`CIRIS_NODE_URL`, `setLocalNodeUrl`). A 404 is not an answer here: every node
  this client serves mounts the route as its own, unconditionally, since
  CIRISServer v0.5.35 (the release that added `federation_peers.rs`; v0.5.167,
  v0.5.169, v0.5.225, v0.5.255, v0.6.0 and v0.7.5 `src/compose.rs:1530` all merge
  `federation_peers::router` outside any condition), and the oldest node this
  client serves is 0.5.168 (`compat/matrix.json`, `node_min`). So a 404 is
  `failed`, with a 503 (the store, or a node that cannot resolve its own key), a
  timeout and a body that does not decode. Today the client draws a 401 or 403
  as a failed read (gap `peer-list-refusal-drawn-as-failed`), and a 404 as an
  empty block with a sentence about an AI assistant that this route does not
  belong to (gap `bare-404-drawn-as-not-on-this-node`). CSD-046 reads the same
  route and draws its answers the same way.
* **A row** is one peer: its alias or a short key label, the canonical mark,
  the trust pill, the last ten characters of its key id. The model keeps the
  row and its trust (`trust`, a Chip). The canonical mark, the label and the key
  are parts of the row and untagged. A tap opens the peer (CSD-104), which is
  `open_peer`; its derived tag is drawn by nothing today, as the tap is on the
  row itself (`peer_row_{keyId}`).
* **Adding a peer.** `Add peer` opens a sheet with the paste field, Scan QR,
  Cancel and Add. The sheet is modal, so the model hides the filter, the switch,
  Refresh, Add peer and a row's tap while it is open; the rows stay drawn
  under it. Add is enabled once something is
  pasted; disabled, its reason is the field's own label above it
  (`network.peers.add_peer_paste_label`). Add opens a ConfirmSheet
  (`add_confirm`, below), and its confirm sends the code and nothing else. On a
  done answer the sheet closes, its text is cleared and the list is
  asked again. On a refusal the sheet stays open with the error line. When no
  answer came the list is asked again too (gap `add-failed-no-reread`). Typing
  clears the error line. Cancel closes the sheet and clears the text. Scan QR
  reads no code: it says that scanning is not built (gap
  `words-not-from-bundle`); the scanner is `feat/qr-encode-scan`'s.
* **The add puts down no CEG row.** The AI assistant records the peer in its own
  graph as a `CONFIG` node at `LOCAL` scope (`organic_peer/<key_id>`, at `trust =
  unknown`; CIRISAgent v3.0.13 `ciris_engine/logic/runtime/bootstrap_peers.py:436-497`,
  `_persist` :512-521), or refreshes
  `last_seen` on a row it already holds. That is not a family of the namespace
  registry, so `row: null`. It contacts no one and shares nothing, but it has
  no way back: no route of CIRISAgent v3.0.13 removes or changes that graph node.
  The seeder's only removal is `delete_for_test`, which "Production code MUST
  NOT call" (`bootstrap_peers.py:523-530`); its `set_trust` and
  `set_appearance` (:402-434) are called by no route; the generic `DELETE
  /v1/memory/{node_id}` (`routes/memory.py:441`) cannot name it, as its id
  holds a `/` and the path parameter is one segment; and the 409 for a key
  already held asks the caller to "confirm out-of-band before removing the
  existing entry" (`routes/system/peers.py:306-314`), a removal no route offers.
  A write with `row: null` and no way back is `way_back: none` and confirmed
  (L6, `rowless_irreversible_unconfirmed`), so Add opens a ConfirmSheet. The
  screen sends at once today (gap `add-peer-unconfirmed`). A route that removes
  a peer added by code would make it one step (Open, below).
* **On a device with no AI assistant** the press sends nothing:
  `addPeerFromNodeCode` throws `RouteNotOnThisHost` and the sheet draws its
  message in the error line. The model has no answer for a request that was not
  made; the error line is drawn as for the `refused` branch, which is where the
  model puts it. Before the client knows its mode (`clientMode` unset) it does
  send, and a node with no AI assistant mounts no brain fallback
  (`src/compose.rs:1617-1626`), so the answer is a bare 404, also drawn in the
  error line. What the line says is gap `add-error-raw-english`.
* **Time is left out.** The spinner in Add while the request is out, and Add
  disabled then, are not modelled: the write is instant. The order of two list
  reads in flight is held to L11 (an older answer is not drawn), which the code
  does not do (gap `older-answer-drawn-under-new-filter`).

**Open (CIRISAgent, CIRISServer; Eric decides both).** (1) The add writes the
AI assistant's graph, and the list is read from the node's own directory and the
announced-peer rows edge writes (`collect_peers`, `federation_peers.rs:425-503`);
nothing in it reads the AI assistant's graph. Read from source, then, a peer
added by code is in the next list read only when the node holds its key itself
(admitted, or heard announcing), and the re-read after a done add may show no
new row. Whether the add should be the node's (the ask in §6) or the list should
carry the AI assistant's peers is CIRISServer's and CIRISAgent's to settle.
(2) Whether a peer added by code should have a way back: a removal route in
CIRISAgent (or the node's add of (1) with one) would make the add one step and
retire `add_confirm` and gap `add-peer-unconfirmed` with it. Until one exists the
card models what L6 asks of a write with no way back.

```yaml csd:inputs
local:
  # The filter chip picked (NetworkPeersViewModel._filter). Picking one asks the list again.
  filter:     {type: enum, values: [all, canonical, trusted, unknown, untrusted, blocked]}
  # "Show CIRIS infrastructure" (_showCirisInfrastructure, true at start): whether canonical peers are drawn.
  show_infra: {type: bool, init: true}
  # The add sheet is open (_addPeerSheetOpen).
  adding:     {type: bool}
  # The pasted node code (_addPeerInput). closeAddPeerSheet clears it.
  code:       {type: text, lives_while: adding}
  # The sheet's error line (_addPeerError): cleared on open, on close and on a keystroke. A refusal of the add is
  # keyed on the AI assistant's `error` (INVALID_NODE_CODE, PUBKEY_CONFLICT, BOOTSTRAP_SEEDER_UNAVAILABLE); its 401,
  # 403 and 423 carry `detail` instead (detail.kind for the owner's stop). The client reads neither today (gap
  # add-error-raw-english).
  add_error:  {type: enum, values: [none, refused, failed], keyed_on: error, lives_while: adding}
reads:
  # GET {node}/v1/federation/peers (CIRISServer v0.7.5, src/federation_peers.rs:752, list_peers :506-518;
  # listFederationPeers at LOCAL_NODE_URL). Behind the operator gate (:750-760, auth/operator_gate.rs:35-47):
  # the node's own host passes, anyone else needs an owner session.
  #   listed:   200 {peers: [LocalPeerState…], total} (:506-518). Admitted keys of the peer identity types, the
  #             node's own key left out (:431-446), then announced-but-not-admitted keys at canonical=false and
  #             trust "unknown" unless the owner marked them (:461-487).
  #   declined: 401 {error: "missing bearer session token" | "invalid or expired session"} or 403 {error:
  #             "…require the owner (SYSTEM_ADMIN) role"} (require_owner_session, federation_peers.rs:172-201; the
  #             body is err(), :114-116). One English sentence and no id, so it is not named `refused`. Met only
  #             off the node's host (auth/loopback.rs:38-42).
  # failed: a 503 {error: "store: …"} (:435, :199) or the node unable to resolve its own key (:128-137), a
  # timeout, a body that does not decode, and a 404: the route is mounted unconditionally (src/compose.rs:1530)
  # on every node since v0.5.35, older than this client's node_min (0.5.168), so no node it serves lacks it.
  peers:
    via: {verb: GET, path: /v1/federation/peers}
    of: [filter]
    carries:
      answer:    {type: enum, values: [listed, declined]}
      # Among the rows the filter keeps, one is not canonical.
      organic:   {type: bool, facet: data}
      # Among the rows the filter keeps, one is canonical.
      canonical: {type: bool, facet: data}
    where:
      # Rows come with a 200 only (:506-518).
      - "peers.answer = listed or not (peers.organic or peers.canonical)"
writes:
  # POST {baseUrl}/v1/system/peers/add-from-code {code} (CIRISAgent v3.0.13, routes/system/peers.py:250-334;
  # require_system_admin, :44, dependencies/auth.py:802-822). A node passes it to its AI assistant
  # (CIRISServer v0.7.5, src/compose.rs:1612-1626).
  #   done:    200 {data: {peer, was_already_present}} (peers.py:330).
  #   refused: 400 {error: INVALID_NODE_CODE, subtype: MALFORMED | CHECKSUM_MISMATCH | INVALID_VERSION} (:278, :326);
  #            409 {error: PUBKEY_CONFLICT, …} (:304), nothing changed; 503 {error: BOOTSTRAP_SEEDER_UNAVAILABLE}
  #            (:290); 403 "Insufficient permissions…" (auth.py:806); 401; 423 {detail: {kind: stopped_by_owner}}
  #            while the owner's stop stands (middleware/held_allowlist.py:52-81); a bare 404 from a node with no
  #            AI assistant, when the client sends before it knows its mode (src/compose.rs:1617-1626).
  #   failed:  no answer, a timeout, the node's 502 when its AI assistant does not answer (src/proxy.rs:283).
  # Not a CEG row: a CONFIG graph node at LOCAL scope in the AI assistant's own graph (bootstrap_peers.py:436-497,
  # :512-521). No route removes or changes it (§2.1), so it has no way back and is confirmed (L6).
  add_peer:
    via: {verb: POST, path: /v1/system/peers/add-from-code}
    sends: [code]
    row: null
    way_back: none
    confirm: true
defs:
  listed:   "peers = ok and peers.answer = listed"
  has_rows: "peers = ok and peers.answer = listed and (peers.organic or (show_infra and peers.canonical))"
```

```yaml csd:view
flow: network_peers
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkPeersScreen.kt
instances:
  - {id: page, primitive: CardShell, was: screen_federation_peers}
  # The filter row (FilterRow): six chips and the switch. Under the modal sheet they cannot be reached.
  - {id: filter, primitive: Choice, var: filter, present: "not adding", on_change: [{ask: peers}], was: "btn_filter_$target"}
  - {id: show_infra, primitive: Choice, var: show_infra, present: "not adding", was: switch_show_infra}
  - id: list
    primitive: StateBlock
    of: peers
    states:
      idle:             "peers = idle"
      loading:          "peers = pending"
      error:            "peers = failed"
      refused:          "peers = ok and peers.answer = declined"
      empty:            "listed and not has_rows"
      populated:        has_rows
    was:
      populated: list_peers
      empty: empty_peers
      error: [federation_peers_error, federation_peers_not_on_this_node]
    was_why: "a failed read is one state; the code draws a 404 in a second block, federation_peers_not_on_this_node, whose sentence speaks of an AI assistant, and every node this client serves mounts this route as its own, so a 404 here is the same failed read"
  - {id: peer, primitive: ItemRow, of: peers, per: peer, present: has_rows, was: "peer_row_${peer.keyId}"}
  - {id: trust, primitive: Chip, of: peers, per: peer, present: has_rows}
  # The add sheet (ModalBottomSheet → AddPeerSheet), where the code is pasted. It is not the confirm: its Add opens
  # add_confirm.
  - id: add_sheet
    primitive: CardShell
    present: adding
    was: [sheet_add_peer, dialog_add_peer]
    was_why: "dialog_add_peer is a second name the sheet's column and its title carry, kept for the QA walk-test that waits on it (NetworkPeersScreen.kt:411-427)"
  - {id: code, primitive: Field, var: code, present: adding, on_change: [{set: {add_error: none}}], was: input_add_peer_code}
  - {id: add_error, primitive: FieldRow, present: "adding and add_error != none", was: text_add_peer_error}
  # The add has no way back (§2.1), so it is sent only from this sheet's confirm (L6). Not built: Add sends at once
  # (gap add-peer-unconfirmed).
  - id: add_confirm
    primitive: ConfirmSheet
    while: adding
    shows: []
    confirm:
      - issue: add_peer
        on_ok:      [{set: {adding: false}}, {ask: peers}]
        on_refused: [{set: {add_error: refused}}]
        on_fail:    [{set: {add_error: failed}}, {ask: peers}]
```

```yaml csd:acts
acts:
  # Not a press: LaunchedEffect(Unit) { viewModel.load() } asks when the screen is composed.
  - {id: entry, present: "peers = idle", effect: [{ask: peers}]}
  # The top bar's refresh glyph. Disabled while the read is out.
  - {id: refresh, present: "not adding", enabled: "peers != pending", reason: mobile.state_loading,
     effect: [{ask: peers}], was: btn_federation_peers_refresh}
  # A row's tap opens the peer (Screen.NetworkPeerDetail, CSD-104).
  - {id: open_peer, per: peer, present: "has_rows and not adding", effect: [{leave: true}], was: "peer_row_${peer.keyId}"}
  # The floating "Add peer" button.
  - {id: add, present: "not adding", effect: [{set: {adding: true}}], was: btn_add_peer}
  - id: add_submit
    present: adding
    enabled: "code != blank"
    # The field's own label, drawn above it: "Paste node code".
    reason: network.peers.add_peer_paste_label
    # Clears the error line (submitAddPeer does, at the send) and opens the confirm; today it sends the code itself
    # (gap add-peer-unconfirmed).
    effect: [{set: {add_error: none}}, {open: add_confirm}]
    was: btn_add_peer_submit
  - {id: add_cancel, present: adding, effect: [{set: {adding: false}}], was: btn_add_peer_cancel}
  # Scan QR reads no code today: a snackbar says scanning is not built.
  - {id: scan_qr, present: adding, effect: [], was: btn_scan_qr}
```

**The back arrow is a draft.** The fence below is not checked by the gate, which
reads only the `id:` it names.

```yaml csd5-draft
acts:
  # NetworkPeersScreen.kt:96-114: the arrow is ScreenTopBar's navigationIcon, on a window that is not compact. Inside
  # the shell ScreenTopBar draws no navigationIcon (ui/shell/ScreenTopBar.kt:84-106), and this screen is drawn only
  # inside the shell (CIRISApp.kt:2601-2605, :6389-6418), so the arrow is never drawn. The shell's own back leaves.
  - {id: back, effect: [{leave: true}]}
```

*Why it is a draft.* `btn_network_peers_back` is in the Kotlin, so the model must
account for it, and it is drawn in no state a person can reach: as a gated act
it would be an instance that is never present. *Whose the mismatch is.* The
client's: the arrow is code that cannot run. *What moves it.* Nothing moves it
into the gated blocks. Deleting the arrow from `NetworkPeersScreen.kt` deletes
this fence with it, and the draft flow's last step, which presses it, moves to
the shell's back.

**Old tags.** Nothing is renamed with this card; the draft flow drives the old
names (`python3 packaging/check_csd5.py --tags CSD-033`).

| today | derived |
|---|---|
| `screen_federation_peers` | `card_network_peers_page` |
| `btn_filter_{all,canonical,trusted,unknown,untrusted,blocked}` | `opt_network_peers_filter.<value>` |
| `switch_show_infra` | `opt_network_peers_show_infra.<true/false>` |
| `list_peers` / `empty_peers` / `federation_peers_error` and `federation_peers_not_on_this_node` | `state_network_peers_list` (its value is the state), with the bodies `state_network_peers_list__populated` / `__empty` / `__error` (both failure tags) |
| (none: the confirm is not built) | `add_confirm`'s ConfirmSheet tags |
| `peer_row_{keyId}` | `row_network_peers_peer.<keyId>`; the tap, `btn_network_peers_open_peer.<keyId>` |
| `btn_federation_peers_refresh` | `btn_network_peers_refresh` |
| `btn_add_peer` | `btn_network_peers_add` |
| `sheet_add_peer`, `dialog_add_peer` | `card_network_peers_add_sheet` |
| `input_add_peer_code` | `input_network_peers_code` |
| `text_add_peer_error` | `txt_network_peers_add_error` |
| `btn_add_peer_submit`, `btn_add_peer_cancel`, `btn_scan_qr` | `btn_network_peers_add_submit`, `btn_network_peers_add_cancel`, `btn_network_peers_scan_qr` |

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than what §2 and
§2.1 say, with a pattern that holds while it is so. `check_csd_code_gaps.py`
fails when an entry's pattern stops holding, so closing a gap means deleting its
entry in the same commit.

```yaml csd:code_gaps
- id: peer-list-refusal-drawn-as-failed
  card: 'a 401 or 403 from the operator gate is an answer (peers.answer = declined): the list block is refused, with auth.not_signed_in, auth.session_expired or auth.not_the_owner'
  code: 'listFederationPeers throws "Federation peer list failed: <status>" for every non-2xx without reading the body, and ReadFailure.of makes it Failed, so a 401 or 403 draws federation_peers_error, "Couldn''t read this … Try refreshing", which refreshing does not fix'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'throw RuntimeException\("Federation peer list failed: \$\{response\.status\}"\)'
- id: bare-404-drawn-as-not-on-this-node
  card: 'a 404 on this route is a failed read and draws the error state: every node this client serves mounts it as its own (src/compose.rs:1530; since CIRISServer v0.5.35, below node_min 0.5.168)'
  code: 'ReadFailure.of reads any message holding 404 as NotOnThisNode, and ReadFailureBlock draws it as federation_peers_not_on_this_node, an empty state with an info glyph rather than an error, with mobile.state_not_on_this_node: "It belongs to an AI assistant, and this device runs without one", which is not true of a route the node serves'
  issue: 'CIRISClient#716'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkPeersScreen.kt
  open_while: 'tagPrefix = "federation_peers",'
- id: add-peer-unconfirmed
  card: 'the add has no way back (no route removes or changes a peer added by code), so Add opens a ConfirmSheet and the code is sent only from its confirm (L6, way_back: none)'
  code: 'Add calls submitAddPeer, which sends the code at once; no sheet stands in front of it'
  issue: 'CIRISClient#716'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkPeersScreen.kt
  open_while: 'onSubmit = \{ viewModel\.submitAddPeer\(\) \},'
- id: empty-drawn-before-ask
  card: 'before the first read is asked the block is idle: nothing is drawn as the answer (CSD/5 L3)'
  code: 'the screen draws EmptyState ("No peers yet") whenever the list is empty, nothing is loading and no failure is held, which is so in the frames before load() sets loading'
  issue: 'CIRISClient#716'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkPeersScreen.kt
  open_while: '\} else if \(peers\.isEmpty\(\)\) \{\s*EmptyState\(\)'
- id: reread-keeps-list
  card: 'asking the list again drops the old answer first: while a read is out the block is loading and no row of an earlier answer is drawn (CSD/5 L3, L11)'
  code: 'the spinner is drawn only while the list is empty, so Refresh, a filter picked and each return to the screen (the view model is the app''s, viewModel { NetworkPeersViewModel(apiClient) }) keep the previous rows drawn until the answer lands'
  issue: 'CIRISClient#716'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkPeersScreen.kt
  open_while: '\} else if \(loading && peers\.isEmpty\(\)\) \{'
- id: failed-reread-keeps-list
  card: 'a read that fails is the error block whatever was drawn before: the rows of an earlier answer are not drawn under it (CSD/5 L3; §1, a list that could not be read never looks like a list that was)'
  code: 'when a re-read fails with rows held, the old rows stay and the dismissable banner_federation_error (ErrorBanner, NetworkIdentityScreen.kt) is drawn above them with the raw exception text; once dismissed, the old list reads as current'
  issue: 'CIRISClient#716'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkPeersScreen.kt
  open_while: 'val listUnread = peers\.isEmpty\(\) && readFailure != null'
- id: older-answer-drawn-under-new-filter
  card: 'an answer is about its question (L11): the answer to the list asked under one filter is not drawn under another'
  code: 'refresh launches a new read each time and none is cancelled or checked against the filter on its return, so when a filter is picked while a read is out the answer that lands last is drawn, under whichever chip is selected'
  issue: 'CIRISClient#716'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/NetworkPeersViewModel.kt
  open_while: '_peers\.value = sortPeers\(applyInfraToggle\(resp\.peers\)\)'
- id: refresh-pressable-while-disabled
  card: 'Refresh is disabled while the read is out, and disabled means it cannot be pressed'
  code: 'the IconButton is enabled = !loading but its testableClickable gets no enabled, so the clickable it adds and the /click handler stay live (TestAutomation.kt:340-345): a press while loading starts a second read'
  issue: 'CIRISClient#629'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkPeersScreen.kt
  open_while: 'enabled = !loading,\s*modifier = Modifier\.testableClickable\("btn_federation_peers_refresh"\) \{'
- id: refresh-reason
  card: 'Refresh, disabled while the read is out, says why (mobile.state_loading)'
  code: 'the refresh glyph is greyed with no words, and while rows are held no spinner says a read is out either'
  issue: 'CIRISClient#700'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkPeersScreen.kt
  open_until: 'mobile\.state_loading'
- id: submit-pressable-while-disabled
  card: 'Add is disabled until a code is pasted and while a request is out, and disabled means it cannot be pressed'
  code: 'the Button is enabled = input.isNotBlank() && !inFlight but its testableClickable gets no enabled, so the clickable it adds and the /click handler stay live (TestAutomation.kt:340-345): a press with nothing pasted draws the English "Empty code", and a press while a request is out sends the code a second time'
  issue: 'CIRISClient#629'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkPeersScreen.kt
  open_while: 'enabled = input\.isNotBlank\(\) && !inFlight,\s*modifier = Modifier\s*\.weight\(1f\)\s*\.testableClickable\("btn_add_peer_submit"\) \{'
- id: add-error-raw-english
  card: 'a refused add is drawn by its reason id, the AI assistant''s `error`: INVALID_NODE_CODE (by subtype), PUBKEY_CONFLICT, BOOTSTRAP_SEEDER_UNAVAILABLE, the owner''s stop (detail.kind), and a 401 or 403; on a device with no AI assistant the line says this device cannot add a peer from a code without one; each from the bundle'
  code: 'addPeerFromNodeCode throws "NodeCode add failed: <status>" without reading the body, and the sheet draws the exception message as it is: English, a status code, never the reason; with no AI assistant it draws RouteNotOnThisHost''s "…is not served by this node (it runs without an agent)"'
  issue: 'CIRISClient#716'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/NetworkPeersViewModel.kt
  open_while: '_addPeerError\.value = msg'
- id: add-failed-no-reread
  card: 'when no answer came for an add, the list is asked again (on_fail asks peers), so the screen shows what the node holds and not only that the add is unknown'
  code: 'submitAddPeer refreshes only after a done answer; after a failure it draws the error line and leaves the list as it was'
  issue: 'CIRISClient#716'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/NetworkPeersViewModel.kt
  open_while: '_addPeerError\.value = msg\s*\} finally \{'
- id: add-error-row-drawn-empty
  card: 'the error line is drawn only when an add was refused or failed, so a flow that sees text_add_peer_error knows the add did not land'
  code: 'AddPeerSheet always draws the tagged Text, empty when there is no error ("so text_add_peer_error is discoverable … even when the error string hasn''t arrived yet"), so seeing the tag proves nothing'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkPeersScreen.kt
  open_while: 'text = error\.orEmpty\(\),'
- id: filtered-empty-says-no-peers
  card: 'when the node answered rows and the filter or the switch hides every one, the empty block says that nothing matches what is picked, not that there are no peers'
  code: 'EmptyState takes no argument and always draws "No peers yet" and "Share your node code to invite, or add a peer''s code", under the Blocked chip and with the switch off alike'
  issue: 'CIRISClient#716'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkPeersScreen.kt
  open_while: 'private fun EmptyState\(\) \{'
- id: words-not-from-bundle
  card: 'every word the screen draws or speaks is in the person''s language, from the bundle'
  code: 'Scan QR shows the English literal "QR scanning coming soon" although network.peers.add_peer_scan_qr_unavailable holds it; a row''s trust glyph speaks the wire word (peer.trust.wire) to a screen reader'
  issue: 'CIRISClient#716'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkPeersScreen.kt
  open_while: 'message = "QR scanning coming soon",|contentDescription = peer\.trust\.wire,'
```

**Strings these need that the English bundle does not hold.** One per
refusal of the add (a code that is malformed, has a bad checksum or a version
this AI assistant does not read; a peer already held under another key; the AI
assistant not ready to add peers) and one for a device with no AI assistant; an
empty line for a filter or switch that hides every row; the facts of the add's
ConfirmSheet (that the peer is kept by this device's AI assistant and cannot be
removed). Strings that exist and fit: `mobile.state_loading` for Refresh,
`notice.stop.text` for the owner's stop, `auth.not_signed_in` and
`auth.session_expired` for a 401 and `auth.not_the_owner` for a 403 (the list's
and the add's), `mobile.state_read_failed` for a 404 of the list,
`network.peers.add_peer_scan_qr_unavailable` for Scan QR.

## 3. Contracts (who)

Read from source at CIRISServer v0.7.5 and CIRISAgent v3.0.13 (first written against CIRISServer 0.5.217 and CIRISAgent `main`).

| value | endpoint | owner | state |
|---|---|---|---|
| the peer list | `GET /v1/federation/peers[?canonical_only&trust]` → `{peers: [LocalPeerState…], total}` (`src/federation_peers.rs:752`, handler `list_peers` `:506`, behind the operator gate `:750-760`; the node ignores the two queries and the client filters) | CIRISServer | live — `listFederationPeers` (`CIRISApiClient.kt:1749`, node URL) into `LocalPeerState {key_id, pubkey_ed25519_base64, pubkey_ml_dsa_65_base64?, canonical, trust, first_seen, appearance?, alias_override?, notes?, last_seen?}` |
| add a peer from a node code | `POST /v1/system/peers/add-from-code {code}` → `{data: {peer, was_already_present}}`; 400 `INVALID_NODE_CODE {subtype}`, 409 `PUBKEY_CONFLICT`, 503 `BOOTSTRAP_SEEDER_UNAVAILABLE` (CIRISAgent `routes/system/peers.py:250`, SYSTEM_ADMIN) | CIRISAgent | live on the agent only — `addPeerFromNodeCode` raises `RouteNotOnThisHost` in `ClientMode.NODE`, so no request is made and the sheet draws that exception's English message instead of a raw 404 (gap `add-error-raw-english`). **No node-side equivalent exists**: a bare node cannot add a peer by code from this card |
| a row's trust and appearance, the short-code check | `PUT /v1/federation/peers/{key_id}/trust`, `…/appearance` (the `…/sas` pair is retired on v0.7.5, `federation_peers.rs:779-780`) | CIRISServer | live — **CSD-104's card**, reached by tapping a row |

## 4. Flow (how)

Open the hub, tap the Peers tile.

```yaml
expect:
  visible: [screen_federation_peers, switch_show_infra, btn_add_peer]
```

With at least one peer:

```yaml
expect:
  state: populated
  visible: [list_peers]
  count: {of: "peer_row_*", min: 1}
```

Tap `btn_add_peer`, type into `input_add_peer_code`:

```yaml
do:
  - click: btn_add_peer
  - input: {input_add_peer_code: "not-a-code"}
  - click: btn_add_peer_submit
expect:
  visible: [sheet_add_peer, text_add_peer_error]
```

With the node down:

```yaml
expect:
  state: error
  visible: [federation_peers_error]
  absent: [empty_peers]
```

## 5. QA plan

Flow written (`testing/flows/drafts/csd-033-network-peers.yaml`, floor `>=0.5.225`); it promotes to `testable` when it runs on the matrix. **It stays in `drafts/`:** `Screen.NetworkPeers` is flow-only — `nav_map` derives no hop to it, so the runner waits for it after sign-in reaches Contacts, and the flow is `cannot-start` (red) on every leg. To move it: start on LayerGlobalCommons (which has a hop) and tap `tile_federation_peers`, as csd-047 does.

**Platforms.** All five. The add-by-code path needs an agent; the bare-node leg
asserts the sheet's "not on this node" copy instead.

**Not tested here.** The QR scanner (`btn_scan_qr`; the scanner primitive is
`feat/qr-encode-scan`'s). Everything behind a row (CSD-104).

**What the draft flow proves, against §2.1 (read from source; the flow has not
run).** Its `the_paste_field_takes_input` step asserts `text_add_peer_error`
visible after Add, and that tag is drawn, empty, whenever the sheet is open
(gap `add-error-row-drawn-empty`): the step passes whether or not an error came
back. Its `back_returns_to_the_hub` step presses `btn_network_peers_back`,
which is never drawn inside the shell (§2.1, the draft fence): that step cannot
pass as written and wants the shell's back. Its "bare-node leg asserts the
sheet's 'not on this node' copy" is the English exception message today (gap
`add-error-raw-english`). The derived tags of §2.1 rename nothing, so the flow's
tags are unchanged.

## 6. Delta — card vs API vs CC

* **Error is not empty — fixed for the first read.** A failed list read with
  no rows held is the read-failure block, not a dismissable banner over "No
  peers yet" that, once dismissed, would make a dead node read as a node with no
  peers. A failed re-read still keeps the old rows under that banner (gap
  `failed-reread-keeps-list`).
* **The paste field has an input sink — fixed**, so `/input` accepts it and a
  flow can add a peer.
* **Add-by-code is agent-only.** The node has `/v1/federation/node-code` to *give*
  a code and no route to *take* one; the seeder lives in the agent. **Ask
  (CIRISServer):** `POST /v1/federation/peers/add-from-code`, so a bare node can
  add a peer from this card.
* **Duplication.** `GET /v1/federation/peers` is also read by Contacts,
  DataManagement, Delegations, ManageConsent, NetworkContent and the trust graph.
  Those are reads of one list for different questions; the only mutation on this
  card (`add-from-code`) is called from nowhere else.
