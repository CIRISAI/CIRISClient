# CSD-132 — AI assistants you own (Me › My devices)

**CSD**: CSD-132 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the steward's ask for a browsable roster of the agents a person owns; CIRISServer#840 (owned-nodes fields, rename of any owned node)
**Reads with**: CSD-133 (My devices: the page this card is a row of, and the release confirm it shares), CSD-035 (Nodes — every node, agents or not), CSD-037 (release, held for the roster's quorum), CSD-085 (claim), CSD-087 (verify a build), CSD-131 (owner requests, which confirm a managed agent), CSD-149 (the destinations shell: where this card is placed)
**Flow**: none yet (§5)
**Built**: `ui/screens/OwnedAgentsScreen.kt`, `NavSurface.OwnedAgents`, `ownedAgents()` (`models/federation/NodeCode.kt`); tested by `OwnedAgentsTest`. Read against CIRISServer v0.7.5 (`src/`), not run

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can see every agent they own in one list, and from each row rename
it, make it known to the federation, check its build, or release it. Nothing
the owner's node does not know is shown as known.**

Agents ran on owned nodes, but the Nodes list did not say which, so "which of
my things are agents" had no answer on screen. The owner's node can say which
nodes have an agent paired under the owner, whether each is announced, and
what the owner named it. It cannot say an agent's version or whether it is up:
no node carries a signed status row yet. Serves **Transparency** (unknown is
said, never filled in) and **Integrity** (release is the roster's decision,
CSD-037).

## 2. Surface (what)

```yaml csd:surface
surface: owned-agents
screen: OwnedAgents
```

**A row on the page Me › My devices opens on** (`destination_me -> nav_me_devices ->
nav_epistemic_owned_agents`, CSD-149 §2.11): the page's last, under the list of devices (CSD-133). (The
deleted grid gave it its own row under My things › Devices & keys, until CIRISClient#547.) That row is
the shell's (`DestinationsShell.kt` `PageRows`, CSD-149), drawn where CSD-133's page ends
(`LocalShellPageRows`); pressing it opens this card's screen, `OwnedAgentsScreen.kt`, which is
everything this card models. One card per agent node, agents first:

| row | when | what it says |
|---|---|---|
| **Runs an AI assistant** | the owned-nodes row's `agents` names at least one occurrence | the name (or "Unnamed"), the device's key, whether it is known to the federation |
| **May run an AI assistant** | `agents` is absent (unknown), the node is not one of your own roster devices, and it is not this device | the same, plus that its AI assistant is not confirmed from one of your devices yet (CSD-131) |

A roster device with no agent is a device, not an agent, and stays on My
devices (CSD-133). A node that only *may* run an agent is on both cards:
`ownedDevices()` keeps every node not known to run one, because a device just
added by add-device looks exactly like that (CSD-133 §2.2). Each card offers
**Rename** (a dialog), **Make known to the federation** (only while not known
to be announced; behind a confirm, §2.1), **Check its build** (CSD-087) and
**Release** (CSD-037's confirm; held for the roster's quorum, after which the
device erases itself). **Claim** (CSD-085) sits above the list. Stopping or
retiring an agent is the agent's own ladder (T16, CIRISAgent) and is said, not
offered.

**Release is one action with two doors.** It is the same view model, confirm
and route as on My devices (CSD-133), reached from where a person looks for the
agent; the route checker's baseline records the pair. Rename has two doors too:
the same label route as naming a key on My keys (CSD-037 §2.1).

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:owned_agent
    use: display-only
    type: string
    example: "Echo · 3f9a…c21e · Runs an AI assistant · Known to the federation"
    renders: "one card per owned agent node: label or 'Unnamed', the device's key, 'Runs an AI assistant' or 'May run an AI assistant', and the announced state (or that it is not recorded)"
    tag: "row_owned_agent_*"
  - ceg: x_private:owned_agent_rename
    use: emit
    type: string
    example: "Echo"
    renders: "Rename: a dialog with the current name; saves through the label route, which names any owned node"
    tag: "btn_owned_agent_rename_*"
  - ceg: x_private:owned_agent_announce
    use: emit
    type: string
    example: "3f9a…c21e"
    renders: "Make known to the federation, only while not known to be announced; a refusal is drawn under the list"
    tag: "btn_owned_agent_announce_*"
  - ceg: x_private:owned_agent_release
    use: emit
    type: string
    example: "3f9a…c21e"
    renders: "Release, behind CSD-037's three-fact confirm; held for the roster's quorum"
    tag: "btn_owned_agent_release_*"
```

```yaml csd:states
populated: {tag: screen_owned_agents, renders: "the intro, Claim, and one card per agent node"}
empty:     {tag: owned_agents_empty, renders: "'You don't own a device that runs an AI assistant yet. Claim one to see it here.'"}
loading:   {tag: state_owned_agents_list__loading, renders: "the intro and Claim; the cards fill in when the owned nodes are read"}
error:     {tag: state_owned_agents_list__error, renders: "a read of the owned nodes that got no answer, said as such and never as the empty sentence; a refusal is `state_owned_agents_list__refused`. An announce refusal is `owned_agents_announce_error`; release and rename refusals render through their own confirm and dialog"}
```

### 2.1 The screen as a function of its inputs (CSD/5)

The blocks below are the list of AI assistants a person owns as a function of one read,
the owned nodes, and of what the person types in the rename dialog. The gate
(`packaging/check_csd5.py`) walks every state they allow and checks the registry's laws in
each (`FSD/CSD5.md`). What it walks: the list and its rows, Claim, Check its build, the rename
dialog with a first name's Save, and Make known to the federation behind its confirm. **Not
walked**, each under a draft fence with its reason beside it (§2.2): renaming a node that
already has a name, and Release. Source: CIRISServer v0.7.5, `src/`, read 2026-12-21, not run.

**Only this screen's file.** `OwnedAgentsScreen.kt` is the one file named. Two things it
draws are other files' and other cards': the list's not-yet-a-list states are
`OwnedNodesReadBlock` in `MyDevicesScreen.kt` (CSD-133's file), drawn here with this card's
own tags (`OwnedAgentsTags`, which are the tags this block derives); and the release confirms
and outcome are `NodeReleaseSheets` and `ReleaseOutcome` in `IdentityManagementScreen.kt`,
which CSD-133 §2.3 and CSD-037 hold.

**Where the screen begins.** `OwnedAgentsScreen` calls `IdentityManagementViewModel.load()`
when it is composed (`LaunchedEffect(Unit)`), which reads the owned nodes and then the
person's key roster; this screen draws nothing of the roster. The model starts both with
`entry`, an act with no button, as CSD-133 does. A re-read clears the rows and draws loading
(`refreshOwnedNodes`). A failed read offers no Try again here (My devices offers one): the
person leaves and comes back.

**Which rows.** `ownedAgents()` keeps a node whose `agents` names someone, then a node with no
`agents` that is neither on the person's roster nor this device. An answered list with none
of either is `empty`, the node's statement, and says so; an answered list may still hold
devices that are not AI assistants, which are on My devices. The carried facts are one row's:
a `per:` instance is checked for one element (`FSD/CSD5.md` §6, item 3).

**Make known to the federation.** The node re-signs the owner binding of that node at
`federation`: a new `delegates_to` of the ownership family, while the `self` binding stays
(`promote_owner_binding_to_federation`, `src/auth/ownership.rs:1706-1725`), so the row is an
authorize at `federation`, entered on the person's own list. That widens, and CC's cell
(`ownership:{relation}:{target_kind}:{version}` authorize, `confirm: if_widens`, `widens:
by_scope`; CC `widening_is_confirmed`) confirms it. The model puts a ConfirmSheet in front of
it; the code announces at the press (gap `announce-unconfirmed`), and the sheet's words are
not written yet (§6). CSD-147 models the same promote, made for this device by
`POST /v1/federation/announce`, as the same authorize at `federation` (§6, 3). A node
whose binding is already at `federation` is answered 200 with `already_announced: true` and
nothing is signed (`src/auth/ownership.rs:1682-1692`); the button is offered only while the
row is not known to be announced, so that answer comes only for a row whose `announced` was
absent. Refusals (`src/self_devices.rs:1006-1076`): 401 or 403 `self.owner_session_required`,
403 `self.delegate_may_not_author` or `self.author_signer_unavailable` (the pen, `:168-180`),
403 `self.announce_not_your_node` (another person's node, an unowned node or a key never heard
of, one id for all three, `:1017-1030`), 409 `self.announce_refused` (the promote refused,
`:1040-1050`), 503 `self.store_unavailable`. The refusal is drawn under the list until the next
announce (`owned_agents_announce_error`); the code draws it as the raw reason id, not its
sentence (gap `owned-agents-refusal-raw-id`). An announce that got no answer may or may not
have been signed, and the list is read again (`announce_unknown`); the code draws it as a
refusal with the exception's text and reads nothing (gap `announce-no-answer`). While one
announce is out every Make known button is greyed (`announcing`); the model greys it the
same way and says why with `mobile.common_loading`, as CSD-133's Release does, and the code
says nothing (gap `owned-agents-announce-busy-reason-undrawn`).

**Rename.** Rename opens a dialog holding the current name; Save sends the typed name,
trimmed, to `POST /v1/self/occurrence/label`. Since 0.5.242 (CIRISServer#840, landed by #841)
the route names any node the person owns, not only a key on their roster (`label_occurrence`, `src/self_devices.rs:1151-1177`:
the key must be one of the caller's occurrences or in `nodes_owned_by`). A node with no name
yet gets a `device:label:v1` `scores` at `cohort_scope` self (`:1188-1204`): an attest at the
person's own scope, entered on their own list, which does not widen, so it takes one step. A
node with a name is renamed by a `supersedes` (§2.2). The dialog stays up through a re-read in
flight or failed, and closes when an answered read no longer has a row to name (here: an
answered list with no rows). A refusal is drawn in the dialog: 400 `self.label_empty` (1 to 64
characters after trimming, `:1144-1150`) or `self.bad_request`, 404 `self.not_your_device`
(`:1170-1176`), 401 or 403 `self.owner_session_required`, 403 `self.delegate_may_not_author` or
`self.author_signer_unavailable`, 503 `self.store_unavailable` (`:96-180`); the code draws the
raw id (gap `owned-agents-refusal-raw-id`). A save that got no answer may or may not have kept
the name, and the list is read again (`label_unknown`); the code draws the exception's text
as a refusal and reads nothing (gap `owned-agent-label-no-answer`). A Save with no name typed
says why (`self.label_empty`); the code greys it with no reason (gap
`owned-agent-label-save-reason-undrawn`). The code also greys Save (not the field) while a
write that shares the view model's `busy` flag is out, a name save among them, and says
nothing; the model leaves that greying out, as CSD-037 §2.1 does for the same Save (one
`reason:` cannot say both why), so it does not check it.

**Check its build** opens CSD-087 (`Screen.VerifyAgent`) and **Claim** opens CSD-085
(`Screen.ClaimNode`); this card sends nothing for either.

```yaml csd:inputs
local:
  # The rename dialog, open over one row (`labelling`), and the name typed in it. The code opens it holding the
  # current name; a node with a name is section 2.2's.
  labelling:        {type: bool}
  label_draft:      {type: text, lives_while: labelling}
  label_result:     {type: enum, values: [none, refused, unknown], keyed_on: reason_id}
  # The confirm in front of Make known to the federation, and what the last announce came to.
  announce_confirm: {type: bool}
  announce_result:  {type: enum, values: [none, refused, unknown], keyed_on: reason_id}
reads:
  # GET /v1/setup/owned-nodes at the node's own address, no session (src/auth/bootstrap.rs `owned_nodes` :1753,
  # route :1867, behind require_loopback :1887). {owner, nodes: [{key_id, is_self, roster_member, announced?, label?,
  # agents?}]} (OwnedNode :1665-1688, owned_nodes_of :1699-1745); `nodes` is empty when the node has no owner (:1742).
  # `agents` is the subjects of the owner's standing community_trust grant about the node, other than the node and the
  # owner, and absent when there is no grant or none is named (:1716-1730): absent is unknown, never none.
  # `announced` is whether the owner binding stands at federation, absent when that read failed (:1713-1715).
  # `label` is the owner's newest device:label:v1 head for the key (:1704, :1734).
  # `refused` is 403 auth.loopback_only {error, reason_id} from a caller off the device (src/auth/loopback.rs:44-56).
  # The route is served, so an answer with no reason id (a bare 404, a 5xx) is `failed` (ownedNodesReadFailed).
  # `rows`: the answer holds a row ownedAgents() keeps. `labelled`: that row has a label. `announced`: that row says
  # `announced: true`; false and absent both offer Make known.
  owned:
    via: {verb: GET, path: /v1/setup/owned-nodes}
    of: []
    carries:
      refused:   {type: bool}
      rows:      {type: bool, facet: data}
      labelled:  {type: bool, facet: data}
      announced: {type: bool, facet: data}
    where:
      - "not owned.refused or not owned.rows"
      - "owned.rows or not (owned.labelled or owned.announced)"
  # GET /v1/self/occurrences?identity_key_id=...&include_revoked=true, read by load() after the owned nodes (CSD-037
  # section 2.1 gives its answers). This screen draws nothing from it.
  roster:
    via: {verb: GET, path: /v1/self/occurrences}
    of: []
writes:
  # POST /v1/self/occurrence/label {occurrence_key_id: <node key>, label}, the owner's session (src/self_devices.rs
  # label_occurrence :1130-1216, route :1550-1551). A node with no name yet: the owner's pen signs a device:label:v1
  # `scores` at cohort_scope self (:1188-1204). Self, entered at self: one step (CC's cell confirms only if it widens).
  label: {sends: [label_draft], row: {family: "device:label", verb: attest, scope: self}, entered_at: self, confirm: false, via: {verb: POST, path: /v1/self/occurrence/label}}
  # POST /v1/self/nodes/{node_key_id}/announce {}, the owner's session (src/self_devices.rs announce_node :1006-1076,
  # route :1545-1547). The owner's pen signs a new owner binding (delegates_to, the ownership family) of that node at
  # cohort_scope federation; the self binding stays (src/auth/ownership.rs:1706-1725). Widens from where it is entered.
  # In flight from the confirm until the node answers (`announcing`), which greys Make known.
  announce: {sends: [], row: {family: "ownership:{relation}:{target_kind}:{version}", verb: authorize, scope: federation}, entered_at: self, confirm: true, in_flight: true, via: {verb: POST, path: '/v1/self/nodes/{node_key_id}/announce'}}
defs:
  listed:   "owned = ok and not owned.refused"
  has_rows: "listed and owned.rows"
  # The dialog is drawn while it is open, unless an answered list has no row left to name.
  editing:  "labelling and not (listed and not owned.rows)"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/OwnedAgentsScreen.kt
instances:
  - {id: page, primitive: CardShell, was: screen_owned_agents}
  # The read's block. Loading, error and refused are OwnedNodesReadBlock (MyDevicesScreen.kt) under this card's tags
  # (OwnedAgentsTags); the code draws loading before the first read too. Populated is the rows.
  - id: list
    primitive: StateBlock
    of: owned
    states:
      idle:      "owned = idle"
      loading:   "owned = pending"
      error:     "owned = failed"
      refused:   "owned = ok and owned.refused"
      empty:     "listed and not owned.rows"
      populated: has_rows
    was: {empty: owned_agents_empty, populated: "row_owned_agent_${node.keyId}"}
  # One card per node: the name or 'Unnamed' (mobile.owned_agents_unnamed), the key in mono, Runs or May run an AI
  # assistant, and Known / Not yet known / not recorded.
  - {id: agent, primitive: ItemRow, of: owned, per: node, present: has_rows, was: "row_owned_agent_${node.keyId}"}
  - {id: name, primitive: FieldRow, of: owned, per: node, present: has_rows, was: "txt_owned_agents_name.${node.keyId}"}
  - {id: key, primitive: FieldRow, of: owned, per: node, present: has_rows, was: "txt_owned_agents_key.${node.keyId}"}
  - {id: kind, primitive: FieldRow, of: owned, per: node, present: has_rows, was: "txt_owned_agents_kind.${node.keyId}"}
  - {id: announced_state, primitive: FieldRow, of: owned, per: node, present: has_rows, was: "txt_owned_agents_announced_state.${node.keyId}"}
  # Make known to the federation, confirmed (gap announce-unconfirmed: the code has no sheet). Its words are open (section 6).
  - id: announce_sheet
    primitive: ConfirmSheet
    while: announce_confirm
    shows: []
    confirm:
      - set: {announce_confirm: false, announce_result: none}
      - issue: announce
        on_ok: [{ask: owned}]
        on_refused: [{set: {announce_result: refused}}]
        on_fail: [{set: {announce_result: unknown}}, {ask: owned}]
    cancel: [{set: {announce_confirm: false}}]
  - {id: announce_error, primitive: FieldRow, present: "announce_result = refused", was: owned_agents_announce_error}
  # No answer: it may or may not have been signed, and the list is read again (gap announce-no-answer).
  - {id: announce_unknown, primitive: FieldRow, present: "announce_result = unknown"}
  - {id: rename_dialog, primitive: CardShell, present: editing, was: dialog_owned_agent_rename}
  - {id: name_field, primitive: Field, var: label_draft, present: editing, was: input_owned_agent_name}
  - {id: label_refusal, primitive: FieldRow, present: "editing and label_result = refused"}
  - {id: label_unknown, primitive: FieldRow, present: "editing and label_result = unknown"}
```

```yaml csd:acts
acts:
  # The screen's composition: no button (see above).
  - {id: entry, effect: [{ask: owned}, {ask: roster}]}
  # Claim: opens CSD-085's screen.
  - {id: claim, effect: [{leave: true}], was: btn_owned_agents_claim}
  # Check its build: opens CSD-087's screen.
  - {id: verify, per: node, present: has_rows, effect: [{leave: true}], was: "btn_owned_agent_verify_${node.keyId}"}
  - {id: rename_open, per: node, present: has_rows, effect: [{set: {labelling: true, label_result: none}}], was: "btn_owned_agent_rename_${node.keyId}"}
  # A first name only; a rename is section 2.2's. The node trims the name and holds the rule (1 to 64 characters).
  - id: label_save
    present: "editing and not owned.labelled"
    enabled: "label_draft != blank"
    reason: self.label_empty
    effect:
      - issue: label
        on_ok: [{set: {labelling: false, label_result: none}}, {ask: owned}, {ask: roster}]
        on_refused: [{set: {label_result: refused}}]
        on_fail: [{set: {label_result: unknown}}, {ask: owned}]
    was: btn_owned_agent_rename_save
  - {id: label_cancel, present: editing, effect: [{set: {labelling: false, label_result: none}}], was: btn_owned_agent_rename_cancel}
  # Offered while the row is not known to be announced (`announced` false or absent). Greyed while an announce is out
  # (`announcing`); the code says nothing then (gap owned-agents-announce-busy-reason-undrawn).
  - {id: announce_open, per: node, present: "has_rows and not owned.announced", enabled: "announce != pending", reason: mobile.common_loading, effect: [{set: {announce_confirm: true}}, {open: announce_sheet}], was: "btn_owned_agent_announce_${node.keyId}"}
```

**Reading the blocks.** One read decides the list: not yet read, being read, unanswered,
refused, answered with no AI assistant, or answered with rows, and only the last draws
rows. Each row draws its name, key, kind and announced state, and offers Check its build,
Rename and, while it is not known to be announced, Make known to the federation. Make known
opens a confirm and only its confirm signs; it is greyed, saying why, while an announce is
out; a refusal stays drawn under the list until the next announce, and an announce that got
no answer reads the list again. Rename opens a
dialog; a first name is saved in one step, and Save is disabled, saying why, while the field
is blank. A refused save keeps the dialog open with the refusal in it; a save with no answer
reads the list again.

### 2.2 Rename and Release, under draft fences

**Renaming a node that has a name.** The node signs a `supersedes` of its current
`device:label` head (`label_heads`, `src/self_devices.rs:1087-1111`; the choice at
`:1195-1200`) at the same scope. CC's cell for a supersede is `widens: by_scope_change`,
`confirm: if_widens`, and `by_scope_change` is not a decidable arm before the cut
(CIRISConstitution, 2026-12-02; CSD-037 §2.3, CSD-091 §2.3), so the gate reads the boolean:
confirmed. The screen saves a rename in one step, as it saves a first name, so the rename's
Save stays here until the arm exists (gap `owned-agent-rename-unconfirmed`). A rename keeps
the row at the person's own scope, so it does not widen: once the arm is decidable this Save
joins §2.1's and the gap closes by deleting it.

```yaml csd5-draft
writes:
  # POST /v1/self/occurrence/label for a node that has a name: the owner's pen signs a `supersedes` of its current
  # device:label:v1 head at cohort_scope self. Confirmed in the model until by_scope_change is a decidable arm.
  relabel: {sends: [label_draft], row: {family: "device:label", verb: supersede, scope: self}, entered_at: self, confirm: true, via: {verb: POST, path: /v1/self/occurrence/label}}
acts:
  - id: relabel_save
    present: "editing and owned.labelled"
    enabled: "label_draft != blank"
    reason: self.label_empty
    effect:
      - issue: relabel
        on_ok: [{set: {labelling: false, label_result: none}}, {ask: owned}, {ask: roster}]
        on_refused: [{set: {label_result: refused}}]
        on_fail: [{set: {label_result: unknown}}, {ask: owned}]
    was: btn_owned_agent_rename_save
```

**Release.** The press opens the same confirm as My devices (`viewModel.askRelease`), and
everything after it, the two confirms, the outcome, Try again and Dismiss, is drawn by
`NodeReleaseSheets` and `ReleaseOutcome` in `IdentityManagementScreen.kt`, the same composables
CSD-133 draws. The reason it is not walked is CSD-133 §2.3's: `POST
/v1/self/nodes/{node_key_id}/release` (`release_node`, `src/self_devices.rs:759`) puts a
**withdraw** of the owner binding (and the node's occurrence of the owner), CC's cell gives a
withdraw `confirm: false`, L6 refuses a confirm in front of one, and the screen confirms it.
That is CSD-133's open question 2 (Eric rules; CIRISConstitution answers whether the cell
needs a stage), not repeated here. The block below is this door's press and the model of
what it opens, the same as CSD-133's; the confirms' and outcome's tags are not named here,
because they are CSD-133's and CSD-037's. The Release button is greyed while a release is
out and says nothing; the block names `mobile.common_loading`, the words of the working line
the outcome draws then. The greying is the button's only: its test hook calls `askRelease`
unguarded, so a driver can press it while a release is working (gap
`owned-agent-release-pressable-while-working`).

```yaml csd5-draft
local:
  confirming:     {type: enum, values: [none, first, force]}
  release_result: {type: enum, values: [none, refused, failed], keyed_on: reason_id}
writes:
  # POST /v1/self/nodes/{node_key_id}/release {force_self?} (src/self_devices.rs release_node :759, route :1541-1543).
  # The owner's withdraw of the owner binding(s) on that node and of its identity:occurrence row where it holds one
  # (evict_device). Confirmed by the screen; the pinned cell reads false (CSD-133 section 2.3).
  release: {sends: [], row: {family: "ownership:{relation}:{target_kind}:{version}", verb: withdraw, scope: federation}, confirm: true, in_flight: true, via: {verb: POST, path: '/v1/self/nodes/{node_key_id}/release'}}
acts:
  - {id: release, per: node, present: has_rows, enabled: "release != pending", reason: mobile.common_loading, effect: [{set: {confirming: first}}, {open: release_sheet}], was: "btn_owned_agent_release_${node.keyId}"}
  - {id: release_force, present: "release_result = refused", effect: [{set: {confirming: force, release_result: none}}, {open: force_sheet}]}
  - {id: release_dismiss, present: "(release_result != none or release = done) and release != pending", effect: [{set: {release_result: none}}, {drop: [release]}]}
view:
  - {id: release_outcome, primitive: FieldRow, present: "release = pending or release = done or release_result != none"}
  - id: release_sheet
    primitive: ConfirmSheet
    while: "confirming = first"
    shows: []
    confirm:
      - set: {confirming: none}
      - issue: release
        on_ok: [{set: {release_result: none}}, {ask: owned}]
        on_refused: [{set: {release_result: refused}}]
        on_fail: [{set: {release_result: failed}}, {ask: owned}]
  - id: force_sheet
    primitive: ConfirmSheet
    while: "confirming = force"
    shows: []
    confirm:
      - set: {confirming: none}
      - issue: release
        on_ok: [{set: {release_result: none}}, {ask: owned}]
        on_refused: [{set: {release_result: refused}}]
        on_fail: [{set: {release_result: failed}}, {ask: owned}]
```

Promoted together into a scratch copy of the card with the blocks of §2.1, the two fenced
blocks walk 23,857 states and break one law, L6, twice: the rename's Save sends a confirmed
write outside a ConfirmSheet's confirm, and the release's `confirm: true` stands against the
cell's false. No other law is broken.

### 2.3 Where the code differs from the card

Each entry is a place where the Kotlin does something other than what §2.1 and §2.2 say,
with a pattern that holds while it is so. `check_csd_code_gaps.py` fails when an entry's
pattern stops holding, so closing a gap means deleting its entry in the same commit.

```yaml csd:code_gaps
- id: announce-unconfirmed
  card: 'Make known to the federation signs an owner binding at federation from the person''s own list, which widens, so it is sent only from a ConfirmSheet''s confirm (`announce_sheet`, section 2.1; CC''s ownership authorize cell, confirm if_widens)'
  code: 'the button calls IdentityManagementViewModel.announceNode at the press; there is no sheet'
  issue: 'CIRISClient#682'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/OwnedAgentsScreen.kt
  open_while: 'onClick = \{ viewModel\.announceNode\(node\.keyId\) \}'
- id: announce-no-answer
  card: 'an announce that got no answer may or may not have been signed: it is drawn as that, and the list is read again (`announce_unknown`, section 2.1)'
  code: 'announceNode draws it as a refusal with the exception''s text (owned_agents_announce_error) and reads nothing; the bundle has no sentence for it'
  issue: 'CIRISClient#715'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/IdentityManagementViewModel.kt
  open_while: '_announceRefusal\.value = NodeRefusal\(null, e\.message, 0\)'
- id: owned-agents-refusal-raw-id
  card: 'a refusal of Make known or of a name is drawn in the reader''s language, by its reason id (section 2.1), as CSD-037''s refusalText does'
  code: 'the announce refusal line and the dialog''s refusal draw the raw reason id (`self.announce_refused`), else the node''s English, else "HTTP <status>"'
  issue: 'CIRISClient#715'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/OwnedAgentsScreen.kt
  open_while: 'it\.reasonId \?: it\.detail \?: "HTTP \$\{it\.statusCode\}"'
- id: owned-agent-label-no-answer
  card: 'a name save that got no answer says the name may or may not be kept, and the list is read again (`label_unknown`, section 2.1)'
  code: 'saveLabel draws a save with no answer as a refusal with the exception''s text in the dialog and reads nothing; the bundle has no sentence for it'
  issue: 'CIRISClient#715'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/IdentityManagementViewModel.kt
  open_while: '_labelRefusal\.value = NodeRefusal\(null, e\.message, 0\)'
- id: owned-agent-label-save-reason-undrawn
  card: 'a Save with no name typed says why (`self.label_empty`, L5)'
  code: 'Save is greyed with no reason'
  issue: 'CIRISClient#715'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/OwnedAgentsScreen.kt
  open_until: 'self\.label_empty'
- id: owned-agent-rename-unconfirmed
  card: 'renaming a node that has a name is a device:label supersede, confirmed in the model until by_scope_change is a decidable arm (section 2.2)'
  code: 'Save sends a rename in one step, as it sends a first name'
  issue: 'CIRISClient#728'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/OwnedAgentsScreen.kt
  open_while: 'onClick = \{ viewModel\.saveLabel\(name\.trim\(\)\) \}'
- id: owned-agents-announce-busy-reason-undrawn
  card: 'while an announce is out, Make known to the federation is greyed and says why (`announce_open`, section 2.1, L5)'
  code: 'every Make known button is greyed while one announce is out (`announcing`) and nothing says why; the bundle has no sentence for an announce in flight'
  issue: 'CIRISClient#715'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/OwnedAgentsScreen.kt
  open_while: 'enabled = announcing == null,'
- id: owned-agent-release-pressable-while-working
  card: 'Release is greyed while a release is out and cannot be pressed then (`release`, section 2.2)'
  code: 'the button passes `enabled` but its testableClickable calls askRelease unguarded, so a driver can press it while a release is working, which replaces ReleaseState.Working with a new confirm'
  issue: 'CIRISClient#629'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/OwnedAgentsScreen.kt
  open_while: 'testableClickable\("btn_owned_agent_release_\$\{node\.keyId\}"\) \{\s*viewModel\.askRelease\(node\.keyId\)'
```

## 3. Contracts (who)

All at the local node: the owned nodes need no session and are loopback only; the writes
need the owner's session. Source: CIRISServer v0.7.5, `src/`, read 2026-12-21, not run.

| value | endpoint | owner | state |
|---|---|---|---|
| the owned nodes | `GET /v1/setup/owned-nodes` → `{owner, nodes: [{key_id, is_self, roster_member, announced?, label?, agents?}]}` | CIRISServer | live (`src/auth/bootstrap.rs:1665-1753`, route `:1867`, loopback). `agents` absent = unknown, never none; it appears on a managed agent once the owner signs its `community_trust` request (CSD-131). `roster_member: false` can mean "not known to be" (CIRISPersist#1158). Off the device: 403 `auth.loopback_only` |
| rename | `POST /v1/self/occurrence/label {occurrence_key_id: <node key>, label}` | CIRISServer#840 | live for a node the person owns (`src/self_devices.rs:1155-1177`, route `:1550`); a first name is a `scores`, a rename a `supersedes`, both at `self` |
| announce | `POST /v1/self/nodes/{node_key_id}/announce` | CIRISServer#678 | live (`src/self_devices.rs:1006-1076`, route `:1545`): a new owner binding at `federation` |
| release | `POST /v1/self/nodes/{node_key_id}/release` | CIRISServer | live (`src/self_devices.rs:759`); held for the roster's quorum on the release branch (CSD-037). Its answers and refusals are CSD-133 §3's |
| shared reads of the view model it shares with My keys (CSD-037) | `GET /v1/self/occurrences`, falling back to `GET /v1/federation/self-key-record` for the key | CIRISServer | live — read on entry by `IdentityManagementViewModel.load()`; this screen draws none of them |
| version, status, last seen | none | CIRISServer · CC | **not carried**: needs a signed node-status row (a new family), not yet scoped. Rendered as nothing, never as a guess |

## 4. Flow (how)

1. Me › My devices (`destination_me`, `nav_me_devices`), then the page's last row,
   `nav_epistemic_owned_agents`: `screen_owned_agents`.
2. A node with `agents` shows "Runs an AI assistant"; rename it (`btn_owned_agent_rename_{key}` → `input_owned_agent_name` → `btn_owned_agent_rename_save`); the card shows the new name on the re-read.
3. On a node not yet announced, `btn_owned_agent_announce_{key}`; the card reads "Known to the federation" on the re-read.
4. `btn_owned_agent_release_{key}` opens CSD-037's release confirm.

## 5. QA plan

`OwnedAgentsTest`: the new fields decode and an older row leaves them unknown; agents come
first, nodes that may run one next, and the owner's own plain devices never appear; every
owned node is on at least one of this card and My devices, and a node that only may run an
agent is on both. The nav tests cover the placement and the screen's mapping.
`check_csd5.py` walks the gated part (§2.1). **Read from source, not observed on a node:**
every `where:` and every row of §3. No flow drives this card yet: a node whose `agents` is
named needs a managed agent paired under the owner (CSD-131).

## 6. Delta — card vs API vs CC

1. **No status.** An agent's version, health and last-seen need a signed node-status row;
   until one exists the card shows none of them.
2. **Retirement** is the agent's (T16); the card links the fact, not the act.
3. **Make known is confirmed, and its words are not written** (gap `announce-unconfirmed`).
   The sheet should say which device, that people can then find the person through it, and
   who signs, as the other three-fact sheets do; the client lead writes the words.
   **Authorize, not supersede: open for CIRISConstitution.** The source signs a new
   `delegates_to` at `federation` and leaves the `self` binding standing
   (`src/auth/ownership.rs:1706-1725`), which is an authorize, so this card says authorize.
   CSD-147 models the same promote, reached by `POST /v1/federation/announce`
   (`src/claim_remote.rs:1821`), the same way; it read "supersede" from the doc comment at
   `:1740-1741` ("from `cohort_scope: self` to `federation`") until this was checked against the
   code beside it. Either verb is confirmed at `federation` from `self`. Whether widening an
   owner binding should supersede the `self` one rather than stand beside it is
   CIRISConstitution's to say; until it does, both cards follow the source.
4. **Release's confirm** against CC's cell: CSD-133 §6, 2.
