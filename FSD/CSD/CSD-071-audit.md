# CSD-071 — Audit (one card, five homes, and one list)

**CSD**: CSD-071 · **Standard**: CSD/3 (`CSD.md`) · **Origin**: the Locked Spec, wave 1
**Flow**: unwritten

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can read what happened — what acted, on what, with what outcome —
and see that the record is a chain rather than a list somebody typed.** Serves
**Transparency**.

Record is the place that answers *what happened here*. The deleted grid placed
it identically in all five circles ("one card, five homes", until
CIRISClient#547); CSD-149 §2.7 places it once, under More › the record, with
the circle filter. This CSD's finding was that the homes were five and the card
is one **list** — the same list, unscoped, in all
five circles (§2.2) — and that on a node build there is no list to read at all
(§2.1).

## 2. Surface (what)

```yaml csd:surface
surface: audit
screen: Audit
```

`nav_map` derives `destination_more -> nav_more_record` — the row's only card,
so the row opens it directly (CSD-149 §2.11).

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:audit_action
    use: display-only
    type: string
    example: "SPEAK"
    renders: "SPEAK — the action, colour-coded by severity"
    tag: "item_audit_entry_${entry.id.take(8)}"
  - ceg: x_private:audit_actor
    use: display-only
    type: string
    example: "wa-self-88b1"
    renders: "by wa-self-88b1"
    tag: "proposed:row_audit_actor"
  - ceg: x_private:audit_outcome
    use: display-only
    type: "enum[success,failure]"
    example: "success"
    renders: "the outcome chip — success / failure"
    tag: "proposed:chip_audit_outcome"
  - ceg: x_private:audit_timestamp
    use: display-only
    type: timestamp
    example: "2026-09-04T11:02:19Z"
    renders: "4 Sep, 11:02"
    tag: "proposed:row_audit_timestamp"
  - ceg: audit_chain:hash_continuity
    use: display-only
    type: string
    example: "e3b0c44298fc1c149afb…"
    renders: "Hash Chain — e3b0c44298fc1c149afb… (the first 24 characters)"
    tag: "proposed:row_audit_hash_chain"
  - ceg: x_private:audit_log_inclusion
    use: display-only
    type: bool
    example: true
    renders: "Included in the log — verified"
    tag: "proposed:chip_audit_inclusion"
  - ceg: x_private:audit_total
    use: display-only
    type: int
    example: 1284
    renders: "Showing 100 of 1,284"
    tag: "proposed:txt_audit_stats"
```

**`audit_chain:hash_continuity` is RESERVED** — `substrate-self-report` at
CC 3.4.3, owned by `persist`/CIRISPersist, CC 3.1.3 — so `display-only` is
enforced and correct: the client draws a chain value and does not compute one.

**And that is exactly the problem with how it is drawn.** The card prints
`hash.take(24) + "..."` under the label "Hash Chain"
(`AuditScreen.kt:566`) and never asks whether the chain is *continuous*. The
family is named `hash_continuity`; continuity is a predicate, and the surface
shows the input to it. A truncated hex string tells a reader "this is
cryptographic" and nothing about whether it verifies — which is the shape of
claim the anti-Goodhart rules name: a signal that reads as assurance and carries
none.

The agent serves the answer (`POST /v1/audit/verify/{entry_id}`, §3) and the
client never calls it, which is why the inclusion above is bound to a `proposed:`
tag on an element that does not exist. The measured fact is the plain field
`transparency_log.inclusion` on ciris-verify's attestation bundle, not a family:
the `transparency_log:*` families are retired (CC 3.4.10, v1.0-rc22) and
ciris-verify 23.6.0 and later emit none.

```yaml csd:states
populated: {tag: "proposed:list_audit_entries", renders: "newest first, one card per entry, with the stats bar above"}
empty:     {tag: "proposed:txt_audit_empty", renders: "Nothing has happened here yet. (Not: try adjusting your filters — see §2.1.)"}
loading:   {tag: "proposed:spinner_audit", renders: "a progress affordance in place of the list; the stats bar is not drawn"}
error:     {tag: "proposed:txt_audit_error", renders: "Could not read the record. This is NOT a report that nothing happened."}
unsupported: {tag: "proposed:txt_audit_unsupported", renders: "This node does not keep an audit feed. Nothing has been hidden from you — there is nothing here to read."}
```

**A fifth state is declared, and it is the one this surface is actually in on
half the builds.** CSD-005 established the precedent: `contacts_unsupported` for
a node too old to serve `GET /v1/contacts` is a distinct fact from an empty list
and gets its own tag and its own sentence. Audit needs the same and needs it
more, because the capability is not merely missing on old nodes — it is missing
on **every** node (§3).

All four required states exist as pixels (`AuditScreen.kt:125` error,
`:154` loading, `:165` empty, `:187` populated) and **none of them has a tag**.
The error card and the empty block are visually distinct — `errorContainer`
versus centred grey text — so the CSD/3 §2.2 requirement is met in the rendering
and unassertable in the harness.

### 2.1 The empty state never blames the reader for a build decision

A node serves no audit feed (§3). On a node the client raises
`RouteNotOnThisHost` and the screen renders `audit_not_on_this_node` ("…Nothing
was filtered out"), never "No audit entries found / Try adjusting your
filters": there are no filters to adjust, and a plausible empty would tell the
person the absence is their own doing. This is the failure mode AGENTS.md pins
for the wheels placeholder in a different register — *"a wheel that installs
and silently contains no client"* — and the remedy is the same: the absent
thing must raise or announce itself, never return a plausible empty.

**The typed refusal is right and `agentOnly` is not**: a node *does* record —
the attestation corpus is the record — and what is missing is a read route for
it (§3), not the events. Record stays offered on every build
(`ShellEntry.MORE_RECORD` holds no agent-only card).

### 2.2 Five circles, one unscoped list

`getAuditEntries` takes `severity`, `outcome`, `actor`, `eventType`, `limit`,
`offset`. It takes no cohort. `CIRISApp.kt` composes `AuditScreen` with no
circle argument, and the deleted grid placed the card in `ALL` five circles.

So Just me › Record and Everyone › Record rendered the **same rows**. Four of the
five circles are making a claim about scope that the read does not support, and
a person reasonably reads "Record, inside Family" as *what happened in my
family*.

CSD-006 makes `cohort_scope` one of the five receipt facts precisely because
"who can see it" is the question a circle *is*. An audit entry as served carries
no cohort at all.

**Recommended:** either the read gains a cohort filter (§3) and each circle
shows its own, or the card moves to a single home — and the honest single home
is **My things › Everything I shared**, next to Data and Storage, which is where
"what this device did" already lives. (CSD-149 §2.7 took the single home: More ›
the record, one list with the circle filter.) Five identical lists is the worst of the
three options, because it is the only one that implies a filter nobody applied.

## 3. Contracts (who)

Agent routes are verified against CIRISAgent `main`.

| value | endpoint | owner | state |
|---|---|---|---|
| audit entries | `GET /v1/audit/entries` | CIRISAgent `routes/audit.py:781` | **live on the agent**; the client reaches it through the generated SDK (`queryAuditEntriesV1AuditEntriesGet`) |
| one entry | `GET /v1/audit/entries/{entry_id}` | `routes/audit.py:919` | live, unused by this screen |
| **verify an entry** | `POST /v1/audit/verify/{entry_id}` | `routes/audit.py:1006` | **live and never called.** This is the answer to `audit_chain:hash_continuity` and the card shows the hash without it |
| export | `POST /v1/audit/export` | `routes/audit.py:1030` | live, unused |
| full-text search over the trail | `POST /v1/audit/search` | `routes/audit.py:970` | **live and never called** — a generated stub exists (`searchAuditTrailsV1AuditSearchPost`, `generated-api/.../AuditApi.kt:197`) and nothing in `shared/` uses it; the card narrows by severity / outcome through `entries`' own query parameters (`AuditViewModel.kt:129-131`) and has no text search at all. It takes `search_text`, `entity_id`, `severity`, `outcome`, and no cohort — the same gap CIRISAgent#1205 names for `entries` |
| **any audit feed on a node** | **missing — there is no route.** `git grep` over `origin/main -- 'src/*.rs'` finds no `/v1/*audit*` among the node's routes | CIRISServer | this is why §2.1 happens |
| a cohort filter | **missing** on both | CIRISAgent + CIRISServer | blocks §2.2 |

**The node gap is the substantive ask.** A node holds an attestation corpus with
`asserted_at`, `attesting_key_id`, dimension and `cohort_scope` on every row —
everything Record needs and more than the agent's feed carries, including the
circle scope §2.2 wants. **Ask: CIRISServer — serve the corpus as a record feed
(`GET /v1/attestations?cohort=…&since=…`), so the Record tab has something to
read on a node build and each circle can read its own.** Without it, Record is
agent-only in fact while placed as though it were not.

## 4. Flow (how)

Real tags only. The screen's fourteen tags are the back button, refresh, load
more, the filter toggle, ten filter chips and the per-entry row.

Land on `Audit` (Just me › Record, derived).

```yaml
expect:
  visible: [btn_audit_refresh, btn_audit_toggle_filters]
```

Open the filters:

```yaml
expect:
  visible: [btn_filter_severity_all, btn_filter_severity_info,
            btn_filter_severity_warning, btn_filter_severity_error,
            btn_filter_outcome_all, btn_filter_outcome_success,
            btn_filter_outcome_failure, btn_filter_clear]
```

Against an agent with history:

```yaml
expect:
  count: {of: "item_audit_entry_*", min: 1}
```

Against a node build — **the tag below is `proposed:`, so this step cannot run
yet.**

```yaml
expect:
  state: unsupported
  visible: ["proposed:txt_audit_unsupported"]
```

Without the tag, a run sees zero `item_audit_entry_*` elements, and
`count: {eq: 0}` is legal only against an explicit `state: empty` (CSD/3 §3).
That is the empty-set trap, on the surface whose whole job is the record.

## 5. QA plan

**Platforms.** All five. The hop is derived and identical on each. The
**corners** are what matter here rather than the platforms: `LOCAL_NODE` and
`REMOTE_NODE` are where §2.1 bites, and `testing/cases.py` has no audit case in
either.

**Acceptance — functional**
1. "Nothing happened" / "could not read" / "this build keeps no feed" are three
   renderings.
2. The hash chain is shown with its verification, or not shown.
3. Record in a circle shows that circle's record, or the card has one home.
4. Filter chips change the list and `btn_filter_clear` restores it.

**Not tested here.**
* **The chain itself.** Continuity is a persist property reported by the
  substrate (`audit_chain:hash_continuity`, CC 3.4.3 substrate-self-report). A
  client assertion over a truncated hex prefix would be theatre.
* **Acceptance 1, 2 and 3**, entirely — each is blocked on a different thing
  (§2 tags, an uncalled route, and a missing filter).
* **Load-more pagination.** `hasMore` drives `btn_audit_load_more` and the
  offset paging behaviour differs between the agent's feed and anything a node
  might serve; nothing pins it.

## 7. Status

Card vs API checked against CIRISAgent `main` and CIRISServer. Tests:
`client/shared/src/desktopTest/.../viewmodels/RuntimeGroupReviewTest.kt`, each
shown red before being believed.

**Holds:** query names match; a bare node's Record tab is honest rather than
an error (§2.1); back goes to the placed parent.

**Open**
- The one list in five circles: `blocked_by: CIRISAgent#1205`.
- Filters apply only to the graph source; SQLite and JSONL rows are merged in by
  time alone (`audit.py:187-191, 262-266`), so a filtered view shows
  non-matching rows and `total` is off (CIRISAgent, not yet filed).
- **Per-entry integrity is drawn** in an entry's security block (an
  `Integrity` row, `txt_audit_integrity_{id}`), from CIRISAgent 3.1's
  `integrity_valid` and the answer's `integrity_checked`
  (`auditIntegrity`, `AuditScreen.kt`; `AuditIntegrityTest`):
  - `false`: "Not intact", with each of `integrity_warnings` as a detail line
    in the agent's English (`txt_audit_integrity_warning_{id}_{n}`);
  - `null`, or no member: "Not verified", never intact and never a fault
    (many entries, those only the graph holds);
  - `true` with `integrity_checked: true` beside the entries: "Intact";
  - `true` without it (an agent before 3.1, whose `true` was never checked):
    nothing is drawn, as before. No version string is read.
  `GET /v1/audit/entries/{id}?verify=` is still uncalled; its
  `signature_valid`, `hash_chain_valid` and `verified_at` are nullable in the
  model (hand-edited in `generated-api`, as are the integrity members).

**Stage:** `building`.
