# CSD-054 — Consent (the subject's half, offered on a host that does not serve it)

**CSD**: CSD-054 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, Rules tab
**Flow**: `testing/flows/drafts/csd-054-partnership-queue.yaml` (§7); the not-on-this-node
state and the stream-change confirm are written in §4 and not yet staged as a flow

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can see what they have agreed may happen to records that name them,
change it, and read the history of every change — and the screen says which of
those it could not ask about.** Serves **Autonomy**. This is the half CC 2.3
exists for: *"Consent is incomplete if only the producer of data has authority
over it … `subject_key_ids` adds the missing half — subject authority."* CC
2.3.5 gives the shape: *"A consent record is a signed declaration by a subject
about the substrate's continued processing of content where that subject
appears."*

**A 404 is never "no consent".** Every route the screen calls is served by the
**AI assistant** and by nothing else
(CIRISAgent v3.0.13 `routes/consent.py:162, 237, 309, 353, 379, 419`,
`routes/partnership.py:380, 434, 471, 498`); CIRISServer v0.7.5 serves no
`/v1/consent/*` and no `/v1/partnership/*` route (`python/ciris_server/routes.tsv`
lists none) — the node's own consent endpoint is a different, single one,
`POST /v1/auth/consent` (`routes.tsv:27`). Since 0.7.4 a node with an AI assistant
folded on passes every route it does not serve to it (`src/compose.rs:1612-1626`),
so on that node the screen reaches the AI assistant through the node's port; a
node with none mounts no fallback and answers a bare 404. The card is drawn on every build, agent-only nowhere
(`ShellEntry.ME_PRIVACY`; the deleted grid placed it in all five circles,
`Placement(NavSurface.Consent, Tab.RULES, ALL)`, until CIRISClient#547). So on a device with no AI assistant every call 404s (or, for the partnership reads, is not sent at all: `CIRISApiClient.agentRead` answers "not on this host" for a probed NODE mode), and **a node that cannot answer
must never render like a person who has never granted anything** (CSD/3
§2.2). The agent answers "no record" with `200 + has_consent=false`, so a 404
means *this host has no consent route*, and
`ConsentViewModel.loadConsentData` fails the load with a typed
`ReadFailure` that the screen draws ALONE (`ReadFailureBlock`, tag
`consent_not_on_this_node` for the absent route, `consent_error` for a failed
read) — nothing below it may render, because "no consent record" is a claim
about the person and nobody asked. The true empty (`consent_none`) is reached
only when the agent answers and `hasConsent` is false.

**A record never outlives its session.** The model is app-scoped and outlives
the session, and the screen's spinner shows only while the model holds NO
record — so without a reset the next signer-in would read the previous owner's
stream, expiry, audit trail and partnership queue for the whole reload.
`ConsentViewModel.resetSession()` is called from CIRISApp's one token effect,
keyed and conditioned on `consentSessionAuthenticated(token, isHAAddonMode)`
exactly as Manage Consent's reset is (CSD-053 §2.1):
every way out of a session resets it, and a Home Assistant add-on session — the
token null by design — does not. `ConsentSessionTest` pins both.

## 2. Surface (what)

```yaml csd:surface
surface: consent
screen: Consent
```

`nav_map` derives `destination_me -> nav_me_privacy -> nav_epistemic_consent`
(CSD-149 §2.7: Me › privacy and consent).

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "consent:{kind}"
    bind: {kind: state}
    use: display-only
    type: "enum[granted,revoked,expired]"
    example: "granted"
    renders: "Your consent — granted, with when it was granted and when it expires"
    tag: card_consent_status
  - ceg: "consent:{kind}"
    bind: {kind: stream}
    use: display-only
    type: "enum[temporary,partnered,anonymous]"
    example: "temporary"
    renders: "one selectable row per stream, with its duration, what it forgets, and what it enables"
    tag: "proposed:row_consent_stream"
  - ceg: "consent:{kind}"
    bind: {kind: partnership_grant}
    use: display-only
    type: "enum[pending,accepted,none]"
    example: "pending"
    renders: "Partnership requested — waiting on the other side"
    tag: "proposed:text_consent_partnership"
  - ceg: x_private:consent_audit
    use: display-only
    type: "list[string]"
    example: ["2026-09-01 granted temporary"]
    renders: "What changed and when — the last ten entries"
    tag: "proposed:list_consent_audit"
  - ceg: x_private:consent_impact
    use: display-only
    type: "list[int]"
    example: [412, 7, 3]
    renders: "What your consent made possible — interactions, patterns contributed, users helped, and a score; shown only for partnered and anonymous (`GET /v1/consent/impact`, live on the agent)"
    tag: "proposed:card_consent_impact"
  - ceg: "consent:{kind}"
    bind: {kind: stream}
    use: display-only
    type: "list[string]"
    example: ["You — your consent record with this agent (currently PARTNERED).", "Your partnership ends…", "Nobody…"]
    renders: "the three-fact confirm the Kotlin draws before a stream change (a draft in section 2.1; gap stream-change-confirmed) — who (you, and the stream you are on), what changes (to TEMPORARY: 14-day auto-forget; to ANONYMOUS: identity removed; leaving PARTNERED: the Kotlin's text claims a decay that a stream change does not start, gap leave-partnered-claims-decay), who signs (nobody: the AI assistant files an unsigned record under your sign-in id, CIRISServer#423). sheet_stream, stream_fact_1..3, btn_stream_confirm, btn_stream_cancel"
    tag: sheet_stream
  # §7 — the partnership queue: requests waiting on this agent's answer.
  - ceg: "consent:{kind}"
    bind: {kind: partnership_grant}
    use: display-only
    type: string
    example: "discord:4471"
    renders: "one row per request waiting on the agent: who asked (`user_id`), what it would cover in the meta line, their reason underneath"
    tag: partnership_request_0
  - ceg: "consent:{kind}"
    bind: {kind: partnership_accept}
    use: display-only
    type: string
    example: "your agent"
    renders: "Waiting on: your AI assistant — on every row, because CC gives the accepting half to the agent"
    tag: partnership_request_decider_0
  - ceg: x_private:partnership_age
    use: display-only
    type: "enum[normal,warning,critical]"
    example: "warning"
    renders: "Waiting 9 days — a chip, mute under 7 days, brand 7-14, danger over 14 (`aging_status`)"
    tag: partnership_request_age_0
  - ceg: x_private:partnership_history
    use: display-only
    type: "list[string]"
    example: ["Deferred by agent · 2026-09-20T09:00:00Z"]
    renders: "tapping a row opens that person's earlier answers: outcome, who decided, when, the reason given"
    tag: partnership_history_0
  - ceg: x_private:partnership_metrics
    use: display-only
    type: int
    example: 2
    renders: "2 waiting · 12 accepted · 4 declined · 2 deferred"
    tag: partnership_metrics
  - ceg: x_private:partnership_options
    use: display-only
    type: "list[string]"
    example: ["interaction", "preference", "improvement"]
    renders: "What partnering means, in the agent's words: what it always covers, what it may add, how it is ended"
    tag: partnership_options
  - ceg: x_private:partnership_signed_by
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "Signed by: nobody — the agent keeps partnerships as unsigned records filed under a sign-in id (CIRISServer#423)"
    tag: partnership_unsigned
    blocked_by: CIRISServer#423
```

**`consent:{kind}` is reserved (CC 3.1.5) and every row is `display-only`,
including the streams row that the user changes.** `btn_stream_confirm` does not
mint a grant; it calls `POST /v1/consent/grant` and the agent authors the row.
The checker enforces this — `use: emit` on a reserved family is a load error —
and that is the constitutional fact, not a client convention: CC forecloses
third-party authorship of a consent grant so one cannot be produced on your
behalf.

**Three of the four `shows:` rows bind real CC 3.3.1 leaves; two do not exist as
families.** `consent:state:{granted|revoked|expired}`, `consent:stream:{kind}`
and `consent:partnership_grant` are in the catalogue. The audit trail and the
impact report are derived views, not wire dimensions, so they are `x_private:`.

**The tags that exist.** Controls: `btn_consent_back`, `btn_consent_refresh`,
`btn_stream_{id}` (one per stream card), `btn_stream_confirm`,
`btn_stream_cancel`. Values and states: `card_consent_status`, `consent_none`,
`consent_loading`, `consent_not_on_this_node` / `consent_error`, the confirm's
`sheet_stream` + `stream_fact_1..3`, and the §7 partnership tags. Still
`proposed:`: the stream rows' values, the partnership-pending line, the audit
list and the impact card — real pixels, untagged. The stage is `building`
on the states and the contracts (every §3 row is live or names its blocker),
not on those four; `testable` waits on them and on a release carrying the tags.

```yaml csd:states
populated: {tag: card_consent_status, renders: "the current stream, its dates, and the stream rows"}
empty:     {tag: consent_none, renders: "Consent Record Not Yet Created — a true empty, reached ONLY when the agent answers and hasConsent is false (mobile.consent_not_created)"}
loading:   {tag: consent_loading, renders: "the frame with a progress affordance and NO sentence; shown only while the model holds no record and no failure"}
error:     {tag: consent_not_on_this_node, renders: "This device doesn't hold consent records. Consent is kept by an AI assistant, and this device runs without one. (mobile.consent_not_on_this_node) — drawn ALONE, nothing below it; a failed read that is not an absent route is consent_error (ReadFailureBlock, tagPrefix consent). Neither is ever the empty sentence"}
```

**The `error` row is the point of this file.** It
follows `contacts_unsupported` (CSD-005 §2) in shape — name the host, say which
component owns the thing — without naming a version, because the route is not
"too old" on a node: no node version serves it. `ReadFailure.of` classifies a
served 404 as `NotOnThisNode` and everything else as `Failed`, so the two tags
cannot collapse into one rendering.

### 2.1 The screen as a function of its inputs (CSD/5)

The three blocks below are the screen as built, in `ConsentScreen.kt` and its
§7 section `ConsentPartnershipSection.kt`, written the way `FSD/CSD5.md` asks so
`packaging/check_csd5.py` can walk every state they allow. What each route can
answer is the AI assistant's, at CIRISAgent v3.0.13, and the host's, at
CIRISServer v0.7.5; the comments in `csd:inputs` cite both. **Every node-side
claim here is read from source; none was observed on a node.** Where the card
and the Kotlin differ, the blocks say what the card means and `csd:code_gaps`
(§2.2) says what the code does instead.

**The screen does not read `mode`, nor the circle.** It is placed once, under
Me › privacy and consent (CSD-149 §2.7), beside Manage Consent (CSD-053, whose
instances are its own), and the code asks the same routes whatever the probed
mode is. A device with no AI assistant is in the model as the `not_here`
answer, not as a context, as on CSD-016. The back arrow is never drawn inside
the shell, so it is a draft (below).

```yaml csd:inputs
local:
  # What the AI assistant said to the last stream change or partnership request. ConsentViewModel sets _error on a
  # refused or unanswered changeStream or requestPartnership (ConsentViewModel.kt:352-354, :388-390) and clears it
  # when a load or a write starts (:205, :337, :370). The card draws it (gap write-outcomes-not-drawn).
  # `declined` is the AI assistant's no, whatever it was: a 400 or 401 is a sentence with no id (consent.py:279-283,
  # dependencies/auth.py:169-185), the owner's stop carries detail.kind and the limiter `error`. A write has one
  # refusal branch (CSD5 section 6 item 2) and the Kotlin reads none of the bodies, so the line is keyed on no id
  # and is not named `refused`.
  write_result: {type: enum, values: [none, declined, failed]}
  # A partnership request this screen filed and the AI assistant took as a request: requestPartnership sets
  # partnershipPending = true without reading the record again (ConsentViewModel.kt:382) and starts the 5 s poll.
  # The next record answer replaces it (loadConsentData publishes the whole record, :210), so the model lets go
  # of it at every ask of the record.
  requested: {type: bool}
  # One person's earlier answers are open under their row (ConsentViewModel._partnershipHistory holds the user id;
  # togglePartnershipHistory, :497-509). The model checks one row (CSD5 section 6, item 3).
  history_open: {type: bool}
reads:
  # GET /v1/consent/status (CIRISAgent v3.0.13, routes/consent.py:162-190; AuthDep, any signed-in role). In the same
  # load the view model reads GET /v1/consent/streams (:379-400, no session needed), GET
  # /v1/consent/partnership/status (:419-452), GET /v1/consent/impact (:309-350, asked only for partnered and
  # anonymous) and GET /v1/consent/audit?limit=10 (:353-376), and publishes them as one record
  # (ConsentViewModel.readRecordFromApi, ConsentViewModel.kt:238-319). CIRISServer v0.7.5 serves none of them
  # (python/ciris_server/routes.tsv); a node with an AI assistant passes each to it (src/compose.rs:1612-1626).
  #   answered: 200 {has_consent, user_id, stream, granted_at, expires_at} (consent.py:173-183). When the AI
  #     assistant holds no record it answers has_consent false with a message (:184-190, ConsentNotFoundError):
  #     "no record" is an answer, never a 404. getConsentStatus returns null for it (CIRISApiClient.kt:12184-12187).
  #   refused: 423 {detail: {kind: stopped_by_owner, message, since}}, the owner's stop, to a caller with a valid
  #     session (middleware/held_allowlist.py:52-81; /v1/consent is not on the allowlist, :42-49). `kind` is the id.
  #   declined: 401 {detail: "Missing authorization header" | "Invalid authorization format" | "Invalid session
  #     token"} (dependencies/auth.py:169-185, :338). A sentence and no id, so it is not named `refused`.
  #   limited: 429 {detail, error: rate_limit_exceeded, retry_after} (middleware/rate_limiter.py:300-316).
  #   not_here: a bare 404. A node with no AI assistant mounts no fallback (src/compose.rs:1619-1626), and a node
  #     whose AI assistant does not serve the path answers 404 "no such route on this node or its brain"
  #     (src/proxy.rs:126-129). Neither carries an id; ReadFailure.of reads the 404 out of the thrown message.
  # Any other status is `failed`: the node's 502 when its AI assistant does not answer (src/proxy.rs:165-167,
  # :281-284), the AI assistant's 5xx, a timeout, a body that does not decode, and a failed /streams read, which
  # fails the whole load (ConsentViewModel.kt:249, :225-229).
  # Why the four routes are one read here, and what that costs. The view model asks them in one load and publishes
  # one record (readRecordFromApi), and a /streams failure fails all of it, so /status + /streams is one question. The
  # other three are separate questions whose refusals and failures the view model catches into absence
  # (ConsentViewModel.kt:252-275): `pending`, `impact` and `audit` are each true only when their own route answered
  # with one, and false covers both "answered none" and "that route refused or failed". The screen draws those two
  # alike, which L3 forbids (gap side-reads-fail-as-absent). They are not modelled as three more reads because each
  # read's status and outcome multiply this card's 123,201 states by roughly five, past the bound; the gap holds the
  # difference.
  # GET /v1/consent/partnership/status is not a pure read: on `accepted` it writes the PARTNERED record
  # (services/governance/consent/service.py:682-745), and on `rejected` or `deferred` it removes the pending entry
  # and says so once (partnership.py:164-187), so the next ask answers "none" (gap partnership-answer-consumed).
  record:
    via: {verb: GET, path: /v1/consent/status}
    of: []
    carries:
      answer: {type: enum, values: [answered, refused, declined, limited, not_here], keyed_on: kind, served_by: agent}
      # The current stream; none when the AI assistant holds no record (has_consent false). The AI assistant's
      # streams are fixed at three (STREAM_METADATA, consent.py:49-75).
      stream: {type: enum, values: [none, temporary, partnered, anonymous]}
      # GET /v1/consent/partnership/status said pending (consent.py:427-452).
      pending: {type: bool, facet: data}
      # GET /v1/consent/impact answered (ConsentViewModel.kt:260-267).
      impact: {type: bool, facet: data}
      # GET /v1/consent/audit answered with at least one entry.
      audit: {type: bool, facet: data}
    where:
      # Only a 200 carries a stream or the three reads that ride with it.
      - "record.answer = answered or (record.stream = none and not record.pending and not record.impact and not record.audit)"
      # Impact is asked only for partnered and anonymous (ConsentViewModel.kt:260).
      - "record.stream in [partnered, anonymous] or not record.impact"
  # GET /v1/partnership/options (routes/partnership.py:380-431): any signed-in user (get_current_user, :383), no
  # admin check. Asked with the queue (ConsentViewModel.loadPartnershipQueue -> readQueueFromApi, :321-326). On a
  # device whose probed mode is NODE the client sends nothing and answers itself "not on this host"
  # (CIRISApiClient.agentRead, nodeSkip), which is drawn as not_here.
  #   answered: 200 StandardResponse {data: {required_categories, optional_categories, approval_process, benefits,
  #     responsibilities, revocation}} (:399-431); revocation is always sent (:425).
  #   refused, limited, not_here: as for the record (the same middleware and host).
  #   declined: 401 "Invalid or expired token" from this family's own authenticator (get_current_user,
  #     adapters/api/auth.py:116-175), not dependencies/auth.py; a sentence and no id, as for the record.
  # agentReadOf (models/AgentRead.kt) maps a 404 to not_here, a 403 to admin-only (not reachable here) and every
  # other non-2xx to a failed read.
  options:
    via: {verb: GET, path: /v1/partnership/options}
    of: []
    carries:
      answer: {type: enum, values: [answered, refused, declined, limited, not_here], keyed_on: kind, served_by: agent}
  # GET /v1/partnership/pending (routes/partnership.py:434-468), then GET /v1/partnership/metrics (:471-495) only
  # when it answered (ConsentViewModel.kt:323-324); a failed metrics read leaves the list standing with no totals
  # (models/PartnershipQueue.kt, partnershipQueueOf).
  #   answered: 200 {data: {requests: [PartnershipRequest], total, by_status}} (:452-468).
  #   admin_only: 403 "Only administrators can view pending partnerships" (require_admin, :83-99, called at :447)
  #     to every role but ADMIN and SYSTEM_ADMIN. A sentence and no id: a fact about who is looking, not a refusal
  #     keyed on a reason.
  #   refused, declined, limited, not_here: as for the options.
  queue:
    via: {verb: GET, path: /v1/partnership/pending}
    of: []
    carries:
      answer: {type: enum, values: [answered, admin_only, refused, declined, limited, not_here], keyed_on: kind, served_by: agent}
      # At least one request is waiting.
      rows: {type: bool, facet: data}
      # GET /v1/partnership/metrics answered.
      metrics: {type: bool, facet: data}
    where:
      - "queue.answer = answered or (not queue.rows and not queue.metrics)"
  # GET /v1/partnership/history/{user_id} (routes/partnership.py:498-521), admin only (:512), asked when a row is
  # opened (ConsentViewModel.togglePartnershipHistory -> historyReader -> CIRISApiClient.partnershipHistory).
  #   answered: 200 {data: PartnershipHistory {user_id, total_requests, outcomes[]}} (:517-521).
  #   admin_only, refused, declined, limited, not_here: as for the queue.
  history:
    via: {verb: GET, path: "/v1/partnership/history/{user_id}"}
    of: []
    carries:
      answer: {type: enum, values: [answered, admin_only, refused, declined, limited, not_here], keyed_on: kind, served_by: agent}
      # The person has at least one earlier answer.
      outcomes: {type: bool, facet: data}
    where:
      - "history.answer = answered or not history.outcomes"
writes:
  # POST /v1/consent/grant (routes/consent.py:237-283) with stream temporary or anonymous and no categories
  # (ConsentViewModel.changeStream -> CIRISApiClient.grantConsent). The route sets user_id from the session
  # (:252) and the AI assistant overwrites the person's stream in its own graph as the node `consent/{user_id}`,
  # GraphScope.LOCAL, `updated_by: consent_manager`, with an audit entry beside it (services/governance/consent/
  # service.py:303-306, :366-400). Nothing is signed and nothing reaches the CEG: it is filed under the sign-in id,
  # not the person's key (CIRISServer#423). So `row: null` is what the route does, not a family left out. Were the
  # person's own key to sign it, it would be CC's consent:stream:{kind} attest at self (namespace_registry.json),
  # whose cell (transitions.json: if_widens, by_scope) confirms nothing placed at self, so the answer below is the
  # same either way.
  # One step (L6, rowless): it has a way back, another change, so it carries no confirm (rowless_undoable_confirmed
  # refuses one). A change does NOT start the decay: the decay protocol is POST /v1/consent/revoke's
  # (consent.py:286-306 -> service.py:514-542), which this screen never calls; a change to temporary sets a 14-day
  # expiry (service.py:352-353). Leaving PARTNERED is the open case: its way back is a new request the AI assistant
  # must accept, not one the person holds alone. Whether that is "no way back" (way_back: none, confirmed) is open
  # for the CIRISConstitution owner (section 5; the draft fence below). The Kotlin puts a three-fact sheet in front
  # of every change today (gap stream-change-confirmed).
  # Refusals: 400 for a request the service rejects (consent.py:279-283; not reachable for these two streams,
  # service.py:315-316), 401, 423 and 429 as for the record.
  switch:
    via: {verb: POST, path: /v1/consent/grant}
    sends: []
    row: null
    confirm: false
    observed_by: record
  # POST /v1/consent/grant with stream partnered (ConsentViewModel.requestPartnership ->
  # CIRISApiClient.requestPartnership). The AI assistant files a request (service.py:296-297 ->
  # partnership.py:108-148): an entry in an in-memory dict (partnership.py:51, :100-106) and a task the AI assistant
  # answers (section 7). Nothing is written to its graph and nothing is signed, so `row: null`; CC's subject half,
  # consent:partnership_grant, is put down by nobody (section 7, delta 4). One step: a request changes no stream, and
  # a partnership it leads to is left by a stream change.
  # The client sends no categories and the AI assistant refuses PARTNERED with none: 400 "PARTNERED requires at
  # least one category" (service.py:290, :315-316; consent.py:279-283). Every request this screen sends is refused
  # at v3.0.13 (gap partnership-request-without-categories).
  request:
    via: {verb: POST, path: /v1/consent/grant}
    sends: []
    row: null
    confirm: false
    observed_by: record
defs:
  answered:     "record = ok and record.answer = answered"
  has_record:   "answered and record.stream != none"
  options_read: "options = ok and options.answer = answered"
  queue_read:   "queue = ok and queue.answer = answered"
  has_requests: "answered and queue_read and queue.rows"
  history_read: "history = ok and history.answer = answered"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ConsentScreen.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ConsentPartnershipSection.kt
instances:
  # The record's one block (ConsentScreen.kt:114-165). A failed read and an absent route are drawn ALONE by
  # ReadFailureBlock (tagPrefix consent); the AI assistant's refusals are drawn as a failed read today
  # (gap refusals-drawn-as-failed).
  - id: record
    primitive: StateBlock
    of: record
    states:
      idle:             "record = idle"
      loading:          "record = pending"
      error:            "record = failed"
      refused:          "record = ok and record.answer in [refused, declined, limited]"
      not_on_this_node: "record = ok and record.answer = not_here"
      empty:            "answered and record.stream = none"
      populated:        has_record
    was:
      loading: consent_loading
      error: consent_error
      not_on_this_node: consent_not_on_this_node
      empty: consent_none
      populated: card_consent_status
  # The current stream, when it was granted and when it expires (CurrentConsentBanner, :149-156, :300-358).
  - {id: status, primitive: CardShell, of: record, present: has_record, was: card_consent_status}
  # "Partnership Request Pending" (PartnershipPendingBanner, :168-172, and the line in the banner, :348-354).
  - {id: pending, primitive: FieldRow, of: record, present: "answered and (requested or record.pending)"}
  # One card per stream the AI assistant offers (StreamCard, :188-200), drawn for a record and for the true empty.
  - {id: stream, primitive: ItemRow, of: record, per: stream, present: answered}
  # What the person's consent made possible, for partnered and anonymous (ImpactDashboardCard, :203-207).
  - {id: impact, primitive: CardShell, of: record, present: "answered and record.stream in [partnered, anonymous] and record.impact"}
  - {id: interactions, primitive: Metric, of: record, present: "answered and record.impact", shown: "answered and record.impact", sent: record.impact}
  - {id: patterns, primitive: Metric, of: record, present: "answered and record.impact", shown: "answered and record.impact", sent: record.impact}
  - {id: helped, primitive: Metric, of: record, present: "answered and record.impact", shown: "answered and record.impact", sent: record.impact}
  - {id: score, primitive: Metric, of: record, present: "answered and record.impact", shown: "answered and record.impact", sent: record.impact}
  # What changed and when, the last ten entries (AuditTrailCard, :210-222).
  - {id: audit, primitive: ItemRow, of: record, per: audit_entry, present: "answered and record.audit"}
  # What the AI assistant said to the last change or request: refused, or no answer.
  - {id: write_refused, primitive: FieldRow, present: "write_result = declined"}
  - {id: write_failed, primitive: FieldRow, present: "write_result = failed"}
  # Section 7, under the stream list, drawn only with an answered record (ConsentScreen.kt:226-235: the failure
  # block returns before it).
  - {id: section, primitive: CardShell, present: answered, was: partnership_section}
  - {id: options_card, primitive: CardShell, present: answered, was: partnership_options}
  # What partnering means, in the AI assistant's words (ConsentPartnershipSection.kt:78-106).
  - id: options
    primitive: StateBlock
    of: options
    present: answered
    states:
      loading:          "options = pending"
      error:            "options = failed"
      refused:          "options = ok and options.answer in [refused, declined, limited]"
      not_on_this_node: "options = ok and options.answer = not_here"
      populated:        options_read
    was:
      loading: partnership_options_loading
      error: partnership_options_error
      not_on_this_node: partnership_options_not_on_this_node
      populated: partnership_options_revocation
  - {id: covers, primitive: FieldRow, of: options, present: "answered and options_read"}
  - {id: may_add, primitive: FieldRow, of: options, present: "answered and options_read"}
  - {id: revocation, primitive: FieldRow, of: options, present: "answered and options_read", was: partnership_options_revocation}
  # Whose answer it is, and that nothing here is signed (:107-118).
  - {id: who_decides, primitive: FieldRow, present: answered, was: partnership_who_decides}
  - {id: unsigned, primitive: FieldRow, present: answered, was: partnership_unsigned}
  # The requests waiting on the AI assistant (:126-167). A 403 is its own sentence, never the empty queue.
  - id: queue
    primitive: StateBlock
    of: queue
    present: answered
    states:
      loading:          "queue = pending"
      error:            "queue = failed"
      refused:          "queue = ok and queue.answer in [admin_only, refused, declined, limited]"
      not_on_this_node: "queue = ok and queue.answer = not_here"
      empty:            "queue_read and not queue.rows"
      populated:        "queue_read and queue.rows"
    was:
      loading: partnership_loading
      error: partnership_error
      not_on_this_node: partnership_not_on_this_node
      refused: partnership_admin_only
      empty: partnership_pending_empty
      populated: partnership_pending_list
  - {id: metrics, primitive: Metric, of: queue, present: "has_requests and queue.metrics", shown: "has_requests and queue.metrics", sent: queue.metrics, was: partnership_metrics}
  # One row per request: who asked, what it would cover, their reason, how long it has waited, and whose answer it is.
  - {id: request, primitive: ItemRow, of: queue, per: request, present: has_requests, was: "partnership_request_$i"}
  - {id: age, primitive: Chip, of: queue, per: request, present: has_requests, was: "partnership_request_age_$i"}
  - {id: decider, primitive: FieldRow, of: queue, per: request, present: has_requests, was: "partnership_request_decider_$i"}
  # An opened row's earlier answers (PartnershipHistoryBlock, :206-243).
  - id: history
    primitive: StateBlock
    of: history
    per: request
    present: "has_requests and history_open"
    states:
      loading:          "history = pending"
      error:            "history = failed"
      refused:          "history = ok and history.answer in [admin_only, refused, declined, limited]"
      not_on_this_node: "history = ok and history.answer = not_here"
      empty:            "history_read and not history.outcomes"
      populated:        "history_read and history.outcomes"
    was:
      populated: "partnership_history_$i"
```

```yaml csd:acts
acts:
  # Not a press: the screen asks when it opens (CIRISApp.kt, Screen.Consent -> startPolling -> loadConsentData and
  # loadPartnershipQueue).
  - {id: entry, present: "record = idle", effect: [{ask: record}, {ask: options}, {ask: queue}]}
  # The top bar's refresh (ConsentScreen.kt:94-103). Disabled while the record is out, and it says why.
  - id: refresh
    enabled: "record != pending"
    reason: mobile.state_loading
    effect: [{set: {write_result: none, requested: false}}, {ask: record}, {ask: options}, {ask: queue}]
  # Not a press: while a request is pending the view model asks GET /v1/consent/partnership/status every 5 s
  # (PARTNERSHIP_POLL_INTERVAL_MS) and reads the record again once the answer has moved (ConsentViewModel.kt:400-437).
  - {id: poll, present: "answered and (requested or record.pending)", effect: [{set: {requested: false}}, {ask: record}]}
  # A stream card's button. The current stream's is disabled, and says so with its own label.
  - id: to_temporary
    present: answered
    enabled: "record.stream != temporary"
    reason: mobile.consent_current_stream
    effect:
      - set: {write_result: none}
      - issue: switch
        on_ok:      [{set: {requested: false}}, {ask: record}]
        on_refused: [{set: {write_result: declined}}]
        on_fail:    [{set: {write_result: failed}}, {ask: record}]
  - id: to_anonymous
    present: answered
    enabled: "record.stream != anonymous"
    reason: mobile.consent_current_stream
    effect:
      - set: {write_result: none}
      - issue: switch
        on_ok:      [{set: {requested: false}}, {ask: record}]
        on_refused: [{set: {write_result: declined}}]
        on_fail:    [{set: {write_result: failed}}, {ask: record}]
  # The partnered card's button files a request; the AI assistant answers it (section 7).
  - id: partner
    present: answered
    enabled: "record.stream != partnered"
    reason: mobile.consent_current_stream
    effect:
      - set: {write_result: none}
      - issue: request
        on_ok:      [{set: {requested: true}}]
        on_refused: [{set: {write_result: declined}}]
        on_fail:    [{set: {write_result: failed}}, {ask: record}]
  # A row's tap opens or closes that person's earlier answers (ItemRow onClick, ConsentPartnershipSection.kt:199).
  - {id: open_history, per: request, present: "has_requests and not history_open", effect: [{set: {history_open: true}}, {ask: history}]}
  - {id: close_history, per: request, present: "has_requests and history_open", effect: [{set: {history_open: false}}, {drop: [history]}]}
```

**Reading the blocks.** The screen asks three things when it opens: the
person's record (with the streams on offer, the partnership status, the impact
report and the history, published as one), what partnering means, and the
queue of requests waiting on the AI assistant. Until the record is answered
nothing else is drawn: a failed read and an absent route are drawn alone, and
"no record" (`consent_none`) is drawn only when the AI assistant answered that it
holds none. A stream change and a partnership request are each one step.
Neither signs a row: the AI assistant keeps the stream as an unsigned record in
its own store under the sign-in id (CIRISServer#423), and keeps a request in
memory, so each is `row: null`, and a change the person can make back takes no
confirm (L6). Signed by the person's key, the stream would be CC's
`consent:stream:{kind}` at `self`, which the pinned cell does not confirm
either. A change of stream does not start the decay; only a revoke does, and
this screen has none. What
it said back, a refusal or no answer, is drawn under the streams; after a change
the record is read again, and after a request the pending line is drawn until
the record is read again. The partnership section offers no answer to a request
(the answer is the AI assistant's, §7): its rows only open a person's earlier
answers. A non-administrator's 403 is the queue's `refused` state with its own
sentence, never the empty queue.

What the model leaves out here: the 5 s poll is modelled as an ask of the record,
which drops the answer first; the stream cards' words and the audit entries'
contents are text; which one of several requests is open is not modelled (one
row, `CSD5.md` §6 item 3). `refused`, `declined` and `limited` are one state each
block draws with one sentence; the bundle holds none of the three yet (§2.2).
The partnership status, the impact report and the audit trail are three more
routes folded into the record (the comment on `record` says why and what it
costs): each is drawn only when its own route answered with one, and a refusal
or failure of one of them is drawn as its absence today (gap
`side-reads-fail-as-absent`).

**The stream change's sheet is a draft.** The fence below is not checked by the
gate, which reads only the `id:`s it names.

```yaml csd5-draft
writes:
  # The same route as `switch`, sent from a partnered record, as its own write: if CIRISConstitution rules that a way
  # back needing the AI assistant's acceptance is no way back, it is `way_back: none` and confirmed (L6, rowless).
  leave_partnered: {via: {verb: POST, path: /v1/consent/grant}, sends: [], row: null, way_back: none, confirm: true}
instances:
  # ConsentScreen.kt:258-297: ConfirmSheet(tagPrefix = "stream"): sheet_stream, stream_fact_1..3 (who: you and the
  # stream you are on; what changes, which for leaving PARTNERED claims a decay the change does not start, gap
  # leave-partnered-claims-decay; who signs: nobody), btn_stream_confirm, btn_stream_cancel. Drawn today before
  # every change, from any stream.
  - {id: stream_sheet, primitive: ConfirmSheet, while: answered, shows: []}
acts:
  # ConsentScreen.kt:75-91: the arrow is ScreenTopBar's navigationIcon on a window that is not compact. Inside the
  # shell ScreenTopBar draws no navigationIcon (ui/shell/ScreenTopBar.kt:84-106) and this screen is drawn only inside
  # the shell (CIRISApp.kt `showSidebar`), so the arrow is never drawn. The shell's own back leaves.
  - {id: back, effect: [{leave: true}]}
```

*Why it is a draft.* The sheet: a stream change signs no row (the AI assistant
keeps it unsigned in its own store, CIRISServer#423), so L6 reads it as a rowless
write. A change the person can make back has a way back and takes no confirm
(`rowless_undoable_confirmed`); had the person's key signed it, CC's cell for
`consent:stream:{kind}` attest at `self` (`if_widens`) would not confirm it
either. The Kotlin, and this card before CSD/5, put three facts in front of every
change, and for leaving PARTNERED claim a decay that a change does not start (the
decay is the revoke's, `routes/consent.py:286-306`). What is really different
about leaving PARTNERED is the way back: being partnered again needs a new
request the AI assistant accepts (`partnership.py:108-148`), not an act the person
holds alone. The back arrow: `btn_consent_back` is in the Kotlin and drawn in no
state a person reaches. *Whose the mismatch is.* The sheet's is open: whether a
way back that needs another party's yes counts as a way back under L6's rowless
law is CIRISConstitution's to read (the law is carried from its registry draft 7).
The decay text is the client's. The arrow's is the client's. *What moves it.* A
ruling that it is no way back moves `leave_partnered` into the gated blocks as its
own write (`way_back: none`, `confirm: true`, issued from the sheet's confirm and
only from a partnered record), and the sheet stays for that change alone; a ruling
that it is a way back drops the sheet. Either way the sheet leaves the changes
between TEMPORARY and ANONYMOUS. Deleting the arrow deletes its entry.

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than §2 and §2.1
say, with a pattern that holds while it is so. `check_csd_code_gaps.py` fails
when an entry's pattern stops holding, so closing a gap means deleting its entry
in the same commit.

```yaml csd:code_gaps
- id: stream-change-confirmed
  card: 'a change of the person''s own stream is one step: it signs no row (the AI assistant keeps it unsigned, CIRISServer#423) and has a way back, another change, so L6 refuses a confirm in front of it (rowless_undoable_confirmed). Leaving PARTNERED, whose way back needs the AI assistant''s acceptance, is open (section 2.1, the draft fence)'
  code: 'btn_stream_temporary and btn_stream_anonymous open a three-fact ConfirmSheet (tagPrefix "stream") before every change, from any stream, and changeStream is sent only from its confirm'
  issue: 'CIRISClient#728'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ConsentScreen.kt
  open_while: 'tagPrefix = "stream"'
  decides: 'CIRISConstitution owner: whether a way back that needs another party''s acceptance (being partnered again) is a way back under L6''s rowless law'
- id: leave-partnered-claims-decay
  card: 'what a stream change does is said as the AI assistant does it: off PARTNERED the partnership ends and the stream becomes the one picked, and being partnered again needs a new request it accepts. A change starts no decay: the decay protocol is POST /v1/consent/revoke''s (routes/consent.py:286-306, service.py:514-542), which this screen does not call'
  code: 'stream_fact_2 for leaving PARTNERED (mobile.consent_stream_leave_partnered) says the AI assistant severs your identity at once and lets what it learned fade over 90 days, and the comment above the sheet cites the revoke route''s docstring for it (ConsentScreen.kt:252-256); a POST /v1/consent/grant does neither. The gloss under the options'' revocation line (partnership_queue.revocable_not_undoable) says the same of ending a partnership, and the only ending this screen offers is a stream change'
  issue: 'CIRISClient#687'
  where: client/androidApp/src/main/assets/localization/en.json
  open_while: 'severs your identity at once and lets what it learned from you fade over 90 days'
- id: partnership-request-without-categories
  card: 'a partnership request is one the AI assistant can take: CIRISAgent refuses PARTNERED with no categories (services/governance/consent/service.py:315-316, a 400 from routes/consent.py:279-283). Which categories the request names, and whether the person picks them, is open (Eric, as the card owner); GET /v1/partnership/options names the three it always covers'
  code: 'requestPartnership sends stream PARTNERED with categories = emptyList(), so every request this screen files is refused at v3.0.13, and the refusal is drawn nowhere (gap write-outcomes-not-drawn)'
  issue: 'CIRISClient#629'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'stream = ai\.ciris\.api\.models\.ConsentStream\.PARTNERED,\s*categories = emptyList\(\),'
- id: write-outcomes-not-drawn
  card: 'what the AI assistant said to a stream change or a partnership request is drawn under the streams: a refusal (txt_consent_write_refused) or no answer (txt_consent_write_failed)'
  code: 'changeStream and requestPartnership put a refusal and a failure alike into the view model''s error and a success into successMessage; CIRISApp only logs the error and never reads successMessage, so nothing is drawn for either, and a refused request looks like a press that did nothing. Both strings are English built in code ("Failed to change consent stream: ...", "Consent stream changed to ...")'
  issue: 'CIRISClient#687'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 'PlatformLogger\.e\(TAG, "\[Screen\.Consent\] Consent error: \$error"\)'
- id: failed-write-not-reread
  card: 'a stream change or a partnership request that got no answer reads the record again, since it may have landed (CSD5 L3, on_fail)'
  code: 'changeStream and requestPartnership, on an exception, set the view model''s error and read nothing again, so the record drawn is the one from before the press'
  issue: 'CIRISClient#727'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ConsentViewModel.kt
  open_while: '_error\.value = "Failed to change consent stream: \$\{e\.message\}"\s*\} finally'
- id: partnership-answer-consumed
  card: 'the AI assistant''s answer to the person''s partnership request is drawn: GET /v1/consent/partnership/status says rejected or deferred once and then forgets it (partnership.py:164-187), so the read that hears it must draw it'
  code: 'readRecordFromApi asks partnership/status on every load and keeps only whether it said pending, so a load that hears rejected or deferred drops it and the next answer is none; only the 5 s poll reads the outcome, and puts it in error or successMessage, which nothing draws (gap write-outcomes-not-drawn)'
  issue: 'CIRISClient#727'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ConsentViewModel.kt
  open_while: 'val isPending = partnershipResponse\?\.status == "pending"'
- id: side-reads-fail-as-absent
  card: 'the partnership status, the impact report and the audit trail are each drawn only when their route answered, and a refusal or failure of one is not drawn as its absence (CSD5 L3): no pending line must not stand for "could not ask"'
  code: 'readRecordFromApi catches each of the three into null or an empty list, so a refused or failed partnership status draws as no request pending, a failed impact read as no impact card and a failed audit read as no history'
  issue: 'CIRISClient#727'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ConsentViewModel.kt
  open_while: 'logWarn\(method, "Failed to load partnership status: \$\{e\.message\}"\)\s*null'
- id: history-one-tag
  card: 'an opened row''s earlier answers carry one tag per state: loading, the 403, empty and the answers each their own'
  code: 'PartnershipHistoryBlock tags the loading block, the administrators-only block and the answered column (empty or not) all partnership_history_<i>, so a flow cannot tell a read in flight from a 403 from an answer'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ConsentPartnershipSection.kt
  open_while: 'null -> StateBlock\(ListState\.Loading, tag = tag, inline = true\)'
- id: pressable-while-disabled
  card: 'the current stream''s button and the refresh glyph, disabled, cannot be pressed (CSD5 L5)'
  code: 'both pass enabled to their Button or IconButton and not to testableClickable, whose own clickable(enabled = true) sits on the control: a tap on the current stream''s "Current Stream" button opens the sheet for the stream the person is on, or files another partnership request on the partnered card, and refresh can be pressed while a load is out; /click presses both too'
  issue: 'CIRISClient#629'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ConsentScreen.kt
  open_while: 'testableClickable\("btn_stream_\$\{stream\.id\}"\) \{ onSelect\(\) \}|testableClickable\("btn_consent_refresh"\) \{ onRefresh\(\) \}'
- id: refusals-drawn-as-failed
  card: 'the AI assistant''s no to the record read is the block''s refused state: the owner''s stop (423, detail.kind stopped_by_owner) with notice.stop.text, a 401 and a 429 each with its own sentence'
  code: 'getConsentStatus throws on every status but 2xx with the status alone in the message and never reads the body, so each is drawn as a read that failed (consent_error)'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'getConsentStatusV1ConsentStatusGet\(authHeader\(\)\)\s*logDebug\(method, "Response: status=\$\{response\.status\}"\)\s*if \(!response\.success\) \{\s*logError\(method, "API returned non-success status: \$\{response\.status\}"\)\s*throw RuntimeException\("API error: HTTP'
- id: agent-refusals-drawn-as-failed
  card: 'on the partnership reads the AI assistant''s 423, 401 and 429 are each block''s refused state with their own sentence, as the 403 already is'
  code: 'agentReadOf maps every status but 2xx, 403 and 404 to a failed read, so the owner''s stop, a 401 and a 429 are drawn as partnership_error, partnership_options_error or the history''s error'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/AgentRead.kt
  open_while: 'else -> AgentRead\.Failed\(ReadFailure\.Failed\("HTTP \$status'
- id: reread-keeps-the-last-answer
  card: 'a read asked again drops its old answer, and the block is loading until the AI assistant answers (CSD5 L3): after a refresh, a stream change or the poll, the record and everything drawn from it go'
  code: 'consent_loading is drawn only while no record and no failure is held: a re-read keeps the last record, its stream cards, the impact card, the history and the partnership section drawn until the answer lands, and loadPartnershipQueue keeps the last options answer while the queue is read again'
  issue: 'CIRISClient#727'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ConsentScreen.kt
  open_while: 'if \(isLoading && !consentData\.hasConsent && consentData\.readFailure == null\)'
- id: answer-outlives-visit
  card: 'each time the screen opens it has asked nothing yet, and draws no record and no failure until the read of this visit answers'
  code: 'the view model is the app''s and leaving the screen only stops the poll (stopPolling): opening the screen again draws the last visit''s record, or its failure, until the first read of this visit lands. A session that ends does reset it (resetSession)'
  issue: 'CIRISClient#701'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ConsentViewModel.kt
  open_while: 'dataLoadStarted = false // Allow restart'
- id: status-drawn-without-record
  card: 'the status card (card_consent_status) is drawn for a record; with none the true empty says so (consent_none) and nothing claims a stream'
  code: 'CurrentConsentBanner is drawn for every answered read and says "NONE Mode" when there is no record, an English literal built in code, as is " Mode" after every stream'
  issue: 'CIRISClient#727'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ConsentScreen.kt
  open_while: '\(currentStream\?\.uppercase\(\) \?: "NONE"\) \+ " Mode"'
- id: words-built-in-code
  card: 'every word the screen draws is in the person''s language, from the bundle'
  code: 'each stream card''s three benefits are English written in the view model ("No tracking", "Auto-forget in 14 days", ...), an audit row''s streams are joined with "->", and the poll''s success line is English ("Partnership approved! ...")'
  issue: 'CIRISClient#727'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ConsentViewModel.kt
  open_while: '"No tracking",'
- id: parts-untagged
  card: 'each stream card is row_consent_stream.<stream>, the pending line txt_consent_pending, the impact card card_consent_impact with stat_consent_interactions, stat_consent_patterns, stat_consent_helped and stat_consent_score, an audit entry row_consent_audit.<entry>, and the options rows txt_consent_covers and txt_consent_may_add'
  code: 'StreamCard, PartnershipPendingBanner, ImpactDashboardCard, AuditTrailCard and the options'' first two FieldRows register no tag, so a flow cannot see the streams, the pending request, the impact or the history'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ConsentScreen.kt
  open_until: '(?s)\A(?=.*row_consent_stream)(?=.*txt_consent_pending)(?=.*card_consent_impact)(?=.*row_consent_audit)'
- id: refresh-reason
  card: 'Refresh, disabled while the record is out, says why (mobile.state_loading)'
  code: 'the refresh glyph is greyed with no words'
  issue: 'CIRISClient#700'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ConsentScreen.kt
  open_until: 'mobile\.state_loading'
```

**Strings these need that the English bundle does not hold.** A sentence for
the stream change or request the AI assistant refused, and one for no answer;
the 429's and a 401's sentence (CSD-016 needs the same). Strings that exist and
fit: `notice.stop.text` for the owner's stop, `mobile.state_read_failed` for
`error`, `mobile.consent_not_on_this_node` and
`partnership_queue.not_on_this_node` for `not_on_this_node`,
`partnership_queue.admin_only` for the 403, `mobile.consent_current_stream` for the
disabled stream button and `mobile.state_loading` for a disabled refresh.

**Old tags.** Nothing is renamed with this card. Every tag the Kotlin draws is
recorded under `was:` (`python3 packaging/check_csd5.py --tags CSD-054`) but two
kinds. The stream buttons are one template, `btn_stream_${stream.id}`
(`ConsentScreen.kt:539`), whose slot is a property the scan cannot fill, so
`btn_stream_temporary`, `btn_stream_anonymous` and `btn_stream_partnered` cannot be
the `was:` of `to_temporary`, `to_anonymous` and `partner` and the template is
left unclaimed; the stream sheet's are the draft fence's (below). So the
draft flow `testing/flows/drafts/csd-054-partnership-queue.yaml` drives the same
tags as before; its `btn_partnership_accept_0`/`reject_0`/`defer_0` are absences
and stay absent. The stream sheet's tags (`sheet_stream`, `stream_fact_1..3`,
`btn_stream_confirm`, `btn_stream_cancel`) are the draft fence's.

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| consent status | `GET /v1/consent/status` | **CIRISAgent** (`routes/consent.py:162`) | live on the agent; **404 on a node** — `ReadFailure.NotOnThisNode`, drawn alone as `consent_not_on_this_node` |
| available streams | `GET /v1/consent/streams` | CIRISAgent (`:379`) | same |
| change stream | `POST /v1/consent/grant` | CIRISAgent (`:237`) | same |
| impact report | `GET /v1/consent/impact` | CIRISAgent (`:309`) | same; already `try`-guarded to null |
| audit trail | `GET /v1/consent/audit` | CIRISAgent (`:353`) | same; already `try`-guarded to empty |
| partnership status | `GET /v1/consent/partnership/status` | CIRISAgent (`:419`) | same; already `try`-guarded to null |
| the node's own consent surface | `POST /v1/auth/consent` — CEG-native, hybrid-signed, one endpoint with `granted: bool` for grant and withdraw | CIRISServer | live, **and not called by this screen**. Whether the node's single endpoint should back this card on a node build is the open design question; it is a different contract, not a drop-in. |
| what partnering means (§7) | `GET /v1/partnership/options` | CIRISAgent (`routes/partnership.py:380`) | live; any signed-in user — `partnershipOptions`, called from `ConsentViewModel.loadPartnershipQueue` |
| requests waiting on the agent (§7) | `GET /v1/partnership/pending` | CIRISAgent (`routes/partnership.py:434`) | live; **admin only** (`:447`) — a 403 renders `partnership_admin_only`, never the empty queue |
| partnership totals (§7) | `GET /v1/partnership/metrics` | CIRISAgent (`routes/partnership.py:471`) | live; admin only — read only after `/pending` answered |
| one person's earlier answers (§7) | `GET /v1/partnership/history/{user_id}` | CIRISAgent (`routes/partnership.py:498`) | live; admin only — read when a row is opened |
| answer a request (§7) | `POST /v1/partnership/decide` | CIRISAgent (`routes/partnership.py:524`) | live, **deliberately not called** — the accepting half is the agent's (CC 3.3.1 `consent:partnership_accept`, producer-emitted), and the route admits the requester and any admin instead (`:583`; CIRISAgent#1221) |

**`openapi.json` in CIRISServer lists `/v1/consent/*` and the node does not serve
them.** Anyone checking this card against the node's spec file would conclude the
routes are live. They are the agent's contract, cross-referenced there for QA.
That is a second source for a question one file already answers, and it is
currently answering it wrong.

## 4. Flow (how)

**On a node without an agent** — the run that matters, because it is the only
red path this card has:

```yaml
expect:
  state: error
  visible: [consent_not_on_this_node]
  absent: [consent_none, card_consent_status, btn_stream_temporary]
```

**On an agent build**, signed in. The record, or the true empty:

```yaml
expect:
  visible: [card_consent_status]
  absent: [consent_not_on_this_node, consent_error]
```

**What the Kotlin draws today: the stream change behind three facts.** The
model (§2.1) makes the change one step, because it signs no row and can be made
back (L6), and keeps this sheet in a draft fence until CIRISConstitution rules
on leaving PARTNERED (gap `stream-change-confirmed`); this expect is the screen
as built, not the card's ruling. Click `btn_stream_temporary` (or `btn_stream_anonymous`):

```yaml
expect:
  visible: [sheet_stream, stream_fact_1, stream_fact_2, stream_fact_3, btn_stream_confirm, btn_stream_cancel]
  text: {stream_fact_3: "Nobody. The AI assistant files the change as an unsigned record under your sign-in id, not under your key (CIRISServer#423)."}
```

When the current stream is `partnered`, `stream_fact_2` reads a decay: *"Your
partnership ends and your stream becomes {stream}. This is not an undo: the
AI assistant severs your identity at once and lets what it learned from you fade
over 90 days; anonymised safety patterns may be kept."* That is the revoke's
decay (`routes/consent.py:286-306`), and a stream change does not start it
(`service.py:277-309`: the change overwrites the stream and, for TEMPORARY, sets
a 14-day expiry). The text is wrong at CIRISAgent v3.0.13 (gap
`leave-partnered-claims-decay`, read from source); a flow must not assert it. Click
`btn_stream_cancel`: nothing is sent. `btn_stream_confirm` sends
`POST /v1/consent/grant` and the card re-reads.

`btn_stream_partnered` does not open the sheet: it files a request
(`requestPartnership`), which is reversible and waits on the AI assistant (§7).
At CIRISAgent v3.0.13 every such request is refused, because the client names
no category (gap `partnership-request-without-categories`, read from source).

## 5. QA plan

**Platforms.** All five, on an agent build. **On a node build the card must be
driven too**, and that run is the one that matters: it is the only way the
`consent_not_on_this_node` state above gets a red path, and this repo does not believe
a check whose red path has never run.

**Not tested here.**
* The values the `proposed:` rows display (the stream rows' values, the
  partnership-pending line, the audit list and the impact card) — they carry
  no tag.

**Observed and read from source.** Every `where:`, refusal and outcome in §2.1
is read from source (CIRISAgent v3.0.13, CIRISServer v0.7.5); none was observed
on a node. Open, with who decides: whether a change of stream off PARTNERED,
whose way back is a new request the AI assistant must accept, has a way back
under L6's rowless law (the CIRISConstitution owner; until then `switch` is one
step and the sheet is a draft, §2.1), and which categories a partnership
request names (Eric, as the card owner; gap
`partnership-request-without-categories`). Neither write signs a row at
CIRISAgent v3.0.13 (`row: null`); when the AI assistant signs under the
person's key (CIRISServer#423) the writes take CC's consent families and their
cells, which the card re-reads then.

**The placement keeps the card everywhere, with the error state.** It is not
marked agent-only (what `ShellEntry`'s `agentOnly` is for): a person's consent record is theirs whether or not a
brain is attached, and hiding the card on a node says the opposite. A node
build draws `consent_not_on_this_node` instead.

**And it should be one card, not five** (done: CSD-149 §2.7 places it once,
under Me › privacy and consent). A consent grant is about the person, not
about a circle: `cohort_scope` and `subject_key_ids` are *independent* envelope
concerns — CC 2.3.3 keeps *"visibility, revocability, and delivery as three
independent concerns so they can be reasoned about — and enforced — separately"*.
Showing the same revocability card once per visibility scope implied they vary
together. This card recommended **My things › Everything I shared**, beside
`Data` and `Storage`.

## 7. The partnership queue — requests waiting on your agent

**A section of this card, not a second card** (the no-duplicate-cards rule).
The Consent card shows the person's own partnership status and files their
request (`ConsentViewModel.requestPartnership` → `POST /v1/consent/grant` with
`stream: partnered`). This section is the other side of the same object — the
requests waiting on the agent — under the stream list, in
`ConsentPartnershipSection.kt`.

Line numbers are CIRISAgent `main`'s.

**What is being decided.** Whether a person's consent moves to the
`partnered` stream: learning from their interactions with no end date instead
of the 14-day default. A request is filed when someone asks for that stream
(`routes/consent.py:237` → `service.py:288-290` →
`PartnershipManager.create_partnership_request`, `partnership.py:108`), as a
task for the agent (`partnership_utils.py:58`). Accept writes
`consent/{user_id}` with `stream: partnered` and `expires_at: None`
(`routes/partnership.py:131-231`); reject leaves the stream alone; defer keeps
the request pending (`:233-374`).

**Whose answer it is — and why this card gives none.** CC 3.3.1 gives the
pair two halves: `consent:partnership_grant`, emitted by the subject, and
`consent:partnership_accept`, emitted by the producer — the agent
(`part_3_the_namespace.md:693-694`); CC 3.4.7 makes the emitter normative per
leaf (`part_3:1611`), and CC 4.4.3.5.3 counts a pair only when the producer
half is signed by a key other than the subject's (`part_4:963-965`). Every
request on this queue was made by a person, so every answer is the agent's,
given in its own reasoning (`partnership_utils.py:67-73`).
`POST /v1/partnership/decide` would let two other parties answer
(`routes/partnership.py:583`): the requester (one party signing both halves)
and any administrator (answering in the agent's name, which the route's own
header forbids at `:8`, and CC 1.13.2 forbids of any principal). **So the
card calls `/decide` for nobody, and each row says "Waiting on: your AI assistant".**

**Placement.** Unchanged — it is this card's section, in Rules. A partnership
is a `consent:*` object on the revocability axis (CC 2.3.3), not the agent's
machinery; and Just me › Decisions is honestly empty ("There is nobody here to
decide with"), which on this section is literally so.

**Reversibility.** The section decides nothing, so it has no ConfirmSheet. The
decision it shows is **revocable, not undoable**: either side may end a
partnership (`/options` `revocation`, `routes/partnership.py:426`), but
revoking starts decay — identity severed at once, a 90-day pattern decay,
anonymised safety patterns possibly kept (`routes/consent.py:293-297`).

**Contracts.**

| value | endpoint | owner | state |
|---|---|---|---|
| what partnering means | `GET /v1/partnership/options` | CIRISAgent (`routes/partnership.py:380`) | live; any signed-in user. `data`: `required_categories[]`, `optional_categories[]`, `approval_process`, `benefits[]`, `responsibilities[]`, `revocation` (`:403-427`) |
| requests waiting | `GET /v1/partnership/pending` | CIRISAgent (`:434`) | live; **admin only** (`:447`). `data`: `requests[]` of `PartnershipRequest` (`schemas/consent/core.py:240-254`), `total`, `by_status` |
| totals | `GET /v1/partnership/metrics` | CIRISAgent (`:471`) | live; admin only. `PartnershipMetrics` (`core.py:271-286`) |
| one person's history | `GET /v1/partnership/history/{user_id}` | CIRISAgent (`:498`) | live; admin only. `PartnershipHistory` (`core.py:289-302`) |
| answer a request | `POST /v1/partnership/decide` | CIRISAgent (`:524`) | live; **deliberately not called** |

**States, and the three kinds of silence.** `partnership_pending_list`
(populated) · `partnership_pending_empty` "Nobody is waiting on your AI assistant for
an answer." (empty) · `partnership_loading` (loading) · `partnership_error` /
`partnership_not_on_this_node` (error, via `ReadFailureBlock`) — and
`partnership_admin_only`, "Only this AI assistant's administrators can see who
is waiting on it.", for the 403 the three admin routes give everyone else. A 403
is a fact about who is looking; drawing it as the empty queue would tell a
non-administrator "nobody is waiting" about a list they were never shown.
`PartnershipQueueTest.aForbiddenQueueIsNeverTheEmptyQueue` pins that and was
shown red against a planted `403 → empty` defect.

**Standing tags.** `partnership_section`, `partnership_options`,
`partnership_options_revocation`, `partnership_who_decides`,
`partnership_unsigned`, `partnership_request_<i>` (tap opens the history),
`partnership_request_age_<i>`, `partnership_request_decider_<i>`,
`partnership_history_<i>`, `partnership_metrics`. No accept/decline/defer tag
exists; the flow asserts their absence.

**Flow.** `testing/flows/drafts/csd-054-partnership-queue.yaml` (floor
`unreleased`).

**The delta.**
1. **`/decide` admits the wrong parties** (`routes/partnership.py:583`). Ask
   (CIRISAgent): refuse the subject on a request the subject
   made, and refuse an admin on a request addressed to the agent.
2. **A request does not say who made it** (`core.py:240-254`). Until it does,
   no row can carry a person's button. Ask: `initiated_by: subject|agent`.
3. **The agent's own ask skips the ask.** `upgrade_relationship` writes the
   `partnered` stream directly (`service.py:1262`) and replies
   `"PENDING_APPROVAL"` (`:1271`) — the one path where a person would have a
   half of their own to give writes theirs for them, and says it did not.
4. **Nothing is signed** (`routes/partnership.py:187-205` writes a plain
   `GraphNode`) — CIRISServer#423 names the setup-time case; the decide path
   needs the same fix.
5. **The queue forgets.** `_pending_partnerships` and `_partnership_history`
   are in-memory dicts (`partnership.py:51-52`); a restart empties the queue
   and orphans its tasks (`finalize_partnership_approval` then finds nothing,
   `:208-210`). The section says so under the list.
6. **Categories are not CC scopes.** `interaction|preference|improvement|
   research|sharing` (`core.py:34-41`) has no mapping to CC 3.3.1's
   `retain|share|analyze|train|publish`, so they are `x_private:` here.

**What this does not guarantee.** English copy is written here; every other
language is machine-translated and MQM-reviewed by a judge of a different
model family, with no native-reviewer pass.
