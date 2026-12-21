package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.platform.nodeKeyOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A SESSION STAYS WITH THE NODE THAT ISSUED IT (CSD-084, the review of 2026-12-21).
 *
 * Connect on Server Connection moved the client's base and kept its session, so the first read after Connect (the
 * health poll) carried the old node's session to the typed, possibly mistyped, address, and every read after it did
 * too. A move the person makes by hand now pins the session to its node: it is kept, not sent elsewhere, and sent
 * again once the client is back. Whether such a move should END the session is the card's open question 2; nothing
 * here ends it.
 */
class SessionStaysWithItsNodeTest {

    @Test
    fun aNodeIsItsSchemeHostAndPortAndThisMachineIsOneNode() {
        assertEquals("loopback", nodeKeyOf("http://127.0.0.1:4243"))
        assertEquals("loopback", nodeKeyOf("http://localhost:8080/v1/system/health"))
        assertEquals("loopback", nodeKeyOf("http://[::1]:4243"))
        assertEquals("https://node.example:443", nodeKeyOf("https://Node.Example/v1/x"))
        assertEquals("https://node.example:443", nodeKeyOf("https://node.example:443"))
        assertEquals("http://node.example:80", nodeKeyOf("http://node.example"))
        assertEquals("http://node.example:4243", nodeKeyOf("http://node.example:4243?x=1"))
        // Over http and over https, one host is two nodes: a session made over one is not sent over the other.
        assertTrue(nodeKeyOf("http://node.example") != nodeKeyOf("https://node.example"))
        // The host follows any user-info: `localhost` before an `@` does not make a remote address this machine.
        assertEquals("http://remote.example:4243", nodeKeyOf("http://localhost:x@remote.example:4243"))
    }

    @Test
    fun aSessionIsNotHandedToANodeThePersonMovesTo() {
        val c = CIRISApiClient("http://127.0.0.1:4243")
        c.setAccessToken("session-of-this-machine")
        assertEquals("session-of-this-machine", c.sessionToSend())

        c.keepSessionWithCurrentNode()
        c.updateBaseUrl("https://typed.example")
        assertFalse(c.sessionMayGoTo(c.baseUrl), "the typed address is another node")
        assertNull(c.sessionToSend(), "nothing is sent to it")
        assertEquals("session-of-this-machine", c.getAccessToken(), "kept, not ended (open question 2)")

        // A second move keeps the first pin: the session is still this machine's.
        c.keepSessionWithCurrentNode()
        c.updateBaseUrl("https://another.example")
        assertNull(c.sessionToSend())

        // Back on its node, under another loopback name, it is sent again.
        c.updateBaseUrl("http://localhost:4243")
        assertEquals("session-of-this-machine", c.sessionToSend())
    }

    @Test
    fun aNewSessionIsTheCurrentNodes() {
        val c = CIRISApiClient("http://127.0.0.1:4243")
        c.setAccessToken("old")
        c.keepSessionWithCurrentNode()
        c.updateBaseUrl("https://other.example")
        assertNull(c.sessionToSend())
        // The node switcher sets the profile's own session after the move: that one goes to its node.
        c.setAccessToken("other-node-session")
        assertEquals("other-node-session", c.sessionToSend())
        assertTrue(c.sessionMayGoTo("https://other.example/v1/system/health"))
    }

    @Test
    fun aMoveNobodyMadeByHandPinsNothing() {
        // A start's own moves (the stored address restored, this machine's endpoint chosen) are not the person's:
        // nothing is pinned, and the session goes where the client points, as before.
        val c = CIRISApiClient("http://127.0.0.1:4243")
        c.setAccessToken("t")
        c.updateBaseUrl("https://remote.example")
        assertEquals("t", c.sessionToSend())
        // Signing out lets go of a pin with the session.
        c.keepSessionWithCurrentNode()
        c.clearAccessToken()
        c.setAccessToken("u")
        assertEquals("u", c.sessionToSend())
    }
}
