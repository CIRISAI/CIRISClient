package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.ui.components.JustAddedLine
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.PageThread
import ai.ciris.mobile.shared.viewmodels.ApplyItem
import ai.ciris.mobile.shared.viewmodels.ApplyState
import ai.ciris.mobile.shared.viewmodels.ItemOutcome
import ai.ciris.mobile.shared.viewmodels.OwnerSession
import ai.ciris.mobile.shared.viewmodels.SessionSource
import ai.ciris.mobile.shared.viewmodels.joinedJustNow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

/** On a device that was just added, for two minutes: calls don't ring here yet (CSD-110 section 2.4). */
class JustAddedLineTest {
    private val drawn get() = FirstRunKit.registered

    @BeforeTest fun setUp() { Dispatchers.setMain(PageThread); FirstRunKit.arm() }
    @AfterTest fun tearDown() { FirstRunKit.disarm(); Dispatchers.resetMain() }

    @Test
    fun itSaysWhenCallsRingAndGoesByItself() {
        val now = TimeSource.Monotonic.markNow()
        FirstRunKit.Scene(420, 300, 1f) { FirstRunKit.Themed { JustAddedLine(now, lasts = 1500.milliseconds) } }.use { s ->
            s.frames(3)
            assertEquals("Calls start ringing here in about a minute.", drawn["txt_chats_calls_soon"]?.text)
            val end = System.nanoTime() + 20_000_000_000L
            while ("txt_chats_calls_soon" in drawn) { assertTrue(System.nanoTime() < end, "it never goes"); s.frames(1); Thread.sleep(10) }
        }
    }

    @Test
    fun aDeviceThatWasNotJustAddedSaysNothing() {
        for (since in listOf(null, TimeSource.Monotonic.markNow() - 3.minutes)) {
            FirstRunKit.registered.clear()
            FirstRunKit.Scene(420, 300, 1f) { FirstRunKit.Themed { JustAddedLine(since) } }.use { s -> s.frames(5); assertFalse("txt_chats_calls_soon" in drawn, "$since") }
        }
    }

    @Test
    fun onlyAJoinThatLandedWithASessionCounts() {
        val session = OwnerSession("t", null, SessionSource.entries.first())
        fun run(item: ApplyItem, outcome: ItemOutcome) = ApplyState(items = listOf(item), outcomes = mapOf(item to outcome))
        assertTrue(joinedJustNow(run(ApplyItem.JOIN, ItemOutcome.Done()), session))
        assertFalse(joinedJustNow(run(ApplyItem.JOIN, ItemOutcome.Done()), null), "not signed in here: Login says why")
        assertFalse(joinedJustNow(run(ApplyItem.JOIN, ItemOutcome.Failed("x")), session))
        assertFalse(joinedJustNow(run(ApplyItem.CLAIM, ItemOutcome.Done()), session), "a new CIRIS ID has no other device")
    }
}
