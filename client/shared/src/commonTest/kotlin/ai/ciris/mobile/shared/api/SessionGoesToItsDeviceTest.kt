package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.auth.SessionOrigins
import ai.ciris.mobile.shared.auth.deviceAt
import ai.ciris.mobile.shared.models.federation.FederationChannel
import ai.ciris.mobile.shared.platform.nodeKeyOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * EVERY REQUEST CARRIES THE SESSION THE ADDRESSED DEVICE ITSELF ISSUED, AND ANY OTHER CARRIES NONE (CSD-084). Here on every
 * platform, the browser's too, where the first device is the page's own address; `EveryCallsSessionTest` asks it of every
 * function of the client.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionGoesToItsDeviceTest {
    private val first = "https://first.example"
    private val second = "https://second.example"

    private fun TestScope.devices(redirects: (io.ktor.http.Url) -> String? = { null }) = TwoDevices(StandardTestDispatcher(testScheduler), redirects)
    private fun TwoDevices.at(host: String) = carried.filter { it.url.host == host }.map { it.session }.toSet()

    @Test
    fun a_device_is_its_scheme_host_and_port_and_this_one_is_one_device() {
        for (url in listOf("http://127.0.0.1:4243", "http://localhost:8080/v1/x", "http://[::1]:4243", "ws://127.0.0.1:4243/v1/calls")) {
            assertEquals("loopback", deviceAt(url), url)
        }
        assertEquals("https://node.example:443", nodeKeyOf("https://Node.Example/v1/x"))
        assertEquals(deviceAt("https://node.example"), deviceAt("wss://Node.example:443/v1/x?y"))
        assertNotEquals(deviceAt("http://node.example"), deviceAt("https://node.example"), "one host over http is another device")
        assertNotEquals(deviceAt("http://node.example:4243"), deviceAt("http://node.example:4244"))
        // What stands before an `@` is no host, and a name that begins like another is another.
        assertNotEquals("loopback", deviceAt("http://localhost:x@second.example:4243"))
        assertNotEquals(deviceAt(first), deviceAt("https://first.example@second.example"))
        assertNotEquals(deviceAt(first), deviceAt("https://first.example.second.example"))
    }

    @Test
    fun a_session_nobody_knows_the_device_of_goes_nowhere() = runTest {
        assertFalse(SessionOrigins().mayGo("s", first))
        val devices = devices()
        val c = CIRISApiClient(first, null, devices.engine)
        c.setAccessToken("from-somewhere")
        runCatching { c.listCommunities(first) }; runCatching { c.listCommunities(second) }
        assertEquals(setOf<String?>(null), devices.at("first.example") + devices.at("second.example"))
        assertNull(c.sessionToSend())
    }

    @Test
    fun a_sign_in_belongs_to_the_device_that_answered_it() = runTest {
        val devices = devices()
        val c = CIRISApiClient(first, null, devices.engine)
        suspend fun ask() { devices.carried.clear(); for (n in listOf(first, second)) { runCatching { c.listCommunities(n) }; runCatching { c.listContacts(n) } } }

        c.setAccessToken(c.loginToNode("me", "pw", first)); ask()
        assertEquals(setOf<String?>("new-of-first.example"), devices.at("first.example"))
        assertEquals(setOf<String?>(null), devices.at("second.example"))

        // Connected to the second: the pages of the first go on signed in, and the second is handed nothing.
        c.updateBaseUrl(second); ask()
        assertEquals(setOf<String?>("new-of-first.example"), devices.at("first.example"))
        assertEquals(setOf<String?>(null), devices.at("second.example"))
        assertNull(c.sessionToSend())

        // Signed in there too: the first is handed nothing. This is what went wrong.
        c.setAccessToken(c.loginToNode("me", "pw", second)); ask()
        assertEquals(setOf<String?>(null), devices.at("first.example"))
        assertEquals(setOf<String?>("new-of-second.example"), devices.at("second.example"))
        assertTrue(c.sessionMayGoTo("wss://second.example/v1/calls"))

        // Back at the first, the second's session stays where it is.
        c.updateBaseUrl(first)
        assertNull(c.sessionToSend()); assertEquals("new-of-second.example", c.sessionToSend(second))
    }

    @Test
    fun a_sign_in_answered_after_the_app_has_moved_on_is_the_first_devices() = runTest {
        val devices = devices()
        val c = CIRISApiClient(first, null, devices.engine)
        val came = c.nativeAuth("id-token", null, "apple").access_token
        c.updateBaseUrl(second); c.setAccessToken(came)
        assertNull(c.sessionToSend()); assertEquals(deviceAt(first), c.sessionDevice(came))
    }

    @Test
    fun another_device_is_not_asked_about_a_session_and_gets_no_remember_token() = runTest {
        val devices = devices()
        val c = CIRISApiClient(second, null, devices.engine)
        c.setAccessToken("s", from = first)
        assertNull(c.sessionLiveness("s"), "its no would read as the end of the session")
        c.refreshSession("s"); c.issueRememberToken("s"); c.sessionFromRememberToken("rem:1")
        assertTrue(devices.carried.isEmpty(), devices.carried.toString())
        // Signing out there forgets it here, where it was issued.
        c.forgetRememberToken("rem:1", "s", "http://127.0.0.1:4243")
        assertEquals(listOf("127.0.0.1" to null), devices.carried.map { it.url.host to it.session })
        // This device's own node is asked, and the session it answers with is its own.
        c.sessionFromRememberToken("rem:1", "http://127.0.0.1:4243")
        assertEquals("loopback", c.sessionDevice("new-of-127.0.0.1"))
    }

    @Test
    fun a_redirect_is_not_followed() = runTest {
        val devices = devices { if (it.host == "first.example") second + it.encodedPath else null }
        val c = CIRISApiClient(first, "s", devices.engine)
        runCatching { c.listCommunities(first) }; runCatching { c.loginToNode("me", "pw", first) }; runCatching { c.getSystemStatus() }
        assertTrue(devices.at("first.example").isNotEmpty())
        assertTrue(devices.at("second.example").isEmpty(), "neither the session nor the password goes on to where it points")
    }

    /** The two streams that stay open send the session themselves, past the place every other request goes through. */
    @Test
    fun an_open_stream_does_not_follow_a_redirect_either() = runTest {
        val devices = devices { if (it.host == "first.example") second + it.encodedPath else null }
        val c = CIRISApiClient(first, "s", devices.engine)
        ReasoningStreamClient(first, { c.sessionToSend(first) }, c.engine).connect().collect {}
        runCatching { FederationEventStream(c).subscribe(FederationChannel.entries.first()).collect {} }
        assertEquals(2, devices.carried.size, devices.carried.toString())
        assertEquals(setOf<String?>("s"), devices.at("first.example")); assertTrue(devices.at("second.example").isEmpty())
    }

    /** Whether an address is this device is read from its text, and the request goes where the client reads it: they agree. */
    @Test
    fun an_address_that_is_taken_for_this_device_is_this_device() {
        val hosts = listOf("127.0.0.1", "localhost", "LOCALHOST", "[::1]")
        val written = hosts.flatMap { h ->
            listOf(
                "http://$h", "https://$h:1/x", "https://$h@evil.example", "https://$h:80@evil.example/", "https://evil.example@$h",
                "https://evil.example/@$h", "https://evil.example?@$h", "https://evil.example#@$h", "https://evil.example\\@$h", "https://evil.example%2F@$h",
                "https://$h%2f.evil.example", "https://$h.evil.example", "https://evil.example/://$h", "https:/evil.example/://$h", "https:evil.example://$h",
                "https:///evil.example@$h", "https://$h\\.evil.example", "https://$h;evil.example", "https://evil.example:80:$h", "//evil.example://$h", "$h", "https://$h%00.evil.example",
            )
        }
        val wrong = written.filter { ai.ciris.mobile.shared.platform.mayConnect(it) }.mapNotNull { url ->
            val goesTo = runCatching { io.ktor.http.Url(url).host.lowercase() }.getOrNull() ?: return@mapNotNull null
            val here = goesTo in setOf("127.0.0.1", "localhost", "::1", "[::1]")
            if ((ai.ciris.mobile.shared.platform.isLoopbackUrl(url) || deviceAt(url) == "loopback") && !here) "$url goes to $goesTo" else null
        }
        assertEquals(emptyList(), wrong)
    }

    /** An Android phone's purchase goes through a client of its own, which is told the session: without its device it sent none. */
    @Test
    fun a_client_that_is_told_a_session_and_its_device_sends_it_with_a_purchase() = runTest {
        val here = "http://127.0.0.1:4243"
        val devices = devices()
        val c = CIRISApiClient(here, null, devices.engine)
        suspend fun bought(): String? { devices.carried.clear(); runCatching { c.verifyGooglePlayPurchase("p", "credits", "ai.ciris") }; return devices.carried.single().session }
        c.setAccessToken("s"); assertNull(bought(), "nobody said whose it is")
        c.setAccessToken("s", from = here); assertEquals("s", bought())
        // As MainActivity is told that there is none any more.
        c.setAccessToken("", from = here); assertNull(bought()?.takeIf { it.isNotBlank() })
    }
}
