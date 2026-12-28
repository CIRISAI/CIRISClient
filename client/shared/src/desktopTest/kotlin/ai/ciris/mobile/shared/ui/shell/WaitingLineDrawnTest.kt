package ai.ciris.mobile.shared.ui.shell

import ai.ciris.mobile.shared.Screen
import ai.ciris.mobile.shared.ShellDestination
import ai.ciris.mobile.shared.platform.NotificationTaps
import ai.ciris.mobile.shared.platform.NotificationTarget
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.ImageComposeScene
import ai.ciris.mobile.shared.ui.theme.LayoutBand
import ai.ciris.mobile.shared.ui.theme.LocalLayoutBand
import ai.ciris.mobile.shared.viewmodels.WaitingRequest
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What waits is said on every page and counted at its home (CSD-149 section 2.5, CSD-109 section 2.2). */
class WaitingLineDrawnTest {
    @BeforeTest fun arm() = FirstRunKit.arm()
    @AfterTest fun disarm() = FirstRunKit.disarm()
    private val seen get() = FirstRunKit.registered

    private var requests by mutableStateOf<List<WaitingRequest>>(emptyList())
    private var decisions by mutableStateOf(0)
    private var stage by mutableStateOf(false)
    private val did = mutableListOf<String>()

    private inner class Page(val scene: ImageComposeScene) {
        var t = 0L
        /** Draws on; the page's own delays run on the scene's clock and the hands on the real one. */
        fun look(n: Int = 5) = repeat(n) { scene.render(t).close(); t += 100_000_000L }
        fun until(what: String, ready: () -> Boolean) { val end = System.nanoTime() + 15_000_000_000L; while (!ready()) { check(System.nanoTime() < end) { "$what: ${seen.keys}" }; Thread.sleep(20); look(1) } }
        fun press(tag: String) { until("$tag takes a press") { TestAutomation.triggerClick(tag) }; look() }
    }

    private fun shell(width: Int = 360, height: Int = 700, size: Float = 1f, rail: Boolean = false, steps: Page.() -> Unit) {
        seen.clear()
        ImageComposeScene(width, height, Density(1f, size)) {
            FirstRunKit.Themed {
                CompositionLocalProvider(LocalLayoutBand provides if (rail) LayoutBand.RAIL else LayoutBand.PHONE) {
                    DestinationsShell(
                        screen = Screen.CommunityChats, hasAgent = true, hostsComposer = false, onBack = null, onDestination = {}, onStop = {}, onOpen = {},
                        counts = mapOf(ShellDestination.PEOPLE to requests.size, ShellDestination.MORE to decisions),
                        waiting = {
                            WaitingLine(requests, decisions > 0, { did += "people" }, { did += "decisions" }, { did += "away requests"; requests = emptyList() }, { did += "away decisions"; decisions = 0 })
                        },
                    ) { val up = LocalShellStage.current?.up; val on = stage; SideEffect { up?.value = on }; Box(Modifier.fillMaxSize()) }
                }
            }
        }.use { Page(it).apply { look() }.steps() }
    }

    @Test
    fun aRequestIsSaidAtTheTopOfThePageAndAPressOpensPeople() {
        requests = listOf(WaitingRequest("a"))
        shell {
            until("the line") { WaitingTags.LINE in seen }
            assertEquals("Someone wants to connect", seen[WaitingTags.LINE]?.text)
            assertTrue(seen.getValue(WaitingTags.LINE).y < 120, "at the top: ${seen[WaitingTags.LINE]}")
            press(WaitingTags.OPEN); assertEquals(listOf("people"), did)
            press(WaitingTags.PUT_AWAY); assertEquals(listOf("people", "away requests"), did)
            assertFalse(WaitingTags.LINE in seen, "it went")
        }
    }

    /** The device sends no name yet. When it does it is a claim, short, in one line, and turns no sentence round. */
    @Test
    fun aNameIsAClaimCutShort() {
        assertEquals("⁨Cleo⁩", claimInALine("Cleo"))
        assertEquals("⁨" + "x".repeat(24) + "…⁩", claimInALine("x".repeat(300)))
        assertEquals("⁨Anna is here now⁩", claimInALine(" Anna\nis‮ here‏\tnow "))
        requests = listOf(WaitingRequest("a", claimed = "Cleo\nwho is your bank"))
        shell { until("the line") { WaitingTags.LINE in seen }; assertEquals("⁨Cleo who is your bank⁩ (they named themselves) wants to connect", seen[WaitingTags.LINE]?.text) }
    }

    @Test
    fun oneLineForAllRequestsFirstThenDecisions() {
        requests = listOf(WaitingRequest("a"), WaitingRequest("b")); decisions = 2
        shell {
            until("the line") { WaitingTags.LINE in seen }
            assertEquals("Several people want to connect", seen[WaitingTags.LINE]?.text)
            assertEquals("2", seen[WaitingTags.count("destination_people")]?.text); assertEquals("2", seen[WaitingTags.count("destination_more")]?.text)
            press(WaitingTags.PUT_AWAY)
            assertEquals("Waiting for your decision", seen[WaitingTags.LINE]?.text)
            assertFalse(TestAutomation.triggerClick(WaitingTags.PUT_AWAY), "the second of two quick presses puts the next one away unread")
            press(WaitingTags.OPEN); press(WaitingTags.PUT_AWAY)
            assertEquals(listOf("away requests", "decisions", "away decisions"), did)
            assertFalse(WaitingTags.LINE in seen); assertNull(seen[WaitingTags.count("destination_more")])
        }
    }

    @Test
    fun itComesOnlyOnceTheHandsAreOffThePage() {
        shell {
            scene.sendPointerEvent(PointerEventType.Press, Offset(100f, 300f)); look()
            requests = listOf(WaitingRequest("a"))
            repeat(12) { Thread.sleep(100); look(1) }
            assertFalse(WaitingTags.LINE in seen, "it moved the page under a hand")
            scene.sendPointerEvent(PointerEventType.Release, Offset(100f, 300f)); look()
            assertFalse(WaitingTags.LINE in seen, "the hand has only just gone")
            until("the line") { WaitingTags.LINE in seen }
        }
    }

    @Test
    fun aCallsStageHasNoLine() {
        requests = listOf(WaitingRequest("a")); stage = true
        shell { repeat(12) { Thread.sleep(100); look(1) }; assertFalse(WaitingTags.LINE in seen); stage = false; until("the line, once the call is left") { WaitingTags.LINE in seen } }
    }

    /** On a phone the line is whole and leaves the page its room, at twice the text size too. */
    @Test
    fun itIsWholeOnASmallPhoneWithLargeText() {
        requests = listOf(WaitingRequest("a"), WaitingRequest("b"))
        for (size in listOf(1f, 2f)) shell(width = 320, height = 568, size = size) {
            until("the line") { WaitingTags.LINE in seen }
            val line = seen.getValue(WaitingTags.LINE); val x = seen.getValue(WaitingTags.PUT_AWAY)
            assertTrue(line.x >= 0 && line.x + line.w <= 320 && x.x + x.w <= 320 && x.w >= 48 && x.h >= 48, "$size: $line $x")
            assertTrue(line.h <= 568 / 4, "$size: $line")
            System.getenv("CIRIS_CHAT_PREVIEW")?.let { dir -> FirstRunKit.writePng(scene.render(t), File(dir, "waiting-$size.png")) }
        }
    }

    /** The bar measures its labels: a count that comes, changes and goes must not make it do so again (the app ended on an iPhone that way). */
    @Test
    fun aCountMeasuresNoLabelAgainAndMovesNothing() {
        var laid = 0; val layouts = mutableSetOf<BarLayout>()
        BarLabelProbe.onLaid = { _, _, _ -> laid++ }; BarLabelProbe.onLayout = { layouts += it }
        try {
            shell {
                val before = seen.filterKeys { it.startsWith("destination_") }; laid = 0
                for (n in listOf(1, 3, 12, 250, 0)) {
                    requests = (0 until n).map { WaitingRequest("$it") }; look()
                    assertEquals(if (n == 0) null else countWords(n), seen[WaitingTags.count("destination_people")]?.text)
                    assertEquals(before, seen.filterKeys { it.startsWith("destination_") }, "$n: an entry moved")
                }
                assertEquals(0, laid, "labels measured again"); assertEquals(1, layouts.size)
            }
        } finally { BarLabelProbe.onLaid = null; BarLabelProbe.onLayout = null }
        assertEquals("99+", countWords(100)); assertEquals("99", countWords(99))
    }

    @Test
    fun theRailCountsToo() {
        requests = listOf(WaitingRequest("a"))
        shell(width = 1000, rail = true) {
            val mark = seen.getValue(WaitingTags.count("destination_people")); val item = seen.getValue("destination_people")
            assertEquals("1", mark.text); assertTrue(mark.x >= item.x && mark.x + mark.w <= item.x + item.w, "$mark in $item")
        }
    }

    // ── A press on a notification (CIRISClient#676) ──

    @Test
    fun aPressLeadsWhereTheNotificationSaysAndNowhereElse() {
        try {
            for (to in NotificationTarget.entries) { NotificationTaps.press(to.id); assertEquals(to, NotificationTaps.pressed.value); NotificationTaps.opened(to); assertNull(NotificationTaps.pressed.value) }
            NotificationTaps.press("somewhere"); NotificationTaps.press(null)
            assertNull(NotificationTaps.pressed.value)
        } finally { NotificationTaps.pressed.value?.let(NotificationTaps::opened) }
    }
}
