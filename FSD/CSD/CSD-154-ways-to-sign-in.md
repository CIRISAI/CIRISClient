# CSD-154 — Ways to sign in (on this device)

**CSD**: CSD-154 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: Eric, 2026-12-13 (an account may have several sign-ins); CIRISServer#1064, CIRISClient#739
**Pairs with**: CSD-081 (Login, and the browser sign-in), CSD-147 (`run_link`: the sign-in chosen at setup), CSD-152 (Blocked people, on the same page)
**Flow**: none yet. What it draws and sends is held by `WaysToSignInViewModelTest`, `WaysToSignInDrawnTest` and `WaysToSignInWireTest`.
**Card**: built — `ui/components/WaysToSignInCard.kt`, `viewmodels/WaysToSignInViewModel.kt`, `auth/WaysToSignIn.kt`

```yaml csd:stage
stage: building
day_one: true
owner: CIRISClient
```

`building`, not `testable`: no flow drives it yet.

## 1. Mission (why)

**The owner of a device sees every way that signs them in on it, can add one before they need it and remove one they no
longer want, and is told when there is one they don't know.**

Until server 0.7.10 a device kept one sign-in for its owner, chosen at setup. Whoever lost that account lost the way in.

* **It is about this device**, and says so. Another device of the same person has its own ways.
* **The only way that is left can't be removed**, and the page says why before the press.
* **What ends is said before the press**: removing a way, and a new password, end the person's other sign-ins to this
  device. Here they stay signed in.
* **One that wasn't there before is told**, when the app opens and wherever the person is.

Serves **Autonomy** (the way in is the person's own to choose) and **Integrity** (nobody else's stands there unseen).

## 2. Surface (what)

```yaml csd:surface
surface: null                     # a card on Me, Privacy, and two questions over whichever page is drawn
screen: MePage
flow_only: true
entry: "Me › Privacy, under Blocked people. The way that is new: by itself, once the owner's session is there"
exit: "none of its own: the card stands on the page. A question closes with either of its buttons"
```

```yaml csd:shows
registry_sha256: 2143184473b97c5f807422276788a54a78a41798e68b720decd4dea968e125da
fields:
  - ceg: x_private:signin_way
    use: display-only
    type: string
    example: "Google · e…c@example.com"
    renders: "one row per sign-in: the provider's name, the account as the device masks it, 'Added on 25 Dec 2026', and Remove. An account the provider hides is the provider's name alone, never 'unknown'"
    tag: "row_signin_way.*"
  - ceg: x_private:signin_password
    use: display-only
    type: bool
    example: true
    renders: "a row of its own: 'Password', 'Set' or 'Not set', and Change password or Set a password. The password itself is never shown and nothing about it is"
    tag: row_signin_ways_password
  - ceg: x_private:signin_way_new
    use: display-only
    type: string
    example: "A new way to sign in was added on 25 Dec 2026: Google · e…c@example.com."
    renders: "a way this app hasn't seen before for this device and this owner. Without a day where the device gives none"
    tag: txt_signin_ways_new
  - ceg: x_private:signin_way_change
    use: emit
    type: string
    example: "remove"
    renders: "Remove, a new password, Sign out everywhere else, Sign out everybody else; each says first what ends"
    tag: btn_signin_ways_ask_yes
```

```yaml csd:states
populated: {tag: card_signin_ways, renders: "the ways, the password, what can be added, and the two ways to end other sign-ins"}
empty:     {tag: row_signin_ways_password, renders: "no provider's sign-in: the password's row alone stands, with what can be added"}
loading:   {tag: state_signin_ways_list__loading, renders: "the card with a progress affordance and no sentence, for the first read. A later read leaves what is drawn"}
error:     {tag: state_signin_ways_list__error, renders: "'Your ways to sign in couldn't be read. Try again.', with Refresh. Never an empty list"}
```

**Each control goes by its own word** of the device's `features` (`GET /v1/federation/conformance`), and by nothing else:
`auth:own-sign-ins` is the list, Remove and "Sign out everywhere else", always together; `auth:end-all-sessions` is "Sign out
everybody else" alone. With the second word only, the card is its title and that one way out, for the owner (`GET /v1/auth/me`),
and no list is asked for.

**Nothing at all is drawn** where the device has neither word, where the person isn't its owner (the list answers 401 or
403), and where the app isn't on the device itself.

**A way that is new.** The app keeps the ids it has seen, for this device and this owner (`signin_ways_seen`), and
nothing else of them. The first reading only fills that memory. A way that isn't in it is told with "That was me" and
"That wasn't me"; the second is Remove, asked first. A press beside the question answers nothing, and it is told again the
next time. The one the person has just added in this app is not told; where two of that provider came at once, both are.

**After every change the list is read again.** The app puts nothing in or out itself.

**This device stays signed in** after each of them: a new password, the first one too, Remove, and both ways to end other
sign-ins. Whoever chose to stay signed in here isn't asked to sign in again because of it, a day later or at the next start:
the app asks for a new token to stay signed in with, once the change is made (CSD-081 §4.2). It needs no page: it goes on
when the person leaves this one, and an app that was closed right after the press makes up for it at its next start. Whether
that worked is never said on the page, and never turns a change that was made into an error.

**Add** opens the browser on a held sign-in (CSD-081 §4.2, `intent=hold`): the device verifies the person with the provider
and creates nothing, and the hold is then given to the owner. One button for each provider in `web_hold` that this platform
may offer; Apple's is the one macOS draws, or none. On a phone it is the phone's own sheet and its token.

**A password** goes with a name to sign in with the first time, and without one when it is changed; what they see as their
own name isn't touched. The answer's `others_ended` says what became of the person's other sign-ins: `true`, and a line says they ended;
`false`, and a line says that the password is set and the others couldn't be ended, with "Sign out everywhere else" beside it. Where the
device doesn't say, the page says nothing of them.

**Sign out everywhere else** ends the person's own other sign-ins to this device. **Sign out everybody else** ends those of all
accounts on it but this one, so it stands last, in the colour of a warning, and asks first.

### 2.1 The screen as a function of its inputs (CSD/5)

**What the model leaves out.** The browser between the press and its answer (up to three minutes, with Cancel): its lines
are in the draft below. That a new way is told is one person's memory against the list, `ways.unknown` here. The model starts
the read from Refresh; the page also asks when it is drawn, when the owner's session comes, and once the device has said its
features. Where the device has neither word, or the person isn't its owner, the whole card is absent, and where it has only the
second the card is one button: the model says nothing of either.

```yaml csd5-draft
view:
  - {id: waiting, primitive: FieldRow, tag: txt_signin_ways_waiting}
acts:
  - {id: stop, tag: btn_signin_ways_stop}
```

```yaml csd:inputs
context: []
local:
  # What the last change came to. `ended`: the other sign-ins to this device have ended.
  # `kept`: the password is set, or the way is removed, and the others couldn't be ended.
  result:   {type: enum, values: [none, ended, kept, refused, failed], keyed_on: reason_id}
  # The question for a password is open, with its fields.
  password_open: {type: bool, lives_while: here}
  username: {type: text}
  password: {type: text}
reads:
  # GET /v1/auth/oauth/links with the owner's session, where the device says `auth:own-sign-ins`.
  ways:
    of: []
    via: {verb: GET, path: /v1/auth/oauth/links}
    carries:
      any:     {type: bool, facet: data}
      # One sign-in and no password: it can't be removed.
      only:    {type: bool, facet: data}
      # `password` of the answer, and `auth:end-all-sessions` of the device.
      set:     {type: bool, facet: data}
      ends:    {type: bool, facet: data}
      # One this app hasn't seen before.
      unknown: {type: bool, facet: data}
    where:
      - "ways.any or (not ways.only and not ways.unknown)"
      - "not ways.only or not ways.set"
writes:
  # Host-local, all of them: no row is signed and no peer sees one.
  # POST /v1/auth/oauth/unlink {"id"}: 409 auth.oauth.link_last_way_in for the only one.
  remove:    {via: {verb: POST, path: /v1/auth/oauth/unlink}, sends: [], row: null, way_back: none, confirm: true, answers: [ended, kept], observed_by: ways.any}
  # POST /v1/auth/oauth/link {"provider", "hold" | "id_token"}
  add:       {via: {verb: POST, path: /v1/auth/oauth/link}, sends: [], row: null, confirm: false, observed_by: ways.any}
  # POST /v1/auth/owner/password {"password", "username"?}; `others_ended` in the answer.
  # The first one goes with the name to sign in with.
  password:  {via: {verb: POST, path: /v1/auth/owner/password}, sends: [password], row: null, confirm: false, answers: [ended, kept], observed_by: ways.set}
  first_password: {via: {verb: POST, path: /v1/auth/owner/password}, sends: [username, password], row: null, confirm: false, answers: [ended, kept], observed_by: ways.set}
  # POST /v1/auth/sessions/end {"keep_this": true}, and end-all for every account; a session in the answer is used from then on.
  end_mine:  {via: {verb: POST, path: /v1/auth/sessions/end}, sends: [], row: null, confirm: false}
  end_all:   {via: {verb: POST, path: /v1/auth/sessions/end-all}, sends: [], row: null, way_back: none, confirm: true}
defs:
  here:  "ways = ok"
```

```yaml csd:view
flow: signin_ways
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/WaysToSignInCard.kt
instances:
  - {id: card, primitive: CardShell, was: card_signin_ways}
  - id: list
    primitive: StateBlock
    of: ways
    states:
      idle:      "ways = idle"
      loading:   "ways = pending"
      error:     "ways = failed"
      populated: here
  - {id: way, primitive: ItemRow, of: ways, per: way, present: "here and ways.any", was: "row_signin_way.$id"}
  - {id: password_row, primitive: ItemRow, of: ways, per: password, present: here, was: row_signin_ways_password}
  - {id: last, primitive: FieldRow, of: ways, present: "here and ways.only"}
  - {id: said, primitive: FieldRow, present: "result != none"}
  - {id: out_else_says, primitive: FieldRow, of: ways, present: here}
  - {id: out_all_says, primitive: FieldRow, of: ways, present: "here and ways.ends"}
  # The question that is asked by itself when the app opens, with `new_mine` and `new_not_mine`.
  - {id: new_sheet, primitive: CardShell, present: "here and ways.unknown", was: sheet_signin_ways_new}
  - {id: new, primitive: FieldRow, of: ways, present: "here and ways.unknown"}
  # One panel for the four questions, over whichever page is drawn.
  - id: ask_remove
    primitive: ConfirmSheet
    while: "here and ways.any"
    shows: []
    was: {root: sheet_signin_ways_ask, fact_1: txt_signin_ways_ask, confirm: btn_signin_ways_ask_yes, cancel: btn_signin_ways_ask_no}
    confirm:
      - issue: remove
        on_ok:
          ended: [{set: {result: ended}}, {ask: ways}]
          kept:  [{set: {result: kept}}, {ask: ways}]
        on_refused: [{set: {result: refused}}, {ask: ways}]
        on_fail:    [{set: {result: failed}}, {ask: ways}]
  - id: ask_everybody
    primitive: ConfirmSheet
    while: "here and ways.ends"
    shows: []
    was: {root: sheet_signin_ways_ask, fact_1: txt_signin_ways_ask, confirm: btn_signin_ways_ask_yes, cancel: btn_signin_ways_ask_no}
    confirm:
      - issue: end_all
        on_ok:      [{set: {result: ended}}, {ask: ways}]
        on_refused: [{set: {result: refused}}, {ask: ways}]
        on_fail:    [{set: {result: failed}}, {ask: ways}]
  - {id: password_sheet, primitive: CardShell, present: password_open, was: sheet_signin_ways_ask}
  - {id: username, primitive: Field, var: username, present: "password_open and not ways.set"}
  - {id: password, primitive: Field, var: password, present: password_open}
```

```yaml csd:acts
acts:
  - {id: refresh, enabled: "ways != pending", reason: mobile.state_loading, slots: [], effect: [{ask: ways}]}
  - {id: said_close, present: "result != none", effect: [{set: {result: none}}]}
  - {id: remove, per: way, present: "here and ways.any", enabled: "not ways.only", reason: mobile.signin_ways_last, was: "btn_signin_way_remove.$id", effect: [{open: ask_remove}]}
  - {id: new_mine, present: "here and ways.unknown", effect: [{ask: ways}]}
  - {id: new_not_mine, present: "here and ways.unknown", effect: [{open: ask_remove}]}
  - id: add
    present: here
    was: "btn_signin_ways_add_$provider"
    effect:
      - issue: add
        on_ok:      [{set: {result: none}}, {ask: ways}]
        on_refused: [{set: {result: refused}}, {ask: ways}]
        on_fail:    [{set: {result: failed}}, {ask: ways}]
  - {id: password_open, present: here, was: btn_signin_ways_password, effect: [{set: {password_open: true, username: blank, password: blank}}]}
  - {id: password_close, present: password_open, was: btn_signin_ways_ask_no, effect: [{set: {password_open: false, username: blank, password: blank}}]}
  - id: password_save
    present: "password_open and ways.set"
    enabled: "password != blank"
    reason: mobile.setup_you_password_hint
    was: btn_signin_ways_ask_yes
    effect:
      - issue: password
        on_ok:
          ended: [{set: {password_open: false, username: blank, password: blank, result: ended}}, {ask: ways}]
          kept:  [{set: {password_open: false, username: blank, password: blank, result: kept}}, {ask: ways}]
        on_refused: [{set: {password_open: false, username: blank, password: blank, result: refused}}, {ask: ways}]
        on_fail:    [{set: {password_open: false, username: blank, password: blank, result: failed}}, {ask: ways}]
  - id: password_first
    present: "password_open and not ways.set"
    enabled: "password != blank and username != blank"
    reason: mobile.setup_you_password_hint
    was: btn_signin_ways_ask_yes
    effect:
      - issue: first_password
        on_ok:
          ended: [{set: {password_open: false, username: blank, password: blank, result: ended}}, {ask: ways}]
          kept:  [{set: {password_open: false, username: blank, password: blank, result: kept}}, {ask: ways}]
        on_refused: [{set: {password_open: false, username: blank, password: blank, result: refused}}, {ask: ways}]
        on_fail:    [{set: {password_open: false, username: blank, password: blank, result: failed}}, {ask: ways}]
  - id: out_else
    present: here
    effect:
      - issue: end_mine
        on_ok:      [{set: {result: ended}}, {ask: ways}]
        on_refused: [{set: {result: refused}}, {ask: ways}]
        on_fail:    [{set: {result: failed}}, {ask: ways}]
  - id: said_out_else
    present: "here and result = kept"
    effect:
      - issue: end_mine
        on_ok:      [{set: {result: ended}}, {ask: ways}]
        on_refused: [{set: {result: refused}}, {ask: ways}]
        on_fail:    [{set: {result: failed}}, {ask: ways}]
  - {id: out_all, present: "here and ways.ends", effect: [{open: ask_everybody}]}
```

## 3. Contracts (who)

CIRISServer 0.7.10, compared with its source at the tag on 2026-12-28 (`src/auth/oauth.rs`, `src/auth/remember.rs`); **nothing here
was observed on a running server yet**. All on the device itself (loopback) with the owner's session.

| value | endpoint | owner | state |
|---|---|---|---|
| what of this the device has | `GET /v1/federation/conformance` → `features`: `auth:own-sign-ins` (the list, `oauth/unlink`, `sessions/end`), `auth:end-all-sessions` (`sessions/end-all`) | CIRISServer | from 0.7.10. The app has both words in one place (`Capability`), and a server may name the second alone |
| who may set a password, and which browser sign-ins can be held | `GET /v1/auth/signin-state` → `owner_signin.owner_password`, `web_hold` | CIRISServer | |
| the ways | `GET /v1/auth/oauth/links` → `{links: [{id, provider, account, linked_at}], password}` | CIRISServer | `account` is masked, or null; `linked_at` may be null |
| add one | `GET /v1/auth/oauth/{provider}/login?app_nonce=…&intent=hold`, `GET /v1/auth/oauth/handoff`, then `POST /v1/auth/oauth/link {provider, hold \| id_token}` | CIRISServer | `auth.oauth.link_taken` where that account is somebody else's here; `auth.oauth.cancelled` where it was given up at the provider |
| remove one | `POST /v1/auth/oauth/unlink {id}` | CIRISServer | 409 `auth.oauth.link_last_way_in`; 404 `auth.oauth.link_unknown`, said as a plain refusal, and the list is read again. It ends the account's other sessions and kept sign-ins, and `others_ended` in the answer says whether it did; `false` is said, with "Sign out everywhere else" beside it |
| the password | `POST /v1/auth/owner/password {password, username?}` → `{password_set, wa_id, others_ended}` | CIRISServer | since 0.6.11; `others_ended` from 0.7.10. At least 8 characters. The first one goes with a name to sign in with, because an owner by Google or Apple has an internal one nobody would type; a change leaves it out. `others_ended: false`: the password is set and the others stayed. 409 `auth.owner_password.username_taken`, 400 `.too_short`, 403 `.not_owner` |
| end the other sign-ins | `POST /v1/auth/sessions/end {keep_this: true}`; everybody's: `POST /v1/auth/sessions/end-all {keep_this: true}` | CIRISServer | each by its own word (first row). After `sessions/end` the session it was asked with goes on and the answer brings none; `sessions/end-all` brings a new `session`, which the app uses from then on |
| whose session it is | `GET /v1/auth/me` → `wa_id` | CIRISServer | whose memory of seen ways it is |

## 4. Flow (how)

None yet: it needs a server with the list, and a provider's account for more than the password.

## 5. QA plan

* `WaysToSignInViewModelTest`: the first reading tells nothing; one that wasn't there is told until it is answered; the
  one just added isn't, and two at once are; every change reads the list again; no answer is not a no.
* `WaysToSignInDrawnTest`: the rows, the only way that can't be removed, each question before it sends, the new way.
* `StaysSignedInThroughChangesTest`: each of the four changes against a scripted node, every way asking can fail, the new session,
  leaving at once, and a restart after a new password that comes up signed in.
* `WaysToSignInWireTest`: the routes, bodies and answers over a socket; without the word nothing is asked.
* Not tested: a provider's own page, and a real server, until there is one.
