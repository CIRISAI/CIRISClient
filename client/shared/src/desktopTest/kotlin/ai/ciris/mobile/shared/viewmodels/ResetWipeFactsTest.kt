package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.LensIdentifierData
import ai.ciris.mobile.shared.api.ResetAccountResult
import ai.ciris.mobile.shared.api.WipeSigningKeyResult
import ai.ciris.mobile.shared.models.capability.Capability
import ai.ciris.mobile.shared.platform.EnvFileUpdater
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.AssistantFilesSaid
import ai.ciris.mobile.shared.ui.screens.assistantFilesSaid
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * RESET AND WIPE SAY ONLY WHAT IS DONE (CSD-039). A node before 0.7.6 leaves the AI assistant's files in its home on
 * a reset (the AI provider key and the choices in `.env`, and `logs/`); a node that lists
 * `node:reset-clears-assistant-files` removes them. So with an AI assistant the confirm says they go only with the
 * word, and without it says they stay; node-only is unchanged. After the answer, the paths in `data.not_removed` are
 * said as "these stayed" before the restart takes the screen away.
 */
class ResetWipeFactsTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val made = mutableListOf<androidx.lifecycle.ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    @Test
    fun theFeatureWordIsTheNodes() {
        assertEquals("node:reset-clears-assistant-files", Capability.NODE_RESET_CLEARS_ASSISTANT_FILES)
    }

    @Test
    fun whatTheConfirmSaysOfTheAssistantsFiles() {
        assertEquals(AssistantFilesSaid(), assistantFilesSaid(hasAgent = false, clears = false), "node-only: no change")
        assertEquals(AssistantFilesSaid(), assistantFilesSaid(hasAgent = false, clears = true), "node-only: no change")
        assertEquals(AssistantFilesSaid(removed = "mobile.data_assistant_files_removed"), assistantFilesSaid(hasAgent = true, clears = true))
        val without = assistantFilesSaid(hasAgent = true, clears = false)
        assertEquals(AssistantFilesSaid(stays = "mobile.data_assistant_files_stay"), without)
        assertNull(without.removed, "never promised without the word")

        val en = FirstRunKit.english
        assertTrue(en.getString("mobile.data_assistant_files_removed").contains("provider key"))
        assertTrue(en.getString("mobile.data_assistant_files_stay").contains("stay on this device"))
        assertFalse(en.getString("mobile.data_wipe_key_deletes_device").contains(".env"), "the device-only line names no .env")
    }

    private fun vm(
        reset: suspend () -> ResetAccountResult = { ResetAccountResult(true, "done", true) },
        wipe: suspend () -> WipeSigningKeyResult = { WipeSigningKeyResult(true, "done", true) },
    ) = DataManagementViewModel(
        CIRISApiClient(baseUrl = "http://127.0.0.1:9"), SecureStorage(), EnvFileUpdater(),
        readLensIdentifier = { LensIdentifierData("abcdef0123456789", "a", false, null, null, 0, null) },
        readAccordSettings = { throw RuntimeException("no accord") },
        readNodeKeyId = { "k-1" },
        callWipeSigningKey = wipe,
        callResetAccount = reset,
        readSetupRequired = { true },
    ).also { made += it }

    @Test
    fun aResetThatLeftFilesSaysSoBeforeTheRestart() {
        val v = vm(reset = { ResetAccountResult(true, "reset; 2 paths could not be removed", true, notRemoved = listOf(".env", "logs/agent.log")) })
        v.factoryReset()
        val left = assertNotNull(v.leftover.value, "what stayed is said")
        assertEquals(listOf(".env", "logs/agent.log"), left.paths)
        assertEquals("reset; 2 paths could not be removed", left.detail, "the message is detail, drawn as sent")
        assertFalse(v.resetSuccess.value, "the restart waits for the person")
        v.continueAfterLeftover()
        assertNull(v.leftover.value)
        assertTrue(v.resetSuccess.value, "Continue goes on to the restart")
    }

    @Test
    fun aWipeThatLeftFilesSaysSoToo() {
        val v = vm(wipe = { WipeSigningKeyResult(true, "wiped", true, notRemoved = listOf("secrets/")) })
        v.wipeSigningKey()
        assertEquals(listOf("secrets/"), v.leftover.value?.paths)
        assertEquals(UnknownActKind.WIPE_KEY, v.leftover.value?.kind)
        assertFalse(v.wipeSigningKeySuccess.value)
        v.continueAfterLeftover()
        assertTrue(v.wipeSigningKeySuccess.value)
    }

    @Test
    fun aResetThatRemovedEverythingOrSaidNothingRestartsAsBefore() {
        val v = vm()
        v.factoryReset()
        assertNull(v.leftover.value)
        assertTrue(v.resetSuccess.value)
    }

    @Test
    fun theAnswersNotRemovedIsRead() = runBlocking {
        var answer = """{"data":{"success":true,"message":"Reset; 1 path could not be removed.","signing_key_preserved":true,"not_removed":[".env"]}}"""
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                val b = answer.toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(200, b.size.toLong())
                ex.responseBody.use { it.write(b) }
            }
            start()
        }
        try {
            val c = CIRISApiClient("http://127.0.0.1:${server.address.port}", "sess:test")
            val r = c.resetAccount()
            assertTrue(r.success)
            assertEquals(listOf(".env"), r.notRemoved)
            assertEquals("Reset; 1 path could not be removed.", r.message)
            answer = """{"data":{"success":true,"message":"Wiped.","wallet_access_destroyed":true,"not_removed":[]}}"""
            assertEquals(emptyList(), c.wipeSigningKey().notRemoved)
            answer = """{"data":{"success":true,"message":"Reset."}}"""
            assertEquals(emptyList(), c.resetAccount().notRemoved, "a node before 0.7.6 sends no member")
        } finally {
            server.stop(0)
        }
    }
}
