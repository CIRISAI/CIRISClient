# CSD-108 — Steward purge (remove rows that never belonged, under the global trust root)

**CSD**: CSD-108 · **Standard**: CSD/3 (`CSD.md`); a CSD5 draft in §2.1, walked by `check_csd5_drafts.py` · **Origin**: the steward purge for keys,
extended to generic rows under global trust root moderation (CIRISPersist#1046)
**Door**: CIRISPersist#1046 (milestone v54.1.0; at v63.2.0 `Engine::steward_purge_execute`, `steward_purge_counted`, `purge_finalize`; routes asked in CIRISServer#756, open) ·
**CC reading**: CIRISConstitution#165 (proposed rc8 text)
**Extends**: CSD-065's tier 3 (Descend), the key purge that exists today, and
CSD-067's co-scrub, the quorum cosign of 0.5.x that v62 deleted (§1.1). **Placed as** a leaf
of the Accord card (CSD-067), beside CSD-105 and CSD-090
**Flow**: unwritten. Every tag below is `proposed:`; there is no route to drive

```yaml csd:stage
stage: sketched
owner: CIRISClient
```

**Model.** What this card draws and offers, cited from CIRISConstitution's formal model (pinned in `packaging/model/`) and held to it by `packaging/check_csd_model.py`: a modelled state the card leaves out, or a signer, policy or confirm that differs, fails CI.

```yaml csd:model
- act: 'takedown_notice:{basis} attest'
  roles: 'takedown'
  policy: 'cosigned'
  confirm: 'true'
```

> **On v62 (audit of 2026-11-21): stale, and its authority is OPEN.** This card
> was built on CSD-067's co-scrub and the canonical withdraw door. v62 has
> neither: there is no co-scrub, and the withdraw and supersede doors are
> deleted (only a later bundle un-seats a canonical; Eric's ruling). A counted
> row on v62 is one statement per signer over one payload, counted by persist and
> held `count_short` until met (persist `edition2/halt.rs:35`, the pattern).
> CC 4.2.1's enumeration does not list `takedown`, so a steward purge is not the
> accord's act.
>
> **Who signs, at the model pin (`6fb9dae`, re-read 2026-12-21; this replaces
> the audit-round-2 reading and the rc22 relay, which were about the legal
> bases).** CC 3.4.7's reserved-family table gives "the holder of the duty over
> the target", `takedown`, refused `takedown_unauthorised`, only to
> "`takedown_notice:{basis}`, **the legal bases**"
> (`constitution/part_3_the_namespace.md:2844`). A `steward_purge` notice is
> another thing: "a **counted row** … it carries no author and no `claimant` …
> it names the bundle in force in `refs.head`. Each holder of that bundle is a
> voice by a statement over the same payload, counted under the bundle's
> protocol" (CC 3.1.1, `part_3_the_namespace.md:33`; CC 3.3.2 `StewardPurge`,
> `:1668`, "Cosigned under the root's `consensus_protocol`"). The model agrees
> on the count (`csd:model` below: policy `cosigned`, the cell's case
> `leaf=steward_purge => cosigned_act@trust_root`, authorship `counted`,
> `part_8_appendices.md:3630-3632`). So:
> * a purge notice is **never one holder's act and never uncounted**; the count
>   is the trust root's protocol, read from the node and never written here
>   (persist counts "a strict majority of the holders of the bundle in force",
>   `engine.rs:4989` at v63.2.0);
> * the voices sign as the root's conferring roster, not with accord authority
>   (CC 4.2.1: "Every grant from a root is a row counted over the holders of the
>   bundle in force", `part_4_composition_governance.md:102`), so a purge is
>   still not one of the accord's enumerated acts;
> * **OPEN, for CIRISConstitution:** the model's cell names the signer role
>   `takedown` (`transitions.json`, `takedown_notice:{basis}` attest, roles
>   `source: derived`), while CC 3.1.1's text names the holders of the bundle in
>   force. This card cites the model (`roles: 'takedown'`) and does not pick
>   between them; which keys are voices, and so which read a signer picker
>   would use (`GET /v1/accord/holders`, the holders of the genesis bundle in
>   force on v0.7.5, or a `takedown` duty roster), is CIRISConstitution's to
>   say (§2.3 item 1);
> * the entry `btn_accord_open_steward_purge`: where the screen is entered
>   (Accord, or the root community's surface) is the card owner's to decide;
>   §2 keeps the Accord placement until then.
>
> A duty holder's takedown on a **legal** basis is still one holder of the
> `takedown` duty with no count, liftable by the community inside its withhold
> window (CSD-065 §2.5; CC 4.5.13). That is not this card. The descend quorum is
> CSD-065's (OPEN — CIRISServer). Read §1.1's "parents" below as history.

## 1. Mission (why)

**The trust root's roster, counted under the root's protocol, can remove a set
of rows that never belonged in the canonical corpus** (CC 2.4.1.1; the notice
is a counted row, CC 3.1.1 and CC 3.3.2; it is not an accord act, CC 4.2.1;
which keys are its voices is open, the note above). The set might be
mock-model traces, harness identities' rows, or rows no apply door would admit
today. Before anyone signs, a steward sees exactly which rows and how many,
table by table, with a sample. A counted notice names the selection by its
digest, and nothing outside that selection can be purged. Every purge leaves a
ledger anyone can read afterwards (CC 2.4.1.1: "every purged id is appended to
a ledger attested at the next tag").

Serves **Integrity** and **Justice**. The falsifiable claims are these four:

1. **Nothing is purged that the count did not see.** The notice names the
   selection digest, SHA-256 over the `"plane:id"` strings naming every purged
   record, derived included (CC 3.3.2 `StewardPurge`). The node refuses an
   execution whose live selection hashes differently
   (`purge_selection_digest_mismatch`), whose live count differs from the
   notice's `selection_counts` (`purge_selection_count_mismatch`), or whose
   notice is not held or does not count (`purge_unauthorised`). The card shows
   each refusal by id (CC 2.4.1.1; persist `steward_purge.rs:87-96`). **There
   is no override.** A changed selection has a different digest, so the only
   way forward is a fresh dry-run and a fresh notice, and the card offers
   exactly that.
2. **The order is fixed, and the card draws it in that order.** The steps are
   dry-run (the ledger is written FIRST, because the notice's `evidence_refs`
   point at it), then the counted notice, then execute (one tombstone row per
   record, which replicates), then the *purge dwell*, then hard-delete. The
   dwell is not peer acknowledgement: a `steward_purge` "hard-deletes once the
   retraction round settles — `W` = 72 h after the tombstone … a
   substrate-stated dwell, not a peer acknowledgement … No acknowledgement
   plane exists. `purge_not_settled` refuses an early finalize" (CC 4.5.3,
   `part_4_composition_governance.md:1720`). Hard-delete is a second, explicit
   `purge_finalize(notice_id)` (persist `engine.rs:4608`). So *Settled* is a
   visible state with a Finalize action, and a row that has been tombstoned but
   not finalized is never drawn as "deleted".
3. **A purge is not a withdrawal.** The card never calls a purge "withdrawn" or
   "erased by the author". A `withdraws` is the author's or the subject's consent
   act (CC 2.4.1.1 rules 0–5), and it does not claim the row was false. A purge
   says the row never belonged, and it is carried by a tombstone by digest that
   the root's counted notice authorises (CC 2.4.1.1, `part_2_the_grammar.md:429`). CSD-039's erasure is the subject's act. This card
   is the steward's act. The two have different words.
4. **An abort is named, and a purge is whole or not at all.** If a retraction
   cannot be admitted, the purge aborts with nothing written
   (`purge_retraction_inadmissible`, body `{record_id, plane, index, total,
   reason}`): "A purge is whole or not at all, never a half-emptied selection"
   (CC 4.5.3; persist `steward_purge.rs:98-101`). The card names the record and
   its plane, says nothing was purged, and offers a fresh dry-run. There is no
   partial state and no "retry continues": the earlier reading of
   CIRISPersist#1046 answer 2 is superseded.

### 1.1 What this extends, and why it is still its own card

The purge that already exists is found by the routes and primitives it uses,
not by its name.

* **The key purge is CSD-065's tier 3, Descend.** `POST /v1/admin/descend`
  previews a selection and returns a `selection_hash` and row counts
  (`txt_ladder_selection_hash`, `txt_ladder_preview_counts`: "9,811 rows across
  3 keys"). On 0.5.x it refused a commit whose hash differed, required a
  quorum of distinct authority roots (the count that route set; CSD-065), and called `Engine::evict_actor` for each target
  (CIRISServer `src/admin_ops.rs`, `descend`, the `evict_actor(target, now)` arm).
  The same primitive is behind `POST /v1/auth/erasure` (CSD-039 §3), but that
  route is the subject's own request and the client cannot reach it today
  (CIRISServer#677).
* **The quorum cosign is CSD-067's co-scrub.** The pattern is propose, hand the
  byte-identical partial to the next holder, cosign until quorum, and read the
  partials still below quorum. On 0.5.x it carried the canonical-server propose,
  cosign and withdraw ops (`withdraw_canonical_role`'s door) and CSD-090's duty
  conferral. **None of these exists on v62:** the co-scrub is gone, the withdraw
  door is deleted, and duties come from the trust root (see the note under the
  stage block).

The generic door makes **by actor/key** one selection kind among four. That kind
is descend's selection, widened from one actor's bytes to every row attested by
or about the key. The other three are **by predicate over a plane**, **by
structural classification**, and **by explicit id list** (CIRISPersist#1046).
Descend itself moves onto `purge_rows` by actor, with `evict_actor` still the
bytes-plane primitive underneath (#1046 answer 5). It keeps its own community
authority and its own card.

It is a **new card and not a fifth rung on CSD-065's ladder**, because the
authority is different. Descend is a *community's* `slash` duty, re-derived
along a `delegates_to` chain (CC 4.5.5). That is why it lives in
Local community › Safety. A steward purge is the *global trust root's*
moderation of the canonical that root anchors ("Trust-root moderation of its
own canonical", CC 3.3.2). It is authorised by a counted
`takedown_notice:steward_purge` under the root's `consensus_protocol` (CC
2.4.1.1; the model's signer role is `takedown`, and who the voices are is open,
the note above). The second authority
lives at Everyone › Safety › Accord, and so does this card. Putting both on one
ladder would draw two authorities as one brake. CSD-065 §2.1 records
that confusion once, between filing a report and pulling a brake.

It is **not CSD-105** either. CSD-105 answers whether *this node* trusts a root,
and its two levers act on this node's own acceptance edge. A purge is an act the
root's roster authorises over the canonical's corpus, and its tombstones
replicate to every peer.

What carries over from the parents:

* from the ladder: the preview-hash commit (what was previewed is what runs),
  the always-present "what this does NOT reach" block, and refusals by id;
* from co-scrub, only the count as the node reports it (never a literal) and
  the voices counted so far. The propose / byte-identical partial / cosign /
  pending pattern does not carry over: a counted row is one statement per
  voice over the same payload (CC 3.1.1), so every voice is the same write.
  The holder picker's read is open (the note above): v0.7.5 serves the holders
  of the bundle in force at `GET /v1/accord/holders`
  (`src/accord_invoke.rs:164`); `GET /v1/accord-holders` is the 0.5.x route
  and v0.7.5 does not serve it.

## 2. Surface (what)

No `csd:surface` block yet. The screen does not exist, and the checker refuses a
`flow_only` screen that `sealed class Screen` does not declare. The design is
**`Screen.StewardPurge`**, flow-only, a leaf of Accord in the same shape as
`Screen.TrustRoot` and `Screen.DutyConferral`:

* **entry:** `proposed:btn_accord_open_steward_purge` on the Accord card
  (Everyone › Safety › Accord), shown when the node answers the dry-run route at
  all;
* **exit:** back to `Screen.Accord`. `screenToSurface` keeps `NavSurface.Accord`
  lit, as it does for the other two leaves.

When the screen is declared, this section gains the block below, and the stage
can then be checked against it:

```yaml
surface: null
flow_only: true
screen: StewardPurge
entry: Accord's `btn_accord_open_steward_purge`
exit: back to `Screen.Accord`
```

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:purge_selection_kind
    use: emit
    type: "enum[by_actor,by_predicate,by_classification,by_ids]"
    example: "by_predicate"
    renders: "four chips: By key · By predicate · By classification · By id list. By key is CSD-065's descend selection, widened from one actor's bytes to every row attested by or about the key"
    tag: "proposed:chip_purge_kind_${kind}"
  - ceg: x_private:purge_selection_input
    use: emit
    type: string
    example: "trace_llm_calls.model = 'mock-model'"
    renders: "the selection's own input for the chosen kind: a key id, a plane and predicate, a classification from the node's closed list, or an id list (one per line). The node parses it; the card sends it as typed"
    tag: "proposed:input_purge_selection"
  - ceg: x_private:purge_reason
    use: emit
    type: string
    example: "Mock-LLM traces admitted 08-01 to 09-18 (CIRISPersist#1040)"
    renders: "Reason. Required. It is carried into the notice and the ledger verbatim"
    tag: "proposed:input_purge_reason"
  - ceg: x_private:purge_table_count
    use: display-only
    type: int
    example: 21836
    renders: "one row per table from the dry-run: 'trace_events: 21,836'. A table the selection does not reach is not listed. The sum appears once, under the rows"
    tag: "proposed:row_purge_count_${table}"
  - ceg: x_private:purge_derived_count
    use: display-only
    type: int
    example: 1499
    renders: "'scores: 1,499 derived. Their evidence is in this selection, so they go with it (CLM-derived-rows-follow-reason)'. Drawn apart from the selected rows, so a steward sees what the predicate pulled in"
    tag: "proposed:row_purge_derived_${table}"
  - ceg: x_private:purge_sample
    use: display-only
    type: "list[string]"
    example: ["trace 7f21… · mock-model · 2026-08-14", "trace 0c9e… · mock-model · 2026-09-02"]
    renders: "the first 20 ids in JCS order (deterministic, CIRISPersist#1046), ids short and dates shown, so 'these are the rows I mean' can be checked by eye before anyone signs. It is a view of the ledger, not a separate record, and 'See every id' opens the paged ledger"
    tag: "proposed:row_purge_sample_${i}"
  - ceg: x_private:purge_selection_digest
    use: display-only
    type: string
    example: "9f2c40ab77e1d0c3…"
    renders: "Selection digest 9f2c40ab77e1…, the SHA-256 over the JCS-sorted id list with derived ids included. The same value appears on the dry-run, the notice, the execute confirm and the ledger row"
    tag: "proposed:txt_purge_selection_digest"
  - ceg: x_private:purge_ledger_ref
    use: display-only
    type: string
    example: "evidence/purges/2026-10-09-9f2c40ab77e1.tsv"
    renders: "Ledger: evidence/purges/2026-10-09-9f2c40ab77e1.tsv, written by the dry-run before anything is signed. The notice's evidence_refs point here"
    tag: "proposed:txt_purge_ledger_ref"
  - ceg: "duty:{kind}"
    bind: {kind: takedown}
    use: display-only
    type: string
    example: "takedown"
    renders: "Authority: the trust root's moderation of the canonical it anchors, the signer role the model's cell names (takedown; whether the voices are takedown duty holders or the holders of the bundle in force is open, the note under the stage block). This is not a community's slash duty, and the card says so in one line"
    tag: "proposed:txt_purge_authority"
  - ceg: "takedown_notice:{basis}"
    bind: {basis: steward_purge}
    use: display-only
    type: string
    example: "steward_purge"
    renders: "the counted takedown_notice (CC 3.3.2 StewardPurge shape) with basis steward_purge: no author and no claimant (CC 3.1.1), the bundle in force in refs.head, the selection digest as content_sha256, the reason, selection_counts and evidence_refs → the ledger, and the notice's row id"
    tag: "proposed:txt_purge_notice"
  - ceg: x_private:purge_quorum
    use: display-only
    type: string
    example: "voices counted, and the count the trust root's protocol needs, as the node reports them"
    renders: "the voices counted so far and the count the root's consensus_protocol needs, both as the node reports them, never a literal (persist counts a strict majority of the holders of the bundle in force, engine.rs:4989). Below the count: 'Not authorised yet. Each holder signs the same notice from their own device.' Which keys are voices is OPEN (the note under the stage block)"
    tag: "proposed:txt_purge_quorum"
  - ceg: x_private:purge_cosigners
    use: display-only
    type: "list[string]"
    example: ["holder-a1 · YubiKey 5 FIPS · signed 2026-10-09T14:02Z"]
    renders: "one row per voice counted, with its custody class and when it signed. A voice is never shown without the time it signed"
    tag: "proposed:row_purge_cosigner_${holder}"
  - ceg: x_private:purge_state
    use: display-only
    type: "enum[dry_run,short,counted,dropped,settling,settled,finalized]"
    example: "settled"
    renders: "one step strip in the order CC 4.5.3 fixes: Dry-run → Notice (short of its count) → Counted → Settling (tombstoned; the 72 h dwell runs) → Settled → Finalized. Settled carries the Finalize action. Dropped (the count was not met inside the cosigned_act window, CC 4.5.13) is drawn off the strip with a fresh dry-run. A state this app does not know is shown verbatim and never as Finalized"
    tag: "proposed:strip_purge_state"
  - ceg: x_private:purge_progress
    use: display-only
    type: string
    example: "claims plane — 21,836 records tombstoned"
    renders: "one row per plane the selection names, with the records tombstoned there. The execution header and its tombstones are written in one transaction (persist steward_purge.rs:124-125, :1486), so there is no partial progress to draw: before Execute answers the rows say nothing, after it they say every record"
    tag: "proposed:row_purge_progress_${plane}"
  - ceg: x_private:purge_refusal
    use: display-only
    type: "enum[purge_unauthorised,purge_selection_digest_mismatch,purge_selection_count_mismatch,purge_selection_malformed,purge_count_waiting,purge_execution_incomplete,purge_not_settled,purge_notice_unknown,purge_human_subject_pending_notice_row]"
    example: "purge_selection_count_mismatch"
    renders: "by id, each with its own sentence, and nothing purged in any of them. Unauthorised: 'No counted notice names this selection.' Digest mismatch: 'The rows changed since the dry-run, so the notice no longer describes them.' Count mismatch, with its fields {table, expected, found}: 'trace_events: the notice covers 21,836 rows and 21,840 are there now.' The two mismatches end in the same single action, 'Run a fresh dry-run' (a new digest needs a new notice). Count waiting (retryable): the notice or the root lane is not held here yet. Not settled (Finalize): the dwell has not ended, with settles_at. There is no override"
    tag: "proposed:txt_purge_refusal"
  - ceg: x_private:purge_retraction_inadmissible
    use: display-only
    type: string
    example: "Nothing was purged. trace 7f21… (claims plane) cannot be retracted, so the purge stopped."
    renders: "purge_retraction_inadmissible, from its fields {record_id, plane, index, total, reason}: that nothing was purged, then the record, its plane and the reason. The purge aborted whole (CC 4.5.3: whole or not at all), so the way forward is a fresh dry-run whose selection leaves that record out"
    tag: "proposed:txt_purge_stopped"
  - ceg: x_private:claims_tombstone
    use: display-only
    type: unconfirmed
    blocked_by: CIRISConstitution#165
    example: "tombstone by digest · notice att-4c1d…"
    renders: "on the ledger row, per claim-row plane (traces, scores, attestations): 'Tombstoned by digest, citing notice att-4c1d…'. Not a withdraws. CC 4.5.3 names one tombstone row (plane, target digest, the notice's id), but no family of the pinned registry (1.0-rc24) carries it"
    tag: "proposed:row_purge_plane_claims"
  - ceg: x_private:bytes_tombstone
    use: display-only
    type: unconfirmed
    blocked_by: [CIRISPersist#1007, CIRISConstitution#165]
    example: "bytes tombstone · holders re-ack none"
    renders: "the bytes plane: the CC 2.3 tombstone door that takedown and evict_actor move onto (CIRISPersist#1007). Until it exists, the card says the bytes leg is not available, not that it succeeded"
    tag: "proposed:row_purge_plane_bytes"
  - ceg: "revocation:{entity_type}:{reason}"
    bind: {entity_type: agent, reason: steward_purge}
    use: display-only
    type: string
    example: "steward_purge"
    renders: "entities: 'Revoked: agent · steward_purge', one row per entity type, with the count"
    tag: "proposed:row_purge_plane_entities"
  - ceg: x_private:purge_settle
    use: display-only
    type: string
    example: "Tombstoned 2026-10-09 14:20. The rows stay on this device until 2026-10-12 14:20; then they can be finalized."
    renders: "Settling, then Settled: the purge dwell, W = 72 h after the tombstone, a substrate-stated dwell and not a peer acknowledgement (CC 4.5.3). Settling shows when it ends (persist's settles_at, StewardReport and the purge_not_settled body); Settled shows 'The rows are still on this device until you finalize' and the Finalize button. No acknowledgement count is drawn: no acknowledgement plane exists"
    tag: "proposed:txt_purge_settling"
  - ceg: x_private:purge_finalized
    use: display-only
    type: string
    example: "Finalized 2026-10-10T09:12Z · 23,335 rows hard-deleted · the tombstones remain"
    renders: "after purge_finalize(notice_id): when, how many rows, and that the tombstones outlive the rows (CIRISConstitution#165 §3). Reached only through the Finalize ConfirmSheet"
    tag: "proposed:txt_purge_finalized"
  - ceg: "reconsideration:{grounds}"
    bind: {grounds: procedural_error}
    use: display-only
    type: string
    example: "procedural_error"
    renders: "on every ledger row: 'Contest: a subject may ask for reconsideration (new evidence · procedural error · quorum compromise)'. This is the steward_purge basis's contest path (CC 4.5.5, CIRISConstitution#165 §1)"
    tag: "proposed:txt_purge_contest"
  - ceg: x_private:purge_ledger_row
    use: display-only
    type: string
    example: "2026-10-09 · 9f2c40ab77e1 · notice att-4c1d… · 23,335 rows · Finalized"
    renders: "one row per past purge: date, digest, notice id, row total, final state and the ledger path. It opens the per-table counts, the per-plane rows above, and every id in the ledger, paged (the ledger holds all ids; the sample is its first page in JCS order)"
    tag: "proposed:row_purge_ledger_${digest}"
  - ceg: x_private:purge_ledger_id
    use: display-only
    type: "list[string]"
    example: ["7f21… · trace_events · selected", "a03b… · scores · derived"]
    renders: "every id in a purge's ledger, paged in JCS order, each with its table and whether it was selected or derived. The first page is the dry-run's sample"
    tag: "proposed:row_purge_ledger_id_${i}"
```

**Registered families are bound where the pinned registry has them, and
nowhere else.** Four of the values here are families in the vendored registry
(`client/ceg/namespace_registry.json`, `cc_version` 1.0-rc24), and each is
bound as the registry spells it:

* `takedown_notice:{basis}` with `steward_purge`, one of the family's closed
  bases (CC 3.1.1). Earlier revisions of this card held it `x_private:` as
  "not in rc6"; it is registered now.
* `duty:{kind}` with `takedown`, the role the model's cell names. CSD-065
  binds the same family for `moderate`.
* `revocation:{entity_type}:{reason}`, which covers entities (CC 2.4.1.1:
  "Entities go by `revocation:{entity_type}:{reason}`").
* `reconsideration:{grounds}`, which covers the contest path.

Two values are unregistered, and each says why:

* the claims-plane tombstone;
* the bytes tombstone.

Both are `x_private:` with `blocked_by: CIRISConstitution#165`. The bytes
tombstone is also `blocked_by: CIRISPersist#1007`, the door. CC 4.5.3 names
"one tombstone row" (plane, target digest, the notice's id), but the registry
has no `tombstone` family, so whether it becomes one or stays a structural
primitive is the open half of that issue. Until it is decided, this card names
the value privately and binds nothing.

**No key plane.** "A purge never tombstones or deletes a key. A selection
naming a `federation_keys` row concludes nothing … Key retirement is a separate
`key:revocation:v1`" (CC 2.4.1.1, `part_2_the_grammar.md:429`). Earlier
revisions drew a keys row ("harness identities revoke-all",
`row_purge_plane_keys`); it is gone. A harness identity's rows go; its key
stays registered and inert.

`moderation:{allegation_type}` is **deliberately not bound**. It is a
ModerationEvent (CC 3.1.9.2), an allegation filed under a duty. The reading
puts the purge's authority in a `takedown_notice` instead, and binding a
ModerationEvent here would draw the purge as a report.

```yaml csd:states
populated: {tag: "proposed:card_purge_ledger", renders: "the selection card first, then past purges as ledger rows, newest first. A purge in flight is pinned above the history with its step strip"}
empty:     {tag: "proposed:purge_ledger_empty", renders: "'No purges on this canonical.' This sentence is a ledger read that returned zero rows. A failed read never draws it"}
loading:   {tag: "proposed:purge_ledger_loading", renders: "the StateBlock spinner while the ledger read is in flight. The selection card stays usable, and the empty sentence is not drawn"}
error:     {tag: "proposed:purge_ledger_error", renders: "'Could not read this canonical's purge ledger', with the node's detail. Two other blocks have their own tags: purge_not_on_this_node (a node without the door, in the neutral tone) and purge_loopback_only (off the node's machine, as CSD-105 draws it)"}
```

**The typed refusals are not the error state.** The error state means the
ledger could not be read. A refusal means the node answered and said no, so
each refusal is drawn on the purge in flight, under its own id, with its own
fields. The ids and bodies are persist's (`src/federation/steward_purge.rs:87-144`
at v63.2.0; CC 2.4.1.1 and CC 4.5.3 name the first five):

| refusal id | fields | where | what it says |
|---|---|---|---|
| `purge_unauthorised` | none | `txt_purge_refusal` | no counted notice names this selection (absent, of another basis, expired, or its voices do not count); nothing purged |
| `purge_selection_digest_mismatch` | `{expected, found}` | `txt_purge_refusal` | the selection changed since the notice; nothing purged; offers a fresh dry-run |
| `purge_selection_count_mismatch` | `{table, expected, found}` | `txt_purge_refusal` | one line per table; nothing purged; offers a fresh dry-run. **No override** |
| `purge_retraction_inadmissible` | `{record_id, plane, index, total, reason}` | `txt_purge_stopped` | the purge aborted whole: nothing purged; names the record, its plane and the reason; offers a fresh dry-run (CC 4.5.3: whole or not at all) |
| `purge_not_settled` | `{notice_id, executed_at, settles_at}` | `txt_purge_refusal` | Finalize before the dwell ended; says when it ends |
| `purge_notice_unknown` | `{notice_id}` | `txt_purge_refusal` | Finalize for a notice this node never executed |
| `purge_selection_malformed` | `{reason}` | `txt_purge_refusal` | the selection itself cannot be read (dry-run or execute) |
| `purge_count_waiting` | `retryable: true` | `txt_purge_refusal` | the notice or the root lane is not held here yet; press Execute again later |
| `purge_execution_incomplete` | `{notice_id, record_count, tombstones}` | `txt_purge_refusal` | a store that lost rows (never a state the door writes); re-running with the same notice completes it |
| `purge_human_subject_pending_notice_row` | `{records}` | `txt_purge_refusal` | persist-local and INTERIM ("Retired when the notice row lands"); whether v63.2.1 still raises it now the family is registered is unread (no local checkout of `630f777`) |

### 2.1 The screen as a function of its inputs (a CSD5 draft)

This section writes the screen as the three CSD/5 blocks of `FSD/CSD5.md`: what
it reads, what it draws in each state, and what a steward can do there. Nothing
in `client/` draws this card (the code gap `steward-purge-not-built` below:
there is no `Screen.StewardPurge`, no purge tag and no purge call), and
`check_csd5.py` ties a card to its code through the tags its Kotlin draws, so
the card cannot be gated. The blocks are under draft fences and
`packaging/check_csd5_drafts.py` walks them, held to the laws a gated card is
held to. A draft has no TLA+ module and no cases. The blocks move into gated
fences when a screen is built and its Kotlin file is named in the view.

**What was read, and what was not.** Everything here was read from source on
2026-12-21; nothing was observed, and no node serves a purge to observe.

* **CIRISServer v0.7.5 serves no purge route.** Its served list
  (`python/ciris_server/routes.tsv`, 242 routes; the `/v1/accord/*` ones are
  lines 2–22) has no dry-run, notice, execute, status, finalize or ledger route,
  and `src/` names the door only for the replication grant of
  `takedown_notice:` rows (`src/peer.rs:631`). So both reads are `via: none`
  and every node answers `not_served` today.
* **Persist's door exists.** The server's `Cargo.lock:1057-1059` pins
  CIRISPersist v63.2.1 (`630f777`); no local checkout holds that revision, so
  the lines below are v63.2.0 (`d66dca4`), the nearest: the refusal tokens
  (`src/federation/steward_purge.rs:87-144`), `Engine::steward_purge_execute`
  (`src/engine.rs:5001`, which counts the notice's voices before it records
  tombstones), `Engine::steward_purge_counted` (`:5023`) and
  `Engine::purge_finalize` (`:4608`, refused `purge_not_settled` before the
  dwell ends, `purge_notice_unknown` for a notice this node never executed).
* **The model, and CC at the pin, rule four things earlier revisions of §1 to
  §4 said otherwise** (2.3 lists them and what changed; the model wins, in this
  draft and in §1 to §4):
  1. *A purge is whole or not at all.* `purge_retraction_inadmissible`
     aborts it and nothing is written (CC 4.5.3, "The purge dwell"; persist
     `steward_purge.rs:98-101`). There is no partial "N of M retracted" state
     and no idempotent continue. The draft has no `stopped` state: the
     refusal is drawn like the other three, and the way forward is a fresh
     dry-run.
  2. *Settled is a dwell, not acknowledgements.* The hard delete waits
     `W` = 72 h after the tombstone, "a substrate-stated dwell, not a peer
     acknowledgement … No acknowledgement plane exists" (CC 4.5.3). So
     Tombstoned and Settling are one state, `settling`, and Finalize is offered
     at `settled`; a finalize the node finds early is refused
     `purge_not_settled`.
  3. *The notice is a counted row, one statement per voice.* It carries no
     author and no claimant; "each holder of that bundle is a voice by a
     statement over the same payload, counted under the bundle's protocol"
     (CC 3.1.1 registry row for `takedown_notice:{basis}`; CC 3.3.2). There is
     no propose and cosign with a partial passed between holders: the first
     voice and every later one are the same write, `sign`. The model's
     binding is this card's `csd:model` (roles `takedown`, policy `cosigned`,
     the `leaf=steward_purge` case of the pinned cell, `cosigned_act` at the
     trust root); the count is read from the node and never written here.
  4. *A purge never tombstones or deletes a key* (CC 2.4.1.1). The keys
     plane row earlier revisions of §2 drew (`key:revocation:v1`, "revoke-all")
     is removed.
* **The two reads.** `ledger` is the past purges on this canonical; `purge` is
  the one in flight, with its state on the strip. They are apart because the
  routes §3 proposes are apart, and so a ledger that could not be read still
  draws the purge in flight, and the other way round.
* **The strip's states** are the node's for the purge in flight: `dry_run`
  (the selection resolved, its digest and ledger written, nobody has signed),
  `short` (one or more voices, below the count), `counted` (the count is met),
  `dropped` (the count was not met inside the window of the model's
  `cosigned_act` row, which "At the window" is `dropped`, CC 4.5.13,
  `part_4_composition_governance.md:2233`; Sign is no longer offered and the
  way forward is a fresh dry-run), `settling` (tombstoned; the dwell runs),
  `settled` (the dwell is over; the rows are still held until finalized),
  `finalized`, and `other`, a state this app does not know, drawn verbatim and
  never as finalized (§2's `purge_state`). Persist reports the count as
  `Counted`, `Short {reason}` or `Waiting {why}` (`src/ask/steward.rs:104-120`);
  how the route will report `dropped` is §3's to name. Executing is the execute write in flight, not a state the
  node reports: persist writes the execution header and its tombstones as one
  transaction (`steward_purge.rs:124-125`, `:1486`).
* **What each answer looks like** is §3's proposal, not a server's: no route
  exists, so the reason ids the blocks key on are persist's tokens as the
  door raises them (above) and `auth.loopback_only` off this device's own
  machine, the 403 v0.7.5 sends for every loopback-gated op
  (`src/auth/loopback.rs:54`). A bare 404, which is every node, is
  `not_served` and draws `not_on_this_node`, never an empty ledger.
* **Who may press Sign** is decided by the node, which refuses a voice that is
  not a holder's. The draft offers Sign on a purge at `dry_run` or `short`
  until this device's own voice is counted (`purge.signed_here`), and does not
  model the signer picker (2.2).
* **Confirmed writes (L6, read strictly).** `sign` is the cell's `confirm`:
  the pinned `takedown_notice:{basis}` attest cell is `widens: by_scope`,
  `confirm: if_widens`, and the write names no `entered_at:` (2.2), so the
  gate reads it by its scope alone: `federation` is not `self`, it widens, and
  the cell confirms. Provisional (2.2, last item). `execute` and
  `finalize` sign no row the registry names and cannot be undone: a reversal
  "restores standing and never the bytes", and the hard delete is "an effect
  that cannot be undone" (CC 4.5.3). Each is `row: null, way_back: none,
  confirm: true`, sent only from its ConfirmSheet. Pressing Execute again
  after a refusal opens the same sheet again; there is no confirm-free retry.
  `dry_run` resolves and records a selection and removes nothing, so it takes
  one step.

```yaml csd:code_gaps
- id: steward-purge-not-built
  card: 'a steward purge screen (Screen.StewardPurge): it reads this canonical''s purge ledger and the purge in flight, runs a dry-run, signs the takedown_notice:steward_purge voice, executes and finalizes, each refusal drawn by its id (the draft''s reads `ledger` and `purge`, section 2.1)'
  code: 'no screen draws this card and no client call makes any of its reads or writes: CIRISApp.kt declares no StewardPurge screen, CIRISApiClient.kt has no purge call, and CIRISServer v0.7.5 serves no purge route (python/ciris_server/routes.tsv). So each of the two reads is `via: none` and carries `kind = not_served`, what every node answers today'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'StewardPurge'
  blocked_on: 'CIRISServer: routes over persist''s steward purge door (Engine::steward_purge_execute, steward_purge_counted, purge_finalize), asked in CIRISServer#756 (open; its body predates CC 4.5.3, section 3); then a screen here (CIRISClient#176)'
```

```yaml csd5-draft:inputs
local:
  # The selection's kind: By key, By predicate, By classification, By id list (§2). Nothing is preselected.
  kind:      {type: enum, values: [none, by_actor, by_predicate, by_classification, by_ids]}
  # The selection's own input for the kind, and the required reason (§2). Both are sent as typed.
  selection: {type: text}
  reason:    {type: text}
  # What the last dry-run left under the selection card. `refused`: by its reason id (persist
  # `purge_selection_malformed`, or `auth.loopback_only`). `failed`: no answer, never drawn as a refusal.
  dry_said:  {type: enum, values: [none, refused, failed], keyed_on: reason_id}
  # What the last Sign or Finalize left on the purge in flight. `refused`: by its id (a voice that is not a
  # holder's; `purge_not_settled`, `purge_notice_unknown` for Finalize).
  said:      {type: enum, values: [none, refused, failed], keyed_on: reason_id}
  # What the last Execute left: one of persist's refusals by id (`purge_unauthorised`,
  # `purge_selection_digest_mismatch`, `purge_selection_count_mismatch {table, expected, found}`,
  # `purge_retraction_inadmissible {record_id, plane, index, total, reason}`, `purge_count_waiting`), nothing
  # purged in any of them (CC 4.5.3: whole or not at all).
  exec_said: {type: enum, values: [none, refused, failed], keyed_on: reason_id}
reads:
  # Past purges on this canonical, newest first (§3's proposed `GET /v1/accord/purge/ledger`). No server serves it.
  # `listed`: the ledger rows, maybe none. `refused`: by its reason id; `auth.loopback_only` off this device's own
  # machine is drawn as the place sentence (`purge_loopback_only`, CSD-105's precedent), any other id as the node's
  # sentence. `not_served`: a 404 with no reason id, every node today.
  ledger:
    via: none
    gap: steward-purge-not-built
    of: []
    carries:
      kind: {type: enum, values: [listed, refused, not_served], keyed_on: reason_id}
      # At least one past purge.
      rows: {type: bool, facet: data}
    where:
      - "ledger.kind = listed or not ledger.rows"
  # The purge in flight and its state (§3's proposed `GET /v1/accord/purge/{selection_digest}`). No server serves it.
  # `shown`: a purge is in flight, in `state`. `none`: the node answered that none is. `refused`, `not_served`: as
  # the ledger's.
  purge:
    via: none
    gap: steward-purge-not-built
    of: []
    carries:
      kind:  {type: enum, values: [shown, none, refused, not_served], keyed_on: reason_id}
      # Section 2.1's states. `other` is a state this app does not know, drawn verbatim.
      state: {type: enum, values: [dry_run, short, counted, dropped, settling, settled, finalized, other]}
      # This device's own voice is among those counted (the node says so); Sign is not offered twice.
      signed_here: {type: bool, facet: data}
      # The selection pulled in derived rows (scores whose evidence is in it, CLM-derived-rows-follow-reason).
      derived: {type: bool, facet: data}
    where:
      - "purge.kind = shown or (purge.state = dry_run and not purge.derived)"
      # A voice is counted only once someone has signed, and is read only while Sign could be offered again.
      - "purge.state = short or not purge.signed_here"
writes:
  # Resolves the selection, writes its ledger and returns its digest and counts. Removes nothing and signs no row,
  # so one step. No route: §3's proposed `POST /v1/accord/purge/dry-run`; persist resolves it in
  # `resolve_selection` (steward_purge.rs:1037).
  dry_run:  {sends: [kind, selection, reason], row: null, confirm: false}
  # This holder's voice: a statement over the notice's payload (basis `steward_purge`, the selection digest, the
  # reason, the ledger), counted by the node under the trust root's protocol (CC 3.1.1, CC 3.3.2). The first voice
  # and every later one are this write. No route (section 3). Confirmed: the pinned attest cell is widens by_scope,
  # confirm if_widens, and with no `entered_at:` the row at federation widens (`csd:model`). Provisional: which
  # keys are voices is open (the note under the stage block, and 2.3), and so is where the screen is entered (2.2).
  sign:     {sends: [], row: {family: "takedown_notice:{basis}", verb: attest, scope: federation}, confirm: true}
  # Records the tombstones by digest on every plane the selection names, under the counted notice
  # (Engine::steward_purge_execute). The tombstone is a row CC 4.5.3 names but no family of the pinned registry
  # carries (CIRISConstitution#165's open half), so `row: null`; it cannot be undone (a reversal restores
  # standing, never the bytes), so confirmed. Provisional: if CC registers the tombstone as a family, the row and
  # its cell take over.
  execute:  {sends: [], row: null, way_back: none, confirm: true}
  # The hard delete, after the dwell (Engine::purge_finalize). Signs no row; cannot be undone (CC 4.5.3).
  finalize: {sends: [], row: null, way_back: none, confirm: true}
defs:
  # The selection card is drawn unless the node answered that it has no purge door here, or refused the ledger.
  usable:   "not (ledger = ok and ledger.kind != listed)"
  ready:    "kind != none and selection != blank and reason != blank"
  shown:    "purge = ok and purge.kind = shown"
  has_rows: "ledger = ok and ledger.kind = listed and ledger.rows"
  signable: "shown and (purge.state = dry_run or (purge.state = short and not purge.signed_here))"
  signed:   "shown and purge.state != dry_run"
  tombed:   "shown and (purge.state = settling or purge.state = settled or purge.state = finalized)"
```

```yaml csd5-draft:view
flow: steward_purge
kotlin: []
instances:
  - {id: page, primitive: CardShell}
  # The selection card: the kind, its input, the reason.
  - {id: kind, primitive: Choice, var: kind, present: "ledger != idle and usable"}
  - {id: selection, primitive: Field, var: selection, present: "ledger != idle and usable"}
  - {id: reason, primitive: Field, var: reason, present: "ledger != idle and usable"}
  - {id: dry_refusal, primitive: FieldRow, present: "dry_said = refused"}
  - {id: dry_not_known, primitive: FieldRow, present: "dry_said = failed"}
  # "What this does NOT reach" (§5), always drawn.
  - {id: not_reached, primitive: FieldRow}
  # The purge in flight.
  - id: purge
    primitive: StateBlock
    of: purge
    states:
      idle:             "purge = idle"
      loading:          "purge = pending"
      error:            "purge = failed"
      refused:          "purge = ok and purge.kind = refused"
      not_on_this_node: "purge = ok and purge.kind = not_served"
      empty:            "purge = ok and purge.kind = none"
      populated:        shown
  # The step strip, in the order 2.1 gives; `other` verbatim, never as finalized.
  - {id: strip, primitive: FieldRow, of: purge, present: shown}
  # The selection digest and the ledger it points at: the same string on the dry-run, the notice, both
  # confirms and the ledger row.
  - {id: digest, primitive: FieldRow, of: purge, present: shown}
  - {id: ledger_ref, primitive: FieldRow, of: purge, present: shown}
  # One row per table the selection reaches, the derived rows apart, and the sample (at most 20 ids, JCS order).
  - {id: table_count, primitive: ItemRow, of: purge, per: table, present: shown}
  - {id: derived_count, primitive: FieldRow, of: purge, per: table, present: "shown and purge.derived"}
  - {id: sample, primitive: ItemRow, of: purge, per: sample, present: shown}
  # The notice and its count, m and N as the node reports them; one row per voice counted.
  - {id: notice, primitive: FieldRow, of: purge, present: signed}
  - {id: count, primitive: FieldRow, of: purge, present: signed}
  - {id: voice, primitive: ItemRow, of: purge, per: voice, present: signed}
  # Settling: the dwell and when it ends; the rows are still held. Settled says so beside Finalize.
  - {id: dwell, primitive: FieldRow, of: purge, present: "shown and (purge.state = settling or purge.state = settled)"}
  # One row per plane the tombstones reach (claims, bytes, entities), each with its count.
  - {id: plane, primitive: ItemRow, of: purge, per: plane, present: tombed}
  - {id: finalized, primitive: FieldRow, of: purge, present: "shown and purge.state = finalized"}
  - {id: purge_refusal, primitive: FieldRow, present: "said = refused"}
  - {id: purge_not_known, primitive: FieldRow, present: "said = failed"}
  # Execute's refusal by its id, with its fields, and that nothing was purged. No override is drawn.
  - {id: exec_refusal, primitive: FieldRow, present: "exec_said = refused"}
  - {id: exec_not_known, primitive: FieldRow, present: "exec_said = failed"}
  # Sign: which canonical and how many rows; that the notice names this digest and nothing else; who signs.
  - id: sign_sheet
    primitive: ConfirmSheet
    while: signable
    confirm:
      - issue: sign
        on_ok:      [{set: {said: none}}, {ask: purge}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed}}, {ask: purge}]
  # Execute: which rows (the digest, the total), what changes (tombstoned on every plane, held until finalized),
  # under which notice.
  - id: execute_sheet
    primitive: ConfirmSheet
    while: "shown and purge.state = counted"
    confirm:
      - issue: execute
        on_ok:      [{set: {exec_said: none}}, {ask: purge}, {ask: ledger}]
        on_refused: [{set: {exec_said: refused}}, {ask: purge}]
        on_fail:    [{set: {exec_said: failed}}, {ask: purge}]
  # Finalize: which rows, that they are hard-deleted and the tombstones stay, and that no new signature is made.
  - id: finalize_sheet
    primitive: ConfirmSheet
    while: "shown and purge.state = settled"
    confirm:
      - issue: finalize
        on_ok:      [{set: {said: none}}, {ask: purge}, {ask: ledger}]
        on_refused: [{set: {said: refused}}]
        on_fail:    [{set: {said: failed}}, {ask: purge}]
  # Past purges.
  - id: ledger
    primitive: StateBlock
    of: ledger
    states:
      idle:             "ledger = idle"
      loading:          "ledger = pending"
      error:            "ledger = failed"
      refused:          "ledger = ok and ledger.kind = refused"
      not_on_this_node: "ledger = ok and ledger.kind = not_served"
      empty:            "ledger = ok and ledger.kind = listed and not ledger.rows"
      populated:        has_rows
  - {id: ledger_row, primitive: ItemRow, of: ledger, per: past, present: has_rows}
  # The contest path on every ledger row: a reconsideration (CC 4.5.5).
  - {id: contest, primitive: FieldRow, of: ledger, per: past, present: has_rows}
```

```yaml csd5-draft:acts
acts:
  # The screen asks on its own when it is opened. The model writes that as a press; it is not a control.
  - {id: load, present: "ledger = idle", effect: [{ask: ledger}, {ask: purge}]}
  - {id: refresh, present: "ledger != idle and ledger != pending", effect: [{ask: ledger}, {ask: purge}]}
  - id: dry_run
    present: "ledger != idle and usable"
    enabled: ready
    reason: mobile.common_required
    effect:
      - issue: dry_run
        on_ok:      [{set: {dry_said: none, exec_said: none}}, {ask: purge}]
        on_refused: [{set: {dry_said: refused}}]
        on_fail:    [{set: {dry_said: failed}}, {ask: purge}]
  - {id: dry_dismiss, present: "dry_said != none", effect: [{set: {dry_said: none}}]}
  # After a refused Execute: a changed selection needs a fresh dry-run and a fresh notice (§1 claim 1).
  - id: fresh_dry_run
    present: "exec_said = refused and usable"
    enabled: ready
    reason: mobile.common_required
    effect:
      - issue: dry_run
        on_ok:      [{set: {dry_said: none, exec_said: none}}, {ask: purge}]
        on_refused: [{set: {dry_said: refused}}]
        on_fail:    [{set: {dry_said: failed}}, {ask: purge}]
  - {id: sign, present: signable, effect: [{set: {said: none}}, {open: sign_sheet}]}
  # Absent below the count. Pressed again after a refusal, it opens the same sheet again.
  - {id: execute, present: "shown and purge.state = counted", effect: [{set: {exec_said: none}}, {open: execute_sheet}]}
  - {id: finalize, present: "shown and purge.state = settled", effect: [{set: {said: none}}, {open: finalize_sheet}]}
  - {id: said_dismiss, present: "said != none", effect: [{set: {said: none}}]}
  - {id: exec_dismiss, present: "exec_said != none", effect: [{set: {exec_said: none}}]}
```

### 2.2 What the walked blocks leave out

* **The signer picker and the hardware token.** Which keys are voices is open
  (2.3, item 1), and so is the read that lists them: v0.7.5 serves the holders
  of the bundle in force at `GET /v1/accord/holders`
  (`src/accord_invoke.rs:164`, §3's last row); `GET /v1/accord-holders` is the
  0.5.x route, which v0.7.5 does not serve. The draft lets the node refuse a voice
  that is not a holder's and models no picker.
* **The typed digest on the Execute sheet** (§4: the first twelve characters,
  as `withdraw canonical` did). The ConfirmSheet's confirm is modelled; what it
  asks the steward to type is wording the model does not check.
* **The kinds of refusal apart.** One refused value per write is drawn by its
  id; the model does not tell `purge_count_waiting` (retryable: press Execute
  again later) from the mismatches (fresh dry-run) or `purge_unauthorised`.
  Fresh dry-run is offered after any refused Execute, which is a way forward
  for each of them; §2's table names no action for `purge_unauthorised`.
* **More than one purge in flight.** The draft reads one. Whether a second
  dry-run may start while one is in flight is not ruled; the selection card
  stays usable, and its dry-run's answer becomes the purge in flight.
* **A ledger row opened:** the per-table counts, the plane rows and every id,
  paged. Per-row detail and paging are left out, as wording and layout are.
* **Where the screen is entered.** §2 places it under Accord; whether it moves
  to the root community's surface is the card owner's to decide (the note
  under the stage block). No `entered_at:` is declared, so the `sign` cell
  (`widens: by_scope`, `confirm: if_widens`) is read by the row's scope alone:
  at `federation` it widens and confirms. **OPEN:** if the screen is placed on
  a federation-scope surface, CSD5.md §4's `by_scope` rule (CC 4.5.13) reads
  the voice as not widening and the cell gives `confirm: false`, so a voice
  that authorises an act that cannot be undone would be one step. Whether that
  is right is CIRISConstitution's to say (the cell); this card keeps
  `confirm: true` as the model's `csd:model` binding gives it.

### 2.3 What changed in sections 1 to 4, and what stays open

The draft's author found these places where CIRISConstitution at the pin
contradicts what sections 1 to 4 said; the reviewer checked each against CC at
`6fb9dae` and brought §1 to §4 into line where it was card against model
(AGENTS.md: the model wins in the card). What stays open names who decides.

1. **Who signs — partly corrected, partly OPEN (CIRISConstitution).** The note
   under the stage block said a takedown is signed by one `takedown` duty
   holder with no count. CC 3.4.7's table gives that rule only to the legal
   bases (`part_3_the_namespace.md:2844`); a `steward_purge` notice is a
   counted row over the holders of the bundle in force (CC 3.1.1, `:33`; CC
   3.3.2, `:1668`), and the model agrees on the count (policy `cosigned`,
   `cosigned_act@trust_root`, authorship `counted`). Corrected in the note, §1
   and §1.1. **Still open:** the model's cell names the signer role `takedown`
   (source `derived`) while CC 3.1.1 names the bundle's holders. That is the
   model against CC's text, so the card records it, cites the model, and
   CIRISConstitution decides; the CC owner is to be told.
2. **No partial purge — corrected.** CC 4.5.3: "A retraction the door cannot
   admit **aborts** the purge … A purge is whole or not at all"
   (`part_4_composition_governance.md:1720`). §1 claim 4, §2's
   `purge_retraction_inadmissible` field and refusal table, §4's stopped flow,
   §5 acceptance 4 and §6 answer 2 described "N of M retracted; retry
   continues"; each now says the purge aborted with nothing purged, and the
   way forward is a fresh dry-run. The tag `txt_purge_stopped` stays for the
   abort.
3. **Settle is a dwell — corrected.** CC 4.5.3 makes it `W` = 72 h after the
   tombstone, "not a peer acknowledgement … No acknowledgement plane exists",
   refused early as `purge_not_settled`. §1 claim 2, §2's `purge_settle` (now a
   `string`, no longer `unconfirmed`), §3's settle row and §6 answer 4 no
   longer read it as acknowledgements. Persist reports `settles_at`
   (`src/ask/steward.rs:265-267`).
4. **One write per voice — corrected.** A counted row is one statement per
   voice over the same payload (CC 3.1.1), so §3's propose / cosign / pending
   rows and §4's "propose, then cosign" are one `sign` write plus the purge
   read; there is no byte-identical partial passed between holders.
5. **No key plane — corrected.** CC 2.4.1.1 (`part_2_the_grammar.md:429`): a
   purge never tombstones or deletes a key. §2's `x_private:key_revocation`
   field (`row_purge_plane_keys`, "harness identities revoke-all") is removed.
6. **The `steward_purge` basis is registered — corrected.** The vendored
   registry (`1.0-rc24`) lists it among `takedown_notice:{basis}`'s closed
   bases; §2 now binds that family (`txt_purge_notice`) in place of
   `x_private:purge_authorisation`. The tombstones stay unbound: no tombstone
   family exists (CIRISConstitution#165).
7. **The holders route — corrected in §1.1, §2.2 and §3.** v0.7.5 serves
   `GET /v1/accord/holders` (`src/accord_invoke.rs:164`, the holders of the
   genesis bundle in force); `GET /v1/accord-holders` is 0.5.x and not served.
   Whether a signer picker reads it is item 1's open question.
8. **Persist's refusal tokens beyond the four** (`steward_purge.rs:87-144`)
   are now rows of §2's refusal table. `purge_human_subject_pending_notice_row`
   is persist-local and interim; whether persist v63.2.1 (the server's pin)
   still raises it is unread.
9. **Dropped — added.** The model's `cosigned_act` row drops a proposal whose
   count is not met inside its window (CC 4.5.13,
   `part_4_composition_governance.md:2233`). The draft and §2's strip draw it;
   how the route reports it is CIRISServer's to name (§3).

## 3. Contracts (who)

**There is no route.** The door is persist's: `Engine::steward_purge_execute`,
`steward_purge_counted` and `purge_finalize` (read at v63.2.0 `d66dca4`,
`src/engine.rs:4608`, `:5001`, `:5023`; CIRISServer v0.7.5 pins persist
v63.2.1 `630f777`, `Cargo.lock:1057-1059`, which no local checkout holds, so
the v63.2.0 lines are the nearest read). CIRISServer v0.7.5 serves none of it
(`python/ciris_server/routes.tsv`; its `POST /v1/accord/rows` door takes
accord invocation and lifecycle rows only, `src/accord_halt_status.rs:59-71`).
The HTTP surface is CIRISServer's, and the ask **is filed: CIRISServer#756**
(open, "Steward purge HTTP surface: /v1/accord/purge/*"; the client half is
CIRISClient#176). Every row below is `missing` and asked there. **#756's body
predates this revision:** it asks for "notice propose" and "notice cosign"
(accord signatures), "progress per plane" and a `purge_retraction_inadmissible`
without `reason`. Under CC 4.5.3 and CC 3.1.1 those become one sign write, no
per-plane progress, a whole-or-nothing abort and the 72 h dwell, as the rows
below say; #756 needs that correction (reported to the lead, not posted from
here). The shapes are what the card needs, so the server can answer one ask
instead of several.

| value | endpoint | owner | state |
|---|---|---|---|
| dry-run a selection; write the ledger | proposed: `POST /v1/accord/purge/dry-run` `{selection:{kind, …}, reason}` → `{selection_digest, ledger_ref, counts:[{table, rows, derived}], sample:[20 ids, JCS order], live_count}` | CIRISServer over `Engine::purge_rows` dry-run (CIRISPersist#1046) | **missing; asked in CIRISServer#756 (open).** The sample is deterministic: the first 20 ids in JCS order, a view of the ledger (#1046 answer 6) |
| one voice on the notice | proposed: `POST /v1/accord/purge/sign` `{selection_digest, ledger_ref, reason}` (this holder's statement over the notice's payload, signed on this device) → the notice's row id and the count as the node reads it | CIRISServer over persist's counted-row door | **missing; asked in CIRISServer#756 (open).** A `steward_purge` notice is a counted row: no author, no claimant, the bundle in force in `refs.head`, one statement per voice over the same payload (CC 3.1.1). The first voice and every later one are this one write; there is no propose, no partial and no cosign. The count is persist's (`steward_purge_counted`: `Counted`, `Short {reason}`, `Waiting {why}`, `src/ask/steward.rs:104-120`) |
| execute | proposed: `POST /v1/accord/purge/execute` `{notice_id, selection}` | CIRISServer over `Engine::steward_purge_execute(notice, selection, from)` | **missing; asked in CIRISServer#756 (open).** Answers persist's `StewardReport` (`{notice_id, selection_digest, records, tombstoned, settles_at}`, `src/ask/steward.rs:255-268`). Refusals by id, each with its body (§2's refusal table). No override field: a changed selection needs a fresh dry-run and a fresh notice |
| a purge's state | proposed: `GET /v1/accord/purge/{selection_digest}` | CIRISServer | **missing; asked in CIRISServer#756 (open).** One body for the strip: dry-run, short / counted / dropped with the voices, settling with `settles_at`, settled, finalized. The tombstones are written in one transaction, so there is no per-plane progress to poll |
| settle | the purge dwell, `W` = 72 h after the tombstone; no acknowledgement plane (CC 4.5.3) | CIRISPersist (`settles_at`; `purge_not_settled` refuses an early finalize) | **defined; not on any wire yet.** The route reports `settles_at`, which is what `x_private:purge_settle` draws |
| finalize (hard-delete) | proposed: `POST /v1/accord/purge/finalize` `{notice_id}` → over `Engine::purge_finalize(notice_id)` | CIRISServer over CIRISPersist (`engine.rs:4608`) | **missing; asked in CIRISServer#756 (open).** It is a second, explicit act after Settled, never automatic; refused `purge_not_settled` before the dwell ends and `purge_notice_unknown` for a notice this node never executed. It sits behind its own three-fact ConfirmSheet (§4) |
| the ledger, every id, paged | proposed: `GET /v1/accord/purge/ledger` and `GET /v1/accord/purge/ledger/{selection_digest}?page=` → the rows of `evidence/purges/<date>-<digest>.tsv` | CIRISServer · CIRISPersist (the TSV, attested at the next tag, #1028's predicate) | **missing; asked in CIRISServer#756 (open).** The ledger holds every id. The sample is its first page |
| who may call these | loopback plus the owner session, as the other accord ops are gated | CIRISServer | **missing**. The ops act on the canonical's own store. Off the machine the card draws `purge_loopback_only`, never an empty ledger (CSD-105's precedent, CIRISServer#652) |
| the holders, for a picker | v0.7.5: `GET /v1/accord/holders` (the holders of the genesis bundle in force; 503 `accord.holders_not_judged` when the root lane cannot be read) | CIRISServer (`src/accord_invoke.rs:164-170`) | **live on v0.7.5.** `GET /v1/accord-holders` is the 0.5.x route and v0.7.5 does not serve it. Whether these are the purge's voices is OPEN (the note under the stage block; §2.3 item 1) |

**The routes are prose until the server's issue names them.** The proposed
literals sit under `/v1/accord/` because that is where the root's other cosigned
ops live. The server may choose differently. When it does, these rows change to
match, and the card cites what the server ships.

## 4. Flow (how)

Every tag below is `proposed:`, so this section is the shape a flow will take
and does not run yet (CSD.md §1, `sketched`). Its order is the order
CIRISConstitution#165 fixes.

On the canonical's own machine, open Accord, then
`proposed:btn_accord_open_steward_purge`:

```yaml
expect:
  state: populated
  visible: ["proposed:card_purge_select", "proposed:chip_purge_kind_by_actor",
            "proposed:chip_purge_kind_by_predicate", "proposed:chip_purge_kind_by_classification",
            "proposed:chip_purge_kind_by_ids", "proposed:card_purge_ledger"]
  absent:  ["proposed:purge_ledger_error", "proposed:purge_loopback_only"]
```

Choose By predicate, type `trace_llm_calls.model = 'mock-model'`, give a
reason, then `proposed:btn_purge_dry_run`. The ledger is written first:

```yaml
expect:
  visible: ["proposed:txt_purge_selection_digest", "proposed:txt_purge_ledger_ref",
            "proposed:row_purge_sample_0", "proposed:txt_purge_not_reached"]
  count:   {of: "proposed:row_purge_sample_*", max: 20}
  each:    {of: "proposed:row_purge_count_*", number: {min: 1}}
  one_of:  {"proposed:strip_purge_state": [dry_run]}
```

`proposed:btn_purge_sign` opens a three-fact confirm (`proposed:sheet_purge_notice`).
The facts say which canonical's corpus and how many rows, what changes (the
notice names this digest and nothing else), and who signs (this holder, one
voice of the count the node reports). Cancel sends nothing. Every holder signs
the same notice from their own device with the same button; there is no
propose, no partial and no cosign (a counted row, CC 3.1.1). Confirming while
the count is not yet met:

```yaml
expect:
  visible: ["proposed:txt_purge_notice", "proposed:txt_purge_quorum",
            "proposed:row_purge_cosigner_holder_a1"]
  one_of:  {"proposed:strip_purge_state": [short]}
  absent:  ["proposed:btn_purge_execute", "proposed:btn_purge_sign"]
```

Once the node counts the notice, `proposed:btn_purge_execute` appears. Its
destructive confirm needs the digest's first twelve characters typed into
`proposed:input_purge_confirm_digest`, as `withdraw canonical` did on 0.5.x
(CSD-067). Execute writes every tombstone in one transaction, so the strip goes
from Counted straight to Settling:

```yaml
expect:
  visible: ["proposed:row_purge_progress_claims", "proposed:row_purge_plane_claims",
            "proposed:txt_purge_settling"]
  one_of:  {"proposed:strip_purge_state": [settling]}
  absent:  ["proposed:txt_purge_finalized", "proposed:btn_purge_finalize"]
```

Neither the Finalize button nor "finalized" appears before the dwell ends
(`W` = 72 h after the tombstone, CC 4.5.3). Once it does:

```yaml
expect:
  visible: ["proposed:txt_purge_settling", "proposed:btn_purge_finalize"]
  one_of:  {"proposed:strip_purge_state": [settled]}
  absent:  ["proposed:txt_purge_finalized"]
```

`proposed:btn_purge_finalize` opens its own destructive ConfirmSheet
(`proposed:sheet_purge_finalize`) with three facts:

* *which rows*: the digest, and the row total from the ledger;
* *what changes*: the rows are hard-deleted from this canonical, and the
  tombstones stay;
* *who acts*: this device, under notice att-4c1d…, with no new signature.

Cancel sends nothing. Confirming draws `proposed:txt_purge_finalized`, and the
strip reads Finalized.

Run the dry-run, let a row be added, then execute with the stale notice:

```yaml
expect:
  visible: ["proposed:txt_purge_refusal", "proposed:btn_purge_fresh_dry_run"]
  text:    {"proposed:txt_purge_refusal": "purge_selection_count_mismatch"}
  absent:  ["proposed:row_purge_progress_claims", "proposed:btn_purge_override"]
```

The absent `btn_purge_override` records the decision: no override path exists,
so none can be drawn.

When one record's retraction is inadmissible, the purge aborts whole and
nothing is written (CC 4.5.3):

```yaml
expect:
  visible: ["proposed:txt_purge_stopped", "proposed:btn_purge_fresh_dry_run"]
  text:    {"proposed:txt_purge_stopped": "purge_retraction_inadmissible"}
  one_of:  {"proposed:strip_purge_state": [counted]}
  absent:  ["proposed:row_purge_progress_claims", "proposed:btn_purge_retry"]
```

The absent `btn_purge_retry` records that there is no partial purge to
continue.

## 5. QA plan

**Platforms.** Desktop in practice. The ops act on the canonical's own store
behind loopback, as the other accord ops do. The card renders on all five, and
the other four draw `purge_loopback_only`.

**Acceptance (functional).**
1. The digest on the dry-run, the notice, the execute confirm, the finalize
   confirm and the ledger row is the same string.
2. Execute is absent until the node counts the notice. Each refusal renders by
   id with its fields, and no override control exists.
3. Settling and Settled never read as finalized. Finalize is only offered at
   Settled, and only through its ConfirmSheet; an early one is refused
   `purge_not_settled`.
4. An inadmissible retraction reads as "nothing was purged" and names the
   record and its plane. No retry of a partial purge is offered; a fresh
   dry-run is (CC 4.5.3).
5. The sample is at most 20 ids and matches the first page of the paged ledger.
6. The word "withdrawn" appears nowhere on the card (claim 3).

**Not tested here, by design.**
* Whether the selection is the right one. That is the voices' judgement, and
  the card's job is that they saw it.
* Replication of the tombstones to peers, and the dwell itself. That is the
  substrate's (CC 4.5.3), and a two-node fixture with a purge is not on
  TOPOLOGY.md.
* The ledger's attestation at the next tag (#1028's predicate). That is persist's
  release discipline.

**What this does NOT guarantee, said on the card** (`proposed:txt_purge_not_reached`,
always present, CSD-065's rule):
* Copies that peers hold go only when they apply the tombstone.
* A score over real evidence stands. Only scores over inadmissible evidence go
  with it (CLM-derived-rows-follow-reason).
* A payload sealed in another signed envelope cannot be reached (CC 2.6.1.3,
  CSD-039).

## 6. Persist's answers (CIRISPersist#1046)

Six questions were answered on CIRISPersist#1046 (v54.1.0). Each answer, what
it fixed on this card, and where CC at the model pin (`6fb9dae`) and persist
v63.2.0 have since superseded it:

1. **What the client calls.** The door is persist's and the HTTP
   surface is CIRISServer's. The `/v1/accord/purge/*` ask is CIRISServer#756
   (open); §3 marks every route "asked in CIRISServer#756".
2. **Refusal ids.** They are `purge_selection_count_mismatch
   {table, expected, found}` and `purge_retraction_inadmissible`, beside #165's
   two. **There is no override path**, because the notice binds the digest, and
   the card has no override state or control (the refusal table under §2's
   states, §4). *Superseded:* the answer said the door stops at the first
   inadmissible retraction with earlier records retracted and an idempotent
   retry; CC 4.5.3 now makes a purge whole or not at all, and persist aborts
   with nothing written (`steward_purge.rs:98-101`, body now carries `reason`).
3. **How the cosign is collected.** *Superseded:* the answer used the client
   and server's propose/cosign flow. A `steward_purge` notice is now a counted
   row, one statement per voice over the same payload (CC 3.1.1), counted by
   persist (`steward_purge_counted`). **Still open, for CIRISConstitution:**
   which keys are voices (the note under the stage block; §2.3 item 1).
4. **Progress and settle.** Hard-delete is a second, explicit
   `purge_finalize(notice_id)`, so Settled is a visible state with Finalize
   behind its own ConfirmSheet. *Superseded:* progress is no longer phased per
   plane (the tombstones are one transaction), and settle is no longer a
   peer-acknowledged retraction round: it is the purge dwell, `W` = 72 h after
   the tombstone, with no acknowledgement plane (CC 4.5.3); persist reports
   `settles_at`.
5. **Descend.** CSD-065's tier 3 moves onto `purge_rows` by actor,
   and `evict_actor` remains the bytes-plane primitive underneath. CSD-065's
   tier-3 row says so.
6. **The sample.** It is the first 20 ids in JCS order plus per-table
   counts. The ledger holds every id, and the sample is a view of it, so the
   ledger view pages every id (`row_purge_ledger_id_<i>`).

## 7. What this card is not

* **Not the subject's erasure.** That is CSD-039, `POST /v1/auth/erasure`, a
  consent act.
* **Not a community's brake.** That is CSD-065's ladder, under `slash`.
* **Not un-trusting a root.** That is CSD-105, one acceptance edge on this node.
* **Not the "manifest superseded" state.** CIRISPersist#1029's wrong-hash
  CanonicalBuild manifests are re-posted to CIRISRegistry, which upserts them. They
  are not purged here, and a re-registered manifest is CC 3.1.2.1's `supersedes`,
  not a tombstone. How it reads is a note on the card that shows build verdicts,
  CSD-052 §3 ("A superseded manifest").
