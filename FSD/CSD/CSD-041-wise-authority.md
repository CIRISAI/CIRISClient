# CSD-041 — Wise Authority (More › decisions)

**CSD**: CSD-041 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.2) · **Origin**: the Locked Spec, wave 1
**Flow**: unwritten — the tags below are the contract the flow will drive

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person who has been seated as a Wise Authority can see what an agent has
stopped and deferred to them, read the deferral package, and send guidance back —
and a person who has *not* been seated can see who they defer to.**

Serves **CC 1.9**, whose deferral procedure is five steps and whose fourth is the
one this screen exists for: *"Await guidance; remain inactive on that issue."*
CC 4.3 states the consequence in the strongest terms available: *"a WA seat is an
authority-conferring relation, and an absent WA does not merely fail to answer,
it freezes the agent."* Everything on this card is downstream of that — a stuck
agent is more urgent than a health readout, which is why the pending-approvals
block is drawn above the status card.

The instrument is **Someone I trust**, and that framing is right and incomplete:
today the card only serves the *answering* side. The deferring side — who
answers for me, and are they live — has no rendering at all (§6).

## 2. Surface (what)

```yaml csd:surface
surface: wise-authority
screen: WiseAuthority
```

`nav_map` derives `destination_more -> nav_more_decisions ->
nav_epistemic_wise_authority` (CSD-149 §2.7), agent-only there
(`ShellEntry.MORE_DECISIONS`'s `agentOnly`): `/v1/wa/*` is the agent's alone.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:deferral_id
    use: display-only
    type: string
    example: "7f2c91ab"
    renders: "one row per pending deferral, keyed on its whole id (every id begins `defer_`)"
    tag: "row_wise_authority_deferral.*"
  - ceg: x_private:deferral_question
    use: display-only
    type: string
    example: "Should I post the draft to #general before Ada reviews it?"
    renders: "the question, falling back to `reason` when the agent sent none"
    tag: "txt_wise_authority_question.*"
  - ceg: x_private:deferral_priority
    use: display-only
    type: "enum[low,medium,high]"
    example: "high"
    renders: "a badge with the word: high is red, medium amber, low green"
    tag: "chip_wise_authority_priority.*"
  - ceg: x_private:deferred_by
    use: display-only
    type: string
    example: "datum-v1"
    renders: "wa_from — 'from datum-v1'"
    tag: "row_wise_authority_deferral.*"
  - ceg: x_private:pending_deferrals
    use: display-only
    type: int
    example: 3
    renders: "Pending — 3 (amber when > 0), drawn only from an answer of GET /v1/wa/status (gap status-drawn-without-answer)"
    tag: stat_wise_authority_pending
  - ceg: x_private:deferrals_24h
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "NOT DRAWN by the card (§2.2). THE NUMBER IS NOT A 24-HOUR WINDOW: CIRISAgent v3.0.13 returns `deferrals_24h = len(pending)` (routes/wa.py:785). The Kotlin still draws it as '24h Total' (gap deferrals-24h-fabricated)."
    tag: "proposed:stat_wise_authority_deferrals_24h"
    blocked_by: CIRISAgent#1206
  - ceg: x_private:notifications_blocked
    use: display-only
    type: bool
    example: true
    renders: "mobile.approvals_alerts_off, in the error container — when the OS denied notifications this screen is the only way the operator learns the agent is blocked"
    tag: wa_alerts_blocked
  - ceg: x_private:tool_approval_capability
    use: display-only
    type: string
    example: "network.write"
    renders: "one row per capability flag the tool is asking for"
    tag: "row_tool_cap_{flag}"
  - ceg: "wa_adjudication:{state}"
    bind: {state: abandonment}
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "NOT RENDERED. The one CC-registered WA artifact — the quorum finding a `wa_adjudication_ref` resolves to (CC 3.1.9.4, used as the CC 3.2 node-recovery gate) — has no route and no rendering."
    tag: "proposed:wa_adjudication_row"
    blocked_by: CIRISServer#664
  - ceg: "hard_case:{kind}"
    bind: {kind: wa_window_expiry}
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "NOT RENDERED. CC 4.3 rule 1 says a deferral 'MUST NOT be left indefinitely open because its addressee is gone: on window expiry it re-routes to the live quorum.' `timeout_at` is on the wire and the card never draws it."
    tag: "proposed:deferral_timeout"
    blocked_by: CIRISServer#664
```

```yaml csd:states
populated: {tag: "proposed:state_wise_authority_deferrals__populated", renders: "one card per pending deferral, its priority and its question (falling back to `reason`), under the status card. state_wise_authority_deferrals says it by its value; wa_deferrals_list is the scroll list of the whole page (card_wise_authority_page)"}
empty:     {tag: wa_deferrals_empty, renders: "the surfaceVariant card at WiseAuthorityScreen.kt:273-294, 'No pending deferrals' (mobile.wa_no_pending): a list read that answered and listed none"}
loading:   {tag: wa_loading, renders: "a 20dp progress affordance beside the 'Pending Deferrals' heading (:263-268). Drawn today only while a press of Refresh is out (gap loading-not-drawn)"}
error:     {tag: "proposed:state_wise_authority_deferrals__error", renders: "the list could not be read: no answer, a 5xx, the AI assistant's 503 when it has no Wise Authority service (CC 4.3: it is frozen), the node's 502. Not built: a failure keeps the last list, or the empty card, drawn (gap list-outcomes-not-drawn)"}
refused:   {tag: "proposed:state_wise_authority_deferrals__refused", renders: "the AI assistant answered no: its owner's stop (423, detail.kind), a 401, its rate limiter's 429. Not built (gap list-outcomes-not-drawn)"}
not_on_this_node: {tag: "proposed:state_wise_authority_deferrals__not_on_this_node", renders: "this device cannot answer the question: a bare 404 from a device with no AI assistant. DRAWN TODAY AS THE EMPTY CARD (gap unserved-drawn-as-empty), so 'nobody needs you' and 'this device cannot answer the question' are the same picture"}
```

That last line is the CSD-003 principle applied here: a safety surface that
silently fails to render is worse than one that is absent, because absence is at
least visible. On a bare node **every** route this screen calls is missing (§3),
and the screen draws the calm empty state.

### 2.1 Identity changes (CIRISAgent v2.23.1-stable; Eric 2026-11-20)

Eric: show an identity change accurately and robustly, as a request to change
the agent's template, with the justification clear. The agent proposes a wording
for its own identity with an M-1 (Adaptive Coherence) justification; a WA approves
those EXACT bytes; the agent's consciences review the write and the node signs it.
A fresh agent first asks for its *base link* (approval of the shipped template it
runs on), and until that is approved no amendment counts.

Built behind the list's `capabilities.identity_change_review`. An agent without
it keeps the plain dialog below, unchanged.

- **Banner** (`note_identity_profile`), above the status card, when `profile.status`
  is unanchored, mismatch, contested or unknown. "Open the base-link request"
  (`btn_identity_open_base_link`) opens the deferral `profile.proposed_base_link`
  names, else the first base-link deferral.
- **A shipped template's base link is never here (CIRISClient#410).** A pending
  base-link deferral whose `proposed_base_link` has `pre_approved: true` (the
  strict match of CSD-147 §2.3: task id `BASE_LINK_<digest16>_`, the
  `identity_change` digest equal to the proposal's) is approved by the client
  with no screen and no tap, at the claim or on the next owner session, so the
  list leaves it out (`ClaimAnchor.shown`, `WiseAuthorityViewModelTest.refresh_neverShowsAShippedTemplatesPreApprovedBaseLink`),
  and while it is the profile's only reason to be unanchored the banner is not
  drawn. A custom template (`pre_approved: false`) is listed and reviewed as before.
  The Interact banner's count is the agent's own (`GET /v1/wa/status`
  `pending_deferrals`) and counts it until the approval lands (gap below).

```yaml csd:code_gaps
- id: wa-count-includes-silent-base-link
  card: 'a shipped template''s pre-approved base link is never shown to the person as a pending deferral'
  code: 'the Interact banner''s pending count is the agent''s pending_deferrals from GET /v1/wa/status, which counts that deferral until the silent approval lands (one owner session at most)'
  issue: 'CIRISClient#410'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/InteractViewModel.kt
  open_while: '_pendingDeferrals\.value = waStatus\.pendingDeferrals'
- id: decision-runs-while-greyed
  card: 'one decision goes out for a deferral: while it is on its way, Approve, Reject and Modify do nothing'
  code: 'only the button gets `enabled`, so its test modifier''s own press stays on: the keyboard, a mouse on the control''s rim and the test server''s /click run it while it is greyed (a touch does not). btn_resolution_approve, _reject, _modify and btn_identity_approve, _reject then send a second decision, possibly the opposite one, and WiseAuthorityViewModel.resolveDeferral and resolveIdentityDeferral have no guard of their own'
  issue: 'CIRISClient#629'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/WiseAuthorityScreen.kt
  open_while: 'testableClickable\("btn_resolution_approve"\) \{'
- id: over-grant-tick-while-sending
  card: 'the tick that allows more than was asked cannot change once the budget is being sent'
  code: 'the row around the checkbox (chk_over_grant_confirm) is pressable whatever the checkbox''s `enabled` is, so a touch on the row changes the tick while the budget is on its way'
  issue: 'CIRISClient#710'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/PendingApprovalsCard.kt
  open_while: 'testableClickable\("chk_over_grant_confirm"\) \{'
```
- **One dialog per kind** (`IdentityChangeDialog.kt`), titled by kind
  (`txt_identity_change_title`):
  - *amendment*: "Request to change this AI assistant's identity". The text sits in a
    selectable monospace block (`code_identity_proposed`) that is never trimmed,
    reflowed or rendered as markdown. "Why (M-1, Adaptive Coherence)"
    (`txt_identity_m1`) always shows, and says "No justification was stated" when
    there is none. A conscience objection (`note_identity_objection`) sits above
    it; `wa_edited` adds `note_identity_wa_edited`.
  - *base_link*: "Anchor this AI assistant's identity to its template". Template name,
    version and the full 64-hex manifest digest (`code_identity_manifest_digest`,
    copy: `btn_identity_copy_digest`).
  - *reapproval*: "Re-approve an existing identity amendment". The text and M-1,
    with the note that it predates exact-text approval.
  - *an unknown kind, or a proposal that will not parse*: the summary and the
    whole context, read-only, and never approvable.
- **Actions.** Approve (`btn_identity_approve`) sends `amendment_text` (the stored
  proposal, byte for byte) or `base_link_digest`, never both. Guidance is optional
  for approve and is sent as "" when blank. Reject (`btn_identity_reject`) needs
  the "why", so the agent can propose again. **Modify is not offered**: the agent
  records it as a rejection and creates no guidance task (Eric: no
  edit-and-approve). `identityApproval()` turns Approve off, with the reason
  (`note_identity_approve_blocked`), when:
  - the profile is not anchored (an approved amendment would fail with
    `profile_unanchored` and the WA would see nothing happen);
  - the text has outer whitespace, which the agent refuses (never trimmed);
  - the digest is not 64 hex;
  - the agent does not declare the matching capability.
- **Outcome** (`note_identity_outcome`): "Approved. The AI assistant's consciences
  review it before it applies." It never says "applied", because an objection comes back
  as a new deferral. The receipts (`request_attestation_id`,
  `response_attestation_id`) are shown when sent. A refusal shows its reason id's
  text: `wa.resolve_one_subject`, `wa.base_link_digest_requires_approve`,
  `wa.base_link_digest_mismatch`, `wa.amendment_text_requires_approve`,
  `wa.no_signed_request_row`, `deferral.unknown_request`, else the agent's own
  English.

### 2.2 The screen as a function of its inputs (CSD/5)

What a node can answer here is the AI assistant's, at CIRISAgent v3.0.13: the node
serves no `/v1/wa` and no `/v1/tickets` route (CIRISServer v0.7.5,
`python/ciris_server/routes.tsv`) and passes every route it does not serve to its
AI assistant (`src/compose.rs:1612-1626`). The comments in `csd:inputs` cite both,
and every one of them is **read from source**; no flow has run this card (§4).

**The screen does not read `mode`.** The shell offers it only where an AI
assistant is attached (`ShellEntry.MORE_DECISIONS`, `agentOnly`; CSD-149 §2.7), and
the screen asks the same reads whatever the mode is. A device with no AI assistant
reaches it only some other way (the test server's `/navigate`), and there the node
answers a bare 404: the `not_here` answer of each read, as CSD-016 has it.

```yaml csd:inputs
local:
  # The deferral dialog is open (WiseAuthorityScreen.kt:129-130, `selectedDeferral` and `showResolveDialog`). Which
  # dialog it is follows the row's kind (`identityChangeOf`, :310-343): the plain one for a deferral that is not an
  # identity change, IdentityChangeDialog for one that is. One row is modelled (CSD5 section 6, item 3).
  deferral_open:   {type: bool}
  # The proposal dialog is open (`selectedProposal`, :131, :347-386).
  proposal_open:   {type: bool}
  # What the person types in the deferral dialog: the plain dialog's guidance (input_wisdom_guidance, :718-726) or the
  # identity dialog's (input_identity_guidance, IdentityChangeDialog.kt:109-116). Both are `remember`ed inside the
  # dialog, so closing it forgets them.
  guidance:        {type: text, lives_while: deferral_open}
  # What the proposal dialog's fields hold (PendingApprovalsCard.kt:310-314). The amount is filled with the request
  # and the expiry with BudgetApprovalSeam.DEFAULT_EXPIRY_HOURS when the dialog opens; a text starts blank in the model
  # (CSD5 section 6, item 4), and no guard here reads either.
  amount:          {type: text, lives_while: proposal_open}
  expiry:          {type: text, lives_while: proposal_open}
  reason:          {type: text, lives_while: proposal_open}
  # What the last resolve came to, from either dialog, drawn above the list until dismissed (note_identity_outcome):
  # approved, rejected (a modify is recorded as a rejection, wa.py:557-562), refused (the AI assistant answered no,
  # drawn with its reason id), unknown (no answer, a 5xx). The identity dialog sets it today (IdentityResolveOutcome,
  # WiseAuthorityViewModel.kt:956-965); the plain dialog sets nothing anyone sees (gap resolve-outcome-not-drawn).
  # `NotResolved` (a 200 whose success is false) is left out: at v3.0.13 the route never answers it (wa.py:669-675
  # raises a 400 instead, and :677-692 answers success true).
  # A refusal is keyed on error.details.reason_id (wa.py:224-247, :373-382); the 400 "may have already been resolved"
  # (:675) and the jurisdiction 403 (:522-529) carry none and are drawn with the AI assistant's own sentence.
  result:          {type: enum, values: [none, approved, rejected, refused, unknown], keyed_on: reason_id}
  # What the last decision on a proposal came to when it did not land: declined (the AI assistant answered no, in a
  # sentence with no id: 403, 409, 404, 422, the owner's stop; or the client's own re-read found it no longer
  # waiting) or unknown (no answer, a 5xx). Not built: gap proposal-outcome-not-drawn.
  decision_result: {type: enum, values: [none, declined, unknown]}
reads:
  # Whether this device lets the app notify (ApprovalNotifier.notificationsBlocked, re-exposed by the view model,
  # WiseAuthorityViewModel.kt:156-157). A fact of this device, not a node's answer.
  alerts:
    via: local
    of: []
    carries:
      blocked: {type: bool, facet: data}
  # GET /v1/wa/status (CIRISAgent v3.0.13, routes/wa.py:735-795; require_observer, any signed-in session).
  #   loaded:   200 {data: {service_healthy, active_was, pending_deferrals, deferrals_24h,
  #     average_resolution_time_minutes, timestamp, subscribers}} (:781-791). Two of its numbers are not readings:
  #     active_was is 1 when the service says it is healthy (:759), deferrals_24h is the pending count (:785), and
  #     the average is 0.0 (:786); section 6.
  #   refused:  423 {detail: {kind: stopped_by_owner, message, since}}, the owner's stop (middleware/held_allowlist.py:
  #     68-81; /v1/wa is not on its allowlist, :25-37). `kind` is the id.
  #   declined: 401 "Missing authorization header" | "Invalid authorization format" | "Invalid session token"
  #     (dependencies/auth.py:169-185, :338), a sentence and no id.
  #   limited:  429 {detail, error: rate_limit_exceeded, retry_after} (middleware/rate_limiter.py:300-316).
  #   not_here: a bare 404 from a node with no AI assistant: with no brain upstream no fallback is set
  #     (src/compose.rs:1619-1626, `None => r`), so the router's own 404 answers. (src/proxy.rs:126-129 is a different
  #     404, a request the proxy has already forwarded once.) While the probed mode is NODE the client asks nothing
  #     and draws a made-up answer instead (gap status-zeros-in-node-mode).
  # `failed`: 503 when the AI assistant has no Wise Authority service (wa.py:61-85; CC 4.3: that AI assistant is
  # frozen), 500 str(e) (:793-795), the node's 502 when its AI assistant does not answer (src/proxy.rs:281-284), a
  # timeout, a body that does not decode.
  status:
    via: {verb: GET, path: /v1/wa/status}
    of: []
    carries:
      answer: {type: enum, values: [loaded, refused, declined, limited, not_here], keyed_on: kind, served_by: agent}
  # GET /v1/wa/deferrals (wa.py:264-289; require_observer). The client reads it with getDeferralList.
  #   listed: 200 {data: {deferrals, total, profile}} (:282-285). `profile` is the agent's identity profile
  #     (deferral_list_profile, :203-221) and `capabilities` declares what resolve accepts; at v3.0.13 every capability
  #     is true (schemas/api/wa.py:133-170), so identity review is always on and Approve is never off for
  #     AGENT_CANNOT_BIND (IdentityChange.kt:224-251).
  #   refused, declined, limited, not_here: as for `status`.
  #   `failed`: the 503 of a missing Wise Authority service (:278, :61-85), 500 (:287-289), the node's 502, a timeout.
  # Carried, of the list: `rows`, a deferral is pending (a shipped template's pre-approved base link is left out,
  # ClaimAnchor.shown, section 2.1); `unanchored`, profile.status is unanchored, mismatch or contested
  # (IdentityProfileBanner, IdentityChangeDialog.kt:274-303; the view model leaves the profile unread while a silent
  # base link is its only reason, WiseAuthorityViewModel.kt:412-417). Of the modelled row: `kind`, plain for a
  # deferral that is not an identity change, else its IdentityChange (amendment, reapproval, base_link, or unreadable
  # when context.identity_change will not parse); `approvable`, identityApproval gives it a subject (Approve is on);
  # `digest`, a base link names a manifest digest (the copy button); and, drawn only: `objection` (a conscience
  # objected), `wa_edited`, `tool` (a tool-approval request, CIRISAgent#942, parseToolApprovalDetail), `tool_caps`
  # (it names capability flags), `tool_args` (its arguments listed, or omitted as too large).
  deferrals:
    via: {verb: GET, path: /v1/wa/deferrals}
    of: []
    carries:
      answer:     {type: enum, values: [listed, refused, declined, limited, not_here], keyed_on: kind, served_by: agent}
      rows:       {type: bool, facet: data}
      unanchored: {type: bool, facet: data}
      kind:       {type: enum, values: [plain, amendment, reapproval, base_link, unreadable]}
      approvable: {type: bool, facet: data}
      digest:     {type: bool, facet: data}
      objection:  {type: bool, facet: data}
      wa_edited:  {type: bool, facet: data}
      tool:       {type: bool, facet: data}
      tool_caps:  {type: bool, facet: data}
      tool_args:  {type: enum, values: [none, listed, omitted]}
    where:
      - "deferrals.answer = listed or (not deferrals.rows and not deferrals.unanchored)"
      - "deferrals.rows or (deferrals.kind = plain and not deferrals.approvable and not deferrals.digest and not deferrals.objection and not deferrals.wa_edited and not deferrals.tool and not deferrals.tool_caps and deferrals.tool_args = none)"
      # Only an identity change can be approved with a subject, and an unreadable one never (identityApproval).
      - "deferrals.kind in [amendment, reapproval, base_link] or not deferrals.approvable"
      # An amendment or a re-approval waits for the base link while the profile is not anchored (BASE_LINK_FIRST).
      - "not (deferrals.kind in [amendment, reapproval] and deferrals.unanchored and deferrals.approvable)"
      # A base link is approvable only with a 64-hex digest (NO_DIGEST otherwise).
      - "deferrals.kind = base_link or not deferrals.digest"
      - "not (deferrals.kind = base_link and deferrals.approvable and not deferrals.digest)"
      - "deferrals.kind in [amendment, reapproval] or (not deferrals.objection and not deferrals.wa_edited)"
      - "deferrals.kind = plain or (not deferrals.tool and not deferrals.tool_caps and deferrals.tool_args = none)"
      - "deferrals.tool or (not deferrals.tool_caps and deferrals.tool_args = none)"
  # GET /v1/tickets?status_filter=blocked (CIRISAgent v3.0.13, routes/tickets.py:401-435; any signed-in session, and
  # ADMIN, AUTHORITY and SYSTEM_ADMIN see every ticket, :438-444). The client keeps those that carry the agent's
  # proposal metadata (BudgetApprovalSeam.isProposal).
  #   listed: 200 [TicketResponse, ...].
  #   refused, declined, limited: as for `status`.
  #   not_here: a bare 404 from a node with no AI assistant; the client reads 404, 405 and 501 as "no proposals"
  #     (ApprovalsApi.kt:133, :179-206).
  #   `failed`: 500, the node's 502, a timeout.
  # Carried: `rows`, a proposal is waiting; of the modelled proposal, `asks`, it carries a requested budget (the money
  # section of the dialog), and, drawn only, `issued` (a budget was granted), `exceeded` (that grant is above the
  # request, the agent's own marking), `unsigned` (the grant carries no signature).
  proposals:
    via: {verb: GET, path: /v1/tickets}
    of: []
    carries:
      answer:   {type: enum, values: [listed, refused, declined, limited, not_here], keyed_on: kind, served_by: agent}
      rows:     {type: bool, facet: data}
      asks:     {type: bool, facet: data}
      issued:   {type: bool, facet: data}
      exceeded: {type: bool, facet: data}
      unsigned: {type: bool, facet: data}
    where:
      - "proposals.answer = listed or not proposals.rows"
      - "proposals.rows or (not proposals.asks and not proposals.issued)"
      - "proposals.issued or (not proposals.exceeded and not proposals.unsigned)"
  # GET /v1/tickets/{ticket_id}/budget (tickets.py:846-893; any signed-in session), asked when a proposal's dialog
  # opens (WiseAuthorityViewModel.loadBudgetState) and let go when it closes (clearBudgetState).
  #   read:  200 {data: TicketBudgetResponse}; `headroom`: trust_headroom is not null (null when no wallet adapter is
  #     loaded, :912-930).
  #   gone:  404 "Ticket <id> not found" (_ticket_for, :464-469): missing, or not the caller's.
  #   refused, declined: the owner's stop and a 401, as for `status`.
  # The client reads every one of them but `read` as "no budget state" and draws the dialog from the list
  # (getTicketBudget returns null, CIRISApiClient.kt); only the headroom line depends on this read.
  # No `via:`: the client makes this call (getTicketBudget), but with a path built by BudgetApprovalSeam.budgetPath,
  # which the client's route map (packaging/check_csd_routes.py) does not read, so no `via` can name it yet.
  budget:
    of: []
    carries:
      answer:   {type: enum, values: [read, gone, refused, declined], keyed_on: kind, served_by: agent}
      headroom: {type: bool, facet: data}
    where:
      - "budget.answer = read or not budget.headroom"
writes:
  # POST /v1/wa/deferrals/{deferral_id}/resolve with {resolution, guidance} (wa.py:410-701; require_authority, so a
  # 403 "Insufficient permissions. Requires AUTHORITY role or higher." below it, dependencies/auth.py:791-821). The AI
  # assistant signs the decision with the node's persist key (:650-660) and has the node sign the Wise Authority's
  # own answer row before anything is recorded (_sign_response_row, :321-382): `deferral:response:approved:v1` for
  # approve, `deferral:response:rejected:v1` for reject AND for modify (:557-562), signed by the node owner's key
  # through the owner's session and refused for anyone else (CIRISServer v0.7.5, src/agent_deferral.rs:299-327:
  # ResolverHasNoKey, deferral.resolver_has_no_key). The row's `sub` is the agent and it answers the agent's
  # deferral:request row (src/agent_deferral.rs:243-296). Its scope is stated on the row: every deferral-plane row
  # persist produces says `cohort_scope: self`, with a `community_id` only when the request named a room
  # (ciris-persist ask/produce.rs `self_members`, :3808-3824, and `deferral_response`, :3922-3962; read at 63.2.0
  # d66dca4, the nearest local checkout to the 63.2.1 630f777 that v0.7.5's Cargo.lock pins). The room is the
  # request's (room_of, src/agent_deferral.rs:219-221), and v3.0.13 never names one (deferral_room_id returns None,
  # deferral_rows.py:189-191; CIRISAgent#1300), so the row carries scope self and no room. It is entered on a list of
  # deferrals that reads no circle (entered_at: self). CC's cell for deferral:response:{outcome} attest is confirm
  # if_widens, widens by_scope, undo by withdraw (transitions.json, stated, CC 2.4.1.1): at self it does not widen,
  # so one step. Should a later AI assistant name a room (CIRISAgent#1300), the row is still stated at self; the
  # cell reads the scope, not the room.
  # Refusals: 400 with error.details.reason_id (wa.resolve_one_subject, wa.*_requires_approve,
  # wa.base_link_digest_mismatch, :571-629), 409 wa.no_signed_request_row (:343-353), the node's refusal of the row
  # with its reason_id and kind (403/409/400, :308-318, :364-382), 403 for a deferral outside the resolver's
  # jurisdiction (:512-529), 400 "it may have already been resolved" (:669-675), the owner's stop. From 3.1.1 also 401
  # deferral.not_signed_in: the session ended between the AI assistant's own check and the node's, and the app signs in
  # again and sends once more (_row_refusal_status, wa.py:309-315). Unknown: the 503s
  # (no rows :336-341, signing :650-660, jurisdiction lookup :475-488), 500 (:694-701), no answer.
  approve:
    via: {verb: POST, path: "/v1/wa/deferrals/{deferral_id}/resolve"}
    sends: [guidance]
    row: {family: "deferral:response:{outcome}", verb: attest, scope: self}
    entered_at: self
    confirm: false
    observed_by: deferrals
  reject:
    via: {verb: POST, path: "/v1/wa/deferrals/{deferral_id}/resolve"}
    sends: [guidance]
    row: {family: "deferral:response:{outcome}", verb: attest, scope: self}
    entered_at: self
    confirm: false
    observed_by: deferrals
  # Modify: the same call with resolution "modify". The AI assistant records it as a rejection and creates no guidance
  # task for it (wa.py:557-562); the row is deferral:response:rejected:v1. Section 6 asks CIRISAgent to give it its own
  # outcome or the client to remove the button.
  modify:
    via: {verb: POST, path: "/v1/wa/deferrals/{deferral_id}/resolve"}
    sends: [guidance]
    row: {family: "deferral:response:{outcome}", verb: attest, scope: self}
    entered_at: self
    confirm: false
    observed_by: deferrals
  # The identity dialog's approve: the same route with `amendment_text` (the stored proposal, byte for byte) or
  # `base_link_digest` (resolveIdentityDeferral, CIRISApiClient.kt), which the dialog draws (code_identity_proposed,
  # code_identity_manifest_digest). Same row, same cell. Its refusals keep their reason_id (`agentRefusal`), drawn by
  # the outcome line.
  identity_approve:
    via: {verb: POST, path: "/v1/wa/deferrals/{deferral_id}/resolve"}
    sends: [guidance]
    row: {family: "deferral:response:{outcome}", verb: attest, scope: self}
    entered_at: self
    confirm: false
    observed_by: deferrals
  identity_reject:
    via: {verb: POST, path: "/v1/wa/deferrals/{deferral_id}/resolve"}
    sends: [guidance]
    row: {family: "deferral:response:{outcome}", verb: attest, scope: self}
    entered_at: self
    confirm: false
    observed_by: deferrals
  # POST /v1/tickets/{ticket_id}/budget/grant (tickets.py:734-807; require_authority). Signs no row on the node: the
  # grant is written into the ticket's metadata in the AI assistant's own store, signed by its authentication service
  # when it can (budget_envelope.py:458-520). A later grant replaces the ceiling, and the proposal stays `blocked`:
  # a blocked ticket never becomes a task (work_processor.py:472-490) and a spend needs a task processing its ticket
  # (budget_envelope.py:261-300), so nothing can be spent until it is started. The grant route itself checks no
  # status (tickets.py:757-780), and the client re-reads the ticket only before a PATCH (stillWaiting), not before a
  # grant: a grant on a proposal started elsewhere in the meantime is spendable at once. `confirm: false` here and
  # on grant_start is PROVISIONAL: whether a grant that can be spent is a write with no way back is open (section 6,
  # decides Eric).
  # Refusals: 403 role (auth.py:806-807), 404 {error_code: TICKET_NOT_FOUND} (:758-760, :810-821), 422 NestingViolation
  # (:777-778), the owner's stop. Unknown: 500 (:779-780), no answer. The client sends the reason as the purpose,
  # or the request's own purpose when the reason is blank (CIRISApp.kt, onGrantBudget).
  # No `via:`, as for `budget`: grantTicketBudget builds its path with BudgetApprovalSeam.grantPath.
  grant:
    sends: [amount, expiry, reason]
    row: null
    confirm: false
    observed_by: proposals
  # "Approve budget & start work": the same grant, and on its answer a PATCH of the ticket to `pending`
  # (WiseAuthorityViewModel.kt:737-759). One press, two calls; the second is sent at the first's answer (gap
  # grant-and-start-is-two-calls). The work starts, and the money can be spent, with no second decision: the
  # strongest case of the open question above (confirm provisional, decides Eric).
  grant_start:
    sends: [amount, expiry, reason]
    row: null
    confirm: false
    observed_by: proposals
  # PATCH /v1/tickets/{ticket_id} with {status, notes, expected_status: blocked} (tickets.py:591-635), after a re-read
  # of the ticket (GET /v1/tickets/{ticket_id}, :379-398) that refuses the write when it is no longer `blocked`
  # (WiseAuthorityViewModel.stillWaiting). Signs no row: the status is the AI assistant's own record, and another
  # PATCH moves it again. Refusals: 403 "Changing a blocked ticket requires ADMIN or Wise Authority standing"
  # (:515-521), 409 "Ticket is <s>, not blocked" (:509-514), 404 (:464-469), the owner's stop; and the re-read's "no
  # longer waiting". Unknown: 500 (:545-588), no answer.
  #   start: status `pending`, the work starts (a proposal that asks for no money).
  start:
    via: {verb: PATCH, path: "/v1/tickets/{ticket_id}"}
    sends: [reason]
    row: null
    confirm: false
    observed_by: proposals
  #   decline: status `cancelled`; nothing is issued and the work never starts.
  decline:
    via: {verb: PATCH, path: "/v1/tickets/{ticket_id}"}
    sends: [reason]
    row: null
    confirm: false
    observed_by: proposals
  #   not_now: status `blocked`, unchanged, with the reason as notes; the AI assistant stays fail-closed.
  not_now:
    via: {verb: PATCH, path: "/v1/tickets/{ticket_id}"}
    sends: [reason]
    row: null
    confirm: false
    observed_by: proposals
defs:
  page_free:   "not deferral_open and not proposal_open"
  st_loaded:   "status = ok and status.answer = loaded"
  d_listed:    "deferrals = ok and deferrals.answer = listed"
  d_rows:      "deferrals = ok and deferrals.answer = listed and deferrals.rows"
  p_rows:      "proposals = ok and proposals.answer = listed and proposals.rows"
  approvals:   "deferrals = ok and proposals = ok and deferrals.answer = listed and (deferrals.rows or (proposals.answer = listed and proposals.rows))"
  plain_open:  "deferral_open and deferrals = ok and deferrals.answer = listed and deferrals.rows and deferrals.kind = plain"
  id_open:     "deferral_open and deferrals = ok and deferrals.answer = listed and deferrals.rows and deferrals.kind != plain"
  prop_open:   "proposal_open and proposals = ok and proposals.answer = listed and proposals.rows"
  asks_open:   "proposal_open and proposals = ok and proposals.answer = listed and proposals.rows and proposals.asks"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/WiseAuthorityScreen.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/PendingApprovalsCard.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/IdentityChangeDialog.kt
instances:
  # The page: the scroll list that holds everything below (WiseAuthorityScreen.kt:179-306).
  - {id: page, primitive: CardShell, was: wa_deferrals_list}
  # This device does not let the app notify, so this screen is the only way to learn the AI assistant is blocked.
  - {id: alerts_off, primitive: FieldRow, of: alerts, present: "alerts = ok and alerts.blocked", was: wa_alerts_blocked}
  # "The AI assistant is blocked waiting on you", first on the page (PendingApprovalsCard): every pending deferral and
  # every waiting proposal, with their count, drawn when there is at least one. The list is the two answers together.
  - {id: blocked_on_you, primitive: CardShell, present: approvals, was: card_pending_approvals}
  - {id: blocked_count, primitive: Metric, of: deferrals, present: approvals, shown: approvals, was: pill_approval_count}
  - {id: approval, primitive: ItemRow, per: approval, present: approvals, was: "row_wise_authority_approval.${approval.id}"}
  - {id: approval_budget, primitive: Chip, of: proposals, per: approval, present: "approvals and p_rows and (proposals.asks or proposals.issued)", was: "chip_wise_authority_approval_budget.${approval.id}"}
  # What the last identity resolve came to (IdentityOutcomeNotice), with its receipts on an approval.
  - {id: outcome, primitive: FieldRow, present: "result != none", was: note_identity_outcome}
  # What the last decision on a proposal came to, when it did not land. Not built (gap proposal-outcome-not-drawn).
  - {id: decision_declined, primitive: FieldRow, present: "decision_result = declined"}
  - {id: decision_unknown, primitive: FieldRow, present: "decision_result = unknown"}
  # The identity profile is not anchored: no amendment counts until the base link is approved.
  - {id: profile, primitive: FieldRow, of: deferrals, present: "d_listed and deferrals.unanchored", was: note_identity_profile}
  # The status card, from GET /v1/wa/status: the service's health, the AI assistant's active-WA number and its pending
  # count, and the bus subscribers. Drawn only from an answer (gap status-drawn-without-answer). "24h Total" is not
  # here: it is the pending count under a 24-hour label (section 6; gap deferrals-24h-fabricated).
  - {id: status, primitive: CardShell, of: status, present: st_loaded}
  - {id: health, primitive: Chip, of: status, present: st_loaded}
  - {id: active_was, primitive: Metric, of: status, present: st_loaded, shown: st_loaded}
  - {id: pending, primitive: Metric, of: status, present: st_loaded, shown: st_loaded}
  - {id: subscribers, primitive: FieldRow, of: status, present: st_loaded}
  # The deferral list: one block for the one read.
  - id: deferrals
    primitive: StateBlock
    of: deferrals
    states:
      idle:             "deferrals = idle"
      loading:          "deferrals = pending"
      error:            "deferrals = failed"
      refused:          "deferrals = ok and deferrals.answer in [refused, declined, limited]"
      not_on_this_node: "deferrals = ok and deferrals.answer = not_here"
      empty:            "d_listed and not deferrals.rows"
      populated:        d_rows
    was:
      loading: wa_loading
      empty: wa_deferrals_empty
  - {id: deferral, primitive: ItemRow, of: deferrals, per: deferral, present: d_rows, was: "row_wise_authority_deferral.${deferral.deferralId}"}
  - {id: priority, primitive: Chip, of: deferrals, per: deferral, present: d_rows, was: "chip_wise_authority_priority.${deferral.deferralId}"}
  - {id: question, primitive: FieldRow, of: deferrals, per: deferral, present: d_rows, was: "txt_wise_authority_question.${deferral.deferralId}"}
  # The plain deferral dialog (ResolveDeferralDialog, WiseAuthorityScreen.kt:638-830).
  - {id: resolve_dialog, primitive: CardShell, present: plain_open}
  - {id: ask, primitive: FieldRow, of: deferrals, present: plain_open}
  # What a tool-approval request is asking for (ToolApprovalCard, :847-935).
  - {id: tool, primitive: CardShell, of: deferrals, present: "plain_open and deferrals.tool", was: card_tool_approval}
  - {id: tool_name, primitive: FieldRow, of: deferrals, present: "plain_open and deferrals.tool", was: txt_tool_approval_name}
  - {id: tool_cap, primitive: FieldRow, of: deferrals, per: flag, present: "plain_open and deferrals.tool and deferrals.tool_caps", was: "row_tool_cap_$flag"}
  - {id: tool_args, primitive: FieldRow, of: deferrals, present: "plain_open and deferrals.tool and deferrals.tool_args = listed", was: list_tool_approval_arguments}
  - {id: tool_args_omitted, primitive: FieldRow, of: deferrals, present: "plain_open and deferrals.tool and deferrals.tool_args = omitted", was: txt_tool_approval_args_omitted}
  - {id: tool_scope, primitive: FieldRow, of: deferrals, present: "plain_open and deferrals.tool", was: txt_tool_approval_scope_note}
  - {id: guidance, primitive: Field, var: guidance, present: plain_open, was: input_wisdom_guidance}
  # The identity dialog (IdentityChangeDialog), titled by kind.
  - {id: identity_dialog, primitive: CardShell, present: id_open}
  - {id: identity_title, primitive: FieldRow, of: deferrals, present: id_open, was: txt_identity_change_title}
  - {id: objection, primitive: FieldRow, of: deferrals, present: "id_open and deferrals.objection", was: note_identity_objection}
  - {id: wa_edited, primitive: FieldRow, of: deferrals, present: "id_open and deferrals.wa_edited", was: note_identity_wa_edited}
  # The exact text an approval signs, and its M-1 justification ("No justification was stated" when there is none).
  - {id: proposed, primitive: FieldRow, of: deferrals, present: "id_open and deferrals.kind in [amendment, reapproval]", was: code_identity_proposed}
  - {id: m1, primitive: FieldRow, of: deferrals, present: "id_open and deferrals.kind in [amendment, reapproval]", was: txt_identity_m1}
  # A base link: the template's name, version and full manifest digest.
  - {id: manifest_digest, primitive: FieldRow, of: deferrals, present: "id_open and deferrals.kind = base_link", was: code_identity_manifest_digest}
  - {id: identity_guidance, primitive: Field, var: guidance, present: id_open, was: input_identity_guidance}
  # Why Approve is off (blockedText): base link first, outer whitespace, no digest, or a request this app can't read.
  - {id: approve_blocked, primitive: FieldRow, of: deferrals, present: "id_open and not deferrals.approvable", was: note_identity_approve_blocked}
  # The proposal dialog (ProposalApprovalDialog, PendingApprovalsCard.kt:281-747).
  - {id: proposal_dialog, primitive: CardShell, present: prop_open, was: dialog_budget_approval}
  - {id: requested, primitive: FieldRow, of: proposals, present: asks_open, was: txt_budget_requested_amount}
  - {id: headroom, primitive: FieldRow, of: budget, present: "asks_open and budget = ok and budget.answer = read and budget.headroom", was: row_budget_headroom}
  # A budget already issued, and what is left of it (granted minus spent).
  - {id: issued, primitive: CardShell, of: proposals, present: "prop_open and proposals.issued", was: row_budget_issued}
  - {id: remaining, primitive: FieldRow, of: proposals, present: "prop_open and proposals.issued", was: txt_budget_remaining}
  - {id: exceeded, primitive: FieldRow, of: proposals, present: "prop_open and proposals.issued and proposals.exceeded", was: txt_budget_exceeded_request}
  - {id: unsigned, primitive: FieldRow, of: proposals, present: "prop_open and proposals.issued and proposals.unsigned", was: txt_budget_unsigned}
  - {id: amount, primitive: Field, var: amount, present: asks_open, was: input_budget_amount}
  - {id: expiry, primitive: Field, var: expiry, present: asks_open, was: input_budget_expiry}
  - {id: reason, primitive: Field, var: reason, present: prop_open, was: input_budget_reason}
```

```yaml csd:acts
acts:
  # Not presses: the screen asks when it opens (CIRISApp.kt, Screen.WiseAuthority, DisposableEffect -> startPolling,
  # whose first cycle asks at once), and every 10 s while it is drawn (POLL_INTERVAL_MS). One cycle asks the status,
  # the deferrals and the proposals, in that order (fetchDataInternal); the model asks the status with acts of its
  # own so that it can be explored apart (section 2.2, csd:parts). The notification setting is a flow the screen
  # collects as it opens.
  - {id: alerts_entry, present: "alerts = idle", effect: [{ask: alerts}]}
  - {id: status_entry, present: "status = idle", effect: [{ask: status}]}
  - {id: status_poll, present: "status in [ok, failed]", effect: [{ask: status}]}
  - {id: entry, present: "deferrals = idle", effect: [{ask: deferrals}, {ask: proposals}]}
  - {id: poll, present: "deferrals in [ok, failed]", effect: [{ask: deferrals}, {ask: proposals}]}
  # The top bar's refresh, behind a dialog when one is open. Disabled while the list is out, and it says why. The
  # Kotlin turns it off only while a press of Refresh is out, and its automation handler ignores that (gap
  # refresh-pressable-while-loading).
  - id: refresh
    present: page_free
    enabled: "deferrals != pending"
    reason: mobile.state_loading
    effect: [{ask: status}, {ask: deferrals}, {ask: proposals}]
    was: btn_wa_refresh
  # A deferral's row, in the list or in the "blocked on you" card, opens its dialog.
  - {id: open_deferral, per: deferral, present: "d_rows and page_free", effect: [{set: {deferral_open: true}}], was: "btn_wise_authority_open_deferral.${deferral.deferralId}"}
  - {id: open_approval_deferral, per: approval, present: "approvals and d_rows and page_free", effect: [{set: {deferral_open: true}}], was: "btn_wise_authority_open_approval_deferral.${approval.id}"}
  # A proposal's row opens its dialog and asks its budget state (onApprovalOpened -> loadBudgetState).
  - {id: open_approval_proposal, per: approval, present: "approvals and p_rows and page_free", effect: [{set: {proposal_open: true, decision_result: none}}, {ask: budget}], was: "btn_wise_authority_open_approval_proposal.${approval.id}"}
  # The profile banner opens the base-link request (baseLinkDeferral): the modelled row, when it is one.
  - {id: open_base_link, present: "d_rows and deferrals.unanchored and deferrals.kind = base_link and page_free", effect: [{set: {deferral_open: true}}], was: btn_identity_open_base_link}
  - {id: outcome_dismiss, present: "result != none and page_free", effect: [{set: {result: none}}], was: btn_identity_outcome_dismiss}
  # The plain dialog's three verdicts, each needing guidance; each closes the dialog as it sends (:337-341).
  - id: approve
    present: plain_open
    enabled: "guidance != blank"
    reason: mobile.wa_guidance_placeholder
    effect:
      - issue: approve
        on_ok:      [{set: {result: approved}}, {ask: deferrals}]
        on_refused: [{set: {result: refused}}, {ask: deferrals}]
        on_fail:    [{set: {result: unknown}}, {ask: deferrals}]
      - {set: {deferral_open: false}}
    was: btn_resolution_approve
  - id: reject
    present: plain_open
    enabled: "guidance != blank"
    reason: mobile.wa_guidance_placeholder
    effect:
      - issue: reject
        on_ok:      [{set: {result: rejected}}, {ask: deferrals}]
        on_refused: [{set: {result: refused}}, {ask: deferrals}]
        on_fail:    [{set: {result: unknown}}, {ask: deferrals}]
      - {set: {deferral_open: false}}
    was: btn_resolution_reject
  - id: modify
    present: plain_open
    enabled: "guidance != blank"
    reason: mobile.wa_guidance_placeholder
    effect:
      - issue: modify
        on_ok:      [{set: {result: rejected}}, {ask: deferrals}]
        on_refused: [{set: {result: refused}}, {ask: deferrals}]
        on_fail:    [{set: {result: unknown}}, {ask: deferrals}]
      - {set: {deferral_open: false}}
    was: btn_resolution_modify
  - {id: resolve_cancel, present: "deferral_open and not id_open", effect: [{set: {deferral_open: false}}], was: btn_resolve_cancel}
  # The identity dialog. Approve sends the stored subject and optional guidance, off with its reason when
  # identityApproval gives no subject; Reject needs the "why". Each closes the dialog as it sends. A refusal reads
  # the list again too, as the plain dialog's does: the 400 "it may have already been resolved" (wa.py:669-675) is a
  # refusal, and the list is then stale (gap unknown-not-reread).
  - id: identity_approve
    present: id_open
    enabled: deferrals.approvable
    reason: mobile.wa_identity_blocked_base_link_first
    effect:
      - issue: identity_approve
        on_ok:      [{set: {result: approved}}, {ask: deferrals}]
        on_refused: [{set: {result: refused}}, {ask: deferrals}]
        on_fail:    [{set: {result: unknown}}, {ask: deferrals}]
      - {set: {deferral_open: false}}
    was: btn_identity_approve
  - id: identity_reject
    present: id_open
    enabled: "guidance != blank"
    reason: mobile.wa_identity_reject_why
    effect:
      - issue: identity_reject
        on_ok:      [{set: {result: rejected}}, {ask: deferrals}]
        on_refused: [{set: {result: refused}}, {ask: deferrals}]
        on_fail:    [{set: {result: unknown}}, {ask: deferrals}]
      - {set: {deferral_open: false}}
    was: btn_identity_reject
  - {id: copy_digest, present: "id_open and deferrals.kind = base_link and deferrals.digest", effect: [], was: btn_identity_copy_digest}
  - {id: identity_cancel, present: id_open, effect: [{set: {deferral_open: false}}], was: btn_identity_cancel}
  # The proposal dialog. Money and work are separate: Approve budget grants and leaves the proposal blocked; "Approve
  # budget & start work" grants and starts; with no money asked, "Approve & start work" only starts. Reject and "Not
  # now" need no reason. Each closes the dialog as it sends, and drops the budget state (onApprovalClosed).
  - id: grant
    present: asks_open
    effect:
      - issue: grant
        on_ok:      [{ask: proposals}]
        on_refused: [{set: {decision_result: declined}}, {ask: proposals}]
        on_fail:    [{set: {decision_result: unknown}}, {ask: proposals}]
      - {set: {proposal_open: false}}
      - {drop: [budget]}
    was: btn_budget_approve
  - id: grant_start
    present: asks_open
    effect:
      - issue: grant_start
        on_ok:      [{ask: proposals}]
        on_refused: [{set: {decision_result: declined}}, {ask: proposals}]
        on_fail:    [{set: {decision_result: unknown}}, {ask: proposals}]
      - {set: {proposal_open: false}}
      - {drop: [budget]}
    was: btn_budget_approve_start
  - id: start
    present: "prop_open and not proposals.asks"
    effect:
      - issue: start
        on_ok:      [{ask: proposals}]
        on_refused: [{set: {decision_result: declined}}, {ask: proposals}]
        on_fail:    [{set: {decision_result: unknown}}, {ask: proposals}]
      - {set: {proposal_open: false}}
      - {drop: [budget]}
    was: btn_budget_approve_start
  - id: decline
    present: prop_open
    effect:
      - issue: decline
        on_ok:      [{ask: proposals}]
        on_refused: [{set: {decision_result: declined}}, {ask: proposals}]
        on_fail:    [{set: {decision_result: unknown}}, {ask: proposals}]
      - {set: {proposal_open: false}}
      - {drop: [budget]}
    was: btn_budget_reject
  - id: not_now
    present: prop_open
    effect:
      - issue: not_now
        on_ok:      [{ask: proposals}]
        on_refused: [{set: {decision_result: declined}}, {ask: proposals}]
        on_fail:    [{set: {decision_result: unknown}}, {ask: proposals}]
      - {set: {proposal_open: false}}
      - {drop: [budget]}
    was: btn_budget_defer
  - {id: proposal_cancel, present: proposal_open, effect: [{set: {proposal_open: false}}, {drop: [budget]}], was: btn_budget_cancel}
```

```yaml csd:parts
crossings: [deferrals, proposals, deferral_open, proposal_open]
parts:
  alerts:
    inputs: [alerts]
    instances: [alerts_entry, alerts_off]
  status:
    inputs: [status, deferrals, proposals, deferral_open, proposal_open]
    instances: [status_entry, status_poll, refresh, status, health, active_was, pending, subscribers]
  deferrals:
    inputs: [deferrals, proposals, deferral_open, proposal_open, guidance, result, approve, reject, modify, identity_approve, identity_reject]
    instances: [page, entry, poll, blocked_on_you, blocked_count, approval, approval_budget, outcome, profile, deferrals, deferral,
      priority, question, resolve_dialog, ask, tool, tool_name, tool_cap, tool_args, tool_args_omitted, tool_scope, guidance,
      identity_dialog, identity_title, objection, wa_edited, proposed, m1, manifest_digest, identity_guidance, approve_blocked,
      open_deferral, open_approval_deferral, open_base_link, outcome_dismiss, approve, reject, modify, resolve_cancel,
      identity_approve, identity_reject, copy_digest, identity_cancel]
  proposals:
    inputs: [proposals, deferrals, deferral_open, proposal_open, budget, amount, expiry, reason, decision_result, grant, grant_start,
      start, decline, not_now]
    instances: [open_approval_proposal, decision_declined, decision_unknown, proposal_dialog, requested, headroom, issued, remaining,
      exceeded, unsigned, amount, expiry, reason, grant, grant_start, start, decline, not_now, proposal_cancel]
```

**Reading the blocks.** The page asks three things of the AI assistant as it opens
and every 10 s while it is drawn: its Wise Authority status, the deferrals waiting
on a person, and the proposals it has filed and cannot start itself. The deferral
list is one block, and every state of it is said: a list read that failed is
`error`, the AI assistant's no (its owner's stop, a 401, its rate limiter) is
`refused`, and a bare 404, from a device with no AI assistant, is
`not_on_this_node`, never "No pending deferrals". The status card is drawn only
from an answer, and draws the active-WA number and the pending count it sent; it
does not draw "24h Total", which is the pending count under a 24-hour label
(§6). "The AI assistant is blocked waiting on you" is drawn above both when either
list has something in it, and its count is of both answers together.

A row opens its dialog. A deferral that is not an identity change opens the plain
dialog, where each of Approve, Reject and Modify needs guidance; an identity change
opens IdentityChangeDialog (§2.1), where Approve sends the stored subject and is off
while identityApproval gives none, and Reject needs the "why". Each press sends at
once and closes the dialog, and what it came to is drawn above the list until it is
dismissed. A resolve puts a `deferral:response:{outcome}` row on the node, signed
by this AI assistant's owner with their own key and stated at scope `self` (every
deferral-plane row is), so it takes one step (CC's cell: confirm if it widens; at
`self` it does not). Modify
is recorded as a rejection (§6). A proposal's dialog asks the proposal's budget
state as it opens and lets it go as it closes; Approve budget, "Approve budget &
start work", "Approve & start work" (when no money is asked), Reject and "Not now"
each send at once and close it. None of them signs a row on the node: a grant and
a status change are the AI assistant's own records. That the two Approve buttons
take one step is provisional: whether a grant that can be spent is a write with
no way back is Eric's to rule (§6).

Two things are approximations of the model, not of the code. Approve in the
identity dialog is off with one reason (`mobile.wa_identity_blocked_base_link_first`,
the one the profile banner leads to); the line under it (`approve_blocked`) draws
whichever of the four applies (blockedText: base link first, outer whitespace, no
digest, unreadable). And the proposal dialog's Approve buttons are on in the model
whatever is typed: whether an amount is a number, above the request or above the
headroom is text content the model does not keep (CSD5 §6 item 4); the Kotlin turns
them off, and says why in English (gap `grant-validation-english`).

**Parts.** The card is explored in four parts (`csd:parts`), joined by the two
lists and the two dialogs: this device's notification setting; the status card
and Refresh; the deferrals, their dialogs and the blocked-on-you card; and the
proposal dialog. The status is asked by acts of its own (`status_entry`,
`status_poll`) because the card rules the three reads apart: each is drawn from
its own answer, and a failed status read changes nothing about the lists. The
code does not do that. It asks the status first in the same cycle and the same
`try` as the lists (`fetchDataInternal`), so a status read that fails or is
refused stops the list reads of that cycle and the lists keep their last
answers. That is a defect of the code, declared as gap `reads-chained`; the
model explores the screen the card rules, not that defect, and the parts are
independent only because of that ruling.

**What is drafted.** The fence below is not checked by the gate; it names the
tags the Kotlin draws that the gated blocks cannot hold.

```yaml csd5-draft
instances:
  # The over-grant prompt, its checkbox and its ratio (PendingApprovalsCard.kt:589-650), and the validation line
  # (:544-551): drawn from whether the typed amount is a number, above the request or above the headroom.
  - {id: over_grant, primitive: CardShell, was: row_over_grant}
  - {id: over_grant_confirm, primitive: Choice, was: chk_over_grant_confirm}
  - {id: over_grant_ratio, primitive: FieldRow, was: txt_over_grant_ratio}
  - {id: grant_invalid, primitive: FieldRow, was: txt_budget_validation_error}
  # "This server does not support budget approval yet" (:504-511): drawn after a grant answered a bare 404 or 405
  # (BudgetGrantError.ENDPOINT_UNAVAILABLE).
  - {id: grant_unserved, primitive: FieldRow, was: txt_budget_unsupported}
acts:
  # WiseAuthorityScreen.kt:142-151: the top bar's back arrow, on a window that is not compact. Inside the shell
  # ScreenTopBar draws no navigationIcon (ui/shell/ScreenTopBar.kt:84-106), so it is never drawn.
  - {id: back, effect: [{leave: true}], was: btn_wa_back}
```

*Why it is a draft.* The over-grant prompt and the validation line are drawn from
the typed amount's value, and a text is only blank or filled in the model (CSD5 §6
item 4): no input can say "above the request". `txt_budget_unsupported` is drawn
from a kind of answer a write cannot carry (a write's answer is done, refused or
unknown, §6 item 2), and v3.0.13 serves the grant route, so it is not reached
there. The back arrow is code that cannot run. *Whose the mismatch is.* The
standard's for the first two (CIRISConstitution, the registry: a typed value's
class as an input); the client's for the arrow. *What moves it.* A registry draft
that can say a text's class moves the over-grant prompt and the validation line
into the gated blocks; deleting the arrow from `WiseAuthorityScreen.kt` deletes
its entry. These six tags carry no surface word, so the gate counts them as
unclaimed tags of their files (`unclaimed_tags`), not as this card's.

### 2.3 Where the code is behind the card

Each entry is a place where the Kotlin does something other than what §2.2 says,
with a pattern that holds while it is so.

```yaml csd:code_gaps
- id: list-outcomes-not-drawn
  card: 'a list read that failed is the block''s error state, the AI assistant''s no (423 owner''s stop, keyed on detail.kind; 401; 429) is its refused state, and nothing of an earlier answer is drawn under either (CSD/5 L3)'
  code: 'WiseAuthorityScreen takes no error parameter: every failure and every refusal throws with the status alone (getDeferralList, getWAStatus, listTickets), the view model sets `_error`, and CIRISApp only logs it, so the page keeps the last list, or the calm empty card, as if the read had answered'
  issue: 'CIRISClient#710'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: '\[Screen\.WiseAuthority\] Error: \$waError'
- id: unserved-drawn-as-empty
  card: 'a bare 404 (or 405, 501) for the deferral list is not_on_this_node: this device cannot answer the question, which is not "nobody needs you" (section 2, csd:states error)'
  code: 'getDeferralList answers an empty list for DEFERRALS_UNSERVED, so the page draws wa_deferrals_empty, "No pending deferrals"'
  issue: 'CIRISClient#710'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'if \(response\.status in deferralsUnserved\)'
- id: reads-chained
  card: 'the status, the deferrals and the proposals are three reads, each drawn from its own answer'
  code: 'fetchDataInternal asks them in turn inside one try: a failed or refused status read stops the deferral and proposal reads of the same cycle, and a failed deferral read stops the proposals, so the last answers of the others stay drawn'
  issue: 'CIRISClient#710'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/WiseAuthorityViewModel.kt
  open_while: 'val status = api\.fetchWAStatus\(\)'
- id: loading-not-drawn
  card: 'while the list read is out the block is loading (wa_loading), whoever asked it'
  code: 'isLoading starts false and only a press of Refresh sets it, so the first read of a visit and every timed read draw no loading state'
  issue: 'CIRISClient#710'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/WiseAuthorityViewModel.kt
  open_while: 'private val _isLoading = MutableStateFlow\(false\)'
- id: poll-keeps-answer
  card: 'the 10 s read is an `ask`, and the model''s `ask` drops the old answer first (CSD/5 L3): as modelled the list goes, and an open dialog''s content with it, on every timed read'
  code: 'startPolling asks every POLL_INTERVAL_MS and keeps the last answers drawn while the read is out, and an open dialog keeps the deferral or proposal it was opened on. Right for a timed read; the model cannot say so (CSD5 section 6, as CSD-016 has it)'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/WiseAuthorityViewModel.kt
  open_while: 'pace\.pause\(POLL_INTERVAL_MS\)'
  blocked_on: 'CIRISConstitution: a timed read that keeps its answer cannot be written in CSD/5 yet'
- id: answer-outlives-visit
  card: 'each time the screen opens it has asked nothing yet, and draws no list until the read of this visit answers'
  code: 'the view model is the app''s, and the session-wide watch (startApprovalWatch, every WATCH_INTERVAL_MS, for the nav badge and the notifications) reads the same three routes off-screen, so the screen opens on the last answers of the watch'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/WiseAuthorityViewModel.kt
  open_while: 'pace\.pause\(WATCH_INTERVAL_MS\)'
  blocked_on: 'CIRISConstitution: a read held across visits cannot be written in CSD/5 yet'
- id: status-drawn-without-answer
  card: 'the status card is drawn only from an answer of GET /v1/wa/status (CSD/5 L3, L4)'
  code: 'WAStatusCard is drawn always: with no answer it says "Offline" in red with a dash for each number, and after a failed read it keeps the last answer'
  issue: 'CIRISClient#710'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/WiseAuthorityScreen.kt
  open_while: 'value = waStatus\?\.pendingDeferrals\?\.toString\(\) \?: "-"'
- id: deferrals-24h-fabricated
  card: 'no "last 24 hours" figure is drawn until the AI assistant computes one (section 6)'
  code: 'WAStatusCard draws deferrals_24h as "24h Total", and v3.0.13 sends the pending count there (wa.py:785)'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/WiseAuthorityScreen.kt
  open_while: 'label = "24h Total"'
  blocked_on: 'CIRISAgent#1206'
- id: status-labels-english
  card: 'the status card''s labels are bundle keys, drawn in the reader''s language'
  code: 'two of the three labels are English literals in the Kotlin ("Active WAs", "24h Total")'
  issue: 'CIRISClient#710'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/WiseAuthorityScreen.kt
  open_while: 'label = "Active WAs"'
- id: resolve-outcome-not-drawn
  card: 'what a plain resolve came to is drawn above the list (the outcome line): approved, rejected, or refused with its reason id, or not known'
  code: 'resolveDeferral sets `_successMessage` or `_error` in English, which CIRISApp only logs, and the dialog has already closed; a refusal is "API error: HTTP 400" (the body and its reason_id are not read), and the success=false branch is dead, since v3.0.13 answers a 400 instead (wa.py:669-675)'
  issue: 'CIRISClient#688'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/WiseAuthorityViewModel.kt
  open_while: '_successMessage\.value = "Deferral resolved successfully"'
- id: unknown-not-reread
  card: 'a resolve that is refused, or has no answer, reads the list again at once: an unknown one may or may not have landed (CSD5 section 5.1), and a refusal such as the 400 "it may have already been resolved" leaves the list stale'
  code: 'resolveDeferral and resolveIdentityDeferral re-read only after a 2xx: every refusal and every failure is an exception their catch handles without fetchDataInternal, so the next timed read, up to 10 s later, is the first to show it. (resolveDeferral''s comment "Refresh either way" meant the success=false answer, which v3.0.13 no longer sends.)'
  issue: 'CIRISClient#710'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/WiseAuthorityViewModel.kt
  open_while: '_identityOutcome\.value = IdentityResolveOutcome\.Failed\(e\.message\)|_error\.value = "Failed to resolve deferral: \$\{e\.message\}"'
- id: proposal-unknown-not-reread
  card: 'a decision on a proposal with no answer reads the proposals again at once, since it may or may not have landed (CSD5 section 5.1)'
  code: 'grantBudget and updateProposalStatus re-read after an answer (refused included), but on an exception their catch sets _error and reads nothing; the next timed read, up to 10 s later, does'
  issue: 'CIRISClient#710'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/WiseAuthorityViewModel.kt
  open_while: '_error\.value = "Failed to approve budget: \$\{e\.message\}"|_error\.value = "Failed to update: \$\{e\.message\}"'
- id: refresh-pressable-while-loading
  card: 'Refresh is off, with mobile.state_loading, while the list read is out, whoever asked it'
  code: 'the IconButton is enabled = !isLoading, and isLoading is set only by a press of Refresh, so it is on during the first and every timed read; and testableClickable("btn_wa_refresh") is given no `enabled`, so its own clickable and the automation handler fire onRefresh even while the button is off (TestAutomation.kt, testableClickable)'
  issue: 'CIRISClient#629'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/WiseAuthorityScreen.kt
  open_while: 'testableClickable\("btn_wa_refresh"\) \{ onRefresh\(\) \}'
- id: status-zeros-in-node-mode
  card: 'a device that cannot answer the status draws no status card (the read is not_here, and the card is drawn only from a loaded answer)'
  code: 'getWAStatus asks nothing while the probed mode is NODE and returns a made-up WAStatusData (serviceHealthy false, every count 0), so the card draws "Offline" with 0 active, 0 pending and 0 in the "24h Total" as if the AI assistant had answered'
  issue: 'CIRISClient#710'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'if \(nodeSkip\(method\)\) return WAStatusData\('
- id: proposal-outcome-not-drawn
  card: 'what a decision on a proposal came to, when it did not land, is drawn on the page: declined (403, 409, the re-read finding it no longer waiting) or not known'
  code: 'grantBudget and updateProposalStatus set `_error` (in English, or from mobile.wa_update_*), which CIRISApp only logs'
  issue: 'CIRISClient#688'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/WiseAuthorityViewModel.kt
  open_while: '_error\.value = "That proposal is no longer waiting'
- id: grant-and-start-is-two-calls
  card: '"Approve budget & start work" is one press and one write, the grant'
  code: 'grantBudget sends the grant and, at its answer, a PATCH of the ticket to pending: a second call sent at an answer (CSD/5 L12, resend_at_answer). When the PATCH fails the grant stands and the work does not start, and the message saying so is only logged'
  issue: 'CIRISClient#688'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/WiseAuthorityViewModel.kt
  open_while: 'Budget approved, but starting the work failed'
  blocked_on: 'CSD/5 has no write whose answer sends another; the card models the press as the grant'
- id: grant-validation-english
  card: 'an Approve that is off says why with a bundle key (CSD/5 L5)'
  code: 'BudgetApprovalSeam.validateGrant''s reasons are English literals ("Enter an amount like 25.00", "Amount must be greater than zero"), drawn as txt_budget_validation_error'
  issue: 'CIRISClient#710'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/approvals/BudgetApprovalSeam.kt
  open_while: '"Enter an amount like 25\.00"'
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| pending deferrals | `GET /v1/wa/deferrals` | **CIRISAgent** — `routes/wa.py:130` | live on the brain; **absent from the node** |
| identity profile + capabilities | `GET /v1/wa/deferrals` → `profile`, `capabilities` | **CIRISAgent** v2.23.1-stable (55a2447a6) | read from the same body by `getDeferralList` (the generated model predates them); unreadable → plain view |
| approve an identity change | `POST /v1/wa/deferrals/{id}/resolve` + `amendment_text` \| `base_link_digest` | **CIRISAgent** v2.23.1-stable; `wa.no_signed_request_row` in 2.23.2 (22e8eb94f) | `resolveIdentityDeferral`, by hand: refusals keep `error.details.reason_id` |
| send guidance | `POST /v1/wa/deferrals/{id}/resolve` | **CIRISAgent** — `routes/wa.py:195` | live on the brain; **absent from the node**. Errors the client does not render: an already-resolved deferral is HTTP **400** (`:384`), not `success=false` — so the VM's `success=false` branch (`WiseAuthorityViewModel.kt:444-451`) is dead and the person sees "API error: HTTP 400"; 403 for an out-of-scope WA (`:288`); 503 when signing fails (`:377-385`). `modify` is stored as a rejection: CIRISAgent#1206 |
| WA status | `GET /v1/wa/status` | **CIRISAgent** — `routes/wa.py:440` | live, and two of its five numbers are fabricated (§6); while the probed mode is NODE `getWAStatus` asks nothing and answers zeros (gap status-zeros-in-node-mode) |
| proposals awaiting a human | `GET /v1/tickets?status=…` (`fetchProposals`, `ApprovalsApi.kt:145` → generated `listAllTicketsV1TicketsGet`, `CIRISApiClient.kt:11671`) | CIRISAgent `routes/tickets.py:397` | live where an agent answers. Tickets are the agent's: a node with no agent answers a bare 404 to `/v1/tickets`, so the session-wide watch does not ask while the probed `ClientMode` is NODE (`WiseAuthorityViewModel.setAgentPresent`, told from `CIRISApp`); deferrals are still read. Before the mode is probed it asks, and a 404, 405 or 501 is read as no proposals |
| a ticket's budget, in one read | `GET /v1/tickets/{ticket_id}/budget` | CIRISAgent `routes/tickets.py:752` (OBSERVER) | **live** — `getTicketBudget` (`CIRISApiClient.kt:11903`, path from `BudgetApprovalSeam.kt:159`) via `ApprovalsApi.kt:167`, drawn by `PendingApprovalsCard` (`WiseAuthorityScreen.kt:194`). The route-coverage report filed these two under Tickets (CSD-013); the Tickets card calls neither — this card does |
| grant it | `POST /v1/tickets/{ticket_id}/budget/grant` | CIRISAgent `routes/tickets.py:640` (AUTHORITY) | **live** — `grantTicketBudget` (`CIRISApiClient.kt:11821`, path `BudgetApprovalSeam.kt:156`) via `ApprovalsApi.kt:176`, from `WiseAuthorityViewModel.kt:627` |
| close / promote / defer the proposal | `PATCH /v1/tickets/{ticket_id}` (`updateTicketStatus`, a raw call because the generated request predates `expected_status`) | CIRISAgent `routes/tickets.py` (`update_existing_ticket`) | live — called at `WiseAuthorityViewModel` (promote after a grant; promote / reject / "not now"). **Agent 2.19.3 (Agent #1346):** a status or metadata change on a `blocked` ticket needs ADMIN, AUTHORITY or SYSTEM_ADMIN, else 403 (`mobile.wa_update_not_allowed`); the client sends `expected_status: blocked`, and a mismatch is 409 (`mobile.wa_update_changed`), never an overwrite; leaving `blocked` appends `{from, to, actor, at}` to `metadata.status_transitions`, which clients cannot write. Persist has no compare-and-set, so the re-read below stays: an older agent ignores `expected_status`, and the agent itself calls this a narrowed race, not a closed one |
| a ticket, re-read before acting on it | `GET /v1/tickets/{ticket_id}` | CIRISAgent `routes/tickets.py:368` | live — `getTicket` (`CIRISApiClient.kt:11715`) via `ApprovalsApi.readTicketStatus`; the guard above |
| any WA surface at all | — | CIRISServer | **missing** — zero `/v1/wa` route literals in `src/*.rs` on 0.5.217; `src/compose.rs:5166` names the "WBD `route_deferral` / Wise-Authority surface" and marks it **SCAFFOLD** |
| `wa_adjudication:{state}` findings | — | CIRISServer | **missing** — the family is registered to `node` / CIRISNodeCore and nothing serves it |

Handler lines are CIRISAgent `main`.

**A 503 is a failed read, not an empty list.** The agent answers 503 on
`GET /v1/wa/deferrals` exactly when its WA service is missing (`wa.py:41`), and
CC 4.3 freezes an agent without one, so "nothing waiting" would be the worst
rendering of it. `DEFERRALS_UNSERVED` (`deferralsUnserved`) is
`{404, 405, 501}` (`DeferralsUnservedTest`); a 502 or 503 surfaces as a failed
read.

**Open on the client.** `waError` / `waSuccess` are only logged
(`CIRISApp.kt`, `[Screen.WiseAuthority] Error`) and `WiseAuthorityScreen` takes no
error parameter, so "Server refused the update", "Budget approved, but starting
the work failed" and a resolve failure never reach the screen — the `error` state
is unreachable on every host, not only a bare node (gaps list-outcomes-not-drawn,
resolve-outcome-not-drawn, proposal-outcome-not-drawn). Neither the resolve dialog
nor the proposal dialog says who signs. At CIRISAgent v3.0.13 a resolve is signed
twice: the AI assistant signs the decision with the node's persist key and records
`wa_id = auth.user_id` (`wa.py:638-660`), and the node signs the Wise Authority's
answer row with the node owner's own key, refusing anyone else
(`deferral.resolver_has_no_key`; CIRISServer v0.7.5 `src/agent_deferral.rs:299-327`,
CIRISServer#814 for a non-owner WA). CC 1.9 / 4.3 want the three facts stated.
CSD/5 asks no confirmation of either dialog: the resolve's row is placed in the
owner's own space and has a way back in CC's table, and a decision on a proposal
signs no row (§2.2). `GET /v1/wa/permissions` (`wa.py:704`) is unused and would
tell a person whether they hold a seat; `POST /v1/wa/guidance` (`:798`) is unused.

## 4. Flow (how)

Sign in on a node **with a brain**, as a seated WA; open More › decisions › Wise Authority.

```yaml
expect:
  state: populated
  count: {of: "row_wise_authority_deferral.*", min: 1}
  visible: [stat_wise_authority_pending, "txt_wise_authority_question.<deferral>"]
  number: {stat_wise_authority_pending: {min: 1}}
```

Open one and send guidance: click `btn_wise_authority_open_deferral.<deferral>`, type into
`input_wisdom_guidance`, click `btn_resolution_approve`.

```yaml
expect:
  count: {of: "row_wise_authority_deferral.*", eq: 0}
  state: empty
```

On a **node-only** build, where no `/v1/wa` route exists:

```yaml
expect:
  state: not_on_this_node
  visible: ["proposed:state_wise_authority_deferrals__not_on_this_node"]
  absent: ["wa_deferrals_empty"]
```

The third block fails today — it is the assertion the fix owes, and it is the
most important one in this file.

## 5. QA plan

**Platforms.** All five with a brain, and all five **without** — the node build
is where the honest-error requirement bites, and it is the build the Locked Spec
treats as normal.

**Not tested here.** Whether guidance reached the agent (that is CIRISAgent's
matrix, not this client's); the 10-second auto-refresh, which a flow would have
to race; the notification path behind `wa_alerts_blocked`, which needs an OS
permission denial.

**Observed and read from source.** Nothing in §2.2 was observed on a node. Every
`where:`, every refusal and every row in it is read from source, at CIRISAgent
v3.0.13 and CIRISServer v0.7.5.

## 6. Delta — card vs API vs CC

* **The verbs are not CC's, and one of them is a lie in transit.** CC 1.9 says
  *"await guidance … integrate the received guidance"*. The card offers
  **approve / reject / modify**, and CIRISAgent maps anything that is not
  `approve` to `approved=False` (`routes/wa.py:179`) — so **"modify" is persisted
  as a rejection**. A WA who chose "modify" and typed a nuanced instruction has
  their instruction stored and their verdict inverted. **Ask (CIRISAgent):**
  either give `modify` its own persisted outcome or remove the button. Removing
  it is a one-line client change.
* **Two fabricated metrics on screen.** `deferrals_24h` is `pending_deferrals`
  under a 24-hour label (`routes/wa.py:295`) and the card renders it;
  `average_resolution_time_minutes` is hardcoded `0.0` (`:291`) and the card only
  escapes it because it guards on `> 0`. `active_was` is hardcoded `1`. **Ask
  (CIRISAgent):** compute them or remove them. **Ask (CIRISClient):** stop
  rendering `deferrals_24h` until it is real — a number under a wrong label is
  worse than a blank, which is the metric-dishonesty failure CSD-004 was written
  about.
* **CC 4.3's three symmetry rules have no rendering.** Rule 1 — liveness is
  signalled, deferrals re-route on window expiry — is on the wire as `timeout_at`
  and unused. Rule 2 — conduct is published, composing "relative and positional,
  never a single global score" — has no surface. Rule 3 — *"Who audits the wise:
  last-deferral-answered and published-ruling history are readable by the parties
  who defer"* — is the missing half of this instrument: a person who defers has
  no way here to see whether their WA is live or what they have ruled. **Ask
  (CIRISAgent):** serve `timeout_at` semantics and a per-WA conduct record;
  **ask (CIRISClient):** draw the deferring side of "Someone I trust".
* **The node has no WA surface at all.** Everything here is the brain's. That is
  constitutionally odd: `wa_adjudication:{state}` is registered to **node /
  CIRISNodeCore** (CC 3.1.9.4) and is the gate CC 3.2 requires before a live
  owner-binding may be withdrawn — so the node needs WA findings whether or not
  a brain is attached. **Ask (CIRISServer):** build out the scaffold at
  `compose.rs:5166`, at minimum a read route for `wa_adjudication:*` findings
  against this node.
* **Is a budget grant a write with a way back?** §2.2 takes it as one step: it
  signs no row, a later grant replaces the ceiling, and the proposal stays
  `blocked` until a person starts it, so nothing is spent before a second
  decision. "Approve budget & start work" grants and starts in one press, and
  money spent under it is not recalled. If a grant that can be spent is ruled a
  write with no way back, CSD/5 L6 confirms it (`way_back: none`, a ConfirmSheet
  in front of both Approve buttons). **Decides: Eric.**
* **Placement.** Correct, and the name is better than "Wise Authority": *Someone
  I trust* is what CC 4.3 describes — a seat a person holds, read by the people
  who defer to it.
