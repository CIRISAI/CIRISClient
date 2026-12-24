package ai.ciris.mobile.shared.ui.shell

import ai.ciris.mobile.shared.Screen
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.nav.NavTags
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.WordScene
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Who sees "Stop everything" (CSD-145 §2.1): not an observer where an AI assistant runs, whose press it would refuse. */
class StopOfferedTest {
    @BeforeTest fun setUp() = FirstRunKit.arm()
    @AfterTest fun tearDown() = FirstRunKit.disarm()

    @Test
    fun onlyAnObserverIsNotOfferedTheStopOfAnAssistant() {
        assertFalse(stopOffered(hasAgent = true, role = "OBSERVER"))
        assertFalse(stopOffered(hasAgent = true, role = "observer"), "a role is a word, not a spelling")
        for (role in listOf("ADMIN", "AUTHORITY", "SYSTEM_ADMIN")) assertTrue(stopOffered(hasAgent = true, role = role), role)
        // An emergency control isn't taken away because a read is still out or failed, nor for a role this app doesn't know.
        assertTrue(stopOffered(hasAgent = true, role = null))
        assertTrue(stopOffered(hasAgent = true, role = "KEEPER"))
        // With no assistant the button stays where it always is, and its sheet says that nothing is running.
        assertTrue(stopOffered(hasAgent = false, role = "OBSERVER"))
        assertTrue(stopOffered(hasAgent = false, role = null))
    }

    private fun shell(onStop: (() -> Unit)?, check: () -> Unit) = WordScene(1200, 800) {
        FirstRunKit.Themed {
            DestinationsShell(
                screen = Screen.MyDevices, hasAgent = true, hostsComposer = false, onBack = {}, onDestination = {}, onStop = onStop, onOpen = {},
            ) {}
        }
    }.use { it.frames(3); check() }

    @Test
    fun theShellDrawsNoStopForASessionThatCannotStop() = shell(onStop = null) {
        assertTrue("shell_card_title" in FirstRunKit.registered, "the top bar is there: ${FirstRunKit.registered.keys}")
        assertFalse(NavTags.STOP_TAG in FirstRunKit.registered)
        assertFalse(TestAutomation.hasClickHandler(NavTags.STOP_TAG))
    }

    @Test
    fun andForEveryOtherSessionItIsThereAndTakesThePress() {
        var pressed = 0
        shell(onStop = { pressed++ }) {
            assertTrue(NavTags.STOP_TAG in FirstRunKit.registered)
            assertTrue(TestAutomation.triggerClick(NavTags.STOP_TAG))
        }
        assertEquals(1, pressed)
    }

    /** The role is what the device says of this session, wherever in its answer it stands; no answer is no role. */
    @Test
    fun theRoleIsReadFromTheDevicesOwnAnswer() {
        var status = 200
        var body = ""
        val asked = mutableListOf<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                asked += "${ex.requestMethod} ${ex.requestURI.path} ${ex.requestHeaders.getFirst("Authorization")}"
                val bytes = body.toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(status, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            start()
        }
        try {
            val api = CIRISApiClient("http://127.0.0.1:${server.address.port}", "tok-1")
            fun role() = runBlocking { api.getSessionRole() }

            body = """{"user_id":"wa-1","role":"OBSERVER","permissions":[]}"""
            assertEquals("OBSERVER", role())
            body = """{"data":{"wa_id":"wa-1","role":"SYSTEM_ADMIN"}}"""
            assertEquals("SYSTEM_ADMIN", role())
            for (nothing in listOf("""{"user_id":"wa-1"}""", """{"role":null}""", """{"role":""}""", "not json")) {
                body = nothing
                assertNull(role(), nothing)
            }
            status = 503
            body = """{"error":"store"}"""
            assertNull(role())
            assertEquals(setOf("GET /v1/auth/me Bearer tok-1"), asked.toSet())
        } finally {
            server.stop(0)
        }
    }
}
