package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.backend.HomeHeldBy
import ai.ciris.mobile.shared.backend.HomeInUseException
import ai.ciris.mobile.shared.backend.StartFailure
import ai.ciris.mobile.shared.platform.isIOS

/**
 * **Why startup failed, as a value the screen localizes when it draws.**
 *
 * The view model used to hold the failure as a finished English string. Two
 * things went wrong with that on the SM-S737TL (Android 8.1, storage full): the
 * one line that explained the failure was hardcoded English, and a localized
 * string resolved in the view model is resolved in whatever language the
 * startup screen had rotated to at that instant. So the cause is kept here as
 * data, and the screen renders it in the user's own language.
 *
 * [detail] is the English text, for logs and the debug bundle a person sends
 * to support; it is never the only thing the screen shows for a known cause.
 */
sealed class StartupError {
    abstract val detail: String

    /**
     * True where CIRIS is up and what failed is the launch's question whether this device has an owner (CSD-080
     * section 2.2, `setup`). It stops the launch; it is not a start that failed, and is not drawn as one.
     */
    open val ofSetup: Boolean get() = false

    /** A failure with no cause the app knows: that it did not start is said, and [detail] is in the logs. */
    data class Raw(override val detail: String) : StartupError()

    /** CIRIS ended while it was starting. [detail] is what it said last, in its own words. */
    data class Ended(override val detail: String) : StartupError()

    /** Nothing answered at [url] in [seconds]. */
    data class NothingAnswered(val url: String, val seconds: Int, override val detail: String) : StartupError()

    /** Another program has this home open, or a port a node here needs, and did not answer ([HomeHeldBy]). */
    data class HomeInUse(val by: HomeHeldBy, override val detail: String) : StartupError()

    /** The program to start is not on this computer. [install] is the command that installs it. */
    data class NotInstalled(val install: String, override val detail: String) : StartupError()

    /** The services did not all come up within the startup wait. */
    data class ServicesTimeout(val online: Int, val total: Int) : StartupError() {
        override val detail: String get() = "Timeout waiting for services ($online/$total online)"
    }

    /**
     * The agent exited with a known cause: a `[FATAL_CODE]` line followed by
     * its `[FATAL_EXIT]`. [detail] is the FATAL_EXIT text.
     */
    data class Fatal(val code: FatalCode, override val detail: String) : StartupError()

    /** [url] gave no usable answer in [seconds]: whether this device has an owner is not known. */
    data class OwnerUnread(val url: String, val seconds: Int, override val detail: String) : StartupError() {
        override val ofSetup: Boolean get() = true
    }

    /** The device's node refused the question. [textKey] is its reason, in the bundle's words. */
    data class OwnerRefused(val textKey: String, override val detail: String) : StartupError() {
        override val ofSetup: Boolean get() = true
    }

    /** [cause], with a reset or an erase still to be checked: CIRIS did not come back after it (CSD-039). */
    data class NotBackAfterReset(val said: NotBack, val cause: StartupError) : StartupError() {
        override val detail: String get() = cause.detail
        override val ofSetup: Boolean get() = cause.ofSetup
    }

    /** CIRIS ended, or gave no answer: what a reset that did not finish looks like from here. */
    val silent: Boolean get() = this is Ended || this is NothingAnswered || this is OwnerUnread

    companion object {
        /**
         * What a runtime's failed start is said as. An exception's own message is never what a person reads. [online]
         * of [total] is what the runtime had counted, for a backend that answered and was never ready.
         */
        fun ofStart(e: Throwable?, online: Int, total: Int): StartupError {
            val detail = e?.message ?: "Unknown error during startup"
            return when (e) {
                is StartFailure.NothingAnswered -> NothingAnswered(e.url, e.seconds, detail)
                is StartFailure.Ended -> Ended(detail)
                is StartFailure.NeverReady -> ServicesTimeout(online, total)
                is StartFailure.NotInstalled -> NotInstalled(e.install, detail)
                is HomeInUseException -> HomeInUse(e.by, detail)
                else -> Raw(detail)
            }
        }
    }
}

/**
 * The agent's `[FATAL_CODE] <code> key=value …` line (CIRISAgent 2.17.0).
 *
 * Codes are stable snake_case; values are single tokens, printed as the agent
 * formats them (`free_mb=22.2 required_mb=50 ciris_mb=531.4`). The line names
 * the cause and never ends startup by itself: the `[FATAL_EXIT]` that follows
 * it does.
 */
data class FatalCode(val code: String, val params: Map<String, String>) {
    companion object {
        const val DISK_SPACE = "disk_space"

        private val LINE = Regex("""\[FATAL_CODE\]\s+([a-z][a-z0-9_]*)(.*)$""")
        private val PARAM = Regex("""([a-z][a-z0-9_]*)=(\S+)""")

        fun parse(line: String): FatalCode? {
            val m = LINE.find(line) ?: return null
            val params = PARAM.findAll(m.groupValues[2]).associate { it.groupValues[1] to it.groupValues[2] }
            return FatalCode(m.groupValues[1], params)
        }
    }
}

/**
 * What the error block says for an error, as the bundle's keys: the title (null where the reason is all there is to
 * say), the reason with its values, and what to do where that is a line of its own. Every error has a reason in the
 * person's language; [StartupError.detail] is for the log and the report a person sends, and is never drawn in its place.
 */
data class StartupErrorText(
    val key: String,
    val params: Map<String, String> = emptyMap(),
    val hintKey: String? = null,
    val titleKey: String? = "mobile.startup_engine_failed",
)

fun StartupError.localizedText(onIphone: Boolean = isIOS()): StartupErrorText = when (this) {
    is StartupError.Raw -> StartupErrorText("mobile.startup_error_not_started")
    is StartupError.Ended -> StartupErrorText(endedKey(onIphone))
    is StartupError.NothingAnswered -> StartupErrorText(
        "mobile.startup_node_unreachable_body",
        mapOf("url" to url, "seconds" to seconds.toString()),
    )
    is StartupError.HomeInUse -> StartupErrorText(
        when (by) {
            HomeHeldBy.ASSISTANT -> "mobile.startup_error_home_assistant"
            HomeHeldBy.ANOTHER_CIRIS -> "mobile.startup_error_home_ciris"
            HomeHeldBy.PORT -> "mobile.startup_error_home_port"
        },
    )
    is StartupError.NotInstalled -> StartupErrorText("mobile.startup_error_not_installed", mapOf("command" to install))
    is StartupError.ServicesTimeout -> StartupErrorText(
        "mobile.startup_services_timeout",
        mapOf("online" to online.toString(), "total" to total.toString()),
    )
    is StartupError.Fatal -> code.localizedText() ?: StartupErrorText(endedKey(onIphone))
    is StartupError.OwnerUnread -> StartupErrorText(
        "mobile.startup_owner_unread_body",
        mapOf("url" to url, "seconds" to seconds.toString()),
        titleKey = OWNER_UNREAD_TITLE,
    )
    is StartupError.OwnerRefused -> StartupErrorText(textKey, titleKey = OWNER_UNREAD_TITLE)
    // What it said last and what to do are drawn with it ([NotBack]).
    is StartupError.NotBackAfterReset -> StartupErrorText(said.headline, titleKey = null)
}

private const val OWNER_UNREAD_TITLE = "mobile.startup_owner_unread_title"

/**
 * CIRIS ended while it was starting. On an iPhone it is a thread of the app, and one that has ended is started again by
 * no Retry: there the person closes the app and opens it again.
 */
private fun endedKey(onIphone: Boolean): String =
    if (onIphone) "mobile.startup_error_ended_iphone" else "mobile.startup_error_ended"

/** The sentence for a code the bundle knows, or null for a new code or one whose line lacks a value its sentence needs. */
private fun FatalCode.localizedText(): StartupErrorText? {
    if (code != FatalCode.DISK_SPACE) return null
    val free = params["free_mb"] ?: return null
    val required = params["required_mb"] ?: return null
    val ciris = params["ciris_mb"]
    return StartupErrorText(
        if (ciris != null) "mobile.startup_fatal_disk_space" else "mobile.startup_fatal_disk_space_short",
        buildMap {
            put("free", free)
            put("required", required)
            if (ciris != null) put("ciris", ciris)
        },
        hintKey = "mobile.startup_fatal_disk_space_hint",
    )
}
