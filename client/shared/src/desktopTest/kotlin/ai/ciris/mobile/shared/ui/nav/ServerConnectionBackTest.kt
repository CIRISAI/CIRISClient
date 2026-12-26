package ai.ciris.mobile.shared.ui.nav

import ai.ciris.mobile.shared.Screen
import ai.ciris.mobile.shared.serverConnectionBack
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * **The way back from the connection screen is one way** (CSD-084, `exit:`): the arrow and the system's own back go to
 * Login without a session and home with one. The system's back used to go home either way: to a page of a person nobody
 * had signed in.
 */
class ServerConnectionBackTest {

    @Test
    fun withoutASessionItIsLoginAndWithOneItIsHome() {
        assertEquals(Screen.Login, serverConnectionBack(hasSession = false, home = Screen.Contacts))
        assertEquals(Screen.Contacts, serverConnectionBack(hasSession = true, home = Screen.Contacts))
    }

    /** CIRISApp can't be drawn here, so both places are read in its source. */
    @Test
    fun theArrowAndTheSystemsBackBothTakeIt() {
        val app = listOf("src/commonMain/kotlin", "shared/src/commonMain/kotlin", "client/shared/src/commonMain/kotlin")
            .map { File(it, "ai/ciris/mobile/shared/CIRISApp.kt") }.first { it.exists() }.readText()
        val way = """serverConnectionBack\(hasSession = currentAccessToken != null && !appSession\.elsewhere\.asks, home = homeTarget\(\)\)"""
        val system = app.substringAfter("PlatformBackHandler(enabled =").substringBefore("placedBackTarget(")
        assertTrue(Regex("""is Screen\.ServerConnection -> $way""").containsMatchIn(system), "the system's back takes another way")
        val page = app.substringAfter("ServerConnectionScreen(\n").substringBefore("\n                )")
        assertTrue(Regex("""onBack = \{ currentScreen = $way \}""").containsMatchIn(page), "the arrow takes another way: $page")
    }
}
