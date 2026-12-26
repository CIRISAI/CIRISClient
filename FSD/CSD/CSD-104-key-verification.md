# CSD-104 — Verify someone's key (the peer detail's short-code ceremony)

**CSD**: CSD-104 · **Standard**: CSD/3 (`CSD.md`) and CSD/5 (`FSD/CSD5.md`, §2.1) · **Origin**: the route-coverage report ("the strongest trust act the client can perform", called and uncited)
**Covers**: the existing peer detail, `Screen.NetworkPeerDetail` (`NetworkPeerDetailScreen.kt` + `NetworkPeerDetailViewModel.kt`). It is not a new card.
**Reads with**: CSD-051 (the Everyone hub that opens the peer list), CSD-033 (the peer list), CSD-050 (cites `GET /v1/federation/peers` for the circle hub), CSD-005 (People: where the ceremony should also be reachable, §2)
**Flow**: `testing/flows/drafts/csd-104-key-verification.yaml` (floor `unreleased`)

```yaml csd:stage
stage: building
owner: CIRISClient
```

**Why `building`, and why not `testable` (§3).** On a 0.5 node every contract the
screen uses is confirmed against CIRISServer source. On a 0.6 node the ceremony
is not served: `GET` and `PUT /v1/federation/peers/{key_id}/sas` are retired
(§3.1), and the screen says the node does not offer a check. The peer read, the
trust control and the appearance editor are served on both editions. On 0.5 the
three fields no route serves each name the issue that asks for them: a distinct
mismatch record and the peer list's verification state (CIRISServer#684), and the
person × person code that the People entry needs (CIRISServer#683). For node keys,
the only keys the screen is reached from today, the 0.5 node side works. For a
person's key it does not: the two sides compute their codes over different key
pairs, so two honest people would see different codes. Nothing here has run on a
0.6 node with a person at the screen; the 0.6 rows are read from source and from
one probe of the candidate wheel (§5).

## 1. Mission (why)

**Two people each read a short code off their own screen and compare them
over a channel they already trust: in person, or on a call. Each then records
whether the codes matched.** Only after that does "the key my node holds for
them" become "the key I checked with them". When the codes differ, the app
treats it as a safety event, never as a cancel. Someone may be between the two
nodes, or the key the node holds belongs to someone else.

**On a 0.6 node there is no ceremony.** The code was the Reticulum link's: the
node derived five words and six digits from the pair of keys. CIRISServer 0.6
runs on edge 47, which has no peer-link code to show, so the node retired the
read and the record of it (CIRISServer rev 17, Eric: "edge 47 has no peer-link
SAS, so there are no words to show or confirm"). The screen on 0.6 draws no code
and no answers, and says that this node does not offer a check. Nothing replaces
it today; whether something does is CIRISServer's and Eric's to say (§3.2). The
rest of this section, and every mention of the code, the answers and the Checked
line below, is a 0.5 node's.

Serves **Integrity**. What the ceremony establishes is narrow, and the screen
has to say so in words:

* **It establishes** that the Ed25519 public key my node holds under their
  `key_id` is the key their node holds for itself, and the reverse. The code is
  `ciris_edge::sas` over the *sorted* pair `(local_pub, peer_pub)` plus the
  protocol constant `ciris-edge::peer-sas::v1` (CIRISServer 0.5
  `src/federation_peers.rs`, `get_peer_sas`). So both sides derive the same five
  words and six digits exactly when they hold the same two keys.
* **It does not establish** who they are, what they may do, or how they
  behave. It confers no `trust:{job}:{version}` (CC 3.1.1, reserved), no
  `licensure:*` and no `capacity:*`. It also says nothing about the **ML-DSA-65
  half**. The code is computed over the 32-byte Ed25519 keys only, while CC
  5.3.2.4.3.1 requires a key to be hybrid. A matching code verifies the
  classical half of a hybrid key, and the screen says so
  (`network.peer_detail.sas_covers`).

**Who can see that you checked: only you.** The outcome is written as one
signed `config:*` row per peer, `federation.peer_sideband.<key_id>`
(`src/federation_peers.rs`, `store_sideband`, through `graph_config::set_config`).
Every config row is authored at `cohort_scope: self` with `witness_relation:
self` (`src/graph_config.rs`, `CONFIG_COHORT_SCOPE`). CC 3.4.5.1 requires exactly
this: *"a leaf whose content is exactly what structural invisibility protects —
`admission`, `transport` (bootstrap peers, **peer sideband**) — MUST be emitted
at `self`"*. The row does not replicate, is not directory-advertised, and is
never sent to the person you checked. The screen says so on the card, because
people who know the Signal-style ceremony expect the other side to be told.

**It can be withdrawn.** `PUT …/sas {"verified": false}` clears
`verified_at`. The config plane's latest-wins fold (CC 3.4.5.1 ¶3) makes the new
row supersede the old one. Superseding only works forward: the earlier
"verified" row stays in the record and stops being live.

**What CC does not have, so this CSD does not invent it.** No registry family
means "I compared codes with X". `config:{scope}` is the right family for a
*private* note (CC 3.1.9, "only ever about the emitting node"): the row's
subject is the node, and the peer's id appears only in the key name. A
*shareable* verification that others could weight would be a `scores`
attestation about another party. That would be consent-gated (CC 3.1.5) and
would need a family of its own. It is out of scope here, and the ask would go
to CIRISConstitution.

## 2. Surface (what)

```yaml csd:surface
surface: null
screen: NetworkPeerDetail
flow_only: true
entry: Everyone › Rules › Global Commons (the Reticulum hub, CSD-051) → the Peers tile (Screen.NetworkPeers) → a peer row, or a node in the trust graph (Screen.NetworkTrustGraph) — both call `onPeerClick(keyId)` (CIRISApp.kt, the `Screen.NetworkPeers` / `Screen.NetworkTrustGraph` arms)
exit: back to where the peer was opened, the list (`Screen.NetworkPeers`) or the trust graph (`Screen.NetworkTrustGraph`, CSD-046); `screenToSurface` keeps `layer-global-commons` lit while it is open
```

**This is the existing peer detail screen.** Nothing here adds a surface, a
screen or a view model. The peer detail reads the code
(`getFederationPeerSAS`), sets trust and edits appearance; the ceremony lives
in `NetworkPeerDetailScreen.kt` and `NetworkPeerDetailViewModel.kt` (§3a), and
its card sits directly under the header, above trust, because it is the act
that should decide trust.

**Placement: two ways in, one screen.**

* **Now: the Everyone peer list.** The peer list is
  `GET /v1/federation/peers`, the federation directory: nodes, stewards, accord
  holders, wise authorities, partners, witnesses and agents
  (`src/federation_peers.rs`, `PEER_IDENTITY_TYPES`), and, since CIRISServer#289,
  keys the node has heard announce and not admitted. For those node keys today's
  code is honest. Entry is unchanged on both editions.
* **Not offered: a person in People (CSD-005).** A person checks a *person*
  while talking to them, so the action would belong on that person's row. **It
  is not offered, on either edition.** On 0.5 the two sides cannot compute the
  same code for a person's key (§3, CIRISServer#683), so an entry there would
  send two honest people into the "they don't match" safety flow every time. On
  0.6 there is no code at all (§3.1). If either is fixed, the People row gets a
  control that sets `Screen.NetworkPeerDetail(contact.keyId)`: one line in
  `CIRISApp.kt`, no copy of this screen. On 0.6 a contact row carries a `kind`
  and no keys (CSD-005 §3.1), so whether a contact's key is one this screen can
  open is not settled either (§3.2).
* **Rejected: a Safety-tab card.** A mismatch is a safety event, and Safety is
  where a frightened person looked in the deleted grid (`CirclesNav.kt`: *"one
  place, because in an emergency…"*). But a Safety card would be a second list of the same
  directory keys the peer list already shows, under a different name. The
  mismatch result stays on this screen in the error tone until the person
  leaves, and it is recorded as an `untrusted` override that the peer list shows.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:sas_words
    use: display-only
    type: "list[string]"
    example: ["abandon", "ribbon", "gravity", "orbit", "velvet"]
    renders: "abandon · ribbon · gravity · orbit · velvet (mono)"
    tag: text_sas_words
    assert:
      matches: {text_sas_words: "^[a-z]+( · [a-z]+){4}$"}
  - ceg: x_private:sas_digits
    use: display-only
    type: string
    example: "482915"
    renders: "482 915"
    tag: text_sas_digits
    assert:
      matches: {text_sas_digits: "^[0-9]{3} [0-9]{3}$"}
  - ceg: config:{scope}
    bind: {scope: federation.peer_sideband.9f3c2a71e0b4d815}
    use: read
    type: bool
    example: true
    renders: "Checked — Yes — you checked this key on 2026-09-25 (ok tone), or: Not checked yet"
    tag: text_sas_state
  - ceg: x_private:sas_verified_at
    use: display-only
    type: timestamp
    example: "2026-09-25T18:04:11Z"
    renders: "the date on the Checked line"
    tag: text_sas_state
  - ceg: x_private:cohort_scope
    use: display-only
    type: "enum[self]"
    example: "self"
    renders: "Who can see this — Only you. This device keeps it; they are not told."
    tag: text_sas_scope
  - ceg: x_private:sas_outcome_mismatch
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "Codes did not match on 2026-09-25 — a record that outlives the screen and differs from 'never checked'. Today the node can store only verified:false, the same row a withdrawal writes, so the mismatch lives only as the result on screen plus the untrusted override."
    tag: "proposed:text_sas_state_mismatch"
    blocked_by: CIRISServer#684
  - ceg: x_private:sas_words_person
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "the same ceremony reached from a person in People, over (my identity key, their identity key)"
    tag: "proposed:btn_people_verify_key"
    blocked_by: CIRISServer#683
  - ceg: x_private:peer_list_sas_verified
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "a Checked chip on each row of the peer list, so you can see which keys you have compared without opening each one"
    tag: "proposed:chip_peer_sas_checked"
    blocked_by: CIRISServer#684
```

**The Checked line never comes from `trust`.** A directory row reads
`"trusted"` by default (`src/federation_peers.rs`, `to_peer`: *"a directory row
is an admitted key ⇒ trusted"*). So on the trust control, a key nobody has
checked looks the same as one checked in person. The Checked line is the only
place that reads a verification.

```yaml csd:states
populated: {tag: card_sas_verify, renders: "the code (text_sas_words, text_sas_digits), the Checked line, Who can see this, and the two answers btn_sas_match / btn_sas_mismatch (btn_sas_withdraw when checked)"}
empty:     {tag: sas_not_in_directory, renders: "This device has heard this key but hasn't admitted it, so there is nothing to compare yet. — the 404 PEER_SAS_UNAVAILABLE (:856-864), a fact about the KEY, in the mute tone"}
loading:   {tag: sas_loading, renders: "the progress affordance inside the card and NO sentence"}
error:     {tag: sas_error, renders: "Could not read — danger tone, glyph and border, the node's words under it; never the not-in-directory sentence, and never an unending spinner"}
```

States this screen has, each its own tag so a flow can tell them apart without
reading copy. The peer read and what came of a change to the peer are the same on
every node; the code read and the answers are 0.5 only, except the not-offered
sentence:

| state | tag | renders |
|---|---|---|
| peer not readable | `peer_detail_error` vs `peer_detail_not_found` | a failed peer read and a 404 never render the same sentence. Before the peer is asked for, the page says nothing about it |
| peer read refused | `state_peer_detail_peer__refused` | the node answered 401 or 403: `auth.not_signed_in`, `auth.session_expired` or `auth.not_the_owner`. It is an answer and is never drawn as a failed read |
| a change that did not simply go through | `txt_peer_detail_banner`, with `btn_peer_detail_banner_dismiss` | one line over the peer, brought into sight, for a trust change and an appearance save alike. It is said by remedy: a reason id the bundle has a sentence for, by that sentence (`peer.block_self`: "You can't block yourself."); 401 or 403, "Only this device's owner can change this. Sign in as the owner and try again."; `PEER_NOT_FOUND`, "This device has no record of this key, so nothing was changed."; an answered failure, "That was not saved. This is what this device says now."; no answer, "No answer came back, so it isn't known whether the change was made. This is what this device says now." After the last two the peer is read again. A trust change the device answers without keeping the word (`block.label_kept: false`, §2.1, 3) says "This device can't keep that choice for this key. This is what this device says now." An icon and a colour that were typed stay in the editor until a save goes through |
| not offered | `sas_not_on_this_node` | a bare 404 on the code read, which is a 0.6 node (the route is retired) or a 0.5 node older than 0.5.115: "This device does not offer a key check, so there is nothing to compare here." (`network.peer_detail.sas_not_offered`). The sentence names no version, because on 0.6 an upgrade does not bring the check back |
| **mismatch recorded** | `sas_result_mismatch` | danger tone, above the card, until the screen is left or a later **recorded match** supersedes it: "The codes did not match. Don't share anything private with this key. Someone may be between your devices, or this is not their key. Compare again in person, or on a call you placed yourself." It is kept apart from the last outcome (`recordedMismatch`), so a later *refused* answer, which landed nothing corrective, does not make it vanish; a withdrawal keeps it too, because withdrawing a check says nothing about the key. The sentence "This device has stopped trusting it." is its own line (`txt_peer_detail_mismatch_untrusted`) and is drawn only while the node's last answer for the key's trust is `untrusted` or `blocked`: the person can set the key trusted again from the trust control on this same screen, and the line is then not drawn |
| write refused | `sas_write_error` | the reason by remedy on EITHER step: not the owner (401/403), key not in the directory (404 `PEER_NOT_FOUND`), route absent (bare 404), failed. The trust step keeps its status and body as a `NodeRefusal` for this, like the SAS step. If a mismatch's untrust landed but its record did not, it says the untrust landed, and only while the key's trust is `untrusted` or `blocked` |
| writes in flight | the three answers, the trust control and the appearance save | one flag for every sideband write. A manual trust change, a SAS outcome and an appearance save edit the same node row, so none is offered while another is in flight, and the view model refuses a second write regardless of what the screen shows. While it is off, the trust control and the save say why ("Saving...", `mobile.settings_saving`), each on a line of its own that is drawn only then; the three answers do not (gap `answers-no-reason`) |

The two lines, which the model below leaves out (§2.1, 1):

```yaml csd5-draft
view:
  - {id: trust_saving, primitive: FieldRow, tag: txt_peer_detail_trust_saving}
  - {id: appearance_saving, primitive: FieldRow, tag: txt_peer_detail_appearance_saving}
```

**Each opening is a visit of its own** (CIRISClient#701). The page opens on nothing of
the last one: no code, no outcome, no warning, no open sheet, no line about a change,
and the editor closed. A change that is still on its way goes on, the controls are off
until it lands, and the peer is then drawn as the device answered; what came of it is
not said in a visit it does not belong to.

**A read drops the answer before it (L3).** Opening, Refresh and the read after a
change that failed each draw loading and then the new answer. A read that fails is the
page's own state (`peer_detail_error`), never a line over the old peer.

**The trust control speaks the person's language.** Its four options are the words the
peer list says (`network.peers.trust_trusted` and the other three), and their tags
carry the wire's word.

**For a person no word is offered, only blocking.** The server keeps no word for an id that holds a colon, as a person's
does, and answers `trusted` for it though nobody chose that. So for such a peer the control is not drawn, the header says
"unknown" and never "trusted" (`LocalPeerState.shownTrust`), and the page offers Block… or Unblock…, which open CSD-152's
panel, on a device that names `peer:block`. For any other peer on such a device the control's Blocked opens the same panel,
and so does another word while the device refuses them, since any other word lifts the block. A device without the word
keeps the mark it had, and the old sheet, which says that it stops nothing.

**A mismatch is not a cancel.** Each answer has its own button and result.
`btn_sas_mismatch` uses the danger fill. Confirming a mismatch first writes
`trust: untrusted`, then `verified: false`. The protective write goes first so
that, if only one lands, it is that one. **On a peer the owner has already
BLOCKED there is no protective write**: `untrusted` is the weaker state, so a
mismatch writes only `verified: false` and leaves the block alone. The danger
result then stays up.

**The confirm sheets in front of the three answers and Block stay.** CC's table
answers the confirm question only for a peer's first sideband row (`attest` at
`self`, one step). Every later write is a `supersede`, whose cell
(`by_scope_change`) the table does not yet decide for a row at the same scope
(§3.2, question 2). The model writes `attest` so the gate can walk it, and the
sheets the code draws (`SasOutcomeSheet`, and the `AlertDialog` before Block) are
the card's rule until Eric and CIRISConstitution rule (§3.2, question 4). They
are not declared as gaps.

### 2.1 The screen as a function of its inputs (CSD/5)

The three blocks below are the peer detail as a function of two reads (the
peer, and the code with its recorded outcome) and of what the person has typed,
opened and answered. `packaging/check_csd5.py` walks every state they allow and
checks the thirteen laws in each (`FSD/CSD5.md`); the same model is
`formal/csd5/CSD104.tla`. The card has no surface id, so the flow id
`peer_detail` stands in for it in every tag.

**The model follows the card; the code gaps (§2.2) name what the code does
today.** Where the two differ, the block is written as the card says and the
difference is a `csd:code_gaps` entry. The model does not state a behaviour the
code lacks, except where a fix lands in the same commit as the card, and does not
drop one the code has without saying so below.

**Both editions at once.** The code read has four possible outcomes: the code
(0.5), a key outside the directory (0.5), a bare 404 (0.6, where the route is
retired, and a 0.5 node older than 0.5.115), and nothing readable. The peer read
has three answers (found, not found, refused) and nothing readable. No read here
is asked of the conformance document: nothing on this screen changes shape between
editions (§3), so the node's own answer decides, and the card gates on no
`edition` member and on no version string.

**The three writes of the ceremony and the two others put the same row.** Each
`PUT` lands one signed `config:*` sideband row at `self`: the first write for a
peer is an `attest` on `config:{scope}`, and each later one a `supersede` of it on
the same leaf (CIRISServer `src/graph_config.rs`, module doc). The block writes the
`attest`, because CC's `supersede` cell for this family reads `by_scope_change`,
which the gate takes as its boolean (`true`) until a card can say the scope of the
row it replaces (`FSD/CSD5.md` §4). Whether a supersede at the same scope is one
step is open (§3.2, question 2); the sheets the code draws stay meanwhile (§2).

```yaml csd:inputs
context: []
local:
  appearance_open: {type: bool}
  icon:  {type: text, lives_while: appearance_open}
  fg:    {type: text, lives_while: appearance_open}
  bg:    {type: text, lives_while: appearance_open}
  outcome_error: {type: enum, values: [none, refused, failed]}
  mismatch: {type: bool}
  banner:   {type: bool}
reads:
  peer:
    of: []
    via: {verb: GET, path: "/v1/federation/peers/{key_id}"}
    carries:
      kind:  {type: enum, values: [found, not_found, refused]}
      trust: {type: enum, values: [trusted, untrusted, blocked, unknown]}
      # The server can keep a word this person chooses for the peer: not for an id that holds a colon, as every person's does.
      kept:  {type: bool}
    where:
      - "peer.kind = found or (peer.trust = trusted and not peer.kept)"
  sas:
    of: []
    via: {verb: GET, path: "/v1/federation/peers/{key_id}/sas"}
    carries:
      kind:     {type: enum, values: [ready, not_in_directory, not_mounted]}
      verified: {type: bool}
    where:
      - "sas.kind = ready or not sas.verified"
writes:
  record_match:    {sends: [], row: {family: "config:{scope}", verb: attest, scope: self}, confirm: false, observed_by: sas.verified}
  record_mismatch: {sends: [], row: {family: "config:{scope}", verb: attest, scope: self}, confirm: false, observed_by: sas.verified}
  record_withdraw: {sends: [], row: {family: "config:{scope}", verb: attest, scope: self}, confirm: false, observed_by: sas.verified}
  set_trust:       {via: {verb: PUT, path: "/v1/federation/peers/{key_id}/trust"}, sends: [], row: {family: "config:{scope}", verb: attest, scope: self}, confirm: false, observed_by: peer.trust}
  save_appearance: {via: {verb: PUT, path: "/v1/federation/peers/{key_id}/appearance"}, sends: [icon, fg, bg], row: {family: "config:{scope}", verb: attest, scope: self}, confirm: false, observed_by: peer}
defs:
  body:  "peer = ok and peer.kind = found"
  ready: "peer = ok and peer.kind = found and sas = ok and sas.kind = ready"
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
  - {id: sas_verify, primitive: CardShell, present: body, was: card_sas_verify}
  - id: sas
    primitive: StateBlock
    of: sas
    present: body
    states:
      loading:          "sas = pending"
      error:            "sas = failed"
      not_on_this_node: "sas = ok and sas.kind = not_mounted"
      empty:            "sas = ok and sas.kind = not_in_directory"
      populated:        "sas = ok and sas.kind = ready"
    was: {loading: sas_loading, error: sas_error, not_on_this_node: sas_not_on_this_node, empty: sas_not_in_directory, populated: text_sas_words}
  - {id: words, primitive: FieldRow, of: sas, present: ready, was: text_sas_words}
  - {id: digits, primitive: FieldRow, of: sas, present: ready, was: text_sas_digits}
  - {id: checked, primitive: FieldRow, of: sas, present: ready, was: text_sas_state}
  - {id: scope, primitive: FieldRow, of: sas, present: ready, was: text_sas_scope}
  - {id: mismatch_result, primitive: FieldRow, present: "body and mismatch", was: sas_result_mismatch}
  - {id: mismatch_untrusted, primitive: FieldRow, of: peer, present: "body and mismatch and peer.trust in [untrusted, blocked]"}
  - {id: write_error, primitive: FieldRow, present: "body and outcome_error != none", was: sas_write_error}
  - {id: trust_section, primitive: CardShell, present: body, was: "card_section_$titleKey"}
  - {id: trust_now, primitive: FieldRow, of: peer, present: "body and peer.kept", was: seg_trust_state}
  # No word is kept: only whether this device refuses them is said, and only blocking is offered (CSD-152).
  - {id: blocked, primitive: FieldRow, of: peer, present: "body and not peer.kept and peer.trust = blocked"}
  - {id: appearance, primitive: CardShell, present: body, was: card_appearance}
  - {id: icon, primitive: Field, var: icon, present: "body and appearance_open", was: input_appearance_icon}
  - {id: fg, primitive: Field, var: fg, present: "body and appearance_open", was: input_appearance_fg}
  - {id: bg, primitive: Field, var: bg, present: "body and appearance_open", was: input_appearance_bg}
  - {id: banner, primitive: FieldRow, present: "body and banner"}
```

```yaml csd:acts
acts:
  - {id: refresh, enabled: "peer != pending", reason: mobile.state_loading, slots: [reason], was: {root: btn_federation_peer_detail_refresh, reason: btn_federation_peer_detail_refresh__reason},
     effect: [{set: {banner: false}}, {ask: peer}, {ask: sas}]}
  - {id: copy_key, present: body, was: btn_copy_peer_key, effect: []}
  - id: sas_match
    present: ready
    was: btn_sas_match
    effect:
      - issue: record_match
        on_ok:      [{set: {outcome_error: none, mismatch: false}}, {ask: sas}]
        on_refused: [{set: {outcome_error: refused}}, {ask: sas}]
        on_fail:    [{set: {outcome_error: failed}}, {ask: sas}]
  - id: sas_mismatch
    present: ready
    was: btn_sas_mismatch
    effect:
      - issue: record_mismatch
        on_ok:      [{set: {outcome_error: none, mismatch: true}}, {ask: sas}]
        on_refused: [{set: {outcome_error: refused}}, {ask: sas}]
        on_fail:    [{set: {outcome_error: failed}}, {ask: sas}]
  - id: sas_withdraw
    present: "ready and sas.verified"
    was: btn_sas_withdraw
    effect:
      - issue: record_withdraw
        on_ok:      [{set: {outcome_error: none}}, {ask: sas}]
        on_refused: [{set: {outcome_error: refused}}, {ask: sas}]
        on_fail:    [{set: {outcome_error: failed}}, {ask: sas}]
  # CSD-152's panel, where the device names `peer:block`. It sends nothing.
  - {id: block, present: "body and not peer.kept", effect: [{leave: true}]}
  - id: trust_set
    per: option
    present: "body and peer.kept"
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

1. **Time.** Each of the five sideband writes is modelled as instant. In the code
   one flag runs for all of them; the controls are off while it is set, the trust
   control and the save with a line that says why (§2) and the three answers without
   one (gap `answers-no-reason`), and the view model refuses a second write whatever
   the screen shows.
2. **A mismatch is two PUTs, in order.** `trust: untrusted`, then
   `verified: false`; on a peer already BLOCKED, only the second. The run stops at
   the first refusal and says what landed (the partial sentence). The model has
   one write, `record_mismatch`, and the same refusal and failure branches. The
   run is unit-tested (`NetworkPeerDetailSasTest`), not walked.
3. **What a write's answer says.** A 200 that names `block.label_kept: false`
   (0.7.8, a person's id) changed whether the peer is refused and kept no label,
   and the banner says so, where the model's `on_ok` only takes the banner away.
   After a trust write the screen replaces the peer with the node's answer, so the
   selected trust is what the device has. The model keeps the trust the read carried.
4. **Which remedy.** A refused answer is drawn by remedy (its own reason, owner,
   key, route, failed); the model keeps `refused` and `failed` apart and not the
   sentences (§2). `refused` is the owner's and the key's, and reads nothing again; a
   400 says that nothing was saved and is drawn as `failed` (§3.1).
5. **Order of the two reads.** The code asks the code read when the peer read
   ends; the model asks both at the press, and a person sees a progress affordance
   until the second answers either way.
6. **What is untagged or has no node source today:** the canonical mark, the
   alias, the Notes card (the node sends `notes: null`) and the Reachability card
   (`reachability: null` on 0.5 and 0.6, so its per-medium rows
   `text_reachability_<medium>` are never drawn from a node today), and the appearance
   fields' starting values (a text is blank or filled).
7. **The shared error banner.** `ErrorBanner` is drawn from
   `ui/screens/federation/ErrorBanner.kt` (`banner_federation_error`, `btn_dismiss_error`),
   not from a file this card names. This screen hands it the derived tags, so
   `banner` and `banner_dismiss` have those only.

**Tags the model does not name, and why.**

| tag | where | why it is not in `was:` |
|---|---|---|
| `sheet_sas_match`, `sas_match_note`, `btn_sas_match_confirm`, `btn_sas_match_cancel`, `sas_match_fact_1..3`, and the same eight each for `sas_mismatch` and `sas_withdraw` | `SasOutcomeSheet`, a `ConfirmSheet` whose `tagPrefix` is a local value | the sheets stay (§2); the gate reads a `tagPrefix` only as a literal at the call |
| `btn_confirm_block`, `btn_cancel_block` | the `AlertDialog` before Block | stays (§2); built outside the primitives |
| `card_section_<title>` for Reachability and Notes, `text_reachability_<medium>` | the two sections of item 6 | not modelled; one of the three section tags is under `trust_section` |

### 2.2 On a 0.6 node, and every gap

**What the screen is on 0.6** (edition 2, CIRISServer `eb88049b`, read from
source; the code read and its record were also probed on the candidate wheel and
answered a bare 404, 2026-12-04): the header, the trust control and the
appearance editor work as on 0.5. The "Check this key with them" card draws its
title and the not-offered sentence, no code, no Checked line and no answers. The
model reaches this as `sas = ok` with `kind = not_mounted`, and `ready` is never
true. A bare 404 is how both editions say "not here"; the sentence is the same
for both.

**Why no read of `edition`.** The only difference between editions on this screen
is the code read, and the node answers it. A client that asked `edition` first
would send nothing to a route it knows is retired, which is a saving and not a
different screen. Left open (§3.2, question 3).

```yaml csd:code_gaps
- id: answers-no-reason
  card: 'while a sideband write is in flight the three answers are off and a sentence says why ("Saving…", mobile.settings_saving), drawn only then (CSD/5 L5)'
  code: 'the answers are disabled while the flag is set, and a progress bar is the only sign'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkPeerDetailScreen.kt
  open_until: 'txt_peer_detail_answers_saving'
- id: look-not-kept-for-a-persons-id
  card: 'an icon and a colour chosen for a peer are kept'
  code: 'for an id that holds a `:` the server cannot name the config row and answers PUT /v1/federation/peers/{key_id}/appearance with 500 (src/federation_peers.rs store_sideband at 0.7.8), so the page says "That was not saved. This is what this device says now." and keeps what was typed'
  issue: 'CIRISClient#718'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/NetworkPeerDetailScreen.kt
  open_while: 'onSaveAppearance|saveAppearance'
  blocked_on: 'CIRISServer: the look of a peer whose id holds a colon has no place to be kept'
```

## 3. Contracts (who)

All node-owned, all on the node URL (`LOCAL_NODE_URL`, loopback), none proxied by
an agent. 0.5 rows are CIRISServer 0.5.254 (`src/federation_peers.rs`, read from
source); 0.6 rows are CIRISServer `eb88049b` (the same file, read from source),
with the one probe noted. Handler names stand for line numbers, which differ
between trees.

| value | endpoint | 0.5 (no `edition` member) | 0.6 (`edition` 2) |
|---|---|---|---|
| one peer | `GET /v1/federation/peers/{key_id}` | live. `{peer, reachability:null}`; a miss is `404 {"error":"peer not found"}` with no id, and that includes an announced key the list shows, because `lookup_public_key` misses it. `get_peer` | **same shape.** `peer` is `{key_id, pubkey_ed25519_base64, pubkey_ml_dsa_65_base64?, canonical, trust, first_seen, appearance, alias_override:null, notes:null, last_seen}`; `reachability` is `null`. Reached through the operator gate (§3.1). `key_id` is the `urn:…ckt:sha-256:<b64url43>` form; a short form shown to a person strips the prefix first (`keyLabel`) |
| the peer list | `GET /v1/federation/peers` | live, `{peers:[…], total}`; this screen is opened from it (CSD-033) | **same shape**, the operator gate, and `last_seen` set only on announced rows |
| the code + recorded outcome | `GET /v1/federation/peers/{key_id}/sas` | live since 0.5.115 (CIRISServer#261). `{data:{key_id, words[5], digits, verified, verified_at}}`. Unauthenticated: the code is a pure function of two public keys, so reading it proves nothing, and the security is the human comparison. A directory miss is `404 {"error":"PEER_SAS_UNAVAILABLE", key_id, detail}`. `get_peer_sas` | **retired** (CIRISServer rev 17: "edge 47 has no peer-link SAS"). Observed on the candidate wheel as a bare 404, empty body. The screen is `sas_not_on_this_node` |
| record the outcome | `PUT /v1/federation/peers/{key_id}/sas` `{"verified": bool}` | live. `{data:{key_id, verified, verified_at}}`. Needs the owner session (SYSTEM_ADMIN + FullAccess) on an owner-bound node, else `401`/`403`; `404 PEER_NOT_FOUND` for a directory miss. `set_peer_sas` | **retired** with the read, since it recorded a check of words the node can no longer show. Observed as a bare 404. Never sent: the buttons are drawn only when the read is `ready` |
| stop trusting after a mismatch, and every manual trust change | `PUT /v1/federation/peers/{key_id}/trust` `{"trust": "trusted"\|"untrusted"\|"blocked"\|"unknown"}` | live, owner gates as above. `{data: <peer>}` | **same shape**, same gates (§3.1). `set_peer_trust` |
| appearance | `PUT /v1/federation/peers/{key_id}/appearance` `{"appearance": {icon?, fg_color?, bg_color?}}` | live. `{data: <peer>}`. **Not a rename**: `alias_override` is always `None` and no route writes it (CIRISServer#684) | **same**, same gates. `set_peer_appearance` |
| **a distinct mismatch record** | `PUT …/sas` | **missing.** `verified:false` is the only other value, so a mismatch, a withdrawal and "never checked" read the same. CIRISServer#684 | moot: the route is retired |
| **the person pair** | `GET …/sas` | **wrong for people.** `local_pub` is the NODE's signer. A contact is a *person's* identity key, and a chat pairs `owner.key_id` with the contact (`src/contacts_chat.rs`). A computes `sas(node_A, person_B)` and B computes `sas(node_B, person_A)`: different pairs, so the codes never match. CIRISServer#683 | moot: the route is retired |
| verification on the peer list | `GET /v1/federation/peers` | **missing.** `LocalPeerState` has no `sas_verified`, so the list cannot say which keys you have checked without one request per row. CIRISServer#684 | moot |

### 3.1 Who may call, and every refusal (0.6, read from source; 0.5.254 has the same gates)

The two reads (the peer and the list) are behind `operator_gate::require_operator`:
the node's own host (loopback) or an owner session. The client's node URL is
loopback, so on a phone or desktop running its own node the reads pass without a
session; a remote node URL needs the owner's session. The `PUT`s (three on 0.5, two on 0.6) need the
owner-bound floor first, then the owner session (`SYSTEM_ADMIN` and `FullAccess`),
then the peer, then the body. On 0.6 none of these refusals carries a `reason_id`; each is
`{"error": <sentence or token>}`. At 0.7.8 a trust change's own refusals carry one
(`peer.block_self`, `peer.block_malformed`, `peer.block_store_unavailable`,
`peer.trust_malformed`; `src/peer_block.rs`), and the bundle has a sentence for each.

| call | status | `error` | what the screen does |
|---|---|---|---|
| any of these calls | `401` | `missing bearer session token` | the peer read: refused (`state_peer_detail_peer__refused`); a write: "Only this device's owner can change this. Sign in as the owner and try again." |
| any of these calls | `401` | `invalid or expired session` | the same |
| any of these calls | `403` | `federation peer sideband writes require the owner (SYSTEM_ADMIN) role` | the same |
| the `PUT`s | `403` | `this node has no responsible party (owner-binding) — peer sideband writes refused (CC 3.2 / CC 1.13.5). Claim ownership first via POST /v1/setup/root.` | a write: not the owner. The node's sentence names a route; the screen shows its own words, not that one |
| any of these calls | `503` | `store: <cause>`, or the node's own-identity sentence | a failed read; a trust change that is not known, because it is several steps on the device; an appearance save that was not saved. The peer is read again after either |
| `GET` one peer, `PUT`s | `404` | `peer not found` on the read; `PEER_NOT_FOUND` with `key_id` and `detail` on the writes | the read: not found (`peer_detail_not_found`). A write: the key is not in the directory |
| `PUT` trust | `400` | `bad request: <cause>`, or `trust must be one of trusted\|untrusted\|blocked\|unknown: got "<x>"` | "That was not saved.", and the peer read again; the screen sends only the four values |
| `PUT` appearance | `400` | `bad request: <cause>` (unknown members are refused) | the same |
| `PUT`s | `500` | `sideband: <cause>`, or `sideband serialization failed` | as a `503` |

A refusal without an id, or with one the bundle has no sentence for, is said by the
screen's own sentences, by remedy (not the owner, key not in the directory, not saved,
not known). They are in §3.4. What was thrown is never drawn: it names the key and the
status, and goes to the log.

### 3.2 Open questions

1. **Does anything replace the check on 0.6?** The server retired the code and its
   record because edge 47 has no peer-link code. A person today has no way to
   compare keys on 0.6. Decides: Eric, CIRISServer.
2. **A supersede of a `config:{scope}` row at the same scope.** The node writes the
   first row for a peer as an `attest` and every later one as a `supersede` on the
   same leaf. The card writes the `attest` and one step. CC's `supersede` cell is
   `by_scope_change`, which a card cannot yet say. Decides: CIRISConstitution.
3. **Skip the request on edition 2.** The client could read `edition` once and not
   ask a retired route. Not needed for correctness. Decides: Eric.
4. **Confirm the answers and Block?** Both were designed confirmed; CC's table says
   the row they put does not need it (§2). Decides: Eric, then CIRISConstitution if
   a cell is wanted.
5. **Is `config:{scope}` the right family for a key named after a peer?** The row's
   second segment is the config key `federation.peer_sideband.<key_id>`, not a
   scope. Decides: CIRISConstitution.
6. **A contact's key on 0.6.** A 0.6 contact row carries `kind` and no keys. Whether
   a contact's key is an entry this screen can open is read from nothing yet.
   Decides: CIRISServer.

### 3.3 What each call reads or writes

| route | CC cell (family, verb, scope, confirm) | what the server source says it does |
|---|---|---|
| `GET /v1/federation/peers/{key_id}` | a read; no cell | reads the directory (`lookup_public_key`) and the peer's sideband row; writes nothing |
| `GET /v1/federation/peers` | a read; no cell | reads the directory across the peer identity types, the announced list and every sideband row; writes nothing |
| `GET …/sas` (0.5) | a read; no cell | reads two public keys and the sideband row; writes nothing |
| `PUT …/sas` (0.5) | `config:{scope}`: first row `attest` at `self`, confirm false; later rows `supersede`, confirm undecided (`by_scope_change`, §3.2 question 2) | puts one `config:federation.peer_sideband.<key_id>:v1` row at `cohort_scope: self` (`store_sideband`, `graph_config::set_config`, `ConfigScope::Local`): first write `scores`, each later write `supersedes` the newest row on the leaf |
| `PUT …/trust` | the same | the same row, with `trust` set |
| `PUT …/appearance` | the same | the same row, with `appearance` set |

The three `PUT`s read the sideband row and write it back whole, so one write cannot
clobber a sibling field, and two at once can still lose one: the single write flag
(§2) is the client's half of that.

### 3.4 The sentences this page says of a refusal or a missing check

| key | English |
|---|---|
| `network.peer_detail.sas_not_offered` | This device does not offer a key check, so there is nothing to compare here. |
| `network.peer_detail.sas_mismatch_advice` | Don't share anything private with this key. Someone may be between your devices, or this is not their key. Compare again in person, or on a call you placed yourself. |
| `network.peer_detail.sas_mismatch_untrusted` | This device has stopped trusting it. |
| `network.peer_detail.write_not_owner` | Only this device's owner can change this. Sign in as the owner and try again. |
| `network.peer_detail.write_not_in_directory` | This device has no record of this key, so nothing was changed. |
| `network.peer_detail.write_failed` | That was not saved. This is what this device says now. |
| `network.peer_detail.write_no_answer` | No answer came back, so it isn't known whether the change was made. This is what this device says now. |
| `network.peer_detail.label_not_kept` | This device can't keep that choice for this key. This is what this device says now. |

Who may not see the peer at all is told by the sentences every page shares
(`auth.not_signed_in`, `auth.session_expired`, `auth.not_the_owner`).
`mobile.settings_saving` and `mobile.state_loading` are the two reasons.

### 3a. What the screen holds to, and gaps

1. **The ceremony finishes.** The card has "They match" / "They don't match" /
   "Withdraw my check". `PUT …/sas` records the answer behind its confirm sheet (§2),
   with the node's own sideband at `self` as the only thing it changes.
2. **A recorded verification is visible.** `FederationPeerSASResponse` decodes
   `verified` / `verified_at`, which the node sends, and the Checked line reads
   them.
3. **The instructions never equate trust with verification.** Every directory
   key is already `trusted`, and trust is not verification. The screen uses
   `sas_ceremony_instructions`.
4. **A failed code read is classified, never a spinner.** `sasReadFailureOf`:
   not in the directory, route absent, or failed. Each has its own tag.
5. **A failed peer read is not "Peer not found".** A 404 renders
   `peer_detail_not_found`, which explains announced-but-unadmitted keys, and
   anything else renders `peer_detail_error` in the danger tone. A refusal has
   its own state (`state_peer_detail_peer__refused`), told by the answer's status.
6. **The node's refusal is kept.** `getFederationPeerSAS` throws `NodeRefusal`, so
   `PEER_SAS_UNAVAILABLE` is distinct from a missing route; the peer read and the
   appearance write keep theirs in `AnsweredError`.
7. **The API client's federation header lists the routes.** `peers/{key_id}/sas`,
   `/trust`, `/appearance`, `identity`, `metrics`, `content` and `events` are
   served on 0.5 since 0.5.115 (CIRISServer#261). On 0.6 `identity` and `metrics`
   come back with 0.5's shape (`federation_surface.rs`, rev 22); the code read,
   `content` and `events` are not served, and the last two belong to other cards.
   The comment names only what is still missing (#683, #684): a comment that calls a
   served route absent is how a called route ends up with no card.
8. **"Rename" is not a rename.** The header shows `aliasOverride`, which the node
   never sets, so every peer is titled by the head of its key. The appearance
   editor takes free-text hex colours. That is a server gap (no alias write,
   CIRISServer#684) plus a client choice. Neither belongs to the ceremony.

### 3b. Filed issues

| gap | issue | what it blocks |
|---|---|---|
| **A** — a SAS mismatch has no record of its own. `PUT …/sas` takes `{verified: bool}`, and `false` is what both a withdrawal and a failed comparison write. Without it the client writes `trust:untrusted` + `verified:false`, and the mismatch survives only as the trust override. | CIRISServer#684 | `text_sas_state_mismatch` (0.5) |
| **B** — a person's code is derived over node × person. `get_peer_sas` takes `local_pub` from the node's signer, while a chat pairs `owner.key_id` with the contact (`src/contacts_chat.rs`), so two people never see the same code. | CIRISServer#683 | the People entry (`btn_people_verify_key`) (0.5) |
| **C** — `LocalPeerState` has no `sas_verified` / `sas_verified_at`, though the sideband row holds them and `to_peer` already overlays trust and appearance from it. | CIRISServer#684 | `chip_peer_sas_checked` (0.5) |
| the appearance route is not a rename: `alias_override` is always `None` and nothing writes it | CIRISServer#684 | the header's title (§3a.8) |
| 0.6: the code and its record are retired | none filed; question 1 | any check on 0.6 |

## 4. Flow (how)

`Screen.NetworkPeerDetail` is `flow_only`: the runner reaches it by opening a
peer from `NetworkPeers`, which `nav_map` cannot express as a hop. Precondition:
an owner-bound node that has admitted at least one other key.

**On a 0.5 node:**

```yaml
expect:
  screen: NetworkPeerDetail
  visible: [card_sas_verify, text_sas_words, text_sas_digits, text_sas_state, text_sas_scope, btn_sas_match, btn_sas_mismatch]
  matches: {text_sas_digits: "^[0-9]{3} [0-9]{3}$"}
```

**On a 0.6 node** the card draws its title and the not-offered sentence and
nothing to press:

```yaml
expect:
  screen: NetworkPeerDetail
  visible: [card_sas_verify, sas_not_on_this_node]
  absent: [text_sas_words, text_sas_digits, btn_sas_match, btn_sas_mismatch, btn_sas_withdraw]
```

"They don't match" is its own answer, never a cancel. It opens its own sheet, and
cancelling the sheet writes nothing and leaves the ceremony as it was.

```yaml
do:
  - click: btn_sas_mismatch
expect:
  visible: [sheet_sas_mismatch, sas_mismatch_fact_1, sas_mismatch_fact_2, sas_mismatch_fact_3, btn_sas_mismatch_confirm]
  absent: [sheet_sas_match]
```

```yaml
do:
  - click: btn_sas_mismatch_cancel
expect:
  absent: [sheet_sas_mismatch, sas_result_mismatch]
  visible: [btn_sas_mismatch]
```

Confirming it is optional on the matrix, because it writes a trust override on
the fixture node. It shows `sas_result_mismatch`, and `text_sas_state` reads
"Not checked yet".

## 5. QA plan

**Platforms.** All five. Every contract is a node route, so a bare node
exercises the whole screen. The agent build adds nothing.

**Observed on a node, and read from source.** Observed: on the 0.6 candidate wheel
(server `25e82372`, 2026-12-04) `GET` and `PUT /v1/federation/peers/{id}/sas` each
answer a bare 404; `GET /v1/federation/conformance` answers `"edition": 2`. Read from
source and not run: every other 0.6 row (the peer read, the three writes and their
refusals), the 0.5.254 rows, and every `where:` in §2.1. No person has used this
screen on a 0.6 node.

**Tested in `commonTest` (`NetworkPeerDetailSasTest`, 14 tests, and
`NetworkPeerDetailFollowupsTest`, over a faked `PeerSidebandApi`)**, with the page
itself in `NetworkPeerDetailDrawnTest` and the two changes over a socket in
`PeerWritesWireTest`:
* The outcome → writes table. Match writes `verified:true` only. Mismatch
  writes `trust:untrusted` and then `verified:false`, except on a BLOCKED peer,
  where it writes `verified:false` alone. Withdraw writes `verified:false`
  only. Mismatch ≠ withdraw.
* The mismatch warning: set by a recorded mismatch, kept through a refused
  answer and through a withdrawal, cleared only by a recorded match.
* One write at a time: a manual trust change requested while a mismatch's
  untrust is in flight is refused, and an answer cannot be opened while a
  manual trust write is in flight.
* A refresh drops the last answer before it starts, one that fails leaves no old peer
  standing, and an older read never lands over a newer one.
* The page opened again is a new visit, and what came of a change of the last one is
  not said in it.
* A change that did not go through is said by its remedy, brought into sight, and
  leaves what was typed in the editor; a trust change whose word is not kept says so.
* While a change is saved the controls are off and say why.
* The run: all writes landed means recorded. The first refusal stops it and is
  reported with what already landed. A refusal is never shown as recorded.
* Read classification: 404 `PEER_SAS_UNAVAILABLE` → not in the directory;
  bare 404 → route absent; anything else → failed.
* Write classification by remedy: 401/403 → owner, 404 `PEER_NOT_FOUND` →
  key, bare 404 → route.
* Peer-read classification: 404 ≠ failed.
* The decode of the node's real `…/sas` and PUT bodies.

**Negative-tested**: with three planted defects (a mismatch that writes what a
withdrawal writes, every 404 read as failed, and a refused write swallowed),
5 of 14 go red. A refused trust step that keeps its remedy is green through the
seam whatever the API client does, because the fake throws a typed refusal; what the
API client itself throws and reads is held by `PeerWritesWireTest`, over a socket.

**Not tested here.**
* That two real nodes derive the same code. That property belongs to
  CIRISServer and CIRISEdge (`peer_sas` is test-proven byte-identical upstream),
  and the matrix has one node.
* The QR variant. Scanning the other side's code removes the reading aloud and
  the transcription errors that come with it, which makes it the obvious next
  step. It waits for the QR primitives (#99, unmerged), and nothing here
  depends on them.
* The People entry, which is blocked on CIRISServer#683 (0.5) and has no code to
  show on 0.6.

**What this does not guarantee, every time**: that the person on the call is
who you think they are (the ceremony moves trust onto the channel you compared
over), that the ML-DSA-65 half matches, or that anyone else learns you
checked.
