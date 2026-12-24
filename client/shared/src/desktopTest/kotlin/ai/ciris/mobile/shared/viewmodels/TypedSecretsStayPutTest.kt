package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.FakeSessionNode
import ai.ciris.mobile.shared.platform.DebugLogBuffer
import ai.ciris.mobile.shared.platform.EnvFileUpdater
import ai.ciris.mobile.shared.platform.SecureStorage
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.UUID
import java.util.prefs.Preferences
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A key or a password goes where the person sent it and nowhere else: not to a device on opening a page, not into the log. */
@OptIn(ExperimentalCoroutinesApi::class)
class TypedSecretsStayPutTest {
    private val root = Preferences.userRoot().node("ai/ciris/test-typed-secrets-${UUID.randomUUID()}")
    private val home = File(System.getProperty("java.io.tmpdir"), "ciris-typed-secrets-${UUID.randomUUID()}")
    private val made = mutableListOf<ViewModel>()

    @BeforeTest fun arm() { Dispatchers.setMain(Dispatchers.Unconfined); home.mkdirs() }
    @AfterTest fun disarm() {
        stopViewModels(made); Dispatchers.resetMain()
        runCatching { root.removeNode(); root.flush() }
        home.deleteRecursively()
    }

    /** CSD-021, CSD-022: each opening posted the key stored on this device to the assistant of whatever device the app is connected to. */
    @Test
    fun openingSettingsSendsNoStoredKey() = runBlocking {
        File(home, ".env").writeText("OPENAI_API_KEY=\"sk-of-this-computer\"")
        val agent = FakeRateLimitedAgent(Dispatchers.Default, { System.currentTimeMillis() }, initialTokens = 600.0, rate = 600)
        agent.override = { _, path ->
            if (path == "/v1/setup/config") FakeRateLimitedAgent.Reply(
                200, """{"data":{"llm_provider":"openai","llm_model":"gpt-4o","llm_base_url":null,"llm_api_key_set":true}}""",
            ) else null
        }
        val storage = SecureStorage(home, home) { root }
        val vm = SettingsViewModel(storage, CIRISApiClient(agent.url, "tok", agent.engine), EnvFileUpdater(home)).also { made += it }
        vm.refresh()
        withTimeout(10_000) { while (vm.apiKeyMasked.value.isEmpty() || vm.isLoading.value) delay(20) }
        assertEquals("gpt-4o", vm.llmModel.value, "the page shows the model the assistant runs")
        val sent = agent.hits.filter { "list-models" in it.path || "sk-of-this-computer" in it.body }
        assertTrue(sent.isEmpty(), "the stored key left this device: ${sent.map { "${it.method} ${it.path}" }}")
    }

    /** CSD-020: what is typed into an adapter's setup goes to the assistant and not into the app's own log. */
    @Test
    fun theAdapterSetupLogsNoTypedValue() = runBlocking {
        val typed = mapOf("host" to "db.local", "password" to "hunter2-${UUID.randomUUID()}", "api_key" to "sk-${UUID.randomUUID()}")
        val fields = typed.keys.joinToString(",") { """{"name":"$it","label":"$it","type":"string"}""" }
        val step = """"current_step":{"step_id":"connect","step_type":"input","title":"Connect","fields":[$fields]}"""
        val session = """"session_id":"s1","adapter_type":"external_data_sql","status":"active","current_step_index":0,"total_steps":3,$step"""
        val node = FakeSessionNode(Dispatchers.Default) { hit ->
            FakeSessionNode.Reply(200, when {
                hit.path.endsWith("/step") -> """{"data":{"step_id":"connect","success":true,"data":{"password":"${typed["password"]}"}}}"""
                else -> """{"data":{$session}}"""
            })
        }
        val api = CIRISApiClient(node.url, "session-a", node.engine)
        val vm = AdaptersViewModel(api, node.url).also { made += it }
        vm.addAdapter()
        vm.startWizard("external_data_sql")
        withTimeout(10_000) { while (vm.wizard.value?.session == null) delay(20) }
        vm.submitWizardStep(typed)
        withTimeout(10_000) { while (node.answered.none { it.hit.path.endsWith("/step") } || vm.wizard.value?.busy == true) delay(20) }
        runCatching { api.loadAdapterWithConfig("external_data_sql", typed) }
        assertTrue(node.answered.any { typed.getValue("password") in it.hit.body }, "the assistant gets what was typed")
        val logged = DebugLogBuffer.entries.value.filter { e -> typed.getValue("password") in e.message || typed.getValue("api_key") in e.message }
        assertTrue(logged.isEmpty(), "typed into the log: ${logged.map { it.message.take(80) }}")
    }
}
