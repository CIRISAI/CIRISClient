package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AgentHeldException
import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.MessageType
import ai.ciris.mobile.shared.platform.DebugLogBuffer
import androidx.lifecycle.ViewModel
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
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
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * A send has three outcomes. Refused (the agent answered no): the bubble goes,
 * the text returns to the composer. Sent: reconciled. Unknown (no answer): the
 * bubble stays, marked, the composer stays empty and nothing is sent again.
 * Pause and resume with no answer say "unconfirmed", not "refused". A null
 * cognitive_state is no state and no fast poll.
 */
class InteractSendOutcomeTest {

    /** Answers interact with [interactStatus]; runtime pause with [runtimeStatus]; health with [healthBody]. */
    private class Agent(
        private val interactStatus: Int,
        private val runtimeStatus: Int = 200,
        private val healthBody: String = """{"data":{"status":"ok","cognitive_state":null}}""",
        private val interactBody: String = """{"detail":"no"}""",
        private val dropInteract: Boolean = false,
    ) {
        /** History rows as (id, text, isAgent); read by the history route on every call. */
        @Volatile var history: List<Triple<String, String, Boolean>> = emptyList()

        val sends = AtomicInteger()
        val healthReads = AtomicInteger()
        val runtimeReads = AtomicInteger()
        val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                ex.requestBody.use { it.readBytes() }
                val path = ex.requestURI.path
                val (status, out) = when {
                    path == "/v1/agent/history" -> 200 to historyJson()
                    path == "/v1/agent/interact" -> {
                        sends.incrementAndGet()
                        if (dropInteract) { ex.close(); return@createContext }
                        if (interactStatus == 200) 200 to """{"data":{"message_id":"srv-1","response":"hi","state":"WORK","processing_time_ms":5}}"""
                        else interactStatus to interactBody
                    }
                    path == "/v1/system/runtime/pause" -> runtimeStatus to """{"detail":"no"}"""
                    path == "/v1/system/runtime/state" -> { runtimeReads.incrementAndGet(); 200 to """{"data":{"processor_state":"running"}}""" }
                    path == "/v1/system/health" -> { healthReads.incrementAndGet(); 200 to healthBody }
                    else -> 404 to """{"detail":"Not Found"}"""
                }
                val bytes = out.toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(status, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            start()
        }
        val url get() = "http://127.0.0.1:${server.address.port}"

        private fun historyJson(): String {
            val now = kotlinx.datetime.Clock.System.now()
            val rows = history.joinToString(",") { (id, text, agent) ->
                """{"id":"$id","author":"${if (agent) "agent" else "you"}","content":"$text","timestamp":"$now","is_agent":$agent,"message_type":"${if (agent) "agent" else "user"}"}"""
            }
            return """{"data":{"messages":[$rows],"total_count":${history.size},"has_more":false}}"""
        }
    }

    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setUp() = Dispatchers.setMain(Dispatchers.Unconfined)
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private suspend fun InteractViewModel.settled() = withContext(Dispatchers.Default) {
        withTimeout(15_000) { isSending.first { !it } }
    }

    private fun vm(agent: Agent) = InteractViewModel(CIRISApiClient(agent.url, "tok")).also { made += it }

    private suspend fun send(vm: InteractViewModel, text: String) {
        vm.onInputTextChanged(text)
        vm.sendMessage()
        vm.settled()
    }

    @Test
    fun aRefusedSendWithdrawsTheBubbleAndRestoresTheText() = runBlocking {
        for (code in listOf(401, 402, 403, 422, 423)) {
            val agent = Agent(interactStatus = code)
            try {
                val vm = vm(agent)
                send(vm, "hello $code")
                assertEquals("hello $code", vm.inputText.value, "$code: the text is back in the composer")
                assertTrue(vm.messages.value.none { it.type == MessageType.USER }, "$code: no bubble that looks sent: ${vm.messages.value}")
                assertEquals(1, vm.messages.value.count { it.type == MessageType.SYSTEM }, "$code: one system row")
                assertEquals(1, agent.sends.get(), "$code: sent once")
            } finally {
                agent.server.stop(0)
            }
        }
    }

    @Test
    fun anUnansweredSendKeepsTheMarkedBubbleAndLeavesTheComposerEmpty() = runBlocking {
        for (code in listOf(500, 502, 504)) {
            val agent = Agent(interactStatus = code)
            try {
                val vm = vm(agent)
                send(vm, "are you there $code")
                val users = vm.messages.value.filter { it.type == MessageType.USER }
                assertEquals(1, users.size, "$code: the bubble stays: ${vm.messages.value}")
                assertTrue(users.single().unconfirmed, "$code: and is marked not yet confirmed")
                assertEquals("", vm.inputText.value, "$code: the text is not restored")
                assertTrue(vm.attachedFiles.value.isEmpty())
                assertEquals(1, vm.messages.value.count { it.type == MessageType.SYSTEM }, "$code: one system row")
                Thread.sleep(300)
                assertEquals(1, agent.sends.get(), "$code: nothing is sent again by itself")
            } finally {
                agent.server.stop(0)
            }
        }
    }

    /** A message it was still answering comes back as a 500 when the stop takes the assistant: that is why, and no error. */
    @Test
    fun aMessageThatWasOpenWhenTheAssistantWasStoppedSaysSo() = runBlocking {
        for (stops in listOf(true, false)) {
            val stopped = java.util.concurrent.CountDownLatch(if (stops) 1 else 0)
            val pool = java.util.concurrent.Executors.newCachedThreadPool()
            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
                executor = pool
                createContext("/") { ex ->
                    ex.requestBody.use { it.readBytes() }
                    val status = when (ex.requestURI.path) {
                        "/v1/agent/interact" -> { stopped.await(10, java.util.concurrent.TimeUnit.SECONDS); Thread.sleep(if (stops) 300 else 0); 500 }
                        "/v1/system/shutdown" -> 200
                        else -> 404
                    }
                    val bytes = """{"data":{"status":"ok"}}""".toByteArray()
                    ex.sendResponseHeaders(status, bytes.size.toLong())
                    ex.responseBody.use { it.write(bytes) }
                    if (ex.requestURI.path == "/v1/system/shutdown") stopped.countDown()
                }
                start()
            }
            try {
                val vm = InteractViewModel(CIRISApiClient("http://127.0.0.1:${server.address.port}", "tok")).also { made += it }
                vm.onInputTextChanged("are you there"); vm.sendMessage()
                if (stops) vm.shutdown(emergency = true)
                vm.settled()
                val said = vm.messages.value.single { it.type == MessageType.SYSTEM }.text
                val key = if (stops) "mobile.interact_send_stopped" else "mobile.interact_send_unconfirmed"
                assertEquals(ai.ciris.mobile.shared.localization.LocalizationHelper.getString(key), said)
            } finally { server.stop(0); pool.shutdownNow() }
        }
    }

    /** The log's last lines go into a bug report a person hands over: what was said in the chat is not in them. */
    @Test
    fun whatIsSaidInTheChatStaysOutOfTheLog() = runBlocking {
        for (code in listOf(200, 500)) {
            val agent = Agent(interactStatus = code)
            try {
                val vm = vm(agent)
                DebugLogBuffer.clear()
                send(vm, "my sister's birthday")
                val log = DebugLogBuffer.entries.value.map { it.message }
                assertTrue(log.any { "Sending a message of 20 characters" in it }, "$code: the send is in the log, by its length: $log")
                assertEquals(emptyList(), log.filter { "sister" in it || "'hi" in it }, "$code")
            } finally {
                agent.server.stop(0)
            }
        }
    }

    @Test
    fun aRefusedConnectionWasNotSentSoTheTextComesBack() = runBlocking {
        val agent = Agent(interactStatus = 200)
        val vm = vm(agent)
        agent.server.stop(0) // nothing listens: the connection is refused before anything is sent
        send(vm, "into the void")
        assertTrue(vm.messages.value.none { it.type == MessageType.USER }, "no bubble: ${vm.messages.value}")
        assertEquals("into the void", vm.inputText.value)
        val sys = vm.messages.value.single { it.type == MessageType.SYSTEM }
        assertTrue(!sys.text.contains("not confirmed", ignoreCase = true))
    }

    @Test
    fun aConnectionDroppedMidRequestIsUnknown() = runBlocking {
        val agent = Agent(interactStatus = 200, dropInteract = true)
        try {
            val vm = vm(agent)
            send(vm, "did you get this")
            val user = vm.messages.value.single { it.type == MessageType.USER }
            assertTrue(user.unconfirmed)
            assertEquals("", vm.inputText.value)
        } finally {
            agent.server.stop(0)
        }
    }

    @Test
    fun a423SaysWhatHoldsTheAgentNeverTheStatusLine() = runBlocking {
        val owner = Agent(interactStatus = 423, interactBody = """{"detail":{"kind":"stopped_by_owner","message":"m","since":"2026-12-04T00:00:00Z"}}""")
        val other = Agent(interactStatus = 423, interactBody = """{"detail":{"kind":"halted","message":"m","since":"x"}}""")
        try {
            val a = vm(owner); send(a, "hi")
            val b = vm(other); send(b, "hi")
            val ra = a.messages.value.single { it.type == MessageType.SYSTEM }.text
            val rb = b.messages.value.single { it.type == MessageType.SYSTEM }.text
            assertEquals("hi", a.inputText.value); assertEquals("hi", b.inputText.value)
            // No localization manager runs in this test: the helper answers with the key itself.
            assertEquals("mobile.interact_send_held_owner", ra)
            assertEquals("mobile.interact_send_held", rb)
        } finally {
            owner.server.stop(0); other.server.stop(0)
        }
    }

    private suspend fun <T> waitFor(what: String, cond: () -> Boolean) = withContext(Dispatchers.Default) {
        withTimeout(20_000) { while (!cond()) kotlinx.coroutines.delay(50) }
    }

    @Test
    fun historyHoldingTheMessageClearsTheMark() = runBlocking {
        val agent = Agent(interactStatus = 500)
        try {
            val vm = vm(agent)
            vm.startPolling()
            send(vm, "ok")
            assertTrue(vm.messages.value.single { it.type == MessageType.USER }.unconfirmed)
            agent.history = listOf(Triple("srv-9", "ok", false))
            waitFor<Unit>("mark cleared") { vm.messages.value.any { it.id == "srv-9" } }
            val users = vm.messages.value.filter { it.type == MessageType.USER }
            assertEquals(1, users.size, "the agent's copy replaces the marked bubble: $users")
            assertFalse(users.single().unconfirmed)
        } finally {
            agent.server.stop(0)
        }
    }

    @Test
    fun anEarlierIdenticalMessageDoesNotClearALaterMark() = runBlocking {
        val agent = Agent(interactStatus = 500)
        agent.history = listOf(Triple("srv-1", "ok", false))
        try {
            val vm = vm(agent)
            vm.startPolling()
            waitFor<Unit>("first read") { vm.messages.value.any { it.id == "srv-1" } }
            send(vm, "ok") // fails: marked
            agent.history = listOf(Triple("srv-1", "ok", false), Triple("srv-2", "unrelated", true))
            waitFor<Unit>("second read") { vm.messages.value.any { it.id == "srv-2" } }
            assertEquals(1, vm.messages.value.count { it.unconfirmed }, "the second ok never arrived: ${vm.messages.value}")
        } finally {
            agent.server.stop(0)
        }
    }

    @Test
    fun oneArrivingRowClearsOneOfTwoIdenticalMarkedBubbles() = runBlocking {
        val agent = Agent(interactStatus = 500)
        try {
            val vm = vm(agent)
            vm.startPolling()
            send(vm, "ok"); send(vm, "ok")
            assertEquals(2, vm.messages.value.count { it.unconfirmed })
            agent.history = listOf(Triple("srv-5", "ok", false))
            waitFor<Unit>("one cleared") { vm.messages.value.any { it.id == "srv-5" } }
            assertEquals(1, vm.messages.value.count { it.unconfirmed }, "one row confirms one bubble: ${vm.messages.value}")
        } finally {
            agent.server.stop(0)
        }
    }

    @Test
    fun classification() {
        fun answered(status: Int, body: String = "") = AnsweredError.of("API error: HTTP $status", status, body, carriedSession = true)
        assertEquals(SendFailure.UNKNOWN, classifySendFailure(answered(500)))
        assertEquals(SendFailure.UNKNOWN, classifySendFailure(answered(408)))
        assertEquals(SendFailure.UNKNOWN, classifySendFailure(java.net.SocketTimeoutException("Read timed out")))
        // A number in a text is no answer.
        assertEquals(SendFailure.UNKNOWN, classifySendFailure(RuntimeException("API error: HTTP 422")))
        assertEquals(SendFailure.REFUSED, classifySendFailure(answered(422)))
        assertEquals(SendFailure.REFUSED, classifySendFailure(java.net.ConnectException("Connection refused")))
        assertEquals(SendFailure.REFUSED, classifySendFailure(AgentHeldException("stopped_by_owner")))
        assertEquals(SendFailure.REFUSED, classifySendFailure(AgentHeldException(null)))
        assertEquals(SendFailure.TAKEN, classifySendFailure(AgentHeldException(null, heldTaskId = "task-1")))
    }

    /** The sentence comes from the status and the reason, never from the words of an English text (CSD-010 §3). */
    @Test
    fun whyASendWasRefusedIsReadFromTheAnswer() {
        fun because(status: Int, body: String = "") =
            sendRefusedKey(AnsweredError.of("API error: HTTP $status", status, body, carriedSession = true))
        assertEquals("mobile.credits_no_credits", because(402, """{"detail":{"error":"insufficient_credit","message":"m"}}"""))
        assertEquals("mobile.credits_no_credits", because(402))
        // The billing service failed: that is not "no credits left".
        assertEquals("mobile.credits_error_generic", because(402, """{"detail":{"error":"billing_error","message":"m"}}"""))
        assertEquals("auth.session_expired", because(401))
        assertEquals("mobile.interact_send_not_allowed", because(403, """{"detail":{"error":"insufficient_permissions","message":"payment"}}"""))
        assertEquals("mobile.credits_error_generic", because(422, """{"detail":"the insufficient credit payment network 500"}"""))
    }

    @Test
    fun aSentMessageIsNotMarked() = runBlocking {
        val agent = Agent(interactStatus = 200)
        try {
            val vm = vm(agent)
            send(vm, "ok")
            val user = vm.messages.value.single { it.type == MessageType.USER }
            assertFalse(user.unconfirmed)
            assertEquals("srv-1", user.id)
            assertEquals("", vm.inputText.value)
        } finally {
            agent.server.stop(0)
        }
    }

    @Test
    fun pauseWithNoAnswerIsUnconfirmedAndAsksForTheRead() = runBlocking {
        val agent = Agent(interactStatus = 200, runtimeStatus = 500)
        try {
            val vm = vm(agent)
            vm.pauseAgent()
            withContext(Dispatchers.Default) { withTimeout(15_000) { vm.runtimeRefusal.first { it != null } } }
            val r = vm.runtimeRefusal.value!!
            assertTrue(r.unconfirmed, "no answer is not a refusal")
            withContext(Dispatchers.Default) { withTimeout(15_000) { while (agent.runtimeReads.get() == 0) kotlinx.coroutines.delay(20) } }
            assertTrue(agent.runtimeReads.get() >= 1, "the runtime read is asked at once")
        } finally {
            agent.server.stop(0)
        }
    }

    @Test
    fun pauseRefusedByTheAgentStaysARefusal() = runBlocking {
        val agent = Agent(interactStatus = 200, runtimeStatus = 422)
        try {
            val vm = vm(agent)
            vm.pauseAgent()
            withContext(Dispatchers.Default) { withTimeout(15_000) { vm.runtimeRefusal.first { it != null } } }
            assertFalse(vm.runtimeRefusal.value!!.unconfirmed)
        } finally {
            agent.server.stop(0)
        }
    }

    @Test
    fun aNullCognitiveStateIsNoStateAndDoesNotKeepTheFastPoll() = runBlocking {
        val agent = Agent(interactStatus = 200)
        try {
            val vm = vm(agent)
            vm.startPolling()
            withContext(Dispatchers.Default) { withTimeout(15_000) { while (agent.healthReads.get() == 0) kotlinx.coroutines.delay(20) } }
            Thread.sleep(1_200)
            val state = vm.agentStatus.value
            assertEquals("", state, "null is no state, not a word")
            assertNotEquals("Starting...", state)
            // At 200 ms 1.2 s of polling is 6+ status reads; the normal interval is far slower (health polling adds one or two).
            assertTrue(agent.healthReads.get() <= 4, "no fast poll because of null: ${agent.healthReads.get()} reads")
        } finally {
            agent.server.stop(0)
        }
    }
}
