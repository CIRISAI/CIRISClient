# CSD-109 — Contact requests (someone added you; you say yes, or ignore it)

**CSD**: CSD-109 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: membership invitations locked down end to end, contact requests included (CIRISServer `FSD/MEMBERSHIP_INVITES.md` §8; CIRISServer#819, #820)
**Extends**: CSD-005 (People — who wants to connect is the first thing on the page). **No new card** (§2).
**Reads with**: CSD-092 (the contact code that starts a request), CSD-091 (the pair chat a new contact can open), CSD-106 (the group-invitation inbox, which this does not merge into)
**Flow**: `testing/flows/drafts/csd-109-contact-requests.yaml` (a draft: it does not run on the five platforms, and its floor still reads `unreleased`. The tags shipped in client 0.5.232, tested against ciris-server 0.5.237: `compat/matrix.json`)
**Built**: `ContactRequestsViewModel`, `ui/screens/ContactRequestsSection.kt` (drawn by `ContactsScreen` and, in two parts, by `PeopleDestination`), `WaitingRequestsViewModel` and `ui/shell/WaitingLine.kt` for every other page (§2.2), `ClientContactRequestsApi`; tested by `ContactRequestsViewModelTest` (commonTest) and `ContactRequestsWireTest` (desktopTest)

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**When someone adds you by your contact code and you have not added them back,
you see it: "Someone wants to connect", who they are as far as this node can
say, and when they asked. You can accept, which makes you each other's
contact, or ignore it, which they are never told and which you can undo.
Nothing about you changes until you accept.**

**On 0.5** a contact is a pair of `consent:replication:v1` grants, one each way (CSD-005).
Adding someone writes only your half. A request makes that one-sided grant
visible to the person it names (ciris-server 0.5.237); without it they learn
they were added only if the adder tells them, and adding back is the only
answer.

**On 0.6** (read from CIRISServer v0.7.5, §3) a request is the owner binding the
other person addressed to you when they added you, and accepting adds them
back: this device records how to reach them, and your own owner binding of this
node and your device occurrence are signed and addressed to them, so their
device can invite you. A node from v0.7.7 on keeps an ignore too: a mark on
this device alone, never signed and never sent (§3). A 0.6 node up to v0.7.6
keeps none and refuses it every time, so there the one answer is Accept.

Serves
**Contextual Integrity**: accepting changes who can exchange messages with you,
so it must be the person's own act. Ignore exists because "not now, and don't
tell them" is a legitimate answer that a public "no" would deny: a decline that
anyone could see would tell everyone that X refused Y (CIRISServer `FSD`
§8.2). The decline the requester alone can see waits on CIRISPersist#1121 (§6).

## 2. Surface (what)

```yaml csd:surface
surface: contacts
screen: Contacts
```

**No new card: this extends People (CSD-005).** A request is a would-be
contact, so it is shown where contacts are, on the screen that already lists
the people you have added and the ones still pending your add (CSD-005's
pending rows). Requests are the mirror of those pending rows: they added you.

| role | where it is | the card it extends |
|---|---|---|
| **the requests section** — "Wants to connect", the first thing on the page, above Groups, and no part of it where nobody asks: one row per pending request, Accept and Ignore | every circle's People › Contacts (CSD-005 §2) | CSD-005 (`Contacts`) |
| **the ignored section** — "Ignored", collapsed by default, below the list: one row per ignored request, Un-ignore | same screen | CSD-005 |

**Not in the group-invitation inbox (CSD-106).** `GET /v1/self/invites` also
carries pending requests as `contact_requests` (0.5.237), but the hubs show
households and communities, which the invitee is not in yet. A contact request
is about one person and belongs with the people. The pair-room split stays
(CSD-106 §2): a pair-room invitation is answered on that contact's row.

**A row says only what the node sends.** The requester is not a contact yet,
so there is no name you gave them. When the entry's `requester_label` is set
(the label they typed when they minted their fed-ID key, `<label>-<fingerprint>`:
their own claim, never verified), the row reads "{label} (they named
themselves) wants to connect". When it is null, "Someone wants to connect".
A v0.7.5 node always sends null (§3), so there every row reads "Someone wants
to connect". Either way the requester's short key id follows (`requester_key_id`, first 8
characters, the receipt's convention), then "Asked {date}" from
`requested_at`. Pressing the row does nothing: its answers are the chips on it.
(This card used to say the row opens the grant's receipt, CSD-006. That was
never built: §6, open question 3.) A request has no expiry of its own: it lasts
as long as the row that makes it, so no date is drawn.

**An invitation nobody could prove stands here, and never on a contact's row (CIRISClient#646).**
Anybody can write another person's name into an invitation. Since 0.7.7 (CIRISServer) a
node says on each row of `GET /v1/self/invites` whether it proved who sent it (`inviter_proven`).
`true`, and a row without the member, is as before: the invitation is on that contact's row
(CSD-005). `null` and `false` are one answer, "not proven", and the node does not say why it is
null, so the screen does not either. Such an invitation to talk is a row of its own in this
section: "Someone who says they are {who}" ({who} from the row's `claims_to_be` and from nothing
else; where this device knows no name for it, "Someone wants to connect", and never "Someone you haven't named yet",
which is what a real contact with no name is called), "Wants to talk with you", and "This device
can't tell whether it's really them." It has an invitation's glyph, no key, no trust chip and no
receipt, and it is keyed by its proposal. Accept opens a sheet of its own that
says the same before anything is signed, in three facts: *From* (whom it says it is from, and that this
device can't tell), what the answer does, and *Who signs*. What accepting does is said of the room and
of this person's own key ("You say yes with your own key. You're in the room once it seats you. …"),
and nothing on the sheet says it is the contact. Decline is a way out, one step (CC 4.5.13), and whoever
invited is told of it, so the row says that before the press: "If you decline, they will be told." The two
answers stand under the row's text, as a request's do, so each is whole on a phone with large text too. A row goes
with its answer. One that the device lists after that is a new invitation, also where it has the same id (from
server 0.6 on that is the room's), and is offered like any other. They are answered by
`POST /v1/self/invites/{proposal_id}/accept` and `/decline`: never by `POST /v1/chat`, which
names the person. It stops nothing else: a request to the real person goes out while one waits in
their name, and leaves it as it is, because a stranger must not be able to keep two people apart
and a node that says `inviter_proven` accepts only a proven invitation by itself. `claims_to_be` is
always a key, looked up by the key alone: this person's own name for whoever has it, and no name
for any other value. Once
the node proves it, it leaves this section and is on the contact's row. A group's invitation is
CSD-106's inbox, in the same words. `UnprovenInviteTest` holds every reader of an invitation to
this and fails when a new file starts to read one.

**Accept is behind a ConfirmSheet with three facts.** *Who*: the requester's
self-given label marked as theirs when sent, else "Someone", then the head of
their key (never the whole urn, CIRISClient#414). *What*: "You'll be each other's
contacts." *What it means*: "They can message you and see that you're a
contact. You can remove them later from their receipt." Confirming POSTs the
entry's own `accept` body to `accept.path` (`POST /v1/contacts {key_id}`), the
same add CSD-005 uses, so an accepted request is an ordinary contact with an
ordinary receipt. **Accepting also sends them a request to chat, or joins the one that is out**
(CIRISClient#646), as an add on People does and by its rules (CSD-005 §2.1): one per person, never
where their own invitation waits (it has its own sheet on their row), and in the accept itself where
the node keeps requests. The sheet's *What* says so before it is confirmed: "You'll be each other's
contacts. Adding someone also sends them a request to chat." Where it stands is on their row among
the contacts. It is confirmed because of what the add signs (§2.1): on 0.6,
rows of yours addressed to the new contact; on 0.5, your grant.

**Ignore is one tap, no confirm.** It is private and undoable. The notice is
"Ignored. They aren't told." and the row moves to Ignored. Un-ignore moves it
back to the requests, with the notice "Back in your requests." Ignore is drawn
only on a request whose entry carries the node's own `ignore` member: a 0.5.237
entry does, and so does every waiting entry from v0.7.7 on. A 0.6 entry up to
v0.7.6 does not, because that node keeps no ignore (§3).

**At the very top, and seen without scrolling** (Eric, 2026-12-26, after using the app on a real iPhone: "be at the top of
the contact screen, not the bottom, right now without scrolling there is no way to see an incoming connection
request"). Whoever wants to connect, proven or not, and what the last answer came to stand before Groups; where nobody
asks and nothing was answered there is no such part and no gap. The state of the read, why it failed and the Ignored
section stay above the contacts, and a request this person sent stays on that contact's row. On the smallest phone at
twice the text size the first request's name and its answers are on the page as it opens. One that comes while the page
is open moves nothing under a hand: it is drawn once nothing was pressed or scrolled for a second, and until then the
count on People says it (§2.2). Whoever reads further down keeps their place, and it stands above.

**Polling, because the node has no push for requests (§3).** Requests arrive
by replication, typically 10–30 s after the other person acts. The section reads
`GET /v1/contacts/requests` when People draws it, after each answer, and every
15 s while it is on screen, a failed read included. Unproven invitations are asked
for at the same moment, and neither answer waits for the other: who asks to connect
is drawn, and counted on People, as soon as that is known. It stops when the screen
leaves. People's own Refresh does not read the requests again (this card used
to say it does; `ContactRequestsViewModel.load()` has no caller). In the code, a
quiet read that fails or is refused keeps the rows it has and says nothing new,
and the error state is only for a first read (§2.1, gap `requests-poll-keeps-answer`).
Each time People opens is a visit of its own (`startPolling`): the section has asked
nothing yet, and no row, no open sheet and no outcome line of an earlier visit is
drawn. An answer still out when People was left goes on, and is not said on a later
visit.

**Old nodes show nothing new, and say nothing false.** A bare 404 (no
`reason_id`) on `GET /v1/contacts/requests` is a node older than 0.5.237: the
requests section is not drawn at all, and the rest of People is unchanged. It
never says "no requests", because the node cannot answer that. The client draws
the same for a 503 whose id or detail names `awaits_persist`, which an early 0.6
node sent on this route while its store could not answer (the view model's own
note; not re-read, the server checkout here is v0.7.5). A v0.7.5 node serves
the list (§3).

```yaml csd:shows
registry_sha256: 2143184473b97c5f807422276788a54a78a41798e68b720decd4dea968e125da
fields:
  - ceg: x_private:contact_request
    use: display-only
    type: string
    example: "ada (they named themselves) wants to connect · 9f3a1c2e · Asked 2026-10-25"
    renders: "one row per pending request: '{requester_label} (they named themselves) wants to connect', or 'Someone wants to connect' when requester_label is null (always, on a v0.7.5 node), then the requester's short key id and 'Asked {date}' from requested_at. From GET /v1/contacts/requests; nothing is inferred from a contact list the requester is not on. The row has no press of its own"
    tag: "row_contact_request_*"
  - ceg: x_private:contact_request_count
    use: display-only
    type: string
    example: "Want to connect: 412. Shown here: the newest 3."
    renders: "where more wait than the rows drawn (§2.3): how many wait, as the device counts them, and how many of the newest are drawn, in place of the heading. Under the rows 'Show more' draws ten more of those the page keeps. The ignored ones are counted on their toggle ('Ignored (40)') and drawn ten at a time the same way"
    tag: "txt_contacts_request_count"
  - ceg: x_private:unproven_invitation
    use: display-only
    type: string
    example: "Someone who says they are Anna"
    renders: "one row per two-person invitation whose `inviter_proven` is null or false: 'Someone who says they are {who}' from `claims_to_be` ('Someone wants to connect' where no name is known for it), 'Wants to talk with you', 'This device can't tell whether it's really them.', with Accept behind a sheet of its own and Decline in one step, 'If you decline, they will be told.' beside them. Never the contact's row, key, picture or name alone. A node sends both members since 0.7.7"
    tag: "row_contacts_unproven.*"
  - ceg: x_private:contact_request_accept
    use: emit
    type: string
    example: "grant-att-7"
    renders: "Accept, behind the three-fact confirm (sheet_contact_request_accept), POSTing the entry's own accept body. The notice is 'You're now contacts.' only when the node answers without a reason_id; a 202 pending (contacts.awaiting_key_body) is CSD-005's pending row, never 'contacts'"
    tag: "btn_contact_request_accept_*"
  - ceg: x_private:contact_request_ignore
    use: emit
    type: string
    example: "grant-att-7"
    renders: "Ignore, one tap, no confirm: POST …/{grant_attestation_id}/ignore. Notice 'Ignored. They aren't told.'; the row moves to the Ignored section on the re-read. Drawn only on an entry that carries the node's own `ignore` member; a 0.6 entry up to v0.7.6 carries none, one from v0.7.7 on does (§2.1)"
    tag: "btn_contact_request_ignore_*"
  - ceg: x_private:contact_request_ignored
    use: display-only
    type: string
    example: "Someone wants to connect · 9f3a1c2e · Ignored. They aren't told."
    renders: "one row per ignored request in the collapsed 'Ignored' section, from the list's `ignored` entries (each carries ignore_id): the same title and short key id, then 'Ignored. They aren't told.' Shown only to the person; the requester's view never changes. A 0.6 node up to v0.7.6 sends `ignored: []`, so the section is not drawn there"
    tag: "row_contact_request_ignored_*"
  - ceg: x_private:contact_request_unignore
    use: emit
    type: string
    example: "grant-att-7"
    renders: "Un-ignore, one tap: DELETE …/{grant_attestation_id}/ignore. Notice 'Back in your requests.'; the row returns to the requests section on the re-read"
    tag: "btn_contact_request_unignore_*"
```

```yaml csd:states
populated: {tag: "contact_requests_list", renders: "the 'Wants to connect' heading and a row per pending request, newest first, above the contact list: the newest three, with the number that waits in place of the heading where there are more (§2.3)"}
empty:     {tag: "contact_requests_empty", renders: "nothing visible: no requests is the normal case and People's own list speaks. A zero-height marker carries the tag"}
loading:   {tag: "contact_requests_loading", renders: "nothing visible on the first read (the contact list's own loading speaks); a zero-height marker carries the tag"}
error:     {tag: "contact_requests_error", renders: "a first read that got no answer: 'Couldn't read your requests.', above the contact list, which still shows; the section asks again by itself every 15 s. A read the node refused is a different state, drawn under the same tag today: the same sentence, then the node's reason by its id. A node without the route is contact_requests_unsupported: a zero-height marker and no sentence, never 'no requests'"}
```

The four states above are CSD/3's. The read has seven in §2.1, each with its
own derived tag; `contact_requests_error` is today's tag for two of them.

### 2.1 The screen as a function of its inputs (CSD/5)

**What is modelled.** `ui/screens/ContactRequestsSection.kt`, the section People
draws above its contacts. It shares the surface id `contacts` with CSD-005,
which models People's own files and declares none of these instances; each
card declares only what its own file draws (`CSD5_GUIDE.md`, Step 1). One read
and three writes.

**What a node really does, read from CIRISServer v0.7.5** (`src/contacts_chat.rs`,
`src/rooms.rs`; what it does with an ignore from v0.7.7 on, from v0.7.7 and 0.7.8;
nothing here was observed on a running node):

* **The list is served.** `GET /v1/contacts/requests` answers
  `{requests, total, ignored}` (`list_contact_requests`, lines 564-593). A
  request is an owner binding another person addressed to this owner
  (`src/rooms.rs` `inbound_contact_bindings`, 1606-1634), one per person, less
  the people already recorded as contacts. `requester_label` is always null, and
  up to v0.7.6 `ignored` is always `[]` (`contact_requests_of`, 530-558). From
  v0.7.7 on a waiting entry also carries `ignore`, and an ignored request stands
  in `ignored`, with `ignore_id` and `unignore` in its place
  (`contact_requests_split_of`, v0.7.7 lines 503-558).
* **Accept signs rows.** The entry's `accept` is `POST /v1/contacts {key_id}`.
  `add_contact_for_owner` (1024-1314) records how to reach the person (dial
  hints, kept on this node, unsigned) and then, when the person's key is open
  on this node, calls `address_to_contact` (`src/rooms.rs` 4464-4543): the
  person's owner binding of this node at `self`, addressed to the new contact,
  and the person's device occurrence at `self`, addressed to them too. On a
  device that holds no key of the person (one joined by the add-device code) the
  person's other node is asked to address the same rows
  (`address_via_own_node`, lines 1178-1185). The second row is
  `identity:occurrence` attest, whose cell in the pinned table confirms always,
  so the write is confirmed and the sheet the code already has is right. When
  neither signs, the add still answers 200, with `device_rows_addressed: false`
  and a reason (lines 1300-1301); the client reads neither member.
* **Ignore and un-ignore are refused every time up to v0.7.6.**
  `ignore_contact_request` (612-679) answers 503 `contacts.store_unavailable`,
  because `contact_requests_split` (517-525) returns `contacts.awaits_persist`
  unconditionally; `unignore_contact_request` (683-739) answers 404
  `contacts.request_not_ignored`, since nothing can be ignored. An entry of such
  a node carries no `ignore` member, which is how the client can know.
* **From v0.7.7 on the node keeps the ignore** (v0.7.7
  `ignore_contact_request`, 618-671; `unignore_contact_request`, 675-724). It is
  a mark in this device's own store, kept by the request's
  `grant_attestation_id`, never signed and never sent, so the person who asked
  learns nothing. Ignore answers 200 `{state: "ignored", grant_attestation_id,
  ignore_id}`, and 404 `contacts.request_not_found` for a request that does not
  wait. Un-ignore drops the mark and answers 200 `{state: "pending",
  grant_attestation_id, withdrawal_id: null}`, and 404
  `contacts.request_not_ignored` for a request that is not ignored. An ignore
  answers one request: when the same person adds you again, that is a new
  request, and it waits.

**What the model says that the code does not do** is the one entry of
`csd:code_gaps` below: the section's own read, every 15 s, keeps the rows it has.

**No answer is said in the bundle's words**. An accept, an ignore or an
un-ignore with no usable reply (none, a dropped connection, a 5xx with no reason) says "No
answer: it isn't known whether this was done. The list was read again.", in a line of its own
(`txt_contacts_request_not_known`), and the row stays unless the list read again has dropped it.
An exception's text goes to the log and to no line of People, Chats or an open chat
(`NoExceptionTextTest`). The section's reads share one open request with every other screen that
asks for the same list (CIRISClient#647, `SlowNodeReadsTest`).

**What the model leaves out.**

* **Which request.** The model has one row; two requests at once, and which of
  them a sheet is about, are outside it (`CSD5.md` §6).
* **A press while an answer is being sent.** The code drops it with no sign
  (`if (!busy)` on each chip). The model's writes answer at once, so it has no
  such state; the accept can take several seconds on a 0.6 node
  (`address_to_contact` waits up to six times 700 ms) and nothing is drawn
  while it does.
* **A Decline on a row that has just moved.** Once an unproven invitation is
  answered, the next row stands where it stood, and a line that comes above the
  rows moves them all: a second press meant for the first would decline another
  person too, for good. So after such a change no row of People takes a Decline
  for 0.7 s, neither these nor the contacts' under them (`rowsStand`).
* **People's own list.** An accepted request makes People read its contacts
  again (`onAccepted`); that read is CSD-005's.
* **The poll's period**, and the wording of every line.
* **How many.** `many` is one answer for two things the page tells apart: the number is said whenever more wait than
  the rows drawn, and "Show more" is offered only while the page keeps more than it draws (it keeps 200). The
  unproven invitations share the rows and are counted in the number; the model says `many` of the requests only.

```yaml csd:inputs
local:
  # The Ignored section is open (`showIgnored`, a `remember` of the section). It is kept while the section is on
  # screen, whatever the list holds, so it has no `lives_while`.
  show_ignored: {type: bool}
  # THE OUTCOME LINE: what the last accept, ignore or un-ignore left on the screen, replaced by the next one's
  # result. Each value names the act it answers. `*_refused` is the node's answer with its id (`reason_id`);
  # `*_failed` is no answer, and is never drawn as a refusal. `accepted` is the add's 2xx with no reason id; `held`
  # is a 2xx that carries one (a 0.5 node's 202 `contacts.awaiting_key_body`): accepted, and not a contact yet.
  result: {type: enum, values: [none, accepted, held, ignored, unignored, unproven_accepted, unproven_declined, unproven_refused, unproven_failed, accept_refused, accept_failed, ignore_refused, ignore_failed, unignore_refused, unignore_failed, ignored_all, brought_back, all_refused, all_failed], keyed_on: reason_id}
reads:
  # GET /v1/contacts/requests at the node URL (CIRISApiClient.listContactRequests). CIRISServer v0.7.5
  # src/contacts_chat.rs `list_contact_requests` (564-593) answers {requests, total, ignored}.
  #   listed:     a 200.
  #   refused:    a non-2xx with a reason id: 401, 403 or 503 `auth.owner_gate.*` (`require_owner`), 403
  #               `contacts.delegation_denied` (a delegated session without the chat-read verb), 503
  #               `contacts.store_unavailable`.
  #   not_served: a 404 with no reason id, from a 0.5 node older than 0.5.237, which has no such route. The client
  #               draws the same for a 503 whose id or detail names `awaits_persist` (an early 0.6 node); v0.7.5
  #               does not send that on this route.
  # `waiting`: `requests` holds an entry. `ignored`: `ignored` holds one: on a 0.5 node from 0.5.237, and on a node
  # from v0.7.7 on. A 0.6 node up to v0.7.6 lists none (`ignored: []`, v0.7.5 line 576).
  # `ignorable`: the waiting entries carry an `ignore` member, the node's own offer of that answer. A 0.5.237
  # entry carries `ignore: {method, path}` (CIRISServer#820, as this card recorded it; not re-read), and so does every
  # waiting entry from v0.7.7 on (`contact_requests_split_of`, v0.7.7 line 548). An entry of v0.7.5 or v0.7.6
  # (`contact_requests_of`, 530-558) carries `accept` and no `ignore`.
  # `many`: more wait than the rows drawn (section 2.3): the device's `total`, or the list where that is longer, against
  # the three rows a visit begins with and the ten more of each press. `ignored_many`: the same of the ignored ones,
  # ten at a time.
  # `for_all`: the device names `contacts:requests_paged` (CIRISServer `src/rooms/asked.rs`, FSD/NOTIFICATIONS.md
  # section 9). The page then asks `?limit=` for the rows it draws and the ten after them, 200 at most, and
  # `&ignored=true` only while the ignored ones are open; `ignored` is then the device's `ignored_total` being more
  # than none. On a device without the word the read is the whole list, as before.
  requests:
    via: {verb: GET, path: /v1/contacts/requests}
    of: []
    carries:
      kind:      {type: enum, values: [listed, refused, not_served], keyed_on: reason_id, served_by: node}
      waiting:   {type: bool, facet: data}
      ignored:   {type: bool, facet: data}
      ignorable: {type: bool, facet: data}
      many:      {type: bool, facet: data}
      ignored_many: {type: bool, facet: data}
      for_all:   {type: bool, facet: data}
    where:
      # Only a list holds entries.
      - "requests.kind = listed or not requests.waiting"
      - "requests.kind = listed or not requests.ignored"
      # `ignorable` is said of the waiting entries.
      - "requests.waiting or not requests.ignorable"
      # More than the rows drawn is said of what is listed.
      - "requests.waiting or not requests.many"
      - "requests.ignored or not requests.ignored_many"
      # Only a list says what its device can do.
      - "requests.kind = listed or not requests.for_all"
  # GET /v1/self/invites, the two-person rows with `inviter_proven` null or false only (`InviteInbox.unprovenPairRooms`),
  # read with the requests. A read that failed keeps what was drawn and says nothing: CSD-005 reports the same route.
  unproven:
    via: {verb: GET, path: /v1/self/invites}
    of: []
    carries:
      waiting: {type: bool, facet: data}
  # GET /v1/contacts/requests/settings → {who_may_ask: anyone | nobody}, for this device, read with the requests on a
  # device that names `contacts:requests_paged` and not asked elsewhere. `nobody`: the device takes no request for now.
  # A read that failed says nothing, and a word this app does not know offers nothing.
  who:
    via: {verb: GET, path: /v1/contacts/requests/settings}
    of: []
    carries:
      nobody: {type: bool, facet: data}
writes:
  # The two answers to an unproven invitation, by its own id. The acceptance is confirmed always; the decline's cell is one
  # step.
  accept_unproven:  {via: {verb: POST, path: "/v1/self/invites/{proposal_id}/accept"}, sends: [], row: {family: "membership:{stage}", verb: attest, scope: community}, stage: acceptance, confirm: true, observed_by: unproven.waiting}
  decline_unproven: {via: {verb: POST, path: "/v1/self/invites/{proposal_id}/decline"}, sends: [], row: {family: "membership:{stage}", verb: attest, scope: community}, stage: decline, confirm: false, observed_by: unproven.waiting}
  # Accept: the entry's own `accept` route, POST /v1/contacts {key_id} (CSD-005's add). The client sends it only
  # when the entry names that route (api/ContactRequestsApi.kt `acceptKeyOf`). What it puts down on v0.7.5
  # (src/contacts_chat.rs `add_contact_for_owner`, 1024-1314): dial-hint records for the person, kept on this node
  # and unsigned; then, signed with the person's own key when it is open here (`address_to_contact`, src/rooms.rs
  # 4464-4543; `ADDRESSED_ROWS_AWAIT_PERSIST = false`, line 992), or by the person's other node on a device that
  # holds no key of theirs (`address_via_own_node`, lines 1178-1185), the person's owner binding of this node at
  # `self`, addressed to the new contact, and the person's device occurrence at `self`, addressed to them too
  # (signed at src/rooms.rs:4651). The row named here is the occurrence: `identity:occurrence` attest, whose cell
  # confirms always (packaging/model/transitions.json; CC 3.3.6.4). The owner binding's own cell (`ownership:*`
  # authorize at `self`) would take one step; the write is held to the stricter of the two. On a 0.5 node the same
  # route writes the person's `consent:replication:v1` grant at `federation`, which is confirmed too.
  # Shows afterwards as the request gone from the list read again. `added`: a 2xx with no reason id. `held`: a 2xx
  # with one (0.5: 202 `contacts.awaiting_key_body`); v0.7.5 has no such arm on this path.
  accept:   {via: {verb: POST, path: /v1/contacts}, sends: [], row: {family: "identity:occurrence", verb: attest, scope: self, addressed: true}, confirm: true, answers: [added, held], observed_by: requests.waiting}
  # Ignore: POST /v1/contacts/requests/{grant_attestation_id}/ignore. On 0.5.237 it is the owner's own local row
  # citing the grant, never promoted and never served (`contact:request:ignored:v1`, a dimension the pinned
  # registry does not name), so it puts down no row of a registered family: `row: null`. Un-ignore undoes it, so it
  # takes one step. A 0.6 node up to v0.7.6 keeps no ignore: `ignore_contact_request` (v0.7.5, 612-679) always answers
  # 503 `contacts.store_unavailable`. From v0.7.7 on it is a mark in this device's own store, no row at all, and the
  # answer is a 200 (v0.7.7, 618-671).
  ignore:   {via: {verb: POST, path: "/v1/contacts/requests/{grant_id}/ignore"}, sends: [], row: null, confirm: false, observed_by: requests.ignored}
  # Un-ignore: DELETE on the same path. On 0.5.237 a local `withdraws` citing the ignore; Ignore undoes it. Up to
  # v0.7.6 (`unignore_contact_request`, v0.7.5 683-739) it answers 404 `contacts.request_not_ignored`; from v0.7.7 on
  # it drops the mark and answers 200 (v0.7.7, 675-724).
  unignore: {via: {verb: DELETE, path: "/v1/contacts/requests/{grant_id}/ignore"}, sends: [], row: null, confirm: false, observed_by: requests.waiting}
  # Ignore all: POST /v1/contacts/requests/ignore-all {up_to}, the cursor of the newest request the page holds, so that
  # one arriving meanwhile is not put away unseen. The same mark as Ignore, on this device, no row; the answer says how
  # many. Bring them back undoes it, so it takes one step.
  ignore_all: {via: {verb: POST, path: /v1/contacts/requests/ignore-all}, sends: [], row: null, confirm: false, observed_by: requests.ignored}
  # Bring them back: DELETE on the same path. Who was ignored one at a time stays ignored.
  bring_back: {via: {verb: DELETE, path: /v1/contacts/requests/ignore-all}, sends: [], row: null, confirm: false, observed_by: requests.waiting}
  # Who can ask: PUT /v1/contacts/requests/settings {who_may_ask}. A setting of this device, no row. With `nobody` no
  # request is shown or told and whoever asks learns nothing; they are there again with `anyone`. Undone by the other
  # press, so it takes one step.
  who_set:    {via: {verb: PUT, path: /v1/contacts/requests/settings}, sends: [], row: null, confirm: false, observed_by: who.nobody}
defs:
  has_list:     "requests = ok and requests.kind = listed"
  has_waiting:  "has_list and requests.waiting"
  has_unproven: "unproven = ok and unproven.waiting"
  has_ignored:  "has_list and requests.ignored"
  ignored_open: "has_ignored and show_ignored"
  # Ignore is offered where the node offers it.
  can_ignore:   "has_waiting and requests.ignorable"
  # Who can ask, as the device last said.
  takes_none:   "has_list and who = ok and who.nobody"
  takes_any:    "has_list and who = ok and not who.nobody"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ContactRequestsSection.kt
instances:
  # The read in each outcome. Four of them draw nothing a person sees, on purpose: before the first answer (People's
  # own list is loading too), an answered list with no request (People's list speaks), and a node with no such route
  # (never "no requests"). Each still carries a tag, on a zero-height marker.
  - id: requests
    primitive: StateBlock
    of: requests
    states:
      idle:             "requests = idle"
      loading:          "requests = pending"
      error:            "requests = failed"
      refused:          "requests = ok and requests.kind = refused"
      not_on_this_node: "requests = ok and requests.kind = not_served"
      empty:            "has_list and not requests.waiting"
      populated:        has_waiting
    was: {idle: contact_requests_loading, loading: contact_requests_loading, error: contact_requests_error, refused: contact_requests_error, not_on_this_node: contact_requests_unsupported, empty: contact_requests_empty, populated: contact_requests_list}
  # One row per waiting request: who asks, as far as the node says, the head of their key, and when they asked.
  # The row has no press of its own (`onClick = null`); its answers are the chips on it.
  - {id: request, primitive: ItemRow, of: requests, per: request, present: has_waiting, was: "row_contact_request_$id"}
  # How many wait, in place of the heading, where that is more than the rows drawn (section 2.3).
  - {id: request_count, primitive: FieldRow, of: requests, present: "has_waiting and requests.many"}
  # An invitation whose sender was not proven: a row of its own, never the contact's.
  - {id: unproven, primitive: ItemRow, of: unproven, per: invite, present: has_unproven, was: "row_contacts_unproven.$id"}
  # Decline takes one step, so the row says before it that whoever invited is told.
  - {id: unproven_decline_told, primitive: FieldRow, of: unproven, per: invite, present: has_unproven, was: "txt_contacts_unproven_decline_told.$id"}
  # The Ignored section, opened by its toggle: one row per ignored request.
  - {id: requests_ignored, primitive: CardShell, of: requests, present: ignored_open, was: contact_requests_ignored_list}
  - {id: request_ignored, primitive: ItemRow, of: requests, per: ignored, present: ignored_open, was: "row_contact_request_ignored_$id"}
  # Over the ignored rows on a device that answers for all: what "Bring them back" brings back.
  - {id: request_bring_back_hint, primitive: FieldRow, of: requests, present: "ignored_open and requests.for_all"}
  # The device takes no request for now: said wherever the list is drawn, so that an empty list is not read as nobody
  # having asked.
  - {id: request_nobody_now, primitive: FieldRow, of: who, present: takes_none}
  # ── The outcome line: what the last answer left. At most one of the three below, each under its own tag. No
  # answer is never drawn under a refusal's tag. ──
  - {id: request_notice, primitive: FieldRow, present: "result = accepted or result = held or result = ignored or result = unignored or result = unproven_accepted or result = unproven_declined or result = ignored_all or result = brought_back", was: contact_requests_notice}
  - {id: request_refusal, primitive: FieldRow, present: "result = accept_refused or result = ignore_refused or result = unignore_refused or result = unproven_refused or result = all_refused", was: contact_requests_refusal}
  - {id: request_not_known, primitive: FieldRow, present: "result = accept_failed or result = ignore_failed or result = unignore_failed or result = unproven_failed or result = all_failed"}
  # Its own confirm: whom it says it is from, that this device can't tell, and who signs.
  - id: unproven_accept
    primitive: ConfirmSheet
    while: has_unproven
    was: {root: sheet_contacts_unproven_accept, note: contacts_unproven_accept_note, fact_1: contacts_unproven_accept_fact_1, fact_2: contacts_unproven_accept_fact_2, fact_3: contacts_unproven_accept_fact_3, confirm: btn_contacts_unproven_accept_confirm, cancel: btn_contacts_unproven_accept_cancel}
    confirm:
      - issue: accept_unproven
        on_ok: [{set: {result: unproven_accepted}}, {ask: unproven}]
        on_refused: [{set: {result: unproven_refused}}, {ask: unproven}]
        on_fail: [{set: {result: unproven_failed}}, {ask: unproven}]
  # Accept is confirmed: who, what, and what it means, then the entry's own accept route.
  - id: request_accept
    primitive: ConfirmSheet
    while: has_waiting
    was: {root: sheet_contact_request_accept, note: contact_request_accept_note, fact_1: contact_request_accept_fact_1, fact_2: contact_request_accept_fact_2, fact_3: contact_request_accept_fact_3, confirm: btn_contact_request_accept_confirm, cancel: btn_contact_request_accept_cancel}
    confirm:
      - issue: accept
        on_ok:
          added: [{set: {result: accepted}}, {ask: requests}]
          held:  [{set: {result: held}}, {ask: requests}]
        on_refused: [{set: {result: accept_refused}}, {ask: requests}]
        on_fail: [{set: {result: accept_failed}}, {ask: requests}]
```

```yaml csd:acts
acts:
  # The section asks by itself when People draws it (`DisposableEffect { viewModel.startPolling() }`). It is not a
  # control and no tag is drawn for it; the model writes it as a press, offered once, while nothing has been asked
  # (as CSD-005's `load`).
  - {id: requests_load, present: "requests = idle", effect: [{ask: requests}, {ask: unproven}, {ask: who}]}
  # The section reads again every 15 s while it is on screen, after a read that failed too (`POLL_MS`). Not a
  # control. NOTE: the model's `ask` drops the old answer, so as modelled the rows go on every quiet read; the code
  # keeps them (gap `requests-poll-keeps-answer`).
  - {id: requests_poll, present: "requests = ok or requests = failed", effect: [{ask: requests}, {ask: unproven}, {ask: who}]}
  - {id: unproven_accept_open, per: invite, present: has_unproven, effect: [{set: {result: none}}, {open: unproven_accept}], was: "btn_contacts_unproven_accept_open.$id"}
  - id: unproven_decline_open
    per: invite
    present: has_unproven
    effect:
      - issue: decline_unproven
        on_ok: [{set: {result: unproven_declined}}, {ask: unproven}]
        on_refused: [{set: {result: unproven_refused}}, {ask: unproven}]
        on_fail: [{set: {result: unproven_failed}}, {ask: unproven}]
    was: "btn_contacts_unproven_decline_open.$id"
  # Accept on a row opens the confirm. Starting an answer puts the last outcome line away (`clearMessages`).
  - {id: request_accept_open, per: request, present: has_waiting, effect: [{set: {result: none}}, {open: request_accept}], was: "btn_contact_request_accept_$id"}
  # Ignore: one step, no confirm.
  - id: request_ignore
    per: request
    present: can_ignore
    effect:
      - issue: ignore
        on_ok: [{set: {result: ignored}}, {ask: requests}]
        on_refused: [{set: {result: ignore_refused}}, {ask: requests}]
        on_fail: [{set: {result: ignore_failed}}, {ask: requests}]
    was: "btn_contact_request_ignore_$id"
  # "Show more": ten more rows of those the page keeps. Which rows are drawn is outside the model, so it changes nothing
  # the model holds (as CSD-002's `group_toggle`).
  - {id: request_more, present: "has_waiting and requests.many", effect: []}
  # Block…, the last and quietest of the row's chips, where the device names `peer:block`: CSD-152's panel. It sends nothing.
  - {id: request_block, per: request, present: has_waiting, effect: [{leave: true}], was: "btn_contact_request_block_$id"}
  # "Ignored (n)" and "Hide ignored": opens and closes the Ignored section.
  - {id: requests_ignored_toggle, present: has_ignored, effect: [{toggle: show_ignored}], was: contact_requests_ignored_toggle}
  - id: request_unignore
    per: ignored
    present: ignored_open
    effect:
      - issue: unignore
        on_ok: [{set: {result: unignored}}, {ask: requests}]
        on_refused: [{set: {result: unignore_refused}}, {ask: requests}]
        on_fail: [{set: {result: unignore_failed}}, {ask: requests}]
    was: "btn_contact_request_unignore_$id"
  # "Show more" under the ignored rows, ten at a time.
  - {id: request_ignored_more, present: "ignored_open and requests.ignored_many", effect: []}
  # ── Answers for all of them (section 2.3), on a device that names `contacts:requests_paged` ──
  # "Ignore all", beside the number and only there: a few requests are answered one at a time.
  - id: request_ignore_all
    present: "has_waiting and requests.many and requests.for_all"
    effect:
      - issue: ignore_all
        on_ok: [{set: {result: ignored_all}}, {ask: requests}]
        on_refused: [{set: {result: all_refused}}, {ask: requests}]
        on_fail: [{set: {result: all_failed}}, {ask: requests}]
  # "Bring them back", over the ignored rows.
  - id: request_bring_back
    present: "ignored_open and requests.for_all"
    effect:
      - issue: bring_back
        on_ok: [{set: {result: brought_back}}, {ask: requests}]
        on_refused: [{set: {result: all_refused}}, {ask: requests}]
        on_fail: [{set: {result: all_failed}}, {ask: requests}]
  # "Take no requests for now", once somebody has asked, and "Take requests again" beside the line that says none are
  # taken. Neither leaves an outcome line where it worked: the line above, or its absence, says it.
  - id: request_who_nobody
    present: "takes_any and (requests.waiting or requests.ignored)"
    effect:
      - issue: who_set
        on_ok: [{set: {result: none}}, {ask: who}, {ask: requests}]
        on_refused: [{set: {result: all_refused}}, {ask: who}, {ask: requests}]
        on_fail: [{set: {result: all_failed}}, {ask: who}, {ask: requests}]
  - id: request_who_anyone
    present: takes_none
    effect:
      - issue: who_set
        on_ok: [{set: {result: none}}, {ask: who}, {ask: requests}]
        on_refused: [{set: {result: all_refused}}, {ask: who}, {ask: requests}]
        on_fail: [{set: {result: all_failed}}, {ask: who}, {ask: requests}]
  # The outcome line's one Close. It puts the line away and changes nothing else.
  - {id: request_result_close, present: "result != none", effect: [{set: {result: none}}]}
```

**Old tags.** Every tag `ContactRequestsSection.kt` draws is claimed by a `was:`
above (`python3 packaging/check_csd5.py --tags CSD-109` prints the rename list).
None of them carries the surface id, so each is renamed when the section moves
to the derived tags; the draft flow and CIRISAgent's cross-platform chat stage
drive the old ones (§4) and move with it. Two pairs of states share one old
tag: `idle` and `loading` (`contact_requests_loading`), and `error` and
`refused` (`contact_requests_error`).

**Block…** stands after Ignore where the device refuses blocked people (`peer:block`, CIRISClient#512). It opens CSD-152's
panel about the person who asks; a blocked person's request is no longer shown and no new one is taken. An invitation
whose sender is not proven offers none: it only claims to be from the person it names. Where the device says that such an
invitation has no proof of being from them (`inviter_proven: false`, not `null`), the row says so ("This invitation says it's from {who},
but this device found no proof of that.") and the claimed name titles nothing (CSD-106 section 1).

**Every place the code does not do what this section says.** Each entry is
checked against the tree by `packaging/check_csd_code_gaps.py`, and is deleted
in the commit that closes it.

```yaml csd:code_gaps
- id: requests-poll-keeps-answer
  card: 'the 15 s read is an `ask`, and the model''s `ask` drops the old answer first (CSD/5 L3): as modelled the rows go on every quiet read, a failed one draws the error state, a refused one the refusal, and an open accept sheet closes'
  code: 'ContactRequestsViewModel.reload keeps the rows across a quiet read and after one that failed or was refused (a refusal with an id is then drawn nowhere), and sets loading only over a list it has not read yet; only a bare 404, or a 503 naming `awaits_persist`, replaces them. The code is right for a timed read that failed; the model, as this card writes the read with `ask`, cannot say so; registry draft 8 has `reask` for a read that keeps what it holds, and this card is not rewritten to it yet (CSD5 section 6, as CSD-005 `poll-keeps-answer`)'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ContactRequestsViewModel.kt
  open_while: 'before is ContactRequestsRead\.Loaded -> before'
  blocked_on: 'the rewrite of this card to `reask`, which registry draft 8 has for a read that keeps its answer (CSD5 section 4)'
- id: requests-name-not-sent
  card: 'the row and the line name the person as they named themselves, marked as their claim'
  code: 'the device sends `requester_label: null` with every request (0.7.10 too), so both say "Someone wants to connect". A sealed name is planned (`requester_label` with `requester_label_claimed: true`); the words for it are in place'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/federation/ContactRequest.kt
  open_until: 'requester_label_claimed'
  blocked_on: 'CIRISServer#1139'
- id: requests-closed-phone
  card: 'who wants to connect is told wherever the person is'
  code: 'a phone''s app that is closed or away for more than 30 s asks nothing and gets no push, and phones are not asked for the permission to notify until there is one'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/WaitingRequestsViewModel.kt
  open_until: 'pushToken'
  blocked_on: 'CIRISClient#675'
```

### 2.2 Wherever the person is (Eric, 2026-12-26)

"When someone wants to connect it needs to show up as a notification (we have a notification system for deferrals etc...) in
the app". Three things, from one read:

* **A count on People**, in the bar on its sign and in the rail beside its name: how many wait, whatever was put away. It is
  no part of the bar's label, which the bar measures; it is in the entry's accessible name.
* **A line under the top bar** on every page but People and a call's stage: "Someone wants to connect" (with a name they
  gave themselves, "{label} (they named themselves) wants to connect", cut to 24 characters), or "Several people want to
  connect" from two on. A press opens People, at the request. The X puts it away. Put away, pressed, or seen on People it
  doesn't come back for that request, also after a restart; the count stays until it is answered. It comes only once
  nothing was pressed or scrolled for a second, and what takes its place takes no press for 0.7 s. It is the shell's line
  for what waits (CSD-149 §2.5), which a decision (CSD-041) shares, after the requests. **It is no `notice_*`** (CSD-146):
  the ruling keeps those for standing states and leaves their order and putting away open, and this waits for an answer.
* **A notification of the system**, while the app is not in front: one for all who wait, in place of the last, and no
  request is told twice, also after a restart. While it stands it is not sent again for those who come after (§2.3). It is the system the deferrals already had (`ApprovalNotifier`), with a memory of its own. It
  says "Someone wants to connect" and "Open CIRIS to answer." and **never who**: what a stranger calls themselves is not
  for a locked screen. A press opens People. When nobody waits any more it is taken back. One that arrives while the app
  is in front is not told later.

**The read.** For as long as somebody is signed in, `GET /v1/contacts/requests` and `GET /v1/self/invites` every 30 s, like the
approvals' (`WaitingRequestsViewModel`); no request of the app leaves while it is away (`AppVisibility`, 30 s of grace). What
the open People page reads comes in too, so the count and the line go with the answer. A read that fails keeps what was known.
`ignored` is neither counted nor told. The device leaves out whoever is blocked with "refuse", person and device, also for a
request from before the block (CIRISServer's word, 2026-12-26, and its source at 991ba05e); after an unblock the request is listed again under its own
id, so what was told is not told again.

**What can't be.** A phone's app that is closed, or away for more than those 30 s, learns of nothing: it asks nothing, and there
is no push (CIRISClient#675). Phones are not asked for the permission to notify while it would buy only those 30 s (the
coordinator's yes, 2026-12-26): **open, with #675.** So on Android 13 and later and on an iPhone a notification comes only where
the permission is there already; the count and the line need none. On a computer Java tells of no press on a notice, so it
says who waits and leads nowhere. On an iPhone a press that *starts* the app opens its first page, where the line stands.

### 2.3 Many at once (Eric, 2026-12-30)

"Contact requests are shown silently", and they are "the one surface for spam so make sure the client handles thousands
or millions organically, no freezing just a number and some options to address". A request, and an invitation nobody
proved, are what somebody who is no contact can send, in any number. So neither is ever drawn, read into memory or
told one each.

* **A few rows and a number.** A visit draws the newest three, the invitations first. Where more wait, the heading is
  the number: "Want to connect: 412. Shown here: the newest 3." "Show more" draws ten more. The page keeps the newest
  200 of each kind and no more; who is answered or ignored leaves, and the next come with the read after it. The number
  is the device's own count (`total`), which may be more than it sends.
* **The ignored ones the same**: the number on the toggle, ten rows, "Show more".
* **The count on People** is that number, drawn as "99+" above 99 (the shell's rule for every count).
* **One notification, sent once.** While it stands it is not sent again, however many more come; it is sent once more
  when "someone" has become "several", and again only after the person has had the app in front. It names nobody, and
  what it remembers as told has an upper bound.
* **Answers for all of them**, on a device that names `contacts:requests_paged`. Beside the number, and only there:
  **"Ignore all"**, which ignores every request up to the newest one the page holds, so that one arriving meanwhile is
  not ignored unseen. One step, like Ignore: it is private and undone. Its line says how many and that nobody is told:
  "Ignored: 412. Nobody is told. You can bring them back under Ignored." Over the ignored rows stands **"Bring them
  back"** with what it does, "Brings back everybody you ignored with "Ignore all"."; who was ignored one at a time
  stays ignored. Invitations are not among them: the device keeps few of those (section 3).
* **Who can ask, on this device.** Once somebody has asked: **"Take no requests for now"**. Then no request is shown
  or told and whoever asks learns nothing; the page says "You've set this device to take no requests. Whoever asks
  isn't told." with **"Take requests again"**, wherever the list is drawn, so that an empty list is not read as nobody
  having asked. What came meanwhile is there again afterwards. Both take one step and leave no outcome line where
  they worked: the line, or its absence, is the outcome.
* **Only what is drawn is read.** On such a device the page asks for the rows it draws and the ten after them, 200 at
  most, in the order they came to the device (the date a sender states changes nothing), and for the ignored ones only
  while their section is open. Until then they are the number on the toggle.
* **A device without the word** is read whole, as before, and offers none of this.

**What the device does about a flood** is CIRISServer's and CIRISEdge's: how many rows of strangers a device keeps, and
in which order it lists them. The page is right for any number it is sent. **Not yet shown on a real device:** no flow
seeds many requests, so this is proven against a device of the tests' own, written to CIRISServer's
`tests/contact_requests_flood.rs` (CIRISClient#761).

## 3. Contracts (who)

Node-owned, at the node URL (`ContactsViewModel.nodeUrl`, as CSD-005 calls
the contact routes), never `$baseUrl`. **CIRISServer 0.5.237** (CIRISServer#819,
requests and accept; #820, ignore; spec `FSD/MEMBERSHIP_INVITES.md` §8 and
§8.1) **and 0.6**, which serves the same four routes over different rows.

**Where each fact comes from.** The 0.5.237 facts are as this card recorded
them from those two issues; they were not re-read. The 0.6 facts were read from
the CIRISServer v0.7.5 source (`src/contacts_chat.rs`, `src/rooms.rs`,
`src/auth/refusal.rs`), and what a node does with an ignore from v0.7.7 on from
the v0.7.7 and 0.7.8 source. v0.7.5's route list names all four routes
(`GET /v1/contacts/requests`, `POST` and `DELETE
/v1/contacts/requests/{grant_id}/ignore`, `POST /v1/contacts`). Nothing in this
section was observed on a running node for this revision.

| value | endpoint | owner | state |
|---|---|---|---|
| the requests | `GET /v1/contacts/requests` → `{requests: [entry], total, ignored: [entry + ignore_id]}`; a 0.5.237 entry = `{kind: "contact", requester_key_id, requester_label, grant_attestation_id, granted_by_key_id, granted_to_key_id, requested_at, grant, accept: {method: "POST", path: "/v1/contacts", body: {key_id}}, ignore: {method: "POST", path}}` | CIRISServer | **0.5.237** (#819; `ignored`, `ignore` and `requester_label` from #820). A request is a grant naming you from someone you have not granted back: **one entry per person** (the newest live grant), keyed by `grant_attestation_id`. A withdraw and re-add is a new grant and a new request. **No TTL**: a request lasts as long as its grant (withdrawn, expired, or past `grant.valid_until`). It leaves the list once they are your contact. **0.6 (v0.7.5, `list_contact_requests` 564-593, `contact_requests_of` 530-558)**: `{requests, total, ignored: []}`. A request is an owner binding another person addressed to this owner (`src/rooms.rs` `inbound_contact_bindings`), one entry per person (the newest), less the people this node already records as contacts. An entry is `{kind, requester_key_id, requester_label: null, requester_node_key_id, grant_attestation_id, granted_by_key_id, granted_to_key_id, requested_at, accept}`: `grant_attestation_id` is that binding's row id, `requester_label` is always null, and there is no `grant` and, up to v0.7.6, no `ignore`. **From v0.7.7 on** (`contact_requests_split_of`, 503-558) a waiting entry also carries `ignore: {method: "POST", path}`, and `ignored` holds the requests ignored on this device, each with `ignore_id` (its own `grant_attestation_id`) and `unignore: {method: "DELETE", path}` instead; `total` counts the waiting ones. Refusals: `auth.owner_gate.*` (401, 403, 503), 403 `contacts.delegation_denied`, 503 `contacts.store_unavailable`. **The only read this card makes** |
| whether a contact is mutual | `GET /v1/contacts` rows gain `mutual: bool` — has that person added this owner back | CIRISServer | **0.5.237** (#820). The requester's row for the other person is `mutual: false` (CSD-005's pending row) until they accept, then `true`; ignore never changes it. Absent on older nodes, where CSD-005 is unchanged. **0.6**: each row carries `mutual` (v0.7.5 `list_contacts`, line 822) |
| the same requests, in the invitation inbox | `GET /v1/self/invites` → `contact_requests: [entry]` beside `invites` | CIRISServer | **0.5.237 and 0.6** (v0.7.5 `src/membership_invites.rs:133`), **not read here.** Pending only, no `ignored`. CSD-106's inbox model reads this route for groups; it ignores `contact_requests`, so a request is never drawn twice |
| accept | the entry's `accept`: `POST /v1/contacts {key_id}` | CIRISServer | **live since 0.5.185** (CSD-005's add). The client sends the entry's body as given rather than building it, and only to this route (`acceptKeyOf`). On 0.5 the outcomes are CSD-005's: added, `freshly_emitted: false`, or 202 `contacts.awaiting_key_body` (a pending row; unlikely here, since the grant was admitted, but possible while the add ladder waits on the person's key body). **0.6 (v0.7.5 `add_contact_for_owner`, 1024-1314)**: 200 `{key_id, identity, device_rows_addressed, device_rows_not_addressed_reason, kind, nodes, recorded_at, contact, freshly_added}`, with no 202 arm on this path. It records dial hints for the person and, with the person's key open on this node, signs and addresses the person's owner binding and device occurrence to the new contact (§2.1). Refusals: `auth.owner_gate.*`, 403 `contacts.delegation_denied`, 400 `contacts.malformed_body`, 400 `contacts.self_contact`, 404 `contacts.unknown_fed_id`, 503 `contacts.store_unavailable`. **Not undone by a later removal**: `remove_contact` (line 1544) deletes this node's dial-hint records and withdraws nothing that was addressed |
| ignore | `POST /v1/contacts/requests/{grant_attestation_id}/ignore` → 200 `{state: "ignored", grant_attestation_id, ignore_id}` | CIRISServer | **0.5.237** (#820). Private: the requester's node never learns. Reversible. **0.6 up to v0.7.6 (v0.7.5 `ignore_contact_request`, 612-679): refused every time**, 503 `contacts.store_unavailable`, because `contact_requests_split` (517-525) returns `contacts.awaits_persist` unconditionally (a delegated session gets 403 `contacts.delegate_may_not_answer` first). **From v0.7.7 on (618-671): kept**, as a mark on this device that is never signed or sent (CIRISServer#1060); `ignore_id` is the request's own `grant_attestation_id` |
| un-ignore | `DELETE /v1/contacts/requests/{grant_attestation_id}/ignore` → 200 `{state: "pending", grant_attestation_id, withdrawal_id}` | CIRISServer | **0.5.237** (#820). **0.6 up to v0.7.6 (v0.7.5 `unignore_contact_request`, 683-739)**: 404 `contacts.request_not_ignored`, since nothing can be ignored there; the section that offers it is never drawn, because `ignored` is always empty. **From v0.7.7 on (675-724)**: the mark is dropped and the request waits again; `withdrawal_id` is null, because no row is written |
| refusals | `contacts.request_not_found` (404: not a pending request), `contacts.request_not_ignored` (404: un-ignore of a request that is not ignored), `contacts.delegate_may_not_answer` (403: a delegate session read the list but may not answer) | CIRISServer | **0.5.237**, and in the English bundle. Rendered by id through `NodeRefusal`. A refusal of an answer re-reads the list (the request was answered elsewhere, or withdrawn). All three are in the 0.6 source too; up to v0.7.6 `contacts.request_not_found` cannot be reached, because the 503 comes first, and from v0.7.7 on all three can |
| many at once | `GET /v1/contacts/requests?limit=&before=` → the newest `limit`, each with a `cursor`, `total` and `ignored_total` counted, ignored ones only with `?ignored=true`; `POST /v1/contacts/requests/ignore-all {up_to}` → `{ignored, total, ignored_total}` and `DELETE /v1/contacts/requests/ignore-all` → `{unignored, total, ignored_total}`; `GET /v1/contacts/requests/settings` → `{who_may_ask: anyone or nobody}` and `PUT /v1/contacts/requests/settings {who_may_ask}`, which answers the same; on `GET /v1/self/notifications/events`, `request` at most every 5 s with `waiting`. The feature word is `contacts:requests_paged` | CIRISServer | **agreed 2026-12-30; on CIRISServer's branch `feat/notifications` (`src/rooms/asked.rs`, `tests/contact_requests_flood.rs`, FSD/NOTIFICATIONS.md section 9), in no release yet.** `limit` is 1 to 200; a query with no `limit` answers the newest 100 of both, as an app from before the pages reads it. The client asks `?limit=` only where the device names the word, and does not use `before` and `next`: it keeps what it draws. `ignore-all` and the setting are the owner's alone (a delegate is refused, `contacts.delegate_may_not_answer`); a `limit` or `up_to` the device cannot read is 400 `contacts.bad_page`, a setting it does not know 400 `contacts.bad_request_settings`. `GET /v1/self/invites?limit=&before=` pages the same way, and the device keeps at most 100 invitations from everybody who is no contact, proven or not, and at most 5 for each contact whose name an invitation carries without proof; the client reads that list whole. With `who_may_ask: nobody` only the waiting requests are hidden: `ignored_total` stays the true number and `?ignored=true` still lists them. A device without the word: the client takes `total` where it is larger than the list it was sent, and draws §2.3 from that |
| push | none | CIRISServer | **not served**, by the server's own account: there is no event stream for invites or requests. The client polls (§2) |
| decline | `POST /v1/contacts/requests/{grant_attestation_id}/decline` → `{state: "declined", decline_id}` (shape mirrors ignore) | CIRISServer · CIRISPersist | **not available, on purpose**: a decline must be addressed to the requester's node alone (CIRISPersist#1121, after persist v60). No Decline control is drawn until the route answers; the tag is reserved, `btn_contact_request_decline_*` |

## 4. Flow (how)

**One node can assert the surface; only two can assert a request.** A request
is written by the other person's node and reaches this one by replication.

On one node (`testing/flows/drafts/csd-109-contact-requests.yaml`):

- Land on `Contacts` on a 0.5.237 node or a 0.6 one. `contact_requests_empty`
  is composed; `contact_requests_error` is not.
- On a node older than 0.5.237, `contact_requests_unsupported` is composed and
  no `contact_requests_*` sentence is visible.

Across two nodes (`testing/gate/two_node.py`, Ada and Cy, peered), the steps
CIRISAgent's cross-platform chat stage will drive:

1. **Ada adds Cy by code** (CSD-005 `input_contacts_add_key` → `btn_contacts_add_submit` → `sheet_contacts_add` → `btn_contacts_add_confirm`; nothing is sent before the confirm). Ada's list shows Cy as a contact or a pending row.
2. **Cy sees the request.** Within 60 s (polling, §2), `row_contact_request_{grant}` is visible on Cy's People. Cy has not added Ada.
3. **Ignore path (a 0.5.237 node, or one from v0.7.7 on; a 0.6 node up to v0.7.6 refuses the ignore, §3).** Cy taps `btn_contact_request_ignore_{grant}`. The row leaves the requests and appears as `row_contact_request_ignored_{grant}` after opening the Ignored section. **Ada's view is unchanged**: her row for Cy stays `mutual: false`. Cy taps `btn_contact_request_unignore_{grant}`; the row returns.
4. **Accept path.** Cy taps `btn_contact_request_accept_{grant}` → `sheet_contact_request_accept` with its three facts → `btn_contact_request_accept_confirm`. Cy's list now has `contacts_row_{ada}`; the request row is gone on the re-read.
5. **Both are contacts.** Within 60 s, Ada's row for Cy reads `mutual: true` (a contact, not pending).
6. **Pair chat.** Ada opens chat with Cy (CSD-091); Cy accepts the pair-room invitation on Ada's row (`btn_contacts_chat_accept_{ada}`). One message each way arrives.
7. **Decline path:** reserved until CIRISPersist#1121. Cy taps `btn_contact_request_decline_{grant}`; Ada's node sees the decline and no one else does.

Test ids this card adds, as the Kotlin draws them today (§2.1 gives each its
derived tag): `contact_requests_list`, `contact_requests_empty`,
`contact_requests_loading`, `contact_requests_error`,
`contact_requests_unsupported`, `contact_requests_notice`,
`contact_requests_refusal`, `row_contact_request_{grant_attestation_id}`,
`btn_contact_request_accept_{id}`, `btn_contact_request_ignore_{id}`,
`contact_requests_ignored_toggle`, `contact_requests_ignored_list`,
`row_contact_request_ignored_{id}`, `btn_contact_request_unignore_{id}`, the
confirm `sheet_contact_request_accept` with `contact_request_accept_fact_{1..3}`,
`contact_request_accept_note`, `btn_contact_request_accept_confirm`,
`btn_contact_request_accept_cancel`; reserved: `btn_contact_request_decline_{id}`.

## 5. QA plan

`commonTest` `ContactRequestsViewModelTest`: the read (a bare 404 is an older
node, never "no requests"; a refusal with an id decides nothing about
support); accept POSTs the entry's own `accept` body and re-reads; a 202
`contacts.awaiting_key_body` on accept is CSD-005's pending row, not
"contacts"; ignore and un-ignore move the row on the re-read; a 404
`request_not_found` on any answer re-reads; `delegate_may_not_answer` renders
by id and keeps the row; polling runs only while the screen is shown and stops
when it leaves; a failed poll keeps the rows. `desktopTest`
`ContactRequestsWireTest` over a real socket: every path and body at the node
URL, the three refusals with their statuses. The two-node path is the
cross-platform stage's (§4).

**Not guaranteed here.** That a request reaches the named person's node, and
that an ignore stays private, are replication properties (persist); a single
node cannot observe either.

**The model (§2.1).** `python3 packaging/check_csd5.py
FSD/CSD/CSD-109-contact-requests.md` walks every state the three blocks allow
(21,713) against the registry's laws, and `formal/csd5/CSD109.tla` is generated
from them. Its cases and the tests that claim them are in the roster (`FSD/CSD/README.md`).

**Observed on a node, and read from source.** Nothing in this revision was
observed on a running node. Every `where:` clause, every `row:` and the 0.6
facts of §3 were read from the CIRISServer v0.7.5 source at the lines cited, and
what a node does with an ignore from v0.7.7 on from the v0.7.7 and 0.7.8 source.
The 0.5.237 facts are as this card recorded them from CIRISServer#819 and #820,
and were not re-read. The screen was read from `ContactRequestsSection.kt`,
`ContactRequestsViewModel.kt` and `api/ContactRequestsApi.kt`, not driven.
CSD-005 §3.1 records the list answering 503 with `contacts.awaits_persist`
(observed 2026-12-02, on an earlier 0.6 build): in the v0.7.5 source the list
is served, and only the ignore still answers that way, up to v0.7.6.

## 6. Delta — card vs API vs CC

**Open questions.** Each stays open until the one named answers it.

1. **Ignore on a 0.6 node. Closed** (CIRISServer#1060): from v0.7.7 on the node
   keeps an ignore on this device and offers it on every waiting entry (§3). A
   0.6 node up to v0.7.6 refuses every one with 503 `contacts.store_unavailable`
   and offers none, and this card draws Ignore only where the entry offers it
   (§2.1).
2. **Which cell rules a row addressed to one person. Closed** (registry draft
   8, CIRISConstitution#290). On 0.6 the accept signs the person's owner binding
   of this node and their device occurrence, both at `self`, both addressed to
   the new contact. A row addressed to one recipient states `scope: self` and
   `addressed: true`, and is placed at that recipient too, so it widens unless
   it is entered on a surface of that recipient alone. The accept says so, and
   `identity:occurrence` attest confirms at every scope. CSD-005 holds its Add,
   the same route, to the same cell.
3. **The row's receipt.** This card said a request's row opens the grant's
   receipt (CSD-006). It was never built (the row has no press), and a 0.6
   entry carries no envelope to draw one from: such a receipt would name the
   requester's key and say "This was not provided." four times. Keep it for
   0.5 entries, or drop it: CIRISClient decides.
4. **One outcome line on People, or two.** CIRISConstitution#282 (ruling 2)
   gives People one outcome line for the add, the remove and the decline
   (CSD-005). The requests section draws a line of its own for its three
   answers. Whether these answers belong on People's one line is
   CIRISConstitution's and CIRISClient's to settle; this card models the
   section's own line, with one Close.
5. **What the accept sheet says it means.** The third fact reads "They can
   message you and see that you're a contact. You can remove them later from
   their receipt." On 0.6, removing a contact deletes this device's record of
   them and takes back nothing that the accept addressed to them (§3). The
   sentence does not claim an undo, and a reader may take one from it. A truer
   sentence is a new string: CIRISClient decides the words.

**Five questions, answered on CIRISServer#820 (for 0.5.237):**

1. **The requester's name**: `grant` carries key ids only; the entry carries
   `requester_label`, the person's own unverified label, null for a key not of
   the `<label>-<fingerprint>` form (§2).
2. **A 202 on accept**: unlikely but possible; CSD-005's pending row stays.
3. **More than one request per person**: no; one entry per person, so the
   client does not collapse.
4. **Expiry**: no request TTL; a request lasts as long as its grant.
5. **The requester's side**: `mutual` on each contact row (§3) is the exact
   signal; ignore never changes it.

**Deferred, by design:**

* **Decline** waits on CIRISPersist#1121 (an addressed decline only the
  requester's node can see). Without it, Accept and Ignore are the only
  answers, and no control suggests a "no" the requester would see.
* **No push channel.** The 15 s poll is the client's choice; the server offers
  to scope a stream if it is wanted.
