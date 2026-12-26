package ai.ciris.mobile.shared.ui.screens.federation

import ai.ciris.mobile.shared.ui.screens.NOT_READ
import ai.ciris.mobile.shared.ui.screens.NetworkScreen
import ai.ciris.mobile.shared.ui.screens.NetworkTile
import ai.ciris.mobile.shared.ui.screens.federation.AskedDevice.Companion.BROKEN
import ai.ciris.mobile.shared.ui.screens.federation.AskedDevice.Companion.KEY
import ai.ciris.mobile.shared.ui.screens.federation.AskedDevice.Companion.NO_ROUTE
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The Network hub: this device's own key, and beside an AI assistant the assistant's identity, each as its read left it (CSD-051). */
class NetworkHubPageTest {
    private lateinit var device: AskedDevice

    @BeforeTest
    fun setUp() { device = AskedDevice() }

    @AfterTest
    fun tearDown() = device.close()

    private class Clipboard : ClipboardManager {
        var held: AnnotatedString? = null
        override fun setText(annotatedString: AnnotatedString) { held = annotatedString }
        override fun getText(): AnnotatedString? = held
    }

    /** The hub as the app opens it, on a device whose AI assistant may come and go while the page is up. */
    private inner class Hub(hasAgent: Boolean) : AutoCloseable {
        var hasAgent by mutableStateOf(hasAgent)
        var open by mutableStateOf(true)
        val clipboard = Clipboard()
        val page = NetworkPage {
            CompositionLocalProvider(LocalClipboardManager provides clipboard) {
                if (open) NetworkScreen(device.client, onTileClick = {}, hasAgent = this.hasAgent, onOpenModeSettings = {})
            }
        }
        override fun close() = page.close()
    }

    private fun hub(hasAgent: Boolean = false, look: NetworkPage.(Hub) -> Unit) = Hub(hasAgent).use { it.page.look(it) }

    /** No key and nothing of the assistant: what the hub shows until this visit was answered. */
    private fun NetworkPage.showsNoAnswer() {
        assertEquals(NOT_READ, text(ROW))
        assertFalse(has(COPY), "there is no key here to copy")
        assertFalse(has(ID_CARD), "the AI assistant said nothing of its identity")
    }

    // csd-case: CSD-051 identity=ok
    @Test
    fun the_key_the_device_named_is_drawn_and_can_be_copied() {
        for (answer in listOf(key(KEY), key(KEY, counts = false))) {
            device.answers(IDENTITY to answer)
            device.holds = { true }
            hub { hub ->
                assertEquals("loading", text(BLOCK))
                assertTrue(has("${BLOCK}__loading"), "${drawn.keys}")
                showsNoAnswer()
                device.holds = { false }
                until(BLOCK, "populated")
                assertEquals("<$KEY>", text(ROW))
                press(COPY)
                assertEquals(KEY, hub.clipboard.held?.text)
                assertEquals(0, device.asked("GET", AGGREGATE), "there is no AI assistant to ask")
            }
        }
    }

    /** The device answered, and the answer is that it has no key it can read. That was drawn as a read that failed. */
    @Test
    fun a_device_that_cannot_read_its_own_key_says_so() {
        device.answers(IDENTITY to key(null))
        hub {
            until(BLOCK, "unknown")
            assertEquals(sentence("network.identity_card.key_unreadable"), text("${BLOCK}__unknown"))
            assertFalse(has(BLOCK + "__error"))
            showsNoAnswer()
        }
    }

    // csd-case: CSD-051 identity=failed
    @Test
    fun a_key_that_was_not_read_is_said_to_be_that() {
        for (answer in listOf(BROKEN, NO_ROUTE, 200 to "{}", 401 to """{"error":"invalid or expired session"}""")) {
            device.says = { answer }
            hub {
                until(BLOCK, "error")
                assertTrue(has(BLOCK + "__error") && !has("network_identity_not_on_this_node"), "$answer: ${drawn.keys}")
                // The hub has no refresh, so it doesn't ask for one.
                if (answer.first != 401) saysItCouldNotRead(BLOCK + "__error", next = "network.identity_card.read_failed_body")
                showsNoAnswer()
            }
        }
    }

    /** The copy button and three of the tiles had an icon that drew nothing, and the key left the button no room. */
    @Test
    fun an_icon_is_there_to_be_seen() {
        device.answers(IDENTITY to key(KEY))
        hub {
            until(BLOCK, "populated")
            val copy = place(COPY)
            assertTrue(copy.width == 48 && copy.left - place(ROW).right in 0..8, "the copy button beside the key: $copy, ${place(ROW)}")
            assertFalse(isBlank(copy.deflate(15)), "the copy button")
            for (tile in NetworkTile.entries) {
                // The icon stands in the tile's upper corner, on a ground of its own.
                val icon = place("tile_federation_${tile.name.lowercase()}").topLeft.let { IntRect(it + IntOffset(20, 20), IntSize(24, 24)) }
                assertFalse(isBlank(icon), "$tile")
            }
        }
    }

    /** Peers, Transports, Queue and Errors stood here, each over a dash that no read could ever fill (CIRISClient#717). */
    @Test
    fun the_hub_draws_no_figure_it_did_not_read() {
        device.answers(IDENTITY to key(KEY), AGGREGATE to HELD)
        for (hasAgent in listOf(false, true)) hub(hasAgent) {
            until(BLOCK, "populated")
            if (hasAgent) until("the assistant's identity") { has(ID_CARD) }
            assertEquals(emptyList(), drawn.keys.filter { it.startsWith("text_stat_") }, "with an AI assistant: $hasAgent")
        }
    }

    // csd-case: CSD-051 aggregate=ok
    // csd-case: CSD-051 aggregate.kind=held
    // csd-case: CSD-051 aggregate.kind=initializing
    @Test
    fun the_assistants_identity_is_drawn_from_its_answer() {
        device.answers(IDENTITY to key(KEY), AGGREGATE to HELD)
        device.holds = { it.path == IDENTITY }
        hub(hasAgent = true) {
            until("the ask for the key") { device.asked("GET", IDENTITY) == 1 }
            showsNoAnswer()
            assertEquals(0, device.asked("GET", AGGREGATE), "asked once the key's read has ended")
            device.holds = { it.path == AGGREGATE }
            until(BLOCK, "populated")
            until("the ask for the assistant's identity") { device.asked("GET", AGGREGATE) == 1 }
            assertFalse(has(ID_CARD), "it has not answered yet")
            device.holds = { false }
            until("its identity") { has(ID_CARD) }
            // It sends no transport key, in this answer or a later one, so "Identity initializing…" would stand there for good.
            assertEquals(NOT_READ, text(ID_KEY))
            press(ID_COPY)
            assertTrue("ciris-agent-bootstrap" in it.clipboard.held.toString(), "${it.clipboard.held}")
        }
        // Its own word for "not ready yet", also where the device's key was not read.
        device.answers(IDENTITY to BROKEN, AGGREGATE to (503 to """{"error":"FEDERATION_IDENTITY_UNAVAILABLE","detail":"persist engine not wired"}"""))
        hub(hasAgent = true) {
            until("its own word for not ready") { has(ID_CARD) }
            assertFalse(has(ID_COPY), "it named no identity to copy")
            assertEquals("error", text(BLOCK))
        }
    }

    /** "Identity initializing…" was drawn for each of these, as if it would come by itself. */
    // csd-case: CSD-051 aggregate=failed
    // csd-case: CSD-051 aggregate.kind=refused
    // csd-case: CSD-051 aggregate.kind=declined
    // csd-case: CSD-051 aggregate.kind=limited
    @Test
    fun an_identity_the_assistant_did_not_give_draws_no_card() {
        for (answer in listOf(
            423 to """{"detail":{"kind":"stopped_by_owner","message":"Held by the owner","since":"2026-12-01T00:00:00Z"}}""",
            401 to """{"detail":"Invalid session token"}""",
            // It could not judge the session: a 503 as well, and not its word for "not ready yet".
            503 to """{"detail":"Identity verification unavailable"}""",
            502 to "", NO_ROUTE, 200 to "{}",
            // Last, since the app then holds back what it asks.
            429 to """{"detail":"Rate limit exceeded","error":"rate_limit_exceeded","retry_after":1}""",
        )) {
            device.answers(IDENTITY to key(KEY), AGGREGATE to answer)
            val before = device.answered("GET", AGGREGATE)
            hub(hasAgent = true) {
                until(BLOCK, "populated")
                until("the assistant's answer") { device.answered("GET", AGGREGATE) > before }
                Thread.sleep(150)
                frames()
                assertFalse(has(ID_CARD), "$answer")
                assertEquals("<$KEY>", text(ROW), "the device's own key is not the assistant's to refuse")
            }
        }
    }

    /** The hub asked before it knew of an AI assistant, and kept the answer for when it did. */
    @Test
    fun the_assistant_is_asked_when_it_is_known_to_be_there() {
        device.answers(IDENTITY to key(KEY), AGGREGATE to HELD)
        hub { hub ->
            until(BLOCK, "populated")
            Thread.sleep(150)
            frames()
            assertEquals(0, device.asked("GET", AGGREGATE))
            hub.hasAgent = true
            until("its identity") { has(ID_CARD) }
            assertEquals(listOf(1, 1), listOf(IDENTITY, AGGREGATE).map { device.asked("GET", it) })
            hub.hasAgent = false
            until("its card to go") { !has(ID_CARD) }
        }
    }

    /** The view model was the app's, so a second visit opened on the first one's key and card. */
    @Test
    fun each_visit_starts_with_no_answer() {
        device.answers(IDENTITY to key(KEY), AGGREGATE to HELD)
        hub(hasAgent = true) { hub ->
            until("both answers") { drawn[BLOCK] == "populated" && has(ID_CARD) }
            hub.open = false
            until("the hub to close") { !has(BLOCK) }
            device.holds = { true }
            hub.open = true
            until(BLOCK, "loading")
            showsNoAnswer()
            device.says = { BROKEN }
            device.holds = { false }
            until(BLOCK, "error")
            showsNoAnswer()
        }
    }

    private companion object {
        const val IDENTITY = "/v1/federation/identity"
        const val AGGREGATE = "/v1/system/peers/federation-identity"
        const val BLOCK = "state_layer_global_commons_identity"
        const val ROW = "text_network_identity_key"
        const val COPY = "btn_network_identity_copy"
        const val ID_CARD = "federation_id_card"

        /** The card's first line: the assistant's transport key. */
        const val ID_KEY = "federation_id_key"

        /** On the card only beside an identity; without one the card says "Identity initializing…". */
        const val ID_COPY = "federation_id_copy"

        fun key(keyId: String?, counts: Boolean = true) = 200 to
            """{"data":{"capabilities":["metrics"],"crate_version":"47.7.1",${if (counts) """"peer_count_canonical":0,"peer_count_total":0,""" else ""}"server_version":"0.7.8","signer_key_id":${keyId?.let { "\"$it\"" }}}}"""

        val HELD = 200 to """{"data":{"aggregate":{"aggregate_version":1,"key_id":"ciris-agent-bootstrap","pqc_key_id":null,
            "ed25519_pubkey_b64":"kZ8LeTWamqanch76C2g/me+5CVBSbSjmDVh8epkyOiE=","reticulum_x25519_pubkey_b64":null,
            "reticulum_ed25519_pubkey_b64":null,"did_key":null},"node_code_key_id":"agent-e424cf301b6c",
            "node_code_pubkey_ed25519_base64":"doZ2dmvNfvnef/73L942IPWXDW2qsMS6S+cH9QY09Bo="},"metadata":{"timestamp":"2026-12-24T07:36:35Z"}}"""
    }
}
