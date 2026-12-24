package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.Platform
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * CSD-022 §6.1: `ShellPlacementTest` pins that a node build's NAV has no LLM or
 * Interface surface, but Settings rendered `btn_llm_settings`,
 * `btn_viz_settings` and the agent-mode section on every build, so both were
 * reachable through a door the rail had closed. This pins REACHABILITY: what
 * the Settings screen itself offers per build.
 */
class SettingsPlanesTest {

    @Test
    fun aNodeBuildIsNotOfferedTheAgentsPlane() {
        assertFalse(SettingsPlanes.showsAgentPlane(hasAgent = false))
    }

    @Test
    fun aNodeBuildIsNotOfferedAGroundSearchItsNodeCannotServe() {
        // /v1/setup/location* is served by CIRISAgent only (setup/location.py).
        assertFalse(SettingsPlanes.showsGroundSearch(hasAgent = false))
    }

    @Test
    fun anAgentBuildKeepsBoth() {
        assertTrue(SettingsPlanes.showsAgentPlane(hasAgent = true))
        assertTrue(SettingsPlanes.showsGroundSearch(hasAgent = true))
    }

    /** It clears a file in this device's own home and starts the app again, which must end in a set-up AI assistant. */
    @Test
    fun settingUpAgainIsOfferedOnlyWhereSetupThenOpensForTheAssistantShown() {
        fun offered(
            hasAgent: Boolean = true,
            device: String = "http://127.0.0.1:4243",
            opens: Boolean = true,
            on: Platform = Platform.DESKTOP,
        ) = SettingsPlanes.offersSetUpAgain(hasAgent, device, opens, on)

        for (on in listOf(Platform.ANDROID, Platform.IOS, Platform.DESKTOP)) assertTrue(offered(on = on), "$on")
        assertFalse(offered(on = Platform.WEB), "a browser has no such file: nothing would be cleared")
        assertFalse(offered(hasAgent = false), "there is none to set up again")
        assertFalse(offered(device = "http://192.168.1.5:4243"), "this device's would be cleared, not the one shown")
        assertFalse(offered(opens = false), "the AI assistant would be gone, and no setup would bring it back")
    }
}
