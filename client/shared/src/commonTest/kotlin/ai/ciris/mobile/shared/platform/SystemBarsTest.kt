package ai.ciris.mobile.shared.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The status bar's icons follow the ground the app draws (client 0.6.19): Android's icons were dark on the navy
 * startup screen because they followed the system's day/night setting.
 */
class SystemBarsTest {

    @Test
    fun the_innermost_screen_says_the_ground_and_the_root_returns_when_it_goes() {
        assertNull(SystemBars.darkGround, "no screen has said")
        val root = SystemBars.Request(dark = false)      // the person's light ground
        val startup = SystemBars.Request(dark = true)    // the navy cold start above it
        SystemBars.push(root)
        assertEquals(false, SystemBars.darkGround)
        SystemBars.push(startup)
        assertEquals(true, SystemBars.darkGround, "light icons on the navy startup screen, whatever the ground")
        // The person's ground changing under the startup screen does not cover it.
        root.dark = true
        root.dark = false
        assertEquals(true, SystemBars.darkGround)
        SystemBars.pop(startup)
        assertEquals(false, SystemBars.darkGround, "the shell after startup is on the person's ground again")
        root.dark = true
        assertEquals(true, SystemBars.darkGround, "a dark ground chosen in the app gives light icons on a light phone")
        SystemBars.pop(root)
        assertNull(SystemBars.darkGround)
    }
}
