package ai.ciris.mobile.shared.notifications

import ai.ciris.mobile.shared.calls.Tell
import ai.ciris.mobile.shared.models.notifications.IncomingEvent
import ai.ciris.mobile.shared.sounds.Sound
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The watcher of what comes in (CSD-155): each event to the alerts and to whoever keeps its list; a dropped stream is opened again and tells nothing late. */
@OptIn(ExperimentalCoroutinesApi::class)
class IncomingWatcherTest {
    /** A stream the test feeds: each open takes what is queued for it, then waits to be dropped. */
    private class Stream : IncomingTransport {
        var opens = 0
        val frames = Channel<IncomingEvent>(Channel.UNLIMITED)
        var drop = CompletableDeferred<Throwable?>()
        override suspend fun stream(onEvent: suspend (IncomingEvent) -> Unit) {
            opens++
            while (true) {
                val next = frames.tryReceive().getOrNull() ?: break
                onEvent(next)
            }
            val why = drop.await()
            drop = CompletableDeferred()
            if (why != null) throw why
        }
    }

    private val heard = mutableListOf<String>()
    private val alerts = IncomingAlerts(sound = object : OnceSound { override fun play(sound: Sound) { heard += sound.name } }, nowMs = { 0L })
    private val told = mutableListOf<String>()
    private val waits = Channel<Long>(Channel.UNLIMITED)
    private val go = Channel<Unit>(Channel.UNLIMITED)

    private fun watcher(stream: Stream, scope: kotlinx.coroutines.CoroutineScope) = IncomingWatcher(
        stream, scope, alerts,
        onMessage = { told += "message $it" }, onAsked = { told += "asked" }, onResync = { told += "resync" },
        wait = { waits.send(it); go.receive() },
    )

    @Test fun eachEventGoesToItsListAndToTheAlerts() = runTest(UnconfinedTestDispatcher()) {
        val stream = Stream()
        stream.frames.send(IncomingEvent.Message("r1", "k", 1, Tell(show = true, sound = "tick")))
        stream.frames.send(IncomingEvent.Request("k", 2, Tell(show = true)))
        stream.frames.send(IncomingEvent.Invitation("r2", null, 1, Tell(show = true)))
        stream.frames.send(IncomingEvent.Resync)
        val w = watcher(stream, backgroundScope); w.start(); w.start()
        assertEquals(1, stream.opens, "started twice, opened once")
        assertEquals(listOf("message r1", "asked", "asked", "resync"), told)
        assertEquals(listOf("tick"), heard)
        w.stop()
    }

    @Test fun aDroppedStreamIsOpenedAgainEachWaitTwiceTheLastAndTheListsAreReadNotTold() = runTest(UnconfinedTestDispatcher()) {
        val stream = Stream()
        val w = watcher(stream, backgroundScope); w.start()
        stream.drop.complete(IllegalStateException("incoming stream HTTP 502"))
        assertEquals(IncomingWatcher.MIN_WAIT_MS, waits.receive())
        go.send(Unit)
        assertEquals(2, stream.opens)
        assertEquals(listOf("resync"), told, "opened again: the lists are read, and what came meanwhile is not told")
        assertEquals(emptyList(), heard)
        // It ends by itself, without a fault: the same.
        stream.drop.complete(null)
        assertEquals(IncomingWatcher.MIN_WAIT_MS * 2, waits.receive())
        // An event shows the stream works: the next wait is the shortest again.
        stream.frames.send(IncomingEvent.Message("r1", "k", 1, null))
        go.send(Unit)
        stream.drop.complete(null)
        assertEquals(IncomingWatcher.MIN_WAIT_MS, waits.receive())
        w.stop()
    }

    @Test fun stoppedItOpensNothingAgain() = runTest(UnconfinedTestDispatcher()) {
        val stream = Stream()
        val w = watcher(stream, backgroundScope); w.start()
        w.stop()
        stream.drop.complete(null)
        assertEquals(1, stream.opens)
        w.start()
        assertEquals(2, stream.opens, "and it can be started again")
        w.stop()
    }
}
