package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.MessageType
import ai.ciris.mobile.shared.platform.PickedFile
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.theme.InteractTheme
import ai.ciris.mobile.shared.viewmodels.AgentProcessingState
import ai.ciris.mobile.shared.viewmodels.InteractViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.lifecycle.ViewModel
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **What the chat with the AI assistant draws about what holds it, and about a history it couldn't read** (CSD-010
 * §2.3.2, §3). The whole page over a real socket: the assistant's answers are changed while the page is open, and what
 * is drawn is read through the tags a driver sees.
 */
class InteractScreenDrawnTest {

    /** An AI assistant whose answers can be changed while the page asks it. */
    private class Assistant : AutoCloseable {
        @Volatile var health = """{"data":{"status":"healthy","cognitive_state":"WORK"}}"""
        @Volatile var history = 200 to """{"data":{"messages":[],"total_count":0,"has_more":false}}"""
        @Volatile var runtime = 200 to state("active")
        @Volatile var pause = 200 to """{"data":{"success":true,"processor_state":"paused","message":"m"}}"""
        @Volatile var resume = 200 to """{"data":{"success":true,"processor_state":"active","message":"m"}}"""
        @Volatile var interact = 200 to """{"data":{"message_id":"srv-1","response":"hi","state":"WORK","processing_time_ms":5}}"""

        /** `accord_halt` on the agent's status; null for an assistant that reports none. */
        @Volatile var halt: String? = NOT_HALTED
        @Volatile var haltStatus = 200

        /** While set, `/runtime/state` holds its answer back. */
        @Volatile var runtimeHeld: CountDownLatch? = null

        val sends = AtomicInteger()
        val haltReads = AtomicInteger()
        val historyReads = AtomicInteger()
        private val pool = Executors.newCachedThreadPool()
        private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            executor = pool
            createContext("/") { ex ->
                ex.requestBody.use { it.readBytes() }
                val (status, out) = when (ex.requestURI.path) {
                    "/v1/system/health" -> 200 to health
                    "/v1/agent/history" -> { historyReads.incrementAndGet(); history }
                    "/v1/system/runtime/state" -> { runtimeHeld?.await(20, TimeUnit.SECONDS); runtime }
                    "/v1/system/runtime/pause" -> pause.also { (s, _) -> if (s == 200) runtime = 200 to state("paused") }
                    "/v1/system/runtime/resume" -> resume
                    "/v1/agent/interact" -> { sends.incrementAndGet(); interact }
                    "/v1/agent/status" -> {
                        haltReads.incrementAndGet()
                        haltStatus to """{"data":{"agent_id":"a","name":"n","cognitive_state":"WORK"${halt?.let { ""","accord_halt":$it""" } ?: ""}}}"""
                    }
                    else -> 404 to """{"detail":"Not Found"}"""
                }
                val bytes = out.toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                runCatching {
                    ex.sendResponseHeaders(status, bytes.size.toLong())
                    ex.responseBody.use { it.write(bytes) }
                }
            }
            start()
        }
        val url get() = "http://127.0.0.1:${server.address.port}"
        override fun close() { runtimeHeld?.countDown(); server.stop(0); pool.shutdownNow() }

        fun says(vararg rows: Pair<String, Boolean>) {
            val now = kotlinx.datetime.Clock.System.now()
            val messages = rows.withIndex().joinToString(",") { (i, row) ->
                """{"id":"srv-row-$i","author":"x","content":"${row.first}","timestamp":"$now","is_agent":${row.second},"message_type":"${if (row.second) "agent" else "user"}"}"""
            }
            history = 200 to """{"data":{"messages":[$messages],"total_count":${rows.size},"has_more":false}}"""
        }

        companion object {
            /** What the assistant answers to "state" (3.1.1, `routes/system/runtime.py`). */
            fun state(processor: String) =
                """{"data":{"success":true,"message":"Current runtime state retrieved","processor_state":"$processor","cognitive_state":"WORK","queue_depth":0}}"""

            const val NOT_HALTED = """{"halted":false,"reading":"not_halted","read_at":"2026-12-24T08:00:00Z"}"""
            const val IN_FORCE = """{"halted":true,"reading":"in_effect","invocation_id":"inv-77","received_at":"2026-12-24T08:00:00Z","lapses_at":"2031-02-03T04:05:00Z"}"""
        }
    }

    private val assistant = Assistant()
    private val made = mutableListOf<ViewModel>()

    @BeforeTest fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined); FirstRunKit.arm() }
    @AfterTest fun tearDown() { FirstRunKit.disarm(); stopViewModels(made); Dispatchers.resetMain(); assistant.close() }

    private inner class Page(val vm: InteractViewModel, private val scene: FirstRunKit.Scene) {
        fun text(tag: String): String? = FirstRunKit.registered[tag]?.text
        fun drawn(tag: String) = tag in FirstRunKit.registered
        fun press(tag: String) = assertTrue(TestAutomation.triggerClick(tag), "$tag takes a press: ${FirstRunKit.registered.keys}")

        /** Until [cond] holds on the drawn page. */
        fun until(what: String, cond: Page.() -> Boolean) {
            val end = System.nanoTime() + 20_000_000_000
            while (true) {
                scene.frames(2)
                if (cond()) return
                assertTrue(System.nanoTime() < end, "not in 20 s: $what. Drawn: ${FirstRunKit.registered.filterKeys { "interact" in it || "btn_" in it || "txt_" in it }.mapValues { it.value.text }}")
                Thread.sleep(20)
            }
        }

        /** Half a second of the page with nothing awaited. */
        fun later() = repeat(10) { scene.frames(2); Thread.sleep(50) }

        fun say(text: String) { vm.onInputTextChanged(text); vm.sendMessage() }
    }

    private fun page(poll: Boolean = true, read: Page.() -> Unit) {
        val vm = InteractViewModel(CIRISApiClient(assistant.url, "tok")).also { made += it }
        vm.haltPollMs = 100
        vm.standingHaltPollMs = 100
        FirstRunKit.registered.clear() // what an earlier page of the same test drew
        FirstRunKit.Scene(420, 900, 1f) { FirstRunKit.Themed { InteractScreen(vm, onNavigateBack = {}) } }.use { scene ->
            if (poll) vm.startPolling()
            Page(vm, scene).read()
        }
    }

    // ── the accord's halt (CIRISClient#693) ──

    @Test
    fun aHaltInForceIsSaidByItsInvocationAndItsEndAndNobodyIsOfferedAResume() {
        assistant.halt = Assistant.IN_FORCE
        assistant.runtime = 200 to Assistant.state("paused")
        page {
            until("the halt is said") { drawn("txt_interact_halt") }
            val said = text("txt_interact_halt")!!
            assertTrue(said.startsWith("The AI assistant is held by an accord halt"), said)
            assertTrue("Invocation: inv-77" in said, said)
            assertTrue("2031-02-0" in said && "strict majority" in said, "and when it lapses unconfirmed: $said")
            until("the runtime was read") { drawn("state_interact_runtime__populated") }
            assertFalse(drawn("btn_interact_resume"), "a resume does nothing under a halt")
            assertEquals("The AI assistant is paused as well: when the halt ends, it stays paused until you resume it.", text("state_interact_runtime__populated"))
        }
    }

    /** The brake doesn't go away with a halt: a pause pressed under one still holds when the halt ends. */
    @Test
    fun aPausePressedUnderAHaltIsTakenAndSaid() {
        assistant.halt = Assistant.IN_FORCE
        page {
            until("the halt is said") { drawn("txt_interact_halt") }
            assertTrue(drawn("btn_emergency_stop"))
            press("btn_emergency_stop")
            until("paused as well") { "paused as well" in text("state_interact_runtime__populated").orEmpty() }
            assertFalse(drawn("btn_emergency_stop") || drawn("btn_interact_resume"))
            assertTrue(drawn("txt_interact_halt"))
        }
    }

    @Test
    fun aConfirmedHaltNamesNoEnd() {
        assistant.halt = """{"halted":true,"reading":"in_effect","invocation_id":"inv-8","confirmed":true}"""
        page {
            until("the halt is said") { drawn("txt_interact_halt") }
            assertFalse("lapses" in text("txt_interact_halt")!!, text("txt_interact_halt"))
        }
    }

    /** The assistant holds its work when it couldn't look up the halt. That is no halt that anybody called, and it isn't said to be one. */
    @Test
    fun aHaltTheAssistantCouldNotLookUpIsNotSaidToBeInForce() {
        assistant.runtime = 200 to Assistant.state("paused")
        for (reading in listOf("latch_unreadable", "node_unreachable", "node_timeout", "node_error", "no_node")) {
            assistant.halt = """{"halted":true,"reading":"$reading","read_error":"connect ECONNREFUSED 127.0.0.1"}"""
            page {
                until("$reading is said") { drawn("txt_interact_halt_unread") }
                assertFalse(drawn("txt_interact_halt"), reading)
                assertEquals("The AI assistant can't read whether an accord halt is in force, so it holds its work until it can.", text("txt_interact_halt_unread"))
                until("the runtime was read") { drawn("state_interact_runtime__populated") }
                assertFalse(drawn("btn_interact_resume"), reading)
            }
        }
    }

    /** One that lapsed is over, and an assistant that reports none, or doesn't answer the question, isn't said to be halted. */
    @Test
    fun withoutAHaltTheBrakeIsWhereItWas() {
        for (halt in listOf("""{"halted":false,"reading":"lapsed","lapsed_at":"2026-12-24T07:00:00Z"}""", null)) {
            assistant.halt = halt
            page { until("the brake is offered") { drawn("btn_emergency_stop") }; later(); assertFalse(drawn("txt_interact_halt") || drawn("txt_interact_halt_unread")) }
        }
        assistant.haltStatus = 500
        page { until("the brake is offered") { drawn("btn_emergency_stop") }; later(); assertFalse(drawn("txt_interact_halt") || drawn("txt_interact_halt_unread")) }
    }

    /** No press of this page announces a halt, and under one there is none left that would notice its end: the open page asks. */
    @Test
    fun aHaltThatBeginsAndEndsWhileThePageIsOpen() {
        assistant.runtime = 200 to Assistant.state("paused")
        page {
            until("the owner's pause") { drawn("btn_interact_resume") }
            assistant.halt = Assistant.IN_FORCE
            until("the halt is said") { drawn("txt_interact_halt") }
            assertFalse(drawn("btn_interact_resume"), "a resume does nothing under a halt")
            assertFalse("Messages you send wait" in text("state_interact_runtime__populated").orEmpty(), "they don't, while a halt stands")

            // An answer that never came is not the end of the halt.
            assistant.haltStatus = 500
            val read = assistant.haltReads.get()
            until("asked again") { assistant.haltReads.get() >= read + 2 }
            assertTrue(drawn("txt_interact_halt"), "a failed read leaves the halt standing")

            assistant.haltStatus = 200
            assistant.halt = Assistant.NOT_HALTED
            until("the halt is over, the pause still stands") { !drawn("txt_interact_halt") && drawn("btn_interact_resume") }
        }
    }

    /** A send that meets a halt says so and shows it at once, not at the next poll. */
    @Test
    fun aSendRefusedByAHaltShowsTheHalt() = page {
        until("connected") { drawn("btn_emergency_stop") }
        vm.haltPollMs = 60_000
        Thread.sleep(250) // the wait that was already running
        val read = assistant.haltReads.get()
        assistant.halt = Assistant.IN_FORCE
        assistant.interact = 423 to """{"detail":{"error":"accord_halt_in_effect","reason":"accord_halt","message":"held","halt":{}}}"""
        say("are you there")
        until("the halt is said") { drawn("txt_interact_halt") }
        assertTrue(assistant.haltReads.get() > read)
        // What holds the assistant is asked for first, and drawn; the words come back and the line is written after that.
        until("the send is answered") { vm.messages.value.any { it.type == MessageType.SYSTEM } }
        assertEquals("are you there", vm.inputText.value, "refused: the words are back in the composer")
        assertTrue(vm.messages.value.none { it.type == MessageType.USER })
        assertEquals("mobile.interact_send_held", vm.messages.value.single { it.type == MessageType.SYSTEM }.text)
    }

    /**
     * The assistant took the message a moment before the halt: 423 with the id of the task it holds. "Your message was not
     * sent" would be untrue, and words given back to the composer would be sent, and answered, twice.
     */
    @Test
    fun aMessageTakenJustBeforeAHaltStaysWhereItIsAndIsNotOfferedAgain() = page {
        until("connected") { drawn("btn_emergency_stop") }
        assistant.halt = Assistant.IN_FORCE
        assistant.interact = 423 to """{"detail":{"error":"accord_halt_in_effect","message":"held","halt":{},"held_task_id":"task-9"}}"""
        say("water the plants")
        until("answered") { vm.messages.value.any { it.type == MessageType.SYSTEM } }
        assertEquals("mobile.interact_send_taken_held", vm.messages.value.single { it.type == MessageType.SYSTEM }.text)
        assertEquals("water the plants", vm.messages.value.single { it.type == MessageType.USER }.text)
        assertFalse(vm.messages.value.single { it.type == MessageType.USER }.unconfirmed, "the assistant said it has it")
        assertEquals("", vm.inputText.value)

        // The assistant's own copy takes the bubble's place: one message, drawn once.
        assistant.says("water the plants" to false)
        until("the assistant's copy") { vm.messages.value.any { it.id == "srv-row-0" } }
        assertEquals(1, vm.messages.value.count { it.type == MessageType.USER }, "${vm.messages.value}")
        assertEquals(1, assistant.sends.get(), "sent once")
    }

    // ── the pause, and what the page knows of it ──

    // csd-case: CSD-010 runtime=ok
    @Test
    fun theRuntimesStateIsTheStateOfItsRead() {
        assistant.runtimeHeld = CountDownLatch(1)
        page(poll = false) {
            until("not connected yet") { text("state_interact_runtime") == "idle" }
            assertFalse(drawn("state_interact_runtime__error"))
            vm.startPolling()
            until("asked") { text("state_interact_runtime") == "loading" }
            assistant.runtimeHeld!!.countDown()
            until("answered") { text("state_interact_runtime") == "populated" }
            assertTrue(drawn("btn_emergency_stop"))
        }
    }

    // csd-case: CSD-010 runtime=failed
    @Test
    fun aRuntimeThatWasNeverReadSaysSoAndKeepsTheBrake() {
        assistant.runtime = 500 to """{"detail":"boom"}"""
        page {
            until("it failed") { text("state_interact_runtime") == "error" }
            assertEquals("Couldn't read whether the AI assistant is paused.", text("state_interact_runtime__error"))
            assertTrue(drawn("btn_emergency_stop"), "a brake doesn't vanish because a read failed")
        }
    }

    @Test
    fun aSignInThatMayNotReadItIsOfferedNeitherPress() {
        assistant.runtime = 403 to """{"detail":"no"}"""
        page {
            until("refused") { text("state_interact_runtime") == "refused" }
            assertTrue(drawn("state_interact_runtime__refused"))
            assertFalse(drawn("btn_emergency_stop") || drawn("btn_interact_resume"))
        }
    }

    /** After an answer the last one stands on screen, and the word still tells that the newest read failed. */
    @Test
    fun aReadThatFailsAfterAnAnswerLeavesTheAnswerAndSaysError() {
        assistant.runtime = 200 to Assistant.state("paused")
        page {
            until("paused") { text("state_interact_runtime") == "populated" }
            assistant.runtime = 500 to "{}"
            assistant.resume = 422 to """{"detail":"no"}"""
            press("btn_interact_resume")
            until("the read after the press failed") { text("state_interact_runtime") == "error" }
            assertTrue(drawn("btn_interact_resume") && drawn("state_interact_runtime__populated"), "the last answer stands")
            assertFalse(drawn("state_interact_runtime__error"), "one sentence about the pause, not two")
        }
    }

    // csd-case: CSD-010 pause=done
    @Test
    fun aPauseNamesTheStepItHoldsTheAssistantAt() {
        assistant.pause = 200 to """{"data":{"success":true,"processor_state":"paused","message":"m","current_step":"perform_dmas"}}"""
        page {
            until("connected") { drawn("btn_emergency_stop") }
            press("btn_emergency_stop")
            until("the step") { "Perform DMAs" in text("state_interact_runtime__populated").orEmpty() }
            val said = text("state_interact_runtime__populated")!!
            assertTrue(said.startsWith("The AI assistant is paused. Messages you send wait until you resume it."), said)
            assertFalse("Restarting" in said, "a restart doesn't resume it: $said")
        }
    }

    /** A step the bundle has no name for is not shown in the assistant's own code word. */
    @Test
    fun aStepWithoutANameIsLeftOut() {
        assistant.pause = 200 to """{"data":{"success":true,"processor_state":"paused","message":"m","current_step":"some_new_step"}}"""
        page {
            until("connected") { drawn("btn_emergency_stop") }
            press("btn_emergency_stop")
            until("paused") { drawn("state_interact_runtime__populated") }
            assertEquals("The AI assistant is paused. Messages you send wait until you resume it.", text("state_interact_runtime__populated"))
        }
    }

    /** What assistant 3.1.1 answers to every pause, whatever it was doing: its first step, which nothing is held at. */
    @Test
    fun theFirstStepIsNotSaidToBeWhereTheWorkIsHeld() {
        assistant.pause = 200 to """{"data":{"success":true,"message":"Processing paused at step: start_round","processor_state":"paused","cognitive_state":"work","queue_depth":0,
            "current_step":"start_round","current_step_schema":{"step_point":"start_round","can_single_step":true,"next_actions":["single_step","resume"]}}}"""
        page {
            until("connected") { drawn("btn_emergency_stop") }
            press("btn_emergency_stop")
            until("paused") { drawn("state_interact_runtime__populated") }
            assertEquals("The AI assistant is paused. Messages you send wait until you resume it.", text("state_interact_runtime__populated"))
        }
    }

    // csd-case: CSD-010 resume=refused
    @Test
    fun aRefusedResumeIsSaidBesideThePauseItLeftStanding() {
        assistant.runtime = 200 to Assistant.state("paused")
        assistant.resume = 200 to """{"data":{"success":false,"processor_state":"paused","message":"Not paused by you"}}"""
        page {
            until("paused") { drawn("btn_interact_resume") }
            press("btn_interact_resume")
            until("the reason") { "Not paused by you" in text("txt_interact_runtime_refusal").orEmpty() }
            assertTrue(drawn("state_interact_runtime__populated"), "what the pause means stays on screen")
            assertTrue(drawn("btn_interact_resume"))
        }
    }

    // ── the history ──

    // csd-case: CSD-010 history=failed
    @Test
    fun aHistoryThatCouldNotBeReadIsNotTheFirstRunPanel() {
        assistant.history = 500 to """{"detail":"boom"}"""
        page {
            until("it failed") { text("state_interact_history") == "error" }
            assertTrue("Couldn't read this conversation. The app keeps trying." in text("state_interact_history__error").orEmpty(), text("state_interact_history__error"))
            assertFalse("500" in text("state_interact_history__error")!! || "HTTP" in text("state_interact_history__error")!!)
            assertFalse(drawn("state_interact_history__empty"), "not: say hello, nothing was said yet")

            // What this device sends meanwhile is drawn, and the failure stays said.
            say("hello")
            until("the bubble") { vm.messages.value.any { it.type == MessageType.USER } }
            later()
            assertEquals("error", text("state_interact_history"))
            assertTrue(drawn("state_interact_history__error"))

            assistant.says("good morning" to true)
            until("the next read answers") { text("state_interact_history") == "populated" && vm.messages.value.any { it.text == "good morning" } }
            assertFalse(drawn("state_interact_history__error"))
            assertNull(vm.historyFailure.value)
        }
    }

    /** Once one has answered, a read that fails leaves the rows as they are: nothing on screen became untrue. */
    // csd-case: CSD-010 history=ok
    @Test
    fun aReadThatFailsLaterTakesNothingAway() {
        assistant.says("good morning" to true)
        page {
            until("read") { text("state_interact_history") == "populated" }
            assistant.history = 500 to "{}"
            val read = assistant.historyReads.get()
            until("asked again") { assistant.historyReads.get() > read }
            later()
            assertEquals("populated", text("state_interact_history"))
            assertFalse(drawn("state_interact_history__error"))
        }
    }

    @Test
    fun anEmptyHistoryIsStillTheFirstRunPanel() = page {
        until("read") { text("state_interact_history") == "empty" }
        assertTrue(drawn("state_interact_history__empty"))
    }

    /** A screen reader reads the bundle's words over the empty chat, not an English label written in code. */
    @Test
    fun theWelcomeIsReadOutInTheBundlesWords() {
        val vm = InteractViewModel(CIRISApiClient(assistant.url, "tok")).also { made += it }
        FirstRunKit.registered.clear()
        SkillsScene(420, 900) { FirstRunKit.Themed { InteractScreen(vm, onNavigateBack = {}) } }.use { page ->
            vm.startPolling()
            val end = System.nanoTime() + 20_000_000_000
            while ("Welcome to Ally" !in page.words()) {
                assertTrue(System.nanoTime() < end, "the welcome is not drawn: ${page.words()}")
                page.frames(2)
                Thread.sleep(20)
            }
            assertFalse("CIRIS Agent" in page.words(), "${page.words()}")
        }
    }

    // ── why a control of the composer is off ──

    @Test
    fun sendSaysWhatItNeedsUntilThereIsSomethingToSend() = page {
        until("connected") { drawn("btn_emergency_stop") }
        until("the reason") { drawn("btn_send__reason") }
        assertEquals("Type a message or attach a file to send.", text("btn_send__reason"))
        assertFalse(TestAutomation.triggerClick("btn_send") && assistant.sends.get() > 0, "and starts nothing")
        vm.onInputTextChanged("hello")
        until("on") { !drawn("btn_send__reason") }
        vm.onInputTextChanged("   ")
        until("blank is nothing to send") { drawn("btn_send__reason") }
    }

    @Test
    fun aFullMessageSaysWhyThePaperclipIsOff() {
        var asked = 0
        fun composer(room: Boolean, on: Boolean = true) = FirstRunKit.Scene(420, 300, 1f) {
            FirstRunKit.Themed {
                ChatInputBarWithBubbles(
                    text = "x", onTextChange = {}, onSend = {}, enabled = on, agentState = AgentProcessingState.IDLE, bubbleEmojis = emptyList(), sseConnected = true,
                    attachedFiles = listOf(PickedFile("a.png", "image/png", "QUFB", 3)), onAttach = { asked++ }, canAttachMore = room, theme = InteractTheme.forLiveBackground(false),
                )
            }
        }.use { it.frames(3); FirstRunKit.registered["btn_attach__reason"]?.text to TestAutomation.triggerClick("btn_attach") }
        val (full, pressed) = composer(room = false)
        assertEquals("This message already carries as many files as it can.", assertNotNull(full))
        assertFalse(pressed && asked > 0, "and starts nothing")
        FirstRunKit.registered.clear()
        assertNull(composer(room = true).first)
        FirstRunKit.registered.clear()
        assertNull(composer(room = false, on = false).first, "with the composer off the reason is another one")
    }
}
