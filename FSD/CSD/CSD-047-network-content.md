# CSD-047 — Fetch content from a peer by its digest (the Content tile)

**CSD**: CSD-047 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the route map
**Covers**: `Screen.NetworkContent` (`ui/screens/federation/NetworkContentScreen.kt` + `viewmodels/federation/NetworkContentViewModel.kt`)
**Reads with**: CSD-051 (the hub), CSD-033 (the peer list it picks from), CSD-007 (Files, where a directory of what can be fetched would live; CIRISServer#651)
**Flow**: `testing/flows/csd-047-network-content.yaml` (floor `>=0.5.225`)

```yaml csd:stage
stage: testable
owner: CIRISClient
```

## 1. Mission (why)

**The owner can ask one named peer for one piece of content by its SHA-256, and
gets back exactly those bytes or a named miss. The card never guesses which
peer, and never shows bytes the digest did not name.**

Serves **Integrity**: where the fetch is served (the 0.5.x line only, §2.1),
the node enforces `sha256(payload) == content_id` before the bytes reach the
card (Edge's dispatch-side gate), so what the card shows is what was asked for
or nothing.

## 2. Surface (what)

```yaml csd:surface
surface: null
screen: NetworkContent
flow_only: true
entry: More › This device › Global Commons (the transport hub, CSD-051; CSD-149 §2.7) → the Content tile (`NetworkTile.CONTENT`, `tile_federation_content`). The old grid of circles and tabs is deleted (`ui/shell/DestinationsShell.kt`, CIRISClient#547 phase 2)
```

Two steps: pick a peer (a searchable list of this node's peers), then a digest
and a timeout.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:peer_key_id
    use: emit
    type: string
    example: "ciris-node-9f21ab"
    renders: "one pick row per peer, filtered by input_peer_search (drivable)"
    tag: "peer_pick_row_{keyId}"
  - ceg: x_private:content_digest
    use: read
    type: string
    example: "0f1e2d3c…"
    renders: "the digest field (drivable), validated as 64 hex before the fetch is enabled"
    tag: input_content_id
  - ceg: x_private:content_payload
    use: display-only
    type: string
    example: "hello"
    renders: "the result card: content id, size, fetched-at, and a text preview when the bytes decode"
    tag: card_content_result
```

The digest is bound as `read` because the fetch is a read of a peer's holding by
digest. It was bound to `holds_bytes:sha256:*`, which CC v1.0-rc22 retired: the
holder directory is now the `custody:ack:v1` claim at the content's scope (CC
3.1.3.3), and a consumer still verifies the full SHA of what it receives (CC
5.3.2.11). The digest itself is no family, so it is `x_private:`. There is no
"browse" step: the person must already know the digest.

```yaml csd:states
populated: {tag: card_content_result, renders: "the result card. Only a 0.5.x node can send it: no node on 0.6 or later serves the fetch (section 2.1)"}
empty:     {tag: empty_content_peers, renders: "'No peers' on the pick step: a read that returned zero peers. The code's branch is also the one drawn before the first read is out (section 2.2)"}
loading:   {renders: "CircularProgressIndicator on the pick step while no peer is held; the fetch button shows its own spinner while a fetch is in flight"}
error:     {tag: federation_content_peers_error, renders: "the read-failure block in place of the peer list. Every answer to a fetch but a 200 is text_content_fetch_error under the form, worded from the exception text, so the bare 404 every node on 0.6 or later answers reads 'Content not found at this peer' (section 2.2)"}
```

### 2.1 The screen as a function of its inputs (CSD/5)

Two steps on one screen, two reads, and nothing written. The pick step asks
`GET /v1/federation/peers` when the screen is composed and when the person
presses refresh, and draws one row per peer. Picking a row opens the fetch step:
the picked peer, the digest field, the timeout slider and Fetch, which asks
`POST /v1/federation/content/{content_id}` for those bytes from that peer. The
fetch is a POST, and still a read: the node fetches and answers, and puts down
no row (0.5.255 `src/federation_surface.rs:598-690`), so it is `content` under
`reads:` and nothing is confirmed. The screen reads no `circle`, `window` or
`mode`: both routes are the node's on every install.

**What the fetch really gets today.** Every node on 0.6 or later answers the
fetch with a bare 404: a 404 with no reason id. CIRISServer v0.7.5 does not
mount the route (it is not in `python/ciris_server/routes.tsv`, and
`capabilities()` drops `fetch_content` because `NODE_ROUTES` lacks it,
`src/federation_surface.rs:36-52`). A node with no AI assistant has no fallback
and answers 404 with no body. A node with one passes the request to its AI
assistant (the brain fallback, `src/compose.rs:1612-1626`, through
`src/proxy.rs:126-163`, which puts `x-ciris-forwarded-by: node` on it at :150).
CIRISAgent v3.0.13 serves no `/v1/federation` route; its catch-all, mounted
last under `/v1` (`app.py:403`), forwards the request to the node at
`127.0.0.1:4243` with that header still on it (`/v1/federation` is a known node
prefix, `routes/node_proxy.py:102-103`; `_forwardable_headers` does not drop
the header, `:78`, `:158-174`; the forward, `:218-260`). The node finds no
route again, and its fallback sees the header and answers 404, plain text "no
such route on this node or its brain" (`src/proxy.rs:126-129`), which the AI
assistant passes back verbatim (`node_proxy.py:281-287`) and the node passes to
the client. So on every current node `content.answer` is `not_served`, and the
result card can only be drawn from a 0.5.x node, where the route is the node's
own (0.5.255 `src/federation_surface.rs:933-936`). The client still serves
0.5.x: `compat/matrix.json` (client 0.6.18) keeps the floor at 0.5.168, but
with an AI assistant it refuses a node that does not name
`node:forwards-agent-routes` (0.7.4 and later), and the 0.5 mesh was retired on
2026-12-05. So `fetched`, `refused` and `declined` are reachable only on a 0.5.x
node with no AI assistant, fetching from a peer on that line. The client calls
the route on every node without asking the edition (gap
`content-route-not-served`), and draws the 404 as "Content not found at this
peer. Try a different peer." (gap `absent-route-drawn-as-miss`).

```yaml csd:inputs
local:
  # Which step is drawn (NetworkContentViewModel._step). Picking a row opens the fetch step; the back arrow and
  # "Change peer" return to the pick step. The screen's own: leaving it drops the view model (`remember`).
  step: {type: enum, values: [pick, fetch]}
  # The digest typed on the fetch step. The model keeps blank or filled, and filled stands for what the view model
  # accepts, 64 hex characters (validateContentId); a malformed digest is text content (CSD5 section 6, item 4).
  # Kept across the two steps, as the view model keeps it.
  content_id: {type: text}
reads:
  # GET /v1/federation/peers at the node's own address with the session's bearer (`listFederationPeers`,
  # CIRISApiClient.kt:1749-1775). The node's on every install (CIRISServer v0.7.5 routes.tsv:127; no AI assistant
  # serves it). The operator gate stands in front of it (src/federation_peers.rs:750-760, src/auth/operator_gate.rs:35-47):
  # a caller on the node's own host passes, any other needs the owner's session.
  #   listed  200 {peers: [LocalPeerState], total} (src/federation_peers.rs:506-518): the admitted keys and the peers
  #           heard announcing, never this node's own key (:425-504).
  #   denied  the gate's answer to a caller off the node's host: 401 {"error": "missing bearer session token"} or
  #           "invalid or expired session", 403 {"error": "... require the owner (SYSTEM_ADMIN) role"}
  #           (src/federation_peers.rs:171-201). A sentence and no reason id (CIRISServer#1053), so it is not named
  #           `refused` and nothing is keyed on it.
  # A 503 (`store: ...`, or the self identity unresolved, :128-137, :435) carries no id: it is `failed`, as are a
  # timeout and a body that does not decode. A 404 cannot come from a supported node: the route is served on 0.5.x
  # and on every edition-2 node.
  peers:
    via: {verb: GET, path: /v1/federation/peers}
    of: []
    carries:
      answer: {type: enum, values: [listed, denied]}
      # The answer lists at least one peer.
      rows: {type: bool, facet: data}
    where:
      # Peers come with a 200 only.
      - "peers.answer = listed or not peers.rows"
  # POST /v1/federation/content/{content_id} {peer_key_id, timeout_ms} at the node's own address (`fetchFederationContent`,
  # CIRISApiClient.kt:3524-3554), with the picked peer's key and the slider's timeout (1 to 30 s).
  #   not_served  every node on 0.6 or later (CIRISServer v0.7.5): a 404 with no reason id. No route and no body on a
  #               node with no AI assistant; with one, src/compose.rs:1612-1626 passes it to the AI assistant (CIRISAgent
  #               v3.0.13), whose catch-all routes/node_proxy.py:218-287 sends it back with x-ciris-forwarded-by still on
  #               it, and src/proxy.rs:126-129 answers 404, plain text "no such route on this node or its brain". The
  #               route is expected and missing: gap content-route-not-served.
  # A 0.5.x node serves it (CIRISServer v0.5.255 src/federation_surface.rs:581-690, mounted :933-936):
  #   fetched   200 {data: {content_id, content_type: null, payload_base64, size_bytes, fetched_at}} (:640-656). Edge
  #             checks sha256(payload) == content_id before the bytes reach the node (:589-592).
  #   refused   404 {error: CONTENT_MISS, content_id, peer_key_id, reason} (:657-666): the peer said it does not hold
  #             them; or 503 {error: FETCH_FAILED, detail} (:667-688): the peer did not answer in time, the transport
  #             failed, or edge returned a pointer and no bytes. Keyed on `error`.
  #   declined  the owner gate, checked first (:604-606): 401 {"error": "missing bearer session token" | "invalid or
  #             expired session"}, 403 {"error": "... require the owner (SYSTEM_ADMIN) role"} (0.5.255
  #             src/federation_peers.rs:182-198). A sentence and no id.
  # The node's 400s cannot be reached from this screen: the digest is checked as 64 hex before Fetch is enabled
  # (INVALID_CONTENT_ID, :607-620), the peer key is a row's (:625-627), the slider sends 1 000 to 30 000 ms, inside the
  # node's 1..=300000 (:628-633), and the body is the two fields deny_unknown_fields allows (:567-575, :621-624).
  # The gate's 503 (`store: ...`), the client's own 30 s timeout (federationHttpClient, CIRISApiClient.kt:1489-1497) and
  # a body that does not decode are `failed`.
  content:
    via: {verb: POST, path: "/v1/federation/content/{content_id}"}
    of: [content_id]
    carries:
      answer: {type: enum, values: [fetched, refused, declined, not_served], keyed_on: error, reasons: [CONTENT_MISS, FETCH_FAILED]}
defs:
  has_peers: "peers = ok and peers.answer = listed and peers.rows"
```

```yaml csd:view
flow: federation_content
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkContentScreen.kt
instances:
  - {id: page, primitive: CardShell, was: screen_federation_content}
  # The pick step. The search narrows the rows drawn (filteredPeers) and asks nothing: the model does not follow it.
  - {id: search, primitive: Field, untracked: true, present: "step = pick", was: input_peer_search}
  - id: peer_list
    primitive: StateBlock
    of: peers
    present: "step = pick"
    states:
      idle:      "peers = idle"
      loading:   "peers = pending"
      error:     "peers = failed"
      refused:   "peers = ok and peers.answer = denied"
      empty:     "peers = ok and peers.answer = listed and not peers.rows"
      populated: has_peers
    was: {error: [federation_content_peers_error, federation_content_peers_not_on_this_node], empty: empty_content_peers, populated: "peer_pick_row_${peer.keyId}"}
    was_why: "a failed read is one state; ReadFailureBlock draws a 404 in a second block, federation_content_peers_not_on_this_node, and every supported node serves this route, so a 404 here is the same failed read"
  - {id: peer, primitive: ItemRow, of: peers, per: peer, present: "step = pick and has_peers", was: "peer_pick_row_${peer.keyId}"}
  # The fetch step: the picked peer, the digest, the timeout, and what the fetch answered.
  - {id: picked, primitive: FieldRow, present: "step = fetch"}
  - {id: content_id, primitive: Field, var: content_id, present: "step = fetch", on_change: [{drop: [content]}], was: input_content_id}
  # The timeout slider (1 to 30 s). Sent with the fetch; the model does not follow its value.
  - {id: timeout, primitive: Field, untracked: true, present: "step = fetch"}
  - id: result
    primitive: StateBlock
    of: content
    present: "step = fetch"
    states:
      idle:             "content = idle"
      loading:          "content = pending"
      error:            "content = failed"
      refused:          "content = ok and content.answer in [refused, declined]"
      not_on_this_node: "content = ok and content.answer = not_served"
      populated:        "content = ok and content.answer = fetched"
    was: {error: text_content_fetch_error, populated: card_content_result}
```

```yaml csd:acts
acts:
  # Not a press: the screen asks when it is composed (LaunchedEffect(vm) { vm.loadPeers() }).
  - {id: entry, present: "peers = idle", effect: [{ask: peers}]}
  # The top bar's refresh on the pick step: always enabled. It asks again and sends nothing.
  - {id: refresh, present: "step = pick", effect: [{ask: peers}]}
  # A row's tap: opens the fetch step for that peer, and lets go of what was fetched from another.
  - {id: pick, per: peer, present: "step = pick and has_peers", effect: [{set: {step: fetch}}, {drop: [content]}], was: "peer_pick_row_${peer.keyId}"}
  # Back to the pick step: the top bar's arrow, and "Change peer" beside the picked peer. Neither asks anything.
  - {id: back, present: "step = fetch", effect: [{set: {step: pick}}]}
  - {id: change, present: "step = fetch", effect: [{set: {step: pick}}]}
  # Fetch: a read, so one step and no sheet. Disabled until the digest is 64 hex characters, and while a fetch is out.
  - {id: fetch, present: "step = fetch", enabled: "content_id != blank and content != pending", reason: network.content.fetch.invalid_id, effect: [{ask: content}], was: btn_content_fetch}
```

**Reading the blocks.** Nothing on this screen writes and nothing is confirmed:
both acts that reach the node are reads, and the fetch puts down no row. The
peer list is in one state at a time, and its `empty` waits for a 200 that lists
nobody. A row is drawn only from an answer that listed peers, and picking one
is the only way to the fetch step, which then draws the peer, the digest, the
timeout and the fetch's block. Fetch is enabled while the digest is filled (64
hex characters) and no fetch is out; its reason is the digest line, which is
true of a digest that is not 64 hex and not of a fetch in flight, for which
the bundle has no line (gap `fetch-reason`). The fetch's
answer is about the digest and the peer it was asked for: editing the digest or
picking a peer lets it go, and a fetch still out when that happens is not
drawn. On a node on 0.6 or later the block can only reach `loading`, then
`not_on_this_node` ("This device can't fetch content by its digest"; the bundle
has no such sentence, §2.2) or `error`. On a 0.5.x node it reaches `populated`
(the result card), `refused` (the peer does not hold the bytes, keyed
`CONTENT_MISS`, or did not answer, keyed `FETCH_FAILED`) and the owner gate's
401 or 403, drawn in the same state with a sentence of its own.

**What the model does not follow** (`CSD5.md` §6). The search text and the
timeout's value. More than one peer: a `per:` instance is checked for one, and
the key in the tag keeps two apart. Whether the digest is 64 hex: filled stands
for it. What the result card draws of the bytes (the content type, which 0.5.x
always sends as `null` and the card draws as a dash; the size; when it was
fetched; a preview of the first 200 bytes as text or hex). The way out is the
shell's (CSD-149), not this card's.

**Tags.** This card renames nothing in the Kotlin; `was:` records what the
screen has today, so the five-platform flow keeps driving it. The flow drives
`screen_federation_content`, `input_peer_search`,
`peer_pick_row_${PEER_NODE_KEY_ID}`, `empty_content_peers` (absent),
`input_content_id` and `btn_content_fetch`, and enters from the hub's
`tile_federation_content`, which is CSD-051's.

| today (`NetworkContentScreen.kt`) | derived |
|---|---|
| `screen_federation_content` | `card_federation_content_page` |
| `input_peer_search` | `input_federation_content_search` |
| `federation_content_peers_error`, `federation_content_peers_not_on_this_node` | `state_federation_content_peer_list__error` |
| `empty_content_peers` | `state_federation_content_peer_list__empty` |
| `peer_pick_row_${peer.keyId}` | `btn_federation_content_pick.<peer>` |
| `input_content_id` | `input_federation_content_content_id` |
| `btn_content_fetch` | `btn_federation_content_fetch` |
| `text_content_fetch_error` | `state_federation_content_result__error` (and, drawn under it today, `__refused` and `__not_on_this_node`) |
| `card_content_result` | `state_federation_content_result__populated` |

Not in the Kotlin today (gap `controls-untagged`): the two blocks' roots and
their other bodies, the row `row_federation_content_peer.<peer>`, the picked
peer `txt_federation_content_picked`, the timeout `input_federation_content_timeout`,
and `btn_federation_content_refresh`, `btn_federation_content_back`,
`btn_federation_content_change`. `entry` is not a control and draws nothing. A
rename touches `testing/flows/csd-047-network-content.yaml`.

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin, or the node it calls, does something
other than §2.1 says, with a pattern that holds while it is so.
`check_csd_code_gaps.py` fails when an entry's pattern stops holding, so closing
a gap means deleting its entry in the same commit.

```yaml csd:code_gaps
- id: content-route-not-served
  card: 'the fetch is answered by this device: a 200 with the bytes, the peer''s miss (CONTENT_MISS) or failure (FETCH_FAILED), or the owner gate''s 401 or 403 (section 2.1)'
  code: 'fetchFederationContent posts to /v1/federation/content/{content_id} on every node without asking the edition, and no node on 0.6 or later serves it: CIRISServer v0.7.5 does not mount it (routes.tsv; capabilities() drops fetch_content, src/federation_surface.rs:36-52), and a node with an AI assistant passes it there and gets it back (src/compose.rs:1612-1626, CIRISAgent v3.0.13 routes/node_proxy.py:102-103 and :218-287, src/proxy.rs:126-129). So content.answer is not_served on every current node'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'client\.post\("\$LOCAL_NODE_URL/v1/federation/content/\$contentId"\)'
  blocked_on: 'CIRISServer: mount POST /v1/federation/content/{content_id} on edition 2, or say it will not return (FSD/SERVER_0_6_REV22_FEDERATION_SURFACE.md section 7 lists fetch_content under "Server, later"; no issue filed yet)'
- id: absent-route-drawn-as-miss
  card: 'a bare 404 to the fetch is not_on_this_node: this device cannot fetch content by its digest (a sentence the bundle does not hold), never a miss at the peer'
  code: 'mapError draws every failure whose message contains "404" as network.content.error.not_found, "Content not found at this peer. Try a different peer.", so on every node on 0.6 or later every fetch tells the person the peer lacks the bytes and to try another'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkContentScreen.kt
  open_while: '"404" in raw -> localizedString\("network\.content\.error\.not_found"\)'
- id: fetch-answers-from-exception-text
  card: 'the fetch''s answers are told apart by what the node sent: refused keyed on `error` (CONTENT_MISS: the peer does not hold these bytes; FETCH_FAILED: the peer did not answer or could not be reached), declined (the owner gate''s 401 or 403: this device''s session is not the owner''s), failed (mobile.state_read_failed)'
  code: 'fetchFederationContent throws on every status but 2xx with the status and the digest in the message and never reads the body; mapError substring-matches "404" and "503" over that message, so a 64-hex digest that contains either draws not_found or edge_unavailable whatever the status. A 503 draws "Edge unavailable." (network.content.error.edge_unavailable, the name of an internal part), and a 401, a 403, a timeout or no answer draws the raw English exception text'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'throw RuntimeException\("Federation content fetch failed: \$\{response\.status\} for \$contentId"\)'
- id: content-answer-outlives-its-question
  card: 'the fetch''s answer is about the digest and the peer it was asked for: editing the digest or picking a peer lets go of the result, the error and a fetch still out, whose answer is then not drawn (CSD/5 L11)'
  code: 'setContentId keeps _result and _error; selectPeer clears _result but not _error, so the last peer''s failure is drawn under the new peer; and nothing cancels a fetch in flight, whose answer lands under the digest or peer that replaced it'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/federation/NetworkContentViewModel.kt
  open_while: 'fun setContentId\(s: String\) \{\s*_contentIdInput\.value = s\.trim\(\)\s*_contentIdError\.value ='
- id: fetch-keeps-old-result
  card: 'while a fetch is out the block is loading, and after a failure or a refusal only the error is drawn: nothing of an earlier answer is drawn as this one''s (CSD/5 L3)'
  code: 'fetch() does not clear _result and runApi sets only _error, so the last result card stays drawn while a new fetch is out and under that fetch''s failure (ErrorPanel, then ResultPanel)'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkContentScreen.kt
  open_while: 'ErrorPanel\(message = mapError\(vmError \?: ""\)\)\s*\}\s*result\?\.let \{ ResultPanel\(it\) \}'
- id: one-error-for-two-reads
  card: 'each read draws its own failure in its own block: the peer list''s on the pick step, the fetch''s on the fetch step'
  code: 'both reads write the base view model''s one _error: a fetch''s failure is drawn on the pick step as an untagged banner above the list (error?.takeUnless { listUnread }), and a peer-list refresh that failed while peers were held is drawn on the fetch step as text_content_fetch_error before any fetch'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkContentScreen.kt
  open_while: 'error\?\.takeUnless \{ listUnread \}'
- id: peer-list-state-from-list
  card: 'the peer list''s state follows its read: idle before the first ask, loading while one is out, error after a failure, empty only for a 200 that listed nobody (CSD/5 L3)'
  code: 'the block is chosen from peers.isEmpty(), loading and readFailure: with no peers held, the empty sentence is also the branch before the first read is out; with peers held, a refresh keeps the old rows drawn while it is out and after it fails, with the failure as an untagged banner above them'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkContentScreen.kt
  open_while: 'val listUnread = peers\.isEmpty\(\) && readFailure != null'
- id: peers-refusal-drawn-as-failed
  card: 'the operator gate''s 401 or 403 to the peer list is the block''s refused state, with a sentence saying this device''s session is not the owner''s'
  code: 'listFederationPeers throws on every status but 2xx with the status alone and never reads the body, so the gate''s answer is drawn as a read that failed (federation_content_peers_error)'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'throw RuntimeException\("Federation peer list failed: \$\{response\.status\}"\)'
  blocked_on: 'CIRISServer#1053 (the gate refuses with no reason_id)'
- id: fetch-reason
  card: 'Fetch, while disabled, says why: the digest line (network.content.fetch.invalid_id) while the field does not hold 64 hex characters, blank included, and a line of its own while a fetch is out (a sentence the bundle does not hold; the model carries one reason key, the digest line, which is not true of a fetch in flight)'
  code: 'the line is drawn only under a digest that is filled and malformed; with the field blank the disabled button says nothing, and while a fetch is out it shows a spinner and no words (the bundle has no sentence of this screen''s for a fetch in flight)'
  issue: 'CIRISClient#717'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkContentScreen.kt
  open_while: 'if \(cidError != null\) \{\s*Text\(localizedString\("network\.content\.fetch\.invalid_id"\)\)'
- id: controls-untagged
  card: 'every control and line is tagged (section 2.1, Tags): the refresh btn_federation_content_refresh, the back arrow btn_federation_content_back, Change peer btn_federation_content_change, the picked peer txt_federation_content_picked, the timeout input_federation_content_timeout, and the two blocks'' roots state_federation_content_peer_list and state_federation_content_result'
  code: 'the refresh and the back arrow are bare IconButtons, Change peer a bare TextButton, the picked-peer card, the slider and the spinners register no tag, and neither block has a root tag whose value is its state, so a flow can neither refresh, go back, nor change the timeout'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkContentScreen.kt
  open_until: '(?s)\A(?=.*btn_federation_content_refresh)(?=.*btn_federation_content_back)(?=.*btn_federation_content_change)(?=.*txt_federation_content_picked)(?=.*input_federation_content_timeout)(?=.*state_federation_content_peer_list)(?=.*state_federation_content_result)'
```

**Sentences the bundle does not hold.** The fetch's `not_on_this_node` (this
device can't fetch content by its digest; `mobile.state_not_on_this_node` says
the route belongs to an AI assistant, which is not true of this one). The
`FETCH_FAILED` refusal (the peer did not answer in time, or could not be
reached), to replace "Edge unavailable.". The owner gate's 401 or 403, on either
read (this device's session is not the owner's). A line for a fetch in flight.
Strings that exist and fit: `network.content.error.not_found` for `CONTENT_MISS`,
`network.content.fetch.invalid_id` for Fetch's reason, `network.content.peer.empty`
for the empty list, `mobile.state_read_failed` and `mobile.state_read_failed_body`
for `error`.

## 3. Contracts (who)

Read from source for this pass: CIRISServer v0.7.5 (the node on 0.6 and later),
CIRISAgent v3.0.13, and CIRISServer v0.5.255 for the 0.5.x line the client still
serves. The earlier rows were verified against CIRISServer 0.5.217.

| value | endpoint | owner | state |
|---|---|---|---|
| the peers to pick from | `GET /v1/federation/peers` (v0.7.5 `src/federation_peers.rs:506-518`, behind the operator gate `:750-760`) | CIRISServer | live on every node — `listFederationPeers` (`CIRISApiClient.kt:1749`, node URL) |
| the fetch | `POST /v1/federation/content/{content_id} {peer_key_id, timeout_ms}` → 200 `{data: {content_id, content_type, payload_base64, size_bytes, fetched_at}}`; 400 `INVALID_CONTENT_ID` / `peer_key_id must not be empty` / `timeout_ms must be in 1..=300000`; 404 `{error: CONTENT_MISS, content_id, peer_key_id, reason}`; 503 `{error: FETCH_FAILED, detail}`; **owner session required**, checked first (v0.5.255 `src/federation_surface.rs:581-690`, mounted `:933-936`, `deny_unknown_fields`) | CIRISServer | 0.5.x: live — `fetchFederationContent` (`CIRISApiClient.kt:3524`, node URL) into `FederationContentResponse`. **0.6 and later: not mounted** (v0.7.5 `routes.tsv` lacks it; `capabilities()` drops `fetch_content`, `src/federation_surface.rs:36-52`). CIRISAgent v3.0.13 serves no `/v1/federation` route and sends the prefix back to the node, so with or without an AI assistant the answer is a 404 with no reason id: no body without one, the plain text "no such route on this node or its brain" with one (§2.1). 0.6: pending (CIRISServer) — gap `content-route-not-served` |
| a directory of what a peer holds | — | CIRISServer | **missing**: CIRISServer#651 (the "directory half"); CC 5.2 makes it structurally invisible, so this is a product question, not a route |

## 4. Flow (how)

Open the hub, tap the Content tile.

```yaml
expect:
  visible: [screen_federation_content, input_peer_search]
```

With at least one peer, pick the first row, then:

```yaml
do:
  - input: {input_content_id: "not-a-digest"}
expect:
  visible: [input_content_id, btn_content_fetch]
```

A digest that is not 64 hex keeps `btn_content_fetch` disabled.

With the node down:

```yaml
expect:
  state: error
  visible: [federation_content_peers_error]
  absent: [empty_content_peers]
```

## 5. QA plan

**`testable`**: the flow (`testing/flows/csd-047-network-content.yaml`, floor `>=0.5.225`, `fixture: two_node`) passes on all five legs of five-platform run 36775704425 (node v0.5.217) — Linux, macOS and Windows desktop, the Android emulator and the iOS simulator. It enters from the hub's `tile_federation_content` (below the fold; the runner scrolls to an off-screen control and verifies each hop against `/state`), picks `peer_pick_row_${PEER_NODE_KEY_ID}`, the peer the fixture admitted, and asserts the peer search, the digest step and its refusal of a bad digest. A real fetch needs a digest the peer holds, which the fixture does not seed.

**Platforms.** All five, as the node's owner. A real fetch needs a 0.5.x node
with no AI assistant and a second node on that line holding a known digest; no node on 0.6 or later serves the
fetch (§2.1), so on today's mesh the only fetch answer a flow can see is the
bare 404 (`not_on_this_node`), drawn today as "Content not found at this peer"
(gap `absent-route-drawn-as-miss`).

**Observed and read from source.** Observed on a node: the steps the flow
drives, on node v0.5.217 (the peer list, a pick, the digest step, a bad digest
keeping Fetch shut). Read from source for §2.1 and not observed: every `where:`
and every answer of both reads, at CIRISServer v0.7.5, CIRISAgent v3.0.13 and
CIRISServer v0.5.255, including the bare 404 the fetch gets on 0.6 and later.
The flow's steps do not depend on the edition (none of them fetches), so they
hold on v0.7.5 as read from source; no v0.7.5 run of this flow is cited here.
Run 36775704425 was on the 0.5 mesh, retired on 2026-12-05, and evidence from
the earlier mesh does not count for v62 (`AGENTS.md`, "End to end"): this
card's running proof on an edition-2 node is a run still to be cited.

**Not tested here.** The timeout slider; the payload preview's decoding.

## 6. Delta — card vs API vs CC

* **Every field is drivable — fixed.** The digest field, the fetch button and
  the search field carry tags and input sinks, so a flow can fetch.
* **The fetch flag spans the fetch — fixed.** `fetching` is true until the
  fetch returns, so the button shows a fetch in flight.
* **Error is not empty on the pick step — fixed.**
* **Who signs.** On 0.5.x the route requires the owner session; the card is
  reached under it. The act is a read that puts down no row, so no ConfirmSheet
  (§2.1).
* **0.6 and later serve no fetch.** CIRISServer v0.7.5 does not mount the route
  and no AI assistant serves it, so every fetch is a bare 404; the client calls
  it without asking the edition and draws the 404 as a miss at the peer
  (§2.1; gaps `content-route-not-served`, `absent-route-drawn-as-miss`). Whether
  the tile should be offered on such a node is the hub's question (CSD-051).
* **What the code still does other than the card** is §2.2, one entry each.
