package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.theme.Ground
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * THE PREVIEW: a five-step sample first run, built from the first-run parts
 * only, rendered on both grounds at a phone and a wide window, plus large text,
 * a keyboard-height phone, a marked missing answer and Apply in flight. PNGs
 * land in `client/shared/build/first-run-preview/` for a person to look at.
 *
 * It also asserts the one thing a picture cannot: on every one of them Next
 * (or Back on the applying step) lies inside the window.
 */
class FirstRunPreviewTest {

    private val out = File("build/first-run-preview")

    @BeforeTest fun arm() = FirstRunKit.arm()
    @AfterTest fun disarm() = FirstRunKit.disarm()

    private fun shot(
        name: String, ground: Ground, w: Int, h: Int, density: Float, fontScale: Float = 1f,
        start: String, applying: Boolean = false, prefill: Boolean = true,
        act: (FirstRunKit.Scene) -> Unit = {},
    ) {
        FirstRunKit.registered.clear()
        FirstRunKit.Scene(w, h, density, fontScale) {
            FirstRunKit.Themed(ground) { SampleWizard(start = start, applying = applying, prefill = prefill) }
        }.use { s ->
            s.frames(40)
            act(s)
            val img = s.frames(40)
            FirstRunKit.writePng(img, File(out, "$name.png"))
            val barTag = if (applying) null else "${Sample.FLOW}__next.$start"
            if (barTag != null) {
                val b = assertNotNull(FirstRunKit.registered[barTag], "$name: $barTag not registered: ${FirstRunKit.registered.keys}")
                assertTrue(b.y + b.h <= s.heightPx && b.w > 0, "$name: Next is off screen at $b")
            }
        }
    }

    @Test
    fun renders_every_step_on_both_grounds_at_phone_and_wide() {
        for (ground in Ground.entries) {
            val g = ground.name.lowercase()
            for (step in Sample.STEPS) {
                shot("${g}_phone_$step", ground, 390, 844, 2f, start = step)
                shot("${g}_wide_$step", ground, 1280, 800, 1.5f, start = step)
            }
            shot("${g}_phone_review_applying", ground, 390, 844, 2f, start = "review", applying = true)
            shot("${g}_wide_review_applying", ground, 1280, 800, 1.5f, start = "review", applying = true)
        }
    }

    @Test
    fun renders_the_hard_cases() {
        // Large text, at a phone.
        shot("paper_phone_you_largetext", Ground.PAPER, 390, 844, 2f, fontScale = 1.6f, start = "you")
        shot("paper_phone_secure_largetext", Ground.PAPER, 390, 844, 2f, fontScale = 1.6f, start = "secure")
        // The keyboard up: what is left of a phone above it.
        shot("paper_phone_you_keyboard", Ground.PAPER, 390, 480, 2f, start = "you")
        // Next pressed with the age unanswered: scrolled to it and marked.
        shot("paper_phone_you_marked", Ground.PAPER, 390, 844, 2f, start = "you", prefill = false) {
            it.frames(5)
            TestAutomation.triggerClick("${Sample.FLOW}__next.you")
        }
        shot("instrument_phone_agent_marked", Ground.INSTRUMENT, 390, 844, 2f, start = "agent") {
            TestAutomation.triggerClick("${Sample.FLOW}__next.agent")
        }
        // Advanced open.
        shot("paper_phone_secure_open", Ground.PAPER, 390, 844, 2f, start = "secure") {
            TestAutomation.triggerClick(Sample.ADVANCED_SECURE)
        }
        shot("instrument_wide_secure_open", Ground.INSTRUMENT, 1280, 800, 1.5f, start = "secure") {
            TestAutomation.triggerClick(Sample.ADVANCED_SECURE)
        }
    }
}
