package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.config.CIRISConfig

/**
 * Platform-specific utility to read and update the .env file.
 *
 * This is needed for:
 * - Billing authentication - the Python agent reads CIRIS_BILLING_OAUTH_TOKEN
 *   (CIRIS_BILLING_GOOGLE_ID_TOKEN on Android, CIRIS_BILLING_APPLE_ID_TOKEN on iOS)
 * - Settings screen - detecting CIRIS proxy vs BYOK mode
 *
 * Logic extracted from:
 * - android/app/src/main/java/ai/ciris/mobile/auth/TokenRefreshManager.kt (lines 240-334)
 */
/**
 * The client half of the token-refresh handshake, named once.
 *
 * The agent writes [TOKEN_REFRESH_REQUEST_FILE] when the hosted proxy rejects
 * its token; we re-sign-in, write the fresh token into [ENV_FILE] under
 * [tokenEnvVarFor], and answer with [CONFIG_RELOAD_SIGNAL_FILE]. The agent
 * mirrors these names in `ciris_engine/logic/utils/token_handshake.py`.
 *
 * These were three sets of private constants, one per platform, and desktop's
 * token variable did not match what the agent reads — so the handshake
 * completed and changed nothing, and hosted-proxy users were dead an hour
 * after setup with no error that named the cause. One place now, and a test
 * pins both sides against each other.
 */
object TokenHandshake {
    const val TOKEN_REFRESH_REQUEST_FILE = ".token_refresh_needed"
    const val CONFIG_RELOAD_SIGNAL_FILE = ".config_reload"
    const val ENV_FILE = ".env"

    /** Google sign-in — Android and desktop. */
    const val GOOGLE_TOKEN_VAR = "CIRIS_BILLING_GOOGLE_ID_TOKEN"

    /** Apple sign-in — iOS. */
    const val APPLE_TOKEN_VAR = "CIRIS_BILLING_APPLE_ID_TOKEN"

    /** What desktop wrote before this was corrected. Readable by the agent for
     *  one release so a mismatched client/agent pair still recovers; never
     *  written any more. */
    const val LEGACY_DESKTOP_TOKEN_VAR = "CIRIS_BILLING_OAUTH_TOKEN"

    /**
     * The provider ID token the agent spends for billing, as [rawEnv] (the text of `.env`) holds it: the value
     * of [GOOGLE_TOKEN_VAR], else of [APPLE_TOKEN_VAR], without its quotes. Null when neither is set. Read at
     * launch to renew a token already past its hour before the agent is refused with it.
     */
    fun billingTokenIn(rawEnv: String?): String? {
        if (rawEnv == null) return null
        val values = rawEnv.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && '=' in it }
            .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim().removeSurrounding("\"").removeSurrounding("'") }
        return listOf(GOOGLE_TOKEN_VAR, APPLE_TOKEN_VAR).firstNotNullOfOrNull { values[it]?.takeIf(String::isNotBlank) }
    }
}

expect class EnvFileUpdater {
    /**
     * Update the .env file with a new OAuth ID token (Google on Android, Apple on iOS).
     *
     * Updates:
     * - Android: CIRIS_BILLING_GOOGLE_ID_TOKEN
     * - iOS: CIRIS_BILLING_APPLE_ID_TOKEN
     * - the key of each provider whose own address is CIRIS's hosted AI, and no other ([envWithSignInToken])
     *
     * Also triggers Python config reload by writing .config_reload file.
     *
     * @param oauthIdToken The fresh OAuth ID token (Google or Apple depending on platform)
     * @return Result with true on success, exception on failure
     */
    suspend fun updateEnvWithToken(oauthIdToken: String): Result<Boolean>

    /**
     * Trigger Python to reload its configuration.
     * Writes a timestamp to .config_reload file that Python watches.
     */
    fun triggerConfigReload()

    /**
     * Read LLM configuration from .env file.
     * Used by Settings screen to detect CIRIS proxy vs BYOK mode.
     *
     * @return EnvLlmConfig with parsed values, or null if .env not found
     */
    suspend fun readLlmConfig(): EnvLlmConfig?

    /**
     * The home `.env` verbatim, or null when there is not one yet.
     *
     * [readLlmConfig] parses the keys it cares about; this hands back the file
     * so a reader can answer a question it does not know about — specifically
     * `CIRIS_RUN_WITHOUT_AI`, which decides WHICH BACKEND the client talks to
     * (see `ActiveBackend`). Null is a first run, a wiped home, or a platform
     * with no home at all, and every one of those means "the agent", which is
     * where installs predating the flag serve.
     */
    suspend fun readRawEnv(): String?

    /**
     * Delete the .env file to trigger first-run setup on next app start.
     * Used by "Re-run Setup Wizard" feature.
     *
     * After calling this, the app should be restarted to trigger the setup wizard.
     *
     * @return Result with true on success, exception on failure
     */
    suspend fun deleteEnvFile(): Result<Boolean>

    /**
     * Check if Python has written a .token_refresh_needed signal file.
     * This is written by the billing provider when it gets a 401 AUTH_EXPIRED.
     *
     * If a new signal is detected, deletes the signal file and returns true.
     * Returns false if no signal or signal was already processed.
     *
     * Ported from: android/app/.../auth/TokenRefreshManager.kt (checkForRefreshSignal)
     */
    fun checkTokenRefreshSignal(): Boolean

    /**
     * Clear the agent signing key for a complete setup reset.
     * This is necessary when re-running the setup wizard to get a fresh Portal key.
     *
     * WARNING: irreversible. Anything that only this key can open is gone with it.
     *
     * Deletes:
     * - The encrypted key file (agent_signing.ed25519.enc)
     * - The AES wrapper key from platform keystore (Android Keystore / iOS Keychain)
     * - The data directory (databases, audit logs, etc.)
     *
     * @return Result with true on success, exception on failure
     */
    suspend fun clearSigningKey(): Result<Boolean>

    /**
     * Clear only the data directory, preserving the signing key.
     * Use this for a "soft reset" that keeps the signing key.
     *
     * Deletes:
     * - The data directory (databases, audit logs, memory graphs, etc.)
     *
     * Preserves:
     * - The encrypted signing key file (agent_signing.ed25519.enc)
     * - The AES wrapper key in platform keystore
     *
     * @return Result with true on success, exception on failure
     */
    suspend fun clearDataOnly(): Result<Boolean>
}

/**
 * LLM configuration read from .env file
 */
data class EnvLlmConfig(
    val provider: String,           // "openai", "anthropic", "other", "local"
    val baseUrl: String?,           // OPENAI_API_BASE value
    val model: String?,             // OPENAI_MODEL value
    val apiKeySet: Boolean,         // Whether OPENAI_API_KEY is set (non-empty)
    val isCirisProxy: Boolean       // Whether using CIRIS proxy ([usesCirisHostedAi])
)

/**
 * Whether CIRIS's hosted AI is in use by what `.env` holds: [baseUrl] is CIRIS's own, and the person has not turned CIRIS's
 * services off. One rule for every platform: an iPhone and a computer looked at the address alone. The words for "off" are
 * those the AI assistant reads (CIRISAgent v3.1.1 `logic/persistence/llm_providers.py`, `get_ciris_services_disabled`).
 */
internal fun usesCirisHostedAi(values: Map<String, String>, baseUrl: String?): Boolean =
    baseUrl != null && CIRISConfig.isCirisProxyUrl(baseUrl) &&
        values["CIRIS_SERVICES_DISABLED"]?.lowercase() !in listOf("true", "1", "yes")

/**
 * Factory function to create EnvFileUpdater instance
 */
expect fun createEnvFileUpdater(): EnvFileUpdater
