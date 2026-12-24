# CSD-056 — Billing (a card CC keeps off the wire, under Me)

**CSD**: CSD-056 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, Rules tab
**Flow**: unwritten

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**A person can see how much they have left to spend on their AI assistant and buy more,
and can tell the difference between "nothing left" and "this install has no
billing".** Serves **Transparency** — and it is the card where the plainest
statement in the area is a constitutional one: **billing is not fabric.**
CC 3.3.10 says so twice. *"Value transfer itself is **not** a CEG primitive — it
rides external rails."* And, normatively: *"An operational envelope MUST NOT
carry Stripe-derived or any payment-processor-derived data … Substrate admission
MUST reject an operational envelope carrying recognizable payment-processor
identifiers … **Billing remains entirely Portal+Stripe, off-wire.**"*
(`part_3_the_namespace.md:1351`).

A thing CC forbids the wire to carry has no `cohort_scope`, and a card with no
`cohort_scope` has no circle. It used to be filed under one, **Communities and
affiliations › Rules**. The destinations shell took it out of every circle: it is
**Me › Billing** (CSD-149 §2.7, "what a person pays is about the person"), the
entry's one card (`ShellEntry.ME_BILLING`, `nav_me_billing`, in
`ShellDestination.kt`). It also opens from Interact's credits line
(`onOpenBilling`, `CIRISApp.kt`). The shell offers the entry with or without an
AI assistant attached; on a device without one the screen says so (§2).

## 2. Surface (what)

```yaml csd:surface
surface: billing
screen: Billing
```

`nav_map` derives `destination_me -> nav_me_billing`, the entry's one card
(CSD-149 §2.7, §2.8: what a person pays is about the person).

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:credit_balance
    use: display-only
    type: int
    example: 250
    renders: "250 credits — the balance, large, at the top"
    tag: "text_billing_balance"
  - ceg: x_private:free_uses_remaining
    use: display-only
    type: int
    example: 3
    renders: "3 free uses left today"
    tag: "proposed:text_billing_free_uses"
  - ceg: x_private:plan_name
    use: display-only
    type: string
    example: "Starter"
    renders: "Starter — or nothing at all when there is no plan"
    tag: "proposed:text_billing_plan"
  - ceg: x_private:credit_product
    use: display-only
    type: "list[string]"
    example: ["500 credits — $4.99"]
    renders: "one purchasable package per row. NOT from the store: the three rows and their prices are a compiled-in constant (BillingViewModel.kt:52-71), never replaced — see §3"
    tag: "proposed:row_billing_product"
  - ceg: x_private:billing_credential_stale
    use: display-only
    type: bool
    example: false
    renders: "Credits need a fresh Google sign-in. You are still signed in to this AI assistant; only the token it uses to pay for AI use has expired. — with the Refresh Google sign-in button (Apple on iOS); NOT the session banner (CIRISClient#171, #172)"
    tag: "btn_billing_refresh_signin_text"
  - ceg: x_private:session_expired
    use: display-only
    type: bool
    example: false
    renders: "Your session is no longer valid. Sign in again to continue. — only when TokenManager's needsInteractiveLogin says the SESSION is dead, never for a billing 401 (CIRISClient#59, #171)"
    tag: "btn_billing_sign_in_again"
```

**Two credentials, two states, and the card says which is which.** The agent's
`GET /v1/api/billing/credits` answers 401 `billing_auth_expired` when the
Google ID token it spends at the hosted proxy has lapsed (`routes/billing.py`,
`_AUTH_FAILURE_CATEGORIES`). That token lasts an hour, and on desktop setup
writes it only once (CIRISClient#172). It is not the session, so it never
signs the person out of an agent that is answering them (CIRISClient#171):
`TokenManager.billingCredentialStale` is its own flag, `BillingViewModel.billingCredentialStale` its own state, and the
banner above (`BillingCredentialBanner`) is non-blocking and renews the token
in place: the native picker on Android/iOS; on desktop the browser hand-off
(`BrowserSignIn.kt`), whose `id_token` is written through `EnvFileUpdater` to
`CIRIS_BILLING_GOOGLE_ID_TOKEN` with `.config_reload` tripped
(`BillingCredentialRefresh.kt`, `BillingCredentialRefreshTest`). The session
token the hand-off also returns is deliberately ignored. A hand-off without an
`id_token` is the named `mobile.billing_refresh_node_too_old` state
(ciris-server < 0.5.177), not a generic error.

**One stale token is answered once, and never with a new session
(CIRISClient#476).** On Android the silent renewal (`TokenManager`) used to
take the session's path for every billing ask: each one signed in to Google,
exchanged the token for a new session (`POST /v1/auth/native/google`) over the
owner's, and wrote `.env`. A phone's launch did that twice in five seconds for
one expired token, because the credits read's 401 and the agent's
`.token_refresh_needed` each started their own. Now a renewal for billing
writes the token through `EnvFileUpdater` with `.config_reload` tripped and
does nothing else, on the silent path, at the native picker and on desktop
alike; renewals run one at a time; and a billing ask that arrives within 30 s
of a renewal whose token is still good is answered by that renewal, with no
second sign-in and no second write. Only a renewal for the session (a 401 the
node confirms) is exchanged for one. At launch the token `.env` holds is read,
and one already past its hour is renewed before the agent spends it (CSD-080
§3); where no silent path answers, nothing is raised until the agent is
refused, as before. Tests: `TokenManagerHandshakeTest`, `LaunchWiringTest`.

**Every row is `x_private:` and that is correct, not a shortcut.** There is no
billing, payment, wallet or currency family in the pinned registry
(`client/ceg/namespace_registry.json`; first found at rc6, CIRISClient#150). `bond_posted:{currency}` is a forfeitable Sybil-resistance stake, not a
balance.

**And `credits:*` is a trap this card must never fall into.** The registry has
`credits:{domain}:{language}:{subject}` — *"Commons Credits (P2).
**Non-transferable governance weight**; accrues via truth-grounding loop"*
(CC 3.1.9.6), glossed for users as *"Earned by helping. **They only go up, and
they cannot be sent or sold.**"* This screen's credits are bought with money and
spent to zero. **Two things called credits, opposite in every property that
matters, one app.** Binding this card to `credits:*` would be a category error
the checker would happily pass, so the prohibition is written here instead: the
balance is `x_private:credit_balance` and the word on screen should change, not
the binding. Naming, not machinery.

**The tags the screen draws today** (`BillingScreen.kt`): `btn_billing_back`
(never drawn inside the shell, §2.1), `btn_billing_refresh`,
`txt_billing_version`, `text_billing_balance`, `text_billing_no_products`,
`billing_loading`, the not-on-this-device block `billing_not_on_this_node` (and
`billing_error`, which `ReadFailureBlock` can draw and this screen never asks it
to), per package `item_product_${productId}` and `btn_buy_${productId}`, the
session banner's `btn_billing_sign_in_again`, and the credits banner's
`btn_billing_refresh_signin` with `_text` and `_waiting`
(`BillingCredentialBanner.kt`). The banners also carry their sentences' own
names, `txt_billing_session_expired`, `txt_billing_stale_line` and
`txt_billing_waiting`, and the two blocks say their state:
`state_billing_account` and `state_billing_packages`.
§2.1 says which instance each one is. So a
`count: {of: "item_product_*", min: 1}` is assertable today; the free-use and
plan rows above are `proposed:`.

```yaml csd:states
populated: {tag: "text_billing_balance", renders: "the balance and the purchasable packages"}
empty:     {tag: "text_billing_no_products", renders: "No products available — the store listed no packages"}
loading:   {tag: "billing_loading", renders: "the frame with a progress affordance (the real isLoading branch)"}
error:     {tag: "billing_not_on_this_node", renders: "This device doesn't handle billing. There is no balance here and nothing to buy. — NOT a zero balance (mobile.billing_not_on_this_node)"}
```

**On a node the card shows an error, never a balance.** A synthesised "free /
no billing" response (a real-looking balance of zero with `hasCredit = true`)
would be a manufactured fact presented as the host's answer, so `getCredits`
raises on a node and the card renders its read failure (§3). The same repo
rules on this shape: the wheels job stages a placeholder that **raises** on every lookup
rather than returning a path, *because a thing that installs and silently
contains nothing is the failure this arrangement exists to prevent*
(`AGENTS.md`, CI). The billing equivalent of raising is the `error` state above,
which §2.1 names exactly: the balance block's `not_on_this_node` state, kept
apart from its `error` (a read with no answer).

### 2.1 The screen as a function of its inputs (CSD/5)

Three reads and two writes. The screen asks for the balance when it opens and on
Refresh; it takes the two token flags this device keeps; and it lists what can be
bought. A purchase is paid at the platform store and then redeemed, and a stale
billing credential is renewed from the banner. What the balance read can answer
is the AI assistant's, at CIRISAgent v3.0.13, and the device's, at CIRISServer
v0.7.5; the comments in `csd:inputs` cite both. Every claim about an answer is
**read from source**: no flow has driven this screen on a node (§4).

**The screen does not read `mode`.** The view model asks the balance on every
device; the API client answers it itself on a device the probe calls a bare node
(`nodeSkip`, `CIRISApiClient.getCredits`) and the screen draws the
not-on-this-device block. The model has that as the read's `not_here` answer, the
bare 404 a device with no AI assistant gives (as CSD-016 §2.1 does); the client's
shortcut is gap `not-here-decided-by-mode`.

**A purchase is not this device's write, and no row is signed.** Billing is
Portal and Stripe, off the wire (CC 3.3.10, §1). Buy opens the platform store's
own purchase sheet: Google Play's on Android (`BillingManager.launchPurchaseFlow`,
`androidApp`), the App Store's on iOS (`StoreKitManager.purchase`, `iosApp`). The
money is taken at that sheet's confirm and cannot be taken back from this app, so
the write is `row: null, way_back: none, confirm: true` (L6, CSD5.md §5.1
`rowless_irreversible_unconfirmed`), and its ConfirmSheet is the store's. What the
client then SENDS differs by platform. On
Android it redeems the purchase at this device: `POST
/v1/api/billing/google-play/verify` with the store's purchase token, product id
and package name, to the device's own port, which passes it to the AI assistant
(`MainActivity.initBilling`, `CIRISApiClient.verifyGooglePlayPurchase`); that is
the write's `via:`. On iOS it redeems at the billing service directly, `POST
https://billing.ciris.ai/v1/user/apple-storekit/verify` with the StoreKit
transaction id (`StoreKitManager.verifyWithBackend`): no route of this device or
its AI assistant is called, so the model's `via:` is Android's only, and on iOS
nothing of the redeem passes this device. The credits belong to the account that
bought them, also when the redeem comes later. Desktop and web have no store (§5).

**The store's sheet is modelled, and no flow reaches it.** This is the first
card whose ConfirmSheet another party draws; the adopted cards have no
precedent (CSD-083 models the platform's own sign-in as a local write with no
sheet, but that takes no money and can be made again). It is still the truest
model the standard allows: a write that signs no row and cannot be undone must be
confirmed (L6), a confirmed write is sent only from a ConfirmSheet's confirm, and
`confirm: step` is not open to a rowless write. And it is what happens: the money
moves only at the store sheet's own Buy, the redeem is sent by the store's
answer and by no press in this app, and the sheet shows the package, the price
and the account. What it costs is the tags. `sheet_billing_store` and its
confirm, cancel, three facts and note are the model's names for a surface Google
Play or the App Store draws over the app; they will never be in this app's tree,
on any platform, and no Kotlin change could put them there, so they are not a
`csd:code_gaps` entry either. **What a flow can drive:** the balance block,
Refresh, the two banners and their buttons, the package rows and Buy (on desktop,
Buy answers that purchases are not available, gap `packages-not-the-stores`).
**What it cannot:** anything from the store's sheet on: its confirm, its cancel,
and the three outcomes of `purchase`. Their cases stay uncovered by this runner;
they are proved, if at all, with the stores' own test tooling (a Play licence
tester, StoreKit testing in Xcode), outside it. A flow on a phone signed in to a
real store account must not press Buy. Two steps of the code also come before
the sheet and are not modelled: the press first asks the token layer for a valid
token (twice, two seconds apart) and, without one, draws an English snackbar and
no sheet; and the store opens only a package it listed itself (Android "Product
not available", iOS "Product not found"), which the compiled-in list does not
check (gaps `packages-not-the-stores`, `purchase-outcome-not-said`).

```yaml csd:inputs
local:
  # What the last purchase came to, when it was not a clean redeem. Reset by the next Buy. `declined` and not
  # `refused`: the store's no and the redeem's `error` are sentences, not ids (routes/billing.py:1072-1077).
  # `declined` is two different things for money, and its line must say which, by the sentence it carries: the
  # STORE's no (nothing was charged), or the REDEEM's no after the store took the payment (the credits were not
  # added; that includes the billing service being unreachable, which the AI assistant answers 200 success false,
  # :1072-1074). The second never says the purchase was declined.
  purchase_result: {type: enum, values: [none, declined, unknown]}
  # What the last renewal of the billing credential came to, when it did not renew it. Reset by the next press.
  # `refused` is the device's refusal of the hand-off, by its reason_id (BillingCredentialRefreshOutcome.Refused).
  renew_result: {type: enum, values: [none, refused, unknown], keyed_on: reason_id}
reads:
  # GET /v1/api/billing/credits, the AI assistant's (CIRISAgent v3.0.13 routes/billing.py:643-724; the router's prefix
  # is /api/billing, :30, mounted under /v1, app.py:361-364, :392; AuthObserverDep, the lowest role). The app sends it to
  # the device, which passes every route it does not serve to its AI assistant (CIRISServer v0.7.5
  # src/compose.rs:1612-1625). Asked when the screen opens and on Refresh (BillingViewModel.loadBalance).
  #   balance: 200 CreditStatusResponse (billing.py:125-134): credits_remaining, free_uses_remaining,
  #     daily_free_uses_remaining, plan_name. From the hosted billing provider (plan "CIRIS Mobile", :627-640), the
  #     one-free-use provider (plan "free", :387-411) or the billing backend in server mode (plan as it sends it,
  #     possibly none, :442-456).
  #   unlimited: 200 with credits_remaining 999, free_uses_remaining 999, plan_name "unlimited" when no credit
  #     provider is configured (:374-384, :672-679). The counts are made up (§3, the upstream ask); the plan names it.
  #   expired: 401 {detail: {error: billing_auth_expired, message, reason}}: the provider token the AI assistant spends
  #     at the hosted proxy has lapsed (:586, :606-614). Not the session. The view model asks the token layer for a
  #     silent renewal and asks once more after 2 s (BillingViewModel.kt, loadBalance); this is the answer to that
  #     second ask.
  #   unavailable: 503 {detail: {error: billing_unavailable, message, reason}}: the billing service could not be
  #     reached and the balance is unchanged (:615-623). An outage, never a sign-in.
  #   stopped: 423 {detail: {kind: stopped_by_owner, message, since}}, the owner's stop, to a caller with a valid
  #     session (middleware/held_allowlist.py:52-81; /v1/api/billing is not on the allowlist, :27-48).
  #   declined: 401 {detail: "Missing authorization header" | "Invalid authorization format" | "Invalid session
  #     token"} (dependencies/auth.py:169-185, :338): the SESSION, when the client's session gate lets it stand. Prose.
  #   limited: 429 {detail, error: rate_limit_exceeded, retry_after} (middleware/rate_limiter.py:300-316), where the
  #     AI assistant's rate limiter is on (app.py:99-111).
  #   not_here: a bare 404. A device with no AI assistant mounts no fallback, so the path is no route there
  #     (src/compose.rs:1619-1625), and one bounced back by a brain is answered 404 "no such route on this node or its
  #     brain" (src/proxy.rs:126-129). The client draws it from the probed mode before asking (gap
  #     not-here-decided-by-mode).
  # Any other answer is `failed`: the 503s with a sentence for a detail (no resource monitor, :675-677; the credit
  # check threw, :687-690; the billing backend in server mode, :242-278), the 500s and the backend's 400/404 passed on
  # in server mode (:213, :236-239, :264-265, :269-270), the device's 502 when its AI assistant does not answer
  # (src/proxy.rs:281-284), a timeout, a body that does not decode.
  credits:
    via: {verb: GET, path: /v1/api/billing/credits}
    of: []
    carries:
      answer: {type: enum, values: [balance, unlimited, expired, unavailable, stopped, declined, limited, not_here], served_by: agent}
      # The answer names a plan (plan_name is not null).
      plan: {type: bool, facet: data}
    where:
      - "credits.answer in [balance, unlimited] or not credits.plan"
      - "credits.answer != unlimited or credits.plan"
  # The two flags this device's token layer keeps (TokenManager.needsInteractiveLogin and
  # TokenManager.billingCredentialStale), which the app hands to the view model as they change (CIRISApp.kt, the two
  # LaunchedEffect(tokenManager) collectors). No route: `session` is that the SESSION is dead and only a sign-in renews
  # it; `billing` is that the provider token the AI assistant spends has lapsed and no silent renewal answered
  # (from the AI assistant's `.token_refresh_needed`, Interact's credits, or this screen's own 401).
  tokens:
    via: local
    of: []
    carries:
      session: {type: bool, facet: data}
      billing: {type: bool, facet: data}
  # What the platform store sells: Google Play's product query, the App Store's product list. No route of this device.
  # The client makes no such read for this screen: it draws a list compiled into the view model (gap
  # packages-not-the-stores). `none` is a platform with no store (desktop, web).
  store:
    via: none
    gap: packages-not-the-stores
    of: []
    carries:
      answer: {type: enum, values: [listed, none]}
      rows: {type: bool, facet: data}
    where:
      - "store.answer = listed or not store.rows"
writes:
  # A purchase: paid at the platform store's sheet, then redeemed. Signs no row (CC 3.3.10: billing is off the wire)
  # and has no way back from this app: a refund is the store's, and nothing here offers one. So it is confirmed, and
  # its sheet is the store's (L6). The via is what Android sends to this device after the store has taken the money:
  # POST /v1/api/billing/google-play/verify {purchase_token, product_id, package_name} (CIRISAgent v3.0.13
  # routes/billing.py:983-1077), which the AI assistant passes to the billing backend. It answers 200 in every case it
  # handles, with success false and an `error` sentence when no provider is configured (:1005-1016), the backend
  # refused or could not be reached (:1072-1074: _billing_post turns both into an HTTPException, :262-278) or the
  # request itself failed (:1075-1077). iOS redeems at billing.ciris.ai instead (above).
  #   applied: the store took the money and the redeem answered success (credits_added, new_balance).
  #   refused: the store declined (nothing charged), or, after the store took the money, the redeem answered success
  #     false or a 401 (charged, not credited). See purchase_result.
  #   unknown: the store took the money and the redeem got no answer (a timeout, a 5xx, the device's 502). The credits
  #     may or may not have been added: the balance is asked again. After either of the last two, Android redeems the
  #     still unacknowledged purchase again when the app resumes (BillingManager.processPendingPurchases, from
  #     MainActivity.onResume); iOS never does (gap ios-paid-purchase-not-redeemed-again).
  # A purchase the store holds as pending (a parent's approval, a slow payment) is not modelled: on Android it leaves
  # the purchase out with nothing drawn until it clears, on iOS it is drawn as a failure (gap purchase-outcome-not-said).
  purchase:
    via: {verb: POST, path: /v1/api/billing/google-play/verify}
    sends: []
    row: null
    way_back: none
    confirm: true
    observed_by: credits
  # A fresh provider sign-in for the billing credential, written to this install's .env with .config_reload tripped
  # (BillingCredentialRefresh.kt, adoptBillingIdToken). The native picker on Android and iOS; on desktop the browser
  # hand-off, whose id_token comes from GET /v1/auth/oauth/handoff on the device (CSD-081's row). Signs no row; a
  # renewal replaces a token and can be made again, so it takes one step. Runs past its press: the banner says it is
  # waiting until it ends (billingRefreshInProgress). No Stop.
  #   applied: Refreshed. refused: the device refused the hand-off, by its reason_id (desktop only: the native picker
  #   reaches no route); a hand-off that carries no id_token (ciris-server < 0.5.177) is drawn by the client's own name
  #   for it, mobile.billing_refresh_node_too_old, which is no id of the device's. unknown: timed out, the write to .env
  #   failed, or the sign-in failed (BillingViewModel.onBillingRefreshFinished). A cancelled picker or browser is the
  #   person's own no: the model has it as a refusal and draws its line; the code draws nothing for it (gap
  #   renew-words-and-outcome). The via is desktop's poll (as CSD-083's hold_flow); on Android and iOS the renewal is
  #   the native picker and the .env write, and reaches no route.
  renew:
    via: {verb: GET, path: /v1/auth/oauth/handoff}
    sends: []
    row: null
    confirm: false
    in_flight: true
defs:
  no_billing: "credits = ok and credits.answer = not_here"
  unlimited:  "credits = ok and credits.answer = unlimited"
  has_balance: "credits = ok and credits.answer = balance"
  populated:  "credits = ok and credits.answer in [balance, unlimited]"
  stale:      "(credits = ok and credits.answer = expired) or (tokens = ok and tokens.billing)"
  session_dead: "tokens = ok and tokens.session"
  shop:       "not no_billing and not unlimited and not (store = ok and store.answer = none)"
  has_packages: "store = ok and store.answer = listed and store.rows"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/BillingScreen.kt
instances:
  # The session banner, first, above everything (SessionExpiredBanner, auth.session_expired).
  - {id: session_expired, primitive: FieldRow, of: tokens, present: session_dead}
  # The credits banner, above the balance: what expired, and that the session did not (mobile.billing_credential_stale).
  - {id: stale_line, primitive: FieldRow, present: stale}
  # While a renewal is out: auth.browser_signin.waiting beside a spinner.
  - {id: waiting, primitive: FieldRow, of: renew, present: "stale and renew = pending"}
  # What the last renewal came to when it did not renew (a refusal by its id, or not known).
  - {id: renew_outcome, primitive: FieldRow, present: "renew_result in [refused, unknown]"}
  # The balance block. `refused` is one state for every answer that is a no, each with its own sentence: the lapsed
  # billing credential (with the banner above), the outage, the owner's stop, a session the AI assistant did not
  # accept, the rate limiter.
  - id: account
    primitive: StateBlock
    of: credits
    states:
      idle:             "credits = idle"
      loading:          "credits = pending"
      error:            "credits = failed"
      not_on_this_node: no_billing
      refused:          "credits = ok and credits.answer in [expired, unavailable, stopped, declined, limited]"
      populated:        populated
    was:
      loading: billing_loading
      error: billing_error
      not_on_this_node: billing_not_on_this_node
  # The paid credits as the AI assistant sent them, and the free uses on their own line. Not for `unlimited`, whose
  # counts are made up.
  - {id: balance, primitive: Metric, of: credits, present: has_balance, shown: has_balance, was: text_billing_balance}
  - {id: free_uses, primitive: Metric, of: credits, present: has_balance, shown: has_balance}
  # The plan's name: "unlimited" where no credit provider is configured.
  - {id: plan, primitive: FieldRow, of: credits, present: "populated and credits.plan"}
  # What can be bought, with the store's prices. Not on a device with no AI assistant, not where nothing is billed,
  # not on a platform with no store.
  - id: packages
    primitive: StateBlock
    of: store
    present: shop
    states:
      idle:      "store = idle"
      loading:   "store = pending"
      error:     "store = failed"
      empty:     "store = ok and store.answer = listed and not store.rows"
      populated: has_packages
    was:
      empty: text_billing_no_products
  - {id: package, primitive: ItemRow, of: store, per: package, present: "shop and has_packages", was: "item_product_${product.productId}"}
  # The last purchase that was not a clean redeem: refused by the store or the redeem, or not known.
  - {id: purchase_outcome, primitive: FieldRow, present: "purchase_result in [declined, unknown]"}
  # The platform store's purchase sheet (Google Play, the App Store): the package, its price, the account, and the
  # store's own Buy and cancel. Drawn by the store over the app, not by this client: its tags are the model's and are
  # in no tree a flow reads, on any platform (§2.1, "The store's sheet is modelled, and no flow reaches it").
  - id: store
    primitive: ConfirmSheet
    while: "shop and has_packages"
    confirm:
      - issue: purchase
        on_ok:      [{ask: credits}]
        on_refused: [{set: {purchase_result: declined}}]
        on_fail:    [{set: {purchase_result: unknown}}, {ask: credits}]
    cancel: []
  # The build's version at the foot of the page.
  - {id: version, primitive: FieldRow}
```

```yaml csd:acts
acts:
  # Not a press: the screen asks when it opens (CIRISApp.kt, Screen.Billing -> LaunchedEffect -> loadBalance).
  - {id: entry, present: "credits = idle", effect: [{ask: credits}, {ask: tokens}, {ask: store}]}
  # Not a press: the token layer changes a flag and the view model takes it (the two collectors).
  - {id: tokens_change, present: "tokens in [ok, failed]", effect: [{ask: tokens}]}
  # The packages header's Refresh: asks the balance again. A spinner stands in its place while the balance is out, and
  # it is not drawn on a device with no AI assistant.
  - {id: refresh, present: "credits in [ok, failed] and not no_billing", effect: [{ask: credits}]}
  # The session banner's door: the shell's sign-in (Login on a desktop; on a phone, the sign-in sheet over the app,
  # CIRISApp.kt sessionEndedOnPhone).
  - {id: sign_in_again, present: session_dead, effect: [{leave: true}]}
  # The credits banner's button: renew the billing credential, and nothing about the session. Off while a renewal is
  # out, with the waiting line beside it (CirisButton passes `enabled` to its tag's handler).
  - id: refresh_signin
    present: stale
    enabled: "renew != pending"
    reason: auth.browser_signin.waiting
    effect:
      - {set: {renew_result: none}}
      - issue: renew
        on_ok:      [{ask: tokens}, {ask: credits}]
        on_refused: [{set: {renew_result: refused}}]
        on_fail:    [{set: {renew_result: unknown}}, {ask: tokens}]
    was: [btn_billing_refresh_signin, btn_billing_refresh_signin_text, btn_billing_refresh_signin_waiting]
    was_why: "the banner's button, its sentence and its waiting note are one shared component (BillingCredentialBanner) whose tags are all built from the button's tag; the sentence and the note are not controls (stale_line and waiting here)"
  # A package's Buy: the store's sheet over the app. The money is taken only at that sheet's confirm.
  - {id: buy, per: package, present: "shop and has_packages", effect: [{set: {purchase_result: none}}, {open: store}], was: "btn_buy_${product.productId}"}
```

**Reading the blocks.** The balance block is in one state. While the read is
out it is loading; a read with no answer is the error block; a device with no AI
assistant is the not-on-this-device block, with nothing to buy; any no from the
AI assistant is the refused block, with its own sentence; an answer is the
balance. The balance is the paid credits as sent, with the free uses on a line of
their own and the plan named. Where no credit provider is configured the AI
assistant answers with made-up counts and the plan `unlimited`: the screen draws
the plan and no number (L4), and nothing to buy, since nothing is billed there.

Two banners sit above the balance, and they are told apart. The session banner
is drawn only when the token layer says the SESSION is dead, and its button is
the shell's sign-in. The credits banner is drawn when the billing credential has
lapsed: the balance read answered `billing_auth_expired` after one silent
renewal, or the token layer says so. Its button renews that credential and
leaves the session alone; while the renewal runs it is off and says it is
waiting. A renewal that fails says how, by the device's reason id where there is
one; one that succeeds reads the flags and the balance again.

A purchase takes two steps, and the second is the store's. Buy opens the
store's sheet, which shows the package, its price and the account and has its
own Buy and cancel. Its confirm is the step that takes the money, so the write
is confirmed (L6) and nothing else sends it. A refusal is a line on the page
that says whose no it was: the store's, when nothing was charged, or the
redeem's, when the payment was taken and the credits were not added. A purchase
whose redeem got no answer says the outcome is not known and asks the balance
again, since the credits may already be there. Nothing on this screen
undoes a purchase, and the card draws no copy that says one can be.

**The back arrow is a draft.** The fence below is not checked by the gate, which
reads only the `id:` it names.

```yaml csd5-draft
acts:
  # BillingScreen.kt: the arrow is ScreenTopBar's navigationIcon, on a window that is not compact. Inside the shell
  # ScreenTopBar draws no navigationIcon (ui/shell/ScreenTopBar.kt:84-106), and this screen is drawn only inside the
  # shell (CIRISApp.kt `showSidebar`: only Startup, Login, MeshUpgraded, Setup and ServerConnection are drawn
  # without it), so the arrow is never drawn. The shell's own back leaves.
  - {id: back, effect: [{leave: true}]}
```

*Why it is a draft.* `btn_billing_back` is in the Kotlin, so the model must
account for it, and it is drawn in no state a person can reach: as a gated act it
would be an instance that is never present. *Whose the mismatch is.* The
client's: the arrow is code that cannot run. *What moves it.* Nothing moves it
into the gated blocks. Deleting the arrow from `BillingScreen.kt` deletes this
fence with it.

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin (or the iOS app's Swift) does something
other than what §2 and §2.1 say, with a pattern that holds while it is so.
`check_csd_code_gaps.py` fails when an entry's pattern stops holding, so closing
a gap means deleting its entry in the same commit.

```yaml csd:code_gaps
- id: not-here-decided-by-mode
  card: 'the not-on-this-device block (billing_not_on_this_node) is the answer of a device with no AI assistant: the balance read answered with a bare 404'
  code: 'getCredits raises RouteNotOnThisHost from the probed mode before asking (nodeSkip), so a device the probe calls a bare node never sends the read, and a 404 on a device the probe calls an AI assistant is drawn as a read that failed'
  issue: 'CIRISClient#679'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'if \(nodeSkip\(method\)\) throw RouteNotOnThisHost\("/v1/api/billing/credits"\)'
- id: minus-one-is-sign-in
  card: 'a read with no answer is the error block (mobile.state_read_failed), a no from the AI assistant is the refused block with its own sentence, and `unlimited` draws the plan and no number'
  code: 'each of them sets the balance to -1, which the balance card draws as mobile.login_signin_provider with the provider cut out ("Sign in with "); the failure itself is only a transient snackbar. The error block (billing_error) is never drawn. The lapsed billing credential (401 after the retry) sets nothing, so the balance last drawn stays under the credits banner as if it were this answer'
  issue: 'CIRISClient#679'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/BillingScreen.kt
  open_while: 'localizedString\("mobile\.login_signin_provider"\)\.replace\("\{provider\}", ""\)'
- id: balance-summed
  card: 'the balance is the paid credits as the AI assistant sent them (credits_remaining); the free uses are a line of their own, and the plan is named'
  code: 'loadBalance adds credits_remaining, free_uses_remaining and daily_free_uses_remaining into one number, drawn as "N credits" (English, built in code), with no free-use line and no plan'
  issue: 'CIRISClient#679'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/BillingViewModel.kt
  open_while: 'val totalCredits = creditStatus\.creditsRemaining \+'
- id: refusals-drawn-as-failed
  card: 'the AI assistant''s no is the balance block''s refused state, each with its own sentence: the outage (503, detail.error billing_unavailable: the balance is unchanged), the owner''s stop (423, detail.kind stopped_by_owner), the rate limiter (429, error rate_limit_exceeded)'
  code: 'getCredits throws on every status but 2xx with the status alone in the message and never reads the body, so each is drawn as a read that failed: the balance card''s "Sign in with " and a snackbar "Failed to load balance: API error: HTTP 503" (or 423, or 429), in English'
  issue: 'CIRISClient#679'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'getCreditsV1ApiBillingCreditsGet\(authHeader\(\)\)\s*logDebug\(method, "Response: status=\$\{response\.status\}"\)\s*if \(!response\.success\) \{\s*logError\(method, "API returned non-success status: \$\{response\.status\}"\)\s*throw RuntimeException\("API error: HTTP \$\{response\.status\}"\)'
- id: any-401-is-billing
  card: 'only a 401 whose detail.error is billing_auth_expired is the billing credential (the credits banner); a 401 for the SESSION (detail "Invalid session token" and the like) is the refused block, and the session''s own door is the session banner'
  code: 'isAuthFailure takes any message with "401" in it for the billing credential, so a session the AI assistant refused is answered with a billing renewal, a second ask and the credits banner'
  issue: 'CIRISClient#679'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/BillingViewModel.kt
  open_while: 'return msg\.contains\("401"\) \|\| msg\.contains\("Unauthorized", ignoreCase = true\)'
- id: loading-not-drawn
  card: 'each time the screen opens it has asked nothing yet, and while the balance read is out the block is loading and nothing of an earlier answer is drawn as the answer (CSD/5 L3)'
  code: 'the view model is the app''s (CIRISApp.kt, viewModel { BillingViewModel(...) }), so the last visit''s balance is drawn until this visit''s read lands; while a read is out only Refresh turns into a small untagged spinner, and the loading tag (billing_loading) is drawn only while the package list is empty'
  issue: 'CIRISClient#679'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/BillingScreen.kt
  open_while: 'if \(isLoading && products\.isEmpty\(\)\)'
- id: packages-not-the-stores
  card: 'the packages and their prices are what the platform store sells (Google Play''s product query, the App Store''s product list), "No products available" when it lists none, and no packages at all on a platform with no store (desktop, web; section 5)'
  code: 'the list is DEFAULT_PRODUCTS, three packages with US-dollar prices and English descriptions compiled into the view model, replaced only by an empty list on a bare node; the Play list BillingManager queries (androidApp) and the StoreKit list (iosApp) are never joined to it, and on desktop the packages are drawn and a press answers "In-app purchases not available on this platform"'
  issue: 'CIRISClient#679'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/BillingViewModel.kt
  open_while: 'MutableStateFlow<List<CreditProduct>>\(DEFAULT_PRODUCTS\)'
- id: unlimited-offers-buy
  card: 'where no credit provider is configured (plan unlimited) nothing is billed, and the screen offers nothing to buy'
  code: 'the packages and their Buy buttons are drawn, and a press answers with an English snackbar, "You have unlimited credits (BYOK mode)"'
  issue: 'CIRISClient#679'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/BillingViewModel.kt
  open_while: '"You have unlimited credits \(BYOK mode\)"'
- id: purchase-outcome-not-said
  card: 'a purchase the store or the redeem refused, and one whose redeem got no answer, are each a line on the page that says which (txt_billing_purchase_outcome): the store''s no (nothing charged) and the redeem''s no (charged, not credited) are told apart, and the one with no answer asks the balance again'
  code: 'every purchase error is a transient snackbar of English built in code ("Purchase failed: ...", "Verification failed: ..."), with the store''s no, the redeem''s no and no answer told apart by nothing, so a payment taken and not credited reads "Purchase failed"; no failure asks the balance again; the success message is set and never drawn; a press while a purchase is out is ignored with nothing drawn, and on Android a purchase the store holds as pending sends no result, so every later Buy is ignored until it clears; on iOS a pending purchase is drawn as "Purchase failed: Purchase pending approval"; before the store opens, a press with no valid token answers "Please sign in to make purchases"'
  issue: 'CIRISClient#679'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/BillingViewModel.kt
  open_while: '_errorMessage\.value = "Purchase failed: \$error"'
- id: ios-paid-purchase-not-redeemed-again
  card: 'a purchase the store has taken and whose redeem was refused or got no answer is redeemed again, so money taken is not left without its credits (Android does it when the app resumes, BillingManager.processPendingPurchases from MainActivity.onResume)'
  code: 'on iOS a transaction whose redeem failed (success false, a 401, a 5xx, no answer) is left unfinished (StoreKitManager.purchase finishes only on success), and the Transaction.updates listener, which StoreKit hands unfinished and later-approved (Ask to Buy) transactions on a later launch, only records the product id; nothing iterates Transaction.unfinished. So nothing in this app redeems it again, on this or a later launch: the payment is taken and, unless the first redeem landed unanswered, the credits are not added. Whether the billing service credits it from Apple''s own server notifications is not visible from this repo'
  issue: 'CIRISClient#629'
  where: client/iosApp/iosApp/StoreKitManager.swift
  open_while: 'The app should handle pending transactions on next launch'
- id: row-tap-buys
  card: 'Buy is the one control that opens the store''s sheet; a package''s row is shown, not pressed'
  code: 'the whole ProductCard is clickable and its tap does what Buy does'
  issue: 'CIRISClient#679'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/BillingScreen.kt
  open_while: 'testableClickable\("item_product_\$\{product\.productId\}"\)'
- id: renew-words-and-outcome
  card: 'while a renewal is out the banner says what this device is waiting for, on its platform; a renewal that did not renew is a line on the page (txt_billing_renew_outcome)'
  code: 'the waiting line is auth.browser_signin.waiting ("Finish signing in with Google in your browser") on every platform, though on Android and iOS the renewal is the native picker and on iOS it is Apple''s; how a renewal failed is a transient snackbar, and a cancelled sign-in draws nothing'
  issue: 'CIRISClient#679'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/components/BillingCredentialBanner.kt
  open_while: 'localizedString\("auth\.browser_signin\.waiting"\)'
- id: parts-untagged
  card: 'the balance block is state_billing_account and its value is its state; the free uses are stat_billing_free_uses, the plan txt_billing_plan, the package list state_billing_packages with a row row_billing_package.<id>; the outcome lines are txt_billing_purchase_outcome and txt_billing_renew_outcome; the banners'' sentences are txt_billing_session_expired, txt_billing_stale_line and txt_billing_waiting'
  code: 'the free uses, the plan and the two outcome lines have no tag, because nothing draws them (gaps balance-summed, purchase-outcome-not-said, renew-words-and-outcome); a package''s row is tagged item_product_<id>'
  issue: 'CIRISClient#679'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/BillingScreen.kt
  open_until: '(?s)\A(?=.*state_billing_account)(?=.*stat_billing_free_uses)(?=.*txt_billing_plan)(?=.*state_billing_packages)(?=.*row_billing_package)(?=.*txt_billing_purchase_outcome)(?=.*txt_billing_renew_outcome)'
- id: ios-purchase-names-no-account
  card: 'a purchase redeemed later is credited to the account that bought it'
  code: 'StoreKitManager.purchase gives StoreKit no appAccountToken, so a transaction left unfinished says nothing about who bought it, and a later redeem would credit whoever is signed in then'
  issue: 'CIRISClient#679'
  where: client/iosApp/iosApp/StoreKitManager.swift
  open_until: 'appAccountToken'
```

**Strings these need that the English bundle does not hold.** A sentence for
each refusal of the balance read: the outage (the billing service could not be
reached, the balance is unchanged), a session the AI assistant did not accept,
the rate limiter. A line for the free uses left, and one for a plan. The
purchase's outcome lines (the store's no, with nothing charged; the redeem's
no, with the payment taken and the credits not added; not known, with the
balance being read again). A waiting line for the
native picker, by platform. Strings that exist and fit: `mobile.state_loading`,
`mobile.state_read_failed` and `mobile.state_read_failed_body` for the balance
block's loading and error; `mobile.billing_not_on_this_node`;
`notice.stop.text` for the owner's stop; `auth.session_expired` and
`mobile.adapter_sign_in` for the session banner; `mobile.billing_credential_stale`
and `mobile.billing_credential_refresh` for the credits banner;
`mobile.billing_refresh_node_too_old`, `mobile.billing_refresh_write_failed`,
`mobile.billing_refresh_failed` and `auth.browser_signin.timed_out` for a
renewal that did not renew; `mobile.billing_no_products` for an empty store.

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| balance, free uses, plan | `GET /v1/api/billing/credits` | **CIRISAgent** (`routes/billing.py:30, 643` at v3.0.13) | live on the agent — generated SDK `getCreditsV1ApiBillingCreditsGet` (`CIRISApiClient.kt:10947`). The doubled `api` segment is real: the router's prefix is `/api/billing`, mounted at `/v1`. |
| redeem a Play purchase | `POST /v1/api/billing/google-play/verify` | CIRISAgent (`routes/billing.py:983`) | **live** — `CIRISApiClient.verifyGooglePlayPurchase` (`CIRISApiClient.kt:10977`, generated `verifyGooglePlayPurchaseV1ApiBillingGooglePlayVerifyPost`), called from `androidApp/.../MainActivity.kt:322` after Google Play's own sheet has taken the money (`BillingManager.handlePurchase`). Android only: the write `purchase` of §2.1 |
| redeem an App Store purchase | `POST https://billing.ciris.ai/v1/user/apple-storekit/verify {transaction_id}`, bearer the Apple ID token (`CIRIS_BILLING_URL` overrides the host) | the billing service, **not this device and not its AI assistant** | **live on iOS** — `StoreKitManager.verifyWithBackend` (`iosApp/iosApp/StoreKitManager.swift`), after the App Store's sheet. The transaction is finished only after a success; one whose redeem failed is never redeemed again by this app, so the payment can be taken and the credits never added (gap `ios-paid-purchase-not-redeemed-again`) |
| the credit history | `GET /v1/api/billing/transactions?limit&offset` | CIRISAgent (`routes/billing.py:878`) | live, **not called** — a generated stub exists (`BillingApi.kt:130`) and nothing in `shared/` uses it. The card shows a balance and no account of how it got there |
| start a non-Play purchase | `POST /v1/api/billing/purchase/initiate` | CIRISAgent (`routes/billing.py:727`) | live, **not called** (stub `BillingApi.kt:167`) — the Portal/Stripe leg; nothing in `shared/` or `androidApp/` reaches it |
| poll that purchase | `GET /v1/api/billing/purchase/status/{payment_id}` | CIRISAgent (`routes/billing.py:800`) | live, **not called** (stub `BillingApi.kt:94`) |
| purchasable packages | **a compiled-in constant, not the store** | CIRISClient | live, and **two lists that never meet** — see below; the model's `store` read is `via: none` (gap `packages-not-the-stores`) |
| anything on a node | none | — | The node serves no billing route. `getCredits` RAISES `RouteNotOnThisHost` on a node (`CIRISApiClient.kt:10943`) and the card renders `ReadFailureBlock` (`BillingScreen.kt:146-155`: `billing_not_on_this_node`), never a synthesised balance. The model has it as the bare 404 (gap `not-here-decided-by-mode`) |
| a 503 from the credit service | `GET /v1/api/billing/credits` → 503 `billing_unavailable` (`routes/billing.py:615-623`) | CIRISAgent | **an outage, never a sign-in:** no token refresh and no "session expired" for an outage that is not the person's (`BillingViewModel.kt:308-318`); only a 401 is auth (`isAuthFailure`, `BillingViewModelTest.loadBalance_503_isAnOutageNotAnExpiredSignIn`). It is still drawn as a read that failed, under the balance card's "Sign in with " (gaps `refusals-drawn-as-failed`, `minus-one-is-sign-in`) |
| a 401 from the credit service | `GET /v1/api/billing/credits` → 401 `billing_auth_expired` (`routes/billing.py`, `_AUTH_FAILURE_CATEGORIES`); the agent also writes `<CIRIS_HOME>/.token_refresh_needed` (`token_handshake.py`) | CIRISAgent | **the billing credential, not the session (CIRISClient#171):** the Google ID token at the hosted proxy. `TokenManager.onBillingCredentialRejected` → `billingCredentialStale` → `BillingViewModel.onBillingCredentialStale` → the credits banner (`BillingViewModelTest.loadBalance_401Error_retryAlsoFails_isABillingStateNotASessionOne`, `TokenManagerCredentialSplitTest`). The session's `on401Error` / `needsInteractiveLogin` path is untouched |
| renew the billing credential (desktop) | `GET /v1/auth/oauth/{provider}/login?app_nonce=` in the browser, then `GET /v1/auth/oauth/handoff?app_nonce=&allow_unbound=` on the **node** (CSD-081 row), then `.env` + `.config_reload` | CIRISServer (hand-off) · CIRISAgent (`.env` reader) · CIRISClient (the write) | **live (CIRISClient#172):** `refreshBillingCredentialFromBrowser` (`BillingCredentialRefresh.kt`) takes the hand-off's `id_token` (ciris-server 0.5.177+, CIRISServer#434) and writes it to `CIRIS_BILLING_GOOGLE_ID_TOKEN` through `EnvFileUpdater` (`BillingCredentialRefreshTest`). The same write happens on every existing-user desktop Google sign-in. **No silent path exists:** the node asks Google for `access_type=offline` and discards the `refresh_token` it gets back (`src/auth/oauth.rs` `exchange_google` reads only `access_token` + `id_token`) — `evidence/blocked_upstream.tsv` |

**The prices on screen are not the store's.** `BillingViewModel.DEFAULT_PRODUCTS`
(`viewmodels/BillingViewModel.kt:52-71` — `credits_100` $9.99/99, `credits_250`
$24.99/249, `credits_600` $59.99/599) is assigned once at `:100`; the only other
write is `onNoBillingHere` (`BillingViewModel.kt:320-325`), which empties the list
on a node. Google Play IS queried, but by a
different object outside `shared/src`:
`androidApp/src/main/kotlin/ai/ciris/mobile/billing/BillingManager.kt:114-120`
(`queryProductDetailsAsync`) holds its own `_products` with the real
`formattedPrice` (`:49-50`), and nothing in `androidApp` references
`BillingViewModel`. Two consequences: the prices drawn are the constant's, not
the store's, and `text_billing_no_products` is in practice never drawn: the
list is empty only on a bare node, where the not-on-this-device block stands in
place of the whole list. Until the two lists are joined, the `empty:` row in
`csd:states` cannot be asserted.

**Still open on the client** (each is a `csd:code_gaps` entry in §2.2). `-1`
means three things — not loaded, failed, and BYOK/unlimited
(`BillingViewModel.kt:250, 334`) — and all three render `login_signin_provider`
with the provider stripped, a broken "Sign in with " (`BillingScreen.kt:177`);
the actual error only appears in a transient snackbar (`minus-one-is-sign-in`).
`purchase_options` (`billing.py:133`) is not in `CreditStatusData`
(`CIRISApiClientProtocol.kt:275`), and the agent always sends it null; the
displayed balance adds paid, free and daily-free together
(`BillingViewModel.kt:254-256`, `balance-summed`); "credits" / "CIRIS Credits"
are English literals (`BillingScreen.kt:177, 304`). `verifyGooglePlayPurchase`
runs on a client pinned to the loopback, `http://127.0.0.1:4243` (or the
loopback backend it attached to), which forwards it to the AI assistant on this
phone (CIRISServer#1041, server 0.7.4; `androidApp/.../MainActivity.kt`,
`initBilling`), so the redeem always goes to this phone's AI assistant, whichever
device the app is showing.

**One upstream ask (CIRISAgent, not yet filed).** With no credit provider configured the agent answers
`credits_remaining=999, free_uses_remaining=999, plan_name="unlimited"`
(`billing.py:374-384`): a made-up balance the client can only defend against by
string-matching "unlimited". A typed `mode: "unlimited"` with null counts is the
ask. Billing itself stays Portal+Stripe and off-wire; nothing for CIRISServer or
CIRISConstitution.

## 4. Flow (how)

Unwritten: the free uses and the plan are not drawn (gap `parts-untagged`). A purchase cannot
be driven in a flow anyway — Buy opens the platform store's sheet, which no tag
reaches (§2.1) — so this card's flow will always stop at the balance, the package
list and Buy, and on a phone with a real store account it must not press Buy. Every `where:` and every branch in §2.1 is **read from
source** (CIRISAgent v3.0.13, CIRISServer v0.7.5, the Kotlin and the iOS Swift at
this commit); none has been observed on a node.

## 5. QA plan

**Platforms.** Android and iOS carry the store integration; desktop and web show
the balance and no purchase path (today desktop still draws the packages and
answers Buy with "In-app purchases not available on this platform", gap
`packages-not-the-stores`). **And a node build**, which is the run that
shows the card's not-on-this-node state (§2).

**Not tested here.**
* The purchase itself. It leaves the app.
* That the balance is correct. That is the agent's claim; the CSD asserts what is
  rendered.

**Where it lives, as ruled.** **Me › Billing** (CSD-149 §2.7, §2.8: what a
person pays is about the person). This card first recommended a place beside
the account under the AI assistant; CSD-149 records that it was overruled. CC
3.3.10 puts payment-processor data outside the envelope entirely, so no
`cohort_scope` makes it a fact about one circle, and it is under no circle now.
The not-on-this-device state is kept rather than marking the entry `agentOnly`,
for the reason CSD-054 §5 gives: the entry is drawn on every device
(`ShellEntry.ME_BILLING` names no agent-only card).
