# CSD-035 — Nodes (More › this device › Nodes)

**CSD**: CSD-035 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, wave 1
**Flow**: unwritten — the tags below are the contract the flow will drive

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can see every node they participate in, tell which one they own and
which one they are standing on, add another by its code, and switch between
them — and the screen says plainly when it cannot tell who owns a node.**

Serves **CC 3.2**: the `self` cohort *is* the set of nodes sharing one owner
("a person's own devices, distinct keys unified by the owner-binding graph"), so
this list is not a bookmarks folder — it is the visible form of the boundary that
decides who may read this person's self-scope content. CC 3.2 also fixes the
failure mode the screen must not hide: "a key with two or more distinct owners
has an undefined `self` boundary and MUST NOT be treated as owned by any of
them", and a consumer resolving `self` "MUST treat cardinality ≠ 1 as a refusal".
A row that renders an ambiguous owner as a blank is a refusal drawn as a success.

## 2. Surface (what)

```yaml csd:surface
surface: nodes
screen: ManageNodes
```

`nav_map` derives `destination_more -> nav_more_device ->
nav_epistemic_nodes`. The screen opens on the **graph** view and carries a
graph ⇄ list toggle (`ManageNodesScreen.kt:140-141`). The two views are twins
of one list: the graph draws each row as a vertex (`NodeGraphView.kt`, a tap
target per vertex, `node_graph_node_<key>`, with Set active and Remove in the
vertex's panel), and the list draws it as a row with its acts. §2.1 models
both; the fields below are what a row carries in either.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "ownership:{relation}:{target_kind}:{version}"
    bind: {relation: responsible_party, target_kind: node, version: v1}
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "Owned by you — derived from `owner` on GET /v1/setup/owned-nodes, NOT from an ownership:* row. The binding's attester, timestamp and the CC 3.2 cardinality are not carried, so the row cannot say WHEN or on WHOSE signature."
    tag: "proposed:row_node_owner"
    blocked_by: CIRISServer#667
  - ceg: "health:liveness:{version}"
    bind: {version: v1}
    use: display-only
    type: bool
    example: true
    renders: "a reachability dot on the row — the node answered GET /v1/system/health"
    tag: "proposed:row_node_liveness"
  - ceg: x_private:node_profile_name
    use: display-only
    type: string
    example: "Home"
    renders: "Home  (active)"
    tag: "row_node_{profileId}"
  - ceg: x_private:node_base_url
    use: display-only
    type: string
    example: "http://192.168.1.20:8080"
    renders: "http://192.168.1.20:8080"
    tag: "row_node_{profileId}"
  - ceg: x_private:pinned_key_id
    use: display-only
    type: string
    example: "ciris-node-4a19c2"
    renders: "Pinned / Not pinned — the identity pin taken when the node was added by NodeCode"
    tag: "row_node_{profileId}"
  - ceg: x_private:has_session
    use: display-only
    type: bool
    example: true
    renders: "Signed in / No session"
    tag: "row_node_{profileId}"
```

**The owner row is `unconfirmed` on purpose.** `GET /v1/setup/owned-nodes`
returns `{owner: Option<String>, nodes: [{key_id, is_self, announced?, label?,
roster_member, agents?}]}` (CIRISServer v0.7.5 `src/auth/bootstrap.rs:1665-1695`).
That answers "does this device think I own it", which is one bit per row; it
does not carry the owner-binding's attester or its `asserted_at`. And it cannot
say whether the substrate saw more than one binding: when the owner reading is
ambiguous the node treats itself as owned by nobody (`is_steward_bound`, fail
closed, `src/auth/ownership.rs:1293-1313`), so `owner: null` stands for both
"no owner" and "more than one". CC 3.2 makes the second a *refusal condition*,
so the field cannot become `display-only`-with-a-type until the route carries it.

```yaml csd:states
populated: {tag: nodes_list, renders: "the rows; the tag's value is 'list' after a read, 'list_unverified' when the owned-nodes read failed and the rows are the local fallback"}
empty:     {tag: nodes_empty, renders: "mobile.manage_nodes_empty — only after a read that returned nothing; the add-by-code and add-by-URL cards stay visible beneath it, because an empty node list has exactly two useful next moves"}
loading:   {tag: nodes_loading, renders: "a progress affordance and NO empty sentence, while the first read is in flight and no profile is held"}
error:     {tag: nodes_error, renders: "'Could not read' above the rows, plus text_nodes_unverified: 'This list could not be checked against the devices you own … That does not mean you own nothing else.' nodes_not_on_this_node when the node is too old to serve the projection. Distinct from empty: an unreachable local node and a node that owns nothing do not draw the same screen"}
```

**A failed read is not a one-row list.** The fallback lists the local node, and
one row reading "This device" is also exactly what a person who owns only this
node sees. So `NodeSwitcherViewModel.ownedNodesRead` records whether the
projection answered, `nodesListBody()` (pure, `NodesListBodyTest`) decides which of the four
bodies draws, and the list is tagged with which one it is.

### 2.1 The screen as a function of its inputs (CSD/5)

Two questions are asked of a node. The list is the answer of this device's own
node to `GET /v1/setup/owned-nodes`, asked at the device's loopback address
(`CIRISApiClient.getOwnedNodes`, `LOCAL_NODE_URL`) whichever node the app is
standing on. Adding a node by its code asks the node the code names for its own
code (`GET /v1/federation/node-code`) and adds it only if the two name the same
key. Everything else on the screen is this device's own: switching repoints the
app, Rename and Remove change the list held in memory for this session, and the
USB pair writes or reads a file in a folder the person picks. None of them puts
a row on any node, so every write below is `row: null` and none is confirmed.
What each answer can be is read from CIRISServer v0.7.5 and cited in
`csd:inputs`. Nothing in this section was observed on a node.

**The screen asks nothing by itself.** The list lives in `NodeSwitcherViewModel`,
which is the app's (`CIRISApp.kt:1244-1246`): it asks the read when it is made
(`init { reload() }`), again each time the app lands on its home screen signed in
until the Add a federation ID catch-up has been shown once (`CIRISApp.kt:1458-1463`),
after first-run setup (`:6222`), after a claim and after a federation ID is added
(`NodeSwitcherViewModel.kt:868`, `:656`). None of those is on this screen. So the
screen draws whatever that read last answered, and there is no Refresh here. The
model writes the first ask as `entry`, offered once while nothing has been asked,
as CSD-005's `load`.

```yaml csd:inputs
context: []
local:
  # The graph ⇄ list toggle (ManageNodesScreen.kt:108, `remember`, starts on the graph). The list view's own
  # values are `remember`ed inside NodesListView, so going to the graph and back starts them again; the graph's
  # selection and legend are NodeGraphView's, likewise.
  view:      {type: enum, values: [graph, list]}
  code_open: {type: bool, lives_while: "view = list"}
  url_open:  {type: bool, lives_while: "view = list"}
  code:      {type: text, lives_while: "view = list"}
  url:       {type: text, lives_while: "view = list"}
  editing:   {type: bool, lives_while: "view = list and row_drawn"}
  selected:  {type: bool, lives_while: "view = graph and row_drawn"}
  legend:    {type: bool, lives_while: "view = graph"}
  # The view model's, so they outlive the view and the screen: whether the row in view is the node the app stands
  # on; whether the person removed it from the list this session; the error line and the notice line.
  active:    {type: bool}
  removed:   {type: bool}
  banner:    {type: bool}
  notice:    {type: bool}
reads:
  # GET /v1/setup/owned-nodes, this device's own node (CIRISServer v0.7.5 src/auth/bootstrap.rs:1753-1771, routed at
  # :1867 behind auth::loopback::require_loopback, :1886-1888). Read from source.
  #   listed: 200 {owner, nodes: [{key_id, is_self, announced?, label?, roster_member, agents?}]} (:1665-1695). `owner`
  #     is the bound owner's key id, or null when is_steward_bound finds no single standing owner: unclaimed, or an
  #     owner reading that is ambiguous, which the node treats as owned by nobody (src/auth/ownership.rs:1293-1313).
  #     With no owner the list is empty (bootstrap.rs:1699-1744, `None => Vec::new()`). With one, it lists the nodes
  #     that owner holds, and a failure inside the node to read them is an empty list too (nodes_stewarded_by,
  #     ownership.rs:1504-1515, `unwrap_or_else(... Vec::new())`). Never a 5xx: the handler always answers 200.
  #   refused: 403 {error, reason_id: auth.loopback_only} when the caller is not on the node's loopback
  #     (src/auth/loopback.rs:44-57; the body is refusal.rs's {error, reason_id}). The client asks LOCAL_NODE_URL,
  #     127.0.0.1 unless the operator named another address (CIRISApiClient.setLocalNodeUrl), so this is reached only
  #     on an install whose operator pointed the app at a node on another machine.
  #   No other refusal is sent on this route: the layer and the handler are all of it.
  # Any other answer is `failed`: no answer, a timeout, a body that does not decode. So is a bare 404: every node
  # this client serves mounts the route (it is mounted unconditionally, compose.rs:1215; it came in CIRISServer
  # v0.5.5, older than node_min 0.5.168 in compat/matrix.json), so a 404 is not an answer from the node's own router,
  # and the route is never forwarded to the AI assistant. A non-2xx carrying a reason_id from whatever else answers
  # at that address would be `refused` under its id.
  owned:
    via: {verb: GET, path: /v1/setup/owned-nodes}
    of: []
    carries:
      answer: {type: enum, values: [listed, refused], keyed_on: reason_id}
      # `owner` is not null.
      owner: {type: bool, facet: data}
      # `nodes` is not empty.
      nodes: {type: bool, facet: data}
    where:
      - "owned.answer = listed or not (owned.owner or owned.nodes)"
      - "owned.owner or not owned.nodes"
  # Connect & pin (NodeSwitcherViewModel.connectByNodeCode, :700-769). This device decodes the code first
  # (NodeCodeCodec.decode); a code that does not decode (`undecodable`) or that carries no http(s) address while
  # none was typed (`no_address`) ends there and no node is asked: those two are this device's verdict on the code,
  # folded into this read because one press makes both. Otherwise it asks the node at that address for its own code,
  # GET /v1/federation/node-code (CIRISServer v0.7.5 src/federation_nodecode.rs:79-85, routed at :119): public, no
  # gate, always 200 {code, qr_payload, key_id, alias_hint, contact_code, ...} (:64-76, :87-111). `pinned` when the
  # served code names the same key (servedCodeMatches, :1178-1181), `mismatch` when it names another. Any non-2xx,
  # no answer or a body that does not decode is `failed` (CIRISApiClient.getNodeCode throws). Read from source.
  # Asked over the code. The address typed beside it is drawn only while the answer says the code carries none, so
  # it cannot change under a pinned answer; the card sends it only with the press it was drawn for (the code keeps
  # it and sends it again, §2.2 `override-url-outlives-field`).
  pin:
    via: {verb: GET, path: /v1/federation/node-code}
    of: [code]
    carries:
      answer: {type: enum, values: [pinned, mismatch, undecodable, no_address]}
writes:
  # Set active (switchTo, :327-375): repoints this app at the node (keepSessionWithCurrentNode, updateBaseUrl, the
  # profile's session token), then asks that node how it serves (deriveModeFor: conformance, setup status, health),
  # whose failure is swallowed and keeps the previous mode. Those reads run after the row is already active and
  # decide the app's mode (switchedMode, read by CIRISApp), not anything this screen draws, so they are left out of
  # this card's reads rather than modelled. No node is written to and nothing is signed; switching back is the way
  # back.
  switch:      {via: local, sends: [], row: null, confirm: false}
  # The node list written to `ciris-nodes.json` in a folder the person picked (saveNodeListToUsb, :528-543), and
  # read back from one (restoreNodeListFromUsb, :546-564), which adds its nodes to this session's list.
  save_usb:    {via: local, sends: [], row: null, confirm: false}
  restore_usb: {via: local, sends: [], row: null, confirm: false}
defs:
  listed: "owned = ok and owned.answer = listed"
  unverified: "owned = failed or (owned = ok and owned.answer = refused)"
  # The rows: the nodes the read listed, this device's own row and any node added this session; after a read that
  # did not answer, the fallback (this device and this session's nodes), drawn as unverified.
  row_drawn: "not removed and (unverified or (listed and owned.nodes))"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ManageNodesScreen.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/graph/NodeGraphView.kt
instances:
  # The read's state, whichever view is open (§2 csd:states). `refused` is the node's no, with its reason id.
  - id: owned
    primitive: StateBlock
    of: owned
    states:
      idle:      "owned = idle"
      loading:   "owned = pending"
      error:     "owned = failed"
      refused:   "owned = ok and owned.answer = refused"
      empty:     "listed and not owned.nodes"
      populated: "listed and owned.nodes"
    was: {loading: nodes_loading, error: [nodes_error, nodes_not_on_this_node], refused: nodes_error, empty: nodes_empty, populated: nodes_list}
    was_why: 'a read that failed is one state whatever failed: no answer or a body that does not decode (nodes_error) and a bare 404 (nodes_not_on_this_node), which no node this client serves sends, since every one mounts the route. The code draws a block of its own for the 404 and says the device is too old (section 2.2)'
  # Under a read that did not answer, the rows are the fallback, and this says so.
  - {id: unverified, primitive: FieldRow, present: unverified, was: text_nodes_unverified}
  # The graph: one vertex per row, around the person (NodeGraphView). The list is its twin.
  - {id: mesh, primitive: GraphView, present: "view = graph"}
  - {id: legend_panel, primitive: CardShell, present: "view = graph and legend"}
  - {id: vertex_panel, primitive: CardShell, present: "view = graph and selected"}
  # The list: one row per node, with its name, address, key, whether it is pinned and whether this device holds a
  # session on it; the active row says so.
  - {id: node, primitive: ItemRow, per: node, present: "view = list and row_drawn", was: "row_node_${profile.id}"}
  - {id: edit_name, primitive: Field, untracked: true, per: node, present: "view = list and row_drawn and editing", was: field_edit_node_name}
  # The two lines the view model keeps: what went wrong last, and what went right.
  - {id: banner, primitive: CardShell, present: "view = list and banner"}
  - {id: notice, primitive: CardShell, present: "view = list and notice"}
  # Add by node code.
  - {id: code, primitive: Field, var: code, present: "view = list and code_open", on_change: [{drop: [pin]}], was: field_add_node_code}
  - {id: code_url, primitive: Field, untracked: true, present: "view = list and code_open and pin = ok and pin.answer = no_address", was: field_add_node_code_url}
  - id: pin
    primitive: StateBlock
    of: pin
    present: "view = list and code_open"
    states:
      idle:      "pin = idle"
      loading:   "pin = pending"
      error:     "pin = failed"
      refused:   "pin = ok and pin.answer != pinned"
      populated: "pin = ok and pin.answer = pinned"
  # Add by URL.
  - {id: url_name, primitive: Field, untracked: true, present: "view = list and url_open", was: field_add_node_name}
  - {id: url, primitive: Field, var: url, present: "view = list and url_open", was: field_add_node_url}
```

```yaml csd:acts
acts:
  # Not a press: the view model asks when it is made (`init { reload() }`). The model offers it once, while nothing
  # has been asked (§2.1).
  - {id: entry, present: "owned = idle", effect: [{ask: owned}]}
  # Going to the graph starts the list's values again (`remember` in NodesListView), the code with them, so the pin's
  # answer goes too. The view model keeps it (bootstrap), but nothing of it is drawn until the code panel is opened
  # again, and opening it lets it go (clearBootstrap): the screen cannot tell the two apart.
  - {id: view_graph, effect: [{set: {view: graph}}, {drop: [pin]}]}
  - {id: view_list, effect: [{set: {view: list}}]}
  # ── The graph ──
  - {id: legend, present: "view = graph", effect: [{toggle: legend}], was: btn_graph_legend_toggle}
  - {id: vertex, per: node, present: "view = graph and row_drawn", effect: [{set: {selected: true}}], was: "node_graph_node_$tagKey"}
  - {id: vertex_close, present: "view = graph and selected", effect: [{set: {selected: false}}]}
  - id: graph_switch
    per: node
    present: "view = graph and selected and not active"
    effect:
      - {set: {banner: false}}
      - {issue: switch, on_ok: [{set: {active: true}}], on_fail: [{set: {banner: true}}]}
    was: "btn_graph_node_switch_${p.id}"
  - {id: graph_remove, per: node, present: "view = graph and selected", effect: [{set: {removed: true, selected: false}}], was: "btn_graph_node_remove_${p.id}"}
  # ── The list ──
  - {id: rename, per: node, present: "view = list and row_drawn and not editing", effect: [{set: {editing: true}}], was: "btn_node_edit_${profile.id}"}
  - {id: rename_save, per: node, present: "view = list and row_drawn and editing", effect: [{set: {editing: false}}], was: "btn_node_save_${profile.id}"}
  - {id: rename_cancel, per: node, present: "view = list and row_drawn and editing", effect: [{set: {editing: false}}]}
  - id: switch
    per: node
    present: "view = list and row_drawn and not editing and not active"
    effect:
      - {set: {banner: false}}
      - {issue: switch, on_ok: [{set: {active: true}}], on_fail: [{set: {banner: true}}]}
    was: "btn_node_switch_${profile.id}"
  - {id: remove, per: node, present: "view = list and row_drawn and not editing", effect: [{set: {removed: true}}], was: "btn_node_remove_${profile.id}"}
  - {id: banner_close, present: "view = list and banner", effect: [{set: {banner: false}}]}
  - {id: notice_close, present: "view = list and notice", effect: [{set: {notice: false}}]}
  # The two add buttons open one panel each and close the other; opening or closing the code panel lets the last
  # pin answer go (clearBootstrap).
  - {id: add_by_code, present: "view = list", effect: [{toggle: code_open}, {set: {url_open: false}}, {drop: [pin]}], was: btn_add_node_by_code}
  - {id: add_by_url, present: "view = list", effect: [{toggle: url_open}, {set: {code_open: false}}], was: btn_add_node_by_url}
  # While a pin is out, the pin block's loading stands where Connect & pin was (the code keeps the button, disabled,
  # with a spinner for its label, §2.2 `disabled-without-reason`), so the one reason the act carries is the blank
  # code's, and it is true whenever it is drawn.
  - {id: connect, present: "view = list and code_open and pin != pending", enabled: "code != blank", reason: mobile.common_required, effect: [{ask: pin}], was: btn_add_node_code_connect}
  # Adds the node to this session's list (saveProfile): no node is asked.
  - {id: url_save, present: "view = list and url_open", enabled: "url != blank", reason: mobile.common_required, effect: [{set: {url: blank, url_open: false}}], was: btn_add_node_url_save}
  # Each leaves for another card's screen: Verify (CSD-087), Claim (CSD-085), Add a federation ID (CSD-086), which
  # is offered only when the node answered that it has no owner key (`ownerHasFedId == false`).
  - {id: verify, present: "view = list", effect: [{leave: true}], was: btn_manage_nodes_verify}
  - {id: claim, present: "view = list", effect: [{leave: true}], was: btn_manage_nodes_claim}
  - {id: add_fed_id, present: "view = list and listed and not owned.owner", effect: [{leave: true}], was: btn_add_federation_id}
  # The USB pair: each opens the platform's folder picker, and a picked folder starts the write, which clears both
  # lines first. The model starts at the picked folder; a dismissed picker changes nothing and is not modelled.
  - id: save_usb
    present: "view = list"
    effect:
      - {set: {banner: false, notice: false}}
      - {issue: save_usb, on_ok: [{set: {notice: true}}], on_fail: [{set: {banner: true}}]}
  - id: restore_usb
    present: "view = list"
    effect:
      - {set: {banner: false, notice: false}}
      - {issue: restore_usb, on_ok: [{set: {notice: true}}], on_fail: [{set: {banner: true}}]}
```

**Reading the blocks.**

*One read, two views.* The read's block and the line that says the rows are
unverified are drawn whichever view is open, because the graph is where the
screen opens: a graph of one vertex after a read that did not answer would be
the one-row list §2 rules out, drawn as a picture. The code draws both only in
the list view (§2.2, `read-state-list-view-only`). The rows, and the vertices
that are their twins, are drawn once the read answered with nodes, or as the
fallback after it did not. An answer that lists no node is `empty`: the node
holds no single owner, or the one it holds owns nothing it could read. The
code draws this device's row there instead (§2.2, `unowned-drawn-as-list`).

*The refusal.* A node refuses the read only to a caller off its loopback, with
`auth.loopback_only` ("This can only be done on the device itself, not over the
network."), which the bundle holds. The rows are then the fallback, as after a
failure, and said to be unverified. The code draws the refusal as a failed read
(§2.2, `refused-drawn-as-failed`).

*Adding by code.* The pin's block is drawn in the code panel. `refused` there is
this device declining to add the node, for one of three reasons drawn as a
sentence each: the code does not decode, it carries no address (and the address
field appears), or the node at that address serves another key. Editing the code
lets the answer go (L11); the code keeps the "Identity-pinned" line beside a code
it no longer names (§2.2, `pin-outlives-code-edit`). Connect & pin is disabled
while the code is blank and says why (`mobile.common_required`); while a pin is
out it is not offered, and the pin block's loading stands in its place, so the
reason is never drawn under a code that is filled in. The code draws no reason,
and keeps the button through the pin, disabled, with a spinner for its label
(§2.2, `disabled-without-reason`). The address typed beside a code that carries
none is sent with the press it was typed for; the code keeps it after the field
is gone and sends it ahead of the next code's own address (§2.2,
`override-url-outlives-field`).

*What is this device's own.* Set active, Rename, Remove, Add by URL and the USB
pair change only this app: no node is written to and no row is signed (L6 has
nothing to confirm). Rename and Remove last for this session: a node the read
listed comes back, under its own name, on the next read (`removeProfile`,
`renameProfile`, `NodeSwitcherViewModel.kt:268-305`). Whether "Remove" may stay
the word for that is §6's open question. Letting go of a node for real is
release (`POST /v1/self/nodes/{node_key_id}/release`), which is My devices'
(CSD-133).

*What the model leaves out.* One row is modelled (CSD5 §6, item 3), and it is a
row of the read. A node added this session (by URL, by code once pinned, or
from USB) is a row of its own, drawn whatever the read answered, so Save,
a pinned answer and a restore add a row the model does not draw. That Set
active is disabled on every other row while one switch runs (`isSwitching`) is
not modelled; the row being switched becomes active at once and loses the
button. The graph's centre vertex (the person) and its AI assistant vertices,
and its edges, are drawn from other reads (§2.2, `graph-reads-owner-again`,
`graph-edges-from-other-reads`). The centre vertex and the AI assistant
vertices carry the same tag family as a row's vertex (`node_graph_node_<key>`)
and open the same panel, with no Set active or Remove; the centre vertex is
drawn even before the read answers. Only a row's vertex is modelled. The banner
and notice are also set by the Add a federation ID flow (CSD-086), which shares
this view model.

**The back arrow is a draft.** The fence below is not checked by the gate,
which reads only the `id:` it names.

```yaml csd5-draft
acts:
  # ManageNodesScreen.kt:114-126: the arrow is ScreenTopBar's navigationIcon, on a window that is not compact. Inside
  # the shell ScreenTopBar draws no navigationIcon (ui/shell/ScreenTopBar.kt:84-106), and this screen is drawn only
  # inside the shell (CIRISApp.kt:6389-6419; only Startup, Login, MeshUpgraded, Setup and ServerConnection are drawn
  # without it, `showSidebar`, :2601-2605), so the arrow is never drawn. The shell's own back leaves.
  - {id: back, effect: [{leave: true}]}
```

*Why it is a draft.* `btn_manage_nodes_back` is in the Kotlin, so the model must
account for it, and it is drawn in no state a person can reach: as a gated act
it would be an act that is never present. *Whose the mismatch is.* The
client's: the arrow is code that cannot run. *What moves it.* Nothing moves it
into the gated blocks. Deleting the arrow from `ManageNodesScreen.kt` deletes
this fence with it.

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than what §2 and
§2.1 say, with a pattern that holds while it is so. `check_csd_code_gaps.py`
fails when an entry's pattern stops holding, so closing a gap means deleting its
entry in the same commit.

```yaml csd:code_gaps
- id: states-not-said
  card: 'the read''s block says its state on one root tag, state_nodes_owned, whose value is the state; the pin''s on state_nodes_pin'
  code: 'the list draws one tag per state (nodes_loading, nodes_empty, nodes_error, nodes_not_on_this_node, and nodes_list with the value list or list_unverified); the pin''s state is drawn untagged: a spinner inside Connect & pin, and bootstrap.error and the "Identity-pinned" line as plain text'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ManageNodesScreen.kt
  open_until: '(?s)\A(?=.*state_nodes_owned)(?=.*state_nodes_pin)'
- id: read-state-list-view-only
  card: 'the read''s state and the unverified line are drawn whichever view is open (section 2.1)'
  code: 'both are drawn only in NodesListView; the graph, where the screen opens, draws the fallback after a failed read as the mesh with nothing to say it was not checked'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ManageNodesScreen.kt
  open_while: 'if \(view == "graph"\) \{\s*val profiles by viewModel\.profiles\.collectAsState\(\)'
- id: graph-loading-drawn-as-empty
  card: 'while the first read is out the screen draws loading and no empty sentence (section 2, csd:states)'
  code: 'NodeGraphView draws "No nodes yet — add one to see your mesh." (English in every language) whenever it holds no row, which is so while the first read is in flight'
  issue: 'CIRISClient#712'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/graph/NodeGraphView.kt
  open_while: 'No nodes yet — add one to see your mesh\.'
- id: unowned-drawn-as-list
  card: 'an answer that lists no node (owner null, or no node read) is the empty state, mobile.manage_nodes_empty, with the add panels beneath it'
  code: 'reload always puts this device''s row first, so that answer is drawn as a one-row list, nodes_list = list; nodesListBody is EMPTY only after the person removed every row'
  issue: 'CIRISClient#712'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/NodeSwitcherViewModel.kt
  open_while: 'if \(fromGraph\.any \{ it\.isLocal \}\) fromGraph else listOf\(localNodeProfile\(null\)\) \+ fromGraph'
- id: refused-drawn-as-failed
  card: 'the node''s refusal (403, reason_id auth.loopback_only) is the refused state, drawn with that sentence, and the rows are the fallback, said to be unverified'
  code: 'reload stores every thrown read as Failed (switcherReadFailed), so the refusal is drawn as "Couldn''t read this" with the node''s English message under it'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/NodeSwitcherViewModel.kt
  open_while: '_ownedNodesRead\.value = switcherReadFailed\(e\)'
- id: bare-404-says-too-old
  card: 'a bare 404 is a read that failed (error): every node this client serves mounts the route'
  code: 'ReadFailure.of reads it as NotOnThisNode, drawn as nodes_not_on_this_node, "This device cannot list the devices you own. It is too old to answer that question."'
  issue: 'CIRISClient#712'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ManageNodesScreen.kt
  open_while: 'notOnThisNode = localizedString\("mobile\.manage_nodes_owned_not_on_this_node"\)'
- id: failure-says-refresh
  card: 'the error state draws what could not be read and the unverified line, and asks nothing the screen cannot do'
  code: 'ReadFailureBlock draws mobile.state_read_failed_body, "Nothing here is a reading until this works. Try refreshing.", and this screen has no Refresh: the read is asked again only when the app lands on its home screen'
  issue: 'CIRISClient#712'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ManageNodesScreen.kt
  open_while: 'tagPrefix = "nodes",'
- id: error-tag-shared
  card: 'the error line is its own instance (card_nodes_banner); the read that failed is state_nodes_owned = error (CSD/5 L1)'
  code: 'the error line and the read''s failure block are both tagged nodes_error, so a flow cannot tell a failed switch or USB write from a failed read'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ManageNodesScreen.kt
  open_while: 'testable\("nodes_error", msg\)'
- id: lines-built-in-code
  card: 'the error and notice lines are in the person''s language, from the bundle'
  code: 'switchTo, the USB pair and importNodeListJson write English sentences with the exception''s message in them ("Could not switch to …", "Couldn''t write ciris-nodes.json …", "Saved 3 node(s) …"), and one of them tells the person a node is "reachable over the mesh — switching to it is coming soon"'
  issue: 'CIRISClient#712'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/NodeSwitcherViewModel.kt
  open_while: '"Could not switch to \$\{profile\.name\}: \$\{e\.message\}"'
- id: pin-words-in-code
  card: 'the pin''s three refusals and its failure are each drawn in the person''s language'
  code: 'connectByNodeCode writes them in English with the exception''s message ("That is not a valid node code: …", "Identity mismatch — the node at … is NOT the one this code is for", "Could not reach or verify the node at …")'
  issue: 'CIRISClient#712'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/NodeSwitcherViewModel.kt
  open_while: 'Identity mismatch — the node at \$baseUrl is NOT the one this code is for'
- id: pin-outlives-code-edit
  card: 'editing the code lets the pin''s answer go (CSD/5 L11)'
  code: 'the field only sets codeInput; the bootstrap state is kept, so "Identity-pinned: <name>" stays beside a code that no longer names that node, until the code panel is closed or opened'
  issue: 'CIRISClient#712'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ManageNodesScreen.kt
  open_while: 'onValueChange = \{ codeInput = it \}'
- id: override-url-outlives-field
  card: 'the address typed beside a code that carries none is sent with the press it was typed for, and only while it is drawn (CSD/5 L12)'
  code: 'codeUrlOverride is remembered after the field is hidden (the field is drawn only in BootstrapPhase.NEED_URL) and is sent with every later Connect & pin, and baseUrlFor puts it ahead of the address the new code carries; so a second code is checked against the first node''s address and refused as a mismatch (or not reached), with nothing on screen saying which address was asked. It goes only when the list view is left'
  issue: 'CIRISClient#712'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ManageNodesScreen.kt
  open_while: 'overrideUrl = codeUrlOverride\.trim\(\)\.takeIf \{ it\.isNotBlank\(\) \}'
- id: disabled-without-reason
  card: 'Connect & pin and Save, disabled, say why (mobile.common_required, "Required", while the code or the address is blank). While a pin is out Connect & pin is not offered and the pin block''s loading stands in its place, so "Required" is never drawn under a code that is filled in'
  code: 'both are greyed with no words; while a pin is out Connect & pin stays drawn (btn_add_node_code_connect), disabled, with a spinner for its label'
  issue: 'CIRISClient#712'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ManageNodesScreen.kt
  open_until: 'mobile\.common_required'
- id: untagged-controls
  card: 'Rename''s Cancel, and the Close of the error and notice lines, are btn_nodes_rename_cancel.<id>, btn_nodes_banner_close and btn_nodes_notice_close'
  code: 'the three are drawn with no tag, so a flow cannot press them'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ManageNodesScreen.kt
  open_until: '(?s)\A(?=.*btn_nodes_rename_cancel)(?=.*btn_nodes_banner_close)(?=.*btn_nodes_notice_close)'
- id: vertex-close-untagged
  card: 'the vertex panel''s Close is btn_nodes_vertex_close'
  code: 'the IconButton is drawn with no tag'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/graph/NodeGraphView.kt
  open_until: 'btn_nodes_vertex_close'
- id: graph-reads-owner-again
  card: 'the screen asks the owned-nodes question once, and the graph draws the person from that answer'
  code: 'NodeGraphView asks GET /v1/setup/owned-nodes again each time the graph is composed, for the centre vertex''s label, and a failure is drawn as the generic "You (Fed ID)"'
  issue: 'CIRISClient#712'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/graph/NodeGraphView.kt
  open_while: 'c\.getOwnedNodes\(\)\.owner'
- id: graph-edges-from-other-reads
  card: 'the graph draws the rows of the owned-nodes read; an edge drawn from another read is drawn only beside that read''s answer'
  code: 'the graph draws delegation and consent:replication edges from DelegationsViewModel and ConsentObjectsViewModel as they hold them, with no state of those reads: an unasked or failed read draws no edge, the same as an answer with none'
  issue: 'CIRISClient#712'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ManageNodesScreen.kt
  open_while: 'delegationsViewModel\.delegations\.collectAsState\(\)\.value'
- id: graph-words-in-code
  card: 'every word the graph draws is in the person''s language, from the bundle, and names the AI assistant as "AI assistant"'
  code: 'the legend ("Legend", "Node mesh", "you · Fed ID", "node", "agent", "Relationships"), the panel ("active", "Connections", "Set active", "Remove", the Close button''s "Close"), each edge''s category and state names and the empty line are English in code; the legend calls the AI assistant "agent", and the panel''s badge draws the vertex kind''s enum name (FED_ID, NODE, AGENT)'
  issue: 'CIRISClient#712'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/graph/NodeGraphView.kt
  open_while: 'LegendIconRow\(NodeVertexKind\.AGENT\.glyph\(\), AgentColor, "agent"\)'
- id: tabs-words-in-code
  card: 'the toggle''s two labels are in the person''s language, from the bundle'
  code: 'ViewTab is given "Graph" and "List" in English'
  issue: 'CIRISClient#712'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ManageNodesScreen.kt
  open_while: 'ViewTab\("Graph", view == "graph"'
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| the node list + `owner` | `GET /v1/setup/owned-nodes` | CIRISServer | live — v0.7.5 `src/auth/bootstrap.rs:1753-1771`, **loopback-only** (`:1886-1888`, 403 `auth.loopback_only`); `getOwnedNodes` from `NodeSwitcherViewModel.reload`, and again from `NodeGraphView` for the centre vertex's label (§2.2) |
| how the switched-to node serves (Set active) | `GET /v1/system/health` | CIRISServer | live — v0.7.5 `src/health.rs:614`; `getNodeHealth` from `NodeSwitcherViewModel.deriveModeFor`, after a switch only. Drawn nowhere on this screen; a failure keeps the previous mode |
| whether the switched-to node's AI assistant is set up | `GET /v1/setup/status` | CIRISAgent (front door) / CIRISServer | live — `getSetupStatus` from `NodeSwitcherViewModel.deriveModeFor`, after a switch, on a node that does not forward the AI assistant's routes. Adding a node by URL asks nothing (`saveProfile`) |
| whether the node forwards the assistant's routes, which decides where "unconfigured" is read (CIRISClient#605) | `GET /v1/federation/conformance` | CIRISServer | live, every 0.6 and later node; `node:forwards-agent-routes` in `features` from 0.7.4. `getNodeCapabilities` from `NodeSwitcherViewModel.deriveModeFor` |
| add by code | `GET /v1/federation/node-code` (v0.7.5 `src/federation_nodecode.rs:79-85`, routed at `:119`) → the identity pin | CIRISServer | live, public — `getNodeCode` from `NodeSwitcherViewModel.connectByNodeCode`, asked of the node the code names |
| claim this node | `POST /v1/setup/claim-remote` | CIRISServer | live — **CSD-085's card** (`Screen.ClaimNode`), reached from here by `btn_manage_nodes_claim`; not called from this screen |
| mint the owner's fed-ID | `POST /v1/self/identity` | CIRISServer | live — v0.7.5 `src/identity.rs:1679`, loopback-only; **CSD-086's card** (`Screen.AddFederationId`), reached from here by `btn_add_federation_id`; not called from this screen |
| release a node | `POST /v1/self/nodes/{node_key_id}/release` | CIRISServer | live — v0.7.5 `src/self_devices.rs:1542`; `releaseNode` from `IdentityManagementViewModel`, on **My devices (CSD-133)**; not called from this screen, whose Remove only hides a row for the session (§2.1, §6) |
| the owner-binding's attester / timestamp / cardinality | — | CIRISServer | **missing** — blocks `building` for `row_node_owner` |

## 4. Flow (how)

Sign in on a node; open More › this device › Nodes; switch to the list view.

```yaml
expect:
  state: populated
  count: {of: "row_node_*", min: 1}
  visible: [nodes_list, btn_add_node_by_code, btn_add_node_by_url]
  text: {nodes_list: "list"}
```

Add a node by URL: click `btn_add_node_by_url`, fill `field_add_node_name` and
`field_add_node_url`, click `btn_add_node_url_save`.

```yaml
expect:
  count: {of: "row_node_*", min: 2}
```

On a client whose local node is down:

```yaml
expect:
  state: error
  visible: [nodes_error, text_nodes_unverified]
  absent: [nodes_empty]
```

## 5. QA plan

**Platforms.** All five. The list view is plain Compose; the graph view is the
one that needs a desktop shot.

**Not tested here.** USB save/restore (`btn_nodes_save_usb` /
`btn_nodes_restore_usb` need a removable volume and the platform's folder
picker); the claim ceremony itself, which leaves for `ClaimNodeScreen` and is
CSD-085's; and releasing a node, which is My devices' (CSD-133). The graph view
can be driven now (`node_graph_node_<key>` per vertex, the panel's
`btn_graph_node_switch_<id>` and `btn_graph_node_remove_<id>`, §2.1); no flow
does yet.

**Observed and read from source.** Nothing in §2.1 was observed on a node. Every
`where:` and every answer in `csd:inputs` is read from CIRISServer v0.7.5
source; the 403 `auth.loopback_only` is reachable only on an install whose
operator named a node address off this device's loopback, and no run has drawn
it.

**Three buttons on this screen leave it, and their destinations belong to other
CSDs.** `btn_manage_nodes_verify` is one of the entries to `Screen.VerifyAgent`
(`CIRISApp.kt:4634`, back target `:4604`); AI assistants you own (CSD-132, "Check its
build") is the other — **CSD-087** owns that screen.
`btn_manage_nodes_claim` opens `Screen.ClaimNode` — **CSD-085**.
`btn_add_federation_id` is one of the entries to `Screen.AddFederationId`, the
other being the post-login catch-up (`CIRISApp.kt:1458-1472`) — **CSD-086** owns
it. This CSD asserts that the buttons are present and drivable, and stops at the
boundary; a flow that walked into either would be asserting another document's
contract.

**The Nodes row stays lit through both leaves.** `screenToSurface` maps
`Screen.ClaimNode` and `Screen.VerifyAgent` to `NavSurface.Nodes`
(`CIRISApp.kt:7620`), the parent-surface convention this codebase states at
`:7575`; `AddFederationId` stays `null` (`:7623`): it has no single parent. The
disposition is **CSD-042 §6**.

## 6. Delta — card vs API vs CC

* **CC → card.** CC 3.2's single-owner invariant is the reason this list
  exists. A node the person does **not** own is indistinguishable on the row
  from one they do, except through `is_self`; and CC 3.2's "cardinality ≠ 1 is a
  refusal" has no rendering. It cannot have one yet: the node reads an
  ambiguous owner as no owner (`is_steward_bound`, fail closed,
  `src/auth/ownership.rs:1293-1313`), so `owner: null` is both, and the screen
  draws it as §2.1's `empty`.
* **API → card.** Release (`POST /v1/self/nodes/{node_key_id}/release`) is now
  called, from My devices (CSD-133, `IdentityManagementViewModel`), with its
  `force_self` confirmation. This screen's Remove does not release: it hides the
  row for the session, and a node the read listed comes back on the next read.
* **Card → API.** **Ask (CIRISServer):** widen `OwnedNodesResponse.nodes[]` to
  carry the owner-binding envelope — `owner_key_id`, `asserted_at`, and a count
  of live bindings — and answer an ambiguous owner as its own value, not as
  `null`, so `ownership:responsible_party:node:v1` can leave `unconfirmed` and
  the CC 3.2 refusal can be drawn.
* **Placement.** Correct. Nodes is infrastructure the person operates, not a
  circle's business; More › this device (CSD-149 §2.7) is where CC 3.4.7.3's
  substrate/actor split puts it.

**Open questions** (CIRISClient's to decide; the design call is the client
lead's, CSD-149):

1. *Remove.* On a node the read listed, "Remove" hides the row until the next
   read and releases nothing, so the list stops being the visible form of the
   `self` boundary for the rest of the session. Whether Remove is offered only
   on a node added this session (by URL, by code, from USB), with release on My
   devices as the way to let an owned node go, is open. The model draws Remove
   on every row, as built.
2. *Set active on a node with no address.* An owned node the read lists by key
   alone has no address this device can reach (mesh addressing by key is not
   built, `switchTo`'s TODO). Set active is offered on it and answers with an
   English line that switching "is coming soon" (§2.2, `lines-built-in-code`).
   Whether the row draws Set active at all until the mesh can reach it is open.
3. *Retry.* The screen has no Refresh; the list is read again only when the app
   lands on its home screen. Whether a failed read is asked again from here is
   open (§2.2, `failure-says-refresh`).
