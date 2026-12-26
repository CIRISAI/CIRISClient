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
    renders: "Credits: 250 — the paid credits as the AI assistant sent them, large, at the top; nothing is added to them (mobile.billing_credits)"
    tag: "stat_billing_balance"
  - ceg: x_private:free_uses_remaining
    use: display-only
    type: int
    example: 3
    renders: "Free uses left: 3 — a line of its own, with 'Daily free uses left: 2' under it when the AI assistant sends that count (mobile.billing_free_uses, mobile.billing_daily_free_uses)"
    tag: "stat_billing_free_uses"
  - ceg: x_private:plan_name
    use: display-only
    type: string
    example: "Starter"
    renders: "Plan: Starter — or nothing at all when no plan is named; for the plan `unlimited` a sentence that says there is nothing to buy, and no number (mobile.billing_plan, mobile.billing_plan_unlimited)"
    tag: "txt_billing_plan"
  - ceg: x_private:credit_product
    use: display-only
    type: "list[string]"
    example: ["500 credits — $4.99"]
    renders: "one package per row: the name, the description and the price the platform's store sent (Google Play's product query, the App Store's product list), never a price from the code — see §3"
    tag: "row_billing_package.*"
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
`TokenManager.billingCredentialStale` is its own flag, `BillingState.credentialStale` its own state, and the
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

**The tags the screen draws** (`BillingScreen.kt`): `btn_billing_back`
(never drawn inside the shell, §2.1), `btn_billing_refresh`,
`txt_billing_version`; the balance block `state_billing_account`, whose value is
its state, with `state_billing_account__loading`, `__refused`, `__error` or
`__not_on_this_node` in it, or `stat_billing_balance`, `stat_billing_free_uses`
and `txt_billing_plan`; the package list `state_billing_packages`, the same way,
with `__loading`, `__error` or `__empty`, or per package
`row_billing_package.<id>` (shown, not pressed) and `btn_billing_buy.<id>`; the
two outcome lines `txt_billing_purchase_outcome` and `txt_billing_renew_outcome`;
the session banner's `txt_billing_session_expired` and
`btn_billing_sign_in_again`; and the credits banner's `txt_billing_stale_line`,
`txt_billing_waiting` and `btn_billing_refresh_signin` with `_text` and
`_waiting` (`BillingCredentialBanner.kt`). Where Refresh or Buy is off, its
reason stands under `btn_billing_refresh__reason` and `btn_billing_buy__reason`.
§2.1 says which instance each one is.

```yaml csd:states
populated: {tag: "stat_billing_balance", renders: "the balance, the free uses, the plan where one is named, and the packages the store sells"}
empty:     {tag: "state_billing_packages__empty", renders: "No products available — the store listed no packages"}
loading:   {tag: "state_billing_account__loading", renders: "the balance block's loading, with nothing of an earlier answer drawn"}
error:     {tag: "state_billing_account__not_on_this_node", renders: "This device doesn't handle billing. There is no balance here and nothing to buy. — NOT a zero balance (mobile.billing_not_on_this_node)"}
```

**On a node the card shows an error, never a balance.** A synthesised "free /
no billing" response (a real-looking balance of zero with `hasCredit = true`)
would be a manufactured fact presented as the host's answer. So the balance is
asked on every device, and the bare 404 of a device with no AI assistant is
drawn as its own state (§3). The same repo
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
device, whatever the probe calls it (`CIRISApiClient.getCredits`), and the
answer decides. A device with no AI assistant answers a bare 404, and the screen
draws the not-on-this-device block: the read's `not_here` answer in the model (as
CSD-016 §2.1 does).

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
code gap of this card either. **What a flow can drive:** the balance block,
Refresh, and the two banners and their buttons; on a phone also the package rows
and Buy (a desktop has no store and draws neither).
**What it cannot:** anything from the store's sheet on: its confirm, its cancel,
and the three outcomes of `purchase`. Their cases stay uncovered by this runner;
they are proved, if at all, with the stores' own test tooling (a Play licence
tester, StoreKit testing in Xcode), outside it. A flow on a phone signed in to a
real store account must not press Buy. One step of the code also comes before
the sheet and is not modelled: the press first asks the token layer for a
provider token the redeem can use (twice, two seconds apart). Without one the
store is not opened, and the outcome line says that nobody was charged and what a
purchase needs (`mobile.billing_purchase_sign_in_first`).

```yaml csd:inputs
local:
  # What the store or the redeem answered last (BillingViewModel.handlePurchaseResult): about the purchase just made, or
  # about an earlier payment that was redeemed again. Every answer sets it, so a later one takes the place of the one
  # before; a store sheet that was closed leaves it, and the next Buy resets it. With two payments that wait for their
  # credits it is the last answer's line: the warning about one can go while that one is still not credited. It outlives
  # the visit, because a payment that was taken and not credited stays so. Only `credited` goes with the visit, once the
  # balance can't be the old one any more (reads.credits). `declined` and not `refused`: the store's no and the redeem's
  # `error` are sentences, not ids (routes/billing.py:1072-1077).
  # Each value is more than one thing, and the line says which, by the sentence it carries.
  #   credited: the payment was taken and the credits were added, with their number (the redeem's credits_added,
  #     mobile.billing_purchase_credited_count), or without one where the redeem names none
  #     (mobile.billing_purchase_credited). The redeem's new_balance is not drawn: the balance is the read's.
  #   declined: the STORE's no, nothing was charged (mobile.billing_purchase_not_taken; _sign_in_first where the store
  #     was not even opened), or the REDEEM's no after the store took the payment, the credits were not added
  #     (mobile.billing_purchase_not_credited; that includes the billing service being unreachable, which the AI
  #     assistant answers 200 success false, :1072-1074). The second never says the purchase was declined.
  #   unknown: the payment was taken and the redeem got no answer (mobile.billing_purchase_credit_unknown), or the
  #     store did not say whether it took one (mobile.billing_purchase_store_silent). A purchase the store holds as
  #     pending is neither, and isn't modelled apart: its line is mobile.billing_purchase_pending.
  purchase_result: {type: enum, values: [none, credited, declined, unknown]}
  # What the last renewal of the billing credential came to, when it did not renew it. Reset by the next press.
  # `refused` is the device's refusal of the hand-off, by its reason_id (BillingCredentialRefreshOutcome.Refused): the
  # bundle's sentence for that id, or mobile.billing_refresh_not_done.
  renew_result: {type: enum, values: [none, refused, unknown], keyed_on: reason_id}
reads:
  # GET /v1/api/billing/credits, the AI assistant's (CIRISAgent v3.0.13 routes/billing.py:643-724; the router's prefix
  # is /api/billing, :30, mounted under /v1, app.py:361-364, :392; AuthObserverDep, the lowest role). The app sends it to
  # the device, which passes every route it does not serve to its AI assistant (CIRISServer v0.7.5
  # src/compose.rs:1612-1625). Asked on every device, when the screen opens and on Refresh (BillingViewModel.loadBalance),
  # and twice after a purchase that was credited or may have been: at once, and 20 s later (KEPT_BALANCE_MS). The AI
  # assistant answers from a copy of the billing service's answer for 15 s, a redeem leaves that copy as it is, and a read
  # that was out during the redeem may take 5 s (CIRISAgent v3.1.1 resource_monitor/ciris_billing_provider.py:54,
  # :396-400, :660-664; routes/billing.py:548). So the first of the two, and a Refresh or a new visit before the second,
  # can still give the balance from before the redeem.
  #   balance: 200 CreditStatusResponse (billing.py:125-134): credits_remaining, free_uses_remaining,
  #     daily_free_uses_remaining, plan_name. From the hosted billing provider (plan "CIRIS Mobile", :627-640), the
  #     one-free-use provider (plan "free", :387-411) or the billing backend in server mode (plan as it sends it,
  #     possibly none, :442-456).
  #   unlimited: 200 with credits_remaining 999, free_uses_remaining 999, plan_name "unlimited" when no credit
  #     provider is configured (:374-384, :672-679). The counts are made up (§3, the upstream ask); the plan names it.
  #     From 3.1.3 on `metered: false` says it, whatever the plan is called, and `metered: true` says the opposite.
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
  #     brain" (src/proxy.rs:126-129).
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
  # What the platform store sells: Google Play's product query (BillingManager.queryProducts, androidApp), the App
  # Store's product list (StoreKitManager, iosApp), asked for this page through PurchaseLauncher.loadProducts. No route of
  # this device. Names, descriptions and prices are the store's own. `none` is a platform with no store (desktop, web).
  # `failed`: the store said it can't answer, or said nothing for 30 s (BillingViewModel.STORE_ANSWER_MS).
  store:
    via: local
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
  #   applied: the store took the money and the redeem answered success (credits_added, new_balance). The line says so,
  #     and the balance is asked again.
  #   refused: the store declined (nothing charged), or, after the store took the money, the redeem answered success
  #     false or a 401 (charged, not credited). See purchase_result.
  #   unknown: the store took the money and the redeem got no answer (a timeout, a 5xx, the device's 502), or the store
  #     did not say whether it took any. The credits may or may not have been added: the balance is asked again.
  # A payment that was taken and not credited is redeemed again with no press. Android asks Play for its unconsumed
  # purchases when the app resumes (BillingManager.processPendingPurchases, from MainActivity.onResume). iOS goes through
  # Transaction.unfinished whenever a valid Apple token arrives, and when StoreKit hands a transaction over later
  # (StoreKitManager.redeemUnfinished): one is finished only once its credits are added, and it is redeemed only for the
  # account that bought it, which StoreKit keeps with it (appAccountToken). That redeem's answer is the line's too.
  # A purchase the store holds as pending (a parent's approval, a slow payment) is not modelled: it ends the press, its
  # line says that no payment has been taken yet, and it is redeemed the same way once it clears.
  # in_flight: out from the press until the store and the redeem have answered; Buy is off meanwhile and says why.
  purchase:
    via: {verb: POST, path: /v1/api/billing/google-play/verify}
    sends: []
    row: null
    way_back: none
    confirm: true
    in_flight: true
    observed_by: credits
  # A fresh provider sign-in for the billing credential, written to this install's .env with .config_reload tripped
  # (BillingCredentialRefresh.kt, adoptBillingIdToken). The native picker on Android and iOS; on desktop the browser
  # hand-off, whose id_token comes from GET /v1/auth/oauth/handoff on the device (CSD-081's row). Signs no row; a
  # renewal replaces a token and can be made again, so it takes one step. Runs past its press: the banner says it is
  # waiting until it ends (BillingState.renewing). No Stop.
  #   applied: Refreshed. refused: the device refused the hand-off, by its reason_id (desktop only: the native picker
  #   reaches no route); a hand-off that carries no id_token (ciris-server < 0.5.177) is drawn by the client's own name
  #   for it, mobile.billing_refresh_node_too_old, which is no id of the device's. unknown: timed out or the sign-in
  #   failed (mobile.billing_refresh_not_done), or the write to .env failed (mobile.billing_refresh_not_saved)
  #   (BillingState.kt, BillingCredentialRefreshOutcome.lineKey). A cancelled picker or browser is the person's own no:
  #   the model has it as a refusal, and its line is mobile.billing_refresh_cancelled. The via is desktop's poll (as
  #   CSD-083's hold_flow); on Android and iOS the renewal is the native picker and the .env write, and reaches no route.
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
  # While a renewal is out, what this device waits for, beside a spinner: auth.browser_signin.waiting where the browser
  # signs in, mobile.billing_refresh_waiting with the provider's name on a phone, whose own picker does.
  - {id: waiting, primitive: FieldRow, of: renew, present: "stale and renew = pending"}
  # What the last renewal came to when it did not renew (a refusal by its id, or not known).
  - {id: renew_outcome, primitive: FieldRow, present: "renew_result in [refused, unknown]"}
  # The balance block. `refused` is one state for every answer that is a no, each with its own sentence: the lapsed
  # billing credential (mobile.billing_balance_needs_sign_in, with the banner above), the outage
  # (mobile.billing_unavailable), the owner's stop, a session the AI assistant did not accept, the rate limiter.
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
  # The paid credits as the AI assistant sent them, and the free uses on their own line. Not for `unlimited`, whose
  # counts are made up.
  - {id: balance, primitive: Metric, of: credits, present: has_balance, shown: has_balance}
  - {id: free_uses, primitive: Metric, of: credits, present: has_balance, shown: has_balance}
  # The plan's name; for "unlimited", where no credit provider is configured, a sentence that nothing is billed there.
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
  # One package, shown and not pressed: its name, its description and its price, in the store's words.
  - {id: package, primitive: ItemRow, of: store, per: package, present: "shop and has_packages", was: "row_billing_package.${product.id}"}
  # What the last answer about a purchase was: credited, refused by the store or the redeem, or not known.
  - {id: purchase_outcome, primitive: FieldRow, present: "purchase_result in [credited, declined, unknown]"}
  # The platform store's purchase sheet (Google Play, the App Store): the package, its price, the account, and the
  # store's own Buy and cancel. Drawn by the store over the app, not by this client: its tags are the model's and are
  # in no tree a flow reads, on any platform (§2.1, "The store's sheet is modelled, and no flow reaches it").
  - id: store
    primitive: ConfirmSheet
    while: "shop and has_packages"
    confirm:
      - issue: purchase
        on_ok:      [{set: {purchase_result: credited}}, {ask: credits}]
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
  # Not a press: 20 s after a purchase that was credited or may have been, the balance is asked once more, when no copy
  # of it from before the redeem is kept any more (reads.credits). Neither a Refresh nor a new visit ends the wait.
  - {id: balance_again, present: "purchase_result in [credited, unknown] and credits in [ok, failed]", effect: [{ask: credits}]}
  # Refresh in the page's bar: asks the balance and the store again. It stands and waits while either is out, and it is
  # not drawn on a device with no AI assistant.
  - {id: refresh, present: "not no_billing", enabled: "credits in [ok, failed] and not (shop and store = pending)", reason: mobile.state_loading, slots: [reason], effect: [{ask: credits}, {ask: store}]}
  # The session banner's door: the shell's sign-in (Login on a desktop; on a phone, the sign-in sheet over the app,
  # CIRISApp.kt sessionEndedOnPhone).
  - {id: sign_in_again, present: session_dead, effect: [{leave: true}]}
  # The credits banner's button: renew the billing credential, and nothing about the session. Off while a renewal is
  # out, with the waiting line beside it (on a phone mobile.billing_refresh_waiting).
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
  # A package's Buy: the store's sheet over the app. The money is taken only at that sheet's confirm. One purchase at a
  # time: while one is out every Buy is off, and one line above the packages says why for all of them.
  - id: buy
    per: package
    present: "shop and has_packages"
    enabled: "purchase != pending"
    reason: mobile.billing_purchase_running
    slots: [reason]
    effect: [{set: {purchase_result: none}}, {open: store}]
    was: {root: "btn_billing_buy.${product.id}", reason: btn_billing_buy__reason}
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
is confirmed (L6) and nothing else sends it. While one is out every Buy is off
and says why. A refusal is a line on the page
that says whose no it was: the store's, when nothing was charged, or the
redeem's, when the payment was taken and the credits were not added. A purchase
whose redeem got no answer says the outcome is not known and asks the balance
again, since the credits may already be there. Both of these, and the line for a
payment the store has not taken yet, say not to buy again. A purchase that was
credited says so too, with the number of credits, because the balance can still
be the old one for some seconds: the page asks it again by itself, and nobody is
left to buy a second time in doubt. Nothing on this screen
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

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| balance, free uses, plan | `GET /v1/api/billing/credits` | **CIRISAgent** (`routes/billing.py:30, 643` at v3.0.13) | live on the agent — generated SDK `getCreditsV1ApiBillingCreditsGet` (`CIRISApiClient.kt:10947`). The doubled `api` segment is real: the router's prefix is `/api/billing`, mounted at `/v1`. |
| redeem a Play purchase | `POST /v1/api/billing/google-play/verify` | CIRISAgent (`routes/billing.py:983`) | **live** — `CIRISApiClient.verifyGooglePlayPurchase` (`CIRISApiClient.kt:10977`, generated `verifyGooglePlayPurchaseV1ApiBillingGooglePlayVerifyPost`), called from `androidApp/.../MainActivity.kt:322` after Google Play's own sheet has taken the money (`BillingManager.handlePurchase`). Android only: the write `purchase` of §2.1 |
| redeem an App Store purchase | `POST https://billing.ciris.ai/v1/user/apple-storekit/verify {transaction_id}`, bearer the Apple ID token (`CIRIS_BILLING_URL` overrides the host) | the billing service, **not this device and not its AI assistant** | **live on iOS** — `StoreKitManager.verifyWithBackend` (`iosApp/iosApp/StoreKitManager.swift`), after the App Store's sheet. The transaction is finished only after a success. One whose redeem failed, that the app was closed on, or that was approved later is redeemed again whenever a valid Apple token arrives and when StoreKit hands it over (`redeemUnfinished`), and only for the account it was bought with (`appAccountToken`, made from the token's `sub`). Read from source and never built or run here: there is no Swift compiler on the machines that check this card |
| the credit history | `GET /v1/api/billing/transactions?limit&offset` | CIRISAgent (`routes/billing.py:878`) | live, **not called** — a generated stub exists (`BillingApi.kt:130`) and nothing in `shared/` uses it. The card shows a balance and no account of how it got there |
| start a non-Play purchase | `POST /v1/api/billing/purchase/initiate` | CIRISAgent (`routes/billing.py:727`) | live, **not called** (stub `BillingApi.kt:167`) — the Portal/Stripe leg; nothing in `shared/` or `androidApp/` reaches it |
| poll that purchase | `GET /v1/api/billing/purchase/status/{payment_id}` | CIRISAgent (`routes/billing.py:800`) | live, **not called** (stub `BillingApi.kt:94`) |
| purchasable packages | the platform's store: Google Play's `queryProductDetailsAsync`, the App Store's product list | Google Play, the App Store | live on Android and iOS — `PurchaseLauncher.loadProducts` → `BillingViewModel` (§2.1 `store`, `via: local`). The product ids are the client's; what a package is called and costs is the store's |
| anything on a node | none | — | The node serves no billing route. The card asks (`CIRISApiClient.getCredits`), gets the bare 404, and draws `state_billing_account__not_on_this_node` with nothing to buy, never a synthesised balance |
| a 503 from the credit service | `GET /v1/api/billing/credits` → 503 `billing_unavailable` (`routes/billing.py:615-623`) | CIRISAgent | **an outage, never a sign-in:** no token refresh and no "session expired" for an outage that is not the person's. The block is `refused` with a sentence of its own, which says that the balance has not changed (`mobile.billing_unavailable`; `billingAccountOf` in `BillingState.kt`, `BillingViewModelTest`) |
| a 401 from the credit service | `GET /v1/api/billing/credits` → 401 `billing_auth_expired` (`routes/billing.py`, `_AUTH_FAILURE_CATEGORIES`); the agent also writes `<CIRIS_HOME>/.token_refresh_needed` (`token_handshake.py`) | CIRISAgent | **the billing credential, not the session (CIRISClient#171):** the Google ID token at the hosted proxy. `TokenManager.onBillingCredentialRejected` → `billingCredentialStale` → `BillingViewModel.onBillingCredentialStale` → the credits banner (`BillingViewModelTest`, `TokenManagerCredentialSplitTest`). Only a 401 whose `detail.error` is `billing_auth_expired` counts (`isBillingCredentialRefusal`); any other 401 is the session's and is the refused block. The session's `on401Error` / `needsInteractiveLogin` path is untouched |
| renew the billing credential (desktop) | `GET /v1/auth/oauth/{provider}/login?app_nonce=` in the browser, then `GET /v1/auth/oauth/handoff?app_nonce=&allow_unbound=` on the **node** (CSD-081 row), then `.env` + `.config_reload` | CIRISServer (hand-off) · CIRISAgent (`.env` reader) · CIRISClient (the write) | **live (CIRISClient#172):** `refreshBillingCredentialFromBrowser` (`BillingCredentialRefresh.kt`) takes the hand-off's `id_token` (ciris-server 0.5.177+, CIRISServer#434) and writes it to `CIRIS_BILLING_GOOGLE_ID_TOKEN` through `EnvFileUpdater` (`BillingCredentialRefreshTest`). The same write happens on every existing-user desktop Google sign-in. **No silent path exists:** the node asks Google for `access_type=offline` and discards the `refresh_token` it gets back (`src/auth/oauth.rs` `exchange_google` reads only `access_token` + `id_token`) — `evidence/blocked_upstream.tsv` |

**The prices on screen are the store's.** Google Play's list
(`androidApp/.../billing/BillingManager.kt`, `queryProducts`) and the App Store's
(`iosApp/iosApp/StoreKitManager.swift`) come to the page through
`PurchaseLauncher.loadProducts`, each time it opens and on Refresh. A Play product
without a one-time offer has no price to name and is left out. No price, no
credit count and no description is written in the client.

**Still open on the client.** `purchase_options` (`billing.py:133`) is not in
`CreditStatusData` (`CIRISApiClientProtocol.kt`), and the agent always sends it
null. `verifyGooglePlayPurchase` runs on a client pinned to the loopback,
`http://127.0.0.1:4243` (or the loopback backend it attached to), which forwards
it to the AI assistant on this phone (CIRISServer#1041, server 0.7.4;
`androidApp/.../MainActivity.kt`, `initBilling`), so the redeem always goes to
this phone's AI assistant, whichever device the app is showing.

**One upstream ask (CIRISAgent, not yet filed).** With no credit provider configured the agent answers
`credits_remaining=999, free_uses_remaining=999, plan_name="unlimited"`
(`billing.py:374-384`): a made-up balance the client can only defend against by
string-matching "unlimited". A typed `mode: "unlimited"` with null counts is the
ask. Billing itself stays Portal+Stripe and off-wire; nothing for CIRISServer or
CIRISConstitution.

## 4. Flow (how)

Unwritten. A purchase cannot be driven in a flow: Buy opens the platform store's
sheet, which no tag reaches (§2.1). So this card's flow will always stop at the
balance, the package list and Buy, and on a phone with a real store account it
must not press Buy. Every `where:` and every branch in §2.1 is **read from
source** (CIRISAgent v3.0.13, CIRISServer v0.7.5, the Kotlin and the iOS Swift at
this commit); none has been observed on a node.

## 5. QA plan

**Platforms.** Android and iOS carry the store integration; desktop and web show
the balance and no purchase path. **And a node build**, which is the run that
shows the card's not-on-this-node state (§2). The iPhone half (StoreKit, the
redeem of an unfinished purchase) needs a build in Xcode and StoreKit testing;
`testing/test_store_redeem.py` only reads its source.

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
