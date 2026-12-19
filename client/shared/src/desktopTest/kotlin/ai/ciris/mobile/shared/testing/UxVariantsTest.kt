package ai.ciris.mobile.shared.testing

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The A/B arm's UX variants (the harness's `ab_variant`): test mode only, "control" when absent, /state reports them. */
class UxVariantsTest {
    @AfterTest fun tearDown() {
        UxVariants.load(emptyMap(), testMode = false)
    }

    @Test
    fun absent_is_control_and_the_demo_variant_is_reported() {
        UxVariants.load(mapOf("PATH" to "/bin"), testMode = true)
        assertEquals(UxVariants.CONTROL, UxVariants.of(UxVariants.DEMO))
        assertEquals(mapOf("CIRIS_VARIANT_DEMO" to "control", "CIRIS_VARIANT_SHELL" to "control"), UxVariants.reported())
        assertEquals(mapOf("CIRIS_VARIANT_DEMO" to "control", "CIRIS_VARIANT_SHELL" to "control"), TestAutomationHandler.handleState().variants)
    }

    @Test
    fun arm_b_turns_a_variant_on_in_test_mode() {
        UxVariants.load(mapOf("CIRIS_VARIANT_DEMO" to "on", "CIRIS_VARIANT_ONBOARDING" to "refactor", "HOME" to "/h"), testMode = true)
        assertEquals("on", UxVariants.of("DEMO"))
        assertEquals("on", UxVariants.of("CIRIS_VARIANT_DEMO"))
        assertEquals("refactor", UxVariants.of("ONBOARDING"))
        assertEquals(
            mapOf("CIRIS_VARIANT_DEMO" to "on", "CIRIS_VARIANT_SHELL" to "control", "CIRIS_VARIANT_ONBOARDING" to "refactor"),
            TestAutomationHandler.handleState().variants,
        )
    }

    @Test
    fun outside_test_mode_nothing_is_taken_and_what_was_is_forgotten() {
        UxVariants.load(mapOf("CIRIS_VARIANT_DEMO" to "on"), testMode = true)
        val got = UxVariants.load(mapOf("CIRIS_VARIANT_DEMO" to "on"), testMode = false)
        assertTrue(got.isEmpty())
        assertEquals(UxVariants.CONTROL, UxVariants.of(UxVariants.DEMO))
    }

    @Test
    fun test_mode_holds_the_animation_still_unless_motion_is_asked_for() {
        UxVariants.load(emptyMap(), testMode = false)
        assertEquals(false, UxVariants.holdsStill())
        UxVariants.load(mapOf("CIRIS_VARIANT_DEMO" to "on"), testMode = true)
        assertEquals(true, UxVariants.holdsStill())
        assertEquals(null, UxVariants.reported()["CIRIS_VARIANT_MOTION"], "MOTION is reported only when given")
        UxVariants.load(mapOf("CIRIS_VARIANT_MOTION" to "on"), testMode = true)
        assertEquals(false, UxVariants.holdsStill())
        // MOTION is not a known variant: /state reports it only when given
        assertEquals("on", UxVariants.reported()["CIRIS_VARIANT_MOTION"])
        UxVariants.load(mapOf("CIRIS_VARIANT_MOTION" to "on"), testMode = false)
        assertEquals(false, UxVariants.holdsStill())
    }

    @Test
    fun a_pair_the_harness_would_not_emit_is_ignored() {
        UxVariants.load(
            mapOf("CIRIS_VARIANT_demo" to "on", "CIRIS_VARIANT_X" to "a b", "CIRIS_VARIANT_OK" to "yes"),
            testMode = true,
        )
        assertEquals(UxVariants.CONTROL, UxVariants.of("demo"))
        assertEquals(UxVariants.CONTROL, UxVariants.of("X"))
        assertEquals("yes", UxVariants.of("OK"))
        val many = (1..30).associate { "CIRIS_VARIANT_V$it" to "on" }
        assertEquals(UxVariants.MAX, UxVariants.load(many, testMode = true).size)
    }
}
