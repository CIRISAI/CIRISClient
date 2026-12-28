package ai.ciris.mobile.shared.platform

import kotlinx.coroutines.CancellationException

/**
 * What [make] makes, or null where it can't: for what reads a picture, a photo or a video with somebody else's library. That can fail in a
 * way that is no Exception: a class or a native library the app was packed without, or no memory left for a large one. It costs that one
 * picture and never the app. What it was is in the log ([errorForLog]); [what] says what was being read, without a name or a word of
 * anybody's. A cancellation goes on.
 */
inline fun <T : Any> orNone(tag: String, what: String, make: () -> T?): T? = try {
    make()
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    PlatformLogger.w(tag, "not read, $what: ${errorForLog(e)}")
    null
}
