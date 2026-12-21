# CSD-047 — Fetch content from a peer by its digest (the Content tile)

**CSD**: CSD-047 · **Standard**: CSD/3 (`CSD.md`) · **Origin**: the route map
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

Serves **Integrity**: the node enforces `sha256(payload) == content_id` before
the bytes reach the card (Edge's dispatch-side gate), so what the card shows is
what was asked for or nothing.

## 2. Surface (what)

```yaml csd:surface
surface: null
screen: NetworkContent
flow_only: true
entry: Everyone › Rules › Global Commons (the hub, CSD-051) → the Content tile (`NetworkTile.CONTENT`)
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
populated: {tag: card_content_result}
empty:     {tag: empty_content_peers, renders: "'No peers' on the pick step — only after a read that returned zero peers"}
loading:   {renders: "CircularProgressIndicator on the pick step; the fetch button shows its own spinner while a fetch is in flight"}
error:     {tag: federation_content_peers_error, renders: "the read-failure block in place of the peer list. A fetch miss or refusal is text_content_fetch_error with the node's reason, under the form"}
```

## 3. Contracts (who)

Verified against CIRISServer 0.5.217.

| value | endpoint | owner | state |
|---|---|---|---|
| the peers to pick from | `GET /v1/federation/peers` (`src/federation_peers.rs:1435`) | CIRISServer | live — `listFederationPeers` (node URL) |
| the fetch | `POST /v1/federation/content/{content_id} {peer_key_id, timeout_ms}` → 200 `{data: {content_id, content_type, payload_base64, size_bytes, fetched_at}}`; 400 `INVALID_CONTENT_ID` / `peer_key_id must not be empty` / `timeout_ms must be in 1..=300000`; 404 `CONTENT_MISS {content_id, peer_key_id, reason}`; **owner session required** (`src/federation_surface.rs:699`, handler `:350-420`, `deny_unknown_fields`) | CIRISServer | 0.5.x: live — `fetchFederationContent` (`CIRISApiClient.kt:1714`, node URL) into `FederationContentResponse`. **0.6: not mounted** (CIRISServer 0.7.5 `src/compose.rs:1587-1592`; `fetch_content` is not advertised), and CIRISAgent 3.0.13 serves no `/v1/federation`. 0.6: pending (CIRISServer) |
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

**Platforms.** All five, as the node's owner. A real fetch needs a second node
holding a known digest; the matrix stands one up.

**Not tested here.** The timeout slider; the payload preview's decoding.

## 6. Delta — card vs API vs CC

* **Every field is drivable — fixed.** The digest field, the fetch button and
  the search field carry tags and input sinks, so a flow can fetch.
* **The fetch flag spans the fetch — fixed.** `fetching` is true until the
  fetch returns, so the button shows a fetch in flight.
* **Error is not empty on the pick step — fixed.**
* **Who signs.** The route requires the owner session; the card is reached under
  it. The act is a read, not an outward act, so no ConfirmSheet.
