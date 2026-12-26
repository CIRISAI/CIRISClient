package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.ProductInfo
import ai.ciris.mobile.shared.PurchaseResultType
import ai.ciris.mobile.shared.api.CreditStatusData
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.BillingAccount
import ai.ciris.mobile.shared.viewmodels.BillingState
import ai.ciris.mobile.shared.viewmodels.StorePackages
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** **The money page, drawn** (CSD-056, CIRISClient#679): what each answer looks like, and what can be pressed. Nothing is bought. */
class BillingScreenDrawnTest {

    @BeforeTest fun arm() = FirstRunKit.arm()

    @AfterTest fun disarm() = FirstRunKit.disarm()

    private val small = ProductInfo("credits_100", "100 Credits", "For a month", "9,49 €", 9.49)
    private val bought = mutableListOf<String>()
    private var refreshed = 0

    private fun read(paid: Int = 50, free: Int = 10, daily: Int? = 5, plan: String? = "CIRIS Mobile", metered: Boolean? = null) = BillingAccount.Read(
        CreditStatusData(hasCredit = true, creditsRemaining = paid, freeUsesRemaining = free, dailyFreeUsesRemaining = daily, totalUses = 0, planName = plan, purchaseRequired = false, metered = metered),
    )

    /** Draws [state] and gives every tag with its words to [look]; the scene is still up, so its controls can be pressed. */
    private fun drawn(state: BillingState, look: (FirstRunKit.Scene, Map<String, String?>) -> Unit) =
        FirstRunKit.Scene(900, 1400, 1f) {
            FirstRunKit.Themed { BillingScreen(state, onBuy = { bought += it }, onRefresh = { refreshed++ }, onNavigateBack = {}) }
        }.use { scene ->
            scene.frames(3)
            look(scene, FirstRunKit.registered.mapValues { it.value.text })
        }

    private fun until(scene: FirstRunKit.Scene, tag: String) {
        val end = System.nanoTime() + 5_000_000_000L
        while (tag !in FirstRunKit.registered) {
            assertTrue(System.nanoTime() < end, "no $tag; drawn: ${FirstRunKit.registered.keys.sorted()}")
            scene.frames(1)
            Thread.sleep(10)
        }
    }

    @Test
    fun thePaidCreditsAndTheFreeUsesHaveLinesOfTheirOwn() = drawn(BillingState(read(), StorePackages.Listed(listOf(small)))) { _, tags ->
        assertEquals("populated", tags["state_billing_account"])
        assertEquals("Credits: 50", tags["stat_billing_balance"])
        assertEquals("Free uses left: 10\nDaily free uses left: 5", tags["stat_billing_free_uses"])
        assertEquals("Plan: CIRIS Mobile", tags["txt_billing_plan"])
    }

    @Test
    fun whereNothingIsBilledThereIsNoNumberAndNothingToBuy() = listOf(
        // An assistant before 3.1.3 names the plan; from 3.1.3 on it says whether anything is counted, whatever the plan is called.
        read(paid = 999, free = 999, daily = 0, plan = "unlimited"),
        read(paid = 999, free = 999, daily = 0, plan = "own key", metered = false),
    ).forEach { account ->
        drawn(BillingState(account, StorePackages.Listed(listOf(small)))) { _, tags ->
            assertTrue(assertNotNull(tags["txt_billing_plan"]).startsWith("Plan: unlimited."))
            assertFalse(tags.values.any { it != null && "999" in it }, "999 is no balance")
            assertEquals(emptyList(), tags.keys.filter { "package" in it || "buy" in it })
        }
    }

    @Test
    fun aBalanceThatWasNotReadIsNoNumber() {
        val refused = { key: String -> BillingAccount.NotRead(ReadFailure.Refused(key, "API error: HTTP 000")) }
        val sentences = mapOf(
            refused("mobile.billing_unavailable") to ("refused" to "The billing service can't be reached right now. Your balance has not changed."),
            refused("notice.stop.text") to ("refused" to null),
            BillingAccount.NotRead(ReadFailure.Failed("Connection refused")) to ("error" to null),
            BillingAccount.NotRead(ReadFailure.NotOnThisNode("404")) to ("not_on_this_node" to null),
        )
        for ((account, expected) in sentences) drawn(BillingState(account, StorePackages.NoStore)) { _, tags ->
            val (word, sentence) = expected
            assertEquals(word, tags["state_billing_account"], "$account")
            val said = assertNotNull(tags["state_billing_account__$word"], "$account; drawn: ${tags.keys.sorted()}")
            if (sentence != null) assertEquals(sentence, said)
            assertFalse("stat_billing_balance" in tags)
            assertFalse(tags.values.any { it != null && "HTTP" in it }, "the raw answer is on the page: ${tags.values}")
        }
    }

    @Test
    fun whileTheBalanceIsOutThePageSaysSoAndRefreshWaits() = drawn(BillingState(BillingAccount.Loading, StorePackages.Loading)) { scene, tags ->
        assertEquals("loading" to "loading", tags["state_billing_account"] to tags["state_billing_packages"])
        assertTrue("state_billing_account__loading" in tags)
        assertFalse(TestAutomation.triggerClick("btn_billing_refresh"))
        until(scene, "btn_billing_refresh__reason")
    }

    @Test
    fun aDeviceWithoutAnAssistantHasNothingToRefreshOrBuy() =
        drawn(BillingState(BillingAccount.NotRead(ReadFailure.NotOnThisNode("404")), StorePackages.Listed(listOf(small)))) { _, tags ->
            assertEquals(emptyList(), tags.keys.filter { "refresh" in it || "package" in it || "buy" in it })
        }

    @Test
    fun aPackageIsShownAndOnlyBuyOpensTheStore() {
        drawn(BillingState(read(), StorePackages.Listed(listOf(small)))) { _, tags ->
            assertEquals("populated", tags["state_billing_packages"])
            assertEquals("100 Credits\n9,49 €", tags["row_billing_package.credits_100"], "the store's own name and price")
            assertFalse(TestAutomation.triggerClick("row_billing_package.credits_100"), "the row can be pressed")
            assertEquals(emptyList(), bought)
            assertTrue(TestAutomation.triggerClick("btn_billing_buy.credits_100"))
            assertEquals(listOf("credits_100"), bought)
            assertTrue(TestAutomation.triggerClick("btn_billing_refresh"))
            assertEquals(1, refreshed)
        }
        drawn(BillingState(read(), StorePackages.Listed(listOf(small)), buying = true)) { scene, _ ->
            assertFalse(TestAutomation.triggerClick("btn_billing_buy.credits_100"), "a second purchase while one is out")
            until(scene, "btn_billing_buy__reason")
            assertEquals("A purchase is still being processed.", FirstRunKit.registered.getValue("btn_billing_buy__reason").text)
        }
    }

    @Test
    fun theStoresListHasItsOwnStates() {
        drawn(BillingState(read(), StorePackages.Listed(emptyList()))) { _, tags ->
            assertEquals("empty", tags["state_billing_packages"])
            assertTrue("state_billing_packages__empty" in tags)
        }
        drawn(BillingState(read(), StorePackages.NotRead)) { _, tags ->
            assertEquals("error", tags["state_billing_packages"])
            assertTrue("state_billing_packages__error" in tags)
        }
        drawn(BillingState(read(), StorePackages.NoStore)) { _, tags -> assertFalse("state_billing_packages" in tags) }
    }

    /** What a person must know is whether they were charged. No line calls a payment that was taken a failed purchase. */
    @Test
    fun aPurchaseSaysWhetherThePersonWasCharged() {
        val lines = mapOf(
            PurchaseResultType.Success(100, 150) to "Credits added: 100. It can take a moment until your balance shows them.",
            PurchaseResultType.Success(0, 150) to "The credits were added. It can take a moment until your balance shows them.",
            PurchaseResultType.NotCredited() to "You were charged, but the credits were not added. Don't buy again: this app will ask for the credits again.",
            PurchaseResultType.CreditUnknown to "You were charged, but it isn't known whether the credits were added. They may already be in your balance. Don't buy again.",
            PurchaseResultType.StoreSilent to "The store didn't say whether it took a payment. Check your purchases in the store before you buy again.",
            PurchaseResultType.Pending to "The store hasn't taken your payment yet. Once it has, the credits are added. Don't buy again.",
            PurchaseResultType.NotTaken to "The store took no payment, so you were not charged.",
            PurchaseResultType.SignInFirst to "You were not charged. A purchase needs a fresh Google sign-in first.",
            null to null,
        )
        for ((result, line) in lines) drawn(BillingState(read(), StorePackages.Listed(listOf(small)), purchase = result)) { _, tags ->
            assertEquals(line, tags["txt_billing_purchase_outcome"], "$result")
            assertEquals("Credits: 50", tags["stat_billing_balance"], "the balance stays the AI assistant's")
        }
    }

    @Test
    fun aRenewalSaysWhatItWaitsForAndWhatItCameTo() {
        val stale = BillingState(read(), StorePackages.NoStore, credentialStale = true)
        drawn(stale) { _, tags ->
            assertNotNull(tags["txt_billing_stale_line"])
            assertFalse("txt_billing_waiting" in tags || "txt_billing_renew_outcome" in tags)
        }
        drawn(stale.copy(renewing = true)) { _, tags ->
            assertNotNull(tags["txt_billing_waiting"])
            assertFalse(TestAutomation.triggerClick("btn_billing_refresh_signin"), "one renewal at a time")
        }
        drawn(stale.copy(renewLine = "mobile.billing_refresh_cancelled")) { _, tags ->
            assertEquals("The sign-in was closed, so nothing was changed.", tags["txt_billing_renew_outcome"])
        }
        drawn(BillingState(read(), StorePackages.NoStore, sessionExpired = true)) { _, tags ->
            assertNotNull(tags["txt_billing_session_expired"])
            assertTrue("btn_billing_sign_in_again" in tags)
            assertFalse("txt_billing_stale_line" in tags, "the session's door is not the credits'")
        }
    }
}
