package ai.ciris.mobile.shared.backend

/**
 * WHY THE START DID NOT BRING CIRIS UP, as the platform's runtime knows it (CSD-080, `runtime = failed`).
 *
 * The runtimes failed with exceptions whose English message the startup screen drew as it came. The kind is what the
 * screen says, in the person's language; the message stays the detail, for the log and the report a person sends.
 * [HomeInUseException] is the one more kind: another CIRIS has the home open.
 */
sealed class StartFailure(message: String) : RuntimeException(message) {
    /** Nothing answered at [url] in [seconds] of time awake. What runs there may still be starting. */
    class NothingAnswered(val url: String, val seconds: Int, message: String) : StartFailure(message)

    /** It answered, and was not ready in all the reads it has: its services did not come up. */
    class NeverReady(message: String) : StartFailure(message)

    /** It ended while it was starting. Its last words, where the app kept them, are in the message. */
    class Ended(message: String) : StartFailure(message)

    /** The program to start is not on this computer. [install] is the command that installs it. */
    class NotInstalled(val install: String, message: String) : StartFailure(message)
}

/** Who has a home open that a start needs, as far as the app can tell (CSD-080 section 2.3). */
enum class HomeHeldBy { ASSISTANT, ANOTHER_CIRIS, PORT }

/** The failure of a start that nothing answered in the whole of its first wait ([FirstStart.LIMIT_SECONDS]). */
fun silent(url: String): StartFailure =
    StartFailure.NothingAnswered(url, FirstStart.LIMIT_SECONDS, "Server not responding at $url after ${FirstStart.LIMIT_SECONDS}s")
