# CSD-071 — Audit (one card, five homes, and one list)

**CSD**: CSD-071 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.3) · **Origin**: the Locked Spec, wave 1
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
so the row opens it directly (CSD-149 §2.11). In the Kotlin the row is
`ShellEntry.MORE_RECORD` (`ShellDestination.kt:123`), which holds `NavSurface.Audit`
alone and marks it agent-only on no build, so `openEntry` opens `Screen.Audit`
straight from the row on every build, and back from it is More's rows
(`destinationsBack`). The screen is drawn inside the shell. Its view model is
the app's (`CIRISApp.kt`, `viewModel { AuditViewModel(apiClient) }`), and each
visit starts with nothing read and no filter picked all the same.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:audit_action
    use: display-only
    type: string
    example: "SPEAK"
    renders: "SPEAK — the action, colour-coded by severity"
    tag: "row_audit_entry.${entry.id}"
  - ceg: x_private:audit_actor
    use: display-only
    type: string
    example: "wa-self-88b1"
    renders: "by wa-self-88b1"
    tag: "txt_audit_actor.${entry.id}"
  - ceg: x_private:audit_outcome
    use: display-only
    type: "enum[success,failure]"
    example: "success"
    renders: "the outcome chip — Success / Failure, Error and Unknown where that is what was sent, in the reader's language; a word the app has none for is drawn as it was sent"
    tag: "chip_audit_entry_outcome.${entry.id}"
  - ceg: x_private:audit_timestamp
    use: display-only
    type: timestamp
    example: "2026-09-04T11:02:19Z"
    renders: "2026-09-04 11:02 by this device's own clock, and the time alone on the day itself"
    tag: "txt_audit_when.${entry.id}"
  - ceg: audit_chain:hash_continuity
    use: display-only
    type: string
    example: "e3b0c44298fc1c149afb…"
    renders: "Hash Chain — e3b0c44298fc1c149afb… (the first 24 characters), only with the Integrity line beside it"
    tag: "txt_audit_hash_chain.${entry.id}"
  - ceg: x_private:audit_integrity
    use: display-only
    type: "enum[intact,not_intact,not_verified]"
    example: "not_intact"
    renders: "Integrity — Intact / Not intact (with the AI assistant's reasons under it) / Not verified, in the open row; nothing when the answer gives no reading the client draws"
    tag: "txt_audit_integrity_${entry.id}"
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
    renders: "of 1284 total, beside 'Showing 100 entries' (stat_audit_showing), while there is more than the rows drawn"
    tag: stat_audit_total
```

**`audit_chain:hash_continuity` is RESERVED** — `substrate-self-report` at
CC 3.4.3, owned by `persist`/CIRISPersist, CC 3.1.3 — so `display-only` is
enforced and correct: the client draws a chain value and does not compute one.

**And that is why it is never drawn alone.** The card prints
`hash.take(24) + "..."` under the label "Hash Chain" (`AuditScreen.kt`). The
family is named `hash_continuity`; continuity is a predicate, and the value is
the input to it. A truncated hex string tells a reader "this is
cryptographic" and nothing about whether it verifies — which is the shape of
claim the anti-Goodhart rules name: a signal that reads as assurance and carries
none. So the chain line stands with the Integrity line, or not at all.

The AI assistant serves `POST /v1/audit/verify/{entry_id}` (admin only, §3),
which the client never calls. On every row of the list it
also sends `integrity_valid` and `integrity_warnings`, and the client now
decodes them, with the answer's `integrity_checked`, into an Integrity line in
the open row (§2.3, §7): "Intact", "Not intact" with the AI assistant's reasons,
or "Not verified". Where the answer gives no reading the client will draw,
neither line is drawn. The inclusion above is still bound to a `proposed:` tag
on an element that does not exist. The measured fact is the plain field
`transparency_log.inclusion` on ciris-verify's attestation bundle, not a family:
the `transparency_log:*` families are retired (CC 3.4.10, v1.0-rc22) and
ciris-verify 23.6.0 and later emit none.

```yaml csd:states
populated: {tag: "proposed:state_audit_list__populated", renders: "newest first, one card per entry, with the stats bar above. state_audit_list says it by its value; list_audit_entries is the scroll list of the whole page, drawn in every state"}
empty:     {tag: audit_empty, renders: "Nothing has happened here yet. (audit_nothing_yet. Not: try adjusting your filters — see §2.1.) With a severity or an outcome picked: No audit entries found (audit_no_entries)"}
loading:   {tag: spinner_audit, renders: "a progress affordance in place of the list; neither the stats bar nor a row of an earlier answer is drawn"}
error:     {tag: audit_error, renders: "Could not read the record. This is NOT a report that nothing happened: 'Couldn't read this' and its second line (mobile.state_read_failed, mobile.state_read_failed_body) from ReadFailureBlock, with the failure's own English text under them"}
not_on_this_node: {tag: audit_not_on_this_node, renders: "'This device doesn't keep an AI assistant audit log. Nothing was filtered out.' (mobile.audit_not_on_this_node): a device with no AI assistant, where the client does not ask, or a bare 404"}
refused:   {tag: state_audit_list__refused, renders: "the AI assistant answered no: the owner's stop (notice.stop.text), a 401 (auth.not_signed_in, auth.session_expired), or its rate limiter's 429 (mobile.state_too_many_requests)"}
idle:      {tag: "proposed:state_audit_list__idle", renders: "before the screen's first ask. The read is asked as the screen opens, so nothing rests here"}
```

**A fifth state is declared, and it is the one this surface is actually in on
half the builds.** CSD-005 established the precedent: `contacts_unsupported` for
a node too old to serve `GET /v1/contacts` is a distinct fact from an empty list
and gets its own tag and its own sentence. Audit needs the same and needs it
more, because the capability is not merely missing on old nodes — it is missing
on **every** node (§3). It was named `unsupported` here; it is the registry's
`not_on_this_node`, and the Kotlin draws it (`audit_not_on_this_node`).

The required states are told apart by tag now: `spinner_audit` (loading),
`audit_empty` (empty), `audit_error` and `audit_not_on_this_node` (from
`ReadFailureBlock`), and the list's own tag,
`state_audit_list`, says the state it is in, populated included.
`list_audit_entries` is the scroll list that holds the filters, the spinner,
the empty block and the rows alike; while rows are drawn it also says the state
the next page is in (`state_audit_next_page`).

### 2.1 The empty state never blames the reader for a build decision

A node serves no audit feed (§3). On a device whose probed mode is a node with
no AI assistant the client does not ask: `getAuditEntries` raises
`RouteNotOnThisHost` before any call (`nodeSkip`, `CIRISApiClient.kt:13889`),
and the screen renders `audit_not_on_this_node` ("…Nothing was filtered out"),
never "No audit entries found / Try adjusting your filters": there are no
filters to adjust, and a plausible empty would tell the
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
five circles made a claim about scope that the read does not support, and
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

**Today the screen has the one home and reads no circle.** It is opened in no
one circle (CSD-149 §6.2: a list of several circles reads no `circle`), and the
"circle filter" §2.7 names is not built: what the person picks on this screen is
a severity, an outcome and a page size (`AuditFilter`, `AuditScreen.kt`),
none of them a circle, and no route could answer one (§3; gap
`circle-filter-not-built`). So the one list is still the unscoped list §2.2
found, now drawn once instead of five times.

### 2.3 The screen as a function of its inputs (CSD/5)

The screen is a function of two reads (the first page and the next one), the
person's filters, the open filter panel and the open row. Both reads are the
AI assistant's one route. The app sends it to the node, and a node with an AI
assistant folded in passes every route it does not serve itself to the
assistant (CIRISServer v0.7.5 `src/compose.rs:1612-1626`; `/v1/audit` is one of
`BRAIN_PREFIXES`, `src/brain_fold.rs:22-37`). Line numbers below are CIRISAgent
v3.0.13 and CIRISServer v0.7.5, **read from source**; nothing here was observed
on a node.

**The screen reads no `circle`.** It is opened in no one circle (§2.2), and
what the person picks is a filter of their own (locals), not a circle. **It
reads no `mode` either.** On a device with no AI assistant the client does not
ask (`nodeSkip`) and draws `audit_not_on_this_node`; with one, a bare 404 is
drawn the same way (`ReadFailure.of`, `ReadFailure.kt:38-46`). Both are the
`not_here` answer below, as CSD-016 §2.1 has it: the drawing does not depend on
the mode, only on that answer.

```yaml csd:inputs
local:
  # The filter panel is open (AuditScreen.kt `showFilters`, a remember: closed each time the screen opens).
  filters_open: {type: bool}
  # The filters (AuditFilter, AuditScreen.kt). `all` asks for every entry; `one` stands for any one
  # option picked: info, warning or error; success or failure (AuditFiltersSection).
  severity: {type: enum, values: [all, one]}
  outcome:  {type: enum, values: [all, one]}
  # The page size: 100 unless 50 or 200 is picked. `other` stands for either.
  limit:    {type: enum, values: [l100, other]}
  # A row is open and draws its detail (AuditScreen.kt `expandedEntryId`, a remember). One row stands for
  # every row (CSD5 section 6, item 3).
  expanded: {type: bool, lives_while: has_rows}
reads:
  # GET /v1/audit/entries?severity&outcome&limit&offset=0 (CIRISAgent v3.0.13 routes/audit.py:862-962,
  # query_audit_entries; AuthObserverDep, the lowest role, so any signed-in session, routes/_common.py:47). The
  # client's call: CIRISApiClient.getAuditEntries (queryAuditEntriesV1AuditEntriesGet). Rows are merged from the
  # graph, the chain (SQLite) and the JSONL file, newest first (:782-815), filtered by every filter alike
  # (_entry_matches, :818-856), and cut to the page (:952-953).
  #   listed: 200 {data: {entries: [{id, action, actor, timestamp, context, signature, hash_chain,
  #     storage_sources, integrity_valid, integrity_warnings}], total, offset, limit}} (:54-91, :955-960).
  #   refused: 423 {detail: {kind: stopped_by_owner, message, since}}, the owner's stop, to a caller with a valid
  #     session (middleware/held_allowlist.py:52-81; /v1/audit is not on the allowlist, :27-37). `kind` is the id.
  #   declined: 401 {detail: "Missing authorization header" | "Invalid authorization format" | "Invalid session
  #     token"} (dependencies/auth.py:169-185, :338), when the client's session gate lets it stand. A sentence and
  #     no id, so it is not named `refused` and nothing is keyed on it. The 403 of require_observer cannot be
  #     reached: every role is at least OBSERVER.
  #   limited: 429 {detail, error: rate_limit_exceeded, retry_after, message} (middleware/rate_limiter.py:300-316).
  #   not_here: a bare 404. A node with no AI assistant mounts no fallback (src/compose.rs:1619-1626), and a
  #     request an AI assistant bounces back to the node is answered 404 "no such route on this node or its brain"
  #     (src/proxy.rs:70-74, :126-129). On a device whose probed mode is a node the client does not ask and raises
  #     RouteNotOnThisHost (CIRISApiClient.kt:13889), drawn the same.
  # Any other answer is `failed`: the agent's 503 "Audit service not available" (:154-159, constants.py:9) and
  # 500 str(e) (:961-962), its 503 when it cannot judge the session (dependencies/auth.py:440-444), the node's
  # 502 when its AI assistant does not answer (src/proxy.rs:281-284), a timeout, a body that does not decode.
  entries:
    via: {verb: GET, path: /v1/audit/entries}
    of: [severity, outcome, limit]
    carries:
      answer: {type: enum, values: [listed, refused, declined, limited, not_here], keyed_on: kind, served_by: agent}
      # At least one entry is listed.
      rows: {type: bool, facet: data}
      # `total` is more than the page asked for (AuditViewModel.kt, hasMore).
      more: {type: bool, facet: data}
      # A listed entry carries a hash_chain (Optional, audit.py:64).
      chained: {type: bool, facet: data}
      # A listed entry's context says something: the client writes a line for each member of it that was sent and that it
      # draws, and nothing where there is none (contextLines, AuditViewModel.kt).
      has_context: {type: bool, facet: data}
      # What a listed entry's integrity reads as in the client (auditIntegrity, AuditScreen.kt), from the
      # entry's integrity_valid and the answer's integrity_checked (decoded as `== true`, CIRISApiClient.kt:13979):
      # `not_intact` is integrity_valid false; `not_verified` is integrity_valid null or not sent; `intact` is true
      # on an answer that carries integrity_checked: true; `unsaid` is true on one that does not, and draws nothing.
      # At v3.0.13 the entry's model declares integrity_valid a bool with the default true (audit.py:66-67; the
      # route sets it at :672-676), and the answer's model carries no integrity_checked (:84-90), so the client
      # reads a row sent true as `unsaid` and one sent false as `not_intact`. An assistant from 3.1.0 on sends
      # integrity_checked: true, and null for an entry it did not check (v3.1.1 routes/audit.py:68-104): `intact` and
      # `not_verified` (read from source).
      integrity: {type: enum, values: [intact, not_intact, not_verified, unsaid]}
      # The entry carries at least one of integrity_warnings (CIRISApiClient.kt:13973, `.orEmpty()`).
      warned: {type: bool, facet: data}
    where:
      - "entries.answer = listed or not entries.rows"
      - "entries.rows or not entries.more"
      - "entries.rows or not entries.chained"
      - "entries.rows or not entries.has_context"
      - "entries.rows or entries.integrity = unsaid"
      - "entries.rows or not entries.warned"
  # The next page: the same route, its offset one page further on than the last page listed (AuditViewModel.loadMore).
  # Its rows are added under the ones held, an entry they hold already left out. Its answers are the first page's.
  next:
    via: {verb: GET, path: /v1/audit/entries}
    of: [severity, outcome, limit]
    carries:
      answer: {type: enum, values: [listed, refused, declined, limited, not_here], keyed_on: kind, served_by: agent}
      # There is still more after this page.
      more: {type: bool, facet: data}
    where:
      - "next.answer = listed or not next.more"
defs:
  listed:      "entries = ok and entries.answer = listed"
  has_rows:    "entries = ok and entries.answer = listed and entries.rows"
  next_listed: "next = ok and next.answer = listed"
  more_left:   "(entries.more and not (next = ok and next.answer = listed)) or (next = ok and next.answer = listed and next.more)"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AuditScreen.kt
instances:
  # The page: the scroll list that holds the filters, the spinner, the empty block and the rows.
  - {id: page, primitive: CardShell, was: list_audit_entries}
  # The stats bar (AuditStatsBar): how many rows are drawn, and the total the AI assistant counted while there is
  # more to load, the last page's total once a next page is added. A count is a reading, so only once the first
  # page is listed.
  - {id: showing, primitive: Metric, of: entries, present: listed, shown: listed}
  - {id: total, primitive: Metric, of: entries, present: "has_rows and more_left", shown: listed}
  # The filters (AuditFiltersSection), the list's first item while the panel is open. A pick asks the
  # first page again over it, and an answer to the old question is not drawn (L11).
  - id: severity
    primitive: Choice
    var: severity
    present: filters_open
    on_change: [{ask: entries}, {drop: [next]}]
    was: [btn_filter_severity_all, btn_filter_severity_info, btn_filter_severity_warning, btn_filter_severity_error]
  - id: outcome
    primitive: Choice
    var: outcome
    present: filters_open
    on_change: [{ask: entries}, {drop: [next]}]
    was: [btn_filter_outcome_all, btn_filter_outcome_success, btn_filter_outcome_failure]
  - id: limit
    primitive: Choice
    var: limit
    present: filters_open
    on_change: [{ask: entries}, {drop: [next]}]
    was: ["btn_filter_limit_$limit"]
  # The list's one block. `refused` is the AI assistant's no: the owner's stop (keyed on detail.kind), a 401, or
  # the rate limiter's 429; each draws its own sentence (reading the blocks, below).
  - id: list
    primitive: StateBlock
    of: entries
    states:
      idle:             "entries = idle"
      loading:          "entries = pending"
      error:            "entries = failed"
      refused:          "entries = ok and entries.answer in [refused, declined, limited]"
      not_on_this_node: "entries = ok and entries.answer = not_here"
      empty:            "listed and not entries.rows"
      populated:        has_rows
    was:
      loading: spinner_audit
      error: audit_error
      not_on_this_node: audit_not_on_this_node
      empty: audit_empty
  # One card per entry (AuditEntryCard): when, the action's badge, who acted, the outcome's badge.
  - {id: entry, primitive: ItemRow, of: entries, per: entry, present: has_rows, was: "row_audit_entry.${entry.id}"}
  - {id: when, primitive: FieldRow, of: entries, per: entry, present: has_rows, was: "txt_audit_when.${entry.id}"}
  - {id: action, primitive: Chip, of: entries, per: entry, present: has_rows, was: "chip_audit_action.${entry.id}"}
  - {id: actor, primitive: FieldRow, of: entries, per: entry, present: has_rows, was: "txt_audit_actor.${entry.id}"}
  - {id: entry_outcome, primitive: Chip, of: entries, per: entry, present: has_rows, was: "chip_audit_entry_outcome.${entry.id}"}
  # The open row: what the entry's context says, where it says something, and the hash chain where the entry carries
  # one and has an Integrity line to stand beside: the first 24 characters, never a verdict of its own (section 2).
  - {id: details, primitive: FieldRow, of: entries, per: entry, present: "has_rows and expanded and entries.has_context", was: "txt_audit_details.${entry.id}"}
  - {id: hash_chain, primitive: FieldRow, of: entries, per: entry, present: "has_rows and expanded and entries.chained and entries.integrity != unsaid", was: "txt_audit_hash_chain.${entry.id}"}
  # The open row's Integrity line: "Intact", "Not intact" or "Not verified" (audit_integrity_intact,
  # audit_integrity_not_intact, audit_integrity_not_verified, auditIntegrityKey), and nothing when the entry's
  # integrity is `unsaid`.
  - {id: integrity, primitive: FieldRow, of: entries, per: entry, present: "has_rows and expanded and entries.integrity != unsaid", was: "txt_audit_integrity_${entry.id}"}
  # Under "Not intact", each of the entry's integrity_warnings as the AI assistant wrote it, in its English.
  # One line stands for every line.
  - {id: integrity_warning, primitive: FieldRow, of: entries, per: entry, present: "has_rows and expanded and entries.integrity = not_intact and entries.warned", was: "txt_audit_integrity_warning_${entry.id}_$i"}
  # The next page, under the rows: out, failed, refused, not here, or added.
  - id: next_page
    primitive: StateBlock
    of: next
    present: has_rows
    states:
      idle:             "next = idle"
      loading:          "next = pending"
      error:            "next = failed"
      refused:          "next = ok and next.answer in [refused, declined, limited]"
      not_on_this_node: "next = ok and next.answer = not_here"
      populated:        next_listed
```

```yaml csd:acts
acts:
  # Not a press: the screen asks when it opens (CIRISApp.kt, Screen.Audit -> startPolling ->
  # fetchAuditEntries).
  - {id: entry, present: "entries = idle", effect: [{ask: entries}]}
  # The top bar's refresh. Off while a read is out, and it says why.
  - {id: refresh, slots: [reason], enabled: "entries != pending and next != pending", reason: mobile.state_loading, effect: [{ask: entries}, {drop: [next]}]}
  # The top bar's Filters / Hide filters.
  - {id: toggle_filters, effect: [{toggle: filters_open}]}
  # Clear in the filter panel: every filter back to its start, and the first page asked again.
  - {id: clear_filters, present: filters_open, effect: [{set: {severity: all, outcome: all, limit: l100}}, {ask: entries}, {drop: [next]}], was: btn_filter_clear}
  # Load More under the rows, while there is more and no read is out.
  - {id: load_more, present: "has_rows and more_left and entries != pending and next != pending", effect: [{ask: next}]}
  # A press of a card opens or closes it.
  - {id: toggle, per: entry, present: has_rows, effect: [{toggle: expanded}], was: "btn_audit_toggle.${entry.id}"}
```

**Reading the blocks.** Nothing on this screen writes: it reads one route and
draws what came back. The screen asks the first page when it opens and again on
Refresh, on Clear and on every pick of a filter; an answer to the old question
is not drawn (L11). Refresh is off while a read is out and says why
("Loading", `mobile.state_loading`). The stats bar is drawn once a page is
listed, an empty one included ("Showing 0 entries"), and the total only when
the AI assistant counted more than the rows drawn. Load More asks the next page
and adds its rows under the ones held; it is there while the last page said
there is more. A row's press opens it: what the entry's context says, and the
Integrity line where the entry gives a reading the client draws, with the hash
chain beside it where the entry carries one. An entry whose context says nothing
opens without that part, and a row is closed again once the first page is asked
again. The open row's other lines (the
questions pondered, the tool and its result, the signature and the storage the
entry was found in) are lines the model does not follow.

*The filters.* `one` stands for any one option, so the model checks one picked
value against All and not each of them: info, warning or error for the
severity, success or failure for the outcome, and 50 or 200 against the page
size of 100. They are the person's, not a circle (§2.2). A filter is applied
to every source the AI assistant reads alike at v3.0.13 (`_entry_matches`,
`routes/audit.py:818-856`).

*The refusals.* `refused` is one state for three answers, each with its own
sentence, as CSD-016 §2.1 has them: the owner's stop is keyed on the 423's
`detail.kind` (`notice.stop.text`); a 401 has no id, and what the screen says
follows from whether this device sent a session (`auth.not_signed_in`,
`auth.session_expired`); the 429 carries `error: rate_limit_exceeded`
(`mobile.state_too_many_requests`). Each is the refused state. A bare 404 is a
route this host does not have.

*The Integrity line.* It is the client's reading of two members the AI
assistant sends, the entry's `integrity_valid` and the answer's
`integrity_checked` (`auditIntegrity`, `AuditScreen.kt`; held by
`AuditIntegrityTest`). False is "Not intact", with each of the entry's
`integrity_warnings` under it as a line in the AI assistant's own English. Null,
or no member, is "Not verified": never intact and never a fault. True is
"Intact" only on an answer that carries `integrity_checked: true`; on one that
does not, nothing is drawn, the chain line included. No version string is read. The client
checks nothing itself: the line says what the answer said, and
`POST /v1/audit/verify/{entry_id}` (§3) is not called. Each page's own `integrity_checked`
decides for its own rows; the model follows the first page's rows.

*The next page.* What a failed or refused next page draws is the card's: a
block under the rows that says so, the rows held staying drawn. A failed one says
`audit_next_page_failed`, not the page's own "couldn't read this", whose second
line would not be so of the rows above it. Load More then asks the page
that failed, never the one after it. How far the pages can be
trusted is the AI assistant's: see §7, Open.

### 2.4 Where the code is behind the card

Each entry is a place where the Kotlin does something other than what §2 and
§2.3 say, with a pattern that holds while it is so. `check_csd_code_gaps.py`
fails when an entry's pattern stops holding, so closing a gap means deleting its
entry in the same commit.

```yaml csd:code_gaps
- id: circle-filter-not-built
  card: 'CSD-149 section 2.7 places the record once, under More, as one list with the circle filter: the person narrows it to one circle'
  code: 'the screen reads no circle and offers no circle to pick: AuditFilter holds severity, outcome, actor, eventType, limit and offset, and getAuditEntries sends no cohort, because no route takes one (CIRISAgent v3.0.13 routes/audit.py:862-881) and a node serves no record feed at all'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AuditScreen.kt
  open_while: 'data class AuditFilter\(\s*val severity: String\? = null,\s*val outcome: String\? = null,\s*val actor: String\? = null,\s*val eventType: String\? = null,\s*val limit: Int = 100,\s*val offset: Int = 0\s*\)'
  blocked_on: 'CIRISAgent#1205 (GET /v1/audit/entries takes no cohort filter); CIRISServer#658, closed into the open #913 (no record feed on a node, section 3)'
```

**Strings these need that the English bundle does not hold.** A sentence for a
401 on a session the node still holds live (as CSD-016 §2.2 lists it). Strings
that exist and fit: `notice.stop.text`, `auth.not_signed_in`,
`auth.session_expired`, `mobile.state_too_many_requests`,
`mobile.state_read_failed` and `mobile.state_read_failed_body`,
`mobile.state_loading` for `loading` and Refresh's reason,
`mobile.audit_not_on_this_node`, `audit_nothing_yet`, `audit_no_entries`,
`audit_showing`, `audit_total`, `audit_next_page_failed`.

## 3. Contracts (who)

Classified at CIRISServer v0.7.5 (the node) and CIRISAgent v3.0.13 (the AI
assistant), **read from source**. Every `/v1/audit` route is the AI
assistant's: `/v1/audit` is one of the node's `BRAIN_PREFIXES`
(`src/brain_fold.rs:22-37`), the node mounts none of it itself (no `audit` row
in `python/ciris_server/routes.tsv`), and a node with an AI assistant folded in
passes every route it does not serve to it (`src/compose.rs:1612-1626`). A node
with none answers a bare 404, and the client does not ask there (§2.1).

| value | endpoint | owner | state |
|---|---|---|---|
| audit entries | `GET /v1/audit/entries` | CIRISAgent `routes/audit.py:862-962` (observer) | **the AI assistant's, passed on by the node**; the client reaches it through the generated SDK (`queryAuditEntriesV1AuditEntriesGet`); the screen's two reads (§2.3) |
| one entry | `GET /v1/audit/entries/{entry_id}` | `routes/audit.py:1007-1055` (observer; `?verify=true` adds the members `verification`, `chain_position`, `previous_entry_id` and `next_entry_id`, `:74-81`) | the AI assistant's, unused by this screen |
| **the verify route** | `POST /v1/audit/verify/{entry_id}` | `routes/audit.py:1094-1115` (admin) | **the AI assistant's and never called.** The page draws what the list's own answer says of each entry (§2.3) |
| export | `POST /v1/audit/export` | `routes/audit.py:1118-1190` (admin) | the AI assistant's, unused |
| full-text search over the trail | `POST /v1/audit/search` | `routes/audit.py:1058-1091` (observer) | **the AI assistant's and never called** — a generated stub exists (`searchAuditTrailsV1AuditSearchPost`, `generated-api/.../AuditApi.kt:197`) and nothing in `shared/` uses it; the card narrows by severity / outcome through `entries`' own query parameters (`AuditViewModel.kt`) and has no text search at all. It takes `search_text`, `entity_id`, `severity`, `outcome`, and no cohort — the same gap CIRISAgent#1205 names for `entries` |
| **any audit feed on a node** | **missing — there is no route.** No `/v1/audit*` route is the node's own at v0.7.5 | CIRISServer | this is why §2.1 happens |
| a cohort filter | **missing** on both | CIRISAgent + CIRISServer | blocks §2.2 (gap `circle-filter-not-built`) |

**The node gap is the substantive ask.** A node holds an attestation corpus with
`asserted_at`, `attesting_key_id`, dimension and `cohort_scope` on every row —
everything Record needs and more than the agent's feed carries, including the
circle scope §2.2 wants. **Ask: CIRISServer — serve the corpus as a record feed
(`GET /v1/attestations?cohort=…&since=…`), so the Record tab has something to
read on a node build and each circle can read its own.** Filed as
CIRISServer#658, closed on 2026-12-02 into #913 (open), which lists it.
Without it, Record is
agent-only in fact while placed as though it were not.

## 4. Flow (how)

Real tags only. The screen's tags are refresh, load more, the filter toggle, the
filter chips (four severities, three outcomes, three page sizes from one
template) and Clear, the page's scroll list,
the per-entry row and its parts (when, action, actor, outcome; open, the
context and the hash chain), the open row's Integrity line and its warning lines
(`txt_audit_integrity_{id}`, `txt_audit_integrity_warning_{id}_{n}`), the two
counts of the stats bar, the two blocks' own tags (`state_audit_list`,
`state_audit_next_page`), what the first draws (`spinner_audit`, `audit_empty`,
`audit_error`, `state_audit_list__refused`, `audit_not_on_this_node`), and the
second under its derived names. §2.3 lists what each becomes.

Land on `Audit` from More › the record (`destination_more`, then
`nav_more_record`, which opens it directly).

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

With an AI assistant that has history:

```yaml
expect:
  count: {of: "row_audit_entry.*", min: 1}
```

On a device with no AI assistant:

```yaml
expect:
  visible: [audit_not_on_this_node]
```

Without that tag a run would see zero `row_audit_entry.*` elements, and
`count: {eq: 0}` is legal only against an explicit `state: empty` (CSD/3 §3).
That is the empty-set trap, on the surface whose whole job is the record.

## 5. QA plan

**Platforms.** All five. The hop is derived and identical on each. The
**corners** are what matter here rather than the platforms: `LOCAL_NODE` and
`REMOTE_NODE` are where §2.1 bites, and `testing/cases.py` has no audit case in
either. The cases §2.3 declares (`entries` and `next`, each outcome and answer)
are claimed by `AuditVisitTest`.

**Acceptance — functional**
1. "Nothing happened" / "could not read" / "this build keeps no feed" are three
   renderings.
2. The hash chain is shown with its verification, or not shown.
3. Record shows the circle it is narrowed to, or says it is one unscoped list.
4. Filter chips change the list and `btn_filter_clear` restores it.

**Not tested here.**
* **The chain itself.** Continuity is a persist property reported by the
  substrate (`audit_chain:hash_continuity`, CC 3.4.3 substrate-self-report). A
  client assertion over a truncated hex prefix would be theatre.
* **Acceptance 3** — a filter no route takes (§2.4). Acceptance 2 is held by
  `AuditDrawnTest` and the Integrity line's four readings by
  `AuditIntegrityTest`, not by a flow. Acceptance 1 can run on the three tags it
  needs.
* **Load-more pagination** beyond the model (§2.3, the `next` read). How far
  the AI assistant's pages can be trusted is §7, Open.

## 7. Status

Card vs API checked against CIRISAgent v3.0.13 and CIRISServer v0.7.5, read
from source. Tests: `HonestStatesTest.kt` (`audit_on_a_node_is_not_an_empty_success`,
desktopTest) holds §2.1; `AuditIntegrityTest.kt` (desktopTest) holds the
Integrity line's readings and words (§2.3); `AuditVisitTest.kt` (commonTest)
holds what is asked and which answer stands; `AuditDrawnTest.kt` (desktopTest)
holds what is drawn of it.

**Holds:** query names match; a bare node's Record is honest rather than
an error (§2.1); back is the shell's, to More's rows.

**Open**
- The one list, with no circle to narrow it to: `blocked_by: CIRISAgent#1205`,
  and no record feed on a node (§3; CIRISServer#658, closed on 2026-12-02 into
  #913, which is open and lists it).
- The filters now apply to every source alike (`_entry_matches`,
  `routes/audit.py:818-856`, v3.0.13), which closes the earlier finding here.
  Paging does not: the chain and the file are read from their start, at most
  three pages' worth (`:920-936`), the graph from `offset`
  (`logic/services/graph/audit_service/service.py:672-674`), and the page is
  cut from the merge at `offset` again (`routes/audit.py:952-953`). So `total`, which drives
  Load More, counts what was read rather than what is held, and later pages can
  repeat or skip rows (read from source, not observed); a repeated one is drawn
  once. CIRISAgent#1223 item 2
  (open) asked for the filters and named `total` as wrong; the filter half is
  answered at v3.0.13, the paging half is not filed. CIRISAgent decides.
- **Per-entry integrity is drawn** in an open row's security block, as the
  Integrity line (`txt_audit_integrity_{id}`), from the entry's
  `integrity_valid` and the answer's `integrity_checked` (`auditIntegrity`,
  `AuditScreen.kt`; `AuditIntegrityTest`):
  - `false`: "Not intact", with each of `integrity_warnings` as a detail line
    in the AI assistant's English (`txt_audit_integrity_warning_{id}_{n}`);
  - `null`, or no member: "Not verified", never intact and never a fault;
  - `true` with `integrity_checked: true` beside the entries: "Intact";
  - `true` without it: nothing is drawn, and neither is the chain line. No
    version string is read.
  The model follows it (§2.3, `entries.integrity`).
- `POST /v1/audit/verify/{entry_id}` and `GET /v1/audit/entries/{id}?verify=true`
  are uncalled: the page draws what the list's own answer says. The latter's
  `signature_valid`, `hash_chain_valid` and `verified_at` are nullable in the
  model (hand-edited in `generated-api`, as are the integrity members).

**Stage:** `building`.
