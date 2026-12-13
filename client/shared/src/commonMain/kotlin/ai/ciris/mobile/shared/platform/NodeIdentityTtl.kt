package ai.ciris.mobile.shared.platform

/**
 * The embedded node's identity TTL a harness declared for this run (CIRISClient#438).
 *
 * The reader is the embedded node (CIRISServer `src/identity_ttl.rs`), which takes
 * CIRIS_NODE_IDENTITY_TTL_S as a decimal integer of seconds. Desktop and the iOS
 * simulator receive it as an environment variable. Android cannot — `am start`
 * sets no environment — so a harness declares it as the system property
 * [ANDROID_PROP] and CirisVerify.setup hands it over before the node boots, on a
 * debuggable build only. One named property, never a passthrough of others.
 */
object NodeIdentityTtl {
    const val ENV_VAR = "CIRIS_NODE_IDENTITY_TTL_S"
    const val ANDROID_PROP = "debug.ciris.node_identity_ttl_s"

    private val DIGITS = Regex("[0-9]{1,10}")

    sealed interface Decision {
        /** Export [seconds] as [ENV_VAR]. */
        data class Set(val seconds: String) : Decision
        /** Leave the environment alone; [reason] is for the log line. */
        data class Ignored(val reason: String) : Decision
    }

    /** The seconds to export, or null when nothing (or nothing positive and integral) was declared. */
    fun fromDeclared(raw: String?): String? {
        val trimmed = raw?.trim() ?: return null
        if (!DIGITS.matches(trimmed)) return null
        val seconds = trimmed.toIntOrNull() ?: return null
        return if (seconds > 0) seconds.toString() else null
    }

    /**
     * What CirisVerify.setup should do. A release build ignores the property
     * entirely; an environment that already declares a TTL is left alone.
     */
    fun decide(raw: String?, debuggable: Boolean, alreadySet: Boolean): Decision = when {
        !debuggable -> Decision.Ignored("not a debuggable build")
        alreadySet -> Decision.Ignored("$ENV_VAR is already set")
        raw.isNullOrBlank() -> Decision.Ignored("$ANDROID_PROP is not set")
        else -> fromDeclared(raw)?.let { Decision.Set(it) }
            ?: Decision.Ignored("$ANDROID_PROP is not a positive integer of seconds")
    }
}
