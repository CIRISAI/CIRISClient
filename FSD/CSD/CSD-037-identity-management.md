# CSD-037 — My keys (My things › Devices & keys)

**CSD**: CSD-037 · **Standard**: CSD/3 (`CSD.md`) · **Origin**: the Locked Spec, wave 1
**Under the destinations shell**: this roster is the ID entry's (Me › ID). Approve a new device (CSD-094) and the held changes (CSD-095) are drawn on the page My devices opens on, CSD-133's (the client lead's decision of 2026-12-18, CSD-149 §6.3, 12; §2.11 there).
**Flow**: unwritten — the tags below are the contract the flow will drive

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

`nav_map` derives `btn_my_things -> nav_instrument_devices_keys ->
nav_epistemic_identity_management`. Three roles on one page: the roster and
eviction (on a device already enrolled), enrolling *this* device (on a new one),
and the portable-ID repair path.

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
    renders: "laptop"
    tag: "proposed:identity_row_device_class"
  - ceg: x_private:has_encryption_pubkeys
    use: display-only
    type: bool
    example: true
    renders: "a chip (mobile.identity_has_encryption) when the occurrence is a Self-DEK recipient; nothing when it is not — an occurrence without them is fail-secure EXCLUDED from the cascade, and that absence is currently drawn as an absence"
    tag: "proposed:identity_row_encryption"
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
    renders: "2026-09-01T11:02:44Z (raw RFC-3339, unformatted)"
    tag: "proposed:identity_row_asserted_at"
  - ceg: x_private:occurrence_label
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "NOT RENDERED — the node has served `label` since 0.5.216 and the Kotlin model has no field for it, so every row is a key id"
    tag: "proposed:identity_row_label"
  - ceg: x_private:occurrence_revoked
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "NOT RENDERED — the node serves `revoked` under `include_revoked=1` and the client never asks, so an evicted device leaves no visible trace"
    tag: "proposed:identity_row_revoked"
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

Eight of the eleven rows are `proposed:` and five are `unconfirmed`. The roster
itself is tagged (`identity_device_list`, `identity_row_{occurrenceKeyId}`,
`identity_self_key_id`: `IdentityManagementScreen.kt:170, 228, 236`; and the enrolled fedcode, `identity_enroll_fedcode` at `:423`), but
nothing inside a row is, so a flow can count devices and click one it cannot
read.

**Reachable or private, per device (0.5.218).** Announce is per device, and
the public roster is exactly the devices a person chose to announce on (#655).
This page is the owner's view, so it shows
every device and says which kind each is. The words are "Reachable" and
"Private", not "announced", because that is what the choice means to the
person. Making a device reachable from here is not wired: this
device's own announce is `POST /v1/federation/announce` (live), and the
per-device "make this device reachable" on the approving side,
`POST /v1/self/nodes/{node_key_id}/announce` (#678), is 0.5.218
(`src/self_devices.rs:338-423`) and not wired here (CSD-094 §3). A private row
therefore offers "Make reachable" only when it is the device in hand.

**Approve a new device** (CSD-094) sits directly below the roster, because it
adds a device to this person's identity (CC 3.3.6).

```yaml csd:states
populated: {tag: identity_device_list}
empty:     {tag: "proposed:identity_roster_empty", renders: "mobile.identity_roster_empty (IdentityManagementScreen.kt:223) — untagged today"}
loading:   {tag: "proposed:identity_loading", renders: "a 14dp progress affordance beside the roster heading and NO empty sentence (:217)"}
error:     {tag: identity_error, renders: "the error banner at :202 — a real tag, and the only one of the four that exists"}
```

`identity_notice` (:187) is the success counterpart and must never carry a
failure; the two banners share a frame and differ only by container colour, which
is the `errorNeverLooksLikeEmpty` rule applied to the wrong pair — a notice and
an error also must not look alike.

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| the self fed-ID | `GET /v1/setup/owned-nodes` → `owner`, falling back to `GET /v1/federation/self-key-record` | CIRISServer | live — `bootstrap.rs:1489`, `federation_admin.rs:900` |
| the roster | `GET /v1/self/occurrences?identity_key_id=…` | CIRISServer | live — `src/auth/occurrence.rs:668`, **unauthenticated** on 0.5.217. On 0.5.218 (#655) the owner's session sees every row; anyone else sees only announced nodes and an owner with none announced gets the unknown-identity empty answer, marked only by a top-level `audience: "owner" \| "public"`. `SelfOccurrencesResponse` has no `audience`, so a session mismatch would render "No devices enrolled yet" over a roster the node withheld — error looking like empty. Not wired; it reads together with `GET /v1/self/contact-code`'s per-device `announced`, which is where "public vs private device" lives (there is no per-row flag) |
| reachable / private on a row | same route, owner session | CIRISServer | **unconfirmed** field name (CIRISClient#78) |
| make a device reachable | this device: `POST /v1/federation/announce` (`src/claim_remote.rs:1250`, live, owner-gated, loopback; the RNS announce follows on next boot). Another device: `POST /v1/self/nodes/{node_key_id}/announce` on the approving side (0.5.218, `src/self_devices.rs:338-423`) | CIRISServer | this device **live**; another device **0.5.218, not wired** (#678; CSD-094 §3) |
| approve a new device | `POST /v1/setup/claim-remote` | CIRISServer | live; specified in CSD-094 |
| add a device | `POST /v1/self/occurrence` | CIRISServer | live on the node — `occurrence.rs:663` (handler `:288`) — and **unreachable from this client**: the route demands the person's hybrid request signature (`x-ciris-key-id` + Ed25519/ML-DSA-65, `auth/verify.rs`) before anything else, and the client only ever sends a Bearer; `federationHttpClient` does not sign. Every call answers 401 "missing x-ciris-key-id", which the view model renders as "Sign in as yourself first" — the wrong remedy. There is no owner-session variant. blocked_by: a signing path in the client or an owner-session route on the node |
| evict a device (0.5.218) | `POST /v1/self/occurrence/revoke {identity_key_id, occurrence_key_id, reason?, force_self?}` | CIRISServer (`src/self_devices.rs::revoke_occurrence`) | **0.5.218, called** — owner session bearer, the owner's pen signs server-side (CIRISServer#700). The confirm is the shared ConfirmSheet (`identity_revoke_confirm` / `_cancel`): Device · What changes ('It can no longer act as you or receive anything new. What was already shared with it stays readable to it.') · Signed by. A refusal is a `NodeRefusal` by id, never raw text; an incomplete eviction is §2's `x_private:eviction_report` |
| revoke the device you are using (`force_self`) | same route, `force_self: true` | CIRISServer | **0.5.218, called — offered, deliberately, behind a second confirm.** Server-side, `force_self` is required when the occurrence is one of the keys of the node SERVING the request: the eviction then also withdraws THIS node's owner-binding and ends the owner's authority here, as a self-release does; without it the node refuses `self.release_self_requires_force` (409). The client never decides which device is "this one" — the node does, by refusing — so the flow mirrors release: first attempt without force → the refusal is explained (`identity_revoke_outcome`: 'That is this device…') with 'Revoke it anyway…' (`btn_identity_revoke_force`) → a SECOND ConfirmSheet (`identity_revoke_force_confirm` / `_cancel`) whose third fact says 'This device loses access. You are signed out here, and this node no longer knows you as its owner.' → only then `force_self: true`. The flag is absent from the body otherwise, so a 0.5.217 node reads what it always read. Why offered rather than hidden: revoking the device you hold is exactly the release this screen already offers for nodes, and hiding it would leave a lost-trust device you are holding unrevocable from itself. Pinned: `IdentityManagementDevicesTest.revokingThisDeviceSendsForceSelfOnlyAfterTheSecondConfirm`, `…cancellingTheSecondRevokeConfirmForcesNothing`, `Server218ChatEvictWireTest.forceSelfIsOnTheWireOnlyWhenAsked` |
| evict a device on a 0.5.217 node | `POST /v1/self/occurrence/revoke` | CIRISServer | `occurrence.rs:665` (handler `:436`) demands the person's request signature, so the app's bearer gets **401**: the lost/stolen-device eviction this card exists for needs ciris-server >= 0.5.218. There the route is on the self-device router and authorised by the **owner's session bearer**, the owner's pen signing server-side, as `release` is (CIRISServer#700); a request with no session answers 401 (`self.owner_session_required`), and a delegated session is refused (`self.delegate_may_not_author`). Revoke and `release` are ONE act (`evict_device`): withdraw the owner binding, write a SIGNED occurrence revocation that replicates, kick replication, read both halves back, and answer with each part done or failed plus `history`; any failed part is `self.evict_incomplete` (500, `x_private:eviction_report`, §2) |
| release a device, held for the roster's quorum | `POST /v1/self/nodes/{node_key_id}/release` and `POST /v1/self/occurrence/revoke` → with two or more roster keys, `{held: true, bindings_pending_quorum: [node]}` | CIRISServer (branch `feat/release-by-roster-quorum`) | **unreleased.** With two or more roster keys a release or eviction is HELD as a roster proposal (CSD-095) and the node stays yours until it lands (a majority assent, or the lone path after W_self). On landing your devices withdraw its owner-binding, and the released device erases itself (§2). The card shows "Held: your other devices must agree", never "released" |
| hand a node back | `POST /v1/self/nodes/{node_key_id}/release` | CIRISServer `src/self_devices.rs:212` (route `:469`), owner session | live — `releaseNode` via `SelfDevicesApi`; ConfirmSheet naming the node, the effect and the signer, and a second sheet when the node refuses `self.release_self_requires_force` because it is the one you are talking to. Refusals render by id (all ten `self.*` ids in en.json) |
| the node's own warnings | `GET /v1/system/health` on the NODE | CIRISServer `src/health.rs:589` | live — `SelfDevicesApi.nodeWarnings()`, the node's (not the brain's) health warnings shown above the roster |
| mint this device's fed-ID | `POST /v1/self/identity` | CIRISServer | live — `identity.rs:1945`, loopback-only |
| portable ID / repair | `POST /v1/self/occurrence/portable`, `POST /v1/self/associate` | CIRISServer | live — `portable_occurrence.rs:1152`, `:1155`, loopback-only |
| where the associated device's key lives | `POST /v1/self/associate {device: "tpm" \| "software"}` → `device_custody` | CIRISServer (0.5.218 `portable_occurrence.rs:888-915`, CIRISServer#639) | **wired.** `switch_identity_associate_hardware` asks for `tpm`; from 0.5.218 a host with no hardware-sealed storage refuses up front, 409 `self.associate.hardware_custody_unavailable`, nothing minted, rather than answering 200 with a software key under a hardware label. The refusal renders by id (`txt_identity_associate_refusal`) and offers `btn_identity_associate_software`, which re-sends with `device: "software"`: software is the person's stated choice, not a fallback made for them. The answer's `device_custody` is shown in the notice. The associate errors are a `NodeRefusal`, never string-matched |
| associate from a YubiKey | `POST /v1/self/associate {yubikey, key_id, mldsa_usb_dir, pkcs11}` | CIRISServer (CIRISServer#618) | live on the node, **not built** — `btn_identity_associate_yubikey` is a disabled "coming soon"; the client would need the key id, the ML-DSA USB folder and the PIV PIN/slot |
| `revoked` on a row | `GET /v1/self/occurrences?include_revoked=1` | CIRISServer | live; **wired** |
| `label` on a row | same route; owner-session only | CIRISServer | live; **wired** (`SelfOccurrence.label`) |
| name a device | `POST /v1/self/occurrence/label` | CIRISServer | live (`src/self_devices.rs:473`); **wired** |
| `hardware_attestation` rendering | already on the wire | CIRISClient | **decoded and not drawn** |
| sign out of this device | `btn_logout` in the **This device** block: "Signed in on this device as {identity}", plus "via Google/Apple" or "with a password on this node" only when the client recorded the method at sign-in (`models/SignInMethod.kt`) | CIRISClient | **live**: there is no account in CIRIS, only identities, so sign-out lives with the identity it ends, and a bare node reaches it here. Settings keeps a second `btn_logout`, which CIRISAgent#1181's gate drives |
| sign out from My things (every install mode) | `btn_my_things_sign_out` in the My things sheet → ConfirmSheet `sheet_sign_out` (`btn_sign_out_confirm` / `_cancel`) with three facts: what is signed out (this device's session with this node; the node revokes it and the device forgets it) · what stays on this device (language and display settings, the nodes added; the node keeps identity, contacts, chats and files) · how to sign back in (Login, the same way; device reset is on that screen) | CIRISClient | **live.** The avatar is on every screen of every install, so a run-without-AI phone — no agent Settings — signs out from it. It runs `auth/SignOut.kt`'s `SignOut`, the ONE sign-out: Settings' and this card's `btn_logout` and the desktop menu's `menu_logout` call `signOut.now()`, which stops the chat's polling, runs `SettingsViewModel.logout` (secure storage cleared by `clearSession`, then the node's logout route, CSD-022 §3), drops the in-memory token — which is what resets consent, contacts and chat state in `CIRISApp` — and lands on Login. On the old grid only this control confirms, and the `btn_logout`s stay one tap. In the destinations shell, every app's since CIRISClient#547, there is no My things, so both `btn_logout`s (Me › ID, Me › preferences) open this confirm first; the harness signs out over the node's route, not by these controls. Pinned: `SignOutOnEveryInstallTest` (node mode, headless, confirm → token cleared → Login; and no logout callback carries its own sign-out) |

## 4. Flow (how)

Sign in on an enrolled device; open My things › Devices & keys › My keys.

```yaml
expect:
  state: populated
  visible: [identity_self_key_id, identity_device_list]
  count: {of: "proposed:identity_row_*", min: 1}
  each: {of: "proposed:identity_row_device_class", one_of: [phone, laptop, agent]}
```

Enroll a second device: on the new device click `btn_identity_enroll_this_device`,
copy `identity_enroll_fedcode`, paste it into
`input_identity_device_code` on the primary, click `btn_identity_add_device`.

```yaml
expect:
  count: {of: "proposed:identity_row_*", eq: 2}
  visible: [identity_notice]
```

Evict it: click `btn_identity_revoke_<occurrenceKeyId>`, then
`btn_identity_revoke_confirm`.

```yaml
expect:
  count: {of: "proposed:identity_row_*", eq: 1}
  text: {"proposed:identity_revoke_dek_note": "already shared"}
```

The last line's tag is `proposed:`: the sentence is the history note
(`mobile.evict_history_note`, §2), which carries no tag. On a node that is
down:

```yaml
expect:
  state: error
  visible: [identity_error]
```

## 5. QA plan

**Platforms.** All five, and this is one of the few screens where the *pair* is
the test: the enroll flow needs two clients against one node. Desktop + Android
is the cheapest pair.

**Not tested here.** The QR scan (camera capture is a platform affordance with no
endpoint); the portable-ID repair path (`btn_identity_portable_create`,
`btn_identity_associate_dir`) needs a removable volume and a damaged key to
repair; hardware attestation, which no CI device produces.

## 6. Delta — card vs API vs CC

* **Releasing a device takes the roster's quorum, and the device erases
  itself** (CIRISServer `feat/release-by-roster-quorum`, unreleased). The data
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
  which key id is the laptop. In §2 the `label` and `revoked` fields are
  `proposed:` tags.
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
* **A CC conflict to escalate, not to paper over.** The roster route is
  unauthenticated and the client's own comment calls it "public §5.6.8.8 binding
  metadata". CC 3.1.3.1 says the opposite about scope: publishing a self's
  occurrence set broadly is "an attendance map of a person's devices … the CC 5.2
  structural-invisibility promise inverted". CC 3.3.6 nowhere grants the roster
  `cohort_scope: federation`. **Ask (CIRISServer):** state the roster's
  `cohort_scope` on the route and gate it accordingly; an unauthenticated global
  read of *which devices a named person owns* needs a written constitutional
  basis, and none is written.
* **A narrowing worth naming.** CC 3.3.6 closes `device_class` over six values
  (`phone | laptop | server | embedded | agent | service`); persist's
  `check_device_class` and the client both allow three. Not a defect — a
  substrate narrowing of a CC vocabulary — but the CSD records it so that
  "embedded" arriving one day is a known widening and not a parse failure.
* **Placement.** Correct, and the instrument's name is doing real work: this is
  *devices and keys*, the one place a person's identity is a list of things they
  hold.
