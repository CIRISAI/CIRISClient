# CSD-081 — Login (the one door, and which one it is)

**CSD**: CSD-081 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, B10
**Flow**: `testing/flows/drafts/csd-081-login.yaml` (floor `>=0.5.224`)

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person signs in to a node, and when they cannot, the screen names which
account the node is bound to instead of repeating a generic refusal.** Serves
**CC 3.2** — the owner-binding is single-valued and the owner's own signature is
the claim of ownership, so "this node already has an owner and it is not the
account you just used" is a fact the screen can state rather than a failure it
has to guess at. The owner hint is the whole difference between "wrong door" and
"broken lock", and CIRISClient#70 is what happens without it: every refusal
surfaced as `Token exchange failed` because the server's reason was dropped.

This screen is also the one the first-run wizard RETURNS to. Completing setup
restarts the node, which invalidates the session by design
(CIRISServer#393) — so landing back here is correct and looks exactly like a
failure. `banner_setup_complete_relogin` exists for that single sentence.

## 2. Surface (what)

```yaml csd:surface
surface: null
screen: Login
flow_only: true
entry: "Startup routes here on a device that has been set up when no session opens (none kept, or the node refused it and no remember token answered, section 4.2); Setup routes here on completion, after the node restart kills the session; a sign-out comes back here. A device with no owner opens the wizard, never this screen (CIRISClient#384)"
exit: "homeTarget on success (Chats under the destinations shell every app draws, CSD-149); Server connection from the status badge (CSD-084); the catch-up from Create (CSD-086); Startup after Erase everything"
```

No nav hop: `Login` is flow-only (`screen_atlas.flow_only()`, `testing/gate/screen_atlas.py:43`,
derived: no hop of the tree reaches it) and the sidebar is not drawn while it is
showing (`showSidebar`, `CIRISApp.kt:2590`). CSD-080 §2 records why `flow_only:` is a
checked key rather than a spelling convention.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "ownership:{relation}:{target_kind}:{version}"
    bind: {relation: responsible_party, target_kind: node, version: v1}
    use: display-only
    type: string
    example: "Eric (eri***@gmail.com)"
    renders: "the owner line above the sign-in buttons: name and masked email, or either alone. A node that answered and names nobody, or names an owner whose certificate carries neither, is said, never left blank (csd:states `empty`; the code skips the row, section 2.2 `owner-unsent-drawn-blank`)"
    tag: txt_owner_hint
  - ceg: "session:{kind}"
    bind: {kind: owner}
    use: display-only
    type: bool
    example: true
    renders: "'Setup is complete. CIRIS restarted on this device, so please log back in with the same credentials you used to complete setup.' (or the sentence a setup that ended with no owner session here names, #408) — the session died with the restart, not with you"
    tag: banner_setup_complete_relogin
  - ceg: x_private:username
    use: emit
    type: string
    example: "qaadmin"
    renders: "the username field; the local form is revealed by btn_local_login and is not shown until it is"
    tag: input_username
  - ceg: x_private:password
    use: emit
    type: string
    example: "••••••••"
    renders: "the password field"
    tag: input_password
  - ceg: x_private:oauth_available
    use: display-only
    type: bool
    example: false
    renders: "when false the provider button is greyed AND explained — 'Sign-in with Google isn't available on this install.' A dead control with no sentence was the defect. False only when the node answered and does not offer the provider: a read that failed is not a no (section 2.2 `providers-failed-as-not-offered`)"
    tag: txt_google_unavailable
  - ceg: x_private:require_sign_in
    use: emit
    type: bool
    example: false
    renders: "'Require sign-in every time', the Security row on Settings and My Identity (`RequireSignInRow`, bound to `SignInLock`, CIRISClient#387). Off on a phone, or on a computer whose node is on it (CIRISClient#407), signs in once; on shows Login at every launch. On a computer the sentence under it says plainly who else could open the app: 'anyone who can use your account on this computer' (`mobile.signin_lock_desc_desktop`). Where it cannot be changed (web; a phone or computer whose node is on another machine, `REMOTE_NODE`; a computer whose kept session another account could read, `mobile.signin_lock_fixed_shared_computer`) it reads on, is drawn disabled, and `txt_require_sign_in_desc` says why in one sentence. A new install on a computer starts off; a computer installed before #407 starts on (it never opened without asking) whatever its sign-in method. Turning it off takes one sign-in, in the session sheet (`sheet_session_sign_in`). First run asks the same question on Secure (CSD-083, `opt_setup_secure_signin`). The tag was `switch_require_sign_in` (a prefix no primitive owns); it is now `opt_`, a Choice's"
    tag: opt_require_sign_in
  - ceg: x_private:login_error
    use: display-only
    type: string
    example: "This device is signed in as an observer."
    renders: "the refusal, from the node's reason id in the person's language and whole (the node's own words when this app has no sentence for that id), never replaced by a generic one (CIRISClient#70); an answer with no reason id, and a sign-in with no answer, are said as no answer, never as a refusal (section 2.1 `no_answer`). The code cuts the line at 100 characters and swaps some sentences for stock ones (section 2.2 `refusal-line-rewritten`)"
    tag: txt_oauth_error
  - ceg: x_private:signin_not_linked
    use: display-only
    type: bool
    example: true
    renders: "a provider sign-in that reached an Observer on a claimed node while this device keeps the owner's session or remember token: not stored, and one line instead, 'That sign-in is not linked to the owner of this device, so you stay signed out rather than signed in as someone else. Sign in the way you did when you set this device up.' (`mobile.signin_not_linked_to_owner`, CIRISClient#436); the owner's session is never replaced"
    tag: txt_oauth_error
  - ceg: x_private:observer_blocked
    use: display-only
    type: bool
    example: true
    renders: "the recovery card: who owns this node, then two ways out — sign in as someone else, or erase everything (CSD-039 section 1.1)"
    tag: card_observer_blocked
  - ceg: x_private:connection_status
    use: display-only
    type: "enum[CONNECTED_LOCAL,CONNECTED_REMOTE,CONNECTING,DISCONNECTED,ERROR]"
    example: "CONNECTED_LOCAL"
    renders: "a pressable status chip — Connected / Connecting / Disconnected — that opens ServerConnection (CSD-084)"
    tag: btn_server_status
  - ceg: x_private:federation_identity_key_id
    use: display-only
    type: string
    example: "null"
    renders: "absent entirely once the device HAS one. When it is null: 'This device has no federation identity' plus Create — which routes to the catch-up screen on a configured node, never back through the wizard. The catch-up interrupts and comes back here (CSD-086), and its upgrade needs the owner's session, which this screen does not hold (section 2.2 `create-id-returns-past-login`; whether Login offers Create at all is open, section 5)"
    tag: btn_federation_create
  - ceg: x_private:signin_outcome
    use: display-only
    type: "enum[claims_this_node,admitted_as_observer,refused]"
    example: "refused"
    renders: "what an account this node has never seen would get if it signed in NOW, said as a supposition, one sentence per outcome (`preAttemptLineKey`): `refused` is `mobile.login_new_account_refused` and never the outcome's reason id, which told the node's own owner their account was refused before they had tried (CIRISClient#174); `admitted_as_observer` and `claims_this_node` one sentence each; nothing when the node does not say, and nothing over an attempt's outcome. Read from `GET /v1/auth/signin-state` `new_identity`, never inferred from the provider list and the owner hint"
    tag: txt_login_signin_outcome
```

**There is deliberately no federation sign-in option.** A fed-ID is an identity,
not a credential; a "sign in as `<key_id>`" door cannot work (CIRISClient#23):
on a fresh install that key_id is only the bootstrap keystore alias, so the
button could do nothing but refuse.

```yaml csd:states
populated: {tag: btn_local_login, renders: "the chooser: the owner line, the line that says what a new account would get, the provider button (or its greyed self plus txt_google_unavailable), then 'Local Login'"}
empty:     {tag: "proposed:txt_login_owner", renders: "the node answered and names no owner, or one whose certificate carries neither a name nor an email: the owner line says the node did not name one, never blank"}
loading:   {tag: txt_login_signing_in, renders: "a sign-in in flight: only its progress is drawn (Logging in..., then the wait for the assistant; Signing in with Google...; on a computer, finish in the browser), and NO error sentence"}
error:     {tag: txt_oauth_error, renders: "the node's refusal in the person's language; and card_observer_blocked for the one refusal that has a remedy — wrong account on an owned node"}
```

`empty` is `proposed:` because the code does not draw it: when
the node names nobody the hint is simply absent and nothing takes its place
(`LoginScreen.kt:990`). Nothing composed and nothing said look
identical from outside, which is the shape `screen_startup` exists to prevent.
A device with no owner no longer meets this screen at all: it opens the wizard
(CIRISClient#384).

### 2.1 The screen as a function of its inputs (CSD/5)

**Read from source, not observed.** Everything in this section is read from
`ui/screens/LoginScreen.kt`, the Login arm of `CIRISApp.kt` (`Screen.Login`) and
the API client on this tree, and from CIRISServer 0.7.5 (`src/auth/session.rs`,
`src/auth/oauth.rs`, `src/auth/bootstrap.rs`, `src/federation_admin.rs`,
`src/local_shutdown.rs`), where every route in §3 is served. Nothing here was
observed on a node: the flow is still a draft (§5). Line numbers are this tree's
as of 2026-12-21; `CIRISApp.kt` moves under other work, and the symbol named
beside each number is the anchor.

**What the person meets.** When the screen is drawn it asks the node four things,
none with a session: which sign-ins it offers (`providers`), who owns it (`hint`),
what an account it has never seen would get (`signin`), and whether an identity
key is on record (`federation`). The chooser then draws the owner line, the line
that says what a new account would get, the provider's button (Google on Android
and a computer, Apple on an iPhone), Local Login, the privacy link, Erase everything
and the line that says where Start over is. Local Login opens the form in the chooser's place, under the owner line;
Back closes it, and what was typed stays. A sign-in is pending from the press: only its progress is
drawn, with the language picker, the after-setup sentence and the status badge.

**What a sign-in can leave.** The node answers with a session, and the screen
is left for home. The node refuses, with its reason id, and the reason is drawn
in the person's language (`refusal`); a refused provider sign-in also draws the
recovery card, which names the owner and offers two ways out: the provider's
sign-in again with its account chooser open, and Erase everything behind the
same confirmation as the footer link. No answer comes, or one the app cannot
read: the screen says so (`no_answer`), never as a refusal, and asks the node
again who owns it, so the owner line beside it is what the node says now (it
goes when the node is not there). A provider sign-in the node answered with an
Observer's session on a device that keeps the owner's session or remember token
is not kept (`not_linked`, §4.2). The owner stays named beside every one of
these, over the form as over the chooser, and inside the recovery card when that
is drawn: it is the whole difference between a wrong door and a broken lock (§1).

**When the node is not there.** The four reads fail. The chooser is drawn
without the owner line, without the line about a new account and without the
create offer, and the provider's button stays pressable: an unanswered question
decides nothing, and the sign-in itself then says that no answer came. Above the
buttons the backend banner says what the backend this app runs is doing
(`ui/components/BackendBanner.kt`, outside this model); on a computer the status
badge reads Disconnected and opens Server connection (CSD-084).

**Erase everything, and not Start over.** What the two are is CSD-039 section
1.1's; the code calls this one the wipe, though its tags here say reset. This
screen offers Erase everything only, because nobody has proved who they are:
Start over would leave the owner's key on the device, and setup could then claim
with it. The screen says so in one line, "To keep your key, sign in and choose
Start over under Data." (`txt_login_start_over_hint`). Both doors, the footer
link and the card's button, open one confirmation. It says that all CIRIS data
on this device goes, the key included, that first-time setup runs again, that
other devices, other apps and other files are not affected, and that it can't be
undone. On a computer it says first that imported skills stay on this device; on
a phone they go with the rest, so nothing is said of them. The halt records stay on
every platform (CSD-039 section 1.1); with a halt in force on this device, read
when the confirm opens, it also says that the AI assistants on it are paused. Its confirm erases
(`wipeLocalData`, what it leaves on each platform is CSD-039 section 1.1; the
app's own log is in the home, so it is paused for the delete and starts again after;
on a computer a backend this app did not start is first asked to stop, and the
erase goes ahead whatever it answers). An erase cannot be undone, so it is
confirmed (`way_back: none`, CSD5 §5). Done, the app goes to Startup (a phone on
Android restarts); not done, the screen says the erase did not complete.

```yaml csd:inputs
context: []
# Set before this screen is drawn and not changed while it is: so the screen is explored both ways.
takes: [after_setup]
local:
  # This screen was opened by a finished setup: `justCompletedSetup` (`CIRISApp.kt:2116`, the node restarted and the session
  # went with it, CIRISServer#393) or `setupNoticeKey` (`:6133`, a setup that ended with no owner session here, #408).
  after_setup: {type: bool}
  # The local form is open (`showLoginForm`, `LoginScreen.kt:142`). It starts closed on all five platforms:
  # `showLocalLoginForm` is true only on the web build (`CIRISApp.kt:5984-5988`).
  form:        {type: bool}
  # The form's two fields. They keep what was typed when the form closes (`LoginScreen.kt:140-141`).
  username:    {type: text}
  password:    {type: text}
  # What the last sign-in, or the last erase, left on screen (`loginErrorMessage`, `CIRISApp.kt:648`); every press that starts
  # one clears it. `refused`: a password sign-in the node refused with its id (`reason_id` of `{error, reason_id}`, CIRISServer
  # 0.7.5 `src/auth/refusal.rs`), one of the four below. `provider_refused`: a provider sign-in refused, keyed on the same
  # member: 400 `auth.oauth.malformed_body`, 401 `auth.oauth.native_token_invalid`, 403 `auth.oauth.no_local_identity` (a
  # case is listed per id under `refused` only, so these are named here). `failed`: no answer, one that could not be read, or
  # a 5xx (503 `auth.login.store_unavailable`, 503 `auth.oauth.store_unavailable`, 501 `auth.oauth.provider_unavailable`),
  # which the standard counts unknown (CSD5 L3): never drawn as a refusal, though its line may word the id. `not_linked`: a
  # provider sign-in answered with a session this device does not keep. `reset_failed`: an erase that did not complete.
  result:      {type: enum, values: [none, refused, provider_refused, failed, not_linked, reset_failed], keyed_on: reason_id,
                reasons: [auth.login.invalid_credentials, auth.login.ambiguous_name, auth.login.account_inactive,
                          auth.login.no_password_set]}
reads:
  # GET /v1/auth/oauth/providers on the node (`getOAuthProviders`, asked when the screen is drawn, `CIRISApp.kt:5196-5207`).
  # CIRISServer 0.7.5 `src/auth/oauth.rs:1877` answers 200 `{providers: [{provider, client_id}], ...}`, with no session,
  # always. `offered`: the list names Google (Android, a computer). On an iPhone, Apple's own sign-in does not ride the node's
  # web providers, and the app counts it offered whatever the list says (`isIOS() ||`, `CIRISApp.kt:5200`).
  providers:
    via: {verb: GET, path: /v1/auth/oauth/providers}
    of: []
    carries:
      offered: {type: bool, facet: data}
  # GET /v1/auth/owner-hint on the node (`getOwnerHint`, `CIRISApp.kt:5220-5240`). 0.7.5 `src/auth/session.rs:1273`
  # answers 200 `{owner_hint: null | {masked_email, first_name, auth_type, oauth_provider}}` from the earliest owner
  # certificate, and 503 when its store cannot be read, which is `failed` (`auth.owner_hint.store_unavailable` from 0.7.7,
  # no reason id before; CIRISServer#1063). Who is named, or that nobody is, is the words of one line.
  hint:
    via: {verb: GET, path: /v1/auth/owner-hint}
    of: []
  # GET /v1/auth/signin-state on the node (`getSigninState`, `CIRISApp.kt:5193-5195`). 0.7.5 `src/auth/oauth.rs:3069`
  # answers 200, with no session, always: `new_identity.outcome` is `claims_this_node`, `admitted_as_observer` or `refused`
  # (with `auth.oauth.no_local_identity`), what an account the node has never seen would get. Each outcome is one sentence of
  # the same line (`preAttemptLineKey`, `LoginScreen.kt:1181-1186`), so the model keeps only that it answered.
  signin:
    via: {verb: GET, path: /v1/auth/signin-state}
    of: []
  # GET /v1/setup/owned-nodes on this device's node, then GET /v1/federation/self-key-record when no owner is on record
  # (`probeFederationIdentity`, `api/NodeReprobe.kt:78-100`), asked from the app's start until one answers
  # (`NodeReprobe.untilAnswered`, `CIRISApp.kt:683`). `held`: a key id came back, the owner's (0.7.5
  # `src/auth/bootstrap.rs:1753`) or, where no owner is on record, the node's own (`src/federation_admin.rs:151`).
  federation:
    via: {verb: GET, path: /v1/setup/owned-nodes}
    of: []
    carries:
      held: {type: bool, facet: data}
writes:
  # POST /v1/auth/login {username, password} on the node (`CIRISApiClient.login`; `CIRISApp.kt:5607-5722`). 0.7.5
  # `src/auth/session.rs:939`: 200 a session `{access_token, token_type, expires_in, role, user_id}`; 401
  # `auth.login.invalid_credentials` (an unknown name and a wrong password alike), 409 `auth.login.ambiguous_name`, 403
  # `auth.login.account_inactive`, 401 `auth.login.no_password_set`; 503 `auth.login.store_unavailable` (a 5xx: `failed`); a
  # body it cannot read is 400 `{error}` with no id, drawn as no answer. No row: a session is no statement. Pending from the press until the session is in and, where
  # an AI assistant answers, until it is working (up to 30 s).
  login:    {via: {verb: POST, path: /v1/auth/login}, sends: [username, password], row: null, confirm: false, in_flight: true}
  # The provider's own sign-in, then its token at the node: POST /v1/auth/native/google on Android, POST /v1/auth/native/apple
  # on an iPhone (`nativeAuth`; `CIRISApp.kt:5244-5454`). On a computer the browser opens the node's
  # GET /v1/auth/oauth/google/login?app_nonce=… and the app asks GET /v1/auth/oauth/handoff for the session, for up to three
  # minutes (`collectBrowserSignIn`, `auth/BrowserSignIn.kt:79-138`; `CIRISApp.kt:5455-5593`). 0.7.5
  # `src/auth/oauth.rs:2589`: 200 a session; 400 `auth.oauth.malformed_body`; 401 `auth.oauth.native_token_invalid`; 403
  # `auth.oauth.no_local_identity` (the device has an owner and this account is not linked to it); 503
  # `auth.oauth.store_unavailable` and 501 `auth.oauth.provider_unavailable` (5xx: `failed`). `session`: a session it keeps.
  # `not_linked`: an Observer's session on a node with an owner while this device keeps the owner's session or remember token
  # (`providerSignInVerdict`, `auth/StaySignedIn.kt:355-360`): not kept, and the owner's is never replaced.
  provider: {via: {verb: POST, path: /v1/auth/native/google}, sends: [], row: null, confirm: false, in_flight: true,
             answers: [session, not_linked]}
  # Erase this device's CIRIS data (`onResetSetup`, `CIRISApp.kt:5760-5970`; `wipeLocalData`). On a computer, a backend this
  # app did not start is first asked to stop (POST /v1/system/local-shutdown, loopback only: 0.7.5 `src/local_shutdown.rs`, and
  # CIRISAgent's own) and the erase goes ahead whatever it answers. No row, and no way back.
  reset:    {via: local, sends: [], row: null, way_back: none, confirm: true}
defs:
  # A sign-in is out: its progress is drawn, and neither the form nor the chooser.
  busy:    "login = pending or provider = pending"
  chooser: "not form and not busy"
  # The screen has just been drawn and has asked nothing yet.
  fresh:   "providers = idle and hint = idle and signin = idle and federation = idle"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/LoginScreen.kt
# Login is flow-only (section 2): its tags take the word the Kotlin already carries.
flow: login
instances:
  # "Setup is complete. CIRIS restarted on this device, ..." (or the sentence #408 names), above everything else.
  - {id: setup_done, primitive: FieldRow, present: after_setup, was: banner_setup_complete_relogin}
  # The owner line, above the buttons or the form: the owner's name and masked email, or that the node named nobody. Drawn
  # beside a refusal and a missing answer, over the form as over the chooser; in the chooser, inside the recovery card when
  # that is drawn (the card names the owner itself), so the form opened after a refused provider sign-in still draws it.
  - {id: owner, primitive: FieldRow, of: hint, present: "not busy and hint = ok and (form or result != provider_refused)", was: txt_owner_hint}
  # What an account this node has never seen would get, said before anyone tries; not drawn over an attempt's outcome.
  - {id: signin_outcome, primitive: FieldRow, of: signin, present: "chooser and signin = ok and result = none"}
  # The progress of a sign-in: "Logging in...", then the wait for the assistant; "Signing in with Google...", or on a computer
  # "Finish signing in with Google in your browser, then come back here." (with the address when no browser opened).
  - {id: signing_in, primitive: FieldRow, of: login, present: "login = pending"}
  - {id: waiting, primitive: FieldRow, of: provider, present: "provider = pending"}
  # The form.
  - {id: username, primitive: Field, var: username, present: "form and not busy", was: input_username}
  - {id: password, primitive: Field, var: password, present: "form and not busy", was: input_password}
  # One outcome, one line: above the form when it is open, above the buttons when it is not.
  - {id: refusal, primitive: FieldRow, present: "not busy and result in [refused, provider_refused]", was: txt_oauth_error}
  - {id: no_answer, primitive: FieldRow, present: "not busy and result = failed"}
  - {id: not_linked, primitive: FieldRow, present: "not busy and result = not_linked"}
  - {id: reset_failed, primitive: FieldRow, present: "not busy and result = reset_failed"}
  # Start over is not offered here, and this line says where it is (CSD-039 section 1.1).
  - {id: start_over_hint, primitive: FieldRow, present: chooser}
  # The recovery card: "Wrong account", who owns this device (or "This device belongs to a different account." when the node
  # named nobody), and its two ways out (acts `other_account`, `card_reset`).
  - {id: wrong_account, primitive: CardShell, present: "chooser and result = provider_refused", was: card_observer_blocked}
  # "Erase everything on this device?": what goes, the key too, and that it can't be undone (CSD-039 section 1.1). Opened from the footer link and from the card.
  - id: reset
    primitive: ConfirmSheet
    shows: []
    confirm:
      - set: {result: none}
      - issue: reset
        # Erased: Startup (a computer, an iPhone) or a restart (Android).
        on_ok:   [{leave: true}]
        on_fail: [{set: {result: reset_failed}}]
    was: {root: txt_erase_dialog_title, fact_1: txt_erase_dialog_body, confirm: btn_reset_device_confirm, cancel: btn_reset_device_cancel}
```

```yaml csd:acts
acts:
  # The screen asks its four questions when it is drawn (`LaunchedEffect(Unit)`, `CIRISApp.kt:5193-5240`; the federation
  # question since the app's start). Not a control.
  - {id: entry, present: fresh, effect: [{ask: providers}, {ask: hint}, {ask: signin}, {ask: federation}]}
  # The language picker, drawn first on every frame (`LoginScreen.kt:183-187`). It opens the list of languages
  # (`ui/components/LanguageSelector.kt`, whose tags are that file's); a pick changes the words, which the model does not follow.
  - {id: language, effect: [], was: login_language_selector}
  # The status badge: Connected, Connecting or Disconnected, and a press opens Server connection (CSD-084). Drawn on a computer
  # only (`isDesktopMode`, `LoginScreen.kt:660-668`); the registry has no context for the kind of device
  # (CIRISConstitution#291), so the model draws it on every one (section 2.1, what the model leaves out).
  - {id: server, effect: [{leave: true}], was: btn_server_status}
  # "This device has no federation identity", and Create: the catch-up (CSD-086) on a device with an owner. Over the form and
  # the chooser, never under a sign-in in flight.
  - {id: create_id, present: "not busy and federation = ok and not federation.held", effect: [{leave: true}], was: btn_federation_create}
  # The provider's button. Off, with its reason drawn, only when the node answered and does not offer the provider.
  # Each branch of a sign-in ends by letting it go (`drop`): once its outcome is drawn the screen keeps nothing of it
  # but `result`, as the code keeps nothing but `loginErrorMessage` once `isLoginLoading` is false.
  - id: with_provider
    present: chooser
    slots: [reason]
    enabled: "providers != ok or providers.offered"
    reason: mobile.login_google_unavailable
    effect:
      - set: {result: none}
      - issue: provider
        on_ok:
          session:    [{leave: true}, {drop: [provider]}]
          not_linked: [{set: {result: not_linked}}, {drop: [provider]}]
        on_refused: [{set: {result: provider_refused}}, {drop: [provider]}]
        on_fail:    [{set: {result: failed}}, {ask: hint}, {drop: [provider]}]
    was: {root: [btn_google_signin, btn_apple_signin], reason: txt_google_unavailable}
    was_why: "one control, Google's on Android and a computer and Apple's on an iPhone (`LoginScreen.kt:425-467`)"
  # Local Login: the form, in the chooser's place.
  - {id: local, present: chooser, effect: [{set: {form: true}}], was: btn_local_login}
  # The card's first way out: the provider's sign-in again, with its account chooser open.
  - id: other_account
    present: "chooser and result = provider_refused"
    effect:
      - set: {result: none}
      - issue: provider
        on_ok:
          session:    [{leave: true}, {drop: [provider]}]
          not_linked: [{set: {result: not_linked}}, {drop: [provider]}]
        on_refused: [{set: {result: provider_refused}}, {drop: [provider]}]
        on_fail:    [{set: {result: failed}}, {ask: hint}, {drop: [provider]}]
    was: btn_choose_different_account
  # The card's second way out: the same confirmation as the footer link.
  - {id: card_reset, present: "chooser and result = provider_refused", effect: [{open: reset}], was: btn_reset_setup}
  # The form's Back, and its Login: off until both fields hold something, with the line under them that says what to enter.
  - {id: back, present: "form and not busy", effect: [{set: {form: false}}]}
  - id: submit
    present: "form and not busy"
    slots: [reason]
    enabled: "username != blank and password != blank"
    reason: mobile.login_credentials_hint
    effect:
      - set: {result: none}
      - issue: login
        on_ok:      [{leave: true}, {drop: [login]}]
        on_refused: [{set: {result: refused}}, {drop: [login]}]
        on_fail:    [{set: {result: failed}}, {ask: hint}, {drop: [login]}]
  # The footer: the privacy policy (it opens in the browser; the screen stays), Erase everything, and (a line, in the view) where Start over is.
  - {id: privacy, present: chooser, effect: [], was: btn_privacy_policy}
  - {id: reset_device, present: chooser, effect: [{open: reset}]}
```

**What the model leaves out.**
* *A device with no owner.* Since CIRISClient#384 such a device opens the
  wizard, never this screen (`CIRISApp.kt:2196`). `LoginScreen.kt` still carries
  a first-run arm (a welcome line, and Local Login handing to the wizard,
  `LoginScreen.kt:505-527`, `CIRISApp.kt:5594`), drawn only while the app holds
  a first run's answer or none (`isFirstRun ?: true`, `CIRISApp.kt:5989`); the
  model draws a device that has been set up. For the same reason it has no
  branch for a sign-in the node holds until an owner exists (0.7.5
  `owner_pending_held`, `src/auth/oauth.rs:2653`); the code's held branches are
  in §2.2.
* *The platform.* The registry has no context for it (CIRISConstitution#291), so
  the status badge (a computer's only) is drawn everywhere, and the provider's
  button is one control whichever provider it opens.
* *Refusals told apart.* A write has one refused outcome in the standard, so
  the model cannot draw the recovery card for `auth.oauth.no_local_identity`
  alone: it draws it over every refused provider sign-in. The ruling is the
  narrower one (csd:states `error`: the one refusal that has a remedy); asked of
  CIRISConstitution (§5).
* *The provider's sheet and the browser.* A sheet the person closes ends the
  sign-in with nothing drawn: the chooser comes back as it was before the press,
  its line cleared (`NativeSignInResult.Cancelled`, `CIRISApp.kt:5450`). That is
  a state the model has, but it has no step to it from a sign-in in flight: a
  write ends in one of its three outcomes. `mobile.login_error_cancelled` is
  drawn only when an error's own text holds the word (§2.2
  `refusal-line-rewritten`). There is no Stop: on a computer the browser
  leg waits up to three minutes (`auth/BrowserSignIn.kt:66`) with nothing to
  press but the language picker and the status badge (§5).
* *Time.* The wait for the assistant after a sign-in (up to 30 s), the reset's
  wait for an attached backend to stop (up to 30 s), and the federation
  question asked again until it is answered are each one step. The reset is
  drawn done or not done; while it runs the chooser stays as it was.
* *Words and other files.* Which sentence a line says (who is named, which
  outcome a new account would get, which progress message, which reason) is
  the words of one line. The language list, the backend banner and the debug
  logs block are other files' (`ui/components/LanguageSelector.kt`,
  `ui/components/BackendBanner.kt`), and so is the line drawn over the top of
  this screen when the node's version differs from the app's
  (`VersionMismatchBanner`, `CIRISApp.kt:6038-6044`, untagged). After an erase of this device
  while an attached node kept running, the next visit says so
  (`mobile.login_erase_all_still_running`); that is another visit of this screen.
* *The halt line in the confirm.* It is the words of one fact of the sheet, from
  a read asked when the sheet opens; the model carries neither (§3).
* *The product-updates checkbox.* Drawn under the buttons and kept nowhere
  (§2.2, `marketing-checkbox-unsent`); the model has no local for a choice that
  nothing reads.

**Tags.** The section renames nothing in the code: every instance whose Kotlin
tag differs from the name the registry derives carries that tag in `was:`
(`python3 packaging/check_csd5.py --tags CSD-081`), and the rest that is drawn
has its derived name already: `btn_login_back`, `btn_login_submit`,
`btn_login_reset_device`, `txt_login_signin_outcome`, a sign-in's progress
(`txt_login_signing_in`, `txt_login_waiting`) and the form's own error line
(`txt_login_refusal`). The line under Login, the reset confirmation itself (`sheet_login_reset`, whose title and two
buttons carry their old tags) and the outcomes the code draws through those error
lines (no answer, not linked, a reset that did not complete) are
named here and owed by the code (§2.2, `outcome-lines-untagged`). The model
walks 22,768 states.

### 2.2 Where the code differs from this card

Each entry says what the card says, what the code does, and where; it closes
in the commit that makes the code honour the card (`packaging/check_csd_code_gaps.py`).
The two at the end are §4's.

```yaml csd:code_gaps
- id: providers-failed-as-not-offered
  card: 'the provider''s button is off, with its reason, only when the node answered and does not offer the provider; when the providers read fails it stays pressable, and the sign-in itself says that no answer came (`with_provider`)'
  code: 'getOAuthProviders answers an empty list for any failure (a status that is not 2xx, a body it cannot read, no answer; CIRISApiClient.kt:3977-4001), and the Login arm greys the button when the read throws as well (onFailure, CIRISApp.kt:5203-5205), so a node that did not answer is drawn as one that does not offer Google: the button greys and says it is not available on this install (Android, a computer)'
  issue: 'CIRISClient#723'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/**/CIRISAp*.kt
  open_while: 'v1/auth/oauth/providers"\)\s*\n\s*if \(!response\.status\.isSuccess\(\)\) return emptyList\(\)|\.onFailure \{ e ->\s*googleOAuthAvailable = isIOS\(\)'
- id: provider-refusal-reason-dropped
  card: 'a provider sign-in the node refuses is drawn from its reason id in the person''s language (`refusal`, CIRISClient#70), and the recovery card is drawn for auth.oauth.no_local_identity'
  code: 'googleAuth throws the status and the raw body as one message, appleAuth the status alone (CIRISApiClient.kt:9358, :9447), and the Login arm draws Token exchange failed: and that message (CIRISApp.kt:5424), which the chooser''s line cuts to 100 characters (LoginScreen.kt:380): no reason id is read, and the person reads raw JSON or a status code'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'throw Exception\("Token exchange failed \(\$\{response\.status\}\): \$errorBody"\)|throw Exception\("Apple auth failed: \$\{response\.status\}"\)'
- id: wrong-account-card-unreachable
  card: 'the recovery card (who owns this device, and two ways out) is drawn over a refused provider sign-in, the refusal auth.oauth.no_local_identity that has a remedy, and goes when the next sign-in starts (`with_provider`, `submit` and `other_account` set `result` none)'
  code: 'on Android and an iPhone it is drawn only when the error text holds auth_personal_install_observer_blocked (CIRISApp.kt:5394), a code no node sends (CIRISServer 0.7.5 answers 403 auth.oauth.no_local_identity; in CIRISAgent 3.0.13 only a comment names it), so it is never drawn; on a computer the browser path''s refusal never asks for it (CIRISApp.kt:5501-5512). Latent beside it: observerBlocked is set back only by the card''s own two ways out (CIRISApp.kt:5733, :5773), not by the provider button, a password sign-in or a sign-in that succeeds, so a drawn card would hide a later outcome, on this visit and the next'
  issue: 'CIRISClient#723'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 'errText\.contains\("auth_personal_install_observer_blocked"\)|is BrowserSignInResult\.Refused -> \{(?:(?!no_local_identity|observerBlocked|return@launch)[\s\S])*return@launch'
- id: hint-hidden-by-refusal
  card: 'the owner line stays drawn beside a refusal and beside a sign-in with no answer, over the form as over the chooser, the whole difference between a wrong door and a broken lock (section 1)'
  code: 'the chooser draws the recovery card, else the error line, else the owner line: any error hides the owner hint (LoginScreen.kt:359-403), and the form is not given it and never draws it (LocalLoginForm, :722-903)'
  issue: 'CIRISClient#723'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/LoginScreen.kt
  open_while: '\} else if \(ownerHint != null\) \{|private fun LocalLoginForm\((?:(?!ownerHint)[^{])*\)\s*\{'
- id: owner-unsent-drawn-blank
  card: 'when the node answered, the owner line is drawn: the owner''s name and masked email, or that the node names nobody (csd:states `empty`)'
  code: 'OwnerHintRow is drawn only for a hint that is not null and returns when its line is blank (LoginScreen.kt:392, :990); getOwnerHint gives null for owner_hint null, for a refusal and for no answer alike (CIRISApiClient.kt:9294-9337), so a node that names nobody cannot be told from one that did not answer'
  issue: 'CIRISClient#723'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/**/*.kt
  open_while: 'if \(hintLine\.isBlank\(\)\) return|override suspend fun getOwnerHint\(nodeUrl: String\?\): OwnerHint\? \{'
- id: failed-signin-not-said
  card: 'a sign-in with no answer, one the app cannot read, a 5xx, or an answer with no reason id says that no answer came, in the person''s language (`no_answer`), never a raw message and never on the refusal''s line'
  code: 'the Login arm draws Login failed:, Token exchange failed: or Sign-in failed: and then the exception''s own message, in English (CIRISApp.kt:5424, :5448, :5719, :5751); the chooser and the form then each guess a sentence from words in it (LoginScreen.kt:367-381, :776-785); loginRefusalText reads no status (CIRISApp.kt:7690-7697), so a 5xx that carries an id (503 auth.login.store_unavailable) is drawn on the refusal''s line as one, and an answer with no id (400 {error}) draws the node''s own English detail'
  issue: 'CIRISClient#723'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: '"Login failed: \$\{e\.message\}"|"Token exchange failed: \$\{e\.message\}"|"Sign-in failed: \$\{result\.message\}"|NodeRefusal \?: return null\s*\n\s*refusal\.reasonId\?\.let'
- id: unreadable-answer-drawn-as-refusal
  card: 'an answer the app cannot read is no answer (`failed`), never drawn as a refusal'
  code: 'the form turns a message that names LoginResponse or missing at path (a session answer the app could not decode) into Invalid username or password, a refusal the node never made (LoginScreen.kt:776-780)'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/LoginScreen.kt
  open_while: 'errorMessage\.contains\("missing at path", ignoreCase = true\) ->\s*localizedString\("mobile\.login_error_invalid_credentials"\)'
- id: refusal-line-rewritten
  card: 'a refusal, a sign-in not linked to the owner, a held sign-in and a reset that left a node running are each drawn whole, as the sentence their id names in the person''s language (`refusal`, `not_linked`, `reset_failed`)'
  code: 'the chooser''s and the form''s error lines rewrite what they are given (LoginScreen.kt:367-381, :776-785). A sentence over 100 characters is cut mid-word: in English mobile.signin_not_linked_to_owner ends at rather than signed in and auth.login.ambiguous_name at would be a gu, each losing its way out, and the same sentences are cut in most of the 29 bundles. A sentence that holds connect, timeout or cancel becomes a stock one: in French auth.oauth.no_local_identity, auth.oauth.native_token_invalid, mobile.signin_not_linked_to_owner and auth.login.ambiguous_name read as Cannot connect to server'
  issue: 'CIRISClient#723'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/LoginScreen.kt
  open_while: 'else -> errorMessage\.take\(100\)|errorMessage\.contains\("connect", ignoreCase = true\)|errorMessage\.contains\("cancel", ignoreCase = true\)'
- id: failed-signin-not-reread
  card: 'after a sign-in with no answer the screen asks the node again who owns it, so the owner line says what the node says now, and goes when the node is not there'
  code: 'the owner hint is asked once, when the screen is drawn (LaunchedEffect(Unit), CIRISApp.kt:5220-5240), and a failed sign-in asks nothing'
  issue: 'CIRISClient#723'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 'LaunchedEffect\(Unit\) \{\s*(?://[^\n]*\n\s*)*runCatching \{ apiClient\.getOwnerHint\(nodeRoutes\.value\) \}'
- id: native-exchange-not-pending
  card: 'a provider sign-in is pending from the press until the node has answered and the session is in: only its progress is drawn'
  code: 'on Android and an iPhone isLoginLoading goes false when the provider''s sheet returns, before the token reaches the node (CIRISApp.kt:5264-5265): the setup check, the exchange and the wait for the assistant run under a live chooser, and their status lines are set but not drawn'
  issue: 'CIRISClient#723'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 'Got result from native sign-in: \$\{result::class\.simpleName\}"\)\s*isLoginLoading = false'
- id: unanswered-setup-check-opens-wizard
  card: 'a provider sign-in on a device that has been set up is sent to the node; a setup question the node did not answer decides nothing, and the sign-in says that no answer came'
  code: 'after the provider''s sheet returns the app asks whether setup is done (checkFirstRunStatus, null when the node does not answer) and opens the setup wizard with the sign-in for anything but false (CIRISApp.kt:5276-5279, :5427-5443), so an owner signing in to their own device while the node is slow is sent to the wizard'
  issue: 'CIRISClient#723'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 'val setupRequired = checkFirstRunStatus\((?:(?!setupRequired == null|setupRequired == true|setupRequired != false|setupRequired \?:)[\s\S])*?\} else \{\s*// Setup needed - go through wizard'
- id: choose-other-drops-sign-in
  card: 'the card''s first way out runs the provider''s sign-in again with its account chooser open, and its outcome is a sign-in''s (`other_account`)'
  code: 'onChooseDifferentAccount clears the card and opens the chooser, then keeps nothing of a sign-in that succeeded (its comment says the person runs the ordinary flow next time) and draws a failure in English; on a computer, with no native sign-in, it clears the card and does nothing else (CIRISApp.kt:5724-5759)'
  issue: 'CIRISClient#723'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 'if \(result is NativeSignInResult\.Error\) \{\s*loginErrorMessage = "Sign-in failed: \$\{result\.message\}"'
- id: browser-held-as-invalid-link
  card: 'a computer''s browser sign-in that the node keeps until the device has an owner is said as kept (mobile.signin_held_until_owner), as a phone''s is (section 3)'
  code: 'BrowserSignInResult.Held is drawn as mobile.auth_oauth_intent_invalid, That sign-in link was not valid (CIRISApp.kt:5531-5533)'
  issue: 'CIRISClient#723'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 'is BrowserSignInResult\.Held -> \{\s*loginErrorMessage = LocalizationHelper\.getString\("mobile\.auth_oauth_intent_invalid"\)'
- id: create-id-returns-past-login
  card: 'Create opens the catch-up (CSD-086), which interrupts and does not relocate: its Back and its Done come back to this screen (whether Login offers Create at all is open, section 5)'
  code: 'onCreateFederationIdentity sets addFederationIdReturnScreen = homeTarget() (CIRISApp.kt:6027-6029), so Back and Done take a person who is not signed in past Login to Chats; and the catch-up''s upgrade is owner-gated (POST /v1/self/upgrade-owner, require_owner, CIRISServer 0.7.5 src/claim_remote.rs:1168), so opened from this screen, which holds no session, it can only be refused'
  issue: 'CIRISClient#723'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 'configured node — fed-ID catch-up"\)\s*\n\s*addFederationIdReturnScreen = homeTarget\(\)'
- id: marketing-checkbox-unsent
  card: 'the screen asks for no choice it does not keep: the model draws no product-updates checkbox, because nothing on this tree keeps or sends the answer (an open question, section 5)'
  code: 'Send me product updates and announcements is drawn under the buttons and ticks, and its value is a remember nothing reads: no route is sent and nothing is stored (LoginScreen.kt:139, :551-572)'
  issue: 'CIRISClient#723'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/LoginScreen.kt
  open_while: 'var marketingOptIn by remember'
- id: privacy-link-opens-nothing
  card: 'View Privacy Policy opens the privacy policy in the browser, and the screen stays (`privacy`)'
  code: 'no caller passes onPrivacyPolicy, so the link runs its default, which logs that it is opening https://ciris.ai/privacy and opens nothing (LoginScreen.kt:80-82)'
  issue: 'CIRISClient#723'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_until: 'onPrivacyPolicy\s*='
- id: english-on-screen
  card: 'every sentence this screen draws is in the person''s language'
  code: 'the Login arm sets English directly: progress (Running in limited mode (no LLM), Connecting to backend..., Limited mode - configure LLM; CIRISApp.kt:5346, :5366, :5373, :5679, :5699, :5706)'
  issue: 'CIRISClient#723'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_while: 'loginStatusMessage = "[A-Z]'
- id: setup-banner-never-clears
  card: 'the after-setup sentence is drawn on the visit a finished setup opened, and on no later one'
  code: 'justCompletedSetup and setupNoticeKey are set when setup finishes (CIRISApp.kt:2116, :6133) and never set back, so the sentence is drawn on every later visit of Login in that run, after a sign-out included'
  issue: 'CIRISClient#701'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt
  open_until: '\A(?=[\s\S]*justCompletedSetup = false)(?=[\s\S]*setupNoticeKey = null)'
- id: outcome-lines-untagged
  card: 'each line this card names is drawn under its name: txt_login_signing_in, txt_login_waiting, txt_login_no_answer, txt_login_not_linked, txt_login_reset_failed, the reason under Login (btn_login_submit__reason) and the reset confirmation (sheet_login_reset)'
  code: 'the line under Login carries no tag, the reset dialog (EraseEverythingDialog) carries no tag of its own (its title, its text and its two buttons do), and no answer, not linked and a reset that did not complete are drawn through the one error line, txt_oauth_error over the buttons and txt_login_refusal over the form: the screen is handed one sentence and not which outcome it is'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/LoginScreen.kt
  open_until: '\A(?=[\s\S]*txt_login_no_answer)(?=[\s\S]*txt_login_signing_in)(?=[\s\S]*txt_login_waiting)(?=[\s\S]*txt_login_not_linked)(?=[\s\S]*txt_login_reset_failed)(?=[\s\S]*btn_login_submit__reason)(?=[\s\S]*"sheet_login_reset")'
- id: owner-line-words
  card: 'the owner line names who owns this device (the owner''s name and masked email)'
  code: 'mobile.login_owner_hint reads Last signed in: {owner}, which says who used the device last; the node''s hint is the earliest owner certificate, not the last sign-in (CIRISServer 0.7.5 src/auth/session.rs:1273)'
  issue: 'CIRISClient#723'
  where: client/shared/src/desktopMain/resources/localization/en.json
  open_while: '"login_owner_hint": "Last signed in'
- id: signin-link-settings
  card: 'once signed in as the owner, Settings lists the sign-ins that reach the owner and adds or removes one (an account may have several, Eric 2026-12-13)'
  code: 'no Settings control: the server has no route that lists or removes a linked sign-in (CIRISServer#1064); a sign-in is linked only at setup (CSD-147 `run_link`). A client and server gap, host-local, not owed by the model (CIRISConstitution, 2026-12-13)'
  issue: 'CIRISClient#739'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/SettingsScreen.kt
  open_until: 'btn_settings_link_signin'
- id: desktop-session-not-in-keychain
  card: 'a session a computer opens without asking is kept where other users of the computer cannot read it: the OS keychain (macOS Keychain, Windows Credential Manager, Secret Service on Linux)'
  code: 'it is kept in java.util.prefs under the user''s account, offered only when the account''s permissions shut the store to other accounts (sessionStoreIsPrivate); an administrator, or anyone holding a copy of the account''s files, can read it'
  issue: 'CIRISClient#723'
  where: client/shared/src/desktopMain/kotlin/ai/ciris/mobile/shared/platform/SecureStorage.desktop.kt
  open_while: 'Preferences\.userNodeForPackage'
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| owner hint | `GET /v1/auth/owner-hint` | CIRISServer 0.7.5 (`src/auth/session.rs:1273`, route `:1328`) | live — `getOwnerHint` (`CIRISApiClient.kt:9294`), asked when the screen is drawn (`CIRISApp.kt:5220-5240`). 200 `{owner_hint: null \| {masked_email, first_name, auth_type, oauth_provider}}` from the earliest owner certificate; 503 when the store cannot be read: `auth.owner_hint.store_unavailable` from 0.7.7, `{error}` with no reason id before (CIRISServer#1063). The client reads a refusal and no answer as null, the same as a node that names nobody (§2.2 `owner-unsent-drawn-blank`) |
| sign in | `POST /v1/auth/login` | CIRISServer 0.7.5 (`src/auth/session.rs:939`, route `:1324`); CIRISAgent 3.0.13 forwards `/v1/auth/*` to the node (`routes/auth_proxy.py`) | live — refusals `auth.login.{invalid_credentials, ambiguous_name, store_unavailable, account_inactive, no_password_set}`, all in en.json; a body the node cannot read is 400 `{error}` with no id (`:942`). `login` (`CIRISApiClient.kt:9254`) throws the node's refusal typed (`NodeRefusal`), drawn from its id (`loginRefusalText`, `CIRISApp.kt:7690`), with no look at the status, so a 503 with an id is drawn as a refusal and a 400 with none as the node's English (§2.2 `failed-signin-not-said`) |
| Google / Apple handoff | platform OAuth + the node's OAuth routes (`src/auth/oauth.rs`, `src/auth/oauth_link.rs`) | CIRISServer | live — the concrete legs are the rows below |
| which providers to offer (drives `txt_google_unavailable`) | `GET /v1/auth/oauth/providers` | CIRISServer 0.7.5 `src/auth/oauth.rs:3786-3789` (handler `:1877`) | **live** — `getOAuthProviders` (`CIRISApiClient.kt:3977`), asked when the screen is drawn (`CIRISApp.kt:5196-5207`). Every failure reads as an empty list, so a node that did not answer greys the button (§2.2 `providers-failed-as-not-offered`) |
| configure a provider | `POST /v1/auth/oauth/providers` | CIRISServer 0.7.5 `src/auth/oauth.rs:3788` (handler `configure_provider`, `:1957`) | live, **not called** — operator configuration, not a sign-in act; no card owns it |
| desktop: open the browser leg | `GET /v1/auth/oauth/{provider}/login?app_nonce=…` | CIRISServer 0.7.5 `src/auth/oauth.rs:3790-3793` (handler `:2002`; callback `:3794-3797`, handler `:2301`) | **live** — the client builds the URL (`oauthBrowserLoginUrl`, `CIRISApiClient.kt:3914`) and hands it to the system browser; the callback is the provider's, never ours. A refusal at this door (an unknown provider, or one with no usable client id: `browser_refusal`, `:2011-2018`, `:2066-2073`) is a page in the browser. From 0.7.7 it is also parked for the nonce as `{status: "failed", reason_id}`, so the app's wait ends at once with the real reason (CIRISServer#1062); before, the wait ended as "your browser never reached the sign-in page" though it did |
| desktop: collect the session | `GET /v1/auth/oauth/handoff?app_nonce=…&allow_unbound=…` | CIRISServer 0.7.5 `src/auth/oauth.rs:3837` (handler `:3285`) — **LOOPBACK-ONLY**, a layer not a comment (`:3838`) | **live** — `CIRISApiClient.pollOAuthHandoff` (`:3872`), polled by `collectBrowserSignIn` (`auth/BrowserSignIn.kt:79`) for about three minutes; 204 = pending. The whole desktop login rests on this row. The node parks a FAILED flow as a **200** `{status: "failed", reason_id, …}` and hands it over once; `OAuthHandoffPoll.classify` branches on `status`, so the person sees the real reason, never a later 410 `auth.oauth.flow_expired` (`OAuthHandoffPollTest`). The node answers 204 for a nonce it has not seen for 120 s from its first poll (`UNSEEN_NONCE_GRACE`, `:445`; CIRISServer#868) and then `410 {status: "unknown", reason_id: "auth.oauth.flow_unknown"}`, which ends the sign-in as `BrowserNeverArrived` at once (`auth.browser_signin.never_arrived`). Until the node has answered 204 for this nonce, a 410 `{status: "expired"}` means not yet, for up to ~60 s: the node learns the nonce only when the browser loads `/login`, and a cold browser start outlasts one poll (CIRISClient#284). After a 204 an expiry stops at once. An unreadable answer keeps waiting without counting as a 204 (`OAuthHandoffPoll.Unclear`). A flow parked as failed stops at once. Every poll is logged at INFO. If no browser accepts the URL (`openUrlInBrowser` returns false; desktop falls back to `xdg-open`/`open`), the screen shows the address (`auth.browser_signin.no_browser`) and keeps polling. There is no `handoff/begin` route, and none is planned |
| Android: native Google token exchange | `POST /v1/auth/native/google` | CIRISServer 0.7.5 `src/auth/oauth.rs:3819` (handler `:3407`, then `native_login` `:2589`) | **live** — `googleAuth` (`CIRISApiClient.kt:9339`), and `AuthManager.android.kt:226`; a refusal's id is not read (§2.2 `provider-refusal-reason-dropped`) |
| iOS: native Apple token exchange | `POST /v1/auth/native/apple` | CIRISServer 0.7.5 `src/auth/oauth.rs:3820` (handler `:3414`, then `native_login`) | **live** — `appleAuth` (`CIRISApiClient.kt:9413`, the post at `:9437`), and `AuthManager.ios.kt:138`; a refusal is thrown as its status alone, its id unread (§2.2 `provider-refusal-reason-dropped`) |
| **what signing in would do, right now** | `GET /v1/auth/signin-state` | CIRISServer 0.7.5 `src/auth/oauth.rs:3828` (handler `:3069`, CIRISServer#439); unauthenticated | **read** (CIRISClient#110) — `getSigninState` (`CIRISApiClient.kt:3899`), asked when the screen is drawn (`CIRISApp.kt:5193-5195`), drawn as `txt_login_signin_outcome`. It answers `claimed`, `managed`, `web_signin`, `web_hold`, `callback_base`, `exchange_query_key`, `providers`, `session_delivery`, `caller_is_loopback`, `owner_signin` (§4.2 reads `owner_signin.remember`) and `new_identity.{outcome, reason_id, remedy}`, from the same predicates the sign-in gates on; this screen draws `new_identity.outcome`. A node that does not answer yields null, and the screen says nothing rather than guess. The `refused` remedy names two ways out (sign in as the owner, or a node of one's own, `:3113-3121`) and not the link by email that the browser's next step offers (`BROWSER_NEXT_STEP`, `:2979`); the app draws its own sentence for either (`preAttemptLineKey`) |
| is an identity key on record (drives `btn_federation_create`) | `GET /v1/setup/owned-nodes`, then `GET /v1/federation/self-key-record` | CIRISServer 0.7.5 `src/auth/bootstrap.rs:1867` (handler `:1753`, loopback only); `src/federation_admin.rs:987` (handler `:151`, 404 `federation.self_key_record_not_held`) | live — `probeFederationIdentity` (`api/NodeReprobe.kt:78-100`), asked from the app's start until one answers (`CIRISApp.kt:683`) and again on Login while unanswered (`:1429`); the self-key-record leg is not called by this screen's code, the app's start calls it. Also `probeNodeOwnership` (`CIRISApp.kt:7040`), the decisive half of the first-run check after a native sign-in: an owner binding means claimed, skip the wizard |
| link an OAuth identity onto the owner's existing certificate | `POST /v1/self/oauth-link` | CIRISServer 0.7.5 `src/auth/oauth_link.rs:49` (ROUTE), registered `:465` | live, **not called** here — two client methods post it, `preprovisionOAuthEmail` (`CIRISApiClient.kt:1273`, called only by `NodeRoutesTableTest`) and `linkOAuthIdentity` (`:4128`, no caller). A sign-in is linked to the owner at setup (CSD-147 `run_link`) |
| sign in AS a federation identity | `POST /v1/self/login` | CIRISServer 0.7.5 `src/auth/self_login.rs:158` (handler `:85`) | live, **not called, and the client's shape is wrong** — the server takes an x-ciris hybrid-SIGNED body `{identity_key_id, app, agent, bilateral_pair_id, delegation_scope?}` (`:75-81`) and answers partnership/delegation ids (no access token); `selfLogin`'s `SelfLoginRequest` (`models/federation/SelfLogin.kt:36`) sends an unsigned `{identity_key_id, occurrences[], hardware_attestation}`. Consistent with "there is deliberately no federation sign-in option" (§2, CIRISClient#23): the method is dead and should be deleted with its model, not wired |
| a web page redeems `?ciris_code=` | `POST /v1/auth/oauth/exchange` | CIRISServer 0.7.5 `src/auth/oauth.rs:3824-3827` (handler `:3191`) | live, not a KMP leg, not called — browser-only, deliberately not loopback-gated |
| **post-login redirect: a contract the client must meet** | `GET /v1/auth/oauth/{provider}/login?redirect_uri=…&app_nonce=…` | CIRISServer 0.7.5 `src/auth/oauth.rs:2121-2134` (`redirect_refusal`, `:2209`; CIRISServer#672) | **live, and met by omission** — the redirect is parsed, and only a **same-origin path** (`/…`, not `//…` or `/\…`) or an **exact loopback host** over `http(s)` is accepted; anything else is refused `auth.oauth.unsafe_redirect` (a browser refusal page). The desktop browser flow sends only `app_nonce` (`oauthBrowserLoginUrl`, `CIRISApiClient.kt:3914-3918`), so the node's default `/` applies; Android and iOS sign in natively and do not use this route; the web build sends no `redirect_uri` (no match in `wasmJsMain`). **The rule for any future caller:** send a path, or `http://localhost:<port>/…` for a loopback listener; never an `https://` URL of another host, and never an app-scheme URL unless the server posts an allow-list for one |
| is this a first run | `GET /v1/setup/status` | CIRISServer 0.7.5 `src/auth/bootstrap.rs:1866` (handler `:1776`, loopback only); CIRISAgent `routes/setup/status.py:46` | live, with CIRISAgent#1195 open — `checkFirstRunStatus` (`CIRISApp.kt:6779`) at launch and again after a provider's sheet returns, where no answer opens the wizard (§2.2 `unanswered-setup-check-opens-wizard`) |
| is the agent ready / degraded | `GET /v1/system/health` | CIRISAgent (the agent's health; `getSystemHealth`, `getSystemStatus`), and the NODE's own (`getNodeHealth`, CIRISServer 0.7.5 `src/health.rs:614`) | live — after a sign-in on an agent build, the degraded-mode check and the WORK-state wait; on Erase everything, whether an attached node is still answering (`answersAt`: any HTTP answer counts as running) |
| **Erase everything: stop the attached local backend before its files are deleted** | `POST /v1/system/local-shutdown` | CIRISServer 0.7.5 `src/local_shutdown.rs:29` (loopback only and direct, `:32-39`; 202 `{state: "stopping"}`, 403 `system.not_a_personal_node` on a server); CIRISAgent `routes/system/shutdown.py:169` (**localhost-only**, no auth; 409/503 = retry later) | **live** — desktop Reset, for Erase everything from the Login footer, and for both acts of Data (CSD-039 section 1.1). Only when this app is ATTACHED (it did not launch the backend), only to loopback URLs (`isLoopbackUrl`), then waits up to 30 s for nothing to answer before `wipeLocalData` (`stopAttachedBackend`, `AttachedBackendStopTest`). Before this, Windows Reset failed whenever the live backend held a handle in `data\` (CIRISAgent five-platform runs 44006352958 and 44127415181, ciris-server 0.5.249). A backend that still answers after 30 s keeps the existing "restart it to finish" message (`mobile.login_erase_all_still_running`) |
| **stay signed in** | `POST /v1/auth/remember` (Bearer), `POST /v1/auth/remember/session {remember_token}`, `POST /v1/auth/remember/forget`; gated on `GET /v1/auth/signin-state` `owner_signin.remember` | CIRISServer 0.7.5 `src/auth/remember.rs:278-280` (CIRISServer#992) — loopback only (403 `auth.loopback_only` over the network, `:84-85`) | live, not called by this screen's code — the launch, the session gate and sign-out call them (§4.2, CSD-080). Client built (CIRISClient#436), proven against fakes only |
| a native sign-in before the node has an owner | `POST /v1/auth/native/{provider}` answers 200 HELD (`held: true, hold, …`, no `access_token`); a hold applied, or a sign-in over the network, before an owner exists is 409 `auth.oauth.owner_pending` | CIRISServer 0.7.5 `src/auth/oauth.rs:2645` (`owner_pending_held`, `:2653`; 409 at `:3503`) | live; not met here, since a device with no owner opens the wizard (CIRISClient#384). The client reads a held native answer as `mobile.signin_held_until_owner` (`heldInsteadOfSession`, `auth/OwnerLink.kt:113`), and a computer's held browser sign-in as an invalid link (§2.2 `browser-held-as-invalid-link`) |
| keep a session alive | `POST /v1/auth/refresh` | CIRISServer 0.7.5 `src/auth/session.rs:1163` (route `:1327`), node only (the agent proxies it) — needs an authentic, unrevoked `sess:` bearer; mints a new one | live, not called by this screen's code — `refreshSession` (`CIRISApiClient.kt:7774`) through `SessionRenewal` (`CIRISApp.kt:733`); CSD-080 §3 owns the renewal |
| is a halt in force on this device, for the confirm of Erase everything | `GET /v1/accord/halt-status` (no session) | CIRISServer | called when the confirm opens (`getAccordHaltStatus`, this device's own node). `halted: true` adds `mobile.constitutional_halt_active` to the confirm; no answer, `false` or `null` adds nothing, and the records are kept whatever it says |
| Erase everything (CSD-039 section 1.1) | `wipeLocalData`, on this device, no route | CIRISClient | live (CIRISClient#55/#56/#61 closed); both doors ask first |

**What Login does NOT own: the two hand-offs.** Signing in ends by handing the
person to another card. The signed-in bootstrap (history, credits, audit,
capacity, the reasoning stream, verify status, adapters, and the
wizard's identity mint/associate/inspect) is not Login's: the arm calls two
named hand-offs, `handOffToInteract(...)` (the chat poll, balance and adapter
list the signed-in session starts) and `handOffToSetup(...)` (the sign-in's
identity, handed to the wizard), and `packaging/check_csd_routes.py` charges
what a `handOffTo<Screen>` reaches to `Screen.<Screen>`, whose CSD cites it
(CSD-010, CSD-082/083). A hand-off naming no screen charges back to the caller,
so the name moves a route and can never hide one (`--self-test`).
`LoginScreen.kt` and `SetupScreen.kt` each declare a file-private
`FederationIdentitySection`, and the closure follows Login's, not the
wizard's. Login's own routes are the rows above.

**The OAuth redirect rule (CIRISServer#672, served on 0.7.5) does not touch this
card.** The node accepts only a same-origin path or an exact loopback host and
refuses anything else `auth.oauth.unsafe_redirect`; no source set sends a
`redirect_uri`, the browser leg is `…/login?app_nonce=…` and the node's default
`/` applies. `OAuthRedirectContractTest` pins that.

Routes read in CIRISServer 0.7.5 (`Cargo.toml` `version = "0.7.5"`), where every
one of them is served, and in CIRISAgent 3.0.13; the client's lines are this
tree's. Read, not observed: no row above was driven on a node for this card
(§5).

**The owner hint may name nobody** (an owner certificate with neither a name nor
an email, or none): the recovery card still renders, falling back to a generic
body (`mobile.login_wrong_account_body_generic`), because the person needs the
two ways out whether or not the node can name its owner.

## 4. Flow (how)

Land on Login on an owned node.

```yaml
expect:
  state: populated
  visible: [btn_local_login, btn_server_status]
```

Reveal the local form and sign in — the sequence `session_fixture.log_in` drives
(`testing/gate/session_fixture.py:31`): click `btn_local_login`, type into
`input_username` and `input_password`, click `btn_login_submit`.

```yaml
expect:
  visible: [input_username, input_password, btn_login_submit, btn_login_back]
```

Sign in with a provider account that is not the owner.

```yaml
expect:
  state: error
  visible: [card_observer_blocked, btn_choose_different_account, btn_reset_setup]
```

This step cannot pass today: the card is drawn for a refused provider sign-in
only, and the code never draws it (§2.2 `wrong-account-card-unreachable`); a
provider sign-in is also out of the runner's reach (§5). A password that is not
the owner's draws the refusal line and the owner line, not the card.

*Cannot yet assert:* that the refusal was stated BEFORE the attempt. On an owned
personal node `GET /v1/auth/signin-state` already answers
`new_identity.outcome: refused` with `auth.oauth.no_local_identity`; the step
that belongs in front of this one is "land on Login, see
`txt_login_signin_outcome` say a new account will be refused". The card reads
the route; the step is not in the flow yet because it needs an owned node
with a provider configured.

Arrive here straight from a completed wizard.

```yaml
expect:
  visible: [banner_setup_complete_relogin, txt_owner_hint]
```

### 4.1 Sign in once on a computer (CIRISClient#407)

**Settled here, for the card.** A computer whose node is on it (the app's own
node, a loopback URL) is a phone with a local node: "Require sign-in every
time" is off by default on a new install, on for an install from before #407,
and turning it off takes one sign-in. A computer pointed at a node on another
machine stays fixed on (`REMOTE_NODE`); web stays fixed. Hosted AI still asks
for the provider's sign-in when its credential is stale (#389): opening the app
without asking opens the node session, not the provider's.

**Where the kept session lives at rest.** `SecureStorage` on desktop is
`java.util.prefs` under the user's own account: `HKEY_CURRENT_USER` on Windows,
`~/Library/Preferences` on macOS, `~/.java/.userPrefs` on Linux (which the JDK
creates 0700). Its AES layer is keyed by the user and OS names and protects
nothing by itself; the privacy is the account's permissions. So sign-in once is
offered only when `sessionStoreIsPrivate()` finds a directory between the store
and home shut to group and others (always on Windows); otherwise the row is
fixed on with "Another account on this computer could read a kept sign-in"
(`SignInLockFixedReason.DESKTOP`). Tests: `SignInOnceTest` (the computer cases),
`SessionStorePrivacyTest`. It is not the OS keychain, which the codebase has no
binding for: declared in §2.2 (`desktop-session-not-in-keychain`).

**One slot per CIRIS home (CIRISClient#413).** The store is a child node of the
user-wide one, named from the canonical path of the install's home (`CIRIS_HOME`,
else `~/ciris`): `home-<16 hex of its sha256>`. Two apps on one account, each with
its own home, therefore keep two sessions, and one signing in or out does not
change the other. The user-wide node itself, where every build before this kept
its values, is read once and only by the default home (`~/ciris`), which takes its
keys over so that an existing person is not signed out by the move; the old keys
are then removed, and no other home ever reads them. Erase everything, on this screen, removes
its own node (and, for the default home, what is left on the user-wide one), never
another home's. `SecureStorageScopeTest`.

### 4.2 Stay signed in, and a sign-in that is not the owner's (CIRISClient#436)

**Settled by Eric through CIRISServer (2026-12-13):** no "sign in with this device's key". Whatever
sign-in was chosen (local, Google, Apple) reaches the owner (CSD-147 §2.1.1 links it at the join and
the claim), and the computer does not ask for a sign-in every time.

* **After any session** the app holds (the claim's, the add-device session, a password, a provider
  sign-in that reached the owner, a renewal, a resume) it asks `POST /v1/auth/remember` once and keeps
  the 90-day token in `SecureStorage` (per CIRIS home on a computer, #413). A kept token younger than
  30 days is not replaced; an older one is, and the old one is forgotten at the node.
* **The launch order** (`StaySignedIn.launchSession`): the stored session; when it is missing, or the
  node refuses it (`GET /v1/auth/me` 401), `POST /v1/auth/remember/session`, whose NEW token is kept
  at once (the old one is spent) and whose session is adopted; only then the sign-in screen. A 401
  `auth.remember.unknown` or `auth.remember.account_inactive` clears the token. No answer keeps it. A
  session the node refused still goes down the old path (the provider's silent renewal, the phone's
  sheet): the remember token adds a way in and removes none.
* **While the app runs** (CIRISClient#443) the same exchange answers a session that has ended. When the
  node answers 401 to a request that carried the session the app holds, the API client calls
  `StaySignedIn.launchSession` (the launch's own call, so every rule in this section is its rule) once:
  the session is put to the node (`GET /v1/auth/me`), and only when the node refuses it is the remember
  token traded; the session it brings is adopted, the new remember token is kept, and that request is
  sent again once. A 401 on a session the node holds live is the route's own and trades nothing.
  Requests refused at the same moment wait on the one exchange and are each sent again once with its
  session; none starts a second exchange. Whatever the second send answers is the answer, and a session
  an exchange has just brought is not traded again when the node refuses it: there is no loop. A 401
  `auth.remember.unknown` or `auth.remember.account_inactive` on the exchange clears the token, the
  request's own 401 stands, and the session's ordinary 401 path shows the sign-in (the phone's sheet,
  Login elsewhere), as at launch. With no token kept, or where the node does not offer
  `owner_signin.remember`, the 401 reaches the screen as before. The auth routes (`/v1/auth/*`) and
  requests to any other node are never retried. One place: `SessionRetry` on every HttpClient
  `CIRISApiClient` makes, and `SessionGate` (CSD-080 §3 for the renewal it also settles).
* **Sign-out** forgets it (`POST /v1/auth/remember/forget`) and clears it before the session goes.
* **Only where the person signs in once** (`SignInLockState.signInOnce`), and only to a loopback node:
  "Require sign-in every time" means what it says, and a computer whose store another account could
  read keeps no 90-day token. A node whose `signin-state` has no `owner_signin` (an older node), or
  says false, is never asked; nothing the person sees changes. Never a version string.
* **A provider sign-in never silently replaces the owner's session** (`providerSignInVerdict`): an
  Observer session on a claimed node while this device keeps the owner's session or remember token is
  not stored, and `txt_oauth_error` says it is not linked to the owner. Nodes with CIRISServer#992
  answer the owner directly once the provider is linked; this is the guard for the ones before.

**Host-local, outside the model (CIRISConstitution, 2026-12-13).** The remember token, the held
first-run sign-in and the sign-ins linked to the owner are state on this host that no peer sees and no
row carries, so CIRISConstitution's model has no state for them and owes none: nothing here is a gap
against the model. Its only touch point is the existing `node.claim` unclaimed → claimed: a held
sign-in is host state while the node is `unclaimed`, written onto the owner at the owner binding that
makes it `claimed`; no new state.

Tests: `StaySignedInTest`, `SessionGateTest`, `SessionRecoveryTest` (fakes only: an in-process node, never a
real one; the dial step that expires a session on a running app is still owed, CIRISClient#443). The two gaps this section owns are in §2.2
(`signin-link-settings`, `desktop-session-not-in-keychain`).

## 5. QA plan

Spec complete and flow written (`testing/flows/drafts/csd-081-login.yaml`, floor `>=0.5.224`); it becomes `testable` when it runs on the matrix. **It stays in `drafts/`:** `Screen.Login` is flow-only — `nav_map` derives no hop to it, so the runner only waits for it after sign-in lands on the app's home, and the flow would be `cannot-start` (red) on every leg. The runner signs in before any flow, so Login is gone by then; promoting it needs `--no-sign-in` or a sign-out step of its own.

**Platforms.** All five. `btn_local_login` / `input_username` / `input_password`
/ `btn_login_submit` are exactly the tags CIRISAgent's five-platform gate sends
to this screen, and `session_fixture` cannot establish a session without them.
`input_username` and `input_password` declare their sinks at
`LoginScreen.kt:745`, so both are drivable by construction. `btn_login_back` is
registered with `testable` alone (`LoginScreen.kt:883`), so `/click` cannot press
it; a flow that needs Back owes it `testableClickable`.

**The redirect contract (CIRISServer#672).** A `commonTest` pins
`oauthBrowserLoginUrl`: its query carries either no `redirect_uri`, or one that
is a same-origin path or an exact loopback host. It must be shown red first by
planting an `https://` redirect. That is the one part of the OAuth round trip
the client controls, so it is tested here even though the round trip is not.

**Not tested here.** The OAuth round trip (the browser handoff leaves the app —
`btn_google_signin` / `btn_apple_signin` can be pressed, and nothing after that
is drivable); the confirmation of Erase everything (`btn_login_reset_device` →
`btn_reset_device_confirm`) is destructive and is not run on a developer
install; the language selector; the privacy-policy link.

**One tag to watch.** `input_username` used to exist on this screen and on the
setup wizard, and a gate that waited for it matched the wizard's field. On this
tree only `LoginScreen.kt` names it: the old wizard's tags went with the
first-run rebuild (`testing/gate/session_fixture.py`, its docstring), and no
other Kotlin file draws it (read, not run). A flow that starts here still
asserts the screen (`/screen` answers `Login`), not the tag alone.

**Observed or read.** Every state in §2.1 and every row in §3 is read from
source (this tree, CIRISServer 0.7.5, CIRISAgent 3.0.13); none was observed on
a node for this card. The tags `session_fixture.log_in` drives (above) are the
only part a run presses, on every run that signs in; no run drives a state of
§2.1.

**Open questions, with who decides.**
* Should the screen say that the node did not answer before anyone tries? A
  failed read is drawn here as an absence (no owner line, no line about a new
  account) and the only sentence is the backend banner's. The owner
  (CIRISClient) decides.
* Should a computer's browser sign-in carry a Stop (CSD5 L13 allows one)? It
  waits about three minutes with nothing to press. The owner (CIRISClient)
  decides.
* Is the recovery card drawn for `auth.oauth.no_local_identity` alone (this
  card's ruling) or for every refused provider sign-in (what the model can
  draw)? And can the standard tell two refusals of one write apart, as
  `answers:` tells two answers apart? The first is this card's ruling, for the
  owner (CIRISClient) to overrule; CIRISConstitution decides the second.
* `after_setup` is a `takes:` local on a card that no chain cites: is `takes:`
  meant for an input set before the screen is drawn, outside a chain? The CSD/5
  standard's owner (CIRISConstitution) decides.
* Should Login offer product updates at all, and where would the choice go
  (`marketing-checkbox-unsent`)? The owner (CIRISClient) decides.
* The browser door's refusals: closed by 0.7.7 (CIRISServer#1062, §3). On an
  older node the app still says the browser never arrived.
* Should Login offer Create at all? The catch-up it opens (CSD-086) upgrades
  the owner on the owner's session, which Login by definition does not hold,
  and the catch-up that follows a sign-in (CSD-086, entry 2) offers the same
  upgrade once the owner is in (`create-id-returns-past-login`). The owner
  (CIRISClient) decides.
