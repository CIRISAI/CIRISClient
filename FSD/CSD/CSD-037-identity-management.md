# CSD-037 — My keys (My things › Devices & keys)

**CSD**: CSD-037 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, wave 1
**Under the destinations shell**: this roster is the ID entry's (Me › ID). Approve a new device (CSD-094) and the held changes (CSD-095) are drawn on this page and on the page My devices opens on, CSD-133's (the client lead's decision of 2026-12-18, CSD-149 §6.3, 12; §2.11 there).
**Flow**: `testing/flows/csd-037-devices-and-keys.yaml` (floor `>=0.6.7`: the self card, its name and copy rows, and "Require sign-in every time") and `testing/flows/csd-037-sign-out-from-me.yaml` (floor `>=0.6.16`, the destinations shell: Sign out through its confirm, then back in). `testing/flows/drafts/csd-037-sign-out-from-my-things.yaml` is the old grid's and does not run. No flow drives the roster, naming or Revoke yet

```yaml csd:stage
stage: sketched
owner: CIRISClient
```

## 1. Mission (why)

**A person can see every key that is currently *them*, one for each device that
acts as them, add another one, and evict a lost or stolen one from any device they still hold — and the screen tells
them the truth about what eviction does and does not undo.**

Serves **CC 3.3.6** (`identity_occurrence`, the legacy §5.6.8.8): the roster is
"what makes 'this is me, on another device' a cryptographic fact rather than a
guess". Its revocation rule is symmetric with its admission rule — "a `withdraws`
against an `identity_occurrence` Contribution issued by `identity_key_id` (or by
any current occurrence) evicts the occurrence" — which is the laptop-loss answer:
your phone evicts your stolen laptop, with no quorum and no Wise Authority.

And it serves **CC 4.5.12.1**, which is the part a device-management screen is
most tempted to soften: eviction stops the substrate wrapping *new* key grants;
"**No DEK rotation; no re-encryption**". CC 3.3.6.1 names the consequence as a
gap under the CC 1.13.3 honesty discipline — "Do not represent KEM rotation as
recovering the confidentiality of previously-wrapped content." The revoke
confirmation says that (§3, §6).

## 2. Surface (what)

**Three rosters, three cards (the steward's ruling, 2026-11-04).** My keys is the
self-key roster and its one remove, Revoke. Your devices (owned nodes) and
Release moved to My devices (CSD-133); agents and their Release are Agents you
own (CSD-132). Approve a new device stays here, because it adds a key to this
roster, and My devices links to it. The release confirmations and the rows below
that describe `release` are shared with those two cards.

```yaml csd:surface
surface: identity-management
screen: IdentityManagement
```

On the old grid `nav_map` derives `btn_my_things -> nav_instrument_devices_keys ->
nav_epistemic_identity_management`; in the destinations shell the page is Me › ID
(CSD-149). Three roles on one page: the roster and eviction (on a device already
enrolled), enrolling *this* device (on a new one), and the portable-ID repair path. On
0.6 only the first can land (§2.4).

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:identity_key_id
    use: display-only
    type: string
    example: "eric-moore-v1"
    renders: "the self fed-ID the roster belongs to — the node's BOUND OWNER, not the node key. Drawn as its NAME first (CIRISClient#405: `GET /v1/self/name` `display_name`, 'No name yet' when none), the key's short form under it, and copy buttons for the name, the short form (code with no device), the long code (every reachable device) and the full ID, plus Rename behind a confirm that says who sees it; the same `OwnIdentityBlock` as Share my ID (CSD-092, which holds the rows). The full `urn:…` is never drawn as text (#406); the tag carries the short form"
    tag: identity_self_key_id
  - ceg: x_private:own_display_name
    use: display-only
    type: string
    example: "mooreericnyc"
    renders: "the person's federation ID name, in the self card (see CSD-092 for the block's rows)"
    tag: txt_own_id_name
  - ceg: x_private:occurrence_key_id
    use: display-only
    type: string
    example: "ciris-phone-4a19c2"
    renders: "ciris-pho…19c2 (mono, middle-truncated) — one row per device"
    tag: "identity_row_{occurrenceKeyId}"
  - ceg: x_private:device_class
    use: display-only
    type: "enum[phone,laptop,agent]"
    example: "laptop"
    renders: "the wire's token as text (laptop, phone, agent), not translated, beside an icon for the class; untagged"
    tag: "proposed:txt_identity_management_key_class.<occurrence>"
  - ceg: x_private:has_encryption_pubkeys
    use: display-only
    type: bool
    example: true
    renders: "a chip (mobile.identity_has_encryption) when the occurrence is a Self-DEK recipient; nothing when it is not — an occurrence without them is fail-secure EXCLUDED from the cascade, and that absence is currently drawn as an absence"
    tag: "proposed:chip_identity_management_key_encryption.<occurrence>"
  - ceg: "hardware_custody:{platform}"
    bind: {platform: tpm}
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "NOT RENDERED. `SelfOccurrence.hardwareAttestation` is decoded and never drawn — the one field CC 4.5.12.3 names as where 'the security gradient lives'."
    tag: "proposed:identity_row_hardware"
    blocked_by: CIRISConstitution#107
  - ceg: x_private:asserted_at
    use: display-only
    type: timestamp
    example: "2026-09-01T11:02:44Z"
    renders: "2026-09-01T11:02:44Z (raw RFC-3339, unformatted; untagged)"
    tag: "proposed:txt_identity_management_key_since.<occurrence>"
  - ceg: x_private:occurrence_label
    use: display-only
    type: string
    example: "Work laptop"
    renders: "the row's headline: the name the person gave the device, or 'A device you haven't named yet' (mobile.device_unnamed_title) when it has none, with the short key in mono under it (#406). The node sends labels to the owner's own session only (src/self_devices.rs labels_for), so a public answer has none"
    tag: "identity_label_{occurrenceKeyId}"
  - ceg: x_private:occurrence_revoked
    use: display-only
    type: bool
    example: true
    renders: "a 'Revoked' chip (mobile.identity_revoked_badge) on a device the person evicted, which stays in the list as history with no Revoke; the roster is read with include_revoked=true"
    tag: "identity_revoked_{occurrenceKeyId}"
  - ceg: "ownership:{relation}:{target_kind}:{version}"
    bind: {relation: responsible_party, target_kind: node, version: v1}
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "on every row, 'Reachable' (announced: people can find you through this device) or 'Private' (only you see it). Announce is PER DEVICE (#655): it widens that node's owner-binding to federation, and strangers see only the reachable rows. The per-row field name is unconfirmed until CIRISClient#78"
    tag: "proposed:identity_row_reachability_{occurrenceKeyId}"
  - ceg: x_private:minted_fedcode
    use: display-only
    type: string
    example: "ciris1q…"
    renders: "this new device's fedcode, as text and QR, for the primary to enroll"
    tag: identity_enroll_fedcode
  - ceg: x_private:eviction_report
    use: display-only
    type: "list[string]"
    example: ["Done · Withdraw its ownership record", "Not done · Confirm the device is off your list"]
    renders: "ciris-server 0.5.218 (CIRISServer#700, `EvictionReport` in `src/self_devices.rs` @ `53d1ffb5`). When part of an eviction (revoke OR release — one act now) does not finish, the node answers 500 `self.evict_incomplete` (`self.release_incomplete` when only the binding witness failed) WITH the report. Rendered as `EvictionIncompleteBlock`: the id's sentence as the headline, one line per part — done (`withdrawn`, `occurrences_revoked`, `occurrences_already_revoked`) then not done (`failed[]`), each 'Done' / 'Not done' · the part in words (`mobile.evict_part_<part>`, four documented parts and a generic line for any other) · its key · the store's own error — then the history note ('Anything already shared with that device stays readable to it…', `mobile.evict_history_note`) and Try again, which re-sends the same act with the same `force_self`. Before this the 500 showed as raw text. A completed eviction shows 'Revoked {device}.' with the same history note. Pinned: `IdentityManagementDevicesTest.anIncompleteEvictionIsShownPartByPartAndTryAgainResendsTheSameAct`, `Server218ChatEvictWireTest.anIncompleteEvictionReachesTheScreenWithItsReport`"
    tag: "identity_revoke_incomplete"
```

Five of the twelve rows are `proposed:` (the class, the encryption chip, when the key was
added, hardware custody and reachability), and two of those are `unconfirmed`. The roster
and two things inside each row are tagged (`identity_device_list`,
`identity_row_{occurrenceKeyId}`, `identity_label_{occurrenceKeyId}`,
`identity_revoked_{occurrenceKeyId}`: `IdentityManagementScreen.kt:308, 316, 337, 349`; the
self key, `identity_self_key_id` at `:230`; the enrolled fedcode, `identity_enroll_fedcode`
at `:582`), so a flow can count devices, read their names and see which are revoked. The
class, the chip and the date are drawn untagged.

**Reachable or private, per device (0.5.218).** Announce is per device, and
the public roster is exactly the devices a person chose to announce on (#655).
This page is the owner's view, so it is where each device would say which
kind it is. The words are "Reachable" and
"Private", not "announced", because that is what the choice means to the
person. Making a device reachable from here is not wired: this
device's own announce is `POST /v1/federation/announce` (live), and the
per-device "make this device reachable" on the approving side,
`POST /v1/self/nodes/{node_key_id}/announce` (#678), is served (`src/self_devices.rs:1006`
in 0.7.5) and not wired here (CSD-094 §3). **Not drawn today:** a row carries no
reachable or private marker, and nothing on this page announces a device.

**Approve a new device** (CSD-094) sits directly below the roster, because it
adds a device to this person's identity (CC 3.3.6).

```yaml csd:states
populated: {tag: identity_device_list}
empty:     {tag: "proposed:state_identity_management_keys__empty", renders: "an answered roster with no rows. The code draws mobile.identity_roster_unreadable for it (IdentityManagementScreen.kt:294, untagged; gap roster-empty-drawn-unreadable)"}
loading:   {tag: "proposed:state_identity_management_keys__loading", renders: "a 14dp progress affordance and mobile.common_loading under the roster heading (:288), untagged, and only while no rows are held (gap roster-reread-keeps-rows)"}
error:     {tag: "proposed:state_identity_management_keys__error", renders: "mobile.identity_roster_unreadable in the roster's place (:294, untagged), under the error banner identity_error (:275), which is section 2.1's load_error"}
```

`identity_notice` (:260) is the success counterpart and must never carry a
failure; the two banners share a frame and differ only by container colour, which
is the `errorNeverLooksLikeEmpty` rule applied to the wrong pair — a notice and
an error also must not look alike.

### 2.1 The screen as a function of its inputs (CSD/5)

The blocks below are My keys as a function of three reads: who owns this device, the
person's key roster, and the node's warnings. The gate (`packaging/check_csd5.py`) walks
every state they allow and checks the registry's laws in each (`FSD/CSD5.md`). What it walks:
the self card and this device's sign-in block, the roster and its rows, naming a device that
has no name yet, Refresh, Back, the sign-out press and the repair card. **Not walked**, each
under a draft fence with its reason beside it: Revoke (§2.2), renaming a device that already
has a name (§2.3), the four cards that add a key or an identity (§2.4), and the sign-out
confirm (§2.5). Approve a new device (CSD-094) and the held changes (CSD-095), drawn on this
page, are their own cards' models. The self card's name and copy rows are CSD-092's
(`OwnIdentityBlock`), and "Require sign-in every time" under this device's sign-in is CSD-081's.
This card is the first to name `IdentityManagementScreen.kt`, so the tags the fenced parts draw
there (and the device-code and enrolment cards') are in the gate's record of tags no card
accounts for (`unclaimed_tags` in `packaging/csd5/baseline.json`; `python3
packaging/check_csd5.py --unclaimed CSD-037` lists them) until a walked model claims them.
Source: CIRISServer v0.7.5 (`d8beb4f`), `src/`, read 2026-12-21, not run.

**Where the screen begins.** `IdentityManagementViewModel.load()` reads, in order: the owned
nodes (`GET /v1/setup/owned-nodes`), whose `owner` is the person's key; then that key's
roster; then the node's warnings, whether the roster answered or not. The key is kept once
found (`_identityKeyId`), so Refresh reads the owner and the roster again without resolving
the key twice (`keyed`). The model starts these reads with `entry`, `list` and
`health_read`, acts with no button, as CSD-036's `read_aggregate` and CSD-080's `probe` do.
The code does not read when this screen opens: the view model is made once, when the app first
composes (`CIRISApp.kt`,
`viewModel { IdentityManagementViewModel(...) }`, which reads in its `init`), and My keys
draws the answer read then, or the one My devices or Agents you own last read on its way in
(both call `load()` when composed), until Refresh (gap `no-read-on-entry`). That first read
can come before the person signs in, and a roster read with no session is the public one: only
the devices the person announced, with no names.

**No owner, no roster.** With no bound owner, or when the owned nodes are refused or cannot be
read, the model draws the error line and asks no roster (`no_key`); the roster's block stays
`idle` under it until Refresh. The route is loopback only, so its refusal (403
`auth.loopback_only`, `src/auth/loopback.rs:44-56`) comes only from an app whose node address
is not this device's own (`CIRISApiClient.LOCAL_NODE_URL`, which the operator can set). The
code falls back to `GET /v1/federation/self-key-record`, which names the node's OWN key
(`src/federation_admin.rs:151-190`), not a person's, and lists that key's roster under "Your
fed-ID" and "Signed in on this device as" (gap `node-key-fallback`); only when that fails too
does it draw the error line, with "Your devices can't be shown right now" in the roster's
place. The error line draws the view model's English, and after a failed roster read the
exception's message; neither is in the 29 bundles.

**The roster's states.** A roster not yet read, being read, unanswered or answered is drawn
as that. An answered roster with no rows is `empty`, the node's statement. The code draws
"Your devices can't be shown right now" for it (gap `roster-empty-drawn-unreadable`). A
re-read draws loading in place of the rows, and a failed one the error, never the rows read
before; the code keeps the old rows through both (gap `roster-reread-keeps-rows`). Refresh
lets go of a roster read that is still out (`drop`), so an older answer is never drawn; the
code starts a second read beside the first and draws whichever answers last (gap
`roster-older-answer-drawn`). An answer with no reason id (a 500 `{error}`, or axum's
plain-text 400 when `identity_key_id` is missing) is `failed`. The carried facts are one
row's: a `per:` instance is checked for one element (`FSD/CSD5.md` §6, item 3).

**Whose roster it is.** The answer's `audience` says whose view it is: `owner` when the caller
is the identity's own session, `public` for anyone else (`src/auth/occurrence.rs:218-221`),
who sees only the devices the owner announced, never their names (`:274-279`), and an empty
list when there are none or the node cannot tell which (`:235-251`). The model draws a public
answer as that, with a line saying so over the rows (`public_note`), and offers no Name on it,
because the label route takes only the owner's own session; nor does it call a row of it
unnamed, since a public answer carries no names at all. The code does not decode `audience`,
so it draws a public answer as the person's whole roster, every row "A device you haven't
named yet", with Name and Revoke on it (gap `roster-audience-unread`); the bundle has no
sentence for the line yet (§7, question 5). Each row also carries `agreed`: whether the
device itself counts the binding (`OccurrenceView`, `:120-127`; a binding the device never
agreed to "resolves nothing"). The client does not decode it, and how such a row is drawn is
open (§7, question 7).

**Naming a device.** Name opens the editor under the row and Save sends the typed name. For a
device with no name yet the node signs a `device:label` `scores` at `cohort_scope` self
(`src/self_devices.rs:1130-1218`): an attest at the person's own scope, entered on the
person's own screen, which does not widen, so it takes one step (CC's cell: confirm if it
widens). A device that has a name is renamed by a `supersedes` (§2.3). A revoked device may be
named too (`:1151-1154`). A refusal is drawn by its id (`identity_label_refusal`): 400
`self.label_empty` or `self.bad_request`, 404 `self.not_your_device`, 401 or 403
`self.owner_session_required`, 403 `self.delegate_may_not_author` or
`self.author_signer_unavailable`, 503 `self.store_unavailable` (`:96-166`). A save that got no
answer says the name may or may not be kept, and the roster is read again (`label_unknown`);
the code draws it as a refusal with the exception's text and reads nothing (gap
`label-no-answer`), and the bundle has no sentence for it yet. A Save with no name typed says
why (`self.label_empty`); the code greys it with no reason (gap `label-save-reason-undrawn`).
While any write of this page is out the code also greys every Name and the field, saying
nothing; the model leaves that out, as it leaves out time (`FSD/CSD5.md` §6, item 1).

**The repair card.** Drawn only when the node's health names a key of this roster under
`federation.key_subject_blind` (CIRISServer#490, `models/federation/SubjectBlindKey.kt`), with
"How to repair this identity" only when the warning gives a route that resolves; a failed
health read draws nothing, by design (`refreshSubjectBlind`). ciris-server 0.7.5 raises that
code nowhere in `src/`, so on 0.6 the card is never drawn. The model keeps it because the
client draws it for any node that sends it.

**Sign out and Back.** `btn_logout` hands to the one sign-out (`auth/SignOut.kt`). In every
person's app (the destinations shell) it opens the shell's three-fact confirm over this screen
(`ui/shell/SignOutConfirm.kt`); on the old grid, in test mode only, it signs out at once.
Either way the next screen is Login, or this one again after Cancel, so the model has the
press leave; the confirm and its write are §2.5. Back opens the chat (`Screen.Interact`,
`CIRISApp.kt`, the `Screen.IdentityManagement` arm's `onBack`), not the place My keys was opened
from.

```yaml csd:inputs
local:
  # The roster's key, kept once it is found (`_identityKeyId`): Refresh then reads the roster at once.
  keyed:        {type: bool}
  # The name editor, open under one device's row (`labelling`), and the name typed in it. The editor opens blank
  # for a device with no name yet; for one that has a name it opens holding it, and that Save is section 2.3's.
  labelling:    {type: bool}
  label_draft:  {type: text, lives_while: labelling}
  label_result: {type: enum, values: [none, refused, unknown], keyed_on: reason_id}
reads:
  # GET /v1/setup/owned-nodes on the device itself, no session (src/auth/bootstrap.rs `owned_nodes` :1753,
  # route :1867). {owner, nodes}: `owner` is the bound owner's key id, null on an unclaimed node (:1691-1695).
  # Loopback only: a caller off the device is refused 403 auth.loopback_only (src/auth/loopback.rs:44-56), an answer
  # with no owner. No answer, or one with no reason id, is `failed`.
  owned:
    via: {verb: GET, path: /v1/setup/owned-nodes}
    of: []
    carries:
      refused: {type: bool}
      owner:   {type: bool, facet: data}
    where:
      - "not owned.refused or not owned.owner"
  # GET /v1/self/occurrences?identity_key_id=<owner>&include_revoked=true (src/auth/occurrence.rs:209-325).
  # {identity_key_id, audience, occurrences: [{occurrence_key_id, device_class, has_encryption_pubkeys,
  # hardware_attestation?, asserted_at, revoked, agreed, label?}]}. `public` is `audience: "public"`: the caller is
  # not the identity's own session (:218-221), so the rows are only the devices the owner announced, and no row has
  # its label (:274-279). The owner's session sees every row and its label. A 500 {error} and axum's 400 carry no
  # reason id: `failed`.
  roster:
    via: {verb: GET, path: /v1/self/occurrences}
    of: []
    carries:
      public:     {type: bool, facet: data}
      rows:       {type: bool, facet: data}
      labelled:   {type: bool, facet: data}
      revoked:    {type: bool, facet: data}
      encryption: {type: bool, facet: data}
    where:
      - "roster.rows or not (roster.labelled or roster.revoked or roster.encryption)"
      - "not (roster.public and roster.labelled)"
  # GET /v1/system/health on the node (src/health.rs:583-615): `blind` is a federation.key_subject_blind warning
  # that names a key of this roster; `repair` is a route in it that resolves against the node.
  health:
    via: {verb: GET, path: /v1/system/health}
    of: []
    carries:
      blind:  {type: bool, facet: data}
      repair: {type: bool, facet: data}
    where:
      - "health.blind or not health.repair"
writes:
  # POST /v1/self/occurrence/label {occurrence_key_id, label}, the owner's session (src/self_devices.rs:1130-1218,
  # route :1550). A device with no name yet: the owner's pen signs a device:label:v1 `scores` at cohort_scope self.
  label: {sends: [label_draft], row: {family: "device:label", verb: attest, scope: self}, entered_at: self, confirm: false, via: {verb: POST, path: /v1/self/occurrence/label}}
defs:
  owner_known: "owned = ok and not owned.refused and owned.owner"
  no_key:      "not keyed and (owned = failed or (owned = ok and (owned.refused or not owned.owner)))"
  listed:      "roster = ok and roster.rows"
  editing:     "labelling and listed"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/IdentityManagementScreen.kt
instances:
  # The self card; its content is CSD-092's OwnIdentityBlock (the name, the short key, copy and rename).
  - {id: self_card, primitive: CardShell, was: identity_self_card}
  - {id: self_key, primitive: FieldRow, was: identity_self_key_id}
  # This device: 'Signed in on this device as ...', and how, when the login recorded it (models/SignInMethod.kt).
  - {id: this_device, primitive: CardShell, was: identity_this_device}
  - {id: signed_in_as, primitive: FieldRow, was: identity_signed_in_as}
  # The error banner. The drafted writes of section 2.4 draw their refusals and failures in it too.
  - {id: load_error, primitive: FieldRow, present: "no_key or roster = failed", was: identity_error}
  - id: keys
    primitive: StateBlock
    of: roster
    states:
      idle:      "roster = idle"
      loading:   "roster = pending"
      error:     "roster = failed"
      empty:     "roster = ok and not roster.rows"
      populated: listed
    was: {populated: identity_device_list}
  # A public answer, said as such over its rows: what anyone may see of this person's devices (gap
  # roster-audience-unread). The bundle has no sentence for it yet (section 7, question 5).
  - {id: public_note, primitive: FieldRow, of: roster, present: "roster = ok and roster.public"}
  # One card per key: its name or 'A device you haven't named yet' (mobile.device_unnamed_title), the short key in
  # mono under it, then 'Revoked', the class, the encryption chip and when it was added (the last three untagged).
  - {id: key, primitive: ItemRow, of: roster, per: occurrence, present: listed, was: "identity_row_${occ.occurrenceKeyId}"}
  - {id: key_name, primitive: FieldRow, of: roster, per: occurrence, present: listed, was: "identity_label_${occ.occurrenceKeyId}"}
  - {id: key_class, primitive: FieldRow, of: roster, per: occurrence, present: listed}
  - {id: key_since, primitive: FieldRow, of: roster, per: occurrence, present: listed}
  - {id: key_revoked, primitive: Chip, of: roster, per: occurrence, present: "listed and roster.revoked", was: "identity_revoked_${occ.occurrenceKeyId}"}
  - {id: key_encryption, primitive: Chip, of: roster, per: occurrence, present: "listed and roster.encryption"}
  - {id: label_editor, primitive: CardShell, present: editing, was: identity_label_editor}
  - {id: label_field, primitive: Field, var: label_draft, present: editing, was: input_identity_device_label}
  - {id: label_refusal, primitive: FieldRow, present: "editing and label_result = refused", was: identity_label_refusal}
  - {id: label_unknown, primitive: FieldRow, present: "editing and label_result = unknown"}
  - {id: repair, primitive: CardShell, of: health, present: "health = ok and health.blind", was: identity_repair_card}
  - {id: repair_key, primitive: FieldRow, of: health, present: "health = ok and health.blind", was: identity_repair_key_id}
```

```yaml csd:acts
acts:
  # The reads the view model starts by itself (see above): no button.
  - {id: entry, present: "owned = idle and not keyed and roster = idle", effect: [{ask: owned}]}
  - {id: list, present: "roster = idle and (keyed or owner_known)", effect: [{set: {keyed: true}}, {ask: roster}]}
  - {id: health_read, present: "roster in [ok, failed] and health = idle", effect: [{ask: health}]}
  - {id: back, effect: [{leave: true}], was: btn_identity_back}
  # refresh(): the owned nodes again, then the roster for the kept key (the whole chain when none is kept).
  - {id: refresh, effect: [{ask: owned}, {drop: [roster]}, {drop: [health]}], was: btn_identity_refresh}
  # Hands to the shell's sign-out (section 2.5).
  - {id: sign_out, effect: [{leave: true}], was: btn_logout}
  # Not on a public answer: the label route takes only the owner's own session (src/self_devices.rs:1135).
  - {id: label_open, per: occurrence, present: "listed and not roster.public", effect: [{set: {labelling: true, label_result: none}}], was: "btn_identity_label_${occ.occurrenceKeyId}"}
  # A first name only; a rename is section 2.3's. The node trims the name and holds the rule (1 to 64 characters).
  - id: label_save
    present: "editing and not roster.labelled"
    enabled: "label_draft != blank"
    reason: self.label_empty
    effect:
      - issue: label
        on_ok: [{set: {labelling: false, label_result: none}}, {ask: owned}, {ask: roster}, {drop: [health]}]
        on_refused: [{set: {label_result: refused}}]
        on_fail: [{set: {label_result: unknown}}, {ask: roster}, {drop: [health]}]
    was: btn_identity_label_save
  - {id: label_cancel, present: editing, effect: [{set: {labelling: false, label_result: none}}], was: btn_identity_label_cancel}
  # Opens the node's repair route in the browser.
  - {id: repair_open, present: "health = ok and health.blind and health.repair", effect: [{leave: true}], was: btn_identity_repair_action}
```

### 2.2 Revoke, under a draft fence

Revoke is the act this card exists for (CC 3.3.6: your phone evicts your stolen laptop), and
the gate does not walk it, for the reason CSD-133 §2.3 gives for Release, the same act on the
node (`evict_device`, `src/self_devices.rs:395-538`). `POST /v1/self/occurrence/revoke` puts a
**withdraw**: the owner's signed `withdraws` of the device's `identity:occurrence:v1` row
(`withdraw_occurrence`, `:290-330`) and, with `force_self` for the device answering, of that
node's owner-binding too. CC's table gives `identity:occurrence` withdraw `confirm: false` (one
step; `undo` by a two-path attest), and L6 refuses a confirm in front of it. The screen puts a
confirm in front of Revoke (three facts: the key, what changes, who signs) and a second one in
front of revoking the device being used (its third fact: this device loses access), and Try
again re-sends the act after an incomplete eviction with no confirm at all. CC's table also
has `identity:occurrence_revocation` attest, `confirm: true` with no way back, whose policy at
stage `user_self` is the roster's two-path `self_roster_evict` (CC 3.3.6.4); the node does not
write that row. CSD-095 §3 sets both cells beside what the node writes. **Open question 1**:
is an eviction one step, as the withdraw cell says, or confirmed, as the screen is and as the
revocation cell would be? Eric rules on the screen; CIRISConstitution answers which row the
eviction of a self-roster occurrence is. CC 4.5.12.1 is why the screen confirms: nothing
already shared with the device is re-encrypted, and the confirm says so before the button
(`mobile.identity_revoke_effect`).

**On 0.6 an eviction lands or fails; it is never held.** The held arm fires only when the
write fails with `federation_self_roster_not_landed`, and persist 62.0.4 and 62.0.5 construct
no such error (CSD-095 §3.1). The code keeps the held outcome (`RevokeState.Held`,
`mobile.identity_revoke_held`) for a node that holds one.

**A revoke that got no answer is drawn as a refusal.** The node signs before it answers, so a
lost answer can follow an eviction that happened. Release has its own outcome for that
(`ReleaseState.NoAnswer`, CSD-133 §2.3); Revoke draws `RevokeState.Refused` with the
exception's text and reads nothing again (gap `revoke-no-answer-as-refusal`), and the bundle
has no sentence for it. The block below gives the lost answer its own value (`unknown`), whose
`on_fail` reads the roster again.

The refusals are one outcome in the model (`FSD/CSD5.md` §6 item 2). The built screen draws
four: a refusal by id (`identity_revoke_message`), the offer to revoke the device being used
after `self.release_self_requires_force` (`btn_identity_revoke_force`), the part-by-part account
with Try again after `self.evict_incomplete` or `self.release_incomplete`
(`identity_revoke_incomplete`, its `identity_revoke_part_<n>` lines and
`identity_revoke_history_note`, `EvictionReportView.kt`), and the held line. The model draws the
offer and Try again after any refusal, a superset of the code. The Revoke buttons are greyed
while a revoke is out and say nothing; the block names `mobile.common_loading`, the words of
the working line drawn then (`identity_revoke_working`).

```yaml csd5-draft
local:
  confirming:    {type: enum, values: [none, first, force]}
  revoke_result: {type: enum, values: [none, refused, unknown], keyed_on: reason_id}
writes:
  # POST /v1/self/occurrence/revoke {identity_key_id, occurrence_key_id, reason?, force_self?}, the owner's session
  # (src/self_devices.rs revoke_occurrence :893, route :1557). The owner's pen signs a `withdraws` of the device's
  # identity:occurrence:v1 row, at that row's own cohort_scope (withdraw_occurrence :312-322), which persist derives
  # (key_plane::occurrence_row, not in this checkout): `scope: self` is a reading, and CC's withdraw cell does not
  # turn on the scope. force_self withdraws the answering node's owner-binding too.
  # 200 the report; 500 self.evict_incomplete or self.release_incomplete with it; 409 self.release_self_requires_force;
  # 404 self.not_your_device; 400 self.bad_request; 401 or 403 self.owner_session_required; 403
  # self.delegate_may_not_author or self.author_signer_unavailable; 503 self.store_unavailable. Confirmed by the
  # screen; the pinned cell reads false. Not on a public answer, which the owner gate refuses.
  revoke: {sends: [], row: {family: "identity:occurrence", verb: withdraw, scope: self}, entered_at: self, confirm: true, in_flight: true, via: {verb: POST, path: /v1/self/occurrence/revoke}}
acts:
  - {id: revoke_open, per: occurrence, present: "listed and not roster.revoked and not roster.public", enabled: "revoke != pending", reason: mobile.common_loading, effect: [{set: {confirming: first}}, {open: revoke_sheet}], was: "btn_identity_revoke_${occ.occurrenceKeyId}"}
  - {id: revoke_force, present: "revoke_result = refused", effect: [{set: {confirming: force, revoke_result: none}}, {open: force_sheet}], was: btn_identity_revoke_force}
  - id: revoke_retry
    present: "revoke_result = refused"
    effect:
      - issue: revoke
        on_ok: [{set: {revoke_result: none}}, {ask: roster}]
        on_refused: [{set: {revoke_result: refused}}]
        on_fail: [{set: {revoke_result: unknown}}, {ask: roster}]
    was: btn_identity_revoke_retry
  - {id: revoke_dismiss, present: "(revoke_result != none or revoke = done) and revoke != pending", effect: [{set: {revoke_result: none}}, {drop: [revoke]}], was: btn_identity_revoke_dismiss}
view:
  - {id: revoke_working, primitive: FieldRow, present: "revoke = pending", was: identity_revoke_working}
  - {id: revoke_outcome, primitive: FieldRow, present: "revoke != pending and (revoke = done or revoke_result != none)", was: identity_revoke_outcome}
  - {id: revoke_message, primitive: FieldRow, present: "revoke_result = refused", was: identity_revoke_message}
  - {id: revoke_incomplete, primitive: FieldRow, present: "revoke_result = refused", was: identity_revoke_incomplete}
  - id: revoke_sheet
    primitive: ConfirmSheet
    while: "confirming = first"
    shows: []
    confirm:
      - set: {confirming: none}
      - issue: revoke
        on_ok: [{set: {revoke_result: none}}, {ask: roster}]
        on_refused: [{set: {revoke_result: refused}}]
        on_fail: [{set: {revoke_result: unknown}}, {ask: roster}]
    cancel: [{set: {confirming: none}}]
    was: {root: sheet_identity_revoke, fact_1: identity_revoke_fact_1, fact_2: identity_revoke_fact_2, fact_3: identity_revoke_fact_3, note: identity_revoke_note, confirm: btn_identity_revoke_confirm, cancel: btn_identity_revoke_cancel}
  - id: force_sheet
    primitive: ConfirmSheet
    while: "confirming = force"
    shows: []
    confirm:
      - set: {confirming: none}
      - issue: revoke
        on_ok: [{set: {revoke_result: none}}, {ask: roster}]
        on_refused: [{set: {revoke_result: refused}}]
        on_fail: [{set: {revoke_result: unknown}}, {ask: roster}]
    cancel: [{set: {confirming: none}}]
    was: {root: sheet_identity_revoke_force, fact_1: identity_revoke_force_fact_1, fact_2: identity_revoke_force_fact_2, fact_3: identity_revoke_force_fact_3, note: identity_revoke_force_note, confirm: btn_identity_revoke_force_confirm, cancel: btn_identity_revoke_force_cancel}
```

Promoted into a scratch copy of the card with the blocks of §2.1, the fenced block walks
40,676 states (25,136 stored) and breaks one law, L6, twice: the write's `confirm: true`
against the cell's false, and Try again sending the write outside a ConfirmSheet's confirm.
No other law is broken.

### 2.3 Renaming a device, under a draft fence

A device that already has a name (`roster.labelled`) is renamed by a `supersedes` of its
current `device:label` row (`label_heads`, `src/self_devices.rs:1087`; the choice at
`:1195-1200`), at the same scope. CC's cell for a supersede is `widens: by_scope_change`,
`confirm: if_widens`, and `by_scope_change` is not a decidable arm before the cut
(CIRISConstitution, 2026-12-02; CSD-091 §2.3, Replace), so the gate reads the boolean:
confirmed. The screen saves a rename in one step, as it saves a first name, so the rename's
Save stays here until the arm exists (gap `rename-unconfirmed`). The editor's field, Cancel
and refusal line are the gated ones of §2.1; in the code the field opens holding the current
name.

```yaml csd5-draft
writes:
  # POST /v1/self/occurrence/label for a device that has a name: the owner's pen signs a `supersedes` of its current
  # device:label:v1 row, at cohort_scope self. Confirmed in the model until by_scope_change is a decidable arm.
  relabel: {sends: [label_draft], row: {family: "device:label", verb: supersede, scope: self}, entered_at: self, confirm: true, via: {verb: POST, path: /v1/self/occurrence/label}}
acts:
  - id: relabel_save
    present: "editing and roster.labelled"
    enabled: "label_draft != blank"
    reason: self.label_empty
    effect:
      - issue: relabel
        on_ok: [{set: {labelling: false, label_result: none}}, {ask: owned}, {ask: roster}, {drop: [health]}]
        on_refused: [{set: {label_result: refused}}]
        on_fail: [{set: {label_result: unknown}}, {ask: roster}, {drop: [health]}]
    was: btn_identity_label_save
```

Promoted the same way it walks 3,226 states and breaks L6 once: Save sends a confirmed write
outside a ConfirmSheet's confirm. A rename keeps the row at the person's own scope, so it does
not widen: once `by_scope_change` is a decidable arm the cell reads one step, this Save joins
§2.1's, and the gap closes by deleting it.

### 2.4 The four ways to add a key, under a draft fence

Four cards on this page add a key or an identity, each at one press: "Add a key a device
already made" (`POST /v1/self/occurrence`), "Log in as yourself on another device" with "Mint
this device's fed-ID" (`POST /v1/self/identity`), the portable software occurrence
(`POST /v1/self/occurrence/portable`) and "Associate existing fedID" (`POST /v1/self/associate`).
Each lands a row CC's table confirms every time: an `identity:occurrence` attest (a key
admitted to the self roster, two-path `self_roster_add`, CC 3.3.6.4) or, for the mint, the
person's first `key:record`, whose way back nobody has written down: its `undo` cell is `gap`,
so that confirm is provisional, and no sheet may say the mint cannot be undone (`FSD/CSD5.md`
§9). So the gate refuses all four as built (L6: a confirmed write sent outside a ConfirmSheet's
confirm). **And on 0.6 none of them lands:**

* **Add a key.** The route takes the person's signed request, not a session
  (`src/auth/occurrence.rs:69-77`). The app sends its session and never signs, so every add
  answers 401 `{"error": "missing x-ciris-key-id"}` with no reason id; a signed one would
  answer 501 `auth.signed_request_awaits_persist` (`src/auth/verify.rs:52-74`). The view model
  matches "401" in the message and draws "Sign in as yourself first, then add the device.",
  which no sign-in fixes (gap `add-key-wrong-remedy`). On 0.6 a new device joins by CSD-093
  and CSD-094.
* **Mint this device's fed-ID.** Loopback, and the owner's session once the device is owned
  (`src/identity.rs:1415-1604`). The app sends no label, so the alias is the node's own,
  `<keystore_alias>-user` (`:1461`). Where this home holds that alias the node refuses 409 `self_identity.alias_held` and writes
  nothing, and the view model draws "Couldn't mint this device's identity:" with the
  exception's text, not the id's sentence. Where it does not (an owner who minted under a name
  of their own), the node mints a second person key and makes it this home's active one
  (`ActiveAlias::Adopt`, `:1530`, written at `:661-664`): read from the source, not run. This
  card is the 0.5 path for a new device; on 0.6 the new device's side is CSD-093.
* **Portable occurrence and Associate.** Both routes answer 501
  `self.portable_occurrence_awaits_persist` ("Adding a portable key to your identity isn't
  available yet.", `src/compose.rs:1302-1309`). Associate draws it by its id
  (`txt_identity_associate_refusal`); the portable card draws "Couldn't create the portable
  occurrence:" with the exception's text. The hardware-custody refusal and its "use software
  custody instead" button (0.5.218, CIRISServer#639) cannot appear on 0.6.

**Open question 2** (Eric): are these four cards drawn on 0.6 at all, when none of them can
land there? Until it is answered the card says what they do. Scan QR and YubiKey are drawn and
never enabled, and L9 refuses an Action that is never enabled (a scratch copy that declares
Scan QR so fails `L9: Action scan_qr is never enabled`): Scan QR has no camera capture
behind it (it would be a `QrCode` `scan`), and YubiKey says "(coming soon)" in its own label.
Browse opens the platform's folder picker, which fills the field; an edit of the field stands
for it. The banners these cards set are English written in the view model ("Portable software
identity occurrence created: ...", "Associated this device as ..."), not bundle strings.

```yaml csd5-draft
local:
  device_code:   {type: text}
  minted:        {type: bool}
  portable_dir:  {type: text}
  associate_dir: {type: text}
  seal:          {type: bool}
  associate_refused: {type: bool}
  # The banner pair: identity_notice after a write that landed, identity_error (section 2.1's load_error) after
  # one refused or unanswered.
  outcome:       {type: enum, values: [none, done, refused, unknown], keyed_on: reason_id}
writes:
  add_key:   {sends: [device_code], row: {family: "identity:occurrence", verb: attest, scope: self}, entered_at: self, confirm: true, via: {verb: POST, path: /v1/self/occurrence}}
  # Provisional: CC's key:record attest cell is confirm always, and its undo is `gap`.
  mint:      {sends: [], row: {family: "key:record", verb: attest, scope: self}, entered_at: self, confirm: true, via: {verb: POST, path: /v1/self/identity}}
  portable:  {sends: [portable_dir], row: {family: "identity:occurrence", verb: attest, scope: self}, entered_at: self, confirm: true, via: {verb: POST, path: /v1/self/occurrence/portable}}
  associate: {sends: [associate_dir, seal], row: {family: "identity:occurrence", verb: attest, scope: self}, entered_at: self, confirm: true, via: {verb: POST, path: /v1/self/associate}}
acts:
  - id: add
    enabled: "device_code != blank"
    reason: mobile.identity_add_desc
    effect:
      - issue: add_key
        on_ok: [{set: {outcome: done}}, {ask: roster}]
        on_refused: [{set: {outcome: refused}}]
        on_fail: [{set: {outcome: unknown}}, {ask: roster}]
      - set: {device_code: blank}
    was: btn_identity_add_device
  - id: enroll
    present: "not minted"
    effect:
      - issue: mint
        on_ok: [{set: {minted: true, outcome: done}}]
        on_refused: [{set: {outcome: refused}}]
        on_fail: [{set: {outcome: unknown}}, {ask: owned}]
    was: btn_identity_enroll_this_device
  - {id: enroll_dismiss, present: minted, effect: [{set: {minted: false}}], was: btn_identity_enroll_dismiss}
  - id: portable_create
    enabled: "portable_dir != blank"
    reason: mobile.identity_portable_desc
    effect:
      - issue: portable
        on_ok: [{set: {outcome: done}}, {ask: roster}]
        on_refused: [{set: {outcome: refused}}]
        on_fail: [{set: {outcome: unknown}}, {ask: roster}]
    was: btn_identity_portable_create
  - id: associate_from_dir
    enabled: "associate_dir != blank"
    reason: mobile.identity_associate_desc
    effect:
      - set: {associate_refused: false}
      - issue: associate
        on_ok: [{set: {outcome: done}}, {ask: owned}]
        on_refused: [{set: {associate_refused: true}}]
        on_fail: [{set: {outcome: unknown}}, {ask: owned}]
    was: btn_identity_associate_dir
  - id: associate_software
    present: associate_refused
    enabled: "associate_dir != blank"
    reason: mobile.identity_associate_desc
    effect:
      - set: {seal: false, associate_refused: false}
      - issue: associate
        on_ok: [{set: {outcome: done}}, {ask: owned}]
        on_refused: [{set: {associate_refused: true}}]
        on_fail: [{set: {outcome: unknown}}, {ask: owned}]
    was: btn_identity_associate_software
view:
  - {id: notice, primitive: FieldRow, present: "outcome = done", was: identity_notice}
  - {id: add_code, primitive: Field, var: device_code, was: input_identity_device_code}
  - {id: enroll_qr, primitive: QrCode, prefix: qr, present: minted, was: identity_enroll_qr}
  - {id: enroll_fedcode, primitive: FieldRow, present: minted, was: identity_enroll_fedcode}
  - {id: portable_card, primitive: CardShell, was: identity_portable_card}
  - {id: portable_path, primitive: Field, var: portable_dir, was: input_identity_portable_dir}
  - {id: associate_card, primitive: CardShell, was: identity_associate_card}
  - {id: associate_path, primitive: Field, var: associate_dir, was: input_identity_associate_dir}
  - {id: seal_choice, primitive: Choice, var: seal, was: switch_identity_associate_hardware}
  - {id: associate_refusal, primitive: FieldRow, present: associate_refused, was: txt_identity_associate_refusal}
```

Promoted the same way, the fenced block walks 1,536,064 states (677,248 stored), over the
300,000 one part may have (a promotion splits it into parts), and breaks L6 five times, once for each press that sends a confirmed
write outside a ConfirmSheet's confirm (Add, Mint, Create, Associate, and the software-custody
retry). No other law is broken. Its disabled presses name the card's own description as their
reason (`mobile.identity_add_desc`, `mobile.identity_portable_desc`,
`mobile.identity_associate_desc`), which says what the field needs; the code greys them with no
reason.

### 2.5 The sign-out confirm, under a draft fence

`POST /v1/auth/logout` revokes the session (`src/auth/session.rs:1095-1122`, route `:1325`:
204, or 401 `auth.session.missing_bearer` / `auth.session.invalid_token`). It signs no row. The
client clears the stored session first and lands on Login whatever the node answers
(`SettingsViewModel.logout`; a failure is logged). In every person's app the shell puts its
three-fact confirm in front (`ui/shell/SignOutConfirm.kt`: what is signed out, what stays on
this device, how to sign back in), and `testing/flows/csd-037-sign-out-from-me.yaml` drives it.
The gate refuses a confirm in front of a write that signs no row and has a way back
(`rowless_confirm_unruled`; the one ruled case is CSD-145's stop), and signing out is undone by
signing in again. **Open question 3** (Eric for the screen, CIRISConstitution for the rule):
is the sign-out confirm ruled, as CSD-145's stop is? The sheet is the shell's
(`SignOutConfirm(signOut)` in `CIRISApp.kt`), drawn over each screen that signs out under the
destinations shell (this one and Settings both call `signOut.ask()` there), so its gated home may
be CSD-149 rather than this card. The block replaces §2.1's `sign_out` press.

```yaml csd5-draft
writes:
  sign_out: {sends: [], row: null, confirm: true, via: {verb: POST, path: /v1/auth/logout}}
acts:
  - {id: sign_out, effect: [{open: sign_out_sheet}], was: btn_logout}
view:
  - id: sign_out_sheet
    primitive: ConfirmSheet
    shows: []
    confirm:
      - issue: sign_out
        on_ok: [{leave: true}]
        on_refused: [{leave: true}]
        on_fail: [{leave: true}]
    was: {root: sheet_sign_out, fact_1: sign_out_fact_1, fact_2: sign_out_fact_2, fact_3: sign_out_fact_3, confirm: btn_sign_out_confirm, cancel: btn_sign_out_cancel}
```

Promoted the same way, it walks 6,452 states and breaks two laws: L6
(`rowless_confirm_unruled`) and L3 (its `on_fail` reads nothing again; after a sign-out there
is no session to read with). The sheet's tags are drawn in `ui/shell/SignOutConfirm.kt`, which a
promotion adds to `kotlin:`.

### 2.6 Where the code differs from the card

```yaml csd:code_gaps
- id: no-read-on-entry
  card: 'the screen reads who owns this device, then the roster and the node''s warnings, when it opens (`entry`, section 2.1)'
  code: 'IdentityManagementViewModel is made once, when CIRISApp first composes, and reads in its init; My keys never reads on entry, so it draws the answer read at app start (which can come before sign-in, when the node answers the public roster) or the one My devices or Agents you own last read, until Refresh'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/IdentityManagementScreen.kt
  open_until: 'LaunchedEffect\(Unit\) \{ viewModel\.(load|refresh)\(\) \}'
- id: node-key-fallback
  card: 'with no bound owner, or when the owned nodes are refused or cannot be read, the screen says so and reads no roster (`no_key`, section 2.1)'
  code: 'load() falls back to GET /v1/federation/self-key-record, which names the node''s own key, and lists that key''s roster under Your fed-ID and Signed in on this device as'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/IdentityManagementViewModel.kt
  open_while: 'runCatching \{ devices\.selfKeyId\(\) \}'
- id: roster-reread-keeps-rows
  card: 'a re-read of the roster draws loading in place of the rows, and a failed one the error, never the rows read before (L3, L11)'
  code: 'Refresh and a saved name keep the old rows while the roster is read again (the loading line shows only when no rows are held), and a failed read keeps them under the error banner'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/IdentityManagementScreen.kt
  open_while: 'if \(loading && occurrences\.isEmpty\(\)\)'
- id: roster-older-answer-drawn
  card: 'Refresh lets go of a roster read that is still out (`drop`), so an answer to an older read is never drawn (section 2.1; FSD/CSD5.md section 6, item 1)'
  code: 'refresh() and a saved name start a roster read whether or not one is out, and load() (which My devices and Agents you own call) skips only while _loading is set, which a saved name''s read never sets; refreshRoster keeps no sequence (refreshOwnedNodes does), so whichever answer arrives last is drawn, older or not'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/IdentityManagementViewModel.kt
  open_while: '\.onSuccess \{\n\s*_occurrences\.value = it\.occurrences'
- id: roster-empty-drawn-unreadable
  card: 'an answered roster with no rows is `empty`, the node''s statement (L3)'
  code: 'every answer with no rows sets rosterUnreadable and is drawn as Your devices can''t be shown right now'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/IdentityManagementViewModel.kt
  open_while: '_rosterUnreadable\.value = it\.occurrences\.isEmpty\(\)'
- id: roster-audience-unread
  card: 'the roster''s `audience` tells the owner''s view (every device, with its name) from anyone else''s (only the announced devices, no names): a public answer is drawn with a line that says so and offers no Name (`public_note`, `label_open`, section 2.1)'
  code: 'SelfOccurrencesResponse has no audience member and the view model reads none, so a public answer is drawn as the person''s whole roster, every row A device you haven''t named yet, with Name and Revoke on its rows'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/IdentityManagementViewModel.kt
  open_until: '\.audience\b'
- id: label-no-answer
  card: 'a name save that got no answer says the name may or may not be kept, and the roster is read again (`label_unknown`, section 2.1)'
  code: 'saveLabel draws a save with no answer as a refusal with the exception''s text (identity_label_refusal) and reads nothing; the bundle has no sentence for it'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/IdentityManagementViewModel.kt
  open_while: '_labelRefusal\.value = NodeRefusal\(null, e\.message, 0\)'
- id: label-save-reason-undrawn
  card: 'a Save with no name typed says why (`self.label_empty`, L5)'
  code: 'Save is greyed with no reason; the field''s hint gives the limit, not why Save is greyed'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/IdentityManagementScreen.kt
  open_until: 'self\.label_empty'
- id: rename-unconfirmed
  card: 'renaming a device that has a name is a device:label supersede, confirmed in the model until by_scope_change is a decidable arm (section 2.3)'
  code: 'Save sends a rename in one step, as it sends a first name'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/IdentityManagementScreen.kt
  open_while: 'onSave = \{ viewModel\.saveLabel\(labelDraft\) \}'
- id: revoke-no-answer-as-refusal
  card: 'a revoke that got no answer is its own outcome: it may or may not have happened, and the roster is read again (section 2.2)'
  code: 'revokeDevice draws it as RevokeState.Refused with the exception''s text and reads nothing again; the bundle has no sentence for it'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/IdentityManagementViewModel.kt
  open_while: 'RevokeState\.Refused\(occurrenceKeyId, NodeRefusal\(null, e\.message, 0\)\)'
- id: add-key-wrong-remedy
  card: 'the 401 of POST /v1/self/occurrence says the request was not signed by the person''s key (missing x-ciris-key-id), which no sign-in fixes (section 2.4)'
  code: 'addDevice matches 401 in the message and draws Sign in as yourself first, then add the device.'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/IdentityManagementViewModel.kt
  open_while: 'msg\.contains\("401"\) -> "Sign in as yourself first'
```

## 3. Contracts (who)

Source: CIRISServer v0.7.5 (`d8beb4f`), `src/`, read 2026-12-21, unless a row says otherwise.
The owned nodes, the mint and the portable routes are loopback only; the roster read takes
the session when there is one; the writes need the owner's session.

| value | endpoint | owner | state |
|---|---|---|---|
| the self fed-ID | `GET /v1/setup/owned-nodes` → `owner`, falling back to `GET /v1/federation/self-key-record` | CIRISServer | live: `src/auth/bootstrap.rs:1753` (route `:1867`, loopback, no session; off the device 403 `auth.loopback_only`; `owner` is null on an unclaimed node). The fallback answers the node's OWN key (`src/federation_admin.rs:151-190`, 404 `federation.self_key_record_not_held`, 503 `federation.self_key_record_unreadable`), not a person's; the card does not draw it as the person's (§2.1, gap `node-key-fallback`) |
| the roster | `GET /v1/self/occurrences?identity_key_id=…` | CIRISServer | live: `src/auth/occurrence.rs:209-325`. Who asks decides what they see: the owner's own session sees every row and its label (`audience: "owner"`); anyone else sees only the devices the person announced, and an empty list when there are none, the same answer as an unknown identity (`audience: "public"`). A store failure is 500 `{error}` with no reason id. `SelfOccurrencesResponse` has no `audience` (gap `roster-audience-unread`). Which devices are announced is read with `GET /v1/self/contact-code`, not from a flag on the rows |
| reachable / private on a row | same route, owner session | CIRISServer | **unconfirmed** field name (CIRISClient#78); not drawn |
| make a device reachable | this device: `POST /v1/federation/announce` (owner-gated, loopback; the RNS announce follows on the next boot). Another device: `POST /v1/self/nodes/{node_key_id}/announce` on the approving side (`src/self_devices.rs:1006`) | CIRISServer | served; not called from this screen (CSD-094 §3) |
| approve a new device | `POST /v1/setup/claim-remote` | CIRISServer | specified in CSD-094 |
| add a device | `POST /v1/self/occurrence` | CIRISServer | called, and **never lands on 0.6**: the route demands the person's signed request (`x-ciris-key-id` and its signatures) before anything else (`src/auth/occurrence.rs:69-77`). The client sends its session and does not sign, so every call answers 401 `{"error": "missing x-ciris-key-id"}`; a signed one answers 501 `auth.signed_request_awaits_persist` (`src/auth/verify.rs:52-74`). The view model draws "Sign in as yourself first", the wrong remedy (gap `add-key-wrong-remedy`). There is no owner-session variant; on 0.6 a device joins by CSD-093 and CSD-094 (§2.4) |
| evict a device | `POST /v1/self/occurrence/revoke {identity_key_id, occurrence_key_id, reason?, force_self?}` | CIRISServer (`src/self_devices.rs:893`, route `:1557`) | **called**: the owner's session, the owner's pen signing a `withdraws` of the device's `identity:occurrence:v1` row (`withdraw_occurrence`, `:290-330`). The confirm is the shared ConfirmSheet (`sheet_identity_revoke`): Key · What changes ('It can no longer act as you or receive anything new. What was already shared with it stays readable to it.') · Signed by. A refusal is a `NodeRefusal` drawn by id; an incomplete eviction is §2's `x_private:eviction_report`; no answer is drawn as a refusal (gap `revoke-no-answer-as-refusal`). The model is §2.2 |
| revoke the device you are using (`force_self`) | same route, `force_self: true` | CIRISServer | **called, behind a second confirm.** `force_self` is required when the occurrence is one of the keys of the node serving the request: the eviction then also withdraws that node's owner-binding and ends the owner's authority there; without it the node refuses `self.release_self_requires_force` (409). The client never decides which device is "this one": the node does, by refusing. So the first attempt goes without force, the refusal is explained (`identity_revoke_outcome`: 'That is this device') with 'Revoke it anyway…' (`btn_identity_revoke_force`), then a SECOND ConfirmSheet (`sheet_identity_revoke_force`) whose third fact says 'This device loses access. You are signed out here, and it no longer knows you as its owner.', and only then `force_self: true`. Pinned: `IdentityManagementDevicesTest.revokingThisDeviceSendsForceSelfOnlyAfterTheSecondConfirm`, `…cancellingTheSecondRevokeConfirmForcesNothing`, `Server218ChatEvictWireTest.forceSelfIsOnTheWireOnlyWhenAsked` |
| evict a device on a 0.5.217 node | `POST /v1/self/occurrence/revoke` | CIRISServer | 0.5.217 only: the route demanded the person's request signature, so the app's bearer got 401. From 0.5.218 it is on the self-device router and authorised by the owner's session (CIRISServer#700); a request with no session answers 401 `self.owner_session_required`, and a delegated session is refused `self.delegate_may_not_author`. Revoke and Release are ONE act (`evict_device`, `src/self_devices.rs:395-538`): withdraw the owner-binding and the occurrence row, kick replication, read both back, and answer with each part done or failed plus `history`; any failed part is `self.evict_incomplete` (500, `x_private:eviction_report`, §2) |
| release a device, held for the roster's quorum | `POST /v1/self/nodes/{node_key_id}/release` and `POST /v1/self/occurrence/revoke` → with two or more roster keys, `{held: true, bindings_pending_quorum: [node]}` | CIRISServer | **never held on 0.6**: the held arm fires only when the write fails with `federation_self_roster_not_landed`, which persist 62.0.4 and 62.0.5 do not construct (CSD-095 §3.1), so a revoke lands or fails. A node that holds one is drawn as held, never as done (`RevokeState.Held`, CSD-095) |
| hand a node back | `POST /v1/self/nodes/{node_key_id}/release` | CIRISServer (`src/self_devices.rs:759`, owner session) | CSD-133's and CSD-132's act; their release confirms and outcomes are drawn by this screen's file, and CSD-133 keeps them under a draft fence (its §2.3), so no card claims those tags yet |
| the node's own warnings | `GET /v1/system/health` on the NODE | CIRISServer `src/health.rs:583-615` | live: `SelfDevicesApi.nodeWarnings()`, the node's (not the brain's) warnings. `federation.key_subject_blind` is raised nowhere in 0.7.5, so the repair card is not drawn on 0.6 (§2.1) |
| mint this device's fed-ID | `POST /v1/self/identity` | CIRISServer | live, loopback (`src/identity.rs:1415-1604`, route `:1679`), first run open, then the owner's session. Called with no label: 409 `self_identity.alias_held` where this home holds `<keystore_alias>-user`, else a second person key, adopted as this home's active one (`:1530`, `:661-664`). Read from the source, not run (§2.4) |
| portable ID / repair | `POST /v1/self/occurrence/portable`, `POST /v1/self/associate` | CIRISServer | **501 on 0.6**, both: `self.portable_occurrence_awaits_persist`, "Adding a portable key to your identity isn't available yet." (`src/compose.rs:1302-1309`, `src/not_in_0_6.rs:25-31`). Called (§2.4) |
| where the associated device's key lives | `POST /v1/self/associate {device: "tpm" \| "software"}` → `device_custody` | CIRISServer (0.5.218, CIRISServer#639) | 0.5.218 only: a host with no hardware-sealed storage refused 409 `self.associate.hardware_custody_unavailable`, drawn by id (`txt_identity_associate_refusal`) with `btn_identity_associate_software`, which re-sends with `device: "software"`. On 0.6 the route answers 501 before custody is read |
| associate from a YubiKey | `POST /v1/self/associate {yubikey, key_id, mldsa_usb_dir, pkcs11}` | CIRISServer (CIRISServer#618) | **not built**: `btn_identity_associate_yubikey` is a disabled "coming soon", and on 0.6 the route answers 501 |
| `revoked` on a row | `GET /v1/self/occurrences?include_revoked=1` | CIRISServer | live; **wired** (`include_revoked=true`) |
| `label` on a row | same route; owner-session only | CIRISServer | live; **wired** (`SelfOccurrence.label`; `self_devices::labels_for`) |
| name a device | `POST /v1/self/occurrence/label` | CIRISServer | live (`src/self_devices.rs:1130-1218`, route `:1550`); **wired**: a first name is §2.1's `label` (a `scores`), a rename §2.3's `relabel` (a `supersedes`). Refusals: 400 `self.label_empty` (1 to 64 characters after trimming) or `self.bad_request`, 404 `self.not_your_device`, 401 or 403 `self.owner_session_required`, 403 `self.delegate_may_not_author` or `self.author_signer_unavailable`, 503 `self.store_unavailable` (`src/self_devices.rs:96-166`) |
| `hardware_attestation` rendering | already on the wire | CIRISClient | **decoded and not drawn** |
| sign out of this device | `btn_logout` in the **This device** block: "Signed in on this device as {identity}", plus "via Google/Apple" or "with a password on this node" only when the client recorded the method at sign-in (`models/SignInMethod.kt`) | CIRISClient | **live**: there is no account in CIRIS, only identities, so sign-out lives with the identity it ends. In the destinations shell it opens the shell's confirm (§2.5); Settings keeps a second `btn_logout`, which CIRISAgent#1181's gate drives |
| the node's half of signing out | `POST /v1/auth/logout` | CIRISServer (`src/auth/session.rs:1095-1122`, route `:1325`) | called by `SettingsViewModel.logout` after the stored session is cleared (CSD-022 §3): 204, or 401 `auth.session.missing_bearer` / `auth.session.invalid_token`; a failure is logged and the app lands on Login all the same |
| sign out from My things (the old grid) | `btn_my_things_sign_out` in the My things sheet → ConfirmSheet `sheet_sign_out` (`btn_sign_out_confirm` / `_cancel`) with three facts: what is signed out (this device's sign-in; it is revoked, and the app forgets it) · what stays on this device (language and display settings, the devices added; identity, contacts, chats and files are kept) · how to sign back in (Login, the same way; resetting this device is on that screen) | CIRISClient | **live under `CIRIS_VARIANT_SHELL=circles` only** (test mode). It runs `auth/SignOut.kt`'s `SignOut`, the ONE sign-out: it stops the chat's polling, runs `SettingsViewModel.logout` (secure storage cleared by `clearSession`, then the node's logout route), drops the in-memory token, which is what resets consent, contacts and chat state in `CIRISApp`, and lands on Login. In the destinations shell, every person's app since CIRISClient#547, there is no My things, so both `btn_logout`s (Me › ID, Me › preferences) open this confirm first. Pinned: `SignOutOnEveryInstallTest` |

## 4. Flow (how)

Sign in on an enrolled device; open Me › ID (My things › Devices & keys › My keys on the old
grid). The screen draws what its view model read last (§2.1), so press Refresh first.

```yaml
expect:
  state: populated
  visible: [identity_self_key_id, identity_device_list]
  count: {of: "identity_row_*", min: 1}
  each: {of: "proposed:txt_identity_management_key_class.*", one_of: [phone, laptop, agent]}
```

Name a device that has no name: click `btn_identity_label_<occurrenceKeyId>`, type into
`input_identity_device_label`, click `btn_identity_label_save`.

```yaml
expect:
  text: {"identity_label_<occurrenceKeyId>": "<the typed name>"}
```

Add a second device the 0.6 way, CSD-093 on the new device and CSD-094's Approve here (this
page's add-a-key card cannot land on 0.6, §2.4), then Refresh:

```yaml
expect:
  count: {of: "identity_row_*", eq: 2}
```

Evict it: click `btn_identity_revoke_<occurrenceKeyId>`, then `btn_identity_revoke_confirm`.
The roster is read with `include_revoked=true`, so the device stays in the list, marked.

```yaml
expect:
  count: {of: "identity_row_*", eq: 2}
  visible: ["identity_revoked_<occurrenceKeyId>", identity_revoke_outcome]
  text: {"proposed:identity_revoke_dek_note": "already shared"}
```

The last line's tag is `proposed:`: the sentence is the history note
(`mobile.evict_history_note`, §2), which carries no tag of its own in the outcome. On a node
that is down:

```yaml
expect:
  state: error
  visible: [identity_error]
```

## 5. QA plan

**Platforms.** All five, and this is one of the few screens where the *pair* is
the test: the enroll flow needs two clients against one node. Desktop + Android
is the cheapest pair.

**Driven today.** `testing/flows/csd-037-devices-and-keys.yaml` (the self card and the
sign-in setting) and `testing/flows/csd-037-sign-out-from-me.yaml` (sign out through the
confirm, then back in) run on every leg. Naming a device and Revoke have no flow yet; both are
writes the person signs, and Revoke needs a second device to evict.

**Observed and read.** What the two flows assert (the self card and its rows, the sign-in
setting, and signing out through the confirm) is observed where they run, on the legs of the
five-platform run; this card's CSD/5 blocks were written from reading, and nothing was run for
them. Read from source and not observed: every `where:`, every answer shape and refusal id in
§2 and §3 (CIRISServer v0.7.5), the roster's two audiences, what the mint does on an owned
home, and the code's behaviour the gaps of §2.6 describe. The scope persist gives an
occurrence's withdraw (`key_plane::occurrence_row`) is not in this checkout and was not read.

**Not tested here.** The QR scan (camera capture is a platform affordance with no
endpoint, and the button is never enabled); the add-a-key, mint, portable and associate
cards, which cannot land on 0.6 (§2.4); hardware attestation, which no CI device produces;
the repair card, which no 0.6 node raises.

## 6. Delta — card vs API vs CC

* **Releasing a device takes the roster's quorum, and the device erases
  itself** (CIRISServer `feat/release-by-roster-quorum`, unreleased; on 0.6 nothing is
  held, §3). The data
  belongs to the roster, never to the device: to give a new owner anything,
  the person shares it with them. The release confirm must say "This device
  will erase itself. Your data stays with you and your other devices.", and a
  held release reads as held (CSD-095), never as done.
* **Moving a device.** Giving a device to someone else is a release, then the
  new owner claims the erased device as new (CSD-085, with its new NodeCode and
  PIN). Taking a device into your own devices is a release by its old owner,
  then add-device by approval from one of yours (CSD-094, CSD-092). A device
  never joins a second fed-ID's roster (CC 3.3.6.3: one fed-ID per roster).

* **The 0.5.216 device-identity work is consumed.** `label`, `revoked` under
  `include_revoked`, `POST /v1/self/occurrence/label` and
  `POST /v1/self/nodes/{id}/release` are wired (§3): a roster of bare key ids is
  a roster a person cannot act on, because "evict the laptop" requires knowing
  which key id is the laptop. The row's name and its Revoked chip are tagged
  (`identity_label_{occurrenceKeyId}`, `identity_revoked_{occurrenceKeyId}`). The
  revoke confirm and its outcome still name the device by its key, not by that
  name ("Revoked ciris-pho…19c2."), which is the #406 rule broken on the sheet a
  person reads before evicting.
* **CC → card, the honesty gap — closed.** A person evicting a stolen laptop is
  entitled to read, at that moment, that history already shared stays shared
  and only new content is withheld (CC 4.5.12.1, CC 3.3.6.1). The revoke
  ConfirmSheet says so before the destructive button, and the outcome repeats
  it (§3).
* **CC → card, the missing gradient.** CC 4.5.12.3 says the security gradient of
  single-vouch admission "lives in the optional `hardware_attestation` field, not
  in the admission rule". The client decodes that field and never draws it, so
  the one thing that distinguishes a hardware-rooted device from a software one
  is invisible on the screen whose whole job is to distinguish devices.
* **A CC conflict to escalate, not to paper over.** The roster route answers
  anyone, and the client's own comment calls it "public §5.6.8.8 binding
  metadata". Since 0.5.218 a stranger sees only the devices the person announced
  (`audience: "public"`, `src/auth/occurrence.rs:218-245`), which narrows the
  read without stating its scope. CC 3.1.3.1 says publishing a self's
  occurrence set broadly is "an attendance map of a person's devices … the CC 5.2
  structural-invisibility promise inverted", and CC 3.3.6 nowhere grants the roster
  `cohort_scope: federation`. **Ask (CIRISServer):** state the roster's
  `cohort_scope` on the route and gate it accordingly; a read of *which devices a
  named person owns* by anyone who asks needs a written constitutional basis, and
  none is written.
* **API → card, a listed device that is not yet you.** Every row carries `agreed`
  (`src/auth/occurrence.rs:120-127`, CIRISPersist#932, CIRISServer#871): `false` when the
  roster lists a binding the device itself never agreed to, which "resolves nothing" for
  authorization, consent or rooms, and always `false` on a revoked row. The client does not
  decode it (`SelfOccurrence` has no `agreed`), so such a device reads on this screen exactly
  like one that acts as the person, on the screen whose mission is "every key that is
  currently *them*". How it is drawn is open (§7, question 7).
* **A narrowing worth naming.** CC 3.3.6 closes `device_class` over six values
  (`phone | laptop | server | embedded | agent | service`); persist's
  `check_device_class` and the client both allow three. Not a defect — a
  substrate narrowing of a CC vocabulary — but the CSD records it so that
  "embedded" arriving one day is a known widening and not a parse failure.
* **Placement.** Correct, and the instrument's name is doing real work: this is
  *devices and keys*, the one place a person's identity is a list of things they
  hold.

## 7. Open questions (who decides)

1. **Is an eviction one step or confirmed?** The node writes the `identity:occurrence`
   withdraw (one step in CC's table); the screen confirms twice; CC's
   `identity:occurrence_revocation` attest is confirmed with no way back. Eric rules on the
   screen; CIRISConstitution answers which row the eviction of a self-roster occurrence is,
   and whether the withdraw cell needs a stage for it (§2.2).
2. **Are the four add paths drawn on 0.6?** Add a key, Mint, Portable and Associate cannot land
   on a 0.6 node (§2.4), and CSD-093 and CSD-094 replace the first two. Eric decides whether
   the page keeps them.
3. **Is the sign-out confirm ruled?** It is a confirm in front of a write that signs no row
   and has a way back, which only CSD-145's stop may have. Eric for the screen,
   CIRISConstitution for the rule; and whether its gated home is CSD-149 (§2.5).
4. **What does the mint do on an owned home?** With no label it re-points this home's active
   person key when the owner minted under a name of their own (`src/identity.rs:1460-1530`).
   CIRISServer decides whether that should refuse instead (§2.4).
5. **The words for an empty roster, and for a public one.** "No keys enrolled yet. Add one
   below." (`mobile.identity_roster_empty`) points at the add-a-key card, which cannot land on
   0.6, and the view model reasons that the owner's own roster always holds the device asking,
   so an empty answer may only ever be a public one. The line over a public answer
   (`public_note`, §2.1) has no sentence in the bundle at all. Eric decides both once the code
   draws `empty` as the node's statement and reads `audience` (gaps
   `roster-empty-drawn-unreadable`, `roster-audience-unread`).
6. **The roster's cohort scope.** CIRISServer, with the CC basis (§6).
7. **How is a device drawn that the roster lists and that never agreed to the binding?**
   (`agreed: false`, §6.) Eric decides the screen; CIRISConstitution answers whether such a
   row is an occurrence of the person at all under CC 3.3.6, since persist does not count it.
