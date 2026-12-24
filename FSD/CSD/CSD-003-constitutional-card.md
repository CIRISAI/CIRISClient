# CSD-003 — Constitutional card — is the halt authority armed, and who holds it

**CSD**: CSD-003 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.4) · **Origin**: CIRISClient#45
**Flow**: tools/qa_runner/flows/constitutional_card.yaml — **stale**, see §4

```yaml csd:stage
stage: building
owner: CIRISClient
```

**Code gaps.** Where this card and the client code disagree today, each proven against the tree by `packaging/check_csd_code_gaps.py`. Closing one means deleting its entry in the same commit.

```yaml csd:code_gaps
- id: armed-source
  card: 'armed is read from the node: a genesis in force, N holders seated, and an acceptance edge for this node'
  code: 'armed and standing are two fields (KillSwitch.kt), but armed is always unknown: no node reports it yet'
  issue: 'CIRISClient#736'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/federation/KillSwitch.kt
  open_while: 'val armed = HaltArmed\.UNKNOWN'
  blocked_on: 'O1, O13 (the 0.6 halt-status shape: armed vs standing)'
- id: disarmed-string-in-bundle
  card: 'no string says a node that is not halted is disarmed, or that all is nominal (§1)'
  code: 'en.json still carries mobile.constitutional_killswitch_disarmed, "Kill-switch disarmed — all systems nominal", which no screen draws'
  issue: 'CIRISClient#721'
  where: client/androidApp/src/main/assets/localization/en.json
  open_while: '"constitutional_killswitch_disarmed"'
- id: back-never-drawn
  card: 'the screen draws no back of its own: inside the shell the shell''s arrow leaves'
  code: 'ConstitutionalScreen passes btn_constitutional_back as ScreenTopBar''s navigationIcon, which ScreenTopBar drops inside the shell (ui/shell/ScreenTopBar.kt, LocalInsideShell), and the shell wraps the screen, so the tag is in the Kotlin and never drawn'
  issue: 'CIRISClient#734'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/ConstitutionalScreen.kt
  open_while: '"btn_constitutional_back"'
- id: none-says-registered
  card: 'on edition 2 the holders are seated by the trust root, and a device that lists none says that nobody is seated'
  code: 'the line reads "No registered accord holders" (mobile.constitutional_holders_none) on every node: "registered" is what a 0.5.x holder was'
  issue: 'CIRISClient#721'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/federation/AccordReadDraw.kt
  open_while: 'AccordRead\.ANSWERED -> "mobile\.constitutional_holders_none"'
```

**Model.** What this card draws and offers, cited from CIRISConstitution's formal model (pinned in `packaging/model/`) and held to it by `packaging/check_csd_model.py`: a modelled state the card leaves out, or a signer, policy or confirm that differs, fails CI.

```yaml csd:model
- var: root.halt
  states: 'not_halted latched_lone confirmed'
  code: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/federation/KillSwitch.kt
  code.not_halted: 'data object NotHalted'
  code.latched_lone: 'data class Lone\('
  code.confirmed: 'data object Confirmed'
- var: node.halt_latch
  states: 'clear latched'
  code: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/federation/KillSwitch.kt
  code.clear: 'data object NotHalted'
  code.latched: 'data class Lone\(|data object Confirmed'
```

> Everyone › Safety carries `nav_epistemic_constitutional` (this card),
> `nav_epistemic_accord` (**CSD-067**) and `nav_epistemic_provision_accord_holder`
> (**CSD-068**). The accord's own roster, invocations and ceremonies are CSD-067's.

## 1. Mission (why)

**A person can see whether the halt authority is armed, learn that it is not
armed rather than that it is safe when the node will not say, and reach the two
flows that put a human behind it.** The killswitch card is the surface of
**CC 4.2** halt authority — "no objective can outvote it" — one of the three
claims CIRISServer#536 names as load-bearing on the public /safety page.

**On v62, "armed" and "halted" are two facts, and this card must not draw one
as the other** (§2.1a). **Armed** means a genesis bundle is in force on this node
(posture `entrenched`), it seats N holders, each of whom can fire a halt with
one signed row (and each sealed one at the ceremony, checked before
publication), **and** this node holds a live acceptance edge to the root, so a
halt reaches it. **Not armed** means pre-genesis, a fork, divergent, or no
acceptance edge. A node cannot observe the sealed halts (they stay offline until
published), so "every holder's halt was sealed" is a ceremony fact, not a node
read (CEREMONY step 3→4; persist ceremony header "A node's import requires no
halt"; CC 4.2.1 reach). Whether the server publishes the ceremony's coverage
evidence (the `check_trace` manifest, CC `7beaf20`) for this card to show is
**OPEN (O13): CIRISServer / CIRISConstitution.**

**A safety surface that silently fails to render is worse than one that is
absent, because absence is at least visible.** Serves **Core Identity** and
**Integrity**.

## 2. Surface (what)

```yaml csd:surface
surface: constitutional
screen: Constitutional
```

`nav_map` derives `destination_more -> nav_more_rules ->
nav_epistemic_constitutional` — More › rules (CSD-149 §2.7,
`ShellEntry.MORE_RULES`). Three cards share that row, so the chain ends on the
card's row. Clicking that row before its
tab is on screen would fail as "element not found", which on a safety surface is
indistinguishable from a broken screen and is the worst possible confusion; the
runner walks the chain.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "accord:halt_status"
    use: display-only
    type: "enum[halted,not_halted,lapsed,unknown]"
    example: "unknown"
    renders: "Kill-switch status UNKNOWN — the node did not answer. This is not a report that it is disarmed."
    tag: txt_killswitch_unknown
    assert:
      one_of: {card_accord_killswitch: [halted, not_halted, lapsed, unknown]}
  - ceg: "accord:family"
    use: display-only
    type: "enum[live,not_configured]"
    example: "live"
    renders: "the LIVE / NOT CONFIGURED chip beside the title"
    tag: chip_constitutional_family
  - ceg: "accord:holders"
    use: display-only
    type: int
    example: 5   # an example value only; N is what the node reports
    renders: "the holder count, as the node lists it. A 0.5.x node sends its threshold with it, and the string says 'registered', which is what a 0.5.x holder does: '{n} registered accord holder(s) ({m}-of-{n} threshold)'. On a 0.6 node the holders are SEATED by the genesis bundle in force, never 'registered'; it lists them since 0.6.0 and sends no threshold (§3), so the line is '{n} accord holder(s). This device did not report how many of them must agree.' A string that names the m, '{n} holders seated by the bundle in force (m = {m}: a strict majority of {n})' (constants.tsv rows 6, 8), is written when a node sends one"
    tag: card_accord_holders
  - ceg: x_private:holder_threshold
    use: display-only
    type: int
    example: 3   # an example value only; m is what the node reports
    renders: "the m of the m-of-N as the node states it, printed only beside a real roster, never a fixed number. On v62 m is a strict majority of the standing roster (2·yes > N; N from the bundle in force, never a literal; constants.tsv rows 6, 8, CC 4.2.6)"
    tag: txt_constitutional_threshold
```

**The `enum` is the halt's standing, and unknown is one of its values.** Not
knowing is not the same as being safe (`KillSwitch.read`): `haltStatus` is null
on first render and after any failed `getAccordHaltStatus()`, and a null drawn
as "not halted" would report a confirmed-safe state at the one moment the
client has no idea. "Halted" is drawn as lone (with its lapse time when the node
gives one) or confirmed. Whether a halt would reach this node at all, armed, is
a separate line (`txt_killswitch_armed_unknown` today, §2.1a).

**`accord:*` is reserved** — `accord_holder-only` at CC 3.4.1, owned by
`registry`/CIRISRegistry — so `display-only` is enforced: this client cannot
mint accord state and an `emit` here fails the load. The two buttons open
ceremonies that write, through the holder's own authority and not the client's.

**`trust:{job}:{version}` is not bound here.** `card_constitutional_overview`
renders a title, a description and the LIVE chip; there is no trust root on it
and the screen never calls `/v1/trust-root`.

```yaml csd:states
populated: {tag: screen_constitutional, renders: "the overview card, the kill-switch card and the holder-authority card"}
empty:     {tag: chip_constitutional_family, renders: "NOT CONFIGURED — no Accord is provisioned on this node."}
loading:   {tag: txt_killswitch_loading, renders: "Reading kill-switch status… — a sentence, and NOT the unknown one, on its own tag"}
error:     {tag: txt_killswitch_unknown, renders: "Kill-switch status UNKNOWN — the node did not answer. This is not a report that it is disarmed."}
```

`error` is mandatory here in the strongest sense: `txt_killswitch_unknown`
carries the sentence verbatim and cannot be reached by a successful read.
`one_of` on the killswitch exists so a third value cannot be drawn as either of
the other two.

`loading` has its own tag: `txt_killswitch_loading` and `txt_killswitch_unknown`
follow the branch, so a flow can tell a slow read from a failed one.

### 2.1 The state that matters most has its tag

`haltStatus?.halted == true` renders an `ACTIVE HALT` banner in `StatusWarn`
with the invocation id, tagged **`txt_killswitch_halted`** — the halted state is
the reason §1 calls this card not optional. (Before v62 this card called the
halted state "armed"; on v62 armed is a separate fact, §2.1a.) The `one_of` above is enforceable
across all three arms, and the same fact is assertable on both cards in the
tab (`accord_halt_banner`, CSD-067 §2.1).

### 2.1a On v62 (audit of 2026-11-21)

v62 is a total re-genesis: this edition begins a new mesh, and nothing of the
earlier mesh (its roots, bundles v1–v4, holders A1/B1/C1, canonical records,
family rows) gives standing here. What that changes on this card:

* **Armed and halted are two fields.** (a) **armed**: `armed` / `not_armed`
  (with the reason: pre-genesis, fork, divergent, no acceptance edge) /
  `unknown`, read from the trust-root posture and the acceptance edge.
  (b) **halt standing**: `not_halted` / `halted_lone` (lapses at T) /
  `halted_confirmed` / `lapsed` / `unknown`. "Disarmed" must never mean "not
  halted": an armed switch that has not fired is the safe, nominal state, and
  reads "armed, not fired". **Built:** the two are two fields
  (`models/federation/KillSwitch.kt`): the standing line is
  `txt_killswitch_not_halted` / `txt_killswitch_halted` / `txt_killswitch_lapsed`
  / `txt_killswitch_unknown`, and armed is its own line. **Still open:** armed
  is always drawn unknown (`txt_killswitch_armed_unknown`), because no node
  reports it: 0.5.x halt-status does not, and 0.6's halt-status (served, §3.1)
  has no armed member either, so where armed would be read on 0.6 is
  0.6: pending (CIRISServer, O1, O13; Q3 below). It is never derived from "not
  halted" (the `armed-source` code gap above).
* **Both thresholds.** "{n} holders seated by the bundle in force. Any one can
  fire. Confirming or resuming a halt takes a strict majority (m read from the
  roster)" — fire = 1, lifecycle = a strict majority of the standing roster
  (CC 4.2.6). N and m are what the node reports, never a literal in this card
  or in a string. A 0.6 node's roster names no m (§3), so none is drawn there.
* **Reach.** A node with no live acceptance edge is not in a halt's reach, and
  un-trust stops the next halt, not one already latched (CC 4.2.1; CC 4.2.6
  second residual).
* **First drill.** The first drill is due within 7 days of the genesis's
  publication (CEREMONY step 11). No route tells a client when it is due: 0.6:
  pending (CIRISServer). The drills a node holds are in `GET /v1/accord/events`
  since 0.7.7 (§3). This card draws neither.
* **The two buttons.** `btn_open_accord_ceremony` opens the retired ceremony
  (CSD-069) and `btn_open_provision_holder` the stale CSD-068 flow. **Built:**
  both are offered only to an edition-1 (0.5.x) node, read from
  `/v1/federation/conformance` → `edition` (`AccordEditionGate`); on a v62 or an
  unknown node the card shows `note_constitutional_edition` instead (the v62
  genesis is the offline ceremony tool). Where they point on v62 is O2.

* **The fuse.** A halt is no longer simply "halted". A lone halt reads
  "halted — lapses at T unless a strict majority confirms" (`halt_fuse_secs`
  from the charter, or the node's own default when the charter names none, counted from receipt on this node); a
  confirmed halt reads "halted (confirmed) — stands until resumed"; a lapsed
  halt reads "lapsed". `unknown` stays, and still never reads as safe (CC
  4.2.1.1, 4.2.1.3; persist `edition2/halt.rs:38-60`; the server's
  `accord_halt.rs` `HaltStanding` already has `InEffect{lapses_at}` and
  `Lapsed`). A confirmed halt is drawn as confirmed from either source of
  halt-status (§3.1): on a 0.6 node `halt.confirmed` is a bool from both
  sources, and the disk-latch source adds `halt.confirmation` (the object
  `{invocation_id, signers, received_at}`, or null); `halt.lapses_at` is null on a
  confirmed halt. A 0.5.254 node (and a 0.6 node before that change, per the
  server owner, wheel pending) sends the disk latch's `halt.confirmed` as that
  object or null: an object is confirmed, null is not. A lone halt is not
  confirmed on either form. `halt.lapses_at` is the lone disk-latch halt's
  time, and `lapsed` the lapsed state. The held row reports its fuse as
  `halt.fuse_remaining_ms`, not as `lapses_at`: a lone halt held that way is drawn
  with the sentence that has no time (Q2 below asks whether to draw one). A
  held-row halt whose fuse has run is reported as not halted, with no `lapsed`:
  only a disk latch reads lapsed.
* **The kinds of CC 4.2.1.2, if this card shows kinds.** `constitutional`,
  `notify`, `drill`, `lifecycle:confirmed`, `lifecycle:active`. The kinds are
  CSD-067's to draw, and `InvocationKind` has all five.
* **NOT CONFIGURED.** A v62 node before its genesis reads posture
  `PreGenesis{leg: anchor}` (persist `federation/genesis/posture.rs:233-250`);
  the empty state is that — "No genesis in force on this node (pre-genesis): no
  halt can reach it yet" — and an earlier-form bundle offered to it is refused
  as `earlier_form_object`. With a fork: "two geneses — this node roots on
  neither (re-anchor by the object id)" (posture `:410-433`; CEREMONY §5).
* **Holders are seated, not registered.** A holder is seated by the genesis or
  a later bundle that names its record; there is no registration (CEREMONY
  steps 1, 3).

### 2.2 Localized strings

`"HUMANITY_ACCORD KILL-SWITCH"`, both `ACTIVE HALT` sentences, `"Reading
kill-switch status…"`, the UNKNOWN sentence, the not-halted, lone, confirmed and
lapsed sentences, the three armed sentences, the two family sentences, `"RESERVED PREFIX AUTHORITY"`,
the holder-count lines, the reserved-prefix paragraph and the `LIVE` /
`NOT CONFIGURED` chip are `mobile.constitutional_*` keys in `en.json`
and its three mirrors; per `AGENTS.md` (Working in `localization/`) the other
28 locales come from a `localize.py` run, not by hand. The title has no
screen-level fallback: `localizedString` already falls back through English to
the key, and a second fallback would be a second source.

The states of §2.4 draw six more (en text, each a sentence that says what the
node did and does not say the thing is safe or absent):

| key | en | drawn when |
|---|---|---|
| `mobile.constitutional_family_not_on_node` | `NOT REPORTED` | the chip, in `not_on_this_node` |
| `mobile.constitutional_family_unknown` | `UNKNOWN` | the chip, in `error` and `refused` |
| `mobile.constitutional_holders_error` | `Could not read the accord holders. This is not a report that there are none.` | the holders line, in `error` |
| `mobile.constitutional_holders_refused` | `This device would not list the accord holders. This is not a report that there are none.` | the holders line, in `refused` |
| `mobile.constitutional_holders_not_judged` | `This device has not judged its accord holders yet. This is not a report that there are none.` | the holders line, in `refused` when the id is `accord.holders_not_judged` |
| `mobile.constitutional_holders_not_on_node` | `This device does not list its accord holders.` | the holders line, in `not_on_this_node` |

Loading draws the existing `mobile.state_loading`. A key exists in the bundle
that no screen draws, `mobile.constitutional_killswitch_disarmed` ("Kill-switch
disarmed — all systems nominal"); it is the sentence §1 forbids ("not halted"
drawn as "disarmed"), and it is a gap below until it is removed.

### 2.3 What moved to CSD-067

The holder roster as cards, pending invocations and their per-kind CC 4.2.1.2
treatment, canonical servers, co-scrubs, drills, announces and the halt sheet
are all on `Screen.Accord` and are specified in CSD-067 — including the
conformance defect where `accord:lifecycle:active` is rendered as a `notify`.
This card shows a **count** of holders and no roster, which is the right
division: it answers "is the authority constituted and armed", and the Accord
card answers "by whom, and what is pending".

### 2.4 The screen as a function of its inputs (CSD/5)

The screen as built, on a 0.6 node (edition 2) and on a 0.5.x node. It asks four
things of the node and sends nothing: the edition, the family, the holders and the
halt. The two buttons leave the screen; what they open is CSD-068's and CSD-069's.
Edition is an input because it decides three things (§3): whether the two ceremony
buttons are offered, which note stands in their place, and how a bare 404 on the
family is read. The app probes it once when the node URL is set
(`nodeCapabilities`, `CIRISApp.kt`) and hands it to the screen as `nodeEdition`;
the model draws that as asked with the screen's refresh, which is the one
simplification here.

**The blocks say what the card requires.** The halt is asked first and on its own,
whatever the other reads answer. Each read drops its last answer when it is asked
again, and a failed read is `error`, never the last answer held as current. A read
the node did not answer is drawn as that, never as "none" or "not configured".

```yaml csd:inputs
context: [window]
reads:
  # GET /v1/federation/conformance (CIRISServer 0.6 src/federation_admin.rs:944). `"edition": 2` is a
  # 0.6 node, no member is 0.5.x, any other number is `other` and is read as unknown (NodeEdition.fromConformance).
  edition:
    of: []
    carries:
      kind: {type: enum, values: [one, two, other]}
  # GET /v1/accord/family. 0.5.217 src/accord.rs: 200 with the family, a bare 404 for "no family established
  # yet". 0.6: the route is not mounted (nor up to 0.7.8), so a bare 404.
  # `absent` is the 404 or a blank body; `refused` is any other non-2xx.
  family:
    of: []
    via: {verb: GET, path: /v1/accord/family}
    carries:
      kind: {type: enum, values: [live, absent, refused]}
  # The holders in force. The app asks one of two routes (AccordViewModel.kt:266-276). `via:` is the one of
  # edition 2: GET /v1/accord/holders, open, served since 0.6.0 (src/accord_invoke.rs:198 at 0.7.8), 200
  # `{holders: [{identity_ref, …}]}` with no threshold, so `m` is false there; 503 `accord.holders_not_judged`
  # is `refused`, with a sentence of its own. On edition 1, and while the edition is not read, it is
  # GET /v1/accord-holders (0.5.217 src/accord.rs:2601: `{holders, threshold}`, threshold 0 is unknown), which a
  # 0.6 node does not mount. A bare 404 on either is `not_mounted`. `any` is a non-empty roster; `m` is a
  # threshold above 0.
  holders:
    of: []
    via: {verb: GET, path: /v1/accord/holders}
    carries:
      kind: {type: enum, values: [listed, refused, not_mounted]}
      any:  {type: bool}
      m:    {type: bool}
    where:
      - "holders.kind = listed or (not holders.any and not holders.m)"
  # GET /v1/accord/halt-status, served on both editions (0.6: src/accord_halt_status.rs). It answers 200
  # always; `halted: null` is the node saying it cannot read its own latch (`unreadable`), with `error` named.
  # `clear` is halted false and not lapsed; `lapsed` is halted false and lapsed true; `lone` is halted true
  # with `halt.confirmed` not true; `confirmed` is halted true with `halt.confirmed` true, or (an older node's disk latch) a confirmation object.
  halt:
    of: []
    via: {verb: GET, path: /v1/accord/halt-status}
    carries:
      standing: {type: enum, values: [clear, lone, confirmed, lapsed, unreadable]}
writes: {}
defs:
  ceremonies_offered: "edition = ok and edition.kind = one"
  in_force: "halt = ok and halt.standing in [lone, confirmed]"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/federation/ConstitutionalScreen.kt
instances:
  # The screen root is a shell tag (`screen_constitutional`); it is listed so the scan accounts for it
  # and it keeps its name.
  - {id: page, primitive: CardShell, was: screen_constitutional}
  - {id: overview, primitive: CardShell}
  # The chip beside the title. Today one tag, `chip_constitutional_family`, whatever it says.
  - id: family
    primitive: StateBlock
    of: family
    was: {populated: chip_constitutional_family, empty: chip_constitutional_family, loading: chip_constitutional_family, error: chip_constitutional_family, refused: chip_constitutional_family, not_on_this_node: chip_constitutional_family}
    states:
      idle:             "family = idle"
      loading:          "family = pending"
      error:            "family = failed"
      refused:          "family = ok and family.kind = refused"
      populated:        "family = ok and family.kind = live"
      empty:            "family = ok and family.kind = absent and edition = ok and edition.kind = one"
      not_on_this_node: "family = ok and family.kind = absent and not (edition = ok and edition.kind = one)"
  - {id: killswitch, primitive: CardShell, was: card_accord_killswitch}
  # The halt's standing. `unknown` is the node answering that it cannot read its own latch; `error` is no answer.
  # Both draw the one UNKNOWN sentence; neither is drawn as "not halted".
  - id: standing
    primitive: StateBlock
    of: halt
    was: {loading: txt_killswitch_loading, error: txt_killswitch_unknown, unknown: txt_killswitch_unknown, empty: txt_killswitch_not_halted, lapsed: txt_killswitch_lapsed, populated: txt_killswitch_halted}
    states:
      idle:      "halt = idle"
      loading:   "halt = pending"
      error:     "halt = failed"
      unknown:   "halt = ok and halt.standing = unreadable"
      empty:     "halt = ok and halt.standing = clear"
      lapsed:    "halt = ok and halt.standing = lapsed"
      populated: in_force
  # Armed is its own line and is not read from any node (`armed-source`): always the "not known" sentence.
  - {id: armed_unknown, primitive: FieldRow, was: txt_killswitch_armed_unknown}
  # The note drawn instead of the two buttons, on a node that is not edition 1.
  - {id: edition_note, primitive: FieldRow, present: "not ceremonies_offered", was: note_constitutional_edition}
  - {id: holders, primitive: CardShell, was: card_accord_holders}
  - id: roster
    primitive: StateBlock
    of: holders
    was: {loading: txt_constitutional_threshold, error: txt_constitutional_threshold, refused: txt_constitutional_threshold, not_on_this_node: txt_constitutional_threshold, empty: txt_constitutional_threshold, populated: txt_constitutional_threshold}
    states:
      idle:             "holders = idle"
      loading:          "holders = pending"
      error:            "holders = failed"
      refused:          "holders = ok and holders.kind = refused"
      not_on_this_node: "holders = ok and holders.kind = not_mounted"
      empty:            "holders = ok and holders.kind = listed and not holders.any"
      populated:        "holders = ok and holders.kind = listed and holders.any"
  # m, printed only beside a real roster and only when the node sent it. Never a default (L4).
  - {id: threshold, primitive: Metric, of: holders, shown: "holders = ok and holders.kind = listed and holders.any and holders.m", sent: holders.m, was: txt_constitutional_threshold}
  - {id: threshold_unknown, primitive: FieldRow, of: holders, present: "holders = ok and holders.kind = listed and holders.any and not holders.m"}
```

```yaml csd:acts
acts:
  - {id: back, present: "window = wide", effect: [{leave: true}]}
  - {id: refresh, effect: [{ask: edition}, {ask: family}, {ask: holders}, {ask: halt}]}
  # Edition 1 only (`AccordEditionGate.offersInAppCeremony`). Each leaves for the card that hosts it.
  - {id: open_ceremony, present: ceremonies_offered, effect: [{leave: true}], was: btn_open_accord_ceremony}
  - {id: open_provision, present: ceremonies_offered, effect: [{leave: true}], was: btn_open_provision_holder}
```

**Which tag the screen draws today for each instance.** The three state blocks draw
their root, whose value is the state, and keep the old tag on the line inside it.
Nothing is renamed with this card: the flows and CIRISAgent's five-platform gate drive
these names.

| today | derived |
|---|---|
| `screen_constitutional` | stays; a shell tag |
| `card_constitutional_overview` | the same |
| `chip_constitutional_family` | `state_constitutional_family`, value `loading` / `error` / `refused` / `populated` (LIVE) / `empty` (NOT CONFIGURED) / `not_on_this_node`. |
| `card_accord_killswitch` | `card_constitutional_killswitch` |
| `txt_killswitch_loading` / `txt_killswitch_unknown` / `txt_killswitch_not_halted` / `txt_killswitch_lapsed` / `txt_killswitch_halted` | `state_constitutional_standing`, value `loading` / `error` or `unknown` / `empty` / `lapsed` / `populated` |
| `txt_killswitch_armed_unknown` (also `txt_killswitch_armed`, `txt_killswitch_not_armed`, never drawn today) | `txt_constitutional_armed_unknown` |
| `note_constitutional_edition` | `txt_constitutional_edition_note` |
| `btn_open_accord_ceremony`, `btn_open_provision_holder` | `btn_constitutional_open_ceremony`, `btn_constitutional_open_provision` |
| `btn_constitutional_back`, `btn_constitutional_refresh` | the same |
| `card_accord_holders` | `card_constitutional_holders` |
| `txt_constitutional_threshold`, which today carries all three of "{n} holders ({m}-of-{n})", "the node did not report how many must agree" and "none" | `state_constitutional_roster` for the list's state, `stat_constitutional_threshold` for the m, `txt_constitutional_threshold_unknown` for the second sentence |

**How each read is drawn.** Four outcomes, drawn apart by `AccordReadDraw`
(`models/federation/AccordReadDraw.kt`): *asking* (`mobile.state_loading`, and the
loading sentence for the halt), *answered*, *refused* (the node answered no) and
*not served on this node* (a bare 404). A read that failed to arrive is the fifth,
`error`. The chip and the holders line keep the one tag each whatever they say:
`chip_constitutional_family` draws LIVE, NOT CONFIGURED (answered with no family,
edition 1 only), NOT REPORTED (not served, or an answered 404 off edition 1),
`mobile.state_loading`, or UNKNOWN (failed or refused); `txt_constitutional_threshold`
draws the count, the count with no m, `mobile.constitutional_holders_none`
(answered, empty), `_not_on_node`, `_refused`, `_not_judged`, `_error` or
`mobile.state_loading`. A refused family reads UNKNOWN, the same words as a failed one;
a refused roster has its own sentence, and one the node has not judged yet
(`accord.holders_not_judged`, also the state `refused`) has another. The halt read has no refused state in the screen: any failure of it
is `error`, the UNKNOWN sentence.

**What the model does not say.** The text of each sentence (the lone halt's with and
without its time, the confirmed one's); whether `halted: true` came from the held row
or the disk latch; the killswitch card's description line, which prints "{m}-of-{n}"
from the same holders read and must follow the same rule (m only when the node sent
it, else the sentence with no number); that the edition is probed by the app and not
by this screen's refresh. Read from source, not observed on a node: every `carries`
and `where` above; the 0.6 halt-status members (§3.1) were read in
`src/accord_halt_status.rs`, not run.

## 3. Contracts (who)

Two sources, read from the routes registered in `src/`: ciris-server 0.5.217 for a
0.5.x node, and CIRISServer 0.6 (`eb88049b`, 2026-12-04) for a node that reports
`"edition": 2` on `GET /v1/federation/conformance`. A node with no `edition`
member is 0.5.x. The client picks by that member and never by a version string
(§2.4). The server owner's survey of the same day decides where the source is
silent; "not stated" there means the row stays `0.6: pending (CIRISServer)` and
asks whether the route returns for 0.6.0 (Q1). This screen **sends nothing**.

| value | endpoint | owner | 0.5.x | 0.6 (edition 2) |
|---|---|---|---|---|
| halt status | `GET /v1/accord/halt-status` | CIRISServer `src/accord.rs:2617` (0.5.x) · `src/accord_halt_status.rs` (0.6) | **live** | **served, same route and the same members**, with the held row as a second source (§3.1). Open by design to anyone who can reach the read API (no session, no loopback), as in 0.5.x. No edition pick |
| the family (drives the LIVE chip) | `GET /v1/accord/family` | `src/accord.rs:2628` | **live**; a bare 404 is "no family established" | **0.6: pending (CIRISServer).** Not mounted (up to 0.7.8): a bare 404. The chip reads `not_on_this_node`, "NOT REPORTED" (§2.2), never NOT CONFIGURED. Whether it returns is not stated (Q1) |
| holder set | `GET /v1/accord-holders` (0.5.x); `GET /v1/accord/holders` (0.6) | `src/accord.rs:2601` (0.5.x) · `src/accord_invoke.rs:198` (0.7.8) | **live at `/v1/accord-holders`** (a sibling of `/v1/accord/*`, not a child), `{holders, threshold}`. The client asks it on edition 1 and while the edition is not read (`AccordViewModel.kt:266-276`) | **served at `GET /v1/accord/holders` since 0.6.0**, open like halt-status: 200 `{holders: [{identity_ref, hardware_class, pq_custody, record}]}`, with no threshold; 503 `accord.holders_not_judged`. The client asks it on edition 2; `/v1/accord-holders` stays a bare 404 on 0.6. The holders line reads `not_on_this_node` (§2.2) on a bare 404 from the route asked, whichever it is |
| this node's holder record | ~~`/v1/accord/holder`~~ | `src/accord.rs:2600` | **wrong verb.** `/v1/accord/holder` is **POST** `register_holder`. There is no GET, so "this node's holder record" has no read and the row was describing a write | **retired** (no registration: a bundle seats a holder). Not called by this screen |
| provision-holder entry | `POST /v1/accord/provision-holder` | `src/accord_provision.rs:3697` | **live** (CSD-068). Opened by `btn_open_provision_holder` | mounted in 0.6's loopback accord router (`src/accord_provision.rs:2262`; per-route status pending the server's run); its 0.6 shape, and the on-device composite key and `holder_key_record_draft` that replace it, are CSD-068's (0.6: pending, CIRISServer). The button is not offered on edition 2 |
| ceremony entry | ~~`/v1/accord/provision`~~ → `POST /v1/accord/genesis/{envelope,assemble}` + `/v1/accord/family/cosign` | `src/accord.rs:2621,2625`, `src/accord_provision.rs:3701` | **no such route as `/v1/accord/provision`.** The ceremony is three endpoints, not one (CSD-069). Opened by `btn_open_accord_ceremony` | **retired.** `/v1/accord/final-genesis/*` and `GET /v1/accord/genesis/remint-source` are 404; `POST /v1/accord/genesis/propose` and `/cosign` answer 410 `accord.remint_retired`; `envelope` and `assemble` are not mounted. The v62 ceremony (CEREMONY §3) has no route yet: 0.6: pending (CIRISServer). Which card hosts it, CSD-067's sheet or CSD-069, is OPEN — Eric / CIRISClient (O2). The button is not offered on edition 2 |
| trust root | `GET /v1/trust-root` | `src/trust_root_api.rs:415` (0.5.x) · `:63` (0.6) | **live and not called by this screen** — see §2 on why it is not bound here; it is CSD-105's, reached from the Accord card | **served**, loopback-only: `200 {entrenched, banner, held, valid, has_head, forks, other_roots, statements}`, or 503 `trust_root.genesis_unreadable`. Still not called here. It has no holders member and no acceptance edge, so it does not answer "armed" (Q3) |
| the owner's nodes | `GET /v1/setup/owned-nodes` | CIRISServer, loopback-only (`src/auth/bootstrap.rs:1846` on 0.6) | **called, not drawn** — this screen shares `AccordViewModel` with the Accord card (`CIRISApp.kt`, the `Screen.Constitutional` arm collects its flows and calls its `refresh()`), and `refresh()` reads owned-nodes for the Accord card's target pickers. The checker charges every init-time read of a touched view model to the screen (CSD.md §4.1), which is why this row and the next exist | **served.** Shape is the Accord card's (CSD-067); this screen draws nothing from it |
| the rest of the accord read | `GET /v1/accord/invocations` · `GET /v1/accord/events` · `GET /v1/accord/canonical/servers` · `GET /v1/accord/canonical/withdrawals` · `GET /v1/accord/canonical/pending` | CIRISServer (`src/accord.rs:2618,2658`, `src/accord_provision.rs:3711,3753,3766`) | **called by the shared `refresh()`, drawn on the Accord card (CSD-067 §3), not here.** This screen reads three of the flows it fills — family, holders + threshold, halt status. The cost is one screen's refresh fetching eight routes for a card that shows three; the alternative, a second view model for the same three reads, is a second source | `invocations` and `events`: served since 0.7.7 (`src/accord_waiting.rs:552-553`), a bare 404 before. `canonical/servers`, `canonical/withdrawals` and `canonical/pending` are mounted in the loopback accord router (`src/accord_provision.rs:2276,2333,2320`; observed on the candidate: each answers 200 with `{servers: []}`, `{withdrawals: []}`, `{pending: []}`); their 0.6 shapes are the Accord card's (CSD-067), and the withdraw and supersede doors answer 501 `accord.canonical_withdraw_awaits_persist` and `accord.canonical_supersede_awaits_persist` (only a later bundle un-seats a canonical). Each of these reads is asked on its own and none stops the halt read (§2.4) |
| halt, drill, announce, concur | `POST /v1/accord/halt` · `/drill` · `/announce` · `/invocation/concur` | CIRISServer | **not called by this screen**; the Accord card's (CSD-067) | `halt` and `drill` are served since 0.6.0 (`src/accord_invoke.rs:205-206` at 0.7.8; the shape is CSD-067's). The one fact this card draws: a halt latches on one holder's signature, and a strict majority then confirms or resumes it. There is no "raise, then concur" on 0.6. `announce` and `invocation/concur`: not mounted (up to 0.7.8). This screen sends none of them |

**A row is confirmed only against route literals.** A route table written from
a design document and labelled *confirmed* is worse than one labelled
`unconfirmed`, because the stage machine trusts the label: at `building` an
`unconfirmed` row stops the advance and a wrong row does not.

### 3.1 On 0.6 (edition 2): what this screen reads

**`GET /v1/accord/halt-status`**, `src/accord_halt_status.rs`. No request body, no
required token. Answers `200` and never a refusal; the standing is in the body.
**Observed on the candidate** (wheel from server `25e82372`, a fresh unclaimed
node, no session): `200 {error: null, halt: null, halted: false, lapsed: false,
latch_path, record: null, release_token_path, …}`. The members below are read from
source, except that one answer.

| member | value |
|---|---|
| `halted` | `true`, `false`, or `null`. `null` is "the node cannot read its own latch" (fail closed), with `error` naming why; the screen draws it as `unknown` and never as not halted |
| `lapsed` | `true` when no held halt is read and the disk latch's fuse ran out (`halted` is then false, or null if the held read failed). A held-row halt whose fuse ran is reported `halted: false, lapsed: false` |
| `halt` | the halt, or `null`. **Held row** (persist's halt door; wins when both hold): `{source: "held_row", family_key_id, invocation_id, received_at, confirmed (a bool), fuse_remaining_ms, latch}`. **Disk latch in effect:** `{source: "disk_latch", invocation_id, received_at, fuse_secs, lapses_at, confirmed, valid_signers}`, where `confirmed` is a bool and `confirmation` is `{invocation_id, signers, received_at}` or null (the server owner's word; the wheel is pending). Before that change, and on 0.5.254, `confirmed` is that object or null. `lapses_at` is null on a confirmed halt. **Disk latch lapsed:** `{source: "disk_latch", invocation_id, received_at, fuse_secs, lapsed_at, valid_signers}` |
| `latch_path`, `record`, `releases`, `release_token_path`, `error` | the latch file's path (or null); the disk latch's record whenever a disk latch is on disk, in effect or lapsed, whatever the held row says; null otherwise; the release journal and its token path (0.6 additions); the reasons a source could not be read, joined with `; `, or null |

The screen reads `halted`, `lapsed`, `halt.confirmed`, `halt.lapses_at` and
`record.invocation_id`. On a held-row halt there is no `lapses_at` (the fuse is
`fuse_remaining_ms`) and `record` is null or is another invocation's disk latch, so the screen takes the
invocation id from `halt.invocation_id`, which both sources carry, and draws a lone
halt held in the held row without a time (Q2).

**`POST /v1/accord/rows`**, `src/accord_halt_status.rs` — open by design (the
authority is the holder's signature, never the caller), and **not sent by this
screen**; it is how a holder's app hands the node one already-signed accord row,
cited so the halt and drill rows above are not mistaken for it. Request
`{statement_hex}`: the signed row, hex. `200 {family: "invocation", new, latched,
held}` for a halt invocation, or `200 {family: "lifecycle", outcome: "pending" |
"applied" | "unchanged", kind, row_id, new}` for a confirm or resume (`kind` is non-null only when `outcome` is `applied`). Refusals
carry the id in `error` and, per the server owner, also in `reason_id`, with `detail`: `400 accord.bad_request`
(no `statement_hex`, or not hex), `409 accord.waiting` (the bundle or a key it
needs is not held yet; retry), `422 accord.row_refused` (persist's token in
`detail`). **Observed** on the candidate: `POST /v1/accord/rows {}` is `400 {detail, error: "accord.bad_request", reason_id: "accord.bad_request"}`. A body that is not JSON, or has the wrong content type, is refused by
the framework before the handler, with no id. None of the three ids has an
English sentence in the bundle yet.

### 3.2 What the screen draws on 0.6

| part | on a 0.6 node |
|---|---|
| the standing | from halt-status, as on 0.5.x |
| armed | "Whether a holder's halt would reach this device is not known: this device does not report it." halt-status carries no armed member: 0.6: pending (CIRISServer, O1, O13) |
| the family chip | `not_on_this_node`: "NOT REPORTED" |
| the holders line | `populated`: "{n} accord holder(s). This device did not report how many of them must agree." The node sends no m, so none is drawn. While it cannot judge its holders (503), `refused`: "This device has not judged its accord holders yet. This is not a report that there are none." |
| the two buttons | absent; `note_constitutional_edition` says the v62 genesis is the offline ceremony tool (`mobile.accord_edition2_offline_ceremony`) |
| an unknown edition | the same, with `mobile.accord_edition_unknown` |

### 3.3 Open questions

| | question | who decides |
|---|---|---|
| Q1 | Does `GET /v1/accord/family` return? It is not mounted up to 0.7.8, and the survey does not say. The other half of this question is **closed**: the holders are `GET /v1/accord/holders`, served since 0.6.0 (§3) | Eric / CIRISServer |
| Q2 | A lone halt held in the held row reports `fuse_remaining_ms`, counted on the node's own clock, and no `lapses_at`. Does the card draw a time computed on the device from `received_at`, a remaining duration, or none (as built), or does the node add `lapses_at` to the held row | Eric / CIRISServer |
| Q3 | Where does armed come from on 0.6? halt-status has no member for it, and `GET /v1/trust-root` (loopback only) says only that a genesis is in force (`entrenched`), not that its holders are seated or that this node holds an acceptance edge. Either a member on halt-status or a stated reading of `entrenched` is needed (O1, O13) | CIRISServer / CIRISConstitution |
| Q5 | The model and its state table disagree on what confirming a halt takes. `transitions.json`, family `accord:lifecycle:{kind}`: `"count": "leaf=confirmed => accord_halt@accord ; leaf=active => accord_majority@accord"`, so confirming is counted as `accord_halt` (the fire count, one holder). `STATE_TABLE.tsv`, `root.halt` `confirmed`: `cosigned accord:lifecycle:confirmed within the fuse`, signer `strict majority`. This card follows the state table, as CC 4.2.1.3 reads, and does not pick | CIRISConstitution |
| Q4 | NOT CONFIGURED on 0.6 reads a posture, not a family (§2.1a): is it `GET /v1/trust-root` (loopback only, so a remote client cannot) or a member of a public read | CIRISServer / Eric |

## 4. Flow (how)

`tools/qa_runner/flows/constitutional_card.yaml` is **stale**: four steps
through a federation hub the shell does not have. What replaces it, using real
tags:

Land on `Constitutional` (Everyone › Safety, derived).

```yaml
expect:
  state: populated
  visible: [screen_constitutional, card_constitutional_overview,
            card_accord_killswitch, card_accord_holders,
            btn_constitutional_refresh]
```

Against a node that does not answer `halt-status`:

```yaml
expect:
  state: error
  visible: [txt_killswitch_unknown]
  absent:  [txt_killswitch_not_halted]
```

Against a 0.5.x node that answers "not halted":

```yaml
expect:
  visible: [txt_killswitch_not_halted, txt_killswitch_armed_unknown, chip_constitutional_family, txt_constitutional_threshold]
  absent:  [txt_killswitch_unknown, txt_killswitch_halted, txt_killswitch_loading]
```

Against a node with a latched halt:

```yaml
expect:
  visible: [txt_killswitch_halted]
  absent:  [txt_killswitch_not_halted, txt_killswitch_unknown]
```

On a 0.6 node (edition 2) that answers "not halted". The node serves halt-status and
the holders and not the family (§3.2), so the standing and the count are read and the
chip says that the family is not reported. The names are today's; the derived ones are
in §2.4.

```yaml
expect:
  visible: [txt_killswitch_not_halted, txt_killswitch_armed_unknown, note_constitutional_edition,
            txt_constitutional_threshold_unknown]
  absent:  [txt_killswitch_unknown, txt_killswitch_halted, txt_killswitch_loading,
            btn_open_accord_ceremony, btn_open_provision_holder]
```

and `state_constitutional_family` has the value `not_on_this_node` and
`state_constitutional_roster` the value `populated` (CSD5.md §3: a StateBlock's root
tag carries its state).

The two entry points, on an edition-1 node:

```yaml
expect:
  visible: [btn_open_accord_ceremony, btn_open_provision_holder]
```

On a v62 (or an unknown-edition) node:

```yaml
expect:
  visible: [note_constitutional_edition]
  absent:  [btn_open_accord_ceremony, btn_open_provision_holder]
```

*Cannot yet assert on a runner:* the loading sentence — the read is faster than
a step; the tag exists (`txt_killswitch_loading`) for a throttled fixture.

## 5. QA plan

**Platforms.** All five. The hop is derived and identical on each.

**Acceptance — functional**
1. The halt's standing (not halted, halted lone or confirmed, lapsed, unknown)
   and armed are two lines; unknown never reads as safe, and not halted never
   reads as disarmed.
2. The threshold shown is the node's, never a printed number: on v62 a strict
   majority of the standing roster, with N and m from the node. A 0.6 node sends
   no m, and the line says so.
3. Both entry points open their ceremonies rather than merely existing.

**The CSD/5 model (§2.4).** `check_csd5.py` finds no law
broken (it prints the state count). The TLA+ module is written once for the whole batch of cards and is not
part of this card's text. Read from source, not observed on a node: every `carries`
and `where` of §2.4 and every 0.6 member of §3.1. Observed on a node: nothing for
this card yet; a 0.6 run of the flows above is what turns the 0.6 rows from read to
observed.

**Not tested here.**
* **Acceptance 1 against a real latch** — the tag exists (§2.1) and the flow
  asserts it against a fixture; a latched production node is not a fixture
  anyone should make.
* **Acceptance 2.** `holderThreshold` is `Int?`: null until the node serves a
  threshold (0 on the wire is unknown), never a default 2 (audit of
  2026-11-21, §6(a)). With holders and no threshold the line says the node did
  not report how many must agree (`constitutional_holders_count_m_unknown`).
  `txt_constitutional_threshold` makes the printed value assertable; nothing
  asserts which source a given render used.
* **Acceptance 3.** The buttons are tagged; what they open is asserted in
  CSD-068 and CSD-069, not here.
* **That the reserved-prefix sentence is true.** "All attempts to forge
  constitutional claims are refused fail-closed by node verification" (`:351`)
  is a claim about the node's admission gate, drawn here as prose. It is CC
  3.4.1 and it is the node's to prove.
