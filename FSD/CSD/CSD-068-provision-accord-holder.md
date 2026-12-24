# CSD-068 — Provision Accord Holder (the custody floor, in three steps)

**CSD**: CSD-068 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.3) · **Origin**: the Locked Spec, wave 1
**Flow**: `testing/flows/csd-068-provision-accord-holder.yaml` (floor `>=0.5.224`)

```yaml csd:stage
stage: testable
owner: CIRISClient
```

**Code gaps.** Where this card and the client code disagree today, each proven against the tree by `packaging/check_csd_code_gaps.py`. Closing one means deleting its entry in the same commit.

```yaml csd:code_gaps
- id: custody-tier
  card: 'custody is hardware_class + pq_custody: removable_offline + a DER chain, inside the self-signed key:record'
  code: 'the provisioning screen reads custody_tier (portable_2fa) from a separate custody attestation; it is offered to edition-1 nodes only (AccordEditionGate)'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ProvisionAccordHolderViewModel.kt
  open_while: 'custody_tier'
  blocked_on: 'O1'
- id: holder-registration
  card: 'there is no registration: a holder is seated only by a bundle that names its record'
  code: 'the client still has POST /v1/accord/holder, used for edition-1 nodes only'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'v1/accord/holder\b'
- id: provision-no-confirm
  card: 'the call signs the holder''s own key record, whose CC cell (key:record attest) is confirmed, so Provision opens a confirm sheet that states the key id and the USB folder, and the sheet''s confirm sends (§2.3; provisional while the cell''s undo is gap)'
  code: 'btn_provision_holder_submit calls viewModel.provision() at the press; no sheet stands in front of it'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ProvisionAccordHolderScreen.kt
  open_while: 'onClick = \{ viewModel\.provision\(\) \}'
  decides: 'whether the YubiKey touch is itself the confirm (confirm: step): Eric / CIRISConstitution'
- id: provision-outcome-by-text
  card: 'a refusal is drawn as the node''s answer; a call that got no answer (a timeout, a 5xx, no connection) is drawn as not known, apart from a refusal, and the token is read again'
  code: 'every exception, a timeout included, goes through plainLanguageError, which picks the sentence by matching substrings of the message (no reason id: the 0.5.x node sends `{error}` with none), into the one provision_holder_error line; nothing is read again'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ProvisionAccordHolderViewModel.kt
  open_while: 'private fun plainLanguageError\(msg: String\)'
- id: submit-disabled-no-reason
  card: 'a disabled Provision says which step is missing (the acknowledgement, the key id or the USB folder)'
  code: 'the button greys out and draws no reason; the three sentences (mobile.provision_holder_err_ack, _err_key_id, _err_usb) are drawn only by provision(), which the disabled button never calls'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ProvisionAccordHolderScreen.kt
  open_while: 'val canProvision = fipsAck && keyId\.isNotBlank\(\) && usbPath\.isNotBlank\(\) && !busy'
- id: fips-toggle-while-busy
  card: 'the step-1 acknowledgement cannot be changed while the call is running'
  code: 'the Checkbox has enabled = !busy, but its Row''s testableClickable is a clickable with no enabled, so a tap on the row toggles the acknowledgement during the call'
  issue: 'CIRISClient#629'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ProvisionAccordHolderScreen.kt
  open_while: 'testableClickable\("chk_provision_holder_fips"\) \{'
- id: token-banner-english
  card: 'the token banner on this screen says its state, the tries left and Re-check in the person''s language, from the locale bundle'
  code: 'YubiKeyStatusBanner (CSD-069''s file, drawn here too) writes English literals: "CHECKING YUBIKEY…", "NO YUBIKEY DETECTED", "YUBI DETECTED — FIPS COMPLIANT — …", "PIN tries: … PUK tries: …", "⚠ STALE HOST LIBRARY — UPGRADE REQUIRED" and the "Re-check" label; only its two failure lines are localized'
  issue: 'CIRISClient#721'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AccordCeremonyScreen.kt
  open_while: '"NO YUBIKEY DETECTED"'
```

**Model.** What this card draws and offers, cited from CIRISConstitution's formal model (pinned in `packaging/model/`) and held to it by `packaging/check_csd_model.py`: a modelled state the card leaves out, or a signer, policy or confirm that differs, fails CI.

```yaml csd:model
- act: 'key:record attest'
  roles: 'self'
  policy: 'cosigned'
  confirm: 'true'
```

> **On v62 (audit of 2026-11-21): stale.** The screen's purpose survives: a
> person mints a hardware-custodied holder key and is told plainly what failed.
> Its custody shape, its next step and its routes change. v62 is a total
> re-genesis, so a holder key or record of the earlier mesh gives no standing
> here. §1.1 states the v62 rules; the rest of the card is the 0.5.x screen
> until it is rebuilt.

## 1. Mission (why)

**A would-be accord holder mints their portable-2FA HUMANITY_ACCORD identity (the 0.5.x shape; v62 in §1.1)
from a FIPS YubiKey and a chosen ML-DSA USB path, and is told in plain language
what failed when it does — and what to do next when it does not.** Serves
**Integrity**.

This is the **custody floor** under CC 4.2: the kill switch is only as real as
the hardware the holders hold, and CC 4.2.2.1 is explicit that
`hardware_class` is a **producer claim, not a cryptographically-attested fact**.
A flow that mints a holder identity therefore has one job beyond working: it
must not let a person believe they have provisioned hardware custody when they
have provisioned something weaker. The step-1 acknowledgement is the shape that
obligation takes here — the app asks the person to confirm the token is already
FIPS-approved, because the app cannot check.

**The app holds no keys and does no crypto.** One loopback POST; the node opens
the YubiKey, AEAD-wraps the ML-DSA seed to the USB, and mints both artifacts.
Touching the token — PIN and touch — is the real authority.

### 1.1 What a holder mints on v62

* **One composite key and one artifact.** The holder mints one composite key
  (the Ed25519 half on a FIPS YubiKey, the ML-DSA-65 half `removable_offline` on
  separate media) and its self-signed `key:record` {`accord_holder`}, with no
  `valid_until`. The record carries `attestation_evidence` =
  `{hardware_class: "YubiKey_5_FIPS", pq_custody: "removable_offline", chain:
  [9c leaf, f9, PIV Attestation B 1, Attestation Intermediate B 1]}` (DER, leaf
  first). There is no separate `custody_attestation` object; the record's own
  composite COSE signature replaces the July signed envelope (CEREMONY step 1;
  P-CER `holder_key_record_draft`, `CustodyEvidence::yubikey_5_fips`;
  CEREMONY-READINESS §3). `custody_tier: portable_2fa` is the earlier-form
  envelope's vocabulary and does not appear on v62.
* **The class is verified, not just claimed.** At seating the node checks the
  chain to Yubico Attestation Root 1, touch-always (.3.8), FIPS (.3.10), and
  that the leaf SPKI is the composite's Ed25519 half (Verify
  `edition2/genesis.rs:2202` `custody_gate`, applied `:1441`). The step-1
  acknowledgement may stay as UX, but the claim is checked.
* **A fresh attestation per holder.** Each holder exports a fresh attestation
  from their own token, before minting the record (CEREMONY §1).
* **One device per holder, by the leaf serial.** CC 4.2.3: the holders' leaves
  must name distinct device serials (`holder_device_shared`). The screen shows
  the token serial (ext .3.7) so the holders can check that theirs differ. The
  f9 attestation certificate is not the test: the same f9 certificate shared
  across distinct device serials is valid (Eric's ruling).
* **No registration.** A holder is seated only by a genesis or a later bundle
  that names this record; there is no "ask the node owner to register you". The
  record must be minted before the holder's halt (the halt verifies under the
  key the bundle seats) and after the fresh attestation export (CEREMONY steps
  1, 3; CEREMONY-READINESS §4).
* **The recovery key.** Each holder also needs a recovery key, held offline and
  apart: fresh in this edition, a commitment over its key material in the
  charter's `recovery_commitments`, distinct from every other holder's, and
  never a signing key a bundle seats (`recovery_commitment_shared`,
  `recovery_commitment_is_holder_key`; CC 4.2.6 line 343; CC rc22 `85d3e18`).
  Its commitment's hex prefix is shown for the out-of-band compare. **OPEN —
  CIRISClient / CIRISServer (O9):** which screen mints it, this one or the
  ceremony.
* **Routes.** `provision-holder` is retired: CIRISServer v0.7.5 answers 410
  `accord.provision_holder_retired`, "holders are seated by the genesis
  ceremony" (`src/accord_provision.rs:544-551`, mounted `:565`). The v62 mint
  is CEREMONY step 1, offline, with the ceremony tool (`AccordEditionGate`).
  Whether an in-app mint (an on-device composite key +
  `holder_key_record_draft`) comes back is open: CIRISServer, O1.
  `accord/holder` is retired. `yubikey-status` is kept (a host probe, served on
  v0.7.5 at `src/accord_provision.rs:564`).

## 2. Surface (what)

```yaml csd:surface
surface: provision-accord-holder
screen: ProvisionAccordHolder
```

`nav_map` derives `destination_more -> nav_more_rules ->
nav_epistemic_provision_accord_holder` — More › rules (CSD-149 §2.7,
`ShellEntry.MORE_RULES`), beside the Accord card and the Constitutional card. It is
**also** reachable as a button from the Constitutional screen
(`btn_open_provision_holder`, `ConstitutionalScreen.kt:302`), which is the entry
a person actually takes: they are looking at a roster and want to join it.

Two entries, one screen, one nav row — this is a case where the second entry is
a shortcut into a placed surface rather than an orphan, and `ShellPlacementTest`'s
no-orphans rule is satisfied by the placement.

**Two doors on `POST /v1/accord/provision-holder`, and why they stay two.**
`packaging/check_csd_routes.py` reports this screen and `AccordCeremony`
(CSD-069) as a duplicate mutation on the same route (the ratchet carries it).
They are not one card under two names. This screen provisions **one** holder
identity for a person joining an accord that already exists — they walk away
with a `key_id` and a next step that belongs to the node owner (`POST
/v1/accord/holder`, which this screen never calls). The ceremony provisions
**six** in sequence for three people founding a NEW mesh, registers each itself,
and continues into the envelope co-sign and the genesis assemble that this
screen has no business with. Same route, same YubiKey touch, different
mission, different done state; folding the ceremony's provision step into this
screen would put a six-key sequencer on a one-key form, and folding this screen
into the ceremony would make a person who only needs a seat walk a genesis
wizard that is offered only when no family exists. CSD-069 §3 says the same
from its side.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "hardware_custody:{platform}"
    bind: {platform: yubikey_5_fips}
    use: display-only
    type: bool
    example: true
    renders: "the acknowledgement — this YubiKey is inserted and already FIPS-approved"
    tag: chk_provision_holder_fips
  - ceg: "key_boundary:{scope}"
    bind: {scope: removable_media}
    use: display-only
    type: string
    example: "/media/usb/mldsa"
    renders: "ML-DSA USB path — /media/usb/mldsa. The wrapped seed is written here and is unwrappable only by this YubiKey."
    tag: input_provision_holder_usb_path
  - ceg: x_private:holder_key_id
    use: display-only
    type: string
    example: "wa-holder-1c4f"
    renders: "Minted — wa-holder-1c4f. Now ask the node owner to register you. (0.5.x. On v62 there is no registration: a bundle seats the record, §1.1, and a holder is identified by the thumbprint of its composite key)"
    tag: provision_holder_success
  - ceg: x_private:provision_failure
    use: display-only
    type: string
    example: "Couldn't use your YubiKey. Check it's inserted, already FIPS-approved with a slot-9c key, and that your PIN is correct."
    renders: "the plain-language reason: no key / wrong PIN / USB not writable / not FIPS-approved — localized from a key the view model chooses, never a rendered string"
    tag: provision_holder_error
  - ceg: x_private:custody_tier
    use: display-only
    type: string
    example: "portable_2fa"
    renders: "Custody class this device recorded: portable_2fa — the minted custody_attestation's tier, shown to the producer (CC 4.2.2.1: a producer claim, and now at least a visible one). On v62 this becomes hardware_class + pq_custody: removable_offline, read from the record's attestation_evidence and verified at seating (§1.1)"
    tag: txt_provision_holder_custody
  - ceg: x_private:token_present
    use: display-only
    type: bool
    example: true
    renders: "the YubiKey readiness banner — detected / FIPS / slot-9c key / PIN tries — from the node, beside the acknowledgement the person still makes"
    tag: yubikey_status_banner
```

**`key_boundary:{scope}` is RESERVED** — `substrate-self-report` at CC 3.4.3,
owned by `transport-delivery`/CIRISEdge — so `display-only` is enforced and
correct: the app *names a path* and the node reports where the boundary actually
landed. The field as drawn today is the operator's chosen path, not the node's
report of it, and that distinction is §2.2.

**`hardware_custody:{platform}`'s bind is not the registry's vocabulary.** The
registry's description enumerates `tpm / ios_secure_enclave / android_keystore /
software_fallback`; CC 4.2.2's hardware-class table enumerates
`YubiKey_5_FIPS` among five others. This flow provisions exactly the CC token
and exactly not a registry one, and the casings are incompatible under
CC 3.1.7 R3 (lowercase vocabulary, byte-exact, refuse never fold). The bind
above is the lowercased CC token; the CSD does not pretend the registry knows
it. **Ask: CIRISConstitution — reconcile `hardware_custody:{platform}`'s vocab
with the CC 4.2.2 table, or state that they are two different fields.**

```yaml csd:states
populated: {tag: provision_holder_success, renders: "the minted key_id (txt_provision_holder_key_id, with btn_provision_holder_copy), the custody class the node recorded, and the one next step — ask the node owner to register you"}
empty:     {tag: txt_provision_holder_start, renders: "the three steps, none of them done yet; the provision button is not enabled"}
loading:   {tag: spinner_provision_holder, renders: "the button carries the progress affordance; the token is waiting for a touch"}
error:     {tag: provision_holder_error, renders: "the plain-language reason, in the error tone"}
```

**On a 0.6 (edition 2) node none of the four is drawn.** The node's trust root is
made offline with the ceremony tool, so the screen draws the edition note in place
of the form (`note_accord_edition_screen`, declared in CSD-067 §2.5; en
`accord_edition2_offline_ceremony`, or `accord_edition_unknown` when the node has
not said its edition) and the form's tags are absent (`AccordEditionGate`). Back
leaves the screen. The flow `testing/flows/csd-068-provision-accord-holder.yaml`
asserts exactly that. The note's tag exposes no text to the automation tree, so the
flow cannot assert the sentence.

**All four are real, tagged and visually distinct** — success is a
`primaryContainer` block with a check glyph, failure an `errorContainer` text,
the start state the three-step intro, loading the spinner inside the disabled
button. That is the CSD/3 §2.2 requirement met with no `proposed:` tag on any
side.

### 2.1 Why the three steps are gates and not a form

`canProvision` is `fipsAcknowledged && usbPath.isNotBlank()`. Neither is a field
the node validates before the POST — they are the app refusing to send a request
that would fail in a way the person could not interpret. The flow is foolproof
by construction rather than by error message, which is the right shape for a
one-shot ceremony: a wrong PIN is recoverable, a seed wrapped to the wrong
volume is a holder who thinks they have a spare and does not.

### 2.2 What the screen shows after the mint, and what it cannot

* **What was written, and where.** On success the screen shows the minted
  `key_id` and a next step. It does not echo back the USB path the node actually
  wrote to, nor the artifact filenames. A holder who typed one path and had the
  node resolve another has no way to notice — and this is the artifact they will
  reach for during a halt. **Open, upstream** (§3: the node only logs them).
* **The custody class the node recorded** is shown:
  `txt_provision_holder_custody` reads `custody_tier` out of the
  response's `custody_attestation` (`firstStringField`, tolerant of where the
  signed envelope nests it — `CanonicalSupersedeTest.aStringFieldIsFoundWhereverTheEnvelopeNestsIt`),
  and says "not stated" when the attestation names none.
* **A copy affordance**: `btn_provision_holder_copy` puts the
  minted `key_id` on the clipboard and says so.
* **The plain-language errors are localized by the screen.** A view
  model cannot call the composable `localizedString`, so `error` is a key
  plus the node's detail (`ProvisionError`) and the screen localizes it — eleven
  `mobile.provision_holder_err_*` keys. `AccordCeremonyViewModel` and
  `AccordViewModel` still carry the literal form (CSD-067 §2.3, CSD-069 §2.2).

### 2.3 The screen as a function of its inputs (CSD/5)

The screen as built, on an edition-1 (0.5.x) node and on every other node. Which mesh
the node is on is `edition`, read once from `GET /v1/federation/conformance` when the
node URL is set (`"edition": 2` is 0.6, no member is 0.5.x; never the version string)
and handed to the app's router, which draws this form only for edition 1
(`AccordEditionGate.offersInAppCeremony`, `CIRISApp.kt` `Screen.ProvisionAccordHolder`)
and `AccordEditionNoticeScreen` in its place otherwise. CC's registry has no `edition`
context key, so the blocks hold it as a local, `one` at the start and `other` once the
app has handed over an edition 2 or an unread one, as CSD-067 §2.5 does. The form asks
the node one thing (is a token plugged in) and sends one thing (the provisioning call).

**Reading the blocks.** On `other` only the edition note and its back are drawn, which
is what the flow asserts. On `one` the form is drawn until a key is minted, and then
only the success block. The three gates of §2.1 are the guard `ready`. The provisioning
call runs past its press (the node waits for the YubiKey touches), so it is a write in
flight: the spinner inside the button is its progress, and the form's inputs are
disabled while it runs. The blocks state what the screen does when it is right; where
the Kotlin does something else, an entry in `csd:code_gaps` (top of this file) says
what it does instead. Every node-side claim below is **read from source** (CIRISServer
v0.5.217 for edition 1, v0.7.5 for edition 2) except the edition note, which the
flow drives and saw on a 0.6 node (the flow's own note, run fx7, 2026-12-05).

**The row and its confirm.** The call has the node sign the holder's own key record
(0.5.x: `holder_record`, a `SignedKeyRecord`; v62: the self-signed `key:record`
{`accord_holder`}, §1.1) with the holder's token. The node returns it and keeps a copy
in its outbox; it does not seat it (0.5.217 `src/accord_provision.rs:473-508`). That is
the act `csd:model` binds: `key:record` attest, signed by `self`, confirmed by the
model's cell. The cell's `undo` is `gap`, so the confirm is provisional. The blocks put
a confirm sheet in front of the call; the Kotlin sends at the button (gap
`provision-no-confirm`). Whether the YubiKey's touch, which the node asks for during the
call, is itself the confirm (a `confirm: step` write) is **OPEN — Eric /
CIRISConstitution**; until one of them rules it, the sheet stands.

**What the blocks leave out.** (a) What the success block draws from the answer (the
minted `key_id`, the custody class or "not stated"): a write's answer is not modelled
beyond done, refused or unanswered (`CSD5.md` §6 item 2). (b) The copy button's label
change after a copy. (c) The token banner's lines beyond its state (PIN and PUK tries,
the host-library warning, the hint). (d) The shell: inside the destinations shell the
screen's own back is not drawn and the shell's `btn_nav_back` stands for it; the blocks
draw the screen's own back on both editions. (e) The platform folder chooser that
Browse opens writes into the same path the field holds; the field's edit stands for it.

**The token banner's Kotlin.** The banner is `YubiKeyStatusBanner`, drawn by
`AccordCeremonyScreen.kt` (CSD-069's screen, which models the banner's tags) for both
screens. That file is not named under `kotlin:`, because naming it would bring the
ceremony's tags into this card. So `token` and `recheck` derive tags with no `was:`; the Kotlin's are
`yubikey_status_banner`, `yubikey_status_state` (value `loading`, `loaded`,
`not_on_this_node` or `failed`), `txt_yubikey_probe_reason` and `btn_yubikey_recheck`.
They are claimed when the banner moves to a file of its own or CSD-069 adopts. Most of the
banner's lines are English literals today (gap `token-banner-english`).

```yaml csd:inputs
context: []
local:
  # Which mesh the node is on. The app reads GET /v1/federation/conformance once, when the node URL is
  # set, and its router picks this form (edition 1) or the edition note (anything else) before the
  # screen is drawn (CIRISApp.kt Screen.ProvisionAccordHolder; AccordEditionGate.offersInAppCeremony).
  # CC's registry has no `edition` context key, so it is a local the probe act below sets, as on CSD-067.
  edition:  {type: enum, values: [one, other]}
  # Step 1: "my YubiKey is inserted and already FIPS-approved". A claim the app cannot check (CC 4.2.2.1).
  fips:     {type: bool}
  # The holder's key id, the ML-DSA USB folder (step 2) and the optional PIV PIN. The view model keeps
  # them for the app's life; nothing resets them.
  key_id:   {type: text}
  usb_path: {type: text}
  pin:      {type: text}
  # ProvisionAccordHolderViewModel: provisionedKeyId (minted) and error (declined or unknown). Cleared at
  # the next send and by Provision another. `declined` is the node's no: the only node this form is sent
  # to (0.5.x) answers a 400 `{error: "<sentence>"}` (0.5.217 src/accord_provision.rs:194-196). A sentence
  # and no id, so it is not named `refused` and nothing is keyed on it (as CSD-016 §2.1 names its 401);
  # the code picks its line by matching words of that sentence (gap provision-outcome-by-text).
  # `unknown` is no answer: a timeout, no connection, or a 5xx (CSD5.md §4, L3).
  outcome:  {type: enum, values: [none, minted, declined, unknown]}
reads:
  # GET /v1/accord/yubikey-status, loopback-only, on both editions: 0.5.217 src/accord_provision.rs:3770
  # (handler :896-897), 0.7.5 src/accord_provision.rs:564 (handler :67-69). The handler always answers 200:
  # `{detected: false, ready: false, hint}` when ykman cannot run or sees no PIV token (absent, 0.7.5
  # :74-95); `{detected: true, ..., ready}` otherwise, ready iff FIPS, a slot-9c key and its certificate,
  # and a host PKCS#11 module that is not known to be too old (detected / ready, :160-191). The client asks
  # this device's own node (CIRISApiClient.LOCAL_NODE_URL), so the loopback guard passes
  # (0.7.5 src/auth/loopback.rs:44-57); an operator who points that URL at another host gets 403
  # `auth.loopback_only`, which the code draws as the read failing, with its reason. Not modelled. The code
  # draws a bare 404 as "this device does not report YubiKey status"; both editions serve the route, so
  # no node this screen opens on sends one, and the blocks have no such value.
  yubikey:
    of: []
    via: {verb: GET, path: /v1/accord/yubikey-status}
    carries:
      token: {type: enum, values: [absent, detected, ready]}
writes:
  # POST /v1/accord/provision-holder, loopback-only, not owner-gated. Sent only on edition 1.
  # 0.5.217 src/accord_provision.rs:203-221 (route :3697, behind the loopback layer, src/compose.rs:1553):
  # 400 `{error}` for an empty key id or USB path (:210-219), a USB path that is not a directory or not
  # writable (:269-288) and a token that cannot be opened or attested (:338-431): the `declined` outcome.
  # 500 `{error: "provision portable holder: ..."}` when the mint fails (:458-463) and 501 without the
  # pkcs11 feature (:869-876) are 5xx, which L3 holds as no answer (`unknown`), though the 501 is in fact
  # definite. None of them carries a reason id. 200
  # `{key_id, holder_record, custody_attestation}` (:488-492, :508), after writing the record to the
  # node's CEG outbox (:473-506); nothing is seated. On 0.7.5 (edition 2) it answers 410
  # `accord.provision_holder_retired` (src/accord_provision.rs:544-551, :565), which this screen never
  # sends: the form is not drawn there.
  # The row: the holder's self-signed key record, signed by the token (CC cell key:record attest: confirm
  # always). PROVISIONAL: the cell's `undo` is `gap`. Whether the YubiKey touch is the confirm is open
  # (Eric / CIRISConstitution, §2.3). The call blocks until the token is touched or the client's ceremony
  # timeout ends it; nothing stops it from the screen.
  provision:
    via: {verb: POST, path: /v1/accord/provision-holder}
    sends: [key_id, usb_path, pin]
    row: {family: "key:record", verb: attest, scope: self}
    entered_at: self
    confirm: true
    in_flight: true
defs:
  form: "edition = one and outcome != minted"
  # The three gates of §2.1: the acknowledgement, a key id and a USB folder.
  ready: "fips and key_id != blank and usb_path != blank"
  idle_call: "provision != pending"
```

```yaml csd:view
kotlin:
  # The YubiKey banner with its Re-check is drawn by this file and shared (YubiKeyStatusBanner).
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AccordCeremonyScreen.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ProvisionAccordHolderScreen.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AccordScreen.kt
instances:
  # Off edition 1 the router draws AccordEditionNoticeScreen (AccordScreen.kt) in place of the form: the
  # edition-2 note (mobile.accord_edition2_offline_ceremony) or, for a node that has not said, the
  # unknown one (mobile.accord_edition_unknown), under one tag. CSD-067 §2.5 drafts this screen and leaves
  # it to the cards that reach it.
  - {id: edition_note, primitive: FieldRow, present: "edition = other", was: note_accord_edition_screen}
  # The three steps, none done yet. Drawn only then: never beside an error or a success, and not while
  # the call runs.
  - {id: start, primitive: FieldRow, present: "form and idle_call and outcome = none", was: txt_provision_holder_start}
  # The success block, and the minted key id and custody class in it (drawn from the write's answer).
  - {id: success, primitive: CardShell, present: "edition = one and outcome = minted", was: provision_holder_success}
  - {id: minted_key, primitive: FieldRow, present: "edition = one and outcome = minted", was: txt_provision_holder_key_id}
  - {id: custody, primitive: FieldRow, present: "edition = one and outcome = minted", was: txt_provision_holder_custody}
  # The node said no (a 400 sentence, no id): the plain-language reason, localized by the screen (§2.2).
  - {id: error, primitive: FieldRow, present: "form and outcome = declined", was: provision_holder_error}
  # No answer came (a timeout, a 5xx, no connection): whether a key was minted is not known. The code
  # draws this as the error line above (gap provision-outcome-by-text).
  - {id: not_known, primitive: FieldRow, present: "form and outcome = unknown"}
  # The token banner (YubiKeyStatusBanner, AccordCeremonyScreen.kt; see above). Not drawn on success.
  - id: token
    primitive: StateBlock
    of: yubikey
    present: form
    states:
      idle:      "yubikey = idle"
      loading:   "yubikey = pending"
      error:     "yubikey = failed"
      empty:     "yubikey = ok and yubikey.token = absent"
      populated: "yubikey = ok and yubikey.token in [detected, ready]"
  # Step 1, the key id, step 2 and the PIN. Each is disabled while the call runs.
  - {id: fips, primitive: Choice, var: fips, present: form, enabled: idle_call, was: chk_provision_holder_fips}
  - {id: key_id, primitive: Field, var: key_id, present: form, enabled: idle_call, was: input_provision_holder_key_id}
  - {id: usb_path, primitive: Field, var: usb_path, present: form, enabled: idle_call, was: input_provision_holder_usb_path}
  - {id: pin, primitive: Field, var: pin, present: form, enabled: idle_call, was: input_provision_holder_pin}
  # The call's progress: the spinner inside the disabled button, with "touch your YubiKey when it blinks".
  - {id: progress, primitive: FieldRow, of: provision, present: "edition = one and provision = pending", was: spinner_provision_holder}
  # The confirm: what is sent, before the token is asked to sign. The PIN is sent from its masked field and
  # is not echoed on the sheet. Not drawn by the code (gap provision-no-confirm).
  - id: provision
    primitive: ConfirmSheet
    while: "form and ready and idle_call"
    shows: [key_id, usb_path]
    confirm:
      - set: {outcome: none}
      - issue: provision
        on_ok:      [{set: {outcome: minted}}]
        on_refused: [{set: {outcome: declined}}]
        on_fail:    [{set: {outcome: unknown}}, {ask: yubikey}]
    cancel: []
```

```yaml csd:acts
acts:
  # The app hands the screen the edition it probed when the node URL was set, before anything is asked. A
  # node it reads as edition one is the starting state; this is the other.
  - id: edition_probed_other
    present: "edition = one and yubikey = idle and provision = idle and outcome = none"
    effect: [{set: {edition: other}}]
  # The screen's own back (outside the shell) on the form, and the edition note's.
  - {id: back, present: "edition = one", effect: [{leave: true}], was: btn_provision_holder_back}
  - {id: edition_back, present: "edition = other", effect: [{leave: true}], was: btn_accord_edition_back}
  # Asked on entry (LaunchedEffect) and again from the banner's Re-check.
  - {id: recheck, present: form, effect: [{ask: yubikey}], was: btn_yubikey_recheck}
  # Browse opens the platform folder chooser, which fills the USB path field (see above).
  - {id: usb_browse, present: form, enabled: idle_call, reason: mobile.provision_holder_busy, effect: [], was: btn_provision_holder_usb_browse}
  # Provision: offered once the three gates hold and no call is running. The reason is the first gate's
  # sentence, the closest true key: it is wrong when only the key id or the folder is missing, and while
  # the call runs the button carries the progress instead. The code draws none (gap
  # submit-disabled-no-reason).
  - {id: submit, present: form, enabled: "ready and idle_call", reason: mobile.provision_holder_err_ack, effect: [{open: provision}], was: btn_provision_holder_submit}
  # On success: copy the key id to this device's clipboard, or start again (the fields keep their values).
  - {id: copy, present: "edition = one and outcome = minted", effect: [], was: btn_provision_holder_copy}
  - {id: again, present: "edition = one and outcome = minted", effect: [{set: {outcome: none}}], was: btn_provision_holder_again}
```

## 3. Contracts (who)

Verified against ciris-server 0.5.217. On v62 the accord routes here are
retired or re-implemented, with no 0.6 shape yet: 0.6: pending (CIRISServer,
O1). The rows stay because the client still calls them.

| value | endpoint | owner | state |
|---|---|---|---|
| provision a holder | `POST /v1/accord/provision-holder` | CIRISServer 0.5.217 `src/accord_provision.rs:3697` (handler `:203`); 0.7.5 `src/accord_provision.rs:565` (handler `:544-551`) | **live on 0.5.x**, loopback-only. **0.6: retired** — v0.7.5 answers 410 `accord.provision_holder_retired` (read from source); the form is not offered there (`AccordEditionGate`). An in-app v62 mint (on-device composite key + `holder_key_record_draft`) is open: CIRISServer, O1 |
| register the minted holder | `POST /v1/accord/holder` | CIRISServer `src/accord.rs:2600` | **retired on v62** (no registration; a bundle seats the record). On 0.5.x live, and this screen does not call it; it tells the person to ask the node owner |
| token presence before the POST | `GET /v1/accord/yubikey-status` | CIRISServer 0.5.217 `src/accord_provision.rs:3770`; 0.7.5 `:564` (handler `:67-69`, always 200) | **live, called** — `ProvisionAccordHolderViewModel.refreshYubiKeyStatus` on entry and on demand, drawn by the same `YubiKeyStatusBanner` the ceremony uses (`yubikey_status_banner`). The FIPS-approval acknowledgement stays a claim (CC 4.2.2.1); whether a token is plugged in is the node's answer |
| the written path + artifact names | **missing** — the node knows both and only LOGS them | CIRISServer | blocks §2.2's first bullet |
| the recorded custody class | on the wire here (`custody_attestation` → `custody_tier`) | CIRISClient | **rendered** — `txt_provision_holder_custody`; §2.2's second bullet |
| the node's own judgment of a SEATED holder's hardware | `GET /v1/trust-root` → `roots[].verdict.holders_hardware[]` `{key_id, class, layer_a, layer_b, refusal}` | CIRISServer `src/trust_root_api.rs:415` (verdict passed through verbatim, `:76-79`); shape CIRISPersist v48.0.0 `federation/trust_root.rs:372` | **live on this node's own machine, called** by the Accord card's trust-root detail (`row_trust_root_holder_<root>_<holder>`, CSD-067 §3), not by this screen — and only for holders the root's charter counts, so it answers "did my seat's hardware pass" after seating, never "what did I just mint". **Remote reach** `blocked_by: CIRISServer#652` |

**The response shape is established in the client:** the node returns
`json!({ "key_id", "holder_record", "custody_attestation" })`
(`src/accord_provision.rs:487-491`, returned `:506`, module doc `:23`) and
`AccordProvisionResponse` models all three (`models/federation/Accord.kt:221-228`).
What is genuinely absent is the USB path and the artifact filenames: the node has
them and writes them only to `tracing::info!`
(`src/accord_provision.rs:481-482`, `:503-504`). The precedent for the fix is one
route over — `AdmitNodeResponse` carries `saved_to` (`Accord.kt:245-246`). **Ask:
add `saved_to` / `artifacts[]` to `provision-holder`'s body.**

**The custody class needs no upstream change.** It arrives on this response
inside `custody_attestation`, minted with `CUSTODY_TIER_PORTABLE_2FA`
(`src/accord_custody.rs:134-141`; constant at `ciris-verify-core
accord_custody_attestation.rs:70`, envelope key `custody_tier` at `:235`), and
the screen reads it from there (§2.2). What is missing upstream is the same
fact on `GET /v1/accord-holders` — and that is CSD-067's row, not a second one.

**Where this identity goes after it is minted, on v62:** seated by a bundle
(the genesis or a later bundle that names its record); the custody gate runs at
seating. **OPEN — persist / CIRISServer (O7):** whether `holders_hardware`
keeps the Layer A / Layer B naming below on v62.

**On 0.5.x** (CSD-067 §3.1): registered
by the owner (`POST /v1/accord/holder`), seated by the genesis ceremony
(CSD-069) or a re-mint, and only then counted by `trust_root_valid` — Layer A
(the evidence parses and names an accepted class) and Layer B (the attestation chain walk
against the vendor root this node pins, `yubico_root_der`) per holder. That verdict is what turns this
flow's CC 4.2.2.1 *producer claim* into something the node checked, and it is
the first place the person could see it. It is loopback-only like the rest of
this flow, which here costs nothing: provisioning already needs the YubiKey on
the node's own host.

**`/v1/accord/yubikey-status` answers "is a token plugged in at all"**, in the
banner above the checkbox. The acknowledgement stays — CC 4.2.2.1 means
FIPS-approval remains a claim.

## 4. Flow (how)

Real tags only. Every tag on this screen is real, which is why this is the one
flow in this area that can be written today.

Land on `ProvisionAccordHolder` (More › rules, derived; §2). This is the
edition-1 (0.5.x) form; on a 0.6 node the flow asserts the edition note
instead (§2, §2.3).

```yaml
expect:
  state: empty
  visible: [txt_provision_holder_start, yubikey_status_banner,
            chk_provision_holder_fips, input_provision_holder_key_id,
            input_provision_holder_usb_path, input_provision_holder_pin,
            btn_provision_holder_usb_browse, btn_provision_holder_submit]
  absent:  [provision_holder_success, provision_holder_error, spinner_provision_holder]
```

Press `btn_provision_holder_submit` with nothing filled in — the button is
disabled, so nothing happens and no banner appears.

```yaml
expect:
  absent: [provision_holder_success, provision_holder_error]
```

Tick `chk_provision_holder_fips`, type a USB path, submit against a node with no
token:

```yaml
expect:
  state: error
  visible: [provision_holder_error]
  absent:  [provision_holder_success]
```

*Cannot yet assert:* the happy path — `provision_holder_success`,
`txt_provision_holder_key_id`, `txt_provision_holder_custody`,
`btn_provision_holder_copy`. It needs a physical FIPS YubiKey with a PIN and a
touch, which no platform runner has; §5 says so rather than mocking it.

**Stage.** Every tag is real and nothing in §3 is `unconfirmed`. The flow's
floor is `client: ">=0.5.224"`, and every tag it drives is a literal at
v0.5.224 (the custody row, copy button and token banner are not in it). It runs
on the matrix (§5), so the card is `testable`.

## 5. QA plan

**`testable`.** The flow (`testing/flows/csd-068-provision-accord-holder.yaml`, floor `>=0.5.224`) passed on all five legs in five-platform run 36775704425 (node v0.5.217) — Linux, macOS and Windows desktop, the Android emulator and the iOS simulator: the form with no banner, the disabled submit doing nothing, the FIPS acknowledgement and the two fields taking input, the no-token refusal landing on `provision_holder_error` and not on success, and back. What the run holds the client to: each of the three fields has an input sink; `txt_provision_holder_start` is drawn only in the start state, so a refused submit never shows error and empty at once; the submit's `testableClickable` carries the Button's `enabled`, so a `/click` on the disabled submit runs nothing (CIRISClient#69's shape; `testing/test_platform_automation_wiring.py` pins the mirror for every tag a flow clicks); and the disabled-submit step is `click_refused:`, which holds when the click is refused and fails if a handler runs — every platform answers a disabled control the same way (409, "is disabled").

**CSD/5 (§2.3): what is observed and what is read.** Observed: the edition note
in place of the form on a 0.6 node, and the form's tags absent beside it (this
flow). Read from source: every `where:` and branch of §2.3 (CIRISServer v0.5.217
for the form, v0.7.5 for the edition-2 answers). The confirm sheet, the "not
known" line and the token re-read after an unanswered call are the card's and not
the code's (gaps `provision-no-confirm`, `provision-outcome-by-text`).

**Platforms.** Desktop and Android in practice — the flow needs a USB path and a
physical token, and the iOS/browser corners have neither. The screen composes on
all five and the hop is derived on all five; only the ceremony itself is bounded.

**Acceptance — functional**
1. The provision action is unreachable until both gates are satisfied.
2. Failure states a reason a person can act on, not an HTTP status.
3. Success names the minted key and the single next step.
4. Success and failure are never the same rendering.

**Not tested here.**
* **The ceremony itself.** PIN entry, touch, AEAD wrap and the write to
  removable media all happen on the node against hardware. There is no
  `/touch-the-yubikey` endpoint and a mocked one would be testing the mock.
* **That the seed is unwrappable only by that token.** A cryptographic property
  of the node's wrap, asserted here nowhere.
* **Acceptance 3's second half** — the path and artifact names are not echoed
  (§2.2), so "the next step" is tested and "what you now hold" is not.
