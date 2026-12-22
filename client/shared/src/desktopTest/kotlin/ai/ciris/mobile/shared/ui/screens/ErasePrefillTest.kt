package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.LensIdentifierData
import ai.ciris.mobile.shared.models.DeletionProof
import ai.ciris.mobile.shared.models.DeletionSigningKey
import ai.ciris.mobile.shared.models.DeletionVerification
import ai.ciris.mobile.shared.models.TraceErasureResult
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.DataErasureBackend
import ai.ciris.mobile.shared.viewmodels.DataErasureController
import ai.ciris.mobile.shared.viewmodels.ErasePrefill
import ai.ciris.mobile.shared.viewmodels.erasePrefill
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * THE ERASE FIELD HOLDS THE AI ASSISTANT'S ID ONLY FROM ITS OWN RECORD (CSD-039, `lens-identifier-from-this-device`).
 *
 * A node before 0.7.6 answers `GET /v1/my-data/lens-identifier` itself with this device's record, and the screen
 * pre-filled that id as the AI assistant's: an erase would go out for the wrong id and the AI assistant's traces would
 * stay. The AI assistant's record carries `federation_consents`; the device's never does. With an AI assistant and a
 * record without it, nothing is pre-filled, the screen says the id could not be read, and the device's id is never sent.
 */
class ErasePrefillTest {

    private fun record(id: String, assistants: Boolean) = LensIdentifierData(
        agentIdHash = id, agentId = "x", consentGiven = assistants, consentTimestamp = null, traceLevel = null,
        tracesSent = 0, endpointUrl = null, captureOnAgent = if (assistants) true else null,
        federationConsentsPresent = assistants,
    )

    private class Backend : DataErasureBackend {
        val erased = mutableListOf<String>()
        override suspend fun eraseAgentTraces(agentIdHash: String, reason: String): TraceErasureResult {
            erased += agentIdHash
            return TraceErasureResult(erased = true, agentIdHash = agentIdHash, traceEvents = 1, erasedAt = "now")
        }
        override suspend fun deletionSigningKey() = DeletionSigningKey("k", "/k.pub", "Ed25519")
        override suspend fun deletionPublicKey(keyId: String) = "AAAA"
        override suspend fun verifyDeletionProof(proof: DeletionProof) = DeletionVerification(valid = true)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @AfterTest fun stop() = scope.cancel()

    @Test
    fun theAssistantsOwnRecordIsPreFilled() {
        assertEquals(ErasePrefill(id = "agent-hash"), erasePrefill(hasAgent = true, lens = record("agent-hash", assistants = true)))
    }

    @Test
    fun theDevicesRecordWithAnAssistantIsNeverPreFilledAndNeverSent() = runBlocking {
        val p = erasePrefill(hasAgent = true, lens = record("device-hash", assistants = false))
        assertNull(p.id, "nothing pre-filled from this device's record")
        assertTrue(p.assistantIdUnread, "the screen says the AI assistant's id could not be read")
        assertEquals("device-hash", p.refusedId)

        val backend = Backend()
        val c = DataErasureController(backend, scope)
        assertFalse(c.canErase("device-hash", "asked", p.refusedId))
        assertFalse(c.canErase(" device-hash ", "asked", p.refusedId), "spaces do not get it through")
        c.eraseAgentTraces("device-hash", "asked", p.refusedId)
        delay(200)
        assertTrue(backend.erased.isEmpty(), "never sent: ${backend.erased}")

        // An id the person types is sent.
        assertTrue(c.canErase("typed-hash", "asked", p.refusedId))
        c.eraseAgentTraces("typed-hash", "asked", p.refusedId)
        delay(500)
        assertEquals(listOf("typed-hash"), backend.erased)
    }

    @Test
    fun nodeOnlyPreFillsNothingAndSaysNothing() {
        assertEquals(ErasePrefill(), erasePrefill(hasAgent = false, lens = record("device-hash", assistants = false)))
        assertEquals(ErasePrefill(), erasePrefill(hasAgent = true, lens = null), "not read yet: nothing said")
    }

    @Test
    fun theScreenSaysTheIdCouldNotBeReadAndLeavesTheFieldEmpty() {
        FirstRunKit.arm()
        try {
            val c = DataErasureController(Backend(), scope)
            val p = erasePrefill(hasAgent = true, lens = record("device-hash", assistants = false))
            FirstRunKit.Scene(600, 900, 1f) {
                FirstRunKit.Themed { androidx.compose.foundation.layout.Column { NodeTraceErasureSection(controller = c, prefill = p) } }
            }.use { scene ->
                scene.frames(5)
                val said = FirstRunKit.registered["txt_erase_agent_id_unread"]?.text
                assertEquals(FirstRunKit.english.getString("mobile.data_erase_agent_id_unread"), said)
                assertTrue(said!!.startsWith("The AI assistant's id could not be read from this device"), said)
            }
            val q = erasePrefill(hasAgent = true, lens = record("agent-hash", assistants = true))
            FirstRunKit.Scene(600, 900, 1f) {
                FirstRunKit.Themed { androidx.compose.foundation.layout.Column { NodeTraceErasureSection(controller = c, prefill = q) } }
            }.use { scene ->
                scene.frames(5)
                assertFalse("txt_erase_agent_id_unread" in FirstRunKit.registered, "the AI assistant's own record: nothing to say")
            }
        } finally {
            FirstRunKit.disarm()
        }
    }
}
