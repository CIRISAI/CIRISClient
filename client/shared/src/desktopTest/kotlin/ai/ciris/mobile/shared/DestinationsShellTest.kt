package ai.ciris.mobile.shared

import ai.ciris.mobile.shared.testing.UxVariants
import ai.ciris.mobile.shared.ui.nav.NavSurface
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * THE DESTINATIONS SHELL (CSD-149, CIRISClient#543): what each press opens, where back goes, and that the frame is
 * drawn only under `CIRIS_VARIANT_SHELL=destinations`, read where the shell is drawn. That arm B's presses are the ones
 * the harness plans is held from the other side, against the card, by testing/test_journeys.py.
 */
class DestinationsShellTest {

    @AfterTest
    fun control() {
        UxVariants.load(emptyMap(), testMode = true)
    }

    @Test
    fun theShellIsDrawnOnlyWhenArmBSaysSoInTestMode() {
        assertFalse(shellIsDestinations(), "no variant: the grid")
        UxVariants.load(mapOf("CIRIS_VARIANT_SHELL" to "destinations"), testMode = true)
        assertTrue(shellIsDestinations())
        assertEquals("destinations", UxVariants.reported()["CIRIS_VARIANT_SHELL"])
        UxVariants.load(mapOf("CIRIS_VARIANT_SHELL" to "destinations"), testMode = false)
        assertFalse(shellIsDestinations(), "outside test mode a person's app is never arm B")
        UxVariants.load(mapOf("CIRIS_VARIANT_SHELL" to "destination"), testMode = true)
        assertFalse(shellIsDestinations(), "a misspelt value is the grid, and /state reports what was given")
        assertEquals("destination", UxVariants.reported()["CIRIS_VARIANT_SHELL"])
    }

    @Test
    fun eachDestinationOpensOnAPageItHolds() {
        for (d in ShellDestination.entries) assertEquals(d, destinationOf(firstPage(d)), "$d")
        assertEquals(Screen.CommunityChats, firstPage(ShellDestination.CHATS), "the app opens on Chats (CSD-149 §2.2)")
    }

    @Test
    fun everyCardAnEntryHoldsIsPlacedInThatEntrysDestinationAndHeldOnce() {
        val held = ShellEntry.entries.flatMap { e -> e.surfaces.map { it to e } }
        assertEquals(held.size, held.map { it.first }.toSet().size, "a card held by two entries")
        for ((surface, entry) in held) {
            assertEquals(entry.destination, destinationOf(surfaceToScreen(surface)), "$surface under ${entry.tag}")
            assertEquals(entry, ShellEntry.holding(surface))
        }
        for (e in ShellEntry.entries) assertEquals(e, ShellEntry.byId(e.destination, e.id), e.tag)
    }

    @Test
    fun anEntryOpensItsOneCardThePageItOpensOnOrItsList() {
        val me = ShellEntry.ME_BILLING
        assertEquals(Screen.Billing, openEntry(me, hasAgent = true))
        assertEquals(Screen.MyDevices, openEntry(ShellEntry.ME_DEVICES, hasAgent = true), "Your devices opens on the device list (§6.3, 12)")
        assertEquals(Screen.IdentityManagement, openEntry(ShellEntry.ME_ID, hasAgent = true), "the key roster is the ID entry's")
        assertEquals(Screen.MePage("privacy"), openEntry(ShellEntry.ME_PRIVACY, hasAgent = true))
        assertEquals(Screen.MePage("preferences"), openEntry(ShellEntry.ME_PREFERENCES, hasAgent = true))
        assertEquals(
            surfaceToScreen(NavSurface.AgentSettings), openEntry(ShellEntry.ME_PREFERENCES, hasAgent = false),
            "without an AI assistant preferences holds one card, so it opens it",
        )
        assertEquals(Screen.MorePage("device"), openEntry(ShellEntry.MORE_DEVICE, hasAgent = false))
        assertEquals(Screen.Audit, openEntry(ShellEntry.MORE_RECORD, hasAgent = true))
    }

    @Test
    fun anEntryThatHoldsNoCardOnThisBuildIsNotDrawn() {
        assertFalse(ShellEntry.MORE_AGENT in ShellEntry.of(ShellDestination.MORE, hasAgent = false), "More's agent row needs an AI assistant")
        assertTrue(ShellEntry.MORE_AGENT in ShellEntry.of(ShellDestination.MORE, hasAgent = true))
        assertEquals(6, ShellEntry.of(ShellDestination.MORE, hasAgent = true).size, "More is six rows (§2.2)")
        // "sign-in and lock" holds no card (§2.7), so it is no entry at all (the client lead, 2026-12-19).
        assertTrue(ShellEntry.entries.none { it.tag == "nav_me_sign_in" })
        assertEquals(8, ShellEntry.of(ShellDestination.ME, hasAgent = true).size)
    }

    @Test
    fun backGoesToThePageTheCardWasOpenedFrom() {
        assertEquals(Screen.MorePage("device"), destinationsBack(Screen.Logs, hasAgent = true))
        assertEquals(Screen.MorePage(), destinationsBack(Screen.MorePage("device"), hasAgent = true))
        assertEquals(Screen.MePage(), destinationsBack(Screen.Billing, hasAgent = true))
        assertEquals(Screen.MyDevices, destinationsBack(Screen.OwnedAgents, hasAgent = true), "a row on the page Your devices opens on")
        assertEquals(Screen.MePage(), destinationsBack(Screen.MyDevices, hasAgent = true))
        assertEquals(Screen.Contacts, destinationsBack(Screen.LayerFamily, hasAgent = true), "a group's page is People's")
        assertNull(destinationsBack(Screen.CommunityChats, hasAgent = true), "a first page has no back")
        assertNull(destinationsBack(Screen.MePage(), hasAgent = true))
        assertNull(destinationsBack(Screen.Startup, hasAgent = true), "before the shell")
    }

    @Test
    fun thePageAnEntryOpensOnDrawsItsOtherCardsAsRows() {
        assertEquals(listOf(NavSurface.OwnedAgents), pageRows(Screen.MyDevices, hasAgent = true))
        assertEquals(emptyList(), pageRows(Screen.Billing, hasAgent = true))
        assertEquals(emptyList(), pageRows(Screen.OwnedAgents, hasAgent = true))
    }

    private fun app(): String {
        val roots = listOf("src/commonMain/kotlin", "shared/src/commonMain/kotlin", "client/shared/src/commonMain/kotlin")
        return roots.map { File(it, "ai/ciris/mobile/shared/CIRISApp.kt") }.firstOrNull { it.exists() }?.readText()
            ?: error("CIRISApp.kt not found from ${File(".").absolutePath}")
    }

    @Test
    fun theVariantIsReadWhereTheShellIsDrawnAndTheGridIsStillTheDefault() {
        val src = app()
        // iOS loads the variants in a LaunchedEffect after the first frame: a value kept from it would be the grid.
        assertFalse(Regex("""remember\s*(\([^)]*\))?\s*\{[^}]*(shellIsDestinations|UxVariants\.of)""").containsMatchIn(src))
        val branch = src.indexOf("} else if (shellIsDestinations()) {")
        assertTrue(branch > 0, "the destinations shell is one branch where the shell is chosen")
        val grid = src.indexOf("ai.ciris.mobile.shared.ui.shell.CirclesShell(", branch)
        assertTrue(grid > branch, "the grid is the branch after it: the default")
        assertTrue(src.contains("if (!shellIsDestinations()) {\n                LaunchedEffect(circleNow, tabNow) {"),
            "the grid publishes its circle and tab only on the grid")
    }
}
