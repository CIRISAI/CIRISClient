package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.theme.Ground
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The first-run parts, headless, driven the way the automation server drives
 * them: `/click` is [TestAutomation.triggerClick], `/input` is
 * [TestAutomation.requestTextInput], and what a harness sees is what
 * registered ([FirstRunKit.registered]).
 */
class FirstRunPartsTest {

    @BeforeTest fun arm() = FirstRunKit.arm()
    @AfterTest fun disarm() = FirstRunKit.disarm()

    private val seen get() = FirstRunKit.registered

    // ── StepFlow ────────────────────────────────────────────────────────────

    @Test
    fun the_position_counts_only_the_steps_present() {
        // The agent step does not apply on this build: absent, and not counted.
        val present = listOf("you", "secure", "private", "review")
        assertEquals(2 to 4, stepPosition(present, "secure"))
        assertEquals(4 to 4, stepPosition(present, "review"))
        assertFailsWith<IllegalArgumentException> { stepPosition(present, "agent") }
    }

    @Test
    fun the_bar_shows_the_position_over_the_steps_present() {
        FirstRunKit.Scene(390, 844, 2f) {
            FirstRunKit.Themed { SampleWizard(start = "review", steps = listOf("you", "secure", "private", "review"), prefill = true) }
        }.use { s ->
            s.frames(20)
            // Back on the review step goes to "private", skipping the absent agent step.
            assertTrue(TestAutomation.triggerClick("${Sample.FLOW}__back.review"))
            s.frames(20)
            assertNotNull(seen["${Sample.FLOW}.private"], "Back from review lands on private: ${seen.keys}")
        }
    }

    @Test
    fun next_with_a_missing_answer_scrolls_to_it_and_marks_it_and_does_not_advance() {
        var advanced = 0
        var answer by mutableStateOf<String?>(null)
        val q = "opt_test_flow_far"
        FirstRunKit.Scene(360, 640, 2f) {
            FirstRunKit.Themed {
                StepFlow(
                    tag = "step_test_flow", steps = listOf("a", "b"), current = "a", title = "A long step",
                    onNext = { advanced++ }, onBack = null,
                    missing = if (answer == null) StepMissing(q, "Choose one to continue.") else null,
                ) {
                    Spacer(Modifier.height(1400.dp)) // the question is far below the fold
                    Choice(
                        tag = q, question = "The far question",
                        options = listOf(ChoiceOption("x", "X"), ChoiceOption("y", "Y")),
                        selected = answer, onSelect = { answer = it },
                    )
                }
            }
        }.use { s ->
            s.frames(20)
            val before = assertNotNull(seen[q])
            // Clipped by the scroll, an off-screen element registers a zero box.
            assertTrue(before.h == 0 || before.y >= s.heightPx, "the question starts below the fold: $before")
            assertNull(seen["${q}__error"], "nothing is marked before Next is pressed")
            assertNotNull(seen["step_test_flow__more.a"], "more below is signalled")

            assertTrue(TestAutomation.triggerClick("step_test_flow__next.a"), "Next is never disabled for a missing answer")
            s.frames(60)
            assertEquals(0, advanced, "Next with a missing answer does not advance")
            val after = assertNotNull(seen[q])
            assertTrue(after.h > 0 && after.y >= 0 && after.y + after.h <= s.heightPx - 120, "the missing question is brought wholly into view, above the bar: $after")
            val mark = assertNotNull(seen["${q}__error"], "the missing question is marked")
            assertEquals("Choose one to continue.", mark.text)
            assertNull(seen["step_test_flow__more.a"], "at the bottom, the more-below cue is gone")

            assertTrue(TestAutomation.triggerClick("$q.y"))
            s.frames(10)
            assertNull(seen["${q}__error"], "answering clears the mark")
            assertEquals("y", seen[q]?.text)
            assertTrue(TestAutomation.triggerClick("step_test_flow__next.a"))
            s.frames(5)
            assertEquals(1, advanced, "with nothing missing, Next advances")
        }
    }

    @Test
    fun next_pressed_before_the_frame_that_draws_an_answer_given_decides_on_the_answer() {
        // The drawn `missing` is a frame behind: the answer was given, the frame that clears the mark has not run.
        // The press asks `stillMissing` and advances (the iOS card first run, local leg 2026-12-10).
        var advanced = 0
        var given = false
        val q = "opt_test_flow_q"
        FirstRunKit.Scene(360, 640, 2f) {
            FirstRunKit.Themed {
                StepFlow(
                    tag = "step_test_flow", steps = listOf("a", "b"), current = "a", title = "A step",
                    onNext = { advanced++ }, onBack = null,
                    missing = StepMissing(q, "Choose one to continue."),
                    stillMissing = { !given },
                ) {
                    Choice(
                        tag = q, question = "The question",
                        options = listOf(ChoiceOption("x", "X")), selected = null, onSelect = {},
                    )
                }
            }
        }.use { s ->
            s.frames(10)
            assertTrue(TestAutomation.triggerClick("step_test_flow__next.a"))
            s.frames(5)
            assertEquals(0, advanced, "still missing at the press: Next marks and stays")
            given = true
            assertTrue(TestAutomation.triggerClick("step_test_flow__next.a"))
            s.frames(5)
            assertEquals(1, advanced, "given before the press, though not yet drawn: Next advances")
        }
    }

    @Test
    fun the_first_step_has_no_back_and_the_slots_derive_from_the_tag() {
        FirstRunKit.Scene(390, 844, 2f) { FirstRunKit.Themed { SampleWizard(start = "you", prefill = true) } }.use { s ->
            s.frames(20)
            assertNull(seen["${Sample.FLOW}__back.you"])
            assertNotNull(seen["${Sample.FLOW}__next.you"])
            assertEquals("Tell us about yourself", seen["${Sample.FLOW}.you"]?.text)
            assertTrue(TestAutomation.triggerClick("${Sample.FLOW}__next.you"))
            s.frames(20)
            assertNotNull(seen["${Sample.FLOW}__back.secure"])
            assertNotNull(seen["${Sample.FLOW}.secure"])
        }
    }

    // ── Choice ──────────────────────────────────────────────────────────────

    @Test
    fun a_choice_preselects_nothing_and_reports_what_was_picked() {
        var picked by mutableStateOf<String?>(null)
        FirstRunKit.Scene(390, 600, 2f) {
            FirstRunKit.Themed {
                Choice(
                    tag = "opt_test_q", question = "Q",
                    options = listOf(ChoiceOption("a", "A", cost = "gives, costs"), ChoiceOption("b", "B", unavailable = "Not here.")),
                    selected = picked, onSelect = { picked = it },
                )
            }
        }.use { s ->
            s.frames(5)
            assertNull(seen["opt_test_q"]?.text, "nothing is preselected")
            assertEquals("gives, costs", seen["opt_test_q__cost.a"]?.text)
            assertFalse(TestAutomation.triggerClick("opt_test_q.b"), "an unavailable answer refuses a press")
            assertTrue(TestAutomation.triggerClick("opt_test_q.a"))
            s.frames(5)
            assertEquals("a", picked)
            assertEquals("a", seen["opt_test_q"]?.text)
        }
    }

    @Test
    fun a_yes_no_starts_unanswered_and_a_locked_one_refuses() {
        var v by mutableStateOf<Boolean?>(null)
        FirstRunKit.Scene(390, 600, 2f) {
            FirstRunKit.Themed {
                Column {
                    ChoiceYesNo(tag = "opt_test_yn", question = "Share?", value = v, onChange = { v = it })
                    ChoiceYesNo(tag = "opt_test_locked", question = "Sign in", value = true, onChange = {}, locked = "Always on for a computer.")
                }
            }
        }.use { s ->
            s.frames(5)
            assertNull(seen["opt_test_yn"]?.text)
            assertTrue(TestAutomation.triggerClick("opt_test_yn.no"))
            s.frames(3)
            assertEquals(false, v)
            assertEquals("no", seen["opt_test_yn"]?.text)
            assertFalse(TestAutomation.triggerClick("opt_test_locked.no"))
            assertEquals("yes", seen["opt_test_locked"]?.text)
        }
    }

    // ── Field ───────────────────────────────────────────────────────────────

    @Test
    fun a_field_takes_typed_text_through_the_automation_driver_and_reports_it() {
        var name by mutableStateOf("")
        var secret by mutableStateOf("")
        FirstRunKit.Scene(390, 600, 2f) {
            FirstRunKit.Themed {
                Column {
                    Field(tag = "input_test_name", label = "Name", value = name, onValueChange = { name = it })
                    Field(tag = "input_test_secret", label = "Password", value = secret, onValueChange = { secret = it }, password = true)
                }
            }
        }.use { s ->
            s.frames(3)
            assertTrue(TestAutomation.hasInputSink("input_test_name"))
            TestAutomation.requestTextInput("input_test_name", "Ada", clearFirst = true)
            s.frames(3)
            assertEquals("Ada", name)
            assertEquals("Ada", TestAutomation.inputValue("input_test_name"), "the field reports what it holds")
            assertEquals("Ada", seen["input_test_name"]?.text)

            assertTrue(TestAutomation.hasInputSink("input_test_secret"))
            TestAutomation.requestTextInput("input_test_secret", "hunter22", clearFirst = true)
            s.frames(3)
            assertEquals("hunter22", secret, "a password is typed into")
            assertNull(TestAutomation.inputValue("input_test_secret"), "and never echoed")
            assertNull(seen["input_test_secret"]?.text)
            assertEquals("Show", seen["input_test_secret__reveal"]?.text)
            assertTrue(TestAutomation.triggerClick("input_test_secret__reveal"))
            s.frames(3)
            assertEquals("Hide", seen["input_test_secret__reveal"]?.text)
        }
    }

    // ── Disclosure ──────────────────────────────────────────────────────────

    @Test
    fun a_closed_disclosure_keeps_its_values() {
        var device by mutableStateOf("Mac mini")
        FirstRunKit.Scene(390, 700, 2f) {
            FirstRunKit.Themed {
                Disclosure(tag = "btn_test_advanced", summary = "Device name: $device") {
                    Field(tag = "input_test_device", label = "Device name", value = device, onValueChange = { device = it })
                }
            }
        }.use { s ->
            s.frames(5)
            assertEquals("closed", seen["btn_test_advanced"]?.text, "closed by default")
            assertNull(seen["input_test_device"], "nothing inside is drawn while closed")
            assertTrue(TestAutomation.triggerClick("btn_test_advanced"))
            s.frames(30)
            assertEquals("open", seen["btn_test_advanced"]?.text)
            TestAutomation.requestTextInput("input_test_device", "Kitchen tablet", clearFirst = true)
            s.frames(3)
            assertTrue(TestAutomation.triggerClick("btn_test_advanced"))
            s.frames(30)
            assertNull(seen["input_test_device"])
            assertEquals("Kitchen tablet", device, "closing loses nothing")
            assertTrue(TestAutomation.triggerClick("btn_test_advanced"))
            s.frames(30)
            assertEquals("Kitchen tablet", seen["input_test_device"]?.text, "reopened, the value is still there")
        }
    }

    // ── ReviewLine / ApplyLine ──────────────────────────────────────────────

    @Test
    fun review_and_apply_lines_carry_their_answer_status_and_acts() {
        var changed = 0
        var retried = 0
        FirstRunKit.Scene(390, 600, 2f) {
            FirstRunKit.Themed {
                Column {
                    ReviewLine("row_test_review", "name", "Name", "Ada", onChange = { changed++ })
                    ApplyLine("row_test_apply", "claim", "Make this device yours", ApplyStatus.Failed("No answer."), onRetry = { retried++ })
                    ApplyLine("row_test_apply", "session", "Sign you in", ApplyStatus.Working, onRetry = null)
                }
            }
        }.use { s ->
            s.frames(5)
            assertEquals("Ada", seen["row_test_review.name"]?.text)
            assertTrue(TestAutomation.triggerClick("row_test_review__act.name")); assertEquals(1, changed)
            assertEquals("failed", seen["row_test_apply.claim"]?.text)
            assertEquals("failed", seen["row_test_apply__flag.claim"]?.text)
            assertTrue(TestAutomation.triggerClick("row_test_apply__act.claim")); assertEquals(1, retried)
            assertEquals("pending", seen["row_test_apply__flag.session"]?.text)
            assertNull(seen["row_test_apply__act.session"], "only a failed item offers to try again")
        }
    }

    // ── The school ──────────────────────────────────────────────────────────

    private fun pixels(img: Image): IntArray {
        val b = Bitmap.makeFromImage(img)
        return IntArray(b.width * b.height) { b.getColor(it % b.width, it / b.width) }
    }

    private fun schoolFrames(reduced: Boolean, ground: Ground = Ground.PAPER): Pair<IntArray, IntArray> =
        FirstRunKit.Scene(390, 200, 2f) { FirstRunKit.Themed(ground, reduced = reduced) { SchoolBand() } }.use { s ->
            val a = pixels(s.frames(10))
            val b = pixels(s.frames(90)) // ~1.5 s later
            a to b
        }

    @Test
    fun reduced_motion_draws_a_still_school() {
        for (g in Ground.entries) {
            val (a, b) = schoolFrames(reduced = true, ground = g)
            assertTrue(a.contentEquals(b), "$g: with motion reduced, the school must not move")
            assertTrue(a.toSet().size > 50, "$g: the still frame is a picture, not a blank")
        }
        val (a, b) = schoolFrames(reduced = false)
        assertFalse(a.contentEquals(b), "with motion on, the school swims")
    }

    @Test
    fun the_simulation_is_capped_deterministic_and_stays_in_the_water() {
        val one = SchoolSim().apply { layout(1600f, 184f) }
        val two = SchoolSim().apply { layout(1600f, 184f) }
        assertTrue(one.n <= SCHOOL_MAX_FISH)
        repeat(600) { one.advance(1f / 60f); two.advance(1f / 60f) } // ten seconds
        for (i in 0 until one.n) {
            assertEquals(one.x[i], two.x[i]); assertEquals(one.y[i], two.y[i])
            assertTrue(one.x[i] in -40f..1640f && one.y[i] in -20f..184f, "fish $i left the band: ${one.x[i]}, ${one.y[i]}")
        }
        assertEquals(34, SchoolSim().apply { layout(390f, 184f) }.n, "a phone carries one school")
    }
}
