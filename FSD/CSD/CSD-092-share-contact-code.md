# CSD-092 — Share my contact code (a card on People)

**CSD**: CSD-092 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: CIRISServer#673 (the route: ciris-server 0.5.218, `src/self_devices.rs:562-847`; on v0.7.5 `:1263-1385`)
**Pairs with**: CSD-005 (People: the other half, where a code is pasted or scanned in)
**Flow**: `testing/flows/csd-092-share-contact-code.yaml` (every node serves the route)
**Card**: built — `ContactCodeCard.kt` (the card, opened from `ContactsScreen.kt`), `OwnIdentityBlock.kt` + `OwnIdentityViewModel` (who the code is, CIRISClient#405), `ContactCodeState.kt` + `ContactsViewModel` (the states), `ContactCodeResponse` (the wire), `ContactCodeViewModelTest` / `ContactCodeWireTest` / `OwnIdentityViewModelTest`

```yaml csd:stage
stage: testable
day_one: true
owner: CIRISClient
```

## 1. Mission (why)

**A person can hand someone the one thing that makes them addable: their own
contact code, as text and as a QR, naming the devices they choose. If no one
could reach them through it, the card says so instead of handing out a code
that resolves to nobody.**

Nothing else is correct to hand over (CIRISServer#673). A person's code comes from
`GET /v1/self/contact-code` and from no other route (CIRISServer, 2026-12-05). The
node-code answer (`GET /v1/federation/node-code`) also has a `contact_code` member, and
it names a NODE: it is for adding a device and for claiming one. Pasted into People's
add it answers 200 with `kind: node`, there is no person to chat with, and opening a
chat is refused (`membership.invitee_has_no_binding_key` today, 400
`chat.contact_is_a_node` from the next wheel). People says so in a plain line and does
not draw a contact (CSD-005 §2.1), and the screen that shows the node code labels it
"This device's code" and says it is not a contact code
(`network.identity_card.device_code_title`, `device_code_hint`). A bare fed-ID, and a
person's code that names no device, resolve only when the adder's node already holds an
owner binding that person addressed to its owner, or one of its linked nodes (the
canonical group by default) serves that person's announce package; otherwise People's
add answers 404 `contacts.unknown_fed_id` (CIRISServer v0.7.5 `add_contact_for_owner`,
`src/contacts_chat.rs:1043-1114`: a person's code naming no device is turned into
their bare ID at `:1043-1048`, read from source). `POST /v1/self/identity`
returns a person's `fedcode` only at mint, before any node exists to name.

**What this code is, and what People takes.** The route answers a CIRIS-V4 person's
code (`FedCodeE2::user`, `format: fedcode-e2`) or refuses; it has no earlier form and
no fallback, whether or not this node's mesh runs (without a running, announced mesh
the code simply names no device). People's add decodes only a V4 code: a bare ID
(`urn:ietf:params:oauth:ckt:sha-256:…`) is looked up as above, and anything else goes to
`dial_hints_of_code` (`src/contacts_chat.rs:1325-1366`), where an earlier form is refused
400 `contacts.code_without_pqc_commitment` (`:1343-1349`) and a string that is not a
`CIRIS-V4` code is refused 404 `contacts.unknown_fed_id`, "not a CIRIS-V4 code"
(`:1352-1358`). So every
code this card draws is one People's add can read; whether it reaches the person is
the device question below.

Serves **Contextual Integrity** through CC 2.6.8 (FedCode). A `user` code "is the
owner's identity; the owner's nodes and transport are optional. A code that
carries them resolves with no directory … A code that carries none resolves
through the federation directory" via `nodes_owned_by`. Three consequences
shape this card:

* **Which devices go in is the person's choice.** A code names devices, and a
  code can be passed on, so it discloses which devices are yours to whoever ends
  up holding it. That is why there is a picker and not a fixed list. (The
  default is all announced devices.)
* **Only an announced device can go in.** CC 2.6.8 constraint 2: a code "carries
  **lightnet** facts only — federation-scope identity that already announces".
  The node's refusal for a private device, `self.node_not_announced`, is that
  constraint enforced, and the card shows it as a fact about the device, not as
  an error. On v0.7.5 "announced" means, for the code, that this node's mesh
  started announced, which the kept first-run choice decides, and not that its
  owner binding is at `federation` (CIRISServer#1059; §2).
* **A code with no devices only works for people you can already be found
  through.** The directory only knows people with at least one announced device,
  so when nothing is announced a no-device code reaches no one. The card says
  so and steers toward fixing it.

A FedCode is unsigned (CC 2.6.8(e)). The card must not present it as a
credential or as proof of anything. It is an address.

## 2. Surface (what)

```yaml csd:surface
surface: contacts
screen: Contacts
```

A card on People (the Contacts surface, CSD-005), opened from the People header
by `proposed:btn_contact_code_open` and shown as `proposed:card_contact_code`.
The control is a labelled button, "Share my code" (`mobile.contact_code_open`), beside
Add contact and drawn the same way: a bare glyph in the People header went unfound
(Eric, 2026-12-05; the add control had the same history, CIRISClient#187).
It lives in People because that is where the person you are adding stands next
to you: one phone shows this card and the other scans it into Add contact
(CSD-005). The code is the same in every circle, since it names the person and
not an audience. It is one card reached from every circle's People tab, not
five cards.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:own_display_name
    use: display-only
    type: string
    example: "mooreericnyc"
    renders: "at the top of the card, under 'Your federation ID name', the name the node serves (`GET /v1/self/name` `display_name`, server 0.6.7+, `src/names.rs`; the label typed when the key was made is adopted the first time it is read), with the ID's short form (`9UyQcGYm…0123`, mono) under it. No name is 'No name yet', never the key. Shared with Devices & keys (CSD-037): `OwnIdentityBlock`, CIRISClient#405"
    tag: txt_own_id_name
  - ceg: x_private:own_id_forms
    use: display-only
    type: string
    example: "Copy name · Copy short form · Copy long code · Copy full ID"
    renders: "one copy button per form a person hands out: the name (`btn_own_id_copy_name`), the short form (the code naming no device, `?nodes=none`, `btn_own_id_copy_short`), the long code (every reachable device, `nodes` absent, `btn_own_id_copy_long`), the full ID (`urn:ietf:params:oauth:ckt:sha-256:…`, `btn_own_id_copy_urn`). The full ID is only ever behind its button (#406). 'Copied.' (`txt_own_id_copied`) after a press"
    tag: btn_own_id_copy_urn
  - ceg: x_private:own_display_name_rename
    use: emit
    type: string
    example: "Eric"
    renders: "Rename (`btn_own_id_rename`) opens the field (`input_own_id_name`) and Save name (`btn_own_id_rename_save`); Save opens a confirm (`sheet_own_id_rename`) whose three facts are the new name, who sees it ('Everyone you share a chat with': the node writes it into each room the person is in, `src/names.rs`) and who does not; only its confirm (`btn_own_id_rename_confirm`) sends `PUT /v1/self/name {display_name}`. A refusal is said by id (`names.not_a_name`, `names.store_unavailable`), no answer as 'may not have changed' (`txt_own_id_rename_outcome`)"
    tag: btn_own_id_rename
  - ceg: x_private:contact_code
    use: display-only
    type: string
    example: "CIRIS-V4-AB12-CD34-…"
    renders: "the person's code in mono, grouped in fours (the CC 2.6.8 display form), with Copy beside it. The route returns it as `code` (grouped, shown as text) and `qr_payload` (ungrouped, the same code), with `format: fedcode-e2`; the code starts `CIRIS-V4-`"
    tag: text_contact_code
  - ceg: x_private:contact_code_qr
    use: display-only
    type: string
    example: "CIRIS-V4-AB12CD34…"
    renders: "a real, scannable QR of the UNGROUPED form (`qr_payload`; CC 2.6.8: 'the QR form is ungrouped'), drawn by the QrCode primitive (`ui/primitives/QrCode.kt`, PR #99). contentDescription reads 'Your contact code as a QR'"
    tag: qr_contact_code
  - ceg: x_private:contact_code_nodes_param
    use: emit
    type: "enum[all,list,none]"
    example: "all"
    renders: "three choices: 'All my reachable devices' (default: `nodes` absent = every announced node), 'Choose devices' (`nodes` = the ticked comma list), 'No devices' (`nodes=none`) — `src/self_devices.rs:695-731` (0.5.218; v0.7.5 `:1289-1320`). Tagged `opt_contact_code_nodes_all`, `opt_contact_code_nodes_list` and `opt_contact_code_nodes_none`"
    tag: opt_contact_code_nodes_all
    assert:
      one_of: {opt_contact_code_nodes_all: [all, list, none]}
  - ceg: x_private:available_nodes
    use: display-only
    type: "list[string]"
    example: ["node-phone"]
    renders: "one row per device in `available_nodes` (`{node_key_id, label?, announced, has_transport?, this_node}`): its label if any, else its node key id middle-truncated, and a tick box. `available_nodes` holds ONLY announced devices (0.5.218 `announced_nodes_of`, `:691`; on v0.7.5 this node alone, when its running mesh started announced, `:1284-1288`), so every row here is reachable"
    tag: "row_contact_code_node_*"
  - ceg: "ownership:{relation}:{target_kind}:{version}"
    bind: {relation: responsible_party, target_kind: node, version: v1}
    use: display-only
    type: string
    example: "federation"
    renders: "under the picker, one line: 'Only reachable devices can go in a code. Your other devices are private.' Private devices are not listed here at all. CC 2.6.8 constraint 2 asks that a device's owner-binding be widened to federation (POST /v1/federation/announce, per device, #655); on v0.7.5 the code offers this node when its mesh started announced, from the kept first-run choice (CIRISServer#1059, §2)"
    tag: text_contact_code_private_note
  - ceg: x_private:included_nodes
    use: display-only
    type: "list[string]"
    example: ["node-phone", "node-laptop"]
    renders: "under the QR: 'This code includes 2 devices: Phone, Laptop.' Read back from the node's `included_nodes` (`{key_id, transport_identity_hex, dial_hints}`), not echoed from the picker, so the sentence says what the code actually carries; `reachable_without_directory` is whether a stranger can reach you from this code alone. `nodes_without_transport` is kept for the 0.5 shape and is always `[]` on v0.7.5 (`src/self_devices.rs:1379`), so its line is never drawn there"
    tag: text_contact_code_included
  - ceg: x_private:refusal_reason_id
    use: display-only
    type: "enum[self.node_not_announced,self.contact_code_unencodable,self.owner_session_required,self.store_unavailable,self.bad_request]"
    example: "self.node_not_announced"
    renders: "by id, from the bundle (`en.json` `self.*`, PR #113). `node_not_announced` (400): 'That device isn't reachable, so it can't go in a code.' — the picker never offers a private device, so this arrives only when the list went stale, and the card reads the list again and draws the code for what is left with this line above it (`recoverFromStalePicker`). The others render in `contact_code_error`, as CIRISServer v0.7.5 answers them (`src/self_devices.rs:1263-1385`): `contact_code_unencodable` (409: the owner is not an edition-2 identity, or the code would not encode), the gate's `owner_session_required` (401, 403) and `store_unavailable` (503), and `bad_request` (400, a `nodes` list empty after trimming, which the client never sends). A 0.5.218 node also refused `self.contact_code_owner_key_absent`, `_not_a_person`, `_key_not_derived` and `_no_pqc_half`; v0.7.5 sends none of them"
    tag: contact_code_refusal
```

**What the card says about sharing.** One line under the QR: "Anyone with this
code can ask to add you, and can see which of your devices it names." The
second half is CC 2.1's point about rosters ("never globally enumerable") made
concrete. The person is making a disclosure, and it is theirs to make.

```yaml csd:states
populated: {tag: card_contact_code, renders: "the QR, the code, Copy, the device picker and the included sentence; `btn_contact_code_close` shuts it"}
empty:     {tag: contact_code_unreachable, renders: "No one can find you with this yet: none of your devices is reachable. Make this device reachable, or share a code that includes it. With `btn_contact_code_make_reachable` behind a confirm, and one line reporting the announce: done (what the node did, with no promise about the next start, CIRISServer#1059), refused by its id, or not known with what the binding read found (§2.1). NO QR is drawn in this state: a code that resolves to nobody is not shown as if it worked"}
loading:   {tag: contact_code_loading, renders: "the card frame with a progress affordance and no sentence, and no QR placeholder"}
error:     {tag: contact_code_error, renders: "'Could not get your contact code.' with the node's reason by id. A read that got no answer, or a status with no reason id (a 404 with no body included), is the same error with 'No answer came back for your contact code. Close this and try again.' (`mobile.contact_code_no_answer`): every node serves this route, so it is a read that failed and never a fact about the node"}
```

**`empty` is a decision, not a missing case.** When `available_nodes` is empty
(nothing announced), the default (`nodes` absent = all announced) and `nodes=none`
produce the same thing: a code with no devices, which CC 2.6.8 resolves through
a directory that does not list this person. The node would mint it. The card
declines to present it. "Share a code that includes it" in the copy only has a
way out once a device is announced, since `self.node_not_announced` refuses a
private one, so the button here is the announce act and not the picker.

**On v0.7.5 the button does not put this device in a code** (CIRISServer#1059, read
from source). The code read offers this node only when the running mesh started
announced (`src/self_devices.rs:1284-1288`, `src/mesh_runtime.rs:1163-1166`), and the
mesh takes that flag once, when it starts, from the kept first-run choice
(`src/compose.rs:960`, `:981`). `POST /v1/federation/announce` has the owner sign a new
owner binding of this device at `federation` and sets `net.announce_ownership`, which the mesh's start
does not read on v0.7.5; it does not change the kept choice. So after a done announce
the code read still offers no device, and after a restart too. The card does not
promise anything at the next start: its done line says what the announce did (your
ownership of this device is now stated to the whole federation) and that it does not
yet put this device in a code.

**Since v0.7.7 the announce also keeps the first-run choice** (CIRISServer#1059,
`src/setup_options.rs` `keep_announce`), so this device can go in a code once its mesh has
started again. The answer says each half: `mesh_announced`, the mesh that runs now is
announced, which alone puts this device in a code; `next_start_announced`, its next start
will be; `announce_choice_kept`, this announce changed the choice. The done line may promise
the next start only where `next_start_announced` is true. An earlier node sends none of the
three, and there nothing is promised. A device whose kept choice is anonymous refuses the
announce before anything is signed (409 `setup_anonymous_requires_unannounced`), and the
line then says why: an anonymous device can't be made reachable. Open question 2.

**Make this device reachable is confirmed.** Its press has the owner sign a new owner
binding of this device at `federation`, the whole federation
(`POST /v1/federation/announce`, §3), and the mail pass the announce starts then signs
the person's device occurrence at `federation` too (§3). The new binding is a fresh
`delegates_to` beside the `self` one, which stays, and deliberately not a `supersedes`
(`promote_owner_binding_to_federation`, CIRISServer v0.7.5
`src/auth/ownership.rs:1584-1598`, `:1706-1725`): the row is the family's `authorize`.
CC's table confirms the first row (`ownership:{relation}:{target_kind}:{version}`
authorize: `confirm` when it widens, and `federation` entered from People widens) and
the second always (`identity:occurrence` attest), both in
`packaging/model/transitions.json`. So the
button opens a confirm that says what it does, and only the confirm sends it. The
answer is said in one of three lines under the button: done; refused, by the node's
reason id; or not known, when no answer came, and the card then asks the node whether
the binding was recorded (`GET /v1/federation/people/{fed_id}/nodes`, §3). The first
run sends the same row from the answer given on its Private step (CSD-147,
`confirm: held`); whether that answer also covers this button is open question 1.

### 2.1 The screen as a function of its inputs (CSD/5)

The card is two files, one screen: `ContactCodeCard.kt` draws the code, the picker
and the unreachable state from `ContactsViewModel`; `OwnIdentityBlock.kt`, which
`CIRISApp.kt` hands the card as `ownBlock`, draws who the code is (the name, the
short key, the copy buttons and the rename) from `OwnIdentityViewModel`. CSD-037
draws the same block on Devices & keys and leaves its rows to this card. CSD-005 owns
the People header that opens and closes the card (`code_open`): the card replaces
People's body while it is open (`ContactsScreen.kt`), so this model starts with the
card open and nothing asked, and Close leaves it.

```yaml csd:inputs
local:
  # The picker (ContactCodeNodes): every reachable device (`nodes` absent, the default), the ticked devices (a comma
  # list), or no device (`nodes=none`). It starts at all; a Close keeps the choice and the ticks (closeContactCode),
  # and they go back to all only when the node or the session changes (dropContactCode). The model starts at all.
  # Which devices are ticked is not a model value (CSD5 section 6, item 3): ticking one IS choosing devices, so a
  # tick sets `list` and asks the code again (toggleContactCodeNode).
  nodes:         {type: enum, values: [all, list, none]}
  # What the last Make this device reachable left under the button. `refused` is the node's answer by its id;
  # `failed` is no answer, never drawn as a refusal.
  reach_result:  {type: enum, values: [none, done, refused, failed], keyed_on: reason_id}
  # The rename (OwnRename): the field is open, what is typed in it, and what the last PUT left.
  renaming:      {type: bool}
  draft:         {type: text, lives_while: renaming}
  rename_result: {type: enum, values: [none, done, refused, failed], keyed_on: reason_id}
  # A copy button of the identity block was pressed: 'Copied.' (txt_own_id_copied) until the card closes.
  own_copied:    {type: bool}
reads:
  # GET {nodeUrl}/v1/self/contact-code?nodes=<the choice> (ContactsViewModel.loadContactCode; CIRISServer v0.7.5
  # `contact_code`, src/self_devices.rs:1263, routed :1561). No `via:`: getContactCode calls client.get(url) on a URL
  # contactCodeUrl builds, and the route map keys it `? /v1/self/contact-code` (no verb it can read).
  # The gate admits the owner and a delegated session, a read (:1268-1272); its refusals carry a reason_id
  # (`self.owner_session_required` 401/403, `self.store_unavailable` 503, :115-137, :159-166). Then:
  #   ready: 200 {key_id, code, qr_payload, format: fedcode-e2, available_nodes, included_nodes,
  #     nodes_without_transport: [], reachable_without_directory} (:1365-1382) with at least one device in
  #     `available_nodes`. On v0.7.5 that is this node alone, when its mesh started announced (:1284-1288): the
  #     view model draws the code only then (publishContactCode).
  #   unreachable: the same 200 with `available_nodes` empty. The node would mint a code naming no device; the card
  #     does not show it (section 2, `empty`).
  #   refused: 409 `self.contact_code_unencodable` (the owner is not an edition-2 identity, :1275-1282, or the code
  #     does not encode, :1355-1364), or the gate's refusals above. An empty `nodes=` list is 400 `self.bad_request`
  #     (:1297-1302); the client never sends one (contactCodeNodesQuery sends `none`).
  #   stale: `self.node_not_announced` (400, :1307-1318) refused a ticked device; the view model then reads the list
  #     again, drops what went private, reads the code for what is left (recoverFromStalePicker) and draws it with
  #     the refusal above it. Modelled as one answer of this read: a code, with the refusal line.
  # A status with no reason id (a bare 404 included), a timeout or a body that does not decode is `failed`: every
  # node serves this route, so it is a read that failed, never a fact about the node.
  code:
    of: [nodes]
    carries:
      kind:  {type: enum, values: [ready, unreachable, refused], keyed_on: reason_id}
      stale: {type: bool, facet: data}
    where:
      # The refusal line is drawn beside a code (Populated); after a recovery that finds no device the card is the
      # unreachable one, with no line.
      - "code.kind = ready or not code.stale"
  # GET {nodeUrl}/v1/self/name (OwnIdentityViewModel.load; CIRISServer v0.7.5 src/names.rs:150-162, routed :260):
  # 200 {display_name, source, of}; `of` is the owner's key, which the short form and Copy full ID draw. `named`:
  # a display_name; `unnamed`: null (none stated and no label kept from the mint). `refused`: the owner gate's ids
  # (contacts_chat::require_owner, `auth.owner_gate.*`).
  name:
    via: {verb: GET, path: /v1/self/name}
    of: []
    carries:
      kind: {type: enum, values: [named, unnamed, refused], keyed_on: reason_id}
  # The two codes the identity block copies: GET contact-code with `nodes` absent (the long code) and `nodes=none`
  # (the short form). The same route and answers as `code`; only the code string is kept (OwnIdentityViewModel.readCode).
  # No `via:`, for the reason `code` has none.
  long_code:
    of: []
    carries:
      kind: {type: enum, values: [code, refused], keyed_on: reason_id}
  short_code:
    of: []
    carries:
      kind: {type: enum, values: [code, refused], keyed_on: reason_id}
  # After an announce that got no answer: was this device's owner binding placed at federation? GET
  # /v1/federation/people/{fed_id}/nodes with the owner's key (CIRISServer v0.7.5 `person_nodes`,
  # src/federation_peers.rs:538-565, routed :765-768; public): 200 {nodes: [...]}, the nodes whose owner binding from
  # this person is federation-placed (`announced_nodes_of`, src/auth/ownership.rs:2176-2191). `has_this`: this node's
  # key is in it, so the binding is at federation and another announce would sign nothing. `refused`: 501
  # `federation.people_nodes_not_in_62` or 503 `federation.people_nodes_unavailable`, said as not known. The client
  # makes no such call (gap announce-no-reread).
  bound:
    via: none
    gap: announce-no-reread
    of: []
    carries:
      kind:     {type: enum, values: [listed, refused], keyed_on: reason_id}
      has_this: {type: bool, facet: data}
    where:
      - "bound.kind = listed or not bound.has_this"
writes:
  # POST {nodeUrl}/v1/federation/announce (CIRISServer v0.7.5 `announce_self_handler`, src/claim_remote.rs:1759,
  # routed :1998): the owner signs a new owner binding of this node at `federation` (promote_owner_binding_to_federation;
  # nothing is signed when it is already there, :1785-1795) and sets `net.announce_ownership`; the mail pass it pokes
  # (:1868) then signs the person's device occurrence at `federation` (src/rooms.rs:4998), an `identity:occurrence`
  # attest whose cell confirms always. The binding is a FRESH delegates_to at federation beside the `self` one, not
  # a supersedes (src/auth/ownership.rs:1584-1598, :1706-1725): the family's `authorize`, which widens from People,
  # so the cell confirms it (CSD-132's announce of an owned node is the same row).
  # Since v0.7.7: 409 `setup_anonymous_requires_unannounced` from a device whose kept choice is anonymous (:1808-1817).
  # Refusals: 409 `federation.announce_refused` or a held change's token, 500 `federation.announce_failed`
  # (:1829-1843); the owner gate's 401/403/503, the delegate's `delegation_denied`, the 503 "no federation ID" and two
  # 500s carry no reason_id (CIRISServer#1058). Kept pending while it runs: the button is disabled and says so.
  announce: {via: {verb: POST, path: /v1/federation/announce}, sends: [], row: {family: "ownership:{relation}:{target_kind}:{version}", verb: authorize, scope: federation}, entered_at: self, confirm: true, in_flight: true, observed_by: bound}
  # PUT {nodeUrl}/v1/self/name {display_name} (src/names.rs:164-190): kept on this node, then a `chat:name:v1` row
  # into each room the person is in, signed by their key there (Rooms::publish_name, src/rooms.rs:2309-2349). A room
  # is a community, entered here from People, which is no room: it widens, and the cell confirms it. Refusals:
  # `names.malformed_body`, `names.not_a_name` (400), `names.store_unavailable` (503), the owner gate's ids.
  rename: {via: {verb: PUT, path: /v1/self/name}, sends: [draft], row: {family: "chat:*", verb: attest, scope: community}, entered_at: self, confirm: true, observed_by: name}
defs:
  shown:     "code = ok and code.kind = ready"
  unreach:   "code = ok and code.kind = unreachable"
  own_known: "name = ok and name.kind != refused"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ContactCodeCard.kt
  # Who the code is (CIRISClient#405), drawn inside the card above its state.
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/OwnIdentityBlock.kt
instances:
  # ── The code read, one block. Its loading, error and unreachable bodies and the populated card each carry a tag of
  # their own today; a refusal and no answer are both drawn under contact_code_error, the first by its id. ──
  - id: share_code
    primitive: StateBlock
    of: code
    states:
      idle:      "code = idle"
      loading:   "code = pending"
      error:     "code = failed"
      refused:   "code = ok and code.kind = refused"
      empty:     unreach
      populated: shown
    was: {loading: contact_code_loading, error: contact_code_error, refused: contact_code_error, empty: contact_code_unreachable, populated: card_contact_code}
  # self.node_not_announced, said above the code that is true now ('Your list of reachable devices was reloaded').
  - {id: share_stale, primitive: FieldRow, of: code, present: "shown and code.stale", was: contact_code_refusal}
  - {id: share_qr, primitive: QrCode, prefix: qr, of: code, present: shown, was: qr_contact_code}
  - {id: share_text, primitive: FieldRow, of: code, present: shown, was: text_contact_code}
  # 'This code includes 1 device: Phone.', read back from `included_nodes`, never from the picker.
  - {id: share_included, primitive: FieldRow, of: code, present: shown, was: text_contact_code_included}
  # 'Anyone with this code can ask to add you, and can see which of your devices it names.' (untagged today)
  - {id: share_disclosure, primitive: FieldRow, present: shown}
  - {id: share_nodes, primitive: Choice, var: nodes, present: shown, on_change: [{ask: code}], was: [opt_contact_code_nodes_all, opt_contact_code_nodes_list, opt_contact_code_nodes_none]}
  - {id: share_private_note, primitive: FieldRow, present: shown, was: text_contact_code_private_note}
  # ── Nothing is reachable: the button, and one line for what the last announce left. ──
  - {id: share_reach_done, primitive: FieldRow, present: "unreach and reach_result in [done, refused]", was: text_contact_code_reachable_status}
  - {id: share_reach_unknown, primitive: FieldRow, present: "unreach and reach_result = failed"}
  # What the binding read found after an announce with no answer: placed at federation, or not.
  - {id: share_reach_checked, primitive: FieldRow, of: bound, present: "unreach and reach_result = failed and bound = ok and bound.kind = listed"}
  # Three facts: what it signs (your ownership of this device, stated again to the whole federation), who can then
  # see it (anyone in the federation), and what it does not do yet (put this device in a code, #1059).
  - id: share_reach_sheet
    primitive: ConfirmSheet
    while: "unreach and announce != pending"
    confirm:
      - issue: announce
        on_ok:      [{set: {reach_result: done}}, {ask: code}]
        on_refused: [{set: {reach_result: refused}}]
        on_fail:    [{set: {reach_result: failed}}, {ask: bound}]
  # ── Who the code is: OwnIdentityBlock. ──
  - {id: own_block, primitive: CardShell, was: card_own_identity}
  # 'Your federation ID name', then the name the node serves; 'No name yet' when it states none.
  - id: own_name
    primitive: StateBlock
    of: name
    states:
      idle:      "name = idle"
      loading:   "name = pending"
      error:     "name = failed"
      refused:   "name = ok and name.kind = refused"
      empty:     "name = ok and name.kind = unnamed"
      populated: "name = ok and name.kind = named"
    was: {idle: txt_own_id_name, loading: txt_own_id_name, error: txt_own_id_name, refused: txt_own_id_name, empty: txt_own_id_name, populated: txt_own_id_name}
  # The key's short form, in mono, under the name.
  - {id: own_short, primitive: FieldRow, of: name, present: own_known, was: txt_own_id_short}
  - {id: own_copied_line, primitive: FieldRow, present: own_copied, was: txt_own_id_copied}
  - {id: own_draft, primitive: Field, var: draft, present: renaming, was: input_own_id_name}
  # 'Your name is now X.', the node's refusal by its id, or 'No answer came back, so your name may not have changed.'
  - {id: own_rename_outcome, primitive: FieldRow, present: "rename_result != none and not renaming", was: txt_own_id_rename_outcome}
  # Three facts: the new name, who sees it ('Everyone you share a chat with'), who does not.
  - id: own_rename_sheet
    primitive: ConfirmSheet
    while: "renaming and draft != blank"
    shows: [draft]
    was: {root: sheet_own_id_rename, note: own_id_rename_note, fact_1: own_id_rename_fact_1, fact_2: own_id_rename_fact_2, fact_3: own_id_rename_fact_3, confirm: btn_own_id_rename_confirm}
    confirm:
      - issue: rename
        on_ok:      [{set: {renaming: false, rename_result: done}}]
        on_refused: [{set: {renaming: false, rename_result: refused}}]
        on_fail:    [{set: {renaming: false, rename_result: failed}}, {ask: name}]
    # The sheet's Cancel closes the rename too (onDismiss = OwnIdentityViewModel.cancel).
    cancel: [{set: {renaming: false, rename_result: none}}]
```

```yaml csd:acts
acts:
  # Not a press: opening the card asks the code (openContactCode), and the block asks the name and both codes when it
  # is drawn (CIRISApp.kt, LaunchedEffect(Unit) { ownIdentityViewModel.load() }). Offered once, while nothing is asked.
  - {id: share_load, present: "code = idle", effect: [{ask: code}, {ask: name}, {ask: long_code}, {ask: short_code}]}
  - {id: share_close, effect: [{leave: true}], was: btn_contact_code_close}
  - {id: share_copy, present: shown, effect: [], was: btn_contact_code_copy}
  # One chip per device the node offers (`available_nodes`); a press ticks or unticks it, never past 16 (CC 2.6.8
  # constraint 3), makes the choice `list` and asks the code again.
  - {id: share_node, per: node, present: shown, effect: [{set: {nodes: list}}, {ask: code}], was: "row_contact_code_node_$nodeKeyId"}
  # Disabled while the announce runs; its label then says 'Making this device reachable…'.
  - {id: share_reach, present: unreach, enabled: "announce != pending", reason: mobile.contact_code_make_reachable_busy, effect: [{open: share_reach_sheet}], was: btn_contact_code_make_reachable}
  - {id: own_copy_name, present: "name = ok and name.kind = named", effect: [{set: {own_copied: true}}], was: btn_own_id_copy_name}
  - {id: own_copy_short, present: "short_code = ok and short_code.kind = code", effect: [{set: {own_copied: true}}], was: btn_own_id_copy_short}
  - {id: own_copy_long, present: "long_code = ok and long_code.kind = code", effect: [{set: {own_copied: true}}], was: btn_own_id_copy_long}
  - {id: own_copy_urn, present: own_known, effect: [{set: {own_copied: true}}], was: btn_own_id_copy_urn}
  # The field opens holding the current name, and Save stays disabled until it differs: modelled as blank.
  - {id: own_rename, present: "own_known and not renaming", effect: [{set: {renaming: true, draft: blank, rename_result: none}}], was: btn_own_id_rename}
  # The sheet's Cancel draws the same tag today (gap rename-cancel-tag-twice); this act claims the field's.
  - {id: own_rename_cancel, present: renaming, effect: [{set: {renaming: false, rename_result: none}}], was: btn_own_id_rename_cancel}
  - {id: own_rename_save, present: renaming, enabled: "draft != blank", reason: names.not_a_name, effect: [{open: own_rename_sheet}], was: btn_own_id_rename_save}
```

**Reading the blocks.** The card asks for the code as it opens, and the block above it
asks for the person's name and the two codes it copies. The code is one block in one
state: loading, an error when no answer came, refused by the node's id, unreachable
when the node offers no device, or the code. Only the code draws a QR, the code as
text, Copy, the picker and the device chips; unreachable draws Make this device
reachable instead, and never a QR. Every choice in the picker, and every tick of a
device, asks the code again, and nothing of the old answer stays drawn while it is out.
A ticked device the node no longer offers is refused by id; the card reads the list
again and draws the code for what is left, with the refusal above it. Make this device
reachable opens a confirm, and only the confirm sends the announce; while it runs the
button is disabled and says so. A done announce reads the code again; on v0.7.5 that
read still offers no device (CIRISServer#1059), so the card stays unreachable with the
done line under it. A refusal is said by its id. No answer is said as not known, and
the card asks the node whether the binding was placed and says what it found.

The block draws the name the node serves, "No name yet" when it states none, and the
key's short form. Each copy button is drawn only once the form it copies was read.
Rename opens a field; Save opens a confirm that names who will see the name, and only
its confirm sends it. Done, refused and not known are one line under the block. No
answer reads the name again.

**What the model leaves out.** Which devices are ticked (a set) and the 16-device cap;
on v0.7.5 the node offers this device at most, so the cap is unreachable. The Copy
button's "Copied" label, and the line `nodes_without_transport` would draw (always
`[]` on v0.7.5, :1379; no tag). The rename is not a write in flight: the field is drawn
disabled while the PUT is out, and its Cancel can close the field before the answer
comes, which then draws the outcome line anyway. The block's view model is the app's
and outlives the card (gap `own-block-holds-last-answer`); the model starts each
opening with nothing asked and the picker at all, though the code keeps the last
choice across a Close until the node or the session changes (any choice's code is one
the model reaches). An announce still out when the card is closed is not modelled: the
card has left (gap `announce-reopens-closed-card`).

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than what §2 and §2.1
say, with a pattern that holds while it is so. Closing a gap means deleting its entry
in the same commit.

```yaml csd:code_gaps
- id: announce-unconfirmed
  card: 'Make this device reachable opens a confirm that says what it does, and only its confirm sends POST /v1/federation/announce: the owner signs a new owner binding of this device at federation (an `ownership` authorize beside the `self` binding, which widens), and the person''s device occurrence follows at federation (`identity:occurrence` attest, confirmed always)'
  code: 'the button sends the announce at the press (onMakeReachable, ContactsViewModel.makeThisDeviceReachable), with no sheet in front of it'
  issue: 'CIRISClient#682'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ContactCodeCard.kt
  open_until: 'ConfirmSheet\('
- id: made-reachable-promises-next-boot
  card: 'a done announce is said as what the node did (the ownership of this device is stated to the whole federation) and that this device does not yet go in a code; the next start is promised only where the answer says so (`next_start_announced`, v0.7.7 and later), never by a node before it (section 2)'
  code: 'whatever the answer says, the done line is mobile.contact_code_made_reachable, "This device is reachable now. Its network address is announced the next time CIRIS starts on it.", and the card under it still says none of your devices is reachable. The first sentence is untrue since v0.6, whose mesh takes the choice when it starts; the second is true since v0.7.7 (CIRISServer#1059). The app reads none of the three members'
  issue: 'CIRISClient#718'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'next_start_announced'
- id: reach-outcome-not-told-apart
  card: 'an announce the node refused is said by its reason id, and one that got no answer says it is not known whether this device was made reachable: two lines, never one under the other''s tag and never in an exception''s words'
  code: 'every failure, a refusal or no answer, draws "Could not make this device reachable.", a refusal followed by the node''s own English, under text_contact_code_reachable_status. The bundle has no English for the node''s two ids, federation.announce_refused and federation.announce_failed (the rest of the route''s refusals carry none, CIRISServer#1058); for the third, setup_anonymous_requires_unannounced (since v0.7.7), its sentence is the one for setup ("Go back and turn joining off, or choose another option."), which fits no button here'
  issue: 'CIRISClient#718'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ContactCodeCard.kt
  open_while: 'localizedString\("mobile\.contact_code_make_reachable_failed"\) \+'
- id: announce-no-reread
  card: 'an announce that got no answer asks GET /v1/federation/people/{fed_id}/nodes with the owner''s key and says whether this node''s key is in it (the owner binding is at federation) or not; 501 federation.people_nodes_not_in_62 and 503 federation.people_nodes_unavailable are said as not known'
  code: 'no answer, like a refusal, sets the status to failed and reads nothing again; the client has no call to /v1/federation/people/{fed_id}/nodes'
  issue: 'CIRISClient#718'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_until: '/v1/federation/people/'
- id: code-refusal-not-its-own-state
  card: 'a code read the node refused is its own state, with the node''s reason by its id and nothing else; one that got no answer draws "No answer came back for your contact code. Close this and try again."'
  code: 'a refusal and no answer are both drawn under contact_code_error, and a refusal draws the node''s own English (its `error` or `detail`: key ids, an encoder token) under its id'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ContactCodeCard.kt
  open_while: 'detail = state\.detail\?\.takeIf \{ it\.isNotBlank\(\) \}'
- id: own-name-not-by-outcome
  card: 'the name line says loading until the name read answers, "No name yet" only when the node answered with no name, the node''s refusal by its id, and "could not be read" only when no answer came'
  code: 'before the read answers the line already says "No name yet" (a name of null and no failure), and a refusal and no answer both say "Your name could not be read from this device."'
  issue: 'CIRISClient#718'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/OwnIdentityBlock.kt
  open_while: 'if \(identity\.readFailed\) "mobile\.own_id_name_unread" else "mobile\.own_id_name_none"'
- id: own-block-holds-last-answer
  card: 'each opening of the card reads the name and both codes afresh, and nothing of an earlier answer is drawn while they are out or after one fails'
  code: 'OwnIdentityViewModel is the app''s, shared with Devices & keys (CSD-037): a later opening draws the last name, key and codes while the new reads are out, and keeps them when a read fails (a failed name read keeps name and keyId; a failed code read keeps the old code, which Copy long code still copies); the rename is kept too, so a field left open, or the last outcome line, is drawn again on the next opening or on Devices & keys'
  issue: 'CIRISClient#701'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/OwnIdentityViewModel.kt
  open_while: 'it\.copy\(loading = false, readFailed = true\)'
- id: announce-reopens-closed-card
  card: 'Close leaves the card: an announce still out when it closes changes nothing on People, and the card stays closed'
  code: 'closeContactCode resets the status but does not orphan the announce; when it answers, makeThisDeviceReachable sets Done and calls loadContactCode, which sets the code Loading and so draws the card again over People (its only check is the session epoch)'
  issue: 'CIRISClient#718'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ContactsViewModel.kt
  open_while: 'MakeReachableState\.Done\(done\.announceTakesEffect\)\s*loadContactCode\(\)'
- id: rename-no-reread
  card: 'a rename that got no answer reads the name again and draws what the node holds, beside the line that says it is not known whether the name changed'
  code: 'no answer draws "No answer came back, so your name may not have changed. Try again." and reads nothing'
  issue: 'CIRISClient#718'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/OwnIdentityViewModel.kt
  open_while: 'OwnRename\.Refused\(null, draft\)'
- id: rename-save-no-reason
  card: 'Save name, disabled while the field is blank or still holds the current name, draws why'
  code: 'the button is disabled and draws no reason; the bundle has no sentence for it, and the card names names.not_a_name, the closest key'
  issue: 'CIRISClient#718'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/OwnIdentityBlock.kt
  open_while: 'enabled = rename is OwnRename\.Editing && draft\.isNotBlank\(\)'
- id: rename-cancel-tag-twice
  card: 'the field''s Cancel and the confirm''s Cancel are two controls with two tags'
  code: 'the field''s Cancel is tagged btn_own_id_rename_cancel, and the ConfirmSheet with tagPrefix own_id_rename tags its Cancel btn_own_id_rename_cancel too; while the sheet is open both are drawn under one tag'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/OwnIdentityBlock.kt
  open_while: 'tag = "btn_own_id_rename_cancel"'
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| the contact code | `GET {nodeUrl}/v1/self/contact-code?nodes=` (owner session, at the NODE URL — `contactsNodeUrl`, which works on every agent version; reach through the agent works from agent 2.12.1, CIRISAgent#1213 closed by #1215): `nodes` absent = every announced device, a comma list = exactly those, `none` = the fed-ID only (resolved through the public directory) | CIRISServer | **0.5.218** (CIRISServer#673), then `src/self_devices.rs:611`, routed at `:869`; on v0.7.5 `contact_code` is `src/self_devices.rs:1263`, routed at `:1561`, behind `owner_caller` with a delegate admitted (a read, `:1268-1272`). The route map cannot read this call's verb (`contactCodeUrl` builds the URL), so §2.1's reads name no `via:` |
| `nodes` encoding | comma list, trimmed, sorted, deduped; an empty list after trimming is 400 `self.bad_request` (v0.7.5 `:1289-1306`) | CIRISServer | readable |
| which devices can go in | on v0.7.5 only this node: `available_nodes` is the running mesh filtered by `announced()`, a flag the mesh takes when it starts from the kept first-run choice (`src/self_devices.rs:1284-1288`, `src/mesh_runtime.rs:1163-1166`, `src/compose.rs:960`, `:981`), and every entry says `announced`, `has_transport` and `this_node` true | CIRISServer | readable; CIRISServer#1059 asks which fact should decide it |
| the response | `key_id`, `code`, `qr_payload`, `format` (`fedcode-e2`), `available_nodes[{node_key_id,label?,announced,has_transport?,this_node}]`, `included_nodes[{key_id,dial_hints,transport_identity_hex}]`, `nodes_without_transport[]`, `reachable_without_directory` (as answered by ciris-server 0.6.0, server e06b8e71, 2026-12-05: `?nodes=none` answers `included_nodes: []` and `reachable_without_directory: false`; an empty `nodes=` is 400 `self.bad_request`) | CIRISServer | readable; decoded 1:1 by `ContactCodeResponse` (`ContactCodeWireTest`) |
| refusal for a private or foreign device | `self.node_not_announced` (400, detail names the refused ids) | CIRISServer | readable (0.5.218 `:716-728`; v0.7.5 `:1307-1318`); bundle key present |
| refusals about this identity | v0.7.5: `self.contact_code_unencodable` (409), when the owner is not an edition-2 identity or the code does not encode (`:1275-1282`, `:1355-1364`); the gate's `self.owner_session_required` (401, 403) and `self.store_unavailable` (503). 0.5.218 also sent `self.contact_code_owner_key_absent`, `self.contact_code_not_a_person`, `self.contact_code_key_not_derived`, `self.contact_code_no_pqc_half` (400s) | CIRISServer | readable; bundle keys present |
| make this device reachable | `POST /v1/federation/announce` | CIRISServer | **live**: v0.7.5 `announce_self_handler`, `src/claim_remote.rs:1759`, routed at `:1998`, owner session (SYSTEM_ADMIN), idempotent. The owner signs a new owner binding of this node at `federation`, a fresh `delegates_to` beside the `self` one and not a `supersedes` (`promote_owner_binding_to_federation`, `src/auth/ownership.rs:1584-1598`; nothing is signed when it is already there, `:1785-1795`) and sets `net.announce_ownership`; the answer says `announce_takes_effect: "next_boot"` (`:1918`). On v0.7.5 the mesh's start does not read that key: it reads the kept first-run choice, which the announce does not change, so neither now nor after a restart does the code read offer this device; since v0.7.7 the announce keeps that choice too, and its answer says `mesh_announced`, `next_start_announced` and `announce_choice_kept` (CIRISServer#1059). The mail pass it starts (`room_mail::poke`, `:1868`) then signs the person's device occurrence at `federation` (`ensure_federation_device_occurrence`, `src/rooms.rs:4998`). Refusals with an id: 409 `federation.announce_refused` or a held change's token, 500 `federation.announce_failed` (`:1829-1843`); the bundle has no English for either. The owner gate's 401/403/503, a delegate's `delegation_denied`, the 503 "no federation ID on this node" and two 500s carry no `reason_id` (CIRISServer#1058). The card says what the node did, and promises nothing at the next start |
| was the announce recorded | `GET /v1/federation/people/{fed_id}/nodes` with the owner's key: `{nodes}`, the nodes whose owner binding from that person is placed at `federation`; 501 `federation.people_nodes_not_in_62`, 503 `federation.people_nodes_unavailable` | CIRISServer | v0.7.5 `person_nodes`, `src/federation_peers.rs:538-565`, routed at `:765-768`, public (`announced_nodes_of`, `src/auth/ownership.rs:2176-2191`). Asked after an announce that got no answer; this node's key in `nodes` means the binding is at `federation`. The client makes no such call (gap `announce-no-reread`) |
| 16-device cap | CC 2.6.8 constraint 3: `node_count ≤ 16`, payload ≤ 1024 bytes | CIRISServer (encoder) | the route neither truncates nor refuses a count: it hands the chosen set to `fedcode::encode`, which fails past the payload bound and surfaces as `self.contact_code_unencodable` (409). The picker caps selection at 16 on this side, so the 409 is unreachable from the card |
| the QR | `QrCode(value, contentDescription, tag)` | CIRISClient | **live**: `ui/primitives/QrCode.kt`, drawn from `qr_payload` |
| copy to clipboard | platform clipboard | CIRISClient | live |
| the person's own name | `GET /v1/self/name` → `{display_name, source, of}`; `PUT /v1/self/name {display_name}` (owner session; `names.not_a_name` 400, `names.store_unavailable` 503) | CIRISServer `src/names.rs` (0.6.7) | live; `OwnIdentityViewModel` (`OwnIdentityViewModelTest`), CIRISClient#405 |
| the short form | `GET /v1/self/contact-code?nodes=none` (the code naming no device) | CIRISServer | live; read beside the long code for its copy button |

## 4. Flow (how)

Sign in on a node with one announced device (this one); open People, then
`btn_contact_code_open`.

```yaml
expect:
  state: populated
  visible: [card_contact_code, qr_contact_code, text_contact_code, btn_contact_code_copy, text_contact_code_included]
  matches: {text_contact_code: "^CIRIS-V4-[A-Z2-7-]+$"}
  count: {of: "row_contact_code_node_*", min: 1}
```

Click `btn_contact_code_copy`, paste it into `input_contacts_add_key` on a
second person's node, submit (CSD-005). The second node lists the first person
as a contact.

Choose `opt_contact_code_nodes_none`, then back to `opt_contact_code_nodes_all`:
the code changes and changes back, and `text_contact_code_included` follows it.

On a node where no device is announced:

```yaml
expect:
  state: empty
  visible: [contact_code_unreachable, btn_contact_code_make_reachable]
  absent: [qr_contact_code]
  text: {contact_code_unreachable: "none of your devices is reachable"}
```

Make a listed device private from another session, then tick it here: the
picker's list is stale, and the node refuses (in CI, a stub forces this, since
the picker never lists a private device):

```yaml
expect:
  visible: [contact_code_refusal]
  text: {contact_code_refusal: "isn't reachable"}
```

When the read gets no answer, or a status with no reason id (a 404 with no body included):

```yaml
expect:
  state: error
  visible: [contact_code_error]
  absent: [qr_contact_code]
```

## 5. QA plan

**`testable`.** The flow (`testing/flows/csd-092-share-contact-code.yaml`, floor `>=0.5.225`) passed on all five legs in five-platform run 36775704425 (node v0.5.217) — Linux, macOS and Windows desktop, the Android emulator and the iOS simulator. The tags are the client's at 0.5.225; the route is ciris-server 0.5.218's, so on an older node the flow drives the version fact — the card opens, names the version it needs ("0.5.218 or newer") and closes — and skips the populated, empty and refusal states. `StateBlock` registers its tag with the body and detail, not the title alone, so the tree shows that sentence. The flow closes its card whatever its verdict (`cleanup:`), because left open it would replace People's body for the flows after it.

**Observed and read.** The five-platform run above observed the card on node
v0.5.217. What §2, §2.1 and §3 say of a 0.6 node was read from source, CIRISServer
v0.7.5 (`src/self_devices.rs` `contact_code`, `src/claim_remote.rs`
`announce_self_handler`, `src/mesh_runtime.rs`, `src/compose.rs`, `src/names.rs`,
`src/federation_peers.rs` `person_nodes`, `src/contacts_chat.rs`), and from the client's
`ContactCodeCard.kt`, `OwnIdentityBlock.kt`, `ContactsViewModel` and
`OwnIdentityViewModel`; none of the `where:` clauses or branches was observed on a
running v0.7.5 node.

**CSD/5.** §2.1 is checked by `packaging/check_csd5.py`: 160,216 states (100,681
stored), 31 instances, 57 tags, no dead end. Its eleven `csd:code_gaps` (§2.2) are what
writing and reviewing it found.

**Platforms.** All five for the card. The copy → paste → contact round trip
needs two nodes and runs on desktop.

**The scan round trip.** Show this card on one client and scan it with
`proposed:btn_scan_contact_code` (CSD-005) on another. That needs a camera or
the QrScanAction primitive's test double. Until that double exists, the text
path (Copy → paste) is the tested path, and paste stays present on every
platform so that it always is one.

**Not tested here.** Whether a code handed on to a third person still works (it
does by construction; a FedCode is unsigned and anyone holding it can use it).
Whether the directory-only resolution works across a real federation (a
CIRISServer ladder concern). What an announce changes on the mesh: on v0.7.5 it does
not change what the code offers, now or after a restart (CIRISServer#1059).

## 6. Delta — card vs API vs CC

* **Card vs API.** Every response key of the route
  (`src/self_devices.rs:562-847`, 0.5.218; `:1365-1382` on v0.7.5) is decoded 1:1. Every node serves the route, so a 404
  with no reason id is a read that failed: the card shows `contact_code_error`
  and never says the node is too old (`ContactCodeState.Failed`). The announce's
  refusals carry an id only where the promote fails (CIRISServer#1058), and on v0.7.5
  the announce does not change what the code offers (CIRISServer#1059).
* **API vs CC.** CC 2.6.8 constraint 2 is the ground for
  `self.node_not_announced`, and the default (all announced devices) keeps
  within it. Constraint 3 (≤ 16 nodes, ≤ 1024 bytes) is enforced by the encoder,
  not the route: past the bound the node answers `self.contact_code_unencodable`
  (409), and the client's 16-device cap keeps the card from ever reaching it.
* **CC → card.** The disclosure line under the QR is not decoration. A code that
  names devices is a partial roster in someone else's hands, and CC 2.1 makes
  roster visibility "a one-way disclosure the member chooses".
* **Replaces a wrong answer.** The Network Identity card showed the owner's bare
  fed-ID as the thing to share (CIRISServer#673), and a stranger could not
  resolve it. That card should point here rather than offer the fed-ID as a
  contact handle.

## 7. Open questions

Each stays open until the one named answers it.

1. **Is the first run's answer the confirm for this announce?** The first run sends
   the same row, the owner binding at `federation`, from the answer given on its
   Private step and signed after the claim (CSD-147 `announce`, `confirm: held`; the
   step is CSD-083's, ruled visible-by-default by Eric on 2026-12-05). This button is a
   second door to that row, for a person who answered Private then. This card holds it
   to its own confirm (§2). Who decides: CIRISClient (Eric), under CC 4.5.13's
   held-answer rule.
2. **What the card says after an announce.** On v0.7.5 a done announce changes nothing
   for the code, not even after a restart (§2): the card still says "No one can find you
   with this yet: none of your devices is reachable", with the done line under it and the
   button offered again. Since v0.7.7 the next start is announced and the answer says so
   (CIRISServer#1059). The other way round, a node with no kept choice offers itself while
   its binding is still at `self`. Who decides: CIRISClient (Eric) for the done line's
   words, one for a next start that is announced and one for an earlier node.
3. **The announce's refusals with no id.** The owner gate, a delegate without the
   announce verb, a device that holds no key of the person (503) and two 500s answer
   with no `reason_id`, so the card can say they were refused but not why. Who decides:
   CIRISServer (#1058) for the ids; the card says each by its id once sent.
