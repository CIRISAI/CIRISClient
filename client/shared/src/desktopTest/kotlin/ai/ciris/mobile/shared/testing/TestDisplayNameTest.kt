package ai.ciris.mobile.shared.testing

import ai.ciris.mobile.shared.ceg.PersonNames
import ai.ciris.mobile.shared.ceg.personName
import ai.ciris.mobile.shared.platform.TestAutomation
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The harness's `display_name` part reaches the app through POST /display-name, which the shared handler serves on
 * all three servers. It is a DISPLAY override for marketing scenes (Eric's ruling: the CI label on the network
 * record stays): test mode only, never what reaches the node, never stored.
 */
class TestDisplayNameTest {
    private val urn = "urn:ietf:params:oauth:ckt:sha-256:displaynametest"

    private fun testMode(on: Boolean) = TestAutomation.configure({ _, _, _, _, _, _ -> }, {}, {}, {}, { on })

    @BeforeTest fun setUp() {
        TestDisplayName.reset()
        PersonNames.learnOwn(urn, "Eric")
    }

    @AfterTest fun tearDown() {
        TestDisplayName.reset()
        testMode(false)
    }

    @Test
    fun outside_test_mode_the_route_is_refused_and_nothing_changes() {
        testMode(false)
        val r = TestAutomationHandler.handleDisplayName(DisplayNameRequest("Maya"))
        assertFalse(r.success)
        assertTrue(r.error!!.startsWith("not_test_mode"), r.error)
        assertNull(TestDisplayName.current(testMode = true), "a refused call must set nothing, even for later")
        assertEquals("Eric", personName(urn))
        assertEquals("", TestAutomationHandler.handleState().displayName)
    }

    @Test
    fun the_explicit_gate_refuses_whatever_the_platform_says() {
        testMode(true)
        assertFalse(TestAutomationHandler.handleDisplayName(DisplayNameRequest("Maya"), testMode = false).success)
        assertNull(TestDisplayName.current(testMode = true))
    }

    @Test
    fun in_test_mode_only_what_is_shown_changes() {
        testMode(true)
        val r = TestAutomationHandler.handleDisplayName(DisplayNameRequest("  Maya  "))
        assertTrue(r.success, r.error)
        assertEquals("Maya", r.text)
        assertEquals("Maya", personName(urn), "the owner's own name, wherever it is drawn")
        assertEquals("Maya", TestDisplayName.shown("Eric"))
        assertEquals("Maya", TestAutomationHandler.handleState().displayName)
        // What reaches the node (OwnNameSync puts ownOf) is the person's own name, untouched.
        assertEquals("Eric", PersonNames.ownOf(urn))
    }

    @Test
    fun a_set_override_is_not_shown_once_test_mode_is_off() {
        testMode(true)
        TestAutomationHandler.handleDisplayName(DisplayNameRequest("Maya"))
        testMode(false)
        assertEquals("Eric", personName(urn))
        assertEquals("Eric", TestDisplayName.shown("Eric"))
        assertEquals("", TestAutomationHandler.handleState().displayName)
    }

    @Test
    fun blank_clears_and_a_bad_name_is_refused() {
        testMode(true)
        TestAutomationHandler.handleDisplayName(DisplayNameRequest("Maya"))
        val long = TestAutomationHandler.handleDisplayName(DisplayNameRequest("x".repeat(TestDisplayName.MAX_CHARS + 1)))
        assertFalse(long.success)
        assertFalse(TestAutomationHandler.handleDisplayName(DisplayNameRequest("Ma\u0007ya")).success)
        assertEquals("Maya", TestDisplayName.current(), "a refusal leaves the name in force")
        assertTrue(TestAutomationHandler.handleDisplayName(DisplayNameRequest("")).success)
        assertNull(TestDisplayName.current())
        assertEquals("Eric", personName(urn))
    }
}
