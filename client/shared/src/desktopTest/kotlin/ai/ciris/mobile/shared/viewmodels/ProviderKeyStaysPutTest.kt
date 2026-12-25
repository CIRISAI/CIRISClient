package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AgentRateGovernor
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.FakeSessionNode
import ai.ciris.mobile.shared.models.SetupOptions
import ai.ciris.mobile.shared.models.ValidateLlmRequest
import ai.ciris.mobile.shared.platform.DebugLogBuffer
import ai.ciris.mobile.shared.platform.EnvFileUpdater
import ai.ciris.mobile.shared.platform.SecureStorage
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.UUID
import java.util.prefs.Preferences
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A KEY GOES TO THE PROVIDER IT WAS GIVEN FOR, AND TO NO OTHER HOST (CIRISClient#744).
 *
 * Every request the app makes about a provider reaches [agent], over the app's own client. It writes down which host the
 * AI assistant would take the key to, told as version 3.1.1 tells it (`setup/llm_validation.py`), and [wrong] compares that
 * with the host each key was typed for. No failure prints a key: a key here says itself what it is for.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProviderKeyStaysPutTest {
    private val dispatcher = StandardTestDispatcher()
    private val made = mutableListOf<ViewModel>()
    private val prefs = Preferences.userRoot().node("ai/ciris/test-provider-key-${UUID.randomUUID()}")
    private val home = File(System.getProperty("java.io.tmpdir"), "ciris-provider-key-${UUID.randomUUID()}")

    private data class Sent(val route: String, val host: String, val key: String?)
    private val sent = mutableListOf<Sent>()
    /** Where each key may go. */
    private val givenFor = mutableMapOf<String, String>()
    private var slow = 0L
    private var config = """{"data":{"llm_provider":"openai","llm_model":"m","llm_base_url":null,"llm_api_key_set":true}}"""

    private val assistantsOwn = mapOf(
        "openrouter" to "openrouter.ai", "groq" to "api.groq.com", "together" to "api.together.xyz", "deepinfra" to "api.deepinfra.com",
    )

    private fun hostOf(address: String) = address.substringAfter("://").substringBefore('/')

    private fun taken(provider: String, address: String?): String = when {
        provider == "anthropic" -> "api.anthropic.com"
        provider == "google" -> "generativelanguage.googleapis.com"
        provider == LOCAL_ON_DEVICE_PROVIDER_ID -> "this device"
        !address.isNullOrEmpty() -> hostOf(address)
        else -> assistantsOwn[provider] ?: "api.openai.com"
    }

    private val agent = FakeSessionNode(dispatcher) { hit ->
        if (hit.path == "/v1/setup/config") return@FakeSessionNode FakeSessionNode.Reply(200, config)
        val body = runCatching { Json.parseToJsonElement(hit.body).jsonObject }.getOrNull()
        fun said(vararg names: String) = names.firstNotNullOfOrNull { body?.get(it)?.jsonPrimitive?.contentOrNull }
        val provider = said("provider", "llm_provider")
        if (provider != null) sent += Sent(hit.path, taken(provider, said("base_url", "llm_base_url")), said("api_key", "llm_api_key"))
        if (slow > 0) delay(slow)
        when (hit.path) {
            "/v1/setup/list-models" -> FakeSessionNode.Reply(200, """{"data":{"source":"live","models":[{"id":"model-of-$provider","display_name":"M"}]}}""")
            "/v1/setup/validate-llm" -> FakeSessionNode.Reply(200, """{"data":{"valid":false,"message":"no","reason":"other"}}""")
            else -> FakeSessionNode.Reply(200, """{"data":{}}""")
        }
    }
    private val api = CIRISApiClient(agent.url, "tok", agent.engine)
    private val validate: suspend (ValidateLlmRequest) -> LlmValidationResult = { api.validateLlmConfiguration(it.provider, it.api_key, it.base_url, it.model) }
    private val list: suspend (ValidateLlmRequest) -> CIRISApiClient.ModelListResult = { api.listModels(it.provider, it.api_key, it.base_url) }

    @BeforeTest fun arm() { Dispatchers.setMain(dispatcher); home.mkdirs() }

    // lint: test-scheduler-main -- stopViewModels runs before Main is reset; a cancelled request's resume queues on the test scheduler and never runs.
    @AfterTest fun disarm() {
        stopViewModels(made)
        runBlocking { AgentRateGovernor.resetForTests() }
        Dispatchers.resetMain()
        runCatching { prefs.removeNode(); prefs.flush() }
        home.deleteRecursively()
    }

    /** What went where it was not to go. "local" stands for "no key". */
    private fun wrong(): Set<String> = sent.filter { !it.key.isNullOrEmpty() && it.key != "local" && givenFor[it.key] != it.host }
        .map { "${it.route}: the key given for ${givenFor[it.key]} went to ${it.host}" }.toSet()

    private fun ownHost(provider: String): String? = CLOUD_PROVIDERS.firstOrNull { it.id == provider }?.let { hostOf(it.baseUrl) }

    // ── Setup ────────────────────────────────────────────────────────────────

    private fun wizard(): SetupViewModel = SetupViewModel(
        FakeCIRISApiClientForBilling(), hasAgent = true, nodeOverride = RecordingSetupNode(), addDeviceApiOverride = RecordingAddDevice(),
        setupOptionsOverride = RecordingOptions(null as SetupOptions?), deviceStore = { _, _ -> }, nativeProviderSignIn = true,
    ).also {
        made += it
        it.useLocalSignIn()
        it.goTo(WizardStep.AGENT)
        it.edit { c -> c.copy(agent = c.agent.copy(wantsAssistant = true)) }
    }

    private fun SetupViewModel.answer(f: LlmAnswers.() -> LlmAnswers) = edit { it.copy(agent = it.agent.copy(llm = it.agent.llm.f())) }
    private val SetupViewModel.llm get() = state.value.changes.agent.llm
    private val build = SetupBuild(hasAgent = true, signInAlwaysRequired = false, nativeProviderSignIn = true)

    /** The 0.6 s have passed over the answers as they stand, then Test is pressed, then Next. */
    private fun TestScope.settle(vm: SetupViewModel) {
        vm.readProviderModels(list); advanceUntilIdle()
        vm.testLlm(validate, list); advanceUntilIdle()
        vm.nextOnAgent(validate, list); advanceUntilIdle()
        if (vm.state.value.step != WizardStep.AGENT) vm.goTo(WizardStep.AGENT)
    }

    private suspend fun TestScope.finish(vm: SetupViewModel) {
        api.completeSetup(completeSetupRequest(build, vm.state.value.changes, "pw")); advanceUntilIdle()
    }

    /** Pick [provider], with the 0.6 s passing at every stop, and give it a key (and an address where it has none). */
    private suspend fun TestScope.giveKey(vm: SetupViewModel, provider: String, turn: Int) {
        vm.answer { withProvider(provider) }
        settle(vm)
        val host = ownHost(provider) ?: "$provider.example"
        if (!vm.llm.keyless) {
            val key = "for-$host-$turn"
            givenFor[key] = host
            vm.answer { copy(apiKey = key) }
            settle(vm)
        }
        if (ownHost(provider) == null) vm.answer { copy(baseUrl = "https://$host/v1") }
        settle(vm)
        vm.answer { copy(model = "typed-for-$provider") }
        settle(vm)
        finish(vm)
    }

    @Test
    fun inSetupEveryKeyGoesToItsOwnProviderWhateverIsPickedNext() = runTest(dispatcher) {
        val vm = wizard()
        val ids = SETUP_LLM_PROVIDERS.map { it.first }
        var turn = 0
        for (first in ids) for (next in ids - first) {
            vm.answer { LlmAnswers() }
            giveKey(vm, first, turn++)
            vm.answer { withProvider(next) }
            settle(vm)
            finish(vm)
            // And back again, with nothing typed.
            vm.answer { withProvider(first) }
            settle(vm)
            finish(vm)
        }
        assertEquals(emptySet(), wrong())
        for (id in ids.filter { ownHost(it) != null }) for (route in listOf("list-models", "validate-llm", "complete")) {
            assertTrue(sent.any { it.route.endsWith(route) && it.host == ownHost(id) && it.key.orEmpty().startsWith("for-") }, "$id is asked by $route")
        }
        assertTrue(DebugLogBuffer.entries.value.none { givenFor.keys.any { k -> k in it.message } }, "a key is in the app's log")
    }

    @Test
    fun inSetupAnotherProviderStartsEmpty() {
        val typed = LlmAnswers().withProvider("other").copy(apiKey = "k", baseUrl = "https://typed.example/v1", model = "m")
        for ((id, _) in SETUP_LLM_PROVIDERS.filter { it.first != "other" }) {
            val picked = typed.withProvider(id)
            assertEquals("", picked.apiKey, id)
            assertEquals(if (id == "local") LOCAL_OLLAMA_BASE_URL else "", picked.baseUrl, id)
            assertEquals(if (id == "local") LOCAL_OLLAMA_DEFAULT_MODEL else "", picked.model, id)
        }
        assertEquals(typed, typed.withProvider("other"), "the one that is picked already keeps what was typed for it")
    }

    /** An address is typed letter by letter, and "https://api.example.co" is somebody else's. */
    @Test
    fun inSetupNoKeyGoesToAnAddressThatIsHalfTyped() = runTest(dispatcher) {
        val vm = wizard()
        givenFor["k"] = "api.example.com"
        vm.answer { withProvider("other").copy(apiKey = "k") }
        for (typed in listOf("", "https://api.example.co", "https://api.example.com", "https://api.example.com/v1")) {
            vm.answer { copy(baseUrl = typed) }
            vm.readProviderModels(list); advanceUntilIdle()
        }
        assertEquals(emptySet(), wrong())
        vm.testLlm(validate, list); advanceUntilIdle()
        assertEquals("model-of-other", vm.llm.model, "Test brings the models of the finished address")
        assertEquals(emptySet(), wrong())
    }

    @Test
    fun inSetupAnAnswerThatWasUnderWayLeavesNothingWithTheNextProvider() = runTest(dispatcher) {
        val vm = wizard()
        givenFor["k"] = "api.openai.com"
        slow = 5_000
        vm.answer { withProvider("openai").copy(apiKey = "k") }
        vm.readProviderModels(list); runCurrent()
        assertEquals(1, sent.size, "the list is being asked for")
        vm.answer { withProvider("groq") }
        advanceUntilIdle()
        assertEquals(LlmAnswers(mode = LlmMode.OWN, provider = "groq"), vm.llm)
        assertEquals(ReadStatus.IDLE, vm.state.value.reads.llmModelsRead)
        assertEquals(1, sent.size)
    }

    /** A server of the person's own needs an address as well: with none the AI assistant asks OpenAI. */
    @Test
    fun inSetupNothingIsAskedWhileNobodySaidWhere() = runTest(dispatcher) {
        for (id in listOf("other", "azure", "openai_compatible", "local_inference", "local")) {
            val vm = wizard()
            vm.answer { withProvider(id).copy(apiKey = "k", baseUrl = "", model = "m") }
            assertEquals(listOf(SetupAnswer.LLM_BASE_URL), vm.state.value.missing, id)
            settle(vm)
            assertEquals(WizardStep.AGENT, vm.state.value.step, id)
            assertTrue(vm.state.value.markMissing, "$id: the address field says what is missing")
        }
        assertEquals(emptyList(), sent.toList())
    }

    @Test
    fun withoutAnAssistantNoKeyIsHandedOver() {
        val typed = SetupChanges(agent = AgentAnswers(wantsAssistant = false, llm = LlmAnswers().withProvider("openai").copy(apiKey = "k")))
        assertEquals("", completeSetupRequest(build, typed, "pw").llm_api_key)
    }

    // ── The client's own calls ───────────────────────────────────────────────

    @Test
    fun aCallWithoutAnAddressIsNotMadeAndOneForAKnownProviderNamesIt() = runTest(dispatcher) {
        for (id in listOf("other", "azure", "openai_compatible", "a-new-one")) {
            assertEquals(false, api.validateLlmConfiguration(id, "k", null, "m").answered, id)
            assertEquals("error", api.listModels(id, "k", " ").source, id)
            assertTrue(api.updateLlmConfig(id, "k", null, "m").isFailure, id)
        }
        assertEquals(emptyList(), sent.toList())
        for (provider in CLOUD_PROVIDERS) {
            givenFor["for-${provider.id}"] = hostOf(provider.baseUrl)
            api.validateLlmConfiguration(provider.id, "for-${provider.id}", null, "m")
            api.listModels(provider.id, "for-${provider.id}", null)
            api.updateLlmConfig(provider.id, "for-${provider.id}", null, "m")
        }
        assertEquals(3 * CLOUD_PROVIDERS.size, sent.size)
        assertEquals(emptySet(), wrong())
    }

    // ── Settings ─────────────────────────────────────────────────────────────

    private fun store() = SecureStorage(home, home) { prefs }

    private fun TestScope.settings(): SettingsViewModel =
        SettingsViewModel(store(), api, EnvFileUpdater(home)).also { made += it; it.refresh(); advanceUntilIdle() }

    @Test
    fun inSettingsEveryKeyGoesToItsOwnProviderWhateverIsPickedNext() = runTest(dispatcher) {
        store().saveApiKey("groq", "stored-for-groq")
        givenFor["stored-for-groq"] = "api.groq.com"
        val vm = settings()
        var turn = 0
        val ids = vm.availableProviders.map { it.first }.filter { it != LOCAL_ON_DEVICE_PROVIDER_ID }
        for (first in ids) for (next in ids - first) {
            vm.onProviderChanged(first); advanceUntilIdle()
            val host = ownHost(first) ?: "$first.example"
            if (ownHost(first) == null) vm.onBaseUrlChanged("https://$host/v1")
            val key = "for-$host-${turn++}"
            givenFor[key] = host
            vm.onApiKeyChanged(key)
            vm.onProviderChanged(next)
            advanceUntilIdle()
            assertEquals(if (next == "groq") "stored-for-groq" else "", vm.apiKey.value.takeIf { it != key } ?: "the key given for $first", "$first, then $next")
            assertTrue("$first.example" !in vm.llmBaseUrl.value, "$first, then $next: the address stayed")
        }
        assertEquals(emptySet(), wrong())
        assertTrue(sent.any { it.host == "api.groq.com" && it.key == "stored-for-groq" }, "a stored key brings its provider's models")
    }

    /** What an app before 0.8 may have stored: the key of the provider before, under the next one's name. */
    @Test
    fun aKeyThatIsStoredForTwoProvidersIsSentToNeither() = runTest(dispatcher) {
        store().saveApiKey("mistral", "somebody's")
        store().saveApiKey("cohere", "somebody's")
        val vm = settings()
        vm.onProviderChanged("mistral"); advanceUntilIdle()
        assertEquals("", vm.apiKey.value)
        assertEquals(emptyList(), sent.toList())
    }

    /** On a computer one line of .env holds the key of whichever provider the assistant is set to. */
    @Test
    fun theKeyLineOfEnvIsReadForTheProviderItIsSetToOnly() = runTest(dispatcher) {
        val env = File(home, ".env")
        val lines = "OPENAI_API_KEY=\"sk-router\"\nOPENAI_API_BASE=\"https://openrouter.ai/api/v1\"\nLLM_PROVIDER=\"openrouter\""
        env.writeText(lines)
        val store = store()
        assertEquals("sk-router", store.getApiKey("openrouter").getOrThrow())
        for (id in listOf("openai", "mistral", "other", "google", "anthropic")) assertEquals(null, store.getApiKey(id).getOrThrow(), id)
        store.saveApiKey("mistral", "sk-mistral")
        assertEquals(lines, env.readText(), "a key put beside another provider's address goes there")
        assertEquals("sk-mistral", store.getApiKey("mistral").getOrThrow())
        env.writeText("OPENAI_API_KEY=\"sk-plain\"")
        assertEquals("sk-plain", store.getApiKey("openai").getOrThrow(), "setup names no provider for OpenAI")
        assertEquals(null, store.getApiKey("groq").getOrThrow())
    }

    @Test
    fun aStoredKeyStaysWithTheAddressItWasStoredWith() = runTest(dispatcher) {
        config = """{"data":{"llm_provider":"other","llm_model":"m","llm_base_url":"https://first.example/v1","llm_api_key_set":true}}"""
        store().saveApiKey("other", "stored")
        val vm = settings()
        assertEquals("stored", vm.apiKey.value)
        vm.onBaseUrlChanged("https://second.example/v1")
        assertEquals("", vm.apiKey.value)
        vm.onApiKeyChanged("typed")
        vm.onBaseUrlChanged("https://second.example/v2")
        assertEquals("typed", vm.apiKey.value, "a key the person typed for the address they are typing")
    }

    @Test
    fun whatIsSavedIsWhatStoodThereAtThePress() = runTest(dispatcher) {
        givenFor["k"] = "api.mistral.ai"
        val vm = settings()
        vm.onProviderChanged("mistral"); advanceUntilIdle()
        vm.onApiKeyChanged("k")
        slow = 5_000
        vm.saveSettings(); runCurrent()
        vm.onProviderChanged("cohere")
        advanceUntilIdle()
        assertEquals("k", store().getApiKey("mistral").getOrThrow())
        assertEquals(null, store().getApiKey("cohere").getOrThrow())
        assertEquals(listOf(Sent("/v1/setup/llm", "api.mistral.ai", "k")), sent.toList())
        // A server without a key takes the place of the one there was: left out, the assistant would keep that key for it.
        vm.onProviderChanged("local"); advanceUntilIdle()
        sent.clear()
        vm.saveSettings(); advanceUntilIdle()
        assertEquals("local", sent.single().key)
    }
}
