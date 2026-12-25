package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CIRISApiClient
import androidx.lifecycle.ViewModel
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * **A person's own proxy is theirs** (CSD-010 §3). An address with "proxy" in it was taken for CIRIS's hosted one, and
 * with no CIRIS credits left the chat kept what they wrote to an AI they run themselves. CIRIS's addresses are told as
 * the AI assistant tells them (`billing_helpers.py` `CIRIS_PROXY_DOMAINS`).
 */
class InteractOwnProxyTest {

    /** Where the AI assistant says its AI is. */
    @Volatile private var aiAt = ""

    /** What it says of its providers; null: an assistant before 3.1.3 for somebody who isn't its admin. */
    @Volatile private var providers: String? = null
    private val whoAsked = AtomicInteger()
    private val sends = AtomicInteger()
    private val credits = AtomicInteger()

    /** What the chat's health round asks after the credits: once asked, the credits were read if they were going to be. */
    private val afterTheCredits = AtomicInteger()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            ex.requestBody.use { it.readBytes() }
            val (status, out) = when (ex.requestURI.path) {
                "/v1/setup/config" -> 200 to """{"data":{"llm_provider":"other","llm_model":"m","llm_base_url":"$aiAt","llm_api_key_set":true}}"""
                "/v1/system/llm/ciris-services/status" -> 200 to """{"data":{"disabled":false,"message":"m"}}"""
                "/v1/system/llm/providers" -> whoAsked.incrementAndGet().let { providers?.let { 200 to """{"data":{"providers":$it}}""" } ?: (403 to """{"detail":"Insufficient permissions"}""") }
                "/v1/api/billing/credits" -> credits.incrementAndGet().let { 200 } to
                    """{"has_credit":false,"credits_remaining":0,"free_uses_remaining":0,"total_uses":9,"plan_name":"free","purchase_required":true}"""
                "/v1/system/health" -> 200 to """{"data":{"status":"healthy","cognitive_state":"WORK"}}"""
                "/v1/agent/history" -> 200 to """{"data":{"messages":[],"total_count":0,"has_more":false}}"""
                "/v1/agent/interact" -> {
                    sends.incrementAndGet()
                    200 to """{"data":{"message_id":"srv-1","response":"hi","state":"WORK","processing_time_ms":5}}"""
                }
                "/v1/wa/deferrals" -> { afterTheCredits.incrementAndGet(); 404 to """{"detail":"Not Found"}""" }
                else -> 404 to """{"detail":"Not Found"}"""
            }
            val bytes = out.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            runCatching { ex.sendResponseHeaders(status, bytes.size.toLong()); ex.responseBody.use { it.write(bytes) } }
        }
        start()
    }
    private val client get() = CIRISApiClient("http://127.0.0.1:${server.address.port}", "tok")
    private val made = mutableListOf<ViewModel>()

    @BeforeTest fun setUp() = Dispatchers.setMain(Dispatchers.Unconfined)
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain(); server.stop(0) }

    @Test
    fun onlyCirisesOwnAddressesAreTheHostedOne() = runBlocking {
        for (its in listOf("https://llm01.ciris-services-1.ai/v1", "https://llm01.ciris-services-eu-1.com/v1", "https://llm.ciris.ai/v1", "https://PROXY1.ciris-services-2.ai/v1")) {
            aiAt = its
            assertTrue(client.getLlmConfig().isCirisProxy, its)
        }
        for (own in listOf("https://litellm-proxy.example/v1", "http://192.0.2.7:4000/proxy/v1", "https://api.openai.com/v1")) {
            aiAt = own
            assertFalse(client.getLlmConfig().isCirisProxy, own)
        }
    }

    /** What was written, sent with no CIRIS credits left; true when it went out. */
    private fun goesOut(at: String): Boolean = runBlocking {
        aiAt = at
        sends.set(0)
        afterTheCredits.set(0)
        val vm = InteractViewModel(client).also { made += it }
        vm.startPolling()
        withContext(Dispatchers.Default) { withTimeout(20_000) { while (afterTheCredits.get() == 0) delay(20) } }
        vm.onInputTextChanged("hello")
        vm.sendMessage()
        withContext(Dispatchers.Default) { withTimeout(20_000) { vm.messages.first { it.isNotEmpty() }; vm.isSending.first { !it } } }
        sends.get() == 1
    }

    /** With a provider of their own nobody has credits to ask after, and the answer was a lapsed sign-in every 30 seconds. */
    @Test
    fun theCreditsAreAskedOnlyWhileTheHostedAiIsInUse() {
        goesOut("https://openrouter.ai/api/v1")
        assertEquals(0, credits.get())
        goesOut("https://llm01.ciris-services-1.ai/v1")
        assertTrue(credits.get() > 0)
    }

    /** 3.1.3 says which one answers: an own provider beside the hosted address is in use, and so is the hosted one behind an own address. */
    @Test
    fun whoeverAnswersTheNextMessageDecidesAndNotTheAddress() {
        providers = """[{"name":"mine","healthy":true,"in_use":true,"hosted":false},{"name":"ciris","healthy":true,"in_use":false,"hosted":true}]"""
        assertTrue(goesOut("https://llm01.ciris-services-1.ai/v1"), "their own provider answers")
        assertEquals(0, credits.get())
        providers = """[{"name":"mine","healthy":false,"in_use":false,"hosted":false},{"name":"ciris","healthy":true,"in_use":true,"hosted":true}]"""
        assertFalse(goesOut("https://openrouter.ai/api/v1"), "the hosted one answers, and needs credits")
        // Nobody can answer, or an older assistant: the address, as before.
        providers = """[{"name":"ciris","healthy":false,"in_use":false,"hosted":true}]"""
        assertFalse(goesOut("https://llm01.ciris-services-1.ai/v1"))
        providers = """[{"name":"mine","healthy":true}]"""
        assertTrue(goesOut("https://openrouter.ai/api/v1"))
    }

    @Test
    fun aLapsedSignInIsHeardOnceAndNotEveryHalfMinute() {
        fun no(status: Int, detail: String) = AnsweredError.of("m", status, """{"detail":$detail}""", carriedSession = true)
        val ask = CreditsAsk()
        assertTrue(ask.due(hosted = true))
        assertFalse(ask.due(hosted = false))
        ask.refused(no(503, """{"error":"billing_unavailable"}"""))
        assertTrue(ask.due(hosted = true), "an outage passes")
        ask.refused(no(401, """{"error":"billing_auth_expired"}"""))
        assertFalse(ask.due(hosted = true))
        ask.again()
        assertTrue(ask.due(hosted = true))
    }

    @Test
    fun nothingIsHeldBackWhereNothingIsCounted() {
        assertTrue(CreditStatus(counted = false, isLoaded = true).canSendMessage)
        assertFalse(CreditStatus(isLoaded = true).canSendMessage)
    }

    @Test
    fun withoutCreditsOnlyTheHostedProxyIsRefused() {
        assertFalse(goesOut("https://llm01.ciris-services-1.ai/v1"), "the hosted one needs credits")
        assertTrue(goesOut("https://litellm-proxy.example/v1"), "a person's own proxy needs none")
    }
}
