package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.config.CIRISConfig
import ai.ciris.mobile.shared.models.CompleteSetupRequest
import ai.ciris.mobile.shared.platform.Platform
import ai.ciris.mobile.shared.platform.getPlatform

/** Canonical provider id for on-device Gemma 4 inference. */
const val LOCAL_ON_DEVICE_PROVIDER_ID = "mobile_local"

/**
 * Whether this device runs a model itself (CSD-083 `device.on_device`). Then first run's first provider is "On this
 * device" (no key, no address, no model to type); anywhere else it is a server the person runs. A fact of the device,
 * never a choice: the phones today. The one source: the provider question asks it, and the test server's `/state`
 * reports it (`onDeviceModel`) so a run knows which of the two answers this app draws.
 */
fun onDeviceModelOffered(platform: Platform = getPlatform()): Boolean =
    platform == Platform.ANDROID || platform == Platform.IOS

/**
 * Whether the model on this device may be newly chosen. FALSE by the owner's ruling of 2026-12-13: "Disable on device
 * LLM inference as an option behind 'needs more testing, coming soon or use BYOK'". While it is false the choice stays
 * drawn, disabled, with [ON_DEVICE_NOT_YET] beside it, on EVERY device (the capability check included): first run's
 * provider question (CSD-083) and the LLM settings screen (CSD-021). An install already running it is not switched off:
 * its agent keeps the provider it has, and settings shows it with the same note. Re-enabling is this one line.
 */
const val ON_DEVICE_INFERENCE_ENABLED: Boolean = false

/** The reason drawn beside the on-device choice while [ON_DEVICE_INFERENCE_ENABLED] is false (registry law L5). */
const val ON_DEVICE_NOT_YET = "mobile.on_device_not_yet"

/** The reason key the on-device choice draws, or null when it can be chosen. */
fun onDeviceNotYet(enabled: Boolean = ON_DEVICE_INFERENCE_ENABLED): String? = if (enabled) null else ON_DEVICE_NOT_YET

/**
 * Whether choosing [next] is refused: it is the on-device provider, it is closed, and it is not what the agent already
 * runs ([running]). Choosing the provider one already has changes nothing and is never refused.
 */
fun refusesOnDevicePick(next: String, running: String?, enabled: Boolean = ON_DEVICE_INFERENCE_ENABLED): Boolean =
    !enabled && next == LOCAL_ON_DEVICE_PROVIDER_ID && running != LOCAL_ON_DEVICE_PROVIDER_ID

/** The older display label for it, still mapped. */
const val LOCAL_ON_DEVICE_DISPLAY_NAME = "Mobile Local (On-Device)"

/** Default model for on-device inference. */
const val LOCAL_ON_DEVICE_DEFAULT_MODEL = "gemma-4-e2b"

/** Loopback of the on-device OpenAI-compatible server (`MobileLocalLLMConfig.base_url()` on the Python side). */
const val LOCAL_ON_DEVICE_BASE_URL = "http://127.0.0.1:8091/v1"

/** Ollama, the one server of the person's own whose usual address is known: picking it fills in [LOCAL_OLLAMA_BASE_URL]. */
const val LOCAL_OLLAMA_PROVIDER_ID = "local"
const val LOCAL_OLLAMA_BASE_URL = "http://localhost:11434/v1"
const val LOCAL_OLLAMA_DEFAULT_MODEL = "gemma4:e2b-it-qat"

/** "Another provider" (CSD-083 `other_provider`): an OpenAI-compatible endpoint the person names, the agent's `other`. */
const val OTHER_PROVIDER_ID = "other"

/** The providers offered for "your own provider", keyless first (a person with no key has working choices at the top). */
val SETUP_LLM_PROVIDERS: List<Pair<String, String>> = listOf(
    "local_inference" to "Local Inference Server",
    "local" to "Local (Ollama)",
    "openai" to "OpenAI",
    "anthropic" to "Anthropic",
    "google" to "Google AI",
    "openrouter" to "OpenRouter",
    "groq" to "Groq",
    "together" to "Together AI",
    "mistral" to "Mistral",
    "cohere" to "Cohere",
    "deepseek" to "DeepSeek",
    "deepinfra" to "DeepInfra",
    "xai" to "xAI (Grok)",
    "azure" to "Azure OpenAI",
    "openai_compatible" to "OpenAI Compatible",
    "other" to "Other",
)

/** A provider value as `/v1/setup/complete` takes it; legacy display labels map to their ids. */
fun canonicalProviderId(value: String): String = when (value) {
    "" -> "openai"
    "OpenAI" -> "openai"
    "Anthropic" -> "anthropic"
    "Google AI" -> "google"
    "OpenRouter" -> "openrouter"
    "Groq" -> "groq"
    "Together AI" -> "together"
    "Azure OpenAI" -> "other"
    "LocalAI", "Local LLM" -> "local"
    "OpenAI Compatible" -> "openai_compatible"
    LOCAL_ON_DEVICE_DISPLAY_NAME -> LOCAL_ON_DEVICE_PROVIDER_ID
    else -> value
}

/**
 * Choosing a provider for "your own provider". Another one starts empty: the key, the address and the model before it were
 * given for the provider before it (CIRISClient#744). Ollama starts with its usual address and model.
 */
fun LlmAnswers.withProvider(provider: String): LlmAnswers {
    if (provider == this.provider) return copy(mode = LlmMode.OWN)
    val ollama = provider == LOCAL_OLLAMA_PROVIDER_ID
    return LlmAnswers(
        mode = LlmMode.OWN,
        provider = provider,
        baseUrl = if (ollama) LOCAL_OLLAMA_BASE_URL else "",
        model = if (ollama) LOCAL_OLLAMA_DEFAULT_MODEL else "",
    )
}

/** On-device inference: no key, the loopback server, its default model. */
fun LlmAnswers.onDevice(): LlmAnswers = copy(
    mode = LlmMode.OWN,
    provider = LOCAL_ON_DEVICE_PROVIDER_ID,
    apiKey = "",
    baseUrl = LOCAL_ON_DEVICE_BASE_URL,
    model = LOCAL_ON_DEVICE_DEFAULT_MODEL,
)

/**
 * The agent's `POST /v1/setup/complete` body, from the change set. Pure: [adminPassword] is the random
 * system-admin password the caller generates (the person never sets it).
 */
fun completeSetupRequest(build: SetupBuild, changes: SetupChanges, adminPassword: String): CompleteSetupRequest {
    val agent = changes.agent
    // Without an assistant a key that was typed before is nobody's to have.
    val llm = if (agent.runWithoutAi) LlmAnswers() else agent.llm
    val provider = changes.signIn as? SignInChoice.Provider
    val local = changes.signIn as? SignInChoice.Local
    val traces = changes.traces.share == true
    val enabledAdapters = buildList {
        addAll(agent.enabledAdapterIds)
        if (traces) add("ciris_accord_metrics")
        if (agent.publicApiServices && agent.publicApiEmail.isNotBlank()) { add("navigation"); add("weather") }
        if (llm.provider == LOCAL_ON_DEVICE_PROVIDER_ID || llm.provider == LOCAL_ON_DEVICE_DISPLAY_NAME) add("mobile_local_llm")
    }.distinct()
    val adapterConfig = buildMap {
        if (traces) {
            put("CIRIS_ACCORD_METRICS_CONSENT", "true")
            put("CIRIS_ACCORD_METRICS_TRACE_LEVEL", "detailed")
        }
        if (agent.publicApiServices && agent.publicApiEmail.isNotBlank()) put("PUBLIC_API_CONTACT_EMAIL", agent.publicApiEmail)
        for ((_, config) in agent.configuredAdapterData) putAll(config)
    }
    val place = changes.privacy.location
    val oauthProvider = when {
        build.haAddon -> "home_assistant"
        provider != null -> provider.provider
        else -> null
    }
    val adminUsername = when {
        build.haAddon -> "ha_admin"
        provider != null -> "oauth_${provider.provider}_user"
        else -> local?.username?.trim()?.ifEmpty { null } ?: "admin"
    }
    val hosted = agent.wantsAssistant == true && llm.mode == LlmMode.HOSTED && provider != null
    val providerId = canonicalProviderId(llm.provider)
    return CompleteSetupRequest(
        llm_provider = if (hosted) "other" else providerId,
        llm_api_key = when {
            hosted -> provider?.idToken ?: ""
            providerId == LOCAL_OLLAMA_PROVIDER_ID -> "local"
            // A server of the person's own takes no key; nor does a provider nobody gave an address for.
            llm.keyless || llm.address == null -> ""
            else -> llm.apiKey
        },
        llm_base_url = if (hosted) CIRISConfig.CIRIS_LLM_PROXY_URL else keptAddress(llm.provider, llm.baseUrl),
        llm_model = if (hosted) "default" else llm.model.takeIf { it.isNotEmpty() },
        backup_llm_api_key = if (hosted) provider?.idToken else null,
        backup_llm_base_url = if (hosted) CIRISConfig.CIRIS_LLM_PROXY_URL_EU else null,
        backup_llm_model = if (hosted) "default" else null,
        template_id = agent.templateId,
        enabled_adapters = enabledAdapters,
        adapter_config = adapterConfig,
        agent_port = 8080,
        system_admin_password = adminPassword,
        admin_username = adminUsername,
        // A provider or host sign-in has no password; the agent generates one it never uses.
        admin_password = if (oauthProvider != null) null else local?.password,
        oauth_provider = oauthProvider,
        oauth_external_id = provider?.subject,
        oauth_email = provider?.email,
        preferred_language = agent.preferredLanguage,
        location_country = place?.country,
        location_region = place?.region,
        location_city = place?.city,
        location_latitude = place?.latitude,
        location_longitude = place?.longitude,
        timezone = place?.timezone,
        trace_analyze = changes.traces.scored,
        run_without_ai = agent.runWithoutAi,
        signing_key_provisioned = false,
    )
}

/** The system-admin password the agent requires and nobody types: 32 random characters. */
fun generateAdminPassword(): String {
    val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789!@#\$%^&*"
    return (1..32).map { chars.random() }.joinToString("")
}
