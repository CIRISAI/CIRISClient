# CSD-039 — Data (Me › your data)

**CSD**: CSD-039 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, wave 1
**Flow**: the erasure half is staged at `testing/flows/drafts/csd-039-data-erasure.yaml`
(`client: unreleased`); the sharing half is unwritten — its tags are the contract the flow will drive
**Not to be confused with**: CSD-108 (Steward purge). Erasure here is the
subject's consent act (`withdraws`, CC 3.3.1). A steward purge is the trust
root's tombstone over rows that never belonged (CIRISConstitution#165), and
neither card uses the other's words

```yaml csd:stage
stage: building
owner: CIRISClient
```

**Code gaps.** Where this card and the client code disagree today, each proven against the tree by `packaging/check_csd_code_gaps.py`. Closing one means deleting its entry in the same commit.

```yaml csd:code_gaps
- id: sharing-switch-writes-agent
  card: 'on edition 2 the sharing switch grants and revokes the analysis of this agent''s traces on the node: POST and DELETE /v1/self/consent/capacity-analysis on the owner session (§2.2)'
  code: 'on edition 2 switch_consent writes traces.capture on the node, never the stance'
  issue: 'CIRISClient#685'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/DataManagementViewModel.kt
  open_until: 'grantCapacityAnalysis'
- id: sharing-stance-not-read
  card: 'on edition 2 the sharing line shows the stance the node answered (granted, revoked, expired or unspecified) from GET /v1/self/consent/capacity-analysis'
  code: 'the Data card draws no stance: on edition 2 its community line says the stance is not known; the client can read it (readCapacityAnalysis), and setup reads it only to settle a grant that got no answer'
  issue: 'CIRISClient#685'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/DataManagementScreen.kt
  open_until: 'txt_data_sharing_stance'
- id: capture-switch-missing
  card: 'on edition 2 a separate sharing switch, switch_sharing, beside the capture switch, switch_consent, grants and revokes the stance (§2.2)'
  code: 'on edition 2 switch_consent is the node''s capture switch (traces.capture); there is no separate sharing control'
  issue: 'CIRISClient#685'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/DataManagementScreen.kt
  open_until: 'switch_sharing'
- id: lens-identifier-from-this-device
  card: 'with an AI assistant, the erase field is pre-filled with the AI assistant''s trace id, from its own answer to the lens identifier'
  code: 'a node before 0.7.6 answers GET /v1/my-data/lens-identifier itself with this device''s record (CIRISServer passes it on to the AI assistant from 0.7.6). The client pre-fills the field only from a record carrying federation_consents, which only the AI assistant''s does; with an AI assistant and a record without it, it pre-fills nothing, draws txt_data_erase_id_unread (the AI assistant''s id could not be read from this device; the person types it), and never sends an erase for the device''s id (erasePrefill, refusedId). Open until 0.7.6 is the floor'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/DataErasure.kt
  open_while: 'ErasePrefill\(assistantIdUnread = true'
  owner: CIRISServer
- id: canonical-servers
  card: 'the canonical set is the seats of the bundle in force; a fresh 0.6 node holds none, and the read answers an empty list'
  code: 'setup reads GET /v1/accord/canonical/servers and throws when it names no server'
  issue: 'CIRISClient#732'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'client\.get\("\$localNodeUrl/v1/accord/canonical/servers"\)'
  blocked_on: 'O1'
```

## 1. Mission (why)

**A person can see what this node has shared outward on their behalf, turn that
sharing off, ask for what was already sent to be deleted, and start over on
this device or erase everything CIRIS keeps on it (section 1.1).**

Serves **CC 3.3.1**, subject-side consent authority: "the person a Contribution
is *about* can grant, scope, and revoke its use, not only the person who produced
it." The lifecycle this card drives is CC 3.3.1's, in order:
`consent:state:granted` → `withdraws` → the producer's
`consent:deletion_sla:{days}` clock → `consent:deletion_complete`, or the
substrate's `hard_case:consent_sla_breach` when the clock runs out.

The instrument is named **Everything I shared** and that name is a promise this
card does not yet keep (§6): it can stop and delete, and it cannot *show*.

**Erasure, and proof that it happened.** This card is also where a person
erases: the lens-trace delete, Start over, Erase everything, the node's trace
erasure and the agent's deletion receipts are all
here, not on a second card (a new card for the same act under another name is
the duplication this repo measures). GDPR
Art. 17 is the right it serves, and four CC clauses shape what it may say:
CC 3.3.1 D1 — *proof of deletion is the absence of the row, not a new
artifact*; CC 6.1.5 N5 and CC 6.1.2 — the erasure guarantee is "not
individually recoverable", and an implementation MUST NOT present a surviving
aggregate as an erasure guarantee (*aggregation is not anonymization*), which
is why the card says detections are *unlinked*, never *erased*; CC 2.6.1.3's
redaction rule — a payload sealed in a signed envelope
cannot be redacted after the fact — which is why the card must say what cannot
be erased at all; and CC 2.4.1.1's carve-out, which forbids a subject-authority
`withdraws` of third-party `capacity:*` / `detection:*` rows. The
falsifiable claim: **after an erasure the card shows exactly what the host
reported — its counts, its time, its scope note, and whether a receipt exists —
and never "done" on a partial, refused or ambiguous answer.** And before any
erasure it says, in three rows, what erasure reaches, what it does not, and
that erasing the *person* is not possible from this app today. Deleting traces
must never read as deleting a person.

### 1.1 Start over, or erase everything: the definition

This section owns the two. Every other card points here and defines neither.

The owner's rulings, 2026-12-22, in his words: "There are 2 options, reset and
wipe. Both should be presented, once wipes the device, one resets so you can
re-run first run"; and on the names, "change the names to be un-ambiguous, use
whatever is considered the most common language".

So a person reads **Start over** and **Erase everything**. The code, the tags
and the server's routes call them **reset** (`btn_reset_account`,
`POST /v1/system/data/reset-account`) and **wipe** (`btn_wipe_signing_key`,
`POST /v1/system/data/wipe-signing-key`); those two words are for this card and
the code, and no sentence about this device's data uses them.

| | Start over | Erase everything |
|---|---|---|
| in the code | reset | wipe |
| what it is for | the same person sets this device up again | the device goes to someone else, or its key must go |
| what goes | the person's CIRIS data on this device: chats, groups, contacts, memories, settings, logs and older data; with an AI assistant, its settings and its AI provider key too | all of that, and this device's key |
| who is told | nobody: the people in those chats and groups aren't told, and what they write no longer reaches this device. The way back is below | nobody, the same |
| what stays | the key; imported skills; everything outside CIRIS | imported skills, where the act does not remove them (below); everything outside CIRIS |
| what comes next | first-time setup. The rule: the device has no owner until somebody claims it in that setup | first-time setup, with a new key. The rule: no owner until somebody claims it |
| who may do it | the owner, signed in | the owner, signed in, here; and whoever holds the device, on the sign-in screen (CSD-081) |
| undo | none | none. Anything only that key can open is gone for good |

**The rules.**

1. Both are presented together, in one section, "Start over or erase": side by
   side where there is room, stacked on a narrow window. Neither is behind the
   other, a menu or a "danger" heading. One line helps a person choose: "Using
   this device yourself? Start over. Giving it to someone else? Erase
   everything."
2. Each is named by what it does, and the name is the same on the button, the
   confirm, the progress line, the failure and the line after the restart.
3. Each confirm says what goes (the chats, groups and contacts by name, and that
   the people in them aren't told), what stays and what comes next, that nothing
   outside CIRIS is touched ("Your other apps and files are not affected."),
   and that it can't be undone. On an iPhone both also say what the app does
   next: "CIRIS closes afterwards. Open it again to set it up.". Nobody reads "erase this device": on a phone
   that is the phone.
4. "Everything" is a promise. Whatever stays after Erase everything is said
   right under its name on the page, and in its confirm (`txt_data_erase_all_stays`,
   `wipe_key_note`; and `txt_data_start_over_stays`, `reset_note`). A removal
   the device does not do is never promised.
5. Nothing else in the app that touches this device's data is called a reset or
   a wipe, or takes one of the two names. "Set up the AI assistant again"
   (CSD-022) keeps all data and is neither.
6. Start over is offered only to the signed-in owner. It keeps the key, so
   offered on the sign-in screen it would leave the owner's key to someone who
   has not proved who they are, and setup could then claim with it.
7. **Each door says whose the device is afterwards**: nobody's, and then whoever's
   sets it up next (`mobile.data_no_owner_after`; on this page where the node ends
   the ownership). Neither act keeps the device for the person who pressed it: the
   owner's word of 2026-12-31 was to make whichever way it is clear.

**The way back after Start over, in this order** (server 0.7.7): the other person
leaves the old chat first, then the two add each other again. Adding each other
first leaves a dead chat behind. A group of two can't be repaired and has to be
made new. A person who also uses CIRIS on another device does none of this: the
chats go on there, and leaving would end them. The confirm says the order and
that exception. Doing without it: pending
(CIRISServer#1100), for a later release.

**What each door erases** (read from source, not run; the client's
`LocalDataWipe.*`, CIRISServer v0.7.6 `src/system_data.rs`):

| door | who erases | what stays |
|---|---|---|
| this page, Start over | the node (`Item::RESET`) | the key, imported skills (`adapters/`), `install.json`, `setup_options.json`, `operator.toml`, the halt records |
| this page, Erase everything | the node (`Item::WIPE`) | the same without the key. **Removing imported skills: pending (CIRISServer)** |
| sign-in screen, Erase everything, on Android | the app: everything in the CIRIS home but the halt records, and every saved preference | the halt records; the phone's keystore entries that wrapped the key, which open nothing once the home is gone |
| the same, on an iPhone | the app: everything in the CIRIS home but the halt records, the app's keychain entries (`ai.ciris.mobile`) and the remembered Apple account | the halt records; the wrapping key in the keychain, which opens nothing once the home is gone; the App Attest key id in the app's defaults |
| the same, on a computer | the app: the names the node's wipe removes, inside the CIRIS home, and this home's saved preferences | imported skills (`adapters/`), `install.json`, `setup_options.json`, `operator.toml`, the halt records, `run/` (the window's heartbeat: a time and a process number), any file CIRIS did not write; on a Mac the wrapping key in the login keychain, which opens nothing once the home is gone |

**After it, the app is as it opens.** The node clears its own home. What this app
holds ends in one step at every door (`AppSession.kt`, `forgetEndedSession`):

* *in memory*, everything: the wizard and the step it had reached, chats,
  contacts and the requests still being sent, calls, trust, approvals, the
  session. The next session of the app begins on the startup screen, once, and
  the wizard on its first step. On Android the restart of the process does this,
  on an iPhone the app's next opening, and on a computer the app does it without closing;
* *kept on the device by this app*: the session and remember tokens, how the
  person signed in, whether sign-in is asked every time, their name, the AI
  provider's key and choices, the approvals already announced, the servers
  connected to. After Start over only how the app looks stays (language, colours,
  brightness, the live background's settings), and one thing goes along to the next
  setup and no further: the name typed at the last one, because it is what leads
  back to the same CIRIS ID (CSD-083); after Erase everything, nothing.
  An act on a CIRIS on another machine ends the session with it and leaves the
  rest of what this device keeps.

**Whether the app closes.** The node ends its own process 0.8 seconds after its
answer to either act (CIRISServer `src/system_data.rs`, `exit_after_response`).

| where | what the app does | what the confirm says |
|---|---|---|
| an iPhone, this page | the node runs in the app, so the app closes, and nothing opens it again | "CIRIS closes afterwards. Open it again to set it up." (`mobile.data_closes_iphone`, in the second fact of both confirms, `closesAfterwards`) |
| Android, this page | the app goes too and opens again by itself: a tenth of a second after the answer it asks the system to start it and ends its process (`AppRestarter`). From the code; not measured on a phone | nothing |
| a phone, the sign-in screen's Erase everything | the app erases, not the node. An iPhone's app then closes: its node runs in the app and can't start twice in one process (CIRISAgent#1152). It used to stay, and on 2026-12-31 its node answered over the erased files that the device was still owned, so the sign-in came back instead of setup. Android opens itself again; from the code | on an iPhone the same sentence, at the end |
| a computer | the window stays; the node is started again | nothing |

Since server 0.7.10 both answers carry `data.process_ends`. A node that does not
send it does the same, and the answer comes after the press, so it does not
decide the sentence. The sentence goes only for a node that says beforehand, by a
feature, that its process stays (CIRISServer#1144).

One node runs in one home. A stop this app asked for holds back the supervisor,
which starts CIRIS again when it has died, until the start that follows has
ended (`BackendHold`); a start asked for while one is under way waits for that
one's result; and the node the app stops when it closes is the one it started
and that answers. A node the app did not start is used and never stopped. Since
0.7.7 a node that runs as a program of its own locks its home
(`src/home_lock.rs`), and one started beside it ends with exit code 75 and touches
no port: that is not a crash, so the app starts no other and looks for the one
that holds the home. It is this home's own when `<home>/data/serving.json` and the
`/health` of what answers at the app's address name the same `instance_id`;
nothing else is used, and nothing is stopped. A node that has not answered since
it was started, and a home another program has open, are waited for: CSD-080
section 2.3.

Setting this device up again after Start over fails on a node up to 0.7.6 for a
reason of the node's own: the old owner's ownership comes back over the mesh, so
the device has an owner again though nobody claimed it. Since 0.7.7 the act ends
that ownership first (CIRISServer#1092). The app does nothing about it on an
older node.

**The halt records stay, at every door.** They are two files at the root of the
CIRIS home, `HUMANITY_ACCORD_HALT` and `HUMANITY_ACCORD_RELEASES.jsonl`
(CIRISServer v0.7.6 `src/accord_halt.rs`). The owner, 2026-12-22, on the erase
from the sign-in screen: "Yes keep it, it should re-populate anyway from the mesh
but still". A phone deletes around them and never copies them out and back; only
an ordinary file with one of the names is a record, so a folder or a link with
that name goes; one the phone cannot read is kept as a record. They are not a failed erase, and anything else left is
(`eraseHome`, `EraseHomeKeepsHaltRecordsTest`). Nobody is told that they stay,
except on a device with a halt in force: there the confirms of both acts on this
page (`reset_note`, `wipe_key_note`), and the sign-in screen's (CSD-081), say
that the AI assistants on it are paused. It is read when the confirm opens; no
answer adds nothing.

**The end of the ownership, since 0.7.7.** A node that lists the feature
`node:reset-ends-ownership` in `GET /v1/federation/conformance` signs the end
of the owner's ownership of this device before it clears anything, on both
acts. The client reads the feature (`Capability.NODE_RESET_ENDS_OWNERSHIP`),
never a version, and the confirm's third fact follows it (`ownerFact`):

| the node | the third fact of Start over | the third fact of Erase everything |
|---|---|---|
| lists the feature | "This also ends your ownership of this device. You can claim it again during setup. It can't be undone." | "This also ends your ownership of this device. It can't be undone." |
| does not | "Your owner session on this device. This device does this itself; nothing is signed as you, and it cannot be undone." | the same |

"No owner until somebody claims it" is the rule, and it is not said to a person
about a node without the feature.

**What the answer adds since 0.7.7.** Read by member and by id, never by a
version. A reason is worded under its own id, a place under
`mobile.data_left_<id>`.

| the answer | what the page does |
|---|---|
| a refusal, `system_data.ownership_end_failed`: the end of the ownership could not be signed, so nothing was erased | as any refusal of the two acts: "This device refused, so nothing was erased." with its reason beside the two buttons (`txt_data_act_refused`). Nothing restarts, and no check after a restart is due |
| done, with `system_data.ownership_not_ended`: a hosted device that does not hold the owner's key erased the data and did not end the ownership | one more line in the sheet before the restart, the sentence of that id (`data_act_leftover_note`). It is never drawn as a failure of the erase |
| `data.not_removed_places: [{id}]` with ids in it | the sheet before the restart says "Your CIRIS data was erased" and lists them, and the check after the restart says them again |
| the member is empty | nothing stayed, and nothing is said |
| the member is absent (every node up to 0.7.6, and the answer to Start over on every node) | that is not "nothing stayed": the notes under each name and in the confirm are what is said, as today |

The places: `assistant_signing_secret`, `assistant_keys` and
`assistant_folder_not_checked` can mean that a key or a secret remains, and
`assistant_debug_recording` holds conversations, so these four
come first, under "Needs your attention". `imported_skills` and `skill_drafts`
follow. An id with no sentence is "Something else is still on this device.": an
id is never shown raw and never dropped. Nothing the client says after the act
is "everything was erased".

## 2. Surface (what)

```yaml csd:surface
surface: data
screen: DataManagement
```

`nav_map` derives `destination_me -> nav_me_data`, the entry's one card
(CSD-149 §2.7).

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "consent:{kind}"
    bind: {kind: state}
    use: display-only
    type: "enum[granted,revoked]"
    example: "granted"
    renders: "the trace switch. 0.5.x: the agent's `consent_given`, on is `consent:state:granted` to the canonical servers. Edition 2: the CAPTURE setting, the node's `traces.capture` (404 is off), and never the sharing stance, which is the owner's `consent:state:granted:v1` (scope `analyze:capacity`) for the key that signs this node's traces and has no switch yet (§2.2)"
    tag: switch_consent
  - ceg: "consent:{kind}"
    bind: {kind: replication}
    use: display-only
    type: string
    example: "peered"
    renders: "Community trust — the bilateral peering state with this node's federation peers. Not on edition 2, where nothing names a canonical peer (§6 O2). A read that failed is 'Couldn't read this' (txt_data_community_peer_unread), never the pending line"
    tag: community_peer_state
  - ceg: x_private:pending_peer_requests
    use: display-only
    type: int
    example: 2
    renders: "2 pending"
    tag: community_pending
  - ceg: x_private:consent_state_summary
    use: display-only
    type: string
    example: "granted · 3 peers"
    renders: "the one-line consent summary under Community trust"
    tag: community_consent_state
  - ceg: x_private:lens_identifier
    use: display-only
    type: string
    example: "a4f1…9c02"
    renders: "mobile.data_agent_hash_label — the pseudonymous id the traces were filed under"
    tag: data_row_lens_identifier
  - ceg: x_private:events_sent
    use: display-only
    type: int
    example: 412
    renders: "Events sent — 412"
    tag: data_row_events_sent
  - ceg: x_private:events_queued
    use: display-only
    type: int
    example: 0
    renders: "Events queued — 0 (drawn only when non-zero)"
    tag: data_row_events_queued
  - ceg: "consent:{kind}"
    bind: {kind: deletion_sla}
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "Deadline — 'None reported.' After a lens-deletion request the card draws the agent's answer as rows that stay (data_lens_deletion_requested: Requested — not done; CIRISLens accepted / did not; on edition 1 also local consent revoked / still on) and this row says the SLA the agent does not return. REQUESTED is the most the card may say, and it never says done."
    tag: data_row_deletion_sla
    blocked_by: CIRISAgent#1212
  - ceg: "consent:{kind}"
    bind: {kind: scope}
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "NOT RENDERED. CC 3.3.1's scopes — retain / share / analyze / train / publish — are collapsed here into one on/off switch."
    tag: "proposed:data_row_consent_scope"
    blocked_by: CIRISAgent#1212
  - ceg: x_private:trace_erasure_outcome
    use: display-only
    type: "enum[erased,nothing_there,not_confirmed]"
    example: "erased"
    renders: "Result — Erased on this node | Nothing to erase | Not confirmed. `erased` ONLY when the node said erased:true with a non-zero count (Erasure.kt TraceErasureResult.outcome)"
    tag: data_erase_result_outcome
  - ceg: x_private:trace_events
    use: display-only
    type: int
    example: 412
    renders: "Traces erased — 412 (the node's `trace_events`, verbatim; 0 is the node's zero, not a default)"
    tag: data_erase_result_trace_events
  - ceg: x_private:trace_llm_calls
    use: display-only
    type: int
    example: 1830
    renders: "Model calls erased — 1830"
    tag: data_erase_result_llm_calls
  - ceg: x_private:detection_events_tombstoned
    use: display-only
    type: int
    example: 7
    renders: "Detections unlinked — 7 (tombstoned: the numbers survive, the link to the agent is cut)"
    tag: data_erase_result_detections
  - ceg: x_private:erased_at
    use: display-only
    type: timestamp
    example: "2026-09-25T18:02:11+00:00"
    renders: "Erased at — the node's `erased_at`, mono"
    tag: data_erase_result_erased_at
  - ceg: x_private:erasure_scope_note
    use: display-only
    type: string
    example: "traces only — payloads in attestation/registration envelopes … are NOT reached by any erasure primitive (CIRISPersist#573)"
    renders: "The node's note — its own `scope_note`, verbatim"
    tag: data_erase_result_scope_note
  - ceg: hard_case:{kind}
    bind: {kind: trace_erasure}
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "Receipt — 'None. This node does not issue one; it records the erasure as hard_case:trace_erasure.' The row persist emits is not returned, so the card names it and cannot link it."
    tag: data_erase_result_receipt
    blocked_by: CIRISServer#677
  - ceg: x_private:erasable_payloads
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "Does not reach — chats, notes, files, consent records, anything in a signed envelope, every copy on another node or in CIRISLens. Nothing minted today is erasable."
    tag: data_erase_does_not_reach
    blocked_by: CIRISPersist#914
  - ceg: x_private:withdraws_failed
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "Erasing you — 'Not possible from this app yet.' `/v1/auth/erasure` is fail-honest (`withdraws_failed`, `incomplete`) and the card's classifier is written and tested (ActorErasureReport.outcome: any failed withdraw or `incomplete` is Partial, never done), but the route takes only a subject-signed request."
    tag: data_erase_self_blocked
    blocked_by: CIRISServer#677
  - ceg: x_private:deletion_signing_key_id
    use: display-only
    type: string
    example: "agent-7f3c…"
    renders: "Signing key — the agent's current Ed25519 key id, mono; Public key — its base64, or — when the .pub download fails"
    tag: data_receipts_key_id
  - ceg: x_private:deletion_proof_valid
    use: display-only
    type: bool
    example: true
    renders: "Signature — 'Checks: signed by this AI assistant's key' | 'Does not check' | 'Cannot be checked here' (the proof names a key other than the agent's current one: the agent verifies against its CURRENT key only and ignores the key id the receipt names, CIRISAgent#1220 — so a genuine receipt from before a rotation must not read as forged; data_receipt_key_not_current says why)"
    tag: data_receipt_verdict
  - ceg: x_private:deletion_proof_records
    use: display-only
    type: int
    example: 15
    renders: "Records deleted — 15 when the signature checks (the agent's `total_records`); 'Records it claims (not verified)' from the pasted proof otherwise"
    tag: data_receipt_records
  - ceg: consent:{kind}
    bind: {kind: deletion_complete}
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "Receipts issued — 'This agent does not issue receipts yet.' `sign_deletion_proof` (verification.py:106) has no caller on CIRISAgent main; a completed DSAR emits nothing."
    tag: data_receipts_none_issued
    blocked_by: CIRISAgent#1207
```

The erasure section's four states, which are not the sharing half's:
`data_erase_working` (loading, inline progress); `data_erase_nothing` (the node
answered all-zero counts — EMPTY, and a fact about that id on this node);
`data_erase_partial` / `data_erase_refused` / `data_erase_error` (three
different failures, three tags); `data_erase_not_on_this_host` (a node without
the route — said in words, never an empty card). The receipt section mirrors
them: `data_receipts_key_loading`, `data_receipts_key_not_on_this_host`,
`data_receipts_key_refused` (e.g. the agent's 503 "Signing substrate not
available"), `data_receipt_unreadable`, `data_receipt_checking`.

`consent:{kind}` is **reserved** (CC 3.4.5) and owned by CIRISAgent, so every row
above is `display-only`. The client never emits a consent row; it asks the node
to, which is the same posture as the contacts and delegation cards.

```yaml csd:states
populated: {tag: data_loaded, renders: "the sharing card, the erasure section, the receipt section (agent attached), and Start over beside Erase everything (section 1.1)"}
empty:     {tag: "proposed:data_empty", renders: "Nothing has been shared from this node. — for the accord block when `eventsSent == 0`; today the counters render 0, which reads as data. On a build WITHOUT an agent the block is data_accord_not_on_this_node — 'Sharing settings live with an agent, and this node runs without one. Nothing has been shared from here.' — which is that build's true empty, and no Enable button is drawn over it"}
loading:   {tag: data_loading, renders: "mobile.data_loading beside a progress affordance"}
error:     {tag: data_error, renders: "the page's read failed — a StateBlock at the top of the card that stays until the next refresh, in words only: the sentence for the reason the device gave, else 'Couldn't read this'. An act that failed is never this line but its own, beside its control: a refused Start over or Erase everything (txt_data_act_refused), a deletion (data_lens_deletion_refused, txt_data_delete_no_answer), Enable and the capture change (txt_data_capture_write). It was a snackbar until 2026-09-28, an error state with a timer on it. An accord read that failed for a reason other than an absent route is data_accord_error in the sharing card's place, in words only as well; when the page's own read failed it says the same as data_error"}
```

**Only for this device.** While the app is connected to another device, Start over and Erase everything aren't offered: in
their place the page says that they are for the device in the person's hand, and names the one the app is connected to
(`txt_data_reset_elsewhere`), with a button back to this device. The rest of the page is about that other device. A CIRIS at
another port of this computer counts as another one here: what can't be undone stands only on a page that is surely about
the app's own.

### 2.1 The screen as a function of its inputs (CSD/5)

The three blocks below are the Data screen as built today, written the way
`FSD/CSD5.md` asks, so `packaging/check_csd5.py` can walk every state they allow
and check the thirteen laws in each. The model is `formal/csd5/CSD039.tla`. It
names three Kotlin files: `DataManagementScreen.kt` (the sharing card),
`StartOverOrErase.kt` (the reset and the wipe of section 1.1) and
`DataErasureSections.kt` (the node erasure and the receipt check).

**One model for both editions, and why.** The screen is given the node's edition
(`CIRISApp.kt:4070`), and two of its lines follow it: `txt_data_capture_on_node` is
drawn on edition 2, `data_lens_deletion_local` on edition 1. The page read carries the
edition for those two and nothing else names it. Otherwise a 0.6 node differs by what its
routes answer, which the reads below already allow (`refused`, `not_here`), by the
canonical peer it doesn't name, and by the sharing switch and its stance (§2.2), which the
code does not draw yet (`csd:code_gaps`, §2.3). The blocks describe the code as built.
Where its row cannot be stated or breaks a law, the gated blocks say less, and the
`csd5-draft` fence after `csd:acts` says what the code does.

**A visit.** Opening the page starts a visit (`DataManagementViewModel.enter`): what the last one read and
said is gone, and the page is asked again. Every refresh ends the read before it, so an answer to an
earlier press or visit can't land in a later one. Two things outlive a visit, because they are not reads:
an act that is still out, and a Start over or an Erase everything nobody answered, which keeps both locked.

**What the model leaves out** (`FSD/CSD5.md` §6), so a pass says nothing about it:

* *Which* of the node's answers to an erasure is drawn. `erase_nothing` and
  `erase_partial` depend on the counts the node sent, which a write's answer
  does not carry in this model (§6 item 2); the model draws both under any
  answered erasure and the Kotlin draws one, or neither. The same holds for the
  verdict row of a checked receipt: valid, does not check, or cannot be checked
  here is one row whose words change.
* The spinner and the disabled state of the delete, enable, reset and wipe
  buttons while their request runs (`mobile.data_processing`,
  `mobile.data_enabling`, `mobile.data_starting_over`, `mobile.data_erasing_all`). Only the
  erasure is modelled as a write in flight; the other four are one-step writes
  here, which is the state space's price (the model already reaches hundreds of
  thousands of states) and not a claim that they are instant.
* Rows that carry no tag: the detail level, the endpoint, "events captured", the
  two descriptions that change with the count, the privacy summary and the page
  header. (The three `data_row_*` rows handed to a helper as a positional argument are now seen by the scan and mapped.)
* The words and the position of the switch and of the consent line. They are one tag each and no
  other instance depends on the value, so the model does not carry it and does not check them.
* What the read of the canonical peer came to. The code draws one of three lines: the peer's trust, that none is named
  yet (the device's answer), or that it couldn't be read. The model draws the three together under the loaded settings and
  carries no peer. On edition 2 no peer is read and none of the three is drawn (`readsCommunityPeer`).
* **An app that could not go on by itself.** After a Start over or an Erase everything that the device did, Android's app
  restarts itself and an iPhone's closes (section 1.1). If that fails, the page says so under `data_error` in the words of a restart that did not come back
  (`mobile.data_start_over_not_back` or `mobile.data_erase_all_not_back`, and what to do). The model leaves the page on every answered act.
* **The capture block is modelled as the edition 2 build draws it.** On edition 1 and when the edition is not
  read, the same tags are drawn from the agent's `consent_given`, and the switch writes
  `PUT /v1/my-data/accord-settings` (the fence). The edition the page read carries is for the two lines named
  above: `local_consent_revoked` is read on edition 1 only (`readsLocalRevoked`), so `data_lens_deletion_local` is
  drawn there and nowhere else.
* The capture setting's two known values (on, off) are one: both draw the same tags and the switch. The four
  endings of a capture write (done, refused, not served, no answer) and the change of its refused words by
  reason id are one `act_error` value, `capture`; the Kotlin keeps that line apart from the error line, and draws it
  under Enable too, for what Enable came to while the adapter is not loaded (the fence).
  The disabled switch and button while a capture write is in flight are not modelled.
* The delete reason's text. It is sent and nothing drawn or enabled depends on it, so the field is
  `untracked` and the delete write sends nothing in the model; it halves the state space.
* The refused erasure answer is one value, `erase_result: refused`; which failure line the Kotlin draws under
  a failed erasure (no answer, or "not on this host") is not told apart, as above.
* **How long a reset or a wipe nobody answered stays said.** Beside the two buttons the screen says "No answer: it isn't
  known whether this was done.", reads what the act would have left (the setup status for the reset, the node's key id for
  the wipe; `after_act`), draws what that read says, and keeps both acts locked until it shows that nothing happened. "Read
  it again" is there only when that read could not tell; it only reads and never sends again. In the model a refresh, or
  another act that ends with a line, takes these lines away and unlocks the two acts; the app keeps them until the next
  reset or wipe. An unanswered lens deletion is not one of these: it draws one line of its own on the sharing card
  (`txt_data_delete_no_answer`) and no other, the page is read again, and the two acts are not locked.
* The pre-fill of the agent id into the erase field.
* The receipt key's ask. The code asks it when the receipt section appears, and only an agent
  draws that section. The gate has no ask guarded by the mode, so `refresh` (agent) and
  `refresh_node` (no agent) are two acts for the one `btn_refresh`. The key is not asked again
  when the section reappears after a page load in the same press; refresh stands in for that.
* What stays after Start over and Erase everything (`txt_data_start_over_stays`, `txt_data_erase_all_stays`): each is drawn
  only when something stays (section 1.1), which follows the node's features and whether an AI assistant is here. The model
  carries neither and draws both. The ownership fact of the two confirms follows a feature too, and is the words of one fact.
* The two erase failures that are not a refusal (no answer, and "not on this host") are
  one outcome here, so `erase_failed` and `erase_not_here` are drawn together; the Kotlin draws one.
* `window`: the back arrow is drawn on wide windows only.

**The failure blocks' tags.** This screen passes `tagPrefix` to its failure blocks (`data_accord`, `data_erase`, `data_receipts_key`, `data_receipt_check`). The gate once read each as a ConfirmSheet's and invented seven tags per prefix; it now reads the helper's own template, so the real tags (`data_accord_error`, `data_erase_refused|error|not_on_this_host`, `data_receipts_key_…`, `data_receipt_check_…`) are mapped under `was:`. The ConfirmSheet slots of `delete_traces`, `reset`, `wipe_key` and `erase_traces` follow the same rule.

**The tie to the Kotlin is partial, and it says so.** Only tags containing
`data_` are scanned for this card (the surface id is `data`). `switch_consent`,
`btn_delete_traces`, `btn_enable_accord`, `btn_erase_traces`, `btn_check_receipt`,
`btn_reset_account`, `btn_wipe_signing_key`, `btn_refresh`, the `input_*` fields
and the three `community_*` tags are listed under `was:` so the rename list is
complete, but a tag added to them would not fail the scan.

```yaml csd:inputs
context: [mode]
# Set before this screen is drawn and not changed while it is.
takes: [elsewhere]
local:
  # The app is connected to another device: starting over and erasing are for the one in the person's hand (CSD-084 section 2.0).
  elsewhere:     {type: bool}
  # What the person typed. The delete reason lives on the screen above the content, so it
  # outlives a refresh; the erase fields and the pasted receipt live in their sections, which
  # are not drawn while the page loads, so they go with them.
  erase_id:      {type: text, lives_while: drawn}
  erase_reason:  {type: text, lives_while: drawn}
  pasted:        {type: text, lives_while: "drawn and mode = agent"}
  # `capture`: how the last change of the capture switch ended (txt_data_capture_write): the node took it, refused
  # it (reason id or http.N), does not serve the route (a bare 404 on the PUT), or nothing came back. One line, one
  # tag, so one value stands for the four (§2.1 leaves out). Enable and the capture change on edition 1 end in the same
  # line (the fence).
  # `refused`: the node refused a reset or a wipe. It is said beside the two buttons with its reason (txt_data_act_refused).
  # `no_answer`: a reset or a wipe nobody answered. Beside the two buttons too: "No answer: it isn't known whether this was
  # done.", what `after_act` says of it (txt_data_act_reread_result), and the two acts locked until that read shows that
  # nothing happened (§2.1 leaves out how long).
  act_error:     {type: enum, values: [none, refused, capture, no_answer], keyed_on: reason_id}
  # Whether the node's answer to the last trace erasure was a refusal (a refusal is an answer, so the write is
  # `done`); otherwise it carried counts.
  erase_result:  {type: enum, values: [none, refused]}
  # The agent's answer to the last lens-deletion request: it filed one, or it said no. `no_answer`: nothing came back, so it
  # isn't known whether it filed one.
  delete_result: {type: enum, values: [none, requested, refused, no_answer]}
reads:
  # One refresh: GET /v1/my-data/lens-identifier, then (agent) GET /v1/my-data/accord-settings,
  # then, except on edition 2, GET /v1/federation/peers. `failed` is the first one failing. The Kotlin reads them in
  # one coroutine behind one isLoading flag (DataManagementViewModel.refresh), so they are one read. A no is a failed read
  # here too (the owner's stop, an ended session, the rate limiter): the error line is then the sentence for its reason.
  #   accord: settings = 2xx; not_loaded = 404 (the adapter is not loaded, or the host has no
  #   route); failed = any other failure, and also the lens read failing before it was asked.
  page:
    via: {verb: GET, path: /v1/my-data/lens-identifier}
    of: []
    carries:
      accord:  {type: enum, values: [settings, not_loaded, failed]}
      # The capture setting on edition 2: known (on or off: the node's row, 404 being off, else the agent's capture
      # member) or not known. On and off are one tag each way, so the model keeps one. Drawn with the settings only (no accord answer, no capture block).
      capture: {type: enum, values: [known, unknown]}
      # The node's edition, which the app read when it connected (`nodeCapabilities.edition`) and a refresh goes by. Carried
      # here for two lines (§2.1); `unread` draws neither.
      edition: {type: enum, values: [one, two, unread]}
    where:
      # The peer is drawn only when the settings loaded (agent_loaded), so with any other accord answer
      # its value shows nowhere. The code reads it whatever the accord answered (§2.1 leaves out).
      - "page.accord = settings or (page.capture = unknown and page.edition = unread)"
      # On edition 1 the setting is the agent's `consent_given`, which it always sends (`TraceCaptureWire.settingOf`).
      - "page.edition != one or page.capture = known"
  # What a reset or a wipe nobody answered left behind: read at once, and again on "Read it again" (`rereadUnknownActNow`,
  # DataManagementViewModel.kt:566-588). For the reset GET /v1/setup/status: `setup_required` true is `happened`. For the
  # wipe GET /v1/federation/node-code: `key_id` is another than before the wipe (`happened`) or the same. `failed`: it could
  # not tell, because the read got no answer or was refused, or no key id was named before or after.
  after_act:
    via: {verb: GET, path: /v1/setup/status}
    of: []
    carries:
      happened: {type: bool, facet: data}
  # GET /v1/verification/keys/current, then GET /v1/verification/keys/{key_id}.pub (the agent's;
  # drawn only with an agent). refused: a non-2xx with a reason or a status other than a bare 404.
  # not_here: a bare 404 (the host has no such route). The .pub failing is a loaded key with no
  # public key drawn, not a state of the read.
  rkey:
    via: {verb: GET, path: /v1/verification/keys/current}
    of: []
    carries:
      kind: {type: enum, values: [loaded, refused, not_here], served_by: agent}
  # POST /v1/verification/deletion over the pasted text. unreadable: the text did not parse
  # (parseDeletionProof), so nothing was asked; the screen draws it at once, as an answer.
  # not_current: the proof names a key other than the agent's current one (proofKeyIsNotCurrent).
  check:
    via: {verb: POST, path: /v1/verification/deletion}
    of: [pasted]
    carries:
      kind:        {type: enum, values: [checked, refused, not_here], served_by: agent}
      unreadable:  {type: bool}
      not_current: {type: bool}
    where:
      # Only a checked proof has a key to compare.
      - "check.kind = checked or not check.not_current"
      # An unreadable text never reached the node: it names no key either.
      - "not check.unreadable or (check.kind = checked and not check.not_current)"
writes:
  # The capture switch (switch_consent) on edition 2: PUT /v1/config/traces.capture {value} on the node,
  # owner session (§2.2). The node writes one config:{key} row at self_collective (the registry's `self`),
  # signed by the node on the owner's session; CC's cell is config:{scope}, attest, confirm if it widens
  # (it does not at the owner's own collective). Nothing is sent to the agent on edition 2. §6 asks CC which
  # parameter the family has. The 0.5.x write of this switch, and Enable, are in the csd5-draft fence below.
  capture:
    via: {verb: PUT, path: /v1/config/traces.capture}
    sends: []
    row: {family: "config:{scope}", verb: attest, scope: self}
    confirm: false
  # Neither this write nor `enable` is in this block: the code's rows do not pass the laws or are
  # not known (the csd5-draft fence after csd:acts, and §6).
  # DELETE /v1/my-data/lens-traces {confirm: true, reason?} to the agent. It files a deletion request
  # with CIRISLens and revokes local consent; the client signs nothing and the answer carries no
  # row (CIRISAgent#1212). No way back from a request already made, so it is behind a sheet.
  delete:
    via: {verb: DELETE, path: /v1/my-data/lens-traces}
    sends: []
    row: null
    way_back: none
    confirm: true
  # POST /v1/system/data/reset-account, then wipe-signing-key: the node clears its own home on the
  # owner session. No row, and no way back.
  reset:
    via: {verb: POST, path: /v1/system/data/reset-account}
    sends: []
    row: null
    way_back: none
    confirm: true
  wipe:
    via: {verb: POST, path: /v1/system/data/wipe-signing-key}
    sends: []
    row: null
    way_back: none
    confirm: true
  # POST /v1/federation/erase-agent-traces {agent_id_hash, reason} on the node. The node's persist
  # emits the hard_case:trace_erasure row; the client does not author it and is not told its id.
  # way_back: none. The card's own prose does not say an erasure cannot be undone; the sheet's third fact does
  # (`data_erase_fact_signer`: "This cannot be undone."), and CC's ruling names an erasure of the person's own data.
  erase:
    via: {verb: POST, path: /v1/federation/erase-agent-traces}
    sends: [erase_id, erase_reason]
    row: null
    way_back: none
    confirm: true
    in_flight: true
defs:
  drawn:        "page = ok or page = failed"
  agent_loaded: "mode = agent and page = ok and page.accord = settings"
  can_enable:   "mode = agent and page = ok and page.accord = not_loaded"
  accord_error: "mode = agent and (page = failed or (page = ok and page.accord = failed))"
  key_loaded:   "mode = agent and rkey = ok and rkey.kind = loaded"
  checked:      "mode = agent and check = ok and check.kind = checked and not check.unreadable"
  unreadable:   "mode = agent and check = ok and check.unreadable"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/DataManagementScreen.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/StartOverOrErase.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/DataErasureSections.kt
instances:
  - id: page
    primitive: StateBlock
    of: page
    states:
      # Nobody has asked for the page yet: nothing is drawn under the bar. Opening it asks (`enter`).
      idle:      "page = idle"
      loading:   "page = pending"
      error:     "page = failed"
      populated: "page = ok"
    was: {loading: data_loading, populated: data_loaded, error: data_error}
  # A reset or a wipe the node refused, with its reason, beside the two buttons: nothing was erased (section 1.1).
  - {id: reset_elsewhere, primitive: FieldRow, present: "drawn and elsewhere"}
  - {id: act_refused, primitive: FieldRow, present: "act_error = refused"}
  # A wipe or reset nobody answered: title and line, then what the read of what it left says (being read, it happened, it
  # did not, couldn't be read).
  - {id: act_no_answer_title, primitive: FieldRow, present: "act_error = no_answer"}
  - {id: act_no_answer, primitive: FieldRow, present: "act_error = no_answer"}
  - {id: act_reread_result, primitive: FieldRow, present: "act_error = no_answer"}
  # The sharing card.
  - {id: sharing, primitive: CardShell, present: drawn}
  - {id: accord_absent, primitive: FieldRow, present: "drawn and mode = node", was: data_accord_not_on_this_node}
  # The failure blocks' tags (data_accord_error, data_erase_refused, data_erase_error, data_erase_not_on_this_host,
  # data_receipts_key_*, data_receipt_check_*) are built from a tagPrefix; the scan reads them, so each row has its `was:`.
  - {id: accord_error, primitive: FieldRow, present: accord_error, was: data_accord_error}
  - {id: lens_identifier, primitive: FieldRow, of: page, present: agent_loaded, was: data_row_lens_identifier}
  - {id: events_sent, primitive: FieldRow, of: page, present: agent_loaded, was: data_row_events_sent}
  - {id: events_queued, primitive: FieldRow, of: page, present: agent_loaded, was: data_row_events_queued}
  # The capture block (edition 2 build; on edition 1 and unknown the same tags are drawn from consent_given, §2.1 leaves out).
  # NOT KNOWN draws its own words and no switch, only the re-read button.
  - {id: capture_state, primitive: FieldRow, of: page, present: agent_loaded}
  - {id: capture_on_node, primitive: FieldRow, present: "agent_loaded and page.edition = two"}
  - {id: capture_write, primitive: FieldRow, present: "act_error = capture"}
  - {id: community_trust, primitive: CardShell, present: agent_loaded, was: community_trust_section}
  # One of these three, and none on edition 2 (§2.1 leaves out): the peer's trust, that none is named, that it wasn't read.
  - {id: community_peer, primitive: FieldRow, of: page, present: "agent_loaded and page.edition != two", was: community_peer_state}
  - {id: community_pending, primitive: FieldRow, of: page, present: "agent_loaded and page.edition != two", was: community_pending}
  - {id: community_peer_unread, primitive: FieldRow, present: "agent_loaded and page.edition != two"}
  - {id: community_consent, primitive: FieldRow, of: page, present: agent_loaded, was: community_consent_state}
  - {id: delete_reason, primitive: Field, untracked: true, present: agent_loaded, was: input_delete_traces_reason}
  # The agent's answer to the deletion request: REQUESTED, never done (CIRISAgent#1212).
  - {id: delete_requested, primitive: FieldRow, present: "agent_loaded and delete_result = requested", was: data_lens_deletion_requested}
  - {id: delete_status, primitive: FieldRow, present: "agent_loaded and delete_result = requested", was: data_lens_deletion_status}
  - {id: delete_lens, primitive: FieldRow, present: "agent_loaded and delete_result = requested", was: data_lens_deletion_lens}
  # Edition 1 only (DataManagementScreen.kt:668): on edition 2 the member is always false and the deletion leaves capture as it was.
  - {id: delete_local, primitive: FieldRow, present: "agent_loaded and delete_result = requested and page.edition = one", was: data_lens_deletion_local}
  - {id: delete_sla, primitive: FieldRow, present: "agent_loaded and delete_result = requested", was: data_row_deletion_sla}
  - {id: delete_no_answer, primitive: FieldRow, present: "agent_loaded and delete_result = no_answer"}
  # Its reason in words, once: the bundle's sentence, else what the AI assistant said itself; never a status.
  - {id: delete_refused, primitive: FieldRow, present: "agent_loaded and delete_result = refused", was: data_lens_deletion_refused}
  # Assistant 3.1.3 answers 200 `success: false`, `status: not_sent`: it asks nobody, because it can't ask other machines
  # (`routes/my_data.py`). Drawn in place of the line above, which would say that it failed: nothing was sent, this version
  # can't ask, and the owner can erase what is on this device. The model counts both as `refused`.
  - {id: delete_not_sent, primitive: FieldRow, present: "agent_loaded and delete_result = refused", was: txt_data_lens_not_sent}
  - id: delete_sheet
    primitive: ConfirmSheet
    while: "agent_loaded"
    shows: []
    confirm:
      - issue: delete
        on_ok:      [{set: {delete_result: requested, act_error: none}}, {ask: page}, {drop: [check, after_act]}]
        on_refused: [{set: {delete_result: refused, act_error: none}}, {drop: [after_act]}]
        # No answer is not a refusal: it says so (txt_data_delete_no_answer, and no other line), and the page is read again.
        on_fail:    [{set: {delete_result: no_answer, act_error: none}}, {ask: page}, {drop: [check, after_act]}]
    was: {root: sheet_delete_traces, confirm: btn_delete_traces_confirm, cancel: btn_delete_traces_cancel}
  # The erasure section, on every build.
  - {id: erase_section, primitive: CardShell, present: drawn, was: data_erase_traces_section}
  - {id: erase_reaches, primitive: FieldRow, present: drawn, was: data_erase_reaches}
  - {id: erase_does_not_reach, primitive: FieldRow, present: drawn, was: data_erase_does_not_reach}
  - {id: erase_self_blocked, primitive: FieldRow, present: drawn, was: data_erase_self_blocked}
  # With an AI assistant and a lens record that is not its own (no federation_consents: a node before 0.7.6 answered
  # with this device's), the id could not be read and the person types it. The record's members are not in the model,
  # so it is drawn under every page with an agent (§2.1 leaves out).
  - {id: erase_id_unread, primitive: FieldRow, present: "drawn and mode = agent", was: txt_data_erase_id_unread}
  - {id: erase_id, primitive: Field, var: erase_id, present: drawn, was: input_erase_agent_id_hash}
  - {id: erase_reason, primitive: Field, var: erase_reason, present: drawn, was: input_erase_reason}
  - {id: erase_working, primitive: FieldRow, of: erase, present: "drawn and erase = pending", was: data_erase_working}
  # Counts and words from the node's own answer. Which of nothing / partial / neither is drawn depends
  # on the answer's counts, which the model does not carry (CSD5.md §6 item 2): both are under `answered`.
  - {id: erase_nothing, primitive: FieldRow, present: "drawn and erase = done and erase_result = none", was: data_erase_nothing}
  - {id: erase_partial, primitive: FieldRow, present: "drawn and erase = done and erase_result = none", was: data_erase_partial}
  - {id: erase_outcome, primitive: FieldRow, present: "drawn and erase = done and erase_result = none", was: data_erase_result_outcome}
  - {id: erase_trace_events, primitive: FieldRow, present: "drawn and erase = done and erase_result = none", was: data_erase_result_trace_events}
  - {id: erase_llm_calls, primitive: FieldRow, present: "drawn and erase = done and erase_result = none", was: data_erase_result_llm_calls}
  - {id: erase_detections, primitive: FieldRow, present: "drawn and erase = done and erase_result = none", was: data_erase_result_detections}
  - {id: erase_erased_at, primitive: FieldRow, present: "drawn and erase = done and erase_result = none", was: data_erase_result_erased_at}
  - {id: erase_scope_note, primitive: FieldRow, present: "drawn and erase = done and erase_result = none", was: data_erase_result_scope_note}
  - {id: erase_receipt, primitive: FieldRow, present: "drawn and erase = done and erase_result = none", was: data_erase_result_receipt}
  - {id: erase_refused, primitive: FieldRow, present: "drawn and erase = done and erase_result = refused", was: data_erase_refused}
  - {id: erase_failed, primitive: FieldRow, present: "drawn and erase = failed", was: data_erase_error}
  # The node's host has no such route (TraceErasureState.Failed(NotOnThisHost)): one of the two lines under `failed`.
  # The model cannot tell the two failures apart and draws both under `failed` (§2.1 leaves out).
  - {id: erase_not_here, primitive: FieldRow, present: "drawn and erase = failed", was: data_erase_not_on_this_host}
  - id: erase_sheet
    primitive: ConfirmSheet
    while: "drawn"
    shows: [erase_id]
    confirm:
      - issue: erase
        on_ok:      [{set: {erase_result: none}}]
        on_refused: [{set: {erase_result: refused}}]
        # No answer re-reads the page (the counters).
        on_fail:    [{set: {erase_result: none}}, {ask: page}, {drop: [check]}]
    was: {root: sheet_erase_traces, confirm: btn_erase_traces_confirm, cancel: btn_erase_traces_cancel}
  # The receipt section, with an agent only.
  - {id: receipts_section, primitive: CardShell, present: "drawn and mode = agent", was: data_receipts_section}
  - {id: receipts_none_issued, primitive: FieldRow, present: "drawn and mode = agent", was: data_receipts_none_issued}
  - id: receipt_key
    primitive: StateBlock
    of: rkey
    present: "drawn and mode = agent"
    states:
      loading:          "rkey = pending"
      error:            "rkey = failed"
      refused:          "rkey = ok and rkey.kind = refused"
      not_on_this_node: "rkey = ok and rkey.kind = not_here"
      populated:        "rkey = ok and rkey.kind = loaded"
    was:
      loading: data_receipts_key_loading
      error: data_receipts_key_error
      refused: data_receipts_key_refused
      not_on_this_node: data_receipts_key_not_on_this_host
  - {id: receipt_key_id, primitive: FieldRow, of: rkey, present: "drawn and key_loaded", was: data_receipts_key_id}
  - {id: receipt_key_algorithm, primitive: FieldRow, of: rkey, present: "drawn and key_loaded", was: data_receipts_key_algorithm}
  - {id: receipt_public_key, primitive: FieldRow, of: rkey, present: "drawn and key_loaded", was: data_receipts_public_key}
  - {id: receipt_proof, primitive: Field, var: pasted, present: "drawn and mode = agent", on_change: [{drop: [check]}], was: input_deletion_proof}
  - id: receipt_check
    primitive: StateBlock
    of: check
    present: "drawn and mode = agent and check != idle and not unreadable"
    states:
      loading:          "check = pending"
      error:            "check = failed"
      refused:          "check = ok and check.kind = refused"
      not_on_this_node: "check = ok and check.kind = not_here"
      populated:        "check = ok and check.kind = checked"
    was:
      loading: data_receipt_checking
      error: data_receipt_check_error
      refused: data_receipt_check_refused
      not_on_this_node: data_receipt_check_not_on_this_host
  - {id: receipt_unreadable, primitive: FieldRow, present: "drawn and unreadable", was: data_receipt_unreadable}
  - {id: receipt_verdict, primitive: FieldRow, of: check, present: "drawn and checked", was: data_receipt_verdict}
  - {id: receipt_key_not_current, primitive: FieldRow, of: check, present: "drawn and checked and check.not_current", was: data_receipt_key_not_current}
  - {id: receipt_deletion_id, primitive: FieldRow, of: check, present: "drawn and checked", was: data_receipt_deletion_id}
  - {id: receipt_subject, primitive: FieldRow, of: check, present: "drawn and checked", was: data_receipt_subject}
  - {id: receipt_deleted_at, primitive: FieldRow, of: check, present: "drawn and checked", was: data_receipt_deleted_at}
  - {id: receipt_records, primitive: FieldRow, of: check, present: "drawn and checked", was: data_receipt_records}
  - {id: receipt_signed_by, primitive: FieldRow, of: check, present: "drawn and checked", was: data_receipt_signed_by}
  - {id: receipt_checked_at, primitive: FieldRow, of: check, present: "drawn and checked", was: data_receipt_checked_at}
  # Start over (reset) and Erase everything (wipe), in one section (section 1.1): the line that helps a person choose, and
  # what stays under each name.
  - {id: over_helper, primitive: FieldRow, present: drawn}
  - {id: start_over_stays, primitive: FieldRow, present: drawn}
  - {id: erase_all_stays, primitive: FieldRow, present: drawn}
  - id: reset_sheet
    primitive: ConfirmSheet
    shows: []
    confirm:
      - issue: reset
        on_ok:      [{leave: true}]
        on_refused: [{set: {act_error: refused}}, {drop: [after_act]}]
        on_fail:    [{set: {act_error: no_answer}}, {ask: after_act}]
    was: {root: sheet_reset, fact_1: reset_fact_1, fact_2: reset_fact_2, fact_3: reset_fact_3, note: reset_note, confirm: btn_reset_confirm, cancel: btn_reset_cancel}
  - id: wipe_sheet
    primitive: ConfirmSheet
    shows: []
    confirm:
      - issue: wipe
        on_ok:      [{leave: true}]
        on_refused: [{set: {act_error: refused}}, {drop: [after_act]}]
        on_fail:    [{set: {act_error: no_answer}}, {ask: after_act}]
    was: {root: sheet_wipe_key, fact_1: wipe_key_fact_1, fact_2: wipe_key_fact_2, fact_3: wipe_key_fact_3, note: wipe_key_note, confirm: btn_wipe_key_confirm, cancel: btn_wipe_key_cancel}
```

```yaml csd:acts
acts:
  # Always pressable (btn_refresh has no `enabled`). The key is asked from the receipt section's own
  # appearance, which the gate cannot write; the refresh stands in for it (§2.1 leaves out).
  # The receipt check goes with the pasted text: the section isn't drawn while the page is read, and leaving it
  # drops both (`DeletionReceiptSection`, onDispose).
  - {id: refresh, present: "mode = agent", effect: [{ask: page}, {ask: rkey}, {drop: [check, after_act]}, {set: {act_error: none}}], was: btn_refresh}
  # The same button without an agent: the receipt section is not drawn, so no key is asked. Two acts stand
  # for one button because the gate has no ask guarded by the mode.
  - {id: refresh_node, present: "mode = node", effect: [{ask: page}, {drop: [after_act]}, {set: {act_error: none}}], was: btn_refresh}
  # The switch is drawn when the setting is known; the re-read button instead when it is not.
  - id: toggle_capture
    present: "agent_loaded and page.capture != unknown"
    effect:
      - issue: capture
        # Any end of the write re-reads the page.
        on_ok:      [{set: {act_error: capture}}, {ask: page}, {drop: [check, after_act]}]
        on_refused: [{set: {act_error: capture}}, {ask: page}, {drop: [check, after_act]}]
        on_fail:    [{set: {act_error: capture}}, {ask: page}, {drop: [check, after_act]}]
    was: switch_consent
  - {id: capture_reread, present: "agent_loaded and page.capture = unknown", effect: [{ask: page}, {drop: [check]}], was: btn_capture_reread}
  # Only when the read of what the act left could not tell (StartOverOrErase.kt:298).
  - {id: reread_act, present: "act_error = no_answer and after_act = failed", effect: [{ask: after_act}], was: btn_data_act_reread}
  - id: delete_open
    present: agent_loaded
    effect: [{open: delete_sheet}]
    was: btn_delete_traces
  - id: erase_open
    present: drawn
    enabled: "erase_id != blank and erase_reason != blank and erase != pending"
    reason: mobile.data_erase_reason_placeholder
    effect: [{open: erase_sheet}]
    was: btn_erase_traces
  - id: check_receipt
    present: "drawn and mode = agent"
    enabled: "pasted != blank and check != pending"
    reason: mobile.data_receipts_paste_placeholder
    effect: [{ask: check}]
    was: btn_check_receipt
  # Connected to another: back to the one in the person's hand, where both are.
  - {id: this_device, present: "drawn and elsewhere", effect: [{leave: true}], was: btn_data_this_device}
  - id: reset_open
    present: "drawn and not elsewhere"
    enabled: "act_error != no_answer or (after_act = ok and not after_act.happened)"
    reason: mobile.data_act_no_answer
    effect: [{open: reset_sheet}]
    was: btn_reset_account
  - id: wipe_open
    present: "drawn and not elsewhere"
    enabled: "act_error != no_answer or (after_act = ok and not after_act.happened)"
    reason: mobile.data_act_no_answer
    effect: [{open: wipe_sheet}]
    was: btn_wipe_signing_key
```

**Draft, not gated: the sharing switch and Enable.** This fence is not a `csd:` block,
so `check_csd5.py` does not read it. The two writes are here as the code does them
today. The first has no scope that can be stated, the second breaks a law, and the
gated blocks must not carry a row the code does not put or a guard weakened to pass.

```yaml csd5-draft
writes:
  # PUT /v1/my-data/accord-settings {consent_given} to the AGENT (edition 1: the same switch_consent;
  # edition 2 sends nothing to the agent). The view model's own comment says the call re-emits or withdraws
  # consent:community_trust:v1; the cell is attest, owner, widens by_scope, confirm if_widens.
  # The scope the agent places it at is not stated by anything this card could read (CIRISAgent):
  # §6 O7. The edition-2 row (consent:state:{stance} at self, POST / DELETE
  # /v1/self/consent/capacity-analysis) is not called by any code (§2.2).
  share:  {sends: [], row: {family: "consent:community_trust", verb: attest, scope: "?"}, confirm: false}
  # POST /v1/system/adapters/{} (ciris_accord_metrics) to the agent, then, on 0.5.x, authorFederationConsent:
  # POST /v1/federation/consent, whose audience defaults to the federation: a consent:replication:v1
  # grant at the federation in one step. The cell (attest, widens by_scope, confirm if_widens) puts a
  # confirm in front of it, and the button has none: L6 FAILS. Left as built (§6 0.5.x).
  enable: {sends: [], row: {family: "consent:replication:{version}", verb: attest, scope: federation}, confirm: false}
acts:
  # Both end in the capture line (txt_data_capture_write): a no with its reason, or no answer, and then the page is read
  # again because it may have been done. After one the AI assistant took, the page that is read again says it.
  - id: toggle_share
    present: agent_loaded
    effect:
      - issue: share
        on_ok:      [{ask: page}]
        on_refused: [{set: {act_error: capture}}, {ask: page}]
        on_fail:    [{set: {act_error: capture}}, {ask: page}]
    was: switch_consent
  - id: enable_adapter
    present: can_enable
    effect:
      - issue: enable
        on_ok:      [{ask: page}]
        on_refused: [{set: {act_error: capture}}]
        on_fail:    [{set: {act_error: capture}}, {ask: page}]
    was: btn_enable_accord
```

### 2.2 On a 0.6 node (edition 2)

A 0.6 node says `"edition": 2` on `GET /v1/federation/conformance`; the client
reads it in `NodeEdition` (`nodeCapabilities.edition` in `CIRISApp`) and gates
v62 paths on it, never on a version string. The Data screen and its view model are
given it (`CIRISApp.kt:1894`, `:4070`); what they don't do on edition 2 yet is a code
gap each (§2.3). What is written
here is **read from source** (CIRISServer `eb88049b`, `src/capacity_consent.rs`,
`src/traces/share.rs`, `src/federation_admin.rs`, `src/system_data.rs`,
`src/auth/erasure.rs`) and from the agent owner's word for the agent's 0.6
branch (unreleased, 2026-12-04; the agent's source was not read for this
card). Nothing was observed on a running 0.6 node.

**Capture and sharing are two settings.** On edition 2 the owner grants and revokes the
analysis of this agent's traces on the NODE (*sharing*, a signed row), and turns trace
capture on or off on the node too (*capture*, `traces.capture`). The agent no longer does
either. The code makes `switch_consent` the CAPTURE switch on edition 2 and offers no
sharing switch (the model's `toggle_capture` is that switch; gaps `capture-switch-missing`,
`sharing-switch-writes-agent`). Capture is never worded as sharing: on edition 2 the community
line says the stance is not known until it is read (gap `sharing-stance-not-read`). Manage Consent
(CSD-053) and Add Federation ID (CSD-086) link to `switch_consent` by that name; what it
switches on edition 2 is capture. **The agent's side is committed, provisional (CIRISAgent), not yet run on a node:** capture moved to the node. `PUT /v1/my-data/accord-settings` answers 409 whenever the request carries `consent_given` and changes nothing else in it; the body is `CaptureSwitchRefusalBody`, `{detail: {error: "capture_switch_is_node_config", message, config_key: "traces.capture", route: "/v1/config/traces.capture", requested: true|false, switch: "on"|"off"|"unset"|"unreadable"}}`. `trace_level` alone is sent as before. `DELETE /v1/my-data/lens-traces` still answers 200 and still requests deletion, but no longer turns capture off, and its `local_consent_revoked` is always false. `federation_consents.capture` is true, false or null (the switch could not be read). The node's route is in the candidate wheel and is written below. Setup complete answers 200 with `trace_capture_not_applied` (the same object) when the wizard asked for traces and the switch is not on (CSD-082). The client follows it: on edition 2 it sends the agent nothing, it reads that 409 as "set on the node" and writes there, it reads `local_consent_revoked` on edition 1 only, and capture is on, off or not known. Which of the two
is shown under which words is §6 O2.

The capture block as built: the setting is read (the node's row first, 404 being off; else the agent's `federation_consents.capture`; else *not known*). A known setting draws the switch, with the line "on" or "off" beside it. *Not known* draws its own words and a "Read it again" button and **no switch**, because a switch would read as off. After any change the screen asks again and shows what the node says, not what was asked. The write ends in one of four ways, drawn as one line with its reason id (or HTTP status) when refused: done, refused, the node does not serve the route (a bare 404 on the PUT), or no answer. The node's sentence is never shown. New tags: `txt_data_capture_state`, `txt_data_capture_on_node` (edition 2 only), `txt_data_capture_write`, `btn_capture_reread`; new keys `mobile.data_traces_not_known`, `data_community_consent_not_known`, `data_capture_on_node`, `data_capture_reread`, `data_capture_write_done|refused|not_served|no_answer`.

| | |
|---|---|
| route | `GET`, `POST`, `DELETE /v1/self/consent/capacity-analysis`, on the node (`src/capacity_consent.rs`, merged in `src/contacts_chat.rs`). Owner session. No request body is read |
| answer, 200 | `{scope: "analyze:capacity", for_key: <the identity reference of the key that signs this node's traces>, stance: "granted" \| "revoked" \| "expired" \| "unspecified", row: <the written row's id> \| null}`. `row` is null on `GET`, and on a `POST` or `DELETE` that wrote nothing because the stance already stood (a repeat is not an error) |
| the row | `POST` writes the owner's `consent:state:granted:v1` (scope `analyze:capacity`) for that key; `DELETE` writes `consent:state:revoked:v1`; both signed by the owner's own key, placed at the owner's own collective (`self`) |
| what it does | While the stance is `granted`, every captured trace is also shared (`src/traces/share.rs`, `share_if_consented`). The row names this node's own trace key as the one whose traces are shared, and the node is the one that reads it |
| refusals (all `{error, reason_id}`) | 401 `auth.owner_gate.missing_bearer`, 401 `auth.owner_gate.invalid_session`, 403 `auth.owner_gate.not_owner`, 403 `auth.owner_gate.node_unowned`, 503 `auth.owner_gate.store_unavailable`, 503 `auth.owner_gate.no_self_identity` · **409 `consent.single_key_node`** (this node and its agent are one key: no separate agent whose traces could be shared; also on `GET`) · **403 `community.author_signer_unavailable`** (`POST` and `DELETE`: the node holds no key it can sign the owner's row with) · 403 `consent.consent_signer_not_owner` (the key holds no owner binding over the agent) · 409 `consent.consent_row_invalid`, 409 `consent.consent_put_refused` · 503 `consent.<kind>` for `consent_unreadable`, `consent_sign_failed`, `trace_signer_unreadable`, `node_unreadable`, and `federation_invalid_argument` (the node has no composite signer to share with; the id is persist's own error kind passed through, so `consent.<kind>` may carry other persist kinds and the screen draws what arrives) |
| who may call | a bearer session whose role is SYSTEM_ADMIN with full access (`src/contacts_chat.rs`); not loopback-only. `POST` and `DELETE` open the owner's pen before the single-key check, so a node that cannot wield the owner key answers 403 `community.author_signer_unavailable` even on a single-key node |
| how each refusal is drawn (W2) | 409 `consent.single_key_node`: the single-key sentence and no switch. 403 `community.author_signer_unavailable`: the act-refused line (English exists: "This node cannot sign as you right now…"). A stance read that fails or is refused draws no switch and says the stance is unknown; it is never drawn as "off", because a grant may stand |
| edition gate | Call it only on edition 2. A 0.5.x node has no such route; there the switch stays the agent's `PUT /v1/my-data/accord-settings` |

**What the agent says on its 0.6 branch** (agent owner's word):

| member of `federation_consents` | 0.6-branch agent | 0.5-era agent |
|---|---|---|
| `capture` | present | not stated |
| `stance` | `"granted"`, `"revoked"`, `"expired"`, `"unspecified"`, or null when unreadable | **absent** |
| `analyze` | true only when `stance` is `"granted"` | not stated |
| `aligned` | present; what it says is not stated | not stated |
| `replication`, `canonical` | **gone** | present |

Tell the two shapes apart by members: the key `stance` present (a word or null)
is the 0.6 branch; `replication` or `canonical` present and no `stance` is a
0.5-era agent. The whole object may be null on either. `GET
/v1/system/runtime/delivery-receipt` is removed on the 0.6 branch, and
`SetupCompleteRequest.trace_analyze` is accepted and ignored.

**Checked against the agent's provisional 0.6 OpenAPI** (`openapi-agent-0.6-branch-9c6d0b407.json`; unverified (CIRISAgent, provisional), not run on a released wheel): there is no `delivery-receipt` path under `/v1/system/runtime`. `GET /v1/my-data/lens-identifier` is declared with the untyped `StandardResponse`, so `federation_consents` and its members are NOT in the document and rest on the agent owner's word. The capture toggle is, in this document, still `PUT /v1/my-data/accord-settings` with body `AccordSettingsUpdate {consent_given: bool|null, trace_level: generic|detailed|full_traces|null}` (its answer is untyped). `GET /v1/my-data/accord-settings`, `DELETE /v1/my-data/lens-traces {confirm, reason<=500}` and the `/v1/verification/*` routes are still declared. So O5 narrows to the answer shapes, which the document does not give.

**The node's capture switch** (server owner's word; routes in candidate wheel 25e82372; edition 2; read from the owner's answer, not from source):

| | |
|---|---|
| routes | `PUT /v1/config/traces.capture {value, reason?}`; `GET /v1/config/traces.capture`; `POST /v1/config {key, value, scope?}`; also `GET /v1/config[?prefix=]` and `DELETE /v1/config/{key}`. Any leaf key, no allow-list; for `traces.capture` the value is `true` or `false` |
| answer, 200 | the entry `{key, value, version, updated_by, scope, previous_version}`; `version` starts at 1. `GET /v1/config` answers an object keyed by config key, each value an entry |
| unset | `GET` answers **404, and that is off** (also after a `DELETE`): not an error to draw |
| who may call | the owner's session, from the network or loopback alike; the node must have an owner; reads need the same session. A delegated session writes config only when the owner's grant allows `config_write`, otherwise 403. **Next wheel, `traces.capture` only:** the owner's own session only; a delegate answers 403 `config.delegated_session` (server owner's word, next wheel) |
| refusals today | `{error: "<sentence>"}` only, no `reason_id`. Observed on the candidate with no owner and no session: `GET` answered 403 `{error}` ("no responsible party…") |
| refusals, next wheel (server owner's word, next wheel; statuses unchanged) | 401 `config.missing_bearer`, 401 `config.invalid_session`, 403 `config.not_owner`, 403 `config.node_unowned`, 403 `config.delegated_session` (`traces.capture`) / `config.delegation_denied` (other keys), 400 `config.bad_request`, 404 `config.not_set`, 409 `config.owner_row_in_force`, 409 `config.key_undecided`, 500 `config.write_failed`, 503 `config.store_unavailable` |
| the row | one `config:{key}` row per write, at `self_collective` (not federation, not commons), signed by the node's own key, replacing the node's previous row for that key; the owner's session authorises it and the owner's key does not sign. On an agent install the signer is the node's key (the engine's key today; fixed next wheel) |
| the triple | route `PUT /v1/config/{key}` · cell `config:{scope}` attest, roles owner or self, widens by scope, confirm if it widens (so none at the owner's own collective) · server row `config:{key}` at `self_collective` |

Two things for CIRISConstitution (not this card's to settle): the cell's family is `config:{scope}` and the server writes `config:{key}`, so which parameter the family has is open; and the server's row *replaces* the node's previous row for the key, which the pinned cells read as a `supersede` by the author, while the cell offered for a config row names `attest` and `withdraw` (a `DELETE` that makes the key unset is a `withdraw` or a row that says off, which the server owner did not say).

**What this screen reads of those.** `federation_consents.capture` (true, false or null) is read
from the lens-identifier answer, as the fallback when the node's own row cannot be read; the
other members are not read. The lens identifier is also used for `agentIdHash` (the erase field's
pre-fill); the delivery receipt is not called anywhere in the client (CSD-030 lists it as
"live, not called", which stops being true of the agent and needs its row
changed there). The correct behaviour on edition 2: the capture switch and the
"not sharing" line are drawn from the capture setting itself, `federation_consents.capture`
on the agent and the node's `GET /v1/config/traces.capture` (404 is off), and a value that is
null or unreadable is drawn as not known, never as off. The sharing line shows the stance the
node answered to `GET /v1/self/consent/capacity-analysis`, because the node is where that row
is written; the agent's `stance` is a second-hand copy that may be null. Whether the screen also
shows `aligned` is §6 O3.

**Where else the words `replication` and `canonical` are read, none of them
this card's.** The setup wizard reads the *node's* consent disclosure
(`GET /v1/setup/consent-disclosure`, grants `replication` and `analyze`,
`SetupScreen.kt`, CSD-082); Manage Consent's "replication" row is node-to-node
peering (`consent:replication`, CSD-053) and stays; the node switcher and
`ConsentObjectsViewModel` use `FederationConsentScopes`. The agent's change does
not reach them.

**The rest of the screen on edition 2** (read from source):

* *Erasure.* `POST /v1/federation/erase-agent-traces` is mounted, and its
  handler keeps a **501 `erasure_not_in_62`** arm for when the store answers
  `Unsupported` (`src/federation_admin.rs`, the arm after the persist call;
  the server's own text: persist 62.0 does not erase, "erasure returns after the
  tag"). Its REV12 note says persist `14132457` restored
  `delete_traces_for_agent_id_hash`, and the persist the server builds against (v62.0.4, and 62.0.5 in its patch) implements it on both backends with no `Unsupported` arm (read from source, not run). Whether 0.6.0 answers 501 is §6 O4. The handler also answers 400 `{error}` (blank fields, bad body) and 500 `{error: "erasure failed: …"}`. The screen draws the
  501 as its sentence alone (`data_erase_refused`, `erasure_not_in_62`: "Erasing this isn't available on this device yet."),
  as every refusal of an erasure whose id the bundle has words for, except who may erase (401, 403), which is this page's own sentence.
  `POST /v1/auth/erasure` has the same arm and answers 501
  `auth.signed_request_awaits_persist` before it, for a signed request.
* *Start over and Erase everything* (section 1.1). `POST /v1/system/data/reset-account` and
  `/wipe-signing-key` are mounted (`src/system_data.rs`), same owner gate, same
  answers. The node answers both itself, with or without an AI assistant.

**Start over and Erase everything, what the client says** (what the two are is
section 1.1; this is what is said on which node. `resetSaid` in
`StartOverOrErase.kt`; `ActOutcomeSheet` and `ResetCheckSheet` in `ResetSheets.kt`, the second drawn by the app over
whatever screen the start opens; `ResetCheck.kt`;
`ResetWipeFactsTest`). A node can answer a reset with success and leave the
data on the device, so the client says what the node's answer says and then
checks what the node answers after the restart. It reads features and answers,
never a version.

* *Before the press, on a node that lists `node:reset-clears-assistant-files`.*
  Node-only: nothing is added. With an AI assistant, What changes adds, in a
  person's words, what goes: the chats, memories and settings, the AI provider
  key and its choices, the logs and older archived data
  (`mobile.data_assistant_files_removed`), and the page and the note say that
  skills the person imported stay on this device
  (`mobile.data_imported_skills_stay`). What the node removes and keeps, file by
  file, is section 1.1's last table.
* *Before the press, on a node without it.* The line under each name and the
  confirm's note (`reset_note` / `wipe_key_note`) say, in this order:
  - this version of CIRIS on this device may not remove its data (chats,
    memories, settings) and the app checks afterwards
    (`mobile.data_reset_may_not_remove`). On a Windows desktop it says instead
    that the data will not be removed until CIRIS is updated
    (`mobile.data_reset_will_not_remove`, `isWindowsDesktop`);
  - with an AI assistant, that the AI provider key and the logs stay
    (`mobile.data_assistant_files_stay`), and that imported skills stay
    (`mobile.data_imported_skills_stay`);
  - on Erase everything, that the key is removed even where the data stays
    (`mobile.data_wipe_key_goes_anyway`).
* *The answer* (`sheet_data_act_leftover`, not in the model: §2.1 leaves the reset's answer out, as it leaves out its rows; the paths are `data.not_removed`, and
  `data.message` is a detail line, never parsed):
  - `not_removed` names paths and `finishes_on_restart` is true: "This
    finishes when CIRIS restarts", never "done"; Continue
    (`btn_data_act_leftover_continue`) goes on to the restart;
  - `not_removed` names paths without it: "These stayed", listing them; then
    the restart;
  - `success` false in an answer: "Starting over did not complete" / "The erase
    did not complete"; OK closes it and nothing restarts;
  - a refusal: nothing was erased (section 1.1);
  - an empty or absent list: the restart, as before.
* *After the restart* (`ResetCheck`, armed when the act is answered, with the
  session from before kept in secure storage until the check, and with it the
  device that issued it: the session is sent to that device only, and where it
  isn't known the check could not be made). Once the node
  says whether this is a first run, the old session is asked about
  (`GET /v1/auth/me`). Then:
  - a first run and the old session refused: "Starting over is done. This
    device is ready to set up." / "The erase is done. This device is ready to
    set up, with a new key." (`sheet_reset_check`). It does not say "everything
    was erased": imported skills may be there still;
  - not a first run, or the old session still accepted: that starting over (the
    erase) did not remove the data on this device, and to update CIRIS on it and
    do it again, in the danger colour, with which of the two reasons it was
    (`sheet_reset_check_not_done`, `txt_reset_check_verdict`, `txt_reset_check_why`);
  - the old session's answer unreadable: that it could not be checked, never
    done;
  - the node not answering at all: the start says that CIRIS on this device
    did not come back after starting over (after the erase)
    (`mobile.data_start_over_not_back`, `mobile.data_erase_all_not_back`), and the check stays due. A
    0.7.6 node that could not finish clearing refuses to start and says why on
    its console. On a desktop that started the process, the last lines the app
    kept of that console (`PythonRuntime.recentOutput`) are shown under it as
    they are, never parsed. Otherwise it says what to do: on a desktop, close
    every CIRIS window or restart the computer and open CIRIS again; on a phone,
    close CIRIS and open it again, or restart this device. The client does not
    read `reset_pending.json`.
* *A CIRIS this app did not start* (its address is not this machine's:
  `hostedElsewhere`, `isLoopbackUrl`; a device someone else runs, in a
  container):
  - Its AI provider key comes from the container's environment, which no
    reset or wipe removes. With the word, What changes names what goes without
    the key (`mobile.data_assistant_files_removed_remote`). With or without the
    word, the note says the key may be set by whoever runs it, and is then not
    removed (`mobile.data_provider_key_remote`). "Will not" is said only of
    this machine's Windows.
  - After either act its process exits and stays down until its operator
    starts it, and the new claim PIN is only inside. So when nothing answers,
    the start says "CIRIS has stopped. Start it again to set it up. If someone
    else runs it for you, contact them: they have to start it and give you the
    new claim PIN" (`mobile.data_check_stopped_remote`), never a failed reset.
    The check stays due.
  - When it comes back, the check ignores `is_first_run` and `setup_required`:
    a hosted CIRIS takes its settings from its container's environment and
    answers false to both always, even new. If the old session is still
    accepted, it is the danger verdict. If the old session is refused and
    `GET /v1/auth/signin-state` says `claimed: false`, it is done. A refused
    session with `claimed: true` is asked again (three reads, two seconds
    apart): a node that cannot read its store answers true. If it is still
    true, the check says it could not be confirmed, never failed and never
    done (`ResetCheck.check(remote = true)`, `CIRISApiClient.signinClaimed`).
    `managed` on the same answer is not read.
* The act's answer's `data.message` (a neutral sentence in 0.7.6) is kept with
  the due check and drawn only while nothing answers, under "stopped" / "did not come
  back". It was said before the restart ("CIRIS has stopped. Start it again …"), so the
  sheet about a CIRIS that answers does not repeat it.
* On a wipe the node also clears `audit_keys/`, `.secrets/` and
  `.ciris_keys/`.

  The check is asked once, and it is asked on a node that lists the word too.
* *The lens identifier.* On the node, `GET /v1/my-data/lens-identifier` answers a
  fixed record: `agent_id_hash` (the first 16 hex digits of the SHA-256 of the
  node's key id), `agent_id`, `consent_given: false`, and nulls and zeros for the
  rest ("a node sends no CIRISLens traces"). Before 0.7.6 the node answers this
  path itself with an AI assistant too, so the client pre-fills nothing from a
  record without `federation_consents` (`lens-identifier-from-this-device`).
* *Agent-only routes.* `accord-settings`, `lens-traces`, the adapters route and
  the verification routes are the agent's; the agent owner said nothing about
  their 0.6 shapes, so the card keeps their 0.5 shapes and asks (§6 O5).
* *Canonical servers.* `GET /v1/accord/canonical/servers` is served on 0.6
  (loopback, `src/accord_provision.rs`) and answers `{servers: []}` on a fresh
  node, because persist 62 holds a server canonical only by a verified
  conferral. `authorFederationConsent` therefore finds no peer and throws, which
  `enableAccordMetrics` swallows. (This card's earlier row called the route
  retired; the source serves it, empty.)

### 2.3 Where the card and the code differ

Every difference is a `csd:code_gaps` entry at the top of the card; closing one means deleting its entry in the commit that closes it. The gaps that need new strings, and what they say (English; the pipeline translates the rest):

* The capture setting could not be read (`mobile.data_traces_not_known`: "Whether traces are being captured could not be read."), the community line while the sharing stance is unread (`mobile.data_community_consent_not_known`: "Whether your traces are being shared is not known right now."), "Read it again" (`mobile.data_capture_reread`), the note "Whether traces are captured is a setting on this node. Changing it here changes it there." (`mobile.data_capture_on_node`), and the write endings `mobile.data_capture_write_done` ("The node accepted the change."), `_refused` ("The node refused the change."), `_not_served` ("This node does not take that change yet."), `_no_answer` ("The node did not answer, so the change may not have been made."). The refused ending adds the reason id, worded when the bundle has it (the eleven `config.*` ids). The stance read failing on edition 2 will need its own line when the stance is read.

* A disabled `btn_erase_traces` and `btn_check_receipt` say why only while they are disabled; today they say nothing (`reason: null`, an L5 debt in the baseline).
* The shared strings of the six `auth.owner_gate.*` ids say who can do the act, not which surface it is; two do not yet: `node_unowned` and `no_self_identity` speak of contacts and chat, on this screen the wrong subject.

These strings have no reader on edition 2, where no peer is named: `mobile.data_community_label`, `data_community_canonical`, `data_community_peer_label`, `data_community_trusted`, `data_community_untrusted`, `data_community_pending` and `data_community_trust_title`. They are read only in `DataManagementScreen.kt`. `data_community_consent_active` and `_paused` are read on edition 1 and unknown only, and `data_traces_active`, `data_traces_disabled` and `data_trace_collection` are the capture line's words on every edition.

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| the pseudonymous trace id | `GET /v1/my-data/lens-identifier` | **CIRISAgent** (`routes/my_data.py:379`) and CIRISServer (`src/system_data.rs:387`) | live on both. The node's own answer is a fixed record (`agent_id_hash`, `agent_id`, `consent_given: false`, nulls and zeros). Every route goes to the node since 0.6.16; a node before 0.7.6 answers this path itself, and from 0.7.6 it passes it on to the AI assistant. The client pre-fills the erase field only from a record carrying `federation_consents` (the AI assistant's); with an AI assistant and a record without it, it says the AI assistant's id could not be read from this device, the person types it, and the device's id is never sent (`lens-identifier-from-this-device`). **0.6-branch agent:** its answer carries `federation_consents` `{capture, stance, analyze, aligned}` (§2.2); this card reads `agent_id_hash` only |
| accord sharing settings + counters | `GET /v1/my-data/accord-settings` | **CIRISAgent only** (`routes/my_data.py:610`) | agent-only — no `accord-settings` route in CIRISServer `src/*.rs` on 0.5.217 or on 0.6 (`eb88049b`). Without an agent the card says so (`data_accord_not_on_this_node`) instead of drawing "Enable" over a read nobody got. 0.6-branch agent: shape not stated (§6 O5) |
| the sharing switch — **this card OWNS the write** | **0.5.x:** `PUT /v1/my-data/accord-settings` `{consent_given}` (`switch_consent` → `updateAccordConsent`). **Edition 2:** `POST` (grant) / `DELETE` (revoke) `/v1/self/consent/capacity-analysis` on the node, owner session (§2.2) | **CIRISAgent only** (`routes/my_data.py:753`) on 0.5.x; **CIRISServer** (`src/capacity_consent.rs`) on edition 2 | 0.5.x: live. Edition 2: the stance **is not called yet** (`sharing-switch-writes-agent`, `capture-switch-missing`, §2.3); `switch_consent` writes capture (`PUT /v1/config/traces.capture`, §2.2). On the committed 0.6 agent that `PUT` answers 409 `capture_switch_is_node_config` when it carries `consent_given`; capture is the node's `traces.capture` (§2.2: `PUT /v1/config/traces.capture`; the agent side provisional (CIRISAgent), not yet run on a node). This card is the one door: it is the card that reads the setting back, and Manage Consent's traces switch (CSD-053) and Add Federation ID's step 4 (CSD-086) link here (`btn_open_data_sharing`, `txt_fedid_traces_elsewhere`). One act, one door |
| `getTraceCapture` — whether traces are captured, edition 2 | `GET /v1/config/traces.capture` → entry `{key, value, version, updated_by, scope, previous_version}`; 404 is off | CIRISServer | called — `viewmodels/DataManagementViewModel.kt` (owner session; no answer or another status is *not known*, §2.2) |
| `putTraceCapture` — the capture switch, edition 2 | `PUT /v1/config/traces.capture` `{value}` | CIRISServer | called — `viewmodels/DataManagementViewModel.kt`; the same call the setup wizard makes (CSD-082); a bare 404 is "not served", other refusals carry a reason id next wheel (§2.2) |
| whether the node still asks for setup, read again after a reset nobody answered | `GET /v1/setup/status` | CIRISAgent (front door) | called — `viewmodels/DataManagementViewModel.kt` (`getSetupStatus`); `setup_required` true means the reset went through, false that it did not, unreadable that it is not known (the model's `after_act`) |
| the sharing stance, edition 2 | `GET /v1/self/consent/capacity-analysis` → `{scope, for_key, stance, row}` | CIRISServer (`src/capacity_consent.rs`) | served on 0.6; **not read by this screen yet** (`sharing-stance-not-read`; the client has `readCapacityAnalysis`, called only by the setup wizard). Owner session. 409 `consent.single_key_node` on a node with no separate agent: the screen says in words that nothing is shared from here and draws no sharing switch. All refusals and what each says: §2.2 |
| the agent's own view of the consent | the `federation_consents` member of the lens-identifier response | CIRISAgent | 0.6 branch: `{capture, stance, analyze, aligned}`; a 0.5-era agent has `replication` and `canonical` and no `stance` (§2.2). **Not read by this card**, and no code in the client reads it |
| the agent's delivery receipt | `GET /v1/system/runtime/delivery-receipt` | CIRISAgent (`routes/system/runtime.py:98`) | **removed on the agent's 0.6 branch** (agent owner's word). Not called here or anywhere in the client. CSD-030's row for it says "live, not called" and needs the same word |
| load the accord adapter | `POST /v1/system/adapters/{}` (`btn_enable_accord` → `enableAccordMetrics`, `ciris_accord_metrics` with `consent_given`), then on 0.5.x `authorFederationConsent` | CIRISAgent | live; drawn only with an agent attached and the adapter unloaded. Also called by Adapters (CSD-020) — the same adapter load under its general form; two doors by design, recorded in the baseline. Whether the adapter exists on the 0.6 branch is not stated (§6 O5); on edition 2 the follow-on grant is not made (`DataManagementViewModel.kt:826-831`) |
| delete the traces already sent | `DELETE /v1/my-data/lens-traces` | **CIRISAgent only** (`routes/my_data.py:489`) | **wrong-host** — no such route in CIRISServer. 0.6-branch agent: still 200 and still requests deletion, no longer turns capture off, `local_consent_revoked` always false (provisional (CIRISAgent), not yet run on a node) |
| **erase one agent's traces on this node** | `POST /v1/federation/erase-agent-traces` `{agent_id_hash, reason}` (both mandatory) → `{erased, agent_id_hash, trace_events, trace_llm_calls, detection_events_tombstoned, erased_at, scope_note}` | CIRISServer (`src/federation_admin.rs` handler ~:477, body ~:533-548, mounted ~:907; 0.5.217) | **live; called** — `CIRISApiClient.eraseAgentTraces` to the NODE URL. Owner-binding + owner session + `CapabilityVerb::Peer`; 403/401 `{error}`. One persist transaction, idempotent. TRACES ONLY. **0.6: same route and same 200 shape, and a 501 `{error, reason_id: "erasure_not_in_62"}` when the store answers `Unsupported`; the pinned persist implements erasure, so whether 0.6.0 answers it is §6 O4**; also 400 `{error}` (blank fields, bad body) and 500 `{error: "erasure failed: …"}`; the screen draws a refusal as `data_erase_refused`, any other failure as `data_erase_error`, a host with no route as `data_erase_not_on_this_host` (§2.2) |
| erase the person (right to be forgotten) | `POST /v1/auth/erasure` `{attesting_key_id}` → `{blobs_evicted, withdraws_emitted, withdraws_failed, incomplete}` | CIRISServer (`src/auth/erasure.rs:118`, response `:53-60`) | **unreachable from the product** — authorizes by `verify::verify_request`, a SUBJECT-SIGNED request; the client does no crypto. `blocked_by: CIRISServer#677` (owner-session path + a receipt). 0.6: a signed request answers 501 `auth.signed_request_awaits_persist` (REV17 §3), and the `evict_actor` arm answers 501 `erasure_not_in_62` |
| the agent's receipt key | `GET /v1/verification/keys/current` → `data{public_key_id, download_url, algorithm}`; `GET /v1/verification/keys/{key_id}.pub` → base64 text | CIRISAgent (`routes/verification.py:432`, `:349`) | live; public; **called**. `.pub` 404s for any key but the current one. 0.6-branch agent: not stated (§6 O5) |
| check a receipt | `POST /v1/verification/deletion` `{deletion_proof}` → `data{valid, …, total_records, message, verified_at}` (HTTP 200 either way) | CIRISAgent (`verification.py:184`) | live; public; **called**. Verifies against the CURRENT key only (`:144`) — the proof's own `public_key_id` is never consulted |
| same check, flat fields | `POST /v1/verification/verify-signature` | CIRISAgent (`verification.py:390`) | live; **deliberately not called** — the same `_verify_proof` as `/deletion` with the fields unwrapped; a second door to one check |
| a human-readable receipt page | `GET /v1/verification/public/{deletion_id}` | CIRISAgent (`verification.py:218`) | live; **not called** — static HTML that echoes the id and looks nothing up, so linking it would imply a verification that page does not do |
| **a receipt to check** | — (`sign_deletion_proof`, `verification.py:106`, has no caller on main) | CIRISAgent | **missing** — `blocked_by: CIRISAgent#1207`. The card verifies a pasted receipt; nothing mints one |
| an erasable payload | — (the disclosure store is unbuilt) | CIRISPersist | **missing** — `blocked_by: CIRISPersist#914`: nothing minted today is erasable |
| peers / peering state | `GET /v1/federation/peers` | CIRISServer | live — `src/federation_peers.rs`, mounted on 0.6. The screen reads the first peer whose `canonical` is true, to draw its trust; on 0.6 the node holds a canonical only by a verified conferral, so a fresh node names none. On edition 2 the screen does not ask (`readsCommunityPeer`, §6 O2) |
| grant federation consent | `GET /v1/accord/canonical/servers` (`src/accord_provision.rs`, mounted on the loopback router), then `POST /v1/federation/consent` (owner-gated) — `authorFederationConsent`, `CIRISApiClient.kt` | CIRISServer | live on 0.5.x. (`/v1/accord/canonical-servers`, with a hyphen, 404s.) **0.6: both routes are mounted (the first on loopback), the first answers `{servers: []}` on a fresh node** (persist 62 holds a server canonical only by a verified conferral; "empty on a fresh node" is not observed), so the call finds no peer and throws; the route can also answer 500 `{error}`; the agent no longer grants trace sharing there, so the call has no purpose on edition 2. On v62 the canonical set is the seats of the genesis bundle in force; who this step consents to follows the bundle (O1) |
| Start over (reset, section 1.1) | `POST /v1/system/data/reset-account` | CIRISServer | live — `src/system_data.rs:379`, owner + `CapabilityVerb::Wipe`, non-delegable. Mounted on 0.6, same gate |
| Erase everything (wipe, section 1.1) | `POST /v1/system/data/wipe-signing-key` | CIRISServer | live — `src/system_data.rs:383`, same gate; mounted on 0.6. Both of these go to `baseUrl`, which is the node on every install since 0.6.16, and the node answers them itself. What the confirms say follows the node's feature `node:reset-clears-assistant-files` (`Capability.NODE_RESET_CLEARS_ASSISTANT_FILES`, CIRISServer 0.7.6). From 0.7.6 both answers carry `data.not_removed` (paths still on disk when the node answered) and `data.finishes_on_restart`; the answer's `data.message` is drawn as detail, never parsed. Whatever the answer said, the app checks after the restart that the node is in first run and the old session is refused (section 2.2, "Start over and Erase everything, what the client says"). The third fact of both confirms follows `node:reset-ends-ownership` (since 0.7.7, section 1.1). The route checker attributes them to the agent because the agent serves the same paths |
| after a reset or a wipe on a CIRIS this app did not start: does it have an owner | `GET /v1/auth/signin-state` → `claimed` (no session; every node since 0.6.11) | CIRISServer | called by `ResetCheck` (`CIRISApiClient.signinClaimed`, which reads the member as sent: absent is not false): `false` done, `true` asked again then not known |
| is a halt in force on this device, for the two confirms of section 1.1 | `GET /v1/accord/halt-status` | CIRISServer | called when either confirm opens (`getAccordHaltStatus`, the node this page acts on). `halted: true` adds `mobile.constitutional_halt_active` to the note; no answer, `false` or `null` adds nothing |
| after a reset or a wipe: is the session from before refused | `GET /v1/auth/me` with that session | CIRISServer | called once after the restart by `ResetCheck` (`CIRISApiClient.sessionLiveness`): 401/403 refused, 200 still accepted (the data was not removed), anything else not known |
| which node is about to be wiped | `GET /v1/federation/node-code` → `key_id` (public, unauthenticated) | CIRISServer (`src/federation_nodecode.rs:92`) | live, mounted on 0.6; **called BEFORE** reset-account / wipe-signing-key (`wipeTarget`) — after a key wipe the key_id is gone — and once more after a wipe nobody answered, to see whether it changed (`after_act`). A failed read leaves the identity unknown and nothing is matched by key |
| after a reset or a wipe: forget that node on this device | — (client-local: `auth/WipedNode.kt` `forgetWipedNode`) | CIRISClient | live. The server clears the node's home, never the app's secure storage; on success the VM deletes the stored + live session token and drops the switcher profile(s) pinned to the wiped key_id (a reset keeps them, token cleared — the key survived). By identity, not URL: another node at the same address stays. Touches no user-chosen file (a USB node-list or fed-ID backup) |
| after a reset or a wipe: stop the runtime | `POST /v1/system/local-shutdown`, then `GET /v1/system/health` | CIRISAgent | live; **not this card's act** — reached through `onResetSetup` (CIRISApp's `Screen.DataManagement` arm): on desktop the app asks the runtime to shut down and polls its health before Startup relaunches it. Cited here because the route checker's closure follows the arm; the card itself never calls either |
| **see what was shared** | — | — | **missing everywhere** — see §6 |
| `consent:deletion_sla` / `consent:deletion_complete` | — | CIRISAgent | **missing** — blocks `building` for the two rows above |

## 4. Flow (how)

Sign in on a node with a brain; open Me › your data.

```yaml
expect:
  state: populated
  visible: [switch_consent, community_consent_state, data_row_events_sent]
  number: {data_row_events_sent: {min: 0}}
```

Turn trace capture off: click `switch_consent` (edition 2: it writes `traces.capture` on the node).

```yaml
expect:
  text: {community_consent_state: "revoked"}
```

On edition 2 (not driven yet; the tags below do not exist until the code gaps
close) the same click calls `DELETE /v1/self/consent/capacity-analysis`, and the
consent line then reads the stance the node answered, `revoked`. A second click
calls `POST`, and the line reads `granted`. A node with no separate agent
answers 409 `consent.single_key_node`; the screen says nothing is shared from
there and draws no sharing switch.

Ask for the traces already sent to be deleted: type a reason into
`input_delete_traces_reason`, click `btn_delete_traces`. Three facts, and the
third names who signs — nobody:

```yaml
expect:
  visible: [sheet_delete_traces, delete_traces_fact_1, delete_traces_fact_2, delete_traces_fact_3]
  text: {delete_traces_fact_3: "Nobody. The AI assistant files the request under your session; it does not sign it as you (CIRISAgent#1212)."}
```

Click `btn_delete_traces_confirm`. What comes back stays on the card, and reads
REQUESTED — never done:

```yaml
expect:
  visible: [data_lens_deletion_requested, data_lens_deletion_lens, data_row_deletion_sla]
  text: {data_lens_deletion_status: "Requested — not done", data_row_deletion_sla: "None reported. The AI assistant returns no deletion deadline and no completion (CIRISAgent#1212), so this stays at requested."}
```

The row says "none reported"; the number in it is CIRISAgent#1212's to supply. On
edition 1 `data_lens_deletion_local` is drawn too; on edition 2 it is not.

**Start over and Erase everything** are in one section (section 1.1), both
reachable by scrolling. Each confirms with three facts (`sheet_reset` /
`sheet_wipe_key`, `*_fact_1..3`), the third as section 1.1's table says for the
node — and a flow
cancels both (`btn_reset_cancel`, `btn_wipe_key_cancel`), because both succeed.

**Erasure on this node** (every build; staged as
`testing/flows/drafts/csd-039-data-erasure.yaml`). Scroll to
`data_erase_traces_section`:

```yaml
expect:
  visible: [data_erase_reaches, data_erase_does_not_reach, data_erase_self_blocked,
            input_erase_agent_id_hash, input_erase_reason, btn_erase_traces]
```

Enter an id and a reason, click `btn_erase_traces`:

```yaml
expect:
  visible: [sheet_erase_traces, erase_traces_fact_1, erase_traces_fact_2, erase_traces_fact_3]
```

Click `btn_erase_traces_cancel` — nothing is erased and no result renders. On a
throwaway node only, confirm with an id nothing was filed under:

```yaml
expect:
  visible: [data_erase_nothing, data_erase_result_outcome, data_erase_result_receipt]
  number: {data_erase_result_trace_events: {eq: 0}}
```

**Receipts** (agent attached): paste something that is not a receipt, click
`btn_check_receipt`:

```yaml
expect:
  visible: [data_receipts_none_issued, data_receipt_unreadable]
  absent: [data_receipt_verdict]
```

On a **node-only**
build, where `accord-settings` and `lens-traces` have no host, the sharing
block says so — a fact about this build, not an error, and not "Enable":

```yaml
expect:
  visible: [data_accord_not_on_this_node, data_erase_traces_section]
  absent: [btn_delete_traces, btn_enable_accord, switch_consent, data_receipts_section]
```

## 5. QA plan

**Platforms.** All five. The destructive pair — `btn_reset_account`,
`btn_wipe_signing_key` — runs **last**, on a throwaway node, because both
succeed.

**Erasure.** The confirm-then-cancel steps run everywhere; the erasing step
runs only on a throwaway node and uses an id nothing was filed under, so even
there it removes nothing. A real erasure with non-zero counts is not driven by
any flow: the fixture has no agent whose traces it may destroy. The receipt
verdict (`data_receipt_verdict`) is **disclaimed**: no route mints a receipt
(CIRISAgent#1207), so a flow can only paste one it forged, and the honest
assertion for a forgery is `data_receipt_unreadable` or "does not check" — the
classifier's three verdicts are pinned by `DataErasureControllerTest` instead.

**What was observed and what was read.** The CSD/5 model (§2.1) reaches its
states and finds no law broken; the blocks are read from the Kotlin and the
unit tests, not driven on a node. Nothing in §2.2 was observed on a running 0.6
node: the route shapes, refusals and the 501 are **read from source**
(CIRISServer `eb88049b`), and the agent's changes are **the agent owner's word**
(the agent's source was not read). The `where:` clauses of the page read are the
card's reading of `DataManagementViewModel.refresh`.

**Not tested here.** `btn_wipe_signing_key`'s actual effect (it destroys the
key the rest of the matrix signs with); the deletion SLA, which has no route;
whether CIRISLens honoured the deletion, which is by construction not observable
from this client.

## 6. Delta — card vs API vs CC

* **"Everything I shared" cannot show anything shared.** The card has a switch,
  two counters and two deletion buttons, and no list. CC 4.5.2.2 names the query
  shape for GDPR Art. 20 — `attestations.where(s ∈ subject_key_ids)` — and marks
  the mapping *informational*; CIRISAgent has `/v1/dsar/*` routers. **Ask
  (CIRISServer or CIRISAgent, whichever owns the corpus):** serve that query as a
  paged route, so this card can list the Contributions naming this person and the
  instrument's name stops over-promising. This is the largest gap on this card.
* **CC 3.3.1's scopes are collapsed to a switch.** CC 3.3.1 defines
  `consent:scope:{kind}` over `retain / share / analyze / train / publish`, with
  sub-scoping in the token (`retain:90d`, `share:cohort:family`). The card offers
  on/off. A person who will accept `retain` and refuse `train` has no way to say
  so, and CC 3.4.5 is explicit that bundling voids the grant: a grant "MUST NOT
  condition admission to **unrelated** functions … bundling the grant across
  functions voids it." **Ask (CIRISClient + CIRISAgent):** per-scope switches
  behind the one summary line.
* **Deletion has no receipt.** CC 3.3.1's D1 says a producer has proven deletion
  "iff, before the deadline, the row was withdrawn, superseded, or hard-deleted",
  and deliberately declines a separate `deletion_proof` artifact. That makes the
  SLA clock the only thing a person can watch, and the card does not show it.
  **Ask (CIRISAgent):** return `consent:deletion_sla:{days}` from
  `DELETE /v1/my-data/lens-traces` and expose `consent:deletion_complete` so the
  row can flip from "requested" to "done".
* **Two of the three read routes are on the brain, and the card says so.** On a
  node-only build the accord block and the trace-deletion button have no host at
  all. The sharing block says the agent is not here
  (`data_accord_not_on_this_node`) and draws no control; a failed read that is
  not an absent route is `data_accord_error`; and the card's own errors are a
  persistent, tagged block (`data_error`), not a snackbar, as in Settings
  (CSD-022).
* **Every irreversible act here confirms with three facts.** Start over, Erase
  everything and the lens-deletion request are `ConfirmSheet`s (`sheet_reset`,
  `sheet_wipe_key`, `sheet_delete_traces`) with `btn_*_confirm` /
  `btn_*_cancel` tags. The third fact is honest about the signer: the node's own
  acts are authorised by the owner session and signed by nobody as the person
  (until `node:reset-ends-ownership`, section 1.1);
  the lens request is filed by the agent under the session (CIRISAgent#1212).
  The erasure confirm says the same.
* **CC guardrail this card must never cross.** CC 2.4.1.1 carves out that a
  subject-authority `withdraws` "MUST NOT withdraw a third-party `capacity:*` or
  `detection:*` row about itself; selective erasure of adverse evidence is
  reputation laundering". If the list asked for above ever ships, it must render
  those rows as **contestable** (CC 4.5.5 `reconsideration:{grounds}`) and not
  deletable.
* **Erasure reaches traces and nothing else, and the card says so.** The
  node's only reachable erasure is `erase-agent-traces`: `trace_events` and
  `trace_llm_calls` hard-deleted, `detection_events` tombstoned, in one persist
  transaction. Everything else the node holds — chats, notes, files, consent
  rows, anything sealed in a signed envelope — is minted unerasable today:
  erasability is decided at mint (CIRISPersist#573), and the disclosure store
  that would make a payload erasable is unbuilt (**CIRISPersist#914**). The
  node's own `scope_note` cites #573 as though it were pending. The card
  states the limit in the section header rows AND in the confirm's "Not erased"
  fact, because a person who erases their agent's traces and reads "erased" has
  been told their data is gone when it is not.
* **The person's own right to be forgotten is unreachable.** `/v1/auth/erasure`
  is correct and fail-honest (`withdraws_failed`, `incomplete`: "re-invoke until
  zero"), and needs a subject-signed request the client cannot make.
  **CIRISServer#677** asks for an owner-session path and a receipt. The card's
  classifier for that response is written and tested, so the "never done on
  a partial" rule exists before the route becomes reachable.
* **Receipts: the verifier exists, the signer has no caller.** The agent's
  `/v1/verification/*` verifies an Ed25519/JCS proof; `sign_deletion_proof` is
  called only by its test. So the card can check a receipt and cannot show one,
  and says so (**CIRISAgent#1207**). Two server defects the card works around,
  both filed as **CIRISAgent#1220**: (1) verification uses the agent's CURRENT
  key and ignores the proof's `public_key_id`, so every receipt signed before a
  key rotation reads invalid — the card shows "cannot be checked here" instead of
  "does not check" when the key ids differ (`data_receipt_uncheckable`,
  `data_receipt_key_not_current`; pinned by
  `DataErasureControllerTest.aReceiptSignedByAnOlderKeyIsFlaggedNotCalledForged`);
  (2) `GET /v1/verification/public/{deletion_id}` looks nothing up, so the card
  does not link it.
* **DSAR is split across cards, and this one does not submit one.**
  `/v1/dsar` (`routes/dsar.py:378`) files a ticket and starts a 90-day decay; the
  requests land in Tickets (CSD-013), where "completed" is a status word and not
  `consent:deletion_complete`. This card does not add a third DSAR door; the
  decay's own progress route (`/v1/dsar/{id}/deletion-status`, `dsar.py:670`)
  answers `no_active_decay` for both "finished" and "never started", which is a
  reading no card should render as either.
* **Placement.** Correct. This is the person's data, not a circle's, and
  Everything I shared is exactly where CC 3.3.1's subject-side authority belongs.
  The node erasure shows on every build; the receipt section only with an agent
  attached, because the routes are the agent's.
* **Open questions on edition 2** (each with who decides). **O1 (CIRISServer,
  CIRISConstitution):** which servers the canonical set names on a 0.6 node, so what
  `authorFederationConsent` consents to there; today the route answers an empty list on a
  fresh node and the call throws (gap `canonical-servers`). **O2 (Eric):** the
  two controls and their words. On edition 2 `switch_consent` is capture (as built) and
  sharing has no switch yet; the card names the missing one `switch_sharing`. And the Community & Trust block: its rows name "the CIRIS
  community" and a canonical peer's trust, and nothing the 0.6 server serves
  names such a peer (the consent row names this node's own trace key). The card
  drops the peer rows on edition 2 and keeps one consent line, which is a
  proposal. **O3 (CIRISAgent):** what `federation_consents.aligned` says, whether
  `capture` is the accord settings' `consent_given`, and the move of capture to the node (§2.2: committed on the agent, provisional; the node's route is in the candidate wheel), and whether the screen
  should show either. **O4 (CIRISServer):** whether the pinned store serves
  trace erasure on the 0.6.0 wheel (the source says it does; the handler keeps a 501
  `erasure_not_in_62` arm, which the card keeps, said in words). **O5
  (CIRISAgent):** the 0.6 shapes of `accord-settings`, `lens-traces`, the adapter
  load and the `/v1/verification` routes; this card keeps their 0.5 shapes
  because nothing says they changed. **O6 (CIRISConstitution):** the node writes
  the owner's grant at the owner's own collective, so L6 reads it as one step
  and the model says `confirm: false`; traces then leave the owner's own space
  to be analysed. Whether that row belongs at a wider scope, and so behind a
  confirm, is CC's, and the cell is provisional until then. **O7 (CIRISAgent):** at which
  scope `PUT /v1/my-data/accord-settings` places the `consent:community_trust` row it
  re-emits or withdraws; the card's draft fence cannot state it, and the cell widens by
  scope. **O8 (CIRISConstitution):** whether a confirm in front of deleting the person's own local data (`delete`, `reset`, `wipe`, `erase`: the node clears its own home or asks the node to erase traces, and no row is signed) is a confirm the model has a name for; the pinned cells name a rowless confirm only for stopping the assistant on this device (CSD-145 `stop`). The confirms stay on the card and in the code; the four writes are recorded in `packaging/csd5/rowless_confirm_baseline.json` until CC rules. **For CIRISConstitution, two things the pinned cells do not say:** a revocation
  is a new `attest` of the `revoked` stance, not the cell's `withdraw` verb on the grant;
  and the grant row sits at `self` while the traces it releases replicate at the
  federation tier. **On 0.5.x
  (Eric):** `btn_enable_accord` authors a `consent:replication` grant at the
  federation in one step, which L6 would put behind a confirm; 0.5.x is frozen,
  so this is left as built.

