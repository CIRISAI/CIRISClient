package ai.ciris.mobile.shared.calls

import kotlin.test.Test
import kotlin.test.assertEquals

/** The ring and a call take the one sound of an iPhone in turns, and no ring is lost between them. */
class RingInTurnTest {
    private val queue = ArrayDeque<() -> Unit>()
    private val did = mutableListOf<String>()
    private var call = false
    private val ring = RingInTurn({ queue += it }, { call }, { did += "open" }, { did += "close" }, { did += "wait" })

    private fun run() { while (true) (queue.removeFirstOrNull() ?: return)() }

    /** A second room rings, the person hangs up, and the call's loudspeaker is let go only after the ring has been asked for. */
    @Test
    fun aRingAskedForWhileTheCallLetsGoIsHeardAfterIt() {
        call = true
        ring.start(); run()
        assertEquals(listOf("wait"), did)
        call = false
        ring.callIsOver(); run()
        assertEquals(listOf("wait", "open"), did)
    }

    @Test
    fun aRingThatIsOverBeforeTheCallLetsGoIsNotHeard() {
        call = true
        ring.start(); run()
        ring.stop(); run()
        call = false
        ring.callIsOver(); run()
        assertEquals(listOf("wait", "close"), did)
    }

    /** Ended between the call's word and its turn. */
    @Test
    fun aRingThatEndsJustThenIsNotHeard() {
        call = true
        ring.start(); run()
        call = false
        ring.callIsOver()
        ring.stop(); run()
        assertEquals(listOf("wait", "close"), did)
    }

    /** The next call has the sound again before the ring's turn comes. */
    @Test
    fun aRingWaitsForTheNextCallToo() {
        call = true
        ring.start(); run()
        ring.callIsOver(); run()
        assertEquals(listOf("wait", "wait"), did)
        call = false
        ring.callIsOver(); run()
        assertEquals("open", did.last())
    }

    @Test
    fun aCallThatEndsWithNothingRingingOpensNothing() {
        ring.callIsOver(); run()
        assertEquals(emptyList(), did)
    }

    @Test
    fun withoutACallItSoundsAndStopsAtOnce() {
        ring.start(); run(); ring.stop(); run()
        assertEquals(listOf("open", "close"), did)
    }
}
