package ai.ciris.mobile.shared.viewmodels

import ai.ciris.api.models.DocumentPayload
import ai.ciris.api.models.ImagePayload
import ai.ciris.mobile.shared.ProductInfo
import ai.ciris.mobile.shared.PurchaseLauncher
import ai.ciris.mobile.shared.PurchaseResultCallback
import ai.ciris.mobile.shared.PurchaseResultType
import ai.ciris.mobile.shared.api.*
import ai.ciris.mobile.shared.auth.BillingCredentialRefreshOutcome
import ai.ciris.mobile.shared.models.*
import ai.ciris.mobile.shared.notRedeemed
import ai.ciris.mobile.shared.redeemed
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import kotlin.test.*

/**
 * **What the money page says is what somebody answered** (CSD-056, CIRISClient#679).
 *
 * The balance is the AI assistant's paid credits, never a sum; a no is told apart from a silence; only the 401 that names
 * the billing credential opens the credits' door; and a purchase says whose answer it got, so that a payment that was
 * taken and not credited is never called a failed purchase. Nothing is bought here: the store is a stand-in.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BillingViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    // lint: test-scheduler-main -- Main is a StandardTestDispatcher: a cancelled view model's resume queues on its scheduler and never runs, so nothing leaks, and stopViewModels() would wait forever.
    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun answered(status: Int, body: String) = AnsweredError.of("API error: HTTP $status", status, body, carriedSession = true)
    private val lapsed = answered(401, """{"detail":{"error":"billing_auth_expired","message":"m","reason":"token_expired"}}""")
    private val endedSession = answered(401, """{"detail":"Invalid session token"}""")

    private fun sent(paid: Int = 50, free: Int = 10, daily: Int? = 5, plan: String? = "CIRIS Mobile") =
        CreditStatusData(hasCredit = true, creditsRemaining = paid, freeUsesRemaining = free, dailyFreeUsesRemaining = daily, totalUses = 0, planName = plan, purchaseRequired = false)

    /** A platform store that sells what it is given and records what it is asked. It never takes a payment. */
    private class StoreStandIn(var rows: List<ProductInfo> = emptyList(), var error: String? = null, var silent: Boolean = false) : PurchaseLauncher {
        val opened = mutableListOf<Pair<String, String?>>()
        val redeemedWith = mutableListOf<String>()
        var asked = 0
        override fun launchPurchase(productId: String) { opened += productId to null }
        override fun launchPurchaseWithAuth(productId: String, authToken: String) { opened += productId to authToken }
        override fun redeemUnfinished(authToken: String) { redeemedWith += authToken }
        override fun loadProducts(onResult: (List<ProductInfo>) -> Unit) { asked++; if (!silent) onResult(rows) }
        override fun getErrorMessage(): String? = error
        override fun setOnPurchaseResult(callback: PurchaseResultCallback) = Unit
    }

    private val small = ProductInfo("credits_100", "100 Credits", "For a month", "9,49 €", 9.49)

    /** The token layer as these tests need it: which token it has, and how often it was told that one was refused. */
    private class Tokens(var valid: String? = "tok") { var rejected = 0 }

    private fun viewModel(api: FakeCIRISApiClientForBilling, tokens: Tokens = Tokens()) =
        BillingViewModel(api, validToken = { tokens.valid }, credentialRejected = { tokens.rejected++ })

    private val BillingViewModel.failure get() = assertIs<BillingAccount.NotRead>(state.value.account).failure

    // ── The balance ─────────────────────────────────────────────────────────

    // csd-case: CSD-056 credits.answer=balance
    @Test
    fun theBalanceIsThePaidCreditsAsSentAndTheFreeUsesStandApart() = runTest(testDispatcher) {
        val vm = viewModel(FakeCIRISApiClientForBilling(sent(paid = 50, free = 10, daily = 5)))
        vm.enter(null)
        assertEquals("loading", vm.state.value.account.word, "nothing is drawn as a balance before the answer")
        advanceUntilIdle()

        val read = assertIs<BillingAccount.Read>(vm.state.value.account)
        assertEquals(listOf<Int?>(50, 10, 5), read.credits.run { listOf(creditsRemaining, freeUsesRemaining, dailyFreeUsesRemaining) }, "nothing is added up")
        assertFalse(read.unlimited)
    }

    // csd-case: CSD-056 credits.answer=unlimited
    @Test
    fun whereNothingIsBilledThereIsNothingToBuy() = runTest(testDispatcher) {
        val vm = viewModel(FakeCIRISApiClientForBilling(sent(paid = 999, free = 999, daily = 0, plan = "unlimited")))
        vm.enter(StoreStandIn(listOf(small)))
        advanceUntilIdle()

        assertTrue(assertIs<BillingAccount.Read>(vm.state.value.account).unlimited)
        assertFalse(vm.state.value.shop, "no package and no Buy where nothing is billed")
    }

    // csd-case: CSD-056 credits=failed
    @Test
    fun aReadWithNoAnswerIsAFailureAndNoBalance() = runTest(testDispatcher) {
        val vm = viewModel(FakeCIRISApiClientForBilling(getCreditsException = RuntimeException("Connection refused")))
        vm.enter(null)
        advanceUntilIdle()

        assertIs<ReadFailure.Failed>(vm.failure)
        assertEquals("error", vm.state.value.account.word)
        assertFalse(vm.state.value.stale, "a silence is no sign-in that lapsed")
    }

    // csd-case: CSD-056 credits.answer=unavailable
    // csd-case: CSD-056 credits.answer=stopped
    // csd-case: CSD-056 credits.answer=limited
    @Test
    fun everyNoHasItsOwnSentence() = runTest(testDispatcher) {
        val sentences = mapOf(
            answered(503, """{"detail":{"error":"billing_unavailable","message":"m"}}""") to "mobile.billing_unavailable",
            answered(423, """{"detail":{"kind":"stopped_by_owner","message":"stopped","since":"2026-12-24T10:00:00Z"}}""") to RefusedText.STOPPED,
            answered(429, """{"error":"rate_limit_exceeded","detail":"Too many requests"}""") to RefusedText.TOO_MANY_REQUESTS,
        )
        for ((answer, sentence) in sentences) {
            val tokens = Tokens()
            val vm = viewModel(FakeCIRISApiClientForBilling(getCreditsException = answer), tokens)
            vm.enter(null)
            advanceUntilIdle()
            assertEquals(sentence, assertIs<ReadFailure.Refused>(vm.failure, "HTTP ${answer.status}").textKey)
            assertEquals("refused", vm.state.value.account.word)
            assertEquals(0, tokens.rejected, "HTTP ${answer.status} is no lapsed credential, so nothing is renewed for it")
        }
        // A 503 that names no outage is a read that failed: nothing says that the balance is unchanged.
        val vm = viewModel(FakeCIRISApiClientForBilling(getCreditsException = answered(503, """{"detail":"Credit check failed"}""")))
        vm.enter(null)
        advanceUntilIdle()
        assertIs<ReadFailure.Failed>(vm.failure)
    }

    // csd-case: CSD-056 credits.answer=expired
    @Test
    fun theLapsedBillingCredentialIsRenewedOnceAndThenSaidAsACreditsState() = runTest(testDispatcher) {
        val tokens = Tokens()
        val api = FakeCIRISApiClientForBilling(getCreditsException = lapsed)
        val vm = viewModel(api, tokens)
        vm.enter(null)
        advanceUntilIdle()

        assertEquals(2, api.getCreditsCallCount, "asked, renewed silently, asked once more")
        assertEquals(1, tokens.rejected)
        assertTrue(vm.state.value.stale, "the credits' banner and its door")
        assertFalse(vm.state.value.sessionExpired, "never the session's (CIRISClient#171)")
        assertEquals("mobile.billing_balance_needs_sign_in", assertIs<ReadFailure.Refused>(vm.failure).textKey)

        api.getCreditsException = null
        vm.refresh()
        advanceUntilIdle()
        assertFalse(vm.state.value.stale, "the balance is read, so the credential counts")
    }

    @Test
    fun aSilentRenewalThatWorksIsNotSeen() = runTest(testDispatcher) {
        val api = FakeCIRISApiClientForBilling(sent(paid = 7), getCreditsException = lapsed)
        val vm = BillingViewModel(api, validToken = { null }, credentialRejected = { api.getCreditsException = null })
        vm.enter(null)
        advanceUntilIdle()

        assertEquals(7, assertIs<BillingAccount.Read>(vm.state.value.account).credits.creditsRemaining)
        assertFalse(vm.state.value.stale)
    }

    // csd-case: CSD-056 credits.answer=declined
    @Test
    fun aRefusedSessionIsNotTheBillingCredential() = runTest(testDispatcher) {
        val tokens = Tokens()
        val api = FakeCIRISApiClientForBilling(getCreditsException = endedSession)
        val vm = viewModel(api, tokens)
        vm.enter(null)
        advanceUntilIdle()

        assertEquals(RefusedText.SESSION_ENDED, assertIs<ReadFailure.Refused>(vm.failure).textKey)
        assertFalse(vm.state.value.stale, "a 401 that doesn't name billing_auth_expired is the session's")
        assertEquals(0, tokens.rejected)
        assertEquals(1, api.getCreditsCallCount, "and nothing is asked twice for it")
    }

    // csd-case: CSD-056 credits.answer=not_here
    @Test
    fun aDeviceWithoutAnAssistantHasNoBalanceAndNoShop() = runTest(testDispatcher) {
        val vm = viewModel(FakeCIRISApiClientForBilling(getCreditsException = answered(404, "")))
        vm.enter(StoreStandIn(listOf(small)))
        advanceUntilIdle()

        assertIs<ReadFailure.NotOnThisNode>(vm.failure)
        assertTrue(vm.state.value.noBilling)
        assertFalse(vm.state.value.shop)
    }

    // ── A visit ─────────────────────────────────────────────────────────────

    @Test
    fun aVisitStartsWithNothingOfTheLastOne() = runTest(testDispatcher) {
        val api = FakeCIRISApiClientForBilling(sent(paid = 50), answersAfterMs = 100)
        val store = StoreStandIn(listOf(small))
        val vm = viewModel(api)
        vm.enter(store)
        advanceUntilIdle()
        vm.onBillingRefreshFinished(BillingCredentialRefreshOutcome.Cancelled)
        assertNotNull(vm.state.value.renewLine)

        // A second visit, and a third while the second's read is still out: the late answer is nobody's.
        vm.enter(store)
        assertEquals("loading", vm.state.value.account.word, "the last visit's 50 is not drawn as this visit's")
        assertNull(vm.state.value.renewLine)
        runCurrent()
        api.creditStatus = sent(paid = 80)
        vm.enter(store)
        advanceTimeBy(99)
        assertEquals("loading", vm.state.value.account.word)
        advanceUntilIdle()
        assertEquals(80, assertIs<BillingAccount.Read>(vm.state.value.account).credits.creditsRemaining)
    }

    @Test
    fun whatAPurchaseCameToOutlivesTheVisitAndItsReadDoesNot() = runTest(testDispatcher) {
        val vm = viewModel(FakeCIRISApiClientForBilling())
        vm.enter(StoreStandIn(listOf(small)))
        advanceUntilIdle()
        vm.handlePurchaseResult(PurchaseResultType.NotCredited())
        vm.enter(StoreStandIn(listOf(small)))
        advanceUntilIdle()
        assertEquals(PurchaseResultType.NotCredited(), vm.state.value.purchase, "the payment is still taken and not credited")
    }

    // ── What the store sells ────────────────────────────────────────────────

    // csd-case: CSD-056 store=ok
    @Test
    fun thePackagesAndTheirPricesAreTheStoresOwn() = runTest(testDispatcher) {
        val store = StoreStandIn(listOf(small))
        val vm = viewModel(FakeCIRISApiClientForBilling())
        assertEquals(StorePackages.Idle, vm.state.value.packages, "no package is known before the store is asked")
        vm.enter(store)
        advanceUntilIdle()

        assertEquals(StorePackages.Listed(listOf(small)), vm.state.value.packages)
        assertTrue(vm.state.value.shop)

        store.rows = emptyList()
        vm.refresh()
        advanceUntilIdle()
        assertEquals("empty", vm.state.value.packages.word, "Refresh asks the store too")
    }

    // csd-case: CSD-056 store=failed
    @Test
    fun aStoreThatDoesNotAnswerIsNotAnEmptyOne() = runTest(testDispatcher) {
        val refusing = StoreStandIn(error = "billing unavailable")
        val vm = viewModel(FakeCIRISApiClientForBilling())
        vm.enter(refusing)
        advanceUntilIdle()
        assertEquals("error", vm.state.value.packages.word)

        vm.enter(StoreStandIn(silent = true))
        advanceTimeBy(BillingViewModel.STORE_ANSWER_MS - 1)
        assertEquals("loading", vm.state.value.packages.word)
        assertTrue(vm.state.value.reading, "Refresh waits for it")
        advanceUntilIdle()
        assertEquals("error", vm.state.value.packages.word, "a silence ends as a silence")
        assertFalse(vm.state.value.reading)
    }

    @Test
    fun aPlatformWithoutAStoreHasNoPackages() = runTest(testDispatcher) {
        val vm = viewModel(FakeCIRISApiClientForBilling())
        vm.enter(null)
        advanceUntilIdle()
        assertEquals(StorePackages.NoStore, vm.state.value.packages)
        assertFalse(vm.state.value.shop)
        vm.buy("credits_100")
        advanceUntilIdle()
        assertFalse(vm.state.value.buying)
    }

    // ── Buy ─────────────────────────────────────────────────────────────────

    @Test
    fun buyOpensTheStoreOnceAndWaitsForItsAnswer() = runTest(testDispatcher) {
        val store = StoreStandIn(listOf(small))
        val vm = viewModel(FakeCIRISApiClientForBilling())
        vm.enter(store)
        advanceUntilIdle()

        vm.buy("credits_100")
        vm.buy("credits_100")
        advanceUntilIdle()
        assertEquals(listOf<Pair<String, String?>>("credits_100" to "tok"), store.opened, "one purchase at a time")
        assertTrue(vm.state.value.buying, "Buy is off until this one is answered")

        vm.handlePurchaseResult(PurchaseResultType.Cancelled)
        assertFalse(vm.state.value.buying)
        assertNull(vm.state.value.purchase, "closing the store's sheet leaves no line")
    }

    @Test
    fun withoutAValidSignInTheStoreIsNeverOpened() = runTest(testDispatcher) {
        val store = StoreStandIn(listOf(small))
        val tokens = Tokens(valid = null)
        val vm = viewModel(FakeCIRISApiClientForBilling(), tokens)
        vm.enter(store)
        advanceUntilIdle()
        vm.buy("credits_100")
        advanceUntilIdle()

        assertTrue(store.opened.isEmpty())
        assertEquals("mobile.billing_purchase_sign_in_first", vm.state.value.purchase?.lineKey())
        assertEquals(1, tokens.rejected, "the credits' door, asked for once")
        assertFalse(vm.state.value.buying)
    }

    @Test
    fun aStoreThatCannotOpenTookNothing() = runTest(testDispatcher) {
        val store = object : PurchaseLauncher {
            override fun launchPurchase(productId: String) = throw IllegalStateException("no billing service")
            override fun loadProducts(onResult: (List<ProductInfo>) -> Unit) = onResult(listOf(small))
            override fun setOnPurchaseResult(callback: PurchaseResultCallback) = Unit
        }
        val vm = viewModel(FakeCIRISApiClientForBilling())
        vm.enter(store)
        advanceUntilIdle()
        vm.buy("credits_100")
        advanceUntilIdle()
        assertEquals(PurchaseResultType.NotTaken, vm.state.value.purchase)
        assertFalse(vm.state.value.buying)
    }

    // ── What a purchase came to ─────────────────────────────────────────────

    // csd-case: CSD-056 purchase=done
    // csd-case: CSD-056 purchase=refused
    // csd-case: CSD-056 purchase=failed
    // csd-case: CSD-056 purchase_result=declined
    // csd-case: CSD-056 purchase_result=unknown
    @Test
    fun everyOutcomeSaysWhetherThePersonWasCharged() = runTest(testDispatcher) {
        // result -> its line, and how often the balance is asked again: at once, and when no copy of it from before is kept
        val outcomes = mapOf(
            PurchaseResultType.Success(100, 150) to ("mobile.billing_purchase_credited_count" to 2),
            PurchaseResultType.Success(0, 150) to ("mobile.billing_purchase_credited" to 2),
            PurchaseResultType.Cancelled to (null to 0),
            PurchaseResultType.NotTaken to ("mobile.billing_purchase_not_taken" to 0),
            PurchaseResultType.SignInFirst to ("mobile.billing_purchase_sign_in_first" to 0),
            PurchaseResultType.StoreSilent to ("mobile.billing_purchase_store_silent" to 2),
            PurchaseResultType.Pending to ("mobile.billing_purchase_pending" to 2),
            PurchaseResultType.NotCredited() to ("mobile.billing_purchase_not_credited" to 0),
            PurchaseResultType.CreditUnknown to ("mobile.billing_purchase_credit_unknown" to 2),
        )
        for ((result, expected) in outcomes) {
            val api = FakeCIRISApiClientForBilling(sent(paid = 50))
            val vm = viewModel(api)
            vm.enter(StoreStandIn(listOf(small)))
            advanceUntilIdle()
            vm.buy("credits_100")
            advanceUntilIdle()
            val before = api.getCreditsCallCount
            vm.handlePurchaseResult(result)
            advanceUntilIdle()
            assertEquals(expected, vm.state.value.purchase?.lineKey() to (api.getCreditsCallCount - before), "$result")
            assertFalse(vm.state.value.buying, "$result: Buy is on again")
            assertEquals(50, assertIs<BillingAccount.Read>(vm.state.value.account).credits.creditsRemaining, "$result: the balance is the AI assistant's, not the redeem's")
        }
    }

    /**
     * The AI assistant answers a balance it read less than 15 s ago from its copy, and a redeem leaves that copy as it is. So
     * the old balance can stand on the page through a Refresh and a new visit. The line says that the credits were added, and
     * the page asks once more by itself.
     */
    // csd-case: CSD-056 purchase_result=credited
    @Test
    fun creditsThatWereAddedAreSaidWhileTheBalanceCanStillBeTheOldOne() = runTest(testDispatcher) {
        val api = FakeCIRISApiClientForBilling(sent(paid = 50))
        val vm = viewModel(api)
        val line = "mobile.billing_purchase_credited_count"
        fun shown(): Pair<Int?, String?> {
            runCurrent()
            return (vm.state.value.account as? BillingAccount.Read)?.credits?.creditsRemaining to vm.state.value.purchase?.lineKey()
        }
        vm.enter(StoreStandIn(listOf(small)))
        advanceTimeBy(1_000)
        vm.handlePurchaseResult(PurchaseResultType.Success(100, 150))
        assertEquals(50 to line, shown(), "right after the redeem")
        advanceTimeBy(4_000)
        vm.refresh()
        assertEquals(50 to line, shown(), "after Refresh")
        advanceTimeBy(5_000)
        vm.enter(StoreStandIn(listOf(small)))
        assertEquals(50 to line, shown(), "on a new visit")
        advanceTimeBy(5_000)
        api.creditStatus = sent(paid = 150) // the copy of the first ask is 15 s old and no longer used
        advanceTimeBy(BillingViewModel.KEPT_BALANCE_MS)
        assertEquals(150 to line, shown(), "with no press")
        vm.enter(StoreStandIn(listOf(small)))
        assertEquals(150 to null, shown(), "the next visit has them in its balance")
    }

    @Test
    fun aRedeemRefusedForTheCredentialOpensTheCreditsDoor() = runTest(testDispatcher) {
        val tokens = Tokens()
        val vm = viewModel(FakeCIRISApiClientForBilling(), tokens)
        vm.enter(StoreStandIn(listOf(small)))
        advanceUntilIdle()
        vm.handlePurchaseResult(PurchaseResultType.NotCredited())
        assertEquals(0, tokens.rejected)
        vm.handlePurchaseResult(PurchaseResultType.NotCredited(credentialLapsed = true))
        assertEquals(1, tokens.rejected)
        assertEquals("mobile.billing_purchase_not_credited", vm.state.value.purchase?.lineKey())
    }

    @Test
    fun aPaymentCreditedLaterSaysSoInTheLinesPlace() = runTest(testDispatcher) {
        val vm = viewModel(FakeCIRISApiClientForBilling())
        vm.handlePurchaseResult(PurchaseResultType.NotCredited())
        vm.handlePurchaseResult(PurchaseResultType.Cancelled)
        assertEquals(PurchaseResultType.NotCredited(), vm.state.value.purchase, "a closed sheet says nothing about the earlier payment")
        vm.handlePurchaseResult(PurchaseResultType.Success(100, 100))
        assertEquals("mobile.billing_purchase_credited_count", vm.state.value.purchase?.lineKey())
    }

    /** The redeem's answer, as Android asks it. Only a success adds credits, and only an answer is a no. */
    @Test
    fun aRedeemIsANoOnlyWhenItWasAnswered() = runTest(testDispatcher) {
        assertEquals(PurchaseResultType.Success(100, 150), redeemed { GooglePlayVerifyData(true, 100, 150, false, null) })
        assertEquals(PurchaseResultType.NotCredited(), redeemed { GooglePlayVerifyData(false, 0, 0, false, "Billing service unavailable") })
        assertEquals(PurchaseResultType.NotCredited(), redeemed { throw endedSession }, "the session's 401 is a no, and no billing credential")
        assertEquals(PurchaseResultType.NotCredited(credentialLapsed = true), redeemed { throw lapsed })
        assertEquals(PurchaseResultType.CreditUnknown, redeemed { throw answered(502, "upstream: timed out") })
        assertEquals(PurchaseResultType.CreditUnknown, redeemed { throw RuntimeException("timeout") })
        assertFailsWith<CancellationException> { redeemed { throw CancellationException("left") } }
        assertEquals(PurchaseResultType.CreditUnknown, notRedeemed(0))
        assertEquals(PurchaseResultType.CreditUnknown, notRedeemed(500))
        assertEquals(PurchaseResultType.NotCredited(true), notRedeemed(401, credentialLapsed = true))
    }

    /** What the store took and nobody credited is redeemed again as soon as somebody is signed in (iPhone, CIRISClient#629). */
    @Test
    fun aValidSignInRedeemsWhatWasPaidAndASessionTokenNeverDoes() = runTest(testDispatcher) {
        val store = StoreStandIn()
        val held = MutableStateFlow<String?>(null)
        val job = launch { redeemWhenSignedIn(held, { it != null && it.startsWith("eyJ") }, store) }
        advanceUntilIdle()
        assertTrue(store.redeemedWith.isEmpty())
        held.value = "ciris_observer_session"
        advanceUntilIdle()
        assertTrue(store.redeemedWith.isEmpty(), "a session is no provider token")
        held.value = "eyJ.fresh.1"
        advanceUntilIdle()
        held.value = "eyJ.fresh.1"
        advanceUntilIdle()
        assertEquals(listOf("eyJ.fresh.1"), store.redeemedWith, "once per token")
        held.value = "eyJ.fresh.2"
        advanceUntilIdle()
        assertEquals(listOf("eyJ.fresh.1", "eyJ.fresh.2"), store.redeemedWith)
        job.cancel()
    }

    // ── The two credentials ─────────────────────────────────────────────────

    @Test
    fun theSessionsDoorAndTheCreditsDoorAreToldApart() = runTest(testDispatcher) {
        val vm = viewModel(FakeCIRISApiClientForBilling())
        vm.onSessionExpired()
        assertTrue(vm.state.value.sessionExpired)
        assertFalse(vm.state.value.stale)
        vm.onSessionRestored()
        vm.onBillingCredentialStale()
        assertFalse(vm.state.value.sessionExpired)
        assertTrue(vm.state.value.stale)
        vm.onBillingCredentialRefreshed()
        assertFalse(vm.state.value.stale)
    }

    // csd-case: CSD-056 renew=done
    @Test
    fun aRenewedCredentialReadsTheBalanceAgain() = runTest(testDispatcher) {
        val api = FakeCIRISApiClientForBilling(sent(paid = 12))
        val vm = viewModel(api)
        vm.onBillingCredentialStale()
        vm.onBillingRefreshStarted()
        assertTrue(vm.state.value.renewing)
        vm.onBillingRefreshFinished(BillingCredentialRefreshOutcome.Refreshed)
        advanceUntilIdle()
        assertFalse(vm.state.value.renewing || vm.state.value.stale)
        assertNull(vm.state.value.renewLine)
        assertEquals(12, assertIs<BillingAccount.Read>(vm.state.value.account).credits.creditsRemaining)
    }

    // csd-case: CSD-056 renew=refused
    // csd-case: CSD-056 renew=failed
    // csd-case: CSD-056 renew_result=refused
    // csd-case: CSD-056 renew_result=unknown
    @Test
    fun aRenewalThatDidNotRenewSaysWhichWayAndStaysStale() = runTest(testDispatcher) {
        val lines = mapOf(
            BillingCredentialRefreshOutcome.Cancelled to "mobile.billing_refresh_cancelled",
            BillingCredentialRefreshOutcome.TimedOut(180) to "mobile.billing_refresh_not_done",
            BillingCredentialRefreshOutcome.Failed("12500: raw SDK text") to "mobile.billing_refresh_not_done",
            BillingCredentialRefreshOutcome.WriteFailed("EACCES /data/.env") to "mobile.billing_refresh_not_saved",
            BillingCredentialRefreshOutcome.NodeTooOld to "mobile.billing_refresh_node_too_old",
            BillingCredentialRefreshOutcome.Refused("no.such.id") to "mobile.billing_refresh_not_done",
        )
        for ((outcome, line) in lines) {
            val api = FakeCIRISApiClientForBilling()
            val vm = viewModel(api)
            vm.onBillingCredentialStale()
            vm.onBillingRefreshStarted()
            vm.onBillingRefreshFinished(outcome)
            advanceUntilIdle()
            assertEquals(line, vm.state.value.renewLine, "$outcome")
            assertTrue(vm.state.value.stale && !vm.state.value.renewing, "$outcome")
            assertEquals(0, api.getCreditsCallCount, "$outcome: nothing changed, so nothing is asked")
        }
        assertEquals("auth.known", BillingCredentialRefreshOutcome.Refused("auth.known").lineKey { it == "auth.known" }, "the device's own reason, where the bundle has words for it")
    }
}

/**
 * Fake API client for billing tests.
 * Implements CIRISApiClientProtocol with configurable getCredits() behavior.
 * Only getCredits() is meaningfully implemented since BillingViewModel only uses that.
 */
class FakeCIRISApiClientForBilling(
    var creditStatus: CreditStatusData = CreditStatusData(
        hasCredit = true,
        creditsRemaining = 100,
        freeUsesRemaining = 10,
        dailyFreeUsesRemaining = 5,
        totalUses = 50,
        planName = "Test Plan",
        purchaseRequired = false
    ),
    var getCreditsException: Exception? = null,
    /** How long the answer takes, on the test's clock. */
    var answersAfterMs: Long = 0,
) : CIRISApiClientProtocol {

    var getCreditsCallCount = 0
        private set

    override suspend fun getCredits(): CreditStatusData {
        getCreditsCallCount++
        // What was true when it was asked, so that an answer that comes late is an old one.
        val refused = getCreditsException
        val sent = creditStatus
        if (answersAfterMs > 0) delay(answersAfterMs)
        refused?.let { throw it }
        return sent
    }

    // Stub implementations — not used by BillingViewModel
    override suspend fun getOwnerHint(nodeUrl: String?): ai.ciris.mobile.shared.models.OwnerHint? = null
    override fun setAccessToken(token: String) {}
    override suspend fun sendMessage(message: String, channelId: String, images: List<ImagePayload>?, documents: List<DocumentPayload>?): InteractResponse =
        InteractResponse(response = "", message_id = "")
    override suspend fun getMessages(limit: Int): List<ChatMessage> = emptyList()
    override suspend fun getSystemStatus(): SystemStatus =
        SystemStatus(status = "healthy", cognitive_state = "WORK", services_online = 22, services_total = 22)
    override suspend fun getTelemetry(): TelemetryResponse =
        TelemetryResponse(data = TelemetryData(agent_id = "", uptime_seconds = 0.0, cognitive_state = "WORK", services_online = 0, services_total = 0, services = emptyMap()))
    override suspend fun login(username: String, password: String): AuthResponse =
        AuthResponse(access_token = "test", token_type = "bearer", user = UserInfo(user_id = "test", email = "test@test.com"))
    override suspend fun googleAuth(idToken: String, userId: String?): AuthResponse =
        AuthResponse(access_token = "test", token_type = "bearer", user = UserInfo(user_id = "test", email = "test@test.com"))
    override suspend fun appleAuth(idToken: String, userId: String?): AuthResponse =
        AuthResponse(access_token = "test", token_type = "bearer", user = UserInfo(user_id = "test", email = "test@test.com"))
    override suspend fun logout() {}
    override suspend fun initiateShutdown() {}
    override suspend fun emergencyShutdown() {}
    override suspend fun getSetupStatus(): SetupStatusResponse =
        SetupStatusResponse(data = SetupStatusData(setup_required = false, has_env_file = true, has_admin_user = true))
    override suspend fun completeSetup(request: CompleteSetupRequest): SetupCompletionResult =
        SetupCompletionResult(success = true, message = "ok")
    override suspend fun nativeAuth(idToken: String, userId: String?, provider: String): AuthResponse =
        AuthResponse(access_token = "test", token_type = "bearer", user = UserInfo(user_id = "test", email = "test@test.com"))
    override suspend fun transitionCognitiveState(targetState: String, reason: String?): StateTransitionResult =
        StateTransitionResult(success = true, message = "ok", currentState = targetState, previousState = "WORK")
    override suspend fun getLlmConfig(): LlmConfigData =
        LlmConfigData(provider = "mock", baseUrl = null, model = "mock", apiKeySet = false, isCirisProxy = true, backupBaseUrl = null, backupModel = null, backupApiKeySet = false)
    override suspend fun listAdapters(): AdaptersListData =
        AdaptersListData(adapters = emptyList(), totalCount = 0, runningCount = 0)
    override suspend fun reloadAdapter(adapterId: String): AdapterActionData =
        AdapterActionData(adapterId = adapterId, success = true, message = "ok")
    override suspend fun removeAdapter(adapterId: String): AdapterActionData =
        AdapterActionData(adapterId = adapterId, success = true, message = "ok")
    override suspend fun getServices(): ServicesResponse =
        ServicesResponse(globalServices = emptyMap(), handlers = emptyMap())
    override suspend fun getRuntimeState(): RuntimeStateResponse =
        RuntimeStateResponse(processorState = "RUNNING", cognitiveState = "WORK", queueDepth = 0, activeTasks = emptyList())
    override suspend fun pauseRuntime(): RuntimeControlResponse =
        RuntimeControlResponse(processorState = "PAUSED", message = "ok")
    override suspend fun resumeRuntime(): RuntimeControlResponse =
        RuntimeControlResponse(processorState = "RUNNING", message = "ok")
    override suspend fun singleStepProcessor(): SingleStepResponse =
        SingleStepResponse(stepPoint = "test", message = "ok", processingTimeMs = 0L, tokensUsed = 0)
    override suspend fun getContextEnrichment(): ContextEnrichmentResponse =
        ContextEnrichmentResponse(
            entries = emptyMap(),
            stats = EnrichmentCacheStatsData(
                entries = 0, hits = 0, misses = 0,
                hitRatePct = 0.0, startupPopulated = false,
            ),
        )
    override suspend fun queryEnvironmentItems(): List<EnvironmentGraphNodeData> = emptyList()
    override suspend fun createEnvironmentItem(
        name: String,
        category: String,
        quantity: Int,
        condition: String,
        notes: String?,
    ): EnvironmentGraphNodeData = EnvironmentGraphNodeData(
        id = "stub",
        type = "environment",
        attributes = emptyMap(),
        createdAt = null,
        communityShared = false,
    )
    override suspend fun deleteEnvironmentItem(nodeId: String): Boolean = true
    override suspend fun getCountries(): CountriesResponse =
        CountriesResponse(countries = emptyList(), count = 0)
    override suspend fun searchLocations(
        query: String, countryCode: String?, limit: Int,
    ): LocationSearchResponse =
        LocationSearchResponse(results = emptyList(), query = query, count = 0)
    override suspend fun updateUserLocation(location: LocationResultData): UpdateLocationResult =
        UpdateLocationResult(success = true, message = "ok", locationDisplay = "")
    override suspend fun getCurrentLocation(): CurrentLocationData =
        CurrentLocationData(configured = false)
    override fun close() {}
}
