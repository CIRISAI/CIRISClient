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
showing (`showSidebar`, `CIRISApp.kt:2741`). CSD-080 §2 records why `flow_only:` is a
checked key rather than a spelling convention.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: "ownership:{relation}:{target_kind}:{version}"
    bind: {relation: responsible_party, target_kind: node, version: v1}
    use: display-only
    type: string
    example: "Eric (eri***@gmail.com)"
    renders: "the owner line above the sign-in buttons: name and masked email, or either alone. A node that answered and names nobody, or names an owner whose certificate carries neither, is said, never left blank (csd:states `empty`)"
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
    renders: "when false the provider button is greyed AND explained — 'Sign-in with Google isn't available on this install.' A dead control with no sentence was the defect. False only when the node answered and does not offer the provider: a read that failed is not a no"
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
    renders: "the refusal, from the node's reason id in the person's language and whole (the node's own words when this app has no sentence for that id), never replaced by a generic one (CIRISClient#70); an answer with no reason id, and a sign-in with no answer, are said as no answer, never as a refusal (section 2.1 `no_answer`)"
    tag: txt_login_refusal
  - ceg: x_private:signin_not_linked
    use: display-only
    type: bool
    example: true
    renders: "a provider sign-in that reached an Observer on a claimed node while this device keeps the owner's session or remember token: not stored, and one line instead, 'That sign-in is not linked to the owner of this device, so you stay signed out rather than signed in as someone else. Sign in the way you did when you set this device up.' (`mobile.signin_not_linked_to_owner`, CIRISClient#436); the owner's session is never replaced"
    tag: txt_login_not_linked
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
    renders: "absent entirely once the device HAS one. When it is null: 'This device has no federation identity' plus Create — which routes to the catch-up screen on a configured node, never back through the wizard. The catch-up interrupts and comes back here (CSD-086), and its upgrade needs the owner's session, which this screen does not hold (whether Login offers Create at all is open, section 5)"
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
empty:     {tag: txt_owner_hint, renders: "the node answered and names no owner, or one whose certificate carries neither a name nor an email: the owner line says the node did not name one, never blank"}
loading:   {tag: txt_login_signing_in, renders: "a sign-in in flight: only its progress is drawn (Logging in..., then the wait for the assistant; Signing in with Google...; on a computer, finish in the browser), and NO error sentence"}
error:     {tag: txt_login_refusal, renders: "the node's refusal in the person's language; and card_observer_blocked for the one refusal that has a remedy — wrong account on an owned node"}
```

`empty` is a sentence of its own ("This device doesn't say who owns it.",
`mobile.login_owner_unnamed`): nothing composed and nothing said look identical
from outside, which is the shape `screen_startup` exists to prevent. The line is
absent only while the node has not answered. A device with no owner never meets
this screen: it opens the wizard (CIRISClient#384).

### 2.1 The screen as a function of its inputs (CSD/5)

**Read from source, not observed.** Everything in this section is read from
`ui/screens/LoginScreen.kt`, the Login arm of `CIRISApp.kt` (`Screen.Login`) and
the API client on this tree, and from CIRISServer 0.7.5 (`src/auth/session.rs`,
`src/auth/oauth.rs`, `src/auth/bootstrap.rs`, `src/federation_admin.rs`,
`src/local_shutdown.rs`), where every route in §3 is served. Nothing here was
observed on a node: the flow is still a draft (§5). Line numbers are the tree's
as of 2026-12-21; `CIRISApp.kt` moves under other work, and the symbol named
beside each number is the anchor. A sign-in is `LoginSignIn` (`auth/LoginSignIn.kt`),
and what it leaves is a `LoginOutcome` (`auth/LoginOutcome.kt`): which outcome it
was, with its sentence, and never a text to guess from.

**What the person meets.** When the screen is drawn it asks the node four things,
none with a session: which sign-ins it offers (`providers`), who owns it (`hint`),
what an account it has never seen would get (`signin`), and whether an identity
key is on record (`federation`). The chooser then draws the owner line, the line
that says what a new account would get, the provider's button (Google on Android,
Apple on an iPhone; on a computer one for each sign-in its node can complete), Local Login, the privacy link, Erase everything
and the line that says where Start over is. Local Login opens the form in the chooser's place, under the owner line;
Back closes it, and what was typed stays. A sign-in is pending from the press: only its progress is
drawn, with the language picker, the after-setup sentence and the status badge.

**What a sign-in can leave.** The node answers with a session, and the screen
is left for home. The node refuses, with its reason id, and the reason is drawn
in the person's language (`refusal`); a provider sign-in refused because the
account is not this device's owner's (`auth.oauth.no_local_identity`) also draws
the recovery card, which names the owner and offers two ways out: the provider's
sign-in again with its account chooser open, and Erase everything behind the
same confirmation as the footer link. On a computer the chooser is the
provider's own page: the node asks Google for the person's consent and not for
the account (`prompt=consent`, CIRISServer 0.7.8 `src/auth/oauth.rs:1028`), so a
browser signed in to one account may offer no other. No answer comes, or one the app cannot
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
confirmed (`way_back: none`, CSD5 §5). It is pending from that press, as a
sign-in is: "Erasing…" is drawn in the chooser's place (`txt_login_erasing`), and
nothing but the language picker can be pressed, the status badge neither. Done,
the app goes to Startup (a phone on Android restarts); not done, the screen says
the erase did not complete.

```yaml csd:inputs
context: []
# Set before this screen is drawn and not changed while it is: so the screen is explored both ways.
takes: [after_setup, elsewhere]
local:
  # This screen was opened by a finished setup: `justCompletedSetup` (`CIRISApp.kt:2275`, the node restarted and the session
  # went with it, CIRISServer#393) or `setupNoticeKey` (`:6133`, a setup that ended with no owner session here, #408, or a
  # session kept by a version that didn't note its device, section 4.2). Both are
  # set back when the screen goes, so no later visit draws the sentence (CIRISClient#701).
  after_setup: {type: bool}
  # The app is connected to another device than the one in the person's hand (CSD-084 section 2.0). That one's session is asked
  # for, by name and password: a device answers a provider's sign-in to nobody but the app on it.
  elsewhere:   {type: bool}
  # The local form is open (`showLoginForm`, `LoginScreen.kt:140`). It starts closed on all five platforms:
  # `showLocalLoginForm` is true only on the web build (`CIRISApp.kt:5833-5837`).
  form:        {type: bool}
  # The form's two fields. They keep what was typed when the form closes (`LoginScreen.kt:138-139`).
  username:    {type: text}
  password:    {type: text}
  # What the last sign-in, or the last erase, left on screen (`LoginSignIn.outcome`, `loginOutcomeOf`); every press that
  # starts one clears it, and so does leaving the screen. `refused`: a password sign-in the node refused with its id
  # (`reason_id` of `{error, reason_id}`, CIRISServer 0.7.5 `src/auth/refusal.rs`), one of the four below; in 0.7.8 a body the
  # node cannot read has an id too, 400 `auth.login.body_invalid`, and is drawn from it. `provider_refused`: a provider
  # sign-in refused, keyed on the same member: 400 `auth.oauth.malformed_body`, 401 `auth.oauth.native_token_invalid`, 403
  # `auth.oauth.no_local_identity` (a case is listed per id under `refused` only, so these are named here). `failed`: no
  # answer, one that could not be read, or a 5xx (503 `auth.login.store_unavailable`, 503 `auth.oauth.store_unavailable`, 501
  # `auth.oauth.provider_unavailable`), which the standard counts unknown (CSD5 L3): never drawn as a refusal, though its line
  # may word the id. `not_linked`: a provider sign-in answered with a session this device does not keep. `reset_failed`: an
  # erase that did not complete.
  result:      {type: enum, values: [none, refused, provider_refused, failed, not_linked, reset_failed], keyed_on: reason_id,
                reasons: [auth.login.invalid_credentials, auth.login.ambiguous_name, auth.login.account_inactive,
                          auth.login.no_password_set]}
reads:
  # GET /v1/auth/oauth/providers on the node (`getOAuthProviders`, asked when the screen is drawn, `CIRISApp.kt:5352`).
  # CIRISServer 0.7.5 `src/auth/oauth.rs:1877` answers 200 `{providers: [{provider, client_id}], ...}`, with no session,
  # always. `offered`: the list names Google (Android, a computer). On an iPhone, Apple's own sign-in does not ride the node's
  # web providers, and the app counts it offered whatever the list says (`isIOS() ||`, `CIRISApp.kt:5352`).
  providers:
    via: {verb: GET, path: /v1/auth/oauth/providers}
    of: []
    carries:
      offered: {type: bool, facet: data}
  # GET /v1/auth/owner-hint on the node (`readOwnerHint`, `ownerOfThisDevice`), asked when the screen is drawn and again after
  # each sign-in that brought no answer (`LoginSignIn.unanswered`). 0.7.5 `src/auth/session.rs:1273` answers 200 `{owner_hint:
  # null | {masked_email, first_name, auth_type, oauth_provider}}` from the earliest owner certificate, and 503 when its store
  # cannot be read, which is `failed` (`auth.owner_hint.store_unavailable` from 0.7.7, no reason id before; CIRISServer#1063).
  # Who is named, or that nobody is, is the words of one line.
  hint:
    via: {verb: GET, path: /v1/auth/owner-hint}
    of: []
  # GET /v1/auth/signin-state on the node (`getSigninState`, `CIRISApp.kt:5349`). 0.7.5 `src/auth/oauth.rs:3069`
  # answers 200, with no session, always: `new_identity.outcome` is `claims_this_node`, `admitted_as_observer` or `refused`
  # (with `auth.oauth.no_local_identity`), what an account the node has never seen would get. Each outcome is one sentence of
  # the same line (`preAttemptLineKey`, `LoginScreen.kt:1088-1093`), so the model keeps only that it answered.
  signin:
    via: {verb: GET, path: /v1/auth/signin-state}
    of: []
  # GET /v1/setup/owned-nodes on this device's node, then GET /v1/federation/self-key-record when no owner is on record
  # (`probeFederationIdentity`, `api/NodeReprobe.kt:78-100`), asked from the app's start until one answers
  # (`NodeReprobe.untilAnswered`, `CIRISApp.kt:738`). `held`: a key id came back, the owner's (0.7.5
  # `src/auth/bootstrap.rs:1753`) or, where no owner is on record, the node's own (`src/federation_admin.rs:151`).
  federation:
    via: {verb: GET, path: /v1/setup/owned-nodes}
    of: []
    carries:
      held: {type: bool, facet: data}
writes:
  # POST /v1/auth/login {username, password} on the node (`CIRISApiClient.login`; `CIRISApp.kt:5579-5597`). 0.7.5
  # `src/auth/session.rs:939`: 200 a session `{access_token, token_type, expires_in, role, user_id}`; 401
  # `auth.login.invalid_credentials` (an unknown name and a wrong password alike), 409 `auth.login.ambiguous_name`, 403
  # `auth.login.account_inactive`, 401 `auth.login.no_password_set`; 503 `auth.login.store_unavailable` (a 5xx: `failed`); a
  # body it cannot read is 400 `{error}` with no id, drawn as no answer (in 0.7.8 with an id, `auth.login.body_invalid`: a
  # refusal). No row: a session is no statement. Pending from the press until the session is in and, where an AI assistant
  # answers, until it is working (up to 30 s, `waitUntilAssistantWorks`).
  login:    {via: {verb: POST, path: /v1/auth/login}, sends: [username, password], row: null, confirm: false, in_flight: true}
  # The provider's own sign-in, then its token at the node: POST /v1/auth/native/google on Android, POST /v1/auth/native/apple
  # on an iPhone (`nativeSignIn`, `nativeAuth`), asking the node first whether it has an owner (`askOwnerOnce`): one with none
  # takes the sign-in into the wizard, and no answer ends it as `failed`. On a computer the browser opens the node's
  # GET /v1/auth/oauth/google/login?app_nonce=… and the app asks GET /v1/auth/oauth/handoff for the session, for up to three
  # minutes (`browserSignIn`, `collectBrowserSignIn`, `auth/BrowserSignIn.kt:82-141`). 0.7.5
  # `src/auth/oauth.rs:2589`: 200 a session; 400 `auth.oauth.malformed_body`; 401 `auth.oauth.native_token_invalid`; 403
  # `auth.oauth.no_local_identity` (the device has an owner and this account is not linked to it); 503
  # `auth.oauth.store_unavailable` and 501 `auth.oauth.provider_unavailable` (5xx: `failed`). `session`: a session it keeps.
  # `not_linked`: an Observer's session on a node with an owner while this device keeps the owner's session or remember token
  # (`providerSignInVerdict`, `auth/StaySignedIn.kt:355-360`): not kept, and the owner's is never replaced.
  provider: {via: {verb: POST, path: /v1/auth/native/google}, sends: [], row: null, confirm: false, in_flight: true,
             answers: [session, not_linked]}
  # Erase this device's CIRIS data (`onResetSetup`, `CIRISApp.kt:5605-5819`; `wipeLocalData`). On a computer, a backend this
  # app did not start is first asked to stop (POST /v1/system/local-shutdown, loopback only: 0.7.5 `src/local_shutdown.rs`, and
  # CIRISAgent's own) and the erase goes ahead whatever it answers. No row, and no way back.
  # Pending from the confirm until the app starts again or the erase is known not to be complete (`LoginSignIn.erase`).
  reset:    {via: local, sends: [], row: null, way_back: none, confirm: true, in_flight: true}
defs:
  # A sign-in or an erase is out: its progress is drawn, and neither the form nor the chooser.
  busy:    "login = pending or provider = pending or reset = pending"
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
  # "Sign in to {name}", above the ways in.
  - {id: device, primitive: FieldRow, present: elsewhere, was: txt_login_device}
  # The owner line, above the buttons or the form: the owner's name and masked email, or that the node named nobody. Drawn
  # beside a refusal and a missing answer, over the form as over the chooser; in the chooser, inside the recovery card when
  # that is drawn (the card names the owner itself), so the form opened after a refused provider sign-in still draws it.
  - {id: owner, primitive: FieldRow, of: hint, present: "not busy and not elsewhere and hint = ok and (form or result != provider_refused)", was: txt_owner_hint}
  # At another device, in its place: whom to sign in as there.
  - {id: whom, primitive: FieldRow, present: "not busy and elsewhere", was: txt_login_device_whom}
  # What an account this node has never seen would get, said before anyone tries; not drawn over an attempt's outcome.
  - {id: signin_outcome, primitive: FieldRow, of: signin, present: "chooser and not elsewhere and signin = ok and result = none"}
  # The progress of a sign-in: "Logging in...", then the wait for the assistant; "Signing in with Google...", or on a computer
  # "Finish signing in with Google in your browser, then come back here." (with the address when no browser opened).
  - {id: signing_in, primitive: FieldRow, of: login, present: "login = pending"}
  - {id: waiting, primitive: FieldRow, of: provider, present: "provider = pending"}
  # "Erasing…", for as long as the erase runs.
  - {id: erasing, primitive: FieldRow, of: reset, present: "reset = pending"}
  # The form.
  - {id: username, primitive: Field, var: username, present: "form and not busy", was: input_username}
  - {id: password, primitive: Field, var: password, present: "form and not busy", was: input_password}
  # One outcome, one line: above the form when it is open, above the buttons when it is not.
  - {id: refusal, primitive: FieldRow, present: "not busy and result in [refused, provider_refused]"}
  - {id: no_answer, primitive: FieldRow, present: "not busy and result = failed"}
  - {id: not_linked, primitive: FieldRow, present: "not busy and result = not_linked"}
  - {id: reset_failed, primitive: FieldRow, present: "not busy and result = reset_failed"}
  # Start over is not offered here, and this line says where it is (CSD-039 section 1.1).
  - {id: start_over_hint, primitive: FieldRow, present: "chooser and not elsewhere"}
  # The recovery card: "Wrong account", who owns this device (or "This device belongs to a different account." when the node
  # named nobody), and its two ways out (acts `other_account`, `card_reset`).
  - {id: wrong_account, primitive: CardShell, present: "chooser and not elsewhere and result = provider_refused", was: card_observer_blocked}
  # "Erase everything on this device?": what goes, the key too, and that it can't be undone (CSD-039 section 1.1). Opened from
  # the footer link and from the card.
  - id: reset
    primitive: ConfirmSheet
    shows: []
    confirm:
      - set: {result: none}
      - issue: reset
        # Erased: Startup (a computer, an iPhone) or a restart (Android).
        on_ok:   [{leave: true}, {drop: [reset]}]
        on_fail: [{set: {result: reset_failed}}, {drop: [reset]}]
    was: {root: txt_erase_dialog_title, fact_1: txt_erase_dialog_body, confirm: btn_reset_device_confirm, cancel: btn_reset_device_cancel}
```

```yaml csd:acts
acts:
  # The screen asks its four questions when it is drawn (`LaunchedEffect(Unit)`, `CIRISApp.kt:5348-5363`; the federation
  # question since the app's start). Not a control.
  - {id: entry, present: fresh, effect: [{ask: providers}, {ask: hint}, {ask: signin}, {ask: federation}]}
  # The language picker, drawn first on every frame (`LoginScreen.kt:179-183`). It opens the list of languages
  # (`ui/components/LanguageSelector.kt`, whose tags are that file's); a pick changes the words, which the model does not follow.
  - {id: language, effect: [], was: login_language_selector}
  # The status badge: Connected, Connecting or Disconnected, and a press opens Server connection (CSD-084). Drawn on a computer
  # only (`isDesktopMode`, `LoginScreen.kt:610-618`); the registry has no context for the kind of device
  # (CIRISConstitution#291), so the model draws it on every one (section 2.1, what the model leaves out). It stays under a
  # sign-in, and not under an erase: from Server connection CIRIS could be started in the home that is being erased.
  - {id: server, present: "reset != pending", effect: [{leave: true}], was: btn_server_status}
  # "This device has no federation identity", and Create: the catch-up (CSD-086) on a device with an owner. Over the form and
  # the chooser, never under a sign-in in flight.
  - {id: create_id, present: "not busy and not elsewhere and federation = ok and not federation.held", effect: [{leave: true}], was: btn_federation_create}
  # The provider's button. Off, with its reason drawn, only when the node answered and does not offer the provider.
  # Each branch of a sign-in ends by letting it go (`drop`): once its outcome is drawn the screen keeps nothing of it
  # but `result`, as the code keeps nothing but `LoginSignIn.outcome` once its `progress` is null.
  # Connected to another device: back to the one in the person's hand, also where the other says nothing.
  - {id: this_device, present: "elsewhere and not busy", effect: [{leave: true}], was: btn_login_this_device}
  - id: with_provider
    present: "chooser and not elsewhere"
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
    was_why: "Google's on Android, Apple's on an iPhone, and on a computer one of its own for each sign-in the node can complete (`BrowserSignIns`); the act is the same"
  # Local Login: the form, in the chooser's place.
  - {id: local, present: chooser, effect: [{set: {form: true}}], was: btn_local_login}
  # The card's first way out: the provider's sign-in again, with its account chooser open.
  - id: other_account
    present: "chooser and not elsewhere and result = provider_refused"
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
  - {id: card_reset, present: "chooser and not elsewhere and result = provider_refused", effect: [{open: reset}], was: btn_reset_setup}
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
  # The footer: the privacy policy (it opens in the browser; the screen stays), Erase everything, and (a line, in the view)
  # where Start over is.
  - {id: privacy, present: chooser, effect: [], was: btn_privacy_policy}
  - {id: reset_device, present: "chooser and not elsewhere", effect: [{open: reset}]}
```

**What the model leaves out.**
* *A device with no owner.* Since CIRISClient#384 such a device opens the
  wizard, never this screen (`CIRISApp.kt:2361`). `LoginScreen.kt` still carries
  a first-run arm (a welcome line, and Local Login handing to the wizard,
  `LoginScreen.kt:469-492`, `CIRISApp.kt:5566`), drawn only while the app holds
  a first run's answer or none (`isFirstRun ?: true`, `CIRISApp.kt:5838`); the
  model draws a device that has been set up. For the same reason it has no
  branch for a sign-in the node holds until an owner exists (0.7.5
  `owner_pending_held`, `src/auth/oauth.rs:2653`); should one come all the same,
  a phone and a computer both say that it is kept
  (`mobile.signin_held_until_owner`), on the refusal's line.
* *The platform.* The registry has no context for it (CIRISConstitution#291), so
  the status badge (a computer's only) is drawn everywhere, and the provider's
  button is one control whichever provider it opens. **On a computer** there is a button for each
  sign-in the node can complete in the browser: `signin-state` `web_login` (CIRISServer#981, 0.7.10), from
  an older node `web_hold`, in one place (`SigninState.browserLogins`), narrowed to what the platform may
  offer (`signInProvidersOn`: Apple on Apple's own systems only). They are of one size, Apple's first. What is seen of it is Apple's own
  button, drawn by macOS into a picture (`appleButtonPicture`): its logo, words and proportions are Apple's, and none of
  its artwork is in this repository, which Apple's licence doesn't allow. Where macOS can't draw it (before 10.15, or with no
  window server), Apple is left out, here and in the setup. Known limit: its words are in the Mac's language, not in the
  one chosen in the app. Where a new account would be refused and the owner's hint names a
  provider, that one stands first and the other under it, so the order leads nobody to an account
  this device doesn't know. Where the node lists none, none is drawn: no button that could only end in an
  error. A node that says neither is drawn as before, with the one button `providers` decides.
* *Refusals told apart.* A write has one refused outcome in the standard, so
  the model cannot draw the recovery card for `auth.oauth.no_local_identity`
  alone: it draws it over every refused provider sign-in. The ruling is the
  narrower one (csd:states `error`: the one refusal that has a remedy); asked of
  CIRISConstitution (§5).
* *The provider's sheet and the browser.* A sheet the person closes ends the
  sign-in with nothing drawn: the chooser comes back as it was before the press,
  its line cleared (`NativeSignInResult.Cancelled`). That is a state the model
  has, but it has no step to it from a sign-in in flight: a write ends in one of
  its three outcomes. A sheet that ends with an error of its own never reached
  the node: `failed`, said as a sign-in that did not work. There is no Stop: on a
  computer the browser leg waits up to three minutes (`auth/BrowserSignIn.kt:69`) with nothing to
  press but the language picker and the status badge (§5).
* *Time.* The wait for the assistant after a sign-in (up to 30 s), the reset's
  wait for an attached backend to stop (up to 30 s), and the federation
  question asked again until it is answered are each one step.
* *Words and other files.* Which sentence a line says (who is named, which
  outcome a new account would get, which progress message, which reason) is
  the words of one line. The language list, the backend banner and the debug
  logs block are other files' (`ui/components/LanguageSelector.kt`,
  `ui/components/BackendBanner.kt`), and so is the line drawn over the top of
  this screen when the node's version differs from the app's
  (`VersionMismatchBanner`, `CIRISApp.kt:5888-5894`, untagged). After an erase of this device
  while an attached node kept running, the next visit says so
  (`mobile.login_erase_all_still_running`); that is another visit of this screen.
* *The halt line in the confirm.* It is the words of one fact of the sheet, from
  a read asked when the sheet opens; the model carries neither (§3).

**Tags.** Every instance whose Kotlin tag differs from the name the registry
derives carries that tag in `was:` (`python3 packaging/check_csd5.py --tags
CSD-081`); the rest has its derived name already, the outcomes of a sign-in and
of an erase included, each on a line of its own (`txt_login_refusal`,
`txt_login_no_answer`, `txt_login_not_linked`, `txt_login_reset_failed`; one tag
used to stand for all four). The model walks 23,952 states.

**Which device.** A sign-in goes to the device the app is connected to, by every way this screen offers, and the session is
that device's (CSD-084 section 2). While it isn't this one, the screen says so above the ways in: "Sign in to {name}."
(`txt_login_device`). A provider's sign-in is offered only on the device itself: a device answers those routes to nobody
else (CIRISServer `src/auth/oauth.rs`, `require_loopback`), so elsewhere there is the name and password alone,
and a button back to this device (`btn_login_this_device`): the other may be silent, and on a phone this screen has no other
way to Server Connection.

**Nothing on that page is about the device in the person's hand.** Erase everything erases this one, so it is not there while
the page is another's, neither in the footer nor after a refusal, and neither is the line about Start over: whoever wants
either goes back to this device first. One sentence says whom to sign in as: "That device belongs to {owner}.", or, where
it names nobody or says nothing, "Sign in with an account on that device." The lines on what an account it has never seen
would get, on hosted AI services and on a new CIRIS ID, and what the chosen language applies to, are this device's own and
are left out.

### 2.2 Where the code differs from this card

Each entry says what the card says, what the code does, and where; it closes
in the commit that makes the code honour the card (`packaging/check_csd_code_gaps.py`).
It is §4's.

```yaml csd:code_gaps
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
| owner hint | `GET /v1/auth/owner-hint` | CIRISServer 0.7.5 (`src/auth/session.rs:1273`, route `:1328`) | live — `readOwnerHint` (`CIRISApiClient.kt`), asked when the screen is drawn and again after a sign-in that brought no answer. 200 `{owner_hint: null \| {masked_email, first_name, auth_type, oauth_provider}}` from the earliest owner certificate; 503 when the store cannot be read: `auth.owner_hint.store_unavailable` from 0.7.7, `{error}` with no reason id before (CIRISServer#1063). A node that names nobody is said as that; a refusal and no answer draw no line. `getOwnerHint`, for a page that needs only a name, reads the three alike as null |
| sign in | `POST /v1/auth/login` | CIRISServer 0.7.5 (`src/auth/session.rs:939`, route `:1324`); CIRISAgent 3.0.13 forwards `/v1/auth/*` to the node (`routes/auth_proxy.py`) | live — refusals `auth.login.{invalid_credentials, ambiguous_name, store_unavailable, account_inactive, no_password_set}`, all in en.json; a body the node cannot read is 400 `{error}` with no id (`:942`), and 400 `auth.login.body_invalid` in 0.7.8 (`:944`). `login` (`CIRISApiClient.kt`) throws the node's answer typed (`NodeRefusal`), and `loginOutcomeOf` reads its status and its id: a 4xx with an id is the refusal, a 5xx or an answer without an id is no answer, whose line may word the id |
| Google / Apple handoff | platform OAuth + the node's OAuth routes (`src/auth/oauth.rs`, `src/auth/oauth_link.rs`) | CIRISServer | live — the concrete legs are the rows below |
| which providers to offer (drives `txt_google_unavailable`) | `GET /v1/auth/oauth/providers` | CIRISServer 0.7.5 `src/auth/oauth.rs:3786-3789` (handler `:1877`) | **live** — `getOAuthProviders` (`CIRISApiClient.kt:4127`), asked when the screen is drawn (`providerOffered`). An empty list is an answer and greys the button; a failure is thrown and leaves it on |
| configure a provider | `POST /v1/auth/oauth/providers` | CIRISServer 0.7.5 `src/auth/oauth.rs:3788` (handler `configure_provider`, `:1957`) | live, **not called** — operator configuration, not a sign-in act; no card owns it |
| desktop: open the browser leg | `GET /v1/auth/oauth/{provider}/login?app_nonce=…` | CIRISServer 0.7.5 `src/auth/oauth.rs:3790-3793` (handler `:2002`; callback `:3794-3797`, handler `:2301`) | **live** — the client builds the URL (`oauthBrowserLoginUrl`, `CIRISApiClient.kt:4063`) and hands it to the system browser; the callback is the provider's, never ours. A refusal at this door (an unknown provider, or one with no usable client id: `browser_refusal`, `:2011-2018`, `:2066-2073`) is a page in the browser. From 0.7.7 it is also parked for the nonce as `{status: "failed", reason_id}`, so the app's wait ends at once with the real reason (CIRISServer#1062); before, the wait ended as "your browser never reached the sign-in page" though it did |
| desktop: collect the session | `GET /v1/auth/oauth/handoff?app_nonce=…&allow_unbound=…` | CIRISServer 0.7.5 `src/auth/oauth.rs:3837` (handler `:3285`) — **LOOPBACK-ONLY**, a layer not a comment (`:3838`) | **live** — `CIRISApiClient.pollOAuthHandoff` (`:4001`), polled by `collectBrowserSignIn` (`auth/BrowserSignIn.kt:82`) for about three minutes; 204 = pending. The whole desktop login rests on this row. The node parks a FAILED flow as a **200** `{status: "failed", reason_id, …}` and hands it over once; `OAuthHandoffPoll.classify` branches on `status`, so the person sees the real reason, never a later 410 `auth.oauth.flow_expired` (`OAuthHandoffPollTest`). The node answers 204 for a nonce it has not seen for 120 s from its first poll (`UNSEEN_NONCE_GRACE`, `:445`; CIRISServer#868) and then `410 {status: "unknown", reason_id: "auth.oauth.flow_unknown"}`, which ends the sign-in as `BrowserNeverArrived` at once (`auth.browser_signin.never_arrived`). Until the node has answered 204 for this nonce, a 410 `{status: "expired"}` means not yet, for up to ~60 s: the node learns the nonce only when the browser loads `/login`, and a cold browser start outlasts one poll (CIRISClient#284). After a 204 an expiry stops at once. An unreadable answer keeps waiting without counting as a 204 (`OAuthHandoffPoll.Unclear`). A flow parked as failed stops at once. Every poll is logged at INFO. If no browser accepts the URL (`openUrlInBrowser` returns false; desktop falls back to `xdg-open`/`open`), the screen shows the address (`auth.browser_signin.no_browser`) and keeps polling. There is no `handoff/begin` route, and none is planned |
| Android: native Google token exchange | `POST /v1/auth/native/google` | CIRISServer 0.7.5 `src/auth/oauth.rs:3819` (handler `:3407`, then `native_login` `:2589`) | **live** — `googleAuth` (`CIRISApiClient.kt`), and `AuthManager.android.kt:226`; a refusal is thrown typed (`AnsweredError`) and said by its id |
| iOS: native Apple token exchange | `POST /v1/auth/native/apple` | CIRISServer 0.7.5 `src/auth/oauth.rs:3820` (handler `:3414`, then `native_login`) | **live** — `appleAuth` (`CIRISApiClient.kt:9581`, the post at `:9605`), and `AuthManager.ios.kt:138`; a refusal is thrown typed (`AnsweredError`) and said by its id |
| **what signing in would do, right now** | `GET /v1/auth/signin-state` | CIRISServer 0.7.5 `src/auth/oauth.rs:3828` (handler `:3069`, CIRISServer#439); unauthenticated | **read** (CIRISClient#110) — `getSigninState` (`CIRISApiClient.kt:4028`), asked when the screen is drawn (`CIRISApp.kt:5349`), drawn as `txt_login_signin_outcome`. It answers `claimed`, `managed`, `web_signin`, `web_hold`, `callback_base`, `exchange_query_key`, `providers`, `session_delivery`, `caller_is_loopback`, `owner_signin` (§4.2 reads `owner_signin.remember`) and `new_identity.{outcome, reason_id, remedy}`, from the same predicates the sign-in gates on; this screen draws `new_identity.outcome`. A node that does not answer yields null, and the screen says nothing rather than guess. The `refused` remedy names two ways out (sign in as the owner, or a node of one's own, `:3113-3121`) and not the link by email that the browser's next step offers (`BROWSER_NEXT_STEP`, `:2979`); the app draws its own sentence for either (`preAttemptLineKey`) |
| is an identity key on record (drives `btn_federation_create`) | `GET /v1/setup/owned-nodes`, then `GET /v1/federation/self-key-record` | CIRISServer 0.7.5 `src/auth/bootstrap.rs:1867` (handler `:1753`, loopback only); `src/federation_admin.rs:987` (handler `:151`, 404 `federation.self_key_record_not_held`) | live — `probeFederationIdentity` (`api/NodeReprobe.kt:78-100`), asked from the app's start until one answers (`CIRISApp.kt:738`) and again on Login while unanswered (`:1429`); the self-key-record leg is not called by this screen's code, the app's start calls it. `GET /v1/setup/owned-nodes` is also the decisive half of the first-run check after a native sign-in (`askOwnerOnce`, `viewmodels/FirstRunCheck.kt`): an owner on record means claimed, skip the wizard |
| link an OAuth identity onto the owner's existing certificate | `POST /v1/self/oauth-link` | CIRISServer 0.7.5 `src/auth/oauth_link.rs:49` (ROUTE), registered `:465` | live, **not called** here — two client methods post it, `preprovisionOAuthEmail` (`CIRISApiClient.kt:1341`, called only by `NodeRoutesTableTest`) and `linkOAuthIdentity` (`:4128`, no caller). A sign-in is linked to the owner at setup (CSD-147 `run_link`) |
| sign in AS a federation identity | `POST /v1/self/login` | CIRISServer 0.7.5 `src/auth/self_login.rs:158` (handler `:85`) | live, **not called, and the client's shape is wrong** — the server takes an x-ciris hybrid-SIGNED body `{identity_key_id, app, agent, bilateral_pair_id, delegation_scope?}` (`:75-81`) and answers partnership/delegation ids (no access token); `selfLogin`'s `SelfLoginRequest` (`models/federation/SelfLogin.kt:36`) sends an unsigned `{identity_key_id, occurrences[], hardware_attestation}`. Consistent with "there is deliberately no federation sign-in option" (§2, CIRISClient#23): the method is dead and should be deleted with its model, not wired |
| a web page redeems `?ciris_code=` | `POST /v1/auth/oauth/exchange` | CIRISServer 0.7.5 `src/auth/oauth.rs:3824-3827` (handler `:3191`) | live, not a KMP leg, not called — browser-only, deliberately not loopback-gated |
| **post-login redirect: a contract the client must meet** | `GET /v1/auth/oauth/{provider}/login?redirect_uri=…&app_nonce=…` | CIRISServer 0.7.5 `src/auth/oauth.rs:2121-2134` (`redirect_refusal`, `:2209`; CIRISServer#672) | **live, and met by omission** — the redirect is parsed, and only a **same-origin path** (`/…`, not `//…` or `/\…`) or an **exact loopback host** over `http(s)` is accepted; anything else is refused `auth.oauth.unsafe_redirect` (a browser refusal page). The desktop browser flow sends only `app_nonce` (`oauthBrowserLoginUrl`, `CIRISApiClient.kt:4063-4067`), so the node's default `/` applies; Android and iOS sign in natively and do not use this route; the web build sends no `redirect_uri` (no match in `wasmJsMain`). **The rule for any future caller:** send a path, or `http://localhost:<port>/…` for a loopback listener; never an `https://` URL of another host, and never an app-scheme URL unless the server posts an allow-list for one |
| is this a first run | `GET /v1/setup/status` | CIRISServer 0.7.5 `src/auth/bootstrap.rs:1866` (handler `:1776`, loopback only); CIRISAgent `routes/setup/status.py:46` | live, with CIRISAgent#1195 open — `askOwner` (`viewmodels/FirstRunCheck.kt`) at launch, and `askOwnerOnce` after a provider's sheet returns: only "nobody owns it" opens the wizard, no answer ends the sign-in as no answer, and a node that will not say over the network is asked by the sign-in itself |
| is the agent ready / degraded | `GET /v1/system/health` | CIRISAgent (the agent's health; `getSystemHealth`, `getSystemStatus`), and the NODE's own (`getNodeHealth`, CIRISServer 0.7.5 `src/health.rs:614`) | live — after a sign-in on an agent build, the degraded-mode check and the WORK-state wait; on Erase everything, whether an attached node is still answering (`answersAt`: any HTTP answer counts as running) |
| **Erase everything: stop the attached local backend before its files are deleted** | `POST /v1/system/local-shutdown` | CIRISServer 0.7.5 `src/local_shutdown.rs:29` (loopback only and direct, `:32-39`; 202 `{state: "stopping"}`, 403 `system.not_a_personal_node` on a server); CIRISAgent `routes/system/shutdown.py:169` (**localhost-only**, no auth; 409/503 = retry later) | **live** — desktop Reset, for Erase everything from the Login footer, and for both acts of Data (CSD-039 section 1.1). Only when this app is ATTACHED (it did not launch the backend), only to loopback URLs (`isLoopbackUrl`), then waits up to 30 s for nothing to answer before `wipeLocalData` (`stopAttachedBackend`, `AttachedBackendStopTest`). Before this, Windows Reset failed whenever the live backend held a handle in `data\` (CIRISAgent five-platform runs 44006352958 and 44127415181, ciris-server 0.5.249). A backend that still answers after 30 s keeps the existing "restart it to finish" message (`mobile.login_erase_all_still_running`) |
| **stay signed in** | `POST /v1/auth/remember` (Bearer), `POST /v1/auth/remember/session {remember_token}`, `POST /v1/auth/remember/forget`; gated on `GET /v1/auth/signin-state` `owner_signin.remember` | CIRISServer 0.7.5 `src/auth/remember.rs:278-280` (CIRISServer#992) — loopback only (403 `auth.loopback_only` over the network, `:84-85`) | live, not called by this screen's code — the launch, the session gate and sign-out call them (§4.2, CSD-080). Client built (CIRISClient#436), proven against fakes only |
| a native sign-in before the node has an owner | `POST /v1/auth/native/{provider}` answers 200 HELD (`held: true, hold, …`, no `access_token`); a hold applied, or a sign-in over the network, before an owner exists is 409 `auth.oauth.owner_pending` | CIRISServer 0.7.5 `src/auth/oauth.rs:2645` (`owner_pending_held`, `:2653`; 409 at `:3503`) | live; not met here, since a device with no owner opens the wizard (CIRISClient#384). The client reads a held native answer as `mobile.signin_held_until_owner` (`heldInsteadOfSession`, `auth/OwnerLink.kt:113`), and a computer's held browser sign-in the same way |
| keep a session alive | `POST /v1/auth/refresh` | CIRISServer 0.7.5 `src/auth/session.rs:1163` (route `:1327`), node only (the agent proxies it) — needs an authentic, unrevoked `sess:` bearer; mints a new one | live, not called by this screen's code — `refreshSession` (`CIRISApiClient.kt:7931`) through `SessionRenewal` (`CIRISApp.kt:788`); CSD-080 §3 owns the renewal |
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

This step is out of the runner's reach: the card is drawn for a refused provider
sign-in only, and no run can finish one (§5). `SignInWireTest` holds it over a
socket: the node's 403 `auth.oauth.no_local_identity`, the card with the refusal's
line, and its first way out signing in. A password that is not the owner's draws
the refusal line and the owner line, not the card.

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
machine stays fixed on (`REMOTE_NODE`); web stays fixed. The setting is this device's, and
where the person turned it on it locks the app wherever it stands: back after more than five minutes, it asks for a
sign-in at the other device too, and at this one after it. Where it is off nobody is asked anew. Hosted AI still asks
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
  the 90-day token in `SecureStorage` (per CIRIS home on a computer, #413). A setup and a sign-in by hand ask for one
  whatever is kept: a phone's keychain outlives the app, and what it kept can be a token of a home that is gone. The new
  one replaces the old one when it is there, and the old one is forgotten where it was issued; where asking fails the old
  one stays, and the next session asks again. For a session that only goes on (the kept one, a renewal, a resume) a token
  younger than 30 days stays and an older one is replaced.
* **It goes to the address that issued it and to no other**: scheme, host and port, with this device's loopback names as
  one (`addressOf`). Another CIRIS on the same computer, at another port, is not asked, and its no ends nothing: the token
  stays, until somebody signs in there by hand. One without a note, from before 0.8, goes to the app's own node, and the new one it brings
  is noted.
* **The launch order** (`StaySignedIn.launchSession`): the stored session; when it is missing, or the
  node refuses it (`GET /v1/auth/me` 401), `POST /v1/auth/remember/session`, whose NEW token is kept
  at once (the old one is spent) and whose session is adopted; only then the sign-in screen. A 401
  `auth.remember.unknown` or `auth.remember.account_inactive` clears the token. No answer keeps it. A
  session the node refused still goes down the old path (the provider's silent renewal, the phone's
  sheet): the remember token adds a way in and removes none.
* **Only the session of the device the app asks** is opened at launch (CSD-084 section 2). One kept by a version before
  0.8 has no note of its device, so it isn't used: the remember token answers where there is one, and the person notices
  nothing. Where there is none, Login says once why it asks: `mobile.login_once_more`, in
  `banner_setup_complete_relogin`'s place.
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
* **Through a change to the ways to sign in** (CSD-154: a password, Remove, the other sign-ins ended) this device stays signed
  in (`StaySignedIn.through`, one place for all of them). Before the change the kept token is marked as due. Once it is made
  a new one is asked for with the session that goes on, the new session where the answer brings one, and takes the old
  one's place; where asking fails, the old one goes and the next session asks. Where the change got no answer the old one
  stays, still due, and the next session asks. A change that was refused leaves everything as it was. Nothing kept, sign-in
  required every time, or a token of another address: nothing is done.
* **Sign-out** forgets it (`POST /v1/auth/remember/forget`) and clears it before the session goes: at the address that
  issued it, also while the app is connected to another.
* **Only where the person signs in once** (`SignInLockState.signInOnce`), and only to a loopback node:
  "Require sign-in every time" means what it says, and a computer whose store another account could
  read keeps no 90-day token. A node whose `signin-state` has no `owner_signin` (an older node), or
  says false, is never asked; nothing the person sees changes. Never a version string.
* **A provider sign-in never silently replaces the owner's session** (`providerSignInVerdict`): an
  Observer session on a claimed node while this device keeps the owner's session or remember token is
  not stored, and `txt_login_not_linked` says it is not linked to the owner. Nodes with CIRISServer#992
  answer the owner directly once the provider is linked; this is the guard for the ones before.

**Ways to sign in** (Eric 2026-12-13: an account may have several; CIRISServer#1064, 0.7.10): seen, added and removed on
Me › Privacy, by CSD-154.

**Host-local, outside the model (CIRISConstitution, 2026-12-13).** The remember token, the held
first-run sign-in and the sign-ins linked to the owner are state on this host that no peer sees and no
row carries, so CIRISConstitution's model has no state for them and owes none: nothing here is a gap
against the model. Its only touch point is the existing `node.claim` unclaimed → claimed: a held
sign-in is host state while the node is `unclaimed`, written onto the owner at the owner binding that
makes it `claimed`; no new state.

Tests: `StaySignedInTest`, `SessionGateTest`, `SessionRecoveryTest` (fakes only: an in-process node, never a
real one; the dial step that expires a session on a running app is still owed, CIRISClient#443). The gap this section owns is in §2.2
(`desktop-session-not-in-keychain`).

## 5. QA plan

Spec complete and flow written (`testing/flows/drafts/csd-081-login.yaml`, floor `>=0.5.224`); it becomes `testable` when it runs on the matrix. **It stays in `drafts/`:** `Screen.Login` is flow-only — `nav_map` derives no hop to it, so the runner only waits for it after sign-in lands on the app's home, and the flow would be `cannot-start` (red) on every leg. The runner signs in before any flow, so Login is gone by then; promoting it needs `--no-sign-in` or a sign-out step of its own.

**Platforms.** All five. `btn_local_login` / `input_username` / `input_password`
/ `btn_login_submit` are exactly the tags CIRISAgent's five-platform gate sends
to this screen, and `session_fixture` cannot establish a session without them.
`input_username` and `input_password` declare their sinks at
`LoginScreen.kt:681`, so both are drivable by construction, and `btn_login_back`
takes a `/click`.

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
§2.1. Tests hold it: `LoginScreenDrawnTest` (each state as drawn),
`SignInWireTest` (the node's answers over a socket, the screen pressed),
`LoginSignInTest` and `LoginOutcomeTest` (one sign-in, and what it leaves),
`LoginWiringTest` (the app uses them).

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
* Should Login offer product updates at all, and where would the choice go? The
  checkbox it drew was kept nowhere and sent nowhere, so it is gone until there
  is an answer. The owner (CIRISClient) decides.
* The browser door's refusals: closed by 0.7.7 (CIRISServer#1062, §3). On an
  older node the app still says the browser never arrived.
* Should Login offer Create at all? The catch-up it opens (CSD-086) upgrades
  the owner on the owner's session, which Login by definition does not hold,
  and the catch-up that follows a sign-in (CSD-086, entry 2) offers the same
  upgrade once the owner is in. The owner (CIRISClient) decides.
