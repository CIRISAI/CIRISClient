package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.models.notifications.PushAddress

/**
 * A computer is not woken: CIRIS runs there or it does not. In a test run a runner may name an invented address
 * (`CIRIS_TEST_PUSH_TOKEN`, with `CIRIS_TEST_PUSH_PLATFORM`, `fcm` unless set), so that the hand-over is driven on a
 * real device without a phone. Never outside test mode.
 */
actual fun platformPushSource(): PushSource? {
    if (!TestAutomation.isEnabled()) return null
    val token = System.getenv("CIRIS_TEST_PUSH_TOKEN")?.takeIf { it.isNotBlank() } ?: return null
    val platform = System.getenv("CIRIS_TEST_PUSH_PLATFORM")?.takeIf { it.isNotBlank() } ?: "fcm"
    return object : PushSource {
        override suspend fun address() = PushAddress(platform, token, sandbox = if (platform == "apns") true else null)
        override fun onNew(listener: (PushAddress) -> Unit) {}
    }
}
