package ai.ciris.mobile.shared.api

import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * **One open request for one list** (CIRISClient#647): callers that ask the same node for the same list while a
 * request for it is open get that request's answer, in place of a second request beside it.
 *
 * It is not a cache. An answer goes to the callers that were waiting for it and is kept for nobody: whoever asks
 * after it arrived opens a request of their own.
 *
 * A request is joined only by a caller asking the same node, in the same session, with nothing written since it was
 * opened. [boundary] is called before and after every write ([OpenReadsWrites]) and at every change of session or
 * node, and a request opened before a boundary is joined by nobody after it: the callers already waiting keep it.
 *
 * One caller leaving leaves the request to the others; when the last one leaves, it is cancelled. An error reaches
 * every caller. Safe from any thread.
 */
internal class OpenReads {
    private data class Key(val what: String, val node: String, val session: String?, val boundary: Long)

    private class Open(val answer: Deferred<Any?>, val waiting: Int)

    private val open = MutableStateFlow<Map<Key, Open>>(emptyMap())
    private val boundaries = MutableStateFlow(0L)

    /** Something was written, or the session or the node changed: no later caller joins what is open now. */
    fun boundary() = boundaries.update { it + 1 }

    /** How many requests are open. For tests. */
    internal fun openCount(): Int = open.value.size

    /** The answer of the open request for [what] at [node] in [session], or of [read], opened now. */
    suspend fun <T> join(what: String, node: String, session: String?, read: suspend () -> T): T {
        val key = Key(what, node, session, boundaries.value)
        val answer = enter(key, read)
        try {
            @Suppress("UNCHECKED_CAST")
            return answer.await() as T
        } catch (e: CancellationException) {
            // This caller left. Otherwise the REQUEST was cancelled under a caller that is still waiting, which is
            // an answer that did not come, not a caller to end in silence.
            currentCoroutineContext().ensureActive()
            throw IllegalStateException("the read of $what was stopped before it answered", e)
        } finally {
            leave(key, answer)
        }
    }

    private suspend fun enter(key: Key, read: suspend () -> Any?): Deferred<Any?> {
        // The first caller's context (its dispatcher, its place in the agent's budget), without its Job: the request
        // belongs to everyone who waits for it.
        val context = currentCoroutineContext().minusKey(Job)
        while (true) {
            val before = open.value
            // An answered request is not joined, though its callers may not all have left yet.
            val held = before[key]?.takeUnless { it.answer.isCompleted }
            if (held != null) {
                if (open.compareAndSet(before, before + (key to Open(held.answer, held.waiting + 1)))) return held.answer
                continue
            }
            val mine = CoroutineScope(context + SupervisorJob()).async(start = CoroutineStart.LAZY) { read() }
            if (open.compareAndSet(before, before + (key to Open(mine, 1)))) {
                mine.start()
                return mine
            }
            mine.cancel()
        }
    }

    private fun leave(key: Key, answer: Deferred<Any?>) {
        while (true) {
            val before = open.value
            val held = before[key]?.takeIf { it.answer === answer } ?: return
            val last = held.waiting <= 1
            val after = if (last) before - key else before + (key to Open(answer, held.waiting - 1))
            if (!open.compareAndSet(before, after)) continue
            if (last) answer.cancel()
            return
        }
    }
}

/** What [OpenReadsWrites] needs from the client that installs it. */
internal class OpenReadsWritesConfig {
    var reads: OpenReads? = null
}

/**
 * Tells [OpenReads] of every write, by its method: anything but GET, HEAD and OPTIONS, as it is sent and again as it
 * ends, answered or not (a write with no answer may have landed). On every HttpClient [CIRISApiClient] makes, so a
 * new write route needs no line of its own to keep a list read after it from joining one opened before it.
 */
internal val OpenReadsWrites = createClientPlugin("OpenReadsWrites", ::OpenReadsWritesConfig) {
    val reads = pluginConfig.reads
    on(Send) { request ->
        val writes = request.method != HttpMethod.Get && request.method != HttpMethod.Head && request.method != HttpMethod.Options
        if (!writes || reads == null) return@on proceed(request)
        reads.boundary()
        try {
            proceed(request)
        } finally {
            reads.boundary()
        }
    }
}
