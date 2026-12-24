# CSD-090 — Duty Conferral (two holders hand someone the authority to moderate)

**CSD**: CSD-090 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, leftovers
**Flow**: `testing/flows/drafts/csd-090-duty-conferral.yaml` (floor `>=0.5.224`)

```yaml csd:stage
stage: building
owner: CIRISClient
```

**Code gaps.** Where this card and the client code disagree today, each proven against the tree by `packaging/check_csd_code_gaps.py`. Closing one means deleting its entry in the same commit.

```yaml csd:code_gaps
- id: duty-from-accord
  card: 'duties come from the trust root (trust:confers:v1), not the accord'
  code: 'the client confers duties through accord duty/propose and duty/cosign on edition-1 nodes; on v62 and unknown nodes the card is not offered and the screen shows the edition note (AccordEditionGate), and no trust-root conferral is built'
  issue: 'CIRISClient#441'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'v1/accord/duty/(propose|cosign)'
  blocked_on: 'O3'
- id: checks-at-press
  card: 'Propose is offered once a subject, at least one duty, a holder and a USB folder are given and no call is out; Cosign once a partial is held and not yet adopted, a holder and a USB folder are given and no call is out; a disabled one says why beside it (section 2.1)'
  code: 'Propose is enabled whenever no call is out and Cosign whenever a partial is held and no call is out; each checks the form at the press and writes an English sentence into the duty_error line ("Enter the fed-ID (key_id) of the self ...", "Pick at least one duty ...", "Enter the accord holder''s key_id and the ML-DSA USB folder ..."); neither draws a reason, and the keys section 2.1 names are the closest ones the bundle has'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/DutyConferralViewModel.kt
  open_while: 'if \(subject\.isEmpty\(\)\) \{'
- id: cosign-after-adopted
  card: 'once the grant is adopted there is nothing left to co-sign: Cosign is disabled'
  code: 'applyResult keeps the partial the adopting answer returns (the 0.5.x node always sends one, src/accord_duty.rs:582-591), so Cosign stays enabled after adoption and a further holder''s press sends the adopted partial again'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/DutyConferralViewModel.kt
  open_while: 'result\.partial\?\.let \{ _partial\.value = it \}'
- id: cosign-no-confirm
  card: 'the co-signature that can adopt the grant puts the duty edge down at the federation, which CC''s cell confirms (trust:{job}:{version} authorize, provisional), so Cosign opens a confirm sheet that states the grant (subject, duties, depth), the holder and the USB folder, and the sheet''s confirm sends (section 2.1)'
  code: 'btn_duty_cosign calls viewModel.cosign() at the press; no sheet stands in front of it'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/DutyConferralScreen.kt
  open_while: 'onClick = \{ viewModel\.cosign\(\) \}'
  decides: 'whether the YubiKey touch is itself the confirm (confirm: step): Eric / CIRISConstitution (the same question as CSD-068 and CSD-069 provision-no-confirm)'
- id: partial-outlives-form
  card: 'the held partial was signed over the subject, duties and depth of its propose; editing any of them lets go of it, so a co-signature never signs values the form no longer shows (CSD5.md L12)'
  code: 'setSubjectKeyId, toggleDuty and setDelegationDepth change the form and keep the partial; Cosign then signs the partial''s subject, duties and depth while the form shows the new ones'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/DutyConferralViewModel.kt
  open_while: 'fun setSubjectKeyId\(value: String\) \{\s*_subjectKeyId\.value = value\s*\}'
- id: duty-outcome-by-text
  card: 'a refusal is drawn by its reason id (the 0.5.x node answers `{error, reason_id}`, src/accord_duty.rs:160-166); a call that got no answer (a timeout, no connection, a 5xx) is drawn apart from a refusal as not known, and the token is asked again'
  code: 'propose and cosign throw on any non-2xx with the status and up to 200 characters of the raw body; friendly() picks an English sentence by matching "401", "403", "404" or "timed out" in that text and otherwise draws "<prefix>: <message>", raw body included, in the one duty_error line; two of its sentences say "node" to the person, and the 403 one tells them to sign in as the owner, where the 0.5.x route''s 403 is its loopback guard (src/compose.rs:1959-1961); nothing is read again'
  issue: 'CIRISClient#732'
  cases: 'cosign=failed cosign=refused propose=failed propose=refused'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/DutyConferralViewModel.kt
  open_while: 'private fun friendly\(e: Exception, prefix: String\)'
- id: outcome-out-of-view
  card: 'what a proposal or a co-signature came to is said where the person who pressed looks'
  code: 'duty_error is drawn at the top of the page, above the token''s banner, and Propose and Cosign stand at its end: in a window of 1200 by 800 a refused press changes nothing in view (seen in the app on 2026-12-24)'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/DutyConferralScreen.kt
  open_while: 'testable\("duty_error", said\)[\s\S]{0,260}Token readiness FIRST'
- id: roster-failure-as-none
  card: 'a holder roster not answered yet is said to be read, and one that could not be read is said as such, each apart from a roster the node answered empty'
  code: 'the screen provides no LocalAccordRosterRead, so HolderSignInputs reads ANSWERED and draws "No accord holders on this device yet." while the roster is still being read and for a failed read too; the view model logs the failure and leaves the list empty'
  issue: 'CIRISClient#732'
  cases: 'holders=failed'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/DutyConferralScreen.kt
  open_until: 'LocalAccordRosterRead'
- id: menu-source-unsaid-while-asking
  card: 'the duty menu says it is this app''s own copy whenever it is not the node''s set, which includes before the node has answered'
  code: 'DutySourceLine draws nothing for CatalogueSource.NotLoaded, so until GET /v1/vocabulary answers the compiled list is drawn as if it were the node''s'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/DutyConferralScreen.kt
  open_while: 'CatalogueSource\.Node, CatalogueSource\.NotLoaded -> return'
- id: ladder-source-unsaid
  card: 'the "what this unlocks" read-out says when it is this app''s compiled ladder (GET /v1/operations not answered, or failed)'
  code: 'the read-out is drawn from LadderRung.fallback() until the node answers and after a failed read, under duty.ladder_note, which says the rungs are this device''s own; the view model''s ladderSource is read by no screen'
  issue: 'CIRISClient#732'
  cases: 'ladder=failed'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/DutyConferralScreen.kt
  open_until: 'ladderSource'
- id: source-stale-on-return
  card: 'each visit asks who is conferring afresh and draws the loading line until it is answered'
  code: 'the view model lives as long as the app (CIRISApp.kt:1694); load() asks the family again without clearing the last answer, so on a later visit the family (or the last error) is drawn while the new read is out'
  issue: 'CIRISClient#732'
  cases: 'source=loading'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/DutyConferralViewModel.kt
  open_while: 'if \(!served\(\)\) return@launch\s*runCatching \{ apiClient\.getAccordFamily\(\) \}'
```

**Model.** What this card's writes put down, cited from CIRISConstitution's formal model (pinned in `packaging/model/`) and held to it by `packaging/check_csd_model.py`. The 0.5.x co-signature that reaches the family's quorum puts down a `delegates_to` row on the `trust:confers:v1` dimension (§2.1); the propose and a co-signature short of quorum put down nothing. Who signs that row is the model's cell below, and it is not what the 0.5.x node does (§2.1, "Who signs"); on v62 it is O3.

```yaml csd:model
- act: 'trust:{job}:{version} authorize'
  roles: 'self'
  policy: 'selfAct'
  confirm: 'true'
```

> ## Obsolete on v62: duties come from the trust root, not the accord
>
> Eric's ruling, and CC 4.2.1 line 108: mesh config is the trust root's
> `trust:confers:v1` on the delegation plane, "never the accord's ceremony
> plane". CC 4.2.1's enumeration (lines 74-84) gives accord signatures no duty
> grant. This card's own §3 delta 1 argued exactly this; v62 settles it. v62 is
> also a total re-genesis, so nothing the accord conferred on the earlier mesh
> carries.
>
>
> **Who confers, on CC 3.4.7.3 "Who confers" (audit round 2):** a community's
> authority set confers its duties (`moderate`, `slash`, `takedown`, `review`);
> a reader's trusted root confers capabilities under that root; the accord
> confers only what its charter names (halts, lifecycle, re-bind, bundles). So
> "the trust root" here reads as the trust-root community's (`ciris-canonical`'s)
> authority set for root-scope duties, and each community's own authority set
> for its own: the narrow reading (O14, ruled by Eric 2026-11-21):
> `ciris-canonical`'s authority set covers `infra:serve`, `infra:attest` and the
> root's own room; every other community's duties come from its own authority
> set (CC 3.4.7.3; CC 4.5.4 laws iv and v). A delegation onto a minor-band
> user confers no duty (CC `bf02d42`, `minor_cannot_hold_duty`).
>
> What no longer holds, read everything below as the 0.5.x card:
>
> * **Who confers.** Not "two accord holders" and not `GET /v1/accord/family`
>   ("Conferred by — HUMANITY_ACCORD / humanity-accord"): the conferring
>   authority is the trust root's identity reference (its root community).
> * **The count.** No `quorum:2/3`, no "1 of 2 signatures", and accord seats
>   (`A1`, `A2`, `A3`) are not the conferring set. If the root community's count
>   applies, it is that community's own rule, with m and N as the node reports
>   them, never a literal.
> * **`slash`.** There is no `ConferralPlane::FamilyQuorum` on v62; `slash` too
>   comes from the trust root's delegation plane.
> * **Routes.** `duty/{propose,cosign}` are retired from the accord;
>   `accord/family` and `accord-holders` are retired or re-pointed. There is no
>   route yet for a trust-root `trust:confers:v1` grant: 0.6: pending
>   (CIRISServer, O1).
>
> **OPEN — CIRISConstitution + persist (O3):** who signs a trust root's duty
> grant on v62, and at what count. The candidates are the root community's
> roster under its own rule, or a strict majority of the bundle's holders as
> founders. Persist counts `trust:confers` through `voices::put_counted_row`
> (`edition2/typed.rs:1357-1376`), but no reader names the root's signer set.
>
> **OPEN — Eric / CIRISClient (O3):** the audit recommends moving this card from
> the Accord leaf to the trust-root community (CSD-122/124's root-community
> home) and re-staging it to `sketched` until a route exists, keeping the depth
> control, the vocabulary read and the CC 4.2.1 consent/licence wall. Neither
> the stage nor `numbers.tsv` is changed by this revision.

## 1. Mission (why)

**Two accord holders, in one room, confer a moderation duty on another self —
and the card says on whose behalf, what it unlocks, and how far it travels.**
Serves **CC 4.5.5**: moderation is a delegable *duty*, not a platform- or
fabric-assigned role. A duty nobody can grant is a duty nobody holds, and CC
4.5.4 makes that a hard stop rather than a degradation — a community federates
only while ≥1 member holds a live `moderate` duty, and fails secure otherwise.
This screen is the only surface in the client that can write that edge.

**The three things a signer must know before touching a token, and the card
states all three.** *Who is conferring* — read live from the node
(`GET /v1/accord/family`), never a client constant, because a label the client
hardcodes is a label that can disagree with the substrate. *What it unlocks* —
the enforcement ladder's own rungs, so the operator knows the difference between
"grant moderate" and "grant the authority to de-admit". *How far it travels* —
one control, not a switch plus a number, because "may not delegate, depth 3" is
a sentence a two-control form can produce and a person cannot mean.

**A duty conferral is a grant, and CC bounds who may make one.** The
enforced-admission rule (CC 4.5.5) admits a moderation action only when a live
`delegates_to` chain reaches the actor from a root that *holds the duty over the
target* and is steward-bound, depth ≤ 5 (CC 4.1.1). So the interesting question
about this screen is not whether it composes — it is whether the authority it
names is one CC lets that authority confer. §3 answers it, and the answer is
partly no.

## 2. Surface (what)

```yaml csd:surface
surface: null                     # NOT a NavSurface
flow_only: true                   # no sidebar row reaches it
screen: DutyConferral             # `object DutyConferral : Screen()` — CIRISApp.kt:7418
entry: Accord's `onConferDuty` (CIRISApp.kt:4681), the `[+ New]` menu's confer_duty, enabled once a family exists and offered on edition 1 only (AccordScreen.kt:288-297, AccordEditionGate)
exit: back to `Screen.Accord` (CIRISApp.kt:4655, :4666) — it interrupts, it does not relocate
```

No nav hop. `DutyConferral` is in `FLOW_ONLY` (`testing/gate/screen_atlas.py:41`)
and in `docs/atlas.json`'s `flow_only`. Its de-facto placement is a leaf of
Accord — **More › rules**, `destination_more -> nav_more_rules ->
nav_epistemic_accord` (CSD-149 §2.7) — and `navSurfaceForScreen` keeps
that card lit while the screen is open (`CIRISApp.kt:7586`), which is the right
shape: conferring a duty is something you do *from* the accord, not a
destination beside it.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: accord:family
    use: display-only
    type: string
    example: "humanity-accord"
    renders: "'Conferred by — HUMANITY_ACCORD / humanity-accord'. RESERVED (accord_holder-only, CC 3.4.1): the client reads the family the node names and never asserts one. First on the card, before anything the operator fills in, because it is the one fact they cannot change"
    tag: duty_source_name
  - ceg: x_private:family_consensus_protocol
    use: display-only
    type: string
    example: "quorum:2/3"
    renders: "'Adopted at quorum:2/3 — this grant does nothing until that many distinct seats have signed it', or the entrenched wording when the family says the threshold is fixed. The accord's own string, verbatim (0.5.x only: v62 has no family and no quorum:2/3; see the banner)"
    tag: duty_source_quorum
  - ceg: x_private:family_live_seats
    use: display-only
    type: "list[string]"
    example: ["A1", "A2", "A3"]
    renders: "'3 live seats: A1, A2, A3' — admitted minus revoked, so a removed holder stops counting at the moment they are removed rather than at the next client release"
    tag: duty_source_seats
  - ceg: x_private:subject_key_id
    use: emit
    type: string
    example: "eric-moore-v2-portable-a41f…"
    renders: "'Subject fed-ID (key_id)' — the self the duty is conferred ON, prefilled with this node's bound owner so the first and commonest conferral is not a 50-character retype"
    tag: input_duty_subject
  - ceg: x_private:delegated_scope_set
    use: emit
    type: "list[string]"
    example: ["moderate", "takedown"]
    renders: "one checkbox per duty the NODE serves (`GET /v1/vocabulary` → `delegation_scope.moderation`, seven at persist v48: consent_revocation, moderate, takedown, review, slash, license, grant), a SET not a choice — one grant, one ceremony, several duties. `ALL_DUTIES` is display order only; a served member this app has no sentence for is offered under its token (`duty.verb_unknown`). Empty selection says so in the error tone: 'A grant with no scope confers nothing', and propose refuses it"
    tag: chk_duty_box_moderate
  - ceg: x_private:duty_menu_source
    use: display-only
    type: "enum[node,not_on_this_node,unreadable]"
    example: "not_on_this_node"
    renders: "said only when the menu is NOT the node's own set: 'This device doesn't publish its list of duties, so this list is this app's own copy and may be missing duties this device accepts' — in the error tone, because a compiled list shown as the node's is the drift the route exists to end"
    tag: duty_vocabulary_fallback
  - ceg: "moderation:{allegation_type}"
    bind: {allegation_type: harassment}
    use: display-only
    type: string
    example: "moderation:harassment"
    renders: "what ticking `moderate` authorizes the subject to emit on the delegator's behalf (CC 4.5.5 table). Named in the checkbox's own sentence, not in a footnote"
    tag: chk_duty_box_moderate
  - ceg: "reconsideration:{grounds}"
    bind: {grounds: new_evidence}
    use: display-only
    type: string
    example: "reconsideration:new_evidence"
    renders: "what `review` authorizes — an appeal, filed on the delegator's behalf. Of the ladder it unlocks only tier 0 (`annotate`; 0.5.255 src/operations_catalogue.rs:93-96), and the card says so rather than folding it into the enforcing rungs"
    tag: chk_duty_box_review
  - ceg: "slashing:{outcome}"
    bind: {outcome: proven_rogue}
    use: display-only
    type: string
    example: "slashing:proven_rogue"
    renders: "the tier-3/4 rungs `slash` unlocks: 'tier 3 · descend (also requires a QUORUM)', 'tier 4 · de-admit / re-admit, refuse-writes / accept-writes'"
    tag: "duty_ladder_duty.ladder_t4"
  - ceg: "quarantine:{state}"
    bind: {state: quarantined}
    use: display-only
    type: string
    example: "quarantine:quarantined"
    renders: "'tier 2 · quarantine / un-quarantine', listed under `slash` and not under `moderate` — the FSD ladder and persist's admission door disagree here, and the substrate wins, because showing it under `moderate` would promise a rung the gate refuses"
    tag: "duty_ladder_duty.ladder_t2"
  - ceg: "consent:{kind}"
    bind: {kind: revocation}
    use: display-only
    type: string
    example: "consent:revocation"
    renders: "what `consent_revocation` authorizes — revoking consent on the delegator's behalf. RESERVED (CC 3.4.5). This is the row §3 objects to: CC 4.2.1 says accord authority cannot reach the consent plane, and this grant is rooted in the accord family. Since 2026-09-27 the box is SHOWN AND DISABLED with that sentence under it (`duty_not_conferrable_consent_revocation`); `license` and `grant` (the licensure plane) are walled the same way. The node admits all three; the client is where the constitution is said"
    tag: chk_duty_box_consent_revocation
  - ceg: x_private:sub_delegation_depth
    use: emit
    type: "enum[leaf,1,2,3,4,5,unbounded]"
    example: "2"
    renders: "one dropdown carrying the (sub_delegation, depth) PAIR — 'Leaf — may act, may not delegate further' … '5 further hops' … 'Unbounded (global rail: 5)'. Every option is on the menu; nothing hides behind 'advanced', because the operator is choosing how far their own authority travels"
    tag: input_duty_depth
  - ceg: "hardware_custody:{platform}"
    bind: {platform: yubikey}
    use: display-only
    type: string
    example: "YUBI DETECTED — FIPS COMPLIANT — 9C PROVISIONED — READY TO PROCEED"
    renders: "the token-readiness banner, placed FIRST because the ceremony cannot start without it and learning that from a failed signature wastes two people's time. Tagged as a block since 2026-09-27; its copy is still the shared banner's hardcoded English (AccordCeremonyScreen.kt:553-620, CSD-068's file), so a non-English reader still cannot read it"
    tag: duty_yubikey_banner
  - ceg: x_private:scrub_count
    use: display-only
    type: int
    example: 1
    renders: "'1 of 2 signatures', monospace. Below quorum: 'Not conferred yet — hand the partial to the next holder to cosign' (0.5.x only: on v62 the count is the trust root's rule, OPEN O3, with m and N from the node)"
    tag: duty_scrub_count
  - ceg: "trust:{job}:{version}"
    bind: {job: confers, version: v1}
    use: display-only
    type: string
    example: "moderate conferred on eric-moore-v2…; sub-delegation: 2 hops"
    renders: "the adopted grant, in the NODE's own words. RESERVED — this is the edge the ceremony writes (`TRUST_CONFERS_DIMENSION`, CIRISPersist `federation/trust_root.rs:190`), and the client renders the sentence the node signed rather than the one the form implied"
    tag: duty_conferred
```

**The near-miss worth naming: `duty:{kind}` is the wrong family, and the checker
cannot tell you.** `duty:moderate` resolves cleanly against the pinned registry
— and it is not what this screen writes. `duty:{kind}` is CC 3.1.1's
licence-obligation family ("attribution, share-alike, carry-restrictions-
downstream"). A moderation duty is not an attestation in that family at all; it
is a `delegated_scope` token inside a `delegates_to` row whose dimension is
`trust:confers:v1`. A CSD that bound `duty:{kind}` here would validate green and
be wrong about what the surface moves, which is why `x_private:
delegated_scope_set` carries the set and the `trust:*` row carries the edge.

**`accord:*` resolves for ids CC never names and refuses the ones it does.**
`accord:family` above passes; `accord:lifecycle:active` and
`accord:invoke:notify:{id}` — both named verbatim at CC 4.2.1 — do **not**, because
`check_csd_v3.py:87` requires `len(segments) == len(parts)` and treats the `*`
as one segment. The registry's own `_meta` calls that class "the `*` tail; not a
segment value". A wildcard that matches exactly one segment is a tail rule
implemented as a placeholder. See §5.

```yaml csd:states
populated: {tag: duty_conferral_card, renders: "the source card naming the family, one checkbox per served duty, the ladder read-out, the depth control, the holder inputs, Propose / Cosign, and the signature counter"}
empty:     {tag: duty_source_absent, renders: "THE NODE ANSWERED AND THERE IS NO ACCORD FAMILY — 'This device knows no accord family yet, so there is no authority to confer from. Nothing is broken; nothing can be conferred until one exists.' In the neutral tone"}
loading:   {tag: duty_source_loading, renders: "'Reading the conferring authority from this device…'"}
error:     {tag: duty_source_error, renders: "the node's own refusal, bold and in error colour, with 'Nothing can be conferred until this device can name who is granting it.' The top-of-card banner `duty_error` carries the propose/cosign failure separately"}
```

**`empty` and `error` are two tags, two colours and two sentences.** The
ViewModel's comment on the 404 is the specification: "a THIRD state, distinct
from both success and failure … conflating it with a transport error would send
the operator debugging a network that is working fine". The 404 sets
`sourceAbsent`, the card draws it in the neutral tone under its own tag, and
`ModerationCatalogueTest.no_accord_family_is_empty_not_error` pins it.

### 2.1 The screen as a function of its inputs (CSD/5)

The screen as built: the 0.5.x accord conferral on an edition-1 node, and the edition
note on every other node. Which mesh the node is on is `edition`, read once from
`GET /v1/federation/conformance` when the node URL is set (`"edition": 2` is 0.6, no
member is 0.5.x; never the version string) and handed to the router, which draws this
screen only where `AccordEditionGate.offersNewAction("confer_duty", …)` holds, edition 1
(`CIRISApp.kt:4651-4668`), and `AccordEditionNoticeScreen` in its place otherwise. CC's
registry has no `edition` context key, so the blocks hold it as a local, as CSD-068 §2.3
and CSD-069 §2.4 do. The surface id is the flow id `duty` (the screen is no NavSurface,
§2), so the derived tags are `prefix_duty_instance`, which keeps the code's
`btn_duty_back`, `btn_duty_propose`, `btn_duty_cosign` and `input_duty_subject` as they
are.

**Reading the blocks.** On `other` only the edition note and its back are drawn. On
`one` the screen is one form under three read-outs. At the top, who is conferring (the
accord family the node names) and whether the holder's token is ready; then the
conferral: the subject, the duties as a set with the rungs they unlock, and the depth;
then the signing holder (picked from the node's roster), the USB folder and the PIN;
then Propose and Cosign; then the signature status. Propose has the holder's token sign
the first scrub of a new conferral and hands the partial back to the app. Cosign has the
next holder's token add a scrub to the partial the app holds; the answer says whether
it is still short of the family's quorum (`short`) or the grant is adopted (`adopted`). Both wait for
a YubiKey touch, so each is a write in flight, and while either runs the subject, the
duties, the depth and both buttons are disabled and a spinner is drawn. The blocks state
what the screen does when it is right; where the Kotlin does something else, an entry in
`csd:code_gaps` (top of this file) says what it does instead. Every node-side claim
below is **read from source**: CIRISServer v0.5.255 (`gh api
…/contents/src/<file>?ref=v0.5.255`) for edition 1, v0.7.5's route list for edition 2,
where this screen asks and sends nothing. No flow has driven the screen past its first
step (§5).

**What the person picks, as the model keeps it.** The duty set is held as `ticked`:
`none`, `emits` (only duties no rung of the ladder carries) or `enforces` (at least one
duty a rung carries). It starts `enforces`: the view model ticks `moderate`, which the
0.5.255 ladder puts on tier 1 (`src/operations_catalogue.rs:102-114`, the throttle rows). Which
duty a rung carries is the node's table, not this card's. The depth is held as `leaf`,
`hops` (one of the bounded choices) or `unbounded`, the three shapes the node tells
apart (`src/accord_duty.rs:43-56`, `:198-207`). The subject prefill from
`GET /v1/setup/owned-nodes` is a read whose answer the model does not carry: the
person's edit of the field stands for it, as CSD-068 lets the folder chooser's pick
stand for an edit.

**The rows and their confirms.** Propose puts nothing on any node: the 0.5.255 handler
stamps the conferral, has the holder sign it and returns the partial, "deliberately NOT
put here" (`src/accord_duty.rs:347-429`), so it is `row: null` and one step. A
co-signature short of the family's quorum also puts nothing (`:500-518`). The
co-signature that meets it has the node put the row: a `delegates_to` attestation at the
federation scope on the `trust:confers:v1` dimension, carrying the duties as its scope
(`:171-208`, `:354-370`, `:538-554`). That is the registry's `trust:{job}:{version}`
("the trust-root grant and acceptance edges, carried as dimension values on delegates_to
rows"), not `self:delegates_to` (a closed label that "confers nothing"), and the act
`csd:model` binds is its `authorize`. Placed at the federation from a screen of no
circle (`entered_at: self`), it widens, so the cell confirms it. The model's write is
one: it carries the confirm of the co-signature that adopts, which over-confirms one
that falls short (never under). The `confirm:` is **provisional**: the 0.5.x row is read
onto that family by this card, and on v62 the accord confers no duty at all (the banner
above; O3). Whether the YubiKey touch is itself the confirm (a `confirm: step` write) is
**OPEN — Eric / CIRISConstitution**, the question CSD-068 and CSD-069 leave open for
provisioning. The blocks put a sheet in front of Cosign; the Kotlin sends at the button
(gap `cosign-no-confirm`).

**Who signs, and where the model and the 0.5.x node differ.** The model's cell for
`trust:{job}:{version} authorize` names `self` as the signer under `selfAct`
(`csd:model` above). The 0.5.x node has accord holders sign the row, the proposing
holder as its attester and each further holder as a scrub, and adopts it only at the
accord family's own quorum, read from the family at use (`src/accord_duty.rs:18-37`,
`:221-228`; `src/accord_provision.rs:2458-2471`). On v62, who signs a trust root's duty
grant, and at what count, is O3 (the banner). The three are not reconciled here: the
card cites the model as pinned, draws the counts the node sends (`scrub_count`,
`quorum_needed`), and the difference is recorded for the CIRISConstitution owner.

**Outcomes.** Every refusal of the two writes carries a reason id: the 0.5.255 handler
answers `{error, reason_id}` (`src/accord_duty.rs:160-166`), a 400 for a request it
cannot read or a partial whose hash does not match its envelope
(`accord.duty.bad_request`, `no_duty`, `unknown_duty`, `no_subject`,
`depth_over_rail`, `depth_without_delegation`, `:270-345`; on cosign also
`canonicalize` and `partial_tampered`, `:443-467`), a 409 for a custody that opens as another holder or a holder
who has already signed (`holder_identity_mismatch`, `already_signed`, `:384-398`,
`:473-487`), a 422 when persist refuses the grant at quorum (`accord.duty.refused`,
`:540-554`), and the custody's own 400 (`accord.duty.holder_custody`, `:253-259`). A 5xx
(`sign_failed`, `assemble`, propose's `canonicalize`, which is a 500 there (`:372-378`),
the custody's 500, and the 501 `pkcs11_required` of a build
without the feature, `:230-241`) is held as no answer, as L3 asks, though the 501 is in
fact definite. The route is loopback-only (`src/compose.rs:1959-1961`), and its 403 to
an off-host caller is a text body with no id (`src/auth/loopback.rs:44-57`); the app
asks this device's own node (`CIRISApiClient.LOCAL_NODE_URL`), so it is not modelled.
The code draws none of these by its id (gap `duty-outcome-by-text`).

**What the blocks leave out.** (a) What is drawn from a write's answer beyond its kind:
the counts in the signature line and the node's read-back of the adopted grant
(`CSD5.md` §6 item 2). (b) The token banner's lines beyond its state, and the banner's
Re-check, whose Kotlin is CSD-069's (`YubiKeyStatusBanner`, `AccordCeremonyScreen.kt`):
that file is not named under `kotlin:`, so `token` claims only this file's wrapper
(`duty_yubikey_banner`) and `recheck` derives a tag with no `was:`. (c) The edition note
and its back, drawn by `AccordScreen.kt`, whose tags CSD-068 claims; this card does not
name that file, so `edition_note` and `edition_back` derive tags with no `was:`. (d) The
view model lives as long as the app (`CIRISApp.kt:1694`): a held partial, an adopted
status and the last answers survive leaving and coming back; the blocks end the run at
back (gap `source-stale-on-return` for what that leaves on screen). (e) The shell: inside
the destinations shell the screen's own back is not drawn and the shell's `btn_nav_back`
stands for it. (f) Each duty's own sentence, the order of the menu, and which tiers are
listed: the menu and the walled-duty sentence are drawn once per duty (`per: duty`), the
rungs once per tier (`per: tier`). (g) A ticked duty the node stops serving is unticked
when the menu is read (`loadCatalogues`); at 0.5.255 the served set holds every duty
this app lists, so it never happens there. (h) The depth menu's items
(`menu_duty_depth_*`, built in a list the tag scan does not read), which the depth
Choice stands for. (i) A partial handed over from another device: the view model has
`setPartial`, and no control calls it, so the second holder signs on this device. (j) The
holder inputs are the shared `HolderSignInputs` (`ui/components/AttestationSheets.kt`), which
CSD-067's holder sheets also draw and whose tags are templates on the `tagPrefix` the caller
passes (`"duty"` here, `DutyConferralScreen.kt:473-482`). That file is not named under
`kotlin:`, so the gate does not scan it: the `was:` of `holder`, `usb`, `pin`, `browse` and
`pin_toggle` name the `_duty` tags it draws for this screen, read from the Kotlin by hand.
None of them collides with a tag CSD-067, CSD-068 or CSD-069 claims.

**Lines the code draws that the model never reaches.** `txt_duty_pending_on_this_node`
("Delegating a duty isn't available on this device yet") is drawn when the view model
read edition 2 at a call, and the error line's `duty.edition_unread` when it read
neither edition; the router never draws this screen on either, so neither line can be
seen. And `HolderSignInputs` draws `input_scrub_key_label_duty` only where a 0.6 halt or
drill provides a key label (`LocalAccordKeyLabel`); this screen provides none. The three
are in the fence below, which the gate reads only for their ids. Whose: this card's
Kotlin (CIRISClient). What moves them: the edition lines leave the view model (the
router already decides), or the screen is drawn on edition 2 once a v62 route for a
duty grant exists (0.6: pending (CIRISServer), O1/O3), and then they are modelled.

```yaml csd5-draft
instances:
  - {id: pending_on_this_node, primitive: FieldRow}
  - {id: input_scrub_key_label_duty, primitive: Field}
```

```yaml csd:inputs
context: []
local:
  # Which mesh the node is on. The app reads GET /v1/federation/conformance once, when the node URL is
  # set, and its router draws this screen (edition 1) or the edition note (anything else) before the
  # screen is drawn (CIRISApp.kt:4651-4668; AccordEditionGate.offersNewAction). CC's registry has no
  # `edition` context key, so it is a local the probe act below sets, as on CSD-067, CSD-068, CSD-069.
  edition:   {type: enum, values: [one, other]}
  # The self the duty is conferred on (DutyConferralViewModel.subjectKeyId).
  subject:   {type: text}
  # The duty set (see "What the person picks"): empty, only duties no rung carries, or at least one a
  # rung carries. The view model starts with `moderate` ticked.
  ticked:    {type: enum, values: [enforces, emits, none]}
  # The (sub_delegation, depth) pair, one control: leaf, a bounded number of hops, or the rail.
  depth:     {type: enum, values: [leaf, hops, unbounded]}
  # The signing holder, picked from the node's roster (HolderSignInputs), the ML-DSA USB folder and the
  # optional PIV PIN. The PIN is cleared after every scrub that lands (clearPinBetweenHolders).
  holder:    {type: enum, values: [none, picked]}
  usb:       {type: text}
  pin:       {type: text}
  # The conferral the app holds: nothing, a partial short of quorum, or the adopted grant.
  conferral: {type: enum, values: [none, partial, adopted]}
  # The last write's ending when it did not land: the node's refusal (keyed on the reason_id every
  # 0.5.255 refusal carries, src/accord_duty.rs:160-166), or no answer (a timeout, no connection, a 5xx).
  outcome:   {type: enum, values: [none, refused, unknown], keyed_on: reason_id}
reads:
  # GET /v1/accord/family: 0.5.255 src/accord.rs:1068-1092 (route :2902), not owner-gated. 200
  # `{family_key_id, family_name, consensus_protocol, entrenched, founded_at, members}` (:1080-1091), the
  # members being the live seats (admitted minus revoked, :1074-1079): `found`. 404
  # `{error: "no HUMANITY_ACCORD family yet"}` (:1071) on a family-less store: not `found`, the empty
  # state (the client reads any 404 as "no family", CIRISApiClient.getAccordFamily). persist seeds the row at
  # boot (:1061-1067), so that is rare. 503 `{error: "store: ..."}` (:1072, :1078) is no answer. Not served
  # on 0.7.5 (not in routes.tsv); never asked there (load() returns before it off edition 1).
  family:
    of: []
    via: {verb: GET, path: /v1/accord/family}
    carries:
      found: {type: bool, facet: data}
  # GET /v1/vocabulary, ungated: 0.5.255 src/vocabulary_surface.rs:50 (ROUTE), body :61-79, router :85-89,
  # mounted src/compose.rs:1589. Always 200, `delegation_scope.moderation` being persist's own non-empty
  # set, so an answer is always the node's menu. A node older than the route answers a bare 404, which the
  # code draws as the same fallback line with its own sentence; that is below this card's floor and not
  # modelled. Served on 0.7.5 too (routes.tsv:242).
  vocab:
    of: []
    via: {verb: GET, path: /v1/vocabulary}
  # GET /v1/operations, ungated: 0.5.255 src/operations_catalogue.rs:209 (handler), :231 (router), mounted
  # src/compose.rs:1592. Always 200 with the graded rows; review carries tier 0 (annotate, :93-96), moderate
  # tier 1 (:102-114), slash tiers 2 to 4 (:120-177).
  ladder:
    of: []
    via: {verb: GET, path: /v1/operations}
  # GET /v1/accord/yubikey-status, loopback-only: 0.5.255 src/accord_provision.rs:895-897 (handler),
  # :3000-3001 (route). Always 200: `{detected: false, ready: false, hint}` when ykman cannot run or sees no
  # PIV token (:901-922, absent); `{detected: true, ..., ready}` otherwise, ready iff FIPS, a slot-9c key,
  # its certificate and a PKCS#11 module not known to be too old (:988-991). Asked on entry and from
  # Re-check, of this device's own node.
  yubikey:
    of: []
    via: {verb: GET, path: /v1/accord/yubikey-status}
    carries:
      token: {type: enum, values: [absent, detected, ready]}
  # GET /v1/accord-holders: 0.5.255 src/accord.rs:665-726 (route :2875). 200 `{threshold,
  # family_established, seat_count, holders, registered_total, registered}`; `holders` is the live family
  # roster (:683-707), empty when no roster resolves: `any`. 503 `{error: "store: ..."}` (:681, :705) is no
  # answer. Asked on edition 1 only (DutyConferralViewModel.load). Not served on 0.7.5.
  holders:
    of: []
    via: {verb: GET, path: /v1/accord-holders}
    carries:
      any: {type: bool, facet: data}
  # GET /v1/setup/owned-nodes, loopback-only (0.5.255 src/auth/bootstrap.rs:1904-1906, handler :1797-1815):
  # the owner whose key prefills the subject when it is blank. Nothing on screen depends on its answer in the
  # model (see "What the person picks").
  owner:
    of: []
    via: {verb: GET, path: /v1/setup/owned-nodes}
writes:
  # POST /v1/accord/duty/propose, loopback-only, edition 1 only. 0.5.255 src/accord_duty.rs:270-430, route
  # :662. Refusals and no answer: see "Outcomes" above. 200 `{partial, scrub_count, quorum_needed,
  # adopted: false}` (:419-428): the holder's scrub over the stamped conferral, which the node does not put
  # (:416-418). Nothing on any node, so no row and one step. Not served on 0.7.5; never sent there.
  propose:
    via: {verb: POST, path: /v1/accord/duty/propose}
    sends: [subject, ticked, depth, holder, usb, pin]
    row: null
    confirm: false
    in_flight: true
  # POST /v1/accord/duty/cosign, loopback-only, edition 1 only. 0.5.255 src/accord_duty.rs:432-593, route
  # :663. The partial rides from what the app holds, byte for byte. 200 short of quorum: the advanced
  # partial, `adopted: false`, nothing put (:500-518): `short`. 200 at quorum: the row put through the
  # authored door, `adopted: true` with the node's read-back (:538-591): `adopted`. The row: the duty edge,
  # `delegates_to` at the federation on trust:confers:v1 (see "The rows and their confirms").
  # PROVISIONAL confirm: the 0.5.x row is read onto this family by this card, the signer differs from the
  # model's cell (see "Who signs"), and on v62 the accord confers no duty (O3). Whether the YubiKey touch
  # is the confirm is open (Eric / CIRISConstitution). Not served on 0.7.5; never sent there.
  cosign:
    via: {verb: POST, path: /v1/accord/duty/cosign}
    sends: [holder, usb, pin]
    row: {family: "trust:{job}:{version}", verb: authorize, scope: federation}
    entered_at: self
    confirm: true
    in_flight: true
    answers: [short, adopted]
defs:
  form:   "edition = one"
  # A call is out: the view model's inProgress.
  busy:   "propose = pending or cosign = pending"
  signer: "holder = picked and usb != blank"
  ready:  "subject != blank and ticked != none and signer"
```

```yaml csd:view
flow: duty
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/DutyConferralScreen.kt
  # The YubiKey banner with its Re-check is drawn by this file and shared (YubiKeyStatusBanner).
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AccordCeremonyScreen.kt
instances:
  # Off edition 1 the router draws AccordEditionNoticeScreen (AccordScreen.kt) in place of this screen
  # (see (c) above: the Kotlin tag is CSD-068's).
  - {id: edition_note, primitive: FieldRow, present: "edition = other"}
  # Who is conferring: the accord family the node names. The card's surface carries the state; the
  # loading line is drawn before the read is asked too (load() runs as the screen opens).
  - id: source
    primitive: StateBlock
    of: family
    present: form
    states:
      idle:      "family = idle"
      loading:   "family = pending"
      error:     "family = failed"
      empty:     "family = ok and not family.found"
      populated: "family = ok and family.found"
    was: {root: duty_source_card, idle: duty_source_loading, loading: duty_source_loading, error: duty_source_error, empty: duty_source_absent}
  - {id: source_name, primitive: FieldRow, present: "form and family = ok and family.found", was: duty_source_name}
  - {id: source_key_id, primitive: FieldRow, present: "form and family = ok and family.found", was: duty_source_key_id}
  - {id: source_quorum, primitive: FieldRow, present: "form and family = ok and family.found", was: duty_source_quorum}
  - {id: source_seats, primitive: FieldRow, present: "form and family = ok and family.found", was: duty_source_seats}
  # The token banner (YubiKeyStatusBanner; see (b) above): its state.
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
    was: {root: duty_yubikey_banner}
  # The node refused the last write (by its reason id), or no answer came: two lines. The code draws both,
  # and its own press-time checks, in duty_error (gaps duty-outcome-by-text, checks-at-press).
  - {id: error, primitive: FieldRow, present: "form and outcome = refused", was: duty_error}
  - {id: not_known, primitive: FieldRow, present: "form and outcome = unknown"}
  # The conferral card: the subject, the duties, what they unlock, the depth.
  - {id: conferral_card, primitive: CardShell, present: form, was: duty_conferral_card}
  # Editing what the held partial was signed over lets go of it (gap partial-outlives-form).
  - {id: subject, primitive: Field, var: subject, present: form, enabled: "not busy", on_change: [{drop: [conferral]}]}
  # Said whenever the menu is this app's own copy: not yet answered, or the read failed (gap
  # menu-source-unsaid-while-asking for the first).
  - {id: menu_fallback, primitive: FieldRow, present: "form and vocab != ok", was: duty_vocabulary_fallback}
  # One row per duty: the row and its checkbox. A duty the accord may not confer (consent_revocation,
  # license, grant; CC 4.2.1) is drawn disabled with its sentence; the model checks one element.
  - {id: duties, primitive: Choice, var: ticked, present: form, enabled: "not busy", on_change: [{drop: [conferral]}], was: ["chk_duty_$verb", "chk_duty_box_$verb"]}
  - {id: walled, primitive: FieldRow, per: duty, present: form, was: "duty_not_conferrable_$verb"}
  - {id: verbs_none, primitive: FieldRow, present: "form and ticked = none", was: duty_verbs_none}
  # What the ticked duties unlock: one line per tier a rung of the ticked scope is on, or none.
  - {id: tier, primitive: FieldRow, per: tier, present: "form and ticked = enforces", was: "duty_ladder_t$tier"}
  - {id: ladder_none, primitive: FieldRow, present: "form and ticked != enforces", was: duty_ladder_none}
  # Said whenever the ladder is this app's compiled one. Not drawn by the code (gap ladder-source-unsaid).
  - {id: ladder_fallback, primitive: FieldRow, present: "form and ladder != ok"}
  - {id: depth, primitive: Choice, var: depth, present: form, enabled: "not busy", on_change: [{drop: [conferral]}], was: input_duty_depth}
  # The signing holder: the roster dropdown (its items are the node's holders), the USB folder and the PIN.
  - {id: holder_card, primitive: CardShell, present: form, was: duty_holder_card}
  - {id: holder, primitive: Choice, var: holder, present: form, enabled: "holders = ok and holders.any", was: [dd_scrub_holder_duty, "mi_scrub_holder_duty_$h"]}
  # The dropdown's one line when there is nothing to pick: the roster is still being read, the node listed no
  # holder, or the roster could not be read. The code draws the second for all three (gap
  # roster-failure-as-none).
  - {id: holder_asking, primitive: FieldRow, present: "form and holders != ok and holders != failed"}
  - {id: holder_none, primitive: FieldRow, present: "form and holders = ok and not holders.any"}
  - {id: holder_unread, primitive: FieldRow, present: "form and holders = failed"}
  - {id: usb, primitive: Field, var: usb, present: form, was: input_scrub_usb_duty}
  - {id: pin, primitive: Field, var: pin, present: form, was: input_scrub_pin_duty}
  # The spinner beside the buttons while a call (and its YubiKey touch) is out.
  - {id: progress, primitive: FieldRow, present: "form and busy"}
  # The co-signature's confirm: what the grant puts down (on whom, which duties, how far they travel; the
  # held partial was signed over exactly these, since editing any of them lets go of it), who signs and from
  # which folder, before the token is asked. The PIN is sent from its masked field and not echoed. Not drawn
  # by the code (gap cosign-no-confirm).
  - id: cosign_confirm
    primitive: ConfirmSheet
    while: "form and conferral = partial and signer and not busy"
    shows: [subject, ticked, depth, holder, usb]
    confirm:
      - set: {outcome: none}
      - issue: cosign
        on_ok:
          short:   [{set: {conferral: partial, pin: blank}}]
          adopted: [{set: {conferral: adopted, pin: blank}}]
        on_refused: [{set: {outcome: refused}}]
        on_fail:    [{set: {outcome: unknown}}, {ask: yubikey}]
    cancel: []
  # The signature status: nothing proposed yet, or the counts the node sent and what they mean.
  - {id: status_card, primitive: CardShell, present: form, was: duty_status_card}
  - {id: not_started, primitive: FieldRow, present: "form and conferral = none", was: duty_not_started}
  - {id: signatures, primitive: FieldRow, present: "form and conferral != none", was: duty_scrub_count}
  - {id: pending, primitive: FieldRow, present: "form and conferral = partial", was: duty_pending}
  - {id: adopted, primitive: FieldRow, present: "form and conferral = adopted", was: duty_adopted}
  - {id: conferred, primitive: FieldRow, present: "form and conferral = adopted", was: duty_conferred}
```

```yaml csd:acts
acts:
  # The app hands the screen the edition it probed when the node URL was set, before anything is asked. A
  # node it reads as edition one is the starting state; this is the other.
  - id: edition_probed_other
    present: "edition = one and yubikey = idle and propose = idle and cosign = idle"
    effect: [{set: {edition: other}}]
  # The screen's own back, and the edition note's.
  - {id: back, present: form, effect: [{leave: true}]}
  - {id: edition_back, present: "edition = other", effect: [{leave: true}]}
  # The app's reads as the screen opens (DutyConferralViewModel.load, one after another in the code; the
  # model lets them answer in any order). Drawn by no control.
  - {id: load_family, present: "form and family = idle", effect: [{ask: family}]}
  - {id: load_vocab, present: "form and vocab = idle", effect: [{ask: vocab}]}
  - {id: load_ladder, present: "form and ladder = idle", effect: [{ask: ladder}]}
  - {id: load_token, present: "form and yubikey = idle", effect: [{ask: yubikey}]}
  - {id: load_holders, present: "form and holders = idle", effect: [{ask: holders}]}
  - {id: load_owner, present: "form and owner = idle", effect: [{ask: owner}]}
  # Re-check, on the token banner (its Kotlin is CSD-069's; see (b) above).
  - {id: recheck, present: form, effect: [{ask: yubikey}], was: btn_yubikey_recheck}
  # Browse opens the platform folder chooser, which fills the USB field; the field's edit stands for it.
  - {id: browse, present: form, effect: [], was: btn_scrub_browse_duty}
  # Show or hide the PIN as typed.
  - {id: pin_toggle, present: form, effect: [], was: btn_scrub_pin_toggle_duty}
  # Propose: one step, no row (see above). Offered once the form is filled and no call is out. The reason
  # is the status card's sentence, the closest the bundle has ("fill in the conferral and propose"); it is
  # wrong after a first propose and while a call runs, and the code draws none (gap checks-at-press).
  - id: propose
    present: form
    enabled: "ready and not busy"
    reason: duty.not_started
    effect:
      - set: {outcome: none}
      - issue: propose
        on_ok:      [{set: {conferral: partial, pin: blank}}]
        on_refused: [{set: {outcome: refused}}]
        # Nothing was put, so nothing can be read back; the token is asked again (is it still there).
        on_fail:    [{set: {outcome: unknown}}, {ask: yubikey}]
  # Cosign: opens the confirm (see above). Offered while a partial short of quorum is held, a holder and a
  # folder are given and no call is out. The reason is true when nothing is proposed yet and wrong otherwise
  # (gaps checks-at-press, cosign-after-adopted).
  - {id: cosign, present: form, enabled: "conferral = partial and signer and not busy", reason: duty.not_started, effect: [{open: cosign_confirm}]}
```

**Parts.** The screen holds four things that share nothing but the edition: who is
conferring (the family read), whether the duty menu is the node's (the vocabulary
read), whether the ladder is the node's (the operations read), and the form with its
two writes, the token, the roster and the ladder lines the ticked duties choose. The
owner read is a part of its own; nothing draws it. Each part is explored on its own
with the edition free (`CSD5.md` §7.2).

```yaml csd:parts
crossings: [edition]
parts:
  source:
    inputs: [edition, family]
    instances: [source, source_name, source_key_id, source_quorum, source_seats, load_family]
  menu:
    inputs: [edition, vocab]
    instances: [menu_fallback, load_vocab]
  ladder:
    inputs: [edition, ladder]
    instances: [ladder_fallback, load_ladder]
  owner:
    inputs: [edition, owner]
    instances: [load_owner]
  form:
    inputs: [edition, subject, ticked, depth, holder, usb, pin, conferral, outcome, yubikey, holders, propose, cosign, sheet]
    instances: [edition_note, token, error, not_known, conferral_card, subject, duties, walled, verbs_none, tier, ladder_none, depth, holder_card, holder, holder_asking, holder_none, holder_unread, usb, pin, progress, cosign_confirm, status_card, not_started, signatures, pending, adopted, conferred, edition_probed_other, back, edition_back, load_token, load_holders, recheck, browse, pin_toggle, propose, cosign]
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| scrub #1 | `POST /v1/accord/duty/propose` | CIRISServer (`src/accord_duty.rs:648`) | **retired on v62; 0.6: pending (CIRISServer)**: no route yet for a trust-root `trust:confers:v1` grant; not in 0.7.5's route list, and this app sends it to edition-1 nodes only (§2.1). On 0.5.x live — loopback-only, not owner-gated (0.5.255 `src/compose.rs:1959-1961`, router `src/accord_duty.rs:660-665`); `501 accord.duty.pkcs11_required` on a build without the `pkcs11` feature |
| the next holder's scrub | `POST /v1/accord/duty/cosign` | CIRISServer (`src/accord_duty.rs:649`) | **retired on v62; 0.6: pending (CIRISServer).** On 0.5.x live — the partial goes back BYTE-IDENTICAL; the signature covers its exact bytes |
| who is conferring | `GET /v1/accord/family` | CIRISServer (`src/accord.rs:2628`) | **retired on v62** (no family row; the conferring authority is the trust root's identity reference); 0.6: pending (CIRISServer). On 0.5.x live — and a 404 means "no family", not "could not ask" |
| the holder registry | `GET /v1/accord-holders` | CIRISServer (`src/accord.rs:2601`) | **re-pointed on v62 at the bundle's holders, who are not the conferring set**; 0.6: pending (CIRISServer). On 0.5.x live — the same source the quorum is counted from, which is why the holder is a dropdown and not a text box |
| token readiness | `GET /v1/accord/yubikey-status` | CIRISServer (`src/accord_provision.rs:3770`) | live |
| prefill the subject | `GET /v1/setup/owned-nodes` | CIRISServer | live, **loopback-only** — off-host it 403s (CSD-084 measured it on 0.5.190), so on a remote node the subject field is simply blank and the screen does not say why |
| the conferrable vocabulary | `CONFERRABLE_DUTIES` | CIRISPersist `federation/admission.rs:6385` (`DELEGATED_DUTY_SCOPES`, v48.0.0) | live — re-exported, not re-listed (`CIRISServer src/accord_duty.rs:96` is literally `= ciris_persist::federation::admission::DELEGATED_DUTY_SCOPES`, validated `:287-300`). The list is SEVEN: `consent_revocation, moderate, takedown, review, slash, license, grant` (`license` and `grant` since persist v42.0.0). Persist's own doc comment at `admission.rs:6338-6345` gives the reason: "a hand-picked mirror of another crate's vocabulary drifts the moment that vocabulary grows" |
| **the conferrable vocabulary, as the node serves it** | `GET /v1/vocabulary` → `delegation_scope.moderation` | CIRISServer `src/vocabulary_surface.rs:50` (ROUTE), body `:61-79`; **ungated** (`:81-89`), identical on `integ/0.5.218` | **live and READ** (CIRISClient#108): `DutyConferralViewModel.loadCatalogues()` → `CIRISApiClient.getVocabulary` → `dutyMenu(served, ALL_DUTIES)` (`models/NodeCatalogue.kt`). The node serves persist's sets "sourced, never spelled" (`:63`); at the pinned tag `delegation_scope::MODERATION` IS `DELEGATED_DUTY_SCOPES` (`CIRISPersist src/federation/types.rs:1160`), all seven. `ALL_DUTIES` is display order only; a served member it lacks follows under its token; a ticked duty the node stops serving is unticked. A node without the route keeps the compiled five and says so (`duty_vocabulary_fallback`); a failed read likewise. `grep -rn '"license"\|"grant"' commonMain` finds them only in `ACCORD_CANNOT_CONFER`, the CC 4.2.1 wall (next row), never as vocabulary. `NodeCatalogueTest` + `ModerationCatalogueTest` are the issue's acceptance tests |
| **what the accord may not confer** | `ACCORD_CANNOT_CONFER` = `consent_revocation, license, grant` | this client, from CC 4.2.1 ("accord authority cannot reach the consent or licensure planes"; "accord keys cannot sign grants or licenses") | the three are OFFERED (the node serves them) and cannot be TICKED; the sentence under each names the clause. Persist and the server admit all three (below), which is why the client says it: nothing downstream will |
| **what the duties unlock, from the node** | `GET /v1/operations` | CIRISServer `src/operations_catalogue.rs:50` | **live and read** — the "What this unlocks" read-out lists the tiers whose SERVED scope the ticked duties carry (`LadderRung.tiersUnlockedBy`), so the tier-2 `slash` disagreement in the next section is the node's table, not this app's opinion; a tier the bundle has no sentence for lists the node's op tokens. Tags are `duty_ladder_t{n}` |
| **which community the duty is over** | **no field** — `conferral_envelope` carries `dimension` + `scope` + `subject_key_id` and nothing else (`src/accord_duty.rs`, the envelope builder) | CIRISServer / CIRISPersist | **missing** — see the CC delta below |

**The accord's half, verified against 0.5.217.** `ProposeRequest` is `{holder{key_id, mldsa_usb_path,
pkcs11}, subject_key_id, duties[], duty?, sub_delegation, sub_delegation_depth?}`
(`src/accord_duty.rs:115-133`) and `proposeDutyConferral` sends exactly those
(`DutyConferralViewModel.kt:431-439`); `CosignRequest` is `{holder, partial}`
(`:136-139`), the partial byte-identical. `DutyResponse` is `{partial,
scrub_count, quorum_needed, adopted, conferred?}` (`:142-151`). The three rows
above that belong to the accord — who is conferring (`GET /v1/accord/family`),
the holder registry (`GET /v1/accord-holders`), token readiness
(`GET /v1/accord/yubikey-status`) — match the code. **One gap, on the
moderation half:** the handler emits fifteen typed refusals
(`accord.duty.{pkcs11_required, holder_custody, sign_failed, bad_request,
no_duty, unknown_duty, no_subject, depth_over_rail, depth_without_delegation,
canonicalize, holder_identity_mismatch, assemble, partial_tampered,
already_signed, refused}`, `:227-541`) and `friendly()`
(`DutyConferralViewModel.kt:510-521`) matches on the HTTP status text, so
`already_signed` and `holder_identity_mismatch` — the two a second holder is
most likely to hit — render as the node's English rather than by id. Moderation
owns that screen; the gap is recorded here.

### The CC delta, stated plainly

**Settled on v62:** the accord confers no duty (see the banner at the top). The
deltas below are kept as the record of why; delta 1 is now the rule.

**1. CC 4.2.1 does not admit this ceremony.** "`HUMANITY_ACCORD` signatures are
valid only on `EmergencyShutdown CONSTITUTIONAL`, `accord:invoke:notify:{id}`,
`accord:invoke:drill:{id}`, `accord:lifecycle:active`, the canonical-conferral
co-scrub, and the corresponding `FederationAnnouncement` priority
`AccordCarrier`. … humanity-accord authority cannot sign anything else.
**Wire-isolated AND scope-isolated.**" The canonical-conferral co-scrub is
named and bounded in the next paragraph — a `canonical,node` registration
envelope bearing `roles: ["infra:serve"]`, the ceremony that mints a portable
trust root. A `trust:confers:v1` row carrying `scope: ["moderate"]` and a
`subject_key_id` is a different envelope on a different plane, and the server's
own module header says so: the trust-root card confers roles "co-scrubbed INTO a
key record, which is the CEREMONY plane, a different plane entirely." CIRISServer#392
adds a sixth accord power; CC 4.2.1 enumerates five. CC 4.2 is
**entrenched** (CC 4.5.1.2), and CC 4.2.1's own rule for widening reach is
"pre-committed powers only, never act-then-ratify", with a 72 h severance window
during which a bound node may cut its edge.

**2. `consent_revocation` reaches a plane CC 4.2.1 walls off.** The same section:
"accord authority cannot reach the consent or licensure planes." The card offers
`consent_revocation` as one of five ticks, and CC 4.5.5's enforced-admission rule
refuses "an issuance whose delegator does not itself hold the underlying
authority" at admission, not merely unweighted. The accord family holds no
consent authority over anyone's Contributions.

**Persist does NOT refuse the resulting grant, which makes the objection
sharper, not weaker.** `consent_revocation` is a
first-class member of the delegated-duty ladder (`CIRISPersist
src/federation/admission.rs:6245` defines it, `:6367` is its entry in
`DELEGATED_DUTY_SCOPES`) and `:6332` documents what it grants: "proxy revocation
authority (CEG §3.2.3 rule 3/4)". CIRISServer's validation admits it
(`src/accord_duty.rs:293`) and the propose succeeds. The consent plane is walked
by a DIFFERENT routine from the moderation one — `reachable_under_scope_with_reasons`,
whose doc at `admission.rs:7323-7331` states it applies "neither `⊆`-parent
attenuation [n]or the `sub_delegation` deputization gate". So nothing downstream
stops this; the card renders a choice that CC does not permit the conferring
authority to make, and the substrate carries it out.

**3. `moderate` / `review` are community-scoped in CC and community-blind on the
wire.** CC 4.5.4's named-moderator binding is `delegates_to(authority → K,
scope ⊇ {moderate|takedown|review}, community_id: C)` whose root `authority` is
in **C's authority set** — a founder, or a key C's `consensus_protocol` names —
and is steward-bound. The conferral envelope carries no `community_id`, and its
root is the humanity accord, which is in no community's authority set. So the
grant this screen writes is not the shape CC 4.5.4 resolves
`is_named_moderator(K, C, moderate)` against. For `slash` the family root was
right on 0.5.x — the enforcement ladder is federation-tier and CIRISPersist read it
through `ConferralPlane::FamilyQuorum` (gone on v62: `slash` too comes from the
trust root's delegation plane) — which is the tell: **one control is
doing two constitutionally different jobs.**

**4. A judgment duty is never node-holdable, and nothing checks.** "Judgment
duties (`moderate` / `takedown` / `review`; community steward) sit outside the
`infra:*` set … a `node`-only key may carry *only* `infra:*` scopes, therefore it
cannot hold a judgment duty at all" (CC 4.4.3.4.3). The subject field takes any
string. A conferral onto a node key composes, signs, costs two YubiKey touches
and is refused at admission — and the card learns that after the ceremony.

**5. Depth is right.** `GLOBAL_DEPTH_RAIL = 5` (`DutyConferralViewModel.kt:60`)
is CC 4.1.1's cap, the server re-checks it (`accord.duty.depth_over_rail`), and
`setDelegationDepth` moves both axes together so "no sub-delegation, depth 3" is
not expressible. CC 4.5.5's attenuation rule — `child.scope ⊆ parent.scope`,
constraints added and never removed — is satisfied by a control that can only
tighten.

## 4. Flow (how)

Sign in as the owner on a node that knows an accord family; open Everyone ›
Safety › Accord and click the confer-duty control.

```yaml
expect:
  state: populated
  visible: [duty_source_card, duty_source_name, duty_source_quorum, duty_source_seats, duty_conferral_card, input_duty_subject, input_duty_depth, btn_duty_propose, btn_duty_cosign]
```

Untick every duty:

```yaml
expect:
  visible: [duty_verbs_none, duty_ladder_none]
```

Tick `slash`; the ladder read-out fills from the node's own table:

```yaml
expect:
  count: {of: "duty_ladder_*", eq: 3}
```

Tick `review` as well — one more rung, and the two duties travel as one grant:

```yaml
expect:
  count: {of: "duty_ladder_*", eq: 4}
```

Propose with no subject:

```yaml
expect:
  state: error
  visible: [duty_error]
```

On a node with no accord family, the card refuses before any of that:

```yaml
expect:
  state: empty
  absent: [duty_source_name]
```

## 5. QA plan

Spec complete and flow written (`testing/flows/drafts/csd-090-duty-conferral.yaml`, floor `>=0.5.224`); it becomes `testable` when it runs on the matrix. **It stays in `drafts/`:** `Screen.DutyConferral` is flow-only — `nav_map` derives no hop to it, so the runner only waits for it after sign-in lands on Contacts, and the flow would be `cannot-start` (red) on every leg. To promote it, start on the screen that confers the duty and open the conferral from there.

**The CSD/5 blocks (§2.1) and this flow.** Every node-side claim in §2.1 is read from
source (CIRISServer v0.5.255); none was observed on a node. The flow's
`propose_without_a_subject` step drives the code's press-time check, which §2.1 replaces
with a Propose disabled until the form is filled (gap `checks-at-press`); when that gap
closes, the step asserts the disabled Propose and its reason instead of `duty_error`.

**Platforms.** Desktop only, and not end to end. The ceremony needs two accord
holders' YubiKeys, two humans and two PIV PINs; `testing/gate/node_fixture.py`
produces none of them. What a suite can assert is everything up to `btn_duty_propose`:
the source card, the duty set, the ladder mapping, the depth options and both
refusals.

**`input_duty_subject` is drivable.** It carries `rememberTextInputDriver("input_duty_subject", …)`
(`DutyConferralScreen.kt:260`).

**The PIN is cleared between holders.** `clearPinBetweenHolders()` is called
from `applyResult` after every successful scrub: leaving holder A's PIN in the
box invites holder B to press submit without noticing whose credential is in
it.

**The ladder tags are `duty_ladder_t0`…`duty_ladder_t4`.** The read-out is
built from the node's tiers, and the tag is the tier number. The
`duty_ladder_*` glob in §4 matches.

**Nine `duty.*` strings ship in 29 locales with no call site.**
`duty.holder_label`, `duty.holder_placeholder`, `duty.usb_label`,
`duty.usb_placeholder`, `duty.usb_browse`, `duty.usb_guidance`,
`duty.verb_label`, `duty.verb_help` and `duty.ladder_preview` have no caller:
the card uses the shared `HolderSignInputs` component, whose strings are
`mobile.accord_scrub_*`. Nine keys × 29 bundles.

**Not tested here.** The propose/cosign round trip (two tokens); the adoption
transition (`duty_adopted` / `duty_conferred`, which needs quorum);
`duty_source_seats` against a revoked holder; the `pkcs11`-absent build, which
returns `501 accord.duty.pkcs11_required` and is the state a desktop QA build is
actually in; whether persist admits an accord-rooted `consent_revocation` grant.

**Stated limit.** This screen cannot say which community a duty is over, because
the wire has no field for it. Until it does, every `moderate` it confers is
community-blind, and CC 4.5.4's `is_named_moderator(K, C, moderate)` — the
predicate the whole no-unmoderated-space invariant rests on — will not resolve
against what this ceremony wrote. The CSD says that rather than letting the
adopted-grant read-back imply otherwise.
