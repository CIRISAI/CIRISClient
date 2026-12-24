# CSD-043 — Users (More › this device)

**CSD**: CSD-043 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, wave 1
**Flow**: unwritten — the tags below are the contract the flow will drive

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**An operator can see the sign-ins on this device: who has an account, what each
of them may do, and when they last signed in.**

That sentence is the mission of the screen that exists. It is **not** the mission
of the card the Locked Spec placed in Communities › People, which would be *the
people in the affiliations I belong to*. Those are two different objects and §6
says so plainly, because a roster is the single place CC constrains hardest:
**CC 2.1**, on the `listed` envelope field — *"Default absent (roster is producer-
+ self-queryable, **NEVER globally enumerable**)"*, and *"opting into roster
visibility is a one-way disclosure the member chooses; substrate does NOT
solicit."*

Serves **CC 4.4.3.4.3**, the membership ladder — observer → member →
server/attester → steward/moderator/founder-authority — against which the chips
on this screen do not line up (§6).

The screen only reads. Changing an account's role, its permissions or whether it
is active are routes of the AI assistant this screen does not call (§3), and
nothing on it signs a row.

## 2. Surface (what)

```yaml csd:surface
surface: users
screen: Users
```

CSD-149 §2.7 places it under More › this device, because it lists the sign-ins
on this device, not the people in a circle. (The deleted grid put it in
Communities › People beside Contacts, until CIRISClient#547.) The shell draws it
so today: `ShellEntry.MORE_DEVICE` holds `NavSurface.Users` first among its
cards (`ShellDestination.kt`), and `destinationOf(Screen.Users)` is More. That
row holds several cards, so it opens on a list, and a person reaches this card by
`destination_more` → `nav_more_device` → `nav_epistemic_users`
(`NavTags.navTag`; `nav_map` derives the same three presses).

**It is the AI assistant's screen.** Every route it calls is CIRISAgent's
(`/v1/users`, §3), which a node passes to its AI assistant and which a node with
none does not serve. CSD-149 §2.11 rule 3 says a card only the AI assistant
serves ("agent-only") is not listed on a device without one. `MORE_DEVICE` names
no agent-only card (`ShellDestination.kt`, no `agentOnly =` on the entry, as
`MORE_DECISIONS` has for Wise Authority), so the row is listed on
a device with no AI assistant too, and the screen opens there onto a bare 404
(gap `listed-without-an-assistant`). The model keeps that answer
(`not_on_this_node`), as CSD-016 does.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:user_id
    use: display-only
    type: string
    example: "wa-2026-08-14-A3F2B1"
    renders: "one row per account (row_users_user.<id>); the id is shown only in the detail sheet"
    tag: "item_user_{userId}"
  - ceg: x_private:username
    use: display-only
    type: string
    example: "ada"
    renders: "ada — the row's headline, over an avatar of its first two letters (`oauth_picture` is not loaded: UsersScreen.kt:514)"
    tag: "proposed:row_users_user"
  - ceg: x_private:oauth_email
    use: display-only
    type: string
    example: "ada@example.org"
    renders: "ada@example.org — in the detail sheet only (txt_users_detail_email). Drawn on the row today (gap email-on-the-row)"
    tag: "proposed:txt_users_detail_email"
  - ceg: "partner_role:{role}"
    bind: {role: community}
    use: display-only
    type: "enum[observer,admin,authority,system_admin,service_account]"
    example: "observer"
    renders: "an API-role chip, drawn only for a role above OBSERVER (gap observer-drawn-as-a-role). THE VOCABULARY IS NOT CC's: CC 4.4.3.4.3's ladder is observer → member → server/attester → steward, and CC 4.1.3 rejected `observer` as a grantable capability outright."
    tag: "chip_api_role_observer"
  - ceg: "duty:{kind}"
    bind: {kind: moderate}
    use: display-only
    type: "enum[root,authority,observer]"
    example: "authority"
    renders: "a WA-role chip (lowercase on the wire, uppercase in the chip), `WA:AUTHORITY` (mobile.users_wa_role). Drawn today as the bare words WA ROLE, with no role (gap wa-role-chip-drops-role)"
    tag: "proposed:chip_users_user_wa_role"
  - ceg: x_private:auth_type
    use: display-only
    type: "enum[password,oauth,api_key,certificate]"
    example: "oauth"
    renders: "an auth-type chip; also a filter (chip_auth_type_oauth). `certificate` is what the AI assistant sends for a WA-certificate account with no password (services/auth_service.py:253), and for the node-claimed owner with neither a password nor an OAuth link (routes/users.py:232-238); the filter does not offer it"
    tag: "chip_auth_type_oauth"
  - ceg: x_private:is_active
    use: display-only
    type: bool
    example: true
    renders: "Active / Inactive, and the status filter chips"
    tag: "chip_status_active"
  - ceg: x_private:last_login
    use: display-only
    type: timestamp
    example: "2026-09-24T19:03:00Z"
    renders: "Last login — 2026-09-24 19:03:00 (detail sheet only, where the AI assistant sent one)"
    tag: "proposed:txt_users_detail_last_login"
  - ceg: x_private:effective_permissions
    use: display-only
    type: "list[string]"
    example: ["send_messages", "resolve_deferrals"]
    renders: "the account's permission list as the AI assistant sent it, one token each (detail sheet only)"
    tag: "proposed:txt_users_detail_permission"
  - ceg: x_private:listed_optin
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "NOT ON THE WIRE AND NOT RENDERED. CC 2.1's `listed` flag is what makes a person enumerable; `UserSummary` has no such field, so this screen enumerates everyone with no opt-in to check."
    tag: "proposed:user_row_listed"
    blocked_by: [CIRISAgent#1202, CIRISPersist#912]
```

`partner_role:{role}` and `duty:{kind}` are bound here **as the nearest
registered families**, and the binds are deliberately not the values on screen:
the screen's `api_role` vocabulary (`OBSERVER / ADMIN / AUTHORITY /
SYSTEM_ADMIN / SERVICE_ACCOUNT`) is CIRISAgent's, and CC has no such enum. Naming
the family anyway is what forces the mismatch into view rather than letting an
`x_private:` row hide it — which is §2.1's whole argument for making the CEG
family the field identifier.

```yaml csd:states
populated: {tag: users_list, renders: "the count line (mobile.users_count, mobile.users_page_count), one row per account, and the page arrows when there is more than one page. users_list is also drawn while a read is out and under an error, over the last rows (gaps rows-kept-under-a-reread, rows-kept-after-a-failed-read)"}
empty:     {tag: users_empty, renders: "'No users match your filters' (mobile.users_no_filters) when a filter or a search was asked, 'No users found' (mobile.users_no_users) when none was. Drawn today from the top-level keys, 'No Filters' and 'No Users Found' (gap empty-sentence-wrong-key), and also under a failed read (gap rows-kept-after-a-failed-read)"}
loading:   {tag: users_loading, renders: "a progress bar under the search box, and nothing of an earlier answer"}
error:     {tag: users_error, renders: "'Couldn't read this' and its second line (mobile.state_read_failed, mobile.state_read_failed_body): no answer, a 5xx, the node's 502. Drawn today as the view model's English sentence with the exception in it (gap error-drawn-as-exception-text)"}
refused:   {tag: "proposed:state_users_list__refused", renders: "the AI assistant answered no: the owner's stop (notice.stop.text), an account without users.read (403, a sentence the bundle does not hold), or its rate limiter (429). Drawn today as the error card (gap refusals-drawn-as-failed)"}
not_on_this_node: {tag: "proposed:state_users_list__not_on_this_node", renders: "a bare 404: this device has no AI assistant to pass the route to (mobile.state_not_on_this_node). Drawn today as the error card"}
idle:      {tag: "proposed:state_users_list__idle", renders: "before the first ask of a visit, and after the search text was edited and not yet searched"}
```

### 2.1 The screen as a function of its inputs (CSD/5)

Two reads, the person's search text, three filters, the filter row and the
detail sheet. Both routes are the AI assistant's: the app sends them to the
node, and a node with an AI assistant folded in passes every route it does not
serve to it (CIRISServer v0.7.5 `src/compose.rs:1612-1627`; no `v1/users` route
literal is in the node's `src/*.rs` or its `routes.tsv`). Line numbers below are
CIRISAgent v3.0.13 and CIRISServer v0.7.5, **read from source**; no flow has
observed them.

**The screen does not read `mode`,** for CSD-016's reason: the code asks the
same read whatever the mode is, and a device with no AI assistant answers it
with a bare 404, which the model has as the `not_here` answer.

```yaml csd:inputs
local:
  # The first read of the visit has been asked (Screen.Users' LaunchedEffect(Unit) -> refresh()). Not drawn: it keeps
  # the entry from asking again after an edit of the search text leaves the list unasked.
  asked:        {type: bool}
  # The filter row is open (UsersScreen.kt `showFilters`, a remember: closed each time the screen opens).
  filters_open: {type: bool}
  # The search text (UsersScreen.kt `searchQuery`).
  query:        {type: text}
  # The three filters. `all` asks for every account; `one` stands for any one option picked (below the blocks).
  api_role:     {type: enum, values: [all, one]}
  auth_type:    {type: enum, values: [all, one]}
  status:       {type: enum, values: [all, one]}
  # An account's row was pressed and its sheet is open (UsersScreenState.selectedUser). One row stands for each.
  opened:       {type: bool}
reads:
  # GET /v1/users?page&page_size=20 with search, auth_type, api_role and is_active when set (routes/users.py:350-413,
  # `list_users`; CIRISApiClient.listUsers). It needs users.read (CheckUsersReadDep, :41), which ADMIN, AUTHORITY and
  # SYSTEM_ADMIN hold and OBSERVER and SERVICE_ACCOUNT do not (services/auth_service.py:850-905), unless the account
  # was given it as a custom permission (dependencies/auth.py:876-879); a node-issued session for an
  # identity the AI assistant's table does not hold is judged by the role the node gave it (dependencies/auth.py:
  # 845-866). The node-claimed owner is listed from the node's record when the table has no row for them (:373-381).
  #   listed: 200, a bare PaginatedResponse[UserSummary] {items, total, page, page_size, pages} (:75-82, :411-413).
  #   refused: 423 {detail: {kind: stopped_by_owner, message, since}}, the owner's stop, to a caller with a valid
  #     session (middleware/held_allowlist.py:52-81; /v1/users is not on the allowlist, served_while_stopped, :28-49). `kind` is the id.
  #   declined: 403 {detail: "Missing required permissions: users.read"} (dependencies/auth.py:882-886), or 403
  #     {detail: "User not found"} for a credential the AI assistant does not know (:867-868). A sentence and no id,
  #     so it is not named `refused` and nothing is keyed on it.
  #   limited: 429 {detail, error: rate_limit_exceeded, retry_after, message}, the rate limiter
  #     (middleware/rate_limiter.py:300-316). Its id is `error`.
  #   not_here: a bare 404. A node with no AI assistant mounts no fallback, so the path is no route there
  #     (src/compose.rs:1619-1626), and a brain that does not serve it is answered 404 "no such route on this node or
  #     its brain" (src/proxy.rs:126-129). Neither carries an id.
  # Any other status is `failed`: the 503 "The node owner's record could not be read" (routes/users.py:205-215), a
  # 500, the node's 502 when its AI assistant does not answer (src/proxy.rs:281-284), a timeout, a body that does not
  # decode. A 401 is the session layer's (auth/SessionGate.kt: it asks once more after a recovery, then signs in).
  roster:
    via: {verb: GET, path: /v1/users}
    of: [query, api_role, auth_type, status]
    carries:
      answer: {type: enum, values: [listed, refused, declined, limited, not_here], keyed_on: kind, served_by: agent}
      # The page lists at least one account.
      rows: {type: bool, facet: data}
      # Where this page is among `pages`: the only page, or the first, a middle or the last of several.
      pages: {type: enum, values: [one, first, middle, last]}
      # A listed account has an API role above OBSERVER (UserSummary.api_role).
      granted: {type: bool, facet: data}
      # A listed account holds a WA role (UserSummary.wa_role; wa_id is sent only with it, :398).
      wa: {type: bool, facet: data}
    where:
      # Rows come with a 200 only (:411-413).
      - "roster.answer = listed or not roster.rows"
      # pages is ceil(total / page_size) (:413): no rows, no second page.
      - "roster.rows or roster.pages = one"
      - "roster.rows or not roster.granted"
      - "roster.rows or not roster.wa"
  # GET /v1/users/{user_id} (routes/users.py:708-729, `get_user`; CIRISApiClient.getUser), asked when a row is
  # pressed. Same permission as the list.
  #   found: 200, a bare UserDetail (_build_user_detail, :173-202; the node-claimed owner's from the node's record,
  #     _owner_detail, :257).
  #   refused, declined, limited: as for the list.
  #   gone: 404 {detail: "User not found"} (:727): the account is no longer there.
  # The 503 for an unreadable owner record (:724 -> :205-215) and any other failure are `failed`.
  detail:
    via: {verb: GET, path: "/v1/users/{user_id}"}
    of: []
    carries:
      answer: {type: enum, values: [found, refused, declined, limited, gone], keyed_on: kind, served_by: agent}
      # The account has an OAuth email; a WA role (and then a WA id); a last sign-in; permissions; custom permissions;
      # linked OAuth accounts.
      email: {type: bool, facet: data}
      wa: {type: bool, facet: data}
      last_login: {type: bool, facet: data}
      permissions: {type: bool, facet: data}
      custom: {type: bool, facet: data}
      linked: {type: bool, facet: data}
    where:
      - "detail.answer = found or not detail.email"
      - "detail.answer = found or not detail.wa"
      - "detail.answer = found or not detail.last_login"
      - "detail.answer = found or not detail.permissions"
      - "detail.answer = found or not detail.custom"
      - "detail.answer = found or not detail.linked"
defs:
  listed:   "roster = ok and roster.answer = listed"
  has_rows: "roster = ok and roster.answer = listed and roster.rows"
  paged:    "roster = ok and roster.answer = listed and roster.rows and roster.pages != one"
  found:    "detail = ok and detail.answer = found"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/UsersScreen.kt
instances:
  # The search box (SearchBar). Editing it lets go of the list, which answered another text (L11).
  - {id: search, primitive: Field, var: query, present: "not opened", on_change: [{drop: [roster]}]}
  # The filters (FilterChipsRow): All or one API role, All or one way of signing in, All, Active or Inactive.
  # Picking one asks the list again over it.
  - {id: api_role_filter, primitive: Choice, var: api_role, present: "filters_open and not opened", on_change: [{ask: roster}], was: [chip_api_role_all, "chip_api_role_$role"]}
  - {id: auth_type_filter, primitive: Choice, var: auth_type, present: "filters_open and not opened", on_change: [{ask: roster}], was: [chip_auth_type_all, "chip_auth_type_$authType"]}
  - {id: status_filter, primitive: Choice, var: status, present: "filters_open and not opened", on_change: [{ask: roster}], was: [chip_status_all, chip_status_active, chip_status_inactive]}
  # The list.
  - id: list
    primitive: StateBlock
    of: roster
    states:
      idle:             "roster = idle"
      loading:          "roster = pending"
      error:            "roster = failed"
      refused:          "roster = ok and roster.answer in [refused, declined, limited]"
      not_on_this_node: "roster = ok and roster.answer = not_here"
      empty:            "listed and not roster.rows"
      populated:        has_rows
    was:
      loading: users_loading
      error: users_error
      empty: users_empty
      populated: users_list
  # The count line over the rows: how many accounts the answer counted, and which page this is.
  - {id: total, primitive: Metric, of: roster, present: has_rows, shown: has_rows}
  - {id: page_position, primitive: FieldRow, of: roster, present: has_rows}
  # One card per account (UserListItem): its name, how it signs in, its API role above OBSERVER, its WA role, and
  # whether it is active.
  - {id: user, primitive: ItemRow, of: roster, per: user, present: has_rows, was: "item_user_${user.userId}"}
  - {id: user_auth_type, primitive: Chip, of: roster, per: user, present: has_rows}
  - {id: user_api_role, primitive: Chip, of: roster, per: user, present: "has_rows and roster.granted"}
  - {id: user_wa_role, primitive: Chip, of: roster, per: user, present: "has_rows and roster.wa"}
  - {id: user_active, primitive: Chip, of: roster, per: user, present: has_rows}
  # The detail sheet over the page (ModalBottomSheet -> UserDetailsPanel), open from the press of a row.
  - {id: details, primitive: CardShell, present: opened}
  - id: detail
    primitive: StateBlock
    of: detail
    present: opened
    states:
      loading:   "detail = pending"
      error:     "detail = failed"
      refused:   "detail = ok and detail.answer in [refused, declined, limited]"
      gone:      "detail = ok and detail.answer = gone"
      populated: found
  - {id: detail_email, primitive: FieldRow, of: detail, present: "opened and found and detail.email"}
  - {id: detail_id, primitive: FieldRow, of: detail, present: "opened and found"}
  - {id: detail_auth_type, primitive: FieldRow, of: detail, present: "opened and found"}
  - {id: detail_api_role, primitive: FieldRow, of: detail, present: "opened and found"}
  - {id: detail_wa_role, primitive: FieldRow, of: detail, present: "opened and found and detail.wa"}
  - {id: detail_wa_id, primitive: FieldRow, of: detail, present: "opened and found and detail.wa"}
  - {id: detail_status, primitive: FieldRow, of: detail, present: "opened and found"}
  - {id: detail_created, primitive: FieldRow, of: detail, present: "opened and found"}
  - {id: detail_last_login, primitive: FieldRow, of: detail, present: "opened and found and detail.last_login"}
  - {id: detail_permission, primitive: FieldRow, of: detail, per: permission, present: "opened and found and detail.permissions"}
  - {id: detail_custom_permission, primitive: FieldRow, of: detail, per: permission, present: "opened and found and detail.custom"}
  - {id: detail_linked, primitive: FieldRow, of: detail, per: account, present: "opened and found and detail.linked"}
```

```yaml csd:acts
acts:
  # Not a press: the screen asks when it opens (CIRISApp.kt, Screen.Users -> LaunchedEffect(Unit) -> refresh()).
  - {id: entry, present: "not asked", effect: [{set: {asked: true}}, {ask: roster}]}
  # The top bar's two: the filter row opens and closes; Refresh asks again from the first page, and is off while the
  # list's read is out and says why.
  - {id: filters, present: "not opened", effect: [{toggle: filters_open}]}
  - {id: refresh, present: "not opened", enabled: "roster != pending", reason: mobile.common_loading, effect: [{ask: roster}]}
  # The keyboard's search action asks over the text in the box; the box's clear empties it and asks again.
  - {id: search_submit, present: "not opened", effect: [{ask: roster}]}
  - {id: search_clear, present: "query != blank and not opened", effect: [{set: {query: blank}}, {ask: roster}]}
  # The page arrows, under the rows when there is more than one page. Each is off at its end and says which page
  # this is of how many.
  - {id: previous_page, present: "paged and not opened", enabled: "roster.pages in [middle, last]", reason: mobile.users_page_count, effect: [{ask: roster}]}
  - {id: next_page, present: "paged and not opened", enabled: "roster.pages in [first, middle]", reason: mobile.users_page_count, effect: [{ask: roster}]}
  # A row's press opens its sheet and asks for that account.
  - {id: open, per: user, present: "has_rows and not opened", effect: [{set: {opened: true}}, {ask: detail}], was: "item_user_${user.userId}"}
  # The sheet's close, and a swipe or a tap outside it (onDismissRequest), which do the same.
  - {id: details_close, present: opened, effect: [{set: {opened: false}}, {drop: [detail]}], was: btn_user_details_close}
```

**Reading the blocks.** Nothing on this screen writes: it reads two routes and
draws what came back. It asks for the list when it opens, from the first page
with no filter and no search. Refresh asks again, and is off while the list's
read is out, saying why ("Loading...", `mobile.common_loading`). A filter takes
effect at once: the list is asked again over it, and an answer to the old
question is not drawn (L11). The search box is asked when the person searches
from the keyboard; editing the text lets go of the list, which answered another
text, and the block waits (`idle`) until the search is asked. Clearing the box
asks again with no search.

*The filters.* `one` stands for any one option, so the model checks one picked
value against All and not each of them. The API-role filter offers the five
values of the AI assistant's `APIRole`, OBSERVER among them (gap
`observer-drawn-as-a-role`). The sign-in filter offers password, oauth and
api_key; the AI assistant also sends `certificate`, for a WA-certificate account
with no password (services/auth_service.py:253) and for the node-claimed owner
with neither a password nor an OAuth link (routes/users.py:232-238), which
cannot be picked. The status filter
offers Active and Inactive. The route also takes `wa_role=`; the view model
carries it and nothing on the screen sets it.

*A row.* Each listed account is one card, keyed by its `user_id`: its name over
its initials, how it signs in, its API role where that is above OBSERVER, its WA
role where it holds one (`WA:AUTHORITY`, `mobile.users_wa_role`), and a dot that
says whether it is active. Its email is not on the row (CC 2.1, §6); the sheet
draws it.

*The pages.* The count line says how many accounts the answer counted and which
page of how many this is (`mobile.users_count`, `mobile.users_page_count`).
Where there is more than one page, two arrows under the rows ask for the page
before or after; each is off at its end, and the reason drawn is the page line
itself. The model has where this page is among the pages and not its number.

*The sheet.* A press of a row opens the sheet and asks for that account. While
the read is out the sheet is loading. Answered, it draws the email where there
is one, the id, how it signs in, the API role, the WA role and WA id where it
holds one, whether it is active, when it was made, its last sign-in where there
was one, its permissions, its custom permissions and its linked OAuth accounts.
A refusal says why in the sheet, and an account no longer there (404) is
`gone`. Nothing under the sheet can be pressed while it is open. Close, a swipe
down or a tap outside closes it.

*What the card leaves out.* Who may list whom is the AI assistant's rule (the
reads above); the model has one caller. A 401 is the session layer's. The
avatar is the first two letters of the name: `oauth_picture` is not fetched
(UsersScreen.kt:514), so no third-party image is drawn, and the model has no
Media.

*The back arrow is a draft.* The fence below is not checked by the gate, which
reads only the `id:` it names. `UsersScreen` passes `btn_users_back` as
`ScreenTopBar`'s `navigationIcon` on a window that is not compact
(UsersScreen.kt:78-95), and `ScreenTopBar` drops `navigationIcon` inside the
shell (`ui/shell/ScreenTopBar.kt:84-106`): "two arrows meaning different things
in the same corner". The shell wraps every signed-in screen, Users included
(CIRISApp.kt, `showSidebar`), and its own arrow leaves. So the Kotlin's button
is never drawn. *Why it is a draft:* as a gated act it would be an instance
present in no state a person can reach. *Whose the mismatch is:* the client's,
since the arrow is code that cannot run. *What moves it:* nothing moves it into
the gated blocks; deleting the button from `UsersScreen.kt` closes gap
`back-never-drawn`, and the fence is deleted with it.

```yaml csd5-draft
acts:
  - {id: back, effect: [{leave: true}]}
```

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than what §2 and
§2.1 say, with a pattern that holds while it is so. `check_csd_code_gaps.py`
fails when an entry's pattern stops holding, so closing a gap means deleting its
entry in the same commit.

```yaml csd:code_gaps
- id: list-state-not-said
  card: 'the list is in exactly one state and says which (state_users_list, whose value is the state): idle, loading, error, refused, not_on_this_node, empty or populated'
  code: 'no tag carries the list''s state: users_loading, users_error, users_empty and users_list are separate tags, and two or three of them are drawn together (the progress bar over the last rows, the error card over the empty sentence; while any read is out with no rows held, users_list is drawn empty beside users_loading, because the empty branch is taken only when nothing is loading)'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/UsersScreen.kt
  open_until: '"state_users_list"'
- id: rows-kept-under-a-reread
  card: 'while the list''s read is out the list is loading and no row, count or page arrow of an earlier answer is drawn (CSD/5 L3); each visit starts with nothing read'
  code: 'the progress bar is drawn over the rows the view model already holds while a read is out (a refresh, a filter, a search, a page), with the count line and the arrows of the last answer; the view model is the app''s (CIRISApp.kt, viewModel { UsersViewModel(apiClient) }), so a second visit draws the last visit''s rows until its first read lands'
  issue: 'CIRISClient#710'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/UsersScreen.kt
  open_while: 'if \(state\.users\.isEmpty\(\) && !state\.isLoading\)'
- id: rows-kept-after-a-failed-read
  card: 'a list read that failed is the error state and draws no row and no empty sentence (CSD/5 L3)'
  code: 'fetchUsers keeps the last rows and the last page counts when the call throws, so the error card is drawn over rows from an earlier answer, and over the empty sentence when there were none'
  issue: 'CIRISClient#710'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/UsersViewModel.kt
  open_while: 'isLoading = false,\s*error = "Failed to load users: \$\{e\.message\}"'
- id: stats-drawn-without-answer
  card: 'the count line is drawn only from an answer that listed accounts (stat_users_total, txt_users_page_position; CSD/5 L4)'
  code: 'the count line is drawn while pagination.totalItems > 0, and the view model keeps the last answer''s pagination through a read in flight and a failed one'
  issue: 'CIRISClient#710'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/UsersScreen.kt
  open_while: 'if \(state\.pagination\.totalItems > 0\)'
- id: error-drawn-as-exception-text
  card: 'the error state draws mobile.state_read_failed and mobile.state_read_failed_body, in the person''s language'
  code: 'the error card draws the view model''s English sentence with the exception in it (Failed to load users: API error: HTTP 503), and the same card carries a failed read of one account (Failed to load user: ...)'
  issue: 'CIRISClient#710'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/UsersScreen.kt
  open_while: '\.testable\("users_error", error\)'
- id: refusals-drawn-as-failed
  card: 'the AI assistant''s no is the refused state of the list and of the sheet: the owner''s stop (423, detail.kind stopped_by_owner) with notice.stop.text, an account without users.read (403) and the rate limiter (429, error rate_limit_exceeded) each with its own sentence; a bare 404 on the list is not_on_this_node (mobile.state_not_on_this_node), and a 404 for one account is gone'
  code: 'listUsers and getUser throw on every status but 2xx with the status alone in the message and never read the body, so each is drawn as the error card ("Failed to load users: API error: HTTP 403")'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'listUsersV1UsersGet\([^@]*?authorization = authHeader\(\)\s*\)\s*logDebug\(method, "Response: status=\$\{response\.status\}"\)\s*if \(!response\.success\) \{\s*logError\(method, "API returned non-success status: \$\{response\.status\}"\)\s*throw RuntimeException\("API error: HTTP \$\{response\.status\}"\)'
- id: detail-drawn-only-when-found
  card: 'a press of a row opens the sheet at once, loading while the account is read; a refusal, a 404 or a failure is drawn in the sheet'
  code: 'the sheet is drawn only once getUser answered 200 (state.selectedUser); while the read is out nothing changes, so the sheet''s own spinner is never drawn, and a refusal, a 404 or a failure sets the page''s error card ("Failed to load user: ...") over the list and opens no sheet. The two reads share one error: a row''s press clears the list''s error card when its read starts (selectUser sets error = null), so a failed list read drawn over kept rows stops saying so'
  issue: 'CIRISClient#710'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/UsersViewModel.kt
  open_while: 'error = "Failed to load user: \$\{e\.message\}"'
- id: empty-sentence-wrong-key
  card: 'an empty answer says No users match your filters (mobile.users_no_filters) when a filter or a search was asked, and No users found (mobile.users_no_users) when none was'
  code: 'the screen draws the top-level keys users_no_filters and users_no_users, whose English is "No Filters" and "No Users Found": a filtered list that matched nothing reads as if no filter were set'
  issue: 'CIRISClient#710'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/UsersScreen.kt
  open_while: 'localizedString\("users_no_filters"\)'
- id: wa-role-chip-drops-role
  card: 'the WA-role chip names the role (mobile.users_wa_role, "WA:{role}")'
  code: 'the chip draws the top-level key users_wa_role with a role parameter it has no place for ("WA Role"), so every WA chip reads WA ROLE and the role is never drawn on the row'
  issue: 'CIRISClient#710'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/UsersScreen.kt
  open_while: 'localizedString\("users_wa_role", mapOf\("role"'
- id: labels-made-by-replace
  card: 'each line of the sheet has its own label from the bundle (the WA role, the WA id)'
  code: 'the WA role''s and the WA id''s labels are made by replacing words in the API role''s English label (.replace("API", "WA"), .replace("API Role", "WA ID")); in every language whose label does not hold "API Role" (es, fr, ja, ...) the WA id is labelled as the API role'
  issue: 'CIRISClient#710'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/UsersScreen.kt
  open_while: '\.replace\("API Role", "WA ID"\)'
- id: words-built-in-code
  card: 'every word the screen draws is in the person''s language, from the bundle'
  code: 'the sign-in filter''s labels are made in code from the wire values (Password, Oauth, Api key), the API-role filter''s labels and every chip are the wire values upper-cased, the page arrows'' line is "1 / 3" built in code, and the bundle''s top-level users_* keys are used where mobile.users_* exist'
  issue: 'CIRISClient#710'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/UsersScreen.kt
  open_while: 'replaceFirstChar \{ it\.uppercase\(\) \}'
- id: observer-drawn-as-a-role
  card: 'the absence of a role is drawn as an absence: an account whose API role is OBSERVER has no role chip, and OBSERVER is not offered as a filter (CC 4.1.3: observation is the zero state, not a grant; section 6)'
  code: 'every row draws its API role as a chip, OBSERVER included, and the filter offers every APIRole value'
  issue: 'CIRISClient#710'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/UsersScreen.kt
  open_while: 'text = user\.apiRole\.value,'
- id: email-on-the-row
  card: 'the email is drawn in the detail sheet only (CC 2.1: a roster is producer- and self-queryable, and a searchable list of every account''s email is the disclosure `listed` gates; section 6)'
  code: 'UserListItem draws oauth_email under the name on every row'
  issue: 'CIRISClient#710'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/UsersScreen.kt
  open_while: 'oauthEmail\?\.let \{ email ->\s*Text\(\s*text = email,\s*style = MaterialTheme\.typography\.bodySmall'
- id: edit-keeps-results
  card: 'editing the search text lets go of the list, which answered another text (L11); a filter asks over the text in the box'
  code: 'typing changes only the box (searchQuery); the last answer stays drawn under the edited text, and a filter picked before the search is asked asks over the last searched text (state.filter.search), not the box'
  issue: 'CIRISClient#710'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/UsersScreen.kt
  open_while: 'onQueryChange = \{ searchQuery = it \}'
- id: filters-outlive-visit
  card: 'each visit starts with no filter and no search, and asks over that'
  code: 'the filter and the search are the view model''s, which is the app''s, and refresh() keeps them: a second visit asks over the last visit''s filters and search. The search box starts from the last searched text (UsersScreen''s searchQuery is remembered from state.filter.search), but the filter row is closed, so the list is filtered by something not drawn (L12 in spirit), and only the filter button''s tint says so'
  issue: 'CIRISClient#701'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 'val usersViewModel: UsersViewModel = viewModel \{'
- id: paging-off-no-reason
  card: 'Refresh off while the list is read says why (mobile.common_loading); a page arrow off at its end draws the page line (mobile.users_page_count)'
  code: 'Refresh and the page arrows are disabled with no words: an IconButton''s enabled = false and nothing else'
  issue: 'CIRISClient#710'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/UsersScreen.kt
  open_while: 'enabled = pagination\.page > 1,'
- id: older-answer-drawn
  card: 'a filter, a search, a page or Refresh asks the list again, and an answer to the question before it is not drawn (L11)'
  code: 'fetchUsers launches a new read for every ask and neither cancels nor checks the one before it, so two reads can be out at once (a filter picked while the list is read, or two filters in a row) and whichever lands last is drawn, with its own page counts, under the filter chips of the newer question'
  issue: 'CIRISClient#710'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/UsersViewModel.kt
  open_while: 'private fun fetchUsers\(resetPage: Boolean\) \{\s*val method = "fetchUsers"\s*viewModelScope\.launch \{'
- id: disabled-still-pressable
  card: 'Refresh off while the list is read cannot be pressed, and asks nothing (enabled: roster != pending); an arrow off at its end cannot be pressed'
  code: 'Refresh and both arrows pass their enabled to the IconButton but not to testableClickable, whose own clickable (and /click handler) is always enabled (platform/TestAutomation.kt, "[enabled] must be the same value the control''s own enabled has"). A press on Refresh while a read is out starts a second fetchUsers beside it, and the last to land is drawn whichever question it answered. The arrows'' presses reach nextPage/previousPage, which ignore them at the ends'
  issue: 'CIRISClient#629'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/UsersScreen.kt
  open_while: 'testableClickable\("btn_users_refresh"\) \{ onRefresh\(\) \}'
- id: back-never-drawn
  card: 'the screen draws no back of its own: inside the shell the shell''s arrow leaves'
  code: 'UsersScreen passes btn_users_back as ScreenTopBar''s navigationIcon, which ScreenTopBar drops inside the shell, and every signed-in screen is inside it'
  issue: 'CIRISClient#734'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/UsersScreen.kt
  open_while: 'testableClickable\("btn_users_back"\)'
- id: listed-without-an-assistant
  card: 'the row is listed only where an AI assistant is attached (CSD-149 section 2.11, rule 3): every route this card calls is the AI assistant''s'
  code: 'ShellEntry.MORE_DEVICE names no agent-only card, so nav_epistemic_users is listed on a device with no AI assistant, and the screen opens there onto a bare 404 drawn as the error card'
  issue: 'CIRISClient#710'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ShellDestination.kt
  open_while: 'NavSurface\.Logs, NavSurface\.System, NavSurface\.Memory, NavSurface\.GraphMemory, NavSurface\.NodeSelf,\s*\),\s*\),'
  blocked_on: 'CSD-149 (the shell card''s owner): whether this device''s row lists an agent-only card, and how'
- id: parts-untagged
  card: 'the count is stat_users_total and txt_users_page_position; a row is row_users_user.<id> with chip_users_user_auth_type, chip_users_user_api_role, chip_users_user_wa_role and chip_users_user_active, and its press btn_users_open.<id>; the filters are opt_users_api_role_filter, opt_users_auth_type_filter and opt_users_status_filter; the sheet is card_users_details with state_users_detail and its txt_users_detail_* lines, and its close btn_users_details_close'
  code: 'the count line, the chips, the status dot, the sheet and its lines register no tag; a row and the filters carry the older item_user_*, chip_api_role_*, chip_auth_type_* and chip_status_* tags, which do not name the surface'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/UsersScreen.kt
  open_until: '(?s)\A(?=.*stat_users_total)(?=.*row_users_user)(?=.*chip_users_user_auth_type)(?=.*card_users_details)(?=.*state_users_detail)(?=.*opt_users_api_role_filter)'
```

**Strings these need that the English bundle does not hold.** A sentence for an
account without users.read (signed in, and this account may not list the
sign-ins on this device). The 429's sentence (the AI assistant is answering too
many requests just now). A sentence for `gone` in the sheet (this account is no
longer on this device). Labels for the WA role and the WA id lines. A plural-
aware count (`mobile.users_count` is "{count} users" for one too). Labels for
the sign-in filter's values and for the API roles. Strings that exist and fit:
`notice.stop.text` for the owner's stop, `mobile.state_not_on_this_node` for
`not_on_this_node`, `mobile.state_read_failed` and `mobile.state_read_failed_body`
for `error`, `mobile.common_loading` for Refresh's reason, `mobile.users_page_count`
for the arrows' reason, `mobile.users_no_filters` and `mobile.users_no_users` for
`empty`, `mobile.users_wa_role` for the WA chip.

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| the roster | `GET /v1/users` (paged, filterable) | **CIRISAgent** — `routes/users.py:350` (v3.0.13) | live on the AI assistant; **absent from the node** — no `v1/users` route literal in CIRISServer v0.7.5 `src/*.rs` or `routes.tsv`; reached through the node's brain fallback (`src/compose.rs:1612-1627`) |
| one account's detail | `GET /v1/users/{user_id}` | CIRISAgent — `routes/users.py:708` | live on the AI assistant. The node-claimed owner, whom the AI assistant's table does not hold, is answered from the node's record (`:720-727`; CIRISServer `src/auth/session.rs:1230-1245`, `owner_record`) |
| change a role / deactivate | `PUT /v1/users/{id}`, `DELETE /v1/users/{id}`, `PUT /v1/users/{id}/permissions` | CIRISAgent — `:732`, `:850`, `:906` | live and **not driven from this card** (read-only today) |
| the nearest thing this device serves itself | `GET /v1/auth/me`, `GET|POST /v1/auth/api-keys` | CIRISServer — `src/auth/session.rs`, `src/auth/api_keys.rs` | live — self-service only, no roster |
| revoke one API key | `DELETE /v1/auth/api-keys/{wa_id}` | CIRISServer `src/auth/api_keys.rs` (handler `revoke_api_key`) | live, **not called** — only a generated stub (`deleteApiKeyV1AuthApiKeysKeyIdDelete`, `generated-api/.../AuthenticationApi.kt`). The card lists no keys, so it has nothing to revoke from; if it ever lists them, this is the row's action |
| revoke a service token | `POST /v1/auth/service-token/revoke` — `{token (≥ 8 chars, hashed before storage), reason, revoked_by}` | CIRISServer `src/auth/api_keys.rs` | live, **not called and no stub** — an operator act with no surface anywhere in the client |
| **an affiliation's roster** | — | — | **missing everywhere** — this is the card the placement asks for and no repo serves it |
| `listed` opt-in per member | — | CIRISAgent | **missing** — blocks `building` for `user_row_listed` |

CIRISAgent's routes also return **bare** Pydantic models on `/v1/users*` while
`/v1/wa/*`, `/v1/system/*` and `/v1/my-data/*` return `SuccessResponse[T]`. The
generated client unwraps per-operation, so this is not a live defect here; it is
a trap for the next hand-written call.

**If a write is ever added here, it is a row.** A change of an account's role,
permissions or active state changes a person's access, and the card will then
name the family, verb and scope the route really writes and the pinned
`transitions.json` cell. None is called today, so §2.1 has no `writes:`. What
the nearest one does, read from source: `PUT /v1/users/{id}` (SYSTEM_ADMIN only,
users.write) sets `api_role` and `is_active` in the AI assistant's account table
and, for an account with a WA role, re-maps that role on its WA certificate
(`services/auth_service.py:711-759`, through `update_wa`,
`logic/services/infrastructure/authentication/service.py:740`). No family in the
pinned namespace registry names an `APIRole`; the WA role's nearest is
`duty:{kind}`, as `csd:shows` binds it. Which row such a write is, and so its
confirm, is open: CIRISConstitution's to say before the act is built.

## 4. Flow (how)

Sign in on a device with an AI assistant, as an account with users.read (ADMIN or
above); open More › this device › Users (`destination_more`, `nav_more_device`,
`nav_epistemic_users`).

```yaml
expect:
  state: populated
  count: {of: "item_user_*", min: 1}
  visible: [input_users_search, users_list]
```

Filter to OAuth accounts: click `btn_users_filters`, then `chip_auth_type_oauth`.

```yaml
expect:
  each: {of: "item_user_*", visible: [chip_auth_type_oauth]}
```

Search for a string nobody matches:

```yaml
expect:
  state: empty
  visible: [users_empty]
```

On a device with no AI assistant, where `/v1/users` has no host:

```yaml
expect:
  state: not_on_this_node
  visible: ["proposed:state_users_list__not_on_this_node"]
  absent: [users_empty]
```

## 5. QA plan

**Platforms.** All five with an AI assistant. A device with none reaches only the
fourth block, and that block draws the error card today (gap
`refusals-drawn-as-failed`).

**Observed and read.** Every `where:` and every answer in §2.1 is **read from
source** (CIRISAgent v3.0.13, CIRISServer v0.7.5); none has been observed on a
node for this card.

**Not tested here.** Role mutation (`PUT /v1/users/{id}`, `mint-wa`) — not driven
from this card, and minting a WA in CI would seat an authority; pagination beyond
page 2; the OAuth avatars, which are not fetched.

## 6. Delta — card vs API vs CC

* **The placement is wrong, and CC 2.1 is the reason.** Communities › People
  should hold *the people in an affiliation I belong to*. This card holds *every
  account on this device*, paged, searchable, with email addresses and last-login
  times — which is CC 2.1's "globally enumerable" roster, the thing the `listed`
  default exists to prevent, with no `listed` field on the wire to check.
  **Recommended placement: My things › This node** (done: CSD-149 §2.7 places
  it under More › this device), beside Account and Adapters — it is an operator surface about one device's sign-in database, and CC
  4.4.3.2.8's distinction (a community gathers by interest, an affiliation by
  necessity) fits neither. Moving it also makes the People tab mean one thing in
  every circle, which is what the Locked Spec's seven-identical-tabs rule buys.
* **And then the real card is missing.** Once Users moves, Communities › People
  has only Contacts, and the affiliation roster has no server anywhere. **Ask
  (CIRISServer):** a per-community roster route honouring CC 2.1 — members who
  have set `listed: public`, never an enumeration — so the tab can hold the card
  its placement promises.
* **A CC-rejected concept rendered as a chip.** CC 4.1.3 rejected `infra:observe`
  and "any `observer:*` capability" with the finding that observation as a
  *granted* capability inverts consent: *"**No scope, deliberately.** Observation
  is the zero state."* This screen draws `OBSERVER` as a role chip beside ADMIN
  and AUTHORITY, and offers `chip_api_role_observer` as a filter — reifying the
  zero state as a grant. **Ask (CIRISClient):** render the absence of a role as
  an absence, not as a chip (gap `observer-drawn-as-a-role`); **ask
  (CIRISAgent):** reconcile `APIRole` with CC 4.4.3.4.3's ladder, or document in
  one place that `APIRole` is a transport-auth concept and not a constitutional
  standing, so the UI stops presenting it as one. Open, CIRISAgent's to decide.
* **Emails on the row.** `oauth_email` is rendered on the list row
  (`UsersScreen.kt:450-458`), not only in the detail sheet. Under CC 2.1 a roster is
  self- and producer-queryable by default; a searchable list of every account's
  email is the disclosure `listed` is meant to gate. **Ask (CIRISClient):** move
  the email into the detail sheet at minimum (gap `email-on-the-row`); the
  `listed` work above is the full answer.

## Review — identity group

* Shapes match: `GET /v1/users` (`routes/users.py:350-413`, a bare
  `PaginatedResponse[UserSummary]`) and `GET /v1/users/{id}` (`:708`) decode field
  for field through the generated SDK, on `baseUrl` (the node, which passes them
  to its AI assistant).
* Not in §3 and not called: create (`POST ""`, `:416`), update (`PUT /{id}`),
  password, oauth-link add/remove, `mint-wa`, deactivate (`DELETE /{id}`),
  permissions (`PUT /{id}/permissions`), `request-permissions`,
  `permission-requests`, `api-keys`, `wa/key-check`. The card is read-only by
  construction; whether it should stay so is a product call, recorded here.
* CC 2.1 `listed`: the list row shows email (`UsersScreen.kt:450`), and a
  failed load can show the error banner and the empty sentence together
  (`:160`, `:205`) — error looking like empty. Both are §2.2 gaps now
  (`email-on-the-row`, `rows-kept-after-a-failed-read`).
