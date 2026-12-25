package ai.ciris.mobile.shared.viewmodels

/** A provider the AI settings page adds with a key: its id for the AI assistant, its name, and where it is asked. */
data class CloudProvider(val id: String, val name: String, val baseUrl: String)

/**
 * The providers the cloud form offers (CSD-021 `cloud_type`), each with its own address.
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
