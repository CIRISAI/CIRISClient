package ai.ciris.mobile.shared.platform

/**
 * No push service is built into this app here yet (CSD-155, gap `notifications-closed-phone-not-woken`): the page
 * says that a closed phone is not told, and nothing is asked of Apple, Google or anybody else.
 */
actual fun platformPushSource(): PushSource? = null
