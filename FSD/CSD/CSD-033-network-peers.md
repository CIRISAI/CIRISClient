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

**The rows are devices and services, never people**: the server lists the keys of the kinds node, steward, wise authority,
accord holder, partner, witness and agent, and the devices it heard announce themselves (`src/federation_peers.rs`; seen on
servers of 0.7.9, where nobody's contact was in it). So the filter by trust stands here. It goes by what a row draws
(`shownTrust`): a server answers `trusted` for a known key though nobody chose it, and for an id no word is kept for the row
and the filter say that nothing was decided.

## 2. Surface (what)

```yaml csd:surface
surface: null
screen: NetworkPeers
flow_only: true
entry: More › This device › Global Commons (the Network hub, CSD-051; CSD-149 §2.7) → the Peers tile (`NetworkTile.PEERS`, `tile_federation_peers`); also the back target of Screen.NetworkPeerDetail (CSD-104) for a peer opened from this list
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
empty:     {tag: empty_peers, renders: "'No peers yet' with the add-peer affordance — only after a read that returned zero rows. 'No peer matches what is picked above.' when it returned rows and the filter or the switch hides every one"}
loading:   {tag: state_network_peers_list__loading, renders: "a spinner in place of the list whenever the read is out: the first one, Refresh, a filter picked and the next visit alike"}
error:     {tag: federation_peers_error, renders: "the read-failure block in place of the list: no answer, a 5xx, a 404 (every node this client serves mounts the route) or a body that does not decode, whatever was drawn before. Never the dismissable banner over 'No peers yet'"}
```

### 2.1 The screen as a function of its inputs (CSD/5)

One read and one write. The screen asks `GET /v1/federation/peers` of this
device's node when it opens, when Refresh is pressed and when a filter is
picked. The add sheet sends `POST
/v1/system/peers/add-from-code`, which is the AI assistant's. What each can
answer is read from the source of CIRISServer v0.7.5 and CIRISAgent v3.0.13,
cited in `csd:inputs`. **Read from source, not observed on a node:** every
`where:` clause, every answer named below, and the claim that a refusal of the
list carries no reason id. The hub's Peers tile that opens this screen is
CSD-051's instance (`open_tile`); this card models only `NetworkPeersScreen.kt`.

**Reading the blocks.**

* **The list.** The read is asked over the filter (`of: [filter]`): the client
  asks for the whole list and keeps the rows the filter names
  (`NetworkPeersViewModel.refresh`; the node ignores the filter's queries), so a
  filter picked is a new question and the old answer is let go, the one still
  out with it.
  The switch is not part of the question: the view model keeps the whole answer
  and draws it through the switch, so turning it off hides the canonical rows,
  turning it on draws them again, and neither asks anything. A row is drawn when
  the answer holds a peer that is not canonical,
  or a canonical one with the switch on; the list is `empty` when the node
  answered and no row is drawn, and it says which: that there are no peers, or
  that none matches what is picked.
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
  timeout and a body that does not decode. CSD-046 reads the same
  route and draws its answers the same way.
* **A row** is one peer: its alias or a short key label, the canonical mark,
  the trust pill, the last ten characters of its key id. The model keeps the
  row and its trust (`trust`, a Chip). The canonical mark, the label and the key
  are parts of the row and untagged. A tap opens the peer (CSD-104), which is
  `open_peer`; the tap is on the row itself (`peer_row_{keyId}`), and its derived
  tag is on what the row holds and does the same.
* **Adding a peer.** `Add peer` opens a sheet with the paste field, Scan QR,
  Cancel and Add. The sheet is modal, so the model hides the filter, the switch,
  Refresh, Add peer and a row's tap while it is open; the rows stay drawn
  under it. Add is enabled once something is
  pasted; disabled, its reason is the field's own label
  (`network.peers.add_peer_paste_label`), said again under the button. Add opens
  a ConfirmSheet (`add_confirm`, below) that shows the code's two ends, what is
  kept and that it cannot be taken back, and its confirm sends the code and
  nothing else. On a
  done answer the sheet closes, its text is cleared and the list is
  asked again. On a refusal the sheet stays open with the error line, which says
  why by the reason the AI assistant named. When no
  answer came the line says that it isn't known whether the peer was added, and
  the list is asked again too. Typing
  clears the error line. Cancel closes the sheet and clears the text. Scan QR
  reads no code: a line in the sheet says that scanning is not built
  (`scan_unavailable`); the scanner is `feat/qr-encode-scan`'s.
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
  (L6, `rowless_irreversible_unconfirmed`), so Add opens a ConfirmSheet. A route
  that removes a peer added by code would make it one step (Open, below).
* **On a device with no AI assistant** the press sends nothing:
  `addPeerFromNodeCode` throws `RouteNotOnThisHost` and the error line says that
  only an AI assistant can add a peer from a code. The model has no answer for a request that was not
  made; the error line is drawn as for the `refused` branch, which is where the
  model puts it. Before the client knows its mode (`clientMode` unset) it does
  send, and a node with no AI assistant mounts no brain fallback
  (`src/compose.rs:1617-1626`), so the answer is a bare 404, and the
  error line says the same.
* **Time is left out.** The spinner in Add while the request is out, and Add
  disabled then, are not modelled: the write is instant. An add that is out
  outlives its sheet and the page: it is not sent again, and its answer is said
  only in the sheet it was sent from. The order of two list
  reads in flight is held to L11 (an older answer is not drawn): the next
  question stops the one before.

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
retire `add_confirm`. Until one exists the
card models what L6 asks of a write with no way back.

```yaml csd:inputs
local:
  # The filter chip picked (NetworkPeersViewModel._filter). Picking another one asks the list again.
  filter:     {type: enum, values: [all, canonical, trusted, unknown, untrusted, blocked]}
  # "Show CIRIS infrastructure" (_showCirisInfrastructure, true at start): whether canonical peers are drawn.
  show_infra: {type: bool, init: true}
  # The add sheet is open (_addPeerSheet).
  adding:     {type: bool}
  # The pasted node code (_addPeerInput). closeAddPeerSheet clears it.
  code:       {type: text, lives_while: adding}
  # The sheet's error line (_addPeerProblem): cleared on open, on close, on a keystroke and when Add is pressed. A
  # refusal of the add is keyed on the AI assistant's `error` (INVALID_NODE_CODE by its subtype, PUBKEY_CONFLICT,
  # BOOTSTRAP_SEEDER_UNAVAILABLE); its 401, 403 and 423 carry `detail` instead (detail.kind for the owner's stop).
  # addPeerProblemOf reads them.
  add_error:  {type: enum, values: [none, refused, failed], keyed_on: error, lives_while: adding}
  # Scan QR was pressed: the sheet says that scanning is not built.
  scan_said:  {type: bool, lives_while: adding}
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
    was_why: "ReadFailureBlock has a second tag, for a route the device does not serve. Every node this client serves mounts this one, so a 404 is a read that failed (PageRead.servedEverywhere) and the second tag is never drawn"
  - {id: peer, primitive: ItemRow, of: peers, per: peer, present: has_rows, was: "peer_row_${peer.keyId}"}
  - {id: trust, primitive: Chip, of: peers, per: peer, present: has_rows, was: "chip_network_peers_trust.${peer.keyId}"}
  # The add sheet (ModalBottomSheet → AddPeerSheet), where the code is pasted. It is not the confirm: its Add opens
  # add_confirm.
  - id: add_sheet
    primitive: CardShell
    present: adding
    was: [sheet_add_peer, dialog_add_peer]
    was_why: "dialog_add_peer is a second name the sheet's column and its title carry, kept for the QA walk-test that waits on it (AddPeerSheet)"
  - {id: code, primitive: Field, var: code, present: adding, on_change: [{set: {add_error: none}}], was: input_add_peer_code}
  - {id: add_error, primitive: FieldRow, present: "adding and add_error != none", was: text_add_peer_error}
  # What Scan QR came to: network.peers.add_peer_scan_qr_unavailable, in the sheet, which covers the page.
  - {id: scan_unavailable, primitive: FieldRow, present: "adding and scan_said"}
  # The add has no way back (§2.1), so it is sent only from this sheet's confirm (L6). Its three facts: the code's two
  # ends, what is kept and where, and that it cannot be taken back.
  - id: add_confirm
    primitive: ConfirmSheet
    while: adding
    shows: [code]
    confirm:
      - issue: add_peer
        on_ok:      [{set: {adding: false}}, {ask: peers}]
        on_refused: [{set: {add_error: refused}}]
        on_fail:    [{set: {add_error: failed}}, {ask: peers}]
    was: {fact_1: network_peers_add_confirm_fact_1, fact_2: network_peers_add_confirm_fact_2, fact_3: network_peers_add_confirm_fact_3, note: network_peers_add_confirm_note, confirm: btn_network_peers_add_confirm_confirm, cancel: btn_network_peers_add_confirm_cancel}
```

```yaml csd:acts
acts:
  # Not a press: LaunchedEffect(Unit) { viewModel.load() } asks when the screen is composed.
  - {id: entry, present: "peers = idle", effect: [{ask: peers}]}
  # The top bar's refresh glyph. Disabled while the read is out.
  - {id: refresh, present: "not adding", enabled: "peers != pending", reason: mobile.state_loading,
     slots: [reason], effect: [{ask: peers}], was: {root: btn_federation_peers_refresh, reason: btn_federation_peers_refresh__reason}}
  # A row's tap opens the peer (Screen.NetworkPeerDetail, CSD-104).
  - {id: open_peer, per: peer, present: "has_rows and not adding", effect: [{leave: true}], was: "btn_network_peers_open_peer.${peer.keyId}"}
  # The floating "Add peer" button.
  - {id: add, present: "not adding", effect: [{set: {adding: true}}], was: btn_add_peer}
  - id: add_submit
    present: adding
    enabled: "code != blank"
    # The field's own label, drawn above it: "Paste node code".
    reason: network.peers.add_peer_paste_label
    # Clears the error line (askAddPeer) and opens the confirm, which alone sends the code.
    effect: [{set: {add_error: none}}, {open: add_confirm}]
    slots: [reason]
    was: {root: btn_add_peer_submit, reason: btn_add_peer_submit__reason}
  - {id: add_cancel, present: adding, effect: [{set: {adding: false}}], was: btn_add_peer_cancel}
  # Scan QR reads no code today: a line in the sheet says scanning is not built.
  - {id: scan_qr, present: adding, effect: [{set: {scan_said: true}}], was: btn_scan_qr}
```

**The back arrow is a draft.** The fence below is not checked by the gate, which
reads only the `id:` it names.

```yaml csd5-draft
acts:
  # NetworkPeersScreen.kt: the arrow is ScreenTopBar's navigationIcon, on a window that is not compact. Inside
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
| `list_peers` / `empty_peers` / `federation_peers_error` | `state_network_peers_list` (its value is the state), with the bodies `state_network_peers_list__populated` / `__empty` / `__error`; `__loading` and `__refused` are drawn under their derived names |
| `network_peers_add_confirm_fact_1..3`, `btn_network_peers_add_confirm_confirm`, `btn_network_peers_add_confirm_cancel` | the slots of `sheet_network_peers_add_confirm`, the sheet's own name |
| `peer_row_{keyId}` | `row_network_peers_peer.<keyId>`; the tap's own tag is `btn_network_peers_open_peer.<keyId>` |
| `btn_federation_peers_refresh` | `btn_network_peers_refresh` |
| `btn_add_peer` | `btn_network_peers_add` |
| `sheet_add_peer`, `dialog_add_peer` | `card_network_peers_add_sheet` |
| `input_add_peer_code` | `input_network_peers_code` |
| `text_add_peer_error` | `txt_network_peers_add_error` |
| (derived already) | `txt_network_peers_scan_unavailable` |
| `btn_add_peer_submit`, `btn_add_peer_cancel`, `btn_scan_qr` | `btn_network_peers_add_submit`, `btn_network_peers_add_cancel`, `btn_network_peers_scan_qr` |

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than what §2 and
§2.1 say, checked by `packaging/check_csd_code_gaps.py`. There is none.

```yaml csd:code_gaps
[]
```

## 3. Contracts (who)

Read from source at CIRISServer v0.7.5 and CIRISAgent v3.0.13 (first written against CIRISServer 0.5.217 and CIRISAgent `main`).

| value | endpoint | owner | state |
|---|---|---|---|
| the peer list | `GET /v1/federation/peers[?canonical_only&trust]` → `{peers: [LocalPeerState…], total}` (`src/federation_peers.rs:752`, handler `list_peers` `:506`, behind the operator gate `:750-760`; the node ignores the two queries and the client filters) | CIRISServer | live — `listFederationPeers` (`CIRISApiClient.kt:1749`, node URL) into `LocalPeerState {key_id, pubkey_ed25519_base64, pubkey_ml_dsa_65_base64?, canonical, trust, first_seen, appearance?, alias_override?, notes?, last_seen?}` |
| add a peer from a node code | `POST /v1/system/peers/add-from-code {code}` → `{data: {peer, was_already_present}}`; 400 `INVALID_NODE_CODE {subtype}`, 409 `PUBKEY_CONFLICT`, 503 `BOOTSTRAP_SEEDER_UNAVAILABLE` (CIRISAgent `routes/system/peers.py:250`, SYSTEM_ADMIN) | CIRISAgent | live on the agent only — `addPeerFromNodeCode` raises `RouteNotOnThisHost` in `ClientMode.NODE`, so no request is made and the sheet says that only an AI assistant can add a peer from a code. **No node-side equivalent exists**: a bare node cannot add a peer by code from this card |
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
  - click: btn_network_peers_add_confirm_confirm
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

Flow written (`testing/flows/drafts/csd-033-network-peers.yaml`, floor `unreleased`: Add asks first since the next release, and the flow presses that sheet); it promotes to `testable` when the floor is a release and the flow runs on the matrix. **It stays in `drafts/`:** `Screen.NetworkPeers` is flow-only — `nav_map` derives no hop to it, so the runner waits for it after sign-in reaches Contacts, and the flow is `cannot-start` (red) on every leg. To move it: start on LayerGlobalCommons (which has a hop) and tap `tile_federation_peers`, as csd-047 does.

**Platforms.** All five. The add-by-code path needs an agent; the bare-node leg
asserts the sheet's line for a device without one instead.

**Tested below the flow.** `NetworkPeersPageTest` draws the page against a stub
device: the list out, answered, refused and failed, each filter and the switch,
the second visit, and the add asked about, sent once, and every answer to it.

**Not tested here.** The QR scanner (`btn_scan_qr`; the scanner primitive is
`feat/qr-encode-scan`'s). Everything behind a row (CSD-104).

**What the draft flow proves, against §2.1 (read from source; the flow has not
run).** Its `the_paste_field_takes_input` step asserts `text_add_peer_error`
visible after Add and its confirm, and that tag is drawn only while the sheet
holds an error
line. Its `back_returns_to_the_hub` step presses `btn_network_peers_back`,
which is never drawn inside the shell (§2.1, the draft fence): that step cannot
pass as written and wants the shell's back.

## 6. Delta — card vs API vs CC

* **Error is not empty — fixed.** A failed list read is the read-failure
  block, the first one and a later one alike, not a dismissable banner over "No
  peers yet" that, once dismissed, would make a dead node read as a node with no
  peers.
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
