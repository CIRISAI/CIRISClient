package ai.ciris.mobile.shared.ui.primitives

import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable

/**
 * **One thread for a page and its view model, as the app has**: the thread this is made on, which is the test's. An
 * answer that comes in on the client's thread waits until [turn] takes it up between two frames.
 *
 * With `Dispatchers.Unconfined` it is taken up where it comes in, and can change what a page reads while the page is
 * being drawn. When nothing has read that value before, Compose drops the change (its recomposer passes over a state no
 * composition has read), and the page never draws the answer. In the app that can't happen: both are the main thread's.
 */
internal class OneThread : CoroutineDispatcher() {
    private val thread = Thread.currentThread()
    private val waiting = ConcurrentLinkedQueue<Runnable>()
    @Volatile private var over = false

    override fun isDispatchNeeded(context: CoroutineContext) = !over && Thread.currentThread() !== thread

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        waiting += block
        if (over) turn()
    }

    /** Takes up what came in. */
    fun turn() {
        while (true) (waiting.poll() ?: return).run()
    }

    /** No page is drawn any more: from here on everything goes on where it comes in, so `stopViewModels` can wait for it. */
    fun letGo() {
        over = true
        turn()
    }
}
