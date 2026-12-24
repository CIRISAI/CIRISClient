package ai.ciris.mobile.shared.calls.stage

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What the stage needs over time (CSD-134 §2.8): the order of the tiles, who speaks, who holds the large place, and
 * whether this person speaks while muted. It is told what happened and asked to look; it has no clock, no thread and
 * no socket of its own, so a test tells it a call in a line each. One caller at a time.
 */
class StageDirector {
    data class Look(
        val order: List<String> = emptyList(),
        val speaking: Set<String> = emptySet(),
        val speaker: String? = null,
        val talkingMuted: Boolean = false,
    )

    private val _look = MutableStateFlow(Look())
    val look: StateFlow<Look> = _look.asStateFlow()

    private val sense = SpeakingSense()
    private val mutedSpeech = MutedSpeech()
    private var pick = SpeakerPick()
    private val lastSpoke = mutableMapOf<String, Long>()
    private var lastSwap: Long? = null

    /** Who else is in the call now, whole, as the node lists them. */
    fun people(now: Collection<String>) {
        val before = _look.value.order
        val order = StageOrder.settle(before, now)
        (before.toSet() - order.toSet()).forEach { sense.forget(it); lastSpoke.remove(it) }
        if (order != before) _look.value = _look.value.copy(order = order)
    }

    fun heard(who: String, level: Double, nowMs: Long) = sense.heard(who, level, nowMs)

    fun microphone(level: Double, muted: Boolean, nowMs: Long) {
        val due = mutedSpeech.heard(level, muted, nowMs)
        if (due != _look.value.talkingMuted) _look.value = _look.value.copy(talkingMuted = due)
    }

    /** Look again: who speaks now, who has the large place, and whether someone comes in from a further page. */
    fun look(nowMs: Long, firstPage: Int, pinned: String?) {
        val now = _look.value
        val speaking = sense.speaking(nowMs)
        speaking.keys.forEach { lastSpoke[it] = nowMs }
        pick = pick.next(speaking, now.order.toSet(), nowMs)
        val order = StageOrder.bringIn(now.order, firstPage, pick.who, lastSpoke, lastSwap, nowMs, keep = setOfNotNull(pinned))
        if (order != null) lastSwap = nowMs
        _look.value = now.copy(order = order ?: now.order, speaking = speaking.keys, speaker = pick.who)
    }
}
