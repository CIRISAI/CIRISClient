package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.models.capability.Capability
import ai.ciris.mobile.shared.models.capability.NodeCapabilities
import ai.ciris.mobile.shared.platform.NodeRoutes
import ai.ciris.mobile.shared.platform.NodeRoutes.Gate
import ai.ciris.mobile.shared.viewmodels.DevicePagesWire
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What a device answers to `GET /v1/federation/conformance`, word for word. */
internal object Declares {
    const val ROUTE = "GET /v1/federation/conformance"

    /** ciris-server 0.5.255, the last of the 0.5 line, as it answered on a scratch home on 2026-12-24. */
    const val OLD = """{"profiles":["CCP","CCC","CCS"],"build_profiles":["CCP","CCC","CCS"],"ceg_wire_version":"1.0.0-rc2",""" +
        """"wire_vocabulary_sha256":"e0ffb58b0f15938c186f6a4eaa0fbf7393a8a10b9d18378e56b658c25f85a2b6","declared_by_config":false,""" +
        """"capabilities":[],"features":["chat:call","chat:call:ring"]}"""

    /** The members of 0.5.108, the first with this route: neither `capabilities` (0.5.193) nor `features` (0.5.246). */
    const val OLDEST = """{"profiles":["CCP","CCC","CCS"],"build_profiles":["CCP","CCC","CCS"],"ceg_wire_version":"1.0.0-rc2",""" +
        """"wire_vocabulary_sha256":"e0ffb58b0f15938c186f6a4eaa0fbf7393a8a10b9d18378e56b658c25f85a2b6","declared_by_config":false}"""

    /** ciris-server 0.7.8 with no AI assistant beside it, as it answered on a scratch home. */
    const val TODAY = """{"profiles":["CCP","CCC","CCS"],"build_profiles":["CCP","CCC","CCS"],"ceg_wire_version":"1.0.0-rc2",""" +
        """"wire_vocabulary_sha256":"c6bd6aa44111b226a6f204801b1afaa7153fb43296652c1f7cbc23228ac9346c","declared_by_config":false,""" +
        """"capabilities":[],"features":["chat:call","chat:call:ring","chat:call:devices","node:reset-clears-assistant-files",""" +
        """"node:reset-ends-ownership","accord:waiting","accord:history","accord:canonical:later-root","contacts:connect-request",""" +
        """"contacts:remove-ends-contact","chat:one-per-person","chat:find","contacts:source"],"edition":2}"""

    /** The same with an AI assistant folded in: it forwards the assistant's routes. */
    val TODAY_WITH_ASSISTANT = TODAY.replace(""""features":[""", """"features":["${Capability.NODE_FORWARDS_AGENT_ROUTES}",""")

    /** A number this app does not know. */
    val LATER = TODAY_WITH_ASSISTANT.replace(""""edition":2""", """"edition":3""")
}

/**
 * **Which answer of a device closes the app, and which never does**: the real client against a real socket, and the gate on
 * what came back. A device of the 0.5 line is told by one thing, an answer that was read and names no `edition`.
 */
class NodeTooOldWireTest {
    private val device = DevicePagesWire()

    @AfterTest
    fun close() = device.close()

    private fun read(status: Int, body: String): NodeCapabilities {
        device.answers[Declares.ROUTE] = status to body
        return runBlocking { device.client().getNodeCapabilities(device.url) }
    }

    /** The gate on an install without an AI assistant, and on one with it. */
    private fun gates(caps: NodeCapabilities): List<Gate> = listOf(false, true).map { NodeRoutes.gate(assistantInstalled = it, caps) }

    @Test
    fun aDeviceOfThe05LineIsTurnedAwayWithAndWithoutAnAssistant() {
        for (body in listOf(Declares.OLD, Declares.OLDEST)) {
            assertEquals(listOf(Gate.NODE_TOO_OLD, Gate.NODE_TOO_OLD), gates(read(200, body)), body)
        }
    }

    @Test
    fun oneOfTodayAndOneOfAnEditionThisAppDoesNotKnowAreLetIn() {
        assertEquals(listOf(Gate.OPEN, Gate.OPEN), gates(read(200, Declares.TODAY_WITH_ASSISTANT)))
        assertEquals(listOf(Gate.OPEN, Gate.OPEN), gates(read(200, Declares.LATER)), "a number this app doesn't know is not an old one")
        // An assistant's routes have to be forwarded, as before.
        assertEquals(listOf(Gate.OPEN, Gate.NODE_TOO_OLD), gates(read(200, Declares.TODAY)))
    }

    @Test
    fun whatIsNoAnswerNeverSaysTooOld() {
        val noAnswers = mapOf(
            "a 404" to (404 to """{"detail":"Not Found"}"""),
            "a bare 404" to (404 to ""),
            "a 500" to (500 to """{"detail":"boom"}"""),
            "a 500 with an old one's words" to (500 to Declares.OLD),
            "a page" to (200 to "<!doctype html><html><body>Sign in to the network</body></html>"),
            "no body" to (200 to ""),
        )
        for ((what, answer) in noAnswers) {
            assertEquals(listOf(Gate.OPEN, Gate.NOT_READ), gates(read(answer.first, answer.second)), what)
        }
        val gone = DevicePagesWire().run { url.also { close() } }
        val caps = runBlocking { device.client().getNodeCapabilities(gone) }
        assertEquals(listOf(Gate.OPEN, Gate.NOT_READ), gates(caps), "nobody listens there")
    }

    /** One who is in stays in: a second read that fails says nothing, and an old device doesn't become a new one by it. */
    @Test
    fun aLaterReadThatFailsChangesNoVerdict() {
        val today = read(200, Declares.TODAY_WITH_ASSISTANT)
        val old = read(200, Declares.OLD)
        for ((status, body) in listOf(500 to "", 404 to """{"detail":"Not Found"}""", 200 to "no JSON")) {
            val failed = read(status, body)
            assertTrue(Gate.NODE_TOO_OLD !in gates(knownAfter(failed, before = today)), "$status $body")
            assertEquals(listOf(Gate.NODE_TOO_OLD, Gate.NODE_TOO_OLD), gates(knownAfter(failed, before = old)), "$status $body")
        }
        assertEquals(listOf(Gate.OPEN, Gate.OPEN), gates(knownAfter(today, before = old)), "updated, it is let in")
    }

    @Test
    fun theLogNamesWhichOfTheTwoItWas() {
        assertEquals("names no `edition`, so it is a node of the 0.5 line", NodeRoutes.refusal(read(200, Declares.OLD)))
        assertEquals("does not name node:forwards-agent-routes on an install with an AI assistant", NodeRoutes.refusal(read(200, Declares.TODAY)))
    }
}
