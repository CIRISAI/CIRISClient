package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.api.AgentRateGovernor
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.viewmodels.ClientSetupNode
import ai.ciris.mobile.shared.viewmodels.ItemOutcome
import ai.ciris.mobile.shared.viewmodels.SetupApplyRunner
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

/**
 * What the end of setup asks this device, over a real socket (CSD-147): the owner's sign-in, whose no is a no, and the
 * three reads that say what became of a write that got no answer. The bodies are the ones server 0.7.8 sends.
 */
class SetupEndWireTest {

    private var saved = CIRISApiClient.LOCAL_NODE_URL
    private var server: HttpServer? = null
    /** Each call as it came: the verb, the path with its query, and the session it carried. */
    private val asked = CopyOnWriteArrayList<String>()

    @BeforeTest fun setUp() { saved = CIRISApiClient.LOCAL_NODE_URL }
    @AfterTest fun tearDown() {
        server?.stop(0)
        CIRISApiClient.setLocalNodeUrl(saved)
        // One 429 and the app holds back what it asks of any server on this computer, in later tests too.
        runBlocking { AgentRateGovernor.resetForTests() }
    }

    /** This device as setup sees it, answering every call with [status] and [body]; signed in as the owner unless told otherwise. */
    private fun device(status: Int, body: String, session: String? = "tok-owner"): ClientSetupNode {
        server?.stop(0)
        asked.clear()
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                ex.requestBody.use { it.readBytes() }
                asked += "${ex.requestMethod} ${ex.requestURI} ${ex.requestHeaders.getFirst("Authorization") ?: "-"}"
                val bytes = body.toByteArray()
                ex.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
                if (bytes.isNotEmpty()) ex.responseBody.use { it.write(bytes) }
                ex.close()
            }
            start()
        }
        server = s
        val url = "http://127.0.0.1:${s.address.port}"
        CIRISApiClient.setLocalNodeUrl(url)
        return ClientSetupNode(CIRISApiClient(url, null)).also { node -> session?.let(node::useSession) }
    }

    private fun signIn(node: ClientSetupNode): ItemOutcome? = runBlocking {
        try { node.loginOwner("wa-1", "correct-horse"); null } catch (e: Exception) { SetupApplyRunner.outcomeOf(e) }
    }

    @Test
    fun a_refused_sign_in_is_a_no_with_its_reason_and_only_silence_is_no_answer() {
        assertEquals(null, signIn(device(200, """{"access_token":"tok-1","role":"SYSTEM_ADMIN","user_id":"wa-1"}""", session = null)))
        assertEquals(listOf("POST /v1/auth/login -"), asked)
        assertEquals(
            ItemOutcome.Refused("auth.login.invalid_credentials", 401),
            signIn(device(401, """{"error":"invalid credentials","reason_id":"auth.login.invalid_credentials"}""", session = null)),
            "a wrong password",
        )
        assertEquals(ItemOutcome.Refused("http.429", 429), signIn(device(429, "", session = null)), "a no without a reason is a no")
        assertEquals(ItemOutcome.Failed(), signIn(device(500, "", session = null)), "an error without a reason may have been anything")
        val gone = device(200, "", session = null).also { server?.stop(0) }
        assertEquals(ItemOutcome.Failed(), signIn(gone), "nobody there")
    }

    private fun <T> read(status: Int, body: String, ask: suspend (ClientSetupNode) -> T): T {
        val node = device(status, body)
        return runBlocking { ask(node) }
    }
    private fun breaks(status: Int, body: String, ask: suspend (ClientSetupNode) -> Any?) {
        val said = try { read(status, body, ask) } catch (e: Exception) { return }
        fail("$status is no answer about what the device has, and it was read as $said")
    }

    @Test
    fun the_age_on_record_is_asked_with_the_owners_session() {
        assertEquals("adult", read(200, """{"band":"adult"}""") { it.ageOnRecord() })
        assertEquals(listOf("GET /v1/self/age Bearer tok-owner"), asked)
        assertEquals("unknown", read(200, """{"band":"unknown"}""") { it.ageOnRecord() }, "nothing on record")
        breaks(500, "") { it.ageOnRecord() }
        breaks(401, """{"error":"sign in","reason_id":"auth.not_signed_in"}""") { it.ageOnRecord() }
    }

    @Test
    fun whether_this_device_announces_its_owner_is_read_off_its_own_setting() {
        // The device's own shape (0.7.8 `config_api.rs` list_config): the setting under its key, with who wrote it.
        fun kept(value: String) = """{"net.announce_ownership":{"key":"net.announce_ownership","value":$value,"version":1,"updated_by":"wa-1","scope":"local","previous_version":null}}"""
        assertEquals(true, read(200, kept("true")) { it.announceKept() })
        assertEquals(listOf("GET /v1/config?prefix=net.announce_ownership Bearer tok-owner"), asked)
        assertEquals(false, read(200, kept("false")) { it.announceKept() }, "switched off")
        assertEquals(null, read(200, kept("\"soon\"")) { it.announceKept() }, "not a yes or a no")
        assertEquals(false, read(200, "{}") { it.announceKept() }, "never set")
        breaks(500, "") { it.announceKept() }
        breaks(403, """{"error":"owner only","reason_id":"auth.owner_gate.not_owner"}""") { it.announceKept() }
    }

    @Test
    fun the_capture_switch_is_read_off_this_device() {
        assertEquals(true, read(200, """{"key":"traces.capture","value":true}""") { it.captureOn() })
        assertEquals(listOf("GET /v1/config/traces.capture Bearer tok-owner"), asked)
        assertEquals(false, read(200, """{"key":"traces.capture","value":false}""") { it.captureOn() })
        assertEquals(false, read(404, """{"error":"no config for key \"traces.capture\""}""") { it.captureOn() }, "never set is off")
        assertEquals(null, read(500, "") { it.captureOn() }, "not known")
    }

    /** A session let go is not carried by anything after it (a joined CIRIS ID under 18, CIRISClient#684). */
    @Test
    fun a_session_let_go_goes_out_with_nothing() {
        val node = device(200, """{"band":"adult"}""")
        node.dropSession()
        runBlocking { node.ageOnRecord() }
        assertEquals(listOf("GET /v1/self/age -"), asked)
    }
}
