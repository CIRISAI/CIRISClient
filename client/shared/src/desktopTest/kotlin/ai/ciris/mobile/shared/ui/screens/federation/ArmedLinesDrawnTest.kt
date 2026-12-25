package ai.ciris.mobile.shared.ui.screens.federation

import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.federation.HaltArmed
import ai.ciris.mobile.shared.models.federation.HaltStanding
import ai.ciris.mobile.shared.models.federation.KillSwitchReading
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Whether the emergency stop is armed, as CSD-003's page says it, and when the device is asked again. */
class ArmedLinesDrawnTest {
    private var words = LocalizationHelper.getManager()

    @BeforeTest fun setUp() { words = LocalizationHelper.getManager(); LocalizationHelper.setManager(FirstRunKit.english); FirstRunKit.arm() }
    @AfterTest fun tearDown() { FirstRunKit.disarm(); LocalizationHelper.setManager(words) }

    private fun text(tag: String) = FirstRunKit.registered[tag]?.text

    @Test
    fun eachAnswerHasItsOwnSentence() {
        fun drawn(armed: HaltArmed, holders: Int? = null): Map<String, String?> {
            FirstRunKit.registered.clear()
            return FirstRunKit.Scene(420, 400, 1f) {
                FirstRunKit.Themed { Column { ArmedLines(KillSwitchReading(armed, HaltStanding.NotHalted, holders)) { null } } }
            }.use { it.frames(3); FirstRunKit.registered.mapValues { b -> b.value.text } }
        }
        val yes = drawn(HaltArmed.ARMED, 3)
        assertTrue(yes["txt_killswitch_armed"].orEmpty().startsWith("Armed:"), "$yes")
        assertEquals("Holders who can stop it: 3", yes["txt_constitutional_armed_holders"])
        assertTrue(drawn(HaltArmed.NOT_ARMED)["txt_killswitch_not_armed"].orEmpty().startsWith("Not armed:"))
        assertTrue("does not report it" in drawn(HaltArmed.UNKNOWN)["txt_killswitch_armed_unknown"].orEmpty())
        assertFalse("txt_constitutional_armed_holders" in drawn(HaltArmed.UNKNOWN))
    }

    /** `armed: null` shortly after a start: asked again soon, then at a pace, and never "not armed". */
    @Test
    fun anAnswerThatIsNotThereYetIsAskedForAgain() {
        var asks = 0
        var reading by mutableStateOf(KillSwitchReading(HaltArmed.UNREAD, HaltStanding.NotHalted))
        FirstRunKit.Scene(420, 400, 1f) {
            FirstRunKit.Themed { Column { ArmedLines(reading, soonMs = 1_000, againMs = 300) { asks += 1; null } } }
        }.use { scene ->
            fun until(what: String, holds: () -> Boolean) {
                val end = System.nanoTime() + 10_000_000_000L
                while (!holds()) { assertTrue(System.nanoTime() < end, "$what: asks=$asks ${FirstRunKit.registered.keys}"); scene.frames(1); Thread.sleep(5) }
            }
            scene.frames(3)
            assertEquals("Loading", text("txt_constitutional_armed_reading"))
            assertEquals(0, asks)
            until("asked again") { asks >= 1 }
            until("said that it couldn't be read") { "txt_constitutional_armed_unread" in FirstRunKit.registered }
            assertEquals(
                "This device couldn't read whether a holder's halt would reach it. That doesn't mean it isn't armed.",
                text("txt_constitutional_armed_unread"),
            )
            until("and again") { asks >= 3 }
            reading = KillSwitchReading(HaltArmed.ARMED, HaltStanding.NotHalted, 2)
            until("the answer") { "txt_killswitch_armed" in FirstRunKit.registered }
            val then = asks
            repeat(200) { scene.frames(1); Thread.sleep(5) }
            assertEquals(then, asks, "an answer ends the asking")
        }
    }
}
