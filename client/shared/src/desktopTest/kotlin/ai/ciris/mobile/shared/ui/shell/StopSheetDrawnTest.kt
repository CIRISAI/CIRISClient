package ai.ciris.mobile.shared.ui.shell

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.ImageComposeScene
import ai.ciris.mobile.shared.viewmodels.InteractViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.unit.Density
import androidx.lifecycle.ViewModel
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** "Stop everything" (CSD-145), drawn: what the sheet says and offers after each answer the press can get. */
class StopSheetDrawnTest {
    private val asked = CopyOnWriteArrayList<String>()
    private var answer = 200
    private val made = mutableListOf<ViewModel>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            ex.requestBody.use { it.readBytes() }
            val path = ex.requestURI.path
            asked += "${ex.requestMethod} $path"
            val (status, out) = when (path) {
                "/v1/system/shutdown" -> answer to """{"data":{"status":"ok"}}"""
                else -> 200 to """{"data":{"status":"healthy","cognitive_state":"WORK"}}"""
            }
            val bytes = out.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(status, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        start()
    }

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        FirstRunKit.arm()
    }

    @AfterTest
    fun tearDown() {
        FirstRunKit.disarm()
        stopViewModels(made)
        server.stop(0)
        Dispatchers.resetMain()
    }

    private fun drawn() = FirstRunKit.registered.keys.filter { it.startsWith("state_stop_") || it.startsWith("btn_stop_") }.sorted()

    /** Opens the sheet, presses Stop, and gives the page once the sheet has drawn one of [settled]. */
    private fun press(answer: Int, vararg settled: String, then: (tick: () -> Unit, open: () -> Boolean) -> Unit) {
        this.answer = answer
        val viewModel = InteractViewModel(CIRISApiClient("http://127.0.0.1:${server.address.port}", "tok")).also { made += it }
        val open = mutableStateOf(true)
        ImageComposeScene(width = 900, height = 1400, density = Density(1f), content = {
            FirstRunKit.Themed {
                val outcome by viewModel.stopOutcome.collectAsState()
                if (open.value) {
                    StopSheet(
                        hasAgent = true, outcome = outcome,
                        onConfirm = { viewModel.shutdown(emergency = true) },
                        onDismiss = { open.value = false; viewModel.clearStopOutcome() },
                    )
                }
            }
        }).use { scene ->
            var clock = 0L
            fun tick() { scene.render(clock).close(); clock += 16_000_000L }
            fun until(what: String, met: () -> Boolean) {
                val end = System.currentTimeMillis() + 15_000
                while (!met()) { check(System.currentTimeMillis() < end) { "$what: ${drawn()}" }; tick(); Thread.sleep(5) }
            }
            until("the sheet") { "btn_stop_confirm" in drawn() && "btn_stop_cancel" in drawn() }
            assertEquals(emptyList(), asked.filter { "shutdown" in it }, "nothing is asked before the press")
            assertTrue(TestAutomation.triggerClick("btn_stop_confirm"))
            until("the answer") { settled.any { it in drawn() } }
            assertEquals(listOf("POST /v1/system/shutdown"), asked.filter { "shutdown" in it })
            then({ repeat(3) { tick() } }, { open.value })
        }
    }

    // csd-case: CSD-145 stop=done
    @Test
    fun anAcceptedStopSaysThatItWasSentAndCanBeClosedAtOnce() = press(200, "state_stop_sent") { tick, open ->
        assertEquals(listOf("btn_stop_close", "state_stop_sent"), drawn())
        assertTrue(TestAutomation.triggerClick("btn_stop_close"))
        tick()
        assertEquals(false, open())
        assertEquals(emptyList(), drawn())
    }

    // csd-case: CSD-145 stop=refused
    @Test
    fun aRefusedStopSaysThatTheAssistantWasNotStopped() = press(403, "state_stop_not_confirmed") { _, _ ->
        assertEquals(listOf("btn_stop_close", "state_stop_not_confirmed"), drawn())
    }

    // csd-case: CSD-145 stop=failed
    @Test
    fun aStopWithoutAnAnswerSaysThatTheAssistantWasNotStopped() = press(500, "state_stop_not_confirmed") { _, _ ->
        assertEquals(listOf("btn_stop_close", "state_stop_not_confirmed"), drawn())
    }

    /** Not over yet, or not to be told: it says so, and offers to look again. */
    @Test
    fun whereItIsNotOverTheSheetSaysSoAndLooksAgain() {
        for ((outcome, says) in listOf(ai.ciris.mobile.shared.viewmodels.StopOutcome.UNCLEAR to "state_stop_unclear", ai.ciris.mobile.shared.viewmodels.StopOutcome.STILL_ENDING to "state_stop_still_ending")) {
            var again = 0
            FirstRunKit.Scene(900, 1400, 1f) {
                FirstRunKit.Themed { StopSheet(hasAgent = true, onConfirm = {}, onDismiss = {}, outcome = outcome, onCheckAgain = { again++ }) }
            }.use { s ->
                s.frames(30)
                assertEquals(listOf("btn_stop_check_again", "btn_stop_close", says), drawn())
                assertTrue(TestAutomation.triggerClick("btn_stop_check_again"))
                assertEquals(1, again)
            }
        }
    }
}
