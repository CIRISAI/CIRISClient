# CSD-067 — Accord (Trust Root) — the kill switch, its roster, and the five kinds

**CSD**: CSD-067 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.5) · **Origin**: the Locked Spec, wave 1
**Flow**: unwritten · **Splits from**: CSD-003 (this surface and the
Constitutional card are two cards in one tab, with two different jobs) ·
**Leaf**: CSD-105 (this node's trust root, `Screen.TrustRoot`), its own card
because it is its own screen and the route checker keys a card by the routes
its screen calls ·
**Leaf (sketched)**: CSD-108 (Steward purge, the proposed `Screen.StewardPurge`,
entered by the proposed `btn_accord_open_steward_purge`). Who signs a steward
purge, and at what count, is OPEN (O3, below) (CIRISPersist#1046, CIRISConstitution#165)

```yaml csd:stage
stage: building
owner: CIRISClient
```

**Code gaps.** Where this card and the client code disagree today, each proven against the tree by `packaging/check_csd_code_gaps.py`. Closing one means deleting its entry in the same commit.

```yaml csd:code_gaps
- id: v62-menu-confirm-resume-missing
  card: '[+ New] on v62 offers confirm/resume'
  code: 'on a v62 node [+ New] does not offer confirm/resume; it is not built'
  issue: 'CIRISClient#191'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AccordScreen.kt
  open_until: 'NewAttestationAction\("confirm_resume"'
  blocked_on: 'O1 (0.6 route shapes)'
- id: v62-menu-later-bundle-missing
  card: '[+ New] on v62 offers a later bundle'
  code: 'on a v62 node [+ New] does not offer a later bundle; it is not built. The device serves it since server 0.7.7 (`accord:canonical:later-root`): POST /v1/ceremony/pipeline/seat-drafts on the new server, POST /v1/accord/canonical/propose, then POST /v1/accord/canonical/voice-draft and POST /v1/accord/canonical/cosign for each holder. GET /v1/accord/canonical/pending lists what waits for voices, and POST /v1/accord/canonical/withdraw and POST /v1/accord/canonical/supersede make the same proposal with a server left out, or left out and another added'
  issue: 'CIRISClient#721'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AccordScreen.kt
  open_until: 'NewAttestationAction\("later_bundle"'
- id: v62-menu-recovery-missing
  card: '[+ New] on v62 offers recovery'
  code: 'on a v62 node [+ New] does not offer recovery; it is not built'
  issue: 'CIRISClient#736'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AccordScreen.kt
  open_until: 'NewAttestationAction\("recovery"'
  blocked_on: 'O1 (0.6 route shapes)'
- id: v62-menu-rebind-missing
  card: '[+ New] on v62 offers a re-bind'
  code: 'on a v62 node [+ New] does not offer a re-bind; it is not built'
  issue: 'CIRISClient#736'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AccordScreen.kt
  open_until: 'NewAttestationAction\("rebind_seat"'
  blocked_on: 'O1 (0.6 route shapes)'
- id: holder-sheet-no-confirm-drill
  card: 'a drill is a confirmed row (a CC cell); the holder dialog''s one button opens a confirm sheet that states what is sent, and the write is sent from that sheet'
  code: 'the dialog''s button sends: HardwareScrubSheet.onSubmit calls initiateDrill and closes the dialog'
  issue: 'CIRISClient#728'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AccordScreen.kt
  open_until: 'sheet_accord_drill__confirm'
- id: holder-sheet-no-confirm-halt
  card: 'a halt is a confirmed row (a CC cell); the holder dialog''s one button opens a confirm sheet that states what is sent, and the write is sent from that sheet'
  code: 'the dialog''s button sends: HardwareScrubSheet.onSubmit calls initiateHalt and closes the dialog'
  issue: 'CIRISClient#728'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AccordScreen.kt
  open_until: 'sheet_accord_halt_sheet__confirm'
- id: earlier-mesh-acts-in-english
  card: 'every notice and every refusal of the page is a sentence in the person''s language, and none names a status'
  code: 'a drill on an edition 1 node has three sentences the view model composes in English: no drill id yet, a drill that is complete, and one that waits for more signers'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/AccordViewModel.kt
  open_while: '"Enter a drill id first\."|"Drill \$id (complete|opened)'
- id: holder-signs-only-on-the-node
  card: 'a holder whose security key is not on the node''s own computer signs a drill or a halt on their own device (section 3, `accord:drill:device`, `accord:halt:device`)'
  code: 'the app calls only POST /v1/accord/drill and POST /v1/accord/halt, which open the key on the node''s computer. Nothing calls POST /v1/accord/drill/draft, POST /v1/accord/drill/submit, POST /v1/accord/halt/draft or POST /v1/accord/halt/submit (served since 0.7.7), so a holder with only a phone can raise neither'
  issue: 'CIRISClient#721'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_until: '/v1/accord/(drill|halt)/(draft|submit)'
- id: waiting-rows-not-asked
  card: 'what waits on a holder (a halt in force, a row short of its voices, a grant to accept) is listed for them (CSD-149 section 2.5), asked of a device that names `accord:waiting`'
  code: 'nothing calls GET /v1/accord/waiting (served since 0.7.7), so a holder learns that something waits only by opening this page and reading it'
  issue: 'CIRISClient#721'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_until: '/v1/accord/waiting'
```

**Model.** What this card draws and offers, cited from CIRISConstitution's formal model (pinned in `packaging/model/`) and held to it by `packaging/check_csd_model.py`: a modelled state the card leaves out, or a signer, policy or confirm that differs, fails CI.

```yaml csd:model
- var: root.halt
  states: 'not_halted latched_lone confirmed'
  code: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/federation/KillSwitch.kt
  code.not_halted: 'data object NotHalted'
  code.latched_lone: 'data class Lone\('
  code.confirmed: 'data object Confirmed'
- act: 'accord:invoke:constitutional:{halt_id} attest'
  roles: 'holder'
  policy: 'mirror'
  confirm: 'true'
- act: 'accord:invoke:drill:{drill_id} attest'
  roles: 'holder'
  policy: 'selfAct'
  confirm: 'true'
- act: 'accord:lifecycle:{kind} attest'
  roles: 'holder'
  policy: 'mirror'
  confirm: 'true'
- act: 'transport:canonical_rebind attest'
  roles: 'holder'
  policy: 'cosigned'
  confirm: 'true'
```

## 0. v62 (re-genesis) status

**What the accord is on v62, and which of its routes a device has.** Audit: the CIRISServer
session's trust-root edit list (2026-11-21), read against CIRISClient
`4806bd5a`; sources are cited inline the same way.

**Total re-genesis.** This edition begins a new mesh. Nothing of the earlier
mesh carries: its roots, bundles (v1–v4), holders A1/B1/C1, canonical records
and family rows give no standing here. A node upgrading to it deletes its
earlier store and starts before its genesis, and an earlier-form bundle offered
to it is refused as `earlier_form_object`. (CEREMONY intro and §4; CC 2.6.1.12;
persist `src/store/edition_upgrade.rs:257` `delete_earlier_store`;
`edition2/genesis.rs:1745`.)

**Counts.** Every act after the genesis counts at **a strict majority of the
standing accord roster (2·yes > N; N is read from the holders of the bundle in
force)** (constants.tsv `root_conferral_threshold`
row 8, `accord_holder_count` row 6; CC 4.2.6). The founding genesis is
different: **every holder signs (a first bundle, version 1, no prev)**
(constants.tsv `charter_change_threshold` row 24; CC 5.3.4; CEREMONY step 4).
The two are never conflated, and N and m are shown as numbers the node reports,
never as a literal. A fire (`constitutional`, `notify`, `drill`) is ONE holder
and has no count.

**What this card has no act for.** No one signs another's record, so nobody is admitted
here and nothing is co-signed. A canonical server is seated, replaced or un-seated only by a
later bundle (Eric's ruling), which is not built (gap `v62-menu-later-bundle-missing`). A
genesis is made offline with the ceremony tool, and the app drives none (§4; whether it ever
will is O2). Blessing the CI build keys is deferred to v62.1 (held). Duties come from the
trust root, not from the accord (CC 4.2.1 line 108). On a row a person reads its details and
its history, and there is nothing else to do with it.

**What v62 adds.** The fifth kind `lifecycle:confirmed` and the fuse (§2.2);
halt coverage before publish, signed dial hints per seat, the recovery-key
rules, the anchor (thumbprints, then the object id), the voice `sub`, SCITT off
at genesis, and the first drill within 7 days (§4, *The v62 genesis
ceremony*).

**Routes.** §3 has every contract, read from CIRISServer `eb88049b` or, where a row says so,
at 0.7.8 or on the running 0.6 candidate. Open to anyone who reaches the device, by design:
`GET /v1/accord/halt-status` and `POST /v1/accord/rows`, `GET /v1/accord/holders` since 0.6.0
(`src/accord_invoke.rs:198` at 0.7.8), and from 0.7.7 on the invocations list and the events
list (`src/accord_waiting.rs:552-553`). Halt and drill are served on the loopback router with
the contract in §3; a halt latches on one holder's signature and there is no concurrence. The
accord's family has no route (up to 0.7.8). No path is invented.

**OPEN, with who decides:**

| # | Question | Decides |
|---|---|---|
| O1 | Every v62 server route shape (ceremony, import, bundle, halt, holders, seats, re-bind, later bundle, recovery) | CIRISServer (0.6 ceremony crate) |
| O2 | Whether the app ever hosts the v62 ceremony, and on which card (CIRISClient#736) | Eric / CIRISClient |
| O3 | Who signs a trust-root duty grant and a steward purge, and at what count | CIRISConstitution (+ persist reader) |
| O5 | Transparency-service charter members and the receipt shape (SCITT, rc22) | CIRISConstitution |
| O6 | What `GET /v1/trust-root` lists first | CIRISServer |
| O8 | Whether the registry generator now binds four-segment `accord:*` families | CIRISConstitution |
| O9 | Which screen mints a holder's recovery key | CIRISClient / CIRISServer |
| O10 | Whether accord holders founding `ciris-canonical` and signing its rows is their accord authority or a separate founder role on the same key | CIRISConstitution — **answered**: they act as founders, at the community's `quorum:M/N` (M a strict majority of the founders), never with accord authority (CC 4.2.1, 3.2, 4.4.3.18) |
| O11 | Which moderation rungs refuse a node signer on v62, and the moderator-signed route shape (CSD-065) | CIRISConstitution (families), CIRISServer (route) |
| O12 | Tokens for "lifecycle names no halt in force" and "confirmed after the fuse" | persist / CIRISConstitution |
| O13 | Whether the server publishes ceremony halt-coverage evidence for CSD-003's "armed" | CIRISServer / CIRISConstitution |
| O14 | The reading of "duties come from the trust root": the trust-root community's authority set for root-scope duties, each community's own authority set for its own (CC 3.4.7.3) | Eric — **ruled 2026-11-21: the narrow reading.** `ciris-canonical`'s authority set covers `infra:serve`, `infra:attest` and the root's own room; every other community's duties come from its own authority set (CC 3.4.7.3; CC 4.5.4 iv–v) |
| O15 | Whether a goals declaration is an act a constitutional halt stops (CSD-130) | CIRISConstitution |
| O16 | The emergency composite shutdown's names and compose route | persist, CIRISServer |
| O17 | Whether the server brings back the accord's family, which the screen asks for, and a way for a holder to send a notice (`accord:invoke:notify`), which this card has no act for: no server up to 0.7.8 has a route for either | Eric / CIRISServer |
| O20 | Whether the holder dialog's one button is itself the confirm of a halt or a drill (the card says it is not: a separate confirm sheet states what is sent; gaps `holder-sheet-no-confirm-*`). The halt's own confirm is settled: the cell is `confirm: always`, `undo: false` (CC 4.2.1.3) | Eric / CIRISConstitution |

## 1. Mission (why)

**A person can see whether the kill switch is latched, who the holders are, what
is pending and how far from quorum it is — and can tell an emergency halt from a
drill, a notice, and a resumption at a glance.** Serves **Core Identity** and
**Integrity**.

The last clause is not a nicety. CC 4.2.1.2 is a **normative consumer-UI
requirement**, written because wire isolation alone does not stop a `notify`
from carrying CONSTITUTIONAL social weight:

On v62 the requirement covers **five** kinds — `constitutional`, `notify`,
`drill`, `lifecycle:confirmed`, `lifecycle:active` — lowercase, byte-exact, with
a fail-closed default (CC 4.2.1.2, part_4:163-170). `lifecycle:confirmed` MUST
be shown as the confirmation of the named halt already in force, never as a
fresh halt and never as a notify; `lifecycle:active` is the "reactivated —
resumed from constitutional halt" state, never conflated with an active halt
(its opposite) nor with a `notify`.

The badge, the card tone and the binding sentence under the card are each
exhaustive over the five kinds (`InvocationKind` has `LIFECYCLE_CONFIRMED`),
and §2.2 records the one deviation that remains.

### 1.1 What a holder holds

A holder is one key in one person's custody. The app makes none: on v62 that is done
offline, with the ceremony tool (CEREMONY step 1). This card shows who holds a seat.

* **One composite key**: the Ed25519 half on a FIPS YubiKey, the ML-DSA-65 half
  `removable_offline` on separate media.
* **One record.** The key's self-signed `key:record` {`accord_holder`}, with no
  `valid_until`, carries its own evidence: `attestation_evidence` =
  `{hardware_class: "YubiKey_5_FIPS", pq_custody: "removable_offline", chain: [9c
  leaf, f9, PIV Attestation B 1, Attestation Intermediate B 1]}` (DER, leaf first),
  from a fresh attestation that the holder exported from their own token before the
  record was made. There is no custody envelope beside it (CEREMONY step 1;
  CEREMONY-READINESS §3).
* **The class is checked, not claimed**, when a bundle seats the holder: the chain to
  Yubico Attestation Root 1, touch-always, FIPS, and a leaf SPKI that is the
  composite's Ed25519 half (Verify `edition2/genesis.rs:2202` `custody_gate`).
* **One device per holder**, judged by the leaf serial (`holder_device_shared`, CC
  4.2.3). The same f9 attestation certificate over distinct device serials is valid.
* **No registration.** A holder is seated only by a genesis or a later bundle that
  names this record (CEREMONY steps 1, 3).
* **A recovery key of their own**, held offline and apart (§4).

## 2. Surface (what)

```yaml csd:surface
surface: accord
screen: Accord
```

`nav_map` derives `destination_more -> nav_more_rules -> nav_epistemic_accord`
— More › rules (CSD-149 §2.7; the deleted grid's Everyone › Safety, until
CIRISClient#547). The accord lives in exactly one
place, with the trust root and the `accord:*` attestations,
"because in an emergency a person should not have to know which of three tabs we
filed it under" (`docs/FSD-ui-language.md:287`). That is the right placement and
this CSD proposes no change to it.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "accord:halt_status"
    use: display-only
    type: "enum[halted,not_halted,unknown]"
    example: "halted"
    renders: "ACTIVE HALT — node execution halted by invocation inv-7c19; on v62 a lone halt also shows when it lapses unless a strict majority confirms it (§2.2)"
    tag: accord_halt_banner
  - ceg: "accord:family"
    use: display-only
    type: string
    example: "humanity-accord"
    renders: "v62: the accord is the holders of the genesis bundle in force (N, from the bundle); its acts after the genesis count at a strict majority of the standing roster. No family row and no consensus_protocol on v62 (persist edition2/trust_root_group.rs:5-12)"
    tag: "card_accordfamily_${family.familyKeyId}"
  - ceg: "accord:holders"
    use: display-only
    type: "list[string]"
    example: ["wa-holder-1c4f", "wa-holder-9b02"]
    renders: "one card per holder, with its hardware custody. v62: a holder is the thumbprint of its composite key; a recovery key is a commitment in the charter's recovery_commitments, never shown as a seat (CC 4.2.6 line 343)"
    tag: "card_holder_${holder.keyId}"
  - ceg: "accord:invocation"
    use: display-only
    type: "enum[constitutional,notify,drill,lifecycle:confirmed,lifecycle:active,unknown]"
    example: "constitutional"
    renders: "the kind badge on an invocation card, with the CC 4.2.1.2 per-kind treatment: five kinds, and a kind this app has not heard of drawn as unknown, never as a notify. The invocations list is served on edition one, and on edition 2 from 0.7.7 on, where a row that waits for no more voices is in the history and not here"
    tag: "card_invocation_${inv.invocationId}"
    assert:
      one_of: {card_invocation_kind: [CONSTITUTIONAL, NOTIFY, DRILL, LIFECYCLE_CONFIRMED, REACTIVATED, UNKNOWN]}
  - ceg: x_private:invocation_quorum
    use: display-only
    type: int
    example: 1
    renders: "1 of m signatures — pending (m = a strict majority of N, both from the node). Counted rows only: lifecycle confirmed/active, later bundles, re-binds. A fire is one holder and never shows pending (persist edition2/halt.rs:4-7, :31-45)"
    tag: "proposed:txt_invocation_quorum"
  - ceg: x_private:accord_history
    use: display-only
    type: string
    example: "2026-12-24 07:30"
    renders: "one card per row the node lists (halt, drill, notice, a voice for confirming or ending a halt), newest first: its kind, when it was signed, who signed it, and its count, which is one holder for the first three. A halt also says whether this device reads it as in force (CC 3.3.4)"
    tag: "row_accord_history_row.${ev.rowId}"
  - ceg: "hardware_custody:{platform}"
    bind: {platform: yubikey_5_fips}
    use: display-only
    type: string
    example: "yubikey_5_fips"
    renders: "v62: hardware_class YubiKey_5_FIPS; the ML-DSA-65 half removable_offline on separate media; the chain verified to Yubico Attestation Root 1. One device per holder, judged by the leaf serial (holder_device_shared, CC 4.2.3); the same f9 attestation certificate over distinct device serials is valid"
    tag: "proposed:txt_holder_custody"
  - ceg: x_private:notice
    use: display-only
    type: string
    example: "Drill sent."
    renders: "the notice banner"
    tag: accord_notice
  - ceg: x_private:read_error
    use: display-only
    type: string
    example: "Some of this page could not be read. Each part says so in its own place."
    renders: "the error banner, in the error tone: after a read that failed, or an act the node declined, in the sentence for its reason. Never a status and never an exception's text"
    tag: accord_error
```

**`accord:*` is RESERVED** — `accord_holder-only` at CC 3.4.1, owned by
`registry`/CIRISRegistry — so `display-only` on every accord row is *enforced*,
not chosen: an `emit` here fails the load. The writes this screen offers go out
as loopback POSTs and the node signs with the re-inserted YubiKey; the app holds
no keys, so it never emits an `accord:*` row and could not if it wanted to. On
v62 the writes are halt and drill (one holder each), and holder statements over
counted rows (lifecycle, later bundle, re-bind; not built). There is no admit and
no cosign of another's record. A holder signs ONE composite (ML-DSA-65
+ Ed25519; the YubiKey signs the 127-byte representative) (CC 2.4.1.1;
CEREMONY §2).

**The registry's `accord:*` family is exactly two segments** — `literal accord`
+ `wildcard *`. CC 4.2.1 names four-segment forms (`accord:invoke:drill:{drill_id}`,
`accord:lifecycle:active`), and `check_csd_v3.py` refuses them because
`_family_for` matches segment count. So the fields above bind the two-segment
forms the registry can express, and the four-segment CC vocabulary is
**unbindable in a CSD today**. That is a generator gap in CIRISConstitution, not
a fact about the accord, and it is recorded here rather than worked around.
v62 persist registers `accord:lifecycle:{kind}` (namespace, `registry.rs:1148`);
whether CSD binding now resolves against the rc20 registry is **OPEN (O8,
CIRISConstitution)**.

**`hardware_custody:{platform}` has two vocabularies and they disagree.** The
registry's description enumerates `tpm / ios_secure_enclave / android_keystore /
software_fallback`; CC 4.2.2's hardware-class table enumerates
`HSM_FIPS_140_3_L3 / Apple_Secure_Enclave / YubiKey_5_FIPS / TPM_2_0 /
placeholder_pending_provisioning / software_hsm_development`. Neither set
contains the other, the casings are incompatible under CC 3.1.7 R3 (lowercase
vocabulary, byte-exact, **refuse never fold**), and the accord's own custody
class — a FIPS YubiKey with an ML-DSA seed on removable media — appears in the
CC table and not in the registry's. The bind above uses the lowercased CC token
and the CSD says plainly that it is not the registry's. On v62 the holder's
record states `hardware_class` + `pq_custody: removable_offline` + `chain`
(DER, leaf first), and the class is verified at seating (CEREMONY §1; CC 4.2.3).

```yaml csd:states
populated: {tag: "card_accordfamily_${family.familyKeyId}", renders: "the family card, the holder roster under it, the trust-root row (CSD-105), held counted rows short of their count, and history (v62: CC 4.2.1 line 90)"}
empty:     {tag: txt_accord_family_empty, renders: "No accord family established on this device yet."}
loading:   {tag: "proposed:spinner_accord_section", renders: "each section header carries its own progress affordance; sections do not print their empty sentence while loading"}
error:     {tag: accord_error, renders: "\"Could not read the accord. This is not a report that there is no halt.\" (mobile.accord_read_failed) while the halt itself is unread, and \"Some of this page could not be read. Each part says so in its own place.\" (mobile.accord_read_partly_failed) otherwise. A read the node refused, or a roster it has not judged yet, raises no banner: its section says it"}
```

**All four are real now.** `accord_error` (`AccordScreen.kt`, the `Banner`) is a
genuine error banner in the error tone, distinct from every empty sentence on
the screen, and every empty sentence is tagged: `txt_accord_family_empty`
(the one that matters most: "this node has no accord" and "this node could not
tell us about its accord" are, on a kill switch, opposite facts), `txt_accord_holders_empty`,
`txt_accord_pending_empty` and `txt_accord_history_empty`.

`loading` is genuinely handled — `SectionHeader(title, loading)` suppresses each
section's empty sentence while the read is in flight — and each
section's `state_accord_*` tag says `loading`.

### 2.1 What the halt banner already gets right

`accord_halt_banner` (`HaltBanner`, `AccordScreen.kt`) is a real tag on a real
`errorContainer` surface with a 2dp error border, rendered above everything and
never cleared by the app. The screen-local scope is documented in the code as a
known limit rather than presented as global. This is the one CC 4.2.1.2
treatment that is fully implemented, tagged and assertable.

### 2.2 The CC 4.2.1.2 kinds (five on v62), and one deviation

**The fifth kind, built; the fuse.** `lifecycle:confirmed` is new on v62: the
confirmation of the named halt already in force, never a fresh halt (CC
4.2.1.2). `InvocationKind.LIFECYCLE_CONFIRMED` has its own badge
(`mobile.accord_kind_confirmed`), tone (the halt's colour on line and border,
never its filled banner container) and binding sentence
(`mobile.accord_binding_confirmed`), pinned by `AccordInvocationKindTest`. A
halt also has a fuse on v62: a lone halt
shows "lapses at T unless a strict majority confirms" (the bundle's
`halt_fuse_secs`, the node's own default when the charter names none, counted from receipt on this node); a
confirmed halt shows "stands until resumed"; a lapsed halt shows "lapsed" (CC
4.2.1.1, 4.2.1.3; persist `halt.rs:38-60`).

An `accord:lifecycle:active` row — the **resumption** from a constitutional
halt, the only sanctioned way back (CC 4.2.1.3) — is never drawn, in badge text
or colour, as a `notify`: CC 4.2.1.2 forbids precisely that pairing by name.

**Three places, each exhaustive over `InvocationKind`** (a fifth
kind is a compile error, never a silent notify): `invocationBadgeKey`
(`AccordScreen.kt`; `mobile.accord_kind_reactivated`, and
`mobile.accord_kind_unknown` for a kind this app has not heard of — CC 4.2.1.2's
*fail-closed default: an unknown kind is rendered as unknown, never as a
notify*), `attestationStyle` (`ui/components/Attestation.kt`; tertiary tone for
a resumption, plain surface with the strong outline for unknown), and
`invocationBindingKey`, the binding sentence under the
card (`mobile.accord_binding_reactivated`
/ `_unknown`, tag `txt_invocation_binding_<id>`). Pinned by
`AccordInvocationKindTest`: every kind has a distinct badge and a distinct
binding note, and a resumption is never notify's.

**A voice short of its count does not say what the count would do.** A confirmation and
a resumption are counted statements, and since 0.7.7 a node lists one from its first
voice on. Until its count is met it has done nothing, so its card says "Waiting for more
holders: 1 of 2 have signed. Until then it changes nothing." (`mobile.accord_voice_waiting`)
and not "the named halt is ENDED". Only such rows stand under "Pending co-signs" on
edition 2 (`AccordReadDraw.waitsForVoices`): a halt, a drill and a notice are one holder's
act and wait for nobody, and the history lists them. A halt that isn't in force on this
device keeps its badge there and loses the halt's colours.

**One deviation stays, and it is the wire's.** CC 4.2.1.2 says a consumer
switches on the four kinds *byte-exactly, with no case-fold*; the registered
spellings are lowercase (CIRISConstitution#112, the `.v2` label).
`InvocationKind.fromWire` lowercases before it matches, because the server
emits `CONSTITUTIONAL` upper and the other kinds lower (0.7.8
`src/accord_waiting.rs:126-134`), and a byte-exact switch would badge
every real halt as unknown. The fold comes off with CIRISServer#691 (the
server's own lowercase cut); `theThreeInvokeKindsKeepTheirBadgesInEitherCase`
is the test to invert then.

### 2.3 English on the safety surface

Every sentence of the page is a key: the back button (`mobile.common_back`), the page's error
banner after a load, and what a halt and a drill say when the node declines them: the bundle's
sentence for its reason, else the node's own words, else `mobile.accord_declined_no_reason`.
`ConstitutionalScreen.kt` is covered in CSD-003 §2.2.
**Open** (gap `earlier-mesh-acts-in-english`): a drill on an edition 1 node composes three
sentences in English in `AccordViewModel.kt`.
The halt notices: `mobile.accord_halt_raised_notice` (one holder's signature
took effect; a strict majority then confirms or resumes it) and `mobile.accord_halt_confirmed_notice`
(raised and confirmed by a strict majority; it stays until the holders resume). The node's 200 for a halt or a drill is read as its `latched` member
(`{family: "invocation", new, latched, held}`): true is in force (`mobile.accord_halt_raised_notice`), false is "recorded,
not in force" (`mobile.accord_halt_recorded_not_in_force`), and a 200 that is unreadable or
carries no `latched` is accepted with the halt's standing unknown
(`mobile.accord_halt_accepted_reading`): halt and drill stay off and the halt is re-read until that
read answers. A drill's 200 is "sent" whatever the body. The blocks draw a halt's 200 as three states
(`halt_in_force`, `halt_recorded`, `halt_reading`), told by the halt read that follows it, because the gate's write
answers carry no value: the code reads `latched` from the 200 itself, and the two agree once the halt read answers. The section
sentences are `mobile.accord_section_error` and `mobile.accord_section_not_on_node`; none names a count.
A 29-locale build that falls back to English on a kill-switch surface is telling
a non-English holder less than it thinks.

### 2.5 The screen as a function of its inputs (CSD/5)

This section adopts CSD/5 (`FSD/CSD5.md`) for the Accord screen, `AccordScreen.kt`, on
a 0.6 node and on a 0.5.x node. Which mesh the node is on is `edition`, read from
`GET /v1/federation/conformance` (`"edition": 2` is 0.6, no member is 0.5.x; never the
version string). The app probes it once when the node URL is set and hands it to the
screen (`nodeEdition`); the screen never asks it. CC's registry has no `edition` context
key, so the blocks hold it as a local that is `one` or, once the app has handed over an
edition 2 or an unread one, `other` (what the code does otherwise while it is unread stands
beside `edition` below). Per edition the holders' route, the form of a drill and the words for a
family that isn't there differ.

**How to read the blocks.** The blocks state what the screen does when it is right.
Where the code does something else, the entry in `csd:code_gaps` (top of this file)
says what it does instead, and the blocks keep the card's meaning. The 0.6 members are
read from `CIRISServer` at `eb88049b` (§3), and observed where §3 says so.

**What the blocks leave out.** (a) The first-load wait for the node (`StartupWaitBlock`,
`accord_waiting_node`, `accord_node_unreachable`, `btn_accord_node_retry`): its tags are
passed as positional arguments and the scan does not see them. (b) The family versions
section (`AccordFamilyHistorySection`, `GET /v1/accord/family/history`, retired on v62)
and the history dialog: other files. (c) Why the menu's two rows are off. The blocks know one
reason, an accepted halt whose standing the halt read hasn't told yet. After a halt or a drill
that got no answer the code holds both back too, until the halt read answers, and the row says
that instead (`mobile.accord_halt_no_answer`, `mobile.accord_drill_no_answer`).
(d) The holder dialog has a holder dropdown, a USB folder field and a PIN field. The
blocks model the holder chosen from the roster and the USB folder; the PIN field exists
and is not modelled, and no write lists it. The optional PKCS#11 module path is not
modelled because it is never required. (e) The dialog button is also disabled while a
write is in flight (`busy`: "A change is being sent."), which the blocks do not model. (f) The code closes a holder
dialog at the press, before the answer; the blocks close it when the answer comes. The
end state is the same. (g) The roster has one read here and two routes: `GET /v1/accord/holders` on edition 2,
`GET /v1/accord-holders` on edition one and while the edition is not read. The app asks
one of them, never both. The invocations list is a read of its own, answered apart from
the roster. (h) The invocation card of each kind (CC 4.2.1.2) is drawn where the node
lists it: on edition one, and on edition 2 from 0.7.7 on, there under "Pending co-signs"
while it waits for a voice and in the history always. (i) A row of the history takes the
count of a voice from the invocations read; while that one hasn't answered the count reads
"1 of ?".

**Where the code differs from the blocks.** It is a `csd:code_gaps` entry (top of this file): the
holder dialogs send at one button with no confirm sheet (`holder-sheet-no-confirm-*`).

```yaml csd:inputs
context: []
local:
  # Which mesh the node is on. The app reads GET /v1/federation/conformance once, when the node URL
  # is set (`"edition": 2` is 0.6, no member is 0.5.x; never the version string), and hands it to the
  # screen as `nodeEdition`; the screen never asks it. CC's registry has no `edition` context key, so
  # it is a local the probe act below sets. `other` is edition 2 and an unread edition. While the edition
  # is not read, the code offers neither halt nor drill (`AccordEditionGate`) and asks the 0.5.x roster
  # route; the blocks show edition 2 there.
  edition:       {type: enum, values: [one, other]}
  menu:          {type: bool, lives_while: "dialog = none"}
  # The one sheet open over the screen.
  dialog:        {type: enum, values: [none, drill, halt, details]}
  # On 0.6 the node mints the invocation id; the drill id is asked on edition one only.
  drill_id:      {type: text, lives_while: "dialog = drill and edition = one"}
  # The holder chosen from the roster the node listed (a dropdown; no key is typed), and the USB
  # folder the node reads the holder's second key from. Both on every holder dialog
  # (HardwareScrubSheet). A PIN field also exists there; what it holds is not modelled and no write
  # lists it.
  holder:        {type: enum, values: [none, picked], lives_while: "dialog in [drill, halt] and has_holders"}
  usb_folder:    {type: text, lives_while: "dialog in [drill, halt]"}
  # The holder's own label for their token and key files (`key_id` in the halt and drill body, for
  # example A1): a text field for the session; 0.6 does not promise it is kept per device, and the app
  # does not store it today.
  key_label:     {type: text, lives_while: "dialog in [drill, halt]"}
  # AccordViewModel._notice / _error: a write sets one or the other, and the next write clears it.
  write_outcome: {type: enum, values: [none, notice, halt_sent, error]}
reads:
  # GET /v1/accord/family. 0.5.217: 200 with the family, or a bare 404 for none. 0.6: not mounted
  # (nor up to 0.7.8), so a bare 404, read as `absent`.
  family:
    of: []
    via: {verb: GET, path: /v1/accord/family}
    carries:
      kind: {type: enum, values: [live, absent, refused]}
  # The holders in force. The app asks one of two routes (AccordViewModel.readRosterAndPending). `via:` is the one of
  # edition 2: GET /v1/accord/holders, open, served since 0.6.0 (src/accord_invoke.rs:198 at 0.7.8), 200
  # {holders: [{identity_ref, …}]}, and 503 `accord.holders_not_judged` while the node cannot read its root
  # lane (`not_judged`), never an empty list for that and the route's only refusal. On edition one, and while the edition is not read, it is
  # GET /v1/accord-holders (0.5.217 src/accord.rs:2601: {holders, threshold}), which a 0.6 node does not mount.
  # A bare 404 on either is `not_mounted`, an answer.
  roster:
    of: []
    via: {verb: GET, path: /v1/accord/holders}
    carries:
      kind:    {type: enum, values: [listed, not_mounted, not_judged]}
      holders: {type: bool}
    where:
      - "roster.kind = listed or not roster.holders"
  # GET /v1/accord/invocations, on every edition: asked after the roster and answered apart from it
  # (AccordViewModel.readRosterAndPending). 0.5.217: {invocations}, the ones the node holds (src/accord.rs:2658). 0.6.0 to
  # 0.7.6: not mounted, a bare 404 (`not_mounted`). Since 0.7.7 (src/accord_waiting.rs:553): open, every halt,
  # drill, notice and lifecycle row the node holds, those that have their count too. `refused`: 409
  # `accord.history_waiting` (it waits for a row, and names it) and 503 `accord.history_not_read`, never an empty
  # list for either. `pending` is a row in the list that still waits for a voice: any on edition one, and on edition 2
  # a confirmation or a resumption short of its count (the rest of the list is history, `AccordReadDraw.waitsForVoices`).
  invocations:
    of: []
    via: {verb: GET, path: /v1/accord/invocations}
    carries:
      kind:    {type: enum, values: [listed, not_mounted, refused], keyed_on: reason_id}
      pending: {type: bool, facet: data}
    where:
      - "invocations.kind = listed or not invocations.pending"
  # GET /v1/accord/halt-status, served on both editions (0.6: src/accord_halt_status.rs, CSD-003 §3.1).
  # `in_force` is halted true; `unreadable` is halted null (the node cannot read its own latch);
  # `clear` is halted false, lapsed or not.
  halt:
    of: []
    via: {verb: GET, path: /v1/accord/halt-status}
    carries:
      standing: {type: enum, values: [clear, in_force, unreadable]}
  # The history: GET /v1/accord/events, open, 200 {events: [{row_id, invocation_kind, signer, signer_holder, asserted_at,
  # withdrawn, …}]}, every halt, drill, notice and lifecycle row the node holds, oldest first; 409
  # `accord.history_waiting` and 503 `accord.history_not_read` (`refused`), never an empty list for either; 0.6.0 to
  # 0.7.6 do not mount it, a bare 404 (`not_mounted`). A 200 without `events` is a failed read, not a history of
  # nothing. `any` is a row in it, `standing` a row that says more than its kind: a halt (`in_force_here`), or a voice
  # short of its count.
  lists:
    of: []
    via: {verb: GET, path: /v1/accord/events}
    carries:
      kind:     {type: enum, values: [listed, not_mounted, refused], keyed_on: reason_id}
      any:      {type: bool}
      standing: {type: bool, facet: data}
    where:
      - "lists.kind = listed or not lists.any"
      - "lists.any or not lists.standing"
writes:
  # POST /v1/accord/drill. Loopback, no session; the node opens the holder's hardware key, signs and
  # puts the row (0.6: server owner's word, next wheel, §3). CC cell
  # accord:invoke:drill:{drill_id} attest: confirm if_widens, widens by_scope; the row is at the
  # federation and the surface names no circle, so it is read as widening: confirm.
  drill:
    via: {verb: POST, path: /v1/accord/drill}
    sends: [drill_id, holder, key_label, usb_folder]
    row: {family: "accord:invoke:drill:{drill_id}", verb: attest, scope: federation}
    confirm: true
  # The same drill on 0.6, where the node mints the invocation id: no drill id is asked or sent.
  drill_node:
    via: {verb: POST, path: /v1/accord/drill}
    sends: [holder, key_label, usb_folder]
    row: {family: "accord:invoke:drill:{drill_id}", verb: attest, scope: federation}
    confirm: true
  # POST /v1/accord/halt. Loopback; one holder's signature LATCHES the halt (0.6: server owner's word,
  # next wheel, §3), and a strict majority of the standing roster then confirms or resumes it; there is no
  # raise-then-concur. CC cell accord:invoke:constitutional:{halt_id} attest: confirm always, undo
  # false (CC 4.2.1.3), policy mirror. A halt is not withdrawn; it ends by a counted resumption or lapses.
  halt:
    via: {verb: POST, path: /v1/accord/halt}
    sends: [holder, key_label, usb_folder]
    row: {family: "accord:invoke:constitutional:{halt_id}", verb: attest, scope: federation}
    confirm: true
defs:
  lists_any: "lists = ok and lists.kind = listed and lists.any"
  lists_none: "lists = ok and lists.kind = listed and not lists.any"
  # An accord card of some kind is drawn: the op menu on it offers View details.
  a_card: "(family = ok and family.kind = live) or (roster = ok and roster.kind = listed and roster.holders) or (invocations = ok and invocations.kind = listed and invocations.pending) or lists_any"
  roster_listed: "roster = ok and roster.kind = listed"
  has_holders: "roster = ok and roster.kind = listed and roster.holders"
  invocations_listed: "invocations = ok and invocations.kind = listed"
  has_pending: "invocations_listed and invocations.pending"
  drill_ready: "dialog = drill and edition = one and has_holders and holder = picked and key_label != blank and usb_folder != blank and drill_id != blank"
  drill_node_ready: "dialog = drill and edition = other and has_holders and holder = picked and key_label != blank and usb_folder != blank"
  halt_ready: "dialog = halt and has_holders and holder = picked and key_label != blank and usb_folder != blank"
  # False only after a halt was accepted and the halt read has not answered yet. What else holds both back: (c) above.
  halt_standing_known: "not (write_outcome = halt_sent and halt != ok)"
  edition_one: "edition = one"
  # What a read's failure is, never its refusal: a no with its reason is drawn in the section it is about.
  any_failed: "family = failed or roster = failed or invocations = failed or halt = failed or lists = failed"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AccordScreen.kt
instances:
  # Messages. `note_accord_edition` is drawn on every node that is not edition 1.
  - {id: edition_note, primitive: FieldRow, present: "not edition_one", was: note_accord_edition}
  - {id: notice, primitive: FieldRow, present: "write_outcome = notice", was: accord_notice}
  # A halt's 200 is three outcomes, told by whether the halt is in force (the node's `latched`, which the
  # re-read of the halt shows): in force (`mobile.accord_halt_raised_notice`), recorded but not in force
  # (`mobile.accord_halt_recorded_not_in_force`), and accepted with the standing not known yet
  # (`mobile.accord_halt_accepted_reading`; halt and drill stay off until the halt read answers).
  - {id: halt_in_force, primitive: FieldRow, present: "write_outcome = halt_sent and halt = ok and halt.standing = in_force", was: accord_notice}
  - {id: halt_recorded, primitive: FieldRow, present: "write_outcome = halt_sent and halt = ok and halt.standing = clear", was: accord_notice}
  - {id: halt_reading, primitive: FieldRow, present: "write_outcome = halt_sent and (halt = pending or halt = failed or (halt = ok and halt.standing = unreadable))", was: accord_notice}
  # The one error banner, after a read that failed and after an act that was declined or got no answer. A read the node
  # refused, or a roster it has not judged, raises none.
  - {id: error, primitive: FieldRow, present: "write_outcome = error or any_failed", was: accord_error}
  # The halt banner: one state for each outcome of the halt read. A read that failed or that the node
  # could not answer is drawn as unknown, never as no halt, and a standing halt is drawn from the
  # halt member of the answer.
  - id: halt
    primitive: StateBlock
    of: halt
    was: {populated: accord_halt_banner, loading: txt_accord_halt_loading, error: txt_accord_halt_unknown, unknown: txt_accord_halt_unknown, empty: txt_accord_halt_clear}
    states:
      idle:      "halt = idle"
      loading:   "halt = pending"
      error:     "halt = failed"
      unknown:   "halt = ok and halt.standing = unreadable"
      empty:     "halt = ok and halt.standing = clear"
      populated: "halt = ok and halt.standing = in_force"
  # Under the banner: lone (with the time it lapses, when the node gave one) or confirmed.
  - {id: halt_standing, primitive: FieldRow, of: halt, present: "halt = ok and halt.standing = in_force", was: txt_accord_halt_standing}
  # The accord family: "no accord family established" is drawn only when a 0.5.x node answered that
  # there is none; a node that does not serve it (0.6) is not_on_this_node.
  - id: family
    primitive: StateBlock
    of: family
    was: {empty: txt_accord_family_empty, error: txt_accord_family_error, refused: txt_accord_family_error, not_on_this_node: txt_accord_family_not_on_node}
    states:
      idle:             "family = idle"
      loading:          "family = pending"
      error:            "family = failed"
      refused:          "family = ok and family.kind = refused"
      empty:            "family = ok and family.kind = absent and edition_one"
      not_on_this_node: "family = ok and family.kind = absent and not edition_one"
      populated:        "family = ok and family.kind = live"
  - id: holders
    primitive: StateBlock
    of: roster
    was: {empty: txt_accord_holders_empty, error: txt_accord_holders_error, not_on_this_node: txt_accord_holders_not_on_node, unknown: txt_accord_holders_not_judged}
    states:
      idle:             "roster = idle"
      loading:          "roster = pending"
      error:            "roster = failed"
      not_on_this_node: "roster = ok and roster.kind = not_mounted"
      unknown:          "roster = ok and roster.kind = not_judged"
      empty:            "roster_listed and not roster.holders"
      populated:        has_holders
  - {id: holder, primitive: ItemRow, of: roster, per: holder, present: has_holders, was: "row_accord_holder.${h.keyId}"}
  # A refused list and a failed one have the same sentence (`mobile.accord_section_error`) and the same tag; the state
  # word on the section tells them apart.
  - id: pending
    primitive: StateBlock
    of: invocations
    was: {empty: txt_accord_pending_empty, error: txt_accord_pending_error, refused: txt_accord_pending_error, not_on_this_node: txt_accord_pending_not_on_node, populated: "txt_invocation_binding_${inv.invocationId}"}
    states:
      idle:             "invocations = idle"
      loading:          "invocations = pending"
      error:            "invocations = failed"
      refused:          "invocations = ok and invocations.kind = refused"
      not_on_this_node: "invocations = ok and invocations.kind = not_mounted"
      empty:            "invocations_listed and not invocations.pending"
      populated:        has_pending
  - {id: invocation, primitive: ItemRow, of: invocations, per: invocation, present: has_pending, was: "row_accord_invocation.${inv.invocationId}"}
  # The binding sentence under an invocation (CC 4.2.1.2): one per kind, exhaustive in the code. Under a voice short of
  # its count it is how many have signed (`mobile.accord_voice_waiting`), not what the counted statement does.
  - {id: binding, primitive: FieldRow, of: invocations, per: invocation, present: has_pending, was: "txt_invocation_binding_${inv.invocationId}"}
  # The history: each row the node lists (`accord:history`, 0.7.7, src/accord_waiting.rs:552), newest first. A node
  # without the route says that it isn't available on this device yet (`AccordReadDraw.historyNoteKey`), never that it
  # holds none; "none" is `mobile.accord_history_none_here`.
  - id: history
    primitive: StateBlock
    of: lists
    was: {empty: txt_accord_history_empty, error: txt_accord_history_error, refused: txt_accord_history_error, not_on_this_node: txt_accord_history_not_here}
    states:
      idle:             "lists = idle"
      loading:          "lists = pending"
      error:            "lists = failed"
      refused:          "lists = ok and lists.kind = refused"
      not_on_this_node: "lists = ok and lists.kind = not_mounted"
      empty:            lists_none
      populated:        lists_any
  - {id: history_row, primitive: ItemRow, of: lists, per: event, present: lists_any, was: "row_accord_history_row.${ev.rowId}"}
  # A halt: in force or not, as this device reads it (CC 3.3.4). A voice short of its count: how many have signed.
  - {id: history_standing, primitive: FieldRow, of: lists, per: event, present: "lists_any and lists.standing", was: "txt_accord_history_standing.${ev.rowId}"}
  # The View details dialog on any card.
  - {id: details, primitive: CardShell, per: card, present: "dialog = details", was: "accord_details_${att.id}"}
  # The drill's id carries a value to the node; its tag is the code's own.
  - {id: drill_id, primitive: Field, var: drill_id, present: "dialog = drill and edition_one", was: input_accord_drill_id}
  # The holder's inputs, on every holder sheet (`HolderSignInputs`, AttestationSheets.kt, tags
  # `dd_scrub_holder_*`, `input_scrub_usb_*`): the holder is chosen from the roster the node listed;
  # when it listed none, or could not be read, the sheet says so in words and offers nothing to pick.
  - id: holder_pick
    primitive: Choice
    var: holder
    present: "dialog in [drill, halt] and has_holders"
    was: [dd_scrub_holder_drill, dd_scrub_holder_halt, "mi_scrub_holder_drill_$h", "mi_scrub_holder_halt_$h"]
  - {id: holder_roster_note, primitive: FieldRow, present: "dialog in [drill, halt] and not has_holders"}
  - id: key_label
    primitive: Field
    var: key_label
    present: "dialog in [drill, halt]"
    was: [input_scrub_key_label_drill, input_scrub_key_label_halt]
    was_why: "one field, and the code names it after the dialog it is drawn in"
  - id: usb_folder
    primitive: Field
    var: usb_folder
    present: "dialog in [drill, halt]"
    was: [input_scrub_usb_drill, input_scrub_usb_halt]
    was_why: "one field, and the code names it after the dialog it is drawn in"
  # The holder dialogs. Each is the code's HardwareScrubSheet: one dialog that names the act, carries
  # the holder's inputs and has one button, disabled until they are filled, with the reason over it. CC's
  # cell for both writes is confirmed, so that button opens
  # a confirm sheet that states what is sent, and the sheets below are that confirm (gaps
  # holder-sheet-no-confirm-*). A write that gets no answer (or a 5xx with no reason id) is an unknown outcome, neither drawn as done nor as refused, and halt and drill stay off until the halt re-read answers: the
  # screen re-reads the halt. The code closes the dialog at the press, before the answer; the blocks
  # close it when the answer comes, and the end state is the same.
  - id: drill
    primitive: ConfirmSheet
    while: "dialog = drill and edition = one"
    confirm:
      - issue: drill
        on_ok:      [{set: {dialog: none, write_outcome: notice}}, {ask: family}, {ask: roster}, {ask: invocations}, {ask: lists}, {ask: halt}]
        on_refused: [{set: {dialog: none, write_outcome: error}}]
        on_fail:    [{set: {dialog: none, write_outcome: error}}, {ask: halt}]
    cancel: [{set: {dialog: none}}]
  - id: drill_node
    primitive: ConfirmSheet
    while: "dialog = drill and edition = other"
    confirm:
      - issue: drill_node
        on_ok:      [{set: {dialog: none, write_outcome: notice}}, {ask: family}, {ask: roster}, {ask: invocations}, {ask: lists}, {ask: halt}]
        on_refused: [{set: {dialog: none, write_outcome: error}}]
        on_fail:    [{set: {dialog: none, write_outcome: error}}, {ask: halt}]
    cancel: [{set: {dialog: none}}]
  - id: halt_sheet
    primitive: ConfirmSheet
    while: "dialog = halt"
    confirm:
      - issue: halt
        on_ok:      [{set: {dialog: none, write_outcome: halt_sent}}, {ask: family}, {ask: roster}, {ask: invocations}, {ask: lists}, {ask: halt}]
        on_refused: [{set: {dialog: none, write_outcome: error}}]
        on_fail:    [{set: {dialog: none, write_outcome: error}}, {ask: halt}]
    cancel: [{set: {dialog: none}}]
```

```yaml csd:acts
acts:
  # Entry and every write's refresh: every read the screen makes, asked again. No control draws it; the
  # view model asks at open and after each write (`AccordViewModel.firstLoad`, `refresh`).
  - {id: refresh, effect: [{ask: family}, {ask: roster}, {ask: invocations}, {ask: halt}, {ask: lists}]}
  # The app hands the screen the edition it probed when the node URL was set, before any read. A node
  # it reads as edition one is the starting state; this is the other.
  - id: edition_probed_other
    present: "edition = one and family = idle and roster = idle and invocations = idle and halt = idle and lists = idle and dialog = none"
    effect: [{set: {edition: other}}]
  - {id: back, effect: [{leave: true}]}
  # [+ New] and its two rows. A row that is off says why under its name (`mi_new_drill__reason`,
  # `mi_new_halt__reason`; Attestation.kt).
  - {id: new, effect: [{toggle: menu}]}
  - {id: open_drill, prefix: mi, present: menu, enabled: halt_standing_known, slots: [reason], reason: mobile.accord_halt_accepted_reading, effect: [{set: {dialog: drill, menu: false}}]}
  - {id: open_halt,  prefix: mi, present: menu, enabled: halt_standing_known, slots: [reason], reason: mobile.accord_halt_accepted_reading, effect: [{set: {dialog: halt, menu: false}}]}
  # Inside the holder dialogs: the one button, disabled until a holder is chosen, the USB folder and the PIN are filled
  # and what the act itself needs is there. One reason at a time stands over it: a write in flight
  # (`mobile.change_being_sent`), a roster with nobody to choose (the picker's own sentence: still asking, not read, not
  # listed here, not judged, none), then `mobile.accord_sign_as_holder_needed`, a blank token label
  # (`mobile.accord_key_label_needed`), and last a blank drill id (`mobile.accord_form_incomplete`).
  - {id: drill_submit,    present: "dialog = drill and edition = one",    enabled: drill_ready,    slots: [reason], reason: mobile.accord_sign_as_holder_needed, effect: [{open: drill}], was: {root: btn_scrub_submit_drill, reason: btn_scrub_submit_drill__reason}}
  - {id: drill_node_submit, present: "dialog = drill and edition = other", enabled: drill_node_ready, slots: [reason], reason: mobile.accord_sign_as_holder_needed, effect: [{open: drill_node}], was: {root: btn_scrub_submit_drill, reason: btn_scrub_submit_drill__reason}}
  - {id: halt_submit,     present: "dialog = halt",     enabled: halt_ready,     slots: [reason], reason: mobile.accord_sign_as_holder_needed, effect: [{open: halt_sheet}], was: {root: btn_scrub_submit_halt, reason: btn_scrub_submit_halt__reason}}
  - id: sheet_close
    present: "dialog in [drill, halt]"
    effect: [{set: {dialog: none}}]
    was: [btn_scrub_cancel_drill, btn_scrub_cancel_halt]
    was_why: "one way out, and the code names it after the dialog it is drawn in"
  # On every card.
  - {id: details_open, per: card, present: a_card, effect: [{set: {dialog: details}}]}
  - {id: details_close, present: "dialog = details", effect: [{set: {dialog: none}}], was: "btn_details_close_${att.id}"}
```

### 2.6 What each write puts down, and the tags the blocks name

Each write, as the blocks declare it. The row is the family and verb CC's
`manifests/transitions.json` (pinned) gives; the last column is what the server's source
says the route writes. Where the three disagree the card does not choose.

| write | route | CC cell (family, verb, scope, confirm) | what the server source says it writes |
|---|---|---|---|
| halt | `POST /v1/accord/halt` (0.6: served, loopback) | `accord:invoke:constitutional:{halt_id}` attest, federation, **confirm true** (`always`; policy `mirror` of `accord_halt`; `undo` false, CC 4.2.1.3: a halt is not withdrawn, it ends by a counted resumption or lapses; settled) | the node builds the constitutional invocation and signs this holder's signature, which latches the halt; 0.6: 200 `{family: "invocation", new, latched, held, kind: "halt", ...}` (server owner's word, next wheel) |
| drill | `POST /v1/accord/drill` (0.6: served, loopback) | `accord:invoke:drill:{drill_id}` attest, federation, **confirm true** (`if_widens`, `by_scope`; the screen names no circle, so the gate reads it by scope) | a drill invocation, never latches; 0.6: 200 `{family: "invocation", kind: "drill", invocation_id, statement_hex, ...}` (server owner's word, next wheel) |

**Tags.** The blocks derive `prefix_accord_instance` tags. Where the code has an older
one the instance says `was:`. These have none to name, because the code builds them
outside `AccordScreen.kt` (`NewAttestationMenu` and `AttestationCard` in `Attestation.kt`), so a
flow that drives them today keeps the code's name until the rename lands with the flows
(CIRISAgent, CEWPOS):

| derived | the code's tag today |
|---|---|
| `mi_accord_open_drill`, `mi_accord_open_halt`, each with its `__reason` | `mi_new_drill`, `mi_new_halt`, with theirs |
| `sheet_accord_drill`, `sheet_accord_halt_sheet`, with `__confirm` and `__cancel` | none: the code has no confirm sheet (gaps `holder-sheet-no-confirm-*`) |
| `btn_accord_details_open.<card>` | `card_<kind>_<id>`, the card itself, pressed; or `mi_op_view_<id>` in its menu |

The PIN field of a holder dialog (`input_scrub_pin_*`) is not modelled.

## 3. Contracts (who)

**Read on 0.6.** Every 0.6 statement below is read from CIRISServer at `eb88049b`
(`src/`, and `FSD/SERVER_0_6_REV17_ROUTES_STUBS.md`) and from the server owner's
survey of 2026-12-04, and the server owner's run on the 0.6 candidate where a row says
*observed*. `src/accord.rs` mounts two
routes (`src/accord_halt_status.rs`: halt-status and rows); since 0.6.0 also the holders,
the halt and the drill (`src/accord_invoke.rs:198-206` at 0.7.8), and since 0.7.7 what waits
on someone, the events and the invocations (`src/accord_waiting.rs:551-553`). Each row
below says, in this order: what v62 makes of the route (CC), whether 0.6 serves it today
and its contract, and what the 0.5.x build did. The client picks between the two shapes by `edition` on
`GET /v1/federation/conformance` (2 is 0.6; no member is 0.5.x), never by the
version string. What the 0.5.x build did is verified against ciris-server 0.5.217, route
literals in `src/accord.rs`.

**Observed on the 0.6 candidate** (server owner, 2026-12-04): `GET /v1/accord/halt-status`
answers 200 with no session (`halted: false`, `halt: null`, `record: null`);
`POST /v1/accord/rows` with `{}` answers 400
`{detail, error: "accord.bad_request", reason_id: "accord.bad_request"}`.

| value | endpoint | owner | state |
|---|---|---|---|
| halt status | `GET /v1/accord/halt-status` | CIRISServer 0.5.217 `src/accord.rs:2617`; 0.6 `src/accord_halt_status.rs:53` | **0.6: served, same path, no edition pick.** Open by design (the handler checks no session; observed). Always 200. The members this screen reads (CSD-003 §3.1 has the rest): `halted` (`true`, `false` or `null`; null = the node cannot read its own latch, never false), `lapsed` (can be true while `halted` is null), and `halt`, which carries `invocation_id`, `received_at` and `confirmed` (a bool on both sources); a disk latch adds `valid_signers`, `confirmation` (an object or null) and, for a lone halt, `lapses_at` (a lapsed latch carries `lapsed_at` instead); a held row carries `family_key_id`. `record` is the disk latch's record whenever a latch file is readable, whatever the held row says, and null otherwise; this screen draws nothing from it. The halt is drawn from `halt`, one state for each outcome of the read. **live, called** — `getAccordHaltStatus` from `AccordViewModel.loadOnce` |
| the family | `GET /v1/accord/family` | `src/accord.rs:2628` | **v62: retired** — no family row; the holders of the bundle in force replace it. **0.6: pending (CIRISServer)**: not mounted today (a bare 404; `src/accord.rs` mounts halt-status and rows only). The server owner's survey does not say whether it returns for 0.6.0; decides: Eric / CIRISServer (O17). A node that does not serve it is drawn as not on this node; "no accord family established" is drawn only when a 0.5.x node answered that there is none. **live** |
| the holder roster | `GET /v1/accord-holders` (0.5.x); `GET /v1/accord/holders` (0.6) | `src/accord.rs:2601` | **v62:** re-pointed at the bundle's holders. **0.6 (served since 0.6.0, `src/accord_invoke.rs:198` at 0.7.8):** `GET /v1/accord/holders`, open like halt-status, 200 `{holders: [{identity_ref, hardware_class, pq_custody, record}]}`, the holders in force as this node reads the bundle; 503 `accord.holders_not_judged` when the root lane cannot be read, never an empty list for that (drawn "not judged yet", `txt_accord_holders_not_judged`; no threshold on this route). No A1/B1/C1 labels: a holder is its key reference. The halt and drill dialog lists holders by `identity_ref` (short form, the `urn:…ckt:sha-256:` prefix stripped before truncating) and sends the chosen one as `identity_ref`; `key_id` in that body is a text field for the holder's own label, which the app does not read from the node and does not store today (0.6 does not promise it per device); the client sends `usb` only, never `mldsa_seed`; the node mints the invocation id, so there is no drill-id field on 0.6. A bare 404 is `not_mounted`, an answer: a 0.6 node gives it on `GET /v1/accord-holders`, which the app asks while the edition is not read (`AccordViewModel.readRosterAndPending`). **live** |
| pending invocations | `GET /v1/accord/invocations` | `src/accord.rs:2658`; 0.7.8 `src/accord_waiting.rs:553` | **v62:** re-implemented over persist's `accord_history`. **0.6: served since 0.7.7**, open like halt-status: 200 `{invocations: [{invocation_kind, invocation_id, quorum_met, valid_signers, quorum_threshold, roster_member_ids, …}], halt_standing}`, every halt, drill, notice and lifecycle row the node holds, those that have their count too (a halt, drill or notice has a threshold of 1; a lifecycle row short of its count also carries `who_may_voice`). 409 `accord.history_waiting` with `waits_on` (the row it waits for; ask again) and 503 `accord.history_not_read` are refusals, never an empty list. 0.6.0 to 0.7.6: not mounted; the bare 404 is `not_mounted`. Asked apart from the roster (`AccordViewModel.readRosterAndPending`). On edition 2 "Pending co-signs" draws only a row that waits for another holder (`AccordReadDraw.waitsForVoices`: a lifecycle row, or one of a kind the app doesn't know, whose `quorum_met` is false); the rest is history. An error that names no reason is a failed read, never a refusal. **live** |
| history (halts, drills, notices, voices) | `GET /v1/accord/events` | `src/accord.rs:2618` | **v62:** re-implemented over persist's statement door. **0.6: served since 0.7.7** (`src/accord_waiting.rs:552`), open: 200 `{since_ms, events, drills, announcements, halt_standing}`, with the two refusals of the row above; 0.6.0 to 0.7.6: not mounted (a bare 404). The app (`AccordViewModel.readEvents`) draws `events`, newest first: each row's kind, who signed it (`signer`, `signer_holder`), when (`asserted_at`), for a halt whether this device reads it as in force (`in_force_here`), and that a row was withdrawn (`withdrawn`; `null` is "can't tell" and stays untold). A refusal, a failure and a bare 404 are said as what they are, and a 200 without `events` is a failed read. `drills` and `announcements` are the same rows once more; the app reads neither. **live** |
| raise a halt | `POST /v1/accord/halt` | `src/accord.rs:2616` | **v62:** re-implemented; one holder, no count. **0.6: served on the loopback router, no session; from the network 403 `{error, reason_id: "auth.loopback_only"}` (server owner's word, next wheel).** Body `{key_id, usb \| mldsa_seed, identity_ref?, pkcs11?}`: `key_id` is the holder's own label on the token (a text field, kept for the session; 0.6 does not promise it per device), and the chosen holder goes as `identity_ref`; exactly one of `usb` (a directory) or `mldsa_seed` (a file path); `identity_ref`, if sent, must be the key the token turns out to be; the optional `pkcs11` object exists. The node opens the hardware key (a touch is needed), signs and puts the row. 200 `{family: "invocation", new, latched, held, kind: "halt", holder, invocation_id, statement_hex}`; `statement_hex` is the signed row, which can be handed to another node's `POST /v1/accord/rows`. Refusals `{error, reason_id, detail}`: 400 `accord.invoke.bad_request`; 409 `accord.invoke.wrong_key` (the token is not the key named in `identity_ref`); 502 `accord.invoke.sign_failed` (cause in `detail`); 409 `accord.waiting` (a halt signed by a key that is not a registered holder lands here, because persist reports it as an ordering gap: the words must say the key may not be a holder's, and must not read as "wrong key" or as "try again later" alone); 422 `accord.row_refused`. **A halt latches on that one holder's signature; there is no raise-then-concur on 0.6** (also true of 0.5.254: one signature takes effect, and a strict majority then confirms or resumes it). Offered on 0.6 (O21 says how the holder is chosen). **live** — `invokeAccordV62` from `AccordViewModel.initiateHalt` |
| drill | `POST /v1/accord/drill` | `src/accord.rs:2609` | **v62:** re-implemented; one holder, no count. **0.6: served**, the same contract as halt (loopback, body, refusals), with `kind: "drill"` in the 200; a drill never latches (server owner's word, next wheel). **live** — `invokeAccordV62` from `AccordViewModel.initiateDrill` |
| the servers the bundle in force seats | `GET /v1/accord/canonical/servers` | CIRISServer `src/accord_provision.rs:557` at 0.7.8 | **served**, loopback-only: 200 `{servers: [{key_id, identity_type, pubkey_ed25519_base64, pubkey_ml_dsa_65_base64, valid_until, transport_hints}]}`, the shipped bundle's seats on a fresh node; 503 when they can't be read. Not called from this screen, which draws no seats; its reader in the app is the Data page (CSD-039) |
| a later trust root, proposed | `POST /v1/accord/canonical/propose` · `POST /v1/accord/canonical/withdraw` · `POST /v1/accord/canonical/supersede` | CIRISServer `src/accord_canonical.rs:623-625` at 0.7.8 | **served since 0.7.7** (`accord:canonical:later-root`) to the node's owner over a session, or on its own machine: the successor over the head in force, with a server added (`propose`, built from the new server's own two rows), left out (`withdraw`), or left out and another added (`supersede`), kept as a proposal. Only a later bundle seats, un-seats or replaces a canonical (CC 4.2.1 line 90). Not called (gap `v62-menu-later-bundle-missing`) |
| what waits for a holder's voice | `GET /v1/accord/canonical/pending` | CIRISServer `src/accord_canonical.rs:630` at 0.7.8 | **served since 0.7.7**, open to anyone: every later trust root this device knows of that is not in force, with its payload, the voices held and the count. Not called (gap `v62-menu-later-bundle-missing`) |
| the voice a holder signs for a later trust root | `POST /v1/accord/canonical/voice-draft`, then `POST /v1/accord/canonical/cosign` | CIRISServer `src/accord_canonical.rs:631-632` at 0.7.8 | **served since 0.7.7**, to anyone: the draft answers the bytes the holder's security key signs over a proposal; the voice goes in by `cosign`, sent by anyone, and the answer is `held_short` with the count, or `imported`. Not called (gap `v62-menu-later-bundle-missing`) |
| a new server's own two rows, for a later trust root | `POST /v1/ceremony/pipeline/seat-drafts` `{dial_hints, valid_until_ms?}` | CIRISServer `src/ceremony_pipeline.rs:419` | **served since 0.7.7** to that node's owner over a session, or on its own machine: its `key:record` and its seat binding, signed by itself. Not called (gap `v62-menu-later-bundle-missing`) |
| a drill or a halt signed on the holder's own device | `POST /v1/accord/drill/draft` · `POST /v1/accord/drill/submit` · `POST /v1/accord/halt/draft` · `POST /v1/accord/halt/submit` | CIRISServer `src/accord_device.rs:830-833` | **served since 0.7.7** over the owner's session (`accord:drill:device`, `accord:halt:device`). The draft answers the bytes the key signs and what the person is shown; the submit takes the signatures, and nothing secret from anywhere but this device (`accord.device.second_half_loopback_only`). Not called (gap `holder-signs-only-on-the-node`) |
| what waits on a holder | `GET /v1/accord/waiting` `?keys=` | CIRISServer `src/accord_waiting.rs:455` | **served since 0.7.7** over the owner's session (`accord:waiting`): each held row that waits, who may act and which act (`confirm_or_resume`, a voice, an acceptance). Not called (gap `waiting-rows-not-asked`) |
| a holder's hardware custody class | **missing on the roster** — `list_holders` builds `HolderSummary {key_id, pubkey_ed25519_base64, pubkey_ml_dsa_65_base64}` (`src/accord.rs:664-668`) and `AccordHolderDto` (`models/federation/Accord.kt`) mirrors it exactly. **Served elsewhere for the charter's holders:** `GET /v1/trust-root` → `roots[].verdict.holders_hardware[]` `{key_id, class, layer_a, layer_b, refusal}` (verdict passed through verbatim, `src/trust_root_api.rs:76-79`; shape CIRISPersist v48.0.0 `federation/trust_root.rs:372`, the pin at `Cargo.toml:138`), loopback-only | CIRISServer | **v62:** the class is verified at seating (chain to Yubico Root 1, touch-always, FIPS, leaf SPKI = the composite's Ed25519 half; Verify `edition2/genesis.rs:2202` `custody_gate`). Whether `holders_hardware` keeps Layer A/B naming is OPEN (O7, persist / CIRISServer). blocks `txt_holder_custody` on the roster; **called** on this node's own machine and drawn per holder in the trust-root detail (`row_trust_root_holder_<root>_<holder>`, `TrustRootScreen.kt`); **remote reach** `blocked_by: CIRISServer#652` |
| **a `lifecycle:active` row to render** | `GET /v1/accord/invocations` | CIRISServer | **v62:** lifecycle rows (`confirmed` and `active`) are counted (§3.1). **0.6: served since 0.7.7** (`invocation_kind` `lifecycle:confirmed` and `lifecycle:active`, `src/accord_waiting.rs:126-134`). **live — the route serves it** (§2.2) |
| routes that are there and refuse | `POST /v1/accord/admit-node` · `POST /v1/accord/ci-key/propose` · `POST /v1/accord/ci-key/cosign` · `POST /v1/accord/genesis/propose` · `POST /v1/accord/genesis/cosign` | CIRISServer `src/accord_provision.rs:561-573` at 0.7.8 | not called: 501 `accord.coscrub_awaits_persist` for the first three (blessing the CI build keys is deferred to v62.1), 410 `accord.remint_retired` for the genesis, which is made offline (§4) |
| this node's side of the root — posture, acceptance, adopt, un-trust | `GET /v1/trust-root` · `POST /v1/trust-root/import` · `DELETE /v1/trust-root/{root_key_id}` | `src/trust_root_api.rs:415-419` | **v62:** kept and re-implemented; shapes **0.6: pending (CIRISServer)** (CSD-105). **live on this node's own machine, called from `Screen.TrustRoot`, not from this screen** — the leaf behind `btn_accord_open_trust_root`. Its rows, refusal ids, the two ConfirmSheets and the `blocked_by: CIRISServer#652` remote-reach fact are **CSD-105 §3**; this card's part is the door |
| the family's supersede chain | `GET /v1/accord/family/history` | `src/accord.rs:2645` (handler `:2355`) | **v62: retired** with the family rows. **0.6: not mounted** (bare 404). **live, called** — `getAccordFamilyHistory` from `AccordViewModel.kt:1137`, on the Accord card itself: `row_family_version_<n>`, `accord_family_history_{loading,empty,error,not_on_this_node}`. Not loopback-gated |
| change a seat by supersede | `POST /v1/accord/family/change/envelope`, `/v1/accord/family/supersede` | `src/accord.rs:2637,2641` | **v62: retired.** **0.6: not mounted** (a family cosign route is, answering 501 `accord.family_cosign_awaits_persist`). A seat changes by a later bundle; a lost holder key by a recovery (a later bundle signed by that holder's recovery key alone) (CC 4.2.6). **live and refuses by design** for the only family it serves: `humanity-accord` answers 409 at `:2306-2315` (CIRISPersist#648). So the card does not offer it |
| the row door: one signed accord row | `POST /v1/accord/rows` `{statement_hex}` | 0.6 `src/accord_halt_status.rs:54` (handler `put_accord_row`) | **0.6: served**, open (the authority is the holder's signature, never the caller), not loopback-gated. Request `{statement_hex}`: the signed row, hex. 200 for an invocation row `{family: "invocation", new, latched, held}`; 200 for a lifecycle row `{family: "lifecycle", outcome: "pending"\|"applied"\|"unchanged", kind: string\|null (non-null only when outcome is applied), row_id, new}`; 400 `accord.bad_request` (with `detail`), 409 `accord.waiting` (the bundle or a key it needs is not held yet; retry), 422 `accord.row_refused` (with persist's token in `detail`). **A refusal carries `{error, reason_id, detail}` (observed on the candidate and in the source; the card does not rely on a parser that reads only one of them).** Both `/rows` and `halt-status` are open by design. `halt.confirmed` is a bool on both sources, and the disk-latch source adds `confirmation` (an object or null). None of the three ids has English in en.json. **live on 0.6, not called, not offered**: the app holds no key, and a statement is signed on the holder's hardware, so the screen has nothing to put in `statement_hex` until the node's loopback halt and drill routes exist (above). It is the door confirm and resume rows will go through (§0, O1) |
| the node's edition | `GET /v1/federation/conformance` | CIRISServer `src/federation_admin.rs:944` | **0.6: served**: `"edition": 2`. 0.5.x: no `edition` member. **live, called** — once, when the node URL is set (`NodeEdition.fromConformance`, `CIRISApp.kt`); the result reaches this screen as `nodeEdition`. The one pick between the two shapes in this table (CSD-003 §3.1 has the same row) |

### 3.1 The accord and `/v1/trust-root` — one root, two views

*(The second view is its own card, CSD-105; this section is the reading behind
the split.)*

**v62.** The accord is the genesis bundle's lineage (its `family_key_id`). The
trust root a node accepts is the root identity reference and its
`infrastructure` community, founded by the holders; the two are no longer one
keyless family row, and the ids A1/B1/C1 name nothing (persist
`edition2/fixture_trust_root.rs:1-15`; `trust_root_group.rs:5-12`; CC 4.2.1
line 90). Whether `GET /v1/trust-root` still lists the accord's `family_key_id`
first is **OPEN (O6, CIRISServer 0.6)**. The paragraphs below describe 0.5.x.

**The accord family IS the default trust root, and `/v1/trust-root` is this
node's side of it.** `candidate_roots` always lists
`HUMANITY_ACCORD_FAMILY_KEY_ID` first (`src/trust_root_api.rs:156-157`), which is
`"humanity-accord"` (`ciris-verify-core v16.1.0 accord_genesis.rs:53`) — the same
keyless FAMILY this card shows, whose seats A1/B1/C1 hold the kill switch. The
server names this card the same way: *"A1/B1/C1 manage the canonical mesh from
the Trust Root card"* (`src/accord.rs:2371-2373`), and `NavSurface.Accord`'s
label is "Trust Root" (`EpistemicNav.kt:210`). There is no second, separate
anchor. What differs is the question:

* `/v1/accord/*` answers **what the root is** — its roster, quorum, invocations,
  halt latch — and is where holders act.
* `/v1/trust-root` answers **whether this node trusts it** — the node's own
  `trust:accepts` edge (CC 3.2 T3, `part_3_the_namespace.md:645`), persist's
  `trust_root_valid` verdict (charter quorum over the seated holders, charter
  recovery, halt latch, per-holder hardware, drill freshness as a banded signal
  per T4), the genesis `posture` (`entrenched` / `pre_genesis` / `divergent` /
  `unreadable`, CIRISPersist v48.0.0 `genesis/posture.rs:255`) and its banner — plus
  any other root this node has accepted by import.

CC 3.2 makes the second view a MUST: *"A conformant consumer MUST be able to
re-root: untrust the canonical group, pin a different … community instead or in
addition, or run with none"* (`part_3_the_namespace.md:583`), and T3 makes the
lever *one row*. `DELETE /v1/trust-root/{id}` is that row; `POST
/v1/trust-root/import` is the "instead or in addition". The server's own
refusal to supersede the family names the path: *"run the
ceremony again … and adopt the bundle it produces: … POST /v1/trust-root/import on
each node"* (`src/accord.rs:2311-2313`). The bundle comes from the genesis ceremony
(CEREMONY §3), which every holder signs, held offline with the ceremony tool; later from a
later bundle at a strict majority of the standing roster (constants row 24). The
trust-root detail adopts one (`card_trust_root_import`). The node offers no preview of a
seed before installing it (the CIRISServer#404 comment), so the import confirm says so
(`trust_root_import_note`) instead of pretending to a fingerprint check.

**Placement.** The trust-root detail is `Screen.TrustRoot`, reached only from
`btn_accord_open_trust_root` on this card; `screenToSurface` maps it to
`NavSurface.Accord`, so Everyone › Safety › Accord stays lit. It is not a nav
row and not a new surface — it is a leaf with its own CSD (CSD-105) because it
is its own screen and the route checker keys cards by screen.

**Two facts a builder on `GET /v1/trust-root` must know.** `RootEntry.accepted`
reads `user_accepts` from the verdict (`src/trust_root_api.rs:106-109`), a field
`TrustRootVerdict` does not have — it is `edge_exists` (CIRISPersist v48.0.0
`federation/trust_root.rs:553-561`) — so `accepted` is always `false`.
And `root_kind` serializes as `Family` / `Key` (the enum has no `rename_all`,
`trust_root.rs:314`), not the lowercase the handler's doc comment promises
(`:71-72`). The first is CIRISServer#681; the client reads
`verdict.edge_exists` and ignores `accepted` (`trustRootView`, pinned by
`TrustRootTest.acceptanceIsReadFromEdgeExistsNotTheBrokenAcceptedField`). The
kind is compared case-insensitively.

**v62: lifecycle rows are counted.** One statement per holder over one payload,
naming the halt (`refs.target`) and the bundle (`refs.head`), counted at a
strict majority of the standing roster. The fuse lapses a lone halt at
`halt_fuse_secs` (the node's own default when the charter names none) unless a majority confirms it
(`lifecycle:confirmed`). Resumption (`lifecycle:active`) is verifiable offline
against the bundle in force. A lifecycle voice whose `refs.head` names a
superseded bundle is refused `accord_lifecycle_head_not_in_force` under
`accord_invocation_invalid` (persist HL-fix1, `edition2/halt.rs:83-86`, `:846`),
and a re-put of a held halt is not a new receipt: it latches nothing and does
not reset the fuse (`halt.rs:42`, `:60`). Tokens for "names no halt in force"
and "confirmed after the fuse" are OPEN — persist / CIRISConstitution (O12).
Server routes: 0.6: pending (CIRISServer) (CC 4.2.1.3; persist
`edition2/halt.rs:31-60`, `:781`).

**The list carries both lifecycle kinds.** Since 0.7.7 `GET /v1/accord/invocations` names a
row `lifecycle:confirmed` or `lifecycle:active` (`src/accord_waiting.rs:126-134` at 0.7.8), so
§2.2's arms for them are live. The app puts no such row: its door is `POST /v1/accord/rows`,
and what goes in there is signed on the holder's hardware. A lifecycle row therefore reaches the
list only when a holder's own tool puts one, and no flow can make one appear by itself (§4, §5).

**`hardware_custody` has three vocabularies, not two.** Beyond the registry's set
and CC 4.2.2's table, the wire carries `custody_tier: "portable_2fa"`
(`ciris-verify-core accord_custody_attestation.rs:70`, envelope key `:235`,
`ALLOWED_CUSTODY_TIERS` at `:105` containing only that one value). The
CIRISConstitution ask must name all three. On v62 `portable_2fa` is the
earlier-form envelope; the record states `hardware_class` + `pq_custody:
removable_offline` + `chain` (CEREMONY-READINESS §3).

## 4. Flow (how)

Real tags only.

Land on `Accord` (Everyone › Safety, derived).

```yaml
expect:
  visible: [btn_accord_back, btn_accord_new]
```

Open `btn_accord_new`: a drill and a halt. The button is drawn once the node's edition is read
(`/v1/federation/conformance` → `edition`, `AccordEditionGate.offersDrillAndHalt`). Until then
`note_accord_edition` says that it isn't, and on a 0.6 node that the ceremony is held offline.

```yaml
expect:
  visible: [mi_new_drill, mi_new_halt]
```

While nobody knows whether the last halt or drill was recorded both rows are off, and each says
why (`mi_new_drill__reason`, `mi_new_halt__reason`); a halt read that answers turns them on again.

Four more acts belong in this menu, and none is built (gaps `v62-menu-*`):

* **Confirm or resume a halt**: a counted voice (0.6: pending, O1).
* **A later bundle**: a change of the roster, or of the servers it seats. Its version is the last
  one's plus one, its `prev` the last one's object id, and it counts at a strict majority of the
  predecessor's holders plus each holder it adds or re-commits (Verify `genesis.rs:12-14`,
  `:1505-1517`). Served since 0.7.7 (§3).
* **Recovery**: a later bundle signed by the lost holder's recovery key alone (CC 4.2.6; 0.6:
  pending, O1).
* **Re-binding a seat's transit key**: the key moves only by a counted re-bind
  (`transport:canonical_rebind`, a strict majority of the holders of the bundle in force) or by a
  later bundle. The seat's dial hints change only the same way, and its live signed route row
  supersedes them once a link is up (CC part_5:738; persist
  `edition2/transport_rebind.rs:20-36`, `:85`; 0.6: pending, O1).

Against a node with a latched halt:

```yaml
expect:
  state: populated
  visible: [accord_halt_banner]
```

*Cannot yet assert on a runner:* that a `lifecycle` invocation renders as its
own kind (§2.2) — the arms exist and are pinned by `AccordInvocationKindTest`,
but a lifecycle row reaches the list only when a holder's own tool puts one
(§3.1). The binding note's tag is `txt_invocation_binding_<id>` when a fixture can put
one there.

**The v62 genesis ceremony.** It is held offline, with the ceremony tool, and the app
drives none of it; whether it ever will is **OPEN (O2, CIRISClient#736)**. Its route shapes are
**0.6: pending (CIRISServer)** (O1). A card that hosts it must show, from CEREMONY
§3 steps 1–5 and §5:

1. **Each holder signs its own `key:record`**, the one of §1.1.
2. **Each seat signs its own `key:record` and binding, offline.** The binding
   carries the seat's signed, ordered `dial_hints`: at most 8 (CC rc22 `3004759`), at least one
   `tcp`. A hint's host is a DNS name or an IP literal in text form (IPv6 without brackets or
   zone id), and the port is its own field (CC 2.6.8, part_2:1428-1433). The card shows the
   list per seat and that it is a cold-start seed only (CC part_5:738); refusals
   `seat_dial_hints_missing`, `dial_hint_malformed` [R-85d3e18].
3. **Each holder seals one halt** before the bundle. The card shows a per-holder
   "halt sealed: yes / no" row and refuses to finish or publish without full
   coverage: "Step 4 is published only once step 3 exists for every holder"
   (CEREMONY). Persist `check_offer_with_halts` (`:664`) refuses with
   `ceremony_halt_missing`, `ceremony_halt_duplicate`,
   `ceremony_halt_not_a_holder`, `ceremony_halt_invalid` (`:450-458`). Coverage
   is a ceremony gate, not an import gate: a node's import requires no halt.
4. **Every holder signs ONE voice over the bundle**, after the offer check
   passes. Each voice's `sub` is the bundle's `family_key_id`; a mismatch is
   refused as `statement_sub_not_family` (CE-fix4; [R-7beaf20]) — a ceremony
   read-back only. No holder signs a seat's record, a grant, a family row or a
   community birth (CEREMONY §2, §3).
5. **The anchor.** Before step 4 the anchor is the holders' thumbprints; once
   step 4 is signed the genesis's object id (`bundle_object_id`) is published
   as the anchor (CC 5.3.4). The final gate is persist
   `import_offer_into_throwaway`; the read-back is holders, seats (with X-Wing
   keys and routes) and whether the halt latched. The bundle has no founders and no
   community: the trust-root community is founded at step 10.

Alongside the steps:

* **Recovery keys.** Each holder gets one fresh recovery key in this edition
  ("no commitment of the earlier mesh is in force"), held offline and apart and
  committed in the charter's `recovery_commitments`. No two holders share one
  and none is a signing key a bundle seats (`recovery_commitment_shared`,
  `recovery_commitment_is_holder_key`, on every bundle) (CC 4.2.6 line 343;
  [R-85d3e18]; [R-7beaf20]). The card shows each commitment's hex prefix for the
  out-of-band compare. Which screen mints the recovery key is **OPEN (O9)**.
* **SCITT.** The genesis charter is witnessed-off with no witness members (Eric's
  ruling; [R-7beaf20]); the card says "no transparency services at genesis".
  What a later charter adds is **OPEN (O5, CIRISConstitution rc22)**.
* **The first drill within 7 days** of the genesis's publication (CEREMONY step
  11; CC 4.2.1.1): the card shows the due date and whether it happened (the drill
  band, CC 3.2 T4).
* **Total re-genesis** (§0): the card says the earlier mesh carries nothing.

*Cannot yet assert on a runner:* any of the v62 ceremony. It has no 0.6 routes,
and each step needs a holder's FIPS token.

On the card, the family's versions and the door to this node's trust root:

```yaml
expect:
  visible: [btn_accord_open_trust_root]
```

Open `btn_accord_open_trust_root` → `Screen.TrustRoot`; what it shows and
refuses is CSD-105 §4 (`testing/flows/drafts/csd-105-trust-root.yaml`).

## 5. QA plan

**Platforms.** All five. The hop is derived and identical on each.

**Acceptance — functional**
1. A latched halt is the most prominent thing on the screen.
2. The CC 4.2.1.2 kinds are visibly different things: four in the built code, five on v62 (`lifecycle:confirmed`, §2.2).
3. "No accord here" and "could not read the accord" are different renderings.
4. A pending invocation shows how far from quorum it is.

**Not tested here.**
* **The signatures.** The count — a strict majority of the standing roster for
  counted rows, every holder for the first bundle — is the node's (Verify's
  reader), against canonical bytes this app never assembles. A client fixture asserting quorum would be
  asserting against the wrong machine.
* **The genesis ceremony** (§4) — every step needs a holder's FIPS token, and
  v62 has no 0.6 routes yet. That the bundle is right is persist's
  `import_offer_into_throwaway`, not the app's.
* **Acceptance 2 on a runner** — the built four arms exist and are pinned at the
  model (`AccordInvocationKindTest`), but no fixture node lists a lifecycle
  row (§4), so the fourth rendering is asserted by the test and not the flow.
* **Acceptance 4** — `signed`/`threshold` reach `AttestationCard` and are drawn
  in the card's badge, "1 of 2" beside a small bar (`QuorumPill`,
  `ui/components/Attestation.kt`), and the badge has no tag.
* Whether the halt banner is app-global. It is screen-local and the code says so
  (`AccordScreen.kt`); a person on another screen during a latched halt sees
  nothing, and no test here should be read as covering that.
