package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.models.MessageType
import ai.ciris.mobile.shared.platform.PickedFile
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.graph.CellBus
import ai.ciris.mobile.shared.viewmodels.CreditStatus
import ai.ciris.mobile.shared.viewmodels.InteractViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.ViewModel
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Clock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.InetSocketAddress
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration.Companion.days

/**
 * **What the chat with the AI assistant says, it says in the person's language** (CSD-010, CIRISClient#703): the real page
 * and its view model over a fake assistant that thinks, answers and names a balance.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class InteractWordsTest {
    private val home = File(System.getProperty("java.io.tmpdir"), "ciris-chat-words-${UUID.randomUUID()}")
    private val before = LocalizationHelper.getManager()
    private val made = mutableListOf<ViewModel>()

    // ── The assistant ────────────────────────────────────────────────────────

    @Volatile private var up = true
    @Volatile private var credits = balance(paid = 7)

    /** What the stream says over and over, one step at a time. */
    @Volatile private var step = """{"event_type":"thought_start","thought_content":"мысль"}"""

    /** The messages of the assistant's history. */
    @Volatile private var earlier = ""

    /** What was written to the assistant. */
    private val sent = CopyOnWriteArrayList<String>()
    private val pool = Executors.newCachedThreadPool()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = pool
        createContext("/") { ex ->
            val body = ex.requestBody.use { it.readBytes().decodeToString() }
            if (ex.requestURI.path == "/v1/system/runtime/reasoning-stream") {
                ex.responseHeaders.add("Content-Type", "text/event-stream")
                runCatching {
                    ex.sendResponseHeaders(200, 0)
                    ex.responseBody.use { out ->
                        while (up) {
                            out.write("data: {\"events\":[$step]}\n\n".toByteArray())
                            out.flush()
                            Thread.sleep(200)
                        }
                    }
                }
                return@createContext
            }
            val (status, said) = when (ex.requestURI.path) {
                "/v1/setup/config" -> 200 to """{"data":{"llm_provider":"other","llm_model":"m","llm_base_url":"https://llm01.ciris-services-1.ai/v1","llm_api_key_set":true}}"""
                "/v1/system/llm/ciris-services/status" -> 200 to """{"data":{"disabled":false,"message":"m"}}"""
                "/v1/api/billing/credits" -> 200 to credits
                "/v1/system/health" -> 200 to """{"data":{"status":"healthy","cognitive_state":"WORK"}}"""
                "/v1/system/runtime/state" -> 200 to """{"data":{"success":true,"message":"m","processor_state":"active","cognitive_state":"WORK","queue_depth":0}}"""
                "/v1/agent/history" -> 200 to """{"data":{"messages":[$earlier],"total_count":0,"has_more":false}}"""
                "/v1/agent/interact" -> {
                    sent += body
                    200 to """{"data":{"message_id":"srv-1","response":"да","state":"WORK","processing_time_ms":5}}"""
                }
                else -> 404 to """{"detail":"Not Found"}"""
            }
            val bytes = said.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            runCatching { ex.sendResponseHeaders(status, bytes.size.toLong()); ex.responseBody.use { it.write(bytes) } }
        }
        start()
    }

    private fun balance(paid: Int = 0, free: Int = 0, today: Int = 0) =
        """{"has_credit":${paid + free + today > 0},"credits_remaining":$paid,"free_uses_remaining":$free,"daily_free_uses_remaining":$today,"total_uses":9,"plan_name":"p","purchase_required":false}"""

    @BeforeTest fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined); FirstRunKit.arm() }
    @AfterTest fun tearDown() {
        FirstRunKit.disarm(); stopViewModels(made); Dispatchers.resetMain()
        LocalizationHelper.setManager(before)
        up = false; server.stop(0); pool.shutdownNow()
        home.deleteRecursively()
    }

    // ── The page ─────────────────────────────────────────────────────────────

    private inner class Page(val vm: InteractViewModel, private val scene: SkillsScene) {
        fun words() = scene.words()
        fun drawn(tag: String) = tag in FirstRunKit.registered
        fun until(what: String, holds: () -> Boolean) {
            val end = System.nanoTime() + 20_000_000_000
            while (true) {
                scene.frames(2)
                if (holds()) break
                if (System.nanoTime() > end) fail("not in 20 s: $what. Drawn: ${words()}")
                Thread.sleep(20)
            }
            scene.frames(3)
        }
        fun press(tag: String) = until("$tag takes a press") { TestAutomation.triggerClick(tag) }
        fun attach(vararg types: String) = types.forEachIndexed { i, type -> vm.addAttachment(PickedFile("${i + 1}", type, "QUFB", 3)) }
    }

    /** The chat as the app draws it; [picture] is the live background, which the legend's gesture turns. */
    private fun <R> page(words: LocalizationManager, picture: Boolean = false, asks: Boolean = true, read: Page.() -> R): R {
        LocalizationHelper.setManager(words)
        FirstRunKit.registered.clear()
        val client = CIRISApiClient("http://127.0.0.1:${server.address.port}", "tok")
        val vm = InteractViewModel(client).also { made += it }
        return SkillsScene(520, 1600) {
            FirstRunKit.Themed {
                CompositionLocalProvider(LocalLocalization provides words) {
                    InteractScreen(vm, onNavigateBack = {}, apiClient = client, liveBackgroundEnabled = picture)
                }
            }
        }.use { if (asks) vm.startPolling(); Page(vm, it).read() }
    }

    // ── The tests ────────────────────────────────────────────────────────────

    /**
     * The page is drawn with a bundle in which no sentence has a Latin letter: a Latin word left on it is written in code,
     * and is English for everybody.
     */
    @Test
    fun noWordOfTheChatIsWrittenInCode() {
        val marked = markedBundle(home, SecureStorage())
        val seen = mutableListOf<String>()
        page(marked, asks = false) { until("the page before an answer") { words().any { "ж" in it } }; seen += words() }
        for (left in listOf(balance(paid = 7), balance(free = 3), balance(today = 2), balance())) {
            credits = left
            page(marked) { until("the balance") { drawn("btn_credits") }; seen += words() }
        }
        credits = balance(paid = 7)
        page(marked) {
            attach("image/png", "application/pdf")
            vm.sendMessage()
            until("the answer") { "да" in words() }
            seen += words()
            val signs = listOf("❓" to step, "⚠" to """{"event_type":"aspdma_result","selected_action":"speak"}""", "▶" to """{"event_type":"action_result","action_executed":"speak"}""")
            signs.forEachIndexed { kept, (sign, said) ->
                fun one() = vm.bubbleEmojis.value.firstOrNull { it.emoji == sign && it.payload != null }
                step = said
                until("a $sign to keep") { one()?.let { vm.catchBubble(it.id) } != null }
                until("the kept $sign") { words().any { it.endsWith("(${kept + 1})") } }
                seen += words()
            }
            press("btn_toggle_timeline")
            until("the timeline") { drawn("card_interact_timeline") }
            seen += words()
            press("btn_agent_state")
            until("the legend") { drawn("card_interact_legend") }
            seen += words()
        }
        up = false
        server.stop(0)
        page(marked) { until("no answer") { vm.agentStatus.value == "Disconnected" }; seen += words() }
        assertTrue(seen.count { "ж" in it } > 50, "the chat was not drawn with the marked bundle: $seen")
        assertEquals(emptyList(), seen.filter { Regex("[A-Za-z]").containsMatchIn(it) }.distinct())
        assertFalse(Regex("[A-Za-z]").containsMatchIn(message(sent.single())), "and what goes out for files without words: ${sent.single()}")
    }

    private fun message(request: String) = Json.parseToJsonElement(request).jsonObject.getValue("message").jsonPrimitive.content

    /** The bubble holds what was sent. It said "Sent 1 file" until the assistant's own copy came with other words. */
    @Test
    fun filesWithoutWordsGoOutWithTheWordsTheBubbleSays() = page(FirstRunKit.english) {
        attach("image/png")
        vm.sendMessage()
        until("the answer") { "да" in words() }
        val said = vm.messages.value.single { it.type == MessageType.USER }.text
        assertEquals("Please look at what is attached.", said)
        assertEquals(said, message(sent.single()))
        assertTrue(said in words() && "1 image" in words(), "${words()}")
    }

    @Test
    fun aBalanceSaysWhichCreditsItCounts() {
        fun said(left: String): List<String> { credits = left; return page(FirstRunKit.english) { until("the balance") { drawn("btn_credits") }; words() } }
        assertTrue("7" in said(balance(paid = 7)))
        assertTrue("Free: 3" in said(balance(free = 3)))
        assertTrue("Free today: 2" in said(balance(today = 2)))
        fun renews() = CreditStatus().hoursUntilRenewal().let { if (it > 0) "0, new in $it h" else "0" }
        val hour = renews()
        val none = said(balance())
        assertTrue(hour in none || renews() in none, "$none")
    }

    /** The legend told of a "VIZ toggle" that is on no page, and of a swipe that turns nothing while there is no picture. */
    @Test
    fun theLegendNamesNoGestureThatDoesNothing() {
        val swipe = "Swipe the background to turn the picture"
        fun legend(picture: Boolean) = page(FirstRunKit.english, picture) { press("btn_agent_state"); until("the legend") { drawn("card_interact_legend") }; words() }
        val without = legend(picture = false)
        assertTrue("Thought Start" in without, "$without")
        assertFalse(swipe in without || "Gestures" in without, "$without")
        val over = legend(picture = true)
        assertTrue(swipe in over && "Gestures" in over, "$over")
        assertFalse((without + over).any { "VIZ" in it })
    }

    /** The steps by the names the legend explains them by, not by the words of the wire. */
    @Test
    fun theTimelineNamesAStepAsTheLegendDoes() = page(FirstRunKit.english) {
        press("btn_toggle_timeline")
        until("the timeline") { drawn("card_interact_timeline") }
        fun row(event: String, name: String) { step = event; until(name) { name in words() } }
        row("""{"event_type":"thought_start"}""", "Thought Start")
        row("""{"event_type":"llm_call"}""", "Call to the AI model")
        row("""{"event_type":"aspdma_result","selected_action":"speak"}""", "Action Selection")
        row("""{"event_type":"verb_second_pass_result","verb":"tool"}""", "Working out the action's details")
        row("""{"event_type":"action_result","action_executed":"handler_action_memorize"}""", "Memorize")
        row("""{"event_type":"something_new"}""", "Something New")
    }

    /** A message read "3:05 PM" in every language, and a step in the timeline "3:05:09", which is also a time at night. */
    @Test
    fun aTimeIsWrittenAsInTheRestOfTheApp() {
        val own = TimeZone.getDefault()
        // Wherever this runs, and whenever: it is three in the afternoon.
        TimeZone.setDefault(TimeZone.getTimeZone("GMT%+03d:00".format(15 - ZonedDateTime.now(ZoneOffset.UTC).hour)))
        try {
            val then = Clock.System.now().minus(3.days)
            earlier = listOf(true, false).joinToString(",") {
                """{"id":"srv-$it","author":"x","content":"$it","timestamp":"$then","is_agent":$it,"message_type":"${if (it) "agent" else "user"}"}"""
            }
            page(FirstRunKit.english) {
                until("both messages of the other day") { words().count { Regex("""\d{4}-\d{2}-\d{2} 1[56]:\d{2}""").matches(it) } == 2 }
                vm.onInputTextChanged("да?")
                vm.sendMessage()
                until("the answer") { "да" in words() }
                until("what was written and answered today") { words().count { Regex("""1[56]:\d{2}""").matches(it) } >= 2 }
                press("btn_toggle_timeline")
                until("the steps") { words().any { Regex("""1[56]:\d{2}:\d{2}""").matches(it) } }
                assertEquals(emptyList(), words().filter { Regex("""\b[34]:\d{2}|\d [AP]M\b""").containsMatchIn(it) })
            }
        } finally {
            TimeZone.setDefault(own)
        }
    }

    /** A thought that starts carries the sign of a recall ("?"): the picture lit the memory, though nothing was looked up in it. */
    @Test
    fun aThoughtThatStartsIsNoRecall() = page(FirstRunKit.english) {
        val lit = mutableSetOf<CellBus>()
        until("a few thoughts") { lit += vm.busPulses.value.map { it.bus }; vm.timelineEvents.value.size >= 6 }
        assertEquals(setOf(CellBus.LLM), lit)
    }
}
