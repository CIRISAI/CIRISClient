package ai.ciris.mobile.shared.viewmodels

/** A provider with an address of its own, for setup and for the AI settings page: its id for the AI assistant, its name, and where it is asked. */
data class CloudProvider(val id: String, val name: String, val baseUrl: String)

/**
 * The providers that have an address of their own: the cloud form's (CSD-021 `cloud_type`), and setup's (CSD-083 `provider`).
 *
 * The AI assistant knows an address only for OpenRouter, Groq, Together and DeepInfra, and asks api.openai.com for every
 * other id that comes without one (`setup/llm_validation.py`, `_PROVIDER_BASE_URLS`). So the check of a key and Add both
 * send the address from here: a key goes to the provider it belongs to, and to no other. A provider with no fixed address
 * (Azure OpenAI: each customer has their own) can't be offered by a form that asks for none.
 */
val CLOUD_PROVIDERS: List<CloudProvider> = listOf(
    CloudProvider("openai", "OpenAI", "https://api.openai.com/v1"),
    CloudProvider("anthropic", "Anthropic", "https://api.anthropic.com/v1"),
    CloudProvider("google", "Google AI", "https://generativelanguage.googleapis.com/v1beta/openai/"),
    CloudProvider("openrouter", "OpenRouter", "https://openrouter.ai/api/v1"),
    CloudProvider("groq", "Groq", "https://api.groq.com/openai/v1"),
    CloudProvider("together", "Together AI", "https://api.together.xyz/v1"),
    CloudProvider("mistral", "Mistral", "https://api.mistral.ai/v1"),
    CloudProvider("cohere", "Cohere", "https://api.cohere.ai/compatibility/v1"),
    CloudProvider("deepseek", "DeepSeek", "https://api.deepseek.com/v1"),
    // vLLM-backed. The engine already knows this endpoint and sends `chat_template_kwargs.enable_thinking=false` for it
    // (llm_service/service.py); without that, thinking-mode models burn max_tokens before emitting visible output.
    CloudProvider("deepinfra", "DeepInfra", "https://api.deepinfra.com/v1/openai"),
    CloudProvider("xai", "xAI (Grok)", "https://api.x.ai/v1"),
)

/** The address [provider] has of its own, or null for one that is asked where the person says. */
fun ownAddressOf(provider: String): String? =
    if (provider.isBlank()) null else CLOUD_PROVIDERS.firstOrNull { it.id == canonicalProviderId(provider) }?.baseUrl

/**
 * Where [provider] is asked: at its own address if it has one, whatever was [typed]; else at the typed one. Null is
 * "nobody said where", and then no request with a key goes out: the AI assistant would take the key to OpenAI. Every
 * request about a provider gets its address here (CIRISClient#744).
 */
fun providerAddress(provider: String, typed: String?): String? = ownAddressOf(provider)
    ?: LOCAL_ON_DEVICE_BASE_URL.takeIf { canonicalProviderId(provider) == LOCAL_ON_DEVICE_PROVIDER_ID }
    ?: typed?.trim()?.ifEmpty { null }

/**
 * The address the AI assistant is to keep for [provider]. OpenAI's own is left out: the assistant asks there without
 * being told, and with an address beside the key it takes OpenAI for a provider it has no name for.
 */
fun keptAddress(provider: String, typed: String?): String? =
    providerAddress(provider, typed).takeIf { canonicalProviderId(provider) != "openai" }

/** Whether [provider] runs without a key: the model on this device, and a server the person runs. */
fun runsWithoutKey(provider: String): Boolean {
    val p = provider.lowercase()
    return p == "localai" || p == "local" || p == "local_inference" || p == LOCAL_ON_DEVICE_PROVIDER_ID ||
        p.startsWith("mobile local") || p.startsWith("local inference")
}
