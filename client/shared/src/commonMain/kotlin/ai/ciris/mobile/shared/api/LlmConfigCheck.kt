package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.viewmodels.ModelInfo

/**
 * ONE way to ask "is this LLM configuration actually going to work?".
 *
 * CIRISAgent#1062 and its follow-ups. Two screens configure an LLM provider —
 * the setup wizard and LLM settings — and they did NOT do the same thing. The
 * wizard called `validateLlmConfiguration` (does the key authenticate?) and then
 * `listModels`. Settings called only `listModels`. So a user could open Settings,
 * look at a provider whose key had been revoked, see a model dropdown, and get no
 * indication whatsoever that nothing there would work.
 *
 * That is not hypothetical. A user ran for days against a Groq key returning
 * `401 Invalid API Key`, with both his providers additionally pointed at models
 * Groq does not serve (`gpt-4o-mini` and the literal string `default`). Three
 * independent things were wrong and no screen showed the state of any of them.
 *
 * So the check reports two facts SEPARATELY, because they fail separately and
 * they need different fixes:
 *
 *   key    — does the credential authenticate at all?      -> rotate it
 *   models — did the provider give us a LIVE list?          -> connectivity/permissions
 *
 * A model is then picked from that list, and from nothing else.
 */

/** How long the AI assistant gives a provider for its list of models, and the person's own server for a check (`setup/llm_validation.py`). */
internal const val AGENT_PROVIDER_WAIT_MS = 30_000L

/** How long the client holds such a request open: past the AI assistant's wait, or an answer that still comes is called a failure. */
internal const val PROVIDER_CHECK_TIMEOUT_MS = AGENT_PROVIDER_WAIT_MS + 10_000L

/** State of one checkable fact, for rendering as an icon next to its field. */
enum class CheckState {
    /** Not checked yet — no key entered, or nothing asked for. */
    UNKNOWN,

    /** In flight. */
    CHECKING,

    /** Confirmed good by the provider. */
    OK,

    /** The provider answered, and offers nothing. An answer, not a failure (CSD-021 `check.models: none`). */
    NONE,

    /** Confirmed bad by the provider — actionable, with a reason. */
    FAILED,

    /**
     * Works, but not on evidence from the provider — e.g. models came from
     * cached static data rather than a live query. Never render this as OK:
     * presenting cached data as the provider's catalogue is what let a user
     * select a model his provider had never heard of.
     */
    DEGRADED,
}

/**
 * The answer, with a sentence for each fact.
 *
 * The messages are bundle keys. The provider's own words are not among them: they are English, and they can quote the
 * key that was asked about.
 */
data class LlmConfigCheck(
    val key: CheckState = CheckState.UNKNOWN,
    val keyMessage: String? = null,
    val models: CheckState = CheckState.UNKNOWN,
    val modelsMessage: String? = null,
    val availableModels: List<ModelInfo> = emptyList(),
)

private const val PROBE_TAG = "LlmConfigCheck"

/**
 * THE PROBE MUST EXPLAIN ITSELF (CIRISClient#28, ask 3).
 *
 * Five Test Connection attempts on macOS produced ZERO probe-side lines in the
 * client log — no provider, no endpoint, no outcome, no error. 72 lines
 * mentioning llm/model in that file and none of them from here. Diagnosing it
 * meant correlating a screenshot, a QA harness log and a runtime log across
 * three machines, for a question this function could have answered in one line.
 *
 * Every return path below says what it decided. Never why in the provider's own words: those can quote the key.
 */
private fun probeLog(message: String) = PlatformLogger.i(PROBE_TAG, "[checkLlmConfig] $message")

/**
 * Run the check against a provider's real endpoint: ask it for its models with the key.
 *
 * Asking for the list IS the check of the key: it reaches the same provider with the same key, so a live list is proof
 * that the key was accepted. `validateLlmConfiguration` can't be asked first: it refuses a probe that names no model
 * (CIRISAgent#1078), and no model is chosen until this list is there (CIRISAgent#1062).
 *
 * Throws when the AI assistant gave no answer to it, or a no: then nothing was checked.
 */
suspend fun CIRISApiClient.checkLlmConfig(
    provider: String,
    apiKey: String,
    baseUrl: String? = null,
): LlmConfigCheck {
    probeLog("begin provider=$provider baseUrl=${baseUrl ?: "(default)"} keyPresent=${apiKey.isNotBlank()}")
    val listed = listModels(provider = provider, apiKey = apiKey, baseUrl = baseUrl)
    if (listed.source == "error") {
        probeLog("not answered: ${listed.cause?.let { it::class.simpleName } ?: "no answer to read"}")
        throw listed.cause ?: RuntimeException("The provider's models were not answered")
    }
    // The success path logs too. A probe that only speaks when it fails
    // cannot tell you it ran — and "ran and passed" versus "never ran" was
    // exactly the distinction missing when five clicks produced silence.
    return llmConfigCheckOf(listed).also {
        probeLog("done key=${it.key} models=${it.models} listed=${listed.models.size} model(s)")
    }
}

/** What an answered list says of the key and of the models (`setup/llm_validation.py`, `_list_models_for_provider`). */
internal fun llmConfigCheckOf(listed: CIRISApiClient.ModelListResult): LlmConfigCheck {
    val refused = keyWasRefused(listed.error)
    return LlmConfigCheck(
        key = when {
            listed.isLive -> CheckState.OK
            refused -> CheckState.FAILED
            // The provider wasn't reached, or didn't say: nothing is known of the key.
            else -> CheckState.UNKNOWN
        },
        keyMessage = when {
            listed.isLive -> "mobile.llm_check_key_ok"
            refused -> "mobile.setup_agent_check_key_rejected"
            else -> null
        },
        models = when {
            listed.isLive && listed.models.isNotEmpty() -> CheckState.OK
            listed.isLive -> CheckState.NONE
            listed.models.isNotEmpty() -> CheckState.DEGRADED
            // The provider gave no list, and there is no saved one. The refused key above says why, when it was that.
            refused -> CheckState.UNKNOWN
            else -> CheckState.FAILED
        },
        modelsMessage = when {
            listed.isLive -> if (listed.models.isEmpty()) "mobile.llm_check_models_none" else null
            listed.models.isNotEmpty() -> "mobile.setup_agent_models_cached"
            refused -> null
            else -> "mobile.that_failed_try_again"
        },
        availableModels = listed.models,
    )
}

/**
 * Whether the reason of a list that isn't the provider's own says that the key was refused: the OpenAI and Anthropic
 * libraries name a 401 `AuthenticationError`, Google's says `API key not valid`, and the AI assistant's own look at the
 * key's form says `Invalid API key`.
 */
private fun keyWasRefused(error: String?): Boolean =
    error != null && listOf("AuthenticationError", "API key not valid", "Invalid API key").any { error.contains(it, ignoreCase = true) }
