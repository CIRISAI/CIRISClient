package ai.ciris.mobile.shared

import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.testing.UxVariants
import ai.ciris.mobile.shared.ui.nav.NavSurface
import ai.ciris.mobile.shared.ui.primitives.ImageComposeScene
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * THE DESTINATIONS SHELL (CSD-149, CIRISClient#543): what each press opens, where back goes, and that the frame is
 * the app's one shell (CIRISClient#547: the grid of circles and tabs is gone, and no variant brings it back). That
 * its presses are the ones the harness plans is held from the other side, against the card, by testing/test_journeys.py.
 */
class DestinationsShellTest {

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
        assertEquals(Screen.MyDevices, openEntry(ShellEntry.ME_DEVICES, hasAgent = true), "My devices opens on the device list (§6.3, 12)")
        assertEquals(Screen.IdentityManagement, openEntry(ShellEntry.ME_ID, hasAgent = true), "the key roster is the ID entry's")
        assertEquals(Screen.MePage("privacy"), openEntry(ShellEntry.ME_PRIVACY, hasAgent = true))
        assertEquals(Screen.MePage("privacy"), openEntry(ShellEntry.ME_PRIVACY, hasAgent = false), "who is blocked stands on that page, so one card doesn't skip it")
        assertEquals(listOf(NavSurface.ManageConsent), ShellEntry.ME_PRIVACY.cards(hasAgent = false), "what an AI assistant may do, only where there is one")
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
        assertEquals(7, ShellEntry.of(ShellDestination.MORE, hasAgent = true).size, "More is seven rows (§2.2)")
        // "sign-in and lock" holds no card (§2.7), so it is no entry at all (the client lead, 2026-12-19).
        assertTrue(ShellEntry.entries.none { it.tag == "nav_me_sign_in" })
        assertEquals(9, ShellEntry.of(ShellDestination.ME, hasAgent = true).size)
    }

    @Test
    fun notificationsIsARowOnlyWhereTheDeviceNamesItsFeatureWord() {
        // CSD-155 section 2: a device that does not name `self:notifications` has no such page, so Me has no row for it.
        val without = ShellEntry.of(ShellDestination.ME, hasAgent = true, serves = { false })
        assertFalse(ShellEntry.ME_NOTIFICATIONS in without)
        assertEquals(8, without.size, "every other entry is drawn whatever the device names")
        val asked = mutableListOf<String>()
        val with = ShellEntry.of(ShellDestination.ME, hasAgent = false, serves = { asked += it; it == "self:notifications" })
        assertTrue(ShellEntry.ME_NOTIFICATIONS in with)
        assertEquals(listOf("self:notifications"), asked.distinct(), "the word, never a version")
        assertEquals(Screen.Notifications, openEntry(ShellEntry.ME_NOTIFICATIONS, hasAgent = false), "its one card is the page")
        assertEquals(Screen.MePage(), destinationsBack(Screen.Notifications, hasAgent = false))
        assertEquals(ShellDestination.ME, destinationOf(Screen.Notifications))
    }

    /** It was the second row of Decisions, and called a graph: nobody found it (CIRISClient#757). */
    @Test
    fun aroundYouIsMoresFirstRowOnEveryBuildAndOnePressOpensIt() {
        for (hasAgent in listOf(true, false)) {
            val first = ShellEntry.of(ShellDestination.MORE, hasAgent).first()
            assertEquals("nav_more_around", first.tag)
            assertEquals(Screen.EnvironmentInfo, openEntry(first, hasAgent))
            assertEquals(Screen.MorePage(), destinationsBack(Screen.EnvironmentInfo, hasAgent))
        }
        assertFalse(NavSurface.EnvironmentGraph in ShellEntry.MORE_DECISIONS.surfaces)
    }

    @Test
    fun backGoesToThePageTheCardWasOpenedFrom() {
        assertEquals(Screen.MorePage("device"), destinationsBack(Screen.Logs, hasAgent = true))
        assertEquals(Screen.MorePage(), destinationsBack(Screen.MorePage("device"), hasAgent = true))
        assertEquals(Screen.MorePage("agent"), destinationsBack(Screen.Services, hasAgent = true), "the only page that opens the services")
        assertEquals(Screen.MePage(), destinationsBack(Screen.Billing, hasAgent = true))
        assertEquals(Screen.MyDevices, destinationsBack(Screen.OwnedAgents, hasAgent = true), "a row on the page My devices opens on")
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

    /** The frame composed around an empty page, read through the tags a driver sees: tag -> (top edge, text). */
    private fun frame(screen: Screen): Map<String, Pair<Int, String?>> {
        val drawn = mutableMapOf<String, Pair<Int, String?>>()
        TestAutomation.configure(
            onRegister = { tag, _, y, _, _, text -> drawn[tag] = y to text },
            onUnregister = { drawn.remove(it) }, onSetScreen = {}, onClear = { drawn.clear() }, isEnabled = { true },
        )
        try {
            ImageComposeScene(width = 1200, height = 800) {
                ai.ciris.mobile.shared.ui.shell.DestinationsShell(
                    screen = screen, hasAgent = false, hostsComposer = false, onBack = {}, onDestination = {}, onStop = {}, onOpen = {},
                ) {}
            }.use {
                it.render().close()
                it.render().close()
                return drawn.toMap()
            }
        } finally {
            TestAutomation.configure(onRegister = { _, _, _, _, _, _ -> }, onUnregister = {}, onSetScreen = {}, onClear = {}, isEnabled = { false })
        }
    }

    /** The list of one entry's cards, drawn: tag -> text. */
    private fun drawn(entry: ShellEntry, edition: NodeEdition = NodeEdition.EDITION_2, hasAgent: Boolean = true): Map<String, String?> {
        val got = mutableMapOf<String, String?>()
        TestAutomation.configure(
            onRegister = { tag, _, _, _, _, text -> got[tag] = text },
            onUnregister = { got.remove(it) }, onSetScreen = {}, onClear = { got.clear() }, isEnabled = { true },
        )
        try {
            ImageComposeScene(width = 1200, height = 1600) {
                ai.ciris.mobile.shared.ui.shell.DestinationPage(entry.destination, entry, hasAgent = hasAgent, onOpen = {}, edition = edition)
            }.use { it.render().close(); it.render().close(); return got.toMap() }
        } finally {
            TestAutomation.configure(onRegister = { _, _, _, _, _, _ -> }, onUnregister = {}, onSetScreen = {}, onClear = {}, isEnabled = { false })
        }
    }

    /** Servers from 0.6 on serve no commons (CSD-070 §3), so More › decisions has no row for a page that could only say so. */
    @Test
    fun commonsIsARowOnlyOnADeviceThatServesIt() {
        for (hasAgent in listOf(true, false)) {
            assertTrue("nav_epistemic_commons" in drawn(ShellEntry.MORE_DECISIONS, NodeEdition.EDITION_1, hasAgent))
            for (edition in listOf(NodeEdition.EDITION_2, NodeEdition.UNKNOWN)) {
                val rows = drawn(ShellEntry.MORE_DECISIONS, edition, hasAgent).keys
                assertFalse("nav_epistemic_commons" in rows, "$edition: $rows")
                assertTrue("nav_epistemic_health_reputation" in rows, "$edition: $rows")
            }
        }
        // Untold, the list takes the device for one that serves none, so the app has to say which it is.
        val app = java.io.File("src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt").readText()
        assertTrue("edition = nodeCapabilities.edition," in app.substringAfter("destination = ShellDestination.MORE,").substringBefore("deviceSetting ="), "the list isn't told")
    }

    @Test
    fun thisDevicesPageSaysWhichVersionTheAppIs() {
        // My things carried the version; the destinations shell has no My things (CIRISClient#547), so More › this
        // device says it, and no other entry's list does.
        val dev = drawn(ShellEntry.MORE_DEVICE)
        assertEquals("v" + ai.ciris.mobile.shared.models.CLIENT_VERSION, dev["txt_app_version"], "drawn: ${dev.keys}")
        assertFalse("txt_app_version" in drawn(ShellEntry.MORE_AGENT))
    }

    @Test
    fun theTopBarNamesTheOpenedThingOnce() {
        // CSD-149 §2.1, 1. Run 50469585585's still read "Me", "My devices" and "My devices" again.
        val page = frame(Screen.MyDevices)
        val title = page["shell_card_title"]
        assertTrue(title != null, "the opened thing is named: ${page.keys}")
        val stop = page.getValue("btn_stop_everything")
        val back = page.getValue("btn_nav_back")
        assertTrue(title!!.first < back.first, "the name is in the top bar, above the header that keeps the back arrow")
        assertTrue(kotlin.math.abs(title.first - stop.first) < 24, "on the stop's line: ${title.first} and ${stop.first}")
        // The entry's other cards are the page's to draw, as its last row: the frame draws none above it.
        assertNull(page["nav_epistemic_owned_agents"], "nothing sits above what waits for an answer: ${page.keys}")
        // A destination's first page: the top bar names the destination, and nothing is an opened thing.
        assertNull(frame(Screen.MePage())["shell_card_title"])
        // An entry's list is an opened thing too.
        assertTrue(frame(Screen.MePage("privacy"))["shell_card_title"] != null)
    }

    private fun app(): String {
        val roots = listOf("src/commonMain/kotlin", "shared/src/commonMain/kotlin", "client/shared/src/commonMain/kotlin")
        return roots.map { File(it, "ai/ciris/mobile/shared/CIRISApp.kt") }.firstOrNull { it.exists() }?.readText()
            ?: error("CIRISApp.kt not found from ${File(".").absolutePath}")
    }

    @Test
    fun theDestinationsShellIsTheOnlyShellAndNoVariantChoosesIt() {
        val src = app()
        assertEquals(1, Regex("""ai\.ciris\.mobile\.shared\.ui\.shell\.DestinationsShell\(""").findAll(src).count(), "one shell, drawn once")
        for (gone in listOf("CirclesShell(", "MyThingsSheet(", "shellIsDestinations", "Screen.CircleTab", "Screen.Instrument(", "UxVariants.SHELL")) {
            assertFalse(gone in src, "$gone: the grid is back in CIRISApp.kt")
        }
        // A test-mode run that still says CIRIS_VARIANT_SHELL=circles (a recorded arm-A spec) changes nothing: it is
        // echoed on /state like any variant given, and no code reads it.
        UxVariants.load(mapOf("CIRIS_VARIANT_SHELL" to "circles"), testMode = true)
        try {
            assertEquals("circles", UxVariants.reported()["CIRIS_VARIANT_SHELL"])
            assertFalse("CIRIS_VARIANT_SHELL" in UxVariants.KNOWN.map { UxVariants.PREFIX + it })
        } finally {
            UxVariants.load(emptyMap(), testMode = false)
        }
    }
}
