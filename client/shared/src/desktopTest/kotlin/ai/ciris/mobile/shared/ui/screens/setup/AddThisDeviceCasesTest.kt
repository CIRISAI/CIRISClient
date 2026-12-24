package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.federation.AddDeviceProgress
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.AddDeviceTags.CANCEL
import ai.ciris.mobile.shared.ui.screens.AddDeviceTags.CANCEL_ERROR
import ai.ciris.mobile.shared.ui.screens.AddDeviceTags.CANCEL_OUTCOME
import ai.ciris.mobile.shared.ui.screens.AddDeviceTags.CANCEL_STILL_LIVE
import ai.ciris.mobile.shared.ui.screens.AddDeviceTags.CANCEL_UNSURE
import ai.ciris.mobile.shared.ui.screens.AddDeviceTags.CARD
import ai.ciris.mobile.shared.ui.screens.AddDeviceTags.CONTACT
import ai.ciris.mobile.shared.ui.screens.AddDeviceTags.FAILURE
import ai.ciris.mobile.shared.ui.screens.AddDeviceTags.MATCH_CODE
import ai.ciris.mobile.shared.ui.screens.AddDeviceTags.MATCH_WORDS
import ai.ciris.mobile.shared.ui.screens.AddDeviceTags.NAME
import ai.ciris.mobile.shared.ui.screens.AddDeviceTags.NEW_REQUEST
import ai.ciris.mobile.shared.ui.screens.AddDeviceTags.NODE_OWNER
import ai.ciris.mobile.shared.ui.screens.AddDeviceTags.OWNER
import ai.ciris.mobile.shared.ui.screens.AddDeviceTags.PASTE
import ai.ciris.mobile.shared.ui.screens.AddDeviceTags.REFUSAL
import ai.ciris.mobile.shared.ui.screens.AddDeviceTags.SEND
import ai.ciris.mobile.shared.ui.screens.AddDeviceTags.STATUS
import ai.ciris.mobile.shared.ui.screens.AddDeviceTags.UNSURE
import ai.ciris.mobile.shared.ui.screens.setup.ScriptedJoin.Companion.JOIN_READ
import ai.ciris.mobile.shared.ui.screens.setup.SetupCase.Companion.english
import ai.ciris.mobile.shared.ui.screens.setup.SetupCase.Companion.noAnswer
import ai.ciris.mobile.shared.ui.screens.setup.SetupCase.Companion.refusal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * This device joining a CIRIS ID the person already has (CSD-093), on step 1 of setup: what the node says of the request
 * is brought about at the node, and the section is read whole after it, what it draws and what it doesn't.
 */
class AddThisDeviceCasesTest {

    @BeforeTest fun arm() { Dispatchers.setMain(Dispatchers.Unconfined); FirstRunKit.arm() }
    @AfterTest fun disarm() { FirstRunKit.disarm(); Dispatchers.resetMain() }

    /**
     * The section draws [these] and nothing else of what comes and goes with a request; the code and the way back to a new
     * CIRIS ID are [open] or locked.
     */
    private fun SetupCase.section(case: String, vararg these: String, open: Boolean) {
        assertEquals(these.sorted(), COMES_AND_GOES.filter { drawn(it) }.sorted(), "$case: what the section draws")
        assertEquals(open, drawn(PASTE), "$case: whether the code can be changed")
        assertEquals(open, pressable(SetupTags.NEW_ID), "$case: whether a new CIRIS ID can be made instead")
        assertEquals(!open, english("mobile.setup_path_locked") in words(), "$case: and the line that says why not")
    }

    /** What [tag] says. A block names its kind above its sentence, the same on every page; that is no part of what it says. */
    private fun SetupCase.said(tag: String): List<String> = words(tag) - english("mobile.state_error").uppercase()

    /** [tag] says the sentence of [key], once on the page. */
    private fun SetupCase.sentence(case: String, tag: String, key: String, params: Map<String, String> = emptyMap()) {
        assertEquals(listOf(english(key, params)), said(tag), "$case: what $tag says")
        assertEquals(1, words().count { it == english(key, params) }, "$case: said once: ${words()}")
    }

    /** The section opened the way a person opens it, on a device whose node holds no request. */
    private fun SetupCase.sectionOpened() {
        open()
        press(SetupTags.ADD_DEVICE)
        assertTrue(drawn(CARD), "the section is open: ${tags()}")
    }

    /** The other device's code typed and sent; [read] is what the node says of the request from then on. */
    private fun SetupCase.sends(read: () -> AddDeviceProgress) {
        sectionOpened()
        type(NAME, "Desk")
        type(CONTACT, CODE)
        join.onRead = read
        press(SEND)
    }

    /** A request that is out and waits for the other device, with the digits and words to compare. */
    private fun SetupCase.live() {
        sends { WAITING }
        until("the digits to compare") { drawn(MATCH_CODE) }
        section("waiting", MATCH_CODE, MATCH_WORDS, STATUS, OWNER, CANCEL, open = false)
    }

    // ── Where the request stands ─────────────────────────────────────────────────────────────────

    // csd-case: CSD-093 join=ok
    // csd-case: CSD-093 join.kind=resting
    @Test
    fun a_node_that_holds_no_request_leaves_step_one_alone_unless_one_was_sent() = SetupCase().use { c ->
        c.open()
        assertEquals(1, c.count(JOIN_READ), "the node is asked once when the wizard opens")
        assertFalse(c.drawn(CARD), "nothing to take up again: the step starts on a new CIRIS ID")
        assertTrue(c.drawn(SetupTags.AGE))
        c.press(SetupTags.ADD_DEVICE)
        c.section("nothing asked for yet", SEND, open = true)
        assertFalse(c.pressable(SEND), "there is no code to send")
        c.type(CONTACT, CODE)
        assertTrue(c.pressable(SEND), "and now there is")
        assertEquals(emptyList(), c.sent, "typing sends nothing")
        c.press(SetupTags.NEW_ID)
        assertFalse(c.drawn(CARD), "the way back to a new CIRIS ID is open")
        c.press(SetupTags.ADD_DEVICE)

        // The same answer after a request went out: the node lost it.
        c.join.onRead = { WAITING }
        c.press(SEND)
        c.until("the digits to compare") { c.drawn(MATCH_CODE) }
        c.join.onRead = { AddDeviceProgress(state = "idle") }
        c.until("the request is gone") { c.drawn(NEW_REQUEST) }
        c.section("the node restarted", STATUS, NEW_REQUEST, open = true)
        assertEquals("interrupted", c.text(STATUS))
        c.sentence("the node restarted", STATUS, "mobile.add_device_interrupted")
        c.join.onRead = { WAITING }
        c.press(NEW_REQUEST)
        c.until("the new request is out") { c.drawn(MATCH_CODE) }
        assertEquals(listOf("join", "join"), c.sent, "a new request is sent when the person asks for one, not before")
    }

    // csd-case: CSD-093 join=ok
    // csd-case: CSD-093 join.kind=joined
    @Test
    fun a_request_the_node_still_holds_is_taken_up_again_when_the_wizard_opens() {
        for ((read, sentence, more) in listOf<Triple<AddDeviceProgress, String, List<String>>>(
            Triple(DIALLING, "mobile.add_device_dialling", listOf(CANCEL)),
            Triple(WAITING, "mobile.add_device_requested_6", listOf(CANCEL, MATCH_CODE, MATCH_WORDS)),
            // The other device confirmed: a cancel now would stop this side only.
            Triple(WAITING.copy(state = "seating"), "mobile.add_device_seating", listOf(MATCH_CODE, MATCH_WORDS)),
        )) SetupCase().use { c ->
            val case = read.state
            c.join.onRead = { read }
            c.open()
            assertTrue(c.drawn(CARD), "$case: the section opens by itself: ${c.tags()}")
            c.section(case, STATUS, OWNER, *more.toTypedArray(), open = false)
            assertEquals("requested", c.text(STATUS), case)
            c.sentence(case, STATUS, sentence)
            c.sentence(case, OWNER, "mobile.add_device_joining", mapOf("owner" to "ada-v1"))
            if (MATCH_CODE in more) {
                assertEquals("482913", c.text(MATCH_CODE), "$case: the digits as the node sent them")
                assertEquals(listOf("482 913"), c.words(MATCH_CODE), "$case: in two groups, to read out")
                assertEquals(listOf("harbor lantern quartz"), c.words(MATCH_WORDS), "$case: and the words")
            }
            val asked = c.count(JOIN_READ)
            c.until("$case: the node is asked again") { c.count(JOIN_READ) > asked + 1 }
            assertEquals(emptyList(), c.sent, "$case: it is followed, not sent a second time")
        }
    }

    /**
     * The wizard asks the node again whenever its window is made anew (dark mode, text size, a split screen). By then the
     * request may be over and the person on their way to a new CIRIS ID: they are not turned back to joining.
     */
    @Test
    fun a_request_that_is_over_changes_nothing_on_step_one_when_the_wizard_opens_again() {
        for ((phase, reason) in listOf("denied" to "add_device.denied", "expired" to "add_device.expired", "failed" to "add_device.seat_failed")) SetupCase().use { c ->
            c.open()
            c.type(SetupTags.NAME, "Ada Lovelace")
            c.join.onRead = { AddDeviceProgress(state = phase, person = "ada-v1", reasonId = reason) }
            c.vm.probeAddDevice()
            c.frames()
            assertEquals(2, c.count(JOIN_READ), "$phase: the node was asked again")
            assertFalse(c.drawn(CARD), "$phase: the section stays closed: ${c.tags()}")
            assertEquals("Ada Lovelace", c.text(SetupTags.NAME), "$phase: the step is as it was")
            // Whoever opens the section finds the end there, and can ask anew.
            c.press(SetupTags.ADD_DEVICE)
            c.section(phase, STATUS, FAILURE, NEW_REQUEST, open = true)
            c.sentence(phase, FAILURE, reason)
        }
    }

    // csd-case: CSD-093 join.kind=refused
    @Test
    fun a_node_that_refuses_to_say_where_the_request_stands_concludes_nothing() {
        val refused: () -> AddDeviceProgress = { throw refusal(503, "add_device.no_transport") }
        SetupCase().use { c ->
            c.join.onRead = refused
            c.open()
            assertFalse(c.drawn(CARD), "at opening: the step starts as ever")
            c.press(SetupTags.ADD_DEVICE)
            c.section("at opening", SEND, open = true)
            assertFalse(english("add_device.no_transport") in c.words(), "at opening: nobody asked, so nothing is said")
        }
        SetupCase().use { c ->
            c.live()
            c.join.onRead = refused
            val asked = c.count(JOIN_READ)
            c.until("it is asked again") { c.count(JOIN_READ) > asked + 3 }
            c.section("while the request is out", MATCH_CODE, MATCH_WORDS, STATUS, OWNER, CANCEL, open = false)
            assertFalse(english("add_device.no_transport") in c.words(), "the last answer stands, and nothing is said over it")
            c.join.onRead = { ScriptedJoin.SEATED }
            c.until("the next answer is taken") { c.text(STATUS) == "applied" }
            assertEquals(listOf("join"), c.sent, "the request was not sent again")
        }
    }

    // csd-case: CSD-093 join.phase=joined
    // csd-case: CSD-093 join.node=bound
    // csd-case: CSD-093 join.node=already_owned
    // csd-case: CSD-093 join.node=owned_by_another
    // csd-case: CSD-093 join.node=refused
    @Test
    fun a_joined_device_says_so_and_says_when_it_did_not_become_the_persons_own() {
        for ((node, reason) in listOf<Pair<String, String?>>(
            "bound" to null, "already_owned" to null,
            "owned_by_another" to "add_device.node_owned_by_another", "refused" to "add_device.node_owner_refused",
        )) SetupCase().use { c ->
            c.live()
            c.join.onRead = { AddDeviceProgress(state = "seated", person = "ada-v1", nodeOwner = node, nodeOwnerReasonId = reason) }
            c.until("$node: the seat") { c.text(STATUS) == "applied" }
            c.section(node, *listOfNotNull(STATUS, OWNER, NODE_OWNER.takeIf { reason != null }).toTypedArray(), open = false)
            c.sentence(node, STATUS, "mobile.add_device_applied")
            c.sentence(node, OWNER, "mobile.add_device_joining", mapOf("owner" to "ada-v1"))
            if (reason != null) {
                assertEquals(reason, c.text(NODE_OWNER), "$node: the node's reason")
                c.sentence(node, NODE_OWNER, "mobile.add_device_node_owner_$node")
            }
            assertEquals(listOf("join"), c.sent, "$node: step 1 sends the request and nothing else")
            c.press("step_setup_you__next.you")
            assertTrue(c.drawn("step_setup_secure.secure"), "$node: setup goes on: ${c.tags()}")
        }
    }

    // csd-case: CSD-093 join.phase=expired
    // csd-case: CSD-093 join.phase=failed
    @Test
    fun a_request_that_ended_says_its_own_reason_and_a_new_one_can_be_sent() {
        for ((phase, reason) in listOf("expired" to "add_device.expired", "failed" to "add_device.seat_failed", "failed" to "add_device.owner_busy")) SetupCase().use { c ->
            val case = "$phase, $reason"
            c.live()
            c.join.onRead = { AddDeviceProgress(state = phase, person = "ada-v1", reasonId = reason, error = "the node's own English") }
            c.until("$case: the end") { c.text(STATUS) == phase }
            c.section(case, STATUS, FAILURE, NEW_REQUEST, open = true)
            // One reason, the node's: no sentence beside it that names another.
            assertEquals(listOf(english(reason)), c.said(STATUS), "$case: why it ended")
            c.sentence(case, FAILURE, reason)
            assertFalse("the node's own English" in c.words(), "$case: the bundle has the sentence")
            assertEquals(listOf("join"), c.sent, "$case: nothing is sent again by itself")

            c.type(CONTACT, "CIRIS-V4-NEWER")
            c.join.onRead = { WAITING }
            c.press(NEW_REQUEST)
            c.until("$case: the new request is out") { c.drawn(MATCH_CODE) }
            c.section("$case, then a new request", MATCH_CODE, MATCH_WORDS, STATUS, OWNER, CANCEL, open = false)
            assertEquals(listOf<Pair<String, String?>>(CODE to "Desk", "CIRIS-V4-NEWER" to "Desk"), c.join.asked, "$case: with the code that is there now")
        }
        // A reason this app has no sentence for: the node's English, never the id, nor the diagnostic it always sends beside it.
        SetupCase().use { c ->
            c.live()
            c.join.onRead = {
                AddDeviceProgress(state = "failed", person = "ada-v1", reasonId = "add_device.made_up", error = "the node's own English", detail = "Dial(Unreachable)")
            }
            c.until("the end") { c.text(STATUS) == "failed" }
            assertEquals(listOf("the node's own English"), c.said(STATUS), "an unknown reason")
            assertFalse(c.words().any { "Dial(" in it }, "the diagnostic is for the log")
        }
    }

    // ── What the send answered ───────────────────────────────────────────────────────────────────

    // csd-case: CSD-093 result=refused
    @Test
    fun a_refused_request_replaces_what_stood_there_and_can_be_tried_again() {
        val no: () -> AddDeviceProgress = { throw refusal(400, "add_device.malformed_code") }
        SetupCase().use { c ->
            c.sectionOpened()
            c.type(CONTACT, "CIRIS-V4-CUT-OF")
            c.join.onAsk = no
            c.press(SEND)
            c.section("the first one", REFUSAL, SEND, open = true)
            c.sentence("the first one", REFUSAL, "add_device.malformed_code")
            assertEquals(listOf(english("mobile.add_device_retry")), c.words(SEND), "the button says Try again")
            c.press(SEND)
            assertEquals(listOf("join", "join"), c.sent, "Try again sends it, and nothing did before the press")
            c.section("the second one", REFUSAL, SEND, open = true)

            c.type(CONTACT, CODE)
            c.join.onAsk = { DIALLING }
            c.join.onRead = { WAITING }
            c.press(SEND)
            c.until("the request is out") { c.drawn(MATCH_CODE) }
            c.section("with the whole code", MATCH_CODE, MATCH_WORDS, STATUS, OWNER, CANCEL, open = false)
            assertEquals(CODE, c.join.asked.last().first, "the code that is there now")
        }
        // After a request that ended: its end goes, the refusal is what stands.
        SetupCase().use { c ->
            c.live()
            c.join.onRead = { AddDeviceProgress(state = "expired", person = "ada-v1", reasonId = "add_device.expired") }
            c.until("the end") { c.drawn(NEW_REQUEST) }
            c.join.onAsk = no
            c.press(NEW_REQUEST)
            c.section("after one that ran out", REFUSAL, SEND, open = true)
            c.sentence("after one that ran out", REFUSAL, "add_device.malformed_code")
        }
    }

    // csd-case: CSD-093 send=failed
    @Test
    fun a_request_that_got_no_answer_is_never_sent_twice_the_node_says_where_it_stands() {
        for ((case, ask) in listOf<Pair<String, () -> AddDeviceProgress>>(
            "no answer" to { noAnswer() },
            // One is out already, whoever sent it: nothing to try again, the node knows.
            "one is out already" to { throw refusal(409, "add_device.join_in_flight") },
        )) for ((then, read, drawn) in listOf<Triple<String, AddDeviceProgress, List<String>>>(
            Triple("it arrived", WAITING, listOf(MATCH_CODE, MATCH_WORDS, STATUS, OWNER, CANCEL)),
            Triple("it never arrived", AddDeviceProgress(state = "idle"), listOf(STATUS, NEW_REQUEST)),
        )) SetupCase().use { c ->
            val at = "$case, $then"
            c.join.onAsk = ask
            c.sends { noAnswer() }
            c.section(at, UNSURE, CANCEL, open = false)
            c.sentence(at, UNSURE, "mobile.add_device_unsure")
            assertTrue(c.pressable(CANCEL), "$at: it can be called off")
            assertFalse(english("add_device.join_in_flight") in c.words(), "$at: it is not refused")
            val asked = c.count(JOIN_READ)
            c.until("$at: the node is asked until it answers") { c.count(JOIN_READ) > asked + 3 }
            c.section("$at, still no word", UNSURE, CANCEL, open = false)
            assertEquals(listOf("join"), c.sent, "$at: sent once, and never again by itself")

            c.join.onRead = { read }
            c.until("$at: the read decides") { c.drawn(STATUS) }
            c.section("$at, by the read", *drawn.toTypedArray(), open = NEW_REQUEST in drawn)
            assertEquals(listOf("join"), c.sent, "$at: sent once")
        }
    }

    // ── Cancel ───────────────────────────────────────────────────────────────────────────────────

    /** A request that is out, and a cancel that got no answer; nor do the reads after it. */
    private fun SetupCase.cancelled() {
        live()
        join.onCancel = { noAnswer() }
        join.onRead = { noAnswer() }
        press(CANCEL)
        section("no answer", MATCH_CODE, MATCH_WORDS, STATUS, OWNER, CANCEL, CANCEL_UNSURE, open = false)
        sentence("no answer", CANCEL_UNSURE, "mobile.add_device_cancel_unsure")
        assertFalse(pressable(CANCEL), "no second cancel while nobody knows what the first one did")
        // However long the node says nothing: only its answer can end this.
        val asked = count(JOIN_READ)
        until("the node is asked again and again") { count(JOIN_READ) > asked + 6 }
        section("still no word", MATCH_CODE, MATCH_WORDS, STATUS, OWNER, CANCEL, CANCEL_UNSURE, open = false)
    }

    // csd-case: CSD-093 cancel_join=failed
    @Test
    fun a_cancel_that_got_no_answer_is_asked_about_until_the_node_says_what_became_of_the_request() {
        SetupCase().use { c ->
            c.cancelled()
            c.join.onRead = { WAITING }
            c.until("the request is still open") { c.drawn(CANCEL_STILL_LIVE) }
            c.section("still open", MATCH_CODE, MATCH_WORDS, STATUS, OWNER, CANCEL, CANCEL_STILL_LIVE, open = false)
            c.sentence("still open", CANCEL_STILL_LIVE, "mobile.add_device_cancel_still_live")
            assertTrue(c.pressable(CANCEL), "it can be cancelled again")
            c.join.onCancel = { AddDeviceProgress(state = "cancelled") }
            c.press(CANCEL)
            c.section("the second cancel", SEND, CANCEL_OUTCOME, open = true)
            c.sentence("the second cancel", CANCEL_OUTCOME, "mobile.add_device_cancelled_6")
            assertEquals(listOf("join", "join-cancel", "join-cancel"), c.sent, "each cancel is the person's own")
        }
        SetupCase().use { c ->
            c.cancelled()
            c.join.onRead = { AddDeviceProgress(state = "idle") }
            c.until("the request is gone") { c.drawn(CANCEL_OUTCOME) }
            c.section("it was withdrawn", SEND, CANCEL_OUTCOME, open = true)
            c.sentence("it was withdrawn", CANCEL_OUTCOME, "mobile.add_device_cancelled_6")
            assertEquals(listOf("join", "join-cancel"), c.sent, "one cancel was enough")
        }
        SetupCase().use { c ->
            c.cancelled()
            c.join.onRead = { ScriptedJoin.SEATED }
            c.until("the other device was faster") { c.drawn(CANCEL_OUTCOME) }
            c.section("it had joined already", STATUS, OWNER, CANCEL_OUTCOME, open = false)
            c.sentence("it had joined already", CANCEL_OUTCOME, "mobile.add_device_cancel_already_applied")
        }
    }

    /** "The request is still open, you can cancel again" is said of that request: it goes when the request ends, and the next one starts without it. */
    @Test
    fun what_was_said_of_a_cancel_goes_with_the_request_it_speaks_of() {
        for ((case, end, left) in listOf<Triple<String, AddDeviceProgress, List<String>>>(
            Triple("the other device said no", AddDeviceProgress(state = "denied", person = "ada-v1", reasonId = "add_device.denied"), listOf(STATUS, FAILURE, NEW_REQUEST)),
            Triple("the other device said yes", ScriptedJoin.SEATED, listOf(STATUS, OWNER)),
        )) SetupCase().use { c ->
            c.cancelled()
            c.join.onRead = { WAITING }
            c.until("the request is still open") { c.drawn(CANCEL_STILL_LIVE) }
            c.join.onRead = { end }
            c.until(case) { c.text(STATUS) != "requested" }
            c.section(case, *left.toTypedArray(), open = NEW_REQUEST in left)
            if (NEW_REQUEST in left) {
                c.join.onRead = { WAITING }
                c.press(NEW_REQUEST)
                c.until("the new request is out") { c.drawn(MATCH_CODE) }
                c.section("$case, then a new request", MATCH_CODE, MATCH_WORDS, STATUS, OWNER, CANCEL, open = false)
            }
        }
    }

    /**
     * After a cancel without an answer a no to the read is an answer as well. A node that came back without its mesh holds
     * no request, so it is gone; of any other no the reason stands, and the person can cancel again.
     */
    @Test
    fun a_refused_read_after_a_cancel_ends_the_asking_too() {
        SetupCase().use { c ->
            c.cancelled()
            c.join.onRead = { throw refusal(503, "add_device.no_transport") }
            c.until("the request is gone") { c.drawn(CANCEL_OUTCOME) }
            c.section("without its mesh", SEND, CANCEL_OUTCOME, open = true)
            c.sentence("without its mesh", CANCEL_OUTCOME, "mobile.add_device_cancelled_6")
        }
        SetupCase().use { c ->
            c.cancelled()
            c.join.onRead = { throw NodeRefusal("add_device.made_up", "the node's own English", 500) }
            c.until("it doesn't say") { c.drawn(CANCEL_ERROR) }
            c.section("another reason", MATCH_CODE, MATCH_WORDS, STATUS, OWNER, CANCEL, CANCEL_ERROR, open = false)
            assertEquals(listOf("the node's own English"), c.said(CANCEL_ERROR), "why it doesn't say")
            c.join.onCancel = { AddDeviceProgress(state = "cancelled") }
            c.press(CANCEL)
            c.section("the second cancel", SEND, CANCEL_OUTCOME, open = true)
            assertEquals(listOf("join", "join-cancel", "join-cancel"), c.sent, "each cancel is the person's own")
        }
    }

    // csd-case: CSD-093 cancel_join=refused
    @Test
    fun a_refused_cancel_keeps_the_request_and_says_why_in_the_persons_language() = SetupCase().use { c ->
        c.live()
        c.join.onCancel = { throw NodeRefusal("add_device.no_transport", "the node's own English", 503) }
        c.press(CANCEL)
        c.section("refused", MATCH_CODE, MATCH_WORDS, STATUS, OWNER, CANCEL, CANCEL_ERROR, open = false)
        c.sentence("refused", CANCEL_ERROR, "add_device.no_transport")
        assertTrue(c.pressable(CANCEL), "it can be tried again")
        c.join.onCancel = { throw NodeRefusal("add_device.made_up", "the node's own English", 503) }
        c.press(CANCEL)
        c.until("a reason this app has no sentence for") { c.said(CANCEL_ERROR) == listOf("the node's own English") }
    }

    private companion object {
        const val CODE = "CIRIS-V4-OTHER"
        val DIALLING = AddDeviceProgress(state = "dialling", person = "ada-v1")
        val WAITING = AddDeviceProgress(state = "waiting_for_owner", person = "ada-v1", digits = "482913", words = listOf("harbor", "lantern", "quartz"))
        /** Everything in the section that comes and goes with a request. */
        val COMES_AND_GOES = listOf(
            SEND, REFUSAL, UNSURE, STATUS, MATCH_CODE, MATCH_WORDS, OWNER, NODE_OWNER, FAILURE, NEW_REQUEST,
            CANCEL, CANCEL_UNSURE, CANCEL_STILL_LIVE, CANCEL_OUTCOME, CANCEL_ERROR,
        )
    }
}
