package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.platform.TestAutomation
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.use
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **A Refresh that is off says why** (CIRISClient#700, CSD/5 L5). It was a grey glyph without a word, which reads as
 * broken; the word waits a moment, so that a read that answers at once doesn't make the bar flicker.
 */
class RefreshActionDrawnTest {
    private val tag = "btn_page_refresh"
    private val reason = "${tag}__reason"

    @BeforeTest fun arm() = FirstRunKit.arm()

    @AfterTest fun disarm() = FirstRunKit.disarm()

    private fun until(scene: FirstRunKit.Scene, what: String, holds: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000L
        while (!holds()) {
            assertTrue(System.nanoTime() < end, "$what; drawn: ${FirstRunKit.registered.keys.sorted()}")
            scene.frames(1)
            Thread.sleep(10)
        }
    }

    @Test
    fun whileAReadIsOutItIsOffAndSaysWhy() {
        val reading = mutableStateOf(false)
        var asked = 0
        FirstRunKit.Scene(420, 120, 1f) {
            FirstRunKit.Themed { RefreshAction(tag, reading = reading.value, onRefresh = { asked++ }) }
        }.use { scene ->
            scene.frames(3)
            assertNull(FirstRunKit.registered[reason], "a Refresh that is on gives a reason")
            assertTrue(TestAutomation.triggerClick(tag))
            assertEquals(1, asked)

            reading.value = true
            scene.frames(2)
            assertNull(FirstRunKit.registered[reason], "the reason came at once: a quick answer would make it flicker")
            until(scene, "no reason beside a Refresh that is off") { reason in FirstRunKit.registered }
            assertEquals("Loading", FirstRunKit.registered.getValue(reason).text)
            assertFalse(TestAutomation.triggerClick(tag), "a Refresh that is off can be pressed")
            assertEquals(1, asked)

            reading.value = false
            until(scene, "the reason stayed after the answer") { reason !in FirstRunKit.registered }
            assertTrue(TestAutomation.triggerClick(tag))
            assertEquals(2, asked)
        }
    }

    /** A page that draws its own glyph keeps it. */
    @Test
    fun itDrawsThePagesOwnGlyph() {
        FirstRunKit.Scene(420, 120, 1f) {
            FirstRunKit.Themed { RefreshAction(tag, reading = false, onRefresh = {}) { Text("again") } }
        }.use { scene ->
            scene.frames(3)
            assertNotNull(FirstRunKit.registered[tag])
        }
    }

    /**
     * No page goes back to a refresh glyph that greys without a word. A glyph of its own that can be off has to be
     * [RefreshAction]; the ones still listed say why in another place, or are followed in #700.
     */
    @Test
    fun noPageGreysItsRefreshWithoutAWord() {
        val ui = File("src/commonMain/kotlin/ai/ciris/mobile/shared/ui")
        assertTrue(ui.isDirectory, "run from client/shared: ${File(".").absolutePath}")
        val found = ui.walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            val text = file.readText()
            Regex("""\bIconButton\(""").findAll(text).map { argumentsAt(text, it.range.last + 1) }
                .filter { "enabled = !" in it }
                .mapNotNull { Regex(""""(btn_\w*refresh)"""").find(it)?.groupValues?.get(1) }
        }.toSortedSet()
        assertEquals(greyWithoutAWord, found, "a page's Refresh greys without a word: draw it with RefreshAction")
    }

    /** What stands between the bracket that opens before [start] and the one that closes it. */
    private fun argumentsAt(text: String, start: Int): String {
        var depth = 1
        var at = start
        while (depth > 0) {
            when (text[at++]) { '(' -> depth++; ')' -> depth-- }
        }
        return text.substring(start, at - 1)
    }

    private val greyWithoutAWord = sortedSetOf(
        "btn_chat_refresh", // says it under the room's name, txt_chat_refresh_reason
        "btn_audit_refresh", "btn_environment_refresh", "btn_graph_memory_refresh", "btn_memory_refresh",
        "btn_scheduler_refresh", "btn_services_refresh", "btn_sessions_refresh", "btn_system_refresh",
        "btn_telemetry_refresh", "btn_tickets_refresh", "btn_tools_refresh", "btn_users_refresh", "btn_wa_refresh",
    )
}
