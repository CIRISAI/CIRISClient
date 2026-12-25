package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AgentRateGovernor
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.FakeSessionNode
import ai.ciris.mobile.shared.models.CompleteSetupRequest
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
        // Told of a limit, the app holds back what it asks of any server on this computer, in later tests too.
        runBlocking { AgentRateGovernor.resetForTests() }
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

    /** The first fifty characters of every message to the AI assistant and the first hundred of its reply stood in the log, a file people send to others. */
    @Test
    fun whatIsSaidToTheAssistantStaysOutOfTheLog() = runBlocking {
        val said = "lump-${UUID.randomUUID()} what should I ask the doctor"
        val reply = "ask-${UUID.randomUUID()} how long it has been there"
        val node = FakeSessionNode(Dispatchers.Default) {
            FakeSessionNode.Reply(200, """{"data":{"message_id":"m1","response":"$reply","state":"WORK","processing_time_ms":5}}""")
        }
        val answer = CIRISApiClient(node.url, "session-a", node.engine).sendMessage(said, "api_1", null, null)
        assertEquals(reply, answer.response, "the page gets the reply")
        assertTrue(node.answered.any { said in it.hit.body }, "the assistant gets the message")
        assertEquals(emptyList(), loggedWith(said.take(20), reply.take(20)))
    }

    /** The AI assistant refuses a form by sending it back whole (`input`): the log and the page name the field, not what was typed into it. */
    @Test
    fun aRefusedSetupFormIsNamedByItsFields() = runBlocking {
        val password = "hunter2-${UUID.randomUUID()}"
        val key = "sk-${UUID.randomUUID()}"
        val node = FakeSessionNode(Dispatchers.Default) {
            FakeSessionNode.Reply(
                422,
                """{"detail":[{"type":"string_too_short","loc":["body","admin_password"],"msg":"String should have at least 90 characters",""" +
                    """"input":{"admin_password":"$password","llm_api_key":"$key"}}]}""",
            )
        }
        val result = CIRISApiClient(node.url, null, node.engine).completeSetup(
            CompleteSetupRequest(
                llm_provider = "openai", llm_api_key = key, template_id = "default", enabled_adapters = listOf("api"),
                system_admin_password = password, admin_username = "bo", admin_password = password,
            ),
        )
        assertEquals(false, result.success)
        assertTrue("body.admin_password: string_too_short" in result.error.orEmpty(), "the field is named: ${result.error}")
        assertTrue(password !in result.error.orEmpty() && key !in result.error.orEmpty(), "typed into the page's error")
        assertEquals(emptyList(), loggedWith(password, key))
        assertTrue(DebugLogBuffer.entries.value.any { "body.admin_password: string_too_short" in it.message }, "the log says which field")
    }

    private fun loggedWith(vararg typed: String): List<String> =
        DebugLogBuffer.entries.value.filter { e -> typed.any { it in e.message } }.map { it.message.take(80) }
}
