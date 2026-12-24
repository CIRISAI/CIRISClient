package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.WordScene
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** This device's own standing (CSD-045): the card is idle until it asks, loading while the read is out, and then the answer. */
class SelfStandingStatesTest {
    private val saved = CIRISApiClient.LOCAL_NODE_URL

    /** Every word the block's tag carried, in the order it carried them. */
    private val words = mutableListOf<String?>()
    private val drawn = mutableSetOf<String>()

    @BeforeTest fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        TestAutomation.configure(
            onRegister = { tag, _, _, _, _, text ->
                drawn += tag
                if (tag == BLOCK && words.lastOrNull() != text) words += text
            },
            onUnregister = { drawn -= it },
            onSetScreen = {},
            onClear = { drawn.clear() },
            isEnabled = { true },
        )
    }

    @AfterTest fun tearDown() {
        CIRISApiClient.setLocalNodeUrl(saved)
        FirstRunKit.disarm()
        Dispatchers.resetMain()
    }

    /** The card on a device that answers [status] and [body] (null: nothing answers there) once the card has said that it asks. */
    private fun card(status: Int?, body: String = "", check: (WordScene) -> Unit) {
        words.clear()
        val said = CountDownLatch(1)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                said.await(30, TimeUnit.SECONDS)
                if (status == null) return@createContext ex.close()
                val bytes = body.toByteArray()
                ex.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
                if (bytes.isNotEmpty()) ex.responseBody.use { it.write(bytes) }
                ex.close()
            }
            start()
        }
        val device = "http://127.0.0.1:${server.address.port}"
        CIRISApiClient.setLocalNodeUrl(device)
        try {
            WordScene(420, 2400) { FirstRunKit.Themed { SelfStandingSection(CIRISApiClient(device, "tok-owner")) } }.use { s ->
                s.until("the card to say that its read is out") { words.lastOrNull() == "loading" }
                said.countDown()
                s.until("the read to end") { words.lastOrNull() != "loading" }
                check(s)
            }
        } finally {
            server.stop(0)
        }
    }

    // csd-case: CSD-045 standings=ok
    // csd-case: CSD-045 standings.kind=read
    @Test
    fun theCardIsIdleBeforeItAsksAndLoadingOnlyWhileItsReadIsOut() = card(200, READ) {
        assertEquals(listOf<String?>("idle", "loading", "populated"), words)
        assertFalse("progress_self_standing" in drawn, "nothing is out any more")
        assertTrue("btn_self_refresh" in drawn)
    }

    // csd-case: CSD-045 standings.kind=not_mounted
    // csd-case: CSD-045 standings.kind=refused
    // csd-case: CSD-045 standings=failed
    @Test
    fun everyOtherAnswerComesAfterTheSameTwoStatesAndOffersNoAct() {
        for ((state, status, body) in listOf(
            Triple("not_on_this_node", 404, ""),
            Triple("refused", 403, """{"refused":true,"refusal":"not_owner","message":{"id":"admin.not_owner","text":"not the owner"}}"""),
            Triple("error", null, ""),
        )) card(status, body) {
            assertEquals(listOf<String?>("idle", "loading", state), words, "$status")
            assertTrue(drawn.none { it.startsWith("card_self_axis_") }, "$state: no standing is drawn: $drawn")
        }
    }

    private companion object {
        const val BLOCK = "state_node_self_standings"
        const val READ = """{"source_locale":"en","tier":"S","node_key_id":"node-1","owner_delegations":[],"standings":{
            "load_shed":{"axis":"load_shed","standing":"never_declared"},
            "accepting":{"axis":"accepting","standing":"never_declared"},
            "legal_compulsion":{"axis":"legal_compulsion","standing":"never_declared"}}}"""
    }
}
