package ai.ciris.mobile.shared.ui.screens.federation

import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.WordScene
import ai.ciris.mobile.shared.ui.screens.federation.AskedDevice.Companion.ADA
import ai.ciris.mobile.shared.ui.screens.federation.AskedDevice.Companion.BO
import ai.ciris.mobile.shared.ui.screens.federation.AskedDevice.Companion.BROKEN
import ai.ciris.mobile.shared.ui.screens.federation.AskedDevice.Companion.NOT_THE_OWNER
import ai.ciris.mobile.shared.ui.screens.federation.AskedDevice.Companion.NO_PEERS
import ai.ciris.mobile.shared.ui.screens.federation.AskedDevice.Companion.NO_ROUTE
import ai.ciris.mobile.shared.ui.screens.federation.AskedDevice.Companion.NO_SESSION
import ai.ciris.mobile.shared.ui.screens.federation.AskedDevice.Companion.PEERS
import ai.ciris.mobile.shared.viewmodels.Reading
import ai.ciris.mobile.shared.viewmodels.federation.NetworkContentViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.util.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The Content page's two steps, each with the state of its own read (CSD-047): the peers to ask, and what the fetch came to. */
@OptIn(ExperimentalCoroutinesApi::class)
class NetworkContentPageTest {
    private lateinit var device: AskedDevice
    private val made = mutableListOf<ViewModel>()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        device = AskedDevice()
    }

    @AfterTest
    fun tearDown() {
        stopViewModels(made)
        device.close()
        Dispatchers.resetMain()
    }

    private fun page(look: NetworkPage.() -> Unit) {
        val vm = NetworkContentViewModel(device.client).also { made += it }
        NetworkPage { NetworkContentScreen(device.client, vm = vm) }.use { it.look() }
    }

    private fun NetworkPage.rows() = drawn.keys.filter { it.startsWith(ROW) }.toSet()

    /** The form for a fetch from Bo, with [digest] typed. */
    private fun NetworkPage.askBo(digest: String = DIGEST) {
        until(PEER_LIST, "populated")
        press(ROW + BO)
        type("input_content_id", digest)
    }

    /** What the fetch draws under the form, by its tags. */
    private fun NetworkPage.outcome() =
        drawn.keys.filter { it.startsWith("${RESULT}__") || it.startsWith("text_content_fetch") || it == "card_content_result" }

    // csd-case: CSD-047 peers=ok
    @Test
    fun the_peers_are_drawn_from_an_answer_and_a_search_narrows_them() {
        device.answers(LIST to PEERS)
        device.holds = { true }
        page {
            assertEquals("loading", text(PEER_LIST))
            assertTrue(has("${PEER_LIST}__loading") && !has("empty_content_peers"), "${drawn.keys}")
            device.holds = { false }
            until(PEER_LIST, "populated")
            assertEquals(setOf(ROW + ADA, ROW + BO), rows())
            // Not "urn:ietf…", which every key id starts with.
            assertEquals("8ZPurYCg…u-cg", text("row_federation_content_peer.$ADA"))
            type("input_peer_search", "nwiqa6")
            assertEquals(setOf(ROW + BO), rows())
            assertEquals(1, device.asked("GET", LIST))
        }
    }

    @Test
    fun a_device_that_knows_nobody_says_so_and_one_not_asked_yet_says_nothing() {
        device.answers(LIST to NO_PEERS)
        page {
            until(PEER_LIST, "empty")
            assertEquals(sentence("network.content.peer.empty"), text("empty_content_peers"))
        }
        NetworkPage { PeerPickerStep(Reading.Idle, search = "", onSearch = {}, onPick = {}) }.use {
            assertEquals("idle", it.text(PEER_LIST))
            assertTrue(it.has("${PEER_LIST}__idle") && !it.has("empty_content_peers"), "${it.drawn.keys}")
        }
    }

    /** The page went blank under the search, without a word. */
    @Test
    fun a_search_that_finds_nobody_says_so() {
        device.answers(LIST to PEERS)
        page {
            until(PEER_LIST, "populated")
            type("input_peer_search", " Zoe ")
            assertEquals("populated", text(PEER_LIST), "the device still knows its peers")
            assertEquals(sentence("network.content.peer.no_match").replace("{query}", "Zoe"), text(NO_MATCH))
            assertTrue(rows().isEmpty() && !has("empty_content_peers"), "${drawn.keys}")
            type("input_peer_search", "8zp")
            assertEquals(setOf(ROW + ADA), rows())
            assertFalse(has(NO_MATCH))
        }
    }

    // csd-case: CSD-047 peers=failed
    @Test
    fun a_refresh_takes_the_peers_away_and_a_failure_does_not_bring_them_back() {
        device.answers(LIST to PEERS)
        page {
            until(PEER_LIST, "populated")
            device.holds = { true }
            press("btn_federation_content_refresh")
            assertEquals("loading" to emptySet(), text(PEER_LIST) to rows())
            device.says = { BROKEN }
            device.holds = { false }
            until(PEER_LIST, "error")
            saysItCouldNotRead("federation_content_peers_error")
            assertTrue(rows().isEmpty() && !has("empty_content_peers"), "${drawn.keys}")
        }
    }

    /** Every device lists its peers itself, so a 404 there is a failure and never "it belongs to an AI assistant". */
    @Test
    fun a_404_to_the_peers_is_a_read_that_failed_and_a_refusal_says_why() {
        device.says = { NO_ROUTE }
        page {
            until(PEER_LIST, "error")
            saysItCouldNotRead("federation_content_peers_error")
            assertFalse(has("federation_content_peers_not_on_this_node"))
        }
        for ((answer, why) in listOf(NO_SESSION to "auth.not_signed_in", NOT_THE_OWNER to "auth.not_the_owner")) {
            device.says = { answer }
            page {
                until(PEER_LIST, "refused")
                assertEquals(sentence(why), text("${PEER_LIST}__refused"))
            }
        }
    }

    @Test
    fun fetch_says_why_it_cannot_be_pressed() {
        device.answers(LIST to PEERS, FETCH to FETCHED)
        page {
            until(PEER_LIST, "populated")
            press(ROW + BO)
            for (typed in listOf(null, "not-a-digest", DIGEST.dropLast(1))) {
                typed?.let { type("input_content_id", it) }
                assertFalse(canPress(FETCH_BUTTON), "$typed")
                assertEquals(sentence("network.content.fetch.invalid_id"), text(REASON), "$typed")
            }
            type("input_content_id", DIGEST)
            assertTrue(canPress(FETCH_BUTTON) && !has(REASON), "nothing stands in its way: ${drawn.keys}")
            device.holds = { it.verb == "POST" }
            press(FETCH_BUTTON)
            assertEquals("loading", text(RESULT))
            assertFalse(canPress(FETCH_BUTTON))
            assertEquals(sentence("network.content.fetch.waiting"), text(REASON))
            device.holds = { false }
            until(RESULT, "populated")
            assertTrue(canPress(FETCH_BUTTON) && !has(REASON), "${drawn.keys}")
            assertEquals(1, device.asked("POST", FETCH))
        }
    }

    /**
     * Each answer to a fetch in its own state and its own words, by what the device sent. The digest holds both "404" and
     * "503": the page used to look for these in the exception's text, which has the digest in it.
     */
    // csd-case: CSD-047 content=ok
    // csd-case: CSD-047 content=failed
    // csd-case: CSD-047 content.answer=fetched
    // csd-case: CSD-047 content.answer=refused
    // csd-case: CSD-047 content.answer=refused:CONTENT_MISS
    // csd-case: CSD-047 content.answer=refused:FETCH_FAILED
    // csd-case: CSD-047 content.answer=declined
    // csd-case: CSD-047 content.answer=not_served
    @Test
    fun each_answer_to_a_fetch_is_drawn_as_what_it_is() {
        // Fetch is what asks again: there is no refresh on this step.
        val couldNotRead = sentence("mobile.state_read_failed") + "\n" + sentence("network.content.error.not_fetched")
        val refused = "${RESULT}__refused"
        val notHere = "${RESULT}__not_on_this_node" to sentence("network.content.error.not_on_this_device")
        for ((answer, state, drawnAs) in listOf(
            Triple(FETCHED, "populated", "card_content_result" to DIGEST),
            Triple(404 to """{"error":"CONTENT_MISS","content_id":"$DIGEST","peer_key_id":"$BO","reason":"not_held"}""", "refused",
                refused to sentence("network.content.error.not_found")),
            Triple(503 to """{"error":"FETCH_FAILED","detail":"transport error: link timed out"}""", "refused",
                refused to sentence("network.content.error.not_answered")),
            Triple(NO_SESSION, "refused", refused to sentence("auth.not_signed_in")),
            Triple(NOT_THE_OWNER, "refused", refused to sentence("auth.not_the_owner")),
            // What a 0.7.8 device answers, without an AI assistant and with one.
            Triple(NO_ROUTE, "not_on_this_node", notHere),
            Triple(404 to "no such route on this node or its brain", "not_on_this_node", notHere),
            Triple(BROKEN, "error", "text_content_fetch_error" to couldNotRead),
            Triple(500 to "", "error", "text_content_fetch_error" to couldNotRead),
            Triple(200 to "<html>", "error", "text_content_fetch_error" to couldNotRead),
        )) {
            device.answers(LIST to PEERS, FETCH to answer)
            page {
                askBo()
                press(FETCH_BUTTON)
                until(RESULT, state)
                assertEquals(listOf(drawnAs.first), outcome(), "$answer")
                assertEquals(drawnAs.second, text(drawnAs.first), "$answer")
                for (words in listOf(AskedDevice.BROKEN_WORDS, "link timed out", "SYSTEM_ADMIN", "brain")) saysNothingOf(words)
            }
        }
    }

    @Test
    fun a_payload_is_shown_as_its_text_or_its_bytes_and_one_that_is_none_not_at_all() =
        assertEquals(listOf("hello", "00 ff", null), listOf("aGVsbG8=", "AP8=", "not base64!").map { decodePreview(it) })

    /** "2026-03-14T08:00:00Z" stood there as the device sent it. */
    @Test
    fun what_was_fetched_is_dated_by_this_devices_clock() {
        val zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
        device.answers(LIST to PEERS, FETCH to (200 to FETCHED.second.replace("2026-12-24T08:00:00Z", "2026-03-14T08:00:00Z")))
        val vm = NetworkContentViewModel(device.client).also { made += it }
        FirstRunKit.arm()
        try {
            WordScene(480, 1600) { FirstRunKit.Themed { NetworkContentScreen(device.client, vm = vm) } }.use { page ->
                page.until("the peers to come") { TestAutomation.triggerClick(ROW + BO) }
                TestAutomation.requestTextInput("input_content_id", DIGEST, clearFirst = true)
                page.until("the button to take a press") { TestAutomation.triggerClick(FETCH_BUTTON) }
                page.until("the answer") { "card_content_result" in FirstRunKit.registered }
                val said = page.words("card_content_result")
                assertEquals("2026-03-14 17:00", said[said.indexOf(sentence("network.content.result.fetched_at")) + 1], "$said")
            }
        } finally {
            FirstRunKit.disarm()
            TimeZone.setDefault(zone)
        }
    }

    /** What was fetched is about one digest and one peer; under another of either it said something untrue. */
    @Test
    fun a_new_question_lets_go_of_the_last_answer() {
        device.answers(LIST to PEERS, FETCH to FETCHED, OTHER_FETCH to BROKEN)
        page {
            askBo()
            press(FETCH_BUTTON)
            until(RESULT, "populated")
            type("input_content_id", OTHER_DIGEST)
            assertEquals("idle" to emptyList(), text(RESULT) to outcome())

            press(FETCH_BUTTON)
            until(RESULT, "error")
            press("btn_federation_content_change")
            press(ROW + ADA)
            assertEquals("idle" to emptyList(), text(RESULT) to outcome(), "Bo's failure is not Ada's")

            // One that is still out when the question changes is not drawn when it lands.
            type("input_content_id", DIGEST)
            device.holds = { it.verb == "POST" }
            press(FETCH_BUTTON)
            until("the fetch to be asked") { device.asked("POST", FETCH) == 2 }
            type("input_content_id", OTHER_DIGEST)
            assertEquals("idle", text(RESULT))
            assertTrue(canPress(FETCH_BUTTON), "the new question can be asked")
            device.holds = { false }
            press(FETCH_BUTTON)
            until(RESULT, "error")
            assertEquals(listOf("text_content_fetch_error"), outcome(), "the answer to the last question alone")
        }
    }

    @Test
    fun a_second_fetch_shows_nothing_of_the_first() {
        device.answers(LIST to PEERS, FETCH to FETCHED)
        page {
            askBo()
            press(FETCH_BUTTON)
            until(RESULT, "populated")
            device.holds = { it.verb == "POST" }
            press(FETCH_BUTTON)
            assertEquals("loading" to emptyList(), text(RESULT) to outcome())
            device.answers(LIST to PEERS, FETCH to BROKEN)
            device.holds = { false }
            until(RESULT, "error")
            assertEquals(listOf("text_content_fetch_error"), outcome())
        }
    }

    /** One line for both reads put a fetch's failure over the list of peers. */
    @Test
    fun a_fetch_that_failed_is_not_said_over_the_peers() {
        device.answers(LIST to PEERS, FETCH to BROKEN)
        page {
            askBo()
            press(FETCH_BUTTON)
            until(RESULT, "error")
            press("btn_federation_content_back")
            assertEquals("populated" to setOf(ROW + ADA, ROW + BO), text(PEER_LIST) to rows())
            assertTrue(outcome().isEmpty() && !has("federation_content_peers_error"), "${drawn.keys}")
        }
    }

    private companion object {
        const val LIST = "/v1/federation/peers"
        const val PEER_LIST = "state_federation_content_peer_list"
        const val RESULT = "state_federation_content_result"
        const val ROW = "peer_pick_row_"
        const val NO_MATCH = "txt_federation_content_no_match"
        const val FETCH_BUTTON = "btn_content_fetch"
        const val REASON = "btn_content_fetch__reason"
        val DIGEST = "404503".padEnd(64, 'a')
        val OTHER_DIGEST = "b".repeat(64)
        val FETCH = "/v1/federation/content/$DIGEST"
        val OTHER_FETCH = "/v1/federation/content/$OTHER_DIGEST"
        val FETCHED = 200 to
            """{"data":{"content_id":"$DIGEST","content_type":null,"payload_base64":"aGVsbG8=","size_bytes":5,"fetched_at":"2026-12-24T08:00:00Z"}}"""
    }
}
