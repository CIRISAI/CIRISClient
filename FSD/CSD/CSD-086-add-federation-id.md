# CSD-086 — Add Federation ID (the catch-up, not the wizard again)

**CSD**: CSD-086 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, B10
**Flow**: unwritten — the tags below are the contract the flow will drive

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**An owner who has a node but no federation identity gets one without redoing
first run.** Serves **CC 3.2** — the owner-binding is single-valued. A node
owned the legacy way (a password or provider sign-in on its ROOT account, and no
owner binding) has no binding to replace, so the re-root puts down its first
one: an `ownership` authorize at `self`, signed with the freshly minted fed-ID,
beside the ROOT account and its login, which stay (CIRISServer v0.7.5
`src/claim_remote.rs:1138-1149`, `:1239-1265`; read from source). It is not a
second claim: once the node reads an owner it refuses a binding by any other key
(`OwnedByAnother`, `src/auth/ownership.rs:770-776`). This card used to call the
re-root a supersede; the source writes no row it replaces, so §2.1 models the
row the route writes.

**A configured node is not a fresh one.** Sending a returning owner through
`Screen.Setup` because they happen to lack a fed-ID would run a one-time claim
against a node that is already claimed — the PIN no longer exists, and the
wizard's completion path reconfigures the runtime underneath them. This screen
is the catch-up that exists for exactly that state (`CIRISApp.kt:2572-2592`),
and the routing decides between the two on `isFirstRun`.

**The gate is the session, and that is the right gate.** Minting an identity for
an owner requires proving you are that owner — the same rule as entering as one.
`POST /v1/self/upgrade-owner` is owner-gated; `POST /v1/setup/claim-remote` is
PIN-gated and first-run-gated. Two states, two doors, and neither is a fallback
for the other.

## 2. Surface (what)

```yaml csd:surface
surface: null
screen: AddFederationId
flow_only: true
entry: "Login `btn_federation_create` on a configured node (CIRISApp.kt:6004-6029); the post-login catch-up effect, AUTOMATIC with no control (CIRISApp.kt:1458-1473); ManageNodes `btn_add_federation_id` (ManageNodesScreen.kt:535 → CIRISApp.kt:4638-4641)"
exit: "`addFederationIdReturnScreen` — wherever it was called from (CIRISApp.kt:543, :6269-6279). It interrupts; it does not relocate"
```

`screenToSurface` maps this Screen to `null` explicitly (`CIRISApp.kt:7623`),
and the destinations shell holds it under no destination
(`ShellDestination.kt:74-76`). CSD-080 §2 records why `flow_only:` is a checked
key.

**Three entries**, and only two of them are controls:

1. Login `btn_federation_create` on a configured node (`CIRISApp.kt:6004-6029`;
   on a fresh node the same button opens the wizard). Login holds no owner
   session, so every write below is refused from there (CSD-081
   `create-id-returns-past-login`).
2. The post-login catch-up effect — **automatic, no control**
   (`CIRISApp.kt:1458-1473`).
3. ManageNodes `btn_add_federation_id` (`ManageNodesScreen.kt:535` →
   `CIRISApp.kt:4638-4641`), drawn only while `ownerHasFedId == false`.

No nav hop — `AddFederationId` is flow-only (`screen_atlas.flow_only()`, held by
`testing/test_nav_map.py`). Unlike
every other card here it returns to wherever it was called from
(`addFederationIdReturnScreen`, `CIRISApp.kt:543`): Manage Nodes for entry 3,
`homeTarget()` (Chats, `CIRISApp.kt:487`) for entries 1 and 2. That is the shape
a catch-up should have: it interrupts, it does not relocate.

**Entry 2 has no control, and it is the one most easily lost.** Exactly when it
fires, read from `CIRISApp.kt:1458-1473` (read from source): the effect runs
each time `currentScreen`, `currentAccessToken` or `isHAAddonMode` changes, and
goes on only when the screen is `homeTarget()`, there is a session (or
`isHAAddonMode` — an ingress-header session keeps `currentAccessToken` null by
design) and the latch `fedIdCatchupPrompted` is not set. It then reads the
owned-nodes list again (`nodeSwitcherViewModel.reload()`), and pushes this
screen only when that answer says the node has no owner binding
(`ownerHasFedId == false`). **The latch is set only when it pushes.** So:

- until the catch-up has been shown once, every landing on home re-reads the
  list, and a read that failed (`ownerHasFedId == null`) pushes nothing and is
  tried again at the next landing;
- once it has been shown, it is never shown again in this run of the app, even
  if the person left without adding the ID, and even across a sign-out and a new
  sign-in: the latch is a `remember` of `CIRISApp` (`:544`) and is cleared only
  by the wizard's owner-sign-in hand-off (`:6251`), never by signing out;
- the next launch of the app starts with the latch clear.

It is keyed on the **probed landing screen**, not on `Screen.Interact`: a node
install's home is not Interact, and keyed on Interact a legacy owner with no
fed-ID would never be offered the catch-up (`CIRISApp.kt:1446-1457`). A flow
that only drives `btn_federation_create` never touches it.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:federation_label
    use: emit
    type: string
    example: "eric-moore-v1"
    renders: "the fed-ID name, with live validation below it (mobile.setup_fedid_label_required / _generic / _ok: 'Enter a name to create your federation ID.' / 'Please pick a unique name like firstname-lastname-v1. The generic default is not allowed.' / 'Looks good. This will be your federation ID name.'). The generic list is the same one the wizard uses, to avoid the ciris-client-user identity collision"
    tag: input_fed_label
  - ceg: "ownership:{relation}:{target_kind}:{version}"
    bind: {relation: responsible_party, target_kind: node, version: v1}
    use: display-only
    type: string
    example: "self"
    renders: "'Fed ID added. This device stays private (self-scoped).' — or, announced, 'federation visibility takes effect on next launch.' The client reports the binding the node re-rooted; it does not assert it (CC 3.4.5). Not drawn on this screen: it leaves on a clean completion, and the line is the view model's notice, which only Manage Nodes draws (CSD-035, section 2.1 here)"
    tag: "proposed:txt_fedid_result"
  - ceg: x_private:announce_ownership
    use: emit
    type: bool
    example: true
    renders: "the same first-class announce decision the wizard makes: announcing is what unlocks sending traces and joining communities. The trace opt-in itself is NOT offered here (AnnounceDecisionCard showTraceOptIn=false): it is the Data card's write, and this screen points at it"
    tag: toggle_announce_ownership
  - ceg: x_private:traces_elsewhere
    use: display-only
    type: string
    example: "Sending reasoning traces is turned on later, on the Data card…"
    renders: "one line under the announce card naming where the opt-in lives (CSD-039), so a person who wants it is told rather than offered a switch this screen cannot read back"
    tag: txt_fedid_traces_elsewhere
  - ceg: x_private:fedid_confirm
    use: display-only
    type: "list[string]"
    example: ["eric-moore-v1", "A federation ID is minted under this name…", "This device, on your owner session…"]
    renders: "the three-fact confirm before the upgrade — who (the label, mono), what changes (mint + re-root, login preserved, announced or private; the bundle's 'the old root is superseded, not restored' is not what the node does, gap `fact-old-root-superseded`), who signs (the node on your owner session; the app holds no keys). sheet_fedid, fedid_fact_1..3, btn_fedid_confirm, btn_fedid_cancel"
    tag: sheet_fedid
  - ceg: x_private:upgrade_error
    use: display-only
    type: string
    example: "no responsible-user identity yet"
    renders: "an error-container block; the screen RE-ARMS on error (submitted goes back to false) rather than leaving a spent button"
    tag: txt_fedid_error
  - ceg: x_private:upgrade_notice
    use: display-only
    type: string
    example: "Fed ID added, but announcing to the federation didn't go through — you can turn on announcing later."
    renders: "a SOFT notice, distinct from the error above: a failed announce must not undo a successful fed-ID upgrade"
    tag: "proposed:txt_fedid_notice"
```

**The soft-notice row is the interesting one.** Step 3 of `upgradeToFedId`
(the announce) is explicitly non-fatal (`NodeSwitcherViewModel.kt:624-639`;
there is no step 4 any more, `:641-646`): the mint and the re-root succeeded, and
reporting the whole thing as a failure would be a lie in the other direction.
But the screen leaves via `onDone()` on a clean completion, so the notice is
surfaced by the node-management surface rather than here — and there is no tag
on it anywhere. A person who half-succeeded finds out on a different
screen, if at all.

```yaml csd:states
populated: {tag: input_fed_label, renders: "the name field with its validation line, the announce card, the traces-elsewhere line, and Add Federation ID"}
empty:     {tag: txt_fedid_absent, renders: "this device already HAS a fed-ID (ownerHasFedId == true) — there is nothing to add, the screen says so, and no form is drawn. Login already hid the door (`FederationIdentitySection` returns early when keyId != null); the ManageNodes entry and the catch-up effect did not, and the form they reached would have minted a second identity"}
loading:   {tag: txt_fedid_progress, renders: "a spinner inside the confirm button and every field disabled; the three steps (mint → re-root → announce) are NOT individually reported, so a slow announce looks like a stuck mint"}
error:     {tag: txt_fedid_error, renders: "the node's own refusal, in an error container, with the button re-armed"}
```

### 2.1 The screen as a function of its inputs (CSD/5)

One read and three writes, all on this device's own node at `LOCAL_NODE_URL`,
on the owner's session. The read is the owned-nodes list, which says whether the
node already reads an owner binding. The writes run as one chain from one
confirm (`NodeSwitcherViewModel.upgradeToFedId`, `:597-664`): make the CIRIS ID,
re-root the node on it, and, when the person chose to, announce. Every server
claim below is **read from source** at CIRISServer v0.7.5; none was observed on
a node (§5). The surface id is the flow id `fedid` (the card has no surface).

```yaml csd:inputs
local:
  # The name the ID is made under (AddFederationIdScreen.kt:101). The model keeps blank or filled. The Kotlin also greys
  # Add for a generic name (FederationIdentitySetupState.REJECTED_GENERIC_LABELS, :109-114); which filled text is
  # generic is text content the model does not tell apart (CSD5 section 6, item 4).
  name: {type: text}
  # Join the federation? (:102). Starts off, as the Kotlin has it (open question 2, section 6).
  announce: {type: bool}
  # How far the chain this confirm started has come: the ID made (`minted`), the node re-rooted on it (`rooted`).
  # The view model holds upgradeInProgress from the press to the end of the chain (:601-602, :661), so the screen is
  # busy between the writes too.
  stage: {type: enum, values: [none, minted, rooted]}
  # What the make-or-re-root part came to when it did not land. `refused`: the node answered no. `unknown`: no answer,
  # and the ID may or may not have been made or the node re-rooted.
  add_result: {type: enum, values: [none, refused, unknown], keyed_on: reason_id}
  # What the announce came to when it did not land, after the ID was added (the soft notice, section 2).
  announce_result: {type: enum, values: [none, refused, unknown], keyed_on: reason_id}
reads:
  # GET /v1/setup/owned-nodes, at LOCAL_NODE_URL, no session (CIRISServer v0.7.5 src/auth/bootstrap.rs:1753-1771,
  # routed at :1867 behind auth::loopback::require_loopback, :1884-1888). Read from source.
  #   listed: 200 {owner, nodes} (:1771). `owner` is the key id of the owner binding the node reads, null when it reads
  #     none: an unclaimed node, a node owned the legacy way (a ROOT account and no binding), or an ambiguous reading
  #     (CSD-035 section 2.1 cites the projection). NodeSwitcherViewModel.reload, :175-176: ownerHasFedId = owner is
  #     not blank.
  #   refused: 403 {error, reason_id: auth.loopback_only} from a caller off the loopback (src/auth/loopback.rs:44-57),
  #     reached only when the operator pointed LOCAL_NODE_URL at another machine.
  #   Anything else is `failed`. The view model folds a refusal and a failure into ownerHasFedId = null (:164-170).
  # The screen never asks it itself: the view model asks at init (:1022-1024), the catch-up asks just before it
  # pushes this screen (CIRISApp.kt:1462-1466), Manage Nodes asks on open, and the chain asks after it ends (:656).
  owned:
    via: {verb: GET, path: /v1/setup/owned-nodes}
    of: []
    carries:
      answer: {type: enum, values: [listed, refused], keyed_on: reason_id}
      # `owner` is not null: the node reads an owner binding, so this device already has its ID.
      has_fed_id: {type: bool, facet: data}
    where:
      - "owned.answer = listed or not owned.has_fed_id"
writes:
  # POST /v1/self/identity {label} with the owner session (NodeSwitcherViewModel.kt:611-615, CIRISApiClient.kt:4095-4135;
  # CIRISServer v0.7.5 src/identity.rs:1415-1595, routed at :1679 behind require_loopback, compose.rs:1283-1298).
  # Makes the person's key and puts down its self-signed key:record at `self` (:1549-1560); writes the custody marker
  # and repoints the node's active owner alias to the new key (mint_user_identity, ActiveAlias::Adopt, :1525-1531).
  #   done: 200 {key_id, fedcode, identity_type, pubkeys, hardware_type} (:1572-1583). The custody ladder falls to
  #     software silently; `hardware_type` says where it landed, and this screen does not draw it.
  #   refused: 409 {error, reason_id: self_identity.alias_held, held} when a key under this name is already here
  #     (:1463-1502); 401/403 {error} from the owner gate once the node is owned (:1425-1429, :1337-1366: no
  #     reason_id); 400 {error} for a body or backend it cannot read (:1436-1443); 403 auth.loopback_only.
  #   Any 5xx or no answer is `failed`: 503 "store" from the owner gate (:1364-1367), 500 when every custody rung
  #     failed (:1592-1600), and 500 when re-opening the key or putting its key:record failed (:1539-1559) — AFTER
  #     mint_user_identity made the key and repointed the active alias, so a 500 can leave a key made and active.
  # The cell (key:record attest) confirms always; its undo cell is `gap`, so the confirm is provisional.
  mint: {via: {verb: POST, path: /v1/self/identity}, sends: [name], row: {family: "key:record", verb: attest, scope: self},
         entered_at: self, confirm: true, in_flight: true}
  # POST /v1/self/upgrade-owner {} with the owner session (NodeSwitcherViewModel.kt:618, CIRISApiClient.kt:4700-4729;
  # CIRISServer v0.7.5 src/claim_remote.rs:1161-1307, routed at :1975-1978 behind require_loopback, compose.rs:1269-1271).
  # With no body (only whitespace, :1171), signs, with the key the mint made active, a NEW owner binding (delegates_to,
  # the ownership family) of this node at cohort_scope self, and applies it; the ROOT account and its login stay
  # (:1138-1149, :1239-1265). Nothing is superseded. Any other body is read as a staged binding (CIRISServer#811,
  # :1171-1201); the client sends `{}` (gap root-sends-a-body), which lacks the staged binding's required members
  # (StagedOwnerBinding, :1313-1326), so at v0.7.5 every re-root this screen sends is the 400 below.
  # Beside the binding, once it is applied, the same request puts down other rows at `self` (:1267-1273). This card
  # models none of them and the screen reads none of them: they are logged and non-fatal, and the 200 does not say
  # whether they landed.
  #   done: 200 {owner, node_key_id, owner_binding_attestation_id} (:1281-1289).
  #   refused: 400 {error, reason_id: upgrade_owner.bad_request} for a body that is not a staged binding (:1193-1200);
  #     401/403 {error} from the owner gate (:435-465); 503 {error} "no federation ID on this node yet" (:1216-1223);
  #     400/401/409 {error} "upgrade-owner failed: ..." (:1291-1306), 409 for a node that reads another owner
  #     (OwnedByAnother, src/auth/ownership.rs:770-776) or a binding held for rows it lacks. Only the first carries a
  #     reason_id (err, :427-429): the id this outcome is keyed on is mostly not sent (gap outcome-drawn-as-text).
  #   500 (sign, persist, resolve), 503 "store" from the owner gate (:462) and no answer are `failed`.
  # The cell (ownership authorize) confirms if it widens; at `self`, entered at `self`, it does not.
  root: {via: {verb: POST, path: /v1/self/upgrade-owner}, sends: [], row: {family: "ownership:{relation}:{target_kind}:{version}", verb: authorize, scope: self},
         entered_at: self, confirm: false, in_flight: true, observed_by: owned}
  # POST /v1/federation/announce {} with the owner session, only when the person chose to announce (NodeSwitcherViewModel.kt
  # :624-639, CIRISApiClient.kt:4849-4874; CIRISServer v0.7.5 src/claim_remote.rs:1759-1926, routed at :1997-2000 behind
  # require_loopback). promote_owner_binding_to_federation (src/auth/ownership.rs:1623-1735) signs a NEW owner binding of
  # this node at cohort_scope `federation` with the owner's key; the `self` binding stays as it is (:1706-1725). The same
  # request sets net.announce_ownership = true (a config row by the caller, claim_remote.rs:1848-1864), which takes effect
  # on the next boot. CSD-147 models the same route the same way, an authorize at `federation` beside the `self` one;
  # whether it should be a supersede is CIRISConstitution's (section 2.3). The owned-nodes answer says it landed in
  # nodes[].announced (src/auth/bootstrap.rs:1670-1673); the client reads only `owner`, so nothing here observes it.
  #   done: 200 {owner, node_key_id, cohort_scope: federation, promoted_owner_binding_attestation_id, announce_ownership,
  #     announce_takes_effect: next_boot, bundle, bundle_expected, federation_discoverable} (:1909-1926). Already announced:
  #     the same 200 with a null attestation id, nothing signed (:1785-1795).
  #   refused: 409 {error, reason_id: federation.announce_refused | <held token>} (:1827-1845); 401/403 {error} from the
  #     owner gate and the delegate verb gate (:1764-1773); 503 {error} "no federation ID on this node" (:1806-1813).
  #   500 federation.announce_failed, a failed config write (:1859-1864) and no answer are `failed`.
  # Widens from where it is entered, so the cell confirms it. Its answer is asked on the form (the switch), stated
  # again in the confirm's second fact, and signed after the re-root landed: a held answer.
  promote: {via: {verb: POST, path: /v1/federation/announce}, sends: [], row: {family: "ownership:{relation}:{target_kind}:{version}", verb: authorize, scope: federation},
            entered_at: self, in_flight: true, observed_by: owned,
            confirm: held, confirmed_at: {instance: join, local: announce, cost: join_cost, after: {local: stage, value: rooted},
                                          ruling: "CC 4.5.13: the held-answer rule; asked on the form, restated in the confirm's second fact, signed after the re-root"}}
defs:
  # The form is drawn unless the node answered that it already reads an owner binding (AddFederationIdScreen.kt:113,
  # :178-192). An unanswered or failed read draws the form (open question 1, section 6).
  form: "not (owned = ok and owned.answer = listed and owned.has_fed_id)"
  # From the confirm to the end of the chain (upgradeInProgress).
  running: "mint = pending or root = pending or promote = pending or stage in [minted, rooted]"
```

```yaml csd:view
flow: fedid
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AddFederationIdScreen.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/AnnounceDecisionCard.kt
instances:
  # This device already has its ID: said, and no form (AddFederationIdScreen.kt:178-192).
  - {id: absent, primitive: FieldRow, of: owned, present: "not form"}
  # The name (:211-229). Greyed while the chain runs (enabled = !inProgress), modelled as not offered.
  - {id: name, primitive: Field, var: name, present: "form and not running", was: input_fed_label}
  # Join the federation? The switch (AnnounceDecisionCard.kt:135-141) and the sentence above it that says what each
  # answer costs (:109-118, body_on / body_off, untagged). Not offered while the chain runs (gap announce-live-while-running).
  - {id: join, primitive: Choice, var: announce, present: "form and not running", was: toggle_announce_ownership}
  - {id: join_cost, primitive: FieldRow, present: "form and not running"}
  # Sending reasoning traces is the Data card's (CSD-039): one line says where (:259-264).
  - {id: traces_elsewhere, primitive: FieldRow, present: form}
  # The chain is out: the spinner (:293-299), drawn in place of Add.
  - {id: progress, primitive: FieldRow, present: "form and running"}
  # The make-or-re-root part did not land: the node's refusal by its id, or that no answer came and the list was read
  # again (gap outcome-drawn-as-text: the code draws both in one block as exception text; gap error-carried-in).
  - {id: error, primitive: FieldRow, present: "form and add_result = refused"}
  - {id: unknown, primitive: FieldRow, present: "form and add_result = unknown"}
  # The ID was added and the announce did not land (gap announce-outcome-not-here: the code leaves and draws neither).
  - {id: notice, primitive: FieldRow, present: "announce_result = refused"}
  - {id: notice_unknown, primitive: FieldRow, present: "announce_result = unknown"}
  # Add this federation ID? Three facts: who (the name), what changes (made, re-rooted, private or announced), who signs
  # (this device, on the owner session) (:305-332). Its confirm starts the chain; cancel closes it and sends nothing.
  - id: review
    primitive: ConfirmSheet
    while: "form and not running and name != blank"
    shows: [name]
    was: {root: sheet_fedid, fact_1: fedid_fact_1, fact_2: fedid_fact_2, fact_3: fedid_fact_3, note: fedid_note, confirm: btn_fedid_confirm, cancel: btn_fedid_cancel}
    confirm:
      - set: {add_result: none, announce_result: none}
      - issue: mint
        on_ok:      [{set: {stage: minted}}]
        on_refused: [{set: {add_result: refused}}]
        on_fail:    [{set: {add_result: unknown}}, {ask: owned}]
```

```yaml csd:acts
acts:
  # Not a press: the answer the screen opens on is the view model's (asked at init, and by the catch-up just before it
  # pushes this screen). The model offers it once, while nothing has been asked.
  - {id: entry, present: "owned = idle", effect: [{ask: owned}]}
  # Add Federation ID: opens the confirm. Greyed with the line under the name while the name is blank (:230-247); the
  # guard is inside the lambda too, so a /click on it while greyed is a no-op (:285-291).
  - {id: add, present: "form and not running", enabled: "name != blank", reason: mobile.setup_fedid_label_required, effect: [{open: review}], was: btn_add_fedid_confirm}
  # The chain goes on by itself (NodeSwitcherViewModel.kt:618, :626). Not controls.
  - id: run_root
    present: "stage = minted and root != pending"
    effect:
      - issue: root
        on_ok:      [{set: {stage: rooted}}]
        on_refused: [{set: {stage: none, add_result: refused}}]
        on_fail:    [{set: {stage: none, add_result: unknown}}, {ask: owned}]
  - id: run_promote
    present: "stage = rooted and announce and promote != pending"
    effect:
      - issue: promote
        on_ok:      [{leave: true}]
        on_refused: [{set: {stage: none, announce_result: refused}}, {ask: owned}]
        on_fail:    [{set: {stage: none, announce_result: unknown}}, {ask: owned}]
  # Private: the chain ends at the re-root and the screen goes back to where it was called from (:134-142).
  - {id: finish, present: "stage = rooted and not announce", effect: [{leave: true}]}
  # Back to where it was called from (gap no-back-in-shell: the shell draws none for this screen).
  - {id: back, effect: [{leave: true}], was: btn_add_fedid_back}
```

**Reading the blocks.** The screen opens on whatever the view model last read
of the owned-nodes list. When that answer says the node already reads an owner
binding, the screen says this device has its ID and draws no form. Otherwise —
not answered yet, failed, refused, or "no owner binding" — the form is drawn: the
name, Join the federation? with the sentence that says what each answer costs,
the line that says traces are the Data card's, and Add. Add is greyed with "Enter
a name…" until there is a name. It opens the confirm, which states the name and
what will be signed; its confirm makes the ID (one write, confirmed: the
key:record cell confirms always). Then the chain goes on by itself, as the view
model runs it: the re-root (one step, at `self`, entered at `self`), and, only
when the person said yes, the announce, which widens to `federation` and is the
held answer — asked by the switch with its cost beside it, stated again in the
confirm's second fact, and signed only after the re-root landed. While the chain
is out the name, the switch and Add are not offered and the spinner stands in
for Add; the Kotlin greys the name and Add (`enabled = !inProgress`), which the
model writes as not offered, since an instance has no `enabled`.

A refusal or no answer on the make or the re-root stops the chain and re-arms the
form, with the refusal or a "not known" line; no answer re-reads the list. Note
what that re-arm means: the next confirm makes the ID again from the start, as
the Kotlin does (open question 3). Today that is the path every run takes: at
v0.7.5 the re-root the client sends is always refused, after the make
(gap `root-sends-a-body`), so the model's clean end is the card's, not the
code's. A clean end leaves, to where the screen was
called from. An announce that did not land leaves the ID added: the list is read
again (it now says the node has its owner binding, so the form goes), and the
soft notice says the announce did not go through, with Back as the way out.
Back is offered while the chain runs too, as the system back is; the chain goes
on in the view model after the screen has gone (`viewModelScope`), and nothing
on this screen says what it came to. The
"Fed ID added" line on a clean end is not this screen's: it is the view model's
notice, which only Manage Nodes draws (CSD-035), so from the catch-up and from
Login nothing says it.

**One tag in the named files is not this card's.** `toggle_trace_opt_in`
(`AnnounceDecisionCard.kt:74`, the "Send reasoning traces" row, `:144-183`) is
drawn in no state a person can reach: its one caller passes
`showTraceOptIn = false` (`AddFederationIdScreen.kt:252-258`), because the trace
opt-in is the Data card's write (CSD-039, §3) and this screen points at it
(`traces_elsewhere`). It carries no surface word of this card, so the model does
not account for it; deleting the trace row and its parameters from
`AnnounceDecisionCard.kt` removes it.

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than §2 and §2.1
say, with a pattern that holds while it is so. `check_csd_code_gaps.py` fails
when an entry's pattern stops holding, so closing a gap means deleting its entry
in the same commit.

```yaml csd:code_gaps
- id: no-back-in-shell
  card: 'Back returns to where the catch-up was called from (`back`), on every window'
  code: 'the arrow is ScreenTopBar''s navigationIcon, drawn only on a window that is not compact (AddFederationIdScreen.kt:150-162), and inside the shell ScreenTopBar draws no navigationIcon (ui/shell/ScreenTopBar.kt:84-106). This screen is always drawn inside the shell (CIRISApp.kt:2601-2605), and the shell draws no back for it either: AddFederationId is under no destination (ShellDestination.kt:74-76), so destinationsBack is null and CIRISApp''s legacy back map does not name it. The only way back is the system back (CIRISApp.kt:579); otherwise a destination, which goes elsewhere'
  issue: 'CIRISClient#715'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AddFederationIdScreen.kt
  open_while: 'navigationIcon = \{\s*if \(!LocalIsCompactWindow\.current\)'
- id: root-sends-a-body
  card: 'the re-root is sent with no body, so the node signs the binding with the key the mint made active (`root`)'
  code: 'upgradeOwnerToFedId sends "{}" (CIRISApiClient.kt:4708-4711). CIRISServer v0.7.5 reads any body that is not all whitespace as a staged binding (src/claim_remote.rs:1171-1172), and "{}" lacks its required node_key_id, cohort_scope and owner_binding (StagedOwnerBinding, :1313-1326), so every re-root is refused 400 upgrade_owner.bad_request (:1193-1200) after the owner gate passes, and after the mint has already made a key and made it the active one. The chain stops there; the screen draws the refusal as exception text; the node still reads no owner binding, so Manage Nodes keeps offering the entry (and, when the catch-up opened the screen, its latch is set, so it is not offered again this launch); a second try under the same name is refused self_identity.alias_held (section 6, question 3). No legacy-owned node can finish this screen at v0.7.5. Read from source, not observed on a node'
  issue: 'CIRISClient#629'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'client\.post\("\$localNodeUrl/v1/self/upgrade-owner"\) \{\s*token\?\.let \{ header\("Authorization", "Bearer \$it"\) \}\s*contentType\(ContentType\.Application\.Json\)\s*setBody\("\{\}"\)'
- id: error-carried-in
  card: 'the error lines are this screen''s: what the make or the re-root came to, after its confirm (`error`, `unknown`)'
  code: 'the block draws NodeSwitcherViewModel.error, which the view model shares with Manage Nodes and sets for a failed switch or USB save or restore (NodeSwitcherViewModel.kt:334, :370, :504, :540, :554). The screen does not clear it when it opens, so an error left on Manage Nodes is drawn here as if this screen''s write had failed, until the next confirm clears it (:603)'
  issue: 'CIRISClient#701'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AddFederationIdScreen.kt
  open_while: 'val error by viewModel\.error\.collectAsState\(\)'
- id: outcome-drawn-as-text
  card: 'a refusal is said by the node''s reason id (`error`), and no answer is said as not known, with the owned-nodes list read again (`unknown`): one block each, never one as the other'
  code: 'both are one block, "Couldn''t upgrade this account to a Fed ID: <exception message>" (NodeSwitcherViewModel.kt:657-660): the node''s English for a refusal (NodeRefusal.detail, or the raw body for the re-root, CIRISApiClient.kt:4718-4722), a transport error for no answer, and no read is asked again. The reason id is dropped where the node sends one (self_identity.alias_held, auth.loopback_only), and the owner gates and the re-root send none'
  issue: 'CIRISClient#715'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/NodeSwitcherViewModel.kt
  open_while: '_error\.value = "Couldn''t upgrade this account to a Fed ID: \$\{e\.message\}"'
  blocked_on: 'CIRISServer: POST /v1/self/upgrade-owner and the owner gates of it and of POST /v1/self/identity answer {error} with no reason_id (src/claim_remote.rs:427-429, :435-465, :1290-1306; src/identity.rs:1331-1366)'
- id: announce-outcome-not-here
  card: 'an announce that did not land is said on this screen, beside the ID it did add (`notice`, `notice_unknown`), and the person leaves by Back'
  code: 'the screen leaves on onDone whenever the error is null (AddFederationIdScreen.kt:134-142); the line goes to NodeSwitcherViewModel._notice (:636-637), which only Manage Nodes draws, so from the catch-up and from Login a half-done upgrade says nothing; no answer and a refusal are one sentence with the exception text'
  issue: 'CIRISClient#715'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/NodeSwitcherViewModel.kt
  open_while: '_notice\.value = "Fed ID added, but announcing to the federation didn''t go "'
- id: announce-live-while-running
  card: 'while the chain runs the switch is not offered: what is signed is the answer the confirm stated'
  code: 'AnnounceDecisionCard takes no enabled and the screen passes none, so the switch stays live while upgradeInProgress; upgradeToFedId took the answer at the press (AddFederationIdScreen.kt:326), so a switch flipped mid-run is drawn and is not what is signed'
  issue: 'CIRISClient#715'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AddFederationIdScreen.kt
  open_while: 'AnnounceDecisionCard\(\s*announce = announce,\s*onAnnounceChange = \{ on -> announce = on \},'
- id: name-sink-live-while-running
  card: 'while the chain runs the name is not offered (`name` is present only when not running)'
  code: 'the field is greyed (enabled = !inProgress, AddFederationIdScreen.kt:225), but its /input sink writes the name whatever inProgress is (:124-131), so a driven /input mid-run changes the drawn name; upgradeToFedId took the name at the press (:326), so what is drawn is not what is signed. A person cannot type into the greyed field; the test path can'
  issue: 'CIRISClient#715'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AddFederationIdScreen.kt
  open_while: 'if \(request\.testTag == "input_fed_label"\) \{\s*label = if \(request\.clearFirst\) request\.text else label \+ request\.text'
- id: fact-old-root-superseded
  card: 'the confirm''s second fact says what the node does: a new owner binding at `self` beside the ROOT account and its login, which stay (section 1); nothing is superseded'
  code: 'both of its sentences end "The old root is superseded, not restored." (en.json mobile.add_fedid_fact_changes_private and _announced): the re-root writes no row it replaces (CIRISServer v0.7.5 src/claim_remote.rs:1138-1149), and CC''s table offers the binding a withdraw (ownership authorize, undo via withdraw), so "not restored" says more than the table'
  issue: 'CIRISClient#715'
  where: client/androidApp/src/main/assets/localization/en.json
  open_while: 'The old root is superseded, not restored\.'
- id: owner-held-has-no-sentence
  card: 'a key the device refuses to make because it already has an owner binding (409 self_identity.owner_held, since 0.7.7) is said in the person''s language (`error`)'
  code: 'the bundle has a sentence for self_identity.alias_held and self_identity.owner_unreadable and none for self_identity.owner_held, so the node''s English is drawn'
  issue: 'CIRISClient#715'
  where: client/shared/src/desktopMain/resources/localization/en.json
  open_until: '"owner_held":'
```

### 2.3 Where the source and the model disagree (for CIRISConstitution)

`POST /v1/federation/announce` is the route CSD-147 models as `announce` and
this card as `promote`. At CIRISServer v0.7.5 it signs a **new** binding
(`delegates_to`, the ownership family) at `federation` with the owner's key,
and the `self` binding stays as it is (`promote_owner_binding_to_federation`,
`src/auth/ownership.rs:1584-1598`, `:1706-1725`; read from source). The source
says this is deliberately not persist's `supersedes` widening: a peer never
holds the `self` row, so a supersede would leave the node owned by no one
everywhere but here. The route's own doc comment (`src/claim_remote.rs:1740-1741`,
"from `cohort_scope: self` to `federation`") reads as a supersede, which is
how both cards once modelled it. CSD-132 found the same of
`POST /v1/self/nodes/{node_key_id}/announce`, which calls the same function.

Both cards now follow the source: an `ownership` **authorize** at `federation`,
entered at `self` (CSD-147 §2.1 `announce`, §3; this card's `promote`). The
pinned cell confirms either verb when it widens (authorize `widens: by_scope`,
supersede `by_scope_change`, each `confirm: if_widens`), so the confirm in front
of it, the held answer, is the same either way. **Open, and not this card's to
settle:** should widening an owner binding supersede the `self` one rather than
stand beside it (CC 3.2's single-valued owner binding read against two live
bindings of one owner at two scopes)? CIRISConstitution's owner decides; until
CC rules, both cards follow the source.

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| mint the owner's fed-ID | `POST /v1/self/identity` | CIRISServer v0.7.5 (`src/identity.rs:1415-1601`, routed `:1679`, loopback-only) | live — owner-gated once the node is owned, on the current owner session; called with `LOCAL_NODE_URL` (`NodeSwitcherViewModel.kt:611-615`). `platform-sealed` (the default) walks a ladder to software and answers 200; the only signal is `hardware_type`, which this screen does not draw. A name already held here is refused `self_identity.alias_held` (`:1463-1502`), so a second try after a failed re-root, under the same name, is refused (§6, question 3) |
| re-root the node on it | `POST /v1/self/upgrade-owner` | CIRISServer v0.7.5 (`src/claim_remote.rs:1161-1307`, routed `:1975-1978`) | live — a new owner binding at `self`, the ROOT account and its login untouched (`NodeSwitcherViewModel.kt:618`), and beside it other rows at `self` this card does not model (§2.1, `root`). The client sends `{}`, which v0.7.5 reads as a staged binding and refuses (gap `root-sends-a-body`); most of its refusals carry no `reason_id` (gap `outcome-drawn-as-text`) |
| announce the owner-binding | `POST /v1/federation/announce` | CIRISServer v0.7.5 (handler `src/claim_remote.rs:1759-1926`, routed `:1997-2000`) | live — a new owner binding at `federation` beside the `self` one (`src/auth/ownership.rs:1706-1725`, §2.3), and the identity announce from the next boot (`NodeSwitcherViewModel.kt:624-639`). The answer's `promoted_owner_binding_attestation_id` was read as `promoted_attestation_id` (always null) and `federation_discoverable` was dropped; both fixed (`AnnounceOwnershipWireTest`) |
| does the node already read an owner binding | `GET /v1/setup/owned-nodes` | CIRISServer v0.7.5 `src/auth/bootstrap.rs:1753-1771` (loopback-only, `:1884-1888`) | live — `NodeSwitcherViewModel.reload` (`:163-176`), `ownerHasFedId` |
| trace opt-in | — (was `PUT /v1/my-data/accord-settings`, step 4) | CIRISAgent, via **CSD-039** | **not this card's.** The Data card reads it back, so it owns the write, and this screen says where it lives (`txt_fedid_traces_elsewhere`). Every remaining row is on the node. |

**Every row is on the node.** Steps 1-3 pin `CIRISApiClient.LOCAL_NODE_URL`.
The trace opt-in, `PUT /v1/my-data/accord-settings`, is CIRISAgent-only
(CIRISServer serves only `/v1/my-data/capacity` and
`/v1/my-data/lens-identifier`), so on a run-without-AI install (CSD-083) it has
no host. This screen therefore neither writes it nor shows its toggle
(`AnnounceDecisionCard(showTraceOptIn = false)`). What remains is the announce
decision, which is the node's and which announcing traces depends on. No
upstream ask on this card.

## 4. Flow (how)

**The auto-entry first, because it is the path that breaks.** Sign in as a
legacy owner (`ownerHasFedId == false`) and go no further — the client lands on
`homeTarget` and this screen is pushed on top of it with no press:

```yaml
requires:
  screen: AddFederationId
expect:
  state: populated
  visible: [input_fed_label, btn_add_fedid_confirm]
```

A flow that cannot assert this step cannot tell "the catch-up fired" from "the
catch-up was silently skipped and the owner is sitting on a surface their node
cannot serve".

Then the pressed entry. Sign in as an owner whose node has no fed-ID; Login
offers the door.

```yaml
expect:
  visible: [btn_federation_create]
```

Click it and land here.

```yaml
expect:
  state: populated
  visible: [input_fed_label, toggle_announce_ownership, btn_add_fedid_confirm]
```

`btn_add_fedid_back` is in the Kotlin and is not drawn: the screen is always
inside the shell, which drops it and draws no back of its own for this screen
(gap `no-back-in-shell`). Opened from Login there is no owner session, so the
confirm below can only be refused (CSD-081 `create-id-returns-past-login`); a
flow drives the press from Login and the upgrade from the catch-up.

Type a generic label (`ciris-client-user`): the line under the name says it is
too generic and Add is greyed (a greyed press is a no-op, §5). This is not the
error block, which is only what a write came to.

```yaml
expect:
  text: {input_fed_label: "ciris-client-user"}
  absent: [txt_fedid_error]
```

Type a unique one, turn announce on. Sending traces is not offered here; the
line says where it is:

```yaml
expect:
  visible: [toggle_announce_ownership, txt_fedid_traces_elsewhere]
  absent: [toggle_trace_opt_in]
```

Click `btn_add_fedid_confirm`. Nothing is minted yet: the three-fact confirm
opens, and the third fact names who signs.

```yaml
expect:
  visible: [sheet_fedid, fedid_fact_1, fedid_fact_2, fedid_fact_3, btn_fedid_confirm, btn_fedid_cancel]
  text: {fedid_fact_1: "eric-moore-v1"}
```

`btn_fedid_cancel` closes it and mints nothing. `btn_fedid_confirm` runs the
upgrade; on a clean end the screen leaves via `onDone()` back to where it was
called from. The derived tags that replace these (`--tags CSD-086`) wait for the
rename with the flows (§2.1, `was:`).

**A device that already has a fed-ID** (reached from ManageNodes, or by the
catch-up effect misfiring) is told so and offered no form:

```yaml
expect:
  state: empty
  visible: [txt_fedid_absent]
  absent: [input_fed_label, btn_add_fedid_confirm]
```

## 5. QA plan

**Platforms.** All five. `input_fed_label` declares its sink at
`AddFederationIdScreen.kt:123` and dispatches it on the next lines, so it is
drivable — and the comment there says why the registration sits on that exact
line: "so it cannot be forgotten separately".

**Not tested here.** The upgrade itself needs an owner session against a node
that is owned the legacy way — a state `testing/gate/node_fixture.py` does not
produce, because `session_fixture` always mints a fed-ID during the wizard. The
same gap is why the auto-entry in §4 is not driven: there is no fixture
that can produce `ownerHasFedId == false`. The announce (takes effect next
boot); the three-step progress (unreported).

**Observed and read from source.** Nothing in §2.1 was observed on a node. Every
`where:`, every refusal and every row in its comments is **read from source** at
CIRISServer v0.7.5 and this tree's Kotlin, and stays so until a flow drives the
chain on a node owned the legacy way. The catch-up's timing (§2, entry 2) is
read from `CIRISApp.kt`, not observed.

**The pattern this screen gets right, and the one that should be copied.**
`btn_add_fedid_confirm` passes `onReview` — which itself checks `canConfirm`
— to `testableClickable`, so the guard lives inside the lambda and a `/click`
on a disabled button is a no-op by construction; the sheet's `btn_fedid_confirm`
checks it again before the upgrade runs. `btn_next` in the setup wizard does
not (CSD-082 §5, CSD-083 §5), which is the client half of CIRISAgent#1193.

## 6. Open questions

1. **The form under an unanswered list.** The screen draws the form whenever the
   owned-nodes answer is not "this node reads an owner binding": before the read,
   after a failed read and after a refusal too (`ownerHasFedId == null`). The view
   model's own rule for that value is fail-closed (`NodeSwitcherViewModel.kt:
   575-578`, "don't offer an upgrade we can't reason about"), and Login's door
   does not look at it, so Login can open the form over a node that already has
   its ID. A confirm there makes a second key and repoints the node's active owner
   alias to it (`src/identity.rs:1525-1531`) before the re-root is refused. Should
   the form wait for an answer, and what does the screen say meanwhile? The owner
   (CIRISClient) decides; §2.1 models the code until then.
2. **Does the catch-up's switch start on?** The wizard's starts on and
   recommended (Eric, 2026-12-05, CSD-083 / CSD-147); this screen's starts off
   (`AddFederationIdScreen.kt:102`), and the ruling named the wizard. Eric decides.
3. **A second try after the re-root failed.** The chain starts again from the
   make, as the Kotlin does: under the same name the node refuses
   `self_identity.alias_held`; under a new name it makes a second key and points
   the active alias at it, leaving the first one made. Should a second try re-root
   on the key the first made? The owner (CIRISClient) decides; asked of CIRISServer
   only if the node should say which held key a re-root would sign with.
4. **Announce: supersede or a second binding** (§2.3). This card and CSD-147
   follow the source (an authorize at `federation` beside the `self` binding);
   whether widening should supersede the `self` binding instead is the
   CIRISConstitution owner's to decide.
