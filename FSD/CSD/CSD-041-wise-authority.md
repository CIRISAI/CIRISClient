# CSD-041 — Wise Authority (More › decisions)

**CSD**: CSD-041 · **Standard**: CSD/3 (`CSD.md`) · **Origin**: the Locked Spec, wave 1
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
    renders: "one row per pending deferral, keyed on the first eight characters"
    tag: "item_deferral_{first8}"
  - ceg: x_private:deferral_question
    use: display-only
    type: string
    example: "Should I post the draft to #general before Ada reviews it?"
    renders: "the question, falling back to `reason` when the agent sent none"
    tag: "proposed:deferral_question"
  - ceg: x_private:deferral_priority
    use: display-only
    type: "enum[low,normal,high,critical]"
    example: "high"
    renders: "a HIGH badge, amber; critical is red"
    tag: "proposed:deferral_priority"
  - ceg: x_private:deferred_by
    use: display-only
    type: string
    example: "datum-v1"
    renders: "wa_from — 'from datum-v1'"
    tag: "proposed:deferral_from"
  - ceg: x_private:pending_deferrals
    use: display-only
    type: int
    example: 3
    renders: "Pending — 3 (amber when > 0)"
    tag: "proposed:wa_status_pending"
  - ceg: x_private:deferrals_24h
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "Last 24h — 3. THE NUMBER IS NOT A 24-HOUR WINDOW: CIRISAgent returns `deferrals_24h = pending_deferrals` (routes/wa.py:295). The card renders it under a label that is false."
    tag: "proposed:wa_status_24h"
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
populated: {tag: "proposed:wa_deferrals_list"}
empty:     {tag: "proposed:wa_deferrals_empty", renders: "the surfaceVariant card at WiseAuthorityScreen.kt:242-247 — 'nothing is waiting on you'. Untagged."}
loading:   {tag: "proposed:wa_loading", renders: "a 20dp progress affordance beside the 'Pending' heading (:230-235); the list keeps its previous contents, which is right for a 10-second auto-refresh"}
error:     {tag: "proposed:wa_error", renders: "This node does not have a Wise Authority surface. — DOES NOT EXIST. A node with no /v1/wa routes renders the empty card, so 'nobody needs you' and 'this node cannot answer the question' are the same picture."}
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
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/InteractViewModel.kt
  open_while: '_pendingDeferrals\.value = waStatus\.pendingDeferrals'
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
- **Outcome** (`note_identity_outcome`): "Approved. The agent's consciences review
  it before it applies." It never says "applied", because an objection comes back
  as a new deferral. The receipts (`request_attestation_id`,
  `response_attestation_id`) are shown when sent. A refusal shows its reason id's
  text: `wa.resolve_one_subject`, `wa.base_link_digest_requires_approve`,
  `wa.base_link_digest_mismatch`, `wa.amendment_text_requires_approve`,
  `wa.no_signed_request_row`, `deferral.unknown_request`, else the agent's own
  English.

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| pending deferrals | `GET /v1/wa/deferrals` | **CIRISAgent** — `routes/wa.py:130` | live on the brain; **absent from the node** |
| identity profile + capabilities | `GET /v1/wa/deferrals` → `profile`, `capabilities` | **CIRISAgent** v2.23.1-stable (55a2447a6) | read from the same body by `getDeferralList` (the generated model predates them); unreadable → plain view |
| approve an identity change | `POST /v1/wa/deferrals/{id}/resolve` + `amendment_text` \| `base_link_digest` | **CIRISAgent** v2.23.1-stable; `wa.no_signed_request_row` in 2.23.2 (22e8eb94f) | `resolveIdentityDeferral`, by hand: refusals keep `error.details.reason_id` |
| send guidance | `POST /v1/wa/deferrals/{id}/resolve` | **CIRISAgent** — `routes/wa.py:195` | live on the brain; **absent from the node**. Errors the client does not render: an already-resolved deferral is HTTP **400** (`:384`), not `success=false` — so the VM's `success=false` branch (`WiseAuthorityViewModel.kt:444-451`) is dead and the person sees "API error: HTTP 400"; 403 for an out-of-scope WA (`:288`); 503 when signing fails (`:377-385`). `modify` is stored as a rejection: CIRISAgent#1206 |
| WA status | `GET /v1/wa/status` | **CIRISAgent** — `routes/wa.py:440` | live, and two of its five numbers are fabricated (§6); on a bare node `getWAStatus` (`CIRISApiClient.kt:8598`) answers zeros instead of raising (open) |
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
(`CIRISApp.kt:3471-3480`) and `WiseAuthorityScreen` takes no error parameter,
so "Server refused the update", "Budget approved, but starting the work failed"
and a resolve failure never reach the screen — the `error` state is unreachable
on every host, not only a bare node. Neither the resolve dialog
(`WiseAuthorityScreen.kt:596`) nor promote/reject (`PendingApprovalsCard.kt:694-720`)
says who signs: the agent signs with the actor key and records
`wa_id = auth.user_id` (the CIRISServer#342 TODO at `wa.py:313`); CC 1.9 / 4.3
want the three facts stated, and promote/reject has no confirmation step at
all. `GET /v1/wa/permissions` (`wa.py:409`) is unused and would tell a person
whether they hold a seat; `POST /v1/wa/guidance` (`:503`) is unused.

## 4. Flow (how)

Sign in on a node **with a brain**, as a seated WA; open More › decisions › Wise Authority.

```yaml
expect:
  state: populated
  count: {of: "item_deferral_*", min: 1}
  visible: ["proposed:wa_status_pending", "proposed:deferral_question"]
  number: {"proposed:wa_status_pending": {min: 1}}
```

Open one and send guidance: click `item_deferral_<first8>`, type into
`input_wisdom_guidance`, click `btn_resolution_approve`.

```yaml
expect:
  count: {of: "item_deferral_*", eq: 0}
  state: empty
```

On a **node-only** build, where no `/v1/wa` route exists:

```yaml
expect:
  state: error
  visible: ["proposed:wa_error"]
  absent: ["proposed:wa_deferrals_empty"]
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
* **Placement.** Correct, and the name is better than "Wise Authority": *Someone
  I trust* is what CC 4.3 describes — a seat a person holds, read by the people
  who defer to it.
