package ai.ciris.mobile.shared.calls

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The latest picture per stream (hex id), as the call screen draws them (CSD-134):
 * a picture goes when the node says its stream ended ([end]) and when no frame has
 * reached it for [STALE_MS] ([prune]). A frozen last frame is never drawn as if
 * the stream were live: on 2026-12-06 (live5 calls-2d) B still drew A's stopped
 * share 45 s after the stop, because pictures were only ever added.
 */
class StreamPictures<P>(private val nowMs: () -> Long) {
    private val _state = MutableStateFlow<Map<String, P>>(emptyMap())
    val state: StateFlow<Map<String, P>> = _state.asStateFlow()
    /** When each stream's last picture arrived. Updated atomically, like [state]: frames decode off the UI thread. */
    private val seen = MutableStateFlow<Map<String, Long>>(emptyMap())

    fun put(stream: String, picture: P) {
        val at = nowMs()
        seen.update { it + (stream to at) }
        _state.update { it + (stream to picture) }
    }

    /** The node said these streams ended: their pictures go now. */
    fun end(streams: Collection<String>) {
        if (streams.isEmpty() || streams.none { it in _state.value }) return
        val gone = streams.toSet()
        seen.update { it - gone }
        _state.update { it - gone }
    }

    /** Pictures with no frame for [STALE_MS] go: a share whose frames stopped, a camera turned off. */
    fun prune() {
        val now = nowMs()
        val stale = seen.value.filterValues { now - it >= STALE_MS }.keys
        if (stale.isEmpty()) return
        // Only those still stale when removed: a frame that arrived meanwhile keeps its picture.
        seen.update { m -> m - stale.filter { k -> m[k]?.let { now - it >= STALE_MS } == true }.toSet() }
        _state.update { m -> m.filterKeys { it in seen.value } }
    }

    fun clear() {
        seen.value = emptyMap()
        _state.value = emptyMap()
    }

    companion object {
        /** A screen share sends ~5 frames a second and a camera more; 3 s with none is a stopped stream. */
        const val STALE_MS = 3_000L
        /** How often [prune] should run while in a call. */
        const val PRUNE_EVERY_MS = 1_000L
    }
}
