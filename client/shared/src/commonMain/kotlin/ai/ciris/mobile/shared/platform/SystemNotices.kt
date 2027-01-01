package ai.ciris.mobile.shared.platform

import androidx.compose.runtime.Composable

/**
 * What this device's own system lets the app show outside itself (CSD-155, "what the phone allows"). It is not one of
 * the settings CIRIS keeps: a phone asks its owner once, and after a no only its own settings change the answer.
 */
enum class SystemNotices {
    /** The system shows what the app posts. A computer: there is nothing to ask. */
    ALLOWED,

    /** The system's question has not been put yet, so nothing is shown until it is. */
    NOT_ASKED,

    /** The person said no, or turned it off in the system's settings: only there can it be turned on. */
    REFUSED,
}

interface SystemNoticesAccess {
    /** What the system says now. */
    suspend fun state(): SystemNotices

    /** The system's own question, put once. Answers what the system says after it. */
    suspend fun ask(): SystemNotices

    /** The app's page in the system's settings. */
    fun openSettings()

    /** A device with nothing to ask. */
    object Allowed : SystemNoticesAccess {
        override suspend fun state() = SystemNotices.ALLOWED
        override suspend fun ask() = SystemNotices.ALLOWED
        override fun openSettings() = Unit
    }
}

/**
 * Android's answer from what Android says, apart from its classes so that it is tested as it is. [asksFirst]: this
 * version of Android has a question (13 and later); [granted]: its answer was yes, or there is no question;
 * [turnedOn]: the switch in the system's settings; [saidNo]: this app asked here and was told no.
 */
internal fun systemNoticesOf(asksFirst: Boolean, granted: Boolean, turnedOn: Boolean, saidNo: Boolean): SystemNotices = when {
    granted && turnedOn -> SystemNotices.ALLOWED
    // Granted once and turned off since, or a phone with no question at all: the system's settings.
    granted || !asksFirst -> SystemNotices.REFUSED
    saidNo -> SystemNotices.REFUSED
    else -> SystemNotices.NOT_ASKED
}

@Composable
expect fun rememberSystemNotices(): SystemNoticesAccess
