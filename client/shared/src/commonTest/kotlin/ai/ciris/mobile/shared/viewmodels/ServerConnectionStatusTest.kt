package ai.ciris.mobile.shared.viewmodels

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** CSD-084: a refused connection is not a deliberate disconnect, rows are addressable, and what is typed is an address or none. */
class ServerConnectionStatusTest {

    @Test
    fun anErrorDoesNotReadAsADisconnect() {
        assertNotEquals(
            serverStatusKey(ConnectionStatus.DISCONNECTED),
            serverStatusKey(ConnectionStatus.ERROR),
        )
    }

    @Test
    fun eachRecentRowHasItsOwnTag() {
        assertEquals("http_192_168_50_8_8080", recentConnectionTagSuffix("http://192.168.50.8:8080"))
        assertNotEquals(
            recentConnectionTagSuffix("http://127.0.0.1:8080"),
            recentConnectionTagSuffix("http://127.0.0.1:4243"),
        )
    }

    /** The app asks the node: an address on the AI assistant's port, typed or left out, names the node beside it. */
    @Test
    fun whatIsTypedBecomesTheAddressTheAppAsks() {
        val asked = mapOf(
            "192.168.50.8" to "http://192.168.50.8:4243",
            "  http://192.168.50.8:8080/ " to "http://192.168.50.8:4243",
            "192.168.50.8:4300" to "http://192.168.50.8:4300",
            "HTTPS://node.example" to "https://node.example:443",
            "https://node.example:4243/" to "https://node.example:4243",
            "[::1]:4243" to "http://[::1]:4243",
            "node.example:9000/ciris" to "http://node.example:9000/ciris",
            "https://node.example:4243/?ticket=abc123" to "https://node.example:4243",
            "node.example:9000/ciris#setup=abc123" to "http://node.example:9000/ciris",
        )
        for ((typed, address) in asked) assertEquals(address, addressOf(typed), typed)
    }

    @Test
    fun whatIsNoAddressIsNone() {
        val typed = listOf(
            "", "   ", "my phone", "ftp://node.example", "http://", "http:///", ":4243", "node.example:", "node.example:port",
            "node.example:0", "node.example:70000", "[::1", "[]:4243", "node.example:4243:1",
            "someone@node.example", "http://someone:word@node.example:4243",
        )
        for (t in typed) assertNull(addressOf(t), "\"$t\"")
    }

    @Test
    fun theTwoNamesOfThisDeviceAreOneAddress() {
        assertTrue(sameAddress("http://localhost:4243", "http://127.0.0.1:4243/"))
        assertTrue(sameAddress("http://Node.example:4243", "http://node.example:4243"))
        assertFalse(sameAddress("http://127.0.0.1:4243", "http://127.0.0.1:4300"))
        assertFalse(sameAddress("http://127.0.0.1:4243", "http://192.168.50.8:4243"))
    }
}
