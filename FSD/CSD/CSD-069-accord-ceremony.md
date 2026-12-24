# CSD-069 — Accord Genesis Ceremony (six keys, three humans, one artifact)

**CSD**: CSD-069 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.4) · **Origin**: the Locked Spec, wave 1
**Flow**: `testing/flows/drafts/csd-069-accord-ceremony.yaml` (floor `>=0.5.224`)

```yaml csd:stage
stage: building
owner: CIRISClient
```

**Code gaps.** Where this card and the client code disagree today, each proven against the tree by `packaging/check_csd_code_gaps.py`. Closing one means deleting its entry in the same commit.

```yaml csd:code_gaps
- id: family-envelope-ceremony
  card: 'obsolete on v62: no family envelope, no co-signed family, no assembled genesis'
  code: 'the client still calls genesis/envelope, genesis/assemble and family/cosign, for edition-1 nodes only; a v62 or unknown node gets the offline-ceremony note instead of the screen (AccordEditionGate)'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'v1/accord/(genesis/(envelope|assemble)|family/cosign)'
  blocked_on: 'O1, O2'
- id: provision-no-confirm
  card: 'a provision has the token sign the holder''s own key record, whose CC cell (key:record attest) is confirmed, so Provision opens a confirm sheet that states the key id and the USB folder, and the sheet''s confirm sends (section 2.4; provisional while the cell''s undo is gap)'
  code: 'btn_ceremony_provision calls viewModel.provisionCurrent() at the press; no sheet stands in front of it'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AccordCeremonyScreen.kt
  open_while: 'onClick = \{ viewModel\.provisionCurrent\(\) \}'
  decides: 'whether the YubiKey touch is itself the confirm (confirm: step): Eric / CIRISConstitution (the same question as CSD-068 provision-no-confirm)'
- id: assemble-no-confirm
  card: 'Assemble puts the founders'' genesis at the federation, which widens, so it opens a confirm sheet and the sheet''s confirm sends (section 2.4; the row''s family is provisional)'
  code: 'btn_ceremony_assemble calls viewModel.assemble() at the press; no sheet stands in front of it'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AccordCeremonyScreen.kt
  open_while: 'onClick = \{ viewModel\.assemble\(\) \}'
- id: ceremony-outcome-by-text
  card: 'a refusal is drawn as the node''s answer; a call that got no answer (a timeout, a 5xx, no connection) is drawn as not known, apart from a refusal, and something is read again (the token after a provision or a co-sign, the accord family after an assemble); the touch instruction is not left on screen once the call has ended'
  code: 'every exception of provision, co-sign and assemble goes through plainLanguageError, which picks an English sentence by matching substrings of the message (the 0.5.x node sends `{error}` with no id; a 403 from the owner gate is told "must run on the node''s own host"), into the one accord_ceremony_error line, and several of those sentences say "node" to the person; nothing is read again; while a provision runs its "Provisioning … TOUCH your YubiKey" instruction is the accord_ceremony_notice line, and a failed provision leaves it drawn beside the error; Assemble does not clear the last co-sign''s notice, so it stays beside a failed assemble'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/AccordCeremonyViewModel.kt
  open_while: 'private fun plainLanguageError\(msg: String\)'
- id: register-at-answer
  card: 'a write is sent at a press, with its own three outcomes drawn (CSD5.md section 4, L12 and the three outcomes); the blocks have no registration, because the screen has no press for it'
  code: 'provisionCurrent() sends POST /v1/accord/holder from the provision''s answer, swallows a refusal or no answer into the notice ("registration deferred to verify") and advances to the next slot either way'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/AccordCeremonyViewModel.kt
  open_while: 'apiClient\.registerAccordHolder\('
  blocked_on: 'O2'
- id: last-slot-twice
  card: 'one roster row per slot (L1): a slot provisioned is not provisioned again'
  code: 'after a failed or declined envelope the last slot''s form comes back; provisioning it again appends a second ProvisionedKey for the same slot, so row_ceremony_slot_<label> is drawn twice and the holder touches the token again'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/AccordCeremonyViewModel.kt
  open_while: '_provisioned\.value = _provisioned\.value \+ ProvisionedKey\(slot'
- id: spinner-tag-twice
  card: 'one progress line, drawn once (L1)'
  code: 'spinner_ceremony_step is drawn inside whichever button is busy; while the last co-sign runs with Assemble already offered, both the co-sign and the assemble buttons draw it, so the tag is on screen twice'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AccordCeremonyScreen.kt
  open_while: 'testable\("spinner_ceremony_step"\)'
- id: disabled-acts-pressable
  card: 'a disabled Provision, Co-sign or Assemble does nothing when pressed'
  code: 'each Button has enabled, but its testableClickable has none, and that modifier''s own clickable is then enabled (TestAutomation.kt), so a press, by pointer or through the automation tree, runs the handler; provisionCurrent() and cosignCurrent() then draw an English sentence in the error line ("Enter the holder''s name, a key ID, and the USB folder first.")'
  issue: 'CIRISClient#629'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AccordCeremonyScreen.kt
  open_while: 'testableClickable\("btn_ceremony_provision"\) \{ viewModel\.provisionCurrent\(\) \}'
- id: disabled-no-reason
  card: 'a disabled Provision, Co-sign or Assemble says why beside it (the keys named in section 2.4 acts: what is missing, or that a call is running)'
  code: 'each button greys out and draws no reason of its own; the insert note above the Provision button is drawn whatever the state, and Assemble, disabled only while a call runs, says nothing'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AccordCeremonyScreen.kt
  open_while: 'val canProvision = holderName\.isNotBlank\(\) && keyId\.isNotBlank\(\) && usbPath\.isNotBlank\(\) && !busy'
- id: ceremony-messages-english
  card: 'the step notices and the plain-language errors are localized by the screen, from a key plus the node''s detail (the shape ProvisionAccordHolderViewModel uses, CSD-068 section 2.2)'
  code: 'AccordCeremonyViewModel composes its notices and errors as English literals ("Provisioning A1… TOUCH your YubiKey…", the plainLanguageError sentences, "Couldn''t build the genesis envelope: …")'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/AccordCeremonyViewModel.kt
  open_while: 'TOUCH your YubiKey each time it'
- id: screen-english
  card: 'the touch prompt and the token banner say what they say in the person''s language, from the locale bundle'
  code: 'TouchYubiKeyPrompt draws "👆 Touch your YubiKey now" and its sentence as English literals; the token banner''s state, tries and Re-check are literals too (CSD-068 token-banner-english, the same composable)'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AccordCeremonyScreen.kt
  open_while: 'Touch your YubiKey now'
```

**Model.** What this card's writes put down, cited from CIRISConstitution's formal model (pinned in `packaging/model/`) and held to it by `packaging/check_csd_model.py`. Both rows are the 0.5.x screen's; on v62 the genesis is a bundle and there is no family row (§0).

```yaml csd:model
- act: 'key:record attest'
  roles: 'self'
  policy: 'cosigned'
  confirm: 'true'
- act: 'accord:* attest'
  roles: 'holder'
  policy: 'selfAct'
  confirm: 'true'
```

> **Obsolete on v62.** This card describes the pre-0.5.220 six-key
> family-envelope ceremony (`genesis/envelope`, `family/cosign`,
> `genesis/assemble`, `quorum:2/3`). On v62 every route and most claims below
> are retired; the corrections are inline, marked **v62**. Whether this card is
> rewritten as the v62 ceremony card (CEREMONY §3) or its number is retired with
> the ceremony living on CSD-067's `FinalGenesisSheet` is **OPEN (O2, Eric /
> CIRISClient)**. The stage and number are unchanged until that is decided.
> Audit: the CIRISServer session's trust-root edit list (2026-11-21), read
> against CIRISClient `4806bd5a`.

## 0. v62 (re-genesis) status

**Total re-genesis.** This edition begins a new mesh. Nothing of the earlier
mesh carries: its roots, bundles (v1–v4), holders A1/B1/C1, canonical records
and family rows give no standing here. A node upgrading to it deletes its
earlier store and starts before its genesis, and an earlier-form bundle offered
to it is refused as `earlier_form_object`. (CEREMONY intro and §4; CC 2.6.1.12;
persist `src/store/edition_upgrade.rs:257` `delete_earlier_store`;
`edition2/genesis.rs:1745`.)

**Counts.** The founding genesis is signed by **every holder (a first bundle,
version 1, no prev)** (constants.tsv `charter_change_threshold` row 24; CC
5.3.4; CEREMONY step 4). Every later act counts at **a strict majority of the
standing accord roster (2·yes > N; N is read from the holders of the bundle in
force)** (constants.tsv `root_conferral_threshold`
row 8, `accord_holder_count` row 6; CC 4.2.6). The two are never conflated, and
N and m are shown as numbers the node reports, never as a literal.

**What a v62 ceremony card would hold** (if O2 puts it here): the CEREMONY §3
steps 1–5 grid (each holder's own `key:record`; each seat's own record and
binding with signed `dial_hints`, offline; one sealed halt per holder; one voice
per holder over the bundle, `sub` = the bundle's `family_key_id`; the anchor);
halt coverage before publish; the recovery-key rules; the anchor (thumbprints,
then the object id); the draft checks (`check_key_record`,
`check_seat_binding`, `check_halt`, `check_genesis_offer`); and the final gate
(`import_offer_into_throwaway`). CSD-067 §4 *The v62 genesis ceremony* spells
these out with sources.

**OPEN, with who decides:** O1 every v62 route shape (CIRISServer 0.6 ceremony
crate); O2 which card hosts the v62 ceremony (Eric / CIRISClient); O9 which
screen mints a holder's recovery key (CIRISClient / CIRISServer).

## 1. Mission (why)

**The founders standing up a NEW mesh can walk one guided sequence — every key
provisioned and registered, the primaries co-signing the family envelope, the
genesis assembled — and come out holding an artifact they know they have to
keep.** Serves **Core Identity**: this is where a mesh's kill switch comes from,
and a mesh whose genesis was fumbled has a constitutional layer nobody can
operate.

**v62:** N holders (N read from the roster) each sign their own `key:record`; each seat
signs its own record and binding offline; each holder seals a halt; every holder
signs the bundle voice; the anchor is published. Spares are recovery keys,
committed and not provisioned as seats (CEREMONY §2, §3).

CC 4.2.3 says what is being made: the accord-holder triple **structurally IS an
entrenched `family`** with `consensus_protocol: "quorum:2/3"` and
`consensus_protocol_entrenched: true`. Entrenched means the ceremony's output is
not correctable in the ordinary way later — replacement runs an out-of-band
process. A wizard whose steps can be taken out of order, or whose done-state can
be reached without the artifact being saved, produces a mesh that is wrong
permanently.

**v62:** the genesis is the first `ceg-genesis-bundle/2`, version 1, no prev,
signed by every holder; later roster changes are later bundles at a strict
majority of the standing roster; a lost key is recovered by the holder's
recovery key alone. There is no family row and no `quorum:2/3` (CC 4.2.6,
5.3.4; constants rows 8, 24).

## 2. Surface (what)

```yaml csd:surface
surface: null                    # declared in EpistemicNav, placed in no circle
screen: AccordCeremony           # `object AccordCeremony : Screen()` — CIRISApp.kt:7424
flow_only: true                  # no sidebar row reaches it; the checker asserts that
entry: AccordScreen's `[+ New]` menu, enabled only when no accord family exists; and ConstitutionalScreen's `btn_open_accord_ceremony`
```

**The ceremony is the one card in safety-commons the checker cannot resolve,
and it is a NavSurface that was never placed** — unlike the pre-shell screens,
which never were surfaces. `accord-ceremony` is declared with an id, a label and
a `labelKey` (`EpistemicNav.kt:263`), routed in `CIRISApp.kt:4699-4716`, listed in
`FLOW_ONLY_SURFACES` (`EpistemicNav.kt:430-436`), and placed in **no** circle and
**no** instrument. `nav_map.build()` therefore has no entry for
`Screen.AccordCeremony`.

So this block declares `flow_only: true`, and the checker turns that into three
assertions rather than a skip: `Screen.AccordCeremony` must be declared in
`CIRISApp.kt`, it must **not** be sidebar-reachable, and `entry:` must say how a
person arrives, since no hop can. A flow-only screen that quietly gained a
placement fails with *"is sidebar-reachable … so it is not flow_only"*,
which is the right direction for this defect to break in.

**Not `screen_class:`.** `screen_class` is not a key `check_csd_v3.py` reads:
it would leave `screen` unset and **silently disable both reachability
checks**, the hole through which a CSD could claim Nodes is `Screen.Telemetry`
or a typo like `screeen:` could pass. An unknown key is a failure, not a no-op.

**It is reached by two clicks from inside other screens:**

* `AccordScreen`'s `[+ New]` menu (`found_accord`, `AccordScreen.kt:276-279`) →
  `onStartCeremony` (`CIRISApp.kt:4680`), offered only when no accord family
  exists yet;
* `ConstitutionalScreen`'s `btn_open_accord_ceremony`
  (`ConstitutionalScreen.kt:302-310`, drawn only on edition 1) → `CIRISApp.kt:5054`.

Both parents are under More › rules in the destinations shell (`ShellDestination.kt:64`,
which lists `Screen.AccordCeremony` beside them), so the ceremony is *in the right
place*; it simply has no row. Whether that should change is §2.3. On a node that is
not edition 1 the router draws the edition note in place of the screen
(`AccordEditionGate.offersInAppCeremony`, `CIRISApp.kt:4700-4705`).

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "accord:family"
    use: display-only
    type: string
    example: "humanity-accord"
    renders: "the done card's family line, the id read from the assembled genesis the node returned (family_key_id). v62: the accord is the bundle's lineage, not a family row; m is a strict majority of N, read from the roster, and moves with N"
    tag: txt_ceremony_family
  - ceg: "accord:holders"
    use: display-only
    type: "list[string]"
    example: ["wa-holder-1c4f", "wa-holder-9b02", "wa-holder-33da"]
    renders: "six slots — A1 A2 B1 B2 C1 C2 (0.5.x). v62: one slot per holder — its signing key (seated) and its recovery key (committed, not seated; distinct from every other holder's, never a signing key; CC 4.2.6 line 343, R-85d3e18)"
    tag: "row_ceremony_slot_${slot.label}"
  - ceg: "hardware_custody:{platform}"
    bind: {platform: yubikey_5_fips}
    use: display-only
    type: string
    example: "/media/usb-a1/mldsa"
    renders: "this slot's ML-DSA USB path — one volume per key, six volumes"
    tag: input_ceremony_usb_path
  - ceg: x_private:genesis_artifact
    use: display-only
    type: string
    example: "{\"family_key_id\":\"humanity-accord\",\"members\":[…]}"
    renders: "the assembled genesis, in mono (0.5.x). v62: the artifact is the set of statements (records, bindings, voices, plus the sealed halts kept until publication), identified by the bundle's object id; v62.0 has no bake (v62.1 forward work)"
    tag: accord_ceremony_genesis_json
  - ceg: x_private:ceremony_phase
    use: display-only
    type: "enum[intro,provision,cosign,done]"
    example: "cosign"
    renders: "which of the four phases the trio is in — one line above every phase, so a failed step (error banner, phase unchanged) and an unreached step (a later phase) are different renderings"
    tag: txt_ceremony_phase
```

`accord:*` is **reserved**, `accord_holder-only` at CC 3.4.1, so `display-only`
is enforced here as it is on CSD-067: this screen POSTs to loopback endpoints
and the re-inserted YubiKey signs. The app holds no keys through all six
provisions and all three co-signs.

```yaml csd:states
populated: {tag: accord_ceremony_success, renders: "DONE — the family (txt_ceremony_family), the genesis JSON, and the two ways to keep it"}
empty:     {tag: txt_ceremony_intro, renders: "what you need before you start: 6 FIPS YubiKeys, 6 USB keys, 3 humans in one room — and what you are about to entrench"}
loading:   {tag: spinner_ceremony_step, renders: "the current step's button carries the progress affordance; the token is waiting for a touch"}
error:     {tag: accord_ceremony_error, renders: "which step failed and why, in the error tone — and the phase line does NOT advance"}
```

**The four states are real and tagged.** The error banner is tagged
(`MessageCard(…, "accord_ceremony_error")`, `AccordCeremonyScreen.kt`), and
`txt_ceremony_phase` says which step the wizard is on, so a failed provision of
key B2 and an un-started one are different pixels: "failed" is *error banner +
phase unchanged* and "not reached" is *a later phase*, which a flow can tell
apart.

### 2.1 What the ceremony gets right

* **The slots are named and tagged.** `row_ceremony_slot_$label` gives A1…C2
  their own elements, so "which key are we on" is assertable per slot.
* **The artifact is on screen and tagged.** `accord_ceremony_genesis_json` puts
  the bake artifact in mono where the operator can see it, and
  `accord_ceremony_success` marks the done state.
* **Each phase has one button.** `btn_ceremony_provision` /
  `btn_ceremony_cosign` / `btn_ceremony_assemble` — three verbs, three phases,
  no way to assemble before cosigning.

### 2.2 Keeping the artifact, and what the intro states

* **The artifact can be kept.** `btn_ceremony_genesis_copy`
  puts the genesis on the clipboard; `btn_ceremony_genesis_save` writes it as
  `humanity_accord_genesis.json` to a chosen folder (`writeTextFile`, desktop);
  each says so in the notice banner. The done card also says, in words
  (`txt_ceremony_not_seed`), that this JSON is the entrenched family and NOT the
  portable seed other nodes adopt — §3's finding, put where the person is.
* **The correlated-failure geometry is stated.** `txt_ceremony_diversity`
  on the intro: three people who do not share a household or an employer,
  because a strict majority of the holders from one address is a quorum one
  door can reach — CC 4.2.3's *"the mitigant is diversifying the holder set"*,
  at the one moment it can land. CC 4.2.3 also requires one device per holder,
  judged by the leaf serial (`holder_device_shared`): a distinct token serial
  per holder. The same f9 attestation certificate over distinct device serials is
  valid.
* **`consensus_protocol_entrenched` is shown** (0.5.x). `txt_ceremony_entrenched`
  on the intro. **v62:** there is no family `quorum:2/3`; m is a strict majority
  of N, read from the roster, and moves with N (constants row 8). Replacing a
  seat is a later bundle at a strict majority of the standing roster.
* **Open:** `AccordCeremonyViewModel` composes its notices and plain-language
  errors as English literals, and the screen's touch prompt is one too (gaps
  `ceremony-messages-english`, `screen-english`). The fix is the key-plus-detail
  shape `ProvisionAccordHolderViewModel` uses (CSD-068 §2.2).

### 2.3 Should it be placed?

**No, and the reason is the reason it is offered conditionally.** The ceremony
is enabled from the Accord screen *only when no accord family exists yet*
(`found_accord`, `enabled = family == null`, `AccordScreen.kt:274-279`; the
sibling duty-conferral action is gated on the opposite predicate,
`:288-295`). A permanent row under More › rules would be a row that, on every
node that has already federated, opens a wizard for a thing that cannot be done
— which is the class of defect `nav_map`'s no-orphans rule exists to stop, in
the other direction.

**What should change is the CSD standard's reach, not the nav tree.** CSD/3 §2.0
assumes every surface has a derivable hop. A guided one-time ceremony reached
from a parent screen has a real, testable entry — two clicks from a placed
surface — and no way to say so. CSD-080 §5 asks for the same thing from the
other direction (a pre-shell screen with no surface at all), and the two asks
have one answer: **CIRISClient — give `csd:surface` a machine-readable `via:`
form (`via: {surface: accord, tag: mi_new_ceremony}`) so the runner can walk to
a flow-only screen through its parent instead of the flow encoding the hop**,
which `FSD/CSD_STANDARD.md` §5 forbids for exactly the reason it would drift.
Until then `entry:` is prose and this is the only CSD in safety-commons whose
§2 the checker does not read.

### 2.4 The screen as a function of its inputs (CSD/5)

The screen as built: the 0.5.x family-envelope ceremony on an edition-1 node, and
the edition note on every other node. Which mesh the node is on is `edition`, read
once from `GET /v1/federation/conformance` when the node URL is set (`"edition": 2`
is 0.6, no member is 0.5.x; never the version string) and handed to the router,
which draws this screen only for edition 1 (`AccordEditionGate.offersInAppCeremony`,
`CIRISApp.kt:4699-4716`) and `AccordEditionNoticeScreen` in its place otherwise.
CC's registry has no `edition` context key, so the blocks hold it as a local, as
CSD-067 §2.5 and CSD-068 §2.3 do. The surface id is the flow id `accord_ceremony`
(the NavSurface is `accord-ceremony` and is placed nowhere, §2).

**Reading the blocks.** On `other` only the edition note and its back are drawn.
On `one` the screen walks four phases: the intro until Begin; then the provision
form, one slot at a time, with the token banner above it; then, once the node has
built the family envelope, the co-sign form for the primaries; then, once the
genesis is assembled, the done card with the artifact and the two ways to keep it.
The phase line (`txt_ceremony_phase`) is drawn in every phase. Provision, co-sign
and assemble each run past the press (provision and co-sign wait for the YubiKey
touches), so each is a write in flight, and while any of them or the envelope is
out the fields and the three buttons are disabled and the busy button carries the
spinner. The blocks state what the screen does when it is right; where the Kotlin
does something else, an entry in `csd:code_gaps` (top of this file) says what it
does instead. Every node-side claim below is **read from source**: CIRISServer
v0.5.217 (read through `gh api …/contents/src/<file>?ref=v0.5.217`; the provision,
co-sign and envelope handlers are the same at v0.5.255, and assemble differs only
in two fields of the family row it entrenches) for edition 1, v0.7.5 for what the
routes answer on edition 2, which this screen never sends to. No flow has driven the
ceremony past its first slot (§5).

**Counting, and the app's own steps.** The view model counts the slots it has
provisioned and the co-signatures it holds. A count is not an input the registry
can hold, so the blocks keep only what the drawing needs: `keys` (none provisioned,
or some), and `signed` (`none`; `short`, fewer than the code asks before it offers
Assemble; `quorum`, enough to assemble and not yet every primary; `all`). How many
slots and primaries there are and how many co-signatures the code asks for are the
0.5.x code's (`AccordCeremonyViewModel.kt` `KEY_SLOTS`, `canAssemble`), not this
card's; on v62 the founding genesis is signed by every holder and every later act
counts at a strict majority of the standing roster, N read from the roster (§0;
`csd:model` above). Each turn the view model takes on its count at an answer is
written as an act of the app, drawn by no control (as CSD-005 writes `load` and
CSD-068 `edition_probed_other`): `roster_full` is the last slot's answer, on which
the view model asks the node to build the envelope; `count_short`, `count_quorum`
and `count_all` are the view model adding a co-signature it was handed (`tally`
is the instant between the answer and the count). The blocks let the envelope be
asked after any provisioned slot and let a count stay `short` or `quorum` across a
co-signature: that is more than the code does, never less.

**The rows and their confirms.** Provision has the holder's token sign the
holder's own key record: the act `csd:model` binds as `key:record` attest, signed
by `self`, confirmed by the model's cell; the cell's `undo` is `gap`, so the
confirm is provisional, and whether the YubiKey touch is itself the confirm is
**OPEN — Eric / CIRISConstitution**, the same question as CSD-068 §2.3. The blocks
put a sheet in front of it; the Kotlin sends at the button (gap
`provision-no-confirm`). The co-sign has a primary's token sign the family
envelope and hands the signature back to the app; the node keeps nothing
(0.5.217 `src/accord_provision.rs:512-631`), so it is `row: null` and one step:
nothing is on any node until Assemble. Assemble puts the founders' genesis down:
a node-authored attestation of kind `accord_family_genesis` at the federation
scope, carrying the founders' signatures, and the entrenched family row where none
is seeded (0.5.217 `src/accord.rs:866-1045`). The pinned registry has no family for
that 0.5.x row; the nearest is the accord's own reserved family `accord:*` (a real
registry row, CC 3.1.1, with its own `attest` cell, signed by holders, which widens
at the federation and is confirmed). That mapping is **provisional**: `accord:*`
closes its leaves and none of them is a genesis, and the 0.5.x row is signed by the
node (`emit_attestation_self`, `:988`) with the founders' co-signatures in its body,
where the cell's signer is a holder. The question is CIRISConstitution's, but on v62 the row is
gone (a genesis bundle, no family row, CC 4.2.6), so it matters only while
edition 1 is served. The Kotlin sends Assemble at the button (gap
`assemble-no-confirm`). The registration the view model chains onto each
provision's answer is not in the blocks, because the screen has no press for it
(gap `register-at-answer`).

**What the blocks leave out.** (a) What is drawn from a write's answer beyond done,
refused or unanswered: the slot labels and holder names in the roster rows, the
family id and the genesis JSON on the done card (`CSD5.md` §6 item 2). (b) The
token banner's lines beyond its state (tries, the host-library warning, the hint)
and the untagged touch prompt. (c) The copy and save buttons' notices (a failed
save is drawn in the error line, `accord_ceremony_error`, on the done card), and the
platform folder chooser Save opens: what this device does with the artifact is not
a node's answer. (d) The view model lives as long as the app (`CIRISApp.kt:1712`):
leaving mid-ceremony and coming back resumes the phase; the blocks end the run at
back. (e) The shell: inside the destinations shell the screen's own back is not
drawn and the shell's `btn_nav_back` stands for it. (f) The token banner is
`YubiKeyStatusBanner` in this card's file, drawn on CSD-068's screen too; its tags
are claimed here (`token`, `token_reason`, `recheck`), and CSD-068 models the same
banner under its own derived tags. (g) The edition note and its back are drawn by
`AccordScreen.kt`, whose tags CSD-068 claims (`note_accord_edition_screen`,
`btn_accord_edition_back`); this card does not name that file, so its `edition_note`
and `edition_back` derive tags with no `was:`.

```yaml csd:inputs
context: []
local:
  # Which mesh the node is on. The app reads GET /v1/federation/conformance once, when the node URL is
  # set, and its router draws this screen (edition 1) or the edition note (anything else) before the
  # screen is drawn (CIRISApp.kt:4699-4716; AccordEditionGate.offersInAppCeremony). CC's registry has no
  # `edition` context key, so it is a local the probe act below sets, as on CSD-067 and CSD-068.
  edition:     {type: enum, values: [one, other]}
  # Begin pressed: the view model's phase leaves INTRO (AccordCeremonyViewModel.begin).
  begun:       {type: bool}
  # Whether any slot is provisioned (the view model's `provisioned` list; see "Counting" above).
  keys:        {type: enum, values: [none, some]}
  # The current slot's holder name, key id, ML-DSA USB folder and optional PIV PIN. Cleared when the
  # slot is provisioned (clearPerKeyInput); kept on a failure.
  holder_name: {type: text, lives_while: in_provision}
  key_id:      {type: text, lives_while: in_provision}
  usb_path:    {type: text, lives_while: in_provision}
  pin:         {type: text, lives_while: in_provision}
  # The current primary's USB folder and PIN for its co-sign; cleared when it has co-signed.
  cosign_usb:  {type: text, lives_while: "in_cosign and signed != all"}
  cosign_pin:  {type: text, lives_while: "in_cosign and signed != all"}
  # The co-signatures the view model holds (see "Counting" above), and the instant before it counts one.
  signed:      {type: enum, values: [none, short, quorum, all]}
  tally:       {type: bool}
  # The genesis was assembled: the view model's phase is DONE and the artifact is held.
  assembled:   {type: bool}
  # The last write's ending, when it did not succeed. `declined` is the node's no: the only node this
  # screen sends to (0.5.x) answers `{error: "<sentence>"}` with no id (0.5.217 src/accord.rs:294-296,
  # src/accord_provision.rs:194-196), so it is not named `refused` and nothing is keyed on it (as CSD-068
  # §2.3). `unknown` is no answer: a timeout, no connection, or a 5xx (CSD5.md §4, L3).
  outcome:     {type: enum, values: [none, declined, unknown]}
  # A step succeeded and the view model says so (accord_ceremony_notice). Cleared at the next press.
  notice:      {type: bool}
reads:
  # GET /v1/accord/yubikey-status, loopback-only, on both editions: 0.5.217 src/accord_provision.rs:3769-3771
  # (handler :896-897, behind the loopback layer, src/compose.rs:1553-1555); 0.7.5 src/accord_provision.rs:564
  # (handler :67-69, behind the loopback layer, src/compose.rs:1518-1519). The handler always answers 200:
  # `{detected: false, ready: false, hint}` when ykman cannot run or sees no PIV token (0.7.5 :73-95);
  # `{detected: true, ..., ready}` otherwise, ready iff FIPS, a slot-9c key and its certificate, and a host
  # PKCS#11 module not known to be too old (:160-163). Asked when the provision phase opens (the
  # LaunchedEffect in ProvisionPhase) and from Re-check. The client asks this device's own node
  # (CIRISApiClient.LOCAL_NODE_URL); a bare 404 would be drawn as "this device does not report YubiKey
  # status", and both editions serve the route, so no node this screen opens on sends one.
  yubikey:
    of: []
    via: {verb: GET, path: /v1/accord/yubikey-status}
    carries:
      token: {type: enum, values: [absent, detected, ready]}
  # POST /v1/accord/genesis/envelope, owner-gated, edition 1 only. It builds the family envelope over the
  # primaries' key ids and returns it; it signs and stores nothing (0.5.217 src/accord.rs:823-847, route
  # :2619-2622), so it is a question, not a write. 200 `{envelope}` is `built`. `declined`: 401 with no
  # bearer or a stale session, 403 a session that is not the owner (require_owner, :467-494), 400 a body
  # it cannot read (:831-834): each `{error: "<sentence>"}`, no id. A 503 (store) is no answer. Not
  # served on 0.7.5 (not in routes.tsv; the AI assistant has no router under /v1/accord either): a bare
  # 404, which this screen never meets because it is not drawn there. 0.6: pending (CIRISServer, O1).
  envelope:
    of: []
    via: {verb: POST, path: /v1/accord/genesis/envelope}
    carries:
      answer: {type: enum, values: [built, declined]}
  # GET /v1/accord/family: the entrenched accord family (0.5.217 src/accord.rs:1054). Asked again after an
  # assemble that got no answer. It cannot settle that question on 0.5.217, whose persist seeds the family
  # row at boot (src/accord.rs:994-1003), and this screen does not ask it today (gap
  # ceremony-outcome-by-text); the not-known line is what the person sees.
  family:
    of: []
    via: {verb: GET, path: /v1/accord/family}
writes:
  # POST /v1/accord/provision-holder, loopback-only, not owner-gated. Edition 1 only.
  # 0.5.217 src/accord_provision.rs:203-221 (route :3696-3699): 400 `{error}` for an empty key id or USB
  # path (:210-219), a USB path that is not a directory or not writable (:269-288) and a token that cannot
  # be opened or attested (:338-431): `declined`. 500 `{error: "provision portable holder: ..."}` when the mint fails
  # (:458-463) and 501 without the pkcs11 feature (:869-876) are 5xx, held as no answer (`unknown`). 200
  # `{key_id, holder_record, custody_attestation}` (:488-492, :508) after writing the record to the CEG
  # outbox (:473-506); nothing is seated. 0.7.5: 410 `accord.provision_holder_retired`
  # (src/accord_provision.rs:544-551, :565), never sent: the screen is not drawn there.
  # The row: the holder's self-signed key record, signed by the token (CC cell key:record attest:
  # confirm always). PROVISIONAL: the cell's `undo` is `gap`; whether the touch is the confirm is open
  # (Eric / CIRISConstitution). The holder name is kept on this device for the roster rows and not sent.
  provision:
    via: {verb: POST, path: /v1/accord/provision-holder}
    sends: [key_id, usb_path, pin]
    row: {family: "key:record", verb: attest, scope: self}
    entered_at: self
    confirm: true
    in_flight: true
  # POST /v1/accord/family/cosign, loopback-only, not owner-gated. Edition 1 only. 0.5.217
  # src/accord_provision.rs:230-257 (route :3700-3703): 400 `{error}` for an empty key id or USB path or an
  # envelope that is not an object, and (:525-584) a USB path that is not a directory or a token or ML-DSA
  # half that cannot be opened: `declined`. 500 when the identity, the co-signature or the member cannot be
  # made (:589-621) and 501 without pkcs11 (:879-885): no answer. 200 `{key_id, signature, member}` (:623-631).
  # The node keeps nothing: the signature is handed to the app for Assemble, so the write puts no row
  # and takes one step. 0.7.5: 501 `accord.family_cosign_awaits_persist` (src/accord_provision.rs:568-572,
  # src/not_in_0_6.rs:24-30), never sent. The primary's key id and the envelope ride along from what the
  # screen already holds.
  cosign:
    via: {verb: POST, path: /v1/accord/family/cosign}
    sends: [cosign_usb, cosign_pin]
    row: null
    confirm: false
    in_flight: true
  # POST /v1/accord/genesis/assemble, owner-gated. Edition 1 only. 0.5.217 src/accord.rs:866-1045 (route
  # :2623-2626): 401/403 (require_owner), 400 a body it cannot read, 409 a short, duplicate or non-founder
  # quorum (:887), a member that is not a registered, custody-verified holder (:953-963) or a family that
  # cannot be entrenched (:1023-1028): `declined`. 500/503 (store, attestation): no answer. 200
  # `{family_key_id, entrenched, consensus_protocol, genesis}` (:1035-1044), after saving the genesis to
  # the CEG outbox as humanity_accord_genesis.json (:893-912), recording it as a node-authored
  # `accord_family_genesis` attestation at the federation scope (:979-993) and entrenching the family row
  # where none is seeded (:1004-1030). Not served on 0.7.5 (bare 404, never sent).
  # The row: nearest family `accord:*` attest at the federation, entered on a screen of no circle (self):
  # it widens, so confirmed. PROVISIONAL: the 0.5.x row has no family of its own in the pinned registry
  # (see above).
  assemble:
    via: {verb: POST, path: /v1/accord/genesis/assemble}
    sends: []
    row: {family: "accord:*", verb: attest, scope: federation}
    entered_at: self
    confirm: true
    in_flight: true
defs:
  in_intro:     "edition = one and not begun"
  built:        "envelope = ok and envelope.answer = built"
  in_provision: "edition = one and begun and not built and not assembled"
  in_cosign:    "edition = one and built and not assembled"
  in_done:      "edition = one and assembled"
  # No call is out: the view model's `busy`.
  idle:         "provision != pending and cosign != pending and assemble != pending and envelope != pending"
  # canProvision without busy: a holder name, a key id and a USB folder.
  ready:        "holder_name != blank and key_id != blank and usb_path != blank"
  enough:       "signed in [quorum, all]"
  envelope_bad: "envelope = failed or (envelope = ok and envelope.answer = declined)"
```

```yaml csd:view
flow: accord_ceremony
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AccordCeremonyScreen.kt
instances:
  # Off edition 1 the router draws AccordEditionNoticeScreen (AccordScreen.kt) in place of this screen
  # (see (g) above: the Kotlin tag is CSD-068's).
  - {id: edition_note, primitive: FieldRow, present: "edition = other"}
  # Which phase the ceremony is in: one line, in every phase.
  - {id: phase, primitive: FieldRow, present: "edition = one", was: txt_ceremony_phase}
  # A step succeeded (a slot provisioned, the envelope built, a primary co-signed). Not after Assemble: the
  # view model draws the answer's `message`, which the 0.5.x node does not send (src/accord.rs:1035-1044),
  # so the line is cleared and the done card is the success.
  - {id: notice, primitive: FieldRow, present: "edition = one and notice", was: accord_ceremony_notice}
  # The node said no to the last write (a sentence, no id), or the envelope could not be had.
  # A failed or declined envelope is drawn until the next provision is pressed (the code clears the error
  # at the press; the envelope itself is let go when that provision succeeds).
  - {id: error, primitive: FieldRow, present: "edition = one and (outcome = declined or (in_provision and envelope_bad and outcome = none and provision != pending))", was: accord_ceremony_error}
  # No answer came to the last write: whether it landed is not known. The code draws this as the error
  # line above (gap ceremony-outcome-by-text).
  - {id: not_known, primitive: FieldRow, present: "edition = one and outcome = unknown"}
  # The intro: what you need, what this entrenches, and who the holders should be.
  - {id: intro, primitive: FieldRow, present: in_intro, was: txt_ceremony_intro}
  - {id: entrenched, primitive: FieldRow, present: in_intro, was: txt_ceremony_entrenched}
  - {id: diversity, primitive: FieldRow, present: in_intro, was: txt_ceremony_diversity}
  # The token banner (YubiKeyStatusBanner), in the provision phase. Its root tag carries the state as its
  # value; the Kotlin draws the banner's surface and its state line under two tags.
  - id: token
    primitive: StateBlock
    of: yubikey
    present: in_provision
    # Begin asks the token as the phase opens, so the banner is never drawn unasked here.
    states:
      loading:   "yubikey = pending"
      error:     "yubikey = failed"
      empty:     "yubikey = ok and yubikey.token = absent"
      populated: "yubikey = ok and yubikey.token in [detected, ready]"
    was: [yubikey_status_banner, yubikey_status_state]
    was_why: "the banner's surface and its state line are one StateBlock: the root tag carries the state as its value"
  # Why the probe failed: the failure's detail, the exception's message (the code skips a blank one).
  - {id: token_reason, primitive: FieldRow, present: "in_provision and yubikey = failed", was: txt_yubikey_probe_reason}
  # The roster so far: one row per provisioned slot in the provision phase, one per primary in the
  # co-sign phase (SlotRow).
  - {id: slot, primitive: ItemRow, per: slot, present: "keys = some and (in_provision or in_cosign)", was: "row_ceremony_slot_$label"}
  # The current slot's form. Each field is disabled while a call is out.
  - {id: holder_name, primitive: Field, var: holder_name, present: in_provision, enabled: idle, was: input_ceremony_holder_name}
  - {id: key_id, primitive: Field, var: key_id, present: in_provision, enabled: idle, was: input_ceremony_key_id}
  - {id: usb_path, primitive: Field, var: usb_path, present: in_provision, enabled: idle, was: input_ceremony_usb_path}
  - {id: pin, primitive: Field, var: pin, present: in_provision, enabled: idle, was: input_ceremony_pin}
  # The current primary's co-sign form, until every primary has co-signed.
  - {id: cosign_usb, primitive: Field, var: cosign_usb, present: "in_cosign and signed != all", enabled: idle, was: input_ceremony_cosign_usb}
  - {id: cosign_pin, primitive: Field, var: cosign_pin, present: "in_cosign and signed != all", enabled: idle, was: input_ceremony_cosign_pin}
  # The spinner inside the busy button (and the touch prompt beside it while a token waits).
  - {id: progress, primitive: FieldRow, present: "edition = one and not idle", was: spinner_ceremony_step}
  # The provision confirm: what is sent, before the token is asked to sign. The PIN is sent from its
  # masked field and not echoed. Not drawn by the code (gap provision-no-confirm).
  - id: provision
    primitive: ConfirmSheet
    while: "in_provision and ready and idle"
    shows: [key_id, usb_path]
    confirm:
      - set: {outcome: none, notice: false}
      - issue: provision
        on_ok:      [{set: {keys: some, notice: true, holder_name: blank, key_id: blank, usb_path: blank, pin: blank}}, {drop: [envelope]}]
        on_refused: [{set: {outcome: declined}}]
        on_fail:    [{set: {outcome: unknown}}, {ask: yubikey}]
    cancel: []
  # The assemble confirm. It sends nothing the person typed: the envelope and the co-signatures the screen
  # holds. Not drawn by the code (gap assemble-no-confirm).
  - id: assemble
    primitive: ConfirmSheet
    while: "in_cosign and enough and idle and not tally"
    shows: []
    confirm:
      - set: {outcome: none, notice: false}
      - issue: assemble
        on_ok:      [{set: {assembled: true, notice: false}}]
        on_refused: [{set: {outcome: declined}}]
        on_fail:    [{set: {outcome: unknown}}, {ask: family}]
    cancel: []
  # The done card: the family the genesis names, the genesis itself, and that it is not the seed.
  - {id: success, primitive: CardShell, present: in_done, was: accord_ceremony_success}
  - {id: family_line, primitive: FieldRow, present: in_done, was: txt_ceremony_family}
  - {id: genesis, primitive: FieldRow, present: in_done, was: accord_ceremony_genesis_json}
  - {id: not_seed, primitive: FieldRow, present: in_done, was: txt_ceremony_not_seed}
```

```yaml csd:acts
acts:
  # The app hands the screen the edition it probed when the node URL was set, before anything is asked.
  # A node it reads as edition one is the starting state; this is the other.
  - id: edition_probed_other
    present: "edition = one and not begun and yubikey = idle"
    effect: [{set: {edition: other}}]
  # The screen's own back, on every phase, and the edition note's.
  - {id: back, present: "edition = one", effect: [{leave: true}]}
  - {id: edition_back, present: "edition = other", effect: [{leave: true}]}
  # Begin: the provision phase opens, and asks the token (the LaunchedEffect).
  - {id: begin, present: in_intro, effect: [{set: {begun: true, outcome: none, notice: false}}, {ask: yubikey}]}
  # Re-check, on the token banner.
  - {id: recheck, present: in_provision, effect: [{ask: yubikey}], was: btn_yubikey_recheck}
  # Provision the current slot: offered once its holder name, key id and USB folder are filled and no
  # call is out. The reason is the note the screen draws above the button, the closest true key: it names
  # neither the holder name nor the key id, nor a running call (gap disabled-no-reason).
  - {id: provision_open, present: in_provision, enabled: "ready and idle", reason: mobile.accord_ceremony_insert_note, effect: [{open: provision}], was: btn_ceremony_provision}
  # The app's step at the last slot's answer: it asks the node to build the envelope (see "Counting").
  # A failed or declined envelope is asked again only after another provision (gap last-slot-twice).
  - id: roster_full
    present: "in_provision and keys = some and envelope = idle and idle"
    effect: [{ask: envelope}]
  # Co-sign as the current primary: one step, no row (see above). The reason is CSD-068's sentence for a
  # missing USB folder, the closest true key; this screen draws none, and it is wrong while a call runs
  # (gap disabled-no-reason).
  - id: cosign
    present: "in_cosign and signed != all and not tally"
    enabled: "cosign_usb != blank and idle"
    reason: mobile.provision_holder_err_usb
    effect:
      - set: {outcome: none, notice: false}
      - issue: cosign
        on_ok:      [{set: {tally: true, notice: true, cosign_usb: blank, cosign_pin: blank}}]
        on_refused: [{set: {outcome: declined}}]
        # The co-sign puts nothing on the node, so nothing it wrote can be read back; the token is asked
        # again (is it still there), and the not-known line is what the person sees: the banner is drawn
        # in the provision phase only.
        on_fail:    [{set: {outcome: unknown}}, {ask: yubikey}]
    was: btn_ceremony_cosign
  # The view model counts the co-signature it was handed (see "Counting").
  - {id: count_short, present: "in_cosign and tally and signed in [none, short]", effect: [{set: {signed: short, tally: false}}]}
  - {id: count_quorum, present: "in_cosign and tally and signed in [short, quorum]", effect: [{set: {signed: quorum, tally: false}}]}
  - {id: count_all, present: "in_cosign and tally and signed = quorum", effect: [{set: {signed: all, tally: false}}]}
  # Assemble: offered once enough co-signatures are held; disabled only while a call is out. The reason
  # "Cosigning…" is true while the last co-sign runs and wrong while the assemble itself does; no key
  # says the latter (gap disabled-no-reason).
  - {id: assemble_open, present: "in_cosign and enough", enabled: "idle and not tally", reason: mobile.accord_ceremony_cosigning, effect: [{open: assemble}], was: btn_ceremony_assemble}
  # Keep the artifact: copy it to this device's clipboard, or save it to a folder this device picks.
  - {id: genesis_copy, present: in_done, effect: [], was: btn_ceremony_genesis_copy}
  - {id: genesis_save, present: in_done, effect: [], was: btn_ceremony_genesis_save}
```

## 3. Contracts (who)

Verified against ciris-server 0.5.217. **v62:** every row below except
`yubikey-status` and `/v1/trust-root*` is retired; the rows stay because the
client code still calls them (`check_csd_routes.py`). Shapes on v62 are
**0.6: pending (CIRISServer)** (O1). What each ceremony route answers on
CIRISServer **v0.7.5** (read from source, `python/ciris_server/routes.tsv` and
`src/`) is in its row; the screen sends none of them to an edition-2 node
(`AccordEditionGate`), and §2.4 cites each 0.5.217 answer.

| value | endpoint | owner | state |
|---|---|---|---|
| is a token present | `GET /v1/accord/yubikey-status` | CIRISServer `src/accord_provision.rs:3770` | **live**; v62: kept (host probe). **v0.7.5: served**, `src/accord_provision.rs:564` (handler `:67-69`, always 200), loopback-only |
| provision a slot | `POST /v1/accord/provision-holder` | `src/accord_provision.rs:3697` | **live** on 0.5.x, loopback-only. **v0.7.5: retired**, 410 `accord.provision_holder_retired`, "holders are seated by the genesis ceremony" (`src/accord_provision.rs:544-551`, `:565`). Whether an in-app v62 mint (an on-device composite key + `holder_key_record_draft`) comes back is open: CIRISServer, O1 |
| register the minted key | `POST /v1/accord/holder` | `src/accord.rs:2600` | **v62: retired** — a holder is seated only by a bundle that names its record; there is no registration. **live** on 0.5.x. **v0.7.5: not served** (not in `routes.tsv`; a bare 404, and the AI assistant has no router under `/v1/accord`) |
| the family envelope | `POST /v1/accord/genesis/envelope` | `src/accord.rs:2621` | **v62: retired.** **live** on 0.5.x. **v0.7.5: not served** (bare 404) |
| a primary's co-sign | `POST /v1/accord/family/cosign` | `src/accord_provision.rs:3701` | **v62: retired.** **live** on 0.5.x. **v0.7.5: mounted to refuse**, 501 `accord.family_cosign_awaits_persist` (`src/accord_provision.rs:568-572`, `src/not_in_0_6.rs:24-30`); its sentence speaks of "a household", not the accord — CIRISServer's wording to correct |
| assemble the genesis | `POST /v1/accord/genesis/assemble` | `src/accord.rs:2625` | **v62: retired.** The ceremony's output IS the portable genesis (statements + object id), imported by `Engine::put_genesis_bundle(statements, anchor)` (P-CER header). **live** on 0.5.x. **v0.7.5: not served** (bare 404) |
| did this node end up rooted | `GET /v1/trust-root` → `posture` (`entrenched` / `pre_genesis` + the missing `leg`) and `banner` | `src/trust_root_api.rs:415`, `:55-66` | **v62:** kept and re-implemented; shape **0.6: pending (CIRISServer)** (CSD-105). **live on this node's own machine, called** from the Accord card's trust-root detail (`txt_trust_posture_state`, CSD-067 §3), not from this ceremony; **remote reach** `blocked_by: CIRISServer#652` |
| adopt the ceremony's output on another node | `POST /v1/trust-root/import` | `src/trust_root_api.rs:416` | **v62:** kept; the import is statements + an anchor; shape **0.6: pending (CIRISServer)** (CSD-105). **live, and it does NOT take this ceremony's artifact** — see below |
| change the family after genesis — build the quorum envelope | `POST /v1/accord/family/change/envelope` | `src/accord.rs:2637` | **v62: retired** with the family rows. live, **not called, and cannot succeed for this family**: it hardcodes `humanity-accord` (`:2151`) while supersede refuses that id — CIRISServer#682 |
| replace the family | `POST /v1/accord/family/supersede` | `src/accord.rs:2641` | **v62: retired** with the family rows; a seat changes by a later bundle. live, **not called**: always refuses `humanity-accord` by design (`:2306-2315`); its refusal names a route that does not exist — CIRISServer#682. The accord changes seats by re-running the ceremony and re-minting the seed (CSD-067 §3.1). `GET /v1/accord/family/history` (`:2645`) is read on the Accord card |

**v62:** the paragraph below is 0.5.x history. On v62 the ceremony's output
IS the portable genesis (statements + object id), and there is no separate
re-mint (P-CER header).

**This ceremony's artifact is not the portable seed.** `genesis/assemble`
returns and saves the founder-signed family genesis `SignedCegObject`
(`src/accord.rs:890-912`, written to the CEG outbox as
`humanity_accord_genesis.json`, the thing verify bakes). `POST
/v1/trust-root/import` takes a `GenesisBundle` — charter, conferral, serve
nodes, authorizations (CIRISPersist v48.0.0 `genesis/bundle.rs:121-130`) — and
refuses anything else as `trust_root.bad_bundle` (`src/trust_root_api.rs:244-253`).
CC 3.2 T5 says the same thing normatively: the bundle is the **only** genesis
artifact and *"a bare record list is not a seed and MUST fail to parse"*
(`part_3_the_namespace.md`, trust-root operational semantics). The portable
seed is minted by the re-mint on the Accord card (`genesis/{propose,cosign}`,
`src/accord_provision.rs:3744,3748`, saved as `mesh-genesis.json`), which reads
this ceremony's roster. So the done state should not tell anyone this JSON is
what other nodes attach; it is the entrenched family, and attaching happens one
step later (CSD-067 §3.1).

**Two doors on `POST /v1/accord/provision-holder`, by design.** The route
checker reports this screen and `ProvisionAccordHolder` (CSD-068) as a
duplicate mutation; the ratchet carries it and both CSDs say why it stays. This
ceremony provisions six keys in sequence for three founders of a NEW mesh,
registers each (`POST /v1/accord/holder`, which CSD-068's screen never calls),
then co-signs the envelope and assembles the genesis. CSD-068's screen
provisions ONE identity for a person joining an accord that already exists and
hands them a next step that is the node owner's. Same route, same touch,
different mission and done state: a one-key form should not carry a six-key
sequencer, and a person who needs a seat should not walk a genesis wizard that
is only offered when no family exists.

**On 0.5.x every route this ceremony needs is live; on v62 none of the
ceremony routes is** (above). The two amendment rows cannot succeed for the accord family (CIRISServer#682);
on v62 the accord's seats change by a later bundle. `admit-node`
and `announce` are called from the Accord screen and cited in CSD-067 §3. This
card's gaps are client-side and listed in `csd:code_gaps` at the top; the
surface the checker cannot resolve is §2.3.

## 4. Flow (how)

Real tags only.

Reached from `Accord` on a node with no family: open `btn_accord_new`, take the
ceremony action. *The runner cannot walk this hop* — there is no derived chain
(§2), so a flow would have to encode the two clicks, which
`FSD/CSD_STANDARD.md` §5 forbids. This is the concrete cost of the gap.

Once on the screen:

```yaml
expect:
  state: empty
  visible: [txt_ceremony_phase, txt_ceremony_intro, txt_ceremony_entrenched,
            txt_ceremony_diversity, btn_accord_ceremony_begin, btn_accord_ceremony_back]
  text:
    txt_ceremony_phase: "Before you begin"
```

Begin → the provision phase, slot A1:

```yaml
expect:
  visible: [input_ceremony_holder_name, input_ceremony_key_id,
            input_ceremony_usb_path, input_ceremony_pin, btn_ceremony_provision]
  text:
    txt_ceremony_phase: "Provisioning the six keys"
  absent: [accord_ceremony_error]
```

Provision A1 against a node with no token — the step fails in words and the
sequence does not advance:

```yaml
expect:
  state: error
  visible: [accord_ceremony_error]
  text:
    txt_ceremony_phase: "Provisioning the six keys"
  count: {of: "row_ceremony_slot_*", eq: 0}
```

*Cannot yet assert:* which slot is current — the slot chip is untagged.

Done, against a completed ceremony:

```yaml
expect:
  state: populated
  visible: [accord_ceremony_success, txt_ceremony_family, accord_ceremony_genesis_json,
            btn_ceremony_genesis_copy, btn_ceremony_genesis_save, txt_ceremony_not_seed]
  text:
    txt_ceremony_phase: "Done — the genesis is assembled"
```

**`remint_done_family` / `remint_done_holders` are not on this screen.** They
are tags of the Accord card's re-mint sheet
(`AccordScreen.kt`, `RemintTrustRootSheet`), a different ceremony with a
different artifact: this one entrenches the family, the re-mint mints the
portable seed. They are asserted in CSD-067 §4, where the tags live. This
screen's own family line is `txt_ceremony_family` on the done card (§2,
`accord:family`).

## 5. QA plan

Spec complete and flow written (`testing/flows/drafts/csd-069-accord-ceremony.yaml`, floor `>=0.5.224`); it becomes `testable` when it runs on the matrix. **It stays in `drafts/`:** `Screen.AccordCeremony` is flow-only — `nav_map` derives no hop to it, so the runner only waits for it after sign-in lands on Contacts, and the flow would be `cannot-start` (red) on every leg. To promote it, start on Accord (which has a hop) and open the ceremony from there.

**CSD/5 (§2.4): what is observed and what is read.** Nothing in §2.4 has been
observed on a node: the draft flow has not run, and no run has reached this
screen. Every `where:`, answer and branch there is **read from source**
(CIRISServer v0.5.217 for the edition-1 answers, v0.7.5 for what edition 2 would
answer). The two confirm sheets, the "not known" line and the re-reads after an
unanswered call are the card's and not the code's (gaps `provision-no-confirm`,
`assemble-no-confirm`, `ceremony-outcome-by-text`). The draft flow drives tags the
blocks rename (§2.4, `check_csd5.py --tags CSD-069`); it lands with that rename.

**Platforms.** Desktop in practice. Six FIPS YubiKeys and six USB volumes, each
re-inserted, are not a thing any platform runner has; the screen composes on all
five and the ceremony runs on one.

**Acceptance — functional**
1. The sequence cannot be taken out of order.
2. A failed step is visibly a failed step and does not advance.
3. The genesis artifact is on screen and the person is told to keep it.
4. The ceremony is offered only where it can be completed.

**Not tested here.**
* **The v62 ceremony.** It has no 0.6 routes and no card yet (O2).
* **Six provisions and three co-signs.** Physical hardware, PIN and touch;
  there is no endpoint for a touch and a mocked one tests the mock.
* **Acceptance 2 past the first slot** — the no-token failure on A1 is
  asserted (§4); a failure on B2 after five successes needs five touches.
* **Acceptance 3's second half on a runner** — copy and save are tagged; that
  the person then kept the file is theirs.

**Stage.** Every tag is real and §3 has no `unconfirmed`, so `check_csd_v3.py`
would admit `testable`. The draft flow's floor is off `unreleased`
(`client: ">=0.5.224"`): it drives only tags that v0.5.224 carries, and leaves
the later phase line, intro sentences, family line and copy/save unasserted.
The one remaining condition is that the flow runs on the
matrix (#97); the card stays at `building` until it does.
* **The hop.** Unlike every other CSD in this area, the runner cannot walk to
  this screen, so "the entry exists" is asserted by the parent's CSD-067 flow
  and by nothing here.
