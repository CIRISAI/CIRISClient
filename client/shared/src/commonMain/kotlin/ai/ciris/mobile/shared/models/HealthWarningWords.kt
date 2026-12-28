package ai.ciris.mobile.shared.models

import ai.ciris.mobile.shared.api.SystemWarning

/**
 * The app's own words for what an AI assistant warns of (CSD-010 section 2.4), by the warning's code. Its `message` is a
 * line of English for whoever runs it. Not among these are the warnings about its AI provider: they come in the person's
 * language, and name the provider and the model, and keep their message. Any other code that is not known here is said to be
 * one, with the code for whoever helps: a line written for a log is never shown.
 */
@PublishedApi
internal val WORDS = mapOf(
    "store_not_writable" to "mobile.warn_store_not_writable",
    "disk_almost_full" to "mobile.warn_disk_almost_full",
    "disk_space_low" to "mobile.warn_disk_space_low",
    "adapter_needs_reauth" to "mobile.warn_adapter_needs_reauth",
    "hardware_trust_degraded" to "mobile.warn_hardware_trust_degraded",
    "adapters_config_stale" to "mobile.warn_adapters_config_stale",
    "adapters_failed_to_load" to "mobile.warn_adapters_failed_to_load",
    "occurrence_identity" to "mobile.warn_occurrence_identity",
    "shared_claim_not_persisted" to "mobile.warn_shared_claim_not_persisted",
    "wakeup_step_rejected" to "mobile.warn_wakeup_step_rejected",
    "shared_task_stranded" to "mobile.warn_shared_task_stranded",
    "node_unclaimed" to "mobile.warn_node_unclaimed",
    "io_stall" to "mobile.warn_io_stall",
)

/** Whether a warning is about the assistant's AI provider: `no_llm_provider`, `llm_key_rejected`, `llm_provider_failed` and the like. */
@PublishedApi
internal fun aboutItsProvider(code: String): Boolean = code.startsWith("llm_") || "_llm_" in code

/** What to say of this warning, [text] being the bundle. */
inline fun SystemWarning.says(text: (String) -> String): String =
    WORDS[code]?.let(text) ?: if (aboutItsProvider(code)) message else text("mobile.warn_unknown").replace("{code}", code)

/** The codes this app has words for. */
val WARNINGS_WITH_WORDS: Set<String> get() = WORDS.keys
