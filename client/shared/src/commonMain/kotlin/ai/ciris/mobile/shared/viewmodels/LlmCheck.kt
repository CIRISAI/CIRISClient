package ai.ciris.mobile.shared.viewmodels

/**
 * NEXT ON THE AI PROVIDER STEP RUNS THE CHECK (CIRISClient#600, CSD-083 `test`).
 *
 * `POST /v1/setup/validate-llm` makes one real completion on the asked model. The contract agreed with CIRISAgent keeps
 * its three members (`valid`, `message`, `error`) and adds `reason` (`valid`, `key_rejected`, `not_reachable`,
 * `model_not_found`, `rate_limited`, `quota`, `other`), `detail` (the provider's own words, the key scrubbed), `host`
 * for `not_reachable`, and a hard bound with no retries: 10 s for a hosted provider, 30 s for a server the person runs.
 *
 * The step gates on the PRESENCE of `reason`, never on the agent's version. With no `reason`, an answer is read as
 * before: `valid` true goes on, false is [LlmCheckReason.OTHER] with `error` as the detail.
 */
enum class LlmCheckReason(val wire: String) {
    KEY_REJECTED("key_rejected"),
    NOT_REACHABLE("not_reachable"),
    MODEL_NOT_FOUND("model_not_found"),
    RATE_LIMITED("rate_limited"),
    QUOTA("quota"),
    OTHER("other");

    /** The step's line for this reason (`mobile.setup_agent_check_<reason>`). */
    val textKey: String get() = "mobile.setup_agent_check_$wire"
}

/** The reason an answer was not `valid`, or null when it was. An id this client does not know is [LlmCheckReason.OTHER]. */
fun LlmValidationResult.refusalReason(): LlmCheckReason? = when (val r = reason?.trim()?.lowercase()) {
    null, "" -> if (valid) null else LlmCheckReason.OTHER
    "valid" -> null
    else -> LlmCheckReason.entries.firstOrNull { it.wire == r } ?: LlmCheckReason.OTHER
}

/** The answer lets the step go on (CSD-083 `checked`: `test = ok and test.kind = valid`). */
val LlmValidationResult.passes: Boolean get() = answered && refusalReason() == null

/** The provider's own words to draw under a refusal: `detail`, else the older agent's `error`, else its `message`. */
fun LlmValidationResult.detailLine(): String? =
    listOf(detail, error, message.takeIf { !valid }).firstOrNull { !it.isNullOrBlank() }

/** The bound the agent holds the check to, in seconds, which the step draws: 30 for a server the person runs, else 10. */
fun llmCheckBoundSeconds(llm: LlmAnswers): Int =
    if (ownServerCheck(llm)) OWN_SERVER_BOUND_S else HOSTED_BOUND_S

/** The check is of a server the person runs (the 30 s bound). */
fun ownServerCheck(llm: LlmAnswers): Boolean = llm.keyless || ownServerAddress(llm.baseUrl)

/** The model an empty field takes from the provider's list: its recommended one, else its first. */
fun preselectModel(models: List<ModelInfo>): String? =
    (models.firstOrNull { it.cirisRecommended && it.id.isNotBlank() } ?: models.firstOrNull { it.id.isNotBlank() })?.id

/**
 * The line for a refusal, as the step says it. The agent answers a missing key `key_rejected` and a missing model
 * `model_not_found`, both without a call (CIRISClient#600): with the field empty, the line asks for it rather than
 * saying the provider refused it.
 */
fun LlmCheckReason.lineKey(llm: LlmAnswers): String = when {
    this == LlmCheckReason.KEY_REJECTED && llm.apiKey.isBlank() -> "mobile.setup_agent_check_key_missing"
    this == LlmCheckReason.MODEL_NOT_FOUND && llm.model.isBlank() -> "mobile.setup_agent_check_model_missing"
    else -> textKey
}

const val HOSTED_BOUND_S = 10
const val OWN_SERVER_BOUND_S = 30

/** How much longer than the agent's bound the client waits before it says no answer came (the request's own way there). */
const val LLM_CHECK_MARGIN_S = 5

/** How long the model list read after a valid key may take (CIRISClient#600: bounded at 30 s). */
const val LLM_MODELS_BOUND_S = 30

/** A base URL that names this machine or a private network: a server the person runs. */
internal fun ownServerAddress(baseUrl: String): Boolean {
    val host = baseUrl.trim().substringAfter("://", baseUrl.trim()).substringBefore('/').substringBefore(':').lowercase()
    if (host.isEmpty()) return false
    if (host == "localhost" || host.endsWith(".local") || host.endsWith(".lan") || host == "host.docker.internal") return true
    val octets = host.split('.').mapNotNull { it.toIntOrNull() }
    if (octets.size != 4) return false
    return octets[0] == 127 || octets[0] == 10 || (octets[0] == 192 && octets[1] == 168) ||
        (octets[0] == 172 && octets[1] in 16..31)
}
