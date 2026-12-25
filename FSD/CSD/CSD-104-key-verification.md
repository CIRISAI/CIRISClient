# CSD-104 — A key this device knows (the peer detail)

**CSD**: CSD-104 · **Standard**: CSD/3 (`CSD.md`) and CSD/5 (`FSD/CSD5.md`, §2.1) · **Origin**: the route-coverage report
**Covers**: `Screen.NetworkPeerDetail` (`NetworkPeerDetailScreen.kt` + `NetworkPeerDetailViewModel.kt`)
**Reads with**: CSD-033 (the peer list) and CSD-046 (the same peers as a graph), the two pages a peer is opened from; CSD-051 (the hub both stand in); CSD-050 (cites `GET /v1/federation/peers` for the circle hub)
**Flow**: unwritten — the tags below are the contract the flow will drive

```yaml csd:stage
stage: building
owner: CIRISClient
```

**Why `building`, and why not `testable` (§3).** Every route the page uses is
confirmed against the source of CIRISServer 0.7.8, and no field is unconfirmed.
What is missing is a flow (§4), and a person at the page on a real device (§5).

## 1. Mission (why)

**A person can open one key this device knows and see who it is, how far this
device trusts it, whether it can be reached, and the look and the notes they keep
for it. The trust and the look are theirs to change. A key that could not be read
is never shown as one this device has no record of.**

Serves **Integrity**. What the page says of a key is narrow:

* **Who** is the key's own id, whole, with its first characters as the title, and
  the mark of CIRIS on a founding server. It is what this device holds. It is no
  proof of whose key it is.
* **Trust is this device's word, not a check.** An admitted key reads `trusted`
  until the owner writes another word (`src/federation_peers.rs`,
  `LocalPeerState.trust`: *"A directory row is an admitted key ⇒ "trusted", unless
  the owner wrote a sideband override"*). So `trusted` never says that somebody
  compared this key with the person or the device it belongs to. Nothing on the
  page says so either, and the page offers no such check (§3.2, question 1). The
  word confers no `trust:{job}:{version}` (CC 3.1.1, reserved), no `licensure:*`
  and no `capacity:*`.
* **`blocked` is a word too.** CIRISServer 0.7.8 refuses nothing because of it
  (`src/peer_block.rs`, `BLOCK_REFUSES_BY_DEFAULT`), so the question in front of it
  says only what it does: "Blocking marks this person on this device. It doesn't
  stop their messages or calls yet. You can unblock later." It promises more only
  when a device says that it does more (CIRISClient#512, CIRISServer#1023).
* **Not measured is not unreachable.** Without a measurement the page says "Not yet
  measured", never 0%.

**What CIRISServer 0.7.8 gives of this.** Who the key is and its trust come with
the one read. Reachability and notes are always empty: the answer says
`reachability: null` and `notes: null`, and no route writes a note. Both changes
are answered, and neither is kept for an id of today's form
(`urn:ietf:params:oauth:ckt:sha-256:…`), which can't name a config row (gap
`look-not-kept-for-a-persons-id`). The page then says that the choice isn't kept
and shows the key as the device has it.

**Who can see what is set here: this device's owner.** The trust word and the look
are one signed `config:*` row per key, `federation.peer_sideband.<key_id>`
(`src/federation_peers.rs`, `store_sideband`, through `graph_config::set_config`).
Every config row is authored at `cohort_scope: self` (`src/graph_config.rs`,
`CONFIG_COHORT_SCOPE`). CC 3.4.5.1 requires exactly this: *"a leaf whose content is
exactly what structural invisibility protects — `admission`, `transport` (bootstrap
peers, **peer sideband**) — MUST be emitted at `self`"*. The row is not
directory-advertised, and it is never sent to the one whose key it is.

**A choice can be taken back.** The config plane's latest-wins fold (CC 3.4.5.1 ¶3)
makes the new row supersede the old one. Superseding only works forward: the
earlier row stays in the record and stops being live.

**It is a private note, and no judgement for others.** `config:{scope}` is the right
family for that (CC 3.1.9, "only ever about the emitting node"): the row's subject is
the node, and the peer's id appears only in the key name. A *shareable* word about
somebody else's key that others could weight would be a `scores` attestation about
another party. That would be consent-gated (CC 3.1.5) and would need a family of its
own. It is out of scope here, and the ask would go to CIRISConstitution.

## 2. Surface (what)

```yaml csd:surface
surface: null
screen: NetworkPeerDetail
flow_only: true
entry: More › This device › Global Commons (the Network hub, CSD-051; CSD-149 §2.7) → the Peers tile (CSD-033) → a peer row, or the Trust graph tile (CSD-046) → a node in the graph — both call `onPeerClick(keyId)` (CIRISApp.kt, the `Screen.NetworkPeers` / `Screen.NetworkTrustGraph` arms)
exit: back to where the peer was opened, the list (`Screen.NetworkPeers`) or the trust graph (`Screen.NetworkTrustGraph`, CSD-046); `screenToSurface` keeps `layer-global-commons` lit while it is open
```

**Which keys can be opened.** The peer list is `GET /v1/federation/peers`, the
federation directory: nodes, stewards, accord holders, wise authorities, partners,
witnesses and agents (`src/federation_peers.rs`, `PEER_IDENTITY_TYPES`), and, since
CIRISServer#289, keys the device has heard announce and not admitted. A key of the
second kind is listed and can't be opened: the page says why (§3.4). Nothing in People
(CSD-005) opens this page.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:peer_key_id
    use: display-only
    type: string
    example: "urn:ietf:params:oauth:ckt:sha-256:fE2ngZUsFNfE2bkmOwhrPZhK11qa2H7He9bqi1qm14Q"
    renders: "the header's title, fE2ngZUsFNfE…, and under it the whole id (mono, between < and >, can be selected) with a copy button"
    tag: text_peer_detail_key_id
  - ceg: x_private:peer_canonical
    use: display-only
    type: bool
    example: true
    renders: "CIRIS, under the title, on a founding server whose role has not been withdrawn; nothing on any other key"
    tag: card_peer_header
  - ceg: x_private:peer_trust
    use: display-only
    type: "enum[trusted,untrusted,blocked,unknown]"
    example: "trusted"
    renders: "the chosen one of the four words, and the mark in the header"
    tag: seg_trust_state
  - ceg: x_private:peer_reachability_ratio
    use: display-only
    type: float
    example: 0.92
    renders: "per medium: its name, 92%, and a bar. Not yet measured, when the device sends none"
    tag: "text_reachability_{medium}"
  - ceg: x_private:peer_reachability_last_ok
    use: display-only
    type: int
    example: 1766253851000
    renders: "under the bar: 3 min ago; Never, when it is 0"
    tag: "text_reachability_{medium}"
  - ceg: config:{scope}
    bind: {scope: federation.peer_sideband.9f3c2a71e0b4d815}
    use: read
    type: "list[string]"
    example: ["star", "#00d4ff", "#1a1a2e"]
    renders: "the look the owner keeps for the key: the name of an icon and two colours, in the three fields of the editor, which a press on the section opens"
    tag: card_appearance
  - ceg: x_private:peer_notes
    use: display-only
    type: string
    example: "met at the hackspace"
    renders: "the note, can be selected; No notes, when there is none"
    tag: card_section_notes_title
```

```yaml csd:states
populated: {tag: screen_federation_peer_detail, renders: "who the key is (card_peer_header), the trust control (seg_trust_state), Reachability, the look (card_appearance, its editor closed) and Notes"}
empty:     {tag: peer_detail_not_found, renders: "This device has no record of this key. A key it has only heard announce itself is listed, but it can't be opened until this device admits it. — the 404, a fact about the KEY, in the mute tone"}
loading:   {tag: state_peer_detail_peer, renders: "a spinner and NO sentence; the tag's own text reads loading"}
error:     {tag: peer_detail_error, renders: "Couldn't read this. Nothing here is a reading until this works. Try refreshing. — danger tone and glyph; never the no-record sentence, and never an unending spinner"}
```

States this page has, each its own tag so a flow can tell them apart without
reading copy:

| state | tag | renders |
|---|---|---|
| peer not readable | `peer_detail_error` vs `peer_detail_not_found` | a failed peer read and a 404 never render the same sentence. Before the peer is asked for, the page says nothing about it |
| peer read refused | `state_peer_detail_peer__refused` | the device answered 401 or 403: `auth.not_signed_in`, `auth.session_expired` or `auth.not_the_owner`. It is an answer and is never drawn as a failed read |
| a change that did not simply go through | `txt_peer_detail_banner`, with `btn_peer_detail_banner_dismiss` | one line over the peer, brought into sight, for a trust change and an appearance save alike. It is said by remedy: a reason id the bundle has a sentence for, by that sentence (`peer.block_store_unavailable`: "This device couldn't save the block right now. Nothing changed."); 401 or 403, "Only this device's owner can change this. Sign in as the owner and try again."; `PEER_NOT_FOUND`, "This device has no record of this key, so nothing was changed."; an answered failure, "That was not saved. This is what this device says now."; no answer, "No answer came back, so it isn't known whether the change was made. This is what this device says now." After the last two the peer is read again. A trust change the device answers without keeping the word (`block.label_kept: false`, §2.1, 2) says "This device can't keep that choice for this key. This is what this device says now." An icon and a colour that were typed stay in the editor until a save goes through |
| a change on its way | the trust control and the appearance save | one flag for both. A trust change and an appearance save edit the same row, so while one of them is in flight neither is offered, and the view model refuses a second write regardless of what the page shows. While it is off, each control says why ("Saving...", `mobile.settings_saving`), on a line of its own that is drawn only then |

The two lines, which the model below leaves out (§2.1, 1):

```yaml csd5-draft
view:
  - {id: trust_saving, primitive: FieldRow, tag: txt_peer_detail_trust_saving}
  - {id: appearance_saving, primitive: FieldRow, tag: txt_peer_detail_appearance_saving}
```

**Each opening is a visit of its own** (CIRISClient#701). The page opens on nothing of
the last one: no peer, no open question, no line about a change, and the editor
closed. A change that is still on its way goes on, the controls are off until it
lands, and the peer is then drawn as the device answered; what came of it is not said
in a visit it does not belong to.

**A read drops the answer before it (L3).** Opening, Refresh and the read after a
change that failed each draw loading and then the new answer. A read that fails is the
page's own state (`peer_detail_error`), never a line over the old peer.

**The trust control speaks the person's language.** Its four options are the words the
peer list says (`network.peers.trust_trusted` and the other three), and their tags
carry the wire's word.

**The question in front of Block stays.** CC's table answers the confirm question only
for a peer's first sideband row (`attest` at `self`, one step). Every later write is a
`supersede`, whose cell (`by_scope_change`) the table does not yet decide for a row at
the same scope (§3.2, question 2). The model writes `attest` so the gate can walk it,
and the `AlertDialog` the code draws before Block is the card's rule until Eric and
CIRISConstitution rule (§3.2, question 3). It is not declared as a gap. The three
other words are set at the press.

### 2.1 The screen as a function of its inputs (CSD/5)

The three blocks below are the peer detail as a function of one read (the peer) and
of what the person has typed and opened. `packaging/check_csd5.py` walks every state
they allow and checks the thirteen laws in each (`FSD/CSD5.md`); the same model is
`formal/csd5/CSD104.tla`. The card has no surface id, so the flow id `peer_detail`
stands in for it in every tag.

**The model follows the card; the code gaps (§2.2) name what the code does
today.** Where the two differ, the block is written as the card says and the
difference is a `csd:code_gaps` entry. The model does not state a behaviour the
code lacks, except where a fix lands in the same commit as the card, and does not
drop one the code has without saying so below.

**The answer decides.** The peer read has three answers (found, not found, refused)
and nothing readable. Nothing on this page asks which server it talks to: no read is
asked of the conformance document, and the card gates on no version string.

**The two changes put the same row.** Each `PUT` lands one signed `config:*` sideband
row at `self`: the first write for a peer is an `attest` on `config:{scope}`, and each
later one a `supersede` of it on the same leaf (CIRISServer `src/graph_config.rs`,
module doc). The block writes the `attest`, because CC's `supersede` cell for this
family reads `by_scope_change`, which the gate takes as its boolean (`true`) until a
card can say the scope of the row it replaces (`FSD/CSD5.md` §4). Whether a supersede
at the same scope is one step is open (§3.2, question 2); the question the code asks
before Block stays meanwhile (§2).

```yaml csd:inputs
context: []
local:
  appearance_open: {type: bool}
  icon:  {type: text, lives_while: appearance_open}
  fg:    {type: text, lives_while: appearance_open}
  bg:    {type: text, lives_while: appearance_open}
  banner:   {type: bool}
reads:
  peer:
    of: []
    via: {verb: GET, path: "/v1/federation/peers/{key_id}"}
    carries:
      kind:  {type: enum, values: [found, not_found, refused]}
      trust: {type: enum, values: [trusted, untrusted, blocked, unknown]}
    where:
      - "peer.kind = found or peer.trust = trusted"
writes:
  set_trust:       {via: {verb: PUT, path: "/v1/federation/peers/{key_id}/trust"}, sends: [], row: {family: "config:{scope}", verb: attest, scope: self}, confirm: false, observed_by: peer.trust}
  save_appearance: {via: {verb: PUT, path: "/v1/federation/peers/{key_id}/appearance"}, sends: [icon, fg, bg], row: {family: "config:{scope}", verb: attest, scope: self}, confirm: false, observed_by: peer}
defs:
  body:  "peer = ok and peer.kind = found"
```

```yaml csd:view
flow: peer_detail
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkPeerDetailScreen.kt
instances:
  - id: peer
    primitive: StateBlock
    of: peer
    states:
      idle:      "peer = idle"
      loading:   "peer = pending"
      error:     "peer = failed"
      refused:   "peer = ok and peer.kind = refused"
      empty:     "peer = ok and peer.kind = not_found"
      populated: body
    was: {error: peer_detail_error, empty: peer_detail_not_found, populated: screen_federation_peer_detail}
  - {id: screen, primitive: CardShell, present: body, was: screen_federation_peer_detail}
  - {id: header, primitive: CardShell, present: body, was: card_peer_header}
  - {id: key_id, primitive: FieldRow, of: peer, present: body, was: text_peer_detail_key_id}
  - {id: trust_section, primitive: CardShell, present: body, was: "card_section_$titleKey"}
  - {id: trust_now, primitive: FieldRow, of: peer, present: body, was: seg_trust_state}
  - {id: appearance, primitive: CardShell, present: body, was: card_appearance}
  - {id: icon, primitive: Field, var: icon, present: "body and appearance_open", was: input_appearance_icon}
  - {id: fg, primitive: Field, var: fg, present: "body and appearance_open", was: input_appearance_fg}
  - {id: bg, primitive: Field, var: bg, present: "body and appearance_open", was: input_appearance_bg}
  - {id: banner, primitive: FieldRow, present: "body and banner"}
```

```yaml csd:acts
acts:
  - {id: refresh, enabled: "peer != pending", reason: mobile.state_loading, was: btn_federation_peer_detail_refresh,
     effect: [{set: {banner: false}}, {ask: peer}]}
  - {id: copy_key, present: body, was: btn_copy_peer_key, effect: []}
  - id: trust_set
    per: option
    present: body
    was: "btn_trust_${state.wire}"
    effect:
      - issue: set_trust
        on_ok:      [{set: {banner: false}}]
        on_refused: [{set: {banner: true}}]
        on_fail:    [{set: {banner: true}}, {ask: peer}]
  - {id: appearance_expand, present: body, was: btn_appearance_expand, effect: [{toggle: appearance_open}]}
  - id: appearance_save
    present: "body and appearance_open"
    was: btn_save_appearance
    effect:
      - issue: save_appearance
        on_ok:      [{set: {appearance_open: false, banner: false}}]
        on_refused: [{set: {banner: true}}]
        on_fail:    [{set: {banner: true}}, {ask: peer}]
  - {id: banner_dismiss, present: "body and banner", effect: [{set: {banner: false}}]}
```

**What the model leaves out** (`FSD/CSD5.md` §6 has the general list):

1. **Time.** Both sideband writes are modelled as instant. In the code one flag runs
   for both; the trust control and the save are off while it is set, each with a line
   that says why (§2), and the view model refuses a second write whatever the page
   shows.
2. **What a write's answer says.** A 200 that names `block.label_kept: false`
   (0.7.8, an id that can't name a config row) changed whether the peer is refused and
   kept no label, and the banner says so, where the model's `on_ok` only takes the
   banner away. After a trust write the page replaces the peer with the device's
   answer, so the chosen word is what the device has. The model keeps the trust the
   read carried.
3. **Which remedy.** A refused change is said by remedy (its own reason, owner, key,
   not saved, not known); the model keeps `refused` and `failed` apart and not the
   sentences (§2). `refused` is a reason of its own, the owner's and the key's, and
   reads nothing again; a 400 without a reason says that nothing was saved and is
   drawn as `failed` (§3.1).
4. **What is untagged or has no node source today:** the canonical mark, the alias,
   the Notes card (the node sends `notes: null`) and the Reachability card
   (`reachability: null`, so its per-medium rows `text_reachability_<medium>` are never
   drawn from a node today), and the appearance fields' starting values (a text is
   blank or filled).
5. **The shared error banner.** `ErrorBanner` is drawn from
   `ui/screens/federation/ErrorBanner.kt` (`banner_federation_error`, `btn_dismiss_error`),
   not from a file this card names. This page hands it the derived tags, so `banner`
   and `banner_dismiss` have those only.

**Tags the model does not name, and why.**

| tag | where | why it is not in `was:` |
|---|---|---|
| `btn_confirm_block`, `btn_cancel_block` | the `AlertDialog` before Block | stays (§2); built outside the primitives |
| `card_section_<title>` for Reachability and Notes, `text_reachability_<medium>` | the two sections of item 4 | not modelled; one of the three section tags is under `trust_section` |

### 2.2 Every gap

```yaml csd:code_gaps
- id: look-not-kept-for-a-persons-id
  card: 'a trust word, an icon and a colour chosen for a peer are kept'
  code: 'for an id that holds a `:` or a capital letter, which every id of today does (urn:ietf:params:oauth:ckt:sha-256:…), the server cannot name the config row (src/graph_config.rs config_key_is_a_leaf at 0.7.8). It answers PUT /v1/federation/peers/{key_id}/appearance with 500, so the page says "That was not saved. This is what this device says now." and keeps what was typed. It answers PUT /v1/federation/peers/{key_id}/trust with 200 and block.label_kept false, so the page says "This device can''t keep that choice for this key. This is what this device says now."'
  issue: 'CIRISClient#718'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkPeerDetailScreen.kt
  open_while: 'onSaveAppearance|saveAppearance'
  blocked_on: 'CIRISServer: the trust word and the look of a peer whose id holds a colon or a capital letter have no place to be kept'
- id: look-drawn-nowhere
  card: 'a person sees the look they keep for a key: its icon, in its two colours'
  code: 'the icon''s name and the two colours are read into the editor alone, as text. The header, the peer list and the trust graph draw the mark of the trust word, whatever look was chosen'
  issue: 'CIRISClient#718'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkPeerDetailScreen.kt
  open_until: '\.appearance\b'
  blocked_on: 'question 5 (§3.2)'
```

## 3. Contracts (who)

All node-owned, all on the node URL (`LOCAL_NODE_URL`, loopback), none proxied by
an agent. Read from the source of CIRISServer 0.7.8 (`src/federation_peers.rs`; the
trust change is in `src/peer_block.rs`). Handler names stand for line numbers.

| value | endpoint | CIRISServer 0.7.8 |
|---|---|---|
| one peer | `GET /v1/federation/peers/{key_id}` | live. `{peer, reachability: null}`; `peer` is `{key_id, pubkey_ed25519_base64, pubkey_ml_dsa_65_base64?, canonical, trust, refused, first_seen, appearance, alias_override: null, notes: null, last_seen: null}`. `trust` is `blocked` while a refusal of the peer stands, else the owner's word, else `trusted`. A miss is `404 {"error":"peer not found"}` with no id, and that includes an announced key the list shows, because `lookup_public_key` misses it. `key_id` is `urn:ietf:params:oauth:ckt:sha-256:<43 characters>`; a short form shown to a person strips the prefix first (`keyLabel`). `get_peer`, `to_peer` |
| the peer list | `GET /v1/federation/peers` | live, `{peers:[…], total}`; this page is opened from it (CSD-033). An announced key is in it too: it reads `trust: unknown` and has a `last_seen`, which no other row has. `list_peers` |
| the trust word | `PUT /v1/federation/peers/{key_id}/trust` `{"trust": "trusted"\|"untrusted"\|"blocked"\|"unknown"}` | live, the owner's. `{data: <peer>, block: {refused, withdrawn_rows, label_kept}}`. Any word but `blocked` also lifts a refusal that stands. A block that refuses needs `refuse: true` in the body, which the app does not send (CIRISClient#512). `set_trust`, `unblock_and_label` |
| the look | `PUT /v1/federation/peers/{key_id}/appearance` `{"appearance": {icon?, fg_color?, bg_color?}}` | live, the owner's. `{data: <peer>}`. **Not a rename**: `alias_override` is always `null` and no route writes it (CIRISServer#684). `set_peer_appearance` |

### 3.1 Who may call, and every refusal

The two reads (the peer and the list) are behind `operator_gate::require_operator`:
the node's own host (loopback) or an owner session. The client's node URL is
loopback, so on a phone or desktop running its own node the reads pass without a
session; a remote node URL needs the owner's session. The two `PUT`s need the
owner-bound floor and the owner session (`SYSTEM_ADMIN` and `FullAccess`), then the
peer and the body. The trust change's refusals carry a `reason_id`
(`contacts_chat::require_owner`, `src/peer_block.rs`), except its `404` and a failure
of the row's store; the reads' and the appearance's are `{"error": <sentence or token>}`
alone.

| call | status | what the node says | what the page does |
|---|---|---|---|
| a read | `401` | `missing bearer session token`, `invalid or expired session` | refused (`state_peer_detail_peer__refused`): "You are not signed in. …", "Your session is no longer valid. …" |
| a read | `403` | `federation peer sideband writes require the owner (SYSTEM_ADMIN) role` | the same state: "You are signed in, but not as this device's owner. …" |
| `GET` one peer | `404` | `peer not found` | not found (`peer_detail_not_found`) |
| a read | `503` | `store: <cause>`, `sideband: <cause>`, or the node's own-identity sentence | a failed read |
| `PUT` trust | `401`, `403` | `auth.owner_gate.missing_bearer`, `auth.owner_gate.invalid_session`, `auth.owner_gate.not_owner` | the app's own sentence for the same answer (`auth.not_signed_in`, `auth.session_expired`, `auth.not_the_owner`) |
| `PUT` trust | `403` | `auth.owner_gate.node_unowned` | its own sentence, which speaks of contacts and chat |
| `PUT` trust | `403` | `peer.block_delegation_denied`, for a delegate's session while a refusal of the peer stands | "Only this device's owner can change this. …"; the bundle has no sentence for the id |
| `PUT` appearance | `401`, `403` | the reads' three, or `this node has no responsible party (owner-binding) — peer sideband writes refused (CC 3.2 / CC 1.13.5). Claim ownership first via POST /v1/setup/root.` | "Only this device's owner can change this. Sign in as the owner and try again." The node's sentence names a route; the page shows its own words, not that one |
| the `PUT`s | `404` | `PEER_NOT_FOUND` with `key_id` and `detail` | the key is not in the directory |
| `PUT` trust | `400` | `peer.trust_malformed` | "That isn't a trust setting this device knows. Nothing changed."; the page sends only the four words |
| `PUT` appearance | `400` | `bad request: <cause>` (unknown members are refused) | "That was not saved.", and the peer read again |
| `PUT` trust | `503` | `peer.block_store_unavailable`, `auth.owner_gate.store_unavailable`, `auth.owner_gate.no_self_identity` | each by its own sentence |
| `PUT` trust | `500`, `503` | `sideband: <cause>`, without a reason | not known, because a trust change is several steps on the device; the peer read again |
| `PUT` appearance | `500`, `503` | `sideband: <cause>`, `sideband serialization failed`, `store: <cause>` | not saved; the peer read again |

A refusal without an id, or with one the bundle has no sentence for, is said by the
page's own sentences, by remedy (not the owner, key not in the directory, not saved,
not known). They are in §3.4. What was thrown is never drawn: it names the key and the
status, and goes to the log. `peer.block_self` and `peer.block_malformed` answer only a
block that refuses, which the app does not ask for.

### 3.2 Open questions

1. **Does anything replace the key check?** A person has no way here to find out
   whether a key belongs to whom they think, and `trusted` is no stand-in for that
   (§1). CIRISServer has no code that two people could compare: edge 47 has no
   peer-link code, *"so there are no words to show or confirm"*
   (`src/federation_peers.rs`, `router`). What a check would need: a code for two
   *people's* keys, which both sides compute alike (CIRISServer#683), a record that
   tells "they did not match" from "never compared", and the outcome on the peer list
   (CIRISServer#684). Decides: Eric, CIRISServer.
2. **A supersede of a `config:{scope}` row at the same scope.** The node writes the
   first row for a peer as an `attest` and every later one as a `supersede` on the
   same leaf. The card writes the `attest` and one step. CC's `supersede` cell is
   `by_scope_change`, which a card cannot yet say. Decides: CIRISConstitution.
3. **Confirm Block?** It was designed confirmed; CC's table says the row it puts does
   not need it (§2). Decides: Eric, then CIRISConstitution if a cell is wanted.
4. **Is `config:{scope}` the right family for a key named after a peer?** The row's
   second segment is the config key `federation.peer_sideband.<key_id>`, not a scope,
   and an id of today's form can't stand in it: a segment holds neither `:` nor a
   capital letter (CC 3.1.7 R3). Decides: CIRISConstitution.
5. **Is the look to be drawn, or does its editor go?** No page draws the icon and the
   two colours (gap `look-drawn-nowhere`), and for an id of today's form none can be
   kept. Decides: Eric.

### 3.3 What each call reads or writes

| route | CC cell (family, verb, scope, confirm) | what the server source says it does |
|---|---|---|
| `GET /v1/federation/peers/{key_id}` | a read; no cell | reads the directory (`lookup_public_key`), the peer's sideband row and the refusals that stand; writes nothing |
| `GET /v1/federation/peers` | a read; no cell | reads the directory across the peer identity types, the announced list, every sideband row and the refusals that stand; writes nothing |
| `PUT …/trust` | `config:{scope}`: first row `attest` at `self`, confirm false; later rows `supersede`, confirm undecided (`by_scope_change`, §3.2 question 2) | puts one `config:federation.peer_sideband.<key_id>:v1` row at `cohort_scope: self` with `trust` set (`store_sideband`, `graph_config::set_config`, `ConfigScope::Local`): first write `scores`, each later write `supersedes` the newest row on the leaf; no row for an id that can't name the leaf. Any word but `blocked` withdraws the refusals that stand; `blocked` also stops the owner's own contact request to that key (`connect_requests::stop`) |
| `PUT …/appearance` | the same | the same row, with `appearance` set; `500` and no row for an id that can't name the leaf |

Both `PUT`s read the sideband row and write it back whole, so one write cannot
clobber a sibling field, and two at once can still lose one: the single write flag
(§2) is the client's half of that.

### 3.4 The sentences this page says when something did not go through

| key | English |
|---|---|
| `network.peer_detail.not_in_directory` | This device has no record of this key. A key it has only heard announce itself is listed, but it can't be opened until this device admits it. |
| `network.peer_detail.write_not_owner` | Only this device's owner can change this. Sign in as the owner and try again. |
| `network.peer_detail.write_not_in_directory` | This device has no record of this key, so nothing was changed. |
| `network.peer_detail.write_failed` | That was not saved. This is what this device says now. |
| `network.peer_detail.write_no_answer` | No answer came back, so it isn't known whether the change was made. This is what this device says now. |
| `network.peer_detail.label_not_kept` | This device can't keep that choice for this key. This is what this device says now. |

Who may not see the peer at all is told by the sentences every page shares
(`auth.not_signed_in`, `auth.session_expired`, `auth.not_the_owner`).
`mobile.settings_saving` and `mobile.state_loading` are the two reasons.

### 3a. What the page holds to, and gaps

1. **Nothing on the page equates trust with a check.** Every directory key is already
   `trusted`, and the page says no more than the word.
2. **A failed peer read is not "Peer not found".** A 404 renders
   `peer_detail_not_found`, which explains announced-but-unadmitted keys, and
   anything else renders `peer_detail_error` in the danger tone. A refusal has
   its own state (`state_peer_detail_peer__refused`), told by the answer's status.
3. **The node's refusal is kept.** The peer read and the appearance write keep its
   status and its words in `AnsweredError`, the trust write in `NodeRefusal`, so each
   can be said by its remedy.
4. **"Rename" is not a rename.** The header shows `aliasOverride`, which the node
   never sets, so every peer is titled by the head of its key. The appearance
   editor takes free-text hex colours. That is a server gap (no alias write,
   CIRISServer#684) plus a client choice.

### 3b. Filed issues

| gap | issue | what it blocks |
|---|---|---|
| neither a trust word nor a look is kept for an id of today's form | CIRISClient#718 | both changes (§2.2) |
| the look is drawn nowhere | CIRISClient#718 | seeing it (§2.2, question 5) |
| `blocked` refuses nothing by default | CIRISClient#512, CIRISServer#1023 | a question in front of Block that promises more |
| the appearance route is not a rename: `alias_override` is always `null` and nothing writes it | CIRISServer#684 | the header's title (§3a, 4) |
| a check of the key | none filed for a new one; CIRISServer#683 and CIRISServer#684 say what it has to answer | question 1 |

## 4. Flow (how)

`Screen.NetworkPeerDetail` is `flow_only`: the runner reaches it by opening a
peer from `NetworkPeers`, which `nav_map` cannot express as a hop. Precondition:
an owner-bound node that has admitted at least one other key.

```yaml
expect:
  screen: NetworkPeerDetail
  visible: [card_peer_header, text_peer_detail_key_id, btn_copy_peer_key, seg_trust_state, card_section_reachability_title, card_appearance, card_section_notes_title]
  absent: [peer_detail_error, peer_detail_not_found, txt_peer_detail_banner]
```

Block asks first, and backing out writes nothing:

```yaml
do:
  - click: btn_trust_blocked
expect:
  visible: [btn_confirm_block, btn_cancel_block]
```

```yaml
do:
  - click: btn_cancel_block
expect:
  visible: [seg_trust_state]
  absent: [btn_confirm_block, txt_peer_detail_banner]
```

The look's editor opens on a press:

```yaml
do:
  - click: btn_appearance_expand
expect:
  visible: [input_appearance_icon, input_appearance_fg, input_appearance_bg, btn_save_appearance]
```

Setting a trust word and saving a look are optional on the matrix, because each
writes on the fixture node. On 0.7.8 each ends in `txt_peer_detail_banner` (§2.2).

## 5. QA plan

**Platforms.** All five. Every contract is a node route, so a bare node
exercises the whole page. The agent build adds nothing.

**Read from source and not run.** Every row of §3, and every `where:` in §2.1, is read
from the source of CIRISServer 0.7.8 and of the store it is built on (CIRISPersist
63.4.2, which keeps a key under its `urn:…` id). No use of the page on a real device is
recorded.

**Tested below the flow.** `NetworkPeerDetailFollowupsTest` (`commonTest`, over a faked
`PeerSidebandApi`) holds the rules, `NetworkPeerDetailDrawnTest` draws the page, and
`PeerWritesWireTest` asks and answers the three calls over a socket:
* The page is who, trust, reachability, the look and the notes, in this order, and
  opening it asks the node for the peer and for nothing else.
* One write at a time: a trust change requested while another is in flight is
  refused, and so is an appearance save.
* A refresh drops the last answer before it starts, one that fails leaves no old peer
  standing, and an older read never lands over a newer one.
* The page opened again is a new visit, and what came of a change of the last one is
  not said in it.
* A change that did not go through is said by its remedy, brought into sight, and
  leaves what was typed in the editor; a trust change whose word is not kept says so.
* While a change is saved the controls are off and say why.
* Peer-read classification: 404 ≠ failed.

A refused trust change that keeps its remedy is green through the seam whatever the API
client does, because the fake throws a typed refusal; what the API client itself throws
and reads is held by `PeerWritesWireTest`, over a socket.

**Not tested here.** A measured reachability and a note, which no node sends. The way to
the page from the list and from the graph (CSD-033, CSD-046).

**What this does not guarantee, every time**: that the key belongs to whom the person
thinks it does (§3.2, question 1).
