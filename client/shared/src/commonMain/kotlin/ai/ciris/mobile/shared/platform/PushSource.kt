package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.models.notifications.PushAddress

/**
 * The push service of this device, as the app sees it (CSD-155, step 2): Apple's, Google's, or one of the open
 * standard. One interface for the three, so that what is done with an address is written once
 * ([ai.ciris.mobile.shared.notifications.PushRegistrar]).
 *
 * Asking for an address tells the service that this app is on this device. So it is asked only after the person has
 * turned "Also when CIRIS is closed" on, never at a start by itself.
 */
interface PushSource {
    /** The address the service gives this app now, or null where it gives none (no service, no network, a refusal). */
    suspend fun address(): PushAddress?

    /** [listener] is called with every address the service gives later in place of the one before. One listener. */
    fun onNew(listener: (PushAddress) -> Unit)

    /**
     * The person turned waking off: the service is told to drop the address it gave, where it can be told. The next
     * [address] is then a new one.
     */
    suspend fun retire() {}
}

/** This device's push service, or null for a device nothing wakes: a computer, and a build that carries no service. */
expect fun platformPushSource(): PushSource?
