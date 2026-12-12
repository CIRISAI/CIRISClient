# CSD-081 — Login (the one door, and which one it is)

**CSD**: CSD-081 · **Standard**: CSD/3 (`CSD.md`) · **Origin**: the Locked Spec, B10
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
entry: "Startup routes here when `setup_required` is true, or when a stored token did not validate; and Setup routes here on completion, after the node restart kills the session"
exit: "homeTarget on success — Interact on an agent build, Contacts on a node; Setup on `btn_local_login` at first run"
```

No nav hop: `Login` is in `FLOW_ONLY` (`testing/gate/screen_atlas.py:42`) and the
sidebar is suppressed while it is showing (`CIRISApp.kt:1789-1792`). CSD-080 §2
records why `flow_only:` is a checked key rather than a spelling convention.

```yaml csd:shows
registry_sha256: 0feab08ca3ce4e907fbbcb812b0686b730ca653a7d515ebfa0cf4459af004b04
fields:
  - ceg: "ownership:{relation}:{target_kind}:{version}"
    bind: {relation: responsible_party, target_kind: node, version: v1}
    use: display-only
    type: string
    example: "Eric (eri***@gmail.com)"
    renders: "the owner hint above the sign-in buttons — name and masked email, or either alone; blank means no usable identity and the row is skipped"
    tag: txt_owner_hint
  - ceg: "session:{kind}"
    bind: {kind: owner}
    use: display-only
    type: bool
    example: true
    renders: "'Setup finished. Sign in with the same details you just created.' — the session died with the restart, not with you"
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
    renders: "when false the provider button is greyed AND explained — 'Sign-in with Google isn't available on this install.' A dead control with no sentence was the defect"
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
    renders: "the refusal, in the server's own words — capped at 100 chars, never replaced by a generic one (CIRISClient#70)"
    tag: txt_oauth_error
  - ceg: x_private:observer_blocked
    use: display-only
    type: bool
    example: true
    renders: "the recovery card: who owns this node, then two ways out — sign in as someone else, or reset the device"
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
    renders: "absent entirely once the device HAS one. When it is null: 'This device has no federation identity' plus Create — which routes to the catch-up screen on a configured node, never back through the wizard"
    tag: btn_federation_create
  - ceg: x_private:signin_outcome
    use: display-only
    type: "enum[claims_this_node,admitted_as_observer,refused]"
    example: "refused"
    renders: "what an account this node has never seen would get if it signed in NOW — the node's reason_id (localized) or remedy when it is `refused`, one sentence each for `admitted_as_observer` and `claims_this_node`; nothing when the node does not say. Read from `GET /v1/auth/signin-state` `new_identity`, never inferred from the provider list and the owner hint"
    tag: txt_login_signin_outcome
```

**There is deliberately no federation sign-in option.** A fed-ID is an identity,
not a credential; a "sign in as `<key_id>`" door cannot work (CIRISClient#23):
on a fresh install that key_id is only the bootstrap keystore alias, so the
button could do nothing but refuse.

```yaml csd:states
populated: {tag: btn_local_login, renders: "the chooser: provider button (or its greyed self plus txt_google_unavailable), then 'Use a local account'"}
empty:     {tag: "proposed:txt_login_no_owner", renders: "a node with no owner yet: the local button reads 'Set up this device' and routes to the wizard instead of revealing a form. There is no owner hint to show, and the screen should say so rather than render nothing where a name goes"}
loading:   {tag: "proposed:login_submitting", renders: "the submit control carrying a progress affordance; the form stays legible and NO error sentence is shown"}
error:     {tag: txt_oauth_error, renders: "the server's refusal; and card_observer_blocked for the one refusal that has a remedy — wrong account on an owned node"}
```

`empty` is `proposed:` because it does not exist: on a fresh node the hint is
simply absent and nothing takes its place. That is the shape `screen_startup`
exists to prevent — nothing composed and nothing said look identical from
outside.

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| owner hint | `GET /v1/auth/owner-hint` | CIRISServer (`src/auth/session.rs:1102`, route `:1149`) | live |
| sign in | `POST /v1/auth/login` | CIRISServer (`src/auth/session.rs:820`, route `:1145`); CIRISAgent main proxies the whole auth surface to the node (`routes/auth_proxy.py`) | live — refusals `auth.login.{invalid_credentials, ambiguous_name, store_unavailable, account_inactive, no_password_set}`, all in en.json |
| Google / Apple handoff | platform OAuth + the node's OAuth link routes (`src/auth/oauth.rs`, `src/auth/oauth_link.rs`) | CIRISServer | live — the concrete legs are the rows below |
| which providers to offer (drives `txt_google_unavailable`) | `GET /v1/auth/oauth/providers` | CIRISServer `src/auth/oauth.rs:2932` (handler `:1598`) | **live** — `CIRISApiClient.getOAuthProviders` (`CIRISApiClient.kt:2126`), called once from `CIRISApp.kt:1839` |
| configure a provider | `POST /v1/auth/oauth/providers` | CIRISServer `src/auth/oauth.rs:2933` | live, **not called** — operator configuration, not a sign-in act; no card owns it |
| desktop: open the browser leg | `GET /v1/auth/oauth/{provider}/login?app_nonce=…` | CIRISServer `src/auth/oauth.rs:2936` (callback `:2940`) | **live** — the client builds the URL (`CIRISApiClient.kt:2106`) and hands it to the system browser; the callback is the provider's, never ours |
| desktop: collect the session | `GET /v1/auth/oauth/handoff?app_nonce=…&allow_unbound=…` | CIRISServer `src/auth/oauth.rs:2981` (handler `:2505`) — **LOOPBACK-ONLY**, a layer not a comment (`:2982`) | **live** — `CIRISApiClient.pollOAuthHandoff`, polled from the Login arm; 204 = pending. From 0.5.245 the node itself answers 204 for an unseen nonce for 30 s from its first poll (120 s from 0.5.246). The whole desktop login rests on this row. The node parks a FAILED flow as a **200** `{status: "failed", reason_id, …}` and hands it over once; `OAuthHandoffPoll.classify` branches on `status`, so the person sees the real reason, never a later 410 `auth.oauth.flow_expired` (`OAuthHandoffPollTest`) Until the node has answered 204 for this nonce, a 410 `{status: "expired", reason_id: "auth.oauth.flow_expired"}` means not yet, for up to ~60 s: the node learns the nonce only when the browser loads `/login`, and a cold browser start outlasts one poll (CIRISClient#284; 0.5.238's grace keyed on a missing `status`, which no node sends, so it never applied). On 0.5.246 (CIRISServer#868) the node itself answers 204 for an unseen nonce for 120 s and then `410 {status: "unknown", reason_id: "auth.oauth.flow_unknown"}`, which ends the sign-in as `BrowserNeverArrived` at once. After a 204 an expiry stops at once; 60 s of expiries with no 204 is `BrowserNeverArrived`, shown as `auth.browser_signin.never_arrived`, not as an expiry. An unreadable answer keeps waiting without counting as a 204 (`OAuthHandoffPoll.Unclear`). A flow parked as failed stops at once. Every poll is logged at INFO. If no browser accepts the URL (`openUrlInBrowser` returns false; desktop falls back to `xdg-open`/`open`), the screen shows the address (`auth.browser_signin.no_browser`) and keeps polling. There is no `handoff/begin` route, and none is planned: #868 closed the gap with the node's own 120 s grace instead |
| Android: native Google token exchange | `POST /v1/auth/native/google` | CIRISServer `src/auth/oauth.rs:2963` | **live** — `AuthManager.android.kt:226` |
| iOS: native Apple token exchange | `POST /v1/auth/native/apple` | CIRISServer `src/auth/oauth.rs:2964` | **live** — `AuthManager.ios.kt:138`, and `CIRISApiClient.appleAuth` (`CIRISApiClient.kt:6369`) via `:6421` |
| **what signing in would do, right now** | `GET /v1/auth/signin-state` | CIRISServer `src/auth/oauth.rs:2972` (handler `:2326`, CIRISServer#439); unauthenticated | **read** (CIRISClient#110) — `getSigninState` from the Login arm, rendered as `txt_login_signin_outcome`. It answers `claimed`, `managed`, `web_signin`, `callback_base`, `exchange_query_key`, `providers`, `session_delivery` (`loopback_handoff` \| `exchange_code`), `caller_is_loopback` and `new_identity.{outcome,reason_id,remedy}` from the same predicates `resolve_oauth_user` gates on; the card models the last five. A node without the route (404) or unreachable yields null, and the screen says nothing rather than guess. Upstream inconsistency to note: the `refused` remedy still says OAuth linking is impossible (#432) while `BROWSER_NEXT_STEP` says linking by email works again (#448) |
| link an OAuth identity onto the owner's existing certificate | `POST /v1/self/oauth-link` | CIRISServer `src/auth/oauth_link.rs:49` (ROUTE), registered `:466` | live, **wired and unreached** — two client methods post it, `preprovisionOAuthEmail` (`CIRISApiClient.kt:913`) and `linkOAuthIdentity` (`:2291`), and neither has a caller. This is the remedy `signin-state` withholds ("a locally-claimed node cannot have an OAuth identity linked", #432): the node side exists, the client side is unreached |
| sign in AS a federation identity | `POST /v1/self/login` | CIRISServer `src/auth/self_login.rs:221` (handler `:84`) | live, **not called, and the client's shape is wrong** — the server takes an x-ciris hybrid-SIGNED body `{identity_key_id, app:{…}, agent:{…}, bilateral_pair_id, delegation_scope?}` and answers partnership/delegation ids (no access token); `selfLogin`'s `SelfLoginRequest` sends an unsigned `{identity_key_id, occurrences[], hardware_attestation}`. Consistent with "there is deliberately no federation sign-in option" (§2, CIRISClient#23): the method is dead and should be deleted with its model, not wired |
| a web page redeems `?ciris_code=` | `POST /v1/auth/oauth/exchange` | CIRISServer `src/auth/oauth.rs:2969` | live, not a KMP leg — browser-only, deliberately not loopback-gated |
| **post-login redirect: a contract the client must meet** | `GET /v1/auth/oauth/{provider}/login?redirect_uri=…&app_nonce=…` | CIRISServer | **behaviour change, built, unmerged** (0.5.218, CIRISServer#672, still open; not readable, since no branch or PR is pushed). The redirect is now **parsed**, and only a **same-origin path** (`/…`, not `//…` or `/\…`) or an **exact loopback host** (`localhost`, `127.0.0.1` or `[::1]`, any port, over `http`) is accepted. An absolute `https://` redirect, which 0.5.217 accepts for any host (`is_safe_redirect`, `src/auth/oauth.rs:1850-1864`), is **refused**. The refusal id is `auth.oauth.unsafe_redirect` on 0.5.217 (`oauth.rs:1790-1799`, a browser refusal page); new ids land under `oauth.*`, so the 0.5.218 id is **unconfirmed** (CIRISClient#78). **The client complies by omission:** the desktop browser flow sends only `app_nonce` (`CIRISApiClient.oauthBrowserLoginUrl`, `CIRISApiClient.kt:2102-2106`), so the node's default `/` applies; Android and iOS sign in natively and do not use this route; and the web build sends no `redirect_uri` (no match in `wasmJsMain`). **The rule for any future caller:** send a path, or `http://localhost:<port>/…` for a loopback listener. Never an `https://` URL, and never an app-scheme URL unless the server posts an allow-list for one |
| is this a first run | `GET /v1/setup/status` | CIRISAgent `routes/setup/status.py:45`; CIRISServer `src/auth/bootstrap.rs` (**loopback-only**) | live, with CIRISAgent#1195 open — `checkFirstRunStatus` → `probeNodeOwnership` |
| is this node owned | `GET /v1/setup/owned-nodes` | CIRISServer `src/auth/bootstrap.rs` (loopback-only) | live — `probeNodeOwnership` (`CIRISApp.kt`), the decisive half of the first-run check after a native sign-in: an owner binding means CLAIMED, skip the wizard |
| is the agent ready / degraded | `GET /v1/system/health` | CIRISAgent (the agent's health; `getSystemHealth`, `getSystemStatus`), and the NODE's own (`getNodeHealth`) | live — after a sign-in on an agent build, the degraded-mode check and the WORK-state wait; on Reset, whether an attached node is still answering (`answersAt`: any HTTP answer counts as running) |
| **Reset: stop the attached local backend before its files are deleted** | `POST /v1/system/local-shutdown` | CIRISAgent `routes/system/shutdown.py:169` (**localhost-only**, no auth; 409/503 = retry later). A bare CIRISServer node does not serve it (404) | **live** — desktop Reset, from the Login footer and from Data management (one action, two doors). Only when this app is ATTACHED (it did not launch the backend), only to loopback URLs (`isLoopbackUrl`), then waits up to 30 s for nothing to answer before `wipeLocalData` (`stopAttachedBackend`, `AttachedBackendStopTest`). Before this, Windows Reset failed whenever the live backend held a handle in `data\` (CIRISAgent five-platform runs 44006352958 and 44127415181, ciris-server 0.5.249). A backend that still answers after 30 s keeps the existing "restart it to finish" message |
| keep a session alive | `POST /v1/auth/refresh` | CIRISServer `src/auth/session.rs:1044`, node only (the agent proxies it) — needs an authentic, unrevoked `sess:` bearer; mints a new one (24 h admin, 30 d otherwise) | live, **not called by any source set.** `AuthManager.refreshToken` is a stub on every platform; `TokenManager` refreshes only the Google ID token and re-exchanges it through `/v1/auth/native/*`. So a password or desktop-browser session simply dies at 24 h and lands back here. A client gap, not a server one (not yet filed) |
| reset the device | local wipe + node reset | CIRISClient | live (CIRISClient#55/#56/#61 closed) |

**What Login does NOT own: the two hand-offs.** Signing in ends by handing the
person to another card. The signed-in bootstrap (history, credits, audit,
capacity, the reasoning stream, wallet, verify status, adapters, and the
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

**The 0.5.218 OAuth redirect rule does not touch this card.** CIRISServer#672
accepts only a same-origin path or an exact loopback host and refuses an
absolute `https://` redirect `auth.oauth.unsafe_redirect`; no source set
sends a `redirect_uri`, the browser leg is `…/login?app_nonce=…` and the node's
default `/` applies. `OAuthRedirectContractTest` pins that.

Routes verified against CIRISServer 0.5.217. On `integ/0.5.218` the OAuth set
is unchanged and every line above is +49 (`providers` `:2981`, `signin-state`
`:3021`, `handoff` `:3030`).

**Owner hint may be null on a bugged install** (no SYSTEM_ADMIN): the card still
renders, falling back to a generic body, because the user needs the two buttons
whether or not the node can name its owner.

## 4. Flow (how)

Land on Login on an owned node.

```yaml
expect:
  state: populated
  visible: [btn_local_login, btn_server_status]
```

Reveal the local form and sign in — the sequence `session_fixture.log_in` drives
(`testing/gate/session_fixture.py:130-141`): click `btn_local_login`, type into
`input_username` and `input_password`, click `btn_login_submit`.

```yaml
expect:
  visible: [input_username, input_password, btn_login_submit, btn_login_back]
```

Sign in as an account that is not the owner.

```yaml
expect:
  state: error
  visible: [card_observer_blocked, btn_choose_different_account, btn_reset_setup]
```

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
binding for: declared below.

**One slot per CIRIS home (CIRISClient#413).** The store is a child node of the
user-wide one, named from the canonical path of the install's home (`CIRIS_HOME`,
else `~/ciris`): `home-<16 hex of its sha256>`. Two apps on one account, each with
its own home, therefore keep two sessions, and one signing in or out does not
change the other. The user-wide node itself, where every build before this kept
its values, is read once and only by the default home (`~/ciris`), which takes its
keys over so that an existing person is not signed out by the move; the old keys
are then removed, and no other home ever reads them. Resetting an install removes
its own node (and, for the default home, what is left on the user-wide one), never
another home's. `SecureStorageScopeTest`.

```yaml csd:code_gaps
- id: desktop-session-not-in-keychain
  card: 'a session a computer opens without asking is kept where other users of the computer cannot read it: the OS keychain (macOS Keychain, Windows Credential Manager, Secret Service on Linux)'
  code: 'it is kept in java.util.prefs under the user''s account, offered only when the account''s permissions shut the store to other accounts (sessionStoreIsPrivate); an administrator, or anyone holding a copy of the account''s files, can read it'
  where: client/shared/src/desktopMain/kotlin/ai/ciris/mobile/shared/platform/SecureStorage.desktop.kt
  open_while: 'Preferences\.userNodeForPackage'
```

## 5. QA plan

Spec complete and flow written (`testing/flows/drafts/csd-081-login.yaml`, floor `>=0.5.224`); it becomes `testable` when it runs on the matrix. **It stays in `drafts/`:** `Screen.Login` is flow-only — `nav_map` derives no hop to it, so the runner only waits for it after sign-in lands on Contacts, and the flow would be `cannot-start` (red) on every leg. The runner signs in before any flow, so Login is gone by then; promoting it needs `--no-sign-in` or a sign-out step of its own.

**Platforms.** All five. `btn_local_login` / `input_username` / `input_password`
/ `btn_login_submit` are exactly the tags CIRISAgent's five-platform gate sends
to this screen, and `session_fixture` cannot establish a session without them.
`input_username` and `input_password` declare their sinks at
`LoginScreen.kt:690`, so both are drivable by construction.

**The redirect contract (CIRISServer#672).** A `commonTest` pins
`oauthBrowserLoginUrl`: its query carries either no `redirect_uri`, or one that
is a same-origin path or an exact loopback host. It must be shown red first by
planting an `https://` redirect. That is the one part of the OAuth round trip
the client controls, so it is tested here even though the round trip is not.

**Not tested here.** The OAuth round trip (the browser handoff leaves the app —
`btn_google_signin` / `btn_apple_signin` can be pressed, and nothing after that
is drivable); the reset-device confirmation (`btn_login_reset_device` →
`btn_reset_device_confirm`) is destructive and is not run on a developer
install; the language selector; the privacy-policy link.

**One tag to watch.** `input_username` exists on BOTH this screen and the setup
wizard, and a gate that waits for it has matched the wizard's field before
(`testing/driver.py:82`). A flow that starts here must assert the screen, not
the tag.
