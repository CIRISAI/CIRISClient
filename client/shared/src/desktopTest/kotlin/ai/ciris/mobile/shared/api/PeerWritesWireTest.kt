package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.models.federation.PeerAppearance
import ai.ciris.mobile.shared.models.federation.PeerTrustState
import ai.ciris.mobile.shared.viewmodels.NetworkPeerDetailViewModel
import ai.ciris.mobile.shared.viewmodels.PeerWriteNote
import ai.ciris.mobile.shared.viewmodels.peerWriteNoteOf
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.lifecycle.viewModelScope
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The one read and the two changes of the peer page (CSD-104), over a real socket that answers as `ciris-server` 0.7.8 does. */
class PeerWritesWireTest {

    private var status = 200
    private var body = ""
    private val asked = mutableListOf<String>()
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            asked += "${ex.requestMethod} ${ex.requestURI.path} ${ex.requestBody.use { it.readBytes().decodeToString() }}"
            val bytes = body.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            ex.responseBody.use { if (bytes.isNotEmpty()) it.write(bytes) }
        }
        start()
    }
    private val url = "http://127.0.0.1:${server.address.port}"
    private val savedNodeUrl = CIRISApiClient.LOCAL_NODE_URL

    @BeforeTest
    fun start() = CIRISApiClient.setLocalNodeUrl(url)

    @AfterTest
    fun stop() {
        CIRISApiClient.setLocalNodeUrl(savedNodeUrl)
        server.stop(0)
    }

    private val peer = """{"key_id":"k-1","pubkey_ed25519_base64":"AA==","canonical":false,"trust":"trusted","first_seen":"2026-12-01T10:00:00Z"}"""

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun thePageAsksForThePeerAndForNothingElse() = runBlocking {
        body = """{"peer":$peer,"reachability":null}"""
        Dispatchers.setMain(Dispatchers.Unconfined)
        val vm = NetworkPeerDetailViewModel(CIRISApiClient(url, "tok"), "k-1")
        try {
            for (opened in 1..2) {
                asked.clear()
                vm.load()
                withTimeout(30_000) { vm.viewModelScope.coroutineContext.job.children.forEach { it.join() } }
                assertEquals("k-1", vm.detail.value?.peer?.keyId, "visit $opened")
                assertEquals(listOf("GET /v1/federation/peers/k-1"), asked.map { it.trim() }, "visit $opened")
            }
        } finally {
            stopViewModels(listOf(vm))
            Dispatchers.resetMain()
        }
    }

    private fun trustAnswer(answer: String) = runBlocking {
        status = 200; body = answer
        CIRISApiClient(url, "tok").setFederationPeerTrust("k-1", PeerTrustState.UNTRUSTED)
    }

    @Test
    fun theDeviceSaysWhetherTheWordIsKept() {
        val kept = trustAnswer("""{"data":$peer,"block":{"refused":false,"withdrawn_rows":[],"label_kept":true}}""")
        assertTrue(kept.labelKept)
        assertEquals("""PUT/v1/federation/peers/k-1/trust{"trust":"untrusted"}""", asked.last().filterNot { it.isWhitespace() })

        val not = trustAnswer("""{"data":$peer,"block":{"refused":false,"withdrawn_rows":["ab"],"label_kept":false}}""")
        assertFalse(not.labelKept, "a 200 can say that the word was not kept")
        assertEquals(PeerTrustState.TRUSTED, not.peer.trust, "and how the peer stands")

        assertTrue(trustAnswer("""{"data":$peer}""").labelKept, "a device that doesn't say so kept it")
        assertTrue(trustAnswer("""{"data":$peer,"block":{"refused":true}}""").labelKept)
    }

    private fun lookFails(status: Int, answer: String) = runBlocking {
        this@PeerWritesWireTest.status = status; body = answer
        assertNotNull(runCatching { CIRISApiClient(url, "tok").setFederationPeerAppearance("k-1", PeerAppearance(icon = "boat")) }.exceptionOrNull())
    }

    @Test
    fun aLookTheDeviceCouldNotSaveIsNotSaidAsNoAnswer() {
        val notSaved = lookFails(500, """{"error":"sideband: the key has a colon"}""")
        assertEquals(PeerWriteNote.FAILED, peerWriteNoteOf(notSaved, oneRow = true))
        val notTheOwner = lookFails(403, """{"error":"federation peer sideband writes require the owner (SYSTEM_ADMIN) role"}""")
        assertEquals(PeerWriteNote.NOT_OWNER, peerWriteNoteOf(notTheOwner, oneRow = true))
        val noSuchKey = lookFails(404, """{"error":"PEER_NOT_FOUND","key_id":"k-1","detail":"no such key"}""")
        assertEquals(PeerWriteNote.NOT_IN_DIRECTORY, peerWriteNoteOf(noSuchKey, oneRow = true))
    }
}
