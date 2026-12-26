package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.PurchaseResultType
import ai.ciris.mobile.shared.models.ClientMode
import ai.ciris.mobile.shared.redeemed
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.viewmodels.BillingAccount
import ai.ciris.mobile.shared.viewmodels.billingAccountOf
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * **The billing routes' answers, over a real socket** (CSD-056, CIRISClient#679), in the bodies CIRISAgent sends
 * (`routes/billing.py`). The redeem is answered by a stand-in: no store and no billing service is reached, nothing is bought.
 */
class BillingWireTest {

    private var status = 200
    private var body = ""
    private val asked = CopyOnWriteArrayList<String>()
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            asked += "${ex.requestMethod} ${ex.requestURI.path}"
            ex.requestBody.use { it.readBytes() }
            val bytes = body.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            ex.responseBody.use { if (bytes.isNotEmpty()) it.write(bytes) }
        }
        start()
    }
    private val url = "http://127.0.0.1:${server.address.port}"

    @AfterTest
    fun stop() = server.stop(0)

    private fun client(mode: ClientMode? = null) = CIRISApiClient(url, "tok").apply { mode?.let { setClientMode(it) } }

    private fun refusedRead(status: Int, body: String, mode: ClientMode? = null): BillingAccount.NotRead {
        this.status = status; this.body = body
        val thrown = runBlocking { runCatching { client(mode).getCredits() } }.exceptionOrNull()
        return billingAccountOf(assertNotNull(thrown, "HTTP $status and nothing was thrown"))
    }

    @Test
    fun theBalanceAndTheFreeUsesArriveApart() {
        body = """{"has_credit":true,"credits_remaining":5,"free_uses_remaining":2,"daily_free_uses_remaining":3,"total_uses":0,"plan_name":"CIRIS Mobile","purchase_required":false}"""
        val read = runBlocking { client().getCredits() }
        assertEquals(listOf<Int?>(5, 2, 3), listOf(read.creditsRemaining, read.freeUsesRemaining, read.dailyFreeUsesRemaining))
        assertEquals("CIRIS Mobile", read.planName)
    }

    @Test
    fun whetherAnythingIsCountedIsTheAssistantsWordAndElseThePlans() {
        fun counted(more: String): Boolean {
            body = """{"has_credit":true,"credits_remaining":999,"free_uses_remaining":999,"total_uses":0,"purchase_required":false,$more}"""
            return runBlocking { client().getCredits() }.counted
        }
        assertFalse(counted(""""plan_name":"unlimited""""))
        assertFalse(counted(""""plan_name":"free","metered":false"""))
        assertTrue(counted(""""plan_name":"unlimited","metered":true"""))
        assertTrue(counted(""""plan_name":"free""""))
    }

    @Test
    fun onlyTheNamed401IsTheBillingCredential() {
        val lapsed = refusedRead(401, """{"detail":{"error":"billing_auth_expired","message":"Your sign-in expired","reason":"token_expired"}}""")
        assertTrue(lapsed.expired)
        for (other in listOf("""{"detail":"Invalid session token"}""", """{"detail":{"error":"something_else"}}""", """not json, though it says billing_auth_expired""", "")) {
            val account = refusedRead(401, other)
            assertFalse(account.expired, "a 401 with `$other` is the session's")
            assertEquals(RefusedText.SESSION_ENDED, assertIs<ReadFailure.Refused>(account.failure).textKey)
        }
        assertFalse(refusedRead(403, """{"detail":{"error":"billing_auth_expired"}}""").expired, "and only a 401 is")
    }

    @Test
    fun anOutageLeavesTheBalanceAndAnyOther503IsAFailedRead() {
        assertEquals("mobile.billing_unavailable", assertIs<ReadFailure.Refused>(refusedRead(503, """{"detail":{"error":"billing_unavailable","message":"m","reason":"timeout"}}""").failure).textKey)
        assertIs<ReadFailure.Failed>(refusedRead(503, """{"detail":"Resource monitor not available"}""").failure)
    }

    /** Whether a device bills is its own answer, and it is asked, whatever the probe took it for. */
    @Test
    fun aDeviceIsAskedAndItsBare404SaysThatItDoesNotBill() {
        for (mode in listOf(ClientMode.NODE, ClientMode.AGENT)) {
            asked.clear()
            assertIs<ReadFailure.NotOnThisNode>(refusedRead(404, "", mode).failure, "$mode")
            assertEquals(listOf("GET /v1/api/billing/credits"), asked.toList(), "$mode")
        }
    }

    @Test
    fun aRedeemThatWasAnsweredNoIsChargedAndNotCredited() {
        fun redeem(status: Int, body: String): PurchaseResultType {
            this.status = status; this.body = body
            return runBlocking { redeemed { client().verifyGooglePlayPurchase("not-a-purchase", "credits_100", "ai.ciris.mobile") } }
        }
        assertEquals(PurchaseResultType.Success(100, 150), redeem(200, """{"success":true,"credits_added":100,"new_balance":150,"already_processed":false}"""))
        assertEquals(PurchaseResultType.NotCredited(), redeem(200, """{"success":false,"error":"Billing service unavailable"}"""))
        assertEquals(PurchaseResultType.NotCredited(), redeem(401, """{"detail":"Invalid session token"}"""))
        assertEquals(PurchaseResultType.CreditUnknown, redeem(502, """{"error":"upstream timed out"}"""))
        assertEquals(PurchaseResultType.CreditUnknown, redeem(500, "Internal Server Error"))
        server.stop(0)
        assertEquals(PurchaseResultType.CreditUnknown, redeem(200, ""), "no answer says nothing about the credits")
    }
}
