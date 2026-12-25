# CSD-054 — Consent (the subject's half, offered on a host that does not serve it)

**CSD**: CSD-054 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, Rules tab
**Flow**: `testing/flows/drafts/csd-054-partnership.yaml` (§7); the not-on-this-node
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
`routes/partnership.py:380`); CIRISServer v0.7.5 serves no
`/v1/consent/*` and no `/v1/partnership/*` route (`python/ciris_server/routes.tsv`
lists none) — the node's own consent endpoint is a different, single one,
`POST /v1/auth/consent` (`routes.tsv:27`). Since 0.7.4 a node with an AI assistant
folded on passes every route it does not serve to it (`src/compose.rs:1612-1626`),
so on that node the screen reaches the AI assistant through the node's port; a
node with none mounts no fallback and answers a bare 404. The card is drawn on every build, agent-only nowhere
(`ShellEntry.ME_PRIVACY`; the deleted grid placed it in all five circles,
`Placement(NavSurface.Consent, Tab.RULES, ALL)`, until CIRISClient#547). So on a device with no AI assistant every call 404s (or, for what a partnership covers, is not sent at all: `CIRISApiClient.agentRead` answers "not on this host" for a probed NODE mode), and **a node that cannot answer
must never render like a person who has never granted anything** (CSD/3
§2.2). The agent answers "no record" with `200 + has_consent=false`, so a 404
means *this host has no consent route*, and
`ConsentViewModel.loadConsentData` fails the load with a typed
`ReadFailure` that the screen draws ALONE (`ReadFailureBlock`, tag
`consent_not_on_this_node` for the absent route, `consent_error` for a failed
read) — nothing below it may render, because "no consent record" is a claim
about the person and nobody asked. The true empty (`consent_none`) is reached
only when the agent answers and `hasConsent` is false.

**A record outlives neither its visit nor its session.** The model is app-scoped
and outlives both. Each time the page opens it forgets the last visit, ends that
visit's reads and its poll, and asks anew (`startPolling`, CIRISClient#701), and
while a read is out nothing of the last answer is drawn. A session that ends is
forgotten at once, because a read still out would publish the previous owner's
stream, expiry and audit trail to the next signer-in:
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
    renders: "Your consent — granted, with when it expires. No day it is so since: the one the AI assistant sends is the first consent's and stays through every change of stream; the history dates each change"
    tag: card_consent_status
  - ceg: "consent:{kind}"
    bind: {kind: stream}
    use: display-only
    type: "enum[temporary,partnered,anonymous]"
    example: "temporary"
    renders: "one selectable row per stream, with its duration, what it forgets, and what it enables"
    tag: "row_consent_stream.*"
  - ceg: "consent:{kind}"
    bind: {kind: partnership_grant}
    use: display-only
    type: "enum[pending,partnered,none]"
    example: "pending"
    renders: "Partnership requested — nobody has answered yet. Accepted, the current stream says it. An assistant before 3.1.3 says its own answer once, in a line of its own (txt_consent_partnership_answer)"
    tag: txt_consent_pending
  - ceg: x_private:consent_audit
    use: display-only
    type: "list[string]"
    example: ["2026-09-01 granted temporary"]
    renders: "What changed and when — the last ten entries"
    tag: "row_consent_audit.*"
  - ceg: x_private:consent_impact
    use: display-only
    type: "list[int]"
    example: [412, 7, 3]
    renders: "What your consent made possible — interactions, patterns contributed, users helped, and a score; shown only for partnered and anonymous (`GET /v1/consent/impact`, live on the agent)"
    tag: card_consent_impact
  - ceg: "consent:{kind}"
    bind: {kind: stream}
    use: display-only
    type: "list[string]"
    example: ["You — your consent record with this agent (currently PARTNERED).", "Your partnership ends…", "Nobody…"]
    renders: "the three-fact confirm the Kotlin draws before a stream change (a draft in section 2.1; gap stream-change-confirmed) — who (you, and the stream you are on), what changes (to TEMPORARY: 14-day auto-forget; to ANONYMOUS: identity removed; leaving PARTNERED: the partnership ends, nothing that was learned is deleted, and being partnered again takes a new request the AI assistant accepts), who signs (nobody: the AI assistant files an unsigned record under your sign-in id, CIRISServer#423). sheet_stream, stream_fact_1..3, btn_stream_confirm, btn_stream_cancel"
    tag: sheet_stream
  # §7: what a partnership covers.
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
`sheet_stream` + `stream_fact_1..3`, the §7 partnership tags, the stream rows
(`row_consent_stream.*`), the partnership-pending line (`txt_consent_pending`) and
the answer's (`txt_consent_partnership_answer`),
the audit rows (`row_consent_audit.*`) and the impact card (`card_consent_impact`),
the line for each of those three that was not read (`txt_consent_partnership_unread`,
`txt_consent_impact_unread`, `txt_consent_audit_unread`), and what the last change
or request came to (`txt_consent_write_refused`, `txt_consent_write_failed`).
The stage is `building` on the states and the contracts (every §3 row is live or
names its blocker); `testable` waits on a release carrying the tags.

```yaml csd:states
populated: {tag: card_consent_status, renders: "the current stream, when it expires, and the stream rows"}
empty:     {tag: consent_none, renders: "Consent Record Not Yet Created — a true empty, reached ONLY when the agent answers and hasConsent is false (mobile.consent_not_created)"}
loading:   {tag: consent_loading, renders: "the frame with a progress affordance and NO sentence; drawn while the record is read, and while a stream change or a request is out, with nothing of the last answer"}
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
Me › privacy (CSD-149 §2.7) as "What your AI assistant may do with your data",
its title too, and only where an AI assistant is attached: no other device
serves its routes. Beside it stands "Sharing between your devices" (CSD-053,
whose instances are its own), and the code asks the same routes whatever the probed
mode is. A device with no AI assistant is in the model as the `not_here`
answer, not as a context, as on CSD-016. The back arrow is never drawn inside
the shell, so it is a draft (below).

```yaml csd:inputs
local:
  # What the AI assistant said to this visit's last stream change or partnership request (ConsentViewModel.writeOutcome),
  # drawn first on the page. It goes with the next press, with Refresh and with the visit.
  # `declined` is the AI assistant's no, whatever it was: a 400 or 401 is a sentence with no id (consent.py:279-283,
  # dependencies/auth.py:169-185), the owner's stop carries detail.kind and the limiter `error`. A write has one
  # refusal branch (CSD5 section 6 item 2), so the line is keyed on no id and is not named `refused`. It says that the
  # consent stays as it is (mobile.consent_write_refused) and, under that, why: the bundle's sentence for what the
  # answer names, else the AI assistant's own words, never a status. `failed` is no answer: mobile.data_act_no_answer.
  write_result: {type: enum, values: [none, declined, failed]}
reads:
  # GET /v1/consent/status (CIRISAgent v3.0.13, routes/consent.py:162-190; AuthDep, any signed-in role). In the same
  # load the view model reads GET /v1/consent/streams (:379-400, no session needed), GET
  # /v1/consent/partnership/status (:419-452), GET /v1/consent/impact (:309-350, asked only for partnered and
  # anonymous) and GET /v1/consent/audit?limit=10 (:353-376), and publishes them as one record
  # (ConsentViewModel.readRecordFromApi). CIRISServer v0.7.5 serves none of them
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
  # fails the whole load.
  # Why the four routes are one read here, and what that costs. The view model asks them in one load and publishes
  # one record (readRecordFromApi), and a /streams failure fails all of it, so /status + /streams is one question. The
  # other three are separate questions, and each says for itself how it went: `pending`, `said`, `impact` and `audit`
  # are what their own route answered; `pending_unread`, `impact_unread` and `audit_unread` are that it refused or gave
  # no answer, which is said where its answer would stand, because its absence would say that there is none. They are
  # not three more reads because each read's status and outcome multiply this card's states by roughly five, past the
  # bound.
  # GET /v1/consent/partnership/status is not a pure read: on `rejected`, `deferred` or `failed` it removes the pending
  # entry and says so once (partnership.py:164-187), so the next ask answers "none". The read that hears such an answer
  # draws it (`said`), the one after the poll heard it and the one of the next visit too (ConsentViewModel.heard): a
  # record that comes in after the page was left is drawn for nobody and doesn't use the answer up, and an ask that is on
  # its way when the page is left, or when the record is asked again, is heard to its end. On
  # `accepted` it would write the PARTNERED record (services/governance/consent/service.py:682-745), and it never says
  # `accepted` (section 7).
  # Assistant 3.1.3 says how things stand instead, each time the same: `pending`, `partnered` or `none`. `partnered` is what
  # the stream says already, so it is drawn as no answer (partnershipAnswerOf).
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
      # The same route's answer to the person's request: accepted, declined (`rejected`, or a request that was out and is gone, section 7), undecided (`deferred`, `failed`).
      said: {type: enum, values: [none, accepted, declined, undecided], facet: data}
      # It was refused or gave no answer.
      pending_unread: {type: bool, facet: data}
      # GET /v1/consent/impact answered with a report. A 404 "No consent data found" is a true none (consent.py:309-350).
      impact: {type: bool, facet: data}
      impact_unread: {type: bool, facet: data}
      # GET /v1/consent/audit answered with at least one entry.
      audit: {type: bool, facet: data}
      audit_unread: {type: bool, facet: data}
    where:
      # Only a 200 carries a stream or the three reads that ride with it.
      - "record.answer = answered or (record.stream = none and record.said = none and not record.pending and not record.impact and not record.audit)"
      - "record.answer = answered or (not record.pending_unread and not record.impact_unread and not record.audit_unread)"
      # Each of the three answered in one way, or was not read.
      - "record.said = none or not record.pending"
      - "not record.pending_unread or (record.said = none and not record.pending)"
      - "not record.impact_unread or not record.impact"
      - "not record.audit_unread or not record.audit"
      # Impact is asked only for partnered and anonymous.
      - "record.stream in [partnered, anonymous] or (not record.impact and not record.impact_unread)"
  # GET /v1/partnership/options (routes/partnership.py:380-431): any signed-in user (get_current_user, :383), no
  # admin check. Asked with the record (ConsentViewModel.loadPartnershipOptions). Assistant 3.1.3 keeps this route. On a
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
  # (before 3.1.3) or the owner (for anybody else, from 3.1.3 on) must accept, not one the person holds alone. Whether that is "no way back" (way_back: none, confirmed) is open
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
  # CIRISApiClient.grantConsent). Before 3.1.3 the AI assistant files a request (service.py:296-297 ->
  # partnership.py:108-148) and answers it itself. From 3.1.3 on being a partner is a record of the person's own choice: the
  # owner's is a partnership at once, anybody else's goes to the owner as a deferral (section 7). So the record is read
  # again after it, and says which it is. Nothing is signed, so `row: null`; CC's subject half,
  # consent:partnership_grant, is put down by nobody (section 7). One step: a partnership
  # is left by a stream change.
  # It names the categories the AI assistant itself says a partnership always covers: `required_categories` of GET
  # /v1/partnership/options, as this visit read them (partnershipCategories). PARTNERED with none is a 400 "PARTNERED
  # requires at least one category" (service.py:290, :315-316; consent.py:279-283), so nothing is sent while that read
  # has no answer: the button is off and says so. The optional ones are never sent; whether a person may pick them is
  # open (section 5). No reason is sent either, because the person gave none.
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
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ConsentScreen.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ConsentPartnershipSection.kt
instances:
  # The record's one block. A failed read and an absent route are drawn ALONE by ReadFailureBlock (tagPrefix consent);
  # the AI assistant's refusals are its refused state.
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
  # The current stream and when it expires (CurrentConsentBanner). The answer's granted_at is not drawn: it is the day of
  # the first consent and stays through a change of stream (services/governance/consent/service.py:359, :453 at v3.1.1),
  # so it says nothing about the current one. The history below dates each change.
  - {id: status, primitive: CardShell, of: record, present: has_record, was: card_consent_status}
  # "Partnership Request Pending" (PartnershipPendingBanner, and the line in the banner).
  - {id: pending, primitive: FieldRow, of: record, present: "answered and record.pending"}
  # What the AI assistant answered to the person's request (mobile.consent_partnership_accepted, _declined, _undecided).
  - {id: partnership_answer, primitive: FieldRow, of: record, present: "answered and record.said != none"}
  # Whether a request is waiting could not be read (mobile.consent_partnership_unread).
  - {id: partnership_unread, primitive: FieldRow, of: record, present: "answered and record.pending_unread"}
  # One card per stream the AI assistant offers (StreamCard), drawn for a record and for the true empty. What a stream
  # means is said by the flags the AI assistant sends with it (learning_enabled, auto_forget, identity_removed).
  - {id: stream, primitive: ItemRow, of: record, per: stream, present: answered, was: "row_consent_stream.${stream.id}"}
  # What the person's consent made possible, for partnered and anonymous (ImpactDashboardCard).
  - {id: impact, primitive: CardShell, of: record, present: "answered and record.stream in [partnered, anonymous] and record.impact"}
  - {id: interactions, primitive: Metric, of: record, present: "answered and record.impact", shown: "answered and record.impact", sent: record.impact}
  - {id: patterns, primitive: Metric, of: record, present: "answered and record.impact", shown: "answered and record.impact", sent: record.impact}
  - {id: helped, primitive: Metric, of: record, present: "answered and record.impact", shown: "answered and record.impact", sent: record.impact}
  - {id: score, primitive: Metric, of: record, present: "answered and record.impact", shown: "answered and record.impact", sent: record.impact}
  # What changed and when, the last ten entries (AuditTrailCard).
  - {id: audit, primitive: ItemRow, of: record, per: audit_entry, present: "answered and record.audit", was: "row_consent_audit.${entry.entryId}"}
  # The heading of a part whose own read was refused or gave no answer, with the reason, where the part would stand.
  - {id: impact_unread, primitive: FieldRow, of: record, present: "answered and record.impact_unread"}
  - {id: audit_unread, primitive: FieldRow, of: record, present: "answered and record.audit_unread"}
  # What the AI assistant said to the last change or request: refused, or no answer. First on the page: the list starts
  # at its top again once an act is over, because only the loading block stands while it is out.
  - {id: write_refused, primitive: FieldRow, present: "write_result = declined"}
  - {id: write_failed, primitive: FieldRow, present: "write_result = failed"}
  # Section 7, under the stream list, drawn only with an answered record.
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
  # That nothing here is signed.
  - {id: unsigned, primitive: FieldRow, present: answered, was: partnership_unsigned}
```

```yaml csd:acts
acts:
  # Not a press: the screen asks when it opens (CIRISApp.kt, Screen.Consent -> startPolling -> loadConsentData and
  # loadPartnershipOptions).
  - {id: entry, present: "record = idle", effect: [{ask: record}, {ask: options}]}
  # The top bar's refresh. Disabled while the record is out, and it says why.
  - id: refresh
    enabled: "record != pending"
    reason: mobile.state_loading
    slots: [reason]
    effect: [{set: {write_result: none}}, {ask: record}, {ask: options}]
  # Not a press: while a request is pending and the page is open the view model asks GET /v1/consent/partnership/status
  # every 5 s (PARTNERSHIP_POLL_INTERVAL_MS) and reads the record again once the answer has moved
  # (startPartnershipPolling). With the page closed nothing asks: the answer is said once, and nobody would see it.
  - {id: poll, present: "answered and record.pending", effect: [{ask: record}]}
  # A stream card's button. The current stream's is disabled, and says so with its own label.
  - id: to_temporary
    present: answered
    enabled: "record.stream != temporary"
    reason: mobile.consent_current_stream
    effect:
      - set: {write_result: none}
      - issue: switch
        on_ok:      [{ask: record}]
        on_refused: [{set: {write_result: declined}}]
        on_fail:    [{set: {write_result: failed}}, {ask: record}]
  - id: to_anonymous
    present: answered
    enabled: "record.stream != anonymous"
    reason: mobile.consent_current_stream
    effect:
      - set: {write_result: none}
      - issue: switch
        on_ok:      [{ask: record}]
        on_refused: [{set: {write_result: declined}}]
        on_fail:    [{set: {write_result: failed}}, {ask: record}]
  # The partnered card's button asks to be a partner (section 7). Off for the current stream,
  # which its own label says, like the other two; and off while the categories a request must name are not there: the
  # options are still out (mobile.state_loading), or were not read (the reason named here).
  - id: partner
    present: answered
    enabled: "record.stream != partnered and options_read"
    reason: mobile.consent_partner_unread
    slots: [reason]
    was: {reason: btn_stream_partnered__reason}
    effect:
      - set: {write_result: none}
      - issue: request
        on_ok:      [{ask: record}]
        on_refused: [{set: {write_result: declined}}]
        on_fail:    [{set: {write_result: failed}}, {ask: record}]
```

**Reading the blocks.** The screen asks two things when it opens: the
person's record (with the streams on offer, the partnership status, the impact
report and the history, published as one), and what a partnership covers. Until the record is answered
nothing else is drawn: a failed read and an absent route are drawn alone, and
"no record" (`consent_none`) is drawn only when the AI assistant answered that it
holds none. A stream change and a partnership request are each one step.
Neither signs a row: the AI assistant keeps the stream as an unsigned record in
its own store under the sign-in id (CIRISServer#423), so each is `row: null`, and a change the person can make back takes no
confirm (L6). Signed by the person's key, the stream would be CC's
`consent:stream:{kind}` at `self`, which the pinned cell does not confirm
either. A change of stream does not start the decay; only a revoke does, and
this screen has none. A request names the categories the AI assistant itself
requires, so it can be made only once those were read. What the AI assistant
said back, a refusal or no answer, is drawn first on the page; after a change or
a request, and after no answer to either, the record is read again. An AI
assistant before 3.1.3 says its answer to a request once, and the read that hears
it draws it.

What the model leaves out here: the 5 s poll is modelled as an ask of the record,
which drops the answer first; the stream cards' words and the audit entries'
contents are text. `refused`, `declined` and `limited` are one state,
and each block draws the sentence for the reason it got.
The partnership status, the impact report and the audit trail are three more
routes folded into the record (the comment on `record` says why and what it
costs): each is drawn only when its own route answered with one, and a refusal
or failure of one of them is a line in its place.

**The stream change's sheet is a draft.** The fence below is not checked by the
gate, which reads only the `id:`s it names.

```yaml csd5-draft
writes:
  # The same route as `switch`, sent from a partnered record, as its own write: if CIRISConstitution rules that a way
  # back needing somebody else's acceptance is no way back, it is `way_back: none` and confirmed (L6, rowless).
  leave_partnered: {via: {verb: POST, path: /v1/consent/grant}, sends: [], row: null, way_back: none, confirm: true}
instances:
  # ConsentScreen.kt: ConfirmSheet(tagPrefix = "stream"): sheet_stream, stream_fact_1..3 (who: you and the stream you
  # are on; what changes, which for leaving PARTNERED is that the partnership ends, that nothing learned is deleted and
  # that being partnered again takes a new request; who signs: nobody), btn_stream_confirm, btn_stream_cancel. Drawn
  # today before every change, from any stream.
  - {id: stream_sheet, primitive: ConfirmSheet, while: answered, shows: []}
acts:
  # ConsentScreen.kt: the arrow is ScreenTopBar's navigationIcon on a window that is not compact. Inside the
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
change. What is really different
about leaving PARTNERED is the way back: being partnered again needs a new
request that is accepted (from 3.1.3 on by the owner, and for the owner by nobody), not an act the person
holds alone. The back arrow: `btn_consent_back` is in the Kotlin and drawn in no
state a person reaches. *Whose the mismatch is.* The sheet's is open: whether a
way back that needs another party's yes counts as a way back under L6's rowless
law is CIRISConstitution's to read (the law is carried from its registry draft 7).
The arrow's is the client's. *What moves it.* A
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
```

**Old tags.** Nothing is renamed with this card. Every tag the Kotlin draws is
the derived one or is recorded under `was:` (`python3 packaging/check_csd5.py
--tags CSD-054`) but two kinds. The stream buttons are one template,
`btn_stream_${stream.id}`, whose slot is a property the
scan cannot fill, so `btn_stream_temporary`, `btn_stream_anonymous` and
`btn_stream_partnered` cannot be the `was:` of `to_temporary`, `to_anonymous` and
`partner` and the template is left unclaimed; the line that says why a request can't
be made is `btn_stream_partnered__reason`, which `partner` claims; the stream sheet's are
the draft fence's (below). So the draft flow
`testing/flows/drafts/csd-054-partnership.yaml` drives the same tags as
before. The stream sheet's tags (`sheet_stream`, `stream_fact_1..3`,
`btn_stream_confirm`, `btn_stream_cancel`) are the draft fence's.

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| who is signed in, so that one person's consent is never drawn for another | `GET /v1/auth/me` | CIRISServer | live (`ConsentViewModel`, `getSessionUserId`) |
| consent status | `GET /v1/consent/status` | **CIRISAgent** (`routes/consent.py:162`) | live on the agent; **404 on a node** — `ReadFailure.NotOnThisNode`, drawn alone as `consent_not_on_this_node` |
| available streams | `GET /v1/consent/streams` | CIRISAgent (`:379`) | same |
| change stream | `POST /v1/consent/grant` | CIRISAgent (`:237`) | same |
| impact report | `GET /v1/consent/impact` | CIRISAgent (`:309`) | same; a 404 "No consent data found" is a true none, and any other no or silence is `txt_consent_impact_unread` |
| audit trail | `GET /v1/consent/audit` | CIRISAgent (`:353`) | same; a no or a silence is `txt_consent_audit_unread` |
| partnership status | `GET /v1/consent/partnership/status` | CIRISAgent (`:419`) | same; a no or a silence is `txt_consent_partnership_unread`. It says an answer once (§2.1) |
| the node's own consent surface | `POST /v1/auth/consent` — CEG-native, hybrid-signed, one endpoint with `granted: bool` for grant and withdraw | CIRISServer | live, **and not called by this screen**. Whether the node's single endpoint should back this card on a node build is the open design question; it is a different contract, not a drop-in. |
| what partnering means (§7) | `GET /v1/partnership/options` | CIRISAgent (`routes/partnership.py:380`) | live; any signed-in user — `partnershipOptions`, called from `ConsentViewModel.loadPartnershipOptions` |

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

When the current stream is `partnered`, `stream_fact_2` says what the change
does and no more (`mobile.consent_leave_partnered`): the partnership ends, what
the AI assistant has learned isn't deleted by it, and being partnered again takes
a new request. It names no decay: that is the revoke's
(`routes/consent.py:286-306`), and a stream change does not start it
(`service.py:277-309`: the change overwrites the stream and, for TEMPORARY, sets
a 14-day expiry). Click `btn_stream_cancel`: nothing is sent.
`btn_stream_confirm` sends `POST /v1/consent/grant` and the card re-reads.

`btn_stream_partnered` does not open the sheet: it files a request
(`requestPartnership`), which is reversible (§7).
It names the categories the AI assistant itself requires
(`GET /v1/partnership/options`), and it is off, and says why, while those were
not read.

## 5. QA plan

**Platforms.** All five, on an agent build. **On a node build the card must be
driven too**, and that run is the one that matters: it is the only way the
`consent_not_on_this_node` state above gets a red path, and this repo does not believe
a check whose red path has never run.

**Not tested here.**
* The values the stream rows, the partnership-pending line, the audit list and
  the impact card display — they carry tags, and no flow reads them.

**Observed and read from source.** Every `where:`, refusal and outcome in §2.1
is read from source (CIRISAgent v3.0.13, CIRISServer v0.7.5); none was observed
on a node. Open, with who decides: whether a change of stream off PARTNERED,
whose way back is a new request that somebody else may have to accept, has a way back
under L6's rowless law (the CIRISConstitution owner; until then `switch` is one
step and the sheet is a draft, §2.1), and whether a person may pick the optional
categories of a partnership request (Eric, as the card owner; a request names
the required ones alone until then). Neither write signs a row at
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

## 7. Being a partner

**It is the person's own choice, kept as a record** (the owner's decision; CIRISAgent from 3.1.3 on). It moves
their consent to the `partnered` stream: the AI assistant learns from what it does with them with no end date, instead of
the 14-day default. Nobody approves it for the owner of the device. For anybody else who uses the AI assistant the
request goes to the owner as a deferral like any other, and is answered where those are answered (CSD-041), not here.

| `partnership_status` | what it means | drawn |
|---|---|---|
| `none` | not a partner, and no request is out | nothing; after a request that was out, once, that the owner didn't accept it |
| `pending` | asked; the owner hasn't answered | `txt_consent_pending`, asked again every 5 s while the page is open |
| `partnered` | a partner | by the current stream, and by no line of its own |
| `accepted`, `rejected`, `deferred`, `failed` | an assistant before 3.1.3, which answers a request itself and says so once | `txt_consent_partnership_answer`, in the visit that hears it |

**A no.** The owner's no leaves `none`, as if nobody had asked. So the device remembers that a request is out
(`PartnershipRequestOut`, one mark for each AI assistant and person), and when `pending` has become `none` the page says
once "The owner didn't accept your request. Nothing has changed for you." in `txt_consent_partnership_answer`. The mark goes
when the request is accepted, and when the person chooses another stream themselves. A device that never saw the request
wait can't tell. From 3.1.3 on the AI assistant says it itself:
`last_request: {state: "accepted"|"declined", at}` beside the status, or null for none. It is taken instead of the mark, on
another device too, once for each end; any other state says nothing. The mark is for the older ones.

**An assistant before 3.1.3 goes on working.** It takes the same request, and its four words are still read. One thing
stays wrong there: a request it accepted is said to be `pending` for good (`check_partnership_status` never returns
`accepted`, `partnership.py:150-189` at 3.1.1), so the page says that nobody answered.

**Who else asked is nobody's to read here.** Until 0.8 this section listed the requests waiting on the AI assistant, with
totals and each person's earlier answers (`GET /v1/partnership/pending`, `/metrics`, `/history/{user_id}`), and explained
why it called `POST /v1/partnership/decide` for nobody. 3.1.3 takes the four routes away. The page asks none of them, on
an older assistant either.

**What the section draws** (`ConsentPartnershipSection.kt`, under the stream list): what a partnership covers and how it
ends, in the AI assistant's words (`GET /v1/partnership/options`, any signed-in user: `required_categories[]`,
`optional_categories[]`, `revocation`), and that nobody signs it.

**Reversibility.** The person ends a partnership on this page by choosing another stream, which deletes nothing and starts
no decay, and the line under the revocation says that (`partnership_queue.ending_here`). The decay — identity severed at
once, a 90-day pattern decay, anonymised safety patterns possibly kept (`routes/consent.py:293-297`) — is
`POST /v1/consent/revoke`'s, which this page never sends.

**Tags.** `partnership_section`, `partnership_options`, `partnership_options_revocation`, `partnership_unsigned`,
`txt_consent_covers`, `txt_consent_may_add`.

**Flow.** `testing/flows/drafts/csd-054-partnership.yaml` (floor `unreleased`).

**What is still owed.**
1. **Nothing is signed** — CIRISServer#423. CC 3.3.1 gives the pair two halves, `consent:partnership_grant` from the person
   and `consent:partnership_accept` from the producer; neither is put down today.
2. **Categories are not CC scopes.** `interaction|preference|improvement|research|sharing` (`core.py:34-41`) has no mapping
   to CC 3.3.1's `retain|share|analyze|train|publish`, so they are `x_private:` here.

The three words of 3.1.3 are as its makers told them; no 3.1.3 was at hand to try.

**What this does not guarantee.** English copy is written here; every other
language is machine-translated and MQM-reviewed by a judge of a different
model family, with no native-reviewer pass.
