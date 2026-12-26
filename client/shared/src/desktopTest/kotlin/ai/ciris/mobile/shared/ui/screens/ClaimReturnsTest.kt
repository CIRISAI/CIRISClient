package ai.ciris.mobile.shared.ui.screens

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Claim a node opens from four pages, and Back returns to the one it was opened from (CSD-085). It led to the AI
 * assistant's chat from everywhere, also on a device without one. CIRISApp can't be drawn here, so its source is read.
 */
class ClaimReturnsTest {
    private val app = listOf("src/commonMain/kotlin", "shared/src/commonMain/kotlin", "client/shared/src/commonMain/kotlin")
        .map { File(it, "ai/ciris/mobile/shared/CIRISApp.kt") }.first { it.exists() }.readText()

    @Test
    fun everyDoorSaysWhereItWasAndEveryBackReturnsThere() {
        val opens = app.lines().map { it.trim() }.filter { "currentScreen = Screen.ClaimNode" in it }
        assertEquals(listOf("currentScreen = Screen.ClaimNode", "onClaimedAnother = { currentScreen = Screen.ClaimNode },"), opens, "one place opens it, and it stays open for the next one")
        assertTrue("claimReturnScreen = currentScreen\n        currentScreen = Screen.ClaimNode" in app)
        assertEquals(4, Regex("""::openClaim|(?<!fun )openClaim\(\)""").findAll(app).count(), "four pages open it")
        val page = app.substringAfter("                ClaimNodeScreen(").substringBefore("\n                )")
        assertTrue("onBack = { currentScreen = claimReturnScreen }" in page, page)
        // The system's own back and the shell's.
        assertEquals(2, Regex("""Screen\.ClaimNode -> claimReturnScreen""").findAll(app).count())
    }
}
