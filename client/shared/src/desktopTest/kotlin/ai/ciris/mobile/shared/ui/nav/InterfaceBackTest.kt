package ai.ciris.mobile.shared.ui.nav

import ai.ciris.mobile.shared.InterfaceDoor
import ai.ciris.mobile.shared.Screen
import ai.ciris.mobile.shared.interfaceBack
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * **Back from Interface goes to the page that opened it** (CSD-026, `exit:`; CIRISClient#703): Me › Preferences, or Settings
 * from its Visualization card. Both back maps sent it to Settings, a page most people had not come from.
 */
class InterfaceBackTest {
    private val preferences = Screen.MePage("preferences")

    @Test
    fun itGoesToThePageThatOpenedIt() {
        assertEquals(Screen.Settings, interfaceBack(Screen.Settings, hasAgent = true))
        assertEquals(preferences, interfaceBack(preferences, hasAgent = true))
        // Opened by nobody this process knows of: the page the shell draws its row on.
        assertEquals(preferences, interfaceBack(null, hasAgent = true))
        // Without an AI assistant Preferences holds one card and opens on it.
        assertEquals(Screen.Settings, interfaceBack(preferences, hasAgent = false))
    }

    @Test
    fun theDoorUsedLastIsTheOneRemembered() {
        InterfaceDoor.shown(Screen.Settings)
        InterfaceDoor.shown(Screen.VizSettings)
        assertEquals(Screen.Settings, InterfaceDoor.from)
        // A screen made anew begins on Startup, then returns to the page it was on.
        InterfaceDoor.shown(Screen.Startup)
        InterfaceDoor.shown(Screen.VizSettings)
        assertEquals(Screen.Settings, InterfaceDoor.from)

        for (passed in listOf(Screen.Contacts, Screen.MePage(), preferences, Screen.VizSettings)) InterfaceDoor.shown(passed)
        assertEquals(preferences, InterfaceDoor.from)
    }

    /** CIRISApp can't be drawn here, so its three places are read in its source. */
    @Test
    fun theShellsArrowTheSystemsBackAndThePagesOwnAllTakeIt() {
        val app = listOf("src/commonMain/kotlin", "shared/src/commonMain/kotlin", "client/shared/src/commonMain/kotlin")
            .map { File(it, "ai/ciris/mobile/shared/CIRISApp.kt") }.first { it.exists() }.readText()
        val system = app.substringAfter("PlatformBackHandler(enabled =").substringBefore("placedBackTarget(")
        assertTrue("is Screen.VizSettings -> interfaceBack(InterfaceDoor.from," in system, "the system's back takes another way")
        val shell = app.substringAfter("val shellBack: Screen? = run {").substringBefore("destinationsBack(currentScreen, hasAgentNow)")
        assertTrue("Screen.VizSettings -> interfaceBack(InterfaceDoor.from," in shell, "the shell's arrow takes another way")
        val page = app.substringAfter("VizSettingsScreen(\n").substringBefore("\n                )")
        assertTrue("onBack = { currentScreen = interfaceBack(InterfaceDoor.from," in page, "the page's own takes another way: $page")
        assertTrue("LaunchedEffect(currentScreen) { InterfaceDoor.shown(currentScreen) }" in app, "nobody tells it which page was shown")
        assertFalse("Screen.VizSettings -> Screen.Settings" in app)
    }
}
