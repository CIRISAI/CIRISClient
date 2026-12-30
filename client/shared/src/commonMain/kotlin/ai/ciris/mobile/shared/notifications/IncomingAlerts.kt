package ai.ciris.mobile.shared.notifications

import ai.ciris.mobile.shared.models.notifications.IncomingEvent
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.sounds.Sound
import ai.ciris.mobile.shared.sounds.Sounds

/** A sound played once, to its end: a new message's. A seam, as the ring's is: a test has one that records, and a test run's is silent. */
interface OnceSound {
    fun play(sound: Sound)

    object Quiet : OnceSound { override fun play(sound: Sound) = Unit }
}

/**
 * The system's notice that there is something new, for a person who is not looking at the app. One notice, whatever
 * came and however much: a later one takes its place. It never says who or what (CSD-155: a locked screen is read by
 * whoever holds the phone). It makes no sound of its own: the app plays the sound the device named.
 */
interface IncomingNotice {
    fun show(where: Where)
    /** The person has the app in front again: what the notice said is before their eyes. */
    fun takeBack()

    /** Where a press on the notice leads. */
    enum class Where { CHATS, PEOPLE }

    object None : IncomingNotice {
        override fun show(where: Where) = Unit
        override fun takeBack() = Unit
    }
}

/**
 * **What the app does when something comes in** (CSD-155). The device keeps the person's settings and decides
 * (`tell`); the app does what it is told, the same on every platform, and its own part only ever takes away:
 *
 *  * no `tell`, or one that says "not shown": nothing. The chat and the count still have it;
 *  * a message in the chat that is open and in front: nothing, it arrives before the person's eyes;
 *  * the sound the device named, once, unless this device is in a call or something rings here, and never more
 *    often than every [SOUND_EVERY_MS]: many messages at once are one sound;
 *  * the system's notice where the app is not in front. For a contact request that is the notice People keeps
 *    (CSD-109), so here it is only the sound.
 *
 * Nothing here reads a setting: do not disturb, a muted chat, a silenced person and a blocked one are all in what
 * the device said.
 */
class IncomingAlerts(
    private val sound: OnceSound,
    private val notice: IncomingNotice = IncomingNotice.None,
    private val inFront: () -> Boolean = { true },
    /** The chat the person is looking at, by the id it has in the list; null on any other page. */
    private val openRoom: () -> String? = { null },
    /** This device is in a call, or something rings here. */
    private val busy: () -> Boolean = { false },
    private val nowMs: () -> Long,
) {
    private var lastSoundMs = Long.MIN_VALUE
    private var noticed = false

    fun on(event: IncomingEvent) {
        val tell = event.tell
        if (tell == null || !tell.show) return
        val front = runCatching { inFront() }.getOrDefault(true)
        if (event is IncomingEvent.Message && front && runCatching { openRoom() }.getOrNull() == event.room) return

        val named = Sounds.message(tell.sound)?.takeIf { tell.sound != null }
        val now = nowMs()
        if (named != null && !runCatching { busy() }.getOrDefault(false) && (lastSoundMs == Long.MIN_VALUE || now - lastSoundMs >= SOUND_EVERY_MS)) {
            lastSoundMs = now
            PlatformLogger.i(TAG, "[incoming] sound ${named.name}")
            runCatching { sound.play(named) }.onFailure { PlatformLogger.w(TAG, "[incoming] sound failed: ${it::class.simpleName}") }
        }
        if (front || event is IncomingEvent.Request) return
        noticed = true
        val where = if (event is IncomingEvent.Message) IncomingNotice.Where.CHATS else IncomingNotice.Where.PEOPLE
        PlatformLogger.i(TAG, "[incoming] system notice")
        runCatching { notice.show(where) }.onFailure { PlatformLogger.w(TAG, "[incoming] notice failed: ${it::class.simpleName}") }
    }

    /** The app is in front again. */
    fun cameToFront() {
        if (!noticed) return
        noticed = false
        runCatching { notice.takeBack() }
    }

    companion object {
        const val SOUND_EVERY_MS = 2_000L
        private const val TAG = "IncomingAlerts"
    }
}
