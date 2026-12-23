# CSD-125 — Grants (access to one thing, from its owner, and never passed on)

**CSD**: CSD-125 · **Standard**: CSD/3 (`CIRISClient/CSD.md`) + CSD/4 (`CIRISServer/FSD/CSD4.md`, catalogue entry T18, `csd:tests` in §3a); a CSD5 draft in §6, walked by `check_csd5_drafts.py` · **Origin**: the registry fold, FSD-005
**Flow**: unwritten
**Reads with**: CSD-124 (a `grant`-scoped delegate issues on the owner's behalf), CSD-053/054 (consent, the person's own grants over their data), CSD-107 (file custody; its `access[]` is a door to this list), CSD-007 (`not_granted` on a drive row), `COMMON_CARDS_ANALYSIS.md` (KEEP)
**Vendored from**: CIRISRegistry `FSD/CSD/CSD-125-grants.md`, branch `fold/org-as-affiliation`, commit `14fbcd0`. **Sections 1 to 5 are the vendored card.** Changes to them here are mechanical only: this line, `registry_sha256` re-pinned from `d58715660…` (CC rc12) to this repo's vendored rc6 registry (the re-pin step moves it with the registry; on 2026-12-22 the hash in the card is the vendored registry's, which says `1.0-rc24`), and the `csd:surface` fence relabelled plain `yaml` because the checker refuses a `proposed:` screen (CSD-108's precedent). Also: the one `csd:shows` row for `key_grant:{axis}` moved, unchanged, into the plain `yaml` block after it, because the pinned rc6 registry does not carry that family; the `csd:tests` fence relabelled plain `yaml` until CIRISServer's `requirements.yaml` carries this card (`evidence/blocked_upstream.tsv`). **Section 6 is not vendored.** It was written in CIRISClient on 2026-12-22: a CSD/5 draft of this page, with its own `csd:model` and `csd:code_gaps` blocks. It is not in CIRISRegistry's copy and is proposed to CIRISRegistry, the card's owner. The clause of the header line above that names the draft was added with it. Where section 6 differs from sections 1 to 5 it says so (6.6) and leaves them as vendored.

```yaml csd:stage
stage: envisioned
owner: CIRISRegistry
```

## 1. Mission (why)

**The owner or steward of a thing — a sealed file, a stream, a community epoch
— can grant a named recipient access to it, for a window, see every grant that
is live over what they own, and see what a recipient holds; and nobody who
received a grant can pass it on.** Serves **Contextual Integrity**, on
CC 2.4.1.2.1: "a grant is non-transferable by default … an onward grant is a
new grant issued by the asset's owner or steward, or by a holder of a
`grant`-scoped delegation from them, never a forwarded one", and "possession of
the data-encryption key is not issuance authority."

**Two wire shapes, one card.** A key wrap is `key_grant:{axis}:v1`, one scores
row per recipient (CC 3.3.2; persist, CIRISPersist#989), `{axis}` ∈ content |
epoch | stream, sealer-only, never withdrawn
(forward secrecy is by rotation). A consent grant is `consent:scope:{kind}` over
a person's data. Both answer "who may reach this thing", both are leaves of the
authority tree, and the card renders them in the same rows. **A metered
resource grant is not a grant on this card.** CIRIS sells nothing that would be
metered and CC names no such family, so the card carries no CIRISBilling row.

**A grant is never withdrawn and the card never offers it.** CC 3.1.3: a
`withdraws` naming a `key_grant` row is refused. Ending access is rotation: a
new epoch, a new DEK, and the recipient is not in the new wrap set. The card's
"end access" is therefore "rotate and exclude", and it says so.

**A grant ends with its record.** When the affiliation that owns or stewards the
asset is dissolved (the `withdraws` of its record, CC 4.4.3.2.8 "Succession and dissolution"),
every grant over its assets ends with it, the DEK rotates no more, and no new grant is
issued; what a recipient already fetched stays theirs, which is the same sentence the
end-access confirm already says. `blocked_by: CIRISPersist#1143` (`CLM-affiliation-dissolution`).

**A grant is judged at its signed instant.** Persist v60 judges a `key_grant`
row's sealer chain, and a `grant`-scoped delegate's chain, at the row's
`asserted_at`, so a sealer whose delegation later lapses does not
un-seal what was sealed; a row signed more than 72 h ago whose chain no longer
stands at receipt is `asserted_at_stale`.

## 2. Surface (what)

```yaml
# csd:surface once the screen is declared in CIRISApp.kt
surface: proposed:grants
screen: proposed:Grants
```

Placement: My things › Files (grants over my content) and Communities and
Businesses › Rules (grants over the affiliation's assets). The same screen, two
scopes. (Proposed on the grid; to be re-placed by CSD-149 §2.7 when built.)

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:recipient_key_id
    use: emit
    type: string
    example: "wa-peer-4a19c2"
    renders: "'To' — the recipient's identity occurrence; picked from contacts or the roster, never typed as an email"
    tag: "proposed:input_grant_recipient"
  - ceg: x_private:asset
    use: emit
    type: string
    example: "at_rest_sha256:5ef9e607…"
    renders: "'What' — the thing, named by the identity on its axis (the blob digest, the community + epoch, the stream id)"
    tag: "proposed:txt_grant_asset_*"
  - ceg: x_private:issued_by
    use: display-only
    type: string
    example: "wa-self-88b1"
    renders: "'Granted by' — the sealer; 'under a grant-scoped delegation from {owner}' when the issuer is a delegate (CSD-124; CIRISPersist#1033 admits it)"
    tag: "proposed:txt_grant_issued_by_*"
  - ceg: x_private:key_validity_window
    use: emit
    type: timestamp
    example: "2026-12-31T00:00:00Z"
    renders: "'Until' — optional; a grant past its window opens nothing and the row says 'expired'"
    tag: "proposed:input_grant_until"
  - ceg: x_private:wrap_algorithm
    use: display-only
    type: "enum[v2]"
    example: "v2"
    renders: "'Post-quantum wrapped' — v2 only (CC 4.4.3.4.1); a v1 wrap is shown as refused, never as a grant"
    tag: "proposed:chip_grant_wrap_*"
  - ceg: x_private:onward_grant_refused
    use: display-only
    type: bool
    example: true
    renders: "on a grant I RECEIVED: no 'share' control at all, and the explainer 'You can open this. You cannot pass it on; ask {owner}.' — receipt is not issuance"
    tag: "proposed:txt_grant_no_onward_*"
  - ceg: x_private:end_access_is_rotation
    use: emit
    type: bool
    example: true
    renders: "'End access' on a grant I ISSUED: the confirm says 'This rotates the key. {who} keeps what they already fetched and gets nothing new.' — never 'revoke'"
    tag: "proposed:btn_grant_end_*"
  - ceg: "consent:scope:{kind}"
    bind: {kind: share}
    use: display-only
    type: string
    example: "consent:scope:share:v1"
    renders: "a consent grant over my data in the same list, with its kind; emitted from CSD-053/054, read here"
    tag: "proposed:row_consent_grant_*"
```

```yaml
# Held out of `csd:shows` by the vendoring, unchanged: `key_grant:{axis}` is registered at CIRISConstitution
# HEAD and is not in this repo's pinned rc6 registry (client/ceg/namespace_registry.json), so the
# checker refuses it as an unregistered bare prefix. It moves back when that registry is re-pinned.
fields:
  - ceg: "key_grant:{axis}"
    bind: {axis: content}
    use: display-only
    type: "enum[content,epoch,stream]"
    example: "content"
    renders: "one row per (thing, recipient): 'invoice.pdf — shared with {who}' / 'the Allotment room, epoch 7 — {who}' / 'the Tuesday stream — {who}'"
    tag: "proposed:row_grant_*"
```

**`consent:scope:*` is reserved to CIRISAgent at CC 3.4.5**, so this card reads
it and does not emit it; the emitting card is CSD-053/054. `key_grant:*` is
sealer-only (CIRISPersist's reservation): the card emits by asking the node to
seal, never by composing a wrap itself.

```yaml csd:states
populated: {tag: "proposed:list_grants"}
empty:     {tag: "proposed:txt_grants_empty", renders: "Nothing shared yet. / Nothing has been shared with you that this node holds the key for."}
loading:   {renders: "the frame with a progress affordance and NO sentence"}
error:     {tag: "proposed:txt_grants_error", renders: "Couldn't read grants from this node, so this list is not complete."}
```

## 3. Contracts (who)

| What | Route | Owner | State |
|---|---|---|---|
| grant access to a file (the node seals a wrap to the recipient) | partial: `POST /v1/files` at a cohort places it for a roster, not for one recipient | CIRISServer | `blocked_by: CIRISServer#752` |
| read grants I issued / grants I hold | none as a list (drive rows carry custody, CSD-107; `access[]` on the custody body is parsed and not drawn) | CIRISServer | `blocked_by: CIRISServer#752` |
| end access = rotate and exclude | partial (room epoch rotation exists for communities) | CIRISServer | unconfirmed |
| a `grant`-scoped delegate may seal on the owner's behalf; admission refuses a recipient re-granting; per-recipient `key_grant` rows; judged at `asserted_at` | CIRISPersist | CIRISPersist | confirmed — persist v60 (#1033 the `grant` arm, #989 the rows, `asserted_at`); carriage of per-recipient rows: CIRISEdge#808 |

## 3a. Topology (CSD/4)

The entry is **T18** ("delegation ends; a key grant; a guardian bond absent"),
whose `key_grant` relation is the one that reaches `grant.state.held`
("`key_grant:{axis}:v1` one row per recipient"); the builder stops before it
today (`PENDING_BUILDER`: "persist emits `key_grant:content:v1` per recipient on
a sealed share; no read witnesses it yet"). T6 `serves` this card for the
delegate-issuer case only. `requirements.yaml` carries no CSD-125 yet; the block
is the entry to add. T18 differs between catalogue 3 and 5 only in its
`catalogue_version` field.

```yaml
# `csd:tests` upstream. Relabelled plain `yaml` by the vendoring: CIRISServer's requirements.yaml
# (pinned here at v0.5.233, and still at v0.5.245) carries no CSD-125, and a card may not claim tests
# the server does not carry (evidence/blocked_upstream.tsv). The label returns with the server's entry.
CSD-125:
  catalogue_version: 3
  topology: T18
  tests:
    held:
      at: [grant.state.held]
    issued_by_a_delegate:
      at: [grant.state.held, delegation.chain]
```

**What the vocabulary lacks for this card.** `issued_by_a_delegate` holds in no
entry at one instant today (T18 grants from the owner; T6's chain carries no `grant`
scope): `check_csd4` reports it `uncovered`, which is the honest state. No atom
names a grant's axis or window, the recipient's refused onward grant, or the
rotation that ends access (by design no relation ends a grant); the README's asks
list `grant.axis.content`, `grant.onward_refused` and `grant.ended_by_rotation`.

## 4. Flow

Unwritten at `envisioned`. The chain: owner grants A → A opens it → A's card has
no share control → owner delegates `grant` to B (CSD-124) → B grants C → C's row
names B under the owner's delegation → owner ends access: rotation; A and C open
nothing new.

## 5. Acceptance

Unsigned. Not tested here: the consent grants' own emission (CSD-053/054), the
bytes' custody (CSD-107).

## 6. Added in CIRISClient: the screen as a function of its inputs (a CSD/5 draft, proposed to CIRISRegistry)

**This section is not part of the vendored card.** Sections 1 to 5 are
CIRISRegistry's, as vendored. This section was written in CIRISClient on
2026-12-22 and is proposed to CIRISRegistry, the card's owner. Until
CIRISRegistry takes it, it is this repo's reading of the card and nothing more,
and where it, or CIRISConstitution at this repo's pin, differs from sections 1
to 5 it says so (6.6) and changes nothing there.

It writes the page as the three CSD/5 blocks of `FSD/CSD5.md`: what the page
reads, what it draws in each state, and what a person can do there. Nothing in
`client/` draws this card (the code gap `grants-screen-not-built` below):
`CIRISApp.kt` declares no such screen, and `CIRISApiClient.kt` makes no call
that reads or writes a `key_grant` row, or reads a `consent:scope` row as a
grant. The calls it has that say "grants" are other cards': the device-auth
delegations (`GET /v1/auth/device/grants`, `CIRISApiClient.kt:4885-4893`,
CSD-055) and the consent replication grants a `409
consent.grant_not_owner_authored` names (`:3132-3138`, CSD-005). The family
appears in the client only as the generated registry entry in
`ceg/Dimensions.kt`.

**Files does not draw this card.** CSD-007's Files draws the absence of a
grant and nothing that issues one: a row's byte state `not_granted` ("This
device can't open it", `ui/screens/files/FilesScreen.kt:150`, the token at
`models/drive/Drive.kt:23-24`), and after an upload the count of devices the
node left out of the wrap (`FilesScreen.kt:688-693`, `excluded` on the
answer). It has no share, grant or end-access control. CSD-107's custody model
reads the custody answer's `access` as a count and draws nothing
(`models/drive/Custody.kt:48`, `:74`). Those instances are CSD-007's and
CSD-107's, and this draft declares none of them; section 1's "CSD-007
(`not_granted` on a drive row)" is a door into this page, not this page.

`check_csd5.py` ties a card to its code through the tags its Kotlin draws, so
the card cannot be gated. The blocks are under draft fences and
`packaging/check_csd5_drafts.py` walks them: every state they allow, held to
the laws a gated card is held to. A draft has no TLA+ module and no cases. The
blocks move into gated fences when a screen is built and its Kotlin file is
named in the view.

**What the walked blocks hold, and what they do not.** The page as section 2
places it: the grants over one owner's things (the person's own, or an
affiliation's), each row issued or received, a key wrap or a consent grant,
held or expired, with what it opens, to whom or from whom, whether a
grant-scoped delegate issued it, its wrap, and on a received key grant the
sentence that it cannot be passed on. Its acts are section 1's two: Grant
(pick the thing and the recipient, confirm) and End access on a key grant this
owner issued (confirm, because ending is a rotation that writes new rows,
6.2). Not in the walk: the optional Until; a refused v1 wrap; what the list
draws for a grant once access is ended; any act on a consent row; a holder's
forward to its own keys (6.5). The open questions, each with who decides, are
in 6.7.

**What was read, and what was not.** Everything here was read from source:
CIRISServer v0.7.5 (`d8beb4f`), CIRISAgent 3.0.13 (its API routes and the
prefixes a node forwards to it), CIRISConstitution at this repo's pin
(`6fb9daef`; the vendored registry says `1.0-rc24`) and this repo's `client/`
(`CIRISApp.kt`, `CIRISApiClient.kt`, the Files screen and its models).
CIRISRegistry's own tree was not read; of it, only the copy vendored above.
CIRISPersist and CIRISEdge were not read; what section 1 and section 3 say
persist v60 does is theirs. **Nothing was observed on a running node**: no
node serves a grant to read or to issue (6.1).

### 6.1 The routes

The served routes are CIRISServer v0.7.5's `python/ciris_server/routes.tsv`
(242 routes). None reads, issues or ends a grant over a thing. The two paths
with "grant" in them are other cards': `GET /v1/auth/device/grants` (the
device-auth delegations, CSD-055) and `/v1/contacts/requests/{grant_id}/ignore`
(a contact request, CSD-005).

| What the page does | Route | On CIRISServer v0.7.5 |
|---|---|---|
| read the grants over one owner's things, issued and received (`grants`) | none | **0.6: pending (CIRISServer)**; section 3 cites CIRISServer#752. The node writes `key_grant:epoch:v1` rows itself, one per recipient key of a room's wrap set, when a voice mints an epoch for a sealed write, and grants its current key to a joiner (`src/rooms.rs:24-31`, the family at `:104`). Its other key grants are its self re-wrap: a background loop, not a route, that wraps the person's existing self files to a device they claimed later, through persist's `rekey_self_occurrence_add` (`src/self_rewrap.rs:1-21`, `:189-205`; the axis of those rows was not read). Both are the node's own plumbing, neither is an owner's act on this page, and no route lists either. The file custody answer, which section 3 calls the door through `access[]`, carries no `access` member at v0.7.5 (`src/communities.rs:1735-1742`: `attestation_id`, `sha256`, `size`, `devices`, `copies_here`, `receipts_consulted`), so the client's count reads null (6.6, item 9). |
| grant one thing to one named recipient (`grant`) | none | **0.6: pending (CIRISServer)**; section 3 cites CIRISServer#752. `POST /v1/files` writes a file into a room, the person's self room or the `community_id` it names (`src/communities.rs:1597-1615`), and the wraps go to that room's wrap set: a roster, as section 3 says, never one recipient. |
| end access on a key grant: rotate and exclude (`end`) | none | **0.6: pending (CIRISServer)**. What exists is the room's: after a removal or a resignation every key held for the room is closed for sealing and the next write mints a new epoch that the departed key is not granted (`src/rooms.rs:31-33`). That ends a member's access by ending their seat, not a grant by its owner's act. |

The AI assistant serves none of these either: no prefix a node forwards to it
(`BRAIN_PREFIXES`, `src/brain_fold.rs:22-37`) carries a grant, and a node with
an AI assistant answers this page's read as a bare node does.

### 6.2 What the model says, and what that changes on this page

The cells below are cited from the pinned model, not retyped;
`check_csd_model.py` holds them to `packaging/model/`.

```yaml csd:model
# A grant's life (CC `formal/STATE_TABLE.tsv`, the authority plane). `held` is a `key_grant:{axis}:v1` row per
# recipient and the only modelled state; `rotated` (a rotation's new rows name it in `rotation_chain`), `expired`
# (the grant's term or epoch ended) and `onward_refused` (an issuer that holds the key but not the asset or a
# `grant`-scoped delegation; refused, or concluding nothing, 6.6 item 15) are text-only at the pin.
- var: grant.state
  states: 'held rotated expired onward_refused'
# Granting, and ending access, which is a rotation: new rows for the remaining recipients. The cell's `confirm` is
# true with `when: always` (the row always widens and has no way back), and the family has no withdraw.
- act: 'key_grant:{axis} attest'
  roles: 'member owner'
  policy: 'selfAct'
  confirm: 'true'
```

* **Both acts are confirmed, wherever the row is placed.** The cell for
  `key_grant:{axis}` `attest` widens `always`, has no way back (`undo`
  false), and is confirmed `always`; it is not a `by_scope` family, so where
  a row is put down does not change its confirm. Section 3.1.3's registry row
  at the pin places the row "at the content's scope"
  (`part_3_the_namespace.md:267`), and section 2's two placements draw the
  same page. So the draft's writes name no `row.scope`, and neither needs a
  write per placement.
* **End access is a grant, not a withdrawal.** The family has one transition,
  `attest`: there is no `withdraw` cell, and CC says a `withdraws` naming a
  `key_grant` row "concludes nothing; once shared, always shared at the wire
  layer, and forward secrecy is by rotation" (`part_3_the_namespace.md:1724`).
  A rotation "re-seals under fresh keys and emits new `key_grant:{axis}:v1`
  rows for the remaining recipients … The compromised recipient is simply
  absent from the new rows" (`:1732`). So End writes `key_grant` attests, the
  cell confirms them, and section 2's End confirm ("This rotates the key.
  {who} keeps what they already fetched and gets nothing new.") is the
  model's confirm. It is not a confirm in front of a way out: L6 reads the
  confirm from the cell of the row the write signs, and that row is an
  `attest` whose cell confirms `always`. `exit_is_one_step` keeps a confirm
  off an item that narrows and has a way back (CC
  `formal/event_lifecycle/README.md`); this one widens and has none, and the
  family has no narrowing verb at all. Nor is End the person's own
  way out of anything: it ends someone else's access to what this owner holds.
* **`grant.state`.** The page draws `held` as a row and `expired` as the row's
  'expired' line (section 2's `key_validity_window`). `rotated` is what End
  brings about; whether the issuer's list then shows the old grant as ended or
  stops listing it, section 1 does not say ("see every grant that is live"),
  so the walk draws nothing for it (6.5, item 3; 6.7, question 4).
  `onward_refused` is an issuance by a holder of the key that has neither the
  asset nor a `grant`-scoped delegation. CC's state table says it is refused
  at admission and CC 2.4.1.3's text that it concludes nothing (6.6, item 15;
  6.7, question 10); the draft picks neither. Either way it is no grant the
  list draws, and what the page draws for it is section 2's received-row
  sentence and the absence of any share control on that row.
* **Who may act.** The cell gives the attest to a `member` or the `owner`
  under `selfAct`. CC's reserved-family table at the pin narrows the signer:
  `key_grant:content` and `key_grant:stream` count only from "the owner of
  the asset, or a key acting for the owner" holding the `grant` duty
  (`part_3_the_namespace.md:2851`), and an epoch is granted only by its
  minter (`part_4_composition_governance.md:926`, "Only the minter grants its
  own epochs"). Section 1's "a holder of a `grant`-scoped delegation from
  them" is that "key acting for the owner" (CC 4.4.3.19's `grant` scope,
  `part_4_composition_governance.md:1047`; CSD-124). The page counts nothing
  itself: the read says whether the reader may grant for this owner
  (`grants.acts`), and the node says what an act needs.
* **A grant ends with its record, in the model too.** Section 1's
  dissolution sentence has its cell at the pin: the `group:roster` withdraw
  carries `cascade=key_grant:{axis}/under:stop` (CC 4.4.3.12;
  `packaging/model/transitions.json`). The page draws what the read sends
  after it; nothing of the cascade is the page's act.
* **The consent grants are read, never written here.** At the pin a consent
  grant is a `consent:state:granted` row whose `scope` member names what it
  covers; a `consent:scope:{kind}` row "is **descriptive**" and "confers
  nothing" (`part_3_the_namespace.md:1590`; 6.6, item 14). Its emitter is a
  subject of the target or a `delegates_to` chain rooted at one (CC 3.4.5,
  `part_3_the_namespace.md:2752`), and the registry names CIRISAgent as the
  family's owner. Its cells are CSD-053/054's to cite. No act of this page
  writes one.

### 6.3 Notes on the blocks

* **One owner, one list.** The page is opened for one owner, the person or an
  affiliation, which is its input and not a list it picks from. It reads no
  `circle`: section 2's two placements draw the same page, and what differs
  between them (whose things, who may act) is the read's to say. `per:`
  instances are checked for one element, so each carried value of `grants`
  but `kind`, `acts` and `any` stands for "this grant has it".
* **`grants`.** `side`: `issued` (this owner granted it) or `received` (it was
  granted to this owner). `form`: `key`, a `key_grant` row; `consent`, a
  consent grant over the owner's data, drawn in the same rows (section 1, "the
  card renders them in the same rows"). `state`: `held` or `expired` (6.2).
  `delegate`: the issuer acted under a `grant`-scoped delegation from the
  owner (section 2, `issued_by`). `acts`: the reader may grant for this owner.
  The `where:` lines are the read's own consistency and no claim about a
  server: a value of a grant is at rest where there is no grant, and a consent
  row is section 2's "consent grant over my data", so it is issued. A consent
  row may carry `delegate`: CC's reserved-family table at the pin lets "a
  subject of the target, or a key acting for one" holding the `grant` duty sign
  `consent:scope:*` (`part_3_the_namespace.md:2852`), and section 1 renders
  both forms "in the same rows". No server serves the read (6.1).
* **A bare 404 on `grants` is not an empty list.** A node that answers the read
  with no reason id does not serve it: the block draws `not_on_this_node`,
  never `empty`. That is every node today. The value is backed by the code
  gap.
* **A grant's lines.** What it opens (`what`: the thing named by its identity
  on its axis, section 2's `asset`); To, on a grant this owner issued; Granted
  by, on a key grant (the sealer); the delegation it was issued under, where
  there is one; the wrap, as a Chip whose value is the token the node sent
  (6.6, item 4); the consent grant's kind, as a Chip; Expired. The axis is the
  words of the row ('invoice.pdf' / 'the Allotment room, epoch 7' / 'the
  Tuesday stream', section 2) and changes no control, so the walk does not
  carry it.
* **A grant received.** On a received key grant the row draws section 2's
  sentence ("You can open this. You cannot pass it on; ask {owner}.") and no
  act at all: "receipt is not issuance" (section 2; CC 2.4.1.3,
  `part_2_the_grammar.md:480`).
* **The Grant form.** `grant_open` opens it; one form is open at a time
  (`doing`), and Refresh and End are absent while one is, so a press does not
  drop what was picked. The thing (`asset`) and the recipient (`recipient`)
  are each a Choice; the model keeps only whether one was picked. The
  recipient is picked from contacts or the roster, "never typed as an email"
  (section 2). Which things are offered, and from which read the recipients
  come, the card does not say (6.7, question 6). A recipient the node does not
  admit is the node's refusal by its id (6.6, item 3).
* **End access.** Drawn on a key grant this owner issued that is held, for a
  reader who may act, and on nothing received and no consent row. It opens a
  sheet naming the recipient (`end_who`) whose confirm sends the rotation
  (6.2).
* **Drawn only where it can be pressed.** Each Action that sends or opens a
  sheet is drawn once its form is complete, and not before. The bundle has no
  sentence that says why one could not be, and the draft invents none.
* **What a write's answer says.** `said` is `*_taken` when the node took the
  act (a 2xx), `refused` with the reason id it sent, `failed` on no answer.
  "Taken" is not "concluded": a grant whose signer is not its sealer, or whose
  recipient is not seated where the row is placed, "is admitted and concludes
  nothing" (`part_3_the_namespace.md:1710`, `:1714`). After each the page
  reads again, and the list says what the node holds.
* **Not modelled.** A grant that waits for its sealing row ("a grant whose
  sealing row the reader does not hold waits", `:1710`). Opening the thing
  from its row (CSD-007, CSD-107). The names (of a recipient, an owner, a
  delegate): a person is shown the name the node serves, and a key only behind
  details (CIRISClient#406). More than one grant at once, wording and layout.

### 6.4 The blocks

```yaml csd:code_gaps
- id: grants-screen-not-built
  card: 'a page of the grants over one owner''s things, issued and received, each a key wrap or a consent grant with what it opens, to or from whom, the delegation it was issued under and its wrap, with Grant (pick the thing and the recipient, confirm) and End access (a rotation, confirm) on a key grant this owner issued'
  code: 'no screen draws this card and no client call reads or writes a key_grant row or reads a consent:scope row as a grant, so the draft''s read `grants` is `via: none` and carries `kind = not_served` for every node there is today: CIRISApp.kt declares no Grants screen. Files (CSD-007) draws not_granted and the excluded count of a write, and no grant control'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_until: 'Screen\.Grants\b'
  blocked_on: 'CIRISServer#752 (as section 3 cites it: no route reads, issues or ends a grant over a thing; its text names the affiliation''s write doors and no grant route, 6.6 item 9, and no issue read here asks for one, 6.7 question 9); CIRISServer v0.7.5 serves no grant route and writes key_grant rows only on its own: a room''s epoch grants at a sealed write or an admission, and the self re-wrap of a person''s files to a device they claimed later (6.1)'
```

```yaml csd5-draft:inputs
local:
  doing:     {type: enum, values: [none, grant, end], lives_while: can_act}
  asset:     {type: enum, values: [none, picked], lives_while: "doing = grant"}
  recipient: {type: enum, values: [none, picked], lives_while: "doing = grant"}
  said:      {type: enum, values: [none, grant_taken, end_taken, refused, failed], keyed_on: reason_id}
reads:
  # The grants over one owner's things. No server serves this read (6.1) and no client call makes it. `shown`: the
  # node answered with the grants. `refused`: a refusal by its reason id. `not_served`: a 404 with no reason id, a
  # node without the route, which is every node today.
  grants:
    via: none
    gap: grants-screen-not-built
    of: []
    carries:
      kind:     {type: enum, values: [shown, refused, not_served], keyed_on: reason_id}
      # The reader may grant for this owner: the owner, a steward, or a holder of a grant-scoped delegation (6.2).
      acts:     {type: bool, facet: data}
      any:      {type: bool, facet: data}
      side:     {type: enum, values: [issued, received]}
      form:     {type: enum, values: [key, consent]}
      state:    {type: enum, values: [held, expired]}
      # Issued under a grant-scoped delegation from the owner (section 2, `issued_by`).
      delegate: {type: bool, facet: data}
    where:
      - "grants.kind = shown or (not grants.acts and not grants.any)"
      - "grants.any or (grants.side = issued and grants.form = key and grants.state = held and not grants.delegate)"
      - "grants.form = key or grants.side = issued"
writes:
  # No route (6.1): 0.6: pending (CIRISServer). No `row.scope`: the cell confirms `always`, so placement does not
  # change the confirm (6.2). End writes the rotation's new rows for the remaining recipients, never a withdraw
  # (the family has none).
  grant: {sends: [asset, recipient], row: {family: "key_grant:{axis}", verb: attest}, confirm: true, observed_by: grants}
  end:   {sends: [], row: {family: "key_grant:{axis}", verb: attest}, confirm: true, observed_by: grants}
defs:
  shown:   "grants = ok and grants.kind = shown"
  has:     "shown and grants.any"
  can_act: "shown and grants.acts"
  ours:    "has and grants.side = issued and grants.form = key and grants.state = held"
  on_ours: "can_act and ours and doing = none"
  ready:   "doing = grant and asset = picked and recipient = picked"
```

```yaml csd5-draft:view
flow: grants
kotlin: []
instances:
  - {id: page, primitive: CardShell}
  # Section 2's sentences are `empty` and `error`; `loading` draws the frame and no sentence.
  - id: grants
    primitive: StateBlock
    of: grants
    states:
      idle:             "grants = idle"
      loading:          "grants = pending"
      error:            "grants = failed"
      refused:          "grants = ok and grants.kind = refused"
      not_on_this_node: "grants = ok and grants.kind = not_served"
      empty:            "shown and not grants.any"
      populated:        has
  - {id: grant_row, primitive: ItemRow, of: grants, per: grant, present: has}
  - {id: what, primitive: FieldRow, of: grants, per: grant, present: has}
  - {id: to, primitive: FieldRow, of: grants, per: grant, present: "has and grants.side = issued"}
  - {id: issued_by, primitive: FieldRow, of: grants, per: grant, present: "has and grants.form = key"}
  - {id: under_delegation, primitive: FieldRow, of: grants, per: grant, present: "has and grants.delegate"}
  - {id: wrap, primitive: Chip, of: grants, per: grant, present: "has and grants.form = key"}
  - {id: consent_kind, primitive: Chip, of: grants, per: grant, present: "has and grants.form = consent"}
  - {id: expired, primitive: FieldRow, of: grants, per: grant, present: "has and grants.state = expired"}
  # On a key grant received: the sentence that it cannot be passed on, and no act (section 2).
  - {id: no_onward, primitive: FieldRow, of: grants, per: grant, present: "has and grants.side = received and grants.form = key"}
  # The Grant form: the thing, the recipient, confirm.
  - {id: form_asset, primitive: Choice, var: asset, present: "doing = grant"}
  - {id: form_recipient, primitive: Choice, var: recipient, present: "doing = grant"}
  - id: grant
    primitive: ConfirmSheet
    while: ready
    shows: [asset, recipient]
    confirm:
      - issue: grant
        on_ok:      [{set: {said: grant_taken, doing: none}}, {ask: grants}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed, doing: none}}, {ask: grants}]
  # End access: the sheet names who is excluded and says what the rotation leaves them (section 2).
  - {id: end_who, primitive: FieldRow, of: grants, present: "doing = end"}
  - id: end
    primitive: ConfirmSheet
    while: "doing = end"
    shows: []
    confirm:
      - issue: end
        on_ok:      [{set: {said: end_taken, doing: none}}, {ask: grants}]
        on_refused: [{set: {said: refused, doing: none}}]
        on_fail:    [{set: {said: failed, doing: none}}, {ask: grants}]
  # What the last act came to.
  - {id: grant_taken, primitive: FieldRow, present: "said = grant_taken"}
  - {id: end_taken, primitive: FieldRow, present: "said = end_taken"}
  - {id: refusal, primitive: FieldRow, present: "said = refused"}
  - {id: write_unknown, primitive: FieldRow, present: "said = failed"}
```

```yaml csd5-draft:acts
acts:
  # The page asks on its own when it is opened. The model writes that as a press; it is not a control.
  - {id: load, present: "grants = idle", effect: [{ask: grants}]}
  - {id: refresh, present: "grants in [ok, failed] and doing = none", effect: [{set: {said: none}}, {ask: grants}]}
  # Grant: pick the thing and the recipient, confirm.
  - {id: grant_open, present: "can_act and doing = none", effect: [{set: {doing: grant, said: none}}]}
  - {id: form_cancel, present: "doing != none", effect: [{set: {doing: none}}]}
  - {id: grant_review, present: ready, effect: [{open: grant}]}
  # End access: a rotation, confirmed (6.2). Drawn on a held key grant this owner issued, never on a received one.
  - {id: end_open, per: grant, present: on_ours, effect: [{set: {doing: end, said: none}}, {open: end}]}
```

### 6.5 What the walked blocks leave out

The fence below is a plain draft: no check reads it. It holds what sections 1
and 2 give this page and the walk leaves out, each with why.

```yaml csd5-draft
# 1. Until. Section 2: "'Until' — optional; a grant past its window opens nothing and the row says 'expired'", the
#    field `x_private:key_validity_window`. At the pin the envelope of a `key_grant` row lists its members (`axis`,
#    `recipient_key`, the axis identity, the target alias, `wrap_algorithm`, `wrapped_dek`;
#    `part_3_the_namespace.md:1676-1680`, `:1716`) and none is a window. STATE_TABLE has `grant.state expired`,
#    "grant term or epoch ended", text-only. So a typed Until would send a value no wire member carries. The row's
#    'expired' line is in the walk (the read says it); the Field is left out until the pin says where a grant's term
#    rides (6.6, item 5; 6.7, question 5). It would be an optional Field sent with `grant`.
local:
  until: {type: text, lives_while: "doing = grant"}
# 2. A refused v1 wrap. Section 2: "a v1 wrap is shown as refused, never as a grant". At the pin no DEK is wrapped
#    with v1, and "a consumer MUST refuse, and not hold, a wrap whose `wrap_algorithm` is not a key-exchange suite in
#    force" (`part_3_the_namespace.md:1688`, `:1695`). A conforming node therefore holds no v1 wrap to list, and the
#    card names no read that would send one. Left out; the `wrap` Chip draws the token the node sends (6.6, item 4).
# 3. What the list draws once access is ended. After End the old grant still stands at the wire ("once shared, always
#    shared") and the recipient is absent from the new rows (`grant.state rotated`, text-only). Section 1 lists
#    "every grant that is live", and says nothing of an ended one: shown as ended, or not listed. Left out until the
#    card says (6.7, question 4).
# 4. Acts on a consent row. Section 2 reads `consent:scope:{kind}` here and emits it on CSD-053/054. Withdrawing a
#    consent grant is CSD-054's act; this page offers none, and would hand off to that card if the card says so
#    (6.7, question 7).
# 5. A holder's forward to its own keys. CC 3.3.2 lets a voice that holds a concluded grant wrap the key to another
#    key of its own voice (`part_3_the_namespace.md:1712`); a forward to another voice concludes nothing. That is the
#    node's device plumbing, not an act a person takes on this page, and section 1's "nobody who received a grant can
#    pass it on" holds for every other voice (6.6, item 6).
# 6. Granting a community epoch to a named recipient. Section 1 lists "a community epoch" among the things an owner
#    or steward grants. At the pin only the epoch's minter grants it, to the room's seated members, when the
#    minter's roster gains them (`part_4_composition_governance.md:926`); a recipient who is not seated is not
#    granted (`key_grant_recipient_not_seat`). The walk offers whatever things the node lists as grantable and
#    draws its refusal by id; whether an epoch is ever among them is 6.7, question 3.
```

### 6.6 Where this section and sections 1 to 5 differ

Sections 1 to 5 carried the rc12 registry hash when vendored (the `Vendored
from` line), and their text cites section numbers from before the rc19 re-cut
(item 1) and an earlier server. Each item gives what they say, what was read at
this repo's pin or in CIRISServer v0.7.5, and what the draft does, and its
heading says what it is weighed against. Nothing in sections 1 to 5 is changed:
they are CIRISRegistry's. Where they disagree with CIRISConstitution at the
pin, the model wins in this section (`AGENTS.md`), and the change is proposed
to CIRISRegistry, the card's owner, in one issue that carries every item below
(CIRISRegistry#160). Where the pin disagrees with itself,
neither is picked: both are recorded and the question is in 6.7 for
CIRISConstitution.

1. **Section numbers (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** "CC 2.4.1.2.1" is CC 2.4.1.3 at the pin
   (`authority-triad`; the quoted sentences are at `part_2_the_grammar.md:480`,
   word for word where quoted but for the bold, three capitals and a dropped
   citation link); "CC 4.4.3.2.8 'Succession and
   dissolution'" is CC 4.4.3.12 (`part_4_composition_governance.md:765`);
   "CC 4.4.3.4.1" is CC 4.4.3.16, the key-grant cascade, and the rule that
   every DEK wrapped to an occurrence is v2 is CC 5.1
   (`part_5_transport_substrate.md:15`) and CC 3.3.2's table
   (`part_3_the_namespace.md:1689`) (`formal/derivation/section_map_rc19.tsv`
   for all three). "CC 3.1.3", "CC 3.3.2" and "CC 3.4.5" resolve.
2. **"Refused" (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Section 1: "CC 3.1.3: a
   `withdraws` naming a `key_grant` row is refused." At the pin the row is
   "never withdrawn" and such a `withdraws` "concludes nothing"
   (`part_3_the_namespace.md:267`, `:1724`),
   and the family has no `withdraw` cell at all. The card's conclusion holds:
   the draft offers no withdraw and ends access by rotation (6.2).
3. **Who a grant can reach (card vs CC at the pin; left as vendored, proposed to CIRISRegistry; whether a grant may reach a voice outside the room is open for CIRISConstitution).** Section 1: the owner
   grants "a named recipient"; section 2 picks them "from contacts or the
   roster". At the pin "a row whose `sub` is not a seated voice of the room
   it is placed at concludes nothing, `key_grant_recipient_not_seat`"
   (`part_3_the_namespace.md:1714`), the cell carries the same guard
   (`member(attested,object) at head`, `reach: whole`), the row is "placed at
   the content's scope" (`:267`), and "admission of the *content* it opens is
   governed by the cohort roster" (`:1728`). So a contact who is not seated
   where the thing is placed is not reached by a grant alone, and CC's
   one-recipient case (the N=1 observer-share, `part_4_composition_governance.md:717`)
   has a community as its subscriber set (`part_8_appendices.md:190`). The draft keeps section 2's pick and draws
   the node's refusal by its id (6.3).
4. **The wrap (card vs CC at the pin and the server; left as vendored, proposed to CIRISRegistry).** Section 2:
   `wrap_algorithm` is `enum[v2]`, "'Post-quantum wrapped' — v2 only". At the
   pin v2 is mandatory for a DEK wrapped to an occurrence, and "a wrap to a
   room key carries `xwing_hpke_aes256_gcm_hkdf_sha256` and no other"
   (`part_3_the_namespace.md:1689`); CIRISServer v0.7.5's room grants carry
   that X-Wing string (`src/rooms.rs:29`). Both are hybrid post-quantum, so
   the chip's words hold; its value set does not, and section 2's "a v1
   wrap is shown as refused" has nothing to draw, since a conforming node
   holds no v1 wrap (6.5, item 2). The draft's `wrap` Chip draws the token
   the node sent.
5. **Until (card vs CC at the pin; left as vendored, proposed to CIRISRegistry; where a grant's term rides is open for CIRISConstitution).** Section 2's 'Until'
   (`key_validity_window`) has no member in a `key_grant` envelope at the pin
   (6.5, item 1), while STATE_TABLE names `grant.state expired`, "grant term
   or epoch ended" (text-only). The draft draws 'expired' as the read sends it
   and leaves the Until Field out.
6. **"Never passed on" (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Section 1: "nobody who
   received a grant can pass it on". At the pin a holder MAY forward a key to
   another key of its own voice, citing the grant that entitles it; a forward
   to another voice concludes nothing (`part_3_the_namespace.md:1712`). The
   card's sentence is right of every other voice; the draft offers no forward
   (6.5, item 5).
7. **Who issues (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Section 1: "the owner or
   steward of a thing — a sealed file, a stream, a community epoch — can
   grant". At the pin `key_grant:content` and `key_grant:stream` count from
   the owner or a key acting for the owner with the `grant` duty
   (`part_3_the_namespace.md:2851`), and an epoch only from its minter, to
   seated members (`part_4_composition_governance.md:926`); the cell's roles
   are `member owner`. The draft leaves who may act to the read (6.2) and the
   epoch case to 6.7, question 3.
8. **The 72 h window (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Section 1: "a row signed
   more than 72 h ago whose chain no longer stands at receipt is
   `asserted_at_stale`". At the pin `W` is 72 hours and a row whose admission
   walks a `delegates_to` chain (a key wrap among them) is refused
   `asserted_at_stale` when its `asserted_at` precedes the receiver's clock by
   more than `W`, whether or not the chain stands: "The window decides no
   standing" (`part_2_the_grammar.md:2134`, `:2138`). The draft draws that
   refusal by its id like any other.
9. **Section 3's server facts (card vs the server and CIRISServer#752; left as vendored, proposed to CIRISRegistry).** v0.7.5 serves no grant
   route (6.1), as section 3 says. Two of its facts have moved. "`access[]` on
   the custody body is parsed and not drawn": the client still parses it
   (`Custody.kt:74`), but v0.7.5's custody answer carries no `access` member
   (`src/communities.rs:1735-1742`), so there is nothing to parse. "Room epoch
   rotation exists for communities": at v0.7.5 it is the room's, on a removal
   or resignation (`src/rooms.rs:31-33`), and no owner's act starts it.
   Section 3 marks the routes `blocked_by: CIRISServer#752`; that issue, read
   on 2026-12-22, is the affiliation's write doors under CC rc8 and names no
   grant route. CIRISServer#831 carries this card's CSD/4 asks (the
   `requirements.yaml` rows, `grant.*` atoms, "`key_grant` with an axis and a
   window") and no route either. The gap's `blocked_on` says so; where the
   grant routes are asked for is 6.7, question 9.
10. **Placement (card vs this repo's shell; left as vendored, proposed to CIRISRegistry).** Section 2 places the page at "My things ›
    Files" and "Communities and Businesses › Rules". Those were this repo's
    grid, which phase 2 of CIRISClient#547 deleted (CSD-149, "One shell").
    Under the destinations shell a card with no screen yet "is placed by its
    own card under §2.2 to §2.6" (CSD-149 section 2.7), so the card's owner
    places it under one of CSD-149's destinations.
11. **The tags (card vs the tag grammar; left as vendored, CIRISRegistry's to change).** Section 2 and its `csd:states` propose tags in the
    older naming, some under a prefix no primitive owns (`list`). The draft's
    tags are derived from its instances and its flow id `grants` (the card has
    no surface; `FSD/CSD5.md`, the tag grammar): `state_grants_grants` for the
    list (with its states), `row_grants_grant_row.<grant>` for a grant's row,
    `txt_grants_<id>` for each line (with `.<grant>` on a grant's own),
    `chip_grants_wrap.<grant>` and `chip_grants_consent_kind.<grant>`,
    `opt_grants_form_asset` and `opt_grants_form_recipient` for the picks,
    `btn_grants_<id>` for the acts, and `sheet_grants_grant` and
    `sheet_grants_end` for the two sheets. The `tag:` lines of section 2 are
    CIRISRegistry's to change.
12. **Words a person reads (card vs this repo's wording rule; left as vendored, a wording proposal to CIRISRegistry).** Section 2's
    `csd:states` sentences say "Nothing has been shared with you that this
    node holds the key for." and "Couldn't read grants from this node, so this
    list is not complete."; a person in this client reads "this device", never
    "node". Proposed wording, for CIRISRegistry to take: "Nothing has been
    shared with you that this device holds the key for." and "Couldn't read
    grants from this device, so this list is not complete." Left as vendored;
    the draft's `empty` and `error` states carry no sentence of their own.
13. **The held-out `key_grant:{axis}` row (a vendoring note, for this repo's lead).** The `Vendored from` line moved
    section 2's one `key_grant:{axis}` row out of `csd:shows` "because the
    pinned rc6 registry does not carry that family", and the comment over it
    says it "moves back when that registry is re-pinned". The registry pinned
    today (`client/ceg/namespace_registry.json`, `1.0-rc24`) carries
    `key_grant:{axis}` (CC 3.1.3; `{axis}` closed to `content`, `epoch`,
    `stream`), and a scratch copy of this card with the row put back into
    `csd:shows`, unchanged, passes `check_csd_v3.py` against it. So the reason
    for the move no longer holds. Moving it back restores CIRISRegistry's
    bytes and is a vendoring change; this section does not make it.
14. **The consent grant's row (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).** Section 1: "A
    consent grant is `consent:scope:{kind}` over a person's data"; section 2
    reads `consent:scope:{kind}` rows (example `consent:scope:share:v1`) as
    the consent grants in the list, and says the family is "reserved to
    CIRISAgent at CC 3.4.5". At the pin "The scope of a grant is the `scope`
    member of the `consent:state:granted` envelope", and "A
    `consent:scope:{kind}` dimension row, if anyone emits one, is
    **descriptive** — no fold reads it and it confers nothing"
    (`part_3_the_namespace.md:1590`; the registry row at `:570`). CC 3.4.5's
    table says `consent:scope:*` "MUST be emitted by a `subject_key_id` of the
    target Contribution or a `delegates_to` chain rooted at one" (`:2752`);
    CIRISAgent is the family's owning repo in the registry
    (`manifests/namespace_registry.json`, `consent:scope:{kind}`). So the
    family the card names for a consent grant is `consent:state:granted`,
    read by its `scope`, and the family is owned by CIRISAgent and emitted by
    a subject of the target. The card's conclusion holds: the consent grant
    is emitted on CSD-053/054 and read here. The draft reads "a consent grant", draws its kind as the token of
    its scope, and names no family for the read (6.2).
15. **An onward grant: "refused" or "concludes nothing" (card vs CC at the pin; left as vendored, proposed to CIRISRegistry; CC's text and its state table differ, open for CIRISConstitution).**
    Section 3: persist's "admission refuses a recipient re-granting"; section
    2's field `onward_grant_refused`. CC's text: "A `key_grant` whose issuer
    neither owns or stewards the asset nor holds a `grant`-scoped delegation
    over it concludes nothing, as an issuance does whose delegator lacks the
    authority" (CC 2.4.1.3, `part_2_the_grammar.md:480`). CC's state table:
    `grant.state` `onward_refused`, "key_grant whose issuer holds the DEK but
    neither the asset nor a grant-scoped delegation; refused at admission",
    status `text-only` (`formal/STATE_TABLE.tsv:202`). Neither is picked
    (6.7, question 10). Either way the draft offers no share control on a
    received grant and draws section 2's sentence there (6.2).
16. **A grant is addressed to a voice, one row per key (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).**
    Section 1: "one scores row per recipient"; section 2: 'To' is
    `x_private:recipient_key_id`, "the recipient's identity occurrence", and
    the list has "one row per (thing, recipient)". At the pin "A key grant is
    addressed to a voice and never to one of its keys", every row carries
    `recipient_key`, "the one key of that voice whose KEM key the wrap is made
    to", "So a voice of several keys takes one row for each key"
    (`part_3_the_namespace.md:1714`); the registry row: "`attested_key_id` is
    the recipient voice, the person or in a private room the seated room
    voice, and `recipient_key` the one key of it the wrap is made to"
    (`:267`). The draft's row is one grant as the read sends it, naming the
    recipient by the name the node serves, a key only behind details (6.3);
    whether the read sends a voice's per-key rows as one grant is the read's
    to say, and no server serves it yet (6.1).
17. **Where a key grant's standing is read (card vs CC at the pin; left as vendored, proposed to CIRISRegistry).**
    Section 1: "Persist v60 judges a `key_grant` row's sealer chain, and a
    `grant`-scoped delegate's chain, at the row's `asserted_at`"; section 3:
    "judged at `asserted_at`". That sentence describes v60. At the pin a key
    grant's standing is read at the heads the row names (CC 2.4.1.1; the
    sealer's seat, CC 3.4's `key_grant` row). Proposed, for CIRISRegistry to
    take: section 1 says the sealer, and a `grant`-scoped delegate's chain, are
    judged at the heads the row names; section 3's "judged at `asserted_at`"
    becomes "judged at the heads the row names". Left as vendored. The draft
    judges no standing itself: it draws what the read sends and a refusal by
    its id (6.2).

### 6.7 Open questions

Each stays open until the one named settles it. The draft takes no side beyond
what 6.2 says it reads from the cells.

1. **Whether "refused" or "concludes nothing" is the card's word** for a
   `withdraws` naming a key grant (6.6, item 2). Decides: CIRISRegistry for
   the card; the pin is CIRISConstitution's.
2. **Who a grant can reach**: whether a grant to a voice that is not seated
   where the thing is placed can ever conclude, and if not, whether the card's
   Grant to a contact first seats them (a room, CSD-005's chat) or is refused
   (6.6, item 3). Decides: CIRISConstitution for the rule; CIRISRegistry for
   the card.
3. **Whether a community epoch is grantable on this page** at all, given that
   only the minter grants it, to seated members (6.5, item 6; 6.6, item 7).
   Decides: CIRISRegistry for the card; CIRISConstitution for the signer.
4. **What the list shows for a grant once access is ended**: listed as ended
   (`grant.state rotated`), or not listed (6.5, item 3). Decides:
   CIRISRegistry.
5. **Where a grant's term rides**, which decides whether Until is a field of
   the Grant form (6.5, item 1; 6.6, item 5). Decides: CIRISConstitution for
   the envelope; CIRISRegistry for the card.
6. **Which things are offered to grant and where the recipients come from**:
   the reads behind the two picks (6.3). Decides: CIRISRegistry for the card;
   CIRISServer for the reads.
7. **Whether a consent row on this page hands off to CSD-054** to be withdrawn
   (6.5, item 4). Decides: CIRISRegistry for the card, with CSD-054's owner.
8. **Where the page opens** under the destinations shell (6.6, item 10).
   Decides: CIRISRegistry for the card, this repo's owner for CSD-149's
   placement.
9. **Which issue carries the grant routes** (read, grant, end access):
   section 3 cites CIRISServer#752, whose text names none of them (6.6, item
   9). Decides: CIRISServer.
10. **Whether an onward grant is refused at admission or admitted and
    concluding nothing**: CC 2.4.1.3's text and CC's state table differ (6.6,
    item 15). Decides: CIRISConstitution; then CIRISRegistry for the card's
    word.
